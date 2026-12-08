/**
 * 太阳位置与均时差。
 *
 * 算法：Meeus《Astronomical Algorithms》第 25 章（太阳坐标）与第 28 章（均时差），
 * 地球级数用 VSOP87D 完整表（日期平黄道系），章动用 IAU 1980 表。
 *
 * 精度目标：太阳视黄经误差 <= 1 角秒（对应节气时刻误差约 25 秒）。
 * 实测（scripts/proto-sun.mjs，2026 年 24 个节气）：与 lunar-javascript 最大差 3.0 秒，
 * 与紫金山天文台发布的分钟级时刻最大差 31 秒（该差值已包含发布值本身的分钟取整）。
 *
 * 全部函数以儒略历书日 JDE（TT 时间尺度）为输入。
 */

import { EARTH_L, EARTH_B, EARTH_R } from './vsop87d-earth.ts';
import { evalVsopSeries, normalizeRad, normalizeSignedRad } from './vsop87.ts';
import { nutation, meanObliquity } from './nutation.ts';
import { J2000, DAYS_PER_CENTURY, DAYS_PER_MILLENNIUM } from './time.ts';

const DEG = Math.PI / 180;
const ARCSEC = DEG / 3600;

/** 霍纳法求多项式 c0 + c1·x + c2·x² + ... */
function horner(x: number, coeffs: readonly number[]): number {
  let v = 0;
  for (let i = coeffs.length - 1; i >= 0; i--) v = v * x + coeffs[i];
  return v;
}

export interface EclipticPosition {
  /** 黄经（弧度） */
  readonly lon: number;
  /** 黄纬（弧度） */
  readonly lat: number;
  /** 日地距离（天文单位） */
  readonly range: number;
}

export interface EquatorialPosition {
  /** 赤经（弧度） */
  readonly ra: number;
  /** 赤纬（弧度） */
  readonly dec: number;
  readonly range: number;
}

/**
 * 地球日心黄道坐标（VSOP87D，日期平黄道与平春分点）。
 */
export function earthHeliocentric(jde: number): EclipticPosition {
  const t = (jde - J2000) / DAYS_PER_MILLENNIUM;
  return {
    lon: evalVsopSeries(EARTH_L, t),
    lat: evalVsopSeries(EARTH_B, t),
    range: evalVsopSeries(EARTH_R, t),
  };
}

/**
 * 太阳地心几何黄道坐标，已做 FK5 修正（Meeus 25.9）。
 *
 * 参考系：日期平黄道与平春分点，FK5 框架。不含章动与光行差。
 */
export function sunGeometric(jde: number): EclipticPosition {
  const earth = earthHeliocentric(jde);
  const T = (jde - J2000) / DAYS_PER_CENTURY;
  // 太阳地心黄经 = 地球日心黄经 + 180°
  const s = earth.lon + Math.PI;
  // FK5 修正（Meeus 25.9）：黄经 -0.09033″，黄纬另有 Δβ 项
  const lambdaP = horner(T, [s, -1.397 * DEG, -0.00031 * DEG]);
  const deltaBeta = 0.03916 * ARCSEC * (Math.cos(lambdaP) - Math.sin(lambdaP));
  return {
    lon: normalizeRad(s - 0.09033 * ARCSEC),
    lat: deltaBeta - earth.lat,
    range: earth.range,
  };
}

/**
 * 太阳视黄道坐标：几何位置 + 章动 Δψ + 光行差（Meeus 25.10）。
 *
 * 参考系：日期真黄道与真春分点。节气定义用的就是这个「视黄经」。
 */
export function sunApparent(jde: number): EclipticPosition {
  const geo = sunGeometric(jde);
  const dpsi = nutation(jde).dpsi;
  const aberration = (-20.4898 * ARCSEC) / geo.range;
  return {
    lon: normalizeRad(geo.lon + dpsi + aberration),
    lat: geo.lat,
    range: geo.range,
  };
}

/** 太阳视黄经（度，[0, 360)）。节气的定义量。 */
export function apparentSolarLongitudeDeg(jde: number): number {
  return sunApparent(jde).lon / DEG;
}

/** 黄道坐标 -> 赤道坐标 */
function eclipticToEquatorial(lon: number, lat: number, eps: number): { ra: number; dec: number } {
  const sinLon = Math.sin(lon);
  const cosLon = Math.cos(lon);
  const sinLat = Math.sin(lat);
  const cosLat = Math.cos(lat);
  const sinEps = Math.sin(eps);
  const cosEps = Math.cos(eps);
  const ra = Math.atan2(sinLon * cosEps - (sinLat / cosLat) * sinEps, cosLon);
  const dec = Math.asin(sinLat * cosEps + cosLat * sinEps * sinLon);
  return { ra: normalizeRad(ra), dec };
}

/** 太阳视赤道坐标（日期真赤道系） */
export function sunApparentEquatorial(jde: number): EquatorialPosition {
  const app = sunApparent(jde);
  const eps = meanObliquity(jde) + nutation(jde).deps;
  const eq = eclipticToEquatorial(app.lon, app.lat, eps);
  return { ra: eq.ra, dec: eq.dec, range: app.range };
}

/**
 * 均时差（Meeus 28.1），以时角表示（弧度，范围 (-π, π]）。
 *
 * 符号约定：E > 0 表示真太阳时走在平太阳时前面，即
 *   真太阳时 = 平太阳时 + E
 * 换算为分钟：E_minutes = E_rad × (180/π) × 4。
 */
export function equationOfTimeRad(jde: number): number {
  const T = (jde - J2000) / DAYS_PER_CENTURY;
  const tau = T * 0.1;
  // 太阳几何平黄经 L0（Meeus 28.2，系数按千年计）
  const L0 = horner(tau, [
    280.4664567,
    360007.6982779,
    0.03032028,
    1 / 49931,
    -1 / 15300,
    -1 / 2000000,
  ]) * DEG;

  const geo = sunGeometric(jde);
  const nut = nutation(jde);
  const aberration = (-20.4898 * ARCSEC) / geo.range;
  const lambda = geo.lon + nut.dpsi + aberration;
  const eps = meanObliquity(jde) + nut.deps;
  const ra = eclipticToEquatorial(lambda, geo.lat, eps).ra;

  const E = L0 - 0.0057183 * DEG - ra + nut.dpsi * Math.cos(eps);
  return normalizeSignedRad(E);
}

/** 均时差（分钟）。真太阳时 = 平太阳时 + 均时差。 */
export function equationOfTimeMinutes(jde: number): number {
  return equationOfTimeRad(jde) / DEG * 4;
}

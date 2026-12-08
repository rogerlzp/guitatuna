/**
 * 岁差：把 J2000 赤道坐标换算到指定历元（及反向）。
 *
 * 算法：Meeus《Astronomical Algorithms》第 21 章，IAU 1976 岁差。
 * 适用范围：J2000 前后数千年内误差可忽略；更远历元需用长周期模型（如 Vondrák 2011）。
 *
 * 本模块只做坐标变换，不含任何吉凶判断。
 */

import { J2000, DAYS_PER_CENTURY } from './time.ts';

const DEG = Math.PI / 180;
const ARCSEC = DEG / 3600;

export interface EquatorialDeg {
  readonly raDeg: number;
  readonly decDeg: number;
}

function normalizeDeg(d: number): number {
  let v = d % 360;
  if (v < 0) v += 360;
  return v;
}

/**
 * Meeus 21.2 的核心变换。
 *
 * @param T 儒略世纪数；正负号决定变换方向
 */
function transform(raDeg: number, decDeg: number, T: number): EquatorialDeg {
  const zeta = (2306.2181 * T + 0.30188 * T * T + 0.017998 * T * T * T) * ARCSEC;
  const z = (2306.2181 * T + 1.09468 * T * T + 0.018203 * T * T * T) * ARCSEC;
  const theta = (2004.3109 * T - 0.42665 * T * T - 0.041833 * T * T * T) * ARCSEC;

  const a0 = raDeg * DEG;
  const d0 = decDeg * DEG;
  const cosD0 = Math.cos(d0);
  const sinD0 = Math.sin(d0);
  const cosAZ = Math.cos(a0 + zeta);
  const sinAZ = Math.sin(a0 + zeta);

  const A = cosD0 * sinAZ;
  const B = Math.cos(theta) * cosD0 * cosAZ - Math.sin(theta) * sinD0;
  const C = Math.sin(theta) * cosD0 * cosAZ + Math.cos(theta) * sinD0;

  const ra = Math.atan2(A, B) + z;
  const dec = Math.asin(C);
  return { raDeg: normalizeDeg(ra / DEG), decDeg: dec / DEG };
}

/**
 * J2000 赤道坐标 -> 指定历元（JDE）的平赤道与平春分点坐标。
 */
export function precessFromJ2000(raJ2000Deg: number, decJ2000Deg: number, jde: number): EquatorialDeg {
  const T = (jde - J2000) / DAYS_PER_CENTURY;
  return transform(raJ2000Deg, decJ2000Deg, T);
}

/**
 * 指定历元（JDE）的平赤道坐标 -> J2000。
 *
 * 做法：与 precessFromJ2000 同一组公式，但 T 取反（Meeus 21.5）。
 */
export function precessToJ2000(raDeg: number, decDeg: number, jde: number): EquatorialDeg {
  const T = -(jde - J2000) / DAYS_PER_CENTURY;
  return transform(raDeg, decDeg, T);
}

/**
 * 黄道坐标 -> 赤道坐标（度）。
 *
 * @param epsDeg 黄赤交角（度）
 */
export function eclipticToEquatorialDeg(
  lonDeg: number,
  latDeg: number,
  epsDeg: number,
): EquatorialDeg {
  const lon = lonDeg * DEG;
  const lat = latDeg * DEG;
  const eps = epsDeg * DEG;
  const sinLon = Math.sin(lon);
  const cosLon = Math.cos(lon);
  const sinLat = Math.sin(lat);
  const cosLat = Math.cos(lat);
  const sinEps = Math.sin(eps);
  const cosEps = Math.cos(eps);
  const ra = Math.atan2(sinLon * cosEps - (sinLat / cosLat) * sinEps, cosLon);
  const dec = Math.asin(sinLat * cosEps + cosLat * sinEps * sinLon);
  return { raDeg: normalizeDeg(ra / DEG), decDeg: dec / DEG };
}

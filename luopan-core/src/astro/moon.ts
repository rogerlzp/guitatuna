/**
 * 月球位置、月相与朔望。
 *
 * 位置算法：Meeus《Astronomical Algorithms》第 47 章（ELPB2000-82 截断级数），
 * 系数表见 moon-terms.ts（程序化提取自 astronomia，MIT）。
 *
 * 精度（Meeus 原文）：黄经约 10 角秒、黄纬约 4 角秒、距离约 4 公里。
 * 换算成时间：月球相对太阳的角速度约 0.508 角秒/秒，因此 10 角秒的月日黄经差误差
 * 对应朔望时刻约 20 秒。对农历定朔（只取日期）而言，这个误差只有当朔时刻落在
 * 北京时间午夜前后约 20 秒内才可能改变初一日期；本引擎会把这种情形标记为「歧义」。
 *
 * 月相与照明比例：Meeus 第 48 章。
 */

import { MOON_TA, MOON_TB } from './moon-terms.ts';
import { nutation } from './nutation.ts';
import { normalizeRad } from './vsop87.ts';
import { sunApparent } from './sun.ts';
import { J2000, DAYS_PER_CENTURY } from './time.ts';

const DEG = Math.PI / 180;
const AU_KM = 149597870.7;

function horner(x: number, coeffs: readonly number[]): number {
  let v = 0;
  for (let i = coeffs.length - 1; i >= 0; i--) v = v * x + coeffs[i];
  return v;
}

export interface MoonPosition {
  /** 地心黄经（弧度） */
  readonly lon: number;
  /** 地心黄纬（弧度） */
  readonly lat: number;
  /** 地月距离（公里） */
  readonly rangeKm: number;
}

/**
 * 月球地心几何位置（日期平黄道与平春分点，不含章动）。
 */
export function moonGeometric(jde: number): MoonPosition {
  const T = (jde - J2000) / DAYS_PER_CENTURY;
  // 月球平黄经 l'
  const lPrime = horner(T, [218.3164477, 481267.88123421, -0.0015786, 1 / 538841, -1 / 65194000]) * DEG;
  // 四个基本幅角：日月平均角距 D、太阳平近点角 M、月球平近点角 M'、月球纬度幅角 F
  const D = horner(T, [297.8501921, 445267.1114034, -0.0018819, 1 / 545868, -1 / 113065000]) * DEG;
  const M = horner(T, [357.5291092, 35999.0502909, -0.0001536, 1 / 24490000]) * DEG;
  const MPrime = horner(T, [134.9633964, 477198.8675055, 0.0087414, 1 / 69699, -1 / 14712000]) * DEG;
  const F = horner(T, [93.272095, 483202.0175233, -0.0036539, -1 / 3526000, 1 / 863310000]) * DEG;
  const A1 = 119.75 * DEG + 131.849 * DEG * T;
  const A2 = 53.09 * DEG + 479264.29 * DEG * T;
  const A3 = 313.45 * DEG + 481266.484 * DEG * T;
  // 地球轨道偏心率修正因子
  const ecc = horner(T, [1, -0.002516, -0.0000074]);
  const ecc2 = ecc * ecc;

  let sumL = 3958 * Math.sin(A1) + 1962 * Math.sin(lPrime - F) + 318 * Math.sin(A2);
  let sumR = 0;
  let sumB =
    -2235 * Math.sin(lPrime) +
    382 * Math.sin(A3) +
    175 * Math.sin(A1 - F) +
    175 * Math.sin(A1 + F) +
    127 * Math.sin(lPrime - MPrime) -
    115 * Math.sin(lPrime + MPrime);

  for (let i = 0; i < MOON_TA.length; i++) {
    const row = MOON_TA[i];
    const arg = D * row[0] + M * row[1] + MPrime * row[2] + F * row[3];
    const s = Math.sin(arg);
    const c = Math.cos(arg);
    const m = row[1];
    if (m === 0) {
      sumL += row[4] * s;
      sumR += row[5] * c;
    } else if (m === 1 || m === -1) {
      sumL += row[4] * s * ecc;
      sumR += row[5] * c * ecc;
    } else {
      sumL += row[4] * s * ecc2;
      sumR += row[5] * c * ecc2;
    }
  }

  for (let i = 0; i < MOON_TB.length; i++) {
    const row = MOON_TB[i];
    const arg = D * row[0] + M * row[1] + MPrime * row[2] + F * row[3];
    const s = Math.sin(arg);
    const m = row[1];
    if (m === 0) sumB += row[4] * s;
    else if (m === 1 || m === -1) sumB += row[4] * s * ecc;
    else sumB += row[4] * s * ecc2;
  }

  return {
    lon: normalizeRad(lPrime + sumL * 1e-6 * DEG),
    lat: sumB * 1e-6 * DEG,
    rangeKm: 385000.56 + sumR * 1e-3,
  };
}

/**
 * 月球地心视位置：几何位置 + 章动 Δψ。
 *
 * 注意：求「朔望」时用的是月球与太阳的视黄经之差，而章动 Δψ 对两者相同，
 * 在差值中完全抵消；因此朔望时刻实际上不受章动模型影响。
 */
export function moonApparent(jde: number): MoonPosition {
  const geo = moonGeometric(jde);
  return { lon: normalizeRad(geo.lon + nutation(jde).dpsi), lat: geo.lat, rangeKm: geo.rangeKm };
}

/** 把角度（度）归一化到 [0, 360) */
function normalizeDeg(deg: number): number {
  let d = deg % 360;
  if (d < 0) d += 360;
  return d;
}

/**
 * 日月地心视黄经差（度，[0, 360)），即月相角（elongation）。
 * 0 = 朔（新月），90 = 上弦，180 = 望（满月），270 = 下弦。
 */
export function moonSunElongationDeg(jde: number): number {
  const moon = moonApparent(jde).lon;
  const sun = sunApparent(jde).lon;
  return normalizeDeg((moon - sun) / DEG);
}

export interface MoonPhase {
  /** 日月视黄经差（度，[0, 360)） */
  readonly elongationDeg: number;
  /** 相位角 i（度），日月地心连线与日月连线的夹角 */
  readonly phaseAngleDeg: number;
  /** 被照亮比例 k ∈ [0, 1] */
  readonly illuminatedFraction: number;
  /** 月相名 */
  readonly phaseName: MoonPhaseName;
  /** 月球视黄经（度） */
  readonly moonLongitudeDeg: number;
  /** 月球黄纬（度） */
  readonly moonLatitudeDeg: number;
  /** 地月距离（公里） */
  readonly moonRangeKm: number;
}

export type MoonPhaseName = '朔' | '蛾眉月' | '上弦' | '盈凸月' | '望' | '亏凸月' | '下弦' | '残月';

/** 按日月视黄经差划分八个月相（每相 45 度，以四个主相为中心） */
export function moonPhaseName(elongationDeg: number): MoonPhaseName {
  const e = normalizeDeg(elongationDeg);
  if (e < 22.5 || e >= 337.5) return '朔';
  if (e < 67.5) return '蛾眉月';
  if (e < 112.5) return '上弦';
  if (e < 157.5) return '盈凸月';
  if (e < 202.5) return '望';
  if (e < 247.5) return '亏凸月';
  if (e < 292.5) return '下弦';
  return '残月';
}

/**
 * 某一时刻的月相详情。
 */
export function moonPhaseAt(jde: number): MoonPhase {
  const moon = moonApparent(jde);
  const sun = sunApparent(jde);
  const elongation = normalizeDeg((moon.lon - sun.lon) / DEG);
  const psi = elongation * DEG;
  // Meeus 48.2：tan i = R·sin ψ / (Δ − R·cos ψ)，R 为日地距离，Δ 为月地距离
  const R = sun.range;
  const delta = moon.rangeKm / AU_KM;
  const i = Math.atan2(R * Math.sin(psi), delta - R * Math.cos(psi));
  const k = (1 + Math.cos(i)) / 2;
  return {
    elongationDeg: elongation,
    phaseAngleDeg: i / DEG,
    illuminatedFraction: k,
    phaseName: moonPhaseName(elongation),
    moonLongitudeDeg: moon.lon / DEG,
    moonLatitudeDeg: moon.lat / DEG,
    moonRangeKm: moon.rangeKm,
  };
}

/**
 * 从 startJde 起向后搜索，求日月视黄经差首次达到 targetDeg 的 JDE。
 *
 * 日月黄经差单调递增（一个朔望月约 29.53 天走完 360 度，约 12.19 度/天），
 * 因此与节气求解同样可以用「展开 + 扫描 + 二分」。
 *
 * @param targetDeg 目标日月黄经差（度）：0 朔、90 上弦、180 望、270 下弦
 * @param startJde 搜索起点（儒略历书日）
 * @param windowDays 向后搜索的最大天数，超出则抛错
 * @param stepDays 扫描步长（天）。一个朔望月内只会穿越目标一次，步长取到 1 天也不会漏解，只影响速度。
 */
export function searchElongationJde(targetDeg: number, startJde: number, windowDays = 40, stepDays = 0.25): number {
  const startRaw = moonSunElongationDeg(startJde);
  let delta = (targetDeg - startRaw) % 360;
  if (delta < 0) delta += 360;
  const targetUnwrapped = startRaw + delta;

  const step = stepDays;
  let lo = startJde;
  let accLo = startRaw;
  let rawLo = startRaw;
  let hi = NaN;
  for (let t = startJde + step; t <= startJde + windowDays; t += step) {
    const raw = moonSunElongationDeg(t);
    let d = raw - rawLo;
    if (d < -180) d += 360;
    else if (d > 180) d -= 360;
    const acc = accLo + d;
    if (acc >= targetUnwrapped) { hi = t; break; }
    lo = t; accLo = acc; rawLo = raw;
  }
  if (Number.isNaN(hi)) {
    throw new RangeError(
      'searchElongationJde: 在 ' + windowDays + ' 天内未找到日月黄经差 ' + targetDeg + '°',
    );
  }

  let a = lo;
  let b = hi;
  for (let i = 0; i < 45; i++) {
    const mid = (a + b) / 2;
    let m = moonSunElongationDeg(mid);
    while (m < accLo - 180) m += 360;
    while (m > accLo + 180) m -= 360;
    if (m >= targetUnwrapped) b = mid; else a = mid;
  }
  return (a + b) / 2;
}

/** 四个主月相对应的日月黄经差（度） */
export const PRINCIPAL_PHASES = {
  newMoon: 0,
  firstQuarter: 90,
  fullMoon: 180,
  lastQuarter: 270,
} as const;

export type PrincipalPhaseName = keyof typeof PRINCIPAL_PHASES;

/**
 * 求不早于 startJde 的第一个指定主月相的 JDE。
 *
 * 注意：若该相在 startJde 时刻已经过去，返回的是**下一个**该相（约 29.5 天后），
 * 而不是 startJde 附近的那个。需要「不晚于某时刻的最后一个该相」请用 phaseAtOrBeforeJde。
 */
export function nextPrincipalPhaseJde(phase: PrincipalPhaseName, startJde: number): number {
  return searchElongationJde(PRINCIPAL_PHASES[phase], startJde, 40);
}

/**
 * 从 startJde 起向时间反方向搜索，求日月视黄经差最后一次达到 targetDeg 的 JDE。
 *
 * 返回的是「不晚于 startJde 的最后一个该相时刻」。
 *
 * 为什么要单独实现：不能用「从 startJde - 31 天起做前向搜索」来近似。
 * 朔望月长度在 29.27 ~ 29.83 天之间浮动，31 天的窗口里可能包含两个穿越点，
 * 前向搜索会返回较早的那个，得到错误答案。
 *
 * 做法与前向搜索对称：把目标展开成「不晚于起点的最大等价点」，
 * 向后扫描累积展开值，找到最后一次从 >= target 跌到 < target 的区间，再二分。
 *
 * 边界情形：若起点时刻的日月黄经差恰好等于目标，数值上无法区分它属于
 * 「刚到达」还是「还没到」，返回起点还是上一个该相（约 29.5 天前）取决于
 * 浮点舍入。两种结果都在模型误差之内，调用方不应依赖这一情形的具体结果；
 * 需要稳定行为时请把起点取在目标时刻前后至少数秒之外。
 */
export function searchElongationBackwardJde(
  targetDeg: number,
  startJde: number,
  windowDays = 40,
  stepDays = 0.25,
): number {
  const startRaw = moonSunElongationDeg(startJde);
  let delta = (startRaw - targetDeg) % 360;
  if (delta < 0) delta += 360;
  const targetUnwrapped = startRaw - delta;

  const step = stepDays;
  let lo = startJde;
  let accLo = startRaw;
  let rawLo = startRaw;
  let hi = NaN;
  for (let t = startJde - step; t >= startJde - windowDays; t -= step) {
    const raw = moonSunElongationDeg(t);
    let d = raw - rawLo;
    if (d < -180) d += 360;
    else if (d > 180) d -= 360;
    const acc = accLo + d;
    if (acc < targetUnwrapped) { hi = t; break; }
    lo = t; accLo = acc; rawLo = raw;
  }
  if (Number.isNaN(hi)) {
    throw new RangeError(
      'searchElongationBackwardJde: 在 ' + windowDays + ' 天内未找到日月黄经差 ' + targetDeg + '°',
    );
  }

  let a = hi;
  let b = lo;
  for (let i = 0; i < 45; i++) {
    const mid = (a + b) / 2;
    let m = moonSunElongationDeg(mid);
    while (m < accLo - 180) m += 360;
    while (m > accLo + 180) m -= 360;
    if (m >= targetUnwrapped) b = mid; else a = mid;
  }
  return (a + b) / 2;
}

/**
 * 求不晚于 startJde 的最后一个指定主月相的 JDE。
 */
export function phaseAtOrBeforeJde(phase: PrincipalPhaseName, startJde: number): number {
  return searchElongationBackwardJde(PRINCIPAL_PHASES[phase], startJde, 40, 1);
}

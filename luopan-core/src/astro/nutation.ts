/**
 * 章动与黄赤交角（IAU 1980 理论，Meeus《Astronomical Algorithms》第 22 章）。
 *
 * 系数表见 nutation-terms.ts（程序化提取自 astronomia，MIT）。
 * 本模块的公式与 astronomia 的 nutation.js 一致，测试中与该库逐点比对。
 */

import { NUTATION_TERMS } from './nutation-terms.ts';
import { J2000, DAYS_PER_CENTURY } from './time.ts';

const DEG = Math.PI / 180;
const ARCSEC = DEG / 3600;

/** 霍纳法求多项式 c0 + c1·x + c2·x² + ... */
function horner(x: number, coeffs: readonly number[]): number {
  let v = 0;
  for (let i = coeffs.length - 1; i >= 0; i--) v = v * x + coeffs[i];
  return v;
}

export interface Nutation {
  /** 黄经章动 Δψ（弧度） */
  readonly dpsi: number;
  /** 交角章动 Δε（弧度） */
  readonly deps: number;
}

/**
 * 章动 Δψ 与 Δε（弧度）。
 *
 * @param jde 儒略历书日（TT）
 */
export function nutation(jde: number): Nutation {
  const T = (jde - J2000) / DAYS_PER_CENTURY;
  // Meeus 22 章的五个基本幅角（度）
  const D = horner(T, [297.85036, 445267.11148, -0.0019142, 1 / 189474]) * DEG;
  const M = horner(T, [357.52772, 35999.05034, -0.0001603, -1 / 300000]) * DEG;
  const N = horner(T, [134.96298, 477198.867398, 0.0086972, 1 / 56250]) * DEG;
  const F = horner(T, [93.27191, 483202.017538, -0.0036825, -1 / 327270]) * DEG;
  const Om = horner(T, [125.04452, -1934.136261, 0.0020708, 1 / 450000]) * DEG;

  let dpsi = 0;
  let deps = 0;
  // 倒序累加，先加小项，减少舍入误差
  for (let i = NUTATION_TERMS.length - 1; i >= 0; i--) {
    const row = NUTATION_TERMS[i];
    const arg = row[0] * D + row[1] * M + row[2] * N + row[3] * F + row[4] * Om;
    const s = Math.sin(arg);
    const c = Math.cos(arg);
    dpsi += s * (row[5] + row[6] * T);
    deps += c * (row[7] + row[8] * T);
  }
  // 表中系数单位为 0.0001 角秒
  const unit = 0.0001 * ARCSEC;
  return { dpsi: dpsi * unit, deps: deps * unit };
}

/**
 * 平黄赤交角 ε₀（弧度），IAU 1980 多项式（Meeus 22.2）。
 */
export function meanObliquity(jde: number): number {
  const T = (jde - J2000) / DAYS_PER_CENTURY;
  // 23°26'21.448" - 46.815"T - 0.00059"T² + 0.001813"T³
  const deg0 = 23 + 26 / 60 + 21.448 / 3600;
  return (deg0 + (-46.815 * T - 0.00059 * T * T + 0.001813 * T * T * T) / 3600) * DEG;
}

/** 真黄赤交角 ε = ε₀ + Δε（弧度） */
export function trueObliquity(jde: number): number {
  return meanObliquity(jde) + nutation(jde).deps;
}

/**
 * VSOP87 级数求值。
 *
 * 级数结构（见 vsop87d-earth.ts）：
 *   series[s] 是 t^s 的系数级数，级数内每项为 [A, B, C]
 *   coord = Σ_s t^s · Σ_i A_i · cos(B_i + C_i · t)
 * 其中 t 为自 J2000.0 起的儒略千年数。
 */

export type VsopSeries = readonly (readonly (readonly number[])[])[];

export function evalVsopSeries(series: VsopSeries, t: number): number {
  let coord = 0;
  let tPower = 1;
  for (let s = 0; s < series.length; s++) {
    const terms = series[s];
    if (terms.length > 0) {
      let sum = 0;
      for (let i = 0; i < terms.length; i++) {
        const term = terms[i];
        sum += term[0] * Math.cos(term[1] + term[2] * t);
      }
      coord += tPower * sum;
    }
    tPower *= t;
  }
  return coord;
}

/** 把角度归一化到 [0, 2π) */
export function normalizeRad(rad: number): number {
  const twoPi = 2 * Math.PI;
  let r = rad % twoPi;
  if (r < 0) r += twoPi;
  return r;
}

/** 把角度归一化到 (-π, π] */
export function normalizeSignedRad(rad: number): number {
  const twoPi = 2 * Math.PI;
  let r = normalizeRad(rad + Math.PI) - Math.PI;
  return r;
}

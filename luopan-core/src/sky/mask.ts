/**
 * 天际线遮挡掩膜（HorizonMask）：以 0.5 度方位角为步长的地平遮挡仰角剖面。
 */

import { wrapDeg180, wrapDeg360 } from './vec.ts';

const DEG = Math.PI / 180;

export const HORIZON_BIN_DEG = 0.5;
export const HORIZON_BIN_COUNT = 720;

export interface HorizonMask {
  readonly binDeg: 0.5;
  /** 长度 720，对应方位角 0, 0.5, ..., 359.5°；NaN 表示该方位未知 */
  readonly el: readonly number[];
}

export interface HorizonPoint {
  readonly azDeg: number;
  readonly elDeg: number;
}

export interface HorizonBox {
  readonly azFromDeg: number;
  readonly azToDeg: number;
  readonly elTopDeg: number;
}

export interface BuildingBoxInput {
  readonly azCenterDeg: number;
  readonly widthM: number;
  readonly distanceM: number;
  readonly heightM: number;
  readonly eyeHeightM: number;
}

export function createEmptyMask(fillElDeg: number = Number.NaN): HorizonMask {
  return {
    binDeg: 0.5,
    el: new Array<number>(HORIZON_BIN_COUNT).fill(fillElDeg),
  };
}

/**
 * 由有序折线点构建遮挡掩膜：沿相邻点之间较短的方位弧做线性插值，
 * 跨 0°/360° 正确环绕；不在折线覆盖范围内的格子保持 NaN。
 */
export function maskFromPolyline(points: readonly HorizonPoint[]): HorizonMask {
  const el = new Array<number>(HORIZON_BIN_COUNT).fill(Number.NaN);
  if (points.length === 0) {
    return { binDeg: 0.5, el };
  }
  if (points.length === 1) {
    const b = Math.round(wrapDeg360(points[0].azDeg) / HORIZON_BIN_DEG) % HORIZON_BIN_COUNT;
    el[b] = points[0].elDeg;
    return { binDeg: 0.5, el };
  }

  for (let i = 0; i < points.length - 1; i++) {
    const p1 = points[i];
    const p2 = points[i + 1];
    if (Number.isNaN(p1.elDeg) || Number.isNaN(p2.elDeg)) continue;

    const az1 = wrapDeg360(p1.azDeg);
    const dAz = wrapDeg180(p2.azDeg - p1.azDeg);
    const len = Math.abs(dAz);

    if (len < 1e-9) {
      const b = Math.round(az1 / HORIZON_BIN_DEG) % HORIZON_BIN_COUNT;
      el[b] = Number.isNaN(el[b]) ? p1.elDeg : Math.max(el[b], p1.elDeg);
      continue;
    }

    for (let b = 0; b < HORIZON_BIN_COUNT; b++) {
      const az = b * HORIZON_BIN_DEG;
      const offset = dAz >= 0 ? wrapDeg360(az - az1) : wrapDeg360(az1 - az);
      if (offset <= len + 1e-9) {
        const frac = Math.min(1, offset / len);
        const val = p1.elDeg + frac * (p2.elDeg - p1.elDeg);
        el[b] = Number.isNaN(el[b]) ? val : Math.max(el[b], val);
      }
    }
  }

  return { binDeg: 0.5, el };
}

/** 采样掩膜在给定方位角处的仰角；遇到未知（NaN）返回 NaN */
export function sampleMask(mask: HorizonMask, azDeg: number): number {
  const n = mask.el.length;
  const pos = wrapDeg360(azDeg) / mask.binDeg;
  const i0 = Math.floor(pos) % n;
  const f = pos - Math.floor(pos);
  const e0 = mask.el[i0];
  if (f < 1e-9) return e0;
  const i1 = (i0 + 1) % n;
  const e1 = mask.el[i1];
  if (1 - f < 1e-9) return e1;
  if (Number.isNaN(e0) || Number.isNaN(e1)) return Number.NaN;
  return e0 + f * (e1 - e0);
}

/** 整体平移掩膜，用于方位和仰角不确定性评估 */
export function offsetMask(mask: HorizonMask, dAzDeg: number, dElDeg: number): HorizonMask {
  const el = new Array<number>(mask.el.length);
  for (let b = 0; b < mask.el.length; b++) {
    const az = b * mask.binDeg;
    const sampled = sampleMask(mask, az - dAzDeg);
    el[b] = Number.isNaN(sampled) ? Number.NaN : sampled + dElDeg;
  }
  return { binDeg: mask.binDeg, el };
}

/**
 * 手动几何模式：由若干楼栋方位段构建掩膜。
 * 默认其余方向视作 0° 水平地平线（可传入 backgroundElDeg = NaN 保留未知）。
 */
export function maskFromBoxes(
  boxes: readonly HorizonBox[],
  backgroundElDeg = 0,
): HorizonMask {
  const el = new Array<number>(HORIZON_BIN_COUNT).fill(backgroundElDeg);
  for (const box of boxes) {
    const from = wrapDeg360(box.azFromDeg);
    const span = box.azToDeg - box.azFromDeg >= 360
      ? 360
      : wrapDeg360(box.azToDeg - box.azFromDeg);
    for (let b = 0; b < HORIZON_BIN_COUNT; b++) {
      const az = b * HORIZON_BIN_DEG;
      const offset = wrapDeg360(az - from);
      if (offset <= span + 1e-9) {
        el[b] = Number.isNaN(el[b]) ? box.elTopDeg : Math.max(el[b], box.elTopDeg);
      }
    }
  }
  return { binDeg: 0.5, el };
}

/** 由对面建筑几何参数估算遮挡角范围 */
export function boxFromBuilding(input: BuildingBoxInput): HorizonBox {
  const elTopDeg = Math.atan((input.heightM - input.eyeHeightM) / input.distanceM) / DEG;
  const halfAngleDeg = Math.atan((input.widthM / 2) / input.distanceM) / DEG;
  return {
    azFromDeg: wrapDeg360(input.azCenterDeg - halfAngleDeg),
    azToDeg: wrapDeg360(input.azCenterDeg + halfAngleDeg),
    elTopDeg,
  };
}

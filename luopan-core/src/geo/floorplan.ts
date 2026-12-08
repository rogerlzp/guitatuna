/**
 * 户型几何：面积、周长、墙体朝向与受光时长。
 *
 * 范围说明：本模块只做平面几何与日照计算，**不做 AR 测量**——
 * AR 属于界面能力，本工程交付形态已锁定为「只做核心引擎 + 验证门禁」。
 * 调用方需自行提供户型多边形的平面坐标（米）。
 *
 * 坐标约定：平面坐标 x 向右、y 向上（单位：米）。
 * 图面「上」方向对应的真北方位由 northBearingDeg 给出：
 *   0  表示图面向上就是真北；
 *   90 表示图面向上是真东（此时图面向右是真南）。
 * 墙体方位角一律换算为「从真北顺时针」，与罗盘读数口径一致。
 *
 * 本模块只做几何与日照，不做任何吉凶判断。
 */

import { sunHorizontal } from '../astro/horizontal.ts';
import { sunTimes } from '../astro/horizontal.ts';
import type { DeltaTOptions } from '../astro/time.ts';

export interface PlanPoint {
  readonly x: number;
  readonly y: number;
}

export interface FloorPlanOptions {
  /** 图面 +Y 轴所指的罗盘方位（度，从真北顺时针），默认 0 */
  readonly northBearingDeg?: number;
}

/** 八方位名（从真北起，每 45 度一个） */
export const EIGHT_DIRECTIONS: readonly string[] = [
  '北', '东北', '东', '东南', '南', '西南', '西', '西北',
];

/** 方位角（度）-> 八方位名 */
export function directionName(bearingDeg: number): string {
  let b = bearingDeg % 360;
  if (b < 0) b += 360;
  return EIGHT_DIRECTIONS[Math.round(b / 45) % 8];
}

export interface Wall {
  readonly index: number;
  readonly from: PlanPoint;
  readonly to: PlanPoint;
  readonly lengthM: number;
  /** 墙体走向方位角（度，从真北顺时针） */
  readonly bearingDeg: number;
  /** 墙体外法线方位角（度，从真北顺时针）——决定这面墙朝哪边 */
  readonly outwardBearingDeg: number;
  /** 外法线方位角对应的八方位名 */
  readonly facing: string;
}

export interface FloorPlan {
  readonly points: readonly PlanPoint[];
  /** 面积（平方米） */
  readonly areaSqm: number;
  /** 周长（米） */
  readonly perimeterM: number;
  readonly walls: readonly Wall[];
  readonly northBearingDeg: number;
  /** 多边形在图面坐标下是逆时针（true）还是顺时针（false） */
  readonly counterClockwise: boolean;
}

/** 带符号面积（鞋带公式）。图面 y 向上时，正值表示逆时针。 */
export function signedArea(points: readonly PlanPoint[]): number {
  let sum = 0;
  const n = points.length;
  for (let i = 0; i < n; i++) {
    const a = points[i];
    const b = points[(i + 1) % n];
    sum += a.x * b.y - b.x * a.y;
  }
  return sum / 2;
}

/**
 * 分析户型多边形。
 *
 * @param points 顶点序列（米），首尾自动闭合，不需重复首点
 */
export function analyzeFloorPlan(
  points: readonly PlanPoint[],
  options: FloorPlanOptions = {},
): FloorPlan {
  const northBearingDeg = options.northBearingDeg ?? 0;
  if (points.length < 3) {
    throw new RangeError('analyzeFloorPlan: 多边形至少需要 3 个顶点');
  }
  const area = signedArea(points);
  const ccw = area > 0;
  const n = points.length;
  const walls: Wall[] = [];
  let perimeter = 0;
  for (let i = 0; i < n; i++) {
    const a = points[i];
    const b = points[(i + 1) % n];
    const dx = b.x - a.x;
    const dy = b.y - a.y;
    const len = Math.hypot(dx, dy);
    perimeter += len;
    if (len === 0) continue;
    // 图面方位角（从图面 +Y 起顺时针）
    const planBearing = (Math.atan2(dx, dy) * 180) / Math.PI;
    // 外法线：逆时针多边形取 (dy, -dx)，顺时针取 (-dy, dx)
    const nx = ccw ? dy : -dy;
    const ny = ccw ? -dx : dx;
    const planOutward = (Math.atan2(nx, ny) * 180) / Math.PI;
    let bearing = (planBearing + northBearingDeg) % 360;
    if (bearing < 0) bearing += 360;
    let outward = (planOutward + northBearingDeg) % 360;
    if (outward < 0) outward += 360;
    walls.push({
      index: walls.length,
      from: a,
      to: b,
      lengthM: len,
      bearingDeg: bearing,
      outwardBearingDeg: outward,
      facing: directionName(outward),
    });
  }
  return {
    points,
    areaSqm: Math.abs(area),
    perimeterM: perimeter,
    walls,
    northBearingDeg,
    counterClockwise: ccw,
  };
}

export interface WallSunlightOptions {
  /** 采样步长（分钟），默认 5 */
  readonly stepMinutes?: number;
  /** 太阳高度角低于该值不算受光（度），默认 0 */
  readonly minAltitudeDeg?: number;
  /** 当地时区偏移（小时），默认 8 */
  readonly zoneOffsetHours?: number;
  readonly deltaT?: DeltaTOptions;
}

export interface SunlightInterval {
  readonly startUtcMs: number;
  readonly endUtcMs: number;
}

export interface WallSunlight {
  readonly wallIndex: number;
  readonly facing: string;
  readonly outwardBearingDeg: number;
  /** 受光总时长（分钟） */
  readonly sunlitMinutes: number;
  readonly sunlitHours: number;
  /** 受光时段（已合并相邻采样） */
  readonly intervals: readonly SunlightInterval[];
}

/**
 * 某本地日各面墙的受光时长。
 *
 * 判定条件（同时满足）：
 *   1. 太阳高度角 > minAltitudeDeg；
 *   2. 太阳方位角与墙体外法线的夹角 < 90 度，即太阳在这面墙的正面一侧。
 *
 * 不考虑遮挡（相邻建筑、窗洞大小、墙体厚度），结果只是「几何上被太阳照到」的时长。
 * 采样步长决定时间分辨率；默认 5 分钟，因此结果精度约 ±stepMinutes。
 */
export function wallSunlight(
  walls: readonly Wall[],
  year: number,
  month: number,
  day: number,
  latitudeDeg: number,
  longitudeDeg: number,
  options: WallSunlightOptions = {},
): WallSunlight[] {
  const stepMinutes = options.stepMinutes ?? 5;
  const minAltitudeDeg = options.minAltitudeDeg ?? 0;
  const zone = options.zoneOffsetHours ?? 8;
  const dtOpts = options.deltaT ?? {};

  const dayStartUtcMs = Date.UTC(year, month - 1, day) - zone * 3600000;
  const stepMs = stepMinutes * 60000;
  const sampleCount = Math.round(86400000 / stepMs);

  const lit: boolean[][] = walls.map(() => new Array(sampleCount).fill(false));
  for (let s = 0; s < sampleCount; s++) {
    const utcMs = dayStartUtcMs + s * stepMs;
    const hp = sunHorizontal(utcMs, latitudeDeg, longitudeDeg, dtOpts);
    if (hp.altitudeDeg <= minAltitudeDeg) continue;
    for (let wi = 0; wi < walls.length; wi++) {
      let d = (hp.azimuthDeg - walls[wi].outwardBearingDeg + 180) % 360;
      if (d < 0) d += 360;
      d -= 180;
      if (Math.abs(d) < 90) lit[wi][s] = true;
    }
  }

  return walls.map((wall, wi) => {
    const intervals: SunlightInterval[] = [];
    let runStart = -1;
    for (let s = 0; s <= sampleCount; s++) {
      const on = s < sampleCount && lit[wi][s];
      if (on && runStart < 0) runStart = s;
      if (!on && runStart >= 0) {
        intervals.push({
          startUtcMs: dayStartUtcMs + runStart * stepMs,
          endUtcMs: dayStartUtcMs + s * stepMs,
        });
        runStart = -1;
      }
    }
    const sunlitMinutes = intervals.reduce((a, iv) => a + (iv.endUtcMs - iv.startUtcMs) / 60000, 0);
    return {
      wallIndex: wall.index,
      facing: wall.facing,
      outwardBearingDeg: wall.outwardBearingDeg,
      sunlitMinutes,
      sunlitHours: sunlitMinutes / 60,
      intervals,
    };
  });
}

/**
 * 某本地日的日照时长（分钟），即太阳在地平线以上的时间。
 * 与 wallSunlight 不同：这里不区分朝向，是「场地日照」。
 */
export function siteDaylightMinutes(
  year: number,
  month: number,
  day: number,
  latitudeDeg: number,
  longitudeDeg: number,
  options: { zoneOffsetHours?: number; deltaT?: DeltaTOptions } = {},
): number {
  const t = sunTimes(year, month, day, latitudeDeg, longitudeDeg, {
    zoneOffsetHours: options.zoneOffsetHours ?? 8,
    deltaT: options.deltaT,
  });
  if (t.polarDay) return 1440;
  if (t.polarNight) return 0;
  return t.dayLengthMinutes ?? 0;
}

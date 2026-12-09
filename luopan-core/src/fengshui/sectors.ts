/**
 * 方位几何层：立极点、八宫 / 二十四山扇区、点与墙的宫位归属。
 *
 * 定位：「传统风水」里唯一可核对的那一半 —— 平面几何与方位归属。
 * 本模块**只输出几何事实**（某个点在立极点的哪个方位、属于哪一宫），
 * 不做任何吉凶评断，也不给布局建议。
 *
 * 口径与 compass/luopan.ts 完全一致：
 *   八宫每 45°、二十四山每 15°，均自真北顺时针，坎宫/子山居正北（中心 0°）。
 *
 * 立极点（太极点）说明：传统做法各家不一 —— 有取户型外接矩形中心的，
 * 有取形心（面积重心）的，也有以门位、以主屋中心立极的。本引擎只实现
 * 「多边形面积形心」一种，并在 convention 里写明，避免与其它口径默默混用。
 *
 * 坐标约定沿用 geo/floorplan.ts：平面坐标 x 向右、y 向上（米），
 * northBearingDeg 给出图面 +Y 轴对应的真北方位。
 */

import { EIGHT_PALACES, TWENTY_FOUR_MOUNTAINS, normalizeBearing } from '../compass/luopan.ts';
import { signedArea, type PlanPoint, type Wall } from '../geo/floorplan.ts';

export const SECTOR_CONVENTION =
  '立极点取户型多边形面积形心；八宫每 45°、二十四山每 15°，均自真北顺时针，中心与 compass/luopan.ts 一致；' +
  '传统「立极点/太极点」另有取外接矩形中心、以门位立极等做法，本引擎只实现形心一种。';

export interface FloorPlanSectorsOptions {
  /** 图面 +Y 轴所指的罗盘方位（度，从真北顺时针），默认 0 */
  readonly northBearingDeg?: number;
}

/** 一个扇区（八宫或二十四山之一） */
export interface PlanSector {
  readonly index: number;
  readonly name: string;
  /** 扇区中心的真北方位（度） */
  readonly bearingDeg: number;
  /** 扇区中心在图面坐标下的方位（度，从图面 +Y 顺时针） */
  readonly planBearingDeg: number;
  /** 扇区半宽（度）：八宫 22.5、二十四山 7.5 */
  readonly halfWidthDeg: number;
}

export interface FloorPlanSectors {
  /** 立极点（形心），图面坐标（米） */
  readonly origin: PlanPoint;
  readonly northBearingDeg: number;
  /** 后天八卦八宫扇区（每 45°） */
  readonly palaces: readonly PlanSector[];
  /** 二十四山扇区（每 15°） */
  readonly mountains: readonly PlanSector[];
  readonly convention: string;
}

/**
 * 多边形面积形心（面积重心），图面坐标（米）。
 *
 * 退化多边形（所有顶点共线、面积为 0）退回顶点算术平均，
 * 以免除零得到 NaN。
 */
export function planPolygonCentroid(points: readonly PlanPoint[]): PlanPoint {
  const n = points.length;
  if (n < 3) throw new RangeError('planPolygonCentroid: 多边形至少需要 3 个顶点');
  const crossSum = 2 * signedArea(points);
  if (Math.abs(crossSum) < 1e-12) {
    let sx = 0;
    let sy = 0;
    for (const p of points) {
      sx += p.x;
      sy += p.y;
    }
    return { x: sx / n, y: sy / n };
  }
  let cx = 0;
  let cy = 0;
  for (let i = 0; i < n; i++) {
    const p = points[i];
    const q = points[(i + 1) % n];
    const cross = p.x * q.y - q.x * p.y;
    cx += (p.x + q.x) * cross;
    cy += (p.y + q.y) * cross;
  }
  return { x: cx / (3 * crossSum), y: cy / (3 * crossSum) };
}

/**
 * 图面两点之间的真北方位（度，从真北顺时针）。
 *
 * 图面方位角 = atan2(Δx, Δy)，即从图面 +Y 顺时针；再叠加 northBearingDeg 得真北。
 */
export function trueBearingOf(from: PlanPoint, to: PlanPoint, northBearingDeg = 0): number {
  const dx = to.x - from.x;
  const dy = to.y - from.y;
  const planBearing = (Math.atan2(dx, dy) * 180) / Math.PI;
  return normalizeBearing(planBearing + northBearingDeg);
}

/** 计算立极点与八宫 / 二十四山扇区 */
export function floorPlanSectors(
  points: readonly PlanPoint[],
  options: FloorPlanSectorsOptions = {},
): FloorPlanSectors {
  if (points.length < 3) throw new RangeError('floorPlanSectors: 多边形至少需要 3 个顶点');
  const northBearingDeg = options.northBearingDeg ?? 0;
  const origin = planPolygonCentroid(points);
  const palaces: PlanSector[] = EIGHT_PALACES.map((name, index) => {
    const bearingDeg = index * 45;
    return {
      index,
      name,
      bearingDeg,
      planBearingDeg: normalizeBearing(bearingDeg - northBearingDeg),
      halfWidthDeg: 22.5,
    };
  });
  const mountains: PlanSector[] = TWENTY_FOUR_MOUNTAINS.map((name, index) => {
    const bearingDeg = index * 15;
    return {
      index,
      name,
      bearingDeg,
      planBearingDeg: normalizeBearing(bearingDeg - northBearingDeg),
      halfWidthDeg: 7.5,
    };
  });
  return { origin, northBearingDeg, palaces, mountains, convention: SECTOR_CONVENTION };
}

/** 一个带标签的位置锚点（如房间中心、门位、家具点） */
export interface PlanAnchor {
  readonly label: string;
  readonly at: PlanPoint;
}

/** 锚点相对立极点的宫位归属 */
export interface AnchorSector {
  readonly label: string;
  /** 相对立极点的真北方位（度） */
  readonly bearingDeg: number;
  readonly palace: string;
  readonly palaceIndex: number;
  /** 锚点所在的二十四山（按方位角判定） */
  readonly mountain: string;
  readonly mountainIndex: number;
  /** 到立极点的距离（米） */
  readonly distanceM: number;
}

/** 求各锚点相对立极点的八宫 / 二十四山归属（纯几何） */
export function anchorSectors(
  anchors: readonly PlanAnchor[],
  sectors: FloorPlanSectors,
): readonly AnchorSector[] {
  return anchors.map((a) => {
    const dx = a.at.x - sectors.origin.x;
    const dy = a.at.y - sectors.origin.y;
    const bearingDeg = trueBearingOf(sectors.origin, a.at, sectors.northBearingDeg);
    const palaceIndex = Math.floor(((bearingDeg + 22.5) % 360) / 45);
    const mountainIndex = Math.floor(((bearingDeg + 7.5) % 360) / 15);
    return {
      label: a.label,
      bearingDeg,
      palace: EIGHT_PALACES[palaceIndex],
      palaceIndex,
      mountain: TWENTY_FOUR_MOUNTAINS[mountainIndex],
      mountainIndex,
      distanceM: Math.hypot(dx, dy),
    };
  });
}

/** 墙面相对立极点的宫位归属（用外法线方位角，即「这面墙朝哪一宫」） */
export interface WallSector {
  readonly wallIndex: number;
  readonly facing: string;
  readonly outwardBearingDeg: number;
  readonly palace: string;
  readonly palaceIndex: number;
  readonly mountain: string;
  readonly mountainIndex: number;
}

export function wallSectors(walls: readonly Wall[]): readonly WallSector[] {
  return walls.map((w) => {
    const b = normalizeBearing(w.outwardBearingDeg);
    const palaceIndex = Math.floor(((b + 22.5) % 360) / 45);
    const mountainIndex = Math.floor(((b + 7.5) % 360) / 15);
    return {
      wallIndex: w.index,
      facing: w.facing,
      outwardBearingDeg: b,
      palace: EIGHT_PALACES[palaceIndex],
      palaceIndex,
      mountain: TWENTY_FOUR_MOUNTAINS[mountainIndex],
      mountainIndex,
    };
  });
}

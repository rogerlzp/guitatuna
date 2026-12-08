/**
 * 罗盘：磁北读数 -> 真北方位 -> 二十四山 / 八卦定位。
 *
 * 核心关系：真北方位 = 磁北读数 + 磁偏角（东偏为正）。
 * 上海 2026 年磁偏角约 -6.53 度（西偏），因此磁北读数 0 度对应的真北方位是 353.47 度。
 *
 * 重要：本模块只做几何与方位换算，不做任何吉凶判断。
 */

import { calculateWmm } from '../wmm/wmm.ts';
import { utcMsToJd, decimalYearFromJd } from '../astro/time.ts';

/** 二十四山，按「子山居正北 0 度、顺时针每 15 度一山」排列 */
export const TWENTY_FOUR_MOUNTAINS: readonly string[] = [
  '子', '癸', '丑', '艮', '寅', '甲',
  '卯', '乙', '辰', '巽', '巳', '丙',
  '午', '丁', '未', '坤', '申', '庚',
  '酉', '辛', '戌', '乾', '亥', '壬',
];

/** 后天八卦八宫，按「坎宫居正北 0 度、顺时针每 45 度一宫」排列 */
export const EIGHT_PALACES: readonly string[] = [
  '坎', '艮', '震', '巽', '离', '坤', '兑', '乾',
];

/**
 * 二十四山分金口径。
 *
 * 说明：二十四山的边界各家略有差异。本引擎采用最通行的「每山 15 度、
 * 子山居正北、山中心落在 15 度整数倍」的口径。
 * 不同流派若采用其他分金，应通过本字段识别，而不是默默换算。
 */
export const MOUNTAIN_CONVENTION = '每山 15°，子山居正北（中心 0°），顺时针排列；山中心位于 15° 的整数倍' as const;

export interface MountainPosition {
  /** 山名 */
  readonly name: string;
  /** 序号 0-23，子为 0 */
  readonly index: number;
  /** 该山中心方位（度） */
  readonly center: number;
  /** 该山起始方位（度，含） */
  readonly start: number;
  /** 该山结束方位（度，不含） */
  readonly end: number;
  /** 相对山中心的偏移（度，-7.5 ~ 7.5） */
  readonly offsetFromCenter: number;
}

/** 把方位角归一化到 [0, 360) */
export function normalizeBearing(deg: number): number {
  let b = deg % 360;
  if (b < 0) b += 360;
  // 极小负值（如 -1e-17）加 360 后会因浮点舍入恰好等于 360，破坏 [0, 360) 约定。
  // 该情形由 scripts/gate-compass.mjs 的 E 项对拍发现。
  if (b >= 360) b = 0;
  return b;
}

/** 方位角 -> 二十四山 */
export function mountainOf(bearingDeg: number): MountainPosition {
  const b = normalizeBearing(bearingDeg);
  const index = Math.floor(((b + 7.5) % 360) / 15);
  const center = index * 15;
  // 偏移需归一化到 (-180, 180]，否则子山（中心 0°）一侧会出现 359.9 这类荒谬值
  let offset = b - center;
  if (offset > 180) offset -= 360;
  else if (offset <= -180) offset += 360;
  return {
    name: TWENTY_FOUR_MOUNTAINS[index],
    index,
    center,
    start: normalizeBearing(center - 7.5),
    end: normalizeBearing(center + 7.5),
    offsetFromCenter: offset,
  };
}

/** 方位角 -> 后天八卦宫 */
export function palaceOf(bearingDeg: number): { name: string; index: number; center: number } {
  const b = normalizeBearing(bearingDeg);
  const index = Math.floor(((b + 22.5) % 360) / 45);
  return { name: EIGHT_PALACES[index], index, center: index * 45 };
}

/**
 * 磁北读数 -> 真北方位。
 *
 * @param magneticBearingDeg 磁北读数（度）
 * @param declinationDeg 磁偏角（度），东偏为正、西偏为负
 */
export function trueBearingFromMagnetic(magneticBearingDeg: number, declinationDeg: number): number {
  return normalizeBearing(magneticBearingDeg + declinationDeg);
}

export interface LuopanReading {
  /** 磁北读数（度） */
  readonly magneticBearing: number;
  /** 磁偏角（度），东偏为正 */
  readonly declination: number;
  /** 真北方位（度） */
  readonly trueBearing: number;
  /** 校正量（度）= 真北 - 磁北 */
  readonly correction: number;
  readonly mountain: MountainPosition;
  readonly palace: { name: string; index: number; center: number };
  /** 磁偏角来源说明；App 内必须原样展示，不得暗示官方背书 */
  readonly declinationSource: string;
  /** 水平磁场强度 (nT) */
  readonly horizontalIntensityNt: number;
  /** 磁极附近，罗盘读数不可靠 */
  readonly inBlackoutZone: boolean;
  /** 罗盘精度可能下降 */
  readonly inCautionZone: boolean;
  /** 所用 WMM 模型的有效区间 */
  readonly modelValidRange: { start: number; end: number };
  /** 是否在模型有效区间内；false 表示已外推 */
  readonly withinModelLifespan: boolean;
}

export interface LuopanOptions {
  /** 海拔（公里），默认 0 */
  readonly altitudeKm?: number;
  /** 允许在 WMM 有效区间外外推（默认 false，会抛错） */
  readonly allowDateOutsideLifespan?: boolean;
}

/**
 * 磁偏角数据来源说明。
 *
 * 合规要求：必须在 App 内标明数据来源，且不得暗示 NOAA 官方背书。
 * （美国法典 17 U.S.C. 403 禁止未经授权使用联邦机构标识暗示背书。）
 */
export const DECLINATION_SOURCE =
  '磁偏角由本软件依据 NOAA WMM2025 地磁模型自行计算，非 NOAA 官方发布数据，亦不代表 NOAA 认可本软件。';

/**
 * 完整罗盘读数：磁北读数 + 位置 + 时间 -> 真北方位与二十四山定位。
 *
 * @param magneticBearingDeg 磁北读数（度）
 * @param latitude 纬度（度，北纬为正）
 * @param longitude 经度（度，东经为正）
 * @param utcMs 观测时刻（Unix 毫秒，UTC）
 */
export function luopanReading(
  magneticBearingDeg: number,
  latitude: number,
  longitude: number,
  utcMs: number,
  options: LuopanOptions = {},
): LuopanReading {
  const decimalYear = decimalYearFromJd(utcMsToJd(utcMs));
  const wmm = calculateWmm(latitude, longitude, options.altitudeKm ?? 0, decimalYear, {
    allowDateOutsideLifespan: options.allowDateOutsideLifespan,
  });
  const trueBearing = trueBearingFromMagnetic(magneticBearingDeg, wmm.declination);
  return {
    magneticBearing: normalizeBearing(magneticBearingDeg),
    declination: wmm.declination,
    trueBearing,
    correction: wmm.declination,
    mountain: mountainOf(trueBearing),
    palace: palaceOf(trueBearing),
    declinationSource: DECLINATION_SOURCE,
    horizontalIntensityNt: wmm.h,
    inBlackoutZone: wmm.inBlackoutZone,
    inCautionZone: wmm.inCautionZone,
    modelValidRange: { start: 2025.0, end: 2030.0 },
    withinModelLifespan: decimalYear >= 2025.0 && decimalYear <= 2030.0,
  };
}

/**
 * 真太阳时与排盘用本地时间。
 *
 * 八字排盘要先回答一个问题：「用哪个时间定日柱和时柱？」常见三种口径：
 *   beijing    直接用北京时间（UTC+8），不做任何修正；
 *   mean-solar 平太阳时 = 北京时间 + 经度修正（相对东经 120 度）；
 *   true-solar 真太阳时 = 平太阳时 + 均时差。
 *
 * 这三种口径会给出不同的结果，尤其是时柱（一个时辰 2 小时，
 * 经度差 15 度就是 1 小时）。因此本模块把口径作为显式参数，
 * 并把所用的修正量一并返回，供上层如实展示与复核。
 */

import { equationOfTimeMinutes } from './sun.ts';
import { jdUtcToJde, utcMsToJd, type DeltaTOptions, type DeltaTResult } from './time.ts';

export type TimeBase = 'beijing' | 'mean-solar' | 'true-solar';

export interface WallClock {
  readonly year: number;
  readonly month: number; // 1-12
  readonly day: number; // 1-31
  readonly hour: number; // 0-23
  readonly minute: number; // 0-59
  readonly second: number; // 0-59
}

export interface TrueSolarTimeOptions {
  /** 时间口径，默认 'true-solar' */
  readonly timeBase?: TimeBase;
  /** ΔT 口径，透传给均时差计算 */
  readonly deltaT?: DeltaTOptions;
}

export interface TrueSolarTimeResult {
  /** 排盘用的本地墙钟时间（已按口径修正） */
  readonly wallClock: WallClock;
  /** 原始输入时刻（Unix 毫秒，UTC），未做任何修正 */
  readonly utcMs: number;
  readonly timeBase: TimeBase;
  /** 出生地经度（度，东经为正） */
  readonly longitude: number;
  /** 经度修正（分钟）= (经度 - 120) × 4；beijing 口径下为 0 */
  readonly longitudeCorrectionMinutes: number;
  /** 均时差（分钟）；非 true-solar 口径下为 0 */
  readonly equationOfTimeMinutes: number;
  /** 相对北京时间的总修正（分钟） */
  readonly totalCorrectionMinutes: number;
  /** 计算均时差时所用的 ΔT */
  readonly deltaT: DeltaTResult;
}

const BEIJING_OFFSET_MS = 8 * 3600 * 1000;
/** 北京时间所依据的中央经线：东经 120 度 */
const BEIJING_MERIDIAN = 120;
/** 经度每 1 度 = 4 分钟 */
const MINUTES_PER_DEGREE = 4;

/**
 * 求排盘用本地时间。
 *
 * @param utcMs 出生时刻（Unix 毫秒，UTC）
 * @param longitude 出生地经度（度，东经为正）
 */
export function trueSolarTime(
  utcMs: number,
  longitude: number,
  options: TrueSolarTimeOptions = {},
): TrueSolarTimeResult {
  const timeBase = options.timeBase ?? 'true-solar';
  const conv = jdUtcToJde(utcMsToJd(utcMs), options.deltaT);
  const eot = equationOfTimeMinutes(conv.jde);

  let longitudeCorrection = 0;
  let eotApplied = 0;
  if (timeBase === 'mean-solar' || timeBase === 'true-solar') {
    longitudeCorrection = (longitude - BEIJING_MERIDIAN) * MINUTES_PER_DEGREE;
  }
  if (timeBase === 'true-solar') {
    eotApplied = eot;
  }
  const total = longitudeCorrection + eotApplied;

  // 墙钟读数 = UTC + 8 小时 + 修正；用 UTC 字段取值即得到「钟面时间」
  const wallMs = utcMs + BEIJING_OFFSET_MS + total * 60000;
  const d = new Date(wallMs);

  return {
    wallClock: {
      year: d.getUTCFullYear(),
      month: d.getUTCMonth() + 1,
      day: d.getUTCDate(),
      hour: d.getUTCHours(),
      minute: d.getUTCMinutes(),
      second: d.getUTCSeconds(),
    },
    utcMs,
    timeBase,
    longitude,
    longitudeCorrectionMinutes: longitudeCorrection,
    equationOfTimeMinutes: eotApplied,
    totalCorrectionMinutes: total,
    deltaT: conv.deltaT,
  };
}

/** 把墙钟时间格式化为 ISO 风格字符串（不含时区），便于导出与展示 */
export function formatWallClock(w: WallClock): string {
  const p = (n: number, len = 2) => String(n).padStart(len, '0');
  return p(w.year, 4) + '-' + p(w.month) + '-' + p(w.day) + ' ' + p(w.hour) + ':' + p(w.minute) + ':' + p(w.second);
}

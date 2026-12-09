/**
 * 农历（夏历）编算。
 *
 * 规则按通行表述实现（对应 GB/T 33661-2017《农历的编算和颁行》的核心内容）：
 *   1. 朔日为月首：包含朔时刻的北京时间日期为初一。
 *      判定用的是北京时间的日界（00:00），不是朔时刻本身——
 *      朔在初一 20:52 时，初一当天 10:00 也属初一。
 *   2. 冬至所在的农历月为十一月。
 *   3. 相邻两个十一月之间若有 13 个农历月，则其中第一个不含中气的月为闰月。
 *   4. 中气 = 太阳视黄经为 30 度整数倍的节气；节 = 视黄经 ≡ 15 (mod 30) 的节气。
 *
 * 与标准原文的逐条核对记录在 docs/lunar-rules-sources.md。
 * 若核对发现本文件与原文不一致，以原文为准修正本文件——不要在这里「就近取整」。
 *
 * 时间口径：日界时钟可配置（dayBoundaryClock：utc+8 / beijing-lmt / historical），默认 utc+8。
 *   历史段官方历书用北京地方平太阳时作日界（依据等级：二手，见 dayBoundary 注释），
 *   与现代口径在朔贴近午夜时可差一天；引擎对这类月份置 boundarySensitive=true。
 * ΔT 口径可配置，并随每个朔时刻返回其可靠性。
 *
 * 本模块只做历法编算，不含任何吉凶判断。
 */

import { apparentSolarLongitudeDeg } from '../astro/sun.ts';
import { searchSolarLongitudeJde } from '../astro/solar-terms.ts';
import { searchElongationJde, searchElongationBackwardJde } from '../astro/moon.ts';
import {
  jdeToJdUtc,
  jdUtcToJde,
  jdToUtcMs,
  utcMsToJd,
  SECONDS_PER_DAY,
  type DeltaTOptions,
  type DeltaTResult,
} from '../astro/time.ts';

/** 北京标准时（东经 120 度，UTC+8）相对 UTC 的偏移（天） */
const BEIJING_OFFSET_DAYS = 8 / 24;

/**
 * 北京地方平太阳时（东经 116 度 25 分 = 116.4167 度）相对 UTC 的偏移（天）。
 *
 * 换算：116.4167 度 × 4 分钟/度 = 465.667 分钟 = 7 小时 45 分 40 秒，
 * 比 UTC+8 早 14 分 20 秒（860 秒）。
 *
 * 依据等级：**二手**。清末民初官方历书以北京地方时为准，民国二年（1913 年）
 * 预编次年历书时改用平太阳时——见百度百科「北京时间」条目转引《中国近代天文事迹》。
 * 未取得一手文献（历书原本或天文台说明），也未取得香港天文台对历史段口径的任何说明。
 */
const BEIJING_LMT_OFFSET_DAYS = (7 * 3600 + 45 * 60 + 40) / 86400;

export interface CivilDate {
  readonly year: number;
  readonly month: number;
  readonly day: number;
}

/** 儒略日（UTC）-> 北京时间的公历日期 */
export function beijingDateOfJdUtc(jdUtc: number): CivilDate {
  const d = new Date(jdToUtcMs(jdUtc + BEIJING_OFFSET_DAYS));
  return { year: d.getUTCFullYear(), month: d.getUTCMonth() + 1, day: d.getUTCDate() };
}

/**
 * 北京时间的「日序」（整数）。
 *
 * 儒略日以正午为界，加 0.5 后日界落在 00:00；再加 8/24 换成北京时间。
 * 北京时间 2000-01-01 的日序为 2451545。
 */
export function beijingDayNumber(jdUtc: number): number {
  return Math.floor(jdUtc + BEIJING_OFFSET_DAYS + 0.5);
}

/** 日序 -> 北京时间的公历日期 */
export function civilDateOfDayNumber(dayNumber: number): CivilDate {
  return beijingDateOfJdUtc(dayNumber - 0.5 - BEIJING_OFFSET_DAYS);
}

/**
 * 日界口径：判定「哪个民用日包含某一天文时刻」所用的时钟。
 *
 * utc+8        北京标准时（东经 120 度）。GB/T 33661-2017 的现代口径，引擎默认。
 * beijing-lmt  北京地方平太阳时（东经 116 度 25 分），比 UTC+8 早 14 分 20 秒。
 *              历史官方历书口径；对全部年份一律套用，不含任何年份判断。
 * historical   切换年之前用 beijing-lmt，之后用 utc+8（见 lmtUntilYear）。
 *
 * 三种口径在朔或中气落在日界附近 14 分 20 秒内时给出不同的初一，
 * 因此做成显式参数而不是隐藏常量。
 *
 * 命名注意：八字排盘（src/cal/ganzhi.ts）已有一个 dayBoundary，指「子时是否换日」；
 * 与这里的「用哪个时钟定日界」不是同一个概念，故本模块一律用 dayBoundaryClock。
 */
export type DayBoundaryClock = 'utc+8' | 'beijing-lmt' | 'historical';

/**
 * historical 口径的默认切换年。
 *
 * **未经一手确认**：1929 这个年份来自第三方实现（recatools.com）的做法说明，
 * 百度百科转引的《中国近代天文事迹》则给出 1913 年改用平太阳时、1918 年中央观象台
 * 提出五时区、1939 年内政部标准时间会议确认等不同节点。
 * 引擎不替调用方做这个判断：门禁 scripts/gate-lunar-hko.mjs --scan 会列出
 * 各候选切换年的全量对拍结果，由调用方自行选择。
 */
export const DEFAULT_LMT_UNTIL_YEAR = 1929;

/**
 * 引擎默认日界时钟。
 *
 * 改动它会同时改变门禁清单的适用范围：scripts/gate-culture.mjs 的已知偏差清单
 * 是按 utc+8 冻结的，脚本启动时会断言本常量仍为 'utc+8'，否则直接失败。
 */
export const DEFAULT_DAY_BOUNDARY_CLOCK: DayBoundaryClock = 'utc+8';

/** 解析某时刻实际采用的日界偏移（天） */
export function dayBoundaryOffsetDays(jdUtc: number, options: LunarOptions = {}): number {
  const boundary = options.dayBoundaryClock ?? DEFAULT_DAY_BOUNDARY_CLOCK;
  if (boundary === 'beijing-lmt') return BEIJING_LMT_OFFSET_DAYS;
  if (boundary === 'utc+8') return BEIJING_OFFSET_DAYS;
  const until = options.lmtUntilYear ?? DEFAULT_LMT_UNTIL_YEAR;
  // 切换年本身没有一手依据；这里用 UTC+8 的年份做近似判定。
  return beijingDateOfJdUtc(jdUtc).year < until ? BEIJING_LMT_OFFSET_DAYS : BEIJING_OFFSET_DAYS;
}

/**
 * 按所选日界口径求「日序」（整数）。
 *
 * 日序轴本身不变：两种时钟的日序共用同一套整数编号，
 * 2000-01-01 的日序恒为 2451545，civilDateOfDayNumber 对两者同样适用；
 * 不同的只是「同一时刻落在哪个日序上」。
 */
export function dayNumberOfJdUtc(jdUtc: number, options: LunarOptions = {}): number {
  return Math.floor(jdUtc + dayBoundaryOffsetDays(jdUtc, options) + 0.5);
}

/** 取出「节气日期」实际生效的口径（未单独指定时沿用月首口径） */
function termOptionsOf(options: LunarOptions): LunarOptions {
  return options.termDayBoundaryClock === undefined
    ? options
    : { ...options, dayBoundaryClock: options.termDayBoundaryClock };
}

/**
 * 按节气日期口径求「日序」。
 *
 * 与 dayNumberOfJdUtc 的区别只在用哪个时钟；日序轴相同。
 */
export function termDayNumberOfJdUtc(jdUtc: number, options: LunarOptions = {}): number {
  return dayNumberOfJdUtc(jdUtc, termOptionsOf(options));
}

/**
 * 中气归属口径。
 *
 * instant     中气时刻落在 [朔, 下一朔) 区间内即归属该月；冬至所在月同理。
 * beijing-day 中气的北京时间日期落在 [初一, 下月初一) 内即归属该月；冬至所在月同理。
 *
 * 两种口径在朔或中气紧贴北京午夜时可能给出不同结果，因此做成显式参数而不是隐藏常量。
 *
 * 引擎默认用 beijing-day，依据是与香港天文台官方对照表 1901-1921 的实测对拍：
 *   beijing-day 月名不一致 0 处；instant 有 6 处闰月编号错误（1903/1917/1919）。
 * 典型反例：2025 年处暑与下一个朔同落在北京时间 8 月 23 日，
 * instant 把处暑算进前一个月，于是把闰六月错成闰七月。
 * 对拍脚本见 scripts/gate-lunar-hko.mjs。
 */
export type ZhongqiRule = 'instant' | 'beijing-day';

/** 中气归属默认口径：按北京时间日判定（GB/T 33661-2017 的现代口径）。 */
export const DEFAULT_ZHONGQI_RULE: ZhongqiRule = 'beijing-day';

/**
 * 朔时刻距北京时间午夜不足该秒数时，把该月首标记为 ambiguous。
 * 默认 30 秒：月球黄经模型误差约 10 角秒，折合朔望时刻约 20 秒，再留一点余量。
 */
export const DEFAULT_AMBIGUITY_SECONDS = 30;

export interface LunarOptions {
  readonly deltaT?: DeltaTOptions;
  readonly zhongqiRule?: ZhongqiRule;
  /** 日界时钟，默认 'utc+8'（GB/T 33661-2017 的现代口径）。 */
  readonly dayBoundaryClock?: DayBoundaryClock;
  /** 仅 dayBoundaryClock='historical' 时生效：公历年号小于该值时用北京地方平太阳时。 */
  readonly lmtUntilYear?: number;
  /**
   * 节气（中气 / 冬至）**日期**所用的日界时钟；不传则沿用 dayBoundaryClock。
   *
   * 为什么要与月首分开：全量对拍显示香港天文台历史段的月首与节气日期**用了不同约定**——
   * 1901-1928 的月首按北京地方平太阳时定日（1914/1916/1920 三处），
   * 而同一时段的节气日期按 UTC+8 定日（1909/1911/1912/1913 共 4 处若改用地方时反而错）。
   * 两者无法用单一时钟同时复现，因此拆成两个显式口径。
   * 证据见 docs/lunar-rules-sources.md §1.5。
   */
  readonly termDayBoundaryClock?: DayBoundaryClock;
  /**
   * 朔时刻距北京时间午夜不足该秒数时，把该月首标记为 ambiguous。
   * 默认 30 秒：月球黄经模型误差约 10 角秒，折合朔望时刻约 20 秒，再留一点余量。
   */
  readonly ambiguitySeconds?: number;
}

export interface LunarMonth {
  /** 朔时刻（UTC 儒略日） */
  readonly startJdUtc: number;
  /** 朔时刻（Unix 毫秒） */
  readonly startUtcMs: number;
  /** 初一的北京时间日序 */
  readonly startDayNumber: number;
  /** 该月天数（29 或 30） */
  readonly dayCount: number;
  /** 初一的公历日期（北京时间） */
  readonly startDate: CivilDate;
  /** 农历年（用公历年号表示，如 2026） */
  readonly lunarYear: number;
  /** 月号 1..12（闰月与前一月同号） */
  readonly monthNumber: number;
  /** 是否闰月 */
  readonly isLeap: boolean;
  /** 该月是否含中气 */
  readonly containsZhongqi: boolean;
  /** 把朔时刻换算到 UTC 时所用的 ΔT */
  readonly deltaT: DeltaTResult;
  /** 朔时刻距最近一个北京时间午夜的秒数 */
  readonly secondsToNearestMidnight: number;
  /** 月首判定存在歧义（模型精度不足以断定初一是哪一天） */
  readonly ambiguous: boolean;
  /** 歧义时另一种可能的初一（否则为 null） */
  readonly alternativeStartDayNumber: number | null;
  /** 本月实际采用的日界时钟（historical 口径下按年份解析后的结果） */
  readonly dayBoundaryClock: 'utc+8' | 'beijing-lmt';
  /** historical 口径实际生效的切换年；其余口径为 null。导出时必须带上，否则结果不可复现。 */
  readonly lmtUntilYear: number | null;
  /** 本月中气 / 冬至日期实际采用的日界时钟 */
  readonly termDayBoundaryClock: 'utc+8' | 'beijing-lmt';
  /** 两种日界口径给出不同的初一时为 true（朔落在日界附近 14 分 20 秒内） */
  readonly boundarySensitive: boolean;
  /** 另一种日界口径下的初一日序（不敏感时为 null） */
  readonly altBoundaryStartDayNumber: number | null;
}

/** 冬至（视黄经 270 度）在公历 solarYear 年 12 月的 JDE */
function winterSolsticeJde(solarYear: number, dtOpts: DeltaTOptions): number {
  const jde = jdUtcToJde(utcMsToJd(Date.UTC(solarYear, 11, 1)), dtOpts).jde;
  return searchSolarLongitudeJde(270, jde, 60);
}

/**
 * [fromJde, toJde] 区间内全部中气时刻（JDE，升序）。
 *
 * 迭代上限按区间长度推算，而不是写死常数：早期版本写死 2000 次，
 * 在 1901-2100 这种 200 年区间上会静默截断（需要约 2400 个中气），
 * 导致最后 30 年的月份全部被误判为「无中气」，闰月位置随之错乱。
 * 现在超限直接抛错，不再静默返回残缺结果。
 */
function zhongqiJdeList(fromJde: number, toJde: number): number[] {
  const out: number[] = [];
  let cursor = fromJde;
  // 中气间隔约 30.4 天；按 28 天估一个保守上限
  const maxCount = Math.ceil((toJde - fromJde) / 28) + 16;
  let i = 0;
  while (true) {
    if (i++ > maxCount) {
      throw new RangeError(
        'zhongqiJdeList: 迭代次数超过 ' + maxCount + '，中气列表可能被截断（区间 ' +
        fromJde.toFixed(2) + ' ~ ' + toJde.toFixed(2) + '）',
      );
    }
    const lon = apparentSolarLongitudeDeg(cursor);
    let target = Math.ceil(lon / 30) * 30;
    if (target <= lon) target += 30;
    const jde = searchSolarLongitudeJde(target % 360, cursor, 40);
    if (jde > toJde) break;
    out.push(jde);
    cursor = jde + 1;
  }
  return out;
}

/**
 * 编算 [fromSolarYear, toSolarYear] 这些农历年所涉及的全部农历月。
 *
 * 返回的月份序列覆盖「包含 fromSolarYear-1 年 12 月冬至的十一月」到
 * 「包含 toSolarYear+1 年 12 月冬至的十一月」为止，
 * 因此调用方拿到的是一段连续、已编号的月份表，可直接二分查找。
 */
export function buildLunarMonths(
  fromSolarYear: number,
  toSolarYear: number,
  options: LunarOptions = {},
): LunarMonth[] {
  const dtOpts = options.deltaT ?? {};
  const ambiguitySeconds = options.ambiguitySeconds ?? DEFAULT_AMBIGUITY_SECONDS;
  const zhongqiRule = options.zhongqiRule ?? DEFAULT_ZHONGQI_RULE;

  const wsFirst = winterSolsticeJde(fromSolarYear - 1, dtOpts);
  const wsLast = winterSolsticeJde(toSolarYear + 1, dtOpts);

  // 1) 朔时刻序列：从「包含 wsFirst 的月」起，到第一个晚于 wsLast 的朔为止
  //    （多出的这一个朔用来确定最后一个月的天数）
  const newMoonsAll: number[] = [];
  let cur = searchElongationBackwardJde(0, wsFirst, 40, 1);
  newMoonsAll.push(cur);
  while (cur <= wsLast) {
    cur = searchElongationJde(0, cur + 1, 40, 1);
    newMoonsAll.push(cur);
  }

  // 1b) 首月必须正好是「含冬至之月」（十一月）。
  //
  // 冬至**时刻**可能早于同一北京日内的朔时刻（如 2014-12-22 冬至 07:03、朔 09:36
  // 北京时间）。按时刻回溯取「朔 ≤ 冬至时刻」会把序列首月取成前一个月（十月），
  // 此后所有月号整体偏移一位——且偏移随调用区间不同而不同：
  // 查询日落在公历跨年两侧时，同一农历月会被编成两个月号。
  // 因此按所选中气归属口径，取冬至**日期**落在其 [初一, 下月初一) 内的那个月作首月。
  const convsAll = newMoonsAll.map((jde) => jdeToJdUtc(jde, dtOpts));
  const startDayAll = convsAll.map((c) => dayNumberOfJdUtc(c.jdUtc, options));
  let firstIdx = 0;
  if (zhongqiRule !== 'instant') {
    const wsDay = termDayNumberOfJdUtc(jdeToJdUtc(wsFirst, dtOpts).jdUtc, options);
    for (let k = 0; k < startDayAll.length - 1; k++) {
      if (startDayAll[k] <= wsDay && wsDay < startDayAll[k + 1]) { firstIdx = k; break; }
    }
  }
  const newMoons = newMoonsAll.slice(firstIdx);
  const convs = convsAll.slice(firstIdx);
  const startDay = startDayAll.slice(firstIdx);
  const monthCount = newMoons.length - 1;

  // 2) 中气时刻
  const zhongqi = zhongqiJdeList(newMoons[0] - 1, newMoons[monthCount] + 1);
  const zhongqiDay = zhongqi.map((jde) => termDayNumberOfJdUtc(jdeToJdUtc(jde, dtOpts).jdUtc, options));

  const containsZhongqi: boolean[] = [];
  for (let k = 0; k < monthCount; k++) {
    let has = false;
    if (zhongqiRule === 'instant') {
      for (const z of zhongqi) {
        if (z >= newMoons[k] && z < newMoons[k + 1]) { has = true; break; }
      }
    } else {
      for (const d of zhongqiDay) {
        if (d >= startDay[k] && d < startDay[k + 1]) { has = true; break; }
      }
    }
    containsZhongqi.push(has);
  }

  // 3) 冬至所在月的序号（十一月锚点）
  const anchors: number[] = [];
  for (let y = fromSolarYear - 1; y <= toSolarYear + 1; y++) {
    const ws = y === fromSolarYear - 1 ? wsFirst : y === toSolarYear + 1 ? wsLast : winterSolsticeJde(y, dtOpts);
    let idx = -1;
    if (zhongqiRule === 'instant') {
      for (let k = 0; k < monthCount; k++) {
        if (ws >= newMoons[k] && ws < newMoons[k + 1]) { idx = k; break; }
      }
    } else {
      const d = termDayNumberOfJdUtc(jdeToJdUtc(ws, dtOpts).jdUtc, options);
      for (let k = 0; k < monthCount; k++) {
        if (d >= startDay[k] && d < startDay[k + 1]) { idx = k; break; }
      }
    }
    if (idx >= 0) anchors.push(idx);
  }

  // 4) 置闰：相邻两个十一月之间有 13 个月时，取其中第一个无中气之月
  const leapFlag: boolean[] = new Array(monthCount).fill(false);
  for (let a = 0; a + 1 < anchors.length; a++) {
    const i = anchors[a];
    const j = anchors[a + 1];
    if (j - i === 13) {
      for (let k = i + 1; k < j; k++) {
        if (!containsZhongqi[k]) { leapFlag[k] = true; break; }
      }
    }
  }

  // 5) 编号：从十一月起，12 之后回到 1 并进入下一个农历年；闰月沿用前一月月号
  const months: LunarMonth[] = [];
  let num = 11;
  let year = fromSolarYear - 1;
  for (let k = 0; k < monthCount; k++) {
    if (k > 0 && !leapFlag[k]) {
      num = num === 12 ? 1 : num + 1;
      if (num === 1) year += 1;
    }
    const c = convs[k];
    const offset = dayBoundaryOffsetDays(c.jdUtc, options);
    const x = c.jdUtc + 0.5 + offset;
    const frac = x - Math.floor(x);
    const dist = Math.min(frac, 1 - frac) * SECONDS_PER_DAY;
    const ambiguous = dist < ambiguitySeconds;
    const otherOffset = offset === BEIJING_OFFSET_DAYS ? BEIJING_LMT_OFFSET_DAYS : BEIJING_OFFSET_DAYS;
    const altBoundaryStart = Math.floor(c.jdUtc + 0.5 + otherOffset);
    const boundarySensitive = altBoundaryStart !== startDay[k];
    const termOffset = dayBoundaryOffsetDays(c.jdUtc, termOptionsOf(options));
    months.push({
      startJdUtc: c.jdUtc,
      startUtcMs: jdToUtcMs(c.jdUtc),
      startDayNumber: startDay[k],
      dayCount: startDay[k + 1] - startDay[k],
      startDate: civilDateOfDayNumber(startDay[k]),
      lunarYear: year,
      monthNumber: num,
      isLeap: leapFlag[k],
      containsZhongqi: containsZhongqi[k],
      deltaT: c.deltaT,
      secondsToNearestMidnight: dist,
      ambiguous,
      alternativeStartDayNumber: ambiguous ? startDay[k] + (frac < 0.5 ? -1 : 1) : null,
      dayBoundaryClock: offset === BEIJING_OFFSET_DAYS ? 'utc+8' : 'beijing-lmt',
      termDayBoundaryClock: termOffset === BEIJING_OFFSET_DAYS ? 'utc+8' : 'beijing-lmt',
      lmtUntilYear:
        options.dayBoundaryClock === 'historical'
          ? (options.lmtUntilYear ?? DEFAULT_LMT_UNTIL_YEAR)
          : null,
      boundarySensitive,
      altBoundaryStartDayNumber: boundarySensitive ? altBoundaryStart : null,
    });
  }
  return months;
}

const monthCache = new Map<string, LunarMonth[]>();

function monthsAround(solarYear: number, options: LunarOptions): LunarMonth[] {
  const from = solarYear - 1;
  const to = solarYear + 1;
  const key = JSON.stringify([
    from,
    to,
    options.deltaT ?? null,
    options.ambiguitySeconds ?? null,
    options.zhongqiRule ?? null,
    options.dayBoundaryClock ?? null,
    options.lmtUntilYear ?? null,
    options.termDayBoundaryClock ?? null,
  ]);
  let months = monthCache.get(key);
  if (!months) {
    months = buildLunarMonths(from, to, options);
    monthCache.set(key, months);
  }
  return months;
}

/** 在月份表里按北京日序二分查找所属月份 */
function monthOfDayNumber(day: number, months: LunarMonth[]): LunarMonth {
  let lo = 0;
  let hi = months.length - 1;
  while (lo < hi) {
    const mid = (lo + hi + 1) >> 1;
    if (months[mid].startDayNumber <= day) lo = mid; else hi = mid - 1;
  }
  const m = months[lo];
  if (day < m.startDayNumber || day >= m.startDayNumber + m.dayCount) {
    throw new RangeError('lunar: 日序 ' + day + ' 不在已编算的月份范围内');
  }
  return m;
}

export interface LunarDate {
  readonly lunarYear: number;
  /** 月号 1..12 */
  readonly monthNumber: number;
  /** 农历日 1..30 */
  readonly lunarDay: number;
  readonly isLeapMonth: boolean;
  /** 该月总天数 */
  readonly monthDayCount: number;
  readonly month: LunarMonth;
  /** 同一时刻的北京时间公历日期 */
  readonly beijingDate: CivilDate;
}

/**
 * 公历时刻 -> 农历日期。
 *
 * 注意判定依据是北京时间的日：同一北京日内无论时刻早于还是晚于朔时刻，都属初一。
 */
export function lunarDateFromUtc(utcMs: number, options: LunarOptions = {}): LunarDate {
  const jdUtc = utcMsToJd(utcMs);
  const day = dayNumberOfJdUtc(jdUtc, options);
  const beijingDate = beijingDateOfJdUtc(jdUtc);
  const months = monthsAround(beijingDate.year, options);
  const m = monthOfDayNumber(day, months);
  return {
    lunarYear: m.lunarYear,
    monthNumber: m.monthNumber,
    lunarDay: day - m.startDayNumber + 1,
    isLeapMonth: m.isLeap,
    monthDayCount: m.dayCount,
    month: m,
    beijingDate,
  };
}

/**
 * 由北京日序直接查农历日期。
 *
 * 用途：排盘用时间可能已被真太阳时修正，此时「哪一天」应按修正后的墙钟日期判定，
 * 而不是按原始 UTC 时刻的北京日期判定。
 */
export function lunarDateFromDayNumber(dayNumber: number, options: LunarOptions = {}): LunarDate {
  const beijingDate = civilDateOfDayNumber(dayNumber);
  const months = monthsAround(beijingDate.year, options);
  const m = monthOfDayNumber(dayNumber, months);
  return {
    lunarYear: m.lunarYear,
    monthNumber: m.monthNumber,
    lunarDay: dayNumber - m.startDayNumber + 1,
    isLeapMonth: m.isLeap,
    monthDayCount: m.dayCount,
    month: m,
    beijingDate,
  };
}

/**
 * 查某个农历月的初一（公历日期与日序）。
 *
 * @param lunarYear 农历年
 * @param monthNumber 月号 1..12
 * @param isLeap 是否闰月
 * @returns 找不到（该年没有这个闰月）时返回 null
 */
export function findLunarMonth(
  lunarYear: number,
  monthNumber: number,
  isLeap: boolean,
  options: LunarOptions = {},
): LunarMonth | null {
  const months = monthsAround(lunarYear, options);
  for (const m of months) {
    if (m.lunarYear === lunarYear && m.monthNumber === monthNumber && m.isLeap === isLeap) return m;
  }
  return null;
}

/** 某个农历年的正月初一（春节）所在的农历月 */
export function lunarNewYearMonth(lunarYear: number, options: LunarOptions = {}): LunarMonth {
  const m = findLunarMonth(lunarYear, 1, false, options);
  if (!m) {
    throw new RangeError('lunar: 未找到农历 ' + lunarYear + ' 年正月');
  }
  return m;
}

/** 某个农历年腊月的最后一天（除夕）所在的北京日序 */
export function lunarNewYearEveDayNumber(lunarYear: number, options: LunarOptions = {}): number {
  const m = findLunarMonth(lunarYear, 12, false, options);
  if (!m) {
    throw new RangeError('lunar: 未找到农历 ' + lunarYear + ' 年腊月');
  }
  return m.startDayNumber + m.dayCount - 1;
}

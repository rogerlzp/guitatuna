/**
 * 干支历与八字排盘。
 *
 * 本模块只做历法与干支换算，不做任何吉凶判断、格局推断或运势预测。
 *
 * 排盘结果强依赖口径，因此每一个口径都是显式参数，并原样写进结果：
 *   timeBase         排盘用时间：beijing | mean-solar | true-solar
 *   yearBoundary     年柱换年：lichun（立春）| chunjie（春节）
 *   dayBoundary      日柱换日：midnight（00:00）| zi-hour（23:00 子时初）
 *   lateZiStem       23:00-24:00 子时的时干用哪一天的日干：same-day | next-day
 *   zhongqiRule      农历中气归属口径（透传给 lunar.ts）
 *   dayBoundaryClock 农历日界时钟（透传给 lunar.ts）：utc+8 | beijing-lmt | historical
 *                    注意与本模块的 dayBoundary（子时是否换日）不是同一个概念
 *   ambiguitySeconds 距边界不足该秒数时标记歧义，并给出另一种结果
 *
 * 口径出处：
 *   1984 甲子年锚点、春节换年：GB/T 33661-2017 第 6.1.1 条
 *   立春换年：《千里命稿》（韦千里）
 *   五虎遁（年上起月）、五鼠遁（日上起时）：《三命通会·论遁月时》《千里命稿》
 *   日干支连续计数：紫金山天文台《1900-2025年日历》逐日纪日干支，14 个锚点全部一致
 *   详见 docs/lunar-rules-sources.md 与 docs/gate-data-sources.md
 */

import { trueSolarTime, type TimeBase, type TrueSolarTimeResult } from '../astro/true-solar-time.ts';
import { jieBracketAround, searchSolarLongitudeJde, type SolarTermInstant } from '../astro/solar-terms.ts';
import {
  lunarDateFromDayNumber,
  findLunarMonth,
  DEFAULT_LMT_UNTIL_YEAR,
  type DayBoundaryClock,
  type LunarDate,
  type LunarOptions,
  type ZhongqiRule,
} from './lunar.ts';
import {
  jdUtcToJde,
  jdeToJdUtc,
  utcMsToJd,
  jdToUtcMs,
  type DeltaTOptions,
  type DeltaTResult,
} from '../astro/time.ts';
import { HIDDEN_STEMS_BY_BRANCH, HIDDEN_STEM_ORDER } from './zanggan.ts';

export const STEMS = ["甲", "乙", "丙", "丁", "戊", "己", "庚", "辛", "壬", "癸"] as const;
export const BRANCHES = ["子", "丑", "寅", "卯", "辰", "巳", "午", "未", "申", "酉", "戌", "亥"] as const;

/** 六十甲子表，下标 0 = 甲子 */
export const SEXAGENARY: readonly string[] = (() => {
  const out: string[] = [];
  for (let i = 0; i < 60; i++) out.push(STEMS[i % 10] + BRANCHES[i % 12]);
  return out;
})();

/** 干支年锚点：1984 年为甲子年（GB/T 33661-2017 第 6.1.1 条） */
export const JIAZI_YEAR = 1984;

/**
 * 干支纪日偏移：日干支序 = (JDN + 49) mod 60。
 *
 * JDN 为该日（按北京时间日界）的儒略日数。该式已与紫金山天文台
 * 《1900-2025年日历》的 14 个逐日干支锚点全部核对一致
 * （含 1900-01-01 甲戌、1900-01-31 甲辰、2000-01-01 戊午）。
 */
export const DAY_GANZHI_OFFSET = 49;

const BEIJING_OFFSET_MS = 8 * 3600 * 1000;
const MS_PER_DAY = 86400000;

/** 公历日期 -> 该日的儒略日数（整数日序） */
export function civilDayNumber(year: number, month: number, day: number): number {
  return Math.round(Date.UTC(year, month - 1, day) / MS_PER_DAY) + 2440588;
}

/** 儒略日数 -> 六十甲子下标 */
export function ganzhiIndex60OfDayNumber(dayNumber: number): number {
  return (((dayNumber + DAY_GANZHI_OFFSET) % 60) + 60) % 60;
}

/** 干支年 -> 六十甲子下标 */
export function ganzhiIndex60OfYear(ganzhiYear: number): number {
  return (((ganzhiYear - JIAZI_YEAR) % 60) + 60) % 60;
}

/**
 * 某一时刻在指定口径下的「墙钟毫秒」。
 *
 * 墙钟毫秒 = UTC 毫秒 + 8 小时 + 口径修正；用 getUTC* 读它得到的就是排盘用本地时间。
 * 边界时刻（立春、节、春节日界）也要先换算到同一口径再比较，
 * 否则真太阳时口径下会把边界判错。
 */
function wallMsOf(utcMs: number, longitude: number, timeBase: TimeBase, dtOpts: DeltaTOptions): number {
  const r = trueSolarTime(utcMs, longitude, { timeBase, deltaT: dtOpts });
  return utcMs + BEIJING_OFFSET_MS + r.totalCorrectionMinutes * 60000;
}

export interface Pillar {
  readonly stem: string;
  readonly branch: string;
  readonly stemIndex: number;
  readonly branchIndex: number;
  /** 六十甲子下标 */
  readonly index60: number;
  /** 地支藏干，按 HIDDEN_STEM_ORDER 排列，第一项为本气 */
  readonly hiddenStems: readonly string[];
  /** 距该柱的边界时刻不足 ambiguitySeconds */
  readonly ambiguous: boolean;
  /** 歧义时另一种可能的干支；否则为 null */
  readonly alternative: { readonly stem: string; readonly branch: string } | null;
  /**
   * 排盘时刻相对该柱边界时刻的秒数（正 = 已过边界）。
   * 年柱/月柱/日柱/时柱的边界含义不同，见 BaziResult.boundaries。
   */
  readonly boundaryGapSeconds: number | null;
}

function makePillar(
  stemIndex: number,
  branchIndex: number,
  ambiguous: boolean,
  alt: { stemIndex: number; branchIndex: number } | null,
  gap: number | null,
): Pillar {
  const s = ((stemIndex % 10) + 10) % 10;
  const b = ((branchIndex % 12) + 12) % 12;
  let index60 = -1;
  for (let i = 0; i < 60; i++) {
    if (i % 10 === s && i % 12 === b) { index60 = i; break; }
  }
  return {
    stem: STEMS[s],
    branch: BRANCHES[b],
    stemIndex: s,
    branchIndex: b,
    index60,
    hiddenStems: HIDDEN_STEMS_BY_BRANCH[b],
    ambiguous,
    alternative: alt ? { stem: STEMS[((alt.stemIndex % 10) + 10) % 10], branch: BRANCHES[((alt.branchIndex % 12) + 12) % 12] } : null,
    boundaryGapSeconds: gap,
  };
}

/** 年柱换年口径 */
export type YearBoundary = 'lichun' | 'chunjie';
/** 日柱换日口径 */
export type DayBoundary = 'midnight' | 'zi-hour';
/**
 * 23:00-24:00 子时的时干取哪一天的日干。
 *
 * 这个时段在各家有三种做法，本引擎全部支持，靠 dayBoundary + lateZiStem 组合出来：
 *   1. dayBoundary='zi-hour'                       日柱与时干都按次日（23:00 换日）
 *   2. dayBoundary='midnight' + lateZiStem='next-day'  日柱不换，时干按次日
 *   3. dayBoundary='midnight' + lateZiStem='same-day'  日柱不换，时干按当日
 *      （此时 23:00-24:00 与次日 00:00-01:00 是同一干支，即「早晚子时同干支」）
 *
 * 默认落在第 2 种：dayBoundary='midnight' 且未显式给 lateZiStem 时取 'next-day'。
 * 通行库 lunar-javascript 的默认 sect=2 对应第 2 种，sect=1 对应第 1 种。
 * 这三种做法没有唯一正确答案，因此口径必须随结果导出，由使用者显式选择。
 *
 * 注意：默认值是产品决策，不是天文或历法结论。2026-12-08 的一次问卷超时后由系统
 * 自动选中「改为第 2 种」，**尚未经使用者确认**；如需改回第 3 种，把下面的默认值
 * 改回 'same-day' 并同步 test/ganzhi.test.ts 中对默认值的断言即可。
 */
export type LateZiStem = 'same-day' | 'next-day';

export interface BaziOptions {
  readonly timeBase?: TimeBase;
  readonly yearBoundary?: YearBoundary;
  readonly dayBoundary?: DayBoundary;
  readonly lateZiStem?: LateZiStem;
  readonly zhongqiRule?: ZhongqiRule;
  /** 农历日界时钟（透传给 lunar.ts）。默认 'utc+8'。 */
  readonly dayBoundaryClock?: DayBoundaryClock;
  /** 仅 dayBoundaryClock='historical' 时生效；不传则用 lunar.ts 的 DEFAULT_LMT_UNTIL_YEAR。 */
  readonly lmtUntilYear?: number;
  /** 距边界不足该秒数时标记歧义。默认 60。 */
  readonly ambiguitySeconds?: number;
  readonly deltaT?: DeltaTOptions;
}

/** 排盘所用的全部口径，原样写进结果供展示与复核 */
export interface BaziConventions {
  readonly timeBase: TimeBase;
  readonly yearBoundary: YearBoundary;
  readonly dayBoundary: DayBoundary;
  readonly lateZiStem: LateZiStem;
  readonly zhongqiRule: ZhongqiRule;
  readonly dayBoundaryClock: DayBoundaryClock;
  /** historical 口径实际生效的切换年；其余口径为 null */
  readonly lmtUntilYear: number | null;
  readonly ambiguitySeconds: number;
  readonly hiddenStemOrder: string;
  readonly dayGanzhiFormula: string;
  readonly yearGanzhiAnchor: string;
}

export interface BaziBoundary {
  readonly kind: "lichun" | "chunjie" | "jie" | "day" | "hour";
  readonly name: string;
  /** 边界时刻（UTC 毫秒）；日界与时辰界为墙钟口径，utcMs 为 null */
  readonly utcMs: number | null;
  /** 边界时刻（墙钟毫秒，已按 timeBase 修正） */
  readonly wallMs: number;
}

export interface BaziResult {
  readonly year: Pillar;
  readonly month: Pillar;
  readonly day: Pillar;
  readonly hour: Pillar;
  /** 干支年（用于推年柱），按 yearBoundary 口径确定 */
  readonly ganzhiYear: number;
  readonly conventions: BaziConventions;
  /** 排盘用时间及其修正量 */
  readonly time: TrueSolarTimeResult;
  /** 按修正后墙钟日期确定的农历日期 */
  readonly lunar: LunarDate;
  readonly boundaries: readonly BaziBoundary[];
  readonly deltaT: DeltaTResult;
  /** 需要提示的情况，例如 ΔT 不可靠、多柱同时歧义 */
  readonly notes: readonly string[];
}

/** 立春（视黄经 315 度）在公历 year 年 1-2 月的 UTC 毫秒 */
function lichunUtcMsOfYear(year: number, dtOpts: DeltaTOptions): number {
  const jde = jdUtcToJde(utcMsToJd(Date.UTC(year, 0, 1)), dtOpts).jde;
  const jdeLichun = searchSolarLongitudeJde(315, jde, 60);
  return jdToUtcMs(jdeToJdUtc(jdeLichun, dtOpts).jdUtc);
}

/** 由「节」的视黄经求月支下标（立春 315 度 -> 寅） */
function monthBranchOfJie(longitudeDeg: number): number {
  const k = Math.floor(((((longitudeDeg - 315) % 360) + 360) % 360) / 30);
  return (2 + k) % 12;
}

/** 五虎遁：年干 -> 寅月天干下标 */
function yinMonthStemOfYearStem(yearStemIndex: number): number {
  return (2 + 2 * yearStemIndex) % 10;
}

/** 五鼠遁：日干 -> 子时天干下标 */
function ziHourStemOfDayStem(dayStemIndex: number): number {
  return (2 * dayStemIndex) % 10;
}

/** 时支下标（23-01 点为子） */
function hourBranchOfHour(hour: number): number {
  return Math.floor(((hour + 1) % 24) / 2);
}

/** 距最近一个指定钟点的秒数（带符号，正 = 已过该钟点） */
function gapToWallHour(wallMs: number, hour: number): number {
  const dayStart = Math.floor(wallMs / MS_PER_DAY) * MS_PER_DAY;
  let d = wallMs - (dayStart + hour * 3600000);
  d = ((d % MS_PER_DAY) + MS_PER_DAY) % MS_PER_DAY;
  if (d > MS_PER_DAY / 2) d -= MS_PER_DAY;
  return d / 1000;
}

/** 距最近一个时辰边界（奇数整点）的秒数（带符号，正 = 已过边界） */
function gapToHourBranchBoundary(wallMs: number): number {
  const msInDay = ((wallMs % MS_PER_DAY) + MS_PER_DAY) % MS_PER_DAY;
  const hourFloat = msInDay / 3600000;
  const lower = Math.floor(hourFloat / 2) * 2 + 1;
  const upper = lower + 2;
  const dLower = (hourFloat - lower) * 3600;
  const dUpper = (hourFloat - upper) * 3600;
  return Math.abs(dLower) <= Math.abs(dUpper) ? dLower : dUpper;
}

/**
 * 八字排盘。
 *
 * @param utcMs 出生时刻（Unix 毫秒，UTC）
 * @param longitude 出生地经度（度，东经为正）
 */
export function bazi(utcMs: number, longitude: number, options: BaziOptions = {}): BaziResult {
  const timeBase = options.timeBase ?? 'true-solar';
  const yearBoundary = options.yearBoundary ?? 'lichun';
  const dayBoundary = options.dayBoundary ?? 'midnight';
  const lateZiStem = options.lateZiStem ?? 'next-day';
  const zhongqiRule = options.zhongqiRule ?? 'beijing-day';
  const ambiguitySeconds = options.ambiguitySeconds ?? 60;
  const dtOpts = options.deltaT ?? {};
  const dayBoundaryClock = options.dayBoundaryClock ?? 'utc+8';
  const lmtUntilYear =
    options.lmtUntilYear ?? (dayBoundaryClock === 'historical' ? DEFAULT_LMT_UNTIL_YEAR : null);
  const lunarOptions: LunarOptions = {
    zhongqiRule,
    deltaT: dtOpts,
    dayBoundaryClock,
    lmtUntilYear: lmtUntilYear ?? undefined,
  };

  const tst = trueSolarTime(utcMs, longitude, { timeBase, deltaT: dtOpts });
  const w = tst.wallClock;
  const birthWallMs = utcMs + BEIJING_OFFSET_MS + tst.totalCorrectionMinutes * 60000;
  const wallDayNumber = civilDayNumber(w.year, w.month, w.day);
  const lunar = lunarDateFromDayNumber(wallDayNumber, lunarOptions);

  const boundaries: BaziBoundary[] = [];
  const notes: string[] = [];

  // ---------------- 年柱 ----------------
  let ganzhiYear: number;
  let yearGap: number | null = null;
  let yearAmbiguous = false;
  if (yearBoundary === "lichun") {
    const lichunMs = lichunUtcMsOfYear(w.year, dtOpts);
    const lichunWallMs = wallMsOf(lichunMs, longitude, timeBase, dtOpts);
    yearGap = (birthWallMs - lichunWallMs) / 1000;
    ganzhiYear = yearGap >= 0 ? w.year : w.year - 1;
    yearAmbiguous = Math.abs(yearGap) < ambiguitySeconds;
    boundaries.push({ kind: "lichun", name: "立春", utcMs: lichunMs, wallMs: lichunWallMs });
  } else {
    ganzhiYear = lunar.lunarYear;
    // 春节边界 = 正月初一这一天的墙钟日界；取距出生时刻最近的那个
    const thisNy = findLunarMonth(lunar.lunarYear, 1, false, lunarOptions);
    const nextNy = findLunarMonth(lunar.lunarYear + 1, 1, false, lunarOptions);
    const candidates: number[] = [];
    for (const ny of [thisNy, nextNy]) {
      if (!ny) continue;
      candidates.push(Date.UTC(ny.startDate.year, ny.startDate.month - 1, ny.startDate.day));
    }
    if (candidates.length) {
      let best = candidates[0];
      for (const c of candidates) {
        if (Math.abs(c - birthWallMs) < Math.abs(best - birthWallMs)) best = c;
      }
      yearGap = (birthWallMs - best) / 1000;
      yearAmbiguous = Math.abs(yearGap) < ambiguitySeconds;
      boundaries.push({ kind: "chunjie", name: "春节（正月初一日界）", utcMs: null, wallMs: best });
    }
  }
  const yearIndex60 = ganzhiIndex60OfYear(ganzhiYear);
  const yearStem = yearIndex60 % 10;
  const yearBranch = yearIndex60 % 12;
  const altYearIndex60 = ganzhiIndex60OfYear(yearGap !== null && yearGap >= 0 ? ganzhiYear - 1 : ganzhiYear + 1);
  const yearPillar = makePillar(
    yearStem,
    yearBranch,
    yearAmbiguous,
    yearAmbiguous ? { stemIndex: altYearIndex60 % 10, branchIndex: altYearIndex60 % 12 } : null,
    yearGap,
  );

  // ---------------- 月柱 ----------------
  const bracket = jieBracketAround(utcMsToJd(utcMs), dtOpts);
  const prevWallMs = wallMsOf(jdToUtcMs(bracket.prev.jdUtc), longitude, timeBase, dtOpts);
  const nextWallMs = wallMsOf(jdToUtcMs(bracket.next.jdUtc), longitude, timeBase, dtOpts);
  const gapPrev = (birthWallMs - prevWallMs) / 1000;
  const gapNext = (birthWallMs - nextWallMs) / 1000;
  const monthGap = Math.abs(gapPrev) <= Math.abs(gapNext) ? gapPrev : gapNext;
  const monthAmbiguous = Math.min(Math.abs(gapPrev), Math.abs(gapNext)) < ambiguitySeconds;
  const monthBranch = monthBranchOfJie(bracket.prev.longitude);
  const yinStem = yinMonthStemOfYearStem(yearStem);
  const monthStem = (yinStem + (((monthBranch - 2) % 12) + 12) % 12) % 10;
  const altMonthBranch = monthBranchOfJie(bracket.next.longitude);
  const altMonthStem = (yinStem + (((altMonthBranch - 2) % 12) + 12) % 12) % 10;
  const monthPillar = makePillar(
    monthStem,
    monthBranch,
    monthAmbiguous,
    monthAmbiguous ? { stemIndex: altMonthStem, branchIndex: altMonthBranch } : null,
    monthGap,
  );
  boundaries.push({
    kind: "jie",
    name: bracket.prev.name,
    utcMs: jdToUtcMs(bracket.prev.jdUtc),
    wallMs: prevWallMs,
  });
  boundaries.push({
    kind: "jie",
    name: bracket.next.name,
    utcMs: jdToUtcMs(bracket.next.jdUtc),
    wallMs: nextWallMs,
  });

  // ---------------- 日柱 ----------------
  let dayNumber = wallDayNumber;
  if (dayBoundary === "zi-hour" && w.hour === 23) dayNumber += 1;
  const dayIndex60 = ganzhiIndex60OfDayNumber(dayNumber);
  const dayGap = gapToWallHour(birthWallMs, dayBoundary === "zi-hour" ? 23 : 0);
  const dayAmbiguous = Math.abs(dayGap) < ambiguitySeconds;
  const altDayIndex60 = ganzhiIndex60OfDayNumber(dayGap >= 0 ? dayNumber - 1 : dayNumber + 1);
  const dayPillar = makePillar(
    dayIndex60 % 10,
    dayIndex60 % 12,
    dayAmbiguous,
    dayAmbiguous ? { stemIndex: altDayIndex60 % 10, branchIndex: altDayIndex60 % 12 } : null,
    dayGap,
  );
  boundaries.push({
    kind: "day",
    name: dayBoundary === "zi-hour" ? "日界（23:00 子时初）" : "日界（00:00）",
    utcMs: null,
    wallMs: birthWallMs - dayGap * 1000,
  });

  // ---------------- 时柱 ----------------
  const hourBranch = hourBranchOfHour(w.hour);
  // 23:00-24:00 的子时用哪一天的日干起五鼠遁
  const hourBaseDayNumber = w.hour === 23 && lateZiStem === "next-day" ? wallDayNumber + 1 : wallDayNumber;
  const hourBaseStem = ganzhiIndex60OfDayNumber(hourBaseDayNumber) % 10;
  const hourStem = (ziHourStemOfDayStem(hourBaseStem) + hourBranch) % 10;
  const hourGap = gapToHourBranchBoundary(birthWallMs);
  const hourAmbiguous = Math.abs(hourGap) < ambiguitySeconds;
  const altHourBranch = (hourBranch + (hourGap >= 0 ? -1 : 1) + 12) % 12;
  const altHourStem = (ziHourStemOfDayStem(hourBaseStem) + altHourBranch) % 10;
  const hourPillar = makePillar(
    hourStem,
    hourBranch,
    hourAmbiguous,
    hourAmbiguous ? { stemIndex: altHourStem, branchIndex: altHourBranch } : null,
    hourGap,
  );
  boundaries.push({
    kind: "hour",
    name: "时辰界（奇数整点）",
    utcMs: null,
    wallMs: birthWallMs - hourGap * 1000,
  });

  // ---------------- 提示 ----------------
  if (!tst.deltaT.reliable) {
    notes.push("ΔT 来自外推（" + tst.deltaT.source + "），节气与朔的时刻不确定；结果仅供文化参考。");
  }
  const ambiguousPillars = [yearPillar, monthPillar, dayPillar, hourPillar].filter((p) => p.ambiguous).length;
  if (ambiguousPillars > 1) {
    notes.push("有 " + ambiguousPillars + " 柱同时处于边界附近；各柱的 alternative 是独立计算的，组合结果需人工复核。");
  }

  const conventions: BaziConventions = {
    timeBase,
    yearBoundary,
    dayBoundary,
    lateZiStem,
    zhongqiRule,
    dayBoundaryClock,
    lmtUntilYear,
    ambiguitySeconds,
    hiddenStemOrder: HIDDEN_STEM_ORDER,
    dayGanzhiFormula: "日干支序 = (JDN + 49) mod 60，JDN 为按北京时间日界确定的儒略日数",
    yearGanzhiAnchor: "1984 年为甲子年（GB/T 33661-2017 第 6.1.1 条）",
  };

  return {
    year: yearPillar,
    month: monthPillar,
    day: dayPillar,
    hour: hourPillar,
    ganzhiYear,
    conventions,
    time: tst,
    lunar,
    boundaries,
    deltaT: tst.deltaT,
    notes,
  };
}

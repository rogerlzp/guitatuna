/**
 * 传统节日：把规则性口径（农历月日 / 月末 / 倒数第几日 / 某月上旬首个地支日 / 节气）
 * 解析成具体日期。主口径与各变体并列输出，引擎不裁定何者为正。
 *
 * 数据来自 src/culture/data/festivals.ts（生成物），来源与许可见
 * docs/phenology-festivals-sources.md。**产物内不含任何媒体原文摘录。**
 *
 * 口径：
 *   农历月日     朔日定月、冬至定岁、无中气置闰（见 src/cal/lunar.ts）
 *   闰月         LEAP_MONTH_POLICY = 'first-non-leap'：闰月只改变公历对应日期，
 *                不改变节日的农历月日口径；同月号的闰月出现时取非闰月
 *   日界         由 options.lunar.dayBoundaryClock 决定，默认北京时间日（UTC+8）；
 *                与农历、节气、干支纪日同一日序轴
 *   节气类节日   取该节气在公历「农历年号」年内的交节时刻所在的北京时间日；
 *                清明、冬至都落在该农历年内。若将来加入立春、小寒等跨年节气，
 *                需要先显式指定公历年 —— 本实现会在越界时给出告警而不是静默取值。
 */

import {
  buildLunarMonths,
  civilDateOfDayNumber,
  termDayNumberOfJdUtc,
  type CivilDate,
  type LunarMonth,
  type LunarOptions,
} from '../cal/lunar.ts';
import { BRANCHES, ganzhiIndex60OfDayNumber } from '../cal/ganzhi.ts';
import { SOLAR_TERM_NAMES, searchSolarLongitudeJde } from '../astro/solar-terms.ts';
import {
  jdToUtcMs,
  jdeToJdUtc,
  jdUtcToJde,
  utcMsToJd,
  type DeltaTOptions,
  type DeltaTResult,
} from '../astro/time.ts';
import {
  FESTIVALS,
  LEAP_MONTH_POLICY,
  type FestivalDatum,
  type FestivalRule,
  type FestivalRuleType,
  type FestivalVariant,
} from './data/festivals.ts';

export {
  FESTIVALS,
  LEAP_MONTH_POLICY,
  type FestivalDatum,
  type FestivalRule,
  type FestivalRuleType,
  type FestivalVariant,
} from './data/festivals.ts';

const MONTH_NAMES: readonly string[] = [
  '正月', '二月', '三月', '四月', '五月', '六月',
  '七月', '八月', '九月', '十月', '十一月', '腊月',
];

export interface FestivalOptions {
  /** 农历口径（ΔT、中气归属、朔日歧义阈值） */
  readonly lunar?: LunarOptions;
  /**
   * 预先编算好的农历月份表。
   *
   * 大批量计算（如门禁跑 1901-2100）时传入一次 buildLunarMonths 的结果，
   * 避免每年重复编算。不传则按需编算并缓存。
   */
  readonly months?: readonly LunarMonth[];
  /** 是否输出各变体（默认 true） */
  readonly includeVariants?: boolean;
}

export interface FestivalOccurrence {
  readonly name: string;
  /** null 表示主口径，否则为变体 id */
  readonly variantId: string | null;
  readonly label: string | null;
  readonly ruleType: FestivalRuleType;
  readonly lunarYear: number;
  /** 解析不出日期时为 null */
  readonly lunarMonth: number | null;
  readonly lunarDay: number | null;
  readonly isLeapMonth: boolean;
  /** 北京时间日序；解析不出日期时为 null */
  readonly dayNumber: number | null;
  /** 北京时间公历日期；解析不出日期时为 null */
  readonly date: CivilDate | null;
  /** 节气类节日：交节时刻（UTC 毫秒）；其余为 null */
  readonly solarTermUtcMs: number | null;
  readonly sources: readonly string[];
  /** 规则由生成器按出处编码时写明依据，否则 null */
  readonly encodedBasis: string | null;
  /** 解析该日期所用的 ΔT；解析不出日期时为 null */
  readonly deltaT: DeltaTResult | null;
  /**
   * 规则窗口落空时的回退标记；未回退为 null。
   *
   * 目前只有 'branch-day-out-of-window'：指定日区间内没有该地支日时，
   * 回退为该月第一个该地支日。回退属于口径冲突，必须显式暴露给调用方。
   */
  readonly fallback: string | null;
  readonly notes: readonly string[];
}

const rangeCache = new Map<string, LunarMonth[]>();

/**
 * 编算覆盖农历年 [fromLunarYear, toLunarYear] 的月份表。
 *
 * buildLunarMonths(from, to) 覆盖「含 from-1 年 12 月冬至的十一月」到
 * 「含 to+1 年 12 月冬至的十一月」，因此农历年 from..to 的正月到腊月全部在内。
 */
function monthsForRange(
  fromLunarYear: number,
  toLunarYear: number,
  lunar: LunarOptions,
): readonly LunarMonth[] {
  const key = JSON.stringify([
    fromLunarYear,
    toLunarYear,
    lunar.deltaT ?? null,
    lunar.ambiguitySeconds ?? null,
    lunar.zhongqiRule ?? null,
  ]);
  let months = rangeCache.get(key);
  if (months === undefined) {
    months = buildLunarMonths(fromLunarYear, toLunarYear, lunar);
    rangeCache.set(key, months);
  }
  return months;
}

/** 在月份表里按北京日序二分查找所属月份；不在覆盖范围内时返回 null。 */
function monthContaining(months: readonly LunarMonth[], dayNumber: number): LunarMonth | null {
  if (months.length === 0) return null;
  let lo = 0;
  let hi = months.length - 1;
  while (lo < hi) {
    const mid = (lo + hi + 1) >> 1;
    if (months[mid].startDayNumber <= dayNumber) lo = mid; else hi = mid - 1;
  }
  const m = months[lo];
  if (dayNumber < m.startDayNumber || dayNumber >= m.startDayNumber + m.dayCount) return null;
  return m;
}

function pickMonth(
  months: readonly LunarMonth[],
  lunarYear: number,
  monthNumber: number,
  isLeap: boolean,
): LunarMonth | null {
  for (const m of months) {
    if (m.lunarYear === lunarYear && m.monthNumber === monthNumber && m.isLeap === isLeap) return m;
  }
  return null;
}

/**
 * 求某节气在公历年 year 年内的交节时刻。
 *
 * 起点用平太阳近似（春分约在年内第 79 日，每度约 1.0146 日），前后留 15 日余量；
 * 近似误差（均时差与中心差）不超过数日，15 日余量足够。
 */
export function solarTermInGregorianYear(
  name: string,
  year: number,
  dtOpts: DeltaTOptions,
): { jdUtc: number; utcMs: number; deltaT: DeltaTResult } {
  const idx = SOLAR_TERM_NAMES.indexOf(name);
  if (idx < 0) throw new RangeError('未知节气名：' + name);
  const lon = idx * 15;
  // 视黄经 0 度（春分）约在 3 月 20 日；270 度（冬至）之后到 360 度之间的节气落在次年年初，
  // 因此这些节气要按「年内第 79 日减去回绕量」定位。
  const dayOfYear =
    lon > 270 ? 79 + ((lon - 360) / 360) * 365.2422 : 79 + (lon / 360) * 365.2422;
  const approxJdUtc = utcMsToJd(Date.UTC(year, 0, 1)) + dayOfYear;
  const startJde = jdUtcToJde(approxJdUtc - 15, dtOpts).jde;
  const jde = searchSolarLongitudeJde(lon, startJde, 40);
  const conv = jdeToJdUtc(jde, dtOpts);
  return { jdUtc: conv.jdUtc, utcMs: jdToUtcMs(conv.jdUtc), deltaT: conv.deltaT };
}

interface Resolved {
  readonly fallback: string | null;
  readonly dayNumber: number | null;
  readonly lunarMonth: number | null;
  readonly lunarDay: number | null;
  readonly isLeapMonth: boolean;
  readonly solarTermUtcMs: number | null;
  readonly deltaT: DeltaTResult | null;
  readonly notes: string[];
}

function skipped(notes: string[]): Resolved {
  return {
    fallback: null,
    dayNumber: null,
    lunarMonth: null,
    lunarDay: null,
    isLeapMonth: false,
    solarTermUtcMs: null,
    deltaT: null,
    notes,
  };
}

function resolveRule(
  rule: FestivalRule,
  lunarYear: number,
  months: readonly LunarMonth[],
  dtOpts: DeltaTOptions,
  lunarOpts: LunarOptions,
): Resolved {
  const notes: string[] = [];

  if (rule.ruleType === 'solar-term') {
    const name = rule.solarTermName;
    if (typeof name !== 'string' || name.length === 0) {
      throw new Error('solar-term 规则缺 solarTermName');
    }
    const term = solarTermInGregorianYear(name, lunarYear, dtOpts);
    const termDay = termDayNumberOfJdUtc(term.jdUtc, lunarOpts);
    const offset = typeof rule.dayOffset === 'number' ? rule.dayOffset : 0;
    const dayNumber = termDay + offset;
    const first = pickMonth(months, lunarYear, 1, false);
    const last = pickMonth(months, lunarYear, 12, false);
    if (first !== null && last !== null) {
      const yearStart = first.startDayNumber;
      const yearEnd = last.startDayNumber + last.dayCount - 1;
      if (dayNumber < yearStart || dayNumber > yearEnd) {
        notes.push(
          '告警：该节气时刻落在农历 ' + lunarYear + ' 年之外，solar-term 规则的公历年取值口径需人工复核。',
        );
      }
    }
    // 节气类节日没有「农历月日」规则，但仍然给出它落在哪个农历月日，便于与农历类节日统一展示。
    const containing = monthContaining(months, dayNumber);
    if (containing === null) {
      notes.push('月份表未覆盖该日序，未给出对应的农历月日。');
    }
    return {
      fallback: null,
      dayNumber,
      lunarMonth: containing === null ? null : containing.monthNumber,
      lunarDay: containing === null ? null : dayNumber - containing.startDayNumber + 1,
      isLeapMonth: containing === null ? false : containing.isLeap,
      solarTermUtcMs: term.utcMs,
      deltaT: term.deltaT,
      notes,
    };
  }

  const monthNumber = rule.lunarMonth;
  if (typeof monthNumber !== 'number' || monthNumber < 1 || monthNumber > 12) {
    throw new Error('农历类规则缺合法的 lunarMonth：' + String(rule.lunarMonth));
  }
  const month = pickMonth(months, lunarYear, monthNumber, false);
  if (month === null) {
    return skipped([
      '未找到农历 ' + lunarYear + ' 年' + MONTH_NAMES[monthNumber - 1] + '（月份表未覆盖该年）。',
    ]);
  }
  const leapSame = pickMonth(months, lunarYear, monthNumber, true);
  if (leapSame !== null) {
    notes.push(
      '该农历年有闰' + MONTH_NAMES[monthNumber - 1] + '；按 ' + LEAP_MONTH_POLICY + ' 口径取非闰月。',
    );
  }
  if (month.ambiguous) {
    notes.push(
      '定朔时刻距北京时间日界不足阈值，该月首归属有歧义；alternativeStartDayNumber 给出另一种可能。',
    );
  }

  let dayNumber: number | null = null;
  let fallback: string | null = null;
  if (rule.ruleType === 'lunar-month-day') {
    const lunarDay = rule.lunarDay;
    if (typeof lunarDay !== 'number' || lunarDay < 1) {
      throw new Error('lunar-month-day 规则缺合法的 lunarDay：' + String(rule.lunarDay));
    }
    if (lunarDay > month.dayCount) {
      return skipped([
        '该农历月只有 ' + month.dayCount + ' 天，没有第 ' + lunarDay + ' 日，' + '本年无此节日。',
      ]);
    }
    dayNumber = month.startDayNumber + lunarDay - 1;
  } else if (rule.ruleType === 'lunar-last-day') {
    dayNumber = month.startDayNumber + month.dayCount - 1;
  } else if (rule.ruleType === 'lunar-month-day-from-end') {
    const fromEnd = rule.dayFromEnd;
    if (typeof fromEnd !== 'number' || fromEnd < 1) {
      throw new Error('lunar-month-day-from-end 规则缺合法的 dayFromEnd：' + String(rule.dayFromEnd));
    }
    if (fromEnd > month.dayCount) {
      return skipped([
        '该农历月只有 ' + month.dayCount + ' 天，无法从月末倒数第 ' + fromEnd + ' 日。',
      ]);
    }
    dayNumber = month.startDayNumber + month.dayCount - fromEnd;
  } else if (rule.ruleType === 'lunar-month-first-branch-day') {
    const branch = rule.branch;
    const branchIndex = typeof branch === 'string' ? BRANCHES.indexOf(branch as (typeof BRANCHES)[number]) : -1;
    if (branchIndex < 0) {
      throw new Error('lunar-month-first-branch-day 规则缺合法的 branch：' + String(rule.branch));
    }
    const from = typeof rule.dayFrom === 'number' ? rule.dayFrom : 1;
    const to = typeof rule.dayTo === 'number' ? rule.dayTo : month.dayCount;
    for (let d = from; d <= Math.min(to, month.dayCount); d++) {
      const candidate = month.startDayNumber + d - 1;
      if (ganzhiIndex60OfDayNumber(candidate) % 12 === branchIndex) {
        dayNumber = candidate;
        break;
      }
    }
    if (dayNumber === null && to < month.dayCount) {
      // 地支 12 日一周：10 日窗口（如「上旬」初一至初十）可能整段落空。
      // 这时回退为「该月第一个该地支日」并显式标记，不静默丢弃节日。
      for (let d = to + 1; d <= month.dayCount; d++) {
        const candidate = month.startDayNumber + d - 1;
        if (ganzhiIndex60OfDayNumber(candidate) % 12 === branchIndex) {
          dayNumber = candidate;
          break;
        }
      }
      if (dayNumber !== null) {
        fallback = 'branch-day-out-of-window';
        notes.push(
          '第 ' + from + ' 至 ' + to + ' 日窗口内没有「' + branch + '」日（地支 12 日一周，窗口可能落空）；' +
            '已回退为该月第一个「' + branch + '」日，即' + MONTH_NAMES[monthNumber - 1] + '第 ' +
            (dayNumber - month.startDayNumber + 1) + ' 日。窗口限定与地支周期的冲突属未裁定口径。',
        );
      }
    }
    if (dayNumber === null) {
      return skipped([
        '该农历月第 ' + from + ' 至 ' + to + ' 日内没有「' + branch + '」日。',
      ]);
    }
  } else {
    throw new Error('未知的节日规则类型：' + String(rule.ruleType));
  }

  return {
    fallback,
    dayNumber,
    lunarMonth: monthNumber,
    lunarDay: dayNumber - month.startDayNumber + 1,
    isLeapMonth: false,
    solarTermUtcMs: null,
    deltaT: month.deltaT,
    notes,
  };
}

function buildOccurrence(
  datum: FestivalDatum,
  variant: FestivalVariant | null,
  lunarYear: number,
  months: readonly LunarMonth[],
  dtOpts: DeltaTOptions,
  lunarOpts: LunarOptions,
): FestivalOccurrence {
  const rule = variant === null ? datum.rule : variant.rule;
  const r = resolveRule(rule, lunarYear, months, dtOpts, lunarOpts);
  return {
    name: datum.name,
    variantId: variant === null ? null : variant.variantId,
    label: variant === null ? null : variant.label,
    ruleType: rule.ruleType,
    lunarYear,
    lunarMonth: r.lunarMonth,
    lunarDay: r.lunarDay,
    isLeapMonth: r.isLeapMonth,
    dayNumber: r.dayNumber,
    date: r.dayNumber === null ? null : civilDateOfDayNumber(r.dayNumber),
    solarTermUtcMs: r.solarTermUtcMs,
    sources: variant === null ? datum.sources : variant.sources,
    encodedBasis: variant === null ? null : variant.encodedBasis,
    deltaT: r.deltaT,
    fallback: r.fallback,
    notes: r.notes,
  };
}

/**
 * 某个农历年的全部节日日期（主口径 + 各变体）。
 *
 * 农历年 Y 的春节在公历 Y 年初，除夕在公历 Y+1 年初。
 */
export function festivalDatesForLunarYear(
  lunarYear: number,
  options: FestivalOptions = {},
): FestivalOccurrence[] {
  const lunar = options.lunar ?? {};
  const dtOpts = lunar.deltaT ?? {};
  const months = options.months ?? monthsForRange(lunarYear, lunarYear, lunar);
  const out: FestivalOccurrence[] = [];
  for (const datum of FESTIVALS) {
    out.push(buildOccurrence(datum, null, lunarYear, months, dtOpts, lunar));
    if (options.includeVariants !== false) {
      for (const v of datum.variants) out.push(buildOccurrence(datum, v, lunarYear, months, dtOpts, lunar));
    }
  }
  return out;
}

/**
 * 某个公历年内的全部节日日期。
 *
 * 涉及农历年 Y-1（其腊月可能落在公历 Y 年 1-2 月）、Y、Y+1（其正月可能落在公历 Y 年 12 月之后，
 * 这里只为完整性纳入，实际按公历年过滤）。
 */
export function festivalsInGregorianYear(
  year: number,
  options: FestivalOptions = {},
): FestivalOccurrence[] {
  const lunar = options.lunar ?? {};
  const dtOpts = lunar.deltaT ?? {};
  const months = options.months ?? monthsForRange(year - 1, year + 1, lunar);
  const out: FestivalOccurrence[] = [];
  for (const y of [year - 1, year, year + 1]) {
    for (const datum of FESTIVALS) {
      const main = buildOccurrence(datum, null, y, months, dtOpts, lunar);
      if (main.date !== null && main.date.year === year) out.push(main);
      if (options.includeVariants !== false) {
        for (const v of datum.variants) {
          const occ = buildOccurrence(datum, v, y, months, dtOpts, lunar);
          if (occ.date !== null && occ.date.year === year) out.push(occ);
        }
      }
    }
  }
  out.sort((a, b) => (a.dayNumber ?? 0) - (b.dayNumber ?? 0));
  return out;
}

/**
 * 某个北京时间日序当天有哪些节日（主口径 + 各变体）。
 *
 * 供「每日一节气」这类按日查询使用；不给农历年时按日序所属公历年反推候选农历年。
 */
export function festivalsOnDay(
  dayNumber: number,
  options: FestivalOptions = {},
): FestivalOccurrence[] {
  const date = civilDateOfDayNumber(dayNumber);
  const lunar = options.lunar ?? {};
  const dtOpts = lunar.deltaT ?? {};
  const months = options.months ?? monthsForRange(date.year - 1, date.year + 1, lunar);
  const out: FestivalOccurrence[] = [];
  for (const y of [date.year - 1, date.year, date.year + 1]) {
    for (const datum of FESTIVALS) {
      const main = buildOccurrence(datum, null, y, months, dtOpts, lunar);
      if (main.dayNumber === dayNumber) out.push(main);
      if (options.includeVariants !== false) {
        for (const v of datum.variants) {
          const occ = buildOccurrence(datum, v, y, months, dtOpts, lunar);
          if (occ.dayNumber === dayNumber) out.push(occ);
        }
      }
    }
  }
  return out;
}

/** 取某个节日（可指定变体）在某个农历年的日期；找不到该节日名时返回 null。 */
export function festivalDate(
  name: string,
  lunarYear: number,
  variantId?: string,
  options: FestivalOptions = {},
): FestivalOccurrence | null {
  const all = festivalDatesForLunarYear(lunarYear, options);
  for (const occ of all) {
    if (occ.name !== name) continue;
    if (variantId === undefined ? occ.variantId === null : occ.variantId === variantId) return occ;
  }
  return null;
}

/** 节日规则类型的中文说明，供导出与界面直接使用。 */
export const FESTIVAL_RULE_TEXT: Readonly<Record<FestivalRuleType, string>> = {
  'lunar-month-day': '农历某月某日',
  'lunar-last-day': '农历某月最后一日',
  'lunar-month-day-from-end': '农历某月从月末倒数第几日',
  'lunar-month-first-branch-day': '农历某月指定日区间内第一个指定地支日',
  'solar-term': '节气交节所在的北京时间日（可加日偏移）',
};

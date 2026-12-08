/**
 * 七十二候：候查表（两套归属口径并列）与候的时间划分（三种口径显式可切换）。
 *
 * 数据来自 src/culture/data/phenology.ts（生成物），来源与许可见
 * docs/phenology-festivals-sources.md。
 *
 * 两条口径轴，都不做隐藏默认：
 *
 * 1) 候的节气归属（orderSystem）
 *    common              通行整理本（全国农业展览馆 / 海淀 / lunar-javascript 三份一致）
 *    shixunjie-received  今本《逸周书·时训解》归属：相对通行本，雨水↔惊蛰、谷雨↔清明 两组候互换
 *    两套口径并列，引擎不裁定何者为正。
 *
 * 2) 候的时间划分（division）
 *    solar-longitude  每候 5 度太阳视黄经（把节气的 15 度三等分），与节气定义同源
 *    equal-duration   把交节时刻到下一交节时刻的时长三等分（每候约 5.07 日）
 *    five-days        自交节时刻起每满 5×86400 秒为一候（传统「五日为一候」的机械实现）
 *
 *    **24 节气 × 3 候 = 72 候是现代整理本的构造**；古籍「五日为一候」是概数，
 *    各来源均未给出逐候的日期表，因此三种划分口径都没有外部基准可对拍，
 *    只能做不变量校验（见 scripts/gate-culture.mjs）。
 *
 * 默认口径（DEFAULT_HOU_ORDER_SYSTEM / DEFAULT_HOU_DIVISION）是引擎自选，
 * **尚未经用户确认**；切换只需改这两个常量或调用时传参。
 */

import { apparentSolarLongitudeDeg } from '../astro/sun.ts';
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
  HOU_MAIN_SOURCE_ID,
  HOU_TERMS,
  RECEIVED_ORDER_SWAP,
  type Hou,
  type HouTerm,
} from './data/phenology.ts';

export type { Hou, HouTerm, HouVariant } from './data/phenology.ts';
export { HOU_MAIN_SOURCE_ID, HOU_TERMS, RECEIVED_ORDER_SWAP } from './data/phenology.ts';

/** 候的节气归属口径 */
export type HouOrderSystem = 'common' | 'shixunjie-received';

/** 候的时间划分口径 */
export type HouDivision = 'solar-longitude' | 'equal-duration' | 'five-days';

export const HOU_ORDER_SYSTEMS: readonly HouOrderSystem[] = ['common', 'shixunjie-received'];
export const HOU_DIVISIONS: readonly HouDivision[] = ['solar-longitude', 'equal-duration', 'five-days'];

/**
 * 引擎默认的归属口径：通行整理本。
 *
 * 说明：先前一次问卷超时后系统自动选中的默认是「今本《时训解》」，但那不是用户确认，
 * 且生成的主表本身是通行整理本顺序，因此这里取通行本为默认、今本一行可切。
 * 若要改回今本，把这里改成 'shixunjie-received' 即可。
 */
export const DEFAULT_HOU_ORDER_SYSTEM: HouOrderSystem = 'common';

/** 引擎默认的划分口径：每候 5 度视黄经（与节气定义同源，边界是精确时刻）。未经用户确认。 */
export const DEFAULT_HOU_DIVISION: HouDivision = 'solar-longitude';

const ORDER_SYSTEM_LABEL: Readonly<Record<HouOrderSystem, string>> = {
  common: '通行整理本',
  'shixunjie-received': '今本《逸周书·时训解》',
};

const DIVISION_LABEL: Readonly<Record<HouDivision, string>> = {
  'solar-longitude': '每候 5 度太阳视黄经（节气 15 度三等分）',
  'equal-duration': '交节时刻到下一交节时刻的时长三等分',
  'five-days': '自交节时刻起每满 5×86400 秒',
};

const ORDER_SYSTEM_NOTE =
  '候的节气归属有两套口径：通行整理本与今本《逸周书·时训解》，二者在雨水↔惊蛰、谷雨↔清明 两组候上互换；本引擎不裁定何者为正。';

const DIVISION_NOTE =
  '24 节气 × 3 候 = 72 候是现代整理本的构造，古籍「五日为一候」为概数；各来源均未给出逐候日期表，划分口径无外部基准可对拍。';

const CATEGORY_NOTE =
  '物候类别（气象／植物／动物／农事）各来源均未逐候给出，category 恒为 null，不自编。';

/**
 * 按归属口径取 24 节气 × 3 候的查表。
 *
 * 今本口径的做法：把通行本里「被互换的那组候」搬到今本所系的节气下，
 * 候名与异文原样保留（异文里已含今本原文写法）。
 */
export function houTable(orderSystem: HouOrderSystem = DEFAULT_HOU_ORDER_SYSTEM): readonly HouTerm[] {
  if (orderSystem === 'common') return HOU_TERMS;
  if (orderSystem !== 'shixunjie-received') {
    throw new Error('未知的候归属口径：' + String(orderSystem));
  }
  // 今本节气名 -> 该节气下的候组（来自通行本中被换走的那一组）
  const received = new Map<string, readonly [Hou, Hou, Hou]>();
  for (const t of HOU_TERMS) {
    const to = RECEIVED_ORDER_SWAP[t.solarTerm];
    received.set(to === undefined ? t.solarTerm : to, t.hou);
  }
  return HOU_TERMS.map((t) => {
    const hou = received.get(t.solarTerm);
    if (hou === undefined) {
      throw new Error('今本归属表缺节气 ' + t.solarTerm + '（RECEIVED_ORDER_SWAP 与主表不一致）');
    }
    return { solarTerm: t.solarTerm, solarLongitudeDeg: t.solarLongitudeDeg, hou };
  });
}

/** 取某节气某候（1..3）在指定归属口径下的候条目。 */
export function houOfTerm(
  solarTerm: string,
  houIndex: number,
  orderSystem: HouOrderSystem = DEFAULT_HOU_ORDER_SYSTEM,
): Hou {
  if (houIndex !== 1 && houIndex !== 2 && houIndex !== 3) {
    throw new RangeError('候序必须是 1、2 或 3，实际 ' + houIndex);
  }
  const term = houTable(orderSystem).find((t) => t.solarTerm === solarTerm);
  if (term === undefined) throw new RangeError('未知节气名：' + solarTerm);
  return term.hou[houIndex - 1];
}

export interface HouOptions {
  readonly orderSystem?: HouOrderSystem;
  readonly division?: HouDivision;
  readonly deltaT?: DeltaTOptions;
}

/** 候边界：每个边界都带自己换算到 UTC 时所用的 ΔT。 */
export interface HouBoundary {
  readonly label: string;
  readonly jdUtc: number;
  readonly utcMs: number;
  readonly deltaT: DeltaTResult;
}

export interface HouAtResult {
  /** 该时刻所属节气（按所选归属口径） */
  readonly solarTerm: string;
  /** 该节气的太阳视黄经（度） */
  readonly solarLongitudeDeg: number;
  /** 候序 1..3 */
  readonly houIndex: 1 | 2 | 3;
  readonly hou: Hou;
  readonly orderSystem: HouOrderSystem;
  readonly division: HouDivision;
  /** 四个边界：交节、二候始、三候始、下一节气 */
  readonly boundaries: readonly HouBoundary[];
  readonly houStartUtcMs: number;
  readonly houEndUtcMs: number;
  readonly notes: readonly string[];
}

const BOUNDARY_LABELS: readonly string[] = ['交节', '二候始', '三候始', '下一节气'];

function toBoundary(label: string, jde: number, dtOpts: DeltaTOptions): HouBoundary {
  const conv = jdeToJdUtc(jde, dtOpts);
  return { label, jdUtc: conv.jdUtc, utcMs: jdToUtcMs(conv.jdUtc), deltaT: conv.deltaT };
}

/**
 * 某个 UTC 时刻落在哪一候。
 *
 * 求解全部在 TT（JDE）轴上做，ΔT 口径只在最后一步换算到 UTC 时生效，
 * 与 src/astro/solar-terms.ts 的做法一致。
 */
export function houAt(utcMs: number, options: HouOptions = {}): HouAtResult {
  const dtOpts = options.deltaT ?? {};
  const orderSystem = options.orderSystem ?? DEFAULT_HOU_ORDER_SYSTEM;
  const division = options.division ?? DEFAULT_HOU_DIVISION;
  if (!HOU_ORDER_SYSTEMS.includes(orderSystem)) {
    throw new Error('未知的候归属口径：' + String(orderSystem));
  }
  if (!HOU_DIVISIONS.includes(division)) {
    throw new Error('未知的候划分口径：' + String(division));
  }

  const jdUtc = utcMsToJd(utcMs);
  const jde = jdUtcToJde(jdUtc, dtOpts).jde;
  const lonNow = apparentSolarLongitudeDeg(jde);
  const termLon = Math.floor(lonNow / 15) * 15;
  // 当前节气距今最多约 15.2 日：从 20 日前起搜，窗口 40 日，保证命中的是当前节气而非更早的
  const termStartJde = searchSolarLongitudeJde(termLon, jde - 20, 40);
  const nextTermJde = searchSolarLongitudeJde((termLon + 15) % 360, termStartJde, 40);

  let b1: number;
  let b2: number;
  if (division === 'solar-longitude') {
    b1 = searchSolarLongitudeJde((termLon + 5) % 360, termStartJde, 20);
    b2 = searchSolarLongitudeJde((termLon + 10) % 360, termStartJde, 20);
  } else if (division === 'equal-duration') {
    const span = (nextTermJde - termStartJde) / 3;
    b1 = termStartJde + span;
    b2 = termStartJde + 2 * span;
  } else {
    b1 = termStartJde + 5;
    b2 = termStartJde + 10;
  }

  if (!(termStartJde <= b1 && b1 <= b2 && b2 <= nextTermJde)) {
    throw new Error(
      'houAt: 候边界不单调（termStart=' + termStartJde + ' b1=' + b1 + ' b2=' + b2 + ' next=' + nextTermJde + '）',
    );
  }

  const houIndex: 1 | 2 | 3 = jde < b1 ? 1 : jde < b2 ? 2 : 3;

  const boundaries: readonly HouBoundary[] = [
    toBoundary(BOUNDARY_LABELS[0], termStartJde, dtOpts),
    toBoundary(BOUNDARY_LABELS[1], b1, dtOpts),
    toBoundary(BOUNDARY_LABELS[2], b2, dtOpts),
    toBoundary(BOUNDARY_LABELS[3], nextTermJde, dtOpts),
  ];

  const termName = SOLAR_TERM_NAMES[Math.round(termLon / 15) % 24];
  const term = houTable(orderSystem).find((t) => t.solarTerm === termName);
  if (term === undefined) {
    throw new Error('houAt: 查表找不到节气 ' + termName + '（视黄经 ' + termLon + ' 度）');
  }
  const hou = term.hou[houIndex - 1];

  const notes: string[] = [
    ORDER_SYSTEM_NOTE,
    DIVISION_NOTE,
    CATEGORY_NOTE,
    '当前归属口径：' + ORDER_SYSTEM_LABEL[orderSystem] + '；当前划分口径：' + DIVISION_LABEL[division] + '。',
  ];
  if (division === 'five-days') {
    notes.push('固定五日口径按 5×86400 秒自交节时刻起算，不按北京时间整日计数。');
  }

  return {
    solarTerm: termName,
    solarLongitudeDeg: termLon,
    houIndex,
    hou,
    orderSystem,
    division,
    boundaries,
    houStartUtcMs: boundaries[houIndex - 1].utcMs,
    houEndUtcMs: boundaries[houIndex].utcMs,
    notes,
  };
}

/** 归属口径与划分口径的文字说明，供导出与界面直接使用。 */
export function houConventionText(orderSystem: HouOrderSystem, division: HouDivision): string {
  return '归属：' + ORDER_SYSTEM_LABEL[orderSystem] + '；划分：' + DIVISION_LABEL[division] + '。';
}

/** 某归属口径下全部 72 候的候名（按节气顺序、候序顺序），用于不变量校验。 */
export function houNameSequence(orderSystem: HouOrderSystem = DEFAULT_HOU_ORDER_SYSTEM): string[] {
  const out: string[] = [];
  for (const t of houTable(orderSystem)) {
    for (const h of t.hou) out.push(h.name);
  }
  return out;
}

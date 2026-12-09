/**
 * 结构化导出：构建、规范化序列化、校验与脱敏。
 *
 * 见 schema.ts 的设计说明。本文件不含任何吉凶判断。
 */

import type { DeltaTResult } from '../astro/time.ts';
import type { WmmResult } from '../wmm/wmm.ts';
import type { LuopanReading } from '../compass/luopan.ts';
import { MOUNTAIN_CONVENTION } from '../compass/luopan.ts';
import type { TrueSolarTimeResult } from '../astro/true-solar-time.ts';
import type { SolarTermInstant } from '../astro/solar-terms.ts';
import { DEFAULT_LMT_UNTIL_YEAR } from '../cal/lunar.ts';
import type { LunarDate, LunarOptions } from '../cal/lunar.ts';
import type { BaziResult } from '../cal/ganzhi.ts';
import type { MoonPhase } from '../astro/moon.ts';
import type { SunTimes, HorizontalPosition } from '../astro/horizontal.ts';
import type { MansionPosition, MansionExtents } from '../astro/mansions.ts';
import type { FloorPlan, WallSunlight } from '../geo/floorplan.ts';
import type { SunPath } from '../geo/sun-path.ts';
import type { FloorPlanSectors, AnchorSector, WallSector } from '../fengshui/sectors.ts';
import type { BazhaiReading } from '../fengshui/bazhai.ts';
import type { XuanKongChart } from '../fengshui/xuankong.ts';
import { HOU_MAIN_SOURCE_ID, type HouAtResult } from '../culture/phenology.ts';
import { LEAP_MONTH_POLICY, type FestivalOccurrence } from '../culture/festivals.ts';
import type { LiuyaoResult } from '../liuyao/liuyao.ts';
import type { LubanMeasureResult } from '../luban/luban.ts';
import type { QimenResult } from '../qimen/qimen.ts';

import {
  SCHEMA_VERSION,
  ENGINE_ID,
  EXPORT_KINDS,
  REQUIRED_DISCLAIMERS,
  FORBIDDEN_PAYLOAD_KEYS,
  provenanceList,
  deltaTFromEntries,
  deltaTNotApplicable,
  type DeltaTEntry,
  type DeltaTExport,
  type ExportEnvelope,
  type ExportInput,
  type ExportKind,
} from './schema.ts';

// --------------------------------------------------------------------------
// 规范化序列化
// --------------------------------------------------------------------------

const MAX_DEPTH = 64;

function serialize(v: unknown, depth: number): string {
  if (depth > MAX_DEPTH) throw new Error('导出结构嵌套超过 ' + MAX_DEPTH + ' 层');
  if (v === null) return 'null';
  const t = typeof v;
  if (t === 'boolean') return v === true ? 'true' : 'false';
  if (t === 'number') {
    if (!Number.isFinite(v as number)) {
      throw new Error('导出结构含非有限数值：' + String(v) + '（NaN/Infinity 无法写入可复核的 JSON）');
    }
    return JSON.stringify(v);
  }
  if (t === 'string') return JSON.stringify(v);
  if (Array.isArray(v)) {
    return '[' + v.map((x) => serialize(x, depth + 1)).join(',') + ']';
  }
  if (t === 'object') {
    const rec = v as Record<string, unknown>;
    // 键排序，保证同一输入导出逐字节相同；值为 undefined 的键直接省略
    const keys = Object.keys(rec)
      .filter((k) => rec[k] !== undefined)
      .sort();
    return '{' + keys.map((k) => JSON.stringify(k) + ':' + serialize(rec[k], depth + 1)).join(',') + '}';
  }
  throw new Error('导出结构含不支持的类型：' + t);
}

/**
 * 规范化 JSON：对象键按字典序排序，undefined 省略，非有限数值抛错。
 *
 * 调用方可以自行对它做哈希，用于校验两份导出是否同源。
 * 本模块不引入 node:crypto，以保持引擎可移植。
 */
export function canonicalJson(value: unknown): string {
  return serialize(value, 0);
}

// --------------------------------------------------------------------------
// 通用构建
// --------------------------------------------------------------------------

export interface BuildParams {
  readonly kind: ExportKind;
  readonly generatedAtUtcMs: number;
  readonly input: ExportInput;
  readonly conventions: Readonly<Record<string, unknown>>;
  readonly deltaT: DeltaTExport;
  readonly provenanceIds: readonly string[];
  readonly notes?: readonly string[];
  readonly payload: unknown;
}

/** 把任意口径对象压平成可序列化的键值表；非标量值转成 JSON 字符串。 */
export function flattenConventions(obj: Readonly<Record<string, unknown>>): Record<string, string | number | boolean | null> {
  const out: Record<string, string | number | boolean | null> = {};
  for (const key of Object.keys(obj).sort()) {
    const v = obj[key];
    if (v === null || typeof v === 'string' || typeof v === 'boolean') {
      out[key] = v as string | boolean | null;
    } else if (typeof v === 'number') {
      if (!Number.isFinite(v)) throw new Error('口径字段 ' + key + ' 含非有限数值');
      out[key] = v;
    } else if (v === undefined) {
      continue;
    } else {
      out[key] = canonicalJson(v);
    }
  }
  return out;
}

function deltaTEntry(label: string, r: DeltaTResult): DeltaTEntry {
  return {
    label,
    seconds: r.seconds,
    source: r.source,
    reliable: r.reliable,
    uncertaintySeconds: r.uncertaintySeconds,
  };
}

/** 通用构建入口。各 kind 的 builder 都走这里，保证信封结构一致。 */
export function buildExport(p: BuildParams): ExportEnvelope {
  const conventions = flattenConventions(p.conventions);
  if (Object.keys(conventions).length === 0) {
    throw new Error('conventions 不能为空：口径必须随结果导出');
  }
  // ΔT 若用到 IERS 补点（1972-01 ~ 1973-01 及接缝月），必须把 IERS 来源一并登记，
  // 否则导出会漏报数据来源 —— 专业用户看到的 provenance 就不完整。
  const provenanceIds = [...p.provenanceIds];
  if (p.deltaT.applicable) {
    const usesIers = p.deltaT.entries.some(
      (e) => e.source === 'iers-c04' || e.source === 'iers-usno-seam',
    );
    if (usesIers) {
      for (const id of ['iers-eop-c04', 'iers-leap-second']) {
        if (!provenanceIds.includes(id)) provenanceIds.push(id);
      }
    }
  }
  const provenance = provenanceList(provenanceIds);
  if (provenance.length === 0) {
    throw new Error('provenance 不能为空：数据来源必须随结果导出');
  }
  return {
    schemaVersion: SCHEMA_VERSION,
    engine: ENGINE_ID,
    kind: p.kind,
    generatedAtUtcMs: p.generatedAtUtcMs,
    input: p.input,
    conventions,
    deltaT: p.deltaT,
    provenance,
    disclaimers: REQUIRED_DISCLAIMERS,
    notes: p.notes ?? [],
    redacted: false,
    payload: p.payload,
  };
}

// --------------------------------------------------------------------------
// 各 kind 的 builder
// --------------------------------------------------------------------------

/** 罗盘读数：磁偏角模型不涉及 ΔT。 */
export function exportCompassReading(
  reading: LuopanReading,
  input: ExportInput,
  generatedAtUtcMs: number,
): ExportEnvelope {
  return buildExport({
    kind: 'compass-reading',
    generatedAtUtcMs,
    input,
    conventions: {
      mountainConvention: MOUNTAIN_CONVENTION,
      declinationSource: reading.declinationSource,
      declinationSign: '东偏为正、西偏为负',
      modelValidRangeStart: reading.modelValidRange.start,
      modelValidRangeEnd: reading.modelValidRange.end,
      withinModelLifespan: reading.withinModelLifespan,
    },
    deltaT: deltaTNotApplicable('磁偏角由 WMM2025 按十进年份直接计算，不经 UTC→TT 转换，故不涉及 ΔT。'),
    provenanceIds: ['noaa-wmm2025'],
    notes: [
      ...(reading.inBlackoutZone ? ['该地水平磁场强度低于 2000 nT，处于 blackout 区，磁偏角结果不可用。'] : []),
      ...(reading.inCautionZone ? ['该地水平磁场强度低于 6000 nT，处于 caution 区，磁偏角精度下降。'] : []),
      ...(reading.withinModelLifespan ? [] : ['该日期超出 WMM2025 有效期，结果为外推。']),
    ],
    payload: reading,
  });
}

/** WMM 原始磁场分量。 */
export function exportWmm(result: WmmResult, input: ExportInput, generatedAtUtcMs: number): ExportEnvelope {
  return buildExport({
    kind: 'wmm',
    generatedAtUtcMs,
    input,
    conventions: {
      declinationSign: '东偏为正、西偏为负',
      units: '磁场强度 nT；角度为度',
      decimalYear: result.decimalYear,
    },
    deltaT: deltaTNotApplicable('WMM 按十进年份计算，不经 UTC→TT 转换，故不涉及 ΔT。'),
    provenanceIds: ['noaa-wmm2025'],
    notes: [
      ...(result.inBlackoutZone ? ['水平磁场强度低于 2000 nT，处于 blackout 区。'] : []),
      ...(result.inCautionZone ? ['水平磁场强度低于 6000 nT，处于 caution 区。'] : []),
    ],
    payload: result,
  });
}

/** 真太阳时 / 平太阳时 / 北京时间换算。 */
export function exportTrueSolarTime(
  result: TrueSolarTimeResult,
  input: ExportInput,
  generatedAtUtcMs: number,
): ExportEnvelope {
  return buildExport({
    kind: 'true-solar-time',
    generatedAtUtcMs,
    input,
    conventions: {
      timeBase: result.timeBase,
      longitude: result.longitude,
      equationOfTimeSource: 'Meeus 第 28 章（VSOP87D + IAU1980 章动 + 光行差）',
    },
    deltaT: deltaTFromEntries([deltaTEntry('时间换算', result.deltaT)]),
    provenanceIds: ['vsop87d', 'iau-precession-nutation', 'usno-deltat'],
    payload: result,
  });
}

/** 某年 24 节气。逐节气给出 ΔT，任一不可靠则信封层告警。 */
export function exportSolarTerms(
  terms: readonly SolarTermInstant[],
  year: number,
  input: ExportInput,
  generatedAtUtcMs: number,
): ExportEnvelope {
  if (terms.length === 0) throw new Error('节气列表为空');
  return buildExport({
    kind: 'solar-terms',
    generatedAtUtcMs,
    input,
    conventions: {
      definition: '节气时刻 = 太阳视黄经达到 30 度整数倍的时刻（日期真黄道与真春分点）',
      longitudeSource: 'VSOP87D 完整地球级数 + IAU1980 章动 + FK5 修正 + 光行差',
      year,
    },
    deltaT: deltaTFromEntries(terms.map((t) => deltaTEntry(t.name, t.deltaT))),
    provenanceIds: ['vsop87d', 'iau-precession-nutation', 'usno-deltat'],
    payload: terms,
  });
}

/** 农历日期。ΔT 藏在 LunarMonth 里，这里提到信封层。 */
export function exportLunarDate(
  date: LunarDate,
  input: ExportInput,
  generatedAtUtcMs: number,
): ExportEnvelope {
  return buildExport({
    kind: 'lunar-date',
    generatedAtUtcMs,
    input,
    conventions: {
      monthRule: '朔日定月：月首为包含该朔日的北京时间日',
      yearRule: '冬至定岁：含冬至的月为十一月',
      leapRule: '无中气置闰',
      zhongqiRule: '中气归属按北京时间日（beijing-day）',
      dayBoundaryClock: date.month.dayBoundaryClock,
      lmtUntilYear: date.month.lmtUntilYear,
      termDayBoundaryClock: date.month.termDayBoundaryClock,
      historicalBasis: 'GB/T 33661-2017 第 7.4 条：历史段以紫金山天文台数据为准',
    },
    deltaT: deltaTFromEntries([deltaTEntry('定朔', date.month.deltaT)]),
    provenanceIds: ['vsop87d', 'iau-precession-nutation', 'usno-deltat', 'hko-lunar', 'zijinshan'],
    notes: [
      ...(date.month.ambiguous
        ? ['定朔时刻距北京时间日界不足阈值，月首归属有歧义；alternativeStartDayNumber 给出另一种可能。']
        : []),
      ...(date.month.boundarySensitive
        ? ['该月朔时刻落在两种日界时钟（UTC+8 与北京地方平太阳时）的分歧带内，两种口径的初一相差一天；altBoundaryStartDayNumber 给出另一种口径下的初一。']
        : []),
      ...(date.isLeapMonth ? ['该月为闰月。'] : []),
    ],
    payload: date,
  });
}

/** 八字排盘。输入含生辰，属个人信息。 */
export function exportBazi(
  result: BaziResult,
  input: ExportInput,
  generatedAtUtcMs: number,
): ExportEnvelope {
  return buildExport({
    kind: 'bazi',
    generatedAtUtcMs,
    input: { ...input, containsPersonalData: true },
    conventions: result.conventions as unknown as Record<string, unknown>,
    deltaT: deltaTFromEntries([deltaTEntry('排盘', result.deltaT)]),
    provenanceIds: [
      'vsop87d',
      'iau-precession-nutation',
      'usno-deltat',
      'hko-lunar',
      'zijinshan',
      'zanggan',
    ],
    notes: result.notes,
    payload: {
      year: result.year,
      month: result.month,
      day: result.day,
      hour: result.hour,
      ganzhiYear: result.ganzhiYear,
      time: result.time,
      lunar: result.lunar,
      boundaries: result.boundaries,
    },
  });
}

/** 月相。moonPhaseAt 直接收儒略历书日（TT），不涉及 ΔT。 */
export function exportMoonPhase(
  phase: MoonPhase,
  input: ExportInput,
  generatedAtUtcMs: number,
): ExportEnvelope {
  return buildExport({
    kind: 'moon-phase',
    generatedAtUtcMs,
    input,
    conventions: {
      elongation: '日月视黄经差（度，[0,360)）',
      phaseNaming: '按视黄经差每 45 度一相，以四个主相为中心',
      lunarTheory: 'Meeus 第 47 章级数 + IAU1980 章动',
      latitudeHandling: '月相由黄经差决定，不受黄纬影响；定位到宿时黄纬不忽略（见 mansion 导出）',
    },
    deltaT: deltaTNotApplicable('月相按儒略历书日（TT）直接计算，不经 UTC→TT 转换，故不涉及 ΔT。'),
    provenanceIds: ['iau-precession-nutation'],
    payload: phase,
  });
}

/** 日出日落与上中天。 */
export function exportSunTimes(
  result: SunTimes,
  input: ExportInput,
  generatedAtUtcMs: number,
): ExportEnvelope {
  return buildExport({
    kind: 'sun-times',
    generatedAtUtcMs,
    input,
    conventions: {
      altitudeDeg: result.altitudeDeg,
      altitudeNote: '默认 -0.833 度（含大气折射与太阳半径）；与几何地平（0 度）口径不同',
      zoneOffsetHours: result.zoneOffsetHours,
      polarHandling: '极区返回 polarDay / polarNight，此时日出日落为 null',
    },
    deltaT: deltaTFromEntries([deltaTEntry('日出日落', result.deltaT)]),
    provenanceIds: ['vsop87d', 'iau-precession-nutation', 'usno-deltat'],
    notes: [
      ...(result.polarDay ? ['该日极昼，无日出日落。'] : []),
      ...(result.polarNight ? ['该日极夜，无日出日落。'] : []),
    ],
    payload: result,
  });
}

/** 太阳地平坐标。 */
export function exportSunHorizontal(
  pos: HorizontalPosition,
  input: ExportInput,
  generatedAtUtcMs: number,
): ExportEnvelope {
  return buildExport({
    kind: 'sun-horizontal',
    generatedAtUtcMs,
    input,
    conventions: {
      azimuth: '自正北起顺时针',
      altitude: '几何高度角，不含大气折射',
      siderealTime: 'Meeus 12.4（GMST/GAST）',
    },
    deltaT: deltaTFromEntries([deltaTEntry('太阳位置', pos.deltaT)]),
    provenanceIds: ['vsop87d', 'iau-precession-nutation', 'usno-deltat'],
    payload: pos,
  });
}

/** 二十八宿定位（单点）。 */
export function exportMansion(
  position: MansionPosition,
  input: ExportInput,
  generatedAtUtcMs: number,
): ExportEnvelope {
  const c = position.conventions;
  return buildExport({
    kind: 'mansion',
    generatedAtUtcMs,
    input,
    conventions: {
      epochJde: c.epochJde,
      epochOffsetYears: c.epochOffsetYears,
      epochReliable: c.epochReliable,
      frame: c.frame,
      circle: c.circle,
      properMotionApplied: c.properMotionApplied,
      nutationAppliedToStars: c.nutationAppliedToStars,
      ancientProvenance: c.ancientProvenance,
      ancientTableNote: c.ancientTableNote,
      ancientBoundaryMismatchDeg: c.ancientBoundaryMismatchDeg,
      ambiguityArcsec: c.ambiguityArcsec,
      notes: c.notes,
    },
    deltaT: deltaTNotApplicable('宿度按传入的儒略历书日（TT）计算，不经 UTC→TT 转换，故不涉及 ΔT。'),
    provenanceIds: ['hipparcos', 'bsc5', 'd3-celestial', 'iau-precession-nutation'],
    notes: [
      ...(position.ambiguous
        ? ['赤经距宿界不足 ' + c.ambiguityArcsec + ' 角秒，归属有歧义；alternative 给出相邻宿。']
        : []),
      ...(c.ancientProvenance === 'caller-supplied'
        ? ['古度取自调用方提供的宿度表；该表的历元与距星依据由调用方负责。']
        : []),
    ],
    payload: position,
  });
}

/** 二十八宿全表（某历元的 28 宿边界与宿度）。 */
export function exportMansionExtents(
  extents: MansionExtents,
  input: ExportInput,
  generatedAtUtcMs: number,
): ExportEnvelope {
  const c = extents.conventions;
  return buildExport({
    kind: 'mansion',
    generatedAtUtcMs,
    input,
    conventions: {
      epochJde: c.epochJde,
      epochOffsetYears: c.epochOffsetYears,
      epochReliable: c.epochReliable,
      frame: c.frame,
      circle: c.circle,
      ancientProvenance: c.ancientProvenance,
      ambiguityArcsec: c.ambiguityArcsec,
      notes: c.notes,
    },
    deltaT: deltaTNotApplicable('宿度按传入的儒略历书日（TT）计算，不经 UTC→TT 转换，故不涉及 ΔT。'),
    provenanceIds: ['hipparcos', 'bsc5', 'd3-celestial', 'iau-precession-nutation'],
    payload: extents,
  });
}

/** 户型几何。纯几何，不涉及 ΔT。 */
export function exportFloorPlan(
  plan: FloorPlan,
  input: ExportInput,
  generatedAtUtcMs: number,
): ExportEnvelope {
  return buildExport({
    kind: 'floor-plan',
    generatedAtUtcMs,
    input,
    conventions: {
      northBearingDeg: plan.northBearingDeg,
      northNote: '图面旋转口径：图上「上方」对应的真北方位角',
      winding: plan.counterClockwise ? '顶点按逆时针给出' : '顶点按顺时针给出',
      scope: '只做几何（面积、周长、墙体走向与外法线朝向）；不做 AR、不做遮挡与窗洞分析',
      units: '长度米、面积平方米、角度度',
    },
    deltaT: deltaTNotApplicable('户型几何为纯平面几何计算，不涉及时间转换，故不涉及 ΔT。'),
    provenanceIds: ['noaa-wmm2025'],
    payload: plan,
  });
}

/**
 * 墙体受光。
 *
 * 注意：wallSunlight 接受 deltaT 选项但**不在结果里返回 ΔT**，
 * 所以这里要求调用方把它实际使用的 DeltaTResult 一并传入，否则无法导出可复核的 ΔT 块。
 */
export function exportWallSunlight(
  walls: readonly WallSunlight[],
  deltaT: DeltaTResult,
  options: { readonly stepMinutes: number; readonly minAltitudeDeg: number; readonly zoneOffsetHours: number },
  input: ExportInput,
  generatedAtUtcMs: number,
): ExportEnvelope {
  return buildExport({
    kind: 'wall-sunlight',
    generatedAtUtcMs,
    input,
    conventions: {
      stepMinutes: options.stepMinutes,
      minAltitudeDeg: options.minAltitudeDeg,
      minAltitudeNote: '默认 0 度（几何地平）；与 sunTimes 的 -0.833 度口径不同',
      zoneOffsetHours: options.zoneOffsetHours,
      scope: '只算几何受光时长；不考虑遮挡、窗洞大小与墙体厚度',
      precision: '结果精度约 ±stepMinutes',
    },
    deltaT: deltaTFromEntries([deltaTEntry('受光计算', deltaT)]),
    provenanceIds: ['vsop87d', 'iau-precession-nutation', 'usno-deltat'],
    payload: walls,
  });
}

/**
 * 七十二候定位。四个候边界各自带 ΔT，逐条写进 deltaT 块。
 *
 * 来源只登记该候实际用到的那几个：主形来源 + 该候异文的来源。
 */
export function exportPhenology(
  result: HouAtResult,
  input: ExportInput,
  generatedAtUtcMs: number,
): ExportEnvelope {
  const ids = new Set<string>([
    HOU_MAIN_SOURCE_ID,
    'vsop87d',
    'iau-precession-nutation',
    'usno-deltat',
  ]);
  for (const v of result.hou.variants) ids.add(v.sourceId);
  return buildExport({
    kind: 'phenology',
    generatedAtUtcMs,
    input,
    conventions: {
      orderSystem: result.orderSystem,
      division: result.division,
      orderSystemNote: '通行整理本与今本《逸周书·时训解》两套归属并列，引擎不裁定何者为正',
      divisionNote: '24 节气 × 3 候 = 72 候是现代整理本的构造；三种划分口径均无外部基准可对拍',
      categoryNote: '物候类别（气象／植物／动物／农事）各来源均未逐候给出，category 恒为 null',
      mainSource: HOU_MAIN_SOURCE_ID,
    },
    deltaT: deltaTFromEntries(result.boundaries.map((b) => deltaTEntry(b.label, b.deltaT))),
    provenanceIds: Array.from(ids),
    notes: result.notes,
    payload: result,
  });
}

/**
 * 传统节日日期。逐条节日给出 ΔT；来源为该批节日实际引用的出处并集。
 */
export function exportFestivals(
  occurrences: readonly FestivalOccurrence[],
  lunarYear: number,
  input: ExportInput,
  generatedAtUtcMs: number,
  lunarOptions?: LunarOptions,
): ExportEnvelope {
  if (occurrences.length === 0) throw new Error('节日列表为空');
  const ids = new Set<string>([
    'vsop87d',
    'iau-precession-nutation',
    'usno-deltat',
    'hko-lunar',
    'zijinshan',
  ]);
  const entries: DeltaTEntry[] = [];
  const notes: string[] = [];
  const ruleTypes = new Set<string>();
  for (const o of occurrences) {
    for (const s of o.sources) ids.add(s);
    ruleTypes.add(o.ruleType);
    if (o.deltaT !== null) {
      entries.push(deltaTEntry(o.name + (o.variantId === null ? '' : '[' + o.variantId + ']'), o.deltaT));
    }
    for (const n of o.notes) if (!notes.includes(n)) notes.push(n);
  }
  const deltaT =
    entries.length > 0
      ? deltaTFromEntries(entries)
      : deltaTNotApplicable('本次没有任何节日解析出日期，无 ΔT 可记录。');
  return buildExport({
    kind: 'festival',
    generatedAtUtcMs,
    input,
    conventions: {
      lunarYear,
      monthRule: '朔日定月：月首为包含该朔日的北京时间日',
      yearRule: '冬至定岁：含冬至的月为十一月',
      leapRule: '无中气置闰',
      zhongqiRule: '中气归属按北京时间日（beijing-day）',
      leapMonthPolicy: LEAP_MONTH_POLICY,
      dayBoundaryClock: lunarOptions?.dayBoundaryClock ?? null,
      termDayBoundaryClock: lunarOptions?.termDayBoundaryClock ?? null,
      lmtUntilYear:
        lunarOptions?.dayBoundaryClock === 'historical'
          ? (lunarOptions.lmtUntilYear ?? DEFAULT_LMT_UNTIL_YEAR)
          : null,
      dayBoundaryNote:
        lunarOptions === undefined
          ? '调用方未传入农历口径，日界时钟未记录（引擎默认为 UTC+8）'
          : '日界时钟由调用方显式指定；与农历、节气、干支纪日同一日序轴',
      ruleTypes: Array.from(ruleTypes).sort(),
      variantsIncluded: occurrences.some((o) => o.variantId !== null),
      scope: '只出结构化日期与口径，不含任何节日文案或吉凶判断',
    },
    deltaT,
    provenanceIds: Array.from(ids),
    notes,
    payload: occurrences,
  });
}

/**
 * 六爻 / 梅花易数：起卦与装卦。
 *
 * 时间起卦的卦体由农历月/日与时刻推出，此时 result 携带 ΔT（定朔）；
 * 数字起卦与摇钱起卦由调用方直接给出卦体，不经时间转换，故 ΔT 不适用。
 * 载荷只含卦体与装卦事实，不含任何吉凶判断。
 */
export function exportLiuyao(
  result: LiuyaoResult & { readonly deltaT?: DeltaTResult },
  input: ExportInput,
  generatedAtUtcMs: number,
): ExportEnvelope {
  const ids = ['jingfang-najia', 'meihua-yishu'];
  const deltaT =
    result.deltaT !== undefined
      ? deltaTFromEntries([deltaTEntry('起卦取农历', result.deltaT)])
      : deltaTNotApplicable('数字起卦与摇钱起卦由调用方直接给出卦体，不经 UTC→TT 时间转换，故不涉及 ΔT。');
  if (result.deltaT !== undefined) {
    ids.push('vsop87d', 'iau-precession-nutation', 'usno-deltat', 'hko-lunar', 'zijinshan');
  }
  return buildExport({
    kind: 'liuyao',
    generatedAtUtcMs,
    input,
    conventions: {
      ...(result.conventions as Record<string, unknown>),
      palaceName: result.installation.palaceName,
      sequenceName: result.installation.sequenceName,
      scope: '只做起卦与装卦；不做吉凶断言、不做卦辞爻辞解读、不做应期推断',
    },
    deltaT,
    provenanceIds: ids,
    notes: result.notes,
    payload: {
      cast: result.cast,
      installation: result.installation,
      meihua: result.meihua,
    },
  });
}

/**
 * 鲁班尺 / 丁兰尺：长度→尺段刻度换算。
 *
 * 纯算术推导，不经 UTC→TT 时间转换，故 ΔT 不适用。
 * 载荷只含尺段刻度事实（门派、尺长、所落大格/小格与格内偏移），
 * 「财/病/离…」等为传统刻度名而非吉凶判断，不含任何吉凶断言。
 */
export function exportLuban(
  result: LubanMeasureResult,
  input: ExportInput,
  generatedAtUtcMs: number,
): ExportEnvelope {
  return buildExport({
    kind: 'luban',
    generatedAtUtcMs,
    input,
    conventions: result.conventions,
    deltaT: deltaTNotApplicable('鲁班尺/丁兰尺为分段刻度尺的长度换算，不经 UTC→TT 时间转换，故不涉及 ΔT。'),
    provenanceIds: ['luban-chi'],
    notes: result.notes,
    payload: {
      ruler: result.ruler,
      school: result.school,
      lengthMm: result.lengthMm,
      measuredMm: result.measuredMm,
      cycles: result.cycles,
      remainderMm: result.remainderMm,
      hit: result.hit,
    },
  });
}

/**
 * 奇门遁甲：定局（拆补法 / 符头法）与五层盘（三奇六仪 / 九星 / 八门 / 八神）。
 *
 * 四柱经本引擎干支模块推得（定气节气 + 干支纪日），故结果携带 ΔT。
 * 载荷只含定局与盘面事实（局数、阴阳、三元、符头、地盘/天盘、九星、八门、八神、旬空孤虚），
 * 不含任何格局吉凶、旺相休囚或门迫宫迫判断。
 */
export function exportQimen(
  result: QimenResult,
  input: ExportInput,
  generatedAtUtcMs: number,
): ExportEnvelope {
  return buildExport({
    kind: 'qimen',
    generatedAtUtcMs,
    input,
    conventions: {
      ...(result.conventions as Record<string, unknown>),
      scope: '只做排局（定局与五层盘）；不做格局吉凶、不做旺相休囚、不做门迫宫迫、不做改运建议',
    },
    deltaT: deltaTFromEntries([deltaTEntry('排局取节气', result.deltaT)]),
    provenanceIds: ['qimen-dunjia-guji', 'vsop87d', 'iau-precession-nutation', 'usno-deltat'],
    notes: result.notes,
    payload: {
      wallClock: result.wallClock,
      pillars: result.pillars,
      ju: result.ju,
      chart: result.chart,
    },
  });
}

/**
 * 环境测量层 · 太阳轨迹（望气中可测量的那一半）。
 *
 * 只给「几何上太阳在哪」：采样点、正午高度角与昼长；载荷不含遮挡与实际照度，
 * 更不含任何「气」的吉凶释义。
 */
export function exportSunPath(
  path: SunPath,
  input: ExportInput,
  generatedAtUtcMs: number,
): ExportEnvelope {
  return buildExport({
    kind: 'sun-path',
    generatedAtUtcMs,
    input,
    conventions: {
      convention: path.convention,
      stepMinutes: path.stepMinutes,
      zoneOffsetHours: path.zoneOffsetHours,
      azimuth: '自真北起顺时针',
      scope: '只算太阳几何轨迹与昼长；不含云量、周边遮挡与地表反射等实际照度因素',
    },
    deltaT: deltaTFromEntries([deltaTEntry('太阳轨迹', path.times.deltaT)]),
    provenanceIds: ['vsop87d', 'iau-precession-nutation', 'usno-deltat'],
    notes: [
      ...(path.polarDay ? ['该日极昼，太阳整日不落地平。'] : []),
      ...(path.polarNight ? ['该日极夜，太阳整日不升出地平。'] : []),
    ],
    payload: path,
  });
}

/** 人居环境测量台的合并载荷：方位几何 + 太阳轨迹 + 八宅/玄空排盘（皆为可核对事实）。 */
export interface FengshuiLayoutParts {
  readonly sectors: FloorPlanSectors;
  readonly anchors?: readonly AnchorSector[];
  readonly walls?: readonly WallSector[];
  readonly bazhai?: BazhaiReading | null;
  readonly xuankong?: XuanKongChart | null;
  readonly sunPath?: SunPath | null;
}

/**
 * 人居环境测量台：立极点/宫位、太阳轨迹与八宅/玄空排盘合为一图导出。
 *
 * 载荷只含可核对的几何与排盘事实（某点归某宫、某宫落某星、某时刻太阳在哪），
 * 不含吉凶旺衰、宜忌或布局建议。
 */
export function exportFengshuiLayout(
  parts: FengshuiLayoutParts,
  input: ExportInput,
  generatedAtUtcMs: number,
): ExportEnvelope {
  const hasPaiPan =
    (parts.bazhai !== undefined && parts.bazhai !== null) ||
    (parts.xuankong !== undefined && parts.xuankong !== null);
  const provenanceIds: string[] = [];
  if (hasPaiPan) provenanceIds.push('bazhai-xuankong-guji');
  if (parts.sunPath !== undefined && parts.sunPath !== null) {
    provenanceIds.push('vsop87d', 'iau-precession-nutation', 'usno-deltat');
  }
  // 纯几何（只出宫位归属）时，真北基准沿用罗盘口径，登记 WMM 来源
  if (provenanceIds.length === 0) provenanceIds.push('noaa-wmm2025');
  const deltaT =
    parts.sunPath !== undefined && parts.sunPath !== null
      ? deltaTFromEntries([deltaTEntry('太阳轨迹', parts.sunPath.times.deltaT)])
      : deltaTNotApplicable('方位几何归属与八宅/玄空排盘为纯几何与口诀推算，不经 UTC→TT 时间转换，故不涉及 ΔT。');
  const notes: string[] = [];
  if (parts.xuankong !== undefined && parts.xuankong !== null) {
    for (const n of parts.xuankong.notes) notes.push('玄空：' + n);
  }
  return buildExport({
    kind: 'fengshui-layout',
    generatedAtUtcMs,
    input,
    conventions: {
      sectorConvention: parts.sectors.convention,
      ...(parts.bazhai !== undefined && parts.bazhai !== null ? { bazhaiConvention: parts.bazhai.convention } : {}),
      ...(parts.xuankong !== undefined && parts.xuankong !== null ? { xuankongConvention: parts.xuankong.conventions } : {}),
      ...(parts.sunPath !== undefined && parts.sunPath !== null ? { sunPathConvention: parts.sunPath.convention } : {}),
      scope: '只出方位归属、太阳轨迹与排盘事实（某宫落某星）；不做吉凶旺衰断言、不给布局建议',
    },
    deltaT,
    provenanceIds,
    notes,
    payload: parts,
  });
}

// --------------------------------------------------------------------------
// 校验
// --------------------------------------------------------------------------

export interface ValidationResult {
  readonly ok: boolean;
  readonly errors: readonly string[];
}

function isPlainObject(v: unknown): v is Record<string, unknown> {
  return typeof v === 'object' && v !== null && !Array.isArray(v);
}

/** 深度扫描，收集所有命中的禁用键名（含路径）。 */
function findForbiddenKeys(value: unknown, path: string, out: string[], depth: number): void {
  if (depth > MAX_DEPTH) return;
  if (Array.isArray(value)) {
    for (let i = 0; i < value.length; i++) findForbiddenKeys(value[i], path + '[' + i + ']', out, depth + 1);
    return;
  }
  if (!isPlainObject(value)) return;
  for (const key of Object.keys(value)) {
    const lower = key.toLowerCase();
    for (const bad of FORBIDDEN_PAYLOAD_KEYS) {
      if (lower.includes(bad.toLowerCase())) {
        out.push(path + '.' + key + '（命中禁用词「' + bad + '」）');
        break;
      }
    }
    findForbiddenKeys(value[key], path + '.' + key, out, depth + 1);
  }
}

/**
 * 校验一份导出是否满足 schema 契约。
 *
 * 这是机械校验：结构、版本、口径非空、ΔT 自洽、来源非空、免责标注齐全、
 * 以及禁用键名扫描。它不能替代内容审核。
 */
export function validateExport(value: unknown): ValidationResult {
  const errors: string[] = [];
  if (!isPlainObject(value)) {
    return { ok: false, errors: ['导出必须是对象'] };
  }

  if (typeof value.schemaVersion !== 'string') {
    errors.push('缺 schemaVersion');
  } else if (value.schemaVersion.split('.')[0] !== SCHEMA_VERSION.split('.')[0]) {
    errors.push('schemaVersion 主版本不兼容：' + value.schemaVersion + '，本实现支持 ' + SCHEMA_VERSION);
  }
  if (typeof value.engine !== 'string' || value.engine.length === 0) errors.push('缺 engine');
  if (typeof value.kind !== 'string' || !EXPORT_KINDS.includes(value.kind as ExportKind)) {
    errors.push('kind 非法：' + String(value.kind));
  }
  if (typeof value.generatedAtUtcMs !== 'number' || !Number.isFinite(value.generatedAtUtcMs)) {
    errors.push('generatedAtUtcMs 必须是有限数值');
  }

  if (!isPlainObject(value.input)) {
    errors.push('缺 input');
  } else {
    if (typeof value.input.containsPersonalData !== 'boolean') errors.push('input.containsPersonalData 必须是布尔值');
    if (!isPlainObject(value.input.fields)) errors.push('input.fields 必须是对象');
  }

  if (!isPlainObject(value.conventions)) {
    errors.push('缺 conventions');
  } else if (Object.keys(value.conventions).length === 0) {
    errors.push('conventions 不能为空：口径必须随结果导出');
  }

  const dt = value.deltaT;
  if (!isPlainObject(dt)) {
    errors.push('缺 deltaT（不适用时也必须显式声明）');
  } else {
    if (typeof dt.applicable !== 'boolean') {
      errors.push('deltaT.applicable 必须是布尔值');
    } else if (dt.applicable === false) {
      if (typeof dt.notApplicableReason !== 'string' || dt.notApplicableReason.trim().length === 0) {
        errors.push('deltaT.applicable=false 时必须写明 notApplicableReason');
      }
      if (!Array.isArray(dt.entries) || dt.entries.length !== 0) {
        errors.push('deltaT.applicable=false 时 entries 必须为空数组');
      }
    } else {
      if (!Array.isArray(dt.entries) || dt.entries.length === 0) {
        errors.push('deltaT.applicable=true 时 entries 不能为空');
      } else {
        for (let i = 0; i < dt.entries.length; i++) {
          const e = dt.entries[i];
          if (!isPlainObject(e)) {
            errors.push('deltaT.entries[' + i + '] 必须是对象');
            continue;
          }
          if (typeof e.label !== 'string') errors.push('deltaT.entries[' + i + '].label 缺失');
          if (typeof e.seconds !== 'number' || !Number.isFinite(e.seconds)) {
            errors.push('deltaT.entries[' + i + '].seconds 必须是有限数值');
          }
          if (typeof e.reliable !== 'boolean') errors.push('deltaT.entries[' + i + '].reliable 必须是布尔值');
          if (e.uncertaintySeconds !== null && (typeof e.uncertaintySeconds !== 'number' || !Number.isFinite(e.uncertaintySeconds))) {
            errors.push('deltaT.entries[' + i + '].uncertaintySeconds 必须是有限数值或 null');
          }
        }
      }
      const unreliable = Array.isArray(dt.entries) ? dt.entries.filter((e) => isPlainObject(e) && e.reliable === false) : [];
      if (unreliable.length > 0 && dt.allReliable !== false) {
        errors.push('存在不可靠 ΔT 条目时 allReliable 必须为 false');
      }
      if (unreliable.length > 0 && (typeof dt.warning !== 'string' || dt.warning.length === 0)) {
        errors.push('存在不可靠 ΔT 条目时必须给出 warning');
      }
    }
  }

  if (!Array.isArray(value.provenance) || value.provenance.length === 0) {
    errors.push('provenance 不能为空：数据来源必须随结果导出');
  } else {
    for (let i = 0; i < value.provenance.length; i++) {
      const p = value.provenance[i];
      if (!isPlainObject(p)) {
        errors.push('provenance[' + i + '] 必须是对象');
        continue;
      }
      for (const f of ['id', 'title', 'licence', 'note'] as const) {
        if (typeof p[f] !== 'string' || (p[f] as string).length === 0) {
          errors.push('provenance[' + i + '].' + f + ' 缺失');
        }
      }
      if (!['cleared', 'not-cleared', 'unverified'].includes(p.commercialUse as string)) {
        errors.push('provenance[' + i + '].commercialUse 非法：' + String(p.commercialUse));
      }
    }
  }

  if (!Array.isArray(value.disclaimers)) {
    errors.push('缺 disclaimers');
  } else {
    for (const d of REQUIRED_DISCLAIMERS) {
      if (!value.disclaimers.includes(d)) errors.push('disclaimers 缺少必需条目：' + d);
    }
  }

  if (!Array.isArray(value.notes)) {
    errors.push('notes 必须是数组');
  } else {
    for (let i = 0; i < value.notes.length; i++) {
      if (typeof value.notes[i] !== 'string') errors.push('notes[' + i + '] 必须是字符串');
    }
  }

  if (typeof value.redacted !== 'boolean') errors.push('redacted 必须是布尔值');
  // 注意不能只判 'payload' in value：payload 为 undefined 时键存在但 canonicalJson 会把它省略，
  // 序列化后的导出就没有载荷了。
  if (value.payload === undefined) errors.push('缺 payload');

  const forbidden: string[] = [];
  findForbiddenKeys(value.payload, 'payload', forbidden, 0);
  if (isPlainObject(value.conventions)) findForbiddenKeys(value.conventions, 'conventions', forbidden, 0);
  for (const f of forbidden) errors.push('载荷含禁用字段：' + f);

  return { ok: errors.length === 0, errors };
}

// --------------------------------------------------------------------------
// 脱敏
// --------------------------------------------------------------------------

/** 导出中属于个人信息的输入键名。 */
export const PERSONAL_INPUT_KEYS: readonly string[] = [
  'birthUtcMs',
  'birthLongitude',
  'birthLatitude',
  'birthPlaceName',
  'name',
  'gender',
];

/**
 * 载荷本身即可反推个人信息的种类。
 *
 * 八字四柱是准标识符：即便清掉 input，四柱 + 农历日期仍能把生辰反推到很窄的范围，
 * 因此这类导出不能声称已匿名化。
 */
export const QUASI_IDENTIFYING_KINDS: readonly ExportKind[] = ['bazi'];

export interface RedactOptions {
  /**
   * 对 QUASI_IDENTIFYING_KINDS 的种类，必须显式确认「载荷仍可反推个人信息」，
   * 否则 redactExport 抛错。
   */
  readonly acknowledgeQuasiIdentifying?: boolean;
}

/**
 * 清除 input 中的个人信息键。
 *
 * 对八字这类准标识符种类，除非调用方显式确认，否则拒绝执行 ——
 * 因为清掉 input 并不等于匿名化，声称已脱敏会误导下游。
 */
export function redactExport(envelope: ExportEnvelope, options: RedactOptions = {}): ExportEnvelope {
  const quasi = QUASI_IDENTIFYING_KINDS.includes(envelope.kind);
  if (quasi && options.acknowledgeQuasiIdentifying !== true) {
    throw new Error(
      '种类 ' + envelope.kind + ' 的载荷本身可反推个人信息（四柱是准标识符），' +
      '清除 input 不等于匿名化。如确需导出，请传 acknowledgeQuasiIdentifying: true。',
    );
  }

  const fields: Record<string, string | number | boolean | null> = {};
  for (const key of Object.keys(envelope.input.fields)) {
    const isPersonal = PERSONAL_INPUT_KEYS.some((p) => key.toLowerCase() === p.toLowerCase());
    fields[key] = isPersonal ? null : envelope.input.fields[key];
  }

  const notes = [
    ...envelope.notes,
    '已清除 input 中的个人信息键。',
    ...(quasi
      ? ['注意：本种类载荷本身可反推个人信息（如四柱可反推生辰范围），本导出仍属个人信息，不可当作匿名数据处理。']
      : []),
  ];

  return {
    ...envelope,
    input: { containsPersonalData: quasi, fields },
    notes,
    redacted: true,
  };
}
/**
 * 引擎统一入口（luopan-core）。
 *
 * 五条路径在此汇总，调用方只需 import 这一个模块：
 *   ① 测量仪器化  罗盘 / 真北校正 / 二十四山 / WMM2025 磁偏角
 *   ② 天文历法化  节气 / 太阳时 / 月相 / 二十八宿 / 农历 / 干支八字
 *   ③ 建筑环境化  太阳高度角方位角 / 日出日落 / 日照时长 / 户型几何 / 立极点与宫位 / 环境-行为提示
 *   ④ 专业用户化  结构化导出（口径、ΔT、来源许可、免责标注随结果走）
 *   ⑤ 文化内容化  七十二候 / 传统节日 / 每日一节气 / 风水术语史
 *
 * 两条硬约束：
 *   1. 本文件只做再导出与组合，**不替调用方选口径**。所有口径都从 options 透传，
 *      并在返回结果的 conventions 里如实回显（含引擎实际生效的默认值）。
 *   2. 运行时不得依赖验证库（astronomia / lunar-javascript / astronomy-engine
 *      只是 devDependencies），由 scripts/gate-engine.mjs 机械检查。
 */

// --------------------------------------------------------------------------
// 再导出
// --------------------------------------------------------------------------

export * from './astro/time.ts';
export * from './astro/vsop87.ts';
export * from './astro/nutation.ts';
export * from './astro/precession.ts';
export * from './astro/sun.ts';
export * from './astro/solar-terms.ts';
export * from './astro/true-solar-time.ts';
export * from './astro/moon.ts';
export * from './astro/horizontal.ts';
export * from './astro/mansions.ts';
export * from './cal/lunar.ts';
export * from './cal/ganzhi.ts';
export * from './cal/zanggan.ts';
export * from './ziwei/ziwei.ts';
export * from './liuyao/liuyao.ts';
export * from './luban/luban.ts';
export * from './qimen/qimen.ts';
export * from './compass/luopan.ts';
export * from './wmm/wmm.ts';
export * from './geo/floorplan.ts';
export * from './geo/sun-path.ts';
export * from './sky/index.ts';
export * from './fengshui/sectors.ts';
export * from './fengshui/environment.ts';
export * from './fengshui/bazhai.ts';
export * from './fengshui/xuankong.ts';
export * from './fengshui/glossary.ts';
export * from './culture/index.ts';
export * from './export/index.ts';

// --------------------------------------------------------------------------
// 引擎清单：五条路径 -> 模块 -> 门禁
// --------------------------------------------------------------------------

import { ENGINE_ID, SCHEMA_VERSION } from './export/schema.ts';

/**
 * 引擎清单。scripts/gate-engine.mjs 会逐条核对：模块文件存在、门禁脚本存在。
 * 清单本身不参与计算，只用于让「哪条路径由哪个门禁保证」这件事可机械检查。
 */
export const ENGINE_MANIFEST = {
  engine: ENGINE_ID,
  schemaVersion: SCHEMA_VERSION,
  paths: [
    {
      id: 'instrument',
      title: '① 测量仪器化',
      modules: ['src/compass/luopan.ts', 'src/wmm/wmm.ts'],
      gates: ['scripts/gate-compass.mjs'],
    },
    {
      id: 'astronomy',
      title: '② 天文历法化',
      modules: [
        'src/astro/time.ts',
        'src/astro/sun.ts',
        'src/astro/solar-terms.ts',
        'src/astro/true-solar-time.ts',
        'src/astro/moon.ts',
        'src/astro/mansions.ts',
        'src/cal/lunar.ts',
        'src/cal/ganzhi.ts',
        'src/cal/zanggan.ts',
        'src/ziwei/ziwei.ts',
        'src/liuyao/liuyao.ts',
        'src/luban/luban.ts',
        'src/qimen/qimen.ts',
        'src/fengshui/bazhai.ts',
        'src/fengshui/xuankong.ts',
      ],
      gates: [
        'scripts/gate-terms-hko.mjs',
        'scripts/gate-lunar-hko.mjs',
        'scripts/gate-lunar-dayboundary.mjs',
        'scripts/gate-moon-ganzhi.mjs',
        'scripts/gate-mansions.mjs',
        'scripts/gate-jieqi.mjs',
        'scripts/gate-bazi.mjs',
        'scripts/gate-ziwei.mjs',
        'scripts/gate-liuyao.mjs',
        'scripts/gate-luban.mjs',
        'scripts/gate-qimen.mjs',
      ],
    },
    {
      id: 'architecture',
      title: '③ 建筑环境化',
      modules: [
        'src/astro/horizontal.ts',
        'src/geo/floorplan.ts',
        'src/geo/sun-path.ts',
        'src/fengshui/sectors.ts',
        'src/fengshui/environment.ts',
      ],
      gates: ['scripts/gate-sunrise.mjs', 'scripts/gate-fengshui.mjs'],
    },
    {
      id: 'professional',
      title: '④ 专业用户化',
      modules: ['src/export/schema.ts', 'src/export/export.ts', 'src/export/index.ts'],
      gates: ['scripts/gate-export.mjs'],
    },
    {
      id: 'culture',
      title: '⑤ 文化内容化',
      modules: [
        'src/culture/phenology.ts',
        'src/culture/festivals.ts',
        'src/culture/index.ts',
        'src/fengshui/glossary.ts',
      ],
      gates: ['scripts/gate-culture.mjs'],
    },
  ],
} as const;

// --------------------------------------------------------------------------
// 每日一节气：一个时刻 -> 节气 / 物候 / 节日 / 农历 / 月相 / 太阳宿
// --------------------------------------------------------------------------

import { utcMsToJd, jdUtcToJde, type DeltaTOptions, type DeltaTModel, type DeltaTSource } from './astro/time.ts';
import { jieBracketAround, type SolarTermInstant } from './astro/solar-terms.ts';
import { moonPhaseAt, type MoonPhase } from './astro/moon.ts';
import { sunMansion, type BodyMansionPosition, type MansionOptions } from './astro/mansions.ts';
import {
  lunarDateFromUtc,
  dayNumberOfJdUtc,
  beijingDateOfJdUtc,
  DEFAULT_DAY_BOUNDARY_CLOCK,
  DEFAULT_LMT_UNTIL_YEAR,
  DEFAULT_ZHONGQI_RULE,
  DEFAULT_AMBIGUITY_SECONDS,
  type CivilDate,
  type DayBoundaryClock,
  type LunarDate,
  type LunarOptions,
  type ZhongqiRule,
} from './cal/lunar.ts';
import {
  houAt,
  DEFAULT_HOU_ORDER_SYSTEM,
  DEFAULT_HOU_DIVISION,
  type HouAtResult,
  type HouOptions,
} from './culture/phenology.ts';
import { festivalsOnDay, type FestivalOccurrence } from './culture/festivals.ts';

export interface DailyAlmanacOptions {
  /** ΔT 口径，统一透传给全部子计算 */
  readonly deltaT?: DeltaTOptions;
  /** 农历口径：日界时钟、中气归属、节气日期口径、歧义阈值 */
  readonly lunar?: Omit<LunarOptions, 'deltaT'>;
  /** 物候口径：候归属与候划分 */
  readonly hou?: Omit<HouOptions, 'deltaT'>;
  /** 节日口径：是否输出各变体（默认 true） */
  readonly festival?: { readonly includeVariants?: boolean };
  /** 二十八宿口径：参考系、分圆、古度表、歧义阈值 */
  readonly mansion?: MansionOptions;
}

export interface DailyAlmanacConventions {
  readonly lunar: {
    /** 调用方所选（或引擎默认）的月首日界时钟 */
    readonly dayBoundaryClock: DayBoundaryClock;
    /** historical 口径下的切换年；其余口径为 null */
    readonly lmtUntilYear: number | null;
    /** 节气日期口径；null 表示沿用月首口径 */
    readonly termDayBoundaryClock: DayBoundaryClock | null;
    readonly zhongqiRule: ZhongqiRule;
    readonly ambiguitySeconds: number;
    /** 本月实际生效的月首日界时钟（从月份结果回读，historical 会按年份解析） */
    readonly resolvedMonthDayBoundaryClock: 'utc+8' | 'beijing-lmt';
    /** 本月实际生效的节气日期日界时钟 */
    readonly resolvedTermDayBoundaryClock: 'utc+8' | 'beijing-lmt';
    /** 本月实际生效的切换年（从月份结果回读） */
    readonly resolvedLmtUntilYear: number | null;
  };
  readonly hou: {
    readonly orderSystem: string;
    readonly division: string;
  };
  readonly festival: { readonly includeVariants: boolean };
  readonly mansion: {
    readonly frame: string;
    readonly circle: string;
    readonly ambiguityArcsec: number;
    readonly ancientProvenance: string;
    readonly ancientTableNote: string | null;
  };
  readonly deltaT: {
    readonly model: DeltaTModel;
    readonly fixedSeconds: number | null;
    readonly seconds: number;
    readonly source: DeltaTSource;
    readonly reliable: boolean;
    readonly uncertaintySeconds: number | null;
  };
}

export interface DailyAlmanac {
  /** 输入时刻（Unix 毫秒，UTC），未做任何修正 */
  readonly utcMs: number;
  /** 该时刻所属的日序（按所选月首日界时钟） */
  readonly dayNumber: number;
  /** 同一时刻的北京时间公历日期 */
  readonly beijingDate: CivilDate;
  readonly lunar: LunarDate;
  /** 前后最近的两个「节」（八字月柱分界），非「气」 */
  readonly jieBracket: { readonly prev: SolarTermInstant; readonly next: SolarTermInstant };
  /** 当前节气与所属候 */
  readonly hou: HouAtResult;
  /** 当天的传统节日（主口径 + 各变体，取决于 festival.includeVariants） */
  readonly festivals: readonly FestivalOccurrence[];
  readonly moonPhase: MoonPhase;
  /** 太阳所在宿 */
  readonly sunMansion: BodyMansionPosition;
  /** 本次计算实际生效的全部口径，含引擎默认值 */
  readonly conventions: DailyAlmanacConventions;
  /** 需要提示调用方的口径冲突、歧义与不可靠项 */
  readonly notes: readonly string[];
}

/**
 * 每日一节气：把一个时刻展开成节气、物候、节日、农历、月相与太阳宿。
 *
 * 只做组合，不做判断，也不替调用方选口径：
 *   - 口径一律从 options 透传，缺省时用各模块自己的默认常量；
 *   - conventions 里同时给出「调用方所选」与「本月实际生效」两套值，
 *     historical 口径下二者可能不同（切换年之前用北京地方平太阳时）；
 *   - 任何歧义、口径冲突、ΔT 不可靠都写进 notes，不静默吞掉。
 *
 * 注意：节气与候的边界是**时刻**，而农历日与节日是**日**。
 * 因此同一时刻的「今天」按所选日界时钟判定，与 UTC 日期可能不同。
 */
export function dailyAlmanac(utcMs: number, options: DailyAlmanacOptions = {}): DailyAlmanac {
  const dtOpts: DeltaTOptions = options.deltaT ?? {};
  const lunarPassed = options.lunar ?? {};
  const lunarOptions: LunarOptions = { ...lunarPassed, deltaT: dtOpts };
  const houOptions: HouOptions = { ...(options.hou ?? {}), deltaT: dtOpts };

  const jdUtc = utcMsToJd(utcMs);
  const conv = jdUtcToJde(jdUtc, dtOpts);
  const dayNumber = dayNumberOfJdUtc(jdUtc, lunarOptions);
  const lunar = lunarDateFromUtc(utcMs, lunarOptions);
  const jieBracket = jieBracketAround(jdUtc, dtOpts);
  const hou = houAt(utcMs, houOptions);
  const includeVariants = options.festival?.includeVariants ?? true;
  const festivals = festivalsOnDay(dayNumber, { lunar: lunarOptions, includeVariants });
  const moonPhase = moonPhaseAt(conv.jde);
  const sun = sunMansion(conv.jde, options.mansion ?? {});

  const month = lunar.month;
  const chosenClock = lunarPassed.dayBoundaryClock ?? DEFAULT_DAY_BOUNDARY_CLOCK;

  const notes: string[] = [];
  for (const n of hou.notes) notes.push('物候：' + n);
  if (month.ambiguous) {
    notes.push(
      '农历：该月朔时刻距日界仅 ' + month.secondsToNearestMidnight.toFixed(1) +
      ' 秒，模型精度不足以断定初一是哪一天；alternativeStartDayNumber 给出另一种可能。',
    );
  }
  if (month.boundarySensitive) {
    notes.push(
      '农历：该月朔落在两种日界时钟的差异区间内（14 分 20 秒），换一种日界口径初一可能变为日序 ' +
      String(month.altBoundaryStartDayNumber) + '。',
    );
  }
  if (!conv.deltaT.reliable) {
    notes.push(
      'ΔT：本次所用 ΔT 来自 ' + conv.deltaT.source + '，属外推或拟合值，无有依据的不确定性上界；' +
      '节气与交节时刻应视为不确定。',
    );
  }
  for (const n of sun.conventions.notes) notes.push('二十八宿：' + n);

  return {
    utcMs,
    dayNumber,
    beijingDate: beijingDateOfJdUtc(jdUtc),
    lunar,
    jieBracket,
    hou,
    festivals,
    moonPhase,
    sunMansion: sun,
    conventions: {
      lunar: {
        dayBoundaryClock: chosenClock,
        lmtUntilYear:
          lunarPassed.lmtUntilYear ??
          (chosenClock === 'historical' ? DEFAULT_LMT_UNTIL_YEAR : null),
        termDayBoundaryClock: lunarPassed.termDayBoundaryClock ?? null,
        zhongqiRule: lunarPassed.zhongqiRule ?? DEFAULT_ZHONGQI_RULE,
        ambiguitySeconds: lunarPassed.ambiguitySeconds ?? DEFAULT_AMBIGUITY_SECONDS,
        resolvedMonthDayBoundaryClock: month.dayBoundaryClock,
        resolvedTermDayBoundaryClock: month.termDayBoundaryClock,
        resolvedLmtUntilYear: month.lmtUntilYear,
      },
      hou: { orderSystem: hou.orderSystem, division: hou.division },
      festival: { includeVariants },
      mansion: {
        frame: sun.conventions.frame,
        circle: sun.conventions.circle,
        ambiguityArcsec: sun.conventions.ambiguityArcsec,
        ancientProvenance: sun.conventions.ancientProvenance,
        ancientTableNote: sun.conventions.ancientTableNote,
      },
      deltaT: {
        model: dtOpts.model ?? 'auto',
        fixedSeconds: dtOpts.fixedSeconds ?? null,
        seconds: conv.deltaT.seconds,
        source: conv.deltaT.source,
        reliable: conv.deltaT.reliable,
        uncertaintySeconds: conv.deltaT.uncertaintySeconds,
      },
    },
    notes,
  };
}

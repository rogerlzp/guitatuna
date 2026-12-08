/**
 * 天文时间基准：儒略日、TT/UTC 转换、ΔT。
 *
 * 这里最重要的设计决定是：ΔT 不是一个「隐藏常量」，而是一个**显式口径**。
 * 节气时刻对 ΔT 极其敏感（1 秒 ΔT 误差 = 1 秒节气误差），而 ΔT 在未来无法预测，
 * 在 1972 年以前只有拟合多项式；1972-01 ~ 1973-01 由 IERS 实测补点覆盖。
 * 因此每次计算都必须返回「用了哪个 ΔT、可靠不可靠」。
 *
 * 实测表由两段来源拼成（USNO 1973-02 起 + IERS 补点 1972-01 ~ 1973-01），
 * 所以来源标注不是一个值：IERS 段、USNO 段、以及两段之间的接缝月分别标注。
 */

/** J2000.0 历元：2000-01-01 12:00 TT，儒略日 2451545.0 */
export const J2000 = 2451545.0;
/** Unix 纪元（1970-01-01T00:00:00Z）对应的儒略日 */
export const JD_UNIX_EPOCH = 2440587.5;
export const MS_PER_DAY = 86400000;
export const SECONDS_PER_DAY = 86400;
/** 儒略世纪（36525 日） */
export const DAYS_PER_CENTURY = 36525;
/** 儒略千年（365250 日） */
export const DAYS_PER_MILLENNIUM = 365250;

export function utcMsToJd(ms: number): number {
  return ms / MS_PER_DAY + JD_UNIX_EPOCH;
}

export function jdToUtcMs(jd: number): number {
  return (jd - JD_UNIX_EPOCH) * MS_PER_DAY;
}

/**
 * 由儒略日求十进制年。
 *
 * 采用线性近似：2000 + (jd - J2000) / 365.2425。
 * 与真实十进制年的最大偏差约 0.002 年（约 0.7 日）；ΔT 日变化约 0.002 秒，
 * 因此对 ΔT 查表的影响在 0.002 秒量级，可忽略。
 */
export function decimalYearFromJd(jd: number): number {
  return 2000 + (jd - J2000) / 365.2425;
}

// --------------------------------------------------------------------------
// ΔT
// --------------------------------------------------------------------------

/** ΔT 的取值来源 */
export type DeltaTSource =
  /** USNO 实测表（1973-02 ~ 2023-05），线性插值 */
  | 'usno-table'
  /**
   * IERS EOP 20 C04 + Leap_Second.dat 推得的实测点（1972-01 ~ 1973-01）：
   * ΔT = 32.184 + (TAI-UTC) - (UT1-UTC)。许可未核实。
   */
  | 'iers-c04'
  /**
   * 接缝月（1973-01 → 1973-02）：IERS 末行与 USNO 首行之间线性插值，两个来源混用。
   */
  | 'iers-usno-seam'
  /** 由闰秒推得：ΔT = 32.184 + (TAI-UTC) - DUT1，|DUT1| <= 0.9 秒 */
  | 'leap-second'
  /** Espenak-Meeus 拟合多项式（外推用） */
  | 'espenak-meeus'
  /** 调用方直接指定 */
  | 'fixed';

/**
 * ΔT 口径。
 *
 * 'usno-table' 沿用旧 id，实际含义是「只用实测表」（USNO 1973-02 起 + IERS 补点
 * 1972-01 ~ 1973-01）；超出整表范围即抛错，不外推。改名会破坏既有调用方与导出快照，故保留。
 */
export type DeltaTModel = 'auto' | 'usno-table' | 'espenak-meeus' | 'fixed';

export interface DeltaTOptions {
  /**
   * ΔT 口径。默认 'auto'：
   *   实测表覆盖范围内用实测表；其后到连续 UTC 生效前用闰秒推算；
   *   再往前/往后用 Espenak-Meeus 多项式（并标记为不可靠）。
   */
  readonly model?: DeltaTModel;
  /** model='fixed' 时使用，单位秒 */
  readonly fixedSeconds?: number;
}

export interface DeltaTResult {
  /** ΔT = TT - UT1，单位秒 */
  readonly seconds: number;
  readonly source: DeltaTSource;
  /**
   * 是否为实测值或有严格上界的推算值。
   * false 表示外推（例如未来日期、或 1973 年以前的拟合多项式），
   * 此时节气时刻应视为「不确定」，调用方需要在界面上如实告知。
   */
  readonly reliable: boolean;
  /**
   * 不确定性上界（秒）。
   * 只有在有依据时才给数值：实测表为 0，闰秒推算为 0.9（UTC 定义保证 |DUT1| <= 0.9）。
   * 外推情形无法给出有依据的上界，故为 null —— 宁可不给数字，也不编造。
   */
  readonly uncertaintySeconds: number | null;
}

/** TT - TAI 恒为 32.184 秒（定义值） */
const TT_MINUS_TAI = 32.184;
/** TAI - UTC 自 2017-01-01 起为 37 秒（IERS 公告，至今未变） */
const TAI_MINUS_UTC = 37;
/** |DUT1| = |UT1 - UTC| <= 0.9 秒，这是 UTC 的定义约束 */
const DUT1_BOUND = 0.9;

/**
 * 连续 UTC 生效时刻：2027-05-20。
 *
 * 依据：第 28 届国际计量大会（CGPM，2026 年 10 月）通过决议 5，
 * 规定自 2027-05-20 起 UTC 连续运行、不再插入闰秒，
 * 并把 |UT1 - UTC| 的允许上限提高到 3600 秒。
 *
 * 注意：此日期来自二手报道，本工程未核对决议一手原文。
 * 它的作用仅是划定「闰秒推算区间」的终点；即使该日期有偏差，
 * 影响的也只是未来某一段日期走哪个分支，且两个分支给出的 ΔT 相差不到 7 秒，
 * 远小于本引擎 60 秒的精度目标。
 */
export const CONTINUOUS_UTC_DECIMAL_YEAR = 2027 + 139 / 365;

import {
  DELTA_T_TABLE,
  DELTA_T_TABLE_RANGE,
  DELTA_T_IERS_ROW_COUNT,
} from './deltat-table.ts';

/**
 * IERS 补点与接缝月的 ΔT 不确定性上界（秒）。
 *
 * 这**不是**严格的不确定度：它取「IERS 推得的 ΔT 与 USNO 表在 604 个可比月首点上的
 * 最大差 0.0437 秒」向上取整为 0.05 秒。两者是不同机构发布的序列，交叉核对只能给出量级，
 * 不能替代 IERS 自己的误差估计（本次未取得，故不给更小的数字）。
 */
const IERS_CROSS_CHECK_SECONDS = 0.05;

/**
 * `decimalYearFromJd` 线性近似的最大偏差（年），见该函数注释：约 0.002 年 ≈ 0.7 日。
 *
 * 只用于**实测表下界**：表首行是 1972-01 的月首观测值，而 1972-01-01T00:00Z 经近似后
 * 落在 1971.998，不放宽下界就会让 1972 年最初约 17 小时退回多项式（reliable=false），
 * 与「把 1972 年 ΔT 改为实测」的目的相悖。放宽后这些时刻取表首行值（钳位，不外推）。
 *
 * 实测影响面（2026-12-08）：最早进入实测表的时刻为 1971-12-31T23:31Z，
 * 即比 1972-01-01T00:00Z 早 29 分钟；该窗口内 ΔT 由多项式约 42.2499 变为表首行 42.2295，
 * 差约 0.02 秒，且 reliable 由 false 变为 true。
 *
 * 上界**不**放宽：表尾之后是闰秒推算分支（reliable=true，不确定性 0.9 秒），
 * 若把表尾值钳位外推并标成不确定性 0，等于对没有观测的时刻给出无依据的精度承诺。
 */
const DECIMAL_YEAR_APPROX_ERROR = 0.002;

/**
 * 实测表内按时间分段标注来源与不确定性。
 *
 * 判定依据是**实际用于插值的那两行**属于哪一段，而不是拿十进制年去比区间端点：
 * `decimalYearFromJd` 是线性近似（最大偏差约 0.002 年 ≈ 0.7 日），
 * 用它比端点会让标签在边界上漂移，甚至把跨段插值误标成单一来源。
 */
function tableSegment(y: number): { source: DeltaTSource; uncertaintySeconds: number } {
  const { lo, hi } = bracketRows(y);
  if (hi < DELTA_T_IERS_ROW_COUNT) {
    return { source: 'iers-c04', uncertaintySeconds: IERS_CROSS_CHECK_SECONDS };
  }
  if (lo < DELTA_T_IERS_ROW_COUNT) {
    return { source: 'iers-usno-seam', uncertaintySeconds: IERS_CROSS_CHECK_SECONDS };
  }
  return { source: 'usno-table', uncertaintySeconds: 0 };
}

/**
 * 找到包围该十进制年的两行下标。
 *
 * 越界时两端各自钳到首行 / 末行（lo === hi），与原有插值行为一致：
 * 表外不做外推，只取端点值，且由调用方的范围检查决定是否允许走表。
 */
function bracketRows(decimalYear: number): { lo: number; hi: number } {
  const rows = DELTA_T_TABLE;
  let lo = 0;
  let hi = rows.length - 1;
  if (decimalYear <= rows[0][0] + (rows[0][1] - 1) / 12) return { lo: 0, hi: 0 };
  if (decimalYear >= rows[hi][0] + (rows[hi][1] - 1) / 12) return { lo: hi, hi };
  while (hi - lo > 1) {
    const mid = (lo + hi) >> 1;
    const y = rows[mid][0] + (rows[mid][1] - 1) / 12;
    if (y <= decimalYear) lo = mid; else hi = mid;
  }
  return { lo, hi };
}

function interpolateTable(decimalYear: number): number {
  const rows = DELTA_T_TABLE;
  // 表内每行是 [年, 月, ΔT秒]；换算为十进制年做线性插值
  const { lo, hi } = bracketRows(decimalYear);
  if (lo === hi) return rows[lo][2];
  const y0 = rows[lo][0] + (rows[lo][1] - 1) / 12;
  const y1 = rows[hi][0] + (rows[hi][1] - 1) / 12;
  const f = (decimalYear - y0) / (y1 - y0);
  return rows[lo][2] + (rows[hi][2] - rows[lo][2]) * f;
}

/**
 * Espenak-Meeus ΔT 拟合多项式（秒）。
 *
 * 移植自 astronomy-engine 2.1.19 的 DeltaT_EspenakMeeus（MIT 许可），
 * 原始多项式由 Fred Espenak 公布于 NASA 日食网站：
 *   https://eclipse.gsfc.nasa.gov/SEhelp/deltatpoly2004.html
 *
 * 已知局限：2005-2050 段的多项式是在地球自转长期变慢的假设下拟合的，
 * 实测显示它在本世纪 20 年代已偏高约 6 秒，且斜率偏陡。
 * 因此本引擎默认不把它用于 1973 年以后的日期。
 */
export function deltaTEspenakMeeus(decimalYear: number): number {
  const y = decimalYear;
  let u: number;
  let u2: number;
  let u3: number;
  let u4: number;
  let u5: number;
  let u6: number;
  let u7: number;
  if (y < -500) {
    u = (y - 1820) / 100;
    return -20 + 32 * u * u;
  }
  if (y < 500) {
    u = y / 100;
    u2 = u * u; u3 = u * u2; u4 = u2 * u2; u5 = u2 * u3; u6 = u3 * u3;
    return 10583.6 - 1014.41 * u + 33.78311 * u2 - 5.952053 * u3 - 0.1798452 * u4 + 0.022174192 * u5 + 0.0090316521 * u6;
  }
  if (y < 1600) {
    u = (y - 1000) / 100;
    u2 = u * u; u3 = u * u2; u4 = u2 * u2; u5 = u2 * u3; u6 = u3 * u3;
    return 1574.2 - 556.01 * u + 71.23472 * u2 + 0.319781 * u3 - 0.8503463 * u4 - 0.005050998 * u5 + 0.0083572073 * u6;
  }
  if (y < 1700) {
    u = y - 1600;
    u2 = u * u; u3 = u * u2;
    return 120 - 0.9808 * u - 0.01532 * u2 + u3 / 7129.0;
  }
  if (y < 1800) {
    u = y - 1700;
    u2 = u * u; u3 = u * u2; u4 = u2 * u2;
    return 8.83 + 0.1603 * u - 0.0059285 * u2 + 0.00013336 * u3 - u4 / 1174000;
  }
  if (y < 1860) {
    u = y - 1800;
    u2 = u * u; u3 = u * u2; u4 = u2 * u2; u5 = u2 * u3; u6 = u3 * u3; u7 = u3 * u4;
    return 13.72 - 0.332447 * u + 0.0068612 * u2 + 0.0041116 * u3 - 0.00037436 * u4 + 0.0000121272 * u5 - 0.0000001699 * u6 + 0.000000000875 * u7;
  }
  if (y < 1900) {
    u = y - 1860;
    u2 = u * u; u3 = u * u2; u4 = u2 * u2; u5 = u2 * u3;
    return 7.62 + 0.5737 * u - 0.251754 * u2 + 0.01680668 * u3 - 0.0004473624 * u4 + u5 / 233174;
  }
  if (y < 1920) {
    u = y - 1900;
    u2 = u * u; u3 = u * u2; u4 = u2 * u2;
    return -2.79 + 1.494119 * u - 0.0598939 * u2 + 0.0061966 * u3 - 0.000197 * u4;
  }
  if (y < 1941) {
    u = y - 1920;
    u2 = u * u; u3 = u * u2;
    return 21.20 + 0.84493 * u - 0.076100 * u2 + 0.0020936 * u3;
  }
  if (y < 1961) {
    u = y - 1950;
    u2 = u * u; u3 = u * u2;
    return 29.07 + 0.407 * u - u2 / 233 + u3 / 2547;
  }
  if (y < 1986) {
    u = y - 1975;
    u2 = u * u; u3 = u * u2;
    return 45.45 + 1.067 * u - u2 / 260 - u3 / 718;
  }
  if (y < 2005) {
    u = y - 2000;
    u2 = u * u; u3 = u * u2; u4 = u2 * u2; u5 = u2 * u3;
    return 63.86 + 0.3345 * u - 0.060374 * u2 + 0.0017275 * u3 + 0.000651814 * u4 + 0.00002373599 * u5;
  }
  if (y < 2050) {
    u = y - 2000;
    return 62.92 + 0.32217 * u + 0.005589 * u * u;
  }
  if (y < 2150) {
    u = (y - 1820) / 100;
    return -20 + 32 * u * u - 0.5628 * (2150 - y);
  }
  u = (y - 1820) / 100;
  return -20 + 32 * u * u;
}

/**
 * 求某一时刻（以 UTC 儒略日给出）的 ΔT。
 */
export function deltaT(jdUtc: number, options: DeltaTOptions = {}): DeltaTResult {
  const model = options.model ?? 'auto';
  if (model === 'fixed') {
    if (options.fixedSeconds === undefined || !Number.isFinite(options.fixedSeconds)) {
      throw new TypeError("deltaT: model='fixed' 时必须提供有限的 fixedSeconds");
    }
    return { seconds: options.fixedSeconds, source: 'fixed', reliable: true, uncertaintySeconds: 0 };
  }

  const y = decimalYearFromJd(jdUtc);

  if (model === 'usno-table') {
    if (y < DELTA_T_TABLE_RANGE.start - DECIMAL_YEAR_APPROX_ERROR || y > DELTA_T_TABLE_RANGE.end) {
      throw new RangeError(
        'deltaT: 时刻 ' + y.toFixed(3) + ' 超出实测表范围（USNO + IERS 补点）' +
        (DELTA_T_TABLE_RANGE.start - DECIMAL_YEAR_APPROX_ERROR).toFixed(3) + ' ~ ' +
        DELTA_T_TABLE_RANGE.end.toFixed(3),
      );
    }
    const seg = tableSegment(y);
    return {
      seconds: interpolateTable(y),
      source: seg.source,
      reliable: true,
      uncertaintySeconds: seg.uncertaintySeconds,
    };
  }

  if (model === 'espenak-meeus') {
    return { seconds: deltaTEspenakMeeus(y), source: 'espenak-meeus', reliable: false, uncertaintySeconds: null };
  }

  // auto
  if (y >= DELTA_T_TABLE_RANGE.start - DECIMAL_YEAR_APPROX_ERROR && y <= DELTA_T_TABLE_RANGE.end) {
    const seg = tableSegment(y);
    return {
      seconds: interpolateTable(y),
      source: seg.source,
      reliable: true,
      uncertaintySeconds: seg.uncertaintySeconds,
    };
  }
  if (y > DELTA_T_TABLE_RANGE.end && y < CONTINUOUS_UTC_DECIMAL_YEAR) {
    // 实测表之后、连续 UTC 之前：假定无新闰秒，TAI-UTC 仍为 37 秒
    return {
      seconds: TT_MINUS_TAI + TAI_MINUS_UTC,
      source: 'leap-second',
      reliable: true,
      uncertaintySeconds: DUT1_BOUND,
    };
  }
  return { seconds: deltaTEspenakMeeus(y), source: 'espenak-meeus', reliable: false, uncertaintySeconds: null };
}

/** UTC 儒略日 -> TT 儒略日（儒略历书日 JDE） */
export function jdUtcToJde(jdUtc: number, options: DeltaTOptions = {}): { jde: number; deltaT: DeltaTResult } {
  const dt = deltaT(jdUtc, options);
  return { jde: jdUtc + dt.seconds / SECONDS_PER_DAY, deltaT: dt };
}

/** TT 儒略日 -> UTC 儒略日。ΔT 在结果时刻处取值（ΔT 变化极慢，一次求值足够） */
export function jdeToJdUtc(jde: number, options: DeltaTOptions = {}): { jdUtc: number; deltaT: DeltaTResult } {
  // 先用一次迭代得到 UTC 近似，再在近似时刻取 ΔT
  const first = deltaT(jde, options);
  const jdUtc = jde - first.seconds / SECONDS_PER_DAY;
  const second = deltaT(jdUtc, options);
  return { jdUtc: jde - second.seconds / SECONDS_PER_DAY, deltaT: second };
}

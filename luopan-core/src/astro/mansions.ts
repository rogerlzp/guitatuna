/**
 * 二十八宿：距星定位、宿度与入宿度。
 *
 * 宿度定义（与《仪象考成》体系的通行表述一致）：
 *   某宿的宿度 = 下一宿距星赤经 − 本宿距星赤经（东行，轸宿之后回绕到角宿）。
 *   天体在本宿距星以东、且赤经不超过下一宿距星时，
 *   它与本宿距星的赤经差即「入宿度」。
 *
 * 三个必须显式声明的口径：
 *   1. 历元 —— 宿度随岁差与自行变化，J2000 的宿度只在 J2000 成立。
 *      本模块一律按传入的 jde 重算，不使用数据文件里 J2000 的 modernExtentDeg 做定位。
 *   2. 参考系 —— 'true'（日期真赤道与真春分点）或 'mean'（日期平赤道与平春分点）。
 *      两者赤经可差到约 17 角秒，是系统性偏移而非噪声。
 *   3. 分圆 —— 'modern-360'（今度）或 'ancient-365.25'（古度）。
 *      古度默认由今度换算，**不是**古代原表；真正的古度表需调用方提供。
 *
 * 本模块只做天文计算，不含任何吉凶判断。
 */

import { MANSIONS_DATA, type MansionDatum, type MansionStar } from './data/mansions-28.ts';
import { J2000 } from './time.ts';
import { nutation, meanObliquity, trueObliquity } from './nutation.ts';
import { precessFromJ2000, eclipticToEquatorialDeg, type EquatorialDeg } from './precession.ts';
import { sunApparentEquatorial, sunGeometric } from './sun.ts';
import { moonApparent, moonGeometric } from './moon.ts';

const DEG = Math.PI / 180;
const MAS_TO_DEG = 1 / 3600000;
/** 古度与今度的换算系数：365.25 / 360 */
export const ANCIENT_CIRCLE_RATIO = 365.25 / 360;
/** 距边界多近算「有歧义」，默认 30 角秒 */
export const DEFAULT_AMBIGUITY_ARCSEC = 30;

export const MANSIONS: readonly MansionDatum[] = MANSIONS_DATA;
export const MANSION_NAMES: readonly string[] = MANSIONS_DATA.map((m) => m.name);

export type MansionFrame = 'true' | 'mean';
export type MansionCircle = 'modern-360' | 'ancient-365.25';
export type AncientProvenance = 'modern-rescaling' | 'caller-supplied';

export interface MansionOptions {
  /** 参考系，默认 'true' */
  readonly frame?: MansionFrame;
  /** 分圆，默认 'modern-360' */
  readonly circle?: MansionCircle;
  /**
   * 调用方提供的古度宿度表（28 个值，按角宿起顺序，单位古度）。
   * 提供后，宿度与入宿度的古度值改用该表；引擎同时返回该表与本引擎边界的最大累积偏差，
   * 供调用方判断该表与所用距星是否相容。
   */
  readonly ancientTable?: readonly number[];
  /** 古度表的出处说明（朝代、版本、距星依据），由调用方填写 */
  readonly ancientTableNote?: string;
  /** 歧义阈值（角秒），默认 30 */
  readonly ambiguityArcsec?: number;
}

export interface MansionBoundary {
  readonly index: number;
  readonly name: string;
  readonly pinyin: string;
  readonly star: MansionStar;
  /** 距星在指定历元与参考系下的赤经（度） */
  readonly raDeg: number;
  /** 距星在指定历元与参考系下的赤纬（度） */
  readonly decDeg: number;
  /** 宿度（今度，360 度制） */
  readonly extentDeg: number;
  /** 宿度（古度，365.25 度制） */
  readonly extentDu: number;
}

export interface MansionConventions {
  readonly epochJde: number;
  /** 历元相对 J2000.0 的偏移（儒略年） */
  readonly epochOffsetYears: number;
  /** |偏移| 不超过 1000 儒略年时为 true；更远则线性自行与 IAU 1976 岁差不再可信 */
  readonly epochReliable: boolean;
  readonly frame: MansionFrame;
  readonly circle: MansionCircle;
  readonly properMotionApplied: true;
  readonly nutationAppliedToStars: boolean;
  readonly ancientProvenance: AncientProvenance;
  readonly ancientTableNote: string | null;
  /** 调用方古度表与本引擎边界的最大累积偏差（度）；未提供古度表时为 null */
  readonly ancientBoundaryMismatchDeg: number | null;
  readonly ambiguityArcsec: number;
  readonly notes: readonly string[];
}

export interface MansionExtents {
  readonly boundaries: readonly MansionBoundary[];
  /** 28 宿宿度合计，应为 360 */
  readonly totalDeg: number;
  readonly conventions: MansionConventions;
}

export interface MansionPosition {
  readonly mansion: MansionBoundary;
  /** 入宿度（今度）：天体赤经 − 本宿距星赤经 */
  readonly offsetDeg: number;
  /** 入宿度（古度） */
  readonly offsetDu: number;
  readonly extentDeg: number;
  readonly extentDu: number;
  /** 到最近宿界的角距离（角秒） */
  readonly nearestBoundaryArcsec: number;
  /** 距宿界不足 ambiguityArcsec 时为 true */
  readonly ambiguous: boolean;
  /** 歧义时相邻的另一宿 */
  readonly alternative: { readonly index: number; readonly name: string; readonly pinyin: string } | null;
  readonly conventions: MansionConventions;
}

export interface BodyMansionPosition extends MansionPosition {
  /** 天体在指定参考系下的赤经（度） */
  readonly bodyRaDeg: number;
  /** 天体在指定参考系下的赤纬（度） */
  readonly bodyDecDeg: number;
}

function norm360(d: number): number {
  let v = d % 360;
  if (v < 0) v += 360;
  return v;
}

/** 赤道坐标 -> 黄道坐标（度）。precession.ts 只有正向变换，这里补上逆变换。 */
function equatorialToEclipticDeg(raDeg: number, decDeg: number, epsDeg: number): { lonDeg: number; latDeg: number } {
  const a = raDeg * DEG;
  const d = decDeg * DEG;
  const e = epsDeg * DEG;
  const sinB = Math.sin(d) * Math.cos(e) - Math.cos(d) * Math.sin(e) * Math.sin(a);
  const lon = Math.atan2(Math.sin(a) * Math.cos(e) + Math.tan(d) * Math.sin(e), Math.cos(a));
  return { lonDeg: norm360(lon / DEG), latDeg: Math.asin(sinB) / DEG };
}

/**
 * 距星在指定历元与参考系下的位置。
 *
 * 步骤：J2000 位置 + 自行（线性，忽略视差与透视加速度）→ IAU 1976 岁差到日期平赤道
 *      → 若 frame 为 'true'，再把平黄经加 Δψ、用真交角换回，得到日期真赤道。
 */
function starAtEpoch(star: MansionStar, jde: number, frame: MansionFrame): EquatorialDeg {
  const dtYears = (jde - J2000) / 365.25;
  const cosDec = Math.cos(star.decJ2000Deg * DEG);
  const raPm = star.raJ2000Deg + (star.pmRaMasPerYear / cosDec) * dtYears * MAS_TO_DEG;
  const decPm = star.decJ2000Deg + star.pmDecMasPerYear * dtYears * MAS_TO_DEG;
  const mean = precessFromJ2000(raPm, decPm, jde);
  if (frame === 'mean') return mean;
  const ecl = equatorialToEclipticDeg(mean.raDeg, mean.decDeg, meanObliquity(jde) / DEG);
  return eclipticToEquatorialDeg(
    ecl.lonDeg + nutation(jde).dpsi / DEG,
    ecl.latDeg,
    trueObliquity(jde) / DEG,
  );
}

/** 硬护栏：超出 J2000 前后 10000 儒略年一律抛错，用来拦单位用错（如把毫秒当儒略日）。 */
const MAX_EPOCH_OFFSET_YEARS = 10000;
/** 可靠性阈值：超过此偏移，线性自行与 IAU 1976 岁差的结果不可信，只作标记不抛错。 */
const RELIABLE_EPOCH_OFFSET_YEARS = 1000;

function assertSaneEpoch(jde: number): number {
  if (!Number.isFinite(jde)) throw new Error('历元 jde 必须为有限数值，实际 ' + jde);
  const offsetYears = (jde - J2000) / 365.25;
  if (Math.abs(offsetYears) > MAX_EPOCH_OFFSET_YEARS) {
    throw new Error(
      '历元 jde=' + jde + ' 距 J2000 达 ' + offsetYears.toFixed(1) + ' 儒略年，超出上限 ' +
        MAX_EPOCH_OFFSET_YEARS + ' 年；请确认传入的是儒略历书日而不是毫秒或儒略世纪数。',
    );
  }
  return offsetYears;
}

function buildConventions(jde: number, options: MansionOptions, offsetYears: number): MansionConventions {
  const frame = options.frame ?? 'true';
  const circle = options.circle ?? 'modern-360';
  const hasTable = options.ancientTable !== undefined;
  const notes: string[] = [];
  notes.push('宿度 = 下一宿距星赤经 − 本宿距星赤经，东行，轸宿后回绕到角宿。');
  notes.push('入宿度 = 天体赤经 − 本宿距星赤经；依《仪象考成》体系通行表述，赤经不超过下一宿距星赤经时归本宿。');
  notes.push(
    '赤经恰落在宿界上时，归属哪一侧取决于浮点舍入，两种结果都在模型误差内；' +
      '调用方应依赖 ambiguous 标记与 nearestBoundaryArcsec，不应依赖归属侧。',
  );
  notes.push('距星位置已加自行（线性）与 IAU 1976 岁差；自行未含视差与透视加速度，适用历元约 J2000 前后数百年。');
  notes.push(
    frame === 'true'
      ? "参考系为日期真赤道与真春分点：距星与天体都做了平黄经 +Δψ、真交角换算。"
      : '参考系为日期平赤道与平春分点：不含章动，与 true 口径的赤经可差到约 17 角秒。',
  );
  if (!hasTable) {
    notes.push('古度由今度 × 365.25/360 换算得到，是现代换算，不是汉《太初历》或《仪象考成》的原始宿度表。');
  } else {
    notes.push('古度取自调用方提供的宿度表；该表的历元与距星依据由调用方负责，引擎只报告它与本引擎边界的累积偏差。');
  }
  if (Math.abs(offsetYears) > RELIABLE_EPOCH_OFFSET_YEARS) {
    notes.push(
      '历元距 J2000 达 ' + offsetYears.toFixed(1) + ' 儒略年：线性自行与 IAU 1976 岁差在此已不可信，' +
        '本结果仅供粗略参考（epochReliable=false）。',
    );
  }
  return {
    epochJde: jde,
    epochOffsetYears: offsetYears,
    epochReliable: Math.abs(offsetYears) <= RELIABLE_EPOCH_OFFSET_YEARS,
    frame,
    circle,
    properMotionApplied: true,
    nutationAppliedToStars: frame === 'true',
    ancientProvenance: hasTable ? 'caller-supplied' : 'modern-rescaling',
    ancientTableNote: options.ancientTableNote ?? null,
    ancientBoundaryMismatchDeg: null,
    ambiguityArcsec: options.ambiguityArcsec ?? DEFAULT_AMBIGUITY_ARCSEC,
    notes,
  };
}

/**
 * 指定历元与参考系下的 28 宿边界与宿度。
 */
export function mansionExtentsAt(jde: number, options: MansionOptions = {}): MansionExtents {
  const offsetYears = assertSaneEpoch(jde);
  const frame = options.frame ?? 'true';
  const positions = MANSIONS_DATA.map((d) => ({ d, pos: starAtEpoch(d.star, jde, frame) }));

  const extentsDeg: number[] = [];
  for (let i = 0; i < 28; i++) {
    const a = positions[i].pos.raDeg;
    const b = positions[(i + 1) % 28].pos.raDeg;
    let ext = (b - a) % 360;
    if (ext < 0) ext += 360;
    if (!(ext > 0)) throw new Error('第 ' + (i + 1) + ' 宿宿度非正：' + ext);
    extentsDeg.push(ext);
  }
  const totalDeg = extentsDeg.reduce((x, y) => x + y, 0);

  const table = options.ancientTable;
  let extentsDu: number[];
  let mismatch: number | null = null;
  if (table !== undefined) {
    if (table.length !== 28) throw new Error('古度表须为 28 个值，实际 ' + table.length);
    extentsDu = table.map((v) => {
      if (typeof v !== 'number' || !(v > 0)) throw new Error('古度表含非正或非数值项：' + v);
      return v;
    });
    // 累积边界比较：把古度表按 365.25/360 折回今度，与本引擎边界逐宿比累积量
    let cumTable = 0;
    let cumOurs = 0;
    mismatch = 0;
    for (let i = 0; i < 28; i++) {
      cumTable += extentsDu[i] / ANCIENT_CIRCLE_RATIO;
      cumOurs += extentsDeg[i];
      mismatch = Math.max(mismatch, Math.abs(cumTable - cumOurs));
    }
  } else {
    extentsDu = extentsDeg.map((v) => v * ANCIENT_CIRCLE_RATIO);
  }

  const boundaries: MansionBoundary[] = positions.map((p, i) => ({
    index: p.d.index,
    name: p.d.name,
    pinyin: p.d.pinyin,
    star: p.d.star,
    raDeg: p.pos.raDeg,
    decDeg: p.pos.decDeg,
    extentDeg: extentsDeg[i],
    extentDu: extentsDu[i],
  }));

  const conventions = buildConventions(jde, options, offsetYears);
  return {
    boundaries,
    totalDeg,
    conventions: mismatch === null ? conventions : { ...conventions, ancientBoundaryMismatchDeg: mismatch },
  };
}

/**
 * 给定赤经（度，须已处于 options.frame 指定的参考系），返回所在宿与入宿度。
 */
export function mansionOfRa(raDeg: number, jde: number, options: MansionOptions = {}): MansionPosition {
  const { boundaries, conventions } = mansionExtentsAt(jde, options);
  const target = norm360(raDeg);

  // 依定义：赤经不超过下一宿距星赤经时仍归本宿，所以用 <= 选西侧那一宿。
  let best = -1;
  for (let i = 0; i < 28; i++) {
    if (boundaries[i].raDeg <= target && (best < 0 || boundaries[i].raDeg > boundaries[best].raDeg)) best = i;
  }
  if (best < 0) {
    // target 小于全部距星赤经：落在回绕的那一宿（距星赤经最大的那宿）
    for (let i = 0; i < 28; i++) {
      if (best < 0 || boundaries[i].raDeg > boundaries[best].raDeg) best = i;
    }
  }

  const mansion = boundaries[best];
  let offsetDeg = norm360(target - mansion.raDeg);
  // 浮点边界：赤经恰等于下一宿距星赤经时 offset 会等于 extent，属定义内，允许但夹紧。
  if (offsetDeg > mansion.extentDeg) offsetDeg = mansion.extentDeg;

  const offsetDu =
    conventions.ancientProvenance === 'caller-supplied'
      ? (offsetDeg / mansion.extentDeg) * mansion.extentDu
      : offsetDeg * ANCIENT_CIRCLE_RATIO;

  const toStart = offsetDeg;
  const toEnd = mansion.extentDeg - offsetDeg;
  const nearestBoundaryArcsec = Math.min(toStart, toEnd) * 3600;
  const ambiguous = nearestBoundaryArcsec < conventions.ambiguityArcsec;

  let alternative: MansionPosition['alternative'] = null;
  if (ambiguous) {
    const other = toStart <= toEnd ? boundaries[(best + 27) % 28] : boundaries[(best + 1) % 28];
    alternative = { index: other.index, name: other.name, pinyin: other.pinyin };
  }

  return {
    mansion,
    offsetDeg,
    offsetDu,
    extentDeg: mansion.extentDeg,
    extentDu: mansion.extentDu,
    nearestBoundaryArcsec,
    ambiguous,
    alternative,
    conventions,
  };
}

/**
 * 太阳所在宿。
 *
 * frame='true' 用 sunApparentEquatorial（日期真赤道，含章动与光行差）；
 * frame='mean' 用几何黄经黄纬配平交角（日期平赤道，不含章动与光行差）。
 */
export function sunMansion(jde: number, options: MansionOptions = {}): BodyMansionPosition {
  const frame = options.frame ?? 'true';
  let eq: EquatorialDeg;
  if (frame === 'true') {
    const p = sunApparentEquatorial(jde);
    eq = { raDeg: norm360(p.ra / DEG), decDeg: p.dec / DEG };
  } else {
    const g = sunGeometric(jde);
    eq = eclipticToEquatorialDeg(g.lon / DEG, g.lat / DEG, meanObliquity(jde) / DEG);
  }
  const pos = mansionOfRa(eq.raDeg, jde, options);
  return { ...pos, bodyRaDeg: eq.raDeg, bodyDecDeg: eq.decDeg };
}

/**
 * 月球所在宿。
 *
 * 月球黄纬（最大约 ±5.1 度）**不忽略**：宿度按赤经定义，黄纬会改变赤经。
 * 月球位置未含光行差与光行时（合计约 1.4 角秒），远小于宿度量级。
 */
export function moonMansion(jde: number, options: MansionOptions = {}): BodyMansionPosition {
  const frame = options.frame ?? 'true';
  const src = frame === 'true' ? moonApparent(jde) : moonGeometric(jde);
  const eps = frame === 'true' ? trueObliquity(jde) : meanObliquity(jde);
  const eq = eclipticToEquatorialDeg(src.lon / DEG, src.lat / DEG, eps / DEG);
  const pos = mansionOfRa(eq.raDeg, jde, options);
  return { ...pos, bodyRaDeg: eq.raDeg, bodyDecDeg: eq.decDeg };
}
/**
 * 六爻 / 梅花易数：起卦与装卦。
 *
 * 本模块只做两件事：
 *   起卦  时间起卦（梅花）、数字起卦（梅花）、摇卦（六爻）
 *   装卦  纳甲、六亲、世应、六神、伏神（六爻）；体用、互卦、变卦（梅花）
 *
 * **绝不做吉凶断言**：不出「此卦主吉凶」、不做卦辞爻辞解读、不做应期推断、不给建议。
 * 所有输出都是「给定输入即可复核的卦体事实」（见 docs/luopan/20261208-01 第 6 节红线）。
 *
 * 口径与出处（公开通行准则，均为公有领域古籍口诀）：
 *   先天八卦数      乾1 兑2 离3 震4 巽5 坎6 艮7 坤8
 *   摇钱法          三枚铜钱，背为阳面：0 背老阴（动）、1 背少阳、2 背少阴、3 背老阳（动）
 *   梅花时间起卦    上卦 =（年支数 + 月 + 日）mod 8；下卦 =（年支数 + 月 + 日 + 时支数）mod 8；
 *                   动爻 =（年支数 + 月 + 日 + 时支数）mod 6；余 0 取 8（卦）/ 6（爻）
 *   梅花数字起卦    上卦 = 数一 mod 8；下卦 = 数二 mod 8；动爻 =（数一 + 数二）mod 6
 *   京房纳甲        乾金甲子外壬午、坎水戊寅外戊申、艮土丙辰外丙戌、震木庚子外庚午、
 *                   巽木辛丑外辛未、离火己卯外己酉、坤土乙未外癸丑、兑金丁巳外丁亥
 *   六亲            以卦宫五行为「我」：生我者父母、我生者子孙、克我者官鬼、我克者妻财、同我者兄弟
 *   世应            京房八宫卦序定世爻，应爻与世爻隔三位（初↔四、二↔五、三↔六）
 *   六神            依日干起：甲乙青龙、丙丁朱雀、戊勾陈、己螣蛇、庚辛白虎、壬癸玄武，自初爻上排
 *   伏神            本卦六亲不全时，取本宫首卦（八纯卦）中所缺六亲所在之爻，伏于本卦同爻位之下
 *   梅花体用        动爻所在之卦为「用」，另一卦为「体」
 *
 * 运行时零依赖：仅用本引擎的干支与历法模块。
 */

import { STEMS, BRANCHES, civilDayNumber, ganzhiIndex60OfDayNumber } from '../cal/ganzhi.ts';
import {
  dayNumberOfJdUtc,
  lunarDateFromUtc,
  type LunarOptions,
} from '../cal/lunar.ts';
import { utcMsToJd, type DeltaTOptions, type DeltaTResult } from '../astro/time.ts';

// --------------------------------------------------------------------------
// 八卦
// --------------------------------------------------------------------------

/** 先天八卦序名，下标 = 先天数 − 1（乾 1 … 坤 8） */
export const TRIGRAM_NAMES = ['乾', '兑', '离', '震', '巽', '坎', '艮', '坤'] as const;
/** 卦符 */
export const TRIGRAM_SYMBOLS = ['☰', '☱', '☲', '☳', '☴', '☵', '☶', '☷'] as const;
/** 卦象（天泽火雷风水山地），用于重卦卦名 */
export const TRIGRAM_IMAGES = ['天', '泽', '火', '雷', '风', '水', '山', '地'] as const;
/** 八卦五行，下标 = 先天数 − 1 */
export const TRIGRAM_ELEMENTS = ['金', '金', '火', '木', '木', '水', '土', '土'] as const;
/** 卦画，初 → 上，0 阴 1 阳 */
export const TRIGRAM_LINES: readonly (readonly number[])[] = [
  [1, 1, 1], // 乾
  [1, 1, 0], // 兑
  [1, 0, 1], // 离
  [1, 0, 0], // 震
  [0, 1, 1], // 巽
  [0, 1, 0], // 坎
  [0, 0, 1], // 艮
  [0, 0, 0], // 坤
];

/** 纳甲：下标 = 先天数 − 1；inner 用于作下卦（初→三爻），outer 用于作上卦（四→上爻） */
export const TRIGRAM_NAJIA: readonly {
  readonly inner: readonly (readonly [string, string])[];
  readonly outer: readonly (readonly [string, string])[];
}[] = [
  { inner: [['甲', '子'], ['甲', '寅'], ['甲', '辰']], outer: [['壬', '午'], ['壬', '申'], ['壬', '戌']] }, // 乾
  { inner: [['丁', '巳'], ['丁', '卯'], ['丁', '丑']], outer: [['丁', '亥'], ['丁', '酉'], ['丁', '未']] }, // 兑
  { inner: [['己', '卯'], ['己', '丑'], ['己', '亥']], outer: [['己', '酉'], ['己', '未'], ['己', '巳']] }, // 离
  { inner: [['庚', '子'], ['庚', '寅'], ['庚', '辰']], outer: [['庚', '午'], ['庚', '申'], ['庚', '戌']] }, // 震
  { inner: [['辛', '丑'], ['辛', '亥'], ['辛', '酉']], outer: [['辛', '未'], ['辛', '巳'], ['辛', '卯']] }, // 巽
  { inner: [['戊', '寅'], ['戊', '辰'], ['戊', '午']], outer: [['戊', '申'], ['戊', '戌'], ['戊', '子']] }, // 坎
  { inner: [['丙', '辰'], ['丙', '午'], ['丙', '申']], outer: [['丙', '戌'], ['丙', '子'], ['丙', '寅']] }, // 艮
  { inner: [['乙', '未'], ['乙', '巳'], ['乙', '卯']], outer: [['癸', '丑'], ['癸', '亥'], ['癸', '酉']] }, // 坤
];

/** 地支五行，下标 0 = 子 */
export const BRANCH_ELEMENTS = ['水', '土', '木', '木', '土', '火', '火', '土', '金', '金', '土', '水'] as const;

/** 六亲名 */
export const SIX_RELATIVES = ['父母', '兄弟', '子孙', '妻财', '官鬼'] as const;

/** 六神名（自初爻向上循环） */
export const SIX_SPIRITS = ['青龙', '朱雀', '勾陈', '螣蛇', '白虎', '玄武'] as const;

/** 摇卦爻名，按背数 0-3 索引 */
export const COIN_YAO_NAMES = ['老阴', '少阳', '少阴', '老阳'] as const;
/** 摇卦爻符（交/单/拆/重），按背数 0-3 索引 */
export const COIN_YAO_SYMBOLS = ['交', '单', '拆', '重'] as const;

/** 六十四卦名，[上卦][下卦]，下标 = 先天数 − 1 */
export const HEXAGRAM_NAMES: readonly (readonly string[])[] = [
  ['乾为天', '天泽履', '天火同人', '天雷无妄', '天风姤', '天水讼', '天山遁', '天地否'],
  ['泽天夬', '兑为泽', '泽火革', '泽雷随', '泽风大过', '泽水困', '泽山咸', '泽地萃'],
  ['火天大有', '火泽睽', '离为火', '火雷噬嗑', '火风鼎', '火水未济', '火山旅', '火地晋'],
  ['雷天大壮', '雷泽归妹', '雷火丰', '震为雷', '雷风恒', '雷水解', '雷山小过', '雷地豫'],
  ['风天小畜', '风泽中孚', '风火家人', '风雷益', '巽为风', '风水涣', '风山渐', '风地观'],
  ['水天需', '水泽节', '水火既济', '水雷屯', '水风井', '坎为水', '水山蹇', '水地比'],
  ['山天大畜', '山泽损', '山火贲', '山雷颐', '山风蛊', '山水蒙', '艮为山', '山地剥'],
  ['地天泰', '地泽临', '地火明夷', '地雷复', '地风升', '地水师', '地山谦', '坤为地'],
];

// --------------------------------------------------------------------------
// 京房八宫
// --------------------------------------------------------------------------

/** 八宫卦序：每一宫由本宫卦（八纯卦）逐爻变出，flips 为相对本宫卦翻转的爻位（0 = 初爻） */
const PALACE_SEQUENCE_FLIPS: readonly (readonly number[])[] = [
  [], // 本宫卦
  [0], // 一世
  [0, 1], // 二世
  [0, 1, 2], // 三世
  [0, 1, 2, 3], // 四世
  [0, 1, 2, 3, 4], // 五世
  [0, 1, 2, 4], // 游魂
  [4], // 归魂
];
const PALACE_SEQUENCE_NAMES = ['本宫卦', '一世', '二世', '三世', '四世', '五世', '游魂', '归魂'] as const;
/** 各卦序的世爻位置（1 = 初爻 … 6 = 上爻） */
const PALACE_SEQUENCE_WORLD = [6, 1, 2, 3, 4, 5, 4, 3] as const;

export interface PalaceInfo {
  /** 卦宫名，如「乾宫」 */
  readonly palaceName: string;
  /** 卦宫先天数 − 1 */
  readonly palaceIndex: number;
  /** 在本宫中的卦序 0-7 */
  readonly sequence: number;
  /** 卦序名（本宫卦 / 一世 … 归魂） */
  readonly sequenceName: string;
  /** 世爻位置 1-6 */
  readonly worldLine: number;
  /** 应爻位置 1-6 */
  readonly respondLine: number;
}

/** 由卦画（初→上）查京房八宫归属；非本表内的组合不会出现（64 卦全覆盖） */
const PALACE_MAP = new Map<string, PalaceInfo>();
for (let p = 0; p < 8; p++) {
  const pure = [...TRIGRAM_LINES[p], ...TRIGRAM_LINES[p]];
  PALACE_SEQUENCE_FLIPS.forEach((flips, seq) => {
    const lines = pure.map((v, i) => (flips.includes(i) ? 1 - v : v));
    const worldLine = PALACE_SEQUENCE_WORLD[seq];
    PALACE_MAP.set(lines.join(''), {
      palaceName: TRIGRAM_NAMES[p] + '宫',
      palaceIndex: p,
      sequence: seq,
      sequenceName: PALACE_SEQUENCE_NAMES[seq],
      worldLine,
      respondLine: ((worldLine - 1 + 3) % 6) + 1,
    });
  });
}

// --------------------------------------------------------------------------
// 五行生克与六亲
// --------------------------------------------------------------------------

const SHENG: Readonly<Record<string, string>> = { 金: '水', 水: '木', 木: '火', 火: '土', 土: '金' };
const KE: Readonly<Record<string, string>> = { 金: '木', 木: '土', 土: '水', 水: '火', 火: '金' };

/**
 * 六亲：以「我」（卦宫五行）与「他」（爻的地支五行）的生克关系定名。
 * 生我者父母、我生者子孙、克我者官鬼、我克者妻财、同我者兄弟。
 */
export function sixRelative(palaceElement: string, lineElement: string): string {
  if (lineElement === palaceElement) return '兄弟';
  if (SHENG[lineElement] === palaceElement) return '父母';
  if (SHENG[palaceElement] === lineElement) return '子孙';
  if (KE[lineElement] === palaceElement) return '官鬼';
  return '妻财';
}

/** 由日干索引（0 = 甲）取初爻所起六神在 SIX_SPIRITS 中的下标 */
export function spiritStartIndex(dayStemIndex: number): number {
  const s = ((dayStemIndex % 10) + 10) % 10;
  if (s === 0 || s === 1) return 0; // 甲乙 青龙
  if (s === 2 || s === 3) return 1; // 丙丁 朱雀
  if (s === 4) return 2; // 戊 勾陈
  if (s === 5) return 3; // 己 螣蛇
  if (s === 6 || s === 7) return 4; // 庚辛 白虎
  return 5; // 壬癸 玄武
}

// --------------------------------------------------------------------------
// 基础工具
// --------------------------------------------------------------------------

/** 把 sum 折成 [1, m]：余 0 取 m */
function wrap(sum: number, m: number): number {
  return (((sum - 1) % m) + m) % m + 1;
}

/** 重卦：上卦 / 下卦（先天数 1-8）→ 六爻卦画（初→上，0 阴 1 阳） */
function linesOf(upperNum: number, lowerNum: number): number[] {
  return [...TRIGRAM_LINES[lowerNum - 1], ...TRIGRAM_LINES[upperNum - 1]];
}

export interface TrigramInfo {
  readonly name: string;
  readonly symbol: string;
  readonly image: string;
  /** 先天数 1-8 */
  readonly number: number;
  readonly element: string;
  /** 卦画，初 → 上 */
  readonly lines: readonly number[];
}

export interface HexagramInfo {
  readonly name: string;
  /** 卦画，初 → 上，0 阴 1 阳 */
  readonly lines: readonly number[];
  readonly lower: TrigramInfo;
  readonly upper: TrigramInfo;
}

function trigramInfo(index: number): TrigramInfo {
  return {
    name: TRIGRAM_NAMES[index],
    symbol: TRIGRAM_SYMBOLS[index],
    image: TRIGRAM_IMAGES[index],
    number: index + 1,
    element: TRIGRAM_ELEMENTS[index],
    lines: TRIGRAM_LINES[index],
  };
}

function hexagramInfo(lines: readonly number[]): HexagramInfo {
  const lower = lines.slice(0, 3);
  const upper = lines.slice(3, 6);
  const lowerIndex = TRIGRAM_LINES.findIndex((t) => t.join('') === lower.join(''));
  const upperIndex = TRIGRAM_LINES.findIndex((t) => t.join('') === upper.join(''));
  return {
    name: HEXAGRAM_NAMES[upperIndex][lowerIndex],
    lines: [...lines],
    lower: trigramInfo(lowerIndex),
    upper: trigramInfo(upperIndex),
  };
}

// --------------------------------------------------------------------------
// 起卦
// --------------------------------------------------------------------------

export type CastMethod = 'time' | 'number' | 'coin';

export interface CastLine {
  /** 爻位 1-6（1 = 初爻） */
  readonly position: number;
  readonly yinYang: '阴' | '阳';
  readonly moving: boolean;
  /** 摇卦的爻名（老阴/少阳/少阴/老阳）；时间与数字起卦为 null */
  readonly coinName: string | null;
}

export interface CastResult {
  readonly method: CastMethod;
  /** 本卦卦画（初→上） */
  readonly lines: readonly number[];
  /** 动爻位置（1-6），升序；时间/数字起卦恒为一项 */
  readonly movingLines: readonly number[];
  readonly original: HexagramInfo;
  /** 变卦（动爻阴阳互易）卦画 */
  readonly changedLines: readonly number[];
  readonly changed: HexagramInfo;
  readonly linesDetail: readonly CastLine[];
  /** 起卦输入回显 */
  readonly inputs: Readonly<Record<string, number | string>>;
  readonly conventions: Readonly<Record<string, unknown>>;
  readonly notes: readonly string[];
}

const TIME_CONVENTIONS = {
  system: '梅花易数·时间起卦',
  upperRule: '上卦 =（年支数 + 月 + 日）mod 8，余 0 取 8',
  lowerRule: '下卦 =（年支数 + 月 + 日 + 时支数）mod 8，余 0 取 8',
  movingRule: '动爻 =（年支数 + 月 + 日 + 时支数）mod 6，余 0 取 6',
  branchNumbering: '地支序数：子 1 … 亥 12',
  leapMonthRule: '闰月按本月月号计入，不另加数',
} as const;

const NUMBER_CONVENTIONS = {
  system: '梅花易数·数字起卦',
  upperRule: '上卦 = 数一 mod 8，余 0 取 8',
  lowerRule: '下卦 = 数二 mod 8，余 0 取 8',
  movingRule: '动爻 =（数一 + 数二）mod 6，余 0 取 6',
} as const;

const COIN_CONVENTIONS = {
  system: '六爻·摇钱起卦',
  coinRule: '三枚铜钱，有字为阴、无字（背）为阳；自初爻摇至上爻，共六次',
  mapping: '背数 0 老阴（动）／1 少阳／2 少阴／3 老阳（动）',
} as const;

function buildCast(
  method: CastMethod,
  lines: readonly number[],
  movingLines: readonly number[],
  coinNames: readonly (string | null)[],
  inputs: Readonly<Record<string, number | string>>,
  conventions: Readonly<Record<string, unknown>>,
  notes: readonly string[],
): CastResult {
  const movingSet = new Set(movingLines);
  const changedLines = lines.map((v, i) => (movingSet.has(i + 1) ? 1 - v : v));
  const linesDetail: CastLine[] = lines.map((v, i) => ({
    position: i + 1,
    yinYang: v === 1 ? '阳' : '阴',
    moving: movingSet.has(i + 1),
    coinName: coinNames[i],
  }));
  return {
    method,
    lines: [...lines],
    movingLines: [...movingLines].sort((a, b) => a - b),
    original: hexagramInfo(lines),
    changedLines,
    changed: hexagramInfo(changedLines),
    linesDetail,
    inputs,
    conventions,
    notes,
  };
}

/**
 * 时间起卦（梅花易数）。
 *
 * 输入为农历年支索引（0 = 子）、农历月号（1-12）、农历日（1-30）、时支索引（0 = 子）。
 * 闰月按本月月号计入。
 */
export function castByTime(input: {
  readonly yearBranchIndex: number;
  readonly lunarMonth: number;
  readonly lunarDay: number;
  readonly hourBranchIndex: number;
}): CastResult {
  if (input.lunarMonth < 1 || input.lunarMonth > 12) throw new Error('农历月号须在 1-12：' + input.lunarMonth);
  if (input.lunarDay < 1 || input.lunarDay > 30) throw new Error('农历日须在 1-30：' + input.lunarDay);
  const yearBranchNum = ((input.yearBranchIndex % 12) + 12) % 12 + 1;
  const hourBranchNum = ((input.hourBranchIndex % 12) + 12) % 12 + 1;
  const base = yearBranchNum + input.lunarMonth + input.lunarDay;
  const withHour = base + hourBranchNum;
  const upperNum = wrap(base, 8);
  const lowerNum = wrap(withHour, 8);
  const moving = wrap(withHour, 6);
  const lines = linesOf(upperNum, lowerNum);
  return buildCast(
    'time',
    lines,
    [moving],
    [null, null, null, null, null, null],
    {
      yearBranchNumber: yearBranchNum,
      lunarMonth: input.lunarMonth,
      lunarDay: input.lunarDay,
      hourBranchNumber: hourBranchNum,
      upperNumber: upperNum,
      lowerNumber: lowerNum,
      movingLine: moving,
    },
    { ...TIME_CONVENTIONS, upperTrigram: TRIGRAM_NAMES[upperNum - 1], lowerTrigram: TRIGRAM_NAMES[lowerNum - 1] },
    [],
  );
}

/**
 * 数字起卦（梅花易数）。
 *
 * 两个整数分别定上卦与下卦，二数之和定动爻。可为任意整数（含负数）。
 */
export function castByNumbers(numberA: number, numberB: number): CastResult {
  if (!Number.isInteger(numberA) || !Number.isInteger(numberB)) {
    throw new Error('数字起卦的两个数必须是整数');
  }
  const upperNum = wrap(numberA, 8);
  const lowerNum = wrap(numberB, 8);
  const moving = wrap(numberA + numberB, 6);
  const lines = linesOf(upperNum, lowerNum);
  return buildCast(
    'number',
    lines,
    [moving],
    [null, null, null, null, null, null],
    { numberA, numberB, upperNumber: upperNum, lowerNumber: lowerNum, movingLine: moving },
    { ...NUMBER_CONVENTIONS, upperTrigram: TRIGRAM_NAMES[upperNum - 1], lowerTrigram: TRIGRAM_NAMES[lowerNum - 1] },
    [],
  );
}

/**
 * 摇卦（六爻）。
 *
 * throws 为六次摇钱结果，自初爻至上爻；每次为「背」的枚数 0-3。
 * 背为阳面：0 背老阴（动）、1 背少阳、2 背少阴、3 背老阳（动）。
 */
export function castByCoins(throws: readonly number[]): CastResult {
  if (throws.length !== 6) throw new Error('摇卦需 6 次结果，自初爻至上爻；实际 ' + throws.length + ' 次');
  const lines: number[] = [];
  const moving: number[] = [];
  const coinNames: string[] = [];
  throws.forEach((backs, i) => {
    if (!Number.isInteger(backs) || backs < 0 || backs > 3) {
      throw new Error('第 ' + (i + 1) + ' 次摇钱背数须为 0-3 的整数：' + backs);
    }
    // 背数 → 爻：0 老阴(阴动)、1 少阳(阳静)、2 少阴(阴静)、3 老阳(阳动)
    const yinYang = backs === 1 || backs === 3 ? 1 : 0;
    lines.push(yinYang);
    coinNames.push(COIN_YAO_NAMES[backs]);
    if (backs === 0 || backs === 3) moving.push(i + 1);
  });
  return buildCast(
    'coin',
    lines,
    moving,
    coinNames,
    { throws: throws.join('') },
    COIN_CONVENTIONS,
    moving.length === 0 ? ['六爻皆静：无动爻，故无变卦（变卦与伏神同本卦）。'] : [],
  );
}

// --------------------------------------------------------------------------
// 装卦（六爻纳甲）
// --------------------------------------------------------------------------

export interface InstalledHidden {
  readonly gan: string;
  readonly zhi: string;
  readonly element: string;
  readonly relative: string;
}

export interface InstalledLine {
  /** 爻位 1-6（1 = 初爻） */
  readonly position: number;
  readonly yinYang: '阴' | '阳';
  readonly moving: boolean;
  /** 纳甲天干 */
  readonly gan: string;
  /** 纳甲地支 */
  readonly zhi: string;
  /** 地支五行 */
  readonly element: string;
  /** 六亲 */
  readonly relative: string;
  /** 六神；未提供日干时为 null */
  readonly spirit: string | null;
  readonly isWorld: boolean;
  readonly isRespond: boolean;
  /** 伏神；本圆六亲不缺时为 null */
  readonly hidden: InstalledHidden | null;
}

export interface LiuyaoInstallation {
  readonly hexagramName: string;
  readonly palaceName: string;
  readonly palaceElement: string;
  readonly sequenceName: string;
  readonly worldLine: number;
  readonly respondLine: number;
  readonly lines: readonly InstalledLine[];
  readonly conventions: Readonly<Record<string, unknown>>;
  readonly notes: readonly string[];
}

/** 某卦六爻的纳甲干支（初→上） */
function najiaOf(lines: readonly number[]): { gan: string; zhi: string }[] {
  const lowerIndex = TRIGRAM_LINES.findIndex((t) => t.join('') === lines.slice(0, 3).join(''));
  const upperIndex = TRIGRAM_LINES.findIndex((t) => t.join('') === lines.slice(3, 6).join(''));
  const out: { gan: string; zhi: string }[] = [];
  for (const [gan, zhi] of TRIGRAM_NAJIA[lowerIndex].inner) out.push({ gan, zhi });
  for (const [gan, zhi] of TRIGRAM_NAJIA[upperIndex].outer) out.push({ gan, zhi });
  return out;
}

/**
 * 装卦：给一个六爻卦体，装纳甲、六亲、世应、六神（需日干）与伏神。
 *
 * 传入 dayStemIndex（0 = 甲）时排六神；未提供时六神为 null。
 * 本函数不做任何吉凶判断。
 */
export function installLiuyao(
  lines: readonly number[],
  options: { readonly dayStemIndex?: number } = {},
): LiuyaoInstallation {
  if (lines.length !== 6) throw new Error('装卦需 6 爻');
  const palace = PALACE_MAP.get(lines.join(''));
  if (palace === undefined) throw new Error('未登记的六爻卦体：' + lines.join(''));

  const palaceElement = TRIGRAM_ELEMENTS[palace.palaceIndex];
  const najia = najiaOf(lines);
  const spirits = options.dayStemIndex === undefined
    ? null
    : SIX_SPIRITS.map((_, i) => SIX_SPIRITS[(spiritStartIndex(options.dayStemIndex as number) + i) % 6]);

  // 本卦已有的六亲集合
  const relatives = lines.map((_, i) => {
    const zhiIndex = BRANCHES.indexOf(najia[i].zhi as (typeof BRANCHES)[number]);
    return sixRelative(palaceElement, BRANCH_ELEMENTS[zhiIndex]);
  });
  const present = new Set(relatives);

  // 伏神：本宫首卦（八纯卦）中，所缺六亲所在之爻伏于本卦同爻位之下
  const pureLines = [...TRIGRAM_LINES[palace.palaceIndex], ...TRIGRAM_LINES[palace.palaceIndex]];
  const pureNajia = najiaOf(pureLines);
  const hiddenByPosition = new Map<number, InstalledHidden>();
  for (const r of SIX_RELATIVES) {
    if (present.has(r)) continue;
    for (let i = 0; i < 6; i++) {
      const zhiIndex = BRANCHES.indexOf(pureNajia[i].zhi as (typeof BRANCHES)[number]);
      if (sixRelative(palaceElement, BRANCH_ELEMENTS[zhiIndex]) === r) {
        hiddenByPosition.set(i + 1, {
          gan: pureNajia[i].gan,
          zhi: pureNajia[i].zhi,
          element: BRANCH_ELEMENTS[zhiIndex],
          relative: r,
        });
        break;
      }
    }
  }

  const worked: InstalledLine[] = lines.map((v, i) => {
    const zhiIndex = BRANCHES.indexOf(najia[i].zhi as (typeof BRANCHES)[number]);
    return {
      position: i + 1,
      yinYang: v === 1 ? '阳' : '阴',
      moving: false,
      gan: najia[i].gan,
      zhi: najia[i].zhi,
      element: BRANCH_ELEMENTS[zhiIndex],
      relative: relatives[i],
      spirit: spirits === null ? null : spirits[i],
      isWorld: i + 1 === palace.worldLine,
      isRespond: i + 1 === palace.respondLine,
      hidden: hiddenByPosition.get(i + 1) ?? null,
    };
  });

  const notes: string[] = [];
  if (hiddenByPosition.size > 0) {
    notes.push('本卦六亲不全，已按本宫首卦取伏神，伏于同爻位之下。');
  }
  if (spirits === null) {
    notes.push('未提供日干，六神未排（六神依日干起）。');
  }

  return {
    hexagramName: HEXAGRAM_NAMES[TRIGRAM_LINES.findIndex((t) => t.join('') === lines.slice(3, 6).join(''))][
      TRIGRAM_LINES.findIndex((t) => t.join('') === lines.slice(0, 3).join(''))
    ],
    palaceName: palace.palaceName,
    palaceElement,
    sequenceName: palace.sequenceName,
    worldLine: palace.worldLine,
    respondLine: palace.respondLine,
    lines: worked,
    conventions: {
      najiaRule: '乾金甲子外壬午、坎水戊寅外戊申、艮土丙辰外丙戌、震木庚子外庚午、巽木辛丑外辛未、离火己卯外己酉、坤土乙未外癸丑、兑金丁巳外丁亥',
      relativeRule: '以卦宫五行为我：生我者父母、我生者子孙、克我者官鬼、我克者妻财、同我者兄弟',
      worldRespondRule: '京房八宫卦序定世爻；应爻与世爻隔三位（初↔四、二↔五、三↔六）',
      spiritRule: '依日干起：甲乙青龙、丙丁朱雀、戊勾陈、己螣蛇、庚辛白虎、壬癸玄武，自初爻向上循环',
      hiddenRule: '本卦六亲不全时，取本宫首卦（八纯卦）中所缺六亲所在之爻，伏于本卦同爻位之下',
      dayStem: options.dayStemIndex === undefined ? null : STEMS[((options.dayStemIndex % 10) + 10) % 10],
    },
    notes,
  };
}

// --------------------------------------------------------------------------
// 梅花易数：体用 / 互卦 / 变卦
// --------------------------------------------------------------------------

export interface MeihuaAnalysis {
  /** 体卦（不动之卦） */
  readonly bodyTrigram: TrigramInfo;
  /** 用卦（动爻所在之卦） */
  readonly useTrigram: TrigramInfo;
  /** 互卦：本卦 2·3·4 爻为下卦，3·4·5 爻为上卦 */
  readonly mutual: HexagramInfo;
  readonly changed: HexagramInfo;
  readonly conventions: Readonly<Record<string, unknown>>;
}

/** 梅花易数的体用、互卦与变卦。动爻须唯一（时间/数字起卦即为单动爻）。 */
export function meihuaAnalysis(cast: CastResult): MeihuaAnalysis {
  if (cast.movingLines.length !== 1) {
    throw new Error('梅花体用需要唯一动爻，本卦动爻数：' + cast.movingLines.length);
  }
  const moving = cast.movingLines[0];
  const movingInLower = moving <= 3;
  const bodyTrigram = movingInLower ? cast.original.upper : cast.original.lower;
  const useTrigram = movingInLower ? cast.original.lower : cast.original.upper;
  const mutualLines = [
    cast.lines[1], cast.lines[2], cast.lines[3],
    cast.lines[2], cast.lines[3], cast.lines[4],
  ];
  return {
    bodyTrigram,
    useTrigram,
    mutual: hexagramInfo(mutualLines),
    changed: cast.changed,
    conventions: {
      bodyUseRule: '动爻在下卦则下卦为用、上卦为体；动爻在上卦则上卦为用、下卦为体',
      mutualRule: '互卦以下卦二·三·四爻、上卦三·四·五爻组成',
      movingLine: moving,
    },
  };
}

// --------------------------------------------------------------------------
// 组合入口
// --------------------------------------------------------------------------

export interface LiuyaoResult {
  readonly cast: CastResult;
  readonly installation: LiuyaoInstallation;
  /** 仅时间/数字起卦（单动爻）有梅花体用；摇卦多动爻时为 null */
  readonly meihua: MeihuaAnalysis | null;
  /** 排盘用日干支；未提供时为 null（六神等依此） */
  readonly dayGanzhi: {
    readonly stem: string;
    readonly branch: string;
    readonly stemIndex: number;
    readonly branchIndex: number;
  } | null;
  readonly conventions: Readonly<Record<string, unknown>>;
  readonly notes: readonly string[];
}

/** 由日序取干支 */
function dayGanzhiOf(dayNumber: number) {
  const index60 = ganzhiIndex60OfDayNumber(dayNumber);
  return {
    stem: STEMS[index60 % 10],
    branch: BRANCHES[index60 % 12],
    stemIndex: index60 % 10,
    branchIndex: index60 % 12,
  };
}

/** 由一个卦体组装六爻装卦结果（单动爻时一并给出梅花体用） */
export function liuyaoFromCast(
  cast: CastResult,
  options: { readonly dayStemIndex?: number } = {},
): LiuyaoResult {
  const installation = installLiuyao(cast.lines, options);
  const meihua = cast.movingLines.length === 1 ? meihuaAnalysis(cast) : null;
  return {
    cast,
    installation,
    meihua,
    dayGanzhi: null,
    conventions: {
      system: '六爻（京房纳甲）/ 梅花易数',
      castMethod: cast.method,
      scope: '只做起卦与装卦；不做吉凶断言、不做卦辞爻辞解读、不做应期推断',
    },
    notes: [...cast.notes, ...installation.notes],
  };
}

export interface LiuyaoFromSolarOptions {
  readonly lunar?: Omit<LunarOptions, 'deltaT'>;
  readonly deltaT?: DeltaTOptions;
  /** 六神所依日干索引（0 = 甲）；不传则用当日日干支的日干 */
  readonly dayStemIndex?: number;
}

export interface LiuyaoFromSolarResult extends LiuyaoResult {
  readonly utcMs: number;
  /** 北京墙钟小时数 0-23 */
  readonly beijingHour: number;
  readonly lunar: {
    readonly lunarYear: number;
    readonly monthNumber: number;
    readonly lunarDay: number;
    readonly isLeapMonth: boolean;
  };
  readonly deltaT: DeltaTResult;
}

const BEIJING_OFFSET_MS = 8 * 3600 * 1000;

/**
 * 由公历时刻时间起卦（梅花易数）并装卦。
 *
 * 农历月/日取本引擎农历模块；年支取农历年地支（正月初一为界）；时支由北京墙钟小时定。
 * 日干支取该北京日的连续干支纪日，另用于六神起法。
 * 本函数不做任何吉凶判断。
 */
export function liuyaoFromSolar(utcMs: number, options: LiuyaoFromSolarOptions = {}): LiuyaoFromSolarResult {
  const lunarOptions: LunarOptions = { ...(options.lunar ?? {}), deltaT: options.deltaT ?? {} };
  const jdUtc = utcMsToJd(utcMs);
  const dayNumber = dayNumberOfJdUtc(jdUtc, lunarOptions);
  const lunar = lunarDateFromUtc(utcMs, lunarOptions);

  const beijing = new Date(utcMs + BEIJING_OFFSET_MS);
  const beijingHour = beijing.getUTCHours();
  const hourBranchIndex = Math.floor(((beijingHour + 1) % 24) / 2);
  const yearBranchIndex = (((lunar.lunarYear - 1984) % 12) + 12) % 12;
  const civil = civilDayNumber(beijing.getUTCFullYear(), beijing.getUTCMonth() + 1, beijing.getUTCDate());
  const dayGanzhi = dayGanzhiOf(civil);

  const cast = castByTime({
    yearBranchIndex,
    lunarMonth: lunar.monthNumber,
    lunarDay: lunar.lunarDay,
    hourBranchIndex,
  });

  const base = liuyaoFromCast(cast, { dayStemIndex: options.dayStemIndex ?? dayGanzhi.stemIndex });

  return {
    ...base,
    utcMs,
    beijingHour,
    lunar: {
      lunarYear: lunar.lunarYear,
      monthNumber: lunar.monthNumber,
      lunarDay: lunar.lunarDay,
      isLeapMonth: lunar.isLeapMonth,
    },
    dayGanzhi,
    deltaT: lunar.month.deltaT,
    conventions: {
      ...base.conventions,
      timeSource: '农历月/日取本引擎农历模块；年支取农历年地支（正月初一为界）；时支按北京墙钟小时',
      dayGanzhiSource: '连续干支纪日：日干支序 =（JDN + 49）mod 60',
    },
    notes: [...base.notes, '时支按北京墙钟小时判定；23:00-24:00 属子时。'],
  };
}

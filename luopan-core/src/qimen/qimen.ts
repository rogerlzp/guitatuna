/**
 * 奇门遁甲：排局（定局 + 五层盘）。
 *
 * 本模块只做一件事：**排局**——由时刻定局（拆补法 / 符头法），并把三奇六仪、九星、八门、八神
 * 依洛书九宫飞布成盘，输出「给定输入即可复核的盘面事实」。
 *
 * **绝不做吉凶断言**：不出「此局主吉凶」、不做格局判断（青龙返首、飞鸟跌穴等）、
 * 不做旺相休囚、不做门迫宫迫、不给择吉建议（见 docs/luopan/20261208-01 第 6 节红线）。
 * 格局与旺相休囚本身即属吉凶判定，故本引擎一概排除。
 *
 * 口径与出处（公开通行准则，均为公有领域古籍口诀）：
 *   定局·拆补法   以节气交接「时刻」为严格分界，自交接起每 5 日一元（上/中/下元）
 *                  （《奇门法窍》〈论拆局补局〉：「如遵时宪书节气为凭」）
 *   定局·符头法   以甲子/己卯/甲午/己酉为上元符头，每十五日一循环，行超神接气置闰，
 *                  置闰绑芒种、大雪，触发日差为 8
 *                  （《奇门遁甲统宗》《遁甲演义》《奇门宝鉴御定》）
 *   六甲符首      甲子遁戊、甲戌遁己、甲申遁庚、甲午遁辛、甲辰遁壬、甲寅遁癸
 *   三奇六仪地盘  阳遁一至九局、阴遁一至九局的九宫地盘天干（固定表）
 *   值符值使      符首所在宫之原始九星为值符、原始八门为值使
 *   飞布          天盘与九星沿洛书顺时针轨迹（中宫留本位）；八门含中宫的阳/阴飞轨；
 *                  八神以时干落宫起值符，阳遁顺飞、阴遁逆飞
 *   中宫寄坤      中宫无门无方位，落中宫者一律寄坤二宫（《统宗》《宝鉴》「中五合于坤二」）
 *   时间基准      UTC+8 墙上时钟；未做夏令时校正、未做真太阳时/经度校正（与参考实现同基准）
 *   历法基准      定气（视太阳黄经），时宪曆 1645 年起行用
 *   夜子时两派    23:00-24:00 日柱归当日或次日，两派给两张不同的盘，作为显式口径
 *
 * 运行时零依赖：仅用本引擎的干支与历法模块。
 */

import { STEMS, BRANCHES, SEXAGENARY, civilDayNumber, ganzhiIndex60OfDayNumber, bazi } from '../cal/ganzhi.ts';
import { utcMsToJd, type DeltaTOptions, type DeltaTResult } from '../astro/time.ts';
import { solarTermsForYear, type SolarTermInstant } from '../astro/solar-terms.ts';

// --------------------------------------------------------------------------
// 常量表
// --------------------------------------------------------------------------

/** 中宫替代宫位：中宫无门无方位，落中宫者寄坤二宫 */
export const ZHONG_SUBSTITUTE = 2;

/** 洛书（后天八卦）九宫排列，索引即宫位：巽(0)离(1)坤(2)震(3)中(4)兑(5)艮(6)坎(7)乾(8) */
export const LUOSHU_BAGUA: readonly string[] = [
  '巽', '离', '坤',
  '震', '中', '兑',
  '艮', '坎', '乾',
];

/** 九宫方位名，与 LUOSHU_BAGUA 一一对应 */
export const DIRECTIONS: readonly string[] = [
  '东南', '南', '西南',
  '东', '中', '西',
  '东北', '北', '西北',
];

/** 九宫方位箭头（天禽寄宫用） */
export const DIRECTION_ARROWS: readonly string[] = [
  '↘', '↓', '↙',
  '→', '', '←',
  '↗', '↑', '↖',
];

/** 奇门九星本位（洛书九宫序）：天禽居中宫 */
export const QIMEN_STARS: readonly string[] = [
  '天辅', '天英', '天芮',
  '天冲', '天禽', '天柱',
  '天任', '天蓬', '天心',
];

/** 八门本位（洛书九宫序）：中宫无门，索引 4 为空串 */
export const EIGHT_DOORS_ORIGINAL: readonly string[] = [
  '杜门', '景门', '死门',
  '伤门', '', '惊门',
  '生门', '休门', '开门',
];

/** 八门飞布顺序（自值使门起） */
export const EIGHT_DOORS_SEQUENCE: readonly string[] = [
  '休门', '生门', '伤门', '杜门',
  '景门', '死门', '惊门', '开门',
];

/** 阳遁八神 */
export const EIGHT_GODS_YANG: readonly string[] = [
  '值符', '腾蛇', '太阴', '六合',
  '勾陈', '朱雀', '九地', '九天',
];

/** 阴遁八神（勾陈→白虎、朱雀→玄武） */
export const EIGHT_GODS_YIN: readonly string[] = [
  '值符', '腾蛇', '太阴', '六合',
  '白虎', '玄武', '九地', '九天',
];

/** 飞布轨迹 */
export const FLY_PATH = {
  /** 顺时针（不含中宫），用于天盘、九星、八门落宫后铺排 */
  CLOCKWISE: [0, 1, 2, 5, 8, 7, 6, 3],
  /** 逆时针（不含中宫），用于阴遁八神 */
  COUNTER_CLOCKWISE: [0, 3, 6, 7, 8, 5, 2, 1],
  /** 八门阳遁飞轨（含中宫） */
  DOOR_YANG: [7, 2, 3, 0, 4, 8, 5, 6, 1],
  /** 八门阴遁飞轨（含中宫） */
  DOOR_YIN: [7, 1, 6, 5, 8, 4, 0, 3, 2],
} as const;

/** 六甲旬首 */
export const XUN_HEADS: readonly string[] = ['甲子', '甲戌', '甲申', '甲午', '甲辰', '甲寅'];

/** 六旬干支组合 */
export const SIX_XUNS: Readonly<Record<string, readonly string[]>> = {
  甲子: ['甲子', '乙丑', '丙寅', '丁卯', '戊辰', '己巳', '庚午', '辛未', '壬申', '癸酉'],
  甲戌: ['甲戌', '乙亥', '丙子', '丁丑', '戊寅', '己卯', '庚辰', '辛巳', '壬午', '癸未'],
  甲申: ['甲申', '乙酉', '丙戌', '丁亥', '戊子', '己丑', '庚寅', '辛卯', '壬辰', '癸巳'],
  甲午: ['甲午', '乙未', '丙申', '丁酉', '戊戌', '己亥', '庚子', '辛丑', '壬寅', '癸卯'],
  甲辰: ['甲辰', '乙巳', '丙午', '丁未', '戊申', '己酉', '庚戌', '辛亥', '壬子', '癸丑'],
  甲寅: ['甲寅', '乙卯', '丙辰', '丁巳', '戊午', '己未', '庚申', '辛酉', '壬戌', '癸亥'],
};

/** 六甲符首（甲所遁藏之六仪）：甲子遁戊、甲戌遁己、甲申遁庚、甲午遁辛、甲辰遁壬、甲寅遁癸 */
export const XUN_TO_HEAD: Readonly<Record<string, string>> = {
  甲子: '戊', 甲戌: '己', 甲申: '庚', 甲午: '辛', 甲辰: '壬', 甲寅: '癸',
};

/** 六旬空亡地支 */
export const XUN_TO_KONGWANG_ZHI: Readonly<Record<string, readonly string[]>> = {
  甲子: ['戌', '亥'],
  甲戌: ['申', '酉'],
  甲申: ['午', '未'],
  甲午: ['辰', '巳'],
  甲辰: ['寅', '卯'],
  甲寅: ['子', '丑'],
};

/** 地支对应方位（孤虚落方位用） */
export const ZHI_DIRECTIONS: Readonly<Record<string, string>> = {
  子: '北', 丑: '北北东', 寅: '东北东', 卯: '东',
  辰: '东南东', 巳: '南南东', 午: '南', 未: '南南西',
  申: '西南西', 酉: '西', 戌: '西北西', 亥: '北北西',
};

/** 三元名 */
export const YUAN_NAMES: readonly string[] = ['上元', '中元', '下元'];

/**
 * 二十四节气局数表（拆补法用），键为简体节气名。
 * value.ju = [上元局数, 中元局数, 下元局数]；yang 为是否阳遁。
 */
export const JIEQI_JUSHU: Readonly<Record<string, { readonly yang: boolean; readonly ju: readonly [number, number, number] }>> = {
  // 阳遁（冬至到芒种）
  冬至: { yang: true, ju: [1, 7, 4] },
  小寒: { yang: true, ju: [2, 8, 5] },
  大寒: { yang: true, ju: [3, 9, 6] },
  立春: { yang: true, ju: [8, 5, 2] },
  雨水: { yang: true, ju: [9, 6, 3] },
  惊蛰: { yang: true, ju: [1, 7, 4] },
  春分: { yang: true, ju: [3, 9, 6] },
  清明: { yang: true, ju: [4, 1, 7] },
  谷雨: { yang: true, ju: [5, 2, 8] },
  立夏: { yang: true, ju: [4, 1, 7] },
  小满: { yang: true, ju: [5, 2, 8] },
  芒种: { yang: true, ju: [6, 3, 9] },
  // 阴遁（夏至到大雪）
  夏至: { yang: false, ju: [9, 3, 6] },
  小暑: { yang: false, ju: [8, 2, 5] },
  大暑: { yang: false, ju: [7, 1, 4] },
  立秋: { yang: false, ju: [2, 5, 8] },
  处暑: { yang: false, ju: [1, 4, 7] },
  白露: { yang: false, ju: [9, 3, 6] },
  秋分: { yang: false, ju: [7, 1, 4] },
  寒露: { yang: false, ju: [6, 9, 3] },
  霜降: { yang: false, ju: [5, 8, 2] },
  立冬: { yang: false, ju: [6, 9, 3] },
  小雪: { yang: false, ju: [5, 8, 2] },
  大雪: { yang: false, ju: [4, 7, 1] },
};

/** 阳遁地盘（三奇六仪），key = 局数 1-9，value = 洛书九宫序的天干 */
export const DIPAN_YANG: Readonly<Record<number, readonly string[]>> = {
  1: ['辛', '乙', '己', '庚', '壬', '丁', '丙', '戊', '癸'],
  2: ['庚', '丙', '戊', '己', '辛', '癸', '丁', '乙', '壬'],
  3: ['己', '丁', '乙', '戊', '庚', '壬', '癸', '丙', '辛'],
  4: ['戊', '癸', '丙', '乙', '己', '辛', '壬', '丁', '庚'],
  5: ['乙', '壬', '丁', '丙', '戊', '庚', '辛', '癸', '己'],
  6: ['丙', '辛', '癸', '丁', '乙', '己', '庚', '壬', '戊'],
  7: ['丁', '庚', '壬', '癸', '丙', '戊', '己', '辛', '乙'],
  8: ['癸', '己', '辛', '壬', '丁', '乙', '戊', '庚', '丙'],
  9: ['壬', '戊', '庚', '辛', '癸', '丙', '乙', '己', '丁'],
};

/** 阴遁地盘（三奇六仪），key = 局数 1-9，value = 洛书九宫序的天干 */
export const DIPAN_YIN: Readonly<Record<number, readonly string[]>> = {
  1: ['丁', '己', '乙', '丙', '癸', '辛', '庚', '戊', '壬'],
  2: ['丙', '庚', '戊', '乙', '丁', '壬', '辛', '己', '癸'],
  3: ['乙', '辛', '己', '戊', '丙', '癸', '壬', '庚', '丁'],
  4: ['戊', '壬', '庚', '己', '乙', '丁', '癸', '辛', '丙'],
  5: ['己', '癸', '辛', '庚', '戊', '丙', '丁', '壬', '乙'],
  6: ['庚', '丁', '壬', '辛', '己', '乙', '丙', '癸', '戊'],
  7: ['辛', '丙', '癸', '壬', '庚', '戊', '乙', '丁', '己'],
  8: ['壬', '乙', '丁', '癸', '辛', '己', '戊', '丙', '庚'],
  9: ['癸', '戊', '丙', '丁', '壬', '庚', '己', '乙', '辛'],
};

/** 上元符头四日（值子午卯酉） */
const SHANG_YUAN_FU_TOU: readonly string[] = ['甲子', '己卯', '甲午', '己酉'];
/** 置闰所绑之节气 */
const LEAP_JIE_QI: readonly string[] = ['芒种', '大雪'];
/** 置闰触发日差（典籍作「九日」，为含头计数；本实现的超接天数为历日之差，故取 8） */
const LEAP_TRIGGER_GAP = 8;
/** 符头链的起始回溯年数 */
const CHAIN_LOOKBACK_YEARS = 40;

/** 五鼠遁：日干 → 子时之干 */
const WU_SHU_DUN: Readonly<Record<string, string>> = {
  甲: '甲', 己: '甲', 乙: '丙', 庚: '丙', 丙: '戊',
  辛: '戊', 丁: '庚', 壬: '庚', 戊: '壬', 癸: '壬',
};

const BEIJING_OFFSET_MS = 8 * 3600 * 1000;
const MS_PER_DAY = 86400000;

// --------------------------------------------------------------------------
// 基础工具（飞布）
// --------------------------------------------------------------------------

/** 从 startIndex 起重新排列数组 */
function rotateArrayFromIndex<T>(array: readonly T[], startIndex: number): T[] {
  if (array.length === 0) return [];
  const n = ((startIndex % array.length) + array.length) % array.length;
  return [...array.slice(n), ...array.slice(0, n)];
}

/** 由飞布轨迹与起始宫位生成放置顺序；起始宫不在轨迹（中宫）时以坤二替代 */
function generatePutSequence(flyPath: readonly number[], startPalaceIndex: number): number[] {
  const pathIndex = flyPath.indexOf(startPalaceIndex);
  if (pathIndex === -1) return rotateArrayFromIndex(flyPath, flyPath.indexOf(ZHONG_SUBSTITUTE));
  return rotateArrayFromIndex(flyPath, pathIndex);
}

/** 中宫替代：中宫返回坤二 */
export function normalizeZhongPalace(index: number): number {
  return index === 4 ? ZHONG_SUBSTITUTE : index;
}

/**
 * 旋转映射：以 targetStartIndex 为放置起点、sourceStartIndex 为取值起点，
 * 沿飞布轨迹把来源数组映射到结果数组；中宫保留来源数组原值。
 */
function rotateMapping<T>(
  sourceArray: readonly T[],
  flyPath: readonly number[],
  sourceStartIndex: number,
  targetStartIndex: number,
): T[] {
  const nSource = normalizeZhongPalace(sourceStartIndex);
  const nTarget = normalizeZhongPalace(targetStartIndex);
  const getSequence = generatePutSequence(flyPath, nSource);
  const putSequence = generatePutSequence(flyPath, nTarget);
  const result: T[] = new Array(9).fill('') as T[];
  for (let i = 0; i < getSequence.length; i++) {
    result[putSequence[i]] = sourceArray[getSequence[i]];
  }
  result[4] = sourceArray[4];
  return result;
}

// --------------------------------------------------------------------------
// 旬首 / 符首 / 空亡 / 孤虚
// --------------------------------------------------------------------------

/** 由干支查所属旬首；非六十甲子返回 null */
export function getXunHead(ganzhi: string): string | null {
  for (const xunHead of XUN_HEADS) {
    if (SIX_XUNS[xunHead].includes(ganzhi)) return xunHead;
  }
  return null;
}

/** 由旬首查符首（甲所遁藏之六仪） */
export function getFuShou(xunHead: string): string | undefined {
  return XUN_TO_HEAD[xunHead];
}

/** 计算飞布步数：当前时柱在旬中的序数（0-9） */
export function calculateFlyStep(xunHead: string, hourPillar: string): number {
  const xunArray = SIX_XUNS[xunHead];
  if (!xunArray) return 0;
  return xunArray.indexOf(hourPillar);
}

/** 甲遁：时干为甲时以符首取代 */
export function resolveJiaHiding(hourStem: string, fuShou: string): string {
  return hourStem === '甲' ? fuShou : hourStem;
}

/** 地支对冲 */
export function getOppositeZhi(zhi: string): string | undefined {
  const index = BRANCHES.indexOf(zhi as (typeof BRANCHES)[number]);
  return index === -1 ? undefined : BRANCHES[(index + 6) % 12];
}

export interface VoidPair {
  readonly 孤: readonly string[];
  readonly 虚: readonly string[];
}

/** 旬空（旬孤）：该柱所属旬两空亡地支之方位（孤）及其对冲方（虚） */
export function getXunKongWang(ganzhi: string): VoidPair | undefined {
  const xunHead = getXunHead(ganzhi);
  if (!xunHead) return undefined;
  const kongZhi = XUN_TO_KONGWANG_ZHI[xunHead];
  return {
    孤: kongZhi.map((z) => ZHI_DIRECTIONS[z]),
    虚: kongZhi.map((z) => ZHI_DIRECTIONS[getOppositeZhi(z) as string]),
  };
}

/** 年月日时孤虚：以该柱地支前一位为孤，孤冲为虚（《统宗》〈孤虚〉） */
export function getGuXu(ganzhi: string): { readonly 孤: string; readonly 虚: string } | undefined {
  const zhi = ganzhi.slice(1, 2);
  const index = BRANCHES.indexOf(zhi as (typeof BRANCHES)[number]);
  if (index === -1) return undefined;
  const guZhi = BRANCHES[(index + 11) % 12];
  return {
    孤: ZHI_DIRECTIONS[guZhi],
    虚: ZHI_DIRECTIONS[getOppositeZhi(guZhi) as string],
  };
}

// --------------------------------------------------------------------------
// 五层盘
// --------------------------------------------------------------------------

/** 取地盘 */
export function getDiPan(isYang: boolean, gameNumber: number): string[] {
  const table = isYang ? DIPAN_YANG : DIPAN_YIN;
  const result = table[gameNumber];
  if (!result) throw new Error('局数须为 1-9：' + gameNumber);
  return [...result];
}

/** 天盘：以时干（已甲遁）落宫为放置起点、符首落宫为取值起点，沿顺时针旋转映射地盘 */
export function calculateTianPan(effectiveHourStem: string, fuShou: string, diPan: readonly string[]): string[] {
  const targetIndex = diPan.indexOf(effectiveHourStem);
  const sourceIndex = diPan.indexOf(fuShou);
  return rotateMapping(diPan, FLY_PATH.CLOCKWISE, sourceIndex, targetIndex);
}

/** 值符星：符首落宫之原始九星 */
export function getZhiFuStar(fuShou: string, diPan: readonly string[]): string {
  return QIMEN_STARS[diPan.indexOf(fuShou)];
}

/** 九星飞布：以时干落宫为放置起点、值符星本位为取值起点，沿顺时针旋转映射 */
export function calculateNineStars(zhiFuStar: string, effectiveHourStem: string, diPan: readonly string[]): string[] {
  const targetIndex = diPan.indexOf(effectiveHourStem);
  const sourceIndex = QIMEN_STARS.indexOf(zhiFuStar);
  return rotateMapping(QIMEN_STARS, FLY_PATH.CLOCKWISE, sourceIndex, targetIndex);
}

/** 天禽所寄之宫（恒与天芮同宫）的方位箭头 */
export function getTianQinDirection(nineStars: readonly string[]): string {
  return DIRECTION_ARROWS[nineStars.indexOf('天芮')];
}

/** 天禽所寄之宫的宫名 */
export function getTianQinPosition(nineStars: readonly string[]): string {
  return LUOSHU_BAGUA[nineStars.indexOf('天芮')];
}

/** 值符星落宫：由九星飞布结果反查；值符为天禽时取天芮所在（天禽恒留中宫） */
export function getZhiFuStarPosition(zhiFuStar: string, nineStars: readonly string[]): string {
  const lookupStar = zhiFuStar === QIMEN_STARS[4] ? QIMEN_STARS[ZHONG_SUBSTITUTE] : zhiFuStar;
  return LUOSHU_BAGUA[nineStars.indexOf(lookupStar)];
}

/** 值符是否入中：时干落中宫 */
export function isZhiFuInCenter(effectiveHourStem: string, diPan: readonly string[]): boolean {
  return diPan.indexOf(effectiveHourStem) === 4;
}

/** 值使门：符首落宫之原始八门（经中宫替代） */
export function getZhiShiDoor(fuShou: string, diPan: readonly string[]): string {
  return EIGHT_DOORS_ORIGINAL[normalizeZhongPalace(diPan.indexOf(fuShou))];
}

/** 值使门飞抵之宫（未替代，可能为中宫）：自符首宫起，阳顺阴逆，步数为旬中序数 */
export function getZhiShiTargetIndex(isYang: boolean, flyStep: number, fuShou: string, diPan: readonly string[]): number {
  const startIndex = diPan.indexOf(fuShou);
  const flyIndex = isYang ? FLY_PATH.DOOR_YANG : FLY_PATH.DOOR_YIN;
  return generatePutSequence(flyIndex, startIndex)[flyStep % flyIndex.length];
}

/** 值使是否飞抵中宫 */
export function isZhiShiInCenter(isYang: boolean, flyStep: number, fuShou: string, diPan: readonly string[]): boolean {
  return getZhiShiTargetIndex(isYang, flyStep, fuShou, diPan) === 4;
}

/** 八门飞布：自值使门所落之宫（经中宫替代）起，沿顺时针铺排八门 */
export function calculateEightDoors(
  isYang: boolean,
  zhiShiDoor: string,
  flyStep: number,
  fuShou: string,
  diPan: readonly string[],
): string[] {
  const zhiShiTargetIndex = normalizeZhongPalace(getZhiShiTargetIndex(isYang, flyStep, fuShou, diPan));
  const doorPutSequence = generatePutSequence(FLY_PATH.CLOCKWISE, zhiShiTargetIndex);
  const zhiShiIndexInSequence = EIGHT_DOORS_SEQUENCE.indexOf(zhiShiDoor);
  const doorOrder = [
    ...EIGHT_DOORS_SEQUENCE.slice(zhiShiIndexInSequence),
    ...EIGHT_DOORS_SEQUENCE.slice(0, zhiShiIndexInSequence),
  ];
  const result: string[] = new Array(9).fill('');
  for (let i = 0; i < doorPutSequence.length; i++) result[doorPutSequence[i]] = doorOrder[i];
  return result;
}

/** 值使门落宫：由八门飞布结果反查 */
export function getZhiShiPosition(zhiShiDoor: string, eightDoors: readonly string[]): string {
  return LUOSHU_BAGUA[eightDoors.indexOf(zhiShiDoor)];
}

/** 八神飞布：以时干落宫（经中宫替代）起值符，阳顺阴逆铺排八神 */
export function calculateEightGods(isYang: boolean, effectiveHourStem: string, diPan: readonly string[]): string[] {
  const headIndex = normalizeZhongPalace(diPan.indexOf(effectiveHourStem));
  const gods = isYang ? EIGHT_GODS_YANG : EIGHT_GODS_YIN;
  const flyPath = isYang ? FLY_PATH.CLOCKWISE : FLY_PATH.COUNTER_CLOCKWISE;
  const putSequence = generatePutSequence(flyPath, headIndex);
  const result: string[] = new Array(9).fill('');
  for (let i = 0; i < putSequence.length; i++) result[putSequence[i]] = gods[i];
  return result;
}

// --------------------------------------------------------------------------
// 排盘（显式输入）
// --------------------------------------------------------------------------

/** 排盘的显式输入：四柱 + 局数 + 阴阳 */
export interface QimenChartInput {
  readonly yearPillar: string;
  readonly monthPillar: string;
  readonly dayPillar: string;
  readonly hourPillar: string;
  /** 局数 1-9 */
  readonly gameNumber: number;
  /** 是否阳遁 */
  readonly isYang: boolean;
}

export interface PillarVoid {
  readonly xunKong: VoidPair | undefined;
  readonly guXu: { readonly 孤: string; readonly 虚: string } | undefined;
}

export interface QimenChart {
  readonly gameNumber: number;
  readonly yinYang: '阳' | '阴';
  /** 时柱 */
  readonly hourPillar: string;
  /** 时干 */
  readonly hourStem: string;
  /** 用于飞布的时干（甲遁后） */
  readonly effectiveHourStem: string;
  readonly xunHead: string;
  readonly fuShou: string;
  readonly flyStep: number;
  /** 值符（九星） */
  readonly zhiFuStar: string;
  readonly zhiFuPosition: string;
  readonly zhiFuInCenter: boolean;
  /** 值使（八门） */
  readonly zhiShiDoor: string;
  readonly zhiShiPosition: string;
  readonly zhiShiInCenter: boolean;
  /** 地盘（三奇六仪） */
  readonly diPan: readonly string[];
  /** 地门（八门本位） */
  readonly diMen: readonly string[];
  /** 天盘（天干飞布） */
  readonly tianPan: readonly string[];
  /** 天门（八门飞布） */
  readonly tianMen: readonly string[];
  /** 原星（九星本位） */
  readonly originalStars: readonly string[];
  /** 九星（飞布） */
  readonly nineStars: readonly string[];
  /** 天禽落宫 */
  readonly tianQinPosition: string;
  /** 天禽寄宫方向箭号 */
  readonly tianQinDirection: string;
  /** 八神（飞布） */
  readonly eightGods: readonly string[];
  /** 洛书方位（宫位名） */
  readonly luoShu: readonly string[];
  /** 四柱旬空与孤虚 */
  readonly voids: {
    readonly year: PillarVoid;
    readonly month: PillarVoid;
    readonly day: PillarVoid;
    readonly hour: PillarVoid;
  };
}

/**
 * 排盘：由四柱、局数、阴阳生成完整盘面。
 *
 * 纯查表与飞布运算，不涉及时间转换，不做任何吉凶判断。
 */
export function qimenChart(input: QimenChartInput): QimenChart {
  const { yearPillar, monthPillar, dayPillar, hourPillar, gameNumber, isYang } = input;
  for (const p of [yearPillar, monthPillar, dayPillar, hourPillar]) {
    if (typeof p !== 'string' || p.length !== 2) throw new Error('柱须为两字干支：' + String(p));
    if (getXunHead(p) === null) throw new Error('非有效干支（须为六十甲子之一）：' + p);
  }
  if (!Number.isInteger(gameNumber) || gameNumber < 1 || gameNumber > 9) {
    throw new Error('局数须为 1-9 的整数：' + String(gameNumber));
  }

  const xunHead = getXunHead(hourPillar) as string;
  const fuShou = getFuShou(xunHead) as string;
  const hourStem = hourPillar.slice(0, 1);
  const effectiveHourStem = resolveJiaHiding(hourStem, fuShou);

  const diPan = getDiPan(isYang, gameNumber);
  const diMen = [...EIGHT_DOORS_ORIGINAL];
  const originalStars = [...QIMEN_STARS];

  const zhiFuStar = getZhiFuStar(fuShou, diPan);
  const zhiShiDoor = getZhiShiDoor(fuShou, diPan);
  const flyStep = calculateFlyStep(xunHead, hourPillar);

  const tianPan = calculateTianPan(effectiveHourStem, fuShou, diPan);
  const tianMen = calculateEightDoors(isYang, zhiShiDoor, flyStep, fuShou, diPan);
  const nineStars = calculateNineStars(zhiFuStar, effectiveHourStem, diPan);
  const eightGods = calculateEightGods(isYang, effectiveHourStem, diPan);

  const pillarVoid = (p: string): PillarVoid => ({ xunKong: getXunKongWang(p), guXu: getGuXu(p) });

  return {
    gameNumber,
    yinYang: isYang ? '阳' : '阴',
    hourPillar,
    hourStem,
    effectiveHourStem,
    xunHead,
    fuShou,
    flyStep,
    zhiFuStar,
    zhiFuPosition: getZhiFuStarPosition(zhiFuStar, nineStars),
    zhiFuInCenter: isZhiFuInCenter(effectiveHourStem, diPan),
    zhiShiDoor,
    zhiShiPosition: getZhiShiPosition(zhiShiDoor, tianMen),
    zhiShiInCenter: isZhiShiInCenter(isYang, flyStep, fuShou, diPan),
    diPan,
    diMen,
    tianPan,
    tianMen,
    originalStars,
    nineStars,
    tianQinPosition: getTianQinPosition(nineStars),
    tianQinDirection: getTianQinDirection(nineStars),
    eightGods,
    luoShu: [...LUOSHU_BAGUA],
    voids: {
      year: pillarVoid(yearPillar),
      month: pillarVoid(monthPillar),
      day: pillarVoid(dayPillar),
      hour: pillarVoid(hourPillar),
    },
  };
}

// --------------------------------------------------------------------------
// 定局
// --------------------------------------------------------------------------

export type JuMethod = 'chaibu' | 'futou';
export type LateZiSchool = 'next-day' | 'same-day';

export interface QimenJu {
  /** 定局法 */
  readonly method: JuMethod;
  /** 节气名 */
  readonly jieQi: string;
  /** 三元索引 0/1/2 */
  readonly yuan: number;
  readonly yuanName: string;
  readonly isYang: boolean;
  readonly yinYang: '阳' | '阴';
  readonly gameNumber: number;
  /** 拆补法：距节气交接的整日数；符头法为 null */
  readonly daysSinceJieQi: number | null;
  /** 符头法：上元符头干支；拆补法为 null */
  readonly shangYuanFuTou: string | null;
  /** 符头法：当前符头干支；拆补法为 null */
  readonly fuTou: string | null;
  /** 符头法：正授 / 超神 / 接气；拆补法为 null */
  readonly chaoJie: '正授' | '超神' | '接气' | null;
  /** 符头法：超接天数（历日之差）；拆补法为 null */
  readonly chaoJieDays: number | null;
  /** 符头法：是否闰局；拆补法为 null */
  readonly leap: boolean | null;
}

/** 北京墙钟日序（整数儒略日数） */
function beijingDayNumber(utcMs: number): number {
  const d = new Date(utcMs + BEIJING_OFFSET_MS);
  return civilDayNumber(d.getUTCFullYear(), d.getUTCMonth() + 1, d.getUTCDate());
}

/** 由日序取公历日期 */
function civilDateOfDayNumber(dn: number): { year: number; month: number; day: number } {
  const d = new Date((dn - 2440588) * MS_PER_DAY);
  return { year: d.getUTCFullYear(), month: d.getUTCMonth() + 1, day: d.getUTCDate() };
}

/** 由日序取干支 */
function ganzhiOfDayNumber(dn: number): string {
  return SEXAGENARY[ganzhiIndex60OfDayNumber(dn)];
}

/**
 * 取某时刻之前（含）最近的节气（24 节气，含节与气）。
 *
 * 上一节气至多早于所问时刻约 15 天，故必落在所问日的本公历年或上一年，
 * 只需取这两年（无需下一年）。
 */
function recentTermBefore(utcMs: number, dtOpts: DeltaTOptions): SolarTermInstant {
  const d = new Date(utcMs + BEIJING_OFFSET_MS);
  const year = d.getUTCFullYear();
  const terms = [
    ...solarTermsForYear(year - 1, dtOpts),
    ...solarTermsForYear(year, dtOpts),
  ];
  let best: SolarTermInstant | null = null;
  for (const t of terms) {
    if (t.utcMs <= utcMs && (best === null || t.utcMs > best.utcMs)) best = t;
  }
  if (best === null) throw new Error('未找到所问时刻之前的节气');
  return best;
}

/**
 * 拆补法定局：以节气交接时刻为分界，每 5 日一元。
 *
 * 上元 [0,5)、中元 [5,10)、下元 [10,15)（以交接时刻起算的天数）。
 */
export function calculateJuByChaibu(utcMs: number, dtOpts: DeltaTOptions = {}): QimenJu {
  const term = recentTermBefore(utcMs, dtOpts);
  const daysDiff = utcMsToJd(utcMs) - term.jdUtc;
  let yuan: number;
  if (daysDiff < 5) yuan = 0;
  else if (daysDiff < 10) yuan = 1;
  else yuan = 2;
  const config = JIEQI_JUSHU[term.name];
  if (!config) throw new Error('未知节气：' + term.name);
  return {
    method: 'chaibu',
    jieQi: term.name,
    yuan,
    yuanName: YUAN_NAMES[yuan],
    isYang: config.yang,
    yinYang: config.yang ? '阳' : '阴',
    gameNumber: config.ju[yuan],
    daysSinceJieQi: Math.floor(daysDiff),
    shangYuanFuTou: null,
    fuTou: null,
    chaoJie: null,
    chaoJieDays: null,
    leap: null,
  };
}

// --------------------------------------------------------------------------
// 符头法定局（超神接气置闰）
// --------------------------------------------------------------------------

interface ChainEntry {
  readonly 符头日: number;
  readonly 节气: string;
  readonly 日差: number;
  readonly 闰局: boolean;
}

interface TermDay {
  readonly day: number;
  readonly name: string;
}

/** 取一段年份内全部节气（24），按日序去重排序 */
function jieQiSequence(fromYear: number, toYear: number, dtOpts: DeltaTOptions): TermDay[] {
  const found = new Map<number, string>();
  for (let year = fromYear; year <= toYear; year++) {
    for (const t of solarTermsForYear(year, dtOpts)) {
      found.set(beijingDayNumber(t.utcMs), t.name);
    }
  }
  return [...found.entries()].map(([day, name]) => ({ day, name })).sort((a, b) => a.day - b.day);
}

/** 自某日起，找出最近的上元符头（含当日），至多前推十四日 */
function firstShangYuanOnOrAfter(dayNumber: number): number {
  for (let step = 0; step < 15; step++) {
    if (SHANG_YUAN_FU_TOU.includes(ganzhiOfDayNumber(dayNumber + step))) return dayNumber + step;
  }
  throw new Error('十五日内未见上元符头：甲子、己卯、甲午、己酉');
}

/** 走出符头循环与节气的对应链 */
function buildFuTouChain(sequence: readonly TermDay[], startDayNumber: number, startIndex: number, untilDayNumber: number): ChainEntry[] {
  const chain: ChainEntry[] = [];
  let dayNumber = startDayNumber;
  let index = startIndex;
  let previousIndex: number | null = null;
  while (dayNumber <= untilDayNumber) {
    let isLeap = false;
    if (previousIndex !== null) {
      const candidate = previousIndex + 1;
      const candidateGap = candidate < sequence.length ? sequence[candidate].day - dayNumber : Infinity;
      if (candidateGap >= LEAP_TRIGGER_GAP && LEAP_JIE_QI.includes(sequence[previousIndex].name)) {
        index = previousIndex;
        isLeap = true;
      } else {
        index = candidate;
      }
    }
    if (index >= sequence.length) break;
    chain.push({ 符头日: dayNumber, 节气: sequence[index].name, 日差: sequence[index].day - dayNumber, 闰局: isLeap });
    previousIndex = index;
    dayNumber += 15;
  }
  return chain;
}

let chainCache: { fromYear: number; toYear: number; chain: ChainEntry[] } | null = null;

/** 取得涵盖指定日序的符头链 */
function getFuTouChain(targetDayNumber: number, dtOpts: DeltaTOptions): ChainEntry[] {
  const targetYear = civilDateOfDayNumber(targetDayNumber).year;
  const fromYear = targetYear - CHAIN_LOOKBACK_YEARS;
  const toYear = targetYear + 2;
  if (chainCache && chainCache.fromYear <= fromYear && chainCache.toYear >= toYear) return chainCache.chain;

  const sequence = jieQiSequence(fromYear - 1, toYear + 1, dtOpts);
  const startDayNumber = firstShangYuanOnOrAfter(civilDayNumber(fromYear, 1, 1));
  let startIndex = -1;
  for (let i = 0; i < sequence.length; i++) {
    const gap = sequence[i].day - startDayNumber;
    if (gap >= -6 && gap < LEAP_TRIGGER_GAP) { startIndex = i; break; }
  }
  if (startIndex < 0) throw new Error('无法决定符头链的起步节气');
  const until = civilDayNumber(toYear, 12, 31);
  const chain = buildFuTouChain(sequence, startDayNumber, startIndex, until);
  chainCache = { fromYear, toYear, chain };
  return chain;
}

/**
 * 符头法定局（超神接气置闰）。
 *
 * 日粒度：回溯至统领该日的上元符头，元 = ⌊(所问日 − 上元符头) ÷ 5⌋，
 * 所用节气由符头链决定；符头在节气之后为超神、之前为接气、同日为正授。
 * 置闰绑芒种、大雪，触发日差为 8。
 */
export function calculateJuByFutou(utcMs: number, dtOpts: DeltaTOptions = {}): QimenJu {
  const target = beijingDayNumber(utcMs);
  const chain = getFuTouChain(target, dtOpts);

  let low = 0;
  let high = chain.length - 1;
  let found = -1;
  while (low <= high) {
    const mid = (low + high) >> 1;
    if (chain[mid].符头日 <= target) { found = mid; low = mid + 1; } else high = mid - 1;
  }
  if (found < 0) throw new Error('符头链未涵盖所问之日');
  const cycle = chain[found];

  const elapsed = target - cycle.符头日;
  const yuan = Math.floor(elapsed / 5);
  if (yuan < 0 || yuan > 2) throw new Error('三元越界：距上元符头 ' + elapsed + ' 日');

  const config = JIEQI_JUSHU[cycle.节气];
  if (!config) throw new Error('未知节气：' + cycle.节气);

  let chaoJie: '正授' | '超神' | '接气';
  if (cycle.日差 === 0) chaoJie = '正授';
  else if (cycle.日差 > 0) chaoJie = '超神';
  else chaoJie = '接气';

  return {
    method: 'futou',
    jieQi: cycle.节气,
    yuan,
    yuanName: YUAN_NAMES[yuan],
    isYang: config.yang,
    yinYang: config.yang ? '阳' : '阴',
    gameNumber: config.ju[yuan],
    daysSinceJieQi: null,
    shangYuanFuTou: ganzhiOfDayNumber(cycle.符头日),
    fuTou: ganzhiOfDayNumber(cycle.符头日 + yuan * 5),
    chaoJie,
    chaoJieDays: Math.abs(cycle.日差),
    leap: cycle.闰局,
  };
}

// --------------------------------------------------------------------------
// 组合入口
// --------------------------------------------------------------------------

export interface QimenOptions {
  /** 定局法；默认拆补法 */
  readonly juMethod?: JuMethod;
  /** 夜子时流派（23:00-24:00 日柱归属）；默认次日 */
  readonly lateZiSchool?: LateZiSchool;
  readonly deltaT?: DeltaTOptions;
}

export interface QimenResult {
  readonly utcMs: number;
  /** 北京墙钟 */
  readonly wallClock: {
    readonly year: number;
    readonly month: number;
    readonly day: number;
    readonly hour: number;
    readonly minute: number;
  };
  /** 四柱 */
  readonly pillars: {
    readonly year: string;
    readonly month: string;
    readonly day: string;
    readonly hour: string;
  };
  readonly ju: QimenJu;
  readonly chart: QimenChart;
  readonly deltaT: DeltaTResult;
  readonly conventions: Readonly<Record<string, unknown>>;
  readonly notes: readonly string[];
}

/**
 * 由公历时刻排局：定局（拆补法 / 符头法）后依四柱排盘。
 *
 * 输入时刻以 UTC+8 墙上时钟解读；四柱经本引擎干支模块推得（年柱立春为界、月柱以节为界、
 * 日柱与时刻按所选夜子时派）。定局与排盘都不做任何吉凶判断。
 */
export function qimenFromSolar(utcMs: number, options: QimenOptions = {}): QimenResult {
  const juMethod: JuMethod = options.juMethod ?? 'chaibu';
  const lateZiSchool: LateZiSchool = options.lateZiSchool ?? 'next-day';
  const dtOpts = options.deltaT ?? {};

  // 四柱：以 UTC+8 墙上时钟为基准，不做真太阳时/夏令时校正（与盘面基准一致）
  const bz = bazi(utcMs, 120, {
    timeBase: 'beijing',
    yearBoundary: 'lichun',
    dayBoundary: lateZiSchool === 'next-day' ? 'zi-hour' : 'midnight',
    lateZiStem: lateZiSchool === 'next-day' ? 'next-day' : 'same-day',
    deltaT: dtOpts,
  });
  const pillars = {
    year: bz.year.stem + bz.year.branch,
    month: bz.month.stem + bz.month.branch,
    day: bz.day.stem + bz.day.branch,
    hour: bz.hour.stem + bz.hour.branch,
  };

  const ju = juMethod === 'futou' ? calculateJuByFutou(utcMs, dtOpts) : calculateJuByChaibu(utcMs, dtOpts);
  const chart = qimenChart({
    yearPillar: pillars.year,
    monthPillar: pillars.month,
    dayPillar: pillars.day,
    hourPillar: pillars.hour,
    gameNumber: ju.gameNumber,
    isYang: ju.isYang,
  });

  const wallMs = utcMs + BEIJING_OFFSET_MS;
  const wd = new Date(wallMs);

  const notes: string[] = [];
  if (!bz.deltaT.reliable) {
    notes.push('ΔT 来自外推（' + bz.deltaT.source + '），节气交接时刻不确定；三元与局数仅供文化参考。');
  }
  if (chart.zhiFuInCenter) notes.push('值符入中：时干（甲遁后）落中宫，值符寄坤二宫。');
  if (chart.zhiShiInCenter) notes.push('值使入中：值使门飞抵中宫，按「中五合于坤二」寄坤二宫。');

  return {
    utcMs,
    wallClock: {
      year: wd.getUTCFullYear(),
      month: wd.getUTCMonth() + 1,
      day: wd.getUTCDate(),
      hour: wd.getUTCHours(),
      minute: wd.getUTCMinutes(),
    },
    pillars,
    ju,
    chart,
    deltaT: bz.deltaT,
    conventions: {
      system: '奇门遁甲·排局',
      juMethod: juMethod === 'futou' ? '符头法（超神接气置闰）' : '拆补法',
      lateZiSchool: lateZiSchool === 'next-day' ? '夜子时归次日' : '夜子时归当日',
      timeBasis: 'UTC+8 墙上时钟；未做夏令时校正',
      trueSolarCorrected: false,
      calendarBasis: '定气（视太阳黄经），时宪曆 1645 年起行用',
      yearBoundary: '立春',
      monthBoundary: '节（视黄经 ≡15° mod 30°）',
      zhongGongRule: '中宫无门无方位，落中宫者寄坤二宫',
      scope: '只做排局（定局与五层盘）；不做格局吉凶、不做旺相休囚、不做改运建议',
    },
    notes,
  };
}

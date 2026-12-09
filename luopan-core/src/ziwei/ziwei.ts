/**
 * 紫微斗数：安星排盘。
 *
 * 本模块只做排盘计算（宫位、宫干、命身宫、五行局、十四主星、十四辅星、三十八杂曜
 * 与四化亮度、命主身主，以及大限/小限的虚岁区间），不做任何吉凶判断、格局推断，
 * 也不做流年运势、格局或大限吉凶的解读。
 *
 * 口径：
 *   yearBoundary  年干支换年口径：chunjie（正月初一，紫微主流）| lichun（立春）
 *   fixLeap       闰月修正：闰月前 15 天按当月算，第 16 天起按下月算
 *   晚子时        23:00-24:00 属次日（时支归子时初），换算在 wrapper 内完成
 *
 * 算法出处（公开通行准则，与 iztro 2.6.5 逐盘对拍，见 scripts/gate-ziwei.mjs）：
 *   定寅首（五虎遁） 甲己丙寅、乙庚戊寅、丙辛庚寅、丁壬壬寅、戊癸甲寅
 *   安命身宫         寅起正月，顺至生月；逆数生时为命宫，顺数生时为身宫
 *   定五行局         纳音取数「甲乙丙丁一到五，子丑午未一来数」，干支相加超五减五
 *   起紫微           六五四三二，局数除日数，商数宫前走；天府与紫微相对（寅申同宫）
 *   安十四主星       紫微逆去天机星，隔一太阳武曲辰，连接天同空二宫，廉贞居处方是真；
 *                   天府顺行有太阴，贪狼而后巨门临，随来天相天梁继，七杀空三是破军
 *   四化             十天干四化表（禄权科忌）
 *   命主身主         命主以命宫地支定，身主以生年支定
 *   辅星杂曜         左辅右弼（月）、文昌文曲（时）、天魁天钺（年干）、禄存羊陀天马（年干支）、
 *                   火铃（年支+时）、空劫（时）、红鸾天喜（年支）、三台八座恩光天贵（日）等，
 *                   口径为「非中州派」通行版；安星只依赖年干支/农历月日/时辰/命身宫，无需性别
 *   大限             命宫起，阳男阴女顺行、阴男阳女逆行；每宫十年，起运岁数即五行局数
 *   小限             以生年支定「1 岁」落宫（寅午戌起辰、申子辰起戌、巳酉丑起未、亥卯未起丑），
 *                   男顺女逆逐年移一宫；上两项均只排「虚岁区间」，不含流曜与吉凶
 *
 * 宫位索引以「寅宫」为 0，顺时针至丑宫为 11，与紫微斗数惯例一致。
 *
 * 未闭合（v1 范围外，见 docs/luopan/20261208-01 与 README）：
 *   流年流曜、来因宫、大限星曜未实现（大限/小限的虚岁区间需性别参数，缺省不计算）。
 */

import { STEMS, BRANCHES, ganzhiIndex60OfYear } from '../cal/ganzhi.ts';
import {
  beijingDateOfJdUtc,
  civilDateOfDayNumber,
  dayNumberOfJdUtc,
  lunarDateFromDayNumber,
  lunarDateFromUtc,
  type LunarDate,
  type LunarOptions,
} from '../cal/lunar.ts';
import { utcMsToJd, type DeltaTOptions } from '../astro/time.ts';
import { solarTermsForYear } from '../astro/solar-terms.ts';

// --------------------------------------------------------------------------
// 常量表
// --------------------------------------------------------------------------

/** 十二宫名，下标 = 距命宫的顺行偏移（0 即命宫） */
export const ZIWEI_PALACE_NAMES = [
  '命宫', '父母', '福德', '田宅', '官禄', '仆役',
  '迁移', '疾厄', '财帛', '子女', '夫妻', '兄弟',
] as const;

/** 四化名，顺序为禄、权、科、忌 */
export const ZIWEI_MUTAGEN = ['禄', '权', '科', '忌'] as const;

/** 五行局名与局数 */
export const ZIWEI_FIVE_ELEMENTS: Readonly<Record<string, number>> = {
  水二局: 2, 木三局: 3, 金四局: 4, 土五局: 5, 火六局: 6,
};

/** 十四主星 */
export const ZIWEI_MAJOR_STARS = [
  '紫微', '天机', '太阳', '武曲', '天同', '廉贞',
  '天府', '太阴', '贪狼', '巨门', '天相', '天梁', '七杀', '破军',
] as const;

/** 十天干四化表：顺序为禄、权、科、忌 */
export const ZIWEI_MUTAGEN_BY_STEM: Readonly<Record<string, readonly string[]>> = {
  甲: ['廉贞', '破军', '武曲', '太阳'],
  乙: ['天机', '天梁', '紫微', '太阴'],
  丙: ['天同', '天机', '文昌', '廉贞'],
  丁: ['太阴', '天同', '天机', '巨门'],
  戊: ['贪狼', '太阴', '右弼', '天机'],
  己: ['武曲', '贪狼', '天梁', '文曲'],
  庚: ['太阳', '武曲', '太阴', '天同'],
  辛: ['巨门', '太阳', '文曲', '文昌'],
  壬: ['天梁', '紫微', '左辅', '武曲'],
  癸: ['破军', '巨门', '太阴', '贪狼'],
};

/** 主星亮度表，按宫位索引（0 = 寅）排列 */
export const ZIWEI_BRIGHTNESS: Readonly<Record<string, readonly string[]>> = {
  紫微: ['旺', '旺', '得', '旺', '庙', '庙', '旺', '旺', '得', '旺', '平', '庙'],
  天机: ['得', '旺', '利', '平', '庙', '陷', '得', '旺', '利', '平', '庙', '陷'],
  太阳: ['旺', '庙', '旺', '旺', '旺', '得', '得', '平', '不', '陷', '陷', '不'],
  武曲: ['得', '利', '庙', '平', '旺', '庙', '得', '利', '庙', '平', '旺', '庙'],
  天同: ['利', '平', '平', '庙', '陷', '不', '旺', '平', '平', '庙', '旺', '不'],
  廉贞: ['庙', '平', '利', '陷', '平', '利', '庙', '平', '利', '陷', '平', '利'],
  天府: ['庙', '得', '庙', '得', '旺', '庙', '得', '旺', '庙', '得', '庙', '庙'],
  太阴: ['旺', '陷', '陷', '陷', '不', '不', '利', '旺', '旺', '庙', '庙', '庙'],
  贪狼: ['平', '利', '庙', '陷', '旺', '庙', '平', '利', '庙', '陷', '旺', '庙'],
  巨门: ['庙', '庙', '陷', '旺', '旺', '不', '庙', '庙', '陷', '旺', '旺', '不'],
  天相: ['庙', '陷', '得', '得', '庙', '得', '庙', '陷', '得', '得', '庙', '庙'],
  天梁: ['庙', '庙', '庙', '陷', '庙', '旺', '陷', '得', '庙', '陷', '庙', '旺'],
  七杀: ['庙', '旺', '庙', '平', '旺', '庙', '庙', '旺', '庙', '平', '旺', '庙'],
  破军: ['得', '陷', '旺', '平', '庙', '旺', '得', '陷', '旺', '平', '庙', '旺'],
};

/** 命主：以命宫地支定（下标 0 = 子） */
export const ZIWEI_SOUL_BY_BRANCH = [
  '贪狼', '巨门', '禄存', '文曲', '廉贞', '武曲',
  '破军', '武曲', '廉贞', '文曲', '禄存', '巨门',
] as const;

/** 身主：以生年支定（下标 0 = 子） */
export const ZIWEI_BODY_BY_BRANCH = [
  '火星', '天相', '天梁', '天同', '文昌', '天机',
  '火星', '天相', '天梁', '天同', '文昌', '天机',
] as const;

/** 辅星亮度表（仅此六星有亮度），按宫位索引（0 = 寅）排列 */
export const ZIWEI_MINOR_BRIGHTNESS: Readonly<Record<string, readonly string[]>> = {
  文昌: ['陷', '利', '得', '庙', '陷', '利', '得', '庙', '陷', '利', '得', '庙'],
  文曲: ['平', '旺', '得', '庙', '陷', '旺', '得', '庙', '陷', '旺', '得', '庙'],
  火星: ['庙', '利', '陷', '得', '庙', '利', '陷', '得', '庙', '利', '陷', '得'],
  铃星: ['庙', '利', '陷', '得', '庙', '利', '陷', '得', '庙', '利', '陷', '得'],
  擎羊: ['', '陷', '庙', '', '陷', '庙', '', '陷', '庙', '', '陷', '庙'],
  陀罗: ['陷', '', '庙', '陷', '', '庙', '陷', '', '庙', '陷', '', '庙'],
};

// —— 安星常数表（宫位索引 0 = 寅）——

/** 天魁天钺：依年干，[魁, 钺]（甲戊庚→丑未，乙己→子申，辛→午寅，丙丁→亥酉，壬癸→卯巳） */
const ZIWEI_KUI_YUE: readonly (readonly [number, number])[] = [
  [11, 5], [10, 6], [9, 7], [9, 7], [11, 5], [10, 6], [11, 5], [4, 0], [1, 3], [1, 3],
];

/** 禄存：依年干（甲寅乙卯丙戊巳丁己午庚申辛酉壬亥癸子） */
const ZIWEI_LUCUN: readonly number[] = [0, 1, 3, 4, 3, 4, 6, 7, 9, 10];

/** 天马：依年支三合，下标 = 年支 % 4（0 申子辰、1 巳酉丑、2 寅午戌、3 亥卯未） */
const ZIWEI_TIANMA: readonly number[] = [0, 9, 6, 3];

/** 火星铃星起子时位：依年支三合，[火, 铃] 基准（再加时辰索引） */
const ZIWEI_HUO_LING: readonly (readonly [number, number])[] = [
  [0, 8], [1, 8], [11, 1], [7, 8],
];

/** 华盖咸池：依年支三合，[华盖, 咸池] */
const ZIWEI_HUAGAI_XIANCHI: readonly (readonly [number, number])[] = [
  [2, 7], [11, 4], [8, 1], [5, 10],
];

/** 孤辰寡宿：依年支四季，下标 = floor(((年支 + 1) % 12) / 3)（0 亥子丑…3 申酉戌） */
const ZIWEI_GUCHEN_GUASU: readonly (readonly [number, number])[] = [
  [0, 8], [3, 11], [6, 2], [9, 5],
];

/** 蜚廉：依年支（子丑寅→申酉戌，卯辰巳→巳午未，午未申→寅卯辰，酉戌亥→亥子丑） */
const ZIWEI_FEILIAN: readonly number[] = [6, 7, 8, 3, 4, 5, 0, 1, 2, 9, 10, 11];

/** 年解：依年支（戌上起子逆数） */
const ZIWEI_NIANJIE: readonly number[] = [8, 7, 6, 5, 4, 3, 2, 1, 0, 11, 10, 9];

/** 破碎：依年支（子午卯酉→巳，寅申巳亥→酉，辰戌丑未→丑） */
const ZIWEI_POSUI: readonly number[] = [3, 11, 7];

/** 天厨：依年干（甲丁巳、乙戊辛午、丙子、己申、庚寅、壬酉、癸亥） */
const ZIWEI_TIANCHU: readonly number[] = [3, 4, 10, 3, 4, 6, 0, 4, 7, 9];

/** 天官：依年干 */
const ZIWEI_TIANGUAN: readonly number[] = [5, 2, 3, 0, 1, 7, 9, 7, 8, 4];

/** 天福：依年干 */
const ZIWEI_TIANFU_ADJ: readonly number[] = [7, 6, 10, 9, 1, 0, 4, 3, 4, 3];

/** 截路：依年干（甲己申酉、乙庚午未、丙辛辰巳、丁壬寅卯、戊癸子丑） */
const ZIWEI_JIELU: readonly number[] = [6, 4, 2, 0, 10];

/** 空亡：依年干（取截路对宫） */
const ZIWEI_KONGWANG: readonly number[] = [7, 5, 3, 1, 11];

/** 月解（解神）：依生月（正二申、三四戌、五六子、七八寅、九十辰、冬午） */
const ZIWEI_YUEJIE: readonly number[] = [6, 8, 10, 0, 2, 4];

/** 阴煞：依生月（正七月寅、二八子、三九戌、四十申、五十一午、六十二辰） */
const ZIWEI_YINSHA: readonly number[] = [0, 10, 8, 6, 4, 2];

/** 天月：依生月（一犬二蛇三龙，四虎五羊六兔，七猪八羊九虎，十马冬犬腊寅） */
const ZIWEI_TIANYUE: readonly number[] = [8, 3, 2, 0, 5, 1, 9, 5, 0, 4, 8, 0];

/** 天巫：依生月（正五九巳、二六十申、三七十一寅、四八十二亥） */
const ZIWEI_TIANWU: readonly number[] = [3, 6, 0, 9];

/** 小限起宫：以生年支定「1 岁」落宫（宫位索引 0 = 寅）。寅午戌起辰、申子辰起戌、巳酉丑起未、亥卯未起丑 */
const ZIWEI_AGE_START: readonly number[] = [8, 5, 2, 11, 8, 5, 2, 11, 8, 5, 2, 11];

// --------------------------------------------------------------------------

export type ZiweiYearBoundary = 'chunjie' | 'lichun';

export const DEFAULT_ZIWEI_YEAR_BOUNDARY: ZiweiYearBoundary = 'chunjie';

/** 性别：用于起大限（阳男阴女顺行、阴男阳女逆行）与定小限顺逆 */
export type ZiweiGender = 'male' | 'female';

/** 紫微斗数排盘的直接输入（年干支与农历日期均需调用方给定） */
export interface ZiweiInput {
  /** 年干索引 0-9（甲-癸） */
  readonly yearStemIndex: number;
  /** 年支索引 0-11（子-亥） */
  readonly yearBranchIndex: number;
  /** 农历月号 1-12 */
  readonly lunarMonth: number;
  /** 农历日 1-30 */
  readonly lunarDay: number;
  readonly isLeapMonth: boolean;
  /** 时辰索引 0-11：0 早子 … 11 亥（晚子时须在调用方换算为次日、时索引 0） */
  readonly timeIndex: number;
  /** 性别：用于起大限、小限；缺省则不计算大限与小限 */
  readonly gender?: ZiweiGender;
}

export interface ZiweiOptions {
  /** 闰月修正：闰月前 15 天按当月算，第 16 天起按下月算。默认 true */
  readonly fixLeap?: boolean;
  /** 年干支换年口径，仅用于回显（年干支已由输入给定）。默认 chunjie */
  readonly yearBoundary?: ZiweiYearBoundary;
}

export interface ZiweiStar {
  readonly name: string;
  readonly brightness: string;
  /** 四化：禄 / 权 / 科 / 忌；无四化为 null */
  readonly mutagen: string | null;
}

/** 大限：本宫所辖的十年虚岁区间与干支（宫位事实，不含吉凶与流曜） */
export interface ZiweiDecadal {
  /** 虚岁区间 [起, 止]，连续十年 */
  readonly range: readonly [number, number];
  /** 大限天干（与本宫宫干一致） */
  readonly heavenlyStem: string;
  /** 大限地支（与本宫地支一致） */
  readonly earthlyBranch: string;
}

export interface ZiweiPalace {
  /** 宫位索引：0 = 寅，顺时针至 11 = 丑 */
  readonly index: number;
  readonly name: string;
  readonly heavenlyStem: string;
  readonly earthlyBranch: string;
  readonly heavenlyStemIndex: number;
  readonly earthlyBranchIndex: number;
  readonly isSoulPalace: boolean;
  readonly isBodyPalace: boolean;
  /** 主星（紫微、天府两系），按紫微系在前、天府系在后 */
  readonly majorStars: readonly ZiweiStar[];
  /** 辅星（六吉六煞、禄存羊陀天马、火铃空劫），按安星口诀顺序 */
  readonly minorStars: readonly ZiweiStar[];
  /** 杂曜（红鸾天喜、三台八座、华盖咸池、孤辰寡宿…），按安星口诀顺序 */
  readonly adjectiveStars: readonly ZiweiStar[];
  /** 大限：本宫所辖虚岁区间与干支；未提供性别时为 null */
  readonly decadal: ZiweiDecadal | null;
  /** 小限：落在本宫的虚岁列表（每 12 岁一轮，共 10 个）；未提供性别时为空数组 */
  readonly yearlyAges: readonly number[];
}

export interface ZiweiConventions {
  readonly yearBoundary: ZiweiYearBoundary;
  readonly yearStem: string;
  readonly yearBranch: string;
  readonly fixLeap: boolean;
  /** 晚子时换算口径：23:00-24:00 归次日 */
  readonly lateZiRule: 'next-day';
}

export interface ZiweiChart {
  /** 命宫索引（0 = 寅） */
  readonly soulIndex: number;
  /** 身宫索引（0 = 寅） */
  readonly bodyIndex: number;
  readonly heavenlyStemOfSoul: string;
  readonly earthlyBranchOfSoul: string;
  readonly fiveElementsClass: { readonly name: string; readonly value: number };
  /** 命主（以命宫地支定） */
  readonly soul: string;
  /** 身主（以生年支定） */
  readonly body: string;
  readonly palaces: readonly ZiweiPalace[];
  readonly conventions: ZiweiConventions;
  readonly notes: readonly string[];
}

/** 盘面术语解释条目：术语、一句话释义、算法/口径出处 */
export interface ZiweiGlossaryEntry {
  readonly term: string;
  readonly brief: string;
  readonly how: string;
}

/**
 * 紫微盘面术语速查（引擎侧口径），供界面「点开看怎么算」展示。
 * 只解释排盘的算法与口径，不含任何吉凶、格局或运势论断。
 */
export const ZIWEI_GLOSSARY: readonly ZiweiGlossaryEntry[] = [
  {
    term: '命宫 / 身宫',
    brief: '命宫是十二宫的起点，命主自身所在；身宫表后天所重。',
    how: '由寅宫起正月顺数至生月，再自生月宫起子时逆数至生时定命宫；同一起点顺数至生时定身宫。',
  },
  {
    term: '五行局',
    brief: '水二局 / 木三局 / 金四局 / 土五局 / 火六局，决定起紫微与起运虚岁。',
    how: '以命宫干支纳音定局；局数即大限起运的最小虚岁（如木三局自 3 岁起）。',
  },
  {
    term: '命主 / 身主',
    brief: '命主以命宫地支定，身主以生年地支定。',
    how: '命主随命宫地支固定配对（如子命贪狼），身主随生年支固定配对（如子年火星）。',
  },
  {
    term: '十四主星',
    brief: '紫微、天机、太阳、武曲、天同、廉贞、天府、太阴、贪狼、巨门、天相、天梁、七杀、破军。',
    how: '由五行局与农历生日起紫微，紫微系逆行安六星；天府与紫微相对，天府系顺行安八星。',
  },
  {
    term: '十四辅星',
    brief: '左辅右弼、文昌文曲、天魁天钺、禄存擎羊陀罗天马、火星铃星、地空地劫。',
    how: '依农历月 / 时辰 / 生年干支 / 生年支差异安放，与性别无关。',
  },
  {
    term: '杂曜',
    brief: '红鸾天喜、三台八座、恩光天贵、龙池凤阁、华盖咸池、孤辰寡宿等三十八颗。',
    how: '依生年干支、农历月日、时辰与命身宫安放，取「非中州派」通行版。',
  },
  {
    term: '四化（禄权科忌）',
    brief: '星曜所带的禄 / 权 / 科 / 忌标记。',
    how: '由生年天干查十天干四化表确定哪几颗星带化。',
  },
  {
    term: '亮度（庙旺得利平陷）',
    brief: '星曜在各宫的光度等级，与吉凶无关。',
    how: '按星曜与所在宫位索引查亮度表。',
  },
  {
    term: '大限',
    brief: '每宫所辖的十年虚岁区间。',
    how: '自命宫起每宫十年，起运虚岁＝五行局数；阳男阴女顺行、阴男阳女逆行。',
  },
  {
    term: '小限',
    brief: '逐年移动的虚岁落宫。',
    how: '以生年支定 1 岁落宫（寅午戌起辰、申子辰起戌、巳酉丑起未、亥卯未起丑），男顺女逆逐年移一宫。',
  },
  {
    term: '晚子时',
    brief: '23:00–24:00 出生按次日、时支归子。',
    how: '日期进一天后以「子时」起盘，避免与早子时重复计入同日。',
  },
  {
    term: '闰月修正',
    brief: '闰月安宫是否按下月折算。',
    how: '开启时：闰月前 15 天按当月、第 16 天起按下月；关闭则整月按原月号。',
  },
  {
    term: '换年口径',
    brief: '年干支以哪一天换年。',
    how: '春节换年按正月初一；立春换年按立春时刻。',
  },
];

// --------------------------------------------------------------------------
// 基础运算
// --------------------------------------------------------------------------

/** 把索引锁进 [0, max)：负数向上循环，超界向下循环 */
function fixIndex(index: number, max = 12): number {
  return ((index % max) + max) % max;
}

/** 地支索引 -> 宫位索引（寅宫为 0） */
function branchToPalaceIndex(branchIndex: number): number {
  return fixIndex(branchIndex - 2);
}

/** 宫位索引 -> 地支索引 */
function palaceToBranchIndex(palaceIndex: number): number {
  return fixIndex(palaceIndex + 2);
}

/**
 * 定寅首（五虎遁）：由年干索引得寅宫天干索引。
 * 甲己丙寅、乙庚戊寅、丙辛庚寅、丁壬壬寅、戊癸甲寅。
 */
function tigerRuleStemIndex(yearStemIndex: number): number {
  return ((fixIndex(yearStemIndex, 10) % 5) * 2 + 2) % 10;
}

/** 定五行局（纳音取数）：由命宫干支得五行局名 */
function fiveElementsClassOf(heavenlyStemIndex: number, earthlyBranchIndex: number): string {
  const table = ['木三局', '金四局', '水二局', '火六局', '土五局'];
  const stemNumber = Math.floor(fixIndex(heavenlyStemIndex, 10) / 2) + 1;
  const branchNumber = Math.floor(fixIndex(earthlyBranchIndex, 6) / 2) + 1;
  let index = stemNumber + branchNumber;
  while (index > 5) index -= 5;
  return table[index - 1];
}

/** 起紫微星诀：由农历日与局数得紫微、天府所在宫位索引 */
export function ziweiTianfuIndex(lunarDay: number, fiveElementsValue: number): { ziweiIndex: number; tianfuIndex: number } {
  let offset = 0;
  let quotient = 0;
  for (;;) {
    const divisor = lunarDay + offset;
    quotient = Math.floor(divisor / fiveElementsValue);
    if (divisor % fiveElementsValue === 0) break;
    offset++;
  }
  quotient %= 12;
  let ziweiIndex = quotient - 1;
  ziweiIndex += offset % 2 === 0 ? offset : -offset;
  ziweiIndex = fixIndex(ziweiIndex);
  return { ziweiIndex, tianfuIndex: fixIndex(12 - ziweiIndex) };
}

/** 紫微系（逆安）与天府系（顺安）的星名，空串表示该位不安星 */
const ZIWEI_GROUP = ['紫微', '天机', '', '太阳', '武曲', '天同', '', '', '廉贞'] as const;
const TIANFU_GROUP = ['天府', '太阴', '贪狼', '巨门', '天相', '天梁', '七杀', '', '', '', '破军'] as const;

/** 某主星在年干下的四化；不在四化表中则为 null */
function mutagenOf(starName: string, yearStem: string): string | null {
  const list = ZIWEI_MUTAGEN_BY_STEM[yearStem] ?? [];
  const i = list.indexOf(starName);
  return i < 0 ? null : ZIWEI_MUTAGEN[i];
}

/** 取某星在某宫的亮度；该星无亮度表时返回空串 */
function brightnessOf(starName: string, palaceIndex: number): string {
  const table = ZIWEI_BRIGHTNESS[starName] ?? ZIWEI_MINOR_BRIGHTNESS[starName];
  return table ? table[fixIndex(palaceIndex)] : '';
}

function makeStar(starName: string, palaceIndex: number, yearStem: string): ZiweiStar {
  return {
    name: starName,
    brightness: brightnessOf(starName, palaceIndex),
    mutagen: mutagenOf(starName, yearStem),
  };
}

/** 十四辅星的安星位（宫位索引） */
function minorStarPositions(ctx: {
  yearStemIndex: number;
  yearBranchIndex: number;
  monthIndex: number;
  timeIndex: number;
}): Array<{ name: string; index: number }> {
  const { yearStemIndex, yearBranchIndex, monthIndex, timeIndex } = ctx;
  const trigram = yearBranchIndex % 4;
  const lu = ZIWEI_LUCUN[yearStemIndex];
  const [kui, yue] = ZIWEI_KUI_YUE[yearStemIndex];
  const [huoBase, lingBase] = ZIWEI_HUO_LING[trigram];
  return [
    { name: '左辅', index: fixIndex(2 + monthIndex) },
    { name: '右弼', index: fixIndex(8 - monthIndex) },
    { name: '文昌', index: fixIndex(8 - timeIndex) },
    { name: '文曲', index: fixIndex(2 + timeIndex) },
    { name: '天魁', index: kui },
    { name: '天钺', index: yue },
    { name: '禄存', index: lu },
    { name: '天马', index: ZIWEI_TIANMA[trigram] },
    { name: '地空', index: fixIndex(9 - timeIndex) },
    { name: '地劫', index: fixIndex(9 + timeIndex) },
    { name: '火星', index: fixIndex(huoBase + timeIndex) },
    { name: '铃星', index: fixIndex(lingBase + timeIndex) },
    { name: '擎羊', index: fixIndex(lu + 1) },
    { name: '陀罗', index: fixIndex(lu - 1) },
  ];
}

/** 三十八杂曜的安星位（宫位索引），口径为「非中州派」通行版 */
function adjectiveStarPositions(ctx: {
  yearStemIndex: number;
  yearBranchIndex: number;
  monthIndex: number;
  timeIndex: number;
  lunarDay: number;
  soulIndex: number;
  bodyIndex: number;
}): Array<{ name: string; index: number }> {
  const { yearStemIndex: sc, yearBranchIndex: bc, monthIndex, timeIndex, lunarDay, soulIndex, bodyIndex } = ctx;
  const trigram = bc % 4;
  const seasonGroup = Math.floor(((bc + 1) % 12) / 3);
  const zuo = fixIndex(2 + monthIndex);
  const you = fixIndex(8 - monthIndex);
  const chang = fixIndex(8 - timeIndex);
  const qu = fixIndex(2 + timeIndex);
  const dayIndex = lunarDay - 1;
  const hongluan = fixIndex(1 - bc);
  const [huagai, xianchi] = ZIWEI_HUAGAI_XIANCHI[trigram];
  const [guchen, guasu] = ZIWEI_GUCHEN_GUASU[seasonGroup];
  // 旬空：先定旬空宫，再按生年支阴阳校准
  let xunkong = fixIndex(bc - 2 + 10 - sc);
  if (bc % 2 !== xunkong % 2) xunkong = fixIndex(xunkong + 1);
  return [
    { name: '红鸾', index: hongluan },
    { name: '天喜', index: fixIndex(hongluan + 6) },
    { name: '天姚', index: fixIndex(11 + monthIndex) },
    { name: '咸池', index: xianchi },
    { name: '解神', index: ZIWEI_YUEJIE[Math.floor(monthIndex / 2)] },
    { name: '三台', index: fixIndex(zuo + dayIndex) },
    { name: '八座', index: fixIndex(you - dayIndex) },
    { name: '恩光', index: fixIndex(((chang + dayIndex) % 12) - 1) },
    { name: '天贵', index: fixIndex(((qu + dayIndex) % 12) - 1) },
    { name: '龙池', index: fixIndex(2 + bc) },
    { name: '凤阁', index: fixIndex(8 - bc) },
    { name: '天才', index: fixIndex(soulIndex + bc) },
    { name: '天寿', index: fixIndex(bodyIndex + bc) },
    { name: '台辅', index: fixIndex(4 + timeIndex) },
    { name: '封诰', index: fixIndex(timeIndex) },
    { name: '天巫', index: ZIWEI_TIANWU[monthIndex % 4] },
    { name: '华盖', index: huagai },
    { name: '天官', index: ZIWEI_TIANGUAN[sc] },
    { name: '天福', index: ZIWEI_TIANFU_ADJ[sc] },
    { name: '天厨', index: ZIWEI_TIANCHU[sc] },
    { name: '天月', index: ZIWEI_TIANYUE[monthIndex] },
    { name: '天德', index: fixIndex(7 + bc) },
    { name: '月德', index: fixIndex(3 + bc) },
    { name: '天空', index: fixIndex(bc - 1) },
    { name: '旬空', index: xunkong },
    { name: '截路', index: ZIWEI_JIELU[sc % 5] },
    { name: '空亡', index: ZIWEI_KONGWANG[sc % 5] },
    { name: '孤辰', index: guchen },
    { name: '寡宿', index: guasu },
    { name: '蜚廉', index: ZIWEI_FEILIAN[bc] },
    { name: '破碎', index: ZIWEI_POSUI[bc % 3] },
    { name: '天刑', index: fixIndex(7 + monthIndex) },
    { name: '阴煞', index: ZIWEI_YINSHA[monthIndex % 6] },
    { name: '天哭', index: fixIndex(4 - bc) },
    { name: '天虚', index: fixIndex(4 + bc) },
    { name: '天使', index: fixIndex(7 + soulIndex) },
    { name: '天伤', index: fixIndex(5 + soulIndex) },
    { name: '年解', index: ZIWEI_NIANJIE[bc] },
  ];
}

// --------------------------------------------------------------------------
// 主函数
// --------------------------------------------------------------------------

/**
 * 紫微斗数排盘（安星）。纯函数：只依赖显式输入，不做日期换算，不选口径。
 */
export function ziweiChart(input: ZiweiInput, options: ZiweiOptions = {}): ZiweiChart {
  const fixLeap = options.fixLeap ?? true;
  const yearBoundary = options.yearBoundary ?? DEFAULT_ZIWEI_YEAR_BOUNDARY;

  const yearStemIndex = fixIndex(input.yearStemIndex, 10);
  const yearBranchIndex = fixIndex(input.yearBranchIndex, 12);
  const yearStem = STEMS[yearStemIndex];
  const timeIndex = fixIndex(input.timeIndex, 12);

  // 农历月索引：正月建寅（寅为宫位 0）；闰月后半月按下月算
  const needToAdd = input.isLeapMonth && fixLeap && input.lunarDay > 15;
  const monthIndex = fixIndex(input.lunarMonth - 1 + (needToAdd ? 1 : 0));

  // 命宫：顺至生月，逆数生时；身宫：顺至生月，顺数生时
  const soulIndex = fixIndex(monthIndex - timeIndex);
  const bodyIndex = fixIndex(monthIndex + timeIndex);

  // 五虎遁定寅宫天干，宫干自寅宫顺行
  const startStemIndex = tigerRuleStemIndex(yearStemIndex);
  const heavenlyStemOfSoulIndex = fixIndex(startStemIndex + soulIndex, 10);
  const heavenlyStemOfSoul = STEMS[heavenlyStemOfSoulIndex];
  const earthlyBranchOfSoulIndex = palaceToBranchIndex(soulIndex);
  const earthlyBranchOfSoul = BRANCHES[earthlyBranchOfSoulIndex];

  const fiveElementsName = fiveElementsClassOf(heavenlyStemOfSoulIndex, earthlyBranchOfSoulIndex);
  const fiveElementsValue = ZIWEI_FIVE_ELEMENTS[fiveElementsName];

  // 十四主星
  const { ziweiIndex, tianfuIndex } = ziweiTianfuIndex(input.lunarDay, fiveElementsValue);
  const starsByPalace: ZiweiStar[][] = Array.from({ length: 12 }, () => []);
  ZIWEI_GROUP.forEach((name, i) => {
    if (name !== '') starsByPalace[fixIndex(ziweiIndex - i)].push(makeStar(name, fixIndex(ziweiIndex - i), yearStem));
  });
  TIANFU_GROUP.forEach((name, i) => {
    if (name !== '') starsByPalace[fixIndex(tianfuIndex + i)].push(makeStar(name, fixIndex(tianfuIndex + i), yearStem));
  });

  // 十四辅星、三十八杂曜（只依赖年干支/农历月日/时辰/命身宫，无需性别）
  const minorByPalace: ZiweiStar[][] = Array.from({ length: 12 }, () => []);
  for (const p of minorStarPositions({ yearStemIndex, yearBranchIndex, monthIndex, timeIndex })) {
    minorByPalace[p.index].push(makeStar(p.name, p.index, yearStem));
  }
  const adjectiveByPalace: ZiweiStar[][] = Array.from({ length: 12 }, () => []);
  for (const p of adjectiveStarPositions({
    yearStemIndex, yearBranchIndex, monthIndex, timeIndex,
    lunarDay: input.lunarDay, soulIndex, bodyIndex,
  })) {
    adjectiveByPalace[p.index].push({ name: p.name, brightness: '', mutagen: null });
  }

  const gender = input.gender;
  // 大限：命宫起，阳男阴女顺行、阴男阳女逆行；每宫十年，起运虚岁＝五行局数
  // 小限：以生年支定「1 岁」落宫，男顺女逆逐年移一宫
  const decadalByPalace: (ZiweiDecadal | null)[] = Array.from({ length: 12 }, () => null);
  const agesByPalace: number[][] = Array.from({ length: 12 }, () => []);
  if (gender !== undefined) {
    const yearBranchIsYang = yearBranchIndex % 2 === 0;
    const forward = (gender === 'male') === yearBranchIsYang;
    for (let i = 0; i < 12; i++) {
      const idx = forward ? fixIndex(soulIndex + i) : fixIndex(soulIndex - i);
      const start = fiveElementsValue + 10 * i;
      decadalByPalace[idx] = {
        range: [start, start + 9],
        heavenlyStem: STEMS[fixIndex(startStemIndex + idx, 10)],
        earthlyBranch: BRANCHES[palaceToBranchIndex(idx)],
      };
    }
    const ageStart = ZIWEI_AGE_START[yearBranchIndex];
    for (let i = 0; i < 12; i++) {
      const idx = gender === 'male' ? fixIndex(ageStart + i) : fixIndex(ageStart - i);
      const ages: number[] = [];
      for (let j = 0; j < 10; j++) ages.push(12 * j + i + 1);
      agesByPalace[idx] = ages;
    }
  }

  const palaces: ZiweiPalace[] = [];
  for (let i = 0; i < 12; i++) {
    const stemIndex = fixIndex(startStemIndex + i, 10);
    const branchIdx = palaceToBranchIndex(i);
    palaces.push({
      index: i,
      name: ZIWEI_PALACE_NAMES[fixIndex(i - soulIndex)],
      heavenlyStem: STEMS[stemIndex],
      earthlyBranch: BRANCHES[branchIdx],
      heavenlyStemIndex: stemIndex,
      earthlyBranchIndex: branchIdx,
      isSoulPalace: i === soulIndex,
      isBodyPalace: i === bodyIndex,
      majorStars: starsByPalace[i],
      minorStars: minorByPalace[i],
      adjectiveStars: adjectiveByPalace[i],
      decadal: decadalByPalace[i],
      yearlyAges: agesByPalace[i],
    });
  }

  const notes: string[] = [];
  if (input.isLeapMonth && !fixLeap) {
    notes.push('闰月未修正：本月按原月号安宫，前半月「按下月算」的流派差异不体现。');
  }

  return {
    soulIndex,
    bodyIndex,
    heavenlyStemOfSoul,
    earthlyBranchOfSoul,
    fiveElementsClass: { name: fiveElementsName, value: fiveElementsValue },
    soul: ZIWEI_SOUL_BY_BRANCH[earthlyBranchOfSoulIndex],
    body: ZIWEI_BODY_BY_BRANCH[yearBranchIndex],
    palaces,
    conventions: {
      yearBoundary,
      yearStem,
      yearBranch: BRANCHES[yearBranchIndex],
      fixLeap,
      lateZiRule: 'next-day',
    },
    notes,
  };
}

// --------------------------------------------------------------------------
// 公历时刻入口：先算农历日期与年干支，再排盘
// --------------------------------------------------------------------------

export interface ZiweiFromSolarOptions {
  readonly fixLeap?: boolean;
  readonly yearBoundary?: ZiweiYearBoundary;
  /** 性别：用于起大限、小限；缺省则不计算大限与小限 */
  readonly gender?: ZiweiGender;
  /** 农历口径（日界时钟、中气归属等），透传给 cal/lunar.ts */
  readonly lunar?: Omit<LunarOptions, 'deltaT'>;
  readonly deltaT?: DeltaTOptions;
}

export interface ZiweiFromSolarResult extends ZiweiChart {
  readonly utcMs: number;
  readonly beijingDate: { readonly year: number; readonly month: number; readonly day: number };
  readonly lunar: {
    readonly lunarYear: number;
    readonly monthNumber: number;
    readonly lunarDay: number;
    readonly isLeapMonth: boolean;
  };
  /** 归一化后的时辰索引 0-11（晚子时已并入次日、时索引 0） */
  readonly timeIndex: number;
  /** 原始钟点折算出的时辰索引 0-12（12 = 晚子时） */
  readonly rawTimeIndex: number;
}

const BEIJING_OFFSET_MS = 8 * 3600 * 1000;

/** 北京墙钟小时数（0-23） */
function beijingHour(utcMs: number): number {
  return new Date(utcMs + BEIJING_OFFSET_MS).getUTCHours();
}

/** 钟点 -> 时辰索引：0 早子、1 丑 … 11 亥、12 晚子 */
export function hourToTimeIndex(hour: number): number {
  if (hour === 0) return 0;
  if (hour === 23) return 12;
  return Math.floor((hour + 1) / 2);
}

/**
 * 由公历时刻排紫微斗数盘。
 *
 * 用北京墙钟定农历日期与时辰；23:00-24:00 属次日（晚子时），日期进一天后按子时处理。
 * 年干支按 yearBoundary 口径取自农历年（chunjie）或立春（lichun）。
 */
export function ziweiFromSolar(utcMs: number, options: ZiweiFromSolarOptions = {}): ZiweiFromSolarResult {
  const lunarOptions: LunarOptions = { ...(options.lunar ?? {}), deltaT: options.deltaT ?? {} };
  const jdUtc = utcMsToJd(utcMs);
  const dayNumber = dayNumberOfJdUtc(jdUtc, lunarOptions);
  const rawTimeIndex = hourToTimeIndex(beijingHour(utcMs));

  // 晚子时归次日：日期进一天，时辰索引归 0
  const effectiveDay = rawTimeIndex === 12 ? dayNumber + 1 : dayNumber;
  const lunar: LunarDate = rawTimeIndex === 12
    ? lunarDateFromDayNumber(effectiveDay, lunarOptions)
    : lunarDateFromUtc(utcMs, lunarOptions);
  const timeIndex = rawTimeIndex === 12 ? 0 : rawTimeIndex;

  const yearBoundary = options.yearBoundary ?? DEFAULT_ZIWEI_YEAR_BOUNDARY;
  let ganzhiYear: number;
  if (yearBoundary === 'chunjie') {
    ganzhiYear = lunar.lunarYear;
  } else {
    const civil = civilDateOfDayNumber(effectiveDay);
    const lichun = solarTermsForYear(civil.year).find((t) => t.name === '立春');
    if (lichun === undefined) throw new Error(`未能取到${civil.year}年立春`);
    ganzhiYear = utcMs < lichun.utcMs ? civil.year - 1 : civil.year;
  }
  const index60 = ganzhiIndex60OfYear(ganzhiYear);

  const chart = ziweiChart(
    {
      yearStemIndex: index60 % 10,
      yearBranchIndex: index60 % 12,
      lunarMonth: lunar.monthNumber,
      lunarDay: lunar.lunarDay,
      isLeapMonth: lunar.isLeapMonth,
      timeIndex,
      gender: options.gender,
    },
    { fixLeap: options.fixLeap, yearBoundary },
  );

  return {
    ...chart,
    utcMs,
    beijingDate: beijingDateOfJdUtc(jdUtc),
    lunar: {
      lunarYear: lunar.lunarYear,
      monthNumber: lunar.monthNumber,
      lunarDay: lunar.lunarDay,
      isLeapMonth: lunar.isLeapMonth,
    },
    timeIndex,
    rawTimeIndex,
  };
}

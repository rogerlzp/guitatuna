/**
 * 八宅排盘：命卦 / 宅卦与游年九星（只排盘，不做吉凶评断）。
 *
 * 定位：把八宅体系里**可机械核对的那一半**实现出来 —— 命卦怎么算、
 * 宅卦怎么定、八宫各落哪一颗「游年九星」。这些是该体系内部确定的排盘事实。
 *
 * 硬边界：
 *   1. 只输出「某宫落某星」的排盘结果，**不输出任何吉凶、宜忌、布局建议**；
 *      「生气/绝命」等只是该体系的星名，本引擎不对其含义作评断。
 *   2. 「哪些星算吉」属该体系的解释，由调用方或术语说明页承担，不写进引擎数据。
 *
 * 口径：命卦用「年数字根」法（男 11 − 数字根、女 数字根 + 4，结果化到 1~9，
 * 洛书数 1 坎 2 坤 3 震 4 巽 6 乾 7 兑 8 艮 9 离，5 男寄坤、女寄艮），
 * 逐年男退女进，且 1984 男兑、1962 男坤、1993 男兑、2024 男震等锚点相符。
 * 出生年按**干支年**（以立春为界）：只有公历年时，立春前出生者应减 1。
 *
 * 本模块只做排盘，不做任何吉凶判断。
 */

import { EIGHT_PALACES, mountainOf, normalizeBearing, palaceOf } from '../compass/luopan.ts';

export type BazhaiGender = 'male' | 'female';

/** 游年九星名（按传统口诀字面，不对其吉凶含义作评断） */
export const YOU_NIAN_STARS = ['伏位', '生气', '天医', '延年', '祸害', '六煞', '五鬼', '绝命'] as const;
export type YouNianStar = (typeof YOU_NIAN_STARS)[number];

/**
 * 大游年歌。
 *
 * 每个「伏位卦」对应一串 7 个星名，依次落在「自伏位顺时针方向的下一宫」起、
 * 共 7 宫的其余七宫上；伏位宫本身为「伏位」。
 * 例如乾宅：坎—六煞、艮—天医、震—五鬼、巽—祸害、离—绝命、坤—延年、兑—生气。
 *
 * 口诀（《八宅明镜》《阳宅三要》等公有领域古籍通行本）：
 *   乾六天五祸绝延生，坎五天生延绝祸六，艮六绝祸生延天五，震延生祸绝五天六，
 *   巽天五六祸生绝延，离六五绝延祸生天，坤天延绝生祸五六，兑生祸延绝六五天。
 */
export const DAYOUNIAN_SONG: Record<string, readonly YouNianStar[]> = {
  乾: ['六煞', '天医', '五鬼', '祸害', '绝命', '延年', '生气'],
  坎: ['五鬼', '天医', '生气', '延年', '绝命', '祸害', '六煞'],
  艮: ['六煞', '绝命', '祸害', '生气', '延年', '天医', '五鬼'],
  震: ['延年', '生气', '祸害', '绝命', '五鬼', '天医', '六煞'],
  巽: ['天医', '五鬼', '六煞', '祸害', '生气', '绝命', '延年'],
  离: ['六煞', '五鬼', '绝命', '延年', '祸害', '生气', '天医'],
  坤: ['天医', '延年', '绝命', '生气', '祸害', '五鬼', '六煞'],
  兑: ['生气', '祸害', '延年', '绝命', '六煞', '五鬼', '天医'],
};

export const BAZHAI_CONVENTION =
  '大游年歌按公有领域古籍通行本；伏位宫起，其余七宫自伏位顺时针依次受星。' +
  '命卦按年数字根法，出生年取干支年（立春为界）；宅卦按坐山所属后天八卦宫。' +
  '引擎只排盘，不评断九星吉凶，也不给布局建议。';

/** 东四命/西四命（坎离震巽为东四，乾坤艮兑为西四） */
export const EAST_GROUP: readonly string[] = ['坎', '离', '震', '巽'];
export const WEST_GROUP: readonly string[] = ['乾', '坤', '艮', '兑'];

/** 洛书数 -> 卦名（5 为寄宫，另按性别处理） */
const LUOSHU_PALACE: Record<number, string> = {
  1: '坎', 2: '坤', 3: '震', 4: '巽', 6: '乾', 7: '兑', 8: '艮', 9: '离',
};

/** 某宫所属命组 */
export function palaceGroup(palaceName: string): 'east' | 'west' {
  if (EAST_GROUP.includes(palaceName)) return 'east';
  if (WEST_GROUP.includes(palaceName)) return 'west';
  throw new Error('palaceGroup: 未知的卦名 ' + palaceName);
}

/** 数字根（1~9）：年份各位数字相加直到一位；0 视作 9 */
export function digitalRoot(year: number): number {
  let n = Math.abs(Math.trunc(year));
  let s = 0;
  while (n > 0) {
    s += n % 10;
    n = Math.floor(n / 10);
  }
  while (s > 9) {
    let t = 0;
    while (s > 0) {
      t += s % 10;
      s = Math.floor(s / 10);
    }
    s = t;
  }
  return s === 0 ? 9 : s;
}

export interface MingGua {
  readonly gender: BazhaiGender;
  /** 出生年（干支年，以立春为界） */
  readonly birthYear: number;
  /** 洛书数 1~9 */
  readonly number: number;
  /** 命卦名 */
  readonly palace: string;
  readonly palaceIndex: number;
  /** 东四命 / 西四命 */
  readonly group: 'east' | 'west';
  /** 是否由「五黄寄宫」得来（男寄坤、女寄艮） */
  readonly viaFive: boolean;
}

/**
 * 命卦：出生年（干支年）+ 性别 -> 卦。
 *
 * 男：11 − 数字根；女：数字根 + 4；结果化到 1~9。
 * 得 5 者男寄坤、女寄艮。
 */
export function mingGua(birthYear: number, gender: BazhaiGender): MingGua {
  const dr = digitalRoot(birthYear);
  const raw = gender === 'male' ? 11 - dr : dr + 4;
  const number = ((raw - 1) % 9 + 9) % 9 + 1;
  const viaFive = number === 5;
  const palace = viaFive ? (gender === 'male' ? '坤' : '艮') : LUOSHU_PALACE[number];
  const palaceIndex = EIGHT_PALACES.indexOf(palace);
  return { gender, birthYear, number, palace, palaceIndex, group: palaceGroup(palace), viaFive };
}

/** 八宫之一的游年星归属 */
export interface YouNianEntry {
  readonly palace: string;
  readonly palaceIndex: number;
  /** 该宫中心真北方位（度） */
  readonly bearingDeg: number;
  readonly star: YouNianStar;
}

/**
 * 以某卦为伏位，排出八宫游年九星。
 *
 * @param fuweiPalace 伏位卦名（八宅的宅卦或命卦）
 */
export function youNianOf(fuweiPalace: string): readonly YouNianEntry[] {
  const fuweiIndex = EIGHT_PALACES.indexOf(fuweiPalace);
  if (fuweiIndex < 0) throw new Error('youNianOf: 未知的伏位卦 ' + fuweiPalace);
  const song = DAYOUNIAN_SONG[fuweiPalace];
  if (song === undefined) throw new Error('youNianOf: 大游年歌缺 ' + fuweiPalace);
  const out: YouNianEntry[] = [];
  for (let j = 0; j < 8; j++) {
    const idx = (fuweiIndex + j) % 8;
    const star: YouNianStar = j === 0 ? '伏位' : song[j - 1];
    out.push({ palace: EIGHT_PALACES[idx], palaceIndex: idx, bearingDeg: idx * 45, star });
  }
  return out;
}

export interface ZhaiGua {
  /** 坐山真北方位（度） */
  readonly sittingBearingDeg: number;
  /** 向首真北方位（度）= 坐山 + 180 */
  readonly facingBearingDeg: number;
  /** 坐山所属山名（二十四山） */
  readonly sittingMountain: string;
  /** 宅卦名（坐山所属后天八卦宫） */
  readonly palace: string;
  readonly palaceIndex: number;
  readonly group: 'east' | 'west';
}

/**
 * 宅卦：由坐山方位定（坐北朝南即坎宅）。
 *
 * 八宅以「坐山」定宅卦，坐山 = 向首 + 180°。
 */
export function zhaiGua(sittingBearingDeg: number): ZhaiGua {
  const sitting = normalizeBearing(sittingBearingDeg);
  const facing = normalizeBearing(sitting + 180);
  const p = palaceOf(sitting);
  return {
    sittingBearingDeg: sitting,
    facingBearingDeg: facing,
    sittingMountain: mountainOf(sitting).name,
    palace: p.name,
    palaceIndex: p.index,
    group: palaceGroup(p.name),
  };
}

export interface BazhaiReading {
  /** 宅卦（坐向决定） */
  readonly zhai: ZhaiGua;
  /** 宅卦的八宫游年 */
  readonly zhaiYouNian: readonly YouNianEntry[];
  /** 命卦；未提供出生年时为 null */
  readonly ming: MingGua | null;
  /** 命卦的八宫游年（以命卦为伏位）；无命卦时为 null */
  readonly mingYouNian: readonly YouNianEntry[] | null;
  readonly convention: string;
}

export interface BazhaiOptions {
  /** 出生年（干支年，立春为界）；缺省时不排命卦 */
  readonly birthYear?: number;
  readonly gender?: BazhaiGender;
}

/** 八宅排盘：坐山方位（+ 可选出生年与性别） -> 宅卦、命卦与游年九星 */
export function bazhaiReading(sittingBearingDeg: number, options: BazhaiOptions = {}): BazhaiReading {
  const zhai = zhaiGua(sittingBearingDeg);
  const zhaiYouNian = youNianOf(zhai.palace);
  let ming: MingGua | null = null;
  let mingYouNian: readonly YouNianEntry[] | null = null;
  if (options.birthYear !== undefined && options.gender !== undefined) {
    ming = mingGua(options.birthYear, options.gender);
    mingYouNian = youNianOf(ming.palace);
  }
  return { zhai, zhaiYouNian, ming, mingYouNian, convention: BAZHAI_CONVENTION };
}

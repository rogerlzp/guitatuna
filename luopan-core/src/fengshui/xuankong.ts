/**
 * 玄空飞星排盘（下卦法）：元运、洛书运盘、山星盘与向星盘。
 *
 * 定位：把玄空体系里**可机械核对的那一半**实现出来 —— 当运几运、九宫运星怎么飞、
 * 坐向的山星与向星怎么入中、顺飞还是逆飞。这些都是该体系内部确定的排盘事实。
 *
 * 硬边界：只输出「某宫某颗星」的排盘结果，**不输出旺衰、吉凶、宜忌与布局建议**。
 * 玄空的「山星管人丁、向星管财」等属该体系的解释，由术语页承担，不写进引擎数据。
 *
 * 口径（下卦，正向）：
 *   1. 元运：三元九运，上元一运起 1864 年，每运 20 年，循环（2024 起为九运）。
 *   2. 运盘：当运数入中宫，顺飞。飞泊路线 中→乾(西北)→兑(西)→艮(东北)→离(南)
 *      →坎(北)→坤(西南)→震(东)→巽(东南)。
 *   3. 山星盘：取运盘在「坐山宫」的运星数入中；该数本位卦（洛书）中、与坐山之
 *      三元龙（天/地/人元）同位的那一山，其阴阳决定顺飞（阳）或逆飞（阴）。
 *   4. 向星盘：同法，取运盘在「向首宫」的运星数入中。
 *
 * 不做：兼向替卦、五黄入中的顺逆裁定（五无本位卦，各家口径不一，引擎标为未定）。
 * 本模块只做排盘，不做任何吉凶判断。
 */

import { EIGHT_PALACES, mountainOf, normalizeBearing, palaceOf } from '../compass/luopan.ts';

/** 三元九运的起点：上元一运起于 1864 年 */
export const YUANYUN_START_YEAR = 1864;
/** 每运年数 */
export const YUANYUN_LENGTH_YEARS = 20;

/** 洛书九宫飞泊路线：中 → 乾 → 兑 → 艮 → 离 → 坎 → 坤 → 震 → 巽（顺时针第一步为乾） */
export const FLY_ORDER: readonly string[] = ['中', '乾', '兑', '艮', '离', '坎', '坤', '震', '巽'];

/** 洛书数 -> 宫卦名（元旦盘本位） */
export const LUOSHU_PALACE_NAME: Record<number, string> = {
  1: '坎', 2: '坤', 3: '震', 4: '巽', 5: '中', 6: '乾', 7: '兑', 8: '艮', 9: '离',
};

/** 元旦盘（地盘）：洛书本位，等于「五入中顺飞」所得 */
export const YUANDAN_PLATE: Record<string, number> = (() => {
  const out: Record<string, number> = {};
  for (let i = 0; i < FLY_ORDER.length; i++) out[FLY_ORDER[i]] = wrap9(5 + i);
  return out;
})();

export const XUANKONG_CONVENTION =
  '三元九运上元一运起 1864、每运 20 年；运盘当运数入中顺飞；山/向星取坐/向宫运星入中，' +
  '按其本位卦对应坐/向山三元龙的阴阳定顺逆；仅下卦（正向），不做替卦与五黄入中裁定；' +
  '只排盘，不评断旺衰吉凶。';

/** 三元龙（每卦三山：地元、天元、人元） */
export type SanYuanLong = '地元' | '天元' | '人元';

/** 二十四山按卦分组，顺序为 [地元, 天元, 人元] */
export const GUA_MOUNTAINS: Record<string, readonly [string, string, string]> = {
  坎: ['壬', '子', '癸'],
  艮: ['丑', '艮', '寅'],
  震: ['甲', '卯', '乙'],
  巽: ['辰', '巽', '巳'],
  离: ['丙', '午', '丁'],
  坤: ['未', '坤', '申'],
  兑: ['庚', '酉', '辛'],
  乾: ['戌', '乾', '亥'],
};

const FOUR_CARDINAL = ['坎', '震', '离', '兑'];

function wrap9(n: number): number {
  return (((n - 1) % 9) + 9) % 9 + 1;
}

/** 山名 -> 所属卦与三元龙 */
export function mountainLong(name: string): { gua: string; long: SanYuanLong } | null {
  for (const gua of Object.keys(GUA_MOUNTAINS)) {
    const idx = GUA_MOUNTAINS[gua].indexOf(name);
    if (idx >= 0) return { gua, long: idx === 0 ? '地元' : idx === 1 ? '天元' : '人元' };
  }
  return null;
}

/**
 * 三元龙的阴阳：四正卦（坎震离兑）地元阳、天元阴、人元阴；四维卦（乾坤艮巽）地元阴、天元阳、人元阳。
 * 返回 true 表示阳（顺飞），false 表示阴（逆飞）。
 */
export function dragonYinYang(gua: string, long: SanYuanLong): boolean {
  const cardinal = FOUR_CARDINAL.includes(gua);
  return long === '地元' ? cardinal : !cardinal;
}

/** 飞布一盘：中宫为 centerStar，按 FLY_ORDER 顺飞（forward=true）或逆飞 */
export function flyPlate(centerStar: number, forward: boolean): Record<string, number> {
  const out: Record<string, number> = {};
  for (let i = 0; i < FLY_ORDER.length; i++) {
    out[FLY_ORDER[i]] = wrap9(centerStar + (forward ? i : -i));
  }
  return out;
}

export interface YuanYun {
  /** 当运数 1~9 */
  readonly number: number;
  /** 自 1864 起的运序（可为 0 或负，表示 1864 之前） */
  readonly cycleIndex: number;
  readonly startYear: number;
  readonly endYear: number;
  readonly yuan: 'upper' | 'middle' | 'lower';
}

/** 由公历年求三元九运 */
export function yuanYunOfYear(year: number): YuanYun {
  const raw = Math.floor((year - YUANYUN_START_YEAR) / YUANYUN_LENGTH_YEARS) + 1;
  const number = wrap9(raw);
  const startYear = YUANYUN_START_YEAR + (raw - 1) * YUANYUN_LENGTH_YEARS;
  return {
    number,
    cycleIndex: raw,
    startYear,
    endYear: startYear + YUANYUN_LENGTH_YEARS - 1,
    yuan: number <= 3 ? 'upper' : number <= 6 ? 'middle' : 'lower',
  };
}

export interface XuanKongPalace {
  /** 宫名：'中' 或 后天八卦宫名 */
  readonly palace: string;
  /** 八宫序号 0~7；中宫为 -1 */
  readonly palaceIndex: number;
  /** 宫中心真北方位（度）；中宫为 null */
  readonly bearingDeg: number | null;
  readonly yunStar: number;
  readonly mountainStar: number | null;
  readonly waterStar: number | null;
}

export interface XuanKongChart {
  readonly year: number;
  readonly yun: YuanYun;
  readonly sittingBearingDeg: number;
  readonly facingBearingDeg: number;
  readonly sittingMountain: string;
  readonly facingMountain: string;
  readonly sittingPalace: string;
  readonly facingPalace: string;
  /** 运盘：宫名 -> 运星 */
  readonly yunPlate: Record<string, number>;
  /** 山星盘；五黄入中时无法判定，为 null */
  readonly mountainPlate: Record<string, number> | null;
  /** 向星盘；五黄入中时无法判定，为 null */
  readonly waterPlate: Record<string, number> | null;
  readonly mountainForward: boolean | null;
  readonly waterForward: boolean | null;
  readonly palaces: readonly XuanKongPalace[];
  readonly conventions: string;
  readonly notes: readonly string[];
}

interface StarPlateResult {
  readonly plate: Record<string, number> | null;
  readonly forward: boolean | null;
  readonly note: string | null;
}

function starPlateFrom(centerStar: number, mountainName: string): StarPlateResult {
  if (centerStar === 5) {
    return {
      plate: null,
      forward: null,
      note: '入中星为五黄：五无本位卦，顺逆依替卦/寄宫口径而定、各家不一，引擎不下判。',
    };
  }
  const info = mountainLong(mountainName);
  if (info === null) {
    return { plate: null, forward: null, note: '未知的坐/向山名：' + mountainName };
  }
  const forward = dragonYinYang(LUOSHU_PALACE_NAME[centerStar], info.long);
  return { plate: flyPlate(centerStar, forward), forward, note: null };
}

/**
 * 玄空飞星下卦排盘。
 *
 * @param sittingBearingDeg 坐山真北方位（度）
 * @param year 公历年（决定元运）
 */
export function xuanKongChart(sittingBearingDeg: number, year: number): XuanKongChart {
  const sitting = normalizeBearing(sittingBearingDeg);
  const facing = normalizeBearing(sitting + 180);
  const sittingMountain = mountainOf(sitting).name;
  const facingMountain = mountainOf(facing).name;
  const sittingPalace = palaceOf(sitting).name;
  const facingPalace = palaceOf(facing).name;

  const yun = yuanYunOfYear(year);
  const yunPlate = flyPlate(yun.number, true);

  const mountainRes = starPlateFrom(yunPlate[sittingPalace], sittingMountain);
  const waterRes = starPlateFrom(yunPlate[facingPalace], facingMountain);

  const notes: string[] = [];
  if (mountainRes.note !== null) notes.push('山星：' + mountainRes.note);
  if (waterRes.note !== null) notes.push('向星：' + waterRes.note);

  const palaces: XuanKongPalace[] = [
    {
      palace: '中',
      palaceIndex: -1,
      bearingDeg: null,
      yunStar: yunPlate['中'],
      mountainStar: mountainRes.plate ? mountainRes.plate['中'] : null,
      waterStar: waterRes.plate ? waterRes.plate['中'] : null,
    },
    ...EIGHT_PALACES.map((name, i): XuanKongPalace => ({
      palace: name,
      palaceIndex: i,
      bearingDeg: i * 45,
      yunStar: yunPlate[name],
      mountainStar: mountainRes.plate ? mountainRes.plate[name] : null,
      waterStar: waterRes.plate ? waterRes.plate[name] : null,
    })),
  ];

  return {
    year,
    yun,
    sittingBearingDeg: sitting,
    facingBearingDeg: facing,
    sittingMountain,
    facingMountain,
    sittingPalace,
    facingPalace,
    yunPlate,
    mountainPlate: mountainRes.plate,
    waterPlate: waterRes.plate,
    mountainForward: mountainRes.forward,
    waterForward: waterRes.forward,
    palaces,
    conventions: XUANKONG_CONVENTION,
    notes,
  };
}

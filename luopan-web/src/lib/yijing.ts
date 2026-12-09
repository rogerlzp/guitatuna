/**
 * 《周易》八卦、六十四卦原典与卦象结构计算模块。
 *
 * 定位与合规声明：
 *   - 仅收录《周易》通行本公有领域古籍原文（卦名、卦辞、大象传）与离散卦象数学变换；
 *   - 不包含占卜、吉凶断言、运势预测或人生决策建议；
 *   - 三爻与六爻采用标准二进制编码：bit 0 为初爻（最下），bit 5 为上爻（最上），1 为阳爻，0 为阴爻。
 */

export interface TrigramInfo {
  readonly bits: number; // 0..7 (bit0=初, bit1=中, bit2=上)
  readonly name: string;
  readonly symbol: string;
  readonly nature: string;
  readonly element: string;
  readonly xiantianDir: string;
  readonly xiantianOrder: number; // 先天八卦序 1..8 (乾1兑2离3震4巽5坎6艮7坤8)
  readonly houtianDir: string; // 与罗盘后天八卦宫方位对应
}

export const TRIGRAMS: readonly TrigramInfo[] = [
  { bits: 7, name: '乾', symbol: '☰', nature: '天', element: '金', xiantianDir: '正南', xiantianOrder: 1, houtianDir: '西北' },
  { bits: 3, name: '兑', symbol: '☱', nature: '泽', element: '金', xiantianDir: '东南', xiantianOrder: 2, houtianDir: '正西' },
  { bits: 5, name: '离', symbol: '☲', nature: '火', element: '火', xiantianDir: '正东', xiantianOrder: 3, houtianDir: '正南' },
  { bits: 1, name: '震', symbol: '☳', nature: '雷', element: '木', xiantianDir: '东北', xiantianOrder: 4, houtianDir: '正东' },
  { bits: 6, name: '巽', symbol: '☴', nature: '风', element: '木', xiantianDir: '西南', xiantianOrder: 5, houtianDir: '东南' },
  { bits: 2, name: '坎', symbol: '☵', nature: '水', element: '水', xiantianDir: '正西', xiantianOrder: 6, houtianDir: '正北' },
  { bits: 4, name: '艮', symbol: '☶', nature: '山', element: '土', xiantianDir: '西北', xiantianOrder: 7, houtianDir: '东北' },
  { bits: 0, name: '坤', symbol: '☷', nature: '地', element: '土', xiantianDir: '正北', xiantianOrder: 8, houtianDir: '西南' },
];

const TRIGRAM_BY_BITS = new Map<number, TrigramInfo>(TRIGRAMS.map((t) => [t.bits, t]));
const TRIGRAM_BY_NAME = new Map<string, TrigramInfo>(TRIGRAMS.map((t) => [t.name, t]));

export function trigramByBits(bits: number): TrigramInfo {
  const t = TRIGRAM_BY_BITS.get(bits & 0b111);
  if (!t) throw new RangeError(`Invalid trigram bits: ${bits}`);
  return t;
}

export function trigramByName(name: string): TrigramInfo | null {
  return TRIGRAM_BY_NAME.get(name) ?? null;
}

/** 后天八卦顺时针排列（与罗盘后天八宫一致） */
export const HOUTIAN_PALACE_ORDER: readonly string[] = ['坎', '艮', '震', '巽', '离', '坤', '兑', '乾'];

export interface Hexagram {
  readonly number: number; // 周易序 1..64
  readonly name: string;
  readonly fullName: string;
  readonly upper: number; // 上卦 (3-bit)
  readonly lower: number; // 下卦 (3-bit)
  readonly bits: number; // (upper << 3) | lower, 0..63
  readonly judgement: string; // 通行本《周易》卦辞原文
  readonly image: string; // 通行本《象传·大象》原文
}

type RawHexagramTuple = readonly [
  number: number,
  name: string,
  fullName: string,
  upper: number,
  lower: number,
  judgement: string,
  image: string,
];

// 八卦常量缩写，便于核对上下卦
const QN = 7; // 乾 ☰
const DU = 3; // 兑 ☱
const LI = 5; // 离 ☲
const ZH = 1; // 震 ☳
const XU = 6; // 巽 ☴
const KA = 2; // 坎 ☵
const GE = 4; // 艮 ☶
const KU = 0; // 坤 ☷

const RAW_HEXAGRAMS: readonly RawHexagramTuple[] = [
  [1, '乾', '乾为天', QN, QN, '乾：元，亨，利，贞。', '天行健，君子以自强不息。'],
  [2, '坤', '坤为地', KU, KU, '坤：元，亨，利牝马之贞。君子有攸往，先迷后得主，利。西南得朋，东北丧朋。安贞吉。', '地势坤，君子以厚德载物。'],
  [3, '屯', '水雷屯', KA, ZH, '屯：元，亨，利，贞。勿用有攸往，利建侯。', '云雷，屯；君子以经纶。'],
  [4, '蒙', '山水蒙', GE, KA, '蒙：亨。匪我求童蒙，童蒙求我。初筮告，再三渎，渎则不告。利贞。', '山下出泉，蒙；君子以果行育德。'],
  [5, '需', '水天需', KA, QN, '需：有孚，光亨，贞吉。利涉大川。', '云上于天，需；君子以饮食宴乐。'],
  [6, '讼', '天水讼', QN, KA, '讼：有孚，窒惕，中吉，终凶。利见大人，不利涉大川。', '天与水违行，讼；君子以作事谋始。'],
  [7, '师', '地水师', KU, KA, '师：贞，丈人吉，无咎。', '地中有水，师；君子以容民畜众。'],
  [8, '比', '水地比', KA, KU, '比：吉。原筮，元永贞，无咎。不宁方来，后夫凶。', '地上有水，比；先王以建万国，亲诸侯。'],
  [9, '小畜', '风天小畜', XU, QN, '小畜：亨。密云不雨，自我西郊。', '风行天上，小畜；君子以懿文德。'],
  [10, '履', '天泽履', QN, DU, '履：履虎尾，不咥人，亨。', '上天下泽，履；君子以辨上下，定民志。'],
  [11, '泰', '地天泰', KU, QN, '泰：小往大来，吉，亨。', '天地交，泰；后以财成天地之道，辅相天地之宜，以左右民。'],
  [12, '否', '天地否', QN, KU, '否：否之匪人，不利君子贞，大往小来。', '天地不交，否；君子以俭德辟难，不可荣以禄。'],
  [13, '同人', '天火同人', QN, LI, '同人：同人于野，亨。利涉大川，利君子贞。', '天与火，同人；君子以类族辨物。'],
  [14, '大有', '火天大有', LI, QN, '大有：元亨。', '火在天上，大有；君子以遏恶扬善，顺天休命。'],
  [15, '谦', '地山谦', KU, GE, '谦：亨，君子有终。', '地中有山，谦；君子以裒多益寡，称物平施。'],
  [16, '豫', '雷地豫', ZH, KU, '豫：利建侯行师。', '雷出地奋，豫；先王以作乐崇德，殷荐之上帝，以配祖考。'],
  [17, '随', '泽雷随', DU, ZH, '随：元亨利贞，无咎。', '泽中有雷，随；君子以向晦入宴息。'],
  [18, '蛊', '山风蛊', GE, XU, '蛊：元亨，利涉大川。先甲三日，后甲三日。', '山下有风，蛊；君子以振民育德。'],
  [19, '临', '地泽临', KU, DU, '临：元，亨，利，贞。至于八月有凶。', '泽上有地，临；君子以教思无穷，容保民无疆。'],
  [20, '观', '风地观', XU, KU, '观：盥而不荐，有孚颙若。', '风行地上，观；先王以省方，观民设教。'],
  [21, '噬嗑', '火雷噬嗑', LI, ZH, '噬嗑：亨。利用狱。', '雷电，噬嗑；先王以明罚敕法。'],
  [22, '贲', '山火贲', GE, LI, '贲：亨。小利有攸往。', '山下有火，贲；君子以明庶政，无敢折狱。'],
  [23, '剥', '山地剥', GE, KU, '剥：不利有攸往。', '山附于地，剥；上以厚下安宅。'],
  [24, '复', '地雷复', KU, ZH, '复：亨。出入无疾，朋来无咎。反复其道，七日来复，利有攸往。', '雷在地中，复；先王以至日闭关，商旅不行，后不省方。'],
  [25, '无妄', '天雷无妄', QN, ZH, '无妄：元，亨，利，贞。其匪正有眚，不利有攸往。', '天下雷行，物与无妄；先王以茂对时，育万物。'],
  [26, '大畜', '山天大畜', GE, QN, '大畜：利贞，不家食吉，利涉大川。', '天在山中，大畜；君子以多识前言往行，以畜其德。'],
  [27, '颐', '山雷颐', GE, ZH, '颐：贞吉。观颐，自求口实。', '山下有雷，颐；君子以慎言语，节饮食。'],
  [28, '大过', '泽风大过', DU, XU, '大过：栋桡，利有攸往，亨。', '泽灭木，大过；君子以独立不惧，遁世无闷。'],
  [29, '坎', '坎为水', KA, KA, '习坎：有孚，维心亨，行有尚。', '水洊至，习坎；君子以常德行，习教事。'],
  [30, '离', '离为火', LI, LI, '离：利贞，亨。畜牝牛，吉。', '明两作，离；大人以继明照于四方。'],
  [31, '咸', '泽山咸', DU, GE, '咸：亨，利贞，取女吉。', '山上有泽，咸；君子以虚受人。'],
  [32, '恒', '雷风恒', ZH, XU, '恒：亨，无咎，利贞，利有攸往。', '雷风，恒；君子以立不易方。'],
  [33, '遁', '天山遁', QN, GE, '遁：亨，小利贞。', '天下有山，遁；君子以远小人，不恶而严。'],
  [34, '大壮', '雷天大壮', ZH, QN, '大壮：利贞。', '雷在天上，大壮；君子以非礼弗履。'],
  [35, '晋', '火地晋', LI, KU, '晋：康侯用锡马蕃庶，昼日三接。', '明出地上，晋；君子以自昭明德。'],
  [36, '明夷', '地火明夷', KU, LI, '明夷：利艰贞。', '明入地中，明夷；君子以莅众，用晦而明。'],
  [37, '家人', '风火家人', XU, LI, '家人：利女贞。', '风自火出，家人；君子以言有物而行有恒。'],
  [38, '睽', '火泽睽', LI, DU, '睽：小事吉。', '上火下泽，睽；君子以同而异。'],
  [39, '蹇', '水山蹇', KA, GE, '蹇：利西南，不利东北；利见大人，贞吉。', '山上有水，蹇；君子以反身修德。'],
  [40, '解', '雷水解', ZH, KA, '解：利西南，无所往，其来复吉。有攸往，夙吉。', '雷雨作，解；君子以赦过宥罪。'],
  [41, '损', '山泽损', GE, DU, '损：有孚，元吉，无咎，可贞，利有攸往。曷之用，二簋可用享。', '山下有泽，损；君子以惩忿窒欲。'],
  [42, '益', '风雷益', XU, ZH, '益：利有攸往，利涉大川。', '风雷，益；君子以见善则迁，有过则改。'],
  [43, '夬', '泽天夬', DU, QN, '夬：扬于王庭，孚号，有厉，告自邑，不利即戎，利有攸往。', '泽上于天，夬；君子以施禄及下，居德则忌。'],
  [44, '姤', '天风姤', QN, XU, '姤：女壮，勿用取女。', '天下有风，姤；后以施命诰四方。'],
  [45, '萃', '泽地萃', DU, KU, '萃：亨。王假有庙，利见大人，亨，利贞。用大牲吉，利有攸往。', '泽上于地，萃；君子以除戎器，戒不虞。'],
  [46, '升', '地风升', KU, XU, '升：元亨，用见大人，勿恤，南征吉。', '地中生木，升；君子以顺德，积小以高大。'],
  [47, '困', '泽水困', DU, KA, '困：亨，贞，大人吉，无咎，有言不信。', '泽无水，困；君子以致命遂志。'],
  [48, '井', '水风井', KA, XU, '井：改邑不改井，无丧无得，往来井井。汔至，亦未繘井，羸其瓶，凶。', '木上有水，井；君子以劳民劝相。'],
  [49, '革', '泽火革', DU, LI, '革：己日乃孚，元亨利贞，悔亡。', '泽中有火，革；君子以治历明时。'],
  [50, '鼎', '火风鼎', LI, XU, '鼎：元吉，亨。', '木上有火，鼎；君子以正位凝命。'],
  [51, '震', '震为雷', ZH, ZH, '震：亨。震来虩虩，笑言哑哑。震惊百里，不丧匕鬯。', '洊雷，震；君子以恐惧修省。'],
  [52, '艮', '艮为山', GE, GE, '艮：艮其背，不获其身，行其庭，不见其人，无咎。', '兼山，艮；君子以思不出其位。'],
  [53, '渐', '风山渐', XU, GE, '渐：女归吉，利贞。', '山上有木，渐；君子以居贤德善俗。'],
  [54, '归妹', '雷泽归妹', ZH, DU, '归妹：征凶，无攸利。', '泽上有雷，归妹；君子以永终知敝。'],
  [55, '丰', '雷火丰', ZH, LI, '丰：亨，王假之，勿忧，宜日中。', '雷电皆至，丰；君子以折狱致刑。'],
  [56, '旅', '火山旅', LI, GE, '旅：小亨，旅贞吉。', '山上有火，旅；君子以明慎用刑，而不留狱。'],
  [57, '巽', '巽为风', XU, XU, '巽：小亨，利有攸往，利见大人。', '随风，巽；君子以申命行事。'],
  [58, '兑', '兑为泽', DU, DU, '兑：亨，利贞。', '丽泽，兑；君子以朋友讲习。'],
  [59, '涣', '风水涣', XU, KA, '涣：亨。王假有庙，利涉大川，利贞。', '风行水上，涣；先王以享于帝立庙。'],
  [60, '节', '水泽节', KA, DU, '节：亨。苦节不可贞。', '泽上有水，节；君子以制数度，议德行。'],
  [61, '中孚', '风泽中孚', XU, DU, '中孚：豚鱼吉，利涉大川，利贞。', '泽上有风，中孚；君子以议狱缓死。'],
  [62, '小过', '雷山小过', ZH, GE, '小过：亨，利贞，可小事，不可大事。飞鸟遗之音，不宜上，宜下，大吉。', '山上有雷，小过；君子以行过乎恭，丧过乎哀，用过乎俭。'],
  [63, '既济', '水火既济', KA, LI, '既济：亨，小利贞，初吉终乱。', '水在火上，既济；君子以思患而预防之。'],
  [64, '未济', '火水未济', LI, KA, '未济：亨，小狐汔济，濡其尾，无攸利。', '火在水上，未济；君子以慎辨物居方。'],
];

export const HEXAGRAMS: readonly Hexagram[] = RAW_HEXAGRAMS.map(
  ([number, name, fullName, upper, lower, judgement, image]) => ({
    number,
    name,
    fullName,
    upper,
    lower,
    bits: ((upper & 0b111) << 3) | (lower & 0b111),
    judgement,
    image,
  }),
);

const HEX_BY_BITS = new Map<number, Hexagram>(HEXAGRAMS.map((h) => [h.bits, h]));
const HEX_BY_NUM = new Map<number, Hexagram>(HEXAGRAMS.map((h) => [h.number, h]));

export function hexagramByBits(bits: number): Hexagram {
  const h = HEX_BY_BITS.get(bits & 0b111111);
  if (!h) throw new RangeError(`Invalid hexagram bits: ${bits}`);
  return h;
}

export function hexagramByNumber(num: number): Hexagram {
  const h = HEX_BY_NUM.get(num);
  if (!h) throw new RangeError(`Invalid hexagram number: ${num}`);
  return h;
}

export function hexagramByTrigrams(upper: number, lower: number): Hexagram {
  return hexagramByBits(((upper & 0b111) << 3) | (lower & 0b111));
}

export function hexagramByPalaceName(palaceName: string): Hexagram | null {
  const t = trigramByName(palaceName);
  if (!t) return null;
  return hexagramByTrigrams(t.bits, t.bits);
}

/** 错卦（旁通卦）：六爻阴阳全反 */
export function cuoGuaBits(bits: number): number {
  return (~bits) & 0b111111;
}

/** 综卦（覆卦）：180° 倒置（初↔上，二↔五，三↔四） */
export function zongGuaBits(bits: number): number {
  let out = 0;
  for (let i = 0; i < 6; i++) {
    if ((bits >> i) & 1) {
      out |= 1 << (5 - i);
    }
  }
  return out;
}

/** 互卦：下互取二三四爻（bit 1..3），上互取三四五爻（bit 2..4） */
export function huGuaBits(bits: number): number {
  const lowerHu = (bits >> 1) & 0b111;
  const upperHu = (bits >> 2) & 0b111;
  return (upperHu << 3) | lowerHu;
}

/** 变卦（之卦）：按动爻掩码翻转对应爻位 */
export function bianGuaBits(bits: number, movingMask: number): number {
  return (bits ^ movingMask) & 0b111111;
}

/** 京房八宫世位名称 */
export const JINGFANG_RANK_LABELS: readonly string[] = [
  '本宫（六世）',
  '一世',
  '二世',
  '三世',
  '四世',
  '五世',
  '游魂',
  '归魂',
];

const JINGFANG_MASKS: readonly number[] = [
  0b000000, // 本宫
  0b000001, // 一世
  0b000011, // 二世
  0b000111, // 三世
  0b001111, // 四世
  0b011111, // 五世
  0b010111, // 游魂（五世退四爻）
  0b010000, // 归魂（游魂内三爻归本宫）
];

export interface JingfangInfo {
  readonly palaceName: string;
  readonly palaceElement: string;
  readonly rankIndex: number; // 0..7
  readonly rankLabel: string;
}

const JINGFANG_MAP = new Map<number, JingfangInfo>();
for (const trig of TRIGRAMS) {
  const baseBits = (trig.bits << 3) | trig.bits;
  JINGFANG_MASKS.forEach((mask, rankIndex) => {
    const bits = baseBits ^ mask;
    JINGFANG_MAP.set(bits, {
      palaceName: trig.name,
      palaceElement: trig.element,
      rankIndex,
      rankLabel: JINGFANG_RANK_LABELS[rankIndex],
    });
  });
}

export function jingfangPalaceOf(bits: number): JingfangInfo {
  const info = JINGFANG_MAP.get(bits & 0b111111);
  if (!info) throw new RangeError(`Missing Jingfang mapping for bits: ${bits}`);
  return info;
}

export function hexagramsInPalace(palaceName: string): Hexagram[] {
  const t = trigramByName(palaceName);
  if (!t) return [];
  const base = (t.bits << 3) | t.bits;
  return JINGFANG_MASKS.map((mask) => hexagramByBits(base ^ mask));
}

/** 传统爻位名（index 0=初爻 .. 5=上爻） */
export function lineTitle(index: number, isYang: boolean): string {
  const num = isYang ? '九' : '六';
  switch (index) {
    case 0:
      return '初' + num;
    case 1:
      return num + '二';
    case 2:
      return num + '三';
    case 3:
      return num + '四';
    case 4:
      return num + '五';
    default:
      return '上' + num;
  }
}

/** 按北京时间公历日确定性取一卦供「每日一卦品读」（纯典籍学习，非占卜） */
export function dailyStudyHexagram(utcMs: number = Date.now()): Hexagram {
  const bj = new Date(utcMs + 8 * 3600 * 1000);
  const y = bj.getUTCFullYear();
  const m = bj.getUTCMonth() + 1;
  const d = bj.getUTCDate();
  const dayOrdinal = Math.floor(Date.UTC(y, m - 1, d) / 86400000);
  const idx = ((dayOrdinal % 64) + 64) % 64;
  return HEXAGRAMS[idx];
}

export const YIJING_SOURCE_NOTE =
  '通行本《周易》六十四卦公有领域古籍原文，仅供参考与典籍结构研究，不含吉凶占卜或人生决策建议。';

export function buildYijingExportJson(hex: Hexagram, movingMask: number): string {
  const upperT = trigramByBits(hex.upper);
  const lowerT = trigramByBits(hex.lower);
  const jf = jingfangPalaceOf(hex.bits);
  const movingLines: number[] = [];
  for (let i = 0; i < 6; i++) {
    if ((movingMask >> i) & 1) movingLines.push(i + 1);
  }
  const changed = movingMask !== 0 ? hexagramByBits(bianGuaBits(hex.bits, movingMask)) : null;

  const payload = {
    schema: 'luopan-web.yijing-study.v1',
    exportedAtIso: new Date().toISOString(),
    sourceNote: YIJING_SOURCE_NOTE,
    hexagram: {
      number: hex.number,
      name: hex.name,
      fullName: hex.fullName,
      binaryBottomToTop: Array.from({ length: 6 }, (_, i) => ((hex.bits >> i) & 1)).join(''),
      upperTrigram: { name: upperT.name, nature: upperT.nature, element: upperT.element, houtianDir: upperT.houtianDir },
      lowerTrigram: { name: lowerT.name, nature: lowerT.nature, element: lowerT.element, houtianDir: lowerT.houtianDir },
      jingfangPalace: jf,
      judgement: hex.judgement,
      image: hex.image,
    },
    relations: {
      cuoGua: hexagramByBits(cuoGuaBits(hex.bits)).fullName,
      zongGua: hexagramByBits(zongGuaBits(hex.bits)).fullName,
      huGua: hexagramByBits(huGuaBits(hex.bits)).fullName,
      movingLines,
      zhiGua: changed ? changed.fullName : null,
    },
  };
  return JSON.stringify(payload, null, 2);
}

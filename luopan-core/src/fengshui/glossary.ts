/**
 * 风水术语史：望气、立极点、八宅、玄空等术语的中性释义。
 *
 * 定位：与 fengshui/sectors.ts、bazhai.ts、xuankong.ts 配套的「术语史解释」。
 * 本模块只陈述术语的**历史由来与该体系内部的规则**，供界面与导出中的
 * 「术语」区引用；不评断任何吉凶旺衰，也不给布局建议。
 *
 * 硬边界：
 *   1. 每个词条只回答「这个词在这个体系里指什么、出自何处、怎么推」，
 *      不回答「好还是不好」「该怎么布置」。
 *   2. 各体系对其术语含义的解释属派别之说，本模块只作陈述，不裁定何者为正。
 *
 * 本模块只做释义与出处登记，不做任何吉凶判断。
 */

export type GlossaryCategory = '望气' | '方位几何' | '八宅' | '玄空';

export interface GlossaryEntry {
  readonly id: string;
  readonly term: string;
  readonly aliases: readonly string[];
  readonly category: GlossaryCategory;
  /** 中性释义：该术语在该体系里指什么 */
  readonly summary: string;
  /** 出处：术语与规则的来源文献或通行说法 */
  readonly provenance: string;
  /** 边界：本引擎做到哪一步，明确不做什么 */
  readonly boundary: string;
}

export const GLOSSARY_CONVENTION =
  '词条只作历史与体系内的规则性释义，不评断吉凶旺衰，也不给布局建议；' +
  '各家对其含义的解释并存，本引擎只陈述、不裁定何者为正。';

export const FENGSHUI_GLOSSARY: readonly GlossaryEntry[] = [
  {
    id: 'wangqi',
    term: '望气',
    aliases: ['望气术', '占气'],
    category: '望气',
    summary:
      '古代相地、占候之术：通过观察山川形势、云气烟岚、明暗向背来揣度地脉与人事。' +
      '《周礼》所记「视祲」与后世堪舆文献中的「望气」属同一类做法。',
    provenance: '《周礼·春官》「视祲」条与后世堪舆、形法类文献的通行说法。',
    boundary:
      '本引擎只把其中可测量的部分（日照时长、正午太阳高度角、太阳轨迹）落成天文数字，' +
      '不解释「气」的吉凶含义，也不据云气作任何判断。',
  },
  {
    id: 'lijidian',
    term: '立极点',
    aliases: ['太极点', '立极'],
    category: '方位几何',
    summary:
      '堪舆确定方位时假定的中心点；一宅的八方归属都以它为准。传统取法不一，' +
      '有取外接矩形中心、取面积形心（重心）、以门位立极、以主屋中心立极等做法。',
    provenance: '阳宅类古籍与民间通行整理本对立极点的多种说法。',
    boundary:
      '本引擎只实现「多边形面积形心」一种立极口径，并在结果 convention 中写明；' +
      '换口径结论会变，故不与其他口径默默混用。',
  },
  {
    id: 'bagong',
    term: '八宫',
    aliases: ['后天八卦方位', '八卦方位'],
    category: '方位几何',
    summary:
      '以后天八卦配八方：坎北、艮东北、震东、巽东南、离南、坤西南、兑西、乾西北，每宫 45°，' +
      '坎宫居正北。用于把平面上任一位置归入某一宫。',
    provenance: '《说卦传》帝出乎震一节所定的后天八卦方位，为术数诸家通行基础。',
    boundary: '本引擎只做「某方位归某宫」的几何归属，不评断宫位吉凶。',
  },
  {
    id: 'ershisi-shan',
    term: '二十四山',
    aliases: ['二十四方位', '分金'],
    category: '方位几何',
    summary:
      '由八天干（甲丙庚壬等，除戊己入中）、十二地支、四维卦（乾坤艮巽）组成的二十四个方位，' +
      '每山 15°，子山居正北。罗盘以它细分坐向。',
    provenance: '罗盘分金体系；各家边界略有差异，本引擎取「每山 15°、子山居正北」的通行口径。',
    boundary: '本引擎只按上述口径把方位归山，不做分金吉凶评断。',
  },
  {
    id: 'minggua',
    term: '命卦',
    aliases: ['本命卦'],
    category: '八宅',
    summary:
      '八宅以出生年与性别推得的卦，用以配宅。通行算法按「年数字根」：男取 11 − 数字根、' +
      '女取 数字根 + 4，结果化到 1~9，洛书数 1 坎 2 坤 3 震 4 巽 6 乾 7 兑 8 艮 9 离；' +
      '得 5 者男寄坤、女寄艮。出生年取干支年（以立春为界）。',
    provenance: '《八宅明镜》《阳宅三要》等公有领域古籍的通行算法。',
    boundary:
      '本引擎只输出命卦名与东西四命归属；不据此评断命运，也不给居室安排建议。',
  },
  {
    id: 'zhaigua',
    term: '宅卦',
    aliases: ['坐山卦', '宅命'],
    category: '八宅',
    summary: '八宅以坐山所属后天八卦宫定宅卦，如坐北朝南（坐山在子）即坎宅；坐山 = 向首 + 180°。',
    provenance: '《八宅明镜》等古籍通行说法。',
    boundary: '本引擎只由坐山方位定宅卦，只输出排盘事实，不评断宅之吉凶。',
  },
  {
    id: 'younian-jiuxing',
    term: '游年九星',
    aliases: ['大游年歌', '游年八星'],
    category: '八宅',
    summary:
      '八宅以伏位宫起，按大游年歌把「伏位、生气、天医、延年、祸害、六煞、五鬼、绝命」八星' +
      '分配于八宫：伏位宫本身为伏位，其余七宫自伏位顺时针依次受星。',
    provenance: '大游年歌口诀（《八宅明镜》《阳宅三要》等公有领域古籍通行本）。',
    boundary:
      '「生气／绝命」等只是该体系的星名，本引擎只输出「某宫落某星」的排布，' +
      '不解释其吉凶含义，也不据此判断宜忌。',
  },
  {
    id: 'dongsi-xisi',
    term: '东四命 / 西四命',
    aliases: ['东西四宅', '命组'],
    category: '八宅',
    summary: '八宅把八卦分为东四（坎、离、震、巽）与西四（乾、坤、艮、兑）两组，用以区分命与宅的分组。',
    provenance: '《八宅明镜》等古籍通行分法。',
    boundary: '本引擎只输出某卦属东四还是西四；不据此评断相配与否的吉凶。',
  },
  {
    id: 'yuanyun',
    term: '三元九运',
    aliases: ['元运', '三元'],
    category: '玄空',
    summary:
      '玄空将时间分为上、中、下三元，每元三运、共九运，每运二十年。上元一运起于 1864 年，' +
      '顺次递推，循环往复（2024 年起为九运）。',
    provenance: '玄空类古籍对元运的通行划分。',
    boundary: '本引擎只按公历年推出当运数，不评断某运的旺衰吉凶。',
  },
  {
    id: 'yunpan',
    term: '运盘',
    aliases: ['天心正运'],
    category: '玄空',
    summary:
      '以当运数入中宫、按洛书飞泊路线顺飞九宫所得的盘。飞泊路线为' +
      '中 → 乾（西北）→ 兑（西）→ 艮（东北）→ 离（南）→ 坎（北）→ 坤（西南）→ 震（东）→ 巽（东南）。',
    provenance: '玄空下卦排盘的通行飞星路线（洛书九宫）。',
    boundary: '本引擎只排出运盘各宫之数，不评断旺衰吉凶。',
  },
  {
    id: 'shanxing',
    term: '山星',
    aliases: ['山盘', '山星盘'],
    category: '玄空',
    summary:
      '玄空下卦中，取运盘落在「坐山宫」的运星入中，再按该数以洛书本位对应的卦、' +
      '与坐山三元龙同位之山的阴阳定顺飞或逆飞，所得之盘称山星盘。',
    provenance: '玄空下卦（正向）排盘的通行规则。',
    boundary:
      '「山星管人丁」等说法属该体系的解释，本引擎只排出「某宫某星」，不作旺衰与吉凶评断；' +
      '五黄入中时因各家口径不一，标为未定、不下判。',
  },
  {
    id: 'xiangxing',
    term: '向星',
    aliases: ['向盘', '水星盘'],
    category: '玄空',
    summary: '与山星同法，但入中数取运盘落在「向首宫」的运星，所得之盘称向星盘。',
    provenance: '玄空下卦（正向）排盘的通行规则。',
    boundary:
      '「向星管财禄」等说法属该体系的解释，本引擎只排出「某宫某星」，不作旺衰与吉凶评断。',
  },
  {
    id: 'sanyuan-long',
    term: '三元龙',
    aliases: ['天元龙', '地元龙', '人元龙'],
    category: '玄空',
    summary:
      '玄空把每卦三山分为地元、天元、人元三级。四正卦（坎、震、离、兑）地元为阳、天元与人元为阴；' +
      '四维卦（乾、坤、艮、巽）地元为阴、天元与人元为阳。阴阳用于定飞泊顺逆。',
    provenance: '玄空对三元龙阴阳的通行分法。',
    boundary: '本引擎只据阴阳规则定顺逆，不评断龙之吉凶。',
  },
  {
    id: 'xiagua',
    term: '下卦 / 替卦',
    aliases: ['正向', '兼向'],
    category: '玄空',
    summary: '玄空立向的两法：坐向落在山中心线附近者为「下卦」（正向），偏落者用「替卦」（兼向）另起一盘。',
    provenance: '玄空立向的通行区分。',
    boundary: '本引擎只做下卦（正向）排盘，不实现替卦，也不判定某坐向是否「合局」。',
  },
];

/** 按 id 取词条；id 不存在时抛错，避免界面出现凭空捏造的术语。 */
export function glossaryEntry(id: string): GlossaryEntry {
  const e = FENGSHUI_GLOSSARY.find((x) => x.id === id);
  if (e === undefined) throw new Error('未知的风水术语 id：' + id);
  return e;
}

/** 按分类取词条。 */
export function glossaryByCategory(category: GlossaryCategory): readonly GlossaryEntry[] {
  return FENGSHUI_GLOSSARY.filter((e) => e.category === category);
}

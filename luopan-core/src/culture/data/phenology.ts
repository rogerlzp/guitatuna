/**
 * 七十二候（生成物，勿手改）。
 *
 * 生成脚本：scripts/gen-culture-data.mjs；来源与许可见 docs/phenology-festivals-sources.md。
 *
 * 候名为规则性事实，可商用：主形据全国农业展览馆《二十四节气与七十二物候》
 *（有条件可商用，需保留出处）；异文来自 lunar-javascript（MIT）、海淀区委老干部局
 *（党政机关网站，不适用著作权）、《礼记·月令》与《逸周书·时训解》（公有领域古籍）。
 *
 * 物候类别（气象／植物／动物／农事）各来源均未逐候给出，一律为 null，不自编。
 */

export interface HouVariant {
  readonly name: string;
  /** 该写法的出处系统说明 */
  readonly system: string;
  /** 来源 id，对应 docs/phenology-festivals-sources.md §2.3 */
  readonly sourceId: string;
}

export interface Hou {
  /** 候序 1..3（初候／二候／三候） */
  readonly index: number;
  /** 候名主形 */
  readonly name: string;
  /** 物候类别；各来源均未给出，恒为 null */
  readonly category: null;
  /** 各本异文，未裁定何者为正 */
  readonly variants: readonly HouVariant[];
}

export interface HouTerm {
  readonly solarTerm: string;
  /** 该节气的太阳视黄经（度），与 src/astro/solar-terms.ts 口径一致 */
  readonly solarLongitudeDeg: number;
  readonly hou: readonly [Hou, Hou, Hou];
}

/** 主形来源 id */
export const HOU_MAIN_SOURCE_ID = 'niam' as const;

/**
 * 通行整理本的 24 节气 × 3 候（主表）。
 *
 * 另有「今本《时训解》」归属，见 RECEIVED_ORDER_SWAP：相对本表，
 * 雨水↔惊蛰、谷雨↔清明 两组候互换。两种口径并列，引擎不裁定何者为正。
 */
export const HOU_TERMS: readonly HouTerm[] = [
  {
    solarTerm: "立春",
    solarLongitudeDeg: 315,
    hou: [
      {
        index: 1,
        name: "东风解冻",
        category: null,
        variants: [],
      },
      {
        index: 2,
        name: "蛰虫始振",
        category: null,
        variants: [],
      },
      {
        index: 3,
        name: "鱼上冰",
        category: null,
        variants: [
          { name: "鱼陟负冰", system: "通行本 / 现代通用字形（lunar-javascript）", sourceId: "lunar-js" },
        ],
      },
    ],
  },
  {
    solarTerm: "雨水",
    solarLongitudeDeg: 330,
    hou: [
      {
        index: 1,
        name: "獭祭鱼",
        category: null,
        variants: [],
      },
      {
        index: 2,
        name: "鸿雁来",
        category: null,
        variants: [
          { name: "候雁北", system: "通行本 / 现代通用字形（lunar-javascript）", sourceId: "lunar-js" },
          { name: "鸿鴈来", system: "《礼记·月令》孟春（尼山儒学中心本）", sourceId: "liji-yueling" },
        ],
      },
      {
        index: 3,
        name: "草木萌动",
        category: null,
        variants: [],
      },
    ],
  },
  {
    solarTerm: "惊蛰",
    solarLongitudeDeg: 345,
    hou: [
      {
        index: 1,
        name: "桃始华",
        category: null,
        variants: [],
      },
      {
        index: 2,
        name: "仓庚鸣",
        category: null,
        variants: [],
      },
      {
        index: 3,
        name: "鹰化为鸠",
        category: null,
        variants: [],
      },
    ],
  },
  {
    solarTerm: "春分",
    solarLongitudeDeg: 0,
    hou: [
      {
        index: 1,
        name: "玄鸟至",
        category: null,
        variants: [],
      },
      {
        index: 2,
        name: "雷乃发声",
        category: null,
        variants: [],
      },
      {
        index: 3,
        name: "始电",
        category: null,
        variants: [],
      },
    ],
  },
  {
    solarTerm: "清明",
    solarLongitudeDeg: 15,
    hou: [
      {
        index: 1,
        name: "桐始华",
        category: null,
        variants: [],
      },
      {
        index: 2,
        name: "田鼠化为鴽",
        category: null,
        variants: [],
      },
      {
        index: 3,
        name: "虹始见",
        category: null,
        variants: [],
      },
    ],
  },
  {
    solarTerm: "谷雨",
    solarLongitudeDeg: 30,
    hou: [
      {
        index: 1,
        name: "萍始生",
        category: null,
        variants: [],
      },
      {
        index: 2,
        name: "鸣鸠拂其羽",
        category: null,
        variants: [],
      },
      {
        index: 3,
        name: "戴胜降于桑",
        category: null,
        variants: [],
      },
    ],
  },
  {
    solarTerm: "立夏",
    solarLongitudeDeg: 45,
    hou: [
      {
        index: 1,
        name: "蝼蝈鸣",
        category: null,
        variants: [],
      },
      {
        index: 2,
        name: "蚯蚓出",
        category: null,
        variants: [],
      },
      {
        index: 3,
        name: "王瓜生",
        category: null,
        variants: [],
      },
    ],
  },
  {
    solarTerm: "小满",
    solarLongitudeDeg: 60,
    hou: [
      {
        index: 1,
        name: "苦菜秀",
        category: null,
        variants: [],
      },
      {
        index: 2,
        name: "靡草死",
        category: null,
        variants: [],
      },
      {
        index: 3,
        name: "小暑至",
        category: null,
        variants: [
          { name: "麦秋至", system: "通行本 / 《礼记·月令》孟夏「靡草死，麦秋至」", sourceId: "lunar-js" },
          { name: "麦秋至", system: "《礼记·月令》孟夏（尼山儒学中心本）", sourceId: "liji-yueling" },
        ],
      },
    ],
  },
  {
    solarTerm: "芒种",
    solarLongitudeDeg: 75,
    hou: [
      {
        index: 1,
        name: "螳螂生",
        category: null,
        variants: [],
      },
      {
        index: 2,
        name: "鵙始鸣",
        category: null,
        variants: [],
      },
      {
        index: 3,
        name: "反舌无声",
        category: null,
        variants: [],
      },
    ],
  },
  {
    solarTerm: "夏至",
    solarLongitudeDeg: 90,
    hou: [
      {
        index: 1,
        name: "鹿角解",
        category: null,
        variants: [],
      },
      {
        index: 2,
        name: "蜩始鸣",
        category: null,
        variants: [],
      },
      {
        index: 3,
        name: "半夏生",
        category: null,
        variants: [],
      },
    ],
  },
  {
    solarTerm: "小暑",
    solarLongitudeDeg: 105,
    hou: [
      {
        index: 1,
        name: "温风至",
        category: null,
        variants: [
          { name: "温风始至", system: "《礼记·月令》季夏（尼山儒学中心本）", sourceId: "liji-yueling" },
        ],
      },
      {
        index: 2,
        name: "蟋蟀居辟",
        category: null,
        variants: [
          { name: "蟋蟀居壁", system: "通行本 / 《礼记·月令》季夏（尼山儒学中心本）", sourceId: "lunar-js" },
          { name: "蟋蟀居壁", system: "《礼记·月令》季夏（尼山儒学中心本）", sourceId: "liji-yueling" },
        ],
      },
      {
        index: 3,
        name: "鹰乃学习",
        category: null,
        variants: [
          { name: "鹰始挚", system: "通行本 / 现代通用字形（lunar-javascript）", sourceId: "lunar-js" },
        ],
      },
    ],
  },
  {
    solarTerm: "大暑",
    solarLongitudeDeg: 120,
    hou: [
      {
        index: 1,
        name: "腐草为蠲",
        category: null,
        variants: [
          { name: "腐草为萤", system: "通行本 / 《礼记·月令》季夏（尼山儒学中心本）", sourceId: "lunar-js" },
          { name: "腐草化为萤", system: "今本《逸周书·时训解》原文（中华典藏本）", sourceId: "yizhou-dc" },
        ],
      },
      {
        index: 2,
        name: "土润溽暑",
        category: null,
        variants: [],
      },
      {
        index: 3,
        name: "大雨时行",
        category: null,
        variants: [
          { name: "大雨行时", system: "通行本 / 现代通用字形（lunar-javascript）", sourceId: "lunar-js" },
        ],
      },
    ],
  },
  {
    solarTerm: "立秋",
    solarLongitudeDeg: 135,
    hou: [
      {
        index: 1,
        name: "凉风至",
        category: null,
        variants: [],
      },
      {
        index: 2,
        name: "白露降",
        category: null,
        variants: [],
      },
      {
        index: 3,
        name: "寒蝉鸣",
        category: null,
        variants: [],
      },
    ],
  },
  {
    solarTerm: "处暑",
    solarLongitudeDeg: 150,
    hou: [
      {
        index: 1,
        name: "鹰乃祭鸟",
        category: null,
        variants: [
          { name: "鹰祭鸟", system: "海淀区政府整理本", sourceId: "hd-gov" },
        ],
      },
      {
        index: 2,
        name: "天地始肃",
        category: null,
        variants: [],
      },
      {
        index: 3,
        name: "禾乃登",
        category: null,
        variants: [],
      },
    ],
  },
  {
    solarTerm: "白露",
    solarLongitudeDeg: 165,
    hou: [
      {
        index: 1,
        name: "鸿雁来",
        category: null,
        variants: [],
      },
      {
        index: 2,
        name: "玄鸟归",
        category: null,
        variants: [],
      },
      {
        index: 3,
        name: "群鸟养羞",
        category: null,
        variants: [],
      },
    ],
  },
  {
    solarTerm: "秋分",
    solarLongitudeDeg: 180,
    hou: [
      {
        index: 1,
        name: "雷始收声",
        category: null,
        variants: [],
      },
      {
        index: 2,
        name: "蛰虫坏户",
        category: null,
        variants: [
          { name: "蛰虫坯户", system: "通行本 / 现代通用字形（lunar-javascript）", sourceId: "lunar-js" },
          { name: "蛰虫培户", system: "海淀区政府整理本", sourceId: "hd-gov" },
          { name: "蛰虫培户", system: "今本《逸周书·时训解》原文（中华典藏本）", sourceId: "yizhou-dc" },
        ],
      },
      {
        index: 3,
        name: "水始涸",
        category: null,
        variants: [],
      },
    ],
  },
  {
    solarTerm: "寒露",
    solarLongitudeDeg: 195,
    hou: [
      {
        index: 1,
        name: "鸿雁来宾",
        category: null,
        variants: [
          { name: "鸿鴈来宾", system: "《礼记·月令》季秋（尼山儒学中心本）", sourceId: "liji-yueling" },
        ],
      },
      {
        index: 2,
        name: "雀入大水为蛤",
        category: null,
        variants: [
          { name: "雀入水为蛤", system: "海淀区政府整理本", sourceId: "hd-gov" },
          { name: "爵入大水为蛤", system: "《礼记·月令》季秋（尼山儒学中心本）", sourceId: "liji-yueling" },
          { name: "爵入大水，化为蛤", system: "今本《逸周书·时训解》原文（中华典藏本）", sourceId: "yizhou-dc" },
        ],
      },
      {
        index: 3,
        name: "菊有黄华",
        category: null,
        variants: [
          { name: "菊有黄花", system: "通行本 / 现代通用字形（lunar-javascript）", sourceId: "lunar-js" },
          { name: "鞠有黄华", system: "《礼记·月令》季秋（尼山儒学中心本）", sourceId: "liji-yueling" },
        ],
      },
    ],
  },
  {
    solarTerm: "霜降",
    solarLongitudeDeg: 210,
    hou: [
      {
        index: 1,
        name: "豺乃祭兽",
        category: null,
        variants: [
          { name: "豺祭兽", system: "海淀区政府整理本", sourceId: "hd-gov" },
        ],
      },
      {
        index: 2,
        name: "草木黄落",
        category: null,
        variants: [],
      },
      {
        index: 3,
        name: "蛰虫咸俯",
        category: null,
        variants: [],
      },
    ],
  },
  {
    solarTerm: "立冬",
    solarLongitudeDeg: 225,
    hou: [
      {
        index: 1,
        name: "水始冰",
        category: null,
        variants: [],
      },
      {
        index: 2,
        name: "地始冻",
        category: null,
        variants: [],
      },
      {
        index: 3,
        name: "雉入大水为蜃",
        category: null,
        variants: [
          { name: "雉入水为蜃", system: "海淀区政府整理本", sourceId: "hd-gov" },
        ],
      },
    ],
  },
  {
    solarTerm: "小雪",
    solarLongitudeDeg: 240,
    hou: [
      {
        index: 1,
        name: "虹藏不见",
        category: null,
        variants: [],
      },
      {
        index: 2,
        name: "天气上腾地气下降",
        category: null,
        variants: [
          { name: "天气上升地气下降", system: "通行本 / 现代通用字形（lunar-javascript）", sourceId: "lunar-js" },
          { name: "天腾地降", system: "海淀区政府整理本", sourceId: "hd-gov" },
          { name: "天气上腾。地气下降", system: "今本《逸周书·时训解》原文（中华典藏本）", sourceId: "yizhou-dc" },
        ],
      },
      {
        index: 3,
        name: "闭塞而成冬",
        category: null,
        variants: [],
      },
    ],
  },
  {
    solarTerm: "大雪",
    solarLongitudeDeg: 255,
    hou: [
      {
        index: 1,
        name: "鹖旦不鸣",
        category: null,
        variants: [
          { name: "鹖鴠不鸣", system: "通行本（lunar-javascript）与海淀区政府整理本", sourceId: "lunar-js" },
          { name: "鴠鸟不鸣", system: "今本《逸周书·时训解》原文（中华典藏本）", sourceId: "yizhou-dc" },
        ],
      },
      {
        index: 2,
        name: "虎始交",
        category: null,
        variants: [],
      },
      {
        index: 3,
        name: "荔挺生",
        category: null,
        variants: [
          { name: "荔挺出", system: "通行本 / 《礼记·月令》仲冬（尼山儒学中心本）", sourceId: "lunar-js" },
          { name: "荔挺出", system: "《礼记·月令》仲冬（尼山儒学中心本）", sourceId: "liji-yueling" },
        ],
      },
    ],
  },
  {
    solarTerm: "冬至",
    solarLongitudeDeg: 270,
    hou: [
      {
        index: 1,
        name: "蚯蚓结",
        category: null,
        variants: [],
      },
      {
        index: 2,
        name: "麋角解",
        category: null,
        variants: [],
      },
      {
        index: 3,
        name: "水泉动",
        category: null,
        variants: [],
      },
    ],
  },
  {
    solarTerm: "小寒",
    solarLongitudeDeg: 285,
    hou: [
      {
        index: 1,
        name: "雁北乡",
        category: null,
        variants: [
          { name: "雁北向", system: "海淀区政府整理本", sourceId: "hd-gov" },
          { name: "雁北向", system: "今本《逸周书·时训解》原文（中华典藏本）", sourceId: "yizhou-dc" },
          { name: "鴈北乡", system: "《礼记·月令》季冬（尼山儒学中心本）", sourceId: "liji-yueling" },
        ],
      },
      {
        index: 2,
        name: "鹊始巢",
        category: null,
        variants: [],
      },
      {
        index: 3,
        name: "雉始雊",
        category: null,
        variants: [
          { name: "雉始鸲", system: "海淀区政府整理本", sourceId: "hd-gov" },
          { name: "雉始鸲", system: "今本《逸周书·时训解》原文（中华典藏本）", sourceId: "yizhou-dc" },
          { name: "雉雊", system: "《礼记·月令》季冬（尼山儒学中心本）", sourceId: "liji-yueling" },
        ],
      },
    ],
  },
  {
    solarTerm: "大寒",
    solarLongitudeDeg: 300,
    hou: [
      {
        index: 1,
        name: "鸡使乳",
        category: null,
        variants: [
          { name: "鸡始乳", system: "通行本 / 现代通用字形（lunar-javascript）", sourceId: "lunar-js" },
          { name: "鸡乳", system: "《礼记·月令》季冬（尼山儒学中心本）", sourceId: "liji-yueling" },
        ],
      },
      {
        index: 2,
        name: "鹫鸟厉疾",
        category: null,
        variants: [
          { name: "征鸟厉疾", system: "通行本 / 《礼记·月令》季冬（尼山儒学中心本）", sourceId: "lunar-js" },
          { name: "鸷鸟厉疾", system: "今本《逸周书·时训解》原文（中华典藏本）", sourceId: "yizhou-dc" },
          { name: "鹷鸟厉疾", system: "海淀区政府整理本", sourceId: "hd-gov" },
        ],
      },
      {
        index: 3,
        name: "水泽腹坚",
        category: null,
        variants: [
          { name: "泽腹坚", system: "今本《逸周书·时训解》原文（中华典藏本）", sourceId: "yizhou-dc" },
        ],
      },
    ],
  },
];

/**
 * 今本《逸周书·时训解》的候→节气归属，与通行整理本的差异。
 *
 * 键为通行本节气名，值为今本该组候所系的节气名。
 * 依据 docs/phenology-festivals-sources.md §2.5（中华典藏本与查字典诗词网本逐字一致）。
 */
export const RECEIVED_ORDER_SWAP: Readonly<Record<string, string>> = {"雨水":"惊蛰","惊蛰":"雨水","谷雨":"清明","清明":"谷雨"};

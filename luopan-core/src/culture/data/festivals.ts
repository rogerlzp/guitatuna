/**
 * 传统节日（生成物，勿手改）。
 *
 * 生成脚本：scripts/gen-culture-data.mjs；来源与许可见 docs/phenology-festivals-sources.md。
 *
 * **不含任何媒体原文摘录**：fixture 的 notes 与 variants[].note 内含央视网／光明网／
 * 科普中国／新华社／人民日报的逐字引语，原文受著作权保护，一律不写入本产物。
 * 只保留规则字段与出处 id。
 */

export type FestivalRuleType =
  | 'lunar-month-day'
  | 'lunar-last-day'
  | 'lunar-month-day-from-end'
  | 'lunar-month-first-branch-day'
  | 'solar-term'
  ;

export interface FestivalRule {
  readonly ruleType: FestivalRuleType;
  /** 农历月（1..12）；solar-term 时无 */
  readonly lunarMonth?: number;
  /** 农历日；lunar-month-day 时必填 */
  readonly lunarDay?: number;
  /** lunar-month-day-from-end：从该月末尾倒数第几日（1 = 最后一日） */
  readonly dayFromEnd?: number;
  /** lunar-month-first-branch-day：地支名 */
  readonly branch?: string;
  /** lunar-month-first-branch-day：搜索起始农历日（含） */
  readonly dayFrom?: number;
  /** lunar-month-first-branch-day：搜索结束农历日（含） */
  readonly dayTo?: number;
  /** solar-term：节气名 */
  readonly solarTermName?: string;
  /** solar-term：相对节气当日的偏移日数（寒食为 -1） */
  readonly dayOffset?: number;
}

export interface FestivalVariant {
  readonly variantId: string;
  readonly label: string;
  readonly rule: FestivalRule;
  /** 出处 id */
  readonly sources: readonly string[];
  /** 若该规则由生成器按引语编码而非 fixture 直接给出，这里写明依据 */
  readonly encodedBasis: string | null;
}

export interface FestivalDatum {
  readonly name: string;
  readonly rule: FestivalRule;
  /** 各口径变体，未裁定何者为正 */
  readonly variants: readonly FestivalVariant[];
  /** 出处 id */
  readonly sources: readonly string[];
}

export const FESTIVALS: readonly FestivalDatum[] = [
  {
    name: "春节",
    rule: {"ruleType":"lunar-month-day","lunarMonth":1,"lunarDay":1},
    variants: [],
    sources: ["ihchina-ccr","ihchina-hedong","gov-795","gov-513","gov-2013"],
  },
  {
    name: "元宵节",
    rule: {"ruleType":"lunar-month-day","lunarMonth":1,"lunarDay":15},
    variants: [],
    sources: ["ihchina-ccr","ihchina-hedong"],
  },
  {
    name: "龙抬头",
    rule: {"ruleType":"lunar-month-day","lunarMonth":2,"lunarDay":2},
    variants: [
      {
        variantId: "quangong-jie",
        label: "劝耕节（河东地区对同一日期的别称）",
        rule: {"ruleType":"lunar-month-day","lunarMonth":2,"lunarDay":2},
        sources: ["ihchina-hedong"],
        encodedBasis: null,
      },
    ],
    sources: ["ihchina-ccr","ihchina-hedong"],
  },
  {
    name: "上巳节",
    rule: {"ruleType":"lunar-month-day","lunarMonth":3,"lunarDay":3},
    variants: [
      {
        variantId: "first-si-day-of-month-3",
        label: "农历三月上旬第一个巳日（传统口径）",
        rule: {"ruleType":"lunar-month-first-branch-day","lunarMonth":3,"branch":"巳","dayFrom":1,"dayTo":10},
        sources: ["ihchina-hedong","ihchina-ccr"],
        encodedBasis: "fixture 记载上巳节为农历三月上旬第一个巳日（规则性事实，此处不复述原文）。上旬取初一至初十；巳为地支第 6 位。注：地支 12 日一周，上旬可能整段无巳日，引擎会回退为该月第一个巳日并显式标记回退。出处 ihchina-hedong、ihchina-ccr。",
      },
    ],
    sources: ["ihchina-ccr","ihchina-hedong"],
  },
  {
    name: "端午节",
    rule: {"ruleType":"lunar-month-day","lunarMonth":5,"lunarDay":5},
    variants: [],
    sources: ["ihchina-ccr","ihchina-hedong","gov-795","gov-513","xinhua-runwu","xinhua-runyue"],
  },
  {
    name: "七夕节",
    rule: {"ruleType":"lunar-month-day","lunarMonth":7,"lunarDay":7},
    variants: [],
    sources: ["ihchina-ccr","ihchina-hedong"],
  },
  {
    name: "中秋节",
    rule: {"ruleType":"lunar-month-day","lunarMonth":8,"lunarDay":15},
    variants: [],
    sources: ["ihchina-ccr","ihchina-hedong","gov-795","gov-513","xinhua-runyue"],
  },
  {
    name: "重阳节",
    rule: {"ruleType":"lunar-month-day","lunarMonth":9,"lunarDay":9},
    variants: [],
    sources: ["ihchina-ccr","ihchina-hedong"],
  },
  {
    name: "寒衣节",
    rule: {"ruleType":"lunar-month-day","lunarMonth":10,"lunarDay":1},
    variants: [],
    sources: ["ihchina-ccr"],
  },
  {
    name: "下元节",
    rule: {"ruleType":"lunar-month-day","lunarMonth":10,"lunarDay":15},
    variants: [],
    sources: ["ihchina-ccr","ihchina-hedong"],
  },
  {
    name: "腊八节",
    rule: {"ruleType":"lunar-month-day","lunarMonth":12,"lunarDay":8},
    variants: [],
    sources: ["ihchina-ccr","ihchina-hedong"],
  },
  {
    name: "小年（祭灶节）",
    rule: {"ruleType":"lunar-month-day","lunarMonth":12,"lunarDay":23},
    variants: [
      {
        variantId: "lunar-12-24",
        label: "腊月二十四（南方／民间口径）",
        rule: {"ruleType":"lunar-month-day","lunarMonth":12,"lunarDay":24},
        sources: ["cctv-xiaonian","ihchina-ccr","gmw-xiaonian"],
        encodedBasis: null,
      },
      {
        variantId: "lunar-12-25",
        label: "腊月二十五（沿湖、沿海水上人家「船五」口径）",
        rule: {"ruleType":"lunar-month-day","lunarMonth":12,"lunarDay":25},
        sources: ["kz-china"],
        encodedBasis: null,
      },
      {
        variantId: "lunar-01-15",
        label: "正月十五（海南部分地区、南京及其周边）",
        rule: {"ruleType":"lunar-month-day","lunarMonth":1,"lunarDay":15},
        sources: ["kz-china"],
        encodedBasis: null,
      },
      {
        variantId: "lunar-01-16",
        label: "正月十六（云南部分地区）",
        rule: {"ruleType":"lunar-month-day","lunarMonth":1,"lunarDay":16},
        sources: ["kz-china"],
        encodedBasis: null,
      },
      {
        variantId: "lunar-last-day",
        label: "除夕（西南和北方部分少数民族地区）",
        rule: {"ruleType":"lunar-last-day","lunarMonth":12},
        sources: ["kz-china"],
        encodedBasis: null,
      },
    ],
    sources: ["ihchina-ccr","cctv-xiaonian","gmw-xiaonian","kz-china"],
  },
  {
    name: "除夕",
    rule: {"ruleType":"lunar-last-day","lunarMonth":12},
    variants: [
      {
        variantId: "tujia-ganian",
        label: "土家族「过赶年」（比汉族提前一天）",
        rule: {"ruleType":"lunar-month-day-from-end","lunarMonth":12,"dayFromEnd":2},
        sources: ["ihchina-ccr"],
        encodedBasis: "fixture 记载土家族过赶年为腊月倒数第 2 日（大月为二十九、小月为二十八），即比除夕早一天（规则性事实，此处不复述原文）。出处 ihchina-ccr。",
      },
    ],
    sources: ["ihchina-ccr","gov-795","gov-513","gov-2013"],
  },
  {
    name: "清明节",
    rule: {"ruleType":"solar-term","solarTermName":"清明"},
    variants: [
      {
        variantId: "hanshi-previous-day",
        label: "寒食（清明前一日）",
        rule: {"ruleType":"solar-term","solarTermName":"清明","dayOffset":-1},
        sources: ["ihchina-ccr","gov-795","gov-513"],
        encodedBasis: null,
      },
    ],
    sources: ["ihchina-ccr","gov-795","gov-513","rmrb-jieqi"],
  },
  {
    name: "冬至节",
    rule: {"ruleType":"solar-term","solarTermName":"冬至"},
    variants: [],
    sources: ["rmrb-dongzhi","rmrb-jieqi","gov-795","gov-513"],
  },
];

/**
 * 闰月对节日的影响口径。
 *
 * 依据 docs/phenology-festivals-sources.md §3.5：闰月只改变节日在公历上的对应日期，
 * 不改变节日本身的农历月日口径；闰月出现重复月日时取第一个非闰月。
 */
export const LEAP_MONTH_POLICY = 'first-non-leap' as const;

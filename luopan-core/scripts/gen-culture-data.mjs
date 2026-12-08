// 由 test/fixtures/phenology-72.json 与 test/fixtures/festivals.json 生成引擎内置的文化数据。
//
// 许可驱动的取舍（依据 docs/phenology-festivals-sources.md §2.3 与 §3.8）：
//   候名与候的节气归属 —— 规则性事实，可商用（农博馆有条件可商用需保留出处；
//     海淀本为党政机关网站不适用著作权；lunar-javascript 为 MIT；古籍原文为公有领域）。
//   节日的 notes 与 variants[].note —— 内含央视网／光明网／科普中国／新华社／人民日报的
//     **逐字引语**，原文受著作权保护。**一律不写入引擎产物**，只保留规则字段与出处 id。
//     完整讨论见 docs/phenology-festivals-sources.md。
//
// 两条规则在 fixture 里只有引语、没有结构化字段，本脚本按出处编码为结构化规则，
// 并在 ENCODED_RULES 中逐条注明依据。
//
// 用法：node scripts/gen-culture-data.mjs
import { readFileSync, writeFileSync, mkdirSync } from 'node:fs';

const pheno = JSON.parse(readFileSync('test/fixtures/phenology-72.json', 'utf8'));
const fest = JSON.parse(readFileSync('test/fixtures/festivals.json', 'utf8'));

// ---- 结构不变量 ----
if (pheno.terms.length !== 24) throw new Error('期望 24 节气，实际 ' + pheno.terms.length);
let houCount = 0;
for (const t of pheno.terms) {
  if (t.hou.length !== 3) throw new Error('节气 ' + t.solarTerm + ' 不是 3 候');
  for (const h of t.hou) {
    if (!h.name) throw new Error('节气 ' + t.solarTerm + ' 第 ' + h.index + ' 候缺名');
    houCount++;
  }
}
if (houCount !== 72) throw new Error('期望 72 候，实际 ' + houCount);

// 节气视黄经必须与 src/astro/solar-terms.ts 的口径一致（每 15 度，春分 0 度）
const EXPECTED_LON = {
  春分: 0, 清明: 15, 谷雨: 30, 立夏: 45, 小满: 60, 芒种: 75,
  夏至: 90, 小暑: 105, 大暑: 120, 立秋: 135, 处暑: 150, 白露: 165,
  秋分: 180, 寒露: 195, 霜降: 210, 立冬: 225, 小雪: 240, 大雪: 255,
  冬至: 270, 小寒: 285, 大寒: 300, 立春: 315, 雨水: 330, 惊蛰: 345,
};
for (const t of pheno.terms) {
  if (EXPECTED_LON[t.solarTerm] !== t.solarLongitudeDeg) {
    throw new Error('节气 ' + t.solarTerm + ' 视黄经 ' + t.solarLongitudeDeg + ' 与引擎口径 ' + EXPECTED_LON[t.solarTerm] + ' 不符');
  }
}

// ---- 今本《时训解》的候→节气归属（与通行整理本不同）----
// 依据 docs/phenology-festivals-sources.md §2.5 与 fixture 的 systemNotes.shixunjie-received-order：
// 今本原文把「獭祭鱼／鸿雁来／草木萌动」系于惊蛰、「桃始华／仓庚鸣／鹰化为鸠」系于雨水，
// 「桐始华／田鼠化为鴽／虹始见」系于谷雨、「萍始生／鸣鸠拂其羽／戴胜降于桑」系于清明。
// 即相对通行整理本，雨水↔惊蛰、谷雨↔清明 两组候互换。
// 两个独立证人（中华典藏本、查字典诗词网本）逐字一致；本引擎两种口径并列，不裁定何者为正。
const RECEIVED_SWAP = { 雨水: '惊蛰', 惊蛰: '雨水', 谷雨: '清明', 清明: '谷雨' };

// ---- 节日：fixture 里只有引语、需结构化的规则 ----
const ENCODED_RULES = {
  'first-si-day-of-month-3': {
    ruleType: 'lunar-month-first-branch-day',
    lunarMonth: 3,
    branch: '巳',
    dayFrom: 1,
    dayTo: 10,
    basis: 'fixture 记载上巳节为农历三月上旬第一个巳日（规则性事实，此处不复述原文）。上旬取初一至初十；巳为地支第 6 位。注：地支 12 日一周，上旬可能整段无巳日，引擎会回退为该月第一个巳日并显式标记回退。出处 ihchina-hedong、ihchina-ccr。',
  },
  'tujia-ganian': {
    ruleType: 'lunar-month-day-from-end',
    lunarMonth: 12,
    dayFromEnd: 2,
    basis: 'fixture 记载土家族过赶年为腊月倒数第 2 日（大月为二十九、小月为二十八），即比除夕早一天（规则性事实，此处不复述原文）。出处 ihchina-ccr。',
  },
};

const RULE_TYPES = ['lunar-month-day', 'lunar-last-day', 'lunar-month-day-from-end', 'lunar-month-first-branch-day', 'solar-term'];

function normRule(raw, variantId) {
  const enc = variantId ? ENCODED_RULES[variantId] : undefined;
  const src = enc ?? raw;
  const ruleType = src.ruleType;
  if (!RULE_TYPES.includes(ruleType)) {
    throw new Error('未知 ruleType：' + ruleType + '（variantId=' + (variantId ?? '主口径') + '）');
  }
  const out = { ruleType };
  if (ruleType === 'lunar-month-day') {
    if (typeof src.lunarMonth !== 'number' || typeof src.lunarDay !== 'number') {
      throw new Error('lunar-month-day 缺 lunarMonth/lunarDay（variantId=' + (variantId ?? '主口径') + '）');
    }
    out.lunarMonth = src.lunarMonth;
    out.lunarDay = src.lunarDay;
  } else if (ruleType === 'lunar-last-day') {
    if (typeof src.lunarMonth !== 'number') throw new Error('lunar-last-day 缺 lunarMonth');
    out.lunarMonth = src.lunarMonth;
  } else if (ruleType === 'lunar-month-day-from-end') {
    out.lunarMonth = src.lunarMonth;
    out.dayFromEnd = src.dayFromEnd;
  } else if (ruleType === 'lunar-month-first-branch-day') {
    out.lunarMonth = src.lunarMonth;
    out.branch = src.branch;
    out.dayFrom = src.dayFrom;
    out.dayTo = src.dayTo;
  } else if (ruleType === 'solar-term') {
    if (typeof src.solarTermName !== 'string' || !src.solarTermName) throw new Error('solar-term 缺 solarTermName');
    out.solarTermName = src.solarTermName;
    if (typeof src.dayOffset === 'number') out.dayOffset = src.dayOffset;
  }
  return out;
}

// ---- 写 phenology ----
const PL = [];
PL.push('/**');
PL.push(' * 七十二候（生成物，勿手改）。');
PL.push(' *');
PL.push(' * 生成脚本：scripts/gen-culture-data.mjs；来源与许可见 docs/phenology-festivals-sources.md。');
PL.push(' *');
PL.push(' * 候名为规则性事实，可商用：主形据全国农业展览馆《二十四节气与七十二物候》');
PL.push(' *（有条件可商用，需保留出处）；异文来自 lunar-javascript（MIT）、海淀区委老干部局');
PL.push(' *（党政机关网站，不适用著作权）、《礼记·月令》与《逸周书·时训解》（公有领域古籍）。');
PL.push(' *');
PL.push(' * 物候类别（气象／植物／动物／农事）各来源均未逐候给出，一律为 null，不自编。');
PL.push(' */');
PL.push('');
PL.push('export interface HouVariant {');
PL.push('  readonly name: string;');
PL.push('  /** 该写法的出处系统说明 */');
PL.push('  readonly system: string;');
PL.push('  /** 来源 id，对应 docs/phenology-festivals-sources.md §2.3 */');
PL.push('  readonly sourceId: string;');
PL.push('}');
PL.push('');
PL.push('export interface Hou {');
PL.push('  /** 候序 1..3（初候／二候／三候） */');
PL.push('  readonly index: number;');
PL.push('  /** 候名主形 */');
PL.push('  readonly name: string;');
PL.push('  /** 物候类别；各来源均未给出，恒为 null */');
PL.push('  readonly category: null;');
PL.push('  /** 各本异文，未裁定何者为正 */');
PL.push('  readonly variants: readonly HouVariant[];');
PL.push('}');
PL.push('');
PL.push('export interface HouTerm {');
PL.push('  readonly solarTerm: string;');
PL.push('  /** 该节气的太阳视黄经（度），与 src/astro/solar-terms.ts 口径一致 */');
PL.push('  readonly solarLongitudeDeg: number;');
PL.push('  readonly hou: readonly [Hou, Hou, Hou];');
PL.push('}');
PL.push('');
PL.push('/** 主形来源 id */');
PL.push("export const HOU_MAIN_SOURCE_ID = 'niam' as const;");
PL.push('');
PL.push('/**');
PL.push(' * 通行整理本的 24 节气 × 3 候（主表）。');
PL.push(' *');
PL.push(' * 另有「今本《时训解》」归属，见 RECEIVED_ORDER_SWAP：相对本表，');
PL.push(' * 雨水↔惊蛰、谷雨↔清明 两组候互换。两种口径并列，引擎不裁定何者为正。');
PL.push(' */');
PL.push('export const HOU_TERMS: readonly HouTerm[] = [');
for (const t of pheno.terms) {
  PL.push('  {');
  PL.push('    solarTerm: ' + JSON.stringify(t.solarTerm) + ',');
  PL.push('    solarLongitudeDeg: ' + t.solarLongitudeDeg + ',');
  PL.push('    hou: [');
  for (const h of t.hou) {
    PL.push('      {');
    PL.push('        index: ' + h.index + ',');
    PL.push('        name: ' + JSON.stringify(h.name) + ',');
    PL.push('        category: null,');
    if (!h.variants || h.variants.length === 0) {
      PL.push('        variants: [],');
    } else {
      PL.push('        variants: [');
      for (const v of h.variants) {
        PL.push('          { name: ' + JSON.stringify(v.name) + ', system: ' + JSON.stringify(v.system) + ', sourceId: ' + JSON.stringify(v.sourceId) + ' },');
      }
      PL.push('        ],');
    }
    PL.push('      },');
  }
  PL.push('    ],');
  PL.push('  },');
}
PL.push('];');
PL.push('');
PL.push('/**');
PL.push(' * 今本《逸周书·时训解》的候→节气归属，与通行整理本的差异。');
PL.push(' *');
PL.push(' * 键为通行本节气名，值为今本该组候所系的节气名。');
PL.push(' * 依据 docs/phenology-festivals-sources.md §2.5（中华典藏本与查字典诗词网本逐字一致）。');
PL.push(' */');
PL.push('export const RECEIVED_ORDER_SWAP: Readonly<Record<string, string>> = ' + JSON.stringify(RECEIVED_SWAP) + ';');
PL.push('');

// ---- 写 festivals ----
const FL = [];
FL.push('/**');
FL.push(' * 传统节日（生成物，勿手改）。');
FL.push(' *');
FL.push(' * 生成脚本：scripts/gen-culture-data.mjs；来源与许可见 docs/phenology-festivals-sources.md。');
FL.push(' *');
FL.push(' * **不含任何媒体原文摘录**：fixture 的 notes 与 variants[].note 内含央视网／光明网／');
FL.push(' * 科普中国／新华社／人民日报的逐字引语，原文受著作权保护，一律不写入本产物。');
FL.push(' * 只保留规则字段与出处 id。');
FL.push(' */');
FL.push('');
FL.push('export type FestivalRuleType =');
for (const rt of RULE_TYPES) FL.push("  | '" + rt + "'");
FL.push('  ;');
FL.push('');
FL.push('export interface FestivalRule {');
FL.push('  readonly ruleType: FestivalRuleType;');
FL.push('  /** 农历月（1..12）；solar-term 时无 */');
FL.push('  readonly lunarMonth?: number;');
FL.push('  /** 农历日；lunar-month-day 时必填 */');
FL.push('  readonly lunarDay?: number;');
FL.push('  /** lunar-month-day-from-end：从该月末尾倒数第几日（1 = 最后一日） */');
FL.push('  readonly dayFromEnd?: number;');
FL.push('  /** lunar-month-first-branch-day：地支名 */');
FL.push('  readonly branch?: string;');
FL.push('  /** lunar-month-first-branch-day：搜索起始农历日（含） */');
FL.push('  readonly dayFrom?: number;');
FL.push('  /** lunar-month-first-branch-day：搜索结束农历日（含） */');
FL.push('  readonly dayTo?: number;');
FL.push('  /** solar-term：节气名 */');
FL.push('  readonly solarTermName?: string;');
FL.push('  /** solar-term：相对节气当日的偏移日数（寒食为 -1） */');
FL.push('  readonly dayOffset?: number;');
FL.push('}');
FL.push('');
FL.push('export interface FestivalVariant {');
FL.push('  readonly variantId: string;');
FL.push('  readonly label: string;');
FL.push('  readonly rule: FestivalRule;');
FL.push('  /** 出处 id */');
FL.push('  readonly sources: readonly string[];');
FL.push('  /** 若该规则由生成器按引语编码而非 fixture 直接给出，这里写明依据 */');
FL.push('  readonly encodedBasis: string | null;');
FL.push('}');
FL.push('');
FL.push('export interface FestivalDatum {');
FL.push('  readonly name: string;');
FL.push('  readonly rule: FestivalRule;');
FL.push('  /** 各口径变体，未裁定何者为正 */');
FL.push('  readonly variants: readonly FestivalVariant[];');
FL.push('  /** 出处 id */');
FL.push('  readonly sources: readonly string[];');
FL.push('}');
FL.push('');
FL.push('export const FESTIVALS: readonly FestivalDatum[] = [');
for (const f of fest.festivals) {
  const mainRule = normRule(f, null);
  FL.push('  {');
  FL.push('    name: ' + JSON.stringify(f.name) + ',');
  FL.push('    rule: ' + JSON.stringify(mainRule) + ',');
  if (!f.variants || f.variants.length === 0) {
    FL.push('    variants: [],');
  } else {
    FL.push('    variants: [');
    for (const v of f.variants) {
      const enc = ENCODED_RULES[v.variantId];
      const rule = normRule(v, v.variantId);
      FL.push('      {');
      FL.push('        variantId: ' + JSON.stringify(v.variantId) + ',');
      FL.push('        label: ' + JSON.stringify(v.label) + ',');
      FL.push('        rule: ' + JSON.stringify(rule) + ',');
      FL.push('        sources: ' + JSON.stringify(v.sources ?? []) + ',');
      FL.push('        encodedBasis: ' + (enc ? JSON.stringify(enc.basis) : 'null') + ',');
      FL.push('      },');
    }
    FL.push('    ],');
  }
  FL.push('    sources: ' + JSON.stringify(f.sources ?? []) + ',');
  FL.push('  },');
}
FL.push('];');
FL.push('');
FL.push('/**');
FL.push(' * 闰月对节日的影响口径。');
FL.push(' *');
FL.push(' * 依据 docs/phenology-festivals-sources.md §3.5：闰月只改变节日在公历上的对应日期，');
FL.push(' * 不改变节日本身的农历月日口径；闰月出现重复月日时取第一个非闰月。');
FL.push(' */');
FL.push("export const LEAP_MONTH_POLICY = 'first-non-leap' as const;");
FL.push('');

// 许可自检：产物里不得出现媒体原文的逐字引语标记。
for (const [id, enc] of Object.entries(ENCODED_RULES)) {
  if (/[「」“”]/.test(enc.basis)) {
    throw new Error('ENCODED_RULES[' + id + '] 的 basis 含逐字引语标记，按许可要求不得写入产物');
  }
}

mkdirSync('src/culture/data', { recursive: true });
writeFileSync('src/culture/data/phenology.ts', PL.join('\n'));
writeFileSync('src/culture/data/festivals.ts', FL.join('\n'));

const variantTotal = pheno.terms.reduce((s, t) => s + t.hou.reduce((s2, h) => s2 + (h.variants ? h.variants.length : 0), 0), 0);
const houWithVariants = pheno.terms.reduce((s, t) => s + t.hou.filter((h) => h.variants && h.variants.length).length, 0);
console.log('物候：24 节气 × 3 候 = 72 候；含异文 ' + houWithVariants + ' 候，异文条目 ' + variantTotal + ' 条');
console.log('节日：' + fest.festivals.length + ' 条；变体合计 ' + fest.festivals.reduce((s, f) => s + (f.variants ? f.variants.length : 0), 0) + ' 条；其中生成器编码 ' + Object.keys(ENCODED_RULES).length + ' 条');
console.log('已写入 src/culture/data/phenology.ts 与 src/culture/data/festivals.ts');
/**
 * 结构化导出 schema（v1）。
 *
 * 设计目标：让任何一次计算结果在离开引擎之后仍然是**可复核**的 ——
 * 口径、ΔT 可靠性、数据来源与许可、免责标注必须随结果一起走，
 * 而不是留在代码默认值里。
 *
 * 三条硬约束：
 *   1. ΔT 必须显式。不适用时也要写明原因，不允许静默缺字段。
 *   2. 来源许可逐条标注，未核实的必须标 'unverified'，不允许默认当作可商用。
 *   3. 导出边界拦截吉凶断言类字段（见 FORBIDDEN_PAYLOAD_KEYS），
 *      把「不做吉凶断言」这条产品红线落到可执行的代码上。
 *
 * 本模块只做数据封装与校验，不含任何吉凶判断。
 */

import type { DeltaTSource } from '../astro/time.ts';

/** 本文件实现的 schema 版本。读取方应按 major 版本判断兼容性。 */
export const SCHEMA_VERSION = '1.0.0' as const;
/** 引擎标识，随导出写出，便于追溯是哪个实现产出的 */
export const ENGINE_ID = 'luopan-core' as const;

/** 导出种类 */
export type ExportKind =
  | 'compass-reading'
  | 'wmm'
  | 'true-solar-time'
  | 'solar-terms'
  | 'lunar-date'
  | 'bazi'
  | 'moon-phase'
  | 'sun-times'
  | 'sun-horizontal'
  | 'mansion'
  | 'floor-plan'
  | 'wall-sunlight'
  | 'phenology'
  | 'festival'
  | 'liuyao'
  | 'luban'
  | 'qimen'
  | 'sun-path'
  | 'fengshui-layout';

export const EXPORT_KINDS: readonly ExportKind[] = [
  'compass-reading',
  'wmm',
  'true-solar-time',
  'solar-terms',
  'lunar-date',
  'bazi',
  'moon-phase',
  'sun-times',
  'sun-horizontal',
  'mansion',
  'floor-plan',
  'wall-sunlight',
  'phenology',
  'festival',
  'liuyao',
  'luban',
  'qimen',
  'sun-path',
  'fengshui-layout',
];

// --------------------------------------------------------------------------
// 免责标注
// --------------------------------------------------------------------------

/**
 * 每份导出都必须原样携带的免责标注。
 *
 * 这不是装饰性文案：它对应产品硬规则 —— 不做吉凶断言、不预测、不改运；
 * AI 只做计算与解释，不做判断。
 */
export const REQUIRED_DISCLAIMERS: readonly string[] = [
  '本结果为天文与历法计算，不含吉凶断言、预测或改运建议。',
  'AI 生成，文化参考。AI 只做计算与解释，不做判断，不回答人生决策类问题。',
  '口径与数据来源见 conventions、deltaT 与 provenance 字段；口径不同结果不同。',
  '磁偏角数据来源为 NOAA WMM2025，本产品与 NOAA 无关联，未获其背书。',
];

// --------------------------------------------------------------------------
// ΔT
// --------------------------------------------------------------------------

export interface DeltaTEntry {
  /** 该 ΔT 对应哪一项，例如「立春」「整年」「太阳位置」 */
  readonly label: string;
  /** ΔT = TT − UT1（秒） */
  readonly seconds: number;
  readonly source: DeltaTSource;
  readonly reliable: boolean;
  /** 不确定性上界（秒）；外推情形无依据时为 null */
  readonly uncertaintySeconds: number | null;
}

export interface DeltaTExport {
  /** 该种类是否涉及 ΔT */
  readonly applicable: boolean;
  /** applicable=false 时必填，说明为什么不适用的 */
  readonly notApplicableReason: string | null;
  /** 逐项 ΔT；applicable=false 时必须为空数组 */
  readonly entries: readonly DeltaTEntry[];
  /** 所有条目都可靠时为 true */
  readonly allReliable: boolean;
  /** 存在不可靠条目时的告警文本；全部可靠时为 null */
  readonly warning: string | null;
}

/** 构造「不涉及 ΔT」的声明，reason 不能为空。 */
export function deltaTNotApplicable(reason: string): DeltaTExport {
  if (reason.trim().length === 0) {
    throw new Error('ΔT 不适用时必须写明原因');
  }
  return {
    applicable: false,
    notApplicableReason: reason,
    entries: [],
    allReliable: true,
    warning: null,
  };
}

/**
 * 由一组 ΔT 条目构造导出块，并在信封层汇总可靠性。
 *
 * 只要有一条不可靠，allReliable 即为 false 并给出告警；
 * 告警不编造不确定性数字，只陈述事实。
 */
export function deltaTFromEntries(entries: readonly DeltaTEntry[]): DeltaTExport {
  if (entries.length === 0) {
    throw new Error('ΔT 适用时至少要有一条记录；确实不适用请用 deltaTNotApplicable');
  }
  const unreliable = entries.filter((e) => !e.reliable);
  let warning: string | null = null;
  if (unreliable.length > 0) {
    const labels = unreliable.map((e) => e.label).join('、');
    const bounded = unreliable.filter((e) => e.uncertaintySeconds !== null);
    warning =
      'ΔT 不可靠（' + labels + '）：' +
      '涉及的时刻由外推得到，不确定性无依据上界，相关结果应视为「不确定」。' +
      (bounded.length > 0
        ? '其中 ' + bounded.length + ' 项有上界（' + bounded.map((e) => e.uncertaintySeconds + ' 秒').join('、') + '）。'
        : '');
  }
  return {
    applicable: true,
    notApplicableReason: null,
    entries,
    allReliable: unreliable.length === 0,
    warning,
  };
}

// --------------------------------------------------------------------------
// 来源与许可
// --------------------------------------------------------------------------

export type CommercialUse = 'cleared' | 'not-cleared' | 'unverified';

export interface ProvenanceEntry {
  readonly id: string;
  readonly title: string;
  readonly licence: string;
  readonly commercialUse: CommercialUse;
  /** 署名要求、使用限制或未核实的具体原因 */
  readonly note: string;
}

/**
 * 数据来源登记表。
 *
 * 凡 'unverified' 的条目都必须在导出里原样出现 —— 专业用户需要知道哪些数据的
 * 可商用性还没核实，不能靠默认值掩盖。
 */
export const PROVENANCE: Record<string, ProvenanceEntry> = {
  'noaa-wmm2025': {
    id: 'noaa-wmm2025',
    title: 'NOAA World Magnetic Model 2025',
    licence: '公有领域（NOAA 原文：The WMM source code is in the public domain and not licensed or under copyright.）',
    commercialUse: 'cleared',
    note: '系数文件取自 pygeomag 自带的 WMM_2025.COF（MIT）。本产品与 NOAA 无关联，不得暗示其背书。',
  },
  'usno-deltat': {
    id: 'usno-deltat',
    title: 'USNO ΔT 实测表（maia.usno.navy.mil/ser7）',
    licence: '未核实',
    commercialUse: 'unverified',
    note: '数据取自 USNO 公开页面，许可条款未核实；分发前需确认。',
  },
  'iers-eop-c04': {
    id: 'iers-eop-c04',
    title: 'IERS EOP 20 C04（UT1−UTC，hpiers.obspm.fr）',
    licence: '未核实',
    commercialUse: 'unverified',
    note:
      '用于 1972-01 ~ 1973-01 的 13 个月首 ΔT 补点。文件头给出的说明页 ' +
      'https://hpiers.obspm.fr/eoppc/eop/eopc04/eopc04.txt 返回 404，未取得使用条款原文；分发前需确认。',
  },
  'iers-leap-second': {
    id: 'iers-leap-second',
    title: 'IERS Leap_Second.dat（TAI−UTC，hpiers.obspm.fr）',
    licence: '未核实',
    commercialUse: 'unverified',
    note: '与 EOP C04 一起用于同一批补点；使用条款未核实，分发前需确认。',
  },
  'vsop87d': {
    id: 'vsop87d',
    title: 'VSOP87D 地球级数（IMCCE）',
    licence: '公有领域',
    commercialUse: 'cleared',
    note: '行星理论级数，公开算法与系数。',
  },
  'iau-precession-nutation': {
    id: 'iau-precession-nutation',
    title: 'IAU 1976 岁差 / IAU 1980 章动（Meeus 第 21、22 章）',
    licence: '公开算法',
    commercialUse: 'cleared',
    note: '算法与系数公开，实现见 src/astro/precession.ts 与 nutation.ts。',
  },
  'hipparcos': {
    id: 'hipparcos',
    title: 'Hipparcos 星表（ESA 1997，VizieR I/239/hip_main）',
    licence: 'ESA 自由使用，需注明来源',
    commercialUse: 'cleared',
    note: '署名要求：须注明数据来自 Hipparcos 星表。',
  },
  'bsc5': {
    id: 'bsc5',
    title: 'Bright Star Catalogue 5th Rev. Ed.（VizieR V/50）',
    licence: '公有领域（耶鲁免费分发）',
    commercialUse: 'cleared',
    note: '经 VizieR 访问需注明来源；赤经仅到 0.1s 时、赤纬仅到 1 角秒，只作交叉核对。',
  },
  'd3-celestial': {
    id: 'd3-celestial',
    title: 'd3-celestial 中文星官名与距星对应关系',
    licence: 'BSD-3-Clause（Copyright (c) 2015 Olaf Frohn）',
    commercialUse: 'cleared',
    note: '再分发须保留版权声明与免责条款。',
  },
  'hko-lunar': {
    id: 'hko-lunar',
    title: '香港天文台农历对照表与月相数据',
    licence: '未核实',
    commercialUse: 'unverified',
    note: '仅作验证门禁基准，未进入引擎产物；其可商用性未核实。',
  },
  'zijinshan': {
    id: 'zijinshan',
    title: '紫金山天文台历书数据（GB/T 33661-2017 第 7.4 条指定的历史段依据）',
    licence: '未核实',
    commercialUse: 'unverified',
    note: '仅作验证门禁基准，未进入引擎产物；其可商用性未核实。',
  },
  'zanggan': {
    id: 'zanggan',
    title: '地支藏干表',
    licence: 'MIT（两个开源库逐支一致）',
    commercialUse: 'cleared',
    note: '无国标依据；存在 4 种排序变体，引擎取「本气 → 中气 → 余气」并在 conventions 中写明。',
  },
  'jingfang-najia': {
    id: 'jingfang-najia',
    title: '京房纳甲 / 六亲 / 世应 / 六神 / 伏神口诀（《京氏易传》《火珠林》等公有领域古籍通行准则）',
    licence: '公有领域古籍',
    commercialUse: 'cleared',
    note: '起卦与装卦口诀为公开通行准则，无国标依据；引擎在 conventions 中逐条回显所取口径，且只做起卦与装卦、不做吉凶断言。',
  },
  'meihua-yishu': {
    id: 'meihua-yishu',
    title: '《梅花易数》时间起卦 / 数字起卦 / 体用互变（公有领域古籍）',
    licence: '公有领域古籍',
    commercialUse: 'cleared',
    note: '取数口径各通行本略有出入（如闰月是否另加数），引擎取「闰月按本月月号计入」并在 conventions 中写明。',
  },
  'luban-chi': {
    id: 'luban-chi',
    title: '鲁班尺（门公尺）/ 丁兰尺（阴尺）刻度（《鲁班经》《阳宅十书》等公有领域古籍与民间通行整理本）',
    licence: '公有领域古籍',
    commercialUse: 'cleared',
    note:
      '八格/十格及三十二/四十小格、各尺长门派均为公开通行说法，无国标依据；各通行本在小格名字面与尺长口径上略有出入，' +
      '引擎把门派尺长做成可切换口径并在 conventions 中回显，且只做尺段刻度换算、不做吉凶断言。',
  },
  'qimen-dunjia-guji': {
    id: 'qimen-dunjia-guji',
    title: '奇门遁甲排局口诀（《烟波钓叟歌》《奇门遁甲统宗》《御定星历考原》等公有领域古籍通行准则）',
    licence: '公有领域古籍',
    commercialUse: 'cleared',
    note:
      '六甲符首、六旬空亡、九星本位、八门本位与飞布、阴阳八神、二十四节气三元局数、拆补/符头两法定局均为公开通行口诀，无国标依据；' +
      '各通行本在符头法起局与置闰触发上略有出入，引擎把定局法做成可切换口径并在 conventions 中回显，且只做排局、不做格局吉凶与旺相休囚判断。' +
      '对拍用的 qimen-dunjia（MIT）仅作验证门禁基准，未进入引擎产物。',
  },
  'bazhai-xuankong-guji': {
    id: 'bazhai-xuankong-guji',
    title: '八宅 / 玄空排盘口诀（《八宅明镜》《阳宅三要》《沈氏玄空学》等公有领域古籍通行本）',
    licence: '公有领域古籍',
    commercialUse: 'cleared',
    note:
      '大游年歌、命卦年数字根法、三元九运、洛书飞泊与山向星下卦等均为公开通行口诀，无国标依据；' +
      '各家在立极口径、替卦与五黄入中的顺逆裁定上略有出入，引擎把可切换口径写进 conventions 并如实回显，' +
      '且只做排盘（某宫落某星）与术语史释义、不做吉凶旺衰断言、不给布局建议。',
  },
  'yizhoushu': {
    id: 'yizhoushu',
    title: '《逸周书·时训解》七十二候',
    licence: '公有领域古籍',
    commercialUse: 'cleared',
    note: '今本与通行本在惊蛰/雨水、谷雨/清明顺序上相反；23 条字形与用词差异未裁定，见 variants 字段。',
  },
  // ---- 文化内容化（七十二候 / 传统节日）----
  // 许可判断一律从保守：凡是「页面有版权声明但未取得明示授权」的来源都标 unverified，
  // 由 scripts/gate-export.mjs 的待核清单逐项暴露给发布前的人工确认。
  niam: {
    id: 'niam',
    title: '全国农业展览馆（中国农业博物馆）《二十四节气与七十二物候》',
    licence: '页面版权声明为「Copyright Reserved © 2017 全国农业展览馆 中国农业博物馆 版权所有」，非 CC / 非开源；未取得明示授权',
    commercialUse: 'unverified',
    note: '本项目只取候名与节气归属（规则性事实，且候名本身是公有领域古籍短语），不复制其散文文字；但「有条件可商用」是本项目的研究判断，未取得书面授权，分发前需确认。',
  },
  'hd-gov': {
    id: 'hd-gov',
    title: '中共海淀区委老干部局《每年四个季度 十二个月份 二十四节气 七十二物候》',
    licence: '党政机关网站；是否属《著作权法》第五条不适用著作权的范围未核实',
    commercialUse: 'unverified',
    note: '本项目文档曾判断其依《著作权法》第五条不适用著作权，但该条只列举法律法规与国家机关公文、单纯事实消息等，是否覆盖此类科普文章未核实；本项目只取候名字形（古籍公有领域短语）作第二份独立整理本。',
  },
  'lunar-js': {
    id: 'lunar-js',
    title: 'lunar-javascript v1.7.8（LunarUtil.WU_HOU / JIE_QI）',
    licence: 'MIT License',
    commercialUse: 'cleared',
    note: '再分发须保留版权与许可声明；仅用于生成候名异文（现代通用字形）。',
  },
  'liji-yueling': {
    id: 'liji-yueling',
    title: '《礼记·月令》（中国孔子网 / 尼山世界儒学中心白文本）',
    licence: '公有领域古籍',
    commercialUse: 'cleared',
    note: '只取古籍原文短语作候名异文，不搬运该页的译文、注释与题解；建议标注书名与出处。',
  },
  'yizhou-dc': {
    id: 'yizhou-dc',
    title: '《逸周书·时训解》（中华典藏本页面的原文部分）',
    licence: '古籍原文为公有领域；该页题解／译文／注释受版权保护',
    commercialUse: 'cleared',
    note: '只取古籍原文短语作候名异文；页面译文与注释不得搬运，仅作核对。',
  },
  'ihchina-ccr': {
    id: 'ihchina-ccr',
    title: '中国非物质文化遗产网（中国非物质文化遗产数字博物馆）传统节日条目',
    licence: '机构网站，许可条款未核实',
    commercialUse: 'unverified',
    note: '只提取节日的规则性事实（农历月日等）与出处，未复制原文段落；分发前需确认其使用条款。',
  },
  'ihchina-hedong': {
    id: 'ihchina-hedong',
    title: '中国非物质文化遗产网 河东地区传统节日条目',
    licence: '机构网站，许可条款未核实',
    commercialUse: 'unverified',
    note: '只提取规则性事实（含上巳节「三月上旬第一个巳日」这一规则），未复制原文段落；分发前需确认其使用条款。',
  },
  'gov-795': {
    id: 'gov-795',
    title: '国务院令第795号《全国年节及纪念日放假办法》（2024 年第四次修订）',
    licence: '行政法规，依《著作权法》第五条第一项不适用著作权',
    commercialUse: 'cleared',
    note: '只用于佐证春节、端午节、中秋节、除夕等节日的农历月日口径与现行放假安排一致，不涉及任何文案引用。',
  },
  'gov-513': {
    id: 'gov-513',
    title: '国务院令第513号《全国年节及纪念日放假办法》（2007 年第二次修订）',
    licence: '行政法规，依《著作权法》第五条第一项不适用著作权',
    commercialUse: 'cleared',
    note: '历史沿革依据，只佐证节日的农历月日口径。',
  },
  'gov-2013': {
    id: 'gov-2013',
    title: '《全国年节及纪念日放假办法》（2013 年第三次修订）',
    licence: '行政法规，依《著作权法》第五条第一项不适用著作权',
    commercialUse: 'cleared',
    note: '历史沿革依据，只佐证节日的农历月日口径。',
  },
  'cctv-xiaonian': {
    id: 'cctv-xiaonian',
    title: '央视网 小年（祭灶节）日期口径报道',
    licence: '媒体文章，原文受著作权保护',
    commercialUse: 'unverified',
    note: '只提取规则性事实（腊月二十三／二十四等日期口径），未复制原文段落；如需在产品内展示引文须另行取得授权。',
  },
  'gmw-xiaonian': {
    id: 'gmw-xiaonian',
    title: '光明网 小年（祭灶节）日期口径报道',
    licence: '媒体文章，原文受著作权保护',
    commercialUse: 'unverified',
    note: '只提取规则性事实，未复制原文段落；如需展示引文须另行取得授权。',
  },
  'kz-china': {
    id: 'kz-china',
    title: '科普中国网 传统节日日期口径文章',
    licence: '媒体/机构文章，原文受著作权保护',
    commercialUse: 'unverified',
    note: '只提取规则性事实（腊月二十五、正月十五/十六、除夕等口径），未复制原文段落；该站直连抓取受阻，内容经搜索引擎索引取得，引用前建议人工复核。',
  },
  'xinhua-runwu': {
    id: 'xinhua-runwu',
    title: '新华社 端午节日期口径报道',
    licence: '媒体文章，原文受著作权保护',
    commercialUse: 'unverified',
    note: '只提取规则性事实（农历五月初五），未复制原文段落。',
  },
  'xinhua-runyue': {
    id: 'xinhua-runyue',
    title: '新华社 端午节/中秋节日期口径报道',
    licence: '媒体文章，原文受著作权保护',
    commercialUse: 'unverified',
    note: '只提取规则性事实（农历五月初五、八月十五），未复制原文段落。',
  },
  'rmrb-jieqi': {
    id: 'rmrb-jieqi',
    title: '人民日报客户端《中秋遇见国庆，邂逅还是邀约?》',
    licence: '党报媒体，版权归人民日报社',
    commercialUse: 'unverified',
    note: '只引用事实与规则（节气与视黄经对应、中秋农历月日），未复制原文段落。',
  },
  'rmrb-dongzhi': {
    id: 'rmrb-dongzhi',
    title: '人民日报客户端《致敬冬至》',
    licence: '党报媒体，版权归人民日报社',
    commercialUse: 'unverified',
    note: '只引用事实与规则（冬至 = 视黄经 270 度），未复制原文段落。',
  },
  'stellarium': {
    id: 'stellarium',
    title: 'Stellarium 中国星官表（skychultures/chinese/description.md）',
    licence: 'GPL-2.0',
    commercialUse: 'not-cleared',
    note: '不进入引擎产物、不作为门禁基准、不可随闭源 App 分发；仅可作为需自备源文件的离线核对。',
  },
};

/** 按 id 取来源条目；id 不存在时抛错，避免导出里出现凭空捏造的来源。 */
export function provenanceOf(id: string): ProvenanceEntry {
  const e = PROVENANCE[id];
  if (e === undefined) {
    throw new Error('未知的数据来源 id：' + id + '；请先在 PROVENANCE 中登记');
  }
  return e;
}

/** 取一组来源条目。 */
export function provenanceList(ids: readonly string[]): readonly ProvenanceEntry[] {
  return ids.map(provenanceOf);
}

// --------------------------------------------------------------------------
// 输入回显与个人信息
// --------------------------------------------------------------------------

export interface ExportInput {
  /** 该输入是否含个人信息（如生辰、出生地）。用于分享前判断是否需要脱敏。 */
  readonly containsPersonalData: boolean;
  /** 逐项输入。键名由各 builder 决定。 */
  readonly fields: Readonly<Record<string, string | number | boolean | null>>;
}

// --------------------------------------------------------------------------
// 信封
// --------------------------------------------------------------------------

export interface ExportEnvelope {
  readonly schemaVersion: string;
  readonly engine: string;
  readonly kind: ExportKind;
  /**
   * 导出时刻（UTC 毫秒）。**必须由调用方传入**，不取系统时钟 ——
   * 这样同一输入可以导出逐字节相同的结果，便于复核与比对。
   */
  readonly generatedAtUtcMs: number;
  readonly input: ExportInput;
  /** 口径说明。键名由各 builder 决定，但必须非空。 */
  readonly conventions: Readonly<Record<string, string | number | boolean | null>>;
  readonly deltaT: DeltaTExport;
  readonly provenance: readonly ProvenanceEntry[];
  readonly disclaimers: readonly string[];
  /** 该次计算触发的注意事项；没有则为空数组 */
  readonly notes: readonly string[];
  /** 是否已脱敏 */
  readonly redacted: boolean;
  /** 载荷本体，结构由 kind 决定 */
  readonly payload: unknown;
}

// --------------------------------------------------------------------------
// 禁用字段
// --------------------------------------------------------------------------

/**
 * 载荷里禁止出现的键名（大小写不敏感，按子串匹配）。
 *
 * 用来把「绝不做吉凶断言 / 预测 / 改运文案」这条产品红线落到导出边界：
 * 一旦有模块往载荷里塞了这类字段，导出直接失败，而不是等审核发现。
 *
 * 这是键名层面的机械检查，不能替代内容审核 —— 它拦不住改用中性键名
 * （例如 verdict）承载吉凶判断的情况。
 */
export const FORBIDDEN_PAYLOAD_KEYS: readonly string[] = [
  'fortune',
  'auspicious',
  'ominous',
  'lucky',
  'unlucky',
  'prediction',
  'forecast',
  'divination',
  'verdict',
  'judgement',
  'judgment',
  'remedy',
  'blessing',
  'curse',
  'destiny',
  'fate',
  'karma',
  '吉凶',
  '运势',
  '预测',
  '改运',
  '转运',
  '命理',
  '占卜',
  '风水判断',
];
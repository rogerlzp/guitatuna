// 引擎完整性门禁：统一入口、零运行时依赖、默认口径冻结、门面不改变行为。
//
// 这条门禁不查天文精度（那由各对拍门禁负责），只查**结构与约定**：
//   A 门面可导入且导出齐全
//   B 引擎清单里的模块与门禁脚本都真实存在
//   C 运行时零依赖：dependencies 为空，验证库只在 devDependencies
//   D src/ 不得 import 验证库或 node: 内置模块；相对 import 必须指向存在的文件
//   E 关键符号在门面上确实可达（防止 export * 因命名冲突被静默丢弃）
//   F 默认口径未被悄悄改动（改动即失败；这些默认值目前仍属待用户裁定项）
//   G 门面不改变行为：dailyAlmanac 的每个子结果与直接调用逐项深度相等
//   H 门面回显的口径与各模块实际生效值一致
//   I 口径确实透传：换口径结果随之改变，且 conventions 如实记录
//
// 判定型：任何一项不通过即 process.exit(1)。
//
// 用法：node scripts/gate-engine.mjs
import { readFileSync, readdirSync, existsSync } from 'node:fs';
import { isDeepStrictEqual } from 'node:util';
import { fileURLToPath } from 'node:url';
import { dirname, join } from 'node:path';
import * as engine from '../src/index.ts';
import { lunarDateFromUtc, dayNumberOfJdUtc } from '../src/cal/lunar.ts';
import { houAt } from '../src/culture/phenology.ts';
import { festivalsOnDay } from '../src/culture/festivals.ts';
import { moonPhaseAt } from '../src/astro/moon.ts';
import { sunMansion } from '../src/astro/mansions.ts';
import { jieBracketAround } from '../src/astro/solar-terms.ts';
import { utcMsToJd, jdUtcToJde } from '../src/astro/time.ts';
import { bazi } from '../src/cal/ganzhi.ts';

const here = dirname(fileURLToPath(import.meta.url));
const root = join(here, '..');

const failures = [];
function check(name, pass, detail) {
  console.log((pass ? '  PASS  ' : '  FAIL  ') + name);
  console.log('        ' + detail);
  if (!pass) failures.push(name + '：' + detail);
}

// A. 门面可导入且导出齐全
const exportNames = Object.keys(engine);
check(
  'A 门面可导入',
  exportNames.length > 100,
  'src/index.ts 导出 ' + exportNames.length + ' 个符号' +
    (exportNames.length > 100 ? '' : '，少于预期的 100 个，疑似再导出被截断'),
);

// B. 引擎清单：模块与门禁脚本都存在
{
  const bad = [];
  const paths = engine.ENGINE_MANIFEST.paths;
  if (paths.length !== 5) bad.push('清单应含 5 条路径，实际 ' + paths.length);
  let modules = 0;
  let gates = 0;
  for (const p of paths) {
    if (!p.id || !p.title) bad.push('路径缺 id 或 title');
    for (const m of p.modules) {
      modules += 1;
      if (!existsSync(join(root, m))) bad.push('模块不存在：' + m);
    }
    for (const g of p.gates) {
      gates += 1;
      if (!existsSync(join(root, g))) bad.push('门禁脚本不存在：' + g);
    }
    if (p.gates.length === 0) bad.push(p.title + ' 没有任何门禁');
  }
  check(
    'B 引擎清单完整',
    bad.length === 0,
    bad.length === 0
      ? paths.length + ' 条路径、' + modules + ' 个模块、' + gates + ' 个门禁脚本全部存在'
      : bad.join(' | '),
  );
}

// C. 运行时零依赖
{
  const pkg = JSON.parse(readFileSync(join(root, 'package.json'), 'utf8'));
  const deps = Object.keys(pkg.dependencies ?? {});
  const dev = Object.keys(pkg.devDependencies ?? {});
  const bad = [];
  if (deps.length !== 0) bad.push('dependencies 非空：' + deps.join('、'));
  for (const lib of ['astronomia', 'lunar-javascript', 'astronomy-engine', 'iztro', 'qimen-dunjia']) {
    if (!dev.includes(lib)) bad.push('devDependencies 缺验证库 ' + lib);
    if (deps.includes(lib)) bad.push('验证库 ' + lib + ' 被写进了 dependencies');
  }
  check(
    'C 运行时零依赖',
    bad.length === 0,
    bad.length === 0
      ? 'dependencies 为空；验证库 ' + dev.join('、') + ' 仅在 devDependencies'
      : bad.join(' | '),
  );
}

// D. src/ 不得 import 验证库或 node: 内置模块；相对 import 必须可解析
{
  const BANNED = new Set(['astronomia', 'lunar-javascript', 'astronomy-engine', 'pygeomag', 'qimen-dunjia']);
  const srcRoot = join(root, 'src');
  const files = readdirSync(srcRoot, { recursive: true })
    .map((f) => String(f))
    .filter((f) => f.endsWith('.ts'));
  const offenders = [];
  const unresolved = [];
  let importCount = 0;
  for (const f of files) {
    const text = readFileSync(join(srcRoot, f), 'utf8');
    const re = /(?:from|import)\s+'([^']+)'/g;
    let m;
    while ((m = re.exec(text)) !== null) {
      const spec = m[1];
      importCount += 1;
      if (spec.startsWith('node:')) offenders.push(f + ' -> ' + spec);
      else if (BANNED.has(spec)) offenders.push(f + ' -> ' + spec);
      else if (spec.startsWith('./') || spec.startsWith('../')) {
        const target = join(dirname(join(srcRoot, f)), spec);
        if (!existsSync(target)) unresolved.push(f + ' -> ' + spec);
      } else {
        offenders.push(f + ' -> 非相对且非允许的模块 ' + spec);
      }
    }
  }
  const bad = offenders.concat(unresolved);
  check(
    'D 源码依赖纯净且可解析',
    bad.length === 0,
    bad.length === 0
      ? files.length + ' 个源文件、' + importCount + ' 条 import：全部为可解析的相对路径，无 node: 内置模块、无验证库'
      : bad.slice(0, 8).join(' | '),
  );
}

// E. 关键符号在门面上可达
{
  const expected = [
    // ② 天文历法化
    'J2000', 'utcMsToJd', 'jdUtcToJde', 'deltaT', 'deltaTEspenakMeeus',
    'sunApparent', 'apparentSolarLongitudeDeg', 'equationOfTimeMinutes',
    'SOLAR_TERM_NAMES', 'solarTermsForYear', 'jieBracketAround',
    'trueSolarTime', 'formatWallClock',
    'moonApparent', 'moonPhaseAt', 'nextPrincipalPhaseJde',
    'MANSIONS', 'mansionOfRa', 'mansionExtentsAt', 'sunMansion', 'moonMansion',
    'lunarDateFromUtc', 'buildLunarMonths', 'dayNumberOfJdUtc', 'termDayNumberOfJdUtc',
    'DEFAULT_DAY_BOUNDARY_CLOCK', 'DEFAULT_LMT_UNTIL_YEAR', 'DEFAULT_ZHONGQI_RULE', 'DEFAULT_AMBIGUITY_SECONDS',
    'bazi', 'civilDayNumber', 'SEXAGENARY', 'HIDDEN_STEMS_BY_BRANCH',
    'ziweiChart', 'ziweiFromSolar', 'ziweiTianfuIndex', 'hourToTimeIndex',
    'ZIWEI_PALACE_NAMES', 'ZIWEI_MAJOR_STARS', 'ZIWEI_BRIGHTNESS', 'ZIWEI_MUTAGEN_BY_STEM',
    'ZIWEI_SOUL_BY_BRANCH', 'ZIWEI_BODY_BY_BRANCH', 'DEFAULT_ZIWEI_YEAR_BOUNDARY',
    'castByTime', 'castByNumbers', 'castByCoins', 'installLiuyao', 'meihuaAnalysis', 'liuyaoFromSolar',
    'TRIGRAM_NAMES', 'HEXAGRAM_NAMES', 'SIX_RELATIVES', 'SIX_SPIRITS', 'TRIGRAM_NAJIA',
    'lubanMeasure', 'rulerScale', 'rulerDefinition', 'LUBAN_RULER', 'DINGLAN_RULER', 'RULERS', 'DEFAULT_RULER',
    'qimenFromSolar', 'qimenChart', 'calculateJuByChaibu', 'calculateJuByFutou', 'JIEQI_JUSHU', 'QIMEN_STARS', 'EIGHT_DOORS_SEQUENCE',
    // ① 测量仪器化
    'luopanReading', 'mountainOf', 'palaceOf', 'trueBearingFromMagnetic', 'normalizeBearing',
    'DECLINATION_SOURCE', 'MOUNTAIN_CONVENTION', 'calculateWmm',
    // ③ 建筑环境化
    'sunHorizontal', 'sunTimes', 'dayLengthMinutes', 'analyzeFloorPlan', 'wallSunlight', 'siteDaylightMinutes',
    'sunPath', 'floorPlanSectors', 'anchorSectors', 'wallSectors', 'planPolygonCentroid', 'trueBearingOf',
    'environmentNotes', 'ENVIRONMENT_CONVENTION', 'ENVIRONMENT_BOUNDARY', 'CROWDED_AREA_PER_PERSON_SQM',
    // ③ 建筑环境化（sky 窗户日常测量端口）
    'windowDirectSun', 'windowDirectSunWithUncertainty', 'createEmptyMask', 'maskFromBoxes',
    'maskFromPolyline', 'sampleMask', 'offsetMask', 'boxFromBuilding',
    'azElToVec', 'vecToAzEl', 'pixelToDir', 'dirToPixel', 'solarTermLocalDate',
    'HORIZON_BIN_COUNT', 'GLASS_SURFACE_INCIDENCE_DEG', 'INDOOR_EFFECTIVE_INCIDENCE_DEG',
    // 风水结合（只排盘，不做吉凶）
    'bazhaiReading', 'mingGua', 'youNianOf', 'zhaiGua', 'palaceGroup', 'xuanKongChart', 'yuanYunOfYear', 'flyPlate', 'dragonYinYang',
    'FENGSHUI_GLOSSARY', 'glossaryEntry', 'GLOSSARY_CONVENTION',
    // ⑤ 文化内容化
    'houAt', 'houTable', 'DEFAULT_HOU_ORDER_SYSTEM', 'DEFAULT_HOU_DIVISION',
    'festivalDatesForLunarYear', 'festivalsOnDay',
    // ④ 专业用户化
    'exportBazi', 'exportCompassReading', 'exportLiuyao', 'exportLuban', 'exportQimen', 'exportSunPath', 'exportFengshuiLayout', 'validateExport', 'canonicalJson', 'PROVENANCE', 'EXPORT_KINDS',
    // 门面自身
    'ENGINE_MANIFEST', 'dailyAlmanac',
  ];
  const missing = expected.filter((n) => !(n in engine));
  check(
    'E 关键符号可达',
    missing.length === 0,
    missing.length === 0
      ? expected.length + ' 个关键符号全部可从 src/index.ts 取到'
      : '缺失（可能被同名冲突静默丢弃）：' + missing.join('、'),
  );
}

// F. 默认口径冻结
const T = Date.UTC(2026, 5, 15, 6, 30, 0);
{
  const bz = bazi(T, 121.47);
  const c = bz.conventions;
  const frozen = [
    ['DEFAULT_DAY_BOUNDARY_CLOCK', engine.DEFAULT_DAY_BOUNDARY_CLOCK, 'utc+8'],
    ['DEFAULT_LMT_UNTIL_YEAR', engine.DEFAULT_LMT_UNTIL_YEAR, 1929],
    ['DEFAULT_ZHONGQI_RULE', engine.DEFAULT_ZHONGQI_RULE, 'beijing-day'],
    ['DEFAULT_AMBIGUITY_SECONDS', engine.DEFAULT_AMBIGUITY_SECONDS, 30],
    ['DEFAULT_HOU_ORDER_SYSTEM', engine.DEFAULT_HOU_ORDER_SYSTEM, 'common'],
    ['DEFAULT_HOU_DIVISION', engine.DEFAULT_HOU_DIVISION, 'solar-longitude'],
    ['DEFAULT_AMBIGUITY_ARCSEC', engine.DEFAULT_AMBIGUITY_ARCSEC, 30],
    ['bazi.timeBase', c.timeBase, 'true-solar'],
    ['bazi.yearBoundary', c.yearBoundary, 'lichun'],
    ['bazi.dayBoundary', c.dayBoundary, 'midnight'],
    ['bazi.lateZiStem', c.lateZiStem, 'next-day'],
    ['bazi.zhongqiRule', c.zhongqiRule, 'beijing-day'],
    ['bazi.dayBoundaryClock', c.dayBoundaryClock, 'utc+8'],
    ['bazi.lmtUntilYear', c.lmtUntilYear, null],
    ['bazi.ambiguitySeconds', c.ambiguitySeconds, 60],
  ];
  const changed = frozen.filter(([, actual, want]) => actual !== want);
  check(
    'F 默认口径未被改动',
    changed.length === 0,
    changed.length === 0
      ? frozen.length + ' 项默认口径与冻结值一致'
      : '被改动：' + changed.map(([n, a, w]) => n + ' 现为 ' + String(a) + '，冻结值 ' + String(w)).join('；'),
  );
  console.log('        提醒：以下默认值均为引擎自选，尚未取得用户确认（问卷超时按未确认处理），');
  console.log('        改动前需用户裁定：月首/节气日界时钟、晚子时天干、候归属与候划分。');
}

// F2. 已知口径不一致（双向监控）：八字 conventions 报的歧义阈值与它内部农历实际用的阈值不同
//
// bazi() 自己用 options.ambiguitySeconds ?? 60 标记柱界歧义，但没有把该阈值透传进 lunarOptions，
// 因此它内部的农历月份仍按农历默认 30 秒判定 ambiguous。结果是：conventions 里写的 60 秒
// 并不描述农历月首的判定口径。这条不一致是**已知**的，未经用户裁定前不改引擎行为，
// 由本项双向监控：若二者变为相等，说明实现已变，必须复核并更新本门禁与文档。
{
  const reported = bazi(T, 121.47).conventions.ambiguitySeconds;
  const lunarActual = engine.DEFAULT_AMBIGUITY_SECONDS;
  const stillInconsistent = reported !== lunarActual;
  check(
    'F2 已知口径不一致：八字歧义阈值未透传给农历',
    stillInconsistent,
    stillInconsistent
      ? '八字 conventions 报 ' + reported + ' 秒，内部农历实际按 ' + lunarActual + ' 秒；已知不一致，待用户裁定'
      : '该不一致已消失（两者现为 ' + reported + ' 秒）：请复核 bazi() 是否已把 ambiguitySeconds 透传给 lunarOptions，并同步更新本门禁与文档',
  );
}

// G. 门面不改变行为
const almanac = engine.dailyAlmanac(T);
{
  const jdUtc = utcMsToJd(T);
  const conv = jdUtcToJde(jdUtc, {});
  const pairs = [
    ['lunar', almanac.lunar, lunarDateFromUtc(T, {})],
    ['hou', almanac.hou, houAt(T, {})],
    ['festivals', almanac.festivals, festivalsOnDay(dayNumberOfJdUtc(jdUtc, {}), { lunar: {}, includeVariants: true })],
    ['moonPhase', almanac.moonPhase, moonPhaseAt(conv.jde)],
    ['sunMansion', almanac.sunMansion, sunMansion(conv.jde, {})],
    ['jieBracket', almanac.jieBracket, jieBracketAround(jdUtc, {})],
    ['dayNumber', almanac.dayNumber, dayNumberOfJdUtc(jdUtc, {})],
  ];
  const diff = pairs.filter(([, a, b]) => !isDeepStrictEqual(a, b)).map(([n]) => n);
  check(
    'G 门面不改变行为',
    diff.length === 0,
    diff.length === 0
      ? pairs.length + ' 项子结果与直接调用逐项深度相等'
      : '与直接调用不一致：' + diff.join('、'),
  );
}

// H. 门面回显的口径与实际生效值一致
{
  const bad = [];
  const lc = almanac.conventions.lunar;
  const month = almanac.lunar.month;
  if (lc.resolvedMonthDayBoundaryClock !== month.dayBoundaryClock) bad.push('月首日界时钟回显与月份不一致');
  if (lc.resolvedTermDayBoundaryClock !== month.termDayBoundaryClock) bad.push('节气日界时钟回显与月份不一致');
  if (lc.resolvedLmtUntilYear !== month.lmtUntilYear) bad.push('切换年回显与月份不一致');
  if (almanac.conventions.hou.orderSystem !== almanac.hou.orderSystem) bad.push('候归属回显与结果不一致');
  if (almanac.conventions.hou.division !== almanac.hou.division) bad.push('候划分回显与结果不一致');
  const mc = almanac.conventions.mansion;
  const sc = almanac.sunMansion.conventions;
  if (mc.frame !== sc.frame || mc.circle !== sc.circle || mc.ambiguityArcsec !== sc.ambiguityArcsec) {
    bad.push('二十八宿口径回显与结果不一致');
  }
  if (mc.ancientProvenance !== sc.ancientProvenance) bad.push('古度来源回显与结果不一致');
  const dc = almanac.conventions.deltaT;
  const direct = jdUtcToJde(utcMsToJd(T), {}).deltaT;
  if (dc.seconds !== direct.seconds || dc.source !== direct.source || dc.reliable !== direct.reliable) {
    bad.push('ΔT 回显与实际不一致');
  }
  if (almanac.conventions.festival.includeVariants !== true) bad.push('节日变体开关默认值应为 true');
  check(
    'H 口径回显与实际一致',
    bad.length === 0,
    bad.length === 0 ? '农历日界、候归属与划分、二十八宿、ΔT、节日开关的回显均与子结果一致' : bad.join(' | '),
  );
}

// I. 口径确实透传
{
  const bad = [];

  // 农历日界时钟：historical 口径下 1916 年应解析为北京地方平太阳时
  const h = engine.dailyAlmanac(Date.UTC(1916, 1, 3, 20, 0, 0), { lunar: { dayBoundaryClock: 'historical' } });
  if (h.conventions.lunar.dayBoundaryClock !== 'historical') bad.push('historical 未被记录');
  if (h.conventions.lunar.resolvedMonthDayBoundaryClock !== 'beijing-lmt') bad.push('1916 年 historical 未解析为北京地方时');
  if (h.conventions.lunar.resolvedLmtUntilYear !== 1929) bad.push('切换年未回显为 1929');

  // 节气日期口径单独指定
  const t2 = engine.dailyAlmanac(T, { lunar: { termDayBoundaryClock: 'beijing-lmt' } });
  if (t2.conventions.lunar.termDayBoundaryClock !== 'beijing-lmt') bad.push('节气日界口径未被记录');
  if (t2.conventions.lunar.resolvedTermDayBoundaryClock !== 'beijing-lmt') bad.push('节气日界口径未生效');
  if (t2.conventions.lunar.resolvedMonthDayBoundaryClock !== 'utc+8') bad.push('指定节气口径不应改变月首口径');

  // 候归属与划分
  const g = engine.dailyAlmanac(T, { hou: { orderSystem: 'shixunjie-received', division: 'equal-duration' } });
  if (g.conventions.hou.orderSystem !== 'shixunjie-received') bad.push('候归属口径未被记录');
  if (g.conventions.hou.division !== 'equal-duration') bad.push('候划分口径未被记录');
  if (g.hou.orderSystem !== 'shixunjie-received' || g.hou.division !== 'equal-duration') bad.push('候口径未透传到 houAt');
  if (isDeepStrictEqual(g.hou, almanac.hou)) bad.push('换候口径后结果未变化');

  // ΔT 固定值
  const f = engine.dailyAlmanac(T, { deltaT: { model: 'fixed', fixedSeconds: 0 } });
  if (f.conventions.deltaT.source !== 'fixed' || f.conventions.deltaT.seconds !== 0) bad.push('固定 ΔT 未透传');
  if (f.conventions.deltaT.reliable !== true) bad.push('固定 ΔT 应标记为可靠');
  if (f.hou.boundaries[0].deltaT.seconds !== 0) bad.push('固定 ΔT 未透传到候边界');

  // 节日变体开关
  const nv = engine.dailyAlmanac(T, { festival: { includeVariants: false } });
  if (nv.conventions.festival.includeVariants !== false) bad.push('节日变体开关未被记录');
  if (nv.festivals.length > almanac.festivals.length) bad.push('关闭变体后节日数反而变多');
  if (nv.festivals.some((x) => x.variantId !== null)) bad.push('关闭变体后仍输出变体');

  // 二十八宿参考系
  const m = engine.dailyAlmanac(T, { mansion: { frame: 'mean' } });
  if (m.conventions.mansion.frame !== 'mean') bad.push('宿参考系未被记录');
  if (m.sunMansion.conventions.frame !== 'mean') bad.push('宿参考系未透传');

  check(
    'I 口径透传生效',
    bad.length === 0,
    bad.length === 0
      ? '农历日界、节气日界、候归属与划分、ΔT、节日开关、宿参考系共 6 类口径全部透传并如实回显'
      : bad.join(' | '),
  );
}

console.log('');
console.log(failures.length === 0 ? '门禁全部通过' : '门禁未通过 ' + failures.length + ' 项');
if (failures.length > 0) {
  for (const f of failures) console.log('未通过：' + f);
  process.exit(1);
}

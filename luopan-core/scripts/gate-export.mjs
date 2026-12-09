// 结构化导出自查门禁 + 许可待核项清单。
//
// 导出没有外部基准可对拍，所以这里查的是**契约自洽性**：
//   每种 kind 都有 builder、每个信封都过校验且 JSON 往返后仍过校验、
//   来源登记完整、免责标注齐全、ΔT 显式、禁用字段被拦截。
//
// 同时输出许可待核项清单（commercialUse 为 unverified / not-cleared 的来源），
// 供发布前逐项处理。
//
// 用法：node scripts/gate-export.mjs
import { utcMsToJd, jdUtcToJde, J2000 } from '../src/astro/time.ts';
import { bazi } from '../src/cal/ganzhi.ts';
import { lunarDateFromUtc } from '../src/cal/lunar.ts';
import { solarTermsForYear } from '../src/astro/solar-terms.ts';
import { sunTimes, sunHorizontal } from '../src/astro/horizontal.ts';
import { trueSolarTime } from '../src/astro/true-solar-time.ts';
import { moonPhaseAt } from '../src/astro/moon.ts';
import { mansionOfRa, mansionExtentsAt } from '../src/astro/mansions.ts';
import { luopanReading } from '../src/compass/luopan.ts';
import { analyzeFloorPlan } from '../src/geo/floorplan.ts';
import { sunPath } from '../src/geo/sun-path.ts';
import { floorPlanSectors, anchorSectors, wallSectors } from '../src/fengshui/sectors.ts';
import { bazhaiReading } from '../src/fengshui/bazhai.ts';
import { xuanKongChart } from '../src/fengshui/xuankong.ts';
import { calculateWmm } from '../src/wmm/wmm.ts';
import { houAt } from '../src/culture/phenology.ts';
import { festivalDatesForLunarYear } from '../src/culture/festivals.ts';
import { liuyaoFromSolar } from '../src/liuyao/liuyao.ts';
import { lubanMeasure } from '../src/luban/luban.ts';
import { qimenFromSolar } from '../src/qimen/qimen.ts';
import {
  EXPORT_KINDS,
  REQUIRED_DISCLAIMERS,
  PROVENANCE,
  canonicalJson,
  validateExport,
  exportBazi,
  exportLunarDate,
  exportSolarTerms,
  exportSunTimes,
  exportSunHorizontal,
  exportTrueSolarTime,
  exportMoonPhase,
  exportMansion,
  exportMansionExtents,
  exportCompassReading,
  exportFloorPlan,
  exportWallSunlight,
  exportWmm,
  exportPhenology,
  exportFestivals,
  exportLiuyao,
  exportLuban,
  exportQimen,
  exportSunPath,
  exportFengshuiLayout,
} from '../src/export/index.ts';

const T = Date.UTC(2026, 5, 15, 6, 30, 0);
const JDE = jdUtcToJde(utcMsToJd(T)).jde;
const plain = (fields = {}) => ({ containsPersonalData: false, fields });
const DT_OK = { seconds: 69.2, source: 'usno-table', reliable: true, uncertaintySeconds: 0 };

const plan = analyzeFloorPlan([{ x: 0, y: 0 }, { x: 10, y: 0 }, { x: 10, y: 8 }, { x: 0, y: 8 }]);
const sectors = floorPlanSectors(plan.points, { northBearingDeg: 0 });
const sunPathSample = sunPath(2026, 6, 15, 31.23, 121.47, { stepMinutes: 30, zoneOffsetHours: 8 });

const cases = [
  ['bazi', exportBazi(bazi(T, 121.47, { timeBase: 'beijing' }), { containsPersonalData: true, fields: { birthUtcMs: T, birthLongitude: 121.47, birthPlaceName: '上海' } }, T)],
  ['lunar-date', exportLunarDate(lunarDateFromUtc(T), plain({ utcMs: T }), T)],
  ['solar-terms', exportSolarTerms(solarTermsForYear(2026), 2026, plain({ year: 2026 }), T)],
  ['sun-times', exportSunTimes(sunTimes(2026, 6, 15, 31.23, 121.47), plain({ year: 2026 }), T)],
  ['sun-horizontal', exportSunHorizontal(sunHorizontal(T, 31.23, 121.47), plain({ utcMs: T }), T)],
  ['true-solar-time', exportTrueSolarTime(trueSolarTime(T, 121.47, { timeBase: 'true-solar' }), plain({ utcMs: T }), T)],
  ['moon-phase', exportMoonPhase(moonPhaseAt(JDE), plain({ jde: JDE }), T)],
  ['mansion', exportMansion(mansionOfRa(83.784488, J2000, { frame: 'mean' }), plain({ raDeg: 83.784488 }), T)],
  ['mansion-extents', exportMansionExtents(mansionExtentsAt(J2000, { frame: 'mean' }), plain({ epochJde: J2000 }), T)],
  ['compass-reading', exportCompassReading(luopanReading(45, 31.23, 121.47, T), plain({ magneticBearing: 45 }), T)],
  ['wmm', exportWmm(calculateWmm(31.23, 121.47, 0, 2026.5), plain({ latitude: 31.23, longitude: 121.47 }), T)],
  ['floor-plan', exportFloorPlan(plan, plain({}), T)],
  ['sun-path', exportSunPath(sunPathSample, plain({ year: 2026, month: 6, day: 15, latitude: 31.23, longitude: 121.47 }), T)],
  ['fengshui-layout', exportFengshuiLayout({ sectors, anchors: anchorSectors([{ label: '主卧', at: { x: 5, y: 4 } }], sectors), walls: wallSectors(plan.walls), bazhai: bazhaiReading(0, { birthYear: 1990, gender: 'male' }), xuankong: xuanKongChart(0, 2026), sunPath: sunPathSample }, plain({}), T)],
  ['wall-sunlight', exportWallSunlight([], DT_OK, { stepMinutes: 5, minAltitudeDeg: 0, zoneOffsetHours: 8 }, plain({}), T)],
  ['phenology', exportPhenology(houAt(T), plain({ utcMs: T }), T)],
  ['festival', exportFestivals(festivalDatesForLunarYear(2026), 2026, plain({ lunarYear: 2026 }), T)],
  ['liuyao', exportLiuyao(liuyaoFromSolar(T), plain({ utcMs: T }), T)],
  ['luban', exportLuban(lubanMeasure(500), plain({ measuredMm: 500 }), T)],
  ['qimen', exportQimen(qimenFromSolar(T), plain({ utcMs: T }), T)],
];

const failures = [];
function check(name, pass, detail) {
  console.log((pass ? '  PASS  ' : '  FAIL  ') + name);
  console.log('        ' + detail);
  if (!pass) failures.push(name + '：' + detail);
}

// A. 每种 kind 都有 builder
{
  const covered = new Set(cases.map(([, e]) => e.kind));
  const missing = EXPORT_KINDS.filter((k) => !covered.has(k));
  check('A 每种 kind 都有 builder', missing.length === 0, missing.length === 0 ? '覆盖 ' + covered.size + '/' + EXPORT_KINDS.length : '缺：' + missing.join('、'));
}

// B. 每个信封过校验，且 JSON 往返后仍过校验
{
  const bad = [];
  let bytes = 0;
  for (const [name, env] of cases) {
    const v = validateExport(env);
    if (!v.ok) bad.push(name + ' 校验：' + v.errors.join('; '));
    const json = canonicalJson(env);
    bytes += json.length;
    const r = validateExport(JSON.parse(json));
    if (!r.ok) bad.push(name + ' 往返：' + r.errors.join('; '));
  }
  check('B 信封校验与 JSON 往返', bad.length === 0, bad.length === 0 ? cases.length + ' 个信封全部通过，合计 ' + bytes + ' 字节' : bad.join(' | '));
}

// C. 免责标注齐全
{
  const bad = cases.filter(([, e]) => REQUIRED_DISCLAIMERS.some((d) => !e.disclaimers.includes(d))).map(([n]) => n);
  check('C 免责标注齐全', bad.length === 0, bad.length === 0 ? REQUIRED_DISCLAIMERS.length + ' 条必需标注全部携带' : '缺：' + bad.join('、'));
}

// D. ΔT 显式：适用与不适用都必须自洽
{
  const bad = [];
  for (const [name, e] of cases) {
    const d = e.deltaT;
    if (d.applicable === false) {
      if (!d.notApplicableReason) bad.push(name + ' 不适用但没写原因');
      if (d.entries.length !== 0) bad.push(name + ' 不适用但有条目');
    } else {
      if (d.entries.length === 0) bad.push(name + ' 适用但无条目');
    }
  }
  const applicable = cases.filter(([, e]) => e.deltaT.applicable).length;
  check('D ΔT 显式且自洽', bad.length === 0, bad.length === 0 ? '适用 ' + applicable + ' 个，不适用 ' + (cases.length - applicable) + ' 个（均写明原因）' : bad.join(' | '));
}

// E. 来源登记完整
{
  const all = Object.values(PROVENANCE);
  const incomplete = all.filter((p) => !p.id || !p.title || !p.licence || !p.note).map((p) => p.id);
  check('E 来源登记完整', incomplete.length === 0, incomplete.length === 0 ? all.length + ' 条来源，许可与说明均非空' : '缺字段：' + incomplete.join('、'));
}

// F. 禁用字段被拦截
{
  const base = cases[1][1];
  const probes = ['fortune', 'auspicious', 'prediction', 'destiny', '吉凶', '运势', '改运'];
  const leaked = probes.filter((bad) => validateExport({ ...base, payload: { [bad]: 1 } }).ok);
  check('F 禁用字段被拦截', leaked.length === 0, leaked.length === 0 ? probes.length + ' 个探测词全部拦截' : '漏网：' + leaked.join('、'));
}

// G. 确定性：同一输入两次导出逐字节相同
{
  const l = lunarDateFromUtc(T);
  const a = canonicalJson(exportLunarDate(l, plain({ utcMs: T }), T));
  const b = canonicalJson(exportLunarDate(l, plain({ utcMs: T }), T));
  check('G 导出确定性', a === b, a === b ? '同一输入两次导出逐字节相同（' + a.length + ' 字节）' : '两次导出不同');
}

// ---- 许可待核项清单 ----
console.log('');
console.log('=== 许可待核项清单 ===');
const unverified = Object.values(PROVENANCE).filter((p) => p.commercialUse === 'unverified');
const notCleared = Object.values(PROVENANCE).filter((p) => p.commercialUse === 'not-cleared');
console.log('');
console.log('未核实可商用性（' + unverified.length + ' 项）—— 发布前必须逐项确认：');
for (const p of unverified) console.log('  - ' + p.id + '：' + p.title + '\n      ' + p.note);
console.log('');
console.log('不可商用（' + notCleared.length + ' 项）—— 不得随闭源 App 分发：');
for (const p of notCleared) console.log('  - ' + p.id + '：' + p.title + '\n      ' + p.note);

console.log('');
console.log(failures.length === 0 ? '门禁全部通过' : '门禁未通过 ' + failures.length + ' 项');
if (failures.length > 0) {
  for (const f of failures) console.log('未通过：' + f);
  process.exit(1);
}
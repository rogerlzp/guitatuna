import { test } from 'node:test';
import assert from 'node:assert/strict';

import { utcMsToJd, jdUtcToJde, J2000 } from '../src/astro/time.ts';
import { bazi } from '../src/cal/ganzhi.ts';
import { lunarDateFromUtc } from '../src/cal/lunar.ts';
import { solarTermsForYear } from '../src/astro/solar-terms.ts';
import { sunTimes, sunHorizontal } from '../src/astro/horizontal.ts';
import { trueSolarTime } from '../src/astro/true-solar-time.ts';
import { calculateWmm } from '../src/wmm/wmm.ts';
import { moonPhaseAt } from '../src/astro/moon.ts';
import { mansionOfRa, mansionExtentsAt } from '../src/astro/mansions.ts';
import { luopanReading } from '../src/compass/luopan.ts';
import { analyzeFloorPlan } from '../src/geo/floorplan.ts';
import { sunPath } from '../src/geo/sun-path.ts';
import { floorPlanSectors, anchorSectors, wallSectors } from '../src/fengshui/sectors.ts';
import { bazhaiReading } from '../src/fengshui/bazhai.ts';
import { xuanKongChart } from '../src/fengshui/xuankong.ts';
import {
  SCHEMA_VERSION,
  ENGINE_ID,
  EXPORT_KINDS,
  REQUIRED_DISCLAIMERS,
  FORBIDDEN_PAYLOAD_KEYS,
  PROVENANCE,
  provenanceOf,
  deltaTNotApplicable,
  deltaTFromEntries,
  canonicalJson,
  flattenConventions,
  validateExport,
  redactExport,
  exportBazi,
  exportLunarDate,
  exportSolarTerms,
  exportSunTimes,
  exportMoonPhase,
  exportMansion,
  exportMansionExtents,
  exportCompassReading,
  exportFloorPlan,
  exportWallSunlight,
  exportWmm,
  exportTrueSolarTime,
  exportSunHorizontal,
  exportPhenology,
  exportFestivals,
  exportLiuyao,
  exportLuban,
  exportQimen,
  exportSunPath,
  exportFengshuiLayout,
  type ExportEnvelope,
} from '../src/export/index.ts';
import { houAt } from '../src/culture/phenology.ts';
import { festivalDatesForLunarYear } from '../src/culture/festivals.ts';
import { liuyaoFromSolar } from '../src/liuyao/liuyao.ts';
import { lubanMeasure } from '../src/luban/luban.ts';
import { qimenFromSolar } from '../src/qimen/qimen.ts';

const T = Date.UTC(2026, 5, 15, 6, 30, 0);
const JDE = jdUtcToJde(utcMsToJd(T)).jde;
const plain = (fields: Record<string, string | number | boolean | null> = {}) => ({ containsPersonalData: false, fields });

function sampleEnvelopes(): Array<[string, ExportEnvelope]> {
  const b = bazi(T, 121.47, { timeBase: 'beijing' });
  const terms = solarTermsForYear(2026);
  const plan = analyzeFloorPlan([
    { x: 0, y: 0 },
    { x: 10, y: 0 },
    { x: 10, y: 8 },
    { x: 0, y: 8 },
  ]);
  const sectors = floorPlanSectors(plan.points, { northBearingDeg: 0 });
  const sp = sunPath(2026, 6, 15, 31.23, 121.47, { stepMinutes: 30, zoneOffsetHours: 8 });
  return [
    ['bazi', exportBazi(b, { containsPersonalData: true, fields: { birthUtcMs: T, birthLongitude: 121.47, birthPlaceName: '上海' } }, T)],
    ['lunar-date', exportLunarDate(lunarDateFromUtc(T), plain({ utcMs: T }), T)],
    ['solar-terms', exportSolarTerms(terms, 2026, plain({ year: 2026 }), T)],
    ['sun-times', exportSunTimes(sunTimes(2026, 6, 15, 31.23, 121.47), plain({ year: 2026 }), T)],
    ['moon-phase', exportMoonPhase(moonPhaseAt(JDE), plain({ jde: JDE }), T)],
    ['mansion', exportMansion(mansionOfRa(83.784488, J2000, { frame: 'mean' }), plain({ raDeg: 83.784488 }), T)],
    ['mansion-extents', exportMansionExtents(mansionExtentsAt(J2000, { frame: 'mean' }), plain({ epochJde: J2000 }), T)],
    ['compass-reading', exportCompassReading(luopanReading(45, 31.23, 121.47, T), plain({ magneticBearing: 45 }), T)],
    ['floor-plan', exportFloorPlan(plan, plain({}), T)],
    ['sun-path', exportSunPath(sp, plain({ year: 2026, month: 6, day: 15, latitude: 31.23, longitude: 121.47 }), T)],
    [
      'fengshui-layout',
      exportFengshuiLayout(
        {
          sectors,
          anchors: anchorSectors([{ label: '主卧', at: { x: 5, y: 4 } }], sectors),
          walls: wallSectors(plan.walls),
          bazhai: bazhaiReading(0, { birthYear: 1990, gender: 'male' }),
          xuankong: xuanKongChart(0, 2026),
          sunPath: sp,
        },
        plain({}),
        T,
      ),
    ],
    ['wmm', exportWmm(calculateWmm(31.23, 121.47, 0, 2026.5), plain({ latitude: 31.23, longitude: 121.47 }), T)],
    ['true-solar-time', exportTrueSolarTime(trueSolarTime(T, 121.47, { timeBase: 'true-solar' }), plain({ utcMs: T }), T)],
    ['sun-horizontal', exportSunHorizontal(sunHorizontal(T, 31.23, 121.47), plain({ utcMs: T }), T)],
    ['wall-sunlight', exportWallSunlight([], { seconds: 69.2, source: 'usno-table', reliable: true, uncertaintySeconds: 0 }, { stepMinutes: 5, minAltitudeDeg: 0, zoneOffsetHours: 8 }, plain({}), T)],
    ['phenology', exportPhenology(houAt(T), plain({ utcMs: T }), T)],
    ['festival', exportFestivals(festivalDatesForLunarYear(2026), 2026, plain({ lunarYear: 2026 }), T)],
    ['liuyao', exportLiuyao(liuyaoFromSolar(T), plain({ utcMs: T }), T)],
    ['luban', exportLuban(lubanMeasure(500, { ruler: 'luban', school: 'zheng-ying-460.8' }), plain({ measuredMm: 500 }), T)],
    ['qimen', exportQimen(qimenFromSolar(T), plain({ utcMs: T }), T)],
  ];
}

test('导出：ΔT 用到 IERS 补点时，provenance 必须带上两条 IERS 来源；走 USNO 段时不得带', () => {
  const ids1972 = exportSolarTerms(solarTermsForYear(1972), 1972, plain({ year: 1972 }), T).provenance.map((p) => p.id);
  assert.ok(ids1972.includes('iers-eop-c04'), '缺 iers-eop-c04：' + ids1972.join(','));
  assert.ok(ids1972.includes('iers-leap-second'), '缺 iers-leap-second：' + ids1972.join(','));

  const ids2026 = exportSolarTerms(solarTermsForYear(2026), 2026, plain({ year: 2026 }), T).provenance.map((p) => p.id);
  assert.ok(!ids2026.includes('iers-eop-c04'), 'USNO 段不应带 IERS 来源：' + ids2026.join(','));
  assert.ok(!ids2026.includes('iers-leap-second'), 'USNO 段不应带 IERS 来源：' + ids2026.join(','));
});

test('导出：每种 builder 的信封都过校验，且 JSON 往返后仍过校验', () => {
  for (const [name, env] of sampleEnvelopes()) {
    const v = validateExport(env);
    assert.ok(v.ok, name + ' 校验失败：' + v.errors.join('; '));
    const round = validateExport(JSON.parse(canonicalJson(env)));
    assert.ok(round.ok, name + ' 往返后校验失败：' + round.errors.join('; '));
  }
});

test('导出：EXPORT_KINDS 的每一种都有 builder 覆盖（防止新增种类漏写 builder）', () => {
  const covered = new Set(sampleEnvelopes().map(([, env]) => env.kind));
  for (const k of EXPORT_KINDS) {
    assert.ok(covered.has(k), '种类 ' + k + ' 没有 builder 覆盖');
  }
  assert.equal(covered.size, EXPORT_KINDS.length);
});

test('导出：信封必带口径、来源与全部免责标注', () => {
  for (const [name, env] of sampleEnvelopes()) {
    assert.equal(env.schemaVersion, SCHEMA_VERSION, name);
    assert.equal(env.engine, ENGINE_ID, name);
    assert.ok(EXPORT_KINDS.includes(env.kind), name);
    assert.ok(Object.keys(env.conventions).length > 0, name + ' 口径为空');
    assert.ok(env.provenance.length > 0, name + ' 来源为空');
    for (const d of REQUIRED_DISCLAIMERS) {
      assert.ok(env.disclaimers.includes(d), name + ' 缺免责标注：' + d);
    }
  }
});

test('导出：generatedAtUtcMs 由调用方传入，同一输入两次导出逐字节相同', () => {
  const l = lunarDateFromUtc(T);
  const a = canonicalJson(exportLunarDate(l, plain({ utcMs: T }), T));
  const b = canonicalJson(exportLunarDate(l, plain({ utcMs: T }), T));
  assert.equal(a, b);
});

test('canonicalJson：键按字典序排序，与插入顺序无关', () => {
  assert.equal(canonicalJson({ b: 1, a: 2 }), '{"a":2,"b":1}');
  assert.equal(canonicalJson({ a: 2, b: 1 }), canonicalJson({ b: 1, a: 2 }));
  assert.equal(canonicalJson([{ z: 1, y: 2 }]), '[{"y":2,"z":1}]');
});

test('canonicalJson：省略 undefined 属性，但数组里的 undefined 抛错', () => {
  assert.equal(canonicalJson({ a: 1, b: undefined }), '{"a":1}');
  assert.throws(() => canonicalJson([1, undefined]), /不支持的类型/);
});

test('canonicalJson：非有限数值抛错，不写出无法复核的 JSON', () => {
  assert.throws(() => canonicalJson({ a: Number.NaN }), /非有限数值/);
  assert.throws(() => canonicalJson({ a: Number.POSITIVE_INFINITY }), /非有限数值/);
});

test('canonicalJson：函数与嵌套过深抛错', () => {
  assert.throws(() => canonicalJson({ a: () => 1 }), /不支持的类型/);
  let deep: unknown = 1;
  for (let i = 0; i < 70; i++) deep = { n: deep };
  assert.throws(() => canonicalJson(deep), /嵌套超过/);
});

test('ΔT：不适用必须写明原因，空原因抛错', () => {
  assert.throws(() => deltaTNotApplicable(''), /必须写明原因/);
  assert.throws(() => deltaTNotApplicable('   '), /必须写明原因/);
  const d = deltaTNotApplicable('纯几何计算');
  assert.equal(d.applicable, false);
  assert.equal(d.entries.length, 0);
  assert.equal(d.allReliable, true);
  assert.equal(d.warning, null);
});

test('ΔT：适用但没有条目时抛错（不允许用空数组冒充）', () => {
  assert.throws(() => deltaTFromEntries([]), /至少要有一条记录/);
});

test('ΔT：2026 年全部可靠；1900 年触发信封层告警', () => {
  const ok = exportSolarTerms(solarTermsForYear(2026), 2026, plain({ year: 2026 }), T);
  assert.equal(ok.deltaT.applicable, true);
  assert.equal(ok.deltaT.entries.length, 24);
  assert.equal(ok.deltaT.allReliable, true);
  assert.equal(ok.deltaT.warning, null);

  const old = exportSolarTerms(solarTermsForYear(1900), 1900, plain({ year: 1900 }), T);
  assert.equal(old.deltaT.entries.length, 24);
  assert.equal(old.deltaT.allReliable, false);
  assert.ok(typeof old.deltaT.warning === 'string' && old.deltaT.warning.length > 0);
  assert.ok(old.deltaT.warning!.includes('不确定'));
  // 告警不得编造不确定性上界
  for (const e of old.deltaT.entries) {
    if (!e.reliable) assert.equal(e.uncertaintySeconds, null);
  }
  assert.ok(validateExport(old).ok);
});

test('校验：结构缺失与非法值逐项报错', () => {
  const base = sampleEnvelopes()[1][1];
  assert.equal(validateExport(base).ok, true);
  assert.equal(validateExport(null).ok, false);
  assert.equal(validateExport('x').ok, false);
  assert.equal(validateExport([]).ok, false);

  const noVersion = { ...base, schemaVersion: undefined } as unknown;
  assert.ok(validateExport(noVersion).errors.some((e) => e.includes('schemaVersion')));

  const badMajor = { ...base, schemaVersion: '2.0.0' };
  assert.ok(validateExport(badMajor).errors.some((e) => e.includes('主版本不兼容')));

  const badKind = { ...base, kind: 'not-a-kind' } as unknown;
  assert.ok(validateExport(badKind).errors.some((e) => e.includes('kind 非法')));

  const badTime = { ...base, generatedAtUtcMs: Number.NaN };
  assert.ok(validateExport(badTime).errors.some((e) => e.includes('generatedAtUtcMs')));

  const emptyConv = { ...base, conventions: {} };
  assert.ok(validateExport(emptyConv).errors.some((e) => e.includes('conventions 不能为空')));

  const noProv = { ...base, provenance: [] };
  assert.ok(validateExport(noProv).errors.some((e) => e.includes('provenance 不能为空')));

  const badProv = { ...base, provenance: [{ id: 'x', title: 't', licence: 'l', note: 'n', commercialUse: 'maybe' }] };
  assert.ok(validateExport(badProv).errors.some((e) => e.includes('commercialUse 非法')));

  const missingDisclaimer = { ...base, disclaimers: [] };
  assert.ok(validateExport(missingDisclaimer).errors.some((e) => e.includes('缺少必需条目')));

  const noPayload = { ...base, payload: undefined } as unknown;
  assert.ok(validateExport(noPayload).errors.some((e) => e.includes('缺 payload')));
});

test('校验：ΔT 不自洽时报错', () => {
  const base = sampleEnvelopes()[1][1];

  const noReason = { ...base, deltaT: { ...base.deltaT, applicable: false, notApplicableReason: '', entries: [] } };
  assert.ok(validateExport(noReason).errors.some((e) => e.includes('notApplicableReason')));

  const entriesWithNotApplicable = { ...base, deltaT: { ...base.deltaT, applicable: false } };
  assert.ok(validateExport(entriesWithNotApplicable).errors.some((e) => e.includes('entries 必须为空数组')));

  const emptyEntries = { ...base, deltaT: { ...base.deltaT, applicable: true, entries: [] } };
  assert.ok(validateExport(emptyEntries).errors.some((e) => e.includes('entries 不能为空')));

  const lyingReliable = {
    ...base,
    deltaT: {
      applicable: true,
      notApplicableReason: null,
      entries: [{ label: 'x', seconds: 60, source: 'espenak-meeus', reliable: false, uncertaintySeconds: null }],
      allReliable: true,
      warning: null,
    },
  };
  const errs = validateExport(lyingReliable).errors;
  assert.ok(errs.some((e) => e.includes('allReliable 必须为 false')));
  assert.ok(errs.some((e) => e.includes('必须给出 warning')));
});

test('校验：载荷与口径里的吉凶类字段被拦截', () => {
  const base = sampleEnvelopes()[1][1];

  for (const bad of ['fortune', 'auspicious', 'prediction', 'destiny', '吉凶', '运势', '改运']) {
    const env = { ...base, payload: { [bad]: 1 } };
    const v = validateExport(env);
    assert.equal(v.ok, false, '未拦截 ' + bad);
    assert.ok(v.errors.some((e) => e.includes('禁用字段')));
  }

  // 嵌套与数组里也要拦
  const nested = { ...base, payload: { a: [{ b: { verdict: 'good' } }] } };
  assert.equal(validateExport(nested).ok, false);

  // 口径里同样拦
  const inConv = { ...base, conventions: { ...base.conventions, 运势: 'x' } };
  assert.equal(validateExport(inConv).ok, false);

  // 大小写不敏感、按子串匹配
  const upper = { ...base, payload: { GoodFortuneScore: 1 } };
  assert.equal(validateExport(upper).ok, false);
});

test('校验：禁用词表是键名机械检查，拦不住中性键名承载吉凶判断', () => {
  const base = sampleEnvelopes()[1][1];
  // 这是已知局限，如实写进测试：不假装它能做内容审核
  const neutral = { ...base, payload: { score: 88, note: '大吉' } };
  assert.equal(validateExport(neutral).ok, true);
  assert.ok(FORBIDDEN_PAYLOAD_KEYS.length > 10);
});

test('来源：未知 id 抛错；登记表如实含未核与不可商用条目', () => {
  assert.throws(() => provenanceOf('不存在的来源'), /未知的数据来源/);
  const all = Object.values(PROVENANCE);
  assert.ok(all.length >= 12);
  const unverified = all.filter((p) => p.commercialUse === 'unverified').map((p) => p.id);
  const notCleared = all.filter((p) => p.commercialUse === 'not-cleared').map((p) => p.id);
  assert.ok(unverified.includes('usno-deltat'));
  assert.ok(unverified.includes('hko-lunar'));
  assert.ok(unverified.includes('zijinshan'));
  assert.ok(notCleared.includes('stellarium'));
  // 每条都必须写明许可与说明，不允许留空
  for (const p of all) {
    assert.ok(p.licence.length > 0, p.id);
    assert.ok(p.note.length > 0, p.id);
  }
});

test('来源：未核许可条目会原样出现在导出里，不被默认值掩盖', () => {
  const env = sampleEnvelopes()[0][1];
  const unverified = env.provenance.filter((p) => p.commercialUse === 'unverified').map((p) => p.id);
  assert.ok(unverified.includes('hko-lunar'));
  assert.ok(unverified.includes('zijinshan'));
});

test('脱敏：八字是准标识符，未显式确认时拒绝执行', () => {
  const baziEnv = sampleEnvelopes()[0][1];
  assert.throws(() => redactExport(baziEnv), /四柱是准标识符/);
  assert.throws(() => redactExport(baziEnv, {}), /四柱是准标识符/);
  assert.throws(() => redactExport(baziEnv, { acknowledgeQuasiIdentifying: false }), /四柱是准标识符/);
});

test('脱敏：确认后清掉个人信息键，但仍标记为含个人信息并附告警', () => {
  const baziEnv = sampleEnvelopes()[0][1];
  const red = redactExport(baziEnv, { acknowledgeQuasiIdentifying: true });
  assert.equal(red.redacted, true);
  assert.equal(red.input.fields.birthUtcMs, null);
  assert.equal(red.input.fields.birthPlaceName, null);
  assert.equal(red.input.fields.birthLongitude, null);
  // 四柱仍可反推生辰，所以不能声称已匿名
  assert.equal(red.input.containsPersonalData, true);
  assert.ok(red.notes.some((n) => n.includes('仍属个人信息')));
  assert.ok(validateExport(red).ok);
  // 原信封不被修改
  assert.equal(baziEnv.redacted, false);
  assert.equal(baziEnv.input.fields.birthPlaceName, '上海');
});

test('脱敏：非准标识符种类直接脱敏，且不再标记含个人信息', () => {
  const moonEnv = sampleEnvelopes()[4][1];
  const red = redactExport(moonEnv);
  assert.equal(red.redacted, true);
  assert.equal(red.input.containsPersonalData, false);
  assert.ok(!red.notes.some((n) => n.includes('仍属个人信息')));
  assert.ok(validateExport(red).ok);
});

test('扁平化：口径里的非标量值转成规范化 JSON 字符串', () => {
  const f = flattenConventions({ b: 1, a: 'x', c: true, d: null, e: { z: 1, y: 2 }, f: [1, 2], g: undefined });
  assert.deepEqual(Object.keys(f), ['a', 'b', 'c', 'd', 'e', 'f']);
  assert.equal(f.e, '{"y":2,"z":1}');
  assert.equal(f.f, '[1,2]');
  assert.equal(f.d, null);
  assert.throws(() => flattenConventions({ a: Number.NaN }), /非有限数值/);
});

test('wallSunlight 导出：必须显式传入实际使用的 ΔT', () => {
  const plan = analyzeFloorPlan([
    { x: 0, y: 0 },
    { x: 10, y: 0 },
    { x: 10, y: 8 },
    { x: 0, y: 8 },
  ]);
  const env = exportWallSunlight(
    [],
    { seconds: 69.2, source: 'usno-table', reliable: true, uncertaintySeconds: 0 },
    { stepMinutes: 5, minAltitudeDeg: 0, zoneOffsetHours: 8 },
    plain({}),
    T,
  );
  assert.ok(validateExport(env).ok);
  assert.equal(env.deltaT.applicable, true);
  assert.equal(env.deltaT.entries.length, 1);
  assert.equal(env.conventions.stepMinutes, 5);
  assert.equal(env.conventions.minAltitudeDeg, 0);
  assert.ok(plan.walls.length === 4);
});
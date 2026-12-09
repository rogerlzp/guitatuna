import test from 'node:test';
import assert from 'node:assert/strict';
import { isDeepStrictEqual } from 'node:util';
import * as engine from '../src/index.ts';
import { lunarDateFromUtc, dayNumberOfJdUtc } from '../src/cal/lunar.ts';
import { houAt } from '../src/culture/phenology.ts';
import { moonPhaseAt } from '../src/astro/moon.ts';
import { utcMsToJd, jdUtcToJde } from '../src/astro/time.ts';

const T = Date.UTC(2026, 5, 15, 6, 30, 0);

test('门面：五条路径的关键符号都可从 src/index.ts 取到', () => {
  const names = [
    'luopanReading', 'calculateWmm',
    'solarTermsForYear', 'trueSolarTime', 'moonPhaseAt', 'sunMansion', 'lunarDateFromUtc', 'bazi',
    'sunTimes', 'analyzeFloorPlan', 'sunPath', 'floorPlanSectors', 'anchorSectors', 'wallSectors',
    'environmentNotes', 'ENVIRONMENT_CONVENTION', 'ENVIRONMENT_BOUNDARY',
    'bazhaiReading', 'xuanKongChart', 'FENGSHUI_GLOSSARY', 'glossaryEntry',
    'houAt', 'festivalsOnDay',
    'exportBazi', 'validateExport', 'exportSunPath', 'exportFengshuiLayout',
    'ENGINE_MANIFEST', 'dailyAlmanac',
  ];
  for (const name of names) {
    assert.ok(name in engine, '缺符号 ' + name);
  }
  assert.equal(engine.ENGINE_MANIFEST.paths.length, 5);
});

test('每日一节气：子结果与直接调用一致（门面不改变行为）', () => {
  const a = engine.dailyAlmanac(T);
  const jdUtc = utcMsToJd(T);
  const conv = jdUtcToJde(jdUtc, {});
  assert.ok(isDeepStrictEqual(a.lunar, lunarDateFromUtc(T, {})), 'lunar 与直接调用不一致');
  assert.ok(isDeepStrictEqual(a.hou, houAt(T, {})), 'hou 与直接调用不一致');
  assert.ok(isDeepStrictEqual(a.moonPhase, moonPhaseAt(conv.jde)), 'moonPhase 与直接调用不一致');
  assert.equal(a.dayNumber, dayNumberOfJdUtc(jdUtc, {}));
});

test('每日一节气：口径回显与实际生效值一致', () => {
  const a = engine.dailyAlmanac(T);
  const m = a.lunar.month;
  assert.equal(a.conventions.lunar.resolvedMonthDayBoundaryClock, m.dayBoundaryClock);
  assert.equal(a.conventions.lunar.resolvedTermDayBoundaryClock, m.termDayBoundaryClock);
  assert.equal(a.conventions.lunar.resolvedLmtUntilYear, m.lmtUntilYear);
  assert.equal(a.conventions.lunar.dayBoundaryClock, 'utc+8');
  assert.equal(a.conventions.lunar.zhongqiRule, 'beijing-day');
  assert.equal(a.conventions.lunar.ambiguitySeconds, 30);
  assert.equal(a.conventions.hou.orderSystem, a.hou.orderSystem);
  assert.equal(a.conventions.hou.division, a.hou.division);
  assert.equal(a.conventions.mansion.frame, a.sunMansion.conventions.frame);
  assert.equal(a.conventions.deltaT.seconds, jdUtcToJde(utcMsToJd(T), {}).deltaT.seconds);
});

test('每日一节气：口径透传（historical / 节气日界 / 候口径 / 固定 ΔT / 节日开关 / 宿参考系）', () => {
  const h = engine.dailyAlmanac(Date.UTC(1916, 1, 3, 20, 0, 0), { lunar: { dayBoundaryClock: 'historical' } });
  assert.equal(h.conventions.lunar.dayBoundaryClock, 'historical');
  assert.equal(h.conventions.lunar.resolvedMonthDayBoundaryClock, 'beijing-lmt');
  assert.equal(h.conventions.lunar.resolvedLmtUntilYear, 1929);

  const t2 = engine.dailyAlmanac(T, { lunar: { termDayBoundaryClock: 'beijing-lmt' } });
  assert.equal(t2.conventions.lunar.resolvedTermDayBoundaryClock, 'beijing-lmt');
  assert.equal(t2.conventions.lunar.resolvedMonthDayBoundaryClock, 'utc+8', '指定节气口径不应改变月首口径');

  const g = engine.dailyAlmanac(T, { hou: { orderSystem: 'shixunjie-received', division: 'equal-duration' } });
  assert.equal(g.hou.orderSystem, 'shixunjie-received');
  assert.equal(g.hou.division, 'equal-duration');
  assert.ok(!isDeepStrictEqual(g.hou, engine.dailyAlmanac(T).hou), '换候口径后结果应变化');

  const f = engine.dailyAlmanac(T, { deltaT: { model: 'fixed', fixedSeconds: 0 } });
  assert.equal(f.conventions.deltaT.source, 'fixed');
  assert.equal(f.conventions.deltaT.seconds, 0);
  assert.equal(f.hou.boundaries[0].deltaT.seconds, 0);

  const nv = engine.dailyAlmanac(T, { festival: { includeVariants: false } });
  assert.equal(nv.conventions.festival.includeVariants, false);
  assert.ok(nv.festivals.every((x) => x.variantId === null), '关闭变体后不应再出现变体');

  const m = engine.dailyAlmanac(T, { mansion: { frame: 'mean' } });
  assert.equal(m.sunMansion.conventions.frame, 'mean');
});

test('每日一节气：ΔT 不可靠时必须在 notes 里明说', () => {
  // 1960 年早于 USNO 实测表起点（1973-02），ΔT 只能取 Espenak-Meeus 多项式
  const a = engine.dailyAlmanac(Date.UTC(1960, 0, 1, 12, 0, 0));
  assert.equal(a.conventions.deltaT.source, 'espenak-meeus');
  assert.equal(a.conventions.deltaT.reliable, false);
  assert.ok(a.notes.some((n) => n.includes('ΔT')), 'notes 应含 ΔT 提示，实际：' + a.notes.join(' / '));
});

test('每日一节气：同一输入两次调用结果完全相同（确定性）', () => {
  assert.ok(isDeepStrictEqual(engine.dailyAlmanac(T), engine.dailyAlmanac(T)));
});

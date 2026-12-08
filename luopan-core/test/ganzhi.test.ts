import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import {
  bazi,
  SEXAGENARY,
  STEMS,
  BRANCHES,
  civilDayNumber,
  ganzhiIndex60OfDayNumber,
  ganzhiIndex60OfYear,
  DAY_GANZHI_OFFSET,
  JIAZI_YEAR,
} from '../src/cal/ganzhi.ts';
import { HIDDEN_STEMS_BY_BRANCH } from '../src/cal/zanggan.ts';

const BJ = 8 * 3600 * 1000;
function bjUtc(y: number, m: number, d: number, h: number, mi = 0): number {
  return Date.UTC(y, m - 1, d, h, mi, 0) - BJ;
}
function pillars(r: ReturnType<typeof bazi>): string {
  return r.year.stem + r.year.branch + ' ' + r.month.stem + r.month.branch + ' ' +
    r.day.stem + r.day.branch + ' ' + r.hour.stem + r.hour.branch;
}

test('干支：六十甲子表自洽（0 = 甲子，天干地支同步循环）', () => {
  assert.equal(SEXAGENARY.length, 60);
  assert.equal(SEXAGENARY[0], '甲子');
  assert.equal(SEXAGENARY[59], '癸亥');
  for (let i = 0; i < 60; i++) {
    assert.equal(SEXAGENARY[i], STEMS[i % 10] + BRANCHES[i % 12]);
  }
  assert.equal(SEXAGENARY[ganzhiIndex60OfYear(JIAZI_YEAR)], '甲子');
  assert.equal(SEXAGENARY[ganzhiIndex60OfYear(2026)], '丙午');
  assert.equal(SEXAGENARY[ganzhiIndex60OfYear(1984 + 60)], '甲子');
});

test('干支：日干支与紫金山天文台 14 个锚点全部一致', () => {
  const gz = JSON.parse(readFileSync(new URL('./fixtures/ganzhi-day-anchors.json', import.meta.url), 'utf8'));
  assert.ok(gz.anchors.length >= 14, '锚点数应不少于 14');
  for (const a of gz.anchors) {
    const [y, m, d] = a.date.split('-').map(Number);
    const idx = ganzhiIndex60OfDayNumber(civilDayNumber(y, m, d));
    assert.equal(SEXAGENARY[idx], a.ganzhi, a.date + ' 日干支不一致');
    if (typeof a.ganzhiIndex60 === 'number') {
      assert.equal(idx, a.ganzhiIndex60, a.date + ' 六十甲子下标不一致');
    }
  }
});

test('干支：连续两日干支序差恒为 1（跨 60 回绕）', () => {
  const start = civilDayNumber(1900, 1, 1);
  for (let i = 0; i < 40000; i++) {
    const a = ganzhiIndex60OfDayNumber(start + i);
    const b = ganzhiIndex60OfDayNumber(start + i + 1);
    assert.equal((b - a + 60) % 60, 1, '第 ' + i + ' 日与次日干支序差不为 1');
  }
  assert.equal(DAY_GANZHI_OFFSET, 49);
});

test('八字：2026-02-04 05:00 北京时间（立春后）= 丙午 庚寅 己酉 丁卯', () => {
  const r = bazi(bjUtc(2026, 2, 4, 5), 120, { timeBase: 'beijing' });
  assert.equal(pillars(r), '丙午 庚寅 己酉 丁卯');
  assert.equal(r.ganzhiYear, 2026);
  assert.equal(r.lunar.lunarYear, 2025);
  assert.equal(r.lunar.monthNumber, 12);
  assert.equal(r.lunar.lunarDay, 17);
});

test('八字：口径全部写进结果，且与传入一致', () => {
  const r = bazi(bjUtc(2026, 6, 15, 12), 121.47, {
    timeBase: 'true-solar',
    yearBoundary: 'chunjie',
    dayBoundary: 'zi-hour',
    lateZiStem: 'next-day',
    ambiguitySeconds: 90,
  });
  assert.equal(r.conventions.timeBase, 'true-solar');
  assert.equal(r.conventions.yearBoundary, 'chunjie');
  assert.equal(r.conventions.dayBoundary, 'zi-hour');
  assert.equal(r.conventions.lateZiStem, 'next-day');
  assert.equal(r.conventions.ambiguitySeconds, 90);
  assert.equal(r.conventions.zhongqiRule, 'beijing-day');
  assert.ok(r.conventions.hiddenStemOrder.length > 0);
  assert.ok(r.conventions.dayGanzhiFormula.includes('49'));
  assert.ok(r.conventions.yearGanzhiAnchor.includes('1984'));
  assert.ok(Math.abs(r.time.longitudeCorrectionMinutes - (121.47 - 120) * 4) < 1e-9);
  assert.ok(r.deltaT.seconds > 60);
});

test('八字：yearBoundary 切换生效（立春 vs 春节）', () => {
  const ms = bjUtc(2026, 2, 4, 5);
  const lichun = bazi(ms, 120, { timeBase: 'beijing', yearBoundary: 'lichun' });
  const chunjie = bazi(ms, 120, { timeBase: 'beijing', yearBoundary: 'chunjie' });
  assert.equal(lichun.year.stem + lichun.year.branch, '丙午');
  assert.equal(chunjie.year.stem + chunjie.year.branch, '乙巳');
  assert.equal(lichun.month.stem + lichun.month.branch, '庚寅');
  assert.equal(chunjie.month.stem + chunjie.month.branch, '戊寅');
  assert.equal(lichun.day.stem + lichun.day.branch, chunjie.day.stem + chunjie.day.branch);
  assert.equal(lichun.hour.stem + lichun.hour.branch, chunjie.hour.stem + chunjie.hour.branch);
});

test('八字：dayBoundary 切换生效（23:00 换日）', () => {
  const ms = bjUtc(2026, 6, 15, 23, 30);
  const midnight = bazi(ms, 120, { timeBase: 'beijing', dayBoundary: 'midnight', lateZiStem: 'next-day' });
  const ziHour = bazi(ms, 120, { timeBase: 'beijing', dayBoundary: 'zi-hour' });
  assert.equal(midnight.day.stem + midnight.day.branch, '庚申');
  assert.equal(ziHour.day.stem + ziHour.day.branch, '辛酉');
});

test('八字：lateZiStem 切换生效（23:00-24:00 时干取当日或次日日干）', () => {
  const ms = bjUtc(2026, 6, 15, 23, 30);
  const same = bazi(ms, 120, { timeBase: 'beijing', dayBoundary: 'midnight', lateZiStem: 'same-day' });
  const next = bazi(ms, 120, { timeBase: 'beijing', dayBoundary: 'midnight', lateZiStem: 'next-day' });
  assert.equal(same.day.stem + same.day.branch, next.day.stem + next.day.branch);
  assert.equal(same.hour.branch, '子');
  assert.equal(next.hour.branch, '子');
  assert.equal(same.hour.stem + same.hour.branch, '丙子');
  assert.equal(next.hour.stem + next.hour.branch, '戊子');
  const dflt = bazi(ms, 120, { timeBase: 'beijing', dayBoundary: 'midnight' });
  assert.equal(dflt.conventions.lateZiStem, 'next-day');
  assert.equal(dflt.hour.stem + dflt.hour.branch, '戊子');
});

test('八字：距立春不足阈值时标记歧义并给出另一种年柱', () => {
  const probe = bazi(bjUtc(2026, 2, 4, 5), 120, { timeBase: 'beijing', yearBoundary: 'lichun' });
  const lichun = probe.boundaries.find((b) => b.kind === 'lichun');
  assert.ok(lichun, '结果应包含立春边界');
  const nearUtc = lichun.wallMs - BJ - 30 * 1000;
  const r = bazi(nearUtc, 120, { timeBase: 'beijing', yearBoundary: 'lichun', ambiguitySeconds: 60 });
  assert.equal(r.year.ambiguous, true, '距立春 30 秒应标记歧义');
  assert.equal(r.year.stem + r.year.branch, '乙巳', '立春前应为乙巳');
  assert.ok(r.year.alternative, '歧义时应给出另一种结果');
  assert.equal(r.year.alternative.stem + r.year.alternative.branch, '丙午');
  const far = bazi(bjUtc(2026, 5, 1, 12), 120, { timeBase: 'beijing', yearBoundary: 'lichun' });
  assert.equal(far.year.ambiguous, false);
  assert.equal(far.year.alternative, null);
});

test('八字：距时辰界不足阈值时标记歧义', () => {
  const r = bazi(bjUtc(2026, 6, 15, 1, 0) + 20 * 1000, 120, { timeBase: 'beijing', ambiguitySeconds: 60 });
  assert.equal(r.hour.ambiguous, true);
  assert.equal(r.hour.branch, '丑');
  assert.ok(r.hour.alternative);
  assert.equal(r.hour.alternative.branch, '子');
});

test('八字：真太阳时与北京时间在远离东经 120 度处给出不同时柱', () => {
  const ms = bjUtc(2026, 6, 15, 2, 0);
  const bj = bazi(ms, 87.6, { timeBase: 'beijing' });
  const tst = bazi(ms, 87.6, { timeBase: 'true-solar' });
  assert.equal(bj.hour.branch, '丑', '北京时间 02:00 应为丑时');
  assert.equal(tst.hour.branch, '子', '真太阳时约 23:50（前一日）应为子时');
  assert.notEqual(bj.day.stem + bj.day.branch, tst.day.stem + tst.day.branch);
  assert.ok(Math.abs(tst.time.longitudeCorrectionMinutes - (87.6 - 120) * 4) < 1e-9);
});

test('八字：地支藏干表与已核对的 fixture 逐支一致', () => {
  const zg = JSON.parse(readFileSync(new URL('./fixtures/zanggan.json', import.meta.url), 'utf8'));
  for (let i = 0; i < 12; i++) {
    const branch = BRANCHES[i];
    assert.deepEqual([...HIDDEN_STEMS_BY_BRANCH[i]], zg.table[branch], branch + ' 支藏干与 fixture 不一致');
  }
  const r = bazi(bjUtc(2026, 2, 4, 5), 120, { timeBase: 'beijing' });
  assert.deepEqual([...r.year.hiddenStems], zg.table[r.year.branch]);
  assert.deepEqual([...r.day.hiddenStems], zg.table[r.day.branch]);
});

test('八字：ΔT 不可靠时给出提示且不给虚构不确定性', () => {
  const r = bazi(bjUtc(1914, 6, 15, 12), 120, { timeBase: 'beijing' });
  assert.equal(r.deltaT.reliable, false);
  assert.equal(r.deltaT.source, 'espenak-meeus');
  assert.equal(r.deltaT.uncertaintySeconds, null);
  assert.ok(r.notes.some((n) => n.includes('ΔT')));
});

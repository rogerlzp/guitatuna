// 日界时钟口径（dayBoundaryClock）的回归测试。
//
// 背景与证据见 docs/lunar-rules-sources.md 与
// test/fixtures/hko-monthstart-known-deviations.json。
import test from 'node:test';
import assert from 'node:assert/strict';
import {
  buildLunarMonths,
  findLunarMonth,
  dayNumberOfJdUtc,
  termDayNumberOfJdUtc,
  civilDateOfDayNumber,
  DEFAULT_LMT_UNTIL_YEAR,
} from '../src/cal/lunar.ts';
import { solarTermsForYear } from '../src/astro/solar-terms.ts';
import { utcMsToJd } from '../src/astro/time.ts';
import { bazi, civilDayNumber, ganzhiIndex60OfDayNumber, SEXAGENARY } from '../src/cal/ganzhi.ts';
import { festivalDate } from '../src/culture/festivals.ts';

function fmt(d) {
  return String(d.year).padStart(4, '0') + '-' + String(d.month).padStart(2, '0') + '-' + String(d.day).padStart(2, '0');
}

function monthOf(months, lunarYear, monthNumber, isLeap) {
  const m = months.find(function (x) {
    return x.lunarYear === lunarYear && x.monthNumber === monthNumber && x.isLeap === isLeap;
  });
  return m === undefined ? null : m;
}

test('日界时钟：默认 utc+8 不改变既有结果（回归）', () => {
  const months = buildLunarMonths(2024, 2026);
  assert.equal(fmt(monthOf(months, 2026, 1, false).startDate), '2026-02-17');
  assert.equal(fmt(monthOf(months, 2025, 6, true).startDate), '2025-07-25');
  for (const m of months) {
    assert.equal(m.dayBoundaryClock, 'utc+8');
    assert.equal(m.altBoundaryStartDayNumber, null);
  }
});

test('日界时钟：historical 口径下 1916 春节与香港天文台一致（02-03）', () => {
  const months = buildLunarMonths(1915, 1917, { dayBoundaryClock: 'historical' });
  const ny = monthOf(months, 1916, 1, false);
  assert.equal(fmt(ny.startDate), '1916-02-03');
  assert.equal(ny.dayBoundaryClock, 'beijing-lmt');
  assert.equal(ny.boundarySensitive, true);
  assert.equal(ny.altBoundaryStartDayNumber, ny.startDayNumber + 1);
});

test('日界时钟：historical 口径同时修正 1914 十月与 1920 十月', () => {
  const months = buildLunarMonths(1913, 1921, { dayBoundaryClock: 'historical' });
  assert.equal(fmt(monthOf(months, 1914, 10, false).startDate), '1914-11-17');
  assert.equal(fmt(monthOf(months, 1920, 10, false).startDate), '1920-11-10');
});

test('日界时钟：1906 四月在两种口径下结果不同（已知未解偏差）', () => {
  const utc8 = buildLunarMonths(1905, 1907, { dayBoundaryClock: 'utc+8' });
  const lmt = buildLunarMonths(1905, 1907, { dayBoundaryClock: 'beijing-lmt' });
  assert.equal(fmt(monthOf(utc8, 1906, 4, false).startDate), '1906-04-24');
  assert.equal(fmt(monthOf(lmt, 1906, 4, false).startDate), '1906-04-23');
});

test('日界时钟：beijing-lmt 一律套用会破坏 1987 闰六月（因此不作默认）', () => {
  const utc8 = buildLunarMonths(1986, 1988, { dayBoundaryClock: 'utc+8' });
  const lmt = buildLunarMonths(1986, 1988, { dayBoundaryClock: 'beijing-lmt' });
  assert.notEqual(findLunarMonth(1987, 6, true, { dayBoundaryClock: 'utc+8' }), null);
  assert.equal(findLunarMonth(1987, 6, true, { dayBoundaryClock: 'beijing-lmt' }), null);
  assert.notEqual(findLunarMonth(1987, 7, true, { dayBoundaryClock: 'beijing-lmt' }), null);
  assert.equal(monthOf(utc8, 1987, 6, true).startDayNumber + 0, monthOf(utc8, 1987, 6, true).startDayNumber);
  assert.notEqual(monthOf(lmt, 1987, 7, true), null);
});

test('日界时钟：切换年窗口两端（1921 / 1933）给出同样的关键结果', () => {
  for (const y of [1921, 1933]) {
    const months = buildLunarMonths(1919, 1934, { dayBoundaryClock: 'historical', lmtUntilYear: y });
    assert.equal(fmt(monthOf(months, 1920, 10, false).startDate), '1920-11-10', '切换年 ' + y);
    assert.equal(fmt(monthOf(months, 1933, 6, false).startDate), '1933-07-23', '切换年 ' + y);
  }
  assert.equal(DEFAULT_LMT_UNTIL_YEAR, 1929);
});

test('日界时钟：日序轴不变（两种时钟下 2000-01-01 仍是 2451545）', () => {
  const jd = utcMsToJd(Date.UTC(2000, 0, 1, 8, 0, 0));
  assert.equal(dayNumberOfJdUtc(jd, { dayBoundaryClock: 'utc+8' }), 2451545);
  assert.equal(dayNumberOfJdUtc(jd, { dayBoundaryClock: 'beijing-lmt' }), 2451545);
});

test('日界时钟：八字排盘在 historical 口径下取到 1916 春节，且干支日轴不变', () => {
  const ms = Date.UTC(1916, 1, 3, 4, 0, 0); // 北京时间 1916-02-03 12:00
  const r = bazi(ms, 116.4, { timeBase: 'beijing', dayBoundaryClock: 'historical' });
  assert.equal(r.conventions.dayBoundaryClock, 'historical');
  assert.equal(r.conventions.lmtUntilYear, 1929);
  assert.equal(r.lunar.monthNumber, 1);
  assert.equal(r.lunar.lunarDay, 1);
  assert.equal(r.lunar.month.dayBoundaryClock, 'beijing-lmt');
  // 干支日轴不随日界时钟改变：日柱应等于该公历日的干支
  const idx = ganzhiIndex60OfDayNumber(civilDayNumber(1916, 2, 3));
  assert.equal(r.day.stem + r.day.branch, SEXAGENARY[idx]);
});

test('日界时钟：节日在 historical 口径下 1916 春节为 02-03', () => {
  const occ = festivalDate('春节', 1916, undefined, { lunar: { dayBoundaryClock: 'historical' } });
  assert.notEqual(occ, null);
  assert.equal(occ.dayNumber, civilDayNumber(1916, 2, 3));
});

test('节气日期口径可与月首口径分离（termDayBoundaryClock）', () => {
  // 1917 大雪：本引擎交节在北京时间 1917-12-08 00:01:05；按北京地方平太阳时是 12-07 23:46:45
  const term = solarTermsForYear(1917).find(function (t) { return t.name === '大雪'; });
  const iso = function (opts) {
    return fmt(civilDateOfDayNumber(termDayNumberOfJdUtc(term.jdUtc, opts)));
  };
  assert.equal(iso({ dayBoundaryClock: 'utc+8' }), '1917-12-08');
  assert.equal(iso({ dayBoundaryClock: 'beijing-lmt' }), '1917-12-07');
  // 月首用 historical、节气日期单独指定 utc+8：节气日期不受月首口径影响
  assert.equal(iso({ dayBoundaryClock: 'historical', termDayBoundaryClock: 'utc+8' }), '1917-12-08');
  // 不指定时沿用月首口径
  assert.equal(iso({ dayBoundaryClock: 'historical' }), '1917-12-07');

  // 月份上记录实际生效的节气日期时钟
  const months = buildLunarMonths(1915, 1917, {
    dayBoundaryClock: 'historical',
    termDayBoundaryClock: 'utc+8',
  });
  const ny = monthOf(months, 1916, 1, false);
  assert.equal(fmt(ny.startDate), '1916-02-03');
  assert.equal(ny.dayBoundaryClock, 'beijing-lmt');
  assert.equal(ny.termDayBoundaryClock, 'utc+8');

  const dflt = buildLunarMonths(1915, 1917);
  assert.equal(monthOf(dflt, 1916, 1, false).termDayBoundaryClock, 'utc+8');
});

test('日界时钟：三个偏差月的初一对 ΔT 不敏感（0-40 秒）', () => {
  for (const fixed of [0, 20, 40]) {
    const months = buildLunarMonths(1913, 1921, {
      dayBoundaryClock: 'utc+8',
      deltaT: { model: 'fixed', fixedSeconds: fixed },
    });
    assert.equal(fmt(monthOf(months, 1914, 10, false).startDate), '1914-11-18', 'ΔT=' + fixed);
    assert.equal(fmt(monthOf(months, 1916, 1, false).startDate), '1916-02-04', 'ΔT=' + fixed);
    assert.equal(fmt(monthOf(months, 1920, 10, false).startDate), '1920-11-11', 'ΔT=' + fixed);
  }
});

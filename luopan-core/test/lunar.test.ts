import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import {
  buildLunarMonths,
  lunarDateFromUtc,
  lunarDateFromDayNumber,
  findLunarMonth,
  beijingDayNumber,
  beijingDateOfJdUtc,
  civilDateOfDayNumber,
} from '../src/cal/lunar.ts';
import { utcMsToJd } from '../src/astro/time.ts';

const hko = JSON.parse(readFileSync(new URL('./fixtures/hko-lunar.json', import.meta.url), 'utf8'));

// 全区间只构建一次，供下面多个测试复用（构建 200 年约 16 秒）
const ALL = buildLunarMonths(1901, 2100);

function pad(n: number, w = 2): string { return String(n).padStart(w, '0'); }
function fmt(d: { year: number; month: number; day: number }): string {
  return pad(d.year, 4) + '-' + pad(d.month) + '-' + pad(d.day);
}

test('农历：北京日序与公历日期互转自洽', () => {
  // 北京时间 2000-01-01 的日序应为 2451545
  assert.equal(beijingDayNumber(utcMsToJd(Date.UTC(2000, 0, 1, 8, 0, 0))), 2451545);
  // 北京时间 2000-01-02 04:00（= UTC 2000-01-01 20:00）应属 1 月 2 日
  assert.equal(beijingDayNumber(utcMsToJd(Date.UTC(2000, 0, 1, 20, 0, 0))), 2451546);
  for (const iso of ['1901-01-01', '1967-03-11', '2000-02-29', '2026-02-17', '2100-12-31']) {
    const [y, m, d] = iso.split('-').map(Number);
    const n = beijingDayNumber(utcMsToJd(Date.UTC(y, m - 1, d, 12, 0, 0)));
    assert.equal(fmt(civilDateOfDayNumber(n)), iso, iso + ' 日序往返不一致');
  }
});

test('农历：初一是「包含朔时刻的北京日」，当天早于朔时刻也属初一', () => {
  // 2025-08-23 的朔在北京时间 14:06 左右；当天 02:00 应已是七月初一
  const d = lunarDateFromUtc(Date.UTC(2025, 7, 23, 2, 0, 0) - 8 * 3600 * 1000);
  assert.equal(d.lunarDay, 1, '朔当天早于朔时刻应仍为初一');
  assert.equal(d.monthNumber, 7);
  assert.equal(d.isLeapMonth, false);
  // 前一天 23:00 应属上一月最后一天
  const prev = lunarDateFromUtc(Date.UTC(2025, 7, 22, 23, 0, 0) - 8 * 3600 * 1000);
  assert.equal(prev.lunarDay, prev.monthDayCount, '朔前一天应是上一月最后一天');
  assert.equal(prev.monthNumber, 6);
});

test('农历：春节日期与香港天文台官方表一致', () => {
  const months = buildLunarMonths(2024, 2030);
  const hkoNewYear = new Map<number, string>();
  for (const h of hko.monthStarts) {
    if (h.monthNumber === 1 && !h.isLeap) hkoNewYear.set(Number(h.date.slice(0, 4)), h.date);
  }
  for (const m of months) {
    if (m.monthNumber !== 1 || m.isLeap) continue;
    assert.equal(fmt(m.startDate), hkoNewYear.get(m.lunarYear), m.lunarYear + ' 年春节不一致');
  }
});

test('农历：2025 闰六月、2028 闰五月、2033 闰十一月（与官方表一致）', () => {
  const months = buildLunarMonths(2024, 2034);
  const leaps = months.filter((m) => m.isLeap).map((m) => m.lunarYear + '闰' + m.monthNumber);
  assert.ok(leaps.includes('2025闰6'), '应含 2025 闰六月，实际 ' + leaps.join(','));
  assert.ok(leaps.includes('2028闰5'), '应含 2028 闰五月，实际 ' + leaps.join(','));
  assert.ok(leaps.includes('2033闰11'), '应含 2033 闰十一月，实际 ' + leaps.join(','));
  // 2033 闰十一月初一 = 2033-12-22（官方表）
  const m33 = findLunarMonth(2033, 11, true);
  assert.ok(m33, '应存在 2033 闰十一月');
  assert.equal(fmt(m33.startDate), '2033-12-22');
});

test('农历：中气归属口径可切换，且 2025 年两种口径给出不同闰月（口径实证）', () => {
  const day = buildLunarMonths(2024, 2026, { zhongqiRule: 'beijing-day' });
  const inst = buildLunarMonths(2024, 2026, { zhongqiRule: 'instant' });
  const leapDay = day.filter((m) => m.isLeap).map((m) => m.lunarYear + '闰' + m.monthNumber);
  const leapInst = inst.filter((m) => m.isLeap).map((m) => m.lunarYear + '闰' + m.monthNumber);
  assert.deepEqual(leapDay, ['2025闰6'], 'beijing-day 口径应为闰六月（与官方表一致）');
  assert.deepEqual(leapInst, ['2025闰7'], 'instant 口径会把处暑算进前一个月，得到闰七月');
});

test('农历：朔时刻贴近北京午夜时可判定歧义，且 secondsToNearestMidnight 与标记自洽', () => {
  // 200 年 2463 个月，朔落在午夜前后 60 秒内的期望个数约 1.7，实测 2 个左右属正常。
  const strict = ALL.filter((m) => m.ambiguous);
  assert.ok(strict.length <= 5, '默认 30 秒阈值下歧义月份应极少，实际 ' + strict.length);
  for (const m of strict) {
    assert.ok(m.secondsToNearestMidnight < 30, '歧义月份距午夜应不足 30 秒');
    assert.ok(m.alternativeStartDayNumber !== null);
    assert.equal(Math.abs(m.alternativeStartDayNumber - m.startDayNumber), 1, '另一种初一应相差 1 天');
  }
  // 距午夜 30~3600 秒的月份：命中更多，但默认阈值下不应标记歧义
  const loose = ALL.filter((m) => m.secondsToNearestMidnight >= 30 && m.secondsToNearestMidnight < 3600);
  assert.ok(loose.length > 0, '应存在距午夜 30~3600 秒的月份');
  for (const m of loose) {
    assert.equal(m.ambiguous, false, '默认阈值下这些月份不应标记歧义');
    assert.equal(m.alternativeStartDayNumber, null);
  }
  // 已知实例：1914-11-18 的朔在北京时间 00:01:49（距午夜约 110 秒）
  const m1914 = ALL.find((m) => fmt(m.startDate) === '1914-11-18');
  assert.ok(m1914, '应存在 1914-11-18 的月首');
  assert.ok(Math.abs(m1914.secondsToNearestMidnight - 109.8) < 1, '1914-11-18 朔距午夜应约 110 秒');
});

test('农历：1901-2100 全区间闰月与官方表逐条一致（含中气截断回归）', () => {
  // 回归背景：早期版本的中气列表用写死的迭代上限，200 年区间会静默截断，
  // 导致 2068 年之后闰月位置连锁错乱。全区间比对才能覆盖这个 bug。
  const mineLeap = ALL
    .filter((m) => m.isLeap && m.lunarYear >= 1901 && m.lunarYear <= 2100)
    .map((m) => fmt(m.startDate));
  const hkoLeap = hko.monthStarts.filter((h: { isLeap: boolean }) => h.isLeap).map((h: { date: string }) => h.date);
  assert.deepEqual(mineLeap, hkoLeap);
});

test('农历：月号不随调用区间改变（跨公历年的同一农历月编号一致）', () => {
  // 回归背景：序列首月曾按「冬至**时刻**」回溯选取（朔 ≤ 冬至时刻）。但冬至时刻可能
  // 早于同一北京日内的朔时刻（如 2014-12-22 冬至 07:03、朔 09:36 北京时间），此时会把
  // 首月取成前一个月（十月），使整段月号偏移一位；偏移量还随查询所在的公历年不同而不同，
  // 于是同一农历月在公历跨年两侧被编成两个月号（2015-12-31 → 十一月，2016-01-01 → 十二月）。
  const a = lunarDateFromUtc(Date.UTC(2015, 11, 31, 4, 0, 0)); // 北京 2015-12-31 12:00
  const b = lunarDateFromUtc(Date.UTC(2016, 0, 1, 4, 0, 0)); // 北京 2016-01-01 12:00
  assert.equal(a.lunarYear, 2015);
  assert.equal(a.monthNumber, 11);
  assert.equal(b.lunarYear, 2015);
  assert.equal(b.monthNumber, 11);
  assert.equal(b.lunarDay, a.lunarDay + 1, '跨年两侧应是同一农历月的连续两天');
  // 春节锚点：农历 2016 年正月初一应为 2016-02-08
  const cny = buildLunarMonths(2015, 2016).find((m) => m.lunarYear === 2016 && m.monthNumber === 1 && !m.isLeap);
  assert.ok(cny, '应存在 2016 年正月');
  assert.equal(fmt(cny.startDate), '2016-02-08');
});

test('农历：按日序查询与按时刻查询结果一致', () => {
  for (const iso of ['2026-02-17T04:00:00Z', '2026-06-15T02:54:00Z', '2033-12-22T01:00:00Z']) {
    const ms = Date.parse(iso);
    const a = lunarDateFromUtc(ms);
    const b = lunarDateFromDayNumber(beijingDayNumber(utcMsToJd(ms)));
    assert.equal(a.lunarYear, b.lunarYear);
    assert.equal(a.monthNumber, b.monthNumber);
    assert.equal(a.lunarDay, b.lunarDay);
    assert.equal(a.isLeapMonth, b.isLeapMonth);
  }
});

test('农历：beijingDateOfJdUtc 按北京时间取日期（不是 UTC）', () => {
  // UTC 2026-02-16 20:00 = 北京时间 2026-02-17 04:00
  const d = beijingDateOfJdUtc(utcMsToJd(Date.UTC(2026, 1, 16, 20, 0, 0)));
  assert.deepEqual(d, { year: 2026, month: 2, day: 17 });
});

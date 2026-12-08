import { test } from 'node:test';
import assert from 'node:assert/strict';

import { solarTermsForYear } from '../src/astro/solar-terms.ts';
import { buildLunarMonths, beijingDayNumber } from '../src/cal/lunar.ts';
import { BRANCHES, civilDayNumber, ganzhiIndex60OfDayNumber } from '../src/cal/ganzhi.ts';
import {
  HOU_DIVISIONS,
  HOU_ORDER_SYSTEMS,
  HOU_TERMS,
  RECEIVED_ORDER_SWAP,
  houAt,
  houNameSequence,
  houOfTerm,
  houTable,
} from '../src/culture/phenology.ts';
import {
  FESTIVALS,
  LEAP_MONTH_POLICY,
  festivalDate,
  festivalDatesForLunarYear,
  festivalsInGregorianYear,
  festivalsOnDay,
} from '../src/culture/festivals.ts';

function iso(d) {
  return d.year + '-' + String(d.month).padStart(2, '0') + '-' + String(d.day).padStart(2, '0');
}

test('物候：数据表 24 节气 × 3 候 = 72 候，视黄经与引擎节气口径一致', () => {
  assert.equal(HOU_TERMS.length, 24);
  let n = 0;
  for (const t of HOU_TERMS) {
    assert.equal(t.hou.length, 3, t.solarTerm);
    assert.equal(t.solarLongitudeDeg % 15, 0, t.solarTerm);
    for (const h of t.hou) {
      assert.equal(h.category, null, '物候类别各来源均未给出，必须为 null');
      n++;
    }
  }
  assert.equal(n, 72);
});

test('物候：两套归属口径只差四个节气，候名多重集合不变', () => {
  const common = houNameSequence('common');
  const received = houNameSequence('shixunjie-received');
  assert.equal(common.length, 72);
  assert.equal(received.length, 72);
  assert.deepEqual(common.slice().sort(), received.slice().sort());
  const diff = [];
  for (let i = 0; i < 24; i++) {
    const a = houTable('common')[i];
    const b = houTable('shixunjie-received')[i];
    if (a.hou.map((h) => h.name).join('/') !== b.hou.map((h) => h.name).join('/')) diff.push(a.solarTerm);
  }
  assert.deepEqual(diff.slice().sort(), Object.keys(RECEIVED_ORDER_SWAP).sort());
  // 今本口径下，惊蛰挂的是通行本雨水的候组
  assert.equal(houOfTerm('惊蛰', 1, 'shixunjie-received').name, '獭祭鱼');
  assert.equal(houOfTerm('惊蛰', 1, 'common').name, '桃始华');
});

test('物候：三种划分口径下候边界单调、时长为正、候序合法', () => {
  const T = Date.UTC(2026, 1, 4, 12, 0, 0);
  for (const division of HOU_DIVISIONS) {
    for (const orderSystem of HOU_ORDER_SYSTEMS) {
      const r = houAt(T, { division, orderSystem });
      assert.equal(r.division, division);
      assert.equal(r.orderSystem, orderSystem);
      assert.ok(r.houIndex === 1 || r.houIndex === 2 || r.houIndex === 3);
      assert.equal(r.boundaries.length, 4);
      for (let i = 1; i < 4; i++) {
        assert.ok(r.boundaries[i].utcMs > r.boundaries[i - 1].utcMs, division + ' 边界不单调');
      }
      assert.ok(r.houEndUtcMs > r.houStartUtcMs);
      assert.ok(r.houStartUtcMs >= r.boundaries[0].utcMs);
      assert.ok(r.houEndUtcMs <= r.boundaries[3].utcMs);
      for (const b of r.boundaries) {
        assert.equal(typeof b.deltaT.seconds, 'number');
        assert.equal(typeof b.deltaT.reliable, 'boolean');
      }
    }
  }
});

test('物候：2026 立春交节与 solar-terms 模块一致，边界后 1 毫秒归后一候', () => {
  const lichun = solarTermsForYear(2026).find((t) => t.name === '立春');
  const r = houAt(Date.UTC(2026, 1, 4, 12, 0, 0));
  assert.equal(r.solarTerm, '立春');
  assert.equal(r.boundaries[0].utcMs, lichun.utcMs);
  assert.equal(beijingDayNumber(r.boundaries[0].jdUtc), civilDayNumber(2026, 2, 4));
  assert.equal(houAt(r.boundaries[1].utcMs + 1).houIndex, 2);
  assert.equal(houAt(r.boundaries[1].utcMs - 1).houIndex, 1);
  assert.equal(houAt(r.boundaries[0].utcMs - 1).solarTerm, '大寒');
});

test('物候：非法口径与非法候序抛错', () => {
  assert.throws(() => houAt(Date.UTC(2026, 1, 4), { division: 'nope' }));
  assert.throws(() => houAt(Date.UTC(2026, 1, 4), { orderSystem: 'nope' }));
  assert.throws(() => houOfTerm('立春', 4));
  assert.throws(() => houOfTerm('不存在', 1));
});

test('节日：15 个节日、9 个变体，闰月口径常量已定义', () => {
  assert.equal(FESTIVALS.length, 15);
  assert.equal(FESTIVALS.reduce((s, f) => s + f.variants.length, 0), 9);
  assert.equal(LEAP_MONTH_POLICY, 'first-non-leap');
});

test('节日：2025 与 2026 的关键日期锚点', () => {
  const y2025 = festivalDatesForLunarYear(2025);
  const y2026 = festivalDatesForLunarYear(2026);
  const pick = (list, name, variantId = null) => list.find((o) => o.name === name && o.variantId === variantId);
  assert.equal(iso(pick(y2025, '春节').date), '2025-01-29');
  assert.equal(iso(pick(y2025, '端午节').date), '2025-05-31');
  assert.equal(iso(pick(y2025, '中秋节').date), '2025-10-06');
  assert.equal(iso(pick(y2025, '清明节').date), '2025-04-04');
  assert.equal(iso(pick(y2025, '冬至节').date), '2025-12-21');
  assert.equal(iso(pick(y2026, '春节').date), '2026-02-17');
  assert.equal(iso(pick(y2026, '端午节').date), '2026-06-19');
  assert.equal(iso(pick(y2026, '中秋节').date), '2026-09-25');
  assert.equal(iso(pick(y2026, '清明节').date), '2026-04-05');
  assert.equal(iso(pick(y2026, '冬至节').date), '2026-12-22');
});

test('节日：除夕是次年春节的前一日；土家族过赶年再早一天', () => {
  const eve = festivalDate('除夕', 2025);
  const spring = festivalDate('春节', 2026);
  assert.equal(eve.dayNumber + 1, spring.dayNumber);
  assert.equal(iso(eve.date), '2026-02-16');
  const ganian = festivalDate('除夕', 2025, 'tujia-ganian');
  assert.equal(ganian.dayNumber + 1, eve.dayNumber);
  assert.equal(ganian.lunarMonth, 12);
});

test('节日：清明节与 solar-terms 的清明同日，寒食为前一日', () => {
  const qingming = solarTermsForYear(2026).find((t) => t.name === '清明');
  const main = festivalDate('清明节', 2026);
  const hanshi = festivalDate('清明节', 2026, 'hanshi-previous-day');
  assert.equal(main.dayNumber, beijingDayNumber(qingming.jdUtc));
  assert.equal(hanshi.dayNumber, main.dayNumber - 1);
  assert.equal(main.solarTermUtcMs, qingming.utcMs);
});

test('节日：上巳变体是三月的巳日；上旬无巳日时回退并显式标记', () => {
  const y2026 = festivalDate('上巳节', 2026, 'first-si-day-of-month-3');
  assert.equal(y2026.lunarMonth, 3);
  assert.ok(y2026.lunarDay <= 10, '未回退时必须落在上旬');
  assert.equal(y2026.fallback, null);
  assert.equal(BRANCHES[ganzhiIndex60OfDayNumber(y2026.dayNumber) % 12], '巳');

  // 1913 年三月上旬没有巳日：回退为该月第一个巳日，并标记口径冲突
  const y1913 = festivalDate('上巳节', 1913, 'first-si-day-of-month-3');
  assert.equal(y1913.fallback, 'branch-day-out-of-window');
  assert.equal(y1913.lunarMonth, 3);
  assert.ok(y1913.lunarDay === 11 || y1913.lunarDay === 12, '回退应落在十一或十二');
  assert.equal(BRANCHES[ganzhiIndex60OfDayNumber(y1913.dayNumber) % 12], '巳');
  assert.ok(y1913.notes.some((n) => n.includes('窗口内没有')));
});

test('节日：闰月只改公历对应日期，同月号有闰月时取非闰月', () => {
  // 2025 有闰六月：中秋仍是八月十五
  const mid2025 = festivalDate('中秋节', 2025);
  assert.equal(iso(mid2025.date), '2025-10-06');
  assert.equal(mid2025.isLeapMonth, false);
  assert.equal(mid2025.lunarMonth, 8);

  // 找一个「闰月月号与某节日同号」的年份，逐条验证取的是非闰月
  const months = buildLunarMonths(1990, 2000);
  let checked = 0;
  for (let y = 1990; y <= 2000; y++) {
    const leapNumbers = new Set(months.filter((m) => m.lunarYear === y && m.isLeap).map((m) => m.monthNumber));
    if (leapNumbers.size === 0) continue;
    for (const o of festivalDatesForLunarYear(y, { months })) {
      if (o.ruleType === 'solar-term' || o.dayNumber === null) continue;
      if (!leapNumbers.has(o.lunarMonth)) continue;
      checked++;
      assert.equal(o.isLeapMonth, false, y + ' ' + o.name + ' 落在闰月');
      const m = months.find((mm) => mm.lunarYear === y && mm.monthNumber === o.lunarMonth && !mm.isLeap);
      assert.ok(o.dayNumber >= m.startDayNumber && o.dayNumber < m.startDayNumber + m.dayCount);
    }
  }
  assert.ok(checked > 0, '1990-2000 之间应至少有一个同号闰月年份');
});

test('节日：按日查询与按公历年查询', () => {
  const spring = festivalDate('春节', 2026);
  const onDay = festivalsOnDay(spring.dayNumber);
  assert.ok(onDay.some((o) => o.name === '春节' && o.variantId === null));
  const in2026 = festivalsInGregorianYear(2026);
  assert.ok(in2026.some((o) => o.name === '春节' && iso(o.date) === '2026-02-17'));
  assert.ok(in2026.some((o) => o.name === '除夕' && iso(o.date) === '2026-02-16'));
  for (const o of in2026) assert.equal(o.date.year, 2026);
  // 升序
  for (let i = 1; i < in2026.length; i++) assert.ok(in2026[i].dayNumber >= in2026[i - 1].dayNumber);
});

test('节日：未知节日名或未知变体返回 null；includeVariants=false 只出主口径', () => {
  assert.equal(festivalDate('不存在的节日', 2026), null);
  assert.equal(festivalDate('春节', 2026, 'no-such-variant'), null);
  const mainOnly = festivalDatesForLunarYear(2026, { includeVariants: false });
  assert.equal(mainOnly.length, FESTIVALS.length);
  assert.ok(mainOnly.every((o) => o.variantId === null));
});

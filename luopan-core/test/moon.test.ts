import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import {
  nextPrincipalPhaseJde,
  phaseAtOrBeforeJde,
  moonPhaseAt,
  moonSunElongationDeg,
  searchElongationJde,
  searchElongationBackwardJde,
} from '../src/astro/moon.ts';
import { jdUtcToJde, jdeToJdUtc, utcMsToJd } from '../src/astro/time.ts';

const PHASE_KEY = { '朔': 'newMoon', '上弦': 'firstQuarter', '望': 'fullMoon', '下弦': 'lastQuarter' } as const;

test('月相：2026 年主月相与香港天文台官方表一致（抽样，容差 60 秒）', () => {
  const mp = JSON.parse(readFileSync(new URL('./fixtures/moon-phases-2026.json', import.meta.url), 'utf8'));
  // 抽样：每 5 条取 1 条，覆盖四个相位
  const picked = mp.phases.filter((_: unknown, i: number) => i % 5 === 0);
  assert.ok(picked.length >= 10, '抽样数应不少于 10');
  for (const p of picked) {
    const key = PHASE_KEY[p.phase as keyof typeof PHASE_KEY];
    assert.ok(key, '未知相位名 ' + p.phase);
    const expectedMs = Date.parse(p.utc);
    const jdeProbe = jdUtcToJde(utcMsToJd(expectedMs + 2 * 86400000)).jde;
    const jde = phaseAtOrBeforeJde(key, jdeProbe);
    const diffSec = (jdeToJdUtc(jde).jdUtc - utcMsToJd(expectedMs)) * 86400;
    assert.ok(
      Math.abs(diffSec) <= 60,
      p.date + ' ' + p.phase + ' 差 ' + diffSec.toFixed(1) + ' 秒，超过 60 秒容差',
    );
  }
});

test('月相：反向搜索不会漏掉窗口内的第二个穿越点（回归）', () => {
  // 回归背景：不能用「从起点前 31 天做前向搜索」实现「不晚于起点的最后一个朔」——
  // 朔望月在 29.27~29.83 天之间浮动，31 天窗口可能含两个穿越点。
  const jde = jdUtcToJde(utcMsToJd(Date.UTC(2026, 5, 1))).jde;
  const nm1 = nextPrincipalPhaseJde('newMoon', jde);
  // 起点落在 nm1 之后 0.5 天：此时窗口 [起点-31, 起点] 内可能同时含 nm1 与更早的一个朔
  const found = phaseAtOrBeforeJde('newMoon', nm1 + 0.5);
  const diffSec = (found - nm1) * 86400;
  assert.ok(
    Math.abs(diffSec) < 1,
    '应返回紧邻起点之前的那个朔，实际偏差 ' + diffSec.toFixed(3) + ' 秒',
  );
  // 起点落在 nm1 之前 0.5 天：应返回更早的那个朔
  const nm0 = phaseAtOrBeforeJde('newMoon', nm1 - 0.5);
  const gap = (nm1 - nm0) * 86400 / 3600;
  assert.ok(gap > 700 && gap < 720, '上一个朔应距约 29.5 天，实际 ' + gap.toFixed(2) + ' 小时');
});

test('月相：前向与反向搜索互为逆运算', () => {
  const jde = jdUtcToJde(utcMsToJd(Date.UTC(2026, 0, 1))).jde;
  const full = nextPrincipalPhaseJde('fullMoon', jde);
  // 起点落在该相之后 0.5 天：反向搜索应回到该相
  const back = phaseAtOrBeforeJde('fullMoon', full + 0.5);
  assert.ok(Math.abs(back - full) * 86400 < 1, '反向搜索偏差 ' + ((back - full) * 86400).toFixed(3) + ' 秒');
  // 从该相之前 0.5 天做前向搜索，应回到同一时刻
  // （注意：前向函数是「不早于起点的第一个」，从相位之后起搜得到的是下一个望）
  const fwd = searchElongationJde(180, back - 0.5);
  assert.ok(Math.abs(fwd - full) * 86400 < 1, '前向搜索偏差 ' + ((fwd - full) * 86400).toFixed(3) + ' 秒');
  // 起点落在该相之前 0.5 天：反向搜索应返回上一个该相（约 29.5 天前）
  const prev = phaseAtOrBeforeJde('fullMoon', full - 0.5);
  const gapHours = (full - prev) * 24;
  assert.ok(gapHours > 700 && gapHours < 720, '上一个望应距约 29.5 天，实际 ' + gapHours.toFixed(2) + ' 小时');
});

test('月相：望时照亮比例接近 1，朔时接近 0', () => {
  const jde = jdUtcToJde(utcMsToJd(Date.UTC(2026, 0, 1))).jde;
  const full = nextPrincipalPhaseJde('fullMoon', jde);
  const newMoon = nextPrincipalPhaseJde('newMoon', jde);
  assert.ok(moonPhaseAt(full).illuminatedFraction > 0.995);
  assert.ok(moonPhaseAt(newMoon).illuminatedFraction < 0.005);
  assert.equal(moonPhaseAt(full).phaseName, '望');
  assert.equal(moonPhaseAt(newMoon).phaseName, '朔');
});

test('月相：八个月相名覆盖 360 度且首尾相接', () => {
  const jde = jdUtcToJde(utcMsToJd(Date.UTC(2026, 3, 1))).jde;
  const names = new Set<string>();
  for (let i = 0; i < 30; i++) {
    names.add(moonPhaseAt(jde + i).phaseName);
  }
  assert.equal(names.size, 8, '一个月内应出现全部 8 个月相名，实际 ' + [...names].join(','));
});

test('月相：日月黄经差随时间单调递增（相邻 0.5 天增量在合理范围）', () => {
  const jde = jdUtcToJde(utcMsToJd(Date.UTC(2026, 6, 1))).jde;
  let prev = moonSunElongationDeg(jde);
  for (let i = 1; i <= 60; i++) {
    const cur = moonSunElongationDeg(jde + i * 0.5);
    let d = cur - prev;
    if (d < -180) d += 360;
    if (d > 180) d -= 360;
    assert.ok(d > 4 && d < 8, '每 0.5 天黄经差应增加约 6.1 度，实际 ' + d.toFixed(3));
    prev = cur;
  }
});

test('月相：反向搜索在窗口不足时抛错而不是静默返回', () => {
  assert.throws(() => searchElongationBackwardJde(0, 2451545, 5), RangeError);
});

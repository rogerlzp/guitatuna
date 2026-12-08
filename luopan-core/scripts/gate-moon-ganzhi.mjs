// 月相门禁 + 干支纪日锚点核对。
// 月相基准：香港天文台官方 XML（UTC+8），交叉验证源为紫金山《2026年日历资料》、NAOJ、USNO。
// 各源之间本身存在 ±1 分钟差异（不同 ΔT/星历口径），因此门禁容差必须大于跨源分歧，
// 否则会把「基准源之间的差异」误记成引擎误差。
import { readFileSync } from 'node:fs';
import { phaseAtOrBeforeJde } from '../src/astro/moon.ts';
import { jdUtcToJde, jdeToJdUtc, utcMsToJd } from '../src/astro/time.ts';

const PHASE_KEY = { '朔': 'newMoon', '上弦': 'firstQuarter', '望': 'fullMoon', '下弦': 'lastQuarter' };

// ---------------- 月相 ----------------
const mp = JSON.parse(readFileSync('test/fixtures/moon-phases-2026.json', 'utf8'));
const rows = [];
for (const p of mp.phases) {
  const key = PHASE_KEY[p.phase];
  if (!key) { console.log('未知月相名: ' + p.phase); continue; }
  const expectedMs = Date.parse(p.utc);
  const jdeProbe = jdUtcToJde(utcMsToJd(expectedMs + 2 * 86400000)).jde;
  const jde = phaseAtOrBeforeJde(key, jdeProbe);
  const conv = jdeToJdUtc(jde);
  const diffSec = (conv.jdUtc - utcMsToJd(expectedMs)) * 86400;
  rows.push({
    date: p.date, time: p.time, phase: p.phase,
    diffSec,
    crossMin: p.maxCrossSourceDiffMinutes ?? 0,
    deltaT: conv.deltaT.seconds,
    deltaTSource: conv.deltaT.source,
    reliable: conv.deltaT.reliable,
  });
}

const abs = rows.map((r) => Math.abs(r.diffSec));
const maxAbs = Math.max(...abs);
const mean = abs.reduce((a, b) => a + b, 0) / abs.length;
const worst = rows.reduce((a, b) => (Math.abs(b.diffSec) > Math.abs(a.diffSec) ? b : a));
console.log('=== 2026 年主月相门禁 ===');
console.log('比对 ' + rows.length + ' 个（基准：HKO 官方 XML，UTC+8）');
console.log('平均绝对差 ' + mean.toFixed(1) + ' 秒，最大绝对差 ' + maxAbs.toFixed(1) + ' 秒');
console.log('最差项：' + worst.date + ' ' + worst.time + ' ' + worst.phase + ' 差 ' + worst.diffSec.toFixed(1) + ' 秒（跨源分歧 ' + worst.crossMin + ' 分钟）');
const within60 = rows.filter((r) => Math.abs(r.diffSec) <= 60).length;
const within120 = rows.filter((r) => Math.abs(r.diffSec) <= 120).length;
console.log('|差| <= 60 秒：' + within60 + ' / ' + rows.length + '；<= 120 秒：' + within120 + ' / ' + rows.length);
console.log('ΔT 口径：' + [...new Set(rows.map((r) => r.deltaTSource))].join(',') + '；可靠 ' + rows.filter((r) => r.reliable).length + ' / ' + rows.length);
console.log('');
console.log('|差| > 60 秒的项：');
for (const r of rows.filter((x) => Math.abs(x.diffSec) > 60)) {
  console.log('  ' + r.date + ' ' + r.time + ' ' + r.phase + ' 差 ' + r.diffSec.toFixed(1) + ' 秒，跨源分歧 ' + r.crossMin + ' 分钟');
}

// ---------------- 干支纪日 ----------------
console.log('');
console.log('=== 干支纪日锚点核对 ===');
const gz = JSON.parse(readFileSync('test/fixtures/ganzhi-day-anchors.json', 'utf8'));
console.log('锚点字段示例: ' + JSON.stringify(gz.anchors[0]));
const STEMS = ['甲','乙','丙','丁','戊','己','庚','辛','壬','癸'];
const BRANCHES = ['子','丑','寅','卯','辰','巳','午','未','申','酉','戌','亥'];
const SEX = [];
for (let i = 0; i < 60; i++) SEX.push(STEMS[i % 10] + BRANCHES[i % 12]);
function dayNumberOf(iso) { return Math.round(Date.parse(iso + 'T00:00:00Z') / 86400000) + 2440588; }
function ganzhiOf(iso) { const n = dayNumberOf(iso); return SEX[(((n + 49) % 60) + 60) % 60]; }

let ok = 0; let bad = 0;
for (const a of gz.anchors) {
  const expected = a.ganzhi ?? a.dayGanzhi ?? a.value ?? a.ganzhiDay ?? null;
  const mine = ganzhiOf(a.date);
  if (expected === null) { console.log('  ' + a.date + ' 字段名未知，实际字段: ' + Object.keys(a).join(',')); continue; }
  if (mine === expected) ok++;
  else { bad++; console.log('  不一致 ' + a.date + '：我=' + mine + ' 基准=' + expected); }
}
console.log('公式 (JDN + 49) mod 60：一致 ' + ok + '，不一致 ' + bad);

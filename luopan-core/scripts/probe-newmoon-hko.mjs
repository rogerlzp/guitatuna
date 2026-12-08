// 探测：三个「初一与 HKO 差一天」的月份，用 astronomy-engine 独立复算朔时刻，
// 并检查本引擎 ΔT 的来源与实测表覆盖范围。
//
// 用法：node scripts/probe-newmoon-hko.mjs
import * as Astronomy from 'astronomy-engine';
import { buildLunarMonths } from '../src/cal/lunar.ts';
import { deltaT, utcMsToJd, jdToUtcMs } from '../src/astro/time.ts';

const months = buildLunarMonths(1901, 2100);
const targets = [
  { label: '1914 十月', start: '1914-11-17' },
  { label: '1916 正月', start: '1916-02-03' },
  { label: '1920 十月', start: '1920-11-10' },
];

function bj(ms) {
  return new Date(ms + 8 * 3600 * 1000).toISOString().replace('T', ' ').slice(0, 19);
}

for (const t of targets) {
  const p = t.start.split('-').map(Number);
  const probe = Date.UTC(p[0], p[1] - 1, p[2], 0, 0, 0);
  const ours = months.find((m) => Math.abs(m.startUtcMs - probe) < 3 * 86400000);
  const ae = Astronomy.SearchMoonPhase(0, new Date(probe - 2 * 86400000), 6);
  const aeMs = ae.date.getTime();
  const d = deltaT(utcMsToJd(ours.startUtcMs));
  console.log(t.label);
  console.log('  本引擎朔（北京）      ' + bj(ours.startUtcMs) + '   距午夜 ' + ours.secondsToNearestMidnight.toFixed(1) + ' s');
  console.log('  astronomy-engine 朔（北京） ' + bj(aeMs) + '   差 ' + ((ours.startUtcMs - aeMs) / 1000).toFixed(1) + ' s');
  console.log('  ΔT = ' + d.seconds.toFixed(3) + ' s，来源 ' + d.source + '，reliable=' + d.reliable + '，不确定度 ' + d.uncertaintySeconds);
  console.log('');
}

// 实测表覆盖范围
const table = await import('../src/astro/deltat-table.ts');
const keys = Object.keys(table);
console.log('deltat-table 导出：' + keys.join(', '));
for (const k of keys) {
  const v = table[k];
  if (Array.isArray(v)) {
    console.log('  ' + k + '：数组长度 ' + v.length + '，首项 ' + JSON.stringify(v[0]) + '，末项 ' + JSON.stringify(v[v.length - 1]));
  } else {
    console.log('  ' + k + '：' + typeof v);
  }
}

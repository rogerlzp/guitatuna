// 探测：日界口径假设检验。
//
// 三个「初一与 HKO 差一天」的月份，其朔都落在北京时间 00:01-00:05。
// 假设 H：HKO 对照表的历史段日界用的是**北京地方时**（东经 116°25′，UTC+7:45:40），
// 比 UTC+8 早 14 分 20 秒。若假设成立，则**所有**朔落在北京时间 [00:00, 00:14:20) 的月份，
// HKO 的初一都应比本引擎早一天；落在 [23:45:40, 24:00) 的月份应完全一致。
//
// 用法：node scripts/probe-newmoon-dayboundary.mjs
import { readFileSync } from 'node:fs';
import { buildLunarMonths } from '../src/cal/lunar.ts';
import { civilDayNumber } from '../src/cal/ganzhi.ts';

const hko = JSON.parse(readFileSync('test/fixtures/hko-lunar.json', 'utf8'));
const months = buildLunarMonths(1901, 2100);

const hkoStarts = hko.monthStarts
  .map((m) => {
    const p = m.date.split('-').map(Number);
    return { dayNumber: civilDayNumber(p[0], p[1], p[2]), date: m.date, monthNumber: m.monthNumber, isLeap: m.isLeap };
  })
  .sort((a, b) => a.dayNumber - b.dayNumber);

// 北京时间当日秒数
function bjSecondOfDay(ms) {
  const bj = ms + 8 * 3600 * 1000;
  const dayStart = Math.floor(bj / 86400000) * 86400000;
  return (bj - dayStart) / 1000;
}

const LMT_SHIFT = 14 * 60 + 20; // 860 s
const buckets = {
  'A 00:00-00:14:20（地方时假设应全部差一天）': { lo: 0, hi: LMT_SHIFT, rows: [] },
  'B 23:45:40-24:00（地方时假设应全部一致）': { lo: 86400 - LMT_SHIFT, hi: 86400, rows: [] },
  'C 00:14:20-01:00': { lo: LMT_SHIFT, hi: 3600, rows: [] },
  'D 23:00-23:45:40': { lo: 82800, hi: 86400 - LMT_SHIFT, rows: [] },
};
const diffHist = {};
let unmatched = 0;

for (const m of months) {
  const cands = hkoStarts.filter((h) => h.monthNumber === m.monthNumber && h.isLeap === m.isLeap);
  let best = null;
  for (const h of cands) {
    const d = h.dayNumber - m.startDayNumber;
    if (Math.abs(d) <= 2 && (best === null || Math.abs(d) < Math.abs(best.dayNumber - m.startDayNumber))) best = h;
  }
  if (best === null) { unmatched++; continue; }
  const diff = best.dayNumber - m.startDayNumber;
  diffHist[diff] = (diffHist[diff] || 0) + 1;
  const s = bjSecondOfDay(m.startUtcMs);
  for (const [name, b] of Object.entries(buckets)) {
    if (s >= b.lo && s < b.hi) {
      b.rows.push({
        ours: m.startDate.year + '-' + String(m.startDate.month).padStart(2, '0') + '-' + String(m.startDate.day).padStart(2, '0'),
        hko: best.date,
        diff,
        bjTime: new Date(m.startUtcMs + 8 * 3600 * 1000).toISOString().slice(11, 19),
      });
    }
  }
}

console.log('本引擎月份 ' + months.length + '；HKO 月首 ' + hkoStarts.length + '；未匹配 ' + unmatched);
console.log('HKO 初一 − 本引擎初一 的分布：' + JSON.stringify(diffHist));
console.log('');
for (const [name, b] of Object.entries(buckets)) {
  const nonZero = b.rows.filter((r) => r.diff !== 0);
  console.log(name + '：共 ' + b.rows.length + ' 个朔，其中与 HKO 不一致 ' + nonZero.length + ' 个');
  for (const r of b.rows) {
    console.log('    本引擎 ' + r.ours + '（北京 ' + r.bjTime + '）  HKO ' + r.hko + '  差 ' + r.diff);
  }
  console.log('');
}

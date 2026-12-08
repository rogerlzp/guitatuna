// 诊断：本引擎的农历月初一 vs HKO 官方对照表的 monthStarts。
//
// 用途：定位「初一差一天」的具体月份，并给出该月朔时刻距北京午夜的秒数，
// 以判断是模型精度内的刀锋情形，还是系统性偏差。
//
// 用法：node scripts/diag-hko-monthstart.mjs [起始年] [结束年]
import { readFileSync } from 'node:fs';
import { buildLunarMonths } from '../src/cal/lunar.ts';
import { civilDayNumber } from '../src/cal/ganzhi.ts';

const Y0 = Number(process.argv[2] || 1901);
const Y1 = Number(process.argv[3] || 2100);
const hko = JSON.parse(readFileSync('test/fixtures/hko-lunar.json', 'utf8'));
const months = buildLunarMonths(Y0, Y1);

const hkoStarts = hko.monthStarts
  .map((m) => {
    const p = m.date.split('-').map(Number);
    return { dayNumber: civilDayNumber(p[0], p[1], p[2]), date: m.date, monthNumber: m.monthNumber, isLeap: m.isLeap, monthName: m.monthName };
  })
  .filter((m) => {
    const y = Number(m.date.slice(0, 4));
    return y >= Y0 && y <= Y1;
  })
  .sort((a, b) => a.dayNumber - b.dayNumber);

const oursByStart = new Map();
for (const m of months) oursByStart.set(m.startDayNumber, m);

function bjTime(ms) {
  const d = new Date(ms + 8 * 3600 * 1000);
  return d.toISOString().replace('T', ' ').slice(0, 19);
}

const rows = [];
for (const h of hkoStarts) {
  const ours = oursByStart.get(h.dayNumber);
  if (ours !== undefined) {
    if (ours.monthNumber !== h.monthNumber || ours.isLeap !== h.isLeap) {
      rows.push({ kind: '月名不同', hko: h.date + ' ' + h.monthName, ours: ours.startDate.year + '-' + String(ours.startDate.month).padStart(2, '0') + '-' + String(ours.startDate.day).padStart(2, '0') + ' ' + ours.monthNumber + (ours.isLeap ? '闰' : ''), sec: ours.secondsToNearestMidnight, amb: ours.ambiguous, bj: bjTime(ours.startUtcMs), dt: ours.deltaT.seconds, dtSrc: ours.deltaT.source });
    }
    continue;
  }
  const near = months.filter((m) => Math.abs(m.startDayNumber - h.dayNumber) === 1);
  rows.push({
    kind: '初一差一天',
    hko: h.date + ' ' + h.monthName,
    ours: near.map((m) => m.startDate.year + '-' + String(m.startDate.month).padStart(2, '0') + '-' + String(m.startDate.day).padStart(2, '0') + ' ' + m.monthNumber + (m.isLeap ? '闰' : '')).join(' / '),
    sec: near.map((m) => m.secondsToNearestMidnight).join(' / '),
    amb: near.map((m) => m.ambiguous).join(' / '),
    bj: near.map((m) => bjTime(m.startUtcMs)).join(' / '),
    dt: near.map((m) => m.deltaT.seconds).join(' / '),
    dtSrc: near.map((m) => m.deltaT.source).join(' / '),
  });
}

console.log('HKO 月首 ' + hkoStarts.length + ' 条；本引擎月份 ' + months.length + ' 个；差异 ' + rows.length + ' 条');
const byKind = {};
for (const r of rows) byKind[r.kind] = (byKind[r.kind] || 0) + 1;
console.log('分类：' + JSON.stringify(byKind));
console.log('');
for (const r of rows.slice(0, 40)) console.log(JSON.stringify(r));

// 差异月份的朔时刻距北京午夜秒数分布
const secs = [];
for (const r of rows) {
  if (r.kind !== '初一差一天') continue;
  for (const s of String(r.sec).split(' / ')) secs.push(Number(s));
}
if (secs.length > 0) {
  secs.sort((a, b) => a - b);
  console.log('');
  console.log('差异月份的「朔距北京午夜秒数」：n=' + secs.length + ' 最小=' + secs[0] + ' 中位=' + secs[Math.floor(secs.length / 2)] + ' 最大=' + secs[secs.length - 1]);
}

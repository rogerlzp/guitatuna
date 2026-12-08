import { readFileSync } from 'node:fs';
import { buildLunarMonths } from '../src/cal/lunar.ts';

function pad(n, w = 2) { return String(n).padStart(w, '0'); }
function fmt(d) { return pad(d.year, 4) + '-' + pad(d.month) + '-' + pad(d.day); }

const hko = JSON.parse(readFileSync('test/fixtures/hko-lunar.json', 'utf8'));

// 1) 每年月首数
const perYear = {};
for (const h of hko.monthStarts) {
  const y = Number(h.date.slice(0, 4));
  perYear[y] = (perYear[y] || 0) + 1;
}
const odd = Object.entries(perYear).filter(([, c]) => c !== 12 && c !== 13);
console.log('月首数异常年份: ' + (odd.length ? JSON.stringify(odd) : '无'));

// 2) HKO 1967 全部月首
console.log('');
console.log('HKO 1967 月首:');
for (const h of hko.monthStarts) {
  if (h.date.startsWith('1967')) console.log('  ' + h.date + '  ' + h.monthName);
}
console.log('HKO 1967 月首数: ' + (perYear[1967] ?? 0));

// 3) 我方 1967
const mine67 = buildLunarMonths(1966, 1968, { zhongqiRule: 'beijing-day' });
console.log('');
console.log('我方 1967 月首:');
for (const m of mine67) {
  if (m.lunarYear === 1967) console.log('  ' + fmt(m.startDate) + '  ' + (m.isLeap ? '闰' : '') + m.monthNumber + '  天数=' + m.dayCount + ' 含中气=' + m.containsZhongqi);
}

// 4) 2068-2069 我方明细
const mine68 = buildLunarMonths(2067, 2070, { zhongqiRule: 'beijing-day' });
console.log('');
console.log('我方 2068-2069 月首明细:');
for (const m of mine68) {
  if (m.lunarYear === 2068 || m.lunarYear === 2069) {
    console.log('  ' + fmt(m.startDate) + '  农历' + m.lunarYear + '年' + (m.isLeap ? '闰' : '') + m.monthNumber + '  天数=' + m.dayCount + ' 含中气=' + m.containsZhongqi + ' 朔距午夜=' + m.secondsToNearestMidnight.toFixed(0) + 's');
  }
}
console.log('');
console.log('HKO 2068-2069 月首:');
for (const h of hko.monthStarts) {
  if (h.date.startsWith('2068') || h.date.startsWith('2069')) console.log('  ' + h.date + '  ' + h.monthName);
}

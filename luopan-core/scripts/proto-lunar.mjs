import { buildLunarMonths, lunarDateFromUtc } from '../src/cal/lunar.ts';
import { Solar } from 'lunar-javascript';

function pad(n, w = 2) { return String(n).padStart(w, '0'); }
function fmt(d) { return pad(d.year, 4) + '-' + pad(d.month) + '-' + pad(d.day); }

const t0 = Date.now();
const months = buildLunarMonths(2024, 2028);
const t1 = Date.now();
console.log('build 2024-2028: ' + (t1 - t0) + ' ms, 月数 ' + months.length);

console.log('--- 春节（正月初一） ---');
for (const m of months) {
  if (m.monthNumber === 1 && !m.isLeap) console.log('  农历 ' + m.lunarYear + ' 年正月初一 = ' + fmt(m.startDate));
}

console.log('--- 闰月 ---');
for (const m of months) {
  if (m.isLeap) console.log('  农历 ' + m.lunarYear + ' 年闰' + m.monthNumber + '月 初一 = ' + fmt(m.startDate));
}

console.log('--- 每月天数分布 ---');
const dist = {};
for (const m of months) dist[m.dayCount] = (dist[m.dayCount] || 0) + 1;
console.log('  ' + JSON.stringify(dist));

console.log('--- 歧义月首 ---');
for (const m of months) {
  if (m.ambiguous) console.log('  ' + m.lunarYear + ' 年' + m.monthNumber + '月 距午夜 ' + m.secondsToNearestMidnight.toFixed(1) + 's');
}

console.log('--- 2033 置闰难点 ---');
const m33 = buildLunarMonths(2032, 2034);
for (const m of m33) {
  if (m.lunarYear === 2033 || (m.lunarYear === 2032 && m.monthNumber >= 11)) {
    console.log('  农历 ' + m.lunarYear + ' 年' + (m.isLeap ? '闰' : '') + m.monthNumber + '月 初一=' + fmt(m.startDate) + ' 天数=' + m.dayCount + ' 含中气=' + m.containsZhongqi);
  }
}

console.log('--- 与 lunar-javascript 对拍（2024-2028） ---');
let bad = 0;
for (const m of months) {
  const s = Solar.fromYmd(m.startDate.year, m.startDate.month, m.startDate.day);
  const l = s.getLunar();
  const lm = l.getMonth();
  const ok = l.getDay() === 1 && l.getYear() === m.lunarYear && Math.abs(lm) === m.monthNumber && (lm < 0) === m.isLeap;
  if (!ok) {
    bad++;
    console.log('  不一致: 我=' + m.lunarYear + '/' + (m.isLeap ? '闰' : '') + m.monthNumber + '/1 (' + fmt(m.startDate) + ')  对方=' + l.getYear() + '/' + lm + '/' + l.getDay());
  }
  const lastDay = new Date(Date.UTC(m.startDate.year, m.startDate.month - 1, m.startDate.day + m.dayCount - 1));
  const l2 = Solar.fromYmd(lastDay.getUTCFullYear(), lastDay.getUTCMonth() + 1, lastDay.getUTCDate()).getLunar();
  if (l2.getDay() !== m.dayCount) {
    bad++;
    console.log('  月末不一致: 我=' + m.lunarYear + '/' + m.monthNumber + ' 末日序=' + m.dayCount + ' 对方=' + l2.getDay());
  }
}
console.log('  不一致条数: ' + bad + ' / ' + months.length);

console.log('--- 单点查日期 ---');
for (const iso of ['2026-02-17T04:00:00Z', '2026-06-15T02:54:00Z', '2026-09-25T16:00:00Z']) {
  const d = lunarDateFromUtc(Date.parse(iso));
  console.log('  ' + iso + ' -> 农历 ' + d.lunarYear + ' 年' + (d.isLeapMonth ? '闰' : '') + d.monthNumber + '月' + d.lunarDay + '日');
}

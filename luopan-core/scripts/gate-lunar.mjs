import { buildLunarMonths } from '../src/cal/lunar.ts';
import { Solar } from 'lunar-javascript';

function pad(n, w = 2) { return String(n).padStart(w, '0'); }
function fmt(d) { return pad(d.year, 4) + '-' + pad(d.month) + '-' + pad(d.day); }

const from = Number(process.argv[2] ?? 1901);
const to = Number(process.argv[3] ?? 2099);

for (const rule of ['instant', 'beijing-day']) {
  const t0 = Date.now();
  const months = buildLunarMonths(from, to, { zhongqiRule: rule });
  const t1 = Date.now();
  let bad = 0;
  const samples = [];
  for (const m of months) {
    if (m.lunarYear < from || m.lunarYear > to) continue;
    const l = Solar.fromYmd(m.startDate.year, m.startDate.month, m.startDate.day).getLunar();
    const lm = l.getMonth();
    const okHead = l.getDay() === 1 && l.getYear() === m.lunarYear && Math.abs(lm) === m.monthNumber && (lm < 0) === m.isLeap;
    const lastDay = new Date(Date.UTC(m.startDate.year, m.startDate.month - 1, m.startDate.day + m.dayCount - 1));
    const l2 = Solar.fromYmd(lastDay.getUTCFullYear(), lastDay.getUTCMonth() + 1, lastDay.getUTCDate()).getLunar();
    const okTail = l2.getDay() === m.dayCount;
    if (!okHead || !okTail) {
      bad++;
      if (samples.length < 12) {
        samples.push('    我=' + m.lunarYear + '/' + (m.isLeap ? '闰' : '') + m.monthNumber + ' 初一=' + fmt(m.startDate) + ' 天数=' + m.dayCount +
          '  对方=' + l.getYear() + '/' + lm + '/' + l.getDay() + ' 末日=' + l2.getDay());
      }
    }
  }
  const total = months.filter((m) => m.lunarYear >= from && m.lunarYear <= to).length;
  console.log('口径 ' + rule + '：' + (t1 - t0) + ' ms，比对 ' + total + ' 个月，不一致 ' + bad);
  for (const s of samples) console.log(s);
}

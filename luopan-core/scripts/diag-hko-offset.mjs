// 反推 HKO 历史表隐含的朔时刻偏移窗口。
// 做法：对每个月首，计算我方朔时刻相对最近北京午夜的带符号偏移（负=午夜前，正=午夜后），
// 并标出 HKO 的初一是否与我方一致。
//   若存在「我方在午夜前 x 秒且 HKO 一致」的样本，则 HKO 朔 = 我方 + δ 必须满足 δ < x；
//   若存在「我方在午夜后 y 秒且 HKO 不一致」的样本，则必须满足 δ < -y。
// 两者合起来给出 δ 的可行区间；区间为空说明 HKO 历史表不是单一系统偏移，而是精度有限。
import { readFileSync } from 'node:fs';
import { buildLunarMonths } from '../src/cal/lunar.ts';

const BJ = 8 / 24;
function pad(n, w = 2) { return String(n).padStart(w, '0'); }
function fmt(d) { return pad(d.year, 4) + '-' + pad(d.month) + '-' + pad(d.day); }
function dayNum(iso) { return Math.round(Date.parse(iso + 'T00:00:00Z') / 86400000); }

const hko = JSON.parse(readFileSync('test/fixtures/hko-lunar.json', 'utf8'));
const hkoDays = new Set(hko.monthStarts.map((h) => dayNum(h.date)));
const lo = dayNum(hko.monthStarts[0].date);
const hi = dayNum(hko.monthStarts[hko.monthStarts.length - 1].date);
const y0 = Number(hko.monthStarts[0].date.slice(0, 4));
const y1 = Number(hko.monthStarts[hko.monthStarts.length - 1].date.slice(0, 4));

const months = buildLunarMonths(y0, y1, { zhongqiRule: 'beijing-day' });

const rows = [];
for (const m of months) {
  const d = dayNum(fmt(m.startDate));
  if (d < lo || d > hi) continue;
  const x = m.startJdUtc + 0.5 + BJ;
  const frac = x - Math.floor(x);
  // 带符号偏移：frac 接近 0 表示刚过午夜（正），接近 1 表示快到午夜（负）
  const signed = frac <= 0.5 ? frac * 86400 : (frac - 1) * 86400;
  const agree = hkoDays.has(d);
  rows.push({ date: fmt(m.startDate), name: (m.isLeap ? '闰' : '') + m.monthNumber, signed, agree });
}

const near = rows.filter((r) => Math.abs(r.signed) < 900).sort((a, b) => a.signed - b.signed);
console.log('比对月数 ' + rows.length + '；|偏移| < 900 秒的月数 ' + near.length);
console.log('');
console.log('带符号偏移(秒)  一致  日期        月名');
for (const r of near) {
  console.log('  ' + r.signed.toFixed(1).padStart(10) + '     ' + (r.agree ? '是' : '否 ') + '   ' + r.date + '  ' + r.name);
}

// 可行区间
let upper = Infinity;   // δ 必须 < upper（来自「午夜前且一致」的样本）
let lower = -Infinity;  // δ 必须 < lower（来自「午夜后且不一致」的样本）
for (const r of near) {
  if (r.signed < 0 && r.agree) upper = Math.min(upper, -r.signed);
  if (r.signed > 0 && !r.agree) lower = Math.max(lower, -r.signed);
}
console.log('');
console.log('由「午夜前且一致」样本得 δ < ' + (upper === Infinity ? '无约束' : upper.toFixed(1)));
console.log('由「午夜后且不一致」样本得 δ < ' + (lower === -Infinity ? '无约束' : lower.toFixed(1)));

// 整体：HKO 一致率与偏移分布
const agreeCount = rows.filter((r) => r.agree).length;
console.log('');
console.log('月首一致 ' + agreeCount + ' / ' + rows.length + '，不一致 ' + (rows.length - agreeCount));
const disagree = rows.filter((r) => !r.agree);
for (const r of disagree) {
  console.log('  不一致: ' + r.date + ' ' + r.name + ' 偏移 ' + r.signed.toFixed(1) + 's');
}

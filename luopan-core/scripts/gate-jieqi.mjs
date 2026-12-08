// 门禁测量：本引擎的节气时刻 vs lunar-javascript（独立实现，寿星天文历）。
//
// 用途：
//   1) 用证据确定测试容差，而不是拍脑袋；
//   2) 按 ΔT 来源分段统计，暴露「实测 ΔT 区间」与「外推区间」的精度差。
//
// 用法：node scripts/gate-jieqi.mjs [起始年] [结束年]
import { createRequire } from 'node:module';
import { solarTermsForYear } from '../src/astro/solar-terms.ts';

const require = createRequire(import.meta.url);
const { Solar } = require('lunar-javascript');

const BJ = 8 * 3600 * 1000;
const ORDER = [
  '小寒', '大寒', '立春', '雨水', '惊蛰', '春分',
  '清明', '谷雨', '立夏', '小满', '芒种', '夏至',
  '小暑', '大暑', '立秋', '处暑', '白露', '秋分',
  '寒露', '霜降', '立冬', '小雪', '大雪', '冬至',
];
const KEY_OVERRIDE = { '冬至': 'DONG_ZHI' };

function lunarYear(year) {
  const t = Solar.fromYmdHms(year, 6, 15, 12, 0, 0).getLunar().getJieQiTable();
  const out = {};
  for (const name of ORDER) {
    const s = t[KEY_OVERRIDE[name] || name];
    if (!s || s.getYear() !== year) continue;
    out[name] = Date.UTC(s.getYear(), s.getMonth() - 1, s.getDay(), s.getHour(), s.getMinute(), s.getSecond()) - BJ;
  }
  return out;
}

const Y0 = Number(process.argv[2] || 1900);
const Y1 = Number(process.argv[3] || 2100);

const bySource = {};
const worst = [];
let n = 0;

for (let year = Y0; year <= Y1; year++) {
  const ours = solarTermsForYear(year);
  const lunar = lunarYear(year);
  for (const term of ours) {
    const l = lunar[term.name];
    if (l === undefined) { console.log('!! lunar 缺失 ' + year + ' ' + term.name); continue; }
    const diff = (term.utcMs - l) / 1000;
    n++;
    const key = term.deltaT.source;
    if (!bySource[key]) bySource[key] = { n: 0, sum: 0, maxAbs: 0, maxAt: '' };
    const b = bySource[key];
    b.n++;
    b.sum += diff;
    if (Math.abs(diff) > b.maxAbs) {
      b.maxAbs = Math.abs(diff);
      b.maxAt = year + ' ' + term.name;
    }
    worst.push({ year: year, name: term.name, diff: diff, source: key });
  }
}

worst.sort(function (a, b) { return Math.abs(b.diff) - Math.abs(a.diff); });

console.log('=== 本引擎 vs lunar-javascript，样本 ' + n + '（' + Y0 + '-' + Y1 + '）===');
for (const key of Object.keys(bySource)) {
  const b = bySource[key];
  console.log('ΔT 来源 ' + key.padEnd(15) + ' n=' + String(b.n).padStart(5) +
    '  平均=' + (b.sum / b.n).toFixed(2).padStart(8) + 's  最大绝对=' + b.maxAbs.toFixed(2).padStart(7) + 's  @ ' + b.maxAt);
}
console.log('');
console.log('=== 差值最大的 20 例 ===');
for (let i = 0; i < 20 && i < worst.length; i++) {
  const w = worst[i];
  console.log(w.year + ' ' + w.name + '  diff=' + w.diff.toFixed(2) + 's  (' + w.source + ')');
}

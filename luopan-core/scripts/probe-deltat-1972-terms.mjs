// 探测：1971-1974 年节气与 lunar-javascript 的实际差值，按 ΔT 来源分组。
// 目的：决定 iers-c04 / iers-usno-seam 该归入 test/astro.test.ts 的哪一档容差（8 秒还是 40 秒）。
// 只测量，不改引擎。
//
// 用法：node scripts/probe-deltat-1972-terms.mjs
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

function lunarJieQi(year) {
  const t = Solar.fromYmdHms(year, 6, 15, 12, 0, 0).getLunar().getJieQiTable();
  const out = {};
  for (const name of ORDER) {
    const s = t[KEY_OVERRIDE[name] || name];
    if (!s || s.getYear() !== year) continue;
    out[name] = Date.UTC(s.getYear(), s.getMonth() - 1, s.getDay(), s.getHour(), s.getMinute(), s.getSecond()) - BJ;
  }
  return out;
}

const stat = {};
for (let year = 1971; year <= 1974; year++) {
  const ours = solarTermsForYear(year);
  const lunar = lunarJieQi(year);
  for (const term of ours) {
    const l = lunar[term.name];
    if (l === undefined) continue;
    const diff = Math.abs(term.utcMs - l) / 1000;
    const key = term.deltaT.source;
    const s = stat[key] || { n: 0, max: 0, at: '' };
    s.n += 1;
    if (diff > s.max) { s.max = diff; s.at = year + ' ' + term.name; }
    stat[key] = s;
  }
}

console.log('ΔT 来源              条数   最大差(秒)   出现处');
for (const key of Object.keys(stat)) {
  const s = stat[key];
  console.log(key.padEnd(20) + String(s.n).padStart(4) + '   ' + s.max.toFixed(3).padStart(9) + '   ' + s.at);
}
console.log('');
console.log('说明：8 秒档原本只给 usno-table 与 leap-second；这里看 IERS 两段是否也落在 8 秒内。');

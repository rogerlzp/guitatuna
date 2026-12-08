// 实测：astronomy-engine 太阳视黄经（自写二分求解）与 lunar-javascript 节气时刻的差值。
// 目的：用证据确定我们自己的太阳黄经实现应达到的精度目标与门禁容差。
// 两个参考实现互相独立：astronomy-engine = VSOP87(截断) + IAU2006 岁差 + IAU2000B 章动；
// lunar-javascript = 寿星天文历表。算法与数据来源都不同。
//
// 关键分析手法：
//   1) 时刻差 diff = astro - lunar，同时包含「黄经模型误差」与「ΔT 模型差异」；
//   2) 相邻节气「间隔差」几乎完全抵消 ΔT（15 天内 ΔT 变化 < 0.1 秒），
//      因此间隔差才是黄经模型误差的干净度量；
//   3) 用 diff 反推 lunar-javascript 隐含的 ΔT，与 Espenak-Meeus 对比，定位差异来源。
//
// 用法：node scripts/measure-jieqi.mjs [起始年] [结束年]
import { createRequire } from 'node:module';
import * as A from 'astronomy-engine';

const require = createRequire(import.meta.url);
const { Solar } = require('lunar-javascript');

// 年内顺序：小寒(285) -> 冬至(630)，即太阳视黄经从 285 度连续递增到 630 度
const ORDER = [
  '小寒', '大寒', '立春', '雨水', '惊蛰', '春分',
  '清明', '谷雨', '立夏', '小满', '芒种', '夏至',
  '小暑', '大暑', '立秋', '处暑', '白露', '秋分',
  '寒露', '霜降', '立冬', '小雪', '大雪', '冬至',
];
// lunar-javascript：当年冬至使用拼音键 DONG_ZHI，其余用中文键
const KEY_OVERRIDE = { '冬至': 'DONG_ZHI' };

const BJ_OFFSET_MS = 8 * 3600 * 1000;
const DAY_MS = 86400000;
const SCAN_STEP_MS = DAY_MS / 2;
const BISECT_ITERS = 40;

function pad(n, w) { return String(n).padStart(w, '0'); }

function bjString(ms) {
  const d = new Date(ms + BJ_OFFSET_MS);
  return pad(d.getUTCFullYear(), 4) + '-' + pad(d.getUTCMonth() + 1, 2) + '-' + pad(d.getUTCDate(), 2) +
    ' ' + pad(d.getUTCHours(), 2) + ':' + pad(d.getUTCMinutes(), 2) + ':' + pad(d.getUTCSeconds(), 2);
}

function sunLon(ms) {
  return A.SunPosition(new Date(ms)).elon;
}

// Espenak-Meeus ΔT（秒），由 astronomy-engine 的 AstroTime.tt - .ut 得到
function deltaTSeconds(ms) {
  const t = A.MakeTime(new Date(ms));
  return (t.tt - t.ut) * 86400;
}

// 从 cursor 起向后扫描，找到展开黄经首次 >= target 的区间，再二分到亚毫秒
function solveFrom(cursorMs, cursorAcc, cursorRaw, target) {
  let lo = cursorMs;
  let accLo = cursorAcc;
  let rawLo = cursorRaw;
  let hi = null;
  for (let t = lo + SCAN_STEP_MS; t <= cursorMs + 60 * DAY_MS; t += SCAN_STEP_MS) {
    const raw = sunLon(t);
    let d = raw - rawLo;
    if (d < -180) d += 360;
    else if (d > 180) d -= 360;
    const acc = accLo + d;
    if (acc >= target) { hi = t; break; }
    lo = t; accLo = acc; rawLo = raw;
  }
  if (hi === null) return null;
  let a = lo;
  let b = hi;
  for (let i = 0; i < BISECT_ITERS; i++) {
    const mid = (a + b) / 2;
    let m = sunLon(mid);
    while (m < accLo - 180) m += 360;
    while (m > accLo + 180) m -= 360;
    if (m >= target) b = mid; else a = mid;
  }
  const ms = (a + b) / 2;
  return { ms: ms, acc: target, raw: sunLon(ms) };
}

// lunar-javascript 取某年全部节气，返回 UTC 毫秒
function lunarJieQiTable(year) {
  const t = Solar.fromYmdHms(year, 6, 15, 12, 0, 0).getLunar().getJieQiTable();
  const out = {};
  for (const name of ORDER) {
    const key = KEY_OVERRIDE[name] || name;
    const s = t[key];
    if (!s) continue;
    if (s.getYear() !== year) continue;
    out[name] = Date.UTC(s.getYear(), s.getMonth() - 1, s.getDay(), s.getHour(), s.getMinute(), s.getSecond()) - BJ_OFFSET_MS;
  }
  return out;
}

function stats(arr) {
  if (arr.length === 0) return { n: 0, mean: 0, maxAbs: 0 };
  let s = 0;
  let m = 0;
  for (const v of arr) { s += v; const a = Math.abs(v); if (a > m) m = a; }
  return { n: arr.length, mean: s / arr.length, maxAbs: m };
}

const Y0 = Number(process.argv[2] || 1900);
const Y1 = Number(process.argv[3] || 2100);

const allDiffs = [];
const intervalDiffs = [];
const diffsByYear = {};
const dtByYear = {};
const worst = [];
const buckets = [0, 0, 0, 0, 0];

for (let year = Y0; year <= Y1; year++) {
  const tab = lunarJieQiTable(year);
  const got = Object.keys(tab).length;
  if (got !== 24) console.log('!! 节气数异常 ' + year + ' -> ' + got);
  let cursor = Date.UTC(year - 1, 11, 20);
  let raw = sunLon(cursor);
  let acc = raw;
  let prevA = null;
  let prevL = null;
  diffsByYear[year] = [];
  dtByYear[year] = [];
  for (let i = 0; i < 24; i++) {
    const name = ORDER[i];
    const target = 285 + 15 * i;
    const l = tab[name];
    const sol = solveFrom(cursor, acc, raw, target);
    if (sol === null || l === undefined) {
      console.log('!! 缺失 ' + year + ' ' + name + ' astro=' + (sol === null ? 'SOLVE_FAIL' : bjString(sol.ms)) +
        ' lunar=' + (l === undefined ? 'MISSING' : bjString(l)));
      prevA = null; prevL = null;
      continue;
    }
    cursor = sol.ms; acc = sol.acc; raw = sol.raw;
    const diff = (sol.ms - l) / 1000;
    allDiffs.push(diff);
    diffsByYear[year].push(diff);
    dtByYear[year].push(deltaTSeconds(sol.ms));
    buckets[Math.min(4, Math.floor(Math.abs(diff) / 15))]++;
    worst.push({ year: year, name: name, diff: diff, astro: bjString(sol.ms), lunar: bjString(l) });
    if (prevA !== null && prevL !== null) {
      const ia = (sol.ms - prevA) / 1000;
      const il = (l - prevL) / 1000;
      intervalDiffs.push(ia - il);
    }
    prevA = sol.ms; prevL = l;
  }
}

worst.sort(function (x, y) { return Math.abs(y.diff) - Math.abs(x.diff); });

const d = stats(allDiffs);
const iv = stats(intervalDiffs);

console.log('=== 时刻差 astro-lunar（秒）  样本 ' + d.n + '（' + Y0 + '-' + Y1 + '）===');
console.log('平均 ' + d.mean.toFixed(2) + '  最大绝对 ' + d.maxAbs.toFixed(2));
console.log('分布: [0,15)=' + buckets[0] + ' [15,30)=' + buckets[1] + ' [30,45)=' + buckets[2] +
  ' [45,60)=' + buckets[3] + ' >=60=' + buckets[4]);
console.log('');
console.log('=== 相邻节气间隔差（秒）—— 抵消 ΔT 后的黄经模型误差  样本 ' + iv.n + ' ===');
console.log('平均 ' + iv.mean.toFixed(3) + '  最大绝对 ' + iv.maxAbs.toFixed(3));
console.log('');
console.log('=== 逐年：平均时刻差 / 平均 ΔT(EM) / 反推 lunar 隐含 ΔT ===');
const yrs = Object.keys(diffsByYear).map(Number).sort(function (a, b) { return a - b; });
const rows = [];
for (const y of yrs) {
  const md = stats(diffsByYear[y]).mean;
  const mdt = stats(dtByYear[y]).mean;
  rows.push(y + ' diff=' + md.toFixed(1).padStart(6) + ' dT_EM=' + mdt.toFixed(1).padStart(6) +
    ' dT_lunar=' + (mdt + md).toFixed(1).padStart(6));
}
for (let i = 0; i < rows.length; i += 4) console.log(rows.slice(i, i + 4).join('   '));
console.log('');
console.log('=== 时刻差最大的 15 例 ===');
for (let i = 0; i < 15 && i < worst.length; i++) {
  const w = worst[i];
  console.log(w.year + ' ' + w.name + '  diff=' + w.diff.toFixed(1) + 's  astro=' + w.astro + '  lunar=' + w.lunar);
}

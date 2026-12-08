// 日界口径扫描：把本引擎在各种日界口径下的农历月首，与香港天文台官方对照表
// （test/fixtures/hko-lunar.json，1901-2100）做全量对拍。
//
// 目的：回答两个问题——
//   1. 「1929 年以前用北京地方平太阳时」这个口径，能不能消掉本引擎与 HKO 的 3 个月首偏差？
//      代价是什么（会不会在别处引入新偏差）？
//   2. 切换年到底取哪一年？数据本身能不能把它定下来？
//
// 本脚本是「测量型」：只输出统计与差异清单，退出码恒为 0。
// 判定（清单外偏差即失败）在 scripts/gate-lunar-hko.mjs。
//
// 用法：node scripts/gate-lunar-dayboundary.mjs [--no-deltat]
import { readFileSync } from 'node:fs';
import { buildLunarMonths } from '../src/cal/lunar.ts';

const hko = JSON.parse(readFileSync('test/fixtures/hko-lunar.json', 'utf8'));

function pad(n, w) { return String(n).padStart(w === undefined ? 2 : w, '0'); }
function fmt(d) { return pad(d.year, 4) + '-' + pad(d.month) + '-' + pad(d.day); }
function dayNum(iso) { return Math.round(Date.parse(iso + 'T00:00:00Z') / 86400000); }

const hkoStarts = hko.monthStarts;
const coverage = hko.coverage ?? [];
function isCovered(iso) {
  for (const c of coverage) {
    if (c.firstDate && c.lastDate && iso >= c.firstDate && iso <= c.lastDate) return true;
  }
  return false;
}
const hkoByDay = new Map();
for (const h of hkoStarts) hkoByDay.set(dayNum(h.date), h);
const lo = dayNum(hkoStarts[0].date);
const hi = dayNum(hkoStarts[hkoStarts.length - 1].date);

function compare(label, options) {
  const t0 = Date.now();
  const mine = buildLunarMonths(1901, 2100, options);
  const dateShift = [];
  const nameMismatch = [];
  const unmatched = [];
  let compared = 0;
  let sensitive = 0;
  for (const m of mine) {
    const iso = fmt(m.startDate);
    const d = dayNum(iso);
    if (d < lo || d > hi) continue;
    if (coverage.length && !isCovered(iso)) continue;
    compared++;
    if (m.boundarySensitive) sensitive++;
    const h = hkoByDay.get(d);
    if (h) {
      if (h.monthNumber !== m.monthNumber || h.isLeap !== m.isLeap) {
        nameMismatch.push({
          ours: iso,
          oursName: (m.isLeap ? '闰' : '') + m.monthNumber,
          hko: h.date,
          hkoName: h.monthName,
        });
      }
      continue;
    }
    let found = null;
    for (const off of [1, -1, 2, -2]) {
      const c = hkoByDay.get(d + off);
      if (c) { found = { off: off, cand: c }; break; }
    }
    if (found) {
      dateShift.push({
        ours: iso,
        oursName: (m.isLeap ? '闰' : '') + m.monthNumber,
        hko: found.cand.date,
        hkoName: found.cand.monthName,
        shiftDays: found.off,
        secToMidnight: Number(m.secondsToNearestMidnight.toFixed(1)),
        boundary: m.dayBoundaryClock,
      });
    } else {
      unmatched.push({ ours: iso, oursName: (m.isLeap ? '闰' : '') + m.monthNumber });
    }
  }
  // 反向：HKO 有月首而本引擎 ±2 天内没有
  const mineDays = new Set();
  for (const m of mine) mineDays.add(dayNum(fmt(m.startDate)));
  const missingHko = [];
  for (const h of hkoStarts) {
    const d = dayNum(h.date);
    if (mineDays.has(d)) continue;
    let near = false;
    for (const off of [1, -1, 2, -2]) { if (mineDays.has(d + off)) { near = true; break; } }
    if (!near) missingHko.push({ hko: h.date, hkoName: h.monthName });
  }
  return {
    label: label,
    ms: Date.now() - t0,
    compared: compared,
    sensitive: sensitive,
    dateShift: dateShift,
    nameMismatch: nameMismatch,
    unmatched: unmatched,
    missingHko: missingHko,
  };
}

function report(r) {
  console.log('');
  console.log('[' + r.label + '] 比对 ' + r.compared + ' 个月（' + r.ms + ' ms）；其中日界敏感月 ' + r.sensitive + ' 个');
  console.log('  月首日期偏移 ' + r.dateShift.length + '；月名不一致 ' + r.nameMismatch.length +
    '；我方无对应 ' + r.unmatched.length + '；HKO 无对应 ' + r.missingHko.length);
  for (const x of r.dateShift) {
    console.log('    偏移 我方 ' + x.ours + ' ' + x.oursName + ' / HKO ' + x.hko + ' ' + x.hkoName +
      ' 差 ' + x.shiftDays + ' 天，距午夜 ' + x.secToMidnight + ' 秒，日界 ' + x.boundary);
  }
  for (const x of r.nameMismatch) {
    console.log('    月名 我方 ' + x.ours + ' ' + x.oursName + ' / HKO ' + x.hko + ' ' + x.hkoName);
  }
  for (const x of r.unmatched) console.log('    我方无对应 ' + x.ours + ' ' + x.oursName);
  for (const x of r.missingHko) console.log('    HKO 无对应 ' + x.hko + ' ' + x.hkoName);
}

const policies = [
  { label: 'utc+8（引擎默认，GB/T 33661-2017 现代口径）', options: { dayBoundaryClock: 'utc+8' } },
  { label: 'beijing-lmt（全部年份一律北京地方平太阳时）', options: { dayBoundaryClock: 'beijing-lmt' } },
];
for (const y of [1912, 1914, 1918, 1920, 1921, 1929, 1933, 1934, 1939]) {
  policies.push({
    label: 'historical（' + y + ' 年前北京地方平太阳时，其后 UTC+8）',
    options: { dayBoundaryClock: 'historical', lmtUntilYear: y },
  });
}

const results = [];
for (const p of policies) {
  const r = compare(p.label, p.options);
  results.push(r);
  report(r);
}

console.log('');
console.log('=== 汇总 ===');
for (const r of results) {
  console.log('  ' + r.label);
  console.log('      月首偏移 ' + r.dateShift.length + '；月名不一致 ' + r.nameMismatch.length +
    '；我方无对应 ' + r.unmatched.length + '；HKO 无对应 ' + r.missingHko.length);
}

if (!process.argv.includes('--no-deltat')) {
  console.log('');
  console.log('=== ΔT 敏感度：三个偏差月的初一对 ΔT 是否敏感 ===');
  console.log('（1914 十月 / 1916 正月 / 1920 十月；UTC+8 口径；ΔT 固定为 0-40 秒）');
  for (const fixed of [0, 10, 20, 30, 40]) {
    const months = buildLunarMonths(1913, 1921, {
      dayBoundaryClock: 'utc+8',
      deltaT: { model: 'fixed', fixedSeconds: fixed },
    });
    const picks = [];
    for (const want of [[1914, 10], [1916, 1], [1920, 10]]) {
      const m = months.find(function (x) {
        return x.lunarYear === want[0] && x.monthNumber === want[1] && !x.isLeap;
      });
      picks.push(want[0] + ' ' + want[1] + '月=' + (m ? fmt(m.startDate) : '未找到'));
    }
    console.log('  ΔT=' + fixed + ' 秒：' + picks.join('；'));
  }
}

// 农历门禁：以香港天文台官方对照表为基准，比对本引擎编算的农历月首与月名。
//
// 这是判定型门禁：与 test/fixtures/hko-monthstart-known-deviations.json 中
// 该口径的已知偏差清单**双向**比对——
//   清单外的任何偏差 → 失败；
//   清单内的偏差消失 → 同样失败（防止口径被悄悄改动后偏差减少却无人复核）。
//
// 用法：node scripts/gate-lunar-hko.mjs [instant|beijing-day]
//        [--day-boundary utc+8|beijing-lmt|historical] [--lmt-until-year N]
//
// 各口径的全量差异清单由 scripts/gate-lunar-dayboundary.mjs 产出（测量型）。
import { readFileSync } from 'node:fs';
import { buildLunarMonths } from '../src/cal/lunar.ts';

const argv = process.argv.slice(2);
function flag(name) {
  const i = argv.indexOf(name);
  return i >= 0 && i + 1 < argv.length ? argv[i + 1] : null;
}
const positional = argv.filter(function (a, i) {
  return !a.startsWith('--') && !(i > 0 && argv[i - 1].startsWith('--'));
});
const rule = positional[0] ?? 'beijing-day';
const dayBoundaryClock = flag('--day-boundary') ?? 'utc+8';
const lmtUntilYearRaw = flag('--lmt-until-year');
const termClock = flag('--term-clock') ?? null;
const lmtUntilYear = lmtUntilYearRaw === null ? undefined : Number(lmtUntilYearRaw);

const baseKey =
  dayBoundaryClock === 'historical' ? 'historical:' + (lmtUntilYear ?? 'default') : dayBoundaryClock;
// 节气日期口径与月首口径不同时，口径键要带上，否则清单对不上
const policyKey = termClock === null || termClock === dayBoundaryClock ? baseKey : baseKey + '|term:' + termClock;

const hko = JSON.parse(readFileSync('test/fixtures/hko-lunar.json', 'utf8'));
const known = JSON.parse(readFileSync('test/fixtures/hko-monthstart-known-deviations.json', 'utf8'));

function pad(n, w) { return String(n).padStart(w === undefined ? 2 : w, '0'); }
function fmt(d) { return pad(d.year, 4) + '-' + pad(d.month) + '-' + pad(d.day); }
function dayNum(iso) { return Math.round(Date.parse(iso + 'T00:00:00Z') / 86400000); }

const hkoStarts = hko.monthStarts;
if (hkoStarts.length === 0) { console.log('基准为空'); process.exit(1); }

// HKO 有个别年份文件残缺（如 1967 全文只有 46 行）。只比对源数据实际覆盖的日期，
// 否则会把「源数据没有」误判成「引擎算错」。
const coverage = hko.coverage ?? [];
function isCovered(iso) {
  for (const c of coverage) {
    if (c.firstDate && c.lastDate && iso >= c.firstDate && iso <= c.lastDate) return true;
  }
  return false;
}
const incomplete = (hko.incompleteFiles ?? []).map(function (c) { return c.year + '(' + c.dayCount + '天)'; });
const firstYear = Number(hkoStarts[0].date.slice(0, 4));
const lastYear = Number(hkoStarts[hkoStarts.length - 1].date.slice(0, 4));

const options = { zhongqiRule: rule, dayBoundaryClock: dayBoundaryClock };
if (lmtUntilYear !== undefined) options.lmtUntilYear = lmtUntilYear;
if (termClock !== null) options.termDayBoundaryClock = termClock;
const mine = buildLunarMonths(firstYear, lastYear, options);

const hkoByDay = new Map();
for (const h of hkoStarts) hkoByDay.set(dayNum(h.date), h);

const dateShift = [];
const nameMismatch = [];
const unmatchedMine = [];
const unmatchedHko = [];
let compared = 0;
let sensitive = 0;

const lo = dayNum(hkoStarts[0].date);
const hi = dayNum(hkoStarts[hkoStarts.length - 1].date);
const mineDays = new Set();

for (const m of mine) {
  const iso = fmt(m.startDate);
  const d = dayNum(iso);
  mineDays.add(d);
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
    const cand = hkoByDay.get(d + off);
    if (cand) { found = { off: off, cand: cand }; break; }
  }
  if (found) {
    dateShift.push({
      ours: iso,
      hko: found.cand.date,
      shiftDays: found.off,
      secToMidnight: Number(m.secondsToNearestMidnight.toFixed(1)),
      clock: m.dayBoundaryClock,
    });
  } else {
    unmatchedMine.push({ ours: iso, oursName: (m.isLeap ? '闰' : '') + m.monthNumber });
  }
}

for (const h of hkoStarts) {
  const d = dayNum(h.date);
  if (mineDays.has(d)) continue;
  let near = false;
  for (const off of [1, -1, 2, -2]) { if (mineDays.has(d + off)) { near = true; break; } }
  if (!near) unmatchedHko.push({ hko: h.date, hkoName: h.monthName });
}

console.log('中气归属 ' + rule + '；月首日界时钟 ' + dayBoundaryClock +
  '；节气日期时钟 ' + (termClock === null ? dayBoundaryClock + '（沿用月首）' : termClock) +
  (lmtUntilYear === undefined ? '' : '（切换年 ' + lmtUntilYear + '）') +
  '；基准年 ' + firstYear + '-' + lastYear + '；比对 ' + compared + ' 个月；日界敏感月 ' + sensitive + ' 个');
if (incomplete.length) console.log('  （源数据不完整已跳过: ' + incomplete.join(', ') + '）');
console.log('  月首日期偏移 ' + dateShift.length + '；月名不一致 ' + nameMismatch.length +
  '；我方月首在基准中无对应 ' + unmatchedMine.length + '；基准月首在我方无对应 ' + unmatchedHko.length);

const errors = [];

const expected = known.byPolicy ? known.byPolicy[policyKey] : undefined;
if (expected === undefined) {
  errors.push('口径 ' + policyKey + ' 的已知偏差清单未冻结在 test/fixtures/hko-monthstart-known-deviations.json，无法判定。');
} else {
  const expShift = new Set(expected.dateShift.map(function (x) { return x.ours + '|' + x.hko; }));
  const actShift = new Set(dateShift.map(function (x) { return x.ours + '|' + x.hko; }));
  for (const k of actShift) if (!expShift.has(k)) errors.push('清单外的月首日期偏移：' + k.replace('|', ' -> '));
  for (const k of expShift) if (!actShift.has(k)) errors.push('清单内的月首日期偏移已消失：' + k.replace('|', ' -> '));

  const expName = new Set(expected.nameMismatch.map(function (x) { return x.ours; }));
  const actName = new Set(nameMismatch.map(function (x) { return x.ours; }));
  for (const k of actName) if (!expName.has(k)) errors.push('清单外的月名不一致：' + k);
  for (const k of expName) if (!actName.has(k)) errors.push('清单内的月名不一致已消失：' + k);
}

for (const x of unmatchedMine) errors.push('我方月首在基准中无对应：' + x.ours + ' ' + x.oursName);
for (const x of unmatchedHko) errors.push('基准月首在我方无对应：' + x.hko + ' ' + x.hkoName);

for (const x of dateShift) {
  console.log('  偏移 我方 ' + x.ours + ' / HKO ' + x.hko + ' 差 ' + x.shiftDays + ' 天，距午夜 ' + x.secToMidnight + ' 秒，时钟 ' + x.clock);
}
for (const x of nameMismatch) {
  console.log('  月名 我方 ' + x.ours + ' ' + x.oursName + ' / HKO ' + x.hko + ' ' + x.hkoName);
}

if (errors.length > 0) {
  console.log('');
  console.log('门禁失败：' + errors.length + ' 项');
  for (const e of errors) console.log('  - ' + e);
  process.exit(1);
}
console.log('');
console.log('门禁通过：实际偏差与清单（' + policyKey + '）完全一致');

// 节气日期门禁：本引擎 24 节气 × 1901-2100 的**日期**，逐条对拍香港天文台官方对照表
// （test/fixtures/hko-lunar.json 的 solarTerms，4779 条，只含日期不含时刻）。
//
// 为什么需要它：既有门禁只对拍了清明/冬至（gate-culture，597 条），其余约 4182 条
// 节气日期从未被验证；gate-jieqi 对拍的是**时刻**（对 lunar-javascript），不是日期（对 HKO）。
// 节气日期差一天会直接影响：节气类节日、八字月柱分界日的展示、物候边界、
// 以及「某日是否交节」的判定。
//
// 判定型：与 test/fixtures/hko-termdate-known-deviations.json 中该口径的清单**双向**比对——
// 清单外的偏差失败，清单内的偏差消失也失败；未冻结的口径直接失败。
//
// 用法：node scripts/gate-terms-hko.mjs [--term-clock utc+8|beijing-lmt|historical] [--lmt-until-year N]
//
// 注意：节气日期**不应**使用北京地方平太阳时——实测全部年份套用会产生 50 处偏差；
// 即使只在 1929 年前套用也会从 6 处增加到 7 处（见 docs/lunar-rules-sources.md §1.5）。
import { readFileSync } from 'node:fs';
import { solarTermsForYear } from '../src/astro/solar-terms.ts';
import { termDayNumberOfJdUtc, civilDateOfDayNumber } from '../src/cal/lunar.ts';

const argv = process.argv.slice(2);
function flag(name) {
  const i = argv.indexOf(name);
  return i >= 0 && i + 1 < argv.length ? argv[i + 1] : null;
}
const clock = flag('--term-clock') ?? 'utc+8';
const lmtRaw = flag('--lmt-until-year');
const lmtUntilYear = lmtRaw === null ? undefined : Number(lmtRaw);
const policyKey = clock === 'historical' ? 'historical:' + (lmtUntilYear ?? 'default') : clock;

const hko = JSON.parse(readFileSync('test/fixtures/hko-lunar.json', 'utf8'));
const known = JSON.parse(readFileSync('test/fixtures/hko-termdate-known-deviations.json', 'utf8'));

function pad(n, w) { return String(n).padStart(w === undefined ? 2 : w, '0'); }
function fmt(d) { return pad(d.year, 4) + '-' + pad(d.month) + '-' + pad(d.day); }

const byYearName = new Map();
for (const t of hko.solarTerms) {
  byYearName.set(Number(t.date.slice(0, 4)) + '|' + t.name, t.date);
}
// HKO 源数据残缺（1967 年文件只有 1/1-2/13）：该年 lastDate 之后的日期视为源缺失，不比对
const missingAfter = new Map();
for (const c of hko.incompleteFiles ?? []) {
  if (c.year !== undefined && c.lastDate) missingAfter.set(c.year, c.lastDate);
}

const options = { dayBoundaryClock: clock };
if (lmtUntilYear !== undefined) options.lmtUntilYear = lmtUntilYear;

let compared = 0;
let skippedMissing = 0;
const mismatch = [];
let nearCount = 0;

for (let year = 1901; year <= 2100; year++) {
  for (const t of solarTermsForYear(year)) {
    const day = termDayNumberOfJdUtc(t.jdUtc, options);
    const iso = fmt(civilDateOfDayNumber(day));
    const last = missingAfter.get(year);
    if (last !== undefined && iso > last) { skippedMissing++; continue; }
    const hkoDate = byYearName.get(year + '|' + t.name);
    if (hkoDate === undefined) continue;
    compared++;
    // 距所选日界午夜的秒数
    const offsetDays = clock === 'beijing-lmt' ? (7 * 3600 + 45 * 60 + 40) / 86400 : 8 / 24;
    const x = t.jdUtc + 0.5 + offsetDays;
    const frac = x - Math.floor(x);
    const sec = Math.min(frac, 1 - frac) * 86400;
    if (sec < 900) nearCount++;
    if (hkoDate !== iso) {
      mismatch.push({
        key: year + '|' + t.name,
        year: year,
        name: t.name,
        ours: iso,
        hko: hkoDate,
        secToMidnight: Number(sec.toFixed(1)),
        deltaTSource: t.deltaT.source,
      });
    }
  }
}

console.log('节气日期时钟 ' + clock + (lmtUntilYear === undefined ? '' : '（切换年 ' + lmtUntilYear + '）'));
console.log('比对 ' + compared + ' 条；日期不一致 ' + mismatch.length +
  '；源残缺跳过 ' + skippedMissing + '；距日界午夜不足 900 秒的节气 ' + nearCount + ' 个');
for (const m of mismatch) {
  console.log('  ' + m.year + ' ' + m.name + '：本引擎 ' + m.ours + ' / HKO ' + m.hko +
    '，距午夜 ' + m.secToMidnight + ' 秒，ΔT ' + m.deltaTSource);
}

const errors = [];
const expected = known.byPolicy ? known.byPolicy[policyKey] : undefined;
if (expected === undefined) {
  errors.push('口径 ' + policyKey + ' 的节气日期已知偏差清单未冻结在 test/fixtures/hko-termdate-known-deviations.json，无法判定。');
} else {
  const expSet = new Set(expected.dateMismatch.map(function (x) { return x.year + '|' + x.name; }));
  const actSet = new Set(mismatch.map(function (x) { return x.key; }));
  for (const k of actSet) if (!expSet.has(k)) errors.push('清单外的节气日期偏差：' + k);
  for (const k of expSet) if (!actSet.has(k)) errors.push('清单内的节气日期偏差已消失：' + k);
}

if (errors.length > 0) {
  console.log('');
  console.log('门禁失败：' + errors.length + ' 项');
  for (const e of errors) console.log('  - ' + e);
  process.exit(1);
}
console.log('');
console.log('门禁通过：实际偏差与清单（' + policyKey + '）完全一致');

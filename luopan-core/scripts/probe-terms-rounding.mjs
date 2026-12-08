// 探针：检验「香港天文台对照表的节气日期是否按分钟取整后再定日」。
//
// 动机：1979 大寒本引擎算得北京时间 1979-01-20 23:59:56（距午夜 3.4 秒），
// 与 astronomy-engine 互相印证（差 4 秒），但 HKO 表把该节气记在 01-21。
// 若 HKO 把时刻四舍五入到分钟，23:59:56 → 00:00:00，就会跨到次日。
//
// 检验方式：对 1901-2100 全部节气，分别按「精确时刻」与「四舍五入到分钟」定日，
// 各自与 HKO 比对；若取整口径的不一致数明显更少，假设成立。
//
// 用法：node scripts/probe-terms-rounding.mjs
import { readFileSync } from 'node:fs';
import { solarTermsForYear } from '../src/astro/solar-terms.ts';
import { dayNumberOfJdUtc, civilDateOfDayNumber } from '../src/cal/lunar.ts';

const hko = JSON.parse(readFileSync('test/fixtures/hko-lunar.json', 'utf8'));
const byYearName = new Map();
for (const t of hko.solarTerms) {
  byYearName.set(Number(t.date.slice(0, 4)) + '|' + t.name, t.date);
}
const missingAfter = new Map();
for (const c of hko.incompleteFiles ?? []) {
  if (c.year !== undefined && c.lastDate) missingAfter.set(c.year, c.lastDate);
}

function pad(n, w) { return String(n).padStart(w === undefined ? 2 : w, '0'); }
function fmt(d) { return pad(d.year, 4) + '-' + pad(d.month) + '-' + pad(d.day); }

const BJ = 8 * 3600 * 1000;
let n = 0;
const badExact = [];
const badRound = [];
const near = [];

for (let year = 1901; year <= 2100; year++) {
  for (const t of solarTermsForYear(year)) {
    const hkoDate = byYearName.get(year + '|' + t.name);
    if (hkoDate === undefined) continue;
    const last = missingAfter.get(year);
    const exactDay = dayNumberOfJdUtc(t.jdUtc, { dayBoundaryClock: 'utc+8' });
    const exactIso = fmt(civilDateOfDayNumber(exactDay));
    if (last !== undefined && exactIso > last) continue;
    n++;

    // 北京时间当天的毫秒位置
    const bjMs = t.utcMs + BJ;
    const dayStart = Math.floor(bjMs / 86400000) * 86400000;
    const intoDay = bjMs - dayStart;
    const secToMidnight = Math.min(intoDay, 86400000 - intoDay) / 1000;
    const beforeMidnight = intoDay > 43200000;

    // 四舍五入到分钟后的北京时间日期
    const rounded = Math.round(bjMs / 60000) * 60000;
    const roundDay = Math.floor(rounded / 86400000);
    // roundDay 是「自 Unix 纪元起的北京日数」；日序轴上 1970-01-01 = 2440588
    const roundIso = fmt(civilDateOfDayNumber(roundDay + 2440588));

    if (hkoDate !== exactIso) {
      badExact.push({ year: year, name: t.name, ours: exactIso, hko: hkoDate, sec: Number(secToMidnight.toFixed(1)), before: beforeMidnight });
    }
    if (hkoDate !== roundIso) {
      badRound.push({ year: year, name: t.name, ours: roundIso, hko: hkoDate, sec: Number(secToMidnight.toFixed(1)), before: beforeMidnight });
    }
    if (secToMidnight < 120) {
      near.push({
        year: year,
        name: t.name,
        exact: exactIso,
        rounded: roundIso,
        hko: hkoDate,
        sec: Number(secToMidnight.toFixed(1)),
        before: beforeMidnight,
      });
    }
  }
}

console.log('比对 ' + n + ' 条');
console.log('精确时刻定日：不一致 ' + badExact.length);
console.log('四舍五入到分钟后定日：不一致 ' + badRound.length);
console.log('');
console.log('=== 距午夜不足 120 秒的节气（UTC+8）===');
for (const x of near) {
  console.log('  ' + x.year + ' ' + x.name +
    '：距午夜 ' + x.sec + ' 秒（' + (x.before ? '午夜前' : '午夜后') + '）' +
    '  精确=' + x.exact + '  取整=' + x.rounded + '  HKO=' + x.hko +
    '  精确' + (x.exact === x.hko ? '符' : '不符') + '/取整' + (x.rounded === x.hko ? '符' : '不符'));
}
console.log('');
console.log('=== 精确定日不一致明细 ===');
for (const x of badExact) {
  console.log('  ' + x.year + ' ' + x.name + '：本引擎 ' + x.ours + ' / HKO ' + x.hko + '，距午夜 ' + x.sec + ' 秒（' + (x.before ? '午夜前' : '午夜后') + '）');
}

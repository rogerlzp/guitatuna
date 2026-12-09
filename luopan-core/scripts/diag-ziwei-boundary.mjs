// 临时诊断：对比本引擎与 iztro 在 2016-01 前后的农历月号/日号，定位命宫系统性差 1 的来源。
import pkg from 'iztro';
import { ziweiFromSolar } from '../src/ziwei/ziwei.ts';

const { astro } = pkg;

function hourForTimeIndex(t) {
  if (t === 0) return 0;
  if (t === 12) return 23;
  return 2 * t - 1;
}
function beijingUtcMs(y, m, d, hour) {
  return Date.UTC(y, m - 1, d, hour, 0, 0) - 8 * 3600 * 1000;
}

const cases = [
  [2015, 12, 30, 0], [2015, 12, 31, 0], [2015, 12, 31, 12],
  [2016, 1, 1, 0], [2016, 1, 1, 7], [2016, 1, 1, 12],
  [2016, 1, 2, 0], [2016, 1, 10, 0], [2016, 1, 11, 0],
  [2016, 2, 7, 0], [2016, 2, 8, 0], [2016, 2, 9, 0],
];

console.log('日期         t  我农历(年/月/日/闰)      我命宫  iztro农历             iztro命宫');
for (const [y, m, d, t] of cases) {
  const r = ziweiFromSolar(beijingUtcMs(y, m, d, hourForTimeIndex(t)));
  const a = astro.bySolar(`${y}-${m}-${d}`, t, '男', true, 'zh-CN');
  const ld = a.rawDates?.lunarDate ?? {};
  const soul = a.palaces.findIndex((p) => p.name === '命宫');
  const mine = `${r.lunar.lunarYear}/${r.lunar.monthNumber}/${r.lunar.lunarDay}${r.lunar.isLeapMonth ? '闰' : ''}`;
  const theirs = ld.lunarYear != null
    ? `${ld.lunarYear}/${ld.lunarMonth}/${ld.lunarDay}${ld.isLeap ? '闰' : ''}`
    : JSON.stringify(a.rawDates);
  console.log(
    `${y}-${m}-${d}`.padEnd(12) + String(t).padStart(2) + '  ' +
    mine.padEnd(22) + String(r.soulIndex).padStart(4) + '   ' +
    theirs.padEnd(20) + String(soul).padStart(4),
  );
}

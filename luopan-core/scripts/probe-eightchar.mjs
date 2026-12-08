// 探测 lunar-javascript 八字的口径（年柱换年、日柱换日），以便配置本引擎做同口径交叉验证。
import { createRequire } from 'node:module';
const require = createRequire(import.meta.url);
const { Solar } = require('lunar-javascript');

function eightChar(y, m, d, h, mi, sect) {
  const l = Solar.fromYmdHms(y, m, d, h, mi, 0).getLunar();
  const ec = l.getEightChar();
  if (sect) ec.setSect(sect);
  return { year: ec.getYear(), month: ec.getMonth(), day: ec.getDay(), time: ec.getTime(), sect: ec.getSect ? ec.getSect() : '?' };
}

console.log('=== 2026 立春 = 北京时间 2026-02-04 04:02:08 ===');
for (const [h, mi, label] of [[0, 30, '立春前'], [5, 0, '立春后'], [23, 30, '立春后当日 23:30']]) {
  console.log('  2026-02-04 ' + String(h).padStart(2, '0') + ':' + String(mi).padStart(2, '0') + ' (' + label + '): ' + JSON.stringify(eightChar(2026, 2, 4, h, mi)));
}
console.log('');
console.log('=== 春节 2026-02-17 ===');
for (const [d, h, label] of [[16, 23, '除夕 23:30'], [17, 0, '初一 00:00'], [17, 12, '初一 12:00']]) {
  console.log('  2026-02-' + d + ' ' + String(h).padStart(2, '0') + ':30 (' + label + '): ' + JSON.stringify(eightChar(2026, 2, d, h, 30)));
}
console.log('');
console.log('=== 子时换日：2026-06-15 23:30，sect=1 与 sect=2 ===');
console.log('  sect=1: ' + JSON.stringify(eightChar(2026, 6, 15, 23, 30, 1)));
console.log('  sect=2: ' + JSON.stringify(eightChar(2026, 6, 15, 23, 30, 2)));
console.log('  次日 00:30 sect=2: ' + JSON.stringify(eightChar(2026, 6, 16, 0, 30, 2)));
console.log('');
console.log('=== 月柱换月：2026 惊蛰 = 2026-03-05 21:59（北京时间）前后 ===');
for (const [h, mi, label] of [[20, 0, '惊蛰前'], [23, 0, '惊蛰后']]) {
  console.log('  2026-03-05 ' + String(h).padStart(2, '0') + ':' + String(mi).padStart(2, '0') + ' (' + label + '): ' + JSON.stringify(eightChar(2026, 3, 5, h, mi)));
}
console.log('');
console.log('=== 默认 sect ===');
const ec0 = Solar.fromYmdHms(2026, 6, 15, 23, 30, 0).getLunar().getEightChar();
console.log('  默认 sect = ' + (typeof ec0.getSect === 'function' ? ec0.getSect() : '无 getSect'));
console.log('  可用方法: ' + Object.getOwnPropertyNames(Object.getPrototypeOf(ec0)).join(','));

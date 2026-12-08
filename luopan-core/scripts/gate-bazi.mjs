// 八字同口径交叉验证：本引擎 vs lunar-javascript（MIT）。
// 说明：lunar-javascript 不是权威基准（干支/农历均为其自带表），
// 但它与本引擎算法独立，可用于发现实现级错误。权威基准是紫金山与 HKO 的官方表。
import { createRequire } from 'node:module';
import { bazi } from '../src/cal/ganzhi.ts';

const require = createRequire(import.meta.url);
const { Solar } = require('lunar-javascript');

const fromYear = Number(process.argv[2] ?? 2000);
const toYear = Number(process.argv[3] ?? 2030);
const stepDays = Number(process.argv[4] ?? 3);
const HOURS = [0, 5, 12, 23.5];

function lj(y, m, d, hourFloat, sect) {
  const h = Math.floor(hourFloat);
  const mi = Math.round((hourFloat - h) * 60);
  const ec = Solar.fromYmdHms(y, m, d, h, mi, 0).getLunar().getEightChar();
  ec.setSect(sect);
  return [ec.getYear(), ec.getMonth(), ec.getDay(), ec.getTime()];
}

function mine(utcMs, sect) {
  const r = bazi(utcMs, 120, {
    timeBase: 'beijing',
    yearBoundary: 'lichun',
    dayBoundary: sect === 1 ? 'zi-hour' : 'midnight',
    lateZiStem: 'next-day',
    ambiguitySeconds: 0,
  });
  return [r.year.stem + r.year.branch, r.month.stem + r.month.branch, r.day.stem + r.day.branch, r.hour.stem + r.hour.branch];
}

const NAMES = ['年柱', '月柱', '日柱', '时柱'];
for (const sect of [2, 1]) {
  let total = 0;
  const bad = [0, 0, 0, 0];
  const samples = [];
  const t0 = Date.now();
  for (let y = fromYear; y <= toYear; y++) {
    for (let doy = 0; doy < 366; doy += stepDays) {
      const base = Date.UTC(y, 0, 1) + doy * 86400000;
      const dt = new Date(base);
      if (dt.getUTCFullYear() !== y) continue;
      for (const hourFloat of HOURS) {
        const h = Math.floor(hourFloat);
        const mi = Math.round((hourFloat - h) * 60);
        // lunar-javascript 的入参是北京时间墙钟；本引擎入参是 UTC
        const utcMs = Date.UTC(y, dt.getUTCMonth(), dt.getUTCDate(), h, mi, 0) - 8 * 3600 * 1000;
        const a = mine(utcMs, sect);
        const b = lj(y, dt.getUTCMonth() + 1, dt.getUTCDate(), hourFloat, sect);
        total++;
        for (let i = 0; i < 4; i++) {
          if (a[i] !== b[i]) {
            bad[i]++;
            if (samples.length < 10) {
              samples.push('    ' + y + '-' + String(dt.getUTCMonth() + 1).padStart(2, '0') + '-' + String(dt.getUTCDate()).padStart(2, '0') +
                ' ' + String(h).padStart(2, '0') + ':' + String(mi).padStart(2, '0') + ' ' + NAMES[i] + ' 我=' + a[i] + ' 对方=' + b[i]);
            }
          }
        }
      }
    }
  }
  console.log('=== sect=' + sect + '（' + (sect === 1 ? '日柱 23:00 换日' : '日柱 00:00 换日') + '，晚子时时干取次日）===');
  console.log('  比对 ' + total + ' 个时刻，耗时 ' + ((Date.now() - t0) / 1000).toFixed(1) + ' 秒');
  for (let i = 0; i < 4; i++) console.log('  ' + NAMES[i] + ' 不一致 ' + bad[i] + ' / ' + total);
  if (samples.length) { console.log('  样例:'); for (const s of samples) console.log(s); }
  console.log('');
}

// 冒烟：单点排盘 + 口径写入结果
console.log('=== 冒烟：2026-02-04 05:00 北京时间（立春后）===');
const r = bazi(Date.UTC(2026, 1, 4, 5, 0, 0) - 8 * 3600 * 1000, 120, { timeBase: 'beijing' });
console.log('  四柱 ' + r.year.stem + r.year.branch + ' ' + r.month.stem + r.month.branch + ' ' + r.day.stem + r.day.branch + ' ' + r.hour.stem + r.hour.branch);
console.log('  干支年 ' + r.ganzhiYear + '；农历 ' + r.lunar.lunarYear + '年' + (r.lunar.isLeapMonth ? '闰' : '') + r.lunar.monthNumber + '月' + r.lunar.lunarDay + '日');
console.log('  口径 ' + JSON.stringify(r.conventions));
console.log('  提示 ' + JSON.stringify(r.notes));
console.log('  藏干(年支) ' + JSON.stringify(r.year.hiddenStems));

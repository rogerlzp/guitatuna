// 权威锚定：把 astronomy-engine（两种 ΔT）与 lunar-javascript 对照
// 中国科学院紫金山天文台发布的 2026 年二十四节气时刻（北京时间）。
//
// 紫金山来源：
//   - 2026 年二十四节气精确时刻（分钟级），经荔枝新闻/新浪财经转载，网易 2026-01-05 转发；
//   - 立春秒级值 2026-02-04 04:02:08，来自「紫金山天文台科普部」官方微博。
// 另有一条「4时01分51秒」的说法出自民俗专家转述，与官方微博不一致，本脚本以官方微博为准。
//
// ΔT 依据：TAI−UTC 自 2017-01-01 起为 37 秒 ⇒ TT−UTC = 69.184 秒；
//   ΔT = TT − UT1 = 69.184 − DUT1。2026-12-07 DUT1 = −0.0989 秒（timeanddate 引 IERS），
//   故 ΔT ≈ 69.28 秒。Espenak-Meeus 多项式给出约 75.4 秒，偏高约 6 秒。
import { createRequire } from 'node:module';
import * as A from 'astronomy-engine';

const require = createRequire(import.meta.url);
const { Solar } = require('lunar-javascript');

// 紫金山天文台 2026 年二十四节气（北京时间，分钟级）
const PMO = {
  '小寒': '2026-01-05 16:23', '大寒': '2026-01-20 09:45', '立春': '2026-02-04 04:02',
  '雨水': '2026-02-18 23:52', '惊蛰': '2026-03-05 21:59', '春分': '2026-03-20 22:46',
  '清明': '2026-04-05 02:40', '谷雨': '2026-04-20 09:39', '立夏': '2026-05-05 19:49',
  '小满': '2026-05-21 08:37', '芒种': '2026-06-05 23:48', '夏至': '2026-06-21 16:25',
  '小暑': '2026-07-07 09:57', '大暑': '2026-07-23 03:13', '立秋': '2026-08-07 19:43',
  '处暑': '2026-08-23 10:19', '白露': '2026-09-07 22:41', '秋分': '2026-09-23 08:05',
  '寒露': '2026-10-08 14:29', '霜降': '2026-10-23 17:38', '立冬': '2026-11-07 17:52',
  '小雪': '2026-11-22 15:23', '大雪': '2026-12-07 10:53', '冬至': '2026-12-22 04:50',
};
// 立春秒级权威值（紫金山天文台科普部官方微博）
const PMO_LICHUN_SEC = '2026-02-04 04:02:08';

const ORDER = [
  '小寒', '大寒', '立春', '雨水', '惊蛰', '春分',
  '清明', '谷雨', '立夏', '小满', '芒种', '夏至',
  '小暑', '大暑', '立秋', '处暑', '白露', '秋分',
  '寒露', '霜降', '立冬', '小雪', '大雪', '冬至',
];
const KEY_OVERRIDE = { '冬至': 'DONG_ZHI' };
const BJ = 8 * 3600 * 1000;
const DAY = 86400000;

function pad(n, w) { return String(n).padStart(w, '0'); }
function bj(ms) {
  const d = new Date(ms + BJ);
  return pad(d.getUTCFullYear(), 4) + '-' + pad(d.getUTCMonth() + 1, 2) + '-' + pad(d.getUTCDate(), 2) +
    ' ' + pad(d.getUTCHours(), 2) + ':' + pad(d.getUTCMinutes(), 2) + ':' + pad(d.getUTCSeconds(), 2);
}
function bjHM(ms) {
  const d = new Date(ms + BJ);
  return pad(d.getUTCMonth() + 1, 2) + '-' + pad(d.getUTCDate(), 2) + ' ' + pad(d.getUTCHours(), 2) + ':' + pad(d.getUTCMinutes(), 2);
}
function parseBj(s) {
  const m = /^(\d{4})-(\d{2})-(\d{2}) (\d{2}):(\d{2})(?::(\d{2}))?$/.exec(s);
  return Date.UTC(+m[1], +m[2] - 1, +m[3], +m[4], +m[5], +(m[6] || 0)) - BJ;
}

function solveYear(year) {
  const out = {};
  let cursor = Date.UTC(year - 1, 11, 20);
  let raw = A.SunPosition(new Date(cursor)).elon;
  let acc = raw;
  for (let i = 0; i < 24; i++) {
    const target = 285 + 15 * i;
    let lo = cursor, accLo = acc, rawLo = raw, hi = null;
    for (let t = lo + DAY / 2; t <= cursor + 60 * DAY; t += DAY / 2) {
      const r = A.SunPosition(new Date(t)).elon;
      let d = r - rawLo;
      if (d < -180) d += 360; else if (d > 180) d -= 360;
      const a = accLo + d;
      if (a >= target) { hi = t; break; }
      lo = t; accLo = a; rawLo = r;
    }
    let a = lo, b = hi;
    for (let k = 0; k < 40; k++) {
      const mid = (a + b) / 2;
      let m = A.SunPosition(new Date(mid)).elon;
      while (m < accLo - 180) m += 360;
      while (m > accLo + 180) m -= 360;
      if (m >= target) b = mid; else a = mid;
    }
    const ms = (a + b) / 2;
    out[ORDER[i]] = ms;
    cursor = ms; acc = target; raw = A.SunPosition(new Date(ms)).elon;
  }
  return out;
}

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

// 方案 A：astronomy-engine 默认 ΔT（Espenak-Meeus）
A.SetDeltaTFunction(A.DeltaT_EspenakMeeus);
const astroEM = solveYear(2026);

// 方案 B：astronomy-engine + 2026 年实测 ΔT ≈ 69.28 秒
A.SetDeltaTFunction(function () { return 69.28; });
const astroReal = solveYear(2026);

const lunar = lunarYear(2026);

console.log('节气      紫金山(分钟)   astro+EM ΔT            astro+实测ΔT          lunar-js');
console.log('------------------------------------------------------------------------------------------------');
let maxA = 0, maxB = 0, maxL = 0;
for (const name of ORDER) {
  const pmoMs = parseBj(PMO[name]);
  const dA = (astroEM[name] - pmoMs) / 1000;
  const dB = (astroReal[name] - pmoMs) / 1000;
  const dL = (lunar[name] - pmoMs) / 1000;
  maxA = Math.max(maxA, Math.abs(dA));
  maxB = Math.max(maxB, Math.abs(dB));
  maxL = Math.max(maxL, Math.abs(dL));
  console.log(name + '  ' + PMO[name].slice(5) + '   ' + bj(astroEM[name]).slice(5) + ' (' + dA.toFixed(0).padStart(4) + 's)   ' +
    bj(astroReal[name]).slice(5) + ' (' + dB.toFixed(0).padStart(4) + 's)   ' + bj(lunar[name]).slice(5) + ' (' + dL.toFixed(0).padStart(4) + 's)');
}
console.log('------------------------------------------------------------------------------------------------');
console.log('相对紫金山分钟值最大绝对差：astro+EM=' + maxA.toFixed(1) + 's  astro+实测ΔT=' + maxB.toFixed(1) + 's  lunar=' + maxL.toFixed(1) + 's');
console.log('');
console.log('立春秒级核对（紫金山官方微博 ' + PMO_LICHUN_SEC + '）：');
console.log('  astro+EM ΔT   = ' + bj(astroEM['立春']));
console.log('  astro+实测ΔT  = ' + bj(astroReal['立春']));
console.log('  lunar-js      = ' + bj(lunar['立春']));

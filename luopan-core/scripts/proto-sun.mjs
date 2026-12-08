// 原型验证：VSOP87D 地球（日期平黄道系）+ IAU1980 章动 + 光行差 求太阳视黄经，
// 对照紫金山天文台 2026 年二十四节气权威时刻与 lunar-javascript。
//
// 目的：在写正式引擎前，先确认这条技术路线能命中权威值。
import { createRequire } from 'node:module';
import earth from '../node_modules/astronomia/data/vsop87Dearth.js';
import { nutation } from '../node_modules/astronomia/src/nutation.js';

const require = createRequire(import.meta.url);
const { Solar } = require('lunar-javascript');

const BJ = 8 * 3600 * 1000;
const DAY = 86400000;
const ARCSEC = Math.PI / (180 * 3600);
const J2000 = 2451545.0;

function pad(n, w) { return String(n).padStart(w, '0'); }
function bj(ms) {
  const d = new Date(ms + BJ);
  return pad(d.getUTCFullYear(), 4) + '-' + pad(d.getUTCMonth() + 1, 2) + '-' + pad(d.getUTCDate(), 2) +
    ' ' + pad(d.getUTCHours(), 2) + ':' + pad(d.getUTCMinutes(), 2) + ':' + pad(d.getUTCSeconds(), 2);
}

// VSOP87 级数求值：coord = Σ_s t^s · Σ_i A_i cos(B_i + C_i t)，t 为 J2000 起儒略千年
function evalComponent(comp, t) {
  let sum = 0;
  let tpow = 1;
  for (let s = 0; s <= 5; s++) {
    const ser = comp[s];
    if (ser) {
      let ss = 0;
      for (let i = 0; i < ser.length; i++) {
        const row = ser[i];
        ss += row[0] * Math.cos(row[1] + row[2] * t);
      }
      sum += tpow * ss;
    }
    tpow *= t;
  }
  return sum;
}

// 太阳视黄经（度，日期黄道系），输入儒略历书日 JDE（TT）
function apparentSunLongitude(jde, opts) {
  const t = (jde - J2000) / 365250;
  const L = evalComponent(earth.L, t);
  const R = evalComponent(earth.R, t);
  // 太阳地心几何黄经 = 地球日心黄经 + 180 度
  let theta = L + Math.PI;
  if (opts && opts.fk5) theta -= 0.09033 * ARCSEC;
  const dpsi = nutation(jde)[0];
  const aberration = (-20.4898 / R) * ARCSEC;
  let lam = theta + dpsi + aberration;
  lam = lam % (2 * Math.PI);
  if (lam < 0) lam += 2 * Math.PI;
  return lam * 180 / Math.PI;
}

// 在 TT 轴上求视黄经达到 target 的 JDE（展开后二分）
// accAtStart 必须是 startJde 处的「展开黄经」，不能在回绕后重置为原始值，
// 否则清明（目标 375 度）之后会误扫一整年。
function solveTT(targetUnwrapped, startJde, accAtStart, opts) {
  const step = 0.5;
  let lo = startJde;
  let accLo = accAtStart;
  let rawLo = apparentSunLongitude(lo, opts);
  let hi = null;
  for (let t = lo + step; t <= lo + 60; t += step) {
    const raw = apparentSunLongitude(t, opts);
    let d = raw - rawLo;
    if (d < -180) d += 360; else if (d > 180) d -= 360;
    const acc = accLo + d;
    if (acc >= targetUnwrapped) { hi = t; break; }
    lo = t; accLo = acc; rawLo = raw;
  }
  if (hi === null) return null;
  let a = lo, b = hi;
  for (let i = 0; i < 48; i++) {
    const mid = (a + b) / 2;
    let m = apparentSunLongitude(mid, opts);
    while (m < accLo - 180) m += 360;
    while (m > accLo + 180) m -= 360;
    if (m >= targetUnwrapped) b = mid; else a = mid;
  }
  return (a + b) / 2;
}

function jdFromUtcMs(ms) { return ms / DAY + 2440587.5; }
function utcMsFromJd(jd) { return (jd - 2440587.5) * DAY; }

const ORDER = [
  '小寒', '大寒', '立春', '雨水', '惊蛰', '春分',
  '清明', '谷雨', '立夏', '小满', '芒种', '夏至',
  '小暑', '大暑', '立秋', '处暑', '白露', '秋分',
  '寒露', '霜降', '立冬', '小雪', '大雪', '冬至',
];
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
const KEY_OVERRIDE = { '冬至': 'DONG_ZHI' };

function parseBj(s) {
  const m = /^(\d{4})-(\d{2})-(\d{2}) (\d{2}):(\d{2})(?::(\d{2}))?$/.exec(s);
  return Date.UTC(+m[1], +m[2] - 1, +m[3], +m[4], +m[5], +(m[6] || 0)) - BJ;
}

const DELTA_T = 69.28; // 2026 年实测 ΔT（秒）

function solveYear(year, opts) {
  const out = {};
  let cursor = jdFromUtcMs(Date.UTC(year - 1, 11, 20));
  let acc = apparentSunLongitude(cursor, opts);
  for (let i = 0; i < 24; i++) {
    const target = 285 + 15 * i;
    const jde = solveTT(target, cursor, acc, opts);
    out[ORDER[i]] = utcMsFromJd(jde - DELTA_T / 86400);
    cursor = jde;
    acc = target;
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

for (const fk5 of [false, true]) {
  const ours = solveYear(2026, { fk5: fk5 });
  const lunar = lunarYear(2026);
  console.log('=== 原型（fk5 修正=' + fk5 + '，ΔT=' + DELTA_T + 's）对照紫金山 2026 ===');
  let maxP = 0, maxL = 0;
  for (const name of ORDER) {
    const p = parseBj(PMO[name]);
    const dP = (ours[name] - p) / 1000;
    const dL = (ours[name] - lunar[name]) / 1000;
    maxP = Math.max(maxP, Math.abs(dP));
    maxL = Math.max(maxL, Math.abs(dL));
    console.log(name + '  紫金山 ' + PMO[name].slice(5) + '  原型 ' + bj(ours[name]).slice(5) +
      ' (' + dP.toFixed(0).padStart(4) + 's)  lunar ' + bj(lunar[name]).slice(5) + ' (' + dL.toFixed(0).padStart(4) + 's)');
  }
  console.log('最大绝对差：vs 紫金山(分钟值)=' + maxP.toFixed(1) + 's   vs lunar=' + maxL.toFixed(1) + 's');
  console.log('立春秒级：原型 ' + bj(ours['立春']) + '   紫金山官方微博 2026-02-04 04:02:08');
  console.log('');
}

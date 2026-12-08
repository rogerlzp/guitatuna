import * as solar from 'astronomia/solar';
import * as moonposition from 'astronomia/moonposition';
import { searchElongationBackwardJde, moonSunElongationDeg } from '../src/astro/moon.ts';
import { jdeToJdUtc, jdUtcToJde, utcMsToJd } from '../src/astro/time.ts';
import { sunApparent, sunGeometric } from '../src/astro/sun.ts';
import { moonApparent } from '../src/astro/moon.ts';
import { nutation } from '../src/astro/nutation.ts';

console.log('solar keys: ' + Object.keys(solar).join(','));
console.log('moonposition keys: ' + Object.keys(moonposition).join(','));

const DEG = Math.PI / 180;
const BJ = 8 / 24;
function pad(n, w = 2) { return String(n).padStart(w, '0'); }
function bjString(jdUtc) {
  const d = new Date((jdUtc + BJ - 2440587.5) * 86400000);
  return d.getUTCFullYear() + '-' + pad(d.getUTCMonth() + 1) + '-' + pad(d.getUTCDate()) + ' ' +
    pad(d.getUTCHours()) + ':' + pad(d.getUTCMinutes()) + ':' + pad(d.getUTCSeconds());
}
function secToMidnight(jdUtc) {
  const x = jdUtc + 0.5 + BJ;
  const f = x - Math.floor(x);
  return Math.min(f, 1 - f) * 86400;
}
function norm(d) { let v = d % 360; if (v < 0) v += 360; return v; }

// 我方当前口径：月球视黄经 - 太阳视黄经（太阳含光行差，月球不含光行时）
function elongMine(jde) { return norm((moonApparent(jde).lon - sunApparent(jde).lon) / DEG); }
// 变体：太阳改用几何黄经（不含光行差）
function elongNoAberr(jde) {
  const dpsi = nutation(jde).dpsi;
  return norm((moonApparent(jde).lon - (sunGeometric(jde).lon + dpsi)) / DEG);
}
// 变体：月球加光行时修正（距离/光速 × 月球角速度），太阳保留光行差
const C_KM_S = 299792.458;
function elongWithMoonLightTime(jde) {
  const m = moonApparent(jde);
  const lt = (m.rangeKm / C_KM_S);           // 秒
  // 月球黄经变化率约 13.176 度/日 = 0.0001525 度/秒
  const dLon = -0.0001525 * lt * DEG;
  return norm((m.lon + dLon - sunApparent(jde).lon) / DEG);
}

function bisectBackward(elongFn, jde) {
  const startRaw = elongFn(jde);
  let delta = (startRaw - 0) % 360;
  if (delta < 0) delta += 360;
  const target = startRaw - delta;
  let lo = jde, accLo = startRaw, rawLo = startRaw, hi = NaN;
  for (let t = jde - 1; t >= jde - 40; t -= 1) {
    const raw = elongFn(t);
    let d = raw - rawLo; if (d < -180) d += 360; else if (d > 180) d -= 360;
    const acc = accLo + d;
    if (acc < target) { hi = t; break; }
    lo = t; accLo = acc; rawLo = raw;
  }
  let a = hi, b = lo;
  for (let i = 0; i < 45; i++) {
    const mid = (a + b) / 2;
    let m = elongFn(mid);
    while (m < accLo - 180) m += 360;
    while (m > accLo + 180) m -= 360;
    if (m >= target) b = mid; else a = mid;
  }
  return (a + b) / 2;
}

// 争议朔日（北京时间日期，来自 gate-lunar 的不一致样本）
const targets = ['1914-11-18', '1916-02-04', '1920-11-11', '2057-09-28', '2025-08-23'];

console.log('');
console.log('争议朔日三路对照（北京时间）：');
for (const iso of targets) {
  const jdUtc0 = utcMsToJd(Date.parse(iso + 'T00:00:00Z') - 8 * 3600 * 1000);
  const jde = jdUtcToJde(jdUtc0).jde + 0.5;
  const mine = searchElongationBackwardJde(0, jde, 40, 1);
  const v1 = bisectBackward(elongMine, jde);
  const v2 = bisectBackward(elongNoAberr, jde);
  const v3 = bisectBackward(elongWithMoonLightTime, jde);
  const c = (x) => { const r = jdeToJdUtc(x); return bjString(r.jdUtc) + ' (距午夜 ' + secToMidnight(r.jdUtc).toFixed(1) + 's)'; };
  console.log('  目标 ' + iso + ':');
  console.log('    我的引擎        ' + c(mine));
  console.log('    复算(同口径)    ' + c(v1));
  console.log('    太阳去光行差    ' + c(v2));
  console.log('    月球加光行时    ' + c(v3));
  console.log('    ΔT=' + jdeToJdUtc(mine).deltaT.seconds.toFixed(3) + 's source=' + jdeToJdUtc(mine).deltaT.source);
}

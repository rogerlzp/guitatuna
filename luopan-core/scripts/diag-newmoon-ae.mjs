// 诊断：争议朔日在 TT 轴上的对照（排除 ΔT 影响）。
// 我的引擎 vs astronomy-engine（独立实现，月球精度约 1 角秒）。
import * as A from 'astronomy-engine';
import { searchElongationBackwardJde } from '../src/astro/moon.ts';
import { jdeToJdUtc, jdUtcToJde, utcMsToJd } from '../src/astro/time.ts';

const BJ = 8 / 24;
function pad(n, w = 2) { return String(n).padStart(w, '0'); }
function bjString(jdUtc) {
  const d = new Date((jdUtc + BJ - 2440587.5) * 86400000);
  return d.getUTCFullYear() + '-' + pad(d.getUTCMonth() + 1) + '-' + pad(d.getUTCDate()) + ' ' +
    pad(d.getUTCHours()) + ':' + pad(d.getUTCMinutes()) + ':' + pad(d.getUTCSeconds());
}

// 目标：找出每个争议日期附近的那个朔（TT 轴）
const cases = [
  { label: '1914-11 朔（HKO 初一=11-17）', probe: '1914-11-20T00:00:00Z' },
  { label: '1916-02 朔（HKO 初一=02-03）', probe: '1916-02-06T00:00:00Z' },
  { label: '1920-11 朔（HKO 初一=11-10）', probe: '1920-11-13T00:00:00Z' },
  { label: '2025-08 朔（对照）', probe: '2025-08-25T00:00:00Z' },
];

for (const c of cases) {
  const probeDate = new Date(c.probe);
  // 我方：在 TT 轴上向回找最近的朔
  const jdeProbe = jdUtcToJde(utcMsToJd(probeDate.getTime())).jde;
  const mineJde = searchElongationBackwardJde(0, jdeProbe, 40, 1);

  // astronomy-engine：SearchMoonPhase 返回不早于 startTime 的朔
  const start = new Date(probeDate.getTime() - 20 * 86400000);
  const at = A.SearchMoonPhase(0, start, 40);
  if (!at) { console.log(c.label + '：astronomy-engine 未找到'); continue; }
  const aeJde = 2451545.0 + at.tt;

  const diffSec = (mineJde - aeJde) * 86400;
  // 要让初一日与 HKO 一致，需要的 ΔT（HKO 初一日期 = 我方朔 UTC 所在北京日）
  const mineUtc = jdeToJdUtc(mineJde).jdUtc;
  const aeUtc = jdeToJdUtc(aeJde).jdUtc;
  console.log(c.label);
  console.log('  我方 朔 JDE   = ' + mineJde.toFixed(6) + '  北京时间(ΔT auto) ' + bjString(mineUtc));
  console.log('  AE   朔 JDE   = ' + aeJde.toFixed(6) + '  北京时间(ΔT auto) ' + bjString(aeUtc));
  console.log('  TT 轴差       = ' + diffSec.toFixed(2) + ' 秒（我方 - AE）');
  console.log('  ΔT auto       = ' + jdeToJdUtc(mineJde).deltaT.seconds.toFixed(3) + 's (' + jdeToJdUtc(mineJde).deltaT.source + ')');
  // 反推：若用 AE 的朔时刻，需要多大 ΔT 才能落进 HKO 的初一
  console.log('');
}

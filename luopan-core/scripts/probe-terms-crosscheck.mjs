// 探针：用 astronomy-engine（独立实现）交叉核验本引擎在「节气日期与 HKO 不一致」
// 那几条上的节气时刻，判断差异来自我们的模型误差还是来自 HKO 的日界/数据约定。
//
// 用法：node scripts/probe-terms-crosscheck.mjs
import { createRequire } from 'node:module';
import { solarTermsForYear } from '../src/astro/solar-terms.ts';

const require = createRequire(import.meta.url);
const AE = require('astronomy-engine');

// 本引擎的节气视黄经定义：0/15/.../345 度，名称见 SOLAR_TERM_NAMES
const LON = { '小寒': 285, '大寒': 300, '立春': 315, '雨水': 330, '惊蛰': 345, '春分': 0, '清明': 15, '谷雨': 30, '立夏': 45, '小满': 60, '芒种': 75, '夏至': 90, '小暑': 105, '大暑': 120, '立秋': 135, '处暑': 150, '白露': 165, '秋分': 180, '寒露': 195, '霜降': 210, '立冬': 225, '小雪': 240, '大雪': 255, '冬至': 270 };

function aeApparentLon(ms) {
  return AE.SunPosition(new Date(ms)).elon;
}

// 二分求 astronomy-engine 的视黄经首次达到 target 的时刻（UTC 毫秒）
function aeCross(target, approxMs) {
  let lo = approxMs - 6 * 3600 * 1000;
  let hi = approxMs + 6 * 3600 * 1000;
  const norm = function (v) { return ((v % 360) + 360) % 360; };
  const diff = function (ms) {
    let d = norm(aeApparentLon(ms) - target);
    if (d > 180) d -= 360;
    return d;
  };
  if (diff(lo) > 0 || diff(hi) < 0) return null;
  for (let i = 0; i < 60; i++) {
    const mid = (lo + hi) / 2;
    if (diff(mid) < 0) lo = mid; else hi = mid;
  }
  return (lo + hi) / 2;
}

const CASES = [
  { year: 1912, name: '小雪' },
  { year: 1913, name: '秋分' },
  { year: 1917, name: '大雪' },
  { year: 1927, name: '白露' },
  { year: 1928, name: '夏至' },
  { year: 1979, name: '大寒' },
  { year: 1909, name: '大寒' },
  { year: 1911, name: '立夏' },
  { year: 1912, name: '小寒' },
  { year: 1912, name: '寒露' },
];

function bj(ms) {
  return new Date(ms + 8 * 3600 * 1000).toISOString().replace('T', ' ').slice(0, 19);
}
function lmt(ms) {
  return new Date(ms + (7 * 3600 + 45 * 60 + 40) * 1000).toISOString().replace('T', ' ').slice(0, 19);
}

console.log('本引擎 vs astronomy-engine（独立实现）的节气时刻；括号内为北京时间 / 北京地方平太阳时');
for (const c of CASES) {
  const ours = solarTermsForYear(c.year).find(function (t) { return t.name === c.name; });
  const target = LON[c.name];
  const ae = aeCross(target, ours.utcMs);
  const d = ae === null ? null : (ours.utcMs - ae) / 1000;
  console.log(
    c.year + ' ' + c.name +
    '  本引擎 ' + bj(ours.utcMs) + '（LMT ' + lmt(ours.utcMs) + '）' +
    '  AE ' + (ae === null ? '未求得' : bj(ae)) +
    '  差 ' + (d === null ? 'n/a' : d.toFixed(2) + ' 秒') +
    '  ΔT ' + ours.deltaT.seconds.toFixed(3) + '（' + ours.deltaT.source + '）'
  );
}

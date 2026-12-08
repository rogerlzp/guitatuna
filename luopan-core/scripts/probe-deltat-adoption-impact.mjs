// 探测：采纳 1972-01 ~ 1973-01 的 13 个 IERS C04 ΔT 实测点，会不会改动任何日期归属？
// **只测量，不改引擎。**
//
// 原理：朔与节气的搜索在 TT（JDE）轴上完成，与 ΔT 无关；ΔT 只在最后一步
//   jdUtc = jde - ΔT/86400
// 生效。因此 ΔT 改变 δ 秒，UTC 时刻恰好移动 δ 秒（ΔT 变大 → UTC 时刻变早）。
// 若每个受影响的朔/节气到「实际所用日界」的最小距离都大于 |δ|，其日序归属不可能改变；
// 日序都不变，则月首日期、节气日期、置闰结果都不会变。
//
// 用法：node scripts/probe-deltat-adoption-impact.mjs [最大偏移秒数，默认 0.062]
import { buildLunarMonths, dayBoundaryOffsetDays } from '../src/cal/lunar.ts';
import { solarTermsForYear } from '../src/astro/solar-terms.ts';

const MAX_SHIFT = Number(process.argv[2] ?? 0.062);
const SPAN_START = Date.UTC(1972, 0, 1);
const SPAN_END = Date.UTC(1973, 1, 1);
const SECONDS_PER_DAY = 86400;

const CLOCKS = [
  ['utc+8', { dayBoundaryClock: 'utc+8' }],
  ['beijing-lmt', { dayBoundaryClock: 'beijing-lmt' }],
  ['historical:1929', { dayBoundaryClock: 'historical', lmtUntilYear: 1929 }],
];

function marginSeconds(jdUtc, clockOptions) {
  const offset = dayBoundaryOffsetDays(jdUtc, clockOptions);
  const x = jdUtc + 0.5 + offset;
  const frac = x - Math.floor(x);
  return Math.min(frac, 1 - frac) * SECONDS_PER_DAY;
}

function fmt(ms) {
  return new Date(ms).toISOString();
}

console.log('受影响区间：' + fmt(SPAN_START) + ' ~ ' + fmt(SPAN_END));
console.log('ΔT 最大偏移（来自 scripts/probe-deltat-iers.mjs 实测）：' + MAX_SHIFT + ' 秒');
console.log('方向：ΔT 变大 → UTC 时刻变早；ΔT 变小 → UTC 时刻变晚');
console.log('');

let riskyCount = 0;

// ---- 1. 月首（朔） ----
console.log('=== 1. 月首（朔）到实际所用日界的最小距离 ===');
for (const [name, opt] of CLOCKS) {
  const months = buildLunarMonths(1971, 1973, opt);
  const inSpan = months.filter((m) => m.startUtcMs >= SPAN_START && m.startUtcMs < SPAN_END);
  let min = Infinity;
  let minLabel = '';
  const risky = [];
  let mismatch = 0;
  for (const m of inSpan) {
    const recomputed = marginSeconds(m.startJdUtc, opt);
    if (Math.abs(m.secondsToNearestMidnight - recomputed) > 1e-6) mismatch += 1;
    const d = Math.min(m.secondsToNearestMidnight, recomputed);
    const label = m.startDate.year + '-' + m.startDate.month + '-' + m.startDate.day;
    if (d < min) {
      min = d;
      minLabel = label;
    }
    if (d <= MAX_SHIFT) risky.push(label + '（' + d.toFixed(3) + ' 秒）');
  }
  riskyCount += risky.length;
  console.log(
    '  ' + name.padEnd(16) + ' 月数 ' + String(inSpan.length).padStart(2) +
    '，最小距离 ' + min.toFixed(3) + ' 秒（' + minLabel + '）' +
    '，余量倍数 ' + (min / MAX_SHIFT).toFixed(1) +
    (risky.length > 0 ? '，**可能翻转 ' + risky.length + ' 个**：' + risky.join('、') : '，无翻转风险') +
    (mismatch > 0 ? '，字段与重算不一致 ' + mismatch + ' 处' : ''),
  );
}
console.log('');

// ---- 2. 节气日期（含中气与冬至） ----
console.log('=== 2. 节气（24 节气，含中气与冬至）到实际所用日界时钟的最小距离 ===');
const terms = solarTermsForYear(1972)
  .concat(solarTermsForYear(1973))
  .filter((t) => t.utcMs >= SPAN_START && t.utcMs < SPAN_END);
console.log('  区间内节气数：' + terms.length);
for (const [name, opt] of CLOCKS) {
  let min = Infinity;
  let minLabel = '';
  const risky = [];
  for (const t of terms) {
    const d = marginSeconds(t.jdUtc, opt);
    const label = t.name + ' ' + fmt(t.utcMs);
    if (d < min) {
      min = d;
      minLabel = label;
    }
    if (d <= MAX_SHIFT) risky.push(label + '（' + d.toFixed(3) + ' 秒）');
  }
  riskyCount += risky.length;
  console.log(
    '  ' + name.padEnd(16) + ' 最小距离 ' + min.toFixed(3) + ' 秒（' + minLabel + '）' +
    '，余量倍数 ' + (min / MAX_SHIFT).toFixed(1) +
    (risky.length > 0 ? '，**可能翻转 ' + risky.length + ' 个**：' + risky.join('、') : '，无翻转风险'),
  );
}
console.log('');

console.log('=== 结论 ===');
if (riskyCount === 0) {
  console.log('三种日界时钟下，受影响区间内没有任何朔或节气到日界的距离小于等于 ' + MAX_SHIFT + ' 秒。');
  console.log('→ 采纳这 13 个 ΔT 点**不可能**改变月首日期、节气日期或置闰结果；');
  console.log('  唯一变化是这些时刻的 ΔT 来源从 espenak-meeus（reliable=false）变为实测（reliable=true）。');
  console.log('  采纳后仍须重跑 gate-terms-hko / gate-lunar-hko / gate-lunar-dayboundary 复核冻结清单，');
  console.log('  并在 src/export/schema.ts 的 PROVENANCE 中登记新来源（许可状态：未核实）。');
} else {
  console.log('存在 ' + riskyCount + ' 个可能翻转的实例，采纳前必须逐项复核，冻结清单可能需要重新推导。');
  process.exitCode = 1;
}

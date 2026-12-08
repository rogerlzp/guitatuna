// 生成天文数据文件（均为生成物，请勿手改）：
//   src/astro/vsop87d-earth.ts   VSOP87D 地球完整级数（日期平黄道系球坐标 L/B/R）
//   src/astro/nutation-terms.ts  IAU1980 章动表（Meeus 表 22.A）
//   src/astro/deltat-table.ts    实测 ΔT 表（IERS C04 补点 1972-01 起 + USNO 1973-02 起）
//
// 数据来源：astronomia（MIT），Meeus《Astronomical Algorithms》的 JS 移植。
// 提取方式：程序化解析源文件，未做任何手工改写；每个文件记录来源版本与 SHA-256。
//
// 为什么不用 astronomy-engine 的地球级数：实测其截断版（地球 L 仅 32 项）
// 在 2026 年与权威节气时刻相差最大约 47 秒，且呈季节性系统偏差；
// VSOP87D 完整级数（L 1080 项）实测最大差约 3 秒。见 scripts/measure-jieqi.mjs。
//
// 用法：node scripts/gen-astro-data.mjs
import { readFileSync, writeFileSync } from 'node:fs';
import { createHash } from 'node:crypto';
import { fileURLToPath } from 'node:url';
import { dirname, join } from 'node:path';

const here = dirname(fileURLToPath(import.meta.url));
const root = join(here, '..');
const pkgDir = join(root, 'node_modules', 'astronomia');
const outDir = join(root, 'src', 'astro');

const pkg = JSON.parse(readFileSync(join(pkgDir, 'package.json'), 'utf8'));

function sha(path) {
  return createHash('sha256').update(readFileSync(path)).digest('hex');
}

// 在 src 中定位以 open 开头、按括号配平结束的块
function extractBlock(src, marker, openChar, closeChar) {
  const idx = src.indexOf(marker);
  if (idx < 0) throw new Error('未找到标记: ' + marker);
  const open = src.indexOf(openChar, idx);
  let depth = 0;
  for (let i = open; i < src.length; i++) {
    const c = src[i];
    if (c === openChar) depth++;
    else if (c === closeChar) {
      depth--;
      if (depth === 0) return src.slice(open, i + 1);
    }
  }
  throw new Error('括号未配平: ' + marker);
}

function provenance(relPath) {
  const abs = join(pkgDir, relPath);
  return {
    package: 'astronomia',
    version: pkg.version,
    license: pkg.license,
    file: 'node_modules/astronomia/' + relPath,
    fileSha256: sha(abs),
  };
}

function sourceConst(p) {
  return [
    'export const SOURCE = {',
    "  package: '" + p.package + "',",
    "  version: '" + p.version + "',",
    "  license: '" + p.license + "',",
    "  file: '" + p.file + "',",
    "  fileSha256: '" + p.fileSha256 + "',",
    '} as const;',
  ].join('\n');
}

// ---------- 1. VSOP87D 地球 ----------
const earthPath = join(pkgDir, 'data', 'vsop87Dearth.js');
const earthSrc = readFileSync(earthPath, 'utf8');
// 直接 import 该 ESM 数据文件，避免手工解析
const earthMod = await import('file://' + earthPath);
const earth = earthMod.default;
if (earth.type !== 'D' || earth.name !== 'earth') {
  throw new Error('期望 VSOP87D 地球数据，实际 type=' + earth.type + ' name=' + earth.name);
}

function normalize(comp) {
  const powers = Object.keys(comp).map(Number).sort(function (a, b) { return a - b; });
  const maxPow = powers[powers.length - 1];
  const out = [];
  for (let s = 0; s <= maxPow; s++) {
    const ser = comp[s];
    out.push(ser ? ser.map(function (r) { return [r[0], r[1], r[2]]; }) : []);
  }
  return out;
}

const L = normalize(earth.L);
const B = normalize(earth.B);
const R = normalize(earth.R);
function count(a) { return a.reduce(function (x, s) { return x + s.length; }, 0); }
function shape(a) { return a.map(function (s) { return s.length; }).join('+'); }

const earthProv = provenance('data/vsop87Dearth.js');
const earthOut = [
  '/**',
  ' * VSOP87D 地球日心球坐标级数：L 黄经（弧度）、B 黄纬（弧度）、R 向径（AU）。',
  ' *',
  ' * 本文件为生成物，请勿手改。生成脚本：scripts/gen-astro-data.mjs',
  ' *',
  ' * 参考系：VSOP87D = 日期平黄道与平春分点（mean ecliptic and equinox of date）。',
  ' *   这意味着级数直接给出「日期」黄经，无需再做 J2000 -> 日期的岁差旋转；',
  ' *   求太阳视黄经只需再叠加章动 Δψ 与光行差。',
  ' *',
  ' * 结构：每个分量为按 t 幂次 s 排列的级数数组，级数内每项为 [振幅 A, 相位 B, 频率 C]。',
  ' *   t 为自 J2000.0 起的儒略千年数：t = (JDE - 2451545.0) / 365250',
  ' *   求值：coord = Σ_s t^s · Σ_i A_i · cos(B_i + C_i · t)',
  ' *',
  ' * 项数：L ' + shape(L) + '（合计 ' + count(L) + '）；',
  ' *       B ' + shape(B) + '（合计 ' + count(B) + '）；',
  ' *       R ' + shape(R) + '（合计 ' + count(R) + '）',
  ' */',
  '',
  sourceConst(earthProv),
  '',
  'export const EARTH_L: readonly (readonly (readonly number[])[])[] = ' + JSON.stringify(L) + ';',
  '',
  'export const EARTH_B: readonly (readonly (readonly number[])[])[] = ' + JSON.stringify(B) + ';',
  '',
  'export const EARTH_R: readonly (readonly (readonly number[])[])[] = ' + JSON.stringify(R) + ';',
  '',
].join('\n');
writeFileSync(join(outDir, 'vsop87d-earth.ts'), earthOut, 'utf8');

// ---------- 2. IAU1980 章动表 ----------
const nutPath = join(pkgDir, 'src', 'nutation.js');
const nutSrc = readFileSync(nutPath, 'utf8');
const tabBlock = extractBlock(nutSrc, 'const tab = [', '[', ']');
const nutRows = JSON.parse(tabBlock);
for (const row of nutRows) {
  if (row.length !== 9) throw new Error('章动表行长度应为 9，实际 ' + row.length);
}
const nutProv = provenance('src/nutation.js');
const nutOut = [
  '/**',
  ' * IAU1980 章动表（Meeus《Astronomical Algorithms》表 22.A）。',
  ' *',
  ' * 本文件为生成物，请勿手改。生成脚本：scripts/gen-astro-data.mjs',
  ' *',
  ' * 每行 9 个数：[D, M, N, F, Ω, s0, s1, c0, c1]',
  ' *   D = 日月平均角距，M = 太阳平近点角，N = 月球平近点角，',
  ' *   F = 月球纬度幅角，Ω = 月球轨道升交点黄经（均为弧度参数前的整数系数）；',
  ' *   s0/s1 为黄经章动系数，c0/c1 为交角章动系数，单位均为 0.0001 角秒。',
  ' *   Δψ = Σ sin(arg) · (s0 + s1·T) × 0.0001″，arg = D·D + M·M + N·N + F·F + Ω·Ω',
  ' *   Δε = Σ cos(arg) · (c0 + c1·T) × 0.0001″，T 为 J2000 起儒略世纪数。',
  ' *',
  ' * 共 ' + nutRows.length + ' 项。astronomia 忽略小于 0.0003″ 的项。',
  ' */',
  '',
  sourceConst(nutProv),
  '',
  'export const NUTATION_TERMS: readonly (readonly number[])[] = ' + JSON.stringify(nutRows) + ';',
  '',
].join('\n');
writeFileSync(join(outDir, 'nutation-terms.ts'), nutOut, 'utf8');

// ---------- 3. USNO 实测 ΔT 表 ----------
const dtPath = join(pkgDir, 'data', 'deltat.txt');
const dtRaw = readFileSync(dtPath, 'utf8');
const dtRows = [];
for (const line of dtRaw.split('\n')) {
  const t = line.trim();
  if (!t) continue;
  const parts = t.split(/\s+/);
  if (parts.length < 3) throw new Error('ΔT 行格式异常: ' + line);
  const year = Number(parts[0]);
  const month = Number(parts[1]);
  const sec = Number(parts[2]);
  if (!Number.isFinite(year) || !Number.isFinite(month) || !Number.isFinite(sec)) {
    throw new Error('ΔT 行数值异常: ' + line);
  }
  dtRows.push([year, month, sec]);
}
const dtProv = provenance('data/deltat.txt');

// IERS 补点（1972-01 ~ 1973-01）：由 scripts/fetch-iers-deltat.mjs 落盘的 extract 提供；
// 本脚本只读 extract，不再联网，因此 npm run gen:astro 可离线复现。
// ΔT = 32.184 + (TAI-UTC) - (UT1-UTC)，取每月 1 日的 C04 行。
const iers = JSON.parse(readFileSync(join(here, 'data', 'iers-deltat-1972.json'), 'utf8'));
const iersRows = iers.rows.map((r) => [r.year, r.month, r.deltaT]);
if (iersRows.length !== 13) throw new Error('IERS 补点应为 13 个，实际 ' + iersRows.length);

// 合并后必须按时间严格递增：USNO 表首行紧接 IERS 末行，不得重叠、乱序或重复
const merged = iersRows.concat(dtRows);
for (let i = 1; i < merged.length; i++) {
  const a = merged[i - 1];
  const b = merged[i];
  if (b[0] * 12 + (b[1] - 1) <= a[0] * 12 + (a[1] - 1)) {
    throw new Error('ΔT 表时间乱序或重复：' + a + ' → ' + b);
  }
}
const iersFirst = iersRows[0];
const iersLast = iersRows[iersRows.length - 1];
const usnoFirst = dtRows[0];
const dtFirst = merged[0];
const dtLast = merged[merged.length - 1];
const dtOut = [
  '/**',
  ' * ΔT 实测表：ΔT = TT - UT1，单位秒。',
  ' *',
  ' * 本文件为生成物，请勿手改。生成脚本：scripts/gen-astro-data.mjs',
  ' *',
  ' * 两个来源，按时间分段：',
  ' *   1972-01 ~ 1973-01（13 点）由 IERS EOP 20 C04 的 UT1-UTC 与 Leap_Second.dat 的 TAI-UTC 推得：',
  ' *     ΔT = 32.184 + (TAI-UTC) - (UT1-UTC)，取每月 1 日行。',
  ' *     URL、sha256 与抓取时间见 IERS_SOURCE；extract 见 scripts/data/iers-deltat-1972.json。',
  ' *   1973-02 起来自美国海军天文台（USNO）IERS 快速服务/预测中心：',
  ' *     https://maia.usno.navy.mil/ser7/  （astronomia 的 data/deltat.txt 即取自此处）',
  ' *',
  ' * 每行 [年, 月, ΔT秒]。表内按月给出，使用时按「年 + (月-1)/12」线性插值。',
  ' * 覆盖范围：' + dtFirst[0] + '-' + String(dtFirst[1]).padStart(2, '0') + ' 至 ' +
    dtLast[0] + '-' + String(dtLast[1]).padStart(2, '0') + '，共 ' + merged.length + ' 个点' +
    '（IERS ' + iersRows.length + ' + USNO ' + dtRows.length + '）。',
  ' *',
  ' * 表外区间不得此外推为「实测」：引擎对表外时间必须显式标注 ΔT 来源与不确定性。',
  ' */',
  '',
  sourceConst(dtProv),
  '',
  'export const IERS_SOURCE = {',
  "  id: 'iers-eop-c04 + iers-leap-second',",
  '  urls: ' + JSON.stringify(iers.sources.map((s) => s.url)) + ',',
  '  sha256: ' + JSON.stringify(iers.sources.map((s) => s.sha256)) + ',',
  "  retrievedAtUtc: '" + iers.retrievedAtUtc + "',",
  "  licence: '未核实',",
  '} as const;',
  '',
  'export const DELTA_T_TABLE: readonly (readonly [number, number, number])[] = ' + JSON.stringify(merged) + ';',
  '',
  '/** 合并后整表的起止「十进制年」 */',
  'export const DELTA_T_TABLE_RANGE = {',
  '  start: ' + (dtFirst[0] + (dtFirst[1] - 1) / 12) + ',',
  '  end: ' + (dtLast[0] + (dtLast[1] - 1) / 12) + ',',
  '} as const;',
  '',
  '/** 表首连续多少行属于 IERS 补点（用于按插值所用行判定来源） */',
  'export const DELTA_T_IERS_ROW_COUNT = ' + iersRows.length + ';',
  '',
  '/** IERS 补点覆盖的起止「十进制年」（含两端） */',
  'export const DELTA_T_IERS_RANGE = {',
  '  start: ' + (iersFirst[0] + (iersFirst[1] - 1) / 12) + ',',
  '  end: ' + (iersLast[0] + (iersLast[1] - 1) / 12) + ',',
  '} as const;',
  '',
  '/** USNO 表覆盖的起止「十进制年」 */',
  'export const DELTA_T_USNO_RANGE = {',
  '  start: ' + (usnoFirst[0] + (usnoFirst[1] - 1) / 12) + ',',
  '  end: ' + (dtLast[0] + (dtLast[1] - 1) / 12) + ',',
  '} as const;',
  '',
].join('\n');
writeFileSync(join(outDir, 'deltat-table.ts'), dtOut, 'utf8');

// ---------- 4. 月球位置级数（Meeus 表 47.A / 47.B） ----------
const moonPosPath = join(pkgDir, 'src', 'moonposition.js');
const moonPosSrc = readFileSync(moonPosPath, 'utf8');
const taRows = JSON.parse(extractBlock(moonPosSrc, 'const ta = [', '[', ']'));
const tbRows = JSON.parse(extractBlock(moonPosSrc, 'const tb = [', '[', ']'));
for (const row of taRows) {
  if (row.length !== 6) throw new Error('表 47.A 行长度应为 6，实际 ' + row.length);
}
for (const row of tbRows) {
  if (row.length !== 5) throw new Error('表 47.B 行长度应为 5，实际 ' + row.length);
}
const moonProv = provenance('src/moonposition.js');
const moonOut = [
  '/**',
  ' * 月球位置周期项系数：Meeus《Astronomical Algorithms》表 47.A 与表 47.B',
  ' * （ELPB2000-82 的截断级数）。',
  ' *',
  ' * 本文件为生成物，请勿手改。生成脚本：scripts/gen-astro-data.mjs',
  ' *',
  ' * MOON_TA 每行 6 个数：[D, M, M\', F, Σl, Σr]',
  ' *   D = 日月平均角距，M = 太阳平近点角，M\' = 月球平近点角，F = 月球纬度幅角；',
  ' *   Σl 单位 1e-6 弧度（黄经），Σr 单位 1e-3 公里（距离）。',
  ' * MOON_TB 每行 5 个数：[D, M, M\', F, Σb]，Σb 单位 1e-6 弧度（黄纬）。',
  ' *',
  ' * 求值时按 |M| 乘以地球轨道偏心率修正：M=0 乘 1，M=±1 乘 e，M=±2 乘 e²。',
  ' *',
  ' * 项数：表 47.A ' + taRows.length + ' 项；表 47.B ' + tbRows.length + ' 项。',
  ' * 精度（Meeus 原文）：黄经约 10 角秒，黄纬约 4 角秒，距离约 4 公里。',
  ' */',
  '',
  sourceConst(moonProv),
  '',
  'export const MOON_TA: readonly (readonly number[])[] = ' + JSON.stringify(taRows) + ';',
  '',
  'export const MOON_TB: readonly (readonly number[])[] = ' + JSON.stringify(tbRows) + ';',
  '',
].join('\n');
writeFileSync(join(outDir, 'moon-terms.ts'), moonOut, 'utf8');

console.log('已生成 4 个数据文件：');
console.log('  src/astro/vsop87d-earth.ts   L ' + count(L) + ' 项 / B ' + count(B) + ' 项 / R ' + count(R) + ' 项');
console.log('  src/astro/nutation-terms.ts  ' + nutRows.length + ' 项');
console.log('  src/astro/deltat-table.ts    ' + merged.length + ' 点（' +
  dtFirst[0] + '-' + dtFirst[1] + ' ~ ' + dtLast[0] + '-' + dtLast[1] +
  '；IERS 补点 ' + iersRows.length + ' + USNO ' + dtRows.length + '）');
console.log('  src/astro/moon-terms.ts       表47.A ' + taRows.length + ' 项 / 表47.B ' + tbRows.length + ' 项');
console.log('来源：astronomia ' + pkg.version + ' (' + pkg.license + ')');

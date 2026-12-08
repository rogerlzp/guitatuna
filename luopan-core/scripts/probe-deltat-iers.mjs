// 探测：能否用 IERS EOP 20 C04（UT1-UTC，1962 起）+ Leap_Second.dat（TAI-UTC，1972 起）
// 补齐 ΔT 实测表的历史缺口。**只测量，不改引擎**。
//
// ΔT = TT - UT1 = 32.184 + (TAI-UTC) - (UT1-UTC)
//
// 用法：node scripts/probe-deltat-iers.mjs
import { spawnSync } from 'node:child_process';
import { DELTA_T_TABLE, DELTA_T_TABLE_RANGE } from '../src/astro/deltat-table.ts';
import { deltaTEspenakMeeus } from '../src/astro/time.ts';

const PROXY = process.env.LUOPAN_PROXY ?? 'http://127.0.0.1:1082';
const C04_URL = 'https://hpiers.obspm.fr/iers/eop/eopc04/eopc04_IAU2000.62-now';
const LEAP_URL = 'https://hpiers.obspm.fr/iers/bul/bulc/Leap_Second.dat';

function curl(url) {
  const r = spawnSync('curl', ['-s', '-m', '240', '-x', PROXY, url], {
    encoding: 'utf8',
    maxBuffer: 256 * 1024 * 1024,
  });
  if (r.status !== 0 || !r.stdout) {
    throw new Error('抓取失败：' + url + ' status=' + r.status + ' ' + (r.stderr || ''));
  }
  return r.stdout;
}

// ---- Leap_Second.dat：MJD day month year TAI-UTC ----
const leapText = curl(LEAP_URL);
const leap = [];
for (const line of leapText.split('\n')) {
  const m = line.trim().match(/^(\d+\.\d+)\s+(\d+)\s+(\d+)\s+(\d{4})\s+([\d.]+)$/);
  if (m) leap.push({ mjd: Number(m[1]), year: Number(m[4]), month: Number(m[3]), taiUtc: Number(m[5]) });
}
leap.sort((a, b) => a.mjd - b.mjd);
if (leap.length === 0) throw new Error('Leap_Second.dat 解析为空');

function taiUtcAt(mjd) {
  let v = null;
  for (const s of leap) {
    if (s.mjd <= mjd) v = s.taiUtc;
    else break;
  }
  return v;
}

// ---- C04：year month day MJD x y UT1-UTC LOD ... ----
const c04Text = curl(C04_URL);
const byYearMonth = new Map();
let firstDate = null;
let lastDate = null;
let rowCount = 0;
for (const line of c04Text.split('\n')) {
  const p = line.trim().split(/\s+/);
  if (p.length < 8) continue;
  const y = Number(p[0]);
  const mo = Number(p[1]);
  const d = Number(p[2]);
  const mjd = Number(p[3]);
  const ut1Utc = Number(p[6]);
  if (!Number.isInteger(y) || !Number.isInteger(mo) || !Number.isInteger(d)) continue;
  if (!Number.isFinite(mjd) || !Number.isFinite(ut1Utc)) continue;
  rowCount += 1;
  if (firstDate === null) firstDate = y + '-' + mo + '-' + d;
  lastDate = y + '-' + mo + '-' + d;
  if (d === 1) byYearMonth.set(y * 12 + (mo - 1), { y, mo, mjd, ut1Utc });
}

console.log('=== 数据源 ===');
console.log('C04：' + C04_URL);
console.log('  行数 ' + rowCount + '，覆盖 ' + firstDate + ' ~ ' + lastDate);
console.log('Leap_Second.dat：' + LEAP_URL);
console.log('  ' + leap.length + ' 条台阶，首条 MJD ' + leap[0].mjd + '（' + leap[0].year + '-' + leap[0].month + '）TAI-UTC=' + leap[0].taiUtc);
console.log('  最早条目年份 ' + leap[0].year + ' → 1972 年之前没有权威 TAI-UTC');

const TT_MINUS_TAI = 32.184;
function deltaTFromC04(y, mo) {
  const row = byYearMonth.get(y * 12 + (mo - 1));
  if (!row) return null;
  const tai = taiUtcAt(row.mjd);
  if (tai === null) return null;
  return TT_MINUS_TAI + tai - row.ut1Utc;
}

// ---- 1. 方法验证：与现有 USNO 表逐月对比 ----
console.log('');
console.log('=== 1. 方法验证：与现有 USNO 实测表逐月对比（' + DELTA_T_TABLE.length + ' 点） ===');
{
  let maxAbs = 0;
  let sum = 0;
  let n = 0;
  let worst = null;
  for (const [y, mo, dt] of DELTA_T_TABLE) {
    const mine = deltaTFromC04(y, mo);
    if (mine === null) continue;
    const diff = mine - dt;
    const a = Math.abs(diff);
    if (a > maxAbs) {
      maxAbs = a;
      worst = y + '-' + mo + ' 表=' + dt.toFixed(4) + ' C04=' + mine.toFixed(4) + ' 差=' + diff.toFixed(4);
    }
    sum += diff;
    n += 1;
  }
  console.log('可比点 ' + n + ' / ' + DELTA_T_TABLE.length);
  console.log('max|差| = ' + maxAbs.toFixed(4) + ' 秒，平均差 = ' + (n > 0 ? (sum / n).toFixed(5) : 'n/a') + ' 秒');
  console.log('最大差出现在：' + worst);
}

// ---- 2. 候选补充点：1972-01 ~ 1973-01 ----
console.log('');
console.log('=== 2. 候选补充点（现有表起点 ' + DELTA_T_TABLE_RANGE.start.toFixed(3) + ' 之前） ===');
console.log('年-月   C04 实测 ΔT    Espenak-Meeus    差');
{
  let maxGap = 0;
  for (let y = 1972; y <= 1973; y++) {
    for (let mo = 1; mo <= 12; mo++) {
      if (y === 1973 && mo > 1) break;
      const mine = deltaTFromC04(y, mo);
      if (mine === null) {
        console.log(y + '-' + String(mo).padStart(2, '0') + '   无 C04 月首行或无 TAI-UTC');
        continue;
      }
      const em = deltaTEspenakMeeus(y + (mo - 1) / 12);
      const diff = mine - em;
      maxGap = Math.max(maxGap, Math.abs(diff));
      console.log(
        y + '-' + String(mo).padStart(2, '0') + '   ' + mine.toFixed(4).padStart(10) + '   ' +
        em.toFixed(4).padStart(12) + '   ' + diff.toFixed(4).padStart(8),
      );
    }
  }
  console.log('候选点与多项式的最大差：' + maxGap.toFixed(3) + ' 秒');
}

// ---- 2b. 接缝检查：候选区间末端与现有表起点的衔接 ----
console.log('');
console.log('=== 2b. 接缝检查（候选 1973-01 与现有表首行 1973-02） ===');
{
  const tableFirst = DELTA_T_TABLE[0];
  const cand = deltaTFromC04(1973, 1);
  const c04Feb = deltaTFromC04(1973, 2);
  const prev = deltaTFromC04(1972, 12);
  console.log('候选 1972-12 = ' + (prev === null ? 'n/a' : prev.toFixed(4)));
  console.log('候选 1973-01 = ' + (cand === null ? 'n/a' : cand.toFixed(4)));
  console.log('现有表首行 ' + tableFirst[0] + '-' + tableFirst[1] + ' = ' + tableFirst[2].toFixed(4));
  console.log('C04 在 1973-02 = ' + (c04Feb === null ? 'n/a' : c04Feb.toFixed(4)) +
    '，与表首行差 ' + (c04Feb === null ? 'n/a' : (c04Feb - tableFirst[2]).toFixed(4)) + ' 秒');
  if (cand !== null && prev !== null) {
    console.log('月增量：1972-12 → 1973-01 = ' + (cand - prev).toFixed(4) + ' 秒');
  }
  if (cand !== null) {
    console.log('接缝增量：1973-01（候选）→ 1973-02（现有表）= ' + (tableFirst[2] - cand).toFixed(4) + ' 秒');
  }
  console.log('说明：两条记录都按「年+(月-1)/12」在月首取值，线性插值，插值区间内不会出现跳变；');
  console.log('      接缝增量与相邻月增量同量级即视为平滑。');
}

// ---- 3. 1962-1971 缺口 ----
console.log('');
console.log('=== 3. 1962-1971 缺口 ===');
{
  let blocked = 0;
  let available = 0;
  for (let y = 1962; y <= 1971; y++) {
    for (let mo = 1; mo <= 12; mo++) {
      const row = byYearMonth.get(y * 12 + (mo - 1));
      if (!row) continue;
      if (taiUtcAt(row.mjd) === null) blocked += 1;
      else available += 1;
    }
  }
  console.log('C04 有 UT1-UTC 月首行但缺权威 TAI-UTC 的月数：' + blocked);
  console.log('可算的月数：' + available);
  console.log('结论：1962-1971 无法由这两个权威文件算出实测 ΔT；');
  console.log('      不得凭记忆补 TAI-UTC（1961-1971 为「橡皮秒」时代，偏移非整数且多次调整）。');
}

console.log('');
console.log('=== 许可 ===');
console.log('C04 文件头给出的说明页 https://hpiers.obspm.fr/eoppc/eop/eopc04/eopc04.txt 本次返回 404，');
console.log('未能取得使用条款原文 → 许可状态记为「未核实」，与现有 USNO 表同档。');

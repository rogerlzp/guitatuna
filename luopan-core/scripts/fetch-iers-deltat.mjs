// 抓取 IERS EOP 20 C04（UT1-UTC）与 Leap_Second.dat（TAI-UTC），
// 计算 1972-01 ~ 1973-01 的 13 个月首 ΔT 实测点，落盘为可复现 extract。
//
// 生成物：scripts/data/iers-deltat-1972.json
//   gen-astro-data.mjs 只读这个 extract，不再联网，因此 npm run gen:astro 可离线复现。
//
// ΔT = TT - UT1 = 32.184 + (TAI-UTC) - (UT1-UTC)
// 取每月 1 日（day = 1）的 C04 行；TAI-UTC 取该 MJD 当时已生效的台阶。
//
// 许可：C04 文件头给出的说明页本次返回 404，未取得使用条款原文 → 记为「未核实」。
//
// 用法：node scripts/fetch-iers-deltat.mjs
// 代理：LUOPAN_PROXY（默认 http://127.0.0.1:1082）
import { spawnSync } from 'node:child_process';
import { createHash } from 'node:crypto';
import { mkdirSync, writeFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { dirname, join } from 'node:path';

const here = dirname(fileURLToPath(import.meta.url));
const outDir = join(here, 'data');
const PROXY = process.env.LUOPAN_PROXY ?? 'http://127.0.0.1:1082';
const C04_URL = 'https://hpiers.obspm.fr/iers/eop/eopc04/eopc04_IAU2000.62-now';
const LEAP_URL = 'https://hpiers.obspm.fr/iers/bul/bulc/Leap_Second.dat';
const TT_MINUS_TAI = 32.184;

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

// 不使用正则：按空白切分，兼容空格与制表符
function fields(line) {
  const out = [];
  let cur = '';
  for (const ch of line) {
    if (ch === ' ' || ch === '\t' || ch === '\r') {
      if (cur.length > 0) { out.push(cur); cur = ''; }
    } else {
      cur += ch;
    }
  }
  if (cur.length > 0) out.push(cur);
  return out;
}

function digest(text) {
  return {
    bytes: Buffer.byteLength(text, 'utf8'),
    lines: text.split('\n').length,
    sha256: createHash('sha256').update(text, 'utf8').digest('hex'),
  };
}

const retrievedAtUtc = new Date().toISOString();

// ---- Leap_Second.dat：MJD day month year TAI-UTC ----
const leapText = curl(LEAP_URL);
const leap = [];
for (const line of leapText.split('\n')) {
  const f = fields(line);
  if (f.length !== 5) continue;
  const mjd = Number(f[0]);
  const day = Number(f[1]);
  const month = Number(f[2]);
  const year = Number(f[3]);
  const taiUtc = Number(f[4]);
  if (!Number.isFinite(mjd) || !Number.isFinite(taiUtc)) continue;
  if (!Number.isInteger(year) || !Number.isInteger(month) || !Number.isInteger(day)) continue;
  leap.push({ mjd, year, month, taiUtc });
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
const monthFirst = new Map();
let rowCount = 0;
for (const line of c04Text.split('\n')) {
  const f = fields(line);
  if (f.length < 8) continue;
  const year = Number(f[0]);
  const month = Number(f[1]);
  const day = Number(f[2]);
  const mjd = Number(f[3]);
  const ut1Utc = Number(f[6]);
  if (!Number.isInteger(year) || !Number.isInteger(month) || !Number.isInteger(day)) continue;
  if (!Number.isFinite(mjd) || !Number.isFinite(ut1Utc)) continue;
  rowCount += 1;
  if (day === 1) monthFirst.set(year * 12 + (month - 1), { year, month, mjd, ut1Utc });
}
if (rowCount === 0) throw new Error('C04 解析为空');

// ---- 1972-01 ~ 1973-01 共 13 个月首点 ----
const rows = [];
for (let year = 1972; year <= 1973; year++) {
  for (let month = 1; month <= 12; month++) {
    if (year === 1973 && month > 1) break;
    const row = monthFirst.get(year * 12 + (month - 1));
    if (!row) throw new Error('C04 缺月首行：' + year + '-' + month);
    const taiUtc = taiUtcAt(row.mjd);
    if (taiUtc === null) throw new Error('该 MJD 无权威 TAI-UTC：' + row.mjd);
    const deltaT = TT_MINUS_TAI + taiUtc - row.ut1Utc;
    rows.push({
      year,
      month,
      mjd: row.mjd,
      ut1MinusUtc: row.ut1Utc,
      taiMinusUtc: taiUtc,
      deltaT: Number(deltaT.toFixed(7)),
    });
  }
}
if (rows.length !== 13) throw new Error('应为 13 个点，实际 ' + rows.length);

const extract = {
  generatedBy: 'scripts/fetch-iers-deltat.mjs',
  retrievedAtUtc,
  method: 'ΔT = 32.184 + (TAI-UTC) - (UT1-UTC)；取每月 1 日的 C04 行，TAI-UTC 取该 MJD 已生效台阶',
  licence: '未核实（C04 文件头给出的说明页 https://hpiers.obspm.fr/eoppc/eop/eopc04/eopc04.txt 返回 404，未取得使用条款原文）',
  sources: [
    { id: 'iers-eop-c04', url: C04_URL, role: 'UT1-UTC', ...digest(c04Text) },
    { id: 'iers-leap-second', url: LEAP_URL, role: 'TAI-UTC', ...digest(leapText) },
  ],
  leapSecondSteps: leap.length,
  c04Rows: rowCount,
  rows,
};

mkdirSync(outDir, { recursive: true });
const outPath = join(outDir, 'iers-deltat-1972.json');
writeFileSync(outPath, JSON.stringify(extract, null, 2) + '\n', 'utf8');

console.log('已写入 ' + outPath);
console.log('抓取时间（UTC）：' + retrievedAtUtc);
for (const s of extract.sources) {
  console.log('  ' + s.id + '：' + s.bytes + ' 字节，' + s.lines + ' 行，sha256 ' + s.sha256);
}
console.log('C04 数据行 ' + rowCount + '，Leap_Second 台阶 ' + leap.length);
console.log('');
console.log('年-月    MJD        UT1-UTC      TAI-UTC   ΔT(秒)');
for (const r of rows) {
  console.log(
    r.year + '-' + String(r.month).padStart(2, '0') + '  ' +
    String(r.mjd).padStart(9) + '  ' +
    r.ut1MinusUtc.toFixed(7).padStart(11) + '  ' +
    String(r.taiMinusUtc).padStart(7) + '  ' +
    r.deltaT.toFixed(7).padStart(11),
  );
}

// 二十八宿门禁。
//
// 独立基准只用仓库内可商用的数据：
//   Hipparcos（ESA 1997，自由使用需署名）—— 距星位置与自行
//   BSC5（公有领域）—— 距星 J2000 位置的交叉核对
//   本引擎自身 —— 宿度不变量与历元行为
//
// **不使用** Stellarium 中国星官表（GPL-2.0）做门禁基准：该表不入库，
// 仅可作为离线验证，见 scripts/diag-mansions-stl.mjs 与 docs/mansions-28-sources.md。
//
// 用法：
//   node scripts/gate-mansions.mjs                  跑全部门禁
//   node scripts/gate-mansions.mjs --write-snapshot 重写宿度冻结快照
import { readFileSync, writeFileSync, existsSync } from 'node:fs';

import { J2000, jdUtcToJde, utcMsToJd } from '../src/astro/time.ts';
import { MANSIONS, mansionExtentsAt, sunMansion, moonMansion } from '../src/astro/mansions.ts';
import { moonApparent } from '../src/astro/moon.ts';
import { eclipticToEquatorialDeg } from '../src/astro/precession.ts';
import { trueObliquity } from '../src/astro/nutation.ts';

const DEG = Math.PI / 180;
const J1900 = 2415020.0;
const J2100 = 2488070.0;
const EQUINOX_2026 = jdUtcToJde(utcMsToJd(Date.UTC(2026, 2, 20, 14, 46, 0))).jde;
const SNAPSHOT = 'test/fixtures/mansions-extents-snapshot.json';

const failures = [];
const rows = [];
function check(name, pass, detail) {
  rows.push({ name, pass, detail });
  if (!pass) failures.push(name + '：' + detail);
}

const fix = JSON.parse(readFileSync('test/fixtures/mansions-28.json', 'utf8'));
const m = fix.mansions;

// A. 结构不变量
check(
  'A 结构：28 宿、index 连续、HIP 唯一、宿名序列',
  m.length === 28 &&
    m.every((x, i) => x.index === i + 1) &&
    new Set(m.map((x) => x.determinativeStar.hip)).size === 28 &&
    m.map((x) => x.name).join('') === '角亢氐房心尾箕斗牛女虚危室壁奎娄胃昴毕觜参井鬼柳星张翼轸',
  '28=' + m.length + ' HIP唯一=' + new Set(m.map((x) => x.determinativeStar.hip)).size,
);

// B. 自行约定自证：μα*（Hipparcos 约定）应能复现 raJ2000Deg
{
  const DT = 2000.0 - 1991.25;
  let maxRes = 0;
  for (const x of m) {
    const s = x.determinativeStar;
    const cosDec = Math.cos(s.hipparcosIcrsEpoch1991_25DecDeg * DEG);
    const ra = s.hipparcosIcrsEpoch1991_25RaDeg + (s.pmRAmasPerYear / cosDec) * DT / 3600000;
    maxRes = Math.max(maxRes, Math.abs(ra - s.raJ2000Deg) * 3600);
  }
  check('B 自行约定：μα* 复现 raJ2000Deg 残差 < 0.01″', maxRes < 0.01, '最大残差 ' + maxRes.toFixed(5) + '″');
}

// C. 公有领域交叉核对：BSC5 公布的 J2000 位置
{
  let maxRa = 0;
  let maxDec = 0;
  for (const x of m) {
    const s = x.determinativeStar;
    maxRa = Math.max(maxRa, Math.abs(s.bsc5PublishedRaJ2000Deg - s.raJ2000Deg) * 3600);
    maxDec = Math.max(maxDec, Math.abs(s.bsc5PublishedDecJ2000Deg - s.decJ2000Deg) * 3600);
  }
  // BSC5 赤经只给到 0.1s 时（1.5″）、赤纬只给到 1″，所以这是量级核对而非精度核对
  check(
    'C BSC5 交叉核对：距星 J2000 位置差 < 3″',
    maxRa < 3 && maxDec < 3,
    '赤经最大 ' + maxRa.toFixed(3) + '″，赤纬最大 ' + maxDec.toFixed(3) + '″',
  );
}

// D. 引擎在 J2000 平赤道口径复现数据文件宿度
{
  const e = mansionExtentsAt(J2000, { frame: 'mean' });
  const maxDiff = Math.max(...e.boundaries.map((b, i) => Math.abs(b.extentDeg - MANSIONS[i].modernExtentDeg)));
  check('D 引擎 J2000 平赤道复现数据文件宿度（差 < 1e-9 度）', maxDiff < 1e-9, '最大差 ' + maxDiff.toExponential(3) + ' 度');
}

// E. 宿度合计不变量（多历元 × 多参考系）
{
  let worst = 0;
  let worstDu = 0;
  for (const jde of [J1900, J2000, J2100]) {
    for (const frame of ['mean', 'true']) {
      const e = mansionExtentsAt(jde, { frame });
      worst = Math.max(worst, Math.abs(e.totalDeg - 360));
      worstDu = Math.max(worstDu, Math.abs(e.boundaries.reduce((s, b) => s + b.extentDu, 0) - 365.25));
    }
  }
  check(
    'E 宿度合计：今度 360、古度 365.25（1900/J2000/2100 × mean/true）',
    worst < 1e-9 && worstDu < 1e-9,
    '今度最大偏差 ' + worst.toExponential(3) + '，古度最大偏差 ' + worstDu.toExponential(3),
  );
}

// F. 历元处理确实生效：觜宿宿度随历元变化
{
  const a = mansionExtentsAt(J1900, { frame: 'mean' }).boundaries[19].extentDeg;
  const b = mansionExtentsAt(J2000, { frame: 'mean' }).boundaries[19].extentDeg;
  const c = mansionExtentsAt(J2100, { frame: 'mean' }).boundaries[19].extentDeg;
  check(
    'F 历元生效：觜宿宿度 1900 > J2000 > 2100，且两百年差 > 0.2 度',
    a > b && b > c && a - c > 0.2,
    '1900=' + a.toFixed(6) + ' J2000=' + b.toFixed(6) + ' 2100=' + c.toFixed(6),
  );
}

// G. 太阳 2026 春分落在室宿
{
  const p = sunMansion(EQUINOX_2026, { frame: 'true' });
  const raOk = Math.abs(p.bodyRaDeg) < 0.01 || Math.abs(p.bodyRaDeg - 360) < 0.01;
  check(
    'G 太阳 2026 春分：视赤经≈0 且落在室宿，入宿度 13–14 度',
    raOk && p.mansion.name === '室' && p.offsetDeg > 13 && p.offsetDeg < 14,
    '赤经 ' + p.bodyRaDeg.toFixed(6) + ' 宿 ' + p.mansion.name + ' 入宿度 ' + p.offsetDeg.toFixed(6),
  );
}

// H. 月球黄纬不忽略
{
  const p = moonMansion(EQUINOX_2026, { frame: 'true' });
  const mp = moonApparent(EQUINOX_2026);
  const eps = trueObliquity(EQUINOX_2026) / DEG;
  const withLat = eclipticToEquatorialDeg(mp.lon / DEG, mp.lat / DEG, eps);
  const noLat = eclipticToEquatorialDeg(mp.lon / DEG, 0, eps);
  const engineMatches = Math.abs(withLat.raDeg - p.bodyRaDeg) < 1e-9;
  const latMatters = Math.abs(withLat.raDeg - noLat.raDeg) > 1;
  check(
    'H 月球黄纬不忽略：引擎与含黄纬换算一致，且黄纬对赤经的影响 > 1 度',
    engineMatches && latMatters,
    '黄纬 ' + (mp.lat / DEG).toFixed(4) + '°，赤经差 ' + ((withLat.raDeg - noLat.raDeg) * 3600).toFixed(1) + '″',
  );
}

// I. 宿度冻结快照（防数据被无意改动）
if (process.argv.includes('--write-snapshot')) {
  const snap = {
    note: 'J2000 平赤道口径下的 28 宿宿度（今度，度）。由 scripts/gate-mansions.mjs --write-snapshot 生成。',
    epochJde: J2000,
    frame: 'mean',
    extentsDeg: mansionExtentsAt(J2000, { frame: 'mean' }).boundaries.map((b) => Number(b.extentDeg.toFixed(9))),
  };
  writeFileSync(SNAPSHOT, JSON.stringify(snap, null, 2) + '\n');
  console.log('已写入 ' + SNAPSHOT);
} else if (existsSync(SNAPSHOT)) {
  const snap = JSON.parse(readFileSync(SNAPSHOT, 'utf8'));
  const cur = mansionExtentsAt(J2000, { frame: 'mean' }).boundaries.map((b) => b.extentDeg);
  let maxDiff = 0;
  for (let i = 0; i < 28; i++) maxDiff = Math.max(maxDiff, Math.abs(cur[i] - snap.extentsDeg[i]));
  check(
    'I 宿度冻结快照一致（差 < 1e-8 度）',
    maxDiff < 1e-8,
    '最大差 ' + maxDiff.toExponential(3) + ' 度；快照文件 ' + SNAPSHOT,
  );
} else {
  check('I 宿度冻结快照存在', false, '缺少 ' + SNAPSHOT + '，请先跑 --write-snapshot');
}

// ---- 输出 ----
for (const r of rows) {
  console.log((r.pass ? '  PASS  ' : '  FAIL  ') + r.name);
  console.log('        ' + r.detail);
}
console.log('');
console.log('门禁 ' + rows.filter((r) => r.pass).length + '/' + rows.length + ' 通过');
if (failures.length > 0) {
  console.log('');
  for (const f of failures) console.log('未通过：' + f);
  process.exit(1);
}
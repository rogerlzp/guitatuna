// 诊断：把 Stellarium 中国星官表（GPL-2.0，仅核对不落盘）的三列
//   RA of Determinative Star / Equatorial Mansion Degrees 1（今度 HMS）/ Degrees 2（古度 365.25）
// 与本仓库由 Hipparcos 自行算出的今度做三向对拍。
// 用法：node scripts/diag-mansions-stl.mjs /tmp/mansions-work/stl_cn_desc.md
import { readFileSync } from 'node:fs';

const mdPath = process.argv[2];
if (!mdPath) throw new Error('用法：node scripts/diag-mansions-stl.mjs <stl_cn_desc.md>');
const md = readFileSync(mdPath, 'utf8');

const strip = (s) => s.replace(/<notr>/g, '').replace(/<\/notr>/g, '').trim();
const cells = (line) => line.split('|').map(strip);

// 抽取四组表格行
// 只取「The List of The Twenty-Eight Mansions (J2000)」到 note 1 之间的行，
// 避免把文件里另一张四象汇总表（同为 |Chinese Name| 开头）算进来。
const all = md.split('\n');
const start = all.findIndex((l) => l.includes('The List of The Twenty-Eight Mansions (J2000)'));
const end = all.findIndex((l) => l.startsWith('note 1:'));
if (start < 0 || end < 0 || end <= start) throw new Error('未定位到二十八宿表区间');
const lines = all.slice(start, end);
const pick = (label) => lines.filter((l) => l.startsWith('|' + label + '|')).map(cells);
const raRows = pick('RA of Determinative Star');
const d1Rows = pick('Equatorial Mansion Degrees 1');
const d2Rows = pick('Equatorial Mansion Degrees 2');
const nameRows = pick('Chinese Name');
if (raRows.length !== 4 || d1Rows.length !== 4 || d2Rows.length !== 4 || nameRows.length !== 4) {
  throw new Error('表格行数不符：' + [raRows.length, d1Rows.length, d2Rows.length, nameRows.length].join('/'));
}

// split('|') 后：下标 0 为空串，1 为行标签，2 为四象名，3..9 为 7 宿
const stl = [];
for (let g = 0; g < 4; g++) {
  for (let k = 3; k <= 9; k++) {
    stl.push({
      name: nameRows[g][k],
      raHms: raRows[g][k],
      d1: d1Rows[g][k],
      d2: parseFloat(d2Rows[g][k]),
    });
  }
}
if (stl.length !== 28) throw new Error('应抽出 28 宿，实际 ' + stl.length);

// HMS -> 秒。Stellarium 表里有笔误（室宿写作 "1h08s29s"，觜宿写作 "5h35m8.3s"），
// 所以按**位置**取分量：有 3 个分量时第 1 个当小时，有 2 个分量时第 1 个当分。
function hmsToSec(s) {
  const parts = [...s.matchAll(/(\d+(?:\.\d+)?)\s*([hms])/g)];
  if (parts.length < 2 || parts.length > 3) throw new Error('无法解析 HMS：' + s);
  const v = parts.map((p) => Number(p[1]));
  if (parts.length === 3) return v[0] * 3600 + v[1] * 60 + v[2];
  return v[0] * 60 + v[1];
}

// 本仓库数据
const fix = JSON.parse(readFileSync('test/fixtures/mansions-28.json', 'utf8'));
const ours = fix.mansions;
const DU = 365.25 / 360;

const rows = [];
for (let i = 0; i < 28; i++) {
  const a = ours[i].determinativeStar.raJ2000Deg;
  const b = ours[(i + 1) % 28].determinativeStar.raJ2000Deg;
  let ourDeg = (b - a) % 360;
  if (ourDeg < 0) ourDeg += 360;
  const ourRaSec = a / 15 * 3600;
  const stlRaSec = hmsToSec(stl[i].raHms);
  const stlD1Sec = hmsToSec(stl[i].d1);
  const stlD1Deg = stlD1Sec / 3600 * 15;
  // Stellarium 自身一致性：它自己的今度换算成古度，应等于它自己的古度列
  const stlSelfDu = stlD1Deg * DU;
  rows.push({
    i: ours[i].index,
    name: ours[i].name,
    stlName: stl[i].name,
    raDiffSec: +(stlRaSec - ourRaSec).toFixed(2),
    ourDeg: +ourDeg.toFixed(6),
    stlD1Deg: +stlD1Deg.toFixed(6),
    degDiffArcsec: +((ourDeg - stlD1Deg) * 3600).toFixed(1),
    ourDu: +(ourDeg * DU).toFixed(4),
    stlD2: stl[i].d2,
    duDiff: +(ourDeg * DU - stl[i].d2).toFixed(4),
    stlSelfDu: +stlSelfDu.toFixed(4),
    stlSelfDiff: +(stlSelfDu - stl[i].d2).toFixed(4),
    stlRawD1: stl[i].d1,
  });
}

// Stellarium 自身一致性：它自己的距星赤经表推出的今度 vs 它自己公布的今度列。
// 这一项与本仓库数据无关，纯粹检查源表是否自相矛盾。
for (let i = 0; i < 28; i++) {
  const a = hmsToSec(stl[i].raHms);
  const b = hmsToSec(stl[(i + 1) % 28].raHms);
  let d = b - a;
  if (d < 0) d += 86400;
  rows[i].stlRaDerivedSec = +d.toFixed(2);
  rows[i].stlD1Sec = +hmsToSec(stl[i].d1).toFixed(2);
  rows[i].stlInternalSec = +(d - hmsToSec(stl[i].d1)).toFixed(2);
  rows[i].ourRaSec = +(ours[i].determinativeStar.raJ2000Deg / 15 * 3600).toFixed(2);
}
const maxAbs = (k, f) => Math.max(...rows.filter(f).map((r) => Math.abs(r[k])));
const bad = rows.filter((r) => Math.abs(r.stlInternalSec) > 1.5);
console.log('--- Stellarium 源表自洽性（今度列 vs 它自己的距星赤经表）---');
for (const r of bad) {
  console.log('  ' + r.name + '（' + r.i + '）：源表赤经推出 ' + r.stlRaDerivedSec + 's，公布今度 ' + r.stlD1Sec + 's，源表自相矛盾 ' + r.stlInternalSec + 's（' + (r.stlInternalSec * 15).toFixed(1) + '″）');
}
console.log('  源表自相矛盾超过 1.5s 的宿数：' + bad.length + ' / 28');
console.log('  我方距星赤经 vs 源表距星赤经，最大差 ' + maxAbs('raDiffSec', () => true) + 's（' + (maxAbs('raDiffSec', () => true) * 15).toFixed(1) + '″）');
console.log('');

const worst = rows.slice().sort((x, y) => Math.abs(y.degDiffArcsec) - Math.abs(x.degDiffArcsec));

console.log('宿  我方今度      STL今度      差(角秒)  我方古度  STL古度  差     STL自洽差  STL原值');
for (const r of rows) {
  console.log(
    String(r.i).padStart(2) + ' ' + r.name + ' ' +
    r.ourDeg.toFixed(6).padStart(10) + ' ' +
    r.stlD1Deg.toFixed(6).padStart(10) + ' ' +
    r.degDiffArcsec.toFixed(1).padStart(8) + ' ' +
    r.ourDu.toFixed(4).padStart(8) + ' ' +
    r.stlD2.toFixed(2).padStart(7) + ' ' +
    r.duDiff.toFixed(4).padStart(7) + ' ' +
    r.stlSelfDiff.toFixed(4).padStart(8) + '   ' + r.stlRawD1
  );
}
console.log('');
console.log('距星赤经最大差（秒时）: ' + maxAbs('raDiffSec', () => true));
console.log('今度最大差（角秒，排除觜）: ' + maxAbs('degDiffArcsec', (r) => r.i !== 20));
console.log('今度最大差（角秒，全部）:   ' + maxAbs('degDiffArcsec', () => true));
console.log('古度最大差（排除觜）:       ' + maxAbs('duDiff', (r) => r.i !== 20));
console.log('古度最大差（全部）:         ' + maxAbs('duDiff', () => true));
console.log('STL 自身今度/古度不自洽最大: ' + maxAbs('stlSelfDiff', () => true));
console.log('');
console.log('今度差最大的 3 宿：' + worst.slice(0, 3).map((r) => r.name + ' ' + r.degDiffArcsec + '″').join(' / '));
console.log('STL 自身最不自洽的 3 宿：' + rows.slice().sort((x, y) => Math.abs(y.stlSelfDiff) - Math.abs(x.stlSelfDiff)).slice(0, 3).map((r) => r.name + ' ' + r.stlSelfDiff).join(' / '));
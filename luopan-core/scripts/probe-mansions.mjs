import { J2000, jdUtcToJde, utcMsToJd } from '../src/astro/time.ts';
import { MANSIONS, mansionExtentsAt, mansionOfRa, sunMansion, moonMansion } from '../src/astro/mansions.ts';
import { moonApparent } from '../src/astro/moon.ts';
import { eclipticToEquatorialDeg } from '../src/astro/precession.ts';
import { trueObliquity } from '../src/astro/nutation.ts';

const DEG = Math.PI / 180;
const e2000 = mansionExtentsAt(J2000, { frame: 'mean' });
console.log('J2000 mean 合计 = ' + e2000.totalDeg.toFixed(12));
console.log('J2000 mean 与数据文件 modernExtentDeg 最大差 = ' +
  Math.max(...e2000.boundaries.map((b, i) => Math.abs(b.extentDeg - MANSIONS[i].modernExtentDeg))).toExponential(3));

const e1900 = mansionExtentsAt(2415020.0, { frame: 'mean' });
const e2100 = mansionExtentsAt(2488070.0, { frame: 'mean' });
console.log('觜宿宿度：1900=' + e1900.boundaries[19].extentDeg.toFixed(6) +
  ' J2000=' + e2000.boundaries[19].extentDeg.toFixed(6) +
  ' 2100=' + e2100.boundaries[19].extentDeg.toFixed(6));
console.log('角宿一赤经：1900=' + e1900.boundaries[0].raDeg.toFixed(6) +
  ' J2000=' + e2000.boundaries[0].raDeg.toFixed(6) +
  ' 2100=' + e2100.boundaries[0].raDeg.toFixed(6));

// 固定数值赤经（J2000 下觜宿一的赤经），看不同历元归属是否改变
const fixedRa = MANSIONS[19].star.raJ2000Deg;
for (const [label, jde] of [['1900', 2415020.0], ['J2000', J2000], ['2100', 2488070.0]]) {
  const p = mansionOfRa(fixedRa, jde, { frame: 'mean' });
  console.log('固定 RA ' + fixedRa.toFixed(6) + ' @' + label + ' -> ' + p.mansion.name +
    ' 入宿度 ' + p.offsetDeg.toFixed(6) + ' 歧义=' + p.ambiguous + ' 备选=' + (p.alternative ? p.alternative.name : '-'));
}

// 歧义阈值
const b = e2000.boundaries[19];
for (const [label, ra] of [['起点+5角秒', b.raDeg + 5 / 3600], ['中点', b.raDeg + b.extentDeg / 2], ['终点-5角秒', b.raDeg + b.extentDeg - 5 / 3600]]) {
  const p = mansionOfRa(ra, J2000, { frame: 'mean' });
  console.log(label + ' -> ' + p.mansion.name + ' 距界 ' + p.nearestBoundaryArcsec.toFixed(2) + '″ 歧义=' + p.ambiguous + ' 备选=' + (p.alternative ? p.alternative.name : '-'));
}

// 太阳：2026 春分
const eq2026 = jdUtcToJde(utcMsToJd(Date.UTC(2026, 2, 20, 14, 46, 0)));
const sm = sunMansion(eq2026.jde, { frame: 'true' });
console.log('太阳 @jde ' + eq2026.jde.toFixed(4) + ' 赤经 ' + sm.bodyRaDeg.toFixed(6) + ' -> ' + sm.mansion.name + ' 入宿度 ' + sm.offsetDeg.toFixed(6));
const smMean = sunMansion(eq2026.jde, { frame: 'mean' });
console.log('  mean 口径赤经 ' + smMean.bodyRaDeg.toFixed(6) + '，与 true 差 ' + ((sm.bodyRaDeg - smMean.bodyRaDeg) * 3600).toFixed(2) + '″');

// 月球：黄纬是否被忽略
const mm = moonMansion(eq2026.jde, { frame: 'true' });
const mp = moonApparent(eq2026.jde);
const eps = trueObliquity(eq2026.jde) / DEG;
const withLat = eclipticToEquatorialDeg(mp.lon / DEG, mp.lat / DEG, eps);
const noLat = eclipticToEquatorialDeg(mp.lon / DEG, 0, eps);
console.log('月球赤经 ' + mm.bodyRaDeg.toFixed(6) + ' -> ' + mm.mansion.name + ' 入宿度 ' + mm.offsetDeg.toFixed(6));
console.log('  黄纬 ' + (mp.lat / DEG).toFixed(4) + '°；含黄纬赤经 ' + withLat.raDeg.toFixed(6) + '；忽略黄纬赤经 ' + noLat.raDeg.toFixed(6) +
  '；差 ' + ((withLat.raDeg - noLat.raDeg) * 3600).toFixed(1) + '″');

// 古度表
const tbl = MANSIONS.map((m) => m.ancientExtentDu);
const withTbl = mansionExtentsAt(J2000, { frame: 'mean', ancientTable: tbl, ancientTableNote: '自换算值充作示例' });
console.log('古度表：provenance=' + withTbl.conventions.ancientProvenance + ' 累积偏差=' + withTbl.conventions.ancientBoundaryMismatchDeg);
const def = mansionExtentsAt(J2000, { frame: 'mean' });
console.log('默认古度合计 = ' + def.boundaries.reduce((s, x) => s + x.extentDu, 0).toFixed(9));
// 由 test/fixtures/mansions-28.json 生成引擎内置的二十八宿数据文件。
//
// 只写入可商用的字段：
//   距星对应关系  d3-celestial（BSD-3-Clause，需保留版权声明）
//   星表坐标      Hipparcos（ESA 1997，自由使用需署名）
//   交叉核对值    BSC5（公有领域）
//
// 宿度由本脚本从距星 J2000 赤经差自行计算，**不复制** fixture 里的 ancientExtentDu
//（该列源自 Stellarium GPL-2.0，不随闭源 App 分发，也不作为本仓库门禁基准）。
//
// 用法：node scripts/gen-mansions.mjs
import { readFileSync, writeFileSync, mkdirSync } from 'node:fs';

const src = JSON.parse(readFileSync('test/fixtures/mansions-28.json', 'utf8'));
const m = src.mansions;
if (m.length !== 28) throw new Error('期望 28 宿，实际 ' + m.length);

// ---- 1. 结构不变量 ----
for (let i = 0; i < 28; i++) {
  if (m[i].index !== i + 1) throw new Error('index 序列错误，位置 ' + i + ' 为 ' + m[i].index);
}
const hips = m.map((x) => x.determinativeStar.hip);
if (new Set(hips).size !== 28) throw new Error('距星 HIP 号有重复');
if (hips.some((h) => typeof h !== 'number')) throw new Error('存在缺失 HIP 号的距星');

// ---- 2. 自行约定自证：pmRAmasPerYear 是 μα*（Hipparcos 惯例）还是 μα？ ----
// fixture 声明 raJ2000Deg 是把 Hipparcos 历元 1991.25 位置沿切平面按自行推到 2000.0 得到的。
// 这里用两种约定各推一遍，看哪种能复现 raJ2000Deg。
const DT_YEARS = 2000.0 - 1991.25;
const MAS_TO_DEG = 1 / 3600000;
const DEG = Math.PI / 180;
let maxResStar = 0;
let maxResNoCos = 0;
for (const x of m) {
  const s = x.determinativeStar;
  const decRad = s.hipparcosIcrsEpoch1991_25DecDeg * DEG;
  const cosDec = Math.cos(decRad);
  const raStar = s.hipparcosIcrsEpoch1991_25RaDeg + (s.pmRAmasPerYear / cosDec) * DT_YEARS * MAS_TO_DEG;
  const raPlain = s.hipparcosIcrsEpoch1991_25RaDeg + s.pmRAmasPerYear * DT_YEARS * MAS_TO_DEG;
  maxResStar = Math.max(maxResStar, Math.abs(raStar - s.raJ2000Deg) * 3600);
  maxResNoCos = Math.max(maxResNoCos, Math.abs(raPlain - s.raJ2000Deg) * 3600);
}
const pmConvention = maxResStar <= maxResNoCos ? 'mu-alpha-star' : 'mu-alpha';
console.log('自行约定自证：按 μα* 复现最大残差 ' + maxResStar.toFixed(4) + '″；按 μα 复现最大残差 ' + maxResNoCos.toFixed(4) + '″ → 判定 ' + pmConvention);
if (pmConvention !== 'mu-alpha-star') {
  throw new Error('fixture 的 pmRAmasPerYear 不是 Hipparcos 的 μα* 约定，生成器中止（需先修正数据或改生成器）');
}

// ---- 3. 今度：相邻距星 J2000 赤经差（东行，轸 -> 角回绕）----
const extents = [];
for (let i = 0; i < 28; i++) {
  const a = m[i].determinativeStar.raJ2000Deg;
  const b = m[(i + 1) % 28].determinativeStar.raJ2000Deg;
  let d = (b - a) % 360;
  if (d < 0) d += 360;
  if (!(d > 0)) throw new Error('第 ' + (i + 1) + ' 宿今度非正：' + d);
  extents.push(d);
}
const total = extents.reduce((x, y) => x + y, 0);
if (Math.abs(total - 360) > 1e-6) throw new Error('今度合计应为 360，实际 ' + total);

// ---- 4. 公有领域交叉核对：BSC5 公布的 J2000 位置 ----
let maxBsc5Ra = 0;
let maxBsc5Dec = 0;
for (const x of m) {
  const s = x.determinativeStar;
  if (typeof s.bsc5PublishedRaJ2000Deg !== 'number') throw new Error('缺 BSC5 赤经：' + x.name);
  maxBsc5Ra = Math.max(maxBsc5Ra, Math.abs(s.bsc5PublishedRaJ2000Deg - s.raJ2000Deg) * 3600);
  maxBsc5Dec = Math.max(maxBsc5Dec, Math.abs(s.bsc5PublishedDecJ2000Deg - s.decJ2000Deg) * 3600);
}
// BSC5 的赤经只给到 0.1s 时（1.5″），赤纬只给到 1″，所以这是量级核对而非精度核对。
console.log('BSC5 交叉核对：赤经最大差 ' + maxBsc5Ra.toFixed(3) + '″，赤纬最大差 ' + maxBsc5Dec.toFixed(3) + '″');
if (maxBsc5Ra > 3 || maxBsc5Dec > 3) throw new Error('与 BSC5 公布位置差超过 3″，核对失败');

// ---- 5. 古度（365.25 度制）= 今度 × 365.25/360，由本引擎换算 ----
const DU = 365.25 / 360;

console.log('今度合计 ' + total.toFixed(9) + ' 度');

// ---- 6. 写文件 ----
const L = [];
L.push('/**');
L.push(' * 二十八宿距星表（生成物，勿手改）。');
L.push(' *');
L.push(' * 生成脚本：scripts/gen-mansions.mjs；数据来源与许可见 docs/mansions-28-sources.md。');
L.push(' *');
L.push(' * 许可（可商用）：');
L.push(' *   距星对应关系：d3-celestial（BSD-3-Clause，Copyright (c) 2015 Olaf Frohn）');
L.push(' *   星表坐标：VizieR I/239/hip_main Hipparcos（ESA 1997，自由使用需署名）');
L.push(' *   交叉核对：VizieR V/50 Bright Star Catalogue 5th Rev. Ed.（公有领域）');
L.push(' *');
L.push(' * 宿度口径：');
L.push(' *   modernExtentDeg  今度（360 度制），由本脚本从相邻距星 J2000 赤经差计算，**仅对历元 J2000.0 成立**；');
L.push(' *                    其他历元必须用 src/astro/mansions.ts 的 mansionExtentsAt(jde) 重新计算。');
L.push(' *   ancientExtentDu  古度（365.25 度制）= modernExtentDeg × 365.25/360，');
L.push(' *                    这是**现代换算**，不是汉《太初历》或《仪象考成》的原始宿度表；');
L.push(' *                    原始古度表未获取，需调用方自行提供，见 src/astro/mansions.ts。');
L.push(' */');
L.push('');
L.push('export interface MansionStar {');
L.push('  /** 拜耳/佛兰斯蒂德名 */');
L.push('  readonly bayer: string;');
L.push('  /** 中文星官名（宿一） */');
L.push('  readonly chineseName: string;');
L.push('  /** 耶鲁亮星表 HR 号 */');
L.push('  readonly hr: number;');
L.push('  /** Hipparcos 号 */');
L.push('  readonly hip: number;');
L.push('  /** J2000 赤经（度，ICRS，历元 2000.0） */');
L.push('  readonly raJ2000Deg: number;');
L.push('  /** J2000 赤纬（度） */');
L.push('  readonly decJ2000Deg: number;');
L.push('  /** 赤经自行 μα*（毫角秒/年，Hipparcos 约定，已含 cos δ） */');
L.push('  readonly pmRaMasPerYear: number;');
L.push('  /** 赤纬自行 μδ（毫角秒/年） */');
L.push('  readonly pmDecMasPerYear: number;');
L.push('  /** 视星等 V（BSC5） */');
L.push('  readonly vmag: number | null;');
L.push('}');
L.push('');
L.push('export interface MansionDatum {');
L.push('  /** 序号 1..28，角宿为 1 */');
L.push('  readonly index: number;');
L.push('  readonly name: string;');
L.push('  readonly pinyin: string;');
L.push('  readonly star: MansionStar;');
L.push('  /** 今度（360 度制，**仅历元 J2000.0**）：到下一宿距星的赤经差 */');
L.push('  readonly modernExtentDeg: number;');
L.push('  /** 古度（365.25 度制）：由今度换算，非古代原表 */');
L.push('  readonly ancientExtentDu: number;');
L.push('}');
L.push('');
L.push('export const MANSIONS_DATA: readonly MansionDatum[] = [');
for (let i = 0; i < 28; i++) {
  const x = m[i];
  const s = x.determinativeStar;
  L.push('  {');
  L.push('    index: ' + x.index + ',');
  L.push('    name: ' + JSON.stringify(x.name) + ',');
  L.push('    pinyin: ' + JSON.stringify(x.pinyin) + ',');
  L.push('    star: {');
  L.push('      bayer: ' + JSON.stringify(s.bayer) + ',');
  L.push('      chineseName: ' + JSON.stringify(s.chineseName) + ',');
  L.push('      hr: ' + s.hr + ',');
  L.push('      hip: ' + s.hip + ',');
  L.push('      raJ2000Deg: ' + s.raJ2000Deg + ',');
  L.push('      decJ2000Deg: ' + s.decJ2000Deg + ',');
  L.push('      pmRaMasPerYear: ' + s.pmRAmasPerYear + ',');
  L.push('      pmDecMasPerYear: ' + s.pmDEmasPerYear + ',');
  L.push('      vmag: ' + (s.vmag ?? 'null') + ',');
  L.push('    },');
  L.push('    modernExtentDeg: ' + extents[i].toFixed(9) + ',');
  L.push('    ancientExtentDu: ' + (extents[i] * DU).toFixed(9) + ',');
  L.push('  },');
}
L.push('];');
L.push('');

mkdirSync('src/astro/data', { recursive: true });
writeFileSync('src/astro/data/mansions-28.ts', L.join('\n'));
console.log('已写入 src/astro/data/mansions-28.ts（28 宿）');
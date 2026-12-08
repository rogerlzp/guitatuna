// ① 测量仪器化 门禁：罗盘 / 真北校正 / 二十四山 / WMM2025 磁偏角。
//
// 外部基准只有一处：NOAA 官方 WMM2025 测试值文件（12 个点，6 个在 100 km 高度）。
// 二十四山与八宫的划分没有外部基准可对拍，因此这里查的是**定义自洽性**：
// 全周无空隙无重叠、每山 15 度、每宫 45 度、边界归属与文档一致、
// 真北校正可逆、极点与极端输入不产生 NaN、合规标注与口径随导出走。
//
// 判定型：任何一项不通过即 process.exit(1)。
//
// 用法：node scripts/gate-compass.mjs
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { dirname, join } from 'node:path';
import { calculateWmm, BLACKOUT_ZONE_NT, CAUTION_ZONE_NT } from '../src/wmm/wmm.ts';
import {
  luopanReading,
  mountainOf,
  palaceOf,
  trueBearingFromMagnetic,
  normalizeBearing,
  DECLINATION_SOURCE,
  MOUNTAIN_CONVENTION,
  TWENTY_FOUR_MOUNTAINS,
  EIGHT_PALACES,
} from '../src/compass/luopan.ts';
import { utcMsToJd, decimalYearFromJd } from '../src/astro/time.ts';
import {
  REQUIRED_DISCLAIMERS,
  canonicalJson,
  validateExport,
  exportCompassReading,
} from '../src/export/index.ts';

const here = dirname(fileURLToPath(import.meta.url));
const fixture = join(here, '..', 'test', 'fixtures', 'WMM2025_TEST_VALUES.txt');

const rows = readFileSync(fixture, 'utf8')
  .split('\n')
  .filter((l) => l.trim() && !l.trim().startsWith('#'))
  .map((l) => {
    const v = l.trim().split(/\s+/).map(Number);
    return {
      date: v[0], alt: v[1], lat: v[2], lon: v[3],
      X: v[4], Y: v[5], Z: v[6], H: v[7], F: v[8], I: v[9], D: v[10], GV: v[11],
    };
  });

const failures = [];
function check(name, pass, detail) {
  console.log((pass ? '  PASS  ' : '  FAIL  ') + name);
  console.log('        ' + detail);
  if (!pass) failures.push(name + '：' + detail);
}

const SHANGHAI = { lat: 31.2304, lon: 121.4737 };
const T2026 = Date.UTC(2026, 0, 1, 12, 0, 0);

// A. 官方 12 点：磁偏角与各分量
{
  let maxD = 0;
  let maxComp = 0;
  let maxI = 0;
  const bad = [];
  for (const r of rows) {
    const res = calculateWmm(r.lat, r.lon, r.alt, r.date);
    const eD = Math.abs(res.declination - r.D);
    const eI = Math.abs(res.inclination - r.I);
    const eC = Math.max(
      Math.abs(res.x - r.X),
      Math.abs(res.y - r.Y),
      Math.abs(res.z - r.Z),
      Math.abs(res.h - r.H),
      Math.abs(res.f - r.F),
    );
    maxD = Math.max(maxD, eD);
    maxI = Math.max(maxI, eI);
    maxComp = Math.max(maxComp, eC);
    if (eD >= 0.01 || eI >= 0.01 || eC >= 0.1) {
      bad.push('lat=' + r.lat + ' lon=' + r.lon + ' alt=' + r.alt + ' eD=' + eD.toFixed(4) + ' eI=' + eI.toFixed(4) + ' eComp=' + eC.toFixed(3));
    }
  }
  check(
    'A 官方 12 点磁偏角与分量',
    rows.length === 12 && bad.length === 0,
    bad.length === 0
      ? rows.length + ' 点全部一致：max|eD|=' + maxD.toFixed(4) + '°，max|eI|=' + maxI.toFixed(4) + '°，max|e分量|=' + maxComp.toFixed(3) + ' nT'
      : bad.join(' | '),
  );
}

// B. 官方网格磁偏角（第 12 列）：|lat| >= 55 才应给出值
{
  const bad = [];
  let maxGV = 0;
  let highLat = 0;
  for (const r of rows) {
    const res = calculateWmm(r.lat, r.lon, r.alt, r.date);
    const expectValue = Math.abs(r.lat) >= 55;
    if (expectValue) {
      highLat += 1;
      if (res.gridVariation === null) {
        bad.push('lat=' + r.lat + ' 应有网格磁偏角但为 null');
      } else {
        const e = Math.abs(res.gridVariation - r.GV);
        maxGV = Math.max(maxGV, e);
        if (e >= 0.01) bad.push('lat=' + r.lat + ' 网格磁偏角 官方=' + r.GV + ' 计算=' + res.gridVariation.toFixed(4));
      }
    } else if (res.gridVariation !== null) {
      bad.push('lat=' + r.lat + ' 不应有网格磁偏角，实际 ' + res.gridVariation);
    }
  }
  check(
    'B 官方网格磁偏角',
    bad.length === 0 && highLat > 0,
    bad.length === 0
      ? highLat + ' 个高纬点一致（max|eGV|=' + maxGV.toFixed(4) + '°），其余点为 null'
      : bad.join(' | '),
  );
}

// C. 符号约定：东偏为正、西偏为负，且官方样本同时含正负
{
  const pos = rows.filter((r) => r.D > 0).length;
  const neg = rows.filter((r) => r.D < 0).length;
  const flipped = rows.filter((r) => {
    const res = calculateWmm(r.lat, r.lon, r.alt, r.date);
    return Math.sign(res.declination) !== Math.sign(r.D);
  });
  check(
    'C 磁偏角符号约定',
    pos > 0 && neg > 0 && flipped.length === 0,
    flipped.length === 0
      ? '官方样本含 ' + pos + ' 个东偏、' + neg + ' 个西偏，符号全部一致'
      : '符号翻转：' + flipped.map((r) => 'lat=' + r.lat + ' lon=' + r.lon).join('、'),
  );
}

// D. 端到端：官方十进制年 -> UTC 时刻 -> luopanReading，磁偏角仍与官方一致
{
  const bad = [];
  let maxYearErr = 0;
  let maxD = 0;
  for (const r of rows) {
    // 反解一个 UTC 时刻，使其 decimalYearFromJd 落在官方十进制年上
    let ms = Date.UTC(Math.floor(r.date), 0, 1) + (r.date - Math.floor(r.date)) * 365.2425 * 86400000;
    for (let i = 0; i < 6; i++) {
      const dy = decimalYearFromJd(utcMsToJd(ms));
      ms += (r.date - dy) * 365.2425 * 86400000;
    }
    const yearErr = Math.abs(decimalYearFromJd(utcMsToJd(ms)) - r.date);
    maxYearErr = Math.max(maxYearErr, yearErr);
    const reading = luopanReading(0, r.lat, r.lon, ms, { altitudeKm: r.alt });
    const eD = Math.abs(reading.declination - r.D);
    maxD = Math.max(maxD, eD);
    const expectedTrue = normalizeBearing(r.D);
    if (eD >= 0.01) bad.push('lat=' + r.lat + ' eD=' + eD.toFixed(4));
    if (Math.abs(reading.trueBearing - expectedTrue) >= 0.01) {
      bad.push('lat=' + r.lat + ' 真北应为 ' + expectedTrue.toFixed(2) + ' 实际 ' + reading.trueBearing.toFixed(2));
    }
    if (Math.abs(reading.correction - reading.declination) > 1e-12) {
      bad.push('lat=' + r.lat + ' correction 与 declination 不一致');
    }
  }
  check(
    'D 端到端真北校正（磁北读数 0）',
    bad.length === 0,
    bad.length === 0
      ? '12 点经 UTC 时刻反解后仍一致：max|年份反解误差|=' + maxYearErr.toExponential(2) + '，max|eD|=' + maxD.toFixed(4) + '°'
      : bad.join(' | '),
  );
}

// E. 真北校正可逆，且结果恒在 [0, 360)
{
  const bad = [];
  const mags = [0, 0.5, 45, 90, 179.9, 180, 269.999, 270, 359.9, 360, 720, -45, -360.5];
  const decls = [0, -6.527, 1.28, 68.78, -51.22, 180, -180];
  // 方位是圆周量：0 与 360 等价，比较必须按圆周距离，否则 359.99999999999994 与 0 会被误判为不等
  const circ = (a, b) => {
    const d = Math.abs(a - b) % 360;
    return Math.min(d, 360 - d);
  };
  for (const mag of mags) {
    for (const d of decls) {
      const t = trueBearingFromMagnetic(mag, d);
      if (!(t >= 0 && t < 360)) bad.push('真北越界 mag=' + mag + ' D=' + d + ' -> ' + t);
      const back = normalizeBearing(t - d);
      if (!(back >= 0 && back < 360)) bad.push('往返结果越界 mag=' + mag + ' D=' + d + ' -> ' + back);
      const expected = normalizeBearing(mag);
      if (circ(back, expected) > 1e-9) {
        bad.push('不可逆 mag=' + mag + ' D=' + d + ' 往返=' + back + ' 期望=' + expected);
      }
    }
  }
  check(
    'E 真北校正可逆且不越界',
    bad.length === 0,
    bad.length === 0 ? mags.length + ' × ' + decls.length + ' 组合往返误差 < 1e-9，结果全部落在 [0, 360)' : bad.slice(0, 5).join(' | '),
  );
}

// F. 二十四山：全周无空隙无重叠，每山恰好 15 度，子山居正北
{
  const bad = [];
  const STEP = 0.01;
  const counts = new Array(24).fill(0);
  for (let i = 0; i < 36000; i++) {
    const b = i * STEP;
    const m = mountainOf(b);
    counts[m.index] += 1;
    const expectedIndex = Math.floor(((b + 7.5) % 360) / 15);
    if (m.index !== expectedIndex) bad.push('方位 ' + b.toFixed(2) + ' 归入 ' + m.name + '，按定义应为序号 ' + expectedIndex);
    if (m.name !== TWENTY_FOUR_MOUNTAINS[m.index]) bad.push('山名与序号不一致：' + m.name + ' / ' + m.index);
    if (m.center !== m.index * 15) bad.push('山中心不是 15 度整数倍：' + m.name);
    if (Math.abs(m.offsetFromCenter) > 7.5) bad.push('偏移越界：' + m.name + ' ' + m.offsetFromCenter);
    const off = normalizeBearing(b - m.center);
    const offSigned = off > 180 ? off - 360 : off;
    if (Math.abs(offSigned - m.offsetFromCenter) > 1e-9) bad.push('偏移与方位不自洽：' + b + ' ' + m.name);
    if (bad.length > 5) break;
  }
  for (let i = 0; i < 24; i++) {
    if (counts[i] !== 1500) bad.push('序号 ' + i + ' 覆盖 ' + counts[i] + ' 个采样点，应为 1500');
  }
  if (TWENTY_FOUR_MOUNTAINS.length !== 24) bad.push('二十四山表长度不是 24');
  if (mountainOf(0).name !== '子') bad.push('子山未居正北');
  if (mountainOf(180).name !== '午') bad.push('午山未居正南');
  for (let i = 0; i < 24; i++) {
    const m = mountainOf(i * 15);
    const next = mountainOf(((i + 1) * 15) % 360);
    if (normalizeBearing(m.end) !== normalizeBearing(next.start)) {
      bad.push('山界不相接：' + m.name + ' 止于 ' + m.end + '，' + next.name + ' 始于 ' + next.start);
    }
  }
  check(
    'F 二十四山划分完备自洽',
    bad.length === 0,
    bad.length === 0
      ? '36000 个采样点每山恰好 1500 个（每山 15°），24 山首尾相接，子山居 0°、午山居 180°'
      : bad.slice(0, 6).join(' | '),
  );
}

// G. 八宫：全周无空隙无重叠，每宫恰好 45 度，坎宫居正北
{
  const bad = [];
  const counts = new Array(8).fill(0);
  for (let i = 0; i < 36000; i++) {
    const b = i * 0.01;
    const p = palaceOf(b);
    counts[p.index] += 1;
    const expectedIndex = Math.floor(((b + 22.5) % 360) / 45);
    if (p.index !== expectedIndex) bad.push('方位 ' + b.toFixed(2) + ' 归入 ' + p.name + ' 宫，按定义应为序号 ' + expectedIndex);
    if (p.name !== EIGHT_PALACES[p.index]) bad.push('宫名与序号不一致：' + p.name);
    if (p.center !== p.index * 45) bad.push('宫中心不是 45 度整数倍：' + p.name);
    if (bad.length > 5) break;
  }
  for (let i = 0; i < 8; i++) {
    if (counts[i] !== 4500) bad.push('序号 ' + i + ' 覆盖 ' + counts[i] + ' 个采样点，应为 4500');
  }
  if (EIGHT_PALACES.length !== 8) bad.push('八宫表长度不是 8');
  if (palaceOf(0).name !== '坎') bad.push('坎宫未居正北');
  if (palaceOf(180).name !== '离') bad.push('离宫未居正南');
  check(
    'G 八宫划分完备自洽',
    bad.length === 0,
    bad.length === 0
      ? '36000 个采样点每宫恰好 4500 个（每宫 45°），坎宫居 0°、离宫居 180°'
      : bad.slice(0, 6).join(' | '),
  );
}

// H. 每宫恰好辖三山（几何不变量）
//
// 注意：这里只固化**几何**事实——每宫范围内恰好有 3 个山中心，且中位山中心等于宫中心。
// 至于「坎宫辖壬子癸、艮宫辖丑艮寅……」这一传统名录对应关系，本次未能打开可核对的
// 一手页面（维基条目被限流，返回错误页），因此**不写进判定**，只在输出里列为待核对项。
{
  const bad = [];
  const detail = [];
  for (let p = 0; p < 8; p++) {
    const center = p * 45;
    const inside = [];
    for (let i = 0; i < 24; i++) {
      const c = i * 15;
      let diff = c - center;
      if (diff > 180) diff -= 360;
      if (diff <= -180) diff += 360;
      if (diff >= -22.5 && diff < 22.5) inside.push({ name: TWENTY_FOUR_MOUNTAINS[i], center: c });
    }
    if (inside.length !== 3) bad.push(EIGHT_PALACES[p] + ' 宫辖 ' + inside.length + ' 山，应为 3');
    const middle = inside.find((m) => m.center === center);
    if (middle === undefined) bad.push(EIGHT_PALACES[p] + ' 宫中心没有山');
    detail.push(EIGHT_PALACES[p] + '宫：' + inside.map((m) => m.name).join(''));
  }
  check(
    'H 每宫恰好辖三山（几何）',
    bad.length === 0,
    bad.length === 0 ? detail.join('；') : bad.join(' | '),
  );
  console.log('        待核对（不作判定）：以上三山名录是否与通行的「坎壬子癸／艮丑艮寅／震甲卯乙／');
  console.log('        巽辰巽巳／离丙午丁／坤未坤申／兑庚酉辛／乾戌乾亥」一致，本次未取得可核对的一手页面。');
}

// I. 边界归属：start 含、end 不含
{
  const bad = [];
  const mountainCases = [
    [7.5, '癸'],
    [22.5, '丑'],
    [352.5, '子'],
    [337.5, '壬'],
    [7.499999, '子'],
    [352.499999, '壬'],
    [337.499999, '亥']
  ];
  for (const [b, expected] of mountainCases) {
    const m = mountainOf(b);
    if (m.name !== expected) bad.push('方位 ' + b + ' 应归 ' + expected + '，实际 ' + m.name);
  }
  const palaceCases = [
    [22.5, '艮'],
    [337.5, '坎'],
    [22.499999, '坎'],
    [337.499999, '乾'],
  ];
  for (const [b, expected] of palaceCases) {
    const p = palaceOf(b);
    if (p.name !== expected) bad.push('方位 ' + b + ' 应归 ' + expected + ' 宫，实际 ' + p.name);
  }
  check(
    'I 边界归属（起含止不含）',
    bad.length === 0,
    bad.length === 0
      ? mountainCases.length + ' 个山界与 ' + palaceCases.length + ' 个宫界样本全部符合「起含止不含」'
      : bad.join(' | '),
  );
}

// J. 极点与极端输入：不得产生 NaN / Infinity，警示标记与阈值自洽
{
  const bad = [];
  const cases = [];
  for (const lat of [-90, -80, -45, 0, 45, 80, 90]) {
    for (const lon of [-180, -120, 0, 120, 180]) {
      for (const alt of [0, 100]) cases.push({ lat, lon, alt });
    }
  }
  let checked = 0;
  for (const c of cases) {
    const res = calculateWmm(c.lat, c.lon, c.alt, 2026.5);
    for (const k of ['x', 'y', 'z', 'h', 'f', 'inclination', 'declination']) {
      if (!Number.isFinite(res[k])) bad.push('lat=' + c.lat + ' lon=' + c.lon + ' alt=' + c.alt + ' ' + k + '=' + res[k]);
    }
    if (res.inBlackoutZone !== (res.h < BLACKOUT_ZONE_NT)) {
      bad.push('blackout 标记与阈值不自洽：H=' + res.h.toFixed(1));
    }
    if (res.inCautionZone !== (res.h >= BLACKOUT_ZONE_NT && res.h < CAUTION_ZONE_NT)) {
      bad.push('caution 标记与阈值不自洽：H=' + res.h.toFixed(1));
    }
    const expectGV = Math.abs(c.lat) >= 55;
    if (expectGV && res.gridVariation === null) bad.push('lat=' + c.lat + ' 应有网格磁偏角');
    if (!expectGV && res.gridVariation !== null) bad.push('lat=' + c.lat + ' 不应有网格磁偏角');
    checked += 1;
    if (bad.length > 5) break;
  }
  check(
    'J 极点与极端输入数值有限',
    bad.length === 0,
    bad.length === 0
      ? checked + ' 组输入（含南北极点、±180° 经线、0/100 km 高度）全部为有限值，警示标记与阈值自洽'
      : bad.slice(0, 6).join(' | '),
  );
}

// K. 合规标注、口径声明与导出信封
{
  const bad = [];
  if (!DECLINATION_SOURCE.includes('NOAA WMM2025')) bad.push('来源未标明 NOAA WMM2025');
  if (!DECLINATION_SOURCE.includes('非 NOAA 官方')) bad.push('未明示非 NOAA 官方数据');
  if (!DECLINATION_SOURCE.includes('不代表 NOAA 认可')) bad.push('未明示无官方背书');
  if (!MOUNTAIN_CONVENTION.includes('15°')) bad.push('分金口径未写明每山 15 度');
  if (!MOUNTAIN_CONVENTION.includes('子山居正北')) bad.push('分金口径未写明子山居正北');

  const reading = luopanReading(45, SHANGHAI.lat, SHANGHAI.lon, T2026);
  const env = exportCompassReading(reading, { containsPersonalData: false, fields: { magneticBearing: 45 } }, T2026);
  const v = validateExport(env);
  if (!v.ok) bad.push('导出信封校验失败：' + v.errors.join('; '));
  for (const key of ['mountainConvention', 'declinationSource', 'declinationSign', 'modelValidRangeStart', 'modelValidRangeEnd', 'withinModelLifespan']) {
    if (!(key in env.conventions)) bad.push('导出缺口径字段 ' + key);
  }
  if (env.conventions.mountainConvention !== MOUNTAIN_CONVENTION) bad.push('导出的分金口径与常量不一致');
  if (env.conventions.declinationSource !== DECLINATION_SOURCE) bad.push('导出的来源声明与常量不一致');
  for (const d of REQUIRED_DISCLAIMERS) {
    if (!env.disclaimers.includes(d)) bad.push('导出缺免责标注：' + d);
  }
  if (!env.provenance.some((p) => p.id === 'noaa-wmm2025')) bad.push('导出缺 noaa-wmm2025 来源条目');
  if (env.deltaT.applicable !== false || !env.deltaT.notApplicableReason) {
    bad.push('罗盘读数不涉及 ΔT，必须显式写明不适用原因');
  }
  check(
    'K 合规标注与口径随导出',
    bad.length === 0,
    bad.length === 0
      ? '来源声明三要素、分金口径、ΔT 不适用原因、免责标注与来源条目全部随信封导出'
      : bad.join(' | '),
  );
}

// L. 导出确定性 + 模型有效期行为
{
  const bad = [];
  const reading = luopanReading(45, SHANGHAI.lat, SHANGHAI.lon, T2026);
  const input = { containsPersonalData: false, fields: { magneticBearing: 45 } };
  const a = canonicalJson(exportCompassReading(reading, input, T2026));
  const b = canonicalJson(exportCompassReading(reading, input, T2026));
  if (a !== b) bad.push('同一输入两次导出不同');

  const outOfRange = Date.UTC(2035, 0, 1);
  let threw = false;
  try {
    luopanReading(0, SHANGHAI.lat, SHANGHAI.lon, outOfRange);
  } catch (e) {
    threw = e instanceof RangeError;
  }
  if (!threw) bad.push('超出 WMM2025 有效期时未抛 RangeError');
  const ext = luopanReading(0, SHANGHAI.lat, SHANGHAI.lon, outOfRange, { allowDateOutsideLifespan: true });
  if (ext.withinModelLifespan !== false) bad.push('外推时未标记 withinModelLifespan=false');
  if (!Number.isFinite(ext.declination)) bad.push('外推结果非有限值');
  if (ext.modelValidRange.start !== 2025.0 || ext.modelValidRange.end !== 2030.0) {
    bad.push('模型有效区间被改动：' + JSON.stringify(ext.modelValidRange));
  }

  // 西偏地区：磁北 0 度的真北必须落在 350~360（回归符号写反）
  const sh = luopanReading(0, SHANGHAI.lat, SHANGHAI.lon, T2026);
  if (!(sh.declination < 0 && sh.trueBearing > 350 && sh.trueBearing < 360)) {
    bad.push('上海西偏回归失败：D=' + sh.declination + ' 真北=' + sh.trueBearing);
  }
  check(
    'L 导出确定性与有效期行为',
    bad.length === 0,
    bad.length === 0
      ? '两次导出逐字节相同（' + a.length + ' 字节）；超有效期默认抛错、显式允许后标记外推；上海西偏符号回归通过'
      : bad.join(' | '),
  );
}

console.log('');
console.log(failures.length === 0 ? '门禁全部通过' : '门禁未通过 ' + failures.length + ' 项');
if (failures.length > 0) {
  for (const f of failures) console.log('未通过：' + f);
  process.exit(1);
}

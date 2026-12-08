import test from 'node:test';
import assert from 'node:assert/strict';
import { trueSolarTime, formatWallClock } from '../src/astro/true-solar-time.ts';
import { equationOfTimeMinutes } from '../src/astro/sun.ts';
import { jdUtcToJde, utcMsToJd } from '../src/astro/time.ts';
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

const SHANGHAI_LAT = 31.2304;
const SHANGHAI_LON = 121.4737;
const BJ = 8 * 3600 * 1000;

// ==========================================================================
// 真太阳时
// ==========================================================================

test('真太阳时：beijing 口径不做任何修正', () => {
  const utcMs = Date.UTC(2026, 5, 15, 4, 30, 0); // 北京时间 12:30
  const r = trueSolarTime(utcMs, SHANGHAI_LON, { timeBase: 'beijing' });
  assert.equal(r.totalCorrectionMinutes, 0);
  assert.equal(r.longitudeCorrectionMinutes, 0);
  assert.equal(r.equationOfTimeMinutes, 0);
  assert.equal(formatWallClock(r.wallClock), '2026-06-15 12:30:00');
});

test('真太阳时：mean-solar 口径只做经度修正', () => {
  const utcMs = Date.UTC(2026, 5, 15, 4, 30, 0);
  const r = trueSolarTime(utcMs, SHANGHAI_LON, { timeBase: 'mean-solar' });
  // (121.4737 - 120) × 4 = 5.8948 分钟
  assert.ok(Math.abs(r.longitudeCorrectionMinutes - 5.8948) < 1e-9);
  assert.equal(r.equationOfTimeMinutes, 0);
  assert.ok(Math.abs(r.totalCorrectionMinutes - 5.8948) < 1e-9);
  assert.equal(formatWallClock(r.wallClock), '2026-06-15 12:35:53');
});

test('真太阳时：true-solar 口径 = 经度修正 + 均时差，且与 sun.ts 一致', () => {
  const utcMs = Date.UTC(2026, 5, 15, 4, 30, 0);
  const r = trueSolarTime(utcMs, SHANGHAI_LON, { timeBase: 'true-solar' });
  const expectedEot = equationOfTimeMinutes(jdUtcToJde(utcMsToJd(utcMs)).jde);
  assert.ok(Math.abs(r.equationOfTimeMinutes - expectedEot) < 1e-9, '均时差应与 sun.ts 一致');
  assert.ok(
    Math.abs(r.totalCorrectionMinutes - (r.longitudeCorrectionMinutes + expectedEot)) < 1e-9,
    '总修正 = 经度修正 + 均时差',
  );
  // 6 月中旬均时差接近 0，故总修正与经度修正相差很小
  assert.ok(Math.abs(expectedEot) < 1, '6 月中旬均时差应接近 0，实际 ' + expectedEot);
});

test('真太阳时：三种口径给出不同墙钟，且修正量都如实记录', () => {
  const utcMs = Date.UTC(2026, 1, 11, 4, 0, 0); // 2 月 11 日，均时差约 -14 分钟
  const results = (['beijing', 'mean-solar', 'true-solar'] as const).map((timeBase) =>
    trueSolarTime(utcMs, SHANGHAI_LON, { timeBase }),
  );
  const clocks = results.map((r) => formatWallClock(r.wallClock));
  assert.equal(new Set(clocks).size, 3, '三种口径应给出三个不同墙钟: ' + clocks.join(' | '));
  // true-solar 比 mean-solar 早约 14 分钟
  const diffMin = results[2].totalCorrectionMinutes - results[1].totalCorrectionMinutes;
  assert.ok(diffMin < -12 && diffMin > -16, '均时差修正 ' + diffMin.toFixed(2) + ' 分钟');
});

test('真太阳时：修正可跨越日界，且日界变化被如实反映', () => {
  // 北京时间 2026-03-20 00:10，乌鲁木齐（东经 87.6）经度修正约 -129.6 分钟，
  // 3 月下旬均时差约 -7.5 分钟，真太阳时应落在前一天 21 时许。
  const utcMs = Date.UTC(2026, 2, 19, 16, 10, 0);
  const bj = trueSolarTime(utcMs, 87.6, { timeBase: 'beijing' });
  const ts = trueSolarTime(utcMs, 87.6, { timeBase: 'true-solar' });
  assert.equal(bj.wallClock.day, 20, '北京时间应为 20 日');
  assert.equal(bj.wallClock.hour, 0);
  assert.equal(ts.wallClock.day, 19, '真太阳时应回退到 19 日，实际 ' + formatWallClock(ts.wallClock));
  assert.equal(ts.wallClock.hour, 21);
  assert.ok(ts.totalCorrectionMinutes < -130, '总修正 ' + ts.totalCorrectionMinutes.toFixed(2));
});

test('真太阳时：经度修正符号——东经大于 120 度为正，小于为负', () => {
  const utcMs = Date.UTC(2026, 5, 15, 4, 0, 0);
  const east = trueSolarTime(utcMs, 121.4737, { timeBase: 'mean-solar' });
  const west = trueSolarTime(utcMs, 87.6, { timeBase: 'mean-solar' });
  assert.ok(east.longitudeCorrectionMinutes > 0);
  assert.ok(west.longitudeCorrectionMinutes < 0);
  // 120 度整经线修正为 0
  const zero = trueSolarTime(utcMs, 120, { timeBase: 'mean-solar' });
  assert.equal(zero.longitudeCorrectionMinutes, 0);
});

// ==========================================================================
// 罗盘：真北校正
// ==========================================================================

test('罗盘：上海为西偏，磁北 0 度对应的真北方位落在 353~354 度（符号回归）', () => {
  // 取 2026 年初，磁偏角接近 WMM 测试用的 2026.0 历元
  const utcMs = Date.UTC(2026, 0, 1, 12, 0, 0);
  const r = luopanReading(0, SHANGHAI_LAT, SHANGHAI_LON, utcMs);
  assert.ok(r.declination < 0, '上海磁偏角应为负（西偏），实际 ' + r.declination);
  assert.ok(
    r.declination > -7 && r.declination < -6,
    '上海 2026 年磁偏角应在 -6 ~ -7 度之间，实际 ' + r.declination,
  );
  // 关键回归：若符号写反，真北会变成约 6.5 度而不是 353.5 度
  assert.ok(
    Math.abs(r.trueBearing - (360 + r.declination)) < 1e-9,
    '真北应为 360 + 磁偏角，实际 ' + r.trueBearing,
  );
  assert.ok(r.trueBearing > 353 && r.trueBearing < 354, '真北方位 ' + r.trueBearing);
  // 校正量 = 真北 - 磁北 = 磁偏角
  assert.ok(Math.abs(r.correction - r.declination) < 1e-12);
  assert.equal(r.withinModelLifespan, true);
});

test('罗盘：东偏点真北 = 磁北 + 磁偏角（用 NOAA 官方测试点 80N 0E，D=+1.28）', () => {
  // 2025.0 年、纬度 80、经度 0、高度 0 km，NOAA 官方测试值 D = +1.28 度
  const utcMs = Date.UTC(2025, 0, 1, 12, 0, 0);
  const r = luopanReading(0, 80, 0, utcMs);
  assert.ok(r.declination > 0, '该点磁偏角应为正（东偏），实际 ' + r.declination);
  assert.ok(Math.abs(r.declination - 1.28) < 0.01, '磁偏角 ' + r.declination);
  assert.ok(Math.abs(r.trueBearing - 1.28) < 0.01, '真北方位 ' + r.trueBearing);
});

test('罗盘：真北校正可组合，磁北读数任意时结果仍在 [0,360)', () => {
  for (const mag of [0, 90, 180, 270, 359.9, 360, 720, -45]) {
    const t = trueBearingFromMagnetic(mag, -6.527);
    assert.ok(t >= 0 && t < 360, '磁北 ' + mag + ' -> 真北 ' + t);
    const expected = normalizeBearing(mag - 6.527);
    assert.ok(Math.abs(t - expected) < 1e-9);
  }
});

test('罗盘：normalizeBearing 处理负值与超界值', () => {
  assert.equal(normalizeBearing(0), 0);
  assert.equal(normalizeBearing(360), 0);
  assert.equal(normalizeBearing(-90), 270);
  assert.equal(normalizeBearing(450), 90);
  assert.equal(normalizeBearing(-0.0001 + 360), 359.9999);
});

test('罗盘：normalizeBearing 对极小负值仍落在 [0, 360)（浮点舍入回归）', () => {
  // -1e-17 % 360 = -1e-17，加 360 后因浮点舍入恰好等于 360，会破坏 [0, 360) 约定。
  // 该缺陷由 scripts/gate-compass.mjs 的 E 项（真北校正可逆性对拍）发现。
  for (const v of [-1e-17, -1e-15, -Number.MIN_VALUE, -1e-300]) {
    const b = normalizeBearing(v);
    assert.ok(b >= 0 && b < 360, '输入 ' + v + ' 得到 ' + b + '，越出 [0, 360)');
    assert.equal(b, 0);
  }
  // 真北校正的往返在圆周意义下必须可逆（含跨 0/360 的情形）
  for (const mag of [0, 360, 720, -45]) {
    for (const d of [1.28, 68.78, -6.527]) {
      const t = trueBearingFromMagnetic(mag, d);
      assert.ok(t >= 0 && t < 360, '真北越界 ' + t);
      const back = normalizeBearing(t - d);
      assert.ok(back >= 0 && back < 360, '往返越界 ' + back);
      const diff = Math.abs(back - normalizeBearing(mag));
      assert.ok(Math.min(diff, 360 - diff) < 1e-9, '往返不可逆 mag=' + mag + ' D=' + d);
    }
  }
});

// ==========================================================================
// 罗盘：二十四山与八卦
// ==========================================================================

test('二十四山：边界与中心正确（子山居正北，每山 15 度）', () => {
  assert.equal(TWENTY_FOUR_MOUNTAINS.length, 24);
  const cases: Array<[number, string]> = [
    [0, '子'], [7.4, '子'], [7.6, '癸'], [15, '癸'],
    [22.4, '癸'], [22.6, '丑'], [30, '丑'], [45, '艮'],
    [90, '卯'], [135, '巽'], [180, '午'], [225, '坤'],
    [270, '酉'], [315, '乾'], [330, '亥'], [345, '壬'],
    [352.4, '壬'], [352.6, '子'], [359.9, '子'],
  ];
  for (const [bearing, expected] of cases) {
    const m = mountainOf(bearing);
    assert.equal(m.name, expected, '方位 ' + bearing + ' 应为 ' + expected + '，实际 ' + m.name);
    assert.ok(m.offsetFromCenter >= -7.5 && m.offsetFromCenter < 7.5, '偏移 ' + m.offsetFromCenter);
  }
});

test('二十四山：中心方位与起止边界自洽', () => {
  for (let i = 0; i < 24; i++) {
    const m = mountainOf(i * 15);
    assert.equal(m.index, i);
    assert.equal(m.center, i * 15);
    assert.equal(m.start, normalizeBearing(i * 15 - 7.5));
    assert.equal(m.end, normalizeBearing(i * 15 + 7.5));
    assert.equal(m.offsetFromCenter, 0);
  }
});

test('八卦八宫：坎北、艮东北、震东、巽东南、离南、坤西南、兑西、乾西北', () => {
  assert.equal(EIGHT_PALACES.length, 8);
  const cases: Array<[number, string]> = [
    [0, '坎'], [45, '艮'], [90, '震'], [135, '巽'],
    [180, '离'], [225, '坤'], [270, '兑'], [315, '乾'],
    // 乾宫中心 315°，范围 292.5°~337.5°；其后即坎宫（337.5°~22.5°）
    [22.4, '坎'], [22.6, '艮'], [337.4, '乾'], [337.6, '坎'],
  ];
  for (const [bearing, expected] of cases) {
    assert.equal(palaceOf(bearing).name, expected, '方位 ' + bearing + ' 应在 ' + expected + ' 宫');
  }
});

test('罗盘读数同时给出山与宫，且与单独计算一致', () => {
  const r = luopanReading(30, SHANGHAI_LAT, SHANGHAI_LON, Date.UTC(2026, 5, 15));
  assert.deepEqual(r.mountain, mountainOf(r.trueBearing));
  assert.deepEqual(r.palace, palaceOf(r.trueBearing));
});

// ==========================================================================
// 罗盘：合规与模型有效期
// ==========================================================================

test('罗盘：必须标明磁偏角来源，且明示非 NOAA 官方数据（合规要求）', () => {
  assert.ok(DECLINATION_SOURCE.includes('NOAA WMM2025'), '应标明模型');
  assert.ok(DECLINATION_SOURCE.includes('非 NOAA 官方'), '应明示非官方数据');
  assert.ok(DECLINATION_SOURCE.includes('不代表 NOAA 认可'), '应明示无官方背书');
  const r = luopanReading(0, SHANGHAI_LAT, SHANGHAI_LON, Date.UTC(2026, 5, 15));
  assert.equal(r.declinationSource, DECLINATION_SOURCE);
});

test('罗盘：二十四山分金口径必须显式给出', () => {
  assert.ok(MOUNTAIN_CONVENTION.includes('15°'), '应写明每山 15 度');
  assert.ok(MOUNTAIN_CONVENTION.includes('子山居正北'), '应写明子山居正北');
});

test('罗盘：超出 WMM2025 有效期默认抛错，显式允许后才外推并如实标记', () => {
  const utcMs = Date.UTC(2035, 0, 1);
  assert.throws(() => luopanReading(0, SHANGHAI_LAT, SHANGHAI_LON, utcMs), RangeError);
  const r = luopanReading(0, SHANGHAI_LAT, SHANGHAI_LON, utcMs, { allowDateOutsideLifespan: true });
  assert.equal(r.withinModelLifespan, false, '外推时必须标记为超出有效期');
  assert.equal(r.modelValidRange.start, 2025.0);
  assert.equal(r.modelValidRange.end, 2030.0);
  assert.ok(Number.isFinite(r.declination));
});

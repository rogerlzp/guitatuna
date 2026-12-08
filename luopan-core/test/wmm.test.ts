import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { dirname, join } from 'node:path';
import { calculateWmm } from '../src/wmm/wmm.ts';

const here = dirname(fileURLToPath(import.meta.url));
const fixture = join(here, 'fixtures', 'WMM2025_TEST_VALUES.txt');

interface Row {
  date: number; alt: number; lat: number; lon: number;
  X: number; Y: number; Z: number; H: number; F: number; I: number; D: number;
}

const rows: Row[] = readFileSync(fixture, 'utf8')
  .split('\n')
  .filter((l) => l.trim() && !l.trim().startsWith('#'))
  .map((l) => {
    const v = l.trim().split(/\s+/).map(Number);
    return {
      date: v[0], alt: v[1], lat: v[2], lon: v[3],
      X: v[4], Y: v[5], Z: v[6], H: v[7], F: v[8], I: v[9], D: v[10],
    };
  });

test('官方测试值文件被正确解析', () => {
  assert.equal(rows.length, 12);
});

test('WMM2025 磁偏角与官方 12 点测试值一致（容差 0.01 度）', () => {
  let maxErr = 0;
  for (const r of rows) {
    const res = calculateWmm(r.lat, r.lon, r.alt, r.date);
    const err = Math.abs(res.declination - r.D);
    if (err > maxErr) maxErr = err;
    assert.ok(
      err < 0.01,
      'D 不一致 lat=' + r.lat + ' lon=' + r.lon + ' alt=' + r.alt +
        ' 官方=' + r.D + ' 计算=' + res.declination.toFixed(4),
    );
  }
  assert.ok(maxErr < 0.01, '最大误差 ' + maxErr);
});

test('WMM2025 各磁场分量与官方测试值一致（容差 0.1 nT）', () => {
  for (const r of rows) {
    const res = calculateWmm(r.lat, r.lon, r.alt, r.date);
    assert.ok(Math.abs(res.x - r.X) < 0.1, 'X ' + res.x + ' vs ' + r.X);
    assert.ok(Math.abs(res.y - r.Y) < 0.1, 'Y ' + res.y + ' vs ' + r.Y);
    assert.ok(Math.abs(res.z - r.Z) < 0.1, 'Z ' + res.z + ' vs ' + r.Z);
    assert.ok(Math.abs(res.h - r.H) < 0.1, 'H ' + res.h + ' vs ' + r.H);
    assert.ok(Math.abs(res.f - r.F) < 0.1, 'F ' + res.f + ' vs ' + r.F);
    assert.ok(Math.abs(res.inclination - r.I) < 0.01, 'I ' + res.inclination + ' vs ' + r.I);
  }
});

test('超出有效区间时抛错，显式允许后可外推', () => {
  assert.throws(() => calculateWmm(0, 0, 0, 2031), RangeError);
  const r = calculateWmm(0, 0, 0, 2031, { allowDateOutsideLifespan: true });
  assert.ok(Number.isFinite(r.declination));
});

// 期望值来源：pygeomag 1.1.0（MIT，自带 WMM_2025.COF）的计算结果
//   pygeomag.calculate(glat=31.2304, glon=121.4737, alt=0, time=2026.0)
//   => D = -6.5273, I = 47.3924, H = 33303.93, F = 49195.27
//
// 重要：pygeomag 是本实现的**移植源**，所以这个测试只验证「移植没有走样」，
// **不构成独立验证**。真正的独立门禁是上面两个测试用的 NOAA 官方 12 点测试值
// （其中 6 行高度为 100 km，覆盖了高度单位换算）。
//
// 符号约定：WMM 的 declination 为正表示磁北在真北以东，负表示以西。
// 上海为西偏，故 D 为负值。
test('上海 2026 年磁偏角与移植源 pygeomag 数值一致（西偏约 6.53 度）', () => {
  const r = calculateWmm(31.2304, 121.4737, 0, 2026.0);
  assert.ok(r.declination < 0, '上海应为西偏（负值），实际 D=' + r.declination);
  assert.ok(
    Math.abs(r.declination - -6.5273) < 0.001,
    'D 与 pygeomag 差值超 0.001 度，实际 D=' + r.declination,
  );
  assert.ok(Math.abs(r.inclination - 47.3924) < 0.001, 'I=' + r.inclination);
  assert.ok(Math.abs(r.h - 33303.93) < 0.1, 'H=' + r.h);
  assert.ok(Math.abs(r.f - 49195.27) < 0.1, 'F=' + r.f);
});

test('磁偏角符号约定：东偏为正、西偏为负', () => {
  // 官方测试点中 D 为正与为负的样本都必须原样复现，验证符号未被翻转
  const positive = rows.filter((r) => r.D > 0);
  const negative = rows.filter((r) => r.D < 0);
  assert.ok(positive.length > 0 && negative.length > 0, '官方测试值应同时含正负样本');
  for (const r of rows) {
    const res = calculateWmm(r.lat, r.lon, r.alt, r.date);
    assert.equal(Math.sign(res.declination), Math.sign(r.D), '符号翻转 lat=' + r.lat + ' lon=' + r.lon);
  }
});

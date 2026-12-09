import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';

// 直接消费真实引擎（相对路径导入，绕过 vite 的 '@luopan/core' 别名）与叠加几何库。
const core = await import(path.resolve(import.meta.dirname, '../../luopan-core/src/index.ts'));
const overlayPath = path.resolve(import.meta.dirname, '../src/lib/compassOverlay.ts');
const overlay = await import(overlayPath);

const { luopanReading, normalizeBearing } = core;
const { roseRotationDeg, mapRotationDeg, magneticMeridianDeg, tapeOffsetFraction } = overlay;

/** 两角度的最短夹角（度），0..180 */
function angDist(a, b) {
  let d = normalizeBearing(a - b);
  if (d > 180) d = 360 - d;
  return d;
}

const EPS = 1e-9;

const lats = [22.3, 31.23, 39.9, 45.0, -33.9];
const lons = [114.17, 121.47, 116.4, 120.0, 151.2];
const mags = [0, 45, 123.4, 180, 270, 359.9];
const times = [Date.UTC(2026, 0, 1), Date.UTC(2026, 11, 9), Date.UTC(2027, 5, 15)];

let samples = 0;
for (const lat of lats) {
  for (const lon of lons) {
    for (const mag of mags) {
      for (const t of times) {
        const r = luopanReading(mag, lat, lon, t);
        samples += 1;

        // 1. 玫瑰旋转后，其 0°（真北）标记恰好落到当前真北朝向
        assert.ok(angDist(roseRotationDeg(r.trueBearing) + r.trueBearing, 0) < EPS, `rose + true != 0 @ ${lat},${lon},${mag}`);
        // 2. 玫瑰旋转角 = 真北读数的相反数（逐度一致）
        assert.ok(angDist(roseRotationDeg(r.trueBearing), -r.trueBearing) < EPS, `rose != -true @ ${lat},${lon},${mag}`);
        // 3. 「航向朝上」地图旋转角同样 = -真北
        assert.ok(angDist(mapRotationDeg(r.trueBearing) + r.trueBearing, 0) < EPS, `map + true != 0 @ ${lat},${lon},${mag}`);
        assert.ok(angDist(mapRotationDeg(r.trueBearing), roseRotationDeg(r.trueBearing)) < EPS, `map != rose @ ${lat},${lon},${mag}`);
        // 4. 磁北子午线夹角 = 引擎磁偏角
        assert.equal(magneticMeridianDeg(r.declination), r.declination);
        // 5. 由「真北朝向 − 磁北子午线夹角」重建的磁北读数 = 引擎磁北读数（证明叠加不含独立磁模型）
        assert.ok(
          angDist(r.trueBearing - magneticMeridianDeg(r.declination), r.magneticBearing) < EPS,
          `magnetic reconstruct mismatch @ ${lat},${lon},${mag}`,
        );
        // 6. 罗盘带：目标方位落在中心时横向位置为 0.5
        assert.equal(tapeOffsetFraction(r.trueBearing, r.trueBearing, 120), 0.5);
        // 7. 罗盘带：中心偏正负半跨时落在两端
        assert.ok(Math.abs(tapeOffsetFraction(r.trueBearing + 60, r.trueBearing, 120) - 1) < EPS);
        assert.ok(Math.abs(tapeOffsetFraction(r.trueBearing - 60, r.trueBearing, 120) - 0) < EPS);
      }
    }
  }
}

// 静态自检：叠加库不得自带地磁模型（磁偏角必须来自引擎）
const src = fs.readFileSync(overlayPath, 'utf8');
for (const banned of ['calculateWmm', 'wmm', 'declinationFrom']) {
  assert.ok(!src.includes(banned), `compassOverlay 不应包含地磁算法痕迹：${banned}`);
}

console.log(
  `verify-compass-overlay OK: ${samples} 组（经纬度×磁北读数×时刻）叠加角与 luopanReading 逐度一致，叠加库无独立磁模型。`,
);

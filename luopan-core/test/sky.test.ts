import { test } from 'node:test';
import assert from 'node:assert/strict';
import { sunHorizontal, sunTimes } from '../src/astro/horizontal.ts';
import { solarTermsForYear } from '../src/astro/solar-terms.ts';
import {
  azElToVec,
  vecToAzEl,
  pixelToDir,
  dirToPixel,
  createEmptyMask,
  maskFromPolyline,
  maskFromBoxes,
  boxFromBuilding,
  sampleMask,
  solarTermLocalDate,
  windowDirectSun,
  windowDirectSunWithUncertainty,
  type HorizonMask,
  type PinholeView,
} from '../src/sky/index.ts';

const BJ_LAT = 39.9;
const BJ_LON = 116.4;
const BJ_TZ = 480;

test('相机往返：pixelToDir 再 dirToPixel 误差小于 1e-6 像素，水平朝北中心 el=0, az=0', () => {
  const view: PinholeView = {
    hfovDeg: 70,
    vfovDeg: 52,
    width: 2000,
    height: 1500,
    forward: [0, 1, 0], // 正北 (+Y)
    right: [1, 0, 0],   // 正东 (+X)
    up: [0, 0, 1],      // 天顶 (+Z)
  };

  const centerDir = pixelToDir(view, view.width / 2, view.height / 2);
  const centerAe = vecToAzEl(centerDir);
  assert.ok(Math.abs(centerAe.azDeg) < 1e-9, `中心方位应为 0，实际 ${centerAe.azDeg}`);
  assert.ok(Math.abs(centerAe.elDeg) < 1e-9, `中心仰角应为 0，实际 ${centerAe.elDeg}`);

  const samples: ReadonlyArray<[number, number]> = [
    [0, 0],
    [1999, 0],
    [0, 1499],
    [1999, 1499],
    [432.5, 789.25],
    [1500, 300],
  ];
  for (const [u, v] of samples) {
    const d = pixelToDir(view, u, v);
    const back = dirToPixel(view, d);
    assert.ok(back !== null);
    assert.ok(Math.abs(back.u - u) < 1e-6, `u 往返误差过大: ${back.u} vs ${u}`);
    assert.ok(Math.abs(back.v - v) < 1e-6, `v 往返误差过大: ${back.v} vs ${v}`);
  }

  // 相机背面的向量应返回 null
  assert.equal(dirToPixel(view, azElToVec(180, 0)), null);
});

test('北京 2026-12-22 朝南窗无遮挡：直射总时长与 altitude>0 天文昼长一致（<=2 分钟）', () => {
  const st = sunTimes(2026, 12, 22, BJ_LAT, BJ_LON, {
    altitudeDeg: 0,
    zoneOffsetHours: 8,
  });
  assert.ok(st.dayLengthMinutes !== null);

  const mask = createEmptyMask(0);
  const res = windowDirectSun({
    mask,
    windowNormalAzDeg: 180,
    latDeg: BJ_LAT,
    lonDeg: BJ_LON,
    tzOffsetMinutes: BJ_TZ,
    localDate: { y: 2026, m: 12, d: 22 },
  });

  const diff = Math.abs(res.totalMinutes - st.dayLengthMinutes);
  assert.ok(
    diff <= 2,
    `直射时长 ${res.totalMinutes} 与天文昼长 ${st.dayLengthMinutes} 相差 ${diff} 分钟`,
  );
});

test('前楼遮挡算例：9 层正午前后有直射，8 层在 135-225° 内无直射', () => {
  const st = sunTimes(2026, 12, 22, BJ_LAT, BJ_LON, {
    altitudeDeg: 0,
    zoneOffsetHours: 8,
  });
  assert.ok(st.solarNoonUtcMs !== null);
  const noonSun = sunHorizontal(st.solarNoonUtcMs, BJ_LAT, BJ_LON);
  assert.ok(
    Math.abs(noonSun.altitudeDeg - 26.7) < 0.3,
    `冬至正午高度角应约 26.7°，实际 ${noonSun.altitudeDeg}`,
  );

  // 9 层：el = atan((54 - 24.9) / 60) ≈ 25.88°
  const el9 = (Math.atan((54 - 24.9) / 60) * 180) / Math.PI;
  const mask9 = maskFromBoxes([{ azFromDeg: 135, azToDeg: 225, elTopDeg: el9 }]);
  const res9 = windowDirectSun({
    mask: mask9,
    windowNormalAzDeg: 180,
    latDeg: BJ_LAT,
    lonDeg: BJ_LON,
    tzOffsetMinutes: BJ_TZ,
    localDate: { y: 2026, m: 12, d: 22 },
  });
  const noonLit = res9.intervals.some(
    (iv) => st.solarNoonUtcMs! >= iv.startUtcMs && st.solarNoonUtcMs! <= iv.endUtcMs,
  );
  assert.ok(noonLit, '9 层正午前后应有直射区间');

  // 8 层：el = atan((54 - 21.9) / 60) ≈ 28.15°
  const el8 = (Math.atan((54 - 21.9) / 60) * 180) / Math.PI;
  const mask8 = maskFromBoxes([{ azFromDeg: 135, azToDeg: 225, elTopDeg: el8 }]);
  const res8 = windowDirectSun({
    mask: mask8,
    windowNormalAzDeg: 180,
    latDeg: BJ_LAT,
    lonDeg: BJ_LON,
    tzOffsetMinutes: BJ_TZ,
    localDate: { y: 2026, m: 12, d: 22 },
  });
  for (const iv of res8.intervals) {
    for (let t = iv.startUtcMs + 30000; t < iv.endUtcMs; t += 60000) {
      const hp = sunHorizontal(t, BJ_LAT, BJ_LON);
      assert.ok(
        hp.azimuthDeg < 135 || hp.azimuthDeg > 225,
        `8 层在 135-225° 内不应有直射，实际方位 ${hp.azimuthDeg}`,
      );
    }
  }
});

test('东向窗（法线 90°）在冬至：所有直射区间结束时刻早于太阳正午', () => {
  const st = sunTimes(2026, 12, 22, BJ_LAT, BJ_LON, {
    altitudeDeg: 0,
    zoneOffsetHours: 8,
  });
  assert.ok(st.solarNoonUtcMs !== null);
  const res = windowDirectSun({
    mask: createEmptyMask(0),
    windowNormalAzDeg: 90,
    latDeg: BJ_LAT,
    lonDeg: BJ_LON,
    tzOffsetMinutes: BJ_TZ,
    localDate: { y: 2026, m: 12, d: 22 },
  });
  assert.ok(res.intervals.length > 0);
  for (const iv of res.intervals) {
    assert.ok(
      iv.endUtcMs <= st.solarNoonUtcMs! + 60000,
      `东向窗直射应在正午前结束: end=${iv.endUtcMs}, noon=${st.solarNoonUtcMs}`,
    );
  }
});

test('不确定性：minTotal <= nominal.total <= maxTotal', () => {
  const box = boxFromBuilding({
    azCenterDeg: 180,
    widthM: 40,
    distanceM: 50,
    heightM: 50,
    eyeHeightM: 20,
  });
  const mask = maskFromBoxes([box]);
  const u = windowDirectSunWithUncertainty(
    {
      mask,
      windowNormalAzDeg: 180,
      latDeg: BJ_LAT,
      lonDeg: BJ_LON,
      tzOffsetMinutes: BJ_TZ,
      localDate: { y: 2026, m: 12, d: 22 },
    },
    { elDeltaDeg: 2, azDeltaDeg: 5 },
  );
  assert.ok(u.minTotalMinutes <= u.nominal.totalMinutes);
  assert.ok(u.nominal.totalMinutes <= u.maxTotalMinutes);
});

test('掩膜跨 0° 环绕插值正确', () => {
  const mask = maskFromPolyline([
    { azDeg: 350, elDeg: 10 },
    { azDeg: 10, elDeg: 30 },
  ]);
  assert.ok(Math.abs(sampleMask(mask, 0) - 20) < 1e-6, '0° 处应插值为 20°');
  assert.ok(Math.abs(sampleMask(mask, 355) - 15) < 1e-6, '355° 处应插值为 15°');
  assert.ok(Math.abs(sampleMask(mask, 5) - 25) < 1e-6, '5° 处应插值为 25°');
  assert.ok(Number.isNaN(sampleMask(mask, 180)), '未覆盖的 180° 应为 NaN');
});

test('2026 年冬至在 UTC+8 下为 2026-12-22', () => {
  const terms = solarTermsForYear(2026);
  const dz = terms.find((t) => t.name === '冬至');
  assert.ok(dz !== undefined);
  const d = solarTermLocalDate(2026, '冬至', 480);
  assert.deepEqual(d, { y: 2026, m: 12, d: 22 });
});

/**
 * 跨实现金样：与 Kotlin 端侧 SkyEngineTest.goldenSamples_orientationOcclusionAndTimeBands 对齐。
 * 固定输入（北京 39.9N/116.4E，2026-12-22 冬至）钉住朝向 / 遮挡 / 时段三个关键量。
 * 金样值为两端当前口径下的共同输出；若任一端算法或口径变更，必须显式更新这些数值。
 */
test('跨实现金样：朝向 / 遮挡 / 时段（与 Kotlin 端侧一致）', () => {
  const date = { y: 2026, m: 12, d: 22 };
  const flat = createEmptyMask(0);
  const minutes = (az: number, mask: HorizonMask, inc: number, el: number): number =>
    windowDirectSun({
      mask,
      windowNormalAzDeg: az,
      latDeg: BJ_LAT,
      lonDeg: BJ_LON,
      tzOffsetMinutes: BJ_TZ,
      localDate: date,
      stepMinutes: 1,
      maxIncidenceDeg: inc,
      minSunElDeg: el,
    }).totalMinutes;

  // 金样 1：朝向 ±3°。南向室内窗（75°/5°）冬至 488 分钟；东向窗对朝向敏感。
  const southIndoor = minutes(180, flat, 75, 5);
  assert.ok(Math.abs(southIndoor - 488) <= 2, `南向室内窗应约 488 分钟，实际 ${southIndoor}`);
  const east = minutes(90, flat, 75, 5);
  const eastTowardSouth = minutes(93, flat, 75, 5);
  const eastTowardNorth = minutes(87, flat, 75, 5);
  assert.ok(Math.abs(east - 185) <= 3, `东向窗应约 185 分钟，实际 ${east}`);
  assert.ok(east < eastTowardSouth && eastTowardNorth < east, '朝向偏南应增加、偏北应减少');
  assert.ok(
    eastTowardSouth - east >= 8 && eastTowardSouth - east <= 20,
    `±3° 敏感性应为 8~20 分钟，实际 ${eastTowardSouth - east}`,
  );
  assert.ok(
    east - eastTowardNorth >= 8 && east - eastTowardNorth <= 20,
    `±3° 敏感性应为 8~20 分钟，实际 ${east - eastTowardNorth}`,
  );

  // 金样 2：遮挡 ±2°。同一南向 135°~225° 楼栋，抬高 2° 使冬至直射由 242 降至 155 分钟。
  const e10 = (Math.atan((54 - 24.9) / 60) * 180) / Math.PI;
  const blocked10 = minutes(180, maskFromBoxes([{ azFromDeg: 135, azToDeg: 225, elTopDeg: e10 }]), 90, 0);
  const blocked12 = minutes(180, maskFromBoxes([{ azFromDeg: 135, azToDeg: 225, elTopDeg: e10 + 2 }]), 90, 0);
  assert.ok(Math.abs(blocked10 - 242) <= 2, `遮挡 10 层应约 242 分钟，实际 ${blocked10}`);
  assert.ok(Math.abs(blocked12 - 155) <= 2, `遮挡 12 层应约 155 分钟，实际 ${blocked12}`);
  assert.ok(
    blocked10 - blocked12 >= 80 && blocked10 - blocked12 <= 95,
    `遮挡抬高 2° 应显著减少直射，实际差 ${blocked10 - blocked12}`,
  );

  // 金样 3：时段 ±15min。南向开阔冬至直射段本地时钟约 07:38–16:48，正午必在其中。
  const res = windowDirectSun({
    mask: flat,
    windowNormalAzDeg: 180,
    latDeg: BJ_LAT,
    lonDeg: BJ_LON,
    tzOffsetMinutes: BJ_TZ,
    localDate: date,
    stepMinutes: 1,
    unknownMaskPolicy: 'open',
    maxIncidenceDeg: 90,
    minSunElDeg: 0,
  });
  assert.ok(Math.abs(res.totalMinutes - 550) <= 2, `南向开阔应约 550 分钟，实际 ${res.totalMinutes}`);
  assert.equal(res.intervals.length, 1);
  const dayStart = Date.UTC(date.y, date.m - 1, date.d, 0, 0, 0) - BJ_TZ * 60000;
  const startMin = (res.intervals[0].startUtcMs - dayStart) / 60000;
  const endMin = (res.intervals[0].endUtcMs - dayStart) / 60000;
  assert.ok(Math.abs(startMin - 458) <= 15, `直射段起应约 458 分，实际 ${startMin}`);
  assert.ok(Math.abs(endMin - 1008) <= 15, `直射段止应约 1008 分，实际 ${endMin}`);
  assert.ok(720 >= startMin && 720 <= endMin, `正午应落在直射段内，实际 ${startMin}~${endMin}`);
});

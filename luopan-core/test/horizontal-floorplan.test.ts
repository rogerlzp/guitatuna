import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import {
  sunHorizontal,
  sunTimes,
  dayLengthMinutes,
  greenwichMeanSiderealTimeDeg,
  greenwichApparentSiderealTimeDeg,
  STANDARD_SUNRISE_ALTITUDE_DEG,
} from '../src/astro/horizontal.ts';
import { utcMsToJd } from '../src/astro/time.ts';
import {
  analyzeFloorPlan,
  signedArea,
  wallSunlight,
  siteDaylightMinutes,
  directionName,
} from '../src/geo/floorplan.ts';

const SH_LAT = 31.23;
const SH_LON = 121.47;
const BJ = 8 * 3600 * 1000;

test('太阳：正午方位角为正南（180 度），高度角与 90-纬度±赤纬 一致', () => {
  // 夏至日正午：上海 90 - 31.23 + 23.44 ≈ 82.21
  const t = sunTimes(2026, 6, 21, SH_LAT, SH_LON);
  const hp = sunHorizontal(t.solarNoonUtcMs, SH_LAT, SH_LON);
  assert.ok(Math.abs(hp.azimuthDeg - 180) < 0.01, '正午方位应为 180 度，实际 ' + hp.azimuthDeg);
  assert.ok(Math.abs(hp.altitudeDeg - 82.21) < 0.05, '夏至正午高度角应约 82.21，实际 ' + hp.altitudeDeg);
  assert.ok(Math.abs(hp.hourAngleDeg) < 0.01, '正午时角应为 0');
  // 冬至日正午：90 - 31.23 - 23.44 ≈ 35.33
  const w = sunTimes(2026, 12, 22, SH_LAT, SH_LON);
  const hw = sunHorizontal(w.solarNoonUtcMs, SH_LAT, SH_LON);
  assert.ok(Math.abs(hw.altitudeDeg - 35.33) < 0.05, '冬至正午高度角应约 35.33，实际 ' + hw.altitudeDeg);
});

test('太阳：方位角自正北顺时针（上午在东、下午在西）', () => {
  const t = sunTimes(2026, 6, 21, SH_LAT, SH_LON);
  const morning = sunHorizontal(t.solarNoonUtcMs - 3 * 3600000, SH_LAT, SH_LON);
  const afternoon = sunHorizontal(t.solarNoonUtcMs + 3 * 3600000, SH_LAT, SH_LON);
  assert.ok(morning.azimuthDeg > 45 && morning.azimuthDeg < 135, '上午应在东侧，实际 ' + morning.azimuthDeg);
  assert.ok(afternoon.azimuthDeg > 225 && afternoon.azimuthDeg < 315, '下午应在西侧，实际 ' + afternoon.azimuthDeg);
  assert.ok(morning.hourAngleDeg < 0, '上午时角应为负');
  assert.ok(afternoon.hourAngleDeg > 0, '下午时角应为正');
});

test('太阳：上海 2026 全年日出日落与 USNO 官方数据一致（容差 60 秒）', () => {
  const j = JSON.parse(readFileSync(new URL('./fixtures/sunrise-sunset-2026-shanghai.json', import.meta.url), 'utf8'));
  const lat = j.location.latitude;
  const lon = j.location.longitude;
  // 抽样：每月取 3 天
  const picked = j.days.filter((_: unknown, i: number) => i % 10 === 0);
  assert.ok(picked.length >= 36, '抽样数应不少于 36');
  const secOfDay = (s: string) => { const [h, m] = s.split(':').map(Number); return h * 3600 + m * 60; };
  const secOfWall = (ms: number) => {
    const d = new Date(ms + BJ);
    return d.getUTCHours() * 3600 + d.getUTCMinutes() * 60 + d.getUTCSeconds();
  };
  for (const day of picked) {
    const [y, m, d] = day.date.split('-').map(Number);
    const t = sunTimes(y, m, d, lat, lon, { zoneOffsetHours: 8 });
    assert.ok(!t.polarDay && !t.polarNight);
    const rd = secOfWall(t.sunriseUtcMs!) - secOfDay(day.sunrise);
    const sd = secOfWall(t.sunsetUtcMs!) - secOfDay(day.sunset);
    assert.ok(Math.abs(rd) <= 60, day.date + ' 日出差 ' + rd.toFixed(0) + ' 秒');
    assert.ok(Math.abs(sd) <= 60, day.date + ' 日落差 ' + sd.toFixed(0) + ' 秒');
  }
});

test('太阳：昼长随季节变化，夏至最长冬至最短', () => {
  const summer = dayLengthMinutes(2026, 6, 21, SH_LAT, SH_LON);
  const winter = dayLengthMinutes(2026, 12, 22, SH_LAT, SH_LON);
  const equinox = dayLengthMinutes(2026, 3, 20, SH_LAT, SH_LON);
  assert.ok(summer > equinox && equinox > winter, '夏至 > 春秋分 > 冬至');
  assert.ok(Math.abs(equinox - 720) < 25, '春秋分昼长应约 12 小时，实际 ' + (equinox / 60).toFixed(2));
  assert.ok(summer / 60 > 14 && summer / 60 < 14.5);
  assert.ok(winter / 60 > 10 && winter / 60 < 10.5);
});

test('太阳：极区正确报告极昼与极夜，而不是给出无意义时刻', () => {
  // 北纬 80 度，夏至前后应极昼
  const pd = sunTimes(2026, 6, 21, 80, 0);
  assert.equal(pd.polarDay, true);
  assert.equal(pd.sunriseUtcMs, null);
  assert.equal(pd.sunsetUtcMs, null);
  assert.equal(pd.dayLengthMinutes, null);
  assert.equal(dayLengthMinutes(2026, 6, 21, 80, 0), 1440);
  // 同一地点冬至前后应极夜
  const pn = sunTimes(2026, 12, 22, 80, 0);
  assert.equal(pn.polarNight, true);
  assert.equal(pn.sunriseUtcMs, null);
  assert.equal(dayLengthMinutes(2026, 12, 22, 80, 0), 0);
});

test('太阳：自定义地平高度角可切换（民用曙暮光 -6 度）', () => {
  const std = sunTimes(2026, 6, 21, SH_LAT, SH_LON);
  const civil = sunTimes(2026, 6, 21, SH_LAT, SH_LON, { altitudeDeg: -6 });
  assert.equal(std.altitudeDeg, STANDARD_SUNRISE_ALTITUDE_DEG);
  assert.ok(civil.sunriseUtcMs! < std.sunriseUtcMs!, '-6 度应比 -0.833 度更早「日出」');
  assert.ok(civil.sunsetUtcMs! > std.sunsetUtcMs!, '-6 度应比 -0.833 度更晚「日落」');
  assert.ok(civil.dayLengthMinutes! > std.dayLengthMinutes!);
});

test('太阳：恒星时随时间单调递增且每天多走约 3.94 分', () => {
  const jd0 = utcMsToJd(Date.UTC(2026, 5, 15, 0, 0, 0));
  const a = greenwichMeanSiderealTimeDeg(jd0);
  const b = greenwichMeanSiderealTimeDeg(jd0 + 1);
  const d = ((b - a) % 360 + 360) % 360;
  assert.ok(Math.abs(d - 0.985647) < 0.001, '平恒星时每天应多走约 0.9856 度，实际 ' + d.toFixed(6));
  // 视恒星时与平恒星时相差不超过章动量级（约 0.005 度）
  const app = greenwichApparentSiderealTimeDeg(jd0);
  let diff = ((app - a) % 360 + 540) % 360 - 180;
  assert.ok(Math.abs(diff) < 0.01, '视恒星时与平恒星时差应小于 0.01 度，实际 ' + diff.toFixed(5));
});

// ---------------- 户型几何 ----------------

test('户型：正方形面积、周长与墙体朝向正确', () => {
  // 逆时针 4x3 米矩形，图面向上为真北
  const pts = [{ x: 0, y: 0 }, { x: 4, y: 0 }, { x: 4, y: 3 }, { x: 0, y: 3 }];
  const plan = analyzeFloorPlan(pts);
  assert.equal(plan.areaSqm, 12);
  assert.equal(plan.perimeterM, 14);
  assert.equal(plan.counterClockwise, true);
  assert.equal(plan.walls.length, 4);
  // 底边 (0,0)->(4,0) 的外法线朝下 = 正南
  assert.equal(plan.walls[0].facing, '南');
  assert.ok(Math.abs(plan.walls[0].outwardBearingDeg - 180) < 1e-9);
  // 右边 (4,0)->(4,3) 的外法线朝右 = 正东
  assert.equal(plan.walls[1].facing, '东');
  assert.ok(Math.abs(plan.walls[1].outwardBearingDeg - 90) < 1e-9);
  // 顶边外法线朝上 = 正北
  assert.equal(plan.walls[2].facing, '北');
  // 左边外法线朝左 = 正西
  assert.equal(plan.walls[3].facing, '西');
});

test('户型：顺时针输入同样得到正确的外法线朝向', () => {
  const ccw = [{ x: 0, y: 0 }, { x: 4, y: 0 }, { x: 4, y: 3 }, { x: 0, y: 3 }];
  const cw = [...ccw].reverse();
  const a = analyzeFloorPlan(ccw);
  const b = analyzeFloorPlan(cw);
  assert.equal(a.counterClockwise, true);
  assert.equal(b.counterClockwise, false);
  assert.equal(a.areaSqm, b.areaSqm);
  assert.equal(a.perimeterM, b.perimeterM);
  // 两者的朝向集合应相同（只是边序不同）
  const fa = a.walls.map((w) => w.facing).sort();
  const fb = b.walls.map((w) => w.facing).sort();
  assert.deepEqual(fa, fb);
});

test('户型：northBearingDeg 旋转图面后朝向随之改变', () => {
  const pts = [{ x: 0, y: 0 }, { x: 4, y: 0 }, { x: 4, y: 3 }, { x: 0, y: 3 }];
  // 图面向上是真东：原来朝北的墙现在朝东
  const plan = analyzeFloorPlan(pts, { northBearingDeg: 90 });
  const facings = plan.walls.map((w) => w.facing).sort();
  assert.deepEqual(facings, ['东', '南', '西', '北'].sort());
  // 原来朝南的墙（底边）现在朝西
  assert.equal(plan.walls[0].facing, '西');
  assert.ok(Math.abs(plan.walls[0].outwardBearingDeg - 270) < 1e-9);
});

test('户型：带符号面积与方向名边界', () => {
  const ccw = [{ x: 0, y: 0 }, { x: 2, y: 0 }, { x: 2, y: 2 }, { x: 0, y: 2 }];
  assert.equal(signedArea(ccw), 4);
  assert.equal(signedArea([...ccw].reverse()), -4);
  assert.equal(directionName(0), '北');
  assert.equal(directionName(44), '东北');
  assert.equal(directionName(90), '东');
  assert.equal(directionName(180), '南');
  assert.equal(directionName(270), '西');
  assert.equal(directionName(359), '北');
  assert.equal(directionName(-10), '北');
});

test('户型：不足 3 个顶点时抛错', () => {
  assert.throws(() => analyzeFloorPlan([{ x: 0, y: 0 }, { x: 1, y: 1 }]), RangeError);
});

test('户型：受光时长与解析推导值一致（上海夏至，北墙最多——反直觉但正确）', () => {
  // 解析推导（纬度 31.23 度，夏至赤纬 +23.44 度）：
  //   太阳方位过 90/270 度时 H = ±44.4 度（与地平高度无关）。
  //   wallSunlight 默认按几何地平（高度角 > 0）计数，对应 H0 = 105.24 度。
  //   日出方位约 62 度（东北），日落约 298 度（西北）。
  //   南墙（外法线 180 度）受光 = 2 × 44.4/360 × 24 ≈ 5.92 小时
  //   东墙（外法线 90 度）受光 = 105.24/360 × 24 ≈ 7.02 小时
  //   北墙（外法线 0 度）受光 = 2 × (105.24 - 44.4)/360 × 24 ≈ 8.11 小时
  // 结论反直觉：夏至上海北墙受光最长，因为夏季太阳有很长时间在东西线以北。
  const pts = [{ x: 0, y: 0 }, { x: 4, y: 0 }, { x: 4, y: 3 }, { x: 0, y: 3 }];
  const plan = analyzeFloorPlan(pts);
  const lit = wallSunlight(plan.walls, 2026, 6, 21, SH_LAT, SH_LON, { stepMinutes: 1 });
  const by = (f: string) => lit.find((l) => l.facing === f)!;
  const south = by('南');
  const north = by('北');
  const east = by('东');
  const west = by('西');

  assert.ok(Math.abs(south.sunlitHours - 5.92) < 0.1, '南墙应约 5.92 小时，实际 ' + south.sunlitHours.toFixed(2));
  assert.ok(Math.abs(east.sunlitHours - 7.02) < 0.1, '东墙应约 7.02 小时，实际 ' + east.sunlitHours.toFixed(2));
  assert.ok(Math.abs(north.sunlitHours - 8.11) < 0.1, '北墙应约 8.11 小时，实际 ' + north.sunlitHours.toFixed(2));
  assert.ok(Math.abs(west.sunlitHours - east.sunlitHours) < 0.05, '东西墙受光应基本对称');
  assert.ok(north.sunlitHours > east.sunlitHours && east.sunlitHours > south.sunlitHours);

  // 东墙受光集中在上午，西墙集中在下午
  const eastStart = new Date(east.intervals[0].startUtcMs + BJ);
  assert.ok(eastStart.getUTCHours() < 12, '东墙受光应始于上午');
  const westEnd = new Date(west.intervals[west.intervals.length - 1].endUtcMs + BJ);
  assert.ok(westEnd.getUTCHours() >= 12, '西墙受光应终于下午');
  // 南墙受光区间应覆盖正午
  const noon = sunTimes(2026, 6, 21, SH_LAT, SH_LON).solarNoonUtcMs;
  assert.ok(south.intervals.some((iv) => iv.startUtcMs <= noon && iv.endUtcMs >= noon));

  // 受光总时长不应超过昼长
  const dayLen = siteDaylightMinutes(2026, 6, 21, SH_LAT, SH_LON);
  for (const l of lit) assert.ok(l.sunlitMinutes <= dayLen + 1, l.facing + ' 受光不应超过昼长');
});

test('户型：采样步长可切换，步长越细结果越精确', () => {
  const pts = [{ x: 0, y: 0 }, { x: 4, y: 0 }, { x: 4, y: 3 }, { x: 0, y: 3 }];
  const plan = analyzeFloorPlan(pts);
  const coarse = wallSunlight(plan.walls, 2026, 6, 21, SH_LAT, SH_LON, { stepMinutes: 30 });
  const fine = wallSunlight(plan.walls, 2026, 6, 21, SH_LAT, SH_LON, { stepMinutes: 1 });
  const cs = coarse.find((l) => l.facing === '南')!;
  const fs = fine.find((l) => l.facing === '南')!;
  assert.ok(Math.abs(cs.sunlitMinutes - fs.sunlitMinutes) <= 30, '粗细采样差应不超过一个粗步长');
  // 细采样应接近解析值：南墙受光时段应覆盖正午
  const noon = sunTimes(2026, 6, 21, SH_LAT, SH_LON).solarNoonUtcMs;
  assert.ok(
    fs.intervals.some((iv) => iv.startUtcMs <= noon && iv.endUtcMs >= noon),
    '南墙受光区间应覆盖正午',
  );
});

test('户型：冬至南墙受光 = 整个昼长，且长于夏至（解析推导）', () => {
  // 冬至（赤纬 -23.44 度）日出方位约 118 度、日落约 242 度，
  // 太阳全天都在方位 90~270 度之间，因此南墙受光 = 整个昼长 ≈ 10.11 小时。
  // 这比夏至南墙的 5.92 小时更长——冬季南墙受光反而更久。
  const pts = [{ x: 0, y: 0 }, { x: 4, y: 0 }, { x: 4, y: 3 }, { x: 0, y: 3 }];
  const plan = analyzeFloorPlan(pts);
  const summer = wallSunlight(plan.walls, 2026, 6, 21, SH_LAT, SH_LON, { stepMinutes: 1 }).find((l) => l.facing === '南')!;
  const winterAll = wallSunlight(plan.walls, 2026, 12, 22, SH_LAT, SH_LON, { stepMinutes: 1 });
  const winter = winterAll.find((l) => l.facing === '南')!;
  const winterNorth = winterAll.find((l) => l.facing === '北')!;
  const winterEast = winterAll.find((l) => l.facing === '东')!;

  // 口径提醒：wallSunlight 默认 minAltitudeDeg = 0（几何地平），
  // 而 sunTimes 默认用 -0.833 度（含大气折射）。上海冬季两者相差约 8 分钟，
  // 因此这里与「几何地平以上的时长」比对，而不是与含折射的昼长比对。
  const geomDayLen = sunTimes(2026, 12, 22, SH_LAT, SH_LON, { altitudeDeg: 0 }).dayLengthMinutes!;
  const refrDayLen = siteDaylightMinutes(2026, 12, 22, SH_LAT, SH_LON);
  assert.ok(Math.abs(winter.sunlitMinutes - geomDayLen) <= 2, '冬至南墙受光应等于几何地平以上的时长，实际 ' + winter.sunlitHours.toFixed(2) + ' 小时，几何昼长 ' + (geomDayLen / 60).toFixed(2));
  assert.ok(refrDayLen > geomDayLen, '含折射的昼长应略长于几何昼长');
  assert.ok(winter.sunlitHours > summer.sunlitHours, '冬至南墙受光应长于夏至');
  assert.equal(winterNorth.sunlitMinutes, 0, '冬至北墙不应受光');
  assert.ok(Math.abs(winterEast.sunlitHours - geomDayLen / 120) < 0.1, '冬至东墙受光应约为半个几何昼长，实际 ' + winterEast.sunlitHours.toFixed(2));
});

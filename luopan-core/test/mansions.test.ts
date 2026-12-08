import { test } from 'node:test';
import assert from 'node:assert/strict';

import { J2000, jdUtcToJde, utcMsToJd } from '../src/astro/time.ts';
import {
  MANSIONS,
  MANSION_NAMES,
  ANCIENT_CIRCLE_RATIO,
  mansionExtentsAt,
  mansionOfRa,
  sunMansion,
  moonMansion,
} from '../src/astro/mansions.ts';
import { moonApparent } from '../src/astro/moon.ts';
import { eclipticToEquatorialDeg } from '../src/astro/precession.ts';
import { trueObliquity } from '../src/astro/nutation.ts';

const DEG = Math.PI / 180;
const J1900 = 2415020.0;
const J2100 = 2488070.0;
const EQUINOX_2026 = jdUtcToJde(utcMsToJd(Date.UTC(2026, 2, 20, 14, 46, 0))).jde;
const MEAN = { frame: 'mean' } as const;

test('数据：28 宿、序号连续、距星 HIP 唯一、宿名序列正确', () => {
  assert.equal(MANSIONS.length, 28);
  assert.deepEqual(
    MANSIONS.map((m) => m.index),
    Array.from({ length: 28 }, (_, i) => i + 1),
  );
  assert.equal(new Set(MANSIONS.map((m) => m.star.hip)).size, 28);
  assert.equal(
    MANSION_NAMES.join(''),
    '角亢氐房心尾箕斗牛女虚危室壁奎娄胃昴毕觜参井鬼柳星张翼轸',
  );
});

test('J2000 平赤道口径复现数据文件宿度（自行与岁差在 T=0 时应为恒等变换）', () => {
  const e = mansionExtentsAt(J2000, MEAN);
  for (let i = 0; i < 28; i++) {
    assert.ok(
      Math.abs(e.boundaries[i].extentDeg - MANSIONS[i].modernExtentDeg) < 1e-9,
      '第 ' + (i + 1) + ' 宿不一致',
    );
  }
});

test('宿度合计恒为 360；默认古度合计恒为 365.25', () => {
  for (const jde of [J1900, J2000, J2100]) {
    for (const frame of ['mean', 'true'] as const) {
      const e = mansionExtentsAt(jde, { frame });
      assert.ok(Math.abs(e.totalDeg - 360) < 1e-9, 'jde=' + jde + ' frame=' + frame);
      const du = e.boundaries.reduce((s, b) => s + b.extentDu, 0);
      assert.ok(Math.abs(du - 365.25) < 1e-9, '古度合计 ' + du);
    }
  }
});

test('宿度随历元变化：觜宿 1900 / J2000 / 2100 单调下降', () => {
  const a = mansionExtentsAt(J1900, MEAN).boundaries[19].extentDeg;
  const b = mansionExtentsAt(J2000, MEAN).boundaries[19].extentDeg;
  const c = mansionExtentsAt(J2100, MEAN).boundaries[19].extentDeg;
  assert.ok(a > b && b > c, '1900=' + a + ' J2000=' + b + ' 2100=' + c);
  // 觜宿宿度只有 1.4 度上下，1900 与 2100 相差应超过 0.2 度
  assert.ok(a - c > 0.2, '两百年差 ' + (a - c));
});

test('宿界随历元移动会改变归属：同一数值赤经在 J2000 属觜宿、在 2100 属毕宿', () => {
  const fixedRa = MANSIONS[19].star.raJ2000Deg;
  const at2000 = mansionOfRa(fixedRa, J2000, MEAN);
  const at2100 = mansionOfRa(fixedRa, J2100, MEAN);
  assert.equal(at2000.mansion.name, '觜');
  assert.ok(at2000.offsetDeg < 1e-9, 'J2000 应正在觜宿起点');
  assert.equal(at2000.ambiguous, true);
  assert.equal(at2100.mansion.name, '毕');
  assert.equal(at2100.ambiguous, false);
});

test('入宿度算术：距星赤经 + 入宿度 = 天体赤经（模 360），且 0 <= 入宿度 <= 宿度', () => {
  const e = mansionExtentsAt(J2000, MEAN);
  for (let i = 0; i < 28; i++) {
    const b = e.boundaries[i];
    const ra = b.raDeg + b.extentDeg * 0.37;
    const p = mansionOfRa(ra, J2000, MEAN);
    assert.equal(p.mansion.index, b.index);
    assert.ok(p.offsetDeg >= 0 && p.offsetDeg <= p.extentDeg);
    const back = (p.mansion.raDeg + p.offsetDeg) % 360;
    assert.ok(Math.abs(back - ra) < 1e-9, '第 ' + (i + 1) + ' 宿回算不一致');
  }
});

test('赤经恰落在宿界上：必然标记歧义，归属哪一侧取决于浮点舍入，调用方不应依赖', () => {
  const b = mansionExtentsAt(J2000, MEAN).boundaries[19];
  const next = mansionExtentsAt(J2000, MEAN).boundaries[20];
  const p = mansionOfRa(b.raDeg + b.extentDeg, J2000, MEAN);
  assert.equal(p.ambiguous, true);
  assert.ok(p.nearestBoundaryArcsec < 1e-3, '距界 ' + p.nearestBoundaryArcsec + ' 角秒');
  // 落在西侧则入宿度≈宿度，落在东侧则入宿度≈0；两种都在模型误差内
  if (p.mansion.index === b.index) {
    assert.ok(Math.abs(p.offsetDeg - p.extentDeg) < 1e-9);
    assert.equal(p.alternative?.index, next.index);
  } else {
    assert.equal(p.mansion.index, next.index);
    assert.ok(p.offsetDeg < 1e-9);
    assert.equal(p.alternative?.index, b.index);
  }
});

test('歧义标记：距界 5 角秒标记歧义并给出相邻宿；宿中点不标记', () => {
  const b = mansionExtentsAt(J2000, MEAN).boundaries[19];

  const nearStart = mansionOfRa(b.raDeg + 5 / 3600, J2000, MEAN);
  assert.equal(nearStart.mansion.name, '觜');
  assert.equal(nearStart.ambiguous, true);
  assert.equal(nearStart.alternative?.name, '毕');

  const nearEnd = mansionOfRa(b.raDeg + b.extentDeg - 5 / 3600, J2000, MEAN);
  assert.equal(nearEnd.mansion.name, '觜');
  assert.equal(nearEnd.ambiguous, true);
  assert.equal(nearEnd.alternative?.name, '参');

  const mid = mansionOfRa(b.raDeg + b.extentDeg / 2, J2000, MEAN);
  assert.equal(mid.ambiguous, false);
  assert.equal(mid.alternative, null);
});

test('默认古度标注为现代换算，不是古代原表', () => {
  const e = mansionExtentsAt(J2000, MEAN);
  assert.equal(e.conventions.ancientProvenance, 'modern-rescaling');
  assert.equal(e.conventions.ancientBoundaryMismatchDeg, null);
  assert.ok(e.conventions.notes.some((n) => n.includes('现代换算')));
  for (const b of e.boundaries) {
    assert.ok(Math.abs(b.extentDu - b.extentDeg * ANCIENT_CIRCLE_RATIO) < 1e-12);
  }
});

test('调用方古度表：provenance 切换、宿度取表值、给出累积偏差；长度错误抛错', () => {
  const table = MANSIONS.map((m) => m.ancientExtentDu);
  const e = mansionExtentsAt(J2000, { ...MEAN, ancientTable: table, ancientTableNote: '测试用表' });
  assert.equal(e.conventions.ancientProvenance, 'caller-supplied');
  assert.equal(e.conventions.ancientTableNote, '测试用表');
  assert.ok(e.conventions.ancientBoundaryMismatchDeg !== null);
  assert.ok(e.conventions.ancientBoundaryMismatchDeg! < 1e-6, '与自换算表应几乎重合');
  assert.deepEqual(e.boundaries.map((b) => b.extentDu), table);

  // 人为改动一宿，累积偏差应反映出来
  const skewed = table.slice();
  skewed[0] += 0.5;
  const e2 = mansionExtentsAt(J2000, { ...MEAN, ancientTable: skewed });
  assert.ok(e2.conventions.ancientBoundaryMismatchDeg! > 0.4);

  assert.throws(() => mansionExtentsAt(J2000, { ...MEAN, ancientTable: [1, 2, 3] }), /28 个值/);
  assert.throws(() => mansionExtentsAt(J2000, { ...MEAN, ancientTable: table.map(() => 0) }), /非正/);
});

test('历元护栏：非有限值与超限历元抛错（拦单位用错）', () => {
  assert.throws(() => mansionExtentsAt(Number.NaN, MEAN), /有限数值/);
  assert.throws(() => mansionExtentsAt(J2000 + 365.25 * 20000, MEAN), /超出上限/);
  assert.throws(() => mansionExtentsAt(1774000000000, MEAN), /超出上限/);
});

test('历元可靠性标记：J2000 附近可靠，远历元标记不可信', () => {
  assert.equal(mansionExtentsAt(J2000, MEAN).conventions.epochReliable, true);
  const far = mansionExtentsAt(J2000 - 365.25 * 2500, MEAN);
  assert.equal(far.conventions.epochReliable, false);
  assert.ok(far.conventions.notes.some((n) => n.includes('epochReliable=false')));
});

test('太阳 2026 春分：视赤经约 0 度，落在室宿', () => {
  const p = sunMansion(EQUINOX_2026, { frame: 'true' });
  assert.ok(Math.abs(p.bodyRaDeg) < 0.01 || Math.abs(p.bodyRaDeg - 360) < 0.01, '赤经 ' + p.bodyRaDeg);
  assert.equal(p.mansion.name, '室');
  assert.ok(p.offsetDeg > 13 && p.offsetDeg < 14, '入宿度 ' + p.offsetDeg);
});

test('true 与 mean 口径的太阳赤经差在章动量级（约 17 角秒以内）', () => {
  const t = sunMansion(EQUINOX_2026, { frame: 'true' });
  const m = sunMansion(EQUINOX_2026, { frame: 'mean' });
  const diffArcsec = Math.abs(t.bodyRaDeg - m.bodyRaDeg) * 3600;
  assert.ok(diffArcsec > 0 && diffArcsec < 20, '差 ' + diffArcsec + ' 角秒');
  assert.equal(t.conventions.nutationAppliedToStars, true);
  assert.equal(m.conventions.nutationAppliedToStars, false);
});

test('月球黄纬不忽略：含黄纬与忽略黄纬的赤经差超过 1 度', () => {
  const p = moonMansion(EQUINOX_2026, { frame: 'true' });
  const mp = moonApparent(EQUINOX_2026);
  const eps = trueObliquity(EQUINOX_2026) / DEG;
  const withLat = eclipticToEquatorialDeg(mp.lon / DEG, mp.lat / DEG, eps);
  const noLat = eclipticToEquatorialDeg(mp.lon / DEG, 0, eps);
  assert.ok(Math.abs(withLat.raDeg - p.bodyRaDeg) < 1e-9, '引擎应与含黄纬换算一致');
  assert.ok(
    Math.abs(withLat.raDeg - noLat.raDeg) > 1,
    '忽略黄纬的赤经差仅 ' + (withLat.raDeg - noLat.raDeg) + ' 度',
  );
});

test('conventions 记录全部口径', () => {
  const p = sunMansion(EQUINOX_2026);
  const c = p.conventions;
  assert.equal(c.frame, 'true');
  assert.equal(c.circle, 'modern-360');
  assert.equal(c.properMotionApplied, true);
  assert.equal(c.epochJde, EQUINOX_2026);
  assert.equal(c.ambiguityArcsec, 30);
  assert.ok(c.notes.length >= 4);
});
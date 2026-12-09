import test from 'node:test';
import assert from 'node:assert/strict';
import { isDeepStrictEqual } from 'node:util';
import { sunPath } from '../src/geo/sun-path.ts';
import {
  environmentNotes,
  ENVIRONMENT_CONVENTION,
  ENVIRONMENT_BOUNDARY,
  CROWDED_AREA_PER_PERSON_SQM,
} from '../src/fengshui/environment.ts';

const sun = sunPath(2026, 6, 15, 31.23, 121.47, { stepMinutes: 60, zoneOffsetHours: 8 });

test('环境-行为：仅给 sunPath 时只出昼长提示', () => {
  const r = environmentNotes({ sunPath: sun });
  assert.equal(r.notes.length, 1);
  assert.equal(r.notes[0].id, 'daylight');
  assert.equal(r.notes[0].evidenceLevel, '强');
  assert.equal(r.convention, ENVIRONMENT_CONVENTION);
  assert.equal(r.boundary, ENVIRONMENT_BOUNDARY);
});

test('环境-行为：主采光面朝向分类（起含止不含）', () => {
  const cases: [number, string][] = [
    [0, 'glazing-north'],
    [44.9, 'glazing-north'],
    [45, 'glazing-east'],
    [135, 'glazing-south'],
    [225, 'glazing-west'],
    [314.9, 'glazing-west'],
    [315, 'glazing-north'],
  ];
  for (const [b, want] of cases) {
    const g = environmentNotes({ sunPath: sun, glazingBearingDeg: b }).notes.find((n) => n.id.startsWith('glazing-'));
    assert.equal(g?.id, want, '方位 ' + b);
  }
});

test('环境-行为：只出现强/中证据，提示带「可能/可考虑」类措辞', () => {
  const r = environmentNotes({
    sunPath: sun,
    glazingBearingDeg: 270,
    room: { widthM: 3, depthM: 3 },
    occupants: 2,
  });
  assert.ok(r.notes.length >= 3, '西向 + 昼长 + 空间应至少 3 条');
  for (const n of r.notes) {
    assert.ok(n.evidenceLevel === '强' || n.evidenceLevel === '中', '证据等级越界：' + n.evidenceLevel);
    assert.match(n.implication, /可能|可考虑|有助于|或可|倾向于/);
    assert.ok(!/吉|凶|改运|预测/.test(n.finding + n.mechanism + n.implication));
  }
});

test('环境-行为：人均面积阈值双向', () => {
  const dense = environmentNotes({ sunPath: sun, room: { widthM: 3, depthM: 3 }, occupants: 2 });
  const sp = dense.notes.find((n) => n.id === 'space-density');
  assert.ok(sp, '人均 4.5㎡ 应出空间提示');
  assert.equal(sp.evidenceLevel, '中');
  const loose = environmentNotes({ sunPath: sun, room: { widthM: 20, depthM: 20 }, occupants: 2 });
  assert.ok(!loose.notes.some((n) => n.id === 'space-density'), '人均充足不应出空间提示');
  assert.ok(9 / 2 < CROWDED_AREA_PER_PERSON_SQM);
});

test('环境-行为：同一输入结果固定（确定性）', () => {
  const a = environmentNotes({ sunPath: sun, glazingBearingDeg: 90, room: { widthM: 4, depthM: 4 }, occupants: 3 });
  const b = environmentNotes({ sunPath: sun, glazingBearingDeg: 90, room: { widthM: 4, depthM: 4 }, occupants: 3 });
  assert.ok(isDeepStrictEqual(a, b));
});

test('环境-行为：非法输入抛错', () => {
  assert.throws(() => environmentNotes({ sunPath: sun, glazingBearingDeg: Number.NaN }));
  assert.throws(() => environmentNotes({ sunPath: sun, occupants: 2 }));
  assert.throws(() => environmentNotes({ sunPath: sun, room: { widthM: 0, depthM: 3 }, occupants: 1 }));
  assert.throws(() => environmentNotes({ sunPath: sun, room: { widthM: 3, depthM: 3 }, occupants: 0 }));
});

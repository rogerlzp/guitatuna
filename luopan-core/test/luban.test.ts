import { test } from 'node:test';
import assert from 'node:assert/strict';

import {
  LUBAN_RULER,
  DINGLAN_RULER,
  RULERS,
  DEFAULT_RULER,
  rulerDefinition,
  rulerSchool,
  rulerScale,
  lubanMeasure,
} from '../src/luban/luban.ts';

test('鲁班尺：八格与三十二小格', () => {
  assert.equal(LUBAN_RULER.segments.length, 8);
  assert.deepEqual(
    LUBAN_RULER.segments.map((s) => s.mark),
    ['财', '病', '离', '义', '官', '劫', '害', '本'],
  );
  assert.deepEqual(LUBAN_RULER.segments[0].subMarks, ['财德', '宝库', '六合', '迎福']);
  const scale = rulerScale('luban', 'zheng-ying-460.8');
  assert.equal(scale.subSegmentCount, 32);
  assert.equal(scale.segmentMm, 57.6);
  assert.equal(scale.subSegmentMm, 14.4);
});

test('丁兰尺：十格与四十小格', () => {
  assert.equal(DINGLAN_RULER.segments.length, 10);
  assert.deepEqual(
    DINGLAN_RULER.segments.map((s) => s.mark),
    ['丁', '害', '旺', '苦', '义', '官', '死', '兴', '失', '财'],
  );
  const scale = rulerScale('dinglan', 'common-390');
  assert.equal(scale.subSegmentCount, 40);
  assert.equal(scale.subSegmentMm, 9.75);
});

test('刻度展开：连续无缝铺满一个循环', () => {
  for (const def of RULERS) {
    for (const school of def.schools) {
      const scale = rulerScale(def.id, school.id);
      const last = scale.subSegments[scale.subSegments.length - 1];
      assert.ok(Math.abs(scale.subSegments[0].startMm) < 1e-9, def.id + ' 首小格起点');
      assert.ok(Math.abs(last.endMm - scale.lengthMm) < 1e-9, def.id + '/' + school.id + ' 末小格终点');
      for (let i = 1; i < scale.subSegments.length; i++) {
        assert.ok(
          Math.abs(scale.subSegments[i].startMm - scale.subSegments[i - 1].endMm) < 1e-9,
          def.id + ' 第 ' + i + ' 格不连续',
        );
      }
    }
  }
});

test('落格：鲁班尺 460.8mm 门派锚点', () => {
  const at = (mm: number) => {
    const r = lubanMeasure(mm, { ruler: 'luban', school: 'zheng-ying-460.8' });
    return r.hit.mark + '/' + r.hit.subMark + '/' + r.cycles;
  };
  assert.equal(at(460.8), '财/财德/1');
  assert.equal(at(500), '财/六合/1');
  assert.equal(at(1080), '离/失脱/2');
});

test('落格：丁兰尺 390mm 门派锚点', () => {
  const at = (mm: number) => {
    const r = lubanMeasure(mm, { ruler: 'dinglan', school: 'common-390' });
    return r.hit.mark + '/' + r.hit.subMark + '/' + r.cycles;
  };
  assert.equal(at(39), '害/口舌/0');
  assert.equal(at(1000), '官/横财/2');
});

test('默认口径：鲁班尺现代通行门派，且回显到 conventions', () => {
  const r = lubanMeasure(500);
  assert.equal(r.ruler, DEFAULT_RULER);
  assert.equal(r.school, LUBAN_RULER.defaultSchool);
  assert.equal(r.conventions.ruler, 'luban');
  assert.equal(r.conventions.school, LUBAN_RULER.defaultSchool);
  assert.equal(r.conventions.lengthMm, 429);
  assert.equal(typeof r.conventions.scope, 'string');
});

test('门派可切换：换门派尺长随之改变并回显', () => {
  const a = lubanMeasure(500, { ruler: 'luban', school: 'zheng-ying-460.8' });
  const b = lubanMeasure(500, { ruler: 'luban', school: 'modern-504' });
  assert.equal(a.lengthMm, 460.8);
  assert.equal(b.lengthMm, 504);
  assert.equal(a.schoolName.includes('460.8'), true);
  assert.equal(b.conventions.school, 'modern-504');
});

test('循环：整数倍尺长回到起点小格', () => {
  const scale = rulerScale('dinglan', 'tai-chi-387.8');
  const r = lubanMeasure(387.8, { ruler: 'dinglan', school: 'tai-chi-387.8' });
  assert.equal(r.cycles, 1);
  assert.equal(r.remainderMm, 0);
  assert.equal(r.hit.subIndex, 0);
  assert.equal(r.hit.subMark, scale.subSegments[0].subMark);
});

test('非法输入：负值与非有限值抛错，未知尺制/门派抛错', () => {
  assert.throws(() => lubanMeasure(-1), /不能为负/);
  assert.throws(() => lubanMeasure(Number.NaN), /有限数值/);
  assert.throws(() => rulerDefinition('nope' as never), /未知的尺制/);
  assert.throws(() => rulerSchool(LUBAN_RULER, 'nope'), /无此门派/);
});

test('合规：结果不含吉凶判定字段（刻度名只作事实回显）', () => {
  const r = lubanMeasure(500);
  const banned = ['吉凶', '运势', '预测', '改运', '命理', '占卜', 'auspicious', 'ominous', 'lucky', 'fortune'];
  const keys: string[] = [];
  const walk = (v: unknown): void => {
    if (v === null || typeof v !== 'object') return;
    for (const k of Object.keys(v as Record<string, unknown>)) {
      keys.push(k);
      walk((v as Record<string, unknown>)[k]);
    }
  };
  walk(r.conventions);
  walk(r.hit);
  for (const k of keys) {
    for (const b of banned) assert.equal(k.toLowerCase().includes(b.toLowerCase()), false, '键名含禁用词：' + k);
  }
});

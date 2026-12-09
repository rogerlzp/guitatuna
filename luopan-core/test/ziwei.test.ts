import { test } from 'node:test';
import assert from 'node:assert/strict';

import {
  ZIWEI_PALACE_NAMES,
  ZIWEI_MAJOR_STARS,
  ziweiChart,
  ziweiFromSolar,
  ziweiTianfuIndex,
  hourToTimeIndex,
  type ZiweiChart,
} from '../src/ziwei/ziwei.ts';

/** 北京墙钟 -> UTC 毫秒 */
function beijingUtcMs(y: number, m: number, d: number, hour: number): number {
  return Date.UTC(y, m - 1, d, hour, 0, 0) - 8 * 3600 * 1000;
}

/** 单宫主星序列：name|brightness|mutagen，排序后拼接 */
function starKey(chart: ZiweiChart, palaceIndex: number): string {
  return chart.palaces[palaceIndex].majorStars
    .map((s) => s.name + '|' + s.brightness + '|' + (s.mutagen ?? ''))
    .sort()
    .join(';');
}

test('紫微：冻结锚点 2000-8-16 寅时（与 iztro 逐项核对）', () => {
  const r = ziweiFromSolar(beijingUtcMs(2000, 8, 16, 3)); // 03:00 属寅时
  assert.equal(r.timeIndex, 2);
  assert.equal(r.soulIndex, 4);
  assert.equal(r.bodyIndex, 8);
  assert.equal(r.fiveElementsClass.name, '木三局');
  assert.equal(r.soul, '破军');
  assert.equal(r.body, '文昌');
  // 命宫（index 4，午）紫微
  assert.equal(r.palaces[4].name, '命宫');
  assert.equal(r.palaces[4].heavenlyStem + r.palaces[4].earthlyBranch, '壬午');
  assert.equal(starKey(r, 4), '紫微|庙|');
  // 财帛（index 0，寅）武曲[权]、天相
  assert.equal(starKey(r, 0), '天相|庙|;武曲|得|权');
  // 疾厄（index 11，丑）天同[忌]、巨门
  assert.equal(starKey(r, 11), '天同|不|忌;巨门|不|');
  // 官禄（index 8，戌）廉贞、天府；身宫落此
  assert.equal(r.palaces[8].isBodyPalace, true);
  assert.equal(starKey(r, 8), '天府|庙|;廉贞|利|');
  // 迁移（index 10，子）贪狼
  assert.equal(starKey(r, 10), '贪狼|旺|');
});

test('紫微：晚子时（23:00-24:00）归次日、按子时排', () => {
  const late = ziweiFromSolar(beijingUtcMs(2000, 8, 16, 23));
  const morning = ziweiFromSolar(beijingUtcMs(2000, 8, 17, 0));
  assert.equal(late.rawTimeIndex, 12);
  assert.equal(late.timeIndex, 0);
  assert.equal(late.soulIndex, morning.soulIndex);
  assert.equal(late.bodyIndex, morning.bodyIndex);
  assert.equal(late.fiveElementsClass.name, morning.fiveElementsClass.name);
});

test('紫微：十二宫结构不变量（主星恒 14、宫名唯一、宫干顺行）', () => {
  const stems = '甲乙丙丁戊己庚辛壬癸';
  for (let y = 1990; y <= 2020; y += 5) {
    for (const [m, d] of [[1, 1], [2, 15], [6, 30], [9, 9], [12, 31]] as const) {
      for (let t = 0; t <= 12; t++) {
        const hour = t === 0 ? 0 : t === 12 ? 23 : 2 * t - 1;
        const r = ziweiFromSolar(beijingUtcMs(y, m, d, hour));
        const starCount = r.palaces.reduce((n, p) => n + p.majorStars.length, 0);
        assert.equal(starCount, 14, `${y}-${m}-${d} t=${t} 主星应恒为 14`);
        const names = new Set(r.palaces.map((p) => p.name));
        assert.equal(names.size, 12, `${y}-${m}-${d} t=${t} 宫名应互不相同`);
        assert.equal(r.palaces[r.soulIndex].name, '命宫');
        for (let i = 1; i < 12; i++) {
          const prev = stems.indexOf(r.palaces[i - 1].heavenlyStem);
          const cur = stems.indexOf(r.palaces[i].heavenlyStem);
          assert.equal((prev + 1) % 10, cur, `${y}-${m}-${d} t=${t} 宫干应自寅宫顺行`);
        }
      }
    }
  }
  assert.deepEqual([...ZIWEI_PALACE_NAMES].length, 12);
  assert.deepEqual([...ZIWEI_MAJOR_STARS].length, 14);
});

test('紫微：天府与紫微相对（寅申同宫），日与局数驱动', () => {
  for (let day = 1; day <= 30; day++) {
    const { ziweiIndex, tianfuIndex } = ziweiTianfuIndex(day, 3);
    assert.equal(tianfuIndex, ((12 - ziweiIndex) % 12 + 12) % 12, `日 ${day} 天府应与紫微相对`);
  }
});

test('紫微：小时 -> 时辰序号（0 早子、12 晚子）', () => {
  assert.equal(hourToTimeIndex(0), 0);
  assert.equal(hourToTimeIndex(1), 1);
  assert.equal(hourToTimeIndex(12), 6);
  assert.equal(hourToTimeIndex(13), 7);
  assert.equal(hourToTimeIndex(22), 11);
  assert.equal(hourToTimeIndex(23), 12);
});

test('紫微：大限/小限随性别定向，缺省性别不计算', () => {
  // 2000-8-16 寅时 = 庚辰年，木三局（起运 3 岁），命宫在 index 4（午）
  const male = ziweiFromSolar(beijingUtcMs(2000, 8, 16, 3), { gender: 'male' });
  const female = ziweiFromSolar(beijingUtcMs(2000, 8, 16, 3), { gender: 'female' });
  const none = ziweiFromSolar(beijingUtcMs(2000, 8, 16, 3));

  // 大限：命宫起（辰=阳），阳男顺行、阴女逆行
  assert.deepEqual(male.palaces[4].decadal, { range: [3, 12], heavenlyStem: '壬', earthlyBranch: '午' });
  assert.deepEqual(male.palaces[0].decadal, { range: [83, 92], heavenlyStem: '戊', earthlyBranch: '寅' });
  assert.deepEqual(female.palaces[8].decadal, { range: [83, 92], heavenlyStem: '丙', earthlyBranch: '戌' });

  // 小限：辰年 1 岁起宫于戌（宫位 8），男顺女逆
  assert.deepEqual(male.palaces[4].yearlyAges, [9, 21, 33, 45, 57, 69, 81, 93, 105, 117]);
  assert.deepEqual(female.palaces[4].yearlyAges, [5, 17, 29, 41, 53, 65, 77, 89, 101, 113]);

  // 缺省性别：不算大限与小限
  assert.equal(none.palaces[4].decadal, null);
  assert.deepEqual(none.palaces[4].yearlyAges, []);
});

test('紫微：纯函数入口 ziweiChart 不接受日期、只依赖显式输入', () => {
  const r = ziweiChart({
    yearStemIndex: 6, // 庚
    yearBranchIndex: 4, // 辰
    lunarMonth: 7,
    lunarDay: 16,
    isLeapMonth: false,
    timeIndex: 2,
  });
  assert.equal(r.palaces.length, 12);
  assert.equal(r.conventions.yearStem, '庚');
  assert.equal(r.conventions.yearBranch, '辰');
  assert.equal(r.conventions.lateZiRule, 'next-day');
});

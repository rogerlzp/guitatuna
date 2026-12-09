import { test } from 'node:test';
import assert from 'node:assert/strict';

import {
  TRIGRAM_LINES,
  HEXAGRAM_NAMES,
  SIX_RELATIVES,
  castByNumbers,
  castByCoins,
  installLiuyao,
  meihuaAnalysis,
  liuyaoFromCast,
  liuyaoFromSolar,
  sixRelative,
} from '../src/liuyao/liuyao.ts';

/** 北京墙钟 -> UTC 毫秒 */
function beijingUtcMs(y: number, m: number, d: number, hour: number, minute = 0): number {
  return Date.UTC(y, m - 1, d, hour, minute, 0) - 8 * 3600 * 1000;
}

test('六爻：数字起卦锚点（1,1）与（1,5）', () => {
  const a = castByNumbers(1, 1);
  assert.equal(a.original.name, '乾为天');
  assert.deepEqual(a.movingLines, [2]);
  assert.equal(a.changed.name, '天火同人');

  const b = castByNumbers(1, 5);
  assert.equal(b.original.name, '天风姤');
  assert.deepEqual(b.movingLines, [6]);
  assert.equal(b.changed.name, '泽风大过');
});

test('六爻：摇卦锚点（全三背 / 全零背）', () => {
  const allYang = castByCoins([3, 3, 3, 3, 3, 3]);
  assert.equal(allYang.original.name, '乾为天');
  assert.deepEqual(allYang.movingLines, [1, 2, 3, 4, 5, 6]);
  assert.equal(allYang.changed.name, '坤为地');
  assert.equal(allYang.linesDetail[0].coinName, '老阳');

  const allYin = castByCoins([0, 0, 0, 0, 0, 0]);
  assert.equal(allYin.original.name, '坤为地');
  assert.deepEqual(allYin.movingLines, [1, 2, 3, 4, 5, 6]);
  assert.equal(allYin.changed.name, '乾为天');
  assert.equal(allYin.linesDetail[0].coinName, '老阴');
});

test('六爻：乾为天装卦（甲日）——纳甲 / 六亲 / 世应 / 六神', () => {
  const inst = installLiuyao([1, 1, 1, 1, 1, 1], { dayStemIndex: 0 }); // 甲
  assert.equal(inst.hexagramName, '乾为天');
  assert.equal(inst.palaceName, '乾宫');
  assert.equal(inst.palaceElement, '金');
  assert.equal(inst.sequenceName, '本宫卦');
  assert.equal(inst.worldLine, 6);
  assert.equal(inst.respondLine, 3);
  assert.deepEqual(
    inst.lines.map((l) => l.gan + l.zhi),
    ['甲子', '甲寅', '甲辰', '壬午', '壬申', '壬戌'],
  );
  assert.deepEqual(
    inst.lines.map((l) => l.relative),
    ['子孙', '妻财', '父母', '官鬼', '兄弟', '父母'],
  );
  assert.deepEqual(
    inst.lines.map((l) => l.spirit),
    ['青龙', '朱雀', '勾陈', '螣蛇', '白虎', '玄武'],
  );
  assert.equal(inst.lines[5].isWorld, true);
  assert.equal(inst.lines[2].isRespond, true);
  assert.equal(inst.lines.every((l) => l.hidden === null), true);
});

test('六爻：天风姤装卦（甲日）——一世卦 / 伏神', () => {
  const cast = castByNumbers(1, 5);
  const inst = liuyaoFromCast(cast, { dayStemIndex: 0 }).installation;
  assert.equal(inst.hexagramName, '天风姤');
  assert.equal(inst.palaceName, '乾宫');
  assert.equal(inst.sequenceName, '一世');
  assert.equal(inst.worldLine, 1);
  assert.equal(inst.respondLine, 4);
  assert.deepEqual(
    inst.lines.map((l) => l.gan + l.zhi),
    ['辛丑', '辛亥', '辛酉', '壬午', '壬申', '壬戌'],
  );
  // 六亲不全，取本宫首卦（乾为天）的甲寅妻财伏于二爻
  const hidden = inst.lines.filter((l) => l.hidden !== null);
  assert.deepEqual(hidden.map((l) => l.position), [2]);
  assert.equal(hidden[0].hidden?.gan + hidden[0].hidden?.zhi, '甲寅');
  assert.equal(hidden[0].hidden?.relative, '妻财');
});

test('六爻：时间起卦锚点 2026-06-15 06:30 北京', () => {
  const r = liuyaoFromSolar(beijingUtcMs(2026, 6, 15, 6, 30));
  assert.equal(r.beijingHour, 6);
  assert.equal(r.lunar.monthNumber, 5);
  assert.equal(r.lunar.lunarDay, 1);
  assert.equal((r.dayGanzhi?.stem ?? '') + (r.dayGanzhi?.branch ?? ''), '庚申');
  assert.equal(r.cast.original.name, '风天小畜');
  assert.deepEqual(r.cast.movingLines, [5]);
  assert.equal(r.cast.changed.name, '山天大畜');
  assert.equal(r.meihua?.bodyTrigram.name, '乾');
  assert.equal(r.meihua?.useTrigram.name, '巽');
  assert.equal(r.meihua?.mutual.name, '火泽睽');
});

test('六爻：梅花体用（动爻所在之卦为用，另一卦为体）', () => {
  const mh = meihuaAnalysis(castByNumbers(1, 5)); // 天风姤，动 6 在上卦
  assert.equal(mh.useTrigram.name, '乾'); // 上卦
  assert.equal(mh.bodyTrigram.name, '巽'); // 下卦
});

test('六爻：多动爻时无梅花体用', () => {
  const r = liuyaoFromCast(castByCoins([3, 0, 1, 1, 2, 2]));
  assert.deepEqual(r.cast.movingLines, [1, 2]);
  assert.equal(r.meihua, null);
});

test('六爻：结构不变量（64 卦唯一、八宫覆盖、卦画合法、六亲五类）', () => {
  const names = HEXAGRAM_NAMES.flat();
  assert.equal(names.length, 64);
  assert.equal(new Set(names).size, 64);
  for (const tri of TRIGRAM_LINES) {
    assert.equal(tri.length, 3);
    assert.equal(tri.every((v) => v === 0 || v === 1), true);
  }
  assert.equal(new Set(TRIGRAM_LINES.map((t) => t.join(''))).size, 8);
  // 每个上/下卦组合都能装卦，且六亲均落在五类内
  let count = 0;
  for (let u = 0; u < 8; u++) {
    for (let l = 0; l < 8; l++) {
      const inst = installLiuyao([...TRIGRAM_LINES[l], ...TRIGRAM_LINES[u]]);
      assert.equal(inst.lines.length, 6);
      for (const line of inst.lines) assert.ok(SIX_RELATIVES.includes(line.relative as never));
      count += 1;
    }
  }
  assert.equal(count, 64);
  assert.equal(SIX_RELATIVES.length, 5);
});

test('六爻：纯函数入口不接受日期（未给日干则六神为 null）', () => {
  const inst = installLiuyao([1, 1, 1, 1, 1, 1]);
  assert.equal(inst.lines.every((l) => l.spirit === null), true);
  assert.equal(inst.conventions.dayStem, null);
});

test('六爻：六亲生克口诀（以乾宫金为我）', () => {
  assert.equal(sixRelative('金', '水'), '子孙');
  assert.equal(sixRelative('金', '木'), '妻财');
  assert.equal(sixRelative('金', '土'), '父母');
  assert.equal(sixRelative('金', '火'), '官鬼');
  assert.equal(sixRelative('金', '金'), '兄弟');
});

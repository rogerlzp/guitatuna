import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';

// 轻量加载 TS 中的逻辑验证（通过 tsx 或直接检查源码数据结构；Node 22+ 原生 strip-types 支持）
const yijingPath = path.resolve(import.meta.dirname, '../src/lib/yijing.ts');
const mod = await import(yijingPath);

const {
  TRIGRAMS,
  HEXAGRAMS,
  hexagramByBits,
  hexagramByNumber,
  cuoGuaBits,
  zongGuaBits,
  huGuaBits,
  bianGuaBits,
  jingfangPalaceOf,
  hexagramsInPalace,
} = mod;

// 1. 八卦 0..7 完整覆盖
assert.equal(TRIGRAMS.length, 8);
assert.deepEqual(
  TRIGRAMS.map((t) => t.bits).sort((a, b) => a - b),
  [0, 1, 2, 3, 4, 5, 6, 7],
);

// 2. 六十四卦 1..64 与 0..63 双射
assert.equal(HEXAGRAMS.length, 64);
const seenNum = new Set();
const seenBits = new Set();
for (const h of HEXAGRAMS) {
  assert.ok(h.number >= 1 && h.number <= 64);
  assert.ok(!seenNum.has(h.number), `Duplicate number: ${h.number}`);
  seenNum.add(h.number);

  assert.ok(h.bits >= 0 && h.bits <= 63);
  assert.ok(!seenBits.has(h.bits), `Duplicate bits: ${h.bits} (${h.fullName})`);
  seenBits.add(h.bits);

  assert.ok(h.judgement.trim().length > 0, `Empty judgement: ${h.fullName}`);
  assert.ok(h.image.trim().length > 0, `Empty image: ${h.fullName}`);
}

// 3. 经典关键卦象与数理恒等式
assert.equal(hexagramByNumber(1).fullName, '乾为天');
assert.equal(hexagramByNumber(2).fullName, '坤为地');
assert.equal(hexagramByNumber(3).fullName, '水雷屯');
assert.equal(hexagramByNumber(4).fullName, '山水蒙');
assert.equal(hexagramByNumber(11).fullName, '地天泰');
assert.equal(hexagramByNumber(12).fullName, '天地否');
assert.equal(hexagramByNumber(63).fullName, '水火既济');
assert.equal(hexagramByNumber(64).fullName, '火水未济');

// 既济 ↔ 未济 互为错卦亦互为综卦
assert.equal(hexagramByBits(cuoGuaBits(hexagramByNumber(63).bits)).number, 64);
assert.equal(hexagramByBits(zongGuaBits(hexagramByNumber(63).bits)).number, 64);
// 屯 ↔ 蒙 互为综卦
assert.equal(hexagramByBits(zongGuaBits(hexagramByNumber(3).bits)).number, 4);
// 旅 (56) 互卦为大过 (28)
assert.equal(hexagramByBits(huGuaBits(hexagramByNumber(56).bits)).number, 28);

for (let b = 0; b < 64; b++) {
  assert.equal(cuoGuaBits(cuoGuaBits(b)), b);
  assert.equal(zongGuaBits(zongGuaBits(b)), b);
  assert.equal(bianGuaBits(b, 0), b);
}

// 4. 京房八宫 8×8 无遗漏划分
const palaceSet = new Set();
for (const t of TRIGRAMS) {
  const list = hexagramsInPalace(t.name);
  assert.equal(list.length, 8, `Palace ${t.name} length != 8`);
  assert.equal(list[0].upper, list[0].lower, `First of palace ${t.name} must be pure`);
  for (const h of list) {
    palaceSet.add(h.bits);
    assert.equal(jingfangPalaceOf(h.bits).palaceName, t.name);
  }
}
assert.equal(palaceSet.size, 64);

// 5. 静态文本禁词自检（yijing.ts 内除声明外不应出现占卜改运话术）
const src = fs.readFileSync(yijingPath, 'utf8');
assert.ok(!src.includes('改命') && !src.includes('转运') && !src.includes('破太岁'));

console.log('verify-yijing OK: 64 hexagrams, bijective 6-bit map, cuo/zong/hu/bian, 8x8 Jingfang palaces verified.');

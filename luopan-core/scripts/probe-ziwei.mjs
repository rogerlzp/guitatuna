// 探针：查看 iztro 紫微斗数输出的结构与字段，用于设计 luopan-core 原生实现与对拍门禁。
// 用法：node scripts/probe-ziwei.mjs
import pkg from 'iztro';

const { astro } = pkg;

const cases = [
  { solar: '2000-8-16', timeIndex: 2, gender: '女' },
  { solar: '1990-1-1', timeIndex: 0, gender: '男' },
  { solar: '1984-2-4', timeIndex: 6, gender: '男' },
];

for (const c of cases) {
  console.log('==================================================');
  console.log('输入', c.solar, '时辰序号', c.timeIndex, c.gender);
  const a = astro.bySolar(c.solar, c.timeIndex, c.gender, true, 'zh-CN');
  console.log('solarDate      :', a.solarDate);
  console.log('lunarDate      :', a.lunarDate);
  console.log('chineseDate    :', a.chineseDate);
  console.log('time           :', a.time);
  console.log('timeRange      :', a.timeRange);
  console.log('sign           :', a.sign);
  console.log('zodiac         :', a.zodiac);
  console.log('soul(命主)     :', a.soul);
  console.log('body(身主)     :', a.body);
  console.log('fiveElements   :', a.fiveElementsClass);
  console.log('palaces 数量   :', a.palaces.length);
  const ming = a.palaces.find((p) => p.name === '命宫');
  console.log('命宫 index/干支:', ming.index, ming.heavenlyStem + ming.earthlyBranch);
  const shen = a.palaces.filter((p) => p.isBodyPalace);
  console.log('身宫落在       :', shen.map((p) => p.name).join(','));
  console.log('--- 十二宫 ---');
  for (const p of a.palaces) {
    const major = p.majorStars.map((s) => s.name + (s.brightness ? `(${s.brightness})` : '') + (s.mutagen ? `[${s.mutagen}]` : '')).join(' ');
    const minor = p.minorStars.map((s) => s.name + (s.mutagen ? `[${s.mutagen}]` : '')).join(' ');
    console.log(
      String(p.index).padStart(2),
      p.name.padEnd(4),
      p.heavenlyStem + p.earthlyBranch,
      '| 主星:', major.padEnd(30),
      '| 辅星:', minor,
    );
  }
  console.log('命主星(soul) / 身主星(body) 见上');
}

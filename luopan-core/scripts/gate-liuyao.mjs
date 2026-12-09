// 六爻 / 梅花易数门禁：本引擎（src/liuyao/liuyao.ts）自检 + 起卦输入与 lunar-javascript（MIT）对拍。
//
// 说明：lunar-javascript **没有六爻纳甲**（其 getLiuYao() 返回的是「六曜」，与六爻无关），
// 因此对拍范围只能是**起卦输入**——农历月/日、年支、时支；装卦（纳甲/六亲/世应/六神/伏神）
// 无外部基准，靠口诀表逐条核对 + 人工冻结锚点作回归护栏。
//
// 本门禁做四件事：
//   A 数据不变量：六十四卦名唯一且覆盖、八宫覆盖 64 卦、六亲生克自洽
//   B 起卦输入对拍：时间起卦的农历月/日/年支/时支与 lunar-javascript 一致
//   C 口诀表核对：纳甲歌、八纯卦世应、六亲、六神起法逐条核对
//   D 冻结锚点：手工核对过的样例，值写死；实现一旦改动即失败
//
// 判定型：任一不通过即 process.exit(1)。
//
// 用法：node scripts/gate-liuyao.mjs [起始年] [结束年] [步长天]
import { createRequire } from 'node:module';
import {
  TRIGRAM_NAMES, TRIGRAM_ELEMENTS, TRIGRAM_LINES, TRIGRAM_NAJIA,
  HEXAGRAM_NAMES, SIX_RELATIVES, SIX_SPIRITS, COIN_YAO_NAMES,
  castByTime, castByNumbers, castByCoins, installLiuyao, meihuaAnalysis, sixRelative, spiritStartIndex,
  liuyaoFromSolar,
} from '../src/liuyao/liuyao.ts';
import { BRANCHES } from '../src/cal/ganzhi.ts';

const require = createRequire(import.meta.url);
const { Solar } = require('lunar-javascript');

const failures = [];
function check(name, pass, detail) {
  console.log((pass ? '  PASS  ' : '  FAIL  ') + name);
  console.log('        ' + detail);
  if (!pass) failures.push(name + '：' + detail);
}

// --------------------------------------------------------------------------
// A. 数据不变量
// --------------------------------------------------------------------------
{
  const bad = [];
  // 六十四卦名：64 个且互不相同
  const names = [];
  for (let u = 0; u < 8; u++) for (let l = 0; l < 8; l++) names.push(HEXAGRAM_NAMES[u][l]);
  if (names.length !== 64) bad.push('卦名数 ' + names.length);
  if (new Set(names).size !== 64) bad.push('卦名有重复');
  // 八卦卦画：各 3 爻、八个互不相同
  const tset = new Set();
  for (let i = 0; i < 8; i++) {
    if (TRIGRAM_LINES[i].length !== 3) bad.push(TRIGRAM_NAMES[i] + ' 卦画长度非 3');
    if (!TRIGRAM_LINES[i].every((v) => v === 0 || v === 1)) bad.push(TRIGRAM_NAMES[i] + ' 卦画含非 0/1');
    tset.add(TRIGRAM_LINES[i].join(''));
  }
  if (tset.size !== 8) bad.push('八卦卦画有重复');
  // 八宫覆盖 64 卦：每宫的 8 卦合起来恰为全部 64 卦，且每宫内部互不相同
  const all = new Set();
  for (let p = 0; p < 8; p++) {
    const pure = [...TRIGRAM_LINES[p], ...TRIGRAM_LINES[p]];
    const flipsList = [[], [0], [0, 1], [0, 1, 2], [0, 1, 2, 3], [0, 1, 2, 3, 4], [0, 1, 2, 4], [4]];
    const inPalace = new Set();
    for (const flips of flipsList) {
      const k = pure.map((v, i) => (flips.includes(i) ? 1 - v : v)).join('');
      if (inPalace.has(k)) bad.push(TRIGRAM_NAMES[p] + '宫内部重复 ' + k);
      inPalace.add(k);
      all.add(k);
    }
    if (inPalace.size !== 8) bad.push(TRIGRAM_NAMES[p] + '宫卦数 ' + inPalace.size);
  }
  if (all.size !== 64) bad.push('八宫合计 ' + all.size + ' 卦，未覆盖 64');
  // 六亲生克自洽：五类各一，且用乾宫（金）逐支核对口径
  const rels = new Set([
    sixRelative('金', '金'), sixRelative('金', '水'), sixRelative('金', '木'),
    sixRelative('金', '火'), sixRelative('金', '土'),
  ]);
  if (rels.size !== 5) bad.push('六亲五类未齐：' + Array.from(rels).join('/'));
  if (sixRelative('金', '水') !== '子孙') bad.push('金生水应为子孙');
  if (sixRelative('金', '土') !== '父母') bad.push('土生金应为父母');
  if (sixRelative('金', '火') !== '官鬼') bad.push('火克金应为官鬼');
  if (sixRelative('金', '木') !== '妻财') bad.push('金克木应为妻财');
  if (sixRelative('金', '金') !== '兄弟') bad.push('同应为兄弟');
  check('A 数据不变量', bad.length === 0, bad.length === 0 ? '64 卦名唯一；八宫各 8 卦覆盖 64；六亲五类自洽' : bad.join(' | '));
}

// --------------------------------------------------------------------------
// B. 起卦输入对拍：本引擎 vs lunar-javascript
// --------------------------------------------------------------------------
const HOURS = [0, 5, 12, 23];
function beijingUtcMs(y, m, d, h) {
  return Date.UTC(y, m - 1, d, h, 0, 0) - 8 * 3600 * 1000;
}
{
  const fromYear = Number(process.argv[2] ?? 2015);
  const toYear = Number(process.argv[3] ?? 2024);
  const stepDays = Number(process.argv[4] ?? 17);
  const bad = [];
  let total = 0;
  const samples = [];
  for (let y = fromYear; y <= toYear; y++) {
    for (let doy = 0; doy < 366; doy += stepDays) {
      const base = Date.UTC(y, 0, 1) + doy * 86400000;
      const dt = new Date(base);
      if (dt.getUTCFullYear() !== y) continue;
      const m = dt.getUTCMonth() + 1;
      const d = dt.getUTCDate();
      for (const h of HOURS) {
        total += 1;
        const r = liuyaoFromSolar(beijingUtcMs(y, m, d, h));
        const lj = Solar.fromYmdHms(y, m, d, h, 0, 0).getLunar();
        const ljMonth = Math.abs(lj.getMonth());
        const ljDay = lj.getDay();
        const ljYearZhi = BRANCHES.indexOf(lj.getYearZhi()) + 1;
        const ljHourZhi = BRANCHES.indexOf(lj.getTimeZhi()) + 1;
        const got = {
          month: r.cast.inputs.lunarMonth,
          day: r.cast.inputs.lunarDay,
          yearZhi: r.cast.inputs.yearBranchNumber,
          hourZhi: r.cast.inputs.hourBranchNumber,
        };
        const want = { month: ljMonth, day: ljDay, yearZhi: ljYearZhi, hourZhi: ljHourZhi };
        for (const k of ['month', 'day', 'yearZhi', 'hourZhi']) {
          if (got[k] !== want[k]) {
            bad.push(`${y}-${m}-${d} ${h}:00 ${k} 我=${got[k]} 对方=${want[k]}`);
            break;
          }
        }
        // 由输入重算上/下卦与动爻，确认与起卦结果自洽
        const upperNum = ((got.yearZhi + got.month + got.day - 1) % 8) + 1;
        const lowerNum = ((got.yearZhi + got.month + got.day + got.hourZhi - 1) % 8) + 1;
        if (r.cast.inputs.upperNumber !== upperNum) bad.push(`${y}-${m}-${d} 上卦数不自洽`);
        if (r.cast.inputs.lowerNumber !== lowerNum) bad.push(`${y}-${m}-${d} 下卦数不自洽`);
      }
    }
  }
  const sample = bad.slice(0, 8);
  check(
    'B 起卦输入对拍（vs lunar-javascript）',
    bad.length === 0,
    bad.length === 0
      ? `${total} 个时刻的农历月/日、年支、时支与 lunar-javascript 全部一致`
      : `不一致 ${bad.length} / ${total}：${sample.join(' | ')}`,
  );
}

// --------------------------------------------------------------------------
// C. 口诀表核对
// --------------------------------------------------------------------------
{
  const bad = [];
  // C1 纳甲歌：乾金甲子外壬午、坎水戊寅外戊申、艮土丙辰外丙戌、震木庚子外庚午、
  //            巽木辛丑外辛未、离火己卯外己酉、坤土乙未外癸丑、兑金丁巳外丁亥
  const expectedNajia = {
    乾: ['甲子', '甲寅', '甲辰', '壬午', '壬申', '壬戌'],
    兑: ['丁巳', '丁卯', '丁丑', '丁亥', '丁酉', '丁未'],
    离: ['己卯', '己丑', '己亥', '己酉', '己未', '己巳'],
    震: ['庚子', '庚寅', '庚辰', '庚午', '庚申', '庚戌'],
    巽: ['辛丑', '辛亥', '辛酉', '辛未', '辛巳', '辛卯'],
    坎: ['戊寅', '戊辰', '戊午', '戊申', '戊戌', '戊子'],
    艮: ['丙辰', '丙午', '丙申', '丙戌', '丙子', '丙寅'],
    坤: ['乙未', '乙巳', '乙卯', '癸丑', '癸亥', '癸酉'],
  };
  for (let i = 0; i < 8; i++) {
    const got = [...TRIGRAM_NAJIA[i].inner, ...TRIGRAM_NAJIA[i].outer].map(([g, z]) => g + z);
    if (got.join('') !== expectedNajia[TRIGRAM_NAMES[i]].join('')) {
      bad.push(TRIGRAM_NAMES[i] + ' 纳甲 ' + got.join(',') + ' 期望 ' + expectedNajia[TRIGRAM_NAMES[i]].join(','));
    }
  }
  // C2 八纯卦世应在六、应三
  for (let p = 0; p < 8; p++) {
    const inst = installLiuyao([...TRIGRAM_LINES[p], ...TRIGRAM_LINES[p]], {});
    if (inst.worldLine !== 6 || inst.respondLine !== 3) {
      bad.push(TRIGRAM_NAMES[p] + '为' + inst.hexagramName + ' 世应 ' + inst.worldLine + '/' + inst.respondLine + ' 期望 6/3');
    }
  }
  // C3 乾宫卦序（京房八宫）：名与世爻
  const qianPalace = [
    ['乾为天', 6], ['天风姤', 1], ['天山遁', 2], ['天地否', 3],
    ['风地观', 4], ['山地剥', 5], ['火地晋', 4], ['火天大有', 3],
  ];
  const flipsList = [[], [0], [0, 1], [0, 1, 2], [0, 1, 2, 3], [0, 1, 2, 3, 4], [0, 1, 2, 4], [4]];
  const pureQian = [...TRIGRAM_LINES[0], ...TRIGRAM_LINES[0]];
  flipsList.forEach((flips, seq) => {
    const lines = pureQian.map((v, i) => (flips.includes(i) ? 1 - v : v));
    const inst = installLiuyao(lines, {});
    if (inst.hexagramName !== qianPalace[seq][0] || inst.worldLine !== qianPalace[seq][1] || inst.palaceName !== '乾宫') {
      bad.push('乾宫第' + seq + '卦 我=' + inst.hexagramName + '/世' + inst.worldLine + ' 期望=' + qianPalace[seq][0] + '/世' + qianPalace[seq][1]);
    }
  });
  // C4 六神起法：甲乙青龙、丙丁朱雀、戊勾陈、己螣蛇、庚辛白虎、壬癸玄武
  const expectedStart = ['青龙', '青龙', '朱雀', '朱雀', '勾陈', '螣蛇', '白虎', '白虎', '玄武', '玄武'];
  const stemNames = ['甲', '乙', '丙', '丁', '戊', '己', '庚', '辛', '壬', '癸'];
  for (let s = 0; s < 10; s++) {
    const got = SIX_SPIRITS[spiritStartIndex(s)];
    if (got !== expectedStart[s]) bad.push(stemNames[s] + '日起 ' + got + ' 期望 ' + expectedStart[s]);
  }
  check('C 口诀表核对', bad.length === 0, bad.length === 0 ? '纳甲 8 卦、八纯卦世应、乾宫八序、六神十日干逐条一致' : bad.join(' | '));
}

// --------------------------------------------------------------------------
// D. 冻结锚点（人工核对，值写死）
// --------------------------------------------------------------------------
{
  const bad = [];
  const yao = (r) => r.lines.join('');
  const relSeq = (inst) => inst.lines.map((l) => l.relative).join('|');
  const najiaSeq = (inst) => inst.lines.map((l) => l.gan + l.zhi).join('|');

  // D1 数字起卦：乾为天·二爻动 → 天火同人
  {
    const r = castByNumbers(1, 1);
    if (r.original.name !== '乾为天' || yao(r) !== '111111' || r.movingLines.join(',') !== '2' || r.changed.name !== '天火同人' || yao(r.changed) !== '101111') {
      bad.push('数字起卦(1,1) 我=' + r.original.name + '/' + yao(r) + '/动' + r.movingLines + '/变' + r.changed.name + ' 期望=乾为天/111111/动2/天火同人');
    }
    // 体用：动爻在下卦 → 下卦为用（乾）、上卦为体（乾）
    const mh = meihuaAnalysis(r);
    if (mh.bodyTrigram.name !== '乾' || mh.useTrigram.name !== '乾') bad.push('数字起卦(1,1) 体用 我=' + mh.bodyTrigram.name + '/' + mh.useTrigram.name);
  }
  // D2 数字起卦：上乾下巽 = 天风姤·上爻动 → 泽风大过；装卦乾宫一世，六亲缺妻财，伏神妻财甲寅伏二爻
  {
    const cast = castByNumbers(1, 5);
    const inst = installLiuyao(cast.lines, { dayStemIndex: 0 });
    if (cast.original.name !== '天风姤' || cast.movingLines.join(',') !== '6' || cast.changed.name !== '泽风大过') {
      bad.push('数字起卦(1,5) 我=' + cast.original.name + '/动' + cast.movingLines + '/变' + cast.changed.name + ' 期望=天风姤/动6/泽风大过');
    }
    if (inst.palaceName !== '乾宫' || inst.sequenceName !== '一世' || inst.worldLine !== 1 || inst.respondLine !== 4) {
      bad.push('天风姤 宫/世应 我=' + inst.palaceName + '/' + inst.sequenceName + '/世' + inst.worldLine + '应' + inst.respondLine + ' 期望=乾宫/一世/世1应4');
    }
    if (najiaSeq(inst) !== '辛丑|辛亥|辛酉|壬午|壬申|壬戌') bad.push('天风姤 纳甲 我=' + najiaSeq(inst));
    if (relSeq(inst) !== '父母|子孙|兄弟|官鬼|兄弟|父母') bad.push('天风姤 六亲 我=' + relSeq(inst));
    const h2 = inst.lines[1].hidden;
    if (h2 === null || h2.gan + h2.zhi !== '甲寅' || h2.relative !== '妻财') {
      bad.push('天风姤 二爻伏神 我=' + (h2 ? h2.gan + h2.zhi + h2.relative : 'null') + ' 期望=甲寅妻财');
    }
  }
  // D3 摇卦：全三背（六爻皆老阳）→ 乾为天，六爻皆动 → 坤为地
  {
    const r = castByCoins([3, 3, 3, 3, 3, 3]);
    if (r.original.name !== '乾为天' || r.changed.name !== '坤为地' || r.movingLines.join(',') !== '1,2,3,4,5,6') {
      bad.push('摇卦全三背 我=' + r.original.name + '/变' + r.changed.name + '/动' + r.movingLines + ' 期望=乾为天/坤为地/全动');
    }
    if (r.linesDetail.map((l) => l.coinName).join('|') !== '老阳|老阳|老阳|老阳|老阳|老阳') {
      bad.push('摇卦全三背 爻名不符');
    }
  }
  // D4 摇卦：全零背（六爻皆老阴）→ 坤为地，六爻皆动 → 乾为天
  {
    const r = castByCoins([0, 0, 0, 0, 0, 0]);
    if (r.original.name !== '坤为地' || r.changed.name !== '乾为天' || r.movingLines.join(',') !== '1,2,3,4,5,6') {
      bad.push('摇卦全零背 我=' + r.original.name + '/变' + r.changed.name + ' 期望=坤为地/乾为天');
    }
  }
  // D5 乾为天装卦：乾宫本宫卦，世6应3，纳甲与六亲全表
  {
    const inst = installLiuyao([1, 1, 1, 1, 1, 1], { dayStemIndex: 0 });
    if (inst.palaceName !== '乾宫' || inst.palaceElement !== '金' || inst.sequenceName !== '本宫卦' || inst.worldLine !== 6 || inst.respondLine !== 3) {
      bad.push('乾为天 宫/世应 我=' + inst.palaceName + '/' + inst.sequenceName + '/世' + inst.worldLine + '应' + inst.respondLine);
    }
    if (najiaSeq(inst) !== '甲子|甲寅|甲辰|壬午|壬申|壬戌') bad.push('乾为天 纳甲 我=' + najiaSeq(inst));
    if (relSeq(inst) !== '子孙|妻财|父母|官鬼|兄弟|父母') bad.push('乾为天 六亲 我=' + relSeq(inst));
    if (inst.lines.map((l) => l.spirit).join('|') !== '青龙|朱雀|勾陈|螣蛇|白虎|玄武') bad.push('乾为天 六神(甲日) 我=' + inst.lines.map((l) => l.spirit).join('|'));
  }
  // D6 时间起卦：2026-06-15 06:30 北京（农历五月初一，庚申日，卯时）
  {
    const r = liuyaoFromSolar(Date.UTC(2026, 5, 15, 6, 30, 0) - 8 * 3600 * 1000);
    if (r.lunar.lunarYear !== 2026 || r.lunar.monthNumber !== 5 || r.lunar.lunarDay !== 1) {
      bad.push('2026-06-15 农历 我=' + r.lunar.lunarYear + '.' + r.lunar.monthNumber + '.' + r.lunar.lunarDay + ' 期望=2026.5.1');
    }
    if (r.dayGanzhi.stem + r.dayGanzhi.branch !== '庚申') bad.push('2026-06-15 日干支 我=' + r.dayGanzhi.stem + r.dayGanzhi.branch + ' 期望=庚申');
    if (r.cast.original.name !== '风天小畜' || r.cast.movingLines.join(',') !== '5' || r.cast.changed.name !== '山天大畜') {
      bad.push('2026-06-15 时间起卦 我=' + r.cast.original.name + '/动' + r.cast.movingLines + '/变' + r.cast.changed.name + ' 期望=风天小畜/动5/山天大畜');
    }
    if (r.meihua.bodyTrigram.name !== '乾' || r.meihua.useTrigram.name !== '巽' || r.meihua.mutual.name !== '火泽睽') {
      bad.push('2026-06-15 体用互 我=' + r.meihua.bodyTrigram.name + '/' + r.meihua.useTrigram.name + '/' + r.meihua.mutual.name + ' 期望=乾/巽/火泽睽');
    }
  }
  check('D 冻结锚点', bad.length === 0, bad.length === 0 ? '6 组锚点（数字×2、摇卦×2、装卦×1、时间起卦×1）全部命中' : bad.join(' | '));
}

console.log('');
console.log(failures.length === 0 ? '门禁通过' : '门禁未通过 ' + failures.length + ' 项');
if (failures.length > 0) {
  for (const f of failures) console.log('未通过：' + f);
  process.exit(1);
}

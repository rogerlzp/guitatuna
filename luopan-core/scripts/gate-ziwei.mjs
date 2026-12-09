// 紫微斗数对拍门禁：本引擎（src/ziwei/ziwei.ts）vs iztro 2.6.5（MIT）。
//
// 说明：紫微斗数**没有官方排盘表**，iztro 不是权威基准，但它与本引擎算法独立，
// 可用于发现实现级错误；真正的回归护栏是「从 iztro 逐盘人工核对后冻结的锚点用例」。
// 因此本门禁同时做三件事：
//   A 结构不变量：十二宫、十四主星、命身宫唯一、宫干顺行、五行局合法、大限/小限区间合法
//   B 冻结锚点：手工核对过的样例，值写死；实现一旦改动即失败
//   C 全量对拍：与 iztro 逐盘比对宫位/宫干/命身宫/五行局/十四主星/四化/亮度/命主身主/
//     辅星/杂曜/大限/小限（男女两性各一轮）
//
// 判定型：A/B 任一不通过，或 C 出现未冻结偏差，即 process.exit(1)。
//
// 用法：node scripts/gate-ziwei.mjs [起始年] [结束年] [步长天] [--full]
//   默认 2010–2019（覆盖全部十个年干）、步长 91 天、时辰 0~12，约 650 盘 × 2 性别；
//   --full 覆盖 1950–2030、步长 3 天（更慢，供发版前全量核对）。
import pkg from 'iztro';
import { ziweiFromSolar, ZIWEI_PALACE_NAMES } from '../src/ziwei/ziwei.ts';

const { astro } = pkg;

/** 本引擎性别 -> iztro 性别字形 */
function iztroGender(gender) {
  return gender === 'female' ? '女' : '男';
}

const failures = [];
function check(name, pass, detail) {
  console.log((pass ? '  PASS  ' : '  FAIL  ') + name);
  console.log('        ' + detail);
  if (!pass) failures.push(name + '：' + detail);
}

// --------------------------------------------------------------------------
// 工具：时辰序号 <-> 北京墙钟小时
// --------------------------------------------------------------------------

/** 时辰序号 -> 该时辰内的代表小时（北京墙钟 0-23）；0 早子、12 晚子 */
function hourForTimeIndex(t) {
  if (t === 0) return 0;
  if (t === 12) return 23;
  return 2 * t - 1;
}

/** 北京时间（公历墙钟）-> UTC 毫秒 */
function beijingUtcMs(y, m, d, hour) {
  return Date.UTC(y, m - 1, d, hour, 0, 0) - 8 * 3600 * 1000;
}

/** 规范化单宫主星序列：name|brightness|mutagen，排序后拼接 */
function starKey(stars) {
  return stars
    .map((s) => s.name + '|' + (s.brightness ?? '') + '|' + (s.mutagen ?? ''))
    .sort()
    .join(';');
}

/** 本引擎排盘 -> 规范化结构 */
function mine(y, m, d, t, gender) {
  const r = ziweiFromSolar(beijingUtcMs(y, m, d, hourForTimeIndex(t)), { gender });
  return {
    soul: r.soulIndex,
    body: r.bodyIndex,
    five: r.fiveElementsClass.name,
    fiveValue: r.fiveElementsClass.value,
    soulStar: r.soul,
    bodyStar: r.body,
    palaces: r.palaces.map((p) => ({
      name: p.name,
      stem: p.heavenlyStem,
      branch: p.earthlyBranch,
      stars: starKey(p.majorStars),
      minor: starKey(p.minorStars),
      adj: starKey(p.adjectiveStars),
      decadal: p.decadal,
      ages: [...p.yearlyAges],
    })),
    starCount: r.palaces.reduce((n, p) => n + p.majorStars.length, 0),
    minorCount: r.palaces.reduce((n, p) => n + p.minorStars.length, 0),
    adjCount: r.palaces.reduce((n, p) => n + p.adjectiveStars.length, 0),
  };
}

/** iztro 排盘 -> 规范化结构（与 mine 同构） */
function theirs(y, m, d, t, gender) {
  const a = astro.bySolar(`${y}-${m}-${d}`, t, iztroGender(gender), true, 'zh-CN');
  const soul = a.palaces.findIndex((p) => p.name === '命宫');
  const body = a.palaces.findIndex((p) => p.isBodyPalace);
  return {
    soul,
    body,
    five: a.fiveElementsClass,
    fiveValue: a.fiveElementsClass,
    soulStar: a.soul,
    bodyStar: a.body,
    palaces: a.palaces.map((p) => ({
      name: p.name,
      stem: p.heavenlyStem,
      branch: p.earthlyBranch,
      stars: starKey(p.majorStars),
      minor: starKey(p.minorStars),
      adj: starKey(p.adjectiveStars),
      decadal: p.decadal ?? null,
      ages: [...(p.ages ?? [])],
    })),
    starCount: a.palaces.reduce((n, p) => n + p.majorStars.length, 0),
    minorCount: a.palaces.reduce((n, p) => n + p.minorStars.length, 0),
    adjCount: a.palaces.reduce((n, p) => n + p.adjectiveStars.length, 0),
  };
}

/** 逐字段比对，返回差异描述数组 */
function diff(a, b) {
  const out = [];
  for (const k of ['soul', 'body', 'five', 'soulStar', 'bodyStar']) {
    if (a[k] !== b[k]) out.push(`${k} 我=${a[k]} 对方=${b[k]}`);
  }
  for (let i = 0; i < 12; i++) {
    const pa = a.palaces[i];
    const pb = b.palaces[i];
    if (pa.name !== pb.name) out.push(`宫${i} 名 我=${pa.name} 对方=${pb.name}`);
    if (pa.stem + pa.branch !== pb.stem + pb.branch) out.push(`宫${i} 干支 我=${pa.stem}${pa.branch} 对方=${pb.stem}${pb.branch}`);
    if (pa.stars !== pb.stars) out.push(`宫${i} 主星 我=[${pa.stars}] 对方=[${pb.stars}]`);
    if (pa.minor !== pb.minor) out.push(`宫${i} 辅星 我=[${pa.minor}] 对方=[${pb.minor}]`);
    if (pa.adj !== pb.adj) out.push(`宫${i} 杂曜 我=[${pa.adj}] 对方=[${pb.adj}]`);
    const da = pa.decadal ?? '';
    const db = pb.decadal ?? '';
    const dk = (x) => (x ? `${x.range[0]}-${x.range[1]}:${x.heavenlyStem}${x.earthlyBranch}` : '');
    if (dk(da) !== dk(db)) out.push(`宫${i} 大限 我=${dk(da)} 对方=${dk(db)}`);
    if (pa.ages.join(',') !== pb.ages.join(',')) out.push(`宫${i} 小限 我=[${pa.ages}] 对方=[${pb.ages}]`);
  }
  return out;
}

// --------------------------------------------------------------------------
// A. 结构不变量（对拍前先自检，避免拿坏数据比对）
// --------------------------------------------------------------------------
{
  const bad = [];
  let charts = 0;
  for (const gender of ['male', 'female']) {
    for (let y = 1990; y <= 2020; y += 5) {
      for (const [m, d] of [[1, 1], [2, 15], [6, 30], [9, 9], [12, 31]]) {
        for (let t = 0; t <= 12; t++) {
          const r = mine(y, m, d, t, gender);
          const tag = `${y}-${m}-${d} t=${t} ${gender}`;
          charts += 1;
          if (r.starCount !== 14) bad.push(`${tag} 主星数 ${r.starCount}`);
          if (r.minorCount !== 14) bad.push(`${tag} 辅星数 ${r.minorCount}`);
          if (r.adjCount !== 38) bad.push(`${tag} 杂曜数 ${r.adjCount}`);
          if (r.soul < 0 || r.soul > 11 || r.body < 0 || r.body > 11) bad.push(`${tag} 命身宫越界`);
          const names = new Set(r.palaces.map((p) => p.name));
          if (names.size !== 12) bad.push(`${tag} 宫名重复`);
          for (const p of r.palaces) {
            if (p.stars.split(';').filter(Boolean).length > 2) bad.push(`${tag} ${p.name} 主星超过 2`);
          }
          // 宫干顺行：相邻宫干索引差 1
          const stems = '甲乙丙丁戊己庚辛壬癸';
          for (let i = 1; i < 12; i++) {
            const prev = stems.indexOf(r.palaces[i - 1].stem);
            const cur = stems.indexOf(r.palaces[i].stem);
            if ((prev + 1) % 10 !== cur) bad.push(`${tag} 宫干未顺行 @${i}`);
          }
          if (!ZIWEI_PALACE_NAMES.includes(r.palaces[r.soul].name) || r.palaces[r.soul].name !== '命宫') {
            bad.push(`${tag} 命宫名不为命宫`);
          }
          // 大限：12 宫各占十年，区间连续无缝，起点＝五行局数
          const starts = r.palaces.map((p) => (p.decadal ? p.decadal.range[0] : NaN)).sort((a, b) => a - b);
          if (starts[0] !== r.fiveValue || starts.some((v, i) => i > 0 && v - starts[i - 1] !== 10)) {
            bad.push(`${tag} 大限区间不连续（起点应＝局数 ${r.fiveValue}）`);
          }
          for (const p of r.palaces) {
            if (!p.decadal || p.decadal.range[1] - p.decadal.range[0] !== 9) bad.push(`${tag} ${p.name} 大限区间宽度异常`);
          }
          // 小限：每宫 10 个虚岁，间隔 12，合起来恰为 1..120 的排列
          const allAges = r.palaces.flatMap((p) => p.ages).sort((a, b) => a - b);
          if (allAges.length !== 120 || allAges.some((v, i) => v !== i + 1)) bad.push(`${tag} 小限虚岁非 1..120 的排列`);
        }
      }
    }
  }
  check('A 结构不变量', bad.length === 0, bad.length === 0 ? `自检 ${charts} 盘：主星恒 14、辅星 14、杂曜 38、宫名宫干合法、大限小限区间合法` : bad.slice(0, 6).join(' | '));
}

// --------------------------------------------------------------------------
// B. 冻结锚点（人工核对，值写死）
// --------------------------------------------------------------------------
{
  const bad = [];
  // 锚点 1：2000-8-16 寅时（timeIndex 2）——与 iztro 逐项核对
  const r1 = mine(2000, 8, 16, 2, 'male');
  const expect1 = {
    soul: 4, body: 8, five: '木三局', soulStar: '破军', bodyStar: '文昌',
  };
  for (const [k, v] of Object.entries(expect1)) {
    if (r1[k] !== v) bad.push(`2000-8-16 寅 ${k} 我=${r1[k]} 期望=${v}`);
  }
  const ming1 = r1.palaces[4];
  if (ming1.name !== '命宫' || ming1.stem + ming1.branch !== '壬午' || ming1.stars !== '紫微|庙|') {
    bad.push(`2000-8-16 寅 命宫 我=${ming1.name}/${ming1.stem}${ming1.branch}/[${ming1.stars}] 期望=命宫/壬午/[紫微|庙|]`);
  }
  // 财帛宫（index 0，寅）武曲[权]、天相
  const cai1 = r1.palaces[0];
  if (cai1.name !== '财帛' || cai1.stem !== '戊' || cai1.branch !== '寅' || cai1.stars !== '天相|庙|;武曲|得|权') {
    bad.push(`2000-8-16 寅 财帛 我=${cai1.name}/${cai1.stem}${cai1.branch}/[${cai1.stars}] 期望=财帛/戊寅/[天相|庙|;武曲|得|权]`);
  }
  // 疾厄宫（index 11，丑）天同[忌]、巨门，天同「不」
  const ji1 = r1.palaces[11];
  if (ji1.name !== '疾厄' || ji1.stem + ji1.branch !== '己丑' || ji1.stars !== '天同|不|忌;巨门|不|') {
    bad.push(`2000-8-16 寅 疾厄 我=${ji1.name}/${ji1.stem}${ji1.branch}/[${ji1.stars}] 期望=疾厄/己丑/[天同|不|忌;巨门|不|]`);
  }
  // 官禄宫（index 8，戌）廉贞、天府；身宫落此
  const guan1 = r1.palaces[8];
  if (guan1.name !== '官禄' || guan1.stem + guan1.branch !== '丙戌' || guan1.stars !== '天府|庙|;廉贞|利|') {
    bad.push(`2000-8-16 寅 官禄 我=${guan1.name}/${guan1.stem}${guan1.branch}/[${guan1.stars}] 期望=官禄/丙戌/[天府|庙|;廉贞|利|]`);
  }
  // 迁移宫（index 10，子）贪狼
  const qian1 = r1.palaces[10];
  if (qian1.name !== '迁移' || qian1.stem + qian1.branch !== '戊子' || qian1.stars !== '贪狼|旺|') {
    bad.push(`2000-8-16 寅 迁移 我=${qian1.name}/${qian1.stem}${qian1.branch}/[${qian1.stars}] 期望=迁移/戊子/[贪狼|旺|]`);
  }
  // 大限（男，木三局）：命宫 3-12 壬午；财帛（寅）83-92 戊寅；迁移（子）63-72 戊子
  const decKey = (d) => (d ? `${d.range[0]}-${d.range[1]} ${d.heavenlyStem}${d.earthlyBranch}` : 'null');
  const decExpect = { 4: '3-12 壬午', 0: '83-92 戊寅', 10: '63-72 戊子' };
  for (const [i, v] of Object.entries(decExpect)) {
    if (decKey(r1.palaces[i].decadal) !== v) bad.push(`2000-8-16 寅 男 宫${i} 大限 我=${decKey(r1.palaces[i].decadal)} 期望=${v}`);
  }
  // 小限（男）：命宫（午）9,21,…117；财帛（寅）5,17,…113
  const agesSeq = (start) => Array.from({ length: 10 }, (_, j) => start + 12 * j).join(',');
  if (r1.palaces[4].ages.join(',') !== agesSeq(9)) bad.push(`2000-8-16 寅 男 命宫 小限 我=[${r1.palaces[4].ages}] 期望=[${agesSeq(9)}]`);
  if (r1.palaces[0].ages.join(',') !== agesSeq(5)) bad.push(`2000-8-16 寅 男 财帛 小限 我=[${r1.palaces[0].ages}] 期望=[${agesSeq(5)}]`);
  // 大限/小限随性别改向（女）：官禄（戌）83-92 丙戌；命宫小限 5,17,…113
  const rf = mine(2000, 8, 16, 2, 'female');
  if (decKey(rf.palaces[8].decadal) !== '83-92 丙戌') bad.push(`2000-8-16 寅 女 官禄 大限 我=${decKey(rf.palaces[8].decadal)} 期望=83-92 丙戌`);
  if (rf.palaces[4].ages.join(',') !== agesSeq(5)) bad.push(`2000-8-16 寅 女 命宫 小限 我=[${rf.palaces[4].ages}] 期望=[${agesSeq(5)}]`);

  // 锚点 2：晚子时归次日——2000-8-16 23:00 应等同 2000-8-17 子时
  const late = mine(2000, 8, 16, 12, 'male');
  const morning = mine(2000, 8, 17, 0, 'male');
  if (diff(late, morning).length !== 0) bad.push('2000-8-16 晚子时未归次日');

  // 锚点 3：缺省性别不算大限/小限（decadal 为 null、ages 为空）
  const rn = ziweiFromSolar(beijingUtcMs(2000, 8, 16, hourForTimeIndex(2)));
  if (rn.palaces.some((p) => p.decadal !== null || p.yearlyAges.length !== 0)) {
    bad.push('未传性别时仍输出了大限/小限');
  }

  check('B 冻结锚点', bad.length === 0, bad.length === 0 ? '3 组锚点（含晚子时归次日、大限/小限男女改向、缺省性别不算）全部命中' : bad.join(' | '));
}

// --------------------------------------------------------------------------
// C. 全量对拍：本引擎 vs iztro
// --------------------------------------------------------------------------
const full = process.argv.includes('--full');
const fromYear = Number(process.argv[2] ?? (full ? 1950 : 2010));
const toYear = Number(process.argv[3] ?? (full ? 2030 : 2019));
const stepDays = Number(process.argv[4] ?? (full ? 3 : 91));
{
  // 已冻结的已知偏差：键为 `y-m-d t=序号`；空表示当前零偏差
  const KNOWN_DEVIATIONS = new Set();

  let total = 0;
  let mismatched = 0;
  let known = 0;
  const samples = [];
  const unknownKeys = [];
  const t0 = Date.now();
  for (let y = fromYear; y <= toYear; y++) {
    for (let doy = 0; doy < 366; doy += stepDays) {
      const base = Date.UTC(y, 0, 1) + doy * 86400000;
      const dt = new Date(base);
      if (dt.getUTCFullYear() !== y) continue;
      const m = dt.getUTCMonth() + 1;
      const d = dt.getUTCDate();
      for (let t = 0; t <= 12; t++) {
        for (const gender of ['male', 'female']) {
          total += 1;
          const a = mine(y, m, d, t, gender);
          const b = theirs(y, m, d, t, gender);
          const ds = diff(a, b);
          if (ds.length === 0) continue;
          mismatched += 1;
          const key = `${y}-${m}-${d} t=${t} ${gender}`;
          if (KNOWN_DEVIATIONS.has(key)) {
            known += 1;
            continue;
          }
          unknownKeys.push(key);
          if (samples.length < 12) samples.push(`    ${key}  ${ds.slice(0, 4).join('；')}`);
        }
      }
    }
  }
  const seconds = (Date.now() - t0) / 1000;
  const unknown = mismatched - known;
  console.log('  ---- 对拍区间 ' + fromYear + '-' + toYear + '，步长 ' + stepDays + ' 天，时辰 0-12，男女各一轮 ----');
  console.log('  比对 ' + total + ' 盘，耗时 ' + seconds.toFixed(1) + ' 秒；不一致 ' + mismatched + '（已知 ' + known + '，未知 ' + unknown + '）');
  if (samples.length) {
    console.log('  未知偏差样例：');
    for (const s of samples) console.log(s);
  }
  check(
    'C 全量对拍（vs iztro 2.6.5）',
    unknown === 0,
    unknown === 0
      ? total + ' 盘全部一致' + (known ? '（另有 ' + known + ' 盘落在已冻结清单）' : '')
      : '存在 ' + unknown + ' 盘未冻结不一致，如：' + unknownKeys.slice(0, 5).join('、'),
  );
}

console.log('');
console.log(failures.length === 0 ? '门禁通过' : '门禁未通过 ' + failures.length + ' 项');
if (failures.length > 0) {
  for (const f of failures) console.log('未通过：' + f);
  process.exit(1);
}

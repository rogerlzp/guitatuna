// 奇门遁甲门禁：本引擎（src/qimen/qimen.ts）自检 + 排局与 qimen-dunjia（MIT）整盘对拍。
//
// 说明：奇门遁甲的「格局判断」（青龙返首、飞鸟跌穴等）、「旺相休囚」、「门迫宫迫」本身
// 即属吉凶判定，依 docs/luopan/20261208-01 第 6 节红线，本引擎一概排除——
// 只做**排局**（定局 + 三奇六仪/九星/八门/八神五层盘）的事实输出。
// 故本门禁的合规段只查「结果里不得出现任何吉凶判定字段」。
//
// qimen-dunjia 内建 patterns.js（格局/旺相）本引擎不引用；对拍只用其 generateChartByDatetime
// 与 chartToObject，逐字段比对定局与五层盘面。
//
// 本门禁做五件事：
//   A 数据不变量：九宫/九星/八门/八神结构、六旬覆盖 60 甲子、局数表键与节气名表一致、地盘表覆盖
//   B 排局对拍：拆补法整盘逐字段 vs qimen-dunjia；符头法定局（超接置闰）逐字段
//   C 口诀表核对：六甲符首、六旬空亡、九星本位、八门本位与飞布、阴阳八神、飞布轨迹、局数表
//   D 冻结锚点：手工核对过的样例，值写死；实现一旦改动即失败
//   E 合规：结果键名不得含任何吉凶判定字段
//
// 判定型：任一不通过即 process.exit(1)。
//
// 用法：node scripts/gate-qimen.mjs [起始年] [结束年] [步长天]
import { createRequire } from 'node:module';
import {
  ZHONG_SUBSTITUTE, LUOSHU_BAGUA, DIRECTIONS, QIMEN_STARS,
  EIGHT_DOORS_ORIGINAL, EIGHT_DOORS_SEQUENCE, EIGHT_GODS_YANG, EIGHT_GODS_YIN,
  FLY_PATH, XUN_HEADS, SIX_XUNS, XUN_TO_HEAD, XUN_TO_KONGWANG_ZHI,
  JIEQI_JUSHU, DIPAN_YANG, DIPAN_YIN,
  getXunHead, getFuShou, calculateFlyStep, resolveJiaHiding,
  qimenFromSolar, calculateJuByChaibu, calculateJuByFutou,
} from '../src/qimen/qimen.ts';
import { SOLAR_TERM_NAMES } from '../src/astro/solar-terms.ts';

const require = createRequire(import.meta.url);
const qd = require('qimen-dunjia');

const failures = [];
function check(name, pass, detail) {
  console.log((pass ? '  PASS  ' : '  FAIL  ') + name);
  console.log('        ' + detail);
  if (!pass) failures.push(name + '：' + detail);
}

/** 北京墙钟 → UTC 毫秒 */
const beijingUtcMs = (y, m, d, h, mi = 0) => Date.UTC(y, m - 1, d, h, mi, 0) - 8 * 3600 * 1000;
const pad = (n) => String(n).padStart(2, '0');

/** 参考实现盘面用繁体，比对本引擎（简体）时逐字转简 */
const TR2CN = {
  門: '门', 輔: '辅', 沖: '冲', 騰: '腾', 陰: '阴', 陳: '陈', 兌: '兑', 離: '离',
  驚: '惊', 蟄: '蛰', 穀: '谷', 處: '处', 滿: '满', 種: '种', 傷: '伤', 開: '开',
  宮: '宫', 陽: '阳', 補: '补', 頭: '头', 氣: '气',
};
const cn = (s) => (typeof s === 'string' ? [...s].map((c) => TR2CN[c] ?? c).join('') : s);
const cnArr = (a) => (Array.isArray(a) ? a.map(cn) : a);

/** 取参考实现盘面对象 */
function refChart(y, m, d, h, opt) {
  const chart = qd.generateChartByDatetime(`${y}${pad(m)}${pad(d)}${pad(h)}`, opt || {});
  return qd.chartToObject(chart);
}

const SHIQI = ['乙', '丙', '丁', '戊', '己', '庚', '辛', '壬', '癸'];

// --------------------------------------------------------------------------
// A. 数据不变量
// --------------------------------------------------------------------------
{
  const bad = [];
  // 洛书九宫
  if (LUOSHU_BAGUA.length !== 9) bad.push('洛书宫位数 ' + LUOSHU_BAGUA.length);
  if (LUOSHU_BAGUA[4] !== '中') bad.push('洛书索引 4 应为「中」，实为「' + LUOSHU_BAGUA[4] + '」');
  if (new Set(LUOSHU_BAGUA).size !== 9) bad.push('洛书宫名有重复');
  if (DIRECTIONS.length !== 9) bad.push('方位数 ' + DIRECTIONS.length);
  if (ZHONG_SUBSTITUTE !== 2) bad.push('中宫替代应为坤二(2)，实为 ' + ZHONG_SUBSTITUTE);
  // 九星本位
  if (QIMEN_STARS.length !== 9) bad.push('九星数 ' + QIMEN_STARS.length);
  if (QIMEN_STARS[4] !== '天禽') bad.push('九星索引 4 应为「天禽」');
  if (new Set(QIMEN_STARS).size !== 9) bad.push('九星名有重复');
  // 八门本位：索引 4 空串，其余 8 门互不相同
  if (EIGHT_DOORS_ORIGINAL.length !== 9) bad.push('八门本位长度 ' + EIGHT_DOORS_ORIGINAL.length);
  if (EIGHT_DOORS_ORIGINAL[4] !== '') bad.push('八门本位索引 4 应为空串');
  const doors = EIGHT_DOORS_ORIGINAL.filter((d) => d !== '');
  if (doors.length !== 8 || new Set(doors).size !== 8) bad.push('八门本位非空门数或唯一性不符');
  // 八门飞布顺序：8 门、与本位非空集合相同
  if (EIGHT_DOORS_SEQUENCE.length !== 8) bad.push('八门飞布顺序长度 ' + EIGHT_DOORS_SEQUENCE.length);
  if ([...EIGHT_DOORS_SEQUENCE].sort().join('') !== [...doors].sort().join('')) bad.push('八门飞布顺序与本位门名集合不一致');
  // 八神
  if (EIGHT_GODS_YANG.length !== 8 || EIGHT_GODS_YIN.length !== 8) bad.push('八神数不为 8');
  if (EIGHT_GODS_YANG[0] !== '值符' || EIGHT_GODS_YIN[0] !== '值符') bad.push('八神首位应为值符');
  if (EIGHT_GODS_YANG.filter((g, i) => g !== EIGHT_GODS_YIN[i]).length !== 2) bad.push('阴阳八神应恰有 2 项不同（勾陈/朱雀 → 白虎/玄武）');
  // 六旬覆盖 60 甲子
  if (XUN_HEADS.length !== 6) bad.push('旬首数 ' + XUN_HEADS.length);
  const allGz = new Set();
  for (const x of XUN_HEADS) {
    if (!SIX_XUNS[x] || SIX_XUNS[x].length !== 10) { bad.push(x + ' 旬干支数不为 10'); continue; }
    for (const g of SIX_XUNS[x]) allGz.add(g);
  }
  if (allGz.size !== 60) bad.push('六旬合计 ' + allGz.size + ' 干支，未覆盖 60');
  // 局数表键与节气名表完全一致（繁体/简体/数目皆须对上）
  const jieqiKeys = Object.keys(JIEQI_JUSHU).sort();
  const termNames = [...SOLAR_TERM_NAMES].sort();
  if (jieqiKeys.length !== 24) bad.push('局数表键数 ' + jieqiKeys.length);
  if (jieqiKeys.join(',') !== termNames.join(',')) {
    bad.push('局数表键与节气名表不一致：缺[' + termNames.filter((n) => !jieqiKeys.includes(n)).join(',') + '] 多[' + jieqiKeys.filter((n) => !termNames.includes(n)).join(',') + ']');
  }
  // 地盘表：阴阳各 9 局，每局 9 宫，恰为三奇六仪
  for (const [label, table] of [['阳遁', DIPAN_YANG], ['阴遁', DIPAN_YIN]]) {
    for (let ju = 1; ju <= 9; ju++) {
      const arr = table[ju];
      if (!arr || arr.length !== 9) { bad.push(label + ' 第' + ju + '局宫数不为 9'); continue; }
      if ([...arr].sort().join('') !== [...SHIQI].sort().join('')) bad.push(label + ' 第' + ju + '局非三奇六仪组合');
    }
  }
  check(
    'A 数据不变量',
    bad.length === 0,
    bad.length === 0
      ? '洛书九宫、九星、八门（本位 8 + 飞布 8）、阴阳八神、六旬 60 甲子、24 局数键与节气名表、阴阳地盘 9 局 × 9 宫皆自洽'
      : bad.join(' | '),
  );
}

// --------------------------------------------------------------------------
// B. 排局对拍：本引擎 vs qimen-dunjia
// --------------------------------------------------------------------------
const HOURS = [3, 15];
{
  const fromYear = Number(process.argv[2] ?? 2018);
  const toYear = Number(process.argv[3] ?? 2022);
  const stepDays = Number(process.argv[4] ?? 91);
  const bad = [];
  let total = 0;
  for (let y = fromYear; y <= toYear; y++) {
    for (let doy = 0; doy < 366; doy += stepDays) {
      const dt = new Date(Date.UTC(y, 0, 1) + doy * 86400000);
      if (dt.getUTCFullYear() !== y) continue;
      const m = dt.getUTCMonth() + 1;
      const d = dt.getUTCDate();
      for (const h of HOURS) {
        total += 1;
        const r = qimenFromSolar(beijingUtcMs(y, m, d, h));
        const o = refChart(y, m, d, h, {});
        const got = {
          局数: r.ju.gameNumber, 阴阳: r.ju.yinYang, 三元: r.ju.yuanName, 节气: r.ju.jieQi,
          年柱: r.pillars.year, 月柱: r.pillars.month, 日柱: r.pillars.day, 时柱: r.pillars.hour,
          旬首: r.chart.xunHead, 符首: r.chart.fuShou, 值符: r.chart.zhiFuStar, 值使: r.chart.zhiShiDoor,
          值符落宫: r.chart.zhiFuPosition, 值符入中: r.chart.zhiFuInCenter,
          值使落宫: r.chart.zhiShiPosition, 值使入中: r.chart.zhiShiInCenter, 飞步: r.chart.flyStep,
          地盘: [...r.chart.diPan], 天盘: [...r.chart.tianPan], 天门: [...r.chart.tianMen],
          九星: [...r.chart.nineStars], 八神: [...r.chart.eightGods], 节后天数: r.ju.daysSinceJieQi,
        };
        const want = {
          局数: o['局數'], 阴阳: cn(o['陰陽']), 三元: o['三元'], 节气: cn(o['節氣']),
          年柱: cn(o['年柱']), 月柱: cn(o['月柱']), 日柱: cn(o['日柱']), 时柱: cn(o['時柱']),
          旬首: o['旬首'], 符首: o['符首'], 值符: cn(o['值符']), 值使: cn(o['值使']),
          值符落宫: cn(o['值符落宮']), 值符入中: o['值符入中'],
          值使落宫: cn(o['值使落宮']), 值使入中: o['值使入中'], 飞步: o['飛步'],
          地盘: cnArr(o['地盤']), 天盘: cnArr(o['天盤']), 天门: cnArr(o['天門']),
          九星: cnArr(o['九星']), 八神: cnArr(o['八神']), 节后天数: o['節後天數'],
        };
        for (const k of Object.keys(got)) {
          if (JSON.stringify(got[k]) !== JSON.stringify(want[k])) {
            bad.push(`${y}-${pad(m)}-${pad(d)} ${pad(h)}时 ${k} 我=${JSON.stringify(got[k])} 对方=${JSON.stringify(want[k])}`);
            break;
          }
        }
      }
    }
  }
  check(
    'B 排局对拍·拆补法（vs qimen-dunjia）',
    bad.length === 0,
    bad.length === 0
      ? `${total} 个时刻的局数/阴阳/三元/节气/四柱/旬首/符首/值符/值使/落宫/入中/飞步/地盘/天盘/天门/九星/八神/节后天数逐字段一致`
      : `不一致 ${bad.length} / ${total}：${bad.slice(0, 6).join(' | ')}`,
  );
}

{
  // 符头法定局对拍：超神接气置闰与符头序列
  const bad = [];
  let total = 0;
  const samples = [];
  for (let y = 2019; y <= 2021; y++) {
    for (const [m, d] of [[1, 8], [4, 20], [7, 7], [10, 23]]) {
      for (const h of [10]) {
        total += 1;
        const r = qimenFromSolar(beijingUtcMs(y, m, d, h), { juMethod: 'futou' });
        const o = refChart(y, m, d, h, { 定局法: '符頭' });
        const got = {
          局数: r.ju.gameNumber, 阴阳: r.ju.yinYang, 三元: r.ju.yuanName, 节气: r.ju.jieQi,
          上元符头: r.ju.shangYuanFuTou, 符头: r.ju.fuTou,
          超接: r.ju.chaoJie, 超接天数: r.ju.chaoJieDays, 闰局: r.ju.leap,
        };
        const want = {
          局数: o['局數'], 阴阳: cn(o['陰陽']), 三元: o['三元'], 节气: cn(o['節氣']),
          上元符头: cn(o['上元符頭']), 符头: cn(o['符頭']),
          超接: cn(o['超接']), 超接天数: o['超接天數'], 闰局: o['閏局'],
        };
        for (const k of Object.keys(got)) {
          if (JSON.stringify(got[k]) !== JSON.stringify(want[k])) {
            bad.push(`${y}-${pad(m)}-${pad(d)} ${k} 我=${JSON.stringify(got[k])} 对方=${JSON.stringify(want[k])}`);
            samples.push(`${y}-${m}-${d}`);
            break;
          }
        }
      }
    }
  }
  check(
    'B 排局对拍·符头法（vs qimen-dunjia）',
    bad.length === 0,
    bad.length === 0
      ? `${total} 个时刻的局数/阴阳/三元/节气/上元符头/符头/超接/超接天数/闰局逐字段一致`
      : `不一致 ${bad.length} / ${total}：${bad.slice(0, 6).join(' | ')}`,
  );
}

// --------------------------------------------------------------------------
// C. 口诀表核对
// --------------------------------------------------------------------------
{
  const bad = [];
  // C1 六甲符首
  const expectHead = { 甲子: '戊', 甲戌: '己', 甲申: '庚', 甲午: '辛', 甲辰: '壬', 甲寅: '癸' };
  for (const x of XUN_HEADS) {
    if (XUN_TO_HEAD[x] !== expectHead[x]) bad.push(x + ' 符首 我=' + XUN_TO_HEAD[x] + ' 期望=' + expectHead[x]);
    if (getFuShou(x) !== expectHead[x]) bad.push(x + ' getFuShou 不符');
  }
  // C2 六旬空亡地支
  const expectKong = { 甲子: '戌,亥', 甲戌: '申,酉', 甲申: '午,未', 甲午: '辰,巳', 甲辰: '寅,卯', 甲寅: '子,丑' };
  for (const x of XUN_HEADS) {
    if (XUN_TO_KONGWANG_ZHI[x].join(',') !== expectKong[x]) {
      bad.push(x + ' 旬空 我=' + XUN_TO_KONGWANG_ZHI[x].join(',') + ' 期望=' + expectKong[x]);
    }
  }
  // C3 九星本位（洛书序）
  const expectStars = ['天辅', '天英', '天芮', '天冲', '天禽', '天柱', '天任', '天蓬', '天心'];
  if (QIMEN_STARS.join(',') !== expectStars.join(',')) bad.push('九星本位 我=' + QIMEN_STARS.join(','));
  // C4 八门本位与飞布顺序
  const expectDoorsOrig = ['杜门', '景门', '死门', '伤门', '', '惊门', '生门', '休门', '开门'];
  if (EIGHT_DOORS_ORIGINAL.join(',') !== expectDoorsOrig.join(',')) bad.push('八门本位 我=' + EIGHT_DOORS_ORIGINAL.join(','));
  const expectDoorsSeq = ['休门', '生门', '伤门', '杜门', '景门', '死门', '惊门', '开门'];
  if (EIGHT_DOORS_SEQUENCE.join(',') !== expectDoorsSeq.join(',')) bad.push('八门飞布顺序 我=' + EIGHT_DOORS_SEQUENCE.join(','));
  // C5 阴阳八神
  const expectYang = ['值符', '腾蛇', '太阴', '六合', '勾陈', '朱雀', '九地', '九天'];
  const expectYin = ['值符', '腾蛇', '太阴', '六合', '白虎', '玄武', '九地', '九天'];
  if (EIGHT_GODS_YANG.join(',') !== expectYang.join(',')) bad.push('阳遁八神 我=' + EIGHT_GODS_YANG.join(','));
  if (EIGHT_GODS_YIN.join(',') !== expectYin.join(',')) bad.push('阴遁八神 我=' + EIGHT_GODS_YIN.join(','));
  // C6 飞布轨迹
  const expectFly = {
    CLOCKWISE: '0,1,2,5,8,7,6,3',
    COUNTER_CLOCKWISE: '0,3,6,7,8,5,2,1',
    DOOR_YANG: '7,2,3,0,4,8,5,6,1',
    DOOR_YIN: '7,1,6,5,8,4,0,3,2',
  };
  for (const k of Object.keys(expectFly)) {
    if (FLY_PATH[k].join(',') !== expectFly[k]) bad.push('飞布轨迹 ' + k + ' 我=' + FLY_PATH[k].join(','));
  }
  // C7 二十四节气局数逐条（与通行本《奇门遁甲统宗》《宝鉴御定》三元局数一致）
  const expectJu = {
    冬至: '1,7,4', 小寒: '2,8,5', 大寒: '3,9,6', 立春: '8,5,2', 雨水: '9,6,3', 惊蛰: '1,7,4',
    春分: '3,9,6', 清明: '4,1,7', 谷雨: '5,2,8', 立夏: '4,1,7', 小满: '5,2,8', 芒种: '6,3,9',
    夏至: '9,3,6', 小暑: '8,2,5', 大暑: '7,1,4', 立秋: '2,5,8', 处暑: '1,4,7', 白露: '9,3,6',
    秋分: '7,1,4', 寒露: '6,9,3', 霜降: '5,8,2', 立冬: '6,9,3', 小雪: '5,8,2', 大雪: '4,7,1',
  };
  const yangJie = ['冬至', '小寒', '大寒', '立春', '雨水', '惊蛰', '春分', '清明', '谷雨', '立夏', '小满', '芒种'];
  for (const name of Object.keys(expectJu)) {
    const c = JIEQI_JUSHU[name];
    if (!c) { bad.push('局数表缺 ' + name); continue; }
    if (c.ju.join(',') !== expectJu[name]) bad.push(name + ' 局数 我=' + c.ju.join(',') + ' 期望=' + expectJu[name]);
    if (c.yang !== yangJie.includes(name)) bad.push(name + ' 阴阳 我=' + (c.yang ? '阳' : '阴'));
  }
  // C8 旬首/符首/飞步/甲遁 自洽
  if (getXunHead('丁巳') !== '甲寅') bad.push('丁巳 应属甲寅旬，实为 ' + getXunHead('丁巳'));
  if (getXunHead('甲子') !== '甲子') bad.push('甲子 旬首应为自己');
  if (calculateFlyStep('甲寅', '丁巳') !== 3) bad.push('丁巳在甲寅旬飞步 我=' + calculateFlyStep('甲寅', '丁巳') + ' 期望=3');
  if (resolveJiaHiding('甲', '癸') !== '癸') bad.push('甲遁应以符首取代');
  if (resolveJiaHiding('丁', '癸') !== '丁') bad.push('非甲不应被取代');
  check('C 口诀表核对', bad.length === 0, bad.length === 0 ? '六甲符首、六旬空亡、九星本位、八门本位与飞布、阴阳八神、四飞布轨迹、24 节气三元局数、旬首飞步逐条一致' : bad.join(' | '));
}

// --------------------------------------------------------------------------
// D. 冻结锚点（人工核对，值写死）
// --------------------------------------------------------------------------
{
  const bad = [];
  const arr = (a) => JSON.stringify([...a]);
  const cmpChart = (label, r, want) => {
    const got = {
      局: r.ju.gameNumber, 阴阳: r.ju.yinYang, 三元: r.ju.yuanName, 节气: r.ju.jieQi,
      柱: [r.pillars.year, r.pillars.month, r.pillars.day, r.pillars.hour].join(' '),
      旬首: r.chart.xunHead, 符首: r.chart.fuShou, 值符: r.chart.zhiFuStar, 值使: r.chart.zhiShiDoor,
      值符落宫: r.chart.zhiFuPosition, 值符入中: r.chart.zhiFuInCenter,
      值使落宫: r.chart.zhiShiPosition, 值使入中: r.chart.zhiShiInCenter, 飞步: r.chart.flyStep,
      地盘: arr(r.chart.diPan), 天盘: arr(r.chart.tianPan), 九星: arr(r.chart.nineStars),
      天门: arr(r.chart.tianMen), 八神: arr(r.chart.eightGods),
    };
    for (const k of Object.keys(want)) {
      const a = JSON.stringify(got[k]);
      const b = JSON.stringify(want[k]);
      if (a !== b) bad.push(label + ' ' + k + ' 我=' + a + ' 期望=' + b);
    }
  };

  // D1 2024-01-15 10:00 拆补（局 8 阳 中元 小寒）
  cmpChart('2024-01-15 10:00 拆补', qimenFromSolar(beijingUtcMs(2024, 1, 15, 10)), {
    局: 8, 阴阳: '阳', 三元: '中元', 节气: '小寒', 柱: '癸卯 乙丑 戊寅 丁巳',
    旬首: '甲寅', 符首: '癸', 值符: '天辅', 值使: '杜门',
    值符落宫: '坤', 值符入中: true, 值使落宫: '兑', 值使入中: false, 飞步: 3,
    地盘: '["癸","己","辛","壬","丁","乙","戊","庚","丙"]',
    天盘: '["戊","壬","癸","庚","丁","己","丙","乙","辛"]',
    九星: '["天任","天冲","天辅","天蓬","天禽","天英","天心","天柱","天芮"]',
    天门: '["休门","生门","伤门","开门","","杜门","惊门","死门","景门"]',
    八神: '["九地","九天","值符","朱雀","","腾蛇","勾陈","六合","太阴"]',
  });
  // D2 2024-01-15 10:00 符头（局 5 阳 下元 小寒；超神 5 日）
  {
    const r = qimenFromSolar(beijingUtcMs(2024, 1, 15, 10), { juMethod: 'futou' });
    cmpChart('2024-01-15 10:00 符头', r, {
      局: 5, 阴阳: '阳', 三元: '下元', 节气: '小寒', 柱: '癸卯 乙丑 戊寅 丁巳',
      旬首: '甲寅', 符首: '癸', 值符: '天蓬', 值使: '休门',
      值符落宫: '坤', 值符入中: false, 值使落宫: '巽', 值使入中: false, 飞步: 3,
      地盘: '["乙","壬","丁","丙","戊","庚","辛","癸","己"]',
      天盘: '["庚","己","癸","丁","戊","辛","壬","乙","丙"]',
      九星: '["天柱","天心","天蓬","天芮","天禽","天任","天英","天辅","天冲"]',
      天门: '["休门","生门","伤门","开门","","杜门","惊门","死门","景门"]',
      八神: '["九地","九天","值符","朱雀","","腾蛇","勾陈","六合","太阴"]',
    });
    const ju = calculateJuByFutou(beijingUtcMs(2024, 1, 15, 10));
    if (ju.shangYuanFuTou !== '甲子' || ju.fuTou !== '甲戌' || ju.chaoJie !== '超神' || ju.chaoJieDays !== 5 || ju.leap !== false) {
      bad.push('符头detail 我=' + JSON.stringify([ju.shangYuanFuTou, ju.fuTou, ju.chaoJie, ju.chaoJieDays, ju.leap]) + ' 期望=[甲子,甲戌,超神,5,false]');
    }
  }
  // D3 2026-06-15 06:00 拆补（局 3 阳 中元 芒种；天盘即地盘）
  cmpChart('2026-06-15 06:00 拆补', qimenFromSolar(beijingUtcMs(2026, 6, 15, 6)), {
    局: 3, 阴阳: '阳', 三元: '中元', 节气: '芒种', 柱: '丙午 甲午 庚申 己卯',
    旬首: '甲戌', 符首: '己', 值符: '天辅', 值使: '杜门',
    值符落宫: '巽', 值符入中: false, 值使落宫: '离', 值使入中: false, 飞步: 5,
    地盘: '["己","丁","乙","戊","庚","壬","癸","丙","辛"]',
    天盘: '["己","丁","乙","戊","庚","壬","癸","丙","辛"]',
    九星: '["天辅","天英","天芮","天冲","天禽","天柱","天任","天蓬","天心"]',
    天门: '["伤门","杜门","景门","生门","","死门","休门","开门","惊门"]',
    八神: '["值符","腾蛇","太阴","九天","","六合","九地","朱雀","勾陈"]',
  });
  // D4 2026-12-08 20:00 拆补（局 4 阴 上元 大雪；阴遁八神用白虎玄武）
  cmpChart('2026-12-08 20:00 拆补', qimenFromSolar(beijingUtcMs(2026, 12, 8, 20)), {
    局: 4, 阴阳: '阴', 三元: '上元', 节气: '大雪', 柱: '丙午 庚子 丙辰 戊戌',
    旬首: '甲午', 符首: '辛', 值符: '天蓬', 值使: '休门',
    值符落宫: '巽', 值符入中: false, 值使落宫: '乾', 值使入中: false, 飞步: 4,
    地盘: '["戊","壬","庚","己","乙","丁","癸","辛","丙"]',
    天盘: '["辛","癸","己","丙","乙","戊","丁","庚","壬"]',
    九星: '["天蓬","天任","天冲","天心","天禽","天辅","天柱","天芮","天英"]',
    天门: '["景门","死门","惊门","杜门","","开门","伤门","生门","休门"]',
    八神: '["值符","九天","九地","腾蛇","","玄武","太阴","六合","白虎"]',
  });
  // D5 2025-01-01 00:00 拆补（局 4 阳 下元 冬至；值符为天禽，寄坤二）
  cmpChart('2025-01-01 00:00 拆补', qimenFromSolar(beijingUtcMs(2025, 1, 1, 0)), {
    局: 4, 阴阳: '阳', 三元: '下元', 节气: '冬至', 柱: '甲辰 丙子 庚午 丙子',
    旬首: '甲戌', 符首: '己', 值符: '天禽', 值使: '死门',
    值符落宫: '坤', 值符入中: false, 值使落宫: '兑', 值使入中: false, 飞步: 2,
    地盘: '["戊","癸","丙","乙","己","辛","壬","丁","庚"]',
    天盘: '["戊","癸","丙","乙","己","辛","壬","丁","庚"]',
    九星: '["天辅","天英","天芮","天冲","天禽","天柱","天任","天蓬","天心"]',
    天门: '["伤门","杜门","景门","生门","","死门","休门","开门","惊门"]',
    八神: '["九地","九天","值符","朱雀","","腾蛇","勾陈","六合","太阴"]',
  });
  // D6/D7 夜子时两派（2024-01-15 23:00）：日柱归次日 / 归当日，给两张不同盘
  {
    const next = qimenFromSolar(beijingUtcMs(2024, 1, 15, 23)); // 默认次日
    const same = qimenFromSolar(beijingUtcMs(2024, 1, 15, 23), { lateZiSchool: 'same-day' });
    cmpChart('2024-01-15 23:00 次日子时', next, {
      局: 8, 阴阳: '阳', 三元: '中元', 节气: '小寒', 柱: '癸卯 乙丑 己卯 甲子',
      旬首: '甲子', 符首: '戊', 值符: '天任', 值使: '生门',
      值符落宫: '艮', 值符入中: false, 值使落宫: '艮', 值使入中: false, 飞步: 0,
      地盘: '["癸","己","辛","壬","丁","乙","戊","庚","丙"]',
      天盘: '["癸","己","辛","壬","丁","乙","戊","庚","丙"]',
      九星: '["天辅","天英","天芮","天冲","天禽","天柱","天任","天蓬","天心"]',
      天门: '["杜门","景门","死门","伤门","","惊门","生门","休门","开门"]',
      八神: '["太阴","六合","勾陈","腾蛇","","朱雀","值符","九天","九地"]',
    });
    cmpChart('2024-01-15 23:00 当日 子时', same, {
      局: 8, 阴阳: '阳', 三元: '中元', 节气: '小寒', 柱: '癸卯 乙丑 戊寅 壬子',
      旬首: '甲辰', 符首: '壬', 值符: '天冲', 值使: '伤门',
      值符落宫: '震', 值符入中: false, 值使落宫: '坤', 值使入中: false, 飞步: 8,
      地盘: '["癸","己","辛","壬","丁","乙","戊","庚","丙"]',
      天盘: '["癸","己","辛","壬","丁","乙","戊","庚","丙"]',
      九星: '["天辅","天英","天芮","天冲","天禽","天柱","天任","天蓬","天心"]',
      天门: '["休门","生门","伤门","开门","","杜门","惊门","死门","景门"]',
      八神: '["腾蛇","太阴","六合","值符","","勾陈","九天","九地","朱雀"]',
    });
    // 两派确应互异
    if (next.chart.zhiFuStar === same.chart.zhiFuStar) bad.push('夜子时两派值符星不应相同');
    if (arr(next.chart.tianMen) === arr(same.chart.tianMen)) bad.push('夜子时两派天门不应相同');
  }
  // D8 拆补法定局的自洽：节气交接时刻前一刻仍属上一节气
  {
    const before = calculateJuByChaibu(beijingUtcMs(2024, 1, 15, 10));
    if (before.jieQi !== '小寒' || before.daysSinceJieQi === null || before.daysSinceJieQi < 0) {
      bad.push('拆补定局 节气/节后天数 我=' + JSON.stringify([before.jieQi, before.daysSinceJieQi]));
    }
    if (!['上元', '中元', '下元'].includes(before.yuanName)) bad.push('拆补定局 三元名异常');
  }
  check('D 冻结锚点', bad.length === 0, bad.length === 0 ? '8 组锚点（拆补×4、符头×1、夜子时两派×1、定局自洽×1）全部命中' : bad.slice(0, 8).join(' | '));
}

// --------------------------------------------------------------------------
// E. 合规：不得输出吉凶判定字段
// --------------------------------------------------------------------------
{
  const r = qimenFromSolar(beijingUtcMs(2024, 1, 15, 10));
  const banned = ['吉凶', '吉', '凶', '运势', '预测', '改运', '转运', '命理', '占卜', '格局', '旺相', '休囚', '门迫', '宫迫', 'auspicious', 'ominous', 'lucky', 'fortune', 'verdict'];
  // 只查键名（门名/星名作值出现是盘面事实，不算判定）
  const keys = [];
  const walk = (v, depth) => {
    if (depth > 8 || v === null || typeof v !== 'object') return;
    if (Array.isArray(v)) { v.forEach((x) => walk(x, depth + 1)); return; }
    for (const k of Object.keys(v)) { keys.push(k); walk(v[k], depth + 1); }
  };
  walk(r, 0);
  const leaked = keys.filter((k) => banned.some((b) => k.toLowerCase().includes(b.toLowerCase())));
  check('E 无吉凶判定字段', leaked.length === 0, leaked.length === 0 ? '结果键名 ' + keys.length + ' 个，无任何吉凶判定字段（门名/星名只作事实回显）' : '命中：' + leaked.join('、'));
}

console.log('');
console.log(failures.length === 0 ? '门禁通过' : '门禁未通过 ' + failures.length + ' 项');
if (failures.length > 0) {
  for (const f of failures) console.log('未通过：' + f);
  process.exit(1);
}

import { test } from 'node:test';
import assert from 'node:assert/strict';

import {
  ZHONG_SUBSTITUTE,
  LUOSHU_BAGUA,
  DIRECTIONS,
  QIMEN_STARS,
  EIGHT_DOORS_ORIGINAL,
  EIGHT_DOORS_SEQUENCE,
  EIGHT_GODS_YANG,
  EIGHT_GODS_YIN,
  FLY_PATH,
  XUN_HEADS,
  SIX_XUNS,
  XUN_TO_HEAD,
  XUN_TO_KONGWANG_ZHI,
  YUAN_NAMES,
  JIEQI_JUSHU,
  DIPAN_YANG,
  DIPAN_YIN,
  normalizeZhongPalace,
  getXunHead,
  getFuShou,
  calculateFlyStep,
  resolveJiaHiding,
  getXunKongWang,
  getGuXu,
  getDiPan,
  qimenChart,
  calculateJuByChaibu,
  calculateJuByFutou,
  qimenFromSolar,
} from '../src/qimen/qimen.ts';
import { SOLAR_TERM_NAMES } from '../src/astro/solar-terms.ts';

/** 北京时间（公历墙钟）-> UTC 毫秒 */
const beijingUtcMs = (y: number, m: number, d: number, h: number, mi = 0) =>
  Date.UTC(y, m - 1, d, h, mi, 0) - 8 * 3600 * 1000;

test('奇门：九宫/九星/八门/八神结构不变量', () => {
  assert.equal(LUOSHU_BAGUA.length, 9);
  assert.deepEqual(
    [...LUOSHU_BAGUA],
    ['巽', '离', '坤', '震', '中', '兑', '艮', '坎', '乾'],
  );
  assert.equal(DIRECTIONS.length, 9);
  assert.equal(ZHONG_SUBSTITUTE, 2);

  assert.equal(QIMEN_STARS.length, 9);
  assert.deepEqual(
    [...QIMEN_STARS],
    ['天辅', '天英', '天芮', '天冲', '天禽', '天柱', '天任', '天蓬', '天心'],
  );
  assert.equal(QIMEN_STARS[4], '天禽');
  assert.equal(new Set(QIMEN_STARS).size, 9);

  // 八门本位：中宫（索引 4）无门
  assert.equal(EIGHT_DOORS_ORIGINAL.length, 9);
  assert.equal(EIGHT_DOORS_ORIGINAL[4], '');
  assert.equal(EIGHT_DOORS_ORIGINAL.filter((d) => d !== '').length, 8);
  // 飞布顺序恰为八门本位去中宫后的一个排列
  assert.deepEqual([...EIGHT_DOORS_SEQUENCE].sort(), EIGHT_DOORS_ORIGINAL.filter((d) => d !== '').sort());

  assert.equal(EIGHT_GODS_YANG.length, 8);
  assert.equal(EIGHT_GODS_YIN.length, 8);
  // 阴遁仅勾陈/朱雀 换 白虎/玄武
  assert.deepEqual([...EIGHT_GODS_YANG].slice(0, 4), [...EIGHT_GODS_YIN].slice(0, 4));
  assert.equal(EIGHT_GODS_YANG[4], '勾陈');
  assert.equal(EIGHT_GODS_YIN[4], '白虎');
  assert.equal(EIGHT_GODS_YANG[5], '朱雀');
  assert.equal(EIGHT_GODS_YIN[5], '玄武');

  // 飞布轨迹：不含中宫的两条各 8 宫，八门阳/阴飞轨各含 9 宫（含中宫）
  assert.equal(FLY_PATH.CLOCKWISE.length, 8);
  assert.equal(FLY_PATH.COUNTER_CLOCKWISE.length, 8);
  assert.equal(FLY_PATH.DOOR_YANG.length, 9);
  assert.equal(FLY_PATH.DOOR_YIN.length, 9);
  assert.ok(!FLY_PATH.CLOCKWISE.includes(4));

  // 六甲符首：一一对应，六旬覆盖六十甲子
  const all = new Set<string>();
  for (const x of XUN_HEADS) for (const g of SIX_XUNS[x]) all.add(g);
  assert.equal(all.size, 60);
  assert.deepEqual(XUN_TO_HEAD, { 甲子: '戊', 甲戌: '己', 甲申: '庚', 甲午: '辛', 甲辰: '壬', 甲寅: '癸' });
  assert.deepEqual(YUAN_NAMES, ['上元', '中元', '下元']);
});

test('奇门：节气局数表键与节气名表完全一致（无简繁遗漏）', () => {
  assert.deepEqual(Object.keys(JIEQI_JUSHU).sort(), [...SOLAR_TERM_NAMES].sort());
  // 冬至到芒种属阳遁，夏至到大雪属阴遁
  for (const name of ['冬至', '小寒', '大寒', '立春', '雨水', '惊蛰', '春分', '清明', '谷雨', '立夏', '小满', '芒种']) {
    assert.equal(JIEQI_JUSHU[name].yang, true, name + ' 应为阳遁');
  }
  for (const name of ['夏至', '小暑', '大暑', '立秋', '处暑', '白露', '秋分', '寒露', '霜降', '立冬', '小雪', '大雪']) {
    assert.equal(JIEQI_JUSHU[name].yang, false, name + ' 应为阴遁');
  }
  // 每节气上中下三元局数均落在 1-9
  for (const [name, cfg] of Object.entries(JIEQI_JUSHU)) {
    assert.equal(cfg.ju.length, 3, name);
    for (const j of cfg.ju) assert.ok(j >= 1 && j <= 9, name + ' 局数越界 ' + j);
  }
});

test('奇门：地盘表覆盖 1-9 局，阴阳各表九宫皆含三奇六仪', () => {
  const qiyi = ['乙', '丙', '丁', '戊', '己', '庚', '辛', '壬', '癸'];
  for (let j = 1; j <= 9; j++) {
    for (const table of [DIPAN_YANG, DIPAN_YIN]) {
      const row = table[j];
      assert.equal(row.length, 9, '局 ' + j);
      assert.deepEqual([...row].sort(), [...qiyi].sort(), '局 ' + j + ' 应恰为三奇六仪');
    }
  }
  assert.deepEqual(getDiPan(true, 8), ['癸', '己', '辛', '壬', '丁', '乙', '戊', '庚', '丙']);
  assert.deepEqual(getDiPan(false, 1), ['丁', '己', '乙', '丙', '癸', '辛', '庚', '戊', '壬']);
  assert.throws(() => getDiPan(true, 10), /局数须为 1-9/);
});

test('奇门：旬首、符首、飞步与甲遁', () => {
  assert.equal(getXunHead('丁巳'), '甲寅');
  assert.equal(getXunHead('戊寅'), '甲戌');
  assert.equal(getXunHead('甲子'), '甲子');
  assert.equal(getXunHead('卯丁'), null);
  assert.equal(getFuShou('甲寅'), '癸');
  assert.equal(getFuShou('甲午'), '辛');
  assert.equal(calculateFlyStep('甲寅', '丁巳'), 3);
  assert.equal(calculateFlyStep('甲子', '甲子'), 0);
  assert.equal(resolveJiaHiding('甲', '癸'), '癸');
  assert.equal(resolveJiaHiding('丁', '癸'), '丁');
  assert.equal(normalizeZhongPalace(4), ZHONG_SUBSTITUTE);
  assert.equal(normalizeZhongPalace(7), 7);
});

test('奇门：旬空与孤虚', () => {
  // 丁巳属甲寅旬，空亡子丑：孤为子丑之方，虚为其对冲方
  const v = getXunKongWang('丁巳');
  assert.ok(v);
  assert.deepEqual(v!.孤, ['北', '北北东']);
  assert.deepEqual(v!.虚, ['南', '南南西']);
  // 《统宗》孤虚：以柱支前一位为孤，孤冲为虚
  const g = getGuXu('丁巳');
  assert.ok(g);
  assert.equal(g!.孤, '东南东'); // 巳前一位为辰
  assert.equal(g!.虚, '西北西'); // 辰冲戌
  assert.equal(getXunKongWang('非甲子'), undefined);
  assert.equal(getGuXu('甲'), undefined);
});

test('奇门：排盘锚点——2024-01-15 10 时（拆补，局 8 阳）', () => {
  const r = qimenFromSolar(beijingUtcMs(2024, 1, 15, 10));
  assert.equal(r.ju.gameNumber, 8);
  assert.equal(r.ju.yinYang, '阳');
  assert.equal(r.ju.yuanName, '中元');
  assert.equal(r.ju.jieQi, '小寒');
  assert.deepEqual(r.pillars, { year: '癸卯', month: '乙丑', day: '戊寅', hour: '丁巳' });

  const c = r.chart;
  assert.equal(c.xunHead, '甲寅');
  assert.equal(c.fuShou, '癸');
  assert.equal(c.flyStep, 3);
  assert.equal(c.zhiFuStar, '天辅');
  assert.equal(c.zhiShiDoor, '杜门');
  assert.equal(c.zhiFuPosition, '坤');
  assert.equal(c.zhiFuInCenter, true);
  assert.equal(c.zhiShiPosition, '兑');
  assert.equal(c.zhiShiInCenter, false);

  assert.deepEqual([...c.diPan], ['癸', '己', '辛', '壬', '丁', '乙', '戊', '庚', '丙']);
  assert.deepEqual([...c.diMen], ['杜门', '景门', '死门', '伤门', '', '惊门', '生门', '休门', '开门']);
  assert.deepEqual([...c.tianPan], ['戊', '壬', '癸', '庚', '丁', '己', '丙', '乙', '辛']);
  assert.deepEqual([...c.tianMen], ['休门', '生门', '伤门', '开门', '', '杜门', '惊门', '死门', '景门']);
  assert.deepEqual([...c.nineStars], ['天任', '天冲', '天辅', '天蓬', '天禽', '天英', '天心', '天柱', '天芮']);
  assert.deepEqual([...c.eightGods], ['九地', '九天', '值符', '朱雀', '', '腾蛇', '勾陈', '六合', '太阴']);
  // 天禽恒与天芮同宫
  assert.equal(c.tianQinPosition, LUOSHU_BAGUA[c.nineStars.indexOf('天芮')]);
});

test('奇门：排盘锚点——夏至后阴遁、冬至后阳遁、夜子时两派', () => {
  // 2026-12-08 20 时（大雪后，阴遁 4 局上元），八神用阴遁所列（白虎/玄武）
  const yin = qimenFromSolar(beijingUtcMs(2026, 12, 8, 20));
  assert.equal(yin.ju.gameNumber, 4);
  assert.equal(yin.ju.yinYang, '阴');
  assert.equal(yin.ju.yuanName, '上元');
  assert.equal(yin.chart.zhiFuStar, '天蓬');
  assert.equal(yin.chart.zhiShiDoor, '休门');
  assert.ok(yin.chart.eightGods.includes('白虎') || yin.chart.eightGods.includes('玄武'));

  // 2025-01-01 00 时（冬至后，阳遁 4 局下元），符首落中宫 → 值符天禽、值使死门寄坤二
  const zhong = qimenFromSolar(beijingUtcMs(2025, 1, 1, 0));
  assert.equal(zhong.ju.gameNumber, 4);
  assert.equal(zhong.ju.yinYang, '阳');
  assert.equal(zhong.ju.yuanName, '下元');
  assert.equal(zhong.chart.zhiFuStar, '天禽');
  assert.equal(zhong.chart.zhiShiDoor, '死门');

  // 夜子时两派：同一时刻给两张不同的盘
  const next = qimenFromSolar(beijingUtcMs(2024, 1, 15, 23), { lateZiSchool: 'next-day' });
  const same = qimenFromSolar(beijingUtcMs(2024, 1, 15, 23), { lateZiSchool: 'same-day' });
  assert.deepEqual(next.pillars, { year: '癸卯', month: '乙丑', day: '己卯', hour: '甲子' });
  assert.deepEqual(same.pillars, { year: '癸卯', month: '乙丑', day: '戊寅', hour: '壬子' });
  assert.equal(next.chart.zhiShiDoor, '生门');
  assert.equal(same.chart.zhiShiDoor, '伤门');
  // 两派日柱/时柱不同，取值起点随之不同，值符星与八门飞布两张盘互异
  assert.notEqual(next.chart.zhiFuStar, same.chart.zhiFuStar);
  assert.notDeepEqual([...next.chart.tianMen], [...same.chart.tianMen]);
});

test('奇门：定局拆补法以节气交接时刻起每 5 日一元', () => {
  const t = beijingUtcMs(2024, 1, 15, 10);
  const ju = calculateJuByChaibu(t);
  assert.equal(ju.method, 'chaibu');
  assert.equal(ju.jieQi, '小寒');
  assert.equal(ju.gameNumber, 8);
  assert.equal(ju.yinYang, '阳');
  assert.equal(ju.yuanName, '中元');
  assert.equal(typeof ju.daysSinceJieQi, 'number');
  // 拆补法不输出符头法字段
  assert.equal(ju.shangYuanFuTou, null);
  assert.equal(ju.fuTou, null);
  assert.equal(ju.chaoJie, null);
  assert.equal(ju.leap, null);
});

test('奇门：定局符头法输出符头、超接与置闰字段', () => {
  const ju = calculateJuByFutou(beijingUtcMs(2024, 1, 15, 10));
  assert.equal(ju.method, 'futou');
  assert.equal(ju.gameNumber, 5);
  assert.equal(ju.yinYang, '阳');
  assert.equal(ju.yuanName, '下元');
  assert.equal(ju.shangYuanFuTou, '甲子');
  assert.equal(ju.fuTou, '甲戌');
  assert.equal(ju.chaoJie, '超神');
  assert.equal(ju.chaoJieDays, 5);
  assert.equal(ju.leap, false);
  assert.equal(ju.daysSinceJieQi, null);
  // 三元名合法
  assert.ok(YUAN_NAMES.includes(ju.yuanName));
});

test('奇门：qimenChart 非法输入抛错', () => {
  const ok = { yearPillar: '癸卯', monthPillar: '乙丑', dayPillar: '戊寅', hourPillar: '丁巳', gameNumber: 8, isYang: true };
  assert.equal(qimenChart(ok).gameNumber, 8);
  assert.throws(() => qimenChart({ ...ok, hourPillar: '甲' }), /须为两字干支/);
  assert.throws(() => qimenChart({ ...ok, hourPillar: '甲乙' }), /非有效干支/);
  assert.throws(() => qimenChart({ ...ok, gameNumber: 0 }), /局数须为 1-9/);
  assert.throws(() => qimenChart({ ...ok, gameNumber: 3.5 }), /局数须为 1-9/);
});

test('奇门：conventions 如实回显口径，且结果不含吉凶判定字段', () => {
  const r = qimenFromSolar(beijingUtcMs(2024, 1, 15, 10), { juMethod: 'futou', lateZiSchool: 'same-day' });
  assert.equal(r.conventions.juMethod, '符头法（超神接气置闰）');
  assert.equal(r.conventions.lateZiSchool, '夜子时归当日');
  assert.equal(r.conventions.trueSolarCorrected, false);
  assert.equal(r.conventions.yearBoundary, '立春');
  assert.equal(typeof r.conventions.scope, 'string');
  assert.equal(typeof r.deltaT.reliable, 'boolean');

  // 合规：只查键名，机械拦截吉凶类字段（值里的星门神名是盘面事实）
  const banned = ['吉凶', '吉', '凶', '运势', '预测', '改运', '转运', '命理', '占卜', 'auspicious', 'ominous', 'lucky', 'fortune', 'verdict'];
  const keys: string[] = [];
  const walk = (v: unknown, depth: number): void => {
    if (depth > 8 || v === null || typeof v !== 'object') return;
    if (Array.isArray(v)) {
      v.forEach((x) => walk(x, depth + 1));
      return;
    }
    for (const k of Object.keys(v as Record<string, unknown>)) {
      keys.push(k);
      walk((v as Record<string, unknown>)[k], depth + 1);
    }
  };
  walk(r.chart, 0);
  walk(r.ju, 0);
  walk(r.conventions, 0);
  for (const k of keys) {
    for (const b of banned) assert.equal(k.toLowerCase().includes(b.toLowerCase()), false, '键名含禁用词：' + k);
  }
});

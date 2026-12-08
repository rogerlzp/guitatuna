import test from 'node:test';
import assert from 'node:assert/strict';
import { createRequire } from 'node:module';
import { nutation as astroNutation, meanObliquity as astroMeanObliquity } from 'astronomia/nutation';
import { Planet } from 'astronomia/planetposition';
import earthData from 'astronomia/data/vsop87Dearth';
import { apparentVSOP87 } from 'astronomia/solar';
import { nutation, meanObliquity, trueObliquity } from '../src/astro/nutation.ts';
import { apparentSolarLongitudeDeg, equationOfTimeMinutes, sunApparent } from '../src/astro/sun.ts';
import { solarTermsForYear, jieBracketAround, isJie, SOLAR_TERM_NAMES } from '../src/astro/solar-terms.ts';
import { deltaT, jdUtcToJde, jdeToJdUtc, utcMsToJd, jdToUtcMs, decimalYearFromJd, CONTINUOUS_UTC_DECIMAL_YEAR } from '../src/astro/time.ts';
import { DELTA_T_TABLE_RANGE } from '../src/astro/deltat-table.ts';

const require = createRequire(import.meta.url);
const { Solar } = require('lunar-javascript');

const BJ = 8 * 3600 * 1000;
const DEG = Math.PI / 180;
const ARCSEC = DEG / 3600;

// --------------------------------------------------------------------------
// 权威锚点：中国科学院紫金山天文台发布的 2026 年二十四节气时刻（北京时间）
//
// 来源：
//   - 分钟级全表：紫金山天文台 2026-01-03 权威发布，经荔枝新闻/新浪财经转载，
//     网易 2026-01-05 转发（https://www.163.com/dy/article/KIGSNCP505568W0A.html）
//   - 立春秒级值 2026-02-04 04:02:08：「紫金山天文台科普部」官方微博
//     （https://m.weibo.cn/detail/5262178065581695）
//
// 注意：另有「4 时 01 分 51 秒」的说法出自民俗专家转述，与官方微博不一致，
// 本测试以官方微博为准。分钟级发布值本身带取整误差，故全表容差取 60 秒。
// --------------------------------------------------------------------------
const PMO_2026: Record<string, string> = {
  '小寒': '2026-01-05 16:23', '大寒': '2026-01-20 09:45', '立春': '2026-02-04 04:02',
  '雨水': '2026-02-18 23:52', '惊蛰': '2026-03-05 21:59', '春分': '2026-03-20 22:46',
  '清明': '2026-04-05 02:40', '谷雨': '2026-04-20 09:39', '立夏': '2026-05-05 19:49',
  '小满': '2026-05-21 08:37', '芒种': '2026-06-05 23:48', '夏至': '2026-06-21 16:25',
  '小暑': '2026-07-07 09:57', '大暑': '2026-07-23 03:13', '立秋': '2026-08-07 19:43',
  '处暑': '2026-08-23 10:19', '白露': '2026-09-07 22:41', '秋分': '2026-09-23 08:05',
  '寒露': '2026-10-08 14:29', '霜降': '2026-10-23 17:38', '立冬': '2026-11-07 17:52',
  '小雪': '2026-11-22 15:23', '大雪': '2026-12-07 10:53', '冬至': '2026-12-22 04:50',
};
const PMO_2026_LICHUN_SECONDS = '2026-02-04 04:02:08';

function parseBj(s: string): number {
  const m = /^(\d{4})-(\d{2})-(\d{2}) (\d{2}):(\d{2})(?::(\d{2}))?$/.exec(s);
  if (!m) throw new Error('无法解析北京时间: ' + s);
  return Date.UTC(+m[1], +m[2] - 1, +m[3], +m[4], +m[5], +(m[6] || 0)) - BJ;
}

const ORDER = [
  '小寒', '大寒', '立春', '雨水', '惊蛰', '春分',
  '清明', '谷雨', '立夏', '小满', '芒种', '夏至',
  '小暑', '大暑', '立秋', '处暑', '白露', '秋分',
  '寒露', '霜降', '立冬', '小雪', '大雪', '冬至',
];
const KEY_OVERRIDE: Record<string, string> = { '冬至': 'DONG_ZHI' };

function lunarJieQi(year: number): Record<string, number> {
  const t = Solar.fromYmdHms(year, 6, 15, 12, 0, 0).getLunar().getJieQiTable();
  const out: Record<string, number> = {};
  for (const name of ORDER) {
    const s = t[KEY_OVERRIDE[name] || name];
    if (!s || s.getYear() !== year) continue;
    out[name] = Date.UTC(s.getYear(), s.getMonth() - 1, s.getDay(), s.getHour(), s.getMinute(), s.getSecond()) - BJ;
  }
  return out;
}

// ==========================================================================
// 一、移植保真度：与 astronomia（MIT，Meeus 移植）逐点比对
// 说明：这不是独立验证，而是确认我们没有在移植中引入笔误。
// ==========================================================================

test('章动 Δψ/Δε 与 astronomia 一致（移植保真度）', () => {
  let maxDpsi = 0;
  let maxDeps = 0;
  for (let year = 1900; year <= 2100; year += 7) {
    for (const month of [0, 3, 6, 9]) {
      const jde = jdUtcToJde(utcMsToJd(Date.UTC(year, month, 15))).jde;
      const ours = nutation(jde);
      const [dpsi, deps] = astroNutation(jde);
      maxDpsi = Math.max(maxDpsi, Math.abs(ours.dpsi - dpsi));
      maxDeps = Math.max(maxDeps, Math.abs(ours.deps - deps));
    }
  }
  // 容差 1e-10 弧度 = 2e-5 角秒，对应太阳时约 0.5 毫秒。
  // 实测两边差约 1.1e-12 弧度（2.3e-7 角秒），来源是求和顺序不同导致的浮点舍入，
  // 而非移植笔误：若系数或幅角写错，差值会是角秒量级。
  assert.ok(maxDpsi < 1e-10, 'Δψ 最大差 ' + maxDpsi + ' rad');
  assert.ok(maxDeps < 1e-10, 'Δε 最大差 ' + maxDeps + ' rad');
});

test('平黄赤交角与 astronomia 一致（移植保真度）', () => {
  let max = 0;
  for (let year = 1900; year <= 2100; year += 11) {
    const jde = jdUtcToJde(utcMsToJd(Date.UTC(year, 5, 21))).jde;
    max = Math.max(max, Math.abs(meanObliquity(jde) - astroMeanObliquity(jde)));
  }
  assert.ok(max < 1e-10, 'ε₀ 最大差 ' + max + ' rad');
});

test('太阳视黄经与 astronomia apparentVSOP87 一致（移植保真度）', () => {
  const planet = new Planet(earthData);
  let maxArcsec = 0;
  for (let year = 1900; year <= 2100; year += 5) {
    for (const month of [0, 4, 8]) {
      const jde = jdUtcToJde(utcMsToJd(Date.UTC(year, month, 10))).jde;
      const ours = sunApparent(jde).lon;
      const theirs = apparentVSOP87(planet, jde).lon;
      let d = Math.abs(ours - theirs);
      if (d > Math.PI) d = 2 * Math.PI - d;
      maxArcsec = Math.max(maxArcsec, d / ARCSEC);
    }
  }
  assert.ok(maxArcsec < 1e-6, '视黄经最大差 ' + maxArcsec + ' 角秒');
});

// ==========================================================================
// 二、权威锚点：紫金山天文台 2026 年节气
// ==========================================================================

test('2026 年立春与紫金山天文台官方秒级值相差不超过 5 秒', () => {
  const terms = solarTermsForYear(2026);
  const lichun = terms.find((t) => t.name === '立春');
  assert.ok(lichun, '未找到立春');
  const official = parseBj(PMO_2026_LICHUN_SECONDS);
  const diff = (lichun.utcMs - official) / 1000;
  assert.ok(
    Math.abs(diff) <= 5,
    '立春 计算=' + new Date(lichun.utcMs).toISOString() + ' 官方=' + PMO_2026_LICHUN_SECONDS + ' 差=' + diff.toFixed(2) + 's',
  );
});

test('2026 年全部 24 个节气与紫金山发布值相差不超过 60 秒', () => {
  const terms = solarTermsForYear(2026);
  assert.equal(terms.length, 24);
  for (const term of terms) {
    const published = PMO_2026[term.name];
    assert.ok(published, '缺少发布值: ' + term.name);
    const diff = (term.utcMs - parseBj(published)) / 1000;
    assert.ok(
      Math.abs(diff) <= 60,
      term.name + ' 计算=' + new Date(term.utcMs).toISOString() + ' 发布=' + published + ' 差=' + diff.toFixed(1) + 's',
    );
  }
});

// ==========================================================================
// 三、交叉验证：lunar-javascript（寿星天文历）
//
// 关于「独立性」要说清楚：lunar-javascript 的算法与数据来源确实与本引擎不同
// （本引擎是 VSOP87D + IAU1980 章动自算，它是寿星天文历的查表法），
// 但它的节气值与紫金山发布值吻合到秒级（2026 立春两边都是 04:02:08），
// 说明它很可能经过对权威发布值的标定。
// 因此这里只能声称「与中文圈通用的参考实现一致」，
// **不能**声称它独立确认了本引擎的太阳模型。
// 本引擎的绝对锚点是上面第二节的紫金山发布值。
//
// 容差由实测确定（scripts/gate-jieqi.mjs，1900-2100 共 4824 个节气），并留余量：
//   ΔT 用 USNO 实测表（1973-2023）：实测最大 3.69 秒 -> 容差 8 秒
//   ΔT 用 IERS 补点 / 接缝月（1972-1973）：实测最大 3.015 / 2.118 秒 -> 容差 8 秒
//   ΔT 用闰秒推算（2023-2027）：  实测最大 4.00 秒 -> 容差 8 秒
//   ΔT 用 Espenak-Meeus（其余）：实测最大 26.91 秒 -> 容差 40 秒
// 容差与 ΔT 口径绑定，是因为误差主要来自 ΔT 而非太阳黄经模型。
// ==========================================================================

function toleranceFor(source: string): number {
  // 实测表三段（USNO / IERS 补点 / 接缝月）与闰秒推算同属 8 秒档。
  // IERS 两段的最大差由 scripts/probe-deltat-1972-terms.mjs 实测：3.015 秒与 2.118 秒。
  return source === 'usno-table' || source === 'iers-c04' || source === 'iers-usno-seam' || source === 'leap-second'
    ? 8
    : 40;
}

test('1900-2100 年全部节气与 lunar-javascript 的差值在按 ΔT 口径设定的容差内', () => {
  let n = 0;
  const stat: Record<string, { n: number; max: number; at: string }> = {};
  for (let year = 1900; year <= 2100; year++) {
    const ours = solarTermsForYear(year);
    const lunar = lunarJieQi(year);
    assert.equal(Object.keys(lunar).length, 24, year + ' 年 lunar 节气数应为 24');
    for (const term of ours) {
      const l = lunar[term.name];
      assert.ok(l !== undefined, year + ' ' + term.name + ' lunar 缺失');
      const diff = Math.abs(term.utcMs - l) / 1000;
      const tol = toleranceFor(term.deltaT.source);
      assert.ok(
        diff <= tol,
        year + ' ' + term.name + ' 差 ' + diff.toFixed(2) + 's 超过容差 ' + tol + 's（ΔT 来源 ' + term.deltaT.source + '）',
      );
      n++;
      const s = stat[term.deltaT.source] || { n: 0, max: 0, at: '' };
      s.n++;
      if (diff > s.max) { s.max = diff; s.at = year + ' ' + term.name; }
      stat[term.deltaT.source] = s;
    }
  }
  assert.equal(n, 201 * 24);
  for (const key of Object.keys(stat)) {
    console.log('    ΔT 来源 ' + key + '：n=' + stat[key].n + ' 最大差 ' + stat[key].max.toFixed(2) + 's @ ' + stat[key].at);
  }
});

// ==========================================================================
// 四、ΔT 口径
// ==========================================================================

test('ΔT 口径：实测表区间用实测表，且标注可靠', () => {
  const r = deltaT(utcMsToJd(Date.UTC(2000, 5, 1)));
  assert.equal(r.source, 'usno-table');
  assert.equal(r.reliable, true);
  assert.equal(r.uncertaintySeconds, 0);
  // 2000 年 ΔT 实测约 64 秒
  assert.ok(Math.abs(r.seconds - 64) < 1.5, 'ΔT=' + r.seconds);
});

test('ΔT 口径：实测表之后、连续 UTC 之前用闰秒推算，不确定性 0.9 秒', () => {
  const r = deltaT(utcMsToJd(Date.UTC(2026, 11, 8)));
  assert.equal(r.source, 'leap-second');
  assert.equal(r.reliable, true);
  assert.equal(r.uncertaintySeconds, 0.9);
  // TT - UTC = 32.184 + 37 = 69.184
  assert.ok(Math.abs(r.seconds - 69.184) < 1e-9, 'ΔT=' + r.seconds);
});

test('ΔT 口径：实测表之外用 Espenak-Meeus，并标记为不可靠且不给虚构的不确定性', () => {
  for (const ms of [Date.UTC(1950, 0, 1), Date.UTC(2080, 0, 1)]) {
    const r = deltaT(utcMsToJd(ms));
    assert.equal(r.source, 'espenak-meeus');
    assert.equal(r.reliable, false);
    assert.equal(r.uncertaintySeconds, null, '外推时不得给出无依据的不确定性数字');
  }
});

test("ΔT 口径：model='usno-table' 超出表范围必须抛错，而不是悄悄外推", () => {
  assert.throws(() => deltaT(utcMsToJd(Date.UTC(1900, 0, 1)), { model: 'usno-table' }), RangeError);
  assert.throws(() => deltaT(utcMsToJd(Date.UTC(2090, 0, 1)), { model: 'usno-table' }), RangeError);
  // 1971 年仍在表外（表首行是 1972-01），必须抛错而不是外推
  assert.throws(() => deltaT(utcMsToJd(Date.UTC(1971, 5, 1)), { model: 'usno-table' }), RangeError);
});

test('ΔT 口径：1972 年由 IERS 补点覆盖，来源标 iers-c04，不确定性为交叉核对上界', () => {
  const r = deltaT(utcMsToJd(Date.UTC(1972, 5, 15)));
  assert.equal(r.source, 'iers-c04');
  assert.equal(r.reliable, true);
  // 0.05 秒不是严格不确定度：是与 USNO 表 604 点交叉核对最大差 0.0437 秒向上取整
  assert.equal(r.uncertaintySeconds, 0.05);
  // 1972-06 月首 42.7392298、1972-07 月首 42.8218044，月中插值应落在两者之间
  assert.ok(r.seconds > 42.7392 && r.seconds < 42.8219, 'ΔT=' + r.seconds);
});

test('ΔT 口径：1973-01 属接缝月（IERS 末行与 USNO 首行之间插值），单独标注', () => {
  const r = deltaT(utcMsToJd(Date.UTC(1973, 0, 15)));
  assert.equal(r.source, 'iers-usno-seam');
  assert.equal(r.reliable, true);
  assert.equal(r.uncertaintySeconds, 0.05);
  // 接缝两端：1973-01 月首 43.3734056（IERS）、1973-02 月首 43.4724372（USNO）
  assert.ok(r.seconds > 43.3734 && r.seconds < 43.4725, 'ΔT=' + r.seconds);
});

test('ΔT 口径：表下界放宽后 1972-01-01T00:00Z 走实测表，1971 年仍走多项式', () => {
  const inTable = deltaT(utcMsToJd(Date.UTC(1972, 0, 1)));
  assert.equal(inTable.source, 'iers-c04');
  const before = deltaT(utcMsToJd(Date.UTC(1971, 11, 31, 12)));
  assert.equal(before.source, 'espenak-meeus');
  assert.equal(before.reliable, false);
});

test("ΔT 口径：model='usno-table' 在 1972 年不再抛错（实测表已含 IERS 补点）", () => {
  const r = deltaT(utcMsToJd(Date.UTC(1972, 5, 15)), { model: 'usno-table' });
  assert.equal(r.source, 'iers-c04');
});

test("ΔT 口径：model='fixed' 必须给出有限值", () => {
  const r = deltaT(utcMsToJd(Date.UTC(2026, 0, 1)), { model: 'fixed', fixedSeconds: 69.2 });
  assert.equal(r.source, 'fixed');
  assert.equal(r.seconds, 69.2);
  assert.throws(() => deltaT(utcMsToJd(Date.UTC(2026, 0, 1)), { model: 'fixed' }), TypeError);
  assert.throws(
    () => deltaT(utcMsToJd(Date.UTC(2026, 0, 1)), { model: 'fixed', fixedSeconds: Number.NaN }),
    TypeError,
  );
});

test('ΔT 口径：同一时刻不同口径给出不同结果，且都被如实标注', () => {
  const jd = utcMsToJd(Date.UTC(2026, 5, 1));
  const auto = deltaT(jd);
  const em = deltaT(jd, { model: 'espenak-meeus' });
  assert.notEqual(auto.source, em.source);
  assert.ok(auto.reliable && !em.reliable);
  // 实测已证实 Espenak-Meeus 在 2020 年代偏高约 6 秒
  assert.ok(em.seconds - auto.seconds > 4 && em.seconds - auto.seconds < 9,
    'EM-auto 差值 ' + (em.seconds - auto.seconds).toFixed(2) + 's');
});

test('TT 与 UTC 互转自洽', () => {
  for (const ms of [Date.UTC(1950, 3, 3), Date.UTC(2000, 0, 1), Date.UTC(2026, 11, 8)]) {
    const jd = utcMsToJd(ms);
    const fwd = jdUtcToJde(jd);
    const back = jdeToJdUtc(fwd.jde);
    assert.ok(Math.abs(jdToUtcMs(back.jdUtc) - ms) < 1, '往返误差 ' + (jdToUtcMs(back.jdUtc) - ms) + ' ms');
  }
});

// ==========================================================================
// 五、节气结构与内部一致性
// ==========================================================================

test('节气表结构：24 项、名称与视黄经对应正确、节与气交替', () => {
  const terms = solarTermsForYear(2026);
  assert.equal(terms.length, 24);
  assert.equal(terms[0].name, '小寒');
  assert.equal(terms[0].longitude, 285);
  assert.equal(terms[23].name, '冬至');
  assert.equal(terms[23].longitude, 270);
  for (const t of terms) {
    assert.equal(t.name, SOLAR_TERM_NAMES[Math.round(t.longitude / 15) % 24]);
    assert.equal(t.isJie, isJie(t.longitude));
  }
  // 12 节 12 气
  assert.equal(terms.filter((t) => t.isJie).length, 12);
  assert.equal(terms.filter((t) => !t.isJie).length, 12);
});

test('相邻节气间隔在 14.5 ~ 16 天之间（太阳黄经每 15 度约 15.2 日）', () => {
  const terms = solarTermsForYear(2026);
  for (let i = 1; i < terms.length; i++) {
    const days = (terms[i].utcMs - terms[i - 1].utcMs) / 86400000;
    assert.ok(days > 14.5 && days < 16, terms[i].name + ' 间隔 ' + days.toFixed(3) + ' 天');
  }
});

test('节气时刻确实落在太阳视黄经等于标称值的瞬间', () => {
  const terms = solarTermsForYear(2026);
  for (const t of terms) {
    const jde = jdUtcToJde(t.jdUtc).jde;
    const lon = apparentSolarLongitudeDeg(jde);
    let d = Math.abs(lon - t.longitude);
    if (d > 180) d = 360 - d;
    // 1 角秒 ≈ 24 秒，容差取 0.5 角秒
    assert.ok(d < 0.5 / 3600, t.name + ' 视黄经偏差 ' + (d * 3600).toFixed(4) + ' 角秒');
  }
});

test('jieBracketAround 与 solarTermsForYear 结果一致', () => {
  const terms = solarTermsForYear(2026);
  const jieTerms = terms.filter((t) => t.isJie);
  // 取每个节之后 3 天，验证 prev 恰为该节、next 为下一个节
  for (let i = 0; i < jieTerms.length; i++) {
    const probeMs = jieTerms[i].utcMs + 3 * 86400000;
    const b = jieBracketAround(utcMsToJd(probeMs));
    assert.equal(b.prev.name, jieTerms[i].name, 'prev 应为 ' + jieTerms[i].name + '，实际 ' + b.prev.name);
    assert.ok(Math.abs(b.prev.utcMs - jieTerms[i].utcMs) < 1000, 'prev 时刻不一致');
    const expectedNext = jieTerms[(i + 1) % jieTerms.length];
    assert.equal(b.next.name, expectedNext.name, 'next 应为 ' + expectedNext.name + '，实际 ' + b.next.name);
  }
});

test('jieBracketAround：紧贴节之前一刻，prev 应为前一个节', () => {
  const terms = solarTermsForYear(2026);
  const jieTerms = terms.filter((t) => t.isJie);
  const lichun = jieTerms.find((t) => t.name === '立春')!;
  const probeMs = lichun.utcMs - 1000;
  const b = jieBracketAround(utcMsToJd(probeMs));
  assert.equal(b.prev.name, '小寒');
  assert.equal(b.next.name, '立春');
});

// ==========================================================================
// 六、均时差
// ==========================================================================

test('均时差量级合理（全年在 ±20 分钟内）', () => {
  for (let day = 0; day < 365; day += 5) {
    const jde = jdUtcToJde(utcMsToJd(Date.UTC(2026, 0, 1) + day * 86400000)).jde;
    const e = equationOfTimeMinutes(jde);
    assert.ok(Math.abs(e) < 20, '第 ' + day + ' 天均时差 ' + e.toFixed(2) + ' 分钟');
  }
});

test('均时差在 2 月初约为 -14 分钟、11 月初约为 +16 分钟', () => {
  const feb = equationOfTimeMinutes(jdUtcToJde(utcMsToJd(Date.UTC(2026, 1, 11))).jde);
  const nov = equationOfTimeMinutes(jdUtcToJde(utcMsToJd(Date.UTC(2026, 10, 3))).jde);
  assert.ok(feb < -12.5 && feb > -15.5, '2 月 11 日均时差 ' + feb.toFixed(2) + ' 分钟');
  assert.ok(nov > 14.5 && nov < 17.5, '11 月 3 日均时差 ' + nov.toFixed(2) + ' 分钟');
});

test('均时差连续性：相邻 6 小时变化不超过 0.2 分钟', () => {
  const base = jdUtcToJde(utcMsToJd(Date.UTC(2026, 3, 15))).jde;
  let prev = equationOfTimeMinutes(base);
  for (let h = 6; h <= 48; h += 6) {
    const cur = equationOfTimeMinutes(base + h / 24);
    assert.ok(Math.abs(cur - prev) < 0.2, '跳变 ' + (cur - prev).toFixed(4) + ' 分钟');
    prev = cur;
  }
});

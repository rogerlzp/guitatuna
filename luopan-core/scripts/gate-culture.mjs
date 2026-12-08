// 文化内容化（七十二候 / 传统节日）门禁。
//
// 候的时间划分没有外部基准（各来源均未给出逐候日期表），所以只查不变量；
// 节日的农历月日有外部基准：香港天文台《公曆與農曆日期對照表》1901-2100
// （test/fixtures/hko-lunar.json）。对拍时**不使用本引擎的农历模块**反查，
// 而是用 HKO 的 monthStarts 独立算出农历月日，避免循环论证。
//
// 用法：node scripts/gate-culture.mjs [起始农历年] [结束农历年]
import { readFileSync } from 'node:fs';
import { buildLunarMonths, civilDateOfDayNumber, beijingDayNumber, DEFAULT_DAY_BOUNDARY_CLOCK } from '../src/cal/lunar.ts';
import { BRANCHES, civilDayNumber, ganzhiIndex60OfDayNumber } from '../src/cal/ganzhi.ts';
import { SOLAR_TERM_NAMES, solarTermsForYear } from '../src/astro/solar-terms.ts';
import {
  HOU_DIVISIONS,
  HOU_ORDER_SYSTEMS,
  HOU_TERMS,
  RECEIVED_ORDER_SWAP,
  houAt,
  houNameSequence,
  houTable,
} from '../src/culture/phenology.ts';
import { FESTIVALS, festivalDatesForLunarYear, solarTermInGregorianYear } from '../src/culture/festivals.ts';
import { PROVENANCE, exportFestivals, exportPhenology, validateExport, canonicalJson } from '../src/export/index.ts';

const Y0 = Number(process.argv[2] || 1901);
const Y1 = Number(process.argv[3] || 2100);

const failures = [];
function check(name, pass, detail) {
  console.log((pass ? '  PASS  ' : '  FAIL  ') + name);
  console.log('        ' + detail);
  if (!pass) failures.push(name + '：' + detail);
}

function iso(d) {
  return d.year + '-' + String(d.month).padStart(2, '0') + '-' + String(d.day).padStart(2, '0');
}

// ---- HKO 独立基准 ----
const hko = JSON.parse(readFileSync('test/fixtures/hko-lunar.json', 'utf8'));
const hkoMonths = hko.monthStarts
  .map((m) => {
    const parts = m.date.split('-').map(Number);
    return {
      dayNumber: civilDayNumber(parts[0], parts[1], parts[2]),
      monthNumber: m.monthNumber,
      isLeap: m.isLeap,
      date: m.date,
    };
  })
  .sort((a, b) => a.dayNumber - b.dayNumber);
const hkoTerms = new Map();
for (const t of hko.solarTerms) {
  const parts = t.date.split('-').map(Number);
  hkoTerms.set(t.date, { name: t.name, dayNumber: civilDayNumber(parts[0], parts[1], parts[2]) });
}
// 已知偏差清单在 months 编算之后装载（见 F 段之前），因为要用月份表定位影响范围。

// 1967 年 HKO 文件残缺（只有 1/1-2/13），该区间外的日期不做对拍
const HKO_GAP_FROM = civilDayNumber(1967, 2, 14);
const HKO_GAP_TO = civilDayNumber(1967, 12, 31);

// 返回三种状态：
//   ok        查到了可靠的 HKO 月首与月长
//   gap       前一个 HKO 月首到下一个 HKO 月首的跨度不是 28-31 天，说明落在 HKO 数据缺口里
//             （1967 年文件只有 1/1-2/13），此时反查结果无意义，不作对拍
//   coverage  超出 HKO 对照表覆盖范围（首个月首之前或最后一个月首之后）
function hkoLunarOf(dayNumber) {
  if (dayNumber < hkoMonths[0].dayNumber) return { status: 'coverage' };
  let lo = 0;
  let hi = hkoMonths.length - 1;
  while (lo < hi) {
    const mid = (lo + hi + 1) >> 1;
    if (hkoMonths[mid].dayNumber <= dayNumber) lo = mid; else hi = mid - 1;
  }
  const m = hkoMonths[lo];
  const next = hkoMonths[lo + 1];
  if (next === undefined) return { status: 'coverage' };
  const dayCount = next.dayNumber - m.dayNumber;
  if (dayCount < 28 || dayCount > 31) return { status: 'gap' };
  const lunarDay = dayNumber - m.dayNumber + 1;
  if (lunarDay > dayCount) return { status: 'gap' };
  return { status: 'ok', monthNumber: m.monthNumber, isLeap: m.isLeap, lunarDay };
}

// ---- A. 数据不变量 ----
{
  const bad = [];
  if (HOU_TERMS.length !== 24) bad.push('节气数 ' + HOU_TERMS.length);
  let houCount = 0;
  for (const t of HOU_TERMS) {
    if (t.hou.length !== 3) bad.push(t.solarTerm + ' 候数 ' + t.hou.length);
    houCount += t.hou.length;
    const expectName = SOLAR_TERM_NAMES[Math.round(t.solarLongitudeDeg / 15) % 24];
    if (expectName !== t.solarTerm) {
      bad.push(t.solarTerm + ' 视黄经 ' + t.solarLongitudeDeg + ' 与引擎节气名 ' + expectName + ' 不符');
    }
    if (t.solarLongitudeDeg % 15 !== 0) bad.push(t.solarTerm + ' 视黄经不是 15 的整数倍');
  }
  if (houCount !== 72) bad.push('候总数 ' + houCount);
  check('A 物候数据不变量', bad.length === 0, bad.length === 0 ? '24 节气 × 3 候 = 72 候；视黄经与引擎节气口径一致' : bad.join(' | '));
}

// ---- B. 两套归属口径 ----
{
  const bad = [];
  const common = houNameSequence('common');
  const received = houNameSequence('shixunjie-received');
  if (common.length !== 72 || received.length !== 72) bad.push('候名序列长度 ' + common.length + '/' + received.length);
  const sortedCommon = common.slice().sort().join('|');
  const sortedReceived = received.slice().sort().join('|');
  if (sortedCommon !== sortedReceived) bad.push('两套口径的候名多重集合不同（互换不应增删候）');
  const diffTerms = [];
  for (let i = 0; i < 24; i++) {
    const tc = houTable('common')[i];
    const tr = houTable('shixunjie-received')[i];
    const same = tc.hou.map((h) => h.name).join('/') === tr.hou.map((h) => h.name).join('/');
    if (!same) diffTerms.push(tc.solarTerm);
  }
  const expectDiff = Object.keys(RECEIVED_ORDER_SWAP).sort().join('、');
  if (diffTerms.sort().join('、') !== expectDiff) {
    bad.push('两套口径差异节气为 [' + diffTerms.join('、') + ']，预期 [' + expectDiff + ']');
  }
  // 互换必须是对合
  for (const [k, v] of Object.entries(RECEIVED_ORDER_SWAP)) {
    if (RECEIVED_ORDER_SWAP[v] !== k) bad.push('RECEIVED_ORDER_SWAP 不是对合：' + k + ' -> ' + v);
  }
  check(
    'B 两套候归属口径',
    bad.length === 0,
    bad.length === 0
      ? '仅 ' + expectDiff + ' 四组候互换；候名多重集合一致；互换为对合'
      : bad.join(' | '),
  );
}

// ---- C. 候时间划分：三种口径下 72 候无缝覆盖一个回归年 ----
{
  const bad = [];
  const start = Date.UTC(2026, 0, 1, 0, 0, 0);
  for (const division of HOU_DIVISIONS) {
    for (const orderSystem of HOU_ORDER_SYSTEMS) {
      // 从立春前起逐候推进，收集边界
      let cursor = start;
      const seen = [];
      let prevEnd = null;
      for (let i = 0; i < 72; i++) {
        const r = houAt(cursor, { division, orderSystem });
        if (prevEnd !== null && Math.abs(r.houStartUtcMs - prevEnd) > 1) {
          bad.push(division + '/' + orderSystem + ' 第 ' + i + ' 候起点与上一候终点不衔接');
        }
        if (!(r.houEndUtcMs > r.houStartUtcMs)) {
          bad.push(division + '/' + orderSystem + ' 第 ' + i + ' 候时长非正');
        }
        if (r.boundaries.length !== 4) bad.push(division + ' 边界数 ' + r.boundaries.length);
        seen.push(r.houIndex);
        prevEnd = r.houEndUtcMs;
        cursor = r.houEndUtcMs + 1000;
      }
      const counts = [0, 0, 0];
      for (const s of seen) counts[s - 1]++;
      if (counts[0] !== 24 || counts[1] !== 24 || counts[2] !== 24) {
        bad.push(division + '/' + orderSystem + ' 候序分布 ' + counts.join('/'));
      }
      // 一年后应回到同一候序（口径只依赖节气，不依赖起点）
      const again = houAt(cursor, { division, orderSystem });
      if (again.houIndex !== seen[0]) {
        bad.push(division + '/' + orderSystem + ' 推进 72 候后候序未回到起点（' + seen[0] + ' -> ' + again.houIndex + '）');
      }
    }
  }
  check(
    'C 候时间划分不变量',
    bad.length === 0,
    bad.length === 0
      ? HOU_DIVISIONS.length + ' 种划分 × ' + HOU_ORDER_SYSTEMS.length + ' 套归属：72 候首尾相接、单调、候序各 24 次、推进 72 候回到起点'
      : bad.slice(0, 6).join(' | '),
  );
}

// ---- D. 候边界归属 ----
{
  const r = houAt(Date.UTC(2026, 1, 4, 12, 0, 0));
  // 边界归属用 ±1 毫秒判定：本引擎的边界是二分求解的确定值，1 毫秒远大于
  // UTC↔JDE 往返的浮点误差（~0.01 毫秒），因此可以严格断言。
  const atStart = houAt(r.boundaries[0].utcMs + 1);
  const beforeStart = houAt(r.boundaries[0].utcMs - 1);
  const atB1 = houAt(r.boundaries[1].utcMs + 1);
  const beforeB1 = houAt(r.boundaries[1].utcMs - 1);
  const bad = [];
  if (atStart.houIndex !== 1) bad.push('交节后 1ms 应属初候，实际 ' + atStart.houIndex);
  if (atStart.solarTerm !== r.solarTerm) bad.push('交节后 1ms 节气名变了：' + atStart.solarTerm);
  if (beforeStart.houIndex !== 3) bad.push('交节前 1ms 应属上一节气三候，实际 ' + beforeStart.houIndex);
  if (atB1.houIndex !== 2) bad.push('二候始后 1ms 应属二候，实际 ' + atB1.houIndex);
  if (beforeB1.houIndex !== 1) bad.push('二候始前 1ms 应属初候，实际 ' + beforeB1.houIndex);
  if (beforeStart.solarTerm === atStart.solarTerm) bad.push('交节前后节气名相同');
  let threw = false;
  try { houAt(Date.UTC(2026, 1, 4), { division: 'nope' }); } catch { threw = true; }
  if (!threw) bad.push('非法划分口径未抛错');
  check('D 候边界归属与非法口径', bad.length === 0, bad.length === 0 ? '边界时刻归后一候；非法口径抛错' : bad.join(' | '));
}

// ---- E. 节日规则形状 ----
{
  const bad = [];
  if (FESTIVALS.length !== 15) bad.push('节日数 ' + FESTIVALS.length);
  const variantTotal = FESTIVALS.reduce((s, f) => s + f.variants.length, 0);
  if (variantTotal !== 9) bad.push('变体数 ' + variantTotal);
  for (const f of FESTIVALS) {
    if (f.sources.length === 0) bad.push(f.name + ' 无来源');
    for (const s of f.sources) if (PROVENANCE[s] === undefined) bad.push(f.name + ' 来源未登记：' + s);
    for (const v of f.variants) {
      if (v.sources.length === 0) bad.push(f.name + '/' + v.variantId + ' 无来源');
      for (const s of v.sources) if (PROVENANCE[s] === undefined) bad.push(f.name + '/' + v.variantId + ' 来源未登记：' + s);
      if (v.encodedBasis !== null && /[「」“”]/.test(v.encodedBasis)) {
        bad.push(f.name + '/' + v.variantId + ' 的 encodedBasis 含逐字引语标记');
      }
    }
  }
  // 物候侧来源登记
  const ids = new Set();
  for (const t of HOU_TERMS) for (const h of t.hou) for (const v of h.variants) ids.add(v.sourceId);
  ids.add('niam');
  for (const id of ids) if (PROVENANCE[id] === undefined) bad.push('物候来源未登记：' + id);
  check(
    'E 节日规则形状与来源登记',
    bad.length === 0,
    bad.length === 0
      ? '15 个节日、9 个变体；全部来源 id 已在 PROVENANCE 登记；encodedBasis 无逐字引语'
      : bad.slice(0, 6).join(' | '),
  );
}

// ---- F. HKO 独立对拍 ----
const months = buildLunarMonths(Y0, Y1);

// 已知偏差清单：本引擎初一与 HKO 官方表差一天的月份（1901-2100 全量对拍得出，证据见该文件）。
// 清单内的偏差放行并计数，清单外的任何偏差一律失败 —— 防止偏差悄悄增加。
const knownDev = JSON.parse(readFileSync('test/fixtures/hko-monthstart-known-deviations.json', 'utf8'));

// 本门禁的已知偏差清单按 utc+8 冻结。若引擎默认日界时钟被改动，清单即不再适用，直接失败。
if (DEFAULT_DAY_BOUNDARY_CLOCK !== 'utc+8') {
  console.log('默认日界时钟已改为 ' + DEFAULT_DAY_BOUNDARY_CLOCK + '，本门禁的已知偏差清单（按 utc+8 冻结）不再适用');
  process.exit(1);
}
const knownMonths = knownDev.deviations.map((d) => {
  const m = months.find((mm) => mm.lunarYear === d.lunarYear && mm.monthNumber === d.monthNumber && mm.isLeap === d.isLeap);
  if (m === undefined) throw new Error('已知偏差清单里的月份在月份表中找不到：' + JSON.stringify(d));
  // 影响范围：该月及其前一日（月初前一日可能属于上一月的月末类节日，如除夕）
  return { key: d.lunarYear + '/' + d.monthNumber + '/' + d.isLeap, month: m, dev: d, from: m.startDayNumber - 1, to: m.startDayNumber + m.dayCount };
});
function knownRangeOf(dayNumber) {
  return knownMonths.find((k) => dayNumber >= k.from && dayNumber <= k.to);
}
const stats = { years: 0, occurrences: 0, lunarChecked: 0, termChecked: 0, skippedByGap: 0, skipped: 0, noHkoMonth: 0, fallback: 0, knownDeviation: 0, hkoGap: 0 };
{
  const bad = [];
  const skippedList = [];
  const noHkoList = [];
  const gapList = [];
  const springByYear = new Map();
  const eveByYear = new Map();
  for (let y = Y0; y <= Y1; y++) {
    stats.years++;
    const occs = festivalDatesForLunarYear(y, { months });
    const mainByName = new Map();
    for (const o of occs) {
      if (o.variantId === null) mainByName.set(o.name, o);
      stats.occurrences++;
      if (o.dayNumber === null) {
        stats.skipped++;
        skippedList.push(y + ' ' + o.name + '[' + (o.variantId ?? 'main') + ']');
        continue;
      }
      const inGap = o.dayNumber >= HKO_GAP_FROM && o.dayNumber <= HKO_GAP_TO;
      if (inGap) { stats.skippedByGap++; continue; }

      if (o.ruleType === 'solar-term') {
        // 与 HKO 节气表对拍：节日日 = 节气日 + 偏移
        const rule = o.variantId === null
          ? FESTIVALS.find((f) => f.name === o.name).rule
          : FESTIVALS.find((f) => f.name === o.name).variants.find((v) => v.variantId === o.variantId).rule;
        const offset = typeof rule.dayOffset === 'number' ? rule.dayOffset : 0;
        const termDay = o.dayNumber - offset;
        const termIso = iso(civilDateOfDayNumber(termDay));
        const hit = hkoTerms.get(termIso);
        if (hit === undefined) {
          bad.push(y + ' ' + o.name + '[' + (o.variantId ?? 'main') + ']：HKO 节气表无 ' + termIso);
        } else if (hit.name !== rule.solarTermName) {
          bad.push(y + ' ' + o.name + '：HKO ' + termIso + ' 是 ' + hit.name + '，预期 ' + rule.solarTermName);
        } else {
          stats.termChecked++;
        }
        continue;
      }

      const lunar = hkoLunarOf(o.dayNumber);
      if (lunar.status === 'gap') {
        stats.hkoGap++;
        gapList.push(y + ' ' + o.name + '[' + (o.variantId ?? 'main') + '] ' + iso(o.date));
        continue;
      }
      if (lunar.status === 'coverage') {
        stats.noHkoMonth++;
        noHkoList.push(y + ' ' + o.name + '[' + (o.variantId ?? 'main') + '] ' + iso(o.date));
        continue;
      }
      stats.lunarChecked++;
      // 已知偏差区间：不做 HKO 农历月日对拍，改为
      //   1) 引擎内部一致性（自报农历月日必须落在月份表的该月内）
      //   2) 若该记录所属的引擎月份本身就是已知偏差月份，断言 HKO 同号月首恰好早一天
      const known = knownRangeOf(o.dayNumber);
      if (known !== undefined) {
        stats.knownDeviation++;
        const own = months.find((mm) => mm.lunarYear === o.lunarYear && mm.monthNumber === o.lunarMonth && !mm.isLeap);
        if (own === undefined || o.dayNumber < own.startDayNumber || o.dayNumber >= own.startDayNumber + own.dayCount) {
          bad.push(y + ' ' + o.name + '[' + (o.variantId ?? 'main') + ']：引擎自报农历月日与月份表不一致');
        }
        if (own === known.month) {
          const hkoSame = hkoMonths.find(
            (h) => h.dayNumber === own.startDayNumber - 1 && h.monthNumber === own.monthNumber && h.isLeap === own.isLeap,
          );
          if (hkoSame === undefined) {
            bad.push(y + ' ' + o.name + '：已知偏差月份的 HKO 同号月首不是恰好早一天');
          }
        }
        continue;
      }
      if (lunar.isLeap) {
        bad.push(y + ' ' + o.name + '[' + (o.variantId ?? 'main') + ']：落在闰月（' + iso(o.date) + '）');
        continue;
      }
      if (o.lunarMonth !== lunar.monthNumber || o.lunarDay !== lunar.lunarDay) {
        bad.push(
          y + ' ' + o.name + '[' + (o.variantId ?? 'main') + ']：引擎 ' + o.lunarMonth + '/' + o.lunarDay +
            ' vs HKO ' + lunar.monthNumber + '/' + lunar.lunarDay + '（' + iso(o.date) + '）',
        );
      }
      // 上巳变体：必须是三月上旬的巳日
      if (o.ruleType === 'lunar-month-first-branch-day') {
        const branch = BRANCHES[ganzhiIndex60OfDayNumber(o.dayNumber) % 12];
        if (branch !== '巳') bad.push(y + ' 上巳变体日干支地支为 ' + branch + '，不是巳');
        if (lunar.monthNumber !== 3) bad.push(y + ' 上巳变体不在三月：' + lunar.monthNumber);
        if (o.fallback === null) {
          if (lunar.lunarDay > 10) bad.push(y + ' 上巳变体未触发回退却不在上旬：' + lunar.lunarDay);
        } else {
          stats.fallback++;
          if (lunar.lunarDay < 11 || lunar.lunarDay > 12) {
            bad.push(y + ' 上巳回退应落在十一或十二，实际 ' + lunar.lunarDay);
          }
        }
      }
    }
    const cj = mainByName.get('春节');
    const cx = mainByName.get('除夕');
    if (cj && cj.dayNumber !== null) springByYear.set(y, cj.dayNumber);
    if (cx && cx.dayNumber !== null) eveByYear.set(y, cx.dayNumber);
  }
  // 除夕（农历年 Y）的次日必须是春节（农历年 Y+1）
  for (const [y, eve] of eveByYear) {
    const spring = springByYear.get(y + 1);
    if (spring === undefined) continue;
    if (spring !== eve + 1) bad.push('农历 ' + y + ' 年除夕的次日不是 ' + (y + 1) + ' 年春节');
  }
  // HKO 对照表只覆盖公历 1901-2100：超出覆盖的日期（如农历 2100 年腊月落在 2101 年 2 月）不做对拍
  for (const item of noHkoList) {
    const year = Number(item.slice(item.lastIndexOf(' ') + 1, item.lastIndexOf(' ') + 5));
    if (year >= 1901 && year <= 2100) bad.push('HKO 覆盖范围内却查不到月份：' + item);
  }
  // HKO 缺口只应出现在 1967 年残缺文件影响的区间（1967-1968）
  for (const item of gapList) {
    const year = Number(item.slice(item.lastIndexOf(' ') + 1, item.lastIndexOf(' ') + 5));
    if (year !== 1967 && year !== 1968) bad.push('HKO 缺口出现在预期之外的年份：' + item);
  }
  check(
    'F 节日日期 vs HKO 官方对照表',
    bad.length === 0,
    bad.length === 0
      ? '农历年 ' + Y0 + '-' + Y1 + '：' + stats.occurrences + ' 条节日记录，农历月日对拍 ' + stats.lunarChecked +
        ' 条、节气日对拍 ' + stats.termChecked + ' 条；上巳窗口落空回退 ' + stats.fallback +
        ' 条；已知偏差月份内 ' + stats.knownDeviation + ' 条（清单见 test/fixtures/hko-monthstart-known-deviations.json）；因 1967 年 HKO 文件残缺跳过 ' + stats.skippedByGap + ' 条、落在 HKO 缺口内不反查 ' + stats.hkoGap + ' 条；超出 HKO 覆盖 ' + stats.noHkoMonth +
        ' 条；解析不出日期 ' + stats.skipped + ' 条'
      : bad.slice(0, 8).join(' | '),
  );
  if (skippedList.length > 0) console.log('        解析不出日期：' + skippedList.slice(0, 10).join('；'));
}

// ---- G. 闰月口径 ----
{
  const bad = [];
  // 找出区间内所有「同月号存在闰月」的年份，逐个验证取的是非闰月
  let leapSameCount = 0;
  for (let y = Y0; y <= Y1; y++) {
    const yearMonths = months.filter((m) => m.lunarYear === y);
    const leapNumbers = new Set(yearMonths.filter((m) => m.isLeap).map((m) => m.monthNumber));
    if (leapNumbers.size === 0) continue;
    const occs = festivalDatesForLunarYear(y, { months });
    for (const o of occs) {
      if (o.ruleType === 'solar-term' || o.dayNumber === null) continue;
      if (!leapNumbers.has(o.lunarMonth)) continue;
      leapSameCount++;
      if (o.isLeapMonth) bad.push(y + ' ' + o.name + ' 落在了闰月');
      const m = months.find((mm) => mm.lunarYear === y && mm.monthNumber === o.lunarMonth && !mm.isLeap);
      if (m === undefined || o.dayNumber < m.startDayNumber || o.dayNumber >= m.startDayNumber + m.dayCount) {
        bad.push(y + ' ' + o.name + ' 不在非闰的 ' + o.lunarMonth + ' 月内');
      }
    }
  }
  // 2025 有闰六月：中秋必须是八月十五（2025-10-06），不能被闰六月带偏
  const mid2025 = festivalDatesForLunarYear(2025, { months }).find((o) => o.name === '中秋节' && o.variantId === null);
  if (iso(mid2025.date) !== '2025-10-06') bad.push('2025 中秋为 ' + iso(mid2025.date) + '，预期 2025-10-06');
  check(
    'G 闰月口径 first-non-leap',
    bad.length === 0,
    bad.length === 0
      ? '区间内同月号有闰月的节日记录 ' + leapSameCount + ' 条，全部取非闰月；2025 中秋 = 2025-10-06'
      : bad.slice(0, 6).join(' | '),
  );
}

// ---- H. 导出信封 ----
{
  const bad = [];
  const T = Date.UTC(2026, 5, 15, 6, 30, 0);
  const plain = { containsPersonalData: false, fields: { utcMs: T } };
  const pheno = exportPhenology(houAt(T), plain, T);
  const fest = exportFestivals(festivalDatesForLunarYear(2026, { months }), 2026, { containsPersonalData: false, fields: { lunarYear: 2026 } }, T);
  for (const [name, env] of [['phenology', pheno], ['festival', fest]]) {
    const v = validateExport(env);
    if (!v.ok) bad.push(name + ' 校验：' + v.errors.join('; '));
    const r = validateExport(JSON.parse(canonicalJson(env)));
    if (!r.ok) bad.push(name + ' 往返：' + r.errors.join('; '));
  }
  // 全部跳过时必须走「ΔT 不适用」而不是空数组
  const allSkipped = [
    {
      name: '测试',
      variantId: null,
      label: null,
      ruleType: 'lunar-month-day',
      lunarYear: 2026,
      lunarMonth: null,
      lunarDay: null,
      isLeapMonth: false,
      dayNumber: null,
      date: null,
      solarTermUtcMs: null,
      sources: ['ihchina-ccr'],
      encodedBasis: null,
      deltaT: null,
      notes: ['测试'],
    },
  ];
  const skippedEnv = exportFestivals(allSkipped, 2026, { containsPersonalData: false, fields: {} }, T);
  const sv = validateExport(skippedEnv);
  if (!sv.ok) bad.push('全跳过信封校验：' + sv.errors.join('; '));
  if (skippedEnv.deltaT.applicable !== false) bad.push('全跳过时 deltaT.applicable 应为 false');
  check(
    'H 文化类导出信封',
    bad.length === 0,
    bad.length === 0 ? 'phenology / festival 信封过校验且 JSON 往返仍过校验；全跳过时 ΔT 显式声明不适用' : bad.join(' | '),
  );
}

// ---- I. 已知偏差清单自证 ----
{
  const bad = [];
  for (const k of knownMonths) {
    const d = k.dev;
    const m = k.month;
    const ours = iso(m.startDate);
    if (ours !== d.engineStartDate) bad.push(d.lunarYear + '/' + d.monthNumber + '：本引擎月首 ' + ours + ' 与清单 ' + d.engineStartDate + ' 不符');
    const hkoHit = hkoMonths.find((h) => h.date === d.hkoStartDate && h.monthNumber === d.monthNumber && h.isLeap === d.isLeap);
    if (hkoHit === undefined) {
      bad.push(d.lunarYear + '/' + d.monthNumber + '：HKO 在 ' + d.hkoStartDate + ' 没有同号月首');
    } else if (hkoHit.dayNumber !== m.startDayNumber - 1) {
      bad.push(d.lunarYear + '/' + d.monthNumber + '：偏差不是恰好 1 天');
    }
    if (Math.abs(m.secondsToNearestMidnight - d.secondsToMidnight) > 1) {
      bad.push(d.lunarYear + '/' + d.monthNumber + '：朔距午夜秒数与清单不符');
    }
    const bj = new Date(m.startUtcMs + 8 * 3600 * 1000).toISOString().replace('T', ' ').slice(0, 19);
    if (bj !== d.engineNewMoonBeijing) {
      bad.push(d.lunarYear + '/' + d.monthNumber + '：朔时刻（北京）' + bj + ' 与清单 ' + d.engineNewMoonBeijing + ' 不符');
    }
  }
  check(
    'I 已知偏差清单自证',
    bad.length === 0,
    bad.length === 0
      ? knownMonths.length + ' 个月份：引擎月首、朔时刻、朔距午夜秒数与清单一致；HKO 同号月首恰好早一天'
      : bad.join(' | '),
  );
}

// ---- J. 默认月份表路径（不传 months）在区间边界 ----
{
  const bad = [];
  for (const y of [Y0, Y1]) {
    const occs = festivalDatesForLunarYear(y);
    const next = festivalDatesForLunarYear(y + 1);
    const skipped = occs.filter((o) => o.dayNumber === null);
    if (skipped.length > 0) bad.push(y + ' 年有 ' + skipped.length + ' 条解析不出日期：' + skipped.map((o) => o.name).join('、'));
    const spring = occs.find((o) => o.name === '春节' && o.variantId === null);
    const eve = occs.find((o) => o.name === '除夕' && o.variantId === null);
    const nextSpring = next.find((o) => o.name === '春节' && o.variantId === null);
    if (spring === undefined || eve === undefined || nextSpring === undefined) { bad.push(y + ' 年缺春节或除夕'); continue; }
    // 除夕（农历年 Y）的次日必须是春节（农历年 Y+1）
    if (eve.dayNumber + 1 !== nextSpring.dayNumber) bad.push(y + ' 年除夕的次日不是 ' + (y + 1) + ' 年春节');
    for (const o of occs) {
      if (o.dayNumber === null) continue;
      if (o.dayNumber < spring.dayNumber || o.dayNumber > eve.dayNumber) {
        bad.push(y + ' ' + o.name + '[' + (o.variantId ?? 'main') + '] 落在农历年范围之外');
      }
    }
  }
  check(
    'J 默认月份表路径在区间边界',
    bad.length === 0,
    bad.length === 0
      ? '不传 months 时，' + Y0 + ' 与 ' + Y1 + ' 两个边界年全部解析出日期且都落在本农历年内'
      : bad.slice(0, 6).join(' | '),
  );
}

// ---- K. 节气定位函数覆盖全部 24 节气 ----
{
  const bad = [];
  const years = [1901, 1950, 2000, 2026, 2100];
  let n = 0;
  let maxSec = 0;
  for (const y of years) {
    for (const t of solarTermsForYear(y)) {
      const ours = solarTermInGregorianYear(t.name, y, {});
      n++;
      const diffSec = Math.abs(ours.jdUtc - t.jdUtc) * 86400;
      if (diffSec > maxSec) maxSec = diffSec;
      if (diffSec > 0.001) bad.push(y + ' ' + t.name + ' 与 solarTermsForYear 差 ' + diffSec.toFixed(4) + ' 秒');
      if (beijingDayNumber(ours.jdUtc) !== beijingDayNumber(t.jdUtc)) bad.push(y + ' ' + t.name + ' 北京日不同');
    }
  }
  check(
    'K 节气定位覆盖 24 节气',
    bad.length === 0,
    bad.length === 0
      ? years.length + ' 年 × 24 节气 = ' + n + ' 项，与 solarTermsForYear 最大差 ' + maxSec.toExponential(2) + ' 秒'
      : bad.slice(0, 6).join(' | '),
  );
}

console.log('');
console.log('统计：' + JSON.stringify(stats));
console.log('');
console.log(failures.length === 0 ? '门禁全部通过' : '门禁未通过 ' + failures.length + ' 项');
if (failures.length > 0) {
  for (const f of failures) console.log('未通过：' + f);
  process.exit(1);
}

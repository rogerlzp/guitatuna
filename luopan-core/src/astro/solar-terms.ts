/**
 * 二十四节气求解。
 *
 * 节气定义：太阳**视黄经**（日期真黄道系，含章动与光行差）每增加 15° 为一个节气。
 * 立春对应视黄经 315°，春分 0°，冬至 270°。
 *
 * 求解在 TT（JDE）轴上进行，最后再用 ΔT 换算回 UTC。这样做的好处是：
 * 迭代过程完全不受 ΔT 影响，ΔT 口径只在最后一步生效，便于做口径对比与回归。
 */

import { apparentSolarLongitudeDeg } from './sun.ts';
import { jdeToJdUtc, jdUtcToJde, jdToUtcMs, utcMsToJd, type DeltaTOptions, type DeltaTResult } from './time.ts';

/** 视黄经 0/15/30/.../345 度对应的节气名 */
export const SOLAR_TERM_NAMES: readonly string[] = [
  '春分', '清明', '谷雨', '立夏', '小满', '芒种',
  '夏至', '小暑', '大暑', '立秋', '处暑', '白露',
  '秋分', '寒露', '霜降', '立冬', '小雪', '大雪',
  '冬至', '小寒', '大寒', '立春', '雨水', '惊蛰',
];

/**
 * 「节」与「气」：视黄经 ≡ 15 (mod 30) 为节（划分月柱），≡ 0 (mod 30) 为气（中气）。
 * 十二节：立春 惊蛰 清明 立夏 芒种 小暑 立秋 白露 寒露 立冬 大雪 小寒。
 */
export function isJie(longitudeDeg: number): boolean {
  const m = ((longitudeDeg % 360) + 360) % 360;
  return Math.abs(m % 30 - 15) < 1e-9;
}

export interface SolarTermInstant {
  /** 视黄经（度，0..345，步长 15） */
  readonly longitude: number;
  readonly name: string;
  /** 是否为「节」（月柱分界）；false 为「气」（中气） */
  readonly isJie: boolean;
  /** 该节气时刻的 UTC 儒略日 */
  readonly jdUtc: number;
  /** 该节气时刻的 Unix 毫秒时间戳 */
  readonly utcMs: number;
  /** 换算到 UTC 时所用的 ΔT 及其可靠性 */
  readonly deltaT: DeltaTResult;
}

/**
 * 从 startJde 起向后搜索，求太阳视黄经首次达到 targetDeg 的 JDE。
 *
 * 做法：太阳黄经单调递增（约 0.9856°/日），因此可以先算出目标相对起点的「展开差值」，
 * 再以 1 日为步长扫描定位区间，最后二分到亚毫秒。
 *
 * @param targetDeg 目标视黄经（度，任意实数，内部按 360 取模）
 * @param startJde 搜索起点（儒略历书日）
 * @param windowDays 向后搜索的最大天数，超出则抛错
 */
export function searchSolarLongitudeJde(targetDeg: number, startJde: number, windowDays = 400): number {
  const startRaw = apparentSolarLongitudeDeg(startJde);
  let delta = (targetDeg - startRaw) % 360;
  if (delta < 0) delta += 360;
  const targetUnwrapped = startRaw + delta;

  const step = 1.0;
  let lo = startJde;
  let accLo = startRaw;
  let rawLo = startRaw;
  let hi = NaN;
  for (let t = startJde + step; t <= startJde + windowDays; t += step) {
    const raw = apparentSolarLongitudeDeg(t);
    let d = raw - rawLo;
    if (d < -180) d += 360;
    else if (d > 180) d -= 360;
    const acc = accLo + d;
    if (acc >= targetUnwrapped) { hi = t; break; }
    lo = t; accLo = acc; rawLo = raw;
  }
  if (Number.isNaN(hi)) {
    throw new RangeError(
      'searchSolarLongitudeJde: 在 ' + windowDays + ' 天内未找到视黄经 ' + targetDeg + '°',
    );
  }

  let a = lo;
  let b = hi;
  // 区间宽 1 日，45 次二分后精度约 1/2^45 日 ≈ 2.5e-9 秒
  for (let i = 0; i < 45; i++) {
    const mid = (a + b) / 2;
    let m = apparentSolarLongitudeDeg(mid);
    while (m < accLo - 180) m += 360;
    while (m > accLo + 180) m -= 360;
    if (m >= targetUnwrapped) b = mid; else a = mid;
  }
  return (a + b) / 2;
}

function toInstant(longitude: number, jde: number, options: DeltaTOptions): SolarTermInstant {
  const conv = jdeToJdUtc(jde, options);
  return {
    longitude,
    name: SOLAR_TERM_NAMES[Math.round(longitude / 15) % 24],
    isJie: isJie(longitude),
    jdUtc: conv.jdUtc,
    utcMs: jdToUtcMs(conv.jdUtc),
    deltaT: conv.deltaT,
  };
}

/**
 * 求公历某一年的全部 24 个节气。
 *
 * 顺序为「小寒 -> 冬至」（视黄经 285° -> 630° 展开值），与公历年自然对应：
 * 1 月的小寒排在最前，12 月的冬至排在最后。
 *
 * @param year 公历年
 */
export function solarTermsForYear(year: number, options: DeltaTOptions = {}): SolarTermInstant[] {
  const out: SolarTermInstant[] = [];
  // 从上年 12 月 20 日起扫，保证冬至/小寒等年初节气不被跳过
  let cursorJde = jdUtcToJde(utcMsToJd(Date.UTC(year - 1, 11, 20)), options).jde;
  for (let i = 0; i < 24; i++) {
    const longitude = (285 + 15 * i) % 360;
    const jde = searchSolarLongitudeJde(longitude, cursorJde, 60);
    out.push(toInstant(longitude, jde, options));
    cursorJde = jde;
  }
  return out;
}

/**
 * 求某个 UTC 时刻前后最近的两个「节」（月柱分界）。
 *
 * 返回 prev = 不晚于该时刻的最近一个节，next = 严格晚于该时刻的最近一个节。
 * 八字月柱由「该时刻落在哪两个节之间」决定。
 */
export function jieBracketAround(jdUtc: number, options: DeltaTOptions = {}): { prev: SolarTermInstant; next: SolarTermInstant } {
  const jde = jdUtcToJde(jdUtc, options).jde;
  // 视黄经每 30° 一个节；先求当前视黄经，向前找最近的节，再向后找下一个
  const lonNow = apparentSolarLongitudeDeg(jde);
  const k = Math.floor((lonNow - 15) / 30);
  const prevLon = ((k * 30 + 15) % 360 + 360) % 360;
  const nextLon = (((k + 1) * 30 + 15) % 360 + 360) % 360;
  // 上一个节距今 0~30.5 天；从 35 天前起搜，保证起点一定早于它。
  // 起点到上一个节的黄经差最大约 64.5 度（约 65.4 天），故窗口取 90 天留足余量。
  // 注意：区间内可能还隔着更早的一个节，但因黄经单调递增，
  // 「首次达到 prevLon」仍然恰好是上一个节，不会误取。
  const prevJde = searchSolarLongitudeJde(prevLon, jde - 35, 90);
  // 下一个节距今 0~30.5 天，窗口同样取 90 天。
  const nextJde = searchSolarLongitudeJde(nextLon, jde, 90);
  return { prev: toInstant(prevLon, prevJde, options), next: toInstant(nextLon, nextJde, options) };
}

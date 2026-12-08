/**
 * 太阳地平坐标、日出日落与日照时长。
 *
 * 算法：Meeus《Astronomical Algorithms》第 12 章（恒星时）、第 13 章（地平坐标）、
 * 第 15 章（日出日落）。太阳视赤道坐标来自 sun.ts（VSOP87D + IAU1980 章动）。
 *
 * 精度说明：恒星时用 UTC 代替 UT1，引入 |DUT1| <= 0.9 秒的误差，
 * 折合时角约 0.004 度、时刻约 1 秒。日出日落另受大气折射模型影响：
 * 本模块用固定折射修正（默认 -0.833 度 = 34 角分折射 + 16 角分视半径），
 * 与 USNO 的口径一致；实际折射随气压气温变化，可带来数十秒差异。
 *
 * 本模块只做天文与几何计算，不做任何吉凶判断。
 */

import { sunApparentEquatorial } from './sun.ts';
import { nutation, meanObliquity } from './nutation.ts';
import {
  jdUtcToJde,
  utcMsToJd,
  J2000,
  DAYS_PER_CENTURY,
  type DeltaTOptions,
  type DeltaTResult,
} from './time.ts';

const DEG = Math.PI / 180;
const MS_PER_DAY = 86400000;

function normalizeDeg(d: number): number {
  let v = d % 360;
  if (v < 0) v += 360;
  return v;
}

/** 归一化到 (-180, 180] */
function normalizeSignedDeg(d: number): number {
  let v = normalizeDeg(d);
  if (v > 180) v -= 360;
  return v;
}

/**
 * 格林尼治平恒星时（度），Meeus 12.4。
 *
 * @param jdUt 儒略日（UT1；本模块以 UTC 近似，误差见文件头说明）
 */
export function greenwichMeanSiderealTimeDeg(jdUt: number): number {
  const T = (jdUt - J2000) / DAYS_PER_CENTURY;
  const theta =
    280.46061837 +
    360.98564736629 * (jdUt - J2000) +
    0.000387933 * T * T -
    (T * T * T) / 38710000;
  return normalizeDeg(theta);
}

/**
 * 格林尼治视恒星时（度）= 平恒星时 + 章动黄经 × cos(黄赤交角)，Meeus 12.4。
 */
export function greenwichApparentSiderealTimeDeg(jdUtc: number, dtOpts: DeltaTOptions = {}): number {
  const conv = jdUtcToJde(jdUtc, dtOpts);
  const nut = nutation(conv.jde);
  const eps = meanObliquity(conv.jde) + nut.deps;
  return normalizeDeg(greenwichMeanSiderealTimeDeg(jdUtc) + (nut.dpsi / DEG) * Math.cos(eps));
}

export interface HorizontalPosition {
  /** 地平高度角（度） */
  readonly altitudeDeg: number;
  /** 方位角（度，从正北顺时针，0 = 正北，90 = 正东） */
  readonly azimuthDeg: number;
  /** 时角（度，从上中天起算，向西为正，范围 (-180, 180]） */
  readonly hourAngleDeg: number;
  /** 太阳视赤纬（度） */
  readonly declinationDeg: number;
  /** 太阳视赤经（度） */
  readonly rightAscensionDeg: number;
  readonly deltaT: DeltaTResult;
}

/**
 * 太阳地平坐标。
 *
 * @param utcMs 时刻（Unix 毫秒，UTC）
 * @param latitudeDeg 纬度（度，北纬为正）
 * @param longitudeDeg 经度（度，东经为正）
 */
export function sunHorizontal(
  utcMs: number,
  latitudeDeg: number,
  longitudeDeg: number,
  dtOpts: DeltaTOptions = {},
): HorizontalPosition {
  const jdUtc = utcMsToJd(utcMs);
  const conv = jdUtcToJde(jdUtc, dtOpts);
  const eq = sunApparentEquatorial(conv.jde);
  const gast = greenwichApparentSiderealTimeDeg(jdUtc, dtOpts);
  const last = normalizeDeg(gast + longitudeDeg);
  const H = normalizeSignedDeg(last - eq.ra / DEG);

  const phi = latitudeDeg * DEG;
  const delta = eq.dec;
  const sinH = Math.sin(H * DEG);
  const cosH = Math.cos(H * DEG);
  const sinAlt = Math.sin(phi) * Math.sin(delta) + Math.cos(phi) * Math.cos(delta) * cosH;
  const alt = Math.asin(sinAlt);
  // 方位角自正北顺时针：Az = atan2(-sinH, tanδ·cosφ - sinφ·cosH)
  const az = Math.atan2(-sinH, Math.tan(delta) * Math.cos(phi) - Math.sin(phi) * cosH);

  return {
    altitudeDeg: alt / DEG,
    azimuthDeg: normalizeDeg(az / DEG),
    hourAngleDeg: H,
    declinationDeg: delta / DEG,
    rightAscensionDeg: eq.ra / DEG,
    deltaT: conv.deltaT,
  };
}

/**
 * 日出日落的标准地平高度角（度）。
 *
 * -0.833 度 = 标准大气折射 34 角分 + 太阳视半径 16 角分。
 * 与 USNO 的口径一致。
 */
export const STANDARD_SUNRISE_ALTITUDE_DEG = -0.833;

export interface SunTimesOptions {
  /** 日出日落的地平高度角（度），默认 -0.833 */
  readonly altitudeDeg?: number;
  /** 当地时区偏移（小时，东区为正），默认 8 */
  readonly zoneOffsetHours?: number;
  readonly deltaT?: DeltaTOptions;
}

export interface SunTimes {
  readonly year: number;
  readonly month: number;
  readonly day: number;
  readonly zoneOffsetHours: number;
  readonly altitudeDeg: number;
  readonly sunriseUtcMs: number | null;
  readonly sunsetUtcMs: number | null;
  /** 上中天（真太阳时正午） */
  readonly solarNoonUtcMs: number | null;
  /** 昼长（分钟）；极昼/极夜时为 null */
  readonly dayLengthMinutes: number | null;
  /** 太阳整天高于阈值（不落） */
  readonly polarDay: boolean;
  /** 太阳整天低于阈值（不升） */
  readonly polarNight: boolean;
  readonly deltaT: DeltaTResult;
}

/**
 * 某一本地日的日出、日落、上中天与昼长。
 *
 * 做法（Meeus 第 15 章）：
 *   1. 迭代求上中天：时角 H = 地方视恒星时 - 太阳视赤经，令 H = 0。
 *      时角变化率约 360 度/日，故每次迭代把时刻平移 -H/360 日。
 *   2. 由 cos H0 = (sin h0 - sin φ sin δ) / (cos φ cos δ) 求日出日落时角，
 *      日出 = 上中天 - H0/360 日，日落 = 上中天 + H0/360 日。
 *   3. 赤纬在一天内略有变化，故对日出、日落各迭代几次。
 *
 * 极区处理：cos H0 越界时返回 polarDay / polarNight，日出日落为 null，
 * 而不是给一个无意义的时刻。
 */
export function sunTimes(
  year: number,
  month: number,
  day: number,
  latitudeDeg: number,
  longitudeDeg: number,
  options: SunTimesOptions = {},
): SunTimes {
  const altitudeDeg = options.altitudeDeg ?? STANDARD_SUNRISE_ALTITUDE_DEG;
  const zoneOffsetHours = options.zoneOffsetHours ?? 8;
  const dtOpts = options.deltaT ?? {};
  const phi = latitudeDeg * DEG;
  const h0 = altitudeDeg * DEG;

  // 1) 上中天
  let transitMs = Date.UTC(year, month - 1, day, 12, 0, 0) - zoneOffsetHours * 3600000;
  let deltaT: DeltaTResult | null = null;
  for (let i = 0; i < 5; i++) {
    const jdUtc = utcMsToJd(transitMs);
    const conv = jdUtcToJde(jdUtc, dtOpts);
    const eq = sunApparentEquatorial(conv.jde);
    const last = normalizeDeg(greenwichApparentSiderealTimeDeg(jdUtc, dtOpts) + longitudeDeg);
    const H = normalizeSignedDeg(last - eq.ra / DEG);
    transitMs -= (H / 360) * MS_PER_DAY;
    deltaT = conv.deltaT;
  }

  // 2) 日出与日落（各迭代几次以吸收赤纬的日内变化）
  const cosH0At = (ms: number): number => {
    const jdUtc = utcMsToJd(ms);
    const dec = sunApparentEquatorial(jdUtcToJde(jdUtc, dtOpts).jde).dec;
    return (Math.sin(h0) - Math.sin(phi) * Math.sin(dec)) / (Math.cos(phi) * Math.cos(dec));
  };

  let riseMs = transitMs;
  let setMs = transitMs;
  let cosRise = 0;
  let cosSet = 0;
  for (let i = 0; i < 4; i++) {
    cosRise = cosH0At(riseMs);
    if (cosRise >= -1 && cosRise <= 1) {
      riseMs = transitMs - (Math.acos(cosRise) / DEG / 360) * MS_PER_DAY;
    }
    cosSet = cosH0At(setMs);
    if (cosSet >= -1 && cosSet <= 1) {
      setMs = transitMs + (Math.acos(cosSet) / DEG / 360) * MS_PER_DAY;
    }
  }

  const polarDay = cosRise < -1;
  const polarNight = cosRise > 1;
  const ok = !polarDay && !polarNight;

  return {
    year,
    month,
    day,
    zoneOffsetHours,
    altitudeDeg,
    sunriseUtcMs: ok ? riseMs : null,
    sunsetUtcMs: ok ? setMs : null,
    solarNoonUtcMs: transitMs,
    dayLengthMinutes: ok ? (setMs - riseMs) / 60000 : null,
    polarDay,
    polarNight,
    deltaT: deltaT!,
  };
}

/**
 * 昼长（分钟）。极昼返回 1440，极夜返回 0。
 */
export function dayLengthMinutes(
  year: number,
  month: number,
  day: number,
  latitudeDeg: number,
  longitudeDeg: number,
  options: SunTimesOptions = {},
): number {
  const t = sunTimes(year, month, day, latitudeDeg, longitudeDeg, options);
  if (t.polarDay) return 1440;
  if (t.polarNight) return 0;
  return t.dayLengthMinutes ?? 0;
}

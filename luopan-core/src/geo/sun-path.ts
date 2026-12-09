/**
 * 环境测量层 · 太阳轨迹：一个本地日的太阳高度角 / 方位角采样。
 *
 * 定位：把传统「望气」里**可测量的那一半**落成数字 —— 天光（日照时长、
 * 正午高度角、太阳轨迹包络）。本模块只做天文计算，不做任何吉凶评断。
 *
 * 口径：与 astro/horizontal.ts 完全一致（UTC 时刻、真北顺时针方位角）。
 * 采样只给「几何上太阳在哪」，不含云量、周边遮挡、地表反射等实际照度因素。
 */

import { sunHorizontal, sunTimes, type SunTimes } from '../astro/horizontal.ts';
import type { DeltaTOptions } from '../astro/time.ts';

export const SUN_PATH_CONVENTION =
  '按本地日 0~24 时等步长采样 sunHorizontal；正午高度角取上中天时刻；昼长取太阳高度角 > -0.833° 的时长；不含遮挡与实际照度。';

export interface SunPathOptions {
  /** 采样步长（分钟），默认 30 */
  readonly stepMinutes?: number;
  /** 当地时区偏移（小时），默认 8 */
  readonly zoneOffsetHours?: number;
  readonly deltaT?: DeltaTOptions;
}

export interface SunPathSample {
  readonly utcMs: number;
  /** 本地墙钟（小时，0~24） */
  readonly localHour: number;
  readonly altitudeDeg: number;
  readonly azimuthDeg: number;
  readonly hourAngleDeg: number;
}

export interface SunPath {
  readonly year: number;
  readonly month: number;
  readonly day: number;
  readonly latitudeDeg: number;
  readonly longitudeDeg: number;
  readonly zoneOffsetHours: number;
  readonly stepMinutes: number;
  /** 全天按步长采样的太阳位置（含地平线以下的点） */
  readonly samples: readonly SunPathSample[];
  /** 上中天（真太阳时正午）时的高度角（度） */
  readonly noonAltitudeDeg: number;
  readonly noonUtcMs: number | null;
  /** 全天最高高度角（非极区即正午值） */
  readonly maxAltitudeDeg: number;
  readonly maxAltitudeUtcMs: number;
  /** 日照时长（分钟）：极昼 1440、极夜 0 */
  readonly daylightMinutes: number;
  readonly polarDay: boolean;
  readonly polarNight: boolean;
  readonly times: SunTimes;
  readonly convention: string;
}

/**
 * 某个本地日的太阳轨迹采样与汇总指标。
 *
 * @param year 公历年
 * @param month 月（1~12）
 * @param day 日
 * @param latitudeDeg 纬度（度，北纬为正）
 * @param longitudeDeg 经度（度，东经为正）
 */
export function sunPath(
  year: number,
  month: number,
  day: number,
  latitudeDeg: number,
  longitudeDeg: number,
  options: SunPathOptions = {},
): SunPath {
  const stepMinutes = options.stepMinutes ?? 30;
  if (stepMinutes <= 0) throw new RangeError('sunPath: stepMinutes 必须为正');
  const zoneOffsetHours = options.zoneOffsetHours ?? 8;
  const dtOpts = options.deltaT ?? {};

  const times = sunTimes(year, month, day, latitudeDeg, longitudeDeg, {
    zoneOffsetHours,
    deltaT: dtOpts,
  });

  const dayStartUtcMs = Date.UTC(year, month - 1, day) - zoneOffsetHours * 3600000;
  const stepMs = stepMinutes * 60000;
  const count = Math.round(86400000 / stepMs);
  const samples: SunPathSample[] = [];
  for (let i = 0; i <= count; i++) {
    const utcMs = dayStartUtcMs + i * stepMs;
    const hp = sunHorizontal(utcMs, latitudeDeg, longitudeDeg, dtOpts);
    samples.push({
      utcMs,
      localHour: (i * stepMinutes) / 60,
      altitudeDeg: hp.altitudeDeg,
      azimuthDeg: hp.azimuthDeg,
      hourAngleDeg: hp.hourAngleDeg,
    });
  }

  let noonAltitudeDeg: number;
  let noonUtcMs = times.solarNoonUtcMs;
  if (noonUtcMs !== null) {
    noonAltitudeDeg = sunHorizontal(noonUtcMs, latitudeDeg, longitudeDeg, dtOpts).altitudeDeg;
  } else {
    const best = samples.reduce((a, b) => (b.altitudeDeg > a.altitudeDeg ? b : a), samples[0]);
    noonAltitudeDeg = best.altitudeDeg;
    noonUtcMs = best.utcMs;
  }

  let maxSample = samples[0];
  for (const s of samples) if (s.altitudeDeg > maxSample.altitudeDeg) maxSample = s;
  const maxAltitudeDeg = Math.max(noonAltitudeDeg, maxSample.altitudeDeg);
  const maxAltitudeUtcMs =
    noonAltitudeDeg >= maxSample.altitudeDeg ? (noonUtcMs as number) : maxSample.utcMs;

  let daylightMinutes: number;
  if (times.polarDay) daylightMinutes = 1440;
  else if (times.polarNight) daylightMinutes = 0;
  else daylightMinutes = times.dayLengthMinutes ?? 0;

  return {
    year,
    month,
    day,
    latitudeDeg,
    longitudeDeg,
    zoneOffsetHours,
    stepMinutes,
    samples,
    noonAltitudeDeg,
    noonUtcMs,
    maxAltitudeDeg,
    maxAltitudeUtcMs,
    daylightMinutes,
    polarDay: times.polarDay,
    polarNight: times.polarNight,
    times,
    convention: SUN_PATH_CONVENTION,
  };
}

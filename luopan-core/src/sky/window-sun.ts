/**
 * 窗户直射日照计算：结合太阳位置、天际线遮挡掩膜、窗户法线与挑檐参数。
 */

import { sunHorizontal } from '../astro/horizontal.ts';
import type { LocalDate } from './dates.ts';
import { offsetMask, sampleMask, type HorizonMask } from './mask.ts';
import { wrapDeg180, wrapDeg360 } from './vec.ts';

const DEG = Math.PI / 180;

/** 玻璃面入射上限（度）：玻璃表面法线 ±90°，超过即背向入射 */
export const GLASS_SURFACE_INCIDENCE_DEG = 90.0;
/** 玻璃面太阳最低仰角（度） */
export const GLASS_MIN_SUN_EL_DEG = 0.0;
/** 室内窗有效入射上限（度）：墙内侧窗洞的可用入射范围 */
export const INDOOR_EFFECTIVE_INCIDENCE_DEG = 75.0;
/** 室内窗太阳最低仰角（度） */
export const INDOOR_MIN_SUN_EL_DEG = 5.0;

export interface OverhangSpec {
  readonly depthM: number;
  readonly heightAboveM: number;
}

export interface WindowDirectSunOptions {
  readonly mask: HorizonMask;
  readonly windowNormalAzDeg: number;
  readonly latDeg: number;
  readonly lonDeg: number;
  readonly tzOffsetMinutes: number;
  readonly localDate: LocalDate;
  readonly stepMinutes?: number;
  readonly overhang?: OverhangSpec;
  readonly unknownMaskPolicy?: 'open' | 'blocked';
  /**
   * 实测上界遮挡掩膜（挑檐 / 上沿实测）。与 overhang 描述的是同一块上方遮挡，
   * 二者按方位去重：有实测上界时以实测为准，解析挑檐只作为该方位未实测时的兜底。
   */
  readonly upperMask?: HorizonMask;
  /** 允许的最大入射角（度），默认 GLASS_SURFACE_INCIDENCE_DEG（=90）。>=180 表示不限制。 */
  readonly maxIncidenceDeg?: number;
  /** 太阳最低仰角（度），默认 GLASS_MIN_SUN_EL_DEG（=0）。 */
  readonly minSunElDeg?: number;
}

export interface DirectSunInterval {
  readonly startUtcMs: number;
  readonly endUtcMs: number;
}

export interface WindowDirectSunResult {
  readonly intervals: readonly DirectSunInterval[];
  readonly totalMinutes: number;
}

export interface UncertaintySpec {
  readonly elDeltaDeg: number;
  readonly azDeltaDeg: number;
}

export interface UncertaintyScenario {
  readonly label: string;
  readonly dAzDeg: number;
  readonly dElDeg: number;
  readonly result: WindowDirectSunResult;
}

export interface WindowDirectSunUncertaintyResult {
  readonly nominal: WindowDirectSunResult;
  readonly minTotalMinutes: number;
  readonly maxTotalMinutes: number;
  readonly scenarios: readonly UncertaintyScenario[];
}

export function windowDirectSun(opts: WindowDirectSunOptions): WindowDirectSunResult {
  const stepMinutes = opts.stepMinutes ?? 1;
  const policy = opts.unknownMaskPolicy ?? 'blocked';
  const maxIncidenceDeg = opts.maxIncidenceDeg ?? GLASS_SURFACE_INCIDENCE_DEG;
  const minSunElDeg = opts.minSunElDeg ?? GLASS_MIN_SUN_EL_DEG;
  const startOfDayUtcMs =
    Date.UTC(opts.localDate.y, opts.localDate.m - 1, opts.localDate.d, 0, 0, 0) -
    opts.tzOffsetMinutes * 60000;

  const intervals: { startUtcMs: number; endUtcMs: number }[] = [];
  let totalMinutes = 0;

  const overhangLimitRad =
    opts.overhang && opts.overhang.depthM > 0
      ? Math.atan(opts.overhang.heightAboveM / opts.overhang.depthM)
      : null;

  for (let m = 0; m < 1440; m += stepMinutes) {
    const slotStartMs = startOfDayUtcMs + m * 60000;
    const slotEndMs = startOfDayUtcMs + Math.min(1440, m + stepMinutes) * 60000;
    const sampleMs = (slotStartMs + slotEndMs) / 2;
    const hp = sunHorizontal(sampleMs, opts.latDeg, opts.lonDeg);

    const lit = isSunLit(
      hp.altitudeDeg,
      hp.azimuthDeg,
      opts.windowNormalAzDeg,
      opts.mask,
      overhangLimitRad,
      policy,
      opts.upperMask,
      maxIncidenceDeg,
      minSunElDeg,
    );

    if (lit) {
      const dur = (slotEndMs - slotStartMs) / 60000;
      totalMinutes += dur;
      const last = intervals[intervals.length - 1];
      if (last && last.endUtcMs === slotStartMs) {
        last.endUtcMs = slotEndMs;
      } else {
        intervals.push({ startUtcMs: slotStartMs, endUtcMs: slotEndMs });
      }
    }
  }

  return { intervals, totalMinutes };
}

/**
 * 判定某一时刻太阳是否直射入窗（与 Kotlin 端侧 isSunLit 口径一致）。
 * 判定顺序：最低仰角 → 入射角 → 天际线掩膜 → 上界遮挡（upperMask 优先、overhang 兜底）。
 */
function isSunLit(
  altitudeDeg: number,
  azimuthDeg: number,
  windowNormalAzDeg: number,
  mask: HorizonMask,
  overhangLimitRad: number | null,
  unknownMaskPolicy: 'open' | 'blocked',
  upperMask: HorizonMask | undefined,
  maxIncidenceDeg: number,
  minSunElDeg: number,
): boolean {
  let lit = altitudeDeg > minSunElDeg;
  let thetaDeg = 0;
  if (lit) {
    thetaDeg = wrapDeg180(azimuthDeg - windowNormalAzDeg);
    if (maxIncidenceDeg < 180 && Math.abs(thetaDeg) >= maxIncidenceDeg) lit = false;
  }

  if (lit) {
    const maskEl = sampleMask(mask, azimuthDeg);
    if (Number.isNaN(maskEl)) {
      if (unknownMaskPolicy === 'blocked') lit = false;
    } else if (!(altitudeDeg > maskEl)) {
      lit = false;
    }
  }

  if (lit) {
    // 上界遮挡去重：解析挑檐（overhangLimitRad）与实测上界（upperMask）描述的是同一块上方遮挡。
    // 若在同一方位同时生效会重复计扣、系统性地少算日照。故按方位取其一：
    // 有实测上界时以实测为准，解析挑檐只作为该方位未实测时的兜底。
    const upperEl = upperMask ? sampleMask(upperMask, azimuthDeg) : Number.NaN;
    if (!Number.isNaN(upperEl)) {
      if (altitudeDeg >= upperEl) lit = false;
    } else if (overhangLimitRad !== null) {
      const cosTheta = Math.cos(thetaDeg * DEG);
      if (cosTheta <= 0) {
        lit = false;
      } else {
        const profileRad = Math.atan(Math.tan(altitudeDeg * DEG) / cosTheta);
        if (!(profileRad < overhangLimitRad)) lit = false;
      }
    }
  }
  return lit;
}

export function windowDirectSunWithUncertainty(
  opts: WindowDirectSunOptions,
  uncertainty: UncertaintySpec,
): WindowDirectSunUncertaintyResult {
  const { azDeltaDeg, elDeltaDeg } = uncertainty;
  const specs: ReadonlyArray<{ label: string; dAz: number; dEl: number }> = [
    { label: 'nominal', dAz: 0, dEl: 0 },
    { label: '-az,-el', dAz: -azDeltaDeg, dEl: -elDeltaDeg },
    { label: '+az,-el', dAz: azDeltaDeg, dEl: -elDeltaDeg },
    { label: '-az,+el', dAz: -azDeltaDeg, dEl: elDeltaDeg },
    { label: '+az,+el', dAz: azDeltaDeg, dEl: elDeltaDeg },
  ];

  const scenarios: UncertaintyScenario[] = specs.map((s) => {
    const isNominal = s.dAz === 0 && s.dEl === 0;
    return {
      label: s.label,
      dAzDeg: s.dAz,
      dElDeg: s.dEl,
      result: windowDirectSun({
        ...opts,
        windowNormalAzDeg: s.dAz === 0 ? opts.windowNormalAzDeg : wrapDeg360(opts.windowNormalAzDeg + s.dAz),
        mask: isNominal ? opts.mask : offsetMask(opts.mask, s.dAz, s.dEl),
        upperMask:
          opts.upperMask === undefined || isNominal
            ? opts.upperMask
            : offsetMask(opts.upperMask, s.dAz, s.dEl),
      }),
    };
  });

  const nominal = scenarios[0].result;
  let minTotalMinutes = nominal.totalMinutes;
  let maxTotalMinutes = nominal.totalMinutes;
  for (const sc of scenarios) {
    if (sc.result.totalMinutes < minTotalMinutes) minTotalMinutes = sc.result.totalMinutes;
    if (sc.result.totalMinutes > maxTotalMinutes) maxTotalMinutes = sc.result.totalMinutes;
  }

  return { nominal, minTotalMinutes, maxTotalMinutes, scenarios };
}

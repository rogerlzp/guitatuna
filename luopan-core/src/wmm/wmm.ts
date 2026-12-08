/**
 * WMM2025 磁场模型实现。
 *
 * 算法移植自 NOAA 官方 WMM C 参考实现（经 pygeomag 1.1.0，MIT 许可）。
 * 本实现与 pygeomag 逐行对照移植，并由 NOAA 官方 12 点测试值验证。
 *
 * 坐标与单位约定：
 *   - 纬度/经度：度，北纬东经为正
 *   - 高度：公里，相对 WGS84 椭球面
 *   - 时间：十进制年
 *   - 磁场强度：nT
 */

import {
  WMM2025_COEFFICIENTS,
  WMM2025_END_YEAR,
  WMM2025_MAX_DEGREE,
  WMM2025_START_YEAR,
} from './coefficients.ts';

/** WMM2025 模型纪元（十进制年）。 */
export const WMM2025_EPOCH = WMM2025_START_YEAR;

/** 水平强度低于该值（nT）时罗盘读数不可靠。 */
export const BLACKOUT_ZONE_NT = 2000;
/** 水平强度低于该值（nT）时罗盘精度可能下降。 */
export const CAUTION_ZONE_NT = 6000;

const WGS84_A = 6378.137;
const WGS84_B = 6356.7523142;
const EARTH_RADIUS = 6371.2;

export interface WmmResult {
  /** 输入回显 */
  readonly latitude: number;
  readonly longitude: number;
  readonly altitudeKm: number;
  readonly decimalYear: number;
  /** 北向分量 X (nT) */
  readonly x: number;
  /** 东向分量 Y (nT) */
  readonly y: number;
  /** 垂直分量 Z (nT)，向下为正 */
  readonly z: number;
  /** 水平强度 H (nT) */
  readonly h: number;
  /** 总强度 F (nT) */
  readonly f: number;
  /** 磁倾角（度），向下为正 */
  readonly inclination: number;
  /** 磁偏角（度），东偏为正。这是本项目最关心的量：真北 = 磁北 + 磁偏角 */
  readonly declination: number;
  /** 网格磁偏角（度），仅纬度绝对值 >= 55 时有值，否则为 null */
  readonly gridVariation: number | null;
  /** H < 2000 nT：磁极附近，罗盘不可靠 */
  readonly inBlackoutZone: boolean;
  /** 2000 <= H < 6000 nT：罗盘精度可能下降 */
  readonly inCautionZone: boolean;
}

export interface WmmOptions {
  /** 允许在 2025.0-2030.0 之外计算（外推，结果仅供参考）。默认 false。 */
  readonly allowDateOutsideLifespan?: boolean;
}

const SIZE = WMM2025_MAX_DEGREE + 1;

function zeros(rows: number, cols: number): number[][] {
  return Array.from({ length: rows }, () => new Array<number>(cols).fill(0));
}

function zerosFlat(n: number): number[] {
  return new Array<number>(n).fill(0);
}

interface LoadedModel {
  /** 未归一化 Gauss 系数 c[m][n] */
  readonly c: number[][];
  /** 未归一化长期变化 cd[m][n] */
  readonly cd: number[][];
  /** Schmidt 归一化因子，同时复用为勒让德多项式工作数组（索引 n + m*SIZE） */
  readonly p: number[];
  readonly fn: number[];
  readonly fm: number[];
  readonly k: number[][];
}

let cachedModel: LoadedModel | null = null;

/**
 * 载入系数并把 Schmidt 归一化系数转换为未归一化形式。
 * 与 pygeomag._load_coefficients 逐行对应。
 */
function loadModel(): LoadedModel {
  if (cachedModel) return cachedModel;

  const c = zeros(SIZE, SIZE);
  const cd = zeros(SIZE, SIZE);
  const p = zerosFlat(SIZE * SIZE);
  const fn = zerosFlat(SIZE);
  const fm = zerosFlat(SIZE);
  const k = zeros(SIZE, SIZE);

  c[0][0] = 0;
  cd[0][0] = 0;

  for (const coef of WMM2025_COEFFICIENTS) {
    const { n, m, g, h, gDot, hDot } = coef;
    if (m > WMM2025_MAX_DEGREE) break;
    if (m > n || m < 0) {
      throw new Error('WMM 系数文件损坏：m 越界');
    }
    if (m <= n) {
      c[m][n] = g;
      cd[m][n] = gDot;
      if (m !== 0) {
        c[n][m - 1] = h;
        cd[n][m - 1] = hDot;
      }
    }
  }

  // Schmidt 归一化 -> 未归一化
  p[0] = 1;
  fm[0] = 0;
  for (let n = 1; n <= WMM2025_MAX_DEGREE; n++) {
    p[n] = (p[n - 1] * (2 * n - 1)) / n;
    let j = 2;
    let m = 0;
    const D1 = 1;
    let D2 = (n - m + D1) / D1;
    while (D2 > 0) {
      k[m][n] = ((n - 1) * (n - 1) - m * m) / ((2 * n - 1) * (2 * n - 3));
      if (m > 0) {
        const flnmj = ((n - m + 1) * j) / (n + m);
        p[n + m * SIZE] = p[n + (m - 1) * SIZE] * Math.sqrt(flnmj);
        j = 1;
        c[n][m - 1] = p[n + m * SIZE] * c[n][m - 1];
        cd[n][m - 1] = p[n + m * SIZE] * cd[n][m - 1];
      }
      c[m][n] = p[n + m * SIZE] * c[m][n];
      cd[m][n] = p[n + m * SIZE] * cd[m][n];
      D2 -= 1;
      m += D1;
    }
    fn[n] = n + 1;
    fm[n] = n;
  }
  k[1][1] = 0;

  cachedModel = { c, cd, p, fn, fm, k };
  return cachedModel;
}

const DEG2RAD = Math.PI / 180;
const RAD2DEG = 180 / Math.PI;

/**
 * 计算指定位置与时间的磁场各分量。
 *
 * @param latitude 大地纬度（度），-90..90，北纬为正
 * @param longitude 大地经度（度），-180..180，东经为正
 * @param altitudeKm 相对 WGS84 椭球面的高度（公里）
 * @param decimalYear 十进制年，例如 2026.5
 */
export function calculateWmm(
  latitude: number,
  longitude: number,
  altitudeKm: number,
  decimalYear: number,
  options: WmmOptions = {},
): WmmResult {
  const model = loadModel();

  const dt = decimalYear - WMM2025_EPOCH;
  if (
    !options.allowDateOutsideLifespan &&
    (decimalYear < WMM2025_START_YEAR || decimalYear > WMM2025_END_YEAR)
  ) {
    throw new RangeError(
      '时间超出 WMM2025 有效区间 ' +
        WMM2025_START_YEAR +
        '-' +
        WMM2025_END_YEAR +
        '，传入 allowDateOutsideLifespan: true 可强制外推',
    );
  }

  const a = WGS84_A;
  const b = WGS84_B;
  const re = EARTH_RADIUS;
  const a2 = a * a;
  const b2 = b * b;
  const c2 = a2 - b2;
  const a4 = a2 * a2;
  const b4 = b2 * b2;
  const c4 = a4 - b4;

  const tc = zeros(SIZE, SIZE);
  const dp = zeros(SIZE, SIZE);
  const sp = zerosFlat(SIZE);
  const cp = zerosFlat(SIZE);
  const pp = zerosFlat(SIZE);

  sp[0] = 0;
  cp[0] = 1;
  pp[0] = 1;
  dp[0][0] = 0;

  const rlon = longitude * DEG2RAD;
  const rlat = latitude * DEG2RAD;
  const srlon = Math.sin(rlon);
  const srlat = Math.sin(rlat);
  const crlon = Math.cos(rlon);
  const crlat = Math.cos(rlat);
  const srlat2 = srlat * srlat;
  const crlat2 = crlat * crlat;

  sp[1] = srlon;
  cp[1] = crlon;

  // 大地坐标 -> 球坐标
  const q = Math.sqrt(a2 - c2 * srlat2);
  const q1 = altitudeKm * q;
  const ratio = (q1 + a2) / (q1 + b2);
  const q2 = ratio * ratio;
  const ct = srlat / Math.sqrt(q2 * crlat2 + srlat2);
  const st = Math.sqrt(1 - ct * ct);
  const r2 = altitudeKm * altitudeKm + 2 * q1 + (a4 - c4 * srlat2) / (q * q);
  const r = Math.sqrt(r2);
  const d = Math.sqrt(a2 * crlat2 + b2 * srlat2);
  const ca = (altitudeKm + d) / r;
  const sa = (c2 * crlat * srlat) / (r * d);

  for (let m = 2; m <= WMM2025_MAX_DEGREE; m++) {
    sp[m] = sp[1] * cp[m - 1] + cp[1] * sp[m - 1];
    cp[m] = cp[1] * cp[m - 1] - sp[1] * sp[m - 1];
  }

  const aor = re / r;
  let ar = aor * aor;
  let br = 0;
  let bt = 0;
  let bp = 0;
  let bpp = 0;

  const P = model.p;

  for (let n = 1; n <= WMM2025_MAX_DEGREE; n++) {
    ar = ar * aor;
    let m = 0;
    const D3 = 1;
    let D4 = (n + m + D3) / D3;
    while (D4 > 0) {
      // 未归一化缔合勒让德多项式及其导数的递推
      if (n === m) {
        P[n + m * SIZE] = st * P[n - 1 + (m - 1) * SIZE];
        dp[m][n] = st * dp[m - 1][n - 1] + ct * P[n - 1 + (m - 1) * SIZE];
      } else if (n === 1 && m === 0) {
        P[n + m * SIZE] = ct * P[n - 1 + m * SIZE];
        dp[m][n] = ct * dp[m][n - 1] - st * P[n - 1 + m * SIZE];
      } else if (n > 1 && n !== m) {
        if (m > n - 2) {
          P[n - 2 + m * SIZE] = 0;
          dp[m][n - 2] = 0;
        }
        P[n + m * SIZE] = ct * P[n - 1 + m * SIZE] - model.k[m][n] * P[n - 2 + m * SIZE];
        dp[m][n] =
          ct * dp[m][n - 1] - st * P[n - 1 + m * SIZE] - model.k[m][n] * dp[m][n - 2];
      }

      // 按时间调整 Gauss 系数
      tc[m][n] = model.c[m][n] + dt * model.cd[m][n];
      if (m !== 0) {
        tc[n][m - 1] = model.c[n][m - 1] + dt * model.cd[n][m - 1];
      }

      // 累加球谐展开各项
      const par = ar * P[n + m * SIZE];
      let temp1: number;
      let temp2: number;
      if (m === 0) {
        temp1 = tc[m][n] * cp[m];
        temp2 = tc[m][n] * sp[m];
      } else {
        temp1 = tc[m][n] * cp[m] + tc[n][m - 1] * sp[m];
        temp2 = tc[m][n] * sp[m] - tc[n][m - 1] * cp[m];
      }
      bt = bt - ar * temp1 * dp[m][n];
      bp += model.fm[m] * temp2 * par;
      br += model.fn[n] * temp1 * par;

      // 南北地理极点特例
      if (st === 0 && m === 1) {
        if (n === 1) {
          pp[n] = pp[n - 1];
        } else {
          pp[n] = ct * pp[n - 1] - model.k[m][n] * pp[n - 2];
        }
        const parp = ar * pp[n];
        bpp += model.fm[m] * temp2 * parp;
      }

      D4 -= 1;
      m += D3;
    }
  }

  if (st === 0) {
    bp = bpp;
  } else {
    bp = bp / st;
  }

  // 球坐标 -> 大地坐标
  const bx = -bt * ca - br * sa;
  const by = bp;
  const bz = bt * sa - br * ca;

  const bh = Math.sqrt(bx * bx + by * by);
  const f = Math.sqrt(bh * bh + bz * bz);
  const declination = Math.atan2(by, bx) * RAD2DEG;
  const inclination = Math.atan2(bz, bh) * RAD2DEG;

  // 由 F/I/D 反推各分量（与 pygeomag GeoMagResult.calculate 一致）
  const dRad = declination * DEG2RAD;
  const iRad = inclination * DEG2RAD;
  const x = f * Math.cos(dRad) * Math.cos(iRad);
  const y = f * Math.cos(iRad) * Math.sin(dRad);
  const z = f * Math.sin(iRad);
  const h = f * Math.cos(iRad);

  let gridVariation: number | null = null;
  if (Math.abs(latitude) >= 55) {
    let gv: number;
    if (latitude > 0 && longitude >= 0) {
      gv = declination - longitude;
    } else if (latitude > 0 && longitude < 0) {
      gv = declination + Math.abs(longitude);
    } else if (latitude < 0 && longitude >= 0) {
      gv = declination + longitude;
    } else {
      gv = declination - Math.abs(longitude);
    }
    if (gv > 180) gv -= 360;
    if (gv < -180) gv += 360;
    gridVariation = gv;
  }

  return {
    latitude,
    longitude,
    altitudeKm,
    decimalYear,
    x,
    y,
    z,
    h,
    f,
    inclination,
    declination,
    gridVariation,
    inBlackoutZone: h < BLACKOUT_ZONE_NT,
    inCautionZone: h >= BLACKOUT_ZONE_NT && h < CAUTION_ZONE_NT,
  };
}

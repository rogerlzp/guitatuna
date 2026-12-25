/**
 * 三维向量与 ENU 坐标系工具。
 *
 * 坐标约定（全局统一）：
 * - 世界坐标系为 ENU：X 指向东，Y 指向北，Z 指向上。
 * - 方位角 az = atan2(vx, vy)，从北起顺时针，单位度，范围 [0, 360)。
 * - 仰角 el = asin(vz / |v|)，单位度，范围 [-90, 90]。
 */

export type Vec3 = readonly [number, number, number];

/** 3x3 矩阵，按行优先存储（9 个元素） */
export type Mat3 = readonly [
  number, number, number,
  number, number, number,
  number, number, number,
];

const DEG = Math.PI / 180;

/** 归一化到 [0, 360) */
export function wrapDeg360(deg: number): number {
  let v = deg % 360;
  if (v < 0) v += 360;
  // 避免 -0
  return v === 0 ? 0 : v;
}

/** 归一化到 (-180, 180] */
export function wrapDeg180(deg: number): number {
  let v = wrapDeg360(deg);
  if (v > 180) v -= 360;
  return v === 0 ? 0 : v;
}

/** 方位角与仰角（度）转 ENU 单位向量 */
export function azElToVec(azDeg: number, elDeg: number): Vec3 {
  const az = azDeg * DEG;
  const el = elDeg * DEG;
  const cosEl = Math.cos(el);
  return [
    cosEl * Math.sin(az),
    cosEl * Math.cos(az),
    Math.sin(el),
  ];
}

/** ENU 向量转方位角（[0, 360)）与仰角（[-90, 90]） */
export function vecToAzEl(v: Vec3): { azDeg: number; elDeg: number } {
  const len = Math.hypot(v[0], v[1], v[2]);
  if (len === 0) {
    return { azDeg: 0, elDeg: 0 };
  }
  const z = Math.max(-1, Math.min(1, v[2] / len));
  const elDeg = Math.asin(z) / DEG;
  const azDeg = wrapDeg360(Math.atan2(v[0], v[1]) / DEG);
  return { azDeg, elDeg };
}

/** 3x3 矩阵乘三维向量 */
export function mulMat3Vec(m: Mat3, v: Vec3): Vec3 {
  return [
    m[0] * v[0] + m[1] * v[1] + m[2] * v[2],
    m[3] * v[0] + m[4] * v[1] + m[5] * v[2],
    m[6] * v[0] + m[7] * v[1] + m[8] * v[2],
  ];
}

export function dot(a: Vec3, b: Vec3): number {
  return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
}

export function cross(a: Vec3, b: Vec3): Vec3 {
  return [
    a[1] * b[2] - a[2] * b[1],
    a[2] * b[0] - a[0] * b[2],
    a[0] * b[1] - a[1] * b[0],
  ];
}

export function normalize(v: Vec3): Vec3 {
  const len = Math.hypot(v[0], v[1], v[2]);
  if (len === 0) return [0, 0, 0];
  return [v[0] / len, v[1] / len, v[2] / len];
}

export function angleBetweenDeg(a: Vec3, b: Vec3): number {
  const la = Math.hypot(a[0], a[1], a[2]);
  const lb = Math.hypot(b[0], b[1], b[2]);
  if (la === 0 || lb === 0) return 0;
  const c = Math.max(-1, Math.min(1, dot(a, b) / (la * lb)));
  return Math.acos(c) / DEG;
}

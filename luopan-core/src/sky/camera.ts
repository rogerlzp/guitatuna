/**
 * 针孔相机模型：像素坐标与世界 ENU 方向向量的相互映射。
 */

import { dot, normalize, type Vec3 } from './vec.ts';

const DEG = Math.PI / 180;

export interface PinholeView {
  readonly hfovDeg: number;
  readonly vfovDeg: number;
  readonly width: number;
  readonly height: number;
  /** 世界系下的相机前向、右向、上向单位向量 */
  readonly forward: Vec3;
  readonly right: Vec3;
  readonly up: Vec3;
}

export interface PixelPoint {
  readonly u: number;
  readonly v: number;
}

/** 像素坐标 (u, v)（u 向右 0..width，v 向下 0..height）转世界系单位方向向量 */
export function pixelToDir(view: PinholeView, u: number, v: number): Vec3 {
  const tx = Math.tan((view.hfovDeg * DEG) / 2);
  const ty = Math.tan((view.vfovDeg * DEG) / 2);
  const nx = ((2 * u) / view.width - 1) * tx;
  const ny = (1 - (2 * v) / view.height) * ty;
  return normalize([
    view.forward[0] + nx * view.right[0] + ny * view.up[0],
    view.forward[1] + nx * view.right[1] + ny * view.up[1],
    view.forward[2] + nx * view.right[2] + ny * view.up[2],
  ]);
}

/** 世界系方向向量转像素坐标；若方向在相机背面或侧面（z <= 0）返回 null */
export function dirToPixel(view: PinholeView, d: Vec3): PixelPoint | null {
  const z = dot(d, view.forward);
  if (z <= 0) return null;
  const tx = Math.tan((view.hfovDeg * DEG) / 2);
  const ty = Math.tan((view.vfovDeg * DEG) / 2);
  const x = dot(d, view.right) / z;
  const y = dot(d, view.up) / z;
  return {
    u: ((x / tx + 1) / 2) * view.width,
    v: ((1 - y / ty) / 2) * view.height,
  };
}

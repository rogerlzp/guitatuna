/**
 * 罗盘叠加几何：地图罗盘与 AR 罗盘共用的「显示换算」。
 *
 * 只把引擎给出的真北方位/磁偏角换算成屏幕上的旋转角与横向位置，
 * 不重算磁偏角、不重复任何引擎算法——真北读数一律取自 luopan-core 的 `luopanReading`。
 *
 * 与引擎的一致性由 scripts/verify-compass-overlay.mjs 逐度核对：
 * 叠加角与 luopanReading 的 trueBearing/declination 之和恒为 0（模 360）。
 */

/** 罗盘玫瑰的旋转角（度）：使玫瑰 0°（真北）标记落到屏幕顶端的当前朝向 */
export function roseRotationDeg(trueBearing: number): number {
  return -trueBearing;
}

/** 「航向朝上」模式下地图整体旋转角（度）：使当前朝向对齐屏幕顶端 */
export function mapRotationDeg(trueBearing: number): number {
  return -trueBearing;
}

/** 磁北子午线相对真北子午线（屏幕顶）的夹角（度）= 磁偏角，东偏为正 */
export function magneticMeridianDeg(declination: number): number {
  return declination;
}

/**
 * 横向罗盘带：把某方位角映射为 0..1 的横向位置。
 * 中心为 centerBearing，整条带覆盖 spanDeg 度（跨度可跨 0°/360°）。
 */
export function tapeOffsetFraction(itemBearing: number, centerBearing: number, spanDeg: number): number {
  if (spanDeg <= 0) return 0.5;
  let d = (itemBearing - centerBearing) % 360;
  if (d > 180) d -= 360;
  else if (d <= -180) d += 360;
  return 0.5 + d / spanDeg;
}

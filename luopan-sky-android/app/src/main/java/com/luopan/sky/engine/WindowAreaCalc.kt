package com.luopan.sky.engine

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.round
import kotlin.math.tan

data class NormalizedBox(
    val left: Double,
    val top: Double,
    val right: Double,
    val bottom: Double,
) {
    fun normalized(): NormalizedBox {
        val l = minOf(left, right).coerceIn(0.0, 0.96)
        val r = maxOf(left, right).coerceIn(l + 0.04, 1.0)
        val t = minOf(top, bottom).coerceIn(0.0, 0.96)
        val b = maxOf(top, bottom).coerceIn(t + 0.04, 1.0)
        return NormalizedBox(l, t, r, b)
    }
}

data class WindowAngularGeometry(
    val phiLeftDeg: Double,
    val phiRightDeg: Double,
    val phiCenterDeg: Double,
    val elBottomDeg: Double,
    val elTopDeg: Double,
    val aspectWOverH: Double,
    /** 任一角度因超过可信视场边界被截断时为 true（提示调用方结果已到可达边界）。 */
    val clamped: Boolean = false,
)

data class WindowAreaEstimate(
    val widthM: Double,
    val heightM: Double,
    val areaM2: Double,
    val roundedAreaM2: Double,
    val aspectWOverH: Double,
    val distanceM: Double?,
    val uncertaintyPct: Int,
    val source: String,
    /** 窗洞角度超界、结果按边界估算时为 true。 */
    val geometryClamped: Boolean = false,
)

/** 常见住宅净层高（地板到吊顶）默认值，供双线解算反推距离使用；可由现场实测覆盖。 */
const val DEFAULT_CLEAR_HEIGHT_M = 2.75

/** 反解距离的可信区间（米）：超出即视为解算不可靠。 */
private const val MIN_RELIABLE_DISTANCE_M = 0.5
private const val MAX_RELIABLE_DISTANCE_M = 12.0

/** 角度超界时额外计入的不确定度（百分点），并设上限，避免溢出到无意义区间。 */
private const val CLAMP_UNCERTAINTY_PENALTY_PCT = 12
private const val MAX_UNCERTAINTY_PCT = 60

val WINDOW_AREA_PRESETS = listOf(
    "小窗 ≈1.5㎡" to 1.5,
    "标准窗 ≈2.5㎡" to 2.5,
    "大窗/飘窗 ≈4.0㎡" to 4.0,
    "落地大阳台 ≈6.5㎡" to 6.5,
)

val WINDOW_HEIGHT_ANCHORS = listOf(
    "标准窗高 1.5m" to 1.5,
    "大窗高 1.8m" to 1.8,
    "落地窗/门 2.35m" to 2.35,
)

fun roundAreaToHalfSqM(areaM2: Double): Double =
    (round(areaM2 * 2.0) / 2.0).coerceAtLeast(0.5)

/**
 * Dual-line room height distance solver (ceiling + floor visible simultaneously),
 * canceling handheld height uncertainty.
 */
fun estimateDistanceFromDoubleLine(
    ceilElDeg: Double,
    floorElDeg: Double,
    clearHeightM: Double = DEFAULT_CLEAR_HEIGHT_M,
): Double? {
    if (ceilElDeg <= 5.0 || floorElDeg >= -5.0 || clearHeightM <= 1.5) return null
    val denom = tan(ceilElDeg * PI / 180.0) + tan((-floorElDeg) * PI / 180.0)
    if (denom <= 0.1) return null
    val d = clearHeightM / denom
    // 反解距离超出可信区间时不再静默截断，返回 null 让调用方改用其它锚点（如定高），
    // 避免把被夹断的数值当成真实距离输出。
    if (d < MIN_RELIABLE_DISTANCE_M || d > MAX_RELIABLE_DISTANCE_M) return null
    return d
}

/**
 * Single-line distance solver with >= 12 deg singularity guard.
 */
fun estimateDistanceFromSingleLine(
    lineElDeg: Double,
    deltaHeightM: Double,
): Double? {
    if (abs(lineElDeg) < 12.0 || deltaHeightM <= 0.3) return null
    val d = deltaHeightM / tan(abs(lineElDeg) * PI / 180.0)
    return d.coerceIn(0.5, 12.0)
}

fun computeWindowAngularGeometry(
    box: NormalizedBox,
    hfovDeg: Double,
    vfovDeg: Double,
    cameraPitchDeg: Double = 0.0,
    cameraToWindowYawDeg: Double = 0.0,
): WindowAngularGeometry {
    val nb = box.normalized()
    val tanHalfH = tan((hfovDeg.coerceIn(15.0, 150.0) * PI / 180.0) / 2.0)
    val tanHalfV = tan((vfovDeg.coerceIn(15.0, 150.0) * PI / 180.0) / 2.0)

    val relAzL = atan((2.0 * nb.left - 1.0) * tanHalfH) * 180.0 / PI
    val relAzR = atan((2.0 * nb.right - 1.0) * tanHalfH) * 180.0 / PI
    val rawPhiL = cameraToWindowYawDeg + relAzL
    val rawPhiR = cameraToWindowYawDeg + relAzR
    val clippedPhiR = rawPhiR.coerceIn(-76.0, 78.0)
    val phiL = rawPhiL.coerceIn(-78.0, 76.0)
    val phiR = max(phiL + 2.0, clippedPhiR)
    val rawPhiC = 0.5 * (phiL + phiR)
    val phiC = rawPhiC.coerceIn(-72.0, 72.0)

    val relElT = atan((1.0 - 2.0 * nb.top) * tanHalfV) * 180.0 / PI
    val relElB = atan((1.0 - 2.0 * nb.bottom) * tanHalfV) * 180.0 / PI
    val rawElB = cameraPitchDeg + relElB
    val rawElT = cameraPitchDeg + relElT
    val eBot = rawElB.coerceIn(-78.0, 76.0)
    val eTop = max(eBot + 2.0, rawElT.coerceIn(-76.0, 78.0))

    // 任一角度被可信边界截断（或被最小张角兜底抬高）即标记，供上层提示「已到可达边界」。
    val clamped = phiL != rawPhiL || phiR != rawPhiR || phiC != rawPhiC ||
        eBot != rawElB || eTop != rawElT

    val widthTanSpan = (tan(phiR * PI / 180.0) - tan(phiL * PI / 180.0)).coerceAtLeast(0.02)
    val heightTanSpan = ((tan(eTop * PI / 180.0) - tan(eBot * PI / 180.0)) / cos(phiC * PI / 180.0).coerceAtLeast(0.25))
        .coerceAtLeast(0.02)

    return WindowAngularGeometry(
        phiLeftDeg = phiL,
        phiRightDeg = phiR,
        phiCenterDeg = phiC,
        elBottomDeg = eBot,
        elTopDeg = eTop,
        aspectWOverH = (widthTanSpan / heightTanSpan).coerceIn(0.25, 6.0),
        clamped = clamped,
    )
}

fun estimateWindowAreaFromDistance(
    box: NormalizedBox,
    hfovDeg: Double,
    vfovDeg: Double,
    distanceM: Double,
    cameraPitchDeg: Double = 0.0,
    cameraToWindowYawDeg: Double = 0.0,
    source: String = "ceil_or_floor_gravity",
    uncertaintyPct: Int = 20,
): WindowAreaEstimate {
    val g = computeWindowAngularGeometry(box, hfovDeg, vfovDeg, cameraPitchDeg, cameraToWindowYawDeg)
    val d = distanceM.coerceIn(0.5, 12.0)
    val widthM = (d * (tan(g.phiRightDeg * PI / 180.0) - tan(g.phiLeftDeg * PI / 180.0))).coerceIn(0.4, 12.0)
    val heightM = (d * (tan(g.elTopDeg * PI / 180.0) - tan(g.elBottomDeg * PI / 180.0)) /
        cos(g.phiCenterDeg * PI / 180.0).coerceAtLeast(0.25)).coerceIn(0.4, 6.0)
    val area = (widthM * heightM).coerceIn(0.3, 40.0)
    return WindowAreaEstimate(
        widthM = widthM,
        heightM = heightM,
        areaM2 = area,
        roundedAreaM2 = roundAreaToHalfSqM(area),
        aspectWOverH = g.aspectWOverH,
        distanceM = d,
        uncertaintyPct = if (g.clamped) {
            (uncertaintyPct + CLAMP_UNCERTAINTY_PENALTY_PCT).coerceAtMost(MAX_UNCERTAINTY_PCT)
        } else {
            uncertaintyPct
        },
        source = source,
        geometryClamped = g.clamped,
    )
}

fun estimateWindowAreaFromHeightAnchor(
    box: NormalizedBox,
    hfovDeg: Double,
    vfovDeg: Double,
    knownHeightM: Double,
    cameraPitchDeg: Double = 0.0,
    cameraToWindowYawDeg: Double = 0.0,
): WindowAreaEstimate {
    val g = computeWindowAngularGeometry(box, hfovDeg, vfovDeg, cameraPitchDeg, cameraToWindowYawDeg)
    val h = knownHeightM.coerceIn(0.5, 5.0)
    val w = (g.aspectWOverH * h).coerceIn(0.4, 12.0)
    val area = (w * h).coerceIn(0.3, 40.0)
    val hSpanTan = (tan(g.elTopDeg * PI / 180.0) - tan(g.elBottomDeg * PI / 180.0))
        .coerceAtLeast(0.02)
    val estD = (h * cos(g.phiCenterDeg * PI / 180.0).coerceAtLeast(0.25) / hSpanTan).coerceIn(0.5, 12.0)
    val baseUncertaintyPct = 18
    return WindowAreaEstimate(
        widthM = w,
        heightM = h,
        areaM2 = area,
        roundedAreaM2 = roundAreaToHalfSqM(area),
        aspectWOverH = g.aspectWOverH,
        distanceM = estD,
        uncertaintyPct = if (g.clamped) {
            (baseUncertaintyPct + CLAMP_UNCERTAINTY_PENALTY_PCT).coerceAtMost(MAX_UNCERTAINTY_PCT)
        } else {
            baseUncertaintyPct
        },
        source = "height_ref",
        geometryClamped = g.clamped,
    )
}

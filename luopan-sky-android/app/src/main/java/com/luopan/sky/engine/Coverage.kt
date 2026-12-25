package com.luopan.sky.engine

// 采集覆盖判定：围绕「需要拍到的相对方位区间」做覆盖率与自动停止判定。
//
// 区间必须随场景变化（见 coverageForScene）：
//  - 室内普通窗/阳台：只需覆盖窗户前方有限视野带（默认 ±95°）；
//  - 室内飘窗/转角：视野更宽，需要拍到更大相对方位区间；
//  - 室外全天球（outdoor_open）：前提 1 要求 360° 完整地平，覆盖目标相应放大。
// 原实现把 ±60°/±90°/180° 写死，对 outdoor_open 会在扫到 ±90° 时过早判定「已扫完」，
// 与场景口径（360° 全天球）矛盾。

/** 默认采集视野带（相对窗法线的相对方位角，度） */
private const val DEFAULT_REL_YAW_MIN_DEG = -95.0
private const val DEFAULT_REL_YAW_MAX_DEG = 95.0

/** 「可结束」判定所需完整覆盖的区间（度） */
private const val DEFAULT_REQUIRED_MIN_DEG = -60.0
private const val DEFAULT_REQUIRED_MAX_DEG = 60.0

/** 「自动停止」判定所需完整覆盖的区间（度），同时作为覆盖率的分母区间 */
private const val DEFAULT_AUTOSTOP_MIN_DEG = -90.0
private const val DEFAULT_AUTOSTOP_MAX_DEG = 90.0

/** 自动停止的照片数硬上限兜底（防止无限连拍） */
private const val MAX_AUTO_PHOTOS = 12

class Coverage(
    private val relYawMin: Double = DEFAULT_REL_YAW_MIN_DEG,
    private val relYawMax: Double = DEFAULT_REL_YAW_MAX_DEG,
    private val requiredMinDeg: Double = DEFAULT_REQUIRED_MIN_DEG,
    private val requiredMaxDeg: Double = DEFAULT_REQUIRED_MAX_DEG,
    private val autoStopMinDeg: Double = DEFAULT_AUTOSTOP_MIN_DEG,
    private val autoStopMaxDeg: Double = DEFAULT_AUTOSTOP_MAX_DEG,
) {
    private val intervals = mutableListOf<Pair<Double, Double>>()
    private var photoCount = 0

    fun reset() {
        intervals.clear()
        photoCount = 0
    }

    fun wouldCapture(relYawDeg: Double, hfovDeg: Double): Boolean {
        if (photoCount == 0) return true
        val half = hfovDeg / 2.0
        return uncoveredLength(relYawDeg - half, relYawDeg + half) >= 0.3 * hfovDeg
    }

    fun shouldCapture(relYawDeg: Double, hfovDeg: Double): Boolean {
        if (!wouldCapture(relYawDeg, hfovDeg)) return false
        addShot(relYawDeg, hfovDeg)
        return true
    }

    fun recordShot(relYawDeg: Double, hfovDeg: Double) {
        addShot(relYawDeg, hfovDeg)
    }

    fun canFinish(): Boolean = isRangeFullyCovered(requiredMinDeg, requiredMaxDeg)

    fun shouldAutoStop(): Boolean =
        isRangeFullyCovered(autoStopMinDeg, autoStopMaxDeg) || photoCount >= MAX_AUTO_PHOTOS

    fun coveredIntervals(): List<Pair<Double, Double>> =
        mergeIntervals(intervals.toList())

    fun coverageRatio(): Double {
        val span = autoStopMaxDeg - autoStopMinDeg
        if (span <= 0.0) return 0.0
        return (coveredLength(autoStopMinDeg, autoStopMaxDeg) / span).coerceIn(0.0, 1.0)
    }

    private fun addShot(relYawDeg: Double, hfovDeg: Double) {
        photoCount++
        val half = hfovDeg / 2.0
        intervals.add(clampInterval(relYawDeg - half, relYawDeg + half))
        val merged = mergeIntervals(intervals)
        intervals.clear()
        intervals.addAll(merged)
    }

    private fun clampInterval(start: Double, end: Double): Pair<Double, Double> {
        val s = start.coerceIn(relYawMin, relYawMax)
        val e = end.coerceIn(relYawMin, relYawMax)
        return if (e < s) s to s else s to e
    }

    private fun uncoveredLength(start: Double, end: Double): Double {
        val shot = clampInterval(start, end)
        if (shot.second <= shot.first) return 0.0
        var uncovered = shot.second - shot.first
        for (iv in mergeIntervals(intervals)) {
            val overlapStart = kotlin.math.max(shot.first, iv.first)
            val overlapEnd = kotlin.math.min(shot.second, iv.second)
            if (overlapEnd > overlapStart) uncovered -= overlapEnd - overlapStart
        }
        return uncovered.coerceAtLeast(0.0)
    }

    private fun isRangeFullyCovered(from: Double, to: Double): Boolean =
        uncoveredLength(from, to) <= 1e-6

    private fun coveredLength(from: Double, to: Double): Double {
        val targetStart = from.coerceIn(relYawMin, relYawMax)
        val targetEnd = to.coerceIn(relYawMin, relYawMax)
        if (targetEnd <= targetStart) return 0.0
        var covered = 0.0
        for (iv in mergeIntervals(intervals)) {
            val s = kotlin.math.max(targetStart, iv.first)
            val e = kotlin.math.min(targetEnd, iv.second)
            if (e > s) covered += e - s
        }
        return covered
    }
}

/**
 * 按场景给出采集覆盖区间，使「采集是否扫完」与前提 1 的场景口径保持一致。
 * - outdoor_open：360° 全天球（含背后），自动停止需接近整圈；
 * - indoor_bay：转角/飘窗视野更宽；
 * - 其余（indoor_window / outdoor_balcony）：沿用默认 ±95° 视野带。
 */
fun coverageForScene(sceneType: String): Coverage = when (sceneType) {
    SCENE_OUTDOOR_OPEN -> Coverage(
        relYawMin = -180.0,
        relYawMax = 180.0,
        requiredMinDeg = -150.0,
        requiredMaxDeg = 150.0,
        autoStopMinDeg = -170.0,
        autoStopMaxDeg = 170.0,
    )
    SCENE_INDOOR_BAY -> Coverage(
        relYawMin = -115.0,
        relYawMax = 115.0,
        requiredMinDeg = -75.0,
        requiredMaxDeg = 75.0,
        autoStopMinDeg = -100.0,
        autoStopMaxDeg = 100.0,
    )
    else -> Coverage()
}

fun mergeIntervals(raw: List<Pair<Double, Double>>): List<Pair<Double, Double>> {
    if (raw.isEmpty()) return emptyList()
    val sorted = raw.filter { it.second > it.first }.sortedBy { it.first }
    val out = mutableListOf<Pair<Double, Double>>()
    var cur = sorted.first()
    for (i in 1 until sorted.size) {
        val next = sorted[i]
        if (next.first <= cur.second + 1e-9) {
            cur = cur.first to kotlin.math.max(cur.second, next.second)
        } else {
            out.add(cur)
            cur = next
        }
    }
    out.add(cur)
    return out
}

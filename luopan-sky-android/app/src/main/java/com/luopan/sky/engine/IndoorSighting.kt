package com.luopan.sky.engine

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

const val COL_STATE_UNKNOWN: Byte = -1
const val COL_STATE_OPEN_CLEAR: Byte = 0
const val COL_STATE_MEASURED_BLOCK: Byte = 1
const val COL_STATE_MEASURED_TREE: Byte = 2
const val COL_STATE_INFERRED_EDGE: Byte = 3

data class SightingPoint(
    val trueAzDeg: Double,
    val elDeg: Double,
    val label: String = "",
    val tag: String = "block", // "block" | "clear" | "overhang"
)

data class HorizonProfile(
    val skylineCols: DoubleArray,
    val colStates: ByteArray,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is HorizonProfile) return false
        return skylineCols.contentEquals(other.skylineCols) &&
            colStates.contentEquals(other.colStates)
    }

    override fun hashCode(): Int {
        var result = skylineCols.contentHashCode()
        result = 31 * result + colStates.contentHashCode()
        return result
    }
}

data class MagneticAnomalyStatus(
    val anomalous: Boolean,
    val reason: String?,
)

fun deriveColStates(
    skylineCols: DoubleArray,
    skylineTrees: BooleanArray = BooleanArray(0),
): ByteArray = ByteArray(skylineCols.size) { i ->
    when {
        skylineCols[i].isNaN() -> COL_STATE_UNKNOWN
        i < skylineTrees.size && skylineTrees[i] -> COL_STATE_MEASURED_TREE
        else -> COL_STATE_MEASURED_BLOCK
    }
}

fun buildHorizonProfileFromSightings(
    points: List<SightingPoint>,
    windowNormalAzDeg: Double,
    hasClearBase: Boolean,
    config: PanoConfig = PanoConfig(),
    sideBlockHalfWidthDeg: Double = 22.0,
): HorizonProfile {
    val w = config.width
    val blockPoints = points.filter { it.tag == "block" }

    if (hasClearBase && blockPoints.isEmpty()) {
        return HorizonProfile(
            skylineCols = DoubleArray(w) { 0.0 },
            colStates = ByteArray(w) { COL_STATE_OPEN_CLEAR },
        )
    }

    if (hasClearBase && blockPoints.isNotEmpty()) {
        val sky = DoubleArray(w) { 0.0 }
        val states = ByteArray(w) { COL_STATE_OPEN_CLEAR }
        val mapped = blockPoints
            .map { pt ->
                wrapDeg180(pt.trueAzDeg - windowNormalAzDeg) to pt.elDeg.coerceIn(0.0, config.elMaxDeg)
            }
            .sortedBy { it.first }

        for (col in 0 until w) {
            val relAz = config.azMinDeg + (col + 0.5) / w * (config.azMaxDeg - config.azMinDeg)
            // 相邻同侧遮挡点之间做段内插值
            for (i in 0 until mapped.lastIndex) {
                val (a0, e0) = mapped[i]
                val (a1, e1) = mapped[i + 1]
                if (a1 - a0 <= sideBlockHalfWidthDeg * 2.2 && relAz in a0..a1) {
                    val span = a1 - a0
                    val t = if (span <= 1e-6) 0.0 else (relAz - a0) / span
                    val v = e0 + t * (e1 - e0)
                    if (v > sky[col]) {
                        sky[col] = v
                        states[col] = COL_STATE_MEASURED_BLOCK
                    }
                }
            }
            // 每个侧楼瞄点按局部半宽余弦衰减回开阔基底 0°
            val wrapFull = config.azMaxDeg - config.azMinDeg >= 360.0 - 1e-6
            for ((ptAz, ptEl) in mapped) {
                val d = if (wrapFull) abs(wrapDeg180(relAz - ptAz)) else abs(relAz - ptAz)
                if (d <= sideBlockHalfWidthDeg) {
                    val factor = 0.5 * (1.0 + cos(PI * d / sideBlockHalfWidthDeg))
                    val candidate = ptEl * factor
                    if (candidate > sky[col]) {
                        sky[col] = candidate
                    }
                    if (d <= sideBlockHalfWidthDeg * 0.45) {
                        states[col] = COL_STATE_MEASURED_BLOCK
                    } else if (states[col] != COL_STATE_MEASURED_BLOCK) {
                        states[col] = COL_STATE_INFERRED_EDGE
                    }
                }
            }
        }
        return HorizonProfile(sky, states)
    }

    if (blockPoints.isEmpty()) {
        return HorizonProfile(
            skylineCols = DoubleArray(w) { Double.NaN },
            colStates = ByteArray(w) { COL_STATE_UNKNOWN },
        )
    }

    val sorted = blockPoints
        .map { pt ->
            wrapDeg180(pt.trueAzDeg - windowNormalAzDeg) to pt.elDeg.coerceIn(config.elMinDeg, config.elMaxDeg)
        }
        .sortedBy { it.first }

    val sky = DoubleArray(w)
    val states = ByteArray(w)
    for (col in 0 until w) {
        val relAz = config.azMinDeg + (col + 0.5) / w * (config.azMaxDeg - config.azMinDeg)
        when {
            sorted.size == 1 -> {
                sky[col] = sorted[0].second
                states[col] = if (abs(relAz - sorted[0].first) <= 18.0) {
                    COL_STATE_MEASURED_BLOCK
                } else {
                    COL_STATE_INFERRED_EDGE
                }
            }
            relAz < sorted.first().first -> {
                sky[col] = sorted.first().second
                states[col] = COL_STATE_INFERRED_EDGE
            }
            relAz > sorted.last().first -> {
                sky[col] = sorted.last().second
                states[col] = COL_STATE_INFERRED_EDGE
            }
            else -> {
                var value = sorted.last().second
                for (i in 1 until sorted.size) {
                    val (a0, e0) = sorted[i - 1]
                    val (a1, e1) = sorted[i]
                    if (relAz <= a1) {
                        val span = a1 - a0
                        val t = if (span <= 1e-6) 0.0 else (relAz - a0) / span
                        value = e0 + t * (e1 - e0)
                        break
                    }
                }
                sky[col] = value
                states[col] = COL_STATE_MEASURED_BLOCK
            }
        }
    }
    return HorizonProfile(sky, states)
}

fun detectMagneticAnomaly(
    magFieldUt: Double,
    magAccuracy: Int,
    gyroDeltaDeg: Double = 0.0,
    magDeltaDeg: Double = 0.0,
    expectedFieldUt: Double? = null,
    measuredDipDeg: Double = Double.NaN,
    expectedDipDeg: Double? = null,
): MagneticAnomalyStatus {
    if (magAccuracy == 0) {
        return MagneticAnomalyStatus(true, "磁力计精度较低")
    }
    if (magFieldUt > 0.0) {
        val fieldAnomalous = if (expectedFieldUt != null && expectedFieldUt > 0.0) {
            abs(magFieldUt - expectedFieldUt) > 12.0
        } else {
            magFieldUt < 22.0 || magFieldUt > 70.0
        }
        if (fieldAnomalous) {
            return MagneticAnomalyStatus(true, "窗边金属/钢筋磁场异常")
        }
    }
    if (!measuredDipDeg.isNaN() && expectedDipDeg != null && abs(measuredDipDeg - expectedDipDeg) > 8.0) {
        return MagneticAnomalyStatus(true, "窗边三维磁场倾角异常")
    }
    if (abs(wrapDeg180(magDeltaDeg - gyroDeltaDeg)) > 12.0) {
        return MagneticAnomalyStatus(true, "转动时磁航向漂移较大")
    }
    return MagneticAnomalyStatus(false, null)
}

fun computeLiveTrueAzEl(
    absR: FloatArray?,
    gameR: FloatArray?,
    displayRotation: Int,
    declinationDeg: Double,
): AzEl? {
    val azMat = absR ?: gameR ?: return null
    val elMat = gameR ?: absR ?: return null
    val rawAz = vecToAzEl(worldAxes(azMat, displayRotation).forward).azDeg
    val trueAz = if (absR != null) wrapDeg360(rawAz + declinationDeg) else wrapDeg360(rawAz)
    val el = vecToAzEl(worldAxes(elMat, displayRotation).forward).elDeg
    return AzEl(azDeg = trueAz, elDeg = el)
}

fun circularMeanAzDeg(azimuthsDeg: List<Double>): Double {
    if (azimuthsDeg.isEmpty()) return 180.0
    var sumSin = 0.0
    var sumCos = 0.0
    for (az in azimuthsDeg) {
        val rad = az * PI / 180.0
        sumSin += sin(rad)
        sumCos += cos(rad)
    }
    if (sumSin == 0.0 && sumCos == 0.0) return wrapDeg360(azimuthsDeg.first())
    return wrapDeg360(atan2(sumSin, sumCos) * 180.0 / PI)
}

fun skylineColsFromSightingPoints(
    points: List<SightingPoint>,
    windowNormalAzDeg: Double,
    config: PanoConfig = PanoConfig(),
): DoubleArray = buildHorizonProfileFromSightings(
    points = points,
    windowNormalAzDeg = windowNormalAzDeg,
    hasClearBase = false,
    config = config,
).skylineCols

fun fillUnmeasuredSkylineEdges(cols: DoubleArray): DoubleArray {
    val out = cols.copyOf()
    val firstValid = out.indexOfFirst { !it.isNaN() }
    if (firstValid < 0) return out
    val lastValid = out.indexOfLast { !it.isNaN() }

    for (i in 0 until firstValid) {
        out[i] = out[firstValid]
    }
    for (i in (lastValid + 1) until out.size) {
        out[i] = out[lastValid]
    }

    var prevValid = firstValid
    var i = firstValid + 1
    while (i <= lastValid) {
        if (!out[i].isNaN()) {
            val gap = i - prevValid
            if (gap > 1) {
                val e0 = out[prevValid]
                val e1 = out[i]
                for (k in 1 until gap) {
                    val t = k.toDouble() / gap
                    out[prevValid + k] = e0 + t * (e1 - e0)
                }
            }
            prevValid = i
        }
        i++
    }
    return out
}

fun isOutdoorDaylight(utcMs: Long, latDeg: Double, lonDeg: Double): Boolean =
    sunHorizontal(utcMs, latDeg, lonDeg).altitudeDeg > -2.0

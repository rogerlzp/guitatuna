package com.luopan.sky.engine

import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.floor

const val HORIZON_BIN_DEG = 0.5
const val HORIZON_BIN_COUNT = 720

data class HorizonPoint(val azDeg: Double, val elDeg: Double)

data class HorizonBox(val azFromDeg: Double, val azToDeg: Double, val elTopDeg: Double)

class HorizonMask(val binDeg: Double = HORIZON_BIN_DEG, val el: DoubleArray = DoubleArray(HORIZON_BIN_COUNT) { Double.NaN })

fun createEmptyMask(fillElDeg: Double = Double.NaN): HorizonMask =
    HorizonMask(el = DoubleArray(HORIZON_BIN_COUNT) { fillElDeg })

fun maskFromPolyline(points: List<HorizonPoint>): HorizonMask {
    val el = DoubleArray(HORIZON_BIN_COUNT) { Double.NaN }
    if (points.isEmpty()) return HorizonMask(el = el)
    if (points.size == 1) {
        val b = (kotlin.math.round(wrapDeg360(points[0].azDeg) / HORIZON_BIN_DEG).toInt()) % HORIZON_BIN_COUNT
        el[b] = points[0].elDeg
        return HorizonMask(el = el)
    }
    for (i in 0 until points.size - 1) {
        val p1 = points[i]
        val p2 = points[i + 1]
        if (p1.elDeg.isNaN() || p2.elDeg.isNaN()) continue
        val az1 = wrapDeg360(p1.azDeg)
        val dAz = wrapDeg180(p2.azDeg - p1.azDeg)
        val len = kotlin.math.abs(dAz)
        if (len < 1e-9) {
            val b = (kotlin.math.round(az1 / HORIZON_BIN_DEG).toInt()) % HORIZON_BIN_COUNT
            el[b] = if (el[b].isNaN()) p1.elDeg else kotlin.math.max(el[b], p1.elDeg)
            continue
        }
        for (b in 0 until HORIZON_BIN_COUNT) {
            val az = b * HORIZON_BIN_DEG
            val offset = if (dAz >= 0) wrapDeg360(az - az1) else wrapDeg360(az1 - az)
            if (offset <= len + 1e-9) {
                val frac = kotlin.math.min(1.0, offset / len)
                val value = p1.elDeg + frac * (p2.elDeg - p1.elDeg)
                el[b] = if (el[b].isNaN()) value else kotlin.math.max(el[b], value)
            }
        }
    }
    return HorizonMask(el = el)
}

fun sampleMask(mask: HorizonMask, azDeg: Double): Double {
    val n = mask.el.size
    val pos = wrapDeg360(azDeg) / mask.binDeg
    val i0 = floor(pos).toInt() % n
    val f = pos - floor(pos)
    val e0 = mask.el[(i0 + n) % n]
    if (f < 1e-9) return e0
    val i1 = (i0 + 1) % n
    val e1 = mask.el[i1]
    if (1.0 - f < 1e-9) return e1
    if (e0.isNaN() || e1.isNaN()) return Double.NaN
    return e0 + f * (e1 - e0)
}

fun offsetMask(mask: HorizonMask, dAzDeg: Double, dElDeg: Double): HorizonMask {
    val shifted = DoubleArray(mask.el.size)
    for (b in mask.el.indices) {
        val az = b * mask.binDeg
        val sampled = sampleMask(mask, az - dAzDeg)
        shifted[b] = if (sampled.isNaN()) Double.NaN else sampled + dElDeg
    }
    return HorizonMask(binDeg = mask.binDeg, el = shifted)
}

fun maskFromBoxes(boxes: List<HorizonBox>, backgroundElDeg: Double = 0.0): HorizonMask {
    val el = DoubleArray(HORIZON_BIN_COUNT) { backgroundElDeg }
    for (box in boxes) {
        val from = wrapDeg360(box.azFromDeg)
        val span = if (box.azToDeg - box.azFromDeg >= 360.0) {
            360.0
        } else {
            wrapDeg360(box.azToDeg - box.azFromDeg)
        }
        for (b in 0 until HORIZON_BIN_COUNT) {
            val az = b * HORIZON_BIN_DEG
            val offset = wrapDeg360(az - from)
            if (offset <= span + 1e-9) {
                el[b] = if (el[b].isNaN()) box.elTopDeg else kotlin.math.max(el[b], box.elTopDeg)
            }
        }
    }
    return HorizonMask(el = el)
}

fun boxFromBuilding(
    azCenterDeg: Double,
    widthM: Double,
    distanceM: Double,
    heightM: Double,
    eyeHeightM: Double,
): HorizonBox {
    val elTopDeg = atan((heightM - eyeHeightM) / distanceM) * 180.0 / PI
    val halfAngleDeg = atan((widthM / 2.0) / distanceM) * 180.0 / PI
    return HorizonBox(
        azFromDeg = wrapDeg360(azCenterDeg - halfAngleDeg),
        azToDeg = wrapDeg360(azCenterDeg + halfAngleDeg),
        elTopDeg = elTopDeg,
    )
}
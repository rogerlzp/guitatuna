package com.luopan.sky.engine

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tan

data class PanoConfig(
    val width: Int = 1000,
    val height: Int = 350,
    val azMinDeg: Double = -100.0,
    val azMaxDeg: Double = 100.0,
    val elMinDeg: Double = -10.0,
    val elMaxDeg: Double = 60.0,
)

fun panoConfigForScene(sceneType: String): PanoConfig = when (sceneType) {
    SCENE_OUTDOOR_OPEN -> PanoConfig(
        width = 1440,
        height = 400,
        azMinDeg = -180.0,
        azMaxDeg = 180.0,
        elMinDeg = -10.0,
        elMaxDeg = 90.0,
    )
    else -> PanoConfig(
        width = 1000,
        height = 400,
        azMinDeg = -100.0,
        azMaxDeg = 100.0,
        elMinDeg = -10.0,
        elMaxDeg = 90.0,
    )
}

data class PhotoPixels(
    val width: Int,
    val height: Int,
    val argb: IntArray,
    val view: PinholeView,
)

data class PanoResult(
    val argb: IntArray,
    val coverageMask: BooleanArray,
    val width: Int,
    val height: Int,
)

private data class PhotoStitchPrep(
    val width: Int,
    val height: Int,
    val argb: IntArray,
    val tx: Double,
    val ty: Double,
    val fx: Double,
    val fy: Double,
    val fz: Double,
    val rx: Double,
    val ry: Double,
    val rz: Double,
    val ux: Double,
    val uy: Double,
    val uz: Double,
    val pxPerDeg: Double,
)

private fun PhotoPixels.toStitchPrep(): PhotoStitchPrep {
    val v = view
    return PhotoStitchPrep(
        width = width,
        height = height,
        argb = argb,
        tx = tan((v.hfovDeg * PI / 180.0) / 2.0),
        ty = tan((v.vfovDeg * PI / 180.0) / 2.0),
        fx = v.forward.x,
        fy = v.forward.y,
        fz = v.forward.z,
        rx = v.right.x,
        ry = v.right.y,
        rz = v.right.z,
        ux = v.up.x,
        uy = v.up.y,
        uz = v.up.z,
        pxPerDeg = width / v.hfovDeg.coerceAtLeast(10.0),
    )
}

fun stitchPanorama(photos: List<PhotoPixels>, config: PanoConfig = PanoConfig()): PanoResult {
    val w = config.width
    val h = config.height
    val argb = IntArray(w * h)
    val mask = BooleanArray(w * h)
    val prepped = photos.map { it.toStitchPrep() }
    val elSpan = config.elMaxDeg - config.elMinDeg
    val azSpan = config.azMaxDeg - config.azMinDeg

    val sinAz = DoubleArray(w)
    val cosAz = DoubleArray(w)
    for (col in 0 until w) {
        val az = config.azMinDeg + (col + 0.5) / w * azSpan
        val azRad = az * PI / 180.0
        sinAz[col] = sin(azRad)
        cosAz[col] = cos(azRad)
    }

    for (row in 0 until h) {
        val el = config.elMaxDeg - (row + 0.5) / h * elSpan
        val elRad = el * PI / 180.0
        val cosEl = cos(elRad)
        val sinEl = sin(elRad)

        for (col in 0 until w) {
            val dx = cosEl * sinAz[col]
            val dy = cosEl * cosAz[col]
            val dz = sinEl

            var bestIdx = -1
            var bestScore = 0.0
            var bestU = 0.0
            var bestV = 0.0

            for (i in prepped.indices) {
                val p = prepped[i]
                val z = dx * p.fx + dy * p.fy + dz * p.fz
                if (z <= 0.0) continue
                val xr = (dx * p.rx + dy * p.ry + dz * p.rz) / z
                val yu = (dx * p.ux + dy * p.uy + dz * p.uz) / z
                val u = ((xr / p.tx + 1.0) / 2.0) * p.width
                val v = ((1.0 - yu / p.ty) / 2.0) * p.height
                if (u < 0.0 || u >= p.width || v < 0.0 || v >= p.height) continue
                val score = z * (1.0 + 0.15 * kotlin.math.min(p.pxPerDeg / 20.0, 2.5))
                if (score > bestScore) {
                    bestScore = score
                    bestIdx = i
                    bestU = u
                    bestV = v
                }
            }

            val idx = row * w + col
            if (bestIdx >= 0) {
                val photo = prepped[bestIdx]
                val u = bestU.coerceIn(0.0, photo.width - 1.0).roundToInt()
                val v = bestV.coerceIn(0.0, photo.height - 1.0).roundToInt()
                argb[idx] = photo.argb[v * photo.width + u]
                mask[idx] = true
            } else {
                argb[idx] = 0x00000000
                mask[idx] = false
            }
        }
    }
    return PanoResult(argb, mask, w, h)
}

fun detectSkyline(pano: PanoResult, config: PanoConfig = PanoConfig()): DoubleArray {
    val w = pano.width
    val h = pano.height
    val raw = DoubleArray(w) { Double.NaN }
    val lumSamples = mutableListOf<Double>()
    for (col in 0 until w) {
        for (row in 0 until h / 3) {
            val idx = row * w + col
            if (!pano.coverageMask[idx]) continue
            lumSamples.add(luminance(pano.argb[idx]))
        }
    }
    val adaptive = if (lumSamples.isEmpty()) 0.55 else lumSamples.average() * 0.9
    for (col in 0 until w) {
        var nonSky = 0
        var found = false
        for (row in 0 until h) {
            val idx = row * w + col
            if (!pano.coverageMask[idx]) continue
            if (isSkyPixel(pano.argb[idx], adaptive)) {
                nonSky = 0
            } else {
                nonSky++
                if (nonSky >= 4) {
                    val lastSkyRow = (row - nonSky).coerceAtLeast(0)
                    val elRow = config.elMaxDeg - (lastSkyRow + 0.5) / h * (config.elMaxDeg - config.elMinDeg)
                    raw[col] = elRow
                    found = true
                    break
                }
            }
        }
        if (!found) raw[col] = Double.NaN
    }
    return medianFilter9(raw)
}

fun skylineColsToHorizonMask(colElDeg: DoubleArray, config: PanoConfig, azOffsetDeg: Double): HorizonMask {
    val points = ArrayList<HorizonPoint>(colElDeg.size + 1)
    val w = colElDeg.size
    for (col in 0 until w) {
        val el = colElDeg[col]
        val relAz = config.azMinDeg + (col + 0.5) / w * (config.azMaxDeg - config.azMinDeg)
        val az = wrapDeg360(azOffsetDeg + relAz)
        points.add(HorizonPoint(az, el))
    }
    if (config.azMaxDeg - config.azMinDeg >= 360.0 - 1e-6 && points.size >= 2) {
        points.add(points.first())
    }
    return maskFromPolyline(points)
}

private fun luminance(argb: Int): Double {
    val a = argb ushr 24
    if (a == 0) return 0.0
    val r = (argb shr 16) and 0xFF
    val g = (argb shr 8) and 0xFF
    val b = argb and 0xFF
    return (0.299 * r + 0.587 * g + 0.114 * b) / 255.0
}

private fun isSkyPixel(argb: Int, adaptiveLum: Double): Boolean {
    val a = argb ushr 24
    if (a == 0) return false
    val r = (argb shr 16) and 0xFF
    val g = (argb shr 8) and 0xFF
    val b = argb and 0xFF
    val maxC = maxOf(r, g, b)
    val minC = minOf(r, g, b)
    val lum = luminance(argb)
    val sat = if (maxC == 0) 0.0 else (maxC - minC).toDouble() / maxC
    val blueDominant = b > r * 1.05 && b > g * 1.02
    val brightLowSat = lum > adaptiveLum && sat < 0.35
    return brightLowSat || blueDominant
}

private fun medianFilter9(values: DoubleArray): DoubleArray {
    val out = DoubleArray(values.size)
    for (i in values.indices) {
        val window = DoubleArray(9)
        var count = 0
        for (d in -4..4) {
            val j = i + d
            if (j in values.indices && !values[j].isNaN()) {
                window[count++] = values[j]
            }
        }
        out[i] = if (count == 0) Double.NaN else window.copyOf(count).sorted()[count / 2]
    }
    return out
}
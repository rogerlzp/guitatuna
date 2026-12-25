package com.luopan.sky.engine

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

fun tapeOffsetFraction(
    itemBearingDeg: Double,
    centerBearingDeg: Double,
    spanDeg: Double = 120.0,
): Double {
    if (spanDeg <= 0.0) return 0.5
    val d = wrapDeg180(itemBearingDeg - centerBearingDeg)
    return 0.5 + d / spanDeg
}

data class PostureHeadingResult(
    val headingDeg: Double,
    val elevationDeg: Double,
    val isFlatPosture: Boolean,
)

fun blendPostureHeading(
    forwardVec: Vec3,
    topVec: Vec3,
): PostureHeadingResult {
    val flatFactor = ((abs(forwardVec.z) - 0.72) / 0.18).coerceIn(0.0, 1.0)
    val fLen = kotlin.math.sqrt(forwardVec.x * forwardVec.x + forwardVec.y * forwardVec.y)
    val fx = if (fLen > 1e-6) forwardVec.x / fLen else 0.0
    val fy = if (fLen > 1e-6) forwardVec.y / fLen else 1.0

    val topSign = if (forwardVec.z > 0.0) -1.0 else 1.0
    val rawTx = topVec.x * topSign
    val rawTy = topVec.y * topSign
    val tLen = kotlin.math.sqrt(rawTx * rawTx + rawTy * rawTy)
    val tx = if (tLen > 1e-6) rawTx / tLen else fx
    val ty = if (tLen > 1e-6) rawTy / tLen else fy

    val bx = (1.0 - flatFactor) * fx + flatFactor * tx
    val by = (1.0 - flatFactor) * fy + flatFactor * ty
    val headingDeg = if (bx * bx + by * by > 1e-9) {
        wrapDeg360(atan2(bx, by) * 180.0 / PI)
    } else {
        wrapDeg360(vecToAzEl(forwardVec).azDeg)
    }
    val elevationDeg = vecToAzEl(forwardVec).elDeg
    return PostureHeadingResult(
        headingDeg = headingDeg,
        elevationDeg = elevationDeg,
        isFlatPosture = flatFactor >= 0.5,
    )
}

class CircularHeadingFilter {
    private var initialized = false
    private var sinAcc = 0.0
    private var cosAcc = 1.0

    fun reset() {
        initialized = false
        sinAcc = 0.0
        cosAcc = 1.0
    }

    fun update(rawDeg: Double, angularSpeedDegS: Double = 0.0): Double {
        val rad = rawDeg * PI / 180.0
        val s = sin(rad)
        val c = cos(rad)
        if (!initialized) {
            sinAcc = s
            cosAcc = c
            initialized = true
            return wrapDeg360(rawDeg)
        }
        val alpha = when {
            angularSpeedDegS >= 30.0 -> 0.65
            angularSpeedDegS >= 10.0 -> 0.35
            else -> 0.16
        }
        sinAcc = (1.0 - alpha) * sinAcc + alpha * s
        cosAcc = (1.0 - alpha) * cosAcc + alpha * c
        val norm = kotlin.math.sqrt(sinAcc * sinAcc + cosAcc * cosAcc)
        if (norm > 1e-6) {
            sinAcc /= norm
            cosAcc /= norm
        }
        return wrapDeg360(atan2(sinAcc, cosAcc) * 180.0 / PI)
    }
}

data class ArSunScreenPoint(
    val x: Float,
    val y: Float,
    val azDeg: Double,
    val elDeg: Double,
    val minuteOfDay: Int,
)

data class ArSunArcOverlayData(
    val label: String,
    val colorArgb: Long,
    val points: List<ArSunScreenPoint>,
    val hourMarkers: List<ArSunScreenPoint>,
)

fun buildArCameraView(
    trueAzDeg: Double,
    elDeg: Double,
    rollDeg: Double,
    hfovDeg: Double,
    vfovDeg: Double,
    widthPx: Int,
    heightPx: Int,
): PinholeView {
    val forward = azElToVec(trueAzDeg, elDeg.coerceIn(-85.0, 85.0))
    val worldUp = Vec3(0.0, 0.0, 1.0)
    val rawRight = cross(forward, worldUp)
    val right0 = if (dot(rawRight, rawRight) > 1e-6) {
        normalize(rawRight)
    } else {
        azElToVec(trueAzDeg + 90.0, 0.0)
    }
    val up0 = normalize(cross(right0, forward))

    val rollRad = rollDeg * PI / 180.0
    val cr = cos(rollRad)
    val sr = sin(rollRad)
    val right = normalize(
        Vec3(
            right0.x * cr + up0.x * sr,
            right0.y * cr + up0.y * sr,
            right0.z * cr + up0.z * sr,
        ),
    )
    val up = normalize(
        Vec3(
            up0.x * cr - right0.x * sr,
            up0.y * cr - right0.y * sr,
            up0.z * cr - right0.z * sr,
        ),
    )
    return PinholeView(
        hfovDeg = hfovDeg,
        vfovDeg = vfovDeg,
        width = widthPx.coerceAtLeast(1),
        height = heightPx.coerceAtLeast(1),
        forward = forward,
        right = right,
        up = up,
    )
}

fun projectArSunArcs(
    latDeg: Double,
    lonDeg: Double,
    tzOffsetMinutes: Int,
    year: Int,
    view: PinholeView,
): List<ArSunArcOverlayData> {
    val dates = defaultKeyDates(year, tzOffsetMinutes)
    val seasons = listOf(
        Triple("冬至", dates.first, 0xFFFF6B35L),
        Triple("大寒", dates.second, 0xFFF7C548L),
        Triple("夏至", dates.third, 0xFF4EA8DEL),
    )
    val minX = -0.25f * view.width
    val maxX = 1.25f * view.width
    val minY = -0.25f * view.height
    val maxY = 1.25f * view.height
    val targetHours = setOf(8 * 60, 10 * 60, 12 * 60, 14 * 60, 16 * 60)

    return seasons.map { (label, localDate, colorArgb) ->
        val daySamples = DaySunCache.getDaySamples(
            latDeg = latDeg,
            lonDeg = lonDeg,
            tzOffsetMinutes = tzOffsetMinutes,
            localDate = localDate,
            stepMinutes = 10,
        )
        val pts = mutableListOf<ArSunScreenPoint>()
        val markers = mutableListOf<ArSunScreenPoint>()
        daySamples.forEachIndexed { idx, hp ->
            val minuteOfDay = idx * 10
            if (hp.altitudeDeg <= 0.0) return@forEachIndexed
            val dir = azElToVec(hp.azimuthDeg, hp.altitudeDeg)
            val px = dirToPixel(view, dir) ?: return@forEachIndexed
            val xf = px.u.toFloat()
            val yf = px.v.toFloat()
            if (xf in minX..maxX && yf in minY..maxY) {
                val pt = ArSunScreenPoint(xf, yf, hp.azimuthDeg, hp.altitudeDeg, minuteOfDay)
                pts.add(pt)
                if (minuteOfDay in targetHours &&
                    xf in 0f..view.width.toFloat() &&
                    yf in 0f..view.height.toFloat()
                ) {
                    markers.add(pt)
                }
            }
        }
        ArSunArcOverlayData(
            label = label,
            colorArgb = colorArgb,
            points = pts,
            hourMarkers = markers,
        )
    }
}

fun computeDecoupledCameraAzDeg(
    lockedWindowNormalAzDeg: Double,
    gameYawAtLockDeg: Double,
    currentGameYawDeg: Double,
    manualBiasDeg: Double = 0.0,
): Double = wrapDeg360(
    lockedWindowNormalAzDeg + wrapDeg180(currentGameYawDeg - gameYawAtLockDeg) + manualBiasDeg,
)

fun adjustFovForFillCenterCrop(
    sensorHfovDeg: Double,
    sensorVfovDeg: Double,
    bufferAspectWOverH: Double,
    viewWidthPx: Int,
    viewHeightPx: Int,
): Pair<Double, Double> {
    if (viewWidthPx <= 0 || viewHeightPx <= 0 || bufferAspectWOverH <= 0.0) {
        return sensorHfovDeg to sensorVfovDeg
    }
    val viewAspect = viewWidthPx.toDouble() / viewHeightPx.toDouble()
    return when {
        viewAspect < bufferAspectWOverH - 1e-4 -> {
            val scaleX = viewAspect / bufferAspectWOverH
            val adjH = 2.0 * atan(tan(sensorHfovDeg * PI / 360.0) * scaleX) * 180.0 / PI
            adjH.coerceIn(15.0, 150.0) to sensorVfovDeg.coerceIn(15.0, 150.0)
        }
        viewAspect > bufferAspectWOverH + 1e-4 -> {
            val scaleY = bufferAspectWOverH / viewAspect
            val adjV = 2.0 * atan(tan(sensorVfovDeg * PI / 360.0) * scaleY) * 180.0 / PI
            sensorHfovDeg.coerceIn(15.0, 150.0) to adjV.coerceIn(15.0, 150.0)
        }
        else -> sensorHfovDeg to sensorVfovDeg
    }
}

enum class PreviewFitMode {
    FIT_UNCROPPED,
    FILL_SCREEN,
}

data class PreviewViewportProjection(
    val contentLeftPx: Float,
    val contentTopPx: Float,
    val contentWidthPx: Float,
    val contentHeightPx: Float,
    val displayHfovDeg: Double,
    val displayVfovDeg: Double,
)

fun computePreviewViewportProjection(
    sensorHfovDeg: Double,
    sensorVfovDeg: Double,
    bufferAspectWOverH: Double,
    viewWidthPx: Int,
    viewHeightPx: Int,
    fitMode: PreviewFitMode = PreviewFitMode.FIT_UNCROPPED,
): PreviewViewportProjection {
    if (viewWidthPx <= 0 || viewHeightPx <= 0 || bufferAspectWOverH <= 0.0) {
        return PreviewViewportProjection(
            contentLeftPx = 0f,
            contentTopPx = 0f,
            contentWidthPx = viewWidthPx.coerceAtLeast(1).toFloat(),
            contentHeightPx = viewHeightPx.coerceAtLeast(1).toFloat(),
            displayHfovDeg = sensorHfovDeg,
            displayVfovDeg = sensorVfovDeg,
        )
    }
    val vw = viewWidthPx.toDouble()
    val vh = viewHeightPx.toDouble()
    val viewAspect = vw / vh
    return if (fitMode == PreviewFitMode.FIT_UNCROPPED) {
        val cw: Double
        val ch: Double
        if (viewAspect < bufferAspectWOverH) {
            cw = vw
            ch = vw / bufferAspectWOverH
        } else {
            ch = vh
            cw = vh * bufferAspectWOverH
        }
        val left = ((vw - cw) / 2.0).toFloat()
        val top = ((vh - ch) / 2.0).toFloat()
        PreviewViewportProjection(
            contentLeftPx = left,
            contentTopPx = top,
            contentWidthPx = cw.toFloat().coerceAtLeast(1f),
            contentHeightPx = ch.toFloat().coerceAtLeast(1f),
            displayHfovDeg = sensorHfovDeg,
            displayVfovDeg = sensorVfovDeg,
        )
    } else {
        val (h, v) = adjustFovForFillCenterCrop(
            sensorHfovDeg = sensorHfovDeg,
            sensorVfovDeg = sensorVfovDeg,
            bufferAspectWOverH = bufferAspectWOverH,
            viewWidthPx = viewWidthPx,
            viewHeightPx = viewHeightPx,
        )
        PreviewViewportProjection(
            contentLeftPx = 0f,
            contentTopPx = 0f,
            contentWidthPx = vw.toFloat(),
            contentHeightPx = vh.toFloat(),
            displayHfovDeg = h,
            displayVfovDeg = v,
        )
    }
}

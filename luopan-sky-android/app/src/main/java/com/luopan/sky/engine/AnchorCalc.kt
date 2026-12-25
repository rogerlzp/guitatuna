package com.luopan.sky.engine

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

data class AnchorResult(
    val azOffsetDeg: Double,
    val source: String,
    val azDeltaDeg: Double,
    val elErrorDeg: Double = 0.0,
    val elWarning: Boolean = false,
)

fun rotateAroundZCwVec(v: Vec3, cwDeg: Double): Vec3 {
    val a = cwDeg * PI / 180.0
    val c = cos(a)
    val s = sin(a)
    return Vec3(v.x * c + v.y * s, -v.x * s + v.y * c, v.z)
}

fun anchorFromMagnetic(
    absForwardDirs: List<Vec3>,
    gameForwardDirs: List<Vec3>,
    declinationDeg: Double,
    magAccuracy: Double,
): AnchorResult {
    require(absForwardDirs.size == gameForwardDirs.size && absForwardDirs.isNotEmpty())
    var sumSin = 0.0
    var sumCos = 0.0
    for (i in absForwardDirs.indices) {
        val delta = wrapDeg180(
            vecToAzEl(absForwardDirs[i]).azDeg - vecToAzEl(gameForwardDirs[i]).azDeg,
        )
        val rad = delta * PI / 180.0
        sumSin += sin(rad)
        sumCos += cos(rad)
    }
    val meanRad = atan2(sumSin, sumCos)
    val azOffset = wrapDeg360(meanRad * 180.0 / PI + declinationDeg)
    val azDelta = if (magAccuracy < 2.0) 8.0 else 5.0
    return AnchorResult(azOffset, "magnetic", azDelta)
}

fun anchorFromMagneticRelative(
    absForwardDirs: List<Vec3>,
    gameForwardDirs: List<Vec3>,
    yaw0GameDeg: Double,
    declinationDeg: Double,
    magAccuracy: Double,
): AnchorResult {
    val relGameDirs = gameForwardDirs.map { rotateAroundZCwVec(it, -yaw0GameDeg) }
    return anchorFromMagnetic(absForwardDirs, relGameDirs, declinationDeg, magAccuracy)
}

fun anchorFromSunClick(
    sunPos: HorizontalPos,
    clickedRelAzDeg: Double,
    clickedRelElDeg: Double,
): AnchorResult {
    val azOffset = wrapDeg360(sunPos.azimuthDeg - clickedRelAzDeg)
    val elError = clickedRelElDeg - sunPos.altitudeDeg
    return AnchorResult(
        azOffsetDeg = azOffset,
        source = "sun",
        azDeltaDeg = 0.5,
        elErrorDeg = elError,
        elWarning = kotlin.math.abs(elError) > 1.5,
    )
}

fun anchorManual(azOffsetDeg: Double): AnchorResult =
    AnchorResult(wrapDeg360(azOffsetDeg), "manual", 3.0)
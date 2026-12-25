package com.luopan.sky.capture

import com.luopan.sky.engine.SightingPoint
import com.luopan.sky.engine.circularMeanAzDeg
import com.luopan.sky.project.OverhangRecord

enum class CaptureMeasureMode {
    SIGHT_OR_OPEN,
    PHOTO_OUTDOOR,
}

enum class OverhangPreset(val label: String, val record: OverhangRecord?) {
    NONE("无", null),
    SHALLOW("浅 0.8m", OverhangRecord(0.8, 1.4)),
    MEDIUM("中 1.5m", OverhangRecord(1.5, 1.4)),
    DEEP("深 2.2m", OverhangRecord(2.2, 1.4)),
}

data class CaptureSessionState(
    val mode: CaptureMeasureMode = CaptureMeasureMode.SIGHT_OR_OPEN,
    val hasClearFrontBase: Boolean = false,
    val clearFrontAzDeg: Double? = null,
    val sightingPoints: List<SightingPoint> = emptyList(),
    val overhangPreset: OverhangPreset = OverhangPreset.NONE,
    val photoCount: Int = 0,
    val computing: Boolean = false,
    val magAnomalySeen: Boolean = false,
) {
    val blockPoints: List<SightingPoint>
        get() = sightingPoints.filter { it.tag == "block" }

    val hasPendingWork: Boolean
        get() = photoCount > 0 || hasClearFrontBase || sightingPoints.isNotEmpty()

    val canGenerateSightReport: Boolean
        get() = hasClearFrontBase || blockPoints.isNotEmpty()

    fun primaryActionLabel(): String =
        if (canGenerateSightReport) "生成日照报告" else "前方开阔·出图"

    fun resolvedNormalAzDeg(liveAzDeg: Double?, lockedNormalAzDeg: Double? = null): Double = when {
        lockedNormalAzDeg != null -> lockedNormalAzDeg
        clearFrontAzDeg != null -> clearFrontAzDeg
        blockPoints.isNotEmpty() -> circularMeanAzDeg(blockPoints.map { it.trueAzDeg })
        liveAzDeg != null -> liveAzDeg
        else -> 180.0
    }

    fun markOpenFront(azDeg: Double, magAnomaly: Boolean): CaptureSessionState = copy(
        hasClearFrontBase = true,
        clearFrontAzDeg = azDeg,
        magAnomalySeen = magAnomalySeen || magAnomaly,
    )

    fun addBlockPoint(pt: SightingPoint, magAnomaly: Boolean): CaptureSessionState {
        if (blockPoints.size >= 12) return this
        return copy(
            sightingPoints = sightingPoints + pt.copy(tag = "block"),
            magAnomalySeen = magAnomalySeen || magAnomaly,
        )
    }

    fun undoLastPoint(): CaptureSessionState = when {
        sightingPoints.isNotEmpty() -> copy(sightingPoints = sightingPoints.dropLast(1))
        hasClearFrontBase -> copy(hasClearFrontBase = false, clearFrontAzDeg = null)
        else -> this
    }

    fun clearSighting(): CaptureSessionState = copy(
        hasClearFrontBase = false,
        clearFrontAzDeg = null,
        sightingPoints = emptyList(),
    )

    fun withOverhang(preset: OverhangPreset): CaptureSessionState = copy(overhangPreset = preset)
}

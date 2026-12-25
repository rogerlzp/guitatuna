package com.luopan.sky.engine

import java.util.Calendar
import java.util.TimeZone
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

const val GLAZING_NONE = "none"
const val GLAZING_SINGLE_CLEAR = "single_clear"
const val GLAZING_DOUBLE_CLEAR = "double_clear"
const val GLAZING_DOUBLE_LOWE = "double_lowe"
const val GLAZING_TRIPLE_LOWE = "triple_lowe"

val ALL_GLAZING_TYPES = listOf(
    GLAZING_NONE,
    GLAZING_SINGLE_CLEAR,
    GLAZING_DOUBLE_CLEAR,
    GLAZING_DOUBLE_LOWE,
    GLAZING_TRIPLE_LOWE,
)

// —— 玻璃日照分档阈值（经验分档，非文献硬阈值）——
// 说明：以下阈值把「有效直射时长」按 beam 强度 iBeam（晴空大气因子 × 玻璃透过率）与
// 入射切向分量 cosGamma 粗分为 强/中/擦过 三档，仅用于同一天内不同玻璃的相对强弱比较，
// 不构成物理测量结论，也不用于任何合规性判定。数值来源为工程经验标定，后续若引入
// 实测标定数据可整体替换。

/** 强档：beam 强度下限 */
private const val GLAZING_STRONG_BEAM_THRESHOLD = 0.45

/** 强档：入射切向分量下限（等价于入射角约 ≤ 70°） */
private const val GLAZING_STRONG_COS_GAMMA_THRESHOLD = 0.34

/** 中档：beam 强度下限 */
private const val GLAZING_MEDIUM_BEAM_THRESHOLD = 0.20

/** 中档：入射切向分量下限（等价于入射角约 ≤ 78°） */
private const val GLAZING_MEDIUM_COS_GAMMA_THRESHOLD = 0.20

/** 折算「等效强档分钟」时视为满强度（1.0）所需的 beam 强度 */
private const val GLAZING_EQUIV_STRONG_FULL_BEAM = 0.80

fun glazingLabel(type: String): String = when (type) {
    GLAZING_SINGLE_CLEAR -> "单层玻璃"
    GLAZING_DOUBLE_CLEAR -> "双层中空"
    GLAZING_DOUBLE_LOWE -> "双层 Low-E"
    GLAZING_TRIPLE_LOWE -> "三玻两腔"
    else -> "不折算(纯几何)"
}

fun glazingShortLabel(type: String): String = when (type) {
    GLAZING_SINGLE_CLEAR -> "单玻"
    GLAZING_DOUBLE_CLEAR -> "双层中空"
    GLAZING_DOUBLE_LOWE -> "双层Low-E"
    GLAZING_TRIPLE_LOWE -> "三玻两腔"
    else -> ""
}

data class GlazingSpec(
    val type: String,
    val panes: Int,
    val paneThicknessM: Double = 0.005,
    val etaVis: Double = 1.0,
    val etaSol: Double = 1.0,
    val nGlass: Double = 1.52,
)

fun glazingSpecFor(type: String): GlazingSpec = when (type) {
    GLAZING_SINGLE_CLEAR -> GlazingSpec(type, panes = 1, etaVis = 1.0, etaSol = 1.0)
    GLAZING_DOUBLE_CLEAR -> GlazingSpec(type, panes = 2, etaVis = 1.0, etaSol = 1.0)
    GLAZING_DOUBLE_LOWE -> GlazingSpec(type, panes = 2, etaVis = 0.85, etaSol = 0.68)
    GLAZING_TRIPLE_LOWE -> GlazingSpec(type, panes = 3, etaVis = 0.85, etaSol = 0.68)
    else -> GlazingSpec(GLAZING_NONE, panes = 0, etaVis = 1.0, etaSol = 1.0)
}

/**
 * Polarized (separate s/p Stokes incoherent recursion) Fresnel + Beer-Lambert
 * transmittance across M parallel flat glazing panes.
 */
fun fresnelMultiPaneTransmittance(
    gammaDeg: Double,
    spec: GlazingSpec,
    solarBand: Boolean = false,
): Double {
    if (spec.panes <= 0) return 1.0
    if (gammaDeg >= 90.0) return 0.0
    val gammaRad = gammaDeg.coerceIn(0.0, 89.99) * PI / 180.0
    val cosG = cos(gammaRad)
    val sinG = sin(gammaRad)
    val n = spec.nGlass
    val sinGt = sinG / n
    val cosGt = sqrt((1.0 - sinGt * sinGt).coerceAtLeast(1e-12))

    val rsRoot = (cosG - n * cosGt) / (cosG + n * cosGt)
    val rpRoot = (n * cosG - cosGt) / (n * cosG + cosGt)
    val rs = rsRoot * rsRoot
    val rp = rpRoot * rpRoot

    val alpha = if (solarBand) 20.0 else 6.0
    val a = exp(-alpha * spec.paneThicknessM / cosGt)

    val ts = stokesMultiPaneTransmission(rs, a, spec.panes)
    val tp = stokesMultiPaneTransmission(rp, a, spec.panes)
    val eta = if (solarBand) spec.etaSol else spec.etaVis
    return (0.5 * (ts + tp) * eta).coerceIn(0.0, 1.0)
}

private fun stokesMultiPaneTransmission(rInterface: Double, absorptionFactor: Double, panes: Int): Double {
    val ra = rInterface * absorptionFactor
    val t1 = ((1.0 - rInterface) * (1.0 - rInterface) * absorptionFactor) / (1.0 - ra * ra).coerceAtLeast(1e-12)
    val r1 = rInterface + rInterface * absorptionFactor * t1
    var tCur = t1
    var rCur = r1
    for (i in 1 until panes) {
        val denom = (1.0 - rCur * r1).coerceAtLeast(1e-12)
        val tNext = (tCur * t1) / denom
        val rNext = rCur + (tCur * tCur * r1) / denom
        tCur = tNext
        rCur = rNext
    }
    return tCur
}

fun clearSkyAtmosphereFactor(sunElDeg: Double): Double {
    if (sunElDeg <= 0.0) return 0.0
    val el = sunElDeg.coerceIn(0.1, 90.0)
    val elRad = el * PI / 180.0
    val am = 1.0 / (sin(elRad) + 0.50572 * (el + 6.07995).pow(-1.6364))
    val raw = 0.7.pow(am.pow(0.678))
    val ref45 = 0.7.pow(1.412.pow(0.678))
    return (raw / ref45).coerceIn(0.0, 1.05)
}

data class GlazingSunSummary(
    val glazingType: String,
    val geometricMinutes: Double,
    val strongMinutes: Double,
    val mediumMinutes: Double,
    val weakGrazingMinutes: Double,
    val equivalentStrongMinutes: Double,
    val avgTransmittance: Double,
)

fun computeGlazingSunSummary(
    result: WindowDirectSunResult,
    windowNormalAzDeg: Double,
    latDeg: Double,
    lonDeg: Double,
    tzOffsetMinutes: Int,
    localDate: LocalDateYmd,
    glazingType: String,
    sceneType: String = SCENE_INDOOR_WINDOW,
): GlazingSunSummary {
    val totalMin = result.totalMinutes
    if (sceneType == SCENE_OUTDOOR_OPEN || glazingType == GLAZING_NONE || totalMin <= 0.0 || result.intervals.isEmpty()) {
        return GlazingSunSummary(
            glazingType = if (sceneType == SCENE_OUTDOOR_OPEN) GLAZING_NONE else glazingType,
            geometricMinutes = totalMin,
            strongMinutes = totalMin,
            mediumMinutes = 0.0,
            weakGrazingMinutes = 0.0,
            equivalentStrongMinutes = totalMin,
            avgTransmittance = 1.0,
        )
    }

    val spec = glazingSpecFor(glazingType)
    val daySamples = DaySunCache.getDaySamples(latDeg, lonDeg, tzOffsetMinutes, localDate, stepMinutes = 1)
    val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC"))
    cal.set(localDate.y, localDate.m - 1, localDate.d, 0, 0, 0)
    cal.set(Calendar.MILLISECOND, 0)
    val dayStartUtc = cal.timeInMillis - tzOffsetMinutes * 60_000L

    var strong = 0.0
    var medium = 0.0
    var weak = 0.0
    var eqStrong = 0.0
    var sumTau = 0.0
    var sampleCount = 0

    for ((sMs, eMs) in result.intervals) {
        val m0 = ((sMs - dayStartUtc) / 60_000L).toInt().coerceIn(0, daySamples.lastIndex)
        val m1 = (((eMs - dayStartUtc) + 59_999L) / 60_000L).toInt().coerceIn(m0, daySamples.size)
        for (m in m0 until m1) {
            val hp = daySamples[m]
            val thetaDeg = abs(wrapDeg180(hp.azimuthDeg - windowNormalAzDeg))
            val cosGamma = (cos(hp.altitudeDeg * PI / 180.0) * cos(thetaDeg * PI / 180.0)).coerceIn(0.0, 1.0)
            val gammaDeg = acos(cosGamma) * 180.0 / PI
            val tau = fresnelMultiPaneTransmittance(gammaDeg, spec, solarBand = false)
            val iBeam = clearSkyAtmosphereFactor(hp.altitudeDeg) * tau
            when {
                iBeam >= GLAZING_STRONG_BEAM_THRESHOLD && cosGamma >= GLAZING_STRONG_COS_GAMMA_THRESHOLD -> strong += 1.0
                iBeam >= GLAZING_MEDIUM_BEAM_THRESHOLD && cosGamma >= GLAZING_MEDIUM_COS_GAMMA_THRESHOLD -> medium += 1.0
                else -> weak += 1.0
            }
            eqStrong += min(1.0, iBeam / GLAZING_EQUIV_STRONG_FULL_BEAM)
            sumTau += tau
            sampleCount++
        }
    }

    if (sampleCount == 0) {
        return GlazingSunSummary(glazingType, totalMin, 0.0, 0.0, 0.0, 0.0, 1.0)
    }
    val scale = totalMin / sampleCount.toDouble()
    return GlazingSunSummary(
        glazingType = glazingType,
        geometricMinutes = totalMin,
        strongMinutes = strong * scale,
        mediumMinutes = medium * scale,
        weakGrazingMinutes = weak * scale,
        equivalentStrongMinutes = eqStrong * scale,
        avgTransmittance = sumTau / sampleCount.toDouble(),
    )
}

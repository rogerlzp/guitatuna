package com.luopan.sky.engine

import java.util.Calendar
import java.util.TimeZone
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.round
import kotlin.math.tan

data class OverhangSpec(val depthM: Double, val heightAboveM: Double)

const val INDOOR_EFFECTIVE_INCIDENCE_DEG = 75.0
const val INDOOR_MIN_SUN_EL_DEG = 5.0
const val GLASS_SURFACE_INCIDENCE_DEG = 90.0
const val GLASS_MIN_SUN_EL_DEG = 0.0

enum class UnknownMaskPolicy { OPEN, BLOCKED }

data class WindowDirectSunResult(
    val intervals: List<Pair<Long, Long>>,
    val totalMinutes: Double,
)

data class UncertaintyScenario(
    val label: String,
    val dAzDeg: Double,
    val dElDeg: Double,
    val result: WindowDirectSunResult,
)

data class WindowDirectSunUncertaintyResult(
    val nominal: WindowDirectSunResult,
    val minTotalMinutes: Double,
    val maxTotalMinutes: Double,
    val scenarios: List<UncertaintyScenario>,
)

data class SunTrackPoint(
    val minuteOfDay: Int,
    val utcMs: Long,
    val azDeg: Double,
    val elDeg: Double,
    val lit: Boolean,
)

private data class DaySunKey(
    val latRounded5: Int,
    val lonRounded5: Int,
    val tzOffsetMinutes: Int,
    val localDate: LocalDateYmd,
    val stepMinutes: Int,
    val algoVersion: Int,
)

object DaySunCache {
    private const val MAX_ENTRIES = 64

    // 太阳位置算法版本：参与缓存 key。端侧历表（SolarCalc）一旦改动，旧样本必须作废，
    // 否则升级后仍会命中过期缓存。修改太阳算法后请递增此版本号。
    private const val ALGO_VERSION = 1

    // 访问顺序 LRU：race-free 地按「最近最少使用」淘汰，避免旧实现基于插入顺序（firstOrNull）误淘汰热点。
    private val cache = object : LinkedHashMap<DaySunKey, Array<HorizontalPos>>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<DaySunKey, Array<HorizontalPos>>): Boolean =
            size > MAX_ENTRIES
    }
    private val lock = Any()

    fun clear() {
        synchronized(lock) { cache.clear() }
    }

    fun getDaySamples(
        latDeg: Double,
        lonDeg: Double,
        tzOffsetMinutes: Int,
        localDate: LocalDateYmd,
        stepMinutes: Int,
    ): Array<HorizontalPos> = synchronized(lock) {
        val key = DaySunKey(
            latRounded5 = round(latDeg * 1e5).toInt(),
            lonRounded5 = round(lonDeg * 1e5).toInt(),
            tzOffsetMinutes = tzOffsetMinutes,
            localDate = localDate,
            stepMinutes = stepMinutes,
            algoVersion = ALGO_VERSION,
        )
        cache[key]?.let { return it }
        val built = buildDaySamples(latDeg, lonDeg, tzOffsetMinutes, localDate, stepMinutes)
        cache[key] = built
        built
    }

    private fun buildDaySamples(
        latDeg: Double,
        lonDeg: Double,
        tzOffsetMinutes: Int,
        localDate: LocalDateYmd,
        stepMinutes: Int,
    ): Array<HorizontalPos> {
        val startOfDayUtcMs = localDateStartUtcMs(localDate, tzOffsetMinutes)
        val slotCount = (1440 + stepMinutes - 1) / stepMinutes
        return Array(slotCount) { i ->
            val m = i * stepMinutes
            val slotStartMs = startOfDayUtcMs + m * 60_000L
            val slotEndMs = startOfDayUtcMs + kotlin.math.min(1440, m + stepMinutes) * 60_000L
            val sampleMs = (slotStartMs + slotEndMs) / 2
            sunHorizontal(sampleMs, latDeg, lonDeg)
        }
    }
}

private fun horizontalAtMinute(
    samples: Array<HorizontalPos>,
    minuteOfDay: Int,
    stepMinutes: Int,
): HorizontalPos = samples[minuteOfDay / stepMinutes]

fun windowDirectSun(
    mask: HorizonMask,
    windowNormalAzDeg: Double,
    latDeg: Double,
    lonDeg: Double,
    tzOffsetMinutes: Int,
    localDate: LocalDateYmd,
    stepMinutes: Int = 1,
    overhang: OverhangSpec? = null,
    unknownMaskPolicy: UnknownMaskPolicy = UnknownMaskPolicy.BLOCKED,
    upperMask: HorizonMask? = null,
    maxIncidenceDeg: Double = GLASS_SURFACE_INCIDENCE_DEG,
    minSunElDeg: Double = GLASS_MIN_SUN_EL_DEG,
): WindowDirectSunResult {
    val startOfDayUtcMs = localDateStartUtcMs(localDate, tzOffsetMinutes)
    val daySamples = DaySunCache.getDaySamples(latDeg, lonDeg, tzOffsetMinutes, localDate, stepMinutes)
    val overhangLimitRad = if (overhang != null && overhang.depthM > 0.0) {
        atan(overhang.heightAboveM / overhang.depthM)
    } else {
        null
    }
    val intervals = mutableListOf<Pair<Long, Long>>()
    var totalMinutes = 0.0
    var m = 0
    while (m < 1440) {
        val slotStartMs = startOfDayUtcMs + m * 60_000L
        val slotEndMs = startOfDayUtcMs + kotlin.math.min(1440, m + stepMinutes) * 60_000L
        val hp = horizontalAtMinute(daySamples, m, stepMinutes)
        val lit = isSunLit(
            hp,
            windowNormalAzDeg,
            mask,
            overhangLimitRad,
            unknownMaskPolicy,
            upperMask,
            maxIncidenceDeg,
            minSunElDeg,
        )
        if (lit) {
            val dur = (slotEndMs - slotStartMs) / 60_000.0
            totalMinutes += dur
            if (intervals.isNotEmpty() && intervals.last().second == slotStartMs) {
                val last = intervals.removeAt(intervals.lastIndex)
                intervals.add(last.first to slotEndMs)
            } else {
                intervals.add(slotStartMs to slotEndMs)
            }
        }
        m += stepMinutes
    }
    return WindowDirectSunResult(intervals, totalMinutes)
}

fun windowDirectSunWithUncertainty(
    mask: HorizonMask,
    windowNormalAzDeg: Double,
    latDeg: Double,
    lonDeg: Double,
    tzOffsetMinutes: Int,
    localDate: LocalDateYmd,
    stepMinutes: Int = 1,
    overhang: OverhangSpec? = null,
    unknownMaskPolicy: UnknownMaskPolicy = UnknownMaskPolicy.BLOCKED,
    upperMask: HorizonMask? = null,
    elDeltaDeg: Double,
    azDeltaDeg: Double,
    maxIncidenceDeg: Double = GLASS_SURFACE_INCIDENCE_DEG,
    minSunElDeg: Double = GLASS_MIN_SUN_EL_DEG,
): WindowDirectSunUncertaintyResult {
    val specs = listOf(
        Triple("nominal", 0.0, 0.0),
        Triple("-az,-el", -azDeltaDeg, -elDeltaDeg),
        Triple("+az,-el", azDeltaDeg, -elDeltaDeg),
        Triple("-az,+el", -azDeltaDeg, elDeltaDeg),
        Triple("+az,+el", azDeltaDeg, elDeltaDeg),
    )
    val scenarios = specs.map { (label, dAz, dEl) ->
        val useMask = if (dAz == 0.0 && dEl == 0.0) mask else offsetMask(mask, dAz, dEl)
        val useUpper = if (upperMask == null || (dAz == 0.0 && dEl == 0.0)) {
            upperMask
        } else {
            offsetMask(upperMask, dAz, dEl)
        }
        val shiftedNormal = if (dAz == 0.0) windowNormalAzDeg else wrapDeg360(windowNormalAzDeg + dAz)
        UncertaintyScenario(
            label = label,
            dAzDeg = dAz,
            dElDeg = dEl,
            result = windowDirectSun(
                useMask,
                shiftedNormal,
                latDeg,
                lonDeg,
                tzOffsetMinutes,
                localDate,
                stepMinutes,
                overhang,
                unknownMaskPolicy,
                useUpper,
                maxIncidenceDeg = maxIncidenceDeg,
                minSunElDeg = minSunElDeg,
            ),
        )
    }
    val nominal = scenarios.first().result
    var minTotal = nominal.totalMinutes
    var maxTotal = nominal.totalMinutes
    for (sc in scenarios) {
        minTotal = kotlin.math.min(minTotal, sc.result.totalMinutes)
        maxTotal = kotlin.math.max(maxTotal, sc.result.totalMinutes)
    }
    return WindowDirectSunUncertaintyResult(nominal, minTotal, maxTotal, scenarios)
}

fun computeSunTrack(
    mask: HorizonMask,
    windowNormalAzDeg: Double,
    latDeg: Double,
    lonDeg: Double,
    tzOffsetMinutes: Int,
    localDate: LocalDateYmd,
    stepMinutes: Int = 10,
    overhang: OverhangSpec? = null,
    unknownMaskPolicy: UnknownMaskPolicy = UnknownMaskPolicy.BLOCKED,
    upperMask: HorizonMask? = null,
    maxIncidenceDeg: Double = GLASS_SURFACE_INCIDENCE_DEG,
    minSunElDeg: Double = GLASS_MIN_SUN_EL_DEG,
): List<SunTrackPoint> {
    val startOfDayUtcMs = localDateStartUtcMs(localDate, tzOffsetMinutes)
    val daySamples = DaySunCache.getDaySamples(latDeg, lonDeg, tzOffsetMinutes, localDate, stepMinutes)
    val overhangLimitRad = if (overhang != null && overhang.depthM > 0.0) {
        atan(overhang.heightAboveM / overhang.depthM)
    } else {
        null
    }
    val out = mutableListOf<SunTrackPoint>()
    var m = 0
    while (m < 1440) {
        val sampleMs = startOfDayUtcMs + (m + stepMinutes / 2.0).toLong() * 60_000L
        val hp = horizontalAtMinute(daySamples, m, stepMinutes)
        val lit = isSunLit(
            hp,
            windowNormalAzDeg,
            mask,
            overhangLimitRad,
            unknownMaskPolicy,
            upperMask,
            maxIncidenceDeg,
            minSunElDeg,
        )
        out.add(
            SunTrackPoint(
                minuteOfDay = m,
                utcMs = sampleMs,
                azDeg = hp.azimuthDeg,
                elDeg = hp.altitudeDeg,
                lit = lit,
            ),
        )
        m += stepMinutes
    }
    return out
}

private fun isSunLit(
    hp: HorizontalPos,
    windowNormalAzDeg: Double,
    mask: HorizonMask,
    overhangLimitRad: Double?,
    unknownMaskPolicy: UnknownMaskPolicy,
    upperMask: HorizonMask?,
    maxIncidenceDeg: Double = GLASS_SURFACE_INCIDENCE_DEG,
    minSunElDeg: Double = GLASS_MIN_SUN_EL_DEG,
): Boolean {
    var lit = hp.altitudeDeg > minSunElDeg
    var thetaDeg = 0.0
    if (lit) {
        thetaDeg = wrapDeg180(hp.azimuthDeg - windowNormalAzDeg)
        if (maxIncidenceDeg < 180.0 && abs(thetaDeg) >= maxIncidenceDeg) lit = false
    }
    if (lit) {
        val maskEl = sampleMask(mask, hp.azimuthDeg)
        if (maskEl.isNaN()) {
            if (unknownMaskPolicy == UnknownMaskPolicy.BLOCKED) lit = false
        } else if (!(hp.altitudeDeg > maskEl)) {
            lit = false
        }
    }
    if (lit) {
        // 上界遮挡去重：解析挑檐（overhangLimitRad）与实测上界（upperMask）描述的是同一块上方遮挡。
        // 若在同一方位同时生效会重复计扣、系统性地少算日照。故按方位取其一：
        // 有实测上界时以实测为准，解析挑檐只作为该方位未实测时的兜底。
        val upperEl = if (upperMask != null) sampleMask(upperMask, hp.azimuthDeg) else Double.NaN
        if (!upperEl.isNaN()) {
            if (hp.altitudeDeg >= upperEl) lit = false
        } else if (overhangLimitRad != null) {
            val cosTheta = cos(thetaDeg * PI / 180.0)
            if (cosTheta <= 0.0) {
                lit = false
            } else {
                val profileRad = atan(tan(hp.altitudeDeg * PI / 180.0) / cosTheta)
                if (!(profileRad < overhangLimitRad)) lit = false
            }
        }
    }
    return lit
}

private fun localDateStartUtcMs(localDate: LocalDateYmd, tzOffsetMinutes: Int): Long {
    val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC"))
    cal.set(localDate.y, localDate.m - 1, localDate.d, 0, 0, 0)
    cal.set(Calendar.MILLISECOND, 0)
    return cal.timeInMillis - tzOffsetMinutes * 60_000L
}
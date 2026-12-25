package com.luopan.sky.engine

import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.roundToInt

const val SCENE_INDOOR_WINDOW = "indoor_window"
const val SCENE_INDOOR_BAY = "indoor_bay"
const val SCENE_OUTDOOR_BALCONY = "outdoor_balcony"
const val SCENE_OUTDOOR_OPEN = "outdoor_open"

val ALL_SCENE_TYPES = listOf(
    SCENE_INDOOR_WINDOW,
    SCENE_INDOOR_BAY,
    SCENE_OUTDOOR_BALCONY,
    SCENE_OUTDOOR_OPEN,
)

const val EVAL_WINDOW_PLANE = "window_plane"
const val EVAL_GLASS_SURFACE = "glass_surface"
const val EVAL_CAMERA_STANDPOINT = "camera_standpoint"
const val EVAL_GROUND_360 = "ground_360"

enum class PremiseTier {
    ALL_YEAR_NONE_OR_EXTREME_OBLIQUE,
    NO_WINTER_SUMMER_ONLY,
    SEASONAL_GOOD,
    SUNNY_ALL_YEAR,
}

data class WindowAstronomicalPremise(
    val tier: PremiseTier,
    val directionText: String,
    val windowAzDeg: Double,
    val latDeg: Double,
    val flatWinterMinutes: Int,
    val flatEquinoxMinutes: Int,
    val flatSummerMinutes: Int,
    val flatSummerGlassMinutes: Int,
    val flatSummerIntervalsText: String,
    val headline: String,
    val explanation: String,
    val outdoorImpactHint: String?,
    val collapseSecondaryChartsByDefault: Boolean,
    val sceneType: String = SCENE_INDOOR_WINDOW,
    val sceneLabel: String = sceneTypeLabel(sceneType),
    val flatOpenWinterMinutes: Int = flatWinterMinutes,
    val outdoorSouthMissing: Boolean = false,
)

fun sceneTypeLabel(sceneType: String): String = when (sceneType) {
    SCENE_INDOOR_BAY -> "室内·飘窗/转角"
    SCENE_OUTDOOR_BALCONY -> "室外·阳台"
    SCENE_OUTDOOR_OPEN -> "室外·露台/院子"
    else -> "室内·普通窗"
}

fun sceneShortPrefix(sceneType: String): String = when (sceneType) {
    SCENE_INDOOR_BAY -> "飘窗"
    SCENE_OUTDOOR_BALCONY -> "阳台"
    SCENE_OUTDOOR_OPEN -> "室外"
    else -> "室内"
}

fun defaultSceneForRoom(roomLabel: String): String = when {
    roomLabel.contains("露台") || roomLabel.contains("院子") -> SCENE_OUTDOOR_OPEN
    roomLabel.contains("飘窗") -> SCENE_INDOOR_BAY
    else -> SCENE_INDOOR_WINDOW
}

fun defaultEvalRefPlane(sceneType: String, glassSurfaceOverride: Boolean = false): String = when (sceneType) {
    SCENE_OUTDOOR_OPEN -> EVAL_GROUND_360
    SCENE_OUTDOOR_BALCONY -> EVAL_GLASS_SURFACE
    else -> if (glassSurfaceOverride) EVAL_GLASS_SURFACE else EVAL_WINDOW_PLANE
}

fun sceneCutoffs(
    sceneType: String,
    glassSurfaceOverride: Boolean = false,
): Pair<Double, Double> = when (sceneType) {
    SCENE_OUTDOOR_OPEN -> 180.0 to 0.0
    SCENE_OUTDOOR_BALCONY -> GLASS_SURFACE_INCIDENCE_DEG to GLASS_MIN_SUN_EL_DEG
    SCENE_INDOOR_BAY -> if (glassSurfaceOverride) 105.0 to 0.0 else 95.0 to 3.0
    else -> if (glassSurfaceOverride) {
        GLASS_SURFACE_INCIDENCE_DEG to GLASS_MIN_SUN_EL_DEG
    } else {
        INDOOR_EFFECTIVE_INCIDENCE_DEG to INDOOR_MIN_SUN_EL_DEG
    }
}

/**
 * 室外全天球评估：判定「南向主太阳方向是否已实测覆盖」所需的最少有效采样列数。
 * 采样范围为主太阳方位 ±45°、步长 5°（共 19 个候选点）。
 */
private const val OUTDOOR_SOUTH_MIN_COVERED_SAMPLES = 6

fun isOutdoorSouthCoverageMissing(
    sceneType: String,
    latDeg: Double,
    skylineCols: DoubleArray,
    colStates: ByteArray,
    anchorAzOffsetDeg: Double,
    config: PanoConfig,
): Boolean {
    if (sceneType != SCENE_OUTDOOR_OPEN || skylineCols.isEmpty()) return false
    val mainSolarAz = if (latDeg >= 0.0) 180.0 else 0.0
    var coveredCount = 0
    val azSpan = config.azMaxDeg - config.azMinDeg
    if (azSpan <= 0.0) return true
    for (offset in -45..45 step 5) {
        val az = wrapDeg360(mainSolarAz + offset.toDouble())
        val relAz = wrapDeg180(az - anchorAzOffsetDeg)
        if (relAz < config.azMinDeg || relAz > config.azMaxDeg) continue
        val t = (relAz - config.azMinDeg) / azSpan
        val col = (t * skylineCols.size).toInt().coerceIn(0, skylineCols.size - 1)
        if (!skylineCols[col].isNaN()) {
            val state = if (col < colStates.size) colStates[col] else COL_STATE_MEASURED_BLOCK
            if (state == COL_STATE_OPEN_CLEAR ||
                state == COL_STATE_MEASURED_BLOCK ||
                state == COL_STATE_MEASURED_TREE
            ) {
                coveredCount++
            }
        }
    }
    return coveredCount < OUTDOOR_SOUTH_MIN_COVERED_SAMPLES
}

/**
 * Precise 16-sector bearing label:
 * ±7.5° around 0/90/180/270 -> 正北/正东/正南/正西
 * ±7.5° around 45/135/225/315 -> 东北/东南/西南/西北
 * In between -> 主方位偏次方位 N° (e.g. 340° -> 北偏西 20°).
 */
fun formatPreciseDirectionText(azDeg: Double): String {
    val d = wrapDeg360(azDeg)
    return when {
        d <= 7.5 || d >= 352.5 -> "正北"
        d < 37.5 -> "北偏东 ${d.roundToInt()}°"
        d <= 52.5 -> "东北"
        d < 82.5 -> "东偏北 ${(90.0 - d).roundToInt()}°"
        d <= 97.5 -> "正东"
        d < 127.5 -> "东偏南 ${(d - 90.0).roundToInt()}°"
        d <= 142.5 -> "东南"
        d < 172.5 -> "南偏东 ${(180.0 - d).roundToInt()}°"
        d <= 187.5 -> "正南"
        d < 217.5 -> "南偏西 ${(d - 180.0).roundToInt()}°"
        d <= 232.5 -> "西南"
        d < 262.5 -> "西偏南 ${(270.0 - d).roundToInt()}°"
        d <= 277.5 -> "正西"
        d < 307.5 -> "西偏北 ${(d - 270.0).roundToInt()}°"
        d <= 322.5 -> "西北"
        else -> "北偏西 ${(360.0 - d).roundToInt()}°"
    }
}

fun formatIntervalSegments(intervals: List<Pair<Long, Long>>, tzOffsetMinutes: Int): String {
    if (intervals.isEmpty()) return "无直射"
    return intervals.joinToString("、") { (startMs, endMs) ->
        "${formatPremiseHm(startMs, tzOffsetMinutes)}–${formatPremiseHm(endMs, tzOffsetMinutes)}"
    }
}

private fun formatPremiseHm(utcMs: Long, tzOffsetMinutes: Int): String {
    val localMs = utcMs + tzOffsetMinutes * 60_000L
    val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC"))
    cal.timeInMillis = localMs
    return String.format(
        Locale.US,
        "%02d:%02d",
        cal.get(Calendar.HOUR_OF_DAY),
        cal.get(Calendar.MINUTE),
    )
}

fun evaluateWindowAstronomicalPremise(
    latDeg: Double,
    lonDeg: Double,
    tzOffsetMinutes: Int,
    windowNormalAzDeg: Double,
    year: Int = 2026,
    maxIncidenceDeg: Double? = null,
    minSunElDeg: Double? = null,
    actualWinterMinutes: Int? = null,
    actualSummerMinutes: Int? = null,
    sceneType: String = SCENE_INDOOR_WINDOW,
    glassSurfaceOverride: Boolean = false,
    outdoorSouthMissing: Boolean = false,
): WindowAstronomicalPremise {
    val (sceneInc, sceneEl) = sceneCutoffs(sceneType, glassSurfaceOverride)
    val effMaxIncidence = maxIncidenceDeg ?: sceneInc
    val effMinEl = minSunElDeg ?: sceneEl

    val flatMask = createEmptyMask(0.0)
    val dates = defaultKeyDates(year, tzOffsetMinutes)
    val equinoxDate = LocalDateYmd(year, 3, 20)

    val flatWinter = windowDirectSun(
        mask = flatMask,
        windowNormalAzDeg = windowNormalAzDeg,
        latDeg = latDeg,
        lonDeg = lonDeg,
        tzOffsetMinutes = tzOffsetMinutes,
        localDate = dates.first,
        stepMinutes = 2,
        overhang = null,
        unknownMaskPolicy = UnknownMaskPolicy.OPEN,
        upperMask = null,
        maxIncidenceDeg = effMaxIncidence,
        minSunElDeg = effMinEl,
    )
    val flatEquinox = windowDirectSun(
        mask = flatMask,
        windowNormalAzDeg = windowNormalAzDeg,
        latDeg = latDeg,
        lonDeg = lonDeg,
        tzOffsetMinutes = tzOffsetMinutes,
        localDate = equinoxDate,
        stepMinutes = 2,
        overhang = null,
        unknownMaskPolicy = UnknownMaskPolicy.OPEN,
        upperMask = null,
        maxIncidenceDeg = effMaxIncidence,
        minSunElDeg = effMinEl,
    )
    val flatSummer = windowDirectSun(
        mask = flatMask,
        windowNormalAzDeg = windowNormalAzDeg,
        latDeg = latDeg,
        lonDeg = lonDeg,
        tzOffsetMinutes = tzOffsetMinutes,
        localDate = dates.third,
        stepMinutes = 2,
        overhang = null,
        unknownMaskPolicy = UnknownMaskPolicy.OPEN,
        upperMask = null,
        maxIncidenceDeg = effMaxIncidence,
        minSunElDeg = effMinEl,
    )

    val flatWMin = flatWinter.totalMinutes.roundToInt()
    val flatEMin = flatEquinox.totalMinutes.roundToInt()
    val flatSMin = flatSummer.totalMinutes.roundToInt()

    val flatOpenWinterMin = if (effMaxIncidence >= 180.0 && effMinEl <= 0.0) {
        flatWMin
    } else {
        windowDirectSun(
            mask = flatMask,
            windowNormalAzDeg = windowNormalAzDeg,
            latDeg = latDeg,
            lonDeg = lonDeg,
            tzOffsetMinutes = tzOffsetMinutes,
            localDate = dates.first,
            stepMinutes = 2,
            overhang = null,
            unknownMaskPolicy = UnknownMaskPolicy.OPEN,
            upperMask = null,
            maxIncidenceDeg = 180.0,
            minSunElDeg = 0.0,
        ).totalMinutes.roundToInt()
    }

    val flatSummerGlassMin = if (flatWMin == 0 && flatSMin < 30 && sceneType != SCENE_OUTDOOR_OPEN) {
        windowDirectSun(
            mask = flatMask,
            windowNormalAzDeg = windowNormalAzDeg,
            latDeg = latDeg,
            lonDeg = lonDeg,
            tzOffsetMinutes = tzOffsetMinutes,
            localDate = dates.third,
            stepMinutes = 2,
            overhang = null,
            unknownMaskPolicy = UnknownMaskPolicy.OPEN,
            upperMask = null,
            maxIncidenceDeg = GLASS_SURFACE_INCIDENCE_DEG,
            minSunElDeg = GLASS_MIN_SUN_EL_DEG,
        ).totalMinutes.roundToInt()
    } else {
        flatSMin
    }

    val azNorm = wrapDeg360(windowNormalAzDeg)
    val azInt = azNorm.roundToInt()
    val dirText = formatPreciseDirectionText(azNorm)
    val latStr = String.format(Locale.US, "%.1f°%s", abs(latDeg), if (latDeg >= 0.0) "N" else "S")
    val summerSegText = formatIntervalSegments(flatSummer.intervals, tzOffsetMinutes)
    val labelText = sceneTypeLabel(sceneType)

    val tier = if (sceneType == SCENE_OUTDOOR_OPEN) {
        if (flatWMin >= 180) PremiseTier.SUNNY_ALL_YEAR else PremiseTier.SEASONAL_GOOD
    } else {
        when {
            flatWMin == 0 && flatEMin == 0 && flatSMin < 30 ->
                PremiseTier.ALL_YEAR_NONE_OR_EXTREME_OBLIQUE
            flatWMin == 0 ->
                PremiseTier.NO_WINTER_SUMMER_ONLY
            flatWMin < 180 ->
                PremiseTier.SEASONAL_GOOD
            else ->
                PremiseTier.SUNNY_ALL_YEAR
        }
    }

    val (headline, explanation) = if (sceneType == SCENE_OUTDOOR_OPEN) {
        val hoursStr = String.format(Locale.US, "%.1f", flatWMin / 60.0)
        "室外全开放场景：无墙体遮挡，冬至理论全天可达 $hoursStr 小时" to
            "当前按「$labelText（360°全天球）」评估（纬度 $latStr），手机拍摄方向（$dirText $azInt°）仅代表取景中心、背后没有挡光的墙体；夏至开阔全天可达 $flatSMin 分钟。"
    } else {
        when (tier) {
            PremiseTier.ALL_YEAR_NONE_OR_EXTREME_OBLIQUE -> {
                val grazingNote = if (flatSummerGlassMin > flatSMin + 20) {
                    "；夏至早晚太阳虽有约 $flatSummerGlassMin 分钟极斜擦过外墙玻璃（＞75° 侧角），但很难真正射入室内"
                } else {
                    ""
                }
                "因当前纬度与朝向，室内全年基本无有效阳光直射" to
                    "按「$labelText」口径（纬度 $latStr · 朝向 $dirText $azInt°），秋分至春分太阳全程位于窗后方（冬至、春分均 0 分钟）；夏至室内有效直射不足 30 分钟$grazingNote。"
            }
            PremiseTier.NO_WINTER_SUMMER_ONLY -> {
                val summerNote = if (flatSMin > 0) {
                    "仅夏至前后开阔时可有约 $flatSMin 分钟斜射（$summerSegText）"
                } else {
                    "仅春秋分正前或斜侧有短时低角光"
                }
                "受纬度与朝向限制，冬至无直射（仅夏半年斜射入户）" to
                    "按「$labelText」口径（纬度 $latStr · 朝向 $dirText $azInt°），冬至太阳轨迹位于窗后方，即使窗外全空也 0 分钟；$summerNote。"
            }
            PremiseTier.SEASONAL_GOOD -> {
                "方向与纬度可获冬至光照（$labelText 上限约 $flatWMin 分钟）" to
                    "按「$labelText」口径（纬度 $latStr · 朝向 $dirText $azInt°），冬至几何条件具备日照，实际时长主要取决于下方窗外楼栋与树木遮挡。"
            }
            PremiseTier.SUNNY_ALL_YEAR -> {
                val hoursStr = String.format(Locale.US, "%.1f", flatWMin / 60.0)
                "朝向条件理想，$labelText 冬至开阔上限可达 $hoursStr 小时" to
                    "按「$labelText」口径（纬度 $latStr · 朝向 $dirText $azInt°），冬至几何光照充足，具体入户时长取决于窗外楼栋与树木遮挡程度。"
            }
        }
    }

    val outdoorHint = if (sceneType == SCENE_OUTDOOR_OPEN && outdoorSouthMissing) {
        "当前仅测得偏北视野，南侧主太阳方向尚未实测；请面向南侧补测南向楼栋以获取准确遮挡评估（系统不脑补未测方向）。"
    } else if (actualWinterMinutes != null && actualSummerMinutes != null) {
        when {
            flatWMin == 0 && flatSMin == 0 ->
                "当前即使窗外完全无遮挡，室内也全年晒不到太阳。"
            flatWMin == 0 -> {
                val blocked = (flatSMin - actualSummerMinutes).coerceAtLeast(0)
                when {
                    actualSummerMinutes == 0 && flatSMin > 0 ->
                        "叠加窗外实测遮挡后，原本夏至可晒的约 $flatSMin 分钟也已被完全挡住。"
                    blocked >= 15 ->
                        "叠加窗外实测遮挡后，夏至可晒时长由开阔 $flatSMin 分钟减至约 $actualSummerMinutes 分钟（被挡约 $blocked 分钟）。"
                    else ->
                        "窗外对夏至时段遮挡较轻（实测有效直射约 $actualSummerMinutes 分钟）。"
                }
            }
            else -> {
                val blocked = (flatWMin - actualWinterMinutes).coerceAtLeast(0)
                when {
                    actualWinterMinutes == 0 ->
                        "受窗外建筑或上方挑檐遮挡，冬至直射由开阔理论 $flatWMin 分钟降至 0 分钟。"
                    blocked >= 20 ->
                        "窗外实测遮挡约挡住冬至 $blocked 分钟直射（剩余约 $actualWinterMinutes 分钟）。"
                    else ->
                        "窗外对冬至主采光时段遮挡较小（实测可晒约 $actualWinterMinutes 分钟）。"
                }
            }
        }
    } else {
        null
    }

    return WindowAstronomicalPremise(
        tier = tier,
        directionText = dirText,
        windowAzDeg = azNorm,
        latDeg = latDeg,
        flatWinterMinutes = flatWMin,
        flatEquinoxMinutes = flatEMin,
        flatSummerMinutes = flatSMin,
        flatSummerGlassMinutes = flatSummerGlassMin,
        flatSummerIntervalsText = summerSegText,
        headline = headline,
        explanation = explanation,
        outdoorImpactHint = outdoorHint,
        collapseSecondaryChartsByDefault = (sceneType != SCENE_OUTDOOR_OPEN && tier == PremiseTier.ALL_YEAR_NONE_OR_EXTREME_OBLIQUE),
        sceneType = sceneType,
        sceneLabel = labelText,
        flatOpenWinterMinutes = flatOpenWinterMin,
        outdoorSouthMissing = outdoorSouthMissing,
    )
}

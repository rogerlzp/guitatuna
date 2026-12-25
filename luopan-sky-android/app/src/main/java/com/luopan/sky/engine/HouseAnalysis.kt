package com.luopan.sky.engine

import com.luopan.sky.project.SkyCaptureProject
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.roundToInt

const val SKY_ESTIMATE_DISCLAIMER =
    "估算结果，非 GB 50180 日照分析，不构成规划、交易或法律依据。"

data class WindowSummaryItem(
    val projectId: String,
    val roomLabel: String,
    val windowAzDeg: Double,
    val directionText: String,
    val anchorSource: String,
    val winterMinutes: Int,
    val winterIntervalText: String,
    val coldMinutes: Int,
    val summerMinutes: Int,
    val hasTrees: Boolean,
    val hasOverhead: Boolean,
    val mainBlockerText: String,
    val sceneType: String = SCENE_INDOOR_WINDOW,
    val sceneLabel: String = sceneTypeLabel(sceneType),
    val glazingType: String = GLAZING_NONE,
    val glazingShortLabel: String = glazingShortLabel(glazingType),
    val windowAreaM2: Double? = null,
)

data class MagneticDriftHint(
    val targetProjectId: String,
    val targetRoomLabel: String,
    val referenceRoomLabel: String,
    val measuredDiffDeg: Double,
    val expectedWallAngleDeg: Double,
    val suggestedDeltaDeg: Double,
    val reason: String,
)

data class HouseComparisonSummary(
    val houseId: String,
    val houseName: String,
    val windowCount: Int,
    val headline: String,
    val brightestWindow: WindowSummaryItem?,
    val darkestWindow: WindowSummaryItem?,
    val windows: List<WindowSummaryItem>,
    val driftHints: List<MagneticDriftHint>,
    val brokerQuestions: List<String>,
    val disclaimer: String = SKY_ESTIMATE_DISCLAIMER,
)

fun cardinalDirectionText(azDeg: Double): String = formatPreciseDirectionText(azDeg)

// —— 跨窗磁偏差提示阈值（仅用于给「可核对」的提示，不作诊断结论）——
// 这些阈值来自工程经验：小于下限视为正常测角误差，落在区间内才提示「可能」存在偏差，
// 超过上限则更可能是选错参照或朝向本身不同，不再提示。
/** 已标记磁异常窗的最小偏差（度） */
private const val DRIFT_MIN_ERR_WHEN_ANOMALY_DEG = 7.0

/** 未标记磁异常窗的最小偏差（度） */
private const val DRIFT_MIN_ERR_DEG = 10.0

/** 提示上限（度）：超过则视为非磁偏差所致 */
private const val DRIFT_MAX_ERR_DEG = 28.0

fun detectCrossWindowMagneticDrift(projects: List<SkyCaptureProject>): List<MagneticDriftHint> {
    val indoorPool = projects.filter { it.sceneType != SCENE_OUTDOOR_OPEN }
    if (indoorPool.size < 2) return emptyList()
    val cleanPool = indoorPool.filter { !it.magAnomalyFlag }.ifEmpty { indoorPool }
    val ref = cleanPool.firstOrNull { it.anchor.source == "sun" }
        ?: cleanPool.minByOrNull { it.anchor.azDeltaDeg }
        ?: return emptyList()
    val refLabel = ref.roomLabel.ifBlank { "参照窗" }
    val candidates = doubleArrayOf(0.0, 90.0, 180.0)
    val hints = mutableListOf<MagneticDriftHint>()

    for (target in indoorPool) {
        if (target.id == ref.id) continue
        if (target.anchor.source == "sun") continue
        val signedDiff = wrapDeg180(target.windowNormalAzDeg - ref.windowNormalAzDeg)
        val absDiff = abs(signedDiff)
        val expected = candidates.minByOrNull { abs(absDiff - it) } ?: continue
        val err = abs(absDiff - expected)
        val minErr = if (target.magAnomalyFlag) DRIFT_MIN_ERR_WHEN_ANOMALY_DEG else DRIFT_MIN_ERR_DEG
        if (err !in minErr..DRIFT_MAX_ERR_DEG) continue

        val snappedAbs = when (expected) {
            0.0 -> ref.windowNormalAzDeg
            180.0 -> wrapDeg360(ref.windowNormalAzDeg + 180.0)
            else -> {
                val sign = if (signedDiff >= 0.0) 1.0 else -1.0
                wrapDeg360(ref.windowNormalAzDeg + sign * 90.0)
            }
        }
        val suggestedDelta = wrapDeg180(snappedAbs - target.windowNormalAzDeg)
        val targetLabel = target.roomLabel.ifBlank { "另一扇窗" }
        val reason = "「$targetLabel」相对「$refLabel」实测夹角 ${absDiff.roundToInt()}°，与标准墙体关系（${expected.roundToInt()}°）相差约 ${err.roundToInt()}°；" +
            "可能来自窗边钢筋磁干扰或测角误差。此处仅为提示，是否一键对齐请自行比较两窗实拍后再决定。"
        hints.add(
            MagneticDriftHint(
                targetProjectId = target.id,
                targetRoomLabel = targetLabel,
                referenceRoomLabel = refLabel,
                measuredDiffDeg = absDiff,
                expectedWallAngleDeg = expected,
                suggestedDeltaDeg = suggestedDelta,
                reason = reason,
            ),
        )
    }
    return hints
}

fun buildHouseComparisonSummary(
    houseId: String,
    houseName: String,
    projects: List<SkyCaptureProject>,
    config: PanoConfig = PanoConfig(),
    year: Int = 2026,
): HouseComparisonSummary {
    val windows = projects.mapIndexed { idx, p ->
        val pCfg = if (config == PanoConfig()) p.toPanoConfig() else config
        val mask = skylineColsToHorizonMask(fillUnmeasuredSkylineEdges(p.skylineCols), pCfg, p.anchor.azOffsetDeg)
        val upperMask = if (p.sceneType == SCENE_OUTDOOR_OPEN) {
            null
        } else {
            skylineColsToHorizonMask(p.upperCols, pCfg, p.anchor.azOffsetDeg)
        }
        val dates = defaultKeyDates(year, p.tzOffsetMinutes)
        val oh = if (p.sceneType == SCENE_OUTDOOR_OPEN) null else p.overhang?.let { OverhangSpec(it.depthM, it.heightAboveM) }
        val (maxInc, minEl) = sceneCutoffs(p.sceneType)

        val winter = windowDirectSunWithUncertainty(
            mask = mask,
            windowNormalAzDeg = p.windowNormalAzDeg,
            latDeg = p.latDeg,
            lonDeg = p.lonDeg,
            tzOffsetMinutes = p.tzOffsetMinutes,
            localDate = dates.first,
            stepMinutes = 1,
            overhang = oh,
            unknownMaskPolicy = UnknownMaskPolicy.BLOCKED,
            upperMask = upperMask,
            elDeltaDeg = 1.0,
            azDeltaDeg = p.anchor.azDeltaDeg,
            maxIncidenceDeg = maxInc,
            minSunElDeg = minEl,
        )
        val cold = windowDirectSunWithUncertainty(
            mask = mask,
            windowNormalAzDeg = p.windowNormalAzDeg,
            latDeg = p.latDeg,
            lonDeg = p.lonDeg,
            tzOffsetMinutes = p.tzOffsetMinutes,
            localDate = dates.second,
            stepMinutes = 1,
            overhang = oh,
            unknownMaskPolicy = UnknownMaskPolicy.BLOCKED,
            upperMask = upperMask,
            elDeltaDeg = 1.0,
            azDeltaDeg = p.anchor.azDeltaDeg,
            maxIncidenceDeg = maxInc,
            minSunElDeg = minEl,
        )
        val summer = windowDirectSunWithUncertainty(
            mask = mask,
            windowNormalAzDeg = p.windowNormalAzDeg,
            latDeg = p.latDeg,
            lonDeg = p.lonDeg,
            tzOffsetMinutes = p.tzOffsetMinutes,
            localDate = dates.third,
            stepMinutes = 1,
            overhang = oh,
            unknownMaskPolicy = UnknownMaskPolicy.BLOCKED,
            upperMask = upperMask,
            elDeltaDeg = 1.0,
            azDeltaDeg = p.anchor.azDeltaDeg,
            maxIncidenceDeg = maxInc,
            minSunElDeg = minEl,
        )

        val winterMins = winter.nominal.totalMinutes.roundToInt()
        val coldMins = cold.nominal.totalMinutes.roundToInt()
        val summerMins = summer.nominal.totalMinutes.roundToInt()
        val winterIntervalText = formatHouseInterval(winter.nominal.intervals, p.tzOffsetMinutes)
        val dirText = cardinalDirectionText(p.windowNormalAzDeg)
        val hasTrees = p.skylineTrees.any { it }
        val hasOverhead = p.sceneType != SCENE_OUTDOOR_OPEN && p.upperCols.any { !it.isNaN() && it < pCfg.elMaxDeg - 2.0 }
        val mainBlocker = if (p.sceneType == SCENE_OUTDOOR_OPEN &&
            isOutdoorSouthCoverageMissing(p.sceneType, p.latDeg, p.skylineCols, p.colStates, p.anchor.azOffsetDeg, pCfg)
        ) {
            "室外南向主轨迹尚未补测，暂仅反映北侧视野"
        } else {
            inferMainBlocker(
                p = p,
                config = pCfg,
                dirText = dirText,
                winterMins = winterMins,
                hasTrees = hasTrees,
                hasOverhead = hasOverhead,
            )
        }

        WindowSummaryItem(
            projectId = p.id,
            roomLabel = p.roomLabel.ifBlank { "窗户 ${idx + 1}" },
            windowAzDeg = wrapDeg360(p.windowNormalAzDeg),
            directionText = dirText,
            anchorSource = p.anchor.source,
            winterMinutes = winterMins,
            winterIntervalText = winterIntervalText,
            coldMinutes = coldMins,
            summerMinutes = summerMins,
            hasTrees = hasTrees,
            hasOverhead = hasOverhead,
            mainBlockerText = mainBlocker,
            sceneType = p.sceneType,
            sceneLabel = sceneTypeLabel(p.sceneType),
            glazingType = if (p.sceneType == SCENE_OUTDOOR_OPEN) GLAZING_NONE else p.glazingType,
            glazingShortLabel = if (p.sceneType == SCENE_OUTDOOR_OPEN) "" else glazingShortLabel(p.glazingType),
            windowAreaM2 = if (p.sceneType == SCENE_OUTDOOR_OPEN) null else p.windowOverview?.estimatedWindowAreaM2,
        )
    }

    val brightest = windows.maxByOrNull { it.winterMinutes }
    val darkest = windows.minByOrNull { it.winterMinutes }
    val driftHints = detectCrossWindowMagneticDrift(projects)

    val headline = when {
        windows.isEmpty() -> "这套房还没有测量窗户，先去拍一扇窗吧"
        windows.size == 1 -> {
            val w = windows.first()
            "已测「${w.roomLabel}」（${w.directionText}）：冬至直射约 ${formatMinutesBrief(w.winterMinutes)}（${w.winterIntervalText}）"
        }
        else -> {
            val litRooms = windows.filter { it.winterMinutes >= 60 }.joinToString("、") { it.roomLabel }
            val darkRooms = windows.filter { it.winterMinutes < 15 }.joinToString("、") { it.roomLabel }
            when {
                litRooms.isNotEmpty() && darkRooms.isNotEmpty() ->
                    "共测 ${windows.size} 扇窗：$litRooms 冬至日照较明确，$darkRooms 基本无冬至直射"
                litRooms.isNotEmpty() ->
                    "共测 ${windows.size} 扇窗：$litRooms 冬至日照较好，最亮为「${brightest?.roomLabel ?: ""}」"
                else ->
                    "共测 ${windows.size} 扇窗：冬季直射整体偏短，最亮为「${brightest?.roomLabel ?: ""}」"
            }
        }
    }

    val questions = buildBrokerQuestions(windows, projects)
    return HouseComparisonSummary(
        houseId = houseId,
        houseName = houseName.ifBlank { "当前房源" },
        windowCount = windows.size,
        headline = headline,
        brightestWindow = brightest,
        darkestWindow = darkest,
        windows = windows,
        driftHints = driftHints,
        brokerQuestions = questions,
        disclaimer = SKY_ESTIMATE_DISCLAIMER,
    )
}

fun buildDesensitizedHouseAiJson(
    summary: HouseComparisonSummary,
    cityLabel: String,
    floor: Int,
): String {
    val sb = StringBuilder()
    sb.append("{\n")
    sb.append("  \"houseLabel\": \"套房档案\",\n")
    sb.append("  \"city\": \"").append(jsonEscape(cityLabel.ifBlank { "未填写城市" })).append("\",\n")
    sb.append("  \"floor\": ").append(floor).append(",\n")
    sb.append("  \"windowCount\": ").append(summary.windowCount).append(",\n")
    sb.append("  \"headline\": \"").append(jsonEscape(summary.headline)).append("\",\n")
    sb.append("  \"windows\": [\n")
    summary.windows.forEachIndexed { i, w ->
        sb.append("    {\n")
        sb.append("      \"roomLabel\": \"").append(jsonEscape(w.roomLabel)).append("\",\n")
        sb.append("      \"sceneType\": \"").append(jsonEscape(w.sceneType)).append("\",\n")
        sb.append("      \"direction\": \"").append(jsonEscape(w.directionText)).append("\",\n")
        sb.append("      \"winterMinutes\": ").append(w.winterMinutes).append(",\n")
        sb.append("      \"winterInterval\": \"").append(jsonEscape(w.winterIntervalText)).append("\",\n")
        sb.append("      \"coldMinutes\": ").append(w.coldMinutes).append(",\n")
        sb.append("      \"summerMinutes\": ").append(w.summerMinutes).append(",\n")
        if (w.glazingType != GLAZING_NONE) {
            sb.append("      \"glazingType\": \"").append(jsonEscape(w.glazingType)).append("\",\n")
        }
        if (w.windowAreaM2 != null) {
            sb.append("      \"windowAreaM2\": ").append(String.format(Locale.US, "%.1f", w.windowAreaM2)).append(",\n")
        }
        sb.append("      \"mainBlocker\": \"").append(jsonEscape(w.mainBlockerText)).append("\"\n")
        sb.append("    }").append(if (i + 1 < summary.windows.size) "," else "").append("\n")
    }
    sb.append("  ],\n")
    sb.append("  \"brokerQuestions\": [")
    summary.brokerQuestions.forEachIndexed { i, q ->
        if (i > 0) sb.append(", ")
        sb.append("\"").append(jsonEscape(q)).append("\"")
    }
    sb.append("],\n")
    sb.append("  \"disclaimer\": \"").append(jsonEscape(summary.disclaimer)).append("\"\n")
    sb.append("}")
    return sb.toString()
}

private fun formatMinutesBrief(minutes: Int): String = when {
    minutes <= 0 -> "0 分钟"
    minutes >= 60 -> String.format(Locale.US, "%.1f 小时", minutes / 60.0)
    else -> "$minutes 分钟"
}

private fun formatHouseInterval(intervals: List<Pair<Long, Long>>, tzOffsetMinutes: Int): String =
    formatIntervalSegments(intervals, tzOffsetMinutes)

private fun formatUtcOffsetHm(utcMs: Long, tzOffsetMinutes: Int): String {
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

private fun inferMainBlocker(
    p: SkyCaptureProject,
    config: PanoConfig,
    dirText: String,
    winterMins: Int,
    hasTrees: Boolean,
    hasOverhead: Boolean,
): String {
    val cols = p.skylineCols
    var maxEl = 0.0
    for (i in cols.indices) {
        val relAz = config.azMinDeg + (i + 0.5) / cols.size * (config.azMaxDeg - config.azMinDeg)
        if (abs(wrapDeg180(p.anchor.azOffsetDeg + relAz - p.windowNormalAzDeg)) <= 70.0) {
            val v = cols[i]
            if (!v.isNaN() && v > maxEl) maxEl = v
        }
    }
    return when {
        winterMins == 0 && dirText.contains("北") -> "朝向偏北，冬季太阳照不到此面"
        hasOverhead && maxEl >= 25.0 -> "上方阳台挑檐与前楼共同遮挡"
        hasOverhead -> "上方阳台/挑檐遮挡高角度阳光"
        hasTrees && maxEl >= 20.0 -> "前楼与树木遮挡（落叶季可能改善）"
        hasTrees -> "窗外树木遮挡（落叶季可能改善）"
        maxEl >= 25.0 -> "前排高层楼体遮挡明显"
        maxEl >= 12.0 -> "前方建筑有中低角度遮挡"
        else -> "窗外视野较开阔"
    }
}

private fun buildBrokerQuestions(
    windows: List<WindowSummaryItem>,
    projects: List<SkyCaptureProject>,
): List<String> {
    if (windows.isEmpty()) return emptyList()
    val qs = mutableListOf<String>()
    val minWinter = windows.minByOrNull { it.winterMinutes }
    val blockedRoom = windows.firstOrNull { it.winterMinutes < 90 && !it.directionText.contains("北") }
    if (blockedRoom != null) {
        qs.add("「${blockedRoom.roomLabel}」冬季直射偏短，同户型高几层的日照会明显增加吗？")
    }
    if (windows.any { it.hasTrees }) {
        qs.add("窗外树木夏季茂密时遮光较多，小区物业是否定期修剪较高树枝？")
    }
    if (windows.any { it.hasOverhead || it.directionText.contains("西") && it.summerMinutes >= 150 }) {
        qs.add("下午西晒或挑檐阴影下，夏季室内隔热与外遮阳改造物业是否允许？")
    }
    if (projects.size >= 2 && minWinter != null && qs.size < 3) {
        qs.add("这套房「${minWinter.roomLabel}」冬季日照较弱，平时晒衣和主活动区放在哪一侧更方便？")
    }
    if (qs.isEmpty()) {
        qs.add("前排楼栋周边近期是否有规划新建遮挡建筑？")
    }
    return qs.take(3)
}

private fun jsonEscape(value: String): String {
    val sb = StringBuilder(value.length + 8)
    for (ch in value) {
        when (ch) {
            '\\' -> sb.append("\\\\")
            '"' -> sb.append("\\\"")
            '\n' -> sb.append("\\n")
            '\r' -> sb.append("\\r")
            '\t' -> sb.append("\\t")
            else -> sb.append(ch)
        }
    }
    return sb.toString()
}

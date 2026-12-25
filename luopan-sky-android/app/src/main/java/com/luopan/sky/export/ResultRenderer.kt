package com.luopan.sky.export

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import com.luopan.sky.engine.HorizonMask
import com.luopan.sky.engine.GLAZING_NONE
import com.luopan.sky.engine.HouseComparisonSummary
import com.luopan.sky.engine.INDOOR_EFFECTIVE_INCIDENCE_DEG
import com.luopan.sky.engine.INDOOR_MIN_SUN_EL_DEG
import com.luopan.sky.engine.LocalDateYmd
import com.luopan.sky.engine.OverhangSpec
import com.luopan.sky.engine.PanoConfig
import com.luopan.sky.engine.PanoResult
import com.luopan.sky.engine.SCENE_OUTDOOR_OPEN
import com.luopan.sky.engine.SeasonAnalysisBundle
import com.luopan.sky.engine.SeasonTrackBundle
import com.luopan.sky.engine.SunTrackPoint
import com.luopan.sky.engine.UnknownMaskPolicy
import com.luopan.sky.engine.WindowDirectSunUncertaintyResult
import com.luopan.sky.engine.computeGlazingSunSummary
import com.luopan.sky.engine.computeSunTrack
import com.luopan.sky.engine.defaultKeyDates
import com.luopan.sky.engine.evaluateWindowAstronomicalPremise
import com.luopan.sky.engine.fillUnmeasuredSkylineEdges
import com.luopan.sky.engine.formatIntervalSegments
import com.luopan.sky.engine.generateHumanSummary
import com.luopan.sky.engine.glazingLabel
import com.luopan.sky.engine.isOutdoorSouthCoverageMissing
import com.luopan.sky.engine.sceneCutoffs
import com.luopan.sky.engine.skylineColsToHorizonMask
import com.luopan.sky.engine.sunHorizontal
import com.luopan.sky.engine.windowDirectSunWithUncertainty
import com.luopan.sky.engine.wrapDeg180
import com.luopan.sky.project.AnchorRecord
import com.luopan.sky.project.OverhangRecord
import com.luopan.sky.project.SkyCaptureProject
import com.luopan.sky.project.SunEventRecord
import java.io.File
import java.io.FileOutputStream
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import kotlin.math.roundToInt

data class ResultRenderInput(
    val project: SkyCaptureProject,
    val pano: PanoResult?,
    val config: PanoConfig = project.toPanoConfig(),
    val privacyLineArtMode: Boolean = false,
    val year: Int = 2026,
    val elDeltaDeg: Double = 1.0,
    val azDeltaDeg: Double = 3.0,
    val glassSurfaceOverride: Boolean = false,
    val maxIncidenceDeg: Double = sceneCutoffs(project.sceneType, glassSurfaceOverride).first,
    val minSunElDeg: Double = sceneCutoffs(project.sceneType, glassSurfaceOverride).second,
)

fun horizonMaskFromUpperCols(
    upperCols: DoubleArray,
    config: PanoConfig,
    azOffsetDeg: Double,
): HorizonMask = skylineColsToHorizonMask(upperCols, config, azOffsetDeg)

fun buildSeasonAnalysis(
    mask: HorizonMask,
    windowNormalAzDeg: Double,
    latDeg: Double,
    lonDeg: Double,
    tzOffsetMinutes: Int,
    year: Int,
    overhang: OverhangRecord?,
    elDeltaDeg: Double = 1.0,
    azDeltaDeg: Double = 3.0,
    upperMask: HorizonMask? = null,
    maxIncidenceDeg: Double = INDOOR_EFFECTIVE_INCIDENCE_DEG,
    minSunElDeg: Double = INDOOR_MIN_SUN_EL_DEG,
): SeasonAnalysisBundle {
    val dates = defaultKeyDates(year, tzOffsetMinutes)
    val oh = overhang?.let { OverhangSpec(it.depthM, it.heightAboveM) }
    val winterDate = dates.first
    val coldDate = dates.second
    val summerDate = dates.third
    return SeasonAnalysisBundle(
        winter = seasonBundle(
            "冬至",
            winterDate,
            COLOR_WINTER,
            mask,
            windowNormalAzDeg,
            latDeg,
            lonDeg,
            tzOffsetMinutes,
            oh,
            elDeltaDeg,
            azDeltaDeg,
            upperMask,
            maxIncidenceDeg,
            minSunElDeg,
        ),
        cold = seasonBundle(
            "大寒",
            coldDate,
            COLOR_COLD,
            mask,
            windowNormalAzDeg,
            latDeg,
            lonDeg,
            tzOffsetMinutes,
            oh,
            elDeltaDeg,
            azDeltaDeg,
            upperMask,
            maxIncidenceDeg,
            minSunElDeg,
        ),
        summer = seasonBundle(
            "夏至",
            summerDate,
            COLOR_SUMMER,
            mask,
            windowNormalAzDeg,
            latDeg,
            lonDeg,
            tzOffsetMinutes,
            oh,
            elDeltaDeg,
            azDeltaDeg,
            upperMask,
            maxIncidenceDeg,
            minSunElDeg,
        ),
    )
}

fun renderResultBitmap(input: ResultRenderInput): Bitmap {
    val width = 1600
    val height = 1240
    val panoHeight = 680
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    canvas.drawColor(Color.WHITE)

    val project = input.project
    val config = input.config
    val mask = skylineColsToHorizonMask(
        fillUnmeasuredSkylineEdges(project.skylineCols),
        config,
        project.anchor.azOffsetDeg,
    )
    val upperMask = horizonMaskFromUpperCols(
        project.upperCols,
        config,
        project.anchor.azOffsetDeg,
    )
    val hasOverheadBlock = project.sceneType != SCENE_OUTDOOR_OPEN &&
        project.upperCols.any { !it.isNaN() && it < config.elMaxDeg - 2.0 }
    val effectiveOverhang = if (project.sceneType == SCENE_OUTDOOR_OPEN) null else project.overhang
    val analysis = buildSeasonAnalysis(
        mask = mask,
        windowNormalAzDeg = project.windowNormalAzDeg,
        latDeg = project.latDeg,
        lonDeg = project.lonDeg,
        tzOffsetMinutes = project.tzOffsetMinutes,
        year = input.year,
        overhang = effectiveOverhang,
        elDeltaDeg = input.elDeltaDeg,
        azDeltaDeg = project.anchor.azDeltaDeg,
        upperMask = if (project.sceneType == SCENE_OUTDOOR_OPEN) null else upperMask,
        maxIncidenceDeg = input.maxIncidenceDeg,
        minSunElDeg = input.minSunElDeg,
    )

    drawPanoSection(
        canvas = canvas,
        width = width,
        panoHeight = panoHeight,
        pano = input.pano,
        config = config,
        skylineCols = project.skylineCols,
        upperCols = if (project.sceneType == SCENE_OUTDOOR_OPEN) DoubleArray(0) else project.upperCols,
        skylineTrees = project.skylineTrees,
        anchorAzOffsetDeg = project.anchor.azOffsetDeg,
        windowNormalAzDeg = project.windowNormalAzDeg,
        maxIncidenceDeg = input.maxIncidenceDeg,
        privacyLineArtMode = input.privacyLineArtMode,
        seasons = listOf(analysis.winter, analysis.cold, analysis.summer),
        sunEvents = project.sunEvents,
        latDeg = project.latDeg,
        lonDeg = project.lonDeg,
    )

    drawInfoPanel(
        canvas = canvas,
        top = panoHeight,
        width = width,
        height = height - panoHeight,
        project = project,
        config = config,
        analysis = analysis,
        hasOverheadBlock = hasOverheadBlock,
        hasTrees = project.skylineTrees.any { it },
        maxIncidenceDeg = input.maxIncidenceDeg,
        minSunElDeg = input.minSunElDeg,
        glassSurfaceOverride = input.glassSurfaceOverride,
    )

    return bitmap
}

fun writeResultPng(input: ResultRenderInput, outputFile: File) {
    val bitmap = renderResultBitmap(input)
    outputFile.parentFile?.mkdirs()
    FileOutputStream(outputFile).use { out ->
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
    }
    bitmap.recycle()
}

private const val COLOR_WINTER = 0xFFFF6B35.toInt()
private const val COLOR_COLD = 0xFFF7C548.toInt()
private const val COLOR_SUMMER = 0xFF4EA8DE.toInt()

private fun seasonBundle(
    label: String,
    date: LocalDateYmd,
    color: Int,
    mask: HorizonMask,
    windowNormalAzDeg: Double,
    latDeg: Double,
    lonDeg: Double,
    tzOffsetMinutes: Int,
    overhang: OverhangSpec?,
    elDeltaDeg: Double,
    azDeltaDeg: Double,
    upperMask: HorizonMask? = null,
    maxIncidenceDeg: Double = INDOOR_EFFECTIVE_INCIDENCE_DEG,
    minSunElDeg: Double = INDOOR_MIN_SUN_EL_DEG,
): SeasonTrackBundle {
    val uncertainty = windowDirectSunWithUncertainty(
        mask,
        windowNormalAzDeg,
        latDeg,
        lonDeg,
        tzOffsetMinutes,
        date,
        stepMinutes = 1,
        overhang = overhang,
        unknownMaskPolicy = UnknownMaskPolicy.BLOCKED,
        upperMask = upperMask,
        elDeltaDeg = elDeltaDeg,
        azDeltaDeg = azDeltaDeg,
        maxIncidenceDeg = maxIncidenceDeg,
        minSunElDeg = minSunElDeg,
    )
    val track = computeSunTrack(
        mask,
        windowNormalAzDeg,
        latDeg,
        lonDeg,
        tzOffsetMinutes,
        date,
        stepMinutes = 10,
        overhang = overhang,
        unknownMaskPolicy = UnknownMaskPolicy.BLOCKED,
        upperMask = upperMask,
        maxIncidenceDeg = maxIncidenceDeg,
        minSunElDeg = minSunElDeg,
    )
    return SeasonTrackBundle(label, date, color, uncertainty, track)
}

private fun drawPanoSection(
    canvas: Canvas,
    width: Int,
    panoHeight: Int,
    pano: PanoResult?,
    config: PanoConfig,
    skylineCols: DoubleArray,
    upperCols: DoubleArray,
    skylineTrees: BooleanArray,
    anchorAzOffsetDeg: Double,
    windowNormalAzDeg: Double,
    maxIncidenceDeg: Double,
    privacyLineArtMode: Boolean,
    seasons: List<SeasonTrackBundle>,
    sunEvents: List<SunEventRecord>,
    latDeg: Double,
    lonDeg: Double,
) {
    val left = 40f
    val right = width - 40f
    val top = 24f
    val bottom = panoHeight - 24f
    val plotW = right - left
    val plotH = bottom - top

    if (pano != null && !privacyLineArtMode) {
        val panoBmp = Bitmap.createBitmap(pano.width, pano.height, Bitmap.Config.ARGB_8888)
        panoBmp.setPixels(pano.argb, 0, pano.width, 0, 0, pano.width, pano.height)
        val src = android.graphics.Rect(0, 0, pano.width, pano.height)
        val dst = android.graphics.RectF(left, top, right, bottom)
        canvas.drawBitmap(panoBmp, src, dst, null)
        panoBmp.recycle()
    } else {
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFF2F4F8.toInt() }
        canvas.drawRect(left, top, right, bottom, fill)
        if (privacyLineArtMode) {
            val grid = Paint().apply {
                color = 0x33000000
                strokeWidth = 1f
            }
            var x = left
            while (x < right) {
                canvas.drawLine(x, top, x, bottom, grid)
                x += 24f
            }
            var y = top
            while (y < bottom) {
                canvas.drawLine(left, y, right, y, grid)
                y += 24f
            }
        }
    }

    val shade = Paint().apply { color = 0xAA1A1F2E.toInt() }
    val upperShade = Paint().apply { color = 0x881A1F2E.toInt() }
    val cols = skylineCols.size
    for (col in 0 until cols) {
        if (col < upperCols.size) {
            val upperEl = upperCols[col]
            if (!upperEl.isNaN()) {
                val x0 = left + (col / cols.toFloat()) * plotW
                val x1 = left + ((col + 1) / cols.toFloat()) * plotW
                val yUpper = elToY(upperEl, config, top, plotH)
                canvas.drawRect(x0, top, x1, yUpper, upperShade)
            }
        }
    }
    for (col in 0 until cols) {
        val relAz = config.azMinDeg + (col + 0.5) / cols * (config.azMaxDeg - config.azMinDeg)
        val absAz = anchorAzOffsetDeg + relAz
        if (maxIncidenceDeg < 180.0 && kotlin.math.abs(wrapDeg180(absAz - windowNormalAzDeg)) > maxIncidenceDeg) {
            val x0 = left + (col / cols.toFloat()) * plotW
            val x1 = left + ((col + 1) / cols.toFloat()) * plotW
            canvas.drawRect(x0, top, x1, bottom, shade)
        }
    }

    val skylinePath = Path()
    var started = false
    for (col in 0 until cols) {
        val el = skylineCols[col]
        if (el.isNaN()) {
            started = false
            continue
        }
        val relAz = config.azMinDeg + (col + 0.5) / cols * (config.azMaxDeg - config.azMinDeg)
        val x = relAzToX(relAz, config, left, plotW)
        val y = elToY(el, config, top, plotH)
        if (!started) {
            skylinePath.moveTo(x, y)
            started = true
        } else {
            skylinePath.lineTo(x, y)
        }
    }
    val skylinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.RED
        style = Paint.Style.STROKE
        strokeWidth = 3f
    }
    canvas.drawPath(skylinePath, skylinePaint)

    val treePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.GREEN
        style = Paint.Style.FILL
    }
    for (col in 0 until cols) {
        if (col >= skylineTrees.size || !skylineTrees[col]) continue
        val el = skylineCols[col]
        if (el.isNaN()) continue
        val relAz = config.azMinDeg + (col + 0.5) / cols * (config.azMaxDeg - config.azMinDeg)
        val x = relAzToX(relAz, config, left, plotW)
        val y = elToY(el, config, top, plotH)
        canvas.drawCircle(x, y, 4f, treePaint)
    }

    for (season in seasons) {
        drawSeasonTrack(canvas, season, config, left, top, plotW, plotH, anchorAzOffsetDeg)
        for (hour in 8..16) {
            val minute = hour * 60
            drawHourMarker(
                canvas,
                season,
                minute,
                config,
                left,
                top,
                plotW,
                plotH,
                anchorAzOffsetDeg,
            )
        }
    }

    for (event in sunEvents) {
        val hp = sunHorizontal(event.tUtcMs, latDeg, lonDeg)
        val relAz = wrapDeg180(hp.azimuthDeg - anchorAzOffsetDeg)
        if (relAz < config.azMinDeg || relAz > config.azMaxDeg) continue
        val x = relAzToX(relAz, config, left, plotW)
        val y = elToY(hp.altitudeDeg, config, top, plotH)
        val marker = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (event.type == "sun-in") 0xFF2ECC71.toInt() else 0xFFE74C3C.toInt()
            style = Paint.Style.FILL
        }
        canvas.drawCircle(x, y, 10f, marker)
        val label = if (event.type == "sun-in") "实测进光" else "实测离光"
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = 22f
        }
        canvas.drawText(label, x + 12f, y - 8f, textPaint)
    }
}

private fun drawSeasonTrack(
    canvas: Canvas,
    season: SeasonTrackBundle,
    config: PanoConfig,
    left: Float,
    top: Float,
    plotW: Float,
    plotH: Float,
    windowNormalAzDeg: Double,
) {
    val solidPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = season.color
        style = Paint.Style.STROKE
        strokeWidth = 2.5f
    }
    val dashedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = season.color
        style = Paint.Style.STROKE
        strokeWidth = 2f
        pathEffect = DashPathEffect(floatArrayOf(12f, 8f), 0f)
    }
    if (season.track.size < 2) return
    for (i in 1 until season.track.size) {
        val a = season.track[i - 1]
        val b = season.track[i]
        if (a.elDeg <= 0.0 || b.elDeg <= 0.0) continue
        val relA = wrapDeg180(a.azDeg - windowNormalAzDeg)
        val relB = wrapDeg180(b.azDeg - windowNormalAzDeg)
        if (relA < config.azMinDeg || relA > config.azMaxDeg || relB < config.azMinDeg || relB > config.azMaxDeg) continue
        if (kotlin.math.abs(relA - relB) > 60.0) continue
        val ax = relAzToX(relA, config, left, plotW)
        val ay = elToY(a.elDeg, config, top, plotH)
        val bx = relAzToX(relB, config, left, plotW)
        val by = elToY(b.elDeg, config, top, plotH)
        val paint = if (a.lit && b.lit) solidPaint else dashedPaint
        canvas.drawLine(ax, ay, bx, by, paint)
    }
}

private fun drawHourMarker(
    canvas: Canvas,
    season: SeasonTrackBundle,
    minuteOfDay: Int,
    config: PanoConfig,
    left: Float,
    top: Float,
    plotW: Float,
    plotH: Float,
    windowNormalAzDeg: Double,
) {
    val pt = season.track.minByOrNull { kotlin.math.abs(it.minuteOfDay - minuteOfDay) } ?: return
    if (pt.elDeg <= 0.0) return
    val relAz = wrapDeg180(pt.azDeg - windowNormalAzDeg)
    if (relAz < config.azMinDeg || relAz > config.azMaxDeg) return
    val x = relAzToX(relAz, config, left, plotW)
    val y = elToY(pt.elDeg, config, top, plotH)
    val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = season.color
        style = Paint.Style.FILL
    }
    canvas.drawCircle(x, y, 6f, dot)
    val hour = minuteOfDay / 60
    val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.DKGRAY
        textSize = 18f
    }
    canvas.drawText(hour.toString(), x - 6f, y - 10f, text)
}

private fun drawInfoPanel(
    canvas: Canvas,
    top: Int,
    width: Int,
    height: Int,
    project: SkyCaptureProject,
    config: PanoConfig,
    analysis: SeasonAnalysisBundle,
    hasOverheadBlock: Boolean,
    hasTrees: Boolean,
    maxIncidenceDeg: Double,
    minSunElDeg: Double,
    glassSurfaceOverride: Boolean,
) {
    val pad = 40f
    var y = top + 32f
    val title = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.BLACK
        textSize = 28f
        isFakeBoldText = true
    }
    val body = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.DKGRAY
        textSize = 22f
    }
    val foot = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF666666.toInt()
        textSize = 20f
    }

    canvas.drawLine(pad, top.toFloat(), width - pad, top.toFloat(), Paint().apply { color = 0xFFE0E0E0.toInt() })

    val summary = generateHumanSummary(
        analysis,
        project.tzOffsetMinutes,
        hasTrees,
        hasOverheadBlock,
        project.anchor.source,
    )
    val premise = evaluateWindowAstronomicalPremise(
        latDeg = project.latDeg,
        lonDeg = project.lonDeg,
        tzOffsetMinutes = project.tzOffsetMinutes,
        windowNormalAzDeg = project.windowNormalAzDeg,
        maxIncidenceDeg = maxIncidenceDeg,
        minSunElDeg = minSunElDeg,
        actualWinterMinutes = analysis.winter.uncertainty.nominal.totalMinutes.roundToInt(),
        actualSummerMinutes = analysis.summer.uncertainty.nominal.totalMinutes.roundToInt(),
        sceneType = project.sceneType,
        glassSurfaceOverride = glassSurfaceOverride,
        outdoorSouthMissing = isOutdoorSouthCoverageMissing(
            project.sceneType,
            project.latDeg,
            project.skylineCols,
            project.colStates,
            project.anchor.azOffsetDeg,
            config,
        ),
    )
    val headerRoom = buildList {
        if (project.houseName.isNotBlank()) add(project.houseName)
        if (project.roomLabel.isNotBlank()) add(project.roomLabel)
    }.joinToString(" · ")
    if (headerRoom.isNotBlank()) {
        canvas.drawText(headerRoom, pad, y, body)
        y += 28f
    }

    val premisePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF1A2235.toInt()
        textSize = 22f
        isFakeBoldText = true
    }
    canvas.drawText("大前提（${premise.sceneLabel} · ${premise.directionText}）：${premise.headline}", pad, y, premisePaint)
    y += 30f

    canvas.drawText(summary.headline, pad, y, title)
    y += 32f
    val bulletPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.DKGRAY
        textSize = 22f
    }
    for (bullet in summary.bullets) {
        canvas.drawText("• $bullet", pad + 8f, y, bulletPaint)
        y += 26f
    }

    y += 8f
    canvas.drawText("直射时段摘要", pad, y, title)
    y += 34f
    for (bundle in listOf(analysis.winter, analysis.cold, analysis.summer)) {
        canvas.drawText(formatSeasonSummary(bundle, project.tzOffsetMinutes), pad, y, body)
        y += 26f
    }
    if (project.glazingType != GLAZING_NONE && project.sceneType != SCENE_OUTDOOR_OPEN) {
        val gSum = computeGlazingSunSummary(
            result = analysis.winter.uncertainty.nominal,
            windowNormalAzDeg = project.windowNormalAzDeg,
            latDeg = project.latDeg,
            lonDeg = project.lonDeg,
            tzOffsetMinutes = project.tzOffsetMinutes,
            localDate = analysis.winter.date,
            glazingType = project.glazingType,
            sceneType = project.sceneType,
        )
        if (gSum.geometricMinutes > 0.0) {
            val pct = (gSum.avgTransmittance * 100.0).roundToInt()
            val eqH = String.format(Locale.US, "%.1f", gSum.equivalentStrongMinutes / 60.0)
            canvas.drawText(
                "穿${glazingLabel(project.glazingType)}：综合透光约 ${pct}% · 强直射体感约 $eqH 小时",
                pad,
                y,
                body,
            )
            y += 26f
        }
    }

    y += 6f
    val modeBanner = when (project.projectMode) {
        "manual" -> "【期房/手动粗略估算 · 无实测照片 · 误差约 ±1–1.5 小时】"
        "open_front" -> "【前方开阔估算基线 · 建议晴天复核左右侧楼】"
        else -> null
    }
    if (modeBanner != null) {
        val warnPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFD9531E.toInt()
            textSize = 22f
            isFakeBoldText = true
        }
        canvas.drawText(modeBanner, pad, y, warnPaint)
        y += 28f
    }

    canvas.drawText("方位锚定", pad, y, title)
    y += 30f
    canvas.drawText(formatAnchorLine(project.anchor), pad, y, body)
    y += 26f
    if (project.magAnomalyFlag) {
        canvas.drawText("注意：测量时窗边磁场干扰较强，请结合实际朝向复核。", pad, y, body)
        y += 26f
    }

    canvas.drawText("位置（脱敏）", pad, y, title)
    y += 30f
    canvas.drawText(formatPrivacyLocation(project), pad, y, body)

    canvas.drawText(
        "估算结果，非 GB 50180 日照分析，不构成规划、交易或法律依据。",
        pad,
        (top + height - 16).toFloat(),
        foot,
    )
}

fun formatSeasonSummary(bundle: SeasonTrackBundle, tzOffsetMinutes: Int): String {
    val date = bundle.date
    val nominal = bundle.uncertainty.nominal
    val startEnd = if (nominal.intervals.isEmpty()) {
        "无直射"
    } else {
        "约 ${formatIntervalSegments(nominal.intervals, tzOffsetMinutes)}"
    }
    val minM = bundle.uncertainty.minTotalMinutes.roundToInt()
    val maxM = bundle.uncertainty.maxTotalMinutes.roundToInt()
 	val dateStr = String.format(
        Locale.US,
        "%04d-%02d-%02d",
        date.y,
        date.m,
        date.d,
    )
    return "${bundle.label} $dateStr：$startEnd，总计 $minM–$maxM 分钟"
}

private fun formatLocalTime(utcMs: Long, tzOffsetMinutes: Int): String {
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

fun formatAnchorLine(anchor: AnchorRecord): String {
    val sourceLabel = when (anchor.source) {
        "sun" -> "太阳定标"
        "magnetic" -> "磁北参考"
        "sight" -> "窗外瞄点测角"
        else -> "手动校准"
    }
    val warn = if (anchor.elWarning) "（高度角校准偏差较大）" else ""
    return "$sourceLabel，方位偏移 ${"%.1f".format(anchor.azOffsetDeg)}°，不确定度 ±${"%.1f".format(anchor.azDeltaDeg)}°$warn"
}

fun renderHouseSummaryBitmap(
    summary: HouseComparisonSummary,
    cityLabel: String,
    floor: Int,
): Bitmap {
    val width = 1200
    val height = (540 + summary.windows.size * 124 + summary.brokerQuestions.size * 44).coerceAtLeast(680)
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    canvas.drawColor(Color.WHITE)

    val pad = 48f
    var y = 64f
    val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF1A2235.toInt()
        textSize = 38f
        isFakeBoldText = true
    }
    val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF556070.toInt()
        textSize = 24f
    }
    val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFD9531E.toInt()
        textSize = 28f
        isFakeBoldText = true
    }
    val rowTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF1A2235.toInt()
        textSize = 26f
        isFakeBoldText = true
    }
    val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF333D4D.toInt()
        textSize = 23f
    }
    val footPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF667080.toInt()
        textSize = 21f
    }
    val cardBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFF4F6FA.toInt()
        style = Paint.Style.FILL
    }
    val dividerPaint = Paint().apply {
        color = 0xFFE2E6EE.toInt()
        strokeWidth = 2f
    }

    canvas.drawText("整套房日照对比卡 · ${summary.houseName}", pad, y, titlePaint)
    y += 40f
    canvas.drawText(
        "${cityLabel.ifBlank { "未选城市" }} · 约 $floor 层 · 共测 ${summary.windowCount} 扇窗",
        pad,
        y,
        subPaint,
    )
    y += 28f
    canvas.drawLine(pad, y, width - pad, y, dividerPaint)
    y += 44f

    canvas.drawText(summary.headline, pad, y, accentPaint)
    y += 42f

    for (w in summary.windows) {
        val boxTop = y - 16f
        val boxBottom = boxTop + 104f
        canvas.drawRect(pad, boxTop, width - pad, boxBottom, cardBgPaint)
        val hours = if (w.winterMinutes >= 60) {
            String.format(Locale.US, "%.1f 小时", w.winterMinutes / 60.0)
        } else {
            "${w.winterMinutes} 分钟"
        }
        canvas.drawText("${w.roomLabel}（${w.directionText}） · 冬至 $hours（${w.winterIntervalText}）", pad + 18f, y + 18f, rowTitlePaint)
        canvas.drawText("大寒约 ${w.coldMinutes} 分 · 夏至约 ${w.summerMinutes} 分 · ${w.mainBlockerText}", pad + 18f, y + 58f, bodyPaint)
        y += 120f
    }

    if (summary.brokerQuestions.isNotEmpty()) {
        y += 12f
        canvas.drawText("看房可顺手确认：", pad, y, rowTitlePaint)
        y += 34f
        for (q in summary.brokerQuestions) {
            canvas.drawText("• $q", pad + 8f, y, bodyPaint)
            y += 38f
        }
    }

    canvas.drawText(summary.disclaimer, pad, height - 28f, footPaint)
    return bitmap
}

fun writeHouseSummaryPng(
    summary: HouseComparisonSummary,
    cityLabel: String,
    floor: Int,
    outputFile: File,
) {
    val bmp = renderHouseSummaryBitmap(summary, cityLabel, floor)
    outputFile.parentFile?.mkdirs()
    FileOutputStream(outputFile).use { out ->
        bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
    }
    bmp.recycle()
}

fun formatPrivacyLocation(project: SkyCaptureProject): String {
    if (project.cityLabel.isNotBlank()) return project.cityLabel
    val lat = (project.latDeg * 10).roundToInt() / 10.0
    val lon = (project.lonDeg * 10).roundToInt() / 10.0
    return String.format(Locale.US, "%.1f°, %.1f°", lat, lon)
}

private fun relAzToX(relAz: Double, config: PanoConfig, left: Float, plotW: Float): Float {
    val t = ((relAz - config.azMinDeg) / (config.azMaxDeg - config.azMinDeg)).coerceIn(0.0, 1.0)
    return left + t.toFloat() * plotW
}

private fun elToY(elDeg: Double, config: PanoConfig, top: Float, plotH: Float): Float {
    val t = ((elDeg - config.elMinDeg) / (config.elMaxDeg - config.elMinDeg)).coerceIn(0.0, 1.0)
    return top + (1f - t.toFloat()) * plotH
}
package com.luopan.sky.engine

import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

const val SEG_UNKNOWN: Byte = -1
const val SEG_SKY: Byte = 0
const val SEG_BUILDING: Byte = 1
const val SEG_TREE: Byte = 2

fun mapCityscapesClass(classId: Int): Byte =
    when (classId) {
        10 -> SEG_SKY
        8 -> SEG_TREE
        in 0..18 -> SEG_BUILDING
        else -> SEG_UNKNOWN
    }

data class SegSkylineResult(
    val skylineCols: DoubleArray,
    val skylineTrees: BooleanArray,
    val upperCols: DoubleArray,
    val hasOverheadBlock: Boolean,
)

data class SeasonTrackBundle(
    val label: String,
    val date: LocalDateYmd,
    val color: Int,
    val uncertainty: WindowDirectSunUncertaintyResult,
    val track: List<SunTrackPoint>,
)

data class SeasonAnalysisBundle(
    val winter: SeasonTrackBundle,
    val cold: SeasonTrackBundle,
    val summer: SeasonTrackBundle,
)

data class SunCandidate(
    val relAzDeg: Double,
    val relElDeg: Double,
    val sunPos: HorizontalPos,
    val elErrorDeg: Double,
    val photoIndex: Int,
)

data class FrameQualityHint(val ok: Boolean, val hint: String?)

data class HumanSummary(val headline: String, val bullets: List<String>)

data class GuidedDot(
    val id: Int,
    val label: String,
    val targetRelAzDeg: Double,
    val targetElDeg: Double,
    val captured: Boolean,
)

class GuidedTargetTracker(
    val dots: MutableList<GuidedDot> = mutableListOf(
        GuidedDot(0, "中", 0.0, 18.0, false),
        GuidedDot(1, "左", -50.0, 18.0, false),
        GuidedDot(2, "右", 50.0, 18.0, false),
    ),
) {
    fun nearestUncaptured(relYawDeg: Double, elDeg: Double): GuidedDot? {
        var best: GuidedDot? = null
        var bestDist = Double.MAX_VALUE
        for (dot in dots) {
            if (dot.captured) continue
            val dAz = wrapDeg180(relYawDeg - dot.targetRelAzDeg)
            val dEl = elDeg - dot.targetElDeg
            val dist = sqrt(dAz * dAz + dEl * dEl)
            if (dist < bestDist) {
                bestDist = dist
                best = dot
            }
        }
        return best
    }

    fun isAligned(dot: GuidedDot, relYawDeg: Double, elDeg: Double): Boolean =
        abs(wrapDeg180(relYawDeg - dot.targetRelAzDeg)) <= 9.0 &&
            abs(elDeg - dot.targetElDeg) <= 12.0

    fun markCaptured(id: Int) {
        val idx = dots.indexOfFirst { it.id == id }
        if (idx < 0) return
        dots[idx] = dots[idx].copy(captured = true)
    }

    fun hasCenterCaptured(): Boolean = dots.any { it.id == 0 && it.captured }

    fun allCaptured(): Boolean = dots.all { it.captured }

    fun reset() {
        for (i in dots.indices) {
            dots[i] = dots[i].copy(captured = false)
        }
    }
}

fun skylineFromSegMap(
    classMap: ByteArray,
    mapW: Int,
    mapH: Int,
    coverageMask: BooleanArray?,
    config: PanoConfig,
): SegSkylineResult {
    require(classMap.size == mapW * mapH)
    val rawSkyline = DoubleArray(mapW) { Double.NaN }
    val rawUpper = DoubleArray(mapW) { Double.NaN }
    val rawTrees = BooleanArray(mapW) { false }
    val coveredCols = BooleanArray(mapW)
    val skyBands = arrayOfNulls<Pair<Int, Int>>(mapW)
    var firstSkyCol = -1
    var lastSkyCol = -1

    for (col in 0 until mapW) {
        var hasCoverage = coverageMask == null
        if (coverageMask != null) {
            for (row in 0 until mapH) {
                if (coverageMask[row * mapW + col]) {
                    hasCoverage = true
                    break
                }
            }
        }
        coveredCols[col] = hasCoverage
        if (!hasCoverage) continue

        val skyBand = findFirstSkyBand(classMap, mapW, mapH, col, coverageMask)
        skyBands[col] = skyBand
        if (skyBand != null) {
            if (firstSkyCol < 0) firstSkyCol = col
            lastSkyCol = col
        }
    }

    for (col in 0 until mapW) {
        if (!coveredCols[col]) continue
        val skyBand = skyBands[col]
        if (skyBand == null) {
            // 仅把两侧天空列之间的实心建筑判为高遮挡；窗口左右边缘多为室内墙/窗框，留空不填 60°
            if (firstSkyCol >= 0 && col in firstSkyCol..lastSkyCol) {
                rawSkyline[col] = config.elMaxDeg
            }
            continue
        }
        val (skyStartRow, skyEndRow) = skyBand
        val skyStartEl = rowToEl(skyStartRow, mapH, config)
        val preNonSky = countLeadingNonSky(classMap, mapW, col, coverageMask, skyStartRow)
        rawUpper[col] = if (preNonSky >= 4 && skyStartEl >= 28.0) {
            skyStartEl
        } else {
            Double.NaN
        }
        val ground = findPostSkyGround(
            classMap,
            mapW,
            mapH,
            col,
            coverageMask,
            skyEndRow,
        )
        if (ground != null) {
            rawSkyline[col] = rowToEl(ground.firstGroundRow, mapH, config)
            if (ground.treeMajority) rawTrees[col] = true
        } else {
            rawSkyline[col] = config.elMinDeg
        }
    }

    val targetW = config.width
    val skylineResampled = if (mapW == targetW) rawSkyline else resampleCols(rawSkyline, mapW, targetW, config)
    val upperResampled = if (mapW == targetW) rawUpper else resampleCols(rawUpper, mapW, targetW, config)
    val treesResampled = if (mapW == targetW) rawTrees else resampleTrees(rawTrees, mapW, targetW)

    val skylineCols = medianFilter9PreserveNaN(skylineResampled)
    val upperCols = medianFilter9PreserveNaN(upperResampled)
    var hasOverheadBlock = false
    for (el in upperCols) {
        if (!el.isNaN() && el < config.elMaxDeg - 2.0) {
            hasOverheadBlock = true
            break
        }
    }
    return SegSkylineResult(skylineCols, treesResampled, upperCols, hasOverheadBlock)
}

fun detectSunCandidate(
    photos: List<PhotoPixels>,
    photoUtcMsList: List<Long>,
    skylineCols: DoubleArray,
    config: PanoConfig,
    latDeg: Double,
    lonDeg: Double,
): SunCandidate? {
    if (photos.isEmpty() || photos.size != photoUtcMsList.size) return null
    var best: SunCandidate? = null
    var bestAbsErr = Double.MAX_VALUE
    for (idx in photos.indices) {
        val photo = photos[idx]
        val blobs = findBrightBlobs(photo, downsample = 2)
        val utcMs = photoUtcMsList[idx]
        val sunPos = sunHorizontal(utcMs, latDeg, lonDeg)
        if (sunPos.altitudeDeg <= 0.0) continue
        for (blob in blobs) {
            val dir = pixelToDir(photo.view, blob.centroidU, blob.centroidV)
            val ae = vecToAzEl(dir)
            val relAz = wrapDeg180(ae.azDeg)
            val relEl = ae.elDeg
            val skyEl = sampleSkylineCol(skylineCols, config, relAz)
            if (!skyEl.isNaN() && relEl <= skyEl) continue
            val elErr = relEl - sunPos.altitudeDeg
            if (abs(elErr) > 2.5) continue
            val absErr = abs(elErr)
            if (absErr < bestAbsErr) {
                bestAbsErr = absErr
                best = SunCandidate(relAz, relEl, sunPos, elErr, idx)
            }
        }
    }
    return best
}

fun checkFrameQuality(argb: IntArray, width: Int, height: Int): FrameQualityHint {
    require(argb.size == width * height)
    var sum = 0.0
    var brightCount = 0
    val topRows = (height * 0.2).toInt().coerceAtLeast(1)
    var topSum = 0.0
    var topCount = 0
    for (v in 0 until height) {
        for (u in 0 until width) {
            val lum = pixelLuminance(argb[v * width + u])
            sum += lum
            if (lum > 0.95) brightCount++
            if (v < topRows) {
                topSum += lum
                topCount++
            }
        }
    }
    val avg = sum / argb.size
    if (avg < 0.08) {
        return FrameQualityHint(false, "画面过暗，请确认镜头未被遮挡")
    }
    if (brightCount.toDouble() / argb.size > 0.65) {
        return FrameQualityHint(false, "玻璃反光较强，请贴近窗面")
    }
    val topAvg = if (topCount > 0) topSum / topCount else avg
    if (topAvg < 0.15) {
        return FrameQualityHint(false, "请稍微抬高手机，让天空进入画面")
    }
    return FrameQualityHint(true, null)
}

fun generateHumanSummary(
    analysis: SeasonAnalysisBundle,
    tzOffsetMinutes: Int,
    hasTrees: Boolean,
    hasOverheadBlock: Boolean,
    anchorSource: String,
): HumanSummary {
    val winter = analysis.winter.uncertainty
    val nom = winter.nominal
    val minM = winter.minTotalMinutes
    val maxM = winter.maxTotalMinutes
    val headline = when {
        nom.totalMinutes < 1.0 -> "冬至全天基本没有阳光直射入户"
        nom.totalMinutes >= 240.0 -> {
            val hMin = minutesToHoursRange(minM)
            val hMax = minutesToHoursRange(maxM)
            "冬至光照很充足，全天约 $hMin–$hMax 小时直射"
        }
        else -> {
            val range = formatIntervalRange(nom.intervals, tzOffsetMinutes)
            val mMin = minM.roundToInt()
            val mMax = maxM.roundToInt()
            "冬至约有 $range 直射（约 $mMin–$mMax 分钟）"
        }
    }
    val bullets = mutableListOf<String>()
    bullets.add(winterNoonBullet(analysis.winter, tzOffsetMinutes))
    bullets.add(summerAfternoonBullet(analysis.summer, tzOffsetMinutes))
    if (hasTrees) {
        bullets.add("画面含树木遮挡，冬季落叶后实际透光可能略多")
    }
    if (hasOverheadBlock) {
        bullets.add("已自动计入上方阳台或挑檐遮挡")
    }
    bullets.add(anchorSourceBullet(anchorSource))
    return HumanSummary(headline, bullets)
}

private data class BrightBlob(
    val centroidU: Double,
    val centroidV: Double,
    val areaRatio: Double,
)

private fun findBrightBlobs(photo: PhotoPixels, downsample: Int): List<BrightBlob> {
    val sw = (photo.width + downsample - 1) / downsample
    val sh = (photo.height + downsample - 1) / downsample
    val bright = BooleanArray(sw * sh)
    for (sy in 0 until sh) {
        for (sx in 0 until sw) {
            val u = (sx * downsample).coerceAtMost(photo.width - 1)
            val v = (sy * downsample).coerceAtMost(photo.height - 1)
            val argb = photo.argb[v * photo.width + u]
            val r = (argb shr 16) and 0xFF
            val g = (argb shr 8) and 0xFF
            val b = argb and 0xFF
            bright[sy * sw + sx] = r >= 245 && g >= 240 && b >= 220
        }
    }
    val visited = BooleanArray(sw * sh)
    val totalPx = photo.width * photo.height.toDouble()
    val out = mutableListOf<BrightBlob>()
    for (sy in 0 until sh) {
        for (sx in 0 until sw) {
            val start = sy * sw + sx
            if (!bright[start] || visited[start]) continue
            val queue = ArrayDeque<Int>()
            queue.add(start)
            visited[start] = true
            var minX = sx
            var maxX = sx
            var minY = sy
            var maxY = sy
            var count = 0
            var sumU = 0.0
            var sumV = 0.0
            while (queue.isNotEmpty()) {
                val cur = queue.removeFirst()
                val cx = cur % sw
                val cy = cur / sw
                count++
                val fu = (cx * downsample + downsample / 2.0).coerceAtMost(photo.width - 1.0)
                val fv = (cy * downsample + downsample / 2.0).coerceAtMost(photo.height - 1.0)
                sumU += fu
                sumV += fv
                minX = minOf(minX, cx)
                maxX = maxOf(maxX, cx)
                minY = minOf(minY, cy)
                maxY = maxOf(maxY, cy)
                for (dy in -1..1) {
                    for (dx in -1..1) {
                        if (dx == 0 && dy == 0) continue
                        val nx = cx + dx
                        val ny = cy + dy
                        if (nx !in 0 until sw || ny !in 0 until sh) continue
                        val ni = ny * sw + nx
                        if (!bright[ni] || visited[ni]) continue
                        visited[ni] = true
                        queue.add(ni)
                    }
                }
            }
            val areaRatio = (count * downsample * downsample) / totalPx
            if (areaRatio < 0.0003 || areaRatio > 0.04) continue
            val bw = (maxX - minX + 1).toDouble()
            val bh = (maxY - minY + 1).toDouble()
            val aspect = maxOf(bw / bh, bh / bw)
            if (aspect >= 2.5) continue
            out.add(
                BrightBlob(
                    centroidU = sumU / count,
                    centroidV = sumV / count,
                    areaRatio = areaRatio,
                ),
            )
        }
    }
    return out
}

private data class GroundSegment(val firstGroundRow: Int, val treeMajority: Boolean)

private fun findFirstSkyBand(
    classMap: ByteArray,
    mapW: Int,
    mapH: Int,
    col: Int,
    coverageMask: BooleanArray?,
): Pair<Int, Int>? {
    var run = 0
    var runStart = -1
    for (row in 0 until mapH) {
        val idx = row * mapW + col
        if (coverageMask != null && !coverageMask[idx]) {
            run = 0
            runStart = -1
            continue
        }
        if (classMap[idx] == SEG_SKY) {
            if (run == 0) runStart = row
            run++
            if (run >= 4) return runStart to row
        } else {
            run = 0
            runStart = -1
        }
    }
    return null
}

private fun countLeadingNonSky(
    classMap: ByteArray,
    mapW: Int,
    col: Int,
    coverageMask: BooleanArray?,
    beforeRow: Int,
): Int {
    var run = 0
    var maxRun = 0
    for (row in 0 until beforeRow) {
        val idx = row * mapW + col
        if (coverageMask != null && !coverageMask[idx]) continue
        if (classMap[idx] == SEG_SKY) {
            maxRun = maxOf(maxRun, run)
            run = 0
        } else {
            run++
        }
    }
    return maxOf(maxRun, run)
}

private fun findPostSkyGround(
    classMap: ByteArray,
    mapW: Int,
    mapH: Int,
    col: Int,
    coverageMask: BooleanArray?,
    afterSkyRow: Int,
): GroundSegment? {
    var run = 0
    var runStart = -1
    for (row in afterSkyRow + 1 until mapH) {
        val idx = row * mapW + col
        if (coverageMask != null && !coverageMask[idx]) {
            run = 0
            runStart = -1
            continue
        }
        if (classMap[idx] != SEG_SKY) {
            if (run == 0) runStart = row
            run++
            if (run >= 4) {
                var treeCount = 0
                var groundCount = 0
                var r = runStart
                while (r < mapH && groundCount < 8) {
                    val gidx = r * mapW + col
                    if (coverageMask != null && !coverageMask[gidx]) {
                        r++
                        continue
                    }
                    groundCount++
                    if (classMap[gidx] == SEG_TREE) treeCount++
                    r++
                }
                val treeMajority = groundCount > 0 && treeCount >= (groundCount + 1) / 2
                return GroundSegment(runStart, treeMajority)
            }
        } else {
            run = 0
            runStart = -1
        }
    }
    return null
}

private fun rowToEl(row: Int, mapH: Int, config: PanoConfig): Double =
    config.elMaxDeg - (row + 0.5) / mapH * (config.elMaxDeg - config.elMinDeg)

private fun resampleCols(src: DoubleArray, srcW: Int, dstW: Int, config: PanoConfig): DoubleArray {
    val out = DoubleArray(dstW) { Double.NaN }
    for (col in 0 until dstW) {
        val relAz = config.azMinDeg + (col + 0.5) / dstW * (config.azMaxDeg - config.azMinDeg)
        val t = (relAz - config.azMinDeg) / (config.azMaxDeg - config.azMinDeg)
        val srcF = t * srcW - 0.5
        val i0 = srcF.toInt().coerceIn(0, srcW - 1)
        val i1 = (i0 + 1).coerceAtMost(srcW - 1)
        val f = srcF - i0
        val v0 = src[i0]
        val v1 = src[i1]
        out[col] = when {
            v0.isNaN() && v1.isNaN() -> Double.NaN
            v0.isNaN() -> v1
            v1.isNaN() -> v0
            else -> v0 + f * (v1 - v0)
        }
    }
    return out
}

private fun resampleTrees(src: BooleanArray, srcW: Int, dstW: Int): BooleanArray {
    val out = BooleanArray(dstW)
    for (col in 0 until dstW) {
        val srcCol = ((col + 0.5) / dstW * srcW).toInt().coerceIn(0, srcW - 1)
        out[col] = src[srcCol]
    }
    return out
}

fun medianFilter9PreserveNaN(values: DoubleArray): DoubleArray {
    val out = DoubleArray(values.size)
    for (i in values.indices) {
        if (values[i].isNaN()) {
            out[i] = Double.NaN
            continue
        }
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

fun sampleSkylineCol(skylineCols: DoubleArray, config: PanoConfig, relAzDeg: Double): Double {
    if (skylineCols.isEmpty()) return Double.NaN
    val w = skylineCols.size
    val t = ((relAzDeg - config.azMinDeg) / (config.azMaxDeg - config.azMinDeg)).coerceIn(0.0, 1.0)
    val f = t * w - 0.5
    val i0 = f.toInt().coerceIn(0, w - 1)
    val i1 = (i0 + 1).coerceAtMost(w - 1)
    val frac = f - i0
    val v0 = skylineCols[i0]
    val v1 = skylineCols[i1]
    return when {
        v0.isNaN() && v1.isNaN() -> Double.NaN
        v0.isNaN() -> v1
        v1.isNaN() -> v0
        else -> v0 + frac * (v1 - v0)
    }
}

private fun pixelLuminance(argb: Int): Double {
    val r = (argb shr 16) and 0xFF
    val g = (argb shr 8) and 0xFF
    val b = argb and 0xFF
    return (0.299 * r + 0.587 * g + 0.114 * b) / 255.0
}

private fun minutesToHoursRange(minutes: Double): String {
    val h = minutes / 60.0
    return String.format(java.util.Locale.US, "%.1f", h)
}

private fun formatIntervalRange(intervals: List<Pair<Long, Long>>, tzOffsetMinutes: Int): String =
    formatIntervalSegments(intervals, tzOffsetMinutes)

private fun formatLocalHm(utcMs: Long, tzOffsetMinutes: Int): String {
    val localMs = utcMs + tzOffsetMinutes * 60_000L
    val cal = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC"))
    cal.timeInMillis = localMs
    return String.format(
        java.util.Locale.US,
        "%02d:%02d",
        cal.get(java.util.Calendar.HOUR_OF_DAY),
        cal.get(java.util.Calendar.MINUTE),
    )
}

private fun winterNoonBullet(winter: SeasonTrackBundle, tzOffsetMinutes: Int): String {
    val date = winter.date
    val startUtc = localDateStartUtcMsVision(date, tzOffsetMinutes)
    val noonStart = startUtc + (11 * 60 + 30) * 60_000L
    val noonEnd = startUtc + (12 * 60 + 30) * 60_000L
    var lit = false
    var t = noonStart
    while (t <= noonEnd) {
        val pt = winter.track.minByOrNull { abs(it.utcMs - t) } ?: break
        if (pt.lit) {
            lit = true
            break
        }
        t += 10 * 60_000L
    }
    return if (lit) {
        "冬至中午（11:30–12:30 本地时间）能晒到太阳"
    } else {
        "冬至中午（11:30–12:30 本地时间）基本晒不到直射"
    }
}

private fun summerAfternoonBullet(summer: SeasonTrackBundle, tzOffsetMinutes: Int): String {
    val date = summer.date
    val startUtc = localDateStartUtcMsVision(date, tzOffsetMinutes)
    val afStart = startUtc + 14 * 60 * 60_000L
    val afEnd = startUtc + 18 * 60 * 60_000L
    var minutes = 0.0
    for (iv in summer.uncertainty.nominal.intervals) {
        val s = maxOf(iv.first, afStart)
        val e = minOf(iv.second, afEnd)
        if (e > s) minutes += (e - s) / 60_000.0
    }
    return if (minutes >= 60.0) {
        "夏至午后（14:00–18:00）直射约 ${minutes.roundToInt()} 分钟，西晒较明显"
    } else {
        "夏至午后（14:00–18:00）直射不足 1 小时，西晒不明显"
    }
}

private fun anchorSourceBullet(anchorSource: String): String {
    val label = when (anchorSource) {
        "sun" -> "方位按太阳实测校准"
        "magnetic" -> "方位按磁北参考校准"
        "sight" -> "方位为窗外瞄点测角"
        else -> "方位为手动校准"
    }
    return label
}

private fun localDateStartUtcMsVision(localDate: LocalDateYmd, tzOffsetMinutes: Int): Long {
    val cal = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC"))
    cal.set(localDate.y, localDate.m - 1, localDate.d, 0, 0, 0)
    cal.set(java.util.Calendar.MILLISECOND, 0)
    return cal.timeInMillis - tzOffsetMinutes * 60_000L
}
package com.luopan.sky

import com.luopan.sky.capture.CameraIntrinsics
import com.luopan.sky.capture.effectiveFovForZoom
import com.luopan.sky.engine.GuidedTargetTracker
import com.luopan.sky.engine.LocalDateYmd
import com.luopan.sky.engine.PanoConfig
import com.luopan.sky.engine.PhotoPixels
import com.luopan.sky.engine.PinholeView
import com.luopan.sky.engine.SEG_BUILDING
import com.luopan.sky.engine.SEG_SKY
import com.luopan.sky.engine.SEG_TREE
import com.luopan.sky.engine.SeasonAnalysisBundle
import com.luopan.sky.engine.SeasonTrackBundle
import com.luopan.sky.engine.SunTrackPoint
import com.luopan.sky.engine.Vec3
import com.luopan.sky.engine.WindowDirectSunResult
import com.luopan.sky.engine.WindowDirectSunUncertaintyResult
import com.luopan.sky.engine.azElToVec
import com.luopan.sky.engine.checkFrameQuality
import com.luopan.sky.engine.detectSunCandidate
import com.luopan.sky.engine.generateHumanSummary
import com.luopan.sky.engine.normalize
import com.luopan.sky.engine.cross
import com.luopan.sky.engine.skylineColsToHorizonMask
import com.luopan.sky.engine.skylineFromSegMap
import com.luopan.sky.engine.sunHorizontal
import com.luopan.sky.engine.windowDirectSun
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone
import kotlin.math.abs

class VisionAssistTest {
    private val bjLat = 39.9
    private val bjLon = 116.4
    private val bjTz = 480
    private val forbidden = listOf(
        "\u7F57\u76D8",
        "\u98CE\u6C34",
        "\u5409",
        "\u51F6",
        "\u8FBE\u6807",
        "\u5065\u5EB7",
        "\u52A9\u7720",
        "\u8865\u9499",
        "\u7EF4\u751F\u7D20",
    )

    private fun assertClose(expected: Double, actual: Double, tol: Double = 0.5) {
        assertTrue("expected $expected got $actual", abs(expected - actual) <= tol)
    }

    @Test
    fun skylineFromSegMap_overhead_trees_and_upperMaskBlocksSummer() {
        val config = PanoConfig(width = 400, height = 350)
        val mapW = config.width
        val mapH = config.height
        val classMap = ByteArray(mapW * mapH) { SEG_SKY }
        val coverage = BooleanArray(mapW * mapH) { true }

        val rowUpper = elToRow(50.0, mapH, config)
        val rowSkyline = elToRow(25.0, mapH, config)

        for (col in 0 until mapW) {
            val groundSeg = if (col >= mapW * 3 / 4) SEG_TREE else SEG_BUILDING
            for (row in 0 until rowUpper) {
                classMap[row * mapW + col] = SEG_BUILDING
            }
            for (row in rowUpper until rowSkyline) {
                classMap[row * mapW + col] = SEG_SKY
            }
            for (row in rowSkyline until mapH) {
                classMap[row * mapW + col] = groundSeg
            }
        }

        val seg = skylineFromSegMap(classMap, mapW, mapH, coverage, config)
        assertTrue(seg.hasOverheadBlock)
        val midCol = mapW / 2
        assertClose(50.0, seg.upperCols[midCol], 0.5)
        assertClose(25.0, seg.skylineCols[midCol], 0.5)
        assertFalse(seg.skylineTrees[midCol])
        assertTrue(seg.skylineTrees[mapW * 7 / 8])

        val skylineMask = skylineColsToHorizonMask(seg.skylineCols, config, 180.0)
        val upperMask = skylineColsToHorizonMask(seg.upperCols, config, 180.0)
        val summerDate = LocalDateYmd(2026, 6, 21)
        val withUpper = windowDirectSun(
            skylineMask,
            windowNormalAzDeg = 180.0,
            latDeg = bjLat,
            lonDeg = bjLon,
            tzOffsetMinutes = bjTz,
            localDate = summerDate,
            stepMinutes = 1,
            upperMask = upperMask,
        )
        val withoutUpper = windowDirectSun(
            skylineMask,
            windowNormalAzDeg = 180.0,
            latDeg = bjLat,
            lonDeg = bjLon,
            tzOffsetMinutes = bjTz,
            localDate = summerDate,
            stepMinutes = 1,
            upperMask = null,
        )
        assertTrue(withUpper.totalMinutes < withoutUpper.totalMinutes)
    }

    @Test
    fun detectSunCandidate_matchesSun_notCloud() {
        val config = PanoConfig(width = 400, height = 140)
        val utcMs = cstUtcMs(2026, 12, 22, 12, 0)
        val sunPos = sunHorizontal(utcMs, bjLat, bjLon)
        val relAz = 0.0
        val relEl = sunPos.altitudeDeg
        val photo = renderSunAndCloudPhoto(relAz, relEl)
        val skyline = DoubleArray(config.width) { Double.NaN }
        val candidate = detectSunCandidate(
            listOf(photo),
            listOf(utcMs),
            skyline,
            config,
            bjLat,
            bjLon,
        )
        assertNotNull(candidate)
        assertTrue(abs(candidate!!.elErrorDeg) < 0.5)
    }

    @Test
    fun checkFrameQuality_cases() {
        val w = 80
        val h = 60
        val dark = IntArray(w * h) { 0xFF050508.toInt() }
        assertFalse(checkFrameQuality(dark, w, h).ok)

        val glare = IntArray(w * h) { 0xFFFFFFFF.toInt() }
        assertFalse(checkFrameQuality(glare, w, h).ok)

        val lowTop = IntArray(w * h)
        for (v in 0 until h) {
            for (u in 0 until w) {
                val lum = if (v < h / 5) 0xFF101010.toInt() else 0xFF909090.toInt()
                lowTop[v * w + u] = lum
            }
        }
        assertFalse(checkFrameQuality(lowTop, w, h).ok)

        val ok = IntArray(w * h) { 0xFF6080A0.toInt() }
        assertTrue(checkFrameQuality(ok, w, h).ok)
        assertNull(checkFrameQuality(ok, w, h).hint)
    }

    @Test
    fun generateHumanSummary_noForbiddenWords() {
        val empty = WindowDirectSunResult(emptyList(), 0.0)
        val uEmpty = WindowDirectSunUncertaintyResult(empty, 0.0, 0.0, emptyList())
        val bundle = SeasonTrackBundle("冬至", LocalDateYmd(2026, 12, 22), 0, uEmpty, emptyList())
        val analysis = SeasonAnalysisBundle(bundle, bundle, bundle)
        val summary = generateHumanSummary(analysis, bjTz, hasTrees = true, hasOverheadBlock = true, "sun")
        val allText = summary.headline + summary.bullets.joinToString("")
        for (word in forbidden) {
            assertFalse("forbidden: $word", allText.contains(word))
        }
        assertTrue(summary.headline.contains("冬至"))
    }

    @Test
    fun guidedTargetTracker_alignment_capture() {
        val tracker = GuidedTargetTracker()
        assertEquals(3, tracker.dots.size)
        val center = tracker.nearestUncaptured(1.0, 17.0)!!
        assertEquals(0, center.id)
        assertTrue(tracker.isAligned(center, 0.0, 18.0))
        assertFalse(tracker.isAligned(center, 30.0, 18.0))
        tracker.markCaptured(0)
        assertTrue(tracker.hasCenterCaptured())
        assertFalse(tracker.allCaptured())
        tracker.markCaptured(1)
        tracker.markCaptured(2)
        assertTrue(tracker.allCaptured())
        tracker.reset()
        assertFalse(tracker.hasCenterCaptured())
    }

    @Test
    fun effectiveFovForZoom_widerAt06x() {
        val base = CameraIntrinsics(
            cameraId = "test",
            focalLengthMm = 4.0,
            sensorWidthMm = 5.0,
            sensorHeightMm = 4.0,
            hfovDeg = 70.0,
            vfovDeg = 52.0,
            fovSource = "test",
        )
        val (hWide, vWide) = effectiveFovForZoom(base, 0.6f)
        assertTrue(hWide > base.hfovDeg)
        assertTrue(vWide > base.vfovDeg)
        val (hSame, vSame) = effectiveFovForZoom(base, 1.0f)
        assertClose(base.hfovDeg, hSame, 1e-6)
        assertClose(base.vfovDeg, vSame, 1e-6)
    }

    private fun elToRow(el: Double, mapH: Int, config: PanoConfig): Int {
        val t = (config.elMaxDeg - el) / (config.elMaxDeg - config.elMinDeg)
        return (t * mapH - 0.5).toInt().coerceIn(0, mapH - 1)
    }

    private fun renderSunAndCloudPhoto(centerAz: Double, centerEl: Double): PhotoPixels {
        val width = 640
        val height = 480
        val forward = azElToVec(centerAz, centerEl)
        val up = Vec3(0.0, 0.0, 1.0)
        val right = normalize(cross(forward, up))
        val view = PinholeView(
            hfovDeg = 65.0,
            vfovDeg = 50.0,
            width = width,
            height = height,
            forward = forward,
            right = right,
            up = up,
        )
        val argb = IntArray(width * height) { 0xFF88AACC.toInt() }
        val sunU = width / 2.0
        val sunV = height / 2.0
        paintDisk(argb, width, height, sunU, sunV, 8.0, 0xFFFFF8E8.toInt())
        paintDisk(argb, width, height, width * 0.25, height * 0.35, 55.0, 0xFFD8D8E0.toInt())
        return PhotoPixels(width, height, argb, view)
    }

    private fun paintDisk(argb: IntArray, width: Int, height: Int, cu: Double, cv: Double, radius: Double, color: Int) {
        val r2 = radius * radius
        val y0 = (cv - radius).toInt().coerceAtLeast(0)
        val y1 = (cv + radius).toInt().coerceAtMost(height - 1)
        val x0 = (cu - radius).toInt().coerceAtLeast(0)
        val x1 = (cu + radius).toInt().coerceAtMost(width - 1)
        for (v in y0..y1) {
            for (u in x0..x1) {
                val du = u - cu
                val dv = v - cv
                if (du * du + dv * dv <= r2) {
                    argb[v * width + u] = color
                }
            }
        }
    }

    private fun cstUtcMs(y: Int, m: Int, d: Int, h: Int, min: Int): Long {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC"))
        cal.set(y, m - 1, d, h - 8, min, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }
}
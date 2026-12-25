package com.luopan.sky

import com.luopan.sky.engine.Coverage
import com.luopan.sky.engine.HorizonBox
import com.luopan.sky.engine.HorizonPoint
import com.luopan.sky.engine.LocalDateYmd
import com.luopan.sky.engine.PanoConfig
import com.luopan.sky.engine.PhotoPixels
import com.luopan.sky.engine.PinholeView
import com.luopan.sky.engine.UnknownMaskPolicy
import com.luopan.sky.engine.Vec3
import com.luopan.sky.engine.angleBetweenDeg
import com.luopan.sky.engine.anchorFromMagnetic
import com.luopan.sky.engine.anchorFromSunClick
import com.luopan.sky.engine.azElToVec
import com.luopan.sky.engine.boxFromBuilding
import com.luopan.sky.engine.createEmptyMask
import com.luopan.sky.engine.cross
import com.luopan.sky.engine.defaultKeyDates
import com.luopan.sky.engine.detectSkyline
import com.luopan.sky.engine.dirToPixel
import com.luopan.sky.engine.dot
import com.luopan.sky.engine.maskFromBoxes
import com.luopan.sky.engine.maskFromPolyline
import com.luopan.sky.engine.mergeIntervals
import com.luopan.sky.engine.normalize
import com.luopan.sky.engine.pixelToDir
import com.luopan.sky.engine.rollDeg
import com.luopan.sky.engine.sampleMask
import com.luopan.sky.engine.skylineColsToHorizonMask
import com.luopan.sky.engine.stitchPanorama
import com.luopan.sky.engine.sunHorizontal
import com.luopan.sky.engine.vecToAzEl
import com.luopan.sky.engine.windowDirectSun
import com.luopan.sky.engine.windowDirectSunWithUncertainty
import com.luopan.sky.engine.worldAxes
import com.luopan.sky.engine.wrapDeg180
import com.luopan.sky.engine.wrapDeg360
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.sin

class SkyEngineTest {
    private val bjLat = 39.9
    private val bjLon = 116.4
    private val bjTz = 480

    private fun cstUtcMs(y: Int, m: Int, d: Int, h: Int = 12, min: Int = 0): Long {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC"))
        cal.set(y, m - 1, d, h - 8, min, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }

    private fun assertClose(expected: Double, actual: Double, tol: Double = 0.05) {
        assertTrue(
            "expected $expected got $actual",
            abs(expected - actual) <= tol,
        )
    }

    @Test
    fun solarGoldenValues() {
        val cases = listOf(
            Triple(cstUtcMs(2026, 12, 22), bjLat, bjLon) to (176.7179 to 26.5926),
            Triple(cstUtcMs(2026, 1, 20), bjLat, bjLon) to (173.1607 to 29.6811),
            Triple(cstUtcMs(2026, 6, 21), bjLat, bjLon) to (167.0983 to 73.1885),
            Triple(cstUtcMs(2026, 12, 22), 31.23, 121.47) to (182.1039 to 35.3036),
            Triple(cstUtcMs(2026, 12, 22), 23.13, 113.26) to (172.0350 to 43.0273),
            Triple(cstUtcMs(2026, 6, 21), 23.13, 113.26) to (85.9099 to 83.4018),
        )
        for ((input, expected) in cases) {
            val pos = sunHorizontal(input.first, input.second, input.third)
            assertClose(expected.first, pos.azimuthDeg)
            assertClose(expected.second, pos.altitudeDeg)
        }
        val key = defaultKeyDates(2026, 480)
        assertEquals(LocalDateYmd(2026, 12, 22), key.first)
        assertEquals(LocalDateYmd(2026, 1, 20), key.second)
        assertEquals(LocalDateYmd(2026, 6, 21), key.third)
    }

    @Test
    fun beijingBuildingDirectSunDurations() {
        val date = LocalDateYmd(2026, 12, 22)
        val el9 = atan((54.0 - 24.9) / 60.0) * 180.0 / PI
        val el8 = atan((54.0 - 21.9) / 60.0) * 180.0 / PI
        val mask9 = maskFromBoxes(listOf(HorizonBox(135.0, 225.0, el9)))
        val res9 = windowDirectSun(
            mask9,
            windowNormalAzDeg = 180.0,
            latDeg = bjLat,
            lonDeg = bjLon,
            tzOffsetMinutes = bjTz,
            localDate = date,
            stepMinutes = 1,
        )
        assertTrue(abs(res9.totalMinutes - 242.0) <= 2.0)
        val noonLit = res9.intervals.any { interval ->
            val noon = cstUtcMs(2026, 12, 22, 12, 0)
            noon in interval.first..interval.second
        }
        assertTrue(noonLit)

        val mask8 = maskFromBoxes(listOf(HorizonBox(135.0, 225.0, el8)))
        val res8 = windowDirectSun(
            mask8,
            windowNormalAzDeg = 180.0,
            latDeg = bjLat,
            lonDeg = bjLon,
            tzOffsetMinutes = bjTz,
            localDate = date,
            stepMinutes = 1,
        )
        assertTrue(abs(res8.totalMinutes - 155.0) <= 2.0)
        for (iv in res8.intervals) {
            var t = iv.first + 30_000
            while (t < iv.second) {
                val hp = sunHorizontal(t, bjLat, bjLon)
                assertTrue(hp.azimuthDeg < 135.0 || hp.azimuthDeg > 225.0)
                t += 60_000
            }
        }
    }

 	@Test
    fun cameraAxesAndPixelRoundtrip() {
        val identity = floatArrayOf(
            1f, 0f, 0f,
            0f, 1f, 0f,
            0f, 0f, 1f,
        )
        val flat = worldAxes(identity, 0)
        val flatAe = vecToAzEl(flat.forward)
        assertClose(-90.0, flatAe.elDeg, 1e-6)

        val north = worldAxes(rotationMatrixRxDeg(90.0), 1)
        val northAe = vecToAzEl(north.forward)
        assertClose(0.0, northAe.elDeg, 0.2)
        assertClose(0.0, northAe.azDeg, 0.2)

        val northPortrait = worldAxes(rotationMatrixRxDeg(90.0), 0)
        assertClose(0.0, rollDeg(northPortrait), 0.5)

        val tilted = worldAxes(multiplyMat3(rotationMatrixRxDeg(90.0), rotationMatrixRxDeg(-30.0)), 0)
        assertClose(0.0, rollDeg(tilted), 0.5)

        val chk = cross(tilted.right, tilted.up)
        val negF = Vec3(-tilted.forward.x, -tilted.forward.y, -tilted.forward.z)
        assertClose(0.0, angleBetweenDeg(chk, negF), 1e-3)

        val view = PinholeView(
            hfovDeg = 70.0,
            vfovDeg = 52.0,
            width = 2000,
            height = 1500,
            forward = Vec3(0.0, 1.0, 0.0),
            right = Vec3(1.0, 0.0, 0.0),
            up = Vec3(0.0, 0.0, 1.0),
        )
        val samples = listOf(
            0.0 to 0.0,
            1999.0 to 0.0,
            0.0 to 1499.0,
            1999.0 to 1499.0,
            432.5 to 789.25,
        )
        for ((u, v) in samples) {
            val d = pixelToDir(view, u, v)
            val back = dirToPixel(view, d)
            assertNotNull(back)
            assertTrue(abs(back!!.u - u) < 1e-6)
            assertTrue(abs(back.v - v) < 1e-6)
        }
        assertNull(dirToPixel(view, azElToVec(180.0, 0.0)))
    }

    @Test
    fun horizonMaskAndUncertainty() {
        val mask = maskFromPolyline(
            listOf(
                HorizonPoint(350.0, 10.0),
                HorizonPoint(10.0, 30.0),
            ),
        )
        assertClose(20.0, sampleMask(mask, 0.0), 1e-6)
        assertClose(15.0, sampleMask(mask, 355.0), 1e-6)
        assertClose(25.0, sampleMask(mask, 5.0), 1e-6)
        assertTrue(sampleMask(mask, 180.0).isNaN())

        val box = boxFromBuilding(180.0, 40.0, 50.0, 50.0, 20.0)
        val u = windowDirectSunWithUncertainty(
            maskFromBoxes(listOf(box)),
            windowNormalAzDeg = 180.0,
            latDeg = bjLat,
            lonDeg = bjLon,
            tzOffsetMinutes = bjTz,
            localDate = LocalDateYmd(2026, 12, 22),
            elDeltaDeg = 2.0,
            azDeltaDeg = 5.0,
        )
        assertTrue(u.minTotalMinutes <= u.nominal.totalMinutes)
        assertTrue(u.nominal.totalMinutes <= u.maxTotalMinutes)
    }

    @Test
    fun panoramaSkylineDetection() {
        val buildingTopEl = atan((54.0 - 24.9) / 60.0) * 180.0 / PI
        val photos = listOf(-45.0, 0.0, 45.0).map { yaw -> renderVirtualBuildingPhoto(yaw, buildingTopEl) }
        val config = PanoConfig(width = 400, height = 140)
        val pano = stitchPanorama(photos, config)
        val skyline = detectSkyline(pano, config)
        val mask = skylineColsToHorizonMask(skyline, config, azOffsetDeg = 0.0)
        for (relAz in -40..40 step 5) {
            val el = sampleMask(mask, wrapDeg360(relAz.toDouble()))
            assertFalse("no mask at $relAz", el.isNaN())
            assertTrue("el $el at $relAz", abs(el - buildingTopEl) <= 0.5)
        }
    }

    @Test
    fun coverageIntervalsAndCapture() {
        val merged = mergeIntervals(
            listOf(
                -10.0 to 15.0,
                12.0 to 30.0,
                40.0 to 45.0,
            ),
        )
        assertEquals(2, merged.size)
        assertEquals(-10.0, merged[0].first, 1e-9)
        assertEquals(30.0, merged[0].second, 1e-9)

        val cov = Coverage()
        assertTrue(cov.shouldCapture(0.0, 60.0))
        assertFalse(cov.shouldCapture(0.0, 60.0))
        assertTrue(cov.shouldCapture(40.0, 60.0))
        assertFalse(cov.canFinish())
        assertFalse(cov.shouldAutoStop())
        cov.shouldCapture(-60.0, 60.0)
        cov.shouldCapture(60.0, 60.0)
        assertTrue(cov.canFinish())
        assertTrue(cov.shouldAutoStop())
        assertTrue(cov.coverageRatio() > 0.9)
    }

    /**
     * P1-6 可证伪金样回归：固定输入（北京 39.9N/116.4E，2026-12-22 冬至）钉住三个关键量，
     * 并给定窄容差，使「朝向 ±3° / 遮挡 ±2° / 时段 ±15min」的改动可被检出。
     * 金样值为当前算法口径下的输出；若算法或口径变更，必须显式更新这些数值。
     */
    @Test
    fun goldenSamples_orientationOcclusionAndTimeBands() {
        val date = LocalDateYmd(2026, 12, 22)
        val flat = createEmptyMask(0.0)
        fun minutes(az: Double, mask: com.luopan.sky.engine.HorizonMask, inc: Double, el: Double): Double =
            windowDirectSun(
                mask = mask,
                windowNormalAzDeg = az,
                latDeg = bjLat,
                lonDeg = bjLon,
                tzOffsetMinutes = bjTz,
                localDate = date,
                stepMinutes = 1,
                maxIncidenceDeg = inc,
                minSunElDeg = el,
            ).totalMinutes

        // 金样 1：朝向 ±3°。南向室内窗（75°/5°）冬至 488 分钟；东向窗对朝向敏感，
        // 每向正南偏 3° 增加约 12 分钟、向正北偏 3° 减少约 13 分钟。
        val southIndoor = minutes(180.0, flat, 75.0, 5.0)
        assertClose(488.0, southIndoor, 2.0)
        val east = minutes(90.0, flat, 75.0, 5.0)
        val eastTowardSouth = minutes(93.0, flat, 75.0, 5.0)
        val eastTowardNorth = minutes(87.0, flat, 75.0, 5.0)
        assertClose(185.0, east, 3.0)
        assertTrue(east < eastTowardSouth)
        assertTrue(eastTowardNorth < east)
        assertTrue("±3° 敏感性应在 8~20 分钟", (eastTowardSouth - east) in 8.0..20.0)
        assertTrue("±3° 敏感性应在 8~20 分钟", (east - eastTowardNorth) in 8.0..20.0)

        // 金样 2：遮挡 ±2°。同一南向 135°~225° 楼栋，抬高 2° 使冬至直射由 242 降至 155 分钟。
        val e10 = atan((54.0 - 24.9) / 60.0) * 180.0 / PI
        val blocked10 = minutes(180.0, maskFromBoxes(listOf(HorizonBox(135.0, 225.0, e10))), 90.0, 0.0)
        val blocked12 = minutes(180.0, maskFromBoxes(listOf(HorizonBox(135.0, 225.0, e10 + 2.0))), 90.0, 0.0)
        assertClose(242.0, blocked10, 2.0)
        assertClose(155.0, blocked12, 2.0)
        assertTrue("遮挡抬高 2° 应显著减少直射", (blocked10 - blocked12) in 80.0..95.0)

        // 金样 3：时段 ±15min。南向开阔冬至直射段本地时钟约 07:38–16:48，正午必在其中。
        val res = windowDirectSun(flat, 180.0, bjLat, bjLon, bjTz, date, 1, null, UnknownMaskPolicy.OPEN, null, 90.0, 0.0)
        assertClose(550.0, res.totalMinutes, 2.0)
        assertEquals(1, res.intervals.size)
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC"))
        cal.set(2026, 11, 22, 0, 0, 0)
        cal.set(Calendar.MILLISECOND, 0)
        val dayStart = cal.timeInMillis - bjTz * 60_000L
        val startMin = (res.intervals.first().first - dayStart) / 60_000.0
        val endMin = (res.intervals.first().second - dayStart) / 60_000.0
        assertClose(458.0, startMin, 15.0)
        assertClose(1008.0, endMin, 15.0)
        assertTrue("正午应落在直射段内", 720.0 in startMin..endMin)
    }

    @Test
    fun anchorCalculations() {
        val absDirs = listOf(azElToVec(90.0, 0.0), azElToVec(95.0, 10.0))
        val gameDirs = listOf(azElToVec(80.0, 0.0), azElToVec(86.0, 8.0))
        val mag = anchorFromMagnetic(absDirs, gameDirs, declinationDeg = -5.0, magAccuracy = 3.0)
        assertEquals("magnetic", mag.source)
        assertEquals(5.0, mag.azDeltaDeg, 1e-9)

        val sun = sunHorizontal(cstUtcMs(2026, 12, 22), bjLat, bjLon)
        val sunAnchor = anchorFromSunClick(sun, clickedRelAzDeg = 170.0, clickedRelElDeg = sun.altitudeDeg)
        assertEquals(0.5, sunAnchor.azDeltaDeg, 1e-9)
        assertFalse(sunAnchor.elWarning)
    }

    private fun renderVirtualBuildingPhoto(centerYawDeg: Double, buildingTopEl: Double): PhotoPixels {
        val width = 800
        val height = 450
        val forward = azElToVec(centerYawDeg, 0.0)
        val up = Vec3(0.0, 0.0, 1.0)
        val right = normalize(cross(forward, up))
        val view = PinholeView(
            hfovDeg = 65.0,
            vfovDeg = 56.0,
            width = width,
            height = height,
            forward = forward,
            right = right,
            up = up,
        )
        val argb = IntArray(width * height)
        val sky = 0xFF87CEEB.toInt()
        val building = 0xFF555555.toInt()
        for (v in 0 until height) {
            for (u in 0 until width) {
                val dir = pixelToDir(view, u.toDouble(), v.toDouble())
                val azOff = kotlin.math.atan2(dot(dir, right), dot(dir, forward)) * 180.0 / PI
                val el = vecToAzEl(dir).elDeg
                val color = if (abs(azOff) <= 50.0 && el in 0.0..buildingTopEl) building else sky
                argb[v * width + u] = color
            }
        }
        return PhotoPixels(width, height, argb, view)
    }

    private fun rotationMatrixRxDeg(deg: Double): FloatArray {
        val a = deg * PI / 180.0
        val c = cos(a).toFloat()
        val s = sin(a).toFloat()
        return floatArrayOf(
            1f, 0f, 0f,
            0f, c, -s,
            0f, s, c,
        )
    }

    private fun multiplyMat3(a: FloatArray, b: FloatArray): FloatArray {
        val out = FloatArray(9)
        for (row in 0..2) {
            for (col in 0..2) {
                var sum = 0f
                for (k in 0..2) {
                    sum += a[row * 3 + k] * b[k * 3 + col]
                }
                out[row * 3 + col] = sum
            }
        }
        return out
    }
}
package com.luopan.sky

import com.luopan.sky.engine.PanoConfig
import com.luopan.sky.engine.SEG_BUILDING
import com.luopan.sky.engine.SEG_SKY
import com.luopan.sky.engine.SightingPoint
import com.luopan.sky.engine.anchorFromMagneticRelative
import com.luopan.sky.engine.azElToVec
import com.luopan.sky.engine.circularMeanAzDeg
import com.luopan.sky.engine.fillUnmeasuredSkylineEdges
import com.luopan.sky.engine.isOutdoorDaylight
import com.luopan.sky.engine.rotateAroundZCwVec
import com.luopan.sky.engine.skylineColsFromSightingPoints
import com.luopan.sky.engine.skylineFromSegMap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone
import kotlin.math.abs

class IndoorSightingTest {
    private val bjLat = 39.9
    private val bjLon = 116.4

    @Test
    fun anchorFromMagneticRelative_withNonZeroYaw0_returnsTrueSouth() {
        val yaw0GameDeg = 120.0
        val trueAz = 180.0
        val absForward = azElToVec(trueAz, 10.0)
        // Camera starts pointing along yaw0GameDeg in game coordinates
        val gameForward = azElToVec(yaw0GameDeg, 10.0)

        val anchor = anchorFromMagneticRelative(
            absForwardDirs = listOf(absForward),
            gameForwardDirs = listOf(gameForward),
            yaw0GameDeg = yaw0GameDeg,
            declinationDeg = 0.0,
            magAccuracy = 3.0,
        )
        assertTrue("expected ~180 got ${anchor.azOffsetDeg}", abs(anchor.azOffsetDeg - 180.0) < 0.01)

        // Second frame turned +30° clockwise from yaw0: abs = 210°, game = 150°
        val anchor2 = anchorFromMagneticRelative(
            absForwardDirs = listOf(absForward, azElToVec(210.0, 12.0)),
            gameForwardDirs = listOf(gameForward, azElToVec(150.0, 12.0)),
            yaw0GameDeg = yaw0GameDeg,
            declinationDeg = 0.0,
            magAccuracy = 3.0,
        )
        assertTrue("expected ~180 got ${anchor2.azOffsetDeg}", abs(anchor2.azOffsetDeg - 180.0) < 0.01)

        val rotated = rotateAroundZCwVec(gameForward, -yaw0GameDeg)
        assertTrue(rotated.y > 0.9)
    }

    @Test
    fun skylineColsFromSightingPoints_singleAndMultiPointInterpolatesAndHoldsEdges() {
        val config = PanoConfig(width = 200, azMinDeg = -100.0, azMaxDeg = 100.0)
        val pts = listOf(
            SightingPoint(trueAzDeg = 150.0, elDeg = 10.0),
            SightingPoint(trueAzDeg = 210.0, elDeg = 30.0),
        )
        val normal = circularMeanAzDeg(pts.map { it.trueAzDeg })
        assertEquals(180.0, normal, 0.01)

        val cols = skylineColsFromSightingPoints(pts, normal, config)
        assertEquals(10.0, cols[0], 0.01)
        assertEquals(30.0, cols[199], 0.01)
        assertEquals(20.0, cols[100], 0.6)
    }

    @Test
    fun fillUnmeasuredSkylineEdges_extrapolatesSidesSmoothly() {
        val raw = DoubleArray(10) { Double.NaN }
        raw[3] = 14.0
        raw[4] = 18.0
        raw[6] = 22.0
        val filled = fillUnmeasuredSkylineEdges(raw)
        assertEquals(14.0, filled[0], 0.001)
        assertEquals(14.0, filled[2], 0.001)
        assertEquals(20.0, filled[5], 0.001)
        assertEquals(22.0, filled[9], 0.001)
    }

    @Test
    fun skylineFromSegMap_ignoresIndoorSideWallsAndLowCeilingBelow28Deg() {
        val config = PanoConfig(width = 200, height = 140, azMinDeg = -100.0, azMaxDeg = 100.0, elMinDeg = -10.0, elMaxDeg = 60.0)
        val mapW = config.width
        val mapH = config.height
        val classMap = ByteArray(mapW * mapH) { SEG_BUILDING }
        val coverage = BooleanArray(mapW * mapH) { true }

        // Only middle window opening [60..140] sees sky from el=16..24 (interior ceiling appears above at 24° < 28°)
        for (col in 60 until 140) {
            for (row in 0 until mapH) {
                val el = config.elMaxDeg - (row + 0.5) / mapH * (config.elMaxDeg - config.elMinDeg)
                classMap[row * mapW + col] = if (el in 16.0..24.0) SEG_SKY else SEG_BUILDING
            }
        }

        val res = skylineFromSegMap(classMap, mapW, mapH, coverage, config)
        // Outer indoor side walls should remain NaN (unmeasured), not forced to 60 deg
        assertTrue(res.skylineCols[10].isNaN())
        assertTrue(res.skylineCols[190].isNaN())
        // Low interior window top (< 28 deg) should not trigger outdoor balcony overhang
        assertFalse(res.hasOverheadBlock)
        // Center outdoor skyline should read ~16 deg
        assertTrue(abs(res.skylineCols[100] - 16.0) < 1.5)
    }

    @Test
    fun isOutdoorDaylight_trueAtBeijingNoonFalseAtNight() {
        val noonCal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            set(2026, Calendar.DECEMBER, 9, 4, 0, 0) // 12:00 CST
        }
        val nightCal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            set(2026, Calendar.DECEMBER, 9, 12, 0, 0) // 20:00 CST
        }
        assertTrue(isOutdoorDaylight(noonCal.timeInMillis, bjLat, bjLon))
        assertFalse(isOutdoorDaylight(nightCal.timeInMillis, bjLat, bjLon))
    }
}

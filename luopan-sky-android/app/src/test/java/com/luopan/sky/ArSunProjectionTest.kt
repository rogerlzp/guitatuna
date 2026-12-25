package com.luopan.sky

import com.luopan.sky.engine.CircularHeadingFilter
import com.luopan.sky.engine.azElToVec
import com.luopan.sky.engine.blendPostureHeading
import com.luopan.sky.engine.buildArCameraView
import com.luopan.sky.engine.projectArSunArcs
import com.luopan.sky.engine.tapeOffsetFraction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class ArSunProjectionTest {
    @Test
    fun tapeOffsetFraction_handlesWrapAround360() {
        val frac1 = tapeOffsetFraction(0.0, 355.0, 120.0)
        assertEquals(0.5 + 5.0 / 120.0, frac1, 1e-6)

        val frac2 = tapeOffsetFraction(355.0, 5.0, 120.0)
        assertEquals(0.5 - 10.0 / 120.0, frac2, 1e-6)
    }

    @Test
    fun blendPostureHeading_smoothWithoutGimbalFlipBetweenFlatAndUpright() {
        // Upright phone pointing camera forward due South (180°), el = 10°
        val uprightForward = azElToVec(180.0, 10.0)
        val uprightTop = azElToVec(180.0, 100.0)
        val upRes = blendPostureHeading(uprightForward, uprightTop)
        assertFalse(upRes.isFlatPosture)
        assertTrue(abs(upRes.headingDeg - 180.0) < 0.5)

        // Flat phone held horizontally, screen facing up (forward = down -Z), top edge due South (180°)
        val flatForward = azElToVec(0.0, -88.0)
        val flatTop = azElToVec(180.0, 2.0)
        val flatRes = blendPostureHeading(flatForward, flatTop)
        assertTrue(flatRes.isFlatPosture)
        assertTrue(abs(flatRes.headingDeg - 180.0) < 0.5)
    }

    @Test
    fun circularHeadingFilter_wrapsAcross359And1Smoothly() {
        val filter = CircularHeadingFilter()
        val a = filter.update(359.0, angularSpeedDegS = 0.0)
        assertEquals(359.0, a, 0.01)
        val b = filter.update(1.0, angularSpeedDegS = 35.0)
        // Must cross 0° directly, never pull toward 180°
        assertTrue("expected near 0/360 got $b", b <= 2.0 || b >= 358.0)
    }

    @Test
    fun projectArSunArcs_projectsBeijingWinterSunIntoSouthFacingView() {
        val view = buildArCameraView(
            trueAzDeg = 180.0,
            elDeg = 20.0,
            rollDeg = 0.0,
            hfovDeg = 70.0,
            vfovDeg = 90.0,
            widthPx = 1080,
            heightPx = 1920,
        )
        val arcs = projectArSunArcs(
            latDeg = 39.9,
            lonDeg = 116.4,
            tzOffsetMinutes = 480,
            year = 2026,
            view = view,
        )
        assertEquals(3, arcs.size)
        val winter = arcs.first { it.label == "冬至" }
        assertTrue(winter.points.isNotEmpty())
        val noonMarker = winter.hourMarkers.firstOrNull { it.minuteOfDay == 12 * 60 }
        assertTrue("expected winter 12:00 marker inside viewport", noonMarker != null)
        assertTrue(
            "expected noon X near center ~540 got ${noonMarker!!.x}",
            abs(noonMarker.x - 540f) < 120f,
        )
    }
}

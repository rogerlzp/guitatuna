package com.luopan.sky

import com.luopan.sky.engine.DaySunCache
import com.luopan.sky.engine.HorizonBox
import com.luopan.sky.engine.LocalDateYmd
import com.luopan.sky.engine.estimateFloorFromPressure
import com.luopan.sky.engine.maskFromBoxes
import com.luopan.sky.engine.sunHorizontal
import com.luopan.sky.engine.windowDirectSun
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.atan

class BarometerCalcTest {
    @Test
    fun estimateFloor_pressureDropAboutTenFloors() {
        val est = estimateFloorFromPressure(1013.25, 1009.70, baseFloor = 1, floorHeightM = 3.0)
        assertEquals(11, est.estimatedFloor)
        assertTrue(est.deltaHeightM in 28.0..32.0)
    }

    @Test
    fun estimateFloor_samePressureStaysGroundFloor() {
        val est = estimateFloorFromPressure(1013.25, 1013.25, baseFloor = 1)
        assertEquals(1, est.estimatedFloor)
        assertEquals(0.0, est.deltaHeightM, 1e-6)
    }

    @Test
    fun estimateFloor_higherPressureDoesNotGoBelowOne() {
        val est = estimateFloorFromPressure(1013.25, 1025.0, baseFloor = 1)
        assertEquals(1, est.estimatedFloor)
        assertTrue(est.deltaHeightM < 0.0)
    }

    @Test
    fun daySunCache_matchesPointwiseSunHorizontal() {
        val bjLat = 39.9
        val bjLon = 116.4
        val bjTz = 480
        val date = LocalDateYmd(2026, 12, 22)
        val el9 = atan((54.0 - 24.9) / 60.0) * 180.0 / PI
        val mask = maskFromBoxes(listOf(HorizonBox(135.0, 225.0, el9)))

        DaySunCache.clear()
        val cached = windowDirectSun(
            mask,
            windowNormalAzDeg = 180.0,
            latDeg = bjLat,
            lonDeg = bjLon,
            tzOffsetMinutes = bjTz,
            localDate = date,
            stepMinutes = 1,
        )

        val samples = DaySunCache.getDaySamples(bjLat, bjLon, bjTz, date, 1)
        for (i in samples.indices) {
            val m = i
            val startMs = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")).run {
                set(2026, 11, 22, 0, 0, 0)
                set(java.util.Calendar.MILLISECOND, 0)
                timeInMillis - bjTz * 60_000L
            }
            val slotStartMs = startMs + m * 60_000L
            val slotEndMs = startMs + kotlin.math.min(1440, m + 1) * 60_000L
            val sampleMs = (slotStartMs + slotEndMs) / 2
            val direct = sunHorizontal(sampleMs, bjLat, bjLon)
            assertEquals(direct.azimuthDeg, samples[i].azimuthDeg, 1e-9)
            assertEquals(direct.altitudeDeg, samples[i].altitudeDeg, 1e-9)
        }

        DaySunCache.clear()
        val cachedAgain = windowDirectSun(
            mask,
            windowNormalAzDeg = 180.0,
            latDeg = bjLat,
            lonDeg = bjLon,
            tzOffsetMinutes = bjTz,
            localDate = date,
            stepMinutes = 1,
        )
        assertEquals(cached.totalMinutes, cachedAgain.totalMinutes, 1e-9)
        assertEquals(cached.intervals.size, cachedAgain.intervals.size)
    }
}
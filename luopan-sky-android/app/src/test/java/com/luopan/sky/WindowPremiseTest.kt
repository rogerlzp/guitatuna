package com.luopan.sky

import com.luopan.sky.engine.GLASS_MIN_SUN_EL_DEG
import com.luopan.sky.engine.GLASS_SURFACE_INCIDENCE_DEG
import com.luopan.sky.engine.INDOOR_EFFECTIVE_INCIDENCE_DEG
import com.luopan.sky.engine.INDOOR_MIN_SUN_EL_DEG
import com.luopan.sky.engine.LocalDateYmd
import com.luopan.sky.engine.PremiseTier
import com.luopan.sky.engine.UnknownMaskPolicy
import com.luopan.sky.engine.cardinalDirectionText
import com.luopan.sky.engine.createEmptyMask
import com.luopan.sky.engine.evaluateWindowAstronomicalPremise
import com.luopan.sky.engine.formatIntervalSegments
import com.luopan.sky.engine.formatPreciseDirectionText
import com.luopan.sky.engine.windowDirectSun
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WindowPremiseTest {
    private val shLat = 31.23
    private val shLon = 121.47
    private val shTz = 480

    @Test
    fun preciseDirectionText_distinguishesNorthBiasFromExactNorth() {
        assertEquals("正北", formatPreciseDirectionText(0.0))
        assertEquals("正北", formatPreciseDirectionText(355.0))
        assertEquals("北偏西 20°", formatPreciseDirectionText(340.0))
        assertEquals("北偏西 20°", cardinalDirectionText(340.0))
        assertEquals("西偏南 20°", formatPreciseDirectionText(250.0))
        assertEquals("东偏北 20°", formatPreciseDirectionText(70.0))
        assertEquals("正南", formatPreciseDirectionText(180.0))
        assertEquals("东南", formatPreciseDirectionText(135.0))
    }

    @Test
    fun formatIntervalSegments_keepsDisjointSegmentsSeparate() {
        val base = 1_782_000_000_000L // exact multiple of hour
        val intervals = listOf(
            base + 5 * 3600_000L + 10 * 60_000L to base + 6 * 3600_000L + 5 * 60_000L,
            base + 17 * 3600_000L + 40 * 60_000L to base + 18 * 3600_000L + 45 * 60_000L,
        )
        val formatted = formatIntervalSegments(intervals, 0)
        assertTrue(formatted.contains("、"))
        val parts = formatted.split("、")
        assertEquals(2, parts.size)
        assertTrue(parts[0].contains("–"))
        assertTrue(parts[1].contains("–"))
    }

    @Test
    fun shanghaiNorthWindow_excludesObliqueGrazingAndReportsNoWinterSun() {
        val flat = createEmptyMask(0.0)
        val summerDate = LocalDateYmd(2026, 6, 21)

        val indoor = windowDirectSun(
            mask = flat,
            windowNormalAzDeg = 340.0,
            latDeg = shLat,
            lonDeg = shLon,
            tzOffsetMinutes = shTz,
            localDate = summerDate,
            stepMinutes = 1,
            unknownMaskPolicy = UnknownMaskPolicy.OPEN,
            maxIncidenceDeg = INDOOR_EFFECTIVE_INCIDENCE_DEG,
            minSunElDeg = INDOOR_MIN_SUN_EL_DEG,
        )
        val glass = windowDirectSun(
            mask = flat,
            windowNormalAzDeg = 340.0,
            latDeg = shLat,
            lonDeg = shLon,
            tzOffsetMinutes = shTz,
            localDate = summerDate,
            stepMinutes = 1,
            unknownMaskPolicy = UnknownMaskPolicy.OPEN,
            maxIncidenceDeg = GLASS_SURFACE_INCIDENCE_DEG,
            minSunElDeg = GLASS_MIN_SUN_EL_DEG,
        )

        assertTrue("Indoor cutoff must strip morning grazing: indoor=${indoor.totalMinutes}, glass=${glass.totalMinutes}", indoor.totalMinutes < glass.totalMinutes - 60.0)
        assertEquals(1, indoor.intervals.size) // only afternoon NW sun, morning ENE grazing eliminated

        val premise340 = evaluateWindowAstronomicalPremise(
            latDeg = shLat,
            lonDeg = shLon,
            tzOffsetMinutes = shTz,
            windowNormalAzDeg = 340.0,
            actualWinterMinutes = 0,
            actualSummerMinutes = indoor.totalMinutes.toInt(),
        )
        assertEquals("北偏西 20°", premise340.directionText)
        assertEquals(0, premise340.flatWinterMinutes)
        assertTrue(premise340.tier == PremiseTier.NO_WINTER_SUMMER_ONLY || premise340.tier == PremiseTier.ALL_YEAR_NONE_OR_EXTREME_OBLIQUE)

        // Exact North 0° in Shanghai: even stricter — sunrise/sunset barely touches 75° cone
        val premise0 = evaluateWindowAstronomicalPremise(
            latDeg = shLat,
            lonDeg = shLon,
            tzOffsetMinutes = shTz,
            windowNormalAzDeg = 0.0,
            actualWinterMinutes = 0,
            actualSummerMinutes = 0,
        )
        assertEquals("正北", premise0.directionText)
        assertEquals(0, premise0.flatWinterMinutes)
        assertEquals(0, premise0.flatEquinoxMinutes)
    }

    @Test
    fun shanghaiSouthWindow_hasAbundantWinterPremiseAndNotCollapsed() {
        val premise = evaluateWindowAstronomicalPremise(
            latDeg = shLat,
            lonDeg = shLon,
            tzOffsetMinutes = shTz,
            windowNormalAzDeg = 180.0,
            actualWinterMinutes = 180,
            actualSummerMinutes = 240,
        )
        assertEquals("正南", premise.directionText)
        assertEquals(PremiseTier.SUNNY_ALL_YEAR, premise.tier)
        assertTrue(premise.flatWinterMinutes >= 400)
        assertFalse(premise.collapseSecondaryChartsByDefault)
        assertTrue(premise.outdoorImpactHint?.contains("180") == true)
    }

    @Test
    fun premiseTexts_containZeroForbiddenWords() {
        val forbidden = listOf(
            "\u7f57\u76d8",
            "\u98ce\u6c34",
            "\u5409",
            "\u51f6",
            "\u8fbe\u6807",
            "\u5065\u5eb7",
            "\u52a9\u7720",
            "\u8865\u9499",
            "\u7ef4\u751f\u7d20",
        )
        for (az in listOf(0.0, 20.0, 90.0, 180.0, 250.0, 340.0)) {
            val premise = evaluateWindowAstronomicalPremise(shLat, shLon, shTz, az, actualWinterMinutes = 0, actualSummerMinutes = 0)
            val blob = "${premise.directionText} ${premise.headline} ${premise.explanation} ${premise.outdoorImpactHint.orEmpty()}"
            for (word in forbidden) {
                assertFalse("Found forbidden word in $blob", blob.contains(word))
            }
        }
    }
}

package com.luopan.sky

import com.luopan.sky.engine.SKY_ESTIMATE_DISCLAIMER
import com.luopan.sky.engine.buildDesensitizedHouseAiJson
import com.luopan.sky.engine.buildHouseComparisonSummary
import com.luopan.sky.engine.detectCrossWindowMagneticDrift
import com.luopan.sky.project.AnchorRecord
import com.luopan.sky.project.SkyCaptureProject
import com.luopan.sky.project.nextSuggestedRoomLabel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class HouseAnalysisTest {
    private fun makeWindowProject(
        id: String,
        roomLabel: String,
        azDeg: Double,
        anchorSource: String = "magnetic",
        skylineElDeg: Double = 10.0,
        hasTrees: Boolean = false,
    ): SkyCaptureProject {
        val w = 360
        return SkyCaptureProject(
            id = id,
            projectMode = "scan",
            createdAtUtcMs = 1797912000000L, // 2026-12-22
            latDeg = 39.9,
            lonDeg = 116.4,
            cityLabel = "北京",
            tzOffsetMinutes = 480,
            yaw0GameDeg = 0.0,
            startAbsForwardAzDeg = azDeg,
            hfovDeg = 70.0,
            vfovDeg = 52.0,
            photos = emptyList(),
            manualBuildings = emptyList(),
            skylineCols = DoubleArray(w) { skylineElDeg },
            skylineTrees = BooleanArray(w) { hasTrees && it in 150..200 },
            anchor = AnchorRecord(anchorSource, azDeg, if (anchorSource == "sun") 0.5 else 3.0, false),
            windowNormalAzDeg = azDeg,
            overhang = null,
            sunEvents = emptyList(),
            floor = 6,
            windowKind = "window",
            houseId = "house-1",
            houseName = "北京 19:00",
            roomLabel = roomLabel,
        )
    }

    @Test
    fun nextSuggestedRoomLabel_progressesThroughRooms() {
        val taken = mutableListOf<String>()
        assertEquals("客厅阳台", nextSuggestedRoomLabel(taken))
        taken.add("客厅阳台")
        assertEquals("主卧", nextSuggestedRoomLabel(taken))
        taken.add("主卧")
        assertEquals("次卧", nextSuggestedRoomLabel(taken))
        taken.add("次卧")
        assertEquals("书房", nextSuggestedRoomLabel(taken))
        taken.add("书房")
        assertEquals("厨房", nextSuggestedRoomLabel(taken))
        taken.add("厨房")
        assertEquals("其他窗", nextSuggestedRoomLabel(taken))
        taken.add("其他窗")
        assertEquals("窗户 7", nextSuggestedRoomLabel(taken))
    }

    @Test
    fun detectCrossWindowMagneticDrift_flagsOppositeWindowWith16DegError() {
        val southSun = makeWindowProject("w1", "客厅阳台", 180.0, anchorSource = "sun")
        val northDrifted = makeWindowProject("w2", "次卧", 16.0, anchorSource = "magnetic")

        val hints = detectCrossWindowMagneticDrift(listOf(southSun, northDrifted))
        assertEquals(1, hints.size)
        val hint = hints.first()
        assertEquals("w2", hint.targetProjectId)
        assertEquals(180.0, hint.expectedWallAngleDeg, 0.01)
        assertTrue(abs(hint.suggestedDeltaDeg - (-16.0)) < 0.01)
    }

    @Test
    fun detectCrossWindowMagneticDrift_ignoresCleanPerpendicularAndLargeDiagonal() {
        val south = makeWindowProject("w1", "客厅阳台", 180.0, anchorSource = "sun")
        val eastClean = makeWindowProject("w2", "主卧", 92.0, anchorSource = "magnetic")
        val diagonal = makeWindowProject("w3", "书房", 135.0, anchorSource = "magnetic")

        val hints = detectCrossWindowMagneticDrift(listOf(south, eastClean, diagonal))
        assertTrue(hints.isEmpty())
    }

    @Test
    fun buildHouseComparisonSummary_identifiesBrightestDarkestAndZeroForbiddenWords() {
        val living = makeWindowProject("w1", "客厅阳台", 180.0, anchorSource = "sun", skylineElDeg = 8.0)
        val bedroom = makeWindowProject("w2", "主卧", 135.0, anchorSource = "magnetic", skylineElDeg = 22.0, hasTrees = true)
        val northStudy = makeWindowProject("w3", "书房", 0.0, anchorSource = "magnetic", skylineElDeg = 12.0)

        val summary = buildHouseComparisonSummary("house-1", "望京 19:00", listOf(living, bedroom, northStudy))
        assertEquals(3, summary.windowCount)
        assertNotNull(summary.brightestWindow)
        assertNotNull(summary.darkestWindow)
        assertEquals("客厅阳台", summary.brightestWindow?.roomLabel)
        assertEquals("书房", summary.darkestWindow?.roomLabel)
        assertEquals(SKY_ESTIMATE_DISCLAIMER, summary.disclaimer)
        assertTrue(summary.brokerQuestions.isNotEmpty())

        val forbidden = Regex("[\u7f57\u76d8]|[\u98ce\u6c34]|\u5409|\u51f6|\u8fbe\u6807|\u5065\u5eb7|\u52a9\u7720|\u8865\u9499|\u7ef4\u751f\u7d20")
        val blob = buildString {
            append(summary.headline)
            summary.windows.forEach { append(it.roomLabel).append(it.directionText).append(it.mainBlockerText) }
            summary.brokerQuestions.forEach { append(it) }
            summary.driftHints.forEach { append(it.reason) }
            append(summary.disclaimer)
        }
        assertFalse(forbidden.containsMatchIn(blob))
    }

    @Test
    fun desensitizedHouseAiJson_excludesCoordinatesAndIncludesDisclaimer() {
        val living = makeWindowProject("w1", "客厅阳台", 180.0, anchorSource = "sun", skylineElDeg = 10.0)
        val summary = buildHouseComparisonSummary("house-1", "望京 19:00", listOf(living))
        val json = buildDesensitizedHouseAiJson(summary, "北京", 6)

        assertTrue(json.contains("\"houseLabel\": \"套房档案\""))
        assertTrue(json.contains("\"roomLabel\": \"客厅阳台\""))
        assertTrue(json.contains(SKY_ESTIMATE_DISCLAIMER))
        assertFalse(json.contains("望京 19:00"))
        assertFalse(json.contains("39.9"))
        assertFalse(json.contains("116.4"))
    }
}

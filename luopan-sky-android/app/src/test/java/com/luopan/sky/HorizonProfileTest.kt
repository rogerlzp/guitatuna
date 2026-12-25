package com.luopan.sky

import com.luopan.sky.capture.CaptureMeasureMode
import com.luopan.sky.capture.CaptureSessionState
import com.luopan.sky.capture.OverhangPreset
import com.luopan.sky.engine.COL_STATE_INFERRED_EDGE
import com.luopan.sky.engine.COL_STATE_MEASURED_BLOCK
import com.luopan.sky.engine.COL_STATE_MEASURED_TREE
import com.luopan.sky.engine.COL_STATE_OPEN_CLEAR
import com.luopan.sky.engine.COL_STATE_UNKNOWN
import com.luopan.sky.engine.LocalDateYmd
import com.luopan.sky.engine.PanoConfig
import com.luopan.sky.engine.SightingPoint
import com.luopan.sky.engine.buildHorizonProfileFromSightings
import com.luopan.sky.engine.deriveColStates
import com.luopan.sky.engine.detectMagneticAnomaly
import com.luopan.sky.engine.skylineColsToHorizonMask
import com.luopan.sky.engine.windowDirectSun
import com.luopan.sky.project.AnchorRecord
import com.luopan.sky.project.ProjectStore
import com.luopan.sky.project.SkyCaptureProject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class HorizonProfileTest {
    private val bjLat = 39.9
    private val bjLon = 116.4
    private val bjTz = 480

    @Test
    fun openFrontWithRightSideBuilding_preservesMorningAndNoonSun() {
        val config = PanoConfig(width = 200, azMinDeg = -100.0, azMaxDeg = 100.0)
        // 南偏正南 180° 靠马路开阔，仅右前方 235°（相对 +55°）有高 30° 侧楼
        val sidePt = SightingPoint(trueAzDeg = 235.0, elDeg = 30.0, label = "右侧楼", tag = "block")
        val profile = buildHorizonProfileFromSightings(
            points = listOf(sidePt),
            windowNormalAzDeg = 180.0,
            hasClearBase = true,
            config = config,
        )

        // 正前方 (col=100, relAz=0°) 与左侧早晨 (col=55, relAz=-45°) 必须保持开阔 0.0°
        assertEquals(0.0, profile.skylineCols[100], 0.001)
        assertEquals(COL_STATE_OPEN_CLEAR, profile.colStates[100])
        assertEquals(0.0, profile.skylineCols[55], 0.001)
        assertEquals(COL_STATE_OPEN_CLEAR, profile.colStates[55])

        // 右侧 +55° (col ~ 155) 必须准确升起至 ~30°
        assertTrue(abs(profile.skylineCols[155] - 30.0) < 1.0)
        assertEquals(COL_STATE_MEASURED_BLOCK, profile.colStates[155])

        // 验证冬季上午+正午日照不被侧楼吞噬
        val mask = skylineColsToHorizonMask(profile.skylineCols, config, 180.0)
        val res = windowDirectSun(mask, 180.0, bjLat, bjLon, bjTz, LocalDateYmd(2026, 12, 22), stepMinutes = 1)
        // 纯开阔基准下北京正南冬至约 9 小时（~540 分）；仅右侧 +55° 遮挡应仍保留 >= 360 分钟（含上午与正午）
        assertTrue("expected >=360 min got ${res.totalMinutes}", res.totalMinutes >= 360.0)
    }

    @Test
    fun pureOpenFront_setsZeroDegAndOpenClearState() {
        val config = PanoConfig(width = 100)
        val profile = buildHorizonProfileFromSightings(
            points = emptyList(),
            windowNormalAzDeg = 180.0,
            hasClearBase = true,
            config = config,
        )
        assertTrue(profile.skylineCols.all { it == 0.0 })
        assertTrue(profile.colStates.all { it == COL_STATE_OPEN_CLEAR })
    }

    @Test
    fun deriveColStates_matchesLegacySkylineWithoutRegression() {
        val cols = doubleArrayOf(Double.NaN, 15.0, 22.0, Double.NaN)
        val trees = booleanArrayOf(false, false, true, false)
        val states = deriveColStates(cols, trees)

        assertEquals(COL_STATE_UNKNOWN, states[0])
        assertEquals(COL_STATE_MEASURED_BLOCK, states[1])
        assertEquals(COL_STATE_MEASURED_TREE, states[2])
        assertEquals(COL_STATE_UNKNOWN, states[3])

        val pureCols = buildHorizonProfileFromSightings(
            points = listOf(SightingPoint(180.0, 15.0, tag = "block")),
            windowNormalAzDeg = 180.0,
            hasClearBase = false,
            config = PanoConfig(width = 100),
        )
        assertEquals(COL_STATE_INFERRED_EDGE, pureCols.colStates[0])
        assertEquals(COL_STATE_MEASURED_BLOCK, pureCols.colStates[50])
    }

    @Test
    fun detectMagneticAnomaly_flagsHighFieldUnreliableAndGyroResidual() {
        assertFalse(detectMagneticAnomaly(48.0, 3, gyroDeltaDeg = 15.0, magDeltaDeg = 17.0).anomalous)
        assertTrue(detectMagneticAnomaly(18.0, 3).anomalous)
        assertTrue(detectMagneticAnomaly(82.0, 3).anomalous)
        assertTrue(detectMagneticAnomaly(48.0, 0).anomalous)
        assertTrue(detectMagneticAnomaly(48.0, 3, gyroDeltaDeg = 10.0, magDeltaDeg = 28.0).anomalous)
    }

    @Test
    fun captureSessionState_transitionsOpenFrontAndSideBlockCleanly() {
        var st = CaptureSessionState(mode = CaptureMeasureMode.SIGHT_OR_OPEN)
        assertFalse(st.canGenerateSightReport)
        assertEquals("前方开阔·出图", st.primaryActionLabel())

        st = st.markOpenFront(182.0, magAnomaly = false)
        assertTrue(st.canGenerateSightReport)
        assertTrue(st.hasPendingWork)
        assertEquals("生成日照报告", st.primaryActionLabel())
        assertEquals(182.0, st.resolvedNormalAzDeg(190.0), 0.001)

        st = st.addBlockPoint(SightingPoint(235.0, 28.0), magAnomaly = true)
        assertEquals(1, st.blockPoints.size)
        assertTrue(st.magAnomalySeen)

        st = st.withOverhang(OverhangPreset.MEDIUM)
        assertEquals(1.5, st.overhangPreset.record?.depthM ?: 0.0, 0.001)

        st = st.undoLastPoint()
        assertTrue(st.blockPoints.isEmpty())
        assertTrue(st.hasClearFrontBase)

        st = st.undoLastPoint()
        assertFalse(st.hasPendingWork)
        assertFalse(st.canGenerateSightReport)
    }

    @Test
    fun projectJson_roundTripAndLegacyBackCompat() {
        val pts = listOf(
            SightingPoint(180.0, 0.0, label = "前方开阔", tag = "clear"),
            SightingPoint(235.0, 28.0, label = "右侧楼", tag = "block"),
        )
        val config = PanoConfig(width = 100)
        val profile = buildHorizonProfileFromSightings(pts, 180.0, hasClearBase = true, config = config)
        val proj = SkyCaptureProject(
            id = "p-open-1",
            projectMode = "sight",
            createdAtUtcMs = 1797912000000L,
            latDeg = bjLat,
            lonDeg = bjLon,
            cityLabel = "北京",
            tzOffsetMinutes = bjTz,
            yaw0GameDeg = 0.0,
            startAbsForwardAzDeg = 180.0,
            hfovDeg = 70.0,
            vfovDeg = 52.0,
            photos = emptyList(),
            manualBuildings = emptyList(),
            skylineCols = profile.skylineCols,
            skylineTrees = BooleanArray(config.width) { false },
            anchor = AnchorRecord("sight", 180.0, 3.0, false),
            windowNormalAzDeg = 180.0,
            overhang = null,
            sunEvents = emptyList(),
            floor = 12,
            windowKind = "window",
            houseId = "h-1",
            houseName = "看房 20:00",
            roomLabel = "客厅阳台",
            sightingPoints = pts,
            colStates = profile.colStates,
            magAnomalyFlag = true,
        )
        val json = ProjectStore.serializeProjectJson(proj)
        val restored = ProjectStore.parseProjectJson(json, proj.id)
        assertEquals(2, restored.sightingPoints.size)
        assertTrue(restored.magAnomalyFlag)
        assertTrue(profile.colStates.contentEquals(restored.colStates))

        // Simulate legacy v0.2 JSON lacking sightingPoints, colStates, magAnomalyFlag, houseId
        json.remove("sightingPoints")
        json.remove("colStates")
        json.remove("magAnomalyFlag")
        json.remove("houseId")
        val legacy = ProjectStore.parseProjectJson(json, proj.id)
        assertTrue(legacy.sightingPoints.isEmpty())
        assertFalse(legacy.magAnomalyFlag)
        assertEquals(config.width, legacy.colStates.size)
        assertEquals(COL_STATE_MEASURED_BLOCK, legacy.colStates[50])
    }
}

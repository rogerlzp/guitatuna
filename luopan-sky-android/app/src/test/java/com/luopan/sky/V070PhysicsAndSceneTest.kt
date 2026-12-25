package com.luopan.sky

import com.luopan.sky.capture.OverhangPreset
import com.luopan.sky.engine.COL_STATE_OPEN_CLEAR
import com.luopan.sky.engine.LocalDateYmd
import com.luopan.sky.engine.OverhangSpec
import com.luopan.sky.engine.SCENE_INDOOR_WINDOW
import com.luopan.sky.engine.SCENE_OUTDOOR_OPEN
import com.luopan.sky.engine.SKY_ESTIMATE_DISCLAIMER
import com.luopan.sky.engine.UnknownMaskPolicy
import com.luopan.sky.engine.adjustFovForFillCenterCrop
import com.luopan.sky.engine.computeDecoupledCameraAzDeg
import com.luopan.sky.engine.createEmptyMask
import com.luopan.sky.engine.detectMagneticAnomaly
import com.luopan.sky.engine.evaluateWindowAstronomicalPremise
import com.luopan.sky.engine.isOutdoorSouthCoverageMissing
import com.luopan.sky.engine.panoConfigForScene
import com.luopan.sky.engine.sampleMask
import com.luopan.sky.engine.sceneCutoffs
import com.luopan.sky.engine.sceneTypeLabel
import com.luopan.sky.engine.skylineColsToHorizonMask
import com.luopan.sky.engine.windowDirectSun
import com.luopan.sky.engine.windowDirectSunWithUncertainty
import com.luopan.sky.project.AnchorRecord
import com.luopan.sky.project.ProjectStore
import com.luopan.sky.project.SkyCaptureProject
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class V070PhysicsAndSceneTest {

    @Test
    fun overhangPreset_preservesBeijingAndShanghaiWinterNoonSun() {
        val medium = OverhangPreset.MEDIUM.record!!
        val oh = OverhangSpec(medium.depthM, medium.heightAboveM)
        val flat = createEmptyMask(0.0)
        val bjWinter = LocalDateYmd(2026, 12, 22)

        val bjSun = windowDirectSun(
            mask = flat,
            windowNormalAzDeg = 180.0,
            latDeg = 39.9,
            lonDeg = 116.4,
            tzOffsetMinutes = 480,
            localDate = bjWinter,
            stepMinutes = 1,
            overhang = oh,
            unknownMaskPolicy = UnknownMaskPolicy.OPEN,
            maxIncidenceDeg = 75.0,
            minSunElDeg = 5.0,
        )
        val shSun = windowDirectSun(
            mask = flat,
            windowNormalAzDeg = 180.0,
            latDeg = 31.23,
            lonDeg = 121.47,
            tzOffsetMinutes = 480,
            localDate = bjWinter,
            stepMinutes = 1,
            overhang = oh,
            unknownMaskPolicy = UnknownMaskPolicy.OPEN,
            maxIncidenceDeg = 75.0,
            minSunElDeg = 5.0,
        )

        assertTrue("Expected Beijing winter noon sun under medium 1.5m overhang, got ${bjSun.totalMinutes}", bjSun.totalMinutes >= 240.0)
        assertTrue("Expected Shanghai winter noon sun under medium 1.5m overhang, got ${shSun.totalMinutes}", shSun.totalMinutes >= 240.0)
    }

    @Test
    fun outdoorOpen_northCamera_stillGetsFullSouthWinterSunAndFlagsMissingSouthCoverage() {
        val cfg = panoConfigForScene(SCENE_OUTDOOR_OPEN)
        assertEquals(-180.0, cfg.azMinDeg, 0.01)
        assertEquals(180.0, cfg.azMaxDeg, 0.01)
        assertEquals(90.0, cfg.elMaxDeg, 0.01)

        // Indoor-only horizon covering [-100, +100] around North (0°) leaves South (180°) unmeasured!
        val narrowCfg = panoConfigForScene(SCENE_INDOOR_WINDOW)
        val northOnlyCols = DoubleArray(narrowCfg.width) { 5.0 }
        val northOnlyStates = ByteArray(narrowCfg.width) { COL_STATE_OPEN_CLEAR }
        val missing = isOutdoorSouthCoverageMissing(
            sceneType = SCENE_OUTDOOR_OPEN,
            latDeg = 31.23,
            skylineCols = northOnlyCols,
            colStates = northOnlyStates,
            anchorAzOffsetDeg = 0.0,
            config = narrowCfg,
        )
        assertTrue("Outdoor mode aiming North only must warn that South is unmeasured", missing)

        val premise = evaluateWindowAstronomicalPremise(
            latDeg = 31.23,
            lonDeg = 121.47,
            tzOffsetMinutes = 480,
            windowNormalAzDeg = 0.0, // camera pointed North
            sceneType = SCENE_OUTDOOR_OPEN,
            outdoorSouthMissing = missing,
        )
        assertTrue("Outdoor 360 flat winter sun must be large despite North camera: ${premise.flatWinterMinutes}", premise.flatWinterMinutes >= 500)
        assertFalse(premise.collapseSecondaryChartsByDefault)
        assertTrue(premise.outdoorImpactHint?.contains("南") == true)
    }

    @Test
    fun decoupledGyroLock_pansCameraToSideBuildingWithoutMovingWindowNormal() {
        val lockedWindowNormal = 180.0 // South
        val gameYawAtLock = 42.0
        // User pans 38° clockwise right toward WSW side building in gyro coordinates
        val camAz = computeDecoupledCameraAzDeg(
            lockedWindowNormalAzDeg = lockedWindowNormal,
            gameYawAtLockDeg = gameYawAtLock,
            currentGameYawDeg = 80.0,
            manualBiasDeg = 0.0,
        )
        assertEquals(218.0, camAz, 0.001)

        // Wrap-around across 350° -> 20° (+30°)
        val camAzWrap = computeDecoupledCameraAzDeg(
            lockedWindowNormalAzDeg = 350.0,
            gameYawAtLockDeg = 350.0,
            currentGameYawDeg = 20.0,
            manualBiasDeg = -5.0,
        )
        assertEquals(15.0, camAzWrap, 0.001)
    }

    @Test
    fun uncertaintyShift_rotatesWindowNormalAndMaskRigidlyTogether() {
        // West-facing facade (270°) with open sky: rigid azimuth uncertainty +-10° shifts symmetric west-facing day sun minimally,
        // whereas fixed windowNormal + shifted mask would distort asymmetric blockage.
        // Test explicit symmetry: at flat 0° horizon, rotating normal+mask together by +-dAz keeps winter minutes essentially equal across az- and az+ for a single side block at fixed relative offset.
        val flat = createEmptyMask(0.0)
        val u = windowDirectSunWithUncertainty(
            mask = flat,
            windowNormalAzDeg = 180.0,
            latDeg = 31.23,
            lonDeg = 121.47,
            tzOffsetMinutes = 480,
            localDate = LocalDateYmd(2026, 12, 22),
            stepMinutes = 1,
            unknownMaskPolicy = UnknownMaskPolicy.OPEN,
            elDeltaDeg = 0.0,
            azDeltaDeg = 15.0,
            maxIncidenceDeg = 75.0,
            minSunElDeg = 5.0,
        )
        val azMinus = u.scenarios.first { it.label.startsWith("-az") }.result.totalMinutes
        val azPlus = u.scenarios.first { it.label.startsWith("+az") }.result.totalMinutes
        // At 180° (solar noon symmetric), +-15° around 180° (165° vs 195°) must give nearly identical daylight on flat horizon
        assertTrue("Symmetric azimuth perturbation should yield close totals: $azMinus vs $azPlus", abs(azMinus - azPlus) <= 10.0)
    }

    @Test
    fun adjustFovForFillCenterCrop_shrinksHorizontalFovForPortrait20By9() {
        // Sensor portrait buffer 3:4 (aspect 0.75) inside 9:20 portrait screen (aspect 0.45)
        val (h, v) = adjustFovForFillCenterCrop(
            sensorHfovDeg = 56.0,
            sensorVfovDeg = 70.0,
            bufferAspectWOverH = 0.75,
            viewWidthPx = 1080,
            viewHeightPx = 2400,
        )
        assertTrue("Expected cropped HFOV < 56°, got $h", h in 30.0..42.0)
        assertEquals(70.0, v, 0.01)
    }

    @Test
    fun detectMagneticAnomaly_catches3dDipAngleDeviationEvenAtNormalFieldStrength() {
        // Normal field strength (~48 µT) & high accuracy (3), zero gyro motion, yet transverse rebar tilts dip by 20°
        val clean = detectMagneticAnomaly(
            magFieldUt = 48.0,
            magAccuracy = 3,
            expectedFieldUt = 49.0,
            measuredDipDeg = 46.0,
            expectedDipDeg = 46.5,
        )
        assertFalse(clean.anomalous)

        val dipSkewed = detectMagneticAnomaly(
            magFieldUt = 48.0,
            magAccuracy = 3,
            expectedFieldUt = 49.0,
            measuredDipDeg = 25.0,
            expectedDipDeg = 46.5,
        )
        assertTrue(dipSkewed.anomalous)
        assertTrue(dipSkewed.reason?.contains("倾角") == true)
    }

    @Test
    fun projectJson_legacyArchiveWithoutV070Fields_parsesSafelyAndRoundTripsNewFields() {
        val legacyJson = JSONObject()
            .put("schema", "luopan.sky.capture/1")
            .put("id", "legacy-1")
            .put("projectMode", "open_front")
            .put("createdAtUtcMs", 1700000000000L)
            .put("latDeg", 31.23)
            .put("lonDeg", 121.47)
            .put("cityLabel", "上海")
            .put("tzOffsetMinutes", 480)
            .put("skylineCols", JSONArray(List(100) { 2.0 }))
            .put("windowNormalAzDeg", 180.0)
        val parsedLegacy = ProjectStore.parseProjectJson(legacyJson, "legacy-1")
        assertEquals(SCENE_INDOOR_WINDOW, parsedLegacy.sceneType)
        assertEquals("coupled_camera", parsedLegacy.windowNormalSource)
        assertEquals(-100.0, parsedLegacy.panoAzMinDeg, 0.01)
        assertEquals(60.0, parsedLegacy.panoElMaxDeg, 0.01)

        val v070 = SkyCaptureProject(
            id = "v070-1",
            projectMode = "open_front",
            createdAtUtcMs = 1797912000000L,
            latDeg = 31.23,
            lonDeg = 121.47,
            cityLabel = "上海",
            tzOffsetMinutes = 480,
            yaw0GameDeg = 10.0,
            startAbsForwardAzDeg = 198.0,
            hfovDeg = 70.0,
            vfovDeg = 52.0,
            photos = emptyList(),
            manualBuildings = emptyList(),
            skylineCols = DoubleArray(1440) { 0.0 },
            skylineTrees = BooleanArray(1440) { false },
            upperCols = DoubleArray(1440) { Double.NaN },
            anchor = AnchorRecord("sight", 198.0, 3.0, false),
            windowNormalAzDeg = 180.0,
            overhang = null,
            sunEvents = emptyList(),
            sceneType = SCENE_OUTDOOR_OPEN,
            windowNormalSource = "sill_align",
            cameraToWindowYawDeg = 18.0,
            panoAzMinDeg = -180.0,
            panoAzMaxDeg = 180.0,
            panoElMaxDeg = 90.0,
        )
        val roundTripped = ProjectStore.parseProjectJson(ProjectStore.serializeProjectJson(v070), "v070-1")
        assertEquals(v070, roundTripped)
        assertEquals(18.0, roundTripped.cameraToWindowYawDeg, 0.01)
        assertEquals("sill_align", roundTripped.windowNormalSource)
    }

    @Test
    fun v070SceneCopy_containsZeroForbiddenWords() {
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
        for (st in com.luopan.sky.engine.ALL_SCENE_TYPES) {
            val premise = evaluateWindowAstronomicalPremise(
                latDeg = 31.23,
                lonDeg = 121.47,
                tzOffsetMinutes = 480,
                windowNormalAzDeg = 340.0,
                sceneType = st,
                outdoorSouthMissing = (st == SCENE_OUTDOOR_OPEN),
            )
            val cutoffs = sceneCutoffs(st, glassSurfaceOverride = false)
            assertTrue(cutoffs.first > 0.0)
            val textBlob = "${sceneTypeLabel(st)} ${premise.headline} ${premise.explanation} ${premise.outdoorImpactHint.orEmpty()} $SKY_ESTIMATE_DISCLAIMER"
            for (word in forbidden) {
                assertFalse("Found forbidden word $word in $textBlob", textBlob.contains(word))
            }
        }
    }

    @Test
    fun outdoorOpen_skylineColsToHorizonMask_hasNoWrapSeamNaNHoleAt180() {
        val cfg = panoConfigForScene(SCENE_OUTDOOR_OPEN)
        assertEquals(400, cfg.height)
        val openCols = DoubleArray(cfg.width) { 2.0 }
        val mask = skylineColsToHorizonMask(openCols, cfg, azOffsetDeg = 0.0)
        // Exact due South (180.0°) and wrap seam adjacent azimuths must NOT be Double.NaN
        for (az in listOf(179.5, 179.75, 180.0, 180.25, 180.5)) {
            val v = sampleMask(mask, az)
            assertFalse("Mask must not contain NaN at az=$az", v.isNaN())
            assertEquals(2.0, v, 0.01)
        }
    }

    @Test
    fun toPanoConfig_matchesStitchedHeight400ForV070And350ForLegacy() {
        val base = SkyCaptureProject(
            id = "h-test",
            projectMode = "scan",
            createdAtUtcMs = 1797912000000L,
            latDeg = 31.23,
            lonDeg = 121.47,
            cityLabel = "上海",
            tzOffsetMinutes = 480,
            yaw0GameDeg = 0.0,
            startAbsForwardAzDeg = 180.0,
            hfovDeg = 70.0,
            vfovDeg = 52.0,
            photos = emptyList(),
            manualBuildings = emptyList(),
            skylineCols = DoubleArray(1440) { 0.0 },
            skylineTrees = BooleanArray(1440) { false },
            anchor = AnchorRecord("manual", 180.0, 3.0, false),
            windowNormalAzDeg = 180.0,
            overhang = null,
            sunEvents = emptyList(),
            sceneType = SCENE_OUTDOOR_OPEN,
            panoAzMinDeg = -180.0,
            panoAzMaxDeg = 180.0,
            panoElMaxDeg = 90.0,
        )
        assertEquals(400, base.toPanoConfig().height)
        assertEquals(1440, base.upperCols.size)

        val legacy = base.copy(
            skylineCols = DoubleArray(1000) { 0.0 },
            panoAzMinDeg = -100.0,
            panoAzMaxDeg = 100.0,
            panoElMaxDeg = 60.0,
        )
        assertEquals(350, legacy.toPanoConfig().height)
    }
}

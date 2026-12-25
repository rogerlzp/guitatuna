package com.luopan.sky

import com.luopan.sky.capture.CapturePose
import com.luopan.sky.capture.CapturedPhotoMeta
import com.luopan.sky.engine.GLAZING_DOUBLE_CLEAR
import com.luopan.sky.engine.GLAZING_DOUBLE_LOWE
import com.luopan.sky.engine.GLAZING_NONE
import com.luopan.sky.engine.GLAZING_SINGLE_CLEAR
import com.luopan.sky.engine.GLAZING_TRIPLE_LOWE
import com.luopan.sky.engine.LocalDateYmd
import com.luopan.sky.engine.NormalizedBox
import com.luopan.sky.engine.PanoConfig
import com.luopan.sky.engine.PhotoPixels
import com.luopan.sky.engine.PinholeView
import com.luopan.sky.engine.PreviewFitMode
import com.luopan.sky.engine.SCENE_INDOOR_WINDOW
import com.luopan.sky.engine.SCENE_OUTDOOR_OPEN
import com.luopan.sky.engine.Vec3
import com.luopan.sky.engine.computeGlazingSunSummary
import com.luopan.sky.engine.computePreviewViewportProjection
import com.luopan.sky.engine.createEmptyMask
import com.luopan.sky.engine.estimateDistanceFromDoubleLine
import com.luopan.sky.engine.estimateDistanceFromSingleLine
import com.luopan.sky.engine.estimateWindowAreaFromDistance
import com.luopan.sky.engine.estimateWindowAreaFromHeightAnchor
import com.luopan.sky.engine.fresnelMultiPaneTransmittance
import com.luopan.sky.engine.glazingSpecFor
import com.luopan.sky.engine.roundAreaToHalfSqM
import com.luopan.sky.engine.stitchPanorama
import com.luopan.sky.engine.windowDirectSun
import com.luopan.sky.project.AnchorRecord
import com.luopan.sky.project.ProjectStore
import com.luopan.sky.project.SkyCaptureProject
import com.luopan.sky.project.WindowOverviewRecord
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs

class V080ZoomAreaGlazingTest {

    @Test
    fun polarizedFresnelGlazing_matchesIncidenceCurvesAndMonotonicity() {
        val single = glazingSpecFor(GLAZING_SINGLE_CLEAR)
        val doubleClear = glazingSpecFor(GLAZING_DOUBLE_CLEAR)
        val doubleLowE = glazingSpecFor(GLAZING_DOUBLE_LOWE)
        val tripleLowE = glazingSpecFor(GLAZING_TRIPLE_LOWE)

        val t0Single = fresnelMultiPaneTransmittance(0.0, single)
        val t60Single = fresnelMultiPaneTransmittance(60.0, single)
        val t75Single = fresnelMultiPaneTransmittance(75.0, single)
        val t82Single = fresnelMultiPaneTransmittance(82.2, single)
        val t90Single = fresnelMultiPaneTransmittance(90.0, single)

        val t0Double = fresnelMultiPaneTransmittance(0.0, doubleClear)
        val t60Double = fresnelMultiPaneTransmittance(60.0, doubleClear)
        val t75Double = fresnelMultiPaneTransmittance(75.0, doubleClear)
        val t0LowE = fresnelMultiPaneTransmittance(0.0, doubleLowE)
        val t0Triple = fresnelMultiPaneTransmittance(0.0, tripleLowE)

        assertTrue("0 deg single > 0.88: $t0Single", t0Single in 0.87..0.93)
        assertTrue("0 deg double > 0.78: $t0Double", t0Double in 0.77..0.85)
        assertTrue("0 deg double Low-E < 0.75: $t0LowE", t0LowE < t0Double && t0LowE in 0.62..0.75)
        assertTrue("triple Low-E < double Low-E: $t0Triple vs $t0LowE", t0Triple < t0LowE)
        assertTrue("grazing drop at 60/75/82.2", t0Single > t60Single && t60Single > t75Single && t75Single > t82Single)
        assertTrue("double grazing drops faster than single", t60Double < t60Single && t75Double < t75Single)
        assertEquals(0.0, t90Single, 1e-6)
        assertEquals(1.0, fresnelMultiPaneTransmittance(72.0, glazingSpecFor(GLAZING_NONE)), 1e-6)
    }

    @Test
    fun glazingSunSummary_keepsGeometricHoursFixedAndSeparatesBands() {
        val flat = createEmptyMask(0.0)
        val date = LocalDateYmd(2026, 12, 22)
        val southWin = windowDirectSun(
            mask = flat,
            windowNormalAzDeg = 180.0,
            latDeg = 31.23,
            lonDeg = 121.47,
            tzOffsetMinutes = 480,
            localDate = date,
        )
        assertTrue("Shanghai south winter sun > 300min", southWin.totalMinutes > 300.0)

        val noneSum = computeGlazingSunSummary(
            result = southWin,
            windowNormalAzDeg = 180.0,
            latDeg = 31.23,
            lonDeg = 121.47,
            tzOffsetMinutes = 480,
            localDate = date,
            glazingType = GLAZING_NONE,
            sceneType = SCENE_INDOOR_WINDOW,
        )
        val clearSum = computeGlazingSunSummary(
            result = southWin,
            windowNormalAzDeg = 180.0,
            latDeg = 31.23,
            lonDeg = 121.47,
            tzOffsetMinutes = 480,
            localDate = date,
            glazingType = GLAZING_DOUBLE_CLEAR,
            sceneType = SCENE_INDOOR_WINDOW,
        )
        val lowESum = computeGlazingSunSummary(
            result = southWin,
            windowNormalAzDeg = 180.0,
            latDeg = 31.23,
            lonDeg = 121.47,
            tzOffsetMinutes = 480,
            localDate = date,
            glazingType = GLAZING_TRIPLE_LOWE,
            sceneType = SCENE_INDOOR_WINDOW,
        )
        val outdoorSum = computeGlazingSunSummary(
            result = southWin,
            windowNormalAzDeg = 180.0,
            latDeg = 31.23,
            lonDeg = 121.47,
            tzOffsetMinutes = 480,
            localDate = date,
            glazingType = GLAZING_DOUBLE_LOWE,
            sceneType = SCENE_OUTDOOR_OPEN,
        )

        assertEquals(southWin.totalMinutes, clearSum.geometricMinutes, 1e-6)
        assertEquals(southWin.totalMinutes, lowESum.geometricMinutes, 1e-6)
        assertEquals(southWin.totalMinutes, noneSum.equivalentStrongMinutes, 1e-6)
        assertEquals(1.0, outdoorSum.avgTransmittance, 1e-6)
        assertTrue(clearSum.avgTransmittance > lowESum.avgTransmittance)
        assertTrue(clearSum.equivalentStrongMinutes > lowESum.equivalentStrongMinutes)
        assertEquals(
            southWin.totalMinutes,
            lowESum.strongMinutes + lowESum.mediumMinutes + lowESum.weakGrazingMinutes,
            1e-3,
        )
    }

    @Test
    fun viewportProjection_fitUncroppedRecoversFullFovVersusFillScreenCrop() {
        val uncropped = computePreviewViewportProjection(
            sensorHfovDeg = 80.0,
            sensorVfovDeg = 100.0,
            bufferAspectWOverH = 0.75,
            viewWidthPx = 1080,
            viewHeightPx = 2400,
            fitMode = PreviewFitMode.FIT_UNCROPPED,
        )
        val filled = computePreviewViewportProjection(
            sensorHfovDeg = 80.0,
            sensorVfovDeg = 100.0,
            bufferAspectWOverH = 0.75,
            viewWidthPx = 1080,
            viewHeightPx = 2400,
            fitMode = PreviewFitMode.FILL_SCREEN,
        )

        assertEquals(80.0, uncropped.displayHfovDeg, 1e-6)
        assertEquals(100.0, uncropped.displayVfovDeg, 1e-6)
        assertEquals(1080f, uncropped.contentWidthPx, 1f)
        assertEquals(1440f, uncropped.contentHeightPx, 1f)
        assertTrue("top letterbox offset centered", abs(uncropped.contentTopPx - 480f) < 2f)

        assertTrue("FILL_SCREEN crops HFOV substantially", filled.displayHfovDeg < 58.0)
        assertEquals(100.0, filled.displayVfovDeg, 1e-6)
        assertEquals(0f, filled.contentTopPx, 0.1f)
        assertEquals(2400f, filled.contentHeightPx, 0.1f)
    }

    @Test
    fun windowAreaCalc_guardsSingularityAppliesObliqueCosPhiAndRoundsHalfSqM() {
        assertNull("single-line <12 deg must reject", estimateDistanceFromSingleLine(8.0, 1.4))
        assertNull("single-line -11.5 deg must reject", estimateDistanceFromSingleLine(-11.5, 1.4))
        val singleDist = estimateDistanceFromSingleLine(-30.0, 1.4)
        assertNotNull(singleDist)
        assertTrue("dist at 30deg / 1.4m ~ 2.42m", abs(singleDist!! - 2.425) < 0.05)

        val dblDist = estimateDistanceFromDoubleLine(ceilElDeg = 35.0, floorElDeg = -35.0, clearHeightM = 2.75)
        assertNotNull(dblDist)
        assertTrue("double-line dist ~ 1.96m", abs(dblDist!! - 1.964) < 0.05)

        val box = NormalizedBox(0.2, 0.25, 0.8, 0.75)
        val straight = estimateWindowAreaFromDistance(
            box = box,
            hfovDeg = 80.0,
            vfovDeg = 70.0,
            distanceM = 2.0,
            cameraPitchDeg = 0.0,
            cameraToWindowYawDeg = 0.0,
        )
        val oblique = estimateWindowAreaFromDistance(
            box = box,
            hfovDeg = 80.0,
            vfovDeg = 70.0,
            distanceM = 2.0,
            cameraPitchDeg = 0.0,
            cameraToWindowYawDeg = 30.0,
        )
        assertTrue("oblique projection increases recovered true plane area", oblique.areaM2 > straight.areaM2)

        val heightEst = estimateWindowAreaFromHeightAnchor(
            box = box,
            hfovDeg = 80.0,
            vfovDeg = 70.0,
            knownHeightM = 1.5,
        )
        assertEquals(1.5, heightEst.heightM, 1e-4)
        assertEquals(2.5, roundAreaToHalfSqM(2.34), 1e-6)
        assertEquals(3.0, roundAreaToHalfSqM(2.76), 1e-6)
        assertEquals(0.5, roundAreaToHalfSqM(0.1), 1e-6)

        val edgeNorm = NormalizedBox(0.99, 0.99, 1.0, 1.0).normalized()
        assertEquals(0.96, edgeNorm.left, 1e-6)
        assertEquals(1.0, edgeNorm.right, 1e-6)
        assertEquals(0.96, edgeNorm.top, 1e-6)
        assertEquals(1.0, edgeNorm.bottom, 1e-6)
    }

    @Test
    fun stitchPanorama_prefersHigherAngularResolutionMixedZoom() {
        val cfg = PanoConfig(width = 360, height = 180, azMinDeg = -90.0, azMaxDeg = 90.0, elMinDeg = -10.0, elMaxDeg = 80.0)
        val w = 100
        val h = 100
        val wideArgb = IntArray(w * h) { 0xFF102030.toInt() }
        val teleArgb = IntArray(w * h) { 0xFF80C0E0.toInt() }

        val forward = Vec3(0.0, 1.0, 0.0)
        val right = Vec3(1.0, 0.0, 0.0)
        val up = Vec3(0.0, 0.0, 1.0)

        val widePhoto = PhotoPixels(
            width = w,
            height = h,
            argb = wideArgb,
            view = PinholeView(hfovDeg = 100.0, vfovDeg = 80.0, width = w, height = h, forward = forward, right = right, up = up),
        )
        val telePhoto = PhotoPixels(
            width = w,
            height = h,
            argb = teleArgb,
            view = PinholeView(hfovDeg = 40.0, vfovDeg = 32.0, width = w, height = h, forward = forward, right = right, up = up),
        )

        val pano = stitchPanorama(listOf(widePhoto, telePhoto), cfg)
        val centerCol = cfg.width / 2
        val horizonRow = cfg.height - 1 - ((0.0 - cfg.elMinDeg) / (cfg.elMaxDeg - cfg.elMinDeg) * (cfg.height - 1)).toInt()
        val px = pano.argb[horizonRow * cfg.width + centerCol]
        assertEquals("center overlap picks sharper tele photo", 0xFF80C0E0.toInt(), px)
    }

    @Test
    fun projectStore_roundTripsV080FieldsHandlesLegacyAndSkipsOverviewInStitching() {
        val id = "proj_v080_1"
        val fakePose = CapturePose(
            relYawDeg = 0.0,
            elDeg = 0.0,
            rollDeg = 0.0,
            capturedAtUtcMs = 1_760_000_000_000L,
            gameR = floatArrayOf(1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f),
            absR = floatArrayOf(1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f),
        )
        val meta = CapturedPhotoMeta(
            index = 0,
            fileName = "photo-001.jpg",
            relYawDeg = 0.0,
            displayRotation = 0,
            poseBefore = fakePose,
            poseAfter = fakePose,
            widthPx = 800,
            heightPx = 600,
            orientationWarning = false,
            hfovDeg = 96.0,
            vfovDeg = 72.0,
            zoomRatio = 0.6f,
            cameraId = "2",
            captureStage = "outdoor_skyline",
        )
        val overviewMeta = CapturedPhotoMeta(
            index = 1,
            fileName = "overview.jpg",
            relYawDeg = 0.0,
            displayRotation = 0,
            poseBefore = fakePose,
            poseAfter = fakePose,
            widthPx = 800,
            heightPx = 600,
            orientationWarning = false,
            hfovDeg = 96.0,
            vfovDeg = 72.0,
            zoomRatio = 0.6f,
            cameraId = "2",
            captureStage = "overview",
        )
        val proj = SkyCaptureProject(
            id = id,
            projectMode = "scan",
            createdAtUtcMs = 1_760_000_000_000L,
            latDeg = 31.23,
            lonDeg = 121.47,
            cityLabel = "上海",
            tzOffsetMinutes = 480,
            yaw0GameDeg = 0.0,
            startAbsForwardAzDeg = 180.0,
            hfovDeg = 70.0,
            vfovDeg = 52.0,
            photos = listOf(meta, overviewMeta),
            manualBuildings = emptyList(),
            skylineCols = DoubleArray(1000) { 0.0 },
            skylineTrees = BooleanArray(1000) { false },
            anchor = AnchorRecord("manual", 180.0, 2.0, false),
            windowNormalAzDeg = 180.0,
            overhang = null,
            sunEvents = emptyList(),
            sceneType = SCENE_INDOOR_WINDOW,
            windowOverview = WindowOverviewRecord(
                overviewFileName = "overview.jpg",
                hfovDeg = 96.0,
                vfovDeg = 72.0,
                zoomRatio = 0.6f,
                cameraId = "2",
                standDistanceM = 2.1,
                windowApertureBox = NormalizedBox(0.2, 0.2, 0.8, 0.8),
                estimatedWindowWidthM = 2.4,
                estimatedWindowHeightM = 1.5,
                estimatedWindowAreaM2 = 3.5,
                areaUncertaintyPct = 18,
                areaEstimateSource = "height_ref",
            ),
            glazingType = GLAZING_DOUBLE_LOWE,
            glassAttenuationRatio = 0.64,
            effectiveTransmittedMinutes = 240.0,
        )

        val serialized = ProjectStore.serializeProjectJson(proj)
        val loaded = ProjectStore.parseProjectJson(JSONObject(serialized.toString()), id)
        assertEquals(GLAZING_DOUBLE_LOWE, loaded.glazingType)
        assertEquals(0.64, loaded.glassAttenuationRatio, 1e-4)
        assertEquals(240.0, loaded.effectiveTransmittedMinutes!!, 1e-4)
        assertEquals(3.5, loaded.windowOverview!!.estimatedWindowAreaM2!!, 1e-4)
        assertEquals(96.0, loaded.photos[0].hfovDeg!!, 1e-4)
        assertEquals(0.6, loaded.photos[0].zoomRatio.toDouble(), 1e-4)
        assertEquals("2", loaded.photos[0].cameraId)

        val stitchable = ProjectStore.filterStitchablePhotos(loaded.photos)
        assertEquals(1, stitchable.size)
        assertEquals("photo-001.jpg", stitchable[0].fileName)

        // Legacy v0.7 JSON without windowOverview/glazing fields must deserialize cleanly
        val legacyJson = JSONObject(serialized.toString())
        legacyJson.remove("windowOverview")
        legacyJson.remove("glazingType")
        legacyJson.remove("glassAttenuationRatio")
        legacyJson.remove("effectiveTransmittedMinutes")
        val photosArr = legacyJson.getJSONArray("photos")
        (0 until photosArr.length()).forEach { idx ->
            val obj = photosArr.getJSONObject(idx)
            obj.remove("hfovDeg")
            obj.remove("vfovDeg")
            obj.remove("zoomRatio")
            obj.remove("cameraId")
            obj.remove("captureStage")
        }
        val legacyLoaded = ProjectStore.parseProjectJson(legacyJson, id)
        assertNull(legacyLoaded.windowOverview)
        assertEquals(GLAZING_NONE, legacyLoaded.glazingType)
        assertEquals(1.0, legacyLoaded.glassAttenuationRatio, 1e-6)
        assertNull(legacyLoaded.photos[0].hfovDeg)
        assertEquals("outdoor_skyline", legacyLoaded.photos[0].captureStage)
    }

    @Test
    fun mainSources_containZeroForbiddenMarketingOrMetaphysicalTerms() {
        val forbidden = listOf(
            "\u7f57\u76d8", // luopan
            "\u98ce\u6c34", // fengshui
            "\u5409", // ji
            "\u51f6", // xiong
            "\u8fbe\u6807", // dabiao
            "\u5065\u5eb7", // jiankang
            "\u52a9\u7720", // zhumian
            "\u8865\u9499", // bugai
            "\u7ef4\u751f\u7d20", // vitamin
        )
        val regex = Regex(forbidden.joinToString("|"))
        val srcRoot = File("src/main")
        val root = if (srcRoot.exists()) srcRoot else File("app/src/main")
        assertTrue("src/main root must exist at ${root.absolutePath}", root.isDirectory)
        val hits = mutableListOf<String>()
        root.walkTopDown()
            .filter { it.isFile && (it.extension == "kt" || it.extension == "xml") }
            .forEach { file ->
                val text = file.readText()
                regex.find(text)?.let { m -> hits.add("${file.name}:${m.value}") }
            }
        assertFalse("Found forbidden terms: $hits", hits.isNotEmpty())
    }
}

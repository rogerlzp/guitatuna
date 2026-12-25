package com.guitatuna.app

import com.guitatuna.app.core.AcousticFieldSignOffEngine
import com.guitatuna.app.core.AcousticSignOffScenario
import com.guitatuna.app.core.ChordConfidenceCalibrator
import com.guitatuna.app.core.ChordDetectorEngine
import com.guitatuna.app.core.SlidingPcmWindow
import com.guitatuna.app.learner.DeviceCalibration
import com.guitatuna.app.learner.LearnerProfile
import com.guitatuna.app.learner.LearnerSerializer
import com.guitatuna.app.learner.LearnerState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class AcousticCalibrationAndSignOffUnitTest {

    @Test
    fun calibratorLoadsAssetAndIsMonotoneBounded() {
        val assetFile = listOf(
            File("src/main/assets/models/chord_calibration_v1.json"),
            File("app/src/main/assets/models/chord_calibration_v1.json"),
            File("android-app/app/src/main/assets/models/chord_calibration_v1.json")
        ).firstOrNull { it.isFile }
        requireNotNull(assetFile) { "Missing chord_calibration_v1.json" }

        val cal = ChordConfidenceCalibrator.fromJson(assetFile.readText(Charsets.UTF_8))
        assertTrue(cal.requiresFieldRecalibration)
        var prevCnn = -1.0
        var prevDsp = -1.0
        for (step in 0..20) {
            val x = step / 20.0
            val pc = cal.calibrate(x, true)
            val pd = cal.calibrate(x, false)
            assertTrue("CNN calibrated prob out of [0,1]: $pc", pc in 0.0..1.0)
            assertTrue("DSP calibrated prob out of [0,1]: $pd", pd in 0.0..1.0)
            assertTrue("CNN curve must be non-decreasing: $prevCnn -> $pc", pc >= prevCnn - 1e-9)
            assertTrue("DSP curve must be non-decreasing: $prevDsp -> $pd", pd >= prevDsp - 1e-9)
            prevCnn = pc
            prevDsp = pd
        }

        // Verify global install + clean restore leaves ChordDetectorEngine deterministic
        try {
            ChordConfidenceCalibrator.installGlobalInstance(cal)
            val cProb = ChordDetectorEngine.calibrateConfidence(0.85, "C")
            val dProb = ChordDetectorEngine.calibrateConfidence(0.85, "D7")
            assertTrue(cProb in 0.0..1.0 && dProb in 0.0..1.0)
        } finally {
            ChordConfidenceCalibrator.installGlobalInstance(null)
        }
        assertEquals(0.85, ChordDetectorEngine.calibrateConfidence(0.85, "C"), 1e-9)
    }

    @Test
    fun signOffEngineTracksXRunDeltaAndEnforcesSoakDuration() {
        val dir = Files.createTempDirectory("daishu_signoff_test").toFile()
        try {
            val s3Pass = AcousticFieldSignOffEngine.SessionCollector(
                scenario = AcousticSignOffScenario.S3_SPEAKER_PLAYBACK_DOUBLE_TALK,
                source = "JVM_TEST",
                deviceManufacturer = "TestVendor",
                deviceModel = "MockPhone",
                androidSdkInt = 35,
                engineBackend = "JVM_MOCK",
                sampleRateHz = 22050,
                framesPerBurst = 256,
                xrunStart = 2L,
                startedAtMs = 1_000L
            )
            s3Pass.recordFrame(rms = 0.05, confidence = 0.72, echoRejectedFrame = false, aecSuppressionDb = 8.4)
            s3Pass.recordFrame(rms = 0.02, confidence = 0.0, echoRejectedFrame = true, aecSuppressionDb = 19.2)
            val report = s3Pass.finalizeReport(xrunEnd = 2L, endedAtMs = 11_000L)
            assertTrue(report.signOffPassed)
            assertEquals(0L, report.xrunDelta)
            assertEquals(1, report.echoRejectedFrames)

            val saved = AcousticFieldSignOffEngine.saveReport(dir, report)
            assertTrue(File(saved.reportPath).isFile)
            val json = File(saved.reportPath).readText(Charsets.UTF_8)
            assertTrue(json.contains("\"source\": \"JVM_TEST\""))
            assertTrue(json.contains("\"sign_off_passed\": true"))

            val shortSoak = AcousticFieldSignOffEngine.SessionCollector(
                scenario = AcousticSignOffScenario.OBOE_30MIN_ZERO_XRUN_SOAK,
                source = "JVM_TEST",
                deviceManufacturer = "TestVendor",
                deviceModel = "MockPhone",
                androidSdkInt = 35,
                engineBackend = "JVM_MOCK",
                sampleRateHz = 48000,
                framesPerBurst = 192,
                xrunStart = 0L,
                startedAtMs = 0L
            ).finalizeReport(xrunEnd = 1L, endedAtMs = 60_000L)
            assertFalse(shortSoak.signOffPassed)
            assertTrue(shortSoak.failureReasons.any { it.startsWith("XRUN_DELTA_NONZERO") })
            assertTrue(shortSoak.failureReasons.any { it.startsWith("SOAK_DURATION_SHORT") })
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun guided16sCalibrationSessionComputesPerChordStatsAdaptiveGateAndSchemaV2() {
        val dir = Files.createTempDirectory("daishu_guided_cal_test").toFile()
        try {
            val col = AcousticFieldSignOffEngine.SessionCollector(
                scenario = AcousticSignOffScenario.S3_SPEAKER_PLAYBACK_DOUBLE_TALK,
                source = "JVM_TEST",
                deviceManufacturer = "Xiaomi",
                deviceModel = "2304FPN6DC",
                androidSdkInt = 35,
                engineBackend = "JVM_MOCK",
                sampleRateHz = 22050,
                framesPerBurst = 192,
                xrunStart = 0L,
                startedAtMs = 10_000L
            )
            // Phase 0: quiet ambient + pulse latency samples
            repeat(8) { col.recordAmbientFrame(0.006) }
            col.recordLatencySample(78)
            col.recordLatencySample(82)
            assertEquals(null, AcousticFieldSignOffEngine.guidedTargetForElapsedMs(500L))
            assertEquals("C", AcousticFieldSignOffEngine.guidedTargetForElapsedMs(2500L))
            assertEquals("G", AcousticFieldSignOffEngine.guidedTargetForElapsedMs(6000L))
            assertEquals("Am", AcousticFieldSignOffEngine.guidedTargetForElapsedMs(10000L))
            assertEquals("F", AcousticFieldSignOffEngine.guidedTargetForElapsedMs(13500L))

            // Phases 1..4: C, G, Am, F guided frames with AEC suppression
            col.recordGuidedChordFrame("C", "C", true, 0.84, 0.08, false, 9.5)
            col.recordGuidedChordFrame("G", "G", true, 0.79, 0.09, false, 11.2)
            col.recordGuidedChordFrame("Am", "C", false, 0.61, 0.07, false, 8.8)
            col.recordGuidedChordFrame("F", "F", true, 0.73, 0.08, false, 10.4)
            col.recordGuidedChordFrame("F", "", false, 0.0, 0.03, true, 16.0)

            val report = col.finalizeReport(xrunEnd = 0L, endedAtMs = 26_000L)
            assertTrue(report.signOffPassed)
            assertEquals(80, report.measuredRoundTripLatencyMs)
            assertTrue("Adaptive gate out of bounds: ${report.recommendedRmsGate}", report.recommendedRmsGate in 0.008..0.032)
            assertEquals(4, report.guidedEvaluatedFrames)
            assertEquals(3, report.guidedHitFrames)
            assertEquals(0.75, report.guidedChordAccuracy, 1e-6)
            assertEquals(2, report.perChordStats["F"]?.frames)
            assertEquals(1, report.perChordStats["F"]?.echoRejectedFrames)
            assertEquals(5, report.calibrationSamples.size)

            val json = AcousticFieldSignOffEngine.serializeReportJson(report)
            assertTrue(json.contains("\"schema_version\": 2"))
            assertTrue(json.contains("\"measured_round_trip_latency_ms\": 80"))
            assertTrue(json.contains("\"recommended_rms_gate\""))
            assertTrue(json.contains("\"per_chord_stats\""))
            assertTrue(json.contains("\"calibration_samples\""))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun deviceBoundAcousticCalibrationSerializesAndSafelyFallsBackAcrossDeviceMigration() {
        val original = LearnerState(
            profile = LearnerProfile(learnerId = "ds_cal_test"),
            calibration = DeviceCalibration(
                inputLatencyMs = 46,
                outputLatencyMs = 38,
                audioRoute = "speaker",
                micGainProfile = 1.0,
                calibratedAtMs = 1_700_000_000_000L,
                isCalibrated = true,
                noiseFloorDbfs = -44.2,
                recommendedRmsGate = 0.021,
                calibratedDeviceModel = "Xiaomi:2304FPN6DC"
            )
        )
        val restored = LearnerSerializer.fromJson(LearnerSerializer.toJson(original))
        assertEquals(-44.2, restored.calibration.noiseFloorDbfs, 1e-6)
        assertEquals(0.021, restored.calibration.recommendedRmsGate, 1e-6)
        assertEquals("Xiaomi:2304FPN6DC", restored.calibration.calibratedDeviceModel)

        assertEquals(0.021, restored.calibration.effectiveRmsGateForDevice("Xiaomi:2304FPN6DC"), 1e-6)
        assertEquals(84, restored.calibration.effectiveRoundTripLatencyForDevice("Xiaomi:2304FPN6DC", 80))
        // Different phone after .daishu migration safely falls back to defaults
        assertEquals(0.014, restored.calibration.effectiveRmsGateForDevice("Google:Pixel 8"), 1e-6)
        assertEquals(80, restored.calibration.effectiveRoundTripLatencyForDevice("Google:Pixel 8", 80))

        try {
            ChordDetectorEngine.setAdaptiveRmsGate(0.022)
            assertEquals(0.022, ChordDetectorEngine.getAdaptiveRmsGate(), 1e-9)
            ChordDetectorEngine.setAdaptiveRmsGate(0.99)
            assertEquals(0.032, ChordDetectorEngine.getAdaptiveRmsGate(), 1e-9)
            ChordDetectorEngine.setAdaptiveRmsGate(0.001)
            assertEquals(0.008, ChordDetectorEngine.getAdaptiveRmsGate(), 1e-9)
        } finally {
            ChordDetectorEngine.resetAdaptiveRmsGate()
        }
        assertEquals(ChordDetectorEngine.DEFAULT_RMS_GATE, ChordDetectorEngine.getAdaptiveRmsGate(), 1e-9)
    }

    @Test
    fun slidingPcmWindowConcatenatesConsecutiveHopsAndResetsCleanly() {
        val window = SlidingPcmWindow(2048)
        val out = ShortArray(2048)
        assertFalse(window.isFull())

        val hop1 = ShortArray(1024) { (it + 1).toShort() }
        val hop2 = ShortArray(1024) { (it + 1025).toShort() }
        val hop3 = ShortArray(1024) { (it + 2049).toShort() }

        assertEquals(1024, window.pushAndCopy(hop1, hop1.size, out))
        assertFalse(window.isFull())

        assertEquals(2048, window.pushAndCopy(hop2, hop2.size, out))
        assertTrue(window.isFull())
        assertEquals(1, out[0].toInt())
        assertEquals(1024, out[1023].toInt())
        assertEquals(1025, out[1024].toInt())
        assertEquals(2048, out[2047].toInt())

        assertEquals(2048, window.pushAndCopy(hop3, hop3.size, out))
        assertTrue(window.isFull())
        assertEquals(1025, out[0].toInt())
        assertEquals(2048, out[1023].toInt())
        assertEquals(2049, out[1024].toInt())
        assertEquals(3072, out[2047].toInt())

        window.reset()
        assertFalse(window.isFull())
        assertEquals(1024, window.pushAndCopy(hop1, hop1.size, out))
        assertEquals(1, out[0].toInt())
        assertEquals(1024, out[1023].toInt())
    }

    @Test
    fun dryRunGuidedCaptureFlagsInsufficientGuitarSignalAndExportsField() {
        val col = AcousticFieldSignOffEngine.SessionCollector(
            scenario = AcousticSignOffScenario.S1_QUIET_NEAR,
            source = "JVM_TEST",
            deviceManufacturer = "Xiaomi",
            deviceModel = "24117RK2CC",
            androidSdkInt = 37,
            engineBackend = "NativeOboeC++17",
            sampleRateHz = 48000,
            framesPerBurst = 192,
            xrunStart = 0L,
            startedAtMs = 0L
        )
        repeat(8) { col.recordAmbientFrame(0.0002) }
        repeat(80) {
            col.recordGuidedChordFrame("C", "", false, 0.0, 0.0005, false, null)
        }
        repeat(5) {
            col.recordGuidedChordFrame("G", "G", true, 0.55, 0.015, false, null)
        }
        val report = col.finalizeReport(xrunEnd = 0L, endedAtMs = 16_000L)
        assertEquals(5, report.validGuitarSignalFrames)
        assertFalse(report.signOffPassed)
        assertTrue(
            "Expected INSUFFICIENT_GUITAR_SIGNAL in ${report.failureReasons}",
            report.failureReasons.any { it.startsWith("INSUFFICIENT_GUITAR_SIGNAL:5<12") }
        )
        val json = AcousticFieldSignOffEngine.serializeReportJson(report)
        assertTrue(json.contains("\"valid_guitar_signal_frames\": 5"))
    }

    @Test
    fun s3VerdictHandlesLowSuppressionDoubleTalkPeakAndHardwarePreCancellation() {
        // 1. Low P50 + low P95 + 0 echo rejections -> FAILS with AEC_SUPPRESSION_LOW_P50
        val lowSupp = AcousticFieldSignOffEngine.SessionCollector(
            scenario = AcousticSignOffScenario.S3_SPEAKER_PLAYBACK_DOUBLE_TALK,
            source = "JVM_TEST",
            deviceManufacturer = "Xiaomi",
            deviceModel = "24117RK2CC",
            androidSdkInt = 37,
            engineBackend = "NativeOboeC++17",
            sampleRateHz = 48000,
            framesPerBurst = 192,
            xrunStart = 0L,
            startedAtMs = 0L
        )
        repeat(8) { lowSupp.recordAmbientFrame(0.002) } // ~ -54 dBFS
        repeat(20) {
            val supp = if (it < 19) 0.4 else 1.2
            lowSupp.recordGuidedChordFrame("C", "C", true, 0.72, 0.04, false, supp)
        }
        val lowReport = lowSupp.finalizeReport(xrunEnd = 0L, endedAtMs = 16_000L)
        assertFalse(lowReport.signOffPassed)
        assertTrue(lowReport.failureReasons.any { it.startsWith("AEC_SUPPRESSION_LOW_P50") })

        // 2. Loud double-talk: P50 = 1.2 dB, P95 >= 4.0 dB, >= 12 valid guitar frames -> PASSES
        val doubleTalk = AcousticFieldSignOffEngine.SessionCollector(
            scenario = AcousticSignOffScenario.S3_SPEAKER_PLAYBACK_DOUBLE_TALK,
            source = "JVM_TEST",
            deviceManufacturer = "Xiaomi",
            deviceModel = "24117RK2CC",
            androidSdkInt = 37,
            engineBackend = "NativeOboeC++17",
            sampleRateHz = 48000,
            framesPerBurst = 192,
            xrunStart = 0L,
            startedAtMs = 0L
        )
        repeat(8) { doubleTalk.recordAmbientFrame(0.002) }
        repeat(20) {
            val supp = if (it < 18) 1.2 else 7.5
            doubleTalk.recordGuidedChordFrame("C", "C", true, 0.78, 0.06, false, supp)
        }
        val dtReport = doubleTalk.finalizeReport(xrunEnd = 0L, endedAtMs = 16_000L)
        assertTrue("Expected double-talk pass, got ${dtReport.failureReasons}", dtReport.signOffPassed)

        // 3. Hardware pre-cancelled echo: noiseFloor <= -78 dBFS, P50 = 0.4 dB, >= 12 valid frames, acc >= 0.50 -> PASSES
        val hwCancelled = AcousticFieldSignOffEngine.SessionCollector(
            scenario = AcousticSignOffScenario.S3_SPEAKER_PLAYBACK_DOUBLE_TALK,
            source = "JVM_TEST",
            deviceManufacturer = "Xiaomi",
            deviceModel = "24117RK2CC",
            androidSdkInt = 37,
            engineBackend = "NativeOboeC++17",
            sampleRateHz = 48000,
            framesPerBurst = 192,
            xrunStart = 0L,
            startedAtMs = 0L
        )
        repeat(8) { hwCancelled.recordAmbientFrame(0.00005) } // ~ -86 dBFS
        repeat(16) {
            val hit = it < 12 // 0.75 accuracy
            hwCancelled.recordGuidedChordFrame("C", if (hit) "C" else "G", hit, 0.70, 0.04, false, 0.4)
        }
        val hwReport = hwCancelled.finalizeReport(xrunEnd = 0L, endedAtMs = 16_000L)
        assertTrue("Expected hardware pre-cancelled pass, got ${hwReport.failureReasons}", hwReport.signOffPassed)
    }

    @Test
    fun sessionCollectorCurrentMedianLatencyUpdatesLive() {
        val col = AcousticFieldSignOffEngine.SessionCollector(
            scenario = AcousticSignOffScenario.S1_QUIET_NEAR,
            source = "JVM_TEST",
            deviceManufacturer = "Xiaomi",
            deviceModel = "24117RK2CC",
            androidSdkInt = 37,
            engineBackend = "JVM_MOCK",
            sampleRateHz = 48000,
            framesPerBurst = 192,
            xrunStart = 0L
        )
        assertEquals(80, col.currentMedianLatencyMs(80))
        col.recordLatencySample(110)
        assertEquals(110, col.currentMedianLatencyMs(80))
        col.recordLatencySample(90)
        assertEquals(100, col.currentMedianLatencyMs(80))
        col.recordLatencySample(120)
        assertEquals(110, col.currentMedianLatencyMs(80))
        // Out-of-range samples ignored
        col.recordLatencySample(5)
        col.recordLatencySample(900)
        assertEquals(110, col.currentMedianLatencyMs(80))
    }
}

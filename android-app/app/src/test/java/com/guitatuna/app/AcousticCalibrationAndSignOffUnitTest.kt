package com.guitatuna.app

import com.guitatuna.app.core.AcousticFieldSignOffEngine
import com.guitatuna.app.core.AcousticSignOffScenario
import com.guitatuna.app.core.ChordConfidenceCalibrator
import com.guitatuna.app.core.ChordDetectorEngine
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
}

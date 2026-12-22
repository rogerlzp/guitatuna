package com.guitatuna.app

import com.guitatuna.app.core.AcousticGuitarSynthesizer
import com.guitatuna.app.core.AdaptiveArrangementEngine
import com.guitatuna.app.core.AndroidGuitarAudioEngine
import com.guitatuna.app.core.ChordDetectorEngine
import com.guitatuna.app.core.NativeOboeAudioEngine
import com.guitatuna.app.core.OnDeviceChordCnnVerifier
import com.guitatuna.app.core.OpsTelemetryClient
import com.guitatuna.app.core.PitchDspEngine
import com.guitatuna.app.core.SongPlayLevel
import com.guitatuna.app.core.TunerCompletionTracker
import com.guitatuna.app.core.TunerSafetyAlertLevel
import com.guitatuna.app.core.TunerSafetyGuard
import com.guitatuna.app.core.TunerSafetyReasonCode
import com.guitatuna.app.core.computeCalibratedTargetHz
import com.guitatuna.app.data.CatalogLocalization
import com.guitatuna.app.data.CatalogRepository
import com.guitatuna.app.data.TuningStringItem
import com.guitatuna.app.learner.LearnerEngine
import com.guitatuna.app.learner.ReviewReminderScheduler
import com.guitatuna.app.learner.SkillStage
import com.guitatuna.app.learner.SkillState
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.Calendar
import java.util.TimeZone
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.math.sin

class CommercialReleaseGateUnitTest {

    private fun resample48kTo22050(pcm48k: FloatArray, startSec: Double, endSec: Double): ShortArray {
        val srIn = 48000
        val srOut = 22050
        val startIn = (startSec * srIn).toInt()
        val endIn = (endSec * srIn).toInt().coerceAtMost(pcm48k.size - 2)
        val outLen = ((endSec - startSec) * srOut).toInt()
        val ratio = srIn.toDouble() / srOut
        return ShortArray(outLen) { i ->
            val pos = startIn + i * ratio
            val idx = pos.toInt().coerceIn(startIn, endIn)
            val frac = (pos - idx).toFloat()
            val sample = pcm48k[idx] * (1f - frac) + pcm48k[idx + 1] * frac
            (sample * 32000f).roundToInt().coerceIn(-32767, 32767).toShort()
        }
    }

    @Test
    fun testCalibratedReferencePitchAccuracyAcrossA4AndCapo() {
        data class StringSpec(val stringNum: Int, val note: String, val baseMidi: Int, val isBass: Boolean)
        val specs = listOf(
            StringSpec(6, "E2", 40, false),
            StringSpec(5, "A2", 45, false),
            StringSpec(1, "E4", 64, false),
            StringSpec(4, "E1", 28, true),
            StringSpec(4, "G4", 67, false)
        )
        val a4Candidates = listOf(415, 432, 440, 442, 465)
        val capoCandidates = listOf(0, 2, 5)

        for (a4 in a4Candidates) {
            for (capo in capoCandidates) {
                for (spec in specs) {
                    val targetHz = computeCalibratedTargetHz(spec.baseMidi, capo, a4)
                    val synth = AcousticGuitarSynthesizer.synthesizeString(
                        freqHz = targetHz,
                        durationSec = 0.70,
                        gain = 0.85,
                        toneWarmth = if (spec.isBass) 0.34 else 0.22,
                        isBass = spec.isBass,
                        exactPitch = true,
                        sampleRate = 48000
                    )
                    val pcm22k = resample48kTo22050(synth, 0.08, 0.50)
                    val dsp = PitchDspEngine(22050, 2048, 512)
                    dsp.setA4Hz(a4.toDouble())
                    val target = PitchDspEngine.TargetString(
                        spec.stringNum,
                        spec.note,
                        spec.note.filter { !it.isDigit() },
                        spec.baseMidi + capo,
                        targetHz
                    )
                    val res = dsp.pushPcm16(pcm22k, pcm22k.size, listOf(target), spec.stringNum)
                    assertNotNull("Expected pitch result for ${spec.note} A4=$a4 capo=$capo", res)
                    assertFalse("Unexpected silence for ${spec.note} A4=$a4 capo=$capo", res!!.silent)
                    val centsErr = abs(res.cents)
                    val displayCentsErr = abs(1200.0 * ln(res.hz / targetHz) / ln(2.0))
                    assertTrue(
                        "Pitch error for ${spec.note} (A4=$a4, capo=$capo) was $centsErr cents (display ${res.hz} Hz vs target $targetHz Hz)",
                        centsErr <= 2 && (displayCentsErr < 2.0 || abs(res.hz - targetHz) <= 0.1)
                    )
                }
            }
        }
    }

    @Test
    fun testTunerCompletionTrackerRequiresAllRealStringsAndResetsCleanly() {
        val guitar6 = listOf(
            TuningStringItem(6, "E2", "E", 40, 82.41),
            TuningStringItem(5, "A2", "A", 45, 110.0),
            TuningStringItem(4, "D3", "D", 50, 146.83),
            TuningStringItem(3, "G3", "G", 55, 196.0),
            TuningStringItem(2, "B3", "B", 59, 246.94),
            TuningStringItem(1, "E4", "E", 64, 329.63)
        )
        val valid6 = guitar6.map { it.stringNum }.toSet()
        val tracker = TunerCompletionTracker()

        assertEquals(6, tracker.requiredStringCount(guitar6))
        assertFalse(tracker.markStringLocked(6, valid6))
        assertFalse(tracker.markStringLocked(6, valid6)) // duplicate pluck must not increment
        assertEquals(1, tracker.tunedCount(valid6))

        assertFalse(tracker.markStringLocked(5, valid6))
        assertFalse(tracker.markStringLocked(4, valid6))
        assertFalse(tracker.markStringLocked(3, valid6))
        assertEquals(4, tracker.tunedCount(valid6))
        assertFalse("4/6 strings must NOT complete a 6-string guitar", tracker.isComplete(valid6))
        assertEquals(listOf(2, 1), tracker.remainingStrings(guitar6).map { it.stringNum })

        assertFalse(tracker.markStringLocked(2, valid6))
        assertEquals(5, tracker.tunedCount(valid6))
        assertFalse("5/6 strings must NOT complete a 6-string guitar", tracker.isComplete(valid6))
        assertEquals(listOf(1), tracker.remainingStrings(guitar6).map { it.stringNum })

        assertTrue("6th string lock should fire complete event exactly once", tracker.markStringLocked(1, valid6))
        assertTrue(tracker.isComplete(valid6))
        assertFalse("Repeat lock after completion must not re-fire complete event", tracker.markStringLocked(1, valid6))
        assertTrue(tracker.remainingStrings(guitar6).isEmpty())

        // Reset on A4/Capo/Tuning change clears both progress and completion flag
        tracker.reset()
        assertEquals(0, tracker.tunedCount(valid6))
        assertFalse(tracker.isComplete(valid6))
        assertFalse(tracker.completeEventSent)

        // 4-string bass/ukulele requires 4/4
        val fourStrings = guitar6.take(4)
        val valid4 = fourStrings.map { it.stringNum }.toSet()
        assertFalse(tracker.markStringLocked(6, valid4))
        assertFalse(tracker.markStringLocked(5, valid4))
        assertFalse(tracker.markStringLocked(4, valid4))
        assertFalse(tracker.isComplete(valid4))
        assertTrue(tracker.markStringLocked(3, valid4))
        assertTrue(tracker.isComplete(valid4))
    }

    @Test
    fun testCatalogFailClosedOnMissingReviewAndVerifiedBundleProvenance() {
        val unreviewedJson = """
        {
          "tunings": [],
          "chords": [],
          "songs": [
            {
              "id": "unreviewed_pd",
              "title": "Unreviewed PD",
              "source_type": "builtin_pd",
              "tab_measures": [{"events": [{"bar": 1, "beat": 1.0, "dur": 4.0, "chord": "C", "notes": [{"string": 5, "fret": 3}]}]}]
            },
            {
              "id": "verified_missing_source",
              "title": "Claimed Verified Without Source",
              "source_type": "builtin_pd",
              "review_state": "VERIFIED",
              "confidence_status": "VERIFIED",
              "tab_measures": [{"events": [{"bar": 1, "beat": 1.0, "dur": 4.0, "chord": "C", "notes": [{"string": 5, "fret": 3}]}]}]
            },
            {
              "id": "verified_generic_source",
              "title": "Claimed Verified With Generic Source",
              "source_type": "builtin_pd",
              "source_reference": "Public Domain Archive / Traditional Score",
              "review_state": "VERIFIED",
              "confidence_status": "VERIFIED",
              "tab_measures": [{"events": [{"bar": 1, "beat": 1.0, "dur": 4.0, "chord": "C", "notes": [{"string": 5, "fret": 3}]}]}]
            },
            {
              "id": "verified_unknown_type",
              "title": "Claimed Verified Unknown Type",
              "source_type": "scraped_unknown",
              "source_reference": "Some Unverified Blog",
              "review_state": "VERIFIED",
              "confidence_status": "VERIFIED",
              "tab_measures": [{"events": [{"bar": 1, "beat": 1.0, "dur": 4.0, "chord": "C", "notes": [{"string": 5, "fret": 3}]}]}]
            }
          ]
        }
        """.trimIndent()
        val unreviewedBundle = CatalogRepository.parseCatalogJson(unreviewedJson)
        assertEquals(4, unreviewedBundle.songs.size)
        assertEquals("NEEDS_REVIEW", unreviewedBundle.songs[0].reviewState)
        assertEquals("NEEDS_REVIEW", unreviewedBundle.songs[0].confidenceStatus)
        assertEquals("NEEDS_REVIEW", unreviewedBundle.songs[1].reviewState)
        assertEquals("NEEDS_REVIEW", unreviewedBundle.songs[2].reviewState)
        assertEquals("NEEDS_REVIEW", unreviewedBundle.songs[3].reviewState)

        val catFile = listOf(
            File("src/main/assets/catalog.json"),
            File("app/src/main/assets/catalog.json"),
            File("android-app/app/src/main/assets/catalog.json")
        ).firstOrNull { it.isFile } ?: error("catalog.json not found")
        val bundle = CatalogRepository.parseCatalogJson(catFile.readText(Charsets.UTF_8))

        assertEquals(64, bundle.songs.size)
        assertTrue("Expected >= 14 tunings, got ${bundle.tunings.size}", bundle.tunings.size >= 14)
        assertTrue("Expected >= 6 bass chords", bundle.chords.count { it.instrument == "bass" } >= 6)
        assertTrue("Expected >= 4 bass drills", bundle.songs.count { it.instrument == "bass" } >= 4)
        val ids = bundle.songs.map { it.id }.toSet()
        assertFalse("pd_kangdingqingge must be quarantined", "pd_kangdingqingge" in ids)
        assertFalse("pd_exp_uku_happy_birthday must be quarantined", "pd_exp_uku_happy_birthday" in ids)

        bundle.songs.forEach { song ->
            assertEquals("VERIFIED", song.reviewState)
            assertEquals("VERIFIED", song.confidenceStatus)
            assertTrue(song.sourceType in setOf("builtin_pd", "original_drill"))
            assertTrue(
                "Song ${song.id} must have individualized source_reference",
                song.sourceReference.isNotBlank() && song.sourceReference != "Public Domain Archive / Traditional Score"
            )
        }
    }

    @Test
    fun testOfflineTelemetrySuppressedWhenNoEndpointConfigured() {
        OpsTelemetryClient.resetForTest(optIn = true, allowLocalQueueWithoutEndpoint = false)
        try {
            OpsTelemetryClient.track("test_offline_event", mapOf("k" to "v"))
            if (!OpsTelemetryClient.isRemoteEndpointConfigured()) {
                assertEquals(0, OpsTelemetryClient.getPendingQueueCount())
            } else {
                assertTrue(OpsTelemetryClient.getPendingQueueCount() >= 1)
            }
        } finally {
            OpsTelemetryClient.resetForTest(optIn = true, allowLocalQueueWithoutEndpoint = true)
        }
    }

    @Test
    fun testBundledOfflinePrivacyPolicyHtmlHasNoExternalLinks() {
        val htmlFile = listOf(
            File("src/main/assets/privacy_policy.html"),
            File("app/src/main/assets/privacy_policy.html"),
            File("android-app/app/src/main/assets/privacy_policy.html")
        ).firstOrNull { it.isFile } ?: error("assets/privacy_policy.html not found")

        val html = htmlFile.readText(Charsets.UTF_8)
        assertTrue(html.isNotBlank())
        assertTrue(html.contains("English"))
        assertTrue(html.contains("简体中文"))
        assertTrue(html.contains("RECORD_AUDIO"))
        assertFalse("Bundled offline privacy policy must not contain http:// links", html.contains("http://", ignoreCase = true))
        assertFalse("Bundled offline privacy policy must not contain https:// links", html.contains("https://", ignoreCase = true))
        assertFalse("Bundled offline privacy policy must not include external anchors", html.contains("<a ", ignoreCase = true))
    }

    private fun synthesizePureSine22k(freqHz: Double, durationSec: Double, amplitude: Double = 0.6): ShortArray {
        val sr = 22050
        val count = (sr * durationSec).toInt()
        return ShortArray(count) { i ->
            val t = i.toDouble() / sr
            (amplitude * 32000.0 * sin(2.0 * PI * freqHz * t)).roundToInt().coerceIn(-32767, 32767).toShort()
        }
    }

    @Test
    fun testOctaveHarmonicSetsOctaveSuspectedWithoutOverTension() {
        val dsp = PitchDspEngine(22050, 2048, 512)
        val e2Target = PitchDspEngine.TargetString(6, "E2", "E", 40, 82.41)
        val pcmOctaveUp = synthesizePureSine22k(164.81, 0.45)

        val res = dsp.pushPcm16(pcmOctaveUp, pcmOctaveUp.size, listOf(e2Target), null)
        assertNotNull("Expected non-null PitchResult for 164.81 Hz sine", res)
        assertFalse("164.81 Hz sine must not be treated as silence", res!!.silent)
        assertTrue("Expected octaveSuspected=true for +1200 cents above E2 (hz=${res.hz})", res.octaveSuspected)
        assertFalse("Octave harmonic must NOT raise overTension=true", res.overTension)
        assertEquals(PitchDspEngine.PitchHintCode.OCTAVE_SUSPECTED, res.hintCode)
    }

    @Test
    fun testSensitivityModesPreservePitchAccuracy() {
        val a2Target = PitchDspEngine.TargetString(5, "A2", "A", 45, 110.00)
        val pcmA2 = synthesizePureSine22k(110.0, 0.45)

        for (mode in listOf(0, 1, 2)) {
            val dsp = PitchDspEngine(22050, 2048, 512)
            dsp.setSensitivityMode(mode)
            assertEquals(mode, dsp.sensitivityMode)
            val res = dsp.pushPcm16(pcmA2, pcmA2.size, listOf(a2Target), a2Target.stringNum)
            assertNotNull("Expected PitchResult in sensitivity mode $mode", res)
            assertFalse("Unexpected silence in sensitivity mode $mode", res!!.silent)
            val centsErr = abs(1200.0 * ln(res.hz / 110.0) / ln(2.0))
            assertTrue("Sensitivity mode $mode cents error $centsErr exceeds 5c (hz=${res.hz})", centsErr <= 5.0)
        }
    }

    @Test
    fun testSafetyGuardReasonCodesCoverCriticalScenarios() {
        val guard = TunerSafetyGuard()
        val targetHz = 110.0 // A2

        val octHigh = guard.evaluate(220.0, targetHz, isNewStringMode = false, nowMs = 1000L)
        assertEquals(TunerSafetyAlertLevel.OCTAVE_CONFUSION, octHigh.level)
        assertEquals(TunerSafetyReasonCode.OCTAVE_HIGH, octHigh.reasonCode)

        guard.reset()
        guard.evaluate(110.0, targetHz, isNewStringMode = false, nowMs = 1000L)
        val rapidRise = guard.evaluate(132.0, targetHz, isNewStringMode = false, nowMs = 1600L)
        assertEquals(TunerSafetyAlertLevel.DANGER_OVER_TARGET, rapidRise.level)
        assertEquals(TunerSafetyReasonCode.RAPID_RISE, rapidRise.reasonCode)

        guard.reset()
        // Already > +0.5 st sharp (A2 ~ 110 Hz, +1 st ~ 116.5 Hz) and keeps rising across 3 samples (>= +0.25 st)
        guard.evaluate(114.0, targetHz, isNewStringMode = false, nowMs = 1000L)
        guard.evaluate(115.5, targetHz, isNewStringMode = false, nowMs = 1300L)
        val wrongDir = guard.evaluate(117.5, targetHz, isNewStringMode = false, nowMs = 1600L)
        assertEquals(TunerSafetyAlertLevel.DANGER_OVER_TARGET, wrongDir.level)
        assertEquals(TunerSafetyReasonCode.WRONG_DIRECTION, wrongDir.reasonCode)

        guard.reset()
        // Static over-tension ceiling >= +3.5 st (default mode): 110 * 2^(4/12) ~= 138.6 Hz
        val dangerStatic = guard.evaluate(138.6, targetHz, isNewStringMode = false, nowMs = 1000L)
        assertEquals(TunerSafetyAlertLevel.DANGER_OVER_TARGET, dangerStatic.level)
        assertEquals(TunerSafetyReasonCode.DANGER_OVER_TARGET, dangerStatic.reasonCode)
    }

    @Test
    fun testAudioEngineTimbreModeRoundTripAndDiagnosticsParity() {
        val engine = AndroidGuitarAudioEngine()
        try {
            assertEquals(0, engine.getGuitarTimbreMode())
            assertEquals(0, engine.readDiagnostics().guitarTimbreMode)

            engine.setGuitarTimbreMode(2)
            assertEquals(2, engine.getGuitarTimbreMode())
            assertEquals(2, engine.readDiagnostics().guitarTimbreMode)

            engine.setGuitarTimbreMode(1)
            assertEquals(1, engine.getGuitarTimbreMode())
            assertEquals(1, engine.readDiagnostics().guitarTimbreMode)
        } finally {
            engine.shutdown()
        }
    }

    @Test
    fun testStalledPegWatchdogFiresAtRealStreamingFrameRate() {
        val targetHz = 196.0 // G3
        val flatHz = targetHz * Math.pow(2.0, -1.5 / 12.0)
        for (stepMs in listOf(23L, 46L)) {
            val guard = TunerSafetyGuard()
            var lastRes = guard.evaluate(flatHz, targetHz, isNewStringMode = false, nowMs = 0L)
            var t = stepMs
            while (t <= 3800L) {
                lastRes = guard.evaluate(flatHz, targetHz, isNewStringMode = false, nowMs = t)
                t += stepMs
            }
            assertEquals(
                "STALLED_PEG must fire at ${stepMs}ms streaming cadence",
                TunerSafetyReasonCode.STALLED_PEG,
                lastRes.reasonCode
            )
            assertTrue(lastRes.triggerHapticWarning)
        }
    }

    @Test
    fun testAutoModeMonotonicTighteningDoesNotJumpToHigherNeighborString() {
        // Case 1: Guitar G3 (196 Hz) tightened past midpoint toward B3 (246.94 Hz)
        val guitarTargets = listOf(
            PitchDspEngine.TargetString(6, "E2", "E", 40, 82.41),
            PitchDspEngine.TargetString(5, "A2", "A", 45, 110.0),
            PitchDspEngine.TargetString(4, "D3", "D", 50, 146.83),
            PitchDspEngine.TargetString(3, "G3", "G", 55, 196.0),
            PitchDspEngine.TargetString(2, "B3", "B", 59, 246.94),
            PitchDspEngine.TargetString(1, "E4", "E", 64, 329.63)
        )
        val dsp = PitchDspEngine(22050, 2048, 512)
        var res = dsp.pushPcm16(synthesizePureSine22k(200.0, 0.30), (22050 * 0.30).toInt(), guitarTargets, null)
        assertEquals(3, res.matchedString)
        for (hz in listOf(210.0, 220.0, 228.0)) {
            val pcm = synthesizePureSine22k(hz, 0.28)
            res = dsp.pushPcm16(pcm, pcm.size, guitarTargets, null)
        }
        assertEquals("Tightening G3 past midpoint must NOT jump to B3", 3, res.matchedString)
        assertTrue("Over-tightened G3 at 228 Hz must flag overTension", res.overTension)

        // Case 2: Ukulele High-G G4 (392 Hz) -> A4 (440 Hz, only 2 semitones apart!)
        val ukuTargets = listOf(
            PitchDspEngine.TargetString(4, "G4", "G", 67, 392.0),
            PitchDspEngine.TargetString(3, "C4", "C", 60, 261.63),
            PitchDspEngine.TargetString(2, "E4", "E", 64, 329.63),
            PitchDspEngine.TargetString(1, "A4", "A", 69, 440.0)
        )
        dsp.reset()
        res = dsp.pushPcm16(synthesizePureSine22k(399.0, 0.30), (22050 * 0.30).toInt(), ukuTargets, null)
        assertEquals(4, res.matchedString)
        for (hz in listOf(412.0, 425.0, 442.0, 455.0)) {
            val pcm = synthesizePureSine22k(hz, 0.28)
            res = dsp.pushPcm16(pcm, pcm.size, ukuTargets, null)
        }
        assertEquals("Tightening Ukulele G4 past A4 must NOT jump to A4", 4, res.matchedString)
        assertTrue("Over-tightened Ukulele G4 at 455 Hz must flag overTension", res.overTension)

        // After reset, plucking clean A4 directly matches string 1 normally
        dsp.reset()
        val cleanA4 = dsp.pushPcm16(synthesizePureSine22k(440.0, 0.35), (22050 * 0.35).toInt(), ukuTargets, null)
        assertEquals(1, cleanA4.matchedString)
        assertTrue(cleanA4.inTune)
    }

    @Test
    fun testDspResetClearsSelfPlaybackMuteImmediately() {
        val dsp = PitchDspEngine(22050, 2048, 512)
        val a2 = listOf(PitchDspEngine.TargetString(5, "A2", "A", 45, 110.0))
        dsp.muteDetectionForMs(5000L)
        dsp.muteDetectionForFrames(20)
        dsp.reset()

        val pcm = synthesizePureSine22k(110.0, 0.35)
        val res = dsp.pushPcm16(pcm, pcm.size, a2, 5)
        assertNotNull(res)
        assertFalse("dsp.reset() must clear self-playback mute immediately", res!!.silent)
    }

    @Test
    fun testReminderSchedulerRespectsOverseasTimeZonesAndSuppressesSpamAfterFire() {
        val due = listOf(
            SkillState(
                skillId = "change:C>G",
                mastery = 0.70,
                stage = SkillStage.OK,
                nextReviewAtMs = 1000L,
                reviewStep = 1
            )
        )
        for (tzId in listOf("America/Los_Angeles", "Europe/London", "Asia/Kolkata")) {
            val tz = TimeZone.getTimeZone(tzId)
            val night2330 = Calendar.getInstance(tz).apply {
                set(2026, Calendar.DECEMBER, 7, 23, 30, 0)
                set(Calendar.MILLISECOND, 0)
            }.timeInMillis
            val delayNight = ReviewReminderScheduler.computeNextTriggerDelayMs(night2330, 20, due, tz)
            val trigHour = Calendar.getInstance(tz).apply { timeInMillis = night2330 + delayNight }.get(Calendar.HOUR_OF_DAY)
            assertTrue("Must avoid DND in $tzId (got hour=$trigHour)", trigHour in 8..21)

            // Post-fire during daytime (10:00 local, reminderHour=20) must NOT schedule 30 min later
            val day10 = Calendar.getInstance(tz).apply {
                set(2026, Calendar.DECEMBER, 7, 10, 0, 0)
                set(Calendar.MILLISECOND, 0)
            }.timeInMillis
            val postFireDelay = ReviewReminderScheduler.computeScheduleDelayForPolicy(
                nowMs = day10,
                reminderHour = 20,
                dueSkills = due,
                alreadyFiredToday = true,
                afterNotificationFired = true,
                tz = tz
            )
            assertTrue("Post-fire delay must be >= 4 hours, was ${postFireDelay}ms", postFireDelay >= 4L * 3600_000L)

            // Post-fire at 08:30 local when reminderHour=9 (<4h away) defers to next day rather than double-firing
            val morning0830 = Calendar.getInstance(tz).apply {
                set(2026, Calendar.DECEMBER, 8, 8, 30, 0)
                set(Calendar.MILLISECOND, 0)
            }.timeInMillis
            val cooldownDelay = ReviewReminderScheduler.computeScheduleDelayForPolicy(
                nowMs = morning0830,
                reminderHour = 9,
                dueSkills = due,
                alreadyFiredToday = true,
                afterNotificationFired = true,
                tz = tz
            )
            assertTrue("Morning post-fire cooldown must defer >= 4 hours, was ${cooldownDelay}ms", cooldownDelay >= 4L * 3600_000L)
        }

        // DST spring-forward check in US/Pacific (2026-03-08 is a 23-hour day)
        val usTz = TimeZone.getTimeZone("America/Los_Angeles")
        assertEquals("2026-03-09", LearnerEngine.addDaysToLocalDate("2026-03-07", 2, usTz))
    }

    @Test
    fun testAtomicFileReplacePreservesExistingFileOnFailure() {
        val dir = Files.createTempDirectory("daishu_atomic_ota").toFile()
        try {
            val target = File(dir, "active.gbank")
            val oldBytes = "OLD_VALID_GBANK_DATA".toByteArray(Charsets.UTF_8)
            val newBytes = "NEW_VALID_GBANK_DATA".toByteArray(Charsets.UTF_8)
            target.writeBytes(oldBytes)

            // Simulate failure moving .tmp -> active.gbank
            val failed = NativeOboeAudioEngine.atomicReplaceFile(target, newBytes) { src, dst ->
                if (src.name.endsWith(".tmp")) false else src.renameTo(dst)
            }
            assertFalse(failed)
            assertTrue("Original active.gbank must be restored on failure", target.exists())
            assertArrayEquals(oldBytes, target.readBytes())
            assertFalse(File(dir, "active.gbank.tmp").exists())
            assertFalse(File(dir, "active.gbank.bak").exists())

            // Happy path succeeds cleanly
            val ok = NativeOboeAudioEngine.atomicReplaceFile(target, newBytes)
            assertTrue(ok)
            assertArrayEquals(newBytes, target.readBytes())
            assertFalse(File(dir, "active.gbank.tmp").exists())
            assertFalse(File(dir, "active.gbank.bak").exists())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun testFallbackEngineOnAppBackgroundedStopsPlaybackAndMetronome() {
        val engine = AndroidGuitarAudioEngine()
        try {
            engine.startMetronome(120, 4) {}
            assertTrue(engine.isBackgroundAudioActiveForTest())
            engine.onAppBackgrounded()
            assertFalse(
                "Fallback engine must stop metronome and song playback on background",
                engine.isBackgroundAudioActiveForTest()
            )
        } finally {
            engine.shutdown()
        }
    }

    @Test
    fun testFmBarreSimplifiesToMinorFm7AndLocalizedRootSuffix() {
        // 4.4 honest theory rule: Fm7 (131111) is still a full barre, so Fm is kept intact for Capo search instead of false simplification
        assertEquals("Fm", AdaptiveArrangementEngine.simplifyChordForLevel("Fm", SongPlayLevel.L2_SIMPLE_OPEN_CHORD))
        assertEquals("Fmaj7", AdaptiveArrangementEngine.simplifyChordForLevel("F", SongPlayLevel.L2_SIMPLE_OPEN_CHORD))
        assertEquals("Bm7", AdaptiveArrangementEngine.simplifyChordForLevel("Bm", SongPlayLevel.L2_SIMPLE_OPEN_CHORD))
        assertEquals("G (Root)", AdaptiveArrangementEngine.simplifyChordForLevel("C/G", SongPlayLevel.L1_ROOT_PULSE, " (Root)"))

        val samples = FloatArray(2048) { i ->
            val t = i.toDouble() / 22050.0
            (0.25 * sin(2 * PI * 130.81 * t) +
                0.25 * sin(2 * PI * 164.81 * t) +
                0.25 * sin(2 * PI * 196.00 * t) +
                0.25 * sin(2 * PI * 261.63 * t)).toFloat()
        }
        val zhDiag = ChordDetectorEngine.diagnoseMutedStrings(samples, 22050, "C")
        val enDiag = ChordDetectorEngine.diagnoseMutedStrings(samples, 22050, "C", true)
        assertTrue(zhDiag.contains("1弦"))
        assertTrue(enDiag.contains("1st"))
    }

    @Test
    fun testNoPlaceboStabilityBeforeThreeFramesAndLockedStringOctaveCheck() {
        val dsp = PitchDspEngine(22050, 2048, 512)
        val e2Target = PitchDspEngine.TargetString(6, "E2", "E", 40, 82.41)

        // Frames 1..2 (historyCount == 2 < 3) must return -1 (measuring) and NEVER emit placebo 85
        val shortSamples = synthesizePureSine22k(82.41, 0.12) // ~2646 samples -> 2 frames
        val earlyRes = dsp.pushPcm16(shortSamples, shortSamples.size, listOf(e2Target), 6)
        assertNotNull(earlyRes)
        assertFalse(earlyRes!!.silent)
        assertEquals(-1, earlyRes.stabilityPercent)

        // Locked string E2 (stringNum = 6) accidentally tightened up +1 octave to 164.81 Hz must still detect octave!
        val dspLocked = PitchDspEngine(22050, 2048, 512)
        val octUp = synthesizePureSine22k(164.81, 0.45)
        val lockedOctRes = dspLocked.pushPcm16(octUp, octUp.size, listOf(e2Target), 6)
        assertNotNull(lockedOctRes)
        assertFalse(lockedOctRes!!.silent)
        assertTrue("Locked string must still detect +1 octave (hz=${lockedOctRes.hz})", lockedOctRes.octaveSuspected)
        assertFalse("Locked octave harmonic must not falsely trigger overTension", lockedOctRes.overTension)
        assertEquals(PitchDspEngine.PitchHintCode.OCTAVE_SUSPECTED, lockedOctRes.hintCode)
    }

    @Test
    fun testTunerCompletionTrackerDriftAndStaleExpiration() {
        val guitar6 = listOf(
            TuningStringItem(6, "E2", "E", 40, 82.41),
            TuningStringItem(5, "A2", "A", 45, 110.0),
            TuningStringItem(4, "D3", "D", 50, 146.83),
            TuningStringItem(3, "G3", "G", 55, 196.0),
            TuningStringItem(2, "B3", "B", 59, 246.94),
            TuningStringItem(1, "E4", "E", 64, 329.63)
        )
        val valid = guitar6.map { it.stringNum }.toSet()
        val tracker = TunerCompletionTracker(staleAfterMs = 30_000L)

        var now = 1_000_000L
        guitar6.forEach { st ->
            tracker.markStringLocked(st.stringNum, valid, now)
            now += 1000L
        }
        assertTrue(tracker.isComplete(valid, now))

        // Drifting string 6 by > 8 cents invalidates completion immediately
        assertTrue(tracker.invalidateIfDrifted(6, absCents = 12))
        assertFalse(tracker.isComplete(valid, now))
        assertTrue(tracker.isStringStale(6, now))
        assertEquals(listOf(6), tracker.remainingStrings(guitar6, now).map { it.stringNum })

        // Re-lock string 6 at now, then advance past 30s TTL for earlier strings
        assertTrue(tracker.markStringLocked(6, valid, now))
        assertTrue(tracker.isComplete(valid, now))
        val afterTtl = now + 31_000L
        assertFalse("Strings locked >30s ago must go stale", tracker.isComplete(valid, afterTtl))
        assertTrue(tracker.staleStrings(guitar6, afterTtl).isNotEmpty())
    }

    @Test
    fun testLowBassSemitoneDiscriminationTop12DiagnosticsAndCnnAbstention() {
        val catFile = listOf(
            File("src/main/assets/catalog.json"),
            File("app/src/main/assets/catalog.json"),
            File("android-app/app/src/main/assets/catalog.json")
        ).firstOrNull { it.isFile } ?: error("catalog.json not found")
        val bundle = CatalogRepository.parseCatalogJson(catFile.readText(Charsets.UTF_8))
        val chroma = CatalogRepository.buildChromaLookup(bundle.chords)

        // Exact-frequency Goertzel distinguishes low E2 (82.41 Hz) vs F2 (87.31 Hz) even at 2048@22050Hz
        val emPcm = ShortArray(2048) { i ->
            val t = i.toDouble() / 22050.0
            val v = 0.35 * sin(2 * PI * 82.41 * t) + 0.25 * sin(2 * PI * 164.81 * t) +
                0.20 * sin(2 * PI * 196.00 * t) + 0.20 * sin(2 * PI * 246.94 * t)
            (v * 32000.0).roundToInt().coerceIn(-32767, 32767).toShort()
        }
        val fPcm = ShortArray(2048) { i ->
            val t = i.toDouble() / 22050.0
            val v = 0.35 * sin(2 * PI * 87.31 * t) + 0.25 * sin(2 * PI * 174.61 * t) +
                0.20 * sin(2 * PI * 220.00 * t) + 0.20 * sin(2 * PI * 261.63 * t)
            (v * 32000.0).roundToInt().coerceIn(-32767, 32767).toShort()
        }
        val emRes = ChordDetectorEngine.verifyTargetChord(
            emPcm, emPcm.size, 22050, listOf("Em", "F"), chroma, "Em", 0, 0, 0.0, true
        )
        val fRes = ChordDetectorEngine.verifyTargetChord(
            fPcm, fPcm.size, 22050, listOf("Em", "F"), chroma, "F", 0, 0, 0.0, true
        )
        assertEquals("Em", emRes.detectedChord)
        assertTrue(emRes.targetMatched)
        assertEquals("F", fRes.detectedChord)
        assertTrue(fRes.targetMatched)

        // Expanded Top-12 muted string diagnostics include F, Fmaj7, Cadd9, Em7
        val fWeak = FloatArray(2048) { i ->
            val t = i.toDouble() / 22050.0
            (0.4 * sin(2 * PI * 87.31 * t) + 0.3 * sin(2 * PI * 130.81 * t)).toFloat()
        }
        val diagFEn = ChordDetectorEngine.diagnoseMutedStrings(fWeak, 22050, "F", true)
        assertTrue("Expected barre/muted tip for F, got: $diagFEn", diagFEn.contains("Mute check", ignoreCase = true))

        // Out-of-domain 7th/add9 chords abstain in CNN domain check
        assertTrue(OnDeviceChordCnnVerifier.isSupportedCanonicalTriad("C"))
        assertTrue(OnDeviceChordCnnVerifier.isSupportedCanonicalTriad("Am"))
        assertTrue(OnDeviceChordCnnVerifier.isSupportedCanonicalTriad("C/G"))
        assertFalse(OnDeviceChordCnnVerifier.isSupportedCanonicalTriad("Fmaj7"))
        assertFalse(OnDeviceChordCnnVerifier.isSupportedCanonicalTriad("Cadd9"))
        assertFalse(OnDeviceChordCnnVerifier.isSupportedCanonicalTriad("Em7"))
    }

    @Test
    fun testManifestHasZeroInternetPermissionAndEnglishCatalogHasNoCjkLeakage() {
        val manifestFile = listOf(
            File("src/main/AndroidManifest.xml"),
            File("app/src/main/AndroidManifest.xml"),
            File("android-app/app/src/main/AndroidManifest.xml")
        ).firstOrNull { it.isFile } ?: error("AndroidManifest.xml not found")
        val manifest = manifestFile.readText(Charsets.UTF_8)
        assertFalse(
            "Offline-only DaishuTuner build must NOT declare android.permission.INTERNET",
            manifest.contains("android.permission.INTERNET")
        )

        val catFile = listOf(
            File("src/main/assets/catalog.json"),
            File("app/src/main/assets/catalog.json"),
            File("android-app/app/src/main/assets/catalog.json")
        ).firstOrNull { it.isFile } ?: error("catalog.json not found")
        val bundle = CatalogRepository.parseCatalogJson(catFile.readText(Charsets.UTF_8))

        val cjkRegex = Regex("[\u4e00-\u9fff]")
        bundle.tunings.forEach { preset ->
            val enName = CatalogLocalization.tuningName(preset, preferEnglish = true)
            assertFalse("Tuning ${preset.id} leaked CJK in English: $enName", cjkRegex.containsMatchIn(enName))
        }
        bundle.chords.forEach { chord ->
            val enChord = CatalogLocalization.chordName(chord, preferEnglish = true)
            assertFalse("Chord ${chord.symbol} leaked CJK in English: $enChord", cjkRegex.containsMatchIn(enChord))
        }
        bundle.songs.forEach { song ->
            val enTitle = CatalogLocalization.songTitle(song, preferEnglish = true)
            val enCat = CatalogLocalization.songCategory(song, preferEnglish = true)
            val enDiff = CatalogLocalization.songDifficulty(song, preferEnglish = true)
            val enArtist = CatalogLocalization.songArtist(song, preferEnglish = true)
            assertFalse("Song ${song.id} title leaked CJK: $enTitle", cjkRegex.containsMatchIn(enTitle))
            assertFalse("Song ${song.id} category leaked CJK: $enCat", cjkRegex.containsMatchIn(enCat))
            assertFalse("Song ${song.id} difficulty leaked CJK: $enDiff", cjkRegex.containsMatchIn(enDiff))
            assertFalse("Song ${song.id} artist leaked CJK: $enArtist", cjkRegex.containsMatchIn(enArtist))
        }
    }
}

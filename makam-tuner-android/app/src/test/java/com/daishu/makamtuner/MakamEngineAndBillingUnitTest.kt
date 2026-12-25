package com.daishu.makamtuner

import com.daishu.makamtuner.billing.MakamEntitlementSnapshot
import com.daishu.makamtuner.billing.MakamProFeature
import com.daishu.makamtuner.billing.PlanTier
import com.daishu.makamtuner.core.AiBottleneckType
import com.daishu.makamtuner.core.HOLDRIAN_COMMA_CENTS
import com.daishu.makamtuner.core.HitGrade
import com.daishu.makamtuner.core.MakamAdaptiveArranger
import com.daishu.makamtuner.core.MakamDifficulty
import com.daishu.makamtuner.core.MakamPracticeEvaluator
import com.daishu.makamtuner.core.MakamRank
import com.daishu.makamtuner.core.MakamSafetyGuard
import com.daishu.makamtuner.core.MakamSafetyLevel
import com.daishu.makamtuner.core.MakamSongCatalog
import com.daishu.makamtuner.core.MakamTheoryCatalog
import com.daishu.makamtuner.core.MakamIntonationMode
import com.daishu.makamtuner.core.MakamIntonationProfile
import com.daishu.makamtuner.core.MakamPerformanceCalibration
import com.daishu.makamtuner.core.MakamPitchValidation
import com.daishu.makamtuner.core.MakamPitchValidationSample
import com.daishu.makamtuner.core.MicrotonalPitchEngine
import com.daishu.makamtuner.core.MicrotonalSystem
import com.daishu.makamtuner.core.MicrotonalTarget
import com.daishu.makamtuner.core.NoteAttempt
import com.daishu.makamtuner.core.formatMicrotonalOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.pow

class MakamEngineAndBillingUnitTest {

    @Test
    fun testMicrotonalEngineLocksBaglamaOudAndTurkishSegahAndArabicQuarterTone() {
        val engine = MicrotonalPitchEngine(22050, 2048, 512)

        // 1. Bağlama Alt Tel D4 (293.66 Hz) with onset transient skip (3 frames)
        val baglamaPreset = MakamTheoryCatalog.TUNING_PRESETS.first { it.id == "baglama_kisa_duzen" }
        val courseTargets = baglamaPreset.courses.map { c ->
            MicrotonalTarget(
                id = c.courseIndex,
                label = c.noteLabel,
                subLabel = c.nameTr,
                targetHz = c.targetHz(440.0, 0),
                isThinSteel = c.isThinSteel,
                hasOctaveBamString = c.hasOctaveBamString
            )
        }
        val pcmD4 = MicrotonalPitchEngine.generateSyntheticTone(293.66, 22050, 8192)
        val resD4 = engine.pushPcm16(pcmD4, pcmD4.size, courseTargets, null)
        assertNotNull(resD4)
        assertFalse(resD4!!.silent)
        assertEquals("D4", resD4.matchedLabel)
        assertTrue("Expected |cents| <= 2.5, got ${resD4.rawCents}", abs(resD4.rawCents) <= 2.5)
        assertTrue(resD4.inTune)

        // 2. Turkish 53-TET Rast 3rd degree (Segâh = 17 Holdrian komas above A3 = ~384.9 cents -> ~274.8 Hz)
        engine.reset()
        val rastScale = MakamTheoryCatalog.MAKAM_SCALES.first { it.id == "rast" }
        val trTargets = rastScale.targetDegreesHz(kararMidi = 57, a4Hz = 440.0, system = MicrotonalSystem.TURKISH_53_TET)
        val segahTrHz = 440.0 * 2.0.pow(((57 + (17.0 * HOLDRIAN_COMMA_CENTS) / 100.0) - 69.0) / 12.0)
        val pcmSegahTr = MicrotonalPitchEngine.generateSyntheticTone(segahTrHz, 22050, 8192)
        val resSegahTr = engine.pushPcm16(pcmSegahTr, pcmSegahTr.size, trTargets, null)
        assertNotNull(resSegahTr)
        assertTrue(resSegahTr!!.matchedLabel.startsWith("Segâh"))
        assertTrue("Expected Turkish Segâh |cents| <= 2.5, got ${resSegahTr.rawCents}", abs(resSegahTr.rawCents) <= 2.5)
        assertTrue(resSegahTr.inTune)

        // 3. Arabic 24-TET Rast 3rd degree (350 cents above A3 = ~269.3 Hz)
        engine.reset()
        val arTargets = rastScale.targetDegreesHz(kararMidi = 57, a4Hz = 440.0, system = MicrotonalSystem.ARABIC_24_TET)
        val segahArHz = 440.0 * 2.0.pow(((57 + 3.50) - 69.0) / 12.0)
        val pcmSegahAr = MicrotonalPitchEngine.generateSyntheticTone(segahArHz, 22050, 8192)
        val resSegahAr = engine.pushPcm16(pcmSegahAr, pcmSegahAr.size, arTargets, null)
        assertNotNull(resSegahAr)
        assertTrue(resSegahAr!!.matchedLabel.startsWith("Segâh"))
        assertTrue("Expected Arabic 24-TET |cents| <= 2.5, got ${resSegahAr.rawCents}", abs(resSegahAr.rawCents) <= 2.5)
        assertTrue(resSegahAr.inTune)

        // 4. Turkish Oud lowest Bam string C#2 (~69.30 Hz)
        engine.reset()
        val oudPreset = MakamTheoryCatalog.TUNING_PRESETS.first { it.id == "oud_turkish_std" }
        val oudTargets = oudPreset.courses.map { c ->
            MicrotonalTarget(c.courseIndex, c.noteLabel, c.nameTr, c.targetHz(440.0, 0))
        }
        val pcmCSharp2 = MicrotonalPitchEngine.generateSyntheticTone(69.30, 22050, 8192)
        val resOud = engine.pushPcm16(pcmCSharp2, pcmCSharp2.size, oudTargets, null)
        assertNotNull(resOud)
        assertEquals("C#2", resOud!!.matchedLabel)
        assertTrue("Expected Oud C#2 |cents| <= 3.0, got ${resOud.rawCents}", abs(resOud.rawCents) <= 3.0)
    }

    @Test
    fun testOnsetTransientSkipIgnoresInitialPickFrames() {
        val engine = MicrotonalPitchEngine(22050, 2048, 512)
        val targets = listOf(MicrotonalTarget(1, "Re (D4)", "Alt Tel", 293.66))
        val earlyPcm = MicrotonalPitchEngine.generateSyntheticTone(293.66, 22050, 2560)
        val rEarly = engine.pushPcm16(earlyPcm, earlyPcm.size, targets, null)
        assertNotNull(rEarly)
        assertTrue("First onset frame should be suppressed as transient", rEarly!!.silent)

        val steadyPcm = MicrotonalPitchEngine.generateSyntheticTone(293.66, 22050, 2048)
        val rSteady = engine.pushPcm16(steadyPcm, steadyPcm.size, targets, null)
        assertNotNull(rSteady)
        assertFalse("Post-onset steady frames must report active pitch", rSteady!!.silent)
    }

    @Test
    fun testAutoModePreventsAdjacentUpwardCourseJumpMaskingOverTension() {
        val engine = MicrotonalPitchEngine(22050, 2048, 512)
        val guard = MakamSafetyGuard()
        val baglamaPreset = MakamTheoryCatalog.TUNING_PRESETS.first { it.id == "baglama_kisa_duzen" }
        val courseTargets = baglamaPreset.courses.map { c ->
            MicrotonalTarget(
                id = c.courseIndex,
                label = c.noteLabel,
                subLabel = c.nameTr,
                targetHz = c.targetHz(440.0, 0),
                isThinSteel = c.isThinSteel,
                hasOctaveBamString = c.hasOctaveBamString
            )
        }

        // First lock onto Orta Tel (G3 = 196.0 Hz, courseIndex = 2)
        val pcmG3 = MicrotonalPitchEngine.generateSyntheticTone(196.0, 22050, 6144)
        val resG3 = engine.pushPcm16(pcmG3, pcmG3.size, courseTargets, null)
        assertNotNull(resG3)
        val resG3Safe = resG3!!
        assertEquals(2, resG3Safe.matchedId)

        // Tighten Orta Tel continuously sharp past A3 (220Hz) up to +3.5 st (~239.9 Hz)
        val sharpSteps = listOf(1.0, 2.5, 3.5)
        var resSharp = resG3Safe
        var assessment = guard.evaluate(resG3Safe.detectedHz, resG3Safe.targetHz, isNewStringMode = false, isThinSteel = false, nowMs = 1000L)
        for ((stepIdx, st) in sharpSteps.withIndex()) {
            val stepHz = 196.0 * 2.0.pow(st / 12.0)
            for (k in 0 until 4) {
                val pcmSharp = MicrotonalPitchEngine.generateSyntheticTone(stepHz, 22050, 2048)
                val step = engine.pushPcm16(pcmSharp, pcmSharp.size, courseTargets, null)
                if (step != null && !step.silent) resSharp = step
            }
            assessment = guard.evaluate(
                detectedHz = resSharp.detectedHz,
                targetHz = resSharp.targetHz,
                isNewStringMode = false,
                isThinSteel = false,
                nowMs = 1200L + stepIdx * 200L
            )
        }
        // Must stay locked on Orta Tel (course 2), NOT silently jump to Üst Tel A3 (course 3)
        assertEquals("Auto mode must stay on course 2 while tightening sharp", 2, resSharp.matchedId)
        assertEquals(MakamSafetyLevel.DANGER_OVER_TARGET, assessment.level)

        // Manual lockedTargetId always locks to the requested course even at extreme offset
        engine.reset()
        val resManual = engine.pushPcm16(MicrotonalPitchEngine.generateSyntheticTone(233.08, 22050, 6144), 6144, courseTargets, 2)
        assertNotNull(resManual)
        assertEquals(2, resManual!!.matchedId)
    }

    @Test
    fun testTransposedSolfegeTekneGuideAndAuthentic7StringBaglama() {
        val kisa = MakamTheoryCatalog.TUNING_PRESETS.first { it.id == "baglama_kisa_duzen" }
        val totalStrings = kisa.courses.sumOf { it.stringCount }
        assertEquals("Authentic 7-string Bağlama has 3+2+2=7 strings", 7, totalStrings)
        assertEquals(3, kisa.courses.first().stringCount)

        val alt = kisa.courses.first() // D4 (MIDI 62)
        assertEquals("Do", alt.transposedSolfege(-2))
        assertEquals("C4", alt.transposedNoteLabel(-2))
        assertEquals("Do (C4)", alt.displayTitle(-2, solfegeFirst = true))
        assertEquals("C4 (Do)", alt.displayTitle(-2, solfegeFirst = false))

        assertEquals("Si", alt.transposedSolfege(-3))
        assertEquals("B3", alt.transposedNoteLabel(-3))

        // Verify combined transpose + custom cent offset formula
        val baseC4Hz = alt.targetHz(a4Hz = 440.0, kararTransposeSemitones = -2, extraCentOffset = 0.0)
        val sharp50Hz = alt.targetHz(a4Hz = 440.0, kararTransposeSemitones = -2, extraCentOffset = 50.0)
        assertTrue("Expected +50c shift on C4", abs(1200.0 * kotlin.math.ln(sharp50Hz / baseC4Hz) / kotlin.math.ln(2.0) - 50.0) <= 0.1)

        // Tekne Boyu guide: 40-41cm -> Do (-2), 42cm+ -> baglama_uzun_kara (0)
        val tekne40 = MakamTheoryCatalog.TEKNE_KARAR_GUIDES.first { it.id == "tekne_40" }
        val tekne42 = MakamTheoryCatalog.TEKNE_KARAR_GUIDES.first { it.id == "tekne_42" }
        assertEquals(-2, tekne40.semitoneShift)
        assertEquals("baglama_uzun_kara", tekne42.recommendedPresetId)
        assertEquals(0, tekne42.semitoneShift)

        // Microtonal offset formatter distinguishes 53-TET koma vs 24-TET quarter-tone
        assertTrue(formatMicrotonalOffset(-50.0, MicrotonalSystem.TURKISH_53_TET).contains("k"))
        assertTrue(formatMicrotonalOffset(-50.0, MicrotonalSystem.ARABIC_24_TET).contains("qt"))
    }

    @Test
    fun testThinSteelBamWrongPegAtReal43FpsAndExtremeLooseSafetyGuards() {
        val guard = MakamSafetyGuard()
        val targetHz = 293.66 // D4 thin Bağlama steel

        // Thin steel triggers danger at +2.6 semitones
        val highHz = targetHz * 2.0.pow(2.6 / 12.0)
        val danger = guard.evaluate(highHz, targetHz, isNewStringMode = false, isThinSteel = true)
        assertEquals(MakamSafetyLevel.DANGER_OVER_TARGET, danger.level)
        assertTrue(danger.triggerHapticWarning)

        // New-string mode tightens thin steel danger threshold down to +2.0 semitones
        guard.reset()
        val newStrHz = targetHz * 2.0.pow(2.1 / 12.0)
        val newStrDanger = guard.evaluate(newStrHz, targetHz, isNewStringMode = true, isThinSteel = true)
        assertEquals(MakamSafetyLevel.DANGER_OVER_TARGET, newStrDanger.level)

        // Bam companion octave confusion at +12 semitones when hasOctaveBamString == true
        guard.reset()
        val octHz = targetHz * 2.0
        val bam = guard.evaluate(octHz, targetHz, isNewStringMode = false, hasOctaveBamString = true)
        assertEquals(MakamSafetyLevel.BAM_OCTAVE_CONFUSION, bam.level)
        assertTrue(bam.triggerHapticWarning)

        // Non-Bam string at +12 semitones must NOT be downgraded from DANGER_OVER_TARGET
        guard.reset()
        val nonBamOver = guard.evaluate(octHz, targetHz, isNewStringMode = false, hasOctaveBamString = false)
        assertEquals(MakamSafetyLevel.DANGER_OVER_TARGET, nonBamOver.level)

        // Rapid tension rise (> +2.0 st inside 1.5s while sharp)
        guard.reset()
        guard.evaluate(targetHz * 2.0.pow(-1.5 / 12.0), targetHz, isNewStringMode = false, isThinSteel = true, nowMs = 1000L)
        val rapid = guard.evaluate(targetHz * 2.0.pow(0.9 / 12.0), targetHz, isNewStringMode = false, isThinSteel = true, nowMs = 1700L)
        assertEquals(MakamSafetyLevel.DANGER_OVER_TARGET, rapid.level)

        // Wrong-peg watchdog at REAL production 43fps frame rate (165 frames * 23ms = ~3.8s)
        guard.reset()
        val stuckHz = targetHz * 2.0.pow(0.8 / 12.0)
        var wrongPegLevel = MakamSafetyLevel.SAFE
        var wrongPegHaptic = false
        for (frame in 0..165) {
            val jitter = if (frame % 2 == 0) 1.0008 else 0.9992
            val res = guard.evaluate(
                stuckHz * jitter,
                targetHz,
                isNewStringMode = false,
                nowMs = 1000L + frame * 23L
            )
            wrongPegLevel = res.level
            wrongPegHaptic = res.triggerHapticWarning
        }
        assertEquals(MakamSafetyLevel.WRONG_PEG_NO_CHANGE, wrongPegLevel)
        assertTrue(wrongPegHaptic)

        // Extreme flat (< -5.0 st) warns not to loosen peg out of hole
        guard.reset()
        val veryLooseHz = targetHz * 2.0.pow(-6.0 / 12.0)
        val loose = guard.evaluate(veryLooseHz, targetHz, isNewStringMode = false, nowMs = 1000L)
        assertEquals(MakamSafetyLevel.EXTREME_FLAT_LOOSE, loose.level)
        assertFalse(loose.triggerHapticWarning)
    }

    @Test
    fun testExpandedPresetsUsulCatalogAndEntitlementEnforcement() {
        assertEquals(15, MakamTheoryCatalog.TUNING_PRESETS.size)
        assertTrue(MakamTheoryCatalog.TUNING_PRESETS.any { it.id == "cura_baglama" })
        assertTrue(MakamTheoryCatalog.TUNING_PRESETS.any { it.id == "divan_sazi" })
        assertTrue(MakamTheoryCatalog.TUNING_PRESETS.any { it.id == "persian_tar" })

        assertEquals(6, MakamTheoryCatalog.USUL_PATTERNS.size)
        val aksak = MakamTheoryCatalog.USUL_PATTERNS.first { it.id == "aksak_9_8" }
        val devri = MakamTheoryCatalog.USUL_PATTERNS.first { it.id == "devri_hindi_7_8" }
        val curcuna = MakamTheoryCatalog.USUL_PATTERNS.first { it.id == "curcuna_10_8" }
        assertEquals(9, aksak.beats.size)
        assertEquals(7, devri.beats.size)
        assertEquals(10, curcuna.beats.size)

        val free = MakamEntitlementSnapshot(tier = PlanTier.FREE)
        val pro = MakamEntitlementSnapshot(tier = PlanTier.PRO, activeProductId = "makam_pro_yearly")

        val baglamaStd = MakamTheoryCatalog.TUNING_PRESETS.first { it.id == "baglama_kisa_duzen" }
        val misket = MakamTheoryCatalog.TUNING_PRESETS.first { it.id == "baglama_misket" }
        val tanbur = MakamTheoryCatalog.TUNING_PRESETS.first { it.id == "tanbur_std" }
        val rast = MakamTheoryCatalog.MAKAM_SCALES.first { it.id == "rast" }
        val hicaz = MakamTheoryCatalog.MAKAM_SCALES.first { it.id == "hicaz" }
        val saba = MakamTheoryCatalog.MAKAM_SCALES.first { it.id == "saba" }

        // Generous Free Tier: Bağlama standard + Misket/Abdal/Cura/Divan, Rast/Uşşak/Hicaz/Hüseyni/Nihavend, and 5 Usuls are Free!
        assertTrue(free.canUseTuning(baglamaStd))
        assertTrue(free.canUseTuning(misket))
        assertFalse(free.canUseTuning(tanbur))
        assertTrue(free.canUseScale(rast))
        assertTrue(free.canUseScale(hicaz))
        assertFalse(free.canUseScale(saba))
        assertTrue(free.canUseUsul(aksak))
        assertTrue(free.canUseUsul(devri))
        assertFalse(free.canUseUsul(curcuna))
        assertFalse(free.canAccess(MakamProFeature.REGIONAL_TUNINGS))
        assertFalse(free.canAccess(MakamProFeature.CUSTOM_CENT_OFFSET))
        assertFalse(free.canAccess(MakamProFeature.USUL_RHYTHMS))

        assertTrue(pro.canUseTuning(tanbur))
        assertTrue(pro.canUseScale(saba))
        assertTrue(pro.canUseUsul(curcuna))
        assertTrue(pro.canAccess(MakamProFeature.REGIONAL_TUNINGS))
        assertTrue(pro.canAccess(MakamProFeature.CUSTOM_CENT_OFFSET))
        assertTrue(pro.canAccess(MakamProFeature.USUL_RHYTHMS))

        // Core always-free enforcement overrides accidental isProOnly=true flags on core presets/scales/usuls
        assertTrue(free.canUseTuning(baglamaStd.copy(isProOnly = true)))
        assertTrue(free.canUseScale(rast.copy(isProOnly = true)))
        assertTrue(free.canUseUsul(aksak.copy(isProOnly = true)))
        assertFalse(MakamEntitlementSnapshot.isCoreAlwaysFree("tanbur_std"))
    }

    @Test
    fun testPhase1PublicDomainSongsAdaptiveArrangerAiCoachAndMasteryRank() {
        assertEquals(6, MakamSongCatalog.SONGS.size)
        for (song in MakamSongCatalog.SONGS) {
            assertTrue("${song.id} must have >= 24 full-arrangement notes", song.notes.size >= 24)
            for (note in song.notes) {
                assertTrue("${song.id} note Hz in valid range", note.targetHz in 60.0..1100.0)
            }
        }

        // L1 CIRAK simplifies all courses onto Alt Tel (courseIndex = 1)
        val canakkale = MakamSongCatalog.SONGS.first { it.id == "canakkale" }
        val cirakNotes = MakamAdaptiveArranger.arrange(canakkale, MakamDifficulty.CIRAK)
        assertTrue(cirakNotes.all { it.courseIndex == 1 })

        // Evaluator supports vocal octave folding (D3 humming matches D4 target within 18c)
        val firstTarget = cirakNotes.first()
        val (gradeOct, centsOct) = MakamPracticeEvaluator.evaluatePitchHit(
            detectedHz = firstTarget.targetHz * 0.5,
            target = firstTarget,
            difficulty = MakamDifficulty.CIRAK
        )
        assertEquals(HitGrade.PERFECT, gradeOct)
        assertTrue(abs(centsOct) <= 1.0)

        // AI Coach detects sharp Koma bias (+24c) and pinpoints weakest 4-note drill window
        val attempts = canakkale.notes.mapIndexed { idx, n ->
            if (n.isMicrotonalKoma) {
                NoteAttempt(idx, n.labelTr, n.targetHz, n.targetHz * 1.014, 24.0, true, HitGrade.OFF_PITCH)
            } else {
                NoteAttempt(idx, n.labelTr, n.targetHz, n.targetHz, 0.0, false, HitGrade.PERFECT)
            }
        }
        val diag = MakamPracticeEvaluator.diagnoseSession(attempts, maxCombo = 3, isWeeklyChallenge = true)
        assertEquals(AiBottleneckType.KOMA_TOO_SHARP, diag.bottleneck)
        assertEquals(24, diag.avgKomaCentsBias)
        assertTrue(diag.drillStartIdx in 0..canakkale.notes.lastIndex)
        assertTrue(diag.drillEndIdx >= diag.drillStartIdx)

        // Cultural Rank progression & Song entitlement gating
        assertEquals(MakamRank.CIRAK, MakamRank.forXp(0))
        assertEquals(MakamRank.KALFA, MakamRank.forXp(200))
        assertEquals(MakamRank.USTA, MakamRank.forXp(500))
        assertEquals(MakamRank.ASIK, MakamRank.forXp(2100))

        val free = MakamEntitlementSnapshot(tier = PlanTier.FREE)
        val pro = MakamEntitlementSnapshot(tier = PlanTier.PRO)
        val harmandali = MakamSongCatalog.SONGS.first { it.id == "harmandali_9_8" }
        val longa = MakamSongCatalog.SONGS.first { it.id == "nihavend_longa" }
        assertTrue(free.canUseSong(harmandali))
        assertFalse(free.canUseSong(longa))
        assertTrue(pro.canUseSong(longa))
        assertTrue(free.canUseSong(harmandali.copy(isProOnly = true)))
    }
    @Test
    fun testSafetyHistoryIsIsolatedWhenAutoModeChangesCourse() {
        val guard = MakamSafetyGuard()
        val targetHz = 293.66
        val stuckPitchHz = targetHz * 2.0.pow(0.30 / 12.0)

        // A stable but off-pitch reading on course 1 should eventually raise the stuck-peg warning.
        var sameCourseAssessment = guard.evaluate(
            stuckPitchHz, targetHz, isNewStringMode = false,
            nowMs = 0L, courseId = 1
        )
        for (ts in listOf(1000L, 2000L, 3000L, 3600L)) {
            sameCourseAssessment = guard.evaluate(
                stuckPitchHz, targetHz, isNewStringMode = false,
                nowMs = ts, courseId = 1
            )
        }
        assertEquals(MakamSafetyLevel.WRONG_PEG_NO_CHANGE, sameCourseAssessment.level)

        // Auto matching switches to course 2. The first sample must not inherit course 1's history.
        val switchedCourseAssessment = guard.evaluate(
            stuckPitchHz, targetHz, isNewStringMode = false,
            nowMs = 3700L, courseId = 2
        )
        assertEquals(MakamSafetyLevel.SAFE, switchedCourseAssessment.level)

        // Once course 2 has accumulated its own stable history, its own warning still works.
        var courseTwoAssessment = switchedCourseAssessment
        for (ts in listOf(4700L, 5700L, 6700L, 7300L)) {
            courseTwoAssessment = guard.evaluate(
                stuckPitchHz, targetHz, isNewStringMode = false,
                nowMs = ts, courseId = 2
            )
        }
        assertEquals(MakamSafetyLevel.WRONG_PEG_NO_CHANGE, courseTwoAssessment.level)
    }

    @Test
    fun testPerformerIntonationProfileOffsetsAreExplicitAndDoNotClaimExpertValidation() {
        val rast = MakamTheoryCatalog.MAKAM_SCALES.first { it.id == "rast" }
        val theory = rast.targetDegreesHz(
            kararMidi = 57, a4Hz = 440.0,
            system = MicrotonalSystem.TURKISH_53_TET
        ).first { it.label.startsWith("Segâh") }

        val performerProfile = MakamIntonationProfile.performerCalibrated(
            id = "performer-session-001",
            sourceLabel = "Authorized performer calibration session 001",
            offsetsCentsByScaleDegree = mapOf("rast" to mapOf(3 to 12.5)),
            sourceId = "recording-session-001",
            instrument = "Bağlama",
            tradition = "Central Anatolian",
            sampleCount = 12,
            recordingConsentGranted = true
        )
        val calibrated = rast.targetDegreesHz(
            kararMidi = 57, a4Hz = 440.0,
            system = MicrotonalSystem.TURKISH_53_TET,
            intonationProfile = performerProfile
        ).first { it.label.startsWith("Segâh") }

        val measuredShiftCents = 1200.0 * kotlin.math.ln(calibrated.targetHz / theory.targetHz) / kotlin.math.ln(2.0)
        assertTrue("Performer offset must be applied to the actual target frequency", abs(measuredShiftCents - 12.5) < 0.01)
        assertEquals(MakamIntonationMode.PERFORMER_CALIBRATED, calibrated.referenceMode)
        assertEquals(12.5, calibrated.referenceAdjustmentCents, 0.001)
        assertFalse("Calibration is not expert validation unless explicitly reviewed", performerProfile.expertValidated)
        assertTrue(performerProfile.statusLabel.contains("unverified"))
    }

    @Test
    fun testIntonationProfilesRejectUnboundedOrNonFiniteOffsets() {
        val tooLarge = runCatching {
            MakamIntonationProfile.custom(
                id = "bad",
                sourceLabel = "test",
                offsetsCentsByScaleDegree = mapOf("rast" to mapOf(3 to 150.0))
            )
        }
        assertTrue(tooLarge.isFailure)

        val notFinite = runCatching {
            MakamIntonationProfile.custom(
                id = "bad-nan",
                sourceLabel = "test",
                offsetsCentsByScaleDegree = mapOf("rast" to mapOf(3 to Double.NaN))
            )
        }
        assertTrue(notFinite.isFailure)

        val missingProvenance = runCatching {
            MakamIntonationProfile.performerCalibrated(
                id = "missing-source",
                sourceLabel = "unknown",
                offsetsCentsByScaleDegree = mapOf("rast" to mapOf(3 to 4.0)),
                sourceId = "",
                instrument = "Bağlama",
                tradition = "unknown",
                sampleCount = 1,
                recordingConsentGranted = true
            )
        }
        assertTrue("Performer offsets without traceable source must be rejected", missingProvenance.isFailure)

        val noConsent = runCatching {
            MakamIntonationProfile.performerCalibrated(
                id = "no-consent",
                sourceLabel = "test",
                offsetsCentsByScaleDegree = mapOf("rast" to mapOf(3 to 4.0)),
                sourceId = "session-2",
                instrument = "Bağlama",
                tradition = "Central Anatolian",
                sampleCount = 4,
                recordingConsentGranted = false
            )
        }
        assertTrue("Performer recordings require documented consent", noConsent.isFailure)
    }

    @Test
    fun testPerformanceCalibrationUsesMedianAndRequiresEnoughConsentedSamples() {
        val calibration = MakamPerformanceCalibration(
            sourceId = "session-2026-12-09-001",
            sourceLabel = "Authorized Bağlama calibration session",
            instrument = "Bağlama",
            tradition = "Central Anatolian",
            recordingConsentGranted = true
        )
        listOf(10.0, 11.0, 12.0, 13.0, 80.0).forEach {
            calibration.record("rast", 3, it)
        }
        assertEquals(5, calibration.sampleCount())
        val profile = calibration.buildProfile(minSamplesPerDegree = 5)
        assertEquals(12.0, profile.offsetCents("rast", 3), 0.001)
        assertFalse(profile.expertValidated)
        assertTrue(profile.statusLabel.contains("unverified"))

        val incomplete = MakamPerformanceCalibration(
            sourceId = "session-incomplete",
            sourceLabel = "Authorized session",
            instrument = "Oud",
            tradition = "Turkish",
            recordingConsentGranted = true
        )
        listOf(1.0, 2.0, 3.0).forEach { incomplete.record("rast", 3, it) }
        assertTrue("Calibration must reject insufficient per-degree samples", runCatching {
            incomplete.buildProfile(minSamplesPerDegree = 5)
        }.isFailure)

        assertTrue("Calibration must reject missing consent", runCatching {
            MakamPerformanceCalibration(
                sourceId = "no-consent",
                sourceLabel = "session",
                instrument = "Oud",
                tradition = "Arabic",
                recordingConsentGranted = false
            )
        }.isFailure)
    }


    @Test
    fun testMakamPitchValidationReportsBiasMaeMedianP95AndRejections() {
        val target = 220.0
        fun sample(id: String, cents: Double, clarity: Double = 0.95) =
            MakamPitchValidationSample(
                sampleId = id,
                scaleId = "rast",
                degreeIndex = 3,
                recordingSessionId = "session-001",
                instrumentId = "baglama_short",
                traditionId = "central_anatolian",
                referenceMode = MakamIntonationMode.THEORY_GRID,
                targetHz = target,
                detectedHz = target * 2.0.pow(cents / 1200.0),
                clarity = clarity
            )

        val report = MakamPitchValidation.evaluate(
            listOf(
                sample("a", 1.0),
                sample("b", -2.0),
                sample("c", 3.0),
                sample("d", -4.0),
                sample("e", 20.0),
                sample("low-confidence", 0.0, 0.2)
            ),
            minClarity = 0.5,
            toleranceCents = 5.0
        )

        assertEquals(5, report.sampleCount)
        assertEquals(1, report.rejectedSampleCount)
        assertEquals(1, report.recordingSessionCount)
        assertEquals(5, report.byScaleDegree["rast#3"]?.sampleCount)
        assertEquals(3.6, report.meanBiasCents, 0.05)
        assertEquals(6.0, report.meanAbsoluteErrorCents, 0.05)
        assertEquals(3.0, report.medianAbsoluteErrorCents, 0.05)
        assertEquals(20.0, report.p95AbsoluteErrorCents, 0.05)
        assertEquals(80.0, report.withinTolerancePercent, 0.05)
        assertEquals(MakamIntonationMode.THEORY_GRID, report.referenceMode)
    }

    @Test
    fun testMakamPitchValidationRejectsMixedReferenceCohorts() {
        val base = MakamPitchValidationSample(
            sampleId = "sample-1",
            scaleId = "rast",
            degreeIndex = 1,
            recordingSessionId = "session-oud-001",
            instrumentId = "oud_turkish",
            traditionId = "istanbul_turkish",
            referenceMode = MakamIntonationMode.THEORY_GRID,
            targetHz = 220.0,
            detectedHz = 220.0,
            clarity = 0.9
        )
        val mixedInstrument = base.copy(sampleId = "sample-2", instrumentId = "baglama_short")
        assertTrue(runCatching {
            MakamPitchValidation.evaluate(listOf(base, mixedInstrument))
        }.isFailure)

        val mixedMode = base.copy(
            sampleId = "sample-3",
            referenceMode = MakamIntonationMode.PERFORMER_CALIBRATED
        )
        assertTrue(runCatching {
            MakamPitchValidation.evaluate(listOf(base, mixedMode))
        }.isFailure)
    }

    @Test
    fun testMakamCompleteCalibrationRejectsMissingScaleDegrees() {
        val calibration = MakamPerformanceCalibration(
            sourceId = "complete-check",
            sourceLabel = "Consented test recording",
            instrument = "Bağlama",
            tradition = "Central Anatolian",
            recordingConsentGranted = true
        )
        repeat(5) { calibration.record("rast", 1, 2.0) }
        assertTrue(runCatching {
            calibration.buildCompleteProfile(
                expectedDegreesByScale = mapOf("rast" to setOf(1, 2)),
                minSamplesPerDegree = 5
            )
        }.isFailure)

        val complete = MakamPerformanceCalibration(
            sourceId = "complete-cohort",
            sourceLabel = "Consented complete test cohort",
            instrument = "Bağlama",
            tradition = "Central Anatolian",
            recordingConsentGranted = true
        )
        repeat(5) { complete.record("rast", 1, 2.0) }
        repeat(5) { complete.record("rast", 2, -3.0) }
        val profile = complete.buildCompleteProfile(
            expectedDegreesByScale = mapOf("rast" to setOf(1, 2)),
            minSamplesPerDegree = 5
        )
        assertEquals(2.0, profile.offsetCents("rast", 1), 0.001)
        assertEquals(-3.0, profile.offsetCents("rast", 2), 0.001)
        assertFalse(profile.expertValidated)
    }


    @Test
    fun testPerformerIntonationProfileChangesReferenceWithoutChangingTheoryGrid() {
        val scale = MakamTheoryCatalog.MAKAM_SCALES.first()
        val theory = scale.targetDegreesHz(
            kararMidi = 60,
            a4Hz = 440.0,
            system = MicrotonalSystem.TURKISH_53_TET,
            intonationProfile = MakamIntonationProfile.THEORY_GRID
        )
        val performer = MakamIntonationProfile.performerCalibrated(
            id = "performer-central-anatolian",
            sourceLabel = "Consented labelled test cohort",
            offsetsCentsByScaleDegree = mapOf(scale.id to mapOf(1 to 12.0)),
            sourceId = "cohort-001",
            instrument = "Bağlama",
            tradition = "Central Anatolian",
            sampleCount = 12,
            recordingConsentGranted = true
        )
        val calibrated = scale.targetDegreesHz(
            kararMidi = 60,
            a4Hz = 440.0,
            system = MicrotonalSystem.TURKISH_53_TET,
            intonationProfile = performer
        )
        val theoryTarget = theory.first { it.label.startsWith(scale.degrees.first().nameTr) }
        val calibratedTarget = calibrated.first { it.label.startsWith(scale.degrees.first().nameTr) }
        val shiftCents = 1200.0 * kotlin.math.ln(calibratedTarget.targetHz / theoryTarget.targetHz) / kotlin.math.ln(2.0)
        assertEquals(12.0, shiftCents, 0.01)
        assertEquals(MakamIntonationMode.THEORY_GRID, theoryTarget.referenceMode)
        assertEquals(MakamIntonationMode.PERFORMER_CALIBRATED, calibratedTarget.referenceMode)
        assertFalse(performer.expertValidated)
    }

    @Test
    fun testArabicOudHicazResists50HzMainsHumAndPreservesMissingFundamentalLowOud() {
        val sr = 22050
        val engine = MicrotonalPitchEngine(sr, 2048, 512)
        val oudTargets = MakamTheoryCatalog.TUNING_PRESETS.first { it.id == "oud_arabic_std" }.courses.map { c ->
            MicrotonalTarget(c.courseIndex, c.noteLabel, c.nameTr, c.targetHz(440.0, 0))
        }

        fun synthWithHum(freqHz: Double, humAmp: Double, count: Int = 10240): ShortArray {
            val out = ShortArray(count)
            for (i in 0 until count) {
                val t = i.toDouble() / sr
                val w = 0.45 * kotlin.math.sin(2.0 * kotlin.math.PI * freqHz * t) +
                    0.70 * kotlin.math.sin(4.0 * kotlin.math.PI * freqHz * t) +
                    humAmp * kotlin.math.sin(2.0 * kotlin.math.PI * 50.0 * t)
                out[i] = (w * 15000.0).toInt().coerceIn(-32767, 32767).toShort()
            }
            return out
        }

        // 1. Arabic Oud Hicaz seg04 (105.11 Hz) & seg05 (131.76 Hz) with strong 50 Hz AC hum
        for (freq in listOf(105.11, 131.76)) {
            engine.reset()
            val pcm = synthWithHum(freq, humAmp = 0.35)
            val res = engine.pushPcm16(pcm, pcm.size, listOf(MicrotonalTarget(1, "ref", "", freq)), lockedTargetId = 1)
            assertNotNull(res)
            val errCents = 1200.0 * kotlin.math.ln(res!!.detectedHz / freq) / kotlin.math.ln(2.0)
            assertTrue("Expected ${freq}Hz +/-4.0c under strong 50Hz hum, got ${res.detectedHz}Hz (${errCents}c)", abs(errCents) <= 4.0)
        }

        // 2. True missing-fundamental low Oud C2 (65.41 Hz) and C#2 (69.30 Hz)
        fun synthMissingFundamental(freqHz: Double, count: Int = 10240): ShortArray {
            val out = ShortArray(count)
            for (i in 0 until count) {
                val t = i.toDouble() / sr
                val w = 0.22 * kotlin.math.sin(2.0 * kotlin.math.PI * freqHz * t) +
                    0.72 * kotlin.math.sin(2.0 * kotlin.math.PI * 2.0 * freqHz * t) +
                    0.45 * kotlin.math.sin(2.0 * kotlin.math.PI * 3.0 * freqHz * t) +
                    0.25 * kotlin.math.sin(2.0 * kotlin.math.PI * 4.0 * freqHz * t)
                out[i] = (w * 15000.0).toInt().coerceIn(-32767, 32767).toShort()
            }
            return out
        }

        for (freq in listOf(65.41, 69.30)) {
            engine.reset()
            val pcm = synthMissingFundamental(freq)
            val res = engine.pushPcm16(pcm, pcm.size, oudTargets, lockedTargetId = null)
            assertNotNull(res)
            val errCents = 1200.0 * kotlin.math.ln(res!!.detectedHz / freq) / kotlin.math.ln(2.0)
            assertTrue("Expected low Oud ${freq}Hz +/-3.5c with missing fundamental, got ${res.detectedHz}Hz (${errCents}c)", abs(errCents) <= 3.5)
        }
    }

}

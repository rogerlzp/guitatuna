package com.guitatuna.app

import com.guitatuna.app.core.AdaptiveArrangementEngine
import com.guitatuna.app.core.ChordDetectorEngine
import com.guitatuna.app.core.CoachPhrasingEngine
import com.guitatuna.app.core.DiagnosisFacts
import com.guitatuna.app.core.OnDeviceChordCnnVerifier
import com.guitatuna.app.core.NoteHighwayEngine
import com.guitatuna.app.core.OnlineScoreFollower
import com.guitatuna.app.core.PlaybackPlanCompiler
import com.guitatuna.app.core.ScoreTheoryEngine
import com.guitatuna.app.core.SongPlayLevel
import com.guitatuna.app.core.TeacherAdvice
import com.guitatuna.app.core.TransitionBottleneckTracker
import com.guitatuna.app.core.VirtualGuitarEngine
import com.guitatuna.app.data.CatalogRepository
import com.guitatuna.app.data.SongItem
import com.guitatuna.app.data.SongStems
import com.guitatuna.app.learner.LearnerEngine
import com.guitatuna.app.learner.SongSection
import com.guitatuna.app.ui.screens.SplashGuitarMotif
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs

class PhaseBCoachFeaturesUnitTest {

    @Test
    fun testFourLevelAdaptiveDeScalingSimplification() {
        val sampleBars = listOf(1 to "C", 2 to "G/B", 3 to "F", 4 to "Bm")

        val lv1 = AdaptiveArrangementEngine.adaptProgression(sampleBars, SongPlayLevel.L1_ROOT_PULSE)
        assertEquals(listOf("C (根音)", "B (根音)", "F (根音)", "B (根音)"), lv1.map { it.displayChord })

        val lv2 = AdaptiveArrangementEngine.adaptProgression(sampleBars, SongPlayLevel.L2_SIMPLE_OPEN_CHORD)
        assertEquals(listOf("C", "G", "Fmaj7", "Bm7"), lv2.map { it.displayChord })

        val lv3 = AdaptiveArrangementEngine.adaptProgression(listOf(1 to "Cadd9", 2 to "G/B"), SongPlayLevel.L3_STANDARD_RHYTHM)
        assertEquals(listOf("C", "G/B"), lv3.map { it.displayChord })

        val lv4 = AdaptiveArrangementEngine.adaptProgression(sampleBars, SongPlayLevel.L4_ORIGINAL_GROOVE)
        assertEquals(listOf("C", "G/B", "F", "Bm"), lv4.map { it.displayChord })
    }

    @Test
    fun testBottleneckTrackerTriggersTwoBarWaitMicroLoopAfterRepeatedMisses() {
        val tracker = TransitionBottleneckTracker()

        // First miss on C -> F at bar 4: no micro-loop triggered yet
        val first = tracker.recordTransition(bar = 4, fromChord = "C", toChord = "F", hit = false, totalBars = 12)
        assertNull(first)

        // Second miss on C -> F at bar 8: triggers 2-bar Wait-Mode micro-loop at bars 7..8 @ 0.75x
        val second = tracker.recordTransition(bar = 8, fromChord = "C", toChord = "F", hit = false, totalBars = 12)
        assertNotNull(second)
        assertEquals("C->F", second!!.transitionKey)
        assertEquals(7, second.loopStartBar)
        assertEquals(8, second.loopEndBar)
        assertEquals("WAIT", second.recommendedMode)
        assertEquals(0.75, second.recommendedSpeed, 1e-6)
        assertTrue(second.missCount >= 2)
    }

    @Test
    fun testCoachPhrasingRewriteOnlyGuardrail() {
        val facts = DiagnosisFacts(
            issueCode = "CHORD_MISMATCH",
            targetChord = "F",
            detectedChord = "C",
            timingDeltaMs = 120,
            bottleneckBar = 7,
            transitionKey = "C->F",
            prescriptionMinutes = 1
        )
        val local = CoachPhrasingEngine.renderLocalTemplate(facts)
        assertTrue(CoachPhrasingEngine.passesRewriteGuardrail(facts, local))
        assertTrue(local.oneMinuteAction.contains("1 分钟"))

        // Bad hallucinated advice (claims perfection or omits target chord) must be rejected by guardrail
        val hallucinated = TeacherAdvice(
            headline = "弹得非常棒",
            body = "你的演奏绝对完美，无需练习",
            oneMinuteAction = "直接下一首",
            factsEchoHash = local.factsEchoHash,
            source = "fake_llm"
        )
        assertFalse(CoachPhrasingEngine.passesRewriteGuardrail(facts, hallucinated))
    }

    @Test
    fun testOnDeviceChordCnnVerifierLoadsMatchesGoldenLogitsAndFast() {
        val gcnnFile = listOf(
            File("src/main/assets/models/chord_verifier_v1.gcnn"),
            File("app/src/main/assets/models/chord_verifier_v1.gcnn"),
            File("android-app/app/src/main/assets/models/chord_verifier_v1.gcnn")
        ).firstOrNull { it.exists() }
        assertNotNull("Missing bundled GCNN1 asset", gcnnFile)
        assertTrue("GCNN1 size must stay under 400KB", gcnnFile!!.length() in 10_000..400_000)

        val verifier = gcnnFile.inputStream().use { OnDeviceChordCnnVerifier.loadFromStream(it) }
        assertEquals(1, OnDeviceChordCnnVerifier.canonicalClassForSymbol("C/E"))
        assertEquals(22, OnDeviceChordCnnVerifier.canonicalClassForSymbol("Am7"))

        val evalFile = listOf(
            File("../../private/datasets/guitarset_ccby/models/chord_verifier_v1_eval.json"),
            File("../private/datasets/guitarset_ccby/models/chord_verifier_v1_eval.json"),
            File("private/datasets/guitarset_ccby/models/chord_verifier_v1_eval.json")
        ).firstOrNull { it.exists() }

        if (evalFile != null) {
            val root = JSONObject(evalFile.readText(Charsets.UTF_8))
            val golden = root.getJSONArray("golden_samples")
            assertTrue(golden.length() >= 1)
            for (gIdx in 0 until golden.length()) {
                val sample = golden.getJSONObject(gIdx)
                val pcmArr = sample.getJSONArray("pcm16")
                val pcm = ShortArray(pcmArr.length()) { pcmArr.getInt(it).toShort() }
                val expLogits = sample.getJSONArray("logits")

                val pred = verifier.predictFromPcm16(pcm, pcm.size, OnDeviceChordCnnVerifier.SR)
                var maxDiff = 0.0
                for (c in 0 until OnDeviceChordCnnVerifier.NUM_CLASSES) {
                    val d = abs(pred.logits[c].toDouble() - expLogits.getDouble(c))
                    if (d > maxDiff) maxDiff = d
                }
                assertTrue("PCM->FFT->CNN Java vs Python max logit diff=$maxDiff > 1e-2", maxDiff < 1e-2)
            }

            // Benchmark latency over 50 iterations (< 5ms per 2048-pt frame)
            val s0 = golden.getJSONObject(0).getJSONArray("pcm16")
            val pcm = ShortArray(s0.length()) { s0.getInt(it).toShort() }
            val t0 = System.nanoTime()
            repeat(50) {
                verifier.predictFromPcm16(pcm, pcm.size, OnDeviceChordCnnVerifier.SR)
            }
            val avgMs = (System.nanoTime() - t0) / 50_000_000.0
            assertTrue("Expected < 5ms/frame inference, got ${avgMs}ms", avgMs < 5.0)
        }

        // Verify conservative ChordDetectorEngine hook does not crash with/without global model
        val cTpl = mapOf("C" to doubleArrayOf(1.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 0.0))
        val dummyPcm = ShortArray(2048) { (12000 * kotlin.math.sin(2.0 * kotlin.math.PI * 261.63 * it / 22050.0)).toInt().toShort() }
        try {
            OnDeviceChordCnnVerifier.installGlobalInstance(verifier)
            val resWithCnn = ChordDetectorEngine.verifyTargetChord(dummyPcm, dummyPcm.size, 22050, listOf("C"), cTpl, "C", 0, 0, 0.0)
            assertFalse(resWithCnn.silent)
        } finally {
            OnDeviceChordCnnVerifier.installGlobalInstance(null)
        }
    }

    @Test
    fun testPhaseDRealImportedMeasuresAndMicroLoopBarBoundsAndSplashTiming() {
        val (emptyMeasures, emptyStems) = CatalogRepository.buildRealMeasuresAndStems(
            chordsOut = emptyList(),
            bpm = 120
        )
        assertTrue(emptyMeasures.isEmpty())
        assertTrue(emptyStems.guitar.isEmpty())
        assertTrue(emptyStems.bass.isEmpty())
        assertTrue(emptyStems.drums.isEmpty())

        val (measures, stems) = CatalogRepository.buildRealMeasuresAndStems(
            chordsOut = listOf("C", "G", "Am", "F"),
            bpm = 120
        )
        assertEquals(4, measures.size)
        assertEquals(8, stems.guitar.size)
        assertEquals(4, stems.bass.size)
        assertTrue(stems.guitar[0].midis != stems.guitar[4].midis)
        assertTrue(stems.bass[0].midi != stems.bass[2].midi)

        val dummySong = SongItem(
            id = "test_song",
            title = "Test",
            artist = "Test",
            category = "Pop",
            license = "PD",
            instrument = "guitar",
            tuningId = "guitar_standard_6",
            arrangedKey = "C",
            capo = 0,
            bpm = 120,
            timeSignature = "4/4",
            beatsPerBar = 4,
            difficultyLabel = "L1",
            hasBarre = false,
            chords = listOf("C", "G", "Am", "F"),
            simplifiedChords = listOf("C", "G", "Am", "F"),
            tags = emptyList(),
            summary = "",
            chordPro = "",
            totalMs = 8000L,
            tabMeasures = measures,
            stems = stems
        )
        val section = SongSection(
            sectionId = "sec_1",
            label = "Verse",
            barStart = 1,
            barEnd = 4,
            sectionSkills = emptyList(),
            hardestChange = null,
            chords = listOf("C", "G", "Am", "F")
        )
        val follower = OnlineScoreFollower.buildForSection(
            song = dummySong,
            section = section,
            transpose = 0,
            simplify = false,
            baseKey = "C",
            barStart = 3,
            barEnd = 4
        )
        assertEquals(listOf(3, 4), follower.steps.map { it.bar })
        assertEquals(listOf("Am", "F"), follower.steps.map { it.expectedChord })

        assertEquals(2800L, SplashGuitarMotif.recommendedStageDurationMs(true))
        assertEquals(2200L, SplashGuitarMotif.recommendedStageDurationMs(false))
    }

    @Test
    fun testCapoConstraintCompilerSolvesBarreKeyAndExplainsDiff() {
        val beginnerKnown = setOf("C", "G", "Am", "Em", "D", "A", "E", "Dm")
        val planE = AdaptiveArrangementEngine.compileSongPlan(
            originalChords = listOf("E", "B", "C#m", "G#m"),
            baseKey = "E",
            baseCapo = 0,
            knownChords = beginnerKnown,
            level = SongPlayLevel.L2_SIMPLE_OPEN_CHORD,
            instrument = "guitar",
            allowCapoSearch = true
        )
        assertEquals(4, planE.recommendedCapo)
        assertEquals(4, planE.capoShift)
        assertEquals(listOf("C", "G", "Am", "Em"), planE.compiledChords)
        assertTrue(planE.eliminatedBarreCount >= 3)
        assertEquals(1.0, planE.openChordRatio, 1e-6)
        assertEquals(1.0, planE.knownChordRatio, 1e-6)
        assertTrue(planE.diffEntries.any { it.originalChord == "B" && it.compiledChord == "G" && it.reasonZh.contains("Capo 4") })
        assertTrue(planE.diffEntries.any { it.originalChord == "C#m" && it.compiledChord == "Am" })

        val planOpen = AdaptiveArrangementEngine.compileSongPlan(
            originalChords = listOf("C", "G", "Am", "Em"),
            baseKey = "C",
            baseCapo = 0,
            knownChords = beginnerKnown,
            level = SongPlayLevel.L2_SIMPLE_OPEN_CHORD
        )
        assertEquals(0, planOpen.recommendedCapo)
        assertEquals(0, planOpen.capoShift)
        assertTrue(planOpen.diffEntries.isEmpty())

        val planL4 = AdaptiveArrangementEngine.compileSongPlan(
            originalChords = listOf("E", "B", "C#m", "G#m"),
            baseKey = "E",
            baseCapo = 0,
            knownChords = beginnerKnown,
            level = SongPlayLevel.L4_ORIGINAL_GROOVE
        )
        assertEquals(0, planL4.capoShift)
        assertEquals(listOf("E", "B", "C#m", "G#m"), planL4.compiledChords)
        assertTrue(planL4.diffEntries.isEmpty())
    }

    @Test
    fun testAll60RealCatalogSongsOpenCleanlyAcrossSongDetailAndVirtualGuitar() {
        val catFile = listOf(
            File("app/src/main/assets/catalog.json"),
            File("src/main/assets/catalog.json"),
            File("android-app/app/src/main/assets/catalog.json")
        ).firstOrNull { it.exists() }
        assertNotNull("catalog.json must exist for full catalog smoke test", catFile)
        val bundle = CatalogRepository.parseCatalogJson(catFile!!.readText(Charsets.UTF_8))
        assertTrue("Expected >= 58 songs in catalog.json", bundle.songs.size >= 58)

        val furElise = bundle.songs.firstOrNull { it.id == "pd_fur_elise" || it.title.contains("爱丽丝") }
        assertNotNull("pd_fur_elise must be present in catalog.json", furElise)

        val chromaLookup = CatalogRepository.buildChromaLookup(bundle.chords)
        assertTrue(chromaLookup.isNotEmpty())

        bundle.songs.forEach { song ->
            val bestArr = LearnerEngine.findBestArrangement(song, emptySet(), allowCapoSearch = true)
            assertNotNull(bestArr)
            val sections = LearnerEngine.extractSections(song, emptyMap())
            assertTrue("Song ${song.id} produced no sections", sections.isNotEmpty())
            val firstSec = sections.first()

            SongPlayLevel.entries.forEach { level ->
                val plan = AdaptiveArrangementEngine.compileSongPlan(
                    originalChords = song.chords.ifEmpty { song.simplifiedChords },
                    baseKey = song.arrangedKey,
                    baseCapo = song.capo,
                    knownChords = emptySet(),
                    level = level,
                    instrument = song.instrument,
                    allowCapoSearch = true
                )
                val shapeSemitones = -plan.capoShift
                val parsed = ScoreTheoryEngine.parseChordPro(
                    song.chordPro, shapeSemitones, level.levelIndex <= 2, false, song.arrangedKey
                )
                assertNotNull(parsed.blocks)
                val highway = NoteHighwayEngine.buildSongHighway(
                    song, firstSec.barStart, firstSec.barEnd, shapeSemitones, level.levelIndex <= 2
                )
                assertNotNull(highway)
                val follower = OnlineScoreFollower.buildForSection(
                    song, firstSec, shapeSemitones, level.levelIndex <= 2, song.arrangedKey, firstSec.barStart, firstSec.barEnd
                )
                assertTrue(follower.steps.isNotEmpty())
            }

            val compiledAudio = PlaybackPlanCompiler.compile(song)
            assertTrue("Song ${song.id} compiled GPL1 empty", compiledAudio.gpl1Bytes.isNotEmpty())

            val prog = VirtualGuitarEngine.extractChordProgressionFromSong(song)
            assertTrue(prog.isNotEmpty())
            val tuning = bundle.tunings.find { it.id == song.tuningId } ?: bundle.tunings.first()
            val pat = VirtualGuitarEngine.ALL_PATTERNS.first()
            val steps = VirtualGuitarEngine.buildPlayAlongSteps(prog, pat, tuning, bundle.chords, song.instrument)
            assertTrue(steps.isNotEmpty())
            val paHighway = NoteHighwayEngine.buildPlayAlongHighway(steps, pat)
            assertNotNull(paHighway)
        }
    }
}

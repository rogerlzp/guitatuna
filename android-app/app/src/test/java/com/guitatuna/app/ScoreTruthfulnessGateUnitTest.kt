package com.guitatuna.app

import com.guitatuna.app.core.NoteHighwayEngine
import com.guitatuna.app.core.OnlineScoreFollower
import com.guitatuna.app.core.PlaybackPlanCompiler
import com.guitatuna.app.core.ScoreTrustPolicy
import com.guitatuna.app.data.CatalogRepository
import com.guitatuna.app.data.GuitarStemEvent
import com.guitatuna.app.data.SongItem
import com.guitatuna.app.data.SongStems
import com.guitatuna.app.data.TabEvent
import com.guitatuna.app.data.TabMeasure
import com.guitatuna.app.data.TabNote
import com.guitatuna.app.learner.SongSection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScoreTruthfulnessGateUnitTest {

    private fun sampleVerifiedSong(): SongItem {
        val measures = listOf(
            TabMeasure(
                events = listOf(
                    TabEvent(
                        bar = 1,
                        beat = 1.0,
                        dur = 2.0,
                        notes = listOf(TabNote(stringNum = 5, fret = 3)),
                        chord = "C",
                        stroke = "↓",
                        lyric = "la"
                    )
                )
            )
        )
        val stems = SongStems(
            lead = emptyList(),
            guitar = listOf(GuitarStemEvent(ms = 0L, midis = listOf(48, 52, 55), chord = "C")),
            bass = emptyList(),
            drums = emptyList()
        )
        return SongItem(
            id = "verified_song",
            title = "Verified",
            artist = "PD",
            category = "Folk",
            license = "Public Domain",
            instrument = "guitar",
            tuningId = "guitar_standard",
            arrangedKey = "C",
            capo = 0,
            bpm = 100,
            timeSignature = "4/4",
            beatsPerBar = 4,
            difficultyLabel = "入门",
            hasBarre = false,
            chords = listOf("C"),
            simplifiedChords = listOf("C"),
            tags = emptyList(),
            summary = "verified",
            chordPro = "{title: Verified}\n[C]la",
            totalMs = 2400L,
            tabMeasures = measures,
            stems = stems,
            sourceType = "builtin_pd",
            reviewState = "VERIFIED",
            isPrivateImport = false,
            arrangementSource = "source_tab",
            arrangementStatus = "SOURCE_TAB_PRESENT",
            confidenceStatus = "VERIFIED"
        )
    }

    @Test
    fun scoreTrustPolicyEnforcesPlaybackFollowAndPublishMatrix() {
        val verified = sampleVerifiedSong()
        assertTrue(ScoreTrustPolicy.hasPlayableSourceTab(verified))
        assertFalse(ScoreTrustPolicy.needsReview(verified))
        assertTrue(ScoreTrustPolicy.canPlayMultiTrackBacking(verified))
        assertTrue(ScoreTrustPolicy.canRunNoteHighwayOrFollow(verified))
        assertTrue(ScoreTrustPolicy.canPublishToPublicCatalog(verified))
        assertNull(ScoreTrustPolicy.blockReasonForPlayback(verified))
        assertNull(ScoreTrustPolicy.blockReasonForFollow(verified))
        assertNull(ScoreTrustPolicy.blockReasonForPublish(verified))

        val noSourceTab = verified.copy(
            tabMeasures = emptyList(),
            stems = SongStems(emptyList(), emptyList(), emptyList(), emptyList()),
            arrangementSource = "none",
            arrangementStatus = "NO_SOURCE_TAB",
            reviewState = "PRIVATE_DRAFT",
            isPrivateImport = true
        )
        assertFalse(ScoreTrustPolicy.hasPlayableSourceTab(noSourceTab))
        assertFalse(ScoreTrustPolicy.canPlayMultiTrackBacking(noSourceTab))
        assertFalse(ScoreTrustPolicy.canRunNoteHighwayOrFollow(noSourceTab))
        assertFalse(ScoreTrustPolicy.canPublishToPublicCatalog(noSourceTab))
        assertNotNull(ScoreTrustPolicy.blockReasonForPlayback(noSourceTab))
        assertNotNull(ScoreTrustPolicy.blockReasonForFollow(noSourceTab))

        val needsReview = verified.copy(
            reviewState = "NEEDS_REVIEW",
            confidenceStatus = "NEEDS_REVIEW",
            warnings = listOf("MusicXML contains multi-voice or complex tuplets")
        )
        assertTrue(ScoreTrustPolicy.needsReview(needsReview))
        assertFalse(ScoreTrustPolicy.canPlayMultiTrackBacking(needsReview))
        assertFalse(ScoreTrustPolicy.canRunNoteHighwayOrFollow(needsReview))
        assertFalse(ScoreTrustPolicy.canPublishToPublicCatalog(needsReview))
    }

    @Test
    fun compilersAndEnginesBlockNoSourceTabAndNeedsReviewSongs() {
        val verified = sampleVerifiedSong()
        val section = SongSection(
            sectionId = "sec_1",
            label = "Main",
            barStart = 1,
            barEnd = 1,
            sectionSkills = emptyList(),
            hardestChange = null,
            chords = verified.chords
        )

        val okPlan = PlaybackPlanCompiler.compile(verified)
        assertTrue(okPlan.eventCount > 0)
        assertTrue(NoteHighwayEngine.buildSongHighway(verified, 1, 1).isNotEmpty())
        assertTrue(OnlineScoreFollower.buildForSection(verified, section, 0, false, "C").steps.isNotEmpty())

        val noSourceTab = verified.copy(
            tabMeasures = emptyList(),
            arrangementSource = "none",
            arrangementStatus = "NO_SOURCE_TAB",
            reviewState = "PRIVATE_DRAFT",
            isPrivateImport = true
        )
        assertEquals(0, PlaybackPlanCompiler.compile(noSourceTab).eventCount)
        assertTrue(NoteHighwayEngine.buildSongHighway(noSourceTab, 1, 1).isEmpty())
        assertTrue(OnlineScoreFollower.buildForSection(noSourceTab, section, 0, false, "C").steps.isEmpty())

        val needsReview = verified.copy(
            reviewState = "NEEDS_REVIEW",
            confidenceStatus = "NEEDS_REVIEW",
            warnings = listOf("Simplified rhythm detected")
        )
        assertEquals(0, PlaybackPlanCompiler.compile(needsReview).eventCount)
        assertTrue(NoteHighwayEngine.buildSongHighway(needsReview, 1, 1).isEmpty())
        assertTrue(OnlineScoreFollower.buildForSection(needsReview, section, 0, false, "C").steps.isEmpty())
    }

    @Test
    fun parseCatalogJsonPreservesProvenanceAndFailsClosedOnMissingReviewState() {
        val json = """
        {
          "tunings": [],
          "chords": [],
          "songs": [
            {
              "id": "xml_draft_1",
              "title": "XML Draft",
              "source_type": "user_musicxml",
              "arrangement_source": "none",
              "arrangement_status": "NO_SOURCE_TAB",
              "review_required": true,
              "warnings": ["Contains rests/backup/forward"],
              "provenance": {
                "confidence_status": "NEEDS_REVIEW",
                "parser_version": "musicxml-v1",
                "source_sha256": "abcdef1234567890"
              },
              "tab_measures": [],
              "stems": { "lead": [], "guitar": [ { "ms": 0, "midis": [48] } ], "bass": [], "drums": [] }
            }
          ]
        }
        """.trimIndent()

        val bundle = CatalogRepository.parseCatalogJson(json)
        assertEquals(1, bundle.songs.size)
        val song = bundle.songs.first()
        assertEquals("NO_SOURCE_TAB", song.arrangementStatus)
        assertEquals("none", song.arrangementSource)
        assertEquals("NEEDS_REVIEW", song.reviewState)
        assertEquals("NEEDS_REVIEW", song.confidenceStatus)
        assertEquals("musicxml-v1", song.parserVersion)
        assertEquals("abcdef1234567890", song.sourceSha256)
        assertEquals(1, song.warnings.size)
        assertEquals("", song.arrangedKey)
        assertEquals("", song.stems.guitar.first().chord)
        assertFalse(ScoreTrustPolicy.canPlayMultiTrackBacking(song))
        assertFalse(ScoreTrustPolicy.canRunNoteHighwayOrFollow(song))
        assertFalse(ScoreTrustPolicy.canPublishToPublicCatalog(song))
    }
}

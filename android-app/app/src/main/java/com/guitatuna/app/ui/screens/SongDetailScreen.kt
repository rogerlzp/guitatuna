package com.guitatuna.app.ui.screens

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.guitatuna.app.R
import com.guitatuna.app.core.MusicXmlExporter
import com.guitatuna.app.core.PracticeMicRecorder
import com.guitatuna.app.core.PracticeTakePlayer
import com.guitatuna.app.core.PracticeTakeSummary
import androidx.core.content.FileProvider
import android.content.Intent
import java.io.File
import com.guitatuna.app.core.AutoTempoState
import com.guitatuna.app.core.ChordDetectorEngine
import com.guitatuna.app.core.GuitarAudioEngine
import com.guitatuna.app.core.HighwayHitState
import com.guitatuna.app.core.NoteHighwayEngine
import com.guitatuna.app.core.OnlineScoreFollower
import com.guitatuna.app.core.OpsTelemetryClient
import com.guitatuna.app.core.ScoreTheoryEngine
import com.guitatuna.app.core.ScoreTrustPolicy
import com.guitatuna.app.core.StemKind
import com.guitatuna.app.core.TrustBlockCode
import com.guitatuna.app.data.CatalogLocalization
import com.guitatuna.app.data.CatalogRepository
import com.guitatuna.app.data.ChordVoicing
import com.guitatuna.app.data.SongItem
import com.guitatuna.app.data.TuningPreset
import com.guitatuna.app.learner.EvidenceSource
import com.guitatuna.app.learner.LearnerEngine
import com.guitatuna.app.learner.LearnerRepository
import com.guitatuna.app.learner.LearnerState
import com.guitatuna.app.learner.PracticeAttempt
import com.guitatuna.app.learner.PracticeIssue
import com.guitatuna.app.learner.PracticeLaunchConfig
import com.guitatuna.app.core.AdaptiveArrangementEngine
import com.guitatuna.app.core.BottleneckRecommendation
import com.guitatuna.app.core.SongPlayLevel
import com.guitatuna.app.core.TransitionBottleneckTracker
import com.guitatuna.app.learner.PracticeMode
import com.guitatuna.app.learner.ReviewReminderScheduler
import com.guitatuna.app.learner.ScoredChordEvent
import com.guitatuna.app.learner.SongSection
import com.guitatuna.app.ui.ResponsiveSpec
import com.guitatuna.app.ui.components.NoteHighwayView
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

private fun hasExternalHeadsetConnected(audioManager: AudioManager?): Boolean {
    if (audioManager == null) return false
    return try {
        val devices = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        devices.any { dev ->
            when (dev.type) {
                AudioDeviceInfo.TYPE_WIRED_HEADSET,
                AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
                AudioDeviceInfo.TYPE_USB_HEADSET,
                AudioDeviceInfo.TYPE_USB_DEVICE,
                AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
                AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> true
                else -> Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    (dev.type == AudioDeviceInfo.TYPE_BLE_HEADSET || dev.type == AudioDeviceInfo.TYPE_BLE_SPEAKER)
            }
        }
    } catch (_: Throwable) {
        false
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SongDetailScreen(
    spec: ResponsiveSpec,
    song: SongItem,
    tunings: List<TuningPreset>,
    chords: List<ChordVoicing>,
    currentTuningId: String,
    audioEngine: GuitarAudioEngine,
    learnerState: LearnerState,
    learnerRepo: LearnerRepository,
    onLearnerStateChanged: (LearnerState) -> Unit,
    launchConfig: PracticeLaunchConfig? = null,
    onBack: () -> Unit,
    onJumpToTuning: (String) -> Unit,
    onOpenInVirtualGuitar: () -> Unit = {}
) {
    val context = LocalContext.current
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val localizedRootSuffix = " (${stringResource(R.string.play_level_root_suffix)})"
    val audioManager = remember(context) { context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager }
    fun detectExternalRoute(): Boolean {
        val diagRoute = audioEngine.readDiagnostics().outputRoute.lowercase()
        if (diagRoute in setOf("wired", "bluetooth", "usb")) return true
        if (diagRoute == "speaker") return false
        return hasExternalHeadsetConnected(audioManager)
    }
    var isHeadsetConnected by remember(audioManager) {
        mutableStateOf(detectExternalRoute())
    }
    var autoMutedStemsByMic by remember { mutableStateOf<Set<String>>(emptySet()) }
    val lyricsScrollState = rememberScrollState()
    val tabScrollState = rememberScrollState()
    val stemsScrollState = rememberScrollState()
    val gameScrollState = rememberScrollState()
    var activeCapoShift by remember(song.id) { mutableIntStateOf(0) }
    var showAdvancedDrawer by remember(song.id) { mutableStateOf(false) }
    val chromaLookup = remember(chords) { CatalogRepository.buildChromaLookup(chords) }
    val homework = launchConfig?.homework

    val fullSectionLabel = stringResource(R.string.song_full_section)
    val fallbackSection = remember(song.id, fullSectionLabel) {
        SongSection(
            sectionId = "sec_full",
            label = fullSectionLabel,
            barStart = 1,
            barEnd = song.tabMeasures.size.coerceAtLeast(1),
            sectionSkills = emptyList(),
            hardestChange = null,
            chords = song.chords
        )
    }
    val sections = remember(song.id, learnerState.skills) {
        LearnerEngine.extractSections(song, learnerState.skills).ifEmpty { listOf(fallbackSection) }
    }
    val initialSec = remember(song.id, launchConfig?.initialSectionId) {
        sections.find { it.sectionId == launchConfig?.initialSectionId } ?: sections.firstOrNull() ?: fallbackSection
    }

    var selectedSectionId by remember(song.id) { mutableStateOf(initialSec.sectionId) }
    val currentSection = sections.find { it.sectionId == selectedSectionId } ?: sections.firstOrNull() ?: fallbackSection

    var practiceMode by remember {
        mutableStateOf(launchConfig?.initialMode ?: PracticeMode.FULL)
    }

    LaunchedEffect(song.id) {
        OpsTelemetryClient.track(
            "song_open",
            mapOf(
                "song_id" to song.id,
                "instrument" to song.instrument,
                "tuning_id" to song.tuningId,
                "entry" to (launchConfig?.entry ?: "library")
            )
        )
    }

    var viewMode by remember {
        mutableStateOf(
            if (launchConfig?.initialMode == PracticeMode.WAIT) "game" else "lyrics"
        )
    }
    val profileDefaultLevel = remember(learnerState.profile.preferredPlayLevel) {
        SongPlayLevel.entries.firstOrNull {
            it.levelIndex == learnerState.profile.preferredPlayLevel
        } ?: SongPlayLevel.L4_ORIGINAL_GROOVE
    }
    val initialPlayLevel = if (homework?.simplify == true || launchConfig?.initialSimplify == true) {
        SongPlayLevel.L2_SIMPLE_OPEN_CHORD
    } else {
        profileDefaultLevel
    }
    var transpose by remember { mutableIntStateOf(launchConfig?.initialTranspose ?: 0) }
    var simplify by remember {
        mutableStateOf(homework?.simplify ?: launchConfig?.initialSimplify ?: (initialPlayLevel.levelIndex <= 2))
    }
    var playLevel by remember(song.id, profileDefaultLevel) {
        mutableStateOf(initialPlayLevel)
    }
    val bottleneckTracker = remember(song.id) { TransitionBottleneckTracker() }
    var recommendedBottleneck by remember(song.id) { mutableStateOf<BottleneckRecommendation?>(null) }
    var toDegree by remember { mutableStateOf(false) }

    var selectedPopupChord by remember { mutableStateOf<ChordVoicing?>(null) }

    var isPlaying by remember { mutableStateOf(false) }
    val canPlayBacking = remember(song) { ScoreTrustPolicy.canPlayMultiTrackBacking(song) }
    val canFollow = remember(song) { ScoreTrustPolicy.canRunNoteHighwayOrFollow(song) }
    val playbackBlockReason = remember(song) {
        when (ScoreTrustPolicy.playbackBlockCode(song)) {
            TrustBlockCode.NO_SOURCE_TAB -> context.getString(R.string.score_trust_no_tab)
            TrustBlockCode.NEEDS_REVIEW -> context.getString(R.string.score_trust_needs_review)
            TrustBlockCode.NO_STEMS -> context.getString(R.string.score_trust_no_stems)
            null -> null
        }
    }
    val followBlockReason = remember(song) {
        when (ScoreTrustPolicy.followBlockCode(song)) {
            TrustBlockCode.NO_SOURCE_TAB -> context.getString(R.string.score_trust_no_tab)
            TrustBlockCode.NEEDS_REVIEW -> context.getString(R.string.score_trust_needs_review)
            TrustBlockCode.NO_STEMS -> context.getString(R.string.score_trust_no_stems)
            null -> null
        }
    }
    val showTrustCard = remember(song) {
        ScoreTrustPolicy.needsReview(song) || !ScoreTrustPolicy.hasPlayableSourceTab(song) || song.isPrivateImport
    }
    var speed by remember {
        mutableDoubleStateOf(
            homework?.speed ?: launchConfig?.initialSpeed ?: 1.0
        )
    }
    var currentBar by remember { mutableIntStateOf(initialSec.barStart) }
    var currentBeat by remember { mutableIntStateOf(1) }
    val totalBars = song.tabMeasures.size.coerceAtLeast(1)
    var loopStartBar by remember { mutableIntStateOf(initialSec.barStart) }
    var loopEndBar by remember { mutableIntStateOf(initialSec.barEnd.coerceAtMost(totalBars)) }
    val stemMute = remember {
        mutableStateMapOf("lead" to false, "guitar" to false, "bass" to false, "drums" to false)
    }
    var speakerOpt by remember { mutableStateOf(audioEngine.isSpeakerOptimizationEnabled()) }

    fun currentMutedStems(): Set<StemKind> {
        val set = HashSet<StemKind>()
        if (stemMute["lead"] == true) set.add(StemKind.LEAD)
        if (stemMute["guitar"] == true) set.add(StemKind.GUITAR)
        if (stemMute["bass"] == true) set.add(StemKind.BASS)
        if (stemMute["drums"] == true) set.add(StemKind.DRUMS)
        return set
    }

    val isMinorKey = song.arrangedKey.endsWith("m")
    val soundingKey = ScoreTheoryEngine.transformChord(
        song.arrangedKey.removeSuffix("m"), transpose, false, false, "C"
    ) + if (isMinorKey) "m" else ""
    val effectiveCapo = (song.capo + activeCapoShift).coerceIn(0, 9)
    val shapeSemitones = transpose - activeCapoShift
    val displayedKey = ScoreTheoryEngine.transformChord(
        song.arrangedKey.removeSuffix("m"), shapeSemitones, false, false, "C"
    ) + if (isMinorKey) "m" else ""

    val compiledPlan = remember(song.id, song.chords, song.arrangedKey, song.capo, learnerState.skills, playLevel, song.instrument) {
        AdaptiveArrangementEngine.compileSongPlan(
            originalChords = song.chords.ifEmpty { song.simplifiedChords },
            baseKey = song.arrangedKey,
            baseCapo = song.capo,
            knownChords = learnerState.knownChordSymbols(),
            level = playLevel,
            instrument = song.instrument,
            allowCapoSearch = true
        )
    }

    val parsedScore = remember(song.chordPro, shapeSemitones, simplify, toDegree, displayedKey, playLevel) {
        val rawParsed = ScoreTheoryEngine.parseChordPro(song.chordPro, shapeSemitones, simplify, toDegree, displayedKey)
        if (playLevel == SongPlayLevel.L4_ORIGINAL_GROOVE || toDegree) {
            rawParsed
        } else {
            val mappedChords = rawParsed.usedChords.map {
                AdaptiveArrangementEngine.simplifyChordForLevel(it, playLevel, localizedRootSuffix)
            }.distinct()
            val mappedBlocks = rawParsed.blocks.map { block ->
                val mappedTokens = block.tokens.map { tk ->
                    if (tk.displayChord.isBlank()) {
                        tk
                    } else {
                        val disp = AdaptiveArrangementEngine.simplifyChordForLevel(tk.displayChord, playLevel, localizedRootSuffix)
                        val rawLookup = tk.lookupChord.ifBlank { tk.displayChord }
                        val lookup = if (playLevel == SongPlayLevel.L1_ROOT_PULSE) {
                            AdaptiveArrangementEngine.extractBassRoot(rawLookup)
                        } else {
                            AdaptiveArrangementEngine.simplifyChordForLevel(rawLookup, playLevel, localizedRootSuffix)
                        }
                        ScoreTheoryEngine.TokenPair(disp, lookup, tk.lyric)
                    }
                }
                ScoreTheoryEngine.ScoreBlock(block.isSection, block.sectionTitle, mappedTokens)
            }
            ScoreTheoryEngine.ParsedScore(mappedBlocks, mappedChords)
        }
    }

    var gameMicOn by remember { mutableStateOf(false) }
    var gameScore by remember { mutableIntStateOf(0) }
    var gameCombo by remember { mutableIntStateOf(0) }
    var gameHits by remember { mutableIntStateOf(0) }
    var gameTotal by remember { mutableIntStateOf(0) }
    var gameFeedback by remember { mutableStateOf(context.getString(R.string.song_feedback_ready)) }
    var gameTimingBadge by remember { mutableStateOf("READY") }
    var gameDiagTip by remember { mutableStateOf(context.getString(R.string.song_diag_default)) }
    val chordTemporalSmoother = remember { ChordDetectorEngine.TemporalChordSmoother() }
    val practiceMicRecorder = remember(context) { PracticeMicRecorder(context) }
    var activeTakePlayer by remember(song.id) { mutableStateOf<PracticeTakePlayer?>(null) }
    var latestPracticeTake by remember(song.id) { mutableStateOf<PracticeTakeSummary?>(null) }
    var isReplayingTake by remember { mutableStateOf(false) }
    var replayPosMs by remember { mutableLongStateOf(0L) }
    val isLightSheet = learnerState.profile.themeMode == "light"
    val sheetBgColor = if (isLightSheet) Color(0xFFF8FAFC) else Color(0xFF0B0F17)
    val sheetCardColor = if (isLightSheet) Color(0xFFFFFFFF) else Color(0xFF131A26)
    val sheetBorderColor = if (isLightSheet) Color(0xFFCBD5E1) else Color(0xFF1F2B3E)
    val sheetPrimaryText = if (isLightSheet) Color(0xFF0F172A) else Color.White
    var showEchoSoftAssist by remember { mutableStateOf(false) }
    var gameTargetChord by remember(song.id, shapeSemitones, simplify, playLevel, displayedKey) {
        mutableStateOf(
            AdaptiveArrangementEngine.simplifyChordForLevel(
                ScoreTheoryEngine.transformChord(
                    currentSection.chords.firstOrNull() ?: song.chords.firstOrNull() ?: "C",
                    shapeSemitones, simplify, false, displayedKey
                ),
                playLevel,
                localizedRootSuffix
            )
        )
    }
    var gameNextChord by remember { mutableStateOf<String?>(null) }
    var waitStepText by remember { mutableStateOf("1 / 1") }
    var sessionStartedAtMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var lastBeatAnchorMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var lastBeatTrackBar by remember { mutableIntStateOf(initialSec.barStart) }
    var lastBeatTrackBeat by remember { mutableIntStateOf(1) }
    var loopAttemptCount by remember { mutableIntStateOf(0) }
    var loopHitCount by remember { mutableIntStateOf(0) }
    var autoTempoState by remember { mutableStateOf(AutoTempoState()) }
    val highwayBlocks = remember(song.id, loopStartBar, loopEndBar, shapeSemitones, simplify) {
        NoteHighwayEngine.buildSongHighway(song, loopStartBar, loopEndBar, shapeSemitones, simplify)
    }
    val highwayHitStates = remember { mutableStateMapOf<Int, HighwayHitState>() }
    val scoredEvents = remember { mutableStateListOf<ScoredChordEvent>() }
    var lastAttemptResult by remember { mutableStateOf<PracticeAttempt?>(null) }

    var scoreFollower by remember(song.id, currentSection.sectionId, loopStartBar, loopEndBar, shapeSemitones, simplify, displayedKey) {
        mutableStateOf(
            OnlineScoreFollower.buildForSection(
                song = song,
                section = currentSection,
                transpose = shapeSemitones,
                simplify = simplify,
                baseKey = displayedKey,
                barStart = loopStartBar,
                barEnd = loopEndBar
            )
        )
    }

    // 设备往返延迟 4 拍实测状态
    var showCalibDialog by remember { mutableStateOf(false) }
    var pendingCalibAfterPermission by remember { mutableStateOf(false) }
    var calibRoute by remember { mutableStateOf(learnerState.calibration.audioRoute) }
    LaunchedEffect(showCalibDialog) {
        if (showCalibDialog) {
            val diagRoute = audioEngine.readDiagnostics().outputRoute.lowercase()
            calibRoute = when (diagRoute) {
                "wired", "usb" -> "wired"
                "bluetooth" -> "bluetooth"
                "speaker" -> "speaker"
                else -> learnerState.calibration.audioRoute
            }
        }
    }
    var calibRunning by remember { mutableStateOf(false) }
    var calibSamples by remember { mutableStateOf(listOf<Int>()) }
    var calibStatus by remember { mutableStateOf(context.getString(R.string.song_calib_initial)) }

    // 1分钟专项小练习状态
    var activeDrillIssue by remember { mutableStateOf<PracticeIssue?>(null) }
    var drillSecondsLeft by remember { mutableIntStateOf(0) }
    var drillRunning by remember { mutableStateOf(false) }
    var drillBeat by remember { mutableIntStateOf(1) }

    fun syncWaitStepDisplay() {
        val cur = scoreFollower.currentStep()
        if (cur != null) {
            gameTargetChord = cur.expectedChord
            gameNextChord = scoreFollower.nextStep()?.expectedChord
            currentBar = cur.bar
            waitStepText = "${scoreFollower.currentStepIndex + 1} / ${scoreFollower.steps.size}"
        } else {
            waitStepText = "${scoreFollower.steps.size} / ${scoreFollower.steps.size}"
            gameNextChord = null
        }
    }

    LaunchedEffect(scoreFollower) {
        syncWaitStepDisplay()
    }

    fun selectSection(secId: String) {
        val sec = sections.find { it.sectionId == secId } ?: return
        selectedSectionId = sec.sectionId
        loopStartBar = sec.barStart
        loopEndBar = sec.barEnd.coerceAtMost(totalBars)
        currentBar = sec.barStart
        scoredEvents.clear()
        lastAttemptResult = null
        scoreFollower = OnlineScoreFollower.buildForSection(
            song = song,
            section = sec,
            transpose = shapeSemitones,
            simplify = simplify,
            baseKey = displayedKey,
            barStart = loopStartBar,
            barEnd = loopEndBar
        )
        syncWaitStepDisplay()
    }

    fun finalizeSectionAttempt() {
        val durSec = ((System.currentTimeMillis() - sessionStartedAtMs) / 1000L).toInt().coerceAtLeast(15)
        val allEvents = if (practiceMode == PracticeMode.WAIT && scoreFollower.events().isNotEmpty()) {
            scoreFollower.events()
        } else {
            scoredEvents.toList()
        }
        val attempt = LearnerEngine.diagnoseAttempt(
            events = allEvents,
            song = song,
            section = currentSection,
            bpmRatio = speed,
            mode = practiceMode,
            calibration = learnerState.calibration,
            nowMs = System.currentTimeMillis()
        )
        val updated = learnerRepo.recordPracticeAttempt(
            attempt = attempt,
            events = allEvents,
            sessionEntry = launchConfig?.entry ?: "library",
            sessionDurationSec = durSec,
            transposeSemitones = transpose,
            simplifyBarre = simplify
        )
        onLearnerStateChanged(updated)
        lastAttemptResult = attempt
        isPlaying = false
        if (gameMicOn) {
            audioEngine.stopMicrophoneStream()
            gameMicOn = false
            chordTemporalSmoother.reset()
            showEchoSoftAssist = false
            practiceMicRecorder.stopAndFinalize()?.let { latestPracticeTake = it }
        }
        OpsTelemetryClient.track(
            "practice_attempt_scored",
            mapOf(
                "song_id" to song.id,
                "section_id" to currentSection.sectionId,
                "mode" to practiceMode.name,
                "accuracy" to attempt.chordAccuracy,
                "confidence" to attempt.confidence,
                "issue_code" to (attempt.primaryIssue?.issueCode ?: "NONE")
            )
        )
        OpsTelemetryClient.track(
            "practice_end",
            mapOf("song_id" to song.id, "duration_sec" to durSec)
        )
    }

    LaunchedEffect(song.id) {
        lyricsScrollState.scrollTo(0)
    }

    // 播放伴奏时自动随歌曲进度平滑滚动歌词，暂停即停；重播开头时自动回顶
    LaunchedEffect(isPlaying, viewMode, speed) {
        if (!isPlaying || viewMode != "lyrics") return@LaunchedEffect
        if (currentBar <= loopStartBar && currentBeat <= 1 && lyricsScrollState.value > 0) {
            lyricsScrollState.scrollTo(0)
        }
        while (isPlaying && viewMode == "lyrics") {
            delay(120L)
            if (lyricsScrollState.maxValue > 0) {
                val estTotalMs = (song.totalMs / speed.coerceAtLeast(0.4)).coerceAtLeast(8000.0)
                val stepPx = ((lyricsScrollState.maxValue * 120.0) / estTotalMs).roundToInt().coerceAtLeast(1)
                lyricsScrollState.scrollTo((lyricsScrollState.value + stepPx).coerceAtMost(lyricsScrollState.maxValue))
            }
        }
    }

    // 1分钟小练习倒计时与采样级节拍器驱动
    LaunchedEffect(drillRunning) {
        val iss = activeDrillIssue
        if (!drillRunning || iss == null) {
            audioEngine.stopMetronome()
            return@LaunchedEffect
        }
        isPlaying = false
        if (gameMicOn) {
            audioEngine.stopMicrophoneStream()
            gameMicOn = false
            chordTemporalSmoother.reset()
            showEchoSoftAssist = false
        }
        audioEngine.startMetronome(iss.drillBpm, 4) { b -> drillBeat = b }
        while (drillRunning && drillSecondsLeft > 0) {
            delay(1000L)
            drillSecondsLeft -= 1
        }
        if (drillSecondsLeft <= 0 && drillRunning) {
            drillRunning = false
            audioEngine.stopMetronome()
            val hasMeasuredMicHits = gameTotal >= 2
            val measuredAcc = if (hasMeasuredMicHits) {
                (gameHits.toDouble() / gameTotal).coerceIn(0.15, 1.0)
            } else {
                0.0
            }
            val skillIds = if (hasMeasuredMicHits) {
                iss.drillChords.map { LearnerEngine.chordSymbolToSkillId(it) }.toMutableList().apply {
                    if (iss.drillChords.size >= 2) {
                        add("change:${iss.drillChords[0]}>${iss.drillChords[1]}")
                    }
                }
            } else {
                emptyList()
            }
            val nextState = learnerRepo.recordQuickDrillOrPitch(
                skillIds = skillIds,
                result = measuredAcc,
                minutes = 1,
                entry = "drill"
            )
            onLearnerStateChanged(nextState)
            val msg = if (hasMeasuredMicHits) {
                context.getString(R.string.song_drill_real_summary_fmt, (measuredAcc * 100).roundToInt())
            } else {
                context.getString(R.string.song_drill_no_audio_summary)
            }
            gameFeedback = msg
            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
        }
    }

    LaunchedEffect(song.id, transpose) {
        audioEngine.prewarmSongAudio(song, transpose)
    }

    LaunchedEffect(isPlaying, canPlayBacking) {
        if (!isPlaying) {
            audioEngine.stopSongPlayback()
            return@LaunchedEffect
        }
        if (!canPlayBacking) {
            isPlaying = false
            audioEngine.stopSongPlayback()
            gameFeedback = playbackBlockReason ?: context.getString(R.string.song_playback_unavailable)
            return@LaunchedEffect
        }
        lastBeatAnchorMs = System.currentTimeMillis()
        audioEngine.startSongPlayback(
            song = song,
            loopStartBar = loopStartBar,
            loopEndBar = loopEndBar,
            speed = speed,
            transpose = transpose,
            mutedStems = currentMutedStems()
        ) { bar, beat, rawChord ->
            val prevBar = lastBeatTrackBar
            if (bar != lastBeatTrackBar || beat != lastBeatTrackBeat) {
                lastBeatAnchorMs = System.currentTimeMillis()
                lastBeatTrackBar = bar
                lastBeatTrackBeat = beat
            }
            if (bar == loopStartBar && prevBar > loopStartBar && autoTempoState.enabled && loopAttemptCount > 0) {
                val loopAcc = loopHitCount.toDouble() / loopAttemptCount
                val nextAuto = NoteHighwayEngine.evaluateLoopForAutoTempo(autoTempoState, loopAcc)
                autoTempoState = nextAuto
                speed = nextAuto.currentSpeed
                loopAttemptCount = 0
                loopHitCount = 0
                highwayHitStates.clear()
            }
            currentBar = bar
            currentBeat = beat
            if (practiceMode != PracticeMode.WAIT && !rawChord.isNullOrEmpty()) {
                val shapeChord = ScoreTheoryEngine.transformChord(rawChord, shapeSemitones, simplify, false, displayedKey)
                gameTargetChord = AdaptiveArrangementEngine.simplifyChordForLevel(shapeChord, playLevel, localizedRootSuffix)
            }
        }
    }

    LaunchedEffect(
        isPlaying,
        loopStartBar,
        loopEndBar,
        speed,
        transpose,
        stemMute["lead"],
        stemMute["guitar"],
        stemMute["bass"],
        stemMute["drums"]
    ) {
        if (isPlaying) {
            audioEngine.updateSongPlaybackParams(
                loopStartBar = loopStartBar,
                loopEndBar = loopEndBar,
                speed = speed,
                transpose = transpose,
                mutedStems = currentMutedStems()
            )
        }
    }

    fun recordJudge(
        hit: Boolean,
        played: String,
        timingTag: String = "PERFECT",
        diag: String = context.getString(R.string.song_diag_verified),
        confidence: Double = 0.86,
        offsetMs: Int = 0,
        changeLatencyMs: Int = 620,
        evidenceSource: EvidenceSource = EvidenceSource.MICROPHONE
    ) {
        gameTotal += 1
        loopAttemptCount += 1
        gameTimingBadge = timingTag
        gameDiagTip = diag
        val prevCh = scoredEvents.lastOrNull()?.targetChord
        scoredEvents.add(
            ScoredChordEvent(
                bar = currentBar,
                targetChord = gameTargetChord,
                prevChord = prevCh,
                detectedChord = played,
                confidence = confidence,
                rawOffsetMs = offsetMs + learnerState.calibration.roundTripLatencyMs,
                changeLatencyMs = changeLatencyMs,
                evidenceSource = evidenceSource
            )
        )
        val curBlock = highwayBlocks.firstOrNull { it.barIndex == currentBar - 1 }
        if (curBlock != null) {
            highwayHitStates[curBlock.id] = when {
                !hit -> HighwayHitState.MISSED
                timingTag == "EARLY" -> HighwayHitState.HIT_EARLY
                timingTag == "LATE" -> HighwayHitState.HIT_LATE
                else -> HighwayHitState.HIT_PERFECT
            }
        }
        if (hit) {
            gameHits += 1
            loopHitCount += 1
            gameCombo += 1
            val timingBonus = if (timingTag == "PERFECT") 25 else 0
            val pts = 100 + gameCombo * 15 + timingBonus
            gameScore += pts
            val tZh = when (timingTag) {
                "EARLY" -> context.getString(R.string.song_timing_early)
                "LATE" -> context.getString(R.string.song_timing_late)
                else -> context.getString(R.string.song_timing_perfect)
            }
            gameFeedback = context.getString(R.string.song_feedback_hit_fmt, tZh, played, pts)
        } else {
            gameCombo = 0
            gameFeedback = context.getString(R.string.song_feedback_detected_fmt, played, gameTargetChord)
        }
        val bn = bottleneckTracker.recordTransition(
            bar = currentBar,
            fromChord = prevCh,
            toChord = gameTargetChord,
            hit = hit,
            changeLatencyMs = changeLatencyMs,
            totalBars = totalBars
        )
        if (bn != null) {
            recommendedBottleneck = bn
        }
    }

    fun muteAllBackingForMicFollow() {
        listOf("guitar", "lead", "bass", "drums").forEach { stemMute[it] = true }
        if (isPlaying) {
            audioEngine.updateSongPlaybackParams(loopStartBar, loopEndBar, speed, transpose, currentMutedStems())
        }
        showEchoSoftAssist = false
        gameDiagTip = context.getString(R.string.song_echo_mic_only_active)
    }

    fun stopGameMicStream() {
        audioEngine.stopMicrophoneStream()
        gameMicOn = false
        chordTemporalSmoother.reset()
        showEchoSoftAssist = false
        practiceMicRecorder.stopAndFinalize()?.let { latestPracticeTake = it }
    }

    fun startGameMic() {
        activeTakePlayer?.release()
        activeTakePlayer = null
        isReplayingTake = false
        practiceMicRecorder.startSession(song.id, song.title)
        chordTemporalSmoother.reset()
        showEchoSoftAssist = false
        var lastJudgedBar = -1
        var prevRms = 0.0
        var lastChordSwitchMs = System.currentTimeMillis()
        var echoRejectStreak = 0
        var smootherTargetKey = ""
        val beatMs = (60000.0 / (song.bpm * speed).coerceAtLeast(35.0)).toInt()
        val latencyMs = learnerState.calibration.roundTripLatencyMs
        val refBuf = FloatArray(16384)
        if (!isHeadsetConnected) {
            val newlyAutoMuted = HashSet<String>(autoMutedStemsByMic)
            for (stemKey in listOf("guitar", "lead")) {
                if (stemMute[stemKey] != true) {
                    stemMute[stemKey] = true
                    newlyAutoMuted.add(stemKey)
                }
            }
            autoMutedStemsByMic = newlyAutoMuted
            if (isPlaying) {
                audioEngine.updateSongPlaybackParams(loopStartBar, loopEndBar, speed, transpose, currentMutedStems())
            }
            gameDiagTip = context.getString(R.string.song_diag_speaker_sub)
        }
        OpsTelemetryClient.track(
            "practice_start",
            mapOf("song_id" to song.id, "section_id" to currentSection.sectionId, "mode" to practiceMode.name)
        )
        sessionStartedAtMs = System.currentTimeMillis()
        lastBeatAnchorMs = sessionStartedAtMs
        val soundingCandidates = parsedScore.usedChords
            .map { sym ->
                val clean = sym.removeSuffix(" (根音)").removeSuffix(localizedRootSuffix).trim()
                if (activeCapoShift != 0) {
                    ScoreTheoryEngine.transformChord(clean, activeCapoShift, false, false, soundingKey)
                } else {
                    clean
                }
            }
            .distinct()
            .ifEmpty { song.chords }
        val ok = audioEngine.startMicrophoneStream(
            sr = 22050,
            enableAec = !isHeadsetConnected,
            onError = {
                gameMicOn = false
                gameFeedback = context.getString(R.string.song_mic_interrupted)
            }
        ) { pcm, len ->
            practiceMicRecorder.onPcmFrame(pcm, len)
            if (practiceMode != PracticeMode.WAIT && lastJudgedBar == currentBar) return@startMicrophoneStream
            val cleanTargetShape = gameTargetChord.removeSuffix(" (根音)").removeSuffix(localizedRootSuffix).trim()
            val soundingTargetChord = if (activeCapoShift != 0) {
                ScoreTheoryEngine.transformChord(cleanTargetShape, activeCapoShift, false, false, soundingKey)
            } else {
                cleanTargetShape
            }
            if (soundingTargetChord != smootherTargetKey) {
                chordTemporalSmoother.reset()
                smootherTargetKey = soundingTargetChord
            }
            val rawOffsetMs = NoteHighwayEngine.computeBeatPhaseOffsetMs(
                System.currentTimeMillis(),
                lastBeatAnchorMs,
                beatMs
            )
            val preferEn = context.resources.configuration.locales[0].language != "zh"
            val refLen = if (!isHeadsetConnected) audioEngine.readRecentReferencePcm(refBuf, refBuf.size) else 0
            val rawVerified = if (refLen > 0) {
                ChordDetectorEngine.verifyTargetChordWithReference(
                    pcm, len, 22050, refBuf, refLen, audioEngine.referenceSampleRateHz(),
                    soundingCandidates, chromaLookup, soundingTargetChord, rawOffsetMs, latencyMs, prevRms,
                    preferEn
                )
            } else {
                ChordDetectorEngine.verifyTargetChord(
                    pcm, len, 22050, soundingCandidates, chromaLookup,
                    soundingTargetChord, rawOffsetMs, latencyMs, prevRms,
                    preferEn
                )
            }
            if (rawVerified.echoRejected) {
                echoRejectStreak += 1
                mainHandler.post {
                    gameDiagTip = context.getString(R.string.song_echo_too_loud)
                    if (echoRejectStreak >= 3 && !isHeadsetConnected) {
                        showEchoSoftAssist = true
                    }
                }
            } else {
                echoRejectStreak = 0
            }
            val verified = chordTemporalSmoother.smooth(rawVerified, soundingTargetChord)
            prevRms = rawVerified.rms
            if (!verified.silent && verified.confidence >= 0.62) {
                val now = System.currentTimeMillis()
                if (practiceMode == PracticeMode.WAIT) {
                    val stepBefore = scoreFollower.currentStep()
                    val adv = scoreFollower.onVerifiedChord(verified, now)
                    if (adv.advanced) {
                        practiceMicRecorder.recordMarker(
                            bar = stepBefore?.bar ?: currentBar,
                            targetChord = stepBefore?.expectedChord ?: gameTargetChord,
                            detectedChord = verified.detectedChord,
                            matched = true,
                            confidence = verified.confidence,
                            timingTag = verified.timingTag
                        )
                        mainHandler.post {
                            val stepBar = stepBefore?.bar ?: currentBar
                            highwayBlocks.firstOrNull { it.barIndex == stepBar - 1 }?.let { blk ->
                                highwayHitStates[blk.id] = HighwayHitState.HIT_PERFECT
                            }
                            val latMs = adv.recordedEvent?.changeLatencyMs ?: 0
                            val bn = bottleneckTracker.recordTransition(
                                bar = stepBar,
                                fromChord = adv.recordedEvent?.prevChord,
                                toChord = adv.recordedEvent?.targetChord ?: gameTargetChord,
                                hit = true,
                                changeLatencyMs = latMs,
                                totalBars = totalBars
                            )
                            if (bn != null) recommendedBottleneck = bn
                            syncWaitStepDisplay()
                            gameHits += 1
                            gameTotal += 1
                            gameCombo += 1
                            gameScore += 120 + gameCombo * 15
                            gameTimingBadge = verified.timingTag
                            gameFeedback = context.getString(R.string.song_wait_hit_fmt, latMs)
                            gameDiagTip = if (adv.completed) {
                                context.getString(R.string.song_wait_section_done)
                            } else if (verified.diagnosisTip.isNotBlank()) {
                                verified.diagnosisTip
                            } else {
                                context.getString(R.string.song_wait_next_prompt_fmt, adv.currentTargetChord ?: "")
                            }
                            if (adv.completed) {
                                finalizeSectionAttempt()
                            }
                        }
                    } else if (!verified.targetMatched && verified.hasOnset && stepBefore != null) {
                        practiceMicRecorder.recordMarker(
                            bar = stepBefore.bar,
                            targetChord = stepBefore.expectedChord,
                            detectedChord = verified.detectedChord,
                            matched = false,
                            confidence = verified.confidence,
                            timingTag = verified.timingTag
                        )
                        mainHandler.post {
                            val bn = bottleneckTracker.recordTransition(
                                bar = stepBefore.bar,
                                fromChord = stepBefore.prevChord,
                                toChord = stepBefore.expectedChord,
                                hit = false,
                                changeLatencyMs = 1500,
                                totalBars = totalBars
                            )
                            if (bn != null) recommendedBottleneck = bn
                            gameFeedback = context.getString(
                                R.string.song_feedback_detected_fmt,
                                verified.detectedChord.ifBlank { "?" },
                                stepBefore.expectedChord
                            )
                            if (verified.diagnosisTip.isNotBlank()) {
                                gameDiagTip = verified.diagnosisTip
                            }
                        }
                    }
                } else {
                    lastJudgedBar = currentBar
                    val lat = (now - lastChordSwitchMs).toInt().coerceIn(220, 3500)
                    lastChordSwitchMs = now
                    val confPct = (verified.confidence * 100).roundToInt()
                    val diagStr = if (verified.diagnosisTip.isNotBlank()) {
                        verified.diagnosisTip
                    } else {
                        context.getString(R.string.song_diag_conf_latency_fmt, confPct, latencyMs)
                    }
                    practiceMicRecorder.recordMarker(
                        bar = currentBar,
                        targetChord = gameTargetChord,
                        detectedChord = verified.detectedChord,
                        matched = verified.targetMatched,
                        confidence = verified.confidence,
                        timingTag = verified.timingTag
                    )
                    mainHandler.post {
                        recordJudge(
                            hit = verified.targetMatched,
                            played = verified.detectedChord,
                            timingTag = verified.timingTag,
                            diag = diagStr,
                            confidence = verified.confidence,
                            offsetMs = verified.calibratedOffsetMs,
                            changeLatencyMs = lat
                        )
                    }
                }
            }
        }
        gameMicOn = ok
        if (!ok) {
            gameFeedback = context.getString(R.string.song_mic_unavailable)
        }
    }

    val micPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        val runCalib = pendingCalibAfterPermission
        pendingCalibAfterPermission = false
        if (granted) {
            if (runCalib) {
                calibRunning = true
                calibSamples = emptyList()
                calibStatus = context.getString(R.string.song_calib_listening)
            } else {
                startGameMic()
            }
        }
    }

    fun startDelayCalibration() {
        isPlaying = false
        if (gameMicOn) {
            audioEngine.stopMicrophoneStream()
            gameMicOn = false
            chordTemporalSmoother.reset()
            showEchoSoftAssist = false
        }
        calibRunning = true
        calibSamples = emptyList()
        calibStatus = context.getString(R.string.song_calib_listening)
    }

    LaunchedEffect(calibRunning) {
        if (!calibRunning) return@LaunchedEffect
        val collected = ArrayList<Int>()
        var lastPulseSentMs = 0L
        var prevRms = 0.0
        var waitingEcho = false
        val ok = audioEngine.startMicrophoneStream(22050) { pcm, len ->
            val rms = ChordDetectorEngine.computeFrameRms(pcm, len)
            if (waitingEcho && ChordDetectorEngine.isTransientOnset(pcm, len, prevRms)) {
                val dt = (System.currentTimeMillis() - lastPulseSentMs).toInt()
                if (dt in 18..420) {
                    waitingEcho = false
                    collected.add(dt)
                    calibSamples = collected.toList()
                }
            }
            prevRms = rms
        }
        if (!ok) {
            calibRunning = false
            calibStatus = context.getString(R.string.song_calib_no_mic)
            return@LaunchedEffect
        }
        for (round in 1..4) {
            if (!calibRunning) break
            lastPulseSentMs = System.currentTimeMillis()
            waitingEcho = true
            audioEngine.playDrumHit("accent")
            calibStatus = context.getString(R.string.song_calib_round_fmt, round)
            delay(850L)
            waitingEcho = false
            delay(200L)
        }
        audioEngine.stopMicrophoneStream()
        calibRunning = false
        val defaultRoundTrip = when (calibRoute) {
            "wired" -> 55
            "bluetooth" -> 195
            else -> 80
        }
        val measured = if (collected.isNotEmpty()) {
            val sorted = collected.sorted()
            sorted[sorted.size / 2]
        } else {
            defaultRoundTrip
        }
        val inLat = (measured * 0.55).roundToInt()
        val outLat = (measured - inLat).coerceAtLeast(10)
        val updated = learnerRepo.saveCalibration(inLat, outLat, calibRoute)
        onLearnerStateChanged(updated)
        OpsTelemetryClient.track(
            "calibration_complete",
            mapOf("route" to calibRoute, "round_trip_ms" to updated.calibration.roundTripLatencyMs, "measured_hits" to collected.size)
        )
        val calibSrc = if (collected.isNotEmpty()) {
            context.getString(R.string.song_calib_measured_fmt, collected.size)
        } else {
            context.getString(R.string.song_calib_route_default_src)
        }
        calibStatus = context.getString(R.string.song_calib_done_fmt, updated.calibration.roundTripLatencyMs, calibSrc)
    }

    LaunchedEffect(gameMicOn, isHeadsetConnected) {
        if (gameMicOn && !isHeadsetConnected) {
            val nextAutoMuted = HashSet<String>(autoMutedStemsByMic)
            for (stemKey in listOf("guitar", "lead")) {
                if (stemMute[stemKey] != true) {
                    stemMute[stemKey] = true
                    nextAutoMuted.add(stemKey)
                }
            }
            if (nextAutoMuted != autoMutedStemsByMic) {
                autoMutedStemsByMic = nextAutoMuted
                if (isPlaying) {
                    audioEngine.updateSongPlaybackParams(loopStartBar, loopEndBar, speed, transpose, currentMutedStems())
                }
            }
            gameDiagTip = context.getString(R.string.song_diag_speaker_mode)
        } else if ((!gameMicOn || isHeadsetConnected) && autoMutedStemsByMic.isNotEmpty()) {
            autoMutedStemsByMic.forEach { stemKey -> stemMute[stemKey] = false }
            autoMutedStemsByMic = emptySet()
            if (isPlaying) {
                audioEngine.updateSongPlaybackParams(loopStartBar, loopEndBar, speed, transpose, currentMutedStems())
            }
            gameDiagTip = if (isHeadsetConnected && gameMicOn) {
                context.getString(R.string.song_diag_headset_restored)
            } else {
                context.getString(R.string.song_diag_mic_stopped)
            }
        }
    }

    DisposableEffect(audioManager) {
        val am = audioManager
        if (am != null) {
            val cb = object : AudioDeviceCallback() {
                override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
                    isHeadsetConnected = detectExternalRoute()
                }

                override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
                    isHeadsetConnected = detectExternalRoute()
                }
            }
            try {
                am.registerAudioDeviceCallback(cb, Handler(Looper.getMainLooper()))
            } catch (_: Throwable) {
            }
            onDispose {
                try {
                    am.unregisterAudioDeviceCallback(cb)
                } catch (_: Throwable) {
                }
            }
        } else {
            onDispose {}
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                isPlaying = false
                drillRunning = false
                audioEngine.stopSongPlayback()
                audioEngine.stopMetronome()
                if (gameMicOn) {
                    stopGameMicStream()
                    gameFeedback = context.getString(R.string.song_mic_paused_bg)
                } else {
                    audioEngine.stopMicrophoneStream()
                }
                if (calibRunning) {
                    calibRunning = false
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            mainHandler.removeCallbacksAndMessages(null)
            isPlaying = false
            calibRunning = false
            drillRunning = false
            audioEngine.stopSongPlayback()
            audioEngine.stopMetronome()
            audioEngine.allNotesOff()
            audioEngine.stopMicrophoneStream()
        }
    }

    if (showCalibDialog) {
        AlertDialog(
            onDismissRequest = {
                calibRunning = false
                audioEngine.stopMicrophoneStream()
                showCalibDialog = false
            },
            title = { Text(stringResource(R.string.song_calib_dialog_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        stringResource(R.string.song_calib_dialog_desc),
                        fontSize = 12.sp
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(
                            "speaker" to stringResource(R.string.song_route_speaker),
                            "wired" to stringResource(R.string.song_route_wired),
                            "bluetooth" to stringResource(R.string.song_route_bluetooth)
                        ).forEach { (r, lbl) ->
                            val sel = calibRoute == r
                            Text(
                                text = lbl,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (sel) Color(0xFF042F2E) else Color.White,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(7.dp))
                                    .background(if (sel) Color(0xFF10B981) else Color(0xFF1C2536))
                                    .clickable(enabled = !calibRunning) { calibRoute = r }
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                    Text(calibStatus, fontSize = 12.sp, color = Color(0xFF34D399))
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !calibRunning,
                    onClick = {
                        val hasPerm = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                        if (hasPerm) {
                            pendingCalibAfterPermission = false
                            startDelayCalibration()
                        } else {
                            pendingCalibAfterPermission = true
                            micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    }
                ) {
                    Text(stringResource(if (calibRunning) R.string.song_calib_running else R.string.song_calib_start_btn))
                }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = {
                        val def = when (calibRoute) {
                            "wired" -> 30 to 25
                            "bluetooth" -> 85 to 110
                            else -> 45 to 35
                        }
                        val updated = learnerRepo.saveCalibration(def.first, def.second, calibRoute)
                        onLearnerStateChanged(updated)
                        calibRunning = false
                        audioEngine.stopMicrophoneStream()
                        showCalibDialog = false
                    }) {
                        Text(stringResource(R.string.song_calib_use_default))
                    }
                    TextButton(onClick = {
                        calibRunning = false
                        audioEngine.stopMicrophoneStream()
                        showCalibDialog = false
                    }) {
                        Text(stringResource(R.string.common_close))
                    }
                }
            }
        )
    }

    val reqTuning = tunings.find { it.id == song.tuningId }
    val needSpecialTuning = song.tuningId != currentTuningId

    LaunchedEffect(isReplayingTake, activeTakePlayer) {
        while (isReplayingTake) {
            val player = activeTakePlayer
            if (player == null || !player.isPlaying()) {
                isReplayingTake = false
                replayPosMs = 0L
                break
            }
            replayPosMs = player.playbackPositionMs()
            delay(80L)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            activeTakePlayer?.release()
            activeTakePlayer = null
            practiceMicRecorder.stopAndFinalize()
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(sheetBgColor), contentAlignment = Alignment.TopCenter) {
        // 三段式固定视口结构：顶部固定控制区 + 中间独立滚动内容区(weight(1f)) + 底部固定播放条
        // 自动滚屏仅滚动歌词容器，顶部导航/模式条/Capo提示与底部播放条均纹丝不动
        Column(
            modifier = Modifier
                .widthIn(max = 880.dp)
                .fillMaxSize()
                .padding(start = spec.horizontalPadding, end = spec.horizontalPadding, top = 6.dp, bottom = 0.dp)
        ) {
            // ===== Band 1: 顶部固定头部 + 极简 2 排主控 + Capo差异透明条 =====
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.song_topbar_back),
                    color = Color(0xFF38BDF8),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clickable { onBack() }
                        .padding(vertical = 4.dp, horizontal = 2.dp)
                )
                val preferEnHeader = context.resources.configuration.locales[0].language != "zh"
                Text(
                    text = CatalogLocalization.songTitle(song, preferEnHeader),
                    color = sheetPrimaryText,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 8.dp)
                )
                SongDetailHeaderActionPills(
                    isLightSheet = isLightSheet,
                    showAdvancedDrawer = showAdvancedDrawer,
                    sheetCardColor = sheetCardColor,
                    sheetBorderColor = sheetBorderColor,
                    sheetPrimaryText = sheetPrimaryText,
                    onToggleTheme = {
                        val nextMode = if (isLightSheet) "dark" else "light"
                        onLearnerStateChanged(learnerRepo.updateProfile(themeMode = nextMode))
                    },
                    onExportMusicXml = {
                        runCatching {
                            val xml = MusicXmlExporter.exportToMusicXml(song)
                            val outFile = File(context.cacheDir, "${song.id}.musicxml")
                            outFile.writeText(xml, Charsets.UTF_8)
                            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", outFile)
                            val share = Intent(Intent.ACTION_SEND).apply {
                                type = "application/vnd.recordare.musicxml+xml"
                                putExtra(Intent.EXTRA_STREAM, uri)
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            context.startActivity(Intent.createChooser(share, song.title))
                            Toast.makeText(context, context.getString(R.string.song_export_xml_ok), Toast.LENGTH_SHORT).show()
                        }
                    },
                    onToggleDrawer = { showAdvancedDrawer = !showAdvancedDrawer }
                )
            }

            latestPracticeTake?.takeIf { !gameMicOn }?.let { take ->
                PracticeTakeReplayBar(
                    take = take,
                    replayPosMs = replayPosMs,
                    isReplayingTake = isReplayingTake,
                    sheetCardColor = sheetCardColor,
                    sheetBorderColor = sheetBorderColor,
                    sheetPrimaryText = sheetPrimaryText,
                    onToggleReplay = {
                        if (isReplayingTake) {
                            activeTakePlayer?.stop()
                            isReplayingTake = false
                            replayPosMs = 0L
                        } else {
                            activeTakePlayer?.release()
                            val player = PracticeTakePlayer(take)
                            if (player.prepare()) {
                                activeTakePlayer = player
                                isReplayingTake = true
                                player.play()
                            }
                        }
                    },
                    onShareWav = { PracticeMicRecorder.shareTakeWav(context, take) }
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(sheetCardColor)
                    .border(1.dp, sheetBorderColor, RoundedCornerShape(14.dp))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val showCompactTrust = !canPlayBacking || !canFollow || ScoreTrustPolicy.needsReview(song) || song.warnings.isNotEmpty()
                if (showCompactTrust || (showTrustCard && showAdvancedDrawer)) {
                    SongDetailTrustCard(
                        song = song,
                        isBlocked = !canPlayBacking || !canFollow,
                        followBlockReason = followBlockReason
                    )
                }
                if (homework != null) {
                    Text(
                        text = stringResource(R.string.song_homework_fmt, homework.teacherNote),
                        color = Color(0xFF93C5FD),
                        fontSize = 11.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(7.dp))
                            .background(Color(0x263B82F6))
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
                if (needSpecialTuning) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0x29F59E0B))
                            .clickable { onJumpToTuning(song.tuningId) }
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(stringResource(R.string.song_need_tuning_fmt, reqTuning?.name ?: song.tuningId), color = Color(0xFFFBBF24), fontSize = 11.sp)
                        Text(stringResource(R.string.song_go_tune_cta), color = Color(0xFFFBBF24), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }

                // 极简单行：4-Tab 等宽视图切换（词谱 / 六线 / 伴奏 / 跟弹）
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    listOf(
                        "lyrics" to stringResource(R.string.song_tab_lyrics),
                        "tab" to stringResource(R.string.song_tab_tab),
                        "stems" to stringResource(R.string.song_tab_stems),
                        "game" to stringResource(R.string.song_tab_game)
                    ).forEach { (m, label) ->
                        val active = viewMode == m
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (active) Color(0xFF38BDF8) else Color(0xFF0B0F17))
                                .border(1.dp, if (active) Color(0xFF38BDF8) else Color(0xFF1F2B3E), RoundedCornerShape(8.dp))
                                .clickable { viewMode = m }
                                .padding(vertical = 6.dp)
                        ) {
                            Text(
                                text = label,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (active) Color(0xFF042F2E) else Color(0xFF94A3B8),
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }

                // 折叠高级设置抽屉：段落、Capo/升降调、级数谱、本曲难度微调、虚拟吉他
                if (showAdvancedDrawer) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 220.dp)
                            .verticalScroll(rememberScrollState())
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFF0B0F17))
                            .border(1.dp, Color(0xFF263248), RoundedCornerShape(10.dp))
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(stringResource(R.string.song_drawer_section), color = Color(0xFF94A3B8), fontSize = 11.sp)
                            sections.forEach { sec ->
                                val active = sec.sectionId == currentSection.sectionId
                                Text(
                                    text = "${sec.label}(${sec.barStart}-${sec.barEnd})",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (active) Color(0xFF042F2E) else Color(0xFFCBD5E1),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(99.dp))
                                        .background(if (active) Color(0xFF38BDF8) else Color(0xFF182235))
                                        .clickable { selectSection(sec.sectionId) }
                                        .padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(7.dp))
                                    .background(Color(0xFF131A26))
                                    .border(1.dp, Color(0xFF263248), RoundedCornerShape(7.dp))
                            ) {
                                Text(
                                    text = "Capo -",
                                    fontSize = 10.sp,
                                    color = Color(0xFF34D399),
                                    modifier = Modifier
                                        .clickable { activeCapoShift = (activeCapoShift - 1).coerceIn(0, 7) }
                                        .padding(horizontal = 7.dp, vertical = 4.dp)
                                )
                                Text(
                                    text = stringResource(R.string.song_fret_num_fmt, effectiveCapo),
                                    fontSize = 10.sp,
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 4.dp)
                                )
                                Text(
                                    text = "Capo +",
                                    fontSize = 10.sp,
                                    color = Color(0xFF34D399),
                                    modifier = Modifier
                                        .clickable { activeCapoShift = (activeCapoShift + 1).coerceIn(0, 7) }
                                        .padding(horizontal = 7.dp, vertical = 4.dp)
                                )
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(7.dp))
                                    .background(Color(0xFF131A26))
                                    .border(1.dp, Color(0xFF263248), RoundedCornerShape(7.dp))
                            ) {
                                Text(
                                    text = stringResource(R.string.song_transpose_flat),
                                    fontSize = 10.sp,
                                    color = Color(0xFF38BDF8),
                                    modifier = Modifier
                                        .clickable { transpose = (transpose - 1).coerceIn(-6, 6) }
                                        .padding(horizontal = 7.dp, vertical = 4.dp)
                                )
                                Text(
                                    text = if (transpose == 0) stringResource(R.string.song_transpose_orig) else if (transpose > 0) "+$transpose" else "$transpose",
                                    fontSize = 10.sp,
                                    color = Color(0xFFFBBF24),
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 5.dp)
                                )
                                Text(
                                    text = stringResource(R.string.song_transpose_sharp),
                                    fontSize = 10.sp,
                                    color = Color(0xFF38BDF8),
                                    modifier = Modifier
                                        .clickable { transpose = (transpose + 1).coerceIn(-6, 6) }
                                        .padding(horizontal = 7.dp, vertical = 4.dp)
                                )
                            }

                            Text(
                                text = stringResource(R.string.song_degree_mode),
                                fontSize = 10.sp,
                                color = if (toDegree) Color(0xFF34D399) else Color(0xFFCBD5E1),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(7.dp))
                                    .background(if (toDegree) Color(0x3310B981) else Color(0xFF1C2536))
                                    .clickable { toDegree = !toDegree }
                                    .padding(horizontal = 9.dp, vertical = 4.dp)
                            )

                            if (compiledPlan.capoShift > 0 && activeCapoShift != compiledPlan.capoShift) {
                                Text(
                                    text = stringResource(R.string.song_rec_capo_fmt, compiledPlan.recommendedCapo),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFF042F2E),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(7.dp))
                                        .background(Color(0xFF34D399))
                                        .clickable {
                                            activeCapoShift = compiledPlan.capoShift
                                            simplify = playLevel.levelIndex <= 2
                                            OpsTelemetryClient.track(
                                                "capo_plan_applied",
                                                mapOf("song_id" to song.id, "capo" to compiledPlan.recommendedCapo)
                                            )
                                        }
                                        .padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }

                            Text(
                                text = stringResource(R.string.song_open_vg_btn),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFFFDE68A),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(7.dp))
                                    .background(Color(0x28F59E0B))
                                    .clickable(onClick = onOpenInVirtualGuitar)
                                    .padding(horizontal = 9.dp, vertical = 4.dp)
                            )
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(stringResource(R.string.song_drawer_level), color = Color(0xFF94A3B8), fontSize = 11.sp)
                            SongPlayLevel.entries.forEach { lv ->
                                val active = playLevel == lv
                                val lvLabelRes = when (lv) {
                                    SongPlayLevel.L1_ROOT_PULSE -> R.string.play_level_l1_short
                                    SongPlayLevel.L2_SIMPLE_OPEN_CHORD -> R.string.play_level_l2_short
                                    SongPlayLevel.L3_STANDARD_RHYTHM -> R.string.play_level_l3_short
                                    SongPlayLevel.L4_ORIGINAL_GROOVE -> R.string.play_level_l4_short
                                }
                                Text(
                                    text = stringResource(lvLabelRes),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (active) Color(0xFF042F2E) else Color(0xFFCBD5E1),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(7.dp))
                                        .background(if (active) Color(0xFF34D399) else Color(0xFF182235))
                                        .clickable {
                                            playLevel = lv
                                            simplify = lv.levelIndex <= 2
                                            if (lv == SongPlayLevel.L4_ORIGINAL_GROOVE) {
                                                activeCapoShift = 0
                                            }
                                            OpsTelemetryClient.track(
                                                "play_level_switch",
                                                mapOf("song_id" to song.id, "level" to lv.name)
                                            )
                                        }
                                        .padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // ===== Band 2: 独立可滚动乐谱/练琴视口 (weight(1f)) =====
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                when (viewMode) {
                    "lyrics" -> {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color(0xFF131A26))
                                .border(1.dp, Color(0xFF1F2B3E), RoundedCornerShape(14.dp))
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            val beatDots = remember(currentBeat, song.beatsPerBar) {
                                (1..song.beatsPerBar.coerceIn(2, 6)).joinToString(" ") { b ->
                                    if (b == currentBeat) "●" else "○"
                                }
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 8.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color(0xFF0B0F17))
                                    .border(1.dp, if (isPlaying) Color(0x6610B981) else Color(0xFF1F2B3E), RoundedCornerShape(10.dp))
                                    .padding(horizontal = 10.dp, vertical = 7.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (isPlaying) {
                                    Row(
                                        modifier = Modifier.weight(1f),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier
                                                .widthIn(min = 38.dp)
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(Color(0xFF10B981))
                                                .padding(horizontal = 8.dp, vertical = 3.dp)
                                        ) {
                                            Text(
                                                text = gameTargetChord,
                                                color = Color(0xFF042F2E),
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Black,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        }
                                        Text(
                                            text = beatDots,
                                            color = Color(0xFFFBBF24),
                                            fontSize = 11.sp,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                        Text(
                                            text = stringResource(R.string.song_bar_progress_fmt, currentBar, totalBars),
                                            color = Color(0xFF94A3B8),
                                            fontSize = 10.sp,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                } else {
                                    Text(
                                        text = stringResource(R.string.song_lyrics_hint),
                                        color = Color(0xFF94A3B8),
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f).padding(end = 8.dp)
                                    )
                                }
                                Text(
                                    text = stringResource(R.string.song_play_on_phone),
                                    color = Color(0xFFFDE68A),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(7.dp))
                                        .background(Color(0x28F59E0B))
                                        .border(1.dp, Color(0x66F59E0B), RoundedCornerShape(7.dp))
                                        .clickable(onClick = onOpenInVirtualGuitar)
                                        .padding(horizontal = 9.dp, vertical = 5.dp)
                                )
                            }

                            selectedPopupChord?.let { c ->
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(bottom = 8.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(Color(0xFF0B0F17))
                                        .border(1.dp, Color(0x4410B981), RoundedCornerShape(10.dp))
                                        .padding(9.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        val preferEnPopup = context.resources.configuration.locales[0].language != "zh"
                                        Text("${c.symbol} · ${CatalogLocalization.chordName(c, preferEnPopup)}", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                        Text(stringResource(R.string.song_collapse_x), color = Color(0xFF94A3B8), fontSize = 11.sp, modifier = Modifier.clickable { selectedPopupChord = null })
                                    }
                                    val fretsStr = c.frets.joinToString(" ") { if (it < 0) "X" else it.toString() }
                                    val fingersStr = c.fingers.joinToString(" ") { if (it == 0) "-" else it.toString() }
                                    Text(
                                        text = stringResource(R.string.song_chord_frets_fingers_fmt, fretsStr, fingersStr),
                                        color = Color(0xFFFBBF24),
                                        fontSize = 11.sp,
                                        fontFamily = FontFamily.Monospace,
                                        modifier = Modifier.padding(top = 3.dp)
                                    )
                                }
                            }

                            // 独立滚动歌词与和弦区：自动滚屏仅作用于此 Column
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .verticalScroll(lyricsScrollState)
                            ) {
                                val lyricFont = if (spec.widthDp >= 600) 17.sp else 15.sp
                                parsedScore.blocks.forEach { block ->
                                    if (block.isSection) {
                                        val sectionHint = when {
                                            block.sectionTitle.contains("前奏") || block.sectionTitle.equals("Intro", true) -> stringResource(R.string.song_sec_intro)
                                            block.sectionTitle.contains("主歌") || block.sectionTitle.equals("Verse", true) -> stringResource(R.string.song_sec_verse)
                                            block.sectionTitle.contains("副歌") || block.sectionTitle.equals("Chorus", true) -> stringResource(R.string.song_sec_chorus)
                                            block.sectionTitle.contains("间奏") || block.sectionTitle.equals("Bridge", true) -> stringResource(R.string.song_sec_bridge)
                                            block.sectionTitle.contains("尾奏") || block.sectionTitle.equals("Outro", true) -> stringResource(R.string.song_sec_outro)
                                            else -> ""
                                        }
                                        Row(
                                            modifier = Modifier.padding(top = 10.dp, bottom = 5.dp),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = block.sectionTitle,
                                                color = Color(0xFFFBBF24),
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .background(Color(0x22F59E0B))
                                                    .padding(horizontal = 7.dp, vertical = 2.dp)
                                            )
                                            if (sectionHint.isNotEmpty()) {
                                                Text(
                                                    text = sectionHint,
                                                    color = Color(0xFF94A3B8),
                                                    fontSize = 11.sp
                                                )
                                            }
                                        }
                                    } else {
                                        FlowRow(modifier = Modifier.padding(bottom = 8.dp)) {
                                            block.tokens.forEach { tk ->
                                                Column(
                                                    modifier = Modifier
                                                        .padding(end = 3.dp, bottom = 3.dp)
                                                        .clickable(enabled = tk.lookupChord.isNotEmpty()) {
                                                            val targetChordObj = chords.find {
                                                                it.instrument == song.instrument && it.symbol == tk.lookupChord
                                                            } ?: chords.find { it.symbol == tk.lookupChord }
                                                            targetChordObj?.let {
                                                                audioEngine.strumMidiNotes(it.midiNotes.map { m -> m + activeCapoShift }, 0.30)
                                                                selectedPopupChord = it
                                                            }
                                                        }
                                                ) {
                                                    Text(
                                                        text = tk.displayChord.ifEmpty { " " },
                                                        color = Color(0xFF10B981),
                                                        fontSize = 12.sp,
                                                        fontWeight = FontWeight.ExtraBold
                                                    )
                                                    Text(
                                                        text = tk.lyric,
                                                        color = Color(0xFFF1F5F9),
                                                        fontSize = lyricFont
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    "tab" -> {
                        val isUku = song.instrument == "ukulele"
                        val strLabels = if (isUku) listOf("A", "E", "C", "G") else listOf("e", "B", "G", "D", "A", "E")
                        val tabCols = if (spec.widthDp >= 700) 2 else 1

                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color(0xFF131A26))
                                .border(1.dp, Color(0xFF1F2B3E), RoundedCornerShape(14.dp))
                                .verticalScroll(tabScrollState)
                                .padding(14.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(stringResource(R.string.song_loop_range_fmt, loopStartBar, loopEndBar), color = Color(0xFFFBBF24), fontSize = 12.sp)
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        text = stringResource(R.string.song_loop_switch_ab),
                                        color = Color(0xFF93C5FD),
                                        fontSize = 11.sp,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(Color(0xFF1C2536))
                                            .clickable {
                                                if (totalBars > 2) {
                                                    val nextA = if (loopStartBar >= totalBars - 1) 1 else loopStartBar + 1
                                                    loopStartBar = nextA
                                                    loopEndBar = (nextA + 1).coerceAtMost(totalBars)
                                                }
                                            }
                                            .padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                    Text(
                                        text = stringResource(R.string.song_full_section),
                                        color = Color(0xFF93C5FD),
                                        fontSize = 11.sp,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(Color(0xFF1C2536))
                                            .clickable {
                                                loopStartBar = 1
                                                loopEndBar = totalBars
                                            }
                                            .padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(10.dp))
                            if (!canFollow || song.tabMeasures.isEmpty()) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(Color(0x24F59E0B))
                                        .border(1.dp, Color(0x66F59E0B), RoundedCornerShape(10.dp))
                                        .padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = stringResource(R.string.song_tab_blocked_title),
                                        color = Color(0xFFFBBF24),
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                    Text(
                                        text = followBlockReason ?: stringResource(R.string.song_tab_blocked_body),
                                        color = Color(0xFFE2E8F0),
                                        fontSize = 12.sp
                                    )
                                }
                            } else {
                                song.tabMeasures.withIndex().chunked(tabCols).forEach { pair ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(bottom = 10.dp),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    pair.forEach { (idx, measure) ->
                                        val barNum = idx + 1
                                        val isCurBar = currentBar == barNum
                                        val firstChord = measure.events.firstOrNull { !it.chord.isNullOrEmpty() }?.chord?.let {
                                            AdaptiveArrangementEngine.simplifyChordForLevel(
                                                ScoreTheoryEngine.transformChord(it, shapeSemitones, simplify, toDegree, displayedKey),
                                                playLevel,
                                                localizedRootSuffix
                                            )
                                        } ?: ""

                                        Column(
                                            modifier = Modifier
                                                .weight(1f)
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(Color(0xFF0B0F17))
                                                .border(
                                                    1.dp,
                                                    if (isCurBar) Color(0xFF10B981) else Color(0xFF1E293B),
                                                    RoundedCornerShape(10.dp)
                                                )
                                                .padding(10.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                val chordBracket = if (firstChord.isNotEmpty()) "[$firstChord]" else ""
                                                Text(
                                                    text = stringResource(R.string.song_tab_bar_fmt, barNum, chordBracket),
                                                    color = Color(0xFF94A3B8),
                                                    fontSize = 11.sp
                                                )
                                                val strokes = measure.events.mapNotNull { it.stroke.takeIf { s -> s.isNotEmpty() } }
                                                if (strokes.isNotEmpty()) {
                                                    Text(
                                                        text = stringResource(R.string.song_tab_strum_fmt, strokes.joinToString(" ")),
                                                        color = Color(0xFFFBBF24),
                                                        fontSize = 10.sp,
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                }
                                            }
                                            strLabels.forEachIndexed { sIdx, lbl ->
                                                val strNum = sIdx + 1
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Text(lbl, color = Color(0xFF64748B), fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                                                    measure.events.forEach { ev ->
                                                        val found = ev.notes.find { it.stringNum == strNum }
                                                        val textVal = if (found != null) {
                                                            val shifted = found.fret + shapeSemitones
                                                            val fVal = if (shifted < 0) shifted + 12 else shifted
                                                            val techSym = when (found.tech) {
                                                                "h" -> "⌒h"
                                                                "p" -> "⌒p"
                                                                "s" -> "/s"
                                                                "b" -> "⤴b"
                                                                "v" -> "~"
                                                                "<>" -> "◇"
                                                                else -> ""
                                                            }
                                                            "$fVal$techSym"
                                                        } else "—"
                                                        val highlight = isCurBar && currentBeat == ev.beat.toInt()
                                                        Text(
                                                            text = textVal,
                                                            color = if (highlight) Color.White else if (found?.tech?.isNotEmpty() == true) Color(0xFFFBBF24) else Color(0xFF34D399),
                                                            fontSize = 11.sp,
                                                            fontFamily = FontFamily.Monospace,
                                                            fontWeight = FontWeight.Bold,
                                                            modifier = Modifier
                                                                .weight(1f)
                                                                .background(if (highlight) Color(0x4410B981) else Color.Transparent),
                                                            textAlign = TextAlign.Center
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    repeat(tabCols - pair.size) {
                                        Spacer(modifier = Modifier.weight(1f))
                                    }
                                }
                            }
                            }
                        }
                    }

                    "stems" -> {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color(0xFF131A26))
                                .border(1.dp, Color(0xFF1F2B3E), RoundedCornerShape(14.dp))
                                .verticalScroll(stemsScrollState)
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = stringResource(R.string.song_mixer_header),
                                    color = Color.White,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = stringResource(if (speakerOpt) R.string.song_speaker_opt_on else R.string.song_speaker_opt_off),
                                    color = Color(0xFF38BDF8),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(7.dp))
                                        .background(Color(0x2238BDF8))
                                        .clickable {
                                            val next = !speakerOpt
                                            speakerOpt = next
                                            audioEngine.setSpeakerOptimization(next)
                                        }
                                        .padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                            listOf(
                                "lead" to stringResource(R.string.song_stem_lead),
                                "guitar" to stringResource(R.string.song_stem_guitar),
                                "bass" to stringResource(R.string.song_stem_bass),
                                "drums" to stringResource(R.string.song_stem_drums)
                            ).forEach { (key, name) ->
                                val muted = stemMute[key] == true
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(Color(0xFF0B0F17))
                                        .border(1.dp, Color(0xFF263248), RoundedCornerShape(10.dp))
                                        .clickable { stemMute[key] = !muted }
                                        .padding(12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(name, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        text = stringResource(if (muted) R.string.song_stem_muted else R.string.song_stem_on),
                                        color = if (muted) Color(0xFFFB7185) else Color(0xFF34D399),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }

                    "game" -> {
                        val acc = if (gameTotal == 0) 100 else (gameHits * 100 / gameTotal)
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color(0xFF131A26))
                                .border(1.dp, Color(0xFF1F2B3E), RoundedCornerShape(14.dp))
                                .verticalScroll(gameScrollState)
                                .padding(14.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                listOf(
                                    PracticeMode.WAIT to stringResource(R.string.song_mode_wait),
                                    PracticeMode.FULL to stringResource(R.string.song_mode_full)
                                ).forEach { (pm, lbl) ->
                                    val active = practiceMode == pm
                                    Text(
                                        text = lbl,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (active) Color(0xFF042F2E) else Color(0xFFE2E8F0),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(7.dp))
                                            .background(if (active) Color(0xFF10B981) else Color(0xFF1C2536))
                                            .clickable {
                                                practiceMode = pm
                                                if (pm == PracticeMode.WAIT) {
                                                    isPlaying = false
                                                    scoreFollower.reset()
                                                    syncWaitStepDisplay()
                                                }
                                            }
                                            .padding(horizontal = 9.dp, vertical = 5.dp)
                                    )
                                }
                            }

                            val cal = learnerState.calibration
                            Text(
                                text = if (cal.isCalibrated) "⏱ ${cal.roundTripLatencyMs}ms" else stringResource(R.string.song_calib_btn),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (cal.isCalibrated) Color(0xFF34D399) else Color(0xFFFBBF24),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(7.dp))
                                    .background(Color(0xFF0B0F17))
                                    .border(1.dp, if (cal.isCalibrated) Color(0x6610B981) else Color(0x88F59E0B), RoundedCornerShape(7.dp))
                                    .clickable { showCalibDialog = true }
                                    .padding(horizontal = 8.dp, vertical = 5.dp)
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("$gameScore", color = Color(0xFF34D399), fontSize = 22.sp, fontWeight = FontWeight.Black)
                                Text(stringResource(R.string.song_stat_score), color = Color(0xFF94A3B8), fontSize = 11.sp)
                            }
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("${gameCombo}x", color = Color(0xFF34D399), fontSize = 22.sp, fontWeight = FontWeight.Black)
                                Text(stringResource(R.string.song_stat_combo), color = Color(0xFF94A3B8), fontSize = 11.sp)
                            }
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("$acc%", color = Color(0xFF34D399), fontSize = 22.sp, fontWeight = FontWeight.Black)
                                Text(stringResource(R.string.song_stat_accuracy), color = Color(0xFF94A3B8), fontSize = 11.sp)
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        if (!canFollow) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color(0x24F59E0B))
                                    .border(1.dp, Color(0x66F59E0B), RoundedCornerShape(10.dp))
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(stringResource(R.string.song_follow_locked_title), color = Color(0xFFFBBF24), fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
                                Text(
                                    text = followBlockReason ?: stringResource(R.string.song_follow_locked_body),
                                    color = Color(0xFFE2E8F0),
                                    fontSize = 11.sp
                                )
                            }
                            Spacer(modifier = Modifier.height(10.dp))
                        } else if (highwayBlocks.isNotEmpty()) {
                            SongDetailHighwaySection(
                                blocks = highwayBlocks,
                                hitStates = highwayHitStates,
                                loopStartBar = loopStartBar,
                                bpm = song.bpm,
                                beatsPerBar = song.beatsPerBar,
                                isPlaying = isPlaying,
                                speed = speed,
                                currentBar = currentBar,
                                currentBeat = currentBeat,
                                practiceMode = practiceMode,
                                waitStep = scoreFollower.currentStep(),
                                autoTempoState = autoTempoState,
                                onToggleAutoTempo = {
                                    val nextEnabled = !autoTempoState.enabled
                                    autoTempoState = if (nextEnabled) {
                                        speed = 0.70
                                        AutoTempoState(
                                            enabled = true,
                                            currentSpeed = 0.70,
                                            lastAdjustmentMessage = context.getString(R.string.song_auto_tempo_msg)
                                        )
                                    } else {
                                        AutoTempoState(enabled = false, currentSpeed = speed)
                                    }
                                }
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = if (practiceMode == PracticeMode.WAIT) stringResource(R.string.song_wait_bar_prompt_fmt, waitStepText, currentBar)
                                else stringResource(R.string.song_bar_target_chord_fmt, currentBar),
                                color = Color(0xFF94A3B8),
                                fontSize = 12.sp
                            )
                            Text(
                                text = gameTimingBadge,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (gameTimingBadge == "PERFECT") Color(0xFF34D399) else Color(0xFFFBBF24),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color(0xFF1E293B))
                                    .padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                        Box(
                            modifier = Modifier.height(58.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = gameTargetChord,
                                color = Color(0xFFFBBF24),
                                fontSize = 44.sp,
                                fontWeight = FontWeight.Black,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Box(
                            modifier = Modifier.height(18.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            if (practiceMode == PracticeMode.WAIT && gameNextChord != null) {
                                Text(
                                    text = stringResource(R.string.song_next_chord_fmt, gameNextChord ?: ""),
                                    color = Color(0xFF93C5FD),
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                        Text(
                            text = gameFeedback,
                            color = Color(0xFF34D399),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .padding(top = 4.dp)
                                .heightIn(min = 24.dp)
                        )
                        if (gameDiagTip.isNotBlank()) {
                            Text(
                                text = gameDiagTip,
                                color = Color(0xFFCBD5E1),
                                fontSize = 11.sp,
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 4.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color(0xFF0B0F17))
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                        if (showEchoSoftAssist && gameMicOn && !isHeadsetConnected) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 6.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color(0xFF1E293B))
                                    .border(1.dp, Color(0xFF64748B), RoundedCornerShape(8.dp))
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = stringResource(R.string.song_echo_soft_body),
                                    color = Color(0xFFE2E8F0),
                                    fontSize = 11.sp,
                                    textAlign = TextAlign.Center
                                )
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 6.dp),
                                    horizontalArrangement = Arrangement.SpaceEvenly
                                ) {
                                    TextButton(onClick = { muteAllBackingForMicFollow() }) {
                                        Text(
                                            text = stringResource(R.string.song_echo_mute_backing_action),
                                            fontSize = 11.sp,
                                            color = Color(0xFF6EE7B7)
                                        )
                                    }
                                    TextButton(onClick = {
                                        showEchoSoftAssist = false
                                        gameDiagTip = context.getString(R.string.song_echo_headphones_hint)
                                    }) {
                                        Text(
                                            text = stringResource(R.string.song_echo_headphones_action),
                                            fontSize = 11.sp,
                                            color = Color(0xFF93C5FD)
                                        )
                                    }
                                }
                            }
                        }
                        recommendedBottleneck?.let { bn ->
                            Text(
                                text = stringResource(
                                    R.string.song_bottleneck_cta_fmt,
                                    bn.transitionKey.replace(">", " → "),
                                    bn.missCount
                                ),
                                color = Color(0xFFFDE68A),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 6.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color(0x2AF59E0B))
                                    .border(1.dp, Color(0x66F59E0B), RoundedCornerShape(8.dp))
                                    .clickable {
                                        loopStartBar = bn.loopStartBar.coerceIn(1, totalBars)
                                        loopEndBar = bn.loopEndBar.coerceIn(loopStartBar, totalBars)
                                        speed = bn.recommendedSpeed
                                        autoTempoState = AutoTempoState(
                                            enabled = true,
                                            currentSpeed = bn.recommendedSpeed,
                                            lastAdjustmentMessage = context.getString(R.string.song_auto_tempo_msg)
                                        )
                                        recommendedBottleneck = null
                                        bottleneckTracker.reset()
                                        scoreFollower.reset()
                                        syncWaitStepDisplay()
                                    }
                                    .padding(horizontal = 10.dp, vertical = 7.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(12.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (gameMicOn) Color(0xFF10B981) else Color(0xFF1C2536))
                                    .clickable {
                                        if (!canFollow) {
                                            val msg = followBlockReason ?: context.getString(R.string.song_follow_locked_body)
                                            gameFeedback = msg
                                            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                            return@clickable
                                        }
                                        if (gameMicOn) {
                                            stopGameMicStream()
                                        } else if (!learnerState.calibration.isCalibrated) {
                                            showCalibDialog = true
                                        } else {
                                            val hasPerm = ContextCompat.checkSelfPermission(
                                                context,
                                                Manifest.permission.RECORD_AUDIO
                                            ) == PackageManager.PERMISSION_GRANTED
                                            if (hasPerm) startGameMic()
                                            else micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                        }
                                    }
                                    .padding(horizontal = 12.dp, vertical = 10.dp)
                            ) {
                                Text(
                                    text = stringResource(if (gameMicOn) R.string.song_mic_active_btn else R.string.song_mic_idle_btn),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (gameMicOn) Color(0xFF042F2E) else Color.White,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }

                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color(0xFF10B981))
                                    .clickable {
                                        val lookupTarget = gameTargetChord.removeSuffix(" (根音)").removeSuffix(localizedRootSuffix).trim()
                                        (chords.find { it.instrument == song.instrument && it.symbol == lookupTarget }
                                            ?: chords.find { it.symbol == lookupTarget })?.let {
                                            audioEngine.strumMidiNotes(it.midiNotes.map { m -> m + activeCapoShift }, 0.30)
                                        }
                                        gameFeedback = context.getString(R.string.song_ref_diag)
                                    }
                                    .padding(horizontal = 12.dp, vertical = 10.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.song_hear_chord_btn),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFF042F2E),
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                        }
                    }
                }
            }

            // ===== Band 3: 固定底部播放控制条（永不随歌词滚动，也不遮挡歌词末行） =====
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xF50F1522))
                    .border(1.dp, Color(0xFF263248))
                    .padding(horizontal = 4.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val playLockedInWait = viewMode == "game" && practiceMode == PracticeMode.WAIT
                val playBlockedByTrust = !canPlayBacking
                Text(
                    text = stringResource(
                        when {
                            playBlockedByTrust -> R.string.song_play_blocked
                            playLockedInWait -> R.string.song_play_wait_locked
                            isPlaying -> R.string.song_play_pause
                            else -> R.string.song_play_start
                        }
                    ),
                    color = if (playBlockedByTrust || playLockedInWait) Color(0xFFCBD5E1) else Color(0xFF042F2E),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(99.dp))
                        .background(
                            when {
                                playBlockedByTrust -> Color(0xFF1E293B)
                                playLockedInWait -> Color(0xFF1E293B)
                                isPlaying -> Color(0xFFF59E0B)
                                else -> Color(0xFF10B981)
                            }
                        )
                        .clickable {
                            if (playBlockedByTrust) {
                                isPlaying = false
                                val msg = playbackBlockReason ?: context.getString(R.string.song_playback_unavailable)
                                gameFeedback = msg
                                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                            } else if (playLockedInWait) {
                                isPlaying = false
                                gameFeedback = context.getString(R.string.song_wait_play_hint)
                            } else {
                                isPlaying = !isPlaying
                            }
                        }
                        .padding(horizontal = 16.dp, vertical = 9.dp)
                )

                Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                    listOf(0.5, 0.75, 1.0).forEach { sp ->
                        val active = kotlin.math.abs(speed - sp) < 0.01
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .width(50.dp)
                                .clip(RoundedCornerShape(7.dp))
                                .background(if (active) Color(0xFF3B82F6) else Color(0xFF1C2536))
                                .clickable { speed = sp }
                                .padding(vertical = 6.dp)
                        ) {
                            Text(
                                text = "${sp}x",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (active) Color.White else Color(0xFFCBD5E1),
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SongDetailHighwaySection(
    blocks: List<com.guitatuna.app.core.HighwayNoteBlock>,
    hitStates: Map<Int, HighwayHitState>,
    loopStartBar: Int,
    bpm: Int,
    beatsPerBar: Int,
    isPlaying: Boolean,
    speed: Double,
    currentBar: Int,
    currentBeat: Int,
    practiceMode: PracticeMode,
    waitStep: OnlineScoreFollower.ScoreStep?,
    autoTempoState: AutoTempoState,
    onToggleAutoTempo: () -> Unit
) {
    var highwayCurrentBeat by remember(loopStartBar, beatsPerBar) {
        mutableDoubleStateOf((loopStartBar - 1) * beatsPerBar.toDouble())
    }
    LaunchedEffect(isPlaying, speed, currentBar, currentBeat, practiceMode, waitStep) {
        if (practiceMode == PracticeMode.WAIT) {
            if (waitStep != null) {
                highwayCurrentBeat = (waitStep.bar - 1) * beatsPerBar + (waitStep.beat - 1.0)
            }
            return@LaunchedEffect
        }
        if (!isPlaying) return@LaunchedEffect
        val baseBeat = (currentBar - 1) * beatsPerBar + (currentBeat - 1).coerceAtLeast(0).toDouble()
        val beatsPerSec = (bpm * speed.coerceAtLeast(0.4)) / 60.0
        val startSliceMs = System.currentTimeMillis()
        while (isPlaying) {
            val elapsedSec = (System.currentTimeMillis() - startSliceMs) / 1000.0
            highwayCurrentBeat = baseBeat + elapsedSec * beatsPerSec
            delay(33L)
        }
    }
    NoteHighwayView(
        blocks = blocks,
        currentBeat = highwayCurrentBeat,
        hitStates = hitStates,
        lookaheadBeats = beatsPerBar.toDouble(),
        trackHeight = 68.dp,
        beatsPerBar = beatsPerBar,
        autoTempoState = autoTempoState,
        onToggleAutoTempo = onToggleAutoTempo
    )
}

@Composable
private fun SongDetailHeaderActionPills(
    isLightSheet: Boolean,
    showAdvancedDrawer: Boolean,
    sheetCardColor: Color,
    sheetBorderColor: Color,
    sheetPrimaryText: Color,
    onToggleTheme: () -> Unit,
    onExportMusicXml: () -> Unit,
    onToggleDrawer: () -> Unit
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = stringResource(if (isLightSheet) R.string.song_theme_dark_btn else R.string.song_theme_light_btn),
            color = if (isLightSheet) Color(0xFF0F172A) else Color(0xFFFDE68A),
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(if (isLightSheet) Color(0xFFE2E8F0) else Color(0xFF182235))
                .clickable(onClick = onToggleTheme)
                .padding(horizontal = 6.dp, vertical = 4.dp)
        )
        Text(
            text = stringResource(R.string.song_export_xml_btn),
            color = if (isLightSheet) Color(0xFF0369A1) else Color(0xFF7DD3FC),
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(if (isLightSheet) Color(0xFFE0F2FE) else Color(0xFF182235))
                .clickable(onClick = onExportMusicXml)
                .padding(horizontal = 6.dp, vertical = 4.dp)
        )
        Text(
            text = stringResource(if (showAdvancedDrawer) R.string.song_drawer_hide else R.string.song_drawer_key),
            color = if (showAdvancedDrawer) Color(0xFF042F2E) else sheetPrimaryText,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(if (showAdvancedDrawer) Color(0xFF38BDF8) else sheetCardColor)
                .border(1.dp, sheetBorderColor, RoundedCornerShape(8.dp))
                .clickable(onClick = onToggleDrawer)
                .padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun PracticeTakeReplayBar(
    take: PracticeTakeSummary,
    replayPosMs: Long,
    isReplayingTake: Boolean,
    sheetCardColor: Color,
    sheetBorderColor: Color,
    sheetPrimaryText: Color,
    onToggleReplay: () -> Unit,
    onShareWav: () -> Unit
) {
    val activeMarker = PracticeMicRecorder.activeMarkerAt(take.markers, replayPosMs)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(sheetCardColor)
            .border(1.dp, sheetBorderColor, RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "🎙 ${stringResource(R.string.song_mic_take_title)} · ${stringResource(R.string.song_mic_take_meta_fmt, (take.durationMs / 1000L).toInt().coerceAtLeast(1), take.hitCount, take.totalMarkers)}",
                color = sheetPrimaryText,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
            if (activeMarker != null) {
                Text(
                    text = "Bar ${activeMarker.bar}: ${activeMarker.detectedChord.ifBlank { "?" }} / ${activeMarker.targetChord} · ${activeMarker.timingTag}",
                    color = if (activeMarker.matched) Color(0xFF10B981) else Color(0xFFF59E0B),
                    fontSize = 10.sp
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = stringResource(if (isReplayingTake) R.string.song_mic_take_stop else R.string.song_mic_take_play),
                color = Color(0xFF042F2E),
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xFF34D399))
                    .clickable(onClick = onToggleReplay)
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            )
            Text(
                text = stringResource(R.string.song_mic_take_share),
                color = Color(0xFF38BDF8),
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0x2238BDF8))
                    .clickable(onClick = onShareWav)
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }
    }
}

@Composable
private fun SongDetailTrustCard(
    song: SongItem,
    isBlocked: Boolean,
    followBlockReason: String?
) {
    val context = LocalContext.current
    val accentColor = if (isBlocked) Color(0xFFFBBF24) else Color(0xFF93C5FD)
    val bgColor = if (isBlocked) Color(0x24F59E0B) else Color(0x203B82F6)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(bgColor)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        val shaShort = if (song.sourceSha256.length >= 12) song.sourceSha256.take(12) else song.sourceSha256
        val meta = buildList {
            add(context.getString(R.string.song_meta_status_fmt, song.reviewState))
            add(context.getString(R.string.song_meta_source_fmt, song.arrangementStatus))
            if (song.parserVersion.isNotBlank()) add(context.getString(R.string.song_meta_parser_fmt, song.parserVersion))
            if (shaShort.isNotBlank()) add("SHA256: $shaShort")
        }.joinToString(" · ")
        Text(
            text = stringResource(R.string.song_trust_card_fmt, meta),
            color = accentColor,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold
        )
        song.warnings.take(2).forEach { w ->
            Text(text = "• $w", color = Color(0xFFE2E8F0), fontSize = 10.sp)
        }
        if (song.warnings.isEmpty() && followBlockReason != null) {
            Text(text = "• $followBlockReason", color = Color(0xFFE2E8F0), fontSize = 10.sp)
        }
    }
}

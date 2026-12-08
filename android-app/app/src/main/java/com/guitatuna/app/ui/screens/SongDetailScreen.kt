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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.guitatuna.app.core.AutoTempoState
import com.guitatuna.app.core.ChordDetectorEngine
import com.guitatuna.app.core.GuitarAudioEngine
import com.guitatuna.app.core.HighwayHitState
import com.guitatuna.app.core.NoteHighwayEngine
import com.guitatuna.app.core.OnlineScoreFollower
import com.guitatuna.app.core.OpsTelemetryClient
import com.guitatuna.app.core.PosterAndHomeworkHelper
import com.guitatuna.app.core.ScoreTheoryEngine
import com.guitatuna.app.core.StemKind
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
import com.guitatuna.app.core.CoachPhrasingEngine
import com.guitatuna.app.core.DiagnosisFacts
import com.guitatuna.app.core.SongPlayLevel
import com.guitatuna.app.core.TransitionBottleneckTracker
import com.guitatuna.app.learner.PracticeMode
import com.guitatuna.app.learner.ReviewReminderScheduler
import com.guitatuna.app.learner.ScoredChordEvent
import com.guitatuna.app.ui.ResponsiveSpec
import com.guitatuna.app.ui.components.NoteHighwayView
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

private fun hasExternalHeadsetConnected(audioManager: AudioManager?): Boolean {
    if (audioManager == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return false
    val devices = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
    return devices.any { dev ->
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
    val audioManager = remember(context) { context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager }
    var isHeadsetConnected by remember(audioManager) {
        mutableStateOf(hasExternalHeadsetConnected(audioManager))
    }
    var autoMutedStemsByMic by remember { mutableStateOf<Set<String>>(emptySet()) }
    val scrollState = rememberScrollState()
    val chromaLookup = remember(chords) { CatalogRepository.buildChromaLookup(chords) }
    val homework = launchConfig?.homework

    val sections = remember(song.id, learnerState.skills) {
        LearnerEngine.extractSections(song, learnerState.skills)
    }
    val initialSec = remember(song.id, launchConfig?.initialSectionId) {
        sections.find { it.sectionId == launchConfig?.initialSectionId } ?: sections.first()
    }
    val bestArrangement = remember(song.id, learnerState.skills) {
        LearnerEngine.findBestArrangement(song, learnerState.knownChordSymbols(), allowCapoSearch = true)
    }

    var selectedSectionId by remember { mutableStateOf(initialSec.sectionId) }
    val currentSection = sections.find { it.sectionId == selectedSectionId } ?: sections.first()

    var practiceMode by remember {
        mutableStateOf(launchConfig?.initialMode ?: PracticeMode.SLOW)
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
    var transpose by remember { mutableIntStateOf(launchConfig?.initialTranspose ?: 0) }
    var simplify by remember { mutableStateOf(homework?.simplify ?: launchConfig?.initialSimplify ?: false) }
    var playLevel by remember {
        mutableStateOf(
            if (homework?.simplify ?: launchConfig?.initialSimplify ?: false) {
                SongPlayLevel.L2_SIMPLE_OPEN_CHORD
            } else {
                SongPlayLevel.L4_ORIGINAL_GROOVE
            }
        )
    }
    val bottleneckTracker = remember(song.id) { TransitionBottleneckTracker() }
    var recommendedBottleneck by remember(song.id) { mutableStateOf<BottleneckRecommendation?>(null) }
    var toDegree by remember { mutableStateOf(false) }
    var autoScroll by remember { mutableStateOf(false) }

    var selectedPopupChord by remember { mutableStateOf<ChordVoicing?>(null) }

    var isPlaying by remember { mutableStateOf(false) }
    var speed by remember {
        mutableDoubleStateOf(
            homework?.speed ?: launchConfig?.initialSpeed ?: when (launchConfig?.initialMode) {
                PracticeMode.SLOW -> 0.60
                PracticeMode.FULL -> 1.0
                else -> 0.75
            }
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
    val displayedKey = ScoreTheoryEngine.transformChord(
        song.arrangedKey.removeSuffix("m"), transpose, false, false, "C"
    ) + if (isMinorKey) "m" else ""

    val parsedScore = remember(song.chordPro, transpose, simplify, toDegree, displayedKey, playLevel) {
        val rawParsed = ScoreTheoryEngine.parseChordPro(song.chordPro, transpose, simplify, toDegree, displayedKey)
        if (playLevel == SongPlayLevel.L4_ORIGINAL_GROOVE || toDegree) {
            rawParsed
        } else {
            val mappedChords = rawParsed.usedChords.map {
                AdaptiveArrangementEngine.simplifyChordForLevel(it, playLevel)
            }.distinct()
            val mappedBlocks = rawParsed.blocks.map { block ->
                val mappedTokens = block.tokens.map { tk ->
                    if (tk.displayChord.isBlank()) {
                        tk
                    } else {
                        val disp = AdaptiveArrangementEngine.simplifyChordForLevel(tk.displayChord, playLevel)
                        val rawLookup = tk.lookupChord.ifBlank { tk.displayChord }
                        val lookup = if (playLevel == SongPlayLevel.L1_ROOT_PULSE) {
                            AdaptiveArrangementEngine.extractBassRoot(rawLookup)
                        } else {
                            AdaptiveArrangementEngine.simplifyChordForLevel(rawLookup, playLevel)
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
    var gameFeedback by remember { mutableStateOf("准备就绪：开启麦克风，按节拍或「等你模式」弹响目标和弦") }
    var gameTimingBadge by remember { mutableStateOf("READY") }
    var gameDiagTip by remember { mutableStateOf("仅在当前曲目和弦范围内校验，低置信信号不误报") }
    var gameTargetChord by remember {
        mutableStateOf(
            ScoreTheoryEngine.transformChord(
                currentSection.chords.firstOrNull() ?: song.chords.firstOrNull() ?: "C",
                transpose, simplify, false, displayedKey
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
    val highwayBlocks = remember(song.id, loopStartBar, loopEndBar, transpose, simplify) {
        NoteHighwayEngine.buildSongHighway(song, loopStartBar, loopEndBar, transpose, simplify)
    }
    val highwayHitStates = remember { mutableStateMapOf<Int, HighwayHitState>() }
    var highwayCurrentBeat by remember(loopStartBar, song.beatsPerBar) {
        mutableDoubleStateOf((loopStartBar - 1) * song.beatsPerBar.toDouble())
    }
    val scoredEvents = remember { mutableStateListOf<ScoredChordEvent>() }
    var lastAttemptResult by remember { mutableStateOf<PracticeAttempt?>(null) }

    var scoreFollower by remember(song.id, currentSection.sectionId, loopStartBar, loopEndBar, transpose, simplify, displayedKey) {
        mutableStateOf(
            OnlineScoreFollower.buildForSection(
                song = song,
                section = currentSection,
                transpose = transpose,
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
    var calibRunning by remember { mutableStateOf(false) }
    var calibSamples by remember { mutableStateOf(listOf<Int>()) }
    var calibStatus by remember { mutableStateOf("点击开始后，跟随 4 声节拍清脆拍手或拨空弦即可") }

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
            transpose = transpose,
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

    // 歌词模式按 BPM 与倍速推进的智能滚屏（取代固定步长）
    LaunchedEffect(autoScroll, isPlaying, viewMode, speed) {
        while (autoScroll && viewMode == "lyrics") {
            delay(120L)
            if (scrollState.maxValue > 0) {
                val estTotalMs = (song.totalMs / speed.coerceAtLeast(0.4)).coerceAtLeast(8000.0)
                val stepPx = ((scrollState.maxValue * 120.0) / estTotalMs).roundToInt().coerceAtLeast(1)
                scrollState.scrollTo((scrollState.value + stepPx).coerceAtMost(scrollState.maxValue))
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
        }
        audioEngine.startMetronome(iss.drillBpm, 4) { b -> drillBeat = b }
        while (drillRunning && drillSecondsLeft > 0) {
            delay(1000L)
            drillSecondsLeft -= 1
        }
        if (drillSecondsLeft <= 0 && drillRunning) {
            drillRunning = false
            audioEngine.stopMetronome()
            val skillIds = iss.drillChords.map { LearnerEngine.chordSymbolToSkillId(it) }.toMutableList()
            if (iss.drillChords.size >= 2) {
                skillIds.add("change:${iss.drillChords[0]}>${iss.drillChords[1]}")
            }
            val nextState = learnerRepo.recordQuickDrillOrPitch(skillIds, result = 0.86, minutes = 1, entry = "drill")
            onLearnerStateChanged(nextState)
            Toast.makeText(context, "✅ 1 分钟专项小练习已完成，技能掌握度已更新！", Toast.LENGTH_SHORT).show()
        }
    }

    LaunchedEffect(song.id, transpose) {
        audioEngine.prewarmSongAudio(song, transpose)
    }

    LaunchedEffect(isPlaying, speed, currentBar, currentBeat, practiceMode) {
        if (practiceMode == PracticeMode.WAIT) {
            val step = scoreFollower.currentStep()
            if (step != null) {
                highwayCurrentBeat = (step.bar - 1) * song.beatsPerBar + (step.beat - 1.0)
            }
            return@LaunchedEffect
        }
        if (!isPlaying) return@LaunchedEffect
        val baseBeat = (currentBar - 1) * song.beatsPerBar + (currentBeat - 1).coerceAtLeast(0).toDouble()
        val beatsPerSec = (song.bpm * speed.coerceAtLeast(0.4)) / 60.0
        val startSliceMs = System.currentTimeMillis()
        while (isPlaying) {
            val elapsedSec = (System.currentTimeMillis() - startSliceMs) / 1000.0
            highwayCurrentBeat = baseBeat + elapsedSec * beatsPerSec
            delay(33L)
        }
    }

    LaunchedEffect(isPlaying) {
        if (!isPlaying) {
            audioEngine.stopSongPlayback()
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
                gameTargetChord = ScoreTheoryEngine.transformChord(rawChord, transpose, simplify, false, displayedKey)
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
        diag: String = "高置信校验通过",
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
                "EARLY" -> "⚡略抢拍"
                "LATE" -> "⏳略拖拍"
                else -> "🎯卡点精准"
            }
            gameFeedback = "$tZh · 命中 [$played] (+${pts}分)"
        } else {
            gameCombo = 0
            gameFeedback = "识别到 [$played]，当前目标为 [$gameTargetChord]"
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

    fun startGameMic() {
        var lastJudgedBar = -1
        var prevRms = 0.0
        var lastChordSwitchMs = System.currentTimeMillis()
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
            gameDiagTip = "🛡️ Wave 4 外放参考谱减抗串音已启用：自动轻音吉他/主音（保留鼓+贝斯打拍），并从 Oboe 实时抽样抵消扬声器回声干扰"
        }
        OpsTelemetryClient.track(
            "practice_start",
            mapOf("song_id" to song.id, "section_id" to currentSection.sectionId, "mode" to practiceMode.name)
        )
        sessionStartedAtMs = System.currentTimeMillis()
        lastBeatAnchorMs = sessionStartedAtMs
        val ok = audioEngine.startMicrophoneStream(22050, enableAec = !isHeadsetConnected) { pcm, len ->
            if (practiceMode != PracticeMode.WAIT && lastJudgedBar == currentBar) return@startMicrophoneStream
            val rawOffsetMs = NoteHighwayEngine.computeBeatPhaseOffsetMs(
                System.currentTimeMillis(),
                lastBeatAnchorMs,
                beatMs
            )
            val refLen = if (!isHeadsetConnected) audioEngine.readRecentReferencePcm(refBuf, refBuf.size) else 0
            val verified = if (refLen > 0) {
                ChordDetectorEngine.verifyTargetChordWithReference(
                    pcm, len, 22050, refBuf, refLen, audioEngine.referenceSampleRateHz(),
                    parsedScore.usedChords, chromaLookup, gameTargetChord, rawOffsetMs, latencyMs, prevRms
                )
            } else {
                ChordDetectorEngine.verifyTargetChord(
                    pcm, len, 22050, parsedScore.usedChords, chromaLookup,
                    gameTargetChord, rawOffsetMs, latencyMs, prevRms
                )
            }
            prevRms = verified.rms
            if (!verified.silent && verified.confidence >= 0.62) {
                val now = System.currentTimeMillis()
                if (practiceMode == PracticeMode.WAIT) {
                    val stepBefore = scoreFollower.currentStep()
                    val adv = scoreFollower.onVerifiedChord(verified, now)
                    if (adv.advanced) {
                        android.os.Handler(android.os.Looper.getMainLooper()).post {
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
                            gameFeedback = "✨ 等你模式命中！切换耗时 ${latMs}ms"
                            gameDiagTip = if (adv.completed) "🎉 本段已完成，正在生成单点诊断！" else "请接着按 [${adv.currentTargetChord}]"
                            if (adv.completed) {
                                finalizeSectionAttempt()
                            }
                        }
                    } else if (!verified.targetMatched && verified.hasOnset && stepBefore != null) {
                        android.os.Handler(android.os.Looper.getMainLooper()).post {
                            val bn = bottleneckTracker.recordTransition(
                                bar = stepBefore.bar,
                                fromChord = stepBefore.prevChord,
                                toChord = stepBefore.expectedChord,
                                hit = false,
                                changeLatencyMs = 1500,
                                totalBars = totalBars
                            )
                            if (bn != null) recommendedBottleneck = bn
                        }
                    }
                } else {
                    lastJudgedBar = currentBar
                    val lat = (now - lastChordSwitchMs).toInt().coerceIn(220, 3500)
                    lastChordSwitchMs = now
                    val confPct = (verified.confidence * 100).roundToInt()
                    android.os.Handler(android.os.Looper.getMainLooper()).post {
                        recordJudge(
                            hit = verified.targetMatched,
                            played = verified.detectedChord,
                            timingTag = verified.timingTag,
                            diag = "置信度 ${confPct}% · 已补偿设备延迟 ${latencyMs}ms",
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
            gameFeedback = "设备无可用麦克风，可点下方「模拟正确扫弦」体验流程与诊断"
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
                calibStatus = "校准中：听到提示音后请清脆拍手或拨响 1 弦（共 4 次）"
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
        }
        calibRunning = true
        calibSamples = emptyList()
        calibStatus = "校准中：听到提示音后请清脆拍手或拨响 1 弦（共 4 次）"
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
            calibStatus = "当前设备无法打开麦克风，请直接点「使用通路默认估值」"
            return@LaunchedEffect
        }
        for (round in 1..4) {
            if (!calibRunning) break
            lastPulseSentMs = System.currentTimeMillis()
            waitingEcho = true
            audioEngine.playDrumHit("accent")
            calibStatus = "第 $round / 4 次校准音已发出，请拍手或拨弦..."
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
        calibStatus = "✅ 校准完成！往返延迟 ${updated.calibration.roundTripLatencyMs}ms（${if (collected.isNotEmpty()) "实测 ${collected.size} 次" else "通路默认"}）"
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
            gameDiagTip = "🛡️ 外放排练模式：未检测到耳机，已自动静音伴奏吉他与主音轨（保留真实鼓+贝斯打拍），防外放串音干扰判分；插入耳机自动恢复全轨"
        } else if ((!gameMicOn || isHeadsetConnected) && autoMutedStemsByMic.isNotEmpty()) {
            autoMutedStemsByMic.forEach { stemKey -> stemMute[stemKey] = false }
            autoMutedStemsByMic = emptySet()
            if (isPlaying) {
                audioEngine.updateSongPlaybackParams(loopStartBar, loopEndBar, speed, transpose, currentMutedStems())
            }
            gameDiagTip = if (isHeadsetConnected && gameMicOn) {
                "🎧 已检测到耳机，自动恢复全轨伴奏并关闭通话回声处理以保留原声延音"
            } else {
                "已关闭麦克风监听，恢复完整四轨伴奏"
            }
        }
    }

    DisposableEffect(audioManager) {
        val am = audioManager
        if (am != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val cb = object : AudioDeviceCallback() {
                override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
                    isHeadsetConnected = hasExternalHeadsetConnected(am)
                }

                override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
                    isHeadsetConnected = hasExternalHeadsetConnected(am)
                }
            }
            am.registerAudioDeviceCallback(cb, Handler(Looper.getMainLooper()))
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

    DisposableEffect(Unit) {
        onDispose {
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
            title = { Text("⏱️ 10 秒设备延迟校准") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "安卓外放/耳机与蓝牙的音频延迟差异很大，校准后「抢拍/拖拍」判定才真正可信：",
                        fontSize = 12.sp
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("speaker" to "外放", "wired" to "有线耳机", "bluetooth" to "蓝牙耳机").forEach { (r, lbl) ->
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
                    Text(if (calibRunning) "校准中..." else "开始 4 拍实测")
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
                        Text("用通路默认值")
                    }
                    TextButton(onClick = {
                        calibRunning = false
                        audioEngine.stopMicrophoneStream()
                        showCalibDialog = false
                    }) {
                        Text("关闭")
                    }
                }
            }
        )
    }

    val reqTuning = tunings.find { it.id == song.tuningId }
    val needSpecialTuning = song.tuningId != currentTuningId

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        // 大屏平板自动居中限制最佳阅谱视宽 (max 880dp)，小屏手机 100% 铺满
        Column(
            modifier = Modifier
                .widthIn(max = 880.dp)
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(start = spec.horizontalPadding, end = spec.horizontalPadding, top = 8.dp, bottom = 92.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "‹ 返回曲库",
                    color = Color(0xFF38BDF8),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clickable { onBack() }
                        .padding(vertical = 6.dp)
                )
                Text(
                    text = "${displayedKey}调 · ${(song.bpm * speed).toInt()} BPM",
                    color = Color(0xFF34D399),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0xFF131A26))
                    .border(1.dp, Color(0xFF1F2B3E), RoundedCornerShape(16.dp))
                    .padding(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(song.title, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
                    if (song.qualityTier == "L3") {
                        Text(
                            text = "★ L3 精修",
                            color = Color(0xFFFBBF24),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(99.dp))
                                .background(Color(0x2BF59E0B))
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
                Text("${song.artist} · ${song.license}", color = Color(0xFF94A3B8), fontSize = 11.sp)
                if (song.sourceReference.isNotEmpty()) {
                    Text("来源核验: ${song.sourceReference}", color = Color(0xFF64748B), fontSize = 10.sp)
                }

                if (homework != null) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "🎓 老师布置作业：${homework.teacherNote}",
                        color = Color(0xFF93C5FD),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(9.dp))
                            .background(Color(0x263B82F6))
                            .border(1.dp, Color(0x663B82F6), RoundedCornerShape(9.dp))
                            .padding(horizontal = 10.dp, vertical = 7.dp)
                    )
                }

                if (needSpecialTuning) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0x29F59E0B))
                            .border(1.dp, Color(0x73F59E0B), RoundedCornerShape(10.dp))
                            .clickable { onJumpToTuning(song.tuningId) }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("⚠️ 需「${reqTuning?.name ?: song.tuningId}」", color = Color(0xFFFBBF24), fontSize = 12.sp)
                        Text("去调音 ▸", color = Color(0xFFFBBF24), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }

                // 难度自适应改编横幅
                if (bestArrangement.adaptationReason != null &&
                    (transpose != bestArrangement.transposeSemitones || simplify != bestArrangement.simplifyBarre)
                ) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0x1F10B981))
                            .border(1.dp, Color(0x6610B981), RoundedCornerShape(10.dp))
                            .clickable {
                                transpose = bestArrangement.transposeSemitones
                                simplify = bestArrangement.simplifyBarre
                            }
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "✨ ${bestArrangement.adaptationReason}",
                            color = Color(0xFF34D399),
                            fontSize = 11.sp,
                            modifier = Modifier.weight(1f)
                        )
                        Text("一键适配", color = Color(0xFF34D399), fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                    }
                }

                // S3 语义段落选择 + 4 级渐进模式 + 延迟校准徽章
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    sections.forEach { sec ->
                        val active = sec.sectionId == currentSection.sectionId
                        Text(
                            text = "${sec.label} (${sec.barStart}-${sec.barEnd}小节)",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (active) Color(0xFF042F2E) else Color(0xFFCBD5E1),
                            modifier = Modifier
                                .clip(RoundedCornerShape(99.dp))
                                .background(if (active) Color(0xFF38BDF8) else Color(0xFF0B0F17))
                                .border(1.dp, if (active) Color(0xFF38BDF8) else Color(0xFF263248), RoundedCornerShape(99.dp))
                                .clickable { selectSection(sec.sectionId) }
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }

                if (currentSection.hardestChange != null) {
                    Text(
                        text = "🎯 本段重点换和弦：${currentSection.hardestChange}",
                        color = Color(0xFFFBBF24),
                        fontSize = 11.sp,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(
                        PracticeMode.LISTEN to "① 试听",
                        PracticeMode.SLOW to "② 慢速 60%",
                        PracticeMode.WAIT to "③ 等你模式",
                        PracticeMode.FULL to "④ 原速"
                    ).forEach { (pm, lbl) ->
                        val active = practiceMode == pm
                        Text(
                            text = lbl,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (active) Color(0xFF042F2E) else Color(0xFFE2E8F0),
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (active) Color(0xFF10B981) else Color(0xFF1C2536))
                                .clickable {
                                    practiceMode = pm
                                    when (pm) {
                                        PracticeMode.LISTEN -> {
                                            speed = 0.75
                                            isPlaying = true
                                        }
                                        PracticeMode.SLOW -> {
                                            speed = 0.60
                                        }
                                        PracticeMode.WAIT -> {
                                            viewMode = "game"
                                            isPlaying = false
                                            scoreFollower.reset()
                                            syncWaitStepDisplay()
                                        }
                                        PracticeMode.FULL -> {
                                            speed = 1.0
                                        }
                                    }
                                }
                                .padding(horizontal = 9.dp, vertical = 5.dp)
                        )
                    }

                    val cal = learnerState.calibration
                    Text(
                        text = if (cal.isCalibrated) "⏱ 延迟 ${cal.roundTripLatencyMs}ms ✓" else "⏱ 点此校准延迟",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (cal.isCalibrated) Color(0xFF34D399) else Color(0xFFFBBF24),
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFF0B0F17))
                            .border(1.dp, if (cal.isCalibrated) Color(0x6610B981) else Color(0x88F59E0B), RoundedCornerShape(8.dp))
                            .clickable { showCalibDialog = true }
                            .padding(horizontal = 9.dp, vertical = 5.dp)
                    )

                    Text(
                        text = "🎸 虚拟吉他试弹",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFFFDE68A),
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0x28F59E0B))
                            .border(1.dp, Color(0x66F59E0B), RoundedCornerShape(8.dp))
                            .clickable(onClick = onOpenInVirtualGuitar)
                            .padding(horizontal = 9.dp, vertical = 5.dp)
                    )
                }

                // Phase B2: Lv.1–Lv.4 自适应手指降维条 + 瓶颈卡点 2 小节等你微循环入口
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SongPlayLevel.entries.forEach { lv ->
                        val active = playLevel == lv
                        Text(
                            text = lv.shortLabel,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (active) Color(0xFF042F2E) else Color(0xFFCBD5E1),
                            modifier = Modifier
                                .clip(RoundedCornerShape(7.dp))
                                .background(if (active) Color(0xFF34D399) else Color(0xFF182235))
                                .border(1.dp, if (active) Color(0xFF34D399) else Color(0xFF283548), RoundedCornerShape(7.dp))
                                .clickable {
                                    playLevel = lv
                                    simplify = lv.levelIndex <= 2
                                    OpsTelemetryClient.track(
                                        "play_level_switch",
                                        mapOf("song_id" to song.id, "level" to lv.name)
                                    )
                                }
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
                recommendedBottleneck?.let { bn ->
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0x2E38BDF8))
                            .border(1.dp, Color(0x8838BDF8), RoundedCornerShape(8.dp))
                            .clickable {
                                loopStartBar = bn.loopStartBar
                                loopEndBar = bn.loopEndBar
                                speed = bn.recommendedSpeed
                                practiceMode = PracticeMode.WAIT
                                viewMode = "game"
                                isPlaying = false
                                scoreFollower.reset()
                                syncWaitStepDisplay()
                                OpsTelemetryClient.track(
                                    "bottleneck_microloop_started",
                                    mapOf(
                                        "song_id" to song.id,
                                        "transition" to bn.transitionKey,
                                        "loop_bars" to "${bn.loopStartBar}-${bn.loopEndBar}"
                                    )
                                )
                            }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "🎯 发现转换卡点 ${bn.transitionKey}（已卡${bn.missCount}次）：点此开启第 ${bn.loopStartBar}~${bn.loopEndBar} 小节「等你微循环 0.75x」",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color(0xFFBAE6FD)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF0B0F17))
                        .padding(4.dp)
                ) {
                    listOf(
                        "lyrics" to "弹唱词谱",
                        "tab" to "六线谱",
                        "stems" to "四轨伴奏",
                        "game" to "听音打分"
                    ).forEach { (m, label) ->
                        val active = viewMode == m
                        Text(
                            text = label,
                            fontSize = if (spec.widthDp < 360) 11.sp else 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (active) Color(0xFF042F2E) else Color(0xFF94A3B8),
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (active) Color(0xFF10B981) else Color.Transparent)
                                .clickable { viewMode = m }
                                .padding(vertical = 7.dp),
                            textAlign = TextAlign.Center
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFF0B0F17))
                            .border(1.dp, Color(0xFF263248), RoundedCornerShape(8.dp))
                    ) {
                        Text(
                            text = "降调♭",
                            fontSize = 11.sp,
                            color = Color(0xFF38BDF8),
                            modifier = Modifier
                                .clickable { transpose = (transpose - 1).coerceIn(-6, 6) }
                                .padding(horizontal = 8.dp, vertical = 5.dp)
                        )
                        Text(
                            text = if (transpose == 0) "原调" else if (transpose > 0) "+$transpose" else "$transpose",
                            fontSize = 11.sp,
                            color = Color(0xFFFBBF24),
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 6.dp)
                        )
                        Text(
                            text = "升调♯",
                            fontSize = 11.sp,
                            color = Color(0xFF38BDF8),
                            modifier = Modifier
                                .clickable { transpose = (transpose + 1).coerceIn(-6, 6) }
                                .padding(horizontal = 8.dp, vertical = 5.dp)
                        )
                    }

                    Text(
                        text = "免横按简化",
                        fontSize = 11.sp,
                        color = if (simplify) Color(0xFF34D399) else Color(0xFFCBD5E1),
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (simplify) Color(0x3310B981) else Color(0xFF1C2536))
                            .clickable {
                                val nextSimple = !simplify
                                simplify = nextSimple
                                playLevel = if (nextSimple) SongPlayLevel.L2_SIMPLE_OPEN_CHORD else SongPlayLevel.L4_ORIGINAL_GROOVE
                            }
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    )

                    Text(
                        text = "级数谱",
                        fontSize = 11.sp,
                        color = if (toDegree) Color(0xFF34D399) else Color(0xFFCBD5E1),
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (toDegree) Color(0x3310B981) else Color(0xFF1C2536))
                            .clickable { toDegree = !toDegree }
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    )

                    if (viewMode == "lyrics") {
                        Text(
                            text = if (autoScroll) "⏸ 滚屏中" else "⇣ 自动滚屏",
                            fontSize = 11.sp,
                            color = if (autoScroll) Color(0xFF34D399) else Color(0xFFCBD5E1),
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (autoScroll) Color(0x3310B981) else Color(0xFF1C2536))
                                .clickable { autoScroll = !autoScroll }
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF131A26))
                    .border(1.dp, Color(0xFF1F2B3E), RoundedCornerShape(14.dp))
                    .padding(12.dp)
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text("点按试听指法：", color = Color(0xFF94A3B8), fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
                    parsedScore.usedChords.forEach { sym ->
                        Text(
                            text = "🔊 $sym",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF34D399),
                            modifier = Modifier
                                .clip(RoundedCornerShape(7.dp))
                                .background(Color(0xFF1C2536))
                                .clickable {
                                    val cObj = chords.find { it.instrument == song.instrument && it.symbol == sym }
                                        ?: chords.find { it.symbol == sym }
                                    if (cObj != null) {
                                        audioEngine.strumMidiNotes(cObj.midiNotes, 0.30)
                                        selectedPopupChord = cObj
                                    }
                                }
                                .padding(horizontal = 9.dp, vertical = 4.dp)
                        )
                    }
                }

                selectedPopupChord?.let { c ->
                    Spacer(modifier = Modifier.height(8.dp))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFF0B0F17))
                            .padding(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("${c.symbol} · ${c.nameZh}", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            Text("收起 ✕", color = Color(0xFF94A3B8), fontSize = 11.sp, modifier = Modifier.clickable { selectedPopupChord = null })
                        }
                        Text(
                            text = "弦品(低→高): ${c.frets.joinToString(" ") { if (it < 0) "X" else it.toString() }}  |  指法: ${c.fingers.joinToString(" ") { if (it == 0) "-" else it.toString() }}",
                            color = Color(0xFFFBBF24),
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                        Text(c.description, color = Color(0xFF94A3B8), fontSize = 11.sp, modifier = Modifier.padding(top = 2.dp))
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            when (viewMode) {
                "lyrics" -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0xFF131A26))
                            .border(1.dp, Color(0xFF1F2B3E), RoundedCornerShape(14.dp))
                            .padding(14.dp)
                    ) {
                        val lyricFont = if (spec.widthDp >= 600) 17.sp else 15.sp
                        parsedScore.blocks.forEach { block ->
                            if (block.isSection) {
                                Text(
                                    text = "▎${block.sectionTitle}",
                                    color = Color(0xFFFBBF24),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(top = 10.dp, bottom = 4.dp)
                                )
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
                                                        audioEngine.strumMidiNotes(it.midiNotes, 0.30)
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

                "tab" -> {
                    val isUku = song.instrument == "ukulele"
                    val strLabels = if (isUku) listOf("A", "E", "C", "G") else listOf("e", "B", "G", "D", "A", "E")
                    val tabCols = if (spec.widthDp >= 700) 2 else 1

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0xFF131A26))
                            .border(1.dp, Color(0xFF1F2B3E), RoundedCornerShape(14.dp))
                            .padding(14.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("🔁 循环区间: 第 $loopStartBar ~ $loopEndBar 小节", color = Color(0xFFFBBF24), fontSize = 12.sp)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = "切换A-B段",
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
                                    text = "全曲",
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
                                        ScoreTheoryEngine.transformChord(it, transpose, simplify, toDegree, displayedKey)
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
                                            Text(
                                                text = "第 $barNum 小节 ${if (firstChord.isNotEmpty()) "[$firstChord]" else ""}",
                                                color = Color(0xFF94A3B8),
                                                fontSize = 11.sp
                                            )
                                            // 显示扫弦方向箭头 ↓ ↑ 与节拍时值提示
                                            val strokes = measure.events.mapNotNull { it.stroke.takeIf { s -> s.isNotEmpty() } }
                                            if (strokes.isNotEmpty()) {
                                                Text(
                                                    text = "扫弦: ${strokes.joinToString(" ")}",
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
                                                        val shifted = found.fret + transpose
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

                "stems" -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0xFF131A26))
                            .border(1.dp, Color(0xFF1F2B3E), RoundedCornerShape(14.dp))
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "🎛️ 四轨伴奏混音台（点按静音「吉他伴奏轨」用你的真琴合奏）",
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = if (speakerOpt) "🔊 手机外放增强" else "🎧 耳机监听模式",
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
                            "lead" to "🎵 主旋律轨 (Lead Melody)",
                            "guitar" to "🎸 吉他伴奏轨 (Acoustic Backing)",
                            "bass" to "🔊 贝斯低音轨 (Bassline)",
                            "drums" to "🥁 鼓组节拍轨 (Drums & Groove)"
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
                                    text = if (muted) "已静音 MUTE" else "发声中 ON",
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
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0xFF131A26))
                            .border(1.dp, Color(0xFF1F2B3E), RoundedCornerShape(14.dp))
                            .padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("$gameScore", color = Color(0xFF34D399), fontSize = 22.sp, fontWeight = FontWeight.Black)
                                Text("总得分", color = Color(0xFF94A3B8), fontSize = 11.sp)
                            }
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("${gameCombo}x", color = Color(0xFF34D399), fontSize = 22.sp, fontWeight = FontWeight.Black)
                                Text("连击Combo", color = Color(0xFF94A3B8), fontSize = 11.sp)
                            }
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("$acc%", color = Color(0xFF34D399), fontSize = 22.sp, fontWeight = FontWeight.Black)
                                Text("准确率", color = Color(0xFF94A3B8), fontSize = 11.sp)
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        if (highwayBlocks.isNotEmpty()) {
                            NoteHighwayView(
                                blocks = highwayBlocks,
                                currentBeat = highwayCurrentBeat,
                                hitStates = highwayHitStates,
                                lookaheadBeats = song.beatsPerBar.toDouble(),
                                trackHeight = 68.dp,
                                beatsPerBar = song.beatsPerBar,
                                autoTempoState = autoTempoState,
                                onToggleAutoTempo = {
                                    val nextEnabled = !autoTempoState.enabled
                                    autoTempoState = if (nextEnabled) {
                                        speed = 0.70
                                        AutoTempoState(
                                            enabled = true,
                                            currentSpeed = 0.70,
                                            lastAdjustmentMessage = "Auto-Tempo 已开启（70% 起步，命中 ≥85% 自动提速）"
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
                                text = if (practiceMode == PracticeMode.WAIT) "等你模式步进 ($waitStepText) · 第 $currentBar 小节"
                                else "第 $currentBar 小节目标和弦",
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
                        Text(gameTargetChord, color = Color(0xFFFBBF24), fontSize = 46.sp, fontWeight = FontWeight.Black)
                        if (practiceMode == PracticeMode.WAIT && gameNextChord != null) {
                            Text("下一个预告：[$gameNextChord]", color = Color(0xFF93C5FD), fontSize = 11.sp)
                        }
                        Text(gameFeedback, color = Color(0xFF34D399), fontSize = 12.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                        Text(
                            text = gameDiagTip,
                            color = Color(0xFF93C5FD),
                            fontSize = 11.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .padding(top = 6.dp)
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0xFF0B0F17))
                                .padding(8.dp)
                        )
                        Spacer(modifier = Modifier.height(14.dp))

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = if (gameMicOn) "🎙️ 真琴监听中" else "🎙️ 开启麦克风校验",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (gameMicOn) Color(0xFF042F2E) else Color.White,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (gameMicOn) Color(0xFF10B981) else Color(0xFF1C2536))
                                    .clickable {
                                        if (gameMicOn) {
                                            audioEngine.stopMicrophoneStream()
                                            gameMicOn = false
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
                                    .padding(horizontal = 12.dp, vertical = 9.dp)
                            )

                            Text(
                                text = "🎸 演示扫弦(不入账)",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF042F2E),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color(0xFF10B981))
                                    .clickable {
                                        chords.find { it.symbol == gameTargetChord }?.let {
                                            audioEngine.strumMidiNotes(it.midiNotes, 0.30)
                                        }
                                        if (practiceMode == PracticeMode.WAIT) {
                                            val adv = scoreFollower.confirmCurrentStep()
                                            syncWaitStepDisplay()
                                            gameHits += 1; gameTotal += 1; gameCombo += 1
                                            gameScore += 120 + gameCombo * 15
                                            gameFeedback = "✨ 演示步进 (${adv.recordedEvent?.changeLatencyMs ?: 520}ms，不计入真实掌握度)"
                                            if (adv.completed) finalizeSectionAttempt()
                                        } else {
                                            recordJudge(
                                                true,
                                                gameTargetChord,
                                                "PERFECT",
                                                "演示扫弦（已标记为 SIMULATED，不污染真实掌握度）",
                                                evidenceSource = EvidenceSource.SIMULATED
                                            )
                                        }
                                    }
                                    .padding(horizontal = 12.dp, vertical = 9.dp)
                            )

                            Text(
                                text = "✅ 结束本段并诊断",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF042F2E),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color(0xFF38BDF8))
                                    .clickable { finalizeSectionAttempt() }
                                    .padding(horizontal = 12.dp, vertical = 9.dp)
                            )

                            Text(
                                text = "🏅 生成战报海报",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFFFBBF24),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color(0x29F59E0B))
                                    .border(1.dp, Color(0x73F59E0B), RoundedCornerShape(10.dp))
                                    .clickable {
                                        PosterAndHomeworkHelper.generateAndSharePracticePoster(
                                            context = context,
                                            songTitle = song.title,
                                            score = gameScore,
                                            accuracy = acc,
                                            combo = gameCombo,
                                            diagnosisTip = lastAttemptResult?.primaryIssue?.detail ?: gameDiagTip,
                                            completedDays = learnerState.streakDays(LearnerEngine.formatDateUtc8(System.currentTimeMillis())).coerceAtLeast(1)
                                        )
                                    }
                                    .padding(horizontal = 12.dp, vertical = 9.dp)
                            )
                        }

                        // S4 & S5 L2 老师话术改写诊断 + 1 分钟专项小练习 + 明日练琴提醒
                        val attempt = lastAttemptResult
                        val primaryIssue = attempt?.primaryIssue
                        if (attempt != null && primaryIssue != null) {
                            val firstEvt = scoredEvents.firstOrNull { it.targetChord.isNotBlank() }
                            val coachFacts = remember(attempt.attemptId, primaryIssue.issueCode) {
                                DiagnosisFacts(
                                    issueCode = primaryIssue.issueCode,
                                    targetChord = firstEvt?.targetChord ?: gameTargetChord,
                                    detectedChord = firstEvt?.detectedChord,
                                    timingDeltaMs = firstEvt?.rawOffsetMs ?: 0,
                                    bottleneckBar = firstEvt?.bar ?: currentBar,
                                    transitionKey = if (firstEvt?.prevChord != null && firstEvt.targetChord != null) {
                                        "${firstEvt.prevChord}->${firstEvt.targetChord}"
                                    } else {
                                        recommendedBottleneck?.transitionKey
                                    },
                                    prescriptionMinutes = 1
                                )
                            }
                            val teacherAdvice = remember(coachFacts) {
                                CoachPhrasingEngine.renderLocalTemplate(coachFacts)
                            }
                            var adviceHelpfulSent by remember(attempt.attemptId) { mutableStateOf<Boolean?>(null) }

                            Spacer(modifier = Modifier.height(14.dp))
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color(0xFF0B0F17))
                                    .border(1.dp, Color(0xFF38BDF8), RoundedCornerShape(12.dp))
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("🎓 AI 私教诊断与处方", color = Color(0xFF38BDF8), fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = if (adviceHelpfulSent == true) "👍 已赞" else "👍 有用",
                                            color = if (adviceHelpfulSent == true) Color(0xFF34D399) else Color(0xFF94A3B8),
                                            fontSize = 11.sp,
                                            modifier = Modifier.clickable(enabled = adviceHelpfulSent == null) {
                                                adviceHelpfulSent = true
                                                CoachPhrasingEngine.recordAdviceFeedback(teacherAdvice, helpful = true)
                                            }
                                        )
                                        Text(
                                            text = if (attempt.userDisputed || adviceHelpfulSent == false) "已反馈误报 ✓" else "👎 这条不对",
                                            color = if (attempt.userDisputed || adviceHelpfulSent == false) Color(0xFFFBBF24) else Color(0xFF94A3B8),
                                            fontSize = 11.sp,
                                            modifier = Modifier.clickable(enabled = !attempt.userDisputed && adviceHelpfulSent != false) {
                                                adviceHelpfulSent = false
                                                CoachPhrasingEngine.recordAdviceFeedback(teacherAdvice, helpful = false)
                                                val updated = learnerRepo.disputeAttempt(attempt.attemptId)
                                                onLearnerStateChanged(updated)
                                                lastAttemptResult = attempt.copy(userDisputed = true)
                                                OpsTelemetryClient.submitFeedback(
                                                    category = "diagnosis_dispute",
                                                    message = "用户反馈单点诊断不准确: ${primaryIssue.issueCode}",
                                                    contextMap = mapOf("song_id" to song.id, "issue_code" to primaryIssue.issueCode)
                                                )
                                            }
                                        )
                                    }
                                }
                                Text(teacherAdvice.headline, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                Text(teacherAdvice.body, color = Color(0xFFCBD5E1), fontSize = 12.sp)
                                Text(teacherAdvice.oneMinuteAction, color = Color(0xFF34D399), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)

                                Text(
                                    text = if (drillRunning) "⏹ 停止小练习 (剩 ${drillSecondsLeft}s · 第 ${drillBeat} 拍)" else "▶ ${primaryIssue.drillTitle}",
                                    color = Color(0xFF042F2E),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(9.dp))
                                        .background(if (drillRunning) Color(0xFFF59E0B) else Color(0xFF10B981))
                                        .clickable {
                                            if (drillRunning) {
                                                drillRunning = false
                                                audioEngine.stopMetronome()
                                            } else {
                                                activeDrillIssue = primaryIssue
                                                drillSecondsLeft = primaryIssue.drillDurationSec
                                                drillRunning = true
                                                OpsTelemetryClient.track("drill_start", mapOf("issue_code" to primaryIssue.issueCode, "bpm" to primaryIssue.drillBpm))
                                            }
                                        }
                                        .padding(horizontal = 12.dp, vertical = 9.dp),
                                    textAlign = TextAlign.Center
                                )

                                // S5 练后小结 + 明日提醒开关
                                val todayLog = learnerState.dailyLogs[LearnerEngine.formatDateUtc8(System.currentTimeMillis())]
                                val streak = learnerState.streakDays(LearnerEngine.formatDateUtc8(System.currentTimeMillis()))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "今日已练 ${todayLog?.minutes ?: 1} 分钟 · 连续 ${streak} 天",
                                        color = Color(0xFF94A3B8),
                                        fontSize = 11.sp
                                    )
                                    val remOn = learnerState.profile.reminderEnabled
                                    val notifLauncher = rememberLauncherForActivityResult(
                                        contract = ActivityResultContracts.RequestPermission()
                                    ) { granted ->
                                        val updated = learnerRepo.updateProfile(reminderEnabled = true)
                                        onLearnerStateChanged(updated)
                                        ReviewReminderScheduler.syncSchedule(context, updated)
                                        Toast.makeText(
                                            context,
                                            if (granted) "已开启系统级间隔复习提醒（晚${updated.profile.reminderHour}:00）" else "已记录提醒偏好（未授通知权限，仅App内展示）",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                    Text(
                                        text = if (remOn) "🔔 明日提醒已开" else "🔕 开启明日练琴提醒",
                                        color = if (remOn) Color(0xFF34D399) else Color(0xFF38BDF8),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.clickable {
                                            val next = !remOn
                                            if (next && Build.VERSION.SDK_INT >= 33 &&
                                                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                                            ) {
                                                OpsTelemetryClient.track("reminder_opt_in", mapOf("enabled" to true))
                                                notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                            } else {
                                                val updated = learnerRepo.updateProfile(reminderEnabled = next)
                                                onLearnerStateChanged(updated)
                                                ReviewReminderScheduler.syncSchedule(context, updated)
                                                OpsTelemetryClient.track("reminder_opt_in", mapOf("enabled" to next))
                                                Toast.makeText(
                                                    context,
                                                    if (next) "已开启系统级间隔复习提醒（晚${updated.profile.reminderHour}:00）" else "已关闭系统复习提醒",
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 底部播放控制条
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(Color(0xF50F1522))
                .border(1.dp, Color(0xFF263248))
                .padding(horizontal = spec.horizontalPadding, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            val playLockedInWait = practiceMode == PracticeMode.WAIT
            Text(
                text = when {
                    playLockedInWait -> "⏸ 等你模式步进中"
                    isPlaying -> "⏸ 暂停伴奏"
                    else -> "▶ 播放伴奏"
                },
                color = if (playLockedInWait) Color(0xFFCBD5E1) else Color(0xFF042F2E),
                fontSize = 13.sp,
                fontWeight = FontWeight.ExtraBold,
                modifier = Modifier
                    .clip(RoundedCornerShape(99.dp))
                    .background(
                        when {
                            playLockedInWait -> Color(0xFF1E293B)
                            isPlaying -> Color(0xFFF59E0B)
                            else -> Color(0xFF10B981)
                        }
                    )
                    .clickable {
                        if (playLockedInWait) {
                            isPlaying = false
                            gameFeedback = "等你模式下请先开启麦克风按拍弹响目标和弦，或切回「慢速 60%」自由播放"
                        } else {
                            isPlaying = !isPlaying
                        }
                    }
                    .padding(horizontal = 16.dp, vertical = 9.dp)
            )

            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                listOf(0.5, 0.75, 1.0, 1.25).forEach { sp ->
                    val active = speed == sp
                    Text(
                        text = "${sp}x",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (active) Color.White else Color(0xFFCBD5E1),
                        modifier = Modifier
                            .clip(RoundedCornerShape(7.dp))
                            .background(if (active) Color(0xFF3B82F6) else Color(0xFF1C2536))
                            .clickable { speed = sp }
                            .padding(horizontal = 8.dp, vertical = 6.dp)
                    )
                }
            }
        }
    }
}

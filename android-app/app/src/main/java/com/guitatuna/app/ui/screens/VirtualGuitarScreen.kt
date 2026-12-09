package com.guitatuna.app.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.guitatuna.app.core.GuitarAudioEngine
import com.guitatuna.app.core.HighwayHitState
import com.guitatuna.app.core.InstrumentPreset
import com.guitatuna.app.core.NoteHighwayEngine
import com.guitatuna.app.core.OpsTelemetryClient
import com.guitatuna.app.core.PlayAlongHitGrade
import com.guitatuna.app.core.PlayAlongMode
import com.guitatuna.app.core.PlayAlongPattern
import com.guitatuna.app.core.PlayAlongSessionStats
import com.guitatuna.app.core.PlayAlongStep
import com.guitatuna.app.core.RecordedPluckEvent
import com.guitatuna.app.core.StrokeAction
import com.guitatuna.app.core.VirtualGuitarEngine
import com.guitatuna.app.core.VirtualGuitarLooperEngine
import com.guitatuna.app.core.VirtualGuitarTake
import com.guitatuna.app.core.VirtualGuitarTakeStore
import com.guitatuna.app.data.ChordVoicing
import com.guitatuna.app.data.SongItem
import com.guitatuna.app.data.TuningPreset
import com.guitatuna.app.ui.components.NoteHighwayView
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

private enum class GuitarPlayMode(val labelZh: String, val icon: String) {
    SOLO("自由指板", "🎵"),
    CHORD("和弦扫弦", "🖐️"),
    PLAY_ALONG("连续演奏", "🎶")
}

private data class FretWindow(val startFret: Int, val fretCount: Int, val label: String)

private data class ActiveTouchFlash(
    val stringIdx: Int,
    val fret: Int,
    val noteName: String,
    val atMs: Long
)

/**
 * 阶段 2 + 阶段 3 · 全屏拟真吉他演奏台（支持自由指板拨弦、和弦扫弦、高保真录音回放/WAV导出、连续演奏引导）
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VirtualGuitarScreen(
    tunings: List<TuningPreset>,
    chords: List<ChordVoicing>,
    songs: List<SongItem>,
    initialInstrument: InstrumentPreset,
    initialTuningId: String,
    initialCapo: Int,
    initialSong: SongItem? = null,
    audioEngine: GuitarAudioEngine,
    isLandscapePreferred: Boolean,
    onToggleOrientation: () -> Unit,
    onExit: () -> Unit,
    onOpenSongInPractice: (SongItem) -> Unit,
    onRecordVirtualPractice: (songId: String, songTitle: String, hitRatePercent: Int, bestCombo: Int, durationSec: Int) -> Unit = { _, _, _, _, _ -> }
) {
    val context = LocalContext.current
    val config = LocalConfiguration.current
    val density = LocalDensity.current.density
    val isLandscape = config.screenWidthDp >= config.screenHeightDp

    var instrument by remember(initialInstrument) { mutableStateOf(initialInstrument) }
    var tuningId by remember(initialTuningId) { mutableStateOf(initialTuningId) }
    var capo by remember(initialCapo) { mutableIntStateOf(initialCapo.coerceIn(0, 7)) }
    var playMode by remember(initialSong) {
        mutableStateOf(if (initialSong != null) GuitarPlayMode.PLAY_ALONG else GuitarPlayMode.CHORD)
    }

    val currentTuning = remember(tunings, tuningId, instrument) {
        tunings.find { it.id == tuningId && it.instrument == instrument.instrumentKey }
            ?: tunings.find { it.id == instrument.defaultTuningId }
            ?: tunings.firstOrNull { it.instrument == instrument.instrumentKey }
            ?: tunings.firstOrNull()
    }
    val stringsLowToHigh = currentTuning?.strings.orEmpty()
    val stringCount = stringsLowToHigh.size.coerceAtLeast(1)

    // Sync audio engine timbre on enter & instrument change
    LaunchedEffect(instrument) {
        if (instrument.timbreMode > 0) {
            audioEngine.setGuitarTimbreMode(instrument.timbreMode)
        }
    }

    // Fret window for Solo mode (wider 5-fret windows for comfortable finger targets)
    var fretWindowIdx by remember { mutableIntStateOf(0) }
    val fretWindow = remember(fretWindowIdx, isLandscape, config.screenWidthDp) {
        if (isLandscape && config.screenWidthDp >= 780 && fretWindowIdx == 0) {
            FretWindow(0, 8, "0–8品")
        } else {
            when (fretWindowIdx % 3) {
                0 -> FretWindow(0, 5, "1–5品")
                1 -> FretWindow(4, 5, "5–9品")
                else -> FretWindow(7, 5, "8–12品")
            }
        }
    }

    // Chord mode state
    var selectedKey by remember { mutableStateOf("C") }
    var activeChordSymbol by remember { mutableStateOf("C") }
    var autoStrumOnChordTap by remember { mutableStateOf(true) }
    val keyChords = remember(selectedKey, instrument) {
        VirtualGuitarEngine.chordBankForKey(selectedKey, instrument.instrumentKey)
    }

    // Stage 3 Continuous Play-Along state
    var selectedSong by remember(initialSong) { mutableStateOf(initialSong) }
    var selectedProgressionIdx by remember { mutableIntStateOf(0) }
    var selectedPattern by remember(instrument) {
        mutableStateOf(
            if (instrument == InstrumentPreset.UKULELE) {
                VirtualGuitarEngine.ALL_PATTERNS.first { it.id == "uku_island" }
            } else {
                VirtualGuitarEngine.ALL_PATTERNS.first()
            }
        )
    }
    var playAlongMode by remember { mutableStateOf(PlayAlongMode.WAIT_STEP) }
    var playAlongBpm by remember { mutableIntStateOf(initialSong?.bpm?.coerceIn(50, 140) ?: 78) }
    var playAlongRunning by remember { mutableStateOf(false) }
    var playAlongAutoDemo by remember { mutableStateOf(false) }
    var playAlongStats by remember { mutableStateOf(PlayAlongSessionStats()) }
    var lastHitFeedback by remember { mutableStateOf("") }
    var stepHitThisBeat by remember { mutableStateOf(false) }
    var playAlongStartedAtMs by remember { mutableLongStateOf(0L) }
    var playAlongLoggedUpToHits by remember { mutableIntStateOf(0) }
    val playAlongHitStates = remember { mutableStateMapOf<Int, HighwayHitState>() }

    val activeProgression = remember(selectedSong, selectedProgressionIdx) {
        val song = selectedSong
        if (song != null) {
            VirtualGuitarEngine.extractChordProgressionFromSong(song)
        } else {
            VirtualGuitarEngine.BUILTIN_PROGRESSIONS[selectedProgressionIdx.coerceIn(
                0,
                VirtualGuitarEngine.BUILTIN_PROGRESSIONS.lastIndex
            )].second
        }
    }

    val playAlongSteps: List<PlayAlongStep> = remember(
        activeProgression,
        selectedPattern,
        currentTuning,
        chords,
        instrument
    ) {
        val t = currentTuning ?: return@remember emptyList()
        VirtualGuitarEngine.buildPlayAlongSteps(
            chordProgression = activeProgression,
            pattern = selectedPattern,
            tuning = t,
            catalogChords = chords,
            instrumentKey = instrument.instrumentKey
        )
    }

    val activePlayAlongStep: PlayAlongStep? = if (playMode == GuitarPlayMode.PLAY_ALONG && playAlongSteps.isNotEmpty()) {
        playAlongSteps[playAlongStats.currentStepIndex.coerceIn(0, playAlongSteps.lastIndex)]
    } else null

    val playAlongHighwayBlocks = remember(playAlongSteps, selectedPattern) {
        NoteHighwayEngine.buildPlayAlongHighway(playAlongSteps, selectedPattern)
    }
    val playAlongBeatPerStep = selectedPattern.beatsPerBar.toDouble() / selectedPattern.stepsPerBar.coerceAtLeast(1)
    val playAlongCurrentBeat = playAlongStats.currentStepIndex * playAlongBeatPerStep

    // Effective chord frets on fretboard
    val effectiveChordSymbol = activePlayAlongStep?.chordSymbol ?: activeChordSymbol
    val activeChordFretsLowToHigh = remember(effectiveChordSymbol, instrument, stringCount, chords, activePlayAlongStep) {
        activePlayAlongStep?.chordFretsLowToHigh
            ?: VirtualGuitarEngine.resolveChordFrets(effectiveChordSymbol, instrument.instrumentKey, stringCount, chords)
    }

    // Metronome
    var metroRunning by remember { mutableStateOf(false) }
    var metroBpm by remember { mutableIntStateOf(90) }
    var metroBeat by remember { mutableIntStateOf(1) }

    // Recording & Take library
    var isRecordingVirtual by remember { mutableStateOf(false) }
    var recStartMs by remember { mutableLongStateOf(0L) }
    val recEvents = remember { mutableStateListOf<RecordedPluckEvent>() }
    var recElapsedSec by remember { mutableIntStateOf(0) }
    var savedTakes by remember { mutableStateOf(VirtualGuitarTakeStore.loadTakes(context)) }
    var selectedTake by remember { mutableStateOf(savedTakes.firstOrNull()) }
    var isPlayingTake by remember { mutableStateOf(false) }
    var playbackSpeed by remember { mutableFloatStateOf(1.0f) }

    // Mic recording state (optional external recording in Take Library)
    var isRecordingMic by remember { mutableStateOf(false) }
    var micLevel by remember { mutableFloatStateOf(0f) }
    var hasMicTake by remember { mutableStateOf(audioEngine.hasRecordedTake()) }

    // 4-Bar Looper Overdub state
    var looperMode by remember { mutableIntStateOf(0) } // 0=idle, 1=recording 4-bar loop, 2=loop playing + overdub
    var looperStartMs by remember { mutableLongStateOf(0L) }
    val looperEvents = remember { mutableStateListOf<RecordedPluckEvent>() }
    val looperPendingOverdub = remember { mutableStateListOf<RecordedPluckEvent>() }
    var looperLoopDurationMs by remember { mutableLongStateOf(VirtualGuitarLooperEngine.loopDurationMs(90, 4, 4)) }

    // Modals & Playability V2 flags
    var showInstrumentDialog by remember { mutableStateOf(false) }
    var showTuningDialog by remember { mutableStateOf(false) }
    var showTakeLibrary by remember { mutableStateOf(false) }
    var showSongPicker by remember { mutableStateOf(false) }
    var showPatternPicker by remember { mutableStateOf(false) }
    var showToolsDialog by remember { mutableStateOf(false) }
    var easyLanesEnabled by remember { mutableStateOf(true) }
    var hideRotateBanner by remember { mutableStateOf(false) }
    var lastWaitStepHitMs by remember { mutableLongStateOf(0L) }

    // Visual string animation & touch state
    val stringPluckTimes = remember { mutableStateMapOf<Int, Long>() }
    val heldSoloFrets = remember { mutableStateMapOf<Int, Int>() }
    val playbackGlowFrets = remember { mutableStateMapOf<Int, Int>() }
    var lastTouchFlash by remember { mutableStateOf<ActiveTouchFlash?>(null) }
    var animNowMs by remember { mutableLongStateOf(0L) }

    val micPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            isRecordingMic = audioEngine.startFxPracticeRecorder { lvl -> micLevel = lvl }
        } else {
            Toast.makeText(context, "未授麦克风权限，可使用虚拟吉他无噪内录", Toast.LENGTH_SHORT).show()
        }
    }

    // String vibration 60fps loop ONLY when strings are ringing
    val latestPluckMs = stringPluckTimes.values.maxOrNull() ?: 0L
    LaunchedEffect(latestPluckMs) {
        if (latestPluckMs <= 0L) return@LaunchedEffect
        while (true) {
            val now = System.currentTimeMillis()
            animNowMs = now
            val age = now - (stringPluckTimes.values.maxOrNull() ?: 0L)
            if (age > 1250L) break
            delay(16L)
        }
    }

    // Recording elapsed timer
    LaunchedEffect(isRecordingVirtual) {
        if (!isRecordingVirtual) {
            recElapsedSec = 0
            return@LaunchedEffect
        }
        while (isRecordingVirtual) {
            recElapsedSec = ((System.currentTimeMillis() - recStartMs) / 1000L).toInt().coerceAtLeast(0)
            delay(250L)
        }
    }

    // Metronome sync
    LaunchedEffect(metroRunning, metroBpm) {
        if (metroRunning) {
            audioEngine.startMetronome(metroBpm, 4) { beat -> metroBeat = beat }
        } else {
            audioEngine.stopMetronome()
            metroBeat = 1
        }
    }

    // Cleanup on leave
    DisposableEffect(Unit) {
        onDispose {
            if (playAlongStats.totalHits >= 4 && playAlongStats.totalHits > playAlongLoggedUpToHits) {
                val durSec = ((System.currentTimeMillis() - playAlongStartedAtMs) / 1000L).toInt().coerceAtLeast(15)
                onRecordVirtualPractice(
                    selectedSong?.id ?: "vg_prog_$selectedProgressionIdx",
                    selectedSong?.title ?: "和弦连弹练习",
                    playAlongStats.hitRatePercent,
                    playAlongStats.bestCombo,
                    durSec
                )
            }
            looperMode = 0
            playAlongRunning = false
            isPlayingTake = false
            audioEngine.stopMetronome()
            if (isRecordingMic) audioEngine.stopMicrophoneStream()
            audioEngine.allNotesOff()
        }
    }

    // 4-Bar Looper playback + overdub cycle
    LaunchedEffect(looperMode, looperLoopDurationMs) {
        if (looperMode == 1) {
            delay(looperLoopDurationMs)
            if (looperMode == 1) {
                if (looperEvents.isEmpty()) {
                    looperMode = 0
                } else {
                    looperMode = 2
                }
            }
        } else if (looperMode == 2) {
            while (looperMode == 2) {
                val cycleStart = System.currentTimeMillis()
                val snapshot = looperEvents.sortedBy { it.offsetMs }
                var prevOffset = 0L
                for (ev in snapshot) {
                    if (looperMode != 2) break
                    val waitMs = (ev.offsetMs - prevOffset).coerceAtLeast(0L)
                    if (waitMs > 0L) delay(waitMs)
                    prevOffset = ev.offsetMs
                    audioEngine.pluckString(
                        stringNum = ev.stringNum,
                        midi = ev.midi,
                        durationSec = 1.55,
                        gain = ev.gain * 0.86,
                        warmth = ev.warmth,
                        isBass = ev.isBass
                    )
                    val now = System.currentTimeMillis()
                    stringPluckTimes[ev.stringNum] = now
                    animNowMs = now
                }
                val spent = System.currentTimeMillis() - cycleStart
                val rem = (looperLoopDurationMs - spent).coerceAtLeast(20L)
                delay(rem)
                if (looperPendingOverdub.isNotEmpty()) {
                    val merged = VirtualGuitarLooperEngine.mergeOverdub(
                        looperEvents.toList(),
                        looperPendingOverdub.toList(),
                        looperLoopDurationMs
                    )
                    looperEvents.clear()
                    looperEvents.addAll(merged)
                    looperPendingOverdub.clear()
                }
            }
        }
    }

    fun pluckPhysicalString(
        stringIdx: Int,
        fretOverride: Int? = null,
        gain: Double = 0.44,
        bridgeNormX: Float = 0.45f,
        isFromPlayAlongDemo: Boolean = false
    ) {
        if (stringIdx !in stringsLowToHigh.indices) return
        val st = stringsLowToHigh[stringIdx]
        val resolvedFret = when {
            fretOverride != null -> fretOverride
            playMode == GuitarPlayMode.SOLO -> heldSoloFrets[stringIdx] ?: 0
            else -> activeChordFretsLowToHigh.getOrNull(stringIdx) ?: 0
        }
        if (resolvedFret < 0) return // muted string in chord voicing

        val midi = VirtualGuitarEngine.midiForStringFret(st.midi, resolvedFret, capo)
        val baseWarmth = VirtualGuitarEngine.warmthForPluckPosition(
            normBridgeRatio = bridgeNormX,
            isNylon = instrument == InstrumentPreset.NYLON_GUITAR || instrument == InstrumentPreset.UKULELE,
            isBass = instrument.isBass
        )
        val warmth = when (instrument) {
            InstrumentPreset.ELECTRIC_CLEAN -> (baseWarmth * 0.72).coerceIn(0.08, 0.25)
            InstrumentPreset.ELECTRIC_DRIVE -> (baseWarmth * 0.56).coerceIn(0.08, 0.20)
            else -> baseWarmth
        }
        val effectiveGain = when (instrument) {
            InstrumentPreset.ELECTRIC_DRIVE -> (gain * 1.18).coerceIn(0.10, 0.90)
            InstrumentPreset.ELECTRIC_CLEAN -> (gain * 1.05).coerceIn(0.10, 0.85)
            else -> gain
        }
        val durationSec = if (instrument == InstrumentPreset.ELECTRIC_CLEAN || instrument == InstrumentPreset.ELECTRIC_DRIVE) 2.05 else 2.10
        audioEngine.pluckString(
            stringNum = st.stringNum,
            midi = midi,
            durationSec = durationSec,
            gain = effectiveGain,
            warmth = warmth,
            isBass = instrument.isBass
        )
        OpsTelemetryClient.trackFirstSoundIfNeeded("virtual_guitar_pluck")
        if (instrument == InstrumentPreset.ELECTRIC_DRIVE && st.stringNum >= 4) {
            // 电吉他过载泛音功率和弦五度叠加
            audioEngine.pluckLeadMidi((midi + 7).coerceIn(24, 96), 1.15, effectiveGain * 0.34)
        }
        val now = System.currentTimeMillis()
        stringPluckTimes[st.stringNum] = now
        animNowMs = now
        lastTouchFlash = ActiveTouchFlash(
            stringIdx = stringIdx,
            fret = resolvedFret,
            noteName = "${VirtualGuitarEngine.midiToNoteName(midi)} (${st.stringNum}弦${if (resolvedFret > 0) "${resolvedFret}品" else "空"})",
            atMs = now
        )

        if (isRecordingVirtual) {
            recEvents.add(
                RecordedPluckEvent(
                    offsetMs = (now - recStartMs).coerceAtLeast(0L),
                    stringNum = st.stringNum,
                    fret = resolvedFret,
                    midi = midi,
                    gain = effectiveGain,
                    warmth = warmth,
                    isBass = instrument.isBass,
                    chordSymbol = if (playMode != GuitarPlayMode.SOLO) effectiveChordSymbol else null
                )
            )
        }

        if (looperMode == 1 || looperMode == 2) {
            val looperEv = RecordedPluckEvent(
                offsetMs = VirtualGuitarLooperEngine.normalizeEventOffsetForLoop(now - looperStartMs, looperLoopDurationMs),
                stringNum = st.stringNum,
                fret = resolvedFret,
                midi = midi,
                gain = effectiveGain,
                warmth = warmth,
                isBass = instrument.isBass,
                chordSymbol = if (playMode != GuitarPlayMode.SOLO) effectiveChordSymbol else null
            )
            if (looperMode == 1) looperEvents.add(looperEv) else looperPendingOverdub.add(looperEv)
        }

        if (!isFromPlayAlongDemo && playMode == GuitarPlayMode.PLAY_ALONG && playAlongRunning && playAlongSteps.isNotEmpty()) {
            if (playAlongMode == PlayAlongMode.WAIT_STEP) {
                val curStep = activePlayAlongStep
                if (curStep != null && (curStep.action == StrokeAction.STRUM_DOWN || curStep.action == StrokeAction.STRUM_UP)) {
                    return
                }
                if (now - lastWaitStepHitMs < 180L) return
                val curIdx = playAlongStats.currentStepIndex.coerceIn(0, playAlongSteps.lastIndex)
                val (nextStats, grade, hit) = VirtualGuitarEngine.advanceWaitStepWithGrade(
                    stats = playAlongStats,
                    steps = playAlongSteps,
                    playedStringNum = st.stringNum
                )
                playAlongStats = nextStats
                if (hit) {
                    lastWaitStepHitMs = now
                    playAlongHitStates[curIdx] = if (grade == PlayAlongHitGrade.PERFECT) {
                        HighwayHitState.HIT_PERFECT
                    } else {
                        HighwayHitState.HIT_EARLY
                    }
                }
                lastHitFeedback = when (grade) {
                    PlayAlongHitGrade.PERFECT -> "✓ 完美命中!"
                    PlayAlongHitGrade.GOOD -> "✓ 轻微擦弦 · 算过!"
                    PlayAlongHitGrade.MISS -> "目标 ${activePlayAlongStep?.label ?: ""}"
                }
            } else {
                val cur = activePlayAlongStep
                if (cur != null && !stepHitThisBeat) {
                    val grade = VirtualGuitarEngine.evaluateUserActionWithTolerance(cur, playedStringNum = st.stringNum)
                    if (grade != PlayAlongHitGrade.MISS) {
                        stepHitThisBeat = true
                        playAlongHitStates[cur.globalIndex] = if (grade == PlayAlongHitGrade.PERFECT) {
                            HighwayHitState.HIT_PERFECT
                        } else {
                            HighwayHitState.HIT_EARLY
                        }
                        val nextCombo = playAlongStats.combo + 1
                        playAlongStats = playAlongStats.copy(
                            totalHits = playAlongStats.totalHits + 1,
                            combo = nextCombo,
                            bestCombo = maxOf(playAlongStats.bestCombo, nextCombo)
                        )
                        lastHitFeedback = if (grade == PlayAlongHitGrade.PERFECT) {
                            "✓ 完美命中! Combo x$nextCombo"
                        } else {
                            "✓ 轻微擦弦 · 算过! Combo x$nextCombo"
                        }
                    }
                }
            }
        }
    }

    fun triggerPitchBend(stringIdx: Int, fret: Int, semitones: Double) {
        if (stringIdx !in stringsLowToHigh.indices) return
        val st = stringsLowToHigh[stringIdx]
        val baseMidi = VirtualGuitarEngine.midiForStringFret(st.midi, fret, capo)
        val bentHz = 440.0 * Math.pow(2.0, ((baseMidi + semitones) - 69.0) / 12.0)
        audioEngine.pluckFrequency(bentHz, 1.35, 0.42, 0.992)
        val now = System.currentTimeMillis()
        stringPluckTimes[st.stringNum] = now
        animNowMs = now
        lastTouchFlash = ActiveTouchFlash(
            stringIdx = stringIdx,
            fret = fret,
            noteName = "↗ 推弦 +${((semitones * 10.0).roundToInt() / 10.0)}st",
            atMs = now
        )
    }

    fun triggerSlapChuck() {
        audioEngine.playDrumHit("rim")
        val lowSt = stringsLowToHigh.firstOrNull()
        if (lowSt != null) {
            audioEngine.pluckString(
                stringNum = lowSt.stringNum,
                midi = lowSt.midi + capo,
                durationSec = 0.09,
                gain = 0.24,
                warmth = 0.48,
                isBass = instrument.isBass
            )
            val now = System.currentTimeMillis()
            stringPluckTimes[lowSt.stringNum] = now
            animNowMs = now
            lastTouchFlash = ActiveTouchFlash(0, 0, "🤜 拍弦切音", now)
        }
    }

    fun triggerFullChordStrum(upstroke: Boolean, gain: Double = 0.40, isFromPlayAlongDemo: Boolean = false) {
        val midisToStrum = mutableListOf<Int>()
        val indices = if (upstroke) stringsLowToHigh.indices.reversed() else stringsLowToHigh.indices
        val now = System.currentTimeMillis()
        for (idx in indices) {
            val fret = activeChordFretsLowToHigh.getOrNull(idx) ?: 0
            if (fret < 0) continue
            val st = stringsLowToHigh[idx]
            val midi = VirtualGuitarEngine.midiForStringFret(st.midi, fret, capo)
            midisToStrum.add(midi)
            stringPluckTimes[st.stringNum] = now
        }
        animNowMs = now
        if (midisToStrum.isEmpty()) return

        if (instrument.isBass) {
            val firstIdx = indices.firstOrNull { (activeChordFretsLowToHigh.getOrNull(it) ?: -1) >= 0 } ?: 0
            pluckPhysicalString(firstIdx, gain = gain, bridgeNormX = 0.45f, isFromPlayAlongDemo = true)
        } else {
            audioEngine.strumMidiNotes(midisToStrum, gain = gain, upstroke = upstroke)
        }
        lastTouchFlash = ActiveTouchFlash(
            stringIdx = 0,
            fret = 0,
            noteName = "$effectiveChordSymbol ${if (upstroke) "↑上挑" else "↓下扫"}",
            atMs = now
        )

        if (isRecordingVirtual) {
            val baseOffset = (now - recStartMs).coerceAtLeast(0L)
            var stepDelay = 0L
            for (idx in indices) {
                val fret = activeChordFretsLowToHigh.getOrNull(idx) ?: 0
                if (fret < 0) continue
                val st = stringsLowToHigh[idx]
                val midi = VirtualGuitarEngine.midiForStringFret(st.midi, fret, capo)
                recEvents.add(
                    RecordedPluckEvent(
                        offsetMs = baseOffset + stepDelay,
                        stringNum = st.stringNum,
                        fret = fret,
                        midi = midi,
                        gain = gain,
                        warmth = if (upstroke) 0.20 else 0.25,
                        isBass = instrument.isBass,
                        chordSymbol = effectiveChordSymbol
                    )
                )
                stepDelay += if (upstroke) 10L else 14L
            }
        }

        if (!isFromPlayAlongDemo && playMode == GuitarPlayMode.PLAY_ALONG && playAlongRunning && playAlongSteps.isNotEmpty()) {
            if (playAlongMode == PlayAlongMode.WAIT_STEP) {
                if (now - lastWaitStepHitMs < 180L) return
                val curIdx = playAlongStats.currentStepIndex.coerceIn(0, playAlongSteps.lastIndex)
                val (nextStats, grade, hit) = VirtualGuitarEngine.advanceWaitStepWithGrade(
                    stats = playAlongStats,
                    steps = playAlongSteps,
                    playedStrumDown = !upstroke,
                    playedStrumUp = upstroke
                )
                playAlongStats = nextStats
                if (hit) {
                    lastWaitStepHitMs = now
                    playAlongHitStates[curIdx] = if (grade == PlayAlongHitGrade.PERFECT) {
                        HighwayHitState.HIT_PERFECT
                    } else {
                        HighwayHitState.HIT_EARLY
                    }
                }
                lastHitFeedback = when (grade) {
                    PlayAlongHitGrade.PERFECT -> "✓ 完美命中!"
                    PlayAlongHitGrade.GOOD -> "✓ 轻微擦弦 · 算过!"
                    PlayAlongHitGrade.MISS -> "目标 ${activePlayAlongStep?.label ?: ""}"
                }
            } else {
                val cur = activePlayAlongStep
                if (cur != null && !stepHitThisBeat) {
                    val grade = VirtualGuitarEngine.evaluateUserActionWithTolerance(
                        cur,
                        playedStrumDown = !upstroke,
                        playedStrumUp = upstroke
                    )
                    if (grade != PlayAlongHitGrade.MISS) {
                        stepHitThisBeat = true
                        playAlongHitStates[cur.globalIndex] = if (grade == PlayAlongHitGrade.PERFECT) {
                            HighwayHitState.HIT_PERFECT
                        } else {
                            HighwayHitState.HIT_EARLY
                        }
                        val nextCombo = playAlongStats.combo + 1
                        playAlongStats = playAlongStats.copy(
                            totalHits = playAlongStats.totalHits + 1,
                            combo = nextCombo,
                            bestCombo = maxOf(playAlongStats.bestCombo, nextCombo)
                        )
                        lastHitFeedback = if (grade == PlayAlongHitGrade.PERFECT) {
                            "✓ 完美命中! Combo x$nextCombo"
                        } else {
                            "✓ 轻微擦弦 · 算过! Combo x$nextCombo"
                        }
                    }
                }
            }
        }
    }

    // Virtual Take Playback coroutine
    LaunchedEffect(isPlayingTake, selectedTake, playbackSpeed) {
        if (!isPlayingTake) {
            playbackGlowFrets.clear()
            return@LaunchedEffect
        }
        val take = selectedTake ?: run {
            isPlayingTake = false
            return@LaunchedEffect
        }
        val ordered = take.events.sortedBy { it.offsetMs }
        var prevOffset = 0L
        for (ev in ordered) {
            if (!isPlayingTake) break
            val waitMs = ((ev.offsetMs - prevOffset).coerceAtLeast(0L) / playbackSpeed).toLong()
            if (waitMs > 0L) delay(waitMs)
            prevOffset = ev.offsetMs
            audioEngine.pluckString(
                stringNum = ev.stringNum,
                midi = ev.midi,
                durationSec = 1.6,
                gain = ev.gain,
                warmth = ev.warmth,
                isBass = ev.isBass
            )
            val now = System.currentTimeMillis()
            stringPluckTimes[ev.stringNum] = now
            animNowMs = now
            val idx = stringsLowToHigh.indexOfFirst { it.stringNum == ev.stringNum }
            if (idx >= 0) playbackGlowFrets[idx] = ev.fret
        }
        delay(500L)
        playbackGlowFrets.clear()
        isPlayingTake = false
    }

    // Stage 3 Tempo-Flow Play-Along clock
    LaunchedEffect(playAlongRunning, playAlongMode, playAlongBpm, playAlongAutoDemo, selectedPattern, playAlongSteps) {
        if (!playAlongRunning || playMode != GuitarPlayMode.PLAY_ALONG || playAlongMode != PlayAlongMode.TEMPO_FLOW) {
            return@LaunchedEffect
        }
        if (playAlongSteps.isEmpty()) return@LaunchedEffect
        val stepMs = ((60_000.0 / playAlongBpm.coerceIn(45, 160)) *
            (selectedPattern.beatsPerBar.toDouble() / selectedPattern.stepsPerBar.coerceAtLeast(1))).toLong().coerceAtLeast(140L)

        while (playAlongRunning) {
            val idx = playAlongStats.currentStepIndex.coerceIn(0, playAlongSteps.lastIndex)
            val step = playAlongSteps[idx]
            stepHitThisBeat = false

            if (step.action != StrokeAction.REST && playAlongAutoDemo) {
                when (step.action) {
                    StrokeAction.PLUCK -> {
                        val sIdx = stringsLowToHigh.indexOfFirst { it.stringNum == step.targetStringNum }
                        if (sIdx >= 0) pluckPhysicalString(sIdx, gain = 0.45, bridgeNormX = 0.48f, isFromPlayAlongDemo = true)
                    }
                    StrokeAction.STRUM_DOWN -> triggerFullChordStrum(upstroke = false, gain = 0.36, isFromPlayAlongDemo = true)
                    StrokeAction.STRUM_UP -> triggerFullChordStrum(upstroke = true, gain = 0.30, isFromPlayAlongDemo = true)
                    StrokeAction.REST -> {}
                }
            } else if (step.stepInBar % 2 == 0) {
                // Subtle downbeat/beat tick when auto-demo is off
                audioEngine.playDrumHit(if (step.stepInBar == 0) "accent" else "click")
            }

            delay(stepMs)
            if (!playAlongRunning) break

            val wasActionable = step.action != StrokeAction.REST
            val missed = wasActionable && !playAlongAutoDemo && !stepHitThisBeat
            val nextIdx = (idx + 1) % playAlongSteps.size
            val loopInc = if (idx + 1 >= playAlongSteps.size) 1 else 0
            playAlongStats = playAlongStats.copy(
                currentStepIndex = nextIdx,
                totalAttempts = playAlongStats.totalAttempts + if (wasActionable && !playAlongAutoDemo) 1 else 0,
                combo = if (missed) 0 else playAlongStats.combo,
                completedLoops = playAlongStats.completedLoops + loopInc
            )
            if (missed) {
                lastHitFeedback = "错过 ${step.label}，稳住节拍继续！"
            }
        }
    }

    fun startOrStopVirtualRecording() {
        if (isRecordingVirtual) {
            isRecordingVirtual = false
            val durationMs = (System.currentTimeMillis() - recStartMs).coerceAtLeast(600L)
            if (recEvents.isEmpty()) {
                Toast.makeText(context, "未检测到拨弦音符，未保存空录音", Toast.LENGTH_SHORT).show()
                return
            }
            val now = System.currentTimeMillis()
            val labelTime = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(now))
            val take = VirtualGuitarTake(
                id = "vg_$now",
                name = "${instrument.labelZh} · $labelTime",
                createdAtMs = now,
                instrumentId = instrument.id,
                tuningId = currentTuning?.id ?: tuningId,
                capo = capo,
                timbreMode = instrument.timbreMode,
                durationMs = durationMs,
                events = recEvents.toList()
            )
            savedTakes = VirtualGuitarTakeStore.saveTake(context, take)
            selectedTake = take
            OpsTelemetryClient.track(
                "virtual_guitar_take_saved",
                mapOf("instrument_id" to instrument.id, "events" to take.events.size, "duration_ms" to durationMs)
            )
            OpsTelemetryClient.trackFirstMeaningfulActionIfNeeded(
                actionType = "virtual_guitar_take_saved",
                extra = mapOf("instrument_id" to instrument.id, "events" to take.events.size)
            )
            Toast.makeText(context, "已保存录音 (${take.events.size} 音)", Toast.LENGTH_SHORT).show()
        } else {
            isPlayingTake = false
            recEvents.clear()
            recStartMs = System.currentTimeMillis()
            isRecordingVirtual = true
        }
    }

    // Keep live state references for gesture loop (avoid stale closures across chord/capo/recording changes)
    val liveStrings by rememberUpdatedState(stringsLowToHigh)
    val liveFretWin by rememberUpdatedState(fretWindow)
    val livePlayMode by rememberUpdatedState(playMode)
    val targetPlayAlongStringIdx = if (playAlongRunning && activePlayAlongStep?.action == StrokeAction.PLUCK) {
        stringsLowToHigh.indexOfFirst { it.stringNum == activePlayAlongStep.targetStringNum }.takeIf { it >= 0 }
    } else null
    val livePlayAlongActive by rememberUpdatedState(playMode == GuitarPlayMode.PLAY_ALONG && playAlongRunning)
    val liveTargetPlayAlongStringIdx by rememberUpdatedState(targetPlayAlongStringIdx)
    val livePluck by rememberUpdatedState { strIdx: Int, fretOverride: Int?, gain: Double, bridgeRatio: Float ->
        pluckPhysicalString(strIdx, fretOverride, gain, bridgeRatio)
    }
    val liveStrumEnd by rememberUpdatedState { upstroke: Boolean ->
        if (playMode == GuitarPlayMode.PLAY_ALONG &&
            playAlongRunning &&
            playAlongMode == PlayAlongMode.WAIT_STEP
        ) {
            val now = System.currentTimeMillis()
            if (now - lastWaitStepHitMs >= 180L) {
                val curIdx = playAlongStats.currentStepIndex.coerceIn(0, playAlongSteps.lastIndex.coerceAtLeast(0))
                val curStep = playAlongSteps.getOrNull(curIdx)
                if (curStep != null && (curStep.action == StrokeAction.STRUM_DOWN || curStep.action == StrokeAction.STRUM_UP)) {
                    val (nextStats, grade, hit) = VirtualGuitarEngine.advanceWaitStepWithGrade(
                        stats = playAlongStats,
                        steps = playAlongSteps,
                        playedStrumDown = !upstroke,
                        playedStrumUp = upstroke
                    )
                    playAlongStats = nextStats
                    if (hit) {
                        lastWaitStepHitMs = now
                        playAlongHitStates[curIdx] = if (grade == PlayAlongHitGrade.PERFECT) {
                            HighwayHitState.HIT_PERFECT
                        } else {
                            HighwayHitState.HIT_EARLY
                        }
                    }
                    lastHitFeedback = when (grade) {
                        PlayAlongHitGrade.PERFECT -> "✓ 完美命中!"
                        PlayAlongHitGrade.GOOD -> "✓ 轻微擦弦 · 算过!"
                        PlayAlongHitGrade.MISS -> "目标 ${curStep.label}"
                    }
                }
            }
        }
    }
    val livePitchBend by rememberUpdatedState { strIdx: Int, fret: Int, semitones: Double ->
        triggerPitchBend(strIdx, fret, semitones)
    }

    fun togglePlayAlong() {
        if (playAlongRunning) {
            playAlongRunning = false
            if (playAlongStats.totalHits >= 4 && playAlongStats.totalHits > playAlongLoggedUpToHits) {
                val durSec = ((System.currentTimeMillis() - playAlongStartedAtMs) / 1000L).toInt().coerceAtLeast(15)
                playAlongLoggedUpToHits = playAlongStats.totalHits
                onRecordVirtualPractice(
                    selectedSong?.id ?: "vg_prog_$selectedProgressionIdx",
                    selectedSong?.title ?: "和弦连弹练习",
                    playAlongStats.hitRatePercent,
                    playAlongStats.bestCombo,
                    durSec
                )
            }
        } else {
            playAlongRunning = true
            playAlongStartedAtMs = System.currentTimeMillis()
            playAlongLoggedUpToHits = 0
            lastWaitStepHitMs = 0L
            playAlongHitStates.clear()
            playAlongStats = PlayAlongSessionStats()
            lastHitFeedback = "跟着滚动轨道与发光弦连续拨响吧！"
        }
    }

    fun cycleLooperMode() {
        when (looperMode) {
            0 -> {
                looperEvents.clear()
                looperPendingOverdub.clear()
                looperLoopDurationMs = VirtualGuitarLooperEngine.loopDurationMs(metroBpm, 4, 4)
                looperStartMs = System.currentTimeMillis()
                looperMode = 1
                if (!metroRunning) metroRunning = true
                Toast.makeText(context, "开始 4 小节 Looper 录循环（${metroBpm} BPM）", Toast.LENGTH_SHORT).show()
            }
            1 -> {
                looperMode = if (looperEvents.isNotEmpty()) 2 else 0
            }
            else -> {
                looperMode = 0
                looperEvents.clear()
                looperPendingOverdub.clear()
                Toast.makeText(context, "已清空 Looper 循环", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val hasActiveTool = isRecordingVirtual || looperMode != 0 || metroRunning

    // Root full-screen container
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF070A11))
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // 1. 精简宽敞的顶部控制条 (HUD, 44-48dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 46.dp)
                .background(Color(0xFF0F1522))
                .border(0.5.dp, Color(0xFF1F2B3E))
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            HudChip(
                text = "← 返回",
                bg = Color(0xFF1E293B),
                fg = Color(0xFFE2E8F0),
                horizontalPadding = 12.dp,
                verticalPadding = 9.dp,
                onClick = onExit
            )

            HudChip(
                text = "${instrument.icon} ${instrument.labelZh}${if (capo > 0) "·C$capo" else ""} ▾",
                bg = Color(0x2810B981),
                fg = Color(0xFF34D399),
                border = Color(0xFF10B981),
                horizontalPadding = 11.dp,
                verticalPadding = 9.dp,
                onClick = { showInstrumentDialog = true }
            )

            // 紧凑 3 模式切换 (自由 / 和弦 / 跟弹)
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFF172033))
                    .border(1.dp, Color(0xFF25324B), RoundedCornerShape(10.dp))
                    .padding(2.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                GuitarPlayMode.entries.forEach { m ->
                    val sel = playMode == m
                    val shortLabel = when (m) {
                        GuitarPlayMode.SOLO -> "自由"
                        GuitarPlayMode.CHORD -> "和弦"
                        GuitarPlayMode.PLAY_ALONG -> "跟弹"
                    }
                    Text(
                        text = shortLabel,
                        color = if (sel) Color(0xFF042F2E) else Color(0xFFCBD5E1),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (sel) Color(0xFF10B981) else Color.Transparent)
                            .clickable {
                                playMode = m
                                if (m != GuitarPlayMode.PLAY_ALONG) {
                                    playAlongRunning = false
                                }
                            }
                            .padding(horizontal = 12.dp, vertical = 9.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.weight(1f, fill = false))

            val toolsBadge = when {
                isRecordingVirtual -> " · 录${recElapsedSec}s"
                looperMode == 1 -> " · 录循环"
                looperMode == 2 -> " · 循环中"
                metroRunning -> " · ${metroBpm}BPM"
                else -> ""
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (hasActiveTool) Color(0x28F59E0B) else Color(0xFF172033))
                    .border(
                        1.dp,
                        if (isRecordingVirtual) Color(0xFFEF4444)
                        else if (hasActiveTool) Color(0xFFF59E0B)
                        else Color(0xFF2B3B58),
                        RoundedCornerShape(8.dp)
                    )
                    .clickable { showToolsDialog = true }
                    .padding(horizontal = 12.dp, vertical = 9.dp)
            ) {
                if (hasActiveTool) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(if (isRecordingVirtual) Color(0xFFEF4444) else Color(0xFF34D399))
                    )
                }
                Text(
                    text = "⋮ 工具$toolsBadge",
                    color = if (hasActiveTool) Color(0xFFFDE68A) else Color(0xFFE2E8F0),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }
        }

        // 2. 阶段 3 · 连续演奏引导控制条（未开始：完整配置条；进行中：极简专注条）
        if (playMode == GuitarPlayMode.PLAY_ALONG) {
            if (playAlongRunning) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF0C1524))
                        .border(0.5.dp, Color(0xFF1E3A5F))
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    HudChip(
                        text = "⏹ 停止",
                        bg = Color(0xFFDC2626),
                        fg = Color.White,
                        horizontalPadding = 11.dp,
                        verticalPadding = 7.dp,
                        onClick = { togglePlayAlong() }
                    )

                    val curCh = activePlayAlongStep?.chordSymbol ?: effectiveChordSymbol
                    val nextCh = activePlayAlongStep?.nextBarChord
                    Text(
                        text = if (!nextCh.isNullOrBlank()) "$curCh → $nextCh" else curCh,
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Black,
                        maxLines = 1
                    )

                    val actionPill = when (activePlayAlongStep?.action) {
                        StrokeAction.STRUM_DOWN -> "⬇ 下扫"
                        StrokeAction.STRUM_UP -> "⬆ 上挑"
                        StrokeAction.PLUCK -> "👉 拨 ${activePlayAlongStep.label}"
                        StrokeAction.REST -> "✋ 休止"
                        null -> "准备"
                    }
                    Text(
                        text = actionPill,
                        color = Color(0xFF042F2E),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Black,
                        maxLines = 1,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFF34D399))
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    )

                    Spacer(modifier = Modifier.weight(1f))

                    Text(
                        text = "连击 ${playAlongStats.combo} · ${playAlongStats.hitRatePercent}%",
                        color = Color(0xFFFDE68A),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF0C1524))
                        .border(0.5.dp, Color(0xFF1E3A5F))
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 8.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val songLabel = selectedSong?.title ?: VirtualGuitarEngine.BUILTIN_PROGRESSIONS[selectedProgressionIdx].first.substringBefore(" ")
                    HudChip(
                        text = "🎼 $songLabel ▾",
                        bg = Color(0x283B82F6),
                        fg = Color(0xFF93C5FD),
                        border = Color(0xFF3B82F6),
                        onClick = { showSongPicker = true }
                    )

                    HudChip(
                        text = "节奏: ${selectedPattern.nameZh} ▾",
                        bg = Color(0xFF162133),
                        fg = Color(0xFFE2E8F0),
                        onClick = { showPatternPicker = true }
                    )

                    PlayAlongMode.entries.forEach { pm ->
                        val sel = playAlongMode == pm
                        HudChip(
                            text = pm.labelZh,
                            bg = if (sel) Color(0xFFF59E0B) else Color(0xFF162133),
                            fg = if (sel) Color(0xFF451A03) else Color(0xFFCBD5E1),
                            onClick = {
                                playAlongMode = pm
                                playAlongHitStates.clear()
                                playAlongStats = PlayAlongSessionStats()
                            }
                        )
                    }

                    if (playAlongMode == PlayAlongMode.TEMPO_FLOW) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0xFF162133))
                                .padding(horizontal = 5.dp, vertical = 3.dp)
                        ) {
                            Text(
                                "−",
                                color = Color(0xFF34D399),
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .clickable { playAlongBpm = (playAlongBpm - 5).coerceIn(45, 160) }
                                    .padding(horizontal = 5.dp)
                            )
                            Text("${playAlongBpm} BPM", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            Text(
                                "+",
                                color = Color(0xFF34D399),
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .clickable { playAlongBpm = (playAlongBpm + 5).coerceIn(45, 160) }
                                    .padding(horizontal = 5.dp)
                            )
                        }

                        HudChip(
                            text = if (playAlongAutoDemo) "🔊 示范开" else "🔇 示范关",
                            bg = if (playAlongAutoDemo) Color(0x3310B981) else Color(0xFF162133),
                            fg = if (playAlongAutoDemo) Color(0xFF34D399) else Color(0xFF94A3B8),
                            onClick = { playAlongAutoDemo = !playAlongAutoDemo }
                        )
                    }

                    HudChip(
                        text = "▶ 开始连弹",
                        bg = Color(0xFF10B981),
                        fg = Color(0xFF042F2E),
                        onClick = { togglePlayAlong() }
                    )

                    Text(
                        text = "连击 ${playAlongStats.combo} · 命中 ${playAlongStats.hitRatePercent}%${if (lastHitFeedback.isNotBlank()) " · $lastHitFeedback" else ""}",
                        color = Color(0xFFFDE68A),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )

                    selectedSong?.let { song ->
                        HudChip(
                            text = "🎙️ 真琴跟弹 →",
                            bg = Color(0x2810B981),
                            fg = Color(0xFF34D399),
                            border = Color(0xFF10B981),
                            onClick = { onOpenSongInPractice(song) }
                        )
                    }
                }
            }

            if (!isLandscape && !hideRotateBanner) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF111C30))
                        .border(0.5.dp, Color(0xFF1E3A5F))
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "横屏弹琴弦距翻倍更好按",
                        color = Color(0xFF93C5FD),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "一键横屏",
                        color = Color(0xFF042F2E),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0xFF34D399))
                            .clickable(onClick = onToggleOrientation)
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                    Text(
                        text = "×",
                        color = Color(0xFF94A3B8),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clickable { hideRotateBanner = true }
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
        }

        // 3. 主演奏舞台（横屏：左和弦面板 + 右拟真琴身；竖屏：上和弦面板 + 下拟真琴身）
        val showChordDock = playMode == GuitarPlayMode.CHORD ||
            (playMode == GuitarPlayMode.PLAY_ALONG && !playAlongRunning)
        val showStageCueStrip = playMode == GuitarPlayMode.SOLO ||
            (playMode == GuitarPlayMode.PLAY_ALONG && !playAlongRunning) ||
            playMode == GuitarPlayMode.CHORD

        if (isLandscape) {
            Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                if (showChordDock) {
                    ChordSelectionDockLandscape(
                        playMode = playMode,
                        selectedKey = selectedKey,
                        keyChords = keyChords,
                        activeChordSymbol = effectiveChordSymbol,
                        nextBarChord = activePlayAlongStep?.nextBarChord,
                        autoStrumOnTap = autoStrumOnChordTap,
                        activeProgression = activeProgression,
                        activeStepBar = activePlayAlongStep?.barIndex ?: 0,
                        onSelectKey = { selectedKey = it },
                        onToggleAutoStrum = { autoStrumOnChordTap = !autoStrumOnChordTap },
                        onSelectChord = { ch ->
                            activeChordSymbol = ch
                            if (autoStrumOnChordTap) triggerFullChordStrum(upstroke = false, gain = 0.34)
                        }
                    )
                }

                Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    if (playMode == GuitarPlayMode.PLAY_ALONG && playAlongHighwayBlocks.isNotEmpty()) {
                        NoteHighwayView(
                            blocks = playAlongHighwayBlocks,
                            currentBeat = playAlongCurrentBeat,
                            hitStates = playAlongHitStates,
                            lookaheadBeats = 4.0,
                            trackHeight = 50.dp,
                            beatsPerBar = selectedSong?.beatsPerBar ?: selectedPattern.beatsPerBar,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    if (showStageCueStrip) {
                        VirtualGuitarStageCueStrip(
                            playMode = playMode,
                            fretWindow = fretWindow,
                            activeChordSymbol = effectiveChordSymbol,
                            activePlayAlongStep = if (playAlongRunning) activePlayAlongStep else null,
                            lastTouchFlash = lastTouchFlash,
                            animNowMs = animNowMs,
                            onSwitchFretWindow = { fretWindowIdx = (fretWindowIdx + 1) % 3 }
                        )
                    }
                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        GuitarBodyAndFretboardStage(
                            instrument = instrument,
                            stringsLowToHigh = stringsLowToHigh,
                            capo = capo,
                            playMode = playMode,
                            fretWindow = fretWindow,
                            activeChordSymbol = effectiveChordSymbol,
                            activeChordFretsLowToHigh = activeChordFretsLowToHigh,
                            heldSoloFrets = heldSoloFrets,
                            playbackGlowFrets = playbackGlowFrets,
                            stringPluckTimes = stringPluckTimes,
                            animNowMs = animNowMs,
                            activePlayAlongStep = if (playAlongRunning) activePlayAlongStep else null,
                            lastTouchFlash = lastTouchFlash,
                            isLandscape = true,
                            easyLanesEnabled = easyLanesEnabled,
                            onSwitchFretWindow = { fretWindowIdx = (fretWindowIdx + 1) % 3 },
                            onQuickStrumDown = { triggerFullChordStrum(upstroke = false, gain = 0.38) },
                            onQuickStrumUp = { triggerFullChordStrum(upstroke = true, gain = 0.31) },
                            onSlapChuck = { triggerSlapChuck() },
                            onMuteAll = {
                                audioEngine.allNotesOff()
                                stringPluckTimes.clear()
                                lastTouchFlash = ActiveTouchFlash(0, 0, "✋ 切音静音", System.currentTimeMillis())
                            },
                            pointerStateHolder = { fretSpanFraction, pointerEventModifier ->
                                Modifier.pointerInput(stringsLowToHigh.size, playMode, fretWindow) {
                                    handleGuitarMultiTouch(
                                        widthPx = size.width.toFloat(),
                                        heightPx = size.height.toFloat(),
                                        density = density,
                                        fretSpanFraction = fretSpanFraction,
                                        stringsCount = liveStrings.size.coerceAtLeast(1),
                                        startFret = liveFretWin.startFret,
                                        fretCount = liveFretWin.fretCount,
                                        isSoloMode = livePlayMode == GuitarPlayMode.SOLO,
                                        isPlayAlongActive = { livePlayAlongActive },
                                        targetPlayAlongStringIdx = { liveTargetPlayAlongStringIdx },
                                        onFretHoldChanged = { strIdx, fretOrNull ->
                                            if (fretOrNull == null) heldSoloFrets.remove(strIdx)
                                            else heldSoloFrets[strIdx] = fretOrNull
                                        },
                                        onPluck = { strIdx, fretOverride, gain, bridgeRatio ->
                                            livePluck(strIdx, fretOverride, gain, bridgeRatio)
                                        },
                                        onPitchBend = { strIdx, fret, semi ->
                                            livePitchBend(strIdx, fret, semi)
                                        },
                                        onStrumGestureEnd = { upstroke ->
                                            liveStrumEnd(upstroke)
                                        }
                                    )
                                }.then(pointerEventModifier)
                            }
                        )
                    }
                    if (playMode == GuitarPlayMode.CHORD) {
                        VirtualGuitarBottomActionDock(
                            onQuickStrumDown = { triggerFullChordStrum(upstroke = false, gain = 0.38) },
                            onQuickStrumUp = { triggerFullChordStrum(upstroke = true, gain = 0.31) },
                            onSlapChuck = { triggerSlapChuck() },
                            onMuteAll = {
                                audioEngine.allNotesOff()
                                stringPluckTimes.clear()
                                lastTouchFlash = ActiveTouchFlash(0, 0, "✋ 切音静音", System.currentTimeMillis())
                            }
                        )
                    }
                }
            }
        } else {
            Column(modifier = Modifier.weight(1f).fillMaxWidth()) {
                if (showChordDock) {
                    ChordSelectionDockPortrait(
                        playMode = playMode,
                        selectedKey = selectedKey,
                        keyChords = keyChords,
                        activeChordSymbol = effectiveChordSymbol,
                        nextBarChord = activePlayAlongStep?.nextBarChord,
                        activeProgression = activeProgression,
                        activeStepBar = activePlayAlongStep?.barIndex ?: 0,
                        onSelectKey = { selectedKey = it },
                        onSelectChord = { ch ->
                            activeChordSymbol = ch
                            if (autoStrumOnChordTap) triggerFullChordStrum(upstroke = false, gain = 0.34)
                        }
                    )
                }

                if (playMode == GuitarPlayMode.PLAY_ALONG && playAlongHighwayBlocks.isNotEmpty()) {
                    NoteHighwayView(
                        blocks = playAlongHighwayBlocks,
                        currentBeat = playAlongCurrentBeat,
                        hitStates = playAlongHitStates,
                        lookaheadBeats = 4.0,
                        trackHeight = 50.dp,
                        beatsPerBar = selectedSong?.beatsPerBar ?: selectedPattern.beatsPerBar,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
                if (showStageCueStrip) {
                    VirtualGuitarStageCueStrip(
                        playMode = playMode,
                        fretWindow = fretWindow,
                        activeChordSymbol = effectiveChordSymbol,
                        activePlayAlongStep = if (playAlongRunning) activePlayAlongStep else null,
                        lastTouchFlash = lastTouchFlash,
                        animNowMs = animNowMs,
                        onSwitchFretWindow = { fretWindowIdx = (fretWindowIdx + 1) % 3 }
                    )
                }

                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    GuitarBodyAndFretboardStage(
                        instrument = instrument,
                        stringsLowToHigh = stringsLowToHigh,
                        capo = capo,
                        playMode = playMode,
                        fretWindow = fretWindow,
                        activeChordSymbol = effectiveChordSymbol,
                        activeChordFretsLowToHigh = activeChordFretsLowToHigh,
                        heldSoloFrets = heldSoloFrets,
                        playbackGlowFrets = playbackGlowFrets,
                        stringPluckTimes = stringPluckTimes,
                        animNowMs = animNowMs,
                        activePlayAlongStep = if (playAlongRunning) activePlayAlongStep else null,
                        lastTouchFlash = lastTouchFlash,
                        isLandscape = false,
                        easyLanesEnabled = easyLanesEnabled,
                        onSwitchFretWindow = { fretWindowIdx = (fretWindowIdx + 1) % 3 },
                        onQuickStrumDown = { triggerFullChordStrum(upstroke = false, gain = 0.38) },
                        onQuickStrumUp = { triggerFullChordStrum(upstroke = true, gain = 0.31) },
                        onSlapChuck = { triggerSlapChuck() },
                        onMuteAll = {
                            audioEngine.allNotesOff()
                            stringPluckTimes.clear()
                            lastTouchFlash = ActiveTouchFlash(0, 0, "✋ 切音静音", System.currentTimeMillis())
                        },
                        pointerStateHolder = { fretSpanFraction, pointerEventModifier ->
                            Modifier.pointerInput(stringsLowToHigh.size, playMode, fretWindow) {
                                handleGuitarMultiTouch(
                                    widthPx = size.width.toFloat(),
                                    heightPx = size.height.toFloat(),
                                    density = density,
                                    fretSpanFraction = fretSpanFraction,
                                    stringsCount = liveStrings.size.coerceAtLeast(1),
                                    startFret = liveFretWin.startFret,
                                    fretCount = liveFretWin.fretCount,
                                    isSoloMode = livePlayMode == GuitarPlayMode.SOLO,
                                    isPlayAlongActive = { livePlayAlongActive },
                                    targetPlayAlongStringIdx = { liveTargetPlayAlongStringIdx },
                                    onFretHoldChanged = { strIdx, fretOrNull ->
                                        if (fretOrNull == null) heldSoloFrets.remove(strIdx)
                                        else heldSoloFrets[strIdx] = fretOrNull
                                    },
                                    onPluck = { strIdx, fretOverride, gain, bridgeRatio ->
                                        livePluck(strIdx, fretOverride, gain, bridgeRatio)
                                    },
                                    onPitchBend = { strIdx, fret, semi ->
                                        livePitchBend(strIdx, fret, semi)
                                    },
                                    onStrumGestureEnd = { upstroke ->
                                        liveStrumEnd(upstroke)
                                    }
                                )
                            }.then(pointerEventModifier)
                        }
                    )
                }
                if (playMode == GuitarPlayMode.CHORD) {
                    VirtualGuitarBottomActionDock(
                        onQuickStrumDown = { triggerFullChordStrum(upstroke = false, gain = 0.38) },
                        onQuickStrumUp = { triggerFullChordStrum(upstroke = true, gain = 0.31) },
                        onSlapChuck = { triggerSlapChuck() },
                        onMuteAll = {
                            audioEngine.allNotesOff()
                            stringPluckTimes.clear()
                            lastTouchFlash = ActiveTouchFlash(0, 0, "✋ 切音静音", System.currentTimeMillis())
                        }
                    )
                }
            }
        }
    }

    // ⋮ 工具溢出菜单弹窗（大按钮防误触）
    if (showToolsDialog) {
        AlertDialog(
            onDismissRequest = { showToolsDialog = false },
            title = { Text("演奏台工具与设置") },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ToolDialogActionRow(
                        title = "🎛️ 调弦定调与变调夹 (Capo)",
                        subtitle = "${currentTuning?.name ?: "标准调弦"}${if (capo > 0) " · Capo $capo" else " · 无变调夹"}",
                        accent = Color(0xFF3B82F6),
                        onClick = {
                            showToolsDialog = false
                            showTuningDialog = true
                        }
                    )
                    ToolDialogActionRow(
                        title = if (metroRunning) "🥁 关闭节拍器 ($metroBpm BPM · 拍 $metroBeat)" else "🥁 开启节拍器 ($metroBpm BPM)",
                        subtitle = "独立节拍器提示音，与 Looper 同步",
                        accent = if (metroRunning) Color(0xFFF59E0B) else Color(0xFF334155),
                        onClick = { metroRunning = !metroRunning }
                    )
                    ToolDialogActionRow(
                        title = if (isRecordingVirtual) "■ 停止虚拟吉他录音 (${recElapsedSec}s)" else "● 开始虚拟吉他内录",
                        subtitle = if (isRecordingVirtual) "点击停止并自动保存至录音库" else "无环境底噪高保真内录，支持 WAV 导出",
                        accent = if (isRecordingVirtual) Color(0xFFEF4444) else Color(0xFF334155),
                        onClick = {
                            startOrStopVirtualRecording()
                            showToolsDialog = false
                        }
                    )
                    if (selectedTake != null) {
                        ToolDialogActionRow(
                            title = if (isPlayingTake) "■ 停止回放最近录音" else "▶ 回放最近录音",
                            subtitle = selectedTake?.name ?: "",
                            accent = if (isPlayingTake) Color(0xFF2563EB) else Color(0xFF334155),
                            onClick = {
                                isPlayingTake = !isPlayingTake
                                showToolsDialog = false
                            }
                        )
                    }
                    ToolDialogActionRow(
                        title = "📂 录音库与导出 WAV (${savedTakes.size})",
                        subtitle = "管理内录/麦克风外录、倍速回放与分享",
                        accent = Color(0xFF334155),
                        onClick = {
                            showToolsDialog = false
                            showTakeLibrary = true
                        }
                    )
                    ToolDialogActionRow(
                        title = when (looperMode) {
                            1 -> "🔁 结束 4 小节录循环 (${looperEvents.size} 音)"
                            2 -> "🔁 Looper 叠录播放中 (${looperEvents.size} 音) · 点击清空"
                            else -> "🔁 开启 4 小节 Looper 叠录"
                        },
                        subtitle = "按节拍录制 4 小节和弦/旋律循环并自动叠录",
                        accent = when (looperMode) {
                            1 -> Color(0xFFD97706)
                            2 -> Color(0xFF10B981)
                            else -> Color(0xFF334155)
                        },
                        onClick = { cycleLooperMode() }
                    )
                    ToolDialogActionRow(
                        title = if (easyLanesEnabled) "📏 大琴弦车道辅助：已开启" else "📏 大琴弦车道辅助：已关闭",
                        subtitle = "高对比交替车道底色与清晰弦距分隔线，降低误触",
                        accent = if (easyLanesEnabled) Color(0xFF10B981) else Color(0xFF334155),
                        onClick = { easyLanesEnabled = !easyLanesEnabled }
                    )
                    ToolDialogActionRow(
                        title = if (isLandscapePreferred) "🔄 切换为竖屏演奏" else "🔄 切换为横屏演奏",
                        subtitle = "横屏模式琴弦间距翻倍，右手拨扫更轻松",
                        accent = Color(0xFF334155),
                        onClick = {
                            showToolsDialog = false
                            onToggleOrientation()
                        }
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showToolsDialog = false }) { Text("关闭") }
            }
        )
    }

    // 乐器选择弹窗
    if (showInstrumentDialog) {
        AlertDialog(
            onDismissRequest = { showInstrumentDialog = false },
            title = { Text("选择虚拟乐器音色") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 46.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0x223B82F6))
                            .border(1.dp, Color(0xFF3B82F6), RoundedCornerShape(10.dp))
                            .clickable {
                                showInstrumentDialog = false
                                showTuningDialog = true
                            }
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "🎛️ 调弦 / Capo (${currentTuning?.name?.replace("调弦", "")?.trim() ?: "标准"}${if (capo > 0) " · C$capo" else ""})",
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF93C5FD),
                            fontSize = 13.sp
                        )
                        Text("设置 →", color = Color(0xFF93C5FD), fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                    InstrumentPreset.entries.forEach { p ->
                        val sel = instrument == p
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (sel) Color(0x2810B981) else Color(0xFF131A26))
                                .border(1.dp, if (sel) Color(0xFF10B981) else Color(0xFF263248), RoundedCornerShape(10.dp))
                                .clickable {
                                    instrument = p
                                    if (p.timbreMode > 0) audioEngine.setGuitarTimbreMode(p.timbreMode)
                                    if (currentTuning?.instrument != p.instrumentKey) {
                                        tuningId = p.defaultTuningId
                                    }
                                    showInstrumentDialog = false
                                }
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("${p.icon} ${p.labelZh}（${p.stringCount}弦）", fontWeight = FontWeight.Bold, color = Color.White)
                            if (sel) Text("✓ 当前", color = Color(0xFF34D399), fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showInstrumentDialog = false }) { Text("关闭") }
            }
        )
    }

    // 调弦 & Capo 弹窗
    if (showTuningDialog) {
        val candidates = tunings.filter { it.instrument == instrument.instrumentKey }.ifEmpty { tunings }
        AlertDialog(
            onDismissRequest = { showTuningDialog = false },
            title = { Text("调弦定调与变调夹 (Capo)") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("变调夹 Capo", fontWeight = FontWeight.Bold)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            (0..7).forEach { c ->
                                Text(
                                    text = if (c == 0) "原" else "$c",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (capo == c) Color(0xFF042F2E) else Color.White,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(if (capo == c) Color(0xFFF59E0B) else Color(0xFF1E293B))
                                        .clickable { capo = c }
                                        .padding(horizontal = 8.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    candidates.forEach { t ->
                        val sel = t.id == currentTuning?.id
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (sel) Color(0x283B82F6) else Color(0xFF131A26))
                                .border(1.dp, if (sel) Color(0xFF3B82F6) else Color(0xFF263248), RoundedCornerShape(10.dp))
                                .clickable {
                                    tuningId = t.id
                                    showTuningDialog = false
                                }
                                .padding(10.dp)
                        ) {
                            Text(t.name, fontWeight = FontWeight.Bold, color = Color.White, fontSize = 13.sp)
                            Text(t.strings.joinToString(" - ") { it.note }, color = Color(0xFF93C5FD), fontSize = 11.sp)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showTuningDialog = false }) { Text("完成") }
            }
        )
    }

    // 录音库 + WAV 导出 + 麦克风外录弹窗
    if (showTakeLibrary) {
        AlertDialog(
            onDismissRequest = { showTakeLibrary = false },
            title = { Text("🎙️ 录音库与回放导出") },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(310.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // 回放倍速
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("虚拟吉他回放倍速", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(0.5f to "0.5x", 0.75f to "0.75x", 1.0f to "1.0x").forEach { (spd, lbl) ->
                                val sel = abs(playbackSpeed - spd) < 0.01f
                                Text(
                                    text = lbl,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (sel) Color(0xFF042F2E) else Color.White,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(if (sel) Color(0xFF10B981) else Color(0xFF1E293B))
                                        .clickable { playbackSpeed = spd }
                                        .padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }

                    // 麦克风真琴外录快捷卡片
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFF131A26))
                            .border(1.dp, Color(0xFF28354A), RoundedCornerShape(10.dp))
                            .padding(10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("真琴/弹唱麦克风外录", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White)
                            Text(
                                text = if (isRecordingMic) "正在拾音 (电平 ${(micLevel * 100).roundToInt()}%)"
                                else if (hasMicTake) "已有一段真琴外录 (${audioEngine.getRecordedDurationSec()}s)"
                                else "用手机麦克风录下你的真实弹唱",
                                fontSize = 10.sp,
                                color = Color(0xFF94A3B8)
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = if (isRecordingMic) "停止" else "外录",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(if (isRecordingMic) Color(0xFFDC2626) else Color(0xFF2563EB))
                                    .clickable {
                                        if (isRecordingMic) {
                                            audioEngine.stopMicrophoneStream()
                                            isRecordingMic = false
                                            hasMicTake = audioEngine.hasRecordedTake()
                                        } else {
                                            val hasPerm = ContextCompat.checkSelfPermission(
                                                context,
                                                Manifest.permission.RECORD_AUDIO
                                            ) == PackageManager.PERMISSION_GRANTED
                                            if (hasPerm) {
                                                isRecordingMic = audioEngine.startFxPracticeRecorder { lvl -> micLevel = lvl }
                                            } else {
                                                micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                            }
                                        }
                                    }
                                    .padding(horizontal = 9.dp, vertical = 5.dp)
                            )
                            if (hasMicTake && !isRecordingMic) {
                                Text(
                                    text = "▶试听",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFF34D399),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(Color(0x2810B981))
                                        .clickable { audioEngine.playLastRecordedTake() }
                                        .padding(horizontal = 9.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }

                    if (savedTakes.isEmpty()) {
                        Text(
                            text = "暂无虚拟吉他内录，点击顶部「● 录音」弹一段再点停止即可自动保存！",
                            fontSize = 12.sp,
                            color = Color(0xFF94A3B8)
                        )
                    } else {
                        savedTakes.forEach { take ->
                            val isSel = selectedTake?.id == take.id
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (isSel) Color(0x223B82F6) else Color(0xFF131A26))
                                    .border(1.dp, if (isSel) Color(0xFF3B82F6) else Color(0xFF263248), RoundedCornerShape(10.dp))
                                    .padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(take.name, fontWeight = FontWeight.Bold, fontSize = 12.sp, color = Color.White)
                                Text(
                                    "${take.events.size} 音符 · ${(take.durationMs / 1000.0).let { ((it * 10).roundToInt() / 10.0) }}s · Capo ${take.capo}",
                                    fontSize = 10.sp,
                                    color = Color(0xFF94A3B8)
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        text = if (isPlayingTake && isSel) "■ 停止" else "▶ 回放",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFF34D399),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(Color(0x2810B981))
                                            .clickable {
                                                if (isPlayingTake && isSel) {
                                                    isPlayingTake = false
                                                } else {
                                                    selectedTake = take
                                                    isPlayingTake = true
                                                }
                                            }
                                            .padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                    Text(
                                        text = "💾 导出WAV",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFF93C5FD),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(Color(0x283B82F6))
                                            .clickable {
                                                val wav = VirtualGuitarTakeStore.exportTakeToWavFile(context, take)
                                                Toast.makeText(context, "已导出: ${wav.name} (${wav.length() / 1024} KB)", Toast.LENGTH_LONG).show()
                                            }
                                            .padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                    Text(
                                        text = "📤 分享",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFFFDE68A),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(Color(0x28F59E0B))
                                            .clickable {
                                                VirtualGuitarTakeStore.shareTakeWav(context, take)
                                            }
                                            .padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                    Text(
                                        text = "删除",
                                        fontSize = 11.sp,
                                        color = Color(0xFFFB7185),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(Color(0x22F43F5E))
                                            .clickable {
                                                if (selectedTake?.id == take.id) isPlayingTake = false
                                                savedTakes = VirtualGuitarTakeStore.deleteTake(context, take.id)
                                                if (selectedTake?.id == take.id) selectedTake = savedTakes.firstOrNull()
                                            }
                                            .padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showTakeLibrary = false }) { Text("关闭") }
            }
        )
    }

    // 阶段 3 · 曲库/进行选择弹窗（支持 60 首全库）
    if (showSongPicker) {
        var query by remember { mutableStateOf("") }
        val filteredSongs = remember(songs, query) {
            val q = query.trim().lowercase()
            if (q.isEmpty()) songs
            else songs.filter {
                it.title.lowercase().contains(q) ||
                    it.category.lowercase().contains(q) ||
                    it.chords.any { ch -> ch.lowercase().contains(q) }
            }
        }
        AlertDialog(
            onDismissRequest = { showSongPicker = false },
            title = { Text("选择连弹和弦进行或 60 首曲目") },
            text = {
                Column(modifier = Modifier.fillMaxWidth().height(320.dp)) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = { Text("搜曲名、风格或和弦 (如 C / 卡农)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (query.isBlank()) {
                            items(VirtualGuitarEngine.BUILTIN_PROGRESSIONS.indices.toList()) { pIdx ->
                                val (title, seq) = VirtualGuitarEngine.BUILTIN_PROGRESSIONS[pIdx]
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(Color(0xFF132238))
                                        .clickable {
                                            selectedSong = null
                                            selectedProgressionIdx = pIdx
                                            playAlongHitStates.clear()
                                            playAlongStats = PlayAlongSessionStats()
                                            showSongPicker = false
                                        }
                                        .padding(9.dp)
                                ) {
                                    Text("🎯 $title", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = Color(0xFF93C5FD))
                                    Text(seq.joinToString(" → "), fontSize = 10.sp, color = Color(0xFFCBD5E1))
                                }
                            }
                        }
                        items(filteredSongs, key = { it.id }) { s ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color(0xFF131A26))
                                    .clickable {
                                        selectedSong = s
                                        playAlongBpm = s.bpm.coerceIn(50, 140)
                                        playAlongHitStates.clear()
                                        playAlongStats = PlayAlongSessionStats()
                                        showSongPicker = false
                                    }
                                    .padding(9.dp)
                            ) {
                                Text("${s.title} · ${s.difficultyLabel}", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = Color.White)
                                Text(
                                    "${s.category} · ${s.bpm} BPM · ${s.chords.take(5).joinToString("-")}",
                                    fontSize = 10.sp,
                                    color = Color(0xFF94A3B8)
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSongPicker = false }) { Text("关闭") }
            }
        )
    }

    // 阶段 3 · 节奏型选择弹窗
    if (showPatternPicker) {
        AlertDialog(
            onDismissRequest = { showPatternPicker = false },
            title = { Text("选择连续拨弦 / 扫弦节奏型") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    VirtualGuitarEngine.ALL_PATTERNS.forEach { pat ->
                        val sel = selectedPattern.id == pat.id
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (sel) Color(0x2810B981) else Color(0xFF131A26))
                                .border(1.dp, if (sel) Color(0xFF10B981) else Color(0xFF263248), RoundedCornerShape(10.dp))
                                .clickable {
                                    selectedPattern = pat
                                    playAlongHitStates.clear()
                                    playAlongStats = PlayAlongSessionStats()
                                    showPatternPicker = false
                                }
                                .padding(10.dp)
                        ) {
                            Text(pat.nameZh, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = Color.White)
                            Text(pat.description, fontSize = 11.sp, color = Color(0xFF94A3B8))
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showPatternPicker = false }) { Text("关闭") }
            }
        )
    }
}

@Composable
private fun ToolDialogActionRow(
    title: String,
    subtitle: String,
    accent: Color,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFF131A26))
            .border(1.dp, accent, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(title, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = Color.White)
        Text(subtitle, fontSize = 11.sp, color = Color(0xFF94A3B8))
    }
}

@Composable
private fun HudChip(
    text: String,
    bg: Color,
    fg: Color,
    border: Color? = null,
    horizontalPadding: androidx.compose.ui.unit.Dp = 9.dp,
    verticalPadding: androidx.compose.ui.unit.Dp = 5.dp,
    onClick: () -> Unit
) {
    Text(
        text = text,
        color = fg,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .then(if (border != null) Modifier.border(1.dp, border, RoundedCornerShape(8.dp)) else Modifier)
            .clickable(onClick = onClick)
            .padding(horizontal = horizontalPadding, vertical = verticalPadding)
    )
}

@Composable
private fun ChordSelectionDockLandscape(
    playMode: GuitarPlayMode,
    selectedKey: String,
    keyChords: List<String>,
    activeChordSymbol: String,
    nextBarChord: String?,
    autoStrumOnTap: Boolean,
    activeProgression: List<String>,
    activeStepBar: Int,
    onSelectKey: (String) -> Unit,
    onToggleAutoStrum: () -> Unit,
    onSelectChord: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .width(156.dp)
            .fillMaxHeight()
            .background(Color(0xFF0E1523))
            .border(0.5.dp, Color(0xFF1E293B))
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (playMode == GuitarPlayMode.CHORD) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                listOf("C", "G", "D", "A", "E").forEach { k ->
                    val sel = selectedKey == k
                    Text(
                        text = k,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = if (sel) Color(0xFF042F2E) else Color(0xFF94A3B8),
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (sel) Color(0xFF10B981) else Color(0xFF172033))
                            .clickable { onSelectKey(k) }
                            .padding(vertical = 4.dp)
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                keyChords.chunked(2).forEach { pair ->
                    Row(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        pair.forEach { ch ->
                            val isActive = ch == activeChordSymbol
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (isActive) Color(0xFF10B981) else Color(0xFF172236))
                                    .border(
                                        1.dp,
                                        if (isActive) Color(0xFF6EE7B7) else Color(0xFF283752),
                                        RoundedCornerShape(10.dp)
                                    )
                                    .clickable { onSelectChord(ch) }
                            ) {
                                Text(
                                    text = ch,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Black,
                                    color = if (isActive) Color(0xFF042F2E) else Color.White
                                )
                            }
                        }
                    }
                }
            }

            Text(
                text = if (autoStrumOnTap) "✓ 点和弦即试扫" else "○ 仅切换手型",
                fontSize = 10.sp,
                color = if (autoStrumOnTap) Color(0xFF34D399) else Color(0xFF94A3B8),
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xFF131B2C))
                    .clickable(onClick = onToggleAutoStrum)
                    .padding(vertical = 4.dp)
            )
        } else {
            Text(
                text = "当前进行（共${activeProgression.size}小节）",
                fontSize = 10.sp,
                color = Color(0xFF94A3B8),
                fontWeight = FontWeight.Bold
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                activeProgression.forEachIndexed { bIdx, ch ->
                    val isCur = bIdx == activeStepBar
                    val isNext = bIdx == (activeStepBar + 1) % activeProgression.size
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(
                                when {
                                    isCur -> Color(0xFF10B981)
                                    isNext -> Color(0x28F59E0B)
                                    else -> Color(0xFF172236)
                                }
                            )
                            .border(
                                1.dp,
                                when {
                                    isCur -> Color(0xFF6EE7B7)
                                    isNext -> Color(0xFFF59E0B)
                                    else -> Color(0xFF26334D)
                                },
                                RoundedCornerShape(8.dp)
                            )
                            .clickable { onSelectChord(ch) }
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${bIdx + 1}. $ch",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Black,
                            color = if (isCur) Color(0xFF042F2E) else Color.White
                        )
                        if (isCur) {
                            Text("弹奏", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = Color(0xFF042F2E))
                        } else if (isNext && nextBarChord != null) {
                            Text("预告", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = Color(0xFFFDE68A))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChordSelectionDockPortrait(
    playMode: GuitarPlayMode,
    selectedKey: String,
    keyChords: List<String>,
    activeChordSymbol: String,
    nextBarChord: String?,
    activeProgression: List<String>,
    activeStepBar: Int,
    onSelectKey: (String) -> Unit,
    onSelectChord: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xFF0E1523))
            .border(0.5.dp, Color(0xFF1E293B))
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (playMode == GuitarPlayMode.CHORD) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("调式:", fontSize = 11.sp, color = Color(0xFF94A3B8))
                listOf("C", "G", "D", "A", "E").forEach { k ->
                    val sel = selectedKey == k
                    Text(
                        text = k,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = if (sel) Color(0xFF042F2E) else Color.White,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (sel) Color(0xFF10B981) else Color(0xFF172236))
                            .clickable { onSelectKey(k) }
                            .padding(horizontal = 9.dp, vertical = 4.dp)
                    )
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                keyChords.forEach { ch ->
                    val isActive = ch == activeChordSymbol
                    Text(
                        text = ch,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Black,
                        color = if (isActive) Color(0xFF042F2E) else Color.White,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isActive) Color(0xFF10B981) else Color(0xFF172236))
                            .border(1.dp, if (isActive) Color(0xFF6EE7B7) else Color(0xFF283752), RoundedCornerShape(10.dp))
                            .clickable { onSelectChord(ch) }
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                    )
                }
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                activeProgression.forEachIndexed { bIdx, ch ->
                    val isCur = bIdx == activeStepBar
                    val isNext = bIdx == (activeStepBar + 1) % activeProgression.size
                    Text(
                        text = "${bIdx + 1}.$ch${if (isNext && nextBarChord != null) " (下)" else ""}",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = if (isCur) Color(0xFF042F2E) else if (isNext) Color(0xFFFDE68A) else Color.White,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (isCur) Color(0xFF10B981) else if (isNext) Color(0x28F59E0B) else Color(0xFF172236))
                            .border(1.dp, if (isCur) Color(0xFF6EE7B7) else if (isNext) Color(0xFFF59E0B) else Color(0xFF283752), RoundedCornerShape(8.dp))
                            .clickable { onSelectChord(ch) }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun VirtualGuitarStageCueStrip(
    playMode: GuitarPlayMode,
    fretWindow: FretWindow,
    activeChordSymbol: String,
    activePlayAlongStep: PlayAlongStep?,
    lastTouchFlash: ActiveTouchFlash?,
    animNowMs: Long,
    onSwitchFretWindow: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xFF0A1220))
            .border(0.5.dp, Color(0xFF1E293B))
            .padding(horizontal = 10.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (playMode == GuitarPlayMode.SOLO) {
                Text(
                    text = "把位: ${fretWindow.label} ↻",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFFFDE68A),
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xFF131A26))
                        .border(1.dp, Color(0xFFF59E0B), RoundedCornerShape(6.dp))
                        .clickable(onClick = onSwitchFretWindow)
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                )
            } else {
                Text(
                    text = "当前和弦: $activeChordSymbol",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Black,
                    color = Color.White,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xFF131A26))
                        .border(1.dp, Color(0xFF3B82F6), RoundedCornerShape(6.dp))
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }

            if (activePlayAlongStep != null) {
                val cueText = when (activePlayAlongStep.action) {
                    StrokeAction.STRUM_DOWN -> "⬇ 向下扫弦"
                    StrokeAction.STRUM_UP -> "⬆ 向上挑弦"
                    StrokeAction.PLUCK -> "👉 拨 ${activePlayAlongStep.label}"
                    StrokeAction.REST -> "✋ 切音 / 休止"
                }
                Text(
                    text = cueText,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Black,
                    color = Color(0xFF042F2E),
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xFF34D399))
                        .padding(horizontal = 10.dp, vertical = 3.dp)
                )
            }
        }

        if (lastTouchFlash != null && (animNowMs - lastTouchFlash.atMs) < 1600L) {
            Text(
                text = lastTouchFlash.noteName,
                fontSize = 11.sp,
                fontWeight = FontWeight.Black,
                color = Color(0xFF042F2E),
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xFF34D399))
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            )
        } else {
            Text(
                text = "全弦无遮挡触控",
                fontSize = 10.sp,
                color = Color(0xFF64748B)
            )
        }
    }
}

@Composable
private fun VirtualGuitarBottomActionDock(
    onQuickStrumDown: () -> Unit,
    onQuickStrumUp: () -> Unit,
    onSlapChuck: () -> Unit,
    onMuteAll: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xFF090F1A))
            .border(0.5.dp, Color(0xFF1E293B))
            .padding(horizontal = 10.dp, vertical = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "快捷演奏:",
            fontSize = 10.sp,
            color = Color(0xFF64748B),
            modifier = Modifier.weight(1f)
        )
        listOf(
            "↓ 下扫" to onQuickStrumDown,
            "↑ 上挑" to onQuickStrumUp,
            "🤜 拍弦" to onSlapChuck,
            "✋ 切音" to onMuteAll
        ).forEach { (lbl, act) ->
            Text(
                text = lbl,
                fontSize = 11.sp,
                fontWeight = FontWeight.ExtraBold,
                color = Color.White,
                modifier = Modifier
                    .clip(RoundedCornerShape(7.dp))
                    .background(Color(0xFF131E30))
                    .border(1.dp, Color(0xFF334155), RoundedCornerShape(7.dp))
                    .clickable(onClick = act)
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            )
        }
    }
}

@Composable
private fun GuitarBodyAndFretboardStage(
    instrument: InstrumentPreset,
    stringsLowToHigh: List<com.guitatuna.app.data.TuningStringItem>,
    capo: Int,
    playMode: GuitarPlayMode,
    fretWindow: FretWindow,
    activeChordSymbol: String,
    activeChordFretsLowToHigh: List<Int>,
    heldSoloFrets: Map<Int, Int>,
    playbackGlowFrets: Map<Int, Int>,
    stringPluckTimes: Map<Int, Long>,
    animNowMs: Long,
    activePlayAlongStep: PlayAlongStep?,
    lastTouchFlash: ActiveTouchFlash?,
    isLandscape: Boolean,
    easyLanesEnabled: Boolean,
    onSwitchFretWindow: () -> Unit,
    onQuickStrumDown: () -> Unit,
    onQuickStrumUp: () -> Unit,
    onSlapChuck: () -> Unit,
    onMuteAll: () -> Unit,
    pointerStateHolder: (Float, Modifier) -> Modifier
) {
    val fretSpanFraction = if (playMode == GuitarPlayMode.SOLO) {
        if (isLandscape) 0.62f else 0.54f
    } else {
        if (isLandscape) 0.26f else 0.22f
    }
    val nutMarginFraction = 0.055f

    Box(
        modifier = pointerStateHolder(fretSpanFraction, Modifier.fillMaxSize())
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val nutX = w * nutMarginFraction
            val neckEndX = w * fretSpanFraction
            val strumStartX = neckEndX
            val bridgeX = w * 0.94f

            // 1. 琴头底色条 (左边缘)
            drawRect(
                color = Color(0xFF140B07),
                topLeft = Offset(0f, 0f),
                size = Size(nutX, h)
            )

            // 2. 玫瑰木指板
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(Color(0xFF331D12), Color(0xFF24130B), Color(0xFF1A0D07))
                ),
                topLeft = Offset(nutX, 0f),
                size = Size(neckEndX - nutX, h)
            )

            // 3. 云杉木箱体面板 + 音孔 + 琴桥
            drawRect(
                brush = Brush.radialGradient(
                    colors = if (instrument == InstrumentPreset.BASS) {
                        listOf(Color(0xFF1E293B), Color(0xFF0F172A), Color(0xFF090D16))
                    } else if (instrument == InstrumentPreset.NYLON_GUITAR) {
                        listOf(Color(0xFFB4783E), Color(0xFF7B4B22), Color(0xFF472911))
                    } else {
                        listOf(Color(0xFFA0642F), Color(0xFF6B3E19), Color(0xFF3D210C))
                    },
                    center = Offset((strumStartX + bridgeX) * 0.48f, h * 0.5f),
                    radius = (w - strumStartX) * 0.85f
                ),
                topLeft = Offset(strumStartX, 0f),
                size = Size(w - strumStartX, h)
            )

            // 音孔与音孔花纹圈
            val holeCenter = Offset(strumStartX + (bridgeX - strumStartX) * 0.42f, h * 0.50f)
            val holeRadius = min(h * 0.37f, (bridgeX - strumStartX) * 0.34f)
            if (instrument != InstrumentPreset.BASS) {
                drawCircle(color = Color(0xFF100805), radius = holeRadius, center = holeCenter)
                drawCircle(color = Color(0xFFD97706), radius = holeRadius + 5f, center = holeCenter, style = Stroke(width = 2.5f))
                drawCircle(color = Color(0x88FDE68A), radius = holeRadius + 11f, center = holeCenter, style = Stroke(width = 1.5f))
                if (activePlayAlongStep != null &&
                    (activePlayAlongStep.action == StrokeAction.STRUM_DOWN || activePlayAlongStep.action == StrokeAction.STRUM_UP)
                ) {
                    val isDown = activePlayAlongStep.action == StrokeAction.STRUM_DOWN
                    val arrowHalfH = holeRadius * 0.62f
                    val yStart = if (isDown) holeCenter.y - arrowHalfH else holeCenter.y + arrowHalfH
                    val yEnd = if (isDown) holeCenter.y + arrowHalfH else holeCenter.y - arrowHalfH
                    val headDy = if (isDown) -arrowHalfH * 0.42f else arrowHalfH * 0.42f
                    val arrowColor = Color(0x3D34D399)
                    drawLine(arrowColor, Offset(holeCenter.x, yStart), Offset(holeCenter.x, yEnd), strokeWidth = 7f, cap = StrokeCap.Round)
                    drawLine(arrowColor, Offset(holeCenter.x - arrowHalfH * 0.42f, yEnd + headDy), Offset(holeCenter.x, yEnd), strokeWidth = 7f, cap = StrokeCap.Round)
                    drawLine(arrowColor, Offset(holeCenter.x + arrowHalfH * 0.42f, yEnd + headDy), Offset(holeCenter.x, yEnd), strokeWidth = 7f, cap = StrokeCap.Round)
                }
            } else {
                // 电贝斯双拾音器视觉
                val puW = (bridgeX - strumStartX) * 0.16f
                drawRoundRect(
                    color = Color(0xFF090D14),
                    topLeft = Offset(holeCenter.x - puW * 0.5f, h * 0.12f),
                    size = Size(puW, h * 0.76f),
                    cornerRadius = CornerRadius(10f, 10f)
                )
            }

            // 右侧琴桥鞍座
            drawRoundRect(
                color = Color(0xFF27150C),
                topLeft = Offset(bridgeX - 10f, h * 0.08f),
                size = Size(22f, h * 0.84f),
                cornerRadius = CornerRadius(6f, 6f)
            )
            drawLine(
                color = Color(0xFFE2E8F0),
                start = Offset(bridgeX, h * 0.10f),
                end = Offset(bridgeX, h * 0.90f),
                strokeWidth = 4f
            )

            // 4. 品丝 & 珍珠品位记号点
            val fCount = fretWindow.fretCount.coerceAtLeast(1)
            val fretW = (neckEndX - nutX) / fCount
            for (f in 0..fCount) {
                val fx = nutX + f * fretW
                val isNut = f == 0 && fretWindow.startFret == 0
                drawLine(
                    color = if (isNut) Color(0xFFE5E7EB) else Color(0xFF94A3B8),
                    start = Offset(fx, 0f),
                    end = Offset(fx, h),
                    strokeWidth = if (isNut) 7f else 3f
                )
                if (f > 0) {
                    val actualFret = fretWindow.startFret + f
                    val cx = fx - fretW * 0.5f
                    if (actualFret in listOf(3, 5, 7, 9)) {
                        drawCircle(color = Color(0xAAE2E8F0), radius = 7f, center = Offset(cx, h * 0.5f))
                    } else if (actualFret == 12) {
                        drawCircle(color = Color(0xAAE2E8F0), radius = 7f, center = Offset(cx, h * 0.30f))
                        drawCircle(color = Color(0xAAE2E8F0), radius = 7f, center = Offset(cx, h * 0.70f))
                    }
                }
            }

            // Capo 金属夹指示条
            if (capo > 0 && fretWindow.startFret == 0 && capo <= fCount) {
                val capoX = nutX + (capo - 0.5f) * fretW
                drawRoundRect(
                    color = Color(0xCCF59E0B),
                    topLeft = Offset(capoX - 6f, 6f),
                    size = Size(12f, h - 12f),
                    cornerRadius = CornerRadius(6f, 6f)
                )
            }

            // 5. 琴弦与等高触控车道 (低音在上 -> 高音在下，与指板及自然下扫方向一致)
            val nStr = stringsLowToHigh.size.coerceAtLeast(1)
            val topPad = h * 0.04f
            val botPad = h * 0.96f
            val laneH = (botPad - topPad) / nStr

            stringsLowToHigh.forEachIndexed { idx, st ->
                val laneTop = topPad + idx * laneH
                val sy = laneTop + 0.5f * laneH
                val ageMs = animNowMs - (stringPluckTimes[st.stringNum] ?: 0L)
                val vibrating = ageMs in 0..1200
                val amp = if (vibrating) {
                    8.5f * exp(-ageMs / 360.0).toFloat() * sin(ageMs * 0.095).toFloat()
                } else 0f
                val gaugePx = (5.4f - idx * 0.58f).coerceAtLeast(2.0f)

                val isTargetPluck = activePlayAlongStep?.action == StrokeAction.PLUCK &&
                    activePlayAlongStep.targetStringNum == st.stringNum

                if (easyLanesEnabled) {
                    drawRect(
                        color = if (idx % 2 == 0) Color(0x12FFFFFF) else Color(0x06FFFFFF),
                        topLeft = Offset(neckEndX, laneTop),
                        size = Size((w - neckEndX).coerceAtLeast(0f), laneH)
                    )
                    if (idx > 0) {
                        drawLine(
                            color = Color(0x26FFFFFF),
                            start = Offset(neckEndX, laneTop),
                            end = Offset(w, laneTop),
                            strokeWidth = 1f
                        )
                    }
                    if (isTargetPluck) {
                        drawRect(
                            color = Color(0x3A10B981),
                            topLeft = Offset(neckEndX, laneTop),
                            size = Size((w - neckEndX).coerceAtLeast(0f), laneH)
                        )
                        drawRect(
                            color = Color(0xAA34D399),
                            topLeft = Offset(neckEndX, laneTop),
                            size = Size((w - neckEndX).coerceAtLeast(0f), laneH),
                            style = Stroke(width = 2f)
                        )
                    }
                }

                val chordFret = activeChordFretsLowToHigh.getOrNull(idx) ?: 0
                val isMuted = playMode != GuitarPlayMode.SOLO && chordFret < 0

                val baseStrCol = when {
                    isTargetPluck -> Color(0xFF34D399)
                    vibrating -> Color(0xFF6EE7B7)
                    isMuted -> Color(0x5564748B)
                    idx < nStr / 2 -> Color(0xFFE6B66E)
                    else -> Color(0xFFE2E8F0)
                }

                if (vibrating && abs(amp) > 0.15f) {
                    val path = Path()
                    val segs = 28
                    for (s in 0..segs) {
                        val frac = s / segs.toFloat()
                        val xx = nutX + frac * (bridgeX - nutX)
                        val env = sin(frac * PI).toFloat()
                        val yy = sy + amp * env
                        if (s == 0) path.moveTo(xx, yy) else path.lineTo(xx, yy)
                    }
                    drawPath(path, baseStrCol.copy(alpha = 0.35f), style = Stroke(width = gaugePx + 5f))
                    drawPath(path, baseStrCol, style = Stroke(width = gaugePx))
                } else {
                    drawLine(
                        color = baseStrCol,
                        start = Offset(nutX, sy),
                        end = Offset(bridgeX, sy),
                        strokeWidth = gaugePx
                    )
                }

                // 阶段 3 连续演奏：在音孔区高亮当前应拨弦的脉冲光环
                if (isTargetPluck) {
                    drawCircle(
                        color = Color(0x4410B981),
                        radius = 22f,
                        center = Offset(holeCenter.x, sy)
                    )
                    drawCircle(
                        color = Color(0xFF10B981),
                        radius = 13f,
                        center = Offset(holeCenter.x, sy),
                        style = Stroke(width = 3.5f)
                    )
                }

                // 指板品格圆点（和弦模式显示指法 / Solo模式显示按住品位 / 回放高亮）
                val dispFret = when {
                    playbackGlowFrets.containsKey(idx) -> playbackGlowFrets[idx]
                    playMode == GuitarPlayMode.SOLO -> heldSoloFrets[idx]
                    else -> chordFret
                }
                if (dispFret != null) {
                    if (dispFret < 0) {
                        // 弦枕处绘制 ×
                        drawLine(Color(0xFFFB7185), Offset(nutX - 14f, sy - 6f), Offset(nutX - 4f, sy + 6f), 3f)
                        drawLine(Color(0xFFFB7185), Offset(nutX - 4f, sy - 6f), Offset(nutX - 14f, sy + 6f), 3f)
                    } else if (dispFret == 0) {
                        drawCircle(
                            color = if (vibrating) Color(0xFF34D399) else Color(0xFF38BDF8),
                            radius = 7f,
                            center = Offset(nutX - 10f, sy),
                            style = Stroke(width = 2.5f)
                        )
                    } else {
                        val relFret = dispFret - fretWindow.startFret
                        if (relFret in 1..fCount) {
                            val cx = nutX + (relFret - 0.5f) * fretW
                            drawCircle(
                                color = if (vibrating) Color(0xFF10B981) else Color(0xFF3B82F6),
                                radius = 14f,
                                center = Offset(cx, sy)
                            )
                            drawCircle(
                                color = Color.White,
                                radius = 14f,
                                center = Offset(cx, sy),
                                style = Stroke(width = 2f)
                            )
                        }
                    }
                }
            }
        }

        // 琴枕左侧弦号标记 + 品位编号条
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val boxH = maxHeight
            val nStr = stringsLowToHigh.size.coerceAtLeast(1)
            stringsLowToHigh.forEachIndexed { idx, st ->
                val yBias = 0.04f + (idx + 0.5f) * (0.92f / nStr)
                Box(
                    modifier = Modifier
                        .fillMaxWidth(nutMarginFraction)
                        .fillMaxHeight()
                ) {
                    Text(
                        text = "${st.stringNum}",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFFE2E8F0),
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = (boxH * yBias - 8.dp).coerceAtLeast(0.dp))
                    )
                }
            }

            // 指板底部品格编号标尺 (1, 3, 5, 7, 9, 12) —— 置于琴弦最下方边缘，绝不遮挡琴弦触控区
            Row(
                modifier = Modifier
                    .fillMaxWidth(fretSpanFraction)
                    .align(Alignment.BottomStart)
                    .padding(start = 24.dp, bottom = 3.dp)
            ) {
                for (f in 1..fretWindow.fretCount) {
                    val actualF = fretWindow.startFret + f
                    Text(
                        text = "$actualF",
                        fontSize = 9.sp,
                        fontWeight = if (actualF in listOf(3, 5, 7, 9, 12)) FontWeight.ExtraBold else FontWeight.Normal,
                        color = if (actualF in listOf(3, 5, 7, 9, 12)) Color(0xFFFDE68A) else Color(0xFF94A3B8),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

/**
 * 多点触控指板按弦 + 音孔划拨扫弦实时调度器（Playability V2：迟滞车道、左右手隔离、推弦锁弦、跟弹磁吸）
 */
private suspend fun androidx.compose.ui.input.pointer.PointerInputScope.handleGuitarMultiTouch(
    widthPx: Float,
    heightPx: Float,
    density: Float,
    fretSpanFraction: Float,
    stringsCount: Int,
    startFret: Int,
    fretCount: Int,
    isSoloMode: Boolean,
    isPlayAlongActive: () -> Boolean,
    targetPlayAlongStringIdx: () -> Int?,
    onFretHoldChanged: (Int, Int?) -> Unit,
    onPluck: (stringIdx: Int, fretOverride: Int?, gain: Double, bridgeRatio: Float) -> Unit,
    onPitchBend: (stringIdx: Int, fret: Int, semitones: Double) -> Unit,
    onStrumGestureEnd: (upstroke: Boolean) -> Unit
) {
    val nutX = widthPx * 0.055f
    val neckEndX = widthPx * fretSpanFraction
    val topPad = heightPx * 0.04f
    val botPad = heightPx * 0.96f
    val laneH = ((botPad - topPad) / stringsCount.coerceAtLeast(1)).coerceAtLeast(1f)
    val stringSpacingPx = laneH
    val fretW = ((neckEndX - nutX) / fretCount.coerceAtLeast(1)).coerceAtLeast(1f)
    val strumThresholdPx = 24f * density.coerceAtLeast(1f)

    fun yToStringIdx(y: Float, currentStringIdx: Int? = null): Int =
        VirtualGuitarEngine.resolveStringIndexWithHysteresis(
            y = y,
            topPad = topPad,
            botPad = botPad,
            stringsCount = stringsCount,
            currentStringIdx = currentStringIdx,
            hysteresisFraction = 0.16f
        )

    fun xToFret(x: Float): Int {
        if (x < nutX) return 0
        val rel = ((x - nutX) / fretW).toInt() + 1
        return (startFret + rel).coerceIn(startFret + 1, startFret + fretCount)
    }

    awaitPointerEventScope {
        val heldByPointer = HashMap<PointerId, Pair<Int, Int>>()
        val heldAnchorY = HashMap<PointerId, Float>()
        val heldLastBendQuarter = HashMap<PointerId, Int>()
        val strumLastStr = HashMap<PointerId, Triple<Int, Float, Long>>()
        val strumDirectionAccum = HashMap<PointerId, Float>()

        while (true) {
            val event = awaitPointerEvent()
            val nowMs = System.currentTimeMillis()
            for (change in event.changes) {
                val id = change.id
                val pos = change.position
                val inFretboard = pos.x < neckEndX

                if (change.pressed && !change.previousPressed) {
                    // Pointer Down
                    val rawIdx = yToStringIdx(pos.y, null)
                    if (inFretboard) {
                        if (isSoloMode) {
                            val fret = xToFret(pos.x)
                            heldByPointer[id] = rawIdx to fret
                            heldAnchorY[id] = pos.y
                            heldLastBendQuarter[id] = 0
                            onFretHoldChanged(rawIdx, fret)
                            onPluck(rawIdx, fret, 0.44, 0.28f)
                        }
                        // 和弦 / 跟弹模式下左侧指板仅做和弦指法展示，不误触拨弦（左右手分离）
                    } else {
                        val targetIdx = targetPlayAlongStringIdx()
                        val strIdx = if (isPlayAlongActive() && targetIdx != null) {
                            VirtualGuitarEngine.applyPlayAlongMagneticAssist(
                                rawStringIdx = rawIdx,
                                y = pos.y,
                                topPad = topPad,
                                botPad = botPad,
                                stringsCount = stringsCount,
                                targetStringIdx = targetIdx,
                                magnetRadiusLanes = 0.85f
                            )
                        } else {
                            rawIdx
                        }
                        val bridgeRatio = ((pos.x - neckEndX) / (widthPx - neckEndX).coerceAtLeast(1f)).coerceIn(0f, 1f)
                        strumLastStr[id] = Triple(strIdx, pos.y, nowMs)
                        strumDirectionAccum[id] = 0f
                        onPluck(strIdx, null, 0.45, bridgeRatio)
                    }
                } else if (change.pressed) {
                    // Pointer Move
                    if (inFretboard && isSoloMode) {
                        val prev = heldByPointer[id]
                        val bendLocked = (heldLastBendQuarter[id] ?: 0) != 0
                        val strIdx = if (bendLocked && prev != null) prev.first else yToStringIdx(pos.y, prev?.first)
                        val fret = xToFret(pos.x)
                        val anchorY = heldAnchorY[id] ?: pos.y
                        val bendSemis = VirtualGuitarEngine.computePitchBendSemitones(pos.y - anchorY, stringSpacingPx)
                        if (prev != null && prev.second == fret && bendSemis >= 0.45) {
                            // 同品垂直拉弦 -> 推弦 Pitch Bend，并锁定当前弦直至松手
                            val quarter = (bendSemis * 2.0).roundToInt()
                            if (quarter != (heldLastBendQuarter[id] ?: 0)) {
                                heldLastBendQuarter[id] = quarter
                                onPitchBend(prev.first, prev.second, bendSemis)
                            }
                        } else if (!bendLocked && (prev == null || (prev.first != strIdx && bendSemis < 0.35) || prev.second != fret)) {
                            if (prev != null && prev.first != strIdx) {
                                onFretHoldChanged(prev.first, null)
                            }
                            heldByPointer[id] = strIdx to fret
                            heldAnchorY[id] = pos.y
                            heldLastBendQuarter[id] = 0
                            onFretHoldChanged(strIdx, fret)
                            onPluck(strIdx, fret, 0.36, 0.28f)
                        }
                    } else {
                        val prev = strumLastStr[id]
                        if (prev != null) {
                            val strIdx = yToStringIdx(pos.y, prev.first)
                            if (prev.first != strIdx) {
                                val dy = pos.y - prev.second
                                val dtSec = ((nowMs - prev.third).coerceAtLeast(8L)) / 1000f
                                val speedPx = abs(dy) / dtSec
                                val gain = VirtualGuitarEngine.gainFromSwipeSpeed(speedPx)
                                val bridgeRatio = if (pos.x >= neckEndX) {
                                    ((pos.x - neckEndX) / (widthPx - neckEndX).coerceAtLeast(1f)).coerceIn(0f, 1f)
                                } else 0.25f

                                // 仅在快速扫弦 (>= 180 px/s) 时补全跨越的中间弦，慢移不连带误触
                                if (speedPx >= 180f) {
                                    val step = if (strIdx > prev.first) 1 else -1
                                    var s = prev.first + step
                                    while (true) {
                                        onPluck(s, null, gain, bridgeRatio)
                                        if (s == strIdx) break
                                        s += step
                                    }
                                } else {
                                    onPluck(strIdx, null, gain, bridgeRatio)
                                }
                                strumDirectionAccum[id] = (strumDirectionAccum[id] ?: 0f) + dy
                                strumLastStr[id] = Triple(strIdx, pos.y, nowMs)
                            }
                        }
                    }
                } else if (!change.pressed && change.previousPressed) {
                    // Pointer Up
                    val held = heldByPointer.remove(id)
                    heldAnchorY.remove(id)
                    heldLastBendQuarter.remove(id)
                    if (held != null) {
                        onFretHoldChanged(held.first, null)
                    }
                    strumLastStr.remove(id)
                    val totalDy = strumDirectionAccum.remove(id) ?: 0f
                    if (abs(totalDy) > strumThresholdPx) {
                        onStrumGestureEnd(totalDy < 0f)
                    }
                }
            }
        }
    }
}

package com.guitatuna.app.ui.screens

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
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
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.guitatuna.app.R
import com.guitatuna.app.core.GuitarAudioEngine
import com.guitatuna.app.core.InstrumentPreset
import com.guitatuna.app.core.OpsTelemetryClient
import com.guitatuna.app.core.PitchDspEngine
import com.guitatuna.app.core.TunerCompletionTracker
import com.guitatuna.app.core.VirtualGuitarEngine
import com.guitatuna.app.core.computeCalibratedTargetHz
import com.guitatuna.app.core.formatDisplayHz
import com.guitatuna.app.data.CatalogLocalization
import com.guitatuna.app.data.SongItem
import com.guitatuna.app.data.TuningPreset
import com.guitatuna.app.data.TuningStringItem
import com.guitatuna.app.learner.LearnerEngine
import com.guitatuna.app.learner.LearnerState
import com.guitatuna.app.learner.PracticeLaunchConfig
import com.guitatuna.app.learner.PracticeMode
import com.guitatuna.app.learner.RecommendationSlot
import com.guitatuna.app.learner.SelfLevel
import com.guitatuna.app.ui.DaishuAlertGlyph
import com.guitatuna.app.ui.DaishuInstrumentGlyph
import com.guitatuna.app.ui.DaishuLuthierPalette
import com.guitatuna.app.ui.DaishuMicGlyph
import com.guitatuna.app.ui.DaishuWorkbenchGearGlyph
import com.guitatuna.app.ui.ResponsiveSpec
import com.guitatuna.app.ui.components.MenuDivider
import com.guitatuna.app.ui.components.MenuRowItem
import com.guitatuna.app.ui.components.MenuSectionGroup
import com.guitatuna.app.ui.components.SubPageTopBar
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.abs
import com.guitatuna.app.core.TunerSafetyAlertLevel
import com.guitatuna.app.core.TunerSafetyAssessment
import com.guitatuna.app.core.TunerSafetyGuard
import com.guitatuna.app.core.TunerSafetyReasonCode
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

private val PITCH_CLASS_STRIP_REGEX = Regex("[0-9-]")

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TunerScreen(
    spec: ResponsiveSpec,
    tunings: List<TuningPreset>,
    songs: List<SongItem>,
    selectedTuningId: String,
    onTuningSelected: (String) -> Unit,
    audioEngine: GuitarAudioEngine,
    learnerState: LearnerState,
    isLeftHanded: Boolean = false,
    capo: Int = 0,
    onCapoChanged: ((Int) -> Unit)? = null,
    a4Hz: Int = 440,
    onA4HzChanged: ((Int) -> Unit)? = null,
    isNewStringMode: Boolean = false,
    onNewStringModeChanged: ((Boolean) -> Unit)? = null,
    mode: String = "auto",
    onModeChanged: ((String) -> Unit)? = null,
    sensitivityMode: Int = 0,
    onSensitivityModeChanged: ((Int) -> Unit)? = null,
    showPitchTracePanel: Boolean = false,
    onShowPitchTracePanelChanged: ((Boolean) -> Unit)? = null,
    pitchTrainMode: Boolean = false,
    onPitchTrainModeChanged: ((Boolean) -> Unit)? = null,
    userManuallyPaused: Boolean = false,
    onUserManuallyPausedChanged: ((Boolean) -> Unit)? = null,
    tunedMap: MutableMap<Int, Boolean>? = null,
    lastConfigKey: String = "",
    onConfigKeyChanged: ((String) -> Unit)? = null,
    onUpdateProfile: (SelfLevel?, Boolean?) -> Unit,
    onRecordPitchSkill: () -> Unit,
    onOpenSongWithConfig: (SongItem, PracticeLaunchConfig) -> Unit,
    onOpenVirtualGuitar: (InstrumentPreset, String, Int) -> Unit = { _, _, _ -> },
    onTuningsReloaded: () -> Unit = {},
    isActiveForeground: Boolean = true
) {
    val context = LocalContext.current
    val dspEngine = remember { PitchDspEngine(22050, 2048, 512) }
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val safetyGuard = remember { TunerSafetyGuard() }

    val curNewStringMode = isNewStringMode
    val setNewStringMode: (Boolean) -> Unit = { v -> onNewStringModeChanged?.invoke(v) }

    var safetyAssessment by remember {
        mutableStateOf(
            safetyGuard.evaluate(0.0, 0.0, isNewStringMode = curNewStringMode, isBass = false)
        )
    }
    var lastSafetyAlertSentMs by remember { mutableLongStateOf(0L) }

    val currentTuning = tunings.find { it.id == selectedTuningId } ?: tunings.firstOrNull()
    var selectedInstrument by remember {
        mutableStateOf(InstrumentPreset.fromTuning(currentTuning, audioEngine.getGuitarTimbreMode()))
    }
    val curCapo = capo
    val setCapo: (Int) -> Unit = { v -> onCapoChanged?.invoke(v.coerceIn(0, 7)) }

    val curA4Hz = a4Hz
    val setA4Hz: (Int) -> Unit = { v -> onA4HzChanged?.invoke(v.coerceIn(415, 465)) }

    val curMode = mode
    val setMode: (String) -> Unit = { v -> onModeChanged?.invoke(v) }

    val curSensitivityMode = sensitivityMode
    val setSensitivityMode: (Int) -> Unit = { v -> onSensitivityModeChanged?.invoke(v.coerceIn(0, 2)) }

    val curShowPitchTracePanel = showPitchTracePanel
    val setShowPitchTracePanel: (Boolean) -> Unit = { v -> onShowPitchTracePanelChanged?.invoke(v) }

    val curPitchTrainMode = pitchTrainMode
    val setPitchTrainMode: (Boolean) -> Unit = { v -> onPitchTrainModeChanged?.invoke(v) }

    var isListening by remember { mutableStateOf(false) }
    var localManuallyPaused by rememberSaveable { mutableStateOf(userManuallyPaused) }
    val curUserManuallyPaused = if (onUserManuallyPausedChanged != null) userManuallyPaused else localManuallyPaused
    val setUserManuallyPaused: (Boolean) -> Unit = { paused ->
        localManuallyPaused = paused
        onUserManuallyPausedChanged?.invoke(paused)
    }
    var micPermissionDenied by rememberSaveable { mutableStateOf(false) }
    var lastDangerWallHapticMs by remember { mutableLongStateOf(0L) }
    var cardDragAccum by remember { mutableFloatStateOf(0f) }
    var showInstrumentPicker by remember { mutableStateOf(false) }
    var showCustomTuningDialog by remember { mutableStateOf(false) }
    var customTuningName by remember { mutableStateOf("") }
    var customTuningMidis by remember { mutableStateOf<List<Int>>(listOf(40, 45, 50, 55, 59, 64)) }
    var showAdvancedSettings by remember { mutableStateOf(false) }
    var showMicPrePrompt by remember { mutableStateOf(false) }
    var pitchDrillRecorded by remember { mutableStateOf(false) }
    var tunerSessionCompleteSent by remember { mutableStateOf(false) }
    val completionTracker = remember { TunerCompletionTracker() }

    val cachedDspTargets = remember(currentTuning, curCapo, curA4Hz, curMode) {
        if (curMode == "chromatic") {
            emptyList()
        } else {
            currentTuning?.strings?.map { st ->
                val mShifted = VirtualGuitarEngine.midiForStringFret(st.midi, 0, curCapo)
                val hzShifted = computeCalibratedTargetHz(st.midi, curCapo, curA4Hz)
                val nName = if (curCapo > 0) VirtualGuitarEngine.midiToNoteName(mShifted) else st.note
                PitchDspEngine.TargetString(
                    st.stringNum,
                    nName,
                    nName.replace(PITCH_CLASS_STRIP_REGEX, ""),
                    mShifted,
                    hzShifted
                )
            }.orEmpty()
        }
    }
    var activeString by remember { mutableIntStateOf(currentTuning?.strings?.firstOrNull()?.stringNum ?: 6) }
    val latestDspTargets by rememberUpdatedState(cachedDspTargets)
    val latestMode by rememberUpdatedState(curMode)
    val latestActiveString by rememberUpdatedState(activeString)
    val latestA4 by rememberUpdatedState(curA4Hz)

    var displayNote by remember { mutableStateOf(currentTuning?.strings?.firstOrNull()?.note ?: "--") }
    var cents by remember { mutableIntStateOf(0) }
    var currentHz by remember { mutableDoubleStateOf(0.0) }
    var targetHz by remember {
        mutableDoubleStateOf(
            currentTuning?.strings?.firstOrNull()?.let {
                formatDisplayHz(computeCalibratedTargetHz(it.midi, curCapo, curA4Hz))
            } ?: 0.0
        )
    }
    var inTune by remember { mutableStateOf(false) }
    var isLocked by remember { mutableStateOf(false) }
    var overTension by remember { mutableStateOf(false) }
    var statusHint by remember { mutableStateOf(context.getString(R.string.tuner_initial_hint)) }
    var idleGauge by remember { mutableStateOf(true) }
    var stabilityPct by remember { mutableIntStateOf(-1) }
    var centHistory by remember { mutableStateOf(FloatArray(0)) }
    val curTunedMap = tunedMap ?: remember { mutableStateMapOf() }
    val curLastConfigKey = lastConfigKey
    val setLastConfigKey: (String) -> Unit = { k -> onConfigKeyChanged?.invoke(k) }
    val stringPluckTimes = remember { mutableStateMapOf<Int, Long>() }
    var lastChimeMs by remember { mutableLongStateOf(0L) }
    var a11yGaugeAnnouncement by remember { mutableStateOf(context.getString(R.string.tuner_initial_hint)) }
    var lastA11yUpdateMs by remember { mutableLongStateOf(0L) }
    var lastA11yLocked by remember { mutableStateOf(false) }
    var lastA11yString by remember { mutableIntStateOf(-1) }
    var lastA11ySafety by remember { mutableStateOf(TunerSafetyAlertLevel.SAFE) }

    // Oil-damped mechanical luthier needle physics (k=280, ζ=0.85)
    val animatedCents by animateFloatAsState(
        targetValue = cents.coerceIn(-50, 50).toFloat(),
        animationSpec = spring(dampingRatio = 0.85f, stiffness = 280f),
        label = "TunerNeedleSpring"
    )

    fun resetTunerRound() {
        curTunedMap.clear()
        completionTracker.reset()
        tunerSessionCompleteSent = false
        pitchDrillRecorded = false
        dspEngine.reset()
        safetyGuard.reset()
        safetyAssessment = safetyGuard.evaluate(0.0, 0.0, curNewStringMode, selectedInstrument.isBass)
        val first = currentTuning?.strings?.firstOrNull()
        if (first != null) {
            val shiftedMidi = VirtualGuitarEngine.midiForStringFret(first.midi, 0, curCapo)
            activeString = first.stringNum
            displayNote = if (curCapo > 0) VirtualGuitarEngine.midiToNoteName(shiftedMidi) else first.note
            targetHz = formatDisplayHz(computeCalibratedTargetHz(first.midi, curCapo, curA4Hz))
        }
        currentHz = 0.0
        cents = 0
        inTune = false
        isLocked = false
        idleGauge = true
        statusHint = context.getString(R.string.tuner_initial_hint)
        a11yGaugeAnnouncement = statusHint
    }

    // Sync instrument family, A4/Capo calibration, and clear tuned progress ONLY when tuning/A4/Capo actually changes
    LaunchedEffect(selectedTuningId, curCapo, curA4Hz) {
        val t = tunings.find { it.id == selectedTuningId }
        if (t != null && t.instrument != selectedInstrument.instrumentKey) {
            selectedInstrument = InstrumentPreset.fromTuning(t, audioEngine.getGuitarTimbreMode())
            if (selectedInstrument.timbreMode > 0) {
                audioEngine.setGuitarTimbreMode(selectedInstrument.timbreMode)
            }
        }
        dspEngine.a4Hz = curA4Hz.toDouble()
        dspEngine.setSensitivityMode(curSensitivityMode)
        val configKey = "$selectedTuningId:$curCapo:$curA4Hz"
        val validStringNums = currentTuning?.strings?.map { it.stringNum }?.toSet().orEmpty()
        if (curLastConfigKey.isEmpty() || curLastConfigKey != configKey) {
            setLastConfigKey(configKey)
            curTunedMap.clear()
            completionTracker.reset()
            tunerSessionCompleteSent = false
            pitchDrillRecorded = false
            dspEngine.reset()
            safetyGuard.reset()
            safetyAssessment = safetyGuard.evaluate(0.0, 0.0, curNewStringMode, selectedInstrument.isBass)
        } else {
            // Returning from another tab: restore completion tracker state from hoisted tunedMap
            completionTracker.reset()
            curTunedMap.forEach { (sNum, ok) ->
                if (ok && sNum in validStringNums) {
                    completionTracker.markStringLocked(sNum, validStringNums)
                }
            }
            tunerSessionCompleteSent = completionTracker.isComplete(validStringNums)
        }
        val preferEn = context.resources.configuration.locales[0].language != "zh"
        val firstRemaining = currentTuning?.strings?.firstOrNull { curTunedMap[it.stringNum] != true }
            ?: currentTuning?.strings?.firstOrNull()
        if (firstRemaining != null) {
            val shiftedMidi = VirtualGuitarEngine.midiForStringFret(firstRemaining.midi, 0, curCapo)
            activeString = firstRemaining.stringNum
            displayNote = if (curCapo > 0) VirtualGuitarEngine.midiToNoteName(shiftedMidi) else firstRemaining.note
            targetHz = formatDisplayHz(computeCalibratedTargetHz(firstRemaining.midi, curCapo, curA4Hz))
            currentHz = 0.0
            cents = 0
            inTune = false
            isLocked = false
            idleGauge = true
            statusHint = "${localizedInstrumentLabel(context, selectedInstrument)} · ${currentTuning?.let { CatalogLocalization.tuningName(it, preferEn) } ?: ""}" +
                if (curCapo > 0) context.getString(R.string.tuner_capo_paren_fmt, curCapo) else ""
        }
    }

    fun applyPitchResult(res: PitchDspEngine.PitchResult) {
        displayNote = res.note
        cents = res.cents
        currentHz = res.hz
        targetHz = res.targetHz
        inTune = res.inTune
        isLocked = res.locked
        idleGauge = false
        statusHint = localizedPitchHint(context, res.hintCode, res.stabilityPercent)
        stabilityPct = res.stabilityPercent
        centHistory = res.centHistory ?: FloatArray(0)
        if (res.matchedString > 0) {
            activeString = res.matchedString
        }
        val assessed = safetyGuard.evaluate(
            detectedHz = res.hz,
            targetHz = res.targetHz,
            isNewStringMode = curNewStringMode,
            isBass = selectedInstrument.isBass
        )
        safetyAssessment = assessed
        overTension = !res.octaveSuspected &&
            assessed.level != TunerSafetyAlertLevel.OCTAVE_CONFUSION &&
            (res.overTension || assessed.level == TunerSafetyAlertLevel.DANGER_OVER_TARGET)
        val nowA11y = System.currentTimeMillis()
        if (res.locked != lastA11yLocked ||
            activeString != lastA11yString ||
            assessed.level != lastA11ySafety ||
            (nowA11y - lastA11yUpdateMs) >= 2000L
        ) {
            lastA11yLocked = res.locked
            lastA11yString = activeString
            lastA11ySafety = assessed.level
            lastA11yUpdateMs = nowA11y
            a11yGaugeAnnouncement = "${res.note} ${if (res.cents > 0) "+${res.cents}" else "${res.cents}"} cents, $statusHint"
        }
        if (assessed.triggerHapticWarning) {
            val nowMs = System.currentTimeMillis()
            if (nowMs - lastSafetyAlertSentMs > 2500L) {
                lastSafetyAlertSentMs = nowMs
                triggerCompatibleHaptic(context, 45L)
                OpsTelemetryClient.trackTunerSafetyWarning(
                    level = assessed.level.name,
                    tuningId = selectedTuningId,
                    stringNum = activeString,
                    semitonesAbove = assessed.semitonesAboveTarget,
                    isNewStringMode = curNewStringMode
                )
            }
        } else if (!res.octaveSuspected && !res.inTune && res.cents >= 18) {
            // Subtle tactile wall as pitch enters the vermilion over-tension arc
            val nowMs = System.currentTimeMillis()
            if (nowMs - lastDangerWallHapticMs > 1200L) {
                lastDangerWallHapticMs = nowMs
                triggerCompatibleHaptic(context, 20L)
            }
        }
        val validStringNums = currentTuning?.strings?.map { it.stringNum }?.toSet().orEmpty()
        if (!res.locked && res.matchedString in validStringNums && curTunedMap[res.matchedString] == true) {
            if (completionTracker.invalidateIfDrifted(res.matchedString, abs(res.cents))) {
                curTunedMap[res.matchedString] = false
                tunerSessionCompleteSent = false
                statusHint = context.getString(R.string.tuner_stale_recheck_fmt, res.note)
            }
        }
        if (res.locked && res.matchedString in validStringNums) {
            val firstTimeForString = curTunedMap[res.matchedString] != true
            curTunedMap[res.matchedString] = true
            val newlyCompletedAll = completionTracker.markStringLocked(res.matchedString, validStringNums)
            if (!tunerSessionCompleteSent && newlyCompletedAll) {
                tunerSessionCompleteSent = true
                OpsTelemetryClient.track(
                    "tuner_session_complete",
                    mapOf("tuning_id" to selectedTuningId, "locked_strings" to validStringNums.size)
                )
                OpsTelemetryClient.trackFirstMeaningfulActionIfNeeded(
                    actionType = "tuned_all_strings",
                    extra = mapOf("tuning_id" to selectedTuningId, "locked_strings" to validStringNums.size)
                )
            }
            if (curPitchTrainMode && !pitchDrillRecorded && res.stabilityPercent >= 85) {
                pitchDrillRecorded = true
                onRecordPitchSkill()
            }
            val now = System.currentTimeMillis()
            if (now - lastChimeMs > 1800L) {
                lastChimeMs = now
                dspEngine.muteDetectionForMs(650L)
                audioEngine.playSuccessChime()
                triggerCompatibleHaptic(context)
                if (firstTimeForString) {
                    OpsTelemetryClient.track(
                        "tuner_string_locked",
                        mapOf(
                            "tuning_id" to selectedTuningId,
                            "string_num" to res.matchedString,
                            "note" to res.note,
                            "time_to_lock_ms" to res.timeToLockMs,
                            "octave_jump_count" to res.octaveJumpCount
                        )
                    )
                }
            }
        }
    }

    fun pluckReferenceString(st: TuningStringItem) {
        val shiftedMidi = VirtualGuitarEngine.midiForStringFret(st.midi, 0, curCapo)
        val noteName = if (curCapo > 0) VirtualGuitarEngine.midiToNoteName(shiftedMidi) else st.note
        val exactFreq = computeCalibratedTargetHz(st.midi, curCapo, curA4Hz)
        val freq = formatDisplayHz(exactFreq)
        activeString = st.stringNum
        displayNote = noteName
        targetHz = freq
        val now = System.currentTimeMillis()
        stringPluckTimes[st.stringNum] = now
        dspEngine.muteDetectionForMs(1500L)
        val warmth = when (selectedInstrument) {
            InstrumentPreset.NYLON_GUITAR -> 0.28
            InstrumentPreset.UKULELE -> 0.24
            InstrumentPreset.BASS -> 0.38
            else -> 0.20
        }
        audioEngine.pluckReferenceFrequency(
            stringNum = st.stringNum,
            freqHz = exactFreq,
            durationSec = 2.05,
            gain = 0.46,
            warmth = warmth,
            isBass = selectedInstrument.isBass
        )
        triggerCompatibleHaptic(context)
        OpsTelemetryClient.trackFirstSoundIfNeeded("tuner_reference_pluck")
        OpsTelemetryClient.track(
            "reference_pluck",
            mapOf(
                "instrument_id" to selectedInstrument.id,
                "tuning_id" to selectedTuningId,
                "capo" to curCapo,
                "a4_hz" to curA4Hz,
                "string_num" to st.stringNum,
                "note" to noteName
            )
        )
        statusHint = context.getString(
            R.string.tuner_pluck_ref_fmt,
            localizedInstrumentLabel(context, selectedInstrument),
            st.stringNum,
            noteName,
            freq.toString()
        )
    }

    fun startMicCapture() {
        dspEngine.a4Hz = curA4Hz.toDouble()
        dspEngine.setSensitivityMode(curSensitivityMode)
        val ok = audioEngine.startMicrophoneStream(
            sr = 22050,
            onError = {
                isListening = false
                statusHint = context.getString(R.string.tuner_mic_interrupted)
            }
        ) { buf, len ->
            val m = latestMode
            val act = latestActiveString
            val a4 = latestA4
            if (dspEngine.a4Hz != a4.toDouble()) {
                dspEngine.a4Hz = a4.toDouble()
            }
            val curTargets = latestDspTargets
            val locked = if (m == "manual") act else null
            val out = dspEngine.pushPcm16(buf, len, curTargets, locked)
            if (out != null && !out.silent) {
                mainHandler.post {
                    applyPitchResult(out)
                }
            }
        }
        isListening = ok
        if (ok) {
            micPermissionDenied = false
        }
        statusHint = if (ok) {
            context.getString(R.string.tuner_listening_status)
        } else {
            context.getString(R.string.tuner_mic_unavailable)
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        OpsTelemetryClient.track("mic_permission_result", mapOf("granted" to granted))
        if (granted) {
            micPermissionDenied = false
            startMicCapture()
        } else {
            micPermissionDenied = true
            statusHint = context.getString(R.string.tuner_mic_denied_hint)
        }
    }

    val latestUserManuallyPaused by rememberUpdatedState(curUserManuallyPaused)
    val latestIsListening by rememberUpdatedState(isListening)
    val latestIsActiveForeground by rememberUpdatedState(isActiveForeground)

    // Auto-start listening once the splash overlay is dismissed and mic permission is granted.
    LaunchedEffect(isActiveForeground, curUserManuallyPaused) {
        if (!isActiveForeground) return@LaunchedEffect
        val hasPerm = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (com.guitatuna.app.core.UsabilityPolicy.shouldAutoStartMic(hasPerm, curUserManuallyPaused) && !isListening) {
            startMicCapture()
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> {
                    if (latestIsListening) {
                        audioEngine.stopMicrophoneStream()
                        isListening = false
                        statusHint = context.getString(R.string.tuner_mic_paused_bg)
                    }
                }
                Lifecycle.Event.ON_RESUME -> {
                    val hasPerm = ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.RECORD_AUDIO
                    ) == PackageManager.PERMISSION_GRANTED
                    if (latestIsActiveForeground &&
                        com.guitatuna.app.core.UsabilityPolicy.shouldAutoStartMic(hasPerm, latestUserManuallyPaused) &&
                        !latestIsListening
                    ) {
                        startMicCapture()
                    }
                }
                else -> Unit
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
            audioEngine.stopMicrophoneStream()
        }
    }

    val tuningStrings = currentTuning?.strings.orEmpty()
    val validNumsForUi = tuningStrings.map { it.stringNum }.toSet()
    val totalStringCount = tuningStrings.size
    val tunedStringCount = tuningStrings.count { curTunedMap[it.stringNum] == true && !completionTracker.isStringStale(it.stringNum) }
    val remainingStrings = tuningStrings.filter { curTunedMap[it.stringNum] != true || completionTracker.isStringStale(it.stringNum) }
    val isTuningCompleted = totalStringCount > 0 && completionTracker.isComplete(validNumsForUi)

    val filteredTunings = remember(tunings, selectedInstrument) {
        tunings.filter { it.instrument == selectedInstrument.instrumentKey }.ifEmpty { tunings }
    }

    if (showInstrumentPicker) {
        Dialog(
            onDismissRequest = { showInstrumentPicker = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(DaishuLuthierPalette.EbonyBg)
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                SubPageTopBar(
                    title = stringResource(R.string.tuner_picker_title),
                    onBack = { showInstrumentPicker = false }
                )
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = spec.horizontalPadding, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text(
                        text = stringResource(R.string.tuner_picker_instrument_heading),
                        color = DaishuLuthierPalette.NickelMuted,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                    MenuSectionGroup {
                        InstrumentPreset.entries.forEachIndexed { idx, preset ->
                            if (idx > 0) MenuDivider()
                            val sel = selectedInstrument == preset
                            MenuRowItem(
                                icon = "",
                                title = localizedInstrumentLabel(context, preset),
                                titleColor = if (sel) DaishuLuthierPalette.MapleHoney else DaishuLuthierPalette.IvoryPrimary,
                                trailingText = if (sel) "✓" else null,
                                trailingColor = DaishuLuthierPalette.PineBright,
                                showChevron = false,
                                leadingContent = {
                                    DaishuInstrumentGlyph(
                                        instrumentKey = preset.id,
                                        tint = if (sel) DaishuLuthierPalette.MapleHoney else DaishuLuthierPalette.NickelSilver
                                    )
                                }
                            ) {
                                selectedInstrument = preset
                                if (preset.timbreMode > 0) {
                                    audioEngine.setGuitarTimbreMode(preset.timbreMode)
                                }
                                if (currentTuning?.instrument != preset.instrumentKey) {
                                    onTuningSelected(preset.defaultTuningId)
                                } else {
                                    val first = currentTuning.strings.firstOrNull()
                                    if (first != null) {
                                        statusHint = context.getString(
                                            R.string.tuner_switched_inst_fmt,
                                            localizedInstrumentLabel(context, preset),
                                            currentTuning.name
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Text(
                        text = stringResource(R.string.tuner_picker_tuning_heading),
                        color = DaishuLuthierPalette.NickelMuted,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                    MenuSectionGroup {
                        filteredTunings.forEachIndexed { idx, preset ->
                            if (idx > 0) MenuDivider()
                            val sel = preset.id == selectedTuningId
                            val preferEnPicker = context.resources.configuration.locales[0].language != "zh"
                            val isCustom = preset.id.startsWith("custom_")
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(modifier = Modifier.weight(1f)) {
                                    MenuRowItem(
                                        icon = if (sel) "✓" else if (isCustom) "★" else "•",
                                        title = CatalogLocalization.tuningName(preset, preferEnPicker),
                                        titleColor = if (sel) DaishuLuthierPalette.PineBright else DaishuLuthierPalette.IvoryPrimary,
                                        showChevron = false
                                    ) {
                                        onTuningSelected(preset.id)
                                        showInstrumentPicker = false
                                    }
                                }
                                if (isCustom) {
                                    Text(
                                        text = "×",
                                        fontSize = 18.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = DaishuLuthierPalette.VermilionBright,
                                        modifier = Modifier
                                            .clickable {
                                                com.guitatuna.app.core.CustomTuningStore.deletePreset(context, preset.id)
                                                onTuningsReloaded()
                                                if (selectedTuningId == preset.id) {
                                                    onTuningSelected("guitar_standard")
                                                }
                                            }
                                            .padding(horizontal = 16.dp, vertical = 10.dp)
                                    )
                                }
                            }
                        }
                        MenuDivider()
                        MenuRowItem(
                            icon = "＋",
                            title = stringResource(R.string.tuner_custom_add_btn),
                            titleColor = DaishuLuthierPalette.MapleHoney,
                            showChevron = false
                        ) {
                            val baseMidis = currentTuning?.strings?.sortedByDescending { it.stringNum }?.map { it.midi }
                                ?: listOf(40, 45, 50, 55, 59, 64)
                            customTuningMidis = baseMidis
                            customTuningName = ""
                            showCustomTuningDialog = true
                        }
                    }
                }
            }
        }
    }

    if (showCustomTuningDialog) {
        val instKey = when {
            currentTuning?.instrument == "ukulele" -> "ukulele"
            currentTuning?.instrument == "bass" -> "bass"
            else -> "guitar"
        }
        val previewPreset = remember(instKey, customTuningName, customTuningMidis) {
            com.guitatuna.app.core.CustomTuningStore.createCustomTuning(
                instrument = instKey,
                displayNameZh = customTuningName.trim().ifEmpty { "自定义调弦" },
                displayNameEn = customTuningName.trim(),
                midiNotes = customTuningMidis
            )
        }
        val validation = remember(previewPreset) {
            com.guitatuna.app.core.CustomTuningStore.validateCustomTuning(previewPreset)
        }
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showCustomTuningDialog = false },
            containerColor = DaishuLuthierPalette.EbonyCard,
            title = {
                Text(stringResource(R.string.tuner_custom_dialog_title), color = DaishuLuthierPalette.IvoryPrimary, fontWeight = FontWeight.Bold)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    androidx.compose.material3.OutlinedTextField(
                        value = customTuningName,
                        onValueChange = { customTuningName = it },
                        singleLine = true,
                        label = { Text(stringResource(R.string.tuner_custom_name_label)) },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = DaishuLuthierPalette.IvoryPrimary,
                            unfocusedTextColor = DaishuLuthierPalette.IvoryPrimary,
                            focusedBorderColor = DaishuLuthierPalette.MapleHoney,
                            unfocusedBorderColor = DaishuLuthierPalette.MapleSeam,
                            focusedLabelColor = DaishuLuthierPalette.MapleHoney,
                            unfocusedLabelColor = DaishuLuthierPalette.NickelMuted,
                            cursorColor = DaishuLuthierPalette.MapleHoney
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                    customTuningMidis.forEachIndexed { idx, midiVal ->
                        val sNum = customTuningMidis.size - idx
                        val noteName = VirtualGuitarEngine.midiToNoteName(midiVal)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("S$sNum", color = DaishuLuthierPalette.NickelMuted, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "−",
                                    color = DaishuLuthierPalette.IvoryPrimary,
                                    fontSize = 18.sp,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(DaishuLuthierPalette.EbonyElevated)
                                        .clickable {
                                            val next = customTuningMidis.toMutableList()
                                            next[idx] = (midiVal - 1).coerceIn(24, 88)
                                            customTuningMidis = next
                                        }
                                        .padding(horizontal = 12.dp, vertical = 4.dp)
                                )
                                Text(noteName, color = DaishuLuthierPalette.PineBright, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
                                Text(
                                    text = "+",
                                    color = DaishuLuthierPalette.IvoryPrimary,
                                    fontSize = 18.sp,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(DaishuLuthierPalette.EbonyElevated)
                                        .clickable {
                                            val next = customTuningMidis.toMutableList()
                                            next[idx] = (midiVal + 1).coerceIn(24, 88)
                                            customTuningMidis = next
                                        }
                                        .padding(horizontal = 12.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                    validation.warning?.let { warn ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            DaishuAlertGlyph(tint = DaishuLuthierPalette.AmberBright)
                            Text(text = warn, color = DaishuLuthierPalette.AmberBright, fontSize = 12.sp)
                        }
                    }
                }
            },
            confirmButton = {
                androidx.compose.material3.TextButton(
                    enabled = validation.isValid,
                    onClick = {
                        com.guitatuna.app.core.CustomTuningStore.upsertPreset(context, previewPreset)
                        onTuningsReloaded()
                        onTuningSelected(previewPreset.id)
                        showCustomTuningDialog = false
                        showInstrumentPicker = false
                        Toast.makeText(context, context.getString(R.string.tuner_custom_saved_toast), Toast.LENGTH_SHORT).show()
                    }
                ) {
                    Text(stringResource(R.string.tuner_custom_save_btn), color = DaishuLuthierPalette.PineBright, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { showCustomTuningDialog = false }) {
                    Text(stringResource(R.string.common_cancel), color = DaishuLuthierPalette.NickelMuted)
                }
            }
        )
    }

    if (showAdvancedSettings) {
        Dialog(
            onDismissRequest = { showAdvancedSettings = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(DaishuLuthierPalette.EbonyBg)
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                SubPageTopBar(
                    title = stringResource(R.string.tuner_settings_page_title),
                    onBack = { showAdvancedSettings = false }
                )
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = spec.horizontalPadding, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    MenuSectionGroup {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.tuner_settings_mode_label),
                                color = DaishuLuthierPalette.IvoryPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                listOf(
                                    "auto" to R.string.tuner_mode_auto,
                                    "manual" to R.string.tuner_mode_manual,
                                    "chromatic" to R.string.tuner_mode_chromatic
                                ).forEach { (key, labelRes) ->
                                    val selected = curMode == key
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .weight(1f)
                                            .defaultMinSize(minHeight = 44.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(if (selected) DaishuLuthierPalette.MapleHoney else DaishuLuthierPalette.EbonyElevated)
                                            .clickable(role = Role.Button) {
                                                setMode(key)
                                                dspEngine.reset()
                                            }
                                            .padding(horizontal = 8.dp, vertical = 8.dp)
                                    ) {
                                        Text(
                                            text = stringResource(labelRes),
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (selected) DaishuLuthierPalette.EbonyInk else DaishuLuthierPalette.NickelSilver,
                                            textAlign = TextAlign.Center
                                        )
                                    }
                                }
                            }
                        }
                    }

                    MenuSectionGroup {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.tuner_settings_capo_label),
                                color = DaishuLuthierPalette.IvoryPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(DaishuLuthierPalette.EbonyWell)
                                    .border(
                                        1.dp,
                                        if (curCapo > 0) DaishuLuthierPalette.AmberFill else DaishuLuthierPalette.MapleSeam,
                                        RoundedCornerShape(8.dp)
                                    )
                                    .padding(horizontal = 4.dp, vertical = 2.dp)
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .clickable(role = Role.Button) { setCapo(curCapo - 1) }
                                ) {
                                    Text(
                                        text = "−",
                                        color = DaishuLuthierPalette.AmberBright,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Text(
                                    text = if (curCapo == 0) {
                                        stringResource(R.string.tuner_capo_open)
                                    } else {
                                        stringResource(R.string.tuner_capo_fret, curCapo)
                                    },
                                    color = if (curCapo > 0) DaishuLuthierPalette.AmberBright else DaishuLuthierPalette.NickelSilver,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 6.dp)
                                )
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .clickable(role = Role.Button) { setCapo(curCapo + 1) }
                                ) {
                                    Text(
                                        text = "+",
                                        color = DaishuLuthierPalette.AmberBright,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                        MenuDivider(startIndent = 16.dp)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.tuner_settings_a4_label),
                                color = DaishuLuthierPalette.IvoryPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(DaishuLuthierPalette.EbonyWell)
                                    .border(1.dp, DaishuLuthierPalette.MapleSeam, RoundedCornerShape(8.dp))
                                    .padding(horizontal = 4.dp, vertical = 2.dp)
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .clickable(role = Role.Button) {
                                            val nextA4 = (curA4Hz - 1).coerceIn(415, 465)
                                            setA4Hz(nextA4)
                                            dspEngine.a4Hz = nextA4.toDouble()
                                        }
                                ) {
                                    Text(
                                        text = "−",
                                        color = DaishuLuthierPalette.PineBright,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Text(
                                    text = "${curA4Hz}Hz",
                                    color = DaishuLuthierPalette.NickelSilver,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 6.dp)
                                )
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .clickable(role = Role.Button) {
                                            val nextA4 = (curA4Hz + 1).coerceIn(415, 465)
                                            setA4Hz(nextA4)
                                            dspEngine.a4Hz = nextA4.toDouble()
                                        }
                                ) {
                                    Text(
                                        text = "+",
                                        color = DaishuLuthierPalette.PineBright,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }

                    MenuSectionGroup {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                                Text(
                                    text = stringResource(R.string.tuner_settings_new_string_label),
                                    color = DaishuLuthierPalette.IvoryPrimary,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = stringResource(R.string.tuner_settings_new_string_sub),
                                    color = DaishuLuthierPalette.NickelMuted,
                                    fontSize = 12.sp
                                )
                            }
                            Switch(
                                checked = curNewStringMode,
                                onCheckedChange = { setNewStringMode(it) }
                            )
                        }
                        MenuDivider(startIndent = 16.dp)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                                Text(
                                    text = stringResource(R.string.tuner_settings_sustain_label),
                                    color = DaishuLuthierPalette.IvoryPrimary,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = stringResource(R.string.tuner_settings_sustain_sub),
                                    color = DaishuLuthierPalette.NickelMuted,
                                    fontSize = 12.sp
                                )
                            }
                            Switch(
                                checked = curShowPitchTracePanel,
                                onCheckedChange = { on ->
                                    setShowPitchTracePanel(on)
                                    if (on) setPitchTrainMode(true)
                                    pitchDrillRecorded = false
                                }
                            )
                        }
                    }

                    MenuSectionGroup {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.tuner_sens_label),
                                color = DaishuLuthierPalette.IvoryPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                listOf(
                                    0 to R.string.tuner_sens_standard,
                                    1 to R.string.tuner_sens_noisy,
                                    2 to R.string.tuner_sens_soft
                                ).forEach { (sVal, sRes) ->
                                    val selected = curSensitivityMode == sVal
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .weight(1f)
                                            .defaultMinSize(minHeight = 44.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(if (selected) DaishuLuthierPalette.MapleHoney else DaishuLuthierPalette.EbonyElevated)
                                            .clickable(role = Role.Button) {
                                                setSensitivityMode(sVal)
                                                dspEngine.setSensitivityMode(sVal)
                                            }
                                            .padding(horizontal = 8.dp, vertical = 8.dp)
                                    ) {
                                        Text(
                                            text = stringResource(sRes),
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (selected) DaishuLuthierPalette.EbonyInk else DaishuLuthierPalette.NickelSilver,
                                            textAlign = TextAlign.Center
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showMicPrePrompt) {
        AlertDialog(
            onDismissRequest = { showMicPrePrompt = false },
            containerColor = DaishuLuthierPalette.EbonyCard,
            titleContentColor = DaishuLuthierPalette.IvoryPrimary,
            textContentColor = DaishuLuthierPalette.NickelSilver,
            title = { Text(stringResource(R.string.tuner_mic_dialog_title)) },
            text = {
                Text(
                    stringResource(R.string.tuner_mic_dialog_body),
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showMicPrePrompt = false
                    permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }) {
                    Text(stringResource(R.string.tuner_mic_dialog_allow), color = DaishuLuthierPalette.PineBright, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showMicPrePrompt = false }) {
                    Text(stringResource(R.string.tuner_mic_dialog_deny), color = DaishuLuthierPalette.NickelMuted)
                }
            }
        )
    }

    val latestTuningStrings by rememberUpdatedState(tuningStrings)
    val latestPluckRef by rememberUpdatedState<(TuningStringItem) -> Unit>({ st -> pluckReferenceString(st) })
    val latestActiveStrForSwipe by rememberUpdatedState(activeString)
    val swipeThresholdPx = with(LocalDensity.current) { 64.dp.toPx() }

    // 提取表盘子组件与控制面板子组件：手机零滚动单列 & 折叠屏/平板/横屏双栏自适应排版
    val gaugeCard: @Composable (Modifier) -> Unit = { mod ->
        val overTensionArcActive = overTension || (!idleGauge && cents >= 15)
        Column(
            modifier = mod
                .clip(RoundedCornerShape(14.dp))
                .background(DaishuLuthierPalette.EbonyCard)
                .border(
                    width = 1.dp,
                    color = if (overTension) DaishuLuthierPalette.VermilionDanger else DaishuLuthierPalette.MapleSeam,
                    shape = RoundedCornerShape(14.dp)
                )
                .padding(
                    horizontal = if (spec.isCompactHeight) 10.dp else 14.dp,
                    vertical = if (spec.isCompactHeight) 8.dp else 12.dp
                ),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Swipe-to-step string gesture restricted to the dial zone so CTA/Reset never trigger it
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .heightIn(min = 92.dp, max = if (spec.isTwoPaneTuner) 220.dp else 188.dp)
                    .pointerInput(currentTuning?.id, swipeThresholdPx) {
                        detectHorizontalDragGestures(
                            onDragStart = { cardDragAccum = 0f },
                            onDragEnd = { cardDragAccum = 0f },
                            onDragCancel = { cardDragAccum = 0f },
                            onHorizontalDrag = { _, dragAmount ->
                                cardDragAccum += dragAmount
                                val list = latestTuningStrings
                                if (list.size > 1 && abs(cardDragAccum) >= swipeThresholdPx) {
                                    val curIdx = list.indexOfFirst { it.stringNum == latestActiveStrForSwipe }.coerceAtLeast(0)
                                    val step = if (cardDragAccum < 0f) 1 else -1
                                    val nextIdx = (curIdx + step + list.size) % list.size
                                    cardDragAccum = 0f
                                    latestPluckRef(list[nextIdx])
                                }
                            }
                        )
                    }
            ) {
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .semantics { contentDescription = a11yGaugeAnnouncement }
                ) {
                    val w = size.width
                    val h = size.height
                    val cx = w / 2f
                    val cy = h - 10f
                    val radius = min(w * 0.42f, (h - 16f).coerceAtLeast(48f))

                    // Track arc (-50c .. +50c)
                    drawArc(
                        color = DaishuLuthierPalette.EbonyElevated,
                        startAngle = 194.4f,
                        sweepAngle = 151.2f,
                        useCenter = false,
                        topLeft = Offset(cx - radius, cy - radius),
                        size = Size(radius * 2, radius * 2),
                        style = Stroke(width = 16f, cap = StrokeCap.Round)
                    )

                    // Built-in +15c .. +50c vermilion over-tension danger arc
                    drawArc(
                        color = if (overTensionArcActive) {
                            DaishuLuthierPalette.VermilionBright
                        } else {
                            DaishuLuthierPalette.VermilionDanger.copy(alpha = 0.62f)
                        },
                        startAngle = 292.7f,
                        sweepAngle = 52.9f,
                        useCenter = false,
                        topLeft = Offset(cx - radius, cy - radius),
                        size = Size(radius * 2, radius * 2),
                        style = Stroke(
                            width = if (overTensionArcActive) 20f else 14f,
                            cap = StrokeCap.Round
                        )
                    )

                    // Center pine in-tune sweet spot (-4c .. +4c)
                    drawArc(
                        color = if (inTune) DaishuLuthierPalette.PineBright else DaishuLuthierPalette.PineInTune.copy(alpha = 0.60f),
                        startAngle = 264f,
                        sweepAngle = 12f,
                        useCenter = false,
                        topLeft = Offset(cx - radius, cy - radius),
                        size = Size(radius * 2, radius * 2),
                        style = Stroke(width = if (inTune) 22f else 16f, cap = StrokeCap.Round)
                    )

                    for (c in -50..50 step 10) {
                        val rad = (1.5 * PI) + (c / 50.0) * (0.42 * PI)
                        val innerR = if (c == 0) radius - 22f else radius - 13f
                        val outerR = radius + 6f
                        val tickColor = when {
                            c == 0 -> DaishuLuthierPalette.PineBright
                            c >= 20 -> DaishuLuthierPalette.VermilionBright.copy(alpha = 0.85f)
                            else -> DaishuLuthierPalette.MapleSeam
                        }
                        drawLine(
                            color = tickColor,
                            start = Offset(
                                cx + (cos(rad) * innerR).toFloat(),
                                cy + (sin(rad) * innerR).toFloat()
                            ),
                            end = Offset(
                                cx + (cos(rad) * outerR).toFloat(),
                                cy + (sin(rad) * outerR).toFloat()
                            ),
                            strokeWidth = if (c == 0) 4.5f else 2.5f
                        )
                    }

                    // Oil-damped nickel-silver luthier needle
                    if (!idleGauge) {
                        val clamped = animatedCents.coerceIn(-50f, 50f)
                        val needleRad = (1.5 * PI) + (clamped / 50.0) * (0.42 * PI)
                        val needleColor = when {
                            isLocked || inTune -> DaishuLuthierPalette.PineBright
                            overTension || clamped >= 15f -> DaishuLuthierPalette.VermilionBright
                            clamped <= -15f -> DaishuLuthierPalette.AmberBright
                            else -> DaishuLuthierPalette.NickelSilver
                        }
                        drawLine(
                            color = needleColor,
                            start = Offset(cx, cy),
                            end = Offset(
                                cx + (cos(needleRad) * (radius - 18f)).toFloat(),
                                cy + (sin(needleRad) * (radius - 18f)).toFloat()
                            ),
                            strokeWidth = 6.5f,
                            cap = StrokeCap.Round
                        )
                    }
                    // Nickel-silver hardware pivot ring (distinct from MakamTuner brass cap)
                    drawCircle(color = DaishuLuthierPalette.NickelSilver, radius = 9.5f, center = Offset(cx, cy))
                    drawCircle(color = DaishuLuthierPalette.EbonyCard, radius = 4.2f, center = Offset(cx, cy))
                }

                // Optional pitch trace strip overlaid compactly at bottom of gauge area (zero extra height)
                if (curShowPitchTracePanel && !spec.isCompactHeight) {
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(DaishuLuthierPalette.EbonyWell.copy(alpha = 0.90f))
                            .border(1.dp, DaishuLuthierPalette.MapleSeamSubtle, RoundedCornerShape(8.dp))
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf(
                                    false to stringResource(R.string.tuner_pitch_trace_tab),
                                    true to stringResource(R.string.tuner_sustain_train_tab)
                                ).forEach { (isTrain, lbl) ->
                                    val active = curPitchTrainMode == isTrain
                                    Text(
                                        text = lbl,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (active) DaishuLuthierPalette.EbonyInk else DaishuLuthierPalette.NickelMuted,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(5.dp))
                                            .background(if (active) DaishuLuthierPalette.MapleHoney else DaishuLuthierPalette.EbonyCard)
                                            .clickable(role = Role.Button) {
                                                setPitchTrainMode(isTrain)
                                                pitchDrillRecorded = false
                                            }
                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            if (!idleGauge) {
                                Text(
                                    text = when {
                                        stabilityPct < 0 -> stringResource(R.string.tuner_measuring)
                                        curPitchTrainMode && stabilityPct >= 85 ->
                                            stringResource(R.string.tuner_sustain_steady_fmt, stabilityPct)
                                        else -> stringResource(R.string.tuner_stability_fmt, stabilityPct)
                                    },
                                    fontSize = 11.sp,
                                    color = if (stabilityPct >= 85) DaishuLuthierPalette.PineBright else DaishuLuthierPalette.AmberBright,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        Canvas(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(26.dp)
                        ) {
                            val midY = size.height / 2f
                            if (curPitchTrainMode) {
                                val bandHalf = (5f / 50f) * (midY - 2f)
                                drawRect(
                                    color = DaishuLuthierPalette.PineTint,
                                    topLeft = Offset(0f, midY - bandHalf),
                                    size = Size(size.width, bandHalf * 2f)
                                )
                            }
                            drawLine(
                                color = DaishuLuthierPalette.PineInTune.copy(alpha = 0.55f),
                                start = Offset(0f, midY),
                                end = Offset(size.width, midY),
                                strokeWidth = 2f
                            )
                            if (centHistory.size >= 2) {
                                val stepX = size.width / 71f
                                var prevX = 0f
                                var prevY = midY - (centHistory[0].coerceIn(-50f, 50f) / 50f) * (midY - 2f)
                                for (i in 1 until centHistory.size) {
                                    val curX = i * stepX
                                    val curY = midY - (centHistory[i].coerceIn(-50f, 50f) / 50f) * (midY - 2f)
                                    val lineCol = if (abs(centHistory[i]) <= 4f) DaishuLuthierPalette.PineBright else DaishuLuthierPalette.MapleHoney
                                    drawLine(
                                        color = lineCol,
                                        start = Offset(prevX, prevY),
                                        end = Offset(curX, curY),
                                        strokeWidth = 3f,
                                        cap = StrokeCap.Round
                                    )
                                    prevX = curX
                                    prevY = curY
                                }
                            }
                        }
                    }
                }
            }

            // Hero 64–72sp note readout for 70–80cm music-stand visibility
            Text(
                text = displayNote,
                fontSize = spec.tunerNoteFontSp.sp,
                lineHeight = (spec.tunerNoteFontSp + 2).sp,
                fontWeight = FontWeight.Black,
                maxLines = 1,
                color = when {
                    inTune -> DaishuLuthierPalette.PineBright
                    overTension -> DaishuLuthierPalette.VermilionBright
                    else -> DaishuLuthierPalette.IvoryPrimary
                }
            )

            if (showAdvancedSettings || curShowPitchTracePanel) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "${if (cents > 0) "+$cents" else "$cents"} cents",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (inTune) DaishuLuthierPalette.PineBright else DaishuLuthierPalette.AmberBright,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(DaishuLuthierPalette.EbonyWell)
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                    Text(
                        text = if (currentHz > 0) {
                            stringResource(R.string.tuner_target_hz_fmt, currentHz, targetHz)
                        } else {
                            stringResource(R.string.tuner_waiting_pluck)
                        },
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = DaishuLuthierPalette.NickelSilver
                    )
                }
            }

            Spacer(modifier = Modifier.height(if (spec.isCompactHeight) 2.dp else 4.dp))

            // Mutually exclusive single-line status / safety slot (zero stacked overflow)
            if (safetyAssessment.level != TunerSafetyAlertLevel.SAFE) {
                val safetyBgColor = when (safetyAssessment.level) {
                    TunerSafetyAlertLevel.DANGER_OVER_TARGET -> DaishuLuthierPalette.VermilionSurface
                    else -> DaishuLuthierPalette.CautionSurface
                }
                val safetyBorderColor = when (safetyAssessment.level) {
                    TunerSafetyAlertLevel.DANGER_OVER_TARGET -> DaishuLuthierPalette.VermilionDanger
                    else -> DaishuLuthierPalette.AmberFill
                }
                val safetyTitleColor = when (safetyAssessment.level) {
                    TunerSafetyAlertLevel.DANGER_OVER_TARGET -> DaishuLuthierPalette.VermilionBright
                    else -> DaishuLuthierPalette.AmberBright
                }
                val (safetyTitle, safetyDir, safetyBody) = localizedSafetyCopy(safetyAssessment)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(9.dp))
                        .background(safetyBgColor)
                        .border(1.dp, safetyBorderColor, RoundedCornerShape(9.dp))
                        .padding(horizontal = 10.dp, vertical = if (spec.isCompactHeight) 4.dp else 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "$safetyTitle · $safetyDir",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = safetyTitleColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                    if (safetyAssessment.level == TunerSafetyAlertLevel.DANGER_OVER_TARGET && !spec.isCompactHeight) {
                        Text(
                            text = safetyBody,
                            fontSize = 12.sp,
                            color = DaishuLuthierPalette.IvoryPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                Text(
                    text = statusHint,
                    fontSize = if (spec.isCompactHeight) 15.sp else 17.sp,
                    fontWeight = FontWeight.ExtraBold,
                    lineHeight = if (spec.isCompactHeight) 20.sp else 22.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    color = when {
                        inTune -> DaishuLuthierPalette.PineBright
                        overTension -> DaishuLuthierPalette.VermilionBright
                        else -> DaishuLuthierPalette.IvoryPrimary
                    }
                )
            }

            // In-place bottom progress / completion row (replaces beginner cue without adding height)
            if (curMode != "chromatic" && totalStringCount > 0) {
                Spacer(modifier = Modifier.height(if (spec.isCompactHeight) 4.dp else 8.dp))
                if (isTuningCompleted) {
                    val rp = learnerState.resumePointer
                    val resumeSong = rp?.let { ptr -> songs.firstOrNull { it.id == ptr.songId } }
                    val starterSong = resumeSong
                        ?: songs.firstOrNull { it.id == "pd_exp_three_chord_campfire" }
                        ?: songs.firstOrNull()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(DaishuLuthierPalette.PineTint)
                            .border(1.dp, DaishuLuthierPalette.PineInTune, RoundedCornerShape(10.dp))
                            .padding(horizontal = 10.dp, vertical = if (spec.isCompactHeight) 5.dp else 7.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.tuner_all_tuned_title, totalStringCount),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = DaishuLuthierPalette.PineBright,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(0.95f)
                        )
                        if (starterSong != null) {
                            val primaryCta = if (resumeSong != null) {
                                stringResource(R.string.tuner_continue_last_fmt, resumeSong.title)
                            } else {
                                stringResource(R.string.tuner_start_1min_cta)
                            }
                            Text(
                                text = primaryCta,
                                color = DaishuLuthierPalette.EbonyInk,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .weight(1.05f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(DaishuLuthierPalette.PineBright)
                                    .clickable(role = Role.Button) {
                                        val cfg = if (resumeSong != null) {
                                            PracticeLaunchConfig(
                                                entry = "tuner_complete_resume",
                                                initialSectionId = rp.sectionId,
                                                initialSpeed = rp.nextSuggestedBpmRatio,
                                                initialTranspose = rp.transposeSemitones,
                                                initialSimplify = rp.simplifyBarre,
                                                initialMode = rp.lastMode
                                            )
                                        } else {
                                            PracticeLaunchConfig(
                                                entry = "tuner_complete_1min",
                                                initialSpeed = 0.75,
                                                initialMode = PracticeMode.WAIT
                                            )
                                        }
                                        onOpenSongWithConfig(starterSong, cfg)
                                    }
                                    .padding(horizontal = 8.dp, vertical = 7.dp)
                            )
                        }
                        if (spec.isTwoPaneTuner) {
                            Text(
                                text = stringResource(R.string.tuner_open_virtual_secondary),
                                color = DaishuLuthierPalette.IvoryPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                modifier = Modifier
                                    .wrapContentWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(DaishuLuthierPalette.EbonyElevated)
                                    .border(1.dp, DaishuLuthierPalette.MapleSeam, RoundedCornerShape(8.dp))
                                    .clickable(role = Role.Button) {
                                        onOpenVirtualGuitar(selectedInstrument, selectedTuningId, curCapo)
                                    }
                                    .padding(horizontal = 9.dp, vertical = 7.dp)
                            )
                        }
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .wrapContentWidth()
                                .defaultMinSize(minWidth = 40.dp, minHeight = 32.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(DaishuLuthierPalette.EbonyElevated)
                                .clickable(role = Role.Button) { resetTunerRound() }
                                .padding(horizontal = 8.dp, vertical = 5.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.tuner_reset_btn),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                color = DaishuLuthierPalette.NickelSilver
                            )
                        }
                    }
                } else {
                    val nextTargetStr = remainingStrings.firstOrNull()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(DaishuLuthierPalette.EbonyWell)
                            .border(1.dp, DaishuLuthierPalette.MapleSeamSubtle, RoundedCornerShape(10.dp))
                            .padding(horizontal = 10.dp, vertical = if (spec.isCompactHeight) 5.dp else 7.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val promptText = when {
                            tunedStringCount == 0 && nextTargetStr != null -> {
                                val shiftedM = VirtualGuitarEngine.midiForStringFret(nextTargetStr.midi, 0, curCapo)
                                val noteLabel = if (curCapo > 0) VirtualGuitarEngine.midiToNoteName(shiftedM) else nextTargetStr.note
                                stringResource(R.string.tuner_beginner_pluck_thickest, nextTargetStr.stringNum, noteLabel)
                            }
                            nextTargetStr != null -> {
                                val shiftedM = VirtualGuitarEngine.midiForStringFret(nextTargetStr.midi, 0, curCapo)
                                val noteLabel = if (curCapo > 0) VirtualGuitarEngine.midiToNoteName(shiftedM) else nextTargetStr.note
                                stringResource(R.string.tuner_next_string_prompt, nextTargetStr.stringNum, noteLabel)
                            }
                            else -> ""
                        }
                        Text(
                            text = promptText,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = DaishuLuthierPalette.IvoryPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "$tunedStringCount/$totalStringCount",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = DaishuLuthierPalette.PineBright,
                            modifier = Modifier
                                .clip(RoundedCornerShape(7.dp))
                                .background(DaishuLuthierPalette.PineTint)
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                        if (tunedStringCount > 0) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .defaultMinSize(minWidth = 40.dp, minHeight = 32.dp)
                                    .clip(RoundedCornerShape(7.dp))
                                    .background(DaishuLuthierPalette.EbonyElevated)
                                    .clickable(role = Role.Button) { resetTunerRound() }
                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.tuner_reset_btn),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = DaishuLuthierPalette.NickelSilver
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Zero-scroll single-screen root layout
    val hasNonDefaultSetting = curCapo > 0 || curA4Hz != 440 || curMode != "auto" || curNewStringMode
    val preferEnHeader = context.resources.configuration.locales[0].language != "zh"
    val activeTuningShort = currentTuning?.let { CatalogLocalization.tuningName(it, preferEnHeader) }.orEmpty()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DaishuLuthierPalette.EbonyBg)
            .padding(
                horizontal = spec.horizontalPadding,
                vertical = if (spec.isCompactHeight) 6.dp else 10.dp
            ),
        verticalArrangement = Arrangement.spacedBy(if (spec.isCompactHeight) 6.dp else 8.dp)
    ) {
        // 1. Merged single-row luthier top chrome (Instrument pill + Mic toggle + Settings gear)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 44.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = 44.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(DaishuLuthierPalette.EbonyCard)
                    .border(1.dp, DaishuLuthierPalette.MapleSeam, RoundedCornerShape(10.dp))
                    .clickable(role = Role.Button) { showInstrumentPicker = true }
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                DaishuInstrumentGlyph(
                    instrumentKey = selectedInstrument.id,
                    tint = DaishuLuthierPalette.MapleHoney,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "${localizedInstrumentLabel(context, selectedInstrument)} · $activeTuningShort",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = DaishuLuthierPalette.IvoryPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "▾",
                    fontSize = 13.sp,
                    color = DaishuLuthierPalette.MapleHoney
                )
            }

            // Mic toggle pill (becomes App Settings action when denied — no extra banner stacked)
            val isDeniedAction = micPermissionDenied && !isListening
            Row(
                modifier = Modifier
                    .defaultMinSize(minHeight = 44.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(
                        when {
                            isDeniedAction -> DaishuLuthierPalette.CautionSurface
                            isListening -> DaishuLuthierPalette.PineTint
                            else -> DaishuLuthierPalette.MapleHoney
                        }
                    )
                    .border(
                        1.dp,
                        when {
                            isDeniedAction -> DaishuLuthierPalette.AmberFill
                            isListening -> DaishuLuthierPalette.PineInTune
                            else -> DaishuLuthierPalette.MapleHoney
                        },
                        RoundedCornerShape(10.dp)
                    )
                    .clickable(role = Role.Button) {
                        if (isDeniedAction) {
                            runCatching {
                                context.startActivity(
                                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                        data = Uri.fromParts("package", context.packageName, null)
                                    }
                                )
                            }
                        } else if (isListening) {
                            setUserManuallyPaused(true)
                            audioEngine.stopMicrophoneStream()
                            isListening = false
                        } else {
                            setUserManuallyPaused(false)
                            val hasPerm = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.RECORD_AUDIO
                            ) == PackageManager.PERMISSION_GRANTED
                            if (hasPerm) startMicCapture()
                            else permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    }
                    .padding(horizontal = 11.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                DaishuMicGlyph(
                    active = isListening,
                    tint = when {
                        isDeniedAction -> DaishuLuthierPalette.AmberBright
                        isListening -> DaishuLuthierPalette.PineBright
                        else -> DaishuLuthierPalette.EbonyInk
                    },
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    text = stringResource(
                        when {
                            isDeniedAction -> R.string.tuner_open_settings
                            isListening -> R.string.tuner_listening_on
                            else -> R.string.tuner_listening_off
                        }
                    ),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    color = when {
                        isDeniedAction -> DaishuLuthierPalette.AmberBright
                        isListening -> DaishuLuthierPalette.PineBright
                        else -> DaishuLuthierPalette.EbonyInk
                    }
                )
            }

            val settingsCd = stringResource(R.string.tuner_settings_toggle)
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(DaishuLuthierPalette.EbonyCard)
                    .border(
                        1.dp,
                        if (showAdvancedSettings || hasNonDefaultSetting) {
                            DaishuLuthierPalette.AmberFill
                        } else {
                            DaishuLuthierPalette.MapleSeam
                        },
                        RoundedCornerShape(10.dp)
                    )
                    .semantics { contentDescription = settingsCd }
                    .clickable(role = Role.Button) { showAdvancedSettings = !showAdvancedSettings }
            ) {
                DaishuWorkbenchGearGlyph(
                    tint = if (hasNonDefaultSetting) DaishuLuthierPalette.AmberBright else DaishuLuthierPalette.NickelSilver
                )
                if (hasNonDefaultSetting) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(DaishuLuthierPalette.AmberBright)
                    )
                }
            }
        }

        // 2. Main stage: zero-scroll portrait stack or side-by-side landscape/tablet split
        if (spec.isTwoPaneTuner) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                gaugeCard(
                    Modifier
                        .weight(if (curMode != "chromatic" && currentTuning != null) 1.12f else 1f)
                        .fillMaxHeight()
                )
                if (curMode != "chromatic" && currentTuning != null) {
                    InteractiveHeadstockPanel(
                        instrument = selectedInstrument,
                        tuning = currentTuning,
                        capo = curCapo,
                        a4Hz = curA4Hz,
                        activeString = activeString,
                        tunedMap = curTunedMap,
                        stringPluckTimes = stringPluckTimes,
                        spec = spec,
                        isLeftHanded = isLeftHanded,
                        fillVertical = true,
                        modifier = Modifier
                            .weight(0.88f)
                            .fillMaxHeight(),
                        onPluckString = { st -> pluckReferenceString(st) }
                    )
                }
            }
        } else {
            gaugeCard(
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
            if (curMode != "chromatic" && currentTuning != null) {
                InteractiveHeadstockPanel(
                    instrument = selectedInstrument,
                    tuning = currentTuning,
                    capo = curCapo,
                    a4Hz = curA4Hz,
                    activeString = activeString,
                    tunedMap = curTunedMap,
                    stringPluckTimes = stringPluckTimes,
                    spec = spec,
                    isLeftHanded = isLeftHanded,
                    fillVertical = false,
                    modifier = Modifier.fillMaxWidth(),
                    onPluckString = { st -> pluckReferenceString(st) }
                )
            }
        }
    }
}

/**
 * 拟真琴头 + 可横向划拨的振动琴弦组件（Maple & Ebony 制琴工台专属签名模块）
 */
@Composable
private fun InteractiveHeadstockPanel(
    instrument: InstrumentPreset,
    tuning: TuningPreset,
    capo: Int,
    a4Hz: Int,
    activeString: Int,
    tunedMap: Map<Int, Boolean>,
    stringPluckTimes: Map<Int, Long>,
    spec: ResponsiveSpec,
    isLeftHanded: Boolean = false,
    fillVertical: Boolean = false,
    modifier: Modifier = Modifier,
    onPluckString: (TuningStringItem) -> Unit
) {
    val strings = tuning.strings
    if (strings.isEmpty()) return
    var animNowMs by remember { mutableLongStateOf(0L) }
    val latestPluckRevision = stringPluckTimes.values.maxOrNull() ?: 0L
    LaunchedEffect(latestPluckRevision) {
        if (latestPluckRevision <= 0L) return@LaunchedEffect
        while (true) {
            val now = System.currentTimeMillis()
            animNowMs = now
            val maxAge = now - (stringPluckTimes.values.maxOrNull() ?: 0L)
            if (maxAge > 1250L) break
            delay(16L)
        }
    }
    val stdLeft = if (strings.size == 6) strings.take(3).reversed() else strings.take(2).reversed()
    val stdRight = if (strings.size == 6) strings.drop(3) else strings.drop(2)
    val leftStrings = if (isLeftHanded) stdRight else stdLeft
    val rightStrings = if (isLeftHanded) stdLeft else stdRight
    val latestStrings by rememberUpdatedState(strings)
    val latestOnPluck by rememberUpdatedState(onPluckString)
    val latestIsLeftHanded by rememberUpdatedState(isLeftHanded)
    val pegColWidth = if (LocalDensity.current.fontScale >= 1.2f) 74.dp else 68.dp
    val showPegHz = LocalDensity.current.fontScale < 1.2f

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(DaishuLuthierPalette.EbonyWell)
            .border(1.dp, DaishuLuthierPalette.MapleSeamSubtle, RoundedCornerShape(14.dp))
            .padding(horizontal = 9.dp, vertical = if (spec.isCompactHeight) 6.dp else 9.dp),
        verticalArrangement = Arrangement.spacedBy(if (spec.isCompactHeight) 5.dp else 7.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                modifier = Modifier.weight(1f)
            ) {
                DaishuInstrumentGlyph(
                    instrumentKey = instrument.id,
                    tint = DaishuLuthierPalette.NickelSilver,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = stringResource(R.string.tuner_headstock_hint),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = DaishuLuthierPalette.NickelMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (capo > 0) {
                Text(
                    text = stringResource(R.string.tuner_capo_fret, capo),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = DaishuLuthierPalette.AmberBright,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(DaishuLuthierPalette.AmberTint)
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
        }

        val bodyRowModifier = if (fillVertical) {
            Modifier.fillMaxWidth().weight(1f)
        } else {
            Modifier.fillMaxWidth()
        }
        val canvasHeightModifier = if (fillVertical) {
            Modifier.weight(1f).fillMaxHeight().heightIn(min = spec.headstockCanvasHeight)
        } else {
            Modifier.weight(1f).height(spec.headstockCanvasHeight)
        }

        Row(
            modifier = bodyRowModifier,
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // 左侧弦钮列
            Column(
                modifier = Modifier.width(pegColWidth),
                verticalArrangement = Arrangement.spacedBy(if (spec.isCompactHeight) 4.dp else 6.dp)
            ) {
                leftStrings.forEach { st ->
                    HeadstockPegButton(
                        st = st,
                        capo = capo,
                        a4Hz = a4Hz,
                        minHeight = spec.headstockPegMinHeight,
                        showHz = showPegHz,
                        isSelected = activeString == st.stringNum,
                        isTuned = tunedMap[st.stringNum] == true,
                        onClick = { onPluckString(st) }
                    )
                }
            }

            // 中间乌木/玫瑰木琴头 + 枫木包边 + 镍银弦枕 + 振动琴弦画布
            Box(
                modifier = canvasHeightModifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(DaishuLuthierPalette.EbonyBg)
                    .pointerInput(strings.size) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            var lastStrIdx = -1
                            val n = latestStrings.size.coerceAtLeast(1)
                            fun checkCross(x: Float) {
                                val margin = size.width * 0.14f
                                val span = (size.width - 2f * margin).coerceAtLeast(1f)
                                val visualIdx = (((x - margin) / span) * (n - 1)).roundToInt().coerceIn(0, n - 1)
                                val strX = margin + (if (n == 1) span * 0.5f else visualIdx * (span / (n - 1)))
                                val hitTol = (span / n) * 0.52f
                                val logicalIdx = if (latestIsLeftHanded) (n - 1 - visualIdx) else visualIdx
                                if (abs(x - strX) <= hitTol && logicalIdx != lastStrIdx) {
                                    lastStrIdx = logicalIdx
                                    latestOnPluck(latestStrings[logicalIdx])
                                }
                            }
                            checkCross(down.position.x)
                            do {
                                val ev = awaitPointerEvent()
                                val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                                if (ch.pressed) {
                                    checkCross(ch.position.x)
                                }
                            } while (ev.changes.any { it.pressed })
                        }
                    }
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = size.width
                    val h = size.height
                    val nutY = h * 0.58f

                    // Rosewood/Ebony headstock silhouette with maple veneer trim
                    val headPath = Path().apply {
                        moveTo(w * 0.18f, 8f)
                        lineTo(w * 0.82f, 8f)
                        lineTo(w * 0.88f, nutY)
                        lineTo(w * 0.86f, h - 4f)
                        lineTo(w * 0.14f, h - 4f)
                        lineTo(w * 0.12f, nutY)
                        close()
                    }
                    drawPath(
                        path = headPath,
                        brush = Brush.verticalGradient(
                            colors = listOf(Color(0xFF3B281B), Color(0xFF23170F), Color(0xFF140E0A))
                        )
                    )
                    drawPath(
                        path = headPath,
                        color = DaishuLuthierPalette.MapleHoney.copy(alpha = 0.45f),
                        style = Stroke(width = 2f)
                    )

                    // Nickel-silver nut and upper fret wire
                    drawLine(
                        color = Color(0xFFD0D5DC),
                        start = Offset(w * 0.13f, nutY),
                        end = Offset(w * 0.87f, nutY),
                        strokeWidth = 5.5f,
                        cap = StrokeCap.Round
                    )
                    drawLine(
                        color = DaishuLuthierPalette.NickelSilver.copy(alpha = 0.35f),
                        start = Offset(w * 0.14f, nutY + (h - nutY) * 0.52f),
                        end = Offset(w * 0.86f, nutY + (h - nutY) * 0.52f),
                        strokeWidth = 2.5f
                    )

                    val n = strings.size.coerceAtLeast(1)
                    val margin = w * 0.18f
                    val span = (w - 2f * margin).coerceAtLeast(1f)

                    strings.forEachIndexed { idx, st ->
                        val drawIdx = if (isLeftHanded) (n - 1 - idx) else idx
                        val x = margin + if (n == 1) span * 0.5f else drawIdx * (span / (n - 1))
                        val ageMs = animNowMs - (stringPluckTimes[st.stringNum] ?: 0L)
                        val vibrating = ageMs in 0..1200
                        val amp = if (vibrating) {
                            7f * exp(-ageMs / 380.0).toFloat() * sin(ageMs * 0.095).toFloat()
                        } else 0f

                        val isLeftSide = drawIdx < n / 2
                        val tier = if (isLeftSide) drawIdx else (n - 1 - drawIdx)
                        val pegY = 22f + tier * ((nutY - 36f) / ((n / 2).coerceAtLeast(1)))
                        val pegX = if (isLeftSide) w * 0.24f + tier * 6f else w * 0.76f - tier * 6f

                        val isSel = activeString == st.stringNum
                        val isDone = tunedMap[st.stringNum] == true
                        val strColor = when {
                            vibrating -> DaishuLuthierPalette.MapleHoney
                            isDone -> DaishuLuthierPalette.PineBright
                            isSel -> DaishuLuthierPalette.MapleHoney
                            idx < n / 2 -> Color(0xFFD7A86E)
                            else -> Color(0xFFD4D8DE)
                        }
                        val gaugePx = (4.6f - idx * 0.5f).coerceAtLeast(1.8f)

                        drawLine(
                            color = strColor.copy(alpha = 0.85f),
                            start = Offset(pegX, pegY),
                            end = Offset(x, nutY),
                            strokeWidth = gaugePx
                        )
                        drawCircle(
                            color = DaishuLuthierPalette.NickelSilver,
                            radius = 5.5f,
                            center = Offset(pegX, pegY)
                        )
                        drawCircle(
                            color = if (isSel) DaishuLuthierPalette.MapleHoney else DaishuLuthierPalette.EbonyElevated,
                            radius = 2.8f,
                            center = Offset(pegX, pegY)
                        )

                        if (vibrating && abs(amp) > 0.15f) {
                            val vibPath = Path()
                            val segs = 16
                            for (s in 0..segs) {
                                val frac = s / segs.toFloat()
                                val yy = nutY + frac * (h - 6f - nutY)
                                val env = sin(frac * PI).toFloat()
                                val xx = x + amp * env
                                if (s == 0) vibPath.moveTo(xx, yy) else vibPath.lineTo(xx, yy)
                            }
                            drawPath(
                                path = vibPath,
                                color = strColor.copy(alpha = 0.42f),
                                style = Stroke(width = gaugePx + 3.2f, cap = StrokeCap.Round)
                            )
                            drawPath(
                                path = vibPath,
                                color = strColor,
                                style = Stroke(width = gaugePx, cap = StrokeCap.Round)
                            )
                        } else {
                            drawLine(
                                color = strColor,
                                start = Offset(x, nutY),
                                end = Offset(x, h - 6f),
                                strokeWidth = gaugePx,
                                cap = StrokeCap.Round
                            )
                        }
                    }
                }
            }

            // 右侧弦钮列
            Column(
                modifier = Modifier.width(pegColWidth),
                verticalArrangement = Arrangement.spacedBy(if (spec.isCompactHeight) 4.dp else 6.dp)
            ) {
                rightStrings.forEach { st ->
                    HeadstockPegButton(
                        st = st,
                        capo = capo,
                        a4Hz = a4Hz,
                        minHeight = spec.headstockPegMinHeight,
                        showHz = showPegHz,
                        isSelected = activeString == st.stringNum,
                        isTuned = tunedMap[st.stringNum] == true,
                        onClick = { onPluckString(st) }
                    )
                }
            }
        }
    }
}

@Composable
private fun HeadstockPegButton(
    st: TuningStringItem,
    capo: Int,
    a4Hz: Int,
    minHeight: androidx.compose.ui.unit.Dp,
    showHz: Boolean = true,
    isSelected: Boolean,
    isTuned: Boolean,
    onClick: () -> Unit
) {
    val shiftedMidi = VirtualGuitarEngine.midiForStringFret(st.midi, 0, capo)
    val noteLabel = if (capo > 0) VirtualGuitarEngine.midiToNoteName(shiftedMidi) else st.note
    val hzLabel = VirtualGuitarEngine.midiToHz(shiftedMidi, a4Hz.toDouble()).roundToInt()
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = minHeight)
            .clip(RoundedCornerShape(9.dp))
            .background(
                when {
                    isTuned -> DaishuLuthierPalette.PineTint
                    isSelected -> DaishuLuthierPalette.MapleTint
                    else -> DaishuLuthierPalette.EbonyCard
                }
            )
            .border(
                1.dp,
                when {
                    isTuned -> DaishuLuthierPalette.PineInTune
                    isSelected -> DaishuLuthierPalette.MapleHoney
                    else -> DaishuLuthierPalette.MapleSeam
                },
                RoundedCornerShape(9.dp)
            )
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 7.dp, vertical = 4.dp)
    ) {
        Column {
            Text(
                text = "${st.stringNum}",
                fontSize = 12.sp,
                lineHeight = 13.sp,
                maxLines = 1,
                color = DaishuLuthierPalette.NickelMuted
            )
            Text(
                text = noteLabel,
                fontSize = 13.sp,
                lineHeight = 15.sp,
                maxLines = 1,
                fontWeight = FontWeight.ExtraBold,
                color = DaishuLuthierPalette.IvoryPrimary
            )
        }
        if (isTuned || showHz) {
            Text(
                text = if (isTuned) "✓" else "$hzLabel",
                fontSize = 12.sp,
                maxLines = 1,
                fontWeight = FontWeight.Bold,
                color = if (isTuned) DaishuLuthierPalette.PineBright else DaishuLuthierPalette.NickelMuted
            )
        }
    }
}

/**
 * 兼容 Android 7.0 (API 24) ~ Android 15 (API 35) 的多版本震动反馈封装
 */
private fun triggerCompatibleHaptic(context: Context, durationMs: Long = 45L) {
    try {
        val vib: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            vm?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
        if (vib == null || !vib.hasVibrator()) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            vib.vibrate(VibrationEffect.createOneShot(durationMs, VibrationEffect.DEFAULT_AMPLITUDE))
        } else {
            @Suppress("DEPRECATION")
            vib.vibrate(durationMs)
        }
    } catch (_: Throwable) {
    }
}

private fun localizedPitchHint(
    context: Context,
    hintCode: PitchDspEngine.PitchHintCode?,
    stabilityPct: Int
): String {
    return when (hintCode) {
        PitchDspEngine.PitchHintCode.CHROMA_LOCKED -> context.getString(R.string.tuner_hint_chroma_locked)
        PitchDspEngine.PitchHintCode.CHROMA_FLAT -> context.getString(R.string.tuner_hint_chroma_flat)
        PitchDspEngine.PitchHintCode.CHROMA_SHARP -> context.getString(R.string.tuner_hint_chroma_sharp)
        PitchDspEngine.PitchHintCode.LOCKED ->
            if (stabilityPct >= 0) context.getString(R.string.tuner_hint_locked_fmt, stabilityPct)
            else context.getString(R.string.tuner_hint_chroma_locked)
        PitchDspEngine.PitchHintCode.HOLD_STEADY -> context.getString(R.string.tuner_hint_hold)
        PitchDspEngine.PitchHintCode.CLOSE ->
            if (stabilityPct >= 0) context.getString(R.string.tuner_hint_close_fmt, stabilityPct)
            else context.getString(R.string.tuner_measuring)
        PitchDspEngine.PitchHintCode.OVER_TENSION -> context.getString(R.string.tuner_hint_over_tension)
        PitchDspEngine.PitchHintCode.OCTAVE_SUSPECTED -> context.getString(R.string.tuner_hint_octave_suspected)
        PitchDspEngine.PitchHintCode.FLAT_FAR -> context.getString(R.string.tuner_hint_flat_far)
        PitchDspEngine.PitchHintCode.FLAT_SLIGHT -> context.getString(R.string.tuner_hint_flat_slight)
        PitchDspEngine.PitchHintCode.SHARP_FAR -> context.getString(R.string.tuner_hint_sharp_far)
        PitchDspEngine.PitchHintCode.SHARP_SLIGHT -> context.getString(R.string.tuner_hint_sharp_slight)
        null -> context.getString(R.string.tuner_waiting_pluck)
    }
}

@Composable
private fun localizedSafetyCopy(assessment: TunerSafetyAssessment): Triple<String, String, String> {
    val disclaimer = stringResource(R.string.tuner_safety_disclaimer)
    return when (assessment.reasonCode) {
        TunerSafetyReasonCode.READY -> Triple(
            stringResource(R.string.tuner_safety_ready_title),
            stringResource(R.string.tuner_safety_ready_dir),
            disclaimer
        )
        TunerSafetyReasonCode.OCTAVE_HIGH -> Triple(
            stringResource(R.string.tuner_safety_octave_high_title),
            stringResource(R.string.tuner_safety_octave_dir),
            stringResource(R.string.tuner_safety_octave_body)
        )
        TunerSafetyReasonCode.OCTAVE_LOW -> Triple(
            stringResource(R.string.tuner_safety_octave_low_title),
            stringResource(R.string.tuner_safety_octave_dir),
            stringResource(R.string.tuner_safety_octave_body)
        )
        TunerSafetyReasonCode.RAPID_RISE -> Triple(
            stringResource(R.string.tuner_safety_rapid_title),
            stringResource(R.string.tuner_safety_rapid_dir),
            stringResource(R.string.tuner_safety_rapid_body)
        )
        TunerSafetyReasonCode.WRONG_DIRECTION -> Triple(
            stringResource(R.string.tuner_safety_wrong_dir_title),
            stringResource(R.string.tuner_safety_wrong_dir_dir),
            stringResource(R.string.tuner_safety_wrong_dir_body)
        )
        TunerSafetyReasonCode.STALLED_PEG -> Triple(
            stringResource(R.string.tuner_safety_stalled_title),
            stringResource(R.string.tuner_safety_stalled_dir),
            stringResource(R.string.tuner_safety_stalled_body)
        )
        TunerSafetyReasonCode.DANGER_OVER_TARGET -> Triple(
            stringResource(R.string.tuner_safety_danger_title_fmt, assessment.semitonesAboveTarget),
            stringResource(R.string.tuner_safety_danger_dir),
            stringResource(R.string.tuner_safety_danger_body_fmt, disclaimer)
        )
        TunerSafetyReasonCode.CAUTION_HIGH_TENSION -> Triple(
            stringResource(R.string.tuner_safety_caution_title),
            stringResource(R.string.tuner_safety_caution_dir),
            stringResource(R.string.tuner_safety_caution_body_fmt, assessment.semitonesAboveTarget)
        )
        TunerSafetyReasonCode.FLAT_NEEDS_TIGHTEN -> Triple(
            stringResource(R.string.tuner_safety_flat_title),
            stringResource(R.string.tuner_safety_flat_dir),
            stringResource(R.string.tuner_safety_flat_body)
        )
        TunerSafetyReasonCode.SAFE_IN_RANGE -> Triple(
            stringResource(R.string.tuner_safety_safe_title),
            stringResource(R.string.tuner_safety_safe_dir),
            disclaimer
        )
    }
}

private fun localizedInstrumentLabel(context: Context, preset: InstrumentPreset): String {
    return when (preset) {
        InstrumentPreset.STEEL_GUITAR -> context.getString(R.string.inst_steel_guitar)
        InstrumentPreset.NYLON_GUITAR -> context.getString(R.string.inst_nylon_guitar)
        InstrumentPreset.ELECTRIC_CLEAN -> context.getString(R.string.vg_inst_electric_clean)
        InstrumentPreset.ELECTRIC_DRIVE -> context.getString(R.string.vg_inst_electric_od)
        InstrumentPreset.UKULELE -> context.getString(R.string.inst_ukulele)
        InstrumentPreset.BASS -> context.getString(R.string.inst_bass)
    }
}

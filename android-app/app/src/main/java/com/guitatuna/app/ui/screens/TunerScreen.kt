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
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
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
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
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
    var userManuallyPaused by remember { mutableStateOf(false) }
    var micPermissionDenied by remember { mutableStateOf(false) }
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

    val animatedCents by animateFloatAsState(
        targetValue = cents.coerceIn(-50, 50).toFloat(),
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessLow),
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
                triggerCompatibleHaptic(context)
                OpsTelemetryClient.trackTunerSafetyWarning(
                    level = assessed.level.name,
                    tuningId = selectedTuningId,
                    stringNum = activeString,
                    semitonesAbove = assessed.semitonesAboveTarget,
                    isNewStringMode = curNewStringMode
                )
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

    // Auto-start listening once the splash overlay is dismissed and mic permission is granted.
    LaunchedEffect(isActiveForeground) {
        if (!isActiveForeground) return@LaunchedEffect
        val hasPerm = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (com.guitatuna.app.core.UsabilityPolicy.shouldAutoStartMic(hasPerm, userManuallyPaused) && !isListening) {
            startMicCapture()
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> {
                    if (isListening) {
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
                    if (com.guitatuna.app.core.UsabilityPolicy.shouldAutoStartMic(hasPerm, userManuallyPaused) && !isListening) {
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
                    .background(Color(0xFF0B0F17))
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
                        color = Color(0xFF94A3B8),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                    MenuSectionGroup {
                        InstrumentPreset.entries.forEachIndexed { idx, preset ->
                            if (idx > 0) MenuDivider()
                            val sel = selectedInstrument == preset
                            MenuRowItem(
                                icon = preset.icon,
                                title = localizedInstrumentLabel(context, preset),
                                trailingText = if (sel) "✓" else null,
                                trailingColor = Color(0xFF34D399),
                                showChevron = false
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
                        color = Color(0xFF94A3B8),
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
                                        titleColor = if (sel) Color(0xFF34D399) else Color(0xFFF8FAFC),
                                        showChevron = false
                                    ) {
                                        onTuningSelected(preset.id)
                                        showInstrumentPicker = false
                                    }
                                }
                                if (isCustom) {
                                    Text(
                                        text = "🗑",
                                        fontSize = 15.sp,
                                        modifier = Modifier
                                            .clickable {
                                                com.guitatuna.app.core.CustomTuningStore.deletePreset(context, preset.id)
                                                onTuningsReloaded()
                                                if (selectedTuningId == preset.id) {
                                                    onTuningSelected("guitar_standard")
                                                }
                                            }
                                            .padding(horizontal = 14.dp, vertical = 10.dp)
                                    )
                                }
                            }
                        }
                        MenuDivider()
                        MenuRowItem(
                            icon = "＋",
                            title = stringResource(R.string.tuner_custom_add_btn),
                            titleColor = Color(0xFF38BDF8),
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
            containerColor = Color(0xFF131A26),
            title = {
                Text(stringResource(R.string.tuner_custom_dialog_title), color = Color(0xFFF8FAFC), fontWeight = FontWeight.Bold)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    androidx.compose.material3.OutlinedTextField(
                        value = customTuningName,
                        onValueChange = { customTuningName = it },
                        singleLine = true,
                        label = { Text(stringResource(R.string.tuner_custom_name_label)) },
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
                            Text("S$sNum", color = Color(0xFF94A3B8), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "−",
                                    color = Color(0xFFF8FAFC),
                                    fontSize = 18.sp,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(Color(0xFF1E293B))
                                        .clickable {
                                            val next = customTuningMidis.toMutableList()
                                            next[idx] = (midiVal - 1).coerceIn(24, 88)
                                            customTuningMidis = next
                                        }
                                        .padding(horizontal = 12.dp, vertical = 4.dp)
                                )
                                Text(noteName, color = Color(0xFF34D399), fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
                                Text(
                                    text = "+",
                                    color = Color(0xFFF8FAFC),
                                    fontSize = 18.sp,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(Color(0xFF1E293B))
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
                        Text(text = "⚠️ $warn", color = Color(0xFFFBBF24), fontSize = 11.sp)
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
                    Text(stringResource(R.string.tuner_custom_save_btn), color = Color(0xFF34D399), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { showCustomTuningDialog = false }) {
                    Text(stringResource(R.string.common_cancel), color = Color(0xFF94A3B8))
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
                    .background(Color(0xFF0B0F17))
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
                                color = Color(0xFFF8FAFC),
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
                                            .background(if (selected) Color(0xFF10B981) else Color(0xFF1C2536))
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
                                            color = if (selected) Color(0xFF042F2E) else Color(0xFFE2E8F0),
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
                                color = Color(0xFFF8FAFC),
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color(0xFF0B0F17))
                                    .border(1.dp, if (curCapo > 0) Color(0xFFF59E0B) else Color(0xFF263248), RoundedCornerShape(8.dp))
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
                                        color = Color(0xFFFBBF24),
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Text(
                                    text = if (curCapo == 0) {
                                        stringResource(R.string.tuner_capo_open)
                                    } else {
                                        stringResource(R.string.tuner_capo_fret, curCapo)
                                    },
                                    color = if (curCapo > 0) Color(0xFFFDE68A) else Color(0xFFCBD5E1),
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
                                        color = Color(0xFFFBBF24),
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
                                color = Color(0xFFF8FAFC),
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color(0xFF0B0F17))
                                    .border(1.dp, Color(0xFF263248), RoundedCornerShape(8.dp))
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
                                        color = Color(0xFF34D399),
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Text(
                                    text = "${curA4Hz}Hz",
                                    color = Color(0xFFCBD5E1),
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
                                        color = Color(0xFF34D399),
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
                                    color = Color(0xFFF8FAFC),
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = stringResource(R.string.tuner_settings_new_string_sub),
                                    color = Color(0xFF94A3B8),
                                    fontSize = 11.sp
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
                                    color = Color(0xFFF8FAFC),
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = stringResource(R.string.tuner_settings_sustain_sub),
                                    color = Color(0xFF94A3B8),
                                    fontSize = 11.sp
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
                                color = Color(0xFFF8FAFC),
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
                                            .background(if (selected) Color(0xFF10B981) else Color(0xFF1C2536))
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
                                            color = if (selected) Color(0xFF042F2E) else Color(0xFFE2E8F0),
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
                    Text(stringResource(R.string.tuner_mic_dialog_allow))
                }
            },
            dismissButton = {
                TextButton(onClick = { showMicPrePrompt = false }) {
                    Text(stringResource(R.string.tuner_mic_dialog_deny))
                }
            }
        )
    }

    // 提取表盘子组件与控制面板子组件，实现手机单列 & 折叠屏/平板/横屏双栏自适应排版！
    val gaugeCard: @Composable (Modifier) -> Unit = { mod ->
        Column(
            modifier = mod
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0xFF131A26))
                .border(1.dp, Color(0xFF1F2B3E), RoundedCornerShape(16.dp))
                .padding(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(spec.gaugeHeight)
                    .semantics { contentDescription = a11yGaugeAnnouncement }
            ) {
                val w = size.width
                val h = size.height
                val cx = w / 2f
                val cy = h - 12f
                val radius = min(w * 0.42f, h - 20f)

                drawArc(
                    color = Color(0xFF1E293B),
                    startAngle = 195f,
                    sweepAngle = 150f,
                    useCenter = false,
                    topLeft = Offset(cx - radius, cy - radius),
                    size = Size(radius * 2, radius * 2),
                    style = Stroke(width = 16f, cap = StrokeCap.Round)
                )

                drawArc(
                    color = if (inTune) Color(0xFF10B981) else Color(0x6610B981),
                    startAngle = 264f,
                    sweepAngle = 12f,
                    useCenter = false,
                    topLeft = Offset(cx - radius, cy - radius),
                    size = Size(radius * 2, radius * 2),
                    style = Stroke(width = if (inTune) 22f else 16f, cap = StrokeCap.Round)
                )

                for (c in -50..50 step 10) {
                    val rad = (1.5 * PI) + (c / 50.0) * (0.42 * PI)
                    val innerR = if (c == 0) radius - 24f else radius - 14f
                    val outerR = radius + 7f
                    drawLine(
                        color = if (c == 0) Color(0xFF10B981) else Color(0xFF475569),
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

                if (!idleGauge) {
                    val clamped = animatedCents.coerceIn(-50f, 50f)
                    val needleRad = (1.5 * PI) + (clamped / 50.0) * (0.42 * PI)
                    val needleColor = when {
                        isLocked || inTune -> Color(0xFF10B981)
                        abs(clamped) > 15f -> Color(0xFFF59E0B)
                        else -> Color(0xFF38BDF8)
                    }
                    drawLine(
                        color = needleColor,
                        start = Offset(cx, cy),
                        end = Offset(
                            cx + (cos(needleRad) * (radius - 20f)).toFloat(),
                            cy + (sin(needleRad) * (radius - 20f)).toFloat()
                        ),
                        strokeWidth = 6.5f,
                        cap = StrokeCap.Round
                    )
                    drawCircle(color = needleColor, radius = 10f, center = Offset(cx, cy))
                }
            }

            Text(
                text = displayNote,
                fontSize = spec.noteFontSp.sp,
                fontWeight = FontWeight.Black,
                color = when {
                    inTune -> Color(0xFF10B981)
                    overTension -> Color(0xFFF43F5E)
                    else -> Color(0xFFF8FAFC)
                }
            )

            if (showAdvancedSettings) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "${if (cents > 0) "+$cents" else "$cents"} cents",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (inTune) Color(0xFF34D399) else Color(0xFFFBBF24),
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0xFF1E293B))
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                    Text(
                        text = if (currentHz > 0) {
                            stringResource(R.string.tuner_target_hz_fmt, currentHz, targetHz)
                        } else {
                            stringResource(R.string.tuner_waiting_pluck)
                        },
                        fontSize = 12.sp,
                        color = Color(0xFF94A3B8)
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = statusHint,
                fontSize = 19.sp,
                fontWeight = FontWeight.ExtraBold,
                lineHeight = 25.sp,
                textAlign = TextAlign.Center,
                color = if (inTune) Color(0xFF34D399) else if (overTension) Color(0xFFFB7185) else Color(0xFFF8FAFC)
            )

            // Beginner guidance + string progress (e.g. 4/6 tuned + remaining strings)
            if (curMode != "chromatic" && totalStringCount > 0) {
                val nextTargetStr = remainingStrings.firstOrNull()
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF0B111C))
                        .border(1.dp, Color(0xFF1E293B), RoundedCornerShape(10.dp))
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        val promptText = when {
                            isTuningCompleted -> stringResource(R.string.tuner_all_tuned_title, totalStringCount)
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
                        if (promptText.isNotEmpty()) {
                            Text(
                                text = promptText,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = if (isTuningCompleted) Color(0xFF34D399) else Color(0xFFE2E8F0)
                            )
                        }
                        if (!isTuningCompleted && remainingStrings.isNotEmpty() && tunedStringCount > 0) {
                            val remLabels = remainingStrings.joinToString(" · ") { st ->
                                val shiftedM = VirtualGuitarEngine.midiForStringFret(st.midi, 0, curCapo)
                                val noteLabel = if (curCapo > 0) VirtualGuitarEngine.midiToNoteName(shiftedM) else st.note
                                context.getString(R.string.tuner_string_note_fmt, st.stringNum, noteLabel)
                            }
                            Text(
                                text = stringResource(R.string.tuner_remaining_fmt, remLabels),
                                fontSize = 10.sp,
                                color = Color(0xFF94A3B8)
                            )
                        }
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.tuner_progress_fmt, tunedStringCount, totalStringCount),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (isTuningCompleted) Color(0xFF042F2E) else Color(0xFF34D399),
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (isTuningCompleted) Color(0xFF34D399) else Color(0x1E10B981))
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                        if (tunedStringCount > 0) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .defaultMinSize(minWidth = 44.dp, minHeight = 36.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color(0xFF1E293B))
                                    .clickable(role = Role.Button) { resetTunerRound() }
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.tuner_reset_btn),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFFCBD5E1)
                                )
                            }
                        }
                    }
                }
            }

            if (micPermissionDenied && !isListening) {
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0x22F59E0B))
                        .border(1.dp, Color(0x66F59E0B), RoundedCornerShape(10.dp))
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.tuner_mic_denied_hint),
                        fontSize = 10.sp,
                        color = Color(0xFFFDE68A),
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.tuner_open_settings),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF042F2E),
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0xFFFBBF24))
                            .clickable {
                                runCatching {
                                    context.startActivity(
                                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                            data = Uri.fromParts("package", context.packageName, null)
                                        }
                                    )
                                }
                            }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            // 弦张力风险提醒（仅在真实检测到风险时展开，避免安全状态挤占琴头空间）
            if (safetyAssessment.level != TunerSafetyAlertLevel.SAFE) {
                Spacer(modifier = Modifier.height(8.dp))
                val safetyBgColor = when (safetyAssessment.level) {
                    TunerSafetyAlertLevel.DANGER_OVER_TARGET -> Color(0xFF450A0A)
                    TunerSafetyAlertLevel.OCTAVE_CONFUSION -> Color(0xFF3B2406)
                    TunerSafetyAlertLevel.CAUTION_HIGH_TENSION -> Color(0xFF422006)
                    else -> Color(0xFF0E1726)
                }
                val safetyBorderColor = when (safetyAssessment.level) {
                    TunerSafetyAlertLevel.DANGER_OVER_TARGET -> Color(0xFFF43F5E)
                    TunerSafetyAlertLevel.OCTAVE_CONFUSION -> Color(0xFFF59E0B)
                    TunerSafetyAlertLevel.CAUTION_HIGH_TENSION -> Color(0xFFFBBF24)
                    else -> Color(0xFF1E293B)
                }
                val safetyTitleColor = when (safetyAssessment.level) {
                    TunerSafetyAlertLevel.DANGER_OVER_TARGET -> Color(0xFFFCA5A5)
                    TunerSafetyAlertLevel.OCTAVE_CONFUSION -> Color(0xFFFDE68A)
                    TunerSafetyAlertLevel.CAUTION_HIGH_TENSION -> Color(0xFFFCD34D)
                    else -> Color(0xFF93C5FD)
                }
                val (safetyTitle, safetyDir, safetyBody) = localizedSafetyCopy(safetyAssessment)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(safetyBgColor)
                        .border(1.dp, safetyBorderColor, RoundedCornerShape(10.dp))
                        .padding(horizontal = 10.dp, vertical = 7.dp)
                ) {
                    Text(
                        text = safetyTitle,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = safetyTitleColor
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = "$safetyDir · $safetyBody",
                        fontSize = 10.sp,
                        color = Color(0xFFE2E8F0)
                    )
                }
            }

            if (curShowPitchTracePanel) {
                // 实时音高滚动波形轨迹带 (训练推弦音准与揉弦均匀度)
                Spacer(modifier = Modifier.height(10.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF090D15))
                        .border(1.dp, Color(0xFF1E293B), RoundedCornerShape(10.dp))
                        .padding(horizontal = 10.dp, vertical = 6.dp)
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
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (active) Color(0xFF042F2E) else Color(0xFF94A3B8),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(if (active) Color(0xFF10B981) else Color(0xFF131A26))
                                        .clickable(role = Role.Button) {
                                            setPitchTrainMode(isTrain)
                                            pitchDrillRecorded = false
                                        }
                                        .padding(horizontal = 7.dp, vertical = 5.dp)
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
                                fontSize = 10.sp,
                                color = if (stabilityPct >= 85) Color(0xFF34D399) else Color(0xFFFBBF24),
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    if (curPitchTrainMode) {
                        Text(
                            text = if (pitchDrillRecorded) stringResource(R.string.tuner_sustain_done)
                            else stringResource(R.string.tuner_sustain_hint),
                            fontSize = 10.sp,
                            color = if (pitchDrillRecorded) Color(0xFF34D399) else Color(0xFF93C5FD),
                            modifier = Modifier.padding(top = 4.dp, bottom = 2.dp)
                        )
                    }
                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(42.dp)
                    ) {
                        val midY = size.height / 2f
                        if (curPitchTrainMode) {
                            val bandHalf = (5f / 50f) * (midY - 4f)
                            drawRect(
                                color = Color(0x2210B981),
                                topLeft = Offset(0f, midY - bandHalf),
                                size = Size(size.width, bandHalf * 2f)
                            )
                        }
                        drawLine(
                            color = Color(0x5510B981),
                            start = Offset(0f, midY),
                            end = Offset(size.width, midY),
                            strokeWidth = 2f
                        )
                        if (centHistory.size >= 2) {
                            val stepX = size.width / 71f
                            var prevX = 0f
                            var prevY = midY - (centHistory[0].coerceIn(-50f, 50f) / 50f) * (midY - 4f)
                            for (i in 1 until centHistory.size) {
                                val curX = i * stepX
                                val curY = midY - (centHistory[i].coerceIn(-50f, 50f) / 50f) * (midY - 4f)
                                val lineCol = if (abs(centHistory[i]) <= 4f) Color(0xFF10B981) else Color(0xFF38BDF8)
                                drawLine(
                                    color = lineCol,
                                    start = Offset(prevX, prevY),
                                    end = Offset(curX, curY),
                                    strokeWidth = 3.5f,
                                    cap = StrokeCap.Round
                                )
                                prevX = curX
                                prevY = curY
                            }
                        }
                    }
                }
            }

            if (curMode != "chromatic" && currentTuning != null) {
                Spacer(modifier = Modifier.height(12.dp))
                InteractiveHeadstockPanel(
                    instrument = selectedInstrument,
                    tuning = currentTuning,
                    capo = curCapo,
                    a4Hz = curA4Hz,
                    activeString = activeString,
                    tunedMap = curTunedMap,
                    stringPluckTimes = stringPluckTimes,
                    isLeftHanded = isLeftHanded,
                    onPluckString = { st -> pluckReferenceString(st) }
                )
            }
        }
    }

    val sideToolsColumn: @Composable (Modifier) -> Unit = { mod ->
        Column(modifier = mod, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            // 调音完成后的行动引导（优先「继续上次练习」，次入口「去弹虚拟琴」）
            if (isTuningCompleted) {
                val rp = learnerState.resumePointer
                val resumeSong = rp?.let { ptr -> songs.firstOrNull { it.id == ptr.songId } }
                val starterSong = resumeSong ?: songs.firstOrNull { it.id == "pd_exp_three_chord_campfire" } ?: songs.firstOrNull()
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0x1E10B981))
                        .border(1.dp, Color(0x6610B981), RoundedCornerShape(14.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.tuner_all_tuned_title, totalStringCount),
                            color = Color(0xFF34D399),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .defaultMinSize(minWidth = 44.dp, minHeight = 36.dp)
                                .clip(RoundedCornerShape(7.dp))
                                .background(Color(0xFF1E293B))
                                .clickable(role = Role.Button) { resetTunerRound() }
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.tuner_reset_btn),
                                color = Color(0xFFCBD5E1),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (starterSong != null) {
                            val primaryCta = if (resumeSong != null && rp != null) {
                                stringResource(R.string.tuner_continue_last_fmt, resumeSong.title)
                            } else {
                                stringResource(R.string.tuner_start_1min_cta)
                            }
                            Text(
                                text = primaryCta,
                                color = Color(0xFF042F2E),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier
                                    .weight(1.3f)
                                    .defaultMinSize(minHeight = 44.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color(0xFF34D399))
                                    .clickable(role = Role.Button) {
                                        val cfg = if (resumeSong != null && rp != null) {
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
                                    .padding(horizontal = 10.dp, vertical = 11.dp),
                                textAlign = TextAlign.Center
                            )
                        }
                        Text(
                            text = stringResource(R.string.tuner_open_virtual_secondary),
                            color = Color(0xFFE2E8F0),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .weight(0.9f)
                                .defaultMinSize(minHeight = 44.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0xFF131A26))
                                .border(1.dp, Color(0xFF334155), RoundedCornerShape(10.dp))
                                .clickable(role = Role.Button) { onOpenVirtualGuitar(selectedInstrument, selectedTuningId, curCapo) }
                                .padding(horizontal = 10.dp, vertical = 11.dp),
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = spec.horizontalPadding, vertical = 12.dp)
    ) {
        // 顶部单行乐器与定弦选择条（点按进入独立选琴/选弦页面）
        val preferEnHeader = context.resources.configuration.locales[0].language != "zh"
        val activeTuningShort = currentTuning?.let { CatalogLocalization.tuningName(it, preferEnHeader) }.orEmpty()
        MenuSectionGroup {
            MenuRowItem(
                icon = selectedInstrument.icon,
                title = "${localizedInstrumentLabel(context, selectedInstrument)} · $activeTuningShort",
                trailingText = stringResource(R.string.tuner_switch_cta)
            ) { showInstrumentPicker = true }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // 主操作 CTA：「开始调音」+ 折叠高级调音设置（Capo / A4 / 模式 / 新换弦风险模式）
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(if (isListening) R.string.tuner_listening_on else R.string.tuner_listening_off),
                fontSize = 14.sp,
                fontWeight = FontWeight.ExtraBold,
                color = if (isListening) Color(0xFF34D399) else Color(0xFF042F2E),
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = 46.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (isListening) Color(0x3310B981) else Color(0xFF10B981))
                    .border(
                        1.dp,
                        if (isListening) Color(0xFF10B981) else Color(0xFF34D399),
                        RoundedCornerShape(12.dp)
                    )
                    .clickable(role = Role.Button) {
                        if (isListening) {
                            userManuallyPaused = true
                            audioEngine.stopMicrophoneStream()
                            isListening = false
                        } else {
                            userManuallyPaused = false
                            val hasPerm = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.RECORD_AUDIO
                            ) == PackageManager.PERMISSION_GRANTED
                            if (hasPerm) startMicCapture()
                            else permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    }
                    .padding(horizontal = 14.dp, vertical = 12.dp)
            )

            val newStringChipLabel = stringResource(R.string.tuner_new_string_chip)
            val modeLabel = when (curMode) {
                "manual" -> stringResource(R.string.tuner_mode_manual_short)
                "chromatic" -> stringResource(R.string.tuner_mode_chromatic_short)
                else -> stringResource(R.string.tuner_mode_auto_short)
            }
            val settingsSummary = buildList {
                if (curCapo > 0) add("Capo $curCapo")
                if (curA4Hz != 440) add("A4=$curA4Hz")
                if (curMode != "auto") add(modeLabel)
                if (curNewStringMode) add(newStringChipLabel)
            }.joinToString("·")
            Text(
                text = if (settingsSummary.isNotEmpty()) "⚙️ $settingsSummary" else "⚙️ ${stringResource(R.string.tuner_settings_toggle)}",
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = if (showAdvancedSettings || settingsSummary.isNotEmpty()) Color(0xFF93C5FD) else Color(0xFFCBD5E1),
                modifier = Modifier
                    .defaultMinSize(minHeight = 46.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF131A26))
                    .border(
                        1.dp,
                        if (showAdvancedSettings) Color(0xFF3B82F6) else Color(0xFF263248),
                        RoundedCornerShape(12.dp)
                    )
                    .clickable(role = Role.Button) { showAdvancedSettings = !showAdvancedSettings }
                    .padding(horizontal = 12.dp, vertical = 12.dp)
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        // 自适应单栏 / 双栏分屏呈现
        if (spec.isTwoPaneTuner) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.Top
            ) {
                gaugeCard(Modifier.weight(1.15f))
                sideToolsColumn(Modifier.weight(0.85f))
            }
        } else {
            gaugeCard(Modifier.fillMaxWidth())
            Spacer(modifier = Modifier.height(12.dp))
            sideToolsColumn(Modifier.fillMaxWidth())
        }
    }
}

/**
 * 阶段 1 · 拟真琴头 + 可横向划拨的振动琴弦组件（借鉴 GuitarTuna 交互手感）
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
    isLeftHanded: Boolean = false,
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

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFF0A0F18))
            .border(1.dp, Color(0xFF1F2B3E), RoundedCornerShape(14.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.tuner_headstock_hint, instrument.icon),
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFFCBD5E1)
            )
            if (capo > 0) {
                Text(
                    text = stringResource(R.string.tuner_capo_fret, capo),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFFFDE68A),
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0x33F59E0B))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // 左侧弦钮列
            Column(
                modifier = Modifier.width(68.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                leftStrings.forEach { st ->
                    HeadstockPegButton(
                        st = st,
                        capo = capo,
                        a4Hz = a4Hz,
                        isSelected = activeString == st.stringNum,
                        isTuned = tunedMap[st.stringNum] == true,
                        onClick = { onPluckString(st) }
                    )
                }
            }

            // 中间拟真琴头木纹 + 弦枕 + 振动琴弦画布（支持划过任意琴弦即刻发声）
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(178.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF070B12))
                    .pointerInput(strings.size) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            var lastStrIdx = -1
                            val n = latestStrings.size.coerceAtLeast(1)
                            fun checkCross(x: Float) {
                                val margin = size.width * 0.14f
                                val span = (size.width - 2f * margin).coerceAtLeast(1f)
                                val idx = (((x - margin) / span) * (n - 1)).roundToInt().coerceIn(0, n - 1)
                                val strX = margin + (if (n == 1) span * 0.5f else idx * (span / (n - 1)))
                                val hitTol = (span / n) * 0.52f
                                if (abs(x - strX) <= hitTol && idx != lastStrIdx) {
                                    lastStrIdx = idx
                                    latestOnPluck(latestStrings[idx])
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

                    // 木质琴头轮廓
                    val headPath = Path().apply {
                        moveTo(w * 0.18f, 10f)
                        lineTo(w * 0.82f, 10f)
                        lineTo(w * 0.88f, nutY)
                        lineTo(w * 0.86f, h - 6f)
                        lineTo(w * 0.14f, h - 6f)
                        lineTo(w * 0.12f, nutY)
                        close()
                    }
                    drawPath(
                        path = headPath,
                        brush = Brush.verticalGradient(
                            colors = listOf(Color(0xFF4A2C18), Color(0xFF2D190D), Color(0xFF1A0F08))
                        )
                    )
                    drawPath(
                        path = headPath,
                        color = Color(0x66D97706),
                        style = Stroke(width = 2f)
                    )

                    // 琴颈上端品丝提示线
                    drawLine(
                        color = Color(0xFFB8C4D4),
                        start = Offset(w * 0.13f, nutY),
                        end = Offset(w * 0.87f, nutY),
                        strokeWidth = 6f,
                        cap = StrokeCap.Round
                    )
                    drawLine(
                        color = Color(0x5594A3B8),
                        start = Offset(w * 0.14f, nutY + (h - nutY) * 0.52f),
                        end = Offset(w * 0.86f, nutY + (h - nutY) * 0.52f),
                        strokeWidth = 2.5f
                    )

                    val n = strings.size.coerceAtLeast(1)
                    val margin = w * 0.18f
                    val span = (w - 2f * margin).coerceAtLeast(1f)

                    strings.forEachIndexed { idx, st ->
                        val x = margin + if (n == 1) span * 0.5f else idx * (span / (n - 1))
                        val ageMs = animNowMs - (stringPluckTimes[st.stringNum] ?: 0L)
                        val vibrating = ageMs in 0..1200
                        val amp = if (vibrating) {
                            7.5f * exp(-ageMs / 380.0).toFloat() * sin(ageMs * 0.095).toFloat()
                        } else 0f

                        // 琴弦锚点位置：按 3+3 或 2+2 分布到琴头左右侧
                        val isLeftSide = idx < n / 2
                        val tier = if (isLeftSide) idx else (n - 1 - idx)
                        val pegY = 26f + tier * ((nutY - 42f) / ((n / 2).coerceAtLeast(1)))
                        val pegX = if (isLeftSide) w * 0.24f + tier * 6f else w * 0.76f - tier * 6f

                        // 上半段：琴弦绕向弦钮
                        val isSel = activeString == st.stringNum
                        val isDone = tunedMap[st.stringNum] == true
                        val strColor = when {
                            vibrating -> Color(0xFF34D399)
                            isDone -> Color(0xFF10B981)
                            isSel -> Color(0xFF60A5FA)
                            idx < n / 2 -> Color(0xFFE5B874)
                            else -> Color(0xFFE2E8F0)
                        }
                        val gaugePx = (4.8f - idx * 0.52f).coerceAtLeast(1.8f)

                        drawLine(
                            color = strColor.copy(alpha = 0.85f),
                            start = Offset(pegX, pegY),
                            end = Offset(x, nutY),
                            strokeWidth = gaugePx
                        )
                        drawCircle(
                            color = Color(0xFFD4D4D8),
                            radius = 5.5f,
                            center = Offset(pegX, pegY)
                        )
                        drawCircle(
                            color = if (isSel) Color(0xFF3B82F6) else Color(0xFF475569),
                            radius = 3f,
                            center = Offset(pegX, pegY)
                        )

                        // 下半段：主琴弦（拨响时绘制真实阻尼正弦波形振动）
                        if (vibrating && abs(amp) > 0.15f) {
                            val vibPath = Path()
                            val segs = 16
                            for (s in 0..segs) {
                                val frac = s / segs.toFloat()
                                val yy = nutY + frac * (h - 8f - nutY)
                                val env = sin(frac * PI).toFloat()
                                val xx = x + amp * env
                                if (s == 0) vibPath.moveTo(xx, yy) else vibPath.lineTo(xx, yy)
                            }
                            drawPath(
                                path = vibPath,
                                color = strColor.copy(alpha = 0.45f),
                                style = Stroke(width = gaugePx + 3.5f, cap = StrokeCap.Round)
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
                                end = Offset(x, h - 8f),
                                strokeWidth = gaugePx,
                                cap = StrokeCap.Round
                            )
                        }
                    }
                }
            }

            // 右侧弦钮列
            Column(
                modifier = Modifier.width(68.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                rightStrings.forEach { st ->
                    HeadstockPegButton(
                        st = st,
                        capo = capo,
                        a4Hz = a4Hz,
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
            .clip(RoundedCornerShape(10.dp))
            .background(
                when {
                    isTuned -> Color(0x2810B981)
                    isSelected -> Color(0x283B82F6)
                    else -> Color(0xFF131A26)
                }
            )
            .border(
                1.dp,
                when {
                    isTuned -> Color(0xFF10B981)
                    isSelected -> Color(0xFF3B82F6)
                    else -> Color(0xFF28354A)
                },
                RoundedCornerShape(10.dp)
            )
            .defaultMinSize(minHeight = 44.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 7.dp, vertical = 6.dp)
    ) {
        Column {
            Text(stringResource(R.string.tuner_peg_string_fmt, st.stringNum), fontSize = 9.sp, color = Color(0xFF94A3B8))
            Text(noteLabel, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, color = Color.White)
        }
        Text(
            text = if (isTuned) "✓" else "${hzLabel}",
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            color = if (isTuned) Color(0xFF34D399) else Color(0xFF64748B)
        )
    }
}

/**
 * 兼容 Android 7.0 (API 24) ~ Android 15 (API 35) 的多版本震动反馈封装
 */
private fun triggerCompatibleHaptic(context: Context) {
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
            vib.vibrate(VibrationEffect.createOneShot(45L, VibrationEffect.DEFAULT_AMPLITUDE))
        } else {
            @Suppress("DEPRECATION")
            vib.vibrate(45L)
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

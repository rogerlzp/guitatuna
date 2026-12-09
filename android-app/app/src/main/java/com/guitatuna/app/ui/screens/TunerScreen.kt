package com.guitatuna.app.ui.screens

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.guitatuna.app.BuildConfig
import com.guitatuna.app.R
import com.guitatuna.app.core.GuitarAudioEngine
import com.guitatuna.app.core.InstrumentPreset
import com.guitatuna.app.core.OpsTelemetryClient
import com.guitatuna.app.core.PitchDspEngine
import com.guitatuna.app.core.VirtualGuitarEngine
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
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.abs
import com.guitatuna.app.core.TunerSafetyAlertLevel
import com.guitatuna.app.core.TunerSafetyAssessment
import com.guitatuna.app.core.TunerSafetyGuard
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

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
    onUpdateProfile: (SelfLevel?, Boolean?) -> Unit,
    onRecordPitchSkill: () -> Unit,
    onOpenSongWithConfig: (SongItem, PracticeLaunchConfig) -> Unit,
    onOpenVirtualGuitar: (InstrumentPreset, String, Int) -> Unit = { _, _, _ -> }
) {
    val context = LocalContext.current
    val dspEngine = remember { PitchDspEngine(22050, 2048, 512) }
    val safetyGuard = remember { TunerSafetyGuard() }
    var isNewStringMode by remember { mutableStateOf(false) }
    var safetyAssessment by remember {
        mutableStateOf(
            safetyGuard.evaluate(0.0, 0.0, isNewStringMode = false, isBass = false)
        )
    }
    var lastSafetyAlertSentMs by remember { mutableLongStateOf(0L) }

    val currentTuning = tunings.find { it.id == selectedTuningId } ?: tunings.firstOrNull()
    var selectedInstrument by remember {
        mutableStateOf(InstrumentPreset.fromTuning(currentTuning, audioEngine.getGuitarTimbreMode()))
    }
    var capo by remember { mutableIntStateOf(0) }
    var a4Hz by remember { mutableIntStateOf(440) }
    var mode by remember { mutableStateOf("auto") }
    var isListening by remember { mutableStateOf(false) }
    var showMicPrePrompt by remember { mutableStateOf(false) }
    var showNominateDialog by remember { mutableStateOf(false) }
    var nominateInstrument by remember { mutableStateOf("") }
    var nominateNote by remember { mutableStateOf("") }
    var pitchTrainMode by remember { mutableStateOf(false) }
    var pitchDrillRecorded by remember { mutableStateOf(false) }
    var tunerSessionCompleteSent by remember { mutableStateOf(false) }

    var activeString by remember { mutableIntStateOf(currentTuning?.strings?.firstOrNull()?.stringNum ?: 6) }
    val latestTuning by rememberUpdatedState(currentTuning)
    val latestMode by rememberUpdatedState(mode)
    val latestActiveString by rememberUpdatedState(activeString)
    val latestCapo by rememberUpdatedState(capo)
    val latestA4 by rememberUpdatedState(a4Hz)

    var displayNote by remember { mutableStateOf(currentTuning?.strings?.firstOrNull()?.note ?: "--") }
    var cents by remember { mutableIntStateOf(0) }
    var currentHz by remember { mutableDoubleStateOf(0.0) }
    var targetHz by remember { mutableDoubleStateOf(currentTuning?.strings?.firstOrNull()?.hz ?: 0.0) }
    var inTune by remember { mutableStateOf(false) }
    var isLocked by remember { mutableStateOf(false) }
    var overTension by remember { mutableStateOf(false) }
    var statusHint by remember { mutableStateOf("拨动下方琴头琴弦试听标准参考音，开启拾音自动识别音高") }
    var idleGauge by remember { mutableStateOf(true) }
    var stabilityPct by remember { mutableIntStateOf(0) }
    var centHistory by remember { mutableStateOf(FloatArray(0)) }
    val tunedMap = remember { mutableStateMapOf<Int, Boolean>() }
    val stringPluckTimes = remember { mutableStateMapOf<Int, Long>() }
    var animNowMs by remember { mutableLongStateOf(0L) }
    var lastChimeMs by remember { mutableLongStateOf(0L) }

    val animatedCents by animateFloatAsState(
        targetValue = cents.coerceIn(-50, 50).toFloat(),
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessLow),
        label = "TunerNeedleSpring"
    )

    LaunchedEffect(selectedTuningId) {
        tunedMap.clear()
    }

    // Sync instrument family or Capo/A4 immediately when tuning settings change
    LaunchedEffect(selectedTuningId, capo, a4Hz) {
        val t = tunings.find { it.id == selectedTuningId }
        if (t != null && t.instrument != selectedInstrument.instrumentKey) {
            selectedInstrument = InstrumentPreset.fromTuning(t, audioEngine.getGuitarTimbreMode())
            if (selectedInstrument.timbreMode > 0) {
                audioEngine.setGuitarTimbreMode(selectedInstrument.timbreMode)
            }
        }
        dspEngine.reset()
        safetyGuard.reset()
        safetyAssessment = safetyGuard.evaluate(0.0, 0.0, isNewStringMode, selectedInstrument.isBass)
        val first = currentTuning?.strings?.find { it.stringNum == activeString } ?: currentTuning?.strings?.firstOrNull()
        if (first != null) {
            val shiftedMidi = VirtualGuitarEngine.midiForStringFret(first.midi, 0, capo)
            activeString = first.stringNum
            displayNote = if (capo > 0) VirtualGuitarEngine.midiToNoteName(shiftedMidi) else first.note
            targetHz = (VirtualGuitarEngine.midiToHz(shiftedMidi, a4Hz.toDouble()) * 100.0).roundToInt() / 100.0
            currentHz = 0.0
            cents = 0
            inTune = false
            isLocked = false
            idleGauge = true
            statusHint = "${selectedInstrument.labelZh} · ${currentTuning?.name ?: ""}" +
                if (capo > 0) "（Capo ${capo}品）" else ""
        }
    }

    // Drive string vibration animation at ~60fps ONLY while at least one string is actively vibrating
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

    fun applyPitchResult(res: PitchDspEngine.PitchResult) {
        displayNote = res.note
        cents = res.cents
        currentHz = res.hz
        targetHz = res.targetHz
        inTune = res.inTune
        isLocked = res.locked
        overTension = res.overTension
        idleGauge = false
        statusHint = res.hint
        stabilityPct = res.stabilityPercent
        centHistory = res.centHistory ?: FloatArray(0)
        if (res.matchedString > 0) {
            activeString = res.matchedString
        }
        val assessed = safetyGuard.evaluate(
            detectedHz = res.hz,
            targetHz = res.targetHz,
            isNewStringMode = isNewStringMode,
            isBass = selectedInstrument.isBass
        )
        safetyAssessment = assessed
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
                    isNewStringMode = isNewStringMode
                )
            }
        }
        if (res.locked && res.matchedString > 0) {
            val firstTimeForString = tunedMap[res.matchedString] != true
            tunedMap[res.matchedString] = true
            val requiredCount = ((currentTuning?.strings?.size ?: 6).coerceAtMost(4))
            if (!tunerSessionCompleteSent && tunedMap.size >= requiredCount) {
                tunerSessionCompleteSent = true
                OpsTelemetryClient.track(
                    "tuner_session_complete",
                    mapOf("tuning_id" to selectedTuningId, "locked_strings" to tunedMap.size)
                )
                OpsTelemetryClient.trackFirstMeaningfulActionIfNeeded(
                    actionType = "tuned_3_strings",
                    extra = mapOf("tuning_id" to selectedTuningId, "locked_strings" to tunedMap.size)
                )
            }
            if (pitchTrainMode && !pitchDrillRecorded && res.stabilityPercent >= 85) {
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
        val shiftedMidi = VirtualGuitarEngine.midiForStringFret(st.midi, 0, capo)
        val noteName = if (capo > 0) VirtualGuitarEngine.midiToNoteName(shiftedMidi) else st.note
        val freq = (VirtualGuitarEngine.midiToHz(shiftedMidi, a4Hz.toDouble()) * 100.0).roundToInt() / 100.0
        activeString = st.stringNum
        displayNote = noteName
        targetHz = freq
        val now = System.currentTimeMillis()
        stringPluckTimes[st.stringNum] = now
        animNowMs = now
        dspEngine.muteDetectionForMs(1500L)
        val warmth = when (selectedInstrument) {
            InstrumentPreset.NYLON_GUITAR -> 0.28
            InstrumentPreset.UKULELE -> 0.24
            InstrumentPreset.BASS -> 0.38
            else -> 0.20
        }
        audioEngine.pluckString(
            stringNum = st.stringNum,
            midi = shiftedMidi,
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
                "capo" to capo,
                "string_num" to st.stringNum,
                "note" to noteName
            )
        )
        statusHint = "🔊 ${selectedInstrument.labelZh} · ${st.stringNum}弦 ($noteName · ${freq}Hz)"
    }

    fun startMicCapture() {
        val ok = audioEngine.startMicrophoneStream(22050) { buf, len ->
            val t = latestTuning
            val m = latestMode
            val act = latestActiveString
            val c = latestCapo
            val a4 = latestA4.toDouble()
            val curTargets = if (m == "chromatic") {
                emptyList()
            } else {
                t?.strings?.map { st ->
                    val mShifted = VirtualGuitarEngine.midiForStringFret(st.midi, 0, c)
                    val hzShifted = VirtualGuitarEngine.midiToHz(mShifted, a4)
                    val nName = if (c > 0) VirtualGuitarEngine.midiToNoteName(mShifted) else st.note
                    PitchDspEngine.TargetString(
                        st.stringNum,
                        nName,
                        nName.replace(Regex("[0-9-]"), ""),
                        mShifted,
                        hzShifted
                    )
                }.orEmpty()
            }
            val locked = if (m == "manual") act else null
            val out = dspEngine.pushPcm16(buf, len, curTargets, locked)
            if (out != null && !out.silent) {
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    applyPitchResult(out)
                }
            }
        }
        isListening = ok
        statusHint = if (ok) {
            "🎙️ 正在低延迟拾音 (稳态防跳变引擎运行中)"
        } else {
            "当前设备无可用麦克风"
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        OpsTelemetryClient.track("mic_permission_result", mapOf("granted" to granted))
        if (granted) startMicCapture()
        else statusHint = "未授予麦克风权限，请在系统设置中开启录音权限后调音"
    }

    DisposableEffect(Unit) {
        onDispose {
            audioEngine.stopMicrophoneStream()
        }
    }

    val recentSongIds = remember(learnerState.sessions) {
        learnerState.sessions.takeLast(5).flatMap { s -> s.attempts.map { it.songId } }.toSet()
    }
    val recommendations = remember(songs, learnerState.profile, learnerState.skills, recentSongIds) {
        LearnerEngine.recommendTop3(songs, learnerState.profile, learnerState.skills, recentSongIds)
    }
    val dueReviews = remember(learnerState.skills) {
        learnerState.dueReviewSkills(System.currentTimeMillis())
    }
    val requiredCompleteCount = (currentTuning?.strings?.size ?: 6).let { if (it >= 6) 4 else it }
    val isTuningCompleted = tunedMap.size >= requiredCompleteCount

    LaunchedEffect(recommendations.map { it.song.id }) {
        if (recommendations.isNotEmpty()) {
            OpsTelemetryClient.track(
                "recommend_impression",
                mapOf("song_ids" to recommendations.joinToString(",") { it.song.id })
            )
        }
    }

    if (showNominateDialog) {
        AlertDialog(
            onDismissRequest = { showNominateDialog = false },
            containerColor = Color(0xFF131A26),
            titleContentColor = Color(0xFFF8FAFC),
            textContentColor = Color(0xFFCBD5E1),
            title = { Text(stringResource(R.string.tuner_nominate_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.tuner_nominate_desc),
                        fontSize = 12.sp,
                        color = Color(0xFF94A3B8)
                    )
                    OutlinedTextField(
                        value = nominateInstrument,
                        onValueChange = { if (it.length <= 40) nominateInstrument = it },
                        singleLine = true,
                        label = { Text(stringResource(R.string.tuner_nominate_name_label)) },
                        placeholder = { Text(stringResource(R.string.tuner_nominate_name_hint)) },
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = nominateNote,
                        onValueChange = { if (it.length <= 120) nominateNote = it },
                        minLines = 2,
                        maxLines = 3,
                        label = { Text(stringResource(R.string.tuner_nominate_note_label)) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val trimmed = nominateInstrument.trim()
                    if (trimmed.isEmpty()) {
                        Toast.makeText(context, context.getString(R.string.tuner_nominate_empty_toast), Toast.LENGTH_SHORT).show()
                        return@TextButton
                    }
                    val noteTrimmed = nominateNote.trim()
                    OpsTelemetryClient.track(
                        "instrument_nomination",
                        mapOf(
                            "instrument_name" to trimmed,
                            "note" to noteTrimmed,
                            "current_tuning_id" to selectedTuningId
                        )
                    )
                    runCatching {
                        val prefs = context.getSharedPreferences("daishu_instrument_nominations", Context.MODE_PRIVATE)
                        val arr = org.json.JSONArray(prefs.getString("items", "[]") ?: "[]")
                        arr.put(
                            org.json.JSONObject().apply {
                                put("instrument_name", trimmed)
                                put("note", noteTrimmed)
                                put("current_tuning_id", selectedTuningId)
                                put("ts_ms", System.currentTimeMillis())
                            }
                        )
                        prefs.edit().putString("items", arr.toString()).apply()
                    }
                    nominateInstrument = ""
                    nominateNote = ""
                    showNominateDialog = false
                    Toast.makeText(
                        context,
                        context.getString(R.string.tuner_nominate_thanks_toast, trimmed),
                        Toast.LENGTH_SHORT
                    ).show()
                }) {
                    Text(stringResource(R.string.tuner_nominate_submit), color = Color(0xFF34D399), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showNominateDialog = false }) {
                    Text(stringResource(R.string.common_cancel), color = Color(0xFF94A3B8))
                }
            }
        )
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

            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = statusHint,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                color = if (inTune) Color(0xFF34D399) else if (overTension) Color(0xFFFB7185) else Color(0xFFCBD5E1)
            )

            // Phase B1: 4 层防断弦安全护栏与新换弦保护开关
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
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(safetyBgColor)
                    .border(1.dp, safetyBorderColor, RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp, vertical = 7.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "🛡️ ${safetyAssessment.warningTitle}",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = safetyTitleColor,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = stringResource(
                            if (isNewStringMode) R.string.tuner_new_string_on else R.string.tuner_new_string_off
                        ),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isNewStringMode) Color(0xFF042F2E) else Color(0xFF94A3B8),
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (isNewStringMode) Color(0xFF34D399) else Color(0xFF1E293B))
                            .clickable { isNewStringMode = !isNewStringMode }
                            .padding(horizontal = 7.dp, vertical = 3.dp)
                    )
                }
                if (safetyAssessment.level != TunerSafetyAlertLevel.SAFE || isNewStringMode) {
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = "${safetyAssessment.turnDirection} · ${safetyAssessment.warningBody}",
                        fontSize = 10.sp,
                        color = Color(0xFFE2E8F0)
                    )
                }
            }

            // 实时音高滚动波形轨迹带 (训练推弦音准与揉弦均匀度利器！)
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
                        listOf(false to "📈 音分轨迹", true to "🎯 推弦/延音训练").forEach { (isTrain, lbl) ->
                            val active = pitchTrainMode == isTrain
                            Text(
                                text = lbl,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (active) Color(0xFF042F2E) else Color(0xFF94A3B8),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(if (active) Color(0xFF10B981) else Color(0xFF131A26))
                                    .clickable {
                                        pitchTrainMode = isTrain
                                        pitchDrillRecorded = false
                                    }
                                    .padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                        }
                    }
                    if (!idleGauge) {
                        Text(
                            text = if (pitchTrainMode && stabilityPct >= 85) "延音稳! $stabilityPct% ✓" else "稳定度: $stabilityPct%",
                            fontSize = 10.sp,
                            color = if (stabilityPct >= 85) Color(0xFF34D399) else Color(0xFFFBBF24),
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                if (pitchTrainMode) {
                    Text(
                        text = if (pitchDrillRecorded) "✅ 已达成 ±5c 稳定延音训练，技能已记录！"
                        else "拨响单音或推弦并保持在绿色 ±5c 区间，稳定度 ≥ 85% 即达标",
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
                    if (pitchTrainMode) {
                        val bandHalf = (5f / 50f) * (midY - 4f)
                        drawRect(
                            color = Color(0x2210B981),
                            topLeft = Offset(0f, midY - bandHalf),
                            size = Size(size.width, bandHalf * 2f)
                        )
                    }
                    // 0 cent 绿色准音基准线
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

            if (mode != "chromatic" && currentTuning != null) {
                Spacer(modifier = Modifier.height(12.dp))
                InteractiveHeadstockPanel(
                    instrument = selectedInstrument,
                    tuning = currentTuning,
                    capo = capo,
                    a4Hz = a4Hz,
                    activeString = activeString,
                    tunedMap = tunedMap,
                    stringPluckTimes = stringPluckTimes,
                    animNowMs = animNowMs,
                    isLeftHanded = isLeftHanded,
                    onPluckString = { st -> pluckReferenceString(st) }
                )
            }
        }
    }

    val sideToolsColumn: @Composable (Modifier) -> Unit = { mod ->
        Column(modifier = mod, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (BuildConfig.ENABLE_DEV_TOOLS) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFF131A26))
                        .border(1.dp, Color(0xFF1F2B3E), RoundedCornerShape(14.dp))
                        .padding(12.dp)
                ) {
                    Text(
                        text = "🧪 拨弦信号模拟自测（注入真实含泛音 PCM 流验证 MPM 算法）",
                        fontSize = 11.sp,
                        color = Color(0xFF94A3B8)
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(-24 to "-24c", -7 to "-7c", 0 to "准音 0c", 14 to "+14c").forEach { (offsetCents, lbl) ->
                            Text(
                                text = lbl,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (offsetCents == 0) Color(0xFF34D399) else Color(0xFFE2E8F0),
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color(0xFF1C2536))
                                    .border(
                                        1.dp,
                                        if (offsetCents == 0) Color(0x8810B981) else Color(0xFF2A364D),
                                        RoundedCornerShape(8.dp)
                                    )
                                    .clickable {
                                        val targetStr = currentTuning?.strings?.find { it.stringNum == activeString }
                                            ?: currentTuning?.strings?.firstOrNull()
                                        if (targetStr != null) {
                                            val baseHz = a4Hz * 2.0.pow((targetStr.midi - 69.0) / 12.0)
                                            val simHz = baseHz * 2.0.pow(offsetCents / 1200.0)
                                            dspEngine.muteDetectionForMs(1500L)
                                            audioEngine.pluckFrequency(simHz, 1.3, 0.38)
                                            dspEngine.reset()
                                            val targets = if (mode == "chromatic") emptyList() else currentTuning?.strings?.map { it.toDspTarget() }.orEmpty()
                                            val locked = if (mode == "manual") activeString else null
                                            val pcm = audioEngine.generateSyntheticGuitarFrame(simHz, 22050, 2560)
                                            var res: PitchDspEngine.PitchResult? = null
                                            repeat(3) {
                                                res = dspEngine.pushPcm16(pcm, pcm.size, targets, locked)
                                            }
                                            res?.let { if (!it.silent) applyPitchResult(it) }
                                        }
                                    }
                                    .padding(vertical = 8.dp),
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            }

            // S6 次日续练与今日待复习卡片
            val rp = learnerState.resumePointer
            if (rp != null || dueReviews.isNotEmpty()) {
                val resumeSong = rp?.let { p -> songs.find { it.id == p.songId } }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFF10212D))
                        .border(1.dp, Color(0x7338BDF8), RoundedCornerShape(14.dp))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("🔁 接着练 · 续练闭环", color = Color(0xFF38BDF8), fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
                        val streak = learnerState.streakDays(LearnerEngine.formatDateUtc8(System.currentTimeMillis()))
                        if (streak > 0) {
                            Text("🔥 连续 $streak 天", color = Color(0xFFFBBF24), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    if (rp != null && resumeSong != null) {
                        val lastPct = (rp.lastBpmRatio * 100).roundToInt()
                        val nextPct = (rp.nextSuggestedBpmRatio * 100).roundToInt()
                        Text(
                            text = "继续上次：《${rp.songTitle}》${rp.sectionLabel} · 上次 ${lastPct}% → 今天试 ${nextPct}%",
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    if (dueReviews.isNotEmpty()) {
                        Text(
                            text = "⏰ 今日到期复习：${dueReviews.take(3).joinToString("、") { LearnerEngine.displaySkillName(it.skillId) }}",
                            color = Color(0xFF93C5FD),
                            fontSize = 11.sp
                        )
                    }
                    if (rp != null && resumeSong != null) {
                        Text(
                            text = "▶ 一键续练 (${(rp.nextSuggestedBpmRatio * 100).roundToInt()}% 速度)",
                            color = Color(0xFF042F2E),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(9.dp))
                                .background(Color(0xFF38BDF8))
                                .clickable {
                                    OpsTelemetryClient.track("resume_click", mapOf("song_id" to rp.songId, "section_id" to rp.sectionId))
                                    onOpenSongWithConfig(
                                        resumeSong,
                                        PracticeLaunchConfig(
                                            entry = "continue",
                                            initialSectionId = rp.sectionId,
                                            initialSpeed = rp.nextSuggestedBpmRatio,
                                            initialTranspose = rp.transposeSemitones,
                                            initialSimplify = rp.simplifyBarre,
                                            initialMode = rp.lastMode
                                        )
                                    )
                                }
                                .padding(horizontal = 12.dp, vertical = 7.dp)
                        )
                    }
                }
            }

            // S1 调音完成引导 + 1 个可跳过水平冷启动问题
            if (isTuningCompleted || (learnerState.profile.selfLevel == SelfLevel.UNSET && !learnerState.profile.onboardingAnswered)) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFF112224))
                        .border(1.dp, Color(0x8810B981), RoundedCornerShape(14.dp))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = if (isTuningCompleted) "🎉 琴已调好！想弹点什么？" else "🎸 告诉我你目前的吉他水平（可跳过）",
                        color = Color(0xFF34D399),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    if (learnerState.profile.selfLevel == SelfLevel.UNSET && !learnerState.profile.onboardingAnswered) {
                        Text("选一项即可为你精准推荐今天就能弹的 3 首歌：", color = Color(0xFFCBD5E1), fontSize = 11.sp)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(
                                SelfLevel.BEGINNER,
                                SelfLevel.FEW_CHORDS,
                                SelfLevel.STRUM_SING,
                                SelfLevel.ADVANCED
                            ).forEach { lvl ->
                                Text(
                                    text = lvl.labelZh,
                                    color = Color.White,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(Color(0xFF1C2536))
                                        .border(1.dp, Color(0xFF10B981), RoundedCornerShape(8.dp))
                                        .clickable { onUpdateProfile(lvl, true) }
                                        .padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                            Text(
                                text = "跳过",
                                color = Color(0xFF94A3B8),
                                fontSize = 11.sp,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color(0xFF0D131F))
                                    .clickable { onUpdateProfile(SelfLevel.BEGINNER, true) }
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }

            // S2 固定 3 张推荐卡：现在就能弹 / 再学 1 个和弦就能弹 / 偏好或热门
            if (recommendations.isNotEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFF131A26))
                        .border(1.dp, Color(0xFF1F2B3E), RoundedCornerShape(14.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("🎯 为你推荐的 3 首练习曲", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
                    recommendations.forEach { card ->
                        val accentColor = when (card.slotType) {
                            RecommendationSlot.PLAY_NOW -> Color(0xFF10B981)
                            RecommendationSlot.LEARN_ONE -> Color(0xFFF59E0B)
                            RecommendationSlot.PREFERENCE_HOT -> Color(0xFF38BDF8)
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(11.dp))
                                .background(Color(0xFF0B0F17))
                                .border(1.dp, accentColor.copy(alpha = 0.45f), RoundedCornerShape(11.dp))
                                .clickable {
                                    OpsTelemetryClient.track(
                                        "recommend_click",
                                        mapOf("slot" to card.slotType.name, "song_id" to card.song.id)
                                    )
                                    onOpenSongWithConfig(
                                        card.song,
                                        PracticeLaunchConfig(
                                            entry = "recommend",
                                            initialSpeed = 0.75,
                                            initialTranspose = card.arrangement.transposeSemitones,
                                            initialSimplify = card.arrangement.simplifyBarre,
                                            initialMode = PracticeMode.SLOW
                                        )
                                    )
                                }
                                .padding(10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(card.badge, color = accentColor, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold)
                                Text("《${card.song.title}》", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                Text(card.reason, color = Color(0xFFCBD5E1), fontSize = 11.sp)
                                Text(
                                    text = "${card.arrangement.key}调${if (card.arrangement.capo > 0) " · Capo ${card.arrangement.capo}品" else ""} · 和弦: ${card.arrangement.chords.take(4).joinToString("/")}",
                                    color = Color(0xFF94A3B8),
                                    fontSize = 10.sp
                                )
                            }
                            Text("去弹 ▸", color = accentColor, fontWeight = FontWeight.ExtraBold, fontSize = 12.sp)
                        }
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
        // 顶部乐器选择 + 调弦预设 + Capo + A4 校准栏 (借鉴 GuitarTuna 直观选琴选弦体验)
        val filteredTunings = remember(tunings, selectedInstrument) {
            tunings.filter { it.instrument == selectedInstrument.instrumentKey }.ifEmpty { tunings }
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xFF131A26))
                .border(1.dp, Color(0xFF1F2B3E), RoundedCornerShape(14.dp))
                .padding(11.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Row 1: 4 大乐器直观切换
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                InstrumentPreset.entries.forEach { preset ->
                    val sel = selectedInstrument == preset
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (sel) Color(0x2A10B981) else Color(0xFF0B0F17))
                            .border(
                                1.dp,
                                if (sel) Color(0xFF10B981) else Color(0xFF263248),
                                RoundedCornerShape(10.dp)
                            )
                            .clickable {
                                selectedInstrument = preset
                                if (preset.timbreMode > 0) {
                                    audioEngine.setGuitarTimbreMode(preset.timbreMode)
                                }
                                if (currentTuning?.instrument != preset.instrumentKey) {
                                    onTuningSelected(preset.defaultTuningId)
                                } else {
                                    val first = currentTuning.strings.firstOrNull()
                                    if (first != null) {
                                        statusHint = "已切换为 ${preset.labelZh}（${currentTuning.name}）"
                                    }
                                }
                            }
                            .padding(vertical = 6.dp, horizontal = 2.dp)
                    ) {
                        val instLabelRes = when (preset) {
                            InstrumentPreset.STEEL_GUITAR -> R.string.inst_steel_guitar
                            InstrumentPreset.NYLON_GUITAR -> R.string.inst_nylon_guitar
                            InstrumentPreset.UKULELE -> R.string.inst_ukulele
                            InstrumentPreset.BASS -> R.string.inst_bass
                            else -> null
                        }
                        Text(preset.icon, fontSize = 14.sp)
                        Text(
                            text = if (instLabelRes != null) stringResource(instLabelRes) else preset.labelZh,
                            fontSize = 10.sp,
                            fontWeight = if (sel) FontWeight.ExtraBold else FontWeight.Medium,
                            color = if (sel) Color(0xFF34D399) else Color(0xFFCBD5E1),
                            maxLines = 1
                        )
                    }
                }
            }

            // Row 2: 调弦预设横向滑动芯片 + Capo + A4
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                filteredTunings.forEach { preset ->
                    val sel = preset.id == selectedTuningId
                    Text(
                        text = preset.name.replace("调弦", "").trim(),
                        fontSize = 11.sp,
                        fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                        color = if (sel) Color(0xFF042F2E) else Color(0xFFCBD5E1),
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (sel) Color(0xFF38BDF8) else Color(0xFF0B0F17))
                            .border(1.dp, if (sel) Color(0xFF38BDF8) else Color(0xFF263248), RoundedCornerShape(8.dp))
                            .clickable { onTuningSelected(preset.id) }
                            .padding(horizontal = 9.dp, vertical = 5.dp)
                    )
                }
                Text(
                    text = stringResource(R.string.tuner_nominate_chip),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color(0xFF34D399),
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0x1E10B981))
                        .border(1.dp, Color(0x5510B981), RoundedCornerShape(8.dp))
                        .clickable { showNominateDialog = true }
                        .padding(horizontal = 9.dp, vertical = 5.dp)
                )
            }

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                // Capo 0..7 步进器
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFF0B0F17))
                        .border(1.dp, if (capo > 0) Color(0xFFF59E0B) else Color(0xFF263248), RoundedCornerShape(8.dp))
                        .padding(horizontal = 6.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = "−",
                        color = Color(0xFFFBBF24),
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clickable { capo = (capo - 1).coerceIn(0, 7) }
                            .padding(horizontal = 6.dp)
                    )
                    Text(
                        text = if (capo == 0) {
                            stringResource(R.string.tuner_capo_open)
                        } else {
                            stringResource(R.string.tuner_capo_fret, capo)
                        },
                        color = if (capo > 0) Color(0xFFFDE68A) else Color(0xFFCBD5E1),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "+",
                        color = Color(0xFFFBBF24),
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clickable { capo = (capo + 1).coerceIn(0, 7) }
                            .padding(horizontal = 6.dp)
                    )
                }

                // A4 基准频校准
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFF0B0F17))
                        .border(1.dp, Color(0xFF263248), RoundedCornerShape(8.dp))
                        .padding(horizontal = 6.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = "−",
                        color = Color(0xFF34D399),
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clickable {
                                a4Hz = (a4Hz - 1).coerceIn(415, 465)
                                dspEngine.a4Hz = a4Hz.toDouble()
                            }
                            .padding(horizontal = 6.dp)
                    )
                    Text(text = "A4=${a4Hz}Hz", color = Color(0xFFCBD5E1), fontSize = 11.sp)
                    Text(
                        text = "+",
                        color = Color(0xFF34D399),
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clickable {
                                a4Hz = (a4Hz + 1).coerceIn(415, 465)
                                dspEngine.a4Hz = a4Hz.toDouble()
                            }
                            .padding(horizontal = 6.dp)
                    )
                }
            }

            // Row 3: 一键进入全屏拟真吉他演奏台
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(
                        Brush.horizontalGradient(
                            listOf(Color(0xFF065F46), Color(0xFF1D4ED8))
                        )
                    )
                    .clickable {
                        onOpenVirtualGuitar(selectedInstrument, selectedTuningId, capo)
                    }
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.tuner_virtual_stage_title),
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = stringResource(R.string.tuner_virtual_stage_desc),
                        color = Color(0xFFD1FAE5),
                        fontSize = 10.sp
                    )
                }
                Text(
                    text = stringResource(R.string.tuner_virtual_stage_cta),
                    color = Color(0xFFFDE68A),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // 模式与拾音开关行
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(
                    "auto" to R.string.tuner_mode_auto,
                    "manual" to R.string.tuner_mode_manual,
                    "chromatic" to R.string.tuner_mode_chromatic
                ).forEach { (key, labelRes) ->
                    val selected = mode == key
                    Text(
                        text = stringResource(labelRes),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (selected) Color(0xFF042F2E) else Color(0xFFE2E8F0),
                        modifier = Modifier
                            .clip(RoundedCornerShape(9.dp))
                            .background(if (selected) Color(0xFF10B981) else Color(0xFF1C2536))
                            .clickable {
                                mode = key
                                dspEngine.reset()
                            }
                            .padding(horizontal = 10.dp, vertical = 7.dp)
                    )
                }
            }

            Text(
                text = stringResource(if (isListening) R.string.tuner_listening_on else R.string.tuner_listening_off),
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = if (isListening) Color(0xFF34D399) else Color(0xFFCBD5E1),
                modifier = Modifier
                    .clip(RoundedCornerShape(99.dp))
                    .background(if (isListening) Color(0x3310B981) else Color(0xFF1E293B))
                    .border(
                        1.dp,
                        if (isListening) Color(0xFF10B981) else Color(0xFF334155),
                        RoundedCornerShape(99.dp)
                    )
                    .clickable {
                        if (isListening) {
                            audioEngine.stopMicrophoneStream()
                            isListening = false
                        } else {
                            val hasPerm = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.RECORD_AUDIO
                            ) == PackageManager.PERMISSION_GRANTED
                            if (hasPerm) startMicCapture()
                            else showMicPrePrompt = true
                        }
                    }
                    .padding(horizontal = 12.dp, vertical = 7.dp)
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
    animNowMs: Long,
    isLeftHanded: Boolean = false,
    onPluckString: (TuningStringItem) -> Unit
) {
    val strings = tuning.strings
    if (strings.isEmpty()) return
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
                    text = "Capo ${capo}品",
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
            .clickable(onClick = onClick)
            .padding(horizontal = 7.dp, vertical = 6.dp)
    ) {
        Column {
            Text("${st.stringNum}弦", fontSize = 9.sp, color = Color(0xFF94A3B8))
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

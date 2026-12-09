package com.daishu.makamtuner.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.daishu.makamtuner.R
import com.daishu.makamtuner.billing.MakamEntitlementSnapshot
import com.daishu.makamtuner.billing.MakamProFeature
import com.daishu.makamtuner.core.CourseTarget
import com.daishu.makamtuner.core.HOLDRIAN_COMMA_CENTS
import com.daishu.makamtuner.core.MakamAudioIo
import com.daishu.makamtuner.core.MakamInstrument
import com.daishu.makamtuner.core.MakamSafetyGuard
import com.daishu.makamtuner.core.MakamSafetyLevel
import com.daishu.makamtuner.core.MakamTheoryCatalog
import com.daishu.makamtuner.core.MicrotonalPitchEngine
import com.daishu.makamtuner.core.MicrotonalTarget
import com.daishu.makamtuner.telemetry.MakamTelemetryClient
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MakamTunerScreen(
    audioIo: MakamAudioIo,
    entitlement: MakamEntitlementSnapshot,
    selectedPresetId: String,
    onSelectPreset: (String) -> Unit,
    a4Hz: Int,
    onA4HzChange: (Int) -> Unit,
    kararTranspose: Int,
    onKararTransposeChange: (Int) -> Unit,
    customCentOffset: Int,
    onCustomCentOffsetChange: (Int) -> Unit,
    solfegeFirst: Boolean,
    onSolfegeFirstChange: (Boolean) -> Unit,
    mode: String,
    onModeChange: (String) -> Unit,
    isNewStringMode: Boolean,
    onNewStringModeChange: (Boolean) -> Unit,
    lockedCourseIndex: Int,
    onLockedCourseIndexChange: (Int) -> Unit,
    onOpenPaywall: (String) -> Unit
) {
    val context = LocalContext.current
    val lang = remember { Locale.getDefault().language.lowercase(Locale.US) }
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val dspEngine = remember { MicrotonalPitchEngine(22050, 2048, 512) }
    val safetyGuard = remember { MakamSafetyGuard() }

    val preset = MakamTheoryCatalog.TUNING_PRESETS.firstOrNull { it.id == selectedPresetId }
        ?: MakamTheoryCatalog.TUNING_PRESETS.first()

    var isListening by remember { mutableStateOf(false) }
    var isRepeatPluckOn by remember { mutableStateOf(false) }
    var showMicPrePrompt by remember { mutableStateOf(false) }

    var showNominateDialog by remember { mutableStateOf(false) }
    var nominateName by remember { mutableStateOf("") }
    var nominateNote by remember { mutableStateOf("") }

    var detectedHz by remember { mutableDoubleStateOf(0.0) }
    var targetHz by remember { mutableDoubleStateOf(preset.courses.first().targetHz(a4Hz.toDouble(), kararTranspose, 0.0)) }
    var matchedLabel by remember { mutableStateOf(preset.courses.first().displayTitle(kararTranspose, solfegeFirst)) }
    var matchedSubLabel by remember { mutableStateOf(preset.courses.first().localizedName(lang)) }
    var cents by remember { mutableIntStateOf(0) }
    var inTune by remember { mutableStateOf(false) }
    var isLocked by remember { mutableStateOf(false) }
    var wasLocked by remember { mutableStateOf(false) }
    var stabilityPct by remember { mutableIntStateOf(0) }
    var activeCourseIdx by remember { mutableIntStateOf(lockedCourseIndex) }
    val tunedCourses = remember { mutableStateMapOf<Int, Boolean>() }

    var safetyAssessment by remember {
        mutableStateOf(safetyGuard.evaluate(0.0, 0.0, isNewStringMode = isNewStringMode))
    }
    var lastHapticMs by remember { mutableLongStateOf(0L) }
    var lastA11yAnnounceMs by remember { mutableLongStateOf(0L) }
    var a11yAnnouncement by remember { mutableStateOf("") }

    val activeCourse: CourseTarget = preset.courses.firstOrNull { it.courseIndex == activeCourseIdx }
        ?: preset.courses.first()

    val effectiveOffsetCents = if (entitlement.canAccess(MakamProFeature.CUSTOM_CENT_OFFSET)) {
        customCentOffset.toDouble()
    } else {
        0.0
    }

    val targets = remember(preset, a4Hz, kararTranspose, effectiveOffsetCents, solfegeFirst, lang) {
        preset.courses.map { c ->
            MicrotonalTarget(
                id = c.courseIndex,
                label = c.displayTitle(kararTranspose, solfegeFirst),
                subLabel = c.localizedName(lang),
                targetHz = c.targetHz(a4Hz.toDouble(), kararTranspose, effectiveOffsetCents),
                toleranceCents = 4.0,
                centOffsetFrom12Tet = c.centOffset,
                isThinSteel = c.isThinSteel,
                hasOctaveBamString = c.hasOctaveBamString
            )
        }
    }

    LaunchedEffect(preset.id, a4Hz, kararTranspose, effectiveOffsetCents, solfegeFirst, activeCourseIdx, lang) {
        val c = preset.courses.firstOrNull { it.courseIndex == activeCourseIdx } ?: preset.courses.first()
        matchedLabel = c.displayTitle(kararTranspose, solfegeFirst)
        matchedSubLabel = c.localizedName(lang)
        targetHz = c.targetHz(a4Hz.toDouble(), kararTranspose, effectiveOffsetCents)
        if (isRepeatPluckOn) {
            audioIo.updateRepeatPluckFreq(targetHz)
        }
    }

    val latestTargets by rememberUpdatedState(targets)
    val latestMode by rememberUpdatedState(mode)
    val latestLockedCourse by rememberUpdatedState(lockedCourseIndex)
    val latestPreset by rememberUpdatedState(preset)
    val latestNewString by rememberUpdatedState(isNewStringMode)

    val animatedCents by animateFloatAsState(
        targetValue = cents.coerceIn(-50, 50).toFloat(),
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessLow),
        label = "MakamNeedle"
    )

    fun triggerHaptic(durationMs: Long = 45L, minCooldownMs: Long = 2000L) {
        val now = System.currentTimeMillis()
        if (now - lastHapticMs < minCooldownMs) return
        lastHapticMs = now
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vm?.defaultVibrator?.vibrate(VibrationEffect.createOneShot(durationMs, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                val v = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    v?.vibrate(VibrationEffect.createOneShot(durationMs, VibrationEffect.DEFAULT_AMPLITUDE))
                } else {
                    @Suppress("DEPRECATION")
                    v?.vibrate(durationMs)
                }
            }
        }
    }

    fun startCapture() {
        isRepeatPluckOn = false
        audioIo.stopRepeatPluck()
        dspEngine.reset()
        safetyGuard.reset()
        wasLocked = false
        val ok = audioIo.startMicCapture(22050) { buf, len ->
            val lockedId = if (latestMode == "manual") latestLockedCourse else null
            val res = dspEngine.pushPcm16(buf, len, latestTargets, lockedId)
            if (res != null && !res.silent) {
                val matchedCourse = latestPreset.courses.firstOrNull { it.courseIndex == res.matchedId }
                    ?: latestPreset.courses.first()
                val safety = safetyGuard.evaluate(
                    detectedHz = res.detectedHz,
                    targetHz = res.targetHz,
                    isNewStringMode = latestNewString,
                    isThinSteel = matchedCourse.isThinSteel,
                    hasOctaveBamString = matchedCourse.hasOctaveBamString,
                    courseId = matchedCourse.courseIndex
                )
                mainHandler.post {
                    val prevSafety = safetyAssessment.level
                    val prevLabel = matchedLabel
                    detectedHz = res.detectedHz
                    targetHz = res.targetHz
                    matchedLabel = res.matchedLabel
                    matchedSubLabel = res.matchedSubLabel
                    cents = res.clampedCents
                    inTune = res.inTune
                    val newlyLocked = !wasLocked && res.isLocked
                    wasLocked = res.isLocked
                    isLocked = res.isLocked
                    stabilityPct = res.stabilityPct
                    activeCourseIdx = matchedCourse.courseIndex
                    safetyAssessment = safety
                    if (res.isLocked) {
                        tunedCourses[matchedCourse.courseIndex] = true
                    }

                    // Throttled TalkBack announcement ONLY on lock, note change, or safety state change (>= 2s cooldown)
                    val nowMs = System.currentTimeMillis()
                    if (newlyLocked) {
                        a11yAnnouncement = context.getString(R.string.tuner_a11y_locked, res.matchedLabel, res.stabilityPct)
                        lastA11yAnnounceMs = nowMs
                        audioIo.playLockChime()
                        triggerHaptic(durationMs = 24L, minCooldownMs = 600L)
                    } else if ((safety.level != prevSafety || res.matchedLabel != prevLabel) &&
                        (nowMs - lastA11yAnnounceMs) >= 2000L
                    ) {
                        a11yAnnouncement = context.getString(R.string.tuner_a11y_course_fmt, res.matchedLabel, res.matchedSubLabel)
                        lastA11yAnnounceMs = nowMs
                    }
                    if (safety.triggerHapticWarning) {
                        triggerHaptic(durationMs = 50L, minCooldownMs = 2000L)
                    }
                }
            }
        }
        isListening = ok
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        MakamTelemetryClient.track("mic_permission_result", mapOf("granted" to granted))
        if (granted) startCapture()
    }

    DisposableEffect(Unit) {
        onDispose {
            mainHandler.removeCallbacksAndMessages(null)
            audioIo.stopMicCapture()
            audioIo.stopRepeatPluck()
        }
    }

    if (showMicPrePrompt) {
        AlertDialog(
            onDismissRequest = { showMicPrePrompt = false },
            containerColor = Color(0xFF131B29),
            titleContentColor = Color(0xFFF8FAFC),
            textContentColor = Color(0xFFCBD5E1),
            title = { Text(stringResource(R.string.mic_dialog_title)) },
            text = { Text(stringResource(R.string.mic_dialog_body), fontSize = 13.sp) },
            confirmButton = {
                TextButton(onClick = {
                    showMicPrePrompt = false
                    permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }) {
                    Text(stringResource(R.string.mic_dialog_allow), color = Color(0xFF34D399))
                }
            },
            dismissButton = {
                TextButton(onClick = { showMicPrePrompt = false }) {
                    Text(stringResource(R.string.mic_dialog_deny), color = Color(0xFF94A3B8))
                }
            }
        )
    }

    if (showNominateDialog) {
        AlertDialog(
            onDismissRequest = { showNominateDialog = false },
            containerColor = Color(0xFF131B29),
            titleContentColor = Color(0xFFF8FAFC),
            textContentColor = Color(0xFFCBD5E1),
            title = { Text(stringResource(R.string.nominate_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.nominate_desc), fontSize = 12.sp, color = Color(0xFF94A3B8))
                    OutlinedTextField(
                        value = nominateName,
                        onValueChange = { if (it.length <= 40) nominateName = it },
                        singleLine = true,
                        label = { Text(stringResource(R.string.nominate_name_label)) },
                        placeholder = { Text(stringResource(R.string.nominate_name_hint)) },
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = nominateNote,
                        onValueChange = { if (it.length <= 120) nominateNote = it },
                        minLines = 2,
                        maxLines = 3,
                        label = { Text(stringResource(R.string.nominate_note_label)) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val trimmed = nominateName.trim()
                    if (trimmed.isEmpty()) {
                        Toast.makeText(context, context.getString(R.string.nominate_empty_toast), Toast.LENGTH_SHORT).show()
                        return@TextButton
                    }
                    MakamTelemetryClient.saveLocalNomination(trimmed, nominateNote.trim(), preset.id)
                    MakamTelemetryClient.track(
                        "instrument_nomination",
                        mapOf("instrument_name" to trimmed, "preset_id" to preset.id)
                    )
                    nominateName = ""
                    nominateNote = ""
                    showNominateDialog = false
                    Toast.makeText(context, context.getString(R.string.nominate_thanks_toast, trimmed), Toast.LENGTH_SHORT).show()
                }) {
                    Text(stringResource(R.string.nominate_submit), color = Color(0xFF34D399), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showNominateDialog = false }) {
                    Text(stringResource(R.string.common_cancel), color = Color(0xFF94A3B8))
                }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // 1. Instrument & Düzen Selector + Tekne Boyu + Calibration
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xFF131B29))
                .border(1.dp, Color(0xFF223047), RoundedCornerShape(14.dp))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.tuner_presets_heading),
                    color = Color(0xFF94A3B8),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = stringResource(
                        if (solfegeFirst) R.string.tuner_solfege_first else R.string.tuner_letter_first
                    ),
                    color = Color(0xFF38BDF8),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0x1E38BDF8))
                        .semantics { role = Role.Button }
                        .clickable { onSolfegeFirstChange(!solfegeFirst) }
                        .padding(horizontal = 7.dp, vertical = 3.dp)
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                MakamTheoryCatalog.TUNING_PRESETS.forEach { item ->
                    val sel = item.id == preset.id
                    val unlocked = entitlement.canUseTuning(item)
                    val title = item.localizedTitle(lang)
                    val label = if (unlocked) title else "🔒 $title"
                    Text(
                        text = label,
                        fontSize = 11.sp,
                        fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                        color = if (sel) Color(0xFF042F2E) else if (unlocked) Color(0xFFE2E8F0) else Color(0xFFFBBF24),
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (sel) Color(0xFF10B981) else Color(0xFF0B1018))
                            .border(
                                1.dp,
                                if (sel) Color(0xFF10B981) else if (unlocked) Color(0xFF263248) else Color(0x55F59E0B),
                                RoundedCornerShape(8.dp)
                            )
                            .semantics { role = Role.Button }
                            .clickable {
                                if (!unlocked) {
                                    onOpenPaywall("tuning:${item.id}")
                                } else {
                                    tunedCourses.clear()
                                    onSelectPreset(item.id)
                                    val first = item.courses.first()
                                    onLockedCourseIndexChange(first.courseIndex)
                                    activeCourseIdx = first.courseIndex
                                    safetyGuard.reset()
                                }
                            }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
                Text(
                    text = stringResource(R.string.nominate_chip),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color(0xFF34D399),
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0x1E10B981))
                        .border(1.dp, Color(0x5510B981), RoundedCornerShape(8.dp))
                        .semantics { role = Role.Button }
                        .clickable { showNominateDialog = true }
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }

            // Tekne Boyu (Bowl Size) -> Safe Karar Quick Selector (switches to Uzun Sap on 42cm+ La Karar)
            if (preset.family == MakamInstrument.BAGLAMA_SHORT || preset.family == MakamInstrument.BAGLAMA_LONG) {
                Text(
                    text = stringResource(R.string.tuner_tekne_heading),
                    color = Color(0xFF64748B),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    MakamTheoryCatalog.TEKNE_KARAR_GUIDES.forEach { guide ->
                        val active = if (guide.recommendedPresetId != null) {
                            preset.id == guide.recommendedPresetId && kararTranspose == guide.semitoneShift
                        } else {
                            preset.family == MakamInstrument.BAGLAMA_SHORT && kararTranspose == guide.semitoneShift
                        }
                        val noteTxt = if (solfegeFirst) guide.kararTr else guide.kararEn
                        Text(
                            text = "${guide.bowlCmLabel} → $noteTxt",
                            fontSize = 10.sp,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                            color = if (active) Color(0xFF042F2E) else Color(0xFFCBD5E1),
                            modifier = Modifier
                                .clip(RoundedCornerShape(7.dp))
                                .background(if (active) Color(0xFFF59E0B) else Color(0xFF0B1018))
                                .border(
                                    1.dp,
                                    if (active) Color(0xFFF59E0B) else Color(0xFF263248),
                                    RoundedCornerShape(7.dp)
                                )
                                .semantics { role = Role.Button }
                                .clickable {
                                    if (guide.recommendedPresetId != null) {
                                        tunedCourses.clear()
                                        onSelectPreset(guide.recommendedPresetId)
                                        onLockedCourseIndexChange(1)
                                        activeCourseIdx = 1
                                    } else if (preset.family == MakamInstrument.BAGLAMA_LONG) {
                                        tunedCourses.clear()
                                        onSelectPreset("baglama_kisa_duzen")
                                        onLockedCourseIndexChange(1)
                                        activeCourseIdx = 1
                                    }
                                    onKararTransposeChange(guide.semitoneShift)
                                    safetyGuard.reset()
                                }
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            // Karar Transpose + A4 Calibration + Pro Custom Cent/Koma Offset
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFF0B1018))
                        .border(1.dp, if (kararTranspose != 0) Color(0xFFF59E0B) else Color(0xFF263248), RoundedCornerShape(8.dp))
                        .padding(horizontal = 5.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = "−",
                        color = Color(0xFFFBBF24),
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .semantics { role = Role.Button }
                            .clickable { onKararTransposeChange((kararTranspose - 1).coerceIn(-6, 5)) }
                            .padding(horizontal = 6.dp)
                    )
                    Text(
                        text = if (kararTranspose == 0) {
                            stringResource(R.string.tuner_karar_open)
                        } else {
                            stringResource(
                                R.string.tuner_karar_shift,
                                if (kararTranspose > 0) "+$kararTranspose" else "$kararTranspose"
                            )
                        },
                        color = if (kararTranspose != 0) Color(0xFFFDE68A) else Color(0xFFCBD5E1),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "+",
                        color = Color(0xFFFBBF24),
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .semantics { role = Role.Button }
                            .clickable { onKararTransposeChange((kararTranspose + 1).coerceIn(-6, 5)) }
                            .padding(horizontal = 6.dp)
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFF0B1018))
                        .border(1.dp, Color(0xFF263248), RoundedCornerShape(8.dp))
                        .padding(horizontal = 5.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = "−",
                        color = Color(0xFF34D399),
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .semantics { role = Role.Button }
                            .clickable { onA4HzChange((a4Hz - 1).coerceIn(415, 465)) }
                            .padding(horizontal = 6.dp)
                    )
                    Text(
                        text = stringResource(R.string.tuner_a4_fmt, a4Hz),
                        color = Color(0xFFCBD5E1),
                        fontSize = 11.sp
                    )
                    Text(
                        text = "+",
                        color = Color(0xFF34D399),
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .semantics { role = Role.Button }
                            .clickable { onA4HzChange((a4Hz + 1).coerceIn(415, 465)) }
                            .padding(horizontal = 6.dp)
                    )
                }

                val canCustomOffset = entitlement.canAccess(MakamProFeature.CUSTOM_CENT_OFFSET)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFF0B1018))
                        .border(
                            1.dp,
                            if (canCustomOffset && customCentOffset != 0) Color(0xFF38BDF8) else Color(0xFF263248),
                            RoundedCornerShape(8.dp)
                        )
                        .semantics { role = Role.Button }
                        .clickable(enabled = !canCustomOffset) { onOpenPaywall("custom_offset") }
                        .padding(horizontal = 5.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = "−",
                        color = if (canCustomOffset) Color(0xFF38BDF8) else Color(0xFF64748B),
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .semantics { role = Role.Button }
                            .clickable {
                                if (!canCustomOffset) onOpenPaywall("custom_offset")
                                else onCustomCentOffsetChange((customCentOffset - 5).coerceIn(-50, 50))
                            }
                            .padding(horizontal = 5.dp)
                    )
                    val offsetText = if (canCustomOffset) {
                        val sign = if (customCentOffset > 0) "+" else ""
                        stringResource(R.string.tuner_offset_fmt, "$sign$customCentOffset")
                    } else {
                        stringResource(R.string.tuner_offset_locked)
                    }
                    Text(
                        text = offsetText,
                        color = if (canCustomOffset) Color(0xFFBAE6FD) else Color(0xFFFBBF24),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "+",
                        color = if (canCustomOffset) Color(0xFF38BDF8) else Color(0xFF64748B),
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .semantics { role = Role.Button }
                            .clickable {
                                if (!canCustomOffset) onOpenPaywall("custom_offset")
                                else onCustomCentOffsetChange((customCentOffset + 5).coerceIn(-50, 50))
                            }
                            .padding(horizontal = 5.dp)
                    )
                }
            }
        }

        // 2. Mode, Mic & Hands-Free Repeat Pluck Controls
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("auto" to R.string.tuner_mode_auto, "manual" to R.string.tuner_mode_manual).forEach { (key, resId) ->
                    val sel = mode == key
                    Text(
                        text = stringResource(resId),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (sel) Color(0xFF042F2E) else Color(0xFFE2E8F0),
                        modifier = Modifier
                            .clip(RoundedCornerShape(9.dp))
                            .background(if (sel) Color(0xFF10B981) else Color(0xFF1C2536))
                            .semantics { role = Role.Button }
                            .clickable {
                                onModeChange(key)
                                dspEngine.reset()
                            }
                            .padding(horizontal = 10.dp, vertical = 7.dp)
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                val activeTargetHz = activeCourse.targetHz(a4Hz.toDouble(), kararTranspose, effectiveOffsetCents)
                Text(
                    text = stringResource(
                        if (isRepeatPluckOn) R.string.tuner_repeat_pluck_on else R.string.tuner_repeat_pluck_off
                    ),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isRepeatPluckOn) Color(0xFF042F2E) else Color(0xFFBAE6FD),
                    modifier = Modifier
                        .clip(RoundedCornerShape(99.dp))
                        .background(if (isRepeatPluckOn) Color(0xFF38BDF8) else Color(0xFF1E293B))
                        .border(
                            1.dp,
                            if (isRepeatPluckOn) Color(0xFF38BDF8) else Color(0xFF334155),
                            RoundedCornerShape(99.dp)
                        )
                        .semantics { role = Role.Button }
                        .clickable {
                            if (isRepeatPluckOn) {
                                audioIo.stopRepeatPluck()
                                isRepeatPluckOn = false
                            } else {
                                isListening = false
                                isRepeatPluckOn = true
                                audioIo.startRepeatPluck(activeTargetHz)
                            }
                        }
                        .padding(horizontal = 10.dp, vertical = 7.dp)
                )

                Text(
                    text = stringResource(if (isListening) R.string.tuner_listening_on else R.string.tuner_listening_off),
                    fontSize = 11.sp,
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
                        .semantics { role = Role.Button }
                        .clickable {
                            if (isListening) {
                                audioIo.stopMicCapture()
                                isListening = false
                            } else {
                                val hasPerm = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.RECORD_AUDIO
                                ) == PackageManager.PERMISSION_GRANTED
                                if (hasPerm) startCapture() else showMicPrePrompt = true
                            }
                        }
                        .padding(horizontal = 12.dp, vertical = 7.dp)
                )
            }
        }

        // 3. Microtonal Gauge Card (TalkBack throttled live announcement without 43Hz spam)
        val overTension = safetyAssessment.level == MakamSafetyLevel.DANGER_OVER_TARGET
        val hintText = when {
            isLocked -> stringResource(R.string.tuner_locked_badge, stabilityPct)
            detectedHz <= 0.0 -> preset.subtitleEn
            inTune -> stringResource(R.string.tuner_hint_in_tune)
            cents < -12 -> stringResource(R.string.tuner_hint_tighten)
            cents < -4 -> stringResource(R.string.tuner_hint_tighten_fine)
            cents > 12 -> stringResource(R.string.tuner_hint_loosen)
            else -> stringResource(R.string.tuner_hint_loosen_fine)
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0xFF131B29))
                .border(1.dp, Color(0xFF223047), RoundedCornerShape(16.dp))
                .padding(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(140.dp)
            ) {
                val w = size.width
                val h = size.height
                val cx = w / 2f
                val cy = h - 10f
                val radius = min(w * 0.40f, h - 18f)

                drawArc(
                    color = Color(0xFF223047),
                    startAngle = 180f,
                    sweepAngle = 180f,
                    useCenter = false,
                    topLeft = Offset(cx - radius, cy - radius),
                    size = Size(radius * 2, radius * 2),
                    style = Stroke(width = 12f, cap = StrokeCap.Round)
                )
                drawArc(
                    color = Color(0x6610B981),
                    startAngle = 262f,
                    sweepAngle = 16f,
                    useCenter = false,
                    topLeft = Offset(cx - radius, cy - radius),
                    size = Size(radius * 2, radius * 2),
                    style = Stroke(width = 14f, cap = StrokeCap.Round)
                )

                val angleDeg = 270f + (animatedCents / 50f) * 82f
                val angleRad = angleDeg * (PI / 180.0)
                val needleLen = radius * 0.86f
                val nx = cx + (cos(angleRad) * needleLen).toFloat()
                val ny = cy + (sin(angleRad) * needleLen).toFloat()
                val needleColor = when {
                    overTension -> Color(0xFFF43F5E)
                    inTune -> Color(0xFF34D399)
                    else -> Color(0xFFFBBF24)
                }
                drawLine(needleColor, Offset(cx, cy), Offset(nx, ny), strokeWidth = 6f, cap = StrokeCap.Round)
                drawCircle(needleColor, radius = 9f, center = Offset(cx, cy))
            }

            Text(
                text = "$matchedLabel · $matchedSubLabel",
                fontSize = 24.sp,
                fontWeight = FontWeight.ExtraBold,
                color = when {
                    overTension -> Color(0xFFF43F5E)
                    inTune -> Color(0xFF34D399)
                    else -> Color(0xFFF8FAFC)
                },
                modifier = Modifier.semantics {
                    if (a11yAnnouncement.isNotEmpty()) {
                        contentDescription = a11yAnnouncement
                        liveRegion = LiveRegionMode.Polite
                    }
                }
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val centSigned = if (cents > 0) "+$cents" else "$cents"
                val komaSigned = String.format(Locale.US, "%+.1fk", cents / HOLDRIAN_COMMA_CENTS)
                Text(
                    text = "${stringResource(R.string.tuner_cents_fmt, centSigned)} ($komaSigned)",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (inTune) Color(0xFF34D399) else Color(0xFFFBBF24),
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xFF1E293B))
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                )
                Text(
                    text = if (detectedHz > 0.0) {
                        stringResource(
                            R.string.tuner_target_hz_fmt,
                            String.format(Locale.US, "%.1f", detectedHz),
                            String.format(Locale.US, "%.1f", targetHz)
                        )
                    } else {
                        stringResource(R.string.tuner_waiting_input)
                    },
                    fontSize = 12.sp,
                    color = Color(0xFF94A3B8)
                )
            }

            Text(
                text = hintText,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                color = if (isLocked) Color(0xFF34D399) else Color(0xFFCBD5E1)
            )

            // Multi-Layer Anti-String-Break, Wrong-Peg & Over-Loose Guard Banner
            val safetyBg = when (safetyAssessment.level) {
                MakamSafetyLevel.DANGER_OVER_TARGET -> Color(0xFF450A0A)
                MakamSafetyLevel.WRONG_PEG_NO_CHANGE -> Color(0xFF431407)
                MakamSafetyLevel.BAM_OCTAVE_CONFUSION -> Color(0xFF3B2406)
                MakamSafetyLevel.CAUTION_HIGH_TENSION -> Color(0xFF422006)
                MakamSafetyLevel.EXTREME_FLAT_LOOSE -> Color(0xFF0C2438)
                else -> Color(0xFF0B1018)
            }
            val safetyBorder = when (safetyAssessment.level) {
                MakamSafetyLevel.DANGER_OVER_TARGET -> Color(0xFFF43F5E)
                MakamSafetyLevel.WRONG_PEG_NO_CHANGE -> Color(0xFFFB923C)
                MakamSafetyLevel.BAM_OCTAVE_CONFUSION -> Color(0xFFF59E0B)
                MakamSafetyLevel.CAUTION_HIGH_TENSION -> Color(0xFFFBBF24)
                MakamSafetyLevel.EXTREME_FLAT_LOOSE -> Color(0xFF38BDF8)
                else -> Color(0xFF1F2B3E)
            }
            val safetyTitle = when (safetyAssessment.level) {
                MakamSafetyLevel.DANGER_OVER_TARGET -> stringResource(R.string.safety_danger_title)
                MakamSafetyLevel.WRONG_PEG_NO_CHANGE -> stringResource(R.string.safety_wrong_peg_title)
                MakamSafetyLevel.CAUTION_HIGH_TENSION -> stringResource(R.string.safety_caution_title)
                MakamSafetyLevel.BAM_OCTAVE_CONFUSION -> stringResource(R.string.safety_bam_title)
                MakamSafetyLevel.EXTREME_FLAT_LOOSE -> stringResource(R.string.safety_extreme_flat_title)
                MakamSafetyLevel.FLAT_NEEDS_TIGHTEN -> stringResource(R.string.safety_flat_title)
                MakamSafetyLevel.SAFE -> stringResource(R.string.safety_ready_title)
            }
            val semiStr = String.format(Locale.US, "%.1f", safetyAssessment.semitonesAboveTarget)
            val safetyBody = when (safetyAssessment.level) {
                MakamSafetyLevel.DANGER_OVER_TARGET -> stringResource(R.string.safety_danger_body, semiStr)
                MakamSafetyLevel.WRONG_PEG_NO_CHANGE -> stringResource(R.string.safety_wrong_peg_body)
                MakamSafetyLevel.CAUTION_HIGH_TENSION -> stringResource(R.string.safety_caution_body, semiStr)
                MakamSafetyLevel.BAM_OCTAVE_CONFUSION -> stringResource(R.string.safety_bam_body)
                MakamSafetyLevel.EXTREME_FLAT_LOOSE -> stringResource(R.string.safety_extreme_flat_body, semiStr)
                MakamSafetyLevel.FLAT_NEEDS_TIGHTEN -> stringResource(R.string.safety_flat_body, semiStr)
                MakamSafetyLevel.SAFE -> stringResource(R.string.safety_ready_body)
            }
            val isSafetyAlert = safetyAssessment.level == MakamSafetyLevel.DANGER_OVER_TARGET ||
                safetyAssessment.level == MakamSafetyLevel.WRONG_PEG_NO_CHANGE ||
                safetyAssessment.level == MakamSafetyLevel.BAM_OCTAVE_CONFUSION
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(safetyBg)
                    .border(1.dp, safetyBorder, RoundedCornerShape(10.dp))
                    .padding(10.dp)
                    .semantics {
                        contentDescription = "$safetyTitle. $safetyBody"
                        if (isSafetyAlert) {
                            liveRegion = LiveRegionMode.Assertive
                        }
                    },
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "🛡️ $safetyTitle",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (overTension) Color(0xFFFCA5A5) else Color(0xFF93C5FD),
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = stringResource(
                            if (isNewStringMode) R.string.safety_new_string_on else R.string.safety_new_string_off
                        ),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isNewStringMode) Color(0xFF042F2E) else Color(0xFF94A3B8),
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (isNewStringMode) Color(0xFF34D399) else Color(0xFF1E293B))
                            .semantics { role = Role.Button }
                            .clickable { onNewStringModeChange(!isNewStringMode) }
                            .padding(horizontal = 7.dp, vertical = 3.dp)
                    )
                }
                Text(text = safetyBody, fontSize = 10.sp, color = Color(0xFFE2E8F0), lineHeight = 14.sp)
            }
        }

        // 4. Interactive Course Cards (Dynamic Transposed Solfège + 7-Tel Accurate String Counts)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xFF131B29))
                .border(1.dp, Color(0xFF223047), RoundedCornerShape(14.dp))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = stringResource(R.string.tuner_courses_heading),
                color = Color(0xFF94A3B8),
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
            preset.courses.forEach { course ->
                val isCourseActive = activeCourse.courseIndex == course.courseIndex
                val isCourseTuned = tunedCourses[course.courseIndex] == true
                val cHz = course.targetHz(a4Hz.toDouble(), kararTranspose, effectiveOffsetCents)
                val courseName = course.localizedName(lang)
                val courseTitle = "$courseName · ${course.displayTitle(kararTranspose, solfegeFirst)}"
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(11.dp))
                        .background(
                            when {
                                isCourseTuned -> Color(0x2210B981)
                                isCourseActive -> Color(0xFF1A2538)
                                else -> Color(0xFF0B1018)
                            }
                        )
                        .border(
                            1.dp,
                            when {
                                isCourseTuned -> Color(0xFF10B981)
                                isCourseActive -> Color(0xFF38BDF8)
                                else -> Color(0xFF1F2B3E)
                            },
                            RoundedCornerShape(11.dp)
                        )
                        .semantics {
                            role = Role.Button
                            contentDescription = "$courseTitle, ${String.format(Locale.US, "%.1f", cHz)} Hz"
                        }
                        .clickable {
                            onLockedCourseIndexChange(course.courseIndex)
                            activeCourseIdx = course.courseIndex
                            onModeChange("manual")
                            matchedLabel = course.displayTitle(kararTranspose, solfegeFirst)
                            matchedSubLabel = courseName
                            targetHz = cHz
                            if (isRepeatPluckOn) {
                                audioIo.updateRepeatPluckFreq(cHz)
                            } else {
                                audioIo.playPluck(cHz)
                            }
                        }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = courseTitle,
                            color = Color(0xFFF8FAFC),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = stringResource(R.string.tuner_course_strings_fmt, course.stringCount),
                                color = Color(0xFF94A3B8),
                                fontSize = 10.sp
                            )
                            if (course.isThinSteel) {
                                Text(
                                    text = stringResource(R.string.tuner_course_thin_tag),
                                    color = Color(0xFFFBBF24),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            if (course.hasOctaveBamString) {
                                Text(
                                    text = stringResource(R.string.tuner_course_bam_tag),
                                    color = Color(0xFF38BDF8),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                    Text(
                        text = String.format(Locale.US, "%.1f Hz 🔊", cHz),
                        color = if (isCourseTuned) Color(0xFF34D399) else Color(0xFFE2E8F0),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }
        }
    }
}

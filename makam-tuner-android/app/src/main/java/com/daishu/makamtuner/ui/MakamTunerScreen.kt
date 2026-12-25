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
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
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
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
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
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Oud Luthier Zero-Scroll Single-Screen Tuner
 * Readable at 80cm on a music stand with oil-damped needle physics and
 * an integrated lacquer-red over-tension danger arc.
 */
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
    var showSetupDrawer by remember { mutableStateOf(false) }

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
    var dragAccum by remember { mutableFloatStateOf(0f) }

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

    // Oil-damped mechanical luthier needle physics (k=280, ζ=0.85)
    val animatedCents by animateFloatAsState(
        targetValue = cents.coerceIn(-50, 50).toFloat(),
        animationSpec = spring(dampingRatio = 0.85f, stiffness = 280f),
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

    fun selectCourseAndAudition(course: CourseTarget) {
        val cHz = course.targetHz(a4Hz.toDouble(), kararTranspose, effectiveOffsetCents)
        onLockedCourseIndexChange(course.courseIndex)
        activeCourseIdx = course.courseIndex
        onModeChange("manual")
        matchedLabel = course.displayTitle(kararTranspose, solfegeFirst)
        matchedSubLabel = course.localizedName(lang)
        targetHz = cHz
        if (isRepeatPluckOn) {
            audioIo.updateRepeatPluckFreq(cHz)
        } else {
            audioIo.playPluck(cHz)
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
                    } else if (res.clampedCents >= 18) {
                        // Tactile wall as pitch enters the lacquer-red high-tension arc
                        triggerHaptic(durationMs = 18L, minCooldownMs = 1200L)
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
            containerColor = LuthierPalette.WalnutCard,
            titleContentColor = LuthierPalette.ParchmentPrimary,
            textContentColor = LuthierPalette.ParchmentSecondary,
            title = { Text(stringResource(R.string.mic_dialog_title)) },
            text = { Text(stringResource(R.string.mic_dialog_body), fontSize = 13.sp) },
            confirmButton = {
                TextButton(onClick = {
                    showMicPrePrompt = false
                    permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }) {
                    Text(stringResource(R.string.mic_dialog_allow), color = LuthierPalette.JadeBright, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showMicPrePrompt = false }) {
                    Text(stringResource(R.string.mic_dialog_deny), color = LuthierPalette.ParchmentMuted)
                }
            }
        )
    }

    if (showNominateDialog) {
        AlertDialog(
            onDismissRequest = { showNominateDialog = false },
            containerColor = LuthierPalette.WalnutCard,
            titleContentColor = LuthierPalette.ParchmentPrimary,
            textContentColor = LuthierPalette.ParchmentSecondary,
            title = { Text(stringResource(R.string.nominate_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.nominate_desc), fontSize = 12.sp, color = LuthierPalette.ParchmentMuted)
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
                    Text(stringResource(R.string.nominate_submit), color = LuthierPalette.BrassLight, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showNominateDialog = false }) {
                    Text(stringResource(R.string.common_cancel), color = LuthierPalette.ParchmentMuted)
                }
            }
        )
    }

    // Luthier Setup Drawer (Preset, Tekne Boyu, Karar, A4, Offset, Mode, Solfège, New String)
    if (showSetupDrawer) {
        Dialog(onDismissRequest = { showSetupDrawer = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(LuthierPalette.WalnutCard)
                    .border(1.dp, LuthierPalette.CedarBorder, RoundedCornerShape(18.dp))
                    .padding(16.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.tuner_presets_heading),
                        color = LuthierPalette.ParchmentPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = stringResource(R.string.common_close),
                        color = LuthierPalette.BrassLight,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .semantics { role = Role.Button }
                            .clickable { showSetupDrawer = false }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }

                // Instrument & Düzen List
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    MakamTheoryCatalog.TUNING_PRESETS.forEach { item ->
                        val sel = item.id == preset.id
                        val unlocked = entitlement.canUseTuning(item)
                        val title = item.localizedTitle(lang)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            modifier = Modifier
                                .clip(RoundedCornerShape(9.dp))
                                .background(if (sel) LuthierPalette.BrassGold else LuthierPalette.WalnutBg)
                                .border(
                                    1.dp,
                                    if (sel) LuthierPalette.BrassLight else if (unlocked) LuthierPalette.CedarBorder else LuthierPalette.BrassGold.copy(alpha = 0.5f),
                                    RoundedCornerShape(9.dp)
                                )
                                .semantics { role = Role.Button }
                                .clickable {
                                    if (!unlocked) {
                                        showSetupDrawer = false
                                        onOpenPaywall("tuning:${item.id}")
                                    } else {
                                        tunedCourses.clear()
                                        onSelectPreset(item.id)
                                        val first = item.courses.first()
                                        onLockedCourseIndexChange(first.courseIndex)
                                        activeCourseIdx = first.courseIndex
                                        safetyGuard.reset()
                                        showSetupDrawer = false
                                    }
                                }
                                .padding(horizontal = 10.dp, vertical = 7.dp)
                        ) {
                            Text(
                                text = title,
                                fontSize = 12.sp,
                                fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                                color = if (sel) LuthierPalette.BrassInk else LuthierPalette.ParchmentPrimary
                            )
                            if (!unlocked) {
                                Text(
                                    text = "PRO",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = LuthierPalette.BrassInk,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(LuthierPalette.BrassGold)
                                        .padding(horizontal = 4.dp, vertical = 1.dp)
                                )
                            }
                        }
                    }
                    Text(
                        text = stringResource(R.string.nominate_chip),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = LuthierPalette.JadeBright,
                        modifier = Modifier
                            .clip(RoundedCornerShape(9.dp))
                            .background(LuthierPalette.JadeTint)
                            .border(1.dp, LuthierPalette.JadeInTune.copy(alpha = 0.6f), RoundedCornerShape(9.dp))
                            .semantics { role = Role.Button }
                            .clickable {
                                showSetupDrawer = false
                                showNominateDialog = true
                            }
                            .padding(horizontal = 10.dp, vertical = 7.dp)
                    )
                }

                // Tekne Boyu (Bowl Size) -> Safe Karar Quick Selector
                if (preset.family == MakamInstrument.BAGLAMA_SHORT || preset.family == MakamInstrument.BAGLAMA_LONG) {
                    Text(
                        text = stringResource(R.string.tuner_tekne_heading),
                        color = LuthierPalette.ParchmentMuted,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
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
                                fontSize = 12.sp,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                color = if (active) LuthierPalette.BrassInk else LuthierPalette.ParchmentSecondary,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (active) LuthierPalette.BrassGold else LuthierPalette.WalnutBg)
                                    .border(1.dp, if (active) LuthierPalette.BrassLight else LuthierPalette.CedarBorder, RoundedCornerShape(8.dp))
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
                                    .padding(horizontal = 9.dp, vertical = 6.dp)
                            )
                        }
                    }
                }

                // Karar, A4 Hz, Koma Offset steppers
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(9.dp))
                            .background(LuthierPalette.WalnutBg)
                            .border(1.dp, if (kararTranspose != 0) LuthierPalette.BrassGold else LuthierPalette.CedarBorder, RoundedCornerShape(9.dp))
                            .padding(horizontal = 6.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = "−",
                            color = LuthierPalette.BrassLight,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .semantics { role = Role.Button }
                                .clickable { onKararTransposeChange((kararTranspose - 1).coerceIn(-6, 5)) }
                                .padding(horizontal = 8.dp)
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
                            color = if (kararTranspose != 0) LuthierPalette.BrassLight else LuthierPalette.ParchmentSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "+",
                            color = LuthierPalette.BrassLight,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .semantics { role = Role.Button }
                                .clickable { onKararTransposeChange((kararTranspose + 1).coerceIn(-6, 5)) }
                                .padding(horizontal = 8.dp)
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(9.dp))
                            .background(LuthierPalette.WalnutBg)
                            .border(1.dp, LuthierPalette.CedarBorder, RoundedCornerShape(9.dp))
                            .padding(horizontal = 6.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = "−",
                            color = LuthierPalette.JadeBright,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .semantics { role = Role.Button }
                                .clickable { onA4HzChange((a4Hz - 1).coerceIn(415, 465)) }
                                .padding(horizontal = 8.dp)
                        )
                        Text(
                            text = stringResource(R.string.tuner_a4_fmt, a4Hz),
                            color = LuthierPalette.ParchmentSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "+",
                            color = LuthierPalette.JadeBright,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .semantics { role = Role.Button }
                                .clickable { onA4HzChange((a4Hz + 1).coerceIn(415, 465)) }
                                .padding(horizontal = 8.dp)
                        )
                    }

                    val canCustomOffset = entitlement.canAccess(MakamProFeature.CUSTOM_CENT_OFFSET)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(9.dp))
                            .background(LuthierPalette.WalnutBg)
                            .border(
                                1.dp,
                                if (canCustomOffset && customCentOffset != 0) LuthierPalette.BrassGold else LuthierPalette.CedarBorder,
                                RoundedCornerShape(9.dp)
                            )
                            .semantics { role = Role.Button }
                            .clickable(enabled = !canCustomOffset) {
                                showSetupDrawer = false
                                onOpenPaywall("custom_offset")
                            }
                            .padding(horizontal = 6.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = "−",
                            color = if (canCustomOffset) LuthierPalette.BrassLight else LuthierPalette.ParchmentMuted,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .semantics { role = Role.Button }
                                .clickable {
                                    if (!canCustomOffset) {
                                        showSetupDrawer = false
                                        onOpenPaywall("custom_offset")
                                    } else {
                                        onCustomCentOffsetChange((customCentOffset - 5).coerceIn(-50, 50))
                                    }
                                }
                                .padding(horizontal = 7.dp)
                        )
                        val offsetText = if (canCustomOffset) {
                            val sign = if (customCentOffset > 0) "+" else ""
                            stringResource(R.string.tuner_offset_fmt, "$sign$customCentOffset")
                        } else {
                            stringResource(R.string.tuner_offset_locked)
                        }
                        Text(
                            text = offsetText,
                            color = if (canCustomOffset) LuthierPalette.ParchmentPrimary else LuthierPalette.BrassLight,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "+",
                            color = if (canCustomOffset) LuthierPalette.BrassLight else LuthierPalette.ParchmentMuted,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .semantics { role = Role.Button }
                                .clickable {
                                    if (!canCustomOffset) {
                                        showSetupDrawer = false
                                        onOpenPaywall("custom_offset")
                                    } else {
                                        onCustomCentOffsetChange((customCentOffset + 5).coerceIn(-50, 50))
                                    }
                                }
                                .padding(horizontal = 7.dp)
                        )
                    }
                }

                // Toggles: Mode, Solfège, New String Guard
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf("auto" to R.string.tuner_mode_auto, "manual" to R.string.tuner_mode_manual).forEach { (key, resId) ->
                        val sel = mode == key
                        Text(
                            text = stringResource(resId),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (sel) LuthierPalette.BrassInk else LuthierPalette.ParchmentSecondary,
                            modifier = Modifier
                                .clip(RoundedCornerShape(9.dp))
                                .background(if (sel) LuthierPalette.BrassGold else LuthierPalette.WalnutElevated)
                                .semantics { role = Role.Button }
                                .clickable {
                                    onModeChange(key)
                                    dspEngine.reset()
                                }
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                    Text(
                        text = stringResource(
                            if (solfegeFirst) R.string.tuner_solfege_first else R.string.tuner_letter_first
                        ),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = LuthierPalette.ParchmentPrimary,
                        modifier = Modifier
                            .clip(RoundedCornerShape(9.dp))
                            .background(LuthierPalette.WalnutElevated)
                            .border(1.dp, LuthierPalette.CedarBorder, RoundedCornerShape(9.dp))
                            .semantics { role = Role.Button }
                            .clickable { onSolfegeFirstChange(!solfegeFirst) }
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                    Text(
                        text = stringResource(
                            if (isNewStringMode) R.string.safety_new_string_on else R.string.safety_new_string_off
                        ),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isNewStringMode) LuthierPalette.BrassInk else LuthierPalette.ParchmentSecondary,
                        modifier = Modifier
                            .clip(RoundedCornerShape(9.dp))
                            .background(if (isNewStringMode) LuthierPalette.JadeBright else LuthierPalette.WalnutElevated)
                            .semantics { role = Role.Button }
                            .clickable { onNewStringModeChange(!isNewStringMode) }
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }
        }
    }

    // Zero-Scroll Single-Screen Root Layout
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // 1. Compact Single-Row Top Bar (Instrument Summary Drawer + Repeat Pluck + Mic)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 38.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(LuthierPalette.WalnutCard)
                    .border(1.dp, LuthierPalette.CedarBorder, RoundedCornerShape(10.dp))
                    .semantics { role = Role.Button }
                    .clickable { showSetupDrawer = true }
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = preset.localizedTitle(lang),
                        color = LuthierPalette.ParchmentPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val metaSummary = buildString {
                        append("A4 ")
                        append(a4Hz)
                        if (kararTranspose != 0) {
                            append(" · ")
                            append(if (kararTranspose > 0) "+$kararTranspose" else "$kararTranspose")
                        }
                        if (effectiveOffsetCents != 0.0) {
                            append(" · ")
                            val offInt = effectiveOffsetCents.roundToInt()
                            append(if (offInt > 0) "+${offInt}c" else "${offInt}c")
                        }
                        append(" · ")
                        append(if (mode == "manual") "MAN" else "AUTO")
                    }
                    Text(
                        text = metaSummary,
                        color = LuthierPalette.ParchmentMuted,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = "▾",
                    color = LuthierPalette.BrassLight,
                    fontSize = 14.sp,
                    modifier = Modifier.padding(start = 6.dp)
                )
            }

            val activeTargetHz = activeCourse.targetHz(a4Hz.toDouble(), kararTranspose, effectiveOffsetCents)
            Text(
                text = stringResource(
                    if (isRepeatPluckOn) R.string.tuner_repeat_pluck_on else R.string.tuner_repeat_pluck_off
                ),
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                color = if (isRepeatPluckOn) LuthierPalette.BrassInk else LuthierPalette.ParchmentSecondary,
                modifier = Modifier
                    .heightIn(min = 38.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (isRepeatPluckOn) LuthierPalette.BrassGold else LuthierPalette.WalnutCard)
                    .border(
                        1.dp,
                        if (isRepeatPluckOn) LuthierPalette.BrassLight else LuthierPalette.CedarBorder,
                        RoundedCornerShape(10.dp)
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
                    .padding(horizontal = 9.dp, vertical = 10.dp)
            )

            Text(
                text = stringResource(if (isListening) R.string.tuner_listening_on else R.string.tuner_listening_off),
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                color = if (isListening) LuthierPalette.BrassInk else LuthierPalette.ParchmentPrimary,
                modifier = Modifier
                    .heightIn(min = 38.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (isListening) LuthierPalette.JadeBright else LuthierPalette.WalnutElevated)
                    .border(
                        1.dp,
                        if (isListening) LuthierPalette.JadeBright else LuthierPalette.BrassGold.copy(alpha = 0.6f),
                        RoundedCornerShape(10.dp)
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
                    .padding(horizontal = 11.dp, vertical = 10.dp)
            )
        }

        // 2. Hero Luthier Microtonal Gauge Card (≥60% of viewport height, readable at 80cm)
        val overTension = safetyAssessment.level == MakamSafetyLevel.DANGER_OVER_TARGET
        val nearDangerArc = overTension || (isListening && cents >= 15)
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
                .weight(1f)
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(LuthierPalette.WalnutCard)
                .border(
                    1.dp,
                    if (nearDangerArc) LuthierPalette.LacquerDanger else LuthierPalette.CedarBorder,
                    RoundedCornerShape(18.dp)
                )
                .pointerInput(preset.id, activeCourseIdx) {
                    detectHorizontalDragGestures(
                        onDragStart = { dragAccum = 0f },
                        onHorizontalDrag = { _, delta -> dragAccum += delta },
                        onDragEnd = {
                            if (abs(dragAccum) > 72f && preset.courses.size > 1) {
                                val idx = preset.courses.indexOfFirst { it.courseIndex == activeCourseIdx }.coerceAtLeast(0)
                                val nextIdx = if (dragAccum < 0f) {
                                    (idx + 1) % preset.courses.size
                                } else {
                                    (idx - 1 + preset.courses.size) % preset.courses.size
                                }
                                selectCourseAndAudition(preset.courses[nextIdx])
                            }
                            dragAccum = 0f
                        }
                    )
                }
                .padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Hero Dial Canvas with Holdrian Koma Ticks + Lacquer-Red Over-Tension Danger Arc
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .heightIn(min = 160.dp)
            ) {
                val w = size.width
                val h = size.height
                val cx = w / 2f
                val cy = h * 0.88f
                val radius = min(w * 0.43f, h * 0.78f)
                val sweepSpan = 164f // -50c..+50c => 188°..352°
                fun centsToDeg(c: Float): Float = 270f + (c / 50f) * (sweepSpan / 2f)

                // Warm wood recessed arc track
                drawArc(
                    color = LuthierPalette.WalnutBg,
                    startAngle = 188f,
                    sweepAngle = sweepSpan,
                    useCenter = false,
                    topLeft = Offset(cx - radius, cy - radius),
                    size = Size(radius * 2, radius * 2),
                    style = Stroke(width = 16f, cap = StrokeCap.Round)
                )

                // Subtle brass rim hairline
                drawArc(
                    color = LuthierPalette.CedarBorder,
                    startAngle = 188f,
                    sweepAngle = sweepSpan,
                    useCenter = false,
                    topLeft = Offset(cx - radius, cy - radius),
                    size = Size(radius * 2, radius * 2),
                    style = Stroke(width = 2.2f, cap = StrokeCap.Round)
                )

                // Physical lacquer-red over-tension danger arc (+15c..+50c)
                val dangerStart = centsToDeg(15f)
                val dangerSweep = centsToDeg(50f) - dangerStart
                drawArc(
                    color = if (nearDangerArc) LuthierPalette.LacquerBright else LuthierPalette.LacquerDanger.copy(alpha = 0.75f),
                    startAngle = dangerStart,
                    sweepAngle = dangerSweep,
                    useCenter = false,
                    topLeft = Offset(cx - radius, cy - radius),
                    size = Size(radius * 2, radius * 2),
                    style = Stroke(width = if (nearDangerArc) 18f else 11f, cap = StrokeCap.Round)
                )

                // Anatolian jade in-tune saddle (±4c)
                val tuneStart = centsToDeg(-4f)
                val tuneSweep = centsToDeg(4f) - tuneStart
                drawArc(
                    color = if (inTune) LuthierPalette.JadeBright else LuthierPalette.JadeInTune.copy(alpha = 0.78f),
                    startAngle = tuneStart,
                    sweepAngle = tuneSweep,
                    useCenter = false,
                    topLeft = Offset(cx - radius, cy - radius),
                    size = Size(radius * 2, radius * 2),
                    style = Stroke(width = if (inTune) 20f else 15f, cap = StrokeCap.Round)
                )

                // Precision brass ticks every 5c
                for (c in -50..50 step 5) {
                    val rad = centsToDeg(c.toFloat()) * (PI / 180.0)
                    val isMajor = c % 10 == 0
                    val innerR = radius - (if (isMajor) 26f else 15f)
                    val outerR = radius - 6f
                    val tickColor = when {
                        c >= 15 -> LuthierPalette.LacquerBright
                        c == 0 -> LuthierPalette.JadeBright
                        isMajor -> LuthierPalette.BrassLight
                        else -> LuthierPalette.ParchmentMuted.copy(alpha = 0.65f)
                    }
                    drawLine(
                        color = tickColor,
                        start = Offset(cx + (cos(rad) * innerR).toFloat(), cy + (sin(rad) * innerR).toFloat()),
                        end = Offset(cx + (cos(rad) * outerR).toFloat(), cy + (sin(rad) * outerR).toFloat()),
                        strokeWidth = if (c == 0) 4.5f else if (isMajor) 3f else 1.8f,
                        cap = StrokeCap.Round
                    )
                }

                // Holdrian koma diamond markers (±1k ≈ ±22.64c, ±2k ≈ ±45.28c)
                val komaVals = floatArrayOf(-45.28f, -22.64f, 22.64f, 45.28f)
                komaVals.forEach { kCents ->
                    val rad = centsToDeg(kCents) * (PI / 180.0)
                    val kr = radius + 12f
                    val kx = cx + (cos(rad) * kr).toFloat()
                    val ky = cy + (sin(rad) * kr).toFloat()
                    drawCircle(
                        color = if (kCents > 0f && kCents >= 15f) LuthierPalette.LacquerBright else LuthierPalette.BrassGold,
                        radius = 4.2f,
                        center = Offset(kx, ky)
                    )
                }

                // Strobe phase ring arc while listening
                if (isListening && detectedHz > 0.0) {
                    val phaseRadius = radius * 0.52f
                    for (seg in 0 until 7) {
                        val segStart = 196f + seg * 22f + ((animatedCents % 10f) * 1.1f)
                        drawArc(
                            color = if (inTune) LuthierPalette.JadeBright.copy(alpha = 0.45f) else LuthierPalette.BrassGold.copy(alpha = 0.25f),
                            startAngle = segStart,
                            sweepAngle = 10f,
                            useCenter = false,
                            topLeft = Offset(cx - phaseRadius, cy - phaseRadius),
                            size = Size(phaseRadius * 2, phaseRadius * 2),
                            style = Stroke(width = 4f, cap = StrokeCap.Round)
                        )
                    }
                }

                // Tapered brass / lacquer needle
                val angleRad = centsToDeg(animatedCents) * (PI / 180.0)
                val perpRad = angleRad + PI / 2.0
                val needleLen = radius * 0.88f
                val tailLen = 14f
                val tipX = cx + (cos(angleRad) * needleLen).toFloat()
                val tipY = cy + (sin(angleRad) * needleLen).toFloat()
                val baseHalf = 6.5f
                val tailX = cx - (cos(angleRad) * tailLen).toFloat()
                val tailY = cy - (sin(angleRad) * tailLen).toFloat()
                val leftX = tailX + (cos(perpRad) * baseHalf).toFloat()
                val leftY = tailY + (sin(perpRad) * baseHalf).toFloat()
                val rightX = tailX - (cos(perpRad) * baseHalf).toFloat()
                val rightY = tailY - (sin(perpRad) * baseHalf).toFloat()

                val needleColor = when {
                    nearDangerArc -> LuthierPalette.LacquerBright
                    inTune -> LuthierPalette.JadeBright
                    else -> LuthierPalette.ParchmentPrimary
                }
                val needlePath = Path().apply {
                    moveTo(tipX, tipY)
                    lineTo(leftX, leftY)
                    lineTo(rightX, rightY)
                    close()
                }
                drawPath(path = needlePath, color = needleColor)

                // Turned brass pivot cap
                drawCircle(color = LuthierPalette.BrassGold, radius = 14f, center = Offset(cx, cy))
                drawCircle(color = LuthierPalette.WalnutBg, radius = 5.5f, center = Offset(cx, cy))
            }

            // 80cm Music-Stand Note Readout (72sp hero note)
            val heroNoteSize = if (matchedLabel.length <= 5) 72.sp else 52.sp
            Text(
                text = matchedLabel,
                fontSize = heroNoteSize,
                lineHeight = heroNoteSize,
                fontWeight = FontWeight.Black,
                maxLines = 1,
                color = when {
                    overTension -> LuthierPalette.LacquerBright
                    inTune -> LuthierPalette.JadeBright
                    else -> LuthierPalette.ParchmentPrimary
                },
                modifier = Modifier.semantics {
                    if (a11yAnnouncement.isNotEmpty()) {
                        contentDescription = a11yAnnouncement
                        liveRegion = LiveRegionMode.Polite
                    }
                }
            )

            Text(
                text = matchedSubLabel,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = LuthierPalette.ParchmentSecondary,
                maxLines = 1
            )

            // Prominent 38sp Cents + Holdrian Koma + Hz
            val centSigned = if (cents > 0) "+$cents" else "$cents"
            val komaSigned = String.format(Locale.US, "%+.1fk", cents / HOLDRIAN_COMMA_CENTS)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(vertical = 2.dp)
            ) {
                Text(
                    text = stringResource(R.string.tuner_cents_fmt, centSigned),
                    fontSize = 38.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = when {
                        overTension -> LuthierPalette.LacquerBright
                        inTune -> LuthierPalette.JadeBright
                        else -> LuthierPalette.BrassLight
                    }
                )
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = komaSigned,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = LuthierPalette.BrassLight,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(LuthierPalette.WalnutBg)
                            .border(1.dp, LuthierPalette.CedarBorder, RoundedCornerShape(6.dp))
                            .padding(horizontal = 7.dp, vertical = 2.dp)
                    )
                    Text(
                        text = if (detectedHz > 0.0) {
                            stringResource(
                                R.string.tuner_target_hz_fmt,
                                String.format(Locale.US, "%.1f", detectedHz),
                                String.format(Locale.US, "%.1f", targetHz)
                            )
                        } else {
                            "${String.format(Locale.US, "%.1f", targetHz)} Hz"
                        },
                        fontSize = 12.sp,
                        color = LuthierPalette.ParchmentMuted
                    )
                }
            }

            Text(
                text = hintText,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = if (isLocked) LuthierPalette.JadeBright else LuthierPalette.ParchmentSecondary
            )

            Spacer(modifier = Modifier.height(6.dp))

            // Compact Embedded Anti-String-Break Guard Strip
            val safetyBg = when (safetyAssessment.level) {
                MakamSafetyLevel.DANGER_OVER_TARGET -> LuthierPalette.LacquerSurface
                MakamSafetyLevel.WRONG_PEG_NO_CHANGE -> LuthierPalette.LacquerSurface
                MakamSafetyLevel.BAM_OCTAVE_CONFUSION -> LuthierPalette.BamSurface
                MakamSafetyLevel.CAUTION_HIGH_TENSION -> LuthierPalette.CautionSurface
                MakamSafetyLevel.EXTREME_FLAT_LOOSE -> LuthierPalette.LooseSurface
                else -> LuthierPalette.WalnutBg
            }
            val safetyBorder = when (safetyAssessment.level) {
                MakamSafetyLevel.DANGER_OVER_TARGET -> LuthierPalette.LacquerBright
                MakamSafetyLevel.WRONG_PEG_NO_CHANGE -> LuthierPalette.LacquerDanger
                MakamSafetyLevel.BAM_OCTAVE_CONFUSION -> LuthierPalette.BrassGold
                MakamSafetyLevel.CAUTION_HIGH_TENSION -> LuthierPalette.BrassLight
                MakamSafetyLevel.EXTREME_FLAT_LOOSE -> LuthierPalette.ParchmentMuted
                else -> LuthierPalette.CedarBorder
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

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(safetyBg)
                    .border(1.dp, safetyBorder, RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp, vertical = 7.dp)
                    .semantics {
                        contentDescription = "$safetyTitle. $safetyBody"
                        if (isSafetyAlert) {
                            liveRegion = LiveRegionMode.Assertive
                        }
                    },
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(
                        text = safetyTitle,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (overTension) LuthierPalette.LacquerBright else LuthierPalette.ParchmentPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (isSafetyAlert || safetyAssessment.level == MakamSafetyLevel.CAUTION_HIGH_TENSION) {
                        Text(
                            text = safetyBody,
                            fontSize = 12.sp,
                            color = LuthierPalette.ParchmentSecondary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Text(
                    text = stringResource(
                        if (isNewStringMode) R.string.safety_new_string_on else R.string.safety_new_string_off
                    ),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isNewStringMode) LuthierPalette.BrassInk else LuthierPalette.ParchmentSecondary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(7.dp))
                        .background(if (isNewStringMode) LuthierPalette.JadeBright else LuthierPalette.WalnutElevated)
                        .semantics { role = Role.Button }
                        .clickable { onNewStringModeChange(!isNewStringMode) }
                        .padding(horizontal = 8.dp, vertical = 5.dp)
                )
            }
        }

        // 3. Compact Horizontal Course Strip (one-tap course lock & audition)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            preset.courses.forEach { course ->
                val isCourseActive = activeCourse.courseIndex == course.courseIndex
                val isCourseTuned = tunedCourses[course.courseIndex] == true
                val cHz = course.targetHz(a4Hz.toDouble(), kararTranspose, effectiveOffsetCents)
                val courseName = course.localizedName(lang)
                val courseNote = course.displayTitle(kararTranspose, solfegeFirst)

                Column(
                    modifier = Modifier
                        .width(96.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(
                            when {
                                isCourseTuned -> LuthierPalette.JadeTint
                                isCourseActive -> LuthierPalette.WalnutElevated
                                else -> LuthierPalette.WalnutCard
                            }
                        )
                        .border(
                            1.2.dp,
                            when {
                                isCourseTuned -> LuthierPalette.JadeInTune
                                isCourseActive -> LuthierPalette.BrassGold
                                else -> LuthierPalette.CedarBorder
                            },
                            RoundedCornerShape(11.dp)
                        )
                        .semantics {
                            role = Role.Button
                            contentDescription = "$courseName $courseNote, ${String.format(Locale.US, "%.1f", cHz)} Hz"
                        }
                        .clickable { selectCourseAndAudition(course) }
                        .padding(horizontal = 9.dp, vertical = 7.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = courseNote,
                            color = if (isCourseTuned) LuthierPalette.JadeBright else LuthierPalette.ParchmentPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1
                        )
                        if (isCourseTuned || course.isThinSteel || course.hasOctaveBamString) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(
                                        when {
                                            isCourseTuned -> LuthierPalette.JadeBright
                                            course.isThinSteel -> LuthierPalette.BrassGold
                                            else -> LuthierPalette.ParchmentSecondary
                                        }
                                    )
                            )
                        }
                    }
                    Text(
                        text = courseName,
                        color = LuthierPalette.ParchmentMuted,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = String.format(Locale.US, "%.0f Hz", cHz),
                        color = if (isCourseActive) LuthierPalette.BrassLight else LuthierPalette.ParchmentSecondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

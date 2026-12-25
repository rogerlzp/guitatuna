package com.daishu.makamtuner.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.daishu.makamtuner.R
import com.daishu.makamtuner.billing.MakamEntitlementSnapshot
import com.daishu.makamtuner.core.MakamAudioIo
import com.daishu.makamtuner.core.MakamTheoryCatalog
import com.daishu.makamtuner.core.MakamIntonationMode
import com.daishu.makamtuner.core.MakamIntonationProfile
import com.daishu.makamtuner.core.MakamPerformanceCalibration
import com.daishu.makamtuner.core.MicrotonalPitchEngine
import com.daishu.makamtuner.core.MicrotonalSystem
import com.daishu.makamtuner.core.formatMicrotonalOffset
import java.util.Locale
import kotlin.math.pow

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MakamScalesScreen(
    audioIo: MakamAudioIo,
    entitlement: MakamEntitlementSnapshot,
    onOpenPaywall: (String) -> Unit,
    intonationProfile: MakamIntonationProfile = MakamIntonationProfile.THEORY_GRID,
    onIntonationProfileChange: (MakamIntonationProfile) -> Unit = {}
) {
    val context = LocalContext.current
    val lang = remember { Locale.getDefault().language.lowercase(Locale.US) }
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val dspEngine = remember { MicrotonalPitchEngine(22050, 2048, 512) }

    var selectedScaleId by remember { mutableStateOf("rast") }
    var system by remember { mutableStateOf(MicrotonalSystem.TURKISH_53_TET) }
    // Reference profile is injected explicitly; default remains the labelled theory grid.
    var kararMidi by remember { mutableIntStateOf(57) } // A3
    var droneActive by remember { mutableStateOf(false) }
    var micActive by remember { mutableStateOf(false) }

    var liveDegree by remember { mutableStateOf("--") }
    var liveOffset by remember { mutableStateOf("") }
    var liveCents by remember { mutableIntStateOf(0) }
    var liveInTune by remember { mutableStateOf(false) }
    var liveHz by remember { mutableDoubleStateOf(0.0) }
    var lastA11yMs by remember { mutableLongStateOf(0L) }
    var a11yStatus by remember { mutableStateOf("") }

    var showCalibrationPanel by remember { mutableStateOf(false) }
    var consentGranted by remember { mutableStateOf(false) }
    var calibInstrument by remember { mutableStateOf("baglama_short") }
    var calibTradition by remember { mutableStateOf("central_anatolia") }
    var selectedCalibDegree by remember { mutableIntStateOf(1) }
    val recordedByDegree = remember(selectedScaleId) { mutableStateMapOf<Int, List<Double>>() }
    var calibStatusMsg by remember { mutableStateOf("") }

    val scale = MakamTheoryCatalog.MAKAM_SCALES.firstOrNull { it.id == selectedScaleId }
        ?: MakamTheoryCatalog.MAKAM_SCALES.first()

    val targets = remember(scale, kararMidi, system, intonationProfile) {
        scale.targetDegreesHz(kararMidi, 440.0, system, intonationProfile)
    }
    val latestTargets by rememberUpdatedState(targets)

    val kararHz = 440.0 * 2.0.pow((kararMidi - 69.0) / 12.0)

    fun startIntonationMic() {
        // Echo safety: mutual exclusion with speaker Karar Drone prevents self-oscillation feedback
        audioIo.stopDrone()
        droneActive = false
        dspEngine.reset()
        micActive = audioIo.startMicCapture(22050) { buf, len ->
            val res = dspEngine.pushPcm16(buf, len, latestTargets, null)
            if (res != null && !res.silent) {
                mainHandler.post {
                    val prevDeg = liveDegree
                    val prevInTune = liveInTune
                    liveDegree = res.matchedLabel
                    liveOffset = res.matchedSubLabel
                    liveCents = res.clampedCents
                    liveInTune = res.inTune
                    liveHz = res.detectedHz
                    val now = System.currentTimeMillis()
                    if ((res.matchedLabel != prevDeg || (res.inTune && !prevInTune)) &&
                        (now - lastA11yMs) >= 2000L
                    ) {
                        a11yStatus = "${res.matchedLabel} (${res.matchedSubLabel})"
                        lastA11yMs = now
                    }
                }
            }
        }
    }

    val micPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) startIntonationMic()
    }

    DisposableEffect(Unit) {
        onDispose {
            mainHandler.removeCallbacksAndMessages(null)
            audioIo.stopMicCapture()
            audioIo.stopDrone()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xFF2A1910))
                .border(1.dp, Color(0xFF523522), RoundedCornerShape(14.dp))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = stringResource(R.string.scales_heading),
                color = Color(0xFFF3E6CA),
                fontSize = 15.sp,
                fontWeight = FontWeight.ExtraBold
            )
            Text(
                text = stringResource(R.string.scales_sub),
                color = Color(0xFFB9A280),
                fontSize = 11.sp,
                lineHeight = 16.sp
            )

            // 53-TET vs 24-TET toggle
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    MicrotonalSystem.TURKISH_53_TET to R.string.scales_system_53,
                    MicrotonalSystem.ARABIC_24_TET to R.string.scales_system_24
                ).forEach { (sys, resId) ->
                    val sel = system == sys
                    Text(
                        text = stringResource(resId),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (sel) Color(0xFF1D1108) else Color(0xFFE8D8B8),
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (sel) Color(0xFFC9A24D) else Color(0xFF1A100A))
                            .border(1.dp, if (sel) Color(0xFFC9A24D) else Color(0xFF523522), RoundedCornerShape(8.dp))
                            .semantics { role = Role.Button }
                            .clickable {
                                system = sys
                                dspEngine.reset()
                            }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }

            Text(
                text = "${intonationProfile.statusLabel} · ${intonationProfile.sourceLabel}. Real performance intonation varies by performer and tradition; no expert-reviewed performer dataset is currently bundled.",
                color = Color(0xFFE7CA82),
                fontSize = 10.sp
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (showCalibrationPanel) "Hide Performer Calibration" else "Performer Calibration (Unverified)",
                    color = Color(0xFFC9A24D),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFF1A100A))
                        .border(1.dp, Color(0xFF523522), RoundedCornerShape(8.dp))
                        .clickable { showCalibrationPanel = !showCalibrationPanel }
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                )
                if (intonationProfile.mode != MakamIntonationMode.THEORY_GRID) {
                    Text(
                        text = "Reset to Theory Grid",
                        color = Color(0xFF4CC39A),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0x1F10B981))
                            .border(1.dp, Color(0x5510B981), RoundedCornerShape(8.dp))
                            .clickable {
                                onIntonationProfileChange(MakamIntonationProfile.THEORY_GRID)
                                dspEngine.reset()
                            }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }

            if (showCalibrationPanel) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF1A100A))
                        .border(1.dp, Color(0xFF523522), RoundedCornerShape(10.dp))
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Performer Calibration Capture · ${scale.localizedName(lang)} (requires all ${scale.degrees.size} degrees, >= 5 samples each)",
                        color = Color(0xFFF3E6CA),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Consent granted for storing pitch deviations (no raw audio stored)",
                            color = Color(0xFFB9A280),
                            fontSize = 10.sp,
                            modifier = Modifier.weight(1f).padding(end = 8.dp)
                        )
                        Switch(
                            checked = consentGranted,
                            onCheckedChange = { consentGranted = it }
                        )
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf("baglama_short", "baglama_long", "oud_turkish", "oud_arabic").forEach { inst ->
                            val sel = calibInstrument == inst
                            Text(
                                text = inst,
                                fontSize = 10.sp,
                                color = if (sel) Color(0xFF1D1108) else Color(0xFFD7C39E),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(if (sel) Color(0xFFC9A24D) else Color(0xFF2A1910))
                                    .clickable { calibInstrument = inst }
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf("central_anatolia", "istanbul_classical", "levant_arabic", "custom_session").forEach { trad ->
                            val sel = calibTradition == trad
                            Text(
                                text = trad,
                                fontSize = 10.sp,
                                color = if (sel) Color(0xFF1D1108) else Color(0xFFD7C39E),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(if (sel) Color(0xFF4CC39A) else Color(0xFF2A1910))
                                    .clickable { calibTradition = trad }
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        scale.degrees.forEach { deg ->
                            val cnt = recordedByDegree[deg.index]?.size ?: 0
                            val sel = selectedCalibDegree == deg.index
                            Text(
                                text = "${deg.index}.${deg.nameTr} ($cnt/5)",
                                fontSize = 10.sp,
                                fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal,
                                color = if (sel) Color(0xFF1D1108) else if (cnt >= 5) Color(0xFF4CC39A) else Color(0xFFE8D8B8),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(if (sel) Color(0xFFE7CA82) else Color(0xFF2A1910))
                                    .clickable { selectedCalibDegree = deg.index }
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Capture Pitch Reading",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF1D1108),
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0xFFC9A24D))
                                .clickable {
                                    if (!micActive || liveHz <= 0.0) {
                                        calibStatusMsg = "Start the intonation mic and play a steady note first."
                                    } else {
                                        val prev = recordedByDegree[selectedCalibDegree].orEmpty()
                                        val clamped = liveCents.toDouble().coerceIn(-100.0, 100.0)
                                        recordedByDegree[selectedCalibDegree] = prev + clamped
                                        calibStatusMsg = "Captured ${clamped.toInt()}c for degree $selectedCalibDegree (${prev.size + 1}/5)"
                                    }
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                        Text(
                            text = "Build Complete Profile",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF1D1108),
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0xFFC9A24D))
                                .clickable {
                                    try {
                                        val cal = MakamPerformanceCalibration(
                                            sourceId = "local_${scale.id}_${System.currentTimeMillis()}",
                                            sourceLabel = "$calibInstrument · $calibTradition (${scale.nameTr})",
                                            instrument = calibInstrument,
                                            tradition = calibTradition,
                                            recordingConsentGranted = consentGranted
                                        )
                                        recordedByDegree.forEach { (degIdx, values) ->
                                            values.forEach { cents -> cal.record(scale.id, degIdx, cents) }
                                        }
                                        val expected = mapOf(scale.id to scale.degrees.map { it.index }.toSet())
                                        val built = cal.buildCompleteProfile(expected, minSamplesPerDegree = 5)
                                        onIntonationProfileChange(built)
                                        calibStatusMsg = "Applied unverified performer profile (${built.sampleCount} samples)."
                                    } catch (e: Throwable) {
                                        calibStatusMsg = e.message ?: "Incomplete calibration profile."
                                    }
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                    if (calibStatusMsg.isNotEmpty()) {
                        Text(text = calibStatusMsg, color = Color(0xFFE7CA82), fontSize = 10.sp)
                    }
                }
            }

            // Makam Scales chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                MakamTheoryCatalog.MAKAM_SCALES.forEach { item ->
                    val sel = item.id == scale.id
                    val unlocked = entitlement.canUseScale(item)
                    val label = item.localizedName(lang)
                    Text(
                        text = if (unlocked) label else "$label · PRO",
                        fontSize = 12.sp,
                        fontWeight = if (sel) FontWeight.ExtraBold else FontWeight.Medium,
                        color = if (sel) Color(0xFF1D1108) else if (unlocked) Color(0xFFE8D8B8) else Color(0xFFE7CA82),
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (sel) Color(0xFF4CC39A) else Color(0xFF1A100A))
                            .border(
                                1.dp,
                                if (sel) Color(0xFF4CC39A) else if (unlocked) Color(0xFF523522) else Color(0x66C9A24D),
                                RoundedCornerShape(8.dp)
                            )
                            .semantics { role = Role.Button }
                            .clickable {
                                if (!unlocked) {
                                    onOpenPaywall("scale:${item.id}")
                                } else {
                                    selectedScaleId = item.id
                                    dspEngine.reset()
                                }
                            }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }

            // Karar Tonic picker + Drone + Live Intonation Mic (mutually exclusive on speaker)
            Text(
                text = stringResource(R.string.scales_karar_label),
                color = Color(0xFFB9A280),
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                MakamTheoryCatalog.KARAR_NOTES.forEach { (label, midi) ->
                    val sel = kararMidi == midi
                    Text(
                        text = label,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (sel) Color(0xFF1D1108) else Color(0xFFD7C39E),
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (sel) Color(0xFFC9A24D) else Color(0xFF1A100A))
                            .semantics { role = Role.Button }
                            .clickable {
                                kararMidi = midi
                                dspEngine.reset()
                                val nextHz = 440.0 * 2.0.pow((midi - 69.0) / 12.0)
                                if (droneActive) audioIo.updateDroneFreq(nextHz)
                            }
                            .padding(horizontal = 9.dp, vertical = 5.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = stringResource(if (droneActive) R.string.scales_drone_on else R.string.scales_drone_off),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (droneActive) Color(0xFF1D1108) else Color(0xFFF3DFAA),
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (droneActive) Color(0xFFC9A24D) else Color(0xFF1A100A))
                        .border(1.dp, Color(0x66C9A24D), RoundedCornerShape(10.dp))
                        .semantics { role = Role.Button }
                        .clickable {
                            if (droneActive) {
                                audioIo.stopDrone()
                                droneActive = false
                            } else {
                                micActive = false
                                audioIo.startDrone(kararHz)
                                droneActive = true
                            }
                        }
                        .padding(horizontal = 10.dp, vertical = 9.dp)
                )
                Text(
                    text = stringResource(if (micActive) R.string.scales_mic_on else R.string.scales_mic_off),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (micActive) Color(0xFF1D1108) else Color(0xFF4CC39A),
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (micActive) Color(0xFF4CC39A) else Color(0xFF1A100A))
                        .border(1.dp, Color(0x5510B981), RoundedCornerShape(10.dp))
                        .semantics { role = Role.Button }
                        .clickable {
                            if (micActive) {
                                audioIo.stopMicCapture()
                                micActive = false
                            } else {
                                val hasPerm = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.RECORD_AUDIO
                                ) == PackageManager.PERMISSION_GRANTED
                                if (hasPerm) startIntonationMic() else micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        }
                        .padding(horizontal = 10.dp, vertical = 9.dp)
                )
            }

            Text(
                text = stringResource(R.string.scales_echo_guard_note),
                color = Color(0xFFA38C6B),
                fontSize = 10.sp
            )

            if (micActive) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF1A100A))
                        .border(1.dp, if (liveInTune) Color(0xFFC9A24D) else Color(0xFF523522), RoundedCornerShape(10.dp))
                        .padding(10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = if (liveHz > 0.0) "$liveDegree ($liveOffset)" else "--",
                            color = if (liveInTune) Color(0xFF4CC39A) else Color(0xFFF3E6CA),
                            fontSize = 16.sp,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.semantics {
                                if (a11yStatus.isNotEmpty()) {
                                    contentDescription = a11yStatus
                                    liveRegion = LiveRegionMode.Polite
                                }
                            }
                        )
                        if (liveHz > 0.0) {
                            Text(
                                text = String.format(Locale.US, "%.1f Hz", liveHz),
                                color = Color(0xFFB9A280),
                                fontSize = 11.sp
                            )
                        }
                    }
                    Text(
                        text = if (liveHz > 0.0) "${if (liveCents > 0) "+$liveCents" else "$liveCents"} c" else "--",
                        color = if (liveInTune) Color(0xFF4CC39A) else Color(0xFFE7CA82),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }
        }

        // Degree List
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xFF2A1910))
                .border(1.dp, Color(0xFF523522), RoundedCornerShape(14.dp))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "${stringResource(R.string.scales_degrees_heading)} · ${scale.localizedName(lang)}",
                color = Color(0xFFB9A280),
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Reference: ${intonationProfile.statusLabel} · ${intonationProfile.sourceLabel}",
                color = Color(0xFFA38C6B),
                fontSize = 10.sp
            )
            scale.degrees.forEach { deg ->
                val profileOffsetCents = intonationProfile.offsetCents(scale.id, deg.index)
                val centsFromKarar = deg.centsFor(system) + profileOffsetCents
                val exactMidi = kararMidi + centsFromKarar / 100.0
                val degHz = 440.0 * 2.0.pow((exactMidi - 69.0) / 12.0)
                val offset12Tet = (exactMidi - kotlin.math.round(exactMidi)) * 100.0
                val offsetBadge = formatMicrotonalOffset(offset12Tet, system)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF1A100A))
                        .border(1.dp, Color(0xFF472C1C), RoundedCornerShape(10.dp))
                        .semantics {
                            role = Role.Button
                            contentDescription = "${deg.nameTr}, $offsetBadge, ${String.format(Locale.US, "%.1f", degHz)} Hz"
                        }
                        .clickable { audioIo.playPluck(degHz, durationSec = 1.4) }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "${deg.index}. ${deg.nameTr}",
                            color = Color(0xFFF3E6CA),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "12-TET Δ: $offsetBadge",
                            color = if (kotlin.math.abs(offset12Tet) >= 5.0) Color(0xFFE7CA82) else Color(0xFFB9A280),
                            fontSize = 10.sp
                        )
                    }
                    Text(
                        text = String.format(Locale.US, "%.1f Hz 🔊", degHz),
                        color = Color(0xFF4CC39A),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }
        }
    }
}

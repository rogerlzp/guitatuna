package com.guitatuna.app.ui.screens

import android.Manifest
import android.content.pm.PackageManager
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.guitatuna.app.R
import com.guitatuna.app.core.AdaptiveArrangementEngine
import com.guitatuna.app.core.AutoTempoState
import com.guitatuna.app.core.CompiledArrangementPlan
import com.guitatuna.app.core.HighwayHitState
import com.guitatuna.app.core.HighwayNoteBlock
import com.guitatuna.app.core.MissedBarDrillPlan
import com.guitatuna.app.core.OnlineScoreFollower
import com.guitatuna.app.core.PracticeMicRecorder
import com.guitatuna.app.core.PracticeTakeSummary
import com.guitatuna.app.core.SongPlayLevel
import com.guitatuna.app.core.SongPracticeController
import com.guitatuna.app.data.SongItem
import com.guitatuna.app.learner.PracticeMode
import com.guitatuna.app.learner.SongSection
import com.guitatuna.app.ui.components.NoteHighwayView
import kotlinx.coroutines.delay
import java.io.File

@Composable
internal fun SongDetailHighwaySection(
    blocks: List<HighwayNoteBlock>,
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
        if (kotlin.math.abs(highwayCurrentBeat - baseBeat) > 0.65 || baseBeat < highwayCurrentBeat - 1.0) {
            highwayCurrentBeat = baseBeat
        }
        val beatsPerSec = (bpm * speed.coerceAtLeast(0.4)) / 60.0
        val anchorBeat = highwayCurrentBeat
        val startSliceMs = System.currentTimeMillis()
        while (isPlaying) {
            val elapsedSec = (System.currentTimeMillis() - startSliceMs) / 1000.0
            highwayCurrentBeat = anchorBeat + elapsedSec * beatsPerSec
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
internal fun SongDetailHeaderActionPills(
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
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(if (isLightSheet) Color(0xFFE2E8F0) else Color(0xFF182235))
                .clickable(onClick = onToggleTheme)
                .padding(horizontal = 9.dp, vertical = 7.dp)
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
internal fun SongDetailAutoCapoBanner(
    plan: CompiledArrangementPlan,
    isApplied: Boolean,
    isLightSheet: Boolean,
    onApply: () -> Unit,
    onRestore: () -> Unit
) {
    val diffText = remember(plan) { AdaptiveArrangementEngine.formatCompactChordDiff(plan) }
    val bgColor = if (isLightSheet) Color(0xFFECFDF5) else Color(0x1F10B981)
    val borderColor = if (isLightSheet) Color(0xFF6EE7B7) else Color(0x5510B981)
    val textColor = if (isLightSheet) Color(0xFF065F46) else Color(0xFF6EE7B7)
    val subColor = if (isLightSheet) Color(0xFF047857) else Color(0xFFA7F3D0)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(bgColor)
            .border(1.dp, borderColor, RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = stringResource(
                    R.string.song_auto_capo_banner_fmt,
                    plan.recommendedCapo,
                    plan.eliminatedBarreCount
                ),
                color = textColor,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
            if (diffText.isNotEmpty()) {
                Text(text = diffText, color = subColor, fontSize = 10.sp)
            }
        }
        Text(
            text = if (isApplied) {
                stringResource(R.string.song_auto_capo_restore_btn)
            } else {
                stringResource(R.string.song_auto_capo_apply_btn, plan.recommendedCapo)
            },
            color = if (isApplied) Color.White else Color(0xFF042F2E),
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier
                .padding(start = 8.dp)
                .clip(RoundedCornerShape(7.dp))
                .background(if (isApplied) Color(0xFF475569) else Color(0xFF34D399))
                .clickable { if (isApplied) onRestore() else onApply() }
                .padding(horizontal = 8.dp, vertical = 5.dp)
        )
    }
}

@Composable
internal fun PracticeTakeReplayBar(
    take: PracticeTakeSummary,
    totalBars: Int,
    replayPosMs: Long,
    isReplayingTake: Boolean,
    sheetCardColor: Color,
    sheetBorderColor: Color,
    sheetPrimaryText: Color,
    onToggleReplay: () -> Unit,
    onShareWav: () -> Unit,
    onStartMissedBarRamp: (MissedBarDrillPlan) -> Unit
) {
    val activeMarker = PracticeMicRecorder.activeMarkerAt(take.markers, replayPosMs)
    val envelope = remember(take.wavPath) {
        SongPracticeController.computeWavRmsEnvelope(File(take.wavPath), 32)
    }
    val missedPlan = remember(take.markers, totalBars) {
        SongPracticeController.planMissedBarRamp(take.markers, totalBars)
    }
    val durationSafe = take.durationMs.coerceAtLeast(1L).toFloat()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(sheetCardColor)
            .border(1.dp, sheetBorderColor, RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "🎙 ${stringResource(R.string.song_mic_take_title)} · ${
                        stringResource(
                            R.string.song_mic_take_meta_fmt,
                            (take.durationMs / 1000L).toInt().coerceAtLeast(1),
                            take.hitCount,
                            take.totalMarkers
                        )
                    }",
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

        // Compact RMS waveform with playhead + red/amber missed marker dots
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(26.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(Color(0x181E293B))
                .clickable(onClick = onToggleReplay)
        ) {
            val barCount = envelope.size.coerceAtLeast(1)
            val stepW = size.width / barCount
            val barW = (stepW * 0.62f).coerceAtLeast(2f)
            val midY = size.height / 2f
            for (i in 0 until barCount) {
                val amp = envelope[i].coerceIn(0.08f, 1f)
                val barH = amp * (size.height * 0.80f)
                val x = i * stepW + (stepW - barW) / 2f
                val playedRatio = (replayPosMs.toFloat() / durationSafe).coerceIn(0f, 1f)
                val isPlayed = (i.toFloat() / barCount) <= playedRatio && replayPosMs > 0L
                drawRect(
                    color = if (isPlayed) Color(0xFF34D399) else Color(0x8838BDF8),
                    topLeft = Offset(x, midY - barH / 2f),
                    size = Size(barW, barH)
                )
            }
            for (m in take.markers) {
                val mx = (m.offsetMs.toFloat() / durationSafe).coerceIn(0.02f, 0.98f) * size.width
                val dotColor = when {
                    !m.matched -> Color(0xFFEF4444)
                    !m.timingTag.equals("PERFECT", ignoreCase = true) -> Color(0xFFF59E0B)
                    else -> Color(0xFF10B981)
                }
                drawCircle(color = dotColor, radius = 3.5.dp.toPx(), center = Offset(mx, 4.dp.toPx()))
            }
            if (isReplayingTake || replayPosMs > 0L) {
                val px = (replayPosMs.toFloat() / durationSafe).coerceIn(0f, 1f) * size.width
                drawLine(
                    color = Color(0xFFFDE68A),
                    start = Offset(px, 0f),
                    end = Offset(px, size.height),
                    strokeWidth = 2.dp.toPx()
                )
            }
        }

        if (missedPlan != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                Text(
                    text = stringResource(
                        R.string.song_missed_ramp_btn_fmt,
                        missedPlan.loopStartBar,
                        missedPlan.loopEndBar
                    ),
                    color = Color(0xFF042F2E),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xFFFBBF24))
                        .clickable { onStartMissedBarRamp(missedPlan) }
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }
    }
}

@Composable
internal fun SongDetailTrustCard(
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SongDetailAdvancedDrawer(
    sections: List<SongSection>,
    currentSectionId: String,
    effectiveCapo: Int,
    transpose: Int,
    toDegree: Boolean,
    compiledPlan: CompiledArrangementPlan,
    activeCapoShift: Int,
    playLevel: SongPlayLevel,
    onSelectSection: (String) -> Unit,
    onCapoShiftChange: (Int) -> Unit,
    onTransposeChange: (Int) -> Unit,
    onToggleDegree: () -> Unit,
    onApplyRecommendedCapo: () -> Unit,
    onOpenVirtualGuitar: () -> Unit,
    onSelectPlayLevel: (SongPlayLevel) -> Unit
) {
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
                val active = sec.sectionId == currentSectionId
                Text(
                    text = "${sec.label}(${sec.barStart}-${sec.barEnd})",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (active) Color(0xFF042F2E) else Color(0xFFCBD5E1),
                    modifier = Modifier
                        .clip(RoundedCornerShape(99.dp))
                        .background(if (active) Color(0xFF38BDF8) else Color(0xFF182235))
                        .clickable { onSelectSection(sec.sectionId) }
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
                        .clickable { onCapoShiftChange((activeCapoShift - 1).coerceIn(0, 9)) }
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
                        .clickable { onCapoShiftChange((activeCapoShift + 1).coerceIn(0, 9)) }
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
                        .clickable { onTransposeChange((transpose - 1).coerceIn(-6, 6)) }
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
                        .clickable { onTransposeChange((transpose + 1).coerceIn(-6, 6)) }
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
                    .clickable(onClick = onToggleDegree)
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
                        .clickable(onClick = onApplyRecommendedCapo)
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
                    .clickable(onClick = onOpenVirtualGuitar)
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
                        .clickable { onSelectPlayLevel(lv) }
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }
    }
}

@Composable
internal fun SongDetailCalibDialog(
    calibRoute: String,
    calibRunning: Boolean,
    calibStatus: String,
    onSelectRoute: (String) -> Unit,
    onStartCalibration: () -> Unit,
    onRequestMicPermission: () -> Unit,
    onUseDefault: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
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
                                .clickable(enabled = !calibRunning) { onSelectRoute(r) }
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
                    if (hasPerm) onStartCalibration() else onRequestMicPermission()
                }
            ) {
                Text(stringResource(if (calibRunning) R.string.song_calib_running else R.string.song_calib_start_btn))
            }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onUseDefault) {
                    Text(stringResource(R.string.song_calib_use_default))
                }
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.common_close))
                }
            }
        }
    )
}

/**
 * Clean visual chord fretboard diagram replacing raw monospace frets/fingers arrays.
 * Supports both 6-string guitar and 4-string ukulele/bass voicings.
 */
@Composable
internal fun ChordDiagramMiniView(
    frets: List<Int>,
    fingers: List<Int>,
    isLightTheme: Boolean,
    modifier: Modifier = Modifier
) {
    val stringCount = frets.size.coerceAtLeast(4)
    val positiveFrets = frets.filter { it > 0 }
    val minPosFret = positiveFrets.minOrNull() ?: 1
    val maxPosFret = positiveFrets.maxOrNull() ?: 3
    val baseFret = if (maxPosFret <= 4) 1 else minPosFret
    val lineColor = if (isLightTheme) Color(0xFF94A3B8) else Color(0xFF475569)
    val nutColor = if (isLightTheme) Color(0xFF0F172A) else Color(0xFFF8FAFC)
    val textColor = if (isLightTheme) Color(0xFF334155) else Color(0xFFCBD5E1)
    val dotColor = if (isLightTheme) Color(0xFF059669) else Color(0xFF10B981)

    androidx.compose.foundation.Canvas(
        modifier = modifier
            .height(92.dp)
            .width((stringCount * 22 + 24).dp)
    ) {
        val padLeft = 14f
        val padTop = 22f
        val padRight = 14f
        val padBottom = 10f
        val gridW = (size.width - padLeft - padRight).coerceAtLeast(10f)
        val gridH = (size.height - padTop - padBottom).coerceAtLeast(10f)
        val strStep = gridW / (stringCount - 1).coerceAtLeast(1)
        val fretStep = gridH / 4f

        // Strings
        for (i in 0 until stringCount) {
            val x = padLeft + i * strStep
            drawLine(
                color = lineColor,
                start = androidx.compose.ui.geometry.Offset(x, padTop),
                end = androidx.compose.ui.geometry.Offset(x, padTop + gridH),
                strokeWidth = 2f
            )
            // X / O markers above nut
            val fv = frets.getOrElse(i) { 0 }
            if (fv < 0) {
                drawLine(textColor, androidx.compose.ui.geometry.Offset(x - 4f, 6f), androidx.compose.ui.geometry.Offset(x + 4f, 14f), 2f)
                drawLine(textColor, androidx.compose.ui.geometry.Offset(x + 4f, 6f), androidx.compose.ui.geometry.Offset(x - 4f, 14f), 2f)
            } else if (fv == 0) {
                drawCircle(
                    color = dotColor,
                    radius = 4.5f,
                    center = androidx.compose.ui.geometry.Offset(x, 10f),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2f)
                )
            }
        }
        // Nut + 4 frets
        for (f in 0..4) {
            val y = padTop + f * fretStep
            drawLine(
                color = if (f == 0 && baseFret == 1) nutColor else lineColor,
                start = androidx.compose.ui.geometry.Offset(padLeft, y),
                end = androidx.compose.ui.geometry.Offset(padLeft + gridW, y),
                strokeWidth = if (f == 0 && baseFret == 1) 5f else 2f
            )
        }
        // Finger dots
        for (i in 0 until stringCount) {
            val fv = frets.getOrElse(i) { -1 }
            if (fv > 0) {
                val relFret = (fv - baseFret + 1).coerceIn(1, 4)
                val cx = padLeft + i * strStep
                val cy = padTop + (relFret - 0.5f) * fretStep
                val isBarreHint = fingers.getOrNull(i) == 1 && frets.count { it == fv } >= 2
                drawCircle(
                    color = if (isBarreHint) Color(0xFFF59E0B) else dotColor,
                    radius = 7.5f,
                    center = androidx.compose.ui.geometry.Offset(cx, cy)
                )
            }
        }
    }
}

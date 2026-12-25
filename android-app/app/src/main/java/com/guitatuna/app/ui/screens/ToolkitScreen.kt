package com.guitatuna.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.guitatuna.app.R
import com.guitatuna.app.core.GuitarAudioEngine
import com.guitatuna.app.core.OpsTelemetryClient
import com.guitatuna.app.data.CatalogLocalization
import com.guitatuna.app.data.ChordVoicing
import com.guitatuna.app.ui.DaishuLuthierPalette
import com.guitatuna.app.ui.ResponsiveSpec
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ToolkitScreen(
    spec: ResponsiveSpec,
    chords: List<ChordVoicing>,
    audioEngine: GuitarAudioEngine,
    isLeftHanded: Boolean = false,
    initialSection: String = "all"
) {
    val timeSigs = listOf("4/4" to 4, "3/4" to 3, "6/8" to 6)
    var bpm by remember { mutableIntStateOf(90) }
    var sigIdx by remember { mutableIntStateOf(0) }
    var metroPlaying by remember { mutableStateOf(false) }
    var currentBeat by remember { mutableIntStateOf(1) }
    val tapTimes = remember { mutableStateListOf<Long>() }

    var dictInst by remember { mutableStateOf("guitar") }

    DisposableEffect(Unit) {
        onDispose {
            audioEngine.stopMetronome()
        }
    }

    LaunchedEffect(metroPlaying) {
        val totalBeats = timeSigs[sigIdx].second
        if (metroPlaying) {
            OpsTelemetryClient.track("metronome_start", mapOf("bpm" to bpm, "time_sig" to timeSigs[sigIdx].first))
            audioEngine.startMetronome(bpm, totalBeats) { beat ->
                currentBeat = beat
            }
        } else {
            audioEngine.stopMetronome()
            currentBeat = 1
        }
    }

    LaunchedEffect(bpm, sigIdx, metroPlaying) {
        if (metroPlaying) {
            audioEngine.updateMetronome(bpm, timeSigs[sigIdx].second)
        }
    }

    val filteredChords = remember(chords, dictInst) {
        chords.filter { it.instrument == dictInst }
    }
    val cols = spec.chordGridColumns
    val chunkedRows = remember(filteredChords, cols) {
        filteredChords.chunked(cols)
    }

    val chordsTitle = if (isLeftHanded) {
        stringResource(R.string.toolkit_chords_left_title)
    } else {
        stringResource(R.string.toolkit_chords_title)
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = spec.horizontalPadding, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (initialSection != "chords") {
            item(key = "metronome") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(DaishuLuthierPalette.EbonyCard)
                        .border(1.dp, DaishuLuthierPalette.MapleSeamSubtle, RoundedCornerShape(16.dp))
                        .padding(14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            stringResource(R.string.toolkit_metro_title),
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp
                        )
                        Text(timeSigs[sigIdx].first, color = Color(0xFF34D399), fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        val totalBeats = timeSigs[sigIdx].second
                        for (b in 1..totalBeats) {
                            val lit = metroPlaying && currentBeat == b
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(
                                        when {
                                            lit && b == 1 -> Color(0xFF10B981)
                                            lit -> Color(0x4D3B82F6)
                                            else -> Color(0xFF0D131F)
                                        }
                                    )
                                    .border(1.5.dp, if (lit) Color(0xFF34D399) else Color(0xFF263248), CircleShape)
                            ) {
                                Text(
                                    text = "$b",
                                    color = if (lit && b == 1) Color(0xFF042F2E) else Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(-5, -1).forEach { d ->
                            Text(
                                text = "$d",
                                color = Color(0xFFCBD5E1),
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color(0xFF1C2536))
                                    .clickable { bpm = (bpm + d).coerceIn(40, 220) }
                                    .padding(horizontal = 9.dp, vertical = 6.dp)
                            )
                        }
                        Text("$bpm BPM", color = Color(0xFF34D399), fontSize = 24.sp, fontWeight = FontWeight.Black)
                        listOf("+1" to 1, "+5" to 5).forEach { (lbl, d) ->
                            Text(
                                text = lbl,
                                color = Color(0xFFCBD5E1),
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color(0xFF1C2536))
                                    .clickable { bpm = (bpm + d).coerceIn(40, 220) }
                                    .padding(horizontal = 9.dp, vertical = 6.dp)
                            )
                        }
                    }

                    Slider(
                        value = bpm.toFloat(),
                        onValueChange = { bpm = it.roundToInt().coerceIn(40, 220) },
                        valueRange = 40f..220f
                    )

                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = if (metroPlaying) {
                                stringResource(R.string.toolkit_metro_stop)
                            } else {
                                stringResource(R.string.toolkit_metro_start)
                            },
                            color = Color(0xFF042F2E),
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (metroPlaying) Color(0xFFF59E0B) else Color(0xFF10B981))
                                .clickable { metroPlaying = !metroPlaying }
                                .padding(horizontal = 14.dp, vertical = 8.dp)
                        )

                        Text(
                            text = stringResource(R.string.toolkit_metro_tap),
                            color = Color(0xFFE2E8F0),
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0xFF1C2536))
                                .clickable {
                                    val now = System.currentTimeMillis()
                                    tapTimes.removeAll { now - it > 3000L }
                                    tapTimes.add(now)
                                    audioEngine.playDrumHit("click")
                                    if (tapTimes.size >= 2) {
                                        val intervals = (1 until tapTimes.size).map { tapTimes[it] - tapTimes[it - 1] }
                                        val avg = intervals.average()
                                        if (avg > 100) {
                                            bpm = (60000.0 / avg).roundToInt().coerceIn(40, 220)
                                        }
                                    }
                                }
                                .padding(horizontal = 14.dp, vertical = 8.dp)
                        )

                        Text(
                            text = stringResource(R.string.toolkit_metro_sig_fmt, timeSigs[sigIdx].first),
                            color = Color(0xFFE2E8F0),
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0xFF1C2536))
                                .clickable { sigIdx = (sigIdx + 1) % timeSigs.size }
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }
            }
        }

        if (initialSection != "metronome") {
            item(key = "chords_header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(DaishuLuthierPalette.EbonyCard)
                        .border(1.dp, DaishuLuthierPalette.MapleSeamSubtle, RoundedCornerShape(16.dp))
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = chordsTitle,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("guitar" to R.string.toolkit_inst_guitar, "ukulele" to R.string.toolkit_inst_ukulele)
                            .forEach { (k, lblRes) ->
                                val active = dictInst == k
                                Text(
                                    text = stringResource(lblRes),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (active) DaishuLuthierPalette.EbonyInk else DaishuLuthierPalette.NickelMuted,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(if (active) DaishuLuthierPalette.MapleHoney else DaishuLuthierPalette.EbonyBg)
                                        .clickable { dictInst = k }
                                        .padding(horizontal = 9.dp, vertical = 4.dp)
                                )
                            }
                    }
                }
            }

            items(chunkedRows, key = { row -> row.joinToString { it.symbol } }) { rowGroup ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    rowGroup.forEach { chord ->
                        ToolkitChordCell(
                            chord = chord,
                            isLeftHanded = isLeftHanded,
                            modifier = Modifier.weight(1f),
                            onPlay = { audioEngine.strumMidiNotes(chord.midiNotes, 0.30) }
                        )
                    }
                    repeat(cols - rowGroup.size) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun ToolkitChordCell(
    chord: ChordVoicing,
    isLeftHanded: Boolean,
    modifier: Modifier = Modifier,
    onPlay: () -> Unit
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF0D131F))
            .border(1.dp, Color(0xFF263248), RoundedCornerShape(12.dp))
            .clickable(onClick = onPlay)
            .padding(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(chord.symbol, color = Color(0xFF34D399), fontSize = 17.sp, fontWeight = FontWeight.Black)
            if (chord.isBarre) {
                Text(
                    stringResource(R.string.toolkit_barre_tag),
                    color = Color(0xFFFBBF24),
                    fontSize = 10.sp
                )
            }
        }
        val preferEn = LocalContext.current.resources.configuration.locales[0].language != "zh"
        Text(CatalogLocalization.chordName(chord, preferEn), color = Color(0xFF94A3B8), fontSize = 11.sp)
        Spacer(modifier = Modifier.height(6.dp))

        val maxFret = chord.frets.maxOrNull() ?: 4
        val minPosFret = chord.frets.filter { it > 0 }.minOrNull() ?: 1
        val baseFret = if (maxFret <= 4) 1 else minPosFret
        val orderedIndices = if (isLeftHanded) chord.frets.indices.reversed().toList() else chord.frets.indices.toList()

        if (baseFret > 1) {
            Text(
                text = stringResource(R.string.toolkit_start_fret_fmt, baseFret),
                color = Color(0xFFFDE68A),
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(6.dp))
                .background(Color(0xFF131B2B))
                .padding(6.dp),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            orderedIndices.forEach { idx ->
                val fretVal = chord.frets[idx]
                val finger = chord.fingers.getOrElse(idx) { 0 }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = when {
                            fretVal < 0 -> "✕"
                            fretVal == 0 -> "○"
                            else -> " "
                        },
                        color = Color(0xFFCBD5E1),
                        fontSize = 9.sp
                    )
                    for (f in baseFret..(baseFret + 3)) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(width = 15.dp, height = 15.dp)
                                .border(0.5.dp, Color(0xFF334155))
                        ) {
                            if (fretVal == f) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(12.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xFF10B981))
                                ) {
                                    Text(
                                        text = if (finger > 0) "$finger" else "",
                                        color = Color(0xFF042F2E),
                                        fontSize = 8.sp,
                                        fontWeight = FontWeight.Black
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
package com.daishu.makamtuner.ui

import android.os.Handler
import android.os.Looper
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.daishu.makamtuner.R
import com.daishu.makamtuner.billing.MakamEntitlementSnapshot
import com.daishu.makamtuner.core.MakamAudioIo
import com.daishu.makamtuner.core.MakamTheoryCatalog
import com.daishu.makamtuner.core.UsulHit
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MakamUsulScreen(
    audioIo: MakamAudioIo,
    entitlement: MakamEntitlementSnapshot,
    onOpenPaywall: (String) -> Unit
) {
    val lang = remember { Locale.getDefault().language.lowercase(Locale.US) }
    val mainHandler = remember { Handler(Looper.getMainLooper()) }

    var selectedUsulId by remember { mutableStateOf(MakamTheoryCatalog.USUL_PATTERNS.first().id) }
    val pattern = MakamTheoryCatalog.USUL_PATTERNS.firstOrNull { it.id == selectedUsulId }
        ?: MakamTheoryCatalog.USUL_PATTERNS.first()

    var bpm by remember { mutableIntStateOf(pattern.defaultBpm) }
    var isPlaying by remember { mutableStateOf(false) }
    var activeBeatIndex by remember { mutableIntStateOf(-1) }

    DisposableEffect(Unit) {
        onDispose {
            mainHandler.removeCallbacksAndMessages(null)
            audioIo.stopUsulMetronome()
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
                .background(Color(0xFF131B29))
                .border(1.dp, Color(0xFF223047), RoundedCornerShape(14.dp))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = stringResource(R.string.usul_heading),
                color = Color.White,
                fontSize = 16.sp,
                fontWeight = FontWeight.ExtraBold
            )
            Text(
                text = stringResource(R.string.usul_sub),
                color = Color(0xFF94A3B8),
                fontSize = 11.sp,
                lineHeight = 16.sp
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                MakamTheoryCatalog.USUL_PATTERNS.forEach { item ->
                    val sel = item.id == pattern.id
                    val unlocked = entitlement.canUseUsul(item)
                    val displayName = item.localizedName(lang)
                    val title = if (unlocked) {
                        "${item.timeSignature} $displayName"
                    } else {
                        "🔒 ${item.timeSignature} $displayName"
                    }
                    Text(
                        text = title,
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
                                    onOpenPaywall("usul:${item.id}")
                                } else {
                                    selectedUsulId = item.id
                                    bpm = item.defaultBpm
                                    if (isPlaying) {
                                        activeBeatIndex = 0
                                        audioIo.updateUsulParams(item, bpm)
                                    }
                                }
                            }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }
        }

        // Visual Düm / Tek / Ka Pattern Card + BPM Controls
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xFF131B29))
                .border(1.dp, Color(0xFF223047), RoundedCornerShape(14.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "${pattern.localizedName(lang)} (${pattern.timeSignature})",
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = pattern.subdivisionLabel,
                        color = Color(0xFF34D399),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                Text(
                    text = stringResource(if (isPlaying) R.string.usul_stop_btn else R.string.usul_start_btn),
                    color = if (isPlaying) Color.White else Color(0xFF042F2E),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (isPlaying) Color(0xFFF43F5E) else Color(0xFF10B981))
                        .semantics { role = Role.Button }
                        .clickable {
                            if (isPlaying) {
                                audioIo.stopUsulMetronome()
                                isPlaying = false
                                activeBeatIndex = -1
                            } else {
                                isPlaying = true
                                audioIo.startUsulMetronome(pattern, bpm) { idx ->
                                    mainHandler.post {
                                        activeBeatIndex = idx
                                    }
                                }
                            }
                        }
                        .padding(horizontal = 14.dp, vertical = 9.dp)
                )
            }

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                pattern.beats.forEachIndexed { idx, hit ->
                    val isNow = idx == activeBeatIndex && isPlaying
                    val label = when (hit) {
                        UsulHit.DUM -> stringResource(R.string.usul_beat_dum)
                        UsulHit.TEK -> stringResource(R.string.usul_beat_tek)
                        UsulHit.KA -> stringResource(R.string.usul_beat_ka)
                        UsulHit.REST -> "·"
                    }
                    val bg = when {
                        isNow && hit == UsulHit.DUM -> Color(0xFF10B981)
                        isNow && hit != UsulHit.REST -> Color(0xFF38BDF8)
                        isNow -> Color(0xFF334155)
                        hit == UsulHit.DUM -> Color(0x2810B981)
                        hit == UsulHit.TEK -> Color(0x2238BDF8)
                        hit == UsulHit.KA -> Color(0xFF1A2538)
                        else -> Color(0xFF0B1018)
                    }
                    val txtColor = when {
                        isNow -> Color(0xFF042F2E)
                        hit == UsulHit.DUM -> Color(0xFF34D399)
                        hit == UsulHit.TEK -> Color(0xFF7DD3FC)
                        hit == UsulHit.KA -> Color(0xFFCBD5E1)
                        else -> Color(0xFF475569)
                    }
                    Text(
                        text = label,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = txtColor,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(bg)
                            .border(
                                1.dp,
                                if (isNow) Color.White else Color(0xFF223047),
                                RoundedCornerShape(8.dp)
                            )
                            .semantics {
                                contentDescription = "${idx + 1}: $label"
                            }
                            .padding(horizontal = 10.dp, vertical = 7.dp)
                    )
                }
            }

            // BPM Stepper (explicit eighth-note vs quarter-note reference)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFF0B1018))
                    .border(1.dp, Color(0xFF223047), RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(-5, -1).forEach { delta ->
                        Text(
                            text = "$delta",
                            color = Color(0xFFFBBF24),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color(0xFF131B29))
                                .semantics { role = Role.Button }
                                .clickable {
                                    bpm = (bpm + delta).coerceIn(40, 220)
                                    if (isPlaying) audioIo.updateUsulParams(pattern, bpm)
                                }
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }
                val bpmFmtRes = if (pattern.timeSignature.endsWith("/8")) {
                    R.string.usul_bpm_eighth_fmt
                } else {
                    R.string.usul_bpm_quarter_fmt
                }
                Text(
                    text = stringResource(bpmFmtRes, bpm),
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(1, 5).forEach { delta ->
                        Text(
                            text = "+$delta",
                            color = Color(0xFF34D399),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color(0xFF131B29))
                                .semantics { role = Role.Button }
                                .clickable {
                                    bpm = (bpm + delta).coerceIn(40, 220)
                                    if (isPlaying) audioIo.updateUsulParams(pattern, bpm)
                                }
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }
            }

            Text(
                text = stringResource(R.string.usul_legend),
                color = Color(0xFF64748B),
                fontSize = 11.sp,
                lineHeight = 15.sp
            )
        }
    }
}

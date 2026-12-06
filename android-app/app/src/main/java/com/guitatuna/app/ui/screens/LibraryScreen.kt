package com.guitatuna.app.ui.screens

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.guitatuna.app.core.AndroidGuitarAudioEngine
import com.guitatuna.app.data.CatalogBundle
import com.guitatuna.app.data.CatalogRepository
import com.guitatuna.app.data.ChordVoicing
import com.guitatuna.app.data.SongItem
import com.guitatuna.app.ui.ResponsiveSpec

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LibraryScreen(
    spec: ResponsiveSpec,
    songs: List<SongItem>,
    chords: List<ChordVoicing>,
    audioEngine: AndroidGuitarAudioEngine,
    onCatalogSynced: (CatalogBundle) -> Unit,
    onOpenSong: (SongItem) -> Unit
) {
    val context = LocalContext.current
    var keyword by remember { mutableStateOf("") }
    var instFilter by remember { mutableStateOf("all") }
    var noBarreOnly by remember { mutableStateOf(false) }
    val selectedChords = remember { mutableStateListOf<String>() }

    var showSyncDialog by remember { mutableStateOf(false) }
    var studioUrl by remember { mutableStateOf("http://10.0.2.2:8765") }

    val commonChords = listOf("C", "G", "Am", "Em", "Fmaj7", "D", "Dm", "E7", "B7")

    val filtered = songs.mapNotNull { song ->
        if (instFilter != "all" && song.instrument != instFilter) return@mapNotNull null
        if (noBarreOnly && song.hasBarre && song.simplifiedChords.isEmpty()) return@mapNotNull null
        val kw = keyword.trim().lowercase()
        if (kw.isNotEmpty()) {
            val hay = "${song.title} ${song.artist} ${song.tags.joinToString(" ")}".lowercase()
            if (!hay.contains(kw)) return@mapNotNull null
        }

        val targetChords = song.simplifiedChords.ifEmpty { song.chords }
        val missing = if (selectedChords.isEmpty()) emptyList() else targetChords.filter { it !in selectedChords }
        val coverage = if (selectedChords.isEmpty() || targetChords.isEmpty()) {
            1.0
        } else {
            (targetChords.size - missing.size).toDouble() / targetChords.size
        }
        if (selectedChords.isNotEmpty() && coverage < 0.5) return@mapNotNull null
        Triple(song, missing, coverage)
    }.let { list ->
        if (selectedChords.isNotEmpty()) list.sortedByDescending { it.third } else list
    }

    if (showSyncDialog) {
        AlertDialog(
            onDismissRequest = { showSyncDialog = false },
            title = { Text("热同步后台 Web 制谱工作台") },
            text = {
                Column {
                    Text(
                        "Android 模拟器默认填 http://10.0.2.2:8765；真机同一 Wi-Fi 请填电脑局域网 IP（如 http://192.168.1.x:8765）",
                        fontSize = 12.sp
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = studioUrl,
                        onValueChange = { studioUrl = it },
                        singleLine = true,
                        label = { Text("制谱服务地址") }
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    showSyncDialog = false
                    Thread {
                        val res = CatalogRepository.syncFromStudioUrl(context, studioUrl)
                        android.os.Handler(android.os.Looper.getMainLooper()).post {
                            res.onSuccess { bundle ->
                                onCatalogSynced(bundle)
                                Toast.makeText(context, "已成功热同步 ${bundle.songs.size} 首曲谱！", Toast.LENGTH_SHORT).show()
                            }.onFailure { err ->
                                Toast.makeText(context, "连接失败(${err.message})，当前使用内置离线曲库", Toast.LENGTH_LONG).show()
                            }
                        }
                    }.start()
                }) {
                    Text("立即拉取")
                }
            },
            dismissButton = {
                TextButton(onClick = { showSyncDialog = false }) {
                    Text("取消")
                }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = spec.horizontalPadding, vertical = 12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = keyword,
                onValueChange = { keyword = it },
                placeholder = { Text("搜歌名 / 歌手 / 标签（如：送别、卡农）", fontSize = 12.sp) },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = "🔄 同步新谱",
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF93C5FD),
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0x2E3B82F6))
                    .border(1.dp, Color(0x733B82F6), RoundedCornerShape(10.dp))
                    .clickable { showSyncDialog = true }
                    .padding(horizontal = 12.dp, vertical = 14.dp)
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("all" to "全部乐器", "guitar" to "吉他谱", "ukulele" to "尤克里里").forEach { (k, lbl) ->
                    val active = instFilter == k
                    Text(
                        text = lbl,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (active) Color(0xFF042F2E) else Color(0xFFE2E8F0),
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (active) Color(0xFF10B981) else Color(0xFF1C2536))
                            .clickable { instFilter = k }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }

            Text(
                text = "✨ 免横按友好",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (noBarreOnly) Color(0xFF042F2E) else Color(0xFFE2E8F0),
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (noBarreOnly) Color(0xFF10B981) else Color(0xFF1C2536))
                    .clickable { noBarreOnly = !noBarreOnly }
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xFF131A26))
                .border(1.dp, Color(0xFF1F2B3E), RoundedCornerShape(14.dp))
                .padding(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("🎸 按「我已学会的和弦」反向筛歌", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                if (selectedChords.isNotEmpty()) {
                    Text(
                        text = "清空(${selectedChords.size})",
                        color = Color(0xFF38BDF8),
                        fontSize = 11.sp,
                        modifier = Modifier.clickable { selectedChords.clear() }
                    )
                }
            }
            Text(
                text = "点选你会按的几个基础和弦，立即筛出今天就能完整弹唱的歌曲：",
                color = Color(0xFF94A3B8),
                fontSize = 11.sp,
                modifier = Modifier.padding(top = 3.dp, bottom = 8.dp)
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                commonChords.forEach { ch ->
                    val selected = ch in selectedChords
                    Text(
                        text = ch,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (selected) Color(0xFF34D399) else Color(0xFFCBD5E1),
                        modifier = Modifier
                            .clip(RoundedCornerShape(7.dp))
                            .background(if (selected) Color(0x3610B981) else Color(0xFF0D131F))
                            .border(
                                1.dp,
                                if (selected) Color(0xFF10B981) else Color(0xFF2A364D),
                                RoundedCornerShape(7.dp)
                            )
                            .clickable {
                                if (selected) {
                                    selectedChords.remove(ch)
                                } else {
                                    selectedChords.add(ch)
                                    chords.find { it.symbol == ch }?.let { audioEngine.strumMidiNotes(it.midiNotes, 0.25) }
                                }
                            }
                            .padding(horizontal = 11.dp, vertical = 5.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = "共找到 ${filtered.size} 首全深度曲谱（自适应 ${spec.songGridColumns} 列网格）",
            color = Color(0xFF94A3B8),
            fontSize = 11.sp
        )
        Spacer(modifier = Modifier.height(8.dp))

        // 自适应 1 列（手机）或 2 列（折叠屏/平板/横屏）歌曲网格
        filtered.chunked(spec.songGridColumns).forEach { rowItems ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Top
            ) {
                rowItems.forEach { (song, missing, _) ->
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0xFF131A26))
                            .border(1.dp, Color(0xFF1F2B3E), RoundedCornerShape(14.dp))
                            .clickable { onOpenSong(song) }
                            .padding(14.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(song.title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                                Text(song.artist, color = Color(0xFF94A3B8), fontSize = 11.sp, modifier = Modifier.padding(top = 2.dp))
                            }
                            Text(
                                text = song.difficultyLabel,
                                color = Color(0xFF34D399),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(99.dp))
                                    .background(Color(0x2810B981))
                                    .padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                        }

                        Text(
                            text = song.summary,
                            color = Color(0xFFCBD5E1),
                            fontSize = 12.sp,
                            modifier = Modifier.padding(vertical = 7.dp)
                        )

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "${if (song.instrument == "ukulele") "尤克里里" else "吉他"} · ${song.arrangedKey}调",
                                color = Color(0xFF93C5FD),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color(0x283B82F6))
                                    .padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                            if (song.capo > 0) {
                                Text(
                                    text = "Capo ${song.capo}品",
                                    color = Color(0xFFFBBF24),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(Color(0x28F59E0B))
                                        .padding(horizontal = 7.dp, vertical = 2.dp)
                                )
                            }
                            Text("${song.bpm} BPM · ${song.timeSignature}", color = Color(0xFF94A3B8), fontSize = 11.sp)
                        }

                        Spacer(modifier = Modifier.height(8.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text("和弦:", color = Color(0xFF94A3B8), fontSize = 11.sp)
                            song.chords.forEach { ch ->
                                Text(
                                    text = ch,
                                    color = Color(0xFF34D399),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(5.dp))
                                        .background(Color(0xFF1C2536))
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }

                        if (selectedChords.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(8.dp))
                            val ready = missing.isEmpty()
                            Text(
                                text = if (ready) "✅ 用已会和弦可直接弹唱！" else "💡 仅差 [${missing.joinToString(", ")}]",
                                color = if (ready) Color(0xFF34D399) else Color(0xFFFBBF24),
                                fontSize = 11.sp,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(7.dp))
                                    .background(if (ready) Color(0x1F10B981) else Color(0x1FF59E0B))
                                    .padding(horizontal = 8.dp, vertical = 5.dp)
                            )
                        }
                    }
                }
                repeat(spec.songGridColumns - rowItems.size) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

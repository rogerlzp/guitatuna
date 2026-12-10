package com.guitatuna.app.ui.screens

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.guitatuna.app.BuildConfig
import com.guitatuna.app.R
import com.guitatuna.app.billing.BillingUiState
import com.guitatuna.app.billing.EntitlementSnapshot
import com.guitatuna.app.billing.FREE_MONTHLY_PRIVATE_IMPORT_LIMIT
import com.guitatuna.app.billing.ProFeature
import com.guitatuna.app.core.GuitarAudioEngine
import com.guitatuna.app.core.OpsTelemetryClient
import com.guitatuna.app.core.SongPlayLevel
import com.guitatuna.app.core.VirtualGuitarTake
import com.guitatuna.app.core.VirtualGuitarTakeStore
import com.guitatuna.app.data.CatalogBundle
import com.guitatuna.app.data.CatalogRepository
import com.guitatuna.app.data.SongItem
import com.guitatuna.app.learner.AiCompanionInsight
import com.guitatuna.app.learner.AiGuitarCompanionEngine
import com.guitatuna.app.learner.LearnerRepository
import com.guitatuna.app.learner.LearnerState
import com.guitatuna.app.learner.PracticeLaunchConfig
import com.guitatuna.app.learner.ReviewReminderScheduler
import com.guitatuna.app.ui.ResponsiveSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

private val PROFILE_AVATAR_EMOJIS = listOf("🎸", "🎵", "🌿", "🌙", "☕", "🎧", "🐾", "✨")
private val FEEDBACK_CATEGORIES = listOf("手感建议", "音色感受", "找歌许愿", "遇到问题")

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProfileScreen(
    spec: ResponsiveSpec,
    catalog: CatalogBundle,
    learnerState: LearnerState,
    learnerRepo: LearnerRepository,
    audioEngine: GuitarAudioEngine,
    onLearnerStateChanged: (LearnerState) -> Unit,
    onCatalogChanged: (CatalogBundle) -> Unit,
    onOpenSongWithConfig: (SongItem, PracticeLaunchConfig) -> Unit,
    onReplayWelcome: () -> Unit,
    onBack: () -> Unit,
    entitlement: EntitlementSnapshot = EntitlementSnapshot(),
    billingUiState: BillingUiState = BillingUiState(),
    onOpenPaywall: (String) -> Unit = {},
    onRestorePurchases: () -> Unit = {},
    onDebugProOverride: (Boolean?) -> Unit = {},
    isRootTab: Boolean = false,
    songs: List<SongItem> = emptyList(),
    onOpenToolkit: () -> Unit = {},
    onOpenCourse: () -> Unit = {},
    onExecuteCompanionAction: (AiCompanionInsight) -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val profile = learnerState.profile

    var savedTakes by remember { mutableStateOf(VirtualGuitarTakeStore.loadTakes(context)) }
    var playingTakeId by remember { mutableStateOf<String?>(null) }
    var playTakeJob by remember { mutableStateOf<Job?>(null) }
    var takePendingDelete by remember { mutableStateOf<VirtualGuitarTake?>(null) }

    var showProfileEditDialog by remember { mutableStateOf(false) }
    var draftName by remember(profile.displayName) { mutableStateOf(profile.displayName) }
    var draftEmoji by remember(profile.avatarEmoji) { mutableStateOf(profile.avatarEmoji) }

    var showResetConfirm by remember { mutableStateOf(false) }
    var devDiagUnlocked by remember { mutableStateOf(false) }
    var versionTapCount by remember { mutableIntStateOf(0) }
    var diagExpanded by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        OpsTelemetryClient.track("profile_opened")
    }

    DisposableEffect(Unit) {
        onDispose {
            playTakeJob?.cancel()
            audioEngine.allNotesOff()
        }
    }

    fun playTake(take: VirtualGuitarTake) {
        if (playingTakeId == take.id) {
            playTakeJob?.cancel()
            audioEngine.allNotesOff()
            playingTakeId = null
            return
        }
        playTakeJob?.cancel()
        audioEngine.allNotesOff()
        playingTakeId = take.id
        playTakeJob = scope.launch {
            var lastOffset = 0L
            for (ev in take.events.sortedBy { it.offsetMs }) {
                val waitMs = (ev.offsetMs - lastOffset).coerceAtLeast(0L)
                if (waitMs > 0L) delay(waitMs)
                lastOffset = ev.offsetMs
                audioEngine.pluckString(
                    stringNum = ev.stringNum,
                    midi = ev.midi,
                    durationSec = 1.65,
                    gain = ev.gain,
                    warmth = ev.warmth,
                    isBass = ev.isBass
                )
            }
            delay(650L)
            playingTakeId = null
        }
        OpsTelemetryClient.track("profile_action", mapOf("action" to "play_take", "events" to take.events.size))
    }

    fun exportLocalBackup() {
        try {
            val json = learnerRepo.exportStateJson()
            val dir = File(context.cacheDir, "exports").apply { mkdirs() }
            val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.getDefault()).format(Date())
            val file = File(dir, "daishu_backup_$stamp.json")
            file.writeText(json, Charsets.UTF_8)
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "application/json"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, "袋鼠调音本地学习记录备份")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, "导出我的本地记录"))
            OpsTelemetryClient.track("profile_action", mapOf("action" to "export_backup"))
        } catch (_: Throwable) {
            Toast.makeText(context, "导出失败，请稍后重试", Toast.LENGTH_SHORT).show()
        }
    }

    if (showProfileEditDialog) {
        AlertDialog(
            onDismissRequest = { showProfileEditDialog = false },
            title = { Text("修改琴房名片") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = draftName,
                        onValueChange = { if (it.length <= 16) draftName = it },
                        singleLine = true,
                        label = { Text("昵称（仅保存在本机）") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text("选一个喜欢的符号", fontSize = 12.sp, color = Color(0xFF94A3B8))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PROFILE_AVATAR_EMOJIS.forEach { em ->
                            val sel = draftEmoji == em
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(if (sel) Color(0x2810B981) else Color(0xFF1E293B))
                                    .border(1.dp, if (sel) Color(0xFF10B981) else Color(0xFF334155), CircleShape)
                                    .clickable { draftEmoji = em },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(em, fontSize = 19.sp)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val updated = learnerRepo.updateProfile(
                        displayName = draftName.trim().ifEmpty { "琴友" },
                        avatarEmoji = draftEmoji
                    )
                    onLearnerStateChanged(updated)
                    showProfileEditDialog = false
                    OpsTelemetryClient.track("profile_action", mapOf("action" to "edit_identity"))
                }) {
                    Text("保存")
                }
            },
            dismissButton = {
                TextButton(onClick = { showProfileEditDialog = false }) {
                    Text("取消")
                }
            }
        )
    }

    if (takePendingDelete != null) {
        val targetTake = takePendingDelete!!
        AlertDialog(
            onDismissRequest = { takePendingDelete = null },
            title = { Text("删除这段录音？") },
            text = { Text("将从本机移除「${targetTake.name}」，操作无法撤销。") },
            confirmButton = {
                TextButton(onClick = {
                    if (playingTakeId == targetTake.id) {
                        playTakeJob?.cancel()
                        audioEngine.allNotesOff()
                        playingTakeId = null
                    }
                    savedTakes = VirtualGuitarTakeStore.deleteTake(context, targetTake.id)
                    takePendingDelete = null
                    OpsTelemetryClient.track("profile_action", mapOf("action" to "delete_take"))
                }) {
                    Text("删除", color = Color(0xFFF87171))
                }
            },
            dismissButton = {
                TextButton(onClick = { takePendingDelete = null }) {
                    Text("保留")
                }
            }
        )
    }

    if (showResetConfirm) {
        AlertDialog(
            onDismissRequest = { showResetConfirm = false },
            title = { Text("清空本地练习记录？") },
            text = {
                Text("会清空本机的练习天数、熟练度、断点续练和本地设置，重新建立空白琴房（已保存的录音和导入曲谱会单独保留）。")
            },
            confirmButton = {
                TextButton(onClick = {
                    val fresh = learnerRepo.resetLocalData()
                    OpsTelemetryClient.setAnalyticsOptIn(fresh.profile.analyticsOptIn)
                    ReviewReminderScheduler.syncSchedule(context, fresh)
                    onLearnerStateChanged(fresh)
                    showResetConfirm = false
                    Toast.makeText(context, "已恢复为全新本地琴房", Toast.LENGTH_SHORT).show()
                }) {
                    Text("确认清空", color = Color(0xFFF87171))
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetConfirm = false }) {
                    Text("再想想")
                }
            }
        )
    }

    val privateImports = remember(catalog.songs) { catalog.songs.filter { it.isPrivateImport } }
    val effectiveSongs = remember(songs, catalog.songs) {
        if (songs.isNotEmpty()) songs else catalog.songs
    }
    val diagSnapshot = remember(profile.preferredTimbreMode) {
        audioEngine.readDiagnostics()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0B0F17))
            .verticalScroll(rememberScrollState())
            .padding(horizontal = spec.horizontalPadding, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 680.dp)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 顶部导航栏
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (!isRootTab) {
                        Text(
                            text = stringResource(R.string.common_back),
                            color = Color(0xFFCBD5E1),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0xFF131A26))
                                .border(1.dp, Color(0xFF223047), RoundedCornerShape(10.dp))
                                .clickable(onClick = onBack)
                                .padding(horizontal = 12.dp, vertical = 7.dp)
                        )
                    }
                    Text(
                        text = if (isRootTab) "我的" else stringResource(R.string.profile_title),
                        color = Color.White,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }

            // 1. 精简个人琴房名片
            ProfileCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(Color(0x2210B981))
                                .border(1.5.dp, Color(0xFF10B981), CircleShape)
                                .clickable {
                                    draftName = profile.displayName
                                    draftEmoji = profile.avatarEmoji
                                    showProfileEditDialog = true
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(profile.avatarEmoji, fontSize = 24.sp)
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = profile.displayName,
                                    color = Color.White,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                                Text(
                                    text = instrumentLabelZh(profile.instrument),
                                    color = Color(0xFF34D399),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(Color(0x1F10B981))
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                            Text(
                                text = "离线个人琴房 · ${savedTakes.size} 段录音 · ${privateImports.size} 首导入谱",
                                color = Color(0xFF94A3B8),
                                fontSize = 11.sp
                            )
                        }
                    }

                    SmallPillButton(
                        text = "编辑",
                        bg = Color(0xFF1E293B),
                        fg = Color(0xFFE2E8F0)
                    ) {
                        draftName = profile.displayName
                        draftEmoji = profile.avatarEmoji
                        showProfileEditDialog = true
                    }
                }

                val rp = learnerState.resumePointer
                if (rp != null) {
                    val matchedSong = effectiveSongs.firstOrNull { it.id == rp.songId }
                    if (matchedSong != null) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0x1810B981))
                                .border(1.dp, Color(0x4410B981), RoundedCornerShape(10.dp))
                                .clickable {
                                    OpsTelemetryClient.track(
                                        "resume_card_clicked",
                                        mapOf("song_id" to matchedSong.id, "source" to "profile")
                                    )
                                    if (!isRootTab) onBack()
                                    onOpenSongWithConfig(
                                        matchedSong,
                                        PracticeLaunchConfig(
                                            entry = "profile_resume",
                                            initialSectionId = rp.sectionId,
                                            initialSpeed = rp.nextSuggestedBpmRatio,
                                            initialTranspose = rp.transposeSemitones,
                                            initialSimplify = rp.simplifyBarre,
                                            initialMode = rp.lastMode
                                        )
                                    )
                                }
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "上次弹到《${rp.songTitle}》",
                                color = Color(0xFFE2E8F0),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f)
                            )
                            Text("接着弹 ›", color = Color(0xFF34D399), fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
                        }
                    }
                }
            }

            // 2. 🧰 实用工具（单行双入口）
            ProfileCard {
                Text("🧰 实用工具", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    QuickToolTile(
                        title = "⏱️ 节拍器 & 测速",
                        subtitle = "稳拍训练 · 测 BPM",
                        accent = Color(0xFF34D399),
                        modifier = Modifier.weight(1f),
                        onClick = {
                            OpsTelemetryClient.track("profile_action", mapOf("action" to "quick_tool_metronome"))
                            onOpenToolkit()
                        }
                    )
                    QuickToolTile(
                        title = "📖 和弦指法字典",
                        subtitle = "吉他 / 尤克指法试听",
                        accent = Color(0xFF38BDF8),
                        modifier = Modifier.weight(1f),
                        onClick = {
                            OpsTelemetryClient.track("profile_action", mapOf("action" to "quick_tool_chords"))
                            onOpenToolkit()
                        }
                    )
                }
            }

            // Card 2: 我的作品与私有曲谱
            ProfileCard {
                Text("🎙️ 我的录音箱（仅本机存储）", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
                if (savedTakes.isEmpty()) {
                    Text(
                        text = "在「弹吉他」录下的灵感片段会安静地躺在这里，随时可以回放或导出成 WAV 分享给朋友。",
                        color = Color(0xFF94A3B8),
                        fontSize = 12.sp,
                        lineHeight = 18.sp
                    )
                } else {
                    savedTakes.forEach { take ->
                        val isPlaying = playingTakeId == take.id
                        val dateLabel = remember(take.createdAtMs) {
                            if (take.createdAtMs > 0L) {
                                SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(take.createdAtMs))
                            } else "本机录音"
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0xFF0B0F17))
                                .border(1.dp, Color(0xFF1F2B3E), RoundedCornerShape(12.dp))
                                .padding(horizontal = 10.dp, vertical = 9.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(take.name, color = Color(0xFFF8FAFC), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                Text(
                                    text = "$dateLabel · ${(take.durationMs / 1000.0).let { String.format(Locale.US, "%.1fs", it) }} · ${take.events.size} 音",
                                    color = Color(0xFF94A3B8),
                                    fontSize = 10.sp
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                SmallPillButton(
                                    text = if (isPlaying) "⏹ 停止" else "▶ 试听",
                                    bg = if (isPlaying) Color(0x33F59E0B) else Color(0x2810B981),
                                    fg = if (isPlaying) Color(0xFFFBBF24) else Color(0xFF34D399)
                                ) {
                                    playTake(take)
                                }
                                SmallPillButton(text = "📤 WAV", bg = Color(0xFF1E293B), fg = Color(0xFF93C5FD)) {
                                    VirtualGuitarTakeStore.shareTakeWav(context, take)
                                    OpsTelemetryClient.track("profile_action", mapOf("action" to "share_take_wav"))
                                }
                                SmallPillButton(text = "🗑", bg = Color(0xFF1E293B), fg = Color(0xFFF87171)) {
                                    takePendingDelete = take
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("📄 我的私有导入谱", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
                    Text(
                        text = "${privateImports.size} 首",
                        color = Color(0xFF94A3B8),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                if (privateImports.isEmpty()) {
                    Text(
                        text = "还没有私有导入谱；在「曲库 → 一键贴谱」粘贴外部双行谱即可导入本机练习，与公共曲库严格隔离。",
                        color = Color(0xFF94A3B8),
                        fontSize = 12.sp,
                        lineHeight = 18.sp
                    )
                } else {
                    privateImports.forEach { song ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0xFF0B0F17))
                                .border(1.dp, Color(0xFF1F2B3E), RoundedCornerShape(12.dp))
                                .padding(horizontal = 10.dp, vertical = 9.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable {
                                        if (!isRootTab) onBack()
                                        onOpenSongWithConfig(song, PracticeLaunchConfig(entry = "profile_private_song"))
                                    }
                            ) {
                                Text(song.title, color = Color(0xFFF8FAFC), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                Text(
                                    text = "${song.artist.ifBlank { "私有草稿" }} · ${song.arrangedKey}调 · ${song.bpm} BPM",
                                    color = Color(0xFF94A3B8),
                                    fontSize = 10.sp
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                SmallPillButton(text = "弹这首", bg = Color(0x2810B981), fg = Color(0xFF34D399)) {
                                    if (!isRootTab) onBack()
                                    onOpenSongWithConfig(song, PracticeLaunchConfig(entry = "profile_private_song"))
                                }
                                SmallPillButton(text = "移除", bg = Color(0xFF1E293B), fg = Color(0xFFF87171)) {
                                    if (CatalogRepository.deleteUserImportedSong(context, song.id)) {
                                        onCatalogChanged(CatalogRepository.loadCatalog(context))
                                        Toast.makeText(context, "已移除私有曲谱", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 4. 🎛️ 练琴偏好
            ProfileCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("🎛️ 练琴偏好", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
                    Text(
                        text = "${if (diagSnapshot.isNativeActive) "Oboe" else diagSnapshot.activeEngine} · ${diagSnapshot.outputRoute}",
                        color = Color(0xFF93C5FD),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color(0xFF0B0F17))
                            .border(1.dp, Color(0xFF223047), RoundedCornerShape(999.dp))
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }

                // 常用乐器
                Text("常用乐器", color = Color(0xFFCBD5E1), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    listOf(
                        "guitar" to "🎸 民谣吉他",
                        "classical" to "🌿 古典吉他",
                        "ukulele" to "🏝️ 尤克里里",
                        "bass" to "🔊 贝斯"
                    ).forEach { (id, label) ->
                        ChoiceChipPill(label = label, selected = profile.instrument == id) {
                            val updated = learnerRepo.updateProfile(instrument = id)
                            onLearnerStateChanged(updated)
                            OpsTelemetryClient.track("profile_action", mapOf("action" to "instrument", "value" to id))
                        }
                    }
                }

                // 默认曲谱难度
                val currentPlayLevel = remember(profile.preferredPlayLevel) {
                    SongPlayLevel.entries.firstOrNull { it.levelIndex == profile.preferredPlayLevel }
                        ?: SongPlayLevel.L4_ORIGINAL_GROOVE
                }
                Text("默认曲谱难度", color = Color(0xFFCBD5E1), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    SongPlayLevel.entries.forEach { lv ->
                        ChoiceChipPill(
                            label = lv.shortLabel,
                            selected = currentPlayLevel == lv
                        ) {
                            val updated = learnerRepo.updateProfile(preferredPlayLevel = lv.levelIndex)
                            onLearnerStateChanged(updated)
                            OpsTelemetryClient.track(
                                "profile_action",
                                mapOf("action" to "preferred_play_level", "value" to lv.levelIndex)
                            )
                        }
                    }
                }
                Text(
                    text = currentPlayLevel.descZh,
                    color = Color(0xFF94A3B8),
                    fontSize = 11.sp
                )

                // 默认音色
                Text("默认吉他音色", color = Color(0xFFCBD5E1), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    listOf(
                        0 to "✨ 自动按曲风",
                        2 to "🪵 民谣钢弦 Steel",
                        1 to "🌿 古典尼龙 Nylon",
                        3 to "⚡ 电琴清音 (2x12 Cab)",
                        4 to "🔥 电琴过载 (4x12 Cab)"
                    ).forEach { (modeVal, label) ->
                        ChoiceChipPill(label = label, selected = profile.preferredTimbreMode == modeVal) {
                            audioEngine.setGuitarTimbreMode(modeVal)
                            val updated = learnerRepo.updateProfile(preferredTimbreMode = modeVal)
                            onLearnerStateChanged(updated)
                            OpsTelemetryClient.track("profile_action", mapOf("action" to "timbre", "value" to modeVal))
                        }
                    }
                }

                // 左右手习惯
                Text("持琴习惯", color = Color(0xFFCBD5E1), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChoiceChipPill(label = "右手琴（常规）", selected = profile.handedness != "left") {
                        onLearnerStateChanged(learnerRepo.updateProfile(handedness = "right"))
                    }
                    ChoiceChipPill(label = "左手琴", selected = profile.handedness == "left") {
                        onLearnerStateChanged(learnerRepo.updateProfile(handedness = "left"))
                    }
                }
            }

            // 5. ⚙️ 设置与关于（横排文字不挤竖、版本号收纳在此）
            ProfileCard {
                Text("⚙️ 设置与关于", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
                Text(
                    text = "🔒 录音与私有曲谱均仅保存在本机，绝不上传",
                    color = Color(0xFF94A3B8),
                    fontSize = 11.sp,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF0B0F17))
                        .clickable {
                            runCatching {
                                val intent = Intent(
                                    Intent.ACTION_VIEW,
                                    Uri.parse("https://rogerlzp.github.io/guitatuna/privacy-policy.html")
                                )
                                context.startActivity(intent)
                            }
                        }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(stringResource(R.string.profile_privacy_policy_btn), color = Color(0xFFE2E8F0), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Text("查看 ›", color = Color(0xFF34D399), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF0B0F17))
                        .clickable { showResetConfirm = true }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("清空本地练习记录", color = Color(0xFFE2E8F0), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Text("清空", color = Color(0xFFFCA5A5), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF0B0F17))
                        .clickable {
                            versionTapCount += 1
                            if (versionTapCount >= 5) {
                                versionTapCount = 0
                                devDiagUnlocked = !devDiagUnlocked
                                diagExpanded = devDiagUnlocked
                                Toast.makeText(
                                    context,
                                    if (devDiagUnlocked) "已解锁开发者音频引擎诊断" else "已隐藏开发者音频引擎诊断",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("当前版本", color = Color(0xFFE2E8F0), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        text = "v${BuildConfig.VERSION_NAME}",
                        color = if (devDiagUnlocked) Color(0xFF34D399) else Color(0xFF94A3B8),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // 隐藏开发者音频引擎诊断（连续点击底部「当前版本」5 次开启/关闭）
            if (devDiagUnlocked) {
                ProfileCard {
                    var diagRefreshTick by remember { mutableIntStateOf(0) }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFF0B0F17))
                            .clickable {
                                diagExpanded = !diagExpanded
                                if (diagExpanded) diagRefreshTick++
                            }
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("🩺 开发者音频引擎诊断", color = Color(0xFF94A3B8), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (diagExpanded) {
                                Text(
                                    text = "刷新",
                                    color = Color(0xFF34D399),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(Color(0x1810B981))
                                        .clickable { diagRefreshTick++ }
                                        .padding(horizontal = 7.dp, vertical = 2.dp)
                                )
                            }
                            Text(if (diagExpanded) "收起 ▲" else "展开 ▼", color = Color(0xFF38BDF8), fontSize = 11.sp)
                        }
                    }
                    if (diagExpanded) {
                        val diag = remember(diagExpanded, diagRefreshTick) { audioEngine.readDiagnostics() }
                        val spkOptText = if (audioEngine.isSpeakerOptimizationEnabled()) "外放补偿开启" else "直通(无外放染色)"
                        val routeMeta = buildString {
                            append(diag.outputRoute)
                            append(" · ").append(diag.routeSource)
                            if (diag.activeDeviceId > 0) append(" #").append(diag.activeDeviceId)
                        }
                        val cbDeadline = if (diag.callbackPeriodUs > 0L) " / ${diag.callbackPeriodUs}µs周期" else ""
                        val latStr = if (diag.estimatedLatencyMs > 0.0) {
                            String.format(Locale.US, "%.1fms", diag.estimatedLatencyMs)
                        } else {
                            "--"
                        }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0xFF0B0F17))
                                .border(1.dp, Color(0xFF1F2B3E), RoundedCornerShape(10.dp))
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            listOf(
                                "引擎与模式" to "${diag.activeEngine} · ${diag.performanceMode}",
                                "音频流" to "${diag.audioApi} / ${diag.sharingMode} (${diag.streamState})",
                                "输出路由" to routeMeta,
                                "外放补偿" to spkOptText,
                                "采样与缓冲" to "${diag.sampleRateHz}Hz · ${diag.framesPerBurst}/${diag.bufferSizeFrames} ($latStr)",
                                "音色库" to "${diag.loadedZones} Zones · ${diag.samplePackSource}",
                                "RT 回调" to "${diag.callbackCount}次 · Avg ${diag.callbackAvgUs} / P99.9 ${diag.callbackP999Us} / Max ${diag.callbackMaxUs}µs$cbDeadline",
                                "Deadline / XRun" to ">50%:${diag.callbackOver50PctCount} >80%:${diag.callbackOver80PctCount} >100%:${diag.callbackOver100PctCount} · XRun ${diag.xrunCount} (${diag.bufferTuneCount}t)",
                                "吉他激励器" to String.format(Locale.US, "In %.3f / Out %.3f (Guitar Only)", diag.exciterInputPeak, diag.exciterOutputPeak)
                            ).forEach { (k, v) ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(k, color = Color(0xFF94A3B8), fontSize = 11.sp)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(v, color = Color(0xFFE2E8F0), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun QuickToolTile(
    title: String,
    subtitle: String,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF0B0F17))
            .border(1.dp, Color(0xFF1F2B3E), RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(11.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = title,
            color = accent,
            fontSize = 12.sp,
            fontWeight = FontWeight.ExtraBold
        )
        Text(
            text = subtitle,
            color = Color(0xFF94A3B8),
            fontSize = 10.sp
        )
    }
}

@Composable
private fun ProfileCard(content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFF131A26))
            .border(1.dp, Color(0xFF1F2B3E), RoundedCornerShape(16.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        content()
    }
}

@Composable
private fun WarmStatCell(value: String, label: String, accent: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, color = accent, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
        Text(label, color = Color(0xFF94A3B8), fontSize = 10.sp)
    }
}

@Composable
private fun SmallPillButton(
    text: String,
    bg: Color,
    fg: Color,
    onClick: () -> Unit
) {
    Text(
        text = text,
        color = fg,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp)
    )
}

@Composable
private fun ChoiceChipPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Text(
        text = label,
        color = if (selected) Color(0xFF042F2E) else Color(0xFFE2E8F0),
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier
            .clip(RoundedCornerShape(9.dp))
            .background(if (selected) Color(0xFF10B981) else Color(0xFF1E293B))
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 6.dp)
    )
}

private fun instrumentLabelZh(instrumentId: String): String {
    return when (instrumentId) {
        "classical" -> "古典吉他"
        "ukulele" -> "尤克里里"
        "bass" -> "贝斯"
        else -> "民谣吉他"
    }
}

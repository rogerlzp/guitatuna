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

    var targetSliderMinutes by remember(profile.weeklyTargetMinutes) {
        mutableFloatStateOf(profile.weeklyTargetMinutes.toFloat().coerceIn(15f, 180f))
    }

    var feedbackCat by remember { mutableStateOf(FEEDBACK_CATEGORIES.first()) }
    var feedbackText by remember { mutableStateOf("") }
    var showResetConfirm by remember { mutableStateOf(false) }
    var moreSettingsExpanded by remember { mutableStateOf(false) }
    var diagExpanded by remember { mutableStateOf(false) }

    var hdDownloading by remember { mutableStateOf(false) }
    var hdProgressPct by remember { mutableIntStateOf(0) }
    var hdPackActive by remember { mutableStateOf(audioEngine.isHdPackActive()) }
    var hdZonesCount by remember { mutableIntStateOf(audioEngine.readDiagnostics().loadedZones) }
    var hdStatusMsg by remember { mutableStateOf("") }
    var hdServerUrl by remember { mutableStateOf("http://10.0.2.2:8765") }
    var showHdUrlEditor by remember { mutableStateOf(false) }

    val notifPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        val updated = learnerRepo.updateProfile(reminderEnabled = granted)
        onLearnerStateChanged(updated)
        ReviewReminderScheduler.syncSchedule(context, updated)
        OpsTelemetryClient.track(
            "profile_action",
            mapOf("action" to "reminder_toggle", "enabled" to granted)
        )
        Toast.makeText(
            context,
            if (granted) "已开启温和练琴提醒" else "未获得通知权限，你随时可以在这里重新开启",
            Toast.LENGTH_SHORT
        ).show()
    }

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

    val companionDays = learnerState.dailyLogs.size
    val totalMinutes = learnerState.dailyLogs.values.sumOf { it.minutes }
    val virtualMinutes = learnerState.dailyLogs.values.sumOf { it.virtualGuitarMinutes }
    val distinctSongs = learnerState.sessions
        .flatMap { s -> s.attempts.map { it.songId } }
        .filter { it.isNotBlank() }
        .toSet()
        .size
    val privateImports = remember(catalog.songs) { catalog.songs.filter { it.isPrivateImport } }
    val effectiveSongs = remember(songs, catalog.songs) {
        if (songs.isNotEmpty()) songs else catalog.songs
    }
    val diagSnapshot = remember(profile.preferredTimbreMode, hdPackActive) {
        audioEngine.readDiagnostics()
    }
    val completedCourseDays = remember(learnerState) {
        val coursePrefs = context.getSharedPreferences("gt_course_v3", Context.MODE_PRIVATE)
        (1..7).count { day -> coursePrefs.getBoolean("day_done_$day", false) }
    }
    val companionInsight = remember(
        learnerState,
        effectiveSongs,
        savedTakes.size,
        diagSnapshot.outputRoute,
        completedCourseDays
    ) {
        AiGuitarCompanionEngine.buildInsight(
            learnerState = learnerState,
            songs = effectiveSongs,
            savedTakesCount = savedTakes.size,
            outputRouteLabel = diagSnapshot.outputRoute,
            completedCourseDays = completedCourseDays
        )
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
                        text = if (isRootTab) "我的琴房" else stringResource(R.string.profile_title),
                        color = Color.White,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    if (isRootTab) {
                        Text(
                            text = "v${BuildConfig.VERSION_NAME}",
                            color = Color(0xFF94A3B8),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(Color(0xFF131A26))
                                .border(1.dp, Color(0xFF223047), RoundedCornerShape(999.dp))
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
                if (isRootTab) {
                    SmallPillButton(
                        text = "编辑资料",
                        bg = Color(0xFF1E293B),
                        fg = Color(0xFFE2E8F0)
                    ) {
                        draftName = profile.displayName
                        draftEmoji = profile.avatarEmoji
                        showProfileEditDialog = true
                    }
                } else {
                    Text(
                        text = "v${BuildConfig.VERSION_NAME}",
                        color = Color(0xFF64748B),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }

            // Layer 1A: 我的琴房名片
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
                                .size(52.dp)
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
                            Text(profile.avatarEmoji, fontSize = 26.sp)
                        }
                        Column {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = profile.displayName,
                                    color = Color.White,
                                    fontSize = 17.sp,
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
                                text = stringResource(R.string.profile_offline_subtitle),
                                color = Color(0xFF94A3B8),
                                fontSize = 11.sp
                            )
                        }
                    }

                    if (!isRootTab) {
                        Text(
                            text = "编辑",
                            color = Color(0xFF94A3B8),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0xFF1E293B))
                                .clickable {
                                    draftName = profile.displayName
                                    draftEmoji = profile.avatarEmoji
                                    showProfileEditDialog = true
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }

                // 温和正向统计（无断签愧疚）
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF0B0F17))
                        .padding(vertical = 12.dp, horizontal = 8.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    WarmStatCell(value = "${companionDays}天", label = "陪伴天数", accent = Color(0xFF34D399))
                    WarmStatCell(
                        value = "${totalMinutes}分",
                        label = if (virtualMinutes > 0) "含虚拟${virtualMinutes}分" else "累计时光",
                        accent = Color(0xFF38BDF8)
                    )
                    WarmStatCell(value = "${savedTakes.size}段", label = "我的录音", accent = Color(0xFFFBBF24))
                    WarmStatCell(value = "${distinctSongs}首", label = "练过曲目", accent = Color(0xFFC084FC))
                }

                val rp = learnerState.resumePointer
                if (rp != null) {
                    val matchedSong = effectiveSongs.firstOrNull { it.id == rp.songId }
                    if (matchedSong != null) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0x1810B981))
                                .border(1.dp, Color(0x4410B981), RoundedCornerShape(12.dp))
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
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "上次弹到《${rp.songTitle}》",
                                    color = Color(0xFFE2E8F0),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "要接着来一段吗？· 建议 ${(rp.nextSuggestedBpmRatio * 100).roundToInt()}% 速度",
                                    color = Color(0xFF94A3B8),
                                    fontSize = 11.sp
                                )
                            }
                            Text("接着弹 ›", color = Color(0xFF34D399), fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
                        }
                    }
                }
            }

            // Layer 1B: ✨ AI 琴伴卡片
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0xFF102027))
                    .border(1.dp, Color(0x5510B981), RoundedCornerShape(16.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "✨ AI 琴伴",
                            color = Color(0xFFA7F3D0),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        if (companionInsight.badge.isNotBlank()) {
                            Text(
                                text = companionInsight.badge,
                                color = Color(0xFF34D399),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(Color(0x2810B981))
                                    .padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                    if (companionInsight.hardwareHint.isNotBlank()) {
                        Text(
                            text = companionInsight.hardwareHint,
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
                }

                Text(
                    text = companionInsight.title,
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Text(
                    text = companionInsight.detail,
                    color = Color(0xFFCBD5E1),
                    fontSize = 12.sp,
                    lineHeight = 18.sp
                )

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF10B981))
                        .clickable {
                            OpsTelemetryClient.track(
                                "profile_action",
                                mapOf(
                                    "action" to "ai_companion_cta",
                                    "target" to companionInsight.actionTarget.name
                                )
                            )
                            onExecuteCompanionAction(companionInsight)
                        }
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = companionInsight.primaryCtaLabel,
                        color = Color(0xFF042F2E),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }

            // Layer 2: 🧰 常用工具宫格 (2x2 Grid)
            ProfileCard {
                Text("🧰 常用工具", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                            title = "🎼 和弦词典 & 挑战",
                            subtitle = "指法图 · 换和弦",
                            accent = Color(0xFF38BDF8),
                            modifier = Modifier.weight(1f),
                            onClick = {
                                OpsTelemetryClient.track("profile_action", mapOf("action" to "quick_tool_chords"))
                                onOpenToolkit()
                            }
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        QuickToolTile(
                            title = "🎛️ 效果器 & 音色",
                            subtitle = "延迟 · 失真 · 混响",
                            accent = Color(0xFFFBBF24),
                            modifier = Modifier.weight(1f),
                            onClick = {
                                OpsTelemetryClient.track("profile_action", mapOf("action" to "quick_tool_fx"))
                                onOpenToolkit()
                            }
                        )
                        QuickToolTile(
                            title = "🏆 新手 7 天速通",
                            subtitle = if (completedCourseDays > 0) "已完成 $completedCourseDays/7 天" else "从零跟练 · 周报",
                            accent = Color(0xFFC084FC),
                            modifier = Modifier.weight(1f),
                            onClick = {
                                OpsTelemetryClient.track("profile_action", mapOf("action" to "quick_tool_course"))
                                onOpenCourse()
                            }
                        )
                    }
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

            // Layer 3B: 声音与手感偏好
            ProfileCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("🎛️ 声音与手感偏好", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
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

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("开屏清脆吉他声", color = Color(0xFFE2E8F0), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        Text("启动时轻拨一组 Cadd9 泛音，系统静音时自动保持安静", color = Color(0xFF94A3B8), fontSize = 11.sp)
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SmallPillButton(text = "🔊 试听", bg = Color(0xFF1E293B), fg = Color(0xFFFBBF24)) {
                            scope.launch {
                                SplashGuitarMotif.playCrispMotif(audioEngine, playAudio = true)
                            }
                        }
                        Switch(
                            checked = profile.splashSoundEnabled,
                            onCheckedChange = { enabled ->
                                val updated = learnerRepo.updateProfile(splashSoundEnabled = enabled)
                                onLearnerStateChanged(updated)
                                OpsTelemetryClient.track(
                                    "profile_action",
                                    mapOf("action" to "splash_sound_toggle", "enabled" to enabled)
                                )
                            }
                        )
                    }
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

                // 可选高清音色扩展包（约 15–22 MB · 按需下载，保持基础安装包轻盈）
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF0B0F17))
                        .border(
                            1.dp,
                            if (hdPackActive) Color(0x5510B981) else Color(0xFF1F2B3E),
                            RoundedCornerShape(12.dp)
                        )
                        .padding(11.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.profile_hd_title),
                                color = Color(0xFFF8FAFC),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Text(
                                text = if (hdPackActive) {
                                    "已启用高清扩展包 · $hdZonesCount 个 CC0 音区（4 力度木吉他 + 实录电吉他/护弦闷音/擦弦）"
                                } else {
                                    "当前：内置轻量版（$hdZonesCount 音区）；升级可解锁 4 层力度木吉他与实录电吉他双箱体"
                                },
                                color = if (hdPackActive) Color(0xFF34D399) else Color(0xFF94A3B8),
                                fontSize = 10.sp,
                                lineHeight = 15.sp
                            )
                        }
                    }

                    if (hdDownloading) {
                        LinearProgressIndicator(
                            progress = { (hdProgressPct / 100f).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth(),
                            color = Color(0xFF10B981),
                            trackColor = Color(0xFF1E293B)
                        )
                        Text(
                            text = "正在下载并校验高清音色包… $hdProgressPct%",
                            color = Color(0xFF93C5FD),
                            fontSize = 10.sp
                        )
                    }

                    if (hdStatusMsg.isNotBlank()) {
                        Text(hdStatusMsg, color = Color(0xFFCBD5E1), fontSize = 10.sp)
                    }

                    if (BuildConfig.ENABLE_DEV_TOOLS) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            SmallPillButton(
                                text = if (hdDownloading) {
                                    "下载中…"
                                } else if (!entitlement.canAccess(ProFeature.HD_SOUND_PACK)) {
                                    stringResource(R.string.profile_hd_unlock_btn)
                                } else if (hdPackActive) {
                                    "🔄 重新拉取高清包"
                                } else {
                                    "⬇ 下载高清音色包"
                                },
                                bg = Color(0x2810B981),
                                fg = Color(0xFF34D399)
                            ) {
                                if (!entitlement.canAccess(ProFeature.HD_SOUND_PACK)) {
                                    onOpenPaywall("hd_sound_pack")
                                    return@SmallPillButton
                                }
                                if (hdDownloading) return@SmallPillButton
                                hdDownloading = true
                                hdProgressPct = 0
                                hdStatusMsg = ""
                                scope.launch {
                                    val res = withContext(Dispatchers.IO) {
                                        audioEngine.syncHdSamplePack(context, hdServerUrl) { pct ->
                                            hdProgressPct = pct
                                        }
                                    }
                                    hdDownloading = false
                                    res.onSuccess { msg ->
                                        hdPackActive = audioEngine.isHdPackActive()
                                        hdZonesCount = audioEngine.readDiagnostics().loadedZones
                                        hdStatusMsg = msg
                                        OpsTelemetryClient.track("profile_action", mapOf("action" to "hd_pack_download_ok"))
                                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                    }.onFailure { err ->
                                        hdStatusMsg = "下载未完成：${err.message ?: "请检查服务地址"}"
                                        OpsTelemetryClient.track("profile_action", mapOf("action" to "hd_pack_download_fail"))
                                    }
                                }
                            }

                            if (hdPackActive) {
                                SmallPillButton(text = "🧹 恢复轻量内置版", bg = Color(0xFF1E293B), fg = Color(0xFFFBBF24)) {
                                    scope.launch {
                                        val res = withContext(Dispatchers.IO) {
                                            audioEngine.clearOtaSamplePackAndRestoreBundled(context)
                                        }
                                        res.onSuccess { msg ->
                                            hdPackActive = audioEngine.isHdPackActive()
                                            hdZonesCount = audioEngine.readDiagnostics().loadedZones
                                            hdStatusMsg = msg
                                            OpsTelemetryClient.track("profile_action", mapOf("action" to "hd_pack_restore_lite"))
                                            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        Text(
                            text = "云端高清包 HTTPS 分发通道筹备中（当前已内置 123 音区 CC0 吉他音色库）",
                            color = Color(0xFF64748B),
                            fontSize = 10.sp
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        Text(
                            text = if (showHdUrlEditor) "收起地址" else "服务地址",
                            color = Color(0xFF64748B),
                            fontSize = 10.sp,
                            modifier = Modifier
                                .clickable { showHdUrlEditor = !showHdUrlEditor }
                                .padding(horizontal = 4.dp, vertical = 4.dp)
                        )
                    }

                    if (showHdUrlEditor) {
                        OutlinedTextField(
                            value = hdServerUrl,
                            onValueChange = { hdServerUrl = it },
                            singleLine = true,
                            label = { Text("工作室音色服务地址 (如 http://192.168.x.x:8765)") },
                            modifier = Modifier.fillMaxWidth()
                        )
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

            // Layer 4A: 会员与权益（Free / Pro）
            ProfileCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = stringResource(
                                if (entitlement.isPro) R.string.profile_card_pro_title else R.string.profile_card_free_title
                            ),
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        val remaining = entitlement.remainingFreeImports()
                        val debugSuffix = if (entitlement.isDebugOverride) {
                            stringResource(R.string.profile_card_debug_suffix)
                        } else {
                            ""
                        }
                        Text(
                            text = if (entitlement.isPro) {
                                stringResource(R.string.profile_card_pro_desc, debugSuffix)
                            } else {
                                stringResource(
                                    R.string.profile_card_free_desc,
                                    remaining,
                                    FREE_MONTHLY_PRIVATE_IMPORT_LIMIT
                                )
                            },
                            color = Color(0xFF94A3B8),
                            fontSize = 11.sp,
                            lineHeight = 16.sp
                        )
                    }
                    Text(
                        text = stringResource(if (entitlement.isPro) R.string.badge_pro else R.string.badge_free),
                        color = if (entitlement.isPro) Color(0xFF042F2E) else Color(0xFFCBD5E1),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (entitlement.isPro) Color(0xFF34D399) else Color(0xFF1E293B))
                            .padding(horizontal = 9.dp, vertical = 4.dp)
                    )
                }

                if (!billingUiState.statusMessage.isNullOrBlank()) {
                    Text(
                        text = billingUiState.statusMessage,
                        color = Color(0xFFFBBF24),
                        fontSize = 11.sp
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SmallPillButton(
                        text = stringResource(
                            if (entitlement.isPro) R.string.profile_view_pro_btn else R.string.profile_upgrade_pro_btn
                        ),
                        bg = Color(0x2810B981),
                        fg = Color(0xFF34D399)
                    ) {
                        onOpenPaywall("profile_card")
                    }
                    SmallPillButton(
                        text = stringResource(
                            if (billingUiState.isBusy) R.string.profile_restoring_btn else R.string.paywall_restore
                        ),
                        bg = Color(0xFF1E293B),
                        fg = Color(0xFF38BDF8)
                    ) {
                        if (!billingUiState.isBusy) {
                            onRestorePurchases()
                        }
                    }
                }

                if (BuildConfig.ENABLE_DEV_TOOLS) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFF0B0F17))
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.profile_debug_toggle),
                            color = Color(0xFF94A3B8),
                            fontSize = 11.sp
                        )
                        Switch(
                            checked = entitlement.isPro,
                            onCheckedChange = { checked -> onDebugProOverride(checked) }
                        )
                    }
                }
            }

            // Layer 4B: 折叠高级设置（默认收起）
            ProfileCard {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF0B0F17))
                        .clickable { moreSettingsExpanded = !moreSettingsExpanded }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "⚙️ 反馈、数据备份与高级设置",
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = if (moreSettingsExpanded) "收起 ▲" else "展开 ▼",
                        color = Color(0xFF38BDF8),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                if (moreSettingsExpanded) {
                    // 每周轻松目标
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("每周轻松小目标", color = Color(0xFFCBD5E1), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        Text("${targetSliderMinutes.roundToInt()} 分钟/周", color = Color(0xFF34D399), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    Slider(
                        value = targetSliderMinutes,
                        onValueChange = { targetSliderMinutes = it },
                        valueRange = 15f..180f,
                        onValueChangeFinished = {
                            val mins = targetSliderMinutes.roundToInt()
                            onLearnerStateChanged(learnerRepo.updateProfile(weeklyTargetMinutes = mins))
                        }
                    )

                    // 温和提醒开关与时段
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("温和练琴提醒", color = Color(0xFFE2E8F0), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            Text(
                                text = if (profile.reminderEnabled) {
                                    "每晚 ${profile.reminderHour}:00 轻声提醒 · 无红点打扰"
                                } else {
                                    "默认关闭，想养成习惯时再打开就好"
                                },
                                color = Color(0xFF94A3B8),
                                fontSize = 11.sp
                            )
                        }
                        Switch(
                            checked = profile.reminderEnabled,
                            onCheckedChange = { next ->
                                if (next && Build.VERSION.SDK_INT >= 33 &&
                                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                                ) {
                                    notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                } else {
                                    val updated = learnerRepo.updateProfile(reminderEnabled = next)
                                    onLearnerStateChanged(updated)
                                    ReviewReminderScheduler.syncSchedule(context, updated)
                                    OpsTelemetryClient.track(
                                        "profile_action",
                                        mapOf("action" to "reminder_toggle", "enabled" to next)
                                    )
                                }
                            }
                        )
                    }

                    if (profile.reminderEnabled) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                            verticalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            listOf(9, 12, 19, 20, 21).forEach { hr ->
                                ChoiceChipPill(label = "${hr}:00", selected = profile.reminderHour == hr) {
                                    val updated = learnerRepo.updateProfile(reminderEnabled = true, reminderHour = hr)
                                    onLearnerStateChanged(updated)
                                    ReviewReminderScheduler.syncSchedule(context, updated)
                                }
                            }
                        }
                    }

                    val cal = learnerState.calibration
                    Text(
                        text = "音频设备参考：往返延迟 ${cal.roundTripLatencyMs}ms · 路由 ${cal.audioRoute} · ${if (cal.isCalibrated) "已校准" else "默认估值"}",
                        color = Color(0xFF64748B),
                        fontSize = 11.sp
                    )

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0x1610B981))
                            .border(1.dp, Color(0x4010B981), RoundedCornerShape(10.dp))
                            .padding(10.dp)
                    ) {
                        Text(
                            text = "🔒 你的所有练习记录、私有曲谱与录音均仅保存在手机本地，绝不上传任何音频。",
                            color = Color(0xFFA7F3D0),
                            fontSize = 12.sp,
                            lineHeight = 18.sp
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("匿名体验改进统计", color = Color(0xFFE2E8F0), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            Text("仅帮助了解页面留存与卡顿点（不含个人身份与音频），可随时关闭", color = Color(0xFF94A3B8), fontSize = 11.sp)
                        }
                        Switch(
                            checked = profile.analyticsOptIn,
                            onCheckedChange = { enabled ->
                                if (!enabled) {
                                    OpsTelemetryClient.track("profile_action", mapOf("action" to "analytics_opt_out"))
                                }
                                OpsTelemetryClient.setAnalyticsOptIn(enabled)
                                val updated = learnerRepo.updateProfile(analyticsOptIn = enabled)
                                onLearnerStateChanged(updated)
                                if (enabled) {
                                    OpsTelemetryClient.track("profile_action", mapOf("action" to "analytics_opt_in"))
                                }
                            }
                        )
                    }

                    // 给开发者留句话
                    Spacer(modifier = Modifier.height(2.dp))
                    Text("💬 给开发者留句话", color = Color(0xFFE2E8F0), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                        verticalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        FEEDBACK_CATEGORIES.forEach { cat ->
                            ChoiceChipPill(label = cat, selected = feedbackCat == cat) {
                                feedbackCat = cat
                            }
                        }
                    }
                    OutlinedTextField(
                        value = feedbackText,
                        onValueChange = { if (it.length <= 400) feedbackText = it },
                        minLines = 2,
                        maxLines = 4,
                        label = { Text("觉得哪里不够顺心，或者想弹什么歌？") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        Text(
                            text = "匿名发送反馈",
                            color = Color(0xFF042F2E),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0xFF10B981))
                                .clickable {
                                    val msg = feedbackText.trim()
                                    if (msg.isEmpty()) {
                                        Toast.makeText(context, "写几个字再发送吧", Toast.LENGTH_SHORT).show()
                                        return@clickable
                                    }
                                    OpsTelemetryClient.submitFeedback(
                                        category = feedbackCat,
                                        message = msg,
                                        contextMap = mapOf("instrument" to profile.instrument, "session_count" to profile.sessionCount)
                                    )
                                    OpsTelemetryClient.track("user_feedback_submitted", mapOf("category" to feedbackCat))
                                    feedbackText = ""
                                    Toast.makeText(context, "已收到你的声音，谢谢你让袋鼠调音更好用", Toast.LENGTH_SHORT).show()
                                }
                                .padding(horizontal = 14.dp, vertical = 8.dp)
                        )
                    }

                    // 数据与欢迎页操作
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SmallPillButton(text = "🎸 重温开屏吉他声与欢迎页", bg = Color(0xFF1E293B), fg = Color(0xFFFBBF24)) {
                            OpsTelemetryClient.track("profile_action", mapOf("action" to "replay_welcome"))
                            onReplayWelcome()
                        }
                        SmallPillButton(text = "📦 导出本地记录 (JSON)", bg = Color(0xFF1E293B), fg = Color(0xFF93C5FD)) {
                            exportLocalBackup()
                        }
                        SmallPillButton(text = stringResource(R.string.profile_privacy_policy_btn), bg = Color(0xFF1E293B), fg = Color(0xFF34D399)) {
                            runCatching {
                                val intent = Intent(
                                    Intent.ACTION_VIEW,
                                    Uri.parse("https://rogerlzp.github.io/guitatuna/privacy-policy.html")
                                )
                                context.startActivity(intent)
                            }
                        }
                        SmallPillButton(text = "🧹 清空本地记录", bg = Color(0x28EF4444), fg = Color(0xFFFCA5A5)) {
                            showResetConfirm = true
                        }
                    }

                    // 折叠的音频引擎诊断 (W1-01 / W1-02 / W0-04)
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
                        Text("🩺 音频引擎诊断", color = Color(0xFF94A3B8), fontSize = 12.sp, fontWeight = FontWeight.Bold)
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

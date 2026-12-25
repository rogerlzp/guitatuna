package com.guitatuna.app.ui.screens

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.guitatuna.app.BuildConfig
import com.guitatuna.app.R
import com.guitatuna.app.core.AudioRouteResolver
import com.guitatuna.app.core.DaishuOfflineBackupManager
import com.guitatuna.app.core.SlidingPcmWindow
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.guitatuna.app.core.GuitarAudioEngine
import com.guitatuna.app.core.OpsTelemetryClient
import com.guitatuna.app.core.SongPlayLevel
import com.guitatuna.app.core.VirtualGuitarTake
import com.guitatuna.app.core.VirtualGuitarTakeStore
import com.guitatuna.app.data.CatalogBundle
import com.guitatuna.app.data.CatalogLocalization
import com.guitatuna.app.data.CatalogRepository
import com.guitatuna.app.data.SongItem
import com.guitatuna.app.learner.AiCompanionInsight
import com.guitatuna.app.learner.AiGuitarCompanionEngine
import com.guitatuna.app.learner.LearnerRepository
import com.guitatuna.app.learner.LearnerState
import com.guitatuna.app.learner.PracticeLaunchConfig
import com.guitatuna.app.learner.PracticeMode
import com.guitatuna.app.learner.ReviewReminderScheduler
import com.guitatuna.app.ui.DaishuLuthierPalette
import com.guitatuna.app.ui.ResponsiveSpec
import com.guitatuna.app.ui.components.MenuDivider
import com.guitatuna.app.ui.components.MenuRowItem
import com.guitatuna.app.ui.components.MenuSectionGroup
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

private val PROFILE_AVATAR_EMOJIS = listOf("🎸", "🎵", "🌿", "🌙", "☕", "🎧", "🐾", "✨")

/**
 * Tab 4 ("Me"): WeChat / Instagram-inspired layout with a spacious top profile hero
 * and clean single-line grouped menu rows pushing into dedicated sub-pages.
 */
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
    isRootTab: Boolean = false,
    songs: List<SongItem> = emptyList(),
    onOpenToolkit: () -> Unit = {},
    onOpenCourse: () -> Unit = {},
    onExecuteCompanionAction: (AiCompanionInsight) -> Unit = {},
    onOpenSubPage: (String) -> Unit = { onOpenToolkit() }
) {
    val context = LocalContext.current
    val profile = learnerState.profile
    var savedTakes by remember { mutableStateOf(VirtualGuitarTakeStore.loadTakes(context)) }
    var showProfileEditDialog by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        OpsTelemetryClient.track("profile_opened")
        savedTakes = VirtualGuitarTakeStore.loadTakes(context)
    }

    if (showProfileEditDialog) {
        ProfileEditDialog(
            initialName = profile.displayName,
            initialEmoji = profile.avatarEmoji,
            onDismiss = { showProfileEditDialog = false },
            onSave = { nextName, nextEmoji ->
                val updated = learnerRepo.updateProfile(
                    displayName = nextName.ifEmpty { context.getString(R.string.profile_default_name) },
                    avatarEmoji = nextEmoji
                )
                onLearnerStateChanged(updated)
                showProfileEditDialog = false
                OpsTelemetryClient.track("profile_action", mapOf("action" to "edit_identity"))
            }
        )
    }

    val privateImports = remember(catalog.songs) { catalog.songs.filter { it.isPrivateImport } }
    val effectiveSongs = remember(songs, catalog.songs) {
        if (songs.isNotEmpty()) songs else catalog.songs
    }
    val rpToday = learnerState.resumePointer
    val resumeTodaySong = rpToday?.let { ptr -> effectiveSongs.firstOrNull { it.id == ptr.songId } }
    val starterId = when (profile.instrument) {
        "ukulele" -> "uku_twinkle"
        else -> "pd_exp_three_chord_campfire"
    }
    val targetTodaySong = resumeTodaySong
        ?: effectiveSongs.firstOrNull { it.id == starterId }
        ?: effectiveSongs.firstOrNull()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DaishuLuthierPalette.EbonyBg)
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
            if (!isRootTab) {
                Text(
                    text = stringResource(R.string.common_back),
                    color = Color(0xFFCBD5E1),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(DaishuLuthierPalette.EbonyCard)
                        .border(1.dp, DaishuLuthierPalette.MapleSeamSubtle, RoundedCornerShape(10.dp))
                        .clickable(onClick = onBack)
                        .padding(horizontal = 12.dp, vertical = 7.dp)
                )
            }

            // Generous top "Me" hero header (larger avatar, clearer identity & 3-column stat bar)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(DaishuLuthierPalette.EbonyCard)
                    .border(1.dp, DaishuLuthierPalette.MapleSeamSubtle, RoundedCornerShape(18.dp))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showProfileEditDialog = true }
                        .padding(horizontal = 20.dp, vertical = 22.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(68.dp)
                            .clip(CircleShape)
                            .background(Color(0x2210B981))
                            .border(2.dp, Color(0xFF10B981), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(profile.avatarEmoji, fontSize = 32.sp)
                    }
                    Spacer(modifier = Modifier.width(16.dp))
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = profile.displayName,
                                color = Color.White,
                                fontSize = 22.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = localizedInstrumentName(profile.instrument),
                                color = Color(0xFF34D399),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color(0x1F10B981))
                                    .padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                        Text(
                            text = stringResource(R.string.profile_offline_subtitle),
                            color = Color(0xFF94A3B8),
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("›", color = Color(0xFF64748B), fontSize = 22.sp)
                }

                MenuDivider(startIndent = 0.dp)

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    HeroStatItem(
                        value = "${learnerState.dailyLogs.size}",
                        label = stringResource(R.string.profile_stat_days),
                        accent = Color(0xFF34D399),
                        modifier = Modifier.weight(1f),
                        onClick = null
                    )
                    HeroStatItem(
                        value = "${savedTakes.size}",
                        label = stringResource(R.string.profile_stat_takes),
                        accent = Color(0xFF38BDF8),
                        modifier = Modifier.weight(1f),
                        onClick = { onOpenSubPage("me_takes") }
                    )
                    HeroStatItem(
                        value = "${privateImports.size}",
                        label = stringResource(R.string.profile_stat_imports),
                        accent = Color(0xFFFBBF24),
                        modifier = Modifier.weight(1f),
                        onClick = { onOpenSubPage("me_imports") }
                    )
                }
            }

            // Group 1: Single-line quick entry to Today's Practice (powered by AiGuitarCompanionEngine)
            val isEnLocale = context.resources.configuration.locales[0].language != "zh"
            val companionInsight = remember(learnerState, effectiveSongs, savedTakes.size, isEnLocale) {
                AiGuitarCompanionEngine.buildInsight(
                    learnerState = learnerState,
                    songs = effectiveSongs,
                    savedTakesCount = savedTakes.size,
                    outputRouteLabel = audioEngine.readDiagnostics().outputRoute,
                    completedCourseDays = 0,
                    preferEnglish = isEnLocale
                )
            }
            MenuSectionGroup {
                MenuRowItem(
                    icon = "🎯",
                    title = stringResource(R.string.profile_today_row_title),
                    trailingText = if (resumeTodaySong != null) CatalogLocalization.songTitle(resumeTodaySong, isEnLocale) else companionInsight.primaryCtaLabel,
                    trailingColor = Color(0xFF34D399)
                ) {
                    if (targetTodaySong != null && resumeTodaySong != null && rpToday != null) {
                        val cfg = PracticeLaunchConfig(
                            entry = "profile_today_resume",
                            initialSectionId = rpToday.sectionId,
                            initialSpeed = rpToday.nextSuggestedBpmRatio,
                            initialTranspose = rpToday.transposeSemitones,
                            initialSimplify = rpToday.simplifyBarre,
                            initialMode = rpToday.lastMode
                        )
                        if (!isRootTab) onBack()
                        onOpenSongWithConfig(targetTodaySong, cfg)
                    } else {
                        if (!isRootTab) onBack()
                        onExecuteCompanionAction(companionInsight)
                    }
                }
            }

            // Group 2: Studio creations & quick practice tools (each row opens its own page)
            MenuSectionGroup {
                MenuRowItem(
                    icon = "🎙️",
                    title = stringResource(R.string.profile_menu_takes),
                    trailingText = "${savedTakes.size}"
                ) { onOpenSubPage("me_takes") }
                MenuDivider()
                MenuRowItem(
                    icon = "📄",
                    title = stringResource(R.string.profile_menu_imports),
                    trailingText = "${privateImports.size}"
                ) { onOpenSubPage("me_imports") }
                MenuDivider()
                MenuRowItem(
                    icon = "⏱️",
                    title = stringResource(R.string.profile_menu_metronome)
                ) { onOpenSubPage("toolkit_metronome") }
                MenuDivider()
                MenuRowItem(
                    icon = "📖",
                    title = stringResource(R.string.profile_menu_chords)
                ) { onOpenSubPage("toolkit_chords") }
            }

            // Group 3: Preferences & Settings
            MenuSectionGroup {
                MenuRowItem(
                    icon = "🎛️",
                    title = stringResource(R.string.profile_menu_prefs),
                    trailingText = localizedInstrumentName(profile.instrument)
                ) { onOpenSubPage("me_prefs") }
                MenuDivider()
                MenuRowItem(
                    icon = "⚙️",
                    title = stringResource(R.string.profile_menu_settings),
                    trailingText = "v${BuildConfig.VERSION_NAME}"
                ) { onOpenSubPage("me_settings") }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

/**
 * Full-screen secondary pages launched from Tab 4's single-line menu rows.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProfileSubPageScreen(
    subPage: String,
    spec: ResponsiveSpec,
    catalog: CatalogBundle,
    learnerState: LearnerState,
    learnerRepo: LearnerRepository,
    audioEngine: GuitarAudioEngine,
    onLearnerStateChanged: (LearnerState) -> Unit,
    onCatalogChanged: (CatalogBundle) -> Unit,
    onOpenSongWithConfig: (SongItem, PracticeLaunchConfig) -> Unit,
    onReplayWelcome: () -> Unit = {},
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val profile = learnerState.profile

    var savedTakes by remember { mutableStateOf(VirtualGuitarTakeStore.loadTakes(context)) }
    var playingTakeId by remember { mutableStateOf<String?>(null) }
    var playTakeJob by remember { mutableStateOf<Job?>(null) }
    var takePendingDelete by remember { mutableStateOf<VirtualGuitarTake?>(null) }

    var showResetConfirm by remember { mutableStateOf(false) }
    var showPrivacyPolicyDialog by remember { mutableStateOf(false) }
    var showSignOffDialog by remember { mutableStateOf(false) }
    var signOffDialogDevMode by remember { mutableStateOf(false) }
    var showAudioQaSuiteDialog by remember { mutableStateOf(false) }
    var analyticsOptInState by remember(profile.analyticsOptIn) { mutableStateOf(profile.analyticsOptIn) }
    var reminderEnabledState by remember(profile.reminderEnabled) { mutableStateOf(profile.reminderEnabled) }
    var reminderHourState by remember(profile.reminderHour) { mutableIntStateOf(profile.reminderHour.coerceIn(8, 21)) }
    var devDiagUnlocked by remember { mutableStateOf(false) }
    var versionTapCount by remember { mutableIntStateOf(0) }
    var diagExpanded by remember { mutableStateOf(false) }

    val notifPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            reminderEnabledState = true
            val updated = learnerRepo.updateProfile(reminderEnabled = true, reminderHour = reminderHourState)
            ReviewReminderScheduler.syncSchedule(context, updated)
            onLearnerStateChanged(updated)
        } else {
            reminderEnabledState = false
            Toast.makeText(context, context.getString(R.string.reminder_perm_denied_toast), Toast.LENGTH_LONG).show()
        }
    }

    val restoreBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val bytes = context.contentResolver.openInputStream(uri)?.use {
                        DaishuOfflineBackupManager.readBoundedBytes(it, DaishuOfflineBackupManager.MAX_ARCHIVE_BYTES, "BACKUP_TOO_LARGE")
                    } ?: throw IllegalArgumentException("Empty backup stream")
                    DaishuOfflineBackupManager.restoreFromBytes(bytes, context.filesDir)
                }
            }
            result.onSuccess { summary ->
                onLearnerStateChanged(learnerRepo.load())
                onCatalogChanged(CatalogRepository.loadCatalog(context))
                savedTakes = VirtualGuitarTakeStore.loadTakes(context)
                Toast.makeText(
                    context,
                    context.getString(
                        R.string.profile_restore_ok_fmt,
                        summary.entryCount,
                        summary.importedSongCount,
                        summary.customTuningCount
                    ),
                    Toast.LENGTH_LONG
                ).show()
            }.onFailure { err ->
                val isEn = context.resources.configuration.locales[0].language != "zh"
                val reason = DaishuOfflineBackupManager.friendlyErrorReason(err, isEn)
                Toast.makeText(
                    context,
                    context.getString(R.string.profile_restore_failed_fmt, reason),
                    Toast.LENGTH_LONG
                ).show()
            }
        }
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

    if (takePendingDelete != null) {
        val targetTake = takePendingDelete!!
        AlertDialog(
            onDismissRequest = { takePendingDelete = null },
            title = { Text(stringResource(R.string.profile_delete_take_title)) },
            text = { Text(stringResource(R.string.profile_delete_take_body_fmt, targetTake.name)) },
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
                    Text(stringResource(R.string.common_delete), color = Color(0xFFF87171))
                }
            },
            dismissButton = {
                TextButton(onClick = { takePendingDelete = null }) {
                    Text(stringResource(R.string.common_keep))
                }
            }
        )
    }

    if (showPrivacyPolicyDialog) {
        PrivacyWebViewDialog(onDismiss = { showPrivacyPolicyDialog = false })
    }

    if (showSignOffDialog) {
        AcousticSignOffCaptureDialog(
            catalog = catalog,
            learnerState = learnerState,
            learnerRepo = learnerRepo,
            audioEngine = audioEngine,
            developerMode = signOffDialogDevMode,
            onLearnerStateChanged = onLearnerStateChanged,
            onDismiss = { showSignOffDialog = false }
        )
    }

    if (showAudioQaSuiteDialog) {
        AudioQaSuiteExportDialog(
            defaultSpeakerOpt = audioEngine.isSpeakerOptimizationEnabled(),
            onDismiss = { showAudioQaSuiteDialog = false }
        )
    }

    if (showResetConfirm) {
        AlertDialog(
            onDismissRequest = { showResetConfirm = false },
            title = { Text(stringResource(R.string.profile_reset_title)) },
            text = { Text(stringResource(R.string.profile_reset_body)) },
            confirmButton = {
                TextButton(onClick = {
                    val fresh = learnerRepo.resetLocalData()
                    OpsTelemetryClient.setAnalyticsOptIn(fresh.profile.analyticsOptIn)
                    ReviewReminderScheduler.syncSchedule(context, fresh)
                    onLearnerStateChanged(fresh)
                    showResetConfirm = false
                    Toast.makeText(context, context.getString(R.string.profile_reset_done_toast), Toast.LENGTH_SHORT).show()
                }) {
                    Text(stringResource(R.string.profile_reset_confirm), color = Color(0xFFF87171))
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetConfirm = false }) {
                    Text(stringResource(R.string.profile_reset_cancel))
                }
            }
        )
    }

    val privateImports = remember(catalog.songs) { catalog.songs.filter { it.isPrivateImport } }
    val diagSnapshot = remember(profile.preferredTimbreMode) { audioEngine.readDiagnostics() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DaishuLuthierPalette.EbonyBg)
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
            when (subPage) {
                "me_takes" -> {
                    ProfileCard {
                        if (savedTakes.isEmpty()) {
                            Text(
                                text = stringResource(R.string.profile_takes_empty),
                                color = Color(0xFF94A3B8),
                                fontSize = 13.sp,
                                lineHeight = 20.sp
                            )
                        } else {
                            savedTakes.forEach { take ->
                                val isPlaying = playingTakeId == take.id
                                val defaultTakeLabel = stringResource(R.string.profile_takes_default_title)
                                val dateLabel = remember(take.createdAtMs, defaultTakeLabel) {
                                    if (take.createdAtMs > 0L) {
                                        SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(take.createdAtMs))
                                    } else defaultTakeLabel
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(DaishuLuthierPalette.EbonyBg)
                                        .border(1.dp, DaishuLuthierPalette.MapleSeamSubtle, RoundedCornerShape(12.dp))
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(take.name, color = Color(0xFFF8FAFC), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                        val durText = (take.durationMs / 1000.0).let { String.format(Locale.US, "%.1fs", it) }
                                        Text(
                                            text = stringResource(R.string.profile_takes_meta_fmt, dateLabel, durText, take.events.size),
                                            color = Color(0xFF94A3B8),
                                            fontSize = 11.sp
                                        )
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        SmallPillButton(
                                            text = stringResource(if (isPlaying) R.string.profile_take_stop else R.string.profile_take_play),
                                            bg = if (isPlaying) Color(0x33F59E0B) else Color(0x2810B981),
                                            fg = if (isPlaying) Color(0xFFFBBF24) else Color(0xFF34D399)
                                        ) { playTake(take) }
                                        SmallPillButton(text = "📤 WAV", bg = DaishuLuthierPalette.EbonyElevated, fg = Color(0xFF93C5FD)) {
                                            VirtualGuitarTakeStore.shareTakeWav(context, take)
                                            OpsTelemetryClient.track("profile_action", mapOf("action" to "share_take_wav"))
                                        }
                                        SmallPillButton(text = "🗑", bg = DaishuLuthierPalette.EbonyElevated, fg = Color(0xFFF87171)) {
                                            takePendingDelete = take
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                "me_imports" -> {
                    ProfileCard {
                        if (privateImports.isEmpty()) {
                            Text(
                                text = stringResource(R.string.profile_imports_empty),
                                color = Color(0xFF94A3B8),
                                fontSize = 13.sp,
                                lineHeight = 20.sp
                            )
                        } else {
                            privateImports.forEach { song ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(DaishuLuthierPalette.EbonyBg)
                                        .border(1.dp, DaishuLuthierPalette.MapleSeamSubtle, RoundedCornerShape(12.dp))
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clickable {
                                                onBack()
                                                onOpenSongWithConfig(song, PracticeLaunchConfig(entry = "profile_private_song"))
                                            }
                                    ) {
                                        Text(song.title, color = Color(0xFFF8FAFC), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                        val artistLabel = song.artist.ifBlank { stringResource(R.string.profile_imports_default_artist) }
                                        Text(
                                            text = stringResource(R.string.profile_imports_meta_fmt, artistLabel, song.arrangedKey, song.bpm),
                                            color = Color(0xFF94A3B8),
                                            fontSize = 11.sp
                                        )
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        SmallPillButton(text = stringResource(R.string.profile_imports_play), bg = Color(0x2810B981), fg = Color(0xFF34D399)) {
                                            onBack()
                                            onOpenSongWithConfig(song, PracticeLaunchConfig(entry = "profile_private_song"))
                                        }
                                        SmallPillButton(text = stringResource(R.string.profile_imports_remove), bg = DaishuLuthierPalette.EbonyElevated, fg = Color(0xFFF87171)) {
                                            if (CatalogRepository.deleteUserImportedSong(context, song.id)) {
                                                onCatalogChanged(CatalogRepository.loadCatalog(context))
                                                Toast.makeText(context, context.getString(R.string.profile_imports_removed_toast), Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                "me_prefs" -> {
                    ProfileCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(stringResource(R.string.profile_pref_instrument), color = Color(0xFFCBD5E1), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                            verticalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            listOf(
                                "guitar" to stringResource(R.string.profile_inst_guitar_opt),
                                "classical" to stringResource(R.string.profile_inst_classical_opt),
                                "ukulele" to stringResource(R.string.profile_inst_ukulele_opt),
                                "bass" to stringResource(R.string.profile_inst_bass_opt)
                            ).forEach { (id, label) ->
                                ChoiceChipPill(label = label, selected = profile.instrument == id) {
                                    val updated = learnerRepo.updateProfile(instrument = id)
                                    onLearnerStateChanged(updated)
                                    OpsTelemetryClient.track("profile_action", mapOf("action" to "instrument", "value" to id))
                                }
                            }
                        }

                        val currentPlayLevel = remember(profile.preferredPlayLevel) {
                            SongPlayLevel.entries.firstOrNull { it.levelIndex == profile.preferredPlayLevel }
                                ?: SongPlayLevel.L4_ORIGINAL_GROOVE
                        }
                        Text(stringResource(R.string.profile_pref_play_level), color = Color(0xFFCBD5E1), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                            verticalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            SongPlayLevel.entries.forEach { lv ->
                                ChoiceChipPill(label = localizedPlayLevelShort(lv), selected = currentPlayLevel == lv) {
                                    val updated = learnerRepo.updateProfile(preferredPlayLevel = lv.levelIndex)
                                    onLearnerStateChanged(updated)
                                    OpsTelemetryClient.track(
                                        "profile_action",
                                        mapOf("action" to "preferred_play_level", "value" to lv.levelIndex)
                                    )
                                }
                            }
                        }
                        Text(text = localizedPlayLevelDesc(currentPlayLevel), color = Color(0xFF94A3B8), fontSize = 11.sp)

                        Text(stringResource(R.string.profile_pref_timbre), color = Color(0xFFCBD5E1), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                            verticalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            listOf(
                                0 to stringResource(R.string.profile_timbre_auto),
                                2 to stringResource(R.string.profile_timbre_steel),
                                1 to stringResource(R.string.profile_timbre_nylon),
                                3 to stringResource(R.string.profile_timbre_clean),
                                4 to stringResource(R.string.profile_timbre_od)
                            ).forEach { (modeVal, label) ->
                                ChoiceChipPill(label = label, selected = profile.preferredTimbreMode == modeVal) {
                                    audioEngine.setGuitarTimbreMode(modeVal)
                                    val updated = learnerRepo.updateProfile(preferredTimbreMode = modeVal)
                                    onLearnerStateChanged(updated)
                                    OpsTelemetryClient.track("profile_action", mapOf("action" to "timbre", "value" to modeVal))
                                }
                            }
                        }

                        Text(stringResource(R.string.profile_pref_handedness), color = Color(0xFFCBD5E1), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ChoiceChipPill(label = stringResource(R.string.profile_hand_right), selected = profile.handedness != "left") {
                                onLearnerStateChanged(learnerRepo.updateProfile(handedness = "right"))
                            }
                            ChoiceChipPill(label = stringResource(R.string.profile_hand_left), selected = profile.handedness == "left") {
                                onLearnerStateChanged(learnerRepo.updateProfile(handedness = "left"))
                            }
                        }

                        Spacer(modifier = Modifier.height(4.dp))
                        Text(stringResource(R.string.profile_theme_label), color = Color(0xFFCBD5E1), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ChoiceChipPill(label = stringResource(R.string.profile_theme_dark), selected = profile.themeMode != "light") {
                                onLearnerStateChanged(learnerRepo.updateProfile(themeMode = "dark"))
                            }
                            ChoiceChipPill(label = stringResource(R.string.profile_theme_light), selected = profile.themeMode == "light") {
                                onLearnerStateChanged(learnerRepo.updateProfile(themeMode = "light"))
                            }
                        }
                    }
                }

                "me_settings" -> {
                    Text(
                        text = stringResource(R.string.profile_local_storage_note),
                        color = Color(0xFF94A3B8),
                        fontSize = 12.sp,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )

                    if (OpsTelemetryClient.isRemoteEndpointConfigured()) {
                        MenuSectionGroup {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                                    Text(
                                        text = stringResource(R.string.profile_telemetry_toggle),
                                        color = Color(0xFFF8FAFC),
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Text(
                                        text = stringResource(R.string.profile_telemetry_desc),
                                        color = Color(0xFF94A3B8),
                                        fontSize = 11.sp
                                    )
                                }
                                Switch(
                                    checked = analyticsOptInState,
                                    onCheckedChange = { enabled ->
                                        analyticsOptInState = enabled
                                        OpsTelemetryClient.setAnalyticsOptIn(enabled)
                                        onLearnerStateChanged(learnerRepo.updateProfile(analyticsOptIn = enabled))
                                    }
                                )
                            }
                        }
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0x1810B981))
                                .border(1.dp, Color(0x4410B981), RoundedCornerShape(12.dp))
                                .padding(horizontal = 14.dp, vertical = 11.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "🛡️ ${stringResource(R.string.profile_privacy_zero_net_badge)}",
                                color = Color(0xFF34D399),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = stringResource(R.string.profile_privacy_zero_net_body),
                                color = Color(0xFF94A3B8),
                                fontSize = 11.sp
                            )
                        }
                    }

                    // Transparent Lifetime Buyout commitment card (zero network / zero subscription trap)
                    val buyoutOffer = remember {
                        com.guitatuna.app.billing.BuyoutOfferCatalog.resolve(Locale.getDefault())
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0x1438BDF8))
                            .border(1.dp, Color(0x4438BDF8), RoundedCornerShape(12.dp))
                            .padding(horizontal = 14.dp, vertical = 11.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "💎 ${stringResource(R.string.profile_buyout_title)}",
                            color = Color(0xFF7DD3FC),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = stringResource(R.string.profile_buyout_body_fmt, buyoutOffer.priceLabel),
                            color = Color(0xFF94A3B8),
                            fontSize = 11.sp
                        )
                    }

                    // Plain-language optional mic calibration for everyday users (JSON / QA WAV moved behind 5-tap dev gate)
                    val currentDeviceTag = remember {
                        "${Build.MANUFACTURER.orEmpty()}:${Build.MODEL.orEmpty()}".trim(':')
                    }
                    MenuSectionGroup {
                        MenuRowItem(
                            icon = "🎙️",
                            title = stringResource(R.string.profile_mic_calib_plain_title),
                            trailingText = if (learnerState.calibration.matchesDevice(currentDeviceTag)) "✓" else null
                        ) {
                            signOffDialogDevMode = false
                            showSignOffDialog = true
                        }
                    }
                    Text(
                        text = stringResource(R.string.profile_mic_calib_plain_sub),
                        color = Color(0xFF94A3B8),
                        fontSize = 11.sp,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )

                    MenuSectionGroup {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(modifier = Modifier.size(24.dp), contentAlignment = Alignment.Center) {
                                    Text("🔔", fontSize = 18.sp)
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = stringResource(R.string.profile_menu_reminders),
                                        color = Color(0xFFF8FAFC),
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                    if (reminderEnabledState) {
                                        Text(
                                            text = stringResource(R.string.profile_reminder_time_fmt, reminderHourState),
                                            color = Color(0xFF34D399),
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(Color(0x1810B981))
                                                .clickable {
                                                    val hours = listOf(19, 20, 21, 9, 12)
                                                    val nextHour = hours[(hours.indexOf(reminderHourState) + 1) % hours.size]
                                                    reminderHourState = nextHour
                                                    val updated = learnerRepo.updateProfile(
                                                        reminderEnabled = true,
                                                        reminderHour = nextHour
                                                    )
                                                    ReviewReminderScheduler.syncSchedule(context, updated)
                                                    onLearnerStateChanged(updated)
                                                }
                                                .padding(horizontal = 7.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                            Switch(
                                checked = reminderEnabledState,
                                onCheckedChange = { enabled ->
                                    if (!enabled) {
                                        reminderEnabledState = false
                                        val updated = learnerRepo.updateProfile(reminderEnabled = false)
                                        ReviewReminderScheduler.syncSchedule(context, updated)
                                        onLearnerStateChanged(updated)
                                    } else {
                                        val needsPerm = Build.VERSION.SDK_INT >= 33 &&
                                            ContextCompat.checkSelfPermission(
                                                context,
                                                Manifest.permission.POST_NOTIFICATIONS
                                            ) != PackageManager.PERMISSION_GRANTED
                                        if (needsPerm) {
                                            notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                        } else {
                                            reminderEnabledState = true
                                            val updated = learnerRepo.updateProfile(
                                                reminderEnabled = true,
                                                reminderHour = reminderHourState
                                            )
                                            ReviewReminderScheduler.syncSchedule(context, updated)
                                            onLearnerStateChanged(updated)
                                        }
                                    }
                                }
                            )
                        }
                        MenuDivider()
                        MenuRowItem(
                            icon = "✨",
                            title = stringResource(R.string.profile_menu_replay_welcome)
                        ) { onReplayWelcome() }
                    }

                    MenuSectionGroup {
                        MenuRowItem(
                            icon = "📄",
                            title = stringResource(R.string.profile_privacy_policy_btn)
                        ) { showPrivacyPolicyDialog = true }
                        MenuDivider()
                        MenuRowItem(
                            icon = "📤",
                            title = stringResource(R.string.profile_menu_export_backup)
                        ) {
                            scope.launch {
                                exportLocalPracticeBackup(context, learnerRepo)
                            }
                        }
                        MenuDivider()
                        MenuRowItem(
                            icon = "📥",
                            title = stringResource(R.string.profile_menu_restore_backup)
                        ) {
                            restoreBackupLauncher.launch(arrayOf("*/*"))
                        }
                        MenuDivider()
                        MenuRowItem(
                            icon = "🗑️",
                            title = stringResource(R.string.profile_clear_history),
                            titleColor = Color(0xFFF87171),
                            showChevron = false
                        ) { showResetConfirm = true }
                    }

                    MenuSectionGroup {
                        MenuRowItem(
                            icon = "ℹ️",
                            title = stringResource(R.string.profile_version_label),
                            trailingText = "v${BuildConfig.VERSION_NAME}",
                            trailingColor = if (devDiagUnlocked) Color(0xFF34D399) else Color(0xFF94A3B8),
                            showChevron = false
                        ) {
                            versionTapCount += 1
                            if (versionTapCount >= 5) {
                                versionTapCount = 0
                                devDiagUnlocked = !devDiagUnlocked
                                diagExpanded = devDiagUnlocked
                                Toast.makeText(
                                    context,
                                    context.getString(
                                        if (devDiagUnlocked) R.string.profile_dev_diag_unlocked else R.string.profile_dev_diag_hidden
                                    ),
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                    }

                    if (devDiagUnlocked) {
                        ProfileCard {
                            var diagRefreshTick by remember { mutableIntStateOf(0) }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(DaishuLuthierPalette.EbonyBg)
                                    .clickable {
                                        diagExpanded = !diagExpanded
                                        if (diagExpanded) diagRefreshTick++
                                    }
                                    .padding(horizontal = 12.dp, vertical = 9.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(stringResource(R.string.profile_dev_diag_heading), color = Color(0xFF94A3B8), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    if (diagExpanded) {
                                        Text(
                                            text = stringResource(R.string.common_refresh),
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
                                    Text(
                                        text = stringResource(if (diagExpanded) R.string.profile_collapse_up else R.string.profile_expand_down),
                                        color = Color(0xFF38BDF8),
                                        fontSize = 11.sp
                                    )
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
                                        .background(DaishuLuthierPalette.EbonyBg)
                                        .border(1.dp, DaishuLuthierPalette.MapleSeamSubtle, RoundedCornerShape(10.dp))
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
                                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                            Text(k, color = Color(0xFF94A3B8), fontSize = 11.sp)
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(v, color = Color(0xFFE2E8F0), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                        }
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            MenuSectionGroup {
                                MenuRowItem(
                                    icon = "📈",
                                    title = stringResource(R.string.profile_signoff_title),
                                    trailingText = "JSON"
                                ) {
                                    signOffDialogDevMode = true
                                    showSignOffDialog = true
                                }
                                MenuDivider()
                                MenuRowItem(
                                    icon = "🧪",
                                    title = stringResource(R.string.profile_qa_suite_title),
                                    trailingText = "ZIP"
                                ) {
                                    showAudioQaSuiteDialog = true
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProfileEditDialog(
    initialName: String,
    initialEmoji: String,
    onDismiss: () -> Unit,
    onSave: (String, String) -> Unit
) {
    var draftName by remember(initialName) { mutableStateOf(initialName) }
    var draftEmoji by remember(initialEmoji) { mutableStateOf(initialEmoji) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.profile_edit_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = draftName,
                    onValueChange = { if (it.length <= 16) draftName = it },
                    singleLine = true,
                    label = { Text(stringResource(R.string.profile_edit_name_label)) },
                    modifier = Modifier.fillMaxWidth()
                )
                Text(stringResource(R.string.profile_edit_avatar_hint), fontSize = 12.sp, color = Color(0xFF94A3B8))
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
                                .background(if (sel) DaishuLuthierPalette.PineTint else DaishuLuthierPalette.EbonyElevated)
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
            TextButton(onClick = { onSave(draftName.trim(), draftEmoji) }) {
                Text(stringResource(R.string.common_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.common_cancel))
            }
        }
    )
}

@Composable
private fun PrivacyWebViewDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val privacyHtml = remember {
        runCatching {
            context.assets.open("privacy_policy.html").bufferedReader(Charsets.UTF_8).use { it.readText() }
        }.getOrNull()
    }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp, vertical = 20.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(DaishuLuthierPalette.EbonyBg)
                .border(1.dp, DaishuLuthierPalette.MapleSeamSubtle, RoundedCornerShape(18.dp))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(DaishuLuthierPalette.EbonyCard)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.profile_privacy_policy_btn),
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.common_close), color = Color(0xFF34D399), fontWeight = FontWeight.Bold)
                }
            }
            var webViewLoadFailed by remember { mutableStateOf(false) }
            if (privacyHtml != null && !webViewLoadFailed) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        runCatching {
                            WebView(ctx).apply {
                                setBackgroundColor(android.graphics.Color.parseColor("#0B0F17"))
                                settings.apply {
                                    javaScriptEnabled = false
                                    allowFileAccess = false
                                    allowContentAccess = false
                                    blockNetworkLoads = true
                                    domStorageEnabled = false
                                    builtInZoomControls = false
                                }
                                webViewClient = object : WebViewClient() {
                                    override fun shouldOverrideUrlLoading(
                                        view: WebView?,
                                        request: WebResourceRequest?
                                    ): Boolean = true
                                }
                                loadDataWithBaseURL(null, privacyHtml, "text/html", "utf-8", null)
                            }
                        }.getOrElse {
                            webViewLoadFailed = true
                            android.view.View(ctx)
                        }
                    }
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp)
                ) {
                    Text(
                        text = stringResource(R.string.profile_privacy_summary_body),
                        color = Color(0xFFE2E8F0),
                        fontSize = 13.sp,
                        lineHeight = 20.sp
                    )
                }
            }
        }
    }
}

private suspend fun exportLocalPracticeBackup(context: Context, @Suppress("UNUSED_PARAMETER") learnerRepo: LearnerRepository) {
    try {
        val archiveBytes = withContext(Dispatchers.IO) {
            DaishuOfflineBackupManager.exportToBytes(
                filesDir = context.filesDir,
                appVersion = BuildConfig.VERSION_NAME
            ).first
        }
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.getDefault()).format(Date())
        val file = File(dir, "daishu_backup_$stamp.daishu")
        withContext(Dispatchers.IO) {
            file.writeBytes(archiveBytes)
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/octet-stream"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, context.getString(R.string.profile_export_subject))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, context.getString(R.string.profile_export_chooser)))
        OpsTelemetryClient.track("profile_action", mapOf("action" to "export_backup"))
    } catch (_: Throwable) {
        Toast.makeText(context, context.getString(R.string.profile_export_failed), Toast.LENGTH_SHORT).show()
    }
}

@Composable
private fun HeroStatItem(
    value: String,
    label: String,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)?
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(vertical = 4.dp)
    ) {
        Text(value, color = accent, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
        Spacer(modifier = Modifier.height(2.dp))
        Text(label, color = Color(0xFF94A3B8), fontSize = 11.sp, maxLines = 1)
    }
}

@Composable
private fun ProfileCard(content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(DaishuLuthierPalette.EbonyCard)
            .border(1.dp, DaishuLuthierPalette.MapleSeamSubtle, RoundedCornerShape(16.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        content()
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
        color = if (selected) DaishuLuthierPalette.EbonyInk else DaishuLuthierPalette.IvoryPrimary,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier
            .clip(RoundedCornerShape(9.dp))
            .background(if (selected) DaishuLuthierPalette.MapleHoney else DaishuLuthierPalette.EbonyElevated)
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 6.dp)
    )
}

@Composable
private fun localizedPlayLevelShort(level: SongPlayLevel): String {
    return when (level) {
        SongPlayLevel.L1_ROOT_PULSE -> stringResource(R.string.play_level_l1_short)
        SongPlayLevel.L2_SIMPLE_OPEN_CHORD -> stringResource(R.string.play_level_l2_short)
        SongPlayLevel.L3_STANDARD_RHYTHM -> stringResource(R.string.play_level_l3_short)
        SongPlayLevel.L4_ORIGINAL_GROOVE -> stringResource(R.string.play_level_l4_short)
    }
}

@Composable
private fun localizedPlayLevelDesc(level: SongPlayLevel): String {
    return when (level) {
        SongPlayLevel.L1_ROOT_PULSE -> stringResource(R.string.play_level_l1_desc)
        SongPlayLevel.L2_SIMPLE_OPEN_CHORD -> stringResource(R.string.play_level_l2_desc)
        SongPlayLevel.L3_STANDARD_RHYTHM -> stringResource(R.string.play_level_l3_desc)
        SongPlayLevel.L4_ORIGINAL_GROOVE -> stringResource(R.string.play_level_l4_desc)
    }
}

@Composable
private fun localizedInstrumentName(instrumentId: String): String {
    return when (instrumentId) {
        "classical" -> stringResource(R.string.inst_nylon_guitar)
        "ukulele" -> stringResource(R.string.inst_ukulele)
        "bass" -> stringResource(R.string.inst_bass)
        else -> stringResource(R.string.inst_steel_guitar)
    }
}

@Composable
private fun AcousticSignOffCaptureDialog(
    catalog: CatalogBundle,
    learnerState: LearnerState,
    learnerRepo: LearnerRepository,
    audioEngine: GuitarAudioEngine,
    developerMode: Boolean = false,
    onLearnerStateChanged: (LearnerState) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val isEn = context.resources.configuration.locales[0].language != "zh"
    val currentDeviceTag = remember {
        "${Build.MANUFACTURER.orEmpty()}:${Build.MODEL.orEmpty()}".trim(':')
    }
    var selectedScenario by remember {
        mutableStateOf(com.guitatuna.app.core.AcousticSignOffScenario.S1_QUIET_NEAR)
    }
    var isCapturing by remember { mutableStateOf(false) }
    var elapsedSec by remember { mutableIntStateOf(0) }
    var capturedFrames by remember { mutableIntStateOf(0) }
    var currentPhaseTarget by remember { mutableStateOf<String?>(null) }
    var liveDetectedChord by remember { mutableStateOf("--") }
    var liveConfidencePct by remember { mutableIntStateOf(0) }
    var liveMatched by remember { mutableStateOf(false) }
    var activeCollector by remember {
        mutableStateOf<com.guitatuna.app.core.AcousticFieldSignOffEngine.SessionCollector?>(null)
    }
    val guidedCandidates = remember { listOf("C", "G", "Am", "F", "Dm", "Em") }
    val chromaLookup = remember(catalog.chords) { CatalogRepository.buildChromaLookup(catalog.chords) }
    val sustainMasker = remember { com.guitatuna.app.core.ScoreInformedSustainMasker() }
    val refBuf = remember { FloatArray(16384) }
    val analysisWindow = remember { SlidingPcmWindow(2048) }
    val analysisFrame = remember { ShortArray(2048) }
    val activeLatencyMsRef = remember { AtomicInteger(80) }
    val guidedChordMidis = remember {
        mapOf(
            "C" to listOf(48, 52, 55, 60),
            "G" to listOf(43, 47, 50, 55),
            "Am" to listOf(45, 52, 57, 60),
            "F" to listOf(41, 48, 53, 57)
        )
    }
    val targetSec = if (selectedScenario == com.guitatuna.app.core.AcousticSignOffScenario.OBOE_30MIN_ZERO_XRUN_SOAK) 1800 else 16
    val captureStartMsRef = remember { java.util.concurrent.atomic.AtomicLong(0L) }
    val lastPulseAtMsRef = remember { java.util.concurrent.atomic.AtomicLong(0L) }
    val cueSuppressUntilMsRef = remember { java.util.concurrent.atomic.AtomicLong(0L) }
    val waitingPulseEchoRef = remember { java.util.concurrent.atomic.AtomicBoolean(false) }
    val prevRmsRef = remember { java.util.concurrent.atomic.AtomicReference(0.0) }
    val prevTargetRef = remember { java.util.concurrent.atomic.AtomicReference<String?>(null) }
    val mainHandler = remember { android.os.Handler(android.os.Looper.getMainLooper()) }

    fun finalizeAndExport() {
        audioEngine.stopMicrophoneStream()
        audioEngine.allNotesOff()
        isCapturing = false
        val col = activeCollector
        activeCollector = null
        val report = if (col != null) {
            val diagEnd = audioEngine.readDiagnostics()
            val raw = col.finalizeReport(xrunEnd = diagEnd.xrunCount)
            val dir = File(context.filesDir, "recordings/acoustic_signoff")
            com.guitatuna.app.core.AcousticFieldSignOffEngine.saveReport(dir, raw)
        } else {
            com.guitatuna.app.core.AcousticFieldSignOffEngine.captureInstantDeviceSnapshot(
                context = context,
                engine = audioEngine,
                scenario = selectedScenario
            )
        }
        val toastText = if (
            selectedScenario != com.guitatuna.app.core.AcousticSignOffScenario.OBOE_30MIN_ZERO_XRUN_SOAK &&
            report.sampleFrameCount > 0
        ) {
            val fallbackRt = learnerState.calibration.effectiveRoundTripLatencyForDevice(currentDeviceTag, 80)
            val rtMs = if (report.measuredRoundTripLatencyMs in 18..420) report.measuredRoundTripLatencyMs else fallbackRt
            val inLat = (rtMs * 0.55).roundToInt()
            val outLat = (rtMs - inLat).coerceAtLeast(10)
            val route = AudioRouteResolver.canonicalRouteKey(audioEngine.readDiagnostics().outputRoute)
                .let { if (it == "unknown") "speaker" else it }
            val updated = learnerRepo.saveAcousticCalibration(
                inputLatencyMs = inLat,
                outputLatencyMs = outLat,
                audioRoute = route,
                noiseFloorDbfs = report.noiseFloorDbfs,
                recommendedRmsGate = report.recommendedRmsGate,
                calibratedDeviceModel = currentDeviceTag
            )
            com.guitatuna.app.core.ChordDetectorEngine.setAdaptiveRmsGate(report.recommendedRmsGate)
            onLearnerStateChanged(updated)
            val insufficientGuitar = report.failureReasons.any { it.startsWith("INSUFFICIENT_GUITAR_SIGNAL") }
            if (insufficientGuitar) {
                context.getString(R.string.profile_signoff_insufficient_signal_toast_fmt, report.validGuitarSignalFrames)
            } else {
                context.getString(R.string.profile_signoff_saved_profile_toast_fmt, report.recommendedRmsGate, updated.calibration.roundTripLatencyMs)
            }
        } else {
            context.getString(R.string.profile_signoff_saved_toast)
        }
        Toast.makeText(context, toastText, Toast.LENGTH_SHORT).show()
        if (developerMode) {
            com.guitatuna.app.core.AcousticFieldSignOffEngine.shareReport(context, report, toastText)
        }
        onDismiss()
    }

    fun beginCapture() {
        val scenario = selectedScenario
        val isSoak = scenario == com.guitatuna.app.core.AcousticSignOffScenario.OBOE_30MIN_ZERO_XRUN_SOAK
        val isS3 = scenario == com.guitatuna.app.core.AcousticSignOffScenario.S3_SPEAKER_PLAYBACK_DOUBLE_TALK
        val calibratedLatMs = learnerState.calibration.effectiveRoundTripLatencyForDevice(currentDeviceTag, 80)
        val col = com.guitatuna.app.core.AcousticFieldSignOffEngine.startDeviceSession(scenario, audioEngine)
        activeCollector = col
        sustainMasker.reset()
        analysisWindow.reset()
        activeLatencyMsRef.set(calibratedLatMs)
        captureStartMsRef.set(System.currentTimeMillis())
        lastPulseAtMsRef.set(0L)
        cueSuppressUntilMsRef.set(0L)
        waitingPulseEchoRef.set(false)
        prevRmsRef.set(0.0)
        prevTargetRef.set(null)
        elapsedSec = 0
        capturedFrames = 0
        currentPhaseTarget = null
        liveDetectedChord = "--"
        liveConfidencePct = 0
        liveMatched = false
        isCapturing = true
        val ok = audioEngine.startMicrophoneStream(
            sr = 22050,
            enableAec = false,
            onError = {
                isCapturing = false
            }
        ) { pcm, len ->
            val rms = com.guitatuna.app.core.AcousticFieldSignOffEngine.computeRms(pcm, len)
            if (isSoak) {
                col.recordFrame(rms = rms, confidence = if (rms > 0.015) 0.72 else 0.0, echoRejectedFrame = false)
                mainHandler.post { capturedFrames += 1 }
                return@startMicrophoneStream
            }
            val nowMs = System.currentTimeMillis()
            val elapsedMs = nowMs - captureStartMsRef.get()
            val prevRms = prevRmsRef.getAndSet(rms)
            if (waitingPulseEchoRef.get() && com.guitatuna.app.core.ChordDetectorEngine.isTransientOnset(pcm, len, prevRms)) {
                val dt = (nowMs - lastPulseAtMsRef.get()).toInt()
                if (dt in 18..420 && waitingPulseEchoRef.compareAndSet(true, false)) {
                    col.recordLatencySample(dt)
                    activeLatencyMsRef.set(col.currentMedianLatencyMs(calibratedLatMs))
                }
            }
            val winLen = analysisWindow.pushAndCopy(pcm, len, analysisFrame)
            val targetChord = com.guitatuna.app.core.AcousticFieldSignOffEngine.guidedTargetForElapsedMs(elapsedMs)
            if (targetChord == null) {
                if (nowMs >= lastPulseAtMsRef.get() + 320L) {
                    col.recordAmbientFrame(rms)
                }
                mainHandler.post {
                    capturedFrames += 1
                    currentPhaseTarget = null
                }
                return@startMicrophoneStream
            }
            if (nowMs < cueSuppressUntilMsRef.get()) {
                return@startMicrophoneStream
            }
            if (winLen < 2048) {
                return@startMicrophoneStream
            }
            val activeLatMs = activeLatencyMsRef.get()
            val prevChord = prevTargetRef.getAndSet(targetChord)
            val prevMidis = prevChord?.let { guidedChordMidis[it]?.toIntArray() } ?: IntArray(0)
            val curMidis = guidedChordMidis[targetChord]?.toIntArray() ?: IntArray(0)
            val refLen = if (isS3) audioEngine.readRecentReferencePcm(refBuf, refBuf.size) else 0
            val aecSuppDb: Double? = if (isS3 && refLen >= 256) {
                val cancelRes = com.guitatuna.app.core.SpeakerReferenceCanceller.cancel(
                    analysisFrame, winLen, 22050, refBuf, refLen, audioEngine.referenceSampleRateHz(), activeLatMs
                )
                if (cancelRes.refRms >= 0.006 && cancelRes.micRms >= 0.008) cancelRes.suppressionDb else null
            } else {
                null
            }
            val verified = if (isS3 && refLen >= 256) {
                com.guitatuna.app.core.ChordDetectorEngine.verifyTargetChordWithReferenceAndSustainMask(
                    analysisFrame, winLen, 22050, refBuf, refLen, audioEngine.referenceSampleRateHz(),
                    guidedCandidates, chromaLookup, targetChord, 0, activeLatMs, prevRms,
                    isEn, sustainMasker, prevMidis, curMidis, nowMs
                )
            } else {
                com.guitatuna.app.core.ChordDetectorEngine.verifyTargetChordWithSustainMask(
                    analysisFrame, winLen, 22050, guidedCandidates, chromaLookup,
                    targetChord, 0, activeLatMs, prevRms,
                    isEn, sustainMasker, prevMidis, curMidis, nowMs
                )
            }
            val matched = verified.targetMatched && verified.confidence >= 0.58
            col.recordGuidedChordFrame(
                targetChord = targetChord,
                detectedChord = verified.detectedChord,
                matched = matched,
                confidence = verified.confidence,
                rms = verified.rms,
                echoRejectedFrame = verified.echoRejected,
                aecSuppressionDb = aecSuppDb
            )
            val detText = when {
                verified.echoRejected -> "ECHO"
                verified.detectedChord.isBlank() -> "--"
                else -> verified.detectedChord
            }
            val confPct = (verified.confidence * 100.0).roundToInt().coerceIn(0, 100)
            mainHandler.post {
                capturedFrames += 1
                currentPhaseTarget = targetChord
                liveDetectedChord = detText
                liveConfidencePct = confPct
                liveMatched = matched
            }
        }
        if (!ok && !isSoak) {
            isCapturing = false
        }
    }

    val permLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) beginCapture()
    }

    LaunchedEffect(isCapturing, selectedScenario) {
        if (!isCapturing) return@LaunchedEffect
        val isSoak = selectedScenario == com.guitatuna.app.core.AcousticSignOffScenario.OBOE_30MIN_ZERO_XRUN_SOAK
        val isS3 = selectedScenario == com.guitatuna.app.core.AcousticSignOffScenario.S3_SPEAKER_PLAYBACK_DOUBLE_TALK
        if (isSoak) {
            while (isCapturing && elapsedSec < targetSec) {
                delay(1000L)
                elapsedSec += 1
            }
            if (isCapturing && elapsedSec >= targetSec) finalizeAndExport()
            return@LaunchedEffect
        }
        val diagRoute = audioEngine.readDiagnostics().outputRoute
        val routeIsSpeaker = AudioRouteResolver.isSpeakerRouteLabel(
            diagRoute,
            treatUnconfirmedAsSpeaker = !hasExternalAudioOutputConnected(context)
        )
        var lastCueChord: String? = null
        var nextPulseIdx = 0
        var nextBackingMs = 2000L
        var backingStep = 0
        while (isCapturing) {
            val elapsedMs = System.currentTimeMillis() - captureStartMsRef.get()
            elapsedSec = (elapsedMs / 1000L).toInt().coerceAtMost(targetSec)
            if (elapsedMs >= targetSec * 1000L) {
                finalizeAndExport()
                break
            }
            if (routeIsSpeaker) {
                if (nextPulseIdx == 0 && elapsedMs >= 350L) {
                    nextPulseIdx = 1
                    lastPulseAtMsRef.set(System.currentTimeMillis())
                    waitingPulseEchoRef.set(true)
                    audioEngine.playDrumHit("accent")
                } else if (nextPulseIdx == 1 && elapsedMs >= 1250L) {
                    nextPulseIdx = 2
                    lastPulseAtMsRef.set(System.currentTimeMillis())
                    waitingPulseEchoRef.set(true)
                    audioEngine.playDrumHit("accent")
                }
            }
            val tgt = com.guitatuna.app.core.AcousticFieldSignOffEngine.guidedTargetForElapsedMs(elapsedMs)
            if (tgt != null) {
                if (isS3) {
                    if (elapsedMs >= nextBackingMs) {
                        audioEngine.playDrumHit(if (backingStep % 2 == 0) "kick" else "click")
                        guidedChordMidis[tgt]?.let { midis ->
                            audioEngine.strumMidiNotes(midis, gain = 0.24)
                        }
                        backingStep += 1
                        nextBackingMs += 700L
                    }
                } else if (tgt != lastCueChord) {
                    lastCueChord = tgt
                    currentPhaseTarget = tgt
                    cueSuppressUntilMsRef.set(System.currentTimeMillis() + 80L)
                    triggerSignOffHapticTick(context)
                }
            }
            delay(80L)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            if (isCapturing) {
                audioEngine.stopMicrophoneStream()
                audioEngine.allNotesOff()
            }
        }
    }

    AlertDialog(
        onDismissRequest = {
            if (isCapturing) {
                audioEngine.stopMicrophoneStream()
                audioEngine.allNotesOff()
            }
            onDismiss()
        },
        title = {
            Text(
                stringResource(
                    if (developerMode) R.string.profile_signoff_dialog_title
                    else R.string.profile_mic_calib_plain_title
                )
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (developerMode) {
                    com.guitatuna.app.core.AcousticSignOffScenario.entries.forEach { sc ->
                        val active = sc == selectedScenario
                        Text(
                            text = if (isEn) sc.labelEn else sc.labelZh,
                            color = if (active) DaishuLuthierPalette.EbonyInk else DaishuLuthierPalette.NickelSilver,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (active) DaishuLuthierPalette.PineBright else DaishuLuthierPalette.EbonyElevated)
                                .clickable(enabled = !isCapturing) { selectedScenario = sc }
                                .padding(horizontal = 10.dp, vertical = 7.dp)
                        )
                    }
                } else {
                    Text(
                        text = stringResource(R.string.profile_mic_calib_plain_sub),
                        color = Color(0xFFCBD5E1),
                        fontSize = 12.sp
                    )
                }
                if (isCapturing) {
                    val xrunDelta = ((audioEngine.readDiagnostics().xrunCount - (activeCollector?.xrunStart ?: 0L))).coerceAtLeast(0L)
                    if (selectedScenario != com.guitatuna.app.core.AcousticSignOffScenario.OBOE_30MIN_ZERO_XRUN_SOAK) {
                        val promptText = currentPhaseTarget?.let {
                            stringResource(R.string.profile_signoff_phase_chord_fmt, it)
                        } ?: stringResource(R.string.profile_signoff_phase_ambient)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(DaishuLuthierPalette.EbonyBg)
                                .border(1.dp, if (liveMatched) Color(0xFF10B981) else Color(0xFF334155), RoundedCornerShape(8.dp))
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(
                                text = promptText,
                                color = Color(0xFFF8FAFC),
                                fontSize = 15.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                com.guitatuna.app.core.AcousticFieldSignOffEngine.GUIDED_CHORD_SEQUENCE.forEach { ch ->
                                    val active = ch == currentPhaseTarget
                                    Text(
                                        text = ch,
                                        color = if (active) DaishuLuthierPalette.EbonyInk else DaishuLuthierPalette.NickelMuted,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(if (active) DaishuLuthierPalette.PineBright else DaishuLuthierPalette.EbonyElevated)
                                            .padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                            }
                            if (currentPhaseTarget != null) {
                                Text(
                                    text = stringResource(R.string.profile_signoff_live_match_fmt, liveDetectedChord, liveConfidencePct),
                                    color = if (liveMatched) Color(0xFF34D399) else Color(0xFF93C5FD),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            if (selectedScenario == com.guitatuna.app.core.AcousticSignOffScenario.S3_SPEAKER_PLAYBACK_DOUBLE_TALK) {
                                Text(
                                    text = stringResource(R.string.profile_signoff_phase_s3_hint),
                                    color = Color(0xFFFDE68A),
                                    fontSize = 10.sp
                                )
                            }
                        }
                    }
                    Text(
                        text = stringResource(R.string.profile_signoff_progress_fmt, elapsedSec, targetSec, capturedFrames, xrunDelta),
                        color = Color(0xFFFDE68A),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (isCapturing) {
                    finalizeAndExport()
                } else {
                    val hasPerm = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                    if (hasPerm) beginCapture() else permLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }
            }) {
                Text(stringResource(if (isCapturing) R.string.profile_signoff_stop_save_btn else R.string.profile_signoff_start_btn))
            }
        },
        dismissButton = {
            TextButton(onClick = {
                if (isCapturing) {
                    audioEngine.stopMicrophoneStream()
                    audioEngine.allNotesOff()
                }
                onDismiss()
            }) {
                Text(stringResource(R.string.common_close))
            }
        }
    )
}

@Composable
private fun AudioQaSuiteExportDialog(
    defaultSpeakerOpt: Boolean,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var speakerOpt by remember { mutableStateOf(defaultSpeakerOpt) }
    var isExporting by remember { mutableStateOf(false) }
    var progressDone by remember { mutableIntStateOf(0) }
    var progressTotal by remember { mutableIntStateOf(76) }
    var currentClip by remember { mutableStateOf("") }
    var exportResult by remember { mutableStateOf<com.guitatuna.app.core.QaSuiteExportResult?>(null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = { if (!isExporting) onDismiss() },
        title = { Text(stringResource(R.string.profile_qa_suite_dialog_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.profile_qa_suite_sub),
                    color = Color(0xFFCBD5E1),
                    fontSize = 12.sp
                )
                if (!isExporting && exportResult == null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { speakerOpt = !speakerOpt }
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.profile_qa_suite_speaker_opt),
                            color = Color(0xFFE2E8F0),
                            fontSize = 12.sp,
                            modifier = Modifier.weight(1f)
                        )
                        androidx.compose.material3.Switch(
                            checked = speakerOpt,
                            onCheckedChange = { speakerOpt = it }
                        )
                    }
                }
                if (isExporting) {
                    androidx.compose.material3.LinearProgressIndicator(
                        progress = { (progressDone.toFloat() / progressTotal.coerceAtLeast(1)).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        text = stringResource(R.string.profile_qa_suite_running_fmt, progressDone, progressTotal, currentClip),
                        color = Color(0xFF34D399),
                        fontSize = 12.sp
                    )
                }
                exportResult?.let { res ->
                    Text(
                        text = stringResource(
                            R.string.profile_qa_suite_done_fmt,
                            res.totalItems,
                            res.backend,
                            res.renderMs,
                            (res.zipBytes / 1024L).coerceAtLeast(1L),
                            res.maxPeakDbfs,
                            res.clippedItems,
                            res.zipFile.absolutePath
                        ),
                        color = Color(0xFF34D399),
                        fontSize = 11.sp
                    )
                }
                errorMsg?.let {
                    Text(text = it, color = Color(0xFFF87171), fontSize = 12.sp)
                }
            }
        },
        confirmButton = {
            val res = exportResult
            if (res != null) {
                TextButton(onClick = {
                    runCatching {
                        com.guitatuna.app.core.AudioQaSuiteExporter.shareZip(context, res.zipFile)
                    }.onFailure {
                        Toast.makeText(context, context.getString(R.string.profile_qa_suite_failed), Toast.LENGTH_SHORT).show()
                    }
                }) {
                    Text(stringResource(R.string.profile_qa_suite_share_btn))
                }
            } else {
                TextButton(
                    enabled = !isExporting,
                    onClick = {
                        isExporting = true
                        errorMsg = null
                        progressDone = 0
                        scope.launch {
                            val result = runCatching {
                                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                                    com.guitatuna.app.core.AudioQaSuiteExporter.exportSuiteZip(
                                        context = context,
                                        speakerOptimization = speakerOpt
                                    ) { done, total, id ->
                                        scope.launch {
                                            progressDone = done
                                            progressTotal = total
                                            currentClip = id
                                        }
                                    }
                                }
                            }
                            isExporting = false
                            result.onSuccess { exportResult = it }
                                .onFailure { errorMsg = context.getString(R.string.profile_qa_suite_failed) }
                        }
                    }
                ) {
                    Text(stringResource(R.string.profile_qa_suite_start_btn))
                }
            }
        },
        dismissButton = {
            TextButton(enabled = !isExporting, onClick = onDismiss) {
                Text(stringResource(R.string.common_close))
            }
        }
    )
}

private fun hasExternalAudioOutputConnected(context: Context): Boolean {
    return try {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return false
        am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            .any { AudioRouteResolver.isExternalOutputType(it.type) }
    } catch (_: Throwable) {
        false
    }
}

private fun triggerSignOffHapticTick(context: Context) {
    try {
        val vib: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            vm?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
        if (vib == null || !vib.hasVibrator()) return
        when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> {
                vib.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK))
            }
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.O -> {
                vib.vibrate(VibrationEffect.createOneShot(20L, 64))
            }
            else -> {
                @Suppress("DEPRECATION")
                vib.vibrate(20L)
            }
        }
    } catch (_: Throwable) {
    }
}

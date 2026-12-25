package com.indiematrix.swipepurge

import android.Manifest
import android.app.Activity
import android.app.RecoverableSecurityException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.annotation.OptIn
import androidx.core.content.ContextCompat
import androidx.media3.common.util.UnstableApi
import com.indiematrix.swipepurge.data.MediaIndexRepository
import com.indiematrix.swipepurge.engine.ExactDuplicateDetector
import com.indiematrix.swipepurge.engine.ImageAnalyzer
import com.indiematrix.swipepurge.engine.MediaStoreScanner
import com.indiematrix.swipepurge.engine.OnDeviceVisionKit
import com.indiematrix.swipepurge.engine.PreferenceLearner
import com.indiematrix.swipepurge.engine.PreferenceRecommendation
import com.indiematrix.swipepurge.engine.ScreenshotShieldClassifier
import com.indiematrix.swipepurge.engine.SourceFolderClassifier
import com.indiematrix.swipepurge.engine.VideoCompressResult
import com.indiematrix.swipepurge.engine.VideoIntelligenceEngine
import com.indiematrix.swipepurge.model.FilterMode
import com.indiematrix.swipepurge.model.GalleryAccessLevel
import com.indiematrix.swipepurge.model.MediaType
import com.indiematrix.swipepurge.model.PhotoItem
import com.indiematrix.swipepurge.model.PhotoStatus
import com.indiematrix.swipepurge.model.PurgeBattleReport
import com.indiematrix.swipepurge.model.PurgeMode
import com.indiematrix.swipepurge.model.StorageFormatter
import com.indiematrix.swipepurge.model.SwipeActionType
import com.indiematrix.swipepurge.model.SwipeHistoryRecord
import com.indiematrix.swipepurge.purge.LegacyPurgeSession
import com.indiematrix.swipepurge.purge.PurgeStep
import com.indiematrix.swipepurge.reminder.DeepIndexScheduler
import com.indiematrix.swipepurge.reminder.OnThisDayReminderWorker
import com.indiematrix.swipepurge.reminder.ReminderScheduler
import com.indiematrix.swipepurge.ui.components.AboutAndSupportDialog
import com.indiematrix.swipepurge.ui.components.BurstCompareWorkspace
import com.indiematrix.swipepurge.ui.components.CalibrationLabDialog
import com.indiematrix.swipepurge.ui.components.ExactDuplicateWorkspace
import com.indiematrix.swipepurge.ui.components.HeroCategoryChip
import com.indiematrix.swipepurge.ui.components.HeroSavingsCard
import com.indiematrix.swipepurge.ui.components.HeroSavingsEstimate
import com.indiematrix.swipepurge.ui.components.OfflineSearchDialog
import com.indiematrix.swipepurge.ui.components.OnboardingScreen
import com.indiematrix.swipepurge.ui.components.PhotoInspectDialog
import com.indiematrix.swipepurge.ui.components.PurgeBattleReportDialog
import com.indiematrix.swipepurge.ui.components.ReminderSettingsDialog
import com.indiematrix.swipepurge.ui.components.SwipeCardDeck
import com.indiematrix.swipepurge.ui.components.TrashBinScreen
import com.indiematrix.swipepurge.ui.components.VideoCompressDialog
import com.indiematrix.swipepurge.ui.theme.NeonPalette
import com.indiematrix.swipepurge.ui.theme.SwipePurgeTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {
    private val sessionVm: SwipePurgeSessionViewModel by viewModels()
    private val openTargetSignal = mutableLongStateOf(0L)
    private val openTargetKind = mutableStateOf(OnThisDayReminderWorker.TARGET_ON_THIS_DAY)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleReminderIntent(intent)
        enableEdgeToEdge()
        setContent {
            SwipePurgeTheme {
                SwipePurgeRootApp(
                    sessionVm = sessionVm,
                    openTargetSignal = openTargetSignal.longValue,
                    openTargetKind = openTargetKind.value
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleReminderIntent(intent)
    }

    private fun handleReminderIntent(intent: Intent?) {
        if (intent == null) return
        val explicitTarget = intent.getStringExtra(OnThisDayReminderWorker.EXTRA_OPEN_TARGET)
        when {
            explicitTarget != null -> {
                openTargetKind.value = explicitTarget
                openTargetSignal.longValue = System.nanoTime()
            }
            intent.getBooleanExtra(OnThisDayReminderWorker.EXTRA_OPEN_ON_THIS_DAY, false) -> {
                openTargetKind.value = OnThisDayReminderWorker.TARGET_ON_THIS_DAY
                openTargetSignal.longValue = System.nanoTime()
            }
        }
    }
}

private const val PREFS_NAME = "swipe_purge_native_prefs"
private const val KEY_ONBOARDING_DONE = "onboarding_done"
private const val KEY_CUMULATIVE_FREED = "cumulative_freed_bytes"
private const val KEY_REMINDER_ENABLED = "on_this_day_reminder_enabled"
private const val KEY_REMINDER_HOUR = "on_this_day_reminder_hour"
private const val KEY_REMINDER_MINUTE = "on_this_day_reminder_minute"

private fun hasNotificationPermission(context: Context): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    } else {
        true
    }
}

private fun getGalleryAccessLevel(context: Context): GalleryAccessLevel {
    return when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> {
            val imgOk = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.READ_MEDIA_IMAGES
            ) == PackageManager.PERMISSION_GRANTED
            val vidOk = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.READ_MEDIA_VIDEO
            ) == PackageManager.PERMISSION_GRANTED
            val partialOk = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
            ) == PackageManager.PERMISSION_GRANTED
            when {
                imgOk && vidOk -> GalleryAccessLevel.FULL
                imgOk || vidOk || partialOk -> GalleryAccessLevel.PARTIAL
                else -> GalleryAccessLevel.NONE
            }
        }
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> {
            val imgOk = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.READ_MEDIA_IMAGES
            ) == PackageManager.PERMISSION_GRANTED
            val vidOk = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.READ_MEDIA_VIDEO
            ) == PackageManager.PERMISSION_GRANTED
            when {
                imgOk && vidOk -> GalleryAccessLevel.FULL
                imgOk || vidOk -> GalleryAccessLevel.PARTIAL
                else -> GalleryAccessLevel.NONE
            }
        }
        else -> {
            val legacyOk = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.READ_EXTERNAL_STORAGE
            ) == PackageManager.PERMISSION_GRANTED
            if (legacyOk) GalleryAccessLevel.FULL else GalleryAccessLevel.NONE
        }
    }
}

private fun hasGalleryReadPermission(context: Context): Boolean {
    return getGalleryAccessLevel(context) != GalleryAccessLevel.NONE
}

private fun requiredGalleryPermissions(): Array<String> {
    return when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> {
            arrayOf(
                Manifest.permission.READ_MEDIA_IMAGES,
                Manifest.permission.READ_MEDIA_VIDEO,
                Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
            )
        }
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> {
            arrayOf(
                Manifest.permission.READ_MEDIA_IMAGES,
                Manifest.permission.READ_MEDIA_VIDEO
            )
        }
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> {
            arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
        else -> {
            arrayOf(
                Manifest.permission.READ_EXTERNAL_STORAGE,
                Manifest.permission.WRITE_EXTERNAL_STORAGE
            )
        }
    }
}

private data class DerivedGalleryStats(
    val trashedPhotos: List<PhotoItem>,
    val pendingTrashBytes: Long,
    val prefSignature: Triple<Int, Int, Int>,
    val filterCounts: Map<FilterMode, Int>,
    val heroEstimate: HeroSavingsEstimate
)

@OptIn(UnstableApi::class)
@Composable
fun SwipePurgeRootApp(
    sessionVm: SwipePurgeSessionViewModel,
    openTargetSignal: Long = 0L,
    openTargetKind: String = OnThisDayReminderWorker.TARGET_ON_THIS_DAY
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val prefs = remember { context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) }
    val indexRepo = remember { MediaIndexRepository(context.applicationContext) }
    val supportsSafeTrash = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R

    var showOnboarding by remember {
        mutableStateOf(!prefs.getBoolean(KEY_ONBOARDING_DONE, false))
    }
    var accessLevel by remember {
        mutableStateOf(getGalleryAccessLevel(context))
    }
    var cumulativeFreedBytes by remember {
        mutableLongStateOf(prefs.getLong(KEY_CUMULATIVE_FREED, 0L))
    }

    var deviceStorage by remember { mutableStateOf(MediaStoreScanner.queryDeviceStorage()) }
    var isSandboxMode by remember { mutableStateOf(false) }
    var isScanning by remember { mutableStateOf(false) }
    var isDupDetecting by remember { mutableStateOf(false) }
    var isIndexingInBackground by remember { mutableStateOf(false) }
    var heroDismissed by remember { mutableStateOf(false) }
    var userPickedFilter by remember { mutableStateOf(false) }
    var scanProgress by remember { mutableFloatStateOf(0f) }
    var indexProgress by remember { mutableFloatStateOf(0f) }
    var indexStatusText by remember { mutableStateOf("") }
    var scanStatusText by remember { mutableStateOf("准备扫描相册与视频...") }
    var bannerHint by remember { mutableStateOf<String?>(null) }
    var activeScanJob by remember { mutableStateOf<Job?>(null) }
    var legacyPurgeJob by remember { mutableStateOf<Job?>(null) }

    var photos by sessionVm.photosState
    val latestPhotos by rememberUpdatedState(photos)
    val historyStack = sessionVm.historyStack

    var activeFilter by remember { mutableStateOf(FilterMode.LARGE_VIDEO) }
    var selectedYearMonth by remember { mutableStateOf<String?>(null) } // null = 全部月份
    var selectedSourceFolder by remember { mutableStateOf<String?>(null) }
    var filterOnThisDayOnly by remember { mutableStateOf(false) }
    var showTrashScreen by remember { mutableStateOf(false) }
    var purgeMode by remember { mutableStateOf(PurgeMode.SAFE_TRASH_30D) }
    var lastLaunchedPurgeMode by remember { mutableStateOf(PurgeMode.SAFE_TRASH_30D) }

    var programmaticSwipe by remember { mutableStateOf<Pair<Long, SwipeActionType>?>(null) }
    var swipeSnapBackSignal by remember { mutableLongStateOf(0L) }
    var pendingProtectedSwipeDelete by remember { mutableStateOf<PhotoItem?>(null) }
    var inspectedPhoto by remember { mutableStateOf<PhotoItem?>(null) }
    var compressTargetVideo by remember { mutableStateOf<PhotoItem?>(null) }
    var showAboutDialog by remember { mutableStateOf(false) }
    var showCalibrationLab by remember { mutableStateOf(false) }
    var showSearchDialog by remember { mutableStateOf(false) }
    var searchAnchorPhoto by remember { mutableStateOf<PhotoItem?>(null) }
    var searchPrefCandidates by remember { mutableStateOf<List<PhotoItem>?>(null) }
    var pendingOrdinaryScreenshots by remember { mutableStateOf<List<PhotoItem>?>(null) }
    var expandedArchiveLoaded by remember { mutableStateOf(false) }
    var dismissedPrefIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var battleReport by sessionVm.battleReportState
    var showReminderDialog by remember { mutableStateOf(false) }
    var reminderEnabled by remember {
        mutableStateOf(prefs.getBoolean(KEY_REMINDER_ENABLED, false))
    }
    var reminderHour by remember {
        mutableIntStateOf(prefs.getInt(KEY_REMINDER_HOUR, 20))
    }
    var reminderMinute by remember {
        mutableIntStateOf(prefs.getInt(KEY_REMINDER_MINUTE, 30))
    }
    var sessionSwipeCount by remember { mutableIntStateOf(0) }
    var undoPillText by remember { mutableStateOf<String?>(null) }
    var undoPillSignal by remember { mutableLongStateOf(0L) }
    var pendingNotificationAction by remember { mutableStateOf<(() -> Unit)?>(null) }

    androidx.compose.runtime.LaunchedEffect(undoPillSignal) {
        if (undoPillSignal > 0L) {
            kotlinx.coroutines.delay(2200L)
            undoPillText = null
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        val action = pendingNotificationAction
        pendingNotificationAction = null
        if (granted) {
            action?.invoke()
        } else {
            bannerHint = "⚠️ 未授予通知权限，无法弹出「历史上的今天」每日本地提醒"
        }
    }

    androidx.compose.runtime.LaunchedEffect(openTargetSignal) {
        if (openTargetSignal > 0L) {
            when (openTargetKind) {
                OnThisDayReminderWorker.TARGET_EXACT_DUP -> {
                    showTrashScreen = false
                    filterOnThisDayOnly = false
                    activeFilter = FilterMode.EXACT_DUP
                    userPickedFilter = true
                    bannerHint = "📋 已直达「100% 重复」快速清理区"
                }
                OnThisDayReminderWorker.TARGET_TRASH -> {
                    showTrashScreen = true
                    bannerHint = "🗑️ 请查看即将到期的回收站项目"
                }
                else -> {
                    showTrashScreen = false
                    activeFilter = FilterMode.MONTH
                    selectedYearMonth = null
                    filterOnThisDayOnly = true
                    userPickedFilter = true
                    bannerHint = "✨ 已直达「历史上的今天」回忆时光机"
                }
            }
        }
    }

    fun updatePhotoById(id: String, transform: (PhotoItem) -> PhotoItem) {
        val idx = photos.indexOfFirst { it.id == id }
        if (idx < 0) return
        val next = ArrayList(photos)
        next[idx] = transform(next[idx])
        photos = next
    }

    fun readLegacySession(): LegacyPurgeSession = sessionVm.readLegacySession()
    fun saveLegacySession(session: LegacyPurgeSession) = sessionVm.saveLegacySession(session)
    fun clearLegacySession() = sessionVm.clearLegacySession()

    fun mergeAnalyzedBatchPreservingUserDecisions(clusteredBatch: List<PhotoItem>) {
        val currentMap = photos.associateBy { it.id }
        photos = clusteredBatch.map { item ->
            val live = currentMap[item.id]
            if (live != null) {
                item.copy(status = live.status, checkedInTrash = live.checkedInTrash)
            } else {
                item
            }
        }
    }

    fun launchSandbox24Analysis(customNotice: String? = null, forceReset: Boolean = false) {
        activeScanJob?.cancel()
        activeScanJob = scope.launch {
            isScanning = true
            isIndexingInBackground = false
            isSandboxMode = true
            scanProgress = 0.1f
            scanStatusText = "正在加载 33 项沙盒演示（含完全重复副本与大视频）..."
            historyStack.clear()
            selectedYearMonth = null
            filterOnThisDayOnly = false

            if (forceReset) {
                indexRepo.resetSandbox()
            }

            val rawSandbox = withContext(Dispatchers.Default) {
                MediaStoreScanner.generateSandbox24Photos()
            }
            val merged = indexRepo.mergeWithCache(rawSandbox, isSandbox = true)
            val (dupGrouped, dupDelta) = ExactDuplicateDetector.detectExactDuplicates(context, merged)
            if (dupDelta.isNotEmpty()) {
                indexRepo.persistAnalysis(dupDelta)
            }
            photos = VideoIntelligenceEngine.groupVisualDuplicateVideos(ImageAnalyzer.clusterSimilarBursts(dupGrouped))
            dismissedPrefIds = emptySet()
            val hasExactDups = photos.any { it.status == PhotoStatus.PENDING && it.duplicateGroupId != null }
            activeFilter = if (hasExactDups) FilterMode.EXACT_DUP else FilterMode.LARGE_VIDEO
            isScanning = false

            val unanalyzedCount = photos.count { !it.analyzed && it.mediaType == MediaType.IMAGE }
            if (unanalyzedCount > 0) {
                isIndexingInBackground = true
                indexProgress = 0f
                indexStatusText = "后台增量计算指纹 (0/$unanalyzedCount)..."
            }

            ImageAnalyzer.analyzeIncremental(
                context = context,
                items = photos,
                batchSize = 12
            ) { updatedAll, analyzedDelta, done, total ->
                if (analyzedDelta.isNotEmpty()) {
                    indexRepo.persistAnalysis(analyzedDelta)
                }
                mergeAnalyzedBatchPreservingUserDecisions(updatedAll)
                if (total > 0) {
                    indexProgress = done.toFloat() / total.toFloat()
                    indexStatusText = "端侧增量指纹 ($done/$total)"
                }
            }

            isIndexingInBackground = false
            val dupCount = photos.count { it.status == PhotoStatus.PENDING && it.duplicateGroupId != null }
            val simCount = photos.count { it.status == PhotoStatus.PENDING && it.similarGroupId != null }
            val vidCount = photos.count { it.status == PhotoStatus.PENDING && it.mediaType == MediaType.VIDEO }
            bannerHint = customNotice ?: "🧪 沙盒已就绪：$dupCount 项完全重复 · $vidCount 条视频 · $simCount 张连拍相似"
        }
    }

    fun launchRealGalleryScan(expandArchive: Boolean = false) {
        activeScanJob?.cancel()
        activeScanJob = scope.launch {
            accessLevel = getGalleryAccessLevel(context)
            isScanning = true
            isIndexingInBackground = false
            isSandboxMode = false
            expandedArchiveLoaded = expandArchive
            scanProgress = 0.05f
            scanStatusText = if (expandArchive) {
                "正在扩展扫描更早年份相册与视频..."
            } else {
                "正在高速索引系统相册与视频元数据..."
            }
            historyStack.clear()
            selectedYearMonth = null
            filterOnThisDayOnly = false

            val imgQuota = if (expandArchive) 15_000 else 6_000
            val vidQuota = if (expandArchive) 4_000 else 2_000
            val rawList = MediaStoreScanner.scanSystemGallery(
                context,
                maxImageCount = imgQuota,
                maxVideoCount = vidQuota
            )
            if (rawList.isEmpty()) {
                isScanning = false
                launchSandbox24Analysis("📱 系统相册当前为空，已自动切换至 33 项沙盒演示模式！")
                return@launch
            }

            val merged = indexRepo.mergeWithCache(rawList, isSandbox = false)
            val initialPrepared = withContext(Dispatchers.Default) {
                VideoIntelligenceEngine.groupVisualDuplicateVideos(
                    ImageAnalyzer.clusterSimilarBursts(ExactDuplicateDetector.groupExactDuplicates(merged))
                )
            }
            photos = initialPrepared
            dismissedPrefIds = emptySet()
            DeepIndexScheduler.scheduleChargingIdleIndex(context)
            val hasExactDupsCached = initialPrepared.any {
                it.status == PhotoStatus.PENDING && it.duplicateGroupId != null
            }
            val hasLargeOrVideo = initialPrepared.any {
                it.status == PhotoStatus.PENDING &&
                    ((it.mediaType == MediaType.VIDEO && !it.isAlreadySlimmedVideo) ||
                        (it.mediaType == MediaType.IMAGE && it.sizeBytes >= ImageAnalyzer.LARGE_FILE_THRESHOLD_BYTES))
            }
            activeFilter = when {
                hasExactDupsCached -> FilterMode.EXACT_DUP
                hasLargeOrVideo -> FilterMode.LARGE_VIDEO
                else -> FilterMode.MONTH
            }
            isScanning = false

            val unanalyzedCount = initialPrepared.count { !it.analyzed && it.mediaType == MediaType.IMAGE }
            val restoredDone = initialPrepared.count { it.status != PhotoStatus.PENDING }
            val partialPrefix = if (accessLevel == GalleryAccessLevel.PARTIAL) "（仅已选部分照片）" else ""
            bannerHint = if (unanalyzedCount == 0) {
                "✅ 秒开缓存命中 ${initialPrepared.size} 项$partialPrefix（已恢复 $restoredDone 项决策）"
            } else {
                "⚡ 已秒出首屏 ${initialPrepared.size} 项$partialPrefix · 后台校验重复与指纹..."
            }

            // Stage 0-2 exact byte duplicate SHA-256 check in background
            isDupDetecting = true
            val (dupUpdated, dupDelta) = ExactDuplicateDetector.detectExactDuplicates(context, initialPrepared)
            isDupDetecting = false
            if (dupDelta.isNotEmpty()) {
                indexRepo.persistAnalysis(dupDelta)
                mergeAnalyzedBatchPreservingUserDecisions(dupUpdated)
            }
            if (!userPickedFilter && photos.any { it.status == PhotoStatus.PENDING && it.duplicateGroupId != null }) {
                activeFilter = FilterMode.EXACT_DUP
            }

            val baseForVision = photos
            if (unanalyzedCount > 0) {
                isIndexingInBackground = true
                indexProgress = 0f
                indexStatusText = "后台增量计算指纹 (0/$unanalyzedCount)..."
            }

            ImageAnalyzer.analyzeIncremental(
                context = context,
                items = baseForVision,
                batchSize = 24
            ) { updatedAll, analyzedDelta, done, total ->
                if (analyzedDelta.isNotEmpty()) {
                    indexRepo.persistAnalysis(analyzedDelta)
                }
                mergeAnalyzedBatchPreservingUserDecisions(updatedAll)
                if (total > 0) {
                    indexProgress = done.toFloat() / total.toFloat()
                    indexStatusText = "后台增量指纹 ($done/$total)"
                }
            }

            isIndexingInBackground = false
            val dupCount = photos.count { it.status == PhotoStatus.PENDING && it.duplicateGroupId != null }
            val simCount = photos.count { it.status == PhotoStatus.PENDING && it.similarGroupId != null }
            val vidCount = photos.count { it.status == PhotoStatus.PENDING && it.mediaType == MediaType.VIDEO }
            val blurCount = photos.count { it.status == PhotoStatus.PENDING && it.isBlurry }
            bannerHint = "✅ 扫描完成：${photos.size} 项 · $dupCount 重复 · $vidCount 视频 · $simCount 连拍 · $blurCount 模糊"
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { _ ->
        val updatedLevel = getGalleryAccessLevel(context)
        accessLevel = updatedLevel
        prefs.edit().putBoolean(KEY_ONBOARDING_DONE, true).apply()
        showOnboarding = false
        when (updatedLevel) {
            GalleryAccessLevel.FULL -> launchRealGalleryScan()
            GalleryAccessLevel.PARTIAL -> launchRealGalleryScan()
            GalleryAccessLevel.NONE -> launchSandbox24Analysis("⚠️ 未授予相册读取权限，已开启沙盒演示模式（顶部可随时重新授权）")
        }
    }

    fun finalizePurgedItems(
        deletedIds: Set<String>,
        isSystemPhysical: Boolean,
        skippedCount: Int = 0
    ) {
        if (deletedIds.isEmpty()) {
            if (skippedCount > 0) {
                bannerHint = "已删除 0 项，$skippedCount 项未授权仍保留在回收站"
            }
            return
        }
        val effectiveMode = if (isSystemPhysical && Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            PurgeMode.PERMANENT_DELETE
        } else {
            lastLaunchedPurgeMode
        }
        lastLaunchedPurgeMode = effectiveMode

        val purgedItems = photos.filter { deletedIds.contains(it.id) }
        val freedNow = purgedItems.sumOf { it.sizeBytes }
        val purgedVideoCount = purgedItems.count { it.mediaType == MediaType.VIDEO }
        val newCumulative = cumulativeFreedBytes + freedNow
        cumulativeFreedBytes = newCumulative
        prefs.edit().putLong(KEY_CUMULATIVE_FREED, newCumulative).apply()

        val reviewedTotal = photos.count { it.status != PhotoStatus.PENDING }
        val favCount = photos.count { it.status == PhotoStatus.FAVORITE && !deletedIds.contains(it.id) }

        photos = photos.filterNot { deletedIds.contains(it.id) }
        historyStack.clear()
        sessionVm.pendingDeletePhotoIds = ArrayList()
        clearLegacySession()
        deviceStorage = MediaStoreScanner.queryDeviceStorage()
        val movedToSystemTrash = isSystemPhysical &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
            effectiveMode == PurgeMode.SAFE_TRASH_30D
        scope.launch {
            if (movedToSystemTrash) {
                indexRepo.markMovedToSystemTrash(deletedIds)
            } else {
                indexRepo.removePurged(deletedIds)
            }
        }

        if (photos.none { it.status == PhotoStatus.TRASHED }) {
            showTrashScreen = false
        }
        if (skippedCount > 0) {
            bannerHint = "已删除 ${deletedIds.size} 项，$skippedCount 项未授权仍保留在回收站"
        }

        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        val nowStr = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date())
        battleReport = PurgeBattleReport(
            purgedCount = maxOf(purgedItems.size, deletedIds.size),
            freedBytes = freedNow,
            cumulativeFreedBytes = newCumulative,
            reviewedCount = maxOf(reviewedTotal, deletedIds.size),
            favoriteCount = favCount,
            isSystemPhysicalPurge = isSystemPhysical,
            timestampLabel = nowStr,
            purgeMode = effectiveMode,
            videoCount = purgedVideoCount
        )
    }

    var launchLegacyGrantRef by remember { mutableStateOf<((android.content.IntentSender) -> Unit)?>(null) }

    fun pumpLegacyPurgeSession(initial: LegacyPurgeSession) {
        if (legacyPurgeJob?.isActive == true) {
            legacyPurgeJob?.cancel()
        }
        legacyPurgeJob = scope.launch {
            var session = initial
            var pendingSender: android.content.IntentSender? = null
            var finishStep: PurgeStep.Finish? = null

            while (true) {
                when (val step = session.nextStep()) {
                    is PurgeStep.DeleteNext -> {
                        val item = latestPhotos.find { it.id == step.id }
                        if (item == null || item.isSandbox || item.contentUri == null) {
                            session = session.onFailed(step.id)
                            continue
                        }
                        val outcome = withContext(Dispatchers.IO) {
                            try {
                                val rows = context.contentResolver.delete(item.contentUri, null, null)
                                if (rows > 0) "deleted" to null else "failed" to null
                            } catch (secEx: SecurityException) {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                                    secEx is RecoverableSecurityException
                                ) {
                                    "grant" to secEx.userAction.actionIntent.intentSender
                                } else {
                                    "failed" to null
                                }
                            } catch (_: Throwable) {
                                "failed" to null
                            }
                        }
                        when (outcome.first) {
                            "deleted" -> session = session.onDeleted(step.id)
                            "grant" -> {
                                session = session.onNeedsGrant(step.id)
                                pendingSender = outcome.second
                                break
                            }
                            else -> session = session.onFailed(step.id)
                        }
                        saveLegacySession(session)
                    }
                    is PurgeStep.RequestGrant -> break
                    is PurgeStep.Finish -> {
                        finishStep = step
                        break
                    }
                }
            }

            val sender = pendingSender
            val finished = finishStep
            if (sender != null) {
                saveLegacySession(session)
                launchLegacyGrantRef?.invoke(sender)
            } else if (finished != null) {
                clearLegacySession()
                if (finished.deleted.isNotEmpty() || finished.skipped.isNotEmpty()) {
                    finalizePurgedItems(
                        deletedIds = finished.deleted,
                        isSystemPhysical = true,
                        skippedCount = finished.skipped.size
                    )
                } else {
                    bannerHint = "系统拒绝物理删除请求，请确认已授予存储权限"
                }
            }
        }
    }

    // Android 11+ (API 30) MediaStore.createTrashRequest / createDeleteRequest & API 29 RecoverableSecurityException callback
    val deleteIntentSenderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        val legacySession = readLegacySession()
        if (legacySession.awaitingGrantId != null) {
            val next = legacySession.onGrantResult(granted = result.resultCode == Activity.RESULT_OK)
            saveLegacySession(next)
            pumpLegacyPurgeSession(next)
        } else if (result.resultCode == Activity.RESULT_OK) {
            val candidateIds = sessionVm.pendingDeletePhotoIds.toSet()
            scope.launch {
                val stillActiveIds = withContext(Dispatchers.IO) {
                    val imgIds = candidateIds.mapNotNull { id ->
                        if (id.startsWith("img_")) id.removePrefix("img_").toLongOrNull() else null
                    }
                    val vidIds = candidateIds.mapNotNull { id ->
                        if (id.startsWith("vid_")) id.removePrefix("vid_").toLongOrNull() else null
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && (imgIds.isNotEmpty() || vidIds.isNotEmpty())) {
                        val remaining = (
                            MediaStoreScanner.queryItemsByIds(context, imgIds, isVideo = false) +
                                MediaStoreScanner.queryItemsByIds(context, vidIds, isVideo = true)
                            ).map { it.id }.toSet()
                        remaining
                    } else {
                        emptySet()
                    }
                }
                val confirmedIds = candidateIds - stillActiveIds
                if (confirmedIds.isNotEmpty()) {
                    finalizePurgedItems(confirmedIds, isSystemPhysical = true, skippedCount = stillActiveIds.size)
                } else {
                    sessionVm.pendingDeletePhotoIds = ArrayList()
                    bannerHint = "系统未完成所选项目的回收站/删除操作，照片仍保留在列表中"
                }
            }
        } else {
            sessionVm.pendingDeletePhotoIds = ArrayList()
            bannerHint = "已取消系统删除确认，照片仍安全保留在待删回收站中"
        }
    }
    launchLegacyGrantRef = { sender ->
        deleteIntentSenderLauncher.launch(IntentSenderRequest.Builder(sender).build())
    }

    // Resume interrupted legacy purge queue if process was recreated while no grant dialog is pending
    androidx.compose.runtime.LaunchedEffect(photos.isNotEmpty()) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R && photos.isNotEmpty()) {
            val saved = readLegacySession()
            if (saved.isActive && saved.awaitingGrantId == null && legacyPurgeJob?.isActive != true) {
                pumpLegacyPurgeSession(saved)
            }
        }
    }

    // Auto-load gallery on startup when onboarding was already completed
    androidx.compose.runtime.LaunchedEffect(showOnboarding) {
        if (!showOnboarding && photos.isEmpty() && !isScanning) {
            if (hasGalleryReadPermission(context)) {
                launchRealGalleryScan()
            } else {
                launchSandbox24Analysis()
            }
        }
    }

    if (showOnboarding) {
        OnboardingScreen(
            storageInfo = deviceStorage,
            onGrantAndScanSystem = {
                if (hasGalleryReadPermission(context)) {
                    prefs.edit().putBoolean(KEY_ONBOARDING_DONE, true).apply()
                    showOnboarding = false
                    launchRealGalleryScan()
                } else {
                    permissionLauncher.launch(requiredGalleryPermissions())
                }
            },
            onEnterSandboxDemo = {
                prefs.edit().putBoolean(KEY_ONBOARDING_DONE, true).apply()
                showOnboarding = false
                launchSandbox24Analysis()
            }
        )
        return
    }

    if (showTrashScreen) {
        BackHandler { showTrashScreen = false }
    }

    // Single-pass derived gallery metrics (replaces 5 separate remember(photos) scans)
    val derivedStats = remember(photos) {
        val trashed = ArrayList<PhotoItem>()
        var pendingBytes = 0L
        var trashedCount = 0
        var keptFavCount = 0
        var embeddedCount = 0
        var exactDup = 0
        var largeVideo = 0
        var month = 0
        var similar = 0
        var blurry = 0
        var screenshot = 0
        var favorite = 0

        var dupCount = 0; var dupBytes = 0L
        var vidCount = 0; var vidBytes = 0L
        var expCount = 0; var expBytes = 0L
        var blurCount = 0; var blurBytes = 0L
        var simCount = 0; var simBytes = 0L

        for (p in photos) {
            if (p.embeddingVer != 0 && p.embeddingInt8 != null) embeddedCount++
            when (p.status) {
                PhotoStatus.TRASHED -> {
                    trashed.add(p)
                    pendingBytes += p.sizeBytes
                    trashedCount++
                }
                PhotoStatus.FAVORITE -> {
                    favorite++
                    keptFavCount++
                }
                PhotoStatus.KEPT -> keptFavCount++
                PhotoStatus.PENDING -> {
                    month++
                    if (p.duplicateGroupId != null) exactDup++
                    if ((p.mediaType == MediaType.VIDEO && !p.isAlreadySlimmedVideo) ||
                        (p.mediaType == MediaType.IMAGE && p.sizeBytes >= ImageAnalyzer.LARGE_FILE_THRESHOLD_BYTES)
                    ) {
                        largeVideo++
                    }
                    if (p.similarGroupId != null) similar++
                    if (p.isBlurry) blurry++
                    if (p.isScreenshot) screenshot++

                    if (p.isEligibleForOneTapBatchTrash) {
                        when {
                            p.duplicateGroupId != null && !p.isCanonicalInDup -> {
                                dupCount++; dupBytes += p.sizeBytes
                            }
                            p.mediaType == MediaType.VIDEO &&
                                (p.isAccidentalClip || (p.videoDupGroupId != null && !p.isCanonicalInVideoDup)) -> {
                                vidCount++; vidBytes += p.sizeBytes
                            }
                            p.isScreenshot && p.isDisposableExpired -> {
                                expCount++; expBytes += p.sizeBytes
                            }
                            p.isBlurry -> {
                                blurCount++; blurBytes += p.sizeBytes
                            }
                            p.similarGroupId != null && !p.isBestInGroup -> {
                                simCount++; simBytes += p.sizeBytes
                            }
                        }
                    }
                }
            }
        }

        val chips = buildList {
            if (dupCount > 0) add(HeroCategoryChip("100%重复副本", dupBytes, dupCount, FilterMode.EXACT_DUP))
            if (vidCount > 0) add(HeroCategoryChip("问题视频", vidBytes, vidCount, FilterMode.LARGE_VIDEO))
            if (expCount > 0) add(HeroCategoryChip("过期截屏", expBytes, expCount, FilterMode.SCREENSHOT))
            if (blurCount > 0) add(HeroCategoryChip("模糊照", blurBytes, blurCount, FilterMode.BLURRY))
            if (simCount > 0) add(HeroCategoryChip("连拍冗余", simBytes, simCount, FilterMode.SIMILAR))
        }.sortedByDescending { it.bytes }
        val total = dupBytes + vidBytes + expBytes + blurBytes + simBytes
        val topFilter = chips.firstOrNull()?.targetFilter ?: FilterMode.LARGE_VIDEO

        DerivedGalleryStats(
            trashedPhotos = trashed,
            pendingTrashBytes = pendingBytes,
            prefSignature = Triple(trashedCount, keptFavCount, embeddedCount),
            filterCounts = mapOf(
                FilterMode.EXACT_DUP to exactDup,
                FilterMode.LARGE_VIDEO to largeVideo,
                FilterMode.MONTH to month,
                FilterMode.SIMILAR to similar,
                FilterMode.BLURRY to blurry,
                FilterMode.SCREENSHOT to screenshot,
                FilterMode.FAVORITE to favorite
            ),
            heroEstimate = HeroSavingsEstimate(total, dupCount, dupBytes, chips, topFilter)
        )
    }

    val trashedPhotos = derivedStats.trashedPhotos
    val pendingTrashBytes = derivedStats.pendingTrashBytes
    val prefSignature = derivedStats.prefSignature
    val filterCounts = derivedStats.filterCounts
    val heroEstimate = derivedStats.heroEstimate

    val animatedFreedMb by animateFloatAsState(
        targetValue = (pendingTrashBytes.toDouble() / (1024.0 * 1024.0)).toFloat(),
        animationSpec = tween(380),
        label = "freed_mb_counter"
    )

    val monthBuckets = remember(photos, activeFilter == FilterMode.MONTH) {
        if (activeFilter == FilterMode.MONTH) {
            MediaStoreScanner.groupPhotosByMonth(photos)
        } else {
            emptyList()
        }
    }

    val onThisDayItems = remember(photos, activeFilter == FilterMode.MONTH) {
        if (activeFilter == FilterMode.MONTH) {
            MediaStoreScanner.filterOnThisDay(photos)
        } else {
            emptyList()
        }
    }

    val sourceBuckets = remember(photos, activeFilter == FilterMode.MONTH) {
        if (activeFilter == FilterMode.MONTH) {
            SourceFolderClassifier.groupBySourceFolder(photos)
        } else {
            emptyList()
        }
    }

    val preferenceRec by produceState<PreferenceRecommendation?>(
        initialValue = null,
        prefSignature,
        dismissedPrefIds
    ) {
        delay(300)
        value = withContext(Dispatchers.Default) {
            PreferenceLearner.recommendSimilarJunk(latestPhotos, dismissedPrefIds)
        }
    }

    val filteredDeck = remember(photos, activeFilter, selectedYearMonth, selectedSourceFolder, filterOnThisDayOnly, onThisDayItems) {
        when (activeFilter) {
            FilterMode.EXACT_DUP -> {
                photos.filter { it.status == PhotoStatus.PENDING && it.duplicateGroupId != null }
            }
            FilterMode.LARGE_VIDEO -> {
                photos.filter {
                    it.status == PhotoStatus.PENDING &&
                        ((it.mediaType == MediaType.VIDEO && !it.isAlreadySlimmedVideo) ||
                            (it.mediaType == MediaType.IMAGE && it.sizeBytes >= ImageAnalyzer.LARGE_FILE_THRESHOLD_BYTES))
                }.sortedByDescending { it.sizeBytes }
            }
            FilterMode.MONTH -> {
                when {
                    filterOnThisDayOnly -> onThisDayItems
                    selectedSourceFolder != null -> photos.filter {
                        it.status == PhotoStatus.PENDING &&
                            SourceFolderClassifier.classifySourceFolder(it.relativePath, it.isScreenshot).first == selectedSourceFolder
                    }
                    else -> photos.filter {
                        it.status == PhotoStatus.PENDING &&
                            (selectedYearMonth == null || it.yearMonth == selectedYearMonth)
                    }
                }
            }
            FilterMode.SIMILAR -> {
                photos.filter { it.status == PhotoStatus.PENDING && it.similarGroupId != null }
            }
            FilterMode.BLURRY -> {
                photos.filter { it.status == PhotoStatus.PENDING && it.isBlurry }
            }
            FilterMode.SCREENSHOT -> {
                photos.filter { it.status == PhotoStatus.PENDING && it.isScreenshot }
            }
            FilterMode.FAVORITE -> {
                photos.filter { it.status == PhotoStatus.FAVORITE }
            }
        }
    }

    fun applySwipeDecision(
        photo: PhotoItem,
        action: SwipeActionType,
        bypassProtectedGuard: Boolean = false
    ) {
        if (action == SwipeActionType.DELETE_LEFT && photo.isProtectedDoc && !bypassProtectedGuard) {
            pendingProtectedSwipeDelete = photo
            swipeSnapBackSignal = System.nanoTime()
            return
        }

        val targetStatus = when (action) {
            SwipeActionType.DELETE_LEFT -> PhotoStatus.TRASHED
            SwipeActionType.KEEP_RIGHT -> PhotoStatus.KEPT
            SwipeActionType.FAVORITE_UP -> PhotoStatus.FAVORITE
        }

        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        historyStack.add(
            listOf(
                SwipeHistoryRecord(
                    photoId = photo.id,
                    previousStatus = photo.status,
                    newStatus = targetStatus
                )
            )
        )
        updatePhotoById(photo.id) {
            it.copy(status = targetStatus, checkedInTrash = targetStatus == PhotoStatus.TRASHED)
        }
        sessionSwipeCount += 1
        if (action == SwipeActionType.DELETE_LEFT) {
            undoPillText = "已移入待删 · 点此撤回 ↩"
            undoPillSignal = System.nanoTime()
        }
        if (sessionSwipeCount % 20 == 0) {
            val nextPendingBytes = pendingTrashBytes + if (action == SwipeActionType.DELETE_LEFT) photo.sizeBytes else 0L
            bannerHint = "✨ 已连审 $sessionSwipeCount 张 · 待腾出 ${StorageFormatter.formatSize(nextPendingBytes)}"
        }
        scope.launch { indexRepo.persistDecision(photo, targetStatus) }
    }

    fun undoLastSwipe() {
        if (historyStack.isEmpty()) return
        val lastBatch = historyStack.removeAt(historyStack.lastIndex)
        val restoreMap = lastBatch.associate { it.photoId to it.previousStatus }
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        val changedItems = ArrayList<PhotoItem>(lastBatch.size)
        photos = photos.map { item ->
            val prev = restoreMap[item.id]
            if (prev != null) {
                val restored = item.copy(status = prev, checkedInTrash = prev == PhotoStatus.TRASHED)
                changedItems.add(restored)
                restored
            } else {
                item
            }
        }
        scope.launch {
            changedItems.forEach { indexRepo.persistDecision(it, it.status) }
        }
        bannerHint = if (changedItems.size == 1) {
            "↩ 已撤回上一步操作"
        } else {
            "↩ 已撤回上一步（${changedItems.size} 项）"
        }
    }

    fun resolveBurstGroup(keepItems: List<PhotoItem>, trashItems: List<PhotoItem>) {
        if (keepItems.isEmpty() && trashItems.isEmpty()) return
        val keepIds = keepItems.map { it.id }.toSet()
        val trashIds = trashItems.map { it.id }.toSet()
        val records = ArrayList<SwipeHistoryRecord>(keepItems.size + trashItems.size)
        keepItems.forEach { records.add(SwipeHistoryRecord(it.id, it.status, PhotoStatus.KEPT)) }
        trashItems.forEach { records.add(SwipeHistoryRecord(it.id, it.status, PhotoStatus.TRASHED)) }
        historyStack.add(records)

        photos = photos.map { item ->
            when {
                keepIds.contains(item.id) -> item.copy(status = PhotoStatus.KEPT)
                trashIds.contains(item.id) -> item.copy(status = PhotoStatus.TRASHED, checkedInTrash = true)
                else -> item
            }
        }
        scope.launch {
            indexRepo.persistBatchDecisions(keepItems, PhotoStatus.KEPT)
            indexRepo.persistBatchDecisions(trashItems, PhotoStatus.TRASHED)
        }
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        val reclaimBytes = trashItems.sumOf { it.sizeBytes }
        bannerHint = if (trashItems.isNotEmpty()) {
            "⚡ 已保留 ${keepItems.size} 张最佳照，清理 ${trashItems.size} 张冗余 (${StorageFormatter.formatSize(reclaimBytes)})"
        } else {
            "💚 已保留全部 ${keepItems.size} 张连拍照片"
        }
    }

    fun batchMoveCandidatesToTrash(candidates: List<PhotoItem>, label: String) {
        if (candidates.isEmpty()) return
        val ids = candidates.map { it.id }.toSet()
        historyStack.add(candidates.map { SwipeHistoryRecord(it.id, it.status, PhotoStatus.TRASHED) })
        photos = photos.map {
            if (ids.contains(it.id)) it.copy(status = PhotoStatus.TRASHED, checkedInTrash = true) else it
        }
        scope.launch { indexRepo.persistBatchDecisions(candidates, PhotoStatus.TRASHED) }
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        bannerHint = "⚡ 已将 ${candidates.size} 项${label}一键移入待删回收站！"
    }

    fun executePhysicalPurgeFromTrash(mode: PurgeMode, overrideTargets: List<PhotoItem>? = null) {
        val checked = overrideTargets ?: trashedPhotos.filter { it.checkedInTrash }
        if (checked.isEmpty()) return

        val sandboxItems = checked.filter { it.isSandbox || it.contentUri == null }
        val realItems = checked.filter { !it.isSandbox && it.contentUri != null }

        // Pure sandbox items never enter real media deletion loops
        if (realItems.isEmpty()) {
            lastLaunchedPurgeMode = mode
            finalizePurgedItems(sandboxItems.map { it.id }.toSet(), isSystemPhysical = false)
            return
        }

        // Remove sandbox items quietly first if mixed into a real-media batch
        if (sandboxItems.isNotEmpty()) {
            val sandboxIds = sandboxItems.map { it.id }.toSet()
            photos = photos.filterNot { sandboxIds.contains(it.id) }
            scope.launch { indexRepo.removePurged(sandboxIds) }
            bannerHint = "已同时移除 ${sandboxIds.size} 项沙盒演示项"
        }

        val realIds = realItems.map { it.id }
        val realMediaUris: List<Uri> = realItems.mapNotNull { it.contentUri }

        // Android 11+ (API 30+): Default SAFE_TRASH_30D uses createTrashRequest (reversible 30 days!)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            lastLaunchedPurgeMode = mode
            try {
                val pendingIntent = if (mode == PurgeMode.SAFE_TRASH_30D) {
                    android.provider.MediaStore.createTrashRequest(
                        context.contentResolver,
                        realMediaUris,
                        true
                    )
                } else {
                    android.provider.MediaStore.createDeleteRequest(
                        context.contentResolver,
                        realMediaUris
                    )
                }
                sessionVm.pendingDeletePhotoIds = ArrayList(realIds)
                deleteIntentSenderLauncher.launch(
                    IntentSenderRequest.Builder(pendingIntent.intentSender).build()
                )
            } catch (e: Throwable) {
                bannerHint = "拉起系统删除/回收站授权失败：${e.localizedMessage ?: "请检查相册权限"}"
            }
        } else {
            // Android 7.0 ~ 10 (API 24 ~ 29): no system 30-day trash — always PERMANENT_DELETE,
            // driven by LegacyPurgeSession so Finish/battleReport runs EXACTLY ONCE.
            if (legacyPurgeJob?.isActive == true || readLegacySession().isActive) {
                bannerHint = "上一批删除授权正在进行中，请先完成当前系统确认"
                return
            }
            lastLaunchedPurgeMode = PurgeMode.PERMANENT_DELETE
            val session = LegacyPurgeSession.start(realIds)
            saveLegacySession(session)
            pumpLegacyPurgeSession(session)
        }
    }

    // Main Scaffold
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(NeonPalette.ObsidianBg)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // 1. Top Brand & Source Switcher Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.clickable {
                    showAboutDialog = true
                }
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(
                            Brush.linearGradient(
                                listOf(NeonPalette.ElectricViolet, NeonPalette.PurgeRose)
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text("⚡", fontSize = 18.sp)
                }
                Spacer(modifier = Modifier.width(8.dp))
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "滑滑清相册",
                            color = Color.White,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 17.sp
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(NeonPalette.KeepEmerald.copy(alpha = 0.16f))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = "本机离线",
                                color = NeonPalette.KeepEmerald,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    Text(
                        text = "SwipePurge v3.6 · 本机离线版",
                        color = NeonPalette.TextMuted,
                        fontSize = 10.sp
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
                // Daily "On This Day" WorkManager Reminder Settings Button (44dp touch target)
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .semantics {
                            role = Role.Button
                            contentDescription = "历史上的今天每日提醒设置"
                        }
                        .clickable { showReminderDialog = true },
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(NeonPalette.CardElevated)
                            .border(
                                1.dp,
                                if (reminderEnabled) NeonPalette.KeepEmerald else NeonPalette.CardBorder,
                                CircleShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (reminderEnabled) "🔔" else "🔕",
                            fontSize = 13.sp
                        )
                    }
                }

                // Only show return-to-real-gallery pill in sandbox mode; sandbox entry lives in About menu
                if (isSandboxMode) {
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(NeonPalette.CardElevated)
                            .border(1.dp, NeonPalette.CyberCyan, CircleShape)
                            .clickable {
                                if (hasGalleryReadPermission(context)) {
                                    launchRealGalleryScan()
                                } else {
                                    permissionLauncher.launch(requiredGalleryPermissions())
                                }
                            }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = "📱 切回真机相册",
                            color = NeonPalette.CyberCyan,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                // Calm Offline Search Button (44dp touch target)
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .semantics {
                            role = Role.Button
                            contentDescription = "本地离线搜图"
                        }
                        .clickable {
                            searchAnchorPhoto = null
                            searchPrefCandidates = null
                            showSearchDialog = true
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(NeonPalette.CardElevated)
                            .border(1.dp, NeonPalette.CardBorder, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "🔍",
                            fontSize = 12.sp
                        )
                    }
                }

                // Calm About & Support Button (44dp touch target)
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .semantics {
                            role = Role.Button
                            contentDescription = "关于与后台深度索引"
                        }
                        .clickable { showAboutDialog = true },
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(NeonPalette.CardElevated)
                            .border(1.dp, NeonPalette.CardBorder, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "ℹ️",
                            fontSize = 13.sp
                        )
                    }
                }
            }
        }

        // 2. Unified Top Summary Card (merges potential savings hero and pending trash bar)
        val isPartialReal = !isSandboxMode && accessLevel == GalleryAccessLevel.PARTIAL
        val showHeroCard = !showTrashScreen &&
            trashedPhotos.isEmpty() &&
            !heroDismissed &&
            !isScanning &&
            (heroEstimate.totalReclaimBytes > 0L || isDupDetecting)

        when {
            showHeroCard -> {
                HeroSavingsCard(
                    estimate = heroEstimate,
                    isDupDetecting = isDupDetecting,
                    cumulativeFreedBytes = cumulativeFreedBytes,
                    isPartialAccess = isPartialReal,
                    onRequestMorePhotos = { permissionLauncher.launch(requiredGalleryPermissions()) },
                    onPrimaryAction = {
                        if (heroEstimate.exactDupCopyCount > 0) {
                            val allDupPending = photos.filter { it.status == PhotoStatus.PENDING && it.duplicateGroupId != null }
                            val trashCopies = allDupPending.filter { !it.isCanonicalInDup && it.isEligibleForOneTapBatchTrash }
                            if (trashCopies.isNotEmpty()) {
                                val affectedGroups = trashCopies.mapNotNull { it.duplicateGroupId }.toSet()
                                val keepCanon = allDupPending.filter {
                                    it.isCanonicalInDup && it.duplicateGroupId in affectedGroups
                                }
                                resolveBurstGroup(keepCanon, trashCopies)
                                showTrashScreen = true
                            }
                        } else {
                            userPickedFilter = true
                            activeFilter = heroEstimate.topJumpFilter
                        }
                    },
                    onChipClick = { target ->
                        userPickedFilter = true
                        activeFilter = target
                    },
                    onDismiss = { heroDismissed = true }
                )
            }
            trashedPhotos.isNotEmpty() || showTrashScreen -> {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = NeonPalette.DeepSurface,
                    border = BorderStroke(1.dp, NeonPalette.CardBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 4.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "待删确认",
                                    color = NeonPalette.TextMuted,
                                    fontSize = 11.sp
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                if (isPartialReal) {
                                    Text(
                                        text = "仅已选照片 · 添加更多",
                                        color = NeonPalette.CyberCyan,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.clickable { permissionLauncher.launch(requiredGalleryPermissions()) }
                                    )
                                }
                            }
                            Row(verticalAlignment = Alignment.Bottom) {
                                Text(
                                    text = String.format(Locale.US, "+%.1f", animatedFreedMb),
                                    color = if (pendingTrashBytes > 0L) NeonPalette.PurgeRose else Color.White,
                                    fontSize = 22.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    modifier = Modifier.alignByBaseline()
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "MB 待删",
                                    color = NeonPalette.TextMuted,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.alignByBaseline()
                                )
                                if (cumulativeFreedBytes > 0L) {
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "(累计腾出 ${StorageFormatter.formatSize(cumulativeFreedBytes)})",
                                        color = NeonPalette.KeepEmerald,
                                        fontSize = 10.sp,
                                        modifier = Modifier.alignByBaseline()
                                    )
                                }
                            }
                        }

                        Button(
                            onClick = { showTrashScreen = !showTrashScreen },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (trashedPhotos.isNotEmpty()) NeonPalette.PurgeRose else NeonPalette.CardElevated
                            ),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp)
                        ) {
                            Text(
                                text = "🗑️ 待删确认 (${trashedPhotos.size})",
                                color = Color.White,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 12.5.sp
                            )
                        }
                    }
                }
            }
            else -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .padding(horizontal = 14.dp, vertical = 4.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(NeonPalette.DeepSurface)
                        .border(1.dp, NeonPalette.CardBorder, RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val statusMsg = when {
                        isPartialReal -> "仅已选照片 · 点此补充权限"
                        cumulativeFreedBytes > 0L -> "累计腾出 ${StorageFormatter.formatSize(cumulativeFreedBytes)}"
                        else -> "当前待删 0 项"
                    }
                    Text(
                        text = statusMsg,
                        color = if (isPartialReal) NeonPalette.CyberCyan else NeonPalette.TextSecondary,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = if (isPartialReal) {
                            Modifier.clickable { permissionLauncher.launch(requiredGalleryPermissions()) }
                        } else {
                            Modifier
                        }
                    )
                    Text(
                        text = "待删区 (0)",
                        color = NeonPalette.TextMuted,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clickable { showTrashScreen = true }
                            .padding(horizontal = 4.dp, vertical = 2.dp)
                    )
                }
            }
        }

        // Optional status banner
        bannerHint?.let { msg ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 3.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(NeonPalette.CardElevated)
                    .clickable { bannerHint = null }
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = msg,
                    color = NeonPalette.TextSecondary,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Text("✕", color = NeonPalette.TextMuted, fontSize = 11.sp)
            }
        }

        // Slim non-blocking background Room indexing progress bar
        if (isIndexingInBackground) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                LinearProgressIndicator(
                    progress = { indexProgress },
                    color = NeonPalette.CyberCyan,
                    trackColor = NeonPalette.CardElevated,
                    modifier = Modifier
                        .weight(1f)
                        .height(4.dp)
                        .clip(CircleShape)
                )
                Text(
                    text = indexStatusText,
                    color = NeonPalette.CyberCyan,
                    fontSize = 9.5.sp,
                    maxLines = 1
                )
            }
        }

        // 3. Main Body: Either Trash Secondary Confirmation Screen OR Swipe Workspace
        if (showTrashScreen) {
            TrashBinScreen(
                trashedPhotos = trashedPhotos,
                purgeMode = purgeMode,
                onPurgeModeChange = { purgeMode = it },
                supportsSafeTrash = supportsSafeTrash,
                onToggleCheck = { id ->
                    updatePhotoById(id) { it.copy(checkedInTrash = !it.checkedInTrash) }
                },
                onSelectAllToggle = {
                    val allChecked = trashedPhotos.all { it.checkedInTrash }
                    photos = photos.map {
                        if (it.status == PhotoStatus.TRASHED) it.copy(checkedInTrash = !allChecked) else it
                    }
                },
                onRestorePhoto = { id ->
                    val target = photos.find { it.id == id }
                    updatePhotoById(id) { it.copy(status = PhotoStatus.PENDING) }
                    if (target != null) {
                        scope.launch { indexRepo.persistDecision(target, PhotoStatus.PENDING) }
                    }
                },
                onCloseBackToSwipe = { showTrashScreen = false },
                onConfirmPhysicalPurge = {
                    executePhysicalPurgeFromTrash(
                        if (supportsSafeTrash) PurgeMode.SAFE_TRASH_30D else PurgeMode.PERMANENT_DELETE
                    )
                },
                onInspectPhoto = { inspectedPhoto = it },
                onConfirmPermanentPurge = { executePhysicalPurgeFromTrash(PurgeMode.PERMANENT_DELETE) },
                modifier = Modifier.weight(1f)
            )
        } else {
            // Filter Mode Horizontal Tabs
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterMode.entries.forEach { mode ->
                    val count = filterCounts[mode] ?: 0
                    val active = activeFilter == mode
                    val dimmed = !active && count == 0
                    Box(
                        modifier = Modifier
                            .alpha(if (dimmed) 0.55f else 1f)
                            .clip(CircleShape)
                            .background(
                                if (active) NeonPalette.ElectricViolet else NeonPalette.CardSurface
                            )
                            .border(
                                1.dp,
                                if (active) NeonPalette.NeonPurple else NeonPalette.CardBorder,
                                CircleShape
                            )
                            .clickable {
                                userPickedFilter = true
                                activeFilter = mode
                            }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = "${mode.emoji} ${mode.label} ($count)",
                            color = if (active) Color.White else NeonPalette.TextMuted,
                            fontSize = 12.sp,
                            fontWeight = if (active) FontWeight.ExtraBold else FontWeight.Medium
                        )
                    }
                }
            }

            // Contextual Sub-Toolbar (Month Selector OR AI One-Tap Batch Purge)
            when (activeFilter) {
                FilterMode.EXACT_DUP -> Unit

                FilterMode.LARGE_VIDEO -> {
                    val totalLargeBytes = filteredDeck.sumOf { it.sizeBytes }
                    val suspectVideos = filteredDeck.filter {
                        it.mediaType == MediaType.VIDEO &&
                            !it.isProtectedDoc &&
                            (it.isAccidentalClip || (it.videoDupGroupId != null && !it.isCanonicalInVideoDup))
                    }
                    if (suspectVideos.isNotEmpty()) {
                        SmartBatchActionBar(
                            label = "📹 检出 ${suspectVideos.size} 条误录/重复副本视频（已保留原片）",
                            btnText = "移入回收站",
                            onClick = { batchMoveCandidatesToTrash(suspectVideos, "疑似误录/重复视频副本") }
                        )
                    } else if (filteredDeck.isNotEmpty()) {
                        SmartBatchActionBar(
                            label = "🎬 视频/大文件优先瘦身 · 共 ${filteredDeck.size} 项占 ${StorageFormatter.formatSize(totalLargeBytes)}",
                            btnText = "离线压缩瘦身",
                            onClick = {
                                val firstVideo = filteredDeck.firstOrNull { it.mediaType == MediaType.VIDEO }
                                if (firstVideo != null) {
                                    compressTargetVideo = firstVideo
                                } else {
                                    bannerHint = "💡 点击视频卡片上的「离线瘦身」按钮可保留回忆并大幅减小体积"
                                }
                            }
                        )
                    }
                }

                FilterMode.MONTH -> {
                    if (monthBuckets.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 14.dp, vertical = 2.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (onThisDayItems.isNotEmpty()) {
                                MonthChip(
                                    text = "✨ 历史上的今天 (${onThisDayItems.size})",
                                    selected = filterOnThisDayOnly,
                                    onClick = {
                                        filterOnThisDayOnly = true
                                        selectedYearMonth = null
                                        selectedSourceFolder = null
                                    }
                                )
                            }
                            MonthChip(
                                text = "全部 (${photos.count { it.status == PhotoStatus.PENDING }})",
                                selected = !filterOnThisDayOnly && selectedYearMonth == null && selectedSourceFolder == null,
                                onClick = {
                                    filterOnThisDayOnly = false
                                    selectedYearMonth = null
                                    selectedSourceFolder = null
                                }
                            )
                            sourceBuckets.take(5).forEach { folder ->
                                MonthChip(
                                    text = "📁 ${folder.label} (${folder.count})",
                                    selected = !filterOnThisDayOnly && selectedSourceFolder == folder.key,
                                    onClick = {
                                        filterOnThisDayOnly = false
                                        selectedYearMonth = null
                                        selectedSourceFolder = if (selectedSourceFolder == folder.key) null else folder.key
                                    }
                                )
                            }
                            monthBuckets.forEach { bucket ->
                                val doneMark = if (bucket.pendingCount == 0) "✅ " else ""
                                MonthChip(
                                    text = "$doneMark${bucket.monthLabel} (${bucket.pendingCount}/${bucket.totalCount})",
                                    selected = !filterOnThisDayOnly && selectedSourceFolder == null && selectedYearMonth == bucket.yearMonth,
                                    onClick = {
                                        filterOnThisDayOnly = false
                                        selectedSourceFolder = null
                                        selectedYearMonth = bucket.yearMonth
                                    }
                                )
                            }
                            if (!isSandboxMode && !expandedArchiveLoaded && MediaStoreScanner.lastTotalMediaInStore > photos.size) {
                                MonthChip(
                                    text = "📂 加载全部历史",
                                    selected = false,
                                    onClick = { launchRealGalleryScan(expandArchive = true) }
                                )
                            }
                        }
                    }
                }

                FilterMode.SIMILAR -> Unit

                FilterMode.BLURRY -> {
                    val cleanableBlurry = filteredDeck.filter { it.isEligibleForOneTapBatchTrash }
                    if (cleanableBlurry.isNotEmpty()) {
                        SmartBatchActionBar(
                            label = "🌫️ 检出 ${cleanableBlurry.size} 张疑似手抖模糊照",
                            btnText = "移入待删",
                            onClick = { batchMoveCandidatesToTrash(cleanableBlurry, "手抖模糊照（已跳过原件/凭证/待核验文档照）") }
                        )
                    }
                }

                FilterMode.SCREENSHOT -> {
                    if (filteredDeck.isNotEmpty()) {
                        val unscannedScreenshots = filteredDeck.filter { it.requiresOcrBeforeBatchTrash }
                        val expiredShortLived = filteredDeck.filter { it.isDisposableExpired && it.isEligibleForOneTapBatchTrash }
                        val ordinaryScreenshots = filteredDeck.filter {
                            it.isEligibleForOneTapBatchTrash && it.disposableReason.isBlank()
                        }
                        val unexpiredCodesCount = filteredDeck.count {
                            !it.isProtectedDoc && it.ocrAnalyzed && !it.isDisposableExpired && it.disposableReason.isNotBlank()
                        }
                        val protectedCount = filteredDeck.count { it.isProtectedDoc }
                        val labelText = when {
                            expiredShortLived.isNotEmpty() ->
                                "⏳ 识别 ${expiredShortLived.size} 张已过期短命码/券（🛡️保护 $protectedCount 张）"
                            ordinaryScreenshots.isNotEmpty() && unexpiredCodesCount > 0 ->
                                "📱 常规截屏 ${ordinaryScreenshots.size} 张（跳过 $unexpiredCodesCount 张未过期码）"
                            ordinaryScreenshots.isNotEmpty() && protectedCount > 0 ->
                                "📱 可清 ${ordinaryScreenshots.size} 张常规截屏（🛡️保护 $protectedCount 张凭证）"
                            ordinaryScreenshots.isNotEmpty() ->
                                "📱 定位到 ${ordinaryScreenshots.size} 张截屏 (${StorageFormatter.formatSize(ordinaryScreenshots.sumOf { it.sizeBytes })})"
                            unscannedScreenshots.isNotEmpty() ->
                                "🛡️ 还有 ${unscannedScreenshots.size} 张截屏待核验凭证护盾"
                            else ->
                                "🛡️ 当前截屏均为受保护凭证或未过期取件码"
                        }
                        val btnLabel = when {
                            expiredShortLived.isNotEmpty() -> "清过期码"
                            ordinaryScreenshots.isNotEmpty() -> "确认清截屏"
                            unscannedScreenshots.isNotEmpty() -> "立即核验"
                            else -> "已保护"
                        }
                        SmartBatchActionBar(
                            label = labelText,
                            btnText = btnLabel,
                            onClick = {
                                when {
                                    expiredShortLived.isNotEmpty() -> {
                                        batchMoveCandidatesToTrash(expiredShortLived, "已过期短命截屏")
                                    }
                                    ordinaryScreenshots.isNotEmpty() -> {
                                        pendingOrdinaryScreenshots = ordinaryScreenshots
                                    }
                                    unscannedScreenshots.isNotEmpty() -> {
                                        val batchToScan = unscannedScreenshots.take(80)
                                        bannerHint = "正在本机核验 ${batchToScan.size} 张截屏的凭证护盾…"
                                        scope.launch {
                                            val updatedDelta = withContext(Dispatchers.Default) {
                                                batchToScan.mapNotNull { item ->
                                                    val ocrText: String
                                                    val ok: Boolean
                                                    if (item.isSandbox) {
                                                        ocrText = ""
                                                        ok = true
                                                    } else {
                                                        val bmp = MediaStoreScanner.loadBitmapForPhoto(context, item, targetMaxSide = 800)
                                                        if (bmp != null && !bmp.isRecycled) {
                                                            ocrText = OnDeviceVisionKit.recognizeScreenshotText(bmp)
                                                            ok = true
                                                        } else {
                                                            ocrText = ""
                                                            ok = false
                                                        }
                                                    }
                                                    // Fail-closed: never mark ocrAnalyzed when bitmap failed to load
                                                    if (!ok) return@mapNotNull null
                                                    val shield = ScreenshotShieldClassifier.classify(ocrText, item.displayName)
                                                    val radar = ScreenshotShieldClassifier.classifyDisposable(
                                                        ocrText = ocrText,
                                                        displayName = item.displayName,
                                                        photoTimestampMs = item.dateTimestampMs
                                                    )
                                                    val sanitizedOcr = ScreenshotShieldClassifier.sanitizeOcrForPersistence(ocrText, shield.isProtected)
                                                    item.copy(
                                                        isProtectedDoc = shield.isProtected,
                                                        protectedReason = if (shield.isProtected) "${shield.category}·${shield.matchedKeyword}" else "",
                                                        ocrText = sanitizedOcr,
                                                        isDisposableExpired = radar.isExpired,
                                                        disposableReason = if (radar.isDisposable) radar.reason else "",
                                                        ocrAnalyzed = true
                                                    )
                                                }
                                            }
                                            if (updatedDelta.isNotEmpty()) {
                                                indexRepo.persistAnalysis(updatedDelta)
                                                val deltaMap = updatedDelta.associateBy { it.id }
                                                // Merge OCR fields only so concurrent user swipe/trash decisions are never overwritten
                                                photos = photos.map { live ->
                                                    val src = deltaMap[live.id] ?: return@map live
                                                    live.copy(
                                                        isProtectedDoc = src.isProtectedDoc,
                                                        protectedReason = src.protectedReason,
                                                        ocrText = src.ocrText,
                                                        isDisposableExpired = src.isDisposableExpired,
                                                        disposableReason = src.disposableReason,
                                                        ocrAnalyzed = src.ocrAnalyzed
                                                    )
                                                }
                                            }
                                            val skipped = batchToScan.size - updatedDelta.size
                                            val newlyProtected = updatedDelta.count { it.isProtectedDoc }
                                            bannerHint = if (skipped > 0) {
                                                "已完成 ${updatedDelta.size} 张核验（保护 $newlyProtected 张，$skipped 张读取失败暂保持拦截）"
                                            } else {
                                                "已完成 ${updatedDelta.size} 张截屏核验（保护 $newlyProtected 张凭证）"
                                            }
                                        }
                                    }
                                    else -> {
                                        bannerHint = "🛡️ 当前截屏均为受保护凭证或未过期取件码，已拦截批量清理"
                                    }
                                }
                            }
                        )
                    }
                }

                FilterMode.FAVORITE -> Unit
            }

            // Calm On-Device Preference Learner Bar (appears after ≥3 diverse deletions)
            val activePref = preferenceRec
            if (!isScanning && activeFilter != FilterMode.EXACT_DUP && activePref != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 2.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(NeonPalette.DeepSurface)
                        .border(1.dp, NeonPalette.KeepEmerald.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "🧠 找到 ${activePref.candidates.size} 张与刚清理高度相似（${(activePref.avgSimilarity * 100).toInt()}%）",
                        color = NeonPalette.KeepEmerald,
                        fontSize = 10.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "忽略",
                        color = NeonPalette.TextMuted,
                        fontSize = 10.5.sp,
                        modifier = Modifier
                            .clickable {
                                dismissedPrefIds = dismissedPrefIds + activePref.candidates.map { it.id }
                            }
                            .padding(horizontal = 4.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(NeonPalette.KeepEmerald)
                            .clickable {
                                searchAnchorPhoto = null
                                searchPrefCandidates = activePref.candidates
                                showSearchDialog = true
                            }
                            .padding(horizontal = 9.dp, vertical = 3.dp)
                    ) {
                        Text("预览待删", color = Color.White, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            // Center Interactive Card Stage
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                when {
                    isScanning -> {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.padding(28.dp)
                        ) {
                            CircularProgressIndicator(
                                color = NeonPalette.ElectricViolet,
                                strokeWidth = 4.dp,
                                modifier = Modifier.size(48.dp)
                            )
                            Spacer(modifier = Modifier.height(16.dp))
                            Text(
                                text = "正在本机整理相册索引…",
                                color = Color.White,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 17.sp
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = scanStatusText,
                                color = NeonPalette.TextSecondary,
                                fontSize = 12.sp,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(14.dp))
                            LinearProgressIndicator(
                                progress = { scanProgress },
                                color = NeonPalette.CyberCyan,
                                trackColor = NeonPalette.CardElevated,
                                modifier = Modifier
                                    .fillMaxWidth(0.78f)
                                    .height(8.dp)
                                    .clip(CircleShape)
                            )
                        }
                    }

                    filteredDeck.isEmpty() -> {
                        EmptyDeckCardState(
                            activeFilter = activeFilter,
                            trashedCount = trashedPhotos.size,
                            trashedBytes = pendingTrashBytes,
                            isSandboxMode = isSandboxMode,
                            onOpenTrash = { showTrashScreen = true },
                            onResetFilter = {
                                activeFilter = FilterMode.MONTH
                                selectedYearMonth = null
                                selectedSourceFolder = null
                                filterOnThisDayOnly = false
                            },
                            onReloadSandbox = { launchSandbox24Analysis(forceReset = true) }
                        )
                    }

                    activeFilter == FilterMode.EXACT_DUP -> {
                        ExactDuplicateWorkspace(
                            dupPhotos = filteredDeck,
                            onResolveDupGroup = { keepList, trashList ->
                                resolveBurstGroup(keepList, trashList)
                            },
                            onResolveAllDups = { keepAll, trashAll ->
                                resolveBurstGroup(keepAll, trashAll)
                            },
                            onInspectPhoto = { inspectedPhoto = it },
                            canUndo = historyStack.isNotEmpty(),
                            onUndo = { undoLastSwipe() }
                        )
                    }

                    activeFilter == FilterMode.SIMILAR -> {
                        BurstCompareWorkspace(
                            burstPhotos = filteredDeck,
                            onResolveBurstGroup = { keepList, trashList ->
                                resolveBurstGroup(keepList, trashList)
                            },
                            onResolveAllBest = { keepAll, trashAll ->
                                resolveBurstGroup(keepAll, trashAll)
                            },
                            onInspectPhoto = { inspectedPhoto = it },
                            canUndo = historyStack.isNotEmpty(),
                            onUndo = { undoLastSwipe() }
                        )
                    }

                    activeFilter == FilterMode.FAVORITE -> {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(3),
                            contentPadding = PaddingValues(4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(filteredDeck, key = { it.id }) { fav ->
                                FavoriteGridThumb(
                                    photo = fav,
                                    onClick = { inspectedPhoto = fav }
                                )
                            }
                        }
                    }

                    else -> {
                        SwipeCardDeck(
                            topPhoto = filteredDeck.first(),
                            nextPhoto = filteredDeck.getOrNull(1),
                            upcomingPhotos = filteredDeck.drop(1).take(3),
                            programmaticTrigger = programmaticSwipe,
                            onSwipeCommitted = { swipedPhoto, act ->
                                programmaticSwipe = null
                                applySwipeDecision(swipedPhoto, act)
                            },
                            onInspectPhoto = { inspectedPhoto = it },
                            onCompressVideo = { compressTargetVideo = it },
                            remainingCount = filteredDeck.size,
                            snapBackSignal = swipeSnapBackSignal
                        )
                    }
                }
            }

            // 4. Bottom Action Controls (only shown for swipe decks; list tabs carry sticky action bars and Favorite is read-only grid)
            val hideBottomDock = activeFilter == FilterMode.EXACT_DUP ||
                activeFilter == FilterMode.SIMILAR ||
                activeFilter == FilterMode.FAVORITE
            if (!hideBottomDock) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    undoPillText?.let { pill ->
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = NeonPalette.CardElevated,
                            border = BorderStroke(1.dp, NeonPalette.CyberCyan.copy(alpha = 0.55f)),
                            modifier = Modifier
                                .padding(bottom = 8.dp)
                                .clickable {
                                    undoPillText = null
                                    undoLastSwipe()
                                }
                        ) {
                            Text(
                                text = pill,
                                color = NeonPalette.TextPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 7.dp)
                            )
                        }
                    }
                    Text(
                        text = "👈 左滑待删  ·  轻点放大  ·  👆 收藏  ·  👉 保留",
                        color = NeonPalette.TextMuted,
                        fontSize = 11.sp
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        DockCircleButton(
                            symbol = "↩️",
                            label = "撤回",
                            tint = NeonPalette.TextSecondary,
                            enabled = historyStack.isNotEmpty(),
                            onClick = { undoLastSwipe() }
                        )
                        val deckSwipeEnabled = filteredDeck.isNotEmpty() && !isScanning
                        DockCircleButton(
                            symbol = "✕",
                            label = "左滑删",
                            tint = NeonPalette.PurgeRose,
                            enabled = deckSwipeEnabled,
                            isLarge = true,
                            onClick = {
                                if (filteredDeck.isNotEmpty()) {
                                    programmaticSwipe = System.nanoTime() to SwipeActionType.DELETE_LEFT
                                }
                            }
                        )
                        DockCircleButton(
                            symbol = "⭐",
                            label = "收藏",
                            tint = NeonPalette.StarAmber,
                            enabled = deckSwipeEnabled,
                            onClick = {
                                if (filteredDeck.isNotEmpty()) {
                                    programmaticSwipe = System.nanoTime() to SwipeActionType.FAVORITE_UP
                                }
                            }
                        )
                        DockCircleButton(
                            symbol = "♥",
                            label = "右滑留",
                            tint = NeonPalette.KeepEmerald,
                            enabled = deckSwipeEnabled,
                            isLarge = true,
                            onClick = {
                                if (filteredDeck.isNotEmpty()) {
                                    programmaticSwipe = System.nanoTime() to SwipeActionType.KEEP_RIGHT
                                }
                            }
                        )
                    }
                }
            }
        }
    }

    // Dialogs
    inspectedPhoto?.let { photo ->
        PhotoInspectDialog(
            photo = photo,
            onCompressVideo = { target ->
                inspectedPhoto = null
                compressTargetVideo = target
            },
            onFindSimilar = { anchor ->
                inspectedPhoto = null
                searchPrefCandidates = null
                searchAnchorPhoto = anchor
                showSearchDialog = true
            },
            onDeleteFromInspect = { target ->
                applySwipeDecision(target, SwipeActionType.DELETE_LEFT)
            },
            onKeepFromInspect = { target ->
                applySwipeDecision(target, SwipeActionType.KEEP_RIGHT)
            },
            onRestoreFromInspect = { target ->
                historyStack.add(listOf(SwipeHistoryRecord(target.id, target.status, PhotoStatus.PENDING)))
                updatePhotoById(target.id) { it.copy(status = PhotoStatus.PENDING, checkedInTrash = false) }
                scope.launch { indexRepo.persistDecision(target, PhotoStatus.PENDING) }
                bannerHint = if (target.status == PhotoStatus.FAVORITE) "已取消收藏" else "已移出待删区"
            },
            onDismiss = { inspectedPhoto = null }
        )
    }

    pendingProtectedSwipeDelete?.let { protectedItem ->
        AlertDialog(
            onDismissRequest = {
                pendingProtectedSwipeDelete = null
                swipeSnapBackSignal = System.nanoTime()
            },
            containerColor = NeonPalette.CardSurface,
            title = {
                Text(
                    text = "检测到重要凭证",
                    color = Color.White,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = "这张截屏/照片命中了「${protectedItem.protectedReason.ifBlank { "重要文档" }}」保护规则。确认要将它移入待删区吗？",
                    color = NeonPalette.TextSecondary,
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingProtectedSwipeDelete = null
                        applySwipeDecision(protectedItem, SwipeActionType.DELETE_LEFT, bypassProtectedGuard = true)
                    }
                ) {
                    Text("仍移入待删区", color = NeonPalette.PurgeRose, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        pendingProtectedSwipeDelete = null
                        swipeSnapBackSignal = System.nanoTime()
                    }
                ) {
                    Text("保留照片", color = NeonPalette.KeepEmerald, fontWeight = FontWeight.SemiBold)
                }
            }
        )
    }

    pendingOrdinaryScreenshots?.let { batch ->
        AlertDialog(
            onDismissRequest = { pendingOrdinaryScreenshots = null },
            containerColor = NeonPalette.CardSurface,
            title = {
                Text(
                    text = "确认批量移入回收站？",
                    color = Color.White,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = "将把 ${batch.size} 张常规截屏移入待删回收站（已自动跳过受保护凭证与未过期取件码/验证码）。",
                    color = NeonPalette.TextSecondary,
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingOrdinaryScreenshots = null
                        batchMoveCandidatesToTrash(batch, "常规截屏（已跳过凭证与未过期码）")
                    }
                ) {
                    Text("确认移入", color = NeonPalette.PurgeRose, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingOrdinaryScreenshots = null }) {
                    Text("取消", color = NeonPalette.TextMuted)
                }
            }
        )
    }

    if (showSearchDialog) {
        OfflineSearchDialog(
            photos = photos,
            initialAnchor = searchAnchorPhoto,
            initialPrefCandidates = searchPrefCandidates,
            onInspectPhoto = { target ->
                showSearchDialog = false
                inspectedPhoto = target
            },
            onBatchMoveToTrash = { items, reason ->
                batchMoveCandidatesToTrash(items, reason)
            },
            onDismiss = {
                showSearchDialog = false
                searchAnchorPhoto = null
                searchPrefCandidates = null
            }
        )
    }

    compressTargetVideo?.let { video ->
        VideoCompressDialog(
            video = video,
            onCompressedSaved = { target: PhotoItem, res: VideoCompressResult ->
                val outUriStr = res.outputUri?.toString().orEmpty()
                val updated = target.copy(
                    compressedOutputUri = outUriStr,
                    compressedSizeBytes = res.compressedBytes
                )
                photos = photos.map { if (it.id == target.id) updated else it }
                scope.launch { indexRepo.persistAnalysis(listOf(updated)) }
                bannerHint = "🗜️ 瘦身副本已保存（节省 ${StorageFormatter.formatSize(res.savedBytes)}），原视频完好保留"
            },
            onMoveOriginalToSafeTrash = { target: PhotoItem, res: VideoCompressResult ->
                val outUriStr = res.outputUri?.toString().orEmpty()
                val updated = target.copy(
                    compressedOutputUri = outUriStr,
                    compressedSizeBytes = res.compressedBytes,
                    status = PhotoStatus.TRASHED,
                    checkedInTrash = true
                )
                historyStack.add(listOf(SwipeHistoryRecord(target.id, target.status, PhotoStatus.TRASHED)))
                photos = photos.map { if (it.id == target.id) updated else it }
                scope.launch { indexRepo.persistAnalysis(listOf(updated)) }
                executePhysicalPurgeFromTrash(PurgeMode.SAFE_TRASH_30D, overrideTargets = listOf(updated))
            },
            onDismiss = { compressTargetVideo = null }
        )
    }

    if (showAboutDialog) {
        AboutAndSupportDialog(
            accessLevel = accessLevel,
            onRequestMorePhotos = { permissionLauncher.launch(requiredGalleryPermissions()) },
            onTriggerDeepIndex = {
                if (isSandboxMode) {
                    bannerHint = "🧪 沙盒模式已完成合成特征索引，切回真机相册后将在充电空闲时运行 LiteRT 深度索引"
                } else {
                    DeepIndexScheduler.triggerOneTimeDeepIndex(context)
                    bannerHint = "⚡ 已发起后台深度索引（受温控与内存保护）"
                }
            },
            showLoadMoreArchive = !isSandboxMode && !expandedArchiveLoaded && MediaStoreScanner.lastTotalMediaInStore > photos.size,
            onLoadMoreArchive = { launchRealGalleryScan(expandArchive = true) },
            onOpenCalibrationLab = { showCalibrationLab = true },
            isSandboxMode = isSandboxMode,
            onToggleSandboxMode = {
                if (isSandboxMode) {
                    if (hasGalleryReadPermission(context)) {
                        launchRealGalleryScan()
                    } else {
                        permissionLauncher.launch(requiredGalleryPermissions())
                    }
                } else {
                    launchSandbox24Analysis()
                }
            },
            onDismiss = { showAboutDialog = false }
        )
    }

    if (showCalibrationLab) {
        CalibrationLabDialog(onDismiss = { showCalibrationLab = false })
    }

    battleReport?.let { report ->
        PurgeBattleReportDialog(
            report = report,
            onDismiss = { battleReport = null }
        )
    }

    if (showReminderDialog) {
        ReminderSettingsDialog(
            enabled = reminderEnabled,
            hour = reminderHour,
            minute = reminderMinute,
            onToggleEnabled = { wantEnable ->
                if (wantEnable) {
                    val enableAction = {
                        reminderEnabled = true
                        prefs.edit()
                            .putBoolean(KEY_REMINDER_ENABLED, true)
                            .putInt(KEY_REMINDER_HOUR, reminderHour)
                            .putInt(KEY_REMINDER_MINUTE, reminderMinute)
                            .apply()
                        ReminderScheduler.scheduleDaily(context, reminderHour, reminderMinute)
                        bannerHint = String.format(Locale.US, "🔔 已开启每天 %02d:%02d「历史上的今天」纯离线提醒", reminderHour, reminderMinute)
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasNotificationPermission(context)) {
                        pendingNotificationAction = enableAction
                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        enableAction()
                    }
                } else {
                    reminderEnabled = false
                    prefs.edit().putBoolean(KEY_REMINDER_ENABLED, false).apply()
                    ReminderScheduler.cancelDaily(context)
                    bannerHint = "🔕 已关闭「历史上的今天」每日提醒"
                }
            },
            onSelectTime = { h, m ->
                reminderHour = h
                reminderMinute = m
                prefs.edit()
                    .putInt(KEY_REMINDER_HOUR, h)
                    .putInt(KEY_REMINDER_MINUTE, m)
                    .apply()
                if (reminderEnabled) {
                    ReminderScheduler.scheduleDaily(context, h, m)
                    bannerHint = String.format(Locale.US, "⏰ 已更新每日提醒时间为 %02d:%02d", h, m)
                }
            },
            onSendTestNotification = {
                val sendTest = {
                    ReminderScheduler.triggerTestNow(context)
                    bannerHint = "🔔 已触发本地测试通知（请留意状态栏）"
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasNotificationPermission(context)) {
                    pendingNotificationAction = sendTest
                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    sendTest()
                }
            },
            onDismiss = { showReminderDialog = false }
        )
    }
}

@Composable
private fun MonthChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) NeonPalette.CardElevated else Color.Transparent)
            .border(
                1.dp,
                if (selected) NeonPalette.CyberCyan else NeonPalette.CardBorder,
                RoundedCornerShape(10.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Text(
            text = text,
            color = if (selected) NeonPalette.CyberCyan else NeonPalette.TextMuted,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun SmartBatchActionBar(
    label: String,
    btnText: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 2.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(NeonPalette.CardElevated)
            .border(1.dp, NeonPalette.ElectricViolet.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = NeonPalette.TextSecondary,
            fontSize = 11.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Box(
            modifier = Modifier
                .clip(CircleShape)
                .background(NeonPalette.PurgeRose)
                .clickable(onClick = onClick)
                .padding(horizontal = 10.dp, vertical = 4.dp)
        ) {
            Text(
                text = btnText,
                color = Color.White,
                fontSize = 11.sp,
                fontWeight = FontWeight.ExtraBold
            )
        }
    }
}

@Composable
private fun DockCircleButton(
    symbol: String,
    label: String,
    tint: Color,
    enabled: Boolean,
    isLarge: Boolean = false,
    onClick: () -> Unit
) {
    val boxSize = if (isLarge) 56.dp else 46.dp
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .semantics {
                role = Role.Button
                contentDescription = label
            }
            .clickable(enabled = enabled, onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .size(boxSize)
                .clip(CircleShape)
                .background(
                    if (enabled) tint.copy(alpha = 0.16f) else NeonPalette.DeepSurface
                )
                .border(
                    width = if (isLarge) 1.8.dp else 1.2.dp,
                    color = if (enabled) tint else NeonPalette.CardBorder,
                    shape = CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = symbol,
                color = if (enabled) tint else NeonPalette.TextMuted.copy(alpha = 0.4f),
                fontSize = if (isLarge) 22.sp else 17.sp,
                fontWeight = FontWeight.ExtraBold
            )
        }
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = label,
            color = if (enabled) NeonPalette.TextMuted else NeonPalette.TextMuted.copy(alpha = 0.4f),
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun FavoriteGridThumb(
    photo: PhotoItem,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    var bmp by remember(photo.id) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(photo.id) {
        bmp = MediaStoreScanner.loadBitmapForPhoto(context, photo, targetMaxSide = 256)
    }
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = NeonPalette.CardSurface,
        border = BorderStroke(1.dp, NeonPalette.StarAmber.copy(alpha = 0.45f)),
        modifier = Modifier
            .aspectRatio(0.85f)
            .clickable(onClick = onClick)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            val b = bmp
            if (b != null && !b.isRecycled) {
                Image(
                    bitmap = b.asImageBitmap(),
                    contentDescription = photo.displayName,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .background(Color.Black.copy(alpha = 0.58f))
                    .padding(horizontal = 5.dp, vertical = 3.dp)
            ) {
                Text(
                    text = StorageFormatter.formatSize(photo.sizeBytes),
                    color = Color.White,
                    fontSize = 9.5.sp,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun EmptyDeckCardState(
    activeFilter: FilterMode,
    trashedCount: Int,
    trashedBytes: Long,
    isSandboxMode: Boolean,
    onOpenTrash: () -> Unit,
    onResetFilter: () -> Unit,
    onReloadSandbox: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = NeonPalette.CardSurface,
        border = BorderStroke(1.dp, NeonPalette.CardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .padding(12.dp)
    ) {
        Column(
            modifier = Modifier.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("🎉", fontSize = 46.sp)
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "当前「${activeFilter.label}」队列已审阅完毕！",
                color = Color.White,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 18.sp,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = if (trashedCount > 0) {
                    "回收站中已有 $trashedCount 张待删废片（可释放 ${StorageFormatter.formatSize(trashedBytes)}），立即前往二次确认物理删除吧！"
                } else {
                    "干得漂亮！可切换其他整理专区或重新生成沙盒演示数据继续体验。"
                },
                color = NeonPalette.TextMuted,
                fontSize = 13.sp,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(18.dp))

            if (trashedCount > 0) {
                Button(
                    onClick = onOpenTrash,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = NeonPalette.PurgeRose),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "🗑️ 前往回收站彻底释放 ${StorageFormatter.formatSize(trashedBytes)}",
                        color = Color.White,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (activeFilter != FilterMode.MONTH) {
                    OutlinedButton(
                        onClick = onResetFilter,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, NeonPalette.ElectricViolet)
                    ) {
                        Text("📅 查看全部月份", color = NeonPalette.TextSecondary, fontSize = 12.sp)
                    }
                }
                if (isSandboxMode) {
                    OutlinedButton(
                        onClick = onReloadSandbox,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, NeonPalette.CyberCyan)
                    ) {
                        Text("🧪 重置沙盒演示", color = NeonPalette.CyberCyan, fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

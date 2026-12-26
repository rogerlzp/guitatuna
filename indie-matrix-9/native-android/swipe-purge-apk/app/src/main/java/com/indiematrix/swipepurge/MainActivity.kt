package com.indiematrix.swipepurge

import android.Manifest
import android.app.Activity
import android.app.RecoverableSecurityException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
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
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.annotation.OptIn
import androidx.core.content.ContextCompat
import androidx.media3.common.util.UnstableApi
import com.indiematrix.swipepurge.data.MediaIndexMigrations
import com.indiematrix.swipepurge.data.MediaIndexRepository
import com.indiematrix.swipepurge.data.PurgeAuditLogEntity
import com.indiematrix.swipepurge.engine.ExactDuplicateDetector
import com.indiematrix.swipepurge.engine.ImageAnalyzer
import com.indiematrix.swipepurge.engine.MediaSourceClassifier
import com.indiematrix.swipepurge.engine.MediaStoreScanner
import com.indiematrix.swipepurge.engine.MotionPhotoStripper
import com.indiematrix.swipepurge.engine.PreferenceLearner
import com.indiematrix.swipepurge.engine.VideoCompressResult
import com.indiematrix.swipepurge.engine.VideoIntelligenceEngine
import com.indiematrix.swipepurge.model.ActivePurgeBatch
import com.indiematrix.swipepurge.model.FilterMode
import com.indiematrix.swipepurge.model.GalleryAccessMode
import com.indiematrix.swipepurge.model.GalleryPermissionState
import com.indiematrix.swipepurge.model.MediaSourceBucket
import com.indiematrix.swipepurge.model.MediaType
import com.indiematrix.swipepurge.model.OcrShieldState
import com.indiematrix.swipepurge.model.PhotoItem
import com.indiematrix.swipepurge.model.PhotoStatus
import com.indiematrix.swipepurge.model.PurgeBatchCoordinator
import com.indiematrix.swipepurge.model.PurgeBattleReport
import com.indiematrix.swipepurge.model.PurgeMode
import com.indiematrix.swipepurge.model.StorageFormatter
import com.indiematrix.swipepurge.model.SwipeActionType
import com.indiematrix.swipepurge.model.SwipeHistoryRecord
import com.indiematrix.swipepurge.model.SwipePurgeQueueSelector
import com.indiematrix.swipepurge.model.decideResumePermissionAction
import com.indiematrix.swipepurge.model.evaluateGalleryPermissionState
import com.indiematrix.swipepurge.model.filterSafeBatchTrashCandidates
import com.indiematrix.swipepurge.reminder.DeepIndexScheduler
import com.indiematrix.swipepurge.reminder.OnThisDayReminderWorker
import com.indiematrix.swipepurge.reminder.ReminderScheduler
import com.indiematrix.swipepurge.ui.components.AboutAndSupportDialog
import com.indiematrix.swipepurge.ui.components.BurstCompareWorkspace
import com.indiematrix.swipepurge.ui.components.ExactDuplicateWorkspace
import com.indiematrix.swipepurge.ui.components.OfflineSearchDialog
import com.indiematrix.swipepurge.ui.components.OnboardingScreen
import com.indiematrix.swipepurge.ui.components.PhotoInspectDialog
import com.indiematrix.swipepurge.ui.components.PurgeAuditDialog
import com.indiematrix.swipepurge.ui.components.PurgeBattleReportDialog
import com.indiematrix.swipepurge.ui.components.ReminderSettingsDialog
import com.indiematrix.swipepurge.ui.components.SwipeCardDeck
import com.indiematrix.swipepurge.ui.components.TrashBinScreen
import com.indiematrix.swipepurge.ui.components.VideoCompressDialog
import com.indiematrix.swipepurge.ui.theme.NeonPalette
import com.indiematrix.swipepurge.ui.theme.SwipePurgeTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {
    private val openOnThisDaySignal = mutableLongStateOf(0L)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (intent?.getBooleanExtra(OnThisDayReminderWorker.EXTRA_OPEN_ON_THIS_DAY, false) == true) {
            openOnThisDaySignal.longValue = System.nanoTime()
        }
        enableEdgeToEdge()
        setContent {
            SwipePurgeTheme {
                SwipePurgeRootApp(openOnThisDaySignal = openOnThisDaySignal.longValue)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(OnThisDayReminderWorker.EXTRA_OPEN_ON_THIS_DAY, false)) {
            openOnThisDaySignal.longValue = System.nanoTime()
        }
    }
}

private const val PREFS_NAME = "swipe_purge_native_prefs"
private const val KEY_ONBOARDING_DONE = "onboarding_done"
private const val KEY_CUMULATIVE_FREED = "cumulative_freed_bytes"
private const val KEY_REMINDER_ENABLED = "on_this_day_reminder_enabled"
private const val KEY_MOTION_PHOTO_BETA = "motion_photo_beta_enabled"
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

private fun getGalleryPermissionState(context: Context): GalleryPermissionState {
    val imgOk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_IMAGES) == PackageManager.PERMISSION_GRANTED
    } else false
    val vidOk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_VIDEO) == PackageManager.PERMISSION_GRANTED
    } else false
    val partialOk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) == PackageManager.PERMISSION_GRANTED
    } else false
    val legacyOk = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
    return evaluateGalleryPermissionState(
        sdkInt = Build.VERSION.SDK_INT,
        imgGranted = imgOk,
        vidGranted = vidOk,
        partialGranted = partialOk,
        legacyStorageGranted = legacyOk
    )
}

private fun hasGalleryReadPermission(context: Context): Boolean {
    return getGalleryPermissionState(context).hasAnyAccess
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

@OptIn(UnstableApi::class)
@Composable
fun SwipePurgeRootApp(openOnThisDaySignal: Long = 0L) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val prefs = remember { context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) }
    val indexRepo = remember { MediaIndexRepository(context.applicationContext) }
    val supportsSafeTrash = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R

    var showOnboarding by remember {
        mutableStateOf(!prefs.getBoolean(KEY_ONBOARDING_DONE, false))
    }
    var permissionState by remember {
        mutableStateOf(getGalleryPermissionState(context))
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    var cumulativeFreedBytes by remember {
        mutableLongStateOf(prefs.getLong(KEY_CUMULATIVE_FREED, 0L))
    }

    var deviceStorage by remember { mutableStateOf(MediaStoreScanner.queryDeviceStorage()) }
    var isSandboxMode by remember { mutableStateOf(false) }
    var isScanning by remember { mutableStateOf(false) }
    var isIndexingInBackground by remember { mutableStateOf(false) }
    var scanProgress by remember { mutableFloatStateOf(0f) }
    var indexProgress by remember { mutableFloatStateOf(0f) }
    var indexStatusText by remember { mutableStateOf("") }
    var scanStatusText by remember { mutableStateOf("准备扫描相册与视频...") }
    var bannerHint by remember { mutableStateOf<String?>(null) }
    var activeScanJob by remember { mutableStateOf<Job?>(null) }

    var photos by remember { mutableStateOf<List<PhotoItem>>(emptyList()) }
    val historyStack = remember { mutableStateListOf<List<SwipeHistoryRecord>>() }

    var activeFilter by remember { mutableStateOf(FilterMode.WEEKLY_INBOX) }
    var selectedYearMonth by remember { mutableStateOf<String?>(null) } // null = 全部月份
    var selectedSourceBucket by remember { mutableStateOf<MediaSourceBucket?>(null) }
    var filterOnThisDayOnly by remember { mutableStateOf(false) }
    var showTrashScreen by remember { mutableStateOf(false) }
    var purgeMode by remember { mutableStateOf(PurgeMode.SAFE_TRASH_30D) }
    var lastLaunchedPurgeMode by remember { mutableStateOf(PurgeMode.SAFE_TRASH_30D) }
    var activePurgeBatch by remember { mutableStateOf<ActivePurgeBatch?>(null) }
    var showAuditLogDialog by remember { mutableStateOf(false) }
    var auditLogs by remember { mutableStateOf<List<PurgeAuditLogEntity>>(emptyList()) }
    var motionPhotoBetaEnabled by remember {
        mutableStateOf(prefs.getBoolean(KEY_MOTION_PHOTO_BETA, false))
    }

    var programmaticSwipe by remember { mutableStateOf<Pair<Long, SwipeActionType>?>(null) }
    var inspectedPhoto by remember { mutableStateOf<PhotoItem?>(null) }
    var compressTargetVideo by remember { mutableStateOf<PhotoItem?>(null) }
    var showAboutDialog by remember { mutableStateOf(false) }
    var showSearchDialog by remember { mutableStateOf(false) }
    var searchAnchorPhoto by remember { mutableStateOf<PhotoItem?>(null) }
    var dismissedPrefIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var battleReport by remember { mutableStateOf<PurgeBattleReport?>(null) }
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
    var pendingNotificationAction by remember { mutableStateOf<(() -> Unit)?>(null) }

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

    androidx.compose.runtime.LaunchedEffect(openOnThisDaySignal) {
        if (openOnThisDaySignal > 0L) {
            showTrashScreen = false
            activeFilter = FilterMode.MONTH
            selectedYearMonth = null
            filterOnThisDayOnly = true
            bannerHint = "✨ 已直达「历史上的今天」回忆时光机"
        }
    }

    // Holds IDs awaiting Android OS createTrashRequest / createDeleteRequest confirmation
    var pendingDeletePhotoIds by remember { mutableStateOf<Set<String>>(emptySet()) }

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
            scanStatusText = "正在加载 30 项沙盒演示（含完全重复副本与大视频）..."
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

    fun launchRealGalleryScan() {
        activeScanJob?.cancel()
        activeScanJob = scope.launch {
            val perm = getGalleryPermissionState(context)
            permissionState = perm
            if (!perm.hasAnyAccess) {
                isScanning = false
                launchSandbox24Analysis("⚠️ 未授予媒体读取权限，已进入沙盒演示模式（可随时在顶部重新授权）")
                return@launch
            }
            isScanning = true
            isIndexingInBackground = false
            isSandboxMode = false
            scanProgress = 0.05f
            scanStatusText = "正在高速索引系统相册与视频元数据..."
            historyStack.clear()
            selectedYearMonth = null
            filterOnThisDayOnly = false

            val scanRes = MediaStoreScanner.scanSystemGalleryWithMeta(
                context = context,
                scanImages = perm.canReadImages,
                scanVideos = perm.canReadVideos,
                maxImages = 4000,
                maxVideos = 1000
            )
            if (scanRes.items.isEmpty()) {
                isScanning = false
                val emptyMsg = when {
                    scanRes.imageQueryFailed || scanRes.videoQueryFailed ->
                        "⚠️ 媒体库读取失败（请检查系统权限），已暂切至沙盒演示"
                    perm.mode == GalleryAccessMode.PARTIAL_USER_SELECTED ->
                        "当前已选部分媒体为空，可点顶部添加更多或先体验沙盒"
                    perm.mode == GalleryAccessMode.FULL_IMAGES_PARTIAL_VIDEOS ->
                        "当前可读取全部图片与部分视频，但未读到媒体，可补充完整视频权限或体验沙盒"
                    perm.mode == GalleryAccessMode.FULL_VIDEOS_PARTIAL_IMAGES ->
                        "当前可读取全部视频与部分图片，但未读到媒体，可补充完整图片权限或体验沙盒"
                    perm.mode == GalleryAccessMode.IMAGES_ONLY ->
                        "当前仅授权图片且未读到照片，可补充视频权限或体验沙盒"
                    perm.mode == GalleryAccessMode.VIDEOS_ONLY ->
                        "当前仅授权视频且未读到视频，可补充图片权限或体验沙盒"
                    else ->
                        "📱 系统相册当前为空，已自动切换至沙盒演示模式！"
                }
                launchSandbox24Analysis(emptyMsg)
                return@launch
            }

            // SP-04 P1: ONLY prune stale Room rows when FULL permission + un-truncated scan + no query error
            val allowPruneImages = MediaIndexMigrations.shouldPruneCollection(
                isFullPermission = perm.hasFullImages,
                hasMore = scanRes.hasMoreImages,
                queryFailed = scanRes.imageQueryFailed
            )
            val allowPruneVideos = MediaIndexMigrations.shouldPruneCollection(
                isFullPermission = perm.hasFullVideos,
                hasMore = scanRes.hasMoreVideos,
                queryFailed = scanRes.videoQueryFailed
            )
            val merged = indexRepo.mergeWithCache(
                rawItems = scanRes.items,
                isSandbox = false,
                allowPruneImages = allowPruneImages,
                allowPruneVideos = allowPruneVideos
            )
            val initialPrepared = withContext(Dispatchers.Default) {
                VideoIntelligenceEngine.groupVisualDuplicateVideos(
                    ImageAnalyzer.clusterSimilarBursts(ExactDuplicateDetector.groupExactDuplicates(merged))
                )
            }
            photos = initialPrepared
            dismissedPrefIds = emptySet()
            DeepIndexScheduler.scheduleChargingIdleIndex(context)
            activeFilter = SwipePurgeQueueSelector.chooseInitialFilterMode(initialPrepared)
            isScanning = false

            val unanalyzedCount = initialPrepared.count { !it.analyzed && it.mediaType == MediaType.IMAGE }
            val restoredDone = initialPrepared.count { it.status != PhotoStatus.PENDING }
            val scopePrefix = when (perm.mode) {
                GalleryAccessMode.FULL_ALL -> ""
                else -> "（${perm.summaryLabel.substringBefore(" ·")}）"
            }
            val truncSuffix = if (scanRes.hasMoreImages || scanRes.hasMoreVideos) " · 其余由后台分页续扫" else ""
            bannerHint = if (unanalyzedCount == 0) {
                "✅ 秒开缓存命中 ${initialPrepared.size} 项$scopePrefix（恢复 $restoredDone 项决策）$truncSuffix"
            } else {
                "⚡ 已秒出首屏 ${initialPrepared.size} 项$scopePrefix · 后台校验重复与指纹$truncSuffix"
            }

            // Stage 0-2 exact byte duplicate SHA-256 check in background
            val (dupUpdated, dupDelta) = ExactDuplicateDetector.detectExactDuplicates(context, initialPrepared)
            if (dupDelta.isNotEmpty()) {
                indexRepo.persistAnalysis(dupDelta)
                mergeAnalyzedBatchPreservingUserDecisions(dupUpdated)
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

    DisposableEffect(lifecycleOwner) {
        var returnedFromBackground = false
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> {
                    returnedFromBackground = true
                }
                Lifecycle.Event.ON_RESUME -> {
                    val wasBackgrounded = returnedFromBackground
                    returnedFromBackground = false
                    val prev = permissionState
                    val latest = getGalleryPermissionState(context)
                    if (latest != prev) {
                        permissionState = latest
                    }
                    val action = decideResumePermissionAction(
                        prev = prev,
                        latest = latest,
                        returnedFromBackground = wasBackgrounded,
                        inRealGalleryUi = !showOnboarding && !isSandboxMode
                    )
                    if (action.shouldResetCursors) {
                        scope.launch { indexRepo.resetCursors() }
                    }
                    if (action.shouldRescanGallery && !isScanning) {
                        launchRealGalleryScan()
                    } else if (action.shouldFallbackToSandbox) {
                        launchSandbox24Analysis("⚠️ 系统相册权限已被撤销，已自动切回沙盒演示模式")
                    }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { _ ->
        val updatedState = getGalleryPermissionState(context)
        permissionState = updatedState
        scope.launch { indexRepo.resetCursors() }
        prefs.edit().putBoolean(KEY_ONBOARDING_DONE, true).apply()
        showOnboarding = false
        if (updatedState.hasAnyAccess) {
            launchRealGalleryScan()
        } else {
            launchSandbox24Analysis("⚠️ 未授予相册读取权限，已开启沙盒演示模式（顶部可随时重新授权）")
        }
    }

    fun finalizePurgedItems(deletedIds: Set<String>, isSystemPhysical: Boolean) {
        if (deletedIds.isEmpty()) return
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
        pendingDeletePhotoIds = emptySet()
        deviceStorage = MediaStoreScanner.queryDeviceStorage()
        scope.launch { indexRepo.removePurged(deletedIds) }

        if (photos.none { it.status == PhotoStatus.TRASHED }) {
            showTrashScreen = false
        }

        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        val nowStr = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date())
        battleReport = PurgeBattleReport(
            purgedCount = purgedItems.size,
            freedBytes = freedNow,
            cumulativeFreedBytes = newCumulative,
            reviewedCount = maxOf(reviewedTotal, purgedItems.size),
            favoriteCount = favCount,
            isSystemPhysicalPurge = isSystemPhysical,
            timestampLabel = nowStr,
            purgeMode = lastLaunchedPurgeMode,
            videoCount = purgedVideoCount
        )
    }

    // Android 11+ (API 30) MediaStore.createTrashRequest / createDeleteRequest & API 29 RecoverableSecurityException callback
    val deleteIntentSenderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        val batch = activePurgeBatch
        activePurgeBatch = null
        if (result.resultCode == Activity.RESULT_OK) {
            val targetIds = batch?.itemIds ?: pendingDeletePhotoIds
            if (batch != null) {
                val finalStatus = if (batch.mode == PurgeMode.SAFE_TRASH_30D) {
                    PurgeBatchCoordinator.STATUS_CONFIRMED_TRASHED
                } else {
                    PurgeBatchCoordinator.STATUS_CONFIRMED_DELETED
                }
                val confirmedBytes = photos.filter { targetIds.contains(it.id) }.sumOf { it.sizeBytes }
                scope.launch {
                    indexRepo.finalizeAuditLog(
                        correlationId = batch.correlationId,
                        status = finalStatus,
                        confirmedCount = targetIds.size,
                        confirmedTrashedBytes = confirmedBytes,
                        note = if (batch.mode == PurgeMode.SAFE_TRASH_30D) {
                            "清空系统回收站后才会实际释放磁盘空间"
                        } else {
                            "用户已在系统弹窗确认永久删除"
                        }
                    )
                }
            }
            finalizePurgedItems(targetIds, isSystemPhysical = true)
        } else {
            if (batch != null) {
                scope.launch {
                    indexRepo.finalizeAuditLog(
                        correlationId = batch.correlationId,
                        status = PurgeBatchCoordinator.STATUS_CANCELLED,
                        confirmedCount = 0,
                        confirmedTrashedBytes = 0L,
                        note = "用户取消系统确认弹窗，未改动文件"
                    )
                }
            }
            pendingDeletePhotoIds = emptySet()
            bannerHint = "已取消系统删除确认，照片仍安全保留在待删回收站中"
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

    // Derived metrics & filtered deck
    val trashedPhotos = remember(photos) {
        photos.filter { it.status == PhotoStatus.TRASHED }
    }
    val pendingTrashBytes = remember(trashedPhotos) {
        trashedPhotos.sumOf { it.sizeBytes }
    }
    val animatedFreedMb by animateFloatAsState(
        targetValue = (pendingTrashBytes.toDouble() / (1024.0 * 1024.0)).toFloat(),
        animationSpec = tween(380),
        label = "freed_mb_counter"
    )

    val monthBuckets = remember(photos) {
        MediaStoreScanner.groupPhotosByMonth(photos)
    }

    val onThisDayItems = remember(photos) {
        MediaStoreScanner.filterOnThisDay(photos)
    }

    val preferenceRec = remember(photos, dismissedPrefIds) {
        PreferenceLearner.recommendSimilarJunk(photos, dismissedPrefIds)
    }

    val sourceBucketStats = remember(photos) {
        MediaSourceClassifier.summarizeSources(photos)
    }

    val filteredDeck = remember(photos, activeFilter, selectedYearMonth, selectedSourceBucket, filterOnThisDayOnly) {
        SwipePurgeQueueSelector.selectVisibleQueue(
            photos = photos,
            activeFilter = activeFilter,
            selectedYearMonth = selectedYearMonth,
            selectedSourceBucket = selectedSourceBucket,
            filterOnThisDayOnly = filterOnThisDayOnly
        )
    }

    fun applySwipeDecision(photo: PhotoItem, action: SwipeActionType) {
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
        photos = photos.map {
            if (it.id == photo.id) it.copy(status = targetStatus, checkedInTrash = true) else it
        }
        scope.launch { indexRepo.persistDecision(photo, targetStatus) }

        if (action == SwipeActionType.DELETE_LEFT && photo.isProtectedDoc) {
            bannerHint = "🛡️ 注意：该截屏含重要文档（${photo.protectedReason}），已在回收站标记护盾，随时可恢复"
        }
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
                val restored = item.copy(status = prev)
                changedItems.add(restored)
                restored
            } else {
                item
            }
        }
        scope.launch {
            changedItems.forEach { indexRepo.persistDecision(it, it.status) }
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
        val filtered = filterSafeBatchTrashCandidates(candidates)
        val safeCandidates = filtered.safeCandidates
        if (safeCandidates.isEmpty()) {
            if (filtered.totalBlockedCount > 0) {
                bannerHint = "🛡️ 已拦截 ${filtered.totalBlockedCount} 项受保护或 OCR 未明内容，未移入待删回收站"
            }
            return
        }
        val ids = safeCandidates.map { it.id }.toSet()
        historyStack.add(safeCandidates.map { SwipeHistoryRecord(it.id, it.status, PhotoStatus.TRASHED) })
        photos = photos.map {
            if (ids.contains(it.id)) it.copy(status = PhotoStatus.TRASHED, checkedInTrash = true) else it
        }
        scope.launch { indexRepo.persistBatchDecisions(safeCandidates, PhotoStatus.TRASHED) }
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        val skippedSuffix = if (filtered.totalBlockedCount > 0) {
            "（已自动跳过 ${filtered.totalBlockedCount} 项受保护/OCR 未明项）"
        } else {
            ""
        }
        bannerHint = "⚡ 已将 ${safeCandidates.size} 项${label}一键移入待删回收站！$skippedSuffix"
    }

    fun executePhysicalPurgeFromTrash(mode: PurgeMode, overrideTargets: List<PhotoItem>? = null) {
        val checked = overrideTargets ?: trashedPhotos.filter { it.checkedInTrash }
        if (checked.isEmpty()) return

        lastLaunchedPurgeMode = mode
        val checkedIds = checked.map { it.id }.toSet()
        val realMediaUris: List<Uri> = checked.mapNotNull { item ->
            if (!item.isSandbox) item.contentUri else null
        }

        // Pure sandbox mode: simulate instant reclaim + show report
        if (realMediaUris.isEmpty()) {
            finalizePurgedItems(checkedIds, isSystemPhysical = false)
            return
        }

        // Android 11+ (API 30+): Default SAFE_TRASH_30D uses createTrashRequest (reversible 30 days!)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val (batch, rejectReason) = PurgeBatchCoordinator.tryBeginBatch(
                currentActive = activePurgeBatch,
                targets = checked,
                mode = mode,
                nowMs = System.currentTimeMillis(),
                uuidProvider = { java.util.UUID.randomUUID().toString() }
            )
            if (batch == null) {
                bannerHint = rejectReason ?: "已有待确认的回收站请求正在进行"
                return
            }
            activePurgeBatch = batch
            val auditEntry = PurgeAuditLogEntity(
                correlationId = batch.correlationId,
                createdAtMs = batch.createdAtMs,
                updatedAtMs = batch.createdAtMs,
                actionType = mode.name,
                status = PurgeBatchCoordinator.STATUS_REQUESTED,
                requestedCount = checked.size,
                confirmedCount = 0,
                requestedBytes = batch.requestedBytes,
                confirmedTrashedBytes = 0L,
                sourceSummary = batch.sourceSummary
            )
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
                pendingDeletePhotoIds = checkedIds
                scope.launch { indexRepo.recordAuditRequested(auditEntry) }
                deleteIntentSenderLauncher.launch(
                    IntentSenderRequest.Builder(pendingIntent.intentSender).build()
                )
            } catch (e: Throwable) {
                activePurgeBatch = null
                scope.launch {
                    indexRepo.recordAuditRequested(
                        auditEntry.copy(
                            status = PurgeBatchCoordinator.STATUS_FAILED,
                            note = e.localizedMessage?.take(120) ?: "拉起系统弹窗失败"
                        )
                    )
                }
                bannerHint = "拉起系统删除/回收站授权失败：${e.localizedMessage ?: "请检查相册权限"}"
            }
        } else {
            // Android 7.0 ~ 10 (API 24 ~ 29): ContentResolver.delete fallback with API 29 RecoverableSecurityException support
            scope.launch {
                val deletedIds = mutableSetOf<String>()
                var recoverableSender: android.content.IntentSender? = null

                withContext(Dispatchers.IO) {
                    for (item in checked) {
                        if (item.isSandbox || item.contentUri == null) {
                            deletedIds.add(item.id)
                            continue
                        }
                        try {
                            val rows = context.contentResolver.delete(item.contentUri, null, null)
                            if (rows > 0) {
                                deletedIds.add(item.id)
                            }
                        } catch (secEx: SecurityException) {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                                secEx is RecoverableSecurityException
                            ) {
                                recoverableSender = secEx.userAction.actionIntent.intentSender
                                break
                            }
                        } catch (_: Throwable) {
                            // Ignore individual failed item
                        }
                    }
                }

                val sender = recoverableSender
                if (sender != null) {
                    pendingDeletePhotoIds = checkedIds
                    deleteIntentSenderLauncher.launch(
                        IntentSenderRequest.Builder(sender).build()
                    )
                } else if (deletedIds.isNotEmpty()) {
                    finalizePurgedItems(deletedIds, isSystemPhysical = true)
                } else {
                    bannerHint = "系统拒绝物理删除请求，请确认已授予存储权限"
                }
            }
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
                                text = "🔒端侧AI",
                                color = NeonPalette.KeepEmerald,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    Text(
                        text = "SwipePurge v4.0 · 端侧 AI 纯净版",
                        color = NeonPalette.TextMuted,
                        fontSize = 10.sp
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                // Honest 30-day Trash Audit Log Button (Room v8)
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(NeonPalette.CardElevated)
                        .border(1.dp, NeonPalette.CardBorder, CircleShape)
                        .clickable {
                            scope.launch {
                                auditLogs = indexRepo.getRecentAuditLogs(100)
                                showAuditLogDialog = true
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(text = "📋", fontSize = 13.sp)
                }

                // Daily "On This Day" WorkManager Reminder Settings Button
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(NeonPalette.CardElevated)
                        .border(
                            1.dp,
                            if (reminderEnabled) NeonPalette.KeepEmerald else NeonPalette.CardBorder,
                            CircleShape
                        )
                        .clickable { showReminderDialog = true },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (reminderEnabled) "🔔" else "🔕",
                        fontSize = 13.sp
                    )
                }

                // One-tap toggle between Real System Gallery & 24-Photo Sandbox
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(NeonPalette.CardElevated)
                        .border(
                            1.dp,
                            if (isSandboxMode) NeonPalette.CyberCyan else NeonPalette.KeepEmerald,
                            CircleShape
                        )
                        .clickable {
                            if (isSandboxMode) {
                                if (hasGalleryReadPermission(context)) {
                                    launchRealGalleryScan()
                                } else {
                                    permissionLauncher.launch(requiredGalleryPermissions())
                                }
                            } else {
                                launchSandbox24Analysis()
                            }
                        }
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = if (isSandboxMode) "📱 切真机相册" else "🧪 沙盒演示",
                        color = if (isSandboxMode) NeonPalette.CyberCyan else NeonPalette.KeepEmerald,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                // Calm Offline Search Button (OCR + Visual Similarity)
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(NeonPalette.CardElevated)
                        .border(1.dp, NeonPalette.CardBorder, CircleShape)
                        .clickable {
                            searchAnchorPhoto = null
                            showSearchDialog = true
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "🔍",
                        fontSize = 12.sp
                    )
                }

                // Calm About & Support Button (core cleanup 100% free forever)
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(NeonPalette.CardElevated)
                        .border(1.dp, NeonPalette.CardBorder, CircleShape)
                        .clickable { showAboutDialog = true },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "ℹ️",
                        fontSize = 13.sp
                    )
                }
            }
        }

        // 2. Live Estimated Space Freed Dashboard + Pending Trash Entry
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = NeonPalette.DeepSurface,
            border = BorderStroke(1.dp, NeonPalette.CardBorder),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 4.dp)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "预计释放空间",
                            color = NeonPalette.TextMuted,
                            fontSize = 11.sp
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        val isLimitedReal = !isSandboxMode && permissionState.mode != GalleryAccessMode.FULL_ALL
                        Text(
                            text = if (isLimitedReal) permissionState.summaryLabel else "♾️ 全部免费不限次",
                            color = if (isLimitedReal) NeonPalette.CyberCyan else NeonPalette.TextSecondary,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = if (isLimitedReal) {
                                Modifier.clickable { permissionLauncher.launch(requiredGalleryPermissions()) }
                            } else {
                                Modifier
                            }
                        )
                    }
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            text = String.format(Locale.US, "+%.1f", animatedFreedMb),
                            color = if (pendingTrashBytes > 0L) NeonPalette.PurgeRose else Color.White,
                            fontSize = 26.sp,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.alignByBaseline()
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "MB 待删",
                            color = NeonPalette.TextMuted,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.alignByBaseline()
                        )
                        if (cumulativeFreedBytes > 0L) {
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "(已物理释放 ${StorageFormatter.formatSize(cumulativeFreedBytes)})",
                                color = NeonPalette.KeepEmerald,
                                fontSize = 10.sp,
                                modifier = Modifier.alignByBaseline()
                            )
                        }
                    }
                }

                Button(
                    onClick = { showTrashScreen = !showTrashScreen },
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (trashedPhotos.isNotEmpty()) NeonPalette.PurgeRose else NeonPalette.CardElevated
                    ),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = "🗑️ 回收站 (${trashedPhotos.size})",
                        color = Color.White,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 13.sp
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
                    photos = photos.map {
                        if (it.id == id) it.copy(checkedInTrash = !it.checkedInTrash) else it
                    }
                },
                onSelectAllToggle = {
                    val allChecked = trashedPhotos.all { it.checkedInTrash }
                    photos = photos.map {
                        if (it.status == PhotoStatus.TRASHED) it.copy(checkedInTrash = !allChecked) else it
                    }
                },
                onRestorePhoto = { id ->
                    val target = photos.find { it.id == id }
                    photos = photos.map {
                        if (it.id == id) it.copy(status = PhotoStatus.PENDING) else it
                    }
                    if (target != null) {
                        scope.launch { indexRepo.persistDecision(target, PhotoStatus.PENDING) }
                    }
                },
                onCloseBackToSwipe = { showTrashScreen = false },
                onConfirmPhysicalPurge = { executePhysicalPurgeFromTrash(purgeMode) },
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
                    val count = when (mode) {
                        FilterMode.WEEKLY_INBOX -> {
                            val now = System.currentTimeMillis()
                            photos.count { it.status == PhotoStatus.PENDING && SwipePurgeQueueSelector.isInWeeklyInbox(it, now) }
                        }
                        FilterMode.SOURCE_TRIAGE -> {
                            val nonCam = photos.count { it.status == PhotoStatus.PENDING && it.sourceBucket != MediaSourceBucket.CAMERA }
                            if (nonCam > 0) nonCam else photos.count { it.status == PhotoStatus.PENDING }
                        }
                        FilterMode.EXACT_DUP -> photos.count { it.status == PhotoStatus.PENDING && it.duplicateGroupId != null }
                        FilterMode.LARGE_VIDEO -> photos.count {
                            it.status == PhotoStatus.PENDING &&
                                (it.mediaType == MediaType.VIDEO || it.sizeBytes >= ImageAnalyzer.LARGE_FILE_THRESHOLD_BYTES)
                        }
                        FilterMode.MONTH -> photos.count { it.status == PhotoStatus.PENDING }
                        FilterMode.SIMILAR -> photos.count { it.status == PhotoStatus.PENDING && it.similarGroupId != null }
                        FilterMode.BLURRY -> photos.count { it.status == PhotoStatus.PENDING && it.isBlurry }
                        FilterMode.SCREENSHOT -> photos.count { it.status == PhotoStatus.PENDING && it.isScreenshot }
                        FilterMode.FAVORITE -> photos.count { it.status == PhotoStatus.FAVORITE }
                    }
                    val active = activeFilter == mode
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(
                                if (active) NeonPalette.ElectricViolet else NeonPalette.CardSurface
                            )
                            .border(
                                1.dp,
                                if (active) NeonPalette.NeonPurple else NeonPalette.CardBorder,
                                CircleShape
                            )
                            .clickable { activeFilter = mode }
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
                FilterMode.WEEKLY_INBOX, FilterMode.SOURCE_TRIAGE -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 2.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = if (activeFilter == FilterMode.WEEKLY_INBOX) {
                                "📥 本周入库微任务（按入库时间筛选，优先大文件 · 仅统计当前可访问媒体）"
                            } else {
                                "🗂️ 基于相册目录识别（仅只读筛选，不自动删除 · 仅统计当前可访问媒体）"
                            },
                            color = NeonPalette.TextMuted,
                            fontSize = 10.5.sp
                        )
                        if (activeFilter == FilterMode.WEEKLY_INBOX && filteredDeck.isNotEmpty()) {
                            filteredDeck.firstOrNull()?.let { top ->
                                if (SwipePurgeQueueSelector.isAddedDateDifferentFromTaken(top)) {
                                    Text(
                                        text = "💡 当前卡片入库于本周 · 拍摄于 ${top.dateFormatted}",
                                        color = NeonPalette.CyberCyan,
                                        fontSize = 10.5.sp
                                    )
                                }
                            }
                        }
                        if (sourceBucketStats.isNotEmpty()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                val allActive = selectedSourceBucket == null
                                Box(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(if (allActive) NeonPalette.CyberCyan.copy(alpha = 0.2f) else NeonPalette.CardSurface)
                                        .border(1.dp, if (allActive) NeonPalette.CyberCyan else NeonPalette.CardBorder, CircleShape)
                                        .clickable { selectedSourceBucket = null }
                                        .padding(horizontal = 10.dp, vertical = 4.dp)
                                ) {
                                    Text(
                                        text = "全部来源",
                                        color = if (allActive) NeonPalette.CyberCyan else NeonPalette.TextMuted,
                                        fontSize = 11.sp
                                    )
                                }
                                sourceBucketStats.forEach { stat ->
                                    val isSel = selectedSourceBucket == stat.bucket
                                    Box(
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(if (isSel) NeonPalette.CyberCyan.copy(alpha = 0.2f) else NeonPalette.CardSurface)
                                            .border(1.dp, if (isSel) NeonPalette.CyberCyan else NeonPalette.CardBorder, CircleShape)
                                            .clickable { selectedSourceBucket = if (isSel) null else stat.bucket }
                                            .padding(horizontal = 10.dp, vertical = 4.dp)
                                    ) {
                                        Text(
                                            text = "${stat.bucket.emoji} ${stat.bucket.label} ${stat.pendingCount} (${StorageFormatter.formatSize(stat.totalBytes)})",
                                            color = if (isSel) NeonPalette.CyberCyan else NeonPalette.TextSecondary,
                                            fontSize = 11.sp
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                FilterMode.EXACT_DUP -> Unit

                FilterMode.LARGE_VIDEO -> {
                    val totalLargeBytes = filteredDeck.sumOf { it.sizeBytes }
                    val confirmedDupGroups = filteredDeck
                        .filter { it.mediaType == MediaType.VIDEO && it.videoDupGroupId != null }
                        .groupBy { it.videoDupGroupId!! }
                    val confirmedNonCanonicalDupIds = confirmedDupGroups.values.flatMap { grp ->
                        val canonicalId = VideoIntelligenceEngine.pickCanonicalVideo(grp).id
                        grp.filter { it.id != canonicalId }.map { it.id }
                    }.toSet()
                    val suspectVideos = filteredDeck.filter {
                        it.mediaType == MediaType.VIDEO &&
                            (it.isAccidentalClip || confirmedNonCanonicalDupIds.contains(it.id))
                    }
                    if (suspectVideos.isNotEmpty()) {
                        SmartBatchActionBar(
                            label = "📹 检出 ${suspectVideos.size} 条疑似误录/确认重复副本（已保留原件）",
                            btnText = "移入回收站",
                            onClick = { batchMoveCandidatesToTrash(suspectVideos, "疑似误录/确认重复视频副本") }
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
                                    }
                                )
                            }
                            MonthChip(
                                text = "全部月份 (${photos.count { it.status == PhotoStatus.PENDING }})",
                                selected = !filterOnThisDayOnly && selectedYearMonth == null,
                                onClick = {
                                    filterOnThisDayOnly = false
                                    selectedYearMonth = null
                                }
                            )
                            monthBuckets.forEach { bucket ->
                                val doneMark = if (bucket.pendingCount == 0) "✅ " else ""
                                MonthChip(
                                    text = "$doneMark${bucket.monthLabel} (${bucket.pendingCount}/${bucket.totalCount})",
                                    selected = !filterOnThisDayOnly && selectedYearMonth == bucket.yearMonth,
                                    onClick = {
                                        filterOnThisDayOnly = false
                                        selectedYearMonth = bucket.yearMonth
                                    }
                                )
                            }
                        }
                    }
                }

                FilterMode.SIMILAR -> Unit

                FilterMode.BLURRY -> {
                    if (filteredDeck.isNotEmpty()) {
                        SmartBatchActionBar(
                            label = "🌫️ 拉普拉斯算子检出 ${filteredDeck.size} 张疑似手抖失焦废片",
                            btnText = "⚡ 全部移入待删",
                            onClick = { batchMoveCandidatesToTrash(filteredDeck, "手抖模糊照") }
                        )
                    }
                }

                FilterMode.SCREENSHOT -> {
                    if (filteredDeck.isNotEmpty()) {
                        val expiredSafe = filteredDeck.filter {
                            !it.isBatchCleanBlockedByOcr && it.ocrShieldState == OcrShieldState.DISPOSABLE_EXPIRED
                        }
                        val clearSafe = filteredDeck.filter { !it.isBatchCleanBlockedByOcr }
                        val protectedCount = filteredDeck.count { it.isEffectivelyProtected }
                        val unknownCount = filteredDeck.count { !it.isEffectivelyProtected && it.isBatchCleanBlockedByOcr }
                        val targetBatch = if (expiredSafe.isNotEmpty()) expiredSafe else clearSafe
                        val labelText = when {
                            expiredSafe.isNotEmpty() ->
                                "⏳ 可清 ${expiredSafe.size} 张过期码/券 · 🛡️ 保护 $protectedCount · ❓ 待人工 $unknownCount"
                            clearSafe.isNotEmpty() ->
                                "📱 可清 ${clearSafe.size} 张 · 🛡️ 保护 $protectedCount · ❓ 待人工 $unknownCount"
                            else ->
                                "🛡️ 保护 $protectedCount 张 · ❓ OCR 未明 $unknownCount 张（批量已拦截）"
                        }
                        val btnLabel = when {
                            expiredSafe.isNotEmpty() -> "清过期码"
                            clearSafe.isNotEmpty() -> "清截屏"
                            else -> "人工逐张看"
                        }
                        SmartBatchActionBar(
                            label = labelText,
                            btnText = btnLabel,
                            onClick = {
                                if (targetBatch.isNotEmpty()) {
                                    batchMoveCandidatesToTrash(
                                        targetBatch,
                                        if (expiredSafe.isNotEmpty()) "已过期短命截屏" else "普通截屏（已跳过保护与不确定项）"
                                    )
                                } else {
                                    bannerHint = "🛡️ 已保护敏感凭证及 OCR 不确定截屏，请人工逐张滑动确认或手动锁定"
                                }
                            }
                        )
                    }
                }

                FilterMode.FAVORITE -> Unit
            }

            // Calm On-Device Preference Learner Bar (appears after ≥3 diverse deletions)
            if (!isScanning && activeFilter != FilterMode.EXACT_DUP && preferenceRec != null) {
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
                        text = "🧠 找到 ${preferenceRec.candidates.size} 张与刚清理高度相似（${(preferenceRec.avgSimilarity * 100).toInt()}%）",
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
                                dismissedPrefIds = dismissedPrefIds + preferenceRec.candidates.map { it.id }
                            }
                            .padding(horizontal = 4.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(NeonPalette.KeepEmerald)
                            .clickable {
                                batchMoveCandidatesToTrash(preferenceRec.candidates, "AI 偏好相似项")
                            }
                            .padding(horizontal = 9.dp, vertical = 3.dp)
                    ) {
                        Text("移入待删", color = Color.White, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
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
                                text = "端侧视觉神经网络高速分拣中",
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
                            onOpenTrash = { showTrashScreen = true },
                            onResetFilter = {
                                activeFilter = FilterMode.MONTH
                                selectedYearMonth = null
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
                            onInspectPhoto = { inspectedPhoto = it }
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
                            onInspectPhoto = { inspectedPhoto = it }
                        )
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
                            onCompressVideo = { compressTargetVideo = it }
                        )
                    }
                }
            }

            // 4. Bottom Tantan Action Controls + Undo Button
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "👈 左滑丢入回收站   ·   👆 上滑收藏   ·   👉 右滑保留",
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
                    val deckSwipeEnabled = activeFilter != FilterMode.SIMILAR &&
                        activeFilter != FilterMode.EXACT_DUP &&
                        filteredDeck.isNotEmpty() &&
                        !isScanning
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
                searchAnchorPhoto = anchor
                showSearchDialog = true
            },
            onToggleManualProtect = { target, nextOverride ->
                val updated = target.copy(userProtectionOverride = nextOverride)
                photos = photos.map { if (it.id == target.id) updated else it }
                scope.launch { indexRepo.updateUserProtection(target, nextOverride) }
                bannerHint = if (nextOverride > 0) {
                    "🛡️ 已手动锁定保护，重新扫描与 AI 建议均不会覆盖"
                } else {
                    "🔓 已解除保护锁定"
                }
            },
            motionPhotoBetaEnabled = motionPhotoBetaEnabled,
            onMotionPhotoExported = { src, res ->
                val now = System.currentTimeMillis()
                scope.launch {
                    indexRepo.recordAuditRequested(
                        PurgeAuditLogEntity(
                            correlationId = "motion_${now}_${src.id}",
                            createdAtMs = now,
                            updatedAtMs = now,
                            actionType = "MOTION_PHOTO_STILL_EXPORT",
                            status = PurgeBatchCoordinator.STATUS_EXPORTED_ORIGINAL_KEPT,
                            requestedCount = 1,
                            confirmedCount = 1,
                            requestedBytes = res.originalBytes,
                            confirmedTrashedBytes = 0L,
                            sourceSummary = src.sourceBucket.label,
                            note = "已导出静态副本，节省 ${StorageFormatter.formatSize(res.savedBytes)}，原片完好保留"
                        )
                    )
                }
                bannerHint = "✨ 已导出纯静态图副本（节省 ${StorageFormatter.formatSize(res.savedBytes)}），原片完好保留"
            },
            onDismiss = { inspectedPhoto = null }
        )
    }

    if (showSearchDialog) {
        OfflineSearchDialog(
            photos = photos,
            initialAnchor = searchAnchorPhoto,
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
            permissionState = permissionState,
            onRequestMorePhotos = { permissionLauncher.launch(requiredGalleryPermissions()) },
            onTriggerDeepIndex = {
                if (isSandboxMode) {
                    bannerHint = "🧪 沙盒模式已完成合成特征索引，切回真机相册后将在充电空闲时运行 LiteRT 深度索引"
                } else {
                    DeepIndexScheduler.triggerOneTimeDeepIndex(context)
                    bannerHint = "⚡ 已发起后台深度索引（受温控与内存保护）"
                }
            },
            onOpenAuditLog = {
                scope.launch {
                    auditLogs = indexRepo.getRecentAuditLogs(100)
                    showAuditLogDialog = true
                }
            },
            motionPhotoBetaEnabled = motionPhotoBetaEnabled,
            onToggleMotionPhotoBeta = { enabled ->
                motionPhotoBetaEnabled = enabled
                prefs.edit().putBoolean(KEY_MOTION_PHOTO_BETA, enabled).apply()
                bannerHint = if (enabled) {
                    "🧪 已开启白名单 JPEG 动态照片静态化实验功能（默认不动原片）"
                } else {
                    "已关闭动态照片静态化实验功能"
                }
            },
            onDismiss = { showAboutDialog = false }
        )
    }

    if (showAuditLogDialog) {
        PurgeAuditDialog(
            logs = auditLogs,
            onClearLogs = {
                scope.launch {
                    indexRepo.clearAuditLogs()
                    auditLogs = emptyList()
                }
            },
            onDismiss = { showAuditLogDialog = false }
        )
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
        modifier = Modifier.clickable(enabled = enabled, onClick = onClick)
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
private fun EmptyDeckCardState(
    activeFilter: FilterMode,
    trashedCount: Int,
    trashedBytes: Long,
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
                text = if (activeFilter == FilterMode.WEEKLY_INBOX) {
                    "本周新增已清空！"
                } else {
                    "当前「${activeFilter.label}」队列已审阅完毕！"
                },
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

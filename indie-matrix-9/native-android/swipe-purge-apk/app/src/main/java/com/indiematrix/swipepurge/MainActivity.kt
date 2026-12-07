package com.indiematrix.swipepurge

import android.Manifest
import android.app.Activity
import android.app.RecoverableSecurityException
import android.content.Context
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.indiematrix.swipepurge.engine.ImageAnalyzer
import com.indiematrix.swipepurge.engine.MediaStoreScanner
import com.indiematrix.swipepurge.model.FilterMode
import com.indiematrix.swipepurge.model.PhotoItem
import com.indiematrix.swipepurge.model.PhotoStatus
import com.indiematrix.swipepurge.model.PurgeBattleReport
import com.indiematrix.swipepurge.model.StorageFormatter
import com.indiematrix.swipepurge.model.SwipeActionType
import com.indiematrix.swipepurge.model.SwipeHistoryRecord
import com.indiematrix.swipepurge.ui.components.OnboardingScreen
import com.indiematrix.swipepurge.ui.components.PhotoInspectDialog
import com.indiematrix.swipepurge.ui.components.ProPaywallDialog
import com.indiematrix.swipepurge.ui.components.PurgeBattleReportDialog
import com.indiematrix.swipepurge.ui.components.SwipeCardDeck
import com.indiematrix.swipepurge.ui.components.TrashBinScreen
import com.indiematrix.swipepurge.ui.theme.NeonPalette
import com.indiematrix.swipepurge.ui.theme.SwipePurgeTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            SwipePurgeTheme {
                SwipePurgeRootApp()
            }
        }
    }
}

private const val PREFS_NAME = "swipe_purge_native_prefs"
private const val KEY_ONBOARDING_DONE = "onboarding_done"
private const val KEY_IS_PRO = "is_pro_unlocked"
private const val KEY_FREE_QUOTA = "free_swipe_quota"
private const val KEY_CUMULATIVE_FREED = "cumulative_freed_bytes"

private fun hasGalleryReadPermission(context: Context): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_MEDIA_IMAGES
        ) == PackageManager.PERMISSION_GRANTED
    } else {
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_EXTERNAL_STORAGE
        ) == PackageManager.PERMISSION_GRANTED
    }
}

private fun requiredGalleryPermissions(): Array<String> {
    return when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> {
            arrayOf(Manifest.permission.READ_MEDIA_IMAGES)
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

@Composable
fun SwipePurgeRootApp() {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val prefs = remember { context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) }

    var showOnboarding by remember {
        mutableStateOf(!prefs.getBoolean(KEY_ONBOARDING_DONE, false))
    }
    var isProUnlocked by remember {
        mutableStateOf(prefs.getBoolean(KEY_IS_PRO, false))
    }
    var remainingFreeSwipes by remember {
        mutableIntStateOf(prefs.getInt(KEY_FREE_QUOTA, 25))
    }
    var cumulativeFreedBytes by remember {
        mutableLongStateOf(prefs.getLong(KEY_CUMULATIVE_FREED, 0L))
    }

    var deviceStorage by remember { mutableStateOf(MediaStoreScanner.queryDeviceStorage()) }
    var isSandboxMode by remember { mutableStateOf(false) }
    var isScanning by remember { mutableStateOf(false) }
    var scanProgress by remember { mutableFloatStateOf(0f) }
    var scanStatusText by remember { mutableStateOf("准备扫描相册...") }
    var bannerHint by remember { mutableStateOf<String?>(null) }

    var photos by remember { mutableStateOf<List<PhotoItem>>(emptyList()) }
    val historyStack = remember { mutableStateListOf<SwipeHistoryRecord>() }

    var activeFilter by remember { mutableStateOf(FilterMode.MONTH) }
    var selectedYearMonth by remember { mutableStateOf<String?>(null) } // null = 全部月份
    var showTrashScreen by remember { mutableStateOf(false) }

    var programmaticSwipe by remember { mutableStateOf<Pair<Long, SwipeActionType>?>(null) }
    var inspectedPhoto by remember { mutableStateOf<PhotoItem?>(null) }
    var paywallReason by remember { mutableStateOf<String?>(null) }
    var showPaywall by remember { mutableStateOf(false) }
    var battleReport by remember { mutableStateOf<PurgeBattleReport?>(null) }

    // Holds IDs awaiting Android OS MediaStore.createDeleteRequest confirmation
    var pendingDeletePhotoIds by remember { mutableStateOf<Set<String>>(emptySet()) }

    fun launchSandbox24Analysis(customNotice: String? = null) {
        scope.launch {
            isScanning = true
            isSandboxMode = true
            scanProgress = 0.05f
            scanStatusText = "正在用 Canvas 合成 24 张真实像素演示相册..."
            historyStack.clear()
            selectedYearMonth = null

            val rawSandbox = withContext(Dispatchers.Default) {
                MediaStoreScanner.generateSandbox24Photos()
            }
            val analyzed = ImageAnalyzer.analyzePhotos(
                context = context,
                rawPhotos = rawSandbox,
                onProgress = { cur, total ->
                    scanProgress = cur.toFloat() / total.coerceAtLeast(1).toFloat()
                    scanStatusText = "端侧 9×8 dHash 与拉普拉斯分析中 ($cur/$total)..."
                }
            )
            photos = analyzed
            isScanning = false
            bannerHint = customNotice ?: "🧪 已开启 24 张沙盒像素模式（含连拍组/手抖模糊/截屏真算子识别）"
        }
    }

    fun launchRealGalleryScan() {
        scope.launch {
            isScanning = true
            isSandboxMode = false
            scanProgress = 0.02f
            scanStatusText = "正在高速扫描 Android MediaStore 系统相册..."
            historyStack.clear()
            selectedYearMonth = null

            val rawList = MediaStoreScanner.scanSystemGallery(context, maxScanCount = 360)
            if (rawList.isEmpty()) {
                isScanning = false
                launchSandbox24Analysis("📱 系统相册当前为空，已自动切换至 24 张沙盒像素演练模式！")
                return@launch
            }

            val analyzed = ImageAnalyzer.analyzePhotos(
                context = context,
                rawPhotos = rawList,
                onProgress = { cur, total ->
                    scanProgress = cur.toFloat() / total.coerceAtLeast(1).toFloat()
                    scanStatusText = "端侧计算 64-bit dHash 与清晰度 ($cur/$total)..."
                }
            )
            photos = analyzed
            isScanning = false
            val simCount = analyzed.count { it.similarGroupId != null }
            val blurCount = analyzed.count { it.isBlurry }
            bannerHint = "✅ 已扫描真机 ${analyzed.size} 张照片 · 揪出 $simCount 张连拍相似、$blurCount 张疑似模糊"
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grantMap ->
        val granted = grantMap.values.any { it } || hasGalleryReadPermission(context)
        prefs.edit().putBoolean(KEY_ONBOARDING_DONE, true).apply()
        showOnboarding = false
        if (granted) {
            launchRealGalleryScan()
        } else {
            launchSandbox24Analysis("⚠️ 未授予相册读取权限，已为您开启 24 张沙盒演练模式（顶部可随时重新授权）")
        }
    }

    fun finalizePurgedItems(deletedIds: Set<String>, isSystemPhysical: Boolean) {
        if (deletedIds.isEmpty()) return
        val purgedItems = photos.filter { deletedIds.contains(it.id) }
        val freedNow = purgedItems.sumOf { it.sizeBytes }
        val newCumulative = cumulativeFreedBytes + freedNow
        cumulativeFreedBytes = newCumulative
        prefs.edit().putLong(KEY_CUMULATIVE_FREED, newCumulative).apply()

        val reviewedTotal = photos.count { it.status != PhotoStatus.PENDING }
        val favCount = photos.count { it.status == PhotoStatus.FAVORITE && !deletedIds.contains(it.id) }

        photos = photos.filterNot { deletedIds.contains(it.id) }
        historyStack.removeAll { deletedIds.contains(it.photoId) }
        pendingDeletePhotoIds = emptySet()
        deviceStorage = MediaStoreScanner.queryDeviceStorage()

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
            timestampLabel = nowStr
        )
    }

    // Android 11+ (API 30) MediaStore.createDeleteRequest & API 29 RecoverableSecurityException callback
    val deleteIntentSenderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            finalizePurgedItems(pendingDeletePhotoIds, isSystemPhysical = true)
        } else {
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

    val filteredDeck = remember(photos, activeFilter, selectedYearMonth) {
        photos.filter { item ->
            when (activeFilter) {
                FilterMode.MONTH -> {
                    item.status == PhotoStatus.PENDING &&
                        (selectedYearMonth == null || item.yearMonth == selectedYearMonth)
                }
                FilterMode.SIMILAR -> {
                    item.status == PhotoStatus.PENDING && item.similarGroupId != null
                }
                FilterMode.BLURRY -> {
                    item.status == PhotoStatus.PENDING && item.isBlurry
                }
                FilterMode.SCREENSHOT -> {
                    item.status == PhotoStatus.PENDING && item.isScreenshot
                }
                FilterMode.FAVORITE -> {
                    item.status == PhotoStatus.FAVORITE
                }
            }
        }
    }

    fun applySwipeDecision(photo: PhotoItem, action: SwipeActionType) {
        if (!isProUnlocked && remainingFreeSwipes <= 0) {
            paywallReason = "今日免费极速审阅额度已用完，解锁终身版或免费领取体验额度即可继续！"
            showPaywall = true
            return
        }

        val targetStatus = when (action) {
            SwipeActionType.DELETE_LEFT -> PhotoStatus.TRASHED
            SwipeActionType.KEEP_RIGHT -> PhotoStatus.KEPT
            SwipeActionType.FAVORITE_UP -> PhotoStatus.FAVORITE
        }

        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        historyStack.add(
            SwipeHistoryRecord(
                photoId = photo.id,
                previousStatus = photo.status,
                newStatus = targetStatus
            )
        )
        photos = photos.map {
            if (it.id == photo.id) it.copy(status = targetStatus, checkedInTrash = true) else it
        }

        if (!isProUnlocked) {
            remainingFreeSwipes = (remainingFreeSwipes - 1).coerceAtLeast(0)
            prefs.edit().putInt(KEY_FREE_QUOTA, remainingFreeSwipes).apply()
        }
    }

    fun undoLastSwipe() {
        if (historyStack.isEmpty()) return
        val last = historyStack.removeAt(historyStack.lastIndex)
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        photos = photos.map {
            if (it.id == last.photoId) it.copy(status = last.previousStatus) else it
        }
    }

    fun batchMoveCandidatesToTrash(candidates: List<PhotoItem>, label: String) {
        if (candidates.isEmpty()) return
        if (!isProUnlocked && candidates.size > remainingFreeSwipes) {
            paywallReason = "一键批量智清 ${candidates.size} 张废片属于 Pro 高阶效率特权，买断或免费试用即可秒清！"
            showPaywall = true
            return
        }
        val ids = candidates.map { it.id }.toSet()
        candidates.forEach { c ->
            historyStack.add(SwipeHistoryRecord(c.id, c.status, PhotoStatus.TRASHED))
        }
        photos = photos.map {
            if (ids.contains(it.id)) it.copy(status = PhotoStatus.TRASHED, checkedInTrash = true) else it
        }
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        bannerHint = "⚡ 已将 ${candidates.size} 张${label}一键移入待删回收站！"
    }

    fun executePhysicalPurgeFromTrash() {
        val checked = trashedPhotos.filter { it.checkedInTrash }
        if (checked.isEmpty()) return

        val checkedIds = checked.map { it.id }.toSet()
        val realMediaUris: List<Uri> = checked.mapNotNull { item ->
            if (!item.isSandbox) item.contentUri else null
        }

        // Pure sandbox mode: simulate instant flash block reclaim + show report
        if (realMediaUris.isEmpty()) {
            finalizePurgedItems(checkedIds, isSystemPhysical = false)
            return
        }

        // Android 11+ (API 30+): Official system-level MediaStore.createDeleteRequest dialog!
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                val pendingIntent = android.provider.MediaStore.createDeleteRequest(
                    context.contentResolver,
                    realMediaUris
                )
                pendingDeletePhotoIds = checkedIds
                deleteIntentSenderLauncher.launch(
                    IntentSenderRequest.Builder(pendingIntent.intentSender).build()
                )
            } catch (e: Throwable) {
                bannerHint = "拉起系统删除授权失败：${e.localizedMessage ?: "请检查相册权限"}"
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
                    // Allow revisiting 3-step diagnostic onboarding on brand tap if desired
                    showOnboarding = true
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
                        text = "SwipePurge Native v2.0",
                        color = NeonPalette.TextMuted,
                        fontSize = 10.sp
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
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
                        text = if (isSandboxMode) "📱 切真机相册" else "🧪 24张沙盒",
                        color = if (isSandboxMode) NeonPalette.CyberCyan else NeonPalette.KeepEmerald,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                // Pro Crown Button
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(
                            Brush.horizontalGradient(
                                listOf(NeonPalette.ElectricViolet, NeonPalette.NeonMagenta)
                            )
                        )
                        .clickable {
                            paywallReason = null
                            showPaywall = true
                        }
                        .padding(horizontal = 11.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = if (isProUnlocked) "👑 PRO会员" else "👑 终身¥28",
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold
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
                        Text(
                            text = if (isProUnlocked) "♾️ 无限畅滑已激活" else "⚡ 今日免费剩余 $remainingFreeSwipes 张",
                            color = NeonPalette.TextSecondary,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.clickable {
                                paywallReason = null
                                showPaywall = true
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

        // 3. Main Body: Either Trash Secondary Confirmation Screen OR Swipe Workspace
        if (showTrashScreen) {
            TrashBinScreen(
                trashedPhotos = trashedPhotos,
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
                    photos = photos.map {
                        if (it.id == id) it.copy(status = PhotoStatus.PENDING) else it
                    }
                },
                onCloseBackToSwipe = { showTrashScreen = false },
                onConfirmPhysicalPurge = { executePhysicalPurgeFromTrash() },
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
                FilterMode.MONTH -> {
                    if (monthBuckets.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 14.dp, vertical = 2.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            MonthChip(
                                text = "全部月份 (${photos.count { it.status == PhotoStatus.PENDING }})",
                                selected = selectedYearMonth == null,
                                onClick = { selectedYearMonth = null }
                            )
                            monthBuckets.forEach { bucket ->
                                MonthChip(
                                    text = "${bucket.monthLabel} (${bucket.pendingCount}/${bucket.totalCount})",
                                    selected = selectedYearMonth == bucket.yearMonth,
                                    onClick = { selectedYearMonth = bucket.yearMonth }
                                )
                            }
                        }
                    }
                }

                FilterMode.SIMILAR -> {
                    val redundantBurst = filteredDeck.filter { !it.isBestInGroup }
                    if (redundantBurst.isNotEmpty()) {
                        SmartBatchActionBar(
                            label = "👯 发现 ${redundantBurst.size} 张连拍冗余照（自动为您保留每组最清晰最佳照）",
                            btnText = "⚡ 一键移入待删",
                            onClick = { batchMoveCandidatesToTrash(redundantBurst, "连拍冗余照") }
                        )
                    }
                }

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
                        SmartBatchActionBar(
                            label = "📱 定位到 ${filteredDeck.size} 张 Screenshots 截屏 (${StorageFormatter.formatSize(filteredDeck.sumOf { it.sizeBytes })})",
                            btnText = "⚡ 全部移入待删",
                            onClick = { batchMoveCandidatesToTrash(filteredDeck, "过期截屏") }
                        )
                    }
                }

                FilterMode.FAVORITE -> Unit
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
                            },
                            onReloadSandbox = { launchSandbox24Analysis() }
                        )
                    }

                    else -> {
                        SwipeCardDeck(
                            topPhoto = filteredDeck.first(),
                            nextPhoto = filteredDeck.getOrNull(1),
                            programmaticTrigger = programmaticSwipe,
                            onSwipeCommitted = { swipedPhoto, act ->
                                programmaticSwipe = null
                                applySwipeDecision(swipedPhoto, act)
                            },
                            onInspectPhoto = { inspectedPhoto = it }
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
                    DockCircleButton(
                        symbol = "✕",
                        label = "左滑删",
                        tint = NeonPalette.PurgeRose,
                        enabled = filteredDeck.isNotEmpty() && !isScanning,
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
                        enabled = filteredDeck.isNotEmpty() && !isScanning,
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
                        enabled = filteredDeck.isNotEmpty() && !isScanning,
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
            onDismiss = { inspectedPhoto = null }
        )
    }

    if (showPaywall) {
        ProPaywallDialog(
            isProUnlocked = isProUnlocked,
            reasonBanner = paywallReason,
            onUnlockProLifetime = {
                isProUnlocked = true
                prefs.edit().putBoolean(KEY_IS_PRO, true).apply()
                showPaywall = false
                bannerHint = "👑 已成功激活 SwipePurge Pro 终身买断版！无限畅滑与一键智清已全开"
            },
            onStartFreeTrial = {
                isProUnlocked = true
                prefs.edit().putBoolean(KEY_IS_PRO, true).apply()
                showPaywall = false
                bannerHint = "🎁 已开启 7 天 Pro 免费试用！全部 AI 批量清理特权已激活"
            },
            onClaimBonusQuota = {
                remainingFreeSwipes += 20
                prefs.edit().putInt(KEY_FREE_QUOTA, remainingFreeSwipes).apply()
                showPaywall = false
                bannerHint = "⚡ 已免费领取 +20 张今日畅滑体验额度！"
            },
            onDismiss = { showPaywall = false }
        )
    }

    battleReport?.let { report ->
        PurgeBattleReportDialog(
            report = report,
            onDismiss = { battleReport = null }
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
                    "干得漂亮！可切换其他分拣专区或重新生成 24 张沙盒照片继续体验。"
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
                    Text("🧪 重置24张沙盒演示", color = NeonPalette.CyberCyan, fontSize = 12.sp)
                }
            }
        }
    }
}

package com.indiematrix.bricklock

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.indiematrix.bricklock.audio.MechanicalFeedback
import com.indiematrix.bricklock.data.BrickLockRepository
import com.indiematrix.bricklock.data.UsageScanResult
import com.indiematrix.bricklock.data.UsageStatsScanner
import com.indiematrix.bricklock.nfc.NfcBrickController
import com.indiematrix.bricklock.nfc.ScannedNfcTag
import com.indiematrix.bricklock.service.BrickAccessibilityService
import com.indiematrix.bricklock.service.BrickForegroundService
import com.indiematrix.bricklock.ui.screens.BrickLockMainScreen
import com.indiematrix.bricklock.ui.screens.EmergencyUnlockDialog
import com.indiematrix.bricklock.ui.screens.OnboardingScreen
import com.indiematrix.bricklock.ui.theme.BrickLockTheme
import com.indiematrix.bricklock.widget.BrickAppWidgetProvider
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.random.Random

class MainActivity : ComponentActivity() {

    private lateinit var nfcController: NfcBrickController

    private val isPairingNfcState = mutableStateOf(false)
    private val pendingNicknameState = mutableStateOf("玄关门禁卡 / 贴纸")
    private val nfcBannerState = mutableStateOf("")
    private val showUnlockDialogState = mutableStateOf(false)
    private val pendingLockRequestState = mutableStateOf<Pair<Int, String>?>(null)

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ ->
        if (BrickLockRepository.isLockedNow(this)) {
            BrickForegroundService.startGuardian(this)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        BrickLockRepository.ensureInitialized(this)

        nfcController = NfcBrickController(this) { scannedTag ->
            onPhysicalNfcTagScanned(scannedTag)
        }
        nfcController.handleIntent(intent)

        if (BrickLockRepository.isLockedNow(this)) {
            BrickForegroundService.startGuardian(this)
        }
        BrickAppWidgetProvider.updateAllWidgets(this)

        setContent {
            BrickLockTheme {
                val repoState by BrickLockRepository.state.collectAsState()

                var isA11yEnabled by remember {
                    mutableStateOf(BrickAccessibilityService.isAccessibilityEnabled(this))
                }
                var isNfcEnabled by remember {
                    mutableStateOf(nfcController.isNfcEnabled)
                }
                var installedWidgets by remember {
                    mutableIntStateOf(BrickAppWidgetProvider.getInstalledWidgetCount(this))
                }
                var usageScanResult by remember {
                    mutableStateOf<UsageScanResult>(
                        UsageStatsScanner.scanAppsAndTodayUsage(this, repoState.blockedPackages)
                    )
                }

                fun refreshAllSystemStates() {
                    BrickLockRepository.checkAndExpireTimedLockIfNeeded(this)
                    val latest = BrickLockRepository.reloadFromPrefs(this)
                    isA11yEnabled = BrickAccessibilityService.isAccessibilityEnabled(this)
                    isNfcEnabled = nfcController.isNfcEnabled
                    installedWidgets = BrickAppWidgetProvider.getInstalledWidgetCount(this)
                    usageScanResult = UsageStatsScanner.scanAppsAndTodayUsage(
                        this,
                        latest.blockedPackages
                    )
                    BrickAppWidgetProvider.updateAllWidgets(this)
                    val pendingReq = pendingLockRequestState.value
                    if (isA11yEnabled && pendingReq != null && !latest.isBrickLocked) {
                        pendingLockRequestState.value = null
                        engageHardcoreLock(pendingReq.first, pendingReq.second)
                    }
                }

                val lifecycleOwner = LocalLifecycleOwner.current
                DisposableEffect(lifecycleOwner) {
                    val observer = LifecycleEventObserver { _, event ->
                        if (event == Lifecycle.Event.ON_RESUME) {
                            refreshAllSystemStates()
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
                }

                // 前台秒级检测限时锁到点自动退栓 & 10 分钟歇口气自动续锁
                LaunchedEffect(repoState.isBrickLocked, repoState.pauseUntilEpochMs) {
                    if (repoState.isBrickLocked) {
                        while (true) {
                            delay(1000L)
                            val wasPaused = BrickLockRepository.state.value.pauseUntilEpochMs > 0L
                            val stillLocked = BrickLockRepository.checkAndExpireTimedLockIfNeeded(this@MainActivity)
                            if (!stillLocked) {
                                MechanicalFeedback.playNfcUnlockSuccess(this@MainActivity)
                                BrickForegroundService.stopGuardian(this@MainActivity)
                                BrickAppWidgetProvider.updateAllWidgets(this@MainActivity)
                                nfcBannerState.value = "到点已自动退栓开锁"
                                break
                            }
                            if (wasPaused && BrickLockRepository.state.value.pauseUntilEpochMs == 0L) {
                                MechanicalFeedback.playHeavyBoltLock(this@MainActivity)
                                BrickAppWidgetProvider.updateAllWidgets(this@MainActivity)
                                nfcBannerState.value = "10 分钟已到 · 门栓已自动合上"
                            }
                        }
                    }
                }

                if (!repoState.hasCompletedOnboarding) {
                    OnboardingScreen(
                        initialHours = repoState.diagnosedDailyHours,
                        initialPainPoints = repoState.selectedPainPoints,
                        onComplete = { hours, points ->
                            MechanicalFeedback.playHeavyBoltLock(this)
                            BrickLockRepository.completeOnboarding(this, hours, points)
                            BrickAppWidgetProvider.updateAllWidgets(this)
                        }
                    )
                } else {
                    BrickLockMainScreen(
                        state = repoState,
                        usageScan = usageScanResult,
                        isAccessibilityEnabled = isA11yEnabled,
                        isNfcHardwareSupported = nfcController.isHardwareSupported,
                        isNfcEnabled = isNfcEnabled,
                        isPairingNfc = isPairingNfcState.value,
                        nfcBannerMessage = nfcBannerState.value,
                        installedWidgetCount = installedWidgets,
                        onDismissBanner = { nfcBannerState.value = "" },
                        onOpenAccessibilitySettings = {
                            BrickAccessibilityService.openAccessibilitySettings(this)
                        },
                        onOpenUsageSettings = {
                            UsageStatsScanner.openUsageAccessSettings(this)
                        },
                        onOpenNfcSettings = {
                            NfcBrickController.openNfcSettings(this)
                        },
                        onRefreshScan = {
                            refreshAllSystemStates()
                            nfcBannerState.value = "已刷新本机应用与今日屏幕时长"
                        },
                        onToggleBlockedApp = { pkg ->
                            BrickLockRepository.toggleBlockedPackage(this, pkg)
                            usageScanResult = UsageStatsScanner.scanAppsAndTodayUsage(
                                this,
                                BrickLockRepository.state.value.blockedPackages
                            )
                        },
                        onSelectDefaultBlackholes = {
                            val merged = BrickLockRepository.state.value.blockedPackages +
                                BrickLockRepository.PRESET_BLACKHOLE_CATALOG
                                    .filter { it.defaultBlocked }
                                    .map { it.packageName }
                            BrickLockRepository.setBlockedPackages(this, merged)
                            usageScanResult = UsageStatsScanner.scanAppsAndTodayUsage(this, merged)
                            nfcBannerState.value = "已勾选常见短视频与手游应用"
                        },
                        onEngageLock = { durationMinutes, sceneLabel ->
                            engageHardcoreLock(durationMinutes, sceneLabel)
                        },
                        onStartBreather = {
                            val started = BrickLockRepository.startTenMinuteBreather(this)
                            if (started) {
                                MechanicalFeedback.playBreatherLatch(this)
                                BrickAppWidgetProvider.updateAllWidgets(this)
                                nfcBannerState.value = "已先歇 10 分钟，到点自动续锁"
                            } else {
                                nfcBannerState.value = "本轮已用过 10 分钟歇口气"
                            }
                        },
                        onResumeBreather = {
                            MechanicalFeedback.playHeavyBoltLock(this)
                            BrickLockRepository.resumeFromBreatherNow(this)
                            BrickAppWidgetProvider.updateAllWidgets(this)
                            nfcBannerState.value = "已重新合上门栓，继续专注"
                        },
                        onUpdatePledge = { newPledge ->
                            BrickLockRepository.updateUserPledge(this, newPledge)
                            nfcBannerState.value = "已将新誓言刻上黄铜铭牌"
                        },
                        onRequestUnlockModal = {
                            showUnlockDialogState.value = true
                        },
                        onPreviewInterceptShield = {
                            val sampleApp = usageScanResult.apps
                                .firstOrNull { it.packageName in repoState.blockedPackages }
                                ?.appName ?: "抖音 / 短视频"
                            val previewIntent = Intent(this, LockInterceptActivity::class.java).apply {
                                putExtra(LockInterceptActivity.EXTRA_BLOCKED_APP_NAME, sampleApp)
                                putExtra(LockInterceptActivity.EXTRA_PREVIEW_MODE, true)
                                putExtra(LockInterceptActivity.EXTRA_INTERCEPT_MODE, LockInterceptActivity.MODE_APP_BLOCKED)
                            }
                            startActivity(previewIntent)
                        },
                        onToggleNfcPairingMode = { enable, nickname ->
                            pendingNicknameState.value = nickname
                            isPairingNfcState.value = enable
                            if (enable) {
                                nfcBannerState.value = "请将公交卡 / 门禁卡 / 贴纸贴近手机背面..."
                            } else {
                                nfcBannerState.value = ""
                            }
                        },
                        onBindVirtualToken = { nickname ->
                            val virtualUid = (1..7).joinToString(":") {
                                String.format(Locale.US, "%02X", Random.nextInt(0, 256))
                            }
                            MechanicalFeedback.playHeavyBoltLock(this)
                            BrickLockRepository.bindNfcToken(
                                context = this,
                                uidHex = virtualUid,
                                techSummary = "VirtualKey · 测试信物",
                                nickname = nickname.ifBlank { "虚拟玄关信物" }
                            )
                            isPairingNfcState.value = false
                            nfcBannerState.value = "已绑定测试信物 [$virtualUid]"
                        },
                        onUnbindToken = {
                            BrickLockRepository.unbindNfcToken(this)
                            isPairingNfcState.value = false
                            nfcBannerState.value = "已解除信物绑定"
                        },
                        onResetDetoxStreak = {
                            BrickLockRepository.resetDetoxStreakOnRelapse(this)
                            BrickAppWidgetProvider.updateAllWidgets(this)
                            nfcBannerState.value = "连胜计时已归零重起，随时可以重新开始"
                        },
                        onPinHomeWidget = {
                            val requested = BrickAppWidgetProvider.requestPinWidgetToHome(this)
                            BrickAppWidgetProvider.updateAllWidgets(this)
                            if (requested) {
                                Toast.makeText(
                                    this,
                                    "请在弹窗中确认添加「BrickLock 专注保险柜」小组件",
                                    Toast.LENGTH_SHORT
                                ).show()
                            } else {
                                Toast.makeText(
                                    this,
                                    "长按桌面空白处 → 小组件 → 选择 BrickLock 添加",
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        },
                        onRefreshHomeWidget = {
                            BrickAppWidgetProvider.updateAllWidgets(this)
                            installedWidgets = BrickAppWidgetProvider.getInstalledWidgetCount(this)
                            nfcBannerState.value = "已同步桌面小组件状态"
                        },
                        onReopenOnboarding = {
                            BrickLockRepository.reopenOnboarding(this)
                        }
                    )

                    if (showUnlockDialogState.value && repoState.isBrickLocked) {
                        EmergencyUnlockDialog(
                            state = repoState,
                            isNfcHardwareSupported = nfcController.isHardwareSupported,
                            isNfcEnabled = isNfcEnabled,
                            nfcStatusFeedback = nfcBannerState.value,
                            onStartBreather = {
                                if (BrickLockRepository.startTenMinuteBreather(this)) {
                                    MechanicalFeedback.playBreatherLatch(this)
                                    BrickAppWidgetProvider.updateAllWidgets(this)
                                    nfcBannerState.value = "已先歇 10 分钟，到点自动续锁"
                                }
                                showUnlockDialogState.value = false
                            },
                            onUnlockConfirmed = { reason ->
                                MechanicalFeedback.playNfcUnlockSuccess(this)
                                BrickLockRepository.unlockBrick(this)
                                BrickForegroundService.stopGuardian(this)
                                BrickAppWidgetProvider.updateAllWidgets(this)
                                showUnlockDialogState.value = false
                                nfcBannerState.value = "已通过「$reason」退栓开锁"
                            },
                            onDismiss = {
                                showUnlockDialogState.value = false
                            }
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        nfcController.handleIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        nfcController.startListening()
    }

    override fun onPause() {
        nfcController.stopListening()
        super.onPause()
    }

    private fun engageHardcoreLock(durationMinutes: Int, sceneLabel: String) {
        if (!BrickAccessibilityService.isAccessibilityEnabled(this)) {
            pendingLockRequestState.value = durationMinutes to sceneLabel
            val msg = "请先在系统设置开启「BrickLock 专注保险柜」无障碍守护，返回后自动开始落锁"
            nfcBannerState.value = msg
            Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
            BrickAccessibilityService.openAccessibilitySettings(this)
            return
        }
        isPairingNfcState.value = false
        MechanicalFeedback.playHeavyBoltLock(this)
        BrickLockRepository.engageBrickLock(this, durationMinutes, sceneLabel)
        requestNotificationAndStartGuardian()
        BrickAppWidgetProvider.updateAllWidgets(this)
        nfcBannerState.value = if (durationMinutes > 0) {
            "铁栓已落锁 · $sceneLabel，到点自动退栓"
        } else {
            "铁栓已落锁 · 请轻碰玄关信物或经 3 秒冷静后开栓"
        }
    }

    private fun requestNotificationAndStartGuardian() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        BrickForegroundService.startGuardian(this)
    }

    private fun onPhysicalNfcTagScanned(tag: ScannedNfcTag) {
        val currentState = BrickLockRepository.state.value

        if (currentState.isBrickLocked) {
            val boundUid = currentState.boundNfcUid
            if (boundUid.isNotBlank() && boundUid.equals(tag.uidHex, ignoreCase = true)) {
                MechanicalFeedback.playNfcUnlockSuccess(this)
                BrickLockRepository.unlockBrick(this)
                BrickForegroundService.stopGuardian(this)
                BrickAppWidgetProvider.updateAllWidgets(this)
                showUnlockDialogState.value = false
                nfcBannerState.value = "玄关信物 [${tag.uidHex}] 核验一致，铁栓已退"
            } else if (boundUid.isBlank()) {
                MechanicalFeedback.playInterceptWarning(this)
                nfcBannerState.value =
                    "当前为免绑卡试锁，未绑定实体信物；请等待倒计时结束，或通过「45 字手打 / 60 秒呼吸」退栓"
            } else {
                MechanicalFeedback.playInterceptWarning(this)
                nfcBannerState.value =
                    "信物不匹配：检测到 [${tag.uidHex}]，请轻碰 [${currentState.boundNfcNickname} · $boundUid]"
            }
            return
        }

        if (isPairingNfcState.value || currentState.boundNfcUid.isBlank()) {
            MechanicalFeedback.playHeavyBoltLock(this)
            BrickLockRepository.bindNfcToken(
                context = this,
                uidHex = tag.uidHex,
                techSummary = tag.techSummary,
                nickname = pendingNicknameState.value
            )
            isPairingNfcState.value = false
            nfcBannerState.value = "玄关信物配对成功 · [${tag.uidHex}]"
        } else {
            if (currentState.boundNfcUid.equals(tag.uidHex, ignoreCase = true)) {
                engageHardcoreLock(0, "玄关一碰落锁")
                nfcBannerState.value = "感应到玄关信物，已一碰落锁"
            } else {
                nfcBannerState.value = "扫到未绑定卡片 [${tag.uidHex}]，可在「玄关信物」更换"
            }
        }
    }
}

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
import java.util.Locale
import kotlin.random.Random

class MainActivity : ComponentActivity() {

    private lateinit var nfcController: NfcBrickController

    private val isPairingNfcState = mutableStateOf(false)
    private val pendingNicknameState = mutableStateOf("玄关门禁卡 / 公交卡")
    private val nfcBannerState = mutableStateOf("")
    private val showUnlockDialogState = mutableStateOf(false)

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
                            nfcBannerState.value = "✅ 已刷新本机已安装应用与今日屏幕使用时长"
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
                            nfcBannerState.value = "⚡ 已一键勾选常见短视频与手游黑名单包名"
                        },
                        onEngageLock = { durationMinutes, sceneLabel ->
                            engageHardcoreLock(durationMinutes, sceneLabel)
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
                                putExtra(LockInterceptActivity.EXTRA_PREVIEW_MODE, !repoState.isBrickLocked)
                            }
                            startActivity(previewIntent)
                        },
                        onToggleNfcPairingMode = { enable, nickname ->
                            pendingNicknameState.value = nickname
                            isPairingNfcState.value = enable
                            if (enable) {
                                nfcBannerState.value = "📲 请将公交卡 / 门禁卡 / NFC 贴纸贴近手机背面读取物理 UID..."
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
                                techSummary = "VirtualBrick · Testing UID",
                                nickname = nickname.ifBlank { "虚拟玄关断网砖" }
                            )
                            isPairingNfcState.value = false
                            nfcBannerState.value = "✅ 已绑定虚拟信物 UID [$virtualUid]"
                        },
                        onUnbindToken = {
                            BrickLockRepository.unbindNfcToken(this)
                            isPairingNfcState.value = false
                            nfcBannerState.value = "已解除 NFC 信物绑定"
                        },
                        onResetDetoxStreak = {
                            BrickLockRepository.resetDetoxStreakOnRelapse(this)
                            BrickAppWidgetProvider.updateAllWidgets(this)
                            nfcBannerState.value = "戒断秒表已归零重计，此刻重新夺回前额叶控制权！"
                        },
                        onPinHomeWidget = {
                            val requested = BrickAppWidgetProvider.requestPinWidgetToHome(this)
                            BrickAppWidgetProvider.updateAllWidgets(this)
                            if (requested) {
                                Toast.makeText(
                                    this,
                                    "请在系统弹窗中确认添加「BrickLock 戒断连胜小组件」",
                                    Toast.LENGTH_SHORT
                                ).show()
                            } else {
                                Toast.makeText(
                                    this,
                                    "当前桌面支持长按主屏幕空白处 → 微件/小组件 → 搜索 BrickLock 手动添加",
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        },
                        onRefreshHomeWidget = {
                            BrickAppWidgetProvider.updateAllWidgets(this)
                            installedWidgets = BrickAppWidgetProvider.getInstalledWidgetCount(this)
                            nfcBannerState.value = "🔄 已向桌面 BrickLock 小组件推送最新连胜与锁机状态"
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
                            onUnlockConfirmed = { reason ->
                                MechanicalFeedback.playNfcUnlockSuccess(this)
                                BrickLockRepository.unlockBrick(this)
                                BrickForegroundService.stopGuardian(this)
                                BrickAppWidgetProvider.updateAllWidgets(this)
                                showUnlockDialogState.value = false
                                nfcBannerState.value = "🔓 已通过「$reason」解除硬核封锁！"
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
        isPairingNfcState.value = false
        MechanicalFeedback.playHeavyBoltLock(this)
        BrickLockRepository.engageBrickLock(this, durationMinutes, sceneLabel)
        requestNotificationAndStartGuardian()
        BrickAppWidgetProvider.updateAllWidgets(this)
        nfcBannerState.value = "🧱 重型钢栓已落锁！后台守护服务与无障碍拦截盾已进入战斗状态。"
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

        // 1. 若当前处于硬核锁机状态 -> 执行物理 NFC 信物开锁核验！
        if (currentState.isBrickLocked) {
            val boundUid = currentState.boundNfcUid
            if (boundUid.isBlank() || boundUid.equals(tag.uidHex, ignoreCase = true)) {
                MechanicalFeedback.playNfcUnlockSuccess(this)
                BrickLockRepository.unlockBrick(this)
                BrickForegroundService.stopGuardian(this)
                BrickAppWidgetProvider.updateAllWidgets(this)
                showUnlockDialogState.value = false
                nfcBannerState.value =
                    "🔓 物理 NFC 信物 [${tag.uidHex}] 核验通过！硬核断网锁已解除。"
            } else {
                MechanicalFeedback.playInterceptWarning(this)
                nfcBannerState.value =
                    "❌ 信物不匹配！检测到 [${tag.uidHex}]，请刷已绑定信物 [${currentState.boundNfcNickname} · $boundUid]"
            }
            return
        }

        // 2. 未锁机状态：若正在配对或尚未绑定任何卡，直接录入物理 UID 为专属玄关信物！
        if (isPairingNfcState.value || currentState.boundNfcUid.isBlank()) {
            MechanicalFeedback.playHeavyBoltLock(this)
            BrickLockRepository.bindNfcToken(
                context = this,
                uidHex = tag.uidHex,
                techSummary = tag.techSummary,
                nickname = pendingNicknameState.value
            )
            isPairingNfcState.value = false
            nfcBannerState.value =
                "✅ 物理 NFC 信物配对成功！UID [${tag.uidHex}] (${tag.techSummary})"
        } else {
            // 已绑定信物且未锁机时刷同一张卡 -> 一碰快捷落锁！
            if (currentState.boundNfcUid.equals(tag.uidHex, ignoreCase = true)) {
                engageHardcoreLock(0, "NFC玄关一碰死锁")
                nfcBannerState.value =
                    "🔒 感应到专属玄关信物 [${tag.uidHex}] · 已一键触发硬核物理死锁！"
            } else {
                nfcBannerState.value =
                    "ℹ️ 感应到 NFC 标签 [${tag.uidHex}]（如需更换绑定，请前往「玄关信物」开启配对）"
            }
        }
    }
}

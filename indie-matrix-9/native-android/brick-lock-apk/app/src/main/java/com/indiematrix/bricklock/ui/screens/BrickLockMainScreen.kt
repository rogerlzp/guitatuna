package com.indiematrix.bricklock.ui.screens

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.indiematrix.bricklock.data.BrickLockRepository
import com.indiematrix.bricklock.data.BrickLockState
import com.indiematrix.bricklock.data.ScannedAppItem
import com.indiematrix.bricklock.data.UsageScanResult
import com.indiematrix.bricklock.ui.theme.BrickAmber
import com.indiematrix.bricklock.ui.theme.BrickCrimson
import com.indiematrix.bricklock.ui.theme.BrickEmerald
import com.indiematrix.bricklock.ui.theme.BrickGold
import com.indiematrix.bricklock.ui.theme.BrickGoldBright
import com.indiematrix.bricklock.ui.theme.GoldPrimaryButton
import com.indiematrix.bricklock.ui.theme.IndustrialCard
import com.indiematrix.bricklock.ui.theme.ObsidianBg
import com.indiematrix.bricklock.ui.theme.ObsidianElevated
import com.indiematrix.bricklock.ui.theme.ObsidianSurface
import com.indiematrix.bricklock.ui.theme.SteelBorder
import com.indiematrix.bricklock.ui.theme.SteelTextMuted
import com.indiematrix.bricklock.ui.theme.SteelTextPrimary
import com.indiematrix.bricklock.ui.theme.SteelTextSecondary
import kotlinx.coroutines.delay
import java.util.Locale

enum class MainNavTab(val emoji: String, val label: String) {
    SHIELD("🧱", "断网锁盾"),
    APPS("📊", "屏幕黑洞"),
    NFC("🏷️", "玄关信物"),
    DETOX("🧠", "戒断组件")
}

private data class LockPresetOption(
    val minutes: Int,
    val title: String,
    val subtitle: String
)

private val LOCK_PRESETS = listOf(
    LockPresetOption(0, "玄关物理死锁", "无限期 · 仅刷卡可解"),
    LockPresetOption(25, "番茄冲刺 25m", "高密度短时心流"),
    LockPresetOption(60, "深度心流 60m", "沉浸编码/阅读"),
    LockPresetOption(480, "整夜安眠 8h", "切断深夜短视频")
)

@Composable
fun BrickLockMainScreen(
    state: BrickLockState,
    usageScan: UsageScanResult,
    isAccessibilityEnabled: Boolean,
    isNfcHardwareSupported: Boolean,
    isNfcEnabled: Boolean,
    isPairingNfc: Boolean,
    nfcBannerMessage: String,
    installedWidgetCount: Int,
    onDismissBanner: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenUsageSettings: () -> Unit,
    onOpenNfcSettings: () -> Unit,
    onRefreshScan: () -> Unit,
    onToggleBlockedApp: (String) -> Unit,
    onSelectDefaultBlackholes: () -> Unit,
    onEngageLock: (durationMinutes: Int, sceneLabel: String) -> Unit,
    onRequestUnlockModal: () -> Unit,
    onPreviewInterceptShield: () -> Unit,
    onToggleNfcPairingMode: (Boolean, String) -> Unit,
    onBindVirtualToken: (String) -> Unit,
    onUnbindToken: () -> Unit,
    onResetDetoxStreak: () -> Unit,
    onPinHomeWidget: () -> Unit,
    onRefreshHomeWidget: () -> Unit,
    onReopenOnboarding: () -> Unit
) {
    var selectedTab by remember { mutableStateOf(MainNavTab.SHIELD) }
    var nowEpochMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(Unit) {
        while (true) {
            delay(1000L)
            nowEpochMs = System.currentTimeMillis()
        }
    }

    Scaffold(
        containerColor = ObsidianBg,
        topBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(ObsidianBg)
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("🧱", fontSize = 20.sp)
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = "BRICKLOCK · 硬核断网锁",
                                color = BrickGoldBright,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 0.6.sp
                            )
                            Text(
                                text = "v2.0 原生系统级完全体 · 离线隐私零上传",
                                color = SteelTextMuted,
                                fontSize = 10.sp
                            )
                        }
                    }

                    Surface(
                        color = if (state.isBrickLocked) BrickAmber.copy(alpha = 0.2f) else BrickEmerald.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(99.dp),
                        border = BorderStroke(
                            1.dp,
                            if (state.isBrickLocked) BrickAmber else BrickEmerald
                        )
                    ) {
                        Text(
                            text = if (state.isBrickLocked) "🔒 硬核封锁中" else "🛡️ 待命守护中",
                            color = if (state.isBrickLocked) BrickAmber else BrickEmerald,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }

                if (nfcBannerMessage.isNotBlank()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Surface(
                        color = BrickGold.copy(alpha = 0.18f),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, BrickGold),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onDismissBanner() }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = nfcBannerMessage,
                                color = BrickGoldBright,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f)
                            )
                            Text("✕", color = SteelTextSecondary, fontSize = 12.sp)
                        }
                    }
                }
            }
        },
        bottomBar = {
            Surface(
                color = ObsidianSurface,
                border = BorderStroke(1.dp, SteelBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    MainNavTab.values().forEach { tab ->
                        val active = tab == selectedTab
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 3.dp)
                                .clickable { selectedTab = tab },
                            shape = RoundedCornerShape(12.dp),
                            color = if (active) BrickGold.copy(alpha = 0.18f) else Color.Transparent,
                            border = if (active) BorderStroke(1.dp, BrickGold.copy(alpha = 0.65f)) else null
                        ) {
                            Column(
                                modifier = Modifier.padding(vertical = 7.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(text = tab.emoji, fontSize = 17.sp)
                                Text(
                                    text = tab.label,
                                    color = if (active) BrickGoldBright else SteelTextSecondary,
                                    fontSize = 11.sp,
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                    modifier = Modifier.padding(top = 2.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when (selectedTab) {
                MainNavTab.SHIELD -> ShieldConsoleTab(
                    state = state,
                    nowEpochMs = nowEpochMs,
                    isAccessibilityEnabled = isAccessibilityEnabled,
                    hasUsagePermission = usageScan.hasUsagePermission,
                    isNfcHardwareSupported = isNfcHardwareSupported,
                    isNfcEnabled = isNfcEnabled,
                    onOpenAccessibilitySettings = onOpenAccessibilitySettings,
                    onOpenUsageSettings = onOpenUsageSettings,
                    onSwitchToNfcTab = { selectedTab = MainNavTab.NFC },
                    onSwitchToAppsTab = { selectedTab = MainNavTab.APPS },
                    onEngageLock = onEngageLock,
                    onRequestUnlockModal = onRequestUnlockModal,
                    onPreviewInterceptShield = onPreviewInterceptShield
                )

                MainNavTab.APPS -> UsageScannerTab(
                    state = state,
                    usageScan = usageScan,
                    onOpenUsageSettings = onOpenUsageSettings,
                    onRefreshScan = onRefreshScan,
                    onToggleBlockedApp = onToggleBlockedApp,
                    onSelectDefaultBlackholes = onSelectDefaultBlackholes
                )

                MainNavTab.NFC -> NfcBrickTokenTab(
                    state = state,
                    isNfcHardwareSupported = isNfcHardwareSupported,
                    isNfcEnabled = isNfcEnabled,
                    isPairingNfc = isPairingNfc,
                    onOpenNfcSettings = onOpenNfcSettings,
                    onToggleNfcPairingMode = onToggleNfcPairingMode,
                    onBindVirtualToken = onBindVirtualToken,
                    onUnbindToken = onUnbindToken
                )

                MainNavTab.DETOX -> DetoxAndWidgetTab(
                    state = state,
                    nowEpochMs = nowEpochMs,
                    installedWidgetCount = installedWidgetCount,
                    onResetDetoxStreak = onResetDetoxStreak,
                    onPinHomeWidget = onPinHomeWidget,
                    onRefreshHomeWidget = onRefreshHomeWidget,
                    onReopenOnboarding = onReopenOnboarding
                )
            }
        }
    }
}

@Composable
private fun ShieldConsoleTab(
    state: BrickLockState,
    nowEpochMs: Long,
    isAccessibilityEnabled: Boolean,
    hasUsagePermission: Boolean,
    isNfcHardwareSupported: Boolean,
    isNfcEnabled: Boolean,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenUsageSettings: () -> Unit,
    onSwitchToNfcTab: () -> Unit,
    onSwitchToAppsTab: () -> Unit,
    onEngageLock: (durationMinutes: Int, sceneLabel: String) -> Unit,
    onRequestUnlockModal: () -> Unit,
    onPreviewInterceptShield: () -> Unit
) {
    var selectedPresetIndex by remember { mutableIntStateOf(0) }
    val pulse = rememberInfiniteTransition(label = "vaultPulse")
    val ringScale by pulse.animateFloat(
        initialValue = 0.90f,
        targetValue = 1.06f,
        animationSpec = infiniteRepeatable(
            animation = tween(1800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "vaultScale"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        // 1. 系统级权限矩阵卡片
        IndustrialCard(contentPadding = PaddingValues(13.dp)) {
            Text(
                text = "⚙️ 系统级防沉迷引擎就绪状态",
                color = SteelTextSecondary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PermissionPill(
                    title = "无障碍拦截盾",
                    statusText = if (isAccessibilityEnabled) "已激活 ✓" else "点击开启 ›",
                    isReady = isAccessibilityEnabled,
                    modifier = Modifier.weight(1f),
                    onClick = onOpenAccessibilitySettings
                )
                PermissionPill(
                    title = "屏幕使用时长",
                    statusText = if (hasUsagePermission) "真实读取 ✓" else "授权读取 ›",
                    isReady = hasUsagePermission,
                    modifier = Modifier.weight(1f),
                    onClick = onOpenUsageSettings
                )
                PermissionPill(
                    title = "玄关NFC信物",
                    statusText = when {
                        state.boundNfcUid.isNotBlank() -> "已绑卡 ✓"
                        isNfcHardwareSupported && isNfcEnabled -> "去绑卡 ›"
                        isNfcHardwareSupported -> "NFC未开 ›"
                        else -> "兜底模式 ›"
                    },
                    isReady = state.boundNfcUid.isNotBlank(),
                    modifier = Modifier.weight(1f),
                    onClick = onSwitchToNfcTab
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // 2. 中央重型机械断网锁核心
        if (!state.isBrickLocked) {
            IndustrialCard(
                borderColor = BrickGold.copy(alpha = 0.55f),
                contentPadding = PaddingValues(18.dp)
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier.size(132.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            drawCircle(
                                color = BrickGold.copy(alpha = 0.12f),
                                radius = size.minDimension / 2f
                            )
                            drawCircle(
                                color = BrickGold.copy(alpha = 0.65f),
                                radius = size.minDimension * 0.42f,
                                style = Stroke(width = 2.5.dp.toPx())
                            )
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("🧱", fontSize = 36.sp)
                            Text(
                                text = "READY",
                                color = BrickGoldBright,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 1.5.sp
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "选择硬核锁机场景与钢栓模式",
                        color = SteelTextPrimary,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = "当前已上膛封锁 ${state.blockedPackages.size} 款黑洞应用 · 锁死后前台秒级拦截",
                        color = SteelTextSecondary,
                        fontSize = 12.sp,
                        modifier = Modifier
                            .padding(top = 4.dp)
                            .clickable { onSwitchToAppsTab() }
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                // 2x2 场景矩阵
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (rowIdx in 0 until 2) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            for (colIdx in 0 until 2) {
                                val idx = rowIdx * 2 + colIdx
                                val preset = LOCK_PRESETS[idx]
                                val selected = idx == selectedPresetIndex
                                Surface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable { selectedPresetIndex = idx },
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (selected) BrickGold.copy(alpha = 0.18f) else ObsidianElevated,
                                    border = BorderStroke(
                                        1.dp,
                                        if (selected) BrickGold else SteelBorder
                                    )
                                ) {
                                    Column(modifier = Modifier.padding(11.dp)) {
                                        Text(
                                            text = preset.title,
                                            color = if (selected) BrickGoldBright else SteelTextPrimary,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = preset.subtitle,
                                            color = SteelTextSecondary,
                                            fontSize = 11.sp,
                                            modifier = Modifier.padding(top = 2.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (!isAccessibilityEnabled) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Surface(
                        color = BrickAmber.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, BrickAmber.copy(alpha = 0.6f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenAccessibilitySettings() }
                    ) {
                        Text(
                            text = "💡 强烈建议先点击开启「BrickLock 无障碍拦截盾」，锁机后一旦点开抖音/游戏将毫秒级弹出全屏黑金拦截盾！",
                            color = BrickAmber,
                            fontSize = 11.sp,
                            lineHeight = 17.sp,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                val chosen = LOCK_PRESETS[selectedPresetIndex]
                GoldPrimaryButton(
                    text = "🔒 落下重型断网钢栓 · 立即锁死",
                    onClick = { onEngageLock(chosen.minutes, chosen.title) }
                )

                Spacer(modifier = Modifier.height(10.dp))

                OutlinedButton(
                    onClick = onPreviewInterceptShield,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, SteelBorder)
                ) {
                    Text(
                        text = "⚡ 演练全屏黑金拦截盾效果 (LockInterceptActivity)",
                        color = SteelTextSecondary,
                        fontSize = 12.sp
                    )
                }
            }
        } else {
            // 已处于硬核锁机状态
            val elapsedSec = ((nowEpochMs - state.lockStartEpochMs).coerceAtLeast(0L)) / 1000L
            val hh = elapsedSec / 3600L
            val mm = (elapsedSec % 3600L) / 60L
            val ss = elapsedSec % 60L

            IndustrialCard(
                borderColor = BrickAmber,
                backgroundColor = Color(0xFF151310),
                contentPadding = PaddingValues(18.dp)
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier.size(148.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val r = (size.minDimension / 2f) * ringScale
                            drawCircle(
                                color = BrickAmber.copy(alpha = 0.16f),
                                radius = r
                            )
                            drawCircle(
                                color = BrickGoldBright,
                                radius = r * 0.78f,
                                style = Stroke(width = 3.dp.toPx())
                            )
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("🔒", fontSize = 30.sp)
                            Text(
                                text = String.format(Locale.US, "%02d:%02d:%02d", hh, mm, ss),
                                color = BrickGoldBright,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Text(
                                text = state.lockSceneLabel,
                                color = BrickAmber,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "🧱 硬核物理断网钢栓已落锁！",
                        color = SteelTextPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.ExtraBold
                    )

                    val subLine = if (state.lockDurationMinutes > 0) {
                        val remainMin = (state.lockDurationMinutes - (elapsedSec / 60L).toInt()).coerceAtLeast(0)
                        "定时防沉迷剩余约 $remainMin 分钟 · 或前往玄关触碰物理 NFC 信物提前开锁"
                    } else {
                        "无限期玄关物理死锁中 · 请直接将手机背部贴近已绑定的物理 NFC 卡秒解"
                    }
                    Text(
                        text = subLine,
                        color = SteelTextSecondary,
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center,
                        lineHeight = 18.sp,
                        modifier = Modifier.padding(top = 4.dp)
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        StatMiniCard(
                            value = "${state.blockedPackages.size}款",
                            label = "封锁黑洞应用",
                            modifier = Modifier.weight(1f)
                        )
                        StatMiniCard(
                            value = "${state.todayInterceptCount}次",
                            label = "今日拦截冲动",
                            modifier = Modifier.weight(1f)
                        )
                        StatMiniCard(
                            value = "${state.totalInterceptCount}次",
                            label = "累计守护拦截",
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    GoldPrimaryButton(
                        text = "🔓 触碰玄关 NFC 信物 / 紧急清醒解锁",
                        containerColor = BrickAmber,
                        onClick = onRequestUnlockModal
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    OutlinedButton(
                        onClick = onPreviewInterceptShield,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, SteelBorder)
                    ) {
                        Text(
                            text = "🛡️ 查看全屏黑金拦截盾界面",
                            color = SteelTextSecondary,
                            fontSize = 12.sp
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // 3. 生理级微行动替代处方卡片
        val actionIndex = ((nowEpochMs / 20_000L) % BrickLockRepository.MICRO_ACTIONS.size).toInt()
        val microAction = BrickLockRepository.MICRO_ACTIONS[actionIndex]
        IndustrialCard {
            Text(
                text = "🧬 神经科学 · 即刻打断手痒微行动",
                color = BrickGoldBright,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.Top) {
                Text(microAction.emoji, fontSize = 24.sp)
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = microAction.title,
                        color = SteelTextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = microAction.description,
                        color = SteelTextSecondary,
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                        modifier = Modifier.padding(top = 3.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))
    }
}

@Composable
private fun UsageScannerTab(
    state: BrickLockState,
    usageScan: UsageScanResult,
    onOpenUsageSettings: () -> Unit,
    onRefreshScan: () -> Unit,
    onToggleBlockedApp: (String) -> Unit,
    onSelectDefaultBlackholes: () -> Unit
) {
    var filterMode by remember { mutableIntStateOf(0) } // 0=全部, 1=已封锁, 2=本机已装
    var searchQuery by remember { mutableStateOf("") }

    val filteredApps = remember(usageScan.apps, state.blockedPackages, filterMode, searchQuery) {
        usageScan.apps.filter { item ->
            val blocked = item.packageName in state.blockedPackages
            val passFilter = when (filterMode) {
                1 -> blocked
                2 -> item.isInstalledOnDevice
                else -> true
            }
            val passQuery = searchQuery.isBlank() ||
                item.appName.contains(searchQuery, ignoreCase = true) ||
                item.packageName.contains(searchQuery, ignoreCase = true)
            passFilter && passQuery
        }
    }

    val maxMinutes = remember(usageScan.apps) {
        (usageScan.apps.maxOfOrNull { it.todayMinutes } ?: 60).coerceAtLeast(30)
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            IndustrialCard(
                borderColor = if (usageScan.hasUsagePermission) BrickEmerald.copy(alpha = 0.6f) else BrickGold.copy(alpha = 0.7f)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (usageScan.hasUsagePermission) {
                                "✅ 已连接 Android UsageStats 真实时长引擎"
                            } else {
                                "📊 屏幕使用时长权限未开启（当前显示逼真演示排行兜底）"
                            },
                            color = if (usageScan.hasUsagePermission) BrickEmerald else BrickGoldBright,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                        val hrs = usageScan.totalTodayScreenMinutes / 60
                        val mins = usageScan.totalTodayScreenMinutes % 60
                        Text(
                            text = "今日累计屏幕消耗：${hrs}小时 ${mins}分 · 已扫描本机应用 ${usageScan.installedCount} 款",
                            color = SteelTextSecondary,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (!usageScan.hasUsagePermission) {
                        GoldPrimaryButton(
                            text = "一键跳转授权读取真实屏幕时长 ›",
                            onClick = onOpenUsageSettings,
                            modifier = Modifier.weight(1f)
                        )
                    } else {
                        OutlinedButton(
                            onClick = onRefreshScan,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, BrickGold.copy(alpha = 0.6f)),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("🔄 刷新今日真实分钟数", color = BrickGoldBright, fontSize = 12.sp)
                        }
                        OutlinedButton(
                            onClick = onSelectDefaultBlackholes,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, SteelBorder),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("⚡ 勾选常见黑洞包名", color = SteelTextPrimary, fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        item {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                placeholder = {
                    Text("搜索应用名称或包名 (如 aweme / bilibili / 王者)...", fontSize = 12.sp)
                },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = BrickGold,
                    unfocusedBorderColor = SteelBorder,
                    focusedTextColor = SteelTextPrimary,
                    unfocusedTextColor = SteelTextPrimary
                )
            )

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterTabChip(
                    text = "全部 (${usageScan.apps.size})",
                    selected = filterMode == 0,
                    onClick = { filterMode = 0 },
                    modifier = Modifier.weight(1f)
                )
                FilterTabChip(
                    text = "已封锁 (${state.blockedPackages.size})",
                    selected = filterMode == 1,
                    onClick = { filterMode = 1 },
                    modifier = Modifier.weight(1f)
                )
                FilterTabChip(
                    text = "本机已装 (${usageScan.installedCount})",
                    selected = filterMode == 2,
                    onClick = { filterMode = 2 },
                    modifier = Modifier.weight(1f)
                )
            }

            if (state.isBrickLocked) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "🔒 提示：锁机期间仅允许新增封锁应用，禁止移除已封锁黑名单！",
                    color = BrickAmber,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        items(filteredApps, key = { it.packageName }) { app ->
            val isBlocked = app.packageName in state.blockedPackages
            // 锁机期间禁止取消勾选逃避封锁，只允许新加入黑名单
            val canToggle = !state.isBrickLocked || !isBlocked
            AppUsageRowCard(
                item = app,
                isBlocked = isBlocked,
                maxMinutes = maxMinutes,
                canToggle = canToggle,
                onToggle = {
                    if (canToggle) {
                        onToggleBlockedApp(app.packageName)
                    }
                }
            )
        }

        item {
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun AppUsageRowCard(
    item: ScannedAppItem,
    isBlocked: Boolean,
    maxMinutes: Int,
    canToggle: Boolean,
    onToggle: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = canToggle) { onToggle() },
        shape = RoundedCornerShape(14.dp),
        color = if (isBlocked) Color(0xFF171612) else ObsidianSurface,
        border = BorderStroke(
            1.dp,
            if (isBlocked) BrickGold.copy(alpha = 0.55f) else SteelBorder
        )
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(text = item.emoji, fontSize = 22.sp)
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = item.appName,
                            color = SteelTextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Surface(
                            color = if (item.isInstalledOnDevice) BrickEmerald.copy(alpha = 0.16f) else SteelBorder,
                            shape = RoundedCornerShape(4.dp)
                        ) {
                            Text(
                                text = if (item.isInstalledOnDevice) "本机已装" else "预置包名",
                                color = if (item.isInstalledOnDevice) BrickEmerald else SteelTextSecondary,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                            )
                        }
                    }
                    Text(
                        text = item.packageName,
                        color = SteelTextMuted,
                        fontSize = 10.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = if (item.isDemoUsage) "演示 ${item.todayMinutes}m" else "今日 ${item.todayMinutes}m",
                        color = if (item.todayMinutes >= 45) BrickAmber else BrickGoldBright,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Switch(
                        checked = isBlocked,
                        onCheckedChange = { if (canToggle) onToggle() },
                        enabled = canToggle,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = ObsidianBg,
                            checkedTrackColor = BrickGold,
                            uncheckedThumbColor = SteelTextSecondary,
                            uncheckedTrackColor = ObsidianElevated
                        )
                    )
                }
            }

            val ratio = (item.todayMinutes.toFloat() / maxMinutes.toFloat()).coerceIn(0.03f, 1f)
            LinearProgressIndicator(
                progress = { ratio },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(RoundedCornerShape(99.dp)),
                color = if (isBlocked) BrickGold else SteelTextMuted,
                trackColor = ObsidianElevated,
                strokeCap = StrokeCap.Round
            )
        }
    }
}

@Composable
private fun NfcBrickTokenTab(
    state: BrickLockState,
    isNfcHardwareSupported: Boolean,
    isNfcEnabled: Boolean,
    isPairingNfc: Boolean,
    onOpenNfcSettings: () -> Unit,
    onToggleNfcPairingMode: (Boolean, String) -> Unit,
    onBindVirtualToken: (String) -> Unit,
    onUnbindToken: () -> Unit
) {
    var nicknameInput by remember(state.boundNfcNickname) {
        mutableStateOf(state.boundNfcNickname.ifBlank { "玄关门禁卡 / 公交卡" })
    }

    val radarPulse = rememberInfiniteTransition(label = "nfcRadar")
    val radarRadius by radarPulse.animateFloat(
        initialValue = 0.65f,
        targetValue = 1.05f,
        animationSpec = infiniteRepeatable(
            animation = tween(1300, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "nfcWave"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        // 1. 本机 NFC 硬件状态诊断卡
        IndustrialCard {
            Text(
                text = "📡 本机物理 NFC 读卡器硬件诊断",
                color = BrickGoldBright,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(8.dp))

            val hwDesc = when {
                isNfcHardwareSupported && isNfcEnabled ->
                    "✅ 硬件就绪 · NfcAdapter ReaderMode 已激活（支持读取公交卡 / 门禁卡 / 校园卡 / NTAG 贴纸物理十六进制 UID）"
                isNfcHardwareSupported && !isNfcEnabled ->
                    "⚠️ 本机具备 NFC 芯片，但系统 NFC 开关已关闭，请先开启系统 NFC"
                else ->
                    "ℹ️ 当前设备未配备物理 NFC 芯片，已自动启用虚拟信物配对与 45 字清醒誓言兜底锁"
            }
            Text(
                text = hwDesc,
                color = if (isNfcHardwareSupported && isNfcEnabled) BrickEmerald else BrickAmber,
                fontSize = 12.sp,
                lineHeight = 18.sp
            )

            if (isNfcHardwareSupported && !isNfcEnabled) {
                Spacer(modifier = Modifier.height(10.dp))
                GoldPrimaryButton(
                    text = "前往系统设置打开 NFC 开关 ›",
                    onClick = onOpenNfcSettings
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // 2. 当前已绑定玄关断网砖信物卡片
        IndustrialCard(
            borderColor = if (state.boundNfcUid.isNotBlank()) BrickGold else SteelBorder
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "🏷️ 专属玄关断网砖信物档案",
                    color = SteelTextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Surface(
                    color = if (state.boundNfcUid.isNotBlank()) BrickGold.copy(alpha = 0.2f) else ObsidianElevated,
                    shape = RoundedCornerShape(99.dp)
                ) {
                    Text(
                        text = if (state.boundNfcUid.isNotBlank()) "已绑定专属 UID" else "未绑定指定卡",
                        color = if (state.boundNfcUid.isNotBlank()) BrickGoldBright else SteelTextSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            if (state.boundNfcUid.isNotBlank()) {
                Surface(
                    color = ObsidianElevated,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, BrickGold.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            text = "信物名称：${state.boundNfcNickname}",
                            color = SteelTextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "物理 UID：${state.boundNfcUid}",
                            color = BrickGoldBright,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 1.sp
                        )
                        if (state.boundNfcTech.isNotBlank()) {
                            Text(
                                text = "协议栈：${state.boundNfcTech}",
                                color = SteelTextSecondary,
                                fontSize = 11.sp,
                                modifier = Modifier.padding(top = 3.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                if (!state.isBrickLocked) {
                    OutlinedButton(
                        onClick = onUnbindToken,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, BrickCrimson.copy(alpha = 0.6f))
                    ) {
                        Text("解除当前 NFC 信物绑定", color = BrickCrimson, fontSize = 12.sp)
                    }
                } else {
                    Text(
                        text = "🔒 硬核锁机生效期间，信物档案已物理防篡改锁定，无法解绑或更换卡号！",
                        color = BrickAmber,
                        fontSize = 11.sp
                    )
                }
            } else {
                Text(
                    text = "把一张闲置公交卡、小区门禁卡、酒店房卡或 ¥1 元 NFC 贴纸贴在玄关鞋柜或客厅冰箱上，在下方一碰录入它的物理 UID。锁机后你必须真正起身走到玄关刷这张卡才能解锁！",
                    color = SteelTextSecondary,
                    fontSize = 12.sp,
                    lineHeight = 19.sp
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // 3. 感应配对雷达区
        if (!state.isBrickLocked) {
            IndustrialCard(
                borderColor = if (isPairingNfc) BrickGoldBright else SteelBorder
            ) {
                Text(
                    text = "⚡ 一碰录入实体 NFC 卡序列号",
                    color = BrickGoldBright,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(10.dp))

                OutlinedTextField(
                    value = nicknameInput,
                    onValueChange = { nicknameInput = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("给这张玄关信物起个名字", fontSize = 12.sp) },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = BrickGold,
                        unfocusedBorderColor = SteelBorder,
                        focusedTextColor = SteelTextPrimary,
                        unfocusedTextColor = SteelTextPrimary
                    )
                )

                if (isPairingNfc) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(150.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Canvas(modifier = Modifier.size(135.dp)) {
                            val r = (size.minDimension / 2f) * radarRadius
                            drawCircle(
                                color = BrickGold.copy(alpha = (1.1f - radarRadius).coerceIn(0.08f, 0.45f)),
                                radius = r,
                                style = Stroke(width = 3.dp.toPx())
                            )
                            drawCircle(
                                color = BrickGold.copy(alpha = 0.2f),
                                radius = size.minDimension * 0.28f
                            )
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("📲", fontSize = 30.sp)
                            Text(
                                text = "请将实体 NFC 卡片贴近手机背面...",
                                color = BrickGoldBright,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(top = 6.dp)
                            )
                        }
                    }
                } else {
                    Spacer(modifier = Modifier.height(12.dp))
                }

                if (isNfcHardwareSupported && isNfcEnabled) {
                    GoldPrimaryButton(
                        text = if (isPairingNfc) "取消感应等待" else "🏷️ 开启 NFC 感应 · 贴卡绑定专属 UID",
                        containerColor = if (isPairingNfc) BrickAmber else BrickGold,
                        onClick = { onToggleNfcPairingMode(!isPairingNfc, nicknameInput) }
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                }

                OutlinedButton(
                    onClick = { onBindVirtualToken(nicknameInput) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, SteelBorder)
                ) {
                    Text(
                        text = "🧪 手头暂无实体卡？生成测试用虚拟信物 UID",
                        color = SteelTextSecondary,
                        fontSize = 12.sp
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))
    }
}

@Composable
private fun DetoxAndWidgetTab(
    state: BrickLockState,
    nowEpochMs: Long,
    installedWidgetCount: Int,
    onResetDetoxStreak: () -> Unit,
    onPinHomeWidget: () -> Unit,
    onRefreshHomeWidget: () -> Unit,
    onReopenOnboarding: () -> Unit
) {
    var confirmRelapseReset by remember { mutableStateOf(false) }

    val detoxElapsedSec = ((nowEpochMs - state.detoxStartEpochMs).coerceAtLeast(0L)) / 1000L
    val days = detoxElapsedSec / 86_400L
    val hours = (detoxElapsedSec % 86_400L) / 3600L
    val minutes = (detoxElapsedSec % 3600L) / 60L
    val seconds = detoxElapsedSec % 60L
    val totalElapsedHours = detoxElapsedSec / 3600.0

    val (stageIdx, stagePct, activeMilestone) = BrickLockRepository.computeNeuroProgress(
        state.detoxStartEpochMs,
        nowEpochMs
    )

    if (confirmRelapseReset) {
        AlertDialog(
            onDismissRequest = { confirmRelapseReset = false },
            containerColor = ObsidianSurface,
            title = {
                Text("坦白破戒并重置戒断秒表？", color = SteelTextPrimary, fontWeight = FontWeight.Bold)
            },
            text = {
                Text(
                    "诚实面对失控是重塑前额叶的第一步。历史最高连胜时长将被保留，当前连胜秒表将从 00:00:00 重新起跑。",
                    color = SteelTextSecondary,
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmRelapseReset = false
                        onResetDetoxStreak()
                    }
                ) {
                    Text("确认重置连胜", color = BrickCrimson, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmRelapseReset = false }) {
                    Text("取消", color = SteelTextSecondary)
                }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        // 1. Quittr 式多巴胺戒断连胜秒表
        IndustrialCard(borderColor = BrickGold.copy(alpha = 0.65f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "🔥 多巴胺戒断清醒连胜秒表",
                    color = BrickGoldBright,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "阶段 $stageIdx / 5",
                    color = BrickEmerald,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.Bottom
            ) {
                StopwatchUnitBox(String.format(Locale.US, "%02d", days), "天")
                Spacer(modifier = Modifier.width(8.dp))
                StopwatchUnitBox(String.format(Locale.US, "%02d", hours), "时")
                Spacer(modifier = Modifier.width(8.dp))
                StopwatchUnitBox(String.format(Locale.US, "%02d", minutes), "分")
                Spacer(modifier = Modifier.width(8.dp))
                StopwatchUnitBox(String.format(Locale.US, "%02d", seconds), "秒")
            }

            Spacer(modifier = Modifier.height(14.dp))

            Text(
                text = "当前修复：${activeMilestone.title} ($stagePct%)",
                color = SteelTextPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.height(6.dp))
            LinearProgressIndicator(
                progress = { stagePct / 100f },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(7.dp)
                    .clip(RoundedCornerShape(99.dp)),
                color = BrickGold,
                trackColor = ObsidianElevated,
                strokeCap = StrokeCap.Round
            )

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "累计专注锁机：${state.accumulatedLockedMinutes} 分钟 · 最高记录：${maxOf(state.bestDetoxHours, totalElapsedHours.toInt())}h",
                    color = SteelTextSecondary,
                    fontSize = 11.sp
                )
                Text(
                    text = "破戒重置",
                    color = BrickCrimson,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.clickable { confirmRelapseReset = true }
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // 2. 原生 Android 桌面小组件卡片 (BrickAppWidgetProvider)
        IndustrialCard(borderColor = BrickEmerald.copy(alpha = 0.55f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "📲 原生 Android 主屏幕桌面小组件",
                    color = BrickGoldBright,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = if (installedWidgetCount > 0) "桌面已挂载 ${installedWidgetCount} 个 ✓" else "待添加至桌面",
                    color = if (installedWidgetCount > 0) BrickEmerald else SteelTextSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            // 1:1 桌面小组件黑金预览图
            Surface(
                color = Color(0xFF101218),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.5.dp, BrickGold.copy(alpha = 0.6f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "🧱 BRICKLOCK · 硬核断网锁",
                            color = BrickGold,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (state.isBrickLocked) "🔒 硬核封锁中" else "🛡️ 待命守护中",
                            color = if (state.isBrickLocked) BrickAmber else BrickEmerald,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = String.format(Locale.CHINA, "戒断连胜 %d 天 %02d 小时", days, hours),
                        color = SteelTextPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = "阶段 $stageIdx/5 · 累计拦截 ${state.totalInterceptCount} 次",
                        color = SteelTextSecondary,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(top = 2.dp, bottom = 8.dp)
                    )
                    LinearProgressIndicator(
                        progress = { stagePct / 100f },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(5.dp)
                            .clip(RoundedCornerShape(99.dp)),
                        color = BrickGold,
                        trackColor = ObsidianElevated
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                GoldPrimaryButton(
                    text = "📌 一键固定到桌面",
                    onClick = onPinHomeWidget,
                    modifier = Modifier.weight(1.3f)
                )
                OutlinedButton(
                    onClick = onRefreshHomeWidget,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, SteelBorder),
                    modifier = Modifier
                        .weight(1f)
                        .height(52.dp)
                ) {
                    Text("🔄 同步小组件", color = SteelTextPrimary, fontSize = 12.sp)
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // 3. 大脑前额叶 5 阶段神经修复路线图
        IndustrialCard {
            Text(
                text = "🧠 大脑前额叶皮层 90 天恢复阶段",
                color = BrickGoldBright,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(10.dp))

            BrickLockRepository.NEURO_MILESTONES.forEach { milestone ->
                val itemPct = ((totalElapsedHours / milestone.targetHours) * 100.0)
                    .toInt()
                    .coerceIn(0, 100)
                val unlocked = itemPct >= 100
                Column(modifier = Modifier.padding(vertical = 6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${if (unlocked) "✅" else "⏳"} ${milestone.title}",
                            color = if (unlocked) BrickEmerald else SteelTextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "${itemPct}%",
                            color = if (unlocked) BrickEmerald else BrickGoldBright,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                    Text(
                        text = milestone.description,
                        color = SteelTextSecondary,
                        fontSize = 11.sp,
                        lineHeight = 16.sp,
                        modifier = Modifier.padding(top = 3.dp, bottom = 5.dp)
                    )
                    LinearProgressIndicator(
                        progress = { itemPct / 100f },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(RoundedCornerShape(99.dp)),
                        color = if (unlocked) BrickEmerald else BrickGold,
                        trackColor = ObsidianElevated
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            OutlinedButton(
                onClick = onReopenOnboarding,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, SteelBorder)
            ) {
                Text("🩺 重新查看多巴胺痛点诊断账单", color = SteelTextSecondary, fontSize = 12.sp)
            }
        }

        Spacer(modifier = Modifier.height(20.dp))
    }
}

@Composable
private fun PermissionPill(
    title: String,
    statusText: String,
    isReady: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        modifier = modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(10.dp),
        color = if (isReady) BrickEmerald.copy(alpha = 0.13f) else ObsidianElevated,
        border = BorderStroke(
            1.dp,
            if (isReady) BrickEmerald.copy(alpha = 0.6f) else BrickGold.copy(alpha = 0.45f)
        )
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = title,
                color = SteelTextPrimary,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
            Text(
                text = statusText,
                color = if (isReady) BrickEmerald else BrickGoldBright,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(top = 3.dp),
                maxLines = 1
            )
        }
    }
}

@Composable
private fun StatMiniCard(
    value: String,
    label: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = ObsidianElevated,
        border = BorderStroke(1.dp, SteelBorder)
    ) {
        Column(
            modifier = Modifier.padding(vertical = 9.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = value,
                color = BrickGoldBright,
                fontSize = 15.sp,
                fontWeight = FontWeight.ExtraBold
            )
            Text(
                text = label,
                color = SteelTextSecondary,
                fontSize = 10.sp,
                modifier = Modifier.padding(top = 2.dp),
                maxLines = 1
            )
        }
    }
}

@Composable
private fun FilterTabChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(9.dp),
        color = if (selected) BrickGold.copy(alpha = 0.2f) else ObsidianSurface,
        border = BorderStroke(1.dp, if (selected) BrickGold else SteelBorder)
    ) {
        Text(
            text = text,
            color = if (selected) BrickGoldBright else SteelTextSecondary,
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp)
        )
    }
}

@Composable
private fun StopwatchUnitBox(number: String, unit: String) {
    Surface(
        color = ObsidianElevated,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, BrickGold.copy(alpha = 0.45f))
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 13.dp, vertical = 9.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = number,
                color = BrickGoldBright,
                fontSize = 23.sp,
                fontWeight = FontWeight.ExtraBold
            )
            Text(
                text = unit,
                color = SteelTextSecondary,
                fontSize = 10.sp
            )
        }
    }
}

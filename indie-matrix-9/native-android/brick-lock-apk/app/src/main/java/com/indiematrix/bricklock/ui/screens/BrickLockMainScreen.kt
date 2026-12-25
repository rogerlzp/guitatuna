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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.indiematrix.bricklock.data.BrickLockRepository
import com.indiematrix.bricklock.data.BrickLockState
import com.indiematrix.bricklock.data.ScannedAppItem
import com.indiematrix.bricklock.data.UsageScanResult
import com.indiematrix.bricklock.ui.theme.BrassNameplateCard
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
import com.indiematrix.bricklock.ui.theme.VaultGlyph
import com.indiematrix.bricklock.ui.theme.VaultGlyphKind
import com.indiematrix.bricklock.ui.theme.VelvetLiner
import com.indiematrix.bricklock.ui.theme.VelvetLinerDeep
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

enum class MainNavTab(val glyph: VaultGlyphKind, val label: String) {
    SHIELD(VaultGlyphKind.VAULT_WHEEL, "保险柜"),
    APPS(VaultGlyphKind.APP_GRID, "常刷应用"),
    NFC(VaultGlyphKind.NFC_PLAQUE, "玄关信物"),
    DETOX(VaultGlyphKind.STREAK_DIAL, "连胜记录")
}

private data class LockPresetOption(
    val minutes: Int,
    val title: String,
    val subtitle: String
)

private val LOCK_PRESETS = listOf(
    LockPresetOption(15, "15 分钟试锁", "免配对 · 到点自动开"),
    LockPresetOption(25, "25 分钟专注", "短时收心"),
    LockPresetOption(60, "60 分钟深潜", "整块读写"),
    LockPresetOption(0, "玄关信物锁", "轻碰卡片才开栓")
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
    onStartBreather: () -> Unit,
    onResumeBreather: () -> Unit,
    onUpdatePledge: (String) -> Unit,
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

    val remBreatherSec = BrickLockRepository.computeRemainingBreatherSeconds(
        state.pauseUntilEpochMs,
        nowEpochMs
    )
    val isPaused = state.isBrickLocked && remBreatherSec > 0L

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
                        VaultGlyph(
                            kind = if (state.isBrickLocked && !isPaused) VaultGlyphKind.BOLT_LOCK else VaultGlyphKind.VAULT_WHEEL,
                            tint = BrickGoldBright,
                            size = 20.dp
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = "BRICKLOCK · 专注保险柜",
                                color = BrickGoldBright,
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 0.6.sp
                            )
                            Text(
                                text = "铸铁机械锁 · 离线本机保存",
                                color = SteelTextMuted,
                                fontSize = 10.sp
                            )
                        }
                    }

                    Surface(
                        color = when {
                            isPaused -> ObsidianElevated
                            state.isBrickLocked -> VelvetLiner
                            else -> ObsidianSurface
                        },
                        shape = RoundedCornerShape(3.dp),
                        border = BorderStroke(
                            1.dp,
                            when {
                                isPaused -> BrickAmber
                                state.isBrickLocked -> BrickGold
                                else -> SteelBorder
                            }
                        )
                    ) {
                        Text(
                            text = when {
                                isPaused -> "歇口气"
                                state.isBrickLocked -> "已落锁"
                                else -> "待命中"
                            },
                            color = when {
                                isPaused || state.isBrickLocked -> BrickGoldBright
                                else -> SteelTextSecondary
                            },
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }

                if (nfcBannerMessage.isNotBlank()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Surface(
                        color = Color(0xFF261E12),
                        shape = RoundedCornerShape(3.dp),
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
                            Text("×", color = SteelTextSecondary, fontSize = 14.sp)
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
                            shape = RoundedCornerShape(3.dp),
                            color = if (active) Color(0xFF282012) else Color.Transparent,
                            border = if (active) BorderStroke(1.dp, BrickGold) else null
                        ) {
                            Column(
                                modifier = Modifier.padding(vertical = 7.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                VaultGlyph(
                                    kind = tab.glyph,
                                    tint = if (active) BrickGoldBright else SteelTextMuted,
                                    size = 18.dp
                                )
                                Text(
                                    text = tab.label,
                                    color = if (active) BrickGoldBright else SteelTextSecondary,
                                    fontSize = 11.sp,
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                    modifier = Modifier.padding(top = 3.dp)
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
                    isPaused = isPaused,
                    remBreatherSec = remBreatherSec,
                    isAccessibilityEnabled = isAccessibilityEnabled,
                    hasUsagePermission = usageScan.hasUsagePermission,
                    isNfcHardwareSupported = isNfcHardwareSupported,
                    isNfcEnabled = isNfcEnabled,
                    onOpenAccessibilitySettings = onOpenAccessibilitySettings,
                    onOpenUsageSettings = onOpenUsageSettings,
                    onSwitchToNfcTab = { selectedTab = MainNavTab.NFC },
                    onSwitchToAppsTab = { selectedTab = MainNavTab.APPS },
                    onEngageLock = onEngageLock,
                    onStartBreather = onStartBreather,
                    onResumeBreather = onResumeBreather,
                    onUpdatePledge = onUpdatePledge,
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
    isPaused: Boolean,
    remBreatherSec: Long,
    isAccessibilityEnabled: Boolean,
    hasUsagePermission: Boolean,
    isNfcHardwareSupported: Boolean,
    isNfcEnabled: Boolean,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenUsageSettings: () -> Unit,
    onSwitchToNfcTab: () -> Unit,
    onSwitchToAppsTab: () -> Unit,
    onEngageLock: (durationMinutes: Int, sceneLabel: String) -> Unit,
    onStartBreather: () -> Unit,
    onResumeBreather: () -> Unit,
    onUpdatePledge: (String) -> Unit,
    onRequestUnlockModal: () -> Unit,
    onPreviewInterceptShield: () -> Unit
) {
    var selectedPresetIndex by remember { mutableIntStateOf(0) }
    var showEditPledge by remember { mutableStateOf(false) }
    var pledgeDraft by remember(state.userPledge) { mutableStateOf(state.userPledge) }

    val pulse = rememberInfiniteTransition(label = "vaultPulse")
    val ringScale by pulse.animateFloat(
        initialValue = 0.92f,
        targetValue = 1.04f,
        animationSpec = infiniteRepeatable(
            animation = tween(1800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "vaultScale"
    )

    if (showEditPledge) {
        AlertDialog(
            onDismissRequest = { showEditPledge = false },
            containerColor = ObsidianSurface,
            shape = RoundedCornerShape(4.dp),
            title = {
                Text("刻写黄铜铭牌誓言", color = BrickGoldBright, fontWeight = FontWeight.Bold)
            },
            text = {
                OutlinedTextField(
                    value = pledgeDraft,
                    onValueChange = { if (it.length <= 48) pledgeDraft = it },
                    singleLine = false,
                    minLines = 2,
                    label = { Text("最多 48 字，停 3 秒时给你看", fontSize = 11.sp) },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = BrickGold,
                        unfocusedBorderColor = SteelBorder,
                        focusedTextColor = SteelTextPrimary,
                        unfocusedTextColor = SteelTextPrimary
                    )
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onUpdatePledge(pledgeDraft)
                        showEditPledge = false
                    }
                ) {
                    Text("刻上铭牌", color = BrickGoldBright, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showEditPledge = false }) {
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
        // 1. 黄铜铭牌誓言（点击可改写）
        BrassNameplateCard(
            pledge = state.userPledge,
            modifier = Modifier.clickable {
                pledgeDraft = state.userPledge
                showEditPledge = true
            }
        )

        Spacer(modifier = Modifier.height(12.dp))

        // 2. 铸铁保险柜主门板
        if (!state.isBrickLocked) {
            IndustrialCard(
                borderColor = BrickGold.copy(alpha = 0.72f),
                contentPadding = PaddingValues(16.dp)
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // 铸铁轮盘徽记
                    Box(
                        modifier = Modifier.size(116.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val r = size.minDimension / 2f
                            drawCircle(
                                color = Color(0xFF12110F),
                                radius = r
                            )
                            drawCircle(
                                color = BrickGold,
                                radius = r * 0.90f,
                                style = Stroke(width = 2.dp.toPx())
                            )
                            drawCircle(
                                color = SteelBorder,
                                radius = r * 0.72f,
                                style = Stroke(width = 1.dp.toPx())
                            )
                            // 8 根轮盘刻度
                            for (i in 0 until 8) {
                                val rad = (i * 45.0) * PI / 180.0
                                val inner = r * 0.74f
                                val outer = r * 0.88f
                                drawLine(
                                    color = BrickGold.copy(alpha = 0.65f),
                                    start = Offset(
                                        center.x + (inner * cos(rad)).toFloat(),
                                        center.y + (inner * sin(rad)).toFloat()
                                    ),
                                    end = Offset(
                                        center.x + (outer * cos(rad)).toFloat(),
                                        center.y + (outer * sin(rad)).toFloat()
                                    ),
                                    strokeWidth = 1.6.dp.toPx()
                                )
                            }
                        }
                        VaultGlyph(
                            kind = VaultGlyphKind.VAULT_WHEEL,
                            tint = BrickGoldBright,
                            size = 44.dp
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "先试一次放下手机",
                        color = SteelTextPrimary,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = "免绑卡 · 已选 ${state.blockedPackages.size} 款常刷应用",
                        color = SteelTextSecondary,
                        fontSize = 12.sp,
                        modifier = Modifier
                            .padding(top = 3.dp)
                            .clickable { onSwitchToAppsTab() }
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                // 首日免配对核心动作：一键试锁 15 分钟
                GoldPrimaryButton(
                    text = "一键试锁 15 分钟（免配对 · 到点自动开）",
                    onClick = { onEngageLock(BrickLockRepository.TRIAL_LOCK_MINUTES, "试锁 15 分钟") }
                )

                Spacer(modifier = Modifier.height(12.dp))

                // 2x2 时长挡位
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
                                    shape = RoundedCornerShape(3.dp),
                                    color = if (selected) Color(0xFF2A2112) else ObsidianElevated,
                                    border = BorderStroke(
                                        1.dp,
                                        if (selected) BrickGold else SteelBorder
                                    )
                                ) {
                                    Column(modifier = Modifier.padding(10.dp)) {
                                        Text(
                                            text = preset.title,
                                            color = if (selected) BrickGoldBright else SteelTextPrimary,
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = preset.subtitle,
                                            color = SteelTextSecondary,
                                            fontSize = 10.5.sp,
                                            modifier = Modifier.padding(top = 2.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                val chosen = LOCK_PRESETS[selectedPresetIndex]
                if (selectedPresetIndex != 0) {
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = { onEngageLock(chosen.minutes, chosen.title) },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(4.dp),
                        border = BorderStroke(1.dp, BrickGold)
                    ) {
                        Text(
                            text = "按「${chosen.title}」落锁",
                            color = BrickGoldBright,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // 进阶物理信物入口（不阻断首日试锁）
                Surface(
                    color = ObsidianElevated,
                    shape = RoundedCornerShape(3.dp),
                    border = BorderStroke(1.dp, SteelBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSwitchToNfcTab() }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            VaultGlyph(
                                kind = VaultGlyphKind.NFC_PLAQUE,
                                tint = BrickGold,
                                size = 18.dp
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = if (state.boundNfcUid.isNotBlank()) {
                                        "已绑玄关信物 · ${state.boundNfcNickname}"
                                    } else {
                                        "进阶：绑定玄关信物 · 解锁真物理隔离"
                                    },
                                    color = SteelTextPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = if (state.boundNfcUid.isNotBlank()) {
                                        state.boundNfcUid
                                    } else {
                                        "公交卡 / 门禁卡 / 贴纸均可，放在客厅或玄关"
                                    },
                                    color = SteelTextMuted,
                                    fontSize = 10.5.sp
                                )
                            }
                        }
                        Text("›", color = BrickGoldBright, fontSize = 18.sp)
                    }
                }
            }
        } else {
            // 已落锁：绒布内衬保险柜内腔
            val elapsedSec = ((nowEpochMs - state.lockStartEpochMs).coerceAtLeast(0L)) / 1000L
            val displaySec = if (state.lockDurationMinutes > 0) {
                ((state.lockDurationMinutes * 60L) - elapsedSec).coerceAtLeast(0L)
            } else {
                elapsedSec
            }
            val hh = displaySec / 3600L
            val mm = (displaySec % 3600L) / 60L
            val ss = displaySec % 60L

            IndustrialCard(
                borderColor = BrickGold,
                backgroundColor = if (isPaused) ObsidianElevated else VelvetLiner,
                contentPadding = PaddingValues(18.dp)
            ) {
                if (isPaused) {
                    val pMin = remBreatherSec / 60L
                    val pSec = remBreatherSec % 60L
                    Surface(
                        color = Color(0xFF2B2212),
                        shape = RoundedCornerShape(3.dp),
                        border = BorderStroke(1.dp, BrickGoldBright),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 14.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                VaultGlyph(
                                    kind = VaultGlyphKind.BREATHER_PAUSE,
                                    tint = BrickGoldBright,
                                    size = 18.dp
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = String.format(Locale.US, "歇口气中 · %02d:%02d 后自动落锁", pMin, pSec),
                                    color = BrickGoldBright,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Text(
                                text = "立即续锁",
                                color = SteelTextPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.clickable { onResumeBreather() }
                            )
                        }
                    }
                }

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier.size(144.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val r = (size.minDimension / 2f) * if (isPaused) 0.94f else ringScale
                            drawCircle(
                                color = VelvetLinerDeep,
                                radius = r
                            )
                            drawCircle(
                                color = BrickGoldBright,
                                radius = r * 0.84f,
                                style = Stroke(width = 2.5.dp.toPx())
                            )
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            VaultGlyph(
                                kind = if (isPaused) VaultGlyphKind.BREATHER_PAUSE else VaultGlyphKind.BOLT_LOCK,
                                tint = BrickGoldBright,
                                size = 26.dp
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = String.format(Locale.US, "%02d:%02d:%02d", hh, mm, ss),
                                color = SteelTextPrimary,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 21.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Text(
                                text = if (state.lockDurationMinutes > 0) "剩余 · ${state.lockSceneLabel}" else "已守住 · ${state.lockSceneLabel}",
                                color = BrickGoldBright,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        StatMiniCard(
                            value = "${state.blockedPackages.size} 款",
                            label = "已拦应用",
                            modifier = Modifier.weight(1f)
                        )
                        StatMiniCard(
                            value = "${state.todayInterceptCount} 次",
                            label = "今日拦下",
                            modifier = Modifier.weight(1f)
                        )
                        StatMiniCard(
                            value = "${state.totalInterceptCount} 次",
                            label = "累计守住",
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    GoldPrimaryButton(
                        text = "申请开栓（玄关信物 / 冷静核验）",
                        onClick = onRequestUnlockModal
                    )

                    if (!isPaused && state.pauseUsedCount < 1) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Button(
                            onClick = onStartBreather,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(46.dp),
                            shape = RoundedCornerShape(4.dp),
                            border = BorderStroke(1.dp, BrickGold),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ObsidianBg,
                                contentColor = BrickGoldBright
                            )
                        ) {
                            Text("先歇 10 分钟（到点自动续锁）", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // 3. 系统守护状态（退居主操作之下）
        IndustrialCard(contentPadding = PaddingValues(13.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PermissionPill(
                    title = "无障碍守护",
                    statusText = if (isAccessibilityEnabled) "已开启" else "去开启 ›",
                    isReady = isAccessibilityEnabled,
                    modifier = Modifier.weight(1f),
                    onClick = onOpenAccessibilitySettings
                )
                PermissionPill(
                    title = "时长统计",
                    statusText = if (hasUsagePermission) "已授权" else "去授权 ›",
                    isReady = hasUsagePermission,
                    modifier = Modifier.weight(1f),
                    onClick = onOpenUsageSettings
                )
                PermissionPill(
                    title = "玄关信物",
                    statusText = when {
                        state.boundNfcUid.isNotBlank() -> "已配对"
                        isNfcHardwareSupported && isNfcEnabled -> "可选配 ›"
                        isNfcHardwareSupported -> "NFC关 ›"
                        else -> "免卡可用"
                    },
                    isReady = state.boundNfcUid.isNotBlank(),
                    modifier = Modifier.weight(1f),
                    onClick = onSwitchToNfcTab
                )
            }

            Spacer(modifier = Modifier.height(8.dp))
            OutlinedButton(
                onClick = onPreviewInterceptShield,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(3.dp),
                border = BorderStroke(1.dp, SteelBorder)
            ) {
                Text(
                    text = "预览 3 秒冷静摩擦页",
                    color = SteelTextSecondary,
                    fontSize = 12.sp
                )
            }
        }

        Spacer(modifier = Modifier.height(18.dp))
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
    var filterMode by remember { mutableIntStateOf(0) }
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
                borderColor = if (usageScan.hasUsagePermission) BrickEmerald.copy(alpha = 0.65f) else BrickGold.copy(alpha = 0.65f)
            ) {
                Text(
                    text = if (usageScan.hasUsagePermission) {
                        "已读取本机今日真实屏幕时长"
                    } else {
                        "尚未授权时长统计（当前显示参考示例）"
                    },
                    color = if (usageScan.hasUsagePermission) BrickEmerald else BrickGoldBright,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
                val hrs = usageScan.totalTodayScreenMinutes / 60
                val mins = usageScan.totalTodayScreenMinutes % 60
                Text(
                    text = "今日累计：${hrs} 小时 ${mins} 分 · 本机应用 ${usageScan.installedCount} 款",
                    color = SteelTextSecondary,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(top = 4.dp)
                )

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (!usageScan.hasUsagePermission) {
                        GoldPrimaryButton(
                            text = "授权读取真实屏幕时长 ›",
                            onClick = onOpenUsageSettings,
                            modifier = Modifier.weight(1f)
                        )
                    } else {
                        OutlinedButton(
                            onClick = onRefreshScan,
                            shape = RoundedCornerShape(3.dp),
                            border = BorderStroke(1.dp, BrickGold),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("刷新今日分钟数", color = BrickGoldBright, fontSize = 12.sp)
                        }
                        OutlinedButton(
                            onClick = onSelectDefaultBlackholes,
                            shape = RoundedCornerShape(3.dp),
                            border = BorderStroke(1.dp, SteelBorder),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("勾选常刷应用", color = SteelTextPrimary, fontSize = 12.sp)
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
                    Text("搜索应用名或包名...", fontSize = 12.sp)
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
                    text = "已锁 (${state.blockedPackages.size})",
                    selected = filterMode == 1,
                    onClick = { filterMode = 1 },
                    modifier = Modifier.weight(1f)
                )
                FilterTabChip(
                    text = "已装 (${usageScan.installedCount})",
                    selected = filterMode == 2,
                    onClick = { filterMode = 2 },
                    modifier = Modifier.weight(1f)
                )
            }

            if (state.isBrickLocked) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "落锁期间只允许新增应用，不可移除已锁名单。",
                    color = BrickAmber,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        items(filteredApps, key = { it.packageName }) { app ->
            val isBlocked = app.packageName in state.blockedPackages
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

        item { Spacer(modifier = Modifier.height(16.dp)) }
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
        shape = RoundedCornerShape(4.dp),
        color = if (isBlocked) Color(0xFF231D15) else ObsidianSurface,
        border = BorderStroke(
            1.dp,
            if (isBlocked) BrickGold.copy(alpha = 0.6f) else SteelBorder
        )
    ) {
        Column(modifier = Modifier.padding(horizontal = 13.dp, vertical = 10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(3.dp),
                    color = ObsidianElevated,
                    border = BorderStroke(1.dp, if (isBlocked) BrickGold else SteelBorder)
                ) {
                    Text(
                        text = item.category.take(2),
                        color = if (isBlocked) BrickGoldBright else SteelTextSecondary,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 7.dp)
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = item.appName,
                            color = SteelTextPrimary,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Surface(
                            color = if (item.isInstalledOnDevice) Color(0xFF232920) else ObsidianElevated,
                            shape = RoundedCornerShape(2.dp)
                        ) {
                            Text(
                                text = if (item.isInstalledOnDevice) "已装" else "预置",
                                color = if (item.isInstalledOnDevice) BrickEmerald else SteelTextMuted,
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
                        text = if (item.isDemoUsage) "示例 ${item.todayMinutes}m" else "今日 ${item.todayMinutes}m",
                        color = if (item.todayMinutes >= 45) BrickAmber else BrickGoldBright,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold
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
                    .height(3.dp)
                    .clip(RoundedCornerShape(1.dp)),
                color = if (isBlocked) BrickGold else SteelTextMuted,
                trackColor = ObsidianElevated,
                strokeCap = StrokeCap.Square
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
        mutableStateOf(state.boundNfcNickname.ifBlank { "玄关门禁卡 / 贴纸" })
    }

    val radarPulse = rememberInfiniteTransition(label = "nfcRadar")
    val radarRadius by radarPulse.animateFloat(
        initialValue = 0.68f,
        targetValue = 1.02f,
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
        IndustrialCard {
            Text(
                text = "本机 NFC 感应状态（可选进阶）",
                color = BrickGoldBright,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(6.dp))

            val hwDesc = when {
                isNfcHardwareSupported && isNfcEnabled ->
                    "感应已就绪：可绑定任意公交卡、门禁卡或 NFC 贴纸的物理编号。"
                isNfcHardwareSupported && !isNfcEnabled ->
                    "本机支持 NFC，但系统开关未开。打开后即可绑卡。"
                else ->
                    "本机无 NFC 芯片，仍可正常使用 15 分钟试锁与 45 字手打。"
            }
            Text(
                text = hwDesc,
                color = if (isNfcHardwareSupported && isNfcEnabled) BrickEmerald else SteelTextSecondary,
                fontSize = 12.sp,
                lineHeight = 18.sp
            )

            if (isNfcHardwareSupported && !isNfcEnabled) {
                Spacer(modifier = Modifier.height(10.dp))
                GoldPrimaryButton(
                    text = "去系统设置打开 NFC",
                    onClick = onOpenNfcSettings
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        IndustrialCard(
            borderColor = if (state.boundNfcUid.isNotBlank()) BrickGold else SteelBorder
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "玄关信物档案",
                    color = SteelTextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Surface(
                    color = if (state.boundNfcUid.isNotBlank()) Color(0xFF2B2212) else ObsidianElevated,
                    shape = RoundedCornerShape(3.dp),
                    border = BorderStroke(1.dp, if (state.boundNfcUid.isNotBlank()) BrickGold else SteelBorder)
                ) {
                    Text(
                        text = if (state.boundNfcUid.isNotBlank()) "已绑定" else "未绑定",
                        color = if (state.boundNfcUid.isNotBlank()) BrickGoldBright else SteelTextSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            if (state.boundNfcUid.isNotBlank()) {
                Surface(
                    color = ObsidianElevated,
                    shape = RoundedCornerShape(3.dp),
                    border = BorderStroke(1.dp, BrickGold.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            text = "名称：${state.boundNfcNickname}",
                            color = SteelTextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "编号：${state.boundNfcUid}",
                            color = BrickGoldBright,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        if (state.boundNfcTech.isNotBlank()) {
                            Text(
                                text = "协议：${state.boundNfcTech}",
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
                        shape = RoundedCornerShape(3.dp),
                        border = BorderStroke(1.dp, BrickCrimson.copy(alpha = 0.7f))
                    ) {
                        Text("解除信物绑定", color = BrickCrimson, fontSize = 12.sp)
                    }
                } else {
                    Text(
                        text = "落锁期间信物已锁定，不可解绑或更换。",
                        color = BrickAmber,
                        fontSize = 11.sp
                    )
                }
            } else {
                Text(
                    text = "把一张闲置公交卡或门禁卡贴在玄关门后。绑好后落锁，必须起身走过去轻碰那张卡才能退栓。",
                    color = SteelTextSecondary,
                    fontSize = 12.sp,
                    lineHeight = 19.sp
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        if (!state.isBrickLocked) {
            IndustrialCard(
                borderColor = if (isPairingNfc) BrickGoldBright else SteelBorder
            ) {
                Text(
                    text = "贴卡绑定实体信物",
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
                    label = { Text("信物位置备注", fontSize = 12.sp) },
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
                            .height(142.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Canvas(modifier = Modifier.size(128.dp)) {
                            val r = (size.minDimension / 2f) * radarRadius
                            drawCircle(
                                color = BrickGold.copy(alpha = (1.1f - radarRadius).coerceIn(0.1f, 0.5f)),
                                radius = r,
                                style = Stroke(width = 2.5.dp.toPx())
                            )
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            VaultGlyph(
                                kind = VaultGlyphKind.NFC_PLAQUE,
                                tint = BrickGoldBright,
                                size = 32.dp
                            )
                            Text(
                                text = "请把卡片贴近手机背面...",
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
                        text = if (isPairingNfc) "取消贴卡等待" else "开始贴卡绑定",
                        containerColor = if (isPairingNfc) BrickAmber else BrickGold,
                        onClick = { onToggleNfcPairingMode(!isPairingNfc, nicknameInput) }
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                }

                OutlinedButton(
                    onClick = { onBindVirtualToken(nicknameInput) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(3.dp),
                    border = BorderStroke(1.dp, SteelBorder)
                ) {
                    Text(
                        text = "手头暂无卡片 · 生成测试编号",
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
            shape = RoundedCornerShape(4.dp),
            title = {
                Text("确认重置清醒连胜？", color = SteelTextPrimary, fontWeight = FontWeight.Bold)
            },
            text = {
                Text(
                    "最高记录会保留下来，当前计时会从 00:00:00 重新开始。",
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
                    Text("确认重置", color = BrickCrimson, fontWeight = FontWeight.Bold)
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
        IndustrialCard(borderColor = BrickGold.copy(alpha = 0.65f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "清醒连胜计时器",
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
                text = "当前：${activeMilestone.title} ($stagePct%)",
                color = SteelTextPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.height(6.dp))
            LinearProgressIndicator(
                progress = { stagePct / 100f },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(1.dp)),
                color = BrickGold,
                trackColor = ObsidianElevated,
                strokeCap = StrokeCap.Square
            )

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "累计落锁：${state.accumulatedLockedMinutes} 分钟 · 最高：${maxOf(state.bestDetoxHours, totalElapsedHours.toInt())}h",
                    color = SteelTextSecondary,
                    fontSize = 11.sp
                )
                Text(
                    text = "重置计时",
                    color = BrickCrimson,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.clickable { confirmRelapseReset = true }
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        IndustrialCard(borderColor = SteelBorder) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "桌面小组件",
                    color = BrickGoldBright,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = if (installedWidgetCount > 0) "已添加 $installedWidgetCount 个" else "未添加",
                    color = if (installedWidgetCount > 0) BrickEmerald else SteelTextSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Surface(
                color = ObsidianBg,
                shape = RoundedCornerShape(4.dp),
                border = BorderStroke(1.2.dp, BrickGold.copy(alpha = 0.7f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "BRICKLOCK · 专注保险柜",
                            color = BrickGoldBright,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (state.isBrickLocked) "已落锁" else "待命中",
                            color = if (state.isBrickLocked) BrickGoldBright else SteelTextSecondary,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = String.format(Locale.CHINA, "清醒连胜 %d 天 %02d 小时", days, hours),
                        color = SteelTextPrimary,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = "阶段 $stageIdx/5 · 累计守住 ${state.totalInterceptCount} 次",
                        color = SteelTextSecondary,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(top = 2.dp, bottom = 8.dp)
                    )
                    LinearProgressIndicator(
                        progress = { stagePct / 100f },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(RoundedCornerShape(1.dp)),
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
                    text = "固定到桌面",
                    onClick = onPinHomeWidget,
                    modifier = Modifier.weight(1.3f)
                )
                OutlinedButton(
                    onClick = onRefreshHomeWidget,
                    shape = RoundedCornerShape(4.dp),
                    border = BorderStroke(1.dp, SteelBorder),
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                ) {
                    Text("同步状态", color = SteelTextPrimary, fontSize = 12.sp)
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        IndustrialCard {
            Text(
                text = "90 天专注养成里程碑",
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
                            text = milestone.title,
                            color = if (unlocked) BrickEmerald else SteelTextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "$itemPct%",
                            color = if (unlocked) BrickEmerald else BrickGoldBright,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                    Text(
                        text = milestone.description,
                        color = SteelTextSecondary,
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp,
                        modifier = Modifier.padding(top = 3.dp, bottom = 5.dp)
                    )
                    LinearProgressIndicator(
                        progress = { itemPct / 100f },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .clip(RoundedCornerShape(1.dp)),
                        color = if (unlocked) BrickEmerald else BrickGold,
                        trackColor = ObsidianElevated
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            OutlinedButton(
                onClick = onReopenOnboarding,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(3.dp),
                border = BorderStroke(1.dp, SteelBorder)
            ) {
                Text("评估每日屏幕损耗", color = SteelTextSecondary, fontSize = 12.sp)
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
        shape = RoundedCornerShape(3.dp),
        color = if (isReady) Color(0xFF21261E) else ObsidianElevated,
        border = BorderStroke(
            1.dp,
            if (isReady) BrickEmerald.copy(alpha = 0.65f) else SteelBorder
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
        shape = RoundedCornerShape(3.dp),
        color = ObsidianBg.copy(alpha = 0.65f),
        border = BorderStroke(1.dp, BrickGold.copy(alpha = 0.4f))
    ) {
        Column(
            modifier = Modifier.padding(vertical = 9.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = value,
                color = BrickGoldBright,
                fontFamily = FontFamily.Monospace,
                fontSize = 14.5.sp,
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
        shape = RoundedCornerShape(3.dp),
        color = if (selected) Color(0xFF282012) else ObsidianSurface,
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
        shape = RoundedCornerShape(3.dp),
        border = BorderStroke(1.dp, BrickGold.copy(alpha = 0.5f))
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 13.dp, vertical = 9.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = number,
                color = BrickGoldBright,
                fontFamily = FontFamily.Monospace,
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

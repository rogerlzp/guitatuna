package com.indiematrix.bricklock.ui.screens

import android.content.ClipboardManager
import android.content.Context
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalTextToolbar
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.indiematrix.bricklock.data.BrickLockRepository
import com.indiematrix.bricklock.data.BrickLockState
import com.indiematrix.bricklock.nfc.NfcBrickController
import com.indiematrix.bricklock.ui.theme.BrickAmber
import com.indiematrix.bricklock.ui.theme.BrickCrimson
import com.indiematrix.bricklock.ui.theme.BrickEmerald
import com.indiematrix.bricklock.ui.theme.BrickGold
import com.indiematrix.bricklock.ui.theme.BrickGoldBright
import com.indiematrix.bricklock.ui.theme.DisabledPasteTextToolbar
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
import kotlin.math.abs

private enum class UnlockTab {
    NFC_BRICK,
    SOBER_OATH_45,
    BREATH_60S
}

@Composable
fun EmergencyUnlockDialog(
    state: BrickLockState,
    isNfcHardwareSupported: Boolean,
    isNfcEnabled: Boolean,
    nfcStatusFeedback: String,
    onUnlockConfirmed: (reason: String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var activeTab by remember {
        mutableStateOf(
            if (isNfcHardwareSupported) UnlockTab.NFC_BRICK else UnlockTab.SOBER_OATH_45
        )
    }

    // 随机选一条严格 45 字的清醒誓言
    val targetOath = remember {
        BrickLockRepository.MANIFESTO_OATHS.random()
    }
    var typedOath by remember { mutableStateOf("") }
    var pasteWarning by remember { mutableStateOf("") }

    // 60 秒深呼吸冷静锁状态
    var breathRunning by remember { mutableStateOf(false) }
    var breathSecondsLeft by remember { mutableIntStateOf(60) }
    var breathResetTip by remember { mutableStateOf("") }

    // 若深呼吸中途切后台离开，自动重置 60s 倒计时防止挂机偷懒
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, breathRunning) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE && breathRunning && breathSecondsLeft > 0) {
                breathRunning = false
                breathSecondsLeft = 60
                breathResetTip = "检测到切出界面，60秒深呼吸冷静锁已重置"
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(breathRunning) {
        while (breathRunning && breathSecondsLeft > 0) {
            delay(1000L)
            breathSecondsLeft -= 1
        }
    }

    val pulseTransition = rememberInfiniteTransition(label = "unlockPulse")
    val pulseScale by pulseTransition.animateFloat(
        initialValue = 0.72f,
        targetValue = 1.08f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseRadius"
    )

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .background(ObsidianBg),
            color = ObsidianBg
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 24.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "🔓 硬核断网锁 · 解锁核验台",
                        color = BrickGoldBright,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    TextButton(onClick = onDismiss) {
                        Text("继续锁机 ›", color = SteelTextSecondary, fontSize = 13.sp)
                    }
                }

                Text(
                    text = "拒绝廉价一键妥协：请前往玄关触碰物理 NFC 信物，或完成防作弊清醒核验。",
                    color = SteelTextSecondary,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(top = 4.dp, bottom = 14.dp)
                )

                // 3 种解锁通道切换栏
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    UnlockModeChip(
                        title = "🏷️ 刷NFC卡",
                        selected = activeTab == UnlockTab.NFC_BRICK,
                        modifier = Modifier.weight(1f),
                        onClick = { activeTab = UnlockTab.NFC_BRICK }
                    )
                    UnlockModeChip(
                        title = "✍️ 45字手打",
                        selected = activeTab == UnlockTab.SOBER_OATH_45,
                        modifier = Modifier.weight(1f),
                        onClick = { activeTab = UnlockTab.SOBER_OATH_45 }
                    )
                    UnlockModeChip(
                        title = "🧘 60秒深呼吸",
                        selected = activeTab == UnlockTab.BREATH_60S,
                        modifier = Modifier.weight(1f),
                        onClick = { activeTab = UnlockTab.BREATH_60S }
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                when (activeTab) {
                    UnlockTab.NFC_BRICK -> {
                        IndustrialCard(borderColor = BrickGold.copy(alpha = 0.6f)) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(175.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Canvas(modifier = Modifier.size(150.dp)) {
                                    val r = (size.minDimension / 2f) * pulseScale
                                    drawCircle(
                                        color = BrickGold.copy(alpha = 0.16f),
                                        radius = r
                                    )
                                    drawCircle(
                                        color = BrickGold,
                                        radius = r * 0.72f,
                                        style = Stroke(width = 3.dp.toPx())
                                    )
                                }
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text("🧱", fontSize = 36.sp)
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = if (isNfcHardwareSupported && isNfcEnabled) {
                                            "NFC 读卡线圈已通电就绪"
                                        } else if (isNfcHardwareSupported) {
                                            "系统 NFC 开关未开启"
                                        } else {
                                            "本机未检测到物理 NFC 芯片"
                                        },
                                        color = BrickGoldBright,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }

                            val boundInfo = if (state.boundNfcUid.isNotBlank()) {
                                "专属绑定信物：${state.boundNfcNickname}\n物理 UID 序列号：${state.boundNfcUid}"
                            } else {
                                "尚未绑定指定卡号：触碰任意真实公交卡 / 门禁卡 / NFC 贴纸即可核验解锁"
                            }

                            Text(
                                text = boundInfo,
                                color = SteelTextPrimary,
                                fontSize = 13.sp,
                                lineHeight = 19.sp,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth()
                            )

                            if (nfcStatusFeedback.isNotBlank()) {
                                Spacer(modifier = Modifier.height(10.dp))
                                Text(
                                    text = nfcStatusFeedback,
                                    color = BrickAmber,
                                    fontSize = 12.sp,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }

                            Spacer(modifier = Modifier.height(14.dp))

                            if (isNfcHardwareSupported && !isNfcEnabled) {
                                GoldPrimaryButton(
                                    text = "前往系统设置开启 NFC",
                                    onClick = { NfcBrickController.openNfcSettings(context) }
                                )
                            } else if (!isNfcHardwareSupported) {
                                Text(
                                    text = "当前设备无 NFC 硬件，请切换上方「✍️ 45字手打」或「🧘 60秒深呼吸」完成兜底解锁。",
                                    color = BrickAmber,
                                    fontSize = 12.sp,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            } else {
                                Text(
                                    text = "请起身走到玄关/书房，将实体 NFC 卡贴紧手机背面感应区，核验一致后将立即自动开锁！",
                                    color = SteelTextSecondary,
                                    fontSize = 12.sp,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }

                    UnlockTab.SOBER_OATH_45 -> {
                        IndustrialCard(borderColor = BrickGold.copy(alpha = 0.55f)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "✍️ 45字清醒誓言逐字抄写（禁粘贴）",
                                    color = BrickGoldBright,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                val matchedPrefix = typedOath.commonPrefixWith(targetOath).length
                                Text(
                                    text = "$matchedPrefix / ${targetOath.length} 字",
                                    color = if (typedOath == targetOath) BrickEmerald else BrickGold,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }

                            Spacer(modifier = Modifier.height(10.dp))

                            // 逐字高亮比对范文框
                            Surface(
                                color = ObsidianElevated,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, SteelBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                val annotated = buildAnnotatedString {
                                    targetOath.forEachIndexed { index, expectedChar ->
                                        val color = when {
                                            index >= typedOath.length -> SteelTextSecondary
                                            typedOath[index] == expectedChar -> BrickGoldBright
                                            else -> BrickCrimson
                                        }
                                        withStyle(
                                            SpanStyle(
                                                color = color,
                                                fontWeight = if (index < typedOath.length) FontWeight.Bold else FontWeight.Normal
                                            )
                                        ) {
                                            append(expectedChar)
                                        }
                                    }
                                }
                                Text(
                                    text = annotated,
                                    fontSize = 15.sp,
                                    lineHeight = 23.sp,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }

                            Spacer(modifier = Modifier.height(12.dp))

                            CompositionLocalProvider(LocalTextToolbar provides DisabledPasteTextToolbar) {
                                OutlinedTextField(
                                    value = typedOath,
                                    onValueChange = { candidate ->
                                        val delta = candidate.length - typedOath.length
                                        val clipboardText = readClipboardPlainText(context)
                                        val isClipboardPaste = delta >= 8 ||
                                            (delta >= 4 && clipboardText.isNotBlank() && candidate.endsWith(clipboardText))
                                        if (isClipboardPaste) {
                                            pasteWarning = "⚠️ 已拦截剪贴板粘贴作弊！请诚实逐字手打输入 45 字清醒誓言。"
                                        } else {
                                            pasteWarning = ""
                                            if (candidate.length <= targetOath.length + 4) {
                                                typedOath = candidate
                                            }
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                    label = { Text("请逐字手打上方 45 字清醒誓言（含标点）", fontSize = 12.sp) },
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedBorderColor = BrickGold,
                                        unfocusedBorderColor = SteelBorder,
                                        focusedTextColor = SteelTextPrimary,
                                        unfocusedTextColor = SteelTextPrimary,
                                        cursorColor = BrickGoldBright
                                    ),
                                    minLines = 3
                                )
                            }

                            if (pasteWarning.isNotBlank()) {
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = pasteWarning,
                                    color = BrickCrimson,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }

                            Spacer(modifier = Modifier.height(14.dp))

                            val isExactMatch = typedOath == targetOath
                            GoldPrimaryButton(
                                text = if (isExactMatch) {
                                    "✅ 45字誓言核验一致 · 解除硬核封锁"
                                } else {
                                    "请完整准确手打全部 ${targetOath.length} 个字符"
                                },
                                enabled = isExactMatch,
                                onClick = { onUnlockConfirmed("45字清醒誓言手打解锁") }
                            )
                        }
                    }

                    UnlockTab.BREATH_60S -> {
                        IndustrialCard(borderColor = BrickGold.copy(alpha = 0.55f)) {
                            Text(
                                text = "🧘 60秒迷走神经深呼吸冷静锁",
                                color = BrickGoldBright,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "冲动渴求的生理峰值通常不超过 60 秒。跟随金色呼吸环完成完整一分钟平静呼吸后再决定是否开锁。",
                                color = SteelTextSecondary,
                                fontSize = 12.sp,
                                modifier = Modifier.padding(top = 4.dp, bottom = 12.dp)
                            )

                            val cycleSec = (60 - breathSecondsLeft) % 14
                            val phaseLabel = when {
                                !breathRunning && breathSecondsLeft == 60 -> "点击下方开始 60s 冷静呼吸"
                                breathSecondsLeft <= 0 -> "前额叶已恢复平静 · 可解锁"
                                cycleSec < 4 -> "鼻腔深吸气 4 秒..."
                                cycleSec < 8 -> "屏息稳住心率 4 秒..."
                                else -> "嘴巴缓慢长呼气 6 秒..."
                            }

                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(180.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Canvas(modifier = Modifier.size(156.dp)) {
                                    val factor = if (breathRunning) pulseScale else 0.8f
                                    val radius = (size.minDimension / 2f) * factor
                                    drawCircle(
                                        color = BrickEmerald.copy(alpha = 0.14f),
                                        radius = radius
                                    )
                                    drawCircle(
                                        color = if (breathSecondsLeft == 0) BrickEmerald else BrickGold,
                                        radius = radius * 0.76f,
                                        style = Stroke(width = 3.dp.toPx())
                                    )
                                }
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(
                                        text = "${breathSecondsLeft}s",
                                        color = SteelTextPrimary,
                                        fontSize = 32.sp,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                    Text(
                                        text = phaseLabel,
                                        color = BrickGoldBright,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            }

                            if (breathResetTip.isNotBlank()) {
                                Text(
                                    text = breathResetTip,
                                    color = BrickAmber,
                                    fontSize = 12.sp,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(bottom = 8.dp)
                                )
                            }

                            if (breathSecondsLeft > 0) {
                                GoldPrimaryButton(
                                    text = if (breathRunning) "呼吸冷静进行中... 保持在当前页面" else "开始 60 秒深呼吸冷静计时",
                                    enabled = !breathRunning,
                                    onClick = {
                                        breathResetTip = ""
                                        breathRunning = true
                                    }
                                )
                            } else {
                                GoldPrimaryButton(
                                    text = "✅ 已完成 60 秒冷静缓冲 · 确认解除封锁",
                                    containerColor = BrickEmerald,
                                    onClick = { onUnlockConfirmed("60秒深呼吸冷静锁解除") }
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(18.dp))

                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, SteelBorder),
                    contentPadding = PaddingValues(vertical = 13.dp)
                ) {
                    Text(
                        text = "🛡️ 我改主意了，放下手机继续保持硬核锁机",
                        color = SteelTextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

@Composable
private fun UnlockModeChip(
    title: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        modifier = modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(10.dp),
        color = if (selected) BrickGold.copy(alpha = 0.2f) else ObsidianSurface,
        border = BorderStroke(1.dp, if (selected) BrickGold else SteelBorder)
    ) {
        Text(
            text = title,
            color = if (selected) BrickGoldBright else SteelTextSecondary,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 4.dp)
        )
    }
}

private fun readClipboardPlainText(context: Context): String {
    return runCatching {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val clip = cm?.primaryClip
        if (clip != null && clip.itemCount > 0) {
            clip.getItemAt(0)?.coerceToText(context)?.toString()?.trim().orEmpty()
        } else {
            ""
        }
    }.getOrDefault("")
}

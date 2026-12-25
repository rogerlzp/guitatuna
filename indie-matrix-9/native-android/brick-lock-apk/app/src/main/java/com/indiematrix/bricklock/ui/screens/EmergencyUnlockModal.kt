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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalTextToolbar
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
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
import com.indiematrix.bricklock.ui.theme.BrassNameplateCard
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
import com.indiematrix.bricklock.ui.theme.VaultGlyph
import com.indiematrix.bricklock.ui.theme.VaultGlyphKind
import com.indiematrix.bricklock.ui.theme.VelvetLiner
import kotlinx.coroutines.delay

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
    skipReflectionGate: Boolean = false,
    onStartBreather: () -> Unit = {},
    onUnlockConfirmed: (reason: String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var gatePassed by remember { mutableStateOf(skipReflectionGate) }
    var reflectionSecLeft by remember { mutableIntStateOf(if (skipReflectionGate) 0 else 3) }

    LaunchedEffect(gatePassed) {
        if (!gatePassed) {
            while (reflectionSecLeft > 0) {
                delay(1000L)
                reflectionSecLeft -= 1
            }
        }
    }

    var activeTab by remember {
        mutableStateOf(
            if (state.boundNfcUid.isNotBlank()) UnlockTab.NFC_BRICK else UnlockTab.SOBER_OATH_45
        )
    }

    val targetOath = remember {
        BrickLockRepository.MANIFESTO_OATHS.random()
    }
    var typedOathField by remember { mutableStateOf(TextFieldValue("")) }
    val typedOath = typedOathField.text
    var pasteWarning by remember { mutableStateOf("") }

    var breathRunning by remember { mutableStateOf(false) }
    var breathSecondsLeft by remember { mutableIntStateOf(60) }
    var breathResetTip by remember { mutableStateOf("") }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, breathRunning) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE && breathRunning && breathSecondsLeft > 0) {
                breathRunning = false
                breathSecondsLeft = 60
                breathResetTip = "已切出页面，60 秒深呼吸重新计时"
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
        initialValue = 0.78f,
        targetValue = 1.06f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseRadius"
    )

    val nowMs = System.currentTimeMillis()
    val lockMinutes = if (state.lockStartEpochMs > 0L) {
        ((nowMs - state.lockStartEpochMs).coerceAtLeast(0L) / 60_000L).toInt()
    } else 0
    val streakDays = (((nowMs - state.detoxStartEpochMs).coerceAtLeast(0L)) / 86_400_000L).toInt() + 1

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
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 24.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        VaultGlyph(
                            kind = VaultGlyphKind.BOLT_UNLOCK,
                            tint = BrickGoldBright,
                            size = 20.dp
                        )
                        Spacer(modifier = Modifier.size(8.dp))
                        Text(
                            text = if (!gatePassed) "先停 3 秒再开栓" else "开栓核验台",
                            color = BrickGoldBright,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                    TextButton(onClick = onDismiss) {
                        Text("继续落锁 ›", color = SteelTextSecondary, fontSize = 13.sp)
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                if (!gatePassed) {
                    BrassNameplateCard(
                        label = "COOLING GATE // 3 秒冷静",
                        highlightTitle = "要放弃第 $streakDays 天 · 已守住 $lockMinutes 分钟？",
                        pledge = state.userPledge
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    IndustrialCard(
                        backgroundColor = VelvetLiner.copy(alpha = 0.45f),
                        borderColor = BrickGold.copy(alpha = 0.65f)
                    ) {
                        Text(
                            text = "大多时候不是非开不可，只是手痒想看一眼。",
                            color = SteelTextPrimary,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "你可以先歇 10 分钟处理急事，到点门栓会自动重新合上；或者轻碰玄关信物直接开栓。",
                            color = SteelTextSecondary,
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                    }

                    Spacer(modifier = Modifier.height(18.dp))

                    GoldPrimaryButton(
                        text = "不开了，继续专注",
                        onClick = onDismiss
                    )

                    if (state.pauseUsedCount < 1) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Button(
                            onClick = onStartBreather,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp),
                            shape = RoundedCornerShape(4.dp),
                            border = BorderStroke(1.dp, BrickGold),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ObsidianElevated,
                                contentColor = BrickGoldBright
                            )
                        ) {
                            VaultGlyph(
                                kind = VaultGlyphKind.BREATHER_PAUSE,
                                tint = BrickGoldBright,
                                size = 16.dp
                            )
                            Spacer(modifier = Modifier.size(8.dp))
                            Text(
                                text = "先歇 10 分钟（到点自动续锁）",
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    OutlinedButton(
                        onClick = { gatePassed = true },
                        enabled = reflectionSecLeft == 0,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(4.dp),
                        border = BorderStroke(1.dp, if (reflectionSecLeft == 0) SteelBorder else ObsidianElevated)
                    ) {
                        Text(
                            text = if (reflectionSecLeft > 0) {
                                "请先冷静 $reflectionSecLeft 秒..."
                            } else {
                                "继续进入开栓核验 ›"
                            },
                            color = if (reflectionSecLeft == 0) SteelTextSecondary else SteelTextMuted,
                            fontSize = 12.5.sp,
                            modifier = Modifier.padding(vertical = 4.dp)
                        )
                    }
                } else {
                    Text(
                        text = "轻碰玄关信物，或完成手打誓言 / 60 秒呼吸核验后再退栓。",
                        color = SteelTextSecondary,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(bottom = 14.dp)
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        UnlockModeChip(
                            title = "轻碰信物",
                            selected = activeTab == UnlockTab.NFC_BRICK,
                            modifier = Modifier.weight(1f),
                            onClick = { activeTab = UnlockTab.NFC_BRICK }
                        )
                        UnlockModeChip(
                            title = "45 字手打",
                            selected = activeTab == UnlockTab.SOBER_OATH_45,
                            modifier = Modifier.weight(1f),
                            onClick = { activeTab = UnlockTab.SOBER_OATH_45 }
                        )
                        UnlockModeChip(
                            title = "60 秒呼吸",
                            selected = activeTab == UnlockTab.BREATH_60S,
                            modifier = Modifier.weight(1f),
                            onClick = { activeTab = UnlockTab.BREATH_60S }
                        )
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    when (activeTab) {
                        UnlockTab.NFC_BRICK -> {
                            IndustrialCard(borderColor = BrickGold.copy(alpha = 0.65f)) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(168.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Canvas(modifier = Modifier.size(144.dp)) {
                                        val r = (size.minDimension / 2f) * pulseScale
                                        drawCircle(
                                            color = BrickGold.copy(alpha = 0.14f),
                                            radius = r
                                        )
                                        drawCircle(
                                            color = BrickGold,
                                            radius = r * 0.72f,
                                            style = Stroke(width = 2.5.dp.toPx())
                                        )
                                    }
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        VaultGlyph(
                                            kind = VaultGlyphKind.NFC_PLAQUE,
                                            tint = BrickGoldBright,
                                            size = 38.dp
                                        )
                                        Spacer(modifier = Modifier.height(8.dp))
                                        Text(
                                            text = if (isNfcHardwareSupported && isNfcEnabled) {
                                                "NFC 感应已就绪"
                                            } else if (isNfcHardwareSupported) {
                                                "系统 NFC 未开启"
                                            } else {
                                                "本机无 NFC 芯片"
                                            },
                                            color = BrickGoldBright,
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }

                                val boundInfo = if (state.boundNfcUid.isNotBlank()) {
                                    "已绑信物：${state.boundNfcNickname}\n物理编号：${state.boundNfcUid}"
                                } else {
                                    "当前为免绑卡试锁，尚未绑定实体信物。\n请切到「45 字手打」或「60 秒呼吸」退栓，退栓后可在「玄关信物」绑卡。"
                                }

                                Text(
                                    text = boundInfo,
                                    color = SteelTextPrimary,
                                    fontSize = 12.5.sp,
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
                                        text = "去系统设置打开 NFC",
                                        onClick = { NfcBrickController.openNfcSettings(context) }
                                    )
                                } else if (!isNfcHardwareSupported) {
                                    Text(
                                        text = "请切到「45 字手打」或「60 秒呼吸」完成开栓。",
                                        color = BrickAmber,
                                        fontSize = 12.sp,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                } else {
                                    Text(
                                        text = "起身走到玄关，将信物贴近手机背面即可退栓。",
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
                                        text = "逐字手打 45 字铭牌（禁粘贴）",
                                        color = BrickGoldBright,
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    val matchedPrefix = typedOath.commonPrefixWith(targetOath).length
                                    Text(
                                        text = "$matchedPrefix / ${targetOath.length}",
                                        color = if (typedOath == targetOath) BrickEmerald else BrickGoldBright,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                }

                                Spacer(modifier = Modifier.height(10.dp))

                                Surface(
                                    color = ObsidianElevated,
                                    shape = RoundedCornerShape(3.dp),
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
                                        value = typedOathField,
                                        onValueChange = { candidate ->
                                            val clipboardText = readClipboardPlainText(context)
                                            val isClipboardPaste = isLikelyOathPaste(
                                                previous = typedOathField.text,
                                                candidate = candidate.text,
                                                isComposing = candidate.composition != null,
                                                clipboardText = clipboardText
                                            )
                                            if (isClipboardPaste) {
                                                pasteWarning = "已拦截粘贴，请逐字手打上方 45 字。"
                                            } else {
                                                pasteWarning = ""
                                                if (candidate.text.length <= targetOath.length + 4) {
                                                    typedOathField = candidate
                                                }
                                            }
                                        },
                                        modifier = Modifier.fillMaxWidth(),
                                        label = { Text("逐字输入上方 45 字（含标点）", fontSize = 12.sp) },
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
                                    text = if (isExactMatch) "核验一致 · 退栓开锁" else "请手打完整 ${targetOath.length} 字",
                                    enabled = isExactMatch,
                                    onClick = { onUnlockConfirmed("45 字铭牌手打") }
                                )
                            }
                        }

                        UnlockTab.BREATH_60S -> {
                            IndustrialCard(borderColor = BrickGold.copy(alpha = 0.55f)) {
                                Text(
                                    text = "60 秒缓呼吸核验",
                                    color = BrickGoldBright,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "一阵手痒通常不超过一分钟。跟完呼吸再决定要不要开门。",
                                    color = SteelTextSecondary,
                                    fontSize = 12.sp,
                                    modifier = Modifier.padding(top = 4.dp, bottom = 12.dp)
                                )

                                val cycleSec = (60 - breathSecondsLeft) % 14
                                val phaseLabel = when {
                                    !breathRunning && breathSecondsLeft == 60 -> "点下方开始 60 秒呼吸"
                                    breathSecondsLeft <= 0 -> "已平静 · 可退栓开锁"
                                    cycleSec < 4 -> "鼻吸 4 秒..."
                                    cycleSec < 8 -> "屏住 4 秒..."
                                    else -> "慢呼 6 秒..."
                                }

                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(174.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Canvas(modifier = Modifier.size(150.dp)) {
                                        val factor = if (breathRunning) pulseScale else 0.82f
                                        val radius = (size.minDimension / 2f) * factor
                                        drawCircle(
                                            color = if (breathSecondsLeft == 0) BrickEmerald.copy(alpha = 0.16f) else BrickGold.copy(alpha = 0.14f),
                                            radius = radius
                                        )
                                        drawCircle(
                                            color = if (breathSecondsLeft == 0) BrickEmerald else BrickGold,
                                            radius = radius * 0.76f,
                                            style = Stroke(width = 2.8.dp.toPx())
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
                                        text = if (breathRunning) "呼吸进行中 · 请留在本页" else "开始 60 秒呼吸计时",
                                        enabled = !breathRunning,
                                        onClick = {
                                            breathResetTip = ""
                                            breathRunning = true
                                        }
                                    )
                                } else {
                                    GoldPrimaryButton(
                                        text = "已完成 60 秒呼吸 · 退栓开锁",
                                        containerColor = BrickEmerald,
                                        onClick = { onUnlockConfirmed("60 秒呼吸核验") }
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    OutlinedButton(
                        onClick = onDismiss,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(4.dp),
                        border = BorderStroke(1.dp, SteelBorder),
                        contentPadding = PaddingValues(vertical = 12.dp)
                    ) {
                        Text(
                            text = "收手，继续保持落锁",
                            color = SteelTextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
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
        shape = RoundedCornerShape(3.dp),
        color = if (selected) BrickGold.copy(alpha = 0.22f) else ObsidianSurface,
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

internal fun isLikelyOathPaste(
    previous: String,
    candidate: String,
    isComposing: Boolean,
    clipboardText: String
): Boolean {
    if (isComposing) return false
    val delta = candidate.length - previous.length
    if (delta <= 1) return false
    val trimmedClip = clipboardText.trim()
    if (trimmedClip.length >= 2) {
        val inserted = extractInsertedSlice(previous, candidate)
        if (inserted == trimmedClip || (delta >= trimmedClip.length && candidate.endsWith(trimmedClip))) {
            return true
        }
    }
    return delta >= 20
}

private fun extractInsertedSlice(previous: String, candidate: String): String {
    var prefix = 0
    val minLen = minOf(previous.length, candidate.length)
    while (prefix < minLen && previous[prefix] == candidate[prefix]) {
        prefix++
    }
    var prevSuffix = previous.length
    var candSuffix = candidate.length
    while (prevSuffix > prefix && candSuffix > prefix && previous[prevSuffix - 1] == candidate[candSuffix - 1]) {
        prevSuffix--
        candSuffix--
    }
    return candidate.substring(prefix, candSuffix)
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

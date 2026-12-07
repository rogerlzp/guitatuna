package com.indiematrix.bricklock

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.indiematrix.bricklock.audio.MechanicalFeedback
import com.indiematrix.bricklock.data.BrickLockRepository
import com.indiematrix.bricklock.nfc.NfcBrickController
import com.indiematrix.bricklock.nfc.ScannedNfcTag
import com.indiematrix.bricklock.service.BrickAccessibilityService
import com.indiematrix.bricklock.service.BrickForegroundService
import com.indiematrix.bricklock.ui.screens.EmergencyUnlockDialog
import com.indiematrix.bricklock.ui.theme.BrickAmber
import com.indiematrix.bricklock.ui.theme.BrickCrimson
import com.indiematrix.bricklock.ui.theme.BrickGold
import com.indiematrix.bricklock.ui.theme.BrickGoldBright
import com.indiematrix.bricklock.ui.theme.BrickLockTheme
import com.indiematrix.bricklock.ui.theme.GoldPrimaryButton
import com.indiematrix.bricklock.ui.theme.IndustrialCard
import com.indiematrix.bricklock.ui.theme.ObsidianBg
import com.indiematrix.bricklock.ui.theme.SteelBorder
import com.indiematrix.bricklock.ui.theme.SteelTextPrimary
import com.indiematrix.bricklock.ui.theme.SteelTextSecondary
import com.indiematrix.bricklock.widget.BrickAppWidgetProvider
import kotlinx.coroutines.delay
import java.util.Locale

class LockInterceptActivity : ComponentActivity() {

    private lateinit var nfcController: NfcBrickController
    private val blockedAppNameState = mutableStateOf("短视频黑洞应用")
    private val isPreviewModeState = mutableStateOf(false)
    private val nfcFeedbackState = mutableStateOf("")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        BrickLockRepository.ensureInitialized(this)
        extractIntentExtras(intent)

        nfcController = NfcBrickController(this) { scannedTag ->
            handleNfcUnlockAttempt(scannedTag)
        }
        nfcController.handleIntent(intent)

        // 拦截物理返回键：禁止通过按返回键退回被封锁的短视频/游戏，强制退回系统桌面！
        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    if (isPreviewModeState.value) {
                        finish()
                    } else {
                        retreatToHomeDesktop()
                    }
                }
            }
        )

        setContent {
            BrickLockTheme {
                val repoState by BrickLockRepository.state.collectAsState()
                var showEmergencyUnlock by remember { mutableStateOf(false) }

                InterceptShieldScreen(
                    blockedAppName = blockedAppNameState.value,
                    isPreviewMode = isPreviewModeState.value,
                    todayInterceptCount = maxOf(repoState.todayInterceptCount, 1),
                    lockStartEpochMs = repoState.lockStartEpochMs,
                    boundNfcNickname = repoState.boundNfcNickname,
                    boundNfcUid = repoState.boundNfcUid,
                    nfcFeedback = nfcFeedbackState.value,
                    onRetreatHome = {
                        if (isPreviewModeState.value) {
                            finish()
                        } else {
                            retreatToHomeDesktop()
                        }
                    },
                    onOpenEmergencyUnlock = {
                        showEmergencyUnlock = true
                    }
                )

                if (showEmergencyUnlock) {
                    EmergencyUnlockDialog(
                        state = repoState,
                        isNfcHardwareSupported = nfcController.isHardwareSupported,
                        isNfcEnabled = nfcController.isNfcEnabled,
                        nfcStatusFeedback = nfcFeedbackState.value,
                        onUnlockConfirmed = {
                            MechanicalFeedback.playNfcUnlockSuccess(this@LockInterceptActivity)
                            BrickLockRepository.unlockBrick(this@LockInterceptActivity)
                            BrickForegroundService.stopGuardian(this@LockInterceptActivity)
                            BrickAppWidgetProvider.updateAllWidgets(this@LockInterceptActivity)
                            showEmergencyUnlock = false
                            finish()
                        },
                        onDismiss = { showEmergencyUnlock = false }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        extractIntentExtras(intent)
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

    private fun extractIntentExtras(intent: Intent?) {
        val name = intent?.getStringExtra(EXTRA_BLOCKED_APP_NAME)
        if (!name.isNullOrBlank()) {
            blockedAppNameState.value = name
        }
        isPreviewModeState.value = intent?.getBooleanExtra(EXTRA_PREVIEW_MODE, false) == true
    }

    private fun handleNfcUnlockAttempt(tag: ScannedNfcTag) {
        val state = BrickLockRepository.state.value
        val expectedUid = state.boundNfcUid
        if (expectedUid.isBlank() || expectedUid.equals(tag.uidHex, ignoreCase = true)) {
            MechanicalFeedback.playNfcUnlockSuccess(this)
            BrickLockRepository.unlockBrick(this)
            BrickForegroundService.stopGuardian(this)
            BrickAppWidgetProvider.updateAllWidgets(this)
            finish()
        } else {
            MechanicalFeedback.playInterceptWarning(this)
            nfcFeedbackState.value =
                "❌ 信物 UID 不匹配！当前刷入 [${tag.uidHex}]，请触碰已绑定的 [${state.boundNfcNickname} · $expectedUid]"
        }
    }

    private fun retreatToHomeDesktop() {
        BrickAccessibilityService.performHomeOrFallback(this)
        finish()
    }

    companion object {
        const val EXTRA_BLOCKED_PACKAGE = "extra_blocked_package"
        const val EXTRA_BLOCKED_APP_NAME = "extra_blocked_app_name"
        const val EXTRA_PREVIEW_MODE = "extra_preview_mode"
    }
}

@Composable
private fun InterceptShieldScreen(
    blockedAppName: String,
    isPreviewMode: Boolean,
    todayInterceptCount: Int,
    lockStartEpochMs: Long,
    boundNfcNickname: String,
    boundNfcUid: String,
    nfcFeedback: String,
    onRetreatHome: () -> Unit,
    onOpenEmergencyUnlock: () -> Unit
) {
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000L)
            nowMs = System.currentTimeMillis()
        }
    }

    val microAction = remember { BrickLockRepository.MICRO_ACTIONS.random() }
    val pulse = rememberInfiniteTransition(label = "shieldPulse")
    val ringScale by pulse.animateFloat(
        initialValue = 0.86f,
        targetValue = 1.08f,
        animationSpec = infiniteRepeatable(
            animation = tween(1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "shieldWave"
    )

    val lockMinutes = if (lockStartEpochMs > 0L) {
        ((nowMs - lockStartEpochMs).coerceAtLeast(0L) / 60_000L).toInt()
    } else 12

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg)
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 22.dp, vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Surface(
                color = BrickCrimson.copy(alpha = 0.18f),
                shape = RoundedCornerShape(99.dp),
                border = BorderStroke(1.dp, BrickCrimson)
            ) {
                Text(
                    text = if (isPreviewMode) {
                        "⚡ 拦截盾预览 · 已阻断「$blockedAppName」"
                    } else {
                        "🚨 已阻断「$blockedAppName」· 今日第 $todayInterceptCount 次多巴胺冲动拦截"
                    },
                    color = BrickCrimson,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }

            Spacer(modifier = Modifier.height(22.dp))

            Box(
                modifier = Modifier.size(164.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val r = (size.minDimension / 2f) * ringScale
                    drawCircle(
                        color = BrickGold.copy(alpha = 0.15f),
                        radius = r
                    )
                    drawCircle(
                        color = BrickGoldBright,
                        radius = r * 0.76f,
                        style = Stroke(width = 3.5.dp.toPx())
                    )
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("🧱", fontSize = 46.sp)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "LOCKED · ${lockMinutes}m",
                        color = BrickGoldBright,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 1.2.sp
                    )
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            Text(
                text = "🧱 BrickLock 硬核封锁中！",
                color = SteelTextPrimary,
                fontSize = 24.sp,
                fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "请前往玄关触碰物理 NFC 信物解锁",
                color = BrickGoldBright,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )

            val tokenLine = if (boundNfcUid.isNotBlank()) {
                "当前绑定信物：$boundNfcNickname ($boundNfcUid)\n直接将卡片贴近本页面手机背面即可一碰开锁"
            } else {
                "当前页面已激活 NFC 线圈监听 · 刷入物理 NFC 信物即可解除封锁"
            }
            Text(
                text = tokenLine,
                color = SteelTextSecondary,
                fontSize = 12.sp,
                textAlign = TextAlign.Center,
                lineHeight = 18.sp,
                modifier = Modifier.padding(top = 8.dp)
            )

            if (nfcFeedback.isNotBlank()) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = nfcFeedback,
                    color = BrickAmber,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center
                )
            }

            Spacer(modifier = Modifier.height(18.dp))

            IndustrialCard(borderColor = BrickGold.copy(alpha = 0.45f)) {
                Text(
                    text = "💡 此刻替代微行动建议",
                    color = BrickGoldBright,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.Top) {
                    Text(microAction.emoji, fontSize = 22.sp)
                    Column(modifier = Modifier.padding(start = 10.dp)) {
                        Text(
                            text = microAction.title,
                            color = SteelTextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = microAction.description,
                            color = SteelTextSecondary,
                            fontSize = 11.sp,
                            lineHeight = 17.sp,
                            modifier = Modifier.padding(top = 2.dp)
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        Column(modifier = Modifier.fillMaxWidth()) {
            GoldPrimaryButton(
                text = if (isPreviewMode) {
                    "🏠 结束演练 · 返回 BrickLock 主控台"
                } else {
                    "🏠 一键退回桌面 (GLOBAL_ACTION_HOME)"
                },
                onClick = onRetreatHome
            )

            Spacer(modifier = Modifier.height(10.dp))

            OutlinedButton(
                onClick = onOpenEmergencyUnlock,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, SteelBorder)
            ) {
                Text(
                    text = "无 NFC 信物？45字清醒誓言手打 / 60秒深呼吸解锁",
                    color = SteelTextSecondary,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(vertical = 4.dp)
                )
            }
        }
    }
}

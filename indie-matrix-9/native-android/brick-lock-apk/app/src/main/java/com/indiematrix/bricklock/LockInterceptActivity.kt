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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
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
import com.indiematrix.bricklock.ui.theme.BrassNameplateCard
import com.indiematrix.bricklock.ui.theme.BrickAmber
import com.indiematrix.bricklock.ui.theme.BrickCrimson
import com.indiematrix.bricklock.ui.theme.BrickGold
import com.indiematrix.bricklock.ui.theme.BrickGoldBright
import com.indiematrix.bricklock.ui.theme.BrickLockTheme
import com.indiematrix.bricklock.ui.theme.GoldPrimaryButton
import com.indiematrix.bricklock.ui.theme.IndustrialCard
import com.indiematrix.bricklock.ui.theme.ObsidianBg
import com.indiematrix.bricklock.ui.theme.ObsidianElevated
import com.indiematrix.bricklock.ui.theme.SteelBorder
import com.indiematrix.bricklock.ui.theme.SteelTextMuted
import com.indiematrix.bricklock.ui.theme.SteelTextPrimary
import com.indiematrix.bricklock.ui.theme.SteelTextSecondary
import com.indiematrix.bricklock.ui.theme.VaultGlyph
import com.indiematrix.bricklock.ui.theme.VaultGlyphKind
import com.indiematrix.bricklock.ui.theme.VelvetLiner
import com.indiematrix.bricklock.ui.theme.VelvetLinerDeep
import com.indiematrix.bricklock.widget.BrickAppWidgetProvider
import kotlinx.coroutines.delay

class LockInterceptActivity : ComponentActivity() {

    private lateinit var nfcController: NfcBrickController
    private val blockedAppNameState = mutableStateOf("常刷应用")
    private val isPreviewModeState = mutableStateOf(false)
    private val interceptModeState = mutableStateOf(MODE_APP_BLOCKED)
    private val nfcFeedbackState = mutableStateOf("")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        BrickLockRepository.ensureInitialized(this)
        extractIntentExtras(intent)

        nfcController = NfcBrickController(this) { scannedTag ->
            handleNfcUnlockAttempt(scannedTag)
        }
        nfcController.handleIntent(intent)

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
                    interceptMode = interceptModeState.value,
                    todayInterceptCount = maxOf(repoState.todayInterceptCount, 1),
                    lockStartEpochMs = repoState.lockStartEpochMs,
                    detoxStartEpochMs = repoState.detoxStartEpochMs,
                    userPledge = repoState.userPledge,
                    pauseUsedCount = repoState.pauseUsedCount,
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
                    onStartTenMinBreather = {
                        if (isPreviewModeState.value) {
                            MechanicalFeedback.playBreatherLatch(this@LockInterceptActivity)
                            finish()
                        } else {
                            val ok = BrickLockRepository.startTenMinuteBreather(this@LockInterceptActivity)
                            if (ok) {
                                MechanicalFeedback.playBreatherLatch(this@LockInterceptActivity)
                                BrickAppWidgetProvider.updateAllWidgets(this@LockInterceptActivity)
                            }
                            finish()
                        }
                    },
                    onOpenEmergencyUnlock = {
                        showEmergencyUnlock = true
                    },
                    onProceedToSettingsWithGrace = {
                        if (!isPreviewModeState.value) {
                            BrickLockRepository.grantSettingsGraceWindow(90_000L)
                        }
                        finish()
                    }
                )

                if (showEmergencyUnlock) {
                    EmergencyUnlockDialog(
                        state = repoState,
                        isNfcHardwareSupported = nfcController.isHardwareSupported,
                        isNfcEnabled = nfcController.isNfcEnabled,
                        nfcStatusFeedback = nfcFeedbackState.value,
                        skipReflectionGate = true,
                        onStartBreather = {
                            if (isPreviewModeState.value) {
                                MechanicalFeedback.playBreatherLatch(this@LockInterceptActivity)
                            } else if (BrickLockRepository.startTenMinuteBreather(this@LockInterceptActivity)) {
                                MechanicalFeedback.playBreatherLatch(this@LockInterceptActivity)
                                BrickAppWidgetProvider.updateAllWidgets(this@LockInterceptActivity)
                            }
                            showEmergencyUnlock = false
                            finish()
                        },
                        onUnlockConfirmed = {
                            if (isPreviewModeState.value) {
                                MechanicalFeedback.playNfcUnlockSuccess(this@LockInterceptActivity)
                            } else {
                                MechanicalFeedback.playNfcUnlockSuccess(this@LockInterceptActivity)
                                BrickLockRepository.unlockBrick(this@LockInterceptActivity)
                                BrickForegroundService.stopGuardian(this@LockInterceptActivity)
                                BrickAppWidgetProvider.updateAllWidgets(this@LockInterceptActivity)
                            }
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
        interceptModeState.value = intent?.getStringExtra(EXTRA_INTERCEPT_MODE) ?: MODE_APP_BLOCKED
    }

    private fun handleNfcUnlockAttempt(tag: ScannedNfcTag) {
        if (isPreviewModeState.value) {
            MechanicalFeedback.playNfcUnlockSuccess(this)
            finish()
            return
        }
        val state = BrickLockRepository.state.value
        val expectedUid = state.boundNfcUid
        if (expectedUid.isNotBlank() && expectedUid.equals(tag.uidHex, ignoreCase = true)) {
            MechanicalFeedback.playNfcUnlockSuccess(this)
            BrickLockRepository.unlockBrick(this)
            BrickForegroundService.stopGuardian(this)
            BrickAppWidgetProvider.updateAllWidgets(this)
            finish()
        } else if (expectedUid.isBlank()) {
            MechanicalFeedback.playInterceptWarning(this)
            nfcFeedbackState.value =
                "当前为免绑卡试锁，未绑定实体信物；请等待倒计时结束，或通过「45 字手打 / 60 秒呼吸」退栓"
        } else {
            MechanicalFeedback.playInterceptWarning(this)
            nfcFeedbackState.value =
                "信物不匹配：当前扫到 [${tag.uidHex}]，请轻碰已绑定的 [${state.boundNfcNickname} · $expectedUid]"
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
        const val EXTRA_INTERCEPT_MODE = "extra_intercept_mode"

        const val MODE_APP_BLOCKED = "app_blocked"
        const val MODE_A11Y_FRICTION = "a11y_friction"
    }
}

@Composable
private fun InterceptShieldScreen(
    blockedAppName: String,
    isPreviewMode: Boolean,
    interceptMode: String,
    todayInterceptCount: Int,
    lockStartEpochMs: Long,
    detoxStartEpochMs: Long,
    userPledge: String,
    pauseUsedCount: Int,
    boundNfcNickname: String,
    boundNfcUid: String,
    nfcFeedback: String,
    onRetreatHome: () -> Unit,
    onStartTenMinBreather: () -> Unit,
    onOpenEmergencyUnlock: () -> Unit,
    onProceedToSettingsWithGrace: () -> Unit
) {
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var cooldownSec by remember { mutableIntStateOf(3) }

    LaunchedEffect(Unit) {
        while (true) {
            delay(1000L)
            nowMs = System.currentTimeMillis()
        }
    }

    LaunchedEffect(Unit) {
        while (cooldownSec > 0) {
            delay(1000L)
            cooldownSec -= 1
        }
    }

    val isA11yFriction = interceptMode == LockInterceptActivity.MODE_A11Y_FRICTION
    val microAction = remember { BrickLockRepository.MICRO_ACTIONS.random() }
    val pulse = rememberInfiniteTransition(label = "vaultPulse")
    val ringAlpha by pulse.animateFloat(
        initialValue = 0.5f,
        targetValue = 0.95f,
        animationSpec = infiniteRepeatable(
            animation = tween(1400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "ringAlpha"
    )

    val lockMinutes = if (lockStartEpochMs > 0L) {
        ((nowMs - lockStartEpochMs).coerceAtLeast(0L) / 60_000L).toInt()
    } else 12
    val streakDays = (((nowMs - detoxStartEpochMs).coerceAtLeast(0L)) / 86_400_000L).toInt() + 1

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(VelvetLiner, VelvetLinerDeep, ObsidianBg)
                )
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Surface(
                    color = if (isA11yFriction) BrickCrimson.copy(alpha = 0.25f) else Color(0xFF281A16),
                    shape = RoundedCornerShape(3.dp),
                    border = BorderStroke(1.dp, if (isA11yFriction) BrickCrimson else BrickGold)
                ) {
                    Text(
                        text = when {
                            isPreviewMode -> "3 秒冷静页演练 · $blockedAppName"
                            isA11yFriction -> "检测到正前往关闭守护 · 请先停 3 秒"
                            else -> "已拦下「$blockedAppName」· 今日第 $todayInterceptCount 次"
                        },
                        color = if (isA11yFriction) SteelTextPrimary else BrickGoldBright,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }

                Spacer(modifier = Modifier.height(18.dp))

                Surface(
                    color = ObsidianBg.copy(alpha = 0.7f),
                    shape = RoundedCornerShape(4.dp),
                    border = BorderStroke(1.dp, BrickGold.copy(alpha = ringAlpha))
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        VaultGlyph(
                            kind = VaultGlyphKind.BOLT_LOCK,
                            tint = BrickGoldBright,
                            size = 42.dp
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = if (cooldownSec > 0) "COOLING // 0$cooldownSec s" else "VAULT LOCKED // ${lockMinutes}m",
                            color = BrickGoldBright,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.2.sp
                        )
                    }
                }

                Spacer(modifier = Modifier.height(18.dp))

                // 黄铜铭牌直问：要放弃第 N 天 / 已守住 X 分钟？
                BrassNameplateCard(
                    label = if (isA11yFriction) "STOP // 停三秒再决定" else "REFLECTION // 停三秒",
                    highlightTitle = "要放弃第 $streakDays 天 · 已守住 $lockMinutes 分钟？",
                    pledge = userPledge
                )

                Spacer(modifier = Modifier.height(12.dp))

                val tokenLine = if (boundNfcUid.isNotBlank()) {
                    "已绑定玄关信物：$boundNfcNickname ($boundNfcUid) · 轻碰手机背面即可开栓"
                } else {
                    "此时也可以直接起身去做一件小事，或先歇 10 分钟"
                }
                Text(
                    text = tokenLine,
                    color = SteelTextSecondary,
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center,
                    lineHeight = 18.sp
                )

                if (nfcFeedback.isNotBlank()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = nfcFeedback,
                        color = BrickAmber,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                IndustrialCard(borderColor = SteelBorder) {
                    Text(
                        text = "顺手替代一件小事",
                        color = BrickGoldBright,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = microAction.title,
                        color = SteelTextPrimary,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = microAction.description,
                        color = SteelTextSecondary,
                        fontSize = 11.5.sp,
                        lineHeight = 17.sp,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            Column(modifier = Modifier.fillMaxWidth()) {
                GoldPrimaryButton(
                    text = if (isPreviewMode) "结束演练 · 返回保险柜" else "收手，继续守住",
                    onClick = onRetreatHome
                )

                if (pauseUsedCount < 1 || isPreviewMode) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Button(
                        onClick = onStartTenMinBreather,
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

                Spacer(modifier = Modifier.height(10.dp))

                OutlinedButton(
                    onClick = onOpenEmergencyUnlock,
                    enabled = cooldownSec == 0,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(4.dp),
                    border = BorderStroke(1.dp, if (cooldownSec == 0) SteelBorder else Color(0xFF282420))
                ) {
                    Text(
                        text = if (cooldownSec > 0) {
                            "冷静 ${cooldownSec} 秒后可申请开栓..."
                        } else {
                            "仍要提前开栓 · 进入核验台"
                        },
                        color = if (cooldownSec == 0) SteelTextSecondary else SteelTextMuted,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(vertical = 4.dp)
                    )
                }

                if (isA11yFriction && !isPreviewMode) {
                    Spacer(modifier = Modifier.height(4.dp))
                    TextButton(
                        onClick = onProceedToSettingsWithGrace,
                        enabled = cooldownSec == 0,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = if (cooldownSec > 0) {
                                "系统设置放行需等待 ${cooldownSec} 秒"
                            } else {
                                "仍前往系统设置（90 秒内不再提醒）"
                            },
                            color = if (cooldownSec == 0) SteelTextMuted else SteelTextMuted.copy(alpha = 0.72f),
                            fontSize = 11.5.sp
                        )
                    }
                }
            }
        }
    }
}

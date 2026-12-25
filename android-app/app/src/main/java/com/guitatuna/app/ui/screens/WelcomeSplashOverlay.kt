package com.guitatuna.app.ui.screens

import android.content.Context
import android.media.AudioManager
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.guitatuna.app.R
import com.guitatuna.app.core.GuitarAudioEngine
import com.guitatuna.app.core.OpsTelemetryClient
import com.guitatuna.app.core.VirtualGuitarEngine
import com.guitatuna.app.ui.DaishuInstrumentGlyph
import com.guitatuna.app.ui.DaishuLuthierPalette
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * 袋鼠调音标志性清脆开屏吉他音型（Cadd9 泛音分解：C4 -> G4 -> D5 -> E5）
 * 纯 JVM 可测，不强依赖 Android 类。
 */
object SplashGuitarMotif {
    data class MotifNote(
        val stringNum: Int,
        val midi: Int,
        val delayMs: Long,
        val gain: Double
    )

    val CRISP_CADD9_NOTES: List<MotifNote> = listOf(
        MotifNote(stringNum = 5, midi = 60, delayMs = 180L, gain = 0.56), // C4
        MotifNote(stringNum = 3, midi = 67, delayMs = 380L, gain = 0.60), // G4
        MotifNote(stringNum = 2, midi = 74, delayMs = 590L, gain = 0.64), // D5
        MotifNote(stringNum = 1, midi = 76, delayMs = 820L, gain = 0.70)  // E5
    )

    fun shouldShowOnColdStart(
        launchedFromReminder: Boolean,
        hasCompletedWelcome: Boolean
    ): Boolean = !launchedFromReminder && !hasCompletedWelcome

    fun recommendedStageDurationMs(isFirstRun: Boolean): Long =
        if (isFirstRun) 2800L else 2200L

    fun shouldPlaySplashAudio(userEnabled: Boolean, ringerMode: Int): Boolean {
        // AudioManager.RINGER_MODE_NORMAL == 2
        return userEnabled && ringerMode == 2
    }

    suspend fun playCrispMotif(
        audioEngine: GuitarAudioEngine,
        playAudio: Boolean,
        onNoteTriggered: (MotifNote) -> Unit = {}
    ) {
        var prevDelay = 0L
        for (note in CRISP_CADD9_NOTES) {
            val waitMs = (note.delayMs - prevDelay).coerceAtLeast(0L)
            if (waitMs > 0L) delay(waitMs)
            prevDelay = note.delayMs
            if (playAudio) {
                audioEngine.pluckString(
                    stringNum = note.stringNum,
                    midi = note.midi,
                    durationSec = 1.85,
                    gain = note.gain,
                    warmth = 0.16,
                    isBass = false
                )
            }
            onNoteTriggered(note)
        }
    }
}

private data class WelcomeInstrumentOption(
    val id: String,
    val emoji: String,
    val titleRes: Int,
    val subtitleRes: Int,
    val previewMidi: Int,
    val previewString: Int,
    val isBass: Boolean
)

private val WELCOME_INSTRUMENTS = listOf(
    WelcomeInstrumentOption("guitar", "🎸", R.string.onboarding_inst_guitar, R.string.onboarding_inst_guitar_sub, 64, 1, false),
    WelcomeInstrumentOption("classical", "🌿", R.string.onboarding_inst_classical, R.string.onboarding_inst_classical_sub, 64, 1, false),
    WelcomeInstrumentOption("ukulele", "🏝️", R.string.onboarding_inst_ukulele, R.string.onboarding_inst_ukulele_sub, 69, 1, false),
    WelcomeInstrumentOption("bass", "🔊", R.string.onboarding_inst_bass, R.string.onboarding_inst_bass_sub, 43, 1, true)
)

@Composable
fun WelcomeSplashOverlay(
    isFirstRun: Boolean,
    splashSoundEnabled: Boolean,
    initialInstrument: String,
    audioEngine: GuitarAudioEngine,
    onFinished: (selectedInstrument: String, targetTab: String, completedOnboarding: Boolean) -> Unit
) {
    // First run skips the 2.8s blocking stage animation and lands straight on the 1-screen picker.
    var page by remember(isFirstRun) { mutableIntStateOf(if (isFirstRun) 2 else 1) }
    var selectedInstrument by remember(initialInstrument) {
        mutableStateOf(initialInstrument.ifBlank { "guitar" })
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        DaishuLuthierPalette.EbonyBg,
                        DaishuLuthierPalette.EbonyBar,
                        DaishuLuthierPalette.EbonyWell
                    )
                )
            )
    ) {
        // 温润的枫木蜂蜜与松针柔光
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(DaishuLuthierPalette.MapleHoney.copy(alpha = 0.14f), Color.Transparent),
                    center = Offset(size.width * 0.5f, size.height * 0.36f),
                    radius = size.minDimension * 0.72f
                ),
                center = Offset(size.width * 0.5f, size.height * 0.36f),
                radius = size.minDimension * 0.72f
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(DaishuLuthierPalette.PineInTune.copy(alpha = 0.12f), Color.Transparent),
                    center = Offset(size.width * 0.25f, size.height * 0.78f),
                    radius = size.minDimension * 0.65f
                ),
                center = Offset(size.width * 0.25f, size.height * 0.78f),
                radius = size.minDimension * 0.65f
            )
        }

        AnimatedContent(
            targetState = page,
            transitionSpec = {
                fadeIn(tween(360)) togetherWith fadeOut(tween(260))
            },
            label = "welcome_splash_stage"
        ) { curPage ->
            if (curPage == 1) {
                BrandSoundStage(
                    isFirstRun = isFirstRun,
                    splashSoundEnabled = splashSoundEnabled,
                    audioEngine = audioEngine,
                    onSkipOrAdvance = { skipped ->
                        if (skipped) {
                            audioEngine.allNotesOff()
                            OpsTelemetryClient.track(
                                "splash_skipped",
                                mapOf("is_first_run" to isFirstRun)
                            )
                        }
                        if (isFirstRun) {
                            page = 2
                        } else {
                            onFinished(selectedInstrument, "", false)
                        }
                    }
                )
            } else {
                GentleWelcomeStage(
                    selectedInstrument = selectedInstrument,
                    splashSoundEnabled = splashSoundEnabled,
                    audioEngine = audioEngine,
                    onInstrumentChanged = { inst ->
                        selectedInstrument = inst
                    },
                    onChooseIntent = { intentKey, targetTab ->
                        if (intentKey == "skipped") {
                            OpsTelemetryClient.track(
                                "onboarding_skipped",
                                mapOf("selected_instrument" to selectedInstrument)
                            )
                        } else {
                            OpsTelemetryClient.track(
                                "onboarding_completed",
                                mapOf(
                                    "selected_instrument" to selectedInstrument,
                                    "selected_intent" to intentKey
                                )
                            )
                        }
                        onFinished(selectedInstrument, targetTab, true)
                    }
                )
            }
        }
    }
}

@Composable
private fun BrandSoundStage(
    isFirstRun: Boolean,
    splashSoundEnabled: Boolean,
    audioEngine: GuitarAudioEngine,
    onSkipOrAdvance: (skipped: Boolean) -> Unit
) {
    val context = LocalContext.current
    val ringerMode = remember(context) {
        try {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            am?.ringerMode ?: AudioManager.RINGER_MODE_NORMAL
        } catch (_: Throwable) {
            AudioManager.RINGER_MODE_NORMAL
        }
    }
    val playAudio = remember(splashSoundEnabled, ringerMode) {
        SplashGuitarMotif.shouldPlaySplashAudio(splashSoundEnabled, ringerMode)
    }

    val titleAlpha = remember { Animatable(0f) }
    val stageFadeOut = remember { Animatable(1f) }
    val stringPluckTimes = remember { mutableStateMapOf<Int, Long>() }
    var animNowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var finished by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        OpsTelemetryClient.track(
            "splash_shown",
            mapOf("is_first_run" to isFirstRun)
        )
        OpsTelemetryClient.track(
            "splash_audio_played",
            mapOf(
                "played" to playAudio,
                "muted_by_ringer" to (splashSoundEnabled && ringerMode != AudioManager.RINGER_MODE_NORMAL),
                "user_enabled" to splashSoundEnabled
            )
        )
        titleAlpha.animateTo(1f, tween(520, easing = FastOutSlowInEasing))
    }

    LaunchedEffect(Unit) {
        SplashGuitarMotif.playCrispMotif(audioEngine, playAudio = playAudio) { note ->
            val now = System.currentTimeMillis()
            stringPluckTimes[note.stringNum] = now
            animNowMs = now
            if (playAudio) {
                OpsTelemetryClient.trackFirstSoundIfNeeded("splash_motif")
            }
        }
    }

    // 60fps 阻尼弦振动动画驱动 + 尾声柔和淡出
    LaunchedEffect(Unit) {
        val start = System.currentTimeMillis()
        val totalMs = SplashGuitarMotif.recommendedStageDurationMs(isFirstRun)
        val fadeWindowMs = 320L
        var fadingStarted = false
        while (!finished) {
            val elapsed = System.currentTimeMillis() - start
            animNowMs = System.currentTimeMillis()
            if (!fadingStarted && elapsed >= totalMs - fadeWindowMs) {
                fadingStarted = true
                stageFadeOut.animateTo(0f, tween(fadeWindowMs.toInt(), easing = FastOutSlowInEasing))
            }
            if (elapsed >= totalMs) {
                finished = true
                onSkipOrAdvance(false)
                break
            }
            delay(16L)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .alpha(stageFadeOut.value)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {
                if (!finished) {
                    finished = true
                    onSkipOrAdvance(true)
                }
            }
            .padding(horizontal = 24.dp, vertical = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .alpha(titleAlpha.value),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            // 极简标志图标
            Box(
                modifier = Modifier
                    .size(68.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.linearGradient(
                            listOf(DaishuLuthierPalette.MapleTint, DaishuLuthierPalette.PineTint)
                        )
                    )
                    .border(1.dp, DaishuLuthierPalette.MapleHoney.copy(alpha = 0.5f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                DaishuInstrumentGlyph(
                    instrumentKey = "steel_guitar",
                    tint = DaishuLuthierPalette.MapleHoney,
                    modifier = Modifier.size(34.dp)
                )
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = stringResource(R.string.brand_title),
                    color = DaishuLuthierPalette.IvoryPrimary,
                    fontSize = 28.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 1.5.sp
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.brand_subtitle),
                    color = DaishuLuthierPalette.MapleHoney,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 2.sp
                )
            }

            // 6 条与清脆泛音同步轻颤的发光琴弦
            Canvas(
                modifier = Modifier
                    .widthIn(max = 360.dp)
                    .fillMaxWidth()
                    .height(104.dp)
            ) {
                val freqs = listOf(18f, 15f, 13f, 11f, 9f, 8f)
                val now = animNowMs
                for (strNum in 1..6) {
                    val y = size.height * (0.14f + (strNum - 1) * 0.144f)
                    val pluckMs = stringPluckTimes[strNum]
                    val ageSec = if (pluckMs == null) 99f else ((now - pluckMs).coerceAtLeast(0L) / 1000f)
                    val activeGlow = if (ageSec < 1.4f) exp(-2.4 * ageSec).toFloat() else 0f
                    val amp = if (ageSec < 1.2f) 10f * exp(-4.5 * ageSec).toFloat() else 0f

                    val baseColor = Color(0xFF334155)
                    val activeColor = if (strNum <= 2) Color(0xFFFDE68A) else Color(0xFF34D399)
                    val strokeColor = Color(
                        red = baseColor.red + (activeColor.red - baseColor.red) * activeGlow,
                        green = baseColor.green + (activeColor.green - baseColor.green) * activeGlow,
                        blue = baseColor.blue + (activeColor.blue - baseColor.blue) * activeGlow,
                        alpha = 0.65f + 0.35f * activeGlow
                    )

                    val path = Path()
                    val steps = 36
                    val f = freqs[strNum - 1]
                    for (i in 0..steps) {
                        val t = i.toFloat() / steps
                        val x = size.width * t
                        val env = sin(PI * t).toFloat()
                        val disp = if (amp > 0.15f) {
                            amp * env * sin(2.0 * PI * f * ageSec + t * 1.4).toFloat()
                        } else 0f
                        if (i == 0) path.moveTo(x, y + disp) else path.lineTo(x, y + disp)
                    }
                    drawPath(
                        path = path,
                        color = strokeColor,
                        style = Stroke(width = (1.6f + (strNum - 1) * 0.25f + activeGlow * 1.4f), cap = StrokeCap.Round)
                    )
                }
            }

            Text(
                text = stringResource(
                    if (playAudio) R.string.splash_tagline_audio else R.string.splash_tagline_silent
                ),
                color = Color(0xFFCBD5E1),
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center
            )
        }

        // 底部轻触进入提示 + 右下角跳过胶囊
        Text(
            text = stringResource(R.string.splash_tap_anywhere),
            color = Color(0xFF64748B),
            fontSize = 11.sp,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 10.dp)
        )

        Text(
            text = stringResource(if (isFirstRun) R.string.splash_skip_first else R.string.splash_skip),
            color = Color(0xFF94A3B8),
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .clip(RoundedCornerShape(20.dp))
                .background(Color(0x261E293B))
                .border(1.dp, Color(0x33475569), RoundedCornerShape(20.dp))
                .clickable {
                    if (!finished) {
                        finished = true
                        onSkipOrAdvance(true)
                    }
                }
                .padding(horizontal = 14.dp, vertical = 7.dp)
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GentleWelcomeStage(
    selectedInstrument: String,
    splashSoundEnabled: Boolean,
    audioEngine: GuitarAudioEngine,
    onInstrumentChanged: (String) -> Unit,
    onChooseIntent: (intentKey: String, targetTab: String) -> Unit
) {
    val context = LocalContext.current
    val ringerMode = remember(context) {
        try {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            am?.ringerMode ?: AudioManager.RINGER_MODE_NORMAL
        } catch (_: Throwable) {
            AudioManager.RINGER_MODE_NORMAL
        }
    }
    val canPreviewSound = SplashGuitarMotif.shouldPlaySplashAudio(splashSoundEnabled, ringerMode)

    LaunchedEffect(Unit) {
        OpsTelemetryClient.track("onboarding_shown")
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 22.dp, vertical = 24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 520.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(modifier = Modifier.height(6.dp))

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = stringResource(R.string.onboarding_title),
                    color = Color(0xFFF8FAFC),
                    fontSize = 24.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Text(
                    text = stringResource(R.string.onboarding_subtitle),
                    color = Color(0xFF94A3B8),
                    fontSize = 13.sp,
                    lineHeight = 19.sp
                )
            }

            // 1. 选乐器：点一下立刻进入调音（零多余问卷关卡）
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(DaishuLuthierPalette.EbonyCard.copy(alpha = 0.85f))
                    .border(1.dp, DaishuLuthierPalette.MapleSeamSubtle, RoundedCornerShape(18.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = stringResource(R.string.onboarding_instrument_heading),
                    color = Color(0xFFE2E8F0),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    WELCOME_INSTRUMENTS.forEach { opt ->
                        val active = selectedInstrument == opt.id
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier
                                .fillMaxWidth(0.47f)
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (active) DaishuLuthierPalette.PineTint else DaishuLuthierPalette.EbonyBar)
                                .border(
                                    width = if (active) 1.5.dp else 1.dp,
                                    color = if (active) DaishuLuthierPalette.PineInTune else DaishuLuthierPalette.MapleSeamSubtle,
                                    shape = RoundedCornerShape(14.dp)
                                )
                                .clickable {
                                    onInstrumentChanged(opt.id)
                                    OpsTelemetryClient.track(
                                        "onboarding_instrument_selected",
                                        mapOf("instrument" to opt.id)
                                    )
                                    if (canPreviewSound) {
                                        audioEngine.pluckString(
                                            stringNum = opt.previewString,
                                            midi = opt.previewMidi,
                                            durationSec = 1.4,
                                            gain = 0.45,
                                            warmth = if (opt.id == "classical") 0.30 else 0.18,
                                            isBass = opt.isBass
                                        )
                                        OpsTelemetryClient.trackFirstSoundIfNeeded("onboarding_instrument_chip")
                                    }
                                    onChooseIntent("tuner", "tuner")
                                }
                                .padding(horizontal = 14.dp, vertical = 14.dp)
                        ) {
                            DaishuInstrumentGlyph(
                                instrumentKey = opt.id,
                                tint = if (active) DaishuLuthierPalette.PineBright else DaishuLuthierPalette.MapleHoney,
                                modifier = Modifier.size(24.dp)
                            )
                            Text(
                                text = stringResource(opt.titleRes),
                                color = if (active) DaishuLuthierPalette.PineBright else DaishuLuthierPalette.IvoryPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            // 2. 主行动：直接开始调音（次要入口放到下方一行轻字）
            Text(
                text = stringResource(R.string.onboarding_direct_tune_cta),
                color = DaishuLuthierPalette.EbonyInk,
                fontSize = 15.sp,
                fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(DaishuLuthierPalette.MapleHoney)
                    .clickable { onChooseIntent("tuner", "tuner") }
                    .padding(vertical = 14.dp)
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(20.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.onboarding_quick_play),
                    color = Color(0xFFCBD5E1),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onChooseIntent("play", "play") }
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                )
                Text(
                    text = stringResource(R.string.onboarding_quick_library),
                    color = Color(0xFFCBD5E1),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onChooseIntent("library", "library") }
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                )
            }

            Spacer(modifier = Modifier.height(6.dp))
        }
    }
}

@Composable
private fun IntentChoiceCard(
    emoji: String,
    title: String,
    desc: String,
    accent: Color,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(DaishuLuthierPalette.EbonyCard.copy(alpha = 0.85f))
            .border(1.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(accent.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center
        ) {
            Text(emoji, fontSize = 22.sp)
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = Color(0xFFF8FAFC),
                fontSize = 15.sp,
                fontWeight = FontWeight.ExtraBold
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = desc,
                color = Color(0xFF94A3B8),
                fontSize = 12.sp,
                lineHeight = 17.sp
            )
        }
        Text(
            text = "›",
            color = accent,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

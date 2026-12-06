package com.guitatuna.app.ui.screens

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.guitatuna.app.core.AndroidGuitarAudioEngine
import com.guitatuna.app.core.PitchDspEngine
import com.guitatuna.app.data.SongItem
import com.guitatuna.app.data.TuningPreset
import com.guitatuna.app.ui.ResponsiveSpec
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TunerScreen(
    spec: ResponsiveSpec,
    tunings: List<TuningPreset>,
    songs: List<SongItem>,
    selectedTuningId: String,
    onTuningSelected: (String) -> Unit,
    audioEngine: AndroidGuitarAudioEngine,
    onOpenSong: (SongItem) -> Unit
) {
    val context = LocalContext.current
    val dspEngine = remember { PitchDspEngine(22050, 2048, 512) }

    val currentTuning = tunings.find { it.id == selectedTuningId } ?: tunings.firstOrNull()
    var menuExpanded by remember { mutableStateOf(false) }
    var a4Hz by remember { mutableIntStateOf(440) }
    var mode by remember { mutableStateOf("auto") }
    var isListening by remember { mutableStateOf(false) }

    var activeString by remember { mutableIntStateOf(currentTuning?.strings?.firstOrNull()?.stringNum ?: 6) }
    var displayNote by remember { mutableStateOf(currentTuning?.strings?.firstOrNull()?.note ?: "--") }
    var cents by remember { mutableIntStateOf(0) }
    var currentHz by remember { mutableDoubleStateOf(0.0) }
    var targetHz by remember { mutableDoubleStateOf(currentTuning?.strings?.firstOrNull()?.hz ?: 0.0) }
    var inTune by remember { mutableStateOf(false) }
    var overTension by remember { mutableStateOf(false) }
    var statusHint by remember { mutableStateOf("点击各弦试听标准参考音，开启拾音自动识别音高") }
    var idleGauge by remember { mutableStateOf(true) }
    var stabilityPct by remember { mutableIntStateOf(0) }
    var centHistory by remember { mutableStateOf(FloatArray(0)) }
    val tunedMap = remember { mutableStateMapOf<Int, Boolean>() }
    var lastChimeMs by remember { mutableLongStateOf(0L) }

    LaunchedEffect(selectedTuningId) {
        dspEngine.reset()
        tunedMap.clear()
        val first = currentTuning?.strings?.firstOrNull()
        if (first != null) {
            activeString = first.stringNum
            displayNote = first.note
            targetHz = first.hz
            currentHz = 0.0
            cents = 0
            inTune = false
            idleGauge = true
            statusHint = "当前预设：${currentTuning.description}"
        }
    }

    fun applyPitchResult(res: PitchDspEngine.PitchResult) {
        displayNote = res.note
        cents = res.cents
        currentHz = res.hz
        targetHz = res.targetHz
        inTune = res.inTune
        overTension = res.overTension
        idleGauge = false
        statusHint = res.hint
        stabilityPct = res.stabilityPercent
        centHistory = res.centHistory ?: FloatArray(0)
        if (res.matchedString > 0) {
            activeString = res.matchedString
        }
        if (res.inTune && res.matchedString > 0) {
            tunedMap[res.matchedString] = true
            val now = System.currentTimeMillis()
            if (now - lastChimeMs > 1500L) {
                lastChimeMs = now
                audioEngine.playSuccessChime()
                triggerCompatibleHaptic(context)
            }
        }
    }

    fun startMicCapture() {
        val ok = audioEngine.startMicrophoneStream(22050) { buf, len ->
            val curTargets = if (mode == "chromatic") emptyList() else currentTuning?.strings?.map { it.toDspTarget() }.orEmpty()
            val locked = if (mode == "manual") activeString else null
            val out = dspEngine.pushPcm16(buf, len, curTargets, locked)
            if (out != null && !out.silent) {
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    applyPitchResult(out)
                }
            }
        }
        isListening = ok
        statusHint = if (ok) {
            "🎙️ 正在低延迟拾音 (MPM 抗泛音引擎运行中)"
        } else {
            "当前设备无可用麦克风，可点击「拨弦信号模拟自测」验证调音引擎"
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) startMicCapture()
        else statusHint = "未授予麦克风权限，可使用模拟拨弦按钮体验调音"
    }

    DisposableEffect(Unit) {
        onDispose {
            audioEngine.stopMicrophoneStream()
        }
    }

    val recommendedSong = songs.find { it.tuningId == selectedTuningId } ?: songs.firstOrNull()

    // 提取表盘子组件与控制面板子组件，实现手机单列 & 折叠屏/平板/横屏双栏自适应排版！
    val gaugeCard: @Composable (Modifier) -> Unit = { mod ->
        Column(
            modifier = mod
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0xFF131A26))
                .border(1.dp, Color(0xFF1F2B3E), RoundedCornerShape(16.dp))
                .padding(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(spec.gaugeHeight)
            ) {
                val w = size.width
                val h = size.height
                val cx = w / 2f
                val cy = h - 12f
                val radius = min(w * 0.42f, h - 20f)

                drawArc(
                    color = Color(0xFF1E293B),
                    startAngle = 195f,
                    sweepAngle = 150f,
                    useCenter = false,
                    topLeft = Offset(cx - radius, cy - radius),
                    size = Size(radius * 2, radius * 2),
                    style = Stroke(width = 16f, cap = StrokeCap.Round)
                )

                drawArc(
                    color = if (inTune) Color(0xFF10B981) else Color(0x6610B981),
                    startAngle = 264f,
                    sweepAngle = 12f,
                    useCenter = false,
                    topLeft = Offset(cx - radius, cy - radius),
                    size = Size(radius * 2, radius * 2),
                    style = Stroke(width = if (inTune) 22f else 16f, cap = StrokeCap.Round)
                )

                for (c in -50..50 step 10) {
                    val rad = (1.5 * PI) + (c / 50.0) * (0.42 * PI)
                    val innerR = if (c == 0) radius - 24f else radius - 14f
                    val outerR = radius + 7f
                    drawLine(
                        color = if (c == 0) Color(0xFF10B981) else Color(0xFF475569),
                        start = Offset(
                            cx + (cos(rad) * innerR).toFloat(),
                            cy + (sin(rad) * innerR).toFloat()
                        ),
                        end = Offset(
                            cx + (cos(rad) * outerR).toFloat(),
                            cy + (sin(rad) * outerR).toFloat()
                        ),
                        strokeWidth = if (c == 0) 4.5f else 2.5f
                    )
                }

                if (!idleGauge) {
                    val clamped = cents.coerceIn(-50, 50)
                    val needleRad = (1.5 * PI) + (clamped / 50.0) * (0.42 * PI)
                    val needleColor = when {
                        inTune -> Color(0xFF10B981)
                        abs(clamped) > 15 -> Color(0xFFF59E0B)
                        else -> Color(0xFF38BDF8)
                    }
                    drawLine(
                        color = needleColor,
                        start = Offset(cx, cy),
                        end = Offset(
                            cx + (cos(needleRad) * (radius - 20f)).toFloat(),
                            cy + (sin(needleRad) * (radius - 20f)).toFloat()
                        ),
                        strokeWidth = 6.5f,
                        cap = StrokeCap.Round
                    )
                    drawCircle(color = needleColor, radius = 10f, center = Offset(cx, cy))
                }
            }

            Text(
                text = displayNote,
                fontSize = spec.noteFontSp.sp,
                fontWeight = FontWeight.Black,
                color = when {
                    inTune -> Color(0xFF10B981)
                    overTension -> Color(0xFFF43F5E)
                    else -> Color(0xFFF8FAFC)
                }
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "${if (cents > 0) "+$cents" else "$cents"} cents",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (inTune) Color(0xFF34D399) else Color(0xFFFBBF24),
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xFF1E293B))
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                )
                Text(
                    text = if (currentHz > 0) "${currentHz}Hz / 目标 ${targetHz}Hz" else "等待拨弦输入",
                    fontSize = 12.sp,
                    color = Color(0xFF94A3B8)
                )
            }

            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = statusHint,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                color = if (inTune) Color(0xFF34D399) else if (overTension) Color(0xFFFB7185) else Color(0xFFCBD5E1)
            )

            // 实时音高滚动波形轨迹带 (训练推弦音准与揉弦均匀度利器！)
            Spacer(modifier = Modifier.height(10.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFF090D15))
                    .border(1.dp, Color(0xFF1E293B), RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("📈 实时音分滚动轨迹 (-50c ~ +50c)", fontSize = 10.sp, color = Color(0xFF64748B))
                    if (!idleGauge) {
                        Text("延音稳定度: $stabilityPct%", fontSize = 10.sp, color = Color(0xFF34D399), fontWeight = FontWeight.Bold)
                    }
                }
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(42.dp)
                ) {
                    val midY = size.height / 2f
                    // 0 cent 绿色准音基准线
                    drawLine(
                        color = Color(0x5510B981),
                        start = Offset(0f, midY),
                        end = Offset(size.width, midY),
                        strokeWidth = 2f
                    )
                    if (centHistory.size >= 2) {
                        val stepX = size.width / 71f
                        var prevX = 0f
                        var prevY = midY - (centHistory[0].coerceIn(-50f, 50f) / 50f) * (midY - 4f)
                        for (i in 1 until centHistory.size) {
                            val curX = i * stepX
                            val curY = midY - (centHistory[i].coerceIn(-50f, 50f) / 50f) * (midY - 4f)
                            val lineCol = if (abs(centHistory[i]) <= 4f) Color(0xFF10B981) else Color(0xFF38BDF8)
                            drawLine(
                                color = lineCol,
                                start = Offset(prevX, prevY),
                                end = Offset(curX, curY),
                                strokeWidth = 3.5f,
                                cap = StrokeCap.Round
                            )
                            prevX = curX
                            prevY = curY
                        }
                    }
                }
            }

            if (mode != "chromatic" && currentTuning != null) {
                Spacer(modifier = Modifier.height(12.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(7.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    currentTuning.strings.forEach { st ->
                        val isSel = activeString == st.stringNum
                        val isDone = tunedMap[st.stringNum] == true
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .width(if (spec.widthDp < 360) 46.dp else 52.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (isSel) Color(0x283B82F6) else Color(0xFF0D131F))
                                .border(
                                    1.dp,
                                    when {
                                        isDone -> Color(0xFF10B981)
                                        isSel -> Color(0xFF3B82F6)
                                        else -> Color(0xFF263248)
                                    },
                                    RoundedCornerShape(10.dp)
                                )
                                .clickable {
                                    activeString = st.stringNum
                                    displayNote = st.note
                                    targetHz = st.hz
                                    audioEngine.pluckMidi(st.midi, 1.4, 0.42)
                                    statusHint = "🔊 播放 ${st.stringNum}弦 (${st.note} · ${st.hz}Hz) 参考音"
                                }
                                .padding(vertical = 6.dp)
                        ) {
                            Text("${st.stringNum}弦", fontSize = 10.sp, color = Color(0xFF94A3B8))
                            Text(st.note, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = Color.White)
                            Text(
                                text = if (isDone) "✓已准" else "${st.hz.toInt()}Hz",
                                fontSize = 9.sp,
                                color = if (isDone) Color(0xFF34D399) else Color(0xFF64748B)
                            )
                        }
                    }
                }
            }
        }
    }

    val sideToolsColumn: @Composable (Modifier) -> Unit = { mod ->
        Column(modifier = mod, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF131A26))
                    .border(1.dp, Color(0xFF1F2B3E), RoundedCornerShape(14.dp))
                    .padding(12.dp)
            ) {
                Text(
                    text = "🧪 拨弦信号模拟自测（注入真实含泛音 PCM 流验证 MPM 算法）",
                    fontSize = 11.sp,
                    color = Color(0xFF94A3B8)
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(-24 to "-24c", -7 to "-7c", 0 to "准音 0c", 14 to "+14c").forEach { (offsetCents, lbl) ->
                        Text(
                            text = lbl,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (offsetCents == 0) Color(0xFF34D399) else Color(0xFFE2E8F0),
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0xFF1C2536))
                                .border(
                                    1.dp,
                                    if (offsetCents == 0) Color(0x8810B981) else Color(0xFF2A364D),
                                    RoundedCornerShape(8.dp)
                                )
                                .clickable {
                                    val targetStr = currentTuning?.strings?.find { it.stringNum == activeString }
                                        ?: currentTuning?.strings?.firstOrNull()
                                    if (targetStr != null) {
                                        val baseHz = a4Hz * 2.0.pow((targetStr.midi - 69.0) / 12.0)
                                        val simHz = baseHz * 2.0.pow(offsetCents / 1200.0)
                                        audioEngine.pluckFrequency(simHz, 1.3, 0.38)
                                        dspEngine.reset()
                                        val targets = if (mode == "chromatic") emptyList() else currentTuning?.strings?.map { it.toDspTarget() }.orEmpty()
                                        val locked = if (mode == "manual") activeString else null
                                        val pcm = audioEngine.generateSyntheticGuitarFrame(simHz, 22050, 2560)
                                        var res: PitchDspEngine.PitchResult? = null
                                        repeat(3) {
                                            res = dspEngine.pushPcm16(pcm, pcm.size, targets, locked)
                                        }
                                        res?.let { if (!it.silent) applyPitchResult(it) }
                                    }
                                }
                                .padding(vertical = 8.dp),
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }

            if (recommendedSong != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFF112224))
                        .border(1.dp, Color(0x6610B981), RoundedCornerShape(14.dp))
                        .clickable { onOpenSong(recommendedSong) }
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (tunedMap.size >= (currentTuning?.strings?.size ?: 6)) "🎉 全弦已调准！立即开弹" else "🎵 当前调弦推荐练习曲",
                            color = Color(0xFF34D399),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "《${recommendedSong.title}》",
                            color = Color.White,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                        Text(
                            text = "${recommendedSong.difficultyLabel} · ${recommendedSong.arrangedKey}调 · 和弦: ${recommendedSong.chords.take(4).joinToString("/")}",
                            color = Color(0xFF94A3B8),
                            fontSize = 11.sp,
                            modifier = Modifier.padding(top = 2.dp)
                        )
                    }
                    Text("去弹唱 ›", color = Color(0xFF34D399), fontWeight = FontWeight.Bold, fontSize = 14.sp)
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = spec.horizontalPadding, vertical = 12.dp)
    ) {
        // 顶部调弦选择与 A4 校准栏 (FlowRow 自适应小屏自动换行不挤压)
        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xFF131A26))
                .border(1.dp, Color(0xFF1F2B3E), RoundedCornerShape(14.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.clickable { menuExpanded = true }
                ) {
                    Text(
                        text = currentTuning?.instrumentName ?: "吉他",
                        color = Color(0xFF34D399),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0x2810B981))
                            .padding(horizontal = 7.dp, vertical = 3.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "${currentTuning?.name ?: "标准调弦"} ▾",
                        color = Color(0xFFF8FAFC),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false }
                ) {
                    tunings.forEach { preset ->
                        DropdownMenuItem(
                            text = { Text("${preset.instrumentName} · ${preset.name}") },
                            onClick = {
                                menuExpanded = false
                                onTuningSelected(preset.id)
                            }
                        )
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xFF0B0F17))
                    .border(1.dp, Color(0xFF263248), RoundedCornerShape(8.dp))
                    .padding(horizontal = 6.dp, vertical = 3.dp)
            ) {
                Text(
                    text = "−",
                    color = Color(0xFF34D399),
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clickable {
                            a4Hz = (a4Hz - 1).coerceIn(415, 465)
                            dspEngine.a4Hz = a4Hz.toDouble()
                        }
                        .padding(horizontal = 6.dp)
                )
                Text(text = "A4=${a4Hz}Hz", color = Color(0xFFCBD5E1), fontSize = 11.sp)
                Text(
                    text = "+",
                    color = Color(0xFF34D399),
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clickable {
                            a4Hz = (a4Hz + 1).coerceIn(415, 465)
                            dspEngine.a4Hz = a4Hz.toDouble()
                        }
                        .padding(horizontal = 6.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // 模式与拾音开关行
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("auto" to "自动识弦", "manual" to "手动锁弦", "chromatic" to "半音阶").forEach { (key, label) ->
                    val selected = mode == key
                    Text(
                        text = label,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (selected) Color(0xFF042F2E) else Color(0xFFE2E8F0),
                        modifier = Modifier
                            .clip(RoundedCornerShape(9.dp))
                            .background(if (selected) Color(0xFF10B981) else Color(0xFF1C2536))
                            .clickable {
                                mode = key
                                dspEngine.reset()
                            }
                            .padding(horizontal = 10.dp, vertical = 7.dp)
                    )
                }
            }

            Text(
                text = if (isListening) "🎙️ 监听中" else "🎙️ 开启拾音",
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = if (isListening) Color(0xFF34D399) else Color(0xFFCBD5E1),
                modifier = Modifier
                    .clip(RoundedCornerShape(99.dp))
                    .background(if (isListening) Color(0x3310B981) else Color(0xFF1E293B))
                    .border(
                        1.dp,
                        if (isListening) Color(0xFF10B981) else Color(0xFF334155),
                        RoundedCornerShape(99.dp)
                    )
                    .clickable {
                        if (isListening) {
                            audioEngine.stopMicrophoneStream()
                            isListening = false
                        } else {
                            val hasPerm = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.RECORD_AUDIO
                            ) == PackageManager.PERMISSION_GRANTED
                            if (hasPerm) startMicCapture()
                            else permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    }
                    .padding(horizontal = 12.dp, vertical = 7.dp)
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        // 自适应单栏 / 双栏分屏呈现
        if (spec.isTwoPaneTuner) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.Top
            ) {
                gaugeCard(Modifier.weight(1.15f))
                sideToolsColumn(Modifier.weight(0.85f))
            }
        } else {
            gaugeCard(Modifier.fillMaxWidth())
            Spacer(modifier = Modifier.height(12.dp))
            sideToolsColumn(Modifier.fillMaxWidth())
        }
    }
}

/**
 * 兼容 Android 7.0 (API 24) ~ Android 15 (API 35) 的多版本震动反馈封装
 */
private fun triggerCompatibleHaptic(context: Context) {
    try {
        val vib: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            vm?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
        if (vib == null || !vib.hasVibrator()) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            vib.vibrate(VibrationEffect.createOneShot(45L, VibrationEffect.DEFAULT_AMPLITUDE))
        } else {
            @Suppress("DEPRECATION")
            vib.vibrate(45L)
        }
    } catch (_: Throwable) {
    }
}

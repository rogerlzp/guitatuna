package com.guitatuna.app.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.guitatuna.app.BuildConfig
import com.guitatuna.app.core.GuitarAudioEngine
import com.guitatuna.app.core.NativeGuitarFxBridge
import com.guitatuna.app.core.OpsTelemetryClient
import com.guitatuna.app.data.ChordVoicing
import com.guitatuna.app.ui.ResponsiveSpec
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ToolkitScreen(
    spec: ResponsiveSpec,
    chords: List<ChordVoicing>,
    audioEngine: GuitarAudioEngine,
    isLeftHanded: Boolean = false
) {
    val timeSigs = listOf("4/4" to 4, "3/4" to 3, "6/8" to 6)
    var bpm by remember { mutableIntStateOf(90) }
    var sigIdx by remember { mutableIntStateOf(0) }
    var metroPlaying by remember { mutableStateOf(false) }
    var currentBeat by remember { mutableIntStateOf(1) }
    val tapTimes = remember { mutableStateListOf<Long>() }

    var blitzRunning by remember { mutableStateOf(false) }
    var blitzSeconds by remember { mutableIntStateOf(30) }
    var blitzCount by remember { mutableIntStateOf(0) }
    var bestBlitz by remember { mutableIntStateOf(0) }
    var blitzTarget by remember { mutableStateOf("C") }

    var dictInst by remember { mutableStateOf("guitar") }

    // C++17 NDK 电箱琴效果器与内录状态
    val context = LocalContext.current
    var fxPreset by remember { mutableStateOf("clean") }
    var fxDrive by remember { mutableFloatStateOf(0.0f) }
    var fxChorus by remember { mutableFloatStateOf(0.25f) }
    var fxDelay by remember { mutableFloatStateOf(0.15f) }
    var fxReverb by remember { mutableFloatStateOf(0.32f) }
    var fxBodyWarmth by remember { mutableFloatStateOf(1.0f) }
    var isRecordingTake by remember { mutableStateOf(false) }
    var inputLevel by remember { mutableFloatStateOf(0f) }
    var hasTake by remember { mutableStateOf(audioEngine.hasRecordedTake()) }

    // 音频引擎实时诊断与音色/OTA 状态 (AE-106)
    var diagExpanded by remember { mutableStateOf(false) }
    var diagSnapshot by remember { mutableStateOf(audioEngine.readDiagnostics()) }
    var timbreMode by remember { mutableIntStateOf(audioEngine.getGuitarTimbreMode()) }
    var otaUrl by remember { mutableStateOf("http://10.0.2.2:8788") }
    var otaSyncBusy by remember { mutableStateOf(false) }

    LaunchedEffect(diagExpanded) {
        diagSnapshot = audioEngine.readDiagnostics()
        while (diagExpanded) {
            delay(500L)
            diagSnapshot = audioEngine.readDiagnostics()
        }
    }

    fun syncCppFx() {
        NativeGuitarFxBridge.setFxParameters(fxDrive, fxChorus, fxDelay, fxReverb, fxBodyWarmth)
    }

    LaunchedEffect(Unit) { syncCppFx() }

    DisposableEffect(Unit) {
        onDispose {
            audioEngine.stopMetronome()
            if (isRecordingTake) audioEngine.stopMicrophoneStream()
        }
    }

    val recPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            isRecordingTake = audioEngine.startFxPracticeRecorder { lvl ->
                inputLevel = lvl
            }
        }
    }

    LaunchedEffect(metroPlaying) {
        val totalBeats = timeSigs[sigIdx].second
        if (metroPlaying) {
            OpsTelemetryClient.track("metronome_start", mapOf("bpm" to bpm, "time_sig" to timeSigs[sigIdx].first))
            audioEngine.startMetronome(bpm, totalBeats) { beat ->
                currentBeat = beat
            }
        } else {
            audioEngine.stopMetronome()
            currentBeat = 1
        }
    }

    LaunchedEffect(bpm, sigIdx, metroPlaying) {
        if (metroPlaying) {
            audioEngine.updateMetronome(bpm, timeSigs[sigIdx].second)
        }
    }

    LaunchedEffect(blitzRunning) {
        if (!blitzRunning) return@LaunchedEffect
        while (blitzRunning && blitzSeconds > 0) {
            delay(1000L)
            blitzSeconds -= 1
            if (blitzSeconds <= 0) {
                blitzRunning = false
                if (blitzCount > bestBlitz) bestBlitz = blitzCount
            }
        }
    }

    val filteredChords = chords.filter { it.instrument == dictInst }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = spec.horizontalPadding, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 吉他音色切换卡片（Release 隐藏工程诊断参数）
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0xFF131A26))
                .border(1.dp, Color(0xFF1F2B3E), RoundedCornerShape(16.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = BuildConfig.ENABLE_DEV_TOOLS) { diagExpanded = !diagExpanded },
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (BuildConfig.ENABLE_DEV_TOOLS) "🩺 Audio Engine Diagnostics · 引擎诊断与音色" else "🎸 吉他与箱体音色切换",
                        color = Color.White,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 14.sp
                    )
                    if (BuildConfig.ENABLE_DEV_TOOLS) {
                        Text(
                            text = "${diagSnapshot.activeEngine} · ${diagSnapshot.sampleRateHz}Hz · ${diagSnapshot.loadedZones} 音区 · ${diagSnapshot.outputRoute}",
                            color = Color(0xFF94A3B8),
                            fontSize = 11.sp
                        )
                    } else {
                        Text(
                            text = "按当前曲风或练琴喜好随时切换原声钢弦、古典尼龙与电箱体音色",
                            color = Color(0xFF94A3B8),
                            fontSize = 11.sp
                        )
                    }
                }
                if (BuildConfig.ENABLE_DEV_TOOLS) {
                    Text(
                        text = if (diagExpanded) "收起 ▲" else "展开详情 ▼",
                        color = Color(0xFF38BDF8),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(
                    0 to "🎸 自动音色",
                    2 to "✨ 民谣钢弦",
                    1 to "🌿 古典尼龙",
                    3 to "⚡ 电琴清音",
                    4 to "🔥 电琴过载"
                ).forEach { (m, label) ->
                    val sel = timbreMode == m
                    Text(
                        text = label,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (sel) Color(0xFF042F2E) else Color(0xFFE2E8F0),
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (sel) Color(0xFF10B981) else Color(0xFF1C2536))
                            .clickable {
                                timbreMode = m
                                audioEngine.setGuitarTimbreMode(m)
                                diagSnapshot = audioEngine.readDiagnostics()
                            }
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }

            if (BuildConfig.ENABLE_DEV_TOOLS && diagExpanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF0B0F17))
                        .border(1.dp, Color(0xFF243044), RoundedCornerShape(10.dp))
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    listOf(
                        "Active Engine" to "${diagSnapshot.activeEngine} (${if (diagSnapshot.isNativeActive) "Native" else "Fallback"})",
                        "Audio API & Sharing" to "${diagSnapshot.audioApi} / ${diagSnapshot.sharingMode}",
                        "Stream State" to diagSnapshot.streamState,
                        "Actual Sample Rate" to "${diagSnapshot.sampleRateHz} Hz",
                        "Burst / Buffer / Cap" to "${diagSnapshot.framesPerBurst} / ${diagSnapshot.bufferSizeFrames} / ${diagSnapshot.bufferCapacityFrames} frames",
                        "XRun Count (Tunes)" to "${diagSnapshot.xrunCount} (${diagSnapshot.bufferTuneCount} auto-tunes)",
                        "RT Callback (Avg/Max)" to "${diagSnapshot.callbackAvgUs} / ${diagSnapshot.callbackMaxUs} µs",
                        "Sample Bank" to "${diagSnapshot.loadedZones} Zones · ${diagSnapshot.samplePackSource}",
                        "Output Route" to diagSnapshot.outputRoute
                    ).forEach { (k, v) ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(k, color = Color(0xFF94A3B8), fontSize = 11.sp)
                            Text(
                                v,
                                color = if (k == "XRun Count (Tunes)" && diagSnapshot.xrunCount > 0) Color(0xFFFBBF24) else Color(0xFF34D399),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    Text(
                        text = "📤 上报内测音频诊断快照",
                        color = Color(0xFF042F2E),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier
                            .padding(top = 6.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFF34D399))
                            .clickable {
                                OpsTelemetryClient.track(
                                    "audio_diagnostics_snapshot",
                                    mapOf(
                                        "sample_rate" to diagSnapshot.sampleRateHz,
                                        "frames_per_burst" to diagSnapshot.framesPerBurst,
                                        "avg_callback_us" to diagSnapshot.callbackAvgUs,
                                        "max_callback_us" to diagSnapshot.callbackMaxUs,
                                        "xrun_count" to diagSnapshot.xrunCount,
                                        "output_route" to diagSnapshot.outputRoute,
                                        "loaded_zones" to diagSnapshot.loadedZones
                                    )
                                )
                                Toast.makeText(context, "已上报音频性能快照（零音频数据）", Toast.LENGTH_SHORT).show()
                            }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }

                if (BuildConfig.ENABLE_DEV_TOOLS) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val isNative = diagSnapshot.isNativeActive
                        Text(
                            text = if (isNative) "🔁 A/B 切换至 Legacy Kotlin 引擎" else "🚀 A/B 切回 Native Oboe C++17",
                            color = Color(0xFF042F2E),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0xFF38BDF8))
                                .clickable {
                                    audioEngine.switchEngineBackend(context, !isNative)
                                    diagSnapshot = audioEngine.readDiagnostics()
                                    Toast.makeText(context, "已切换至 ${diagSnapshot.activeEngine}", Toast.LENGTH_SHORT).show()
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                        Text(
                            text = "🥁 试听原声鼓 (Crash/Ride)",
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0xFF1E293B))
                                .clickable {
                                    audioEngine.playDrumHit("kick")
                                    audioEngine.playDrumHit("crash")
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = otaUrl,
                            onValueChange = { otaUrl = it },
                            singleLine = true,
                            label = { Text("Studio OTA 服务地址", fontSize = 10.sp) },
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = if (otaSyncBusy) "拉取中..." else "⬇️ OTA 热更新音色包",
                            color = Color(0xFF042F2E),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (otaSyncBusy) Color(0xFF64748B) else Color(0xFFF59E0B))
                                .clickable(enabled = !otaSyncBusy) {
                                    otaSyncBusy = true
                                    Thread {
                                        val res = audioEngine.syncOtaSamplePack(context, otaUrl)
                                        Handler(Looper.getMainLooper()).post {
                                            otaSyncBusy = false
                                            diagSnapshot = audioEngine.readDiagnostics()
                                            val msg = res.getOrElse { "OTA 更新失败: ${it.message}" }
                                            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                        }
                                    }.start()
                                }
                                .padding(horizontal = 10.dp, vertical = 10.dp)
                        )
                    }
                }
            }
        }

        if (BuildConfig.ENABLE_DEV_TOOLS) {
            // 0. C++17 NDK 电箱琴效果器与内录台 (仅 Debug 开发版可见)
            Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0xFF131A26))
                .border(1.dp, Color(0xFF1F2B3E), RoundedCornerShape(16.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("🎛️ C++17 原生电箱琴效果器与内录台", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                Text(
                    text = if (NativeGuitarFxBridge.isNativeLoaded) "NDK C++ 已激活" else "DSP 就绪",
                    color = Color(0xFF34D399),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(99.dp))
                        .background(Color(0x2810B981))
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                )
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(
                    Triple("clean", "🌿 木吉他美音", floatArrayOf(0.0f, 0.25f, 0.12f, 0.32f, 1.0f)),
                    Triple("blues", "🎷 蓝调暖过载", floatArrayOf(0.38f, 0.12f, 0.22f, 0.28f, 0.5f)),
                    Triple("rock", "🔥 摇滚失真墙", floatArrayOf(0.82f, 0.08f, 0.28f, 0.25f, 0.2f)),
                    Triple("ambient", "🌌 梦幻合唱厅", floatArrayOf(0.05f, 0.72f, 0.55f, 0.78f, 0.9f))
                ).forEach { (id, name, p) ->
                    val active = fxPreset == id
                    Text(
                        text = name,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (active) Color(0xFF042F2E) else Color(0xFFE2E8F0),
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (active) Color(0xFF10B981) else Color(0xFF1C2536))
                            .clickable {
                                fxPreset = id
                                fxDrive = p[0]; fxChorus = p[1]; fxDelay = p[2]; fxReverb = p[3]; fxBodyWarmth = p[4]
                                syncCppFx()
                                audioEngine.auditionCppFxRiff()
                            }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("过载失真 ${(fxDrive * 100).toInt()}%", color = Color(0xFF94A3B8), fontSize = 11.sp, modifier = Modifier.weight(0.32f))
                Slider(
                    value = fxDrive,
                    onValueChange = { fxDrive = it; syncCppFx() },
                    modifier = Modifier.weight(0.68f)
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("合唱与混响 ${((fxChorus + fxReverb) * 50).toInt()}%", color = Color(0xFF94A3B8), fontSize = 11.sp, modifier = Modifier.weight(0.32f))
                Slider(
                    value = fxReverb,
                    onValueChange = { fxReverb = it; fxChorus = (it * 0.8f).coerceAtMost(1f); syncCppFx() },
                    modifier = Modifier.weight(0.68f)
                )
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "🎸 试听当前效果链 Riff",
                    color = Color(0xFF042F2E),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(9.dp))
                        .background(Color(0xFF10B981))
                        .clickable { audioEngine.auditionCppFxRiff() }
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                )

                Text(
                    text = if (isRecordingTake) "⏹ 停止内录 (电平 ${(inputLevel * 100).toInt()}%)" else "🔴 录制真琴效果片段",
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(9.dp))
                        .background(if (isRecordingTake) Color(0xFFF43F5E) else Color(0xFF1C2536))
                        .clickable {
                            if (isRecordingTake) {
                                audioEngine.stopMicrophoneStream()
                                isRecordingTake = false
                                hasTake = audioEngine.hasRecordedTake()
                            } else {
                                val hasPerm = ContextCompat.checkSelfPermission(
                                    context, Manifest.permission.RECORD_AUDIO
                                ) == PackageManager.PERMISSION_GRANTED
                                if (hasPerm) {
                                    isRecordingTake = audioEngine.startFxPracticeRecorder { lvl -> inputLevel = lvl }
                                } else {
                                    recPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                }
                            }
                        }
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                )

                if (hasTake) {
                    Text(
                        text = "▶️ 回放内录 (${audioEngine.getRecordedDurationSec()}s)",
                        color = Color(0xFF93C5FD),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(9.dp))
                            .background(Color(0x2E3B82F6))
                            .clickable { audioEngine.playLastRecordedTake() }
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }
        }
        }

        // 1. 专业节拍器
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0xFF131A26))
                .border(1.dp, Color(0xFF1F2B3E), RoundedCornerShape(16.dp))
                .padding(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("⏱️ 专业节拍器 (流式混音零漂移)", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Text(timeSigs[sigIdx].first, color = Color(0xFF34D399), fontWeight = FontWeight.Bold, fontSize = 12.sp)
            }

            Spacer(modifier = Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val totalBeats = timeSigs[sigIdx].second
                for (b in 1..totalBeats) {
                    val lit = metroPlaying && currentBeat == b
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(
                                when {
                                    lit && b == 1 -> Color(0xFF10B981)
                                    lit -> Color(0x4D3B82F6)
                                    else -> Color(0xFF0D131F)
                                }
                            )
                            .border(1.5.dp, if (lit) Color(0xFF34D399) else Color(0xFF263248), CircleShape)
                    ) {
                        Text(
                            text = "$b",
                            color = if (lit && b == 1) Color(0xFF042F2E) else Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(-5, -1).forEach { d ->
                    Text(
                        text = "$d",
                        color = Color(0xFFCBD5E1),
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFF1C2536))
                            .clickable { bpm = (bpm + d).coerceIn(40, 220) }
                            .padding(horizontal = 9.dp, vertical = 6.dp)
                    )
                }
                Text("$bpm BPM", color = Color(0xFF34D399), fontSize = 24.sp, fontWeight = FontWeight.Black)
                listOf("+1" to 1, "+5" to 5).forEach { (lbl, d) ->
                    Text(
                        text = lbl,
                        color = Color(0xFFCBD5E1),
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFF1C2536))
                            .clickable { bpm = (bpm + d).coerceIn(40, 220) }
                            .padding(horizontal = 9.dp, vertical = 6.dp)
                    )
                }
            }

            Slider(
                value = bpm.toFloat(),
                onValueChange = { bpm = it.roundToInt().coerceIn(40, 220) },
                valueRange = 40f..220f
            )

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = if (metroPlaying) "⏹ 停止节拍" else "▶ 启动节拍",
                    color = Color(0xFF042F2E),
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (metroPlaying) Color(0xFFF59E0B) else Color(0xFF10B981))
                        .clickable { metroPlaying = !metroPlaying }
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                )

                Text(
                    text = "👆 Tap 点按测速",
                    color = Color(0xFFE2E8F0),
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF1C2536))
                        .clickable {
                            val now = System.currentTimeMillis()
                            tapTimes.removeAll { now - it > 3000L }
                            tapTimes.add(now)
                            audioEngine.playDrumHit("click")
                            if (tapTimes.size >= 2) {
                                val intervals = (1 until tapTimes.size).map { tapTimes[it] - tapTimes[it - 1] }
                                val avg = intervals.average()
                                if (avg > 100) {
                                    bpm = (60000.0 / avg).roundToInt().coerceIn(40, 220)
                                }
                            }
                        }
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                )

                Text(
                    text = "拍号 ${timeSigs[sigIdx].first}",
                    color = Color(0xFFE2E8F0),
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF1C2536))
                        .clickable { sigIdx = (sigIdx + 1) % timeSigs.size }
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
        }

        // 2. 30秒和弦闪电切换游戏
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0xFF131A26))
                .border(1.dp, Color(0xFF1F2B3E), RoundedCornerShape(16.dp))
                .padding(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("⚡ 30秒和弦闪电切换挑战", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Text("最高纪录: $bestBlitz 次", color = Color(0xFFFBBF24), fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }

            Spacer(modifier = Modifier.height(8.dp))
            if (!blitzRunning) {
                Text("随机刷出常用开放和弦，训练左手肌肉记忆！", color = Color(0xFF94A3B8), fontSize = 12.sp)
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "🚀 开始 30 秒极速挑战",
                    color = Color(0xFF042F2E),
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF10B981))
                        .clickable {
                            blitzSeconds = 30
                            blitzCount = 0
                            blitzTarget = "C"
                            blitzRunning = true
                        }
                        .padding(horizontal = 18.dp, vertical = 9.dp)
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("⏳ 剩余 ${blitzSeconds}s", color = Color(0xFFCBD5E1), fontSize = 12.sp)
                    Text("已完成: $blitzCount 次", color = Color(0xFF34D399), fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
                Text(blitzTarget, color = Color(0xFFFBBF24), fontSize = 44.sp, fontWeight = FontWeight.Black)
                Text(
                    text = "🎸 按好并扫响 [$blitzTarget] ▸ 下一和弦",
                    color = Color(0xFF042F2E),
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF10B981))
                        .clickable {
                            chords.find { it.symbol == blitzTarget }?.let {
                                audioEngine.strumMidiNotes(it.midiNotes, 0.28)
                            }
                            val pool = listOf("C", "G", "Am", "Em", "Fmaj7", "D", "Dm").filter { it != blitzTarget }
                            blitzTarget = pool.random()
                            blitzCount += 1
                        }
                        .padding(horizontal = 16.dp, vertical = 9.dp)
                )
            }
        }

        // 3. 自适应 1~4 列和弦指法字典网格
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0xFF131A26))
                .border(1.dp, Color(0xFF1F2B3E), RoundedCornerShape(16.dp))
                .padding(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (isLeftHanded) "📖 和弦指法字典（左手镜像）" else "📖 和弦指法字典",
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("guitar" to "吉他", "ukulele" to "尤克").forEach { (k, lbl) ->
                        val active = dictInst == k
                        Text(
                            text = lbl,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (active) Color(0xFF042F2E) else Color(0xFF94A3B8),
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (active) Color(0xFF10B981) else Color(0xFF0B0F17))
                                .clickable { dictInst = k }
                                .padding(horizontal = 9.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            val cols = spec.chordGridColumns
            filteredChords.chunked(cols).forEach { rowGroup ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    rowGroup.forEach { chord ->
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0xFF0D131F))
                                .border(1.dp, Color(0xFF263248), RoundedCornerShape(12.dp))
                                .clickable { audioEngine.strumMidiNotes(chord.midiNotes, 0.30) }
                                .padding(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(chord.symbol, color = Color(0xFF34D399), fontSize = 17.sp, fontWeight = FontWeight.Black)
                                if (chord.isBarre) {
                                    Text("横按", color = Color(0xFFFBBF24), fontSize = 10.sp)
                                }
                            }
                            Text(chord.nameZh, color = Color(0xFF94A3B8), fontSize = 11.sp)
                            Spacer(modifier = Modifier.height(6.dp))

                            val maxFret = chord.frets.maxOrNull() ?: 4
                            val minPosFret = chord.frets.filter { it > 0 }.minOrNull() ?: 1
                            val baseFret = if (maxFret <= 4) 1 else minPosFret
                            val orderedIndices = if (isLeftHanded) chord.frets.indices.reversed().toList() else chord.frets.indices.toList()

                            if (baseFret > 1) {
                                Text(
                                    text = "起始把位：第 ${baseFret} 品 (Fr)",
                                    color = Color(0xFFFDE68A),
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color(0xFF131B2B))
                                    .padding(6.dp),
                                horizontalArrangement = Arrangement.SpaceEvenly
                            ) {
                                orderedIndices.forEach { idx ->
                                    val fretVal = chord.frets[idx]
                                    val finger = chord.fingers.getOrElse(idx) { 0 }
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Text(
                                            text = when {
                                                fretVal < 0 -> "✕"
                                                fretVal == 0 -> "○"
                                                else -> " "
                                            },
                                            color = Color(0xFFCBD5E1),
                                            fontSize = 9.sp
                                        )
                                        for (f in baseFret..(baseFret + 3)) {
                                            Box(
                                                contentAlignment = Alignment.Center,
                                                modifier = Modifier
                                                    .size(width = 15.dp, height = 15.dp)
                                                    .border(0.5.dp, Color(0xFF334155))
                                            ) {
                                                if (fretVal == f) {
                                                    Box(
                                                        contentAlignment = Alignment.Center,
                                                        modifier = Modifier
                                                            .size(12.dp)
                                                            .clip(CircleShape)
                                                            .background(Color(0xFF10B981))
                                                    ) {
                                                        Text(
                                                            text = if (finger > 0) "$finger" else "",
                                                            color = Color(0xFF042F2E),
                                                            fontSize = 8.sp,
                                                            fontWeight = FontWeight.Black
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    repeat(cols - rowGroup.size) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

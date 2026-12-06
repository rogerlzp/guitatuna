package com.guitatuna.app.ui.screens

import android.Manifest
import android.content.pm.PackageManager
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.guitatuna.app.core.AndroidGuitarAudioEngine
import com.guitatuna.app.core.ChordDetectorEngine
import com.guitatuna.app.core.HomeworkAssignment
import com.guitatuna.app.core.PosterAndHomeworkHelper
import com.guitatuna.app.core.ScoreTheoryEngine
import com.guitatuna.app.data.CatalogRepository
import com.guitatuna.app.data.ChordVoicing
import com.guitatuna.app.data.SongItem
import com.guitatuna.app.data.TuningPreset
import com.guitatuna.app.ui.ResponsiveSpec
import kotlinx.coroutines.delay

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SongDetailScreen(
    spec: ResponsiveSpec,
    song: SongItem,
    tunings: List<TuningPreset>,
    chords: List<ChordVoicing>,
    currentTuningId: String,
    audioEngine: AndroidGuitarAudioEngine,
    homework: HomeworkAssignment? = null,
    onBack: () -> Unit,
    onJumpToTuning: (String) -> Unit
) {
    val context = LocalContext.current
    val scrollState = rememberScrollState()
    val chromaLookup = remember(chords) { CatalogRepository.buildChromaLookup(chords) }

    var viewMode by remember { mutableStateOf("lyrics") }
    var transpose by remember { mutableIntStateOf(0) }
    var simplify by remember { mutableStateOf(homework?.simplify ?: false) }
    var toDegree by remember { mutableStateOf(false) }
    var autoScroll by remember { mutableStateOf(false) }

    var selectedPopupChord by remember { mutableStateOf<ChordVoicing?>(null) }

    var isPlaying by remember { mutableStateOf(false) }
    var speed by remember { mutableDoubleStateOf(homework?.speed ?: 1.0) }
    var currentBar by remember { mutableIntStateOf(1) }
    var currentBeat by remember { mutableIntStateOf(1) }
    val totalBars = song.tabMeasures.size.coerceAtLeast(1)
    var loopStartBar by remember { mutableIntStateOf(1) }
    var loopEndBar by remember { mutableIntStateOf(totalBars) }
    val stemMute = remember {
        mutableStateMapOf("lead" to false, "guitar" to false, "bass" to false, "drums" to false)
    }

    var gameMicOn by remember { mutableStateOf(false) }
    var gameScore by remember { mutableIntStateOf(0) }
    var gameCombo by remember { mutableIntStateOf(0) }
    var gameHits by remember { mutableIntStateOf(0) }
    var gameTotal by remember { mutableIntStateOf(0) }
    var gameFeedback by remember { mutableStateOf("开启伴奏并对准目标和弦扫弦！") }
    var gameTimingBadge by remember { mutableStateOf("READY") }
    var gameDiagTip by remember { mutableStateOf("AI 闷弦诊断就绪：将逐弦检测左手按弦清晰度") }
    var gameTargetChord by remember { mutableStateOf(song.chords.firstOrNull() ?: "C") }

    val isMinorKey = song.arrangedKey.endsWith("m")
    val displayedKey = ScoreTheoryEngine.transformChord(
        song.arrangedKey.removeSuffix("m"), transpose, false, false, "C"
    ) + if (isMinorKey) "m" else ""

    val parsedScore = remember(song.chordPro, transpose, simplify, toDegree, displayedKey) {
        ScoreTheoryEngine.parseChordPro(song.chordPro, transpose, simplify, toDegree, displayedKey)
    }

    LaunchedEffect(autoScroll, viewMode) {
        while (autoScroll && viewMode == "lyrics") {
            delay(80L)
            scrollState.scrollTo((scrollState.value + 3).coerceAtMost(scrollState.maxValue))
        }
    }

    LaunchedEffect(isPlaying) {
        if (!isPlaying) {
            audioEngine.allNotesOff()
            return@LaunchedEffect
        }
        val beatsPerBar = song.beatsPerBar.coerceAtLeast(1)
        val msPerBeat = 60000.0 / song.bpm.coerceAtLeast(40)
        val msPerBar = msPerBeat * beatsPerBar
        var cursorMs = ((loopStartBar - 1) * msPerBar).toLong()
        var lastWall = System.currentTimeMillis()
        var strumToggle = 0

        fun fireRange(fromMs: Long, toMs: Long) {
            if (stemMute["lead"] != true) {
                song.stems.lead.filter { it.ms in fromMs until toMs }.forEach { ev ->
                    ev.midis.forEach { m -> audioEngine.pluckLeadMidi(m + transpose, 1.05, 0.34) }
                }
            }
            if (stemMute["guitar"] != true) {
                song.stems.guitar.filter { it.ms in fromMs until toMs }.forEach { ev ->
                    val beatPos = (ev.ms / msPerBeat) % beatsPerBar
                    val isOffbeatUpstroke = (beatPos - beatPos.toInt()) >= 0.35 || (strumToggle++ % 2 == 1 && beatPos >= 1.0)
                    audioEngine.strumMidiNotes(ev.midis.map { it + transpose }, 0.24, upstroke = isOffbeatUpstroke)
                }
            }
            if (stemMute["bass"] != true) {
                song.stems.bass.filter { it.ms in fromMs until toMs }.forEach { ev ->
                    audioEngine.playBassMidi(ev.midi + transpose, 1.25, 0.35)
                }
            }
            if (stemMute["drums"] != true) {
                song.stems.drums.filter { it.ms in fromMs until toMs }.forEach { ev ->
                    audioEngine.playDrumHit(ev.type)
                }
            }
        }

        fireRange(cursorMs, cursorMs + 50L)

        while (isPlaying) {
            delay(45L)
            val now = System.currentTimeMillis()
            val delta = ((now - lastWall) * speed).toLong()
            lastWall = now
            val prev = cursorMs
            cursorMs += delta

            val loopStartMs = ((loopStartBar - 1) * msPerBar).toLong()
            val loopEndMs = (loopEndBar * msPerBar).toLong().coerceAtMost(song.totalMs.coerceAtLeast(2000L))

            if (cursorMs >= loopEndMs) {
                cursorMs = loopStartMs
                fireRange(cursorMs, cursorMs + 50L)
            } else {
                fireRange(prev, cursorMs)
            }

            val barIdx = (cursorMs / msPerBar).toInt()
            currentBar = barIdx + 1
            currentBeat = ((cursorMs % msPerBar) / (msPerBar / beatsPerBar)).toInt() + 1

            song.tabMeasures.getOrNull(barIdx)?.events?.firstOrNull { !it.chord.isNullOrEmpty() }?.chord?.let { rawCh ->
                gameTargetChord = ScoreTheoryEngine.transformChord(rawCh, transpose, simplify, false, displayedKey)
            }
        }
    }

    fun recordJudge(hit: Boolean, played: String, timingTag: String = "PERFECT", diag: String = "✅ 弦音饱满清晰无闷音！") {
        gameTotal += 1
        gameTimingBadge = timingTag
        gameDiagTip = diag
        if (hit) {
            gameHits += 1
            gameCombo += 1
            val timingBonus = if (timingTag == "PERFECT") 25 else 0
            val pts = 100 + gameCombo * 15 + timingBonus
            gameScore += pts
            val tZh = when (timingTag) {
                "EARLY" -> "⚡略抢拍"
                "LATE" -> "⏳略拖拍"
                else -> "🎯卡点精准"
            }
            gameFeedback = "$tZh · 命中 [$played] (+${pts}分)"
        } else {
            gameCombo = 0
            gameFeedback = "识别到 [$played]，当前目标为 [$gameTargetChord]"
        }
    }

    fun startGameMic() {
        var lastJudgedBar = -1
        var prevRms = 0.0
        val beatMs = (60000.0 / (song.bpm * speed).coerceAtLeast(35.0)).toInt()
        val ok = audioEngine.startMicrophoneStream(22050) { pcm, len ->
            if (lastJudgedBar == currentBar) return@startMicrophoneStream
            val offsetMs = ((System.currentTimeMillis() % beatMs).toInt()) - (beatMs / 2)
            val match = ChordDetectorEngine.detectChordWithDiagnosis(
                pcm, len, 22050, parsedScore.usedChords, chromaLookup,
                gameTargetChord, offsetMs / 3, prevRms
            )
            prevRms = if (match.silent) 0.0 else 0.04
            if (!match.silent && match.confidence >= 0.66) {
                lastJudgedBar = currentBar
                val isHit = match.detectedChord == gameTargetChord
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    recordJudge(isHit, match.detectedChord, match.timingTag, match.diagnosisTip)
                }
            }
        }
        gameMicOn = ok
        if (!ok) {
            gameFeedback = "设备无可用麦克风，可点下方「模拟扫弦」体验节奏与闷弦诊断"
        }
    }

    val micPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) startGameMic()
    }

    DisposableEffect(Unit) {
        onDispose {
            isPlaying = false
            audioEngine.allNotesOff()
            audioEngine.stopMicrophoneStream()
        }
    }

    val reqTuning = tunings.find { it.id == song.tuningId }
    val needSpecialTuning = song.tuningId != currentTuningId

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        // 大屏平板自动居中限制最佳阅谱视宽 (max 880dp)，小屏手机 100% 铺满
        Column(
            modifier = Modifier
                .widthIn(max = 880.dp)
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(start = spec.horizontalPadding, end = spec.horizontalPadding, top = 8.dp, bottom = 92.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "‹ 返回曲库",
                    color = Color(0xFF38BDF8),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clickable { onBack() }
                        .padding(vertical = 6.dp)
                )
                Text(
                    text = "${displayedKey}调 · ${(song.bpm * speed).toInt()} BPM",
                    color = Color(0xFF34D399),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0xFF131A26))
                    .border(1.dp, Color(0xFF1F2B3E), RoundedCornerShape(16.dp))
                    .padding(14.dp)
            ) {
                Text(song.title, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                Text("${song.artist} · ${song.license}", color = Color(0xFF94A3B8), fontSize = 11.sp)

                if (homework != null) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "🎓 老师布置作业：${homework.teacherNote}",
                        color = Color(0xFF93C5FD),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(9.dp))
                            .background(Color(0x263B82F6))
                            .border(1.dp, Color(0x663B82F6), RoundedCornerShape(9.dp))
                            .padding(horizontal = 10.dp, vertical = 7.dp)
                    )
                }

                if (needSpecialTuning) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0x29F59E0B))
                            .border(1.dp, Color(0x73F59E0B), RoundedCornerShape(10.dp))
                            .clickable { onJumpToTuning(song.tuningId) }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("⚠️ 需「${reqTuning?.name ?: song.tuningId}」", color = Color(0xFFFBBF24), fontSize = 12.sp)
                        Text("去调音 ▸", color = Color(0xFFFBBF24), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF0B0F17))
                        .padding(4.dp)
                ) {
                    listOf(
                        "lyrics" to "弹唱词谱",
                        "tab" to "六线谱",
                        "stems" to "四轨伴奏",
                        "game" to "听音打分"
                    ).forEach { (m, label) ->
                        val active = viewMode == m
                        Text(
                            text = label,
                            fontSize = if (spec.widthDp < 360) 11.sp else 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (active) Color(0xFF042F2E) else Color(0xFF94A3B8),
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (active) Color(0xFF10B981) else Color.Transparent)
                                .clickable { viewMode = m }
                                .padding(vertical = 7.dp),
                            textAlign = TextAlign.Center
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFF0B0F17))
                            .border(1.dp, Color(0xFF263248), RoundedCornerShape(8.dp))
                    ) {
                        Text(
                            text = "降调♭",
                            fontSize = 11.sp,
                            color = Color(0xFF38BDF8),
                            modifier = Modifier
                                .clickable { transpose = (transpose - 1).coerceIn(-6, 6) }
                                .padding(horizontal = 8.dp, vertical = 5.dp)
                        )
                        Text(
                            text = if (transpose == 0) "原调" else if (transpose > 0) "+$transpose" else "$transpose",
                            fontSize = 11.sp,
                            color = Color(0xFFFBBF24),
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 6.dp)
                        )
                        Text(
                            text = "升调♯",
                            fontSize = 11.sp,
                            color = Color(0xFF38BDF8),
                            modifier = Modifier
                                .clickable { transpose = (transpose + 1).coerceIn(-6, 6) }
                                .padding(horizontal = 8.dp, vertical = 5.dp)
                        )
                    }

                    Text(
                        text = "免横按简化",
                        fontSize = 11.sp,
                        color = if (simplify) Color(0xFF34D399) else Color(0xFFCBD5E1),
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (simplify) Color(0x3310B981) else Color(0xFF1C2536))
                            .clickable { simplify = !simplify }
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    )

                    Text(
                        text = "级数谱",
                        fontSize = 11.sp,
                        color = if (toDegree) Color(0xFF34D399) else Color(0xFFCBD5E1),
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (toDegree) Color(0x3310B981) else Color(0xFF1C2536))
                            .clickable { toDegree = !toDegree }
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    )

                    if (viewMode == "lyrics") {
                        Text(
                            text = if (autoScroll) "⏸ 滚屏中" else "⇣ 自动滚屏",
                            fontSize = 11.sp,
                            color = if (autoScroll) Color(0xFF34D399) else Color(0xFFCBD5E1),
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (autoScroll) Color(0x3310B981) else Color(0xFF1C2536))
                                .clickable { autoScroll = !autoScroll }
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF131A26))
                    .border(1.dp, Color(0xFF1F2B3E), RoundedCornerShape(14.dp))
                    .padding(12.dp)
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text("点按试听指法：", color = Color(0xFF94A3B8), fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
                    parsedScore.usedChords.forEach { sym ->
                        Text(
                            text = "🔊 $sym",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF34D399),
                            modifier = Modifier
                                .clip(RoundedCornerShape(7.dp))
                                .background(Color(0xFF1C2536))
                                .clickable {
                                    val cObj = chords.find { it.instrument == song.instrument && it.symbol == sym }
                                        ?: chords.find { it.symbol == sym }
                                    if (cObj != null) {
                                        audioEngine.strumMidiNotes(cObj.midiNotes, 0.30)
                                        selectedPopupChord = cObj
                                    }
                                }
                                .padding(horizontal = 9.dp, vertical = 4.dp)
                        )
                    }
                }

                selectedPopupChord?.let { c ->
                    Spacer(modifier = Modifier.height(8.dp))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFF0B0F17))
                            .padding(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("${c.symbol} · ${c.nameZh}", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            Text("收起 ✕", color = Color(0xFF94A3B8), fontSize = 11.sp, modifier = Modifier.clickable { selectedPopupChord = null })
                        }
                        Text(
                            text = "弦品(低→高): ${c.frets.joinToString(" ") { if (it < 0) "X" else it.toString() }}  |  指法: ${c.fingers.joinToString(" ") { if (it == 0) "-" else it.toString() }}",
                            color = Color(0xFFFBBF24),
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                        Text(c.description, color = Color(0xFF94A3B8), fontSize = 11.sp, modifier = Modifier.padding(top = 2.dp))
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            when (viewMode) {
                "lyrics" -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0xFF131A26))
                            .border(1.dp, Color(0xFF1F2B3E), RoundedCornerShape(14.dp))
                            .padding(14.dp)
                    ) {
                        val lyricFont = if (spec.widthDp >= 600) 17.sp else 15.sp
                        parsedScore.blocks.forEach { block ->
                            if (block.isSection) {
                                Text(
                                    text = "▎${block.sectionTitle}",
                                    color = Color(0xFFFBBF24),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(top = 10.dp, bottom = 4.dp)
                                )
                            } else {
                                FlowRow(modifier = Modifier.padding(bottom = 8.dp)) {
                                    block.tokens.forEach { tk ->
                                        Column(
                                            modifier = Modifier
                                                .padding(end = 3.dp, bottom = 3.dp)
                                                .clickable(enabled = tk.lookupChord.isNotEmpty()) {
                                                    chords.find { it.symbol == tk.lookupChord }?.let {
                                                        audioEngine.strumMidiNotes(it.midiNotes, 0.30)
                                                        selectedPopupChord = it
                                                    }
                                                }
                                        ) {
                                            Text(
                                                text = tk.displayChord.ifEmpty { " " },
                                                color = Color(0xFF10B981),
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.ExtraBold
                                            )
                                            Text(
                                                text = tk.lyric,
                                                color = Color(0xFFF1F5F9),
                                                fontSize = lyricFont
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                "tab" -> {
                    val isUku = song.instrument == "ukulele"
                    val strLabels = if (isUku) listOf("A", "E", "C", "G") else listOf("e", "B", "G", "D", "A", "E")
                    val tabCols = if (spec.widthDp >= 700) 2 else 1

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0xFF131A26))
                            .border(1.dp, Color(0xFF1F2B3E), RoundedCornerShape(14.dp))
                            .padding(14.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("🔁 循环区间: 第 $loopStartBar ~ $loopEndBar 小节", color = Color(0xFFFBBF24), fontSize = 12.sp)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = "切换A-B段",
                                    color = Color(0xFF93C5FD),
                                    fontSize = 11.sp,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(Color(0xFF1C2536))
                                        .clickable {
                                            if (totalBars > 2) {
                                                val nextA = if (loopStartBar >= totalBars - 1) 1 else loopStartBar + 1
                                                loopStartBar = nextA
                                                loopEndBar = (nextA + 1).coerceAtMost(totalBars)
                                            }
                                        }
                                        .padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                                Text(
                                    text = "全曲",
                                    color = Color(0xFF93C5FD),
                                    fontSize = 11.sp,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(Color(0xFF1C2536))
                                        .clickable {
                                            loopStartBar = 1
                                            loopEndBar = totalBars
                                        }
                                        .padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        song.tabMeasures.withIndex().chunked(tabCols).forEach { pair ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 10.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                pair.forEach { (idx, measure) ->
                                    val barNum = idx + 1
                                    val isCurBar = currentBar == barNum
                                    val firstChord = measure.events.firstOrNull { !it.chord.isNullOrEmpty() }?.chord?.let {
                                        ScoreTheoryEngine.transformChord(it, transpose, simplify, toDegree, displayedKey)
                                    } ?: ""

                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(Color(0xFF0B0F17))
                                            .border(
                                                1.dp,
                                                if (isCurBar) Color(0xFF10B981) else Color(0xFF1E293B),
                                                RoundedCornerShape(10.dp)
                                            )
                                            .padding(10.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                text = "第 $barNum 小节 ${if (firstChord.isNotEmpty()) "[$firstChord]" else ""}",
                                                color = Color(0xFF94A3B8),
                                                fontSize = 11.sp
                                            )
                                            // 显示扫弦方向箭头 ↓ ↑ 与节拍时值提示
                                            val strokes = measure.events.mapNotNull { it.stroke.takeIf { s -> s.isNotEmpty() } }
                                            if (strokes.isNotEmpty()) {
                                                Text(
                                                    text = "扫弦: ${strokes.joinToString(" ")}",
                                                    color = Color(0xFFFBBF24),
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                        strLabels.forEachIndexed { sIdx, lbl ->
                                            val strNum = sIdx + 1
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(lbl, color = Color(0xFF64748B), fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                                                measure.events.forEach { ev ->
                                                    val found = ev.notes.find { it.stringNum == strNum }
                                                    val textVal = if (found != null) {
                                                        val fVal = (found.fret + transpose).coerceAtLeast(0)
                                                        val techSym = when (found.tech) {
                                                            "h" -> "⌒h"
                                                            "p" -> "⌒p"
                                                            "s" -> "/s"
                                                            "b" -> "⤴b"
                                                            "v" -> "~"
                                                            "<>" -> "◇"
                                                            else -> ""
                                                        }
                                                        "$fVal$techSym"
                                                    } else "—"
                                                    val highlight = isCurBar && currentBeat == ev.beat.toInt()
                                                    Text(
                                                        text = textVal,
                                                        color = if (highlight) Color.White else if (found?.tech?.isNotEmpty() == true) Color(0xFFFBBF24) else Color(0xFF34D399),
                                                        fontSize = 11.sp,
                                                        fontFamily = FontFamily.Monospace,
                                                        fontWeight = FontWeight.Bold,
                                                        modifier = Modifier
                                                            .weight(1f)
                                                            .background(if (highlight) Color(0x4410B981) else Color.Transparent),
                                                        textAlign = TextAlign.Center
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                                repeat(tabCols - pair.size) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }

                "stems" -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0xFF131A26))
                            .border(1.dp, Color(0xFF1F2B3E), RoundedCornerShape(14.dp))
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "🎛️ 四轨伴奏混音台（点按静音「吉他伴奏轨」用你的真琴合奏！）",
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                        listOf(
                            "lead" to "🎵 主旋律轨 (Lead Melody)",
                            "guitar" to "🎸 吉他伴奏轨 (Acoustic Backing)",
                            "bass" to "🔊 贝斯低音轨 (Bassline)",
                            "drums" to "🥁 鼓组节拍轨 (Drums & Groove)"
                        ).forEach { (key, name) ->
                            val muted = stemMute[key] == true
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color(0xFF0B0F17))
                                    .border(1.dp, Color(0xFF263248), RoundedCornerShape(10.dp))
                                    .clickable { stemMute[key] = !muted }
                                    .padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(name, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                Text(
                                    text = if (muted) "已静音 MUTE" else "发声中 ON",
                                    color = if (muted) Color(0xFFFB7185) else Color(0xFF34D399),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }

                "game" -> {
                    val acc = if (gameTotal == 0) 100 else (gameHits * 100 / gameTotal)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0xFF131A26))
                            .border(1.dp, Color(0xFF1F2B3E), RoundedCornerShape(14.dp))
                            .padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("$gameScore", color = Color(0xFF34D399), fontSize = 22.sp, fontWeight = FontWeight.Black)
                                Text("总得分", color = Color(0xFF94A3B8), fontSize = 11.sp)
                            }
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("${gameCombo}x", color = Color(0xFF34D399), fontSize = 22.sp, fontWeight = FontWeight.Black)
                                Text("连击Combo", color = Color(0xFF94A3B8), fontSize = 11.sp)
                            }
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("$acc%", color = Color(0xFF34D399), fontSize = 22.sp, fontWeight = FontWeight.Black)
                                Text("准确率", color = Color(0xFF94A3B8), fontSize = 11.sp)
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text("第 $currentBar 小节目标和弦", color = Color(0xFF94A3B8), fontSize = 12.sp)
                            Text(
                                text = gameTimingBadge,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (gameTimingBadge == "PERFECT") Color(0xFF34D399) else Color(0xFFFBBF24),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color(0xFF1E293B))
                                    .padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                        Text(gameTargetChord, color = Color(0xFFFBBF24), fontSize = 46.sp, fontWeight = FontWeight.Black)
                        Text(gameFeedback, color = Color(0xFF34D399), fontSize = 12.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                        Text(
                            text = gameDiagTip,
                            color = Color(0xFF93C5FD),
                            fontSize = 11.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .padding(top = 6.dp)
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0xFF0B0F17))
                                .padding(8.dp)
                        )
                        Spacer(modifier = Modifier.height(14.dp))

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = if (gameMicOn) "🎙️ 真琴监听中" else "🎙️ 开启麦克风判分",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (gameMicOn) Color(0xFF042F2E) else Color.White,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (gameMicOn) Color(0xFF10B981) else Color(0xFF1C2536))
                                    .clickable {
                                        if (gameMicOn) {
                                            audioEngine.stopMicrophoneStream()
                                            gameMicOn = false
                                        } else {
                                            val hasPerm = ContextCompat.checkSelfPermission(
                                                context,
                                                Manifest.permission.RECORD_AUDIO
                                            ) == PackageManager.PERMISSION_GRANTED
                                            if (hasPerm) startGameMic()
                                            else micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                        }
                                    }
                                    .padding(horizontal = 12.dp, vertical = 9.dp)
                            )

                            Text(
                                text = "🎸 模拟正确扫弦",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF042F2E),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color(0xFF10B981))
                                    .clickable {
                                        chords.find { it.symbol == gameTargetChord }?.let {
                                            audioEngine.strumMidiNotes(it.midiNotes, 0.30)
                                        }
                                        recordJudge(true, gameTargetChord, "PERFECT", "✅ 模拟检测：各弦泛音饱满通透无闷音！")
                                    }
                                    .padding(horizontal = 12.dp, vertical = 9.dp)
                            )

                            Text(
                                text = "🏅 生成战报海报",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFFFBBF24),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color(0x29F59E0B))
                                    .border(1.dp, Color(0x73F59E0B), RoundedCornerShape(10.dp))
                                    .clickable {
                                        PosterAndHomeworkHelper.generateAndSharePracticePoster(
                                            context = context,
                                            songTitle = song.title,
                                            score = gameScore.coerceAtLeast(880),
                                            accuracy = acc,
                                            combo = gameCombo.coerceAtLeast(5),
                                            diagnosisTip = gameDiagTip,
                                            completedDays = 3
                                        )
                                    }
                                    .padding(horizontal = 12.dp, vertical = 9.dp)
                            )
                        }
                    }
                }
            }
        }

        // 底部播放控制条
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(Color(0xF50F1522))
                .border(1.dp, Color(0xFF263248))
                .padding(horizontal = spec.horizontalPadding, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (isPlaying) "⏸ 暂停伴奏" else "▶ 播放伴奏",
                color = Color(0xFF042F2E),
                fontSize = 13.sp,
                fontWeight = FontWeight.ExtraBold,
                modifier = Modifier
                    .clip(RoundedCornerShape(99.dp))
                    .background(if (isPlaying) Color(0xFFF59E0B) else Color(0xFF10B981))
                    .clickable { isPlaying = !isPlaying }
                    .padding(horizontal = 16.dp, vertical = 9.dp)
            )

            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                listOf(0.5, 0.75, 1.0, 1.25).forEach { sp ->
                    val active = speed == sp
                    Text(
                        text = "${sp}x",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (active) Color.White else Color(0xFFCBD5E1),
                        modifier = Modifier
                            .clip(RoundedCornerShape(7.dp))
                            .background(if (active) Color(0xFF3B82F6) else Color(0xFF1C2536))
                            .clickable { speed = sp }
                            .padding(horizontal = 8.dp, vertical = 6.dp)
                    )
                }
            }
        }
    }
}

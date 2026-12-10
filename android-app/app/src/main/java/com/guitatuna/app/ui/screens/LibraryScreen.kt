package com.guitatuna.app.ui.screens

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.guitatuna.app.BuildConfig
import com.guitatuna.app.R
import com.guitatuna.app.billing.EntitlementSnapshot
import com.guitatuna.app.billing.FREE_MONTHLY_PRIVATE_IMPORT_LIMIT
import com.guitatuna.app.core.GuitarAudioEngine
import com.guitatuna.app.core.OpsTelemetryClient
import com.guitatuna.app.data.CatalogBundle
import com.guitatuna.app.data.CatalogRepository
import com.guitatuna.app.data.ChordVoicing
import com.guitatuna.app.data.SongItem
import com.guitatuna.app.learner.LearnerEngine
import com.guitatuna.app.learner.LearnerState
import com.guitatuna.app.learner.PracticeLaunchConfig
import com.guitatuna.app.learner.PracticeMode
import com.guitatuna.app.ui.ResponsiveSpec

private val SONG_PINYIN_ALIASES = mapOf(
    "pd_songbie" to "songbie sb changtingwai ctw lishutong lst",
    "pd_molihua" to "molihua mlh jasmine flower",
    "pd_kangdingqingge" to "kangdingqingge kdqg sichuan",
    "pd_honghegu" to "honghegu hhg red river valley",
    "pd_house_rising_sun" to "rishengzhiwu rszw house of the rising sun",
    "pd_bella_ciao" to "bellaciao bc apyzh",
    "pd_korobeiniki_tetris" to "huolangge hlg eluosi tetris",
    "pd_canon_full" to "kanong kn canon pachelbel",
    "pd_romance_amor" to "aidedeluomanshi adlms romance de amor",
    "pd_greensleeves" to "lvxiuzi lxz greensleeves",
    "pd_scarborough_fair" to "sikabuluojishi skbljs scarborough fair",
    "pd_ode_to_joy" to "huanlesong hls ode to joy",
    "pd_fur_elise" to "zhiailisi zals fur elise",
    "pd_bourree_em" to "buliewuqu blwq bourree bach",
    "pd_tarrega_adelita" to "adelita adlt tarrega",
    "pd_amazing_grace" to "qiyindian qyd amazing grace",
    "pd_auld_lang_syne_dropd" to "youyidijiutianchang yydjtc auld lang syne",
    "uku_twinkle" to "xiaoxingxing xxx twinkle star"
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LibraryScreen(
    spec: ResponsiveSpec,
    songs: List<SongItem>,
    chords: List<ChordVoicing>,
    audioEngine: GuitarAudioEngine,
    learnerState: LearnerState,
    onCatalogSynced: (CatalogBundle) -> Unit,
    onOpenSongWithConfig: (SongItem, PracticeLaunchConfig) -> Unit,
    onOpenSongInVirtualGuitar: (SongItem) -> Unit = {},
    entitlement: EntitlementSnapshot = EntitlementSnapshot(),
    onOpenPaywall: (String) -> Unit = {},
    onPrivateImportConsumed: () -> Unit = {},
    onOpenCourseHub: () -> Unit = {}
) {
    val context = LocalContext.current
    var keyword by remember { mutableStateOf("") }
    var catFilter by remember { mutableStateOf("全部") }
    var instFilter by remember { mutableStateOf("all") }
    var noBarreOnly by remember { mutableStateOf(false) }
    val selectedChords = remember { mutableStateListOf<String>() }

    var showSyncDialog by remember { mutableStateOf(false) }
    var studioUrl by remember { mutableStateOf("http://10.0.2.2:8765") }

    var showPasteDialog by remember { mutableStateOf(false) }
    var pasteTitle by remember { mutableStateOf("") }
    var pasteArtist by remember { mutableStateOf("") }
    var pasteBody by remember { mutableStateOf("") }

    val categories = listOf(
        "全部", "经典金曲", "欧美经典", "古典指弹", "尤克里里专区", "我的导入"
    )
    val commonChords = listOf("C", "G", "Am", "Em", "Fmaj7", "D", "Dm", "Cadd9", "Em7")

    val knownChords = remember(learnerState.skills) { learnerState.knownChordSymbols() }

    val filtered = songs.mapNotNull { song ->
        if (catFilter != "全部" && song.category != catFilter) return@mapNotNull null
        if (instFilter != "all" && song.instrument != instFilter) return@mapNotNull null
        if (noBarreOnly && song.hasBarre && song.simplifiedChords.isEmpty()) return@mapNotNull null
        val kw = keyword.trim().lowercase()
        if (kw.isNotEmpty()) {
            val pinyinAlias = SONG_PINYIN_ALIASES[song.id] ?: ""
            val hay = "${song.title} ${song.artist} ${song.category} ${song.tags.joinToString(" ")} ${song.chords.joinToString(" ")} $pinyinAlias".lowercase()
            if (!hay.contains(kw)) return@mapNotNull null
        }

        val targetChords = song.simplifiedChords.ifEmpty { song.chords }
        val missing = if (selectedChords.isEmpty()) emptyList() else targetChords.filter { it !in selectedChords }
        val coverage = if (selectedChords.isEmpty() || targetChords.isEmpty()) {
            1.0
        } else {
            (targetChords.size - missing.size).toDouble() / targetChords.size
        }
        if (selectedChords.isNotEmpty() && coverage < 0.5) return@mapNotNull null
        Triple(song, missing, coverage)
    }.let { list ->
        if (selectedChords.isNotEmpty()) list.sortedByDescending { it.third } else list
    }

    if (showPasteDialog) {
        AlertDialog(
            onDismissRequest = { showPasteDialog = false },
            title = { Text(stringResource(R.string.library_paste_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        stringResource(R.string.library_paste_desc),
                        fontSize = 11.sp
                    )
                    OutlinedTextField(
                        value = pasteTitle,
                        onValueChange = { pasteTitle = it },
                        singleLine = true,
                        label = { Text(stringResource(R.string.library_paste_song_label)) },
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = pasteArtist,
                        onValueChange = { pasteArtist = it },
                        singleLine = true,
                        label = { Text(stringResource(R.string.library_paste_artist_label)) },
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = pasteBody,
                        onValueChange = { pasteBody = it },
                        minLines = 4,
                        maxLines = 7,
                        label = { Text(stringResource(R.string.library_paste_body_label)) },
                        modifier = Modifier.fillMaxWidth()
                    )
                    TextButton(onClick = {
                        pasteTitle = "送别 (自定义双行导谱示例)"
                        pasteArtist = "李叔同 / J.P. Ordway (公版)"
                        pasteBody = "Capo: 0\n选调: G  速度: 68\nEm7      Cadd9      G          D\n把你在网上找到的双行文本吉他谱粘贴进来\nEm7      Cadd9      G          D\n仅提取歌词与和弦并保存为私有草稿，不自动生成六线谱或伴奏"
                    }) {
                        Text(stringResource(R.string.library_paste_sample_btn), fontSize = 12.sp)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (pasteBody.isBlank()) {
                        Toast.makeText(context, context.getString(R.string.library_paste_empty_toast), Toast.LENGTH_SHORT).show()
                        return@TextButton
                    }
                    if (!entitlement.canImportPrivateScore()) {
                        showPasteDialog = false
                        onOpenPaywall("private_import_limit")
                        return@TextButton
                    }
                    val newSong = CatalogRepository.importPastedWebTab(
                        context = context,
                        rawText = pasteBody,
                        title = pasteTitle.ifBlank { "自定义导入热歌" },
                        artist = pasteArtist.ifBlank { "本地导入" },
                        chordCatalog = chords
                    )
                    onPrivateImportConsumed()
                    val refreshed = CatalogRepository.loadCatalog(context)
                    onCatalogSynced(refreshed)
                    showPasteDialog = false
                    pasteBody = ""
                    onOpenSongWithConfig(
                        newSong,
                        PracticeLaunchConfig(entry = "import", initialSpeed = 0.75, initialMode = PracticeMode.SLOW)
                    )
                }) {
                    Text(stringResource(R.string.library_paste_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { showPasteDialog = false }) {
                    Text(stringResource(R.string.common_cancel))
                }
            }
        )
    }

    if (BuildConfig.ENABLE_DEV_TOOLS && showSyncDialog) {
        AlertDialog(
            onDismissRequest = { showSyncDialog = false },
            title = { Text("热同步后台 Web 制谱工作台") },
            text = {
                Column {
                    Text(
                        "Android 模拟器默认填 http://10.0.2.2:8765；真机同一 Wi-Fi 请填电脑局域网 IP（如 http://192.168.1.x:8765）",
                        fontSize = 12.sp
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = studioUrl,
                        onValueChange = { studioUrl = it },
                        singleLine = true,
                        label = { Text("制谱服务地址") }
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    showSyncDialog = false
                    Thread {
                        val res = CatalogRepository.syncFromStudioUrl(context, studioUrl)
                        android.os.Handler(android.os.Looper.getMainLooper()).post {
                            res.onSuccess {
                                val merged = CatalogRepository.loadCatalog(context)
                                onCatalogSynced(merged)
                                Toast.makeText(context, "已成功热同步 ${merged.songs.size} 首曲谱！", Toast.LENGTH_SHORT).show()
                            }.onFailure { err ->
                                Toast.makeText(context, "连接失败(${err.message})，当前使用内置公版曲库", Toast.LENGTH_LONG).show()
                            }
                        }
                    }.start()
                }) {
                    Text("立即拉取")
                }
            },
            dismissButton = {
                TextButton(onClick = { showSyncDialog = false }) {
                    Text("取消")
                }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = spec.horizontalPadding, vertical = 12.dp)
    ) {
        // Phase B2: 首屏高亮私有导谱入口（不打曲库军备竞赛，只教你弹你想弹的歌）
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xFF0E1D2B))
                .border(1.dp, Color(0x6634D399), RoundedCornerShape(14.dp))
                .clickable {
                    OpsTelemetryClient.track("private_import_hero_click", mapOf("source" to "library_first_screen"))
                    showPasteDialog = true
                }
                .padding(horizontal = 14.dp, vertical = 11.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.library_hero_title),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFFECFDF5)
                )
                Text(
                    text = stringResource(R.string.library_hero_cta),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF042F2E),
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFF34D399))
                        .padding(horizontal = 9.dp, vertical = 4.dp)
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.library_hero_desc),
                fontSize = 11.sp,
                color = Color(0xFFA7F3D0)
            )
            Spacer(modifier = Modifier.height(6.dp))
            val remainingImports = entitlement.remainingFreeImports()
            Text(
                text = if (entitlement.isPro) {
                    stringResource(R.string.library_quota_pro)
                } else {
                    stringResource(R.string.library_quota_free, remainingImports, FREE_MONTHLY_PRIVATE_IMPORT_LIMIT)
                },
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (entitlement.isPro || remainingImports > 0) Color(0xFF6EE7B7) else Color(0xFFFBBF24)
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        val completedCourseDays = remember(learnerState) {
            val coursePrefs = context.getSharedPreferences("gt_course_v3", Context.MODE_PRIVATE)
            (1..7).count { d -> coursePrefs.getBoolean("day_done_$d", false) }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFF131926))
                .border(1.dp, Color(0x55F59E0B), RoundedCornerShape(12.dp))
                .clickable { onOpenCourseHub() }
                .padding(horizontal = 12.dp, vertical = 9.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "🏆 新手 7 天速通 · 已完成 $completedCourseDays/7 天",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFFFEF3C7)
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "每日 5 分钟系统突破指法与节奏",
                    fontSize = 11.sp,
                    color = Color(0xFF94A3B8)
                )
            }
            Text(
                text = "进入 >",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF0B0F17),
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xFFFBBF24))
                    .padding(horizontal = 10.dp, vertical = 5.dp)
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        // 搜索 + 粘贴导谱 + 同步栏
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            OutlinedTextField(
                value = keyword,
                onValueChange = { keyword = it },
                placeholder = { Text(stringResource(R.string.library_search_hint), fontSize = 12.sp) },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = stringResource(R.string.library_import_btn),
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF34D399),
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0x2E10B981))
                    .border(1.dp, Color(0xFF10B981), RoundedCornerShape(10.dp))
                    .clickable { showPasteDialog = true }
                    .padding(horizontal = 10.dp, vertical = 14.dp)
            )
            if (BuildConfig.ENABLE_DEV_TOOLS) {
                Text(
                    text = "🔄",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF93C5FD),
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0x2E3B82F6))
                        .border(1.dp, Color(0x733B82F6), RoundedCornerShape(10.dp))
                        .clickable { showSyncDialog = true }
                        .padding(horizontal = 10.dp, vertical = 14.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // 9大热门分类横向滑动歌单条
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            categories.forEach { cat ->
                val active = catFilter == cat
                Text(
                    text = cat,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (active) Color.White else Color(0xFF94A3B8),
                    modifier = Modifier
                        .clip(RoundedCornerShape(99.dp))
                        .background(if (active) Color(0xFF3B82F6) else Color(0xFF131A26))
                        .border(
                            1.dp,
                            if (active) Color(0xFF3B82F6) else Color(0xFF1F2B3E),
                            RoundedCornerShape(99.dp)
                        )
                        .clickable { catFilter = cat }
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("all" to "全部乐器", "guitar" to "吉他谱", "ukulele" to "尤克里里").forEach { (k, lbl) ->
                    val active = instFilter == k
                    Text(
                        text = lbl,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (active) Color(0xFF042F2E) else Color(0xFFE2E8F0),
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (active) Color(0xFF10B981) else Color(0xFF1C2536))
                            .clickable { instFilter = k }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }

            Text(
                text = "✨ 免横按友好",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (noBarreOnly) Color(0xFF042F2E) else Color(0xFFE2E8F0),
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (noBarreOnly) Color(0xFF10B981) else Color(0xFF1C2536))
                    .clickable { noBarreOnly = !noBarreOnly }
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            )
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("🎸 按「我已学会的和弦」反向筛歌", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (knownChords.isNotEmpty()) {
                        Text(
                            text = "✨ 一键代入已会(${knownChords.size})",
                            color = Color(0xFF34D399),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.clickable {
                                selectedChords.clear()
                                knownChords.filter { it in commonChords }.forEach { selectedChords.add(it) }
                            }
                        )
                    }
                    if (selectedChords.isNotEmpty()) {
                        Text(
                            text = "清空(${selectedChords.size})",
                            color = Color(0xFF38BDF8),
                            fontSize = 11.sp,
                            modifier = Modifier.clickable { selectedChords.clear() }
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                commonChords.forEach { ch ->
                    val selected = ch in selectedChords
                    Text(
                        text = ch,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (selected) Color(0xFF34D399) else Color(0xFFCBD5E1),
                        modifier = Modifier
                            .clip(RoundedCornerShape(7.dp))
                            .background(if (selected) Color(0x3610B981) else Color(0xFF0D131F))
                            .border(
                                1.dp,
                                if (selected) Color(0xFF10B981) else Color(0xFF2A364D),
                                RoundedCornerShape(7.dp)
                            )
                            .clickable {
                                if (selected) {
                                    selectedChords.remove(ch)
                                } else {
                                    selectedChords.add(ch)
                                    chords.find { it.symbol == ch }?.let { audioEngine.strumMidiNotes(it.midiNotes, 0.25) }
                                }
                            }
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = "当前歌单共 ${filtered.size} 首曲目（找不到想弹的歌？点上方「一键粘贴导谱」30 秒入库）",
            color = Color(0xFF94A3B8),
            fontSize = 11.sp
        )
        Spacer(modifier = Modifier.height(8.dp))

        if (filtered.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF131A26))
                    .border(1.dp, Color(0xFF2B394F), RoundedCornerShape(14.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val queryLabel = keyword.trim().ifBlank { "当前筛选条件" }
                Text(
                    text = "没有找到「$queryLabel」的内置公版曲目",
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "我们不堆盗版流行曲库；你可以从网上复制任意双行歌词和弦谱，立即生成带 Lv.1–Lv.4 与伴奏的私有练琴谱（仅存本机）。",
                    color = Color(0xFF94A3B8),
                    fontSize = 11.sp
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "📋 立即粘贴《${keyword.trim().ifBlank { "我想弹的歌" }}》导谱",
                        color = Color(0xFF042F2E),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(9.dp))
                            .background(Color(0xFF34D399))
                            .clickable {
                                if (keyword.isNotBlank()) pasteTitle = keyword.trim()
                                showPasteDialog = true
                            }
                            .padding(horizontal = 12.dp, vertical = 7.dp)
                    )
                    Text(
                        text = "重置筛选",
                        color = Color(0xFFCBD5E1),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(9.dp))
                            .background(Color(0xFF1E293B))
                            .clickable {
                                keyword = ""
                                catFilter = "全部"
                                instFilter = "all"
                                selectedChords.clear()
                            }
                            .padding(horizontal = 12.dp, vertical = 7.dp)
                    )
                }
            }
        }

        filtered.chunked(spec.songGridColumns).forEach { rowItems ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Top
            ) {
                rowItems.forEach { (song, missing, _) ->
                    val adapted = remember(song.id, knownChords) {
                        LearnerEngine.findBestArrangement(song, knownChords, allowCapoSearch = true)
                    }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0xFF131A26))
                            .border(1.dp, Color(0xFF1F2B3E), RoundedCornerShape(14.dp))
                            .clickable {
                                onOpenSongWithConfig(
                                    song,
                                    PracticeLaunchConfig(
                                        entry = "library",
                                        initialSpeed = 0.75,
                                        initialTranspose = adapted.transposeSemitones,
                                        initialSimplify = adapted.simplifyBarre,
                                        initialMode = PracticeMode.SLOW
                                    )
                                )
                            }
                            .padding(14.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(song.title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                                Text("${song.artist} · ${song.category}", color = Color(0xFF94A3B8), fontSize = 11.sp, modifier = Modifier.padding(top = 2.dp))
                            }
                            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                if (song.isPrivateImport) {
                                    Text(
                                        text = "🔒 私有草稿",
                                        color = Color(0xFF93C5FD),
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(99.dp))
                                            .background(Color(0x283B82F6))
                                            .padding(horizontal = 7.dp, vertical = 2.dp)
                                    )
                                }
                                if (com.guitatuna.app.core.ScoreTrustPolicy.needsReview(song)) {
                                    Text(
                                        text = "⚠️ NEEDS_REVIEW",
                                        color = Color(0xFFFBBF24),
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(99.dp))
                                            .background(Color(0x24F59E0B))
                                            .padding(horizontal = 7.dp, vertical = 2.dp)
                                    )
                                }
                                if (!com.guitatuna.app.core.ScoreTrustPolicy.hasPlayableSourceTab(song)) {
                                    Text(
                                        text = "📄 NO_SOURCE_TAB",
                                        color = Color(0xFFCBD5E1),
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(99.dp))
                                            .background(Color(0xFF1E293B))
                                            .padding(horizontal = 7.dp, vertical = 2.dp)
                                    )
                                }
                                if (song.qualityTier == "L3") {
                                    Text(
                                        text = "★ L3 逐音精修",
                                        color = Color(0xFFFBBF24),
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(99.dp))
                                            .background(Color(0x2BF59E0B))
                                            .padding(horizontal = 7.dp, vertical = 2.dp)
                                    )
                                }
                                Text(
                                    text = song.difficultyLabel,
                                    color = Color(0xFF34D399),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(99.dp))
                                        .background(Color(0x2810B981))
                                        .padding(horizontal = 7.dp, vertical = 3.dp)
                                )
                            }
                        }

                        Text(
                            text = song.summary,
                            color = Color(0xFFCBD5E1),
                            fontSize = 12.sp,
                            modifier = Modifier.padding(vertical = 7.dp)
                        )

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "${if (song.instrument == "ukulele") "尤克里里" else "吉他"} · ${song.arrangedKey}调",
                                color = Color(0xFF93C5FD),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color(0x283B82F6))
                                    .padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                            if (song.capo > 0) {
                                Text(
                                    text = "Capo ${song.capo}品",
                                    color = Color(0xFFFBBF24),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(Color(0x28F59E0B))
                                        .padding(horizontal = 7.dp, vertical = 2.dp)
                                )
                            }
                            Text("${song.bpm} BPM · ${song.timeSignature}", color = Color(0xFF94A3B8), fontSize = 11.sp)
                        }

                        Spacer(modifier = Modifier.height(8.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text("和弦:", color = Color(0xFF94A3B8), fontSize = 11.sp)
                            song.chords.forEach { ch ->
                                Text(
                                    text = ch,
                                    color = Color(0xFF34D399),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(5.dp))
                                        .background(Color(0xFF1C2536))
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "🎙️ 真琴跟弹",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF34D399),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color(0x2210B981))
                                    .padding(horizontal = 9.dp, vertical = 5.dp)
                            )
                            Text(
                                text = "🎸 全屏虚拟连弹 →",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFFFDE68A),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color(0x28F59E0B))
                                    .border(1.dp, Color(0x66F59E0B), RoundedCornerShape(8.dp))
                                    .clickable { onOpenSongInVirtualGuitar(song) }
                                    .padding(horizontal = 9.dp, vertical = 5.dp)
                            )
                        }

                        if (adapted.adaptationReason != null) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "✨ ${adapted.adaptationReason}",
                                color = Color(0xFF38BDF8),
                                fontSize = 10.sp
                            )
                        }
                        if (selectedChords.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(8.dp))
                            val ready = missing.isEmpty()
                            Text(
                                text = if (ready) "✅ 用已会和弦可直接弹唱！" else "💡 仅差 [${missing.joinToString(", ")}]",
                                color = if (ready) Color(0xFF34D399) else Color(0xFFFBBF24),
                                fontSize = 11.sp,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(7.dp))
                                    .background(if (ready) Color(0x1F10B981) else Color(0x1FF59E0B))
                                    .padding(horizontal = 8.dp, vertical = 5.dp)
                            )
                        }
                    }
                }
                repeat(spec.songGridColumns - rowItems.size) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

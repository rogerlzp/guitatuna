package com.guitatuna.app.ui.screens

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.guitatuna.app.R
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.guitatuna.app.core.GuitarAudioEngine
import com.guitatuna.app.core.DaishuOfflineBackupManager
import com.guitatuna.app.core.OnDeviceTabFileImporter
import com.guitatuna.app.core.OpsTelemetryClient
import com.guitatuna.app.data.CatalogBundle
import com.guitatuna.app.data.CatalogLocalization
import com.guitatuna.app.data.CatalogRepository
import com.guitatuna.app.data.ChordVoicing
import com.guitatuna.app.data.SongItem
import com.guitatuna.app.learner.LearnerEngine
import com.guitatuna.app.learner.LearnerState
import com.guitatuna.app.learner.PracticeLaunchConfig
import com.guitatuna.app.learner.PracticeMode
import com.guitatuna.app.ui.DaishuLuthierPalette
import com.guitatuna.app.ui.ResponsiveSpec
import com.guitatuna.app.ui.components.MenuDivider
import com.guitatuna.app.ui.components.MenuSectionGroup
import com.guitatuna.app.ui.components.SubPageTopBar

private val SONG_PINYIN_ALIASES = mapOf(
    "pd_songbie" to "songbie sb changtingwai ctw lishutong lst",
    "pd_molihua" to "molihua mlh jasmine flower",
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
    onOpenCourseHub: () -> Unit = {}
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var keyword by remember { mutableStateOf("") }
    var catFilter by remember { mutableStateOf("全部") }
    var instFilter by remember(learnerState.profile.instrument) {
        mutableStateOf(com.guitatuna.app.core.UsabilityPolicy.defaultLibraryFilterForInstrument(learnerState.profile.instrument))
    }
    var noBarreOnly by remember { mutableStateOf(false) }

    var showPasteDialog by remember { mutableStateOf(false) }
    var pasteTitle by remember { mutableStateOf("") }
    var pasteArtist by remember { mutableStateOf("") }
    var pasteBody by remember { mutableStateOf("") }

    val tabFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        coroutineScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val fileName = runCatching {
                        context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                            if (c.moveToFirst()) c.getString(0) else null
                        }
                    }.getOrNull() ?: (uri.lastPathSegment?.substringAfterLast('/') ?: "score.musicxml")
                    val bytes = context.contentResolver.openInputStream(uri)?.use {
                        DaishuOfflineBackupManager.readBoundedBytes(it, OnDeviceTabFileImporter.MAX_INPUT_BYTES, "TAB_FILE_TOO_LARGE")
                    } ?: throw IllegalArgumentException("Empty file stream")
                    val imported = OnDeviceTabFileImporter.importFromBytes(bytes, fileName, chords)
                    CatalogRepository.saveImportedSong(context, imported)
                    imported to CatalogRepository.loadCatalog(context)
                }
            }
            result.onSuccess { (importedSong, refreshedCatalog) ->
                onCatalogSynced(refreshedCatalog)
                showPasteDialog = false
                Toast.makeText(
                    context,
                    context.getString(R.string.library_import_file_ok_fmt, importedSong.title, importedSong.reviewState),
                    Toast.LENGTH_SHORT
                ).show()
                onOpenSongWithConfig(
                    importedSong,
                    PracticeLaunchConfig(entry = "import_file", initialSpeed = 0.75, initialMode = PracticeMode.SLOW)
                )
            }.onFailure { err ->
                Toast.makeText(
                    context,
                    context.getString(R.string.library_import_file_failed_fmt, err.message ?: "invalid format"),
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    val categories = listOf(
        "全部" to R.string.library_cat_all,
        "和弦转换练习" to R.string.library_cat_chords,
        "古典指弹" to R.string.library_cat_fingerstyle,
        "经典金曲" to R.string.library_cat_classics,
        "欧美经典" to R.string.library_cat_western,
        "尤克里里专区" to R.string.library_cat_ukulele,
        "我的导入" to R.string.library_cat_imports
    )
    val featuredSongs = remember(songs, instFilter) {
        val preferred = listOf("pd_canon_full", "pd_songbie", "pd_exp_three_chord_campfire")
            .mapNotNull { id -> songs.firstOrNull { it.id == id } }
        if (instFilter == "all" || instFilter == "guitar") {
            preferred
        } else {
            songs.filter { it.instrument == instFilter }.take(3).ifEmpty { preferred }
        }
    }

    val filtered = remember(songs, catFilter, instFilter, noBarreOnly, keyword) {
        songs.filter { song ->
            if (catFilter != "全部" && song.category != catFilter) return@filter false
            if (instFilter != "all" && song.instrument != instFilter) return@filter false
            if (noBarreOnly && song.hasBarre && song.simplifiedChords.isEmpty()) return@filter false
            val kw = keyword.trim().lowercase()
            if (kw.isNotEmpty()) {
                val pinyinAlias = SONG_PINYIN_ALIASES[song.id] ?: ""
                val enTitle = CatalogLocalization.songTitle(song, true)
                val enArtist = CatalogLocalization.songArtist(song, true)
                val enCat = CatalogLocalization.songCategory(song, true)
                val hay = "${song.title} $enTitle ${song.artist} $enArtist ${song.category} $enCat ${song.tags.joinToString(" ")} ${song.chords.joinToString(" ")} $pinyinAlias".lowercase()
                if (!hay.contains(kw)) return@filter false
            }
            true
        }
    }

    if (showPasteDialog) {
        Dialog(
            onDismissRequest = { showPasteDialog = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(DaishuLuthierPalette.EbonyBg)
            ) {
                SubPageTopBar(
                    title = stringResource(R.string.library_paste_title),
                    onBack = { showPasteDialog = false }
                )
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = spec.horizontalPadding, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = stringResource(R.string.library_import_file_btn),
                        color = Color(0xFF042F2E),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.ExtraBold,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFF38BDF8))
                            .clickable { tabFileLauncher.launch(arrayOf("*/*")) }
                            .padding(vertical = 11.dp)
                    )
                    Text(
                        text = stringResource(R.string.library_paste_desc),
                        color = Color(0xFF94A3B8),
                        fontSize = 12.sp,
                        lineHeight = 18.sp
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
                        minLines = 7,
                        maxLines = 14,
                        label = { Text(stringResource(R.string.library_paste_body_label)) },
                        modifier = Modifier.fillMaxWidth()
                    )
                    TextButton(onClick = {
                        pasteTitle = context.getString(R.string.library_paste_sample_title)
                        pasteArtist = context.getString(R.string.library_paste_sample_artist)
                        pasteBody = context.getString(R.string.library_paste_sample_body)
                    }) {
                        Text(stringResource(R.string.library_paste_sample_btn), fontSize = 12.sp)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        TextButton(
                            onClick = { showPasteDialog = false },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(stringResource(R.string.common_cancel), color = Color(0xFF94A3B8))
                        }
                        Text(
                            text = stringResource(R.string.library_paste_confirm),
                            color = Color(0xFF042F2E),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier
                                .weight(1.5f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0xFF10B981))
                                .clickable {
                                    if (pasteBody.isBlank()) {
                                        Toast.makeText(context, context.getString(R.string.library_paste_empty_toast), Toast.LENGTH_SHORT).show()
                                        return@clickable
                                    }
                                    val newSong = CatalogRepository.importPastedWebTab(
                                        context = context,
                                        rawText = pasteBody,
                                        title = pasteTitle.ifBlank { context.getString(R.string.library_paste_default_title) },
                                        artist = pasteArtist.ifBlank { context.getString(R.string.library_paste_default_artist) },
                                        chordCatalog = chords
                                    )
                                    val refreshed = CatalogRepository.loadCatalog(context)
                                    onCatalogSynced(refreshed)
                                    showPasteDialog = false
                                    pasteBody = ""
                                    onOpenSongWithConfig(
                                        newSong,
                                        PracticeLaunchConfig(entry = "import", initialSpeed = 0.75, initialMode = PracticeMode.SLOW)
                                    )
                                }
                                .padding(vertical = 12.dp),
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                    }
                }
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = spec.horizontalPadding, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        item(key = "library_search_filters") {
            Column(
                modifier = Modifier
                    .widthIn(max = 720.dp)
                    .fillMaxWidth()
            ) {
                // 搜索 + 导入按钮（直入主题，无课程/收费配额横幅）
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
                }

                Spacer(modifier = Modifier.height(10.dp))

                // 分类横向滑动条
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    categories.forEach { (catKey, catLabelRes) ->
                        val active = catFilter == catKey
                        Text(
                            text = stringResource(catLabelRes),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (active) DaishuLuthierPalette.EbonyInk else DaishuLuthierPalette.NickelMuted,
                            modifier = Modifier
                                .clip(RoundedCornerShape(99.dp))
                                .background(if (active) DaishuLuthierPalette.MapleHoney else DaishuLuthierPalette.EbonyCard)
                                .border(
                                    1.dp,
                                    if (active) DaishuLuthierPalette.MapleHoney else DaishuLuthierPalette.MapleSeamSubtle,
                                    RoundedCornerShape(99.dp)
                                )
                                .clickable { catFilter = catKey }
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    listOf(
                        "all" to R.string.library_inst_all,
                        "guitar" to R.string.library_inst_guitar,
                        "ukulele" to R.string.library_inst_ukulele,
                        "bass" to R.string.inst_bass
                    ).forEach { (k, lblRes) ->
                        val active = instFilter == k
                        Text(
                            text = stringResource(lblRes),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (active) DaishuLuthierPalette.EbonyInk else DaishuLuthierPalette.NickelSilver,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (active) DaishuLuthierPalette.PineBright else DaishuLuthierPalette.EbonyElevated)
                                .clickable { instFilter = k }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }

                    Text(
                        text = stringResource(R.string.library_no_barre),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (noBarreOnly) DaishuLuthierPalette.EbonyInk else DaishuLuthierPalette.NickelSilver,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (noBarreOnly) DaishuLuthierPalette.MapleHoney else DaishuLuthierPalette.EbonyElevated)
                            .clickable { noBarreOnly = !noBarreOnly }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }

                if (catFilter == "全部" && keyword.isBlank() && !noBarreOnly && featuredSongs.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(14.dp))
                    Text(
                        text = "⭐ ${stringResource(R.string.library_featured_heading)}",
                        color = Color(0xFF34D399),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp)
                    )
                    MenuSectionGroup {
                        featuredSongs.forEachIndexed { idx, song ->
                            if (idx > 0) MenuDivider(startIndent = 16.dp)
                            LibrarySongListRow(
                                song = song,
                                onOpenVirtual = { onOpenSongInVirtualGuitar(song) },
                                onClick = {
                                    onOpenSongWithConfig(
                                        song,
                                        com.guitatuna.app.core.UsabilityPolicy.libraryQuickLaunchConfig(
                                            canFollow = song.chords.isNotEmpty()
                                        )
                                    )
                                }
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))
            }
        }

        if (filtered.isEmpty()) {
            item(key = "library_empty_state") {
                Column(
                    modifier = Modifier
                        .widthIn(max = 720.dp)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(DaishuLuthierPalette.EbonyCard)
                        .border(1.dp, Color(0xFF2B394F), RoundedCornerShape(14.dp))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val queryLabel = keyword.trim().ifBlank { stringResource(R.string.library_empty_default_query) }
                    Text(
                        text = stringResource(R.string.library_empty_title_fmt, queryLabel),
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = stringResource(R.string.library_empty_desc),
                        color = Color(0xFF94A3B8),
                        fontSize = 11.sp
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val emptySongLabel = keyword.trim().ifBlank { stringResource(R.string.library_empty_default_song) }
                        Text(
                            text = stringResource(R.string.library_empty_paste_cta_fmt, emptySongLabel),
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
                            text = stringResource(R.string.library_reset_filter),
                            color = Color(0xFFCBD5E1),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(9.dp))
                                .background(DaishuLuthierPalette.EbonyElevated)
                                .clickable {
                                    keyword = ""
                                    catFilter = "全部"
                                    instFilter = "all"
                                    noBarreOnly = false
                                }
                                .padding(horizontal = 12.dp, vertical = 7.dp)
                        )
                    }
                }
            }
        } else {
            item(key = "library_all_header") {
                Row(
                    modifier = Modifier
                        .widthIn(max = 720.dp)
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.library_all_songs_heading),
                        color = DaishuLuthierPalette.NickelSilver,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = stringResource(R.string.library_filter_count_fmt, filtered.size),
                        color = DaishuLuthierPalette.NickelMuted,
                        fontSize = 12.sp
                    )
                }
            }
            itemsIndexed(filtered, key = { _, song -> song.id }) { idx, song ->
                val shape = when {
                    filtered.size == 1 -> RoundedCornerShape(14.dp)
                    idx == 0 -> RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp)
                    idx == filtered.lastIndex -> RoundedCornerShape(bottomStart = 14.dp, bottomEnd = 14.dp)
                    else -> RoundedCornerShape(0.dp)
                }
                Column(
                    modifier = Modifier
                        .widthIn(max = 720.dp)
                        .fillMaxWidth()
                        .clip(shape)
                        .background(DaishuLuthierPalette.EbonyCard)
                ) {
                    if (idx > 0) MenuDivider(startIndent = 16.dp)
                    LibrarySongListRow(
                        song = song,
                        onOpenVirtual = { onOpenSongInVirtualGuitar(song) },
                        onClick = {
                            onOpenSongWithConfig(
                                song,
                                com.guitatuna.app.core.UsabilityPolicy.libraryQuickLaunchConfig(
                                    canFollow = song.chords.isNotEmpty()
                                )
                            )
                        }
                    )
                }
            }
            item(key = "library_footer_spacer") {
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun LibrarySongListRow(
    song: SongItem,
    onOpenVirtual: () -> Unit = {},
    onClick: () -> Unit
) {
    val context = LocalContext.current
    val preferEn = context.resources.configuration.locales[0].language != "zh"
    val barreLabel = stringResource(
        if (song.hasBarre && song.simplifiedChords.isEmpty()) R.string.library_has_barre
        else R.string.library_no_barre
    )
    val diffDisplay = CatalogLocalization.songDifficulty(song, preferEn)
    val metaParts = buildList {
        if (diffDisplay.isNotBlank()) add(diffDisplay)
        add(barreLabel)
        if (song.capo > 0) add(stringResource(R.string.tuner_capo_fret, song.capo))
    }.joinToString(" · ")

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = CatalogLocalization.songTitle(song, preferEn),
                    color = Color(0xFFF8FAFC),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (song.isPrivateImport) {
                    Text(
                        text = stringResource(R.string.library_badge_private_draft),
                        color = Color(0xFF93C5FD),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        modifier = Modifier
                            .clip(RoundedCornerShape(99.dp))
                            .background(Color(0x283B82F6))
                            .padding(horizontal = 6.dp, vertical = 1.dp)
                    )
                } else if (com.guitatuna.app.core.ScoreTrustPolicy.needsReview(song)) {
                    Text(
                        text = stringResource(R.string.library_badge_needs_review),
                        color = Color(0xFFFBBF24),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        modifier = Modifier
                            .clip(RoundedCornerShape(99.dp))
                            .background(Color(0x24F59E0B))
                            .padding(horizontal = 6.dp, vertical = 1.dp)
                    )
                }
            }
            Text(
                text = metaParts,
                color = Color(0xFF94A3B8),
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = "📱",
            fontSize = 14.sp,
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(Color(0x1E38BDF8))
                .border(1.dp, Color(0x4438BDF8), RoundedCornerShape(8.dp))
                .clickable { onOpenVirtual() }
                .padding(horizontal = 8.dp, vertical = 5.dp)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = song.difficultyLabel,
            color = DaishuLuthierPalette.PineBright,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(DaishuLuthierPalette.PineTint)
                .padding(horizontal = 7.dp, vertical = 3.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = "›",
            color = DaishuLuthierPalette.NickelMuted,
            fontSize = 18.sp
        )
    }
}

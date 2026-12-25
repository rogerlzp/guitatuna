package com.daishu.makamtuner.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.daishu.makamtuner.R
import com.daishu.makamtuner.billing.MakamEntitlementSnapshot
import com.daishu.makamtuner.core.AiBottleneckType
import com.daishu.makamtuner.core.AiCoachDiagnosis
import com.daishu.makamtuner.core.HitGrade
import com.daishu.makamtuner.core.MakamAdaptiveArranger
import com.daishu.makamtuner.core.MakamAudioIo
import com.daishu.makamtuner.core.MakamDifficulty
import com.daishu.makamtuner.core.MakamMasteryStore
import com.daishu.makamtuner.core.MakamNoteEvent
import com.daishu.makamtuner.core.MakamPracticeEvaluator
import com.daishu.makamtuner.core.MakamRank
import com.daishu.makamtuner.core.MakamSharePoster
import com.daishu.makamtuner.core.MakamSongCatalog
import com.daishu.makamtuner.core.MakamTheoryCatalog
import com.daishu.makamtuner.core.MicrotonalPitchEngine
import com.daishu.makamtuner.core.MicrotonalTarget
import com.daishu.makamtuner.core.NoteAttempt
import com.daishu.makamtuner.core.PracticeMode
import com.daishu.makamtuner.core.TezeneDir
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.pow

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MakamPlayScreen(
    audioIo: MakamAudioIo,
    entitlement: MakamEntitlementSnapshot,
    onOpenPaywall: (String) -> Unit
) {
    val context = LocalContext.current
    val lang = remember { Locale.getDefault().language.lowercase(Locale.US) }
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val dspEngine = remember { MicrotonalPitchEngine(22050, 2048, 512) }

    var mastery by remember { mutableStateOf(MakamMasteryStore.load(context)) }
    var activeSongId by remember { mutableStateOf<String?>(null) }

    // Play Stage States
    var difficulty by remember { mutableStateOf(MakamDifficulty.CIRAK) }
    var practiceMode by remember { mutableStateOf(PracticeMode.WAIT_FOR_NOTE) }
    var useMicInput by remember { mutableStateOf(false) } // Default Touch Fretboard so phone-only users play immediately!
    var speedPct by remember { mutableIntStateOf(100) }
    var isPlayingSession by remember { mutableStateOf(false) }
    var isDemoPlaying by remember { mutableStateOf(false) }

    var drillRange by remember { mutableStateOf<IntRange?>(null) }
    var currentStepIdx by remember { mutableIntStateOf(0) }
    var combo by remember { mutableIntStateOf(0) }
    var maxCombo by remember { mutableIntStateOf(0) }
    var lastHitBanner by remember { mutableStateOf("") }
    var lastHitIsSuccess by remember { mutableStateOf(true) }
    var lastMicAdvanceMs by remember { mutableLongStateOf(0L) }
    var diagnosis by remember { mutableStateOf<AiCoachDiagnosis?>(null) }
    val attempts = remember { mutableStateListOf<NoteAttempt>() }

    val selectedSong = MakamSongCatalog.SONGS.firstOrNull { it.id == activeSongId }
    val arrangedFullNotes = remember(selectedSong, difficulty) {
        if (selectedSong == null) emptyList() else MakamAdaptiveArranger.arrange(selectedSong, difficulty)
    }
    val playNotes = remember(arrangedFullNotes, drillRange) {
        val dr = drillRange
        if (dr != null && dr.first >= 0 && dr.last < arrangedFullNotes.size) {
            arrangedFullNotes.subList(dr.first, dr.last + 1).mapIndexed { i, n -> n.copy(index = i) }
        } else {
            arrangedFullNotes
        }
    }

    val latestPlayNotes by rememberUpdatedState(playNotes)
    val latestStepIdx by rememberUpdatedState(currentStepIdx)
    val latestDifficulty by rememberUpdatedState(difficulty)
    val latestIsPlaying by rememberUpdatedState(isPlayingSession)
    val latestUseMic by rememberUpdatedState(useMicInput)

    fun finishSession() {
        isPlayingSession = false
        audioIo.stopMicCapture()
        audioIo.stopMelodyDemo()
        isDemoPlaying = false
        val song = selectedSong ?: return
        val diag = MakamPracticeEvaluator.diagnoseSession(
            attempts = attempts.toList(),
            maxCombo = maxCombo,
            isWeeklyChallenge = song.isWeeklyChallenge
        )
        diagnosis = diag
        mastery = MakamMasteryStore.recordSession(context, song.id, diag)
    }

    fun recordHit(expected: MakamNoteEvent, detectedHz: Double, grade: HitGrade, centsErr: Double) {
        val effectiveGrade = if (grade == HitGrade.OFF_PITCH && practiceMode == PracticeMode.WAIT_FOR_NOTE) {
            HitGrade.OFF_PITCH
        } else {
            grade
        }
        if (effectiveGrade == HitGrade.PERFECT || effectiveGrade == HitGrade.GOOD) {
            combo += 1
            if (combo > maxCombo) maxCombo = combo
            lastHitIsSuccess = true
            lastHitBanner = if (effectiveGrade == HitGrade.PERFECT) {
                context.getString(R.string.play_hit_perfect, expected.labelTr)
            } else {
                context.getString(R.string.play_hit_good, expected.labelTr)
            }
            attempts.add(
                NoteAttempt(
                    noteIndex = expected.index,
                    labelTr = expected.labelTr,
                    targetHz = expected.targetHz,
                    detectedHz = detectedHz,
                    centsError = centsErr,
                    isMicrotonalKoma = expected.isMicrotonalKoma,
                    grade = effectiveGrade
                )
            )
            if (currentStepIdx + 1 >= latestPlayNotes.size) {
                finishSession()
            } else {
                currentStepIdx += 1
            }
        } else {
            combo = 0
            lastHitIsSuccess = false
            val sign = if (centsErr >= 0) "+" else ""
            lastHitBanner = context.getString(R.string.play_hit_retry, expected.labelTr, "$sign${centsErr.toInt()}")
            if (practiceMode == PracticeMode.LIVE_TEMPO) {
                attempts.add(
                    NoteAttempt(
                        noteIndex = expected.index,
                        labelTr = expected.labelTr,
                        targetHz = expected.targetHz,
                        detectedHz = detectedHz,
                        centsError = centsErr,
                        isMicrotonalKoma = expected.isMicrotonalKoma,
                        grade = HitGrade.OFF_PITCH
                    )
                )
            }
        }
    }

    fun startMicPractice() {
        selectedSong ?: return
        dspEngine.reset()
        val targets = latestPlayNotes.map { n ->
            MicrotonalTarget(n.index + 1, n.labelTr, n.solfege, n.targetHz, toleranceCents = 18.0)
        }
        val ok = audioIo.startMicCapture(22050) { buf, len ->
            if (!latestIsPlaying || !latestUseMic) return@startMicCapture
            val res = dspEngine.pushPcm16(buf, len, targets, null) ?: return@startMicCapture
            if (res.silent || res.detectedHz <= 20.0) return@startMicCapture
            val now = System.currentTimeMillis()
            if (now - lastMicAdvanceMs < 260L) return@startMicCapture

            val expected = latestPlayNotes.getOrNull(latestStepIdx) ?: return@startMicCapture
            val (grade, centsErr) = MakamPracticeEvaluator.evaluatePitchHit(res.detectedHz, expected, latestDifficulty)
            if (grade == HitGrade.PERFECT || grade == HitGrade.GOOD || now - lastMicAdvanceMs > 900L) {
                if (grade == HitGrade.PERFECT || grade == HitGrade.GOOD) {
                    lastMicAdvanceMs = now
                }
                mainHandler.post {
                    if (latestIsPlaying && latestStepIdx == expected.index) {
                        recordHit(expected, res.detectedHz, grade, centsErr)
                    }
                }
            }
        }
        if (!ok) {
            useMicInput = false
        }
    }

    val micPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted && useMicInput && isPlayingSession) {
            startMicPractice()
        } else {
            useMicInput = false
        }
    }

    fun launchSession(customDrill: IntRange? = null, customSpeed: Int = speedPct) {
        audioIo.stopMelodyDemo()
        isDemoPlaying = false
        drillRange = customDrill
        speedPct = customSpeed
        attempts.clear()
        combo = 0
        maxCombo = 0
        currentStepIdx = 0
        diagnosis = null
        lastHitBanner = ""
        isPlayingSession = true
        if (useMicInput) {
            val hasPerm = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
            if (hasPerm) startMicPractice() else micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    // Live Tempo Auto-Advance Timer (when in LIVE_TEMPO mode)
    LaunchedEffect(isPlayingSession, practiceMode, currentStepIdx, speedPct, selectedSong?.id) {
        if (!isPlayingSession || practiceMode != PracticeMode.LIVE_TEMPO) return@LaunchedEffect
        val song = selectedSong ?: return@LaunchedEffect
        val expected = playNotes.getOrNull(currentStepIdx) ?: return@LaunchedEffect
        val effectiveBpm = (song.defaultBpm * (speedPct / 100.0)).coerceIn(36.0, 190.0)
        val waitMs = ((expected.durationBeats * 60_000.0) / effectiveBpm).toLong().coerceIn(300L, 3000L)
        delay(waitMs)
        if (isPlayingSession && currentStepIdx == expected.index) {
            combo = 0
            attempts.add(
                NoteAttempt(
                    noteIndex = expected.index,
                    labelTr = expected.labelTr,
                    targetHz = expected.targetHz,
                    detectedHz = 0.0,
                    centsError = 0.0,
                    isMicrotonalKoma = expected.isMicrotonalKoma,
                    grade = HitGrade.MISSED
                )
            )
            if (currentStepIdx + 1 >= playNotes.size) {
                finishSession()
            } else {
                currentStepIdx += 1
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            mainHandler.removeCallbacksAndMessages(null)
            audioIo.stopMicCapture()
            audioIo.stopMelodyDemo()
        }
    }

    if (selectedSong == null) {
        // =================== VIEW 1: LIBRARY & ARENA HUB ===================
        val rank = MakamRank.forXp(mastery.totalXp)
        val nextRank = MakamRank.nextRank(rank)
        val progressFraction = if (nextRank == null) {
            1f
        } else {
            ((mastery.totalXp - rank.minXp).toFloat() / (nextRank.minXp - rank.minXp).coerceAtLeast(1)).coerceIn(0f, 1f)
        }
        val activeLeague = MakamMasteryStore.LEAGUES.firstOrNull { it.id == mastery.selectedLeagueId }
            ?: MakamMasteryStore.LEAGUES.first()

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. Cultural Rank & XP Card
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF2A1910))
                    .border(1.dp, Color(0xFF523522), RoundedCornerShape(14.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${rank.badge} ${rank.localizedTitle(lang)}",
                        color = Color(0xFFE7CA82),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = stringResource(R.string.play_xp_streak_fmt, mastery.totalXp, mastery.streakDays),
                        color = Color(0xFF4CC39A),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                LinearProgressIndicator(
                    progress = { progressFraction },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(7.dp)
                        .clip(RoundedCornerShape(99.dp)),
                    color = Color(0xFFC9A24D),
                    trackColor = Color(0xFF1A100A)
                )
                Text(
                    text = if (nextRank != null) {
                        stringResource(R.string.play_next_rank_fmt, nextRank.minXp - mastery.totalXp, nextRank.localizedTitle(lang))
                    } else {
                        stringResource(R.string.play_max_rank)
                    },
                    color = Color(0xFFB9A280),
                    fontSize = 10.sp
                )

                // City / Diaspora League Picker (TR + DE + Global)
                Text(
                    text = stringResource(R.string.play_league_heading),
                    color = Color(0xFFD7C39E),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    MakamMasteryStore.LEAGUES.forEach { league ->
                        val sel = league.id == mastery.selectedLeagueId
                        Text(
                            text = "${league.flag} ${league.displayName}",
                            fontSize = 11.sp,
                            fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                            color = if (sel) Color(0xFF1D1108) else Color(0xFFE8D8B8),
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (sel) Color(0xFFC9A24D) else Color(0xFF1A100A))
                                .border(1.dp, if (sel) Color(0xFFC9A24D) else Color(0xFF523522), RoundedCornerShape(8.dp))
                                .semantics { role = Role.Button }
                                .clickable { mastery = MakamMasteryStore.selectLeague(context, league.id) }
                                .padding(horizontal = 9.dp, vertical = 5.dp)
                        )
                    }
                }
            }

            // 2. Weekly City Arena Spotlight Card
            val weeklySong = MakamSongCatalog.SONGS.firstOrNull { it.isWeeklyChallenge } ?: MakamSongCatalog.SONGS.first()
            val userBestWeekly = mastery.songBestScores[weeklySong.id] ?: 0
            val leaderboard = MakamMasteryStore.buildArenaLeaderboard(
                leagueId = activeLeague.id,
                userScore = userBestWeekly,
                userName = stringResource(R.string.play_arena_you)
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF2D1B11))
                    .border(1.dp, Color(0x66F59E0B), RoundedCornerShape(14.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.play_arena_title, activeLeague.displayName),
                            color = Color(0xFFE7CA82),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = weeklySong.localizedTitle(lang),
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Text(
                        text = stringResource(R.string.play_arena_cta),
                        color = Color(0xFF1D1108),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFFC9A24D))
                            .semantics { role = Role.Button }
                            .clickable {
                                activeSongId = weeklySong.id
                                launchSession(null, 100)
                            }
                            .padding(horizontal = 10.dp, vertical = 7.dp)
                    )
                }
                leaderboard.forEach { entry ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(7.dp))
                            .background(if (entry.isCurrentUser) Color(0x28C9A24D) else Color(0xFF1A100A))
                            .padding(horizontal = 9.dp, vertical = 5.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "#${entry.rank}  ${entry.playerName} (${entry.cityTag})",
                            color = if (entry.isCurrentUser) Color(0xFF4CC39A) else Color(0xFFD7C39E),
                            fontSize = 11.sp,
                            fontWeight = if (entry.isCurrentUser) FontWeight.Bold else FontWeight.Normal
                        )
                        Text(
                            text = "${entry.score} pts",
                            color = if (entry.isCurrentUser) Color(0xFF4CC39A) else Color(0xFFE7CA82),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // 3. Public-Domain Song Catalog
            Text(
                text = stringResource(R.string.play_catalog_heading),
                color = Color.White,
                fontSize = 15.sp,
                fontWeight = FontWeight.ExtraBold
            )
            Text(
                text = stringResource(R.string.play_catalog_pd_note),
                color = Color(0xFFB9A280),
                fontSize = 11.sp
            )

            MakamSongCatalog.SONGS.forEach { song ->
                val unlocked = entitlement.canUseSong(song)
                val bestScore = mastery.songBestScores[song.id] ?: 0
                val bestStars = mastery.songBestStars[song.id] ?: 0
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF2A1910))
                        .border(
                            1.dp,
                            if (unlocked) Color(0xFF523522) else Color(0x66C9A24D),
                            RoundedCornerShape(12.dp)
                        )
                        .semantics { role = Role.Button }
                        .clickable {
                            if (!unlocked) {
                                onOpenPaywall("song:${song.id}")
                            } else {
                                activeSongId = song.id
                                diagnosis = null
                                drillRange = null
                                isPlayingSession = false
                                currentStepIdx = 0
                            }
                        }
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = if (unlocked) song.localizedTitle(lang) else "${song.localizedTitle(lang)} · PRO",
                            color = if (unlocked) Color.White else Color(0xFFE7CA82),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = song.localizedSubtitle(lang),
                            color = Color(0xFFB9A280),
                            fontSize = 11.sp
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        if (bestScore > 0) {
                            Text(
                                text = "${"★".repeat(bestStars)}${"☆".repeat(3 - bestStars)}",
                                color = Color(0xFFE7CA82),
                                fontSize = 12.sp
                            )
                            Text(
                                text = "$bestScore/100",
                                color = Color(0xFF4CC39A),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        } else {
                            Text(
                                text = stringResource(if (unlocked) R.string.play_song_open_btn else R.string.badge_pro),
                                color = if (unlocked) Color(0xFF4CC39A) else Color(0xFFE7CA82),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }
                }
            }
        }
    } else {
        // =================== VIEW 2: INTERACTIVE MAKAM PLAY STAGE ===================
        val currentNote = playNotes.getOrNull(currentStepIdx)
        val diag = diagnosis

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Top Bar: Back + Song Title
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.play_back_library),
                    color = Color(0xFFC9A24D),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0x1E38BDF8))
                        .semantics { role = Role.Button }
                        .clickable {
                            isPlayingSession = false
                            isDemoPlaying = false
                            audioIo.stopMicCapture()
                            audioIo.stopMelodyDemo()
                            activeSongId = null
                        }
                        .padding(horizontal = 9.dp, vertical = 5.dp)
                )
                Text(
                    text = selectedSong.localizedTitle(lang),
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier.weight(1f).padding(start = 10.dp),
                    maxLines = 1
                )
            }

            // Control Strip: Difficulty (L1/L2/L3), Mode, Input (Touch vs Mic), Demo
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF2A1910))
                    .border(1.dp, Color(0xFF523522), RoundedCornerShape(12.dp))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(
                        MakamDifficulty.CIRAK to R.string.play_diff_cirak,
                        MakamDifficulty.KALFA to R.string.play_diff_kalfa,
                        MakamDifficulty.USTA to R.string.play_diff_usta
                    ).forEach { (diff, resId) ->
                        val sel = difficulty == diff
                        Text(
                            text = stringResource(resId),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (sel) Color(0xFF1D1108) else Color(0xFFE8D8B8),
                            modifier = Modifier
                                .clip(RoundedCornerShape(7.dp))
                                .background(if (sel) Color(0xFFC9A24D) else Color(0xFF1A100A))
                                .semantics { role = Role.Button }
                                .clickable {
                                    difficulty = diff
                                    if (isPlayingSession) launchSession(drillRange, speedPct)
                                }
                                .padding(horizontal = 8.dp, vertical = 5.dp)
                        )
                    }

                    listOf(
                        PracticeMode.WAIT_FOR_NOTE to R.string.play_mode_wait,
                        PracticeMode.LIVE_TEMPO to R.string.play_mode_tempo
                    ).forEach { (pm, resId) ->
                        val sel = practiceMode == pm
                        Text(
                            text = stringResource(resId),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (sel) Color(0xFF1D1108) else Color(0xFFE7CA82),
                            modifier = Modifier
                                .clip(RoundedCornerShape(7.dp))
                                .background(if (sel) Color(0xFFC9A24D) else Color(0xFF1A100A))
                                .semantics { role = Role.Button }
                                .clickable {
                                    practiceMode = pm
                                    if (isPlayingSession) launchSession(drillRange, speedPct)
                                }
                                .padding(horizontal = 8.dp, vertical = 5.dp)
                        )
                    }

                    listOf(65, 85, 100).forEach { sp ->
                        val sel = speedPct == sp
                        Text(
                            text = "$sp%",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (sel) Color(0xFF1D1108) else Color(0xFFD7C39E),
                            modifier = Modifier
                                .clip(RoundedCornerShape(7.dp))
                                .background(if (sel) Color(0xFFC9A24D) else Color(0xFF1A100A))
                                .semantics { role = Role.Button }
                                .clickable {
                                    speedPct = sp
                                    if (isPlayingSession) launchSession(drillRange, sp)
                                }
                                .padding(horizontal = 7.dp, vertical = 5.dp)
                        )
                    }
                }

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = stringResource(if (useMicInput) R.string.play_input_mic else R.string.play_input_touch),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (useMicInput) Color(0xFF1D1108) else Color(0xFFF3DFAA),
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (useMicInput) Color(0xFF4CC39A) else Color(0xFF382216))
                                .semantics { role = Role.Button }
                                .clickable {
                                    useMicInput = !useMicInput
                                    if (isPlayingSession) launchSession(drillRange, speedPct)
                                }
                                .padding(horizontal = 9.dp, vertical = 6.dp)
                        )
                        Text(
                            text = stringResource(if (isDemoPlaying) R.string.play_demo_stop else R.string.play_demo_play),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFFD7C39E),
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0xFF382216))
                                .semantics { role = Role.Button }
                                .clickable {
                                    if (isDemoPlaying) {
                                        audioIo.stopMelodyDemo()
                                        isDemoPlaying = false
                                    } else {
                                        isPlayingSession = false
                                        isDemoPlaying = true
                                        val usul = MakamTheoryCatalog.USUL_PATTERNS.firstOrNull { it.id == selectedSong.usulId }
                                        val kararHz = playNotes.lastOrNull()?.targetHz ?: 220.0
                                        audioIo.playMelodyDemo(
                                            notes = playNotes,
                                            bpm = (selectedSong.defaultBpm * (speedPct / 100.0)).toInt(),
                                            usulPattern = usul,
                                            kararHz = kararHz,
                                            onNoteIndex = { idx ->
                                                mainHandler.post { currentStepIdx = idx }
                                            },
                                            onFinished = {
                                                mainHandler.post { isDemoPlaying = false }
                                            }
                                        )
                                    }
                                }
                                .padding(horizontal = 9.dp, vertical = 6.dp)
                        )
                    }

                    Text(
                        text = stringResource(if (isPlayingSession) R.string.play_restart_btn else R.string.play_start_btn),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color(0xFF1D1108),
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFFC9A24D))
                            .semantics { role = Role.Button }
                            .clickable { launchSession(null, speedPct) }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }

            // Note Highway (3-Course Streaming Lanes)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF21140C))
                    .border(1.dp, Color(0xFF523522), RoundedCornerShape(14.dp))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    val progressText = if (playNotes.isNotEmpty()) "${currentStepIdx + 1}/${playNotes.size}" else "0/0"
                    Text(
                        text = if (currentNote != null) {
                            "${currentNote.labelTr} · ${if (currentNote.tezene == TezeneDir.DOWN) "↓" else "↑"}"
                        } else {
                            "--"
                        },
                        color = if (currentNote?.isMicrotonalKoma == true) Color(0xFFE7CA82) else Color(0xFF4CC39A),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = "Combo ${combo}x · $progressText · $speedPct%",
                        color = Color(0xFFB9A280),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(105.dp)
                ) {
                    val w = size.width
                    val h = size.height
                    val hitX = w * 0.16f
                    val laneH = h / 3f

                    // 3 String lanes: Top=Course 3 (Üst), Mid=Course 2 (Orta), Bottom=Course 1 (Alt)
                    for (lane in 0..2) {
                        val y = lane * laneH + laneH / 2f
                        drawLine(Color(0xFF523522), Offset(0f, y), Offset(w, y), strokeWidth = 2f)
                    }
                    // Hit bar
                    drawLine(Color(0xFFC9A24D), Offset(hitX, 6f), Offset(hitX, h - 6f), strokeWidth = 5f)

                    val activeBeat = playNotes.getOrNull(currentStepIdx)?.beatStart ?: 0.0
                    val visibleBeats = 5.5
                    for (n in playNotes) {
                        if (n.index < currentStepIdx) continue
                        val dt = n.beatStart - activeBeat
                        if (dt > visibleBeats) break
                        val x = hitX + ((dt / visibleBeats).toFloat() * (w - hitX - 24f))
                        val laneIdx = when (n.courseIndex) {
                            3 -> 0
                            2 -> 1
                            else -> 2
                        }
                        val y = laneIdx * laneH + 6f
                        val isCurrent = n.index == currentStepIdx
                        val boxColor = when {
                            isCurrent && n.isMicrotonalKoma -> Color(0xFFC9A24D)
                            isCurrent -> Color(0xFFC9A24D)
                            n.isMicrotonalKoma -> Color(0x99F59E0B)
                            else -> Color(0xAA38BDF8)
                        }
                        drawRoundRect(
                            color = boxColor,
                            topLeft = Offset(x, y),
                            size = Size(34f, laneH - 12f),
                            cornerRadius = CornerRadius(10f, 10f)
                        )
                    }
                }

                if (lastHitBanner.isNotEmpty()) {
                    Text(
                        text = lastHitBanner,
                        color = if (lastHitIsSuccess) Color(0xFF4CC39A) else Color(0xFFE7CA82),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            // Interactive 3-Course Microtonal Bağlama Fretboard (Touch Playable + Visual Guide!)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF2A1910))
                    .border(1.dp, Color(0xFF523522), RoundedCornerShape(14.dp))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = stringResource(R.string.play_fretboard_heading),
                    color = Color(0xFFB9A280),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold
                )
                // Order visual strings from Top (Üst A3) -> Middle (Orta G3) -> Bottom (Alt D4)
                val coursesVisual = listOf(
                    Triple(3, 57, stringResource(R.string.play_string_ust)),
                    Triple(2, 55, stringResource(R.string.play_string_orta)),
                    Triple(1, 62, stringResource(R.string.play_string_alt))
                )
                val fretSemitones = listOf(0, 1, 2, 3, 4, 5, 7)
                coursesVisual.forEach { (cIdx, openMidi, cLabel) ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = cLabel,
                            color = Color(0xFFB9A280),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(end = 2.dp)
                        )
                        fretSemitones.forEach { semi ->
                            val isTargetCell = currentNote != null &&
                                currentNote.courseIndex == cIdx &&
                                (currentNote.perdeFret == semi || (currentNote.perdeFret == 6 && semi == 5))
                            val tapHz = if (isTargetCell && currentNote != null) {
                                currentNote.targetHz
                            } else {
                                440.0 * 2.0.pow((openMidi + semi - 69.0) / 12.0)
                            }
                            val bg = when {
                                isTargetCell && currentNote?.isMicrotonalKoma == true -> Color(0xFFC9A24D)
                                isTargetCell -> Color(0xFFC9A24D)
                                else -> Color(0xFF1A100A)
                            }
                            val borderColor = if (isTargetCell) Color.White else Color(0xFF523522)
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(bg)
                                    .border(1.dp, borderColor, RoundedCornerShape(6.dp))
                                    .semantics { role = Role.Button }
                                    .clickable {
                                        audioIo.playPluck(tapHz, durationSec = 0.75)
                                        if (isPlayingSession && !useMicInput && currentNote != null) {
                                            val (grade, centsErr) = MakamPracticeEvaluator.evaluatePitchHit(tapHz, currentNote, difficulty)
                                            recordHit(currentNote, tapHz, grade, centsErr)
                                        }
                                    }
                                    .padding(vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = if (isTargetCell && currentNote?.isMicrotonalKoma == true) "${semi}k" else "$semi",
                                    color = if (isTargetCell) Color(0xFF1D1108) else Color(0xFFD7C39E),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                        }
                    }
                }
            }

            // Post-Song AI Coach Diagnosis + Targeted Drill + 9:16 Share Poster
            if (diag != null) {
                val aiMsg = when (diag.bottleneck) {
                    AiBottleneckType.NONE_MASTERED -> stringResource(R.string.play_ai_mastered, diag.komaAccuracyPct)
                    AiBottleneckType.KOMA_TOO_SHARP -> stringResource(R.string.play_ai_koma_sharp, diag.avgKomaCentsBias)
                    AiBottleneckType.KOMA_TOO_FLAT -> stringResource(R.string.play_ai_koma_flat, -diag.avgKomaCentsBias)
                    AiBottleneckType.WEAK_PHRASE_SPEED -> stringResource(R.string.play_ai_slow_phrase, diag.drillStartIdx + 1, diag.drillEndIdx + 1)
                    AiBottleneckType.PITCH_DRIFT -> stringResource(R.string.play_ai_pitch_drift)
                }
                val rank = MakamRank.forXp(mastery.totalXp)
                val league = MakamMasteryStore.LEAGUES.firstOrNull { it.id == mastery.selectedLeagueId }
                    ?: MakamMasteryStore.LEAGUES.first()

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFF2E1C12))
                        .border(1.5.dp, Color(0xFFC9A24D), RoundedCornerShape(14.dp))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.play_result_score_fmt, diag.score, "★".repeat(diag.stars) + "☆".repeat(3 - diag.stars)),
                            color = Color(0xFF4CC39A),
                            fontSize = 18.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = "+${diag.xpEarned} XP",
                            color = Color(0xFFE7CA82),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                    Text(
                        text = stringResource(R.string.play_result_metrics_fmt, diag.komaAccuracyPct, diag.hitAccuracyPct, diag.maxCombo),
                        color = Color(0xFFD7C39E),
                        fontSize = 11.sp
                    )
                    Text(
                        text = "🤖 $aiMsg",
                        color = Color(0xFFF3DFAA),
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        fontWeight = FontWeight.SemiBold
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.play_ai_drill_btn, diag.recommendedSpeedPct),
                            color = Color(0xFF1D1108),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(9.dp))
                                .background(Color(0xFFC9A24D))
                                .semantics { role = Role.Button }
                                .clickable {
                                    practiceMode = PracticeMode.WAIT_FOR_NOTE
                                    launchSession(diag.drillStartIdx..diag.drillEndIdx, diag.recommendedSpeedPct)
                                }
                                .padding(horizontal = 8.dp, vertical = 9.dp)
                        )
                        Text(
                            text = stringResource(R.string.play_share_poster_btn),
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(9.dp))
                                .background(Color(0xFF2F9E77))
                                .semantics { role = Role.Button }
                                .clickable {
                                    MakamSharePoster.shareScorecard(
                                        context = context,
                                        songTitle = selectedSong.localizedTitle(lang),
                                        diagnosis = diag,
                                        rankTitle = rank.localizedTitle(lang),
                                        leagueLabel = "${league.flag} ${league.displayName}",
                                        streakDays = mastery.streakDays
                                    )
                                }
                                .padding(horizontal = 8.dp, vertical = 9.dp)
                        )
                    }
                }
            }
        }
    }
}

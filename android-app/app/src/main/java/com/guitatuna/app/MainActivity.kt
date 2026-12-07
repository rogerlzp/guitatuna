package com.guitatuna.app

import android.content.Intent
import android.content.pm.ActivityInfo
import android.os.Bundle
import androidx.compose.runtime.LaunchedEffect
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.guitatuna.app.core.GuitarAudioEngine
import com.guitatuna.app.core.GuitarAudioEngineFactory
import com.guitatuna.app.core.InstrumentPreset
import com.guitatuna.app.core.OpsTelemetryClient
import com.guitatuna.app.data.CatalogBundle
import com.guitatuna.app.data.CatalogRepository
import com.guitatuna.app.data.SongItem
import com.guitatuna.app.learner.LearnerRepository
import com.guitatuna.app.learner.LearnerState
import com.guitatuna.app.learner.PracticeLaunchConfig
import com.guitatuna.app.learner.PracticeMode
import com.guitatuna.app.learner.ReviewReminderScheduler
import com.guitatuna.app.ui.ResponsiveSpec
import com.guitatuna.app.ui.rememberResponsiveSpec
import com.guitatuna.app.ui.screens.CourseScreen
import com.guitatuna.app.ui.screens.LibraryScreen
import com.guitatuna.app.ui.screens.SongDetailScreen
import com.guitatuna.app.ui.screens.ToolkitScreen
import com.guitatuna.app.ui.screens.TunerScreen
import com.guitatuna.app.ui.screens.VirtualGuitarScreen

private val GuitaDarkColorScheme = darkColorScheme(
    primary = Color(0xFF10B981),
    secondary = Color(0xFF3B82F6),
    tertiary = Color(0xFFF59E0B),
    background = Color(0xFF0B0F17),
    surface = Color(0xFF131A26),
    onPrimary = Color(0xFF042F2E),
    onBackground = Color(0xFFF8FAFC),
    onSurface = Color(0xFFF8FAFC)
)

class MainActivity : ComponentActivity() {

    private lateinit var audioEngine: GuitarAudioEngine
    private val pendingDeepLinkIntent = mutableStateOf<Intent?>(null)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingDeepLinkIntent.value = intent
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.parseColor("#0B0F17")),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.parseColor("#0F1522"))
        )
        super.onCreate(savedInstanceState)

        audioEngine = GuitarAudioEngineFactory.create(this)
        audioEngine.loadBundledSamplesAsync(this)
        val learnerRepo = LearnerRepository(this)
        val initialLearnerState = learnerRepo.load()
        ReviewReminderScheduler.syncSchedule(this, initialLearnerState)
        pendingDeepLinkIntent.value = intent
        OpsTelemetryClient.track(
            "app_launch",
            mapOf(
                "cold_start" to true,
                "launch_source" to if (intent?.getBooleanExtra(ReviewReminderScheduler.EXTRA_DEEP_LINK_FROM_REMINDER, false) == true) {
                    "reminder_notification"
                } else {
                    "launcher"
                },
                "learner_id" to initialLearnerState.profile.learnerId
            )
        )
        val initialCatalog = CatalogRepository.loadCatalog(this)

        val navTabs = listOf(
            Triple("tuner", "🎯", "调音台"),
            Triple("play", "🎸", "弹吉他"),
            Triple("library", "📚", "曲库"),
            Triple("course", "🏆", "课程"),
            Triple("toolkit", "⏱️", "工具")
        )

        setContent {
            MaterialTheme(colorScheme = GuitaDarkColorScheme) {
                val spec = rememberResponsiveSpec()
                var catalog by remember { mutableStateOf(initialCatalog) }
                var learnerState by remember { mutableStateOf(initialLearnerState) }
                var currentTab by remember { mutableStateOf("tuner") }
                var previousTabBeforePlay by remember { mutableStateOf("tuner") }
                var selectedTuningId by remember { mutableStateOf("guitar_standard") }
                var guitarInstrument by remember { mutableStateOf(InstrumentPreset.STEEL_GUITAR) }
                var guitarCapo by remember { mutableIntStateOf(0) }
                var guitarInitialSong by remember { mutableStateOf<SongItem?>(null) }
                var guitarPreferLandscape by remember { mutableStateOf(true) }
                var activeSong by remember { mutableStateOf<SongItem?>(null) }
                var activeLaunchConfig by remember { mutableStateOf<PracticeLaunchConfig?>(null) }

                val selectTab: (String) -> Unit = { next ->
                    if (next != "play") {
                        previousTabBeforePlay = next
                    }
                    if (next == "play" && currentTab != "play") {
                        val curTuning = catalog.tunings.find { it.id == selectedTuningId }
                        guitarInstrument = InstrumentPreset.fromTuning(curTuning, audioEngine.getGuitarTimbreMode())
                    }
                    currentTab = next
                }

                LaunchedEffect(currentTab, activeSong, guitarPreferLandscape) {
                    requestedOrientation = if (currentTab == "play" && activeSong == null) {
                        if (guitarPreferLandscape) {
                            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                        } else {
                            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                        }
                    } else {
                        ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                    }
                }

                val deepLinkIntent = pendingDeepLinkIntent.value
                LaunchedEffect(deepLinkIntent, catalog) {
                    val incoming = deepLinkIntent ?: return@LaunchedEffect
                    val fromReminder = incoming.getBooleanExtra(ReviewReminderScheduler.EXTRA_DEEP_LINK_FROM_REMINDER, false)
                    val targetSongId = incoming.getStringExtra(ReviewReminderScheduler.EXTRA_DEEP_LINK_SONG_ID)
                        ?: learnerState.resumePointer?.songId
                    if (fromReminder && !targetSongId.isNullOrBlank()) {
                        val matchedSong = catalog.songs.firstOrNull { it.id == targetSongId }
                        if (matchedSong != null) {
                            val secId = incoming.getStringExtra(ReviewReminderScheduler.EXTRA_DEEP_LINK_SECTION_ID)
                                ?: learnerState.resumePointer?.sectionId
                            val sp = if (incoming.hasExtra(ReviewReminderScheduler.EXTRA_DEEP_LINK_SPEED)) {
                                incoming.getDoubleExtra(ReviewReminderScheduler.EXTRA_DEEP_LINK_SPEED, 0.75)
                            } else {
                                learnerState.resumePointer?.nextSuggestedBpmRatio ?: 0.75
                            }
                            activeSong = matchedSong
                            activeLaunchConfig = PracticeLaunchConfig(
                                entry = "reminder_deeplink",
                                initialSectionId = secId,
                                initialSpeed = sp,
                                initialTranspose = learnerState.resumePointer?.transposeSemitones ?: 0,
                                initialSimplify = learnerState.resumePointer?.simplifyBarre ?: false,
                                initialMode = learnerState.resumePointer?.lastMode ?: PracticeMode.WAIT
                            )
                            OpsTelemetryClient.track(
                                "reminder_deeplink_open",
                                mapOf("song_id" to matchedSong.id, "section_id" to (secId ?: ""))
                            )
                        }
                    }
                    pendingDeepLinkIntent.value = null
                }

                BackHandler(enabled = activeSong != null) {
                    activeSong = null
                    activeLaunchConfig = null
                }
                BackHandler(enabled = activeSong == null && currentTab == "play") {
                    currentTab = previousTabBeforePlay
                }

                Surface(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xFF0B0F17))
                        .statusBarsPadding()
                        .navigationBarsPadding(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    val isFullScreenStage = activeSong != null || currentTab == "play"
                    if (spec.useSideRail) {
                        Row(modifier = Modifier.fillMaxSize()) {
                            if (!isFullScreenStage) {
                                NavigationRail(
                                    containerColor = Color(0xFF0F1522),
                                    modifier = Modifier.fillMaxHeight()
                                ) {
                                    navTabs.forEach { (tabKey, iconTxt, title) ->
                                        NavigationRailItem(
                                            selected = currentTab == tabKey,
                                            onClick = { selectTab(tabKey) },
                                            icon = { Text(iconTxt, fontSize = 17.sp) },
                                            label = {
                                                Text(
                                                    text = title,
                                                    fontSize = 11.sp,
                                                    fontWeight = if (currentTab == tabKey) FontWeight.ExtraBold else FontWeight.Medium
                                                )
                                            },
                                            colors = NavigationRailItemDefaults.colors(
                                                selectedTextColor = Color(0xFF10B981),
                                                unselectedTextColor = Color(0xFF64748B),
                                                indicatorColor = Color(0x2810B981)
                                            )
                                        )
                                    }
                                }
                            }

                            Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                                MainContentStage(
                                    spec = spec,
                                    activeSong = activeSong,
                                    activeLaunchConfig = activeLaunchConfig,
                                    currentTab = currentTab,
                                    catalog = catalog,
                                    learnerState = learnerState,
                                    learnerRepo = learnerRepo,
                                    selectedTuningId = selectedTuningId,
                                    guitarInstrument = guitarInstrument,
                                    guitarCapo = guitarCapo,
                                    guitarInitialSong = guitarInitialSong,
                                    guitarPreferLandscape = guitarPreferLandscape,
                                    audioEngine = audioEngine,
                                    onLearnerStateChanged = {
                                        learnerState = it
                                        ReviewReminderScheduler.syncSchedule(this@MainActivity, it)
                                    },
                                    onTuningSelected = { selectedTuningId = it },
                                    onCatalogSynced = { catalog = it },
                                    onOpenSong = { song, cfg ->
                                        activeSong = song
                                        activeLaunchConfig = cfg
                                    },
                                    onCloseSong = {
                                        activeSong = null
                                        activeLaunchConfig = null
                                        learnerState = learnerRepo.load()
                                    },
                                    onSwitchTab = { selectTab(it) },
                                    onOpenVirtualGuitar = { preset, tId, capoVal, song ->
                                        if (currentTab != "play") {
                                            previousTabBeforePlay = currentTab
                                        }
                                        guitarInstrument = preset
                                        selectedTuningId = tId
                                        guitarCapo = capoVal
                                        guitarInitialSong = song
                                        currentTab = "play"
                                    },
                                    onToggleGuitarOrientation = {
                                        guitarPreferLandscape = !guitarPreferLandscape
                                    },
                                    onExitVirtualGuitar = {
                                        currentTab = previousTabBeforePlay
                                    },
                                    onJumpToTuning = { targetTuning ->
                                        selectedTuningId = targetTuning
                                        activeSong = null
                                        activeLaunchConfig = null
                                        selectTab("tuner")
                                    }
                                )
                            }
                        }
                    } else {
                        Scaffold(
                            containerColor = Color(0xFF0B0F17),
                            bottomBar = {
                                if (!isFullScreenStage) {
                                    NavigationBar(
                                        containerColor = Color(0xFF0F1522),
                                        tonalElevation = 0.dp
                                    ) {
                                        navTabs.forEach { (tabKey, iconTxt, title) ->
                                            NavigationBarItem(
                                                selected = currentTab == tabKey,
                                                onClick = { selectTab(tabKey) },
                                                icon = { Text(iconTxt, fontSize = 16.sp) },
                                                label = {
                                                    Text(
                                                        text = title,
                                                        fontSize = 10.sp,
                                                        fontWeight = if (currentTab == tabKey) FontWeight.ExtraBold else FontWeight.Medium,
                                                        maxLines = 1
                                                    )
                                                },
                                                colors = NavigationBarItemDefaults.colors(
                                                    selectedTextColor = Color(0xFF10B981),
                                                    unselectedTextColor = Color(0xFF64748B),
                                                    indicatorColor = Color(0x2810B981)
                                                )
                                            )
                                        }
                                    }
                                }
                            }
                        ) { innerPadding ->
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(innerPadding)
                            ) {
                                MainContentStage(
                                    spec = spec,
                                    activeSong = activeSong,
                                    activeLaunchConfig = activeLaunchConfig,
                                    currentTab = currentTab,
                                    catalog = catalog,
                                    learnerState = learnerState,
                                    learnerRepo = learnerRepo,
                                    selectedTuningId = selectedTuningId,
                                    guitarInstrument = guitarInstrument,
                                    guitarCapo = guitarCapo,
                                    guitarInitialSong = guitarInitialSong,
                                    guitarPreferLandscape = guitarPreferLandscape,
                                    audioEngine = audioEngine,
                                    onLearnerStateChanged = {
                                        learnerState = it
                                        ReviewReminderScheduler.syncSchedule(this@MainActivity, it)
                                    },
                                    onTuningSelected = { selectedTuningId = it },
                                    onCatalogSynced = { catalog = it },
                                    onOpenSong = { song, cfg ->
                                        activeSong = song
                                        activeLaunchConfig = cfg
                                    },
                                    onCloseSong = {
                                        activeSong = null
                                        activeLaunchConfig = null
                                        learnerState = learnerRepo.load()
                                    },
                                    onSwitchTab = { selectTab(it) },
                                    onOpenVirtualGuitar = { preset, tId, capoVal, song ->
                                        if (currentTab != "play") {
                                            previousTabBeforePlay = currentTab
                                        }
                                        guitarInstrument = preset
                                        selectedTuningId = tId
                                        guitarCapo = capoVal
                                        guitarInitialSong = song
                                        currentTab = "play"
                                    },
                                    onToggleGuitarOrientation = {
                                        guitarPreferLandscape = !guitarPreferLandscape
                                    },
                                    onExitVirtualGuitar = {
                                        currentTab = previousTabBeforePlay
                                    },
                                    onJumpToTuning = { targetTuning ->
                                        selectedTuningId = targetTuning
                                        activeSong = null
                                        activeLaunchConfig = null
                                        selectTab("tuner")
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onStop() {
        if (::audioEngine.isInitialized) {
            audioEngine.onAppBackgrounded()
        }
        super.onStop()
    }

    override fun onDestroy() {
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        if (::audioEngine.isInitialized) {
            audioEngine.shutdown()
        }
        super.onDestroy()
    }
}

@Composable
private fun MainContentStage(
    spec: ResponsiveSpec,
    activeSong: SongItem?,
    activeLaunchConfig: PracticeLaunchConfig?,
    currentTab: String,
    catalog: CatalogBundle,
    learnerState: LearnerState,
    learnerRepo: LearnerRepository,
    selectedTuningId: String,
    guitarInstrument: InstrumentPreset,
    guitarCapo: Int,
    guitarInitialSong: SongItem?,
    guitarPreferLandscape: Boolean,
    audioEngine: GuitarAudioEngine,
    onLearnerStateChanged: (LearnerState) -> Unit,
    onTuningSelected: (String) -> Unit,
    onCatalogSynced: (CatalogBundle) -> Unit,
    onOpenSong: (SongItem, PracticeLaunchConfig?) -> Unit,
    onCloseSong: () -> Unit,
    onSwitchTab: (String) -> Unit,
    onOpenVirtualGuitar: (InstrumentPreset, String, Int, SongItem?) -> Unit,
    onToggleGuitarOrientation: () -> Unit,
    onExitVirtualGuitar: () -> Unit,
    onJumpToTuning: (String) -> Unit
) {
    if (activeSong != null) {
        SongDetailScreen(
            spec = spec,
            song = activeSong,
            tunings = catalog.tunings,
            chords = catalog.chords,
            currentTuningId = selectedTuningId,
            audioEngine = audioEngine,
            learnerState = learnerState,
            learnerRepo = learnerRepo,
            onLearnerStateChanged = onLearnerStateChanged,
            launchConfig = activeLaunchConfig,
            onBack = onCloseSong,
            onJumpToTuning = onJumpToTuning
        )
    } else {
        when (currentTab) {
            "tuner" -> TunerScreen(
                spec = spec,
                tunings = catalog.tunings,
                songs = catalog.songs,
                selectedTuningId = selectedTuningId,
                onTuningSelected = onTuningSelected,
                audioEngine = audioEngine,
                learnerState = learnerState,
                onUpdateProfile = { level, answered ->
                    onLearnerStateChanged(
                        learnerRepo.updateProfile(
                            selfLevel = level,
                            onboardingAnswered = answered
                        )
                    )
                },
                onRecordPitchSkill = {
                    onLearnerStateChanged(
                        learnerRepo.recordQuickDrillOrPitch(
                            skillIds = listOf("pitch:sustain_hold"),
                            result = 0.90,
                            minutes = 1,
                            entry = "tuner_pitch_drill"
                        )
                    )
                },
                onOpenSongWithConfig = { song, cfg -> onOpenSong(song, cfg) },
                onOpenVirtualGuitar = { preset, tId, capoVal ->
                    onOpenVirtualGuitar(preset, tId, capoVal, null)
                }
            )

            "play" -> VirtualGuitarScreen(
                tunings = catalog.tunings,
                chords = catalog.chords,
                songs = catalog.songs,
                initialInstrument = guitarInstrument,
                initialTuningId = selectedTuningId,
                initialCapo = guitarCapo,
                initialSong = guitarInitialSong,
                audioEngine = audioEngine,
                isLandscapePreferred = guitarPreferLandscape,
                onToggleOrientation = onToggleGuitarOrientation,
                onExit = onExitVirtualGuitar,
                onOpenSongInPractice = { song ->
                    onOpenSong(
                        song,
                        PracticeLaunchConfig(
                            entry = "virtual_guitar_play_along",
                            initialMode = PracticeMode.WAIT
                        )
                    )
                }
            )

            "library" -> LibraryScreen(
                spec = spec,
                songs = catalog.songs,
                chords = catalog.chords,
                audioEngine = audioEngine,
                learnerState = learnerState,
                onCatalogSynced = onCatalogSynced,
                onOpenSongWithConfig = { song, cfg -> onOpenSong(song, cfg) }
            )

            "course" -> CourseScreen(
                spec = spec,
                songs = catalog.songs,
                chords = catalog.chords,
                audioEngine = audioEngine,
                learnerState = learnerState,
                learnerRepo = learnerRepo,
                onLearnerStateChanged = onLearnerStateChanged,
                onJumpToTuner = { onSwitchTab("tuner") },
                onOpenSongWithConfig = { song, cfg -> onOpenSong(song, cfg) }
            )

            "toolkit" -> ToolkitScreen(
                spec = spec,
                chords = catalog.chords,
                audioEngine = audioEngine
            )
        }
    }
}

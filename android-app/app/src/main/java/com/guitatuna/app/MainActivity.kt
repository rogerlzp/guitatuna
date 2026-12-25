package com.guitatuna.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.compose.runtime.LaunchedEffect
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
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
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.guitatuna.app.R
import com.guitatuna.app.core.GuitarAudioEngine
import com.guitatuna.app.core.GuitarAudioEngineFactory
import com.guitatuna.app.core.InstrumentPreset
import com.guitatuna.app.core.OpsTelemetryClient
import com.guitatuna.app.data.CatalogBundle
import com.guitatuna.app.data.CatalogRepository
import com.guitatuna.app.data.SongItem
import com.guitatuna.app.learner.AiCompanionInsight
import com.guitatuna.app.learner.CompanionActionTarget
import com.guitatuna.app.learner.LearnerRepository
import com.guitatuna.app.learner.LearnerState
import com.guitatuna.app.learner.PracticeLaunchConfig
import com.guitatuna.app.learner.PracticeMode
import com.guitatuna.app.learner.ReviewReminderScheduler
import com.guitatuna.app.ui.DaishuLuthierPalette
import com.guitatuna.app.ui.ResponsiveSpec
import com.guitatuna.app.ui.components.SubPageTopBar
import com.guitatuna.app.ui.rememberResponsiveSpec
import com.guitatuna.app.ui.screens.LibraryScreen
import com.guitatuna.app.ui.screens.ProfileScreen
import com.guitatuna.app.ui.screens.ProfileSubPageScreen
import com.guitatuna.app.ui.screens.SongDetailScreen
import com.guitatuna.app.ui.screens.SplashGuitarMotif
import com.guitatuna.app.ui.screens.ToolkitScreen
import com.guitatuna.app.ui.screens.TunerScreen
import com.guitatuna.app.ui.screens.VirtualGuitarScreen
import com.guitatuna.app.ui.screens.WelcomeSplashOverlay

private val GuitaDarkColorScheme = darkColorScheme(
    primary = DaishuLuthierPalette.MapleHoney,
    secondary = DaishuLuthierPalette.PineInTune,
    tertiary = DaishuLuthierPalette.AmberFill,
    background = DaishuLuthierPalette.EbonyBg,
    surface = DaishuLuthierPalette.EbonyCard,
    onPrimary = DaishuLuthierPalette.EbonyInk,
    onBackground = DaishuLuthierPalette.IvoryPrimary,
    onSurface = DaishuLuthierPalette.IvoryPrimary
)

private val GuitaLightColorScheme = lightColorScheme(
    primary = Color(0xFF059669),
    secondary = Color(0xFF2563EB),
    tertiary = Color(0xFFD97706),
    background = Color(0xFFF8FAFC),
    surface = Color(0xFFFFFFFF),
    onPrimary = Color(0xFFFFFFFF),
    onBackground = Color(0xFF0F172A),
    onSurface = Color(0xFF0F172A)
)

class MainActivity : ComponentActivity() {

    private lateinit var audioEngine: GuitarAudioEngine
    private val pendingDeepLinkIntent = mutableStateOf<Intent?>(null)
    private var sessionForegroundStartMs: Long = 0L
    private var currentActiveTabName: String = "tuner"
    private val visitedTabs = HashSet<String>()

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingDeepLinkIntent.value = intent
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.parseColor("#121110")),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.parseColor("#191716"))
        )
        super.onCreate(savedInstanceState)

        if (BuildConfig.DEBUG) {
            val prevHandler = Thread.getDefaultUncaughtExceptionHandler()
            Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
                try {
                    val sw = java.io.StringWriter()
                    throwable.printStackTrace(java.io.PrintWriter(sw))
                    java.io.File(filesDir, "last_debug_crash.txt").writeText(
                        "Thread: ${thread.name}\n$sw",
                        Charsets.UTF_8
                    )
                } catch (_: Throwable) {
                }
                prevHandler?.uncaughtException(thread, throwable)
            }
        }

        audioEngine = GuitarAudioEngineFactory.create(this)
        audioEngine.loadBundledSamplesAsync(this)
        val learnerRepo = LearnerRepository(this)
        val initialLearnerState = learnerRepo.incrementSessionCount()
        if (initialLearnerState.profile.preferredTimbreMode > 0) {
            audioEngine.setGuitarTimbreMode(initialLearnerState.profile.preferredTimbreMode)
        }
        ReviewReminderScheduler.syncSchedule(this, initialLearnerState)
        pendingDeepLinkIntent.value = intent

        val launchedFromReminder = intent?.getBooleanExtra(ReviewReminderScheduler.EXTRA_DEEP_LINK_FROM_REMINDER, false) == true
        val initialTab = com.guitatuna.app.core.UsabilityPolicy.resolveColdStartTab(launchedFromReminder)
        currentActiveTabName = initialTab
        visitedTabs.clear()
        visitedTabs.add(initialTab)

        OpsTelemetryClient.init(
            context = this,
            learnerId = initialLearnerState.profile.learnerId,
            createdAtMs = initialLearnerState.profile.createdAtMs,
            sessionIndex = initialLearnerState.profile.sessionCount,
            analyticsOptIn = initialLearnerState.profile.analyticsOptIn
        )
        val launchSource = if (launchedFromReminder) "reminder_notification" else "launcher"
        OpsTelemetryClient.track(
            "app_launch",
            mapOf(
                "cold_start" to true,
                "launch_source" to launchSource,
                "learner_id" to initialLearnerState.profile.learnerId
            )
        )
        OpsTelemetryClient.trackSessionStart(entrySource = launchSource, initialTab = initialTab)
        val bootstrapCatalog = CatalogRepository.bootstrapTuningsOnly()

        val navTabs = listOf(
            Triple("tuner", R.drawable.ic_tab_tuner, getString(R.string.tab_tuner)),
            Triple("play", R.drawable.ic_tab_play, getString(R.string.tab_play)),
            Triple("library", R.drawable.ic_tab_library, getString(R.string.tab_library)),
            Triple("me", R.drawable.ic_tab_me, getString(R.string.tab_me))
        )

        setContent {
            var learnerState by remember { mutableStateOf(initialLearnerState) }
            val activeScheme = if (learnerState.profile.themeMode == "light") GuitaLightColorScheme else GuitaDarkColorScheme
            MaterialTheme(colorScheme = activeScheme) {
                val spec = rememberResponsiveSpec()
                var catalog by remember { mutableStateOf(bootstrapCatalog) }
                LaunchedEffect(Unit) {
                    val loaded = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        CatalogRepository.loadCatalog(applicationContext)
                    }
                    catalog = loaded
                }
                var currentTab by rememberSaveable { mutableStateOf(initialTab) }
                var previousTabBeforePlay by rememberSaveable { mutableStateOf(initialTab) }
                val initialTuning = tuningIdForInstrument(initialLearnerState.profile.instrument)
                var selectedTuningId by rememberSaveable { mutableStateOf(initialTuning) }
                var tunerCapo by rememberSaveable { mutableIntStateOf(0) }
                var tunerA4Hz by rememberSaveable { mutableIntStateOf(440) }
                var tunerNewStringMode by rememberSaveable { mutableStateOf(false) }
                var tunerMode by rememberSaveable { mutableStateOf("auto") }
                var tunerSensitivityMode by rememberSaveable { mutableIntStateOf(0) }
                var tunerShowPitchPanel by rememberSaveable { mutableStateOf(false) }
                var tunerPitchTrainMode by rememberSaveable { mutableStateOf(false) }
                var tunerManuallyPaused by rememberSaveable { mutableStateOf(false) }
                val tunerTunedMap = remember { mutableStateMapOf<Int, Boolean>() }
                var lastTunerConfigKey by rememberSaveable { mutableStateOf("") }
                var guitarInstrument by remember {
                    mutableStateOf(
                        if (initialLearnerState.profile.instrument == "classical") {
                            InstrumentPreset.NYLON_GUITAR
                        } else {
                            InstrumentPreset.fromTuning(
                                bootstrapCatalog.tunings.find { it.id == initialTuning },
                                initialLearnerState.profile.preferredTimbreMode
                            )
                        }
                    )
                }
                var guitarCapo by remember { mutableIntStateOf(0) }
                var guitarInitialSong by remember { mutableStateOf<SongItem?>(null) }
                var guitarPreferLandscape by remember { mutableStateOf(false) }
                var activeSong by remember { mutableStateOf<SongItem?>(null) }
                var activeLaunchConfig by remember { mutableStateOf<PracticeLaunchConfig?>(null) }
                var activeSubPage by remember { mutableStateOf<String?>(null) }
                val shouldShowColdStartSplash = remember {
                    SplashGuitarMotif.shouldShowOnColdStart(
                        launchedFromReminder = launchedFromReminder,
                        hasCompletedWelcome = initialLearnerState.profile.hasCompletedWelcome
                    )
                }
                var showSplash by remember { mutableStateOf(shouldShowColdStartSplash) }
                var splashForceFirstRun by remember { mutableStateOf(shouldShowColdStartSplash) }
                var debugCrashText by remember {
                    mutableStateOf(
                        if (BuildConfig.DEBUG) {
                            runCatching {
                                java.io.File(filesDir, "last_debug_crash.txt")
                                    .takeIf { it.exists() }
                                    ?.readText(Charsets.UTF_8)
                                    ?.takeIf { it.isNotBlank() }
                            }.getOrNull()
                        } else null
                    )
                }

                val handleLearnerStateChanged: (LearnerState) -> Unit = { updated ->
                    val prevInst = learnerState.profile.instrument
                    learnerState = updated
                    ReviewReminderScheduler.syncSchedule(this@MainActivity, updated)
                    if (updated.profile.instrument != prevInst) {
                        val syncedTuning = tuningIdForInstrument(updated.profile.instrument)
                        selectedTuningId = syncedTuning
                        val tPreset = catalog.tunings.find { it.id == syncedTuning }
                        guitarInstrument = if (updated.profile.instrument == "classical") {
                            audioEngine.setGuitarTimbreMode(1)
                            InstrumentPreset.NYLON_GUITAR
                        } else {
                            InstrumentPreset.fromTuning(tPreset, updated.profile.preferredTimbreMode)
                        }
                    }
                }

                val selectTab: (String) -> Unit = { next ->
                    if (next != currentTab) {
                        OpsTelemetryClient.track(
                            "tab_switched",
                            mapOf("from_tab" to currentTab, "to_tab" to next)
                        )
                    }
                    currentActiveTabName = next
                    visitedTabs.add(next)
                    if (next != "play") {
                        previousTabBeforePlay = next
                        learnerState = learnerRepo.updateProfile(lastActiveTab = next)
                    }
                    if (next == "play" && currentTab != "play") {
                        val curTuning = catalog.tunings.find { it.id == selectedTuningId }
                        guitarInstrument = InstrumentPreset.fromTuning(curTuning, audioEngine.getGuitarTimbreMode())
                    }
                    currentTab = next
                }

                val executeCompanionAction: (AiCompanionInsight) -> Unit = { insight ->
                    when (insight.actionTarget) {
                        CompanionActionTarget.RESUME_SONG -> {
                            val matchedSong = catalog.songs.firstOrNull { it.id == insight.targetSongId }
                            if (matchedSong != null) {
                                val rp = learnerState.resumePointer?.takeIf { it.songId == matchedSong.id }
                                activeSubPage = null
                                activeSong = matchedSong
                                activeLaunchConfig = PracticeLaunchConfig(
                                    entry = "ai_companion",
                                    initialSectionId = rp?.sectionId,
                                    initialSpeed = rp?.nextSuggestedBpmRatio ?: 1.0,
                                    initialTranspose = rp?.transposeSemitones ?: 0,
                                    initialSimplify = rp?.simplifyBarre ?: false,
                                    initialMode = rp?.lastMode ?: PracticeMode.WAIT
                                )
                            } else {
                                selectTab("library")
                            }
                        }
                        CompanionActionTarget.OPEN_TUNER -> {
                            activeSubPage = null
                            selectTab("tuner")
                        }
                        CompanionActionTarget.OPEN_PLAY -> {
                            activeSubPage = null
                            if (currentTab != "play") {
                                previousTabBeforePlay = currentTab
                            }
                            selectTab("play")
                        }
                        CompanionActionTarget.OPEN_COURSE -> {
                            activeSubPage = null
                            selectTab("library")
                        }
                        CompanionActionTarget.OPEN_LIBRARY -> {
                            activeSubPage = null
                            selectTab("library")
                        }
                        CompanionActionTarget.OPEN_TOOLKIT -> {
                            activeSubPage = "toolkit"
                        }
                    }
                }

                LaunchedEffect(currentTab, activeSong, guitarPreferLandscape, activeSubPage) {
                    requestedOrientation = if (activeSubPage == null && currentTab == "play" && activeSong == null) {
                        if (guitarPreferLandscape) {
                            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                        } else {
                            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                        }
                    } else {
                        ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                    }
                    val keepAwake = activeSong != null ||
                        currentTab == "tuner" ||
                        currentTab == "play" ||
                        (activeSubPage?.startsWith("toolkit") == true)
                    if (keepAwake) {
                        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    } else {
                        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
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
                            showSplash = false
                            activeSubPage = null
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

                BackHandler(enabled = activeSubPage != null) {
                    activeSubPage = null
                }
                BackHandler(enabled = activeSubPage == null && activeSong != null) {
                    activeSong = null
                    activeLaunchConfig = null
                }
                BackHandler(enabled = activeSubPage == null && activeSong == null && currentTab == "play") {
                    currentTab = previousTabBeforePlay
                }

                Surface(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(DaishuLuthierPalette.EbonyBg)
                        .statusBarsPadding()
                        .navigationBarsPadding(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    val isFullScreenStage = activeSong != null || currentTab == "play" || activeSubPage != null
                    Box(modifier = Modifier.fillMaxSize()) {
                        if (activeSubPage != null) {
                            val sub = activeSubPage!!
                            val subTitle = when (sub) {
                                "me_takes" -> getString(R.string.profile_menu_takes)
                                "me_imports" -> getString(R.string.profile_menu_imports)
                                "me_prefs" -> getString(R.string.profile_menu_prefs)
                                "me_settings" -> getString(R.string.profile_menu_settings)
                                "toolkit_metronome" -> getString(R.string.profile_menu_metronome)
                                "toolkit_chords" -> getString(R.string.profile_menu_chords)
                                else -> getString(R.string.tab_toolkit)
                            }
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(DaishuLuthierPalette.EbonyBg)
                            ) {
                                SubPageTopBar(
                                    title = subTitle,
                                    onBack = { activeSubPage = null }
                                )
                                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                                    when (sub) {
                                        "me_takes", "me_imports", "me_prefs", "me_settings" -> ProfileSubPageScreen(
                                            subPage = sub,
                                            spec = spec,
                                            catalog = catalog,
                                            learnerState = learnerState,
                                            learnerRepo = learnerRepo,
                                            audioEngine = audioEngine,
                                            onLearnerStateChanged = handleLearnerStateChanged,
                                            onCatalogChanged = { catalog = it },
                                            onOpenSongWithConfig = { song, cfg ->
                                                activeSubPage = null
                                                activeSong = song
                                                activeLaunchConfig = cfg
                                            },
                                            onReplayWelcome = {
                                                activeSubPage = null
                                                splashForceFirstRun = true
                                                showSplash = true
                                            },
                                            onBack = { activeSubPage = null }
                                        )
                                        "toolkit_metronome" -> ToolkitScreen(
                                            spec = spec,
                                            chords = catalog.chords,
                                            audioEngine = audioEngine,
                                            isLeftHanded = learnerState.profile.handedness == "left",
                                            initialSection = "metronome"
                                        )
                                        "toolkit_chords" -> ToolkitScreen(
                                            spec = spec,
                                            chords = catalog.chords,
                                            audioEngine = audioEngine,
                                            isLeftHanded = learnerState.profile.handedness == "left",
                                            initialSection = "chords"
                                        )
                                        else -> ToolkitScreen(
                                            spec = spec,
                                            chords = catalog.chords,
                                            audioEngine = audioEngine,
                                            isLeftHanded = learnerState.profile.handedness == "left"
                                        )
                                    }
                                }
                            }
                        } else if (spec.useSideRail) {
                            Row(modifier = Modifier.fillMaxSize()) {
                                if (!isFullScreenStage) {
                                    NavigationRail(
                                        containerColor = DaishuLuthierPalette.EbonyBar,
                                        modifier = Modifier.fillMaxHeight()
                                    ) {
                                        navTabs.forEach { (tabKey, iconRes, title) ->
                                            NavigationRailItem(
                                                selected = currentTab == tabKey,
                                                onClick = { selectTab(tabKey) },
                                                icon = {
                                                    Icon(
                                                        painter = painterResource(iconRes),
                                                        contentDescription = title,
                                                        modifier = Modifier.size(21.dp)
                                                    )
                                                },
                                                label = {
                                                    Text(
                                                        text = title,
                                                        fontSize = 11.sp,
                                                        fontWeight = if (currentTab == tabKey) FontWeight.ExtraBold else FontWeight.Medium
                                                    )
                                                },
                                                colors = NavigationRailItemDefaults.colors(
                                                    selectedIconColor = DaishuLuthierPalette.MapleHoney,
                                                    unselectedIconColor = DaishuLuthierPalette.NickelMuted,
                                                    selectedTextColor = DaishuLuthierPalette.MapleHoney,
                                                    unselectedTextColor = DaishuLuthierPalette.NickelMuted,
                                                    indicatorColor = DaishuLuthierPalette.MapleTint
                                                )
                                            )
                                        }
                                    }
                                }

                                Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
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
                                            isTunerForeground = !showSplash,
                                            onLearnerStateChanged = handleLearnerStateChanged,
                                            onTuningSelected = { selectedTuningId = it },
                                            tunerCapo = tunerCapo,
                                            onTunerCapoChanged = { tunerCapo = it },
                                            tunerA4Hz = tunerA4Hz,
                                            onTunerA4HzChanged = { tunerA4Hz = it },
                                            tunerNewStringMode = tunerNewStringMode,
                                            onTunerNewStringModeChanged = { tunerNewStringMode = it },
                                            tunerMode = tunerMode,
                                            onTunerModeChanged = { tunerMode = it },
                                            tunerSensitivityMode = tunerSensitivityMode,
                                            onTunerSensitivityModeChanged = { tunerSensitivityMode = it },
                                            tunerShowPitchPanel = tunerShowPitchPanel,
                                            onTunerShowPitchPanelChanged = { tunerShowPitchPanel = it },
                                            tunerPitchTrainMode = tunerPitchTrainMode,
                                            onTunerPitchTrainModeChanged = { tunerPitchTrainMode = it },
                                            tunerManuallyPaused = tunerManuallyPaused,
                                            onTunerManuallyPausedChanged = { tunerManuallyPaused = it },
                                            tunerTunedMap = tunerTunedMap,
                                            lastTunerConfigKey = lastTunerConfigKey,
                                            onLastTunerConfigKeyChanged = { lastTunerConfigKey = it },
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
                                            },
                                            onOpenToolkit = { activeSubPage = "toolkit" },
                                            onOpenSubPage = { activeSubPage = it },
                                            onExecuteCompanionAction = executeCompanionAction,
                                            onReplayWelcome = {
                                                splashForceFirstRun = true
                                                showSplash = true
                                            }
                                        )
                                    }
                                }
                            }
                        } else {
                            Scaffold(
                                containerColor = DaishuLuthierPalette.EbonyBg,
                                bottomBar = {
                                    if (!isFullScreenStage) {
                                        Column(modifier = Modifier.fillMaxWidth()) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(1.dp)
                                                .background(DaishuLuthierPalette.MapleSeamSubtle)
                                        )
                                        NavigationBar(
                                            containerColor = DaishuLuthierPalette.EbonyBar,
                                            tonalElevation = 0.dp
                                        ) {
                                            navTabs.forEach { (tabKey, iconRes, title) ->
                                                NavigationBarItem(
                                                    selected = currentTab == tabKey,
                                                    onClick = { selectTab(tabKey) },
                                                    icon = {
                                                        Icon(
                                                            painter = painterResource(iconRes),
                                                            contentDescription = title,
                                                            modifier = Modifier.size(21.dp)
                                                        )
                                                    },
                                                    label = {
                                                        Text(
                                                            text = title,
                                                            fontSize = 10.sp,
                                                            fontWeight = if (currentTab == tabKey) FontWeight.ExtraBold else FontWeight.Medium,
                                                            maxLines = 1
                                                        )
                                                    },
                                                    colors = NavigationBarItemDefaults.colors(
                                                        selectedIconColor = DaishuLuthierPalette.MapleHoney,
                                                        unselectedIconColor = DaishuLuthierPalette.NickelMuted,
                                                        selectedTextColor = DaishuLuthierPalette.MapleHoney,
                                                        unselectedTextColor = DaishuLuthierPalette.NickelMuted,
                                                        indicatorColor = DaishuLuthierPalette.MapleTint
                                                    )
                                                )
                                            }
                                        }
                                        }
                                    }
                                }
                            ) { innerPadding ->
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(innerPadding)
                                ) {
                                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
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
                                            isTunerForeground = !showSplash,
                                            onLearnerStateChanged = handleLearnerStateChanged,
                                            onTuningSelected = { selectedTuningId = it },
                                            tunerCapo = tunerCapo,
                                            onTunerCapoChanged = { tunerCapo = it },
                                            tunerA4Hz = tunerA4Hz,
                                            onTunerA4HzChanged = { tunerA4Hz = it },
                                            tunerNewStringMode = tunerNewStringMode,
                                            onTunerNewStringModeChanged = { tunerNewStringMode = it },
                                            tunerMode = tunerMode,
                                            onTunerModeChanged = { tunerMode = it },
                                            tunerSensitivityMode = tunerSensitivityMode,
                                            onTunerSensitivityModeChanged = { tunerSensitivityMode = it },
                                            tunerShowPitchPanel = tunerShowPitchPanel,
                                            onTunerShowPitchPanelChanged = { tunerShowPitchPanel = it },
                                            tunerPitchTrainMode = tunerPitchTrainMode,
                                            onTunerPitchTrainModeChanged = { tunerPitchTrainMode = it },
                                            tunerManuallyPaused = tunerManuallyPaused,
                                            onTunerManuallyPausedChanged = { tunerManuallyPaused = it },
                                            tunerTunedMap = tunerTunedMap,
                                            lastTunerConfigKey = lastTunerConfigKey,
                                            onLastTunerConfigKeyChanged = { lastTunerConfigKey = it },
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
                                            },
                                            onOpenToolkit = { activeSubPage = "toolkit" },
                                            onOpenSubPage = { activeSubPage = it },
                                            onExecuteCompanionAction = executeCompanionAction,
                                            onReplayWelcome = {
                                                splashForceFirstRun = true
                                                showSplash = true
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        if (showSplash) {
                            WelcomeSplashOverlay(
                                isFirstRun = splashForceFirstRun,
                                splashSoundEnabled = learnerState.profile.splashSoundEnabled,
                                initialInstrument = learnerState.profile.instrument,
                                audioEngine = audioEngine,
                                onFinished = { chosenInst, targetTab, completedOnboarding ->
                                    val updated = learnerRepo.updateProfile(
                                        instrument = chosenInst,
                                        hasCompletedWelcome = true,
                                        preferredTimbreMode = if (chosenInst == "classical") 1 else null
                                    )
                                    learnerState = updated
                                    val targetTuning = tuningIdForInstrument(chosenInst)
                                    selectedTuningId = targetTuning
                                    val tPreset = catalog.tunings.find { it.id == targetTuning }
                                    guitarInstrument = if (chosenInst == "classical") {
                                        audioEngine.setGuitarTimbreMode(1)
                                        InstrumentPreset.NYLON_GUITAR
                                    } else {
                                        InstrumentPreset.fromTuning(tPreset, updated.profile.preferredTimbreMode)
                                    }
                                    if (completedOnboarding && targetTab.isNotBlank()) {
                                        selectTab(targetTab)
                                    }
                                    showSplash = false
                                    splashForceFirstRun = false
                                }
                            )
                        }

                        if (BuildConfig.DEBUG && debugCrashText != null) {
                            AlertDialog(
                                onDismissRequest = {
                                    runCatching { java.io.File(filesDir, "last_debug_crash.txt").delete() }
                                    debugCrashText = null
                                },
                                title = { Text("上次运行异常崩溃堆栈（Debug）") },
                                text = {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(max = 280.dp)
                                            .verticalScroll(rememberScrollState())
                                    ) {
                                        Text(
                                            text = debugCrashText.orEmpty(),
                                            fontSize = 11.sp,
                                            color = Color(0xFFFCA5A5)
                                        )
                                    }
                                },
                                confirmButton = {
                                    TextButton(onClick = {
                                        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                        cm?.setPrimaryClip(ClipData.newPlainText("DaishuTunerCrash", debugCrashText.orEmpty()))
                                        Toast.makeText(this@MainActivity, "已复制崩溃堆栈，请发给开发者定位", Toast.LENGTH_SHORT).show()
                                    }) {
                                        Text("复制报错日志")
                                    }
                                },
                                dismissButton = {
                                    TextButton(onClick = {
                                        runCatching { java.io.File(filesDir, "last_debug_crash.txt").delete() }
                                        debugCrashText = null
                                    }) {
                                        Text("清除并关闭")
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        sessionForegroundStartMs = System.currentTimeMillis()
    }

    override fun onStop() {
        if (sessionForegroundStartMs > 0L) {
            val durSec = ((System.currentTimeMillis() - sessionForegroundStartMs) / 1000L).toInt().coerceAtLeast(0)
            if (durSec >= 1) {
                OpsTelemetryClient.trackSessionEnd(
                    activeDurationSec = durSec,
                    lastTab = currentActiveTabName,
                    tabsVisitedCount = visitedTabs.size.coerceAtLeast(1)
                )
            }
            sessionForegroundStartMs = 0L
        }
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
    isTunerForeground: Boolean = true,
    onLearnerStateChanged: (LearnerState) -> Unit,
    onTuningSelected: (String) -> Unit,
    tunerCapo: Int,
    onTunerCapoChanged: (Int) -> Unit,
    tunerA4Hz: Int,
    onTunerA4HzChanged: (Int) -> Unit,
    tunerNewStringMode: Boolean,
    onTunerNewStringModeChanged: (Boolean) -> Unit,
    tunerMode: String,
    onTunerModeChanged: (String) -> Unit,
    tunerSensitivityMode: Int,
    onTunerSensitivityModeChanged: (Int) -> Unit,
    tunerShowPitchPanel: Boolean,
    onTunerShowPitchPanelChanged: (Boolean) -> Unit,
    tunerPitchTrainMode: Boolean,
    onTunerPitchTrainModeChanged: (Boolean) -> Unit,
    tunerManuallyPaused: Boolean = false,
    onTunerManuallyPausedChanged: (Boolean) -> Unit = {},
    tunerTunedMap: MutableMap<Int, Boolean>,
    lastTunerConfigKey: String,
    onLastTunerConfigKeyChanged: (String) -> Unit,
    onCatalogSynced: (CatalogBundle) -> Unit,
    onOpenSong: (SongItem, PracticeLaunchConfig?) -> Unit,
    onCloseSong: () -> Unit,
    onSwitchTab: (String) -> Unit,
    onOpenVirtualGuitar: (InstrumentPreset, String, Int, SongItem?) -> Unit,
    onToggleGuitarOrientation: () -> Unit,
    onExitVirtualGuitar: () -> Unit,
    onJumpToTuning: (String) -> Unit,
    onOpenToolkit: () -> Unit = {},
    onOpenSubPage: (String) -> Unit = { onOpenToolkit() },
    onExecuteCompanionAction: (AiCompanionInsight) -> Unit = {},
    onReplayWelcome: () -> Unit = {}
) {
    val reloadAppContext = androidx.compose.ui.platform.LocalContext.current.applicationContext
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
            onJumpToTuning = onJumpToTuning,
            onOpenInVirtualGuitar = {
                val preset = when {
                    activeSong.instrument == "ukulele" -> InstrumentPreset.UKULELE
                    activeSong.preferNylon -> InstrumentPreset.NYLON_GUITAR
                    else -> InstrumentPreset.STEEL_GUITAR
                }
                val tId = activeSong.tuningId.ifBlank { preset.defaultTuningId }
                onCloseSong()
                onOpenVirtualGuitar(preset, tId, activeSong.capo, activeSong)
            }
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
                isLeftHanded = learnerState.profile.handedness == "left",
                capo = tunerCapo,
                onCapoChanged = onTunerCapoChanged,
                a4Hz = tunerA4Hz,
                onA4HzChanged = onTunerA4HzChanged,
                isNewStringMode = tunerNewStringMode,
                onNewStringModeChanged = onTunerNewStringModeChanged,
                mode = tunerMode,
                onModeChanged = onTunerModeChanged,
                sensitivityMode = tunerSensitivityMode,
                onSensitivityModeChanged = onTunerSensitivityModeChanged,
                showPitchTracePanel = tunerShowPitchPanel,
                onShowPitchTracePanelChanged = onTunerShowPitchPanelChanged,
                pitchTrainMode = tunerPitchTrainMode,
                onPitchTrainModeChanged = onTunerPitchTrainModeChanged,
                userManuallyPaused = tunerManuallyPaused,
                onUserManuallyPausedChanged = onTunerManuallyPausedChanged,
                tunedMap = tunerTunedMap,
                lastConfigKey = lastTunerConfigKey,
                onConfigKeyChanged = onLastTunerConfigKeyChanged,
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
                onTuningsReloaded = {
                    onCatalogSynced(CatalogRepository.loadCatalog(reloadAppContext))
                },
                isActiveForeground = isTunerForeground,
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
                isLeftHanded = learnerState.profile.handedness == "left",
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
                },
                onRecordVirtualPractice = { songId, songTitle, hitRate, bestCombo, durSec ->
                    onLearnerStateChanged(
                        learnerRepo.recordVirtualGuitarPractice(
                            songId = songId,
                            songTitle = songTitle,
                            hitRatePercent = hitRate,
                            bestCombo = bestCombo,
                            durationSec = durSec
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
                onOpenSongWithConfig = { song, cfg -> onOpenSong(song, cfg) },
                onOpenSongInVirtualGuitar = { song ->
                    val preset = when {
                        song.instrument == "ukulele" -> InstrumentPreset.UKULELE
                        song.preferNylon -> InstrumentPreset.NYLON_GUITAR
                        else -> InstrumentPreset.STEEL_GUITAR
                    }
                    val tId = song.tuningId.ifBlank { preset.defaultTuningId }
                    onOpenVirtualGuitar(preset, tId, song.capo, song)
                }
            )

            "me" -> ProfileScreen(
                spec = spec,
                catalog = catalog,
                learnerState = learnerState,
                learnerRepo = learnerRepo,
                audioEngine = audioEngine,
                onLearnerStateChanged = onLearnerStateChanged,
                onCatalogChanged = onCatalogSynced,
                onOpenSongWithConfig = { song, cfg -> onOpenSong(song, cfg) },
                onReplayWelcome = onReplayWelcome,
                onBack = { onSwitchTab("tuner") },
                isRootTab = true,
                songs = catalog.songs,
                onOpenToolkit = onOpenToolkit,
                onOpenSubPage = onOpenSubPage,
                onExecuteCompanionAction = onExecuteCompanionAction
            )
        }
    }
}

private fun tuningIdForInstrument(instrument: String): String {
    return when (instrument) {
        "ukulele" -> "ukulele_standard"
        "bass" -> "bass_standard_4"
        else -> "guitar_standard"
    }
}

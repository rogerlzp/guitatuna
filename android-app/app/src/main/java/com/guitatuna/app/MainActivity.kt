package com.guitatuna.app

import android.os.Bundle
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.guitatuna.app.core.AndroidGuitarAudioEngine
import com.guitatuna.app.data.CatalogRepository
import com.guitatuna.app.data.SongItem
import com.guitatuna.app.ui.rememberResponsiveSpec
import com.guitatuna.app.ui.screens.LibraryScreen
import com.guitatuna.app.ui.screens.SongDetailScreen
import com.guitatuna.app.ui.screens.ToolkitScreen
import com.guitatuna.app.ui.screens.TunerScreen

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

    private lateinit var audioEngine: AndroidGuitarAudioEngine

    override fun onCreate(savedInstanceState: Bundle?) {
        // 全面兼容 Android 7.0 ~ Android 15 沉浸式挖孔屏与手势导航栏安全边距
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.parseColor("#0B0F17")),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.parseColor("#0F1522"))
        )
        super.onCreate(savedInstanceState)

        audioEngine = AndroidGuitarAudioEngine()
        val initialCatalog = CatalogRepository.loadCatalog(this)

        val navTabs = listOf(
            Triple("tuner", "🎯", "智能调音"),
            Triple("library", "📚", "全能曲库"),
            Triple("toolkit", "⏱️", "节拍和弦")
        )

        setContent {
            MaterialTheme(colorScheme = GuitaDarkColorScheme) {
                val spec = rememberResponsiveSpec()
                var catalog by remember { mutableStateOf(initialCatalog) }
                var currentTab by remember { mutableStateOf("tuner") }
                var selectedTuningId by remember { mutableStateOf("guitar_standard") }
                var activeSong by remember { mutableStateOf<SongItem?>(null) }

                BackHandler(enabled = activeSong != null) {
                    activeSong = null
                }

                Surface(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xFF0B0F17))
                        .statusBarsPadding()
                        .navigationBarsPadding(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    if (spec.useSideRail) {
                        // 折叠屏展开态 / 平板 / 横屏模式：自动切换为左侧 NavigationRail 释放纵向高度
                        Row(modifier = Modifier.fillMaxSize()) {
                            if (activeSong == null) {
                                NavigationRail(
                                    containerColor = Color(0xFF0F1522),
                                    modifier = Modifier.fillMaxHeight()
                                ) {
                                    navTabs.forEach { (tabKey, iconTxt, title) ->
                                        NavigationRailItem(
                                            selected = currentTab == tabKey,
                                            onClick = { currentTab = tabKey },
                                            icon = { Text(iconTxt, fontSize = 18.sp) },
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
                                    currentTab = currentTab,
                                    catalog = catalog,
                                    selectedTuningId = selectedTuningId,
                                    audioEngine = audioEngine,
                                    onTuningSelected = { selectedTuningId = it },
                                    onCatalogSynced = { catalog = it },
                                    onOpenSong = { activeSong = it },
                                    onCloseSong = { activeSong = null },
                                    onJumpToTuning = { targetTuning ->
                                        selectedTuningId = targetTuning
                                        activeSong = null
                                        currentTab = "tuner"
                                    }
                                )
                            }
                        }
                    } else {
                        // 紧凑小屏与常规竖屏手机模式：底部 NavigationBar
                        Scaffold(
                            containerColor = Color(0xFF0B0F17),
                            bottomBar = {
                                if (activeSong == null) {
                                    NavigationBar(
                                        containerColor = Color(0xFF0F1522),
                                        tonalElevation = 0.dp
                                    ) {
                                        navTabs.forEach { (tabKey, iconTxt, title) ->
                                            NavigationBarItem(
                                                selected = currentTab == tabKey,
                                                onClick = { currentTab = tabKey },
                                                icon = { Text(iconTxt, fontSize = 16.sp) },
                                                label = {
                                                    Text(
                                                        text = title,
                                                        fontSize = 12.sp,
                                                        fontWeight = if (currentTab == tabKey) FontWeight.ExtraBold else FontWeight.Medium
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
                                    currentTab = currentTab,
                                    catalog = catalog,
                                    selectedTuningId = selectedTuningId,
                                    audioEngine = audioEngine,
                                    onTuningSelected = { selectedTuningId = it },
                                    onCatalogSynced = { catalog = it },
                                    onOpenSong = { activeSong = it },
                                    onCloseSong = { activeSong = null },
                                    onJumpToTuning = { targetTuning ->
                                        selectedTuningId = targetTuning
                                        activeSong = null
                                        currentTab = "tuner"
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        if (::audioEngine.isInitialized) {
            audioEngine.shutdown()
        }
        super.onDestroy()
    }
}

@androidx.compose.runtime.Composable
private fun MainContentStage(
    spec: com.guitatuna.app.ui.ResponsiveSpec,
    activeSong: SongItem?,
    currentTab: String,
    catalog: com.guitatuna.app.data.CatalogBundle,
    selectedTuningId: String,
    audioEngine: AndroidGuitarAudioEngine,
    onTuningSelected: (String) -> Unit,
    onCatalogSynced: (com.guitatuna.app.data.CatalogBundle) -> Unit,
    onOpenSong: (SongItem) -> Unit,
    onCloseSong: () -> Unit,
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
                onOpenSong = onOpenSong
            )

            "library" -> LibraryScreen(
                spec = spec,
                songs = catalog.songs,
                chords = catalog.chords,
                audioEngine = audioEngine,
                onCatalogSynced = onCatalogSynced,
                onOpenSong = onOpenSong
            )

            "toolkit" -> ToolkitScreen(
                spec = spec,
                chords = catalog.chords,
                audioEngine = audioEngine
            )
        }
    }
}

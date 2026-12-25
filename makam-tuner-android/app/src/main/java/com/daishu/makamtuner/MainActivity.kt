package com.daishu.makamtuner

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.daishu.makamtuner.billing.MakamBillingManager
import com.daishu.makamtuner.core.MakamAudioIo
import com.daishu.makamtuner.core.MakamIntonationProfileStore
import com.daishu.makamtuner.core.MakamTheoryCatalog
import com.daishu.makamtuner.telemetry.MakamTelemetryClient
import com.daishu.makamtuner.ui.LuthierPalette
import com.daishu.makamtuner.ui.LuthierTabGlyph
import com.daishu.makamtuner.ui.MakamPaywallDialog
import com.daishu.makamtuner.ui.MakamPlayScreen
import com.daishu.makamtuner.ui.MakamScalesScreen
import com.daishu.makamtuner.ui.MakamSettingsScreen
import com.daishu.makamtuner.ui.MakamTunerScreen
import com.daishu.makamtuner.ui.MakamUsulScreen

private val MakamDarkColorScheme = darkColorScheme(
    primary = LuthierPalette.BrassGold,
    secondary = LuthierPalette.JadeInTune,
    tertiary = LuthierPalette.LacquerDanger,
    background = LuthierPalette.WalnutBg,
    surface = LuthierPalette.WalnutCard,
    onPrimary = LuthierPalette.BrassInk,
    onBackground = LuthierPalette.ParchmentPrimary,
    onSurface = LuthierPalette.ParchmentPrimary
)

class MainActivity : ComponentActivity() {

    private lateinit var audioIo: MakamAudioIo
    private lateinit var billingManager: MakamBillingManager

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.parseColor("#1A100A")),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.parseColor("#23150D"))
        )
        super.onCreate(savedInstanceState)

        MakamTelemetryClient.init(this)
        MakamTelemetryClient.track("app_launch", mapOf("cold_start" to true))

        audioIo = MakamAudioIo()
        billingManager = MakamBillingManager(this)
        billingManager.startConnection()

        setContent {
            MaterialTheme(colorScheme = MakamDarkColorScheme) {
                var currentTab by rememberSaveable { mutableStateOf("tuner") }

                // Hoisted Tuner Session State (survives Tab switches & config changes to prevent wrong-target tuning)
                var selectedPresetId by rememberSaveable {
                    mutableStateOf(MakamTheoryCatalog.TUNING_PRESETS.first().id)
                }
                var a4Hz by rememberSaveable { mutableIntStateOf(440) }
                var kararTranspose by rememberSaveable { mutableIntStateOf(0) }
                var customCentOffset by rememberSaveable { mutableIntStateOf(0) }
                var solfegeFirst by rememberSaveable { mutableStateOf(true) }
                var tunerMode by rememberSaveable { mutableStateOf("auto") }
                var isNewStringMode by rememberSaveable { mutableStateOf(false) }
                var lockedCourseIndex by rememberSaveable { mutableIntStateOf(1) }
                var activeIntonationProfile by remember {
                    mutableStateOf(MakamIntonationProfileStore.loadActiveProfile(this@MainActivity))
                }

                val entitlement by billingManager.entitlement.collectAsState()
                val billingUiState by billingManager.uiState.collectAsState()
                var paywallSource by remember { mutableStateOf<String?>(null) }

                val tabs = listOf(
                    "tuner" to stringResource(R.string.tab_tuner),
                    "play" to stringResource(R.string.tab_play),
                    "scales" to stringResource(R.string.tab_scales),
                    "usul" to stringResource(R.string.tab_usul),
                    "settings" to stringResource(R.string.tab_settings)
                )

                Surface(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(LuthierPalette.WalnutBg)
                        .statusBarsPadding()
                        .navigationBarsPadding(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        Scaffold(
                            containerColor = LuthierPalette.WalnutBg,
                            bottomBar = {
                                NavigationBar(
                                    containerColor = LuthierPalette.WalnutBar,
                                    tonalElevation = 0.dp
                                ) {
                                    tabs.forEach { (key, title) ->
                                        val isSelected = currentTab == key
                                        NavigationBarItem(
                                            selected = isSelected,
                                            onClick = {
                                                audioIo.stopMicCapture()
                                                audioIo.stopDrone()
                                                audioIo.stopRepeatPluck()
                                                audioIo.stopUsulMetronome()
                                                audioIo.stopMelodyDemo()
                                                currentTab = key
                                            },
                                            icon = {
                                                LuthierTabGlyph(
                                                    tabKey = key,
                                                    tint = if (isSelected) LuthierPalette.BrassLight else LuthierPalette.ParchmentMuted,
                                                    modifier = Modifier.semantics { contentDescription = "" }
                                                )
                                            },
                                            label = {
                                                Text(
                                                    text = title,
                                                    fontSize = 11.sp,
                                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                                    maxLines = 1
                                                )
                                            },
                                            colors = NavigationBarItemDefaults.colors(
                                                selectedIconColor = LuthierPalette.BrassLight,
                                                unselectedIconColor = LuthierPalette.ParchmentMuted,
                                                selectedTextColor = LuthierPalette.BrassLight,
                                                unselectedTextColor = LuthierPalette.ParchmentMuted,
                                                indicatorColor = LuthierPalette.BrassTint
                                            )
                                        )
                                    }
                                }
                            }
                        ) { innerPadding ->
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(innerPadding)
                            ) {
                                // Top Brand Header (compact so the tuner dial owns the viewport)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(LuthierPalette.WalnutBg)
                                        .padding(horizontal = 16.dp, vertical = 5.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = stringResource(R.string.app_name),
                                            color = LuthierPalette.ParchmentPrimary,
                                            fontSize = 16.sp,
                                            fontWeight = FontWeight.ExtraBold
                                        )
                                        if (entitlement.isPro) {
                                            Text(
                                                text = stringResource(R.string.badge_pro),
                                                color = LuthierPalette.BrassInk,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .background(LuthierPalette.BrassGold)
                                                    .padding(horizontal = 6.dp, vertical = 1.dp)
                                            )
                                        }
                                    }
                                    Text(
                                        text = stringResource(R.string.brand_subtitle),
                                        color = LuthierPalette.ParchmentMuted,
                                        fontSize = 11.sp
                                    )
                                }

                                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                                    when (currentTab) {
                                        "tuner" -> MakamTunerScreen(
                                            audioIo = audioIo,
                                            entitlement = entitlement,
                                            selectedPresetId = selectedPresetId,
                                            onSelectPreset = { selectedPresetId = it },
                                            a4Hz = a4Hz,
                                            onA4HzChange = { a4Hz = it },
                                            kararTranspose = kararTranspose,
                                            onKararTransposeChange = { kararTranspose = it },
                                            customCentOffset = customCentOffset,
                                            onCustomCentOffsetChange = { customCentOffset = it },
                                            solfegeFirst = solfegeFirst,
                                            onSolfegeFirstChange = { solfegeFirst = it },
                                            mode = tunerMode,
                                            onModeChange = { tunerMode = it },
                                            isNewStringMode = isNewStringMode,
                                            onNewStringModeChange = { isNewStringMode = it },
                                            lockedCourseIndex = lockedCourseIndex,
                                            onLockedCourseIndexChange = { lockedCourseIndex = it },
                                            onOpenPaywall = {
                                                billingManager.clearStatusMessage()
                                                paywallSource = it
                                            }
                                        )
                                        "play" -> MakamPlayScreen(
                                            audioIo = audioIo,
                                            entitlement = entitlement,
                                            onOpenPaywall = {
                                                billingManager.clearStatusMessage()
                                                paywallSource = it
                                            }
                                        )
                                        "scales" -> MakamScalesScreen(
                                            audioIo = audioIo,
                                            entitlement = entitlement,
                                            onOpenPaywall = {
                                                billingManager.clearStatusMessage()
                                                paywallSource = it
                                            },
                                            intonationProfile = activeIntonationProfile,
                                            onIntonationProfileChange = { next ->
                                                activeIntonationProfile = next
                                                MakamIntonationProfileStore.saveActiveProfile(this@MainActivity, next)
                                            }
                                        )
                                        "usul" -> MakamUsulScreen(
                                            audioIo = audioIo,
                                            entitlement = entitlement,
                                            onOpenPaywall = {
                                                billingManager.clearStatusMessage()
                                                paywallSource = it
                                            }
                                        )
                                        else -> MakamSettingsScreen(
                                            entitlement = entitlement,
                                            billingUiState = billingUiState,
                                            onOpenPaywall = {
                                                billingManager.clearStatusMessage()
                                                paywallSource = it
                                            },
                                            onRestorePurchases = { billingManager.restorePurchases() },
                                            onDebugProOverride = { billingManager.setDebugProOverride(it) },
                                            intonationProfile = activeIntonationProfile,
                                            onResetIntonationToTheory = {
                                                activeIntonationProfile = MakamIntonationProfileStore.resetToTheoryGrid(this@MainActivity)
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        if (paywallSource != null) {
                            MakamPaywallDialog(
                                source = paywallSource!!,
                                entitlement = entitlement,
                                billingUiState = billingUiState,
                                onPurchase = { product ->
                                    billingManager.launchPurchase(this@MainActivity, product)
                                },
                                onRestorePurchases = { billingManager.restorePurchases() },
                                onDismiss = {
                                    billingManager.clearStatusMessage()
                                    paywallSource = null
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onStop() {
        if (::audioIo.isInitialized) {
            audioIo.stopMicCapture()
            audioIo.stopDrone()
            audioIo.stopRepeatPluck()
            audioIo.stopUsulMetronome()
            audioIo.stopMelodyDemo()
        }
        super.onStop()
    }

    override fun onDestroy() {
        if (::billingManager.isInitialized) billingManager.release()
        if (::audioIo.isInitialized) audioIo.release()
        super.onDestroy()
    }
}

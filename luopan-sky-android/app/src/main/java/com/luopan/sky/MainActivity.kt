package com.luopan.sky

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.luopan.sky.project.ProjectStore
import com.luopan.sky.project.defaultHouseName
import com.luopan.sky.project.nextSuggestedRoomLabel
import com.luopan.sky.ui.CaptureLocationTriple
import com.luopan.sky.ui.CaptureScreen
import com.luopan.sky.ui.CaptureSetupParams
import com.luopan.sky.ui.ConsentScreen
import com.luopan.sky.ui.HouseSummaryScreen
import com.luopan.sky.ui.ProjectListScreen
import com.luopan.sky.ui.ResultScreen
import com.luopan.sky.ui.SetupScreen
import com.luopan.sky.ui.SkyBg
import com.luopan.sky.ui.SkyMuted
import com.luopan.sky.ui.SkyTheme
import com.luopan.sky.ui.SkyWarm
import com.luopan.sky.ui.captureLocationFromPrefs
import com.luopan.sky.ui.saveCaptureLocationToPrefs
import java.util.TimeZone
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private const val PREFS_NAME = "sky_beta_prefs"
private const val KEY_CONSENT = "consent_accepted"

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val store = ProjectStore(applicationContext)
        val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val consentAccepted = prefs.getBoolean(KEY_CONSENT, false)
        setContent {
            SkyTheme {
                Surface(modifier = Modifier.fillMaxSize().systemBarsPadding(), color = SkyBg) {
                    SkyAppNav(
                        store = store,
                        initialConsent = consentAccepted,
                        prefs = prefs,
                        activity = this,
                    )
                }
            }
        }
    }
}

enum class MainTab {
    MEASURE,
    ARCHIVE,
}

private sealed interface DetailRoute {
    data class Result(val projectId: String) : DetailRoute
    data class HouseSummary(val houseId: String) : DetailRoute
    data class SetupManual(
        val houseId: String = "",
        val houseName: String = "",
        val roomLabel: String = "",
    ) : DetailRoute
}

@Composable
private fun SkyAppNav(
    store: ProjectStore,
    initialConsent: Boolean,
    prefs: android.content.SharedPreferences,
    activity: ComponentActivity,
) {
    var consentDone by remember { mutableStateOf(initialConsent) }
    var currentTab by rememberSaveable { mutableStateOf(MainTab.MEASURE) }
    val detailStack = remember { mutableStateListOf<DetailRoute>() }

    var location by remember { mutableStateOf(captureLocationFromPrefs(prefs)) }
    val tzOffsetMinutes = remember {
        TimeZone.getDefault().getOffset(System.currentTimeMillis()) / 60_000
    }
    var activeHouseId by rememberSaveable { mutableStateOf("") }
    var activeHouseName by rememberSaveable { mutableStateOf("") }

    fun freshNewHouseSetup(): CaptureSetupParams = CaptureSetupParams(
        floor = 5,
        windowKind = "window",
        latDeg = location.latDeg,
        lonDeg = location.lonDeg,
        cityLabel = location.cityLabel,
        tzOffsetMinutes = tzOffsetMinutes,
        overhang = null,
        houseId = "",
        houseName = "",
        roomLabel = "客厅阳台",
        sessionNonce = System.nanoTime(),
    )

    fun nextCaptureSetupForHouse(
        houseId: String,
        houseName: String,
        floorOverride: Int? = null,
        roomOverride: String? = null,
    ): CaptureSetupParams {
        if (houseId.isBlank()) return freshNewHouseSetup()
        val existing = store.listHouseProjects(houseId)
        val resolvedName = houseName.ifBlank {
            existing.firstOrNull { it.houseName.isNotBlank() }?.houseName
                ?: defaultHouseName(System.currentTimeMillis(), location.cityLabel)
        }
        val suggestedRoom = roomOverride?.takeIf { it.isNotBlank() }
            ?: nextSuggestedRoomLabel(existing.mapNotNull { it.roomLabel.takeIf { lbl -> lbl.isNotBlank() } })
        val floor = floorOverride ?: existing.lastOrNull()?.floor ?: 5
        return CaptureSetupParams(
            floor = floor,
            windowKind = "window",
            latDeg = location.latDeg,
            lonDeg = location.lonDeg,
            cityLabel = location.cityLabel,
            tzOffsetMinutes = tzOffsetMinutes,
            overhang = null,
            houseId = houseId,
            houseName = resolvedName,
            roomLabel = suggestedRoom,
            sessionNonce = System.nanoTime(),
        )
    }

    var captureSetup by remember { mutableStateOf(freshNewHouseSetup()) }

    fun persistLocation(lat: Double, lon: Double, city: String) {
        val roundedLat = (kotlin.math.round(lat * 100.0) / 100.0)
        val roundedLon = (kotlin.math.round(lon * 100.0) / 100.0)
        location = CaptureLocationTriple(roundedLat, roundedLon, city)
        saveCaptureLocationToPrefs(prefs, roundedLat, roundedLon, city)
        captureSetup = captureSetup.copy(latDeg = roundedLat, lonDeg = roundedLon, cityLabel = city)
    }

    LaunchedEffect(consentDone) {
        if (!consentDone) return@LaunchedEffect
        val granted = ContextCompat.checkSelfPermission(
            activity,
            Manifest.permission.ACCESS_COARSE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) return@LaunchedEffect
        refreshCoarseLocationSilently(activity) { lat, lon ->
            persistLocation(lat, lon, "")
        }
    }

    if (!consentDone) {
        ConsentScreen(
            onAccept = {
                prefs.edit().putBoolean(KEY_CONSENT, true).apply()
                consentDone = true
                val granted = ContextCompat.checkSelfPermission(
                    activity,
                    Manifest.permission.ACCESS_COARSE_LOCATION,
                ) == PackageManager.PERMISSION_GRANTED
                if (granted) {
                    refreshCoarseLocationSilently(activity) { lat, lon ->
                        persistLocation(lat, lon, "")
                    }
                }
            },
        )
        return
    }

    val topDetail = detailStack.lastOrNull()
    if (topDetail != null) {
        when (topDetail) {
            is DetailRoute.Result -> ResultScreen(
                projectId = topDetail.projectId,
                store = store,
                onBack = {
                    if (detailStack.isNotEmpty()) detailStack.removeAt(detailStack.lastIndex)
                },
                onNextWindow = { p ->
                    val hId = p.houseId.ifBlank { p.id }
                    val hName = p.houseName.ifBlank { defaultHouseName(p.createdAtUtcMs, p.cityLabel) }
                    if (p.houseId.isBlank() || p.houseName.isBlank()) {
                        store.saveProject(
                            p.copy(
                                houseId = hId,
                                houseName = hName,
                                roomLabel = p.roomLabel.ifBlank { "客厅阳台" },
                            ),
                        )
                    }
                    activeHouseId = hId
                    activeHouseName = hName
                    captureSetup = nextCaptureSetupForHouse(hId, hName, floorOverride = p.floor)
                    detailStack.clear()
                    currentTab = MainTab.MEASURE
                },
                onRetake = { p ->
                    val hId = p.houseId.ifBlank { activeHouseId }
                    val hName = p.houseName.ifBlank { activeHouseName }
                    val preservedKind = when (p.sceneType) {
                        com.luopan.sky.engine.SCENE_OUTDOOR_OPEN -> "open"
                        com.luopan.sky.engine.SCENE_OUTDOOR_BALCONY -> "balcony"
                        com.luopan.sky.engine.SCENE_INDOOR_BAY -> "bay"
                        else -> p.windowKind
                    }
                    captureSetup = if (hId.isNotBlank()) {
                        nextCaptureSetupForHouse(
                            houseId = hId,
                            houseName = hName,
                            floorOverride = p.floor,
                            roomOverride = p.roomLabel.ifBlank { "客厅阳台" },
                        ).copy(windowKind = preservedKind, overhang = p.overhang)
                    } else {
                        freshNewHouseSetup().copy(
                            floor = p.floor,
                            roomLabel = p.roomLabel.ifBlank { "客厅阳台" },
                            windowKind = preservedKind,
                            overhang = p.overhang,
                        )
                    }
                    detailStack.clear()
                    currentTab = MainTab.MEASURE
                },
                onOpenHouse = { hId ->
                    val prev = if (detailStack.size >= 2) detailStack[detailStack.size - 2] else null
                    if (prev is DetailRoute.HouseSummary && prev.houseId == hId) {
                        detailStack.removeAt(detailStack.lastIndex)
                    } else {
                        detailStack.add(DetailRoute.HouseSummary(hId))
                    }
                },
                onHistory = {
                    detailStack.clear()
                    currentTab = MainTab.ARCHIVE
                },
            )
            is DetailRoute.HouseSummary -> HouseSummaryScreen(
                houseId = topDetail.houseId,
                store = store,
                onBack = {
                    if (detailStack.isNotEmpty()) detailStack.removeAt(detailStack.lastIndex)
                },
                onAddWindow = { hId, hName, floor ->
                    activeHouseId = hId
                    activeHouseName = hName
                    captureSetup = nextCaptureSetupForHouse(hId, hName, floorOverride = floor)
                    detailStack.clear()
                    currentTab = MainTab.MEASURE
                },
                onOpenWindow = { pid ->
                    detailStack.add(DetailRoute.Result(pid))
                },
            )
            is DetailRoute.SetupManual -> SetupScreen(
                store = store,
                latDeg = location.latDeg,
                lonDeg = location.lonDeg,
                cityLabel = location.cityLabel,
                houseId = topDetail.houseId,
                houseName = topDetail.houseName,
                roomLabel = topDetail.roomLabel,
                onLocationChange = { lat, lon, city -> persistLocation(lat, lon, city) },
                onBackToCapture = {
                    if (detailStack.isNotEmpty()) detailStack.removeAt(detailStack.lastIndex)
                },
                onOpenResult = { id ->
                    val p = store.loadProject(id)
                    if (p != null) {
                        activeHouseId = p.houseId.ifBlank { p.id }
                        activeHouseName = p.houseName
                    }
                    if (detailStack.isNotEmpty()) {
                        detailStack[detailStack.lastIndex] = DetailRoute.Result(id)
                    } else {
                        detailStack.add(DetailRoute.Result(id))
                    }
                },
            )
        }
        return
    }

    Scaffold(
        containerColor = SkyBg,
        bottomBar = {
            SkyBottomNavBar(
                currentTab = currentTab,
                onSelect = { tab -> currentTab = tab },
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            when (currentTab) {
                MainTab.MEASURE -> key(captureSetup.sessionNonce) {
                    CaptureScreen(
                        store = store,
                        setup = captureSetup,
                        onLocationChange = { lat, lon, city ->
                            persistLocation(lat, lon, city)
                        },
                        onHistory = { currentTab = MainTab.ARCHIVE },
                        onManualSetup = {
                            detailStack.add(
                                DetailRoute.SetupManual(
                                    houseId = captureSetup.houseId,
                                    houseName = captureSetup.houseName,
                                    roomLabel = captureSetup.roomLabel,
                                ),
                            )
                        },
                        onOpenHouse = { hId ->
                            detailStack.add(DetailRoute.HouseSummary(hId))
                        },
                        onExitApp = { activity.finish() },
                        onFinished = { id ->
                            val p = store.loadProject(id)
                            if (p != null) {
                                val hId = p.houseId.ifBlank { p.id }
                                val hName = p.houseName
                                activeHouseId = hId
                                activeHouseName = hName
                                captureSetup = nextCaptureSetupForHouse(hId, hName, floorOverride = p.floor)
                            }
                            detailStack.add(DetailRoute.Result(id))
                        },
                    )
                }
                MainTab.ARCHIVE -> ProjectListScreen(
                    store = store,
                    embeddedInTab = true,
                    onBackToCapture = { currentTab = MainTab.MEASURE },
                    onStartNewHouse = {
                        activeHouseId = ""
                        activeHouseName = ""
                        captureSetup = freshNewHouseSetup()
                        currentTab = MainTab.MEASURE
                    },
                    onManualSetup = {
                        detailStack.add(
                            DetailRoute.SetupManual(
                                houseId = activeHouseId,
                                houseName = activeHouseName,
                            ),
                        )
                    },
                    onOpenHouse = { hId ->
                        val list = store.listHouseProjects(hId)
                        activeHouseId = hId
                        activeHouseName = list.firstOrNull { it.houseName.isNotBlank() }?.houseName ?: ""
                        detailStack.add(DetailRoute.HouseSummary(hId))
                    },
                    onOpenProject = { id ->
                        detailStack.add(DetailRoute.Result(id))
                    },
                )
            }
        }
    }
}

@Composable
private fun SkyBottomNavBar(
    currentTab: MainTab,
    onSelect: (MainTab) -> Unit,
) {
    NavigationBar(containerColor = Color(0xFF141B2D)) {
        NavigationBarItem(
            selected = currentTab == MainTab.MEASURE,
            onClick = { onSelect(MainTab.MEASURE) },
            icon = { SunTargetTabIcon(color = if (currentTab == MainTab.MEASURE) SkyWarm else SkyMuted) },
            label = { Text("测日照") },
            colors = NavigationBarItemDefaults.colors(
                selectedIconColor = SkyWarm,
                selectedTextColor = SkyWarm,
                unselectedIconColor = SkyMuted,
                unselectedTextColor = SkyMuted,
                indicatorColor = Color(0xFF23304D),
            ),
        )
        NavigationBarItem(
            selected = currentTab == MainTab.ARCHIVE,
            onClick = { onSelect(MainTab.ARCHIVE) },
            icon = { ArchiveBuildingTabIcon(color = if (currentTab == MainTab.ARCHIVE) SkyWarm else SkyMuted) },
            label = { Text("看房档案") },
            colors = NavigationBarItemDefaults.colors(
                selectedIconColor = SkyWarm,
                selectedTextColor = SkyWarm,
                unselectedIconColor = SkyMuted,
                unselectedTextColor = SkyMuted,
                indicatorColor = Color(0xFF23304D),
            ),
        )
    }
}

@Composable
private fun SunTargetTabIcon(color: Color) {
    Canvas(modifier = Modifier.size(22.dp)) {
        val c = Offset(size.width / 2f, size.height / 2f)
        val r = size.minDimension * 0.24f
        drawCircle(color = color, radius = r, center = c, style = Stroke(width = 3.2f))
        val inner = size.minDimension * 0.34f
        val outer = size.minDimension * 0.46f
        for (i in 0 until 8) {
            val a = i * (PI / 4.0)
            val dx = cos(a).toFloat()
            val dy = sin(a).toFloat()
            drawLine(
                color = color,
                start = Offset(c.x + dx * inner, c.y + dy * inner),
                end = Offset(c.x + dx * outer, c.y + dy * outer),
                strokeWidth = 2.6f,
            )
        }
    }
}

@Composable
private fun ArchiveBuildingTabIcon(color: Color) {
    Canvas(modifier = Modifier.size(22.dp)) {
        val pad = size.minDimension * 0.14f
        val bw = size.width - pad * 2f
        val bh = size.height - pad * 2f
        drawRect(
            color = color,
            topLeft = Offset(pad, pad),
            size = Size(bw, bh),
            style = Stroke(width = 3f),
        )
        val col1 = pad + bw * 0.33f
        val col2 = pad + bw * 0.67f
        val row1 = pad + bh * 0.35f
        val row2 = pad + bh * 0.65f
        drawCircle(color = color, radius = 2.2f, center = Offset(col1, row1))
        drawCircle(color = color, radius = 2.2f, center = Offset(col2, row1))
        drawCircle(color = color, radius = 2.2f, center = Offset(col1, row2))
        drawCircle(color = color, radius = 2.2f, center = Offset(col2, row2))
    }
}

private fun refreshCoarseLocationSilently(
    context: Context,
    onResult: (lat: Double, lon: Double) -> Unit,
) {
    val lm = context.getSystemService(LocationManager::class.java) ?: return
    var resolved = false
    val listener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            if (resolved) return
            resolved = true
            val lat = (location.latitude * 100.0).roundToInt() / 100.0
            val lon = (location.longitude * 100.0).roundToInt() / 100.0
            onResult(lat, lon)
            try {
                lm.removeUpdates(this)
            } catch (_: Exception) {
            }
        }

        @Deprecated("Deprecated in Java")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
        override fun onProviderEnabled(provider: String) = Unit
        override fun onProviderDisabled(provider: String) = Unit
    }
    try {
        val last = lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
            ?: lm.getLastKnownLocation(LocationManager.PASSIVE_PROVIDER)
        if (last != null) {
            listener.onLocationChanged(last)
            return
        }
        if (lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
            lm.requestLocationUpdates(
                LocationManager.NETWORK_PROVIDER,
                0L,
                0f,
                listener,
                Looper.getMainLooper(),
            )
            android.os.Handler(Looper.getMainLooper()).postDelayed({
                try {
                    lm.removeUpdates(listener)
                } catch (_: Exception) {
                }
            }, 5_000L)
        }
    } catch (_: SecurityException) {
    }
}

package com.luopan.sky.ui

import android.Manifest
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Looper
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.luopan.sky.engine.CHINA_CITY_PRESETS
import com.luopan.sky.engine.COL_STATE_OPEN_CLEAR
import com.luopan.sky.engine.PanoConfig
import com.luopan.sky.engine.SCENE_INDOOR_BAY
import com.luopan.sky.engine.SCENE_INDOOR_WINDOW
import com.luopan.sky.engine.SCENE_OUTDOOR_BALCONY
import com.luopan.sky.engine.SCENE_OUTDOOR_OPEN
import com.luopan.sky.engine.defaultEvalRefPlane
import com.luopan.sky.engine.deriveColStates
import com.luopan.sky.engine.panoConfigForScene
import com.luopan.sky.project.AnchorRecord
import com.luopan.sky.project.ManualBuilding
import com.luopan.sky.project.OverhangRecord
import com.luopan.sky.project.ProjectStore
import com.luopan.sky.project.SkyCaptureProject
import com.luopan.sky.project.defaultHouseName
import com.luopan.sky.project.skylineColsFromManualBuildings
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.TimeZone
import kotlin.math.roundToInt

private const val PREFS_NAME = "sky_beta_prefs"
private const val KEY_LAT = "lat_deg"
private const val KEY_LON = "lon_deg"
private const val KEY_CITY = "city_label"
private const val DEFAULT_LAT = 39.9
private const val DEFAULT_LON = 116.4
private const val DEFAULT_CITY = "北京"

data class CaptureSetupParams(
    val floor: Int,
    val windowKind: String,
    val latDeg: Double,
    val lonDeg: Double,
    val cityLabel: String,
    val tzOffsetMinutes: Int,
    val overhang: OverhangRecord?,
    val houseId: String = "",
    val houseName: String = "",
    val roomLabel: String = "",
    val sessionNonce: Long = 0L,
)

fun captureLocationFromPrefs(prefs: SharedPreferences): CaptureLocationTriple =
    CaptureLocationTriple(
        latDeg = prefs.getFloat(KEY_LAT, DEFAULT_LAT.toFloat()).toDouble(),
        lonDeg = prefs.getFloat(KEY_LON, DEFAULT_LON.toFloat()).toDouble(),
        cityLabel = prefs.getString(KEY_CITY, DEFAULT_CITY) ?: DEFAULT_CITY,
    )

fun saveCaptureLocationToPrefs(prefs: SharedPreferences, latDeg: Double, lonDeg: Double, cityLabel: String) {
    prefs.edit()
        .putFloat(KEY_LAT, latDeg.toFloat())
        .putFloat(KEY_LON, lonDeg.toFloat())
        .putString(KEY_CITY, cityLabel)
        .apply()
}

data class CaptureLocationTriple(
    val latDeg: Double,
    val lonDeg: Double,
    val cityLabel: String,
)

private data class EditableBuilding(
    var azCenterDeg: Double,
    var floors: Int,
    var heightM: Double,
    var widthM: Double,
    var distanceM: Double,
    var label: String,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SetupScreen(
    store: ProjectStore,
    latDeg: Double,
    lonDeg: Double,
    cityLabel: String,
    houseId: String = "",
    houseName: String = "",
    roomLabel: String = "",
    onLocationChange: (Double, Double, String) -> Unit,
    onBackToCapture: () -> Unit,
    onOpenResult: (String) -> Unit,
) {
    BackHandler { onBackToCapture() }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var floor by remember { mutableIntStateOf(5) }
    var windowKind by remember { mutableStateOf("window") }
    var windowAzDeg by remember { mutableStateOf(180.0) }
    var oppositeFloors by remember { mutableIntStateOf(18) }
    var distanceM by remember { mutableStateOf(45.0) }
    var advancedOpen by remember { mutableStateOf(false) }
    var showCityPicker by remember { mutableStateOf(false) }

    var localLat by remember(latDeg) { mutableStateOf(latDeg) }
    var localLon by remember(lonDeg) { mutableStateOf(lonDeg) }
    var localCity by remember(cityLabel) { mutableStateOf(cityLabel) }

    var overhangEnabled by remember { mutableStateOf(false) }
    var overhangDepth by remember { mutableStateOf("1.2") }
    var overhangHeight by remember { mutableStateOf("1.4") }
    var latText by remember { mutableStateOf(latDeg.toString()) }
    var lonText by remember { mutableStateOf(lonDeg.toString()) }
    var retryLocate by remember { mutableStateOf(false) }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) retryLocate = true
    }

    val buildings = remember {
        mutableStateListOf(
            EditableBuilding(180.0, 18, 54.0, 40.0, 45.0, "对面楼 A"),
        )
    }

    val tzOffsetMinutes = remember {
        TimeZone.getDefault().getOffset(System.currentTimeMillis()) / 60_000
    }

    val locationManager = remember { context.getSystemService(LocationManager::class.java) }

    fun roundedStorageCoord(v: Double): Double = (kotlin.math.round(v * 100.0) / 100.0)

    fun applyCoords(lat: Double, lon: Double, city: String) {
        val rLat = roundedStorageCoord(lat)
        val rLon = roundedStorageCoord(lon)
        localLat = rLat
        localLon = rLon
        localCity = city
        latText = rLat.toString()
        lonText = rLon.toString()
        onLocationChange(rLat, rLon, city)
    }

    fun tryLocate() {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            locationPermissionLauncher.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
            return
        }
        var resolved = false
        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                if (resolved) return
                resolved = true
                applyCoords(location.latitude, location.longitude, "")
                try {
                    locationManager?.removeUpdates(this)
                } catch (_: Exception) {
                }
            }

            @Deprecated("Deprecated in Java")
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
            override fun onProviderEnabled(provider: String) = Unit
            override fun onProviderDisabled(provider: String) = Unit
        }
        try {
            val last = locationManager?.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
                ?: locationManager?.getLastKnownLocation(LocationManager.PASSIVE_PROVIDER)
            if (last != null) {
                listener.onLocationChanged(last)
                return
            }
            if (locationManager?.isProviderEnabled(LocationManager.NETWORK_PROVIDER) == true) {
                locationManager.requestLocationUpdates(
                    LocationManager.NETWORK_PROVIDER,
                    0L,
                    0f,
                    listener,
                    Looper.getMainLooper(),
                )
            }
        } catch (_: SecurityException) {
        }
        scope.launch {
            delay(8_000)
            if (!resolved) {
                try {
                    locationManager?.removeUpdates(listener)
                } catch (_: Exception) {
                }
            }
        }
    }

    androidx.compose.runtime.LaunchedEffect(retryLocate) {
        if (retryLocate) {
            retryLocate = false
            tryLocate()
        }
    }

    fun parseOverhang(): OverhangRecord? {
        if (!overhangEnabled) return null
        val d = overhangDepth.toDoubleOrNull() ?: return null
        val h = overhangHeight.toDoubleOrNull() ?: return null
        return OverhangRecord(depthM = d, heightAboveM = h)
    }

    fun syncPrimaryBuilding() {
        if (buildings.isEmpty()) return
        buildings[0] = buildings[0].copy(
            azCenterDeg = windowAzDeg,
            floors = oppositeFloors,
            heightM = oppositeFloors * 3.0,
            distanceM = distanceM,
        )
    }

    if (showCityPicker) {
        CityQuickPickDialog(
            currentLabel = localCity,
            onDismiss = { showCityPicker = false },
            onPickCity = { index ->
                val preset = CHINA_CITY_PRESETS[index]
                applyCoords(preset.latDeg, preset.lonDeg, preset.name)
                showCityPicker = false
            },
            onTryLocate = {
                showCityPicker = false
                tryLocate()
            },
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedButton(onClick = onBackToCapture) { Text("回去拍窗") }
            TextButton(onClick = { showCityPicker = true }) {
                Text("${localCity.ifBlank { "选城市" }} ▾", color = SkyWarm)
            }
        }

        Text("不用拍照，先粗算一版", style = MaterialTheme.typography.headlineSmall, color = SkyWarm)

        Text("我住几楼", style = MaterialTheme.typography.titleMedium)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = { if (floor > 1) floor-- }) { Text("－") }
            Text(text = "${floor} 楼", style = MaterialTheme.typography.titleLarge)
            OutlinedButton(onClick = { if (floor < 60) floor++ }) { Text("＋") }
        }

        Text("窗户朝向", style = MaterialTheme.typography.titleMedium)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            listOf(
                "正北" to 0.0,
                "正东" to 90.0,
                "东南" to 135.0,
                "正南" to 180.0,
                "西南" to 225.0,
                "正西" to 270.0,
            ).forEach { (label, deg) ->
                FilterChip(
                    selected = windowAzDeg == deg,
                    onClick = {
                        windowAzDeg = deg
                        syncPrimaryBuilding()
                    },
                    label = { Text("$label ${deg.toInt()}°") },
                )
            }
        }

        Text("前方遮挡情况", style = MaterialTheme.typography.titleMedium)
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            FilterChip(
                selected = oppositeFloors == 0,
                onClick = {
                    oppositeFloors = 0
                    syncPrimaryBuilding()
                },
                label = { Text("前方开阔无高楼") },
            )
            listOf(6, 11, 18, 28, 33).forEach { f ->
                FilterChip(
                    selected = oppositeFloors == f,
                    onClick = {
                        oppositeFloors = f
                        syncPrimaryBuilding()
                    },
                    label = { Text("${f}层") },
                )
            }
        }

        if (oppositeFloors > 0) {
            Text("目测楼距", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("很近" to 25.0, "一般" to 45.0, "较宽" to 70.0).forEach { (label, dist) ->
                    FilterChip(
                        selected = distanceM == dist,
                        onClick = {
                            distanceM = dist
                            syncPrimaryBuilding()
                        },
                        label = { Text("$label ${dist.toInt()}m") },
                    )
                }
            }
        }

        Text("场景与窗型（决定室内/室外口径）", style = MaterialTheme.typography.titleMedium)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            listOf(
                "window" to "室内·普通窗",
                "bay" to "室内·飘窗/转角",
                "balcony" to "室外·阳台",
                "open" to "室外·露台/院子",
            ).forEach { (id, label) ->
                FilterChip(
                    selected = windowKind == id,
                    onClick = { windowKind = id },
                    label = { Text(label) },
                )
            }
        }

        OutlinedButton(onClick = { advancedOpen = !advancedOpen }) {
            Text(if (advancedOpen) "高级楼栋参数 ▴" else "高级楼栋参数 ▾")
        }

        if (advancedOpen) {
            ManualBuildingSection(
                windowAzDeg = windowAzDeg.toString(),
                onWindowAzChange = { v ->
                    v.toDoubleOrNull()?.let {
                        windowAzDeg = it
                        syncPrimaryBuilding()
                    }
                },
                buildings = buildings,
                onSyncDefaultBuildingAz = { deg ->
                    windowAzDeg = deg
                    syncPrimaryBuilding()
                },
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                FilterChip(
                    selected = overhangEnabled,
                    onClick = { overhangEnabled = !overhangEnabled },
                    label = { Text("挑檐遮挡") },
                )
            }
            if (overhangEnabled) {
                OutlinedTextField(
                    value = overhangDepth,
                    onValueChange = { overhangDepth = it },
                    label = { Text("挑檐深度 (m)") },
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
                OutlinedTextField(
                    value = overhangHeight,
                    onValueChange = { overhangHeight = it },
                    label = { Text("挑檐高出窗中心 (m)") },
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
            }
            OutlinedTextField(
                value = latText,
                onValueChange = {
                    latText = it
                    it.toDoubleOrNull()?.let { v -> applyCoords(v, localLon, localCity) }
                },
                label = { Text("纬度") },
                modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            )
            OutlinedTextField(
                value = lonText,
                onValueChange = {
                    lonText = it
                    it.toDoubleOrNull()?.let { v -> applyCoords(localLat, v, localCity) }
                },
                label = { Text("经度") },
                modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            )
        }

        Button(
            onClick = {
                val mappedSceneType = when (windowKind) {
                    "bay" -> SCENE_INDOOR_BAY
                    "balcony" -> SCENE_OUTDOOR_BALCONY
                    "open" -> SCENE_OUTDOOR_OPEN
                    else -> SCENE_INDOOR_WINDOW
                }
                val cfg = panoConfigForScene(mappedSceneType)
                val manualList: List<ManualBuilding>
                val cols: DoubleArray
                val colStates: ByteArray
                if (oppositeFloors == 0 && (!advancedOpen || (buildings.size == 1 && buildings[0].floors <= 0))) {
                    manualList = emptyList()
                    cols = DoubleArray(cfg.width) { 0.0 }
                    colStates = ByteArray(cfg.width) { COL_STATE_OPEN_CLEAR }
                } else {
                    if (!advancedOpen) syncPrimaryBuilding()
                    manualList = buildings.map { b ->
                        val h = if (b.heightM > 0) b.heightM else b.floors * 3.0
                        ManualBuilding(
                            azCenterDeg = b.azCenterDeg,
                            widthM = b.widthM,
                            distanceM = b.distanceM,
                            heightM = h,
                            label = b.label,
                        )
                    }
                    cols = skylineColsFromManualBuildings(manualList, floor, windowAzDeg, cfg)
                    colStates = deriveColStates(cols)
                }
                val id = store.newProjectId()
                val nowMs = System.currentTimeMillis()
                val project = SkyCaptureProject(
                    id = id,
                    projectMode = "manual",
                    createdAtUtcMs = nowMs,
                    latDeg = localLat,
                    lonDeg = localLon,
                    cityLabel = localCity,
                    tzOffsetMinutes = tzOffsetMinutes,
                    yaw0GameDeg = 0.0,
                    startAbsForwardAzDeg = windowAzDeg,
                    hfovDeg = 70.0,
                    vfovDeg = 52.0,
                    photos = emptyList(),
                    manualBuildings = manualList,
                    skylineCols = cols,
                    skylineTrees = BooleanArray(cols.size) { false },
                    anchor = AnchorRecord("manual", windowAzDeg, 3.0, false),
                    windowNormalAzDeg = windowAzDeg,
                    overhang = if (mappedSceneType == SCENE_OUTDOOR_OPEN) null else parseOverhang(),
                    sunEvents = emptyList(),
                    floor = floor,
                    oppositeFloors = oppositeFloors,
                    windowKind = windowKind,
                    houseId = houseId.ifBlank { id },
                    houseName = houseName.ifBlank { defaultHouseName(nowMs, localCity) },
                    roomLabel = roomLabel.ifBlank { "客厅阳台" },
                    colStates = colStates,
                    sceneType = mappedSceneType,
                    evalRefPlane = defaultEvalRefPlane(mappedSceneType),
                    windowNormalSource = "manual",
                    panoAzMinDeg = cfg.azMinDeg,
                    panoAzMaxDeg = cfg.azMaxDeg,
                    panoElMaxDeg = cfg.elMaxDeg,
                )
                store.saveProject(project)
                onOpenResult(id)
            },
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(containerColor = SkyWarm, contentColor = SkyOnWarm),
        ) {
            Text("生成日照结果")
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CityQuickPickDialog(
    currentLabel: String,
    onDismiss: () -> Unit,
    onPickCity: (Int) -> Unit,
    onTryLocate: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("选择城市 · 当前 ${currentLabel.ifBlank { "未选" }}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onTryLocate, modifier = Modifier.fillMaxWidth()) {
                    Text("尝试定位")
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    CHINA_CITY_PRESETS.forEachIndexed { index, preset ->
                        FilterChip(
                            selected = currentLabel == preset.name,
                            onClick = { onPickCity(index) },
                            label = { Text(preset.name) },
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("关闭") }
        },
    )
}

@Composable
private fun ManualBuildingSection(
    windowAzDeg: String,
    onWindowAzChange: (String) -> Unit,
    buildings: androidx.compose.runtime.snapshots.SnapshotStateList<EditableBuilding>,
    onSyncDefaultBuildingAz: (Double) -> Unit,
) {
    Text("精确楼栋（1–4 栋）", style = MaterialTheme.typography.titleMedium)
    OutlinedTextField(
        value = windowAzDeg,
        onValueChange = {
            onWindowAzChange(it)
            it.toDoubleOrNull()?.let(onSyncDefaultBuildingAz)
        },
        label = { Text("朝向方位角 (°)") },
        modifier = Modifier.fillMaxWidth(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
    )

    buildings.forEachIndexed { index, b ->
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(text = "楼栋 ${index + 1}", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = b.widthM.toString(),
                    onValueChange = { v -> v.toDoubleOrNull()?.let { buildings[index] = b.copy(widthM = it) } },
                    label = { Text("楼宽 (m)") },
                    modifier = Modifier.weight(1f),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
                OutlinedTextField(
                    value = b.distanceM.toString(),
                    onValueChange = { v -> v.toDoubleOrNull()?.let { buildings[index] = b.copy(distanceM = it) } },
                    label = { Text("楼间距 (m)") },
                    modifier = Modifier.weight(1f),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = b.floors.toString(),
                    onValueChange = { v ->
                        v.toIntOrNull()?.let { f ->
                            buildings[index] = b.copy(floors = f, heightM = f * 3.0)
                        }
                    },
                    label = { Text("层数") },
                    modifier = Modifier.weight(1f),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
                OutlinedTextField(
                    value = b.heightM.toString(),
                    onValueChange = { v -> v.toDoubleOrNull()?.let { buildings[index] = b.copy(heightM = it) } },
                    label = { Text("高度 (m)") },
                    modifier = Modifier.weight(1f),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
            }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(
            onClick = {
                if (buildings.size < 4) {
                    val az = windowAzDeg.toDoubleOrNull() ?: 180.0
                    buildings.add(
                        EditableBuilding(az, 12, 36.0, 35.0, 45.0, "对面楼 ${('A'.code + buildings.size).toChar()}"),
                    )
                }
            },
            enabled = buildings.size < 4,
        ) {
            Text("添加楼栋")
        }
        OutlinedButton(
            onClick = { if (buildings.size > 1) buildings.removeAt(buildings.lastIndex) },
            enabled = buildings.size > 1,
        ) {
            Text("移除最后一栋")
        }
    }
}
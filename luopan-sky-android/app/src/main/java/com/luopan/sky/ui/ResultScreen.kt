package com.luopan.sky.ui

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.luopan.sky.beta.BuildConfig
import com.luopan.sky.capture.CapturedPhotoMeta
import com.luopan.sky.engine.ALL_GLAZING_TYPES
import com.luopan.sky.engine.ALL_SCENE_TYPES
import com.luopan.sky.engine.COL_STATE_INFERRED_EDGE
import com.luopan.sky.engine.COL_STATE_OPEN_CLEAR
import com.luopan.sky.engine.GLASS_MIN_SUN_EL_DEG
import com.luopan.sky.engine.GLASS_SURFACE_INCIDENCE_DEG
import com.luopan.sky.engine.GLAZING_NONE
import com.luopan.sky.engine.INDOOR_EFFECTIVE_INCIDENCE_DEG
import com.luopan.sky.engine.INDOOR_MIN_SUN_EL_DEG
import com.luopan.sky.engine.PanoConfig
import com.luopan.sky.engine.PanoResult
import com.luopan.sky.engine.PremiseTier
import com.luopan.sky.engine.SCENE_INDOOR_WINDOW
import com.luopan.sky.engine.SCENE_OUTDOOR_BALCONY
import com.luopan.sky.engine.SCENE_OUTDOOR_OPEN
import com.luopan.sky.engine.WINDOW_AREA_PRESETS
import com.luopan.sky.engine.anchorFromMagneticRelative
import com.luopan.sky.engine.anchorFromSunClick
import com.luopan.sky.engine.cardinalDirectionText
import com.luopan.sky.engine.computeGlazingSunSummary
import com.luopan.sky.engine.defaultEvalRefPlane
import com.luopan.sky.engine.deriveColStates
import com.luopan.sky.engine.detectSkyline
import com.luopan.sky.engine.evaluateWindowAstronomicalPremise
import com.luopan.sky.engine.fillUnmeasuredSkylineEdges
import com.luopan.sky.engine.glazingLabel
import com.luopan.sky.engine.isOutdoorSouthCoverageMissing
import com.luopan.sky.engine.roundAreaToHalfSqM
import com.luopan.sky.engine.sceneCutoffs
import com.luopan.sky.engine.sceneTypeLabel
import com.luopan.sky.engine.generateHumanSummary
import com.luopan.sky.engine.skylineColsToHorizonMask
import com.luopan.sky.engine.skylineFromSegMap
import com.luopan.sky.engine.stitchPanorama
import com.luopan.sky.vision.TfliteSkySegmenter
import com.luopan.sky.engine.sunHorizontal
import com.luopan.sky.engine.vecToAzEl
import com.luopan.sky.engine.worldAxes
import com.luopan.sky.engine.wrapDeg180
import com.luopan.sky.engine.wrapDeg360
import com.luopan.sky.export.ResultRenderInput
import com.luopan.sky.engine.SeasonAnalysisBundle
import com.luopan.sky.engine.SeasonTrackBundle
import com.luopan.sky.export.StoredZipWriter
import com.luopan.sky.export.buildSeasonAnalysis
import com.luopan.sky.export.horizonMaskFromUpperCols
import com.luopan.sky.export.formatAnchorLine
import com.luopan.sky.export.formatPrivacyLocation
import com.luopan.sky.export.formatSeasonSummary
import com.luopan.sky.export.writeResultPng
import com.luopan.sky.project.AnchorRecord
import com.luopan.sky.project.DEFAULT_ROOM_LABELS
import com.luopan.sky.project.OverhangRecord
import com.luopan.sky.project.ProjectStore
import com.luopan.sky.project.SkyCaptureProject
import com.luopan.sky.project.WindowOverviewRecord
import com.luopan.sky.project.defaultHouseName
import com.luopan.sky.sensors.getDeclinationDeg
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import android.graphics.Bitmap
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt

private const val COLOR_WINTER = 0xFFFF6B35
private const val COLOR_COLD = 0xFFF7C548
private const val COLOR_SUMMER = 0xFF5B9E8E

@Composable
fun ResultScreen(
    projectId: String,
    store: ProjectStore,
    onBack: () -> Unit,
    onNextWindow: (SkyCaptureProject) -> Unit,
    onRetake: (SkyCaptureProject) -> Unit,
    onOpenHouse: (String) -> Unit,
    onHistory: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var project by remember { mutableStateOf<SkyCaptureProject?>(null) }
    val config = project?.toPanoConfig() ?: remember { PanoConfig() }
    var pano by remember { mutableStateOf<PanoResult?>(null) }
    var analysis by remember { mutableStateOf<SeasonAnalysisBundle?>(null) }
    var privacyMode by remember { mutableStateOf(false) }
    var sunCalibrateMode by remember { mutableStateOf(false) }
    var sunWarning by remember { mutableStateOf<String?>(null) }
    var loadingPano by remember { mutableStateOf(false) }
    var deleteConfirm by remember { mutableStateOf(false) }
    var showOverhangDialog by remember { mutableStateOf(false) }
    var anchorSlider by remember { mutableFloatStateOf(0f) }
    var windowSlider by remember { mutableFloatStateOf(0f) }
    var linkWindowAz by remember { mutableStateOf(true) }
    var advancedOpen by remember { mutableStateOf(false) }
    var quickOrientOpen by remember { mutableStateOf(false) }
    var scenePickerOpen by remember { mutableStateOf(false) }
    var glassSurfaceMode by remember { mutableStateOf(false) }
    var showNoSunChartDetails by remember { mutableStateOf(false) }
    var glazingCardOpen by remember { mutableStateOf(false) }
    var showGlazingGuide by remember { mutableStateOf(false) }
    var showManualAreaDialog by remember { mutableStateOf(false) }
    var manualAreaWidthDraft by remember { mutableStateOf("2.0") }
    var manualAreaHeightDraft by remember { mutableStateOf("1.5") }
    var showRoomPicker by remember { mutableStateOf(false) }
    var houseWindowCount by remember { mutableIntStateOf(1) }
    var floorEdit by remember { mutableIntStateOf(5) }
    var windowKindEdit by remember { mutableStateOf("window") }
    var sliderDebounceJob by remember { mutableStateOf<Job?>(null) }

    fun computeAnalysisBundle(p: SkyCaptureProject, useGlassSurface: Boolean = glassSurfaceMode): SeasonAnalysisBundle {
        val pCfg = p.toPanoConfig()
        val filledCols = fillUnmeasuredSkylineEdges(p.skylineCols)
        val mask = skylineColsToHorizonMask(filledCols, pCfg, p.anchor.azOffsetDeg)
        val upperMask = if (p.sceneType == SCENE_OUTDOOR_OPEN) {
            null
        } else {
            horizonMaskFromUpperCols(p.upperCols, pCfg, p.anchor.azOffsetDeg)
        }
        val (maxInc, minEl) = sceneCutoffs(p.sceneType, useGlassSurface)
        return buildSeasonAnalysis(
            mask = mask,
            windowNormalAzDeg = p.windowNormalAzDeg,
            latDeg = p.latDeg,
            lonDeg = p.lonDeg,
            tzOffsetMinutes = p.tzOffsetMinutes,
            year = 2026,
            overhang = if (p.sceneType == SCENE_OUTDOOR_OPEN) null else p.overhang,
            azDeltaDeg = p.anchor.azDeltaDeg,
            upperMask = upperMask,
            maxIncidenceDeg = maxInc,
            minSunElDeg = minEl,
        )
    }

    fun recomputeAnalysisAsync(p: SkyCaptureProject, useGlassSurface: Boolean = glassSurfaceMode) {
        scope.launch(Dispatchers.Default) {
            val bundle = computeAnalysisBundle(p, useGlassSurface)
            withContext(Dispatchers.Main) { analysis = bundle }
        }
    }

    fun persistAndRefresh(updated: SkyCaptureProject) {
        scope.launch(Dispatchers.Default) {
            store.saveProject(updated)
            val bundle = computeAnalysisBundle(updated)
            withContext(Dispatchers.Main) {
                project = updated
                analysis = bundle
            }
        }
    }

    fun applyQuickOrient(deg: Double) {
        val p = project ?: return
        val newNormal = deg
        val newAnchor = if (linkWindowAz) deg else wrapDeg360(deg + p.cameraToWindowYawDeg)
        val updated = p.copy(
            anchor = AnchorRecord("manual", newAnchor, 3.0, false),
            windowNormalAzDeg = newNormal,
            cameraToWindowYawDeg = wrapDeg180(newAnchor - newNormal),
        )
        anchorSlider = newAnchor.toFloat()
        windowSlider = newNormal.toFloat()
        persistAndRefresh(updated)
    }

    fun applyShiftBoth(deltaDeg: Double) {
        val p = project ?: return
        val newAnchor = wrapDeg360(p.anchor.azOffsetDeg + deltaDeg)
        val newNormal = wrapDeg360(p.windowNormalAzDeg + deltaDeg)
        val updated = p.copy(
            anchor = AnchorRecord("manual", newAnchor, 3.0, false),
            windowNormalAzDeg = newNormal,
            cameraToWindowYawDeg = wrapDeg180(newAnchor - newNormal),
        )
        anchorSlider = newAnchor.toFloat()
        windowSlider = newNormal.toFloat()
        persistAndRefresh(updated)
    }

    LaunchedEffect(projectId) {
        val loaded = store.loadProject(projectId) ?: return@LaunchedEffect
        anchorSlider = loaded.anchor.azOffsetDeg.toFloat()
        windowSlider = loaded.windowNormalAzDeg.toFloat()
        floorEdit = loaded.floor
        windowKindEdit = loaded.windowKind
        linkWindowAz = abs(loaded.cameraToWindowYawDeg) < 2.0
        project = loaded
        val hId = loaded.houseId.ifBlank { loaded.id }
        houseWindowCount = withContext(Dispatchers.Default) {
            store.listHouseProjects(hId).size.coerceAtLeast(1)
        }
        val bundle = withContext(Dispatchers.Default) { computeAnalysisBundle(loaded) }
        analysis = bundle
        if (loaded.projectMode == "scan" && loaded.photos.isNotEmpty()) {
            loadingPano = true
            val loadedCfg = loaded.toPanoConfig()
            val stitched = withContext(Dispatchers.Default) {
                store.loadCachedPanorama(projectId, loadedCfg) ?: run {
                    val pixels = store.loadPhotoPixelsForStitching(loaded)
                    if (pixels.isEmpty()) {
                        null
                    } else {
                        val panoResult = stitchPanorama(pixels, loadedCfg)
                        store.savePanoramaBitmap(projectId, panoResult)
                        panoResult
                    }
                }
            }
            pano = stitched
            loadingPano = false
        }
    }

    BackHandler {
        when {
            sunCalibrateMode -> sunCalibrateMode = false
            showRoomPicker -> showRoomPicker = false
            showOverhangDialog -> showOverhangDialog = false
            deleteConfirm -> deleteConfirm = false
            else -> onBack()
        }
    }

    val p = project
    if (p == null) {
        Column(
            modifier = Modifier.fillMaxSize().padding(16.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Start) {
                TextButton(onClick = onBack) { Text("← 返回") }
            }
            CircularProgressIndicator(color = SkyWarm, modifier = Modifier.padding(24.dp))
            Text("")
        }
        return
    }

    if (showOverhangDialog) {
        OverhangDialog(
            initial = p.overhang,
            onDismiss = { showOverhangDialog = false },
            onSave = { oh ->
                persistAndRefresh(p.copy(overhang = oh))
                showOverhangDialog = false
            },
        )
    }

    val hasTrees = p.skylineTrees.any { it }
    val hasOverhead = p.sceneType != SCENE_OUTDOOR_OPEN &&
        p.upperCols.any { !it.isNaN() && it < config.elMaxDeg - 2.0 }
    val humanSummary = analysis?.let {
        generateHumanSummary(it, p.tzOffsetMinutes, hasTrees, hasOverhead, p.anchor.source)
    }
    val (effMaxIncidence, effMinEl) = sceneCutoffs(p.sceneType, glassSurfaceMode)
    val southMissing = isOutdoorSouthCoverageMissing(
        sceneType = p.sceneType,
        latDeg = p.latDeg,
        skylineCols = p.skylineCols,
        colStates = p.colStates,
        anchorAzOffsetDeg = p.anchor.azOffsetDeg,
        config = config,
    )
    val premise = analysis?.let { bundle ->
        evaluateWindowAstronomicalPremise(
            latDeg = p.latDeg,
            lonDeg = p.lonDeg,
            tzOffsetMinutes = p.tzOffsetMinutes,
            windowNormalAzDeg = p.windowNormalAzDeg,
            maxIncidenceDeg = effMaxIncidence,
            minSunElDeg = effMinEl,
            actualWinterMinutes = bundle.winter.uncertainty.nominal.totalMinutes.roundToInt(),
            actualSummerMinutes = bundle.summer.uncertainty.nominal.totalMinutes.roundToInt(),
            sceneType = p.sceneType,
            glassSurfaceOverride = glassSurfaceMode,
            outdoorSouthMissing = southMissing,
        )
    }

    val resolvedHouseId = p.houseId.ifBlank { p.id }
    val resolvedHouseName = p.houseName.ifBlank { defaultHouseName(p.createdAtUtcMs, p.cityLabel) }
    val resolvedRoomLabel = p.roomLabel.ifBlank { "客厅阳台" }

    if (showRoomPicker) {
        RoomLabelEditDialog(
            currentLabel = resolvedRoomLabel,
            onDismiss = { showRoomPicker = false },
            onSave = { newLabel ->
                showRoomPicker = false
                persistAndRefresh(
                    p.copy(
                        houseId = resolvedHouseId,
                        houseName = resolvedHouseName,
                        roomLabel = newLabel,
                    ),
                )
            },
        )
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = onBack) { Text("← 返回") }
            FilterChip(
                selected = true,
                onClick = { showRoomPicker = true },
                label = { Text("$resolvedRoomLabel ▾") },
            )
            TextButton(onClick = { onRetake(p) }) { Text("重拍") }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (p.anchor.source == "sun") {
                FilterChip(
                    selected = true,
                    onClick = { },
                    label = {
                        Text("已自动识别太阳校准真北（精度约 ±0.5°）")
                    },
                )
                TextButton(
                    onClick = {
                        val pairs = magneticPairs(p.photos)
                        if (pairs.isEmpty()) return@TextButton
                        val decl = getDeclinationDeg(p.latDeg, p.lonDeg, p.createdAtUtcMs)
                        val r = anchorFromMagneticRelative(
                            pairs.map { it.first },
                            pairs.map { it.second },
                            p.yaw0GameDeg,
                            decl,
                            3.0,
                        )
                        val newNormal = if (linkWindowAz) r.azOffsetDeg else p.windowNormalAzDeg
                        val updated = p.copy(
                            anchor = AnchorRecord(r.source, r.azOffsetDeg, r.azDeltaDeg, r.elWarning),
                            windowNormalAzDeg = newNormal,
                            cameraToWindowYawDeg = wrapDeg180(r.azOffsetDeg - newNormal),
                        )
                        anchorSlider = r.azOffsetDeg.toFloat()
                        if (linkWindowAz) windowSlider = r.azOffsetDeg.toFloat()
                        persistAndRefresh(updated)
                    },
                ) {
                    Text("切回磁北")
                }
            }
            if (p.projectMode == "sight") {
                FilterChip(selected = true, onClick = { }, label = { Text("室内瞄点测角") })
            } else if (p.projectMode == "open_front") {
                FilterChip(selected = true, onClick = { }, label = { Text("估算开阔基线 · 建议复核侧楼") })
            } else if (p.projectMode == "manual") {
                FilterChip(selected = true, onClick = { }, label = { Text("期房/手动粗略估算（误差约 ±1–1.5h）") })
            } else if (p.segmentationSource == "tflite") {
                val extras = buildList {
                    add("自动识别窗外天际线")
                    if (hasTrees) add("含树木")
                    if (hasOverhead) add("含上方挑檐")
                }.joinToString(" · ")
                FilterChip(selected = true, onClick = { }, label = { Text(extras) })
            }
            if (p.magAnomalyFlag) {
                FilterChip(selected = true, onClick = { }, label = { Text("测量时磁干扰较强") })
            }
        }

        if (p.magAnomalyFlag) {
            Text(
                text = "提示：测量时检测到窗边金属/钢筋磁干扰，若结果方向与室外太阳位置不符，请在下方一键纠正。",
                style = MaterialTheme.typography.bodySmall,
                color = SkyWarm,
            )
        }

        premise?.let { pr ->
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = SkyCard),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val latLabel = String.format(java.util.Locale.US, "%.1f°%s", abs(p.latDeg), if (p.latDeg >= 0.0) "N" else "S")
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        FilterChip(
                            selected = false,
                            onClick = { },
                            label = { Text("${p.cityLabel.ifBlank { "当前" }} $latLabel") },
                        )
                        FilterChip(
                            selected = quickOrientOpen,
                            onClick = { quickOrientOpen = !quickOrientOpen },
                            label = { Text("${pr.directionText} ${pr.windowAzDeg.roundToInt()}° · 改") },
                        )
                        FilterChip(
                            selected = scenePickerOpen,
                            onClick = { scenePickerOpen = !scenePickerOpen },
                            label = { Text("${pr.sceneLabel} ▾") },
                        )
                        if (abs(p.cameraToWindowYawDeg) >= 8.0) {
                            FilterChip(
                                selected = true,
                                onClick = { quickOrientOpen = true },
                                label = { Text("拍偏 ${p.cameraToWindowYawDeg.roundToInt()}°") },
                            )
                        }
                    }

                    if (scenePickerOpen) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            ALL_SCENE_TYPES.forEach { st ->
                                FilterChip(
                                    selected = p.sceneType == st,
                                    onClick = {
                                        scenePickerOpen = false
                                        val updated = p.copy(
                                            sceneType = st,
                                            evalRefPlane = defaultEvalRefPlane(st, glassSurfaceMode),
                                        )
                                        persistAndRefresh(updated)
                                    },
                                    label = { Text(sceneTypeLabel(st)) },
                                )
                            }
                        }
                    }

                    Text(
                        text = pr.headline,
                        style = MaterialTheme.typography.titleLarge,
                        color = if (pr.tier == PremiseTier.ALL_YEAR_NONE_OR_EXTREME_OBLIQUE || pr.outdoorSouthMissing) {
                            SkyWarm
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                    )
                    Text(pr.explanation, style = MaterialTheme.typography.bodyMedium)

                    val actualWinterMin = analysis?.winter?.uncertainty?.nominal?.totalMinutes ?: 0.0
                    if (p.sceneType != SCENE_OUTDOOR_OPEN && pr.flatOpenWinterMinutes > 0) {
                        val openH = pr.flatOpenWinterMinutes / 60.0
                        val effH = pr.flatWinterMinutes / 60.0
                        val actH = actualWinterMin / 60.0
                        Text(
                            text = String.format(
                                java.util.Locale.US,
                                "冬至拆账：全天理论 %.1fh → 窗洞有效 %.1fh → 扣遮挡实测 %.1fh",
                                openH,
                                effH,
                                actH,
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = SkyMuted,
                        )
                    }
                    val winterBundle = analysis?.winter
                    if (p.sceneType != SCENE_OUTDOOR_OPEN && p.glazingType != GLAZING_NONE && winterBundle != null) {
                        val gSum = remember(p.glazingType, p.windowNormalAzDeg, p.sceneType, winterBundle) {
                            computeGlazingSunSummary(
                                result = winterBundle.uncertainty.nominal,
                                windowNormalAzDeg = p.windowNormalAzDeg,
                                latDeg = p.latDeg,
                                lonDeg = p.lonDeg,
                                tzOffsetMinutes = p.tzOffsetMinutes,
                                localDate = winterBundle.date,
                                glazingType = p.glazingType,
                                sceneType = p.sceneType,
                            )
                        }
                        Text(
                            text = String.format(
                                java.util.Locale.US,
                                "透光参考（%s）：平均约 %d%% · 强晒 %.1fh / 弱斜射 %.1fh（主结论以几何直射为准）",
                                glazingLabel(p.glazingType),
                                (gSum.avgTransmittance * 100.0).roundToInt(),
                                gSum.strongMinutes / 60.0,
                                gSum.weakGrazingMinutes / 60.0,
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = SkyMuted,
                        )
                    }
                    p.windowOverview?.estimatedWindowAreaM2?.let { areaM2 ->
                        val band = p.windowOverview.areaUncertaintyPct
                        Text(
                            text = String.format(java.util.Locale.US, "窗洞估算：约 %.1f㎡（±%d%%）", areaM2, band),
                            style = MaterialTheme.typography.bodySmall,
                            color = SkyMuted,
                        )
                    }

                    pr.outdoorImpactHint?.let { hint ->
                        Text(
                            text = "窗外实测：$hint",
                            style = MaterialTheme.typography.bodySmall,
                            color = SkyWarm,
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        val compareIsOutdoor = p.sceneType == SCENE_OUTDOOR_OPEN
                        OutlinedButton(
                            onClick = {
                                val nextScene = if (compareIsOutdoor) SCENE_INDOOR_WINDOW else SCENE_OUTDOOR_OPEN
                                persistAndRefresh(
                                    p.copy(
                                        sceneType = nextScene,
                                        evalRefPlane = defaultEvalRefPlane(nextScene, glassSurfaceMode),
                                    ),
                                )
                            },
                        ) {
                            Text(if (compareIsOutdoor) "切回室内窗对比" else "切室外 360° 对比")
                        }
                        if (p.sceneType == SCENE_INDOOR_WINDOW) {
                            OutlinedButton(
                                onClick = {
                                    val next = !glassSurfaceMode
                                    glassSurfaceMode = next
                                    recomputeAnalysisAsync(p, next)
                                },
                            ) {
                                Text(if (glassSurfaceMode) "切回室内 ±75°" else "看玻璃面 ±90°")
                            }
                        }
                    }
                }
            }
        }

        val collapseDetails = (premise?.collapseSecondaryChartsByDefault == true && !glassSurfaceMode)

        @Composable
        fun QuickOrientSection() {
            OutlinedButton(
                onClick = { quickOrientOpen = !quickOrientOpen },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(if (quickOrientOpen) "朝向不对？点这里纠正 ▴" else "朝向不对？点这里纠正 ▾")
            }
            if (quickOrientOpen) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "对照窗外太阳或手机地图，点出这扇窗面对的方向（或左右微调 ±5°）：",
                        style = MaterialTheme.typography.bodySmall,
                        color = SkyMuted,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(onClick = { applyQuickOrient(180.0) }, modifier = Modifier.weight(1f)) {
                            Text("正南 180°")
                        }
                        OutlinedButton(onClick = { applyQuickOrient(135.0) }, modifier = Modifier.weight(1f)) {
                            Text("东南 135°")
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(onClick = { applyQuickOrient(90.0) }, modifier = Modifier.weight(1f)) {
                            Text("正东 90°")
                        }
                        OutlinedButton(onClick = { applyQuickOrient(45.0) }, modifier = Modifier.weight(1f)) {
                            Text("东北 45°")
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(onClick = { applyQuickOrient(225.0) }, modifier = Modifier.weight(1f)) {
                            Text("西南 225°")
                        }
                        OutlinedButton(onClick = { applyQuickOrient(270.0) }, modifier = Modifier.weight(1f)) {
                            Text("正西 270°")
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(onClick = { applyQuickOrient(315.0) }, modifier = Modifier.weight(1f)) {
                            Text("西北 315°")
                        }
                        OutlinedButton(onClick = { applyQuickOrient(0.0) }, modifier = Modifier.weight(1f)) {
                            Text("正北 0°")
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = { applyShiftBoth(-5.0) },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("整图左调 -5°")
                        }
                        OutlinedButton(
                            onClick = { applyShiftBoth(5.0) },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("整图右调 +5°")
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = {
                                val nextW = wrapDeg360(p.windowNormalAzDeg - 10.0)
                                linkWindowAz = false
                                windowSlider = nextW.toFloat()
                                persistAndRefresh(
                                    p.copy(
                                        windowNormalAzDeg = nextW,
                                        windowNormalSource = "manual",
                                        cameraToWindowYawDeg = wrapDeg180(p.anchor.azOffsetDeg - nextW),
                                    ),
                                )
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("站歪了？仅窗面 -10°")
                        }
                        OutlinedButton(
                            onClick = {
                                val nextW = wrapDeg360(p.windowNormalAzDeg + 10.0)
                                linkWindowAz = false
                                windowSlider = nextW.toFloat()
                                persistAndRefresh(
                                    p.copy(
                                        windowNormalAzDeg = nextW,
                                        windowNormalSource = "manual",
                                        cameraToWindowYawDeg = wrapDeg180(p.anchor.azOffsetDeg - nextW),
                                    ),
                                )
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("站歪了？仅窗面 +10°")
                        }
                    }
                }
            }
        }

        @Composable
        fun Layer2DetailsSection() {
            humanSummary?.let { summary ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = SkyCard),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = "实测时段与遮挡详情",
                            style = MaterialTheme.typography.labelMedium,
                            color = SkyMuted,
                        )
                        Text(summary.headline, style = MaterialTheme.typography.titleMedium, color = SkyWarm)
                        summary.bullets.forEach { bullet ->
                            Text("· $bullet", style = MaterialTheme.typography.bodyMedium)
                        }
                        if (p.projectMode == "manual") {
                            Text(
                                "注：当前为未实拍粗略估算结果，建议后续去现场贴窗实测或对照左右侧楼核验。",
                                style = MaterialTheme.typography.bodySmall,
                                color = SkyMuted,
                            )
                        } else if (p.projectMode == "open_front") {
                            Text(
                                "注：当前按正前方开阔地平估算，如左右斜侧有侧楼，可在顶部「重拍」点一下加标遮挡。",
                                style = MaterialTheme.typography.bodySmall,
                                color = SkyMuted,
                            )
                        }
                    }
                }
            }

            if (loadingPano) {
                Text("正在加载全景…", color = SkyMuted)
            }
            sunWarning?.let { Text(it, color = SkyWarm) }

            InteractivePanoCanvas(
                project = p,
                pano = pano,
                config = config,
                analysis = analysis,
                maxIncidenceDeg = effMaxIncidence,
                privacyMode = privacyMode,
                sunCalibrateMode = sunCalibrateMode,
                onSkylineEdited = { cols ->
                    persistAndRefresh(
                        p.copy(
                            skylineCols = cols.copyOf(),
                            colStates = deriveColStates(cols, p.skylineTrees),
                        ),
                    )
                },
                onSunTap = { relAz, relEl ->
                    val photo = pickPhotoForRelAz(p.photos, relAz, p.hfovDeg)
                    val tUtc = photo?.poseBefore?.capturedAtUtcMs ?: p.createdAtUtcMs
                    val sun = sunHorizontal(tUtc, p.latDeg, p.lonDeg)
                    val anchor = anchorFromSunClick(sun, relAz, relEl)
                    val newNormal = if (linkWindowAz) anchor.azOffsetDeg else p.windowNormalAzDeg
                    val newProject = p.copy(
                        anchor = AnchorRecord(
                            anchor.source,
                            anchor.azOffsetDeg,
                            anchor.azDeltaDeg,
                            anchor.elWarning,
                        ),
                        windowNormalAzDeg = newNormal,
                        cameraToWindowYawDeg = wrapDeg180(anchor.azOffsetDeg - newNormal),
                    )
                    anchorSlider = anchor.azOffsetDeg.toFloat()
                    if (linkWindowAz) windowSlider = anchor.azOffsetDeg.toFloat()
                    sunWarning = if (anchor.elWarning) {
                        "高度角偏差超过 1.5°，请确认点击位置"
                    } else {
                        null
                    }
                    persistAndRefresh(newProject)
                },
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                val leftAz = wrapDeg360(p.anchor.azOffsetDeg - 90.0)
                val rightAz = wrapDeg360(p.anchor.azOffsetDeg + 90.0)
                Text("左·${cardinalDirectionText(leftAz)} ${leftAz.roundToInt()}°", style = MaterialTheme.typography.labelSmall, color = SkyMuted)
                Text("窗前 ${cardinalDirectionText(p.windowNormalAzDeg)} ${p.windowNormalAzDeg.roundToInt()}°", style = MaterialTheme.typography.labelSmall, color = SkyWarm)
                Text("右·${cardinalDirectionText(rightAz)} ${rightAz.roundToInt()}°", style = MaterialTheme.typography.labelSmall, color = SkyMuted)
            }
            Text(
                "实红=实测遮挡 · 虚绿=估算开阔基线 · 虚橙=边缘外推 · 轨迹橙/黄/蓝=冬至/大寒/夏至",
                style = MaterialTheme.typography.bodySmall,
                color = SkyMuted,
            )

            val seasonList = analysis?.let { listOf(it.winter, it.cold, it.summer) } ?: emptyList()
            seasonList.forEach { bundle ->
                Text(formatSeasonSummary(bundle, p.tzOffsetMinutes), style = MaterialTheme.typography.bodySmall, color = SkyMuted)
            }
        }

        if (collapseDetails) {
            QuickOrientSection()
            Button(
                onClick = { onNextWindow(p) },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = SkyWarm, contentColor = SkyOnWarm),
            ) {
                Text("拍下一扇窗（同套房连拍）")
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                OutlinedButton(
                    onClick = {
                        if (p.houseId.isBlank()) {
                            scope.launch(Dispatchers.Default) {
                                store.saveProject(
                                    p.copy(
                                        houseId = resolvedHouseId,
                                        houseName = resolvedHouseName,
                                        roomLabel = resolvedRoomLabel,
                                    ),
                                )
                                withContext(Dispatchers.Main) { onOpenHouse(resolvedHouseId) }
                            }
                        } else {
                            onOpenHouse(resolvedHouseId)
                        }
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Text("整套房对比（$houseWindowCount 窗）")
                }
                OutlinedButton(onClick = onHistory, modifier = Modifier.weight(1f)) {
                    Text("房源列表")
                }
            }
            OutlinedButton(
                onClick = { showNoSunChartDetails = !showNoSunChartDetails },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(if (showNoSunChartDetails) "收起光路图与三季详细数据 ▴" else "查看光路图与三季详细数据 ▾")
            }
            if (showNoSunChartDetails) {
                Layer2DetailsSection()
            }
        } else {
            Layer2DetailsSection()
            Button(
                onClick = { onNextWindow(p) },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = SkyWarm, contentColor = SkyOnWarm),
            ) {
                Text("拍下一扇窗（同套房连拍）")
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                OutlinedButton(
                    onClick = {
                        if (p.houseId.isBlank()) {
                            scope.launch(Dispatchers.Default) {
                                store.saveProject(
                                    p.copy(
                                        houseId = resolvedHouseId,
                                        houseName = resolvedHouseName,
                                        roomLabel = resolvedRoomLabel,
                                    ),
                                )
                                withContext(Dispatchers.Main) { onOpenHouse(resolvedHouseId) }
                            }
                        } else {
                            onOpenHouse(resolvedHouseId)
                        }
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Text("整套房对比（$houseWindowCount 窗）")
                }
                OutlinedButton(onClick = onHistory, modifier = Modifier.weight(1f)) {
                    Text("房源列表")
                }
            }
            QuickOrientSection()
            if (p.sceneType != SCENE_OUTDOOR_OPEN && !collapseDetails) {
                fun updateGlazingSelection(selectedType: String) {
                    val wb = analysis?.winter
                    if (selectedType == GLAZING_NONE || wb == null) {
                        persistAndRefresh(
                            p.copy(
                                glazingType = selectedType,
                                glassAttenuationRatio = 1.0,
                                effectiveTransmittedMinutes = null,
                            ),
                        )
                    } else {
                        val gSum = computeGlazingSunSummary(
                            result = wb.uncertainty.nominal,
                            windowNormalAzDeg = p.windowNormalAzDeg,
                            latDeg = p.latDeg,
                            lonDeg = p.lonDeg,
                            tzOffsetMinutes = p.tzOffsetMinutes,
                            localDate = wb.date,
                            glazingType = selectedType,
                            sceneType = p.sceneType,
                        )
                        persistAndRefresh(
                            p.copy(
                                glazingType = selectedType,
                                glassAttenuationRatio = gSum.avgTransmittance,
                                effectiveTransmittedMinutes = gSum.equivalentStrongMinutes,
                            ),
                        )
                    }
                }

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = SkyCard),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = { glazingCardOpen = !glazingCardOpen },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            val badge = buildList {
                                if (p.glazingType != GLAZING_NONE) add(glazingLabel(p.glazingType))
                                p.windowOverview?.estimatedWindowAreaM2?.let {
                                    add(String.format(java.util.Locale.US, "约%.1f㎡", it))
                                }
                            }.joinToString(" · ")
                            val title = if (badge.isNotEmpty()) {
                                "玻璃透光与窗面积（$badge）"
                            } else {
                                "玻璃透光与窗面积参考（选填 · 1 秒补充）"
                            }
                            Text(if (glazingCardOpen) "$title ▴" else "$title ▾")
                        }
                        if (glazingCardOpen) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("玻璃类型（斜射菲涅尔偏振估算）", style = MaterialTheme.typography.labelMedium, color = SkyMuted)
                                TextButton(onClick = { showGlazingGuide = true }) {
                                    Text("怎么判断玻璃？", color = SkyWarm)
                                }
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                ALL_GLAZING_TYPES.forEach { gType ->
                                    FilterChip(
                                        selected = p.glazingType == gType,
                                        onClick = { updateGlazingSelection(gType) },
                                        label = { Text(glazingLabel(gType)) },
                                    )
                                }
                            }
                            Text("窗洞大小参考（按 0.5㎡ 档四舍五入）", style = MaterialTheme.typography.labelMedium, color = SkyMuted)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                WINDOW_AREA_PRESETS.forEach { (label, presetArea) ->
                                    val selected = p.windowOverview?.estimatedWindowAreaM2?.let {
                                        abs(it - presetArea) < 0.2
                                    } == true
                                    FilterChip(
                                        selected = selected,
                                        onClick = {
                                            val prev = p.windowOverview ?: WindowOverviewRecord()
                                            persistAndRefresh(
                                                p.copy(
                                                    windowOverview = prev.copy(
                                                        estimatedWindowAreaM2 = presetArea,
                                                        areaUncertaintyPct = 35,
                                                        areaEstimateSource = "preset_card",
                                                    ),
                                                ),
                                            )
                                        },
                                        label = { Text(label) },
                                    )
                                }
                                FilterChip(
                                    selected = p.windowOverview?.areaEstimateSource == "manual_wh",
                                    onClick = { showManualAreaDialog = true },
                                    label = { Text("手输宽×高") },
                                )
                            }
                        }
                    }
                }
                if (showGlazingGuide) {
                    GlazingGuideDialog(
                        currentType = p.glazingType,
                        onSelect = { selected ->
                            showGlazingGuide = false
                            updateGlazingSelection(selected)
                        },
                        onDismiss = { showGlazingGuide = false },
                    )
                }
                if (showManualAreaDialog) {
                    AlertDialog(
                        onDismissRequest = { showManualAreaDialog = false },
                        title = { Text("手动输入窗洞宽 × 高") },
                        text = {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = manualAreaWidthDraft,
                                    onValueChange = { manualAreaWidthDraft = it },
                                    label = { Text("窗宽（米，如 2.4）") },
                                    singleLine = true,
                                )
                                OutlinedTextField(
                                    value = manualAreaHeightDraft,
                                    onValueChange = { manualAreaHeightDraft = it },
                                    label = { Text("窗高（米，如 1.5）") },
                                    singleLine = true,
                                )
                            }
                        },
                        confirmButton = {
                            TextButton(
                                onClick = {
                                    val w = manualAreaWidthDraft.toDoubleOrNull()?.coerceIn(0.3, 12.0) ?: 2.0
                                    val h = manualAreaHeightDraft.toDoubleOrNull()?.coerceIn(0.3, 6.0) ?: 1.5
                                    val rounded = roundAreaToHalfSqM(w * h)
                                    val prev = p.windowOverview ?: WindowOverviewRecord()
                                    showManualAreaDialog = false
                                    persistAndRefresh(
                                        p.copy(
                                            windowOverview = prev.copy(
                                                estimatedWindowWidthM = w,
                                                estimatedWindowHeightM = h,
                                                estimatedWindowAreaM2 = rounded,
                                                areaUncertaintyPct = 10,
                                                areaEstimateSource = "manual_wh",
                                            ),
                                        ),
                                    )
                                },
                            ) {
                                Text("确定", color = SkyWarm)
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = { showManualAreaDialog = false }) { Text("取消") }
                        },
                    )
                }
            }
        }
        Text(
            "估算结果，非 GB 50180 日照分析，不构成规划、交易或法律依据。",
            style = MaterialTheme.typography.bodySmall,
            color = SkyMuted,
        )

        Button(
            onClick = {
                scope.launch(Dispatchers.Default) {
                    shareResult(context, store, projectId, pano, privacy = true, useGlassSurface = glassSurfaceMode)
                }
            },
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(containerColor = SkyWarm, contentColor = SkyOnWarm),
        ) {
            Text("保存 / 分享结果图（隐私线稿版）")
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (p.projectMode == "scan") {
                OutlinedButton(
                    onClick = {
                        scope.launch(Dispatchers.Default) {
                            shareResult(context, store, projectId, pano, privacy = false, useGlassSurface = glassSurfaceMode)
                        }
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Text("分享实景")
                }
            }
            OutlinedButton(
                onClick = {
                    scope.launch(Dispatchers.Default) {
                        store.appendSunEvent(projectId, "sun-in", System.currentTimeMillis())
                        val reloaded = store.loadProject(projectId) ?: return@launch
                        val bundle = computeAnalysisBundle(reloaded)
                        withContext(Dispatchers.Main) {
                            project = reloaded
                            analysis = bundle
                        }
                    }
                },
                modifier = Modifier.weight(1f),
            ) {
                Text("冬至打卡")
            }
            OutlinedButton(onClick = { advancedOpen = !advancedOpen }, modifier = Modifier.weight(1f)) {
                Text(if (advancedOpen) "校准与高级设置 ▴" else "校准与高级设置 ▾")
            }
        }

        if (advancedOpen) {
            Text(
                text = if (sunCalibrateMode) "点击画面中的太阳位置" else "拖动红色天际线可手动修正",
                style = MaterialTheme.typography.bodyMedium,
                color = SkyMuted,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                if (p.projectMode == "scan") {
                    OutlinedButton(
                        onClick = {
                            val pairs = magneticPairs(p.photos)
                            if (pairs.isEmpty()) return@OutlinedButton
                            val decl = getDeclinationDeg(p.latDeg, p.lonDeg, p.createdAtUtcMs)
                            val r = anchorFromMagneticRelative(
                                pairs.map { it.first },
                                pairs.map { it.second },
                                p.yaw0GameDeg,
                                decl,
                                3.0,
                            )
                            val newNormal = if (linkWindowAz) r.azOffsetDeg else p.windowNormalAzDeg
                            val updated = p.copy(
                                anchor = AnchorRecord(r.source, r.azOffsetDeg, r.azDeltaDeg, r.elWarning),
                                windowNormalAzDeg = newNormal,
                                cameraToWindowYawDeg = wrapDeg180(r.azOffsetDeg - newNormal),
                            )
                            anchorSlider = r.azOffsetDeg.toFloat()
                            if (linkWindowAz) windowSlider = r.azOffsetDeg.toFloat()
                            persistAndRefresh(updated)
                        },
                    ) {
                        Text("磁北自动")
                    }
                    OutlinedButton(
                        onClick = { sunCalibrateMode = !sunCalibrateMode },
                        enabled = p.photos.isNotEmpty(),
                    ) {
                        Text(if (sunCalibrateMode) "退出太阳校准" else "点选太阳校准")
                    }
                }
            }
            Text("手动方位 ${anchorSlider.roundToInt()}°", style = MaterialTheme.typography.bodyMedium)
            Slider(
                value = anchorSlider,
                onValueChange = { v ->
                    anchorSlider = v
                    val newNormal = if (linkWindowAz) v.toDouble() else p.windowNormalAzDeg
                    val updated = p.copy(
                        anchor = p.anchor.copy(
                            source = "manual",
                            azOffsetDeg = v.toDouble(),
                            azDeltaDeg = 3.0,
                            elWarning = false,
                        ),
                        windowNormalAzDeg = newNormal,
                        cameraToWindowYawDeg = wrapDeg180(v.toDouble() - newNormal),
                    )
                    if (linkWindowAz) windowSlider = v
                    project = updated
                    sliderDebounceJob?.cancel()
                    sliderDebounceJob = scope.launch {
                        delay(80)
                        val bundle = withContext(Dispatchers.Default) { computeAnalysisBundle(updated) }
                        analysis = bundle
                    }
                },
                onValueChangeFinished = {
                    val newNormal = if (linkWindowAz) anchorSlider.toDouble() else windowSlider.toDouble()
                    persistAndRefresh(
                        p.copy(
                            anchor = p.anchor.copy(
                                source = "manual",
                                azOffsetDeg = anchorSlider.toDouble(),
                                azDeltaDeg = 3.0,
                                elWarning = false,
                            ),
                            windowNormalAzDeg = newNormal,
                            cameraToWindowYawDeg = wrapDeg180(anchorSlider.toDouble() - newNormal),
                        ),
                    )
                },
                valueRange = 0f..360f,
            )
            FilterChip(
                selected = linkWindowAz,
                onClick = { linkWindowAz = !linkWindowAz },
                label = { Text("窗户朝向随锚定同步") },
            )
            if (!linkWindowAz) {
                Text("窗户朝向 ${windowSlider.roundToInt()}°")
                Slider(
                    value = windowSlider,
                    onValueChange = {
                        windowSlider = it
                        val wAz = it.toDouble()
                        val updated = p.copy(
                            windowNormalAzDeg = wAz,
                            windowNormalSource = "manual",
                            cameraToWindowYawDeg = wrapDeg180(p.anchor.azOffsetDeg - wAz),
                        )
                        project = updated
                        sliderDebounceJob?.cancel()
                        sliderDebounceJob = scope.launch {
                            delay(80)
                            val bundle = withContext(Dispatchers.Default) { computeAnalysisBundle(updated) }
                            analysis = bundle
                        }
                    },
                    onValueChangeFinished = {
                        val wAz = windowSlider.toDouble()
                        persistAndRefresh(
                            p.copy(
                                windowNormalAzDeg = wAz,
                                windowNormalSource = "manual",
                                cameraToWindowYawDeg = wrapDeg180(p.anchor.azOffsetDeg - wAz),
                            ),
                        )
                    },
                    valueRange = 0f..360f,
                )
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            ) {
                FilterChip(
                    selected = privacyMode,
                    onClick = { privacyMode = !privacyMode },
                    label = { Text("隐私线稿预览") },
                )
                FilterChip(
                    selected = glassSurfaceMode,
                    onClick = {
                        val next = !glassSurfaceMode
                        glassSurfaceMode = next
                        recomputeAnalysisAsync(p, next)
                    },
                    label = { Text("外窗玻璃面口径（±90°，含极斜擦墙光）") },
                )
            }
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Text("楼层 $floorEdit", modifier = Modifier.padding(end = 8.dp))
                OutlinedButton(onClick = { if (floorEdit > 1) floorEdit-- }) { Text("－") }
                OutlinedButton(onClick = { if (floorEdit < 60) floorEdit++ }) { Text("＋") }
                OutlinedButton(
                    onClick = {
                        persistAndRefresh(p.copy(floor = floorEdit, windowKind = windowKindEdit))
                    },
                ) {
                    Text("保存楼层窗型")
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("window" to "普通窗", "balcony" to "阳台", "bay" to "飘窗").forEach { (id, label) ->
                    FilterChip(
                        selected = windowKindEdit == id,
                        onClick = { windowKindEdit = id },
                        label = { Text(label) },
                    )
                }
            }
            OutlinedButton(onClick = { showOverhangDialog = true }, modifier = Modifier.fillMaxWidth()) {
                Text("挑檐参数")
            }
            if (p.projectMode == "scan") {
                OutlinedButton(
                    onClick = {
                        scope.launch(Dispatchers.Default) {
                            val loaded = store.loadProject(projectId) ?: return@launch
                            val stitched = pano ?: store.loadCachedPanorama(projectId, config) ?: run {
                                val pixels = store.loadPhotoPixelsForStitching(loaded)
                                if (pixels.isEmpty()) return@launch
                                stitchPanorama(pixels, config).also { store.savePanoramaBitmap(projectId, it) }
                            }
                            var skylineCols = detectSkyline(stitched, config)
                            var skylineTrees = BooleanArray(config.width) { false }
                            var upperCols = DoubleArray(config.width) { Double.NaN }
                            var segmentationSource = "heuristic"
                            try {
                                val segMap = TfliteSkySegmenter.getShared(context).segmentPanorama(stitched)
                                if (segMap != null) {
                                    val seg = skylineFromSegMap(
                                        segMap,
                                        stitched.width,
                                        stitched.height,
                                        stitched.coverageMask,
                                        config,
                                    )
                                    skylineCols = seg.skylineCols
                                    skylineTrees = seg.skylineTrees
                                    upperCols = seg.upperCols
                                    segmentationSource = "tflite"
                                }
                            } catch (_: Exception) {
                            }
                            withContext(Dispatchers.Main) {
                                pano = stitched
                            }
                            persistAndRefresh(
                                loaded.copy(
                                    skylineCols = skylineCols,
                                    skylineTrees = skylineTrees,
                                    upperCols = upperCols,
                                    segmentationSource = segmentationSource,
                                ),
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("重置自动识别")
                }
            }
            OutlinedButton(
                onClick = {
                    scope.launch(Dispatchers.Default) { exportZip(context, store, projectId, p.floor) }
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("导出原始数据包(ZIP)")
            }
            OutlinedButton(onClick = { deleteConfirm = true }, modifier = Modifier.fillMaxWidth()) {
                Text("删除项目")
            }
        }
    }
    }

    if (deleteConfirm) {
        AlertDialog(
            onDismissRequest = { deleteConfirm = false },
            title = { Text("删除项目") },
            text = { Text("将删除本地照片与全部计算结果。") },
            confirmButton = {
                TextButton(onClick = {
                    store.deleteProject(projectId)
                    deleteConfirm = false
                    onBack()
                }) {
                    Text("删除", color = SkyWarm)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteConfirm = false }) { Text("取消") }
            },
        )
    }
}

@Composable
private fun InteractivePanoCanvas(
    project: SkyCaptureProject,
    pano: PanoResult?,
    config: PanoConfig,
    analysis: SeasonAnalysisBundle?,
    maxIncidenceDeg: Double,
    privacyMode: Boolean,
    sunCalibrateMode: Boolean,
    onSkylineEdited: (DoubleArray) -> Unit,
    onSunTap: (relAz: Double, relEl: Double) -> Unit,
) {
    val editCols = remember(project.id) { project.skylineCols.copyOf() }
    var redrawTick by remember { mutableIntStateOf(0) }
    androidx.compose.runtime.LaunchedEffect(project.skylineCols) {
        project.skylineCols.copyInto(editCols)
        redrawTick++
    }
    var lastDragCol by remember { mutableStateOf<Int?>(null) }
    val latestOnEdited by rememberUpdatedState(onSkylineEdited)
    @Suppress("UNUSED_VARIABLE")
    val canvasRedraw = redrawTick
    val panoBitmap = remember(pano, privacyMode) {
        if (pano == null || privacyMode) null
        else Bitmap.createBitmap(pano.width, pano.height, Bitmap.Config.ARGB_8888).apply {
            setPixels(pano.argb, 0, pano.width, 0, 0, pano.width, pano.height)
        }
    }
    val panoImageBitmap = remember(panoBitmap) { panoBitmap?.asImageBitmap() }
    DisposableEffect(panoBitmap) {
        onDispose { panoBitmap?.recycle() }
    }

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(1000f / 350f)
            .pointerInput(sunCalibrateMode) {
                if (sunCalibrateMode) {
                    detectTapGestures { offset ->
                        val relAz = xToRelAz(offset.x, size.width.toFloat(), config)
                        val el = yToEl(offset.y, size.height.toFloat(), config)
                        onSunTap(relAz, el)
                    }
                } else {
                    detectDragGestures(
                        onDragStart = { offset ->
                            lastDragCol = xToCol(offset.x, size.width.toFloat(), editCols.size)
                            applyDragCol(editCols, lastDragCol!!, offset.y, size.height.toFloat(), config)
                            redrawTick++
                        },
                        onDrag = { change, _ ->
                            val col = xToCol(change.position.x, size.width.toFloat(), editCols.size)
                            val from = lastDragCol ?: col
                            val step = if (col >= from) 1 else -1
                            var c = from
                            while (if (step > 0) c <= col else c >= col) {
                                applyDragCol(editCols, c, change.position.y, size.height.toFloat(), config)
                                c += step
                            }
                            lastDragCol = col
                            redrawTick++
                        },
                        onDragEnd = {
                            lastDragCol = null
                            latestOnEdited(editCols.copyOf())
                        },
                    )
                }
            },
    ) {
        val w = size.width
        val h = size.height
        if (panoImageBitmap != null && !privacyMode) {
            drawImage(
                image = panoImageBitmap,
                dstSize = androidx.compose.ui.unit.IntSize(w.roundToInt(), h.roundToInt()),
            )
        } else {
            drawRect(Color(0xFFF5F2EA))
            if (privacyMode) {
                val gridColor = Color(0x33000000)
                var x = 0f
                while (x < w) {
                    drawLine(gridColor, Offset(x, 0f), Offset(x, h), strokeWidth = 1f)
                    x += 24f
                }
                var y = 0f
                while (y < h) {
                    drawLine(gridColor, Offset(0f, y), Offset(w, y), strokeWidth = 1f)
                    y += 24f
                }
            }
        }

        val colCount = editCols.size
        val upperCols = project.upperCols
        if (project.sceneType != SCENE_OUTDOOR_OPEN) {
            for (col in 0 until colCount) {
                if (col < upperCols.size) {
                    val upperEl = upperCols[col]
                    if (!upperEl.isNaN()) {
                        val x0 = col / colCount.toFloat() * w
                        val x1 = (col + 1) / colCount.toFloat() * w
                        val yUpper = elToY(upperEl, config, h)
                        drawRect(Color(0x881A1F2E), topLeft = Offset(x0, 0f), size = androidx.compose.ui.geometry.Size(x1 - x0, yUpper))
                    }
                }
            }
        }
        for (col in 0 until colCount) {
            val relAz = config.azMinDeg + (col + 0.5) / colCount * (config.azMaxDeg - config.azMinDeg)
            val absAz = project.anchor.azOffsetDeg + relAz
            if (maxIncidenceDeg < 180.0 && abs(wrapDeg180(absAz - project.windowNormalAzDeg)) > maxIncidenceDeg) {
                val x0 = col / colCount.toFloat() * w
                val x1 = (col + 1) / colCount.toFloat() * w
                drawRect(Color(0xAA1A1F2E), topLeft = Offset(x0, 0f), size = androidx.compose.ui.geometry.Size(x1 - x0, h))
            }
        }

        val solidPath = Path()
        var solidStarted = false
        val openPath = Path()
        var openStarted = false
        val inferredPath = Path()
        var infStarted = false
        val extrap = fillUnmeasuredSkylineEdges(editCols)

        for (col in 0 until colCount) {
            val rawEl = editCols[col]
            val state = if (col < project.colStates.size) project.colStates[col] else COL_STATE_OPEN_CLEAR
            val drawEl = if (!rawEl.isNaN()) rawEl else extrap[col]
            if (drawEl.isNaN()) {
                solidStarted = false
                openStarted = false
                infStarted = false
                continue
            }
            val relAz = config.azMinDeg + (col + 0.5) / colCount * (config.azMaxDeg - config.azMinDeg)
            val x = relAzToX(relAz, config, w)
            val y = elToY(drawEl, config, h)

            when {
                rawEl.isNaN() || state == COL_STATE_INFERRED_EDGE -> {
                    solidStarted = false
                    openStarted = false
                    if (!infStarted) {
                        inferredPath.moveTo(x, y)
                        infStarted = true
                    } else {
                        inferredPath.lineTo(x, y)
                    }
                }
                state == COL_STATE_OPEN_CLEAR -> {
                    solidStarted = false
                    infStarted = false
                    if (!openStarted) {
                        openPath.moveTo(x, y)
                        openStarted = true
                    } else {
                        openPath.lineTo(x, y)
                    }
                }
                else -> {
                    openStarted = false
                    infStarted = false
                    if (!solidStarted) {
                        solidPath.moveTo(x, y)
                        solidStarted = true
                    } else {
                        solidPath.lineTo(x, y)
                    }
                }
            }
        }
        drawPath(
            openPath,
            SkyHorizon,
            style = Stroke(width = 3f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f))),
        )
        drawPath(
            inferredPath,
            Color(0xCCFF9F1C),
            style = Stroke(width = 2.5f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))),
        )
        drawPath(solidPath, Color.Red, style = Stroke(width = 3f))

        val trees = project.skylineTrees
        for (col in 0 until colCount) {
            if (col >= trees.size || !trees[col]) continue
            val el = editCols[col]
            if (el.isNaN()) continue
            val relAz = config.azMinDeg + (col + 0.5) / colCount * (config.azMaxDeg - config.azMinDeg)
            val x = relAzToX(relAz, config, w)
            val y = elToY(el, config, h)
            drawCircle(SkyHorizon, radius = 4f, center = Offset(x, y))
        }

        analysis?.let {
            drawSeasonTrack(it.winter, config, project.anchor.azOffsetDeg, w, h)
            drawSeasonTrack(it.cold, config, project.anchor.azOffsetDeg, w, h)
            drawSeasonTrack(it.summer, config, project.anchor.azOffsetDeg, w, h)
            for (bundle in listOf(it.winter, it.cold, it.summer)) {
                for (hour in 8..16) {
                    drawHourDot(bundle, hour * 60, config, project.anchor.azOffsetDeg, w, h)
                }
            }
        }

        for (event in project.sunEvents) {
            val hp = sunHorizontal(event.tUtcMs, project.latDeg, project.lonDeg)
            val relAz = wrapDeg180(hp.azimuthDeg - project.anchor.azOffsetDeg)
            if (relAz < config.azMinDeg || relAz > config.azMaxDeg) continue
            val x = relAzToX(relAz, config, w)
            val y = elToY(hp.altitudeDeg, config, h)
            drawCircle(
                color = if (event.type == "sun-in") SkyHorizon else SkyAlert,
                radius = 8f,
                center = Offset(x, y),
            )
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawSeasonTrack(
    season: SeasonTrackBundle,
    config: PanoConfig,
    windowNormalAzDeg: Double,
    plotW: Float,
    plotH: Float,
) {
    val color = Color(season.color)
    if (season.track.size < 2) return
    for (i in 1 until season.track.size) {
        val a = season.track[i - 1]
        val b = season.track[i]
        if (a.elDeg <= 0.0 || b.elDeg <= 0.0) continue
        val relA = wrapDeg180(a.azDeg - windowNormalAzDeg)
        val relB = wrapDeg180(b.azDeg - windowNormalAzDeg)
        if (relA < config.azMinDeg || relA > config.azMaxDeg || relB < config.azMinDeg || relB > config.azMaxDeg) continue
        if (abs(relA - relB) > 60.0) continue
        val ax = relAzToX(relA, config, plotW)
        val ay = elToY(a.elDeg, config, plotH)
        val bx = relAzToX(relB, config, plotW)
        val by = elToY(b.elDeg, config, plotH)
        val dashed = !(a.lit && b.lit)
        drawLine(
            color = color,
            start = Offset(ax, ay),
            end = Offset(bx, by),
            strokeWidth = 2.5f,
            pathEffect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(12f, 8f)) else null,
        )
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawHourDot(
    season: SeasonTrackBundle,
    minuteOfDay: Int,
    config: PanoConfig,
    windowNormalAzDeg: Double,
    plotW: Float,
    plotH: Float,
) {
    val pt = season.track.minByOrNull { abs(it.minuteOfDay - minuteOfDay) } ?: return
    if (pt.elDeg <= 0.0) return
    val relAz = wrapDeg180(pt.azDeg - windowNormalAzDeg)
    if (relAz < config.azMinDeg || relAz > config.azMaxDeg) return
    val x = relAzToX(relAz, config, plotW)
    val y = elToY(pt.elDeg, config, plotH)
    drawCircle(Color(season.color), radius = 5f, center = Offset(x, y))
}

private fun applyDragCol(cols: DoubleArray, col: Int, y: Float, height: Float, config: PanoConfig) {
    if (col !in cols.indices) return
    cols[col] = yToEl(y, height, config)
}

private fun xToCol(x: Float, width: Float, colCount: Int): Int {
    val t = (x / width).coerceIn(0f, 1f)
    return (t * colCount).toInt().coerceIn(0, colCount - 1)
}

private fun xToRelAz(x: Float, width: Float, config: PanoConfig): Double {
    val t = (x / width).coerceIn(0f, 1f)
    return config.azMinDeg + t * (config.azMaxDeg - config.azMinDeg)
}

private fun relAzToX(relAz: Double, config: PanoConfig, width: Float): Float {
    val t = ((relAz - config.azMinDeg) / (config.azMaxDeg - config.azMinDeg)).coerceIn(0.0, 1.0)
    return (t * width).toFloat()
}

private fun elToY(elDeg: Double, config: PanoConfig, height: Float): Float {
    val t = ((elDeg - config.elMinDeg) / (config.elMaxDeg - config.elMinDeg)).coerceIn(0.0, 1.0)
    return ((1.0 - t) * height).toFloat()
}

private fun yToEl(y: Float, height: Float, config: PanoConfig): Double {
    val t = (1.0 - y / height).coerceIn(0.0, 1.0)
    return config.elMinDeg + t * (config.elMaxDeg - config.elMinDeg)
}

private fun pickPhotoForRelAz(photos: List<CapturedPhotoMeta>, relAz: Double, hfov: Double): CapturedPhotoMeta? {
    val half = hfov / 2.0
    return photos
        .filter { abs(wrapDeg180(it.relYawDeg - relAz)) <= half }
        .minByOrNull { abs(wrapDeg180(it.relYawDeg - relAz)) }
}

private fun magneticPairs(photos: List<CapturedPhotoMeta>): List<Pair<com.luopan.sky.engine.Vec3, com.luopan.sky.engine.Vec3>> =
    photos.mapNotNull { photo ->
        val absR = photo.poseBefore.absR ?: photo.poseAfter.absR ?: return@mapNotNull null
        val gameR = photo.poseBefore.gameR ?: photo.poseAfter.gameR ?: return@mapNotNull null
        val absDir = worldAxes(absR, photo.displayRotation).forward
        val gameDir = worldAxes(gameR, photo.displayRotation).forward
        absDir to gameDir
    }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RoomLabelEditDialog(
    currentLabel: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    var draft by remember { mutableStateOf(currentLabel) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("标记房间名称") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    DEFAULT_ROOM_LABELS.forEach { label ->
                        FilterChip(
                            selected = draft == label,
                            onClick = { draft = label },
                            label = { Text(label) },
                        )
                    }
                }
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    label = { Text("自定义房间名") },
                    singleLine = true,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(draft.trim().ifBlank { currentLabel }) }) {
                Text("保存", color = SkyWarm)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

@Composable
private fun OverhangDialog(
    initial: OverhangRecord?,
    onDismiss: () -> Unit,
    onSave: (OverhangRecord?) -> Unit,
) {
    var depth by remember { mutableStateOf(initial?.depthM?.toString() ?: "1.2") }
    var heightAbove by remember { mutableStateOf(initial?.heightAboveM?.toString() ?: "1.4") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("挑檐参数") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(depth, { depth = it }, label = { Text("挑檐深度 (m)") })
                OutlinedTextField(heightAbove, { heightAbove = it }, label = { Text("挑檐高出窗中心 (m)") })
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val d = depth.toDoubleOrNull()
                val h = heightAbove.toDoubleOrNull()
                onSave(if (d != null && h != null) OverhangRecord(d, h) else null)
            }) {
                Text("保存")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

private suspend fun shareResult(
    context: android.content.Context,
    store: ProjectStore,
    projectId: String,
    memoryPano: PanoResult?,
    privacy: Boolean,
    useGlassSurface: Boolean = false,
) {
    val project = store.loadProject(projectId) ?: return
    val pano = when {
        privacy || project.projectMode != "scan" -> null
        memoryPano != null -> memoryPano
        else -> store.loadCachedPanorama(projectId, project.toPanoConfig())
    }
    val dir = File(context.cacheDir, "exports").also { it.mkdirs() }
    val file = File(dir, "result-$projectId.png")
    val cutoffs = sceneCutoffs(project.sceneType, useGlassSurface)
    writeResultPng(
        ResultRenderInput(
            project = project,
            pano = pano,
            privacyLineArtMode = privacy || project.projectMode == "manual",
            glassSurfaceOverride = useGlassSurface,
            maxIncidenceDeg = cutoffs.first,
            minSunElDeg = cutoffs.second,
        ),
        file,
    )
    val uri = FileProvider.getUriForFile(context, "${BuildConfig.APPLICATION_ID}.fileprovider", file)
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "image/png"
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    withContext(Dispatchers.Main) {
        context.startActivity(Intent.createChooser(intent, "分享结果图"))
    }
}

private suspend fun exportZip(context: android.content.Context, store: ProjectStore, projectId: String, floor: Int) {
    val dir = store.projectDir(projectId)
    val files = dir.listFiles()?.filter { it.isFile }?.map { it.name to it } ?: emptyList()
    val outDir = File(context.cacheDir, "exports").also { it.mkdirs() }
    val zipFile = File(outDir, "sky-$projectId-${floor}F.zip")
    StoredZipWriter.writeStoredZip(files, zipFile)
    val uri = FileProvider.getUriForFile(context, "${BuildConfig.APPLICATION_ID}.fileprovider", zipFile)
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "application/zip"
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    withContext(Dispatchers.Main) {
        context.startActivity(Intent.createChooser(intent, "分享数据包"))
    }
}
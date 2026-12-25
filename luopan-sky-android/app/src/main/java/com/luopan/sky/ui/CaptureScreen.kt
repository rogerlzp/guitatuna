package com.luopan.sky.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Looper
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.view.ScaleGestureDetector
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.core.ZoomState
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LiveData
import androidx.lifecycle.Observer
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.luopan.sky.capture.CameraIntrinsics
import com.luopan.sky.capture.CameraLensCatalog
import com.luopan.sky.capture.CaptureController
import com.luopan.sky.capture.CaptureMeasureMode
import com.luopan.sky.capture.CaptureSessionState
import com.luopan.sky.capture.GuidanceState
import com.luopan.sky.capture.OverhangPreset
import com.luopan.sky.capture.cameraSelectorForId
import com.luopan.sky.capture.discoverBackCameraLensCatalog
import com.luopan.sky.capture.effectiveFovForZoom
import com.luopan.sky.capture.readCameraIntrinsics
import com.luopan.sky.engine.ALL_SCENE_TYPES
import com.luopan.sky.engine.AzEl
import com.luopan.sky.engine.CircularHeadingFilter
import com.luopan.sky.engine.GLAZING_NONE
import com.luopan.sky.engine.GuidedTargetTracker
import com.luopan.sky.engine.MagneticAnomalyStatus
import com.luopan.sky.engine.NormalizedBox
import com.luopan.sky.engine.PanoConfig
import com.luopan.sky.engine.PinholeView
import com.luopan.sky.engine.PreviewFitMode
import com.luopan.sky.engine.PreviewViewportProjection
import com.luopan.sky.engine.SCENE_INDOOR_BAY
import com.luopan.sky.engine.SCENE_INDOOR_WINDOW
import com.luopan.sky.engine.SCENE_OUTDOOR_BALCONY
import com.luopan.sky.engine.SCENE_OUTDOOR_OPEN
import com.luopan.sky.engine.SightingPoint
import com.luopan.sky.engine.Vec3
import com.luopan.sky.engine.WINDOW_HEIGHT_ANCHORS
import com.luopan.sky.engine.WindowAreaEstimate
import com.luopan.sky.engine.anchorFromMagneticRelative
import com.luopan.sky.engine.anchorFromSunClick
import com.luopan.sky.engine.azElToVec
import com.luopan.sky.engine.blendPostureHeading
import com.luopan.sky.engine.buildHorizonProfileFromSightings
import com.luopan.sky.engine.cardinalDirectionText
import com.luopan.sky.engine.checkFrameQuality
import com.luopan.sky.engine.computeDecoupledCameraAzDeg
import com.luopan.sky.engine.computePreviewViewportProjection
import com.luopan.sky.engine.computeWindowAngularGeometry
import com.luopan.sky.engine.DEFAULT_CLEAR_HEIGHT_M
import com.luopan.sky.engine.defaultEvalRefPlane
import com.luopan.sky.engine.defaultSceneForRoom
import com.luopan.sky.engine.deriveColStates
import com.luopan.sky.engine.detectMagneticAnomaly
import com.luopan.sky.engine.detectSkyline
import com.luopan.sky.engine.detectSunCandidate
import com.luopan.sky.engine.dirToPixel
import com.luopan.sky.engine.estimateDistanceFromDoubleLine
import com.luopan.sky.engine.estimateDistanceFromSingleLine
import com.luopan.sky.engine.estimateWindowAreaFromDistance
import com.luopan.sky.engine.estimateWindowAreaFromHeightAnchor
import com.luopan.sky.engine.isOutdoorDaylight
import com.luopan.sky.engine.panoConfigForScene
import com.luopan.sky.engine.rollDeg
import com.luopan.sky.engine.roundAreaToHalfSqM
import com.luopan.sky.engine.sceneShortPrefix
import com.luopan.sky.engine.sceneTypeLabel
import com.luopan.sky.engine.skylineFromSegMap
import com.luopan.sky.engine.stitchPanorama
import com.luopan.sky.engine.vecToAzEl
import com.luopan.sky.engine.worldAxes
import com.luopan.sky.engine.wrapDeg180
import com.luopan.sky.engine.wrapDeg360
import com.luopan.sky.project.AnchorRecord
import com.luopan.sky.project.DEFAULT_ROOM_LABELS
import com.luopan.sky.project.ProjectStore
import com.luopan.sky.project.SkyCaptureProject
import com.luopan.sky.project.WindowOverviewRecord
import com.luopan.sky.project.defaultHouseName
import com.luopan.sky.sensors.BarometerTracker
import com.luopan.sky.sensors.OrientationTracker
import com.luopan.sky.sensors.getDeclinationDeg
import com.luopan.sky.sensors.getGeomagneticRef
import com.luopan.sky.vision.TfliteSkySegmenter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private fun orientedFov(base: CameraIntrinsics, zoomRatio: Float, displayRotation: Int): Pair<Double, Double> {
    val (longFov, shortFov) = effectiveFovForZoom(base, zoomRatio)
    val isPortrait = displayRotation == 0 || displayRotation == 2
    return if (isPortrait) shortFov to longFov else longFov to shortFov
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun CaptureScreen(
    store: ProjectStore,
    setup: CaptureSetupParams,
    onLocationChange: (Double, Double, String) -> Unit,
    @Suppress("UNUSED_PARAMETER")
    onHistory: () -> Unit,
    onManualSetup: () -> Unit,
    onOpenHouse: (String) -> Unit,
    onExitApp: () -> Unit,
    onFinished: (String) -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val rootView = LocalView.current

    val controller = remember { CaptureController() }
    val guidedTracker = remember { GuidedTargetTracker() }

    val isDaylightNow = remember(setup.latDeg, setup.lonDeg) {
        isOutdoorDaylight(System.currentTimeMillis(), setup.latDeg, setup.lonDeg)
    }
    var sessionState by remember(setup.sessionNonce) {
        mutableStateOf(
            CaptureSessionState(
                mode = if (isDaylightNow) CaptureMeasureMode.PHOTO_OUTDOOR else CaptureMeasureMode.SIGHT_OR_OPEN,
            ),
        )
    }
    val headingFilter = remember { CircularHeadingFilter() }
    var liveAzEl by remember { mutableStateOf<AzEl?>(null) }
    var liveRollDeg by remember { mutableFloatStateOf(0f) }
    var isFlatPosture by remember { mutableStateOf(false) }
    var lockedWindowNormalAzDeg by remember(setup.sessionNonce) { mutableStateOf<Double?>(null) }
    var gameYawAtLockDeg by remember(setup.sessionNonce) { mutableStateOf<Double?>(null) }
    var biasAtLockDeg by remember(setup.sessionNonce) { mutableStateOf(0.0) }
    var latestGameYawDeg by remember(setup.sessionNonce) { mutableStateOf<Double?>(null) }
    var windowNormalSource by remember(setup.sessionNonce) { mutableStateOf("coupled_camera") }
    var currentSceneType by remember(setup.sessionNonce) {
        val mapped = when (setup.windowKind) {
            "bay" -> SCENE_INDOOR_BAY
            "balcony" -> SCENE_OUTDOOR_BALCONY
            "open" -> SCENE_OUTDOOR_OPEN
            else -> defaultSceneForRoom(setup.roomLabel)
        }
        mutableStateOf(mapped)
    }
    var previewWidthPx by remember { mutableIntStateOf(0) }
    var previewHeightPx by remember { mutableIntStateOf(0) }
    var manualBiasDeg by remember(setup.sessionNonce) { mutableStateOf(0.0) }
    var showArSunArc by remember { mutableStateOf(true) }
    var showCalibDialog by remember { mutableStateOf(false) }
    var liveHeadingSource by remember { mutableStateOf("rotvec") }
    var liveFieldUt by remember { mutableStateOf(48.0) }
    var liveMagAcc by remember { mutableIntStateOf(2) }
    var photoStartCalibratedAz by remember(setup.sessionNonce) { mutableStateOf<Double?>(null) }
    var magStatus by remember { mutableStateOf(MagneticAnomalyStatus(false, null)) }
    var showOverhangBar by remember { mutableStateOf(false) }

    var guidance by remember {
        mutableStateOf(
            GuidanceState(false, "镜头紧贴窗玻璃，只拍窗外天空和楼顶", 0.0, 0.0, 0.0, 0.0),
        )
    }
    var inFlight by remember { mutableStateOf(false) }
    var hasCamera by remember { mutableStateOf(false) }
    var cameraReady by remember { mutableStateOf(false) }
    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }
    var previewUseCase by remember { mutableStateOf<Preview?>(null) }
    var displayRotation by remember { mutableIntStateOf(0) }
    var previewView by remember { mutableStateOf<PreviewView?>(null) }
    var sessionProjectId by remember { mutableStateOf<String?>(null) }
    var showCityPicker by remember { mutableStateOf(false) }
    var cityLabel by remember { mutableStateOf(setup.cityLabel) }
    var qualityHint by remember { mutableStateOf<String?>(null) }
    var zoomRatio by remember { mutableFloatStateOf(1f) }
    var minZoomRatio by remember { mutableFloatStateOf(1f) }
    var maxZoomRatio by remember { mutableFloatStateOf(4f) }
    var baseIntrinsics by remember { mutableStateOf<CameraIntrinsics?>(null) }
    var boundCamera by remember { mutableStateOf<Camera?>(null) }
    var lensCatalog by remember { mutableStateOf<CameraLensCatalog?>(null) }
    var activeCameraId by remember { mutableStateOf("") }
    var usingStandaloneUw by remember { mutableStateOf(false) }
    var pendingMainZoom by remember { mutableStateOf<Float?>(null) }
    var blacklistedCameraIds by remember { mutableStateOf(setOf<String>()) }
    var initialWideApplied by remember(setup.sessionNonce) { mutableStateOf(false) }
    var fitMode by remember { mutableStateOf(PreviewFitMode.FIT_UNCROPPED) }
    var rawStreamLongOverShort by remember { mutableStateOf<Double?>(null) }
    var pendingOverview by remember(setup.sessionNonce) { mutableStateOf<WindowOverviewRecord?>(null) }
    var overviewEditMode by remember { mutableStateOf(false) }
    var overviewBox by remember(setup.sessionNonce) { mutableStateOf(NormalizedBox(0.18, 0.22, 0.82, 0.78)) }
    var overviewAnchorMode by remember { mutableStateOf("height_preset") }
    var overviewHeightIdx by remember { mutableIntStateOf(1) }
    var overviewBottomElDeg by remember { mutableStateOf<Double?>(null) }
    var overviewTopElDeg by remember { mutableStateOf<Double?>(null) }
    var showManualOverviewDialog by remember { mutableStateOf(false) }
    var manualWidthText by remember { mutableStateOf("2.0") }
    var manualHeightText by remember { mutableStateOf("1.5") }
    var stableSinceMs by remember { mutableStateOf(0L) }
    var autoBurst by remember { mutableStateOf(false) }
    var baroFeedback by remember { mutableStateOf<String?>(null) }
    var baroDisplayTick by remember { mutableIntStateOf(0) }
    var gameRHud by remember { mutableStateOf<FloatArray?>(null) }
    var currentRoomLabel by remember(setup.sessionNonce) {
        mutableStateOf(setup.roomLabel.ifBlank { "客厅阳台" })
    }
    var existingHouseCount by remember(setup.houseId, setup.sessionNonce) { mutableIntStateOf(0) }
    var showRoomPicker by remember { mutableStateOf(false) }
    var showDiscardDialog by remember { mutableStateOf(false) }
    var lastBackPressMs by remember { mutableStateOf(0L) }

    val geoRef = remember(setup.latDeg, setup.lonDeg) {
        getGeomagneticRef(setup.latDeg, setup.lonDeg, System.currentTimeMillis())
    }
    val declinationDeg = geoRef.declinationDeg

    fun projectIdOrCreate(): String {
        val existing = sessionProjectId
        if (existing != null) return existing
        val id = store.newProjectId()
        sessionProjectId = id
        store.projectDir(id).mkdirs()
        return id
    }

    val tracker = remember { OrientationTracker(context) }
    val barometer = remember { BarometerTracker(context) }
    val cameraExecutor = remember { Executors.newSingleThreadExecutor() }

    DisposableEffect(Unit) {
        tracker.start()
        barometer.start()
        onDispose {
            tracker.stop()
            barometer.stop()
            cameraExecutor.shutdown()
        }
    }

    LaunchedEffect(setup.houseId, setup.sessionNonce) {
        existingHouseCount = if (setup.houseId.isBlank()) {
            0
        } else {
            withContext(Dispatchers.Default) { store.listHouseProjects(setup.houseId).size }
        }
    }

    LaunchedEffect(baroFeedback) {
        if (baroFeedback == null) return@LaunchedEffect
        delay(2200)
        baroFeedback = null
    }

    LaunchedEffect(barometer.hasBarometer) {
        if (!barometer.hasBarometer) return@LaunchedEffect
        while (isActive) {
            baroDisplayTick++
            delay(500)
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted -> hasCamera = granted }

    LaunchedEffect(Unit) {
        hasCamera = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        if (!hasCamera) {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    val locationManager = remember { context.getSystemService(LocationManager::class.java) }

    fun tryCoarseLocate() {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) return
        var resolved = false
        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                if (resolved) return
                resolved = true
                val lat = kotlin.math.round(location.latitude * 100.0) / 100.0
                val lon = kotlin.math.round(location.longitude * 100.0) / 100.0
                cityLabel = ""
                onLocationChange(lat, lon, "")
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
            locationManager?.requestLocationUpdates(
                LocationManager.NETWORK_PROVIDER,
                0L,
                0f,
                listener,
                Looper.getMainLooper(),
            )
            android.os.Handler(Looper.getMainLooper()).postDelayed({
                try {
                    locationManager?.removeUpdates(listener)
                } catch (_: Exception) {
                }
            }, 5_000L)
        } catch (_: SecurityException) {
        }
    }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) tryCoarseLocate()
    }

    fun applyZoom(ratio: Float) {
        val zoomLocked = (sessionState.photoCount > 0 || inFlight) && sessionState.mode == CaptureMeasureMode.PHOTO_OUTDOOR
        if (zoomLocked) return
        val cam = boundCamera ?: return
        val base = baseIntrinsics ?: return
        val minZ = cam.cameraInfo.zoomState.value?.minZoomRatio ?: 1f
        val maxZ = (cam.cameraInfo.zoomState.value?.maxZoomRatio ?: 4f).coerceAtMost(4f)
        val target = ratio.coerceIn(minZ, maxZ.coerceAtLeast(minZ))
        cam.cameraControl.setZoomRatio(target)
        zoomRatio = target
        val (h, v) = orientedFov(base, target, displayRotation)
        controller.updateFov(h, v)
    }

    LaunchedEffect(previewView, fitMode) {
        previewView?.scaleType = if (fitMode == PreviewFitMode.FIT_UNCROPPED) {
            PreviewView.ScaleType.FIT_CENTER
        } else {
            PreviewView.ScaleType.FILL_CENTER
        }
    }

    val zoomLockedState = androidx.compose.runtime.rememberUpdatedState(
        (sessionState.photoCount > 0 || inFlight) && sessionState.mode == CaptureMeasureMode.PHOTO_OUTDOOR,
    )
    val currentZoomState = androidx.compose.runtime.rememberUpdatedState(zoomRatio)
    val minZoomState = androidx.compose.runtime.rememberUpdatedState(minZoomRatio)
    val maxZoomState = androidx.compose.runtime.rememberUpdatedState(maxZoomRatio)
    val overviewEditModeState = androidx.compose.runtime.rememberUpdatedState(overviewEditMode)

    DisposableEffect(previewView) {
        val pv = previewView ?: return@DisposableEffect onDispose { }
        var lastZoomApplyMs = 0L
        val detector = ScaleGestureDetector(
            context,
            object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
                override fun onScale(detector: ScaleGestureDetector): Boolean {
                    if (zoomLockedState.value) return false
                    val now = SystemClock.uptimeMillis()
                    if (now - lastZoomApplyMs < 16L) return true
                    val minZ = minZoomState.value
                    val maxZ = maxZoomState.value.coerceAtLeast(minZ).coerceAtMost(4f)
                    val next = (currentZoomState.value * detector.scaleFactor).coerceIn(minZ, maxZ)
                    lastZoomApplyMs = now
                    applyZoom(next)
                    return true
                }
            },
        )
        pv.setOnTouchListener { _, event ->
            if (overviewEditModeState.value) return@setOnTouchListener false
            detector.onTouchEvent(event)
            true
        }
        onDispose {
            pv.setOnTouchListener(null)
        }
    }

    DisposableEffect(hasCamera, previewView, lifecycleOwner, usingStandaloneUw, blacklistedCameraIds) {
        val pv = previewView
        if (!hasCamera || pv == null) {
            return@DisposableEffect onDispose { }
        }
        var disposed = false
        var boundProvider: ProcessCameraProvider? = null
        var observedZoom: LiveData<ZoomState>? = null
        var zoomObserver: Observer<ZoomState>? = null

        pv.scaleType = if (fitMode == PreviewFitMode.FIT_UNCROPPED) {
            PreviewView.ScaleType.FIT_CENTER
        } else {
            PreviewView.ScaleType.FILL_CENTER
        }

        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            if (disposed) return@addListener
            val provider = try {
                future.get()
            } catch (_: Exception) {
                return@addListener
            }
            if (disposed) return@addListener
            boundProvider = provider
            val resSelector = ResolutionSelector.Builder()
                .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
                .build()
            val preview = Preview.Builder()
                .setResolutionSelector(resSelector)
                .build()
            val rotation = pv.display?.rotation ?: 0
            displayRotation = rotation
            val capture = ImageCapture.Builder()
                .setResolutionSelector(resSelector)
                .setTargetRotation(rotation)
                .build()

            val existingCatalog = lensCatalog
            val standaloneUw = existingCatalog?.standaloneUltraWide?.takeIf { it.cameraId !in blacklistedCameraIds }
            val wantStandalone = usingStandaloneUw && standaloneUw != null
            val selector = if (wantStandalone) {
                cameraSelectorForId(standaloneUw!!.cameraId)
            } else {
                CameraSelector.DEFAULT_BACK_CAMERA
            }

            provider.unbindAll()
            val camera = try {
                provider.bindToLifecycle(lifecycleOwner, selector, preview, capture)
            } catch (_: Exception) {
                if (wantStandalone && standaloneUw != null) {
                    blacklistedCameraIds = blacklistedCameraIds + standaloneUw.cameraId
                    usingStandaloneUw = false
                    pendingMainZoom = null
                    Toast.makeText(context, "独立超广角切换受限，已回退主摄", Toast.LENGTH_SHORT).show()
                }
                return@addListener
            }
            preview.setSurfaceProvider(pv.surfaceProvider)
            boundCamera = camera
            activeCameraId = try {
                androidx.camera.camera2.interop.Camera2CameraInfo.from(camera.cameraInfo).cameraId
            } catch (_: Exception) {
                ""
            }
            if (!wantStandalone) {
                lensCatalog = discoverBackCameraLensCatalog(context, provider.availableCameraInfos, camera.cameraInfo)
            }
            val intrinsics = readCameraIntrinsics(context, camera.cameraInfo)
            baseIntrinsics = intrinsics
            val zVal = camera.cameraInfo.zoomState.value
            val minZoom = zVal?.minZoomRatio ?: 1f
            val maxZoom = (zVal?.maxZoomRatio ?: 4f).coerceAtMost(4f)
            minZoomRatio = minZoom
            maxZoomRatio = maxZoom
            val queuedMainZoom = if (!wantStandalone) pendingMainZoom else null
            pendingMainZoom = null
            val initialZoom = when {
                wantStandalone -> minZoom
                queuedMainZoom != null -> queuedMainZoom.coerceIn(minZoom, maxZoom.coerceAtLeast(minZoom))
                !initialWideApplied && minZoom <= 0.75f && sessionState.photoCount == 0 -> {
                    initialWideApplied = true
                    minZoom
                }
                else -> 1f.coerceIn(minZoom, maxZoom.coerceAtLeast(minZoom))
            }
            camera.cameraControl.setZoomRatio(initialZoom)
            zoomRatio = initialZoom
            val (hfov, vfov) = orientedFov(intrinsics, initialZoom, rotation)
            controller.updateFov(hfov, vfov)
            pv.post {
                val resInfo = preview.resolutionInfo
                val res = resInfo?.resolution
                if (res != null && res.height > 0 && res.width > 0) {
                    val longSide = maxOf(res.width, res.height).toDouble()
                    val shortSide = minOf(res.width, res.height).toDouble()
                    if (shortSide > 0.0) rawStreamLongOverShort = longSide / shortSide
                }
            }
            val obs = Observer<ZoomState> { state ->
                if (disposed) return@Observer
                minZoomRatio = state.minZoomRatio
                maxZoomRatio = state.maxZoomRatio.coerceAtMost(4f)
                zoomRatio = state.zoomRatio
                if (!wantStandalone && !initialWideApplied && state.minZoomRatio <= 0.75f && sessionState.photoCount == 0 && !inFlight) {
                    initialWideApplied = true
                    camera.cameraControl.setZoomRatio(state.minZoomRatio)
                    zoomRatio = state.minZoomRatio
                }
                val (h, v) = orientedFov(intrinsics, zoomRatio, displayRotation)
                controller.updateFov(h, v)
            }
            zoomObserver = obs
            observedZoom = camera.cameraInfo.zoomState
            observedZoom?.observe(lifecycleOwner, obs)
            previewUseCase = preview
            imageCapture = capture
            cameraReady = true
        }, ContextCompat.getMainExecutor(context))

        onDispose {
            disposed = true
            zoomObserver?.let { obs -> observedZoom?.removeObserver(obs) }
            try {
                boundProvider?.unbindAll()
            } catch (_: Exception) {
            }
            boundCamera = null
            previewUseCase = null
            imageCapture = null
            cameraReady = false
        }
    }

    LaunchedEffect(Unit) {
        var refGameAz: Double? = null
        var refAbsAz: Double? = null
        var refTimestampMs = SystemClock.elapsedRealtime()
        var stationarySinceMs = 0L
        while (isActive) {
            val snap = tracker.snapshot()
            gameRHud = snap.gameR
            val rot = previewView?.display?.rotation ?: displayRotation
            if (rot != displayRotation) {
                displayRotation = rot
                previewUseCase?.targetRotation = rot
                imageCapture?.targetRotation = rot
                baseIntrinsics?.let { base ->
                    val (h, v) = orientedFov(base, zoomRatio, rot)
                    controller.updateFov(h, v)
                }
            }
            if (rawStreamLongOverShort == null) {
                val res = previewUseCase?.resolutionInfo?.resolution
                if (res != null && res.width > 0 && res.height > 0) {
                    val longSide = maxOf(res.width, res.height).toDouble()
                    val shortSide = minOf(res.width, res.height).toDouble()
                    if (shortSide > 0.0) rawStreamLongOverShort = longSide / shortSide
                }
            }
            val currentGameYaw = snap.gameR?.let { gMat ->
                val gf = worldAxes(gMat, rot)
                blendPostureHeading(gf.forward, gf.up).headingDeg
            }
            latestGameYawDeg = currentGameYaw

            val azMat = snap.absR ?: snap.gameR
            val elMat = snap.gameR ?: snap.absR
            if (azMat != null && elMat != null) {
                val azFrame = worldAxes(azMat, rot)
                val elFrame = worldAxes(elMat, rot)
                val posture = blendPostureHeading(azFrame.forward, azFrame.up)
                val elPosture = vecToAzEl(elFrame.forward).elDeg
                val rawTrue = if (snap.absR != null) {
                    wrapDeg360(posture.headingDeg + declinationDeg)
                } else {
                    posture.headingDeg
                }
                val filteredTrue = headingFilter.update(rawTrue, snap.angularSpeedDegS)
                val lockedW = lockedWindowNormalAzDeg
                val gAtLock = gameYawAtLockDeg
                val lockBiasDelta = manualBiasDeg - biasAtLockDeg
                val calibratedAz = when {
                    lockedW != null && gAtLock != null && currentGameYaw != null ->
                        computeDecoupledCameraAzDeg(lockedW, gAtLock, currentGameYaw, lockBiasDelta)
                    lockedW != null ->
                        wrapDeg360(lockedW + lockBiasDelta)
                    else ->
                        wrapDeg360(filteredTrue + manualBiasDeg)
                }
                liveAzEl = AzEl(calibratedAz, elPosture)
                liveRollDeg = rollDeg(elFrame).toFloat()
                isFlatPosture = posture.isFlatPosture
            }
            liveHeadingSource = snap.headingSource
            liveFieldUt = snap.magFieldUt
            liveMagAcc = snap.magAccuracy

            val nowMs = SystemClock.elapsedRealtime()
            if (snap.angularSpeedDegS < 2.0) {
                if (stationarySinceMs == 0L) stationarySinceMs = nowMs
            } else {
                stationarySinceMs = 0L
            }
            val shouldResetRef = (nowMs - refTimestampMs >= 4_000L) ||
                (stationarySinceMs > 0L && nowMs - stationarySinceMs >= 2_000L)
            val aAz = snap.absR?.let { aMat ->
                val af = worldAxes(aMat, rot)
                blendPostureHeading(af.forward, af.up).headingDeg
            }
            var gyroDelta = 0.0
            var magDelta = 0.0
            if (currentGameYaw != null && aAz != null) {
                if (refGameAz == null || refAbsAz == null || shouldResetRef) {
                    refGameAz = currentGameYaw
                    refAbsAz = aAz
                    refTimestampMs = nowMs
                } else {
                    gyroDelta = wrapDeg180(currentGameYaw - refGameAz)
                    magDelta = wrapDeg180(aAz - refAbsAz)
                }
            }
            val detectedMag = detectMagneticAnomaly(
                magFieldUt = snap.magFieldUt,
                magAccuracy = snap.magAccuracy,
                gyroDeltaDeg = gyroDelta,
                magDeltaDeg = magDelta,
                expectedFieldUt = geoRef.expectedFieldUt,
                measuredDipDeg = snap.magDipDeg,
                expectedDipDeg = geoRef.expectedDipDeg,
            )
            magStatus = detectedMag
            if (detectedMag.anomalous && !sessionState.magAnomalySeen) {
                sessionState = sessionState.copy(magAnomalySeen = true)
            }

            val evaluated = controller.evaluateGuidance(snap, rot, controller.hfovDeg)
            val newPhotoCount = controller.capturedPhotos().size
            val allowAuto = newPhotoCount > 0 && autoBurst && sessionState.mode == CaptureMeasureMode.PHOTO_OUTDOOR
            guidance = if (allowAuto) {
                evaluated
            } else {
                evaluated.copy(canAutoTrigger = false)
            }
            if (newPhotoCount != sessionState.photoCount) {
                sessionState = sessionState.copy(photoCount = newPhotoCount)
            }
            delay(40)
        }
    }

    LaunchedEffect(guidance.angularSpeedDegS, autoBurst, sessionState.photoCount) {
        if (!autoBurst || sessionState.photoCount == 0) {
            stableSinceMs = 0L
            return@LaunchedEffect
        }
        val now = SystemClock.elapsedRealtime()
        if (guidance.angularSpeedDegS < 8.0) {
            if (stableSinceMs == 0L) stableSinceMs = now
        } else {
            stableSinceMs = 0L
        }
    }

    fun takePhoto(force: Boolean, guidedDotId: Int?, onDone: (Boolean) -> Unit) {
        val capture = imageCapture ?: return onDone(false)
        if (inFlight) return onDone(false)
        val snapBefore = tracker.snapshot()
        val poseBefore = controller.poseFromSnapshot(snapBefore, displayRotation) ?: return onDone(false)
        val relYaw = poseBefore.relYawDeg
        inFlight = true
        val dir = store.projectDir(projectIdOrCreate())
        val tmp = File(context.cacheDir, "capture-tmp-${System.currentTimeMillis()}.jpg")
        val outName = "photo-${String.format("%03d", controller.capturedPhotos().size + 1)}.jpg"
        val outFile = File(dir, outName)
        val output = ImageCapture.OutputFileOptions.Builder(tmp).build()
        capture.takePicture(
            output,
            cameraExecutor,
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                    scope.launch(Dispatchers.Default) {
                        val processed = try {
                            controller.processCapturedImage(tmp, outFile)
                        } catch (_: Exception) {
                            inFlight = false
                            withContext(Dispatchers.Main) { onDone(false) }
                            return@launch
                        } finally {
                            tmp.delete()
                        }
                        val snapAfter = tracker.snapshot()
                        val poseAfter = controller.poseFromSnapshot(snapAfter, displayRotation) ?: poseBefore
                        val meta = controller.recordCapturedPhoto(
                            fileName = outName,
                            relYawDeg = relYaw,
                            displayRotation = displayRotation,
                            poseBefore = poseBefore,
                            poseAfter = poseAfter,
                            processed = processed,
                            force = force,
                            zoomRatio = zoomRatio,
                            cameraId = activeCameraId,
                        )
                        if (meta != null && guidedDotId != null) {
                            guidedTracker.markCaptured(guidedDotId)
                        }
                        var thumbHint: String? = null
                        if (meta != null && outFile.isFile) {
                            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = 8 }
                            val thumbBmp = BitmapFactory.decodeFile(outFile.absolutePath, decodeOpts)
                            if (thumbBmp != null) {
                                val tw = thumbBmp.width.coerceAtLeast(1)
                                val th = thumbBmp.height.coerceAtLeast(1)
                                val argb = IntArray(tw * th)
                                thumbBmp.getPixels(argb, 0, tw, 0, 0, tw, th)
                                thumbBmp.recycle()
                                val q = checkFrameQuality(argb, tw, th)
                                if (!q.ok) thumbHint = q.hint
                            }
                        }
                        inFlight = false
                        withContext(Dispatchers.Main) {
                            sessionState = sessionState.copy(photoCount = controller.capturedPhotos().size)
                            if (meta != null) {
                                rootView.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                                if (thumbHint != null) qualityHint = thumbHint
                            }
                            onDone(meta != null)
                        }
                    }
                }

                override fun onError(exception: ImageCaptureException) {
                    tmp.delete()
                    inFlight = false
                    onDone(false)
                }
            },
        )
    }

    fun beginSessionFromSnapshot() {
        val snap = tracker.snapshot()
        val gameR = snap.gameR ?: return
        val frame = worldAxes(gameR, displayRotation)
        val az = vecToAzEl(frame.forward).azDeg
        photoStartCalibratedAz = liveAzEl?.azDeg
        controller.beginSession(
            yaw0Game = az,
            startAbsForwardAz = liveAzEl?.azDeg ?: snap.absR?.let {
                wrapDeg360(vecToAzEl(worldAxes(it, displayRotation).forward).azDeg + declinationDeg)
            } ?: az,
            hfov = controller.hfovDeg,
            vfov = controller.vfovDeg,
            sceneType = currentSceneType,
        )
    }

    fun captureOverviewWindow(est: WindowAreaEstimate) {
        val capture = imageCapture
        val dir = store.projectDir(projectIdOrCreate())
        val normalAz = liveAzEl?.azDeg ?: 180.0
        val record = WindowOverviewRecord(
            overviewFileName = "overview.jpg",
            hfovDeg = controller.hfovDeg,
            vfovDeg = controller.vfovDeg,
            zoomRatio = zoomRatio,
            cameraId = activeCameraId,
            cameraPitchDeg = liveAzEl?.elDeg ?: 0.0,
            cameraRollDeg = liveRollDeg.toDouble(),
            standDistanceM = est.distanceM,
            windowApertureBox = overviewBox.normalized(),
            estimatedWindowWidthM = est.widthM,
            estimatedWindowHeightM = est.heightM,
            estimatedWindowAreaM2 = est.roundedAreaM2,
            areaUncertaintyPct = est.uncertaintyPct,
            areaEstimateSource = est.source,
        )
        if (capture == null || !cameraReady) {
            pendingOverview = record
            overviewEditMode = false
            val dText = est.distanceM?.let { String.format(java.util.Locale.US, "%.1fm", it) } ?: "未标距"
            Toast.makeText(
                context,
                "已记录窗洞面积 约${record.estimatedWindowAreaM2}㎡（$dText）",
                Toast.LENGTH_SHORT,
            ).show()
            return
        }
        inFlight = true
        val tmp = File(context.cacheDir, "overview-tmp-${System.currentTimeMillis()}.jpg")
        val outFile = File(dir, "overview.jpg")
        val output = ImageCapture.OutputFileOptions.Builder(tmp).build()
        capture.takePicture(
            output,
            cameraExecutor,
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                    scope.launch(Dispatchers.Default) {
                        try {
                            controller.processCapturedImage(tmp, outFile)
                        } catch (_: Exception) {
                        } finally {
                            tmp.delete()
                        }
                        inFlight = false
                        withContext(Dispatchers.Main) {
                            pendingOverview = record
                            overviewEditMode = false
                            rootView.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                            if (lockedWindowNormalAzDeg == null) {
                                lockedWindowNormalAzDeg = normalAz
                                gameYawAtLockDeg = latestGameYawDeg
                                biasAtLockDeg = manualBiasDeg
                                windowNormalSource = "overview_frame"
                            }
                            Toast.makeText(
                                context,
                                "已拍窗洞全景 · 约${record.estimatedWindowAreaM2}㎡（±${record.areaUncertaintyPct}%）",
                                Toast.LENGTH_SHORT,
                            ).show()
                        }
                    }
                }

                override fun onError(exception: ImageCaptureException) {
                    tmp.delete()
                    inFlight = false
                    pendingOverview = record
                    overviewEditMode = false
                }
            },
        )
    }

    fun discardCurrentCapture() {
        controller.resetSession()
        guidedTracker.reset()
        autoBurst = false
        photoStartCalibratedAz = null
        pendingOverview = null
        overviewEditMode = false
        sessionState = sessionState.copy(photoCount = 0).clearSighting()
        qualityHint = null
        val oldId = sessionProjectId
        sessionProjectId = null
        if (oldId != null) {
            scope.launch(Dispatchers.Default) { store.deleteProject(oldId) }
        }
    }

    fun finishPhotoCapture() {
        if (sessionState.computing || inFlight) return
        sessionState = sessionState.copy(computing = true)
        controller.autoScanning = false
        val id = projectIdOrCreate()
        val floor = if (setup.houseId.isNotBlank()) {
            setup.floor
        } else {
            barometer.currentEstimate()?.estimatedFloor ?: setup.floor
        }
        val activeSetup = setup.copy(roomLabel = currentRoomLabel)
        val hasExplicitBearing = lockedWindowNormalAzDeg != null || abs(manualBiasDeg) >= 0.5
        val calibratedAz = photoStartCalibratedAz ?: liveAzEl?.azDeg ?: controller.startAbsForwardAzDeg
        finishCapture(
            scope = scope,
            context = context,
            store = store,
            setup = activeSetup,
            controller = controller,
            projectId = id,
            defaultFloor = floor,
            calibratedStartTrueAzDeg = calibratedAz,
            preferCalibratedAz = hasExplicitBearing,
            magAnomalyFlag = sessionState.magAnomalySeen,
            sceneType = currentSceneType,
            lockedWindowNormalAzDeg = lockedWindowNormalAzDeg,
            windowNormalSource = if (lockedWindowNormalAzDeg != null) windowNormalSource else "coupled_camera",
            windowOverview = pendingOverview,
        ) { finishedId ->
            sessionState = sessionState.copy(computing = false)
            onFinished(finishedId)
        }
    }

    fun finishSightOrOpenReport() {
        if (sessionState.computing || !sessionState.canGenerateSightReport) return
        val snapshotState = sessionState
        sessionState = snapshotState.copy(computing = true)
        val effectiveFloor = if (setup.houseId.isNotBlank()) {
            setup.floor
        } else {
            barometer.currentEstimate()?.estimatedFloor ?: setup.floor
        }
        val activeSetup = setup.copy(roomLabel = currentRoomLabel)
        val liveAz = liveAzEl?.azDeg
        val lockedNormal = lockedWindowNormalAzDeg
        val chosenScene = currentSceneType
        val chosenNormalSource = if (lockedNormal != null) windowNormalSource else "coupled_camera"
        val overviewSnapshot = pendingOverview
        val preCreatedId = sessionProjectId
        scope.launch(Dispatchers.Default) {
            val id = preCreatedId ?: store.newProjectId()
            val nowMs = System.currentTimeMillis()
            val normalAz = snapshotState.resolvedNormalAzDeg(liveAz, lockedNormal)
            val anchorAz = normalAz
            val config = panoConfigForScene(chosenScene)
            val profile = buildHorizonProfileFromSightings(
                points = snapshotState.sightingPoints,
                windowNormalAzDeg = anchorAz,
                hasClearBase = snapshotState.hasClearFrontBase,
                config = config,
            )
            val pureOpenFront = snapshotState.hasClearFrontBase && snapshotState.blockPoints.isEmpty()
            val modeName = if (pureOpenFront) "open_front" else "sight"
            val anchorSource = if (pureOpenFront) "magnetic" else "sight"
            val anchorDelta = if (snapshotState.magAnomalySeen) 10.0 else if (pureOpenFront) 5.0 else 3.0
            val persistedPoints = buildList {
                if (snapshotState.hasClearFrontBase) {
                    add(SightingPoint(snapshotState.clearFrontAzDeg ?: anchorAz, 0.0, label = "前方开阔", tag = "clear"))
                }
                addAll(snapshotState.sightingPoints)
            }
            val project = SkyCaptureProject(
                id = id,
                projectMode = modeName,
                createdAtUtcMs = nowMs,
                latDeg = activeSetup.latDeg,
                lonDeg = activeSetup.lonDeg,
                cityLabel = activeSetup.cityLabel,
                tzOffsetMinutes = activeSetup.tzOffsetMinutes,
                yaw0GameDeg = 0.0,
                startAbsForwardAzDeg = anchorAz,
                hfovDeg = controller.hfovDeg,
                vfovDeg = controller.vfovDeg,
                photos = emptyList(),
                manualBuildings = emptyList(),
                skylineCols = profile.skylineCols,
                skylineTrees = BooleanArray(config.width) { false },
                upperCols = DoubleArray(config.width) { Double.NaN },
                anchor = AnchorRecord(anchorSource, anchorAz, anchorDelta, false),
                windowNormalAzDeg = normalAz,
                overhang = if (chosenScene == SCENE_OUTDOOR_OPEN) null else (snapshotState.overhangPreset.record ?: activeSetup.overhang),
                sunEvents = emptyList(),
                floor = effectiveFloor,
                windowKind = activeSetup.windowKind,
                houseId = activeSetup.houseId.ifBlank { id },
                houseName = activeSetup.houseName.ifBlank { defaultHouseName(nowMs, activeSetup.cityLabel) },
                roomLabel = activeSetup.roomLabel.ifBlank { "客厅阳台" },
                sightingPoints = persistedPoints,
                colStates = profile.colStates,
                magAnomalyFlag = snapshotState.magAnomalySeen,
                sceneType = chosenScene,
                evalRefPlane = defaultEvalRefPlane(chosenScene),
                windowNormalSource = chosenNormalSource,
                cameraToWindowYawDeg = wrapDeg180(anchorAz - normalAz),
                panoAzMinDeg = config.azMinDeg,
                panoAzMaxDeg = config.azMaxDeg,
                panoElMaxDeg = config.elMaxDeg,
                windowOverview = overviewSnapshot,
                glazingType = GLAZING_NONE,
            )
            store.saveProject(project)
            withContext(Dispatchers.Main) {
                sessionState = sessionState.copy(computing = false)
                onFinished(id)
            }
        }
    }

    BackHandler {
        when {
            sessionState.computing -> Unit
            showManualOverviewDialog -> showManualOverviewDialog = false
            overviewEditMode -> overviewEditMode = false
            showCalibDialog -> showCalibDialog = false
            showCityPicker -> showCityPicker = false
            showRoomPicker -> showRoomPicker = false
            showDiscardDialog -> showDiscardDialog = false
            sessionState.hasPendingWork -> showDiscardDialog = true
            else -> {
                val now = SystemClock.elapsedRealtime()
                if (now - lastBackPressMs <= 2_000L) {
                    onExitApp()
                } else {
                    lastBackPressMs = now
                    Toast.makeText(context, "再按一次退出应用", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    fun captureFirstWindow() {
        if (!cameraReady || inFlight || sessionState.computing) return
        beginSessionFromSnapshot()
        guidedTracker.reset()
        projectIdOrCreate()
        controller.autoScanning = autoBurst
        takePhoto(force = true, guidedDotId = 0) { }
    }

    fun supplementSidePhoto() {
        if (sessionState.photoCount == 0 || inFlight || sessionState.computing) return
        controller.autoScanning = autoBurst
        val dot = guidedTracker.nearestUncaptured(guidance.relYawDeg, guidance.elDeg)
        takePhoto(force = true, guidedDotId = dot?.id) { }
    }

    LaunchedEffect(sessionState.photoCount, inFlight, sessionState.computing, sessionState.mode) {
        if (sessionState.mode != CaptureMeasureMode.PHOTO_OUTDOOR ||
            sessionState.photoCount == 0 ||
            inFlight ||
            sessionState.computing
        ) {
            return@LaunchedEffect
        }
        if (sessionState.photoCount >= 6 || guidedTracker.allCaptured() || controller.coverage.shouldAutoStop()) {
            finishPhotoCapture()
        }
    }

    LaunchedEffect(autoBurst, guidance, inFlight, sessionState.computing, sessionState.photoCount, sessionState.mode) {
        if (sessionState.mode != CaptureMeasureMode.PHOTO_OUTDOOR ||
            !autoBurst ||
            sessionState.photoCount == 0 ||
            inFlight ||
            sessionState.computing
        ) {
            return@LaunchedEffect
        }
        val now = SystemClock.elapsedRealtime()
        val stableOk = stableSinceMs > 0L && now - stableSinceMs >= 250L
        val rollOk = abs(guidance.rollDeg) < 15.0
        if (!stableOk || !rollOk || !controller.autoScanning) return@LaunchedEffect
        val dot = guidedTracker.dots.firstOrNull { dot ->
            !dot.captured && guidedTracker.isAligned(dot, guidance.relYawDeg, guidance.elDeg)
        } ?: return@LaunchedEffect
        takePhoto(force = true, guidedDotId = dot.id) { }
    }

    if (showCalibDialog) {
        CalibrationGuideDialog(
            headingSource = liveHeadingSource,
            fieldUt = liveFieldUt,
            magAccuracy = liveMagAcc,
            declinationDeg = declinationDeg,
            manualBiasDeg = manualBiasDeg,
            onResetBias = { manualBiasDeg = 0.0 },
            onDismiss = { showCalibDialog = false },
        )
    }

    if (showCityPicker) {
        CityQuickPickDialog(
            currentLabel = cityLabel,
            onDismiss = { showCityPicker = false },
            onPickCity = { index ->
                val preset = com.luopan.sky.engine.CHINA_CITY_PRESETS[index]
                cityLabel = preset.name
                onLocationChange(preset.latDeg, preset.lonDeg, preset.name)
                showCityPicker = false
            },
            onTryLocate = {
                showCityPicker = false
                val granted = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.ACCESS_COARSE_LOCATION,
                ) == PackageManager.PERMISSION_GRANTED
                if (!granted) {
                    locationPermissionLauncher.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
                } else {
                    tryCoarseLocate()
                }
            },
        )
    }

    if (showDiscardDialog) {
        AlertDialog(
            onDismissRequest = { showDiscardDialog = false },
            title = { Text("放弃当前测量？") },
            text = {
                val msg = if (sessionState.mode == CaptureMeasureMode.SIGHT_OR_OPEN) {
                    "当前已标的开阔基底和 ${sessionState.blockPoints.size} 个遮挡点将被清空。"
                } else {
                    "已拍的 ${sessionState.photoCount} 张临时照片将被清除。"
                }
                Text(msg)
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDiscardDialog = false
                        discardCurrentCapture()
                    },
                ) {
                    Text("放弃重测", color = SkyWarm)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDiscardDialog = false }) { Text("继续测量") }
            },
        )
    }

            if (showRoomPicker) {
        CaptureRoomPickDialog(
            currentRoom = currentRoomLabel,
            currentSceneType = currentSceneType,
            houseId = setup.houseId,
            houseName = setup.houseName,
            existingHouseCount = existingHouseCount,
            onDismiss = { showRoomPicker = false },
            onPickRoom = { label ->
                currentRoomLabel = label
                if (label.contains("露台") || label.contains("院子")) {
                    currentSceneType = SCENE_OUTDOOR_OPEN
                } else if (currentSceneType == SCENE_OUTDOOR_OPEN) {
                    currentSceneType = defaultSceneForRoom(label)
                }
                showRoomPicker = false
            },
            onPickScene = { scene ->
                currentSceneType = scene
            },
            onOpenHouseSummary = {
                showRoomPicker = false
                if (setup.houseId.isNotBlank()) onOpenHouse(setup.houseId)
            },
        )
    }

    if (showManualOverviewDialog) {
        AlertDialog(
            onDismissRequest = { showManualOverviewDialog = false },
            title = { Text("手动输入窗洞宽 × 高") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("量得净尺寸更准；结果将按 0.5㎡ 档四舍五入展示。", style = MaterialTheme.typography.bodySmall, color = SkyMuted)
                    OutlinedTextField(
                        value = manualWidthText,
                        onValueChange = { manualWidthText = it },
                        label = { Text("窗宽（米，如 2.4）") },
                        singleLine = true,
                    )
                    OutlinedTextField(
                        value = manualHeightText,
                        onValueChange = { manualHeightText = it },
                        label = { Text("窗高（米，如 1.5）") },
                        singleLine = true,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val w = manualWidthText.toDoubleOrNull()?.coerceIn(0.3, 12.0) ?: 2.0
                        val h = manualHeightText.toDoubleOrNull()?.coerceIn(0.3, 6.0) ?: 1.5
                        val est = WindowAreaEstimate(
                            widthM = w,
                            heightM = h,
                            areaM2 = w * h,
                            roundedAreaM2 = roundAreaToHalfSqM(w * h),
                            aspectWOverH = (w / h).coerceIn(0.25, 6.0),
                            distanceM = null,
                            uncertaintyPct = 10,
                            source = "manual_wh",
                        )
                        showManualOverviewDialog = false
                        captureOverviewWindow(est)
                    },
                ) {
                    Text("保存窗面积", color = SkyWarm)
                }
            },
            dismissButton = {
                TextButton(onClick = { showManualOverviewDialog = false }) { Text("取消") }
            },
        )
    }

    LaunchedEffect(setup.cityLabel) {
        cityLabel = setup.cityLabel
    }

    @Suppress("UNUSED_VARIABLE")
    val baroUiTick = baroDisplayTick
    val baroCapsuleText = if (!barometer.hasBarometer) {
        null
    } else if (!barometer.hasValidGroundMark()) {
        "标定1楼"
    } else {
        val est = barometer.currentEstimate()
        if (est != null) "约${est.estimatedFloor}层" else "约—层"
    }

    val roomChipLabel = if (existingHouseCount > 0) {
        "$currentRoomLabel·${existingHouseCount}窗"
    } else {
        currentRoomLabel
    }

    val liveTelemetryText = liveAzEl?.let { ae ->
        val warn = if (magStatus.anomalous) " · 磁干扰" else ""
        "${cardinalDirectionText(ae.azDeg)} ${ae.azDeg.roundToInt()}° · 仰角 ${ae.elDeg.roundToInt()}°$warn"
    } ?: "传感校准中…"

    Box(modifier = Modifier.fillMaxSize()) {
        if (hasCamera) {
            AndroidView(
                factory = { ctx ->
                    PreviewView(ctx).also { previewView = it }
                },
                modifier = Modifier
                    .fillMaxSize()
                    .onSizeChanged { s ->
                        previewWidthPx = s.width
                        previewHeightPx = s.height
                    },
            )
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                verticalArrangement = Arrangement.Center,
            ) {
                Text("需要相机权限以开启窗外取景框。", style = MaterialTheme.typography.bodyMedium)
                Button(
                    onClick = { cameraPermissionLauncher.launch(Manifest.permission.CAMERA) },
                    colors = ButtonDefaults.buttonColors(containerColor = SkyWarm, contentColor = SkyOnWarm),
                ) {
                    Text("授予相机权限")
                }
            }
        }

        if (hasCamera) {
            val aeLive = liveAzEl
            val longOverShort = rawStreamLongOverShort ?: (4.0 / 3.0)
            val bufAspect = if (displayRotation == 1 || displayRotation == 3) longOverShort else 1.0 / longOverShort
            val viewport = computePreviewViewportProjection(
                sensorHfovDeg = controller.hfovDeg,
                sensorVfovDeg = controller.vfovDeg,
                bufferAspectWOverH = bufAspect,
                viewWidthPx = previewWidthPx,
                viewHeightPx = previewHeightPx,
                fitMode = fitMode,
            )
            if (showArSunArc && aeLive != null) {
                ArSolarArcCanvas(
                    trueAzDeg = aeLive.azDeg,
                    elDeg = aeLive.elDeg,
                    rollDeg = liveRollDeg.toDouble(),
                    viewport = viewport,
                    latDeg = setup.latDeg,
                    lonDeg = setup.lonDeg,
                    tzOffsetMinutes = setup.tzOffsetMinutes,
                )
            }
            if (overviewEditMode) {
                WindowApertureBoxOverlay(
                    viewport = viewport,
                    box = overviewBox,
                    interactive = true,
                    onBoxChange = { overviewBox = it },
                )
            } else {
                if (currentSceneType != SCENE_OUTDOOR_OPEN && !showCalibDialog) {
                    WindowAlignmentGuideOverlay(viewport = viewport)
                }
                if (sessionState.mode == CaptureMeasureMode.SIGHT_OR_OPEN) {
                    SightingCrosshairOverlay(liveAzEl = liveAzEl)
                } else {
                    GuidedPhotoHudOverlay(
                        showGuideDots = sessionState.photoCount > 0,
                        guidance = guidance,
                        guidedTracker = guidedTracker,
                        yaw0GameDeg = controller.yaw0GameDeg,
                        viewport = viewport,
                        displayRotation = displayRotation,
                        gameR = gameRHud,
                    )
                }
            }

            // 顶部紧凑专业仪表栏
            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .background(Color(0xC40D1321))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    TextButton(onClick = { showCityPicker = true }) {
                        Text("${cityLabel.ifBlank { "城市" }} ▾", color = Color.White)
                    }
                    Surface(
                        shape = CircleShape,
                        color = Color(0xCC232623),
                        modifier = Modifier.clickable { showRoomPicker = true },
                    ) {
                        Text(
                            "${sceneShortPrefix(currentSceneType)}·$roomChipLabel ▾",
                            color = SkyWarm,
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        )
                    }
                    if (baroCapsuleText != null) {
                        Surface(
                            shape = CircleShape,
                            color = Color(0xCC2A3348),
                            modifier = Modifier.combinedClickable(
                                onClick = {
                                    if (barometer.markGroundFloor()) {
                                        baroFeedback = "已记 1 楼气压"
                                    } else {
                                        baroFeedback = "气压数据未就绪，稍后再试"
                                    }
                                },
                                onLongClick = {
                                    barometer.clearGroundMark()
                                    baroFeedback = "已清除楼层标定"
                                },
                            ),
                        ) {
                            Text(
                                baroCapsuleText,
                                color = Color.White,
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            )
                        }
                    }
                    Box(modifier = Modifier.weight(1f))
                    OutlinedButton(onClick = onManualSetup) {
                        Text("手动算")
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    FilterChip(
                        selected = sessionState.mode == CaptureMeasureMode.SIGHT_OR_OPEN,
                        onClick = {
                            if (sessionState.photoCount == 0) {
                                sessionState = sessionState.copy(mode = CaptureMeasureMode.SIGHT_OR_OPEN)
                            } else {
                                showDiscardDialog = true
                            }
                        },
                        label = { Text("瞄点/开阔") },
                    )
                    FilterChip(
                        selected = sessionState.mode == CaptureMeasureMode.PHOTO_OUTDOOR,
                        onClick = {
                            if (!sessionState.hasClearFrontBase && sessionState.blockPoints.isEmpty()) {
                                sessionState = sessionState.copy(mode = CaptureMeasureMode.PHOTO_OUTDOOR)
                            } else {
                                showDiscardDialog = true
                            }
                        },
                        label = { Text("贴窗拍(白天)") },
                    )
                }

                liveAzEl?.let { ae ->
                    ArBearingTapeBar(
                        trueBearingDeg = ae.azDeg,
                        declinationDeg = declinationDeg,
                        elevationDeg = ae.elDeg,
                        isFlatPosture = isFlatPosture,
                        locked = lockedWindowNormalAzDeg != null,
                        lockedWindowNormalAzDeg = lockedWindowNormalAzDeg,
                        manualBiasDeg = manualBiasDeg,
                        magAnomalous = magStatus.anomalous,
                        showSunArc = showArSunArc,
                        onDragBiasDelta = { delta ->
                            manualBiasDeg = ((manualBiasDeg + delta + 180.0) % 360.0 + 360.0) % 360.0 - 180.0
                        },
                        onResetBias = { manualBiasDeg = 0.0 },
                        onToggleLock = {
                            if (lockedWindowNormalAzDeg == null) {
                                val targetNormal = ae.azDeg
                                lockedWindowNormalAzDeg = targetNormal
                                gameYawAtLockDeg = latestGameYawDeg
                                biasAtLockDeg = manualBiasDeg
                                windowNormalSource = if (isFlatPosture) "sill_align" else "locked_heading"
                                Toast.makeText(
                                    context,
                                    "已定窗面 ${cardinalDirectionText(targetNormal)} ${targetNormal.roundToInt()}°，可自由转机拍侧楼",
                                    Toast.LENGTH_SHORT,
                                ).show()
                            } else {
                                lockedWindowNormalAzDeg = null
                                gameYawAtLockDeg = null
                                biasAtLockDeg = 0.0
                                windowNormalSource = "coupled_camera"
                            }
                        },
                        onToggleSunArc = { showArSunArc = !showArSunArc },
                        onOpenCalibration = { showCalibDialog = true },
                    )
                } ?: Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = Color(0xCC1E2942),
                ) {
                    Text(
                        text = liveTelemetryText,
                        color = SkyWarm,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }

                if (magStatus.anomalous) {
                    Text(
                        text = "提示：${magStatus.reason}，若偏斜可退后半步或出图后一键纠正朝向",
                        color = Color(0xFFFFCC80),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }

                if (sessionState.mode == CaptureMeasureMode.PHOTO_OUTDOOR && !isDaylightNow) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = Color(0xDD4D2C12),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                if (sessionState.photoCount == 0) {
                                    sessionState = sessionState.copy(mode = CaptureMeasureMode.SIGHT_OR_OPEN)
                                }
                            },
                    ) {
                        Text(
                            text = "天黑难辨楼顶轮廓，建议切「瞄点/开阔」或点「手动算」",
                            color = SkyWarm,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        )
                    }
                }

                val outdoorNorthHint = currentSceneType == SCENE_OUTDOOR_OPEN &&
                    setup.latDeg >= 0.0 &&
                    liveAzEl?.let { abs(wrapDeg180(it.azDeg - 0.0)) < 55.0 } == true
                val bannerHint = when {
                    baroFeedback != null -> baroFeedback!!
                    outdoorNorthHint ->
                        "室外全开放模式：当前朝北，请尽量面向南侧拍摄南向建筑遮挡（不脑补背面）"
                    sessionState.mode == CaptureMeasureMode.SIGHT_OR_OPEN -> when {
                        sessionState.hasClearFrontBase && sessionState.blockPoints.isEmpty() ->
                            "已设正前开阔，左右看一眼无侧楼即可生成；若有侧楼点右侧「+1点」"
                        !isDaylightNow ->
                            "夜间看不清楼顶时，可点右上「手动算」4问粗估，或先设「前方开阔」白天复核"
                        else ->
                            "靠马路无高楼直接点「前方开阔」；有楼就准星瞄楼顶点右侧「标1点」"
                    }
                    qualityHint != null -> qualityHint!!
                    sessionState.photoCount == 0 ->
                        if (currentSceneType == SCENE_OUTDOOR_OPEN) {
                            "室外测量请尽量面向南侧，平稳拍 1–3 张周围建筑与天空"
                        } else {
                            "手机尽量贴近窗玻璃或对准窗外，只拍窗外天空和楼顶"
                        }
                    guidedTracker.hasCenterCaptured() -> "可立即出结果，或补拍左/右侧看全年"
                    else -> guidance.hintText
                }
                Text(
                    text = bannerHint,
                    color = SkyInk,
                    style = MaterialTheme.typography.bodySmall,
                )

                if (sessionState.mode == CaptureMeasureMode.SIGHT_OR_OPEN &&
                    (sessionState.hasClearFrontBase || sessionState.blockPoints.isNotEmpty())
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (sessionState.hasClearFrontBase) {
                            val openAz = sessionState.clearFrontAzDeg ?: 180.0
                            Surface(shape = CircleShape, color = Color(0xCC1B4332)) {
                                Text(
                                    "✓ 正前开阔(${cardinalDirectionText(openAz)}${openAz.roundToInt()}°)",
                                    color = Color(0xFF95D5B2),
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                )
                            }
                        }
                        sessionState.blockPoints.forEachIndexed { idx, pt ->
                            Surface(shape = CircleShape, color = Color(0xCC24304A)) {
                                Text(
                                    "#${idx + 1} ${cardinalDirectionText(pt.trueAzDeg)}${pt.trueAzDeg.roundToInt()}°·${pt.elDeg.roundToInt()}°",
                                    color = Color.White,
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                )
                            }
                        }
                        TextButton(
                            onClick = { sessionState = sessionState.undoLastPoint() },
                        ) {
                            Text("撤销", color = Color(0xFFFFB4A2))
                        }
                    }
                }
            }

            // 底部控制区（位于底部 2-Tab NavigationBar 之上）
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(Color(0xC40D1321))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val zoomLocked = (sessionState.photoCount > 0 || inFlight) && sessionState.mode == CaptureMeasureMode.PHOTO_OUTDOOR
                val catalog = lensCatalog
                val standaloneUw = catalog?.standaloneUltraWide?.takeIf { it.cameraId !in blacklistedCameraIds }
                val hasLogicalWide = minZoomRatio <= 0.80f
                val wideFactor = when {
                    hasLogicalWide -> minZoomRatio
                    standaloneUw != null -> standaloneUw.equivZoom
                    else -> 1f
                }
                val wideAvailable = hasLogicalWide || standaloneUw != null
                val atWide = usingStandaloneUw || (hasLogicalWide && abs(zoomRatio - minZoomRatio) < 0.08f)

                CameraZoomControlBar(
                    zoomRatio = zoomRatio,
                    maxZoomRatio = maxZoomRatio,
                    wideAvailable = wideAvailable,
                    wideFactor = wideFactor,
                    atWide = atWide,
                    usingStandaloneUw = usingStandaloneUw,
                    zoomLocked = zoomLocked,
                    fitMode = fitMode,
                    showOverviewChip = currentSceneType != SCENE_OUTDOOR_OPEN,
                    hasOverview = pendingOverview != null,
                    overviewEditMode = overviewEditMode,
                    onSelectWide = {
                        if (zoomLocked || inFlight) return@CameraZoomControlBar
                        if (hasLogicalWide) {
                            if (usingStandaloneUw) {
                                pendingMainZoom = minZoomRatio
                                usingStandaloneUw = false
                            } else {
                                applyZoom(minZoomRatio)
                            }
                        } else if (standaloneUw != null) {
                            usingStandaloneUw = true
                        }
                    },
                    onSelectOneX = {
                        if (zoomLocked || inFlight) return@CameraZoomControlBar
                        if (usingStandaloneUw) {
                            pendingMainZoom = 1f
                            usingStandaloneUw = false
                        } else {
                            applyZoom(1f)
                        }
                    },
                    onSelectTwoX = {
                        if (zoomLocked || inFlight) return@CameraZoomControlBar
                        if (usingStandaloneUw) {
                            pendingMainZoom = 2f
                            usingStandaloneUw = false
                        } else {
                            applyZoom(2f)
                        }
                    },
                    onToggleFitMode = {
                        fitMode = if (fitMode == PreviewFitMode.FIT_UNCROPPED) {
                            PreviewFitMode.FILL_SCREEN
                        } else {
                            PreviewFitMode.FIT_UNCROPPED
                        }
                    },
                    onToggleOverview = {
                        overviewEditMode = !overviewEditMode
                    },
                )

                if (overviewEditMode) {
                    val cameraPitchDeg = liveAzEl?.elDeg ?: 0.0
                    val camToWinYawDeg = lockedWindowNormalAzDeg?.let { nAz ->
                        wrapDeg180((liveAzEl?.azDeg ?: nAz) - nAz)
                    } ?: 0.0
                    val (anchorLabel, anchorHeightM) = WINDOW_HEIGHT_ANCHORS[overviewHeightIdx.coerceIn(WINDOW_HEIGHT_ANCHORS.indices)]
                    val resolvedEst: WindowAreaEstimate = when (overviewAnchorMode) {
                        "single_line" -> {
                            val bEl = overviewBottomElDeg ?: (liveAzEl?.elDeg ?: -15.0)
                            val d = estimateDistanceFromSingleLine(lineElDeg = bEl, deltaHeightM = 1.4)
                            if (d != null) {
                                estimateWindowAreaFromDistance(
                                    box = overviewBox,
                                    hfovDeg = viewport.displayHfovDeg,
                                    vfovDeg = viewport.displayVfovDeg,
                                    distanceM = d,
                                    cameraPitchDeg = cameraPitchDeg,
                                    cameraToWindowYawDeg = camToWinYawDeg,
                                    source = "single_line_floor",
                                    uncertaintyPct = 30,
                                )
                            } else {
                                estimateWindowAreaFromHeightAnchor(
                                    box = overviewBox,
                                    hfovDeg = viewport.displayHfovDeg,
                                    vfovDeg = viewport.displayVfovDeg,
                                    knownHeightM = anchorHeightM,
                                    cameraPitchDeg = cameraPitchDeg,
                                    cameraToWindowYawDeg = camToWinYawDeg,
                                )
                            }
                        }
                        "double_line" -> {
                            val bEl = overviewBottomElDeg ?: -15.0
                            val tEl = overviewTopElDeg ?: 20.0
                            val d = estimateDistanceFromDoubleLine(ceilElDeg = tEl, floorElDeg = bEl, clearHeightM = DEFAULT_CLEAR_HEIGHT_M)
                            if (d != null) {
                                estimateWindowAreaFromDistance(
                                    box = overviewBox,
                                    hfovDeg = viewport.displayHfovDeg,
                                    vfovDeg = viewport.displayVfovDeg,
                                    distanceM = d,
                                    cameraPitchDeg = cameraPitchDeg,
                                    cameraToWindowYawDeg = camToWinYawDeg,
                                    source = "double_line_ceil_floor",
                                    uncertaintyPct = 20,
                                )
                            } else {
                                estimateWindowAreaFromHeightAnchor(
                                    box = overviewBox,
                                    hfovDeg = viewport.displayHfovDeg,
                                    vfovDeg = viewport.displayVfovDeg,
                                    knownHeightM = anchorHeightM,
                                    cameraPitchDeg = cameraPitchDeg,
                                    cameraToWindowYawDeg = camToWinYawDeg,
                                )
                            }
                        }
                        else -> {
                            estimateWindowAreaFromHeightAnchor(
                                box = overviewBox,
                                hfovDeg = viewport.displayHfovDeg,
                                vfovDeg = viewport.displayVfovDeg,
                                knownHeightM = anchorHeightM,
                                cameraPitchDeg = cameraPitchDeg,
                                cameraToWindowYawDeg = camToWinYawDeg,
                            )
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        FilterChip(
                            selected = overviewAnchorMode == "height_preset",
                            onClick = {
                                if (overviewAnchorMode == "height_preset") {
                                    overviewHeightIdx = (overviewHeightIdx + 1) % WINDOW_HEIGHT_ANCHORS.size
                                } else {
                                    overviewAnchorMode = "height_preset"
                                }
                            },
                            label = { Text("$anchorLabel ↻") },
                        )
                        FilterChip(
                            selected = overviewAnchorMode == "single_line",
                            onClick = { overviewAnchorMode = "single_line" },
                            label = { Text("脚底墙脚线") },
                        )
                        FilterChip(
                            selected = overviewAnchorMode == "double_line",
                            onClick = { overviewAnchorMode = "double_line" },
                            label = { Text("天地双线定距") },
                        )
                        FilterChip(
                            selected = false,
                            onClick = { showManualOverviewDialog = true },
                            label = { Text("手输宽×高") },
                        )
                    }
                    if (overviewAnchorMode == "single_line" || overviewAnchorMode == "double_line") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedButton(
                                onClick = { overviewBottomElDeg = liveAzEl?.elDeg },
                                enabled = liveAzEl != null,
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(
                                    overviewBottomElDeg?.let { "墙脚俯角 ${it.roundToInt()}°" } ?: "瞄窗下墙脚(地板线)",
                                    style = MaterialTheme.typography.labelSmall,
                                )
                            }
                            if (overviewAnchorMode == "double_line") {
                                OutlinedButton(
                                    onClick = { overviewTopElDeg = liveAzEl?.elDeg },
                                    enabled = liveAzEl != null,
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text(
                                        overviewTopElDeg?.let { "顶线仰角 ${it.roundToInt()}°" } ?: "瞄天花板线",
                                        style = MaterialTheme.typography.labelSmall,
                                    )
                                }
                            }
                        }
                    }
                    val distSummary = resolvedEst.distanceM?.let {
                        String.format(java.util.Locale.US, "距窗约 %.1fm", it)
                    } ?: "按定高推算"
                    val clampHint = if (resolvedEst.geometryClamped) " · 取景角度超上限，已按边界估算" else ""
                    Text(
                        text = String.format(
                            java.util.Locale.US,
                            "框选窗洞 · 估约 %.1f㎡（±%d%%）· 宽 %.1fm × 高 %.1fm · %s%s",
                            resolvedEst.roundedAreaM2,
                            resolvedEst.uncertaintyPct,
                            resolvedEst.widthM,
                            resolvedEst.heightM,
                            distSummary,
                            clampHint,
                        ),
                        color = SkyWarm,
                        style = MaterialTheme.typography.labelSmall,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            onClick = { captureOverviewWindow(resolvedEst) },
                            enabled = !inFlight,
                            colors = ButtonDefaults.buttonColors(containerColor = SkyWarm, contentColor = SkyOnWarm),
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("拍全景框定窗洞")
                        }
                        OutlinedButton(onClick = { overviewEditMode = false }) {
                            Text("取消")
                        }
                    }
                } else if (sessionState.mode == CaptureMeasureMode.SIGHT_OR_OPEN) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            color = Color(0xCC2A3348),
                            shape = CircleShape,
                            modifier = Modifier.clickable {
                                if (currentSceneType != SCENE_OUTDOOR_OPEN) {
                                    showOverhangBar = !showOverhangBar
                                }
                            },
                        ) {
                            Text(
                                text = if (currentSceneType == SCENE_OUTDOOR_OPEN) {
                                    "室外无顶挑檐"
                                } else {
                                    "头顶挑檐：${sessionState.overhangPreset.label} ▾"
                                },
                                color = if (currentSceneType == SCENE_OUTDOOR_OPEN || sessionState.overhangPreset == OverhangPreset.NONE) SkyMuted else SkyWarm,
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            )
                        }
                        pendingOverview?.let { ov ->
                            ov.estimatedWindowAreaM2?.let { areaM2 ->
                                Text(
                                    text = "已估窗 约${areaM2}㎡",
                                    color = SkyWarm,
                                    style = MaterialTheme.typography.labelSmall,
                                )
                            }
                        }
                    }

                    if (showOverhangBar) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            OverhangPreset.entries.forEach { preset ->
                                FilterChip(
                                    selected = sessionState.overhangPreset == preset,
                                    onClick = {
                                        sessionState = sessionState.withOverhang(preset)
                                        showOverhangBar = false
                                    },
                                    label = { Text(preset.label) },
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Button(
                            onClick = {
                                if (!sessionState.canGenerateSightReport) {
                                    val ae = liveAzEl ?: return@Button
                                    rootView.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                                    sessionState = sessionState.markOpenFront(ae.azDeg, magStatus.anomalous)
                                } else {
                                    finishSightOrOpenReport()
                                }
                            },
                            enabled = liveAzEl != null && !sessionState.computing,
                            colors = ButtonDefaults.buttonColors(containerColor = SkyWarm, contentColor = SkyOnWarm),
                            modifier = Modifier.weight(1.25f),
                        ) {
                            Text(sessionState.primaryActionLabel())
                        }
                        OutlinedButton(
                            onClick = {
                                val ae = liveAzEl ?: return@OutlinedButton
                                rootView.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                                sessionState = sessionState.addBlockPoint(
                                    SightingPoint(
                                        trueAzDeg = ae.azDeg,
                                        elDeg = ae.elDeg,
                                        label = "遮挡${sessionState.blockPoints.size + 1}",
                                        tag = "block",
                                    ),
                                    magAnomaly = magStatus.anomalous,
                                )
                            },
                            enabled = liveAzEl != null && !sessionState.computing && sessionState.blockPoints.size < 12,
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(
                                if (sessionState.canGenerateSightReport) "加标遮挡(+1)" else "瞄遮挡·标1点",
                            )
                        }
                        if (sessionState.canGenerateSightReport) {
                            TextButton(
                                onClick = { sessionState = sessionState.clearSighting() },
                                enabled = !sessionState.computing,
                            ) {
                                Text("清空", color = Color(0xFFFFB4A2))
                            }
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "窗外全景拍照 · 已拍 ${sessionState.photoCount} 张",
                            color = SkyMuted,
                            style = MaterialTheme.typography.labelMedium,
                        )
                        pendingOverview?.let { ov ->
                            ov.estimatedWindowAreaM2?.let { areaM2 ->
                                Text(
                                    text = "已估窗 约${areaM2}㎡",
                                    color = SkyWarm,
                                    style = MaterialTheme.typography.labelSmall,
                                )
                            }
                        }
                    }

                    if (sessionState.photoCount == 0) {
                        Button(
                            onClick = { captureFirstWindow() },
                            enabled = cameraReady && !inFlight && !sessionState.computing,
                            colors = ButtonDefaults.buttonColors(containerColor = SkyWarm, contentColor = SkyOnWarm),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("贴窗拍室外天空")
                        }
                    } else {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            FilterChip(
                                selected = autoBurst,
                                onClick = {
                                    autoBurst = !autoBurst
                                    controller.autoScanning = autoBurst
                                },
                                label = { Text("自动连拍") },
                            )
                            TextButton(
                                onClick = { discardCurrentCapture() },
                                enabled = !sessionState.computing && !inFlight,
                            ) {
                                Text("放弃重拍", color = Color(0xFFFFB4A2))
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Button(
                                onClick = { finishPhotoCapture() },
                                enabled = !sessionState.computing && !inFlight,
                                colors = ButtonDefaults.buttonColors(containerColor = SkyWarm, contentColor = SkyOnWarm),
                                modifier = Modifier.weight(1f),
                            ) {
                                Text("立即出结果")
                            }
                            OutlinedButton(
                                onClick = { supplementSidePhoto() },
                                enabled = !inFlight && !sessionState.computing && sessionState.photoCount < 6,
                                modifier = Modifier.weight(1f),
                            ) {
                                Text("补拍左右侧")
                            }
                        }
                    }
                }
            }
        }

        if (sessionState.computing) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xCC0D1321)),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = SkyWarm)
                    Text("正在计算窗外日照…", modifier = Modifier.padding(top = 12.dp), color = Color.White)
                }
            }
        }
    }
}

@Composable
private fun SightingCrosshairOverlay(liveAzEl: AzEl?) {
    Box(modifier = Modifier.fillMaxSize()) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cx = size.width / 2f
            val cy = size.height / 2f
            val r = 34f
            drawCircle(
                color = SkyWarm,
                radius = r,
                center = Offset(cx, cy),
                style = Stroke(width = 3f),
            )
            drawLine(SkyWarm, Offset(cx - 54f, cy), Offset(cx - 12f, cy), strokeWidth = 3f)
            drawLine(SkyWarm, Offset(cx + 12f, cy), Offset(cx + 54f, cy), strokeWidth = 3f)
            drawLine(SkyWarm, Offset(cx, cy - 54f), Offset(cx, cy - 12f), strokeWidth = 3f)
            drawLine(SkyWarm, Offset(cx, cy + 12f), Offset(cx, cy + 54f), strokeWidth = 3f)
            drawCircle(color = SkyWarm, radius = 4f, center = Offset(cx, cy))
        }
        liveAzEl?.let { ae ->
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = Color(0xBB0D1321),
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(top = 96.dp),
            ) {
                Text(
                    text = "仰角 ${ae.elDeg.roundToInt()}° · ${cardinalDirectionText(ae.azDeg)} ${ae.azDeg.roundToInt()}°",
                    color = SkyWarm,
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun GuidedPhotoHudOverlay(
    showGuideDots: Boolean,
    guidance: GuidanceState,
    guidedTracker: GuidedTargetTracker,
    yaw0GameDeg: Double,
    viewport: PreviewViewportProjection,
    displayRotation: Int,
    gameR: FloatArray?,
) {
    val pulse by rememberInfiniteTransition(label = "dotPulse").animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Reverse),
        label = "pulseAlpha",
    )
    val levelLit = abs(guidance.rollDeg) < 15.0 && guidance.elDeg in 0.0..45.0
    val levelColor = if (levelLit) SkyWarm else Color(0x88FFFFFF)

    Box(modifier = Modifier.fillMaxSize()) {
        if (showGuideDots) {
            Row(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(bottom = 140.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                guidedTracker.dots.forEach { dot ->
                    val done = dot.captured
                    Surface(
                        shape = CircleShape,
                        color = if (done) SkyHorizon else Color(0xAA1E201E),
                        modifier = Modifier.size(26.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = if (done) "✓" else dot.label,
                                color = Color.White,
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                    }
                }
            }
        }

        Canvas(modifier = Modifier.fillMaxSize()) {
            val contentW = if (viewport.contentWidthPx > 1f) viewport.contentWidthPx else size.width
            val contentH = if (viewport.contentHeightPx > 1f) viewport.contentHeightPx else size.height
            val cxCenter = viewport.contentLeftPx + contentW / 2f
            val cy = viewport.contentTopPx + contentH / 2f
            drawLine(levelColor, Offset(viewport.contentLeftPx, cy), Offset(viewport.contentLeftPx + contentW, cy), strokeWidth = if (levelLit) 3f else 1.5f)
            drawCircle(
                color = levelColor,
                radius = 40f,
                center = Offset(cxCenter, cy),
                style = Stroke(width = 3f),
            )

            if (showGuideDots && gameR != null && !yaw0GameDeg.isNaN()) {
                val frame = worldAxes(gameR, displayRotation)
                val rot = -yaw0GameDeg
                val view = PinholeView(
                    hfovDeg = viewport.displayHfovDeg,
                    vfovDeg = viewport.displayVfovDeg,
                    width = contentW.toInt().coerceAtLeast(1),
                    height = contentH.toInt().coerceAtLeast(1),
                    forward = rotateAroundZCw(frame.forward, rot),
                    right = rotateAroundZCw(frame.right, rot),
                    up = rotateAroundZCw(frame.up, rot),
                )
                for (dot in guidedTracker.dots) {
                    if (dot.captured) continue
                    val dir = azElToVec(dot.targetRelAzDeg, dot.targetElDeg)
                    val px = dirToPixel(view, dir) ?: continue
                    val cx = viewport.contentLeftPx + px.u.toFloat()
                    val cv = viewport.contentTopPx + px.v.toFloat()
                    if (cx < viewport.contentLeftPx || cv < viewport.contentTopPx ||
                        cx > viewport.contentLeftPx + contentW || cv > viewport.contentTopPx + contentH
                    ) {
                        continue
                    }
                    val alpha = 0.45f + 0.55f * pulse
                    drawCircle(
                        color = SkyWarm.copy(alpha = alpha),
                        radius = 18f,
                        center = Offset(cx, cv),
                    )
                }
            }
        }
    }
}

@Composable
private fun CameraZoomControlBar(
    zoomRatio: Float,
    maxZoomRatio: Float,
    wideAvailable: Boolean,
    wideFactor: Float,
    atWide: Boolean,
    usingStandaloneUw: Boolean,
    zoomLocked: Boolean,
    fitMode: PreviewFitMode,
    showOverviewChip: Boolean,
    hasOverview: Boolean,
    overviewEditMode: Boolean,
    onSelectWide: () -> Unit,
    onSelectOneX: () -> Unit,
    onSelectTwoX: () -> Unit,
    onToggleFitMode: () -> Unit,
    onToggleOverview: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (zoomLocked) {
            Surface(color = Color(0xCC2A3348), shape = CircleShape) {
                Text(
                    text = "变焦锁定 ${String.format(java.util.Locale.US, "%.1f", zoomRatio)}×",
                    color = SkyWarm,
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                )
            }
        } else {
            if (wideAvailable) {
                ZoomPill(
                    label = String.format(java.util.Locale.US, "%.1f×超广", wideFactor),
                    selected = atWide,
                    onClick = onSelectWide,
                )
            }
            ZoomPill(
                label = "1×",
                selected = !usingStandaloneUw && abs(zoomRatio - 1f) < 0.08f,
                onClick = onSelectOneX,
            )
            if (maxZoomRatio >= 1.95f) {
                ZoomPill(
                    label = "2×",
                    selected = !usingStandaloneUw && abs(zoomRatio - 2f) < 0.12f,
                    onClick = onSelectTwoX,
                )
            }
        }
        ZoomPill(
            label = if (fitMode == PreviewFitMode.FIT_UNCROPPED) "宽视野" else "满屏",
            selected = fitMode == PreviewFitMode.FIT_UNCROPPED,
            onClick = onToggleFitMode,
        )
        if (showOverviewChip) {
            ZoomPill(
                label = if (hasOverview) "重估窗" else "估窗",
                selected = overviewEditMode || hasOverview,
                onClick = onToggleOverview,
            )
        }
    }
}

@Composable
private fun ZoomPill(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        color = if (selected) SkyWarm else Color(0xCC2A3348),
        shape = CircleShape,
        modifier = Modifier.clickable(onClick = onClick),
    ) {
        Text(
            text = label,
            color = if (selected) SkyOnWarm else Color.White,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
        )
    }
}

private fun rotateAroundZCw(v: Vec3, cwDeg: Double): Vec3 {
    val a = cwDeg * PI / 180.0
    val c = cos(a)
    val s = sin(a)
    return Vec3(v.x * c + v.y * s, -v.x * s + v.y * c, v.z)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CaptureRoomPickDialog(
    currentRoom: String,
    currentSceneType: String,
    houseId: String,
    houseName: String,
    existingHouseCount: Int,
    onDismiss: () -> Unit,
    onPickRoom: (String) -> Unit,
    onPickScene: (String) -> Unit,
    onOpenHouseSummary: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            val subtitle = if (houseName.isNotBlank()) " · $houseName" else ""
            Text("房间与测量场景$subtitle")
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("房间 / 区域", style = MaterialTheme.typography.labelMedium, color = SkyMuted)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    (DEFAULT_ROOM_LABELS + "露台/院子").forEach { label ->
                        FilterChip(
                            selected = currentRoom == label,
                            onClick = { onPickRoom(label) },
                            label = { Text(label) },
                        )
                    }
                }
                Text("场景口径（先定室内 / 室外）", style = MaterialTheme.typography.labelMedium, color = SkyMuted)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    ALL_SCENE_TYPES.forEach { st ->
                        FilterChip(
                            selected = currentSceneType == st,
                            onClick = { onPickScene(st) },
                            label = { Text(sceneTypeLabel(st)) },
                        )
                    }
                }
                if (houseId.isNotBlank() && existingHouseCount > 0) {
                    OutlinedButton(onClick = onOpenHouseSummary, modifier = Modifier.fillMaxWidth()) {
                        Text("查看整套房对比（已拍 $existingHouseCount 窗）")
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("确定") }
        },
    )
}

private fun finishCapture(
    scope: kotlinx.coroutines.CoroutineScope,
    context: Context,
    store: ProjectStore,
    setup: CaptureSetupParams,
    controller: CaptureController,
    projectId: String,
    defaultFloor: Int,
    calibratedStartTrueAzDeg: Double,
    preferCalibratedAz: Boolean,
    magAnomalyFlag: Boolean,
    sceneType: String = SCENE_INDOOR_WINDOW,
    lockedWindowNormalAzDeg: Double? = null,
    windowNormalSource: String = "coupled_camera",
    windowOverview: WindowOverviewRecord? = null,
    onDone: (String) -> Unit,
) {
    scope.launch(Dispatchers.Default) {
        val photos = controller.capturedPhotos()
        if (photos.isEmpty()) {
            withContext(Dispatchers.Main) { onDone(projectId) }
            return@launch
        }
        val config = panoConfigForScene(sceneType)
        val nowMs = System.currentTimeMillis()
        val resolvedHouseId = setup.houseId.ifBlank { projectId }
        val resolvedHouseName = setup.houseName.ifBlank { defaultHouseName(nowMs, setup.cityLabel) }
        val resolvedRoomLabel = setup.roomLabel.ifBlank { "客厅阳台" }
        val initialNormal = lockedWindowNormalAzDeg ?: controller.startAbsForwardAzDeg
        val draft = SkyCaptureProject(
            id = projectId,
            projectMode = "scan",
            createdAtUtcMs = nowMs,
            latDeg = setup.latDeg,
            lonDeg = setup.lonDeg,
            cityLabel = setup.cityLabel,
            tzOffsetMinutes = setup.tzOffsetMinutes,
            yaw0GameDeg = controller.yaw0GameDeg,
            startAbsForwardAzDeg = controller.startAbsForwardAzDeg,
            hfovDeg = controller.hfovDeg,
            vfovDeg = controller.vfovDeg,
            photos = photos,
            manualBuildings = emptyList(),
            skylineCols = DoubleArray(config.width) { Double.NaN },
            skylineTrees = BooleanArray(config.width) { false },
            upperCols = DoubleArray(config.width) { Double.NaN },
            anchor = AnchorRecord("manual", controller.startAbsForwardAzDeg, 3.0, false),
            windowNormalAzDeg = initialNormal,
            overhang = if (sceneType == SCENE_OUTDOOR_OPEN) null else setup.overhang,
            sunEvents = emptyList(),
            floor = defaultFloor,
            windowKind = setup.windowKind,
            houseId = resolvedHouseId,
            houseName = resolvedHouseName,
            roomLabel = resolvedRoomLabel,
            magAnomalyFlag = magAnomalyFlag,
            sceneType = sceneType,
            evalRefPlane = defaultEvalRefPlane(sceneType),
            windowNormalSource = windowNormalSource,
            panoAzMinDeg = config.azMinDeg,
            panoAzMaxDeg = config.azMaxDeg,
            panoElMaxDeg = config.elMaxDeg,
            windowOverview = windowOverview,
            glazingType = GLAZING_NONE,
        )
        store.saveProject(draft)
        val loaded = store.loadProject(projectId)!!
        val pixels = store.loadPhotoPixelsForStitching(loaded)
        val pano = stitchPanorama(pixels, config)
        store.savePanoramaBitmap(projectId, pano)

        var skylineCols = detectSkyline(pano, config)
        var skylineTrees = BooleanArray(config.width) { false }
        var upperCols = DoubleArray(config.width) { Double.NaN }
        var segmentationSource = "heuristic"
        try {
            val segMap = TfliteSkySegmenter.getShared(context).segmentPanorama(pano)
            if (segMap != null) {
                val seg = skylineFromSegMap(segMap, pano.width, pano.height, pano.coverageMask, config)
                skylineCols = seg.skylineCols
                skylineTrees = seg.skylineTrees
                upperCols = seg.upperCols
                segmentationSource = "tflite"
            }
        } catch (_: Exception) {
        }

        val photoUtcMsList = photos.map { p ->
            p.poseBefore.capturedAtUtcMs
        }
        val sunCand = detectSunCandidate(
            pixels,
            photoUtcMsList,
            skylineCols,
            config,
            setup.latDeg,
            setup.lonDeg,
        )
        val sunAnchor = sunCand?.let { anchorFromSunClick(it.sunPos, it.relAzDeg, it.relElDeg) }
        val sunAgreesWithCoarse = sunAnchor != null &&
            abs(wrapDeg180(sunAnchor.azOffsetDeg - calibratedStartTrueAzDeg)) <= 45.0
        val anchor = if (sunAnchor != null && sunAgreesWithCoarse) {
            AnchorRecord(sunAnchor.source, sunAnchor.azOffsetDeg, 0.5, sunAnchor.elWarning)
        } else if (preferCalibratedAz) {
            AnchorRecord("manual", calibratedStartTrueAzDeg, 2.0, false)
        } else {
            val absPairs = photos.mapNotNull { p ->
                val absR = p.poseBefore.absR ?: p.poseAfter.absR ?: return@mapNotNull null
                val gameR = p.poseBefore.gameR ?: p.poseAfter.gameR ?: return@mapNotNull null
                val absDir = worldAxes(absR, p.displayRotation).forward
                val gameDir = worldAxes(gameR, p.displayRotation).forward
                absDir to gameDir
            }
            if (absPairs.isNotEmpty()) {
                val decl = getDeclinationDeg(setup.latDeg, setup.lonDeg, System.currentTimeMillis())
                val r = anchorFromMagneticRelative(
                    absForwardDirs = absPairs.map { it.first },
                    gameForwardDirs = absPairs.map { it.second },
                    yaw0GameDeg = controller.yaw0GameDeg,
                    declinationDeg = decl,
                    magAccuracy = 3.0,
                )
                AnchorRecord(r.source, r.azOffsetDeg, r.azDeltaDeg, r.elWarning)
            } else {
                AnchorRecord("manual", calibratedStartTrueAzDeg, 3.0, false)
            }
        }

        val resolvedWindowNormal = lockedWindowNormalAzDeg ?: anchor.azOffsetDeg
        val finalProject = loaded.copy(
            skylineCols = skylineCols,
            skylineTrees = skylineTrees,
            upperCols = upperCols,
            segmentationSource = segmentationSource,
            anchor = anchor,
            windowNormalAzDeg = resolvedWindowNormal,
            cameraToWindowYawDeg = wrapDeg180(anchor.azOffsetDeg - resolvedWindowNormal),
            colStates = deriveColStates(skylineCols, skylineTrees),
        )
        store.saveProject(finalProject)
        withContext(Dispatchers.Main) { onDone(projectId) }
    }
}

package com.luopan.sky.project

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.luopan.sky.engine.PanoResult
import com.luopan.sky.capture.CapturedPhotoMeta
import com.luopan.sky.capture.CapturePose
import com.luopan.sky.engine.EVAL_WINDOW_PLANE
import com.luopan.sky.engine.GLAZING_NONE
import com.luopan.sky.engine.NormalizedBox
import com.luopan.sky.engine.PanoConfig
import com.luopan.sky.engine.PhotoPixels
import com.luopan.sky.engine.PinholeView
import com.luopan.sky.engine.SCENE_INDOOR_WINDOW
import com.luopan.sky.engine.SightingPoint
import com.luopan.sky.engine.Vec3
import com.luopan.sky.engine.boxFromBuilding
import com.luopan.sky.engine.deriveColStates
import com.luopan.sky.engine.maskFromBoxes
import com.luopan.sky.engine.sampleMask
import com.luopan.sky.engine.worldAxes
import com.luopan.sky.engine.wrapDeg360
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

const val CAPTURE_SCHEMA = "luopan.sky.capture/1"

data class ManualBuilding(
    val azCenterDeg: Double,
    val widthM: Double,
    val distanceM: Double,
    val heightM: Double,
    val label: String,
)

data class AnchorRecord(
    val source: String,
    val azOffsetDeg: Double,
    val azDeltaDeg: Double,
    val elWarning: Boolean,
)

data class OverhangRecord(
    val depthM: Double,
    val heightAboveM: Double,
)

data class SunEventRecord(
    val type: String,
    val tUtcMs: Long,
)

data class WindowOverviewRecord(
    val overviewFileName: String? = null,
    val hfovDeg: Double = 70.0,
    val vfovDeg: Double = 52.0,
    val zoomRatio: Float = 1.0f,
    val cameraId: String = "",
    val cameraPitchDeg: Double = 0.0,
    val cameraRollDeg: Double = 0.0,
    val standDistanceM: Double? = null,
    val windowApertureBox: NormalizedBox? = null,
    val estimatedWindowWidthM: Double? = null,
    val estimatedWindowHeightM: Double? = null,
    val estimatedWindowAreaM2: Double? = null,
    val areaUncertaintyPct: Int = 20,
    val areaEstimateSource: String = "none",
)

data class SkyCaptureProject(
    val id: String,
    val projectMode: String,
    val createdAtUtcMs: Long,
    val latDeg: Double,
    val lonDeg: Double,
    val cityLabel: String,
    val tzOffsetMinutes: Int,
    val yaw0GameDeg: Double,
    val startAbsForwardAzDeg: Double,
    val hfovDeg: Double,
    val vfovDeg: Double,
    val photos: List<CapturedPhotoMeta>,
    val manualBuildings: List<ManualBuilding>,
    val skylineCols: DoubleArray,
    val skylineTrees: BooleanArray,
    val upperCols: DoubleArray = DoubleArray(skylineCols.size) { Double.NaN },
    val segmentationSource: String = "heuristic",
    val anchor: AnchorRecord,
    val windowNormalAzDeg: Double,
    val overhang: OverhangRecord?,
    val sunEvents: List<SunEventRecord>,
    val floor: Int = 5,
    val oppositeFloors: Int? = null,
    val windowKind: String = "window",
    val note: String = "",
    val houseId: String = "",
    val houseName: String = "",
    val roomLabel: String = "",
    val sightingPoints: List<SightingPoint> = emptyList(),
    val colStates: ByteArray = deriveColStates(skylineCols, skylineTrees),
    val magAnomalyFlag: Boolean = false,
    val sceneType: String = SCENE_INDOOR_WINDOW,
    val evalRefPlane: String = EVAL_WINDOW_PLANE,
    val windowNormalSource: String = "coupled_camera",
    val cameraToWindowYawDeg: Double = 0.0,
    val panoAzMinDeg: Double = -100.0,
    val panoAzMaxDeg: Double = 100.0,
    val panoElMaxDeg: Double = 60.0,
    val windowOverview: WindowOverviewRecord? = null,
    val glazingType: String = GLAZING_NONE,
    val glassAttenuationRatio: Double = 1.0,
    val effectiveTransmittedMinutes: Double? = null,
) {
    fun toPanoConfig(): PanoConfig = PanoConfig(
        width = skylineCols.size.coerceAtLeast(100),
        height = if (panoElMaxDeg > 70.0) 400 else 350,
        azMinDeg = panoAzMinDeg,
        azMaxDeg = panoAzMaxDeg,
        elMinDeg = -10.0,
        elMaxDeg = panoElMaxDeg,
    )

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is SkyCaptureProject) return false
        return id == other.id &&
            projectMode == other.projectMode &&
            latDeg == other.latDeg &&
            lonDeg == other.lonDeg &&
            photos == other.photos &&
            manualBuildings == other.manualBuildings &&
            skylineCols.contentEquals(other.skylineCols) &&
            skylineTrees.contentEquals(other.skylineTrees) &&
            upperCols.contentEquals(other.upperCols) &&
            segmentationSource == other.segmentationSource &&
            anchor == other.anchor &&
            windowNormalAzDeg == other.windowNormalAzDeg &&
            overhang == other.overhang &&
            sunEvents == other.sunEvents &&
            floor == other.floor &&
            oppositeFloors == other.oppositeFloors &&
            windowKind == other.windowKind &&
            note == other.note &&
            houseId == other.houseId &&
            houseName == other.houseName &&
            roomLabel == other.roomLabel &&
            sightingPoints == other.sightingPoints &&
            colStates.contentEquals(other.colStates) &&
            magAnomalyFlag == other.magAnomalyFlag &&
            sceneType == other.sceneType &&
            evalRefPlane == other.evalRefPlane &&
            windowNormalSource == other.windowNormalSource &&
            cameraToWindowYawDeg == other.cameraToWindowYawDeg &&
            panoAzMinDeg == other.panoAzMinDeg &&
            panoAzMaxDeg == other.panoAzMaxDeg &&
            panoElMaxDeg == other.panoElMaxDeg &&
            windowOverview == other.windowOverview &&
            glazingType == other.glazingType &&
            glassAttenuationRatio == other.glassAttenuationRatio &&
            effectiveTransmittedMinutes == other.effectiveTransmittedMinutes
    }

    override fun hashCode(): Int {
        var result = id.hashCode()
        result = 31 * result + projectMode.hashCode()
        result = 31 * result + latDeg.hashCode()
        result = 31 * result + lonDeg.hashCode()
        result = 31 * result + skylineCols.contentHashCode()
        result = 31 * result + skylineTrees.contentHashCode()
        result = 31 * result + upperCols.contentHashCode()
        result = 31 * result + segmentationSource.hashCode()
        result = 31 * result + anchor.hashCode()
        result = 31 * result + windowNormalAzDeg.hashCode()
        result = 31 * result + houseId.hashCode()
        result = 31 * result + houseName.hashCode()
        result = 31 * result + roomLabel.hashCode()
        result = 31 * result + sightingPoints.hashCode()
        result = 31 * result + colStates.contentHashCode()
        result = 31 * result + magAnomalyFlag.hashCode()
        result = 31 * result + sceneType.hashCode()
        result = 31 * result + evalRefPlane.hashCode()
        result = 31 * result + windowNormalSource.hashCode()
        result = 31 * result + cameraToWindowYawDeg.hashCode()
        result = 31 * result + panoAzMinDeg.hashCode()
        result = 31 * result + panoAzMaxDeg.hashCode()
        result = 31 * result + panoElMaxDeg.hashCode()
        result = 31 * result + (windowOverview?.hashCode() ?: 0)
        result = 31 * result + glazingType.hashCode()
        result = 31 * result + glassAttenuationRatio.hashCode()
        result = 31 * result + (effectiveTransmittedMinutes?.hashCode() ?: 0)
        return result
    }
}

val DEFAULT_ROOM_LABELS = listOf("客厅阳台", "主卧", "次卧", "书房", "厨房", "其他窗")

fun nextSuggestedRoomLabel(existingLabels: Collection<String>): String {
    for (label in DEFAULT_ROOM_LABELS) {
        if (label !in existingLabels) return label
    }
    return "窗户 ${existingLabels.size + 1}"
}

fun defaultHouseName(createdAtUtcMs: Long, cityLabel: String): String {
    val hm = SimpleDateFormat("HH:mm", Locale.CHINA).format(Date(createdAtUtcMs))
    val prefix = cityLabel.ifBlank { "看房" }
    return "$prefix $hm"
}

class ProjectStore(private val context: Context) {
    private val rootDir: File
        get() = File(context.filesDir, "captures").also { it.mkdirs() }

    fun newProjectId(): String =
        SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())

    fun projectDir(id: String): File = File(rootDir, id)

    fun listProjects(): List<String> =
        rootDir.listFiles()
            ?.filter { it.isDirectory && File(it, "capture.json").isFile }
            ?.map { it.name }
            ?.sortedDescending()
            ?: emptyList()

    fun listHouseProjects(houseId: String): List<SkyCaptureProject> =
        listAllProjects()
            .filter { (it.houseId.ifBlank { it.id }) == houseId }
            .sortedBy { it.createdAtUtcMs }

    fun listAllProjects(): List<SkyCaptureProject> =
        listProjects().mapNotNull { id ->
            try {
                loadProject(id)
            } catch (_: Exception) {
                null
            }
        }.sortedByDescending { it.createdAtUtcMs }

    fun renameHouse(houseId: String, newName: String) {
        val clean = newName.trim()
        if (clean.isEmpty()) return
        for (p in listHouseProjects(houseId)) {
            saveProject(
                p.copy(
                    houseId = p.houseId.ifBlank { houseId },
                    houseName = clean,
                ),
            )
        }
    }

    fun deleteHouse(houseId: String) {
        for (p in listHouseProjects(houseId)) {
            deleteProject(p.id)
        }
    }

    fun saveProject(project: SkyCaptureProject) {
        val dir = projectDir(project.id)
        dir.mkdirs()
        File(dir, "capture.json").writeText(serializeProjectJson(project).toString(2))
    }

    fun loadProject(id: String): SkyCaptureProject? {
        val jsonFile = File(projectDir(id), "capture.json")
        if (!jsonFile.isFile) return null
        return parseProjectJson(JSONObject(jsonFile.readText()), id)
    }

    fun deleteProject(id: String) {
        projectDir(id).deleteRecursively()
    }

    fun savePanoramaBitmap(projectId: String, pano: PanoResult) {
        val dir = projectDir(projectId)
        dir.mkdirs()
        val bmp = Bitmap.createBitmap(pano.width, pano.height, Bitmap.Config.ARGB_8888)
        bmp.setPixels(pano.argb, 0, pano.width, 0, 0, pano.width, pano.height)
        File(dir, "pano.png").outputStream().use { out ->
            bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        bmp.recycle()
    }

    fun loadCachedPanorama(projectId: String, config: PanoConfig = PanoConfig()): PanoResult? {
        val file = File(projectDir(projectId), "pano.png")
        if (!file.isFile) return null
        val bmp = BitmapFactory.decodeFile(file.absolutePath) ?: return null
        val w = bmp.width
        val h = bmp.height
        if (w != config.width || h != config.height) {
            bmp.recycle()
            return null
        }
        val argb = IntArray(w * h)
        bmp.getPixels(argb, 0, w, 0, 0, w, h)
        bmp.recycle()
        val coverageMask = BooleanArray(w * h) { i -> (argb[i] ushr 24) > 0 }
        return PanoResult(argb, coverageMask, w, h)
    }

    fun appendSunEvent(id: String, type: String, tUtcMs: Long) {
        val project = loadProject(id) ?: return
        val events = project.sunEvents.toMutableList()
        events.add(SunEventRecord(type, tUtcMs))
        saveProject(project.copy(sunEvents = events))
    }

    fun loadPhotoPixelsForStitching(project: SkyCaptureProject): List<PhotoPixels> {
        val dir = projectDir(project.id)
        val out = mutableListOf<PhotoPixels>()
        for (photo in filterStitchablePhotos(project.photos)) {
            val file = File(dir, photo.fileName)
            if (!file.isFile) continue
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            var sampleSize = 4
            if (bounds.outWidth > 0 && bounds.outWidth / sampleSize < 320) {
                sampleSize = 2
            }
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val bmp = BitmapFactory.decodeFile(file.absolutePath, decodeOpts) ?: continue
            val w = bmp.width
            val h = bmp.height
            val argb = IntArray(w * h)
            bmp.getPixels(argb, 0, w, 0, 0, w, h)
            bmp.recycle()
            val gameR = photo.poseAfter.gameR ?: photo.poseBefore.gameR
            val frame = if (gameR != null) {
                worldAxes(gameR, photo.displayRotation)
            } else {
                worldAxes(FloatArray(9), photo.displayRotation)
            }
            // 将相机方向从 game 世界系旋回以 yaw0GameDeg 为正前方的相对参考系（relAz = 0 对应 +Y）
            val rotDeg = project.yaw0GameDeg
            val rawH = photo.hfovDeg ?: project.hfovDeg
            val rawV = photo.vfovDeg ?: project.vfovDeg
            val longFov = maxOf(rawH, rawV)
            val shortFov = minOf(rawH, rawV)
            val photoHfov = if (w >= h) longFov else shortFov
            val photoVfov = if (w >= h) shortFov else longFov
            val view = PinholeView(
                hfovDeg = photoHfov,
                vfovDeg = photoVfov,
                width = w,
                height = h,
                forward = rotateAroundZCw(frame.forward, -rotDeg),
                right = rotateAroundZCw(frame.right, -rotDeg),
                up = rotateAroundZCw(frame.up, -rotDeg),
            )
            out.add(PhotoPixels(w, h, argb, view))
        }
        return out
    }

    private fun serializeProject(project: SkyCaptureProject): JSONObject =
        serializeProjectJson(project)

    private fun parseProject(json: JSONObject, id: String): SkyCaptureProject =
        parseProjectJson(json, id)

    companion object {
        fun filterStitchablePhotos(photos: List<CapturedPhotoMeta>): List<CapturedPhotoMeta> =
            photos.filter { it.captureStage != "overview" && it.fileName != "overview.jpg" }

        fun serializeProjectJson(project: SkyCaptureProject): JSONObject {
            val json = JSONObject()
        json.put("schema", CAPTURE_SCHEMA)
        json.put("id", project.id)
        json.put("projectMode", project.projectMode)
        json.put("createdAtUtcMs", project.createdAtUtcMs)
        json.put("latDeg", project.latDeg)
        json.put("lonDeg", project.lonDeg)
        json.put("cityLabel", project.cityLabel)
        json.put("tzOffsetMinutes", project.tzOffsetMinutes)
        json.put("yaw0GameDeg", project.yaw0GameDeg)
        json.put("startAbsForwardAzDeg", project.startAbsForwardAzDeg)
        json.put("hfovDeg", project.hfovDeg)
        json.put("vfovDeg", project.vfovDeg)

        val photosArr = JSONArray()
        for (p in project.photos) {
            val pObj = JSONObject()
                .put("index", p.index)
                .put("fileName", p.fileName)
                .put("relYawDeg", p.relYawDeg)
                .put("displayRotation", p.displayRotation)
                .put("poseBefore", poseToJson(p.poseBefore))
                .put("poseAfter", poseToJson(p.poseAfter))
                .put("widthPx", p.widthPx)
                .put("heightPx", p.heightPx)
                .put("orientationWarning", p.orientationWarning)
                .put("zoomRatio", p.zoomRatio.toDouble())
                .put("cameraId", p.cameraId)
                .put("captureStage", p.captureStage)
            if (p.hfovDeg != null) pObj.put("hfovDeg", p.hfovDeg)
            if (p.vfovDeg != null) pObj.put("vfovDeg", p.vfovDeg)
            photosArr.put(pObj)
        }
        json.put("photos", photosArr)

        val manualArr = JSONArray()
        for (b in project.manualBuildings) {
            manualArr.put(
                JSONObject()
                    .put("azCenterDeg", b.azCenterDeg)
                    .put("widthM", b.widthM)
                    .put("distanceM", b.distanceM)
                    .put("heightM", b.heightM)
                    .put("label", b.label),
            )
        }
        json.put("manualBuildings", manualArr)

        val skylineArr = JSONArray()
        for (v in project.skylineCols) {
            skylineArr.put(if (v.isNaN()) JSONObject.NULL else v)
        }
        json.put("skylineCols", skylineArr)

        val treesArr = JSONArray()
        for (t in project.skylineTrees) treesArr.put(t)
        json.put("skylineTrees", treesArr)

        val upperArr = JSONArray()
        for (v in project.upperCols) {
            upperArr.put(if (v.isNaN()) JSONObject.NULL else v)
        }
        json.put("upperCols", upperArr)
        json.put("segmentationSource", project.segmentationSource)

        json.put(
            "anchor",
            JSONObject()
                .put("source", project.anchor.source)
                .put("azOffsetDeg", project.anchor.azOffsetDeg)
                .put("azDeltaDeg", project.anchor.azDeltaDeg)
                .put("elWarning", project.anchor.elWarning),
        )
        json.put("windowNormalAzDeg", project.windowNormalAzDeg)
        if (project.overhang != null) {
            json.put(
                "overhang",
                JSONObject()
                    .put("depthM", project.overhang.depthM)
                    .put("heightAboveM", project.overhang.heightAboveM),
            )
        } else {
            json.put("overhang", JSONObject.NULL)
        }

        val eventsArr = JSONArray()
        for (e in project.sunEvents) {
            eventsArr.put(
                JSONObject()
                    .put("type", e.type)
                    .put("tUtcMs", e.tUtcMs),
            )
        }
        json.put("sunEvents", eventsArr)
        json.put("floor", project.floor)
        if (project.oppositeFloors != null) {
            json.put("oppositeFloors", project.oppositeFloors)
        }
        json.put("windowKind", project.windowKind)
        json.put("note", project.note)
        json.put("houseId", project.houseId)
        json.put("houseName", project.houseName)
        json.put("roomLabel", project.roomLabel)
        val sightingArr = JSONArray()
        for (sp in project.sightingPoints) {
            sightingArr.put(
                JSONObject()
                    .put("trueAzDeg", sp.trueAzDeg)
                    .put("elDeg", sp.elDeg)
                    .put("label", sp.label)
                    .put("tag", sp.tag),
            )
        }
        json.put("sightingPoints", sightingArr)
        val colStatesArr = JSONArray()
        for (st in project.colStates) colStatesArr.put(st.toInt())
        json.put("colStates", colStatesArr)
        json.put("magAnomalyFlag", project.magAnomalyFlag)
        json.put("sceneType", project.sceneType)
        json.put("evalRefPlane", project.evalRefPlane)
        json.put("windowNormalSource", project.windowNormalSource)
        json.put("cameraToWindowYawDeg", project.cameraToWindowYawDeg)
        json.put("panoAzMinDeg", project.panoAzMinDeg)
        json.put("panoAzMaxDeg", project.panoAzMaxDeg)
        json.put("panoElMaxDeg", project.panoElMaxDeg)
        project.windowOverview?.let { ov ->
            val ovObj = JSONObject()
                .put("hfovDeg", ov.hfovDeg)
                .put("vfovDeg", ov.vfovDeg)
                .put("zoomRatio", ov.zoomRatio.toDouble())
                .put("cameraId", ov.cameraId)
                .put("cameraPitchDeg", ov.cameraPitchDeg)
                .put("cameraRollDeg", ov.cameraRollDeg)
                .put("areaUncertaintyPct", ov.areaUncertaintyPct)
                .put("areaEstimateSource", ov.areaEstimateSource)
            if (ov.overviewFileName != null) ovObj.put("overviewFileName", ov.overviewFileName)
            if (ov.standDistanceM != null) ovObj.put("standDistanceM", ov.standDistanceM)
            ov.windowApertureBox?.let { bx ->
                ovObj.put(
                    "windowApertureBox",
                    JSONObject()
                        .put("left", bx.left)
                        .put("top", bx.top)
                        .put("right", bx.right)
                        .put("bottom", bx.bottom),
                )
            }
            if (ov.estimatedWindowWidthM != null) ovObj.put("estimatedWindowWidthM", ov.estimatedWindowWidthM)
            if (ov.estimatedWindowHeightM != null) ovObj.put("estimatedWindowHeightM", ov.estimatedWindowHeightM)
            if (ov.estimatedWindowAreaM2 != null) ovObj.put("estimatedWindowAreaM2", ov.estimatedWindowAreaM2)
            json.put("windowOverview", ovObj)
        }
        json.put("glazingType", project.glazingType)
        json.put("glassAttenuationRatio", project.glassAttenuationRatio)
        if (project.effectiveTransmittedMinutes != null) {
            json.put("effectiveTransmittedMinutes", project.effectiveTransmittedMinutes)
        }
        return json
    }

    fun parseProjectJson(json: JSONObject, id: String): SkyCaptureProject {
        val schema = json.optString("schema", CAPTURE_SCHEMA)
        check(schema == CAPTURE_SCHEMA) { "Unsupported schema: $schema" }
        val panoWidth = PanoConfig().width
        val skylineJson = json.optJSONArray("skylineCols")
        val skylineCols = if (skylineJson != null) {
            DoubleArray(skylineJson.length()) { i ->
                if (skylineJson.isNull(i)) Double.NaN else skylineJson.getDouble(i)
            }
        } else {
            DoubleArray(panoWidth) { Double.NaN }
        }
        val treesJson = json.optJSONArray("skylineTrees")
        val skylineTrees = if (treesJson != null) {
            BooleanArray(treesJson.length()) { i -> treesJson.getBoolean(i) }
        } else {
            BooleanArray(skylineCols.size) { false }
        }
        val upperJson = json.optJSONArray("upperCols")
        val upperCols = if (upperJson != null) {
            DoubleArray(upperJson.length()) { i ->
                if (upperJson.isNull(i)) Double.NaN else upperJson.getDouble(i)
            }
        } else {
            DoubleArray(skylineCols.size) { Double.NaN }
        }
        val segmentationSource = json.optString("segmentationSource", "heuristic")

        val photosArr = json.optJSONArray("photos") ?: JSONArray()
        val photos = mutableListOf<CapturedPhotoMeta>()
        for (i in 0 until photosArr.length()) {
            val p = photosArr.getJSONObject(i)
            photos.add(
                CapturedPhotoMeta(
                    index = p.getInt("index"),
                    fileName = p.getString("fileName"),
                    relYawDeg = p.getDouble("relYawDeg"),
                    displayRotation = p.optInt("displayRotation", 0),
                    poseBefore = poseFromJson(p.getJSONObject("poseBefore")),
                    poseAfter = poseFromJson(p.getJSONObject("poseAfter")),
                    widthPx = p.optInt("widthPx", 0),
                    heightPx = p.optInt("heightPx", 0),
                    orientationWarning = p.optBoolean("orientationWarning", false),
                    hfovDeg = if (p.has("hfovDeg") && !p.isNull("hfovDeg")) p.getDouble("hfovDeg") else null,
                    vfovDeg = if (p.has("vfovDeg") && !p.isNull("vfovDeg")) p.getDouble("vfovDeg") else null,
                    zoomRatio = p.optDouble("zoomRatio", 1.0).toFloat(),
                    cameraId = p.optString("cameraId", ""),
                    captureStage = p.optString("captureStage", "outdoor_skyline"),
                ),
            )
        }

        val manualArr = json.optJSONArray("manualBuildings") ?: JSONArray()
        val manuals = mutableListOf<ManualBuilding>()
        for (i in 0 until manualArr.length()) {
            val m = manualArr.getJSONObject(i)
            manuals.add(
                ManualBuilding(
                    azCenterDeg = m.getDouble("azCenterDeg"),
                    widthM = m.getDouble("widthM"),
                    distanceM = m.getDouble("distanceM"),
                    heightM = m.getDouble("heightM"),
                    label = m.optString("label", ""),
                ),
            )
        }

        val anchorJson = json.optJSONObject("anchor")
        val anchor = if (anchorJson != null) {
            AnchorRecord(
                source = anchorJson.optString("source", "manual"),
                azOffsetDeg = anchorJson.optDouble("azOffsetDeg", 0.0),
                azDeltaDeg = anchorJson.optDouble("azDeltaDeg", 3.0),
                elWarning = anchorJson.optBoolean("elWarning", false),
            )
        } else {
            AnchorRecord("manual", 0.0, 3.0, false)
        }

        val overhang = when {
            json.isNull("overhang") -> null
            else -> {
                val overhangJson = json.optJSONObject("overhang")
                if (overhangJson == null) {
                    null
                } else {
                    OverhangRecord(
                        depthM = overhangJson.optDouble("depthM", 0.0),
                        heightAboveM = overhangJson.optDouble("heightAboveM", 0.0),
                    )
                }
            }
        }

        val eventsArr = json.optJSONArray("sunEvents") ?: JSONArray()
        val events = mutableListOf<SunEventRecord>()
        for (i in 0 until eventsArr.length()) {
            val e = eventsArr.getJSONObject(i)
            events.add(SunEventRecord(e.getString("type"), e.getLong("tUtcMs")))
        }

        return SkyCaptureProject(
            id = json.optString("id", id),
            projectMode = json.optString("projectMode", "scan"),
            createdAtUtcMs = json.optLong("createdAtUtcMs", System.currentTimeMillis()),
            latDeg = json.optDouble("latDeg", 0.0),
            lonDeg = json.optDouble("lonDeg", 0.0),
            cityLabel = json.optString("cityLabel", ""),
            tzOffsetMinutes = json.optInt("tzOffsetMinutes", 480),
            yaw0GameDeg = json.optDouble("yaw0GameDeg", 0.0),
            startAbsForwardAzDeg = json.optDouble("startAbsForwardAzDeg", 0.0),
            hfovDeg = json.optDouble("hfovDeg", 70.0),
            vfovDeg = json.optDouble("vfovDeg", 52.0),
            photos = photos,
            manualBuildings = manuals,
            skylineCols = skylineCols,
            skylineTrees = skylineTrees,
            upperCols = upperCols,
            segmentationSource = segmentationSource,
            anchor = anchor,
            windowNormalAzDeg = json.optDouble("windowNormalAzDeg", 0.0),
            overhang = overhang,
            sunEvents = events,
            floor = json.optInt("floor", 5),
            oppositeFloors = if (json.has("oppositeFloors") && !json.isNull("oppositeFloors")) {
                json.getInt("oppositeFloors")
            } else {
                null
            },
            windowKind = json.optString("windowKind", "window"),
            note = json.optString("note", ""),
            houseId = json.optString("houseId", ""),
            houseName = json.optString("houseName", ""),
            roomLabel = json.optString("roomLabel", ""),
            sightingPoints = parseSightingPoints(json.optJSONArray("sightingPoints")),
            colStates = parseColStates(json.optJSONArray("colStates"), skylineCols, skylineTrees),
            magAnomalyFlag = json.optBoolean("magAnomalyFlag", false),
            sceneType = json.optString("sceneType", SCENE_INDOOR_WINDOW),
            evalRefPlane = json.optString("evalRefPlane", EVAL_WINDOW_PLANE),
            windowNormalSource = json.optString("windowNormalSource", "coupled_camera"),
            cameraToWindowYawDeg = json.optDouble("cameraToWindowYawDeg", 0.0),
            panoAzMinDeg = json.optDouble("panoAzMinDeg", -100.0),
            panoAzMaxDeg = json.optDouble("panoAzMaxDeg", 100.0),
            panoElMaxDeg = json.optDouble("panoElMaxDeg", 60.0),
            windowOverview = parseWindowOverview(json.optJSONObject("windowOverview")),
            glazingType = json.optString("glazingType", GLAZING_NONE),
            glassAttenuationRatio = json.optDouble("glassAttenuationRatio", 1.0),
            effectiveTransmittedMinutes = if (json.has("effectiveTransmittedMinutes") && !json.isNull("effectiveTransmittedMinutes")) {
                json.getDouble("effectiveTransmittedMinutes")
            } else {
                null
            },
        )
    }

    private fun parseWindowOverview(obj: JSONObject?): WindowOverviewRecord? {
        if (obj == null) return null
        val bxObj = obj.optJSONObject("windowApertureBox")
        val box = if (bxObj != null) {
            NormalizedBox(
                left = bxObj.optDouble("left", 0.25),
                top = bxObj.optDouble("top", 0.20),
                right = bxObj.optDouble("right", 0.75),
                bottom = bxObj.optDouble("bottom", 0.75),
            )
        } else {
            null
        }
        return WindowOverviewRecord(
            overviewFileName = if (obj.has("overviewFileName") && !obj.isNull("overviewFileName")) obj.optString("overviewFileName", "") else null,
            hfovDeg = obj.optDouble("hfovDeg", 70.0),
            vfovDeg = obj.optDouble("vfovDeg", 52.0),
            zoomRatio = obj.optDouble("zoomRatio", 1.0).toFloat(),
            cameraId = obj.optString("cameraId", ""),
            cameraPitchDeg = obj.optDouble("cameraPitchDeg", 0.0),
            cameraRollDeg = obj.optDouble("cameraRollDeg", 0.0),
            standDistanceM = if (obj.has("standDistanceM") && !obj.isNull("standDistanceM")) obj.getDouble("standDistanceM") else null,
            windowApertureBox = box,
            estimatedWindowWidthM = if (obj.has("estimatedWindowWidthM") && !obj.isNull("estimatedWindowWidthM")) obj.getDouble("estimatedWindowWidthM") else null,
            estimatedWindowHeightM = if (obj.has("estimatedWindowHeightM") && !obj.isNull("estimatedWindowHeightM")) obj.getDouble("estimatedWindowHeightM") else null,
            estimatedWindowAreaM2 = if (obj.has("estimatedWindowAreaM2") && !obj.isNull("estimatedWindowAreaM2")) obj.getDouble("estimatedWindowAreaM2") else null,
            areaUncertaintyPct = obj.optInt("areaUncertaintyPct", 20),
            areaEstimateSource = obj.optString("areaEstimateSource", "none"),
        )
    }

    private fun parseSightingPoints(arr: JSONArray?): List<SightingPoint> {
        if (arr == null) return emptyList()
        val out = mutableListOf<SightingPoint>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            out.add(
                SightingPoint(
                    trueAzDeg = o.optDouble("trueAzDeg", 180.0),
                    elDeg = o.optDouble("elDeg", 0.0),
                    label = o.optString("label", ""),
                    tag = o.optString("tag", "block"),
                ),
            )
        }
        return out
    }

    private fun parseColStates(
        arr: JSONArray?,
        skylineCols: DoubleArray,
        skylineTrees: BooleanArray,
    ): ByteArray {
        if (arr == null || arr.length() != skylineCols.size) {
            return deriveColStates(skylineCols, skylineTrees)
        }
        return ByteArray(arr.length()) { i -> arr.optInt(i, -1).toByte() }
    }

    private fun poseToJson(pose: CapturePose): JSONObject =
        JSONObject()
            .put("relYawDeg", pose.relYawDeg)
            .put("elDeg", pose.elDeg)
            .put("rollDeg", pose.rollDeg)
            .put("capturedAtUtcMs", pose.capturedAtUtcMs)
            .put("gameR", floatArrayToJson(pose.gameR))
            .put("absR", floatArrayToJson(pose.absR))

    private fun poseFromJson(json: JSONObject): CapturePose =
        CapturePose(
            relYawDeg = json.optDouble("relYawDeg", 0.0),
            elDeg = json.optDouble("elDeg", 0.0),
            rollDeg = json.optDouble("rollDeg", 0.0),
            capturedAtUtcMs = json.optLong("capturedAtUtcMs", 0L),
            gameR = jsonArrayToFloatArray(json.optJSONArray("gameR")),
            absR = jsonArrayToFloatArray(json.optJSONArray("absR")),
        )

    private fun floatArrayToJson(values: FloatArray?): JSONArray {
        val arr = JSONArray()
        if (values == null) return arr
        for (v in values) arr.put(v.toDouble())
        return arr
    }

    private fun jsonArrayToFloatArray(arr: JSONArray?): FloatArray? {
        if (arr == null || arr.length() != 9) return null
        return FloatArray(9) { i -> arr.getDouble(i).toFloat() }
    }
    }

    private fun rotateAroundZCw(v: Vec3, cwDeg: Double): Vec3 {
        // ENU 中方位角从北(+Y)顺时针向东(+X)，顺时针旋转 cwDeg：
        // x' = x*cos(a) + y*sin(a), y' = -x*sin(a) + y*cos(a)
        val a = cwDeg * PI / 180.0
        val c = cos(a)
        val s = sin(a)
        return Vec3(v.x * c + v.y * s, -v.x * s + v.y * c, v.z)
    }
}

fun skylineColsFromManualBuildings(
    buildings: List<ManualBuilding>,
    floor: Int,
    anchorAzOffsetDeg: Double,
    config: PanoConfig = PanoConfig(),
): DoubleArray {
    val eyeHeightM = (floor - 1) * 3.0 + 0.9
    val boxes = buildings.map { b ->
        boxFromBuilding(b.azCenterDeg, b.widthM, b.distanceM, b.heightM, eyeHeightM)
    }
    val mask = maskFromBoxes(boxes)
    val w = config.width
    val out = DoubleArray(w)
    for (col in 0 until w) {
        val relAz = config.azMinDeg + (col + 0.5) / w * (config.azMaxDeg - config.azMinDeg)
        out[col] = sampleMask(mask, wrapDeg360(anchorAzOffsetDeg + relAz))
    }
    return out
}
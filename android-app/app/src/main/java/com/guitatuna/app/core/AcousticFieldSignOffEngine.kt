package com.guitatuna.app.core

import android.content.Context
import android.content.Intent
import android.os.Build
import android.widget.Toast
import androidx.core.content.FileProvider
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

enum class AcousticSignOffScenario(val labelZh: String, val labelEn: String) {
    S1_QUIET_NEAR("S1 · 安静近距拾音", "S1 · Quiet Near-Field"),
    S2_LIVING_ROOM_DESK("S2 · 客厅桌面反射", "S2 · Living-Room Desk Reflection"),
    S3_SPEAKER_PLAYBACK_DOUBLE_TALK("S3 · 外放伴奏双讲抗串音", "S3 · Speaker Playback Double-Talk"),
    OBOE_30MIN_ZERO_XRUN_SOAK("30 分钟 Oboe 零 XRun 长稳", "30-Min Oboe Zero-XRun Soak")
}

data class AcousticSignOffReport(
    val reportId: String,
    val scenario: AcousticSignOffScenario,
    val source: String,
    val createdAtIso: String,
    val deviceManufacturer: String,
    val deviceModel: String,
    val androidSdkInt: Int,
    val engineBackend: String,
    val sampleRateHz: Int,
    val framesPerBurst: Int,
    val durationSec: Long,
    val xrunStart: Long,
    val xrunEnd: Long,
    val xrunDelta: Long,
    val noiseFloorDbfs: Double,
    val aecSuppressionP50Db: Double,
    val aecSuppressionP95Db: Double,
    val sampleFrameCount: Int,
    val echoRejectedFrames: Int,
    val confidenceHistogramBins: List<Int>,
    val signOffPassed: Boolean,
    val failureReasons: List<String>,
    val reportPath: String = ""
)

/**
 * Real-device acoustic & zero-XRun field sign-off harness.
 *
 * Strictly zero network permissions: captures hardware diagnostics, XRun deltas,
 * noise floor, AEC suppression percentiles, and chord confidence histograms into
 * filesDir/recordings/acoustic_signoff/ for local FileProvider export.
 * Never fabricates hardware numbers — marks real device captures vs JVM tests explicitly.
 */
object AcousticFieldSignOffEngine {

    private const val SUBDIR = "recordings/acoustic_signoff"
    private const val SOAK_REQUIRED_DURATION_SEC = 1800L
    private const val MAX_REPORTS_KEPT = 20

    class SessionCollector(
        val scenario: AcousticSignOffScenario,
        val source: String = "REAL_DEVICE_MEASURED",
        val deviceManufacturer: String,
        val deviceModel: String,
        val androidSdkInt: Int,
        val engineBackend: String,
        val sampleRateHz: Int,
        val framesPerBurst: Int,
        val xrunStart: Long,
        val startedAtMs: Long = System.currentTimeMillis()
    ) {
        private val noiseSamplesDbfs = ArrayList<Double>(256)
        private val aecSuppressionsDb = ArrayList<Double>(256)
        private val confBins = IntArray(10)
        private var frameCount = 0
        private var echoRejected = 0

        @Synchronized
        fun recordFrame(
            rms: Double,
            confidence: Double,
            echoRejectedFrame: Boolean,
            aecSuppressionDb: Double? = null
        ) {
            frameCount++
            if (rms > 0.0 && rms.isFinite()) {
                val dbfs = (20.0 * log10(max(1e-6, rms))).coerceIn(-96.0, 0.0)
                if (noiseSamplesDbfs.size < 4096) {
                    noiseSamplesDbfs.add(dbfs)
                }
            }
            if (echoRejectedFrame) {
                echoRejected++
            } else {
                val bin = (confidence.coerceIn(0.0, 0.9999) * 10.0).toInt().coerceIn(0, 9)
                confBins[bin]++
            }
            if (aecSuppressionDb != null && aecSuppressionDb.isFinite()) {
                if (aecSuppressionsDb.size < 4096) {
                    aecSuppressionsDb.add(aecSuppressionDb)
                }
            }
        }

        @Synchronized
        fun finalizeReport(xrunEnd: Long, endedAtMs: Long = System.currentTimeMillis()): AcousticSignOffReport {
            val durSec = max(0L, (endedAtMs - startedAtMs) / 1000L)
            val xrunDelta = max(0L, xrunEnd - xrunStart)
            val noiseFloor = if (noiseSamplesDbfs.isNotEmpty()) {
                percentile(noiseSamplesDbfs, 20.0)
            } else {
                -96.0
            }
            val aecP50 = if (aecSuppressionsDb.isNotEmpty()) percentile(aecSuppressionsDb, 50.0) else 0.0
            val aecP95 = if (aecSuppressionsDb.isNotEmpty()) percentile(aecSuppressionsDb, 95.0) else 0.0

            val reasons = ArrayList<String>()
            if (xrunDelta > 0L) {
                reasons.add("XRUN_DELTA_NONZERO:$xrunDelta")
            }
            if (scenario == AcousticSignOffScenario.OBOE_30MIN_ZERO_XRUN_SOAK && durSec < SOAK_REQUIRED_DURATION_SEC) {
                reasons.add("SOAK_DURATION_SHORT:${durSec}s<${SOAK_REQUIRED_DURATION_SEC}s")
            }
            if (scenario == AcousticSignOffScenario.S3_SPEAKER_PLAYBACK_DOUBLE_TALK &&
                aecSuppressionsDb.isNotEmpty() && aecP50 < 2.0
            ) {
                reasons.add("AEC_SUPPRESSION_LOW_P50:${round1(aecP50)}dB")
            }
            if (scenario != AcousticSignOffScenario.OBOE_30MIN_ZERO_XRUN_SOAK && frameCount == 0) {
                reasons.add("NO_AUDIO_FRAMES_CAPTURED")
            }

            val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }
            val reportId = "signoff_${scenario.name.lowercase(Locale.US)}_$endedAtMs"
            return AcousticSignOffReport(
                reportId = reportId,
                scenario = scenario,
                source = source,
                createdAtIso = fmt.format(Date(endedAtMs)),
                deviceManufacturer = deviceManufacturer,
                deviceModel = deviceModel,
                androidSdkInt = androidSdkInt,
                engineBackend = engineBackend,
                sampleRateHz = sampleRateHz,
                framesPerBurst = framesPerBurst,
                durationSec = durSec,
                xrunStart = xrunStart,
                xrunEnd = xrunEnd,
                xrunDelta = xrunDelta,
                noiseFloorDbfs = round1(noiseFloor),
                aecSuppressionP50Db = round1(aecP50),
                aecSuppressionP95Db = round1(aecP95),
                sampleFrameCount = frameCount,
                echoRejectedFrames = echoRejected,
                confidenceHistogramBins = confBins.toList(),
                signOffPassed = reasons.isEmpty(),
                failureReasons = reasons
            )
        }
    }

    fun startDeviceSession(
        scenario: AcousticSignOffScenario,
        engine: GuitarAudioEngine
    ): SessionCollector {
        val diag = engine.readDiagnostics()
        return SessionCollector(
            scenario = scenario,
            source = "REAL_DEVICE_MEASURED",
            deviceManufacturer = Build.MANUFACTURER ?: "unknown",
            deviceModel = Build.MODEL ?: "unknown",
            androidSdkInt = Build.VERSION.SDK_INT,
            engineBackend = diag.activeEngine,
            sampleRateHz = diag.sampleRateHz,
            framesPerBurst = diag.framesPerBurst,
            xrunStart = diag.xrunCount
        )
    }

    fun captureInstantDeviceSnapshot(
        context: Context,
        engine: GuitarAudioEngine,
        scenario: AcousticSignOffScenario = AcousticSignOffScenario.S1_QUIET_NEAR
    ): AcousticSignOffReport {
        val diag = engine.readDiagnostics()
        val collector = startDeviceSession(scenario, engine)
        val raw = collector.finalizeReport(xrunEnd = diag.xrunCount)
        // Explicitly note when snapshot has zero captured mic frames so it can never be mistaken for passed field test
        val dir = File(context.filesDir, SUBDIR)
        return saveReport(dir, raw)
    }

    fun computeRms(pcm16: ShortArray, length: Int): Double {
        val n = length.coerceAtMost(pcm16.size)
        if (n <= 0) return 0.0
        var sumSq = 0.0
        for (i in 0 until n) {
            val v = pcm16[i] / 32768.0
            sumSq += v * v
        }
        return sqrt(sumSq / n)
    }

    fun serializeReportJson(report: AcousticSignOffReport): String {
        return JSONObject().apply {
            put("schema_version", 1)
            put("report_id", report.reportId)
            put("scenario", report.scenario.name)
            put("source", report.source)
            put("created_at_iso", report.createdAtIso)
            put("device_manufacturer", report.deviceManufacturer)
            put("device_model", report.deviceModel)
            put("android_sdk_int", report.androidSdkInt)
            put("engine_backend", report.engineBackend)
            put("sample_rate_hz", report.sampleRateHz)
            put("frames_per_burst", report.framesPerBurst)
            put("duration_sec", report.durationSec)
            put("xrun_start", report.xrunStart)
            put("xrun_end", report.xrunEnd)
            put("xrun_delta", report.xrunDelta)
            put("noise_floor_dbfs", report.noiseFloorDbfs)
            put("aec_suppression_p50_db", report.aecSuppressionP50Db)
            put("aec_suppression_p95_db", report.aecSuppressionP95Db)
            put("sample_frame_count", report.sampleFrameCount)
            put("echo_rejected_frames", report.echoRejectedFrames)
            put("confidence_histogram_bins", JSONArray(report.confidenceHistogramBins))
            put("sign_off_passed", report.signOffPassed)
            put("failure_reasons", JSONArray(report.failureReasons))
        }.toString(2)
    }

    fun saveReport(baseDir: File, report: AcousticSignOffReport): AcousticSignOffReport {
        if (!baseDir.exists()) baseDir.mkdirs()
        val outFile = File(baseDir, "${report.reportId}.json")
        val tmpFile = File(baseDir, "${report.reportId}.json.tmp")
        tmpFile.writeText(serializeReportJson(report), Charsets.UTF_8)
        if (!tmpFile.renameTo(outFile)) {
            outFile.writeText(serializeReportJson(report), Charsets.UTF_8)
            tmpFile.delete()
        }
        pruneOldReports(baseDir)
        return report.copy(reportPath = outFile.absolutePath)
    }

    fun shareReport(context: Context, report: AcousticSignOffReport, engineFallbackToast: String) {
        val file = File(report.reportPath)
        if (!file.exists()) {
            Toast.makeText(context, engineFallbackToast, Toast.LENGTH_SHORT).show()
            return
        }
        try {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "application/json"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, report.reportId))
        } catch (_: Throwable) {
            Toast.makeText(context, engineFallbackToast, Toast.LENGTH_SHORT).show()
        }
    }

    private fun pruneOldReports(dir: File) {
        val files = dir.listFiles { f -> f.isFile && f.name.endsWith(".json") }
            ?.sortedByDescending { it.lastModified() }
            ?: return
        files.drop(MAX_REPORTS_KEPT).forEach { runCatching { it.delete() } }
    }

    private fun percentile(values: List<Double>, p: Double): Double {
        if (values.isEmpty()) return 0.0
        val sorted = values.sorted()
        val idx = ((p / 100.0) * (sorted.size - 1)).coerceIn(0.0, (sorted.size - 1).toDouble())
        val i0 = idx.toInt()
        val i1 = minOf(sorted.size - 1, i0 + 1)
        val frac = idx - i0
        return sorted[i0] + frac * (sorted[i1] - sorted[i0])
    }

    private fun round1(v: Double): Double = (v * 10.0).roundToInt() / 10.0
}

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

data class GuidedChordStat(
    val chord: String,
    val frames: Int,
    val hits: Int,
    val meanConfidence: Double,
    val echoRejectedFrames: Int
)

data class CalibrationFrameSample(
    val targetChord: String,
    val detectedChord: String,
    val matched: Boolean,
    val confidence: Double,
    val rms: Double,
    val aecSuppressionDb: Double
)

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
    val reportPath: String = "",
    val measuredRoundTripLatencyMs: Int = 0,
    val recommendedRmsGate: Double = ChordDetectorEngine.DEFAULT_RMS_GATE,
    val guidedEvaluatedFrames: Int = 0,
    val guidedHitFrames: Int = 0,
    val guidedChordAccuracy: Double = 0.0,
    val perChordStats: Map<String, GuidedChordStat> = emptyMap(),
    val calibrationSamples: List<CalibrationFrameSample> = emptyList(),
    val validGuitarSignalFrames: Int = 0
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
    private const val MAX_CALIBRATION_SAMPLES = 512

    val GUIDED_CHORD_SEQUENCE = listOf("C", "G", "Am", "F")

    fun guidedTargetForElapsedMs(elapsedMs: Long): String? = when {
        elapsedMs < 2000L -> null
        elapsedMs < 5500L -> "C"
        elapsedMs < 9000L -> "G"
        elapsedMs < 12500L -> "Am"
        else -> "F"
    }

    private class MutableChordAcc {
        var frames = 0
        var hits = 0
        var confSum = 0.0
        var echoRejected = 0
    }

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
        private val ambientRmsSamples = ArrayList<Double>(128)
        private val latencySamplesMs = ArrayList<Int>(16)
        private val aecSuppressionsDb = ArrayList<Double>(256)
        private val chordAccs = LinkedHashMap<String, MutableChordAcc>()
        private val calibrationSamples = ArrayList<CalibrationFrameSample>(MAX_CALIBRATION_SAMPLES)
        private val confBins = IntArray(10)
        private var frameCount = 0
        private var echoRejected = 0
        private var guidedEvaluated = 0
        private var guidedHits = 0
        private var validGuitarSignalFrames = 0

        @Synchronized
        fun currentMedianLatencyMs(fallbackMs: Int): Int {
            if (latencySamplesMs.isEmpty()) return fallbackMs
            val sorted = latencySamplesMs.sorted()
            val mid = sorted.size / 2
            return if (sorted.size % 2 == 0) {
                ((sorted[mid - 1] + sorted[mid]) / 2.0).roundToInt()
            } else {
                sorted[mid]
            }
        }

        @Synchronized
        fun recordAmbientFrame(rms: Double) {
            if (rms > 0.0 && rms.isFinite() && ambientRmsSamples.size < 1024) {
                ambientRmsSamples.add(rms)
            }
            if (rms > 0.0 && rms.isFinite() && noiseSamplesDbfs.size < 4096) {
                noiseSamplesDbfs.add((20.0 * log10(max(1e-6, rms))).coerceIn(-96.0, 0.0))
            }
            frameCount++
        }

        @Synchronized
        fun recordLatencySample(roundTripMs: Int) {
            if (roundTripMs in 18..420 && latencySamplesMs.size < 64) {
                latencySamplesMs.add(roundTripMs)
            }
        }

        @Synchronized
        fun recordGuidedChordFrame(
            targetChord: String,
            detectedChord: String,
            matched: Boolean,
            confidence: Double,
            rms: Double,
            echoRejectedFrame: Boolean,
            aecSuppressionDb: Double? = null
        ) {
            recordFrame(rms, confidence, echoRejectedFrame, aecSuppressionDb)
            val acc = chordAccs.getOrPut(targetChord) { MutableChordAcc() }
            acc.frames++
            if (echoRejectedFrame) {
                acc.echoRejected++
            } else {
                acc.confSum += confidence.coerceIn(0.0, 1.0)
                if (matched) acc.hits++
                guidedEvaluated++
                if (matched) guidedHits++
                if (rms >= 0.010 && detectedChord.isNotBlank()) {
                    validGuitarSignalFrames++
                }
            }
            if ((rms >= 0.008 || echoRejectedFrame) && calibrationSamples.size < MAX_CALIBRATION_SAMPLES) {
                calibrationSamples.add(
                    CalibrationFrameSample(
                        targetChord = targetChord,
                        detectedChord = detectedChord,
                        matched = matched,
                        confidence = round3(confidence.coerceIn(0.0, 1.0)),
                        rms = round4(rms.coerceAtLeast(0.0)),
                        aecSuppressionDb = round1(aecSuppressionDb ?: 0.0)
                    )
                )
            }
        }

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
            val noiseFloor = when {
                ambientRmsSamples.isNotEmpty() -> {
                    val ambDbfs = ambientRmsSamples.map { (20.0 * log10(max(1e-6, it))).coerceIn(-96.0, 0.0) }
                    percentile(ambDbfs, 20.0)
                }
                noiseSamplesDbfs.isNotEmpty() -> percentile(noiseSamplesDbfs, 20.0)
                else -> -96.0
            }
            val recommendedGate = when {
                ambientRmsSamples.isNotEmpty() ->
                    (percentile(ambientRmsSamples, 90.0) * 2.8).coerceIn(0.008, 0.032)
                noiseSamplesDbfs.isNotEmpty() -> {
                    val estRms = Math.pow(10.0, noiseFloor / 20.0)
                    (estRms * 2.8).coerceIn(0.008, 0.032)
                }
                else -> ChordDetectorEngine.DEFAULT_RMS_GATE
            }
            val measuredRtMs = if (latencySamplesMs.isNotEmpty()) {
                val sorted = latencySamplesMs.sorted()
                val mid = sorted.size / 2
                if (sorted.size % 2 == 0) {
                    ((sorted[mid - 1] + sorted[mid]) / 2.0).roundToInt()
                } else {
                    sorted[mid]
                }
            } else {
                0
            }
            val aecP50 = if (aecSuppressionsDb.isNotEmpty()) percentile(aecSuppressionsDb, 50.0) else 0.0
            val aecP95 = if (aecSuppressionsDb.isNotEmpty()) percentile(aecSuppressionsDb, 95.0) else 0.0
            val perChord = LinkedHashMap<String, GuidedChordStat>()
            for ((chord, acc) in chordAccs) {
                val evalCount = (acc.frames - acc.echoRejected).coerceAtLeast(0)
                perChord[chord] = GuidedChordStat(
                    chord = chord,
                    frames = acc.frames,
                    hits = acc.hits,
                    meanConfidence = if (evalCount > 0) round3(acc.confSum / evalCount) else 0.0,
                    echoRejectedFrames = acc.echoRejected
                )
            }
            val guidedAcc = if (guidedEvaluated > 0) round3(guidedHits.toDouble() / guidedEvaluated) else 0.0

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
                val strongPeakOrRejection = aecP95 >= 4.0 || echoRejected > 0
                val hardwarePreCancelledWithGuitar = noiseFloor <= -78.0 &&
                    validGuitarSignalFrames >= 12 && guidedAcc >= 0.50
                if (!strongPeakOrRejection && !hardwarePreCancelledWithGuitar) {
                    reasons.add("AEC_SUPPRESSION_LOW_P50:${round1(aecP50)}dB")
                }
            }
            if (scenario != AcousticSignOffScenario.OBOE_30MIN_ZERO_XRUN_SOAK &&
                chordAccs.isNotEmpty() &&
                (validGuitarSignalFrames == 0 || (guidedEvaluated >= 24 && validGuitarSignalFrames < 12))
            ) {
                reasons.add("INSUFFICIENT_GUITAR_SIGNAL:${validGuitarSignalFrames}<12")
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
                failureReasons = reasons,
                measuredRoundTripLatencyMs = measuredRtMs,
                recommendedRmsGate = round4(recommendedGate),
                guidedEvaluatedFrames = guidedEvaluated,
                guidedHitFrames = guidedHits,
                guidedChordAccuracy = guidedAcc,
                perChordStats = perChord,
                calibrationSamples = calibrationSamples.toList(),
                validGuitarSignalFrames = validGuitarSignalFrames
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
        val perChordObj = JSONObject()
        for ((chord, st) in report.perChordStats) {
            perChordObj.put(
                chord,
                JSONObject().apply {
                    put("frames", st.frames)
                    put("hits", st.hits)
                    put("mean_confidence", st.meanConfidence)
                    put("echo_rejected_frames", st.echoRejectedFrames)
                }
            )
        }
        val samplesArr = JSONArray()
        for (s in report.calibrationSamples) {
            samplesArr.put(
                JSONObject().apply {
                    put("target", s.targetChord)
                    put("detected", s.detectedChord)
                    put("matched", s.matched)
                    put("conf", s.confidence)
                    put("rms", s.rms)
                    put("supp_db", s.aecSuppressionDb)
                }
            )
        }
        return JSONObject().apply {
            put("schema_version", 2)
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
            put("measured_round_trip_latency_ms", report.measuredRoundTripLatencyMs)
            put("recommended_rms_gate", report.recommendedRmsGate)
            put("sample_frame_count", report.sampleFrameCount)
            put("echo_rejected_frames", report.echoRejectedFrames)
            put("guided_evaluated_frames", report.guidedEvaluatedFrames)
            put("guided_hit_frames", report.guidedHitFrames)
            put("guided_chord_accuracy", report.guidedChordAccuracy)
            put("valid_guitar_signal_frames", report.validGuitarSignalFrames)
            put("per_chord_stats", perChordObj)
            put("calibration_samples", samplesArr)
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
    private fun round3(v: Double): Double = (v * 1000.0).roundToInt() / 1000.0
    private fun round4(v: Double): Double = (v * 10000.0).roundToInt() / 10000.0
}

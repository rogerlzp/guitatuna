package com.daishu.makamtuner.core

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import kotlin.math.roundToInt

data class WavAudioData(
    val sampleRate: Int,
    val monoSamples: FloatArray
)

data class MakamAnnotatedAudioEntry(
    val sampleId: String,
    val wavRelPath: String,
    val split: String,
    val performerId: String,
    val recordingSessionId: String,
    val instrumentId: String,
    val traditionId: String,
    val tuningPresetId: String,
    val scaleId: String,
    val degreeIndex: Int,
    val referenceMode: MakamIntonationMode,
    val targetHz: Double,
    val windowStartMs: Long = 0L,
    val windowEndMs: Long = Long.MAX_VALUE
)

data class MakamCohortKey(
    val instrumentId: String,
    val traditionId: String,
    val tuningPresetId: String,
    val referenceMode: MakamIntonationMode
)

/**
 * Pure-JVM offline WAV cohort evaluator and theory-audit exporter.
 * Enforces session-isolated (and optional performer-isolated) calibration vs. hold-out splits
 * and delegates metric calculation to [MakamPitchValidation].
 */
object MakamOfflineDatasetEvaluator {

    private val EXPECTED_HEADERS = listOf(
        "sample_id",
        "wav_rel_path",
        "split",
        "performer_id",
        "recording_session_id",
        "instrument_id",
        "tradition_id",
        "tuning_preset_id",
        "scale_id",
        "degree_index",
        "reference_mode",
        "target_hz",
        "window_start_ms",
        "window_end_ms"
    )

    fun parseWavPcm16(bytes: ByteArray): WavAudioData {
        require(bytes.size >= 44) { "WAV payload too small (${bytes.size} bytes)" }
        require(String(bytes, 0, 4, Charsets.US_ASCII) == "RIFF") { "Missing RIFF header" }
        require(String(bytes, 8, 4, Charsets.US_ASCII) == "WAVE") { "Missing WAVE header" }

        var offset = 12
        var channels = 0
        var sampleRate = 0
        var bitsPerSample = 0
        var audioFormat = 0
        var dataOffset = -1
        var dataSize = 0

        while (offset + 8 <= bytes.size) {
            val chunkId = String(bytes, offset, 4, Charsets.US_ASCII)
            val chunkSize = ByteBuffer.wrap(bytes, offset + 4, 4).order(ByteOrder.LITTLE_ENDIAN).int
            require(chunkSize >= 0 && offset + 8L + chunkSize <= bytes.size) {
                "Corrupt WAV chunk '$chunkId' size=$chunkSize"
            }
            val bodyStart = offset + 8
            when (chunkId) {
                "fmt " -> {
                    require(chunkSize >= 16) { "Invalid fmt chunk size: $chunkSize" }
                    val bb = ByteBuffer.wrap(bytes, bodyStart, chunkSize).order(ByteOrder.LITTLE_ENDIAN)
                    audioFormat = bb.short.toInt() and 0xFFFF
                    channels = bb.short.toInt() and 0xFFFF
                    sampleRate = bb.int
                    bb.int // byteRate
                    bb.short // blockAlign
                    bitsPerSample = bb.short.toInt() and 0xFFFF
                }
                "data" -> {
                    dataOffset = bodyStart
                    dataSize = chunkSize
                    break
                }
            }
            val padded = if (chunkSize % 2 == 1) chunkSize + 1 else chunkSize
            offset = bodyStart + padded
        }

        require(audioFormat == 1 && bitsPerSample == 16) {
            "Only uncompressed PCM16 WAV is supported (format=$audioFormat, bits=$bitsPerSample)"
        }
        require(channels in 1..2 && sampleRate in 8000..192000) {
            "Unsupported WAV geometry (channels=$channels, sampleRate=$sampleRate)"
        }
        require(dataOffset >= 0 && dataSize >= channels * 2) {
            "Missing or empty WAV data chunk"
        }

        val frameCount = dataSize / (channels * 2)
        val mono = FloatArray(frameCount)
        val bb = ByteBuffer.wrap(bytes, dataOffset, frameCount * channels * 2).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until frameCount) {
            if (channels == 1) {
                mono[i] = bb.short / 32768.0f
            } else {
                val l = bb.short / 32768.0f
                val r = bb.short / 32768.0f
                mono[i] = 0.5f * (l + r)
            }
        }
        return WavAudioData(sampleRate = sampleRate, monoSamples = mono)
    }

    fun parseManifestCsv(csvText: String): List<MakamAnnotatedAudioEntry> {
        val lines = csvText.replace("\r\n", "\n")
            .split("\n")
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
        require(lines.isNotEmpty()) { "Manifest CSV is empty" }

        val headers = lines.first().split(",").map { it.trim() }
        require(headers == EXPECTED_HEADERS) {
            "Manifest CSV header mismatch. Expected $EXPECTED_HEADERS, got $headers"
        }

        return lines.drop(1).mapIndexed { rowIdx, line ->
            val cols = line.split(",").map { it.trim() }
            require(cols.size == EXPECTED_HEADERS.size) {
                "Row ${rowIdx + 2} expected ${EXPECTED_HEADERS.size} columns, got ${cols.size}"
            }
            val split = cols[2].lowercase(Locale.US)
            require(split == "calibration" || split == "holdout") {
                "Row ${rowIdx + 2} split must be 'calibration' or 'holdout', got '$split'"
            }
            val deg = cols[9].toIntOrNull()
                ?: throw IllegalArgumentException("Row ${rowIdx + 2} invalid degree_index '${cols[9]}'")
            val refMode = MakamIntonationMode.valueOf(cols[10])
            val targetHz = cols[11].toDoubleOrNull()
                ?: throw IllegalArgumentException("Row ${rowIdx + 2} invalid target_hz '${cols[11]}'")
            val startMs = cols[12].ifEmpty { "0" }.toLongOrNull()
                ?: throw IllegalArgumentException("Row ${rowIdx + 2} invalid window_start_ms '${cols[12]}'")
            val endMs = if (cols[13].isEmpty()) Long.MAX_VALUE else {
                cols[13].toLongOrNull()
                    ?: throw IllegalArgumentException("Row ${rowIdx + 2} invalid window_end_ms '${cols[13]}'")
            }
            require(endMs > startMs) {
                "Row ${rowIdx + 2} window_end_ms ($endMs) must exceed window_start_ms ($startMs)"
            }
            MakamAnnotatedAudioEntry(
                sampleId = cols[0],
                wavRelPath = cols[1],
                split = split,
                performerId = cols[3],
                recordingSessionId = cols[4],
                instrumentId = cols[5],
                traditionId = cols[6],
                tuningPresetId = cols[7],
                scaleId = cols[8],
                degreeIndex = deg,
                referenceMode = refMode,
                targetHz = targetHz,
                windowStartMs = startMs,
                windowEndMs = endMs
            )
        }
    }

    fun validateHoldoutSplit(
        entries: List<MakamAnnotatedAudioEntry>,
        requirePerformerIsolation: Boolean = false
    ) {
        val calSessions = entries.filter { it.split == "calibration" }.map { it.recordingSessionId }.toSet()
        val holdoutSessions = entries.filter { it.split == "holdout" }.map { it.recordingSessionId }.toSet()
        val leakedSessions = calSessions.intersect(holdoutSessions)
        require(leakedSessions.isEmpty()) {
            "Recording session leakage between calibration and holdout splits: ${leakedSessions.sorted()}"
        }
        if (requirePerformerIsolation) {
            val calPerformers = entries.filter { it.split == "calibration" }.map { it.performerId }.toSet()
            val holdoutPerformers = entries.filter { it.split == "holdout" }.map { it.performerId }.toSet()
            val leakedPerformers = calPerformers.intersect(holdoutPerformers)
            require(leakedPerformers.isEmpty()) {
                "Performer leakage between calibration and holdout splits: ${leakedPerformers.sorted()}"
            }
        }
    }

    fun detectSteadyPitchFromWav(
        wav: WavAudioData,
        targetHz: Double,
        windowStartMs: Long = 0L,
        windowEndMs: Long = Long.MAX_VALUE
    ): Pair<Double, Double> {
        require(targetHz.isFinite() && targetHz > 0.0) { "targetHz must be positive" }
        val startSample = ((windowStartMs.coerceAtLeast(0L) * wav.sampleRate) / 1000L).toInt()
            .coerceIn(0, wav.monoSamples.size)
        val endSample = if (windowEndMs == Long.MAX_VALUE) {
            wav.monoSamples.size
        } else {
            ((windowEndMs * wav.sampleRate) / 1000L).toInt().coerceIn(startSample, wav.monoSamples.size)
        }

        val sliceLen = endSample - startSample
        require(sliceLen >= 2048) { "Audio window too short ($sliceLen samples) for 2048-sample analysis" }

        val hopSize = 512
        val engine = MicrotonalPitchEngine(sampleRate = wav.sampleRate, frameSize = 2048, hopSize = hopSize)
        val target = listOf(
            MicrotonalTarget(
                id = 1,
                label = "ref",
                subLabel = "",
                targetHz = targetHz,
                toleranceCents = 5.0
            )
        )

        val detectedHzList = ArrayList<Double>()
        val clarityList = ArrayList<Double>()
        val chunk = ShortArray(hopSize)
        var pos = startSample
        while (pos < endSample) {
            val count = minOf(hopSize, endSample - pos)
            for (i in 0 until count) {
                chunk[i] = (wav.monoSamples[pos + i].coerceIn(-1f, 1f) * 32767.0f).roundToInt().toShort()
            }
            val res = engine.pushPcm16(chunk, count, target, lockedTargetId = 1)
            if (res != null && !res.silent && res.detectedHz > 0.0) {
                detectedHzList.add(res.detectedHz)
                clarityList.add(res.clarity)
            }
            pos += count
        }

        if (detectedHzList.isEmpty()) return 0.0 to 0.0
        val sortedHz = detectedHzList.sorted()
        val sortedClarity = clarityList.sorted()
        return sortedHz[sortedHz.size / 2] to sortedClarity[sortedClarity.size / 2]
    }

    fun evaluateCohortFromBytes(
        entries: List<MakamAnnotatedAudioEntry>,
        wavLoader: (String) -> ByteArray,
        splitFilter: String = "holdout",
        minClarity: Double = 0.50,
        toleranceCents: Double = 5.0,
        requirePerformerIsolation: Boolean = false
    ): Map<MakamCohortKey, MakamPitchValidationReport> {
        validateHoldoutSplit(entries, requirePerformerIsolation)
        val targetSplit = entries.filter { it.split == splitFilter }
        require(targetSplit.isNotEmpty()) { "No entries found for split '$splitFilter'" }

        val grouped = targetSplit.groupBy {
            MakamCohortKey(it.instrumentId, it.traditionId, it.tuningPresetId, it.referenceMode)
        }.toSortedMap(
            compareBy<MakamCohortKey> { it.instrumentId }
                .thenBy { it.traditionId }
                .thenBy { it.tuningPresetId }
                .thenBy { it.referenceMode.name }
        )

        return grouped.mapValues { (_, cohortEntries) ->
            val validationSamples = cohortEntries.map { entry ->
                val wav = parseWavPcm16(wavLoader(entry.wavRelPath))
                val (detectedHz, clarity) = detectSteadyPitchFromWav(
                    wav = wav,
                    targetHz = entry.targetHz,
                    windowStartMs = entry.windowStartMs,
                    windowEndMs = entry.windowEndMs
                )
                MakamPitchValidationSample(
                    sampleId = entry.sampleId,
                    scaleId = entry.scaleId,
                    degreeIndex = entry.degreeIndex,
                    recordingSessionId = entry.recordingSessionId,
                    instrumentId = entry.instrumentId,
                    traditionId = entry.traditionId,
                    referenceMode = entry.referenceMode,
                    targetHz = entry.targetHz,
                    detectedHz = detectedHz,
                    clarity = clarity
                )
            }
            MakamPitchValidation.evaluate(
                samples = validationSamples,
                minClarity = minClarity,
                toleranceCents = toleranceCents
            )
        }
    }

    fun formatMarkdownReport(reports: Map<MakamCohortKey, MakamPitchValidationReport>): String {
        val sb = StringBuilder()
        sb.appendLine("# Makam Tuner Offline Cohort Pitch Evaluation")
        sb.appendLine()
        sb.appendLine("> Note: Automated acoustic/detector metrics only. Expert musician sign-off is tracked separately and must not be inferred from software metrics.")
        sb.appendLine()
        for ((cohort, report) in reports) {
            sb.appendLine("## Cohort: ${cohort.instrumentId} | ${cohort.traditionId} | ${cohort.tuningPresetId} | ${cohort.referenceMode}")
            sb.appendLine()
            sb.appendLine("- Valid samples: ${report.sampleCount} (rejected: ${report.rejectedSampleCount}, sessions: ${report.recordingSessionCount})")
            sb.appendLine(String.format(Locale.US, "- Mean bias: %+.2f cents | MAE: %.2f cents | Median AE: %.2f cents | P95 AE: %.2f cents",
                report.meanBiasCents, report.meanAbsoluteErrorCents, report.medianAbsoluteErrorCents, report.p95AbsoluteErrorCents))
            sb.appendLine(String.format(Locale.US, "- Within +/-%.1f cents: %.1f%%", report.toleranceCents, report.withinTolerancePercent))
            sb.appendLine()
            sb.appendLine("| Scale#Degree | Samples | Mean Bias (c) | MAE (c) | P95 AE (c) | Within Tol (%) |")
            sb.appendLine("|---|---:|---:|---:|---:|---:|")
            for ((degKey, bucket) in report.byScaleDegree) {
                sb.appendLine(String.format(
                    Locale.US,
                    "| %s | %d | %+.2f | %.2f | %.2f | %.1f%% |",
                    degKey, bucket.sampleCount, bucket.meanBiasCents, bucket.meanAbsoluteErrorCents,
                    bucket.p95AbsoluteErrorCents, bucket.withinTolerancePercent
                ))
            }
            sb.appendLine()
        }
        return sb.toString()
    }

    fun exportTheoryAuditCsv(): String {
        val sb = StringBuilder()
        sb.appendLine("scale_id,name_tr,name_en,degree_index,degree_name,commas_53tet,cents_53tet,quarter_tones_24tet,cents_24tet,expert_review_status,reviewer_name,review_notes")
        for (scale in MakamTheoryCatalog.MAKAM_SCALES) {
            for (deg in scale.degrees) {
                val commas53 = (deg.cents53Tet / HOLDRIAN_COMMA_CENTS).roundToInt()
                val qt24 = deg.cents24Tet / 50.0
                sb.appendLine(
                    listOf(
                        scale.id,
                        scale.nameTr,
                        scale.nameEn,
                        deg.index.toString(),
                        deg.nameTr,
                        commas53.toString(),
                        String.format(Locale.US, "%.4f", deg.cents53Tet),
                        String.format(Locale.US, "%.1f", qt24),
                        String.format(Locale.US, "%.1f", deg.cents24Tet),
                        "PENDING",
                        "",
                        ""
                    ).joinToString(",")
                )
            }
        }
        return sb.toString()
    }
}

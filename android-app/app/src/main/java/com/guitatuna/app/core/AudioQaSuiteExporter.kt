package com.guitatuna.app.core

import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.content.FileProvider
import com.guitatuna.app.BuildConfig
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

enum class QaClipKind { PLUCK, STRUM, DRUM }

data class QaAudioSuiteItem(
    val id: String,
    val category: String,
    val instrument: String,
    val timbreMode: Int,
    val kind: QaClipKind,
    val noteName: String = "",
    val midi: Int = 0,
    val freqHz: Float = 0f,
    val stringNum: Int = 0,
    val fret: Int = 0,
    val velocityLabel: String = "med",
    val gain: Float = 0.45f,
    val warmth: Float = 0.22f,
    val isBass: Boolean = false,
    val exactPitch: Boolean = false,
    val chord: String = "",
    val chordMidis: List<Int> = emptyList(),
    val upstroke: Boolean = false,
    val drumId: Int = 0,
    val durationSec: Float = 1.85f,
    val renderSec: Float = 2.0f
)

data class QaSuiteExportResult(
    val zipFile: File,
    val totalItems: Int,
    val backend: String,
    val renderMs: Long,
    val zipBytes: Long,
    val clippedItems: Int,
    val maxPeakDbfs: Double
)

/**
 * Deterministic 76-clip offline Audio QA Suite exporter.
 *
 * Uses an isolated C++ AudioEngineCore offline session (via NativeGuitarEngineBridge)
 * loaded with the exact bundled `samples/guitar_v1.gbank`, so exported 48 kHz PCM16 WAVs
 * reflect the exact on-device engine without speaker distortion or room noise.
 * Falls back to a pure-Kotlin harmonic synthesizer on JVM unit tests where JNI is absent.
 *
 * Zero network permissions; writes strictly under filesDir/recordings/audio_qa_suite/.
 */
object AudioQaSuiteExporter {

    const val SAMPLE_RATE = 48000
    const val TIMBRE_NYLON = 1
    const val TIMBRE_STEEL = 2
    const val TIMBRE_ELECTRIC_CLEAN = 3
    const val TIMBRE_ELECTRIC_DRIVE = 4
    private const val SUBDIR = "recordings/audio_qa_suite"
    private const val MAX_ZIPS_KEPT = 3
    private const val GBANK_ASSET_PATH = "samples/guitar_v1.gbank"

    private fun midiToHz(midi: Int): Float = (440.0 * 2.0.pow((midi - 69) / 12.0)).toFloat()

    /**
     * Exact deterministic 76-item catalog:
     * - 18 steel guitar open strings x 3 velocities (soft/med/loud)
     * - 10 steel guitar fret landmarks
     * - 22 other timbres/instruments (6 nylon, 4 elec clean, 4 elec drive, 4 bass, 4 ukulele)
     * - 13 standard chords (9 downstroke + 4 upstroke)
     * - 7 tuner exact-pitch reference tones
     * - 6 percussion/metronome cues
     */
    fun buildCatalog(): List<QaAudioSuiteItem> {
        val items = ArrayList<QaAudioSuiteItem>(76)

        // 1. Steel guitar open strings x 3 velocities (18)
        val openStrings = listOf(
            Triple("E2", 40, 6),
            Triple("A2", 45, 5),
            Triple("D3", 50, 4),
            Triple("G3", 55, 3),
            Triple("B3", 59, 2),
            Triple("E4", 64, 1)
        )
        val vels = listOf(
            "soft" to 0.22f,
            "med" to 0.45f,
            "loud" to 0.78f
        )
        for ((name, midi, strNum) in openStrings) {
            for ((velLabel, gain) in vels) {
                items += QaAudioSuiteItem(
                    id = "steel_${name}_${velLabel}",
                    category = "steel_open",
                    instrument = "steel_guitar",
                    timbreMode = TIMBRE_STEEL,
                    kind = QaClipKind.PLUCK,
                    noteName = name,
                    midi = midi,
                    freqHz = midiToHz(midi),
                    stringNum = strNum,
                    fret = 0,
                    velocityLabel = velLabel,
                    gain = gain,
                    warmth = if (strNum >= 4) 0.24f else 0.18f,
                    durationSec = 2.0f,
                    renderSec = 2.4f
                )
            }
        }

        // 2. Steel guitar fret landmarks (10)
        val steelLandmarks = listOf(
            Triple("Fs2", 42, 6 to 2),
            Triple("C3", 48, 5 to 3),
            Triple("E3", 52, 5 to 7),
            Triple("A3", 57, 3 to 2),
            Triple("C4", 60, 2 to 1),
            Triple("D4", 62, 3 to 7),
            Triple("G4", 67, 1 to 3),
            Triple("A4", 69, 1 to 5),
            Triple("C5", 72, 1 to 8),
            Triple("E5", 76, 1 to 12)
        )
        for ((name, midi, sf) in steelLandmarks) {
            items += QaAudioSuiteItem(
                id = "steel_${name}_med",
                category = "steel_frets",
                instrument = "steel_guitar",
                timbreMode = TIMBRE_STEEL,
                kind = QaClipKind.PLUCK,
                noteName = name,
                midi = midi,
                freqHz = midiToHz(midi),
                stringNum = sf.first,
                fret = sf.second,
                velocityLabel = "med",
                gain = 0.45f,
                warmth = if (sf.first >= 4) 0.22f else 0.17f,
                durationSec = 1.75f,
                renderSec = 2.0f
            )
        }

        // 3. Other timbres / instruments (22)
        for ((name, midi, strNum) in openStrings) {
            items += QaAudioSuiteItem(
                id = "nylon_${name}_med",
                category = "nylon_open",
                instrument = "nylon_guitar",
                timbreMode = TIMBRE_NYLON,
                kind = QaClipKind.PLUCK,
                noteName = name,
                midi = midi,
                freqHz = midiToHz(midi),
                stringNum = strNum,
                fret = 0,
                gain = 0.45f,
                warmth = 0.30f,
                durationSec = 1.9f,
                renderSec = 2.2f
            )
        }
        val elecCleanNotes = listOf(Triple("E2", 40, 6), Triple("D3", 50, 4), Triple("G3", 55, 3), Triple("E4", 64, 1))
        for ((name, midi, strNum) in elecCleanNotes) {
            items += QaAudioSuiteItem(
                id = "elec_clean_${name}_med",
                category = "electric_clean",
                instrument = "electric_clean",
                timbreMode = TIMBRE_ELECTRIC_CLEAN,
                kind = QaClipKind.PLUCK,
                noteName = name,
                midi = midi,
                freqHz = midiToHz(midi),
                stringNum = strNum,
                fret = 0,
                gain = 0.42f,
                warmth = 0.20f,
                durationSec = 1.9f,
                renderSec = 2.2f
            )
        }
        val elecDriveNotes = listOf(Triple("E2", 40, 6), Triple("A2", 45, 5), Triple("D3", 50, 4), Triple("G3", 55, 3))
        for ((name, midi, strNum) in elecDriveNotes) {
            items += QaAudioSuiteItem(
                id = "elec_drive_${name}_med",
                category = "electric_drive",
                instrument = "electric_drive",
                timbreMode = TIMBRE_ELECTRIC_DRIVE,
                kind = QaClipKind.PLUCK,
                noteName = name,
                midi = midi,
                freqHz = midiToHz(midi),
                stringNum = strNum,
                fret = 0,
                gain = 0.40f,
                warmth = 0.18f,
                durationSec = 1.9f,
                renderSec = 2.2f
            )
        }
        val bassNotes = listOf(Triple("E1", 28, 4), Triple("A1", 33, 3), Triple("D2", 38, 2), Triple("G2", 43, 1))
        for ((name, midi, strNum) in bassNotes) {
            items += QaAudioSuiteItem(
                id = "bass_${name}_med",
                category = "bass_open",
                instrument = "bass_4str",
                timbreMode = TIMBRE_STEEL,
                kind = QaClipKind.PLUCK,
                noteName = name,
                midi = midi,
                freqHz = midiToHz(midi),
                stringNum = strNum,
                fret = 0,
                gain = 0.48f,
                warmth = 0.34f,
                isBass = true,
                durationSec = 1.9f,
                renderSec = 2.2f
            )
        }
        val ukeNotes = listOf(Triple("G4", 67, 4), Triple("C4", 60, 3), Triple("E4", 64, 2), Triple("A4", 69, 1))
        for ((name, midi, strNum) in ukeNotes) {
            items += QaAudioSuiteItem(
                id = "uke_${name}_med",
                category = "ukulele_open",
                instrument = "ukulele",
                timbreMode = TIMBRE_NYLON,
                kind = QaClipKind.PLUCK,
                noteName = name,
                midi = midi,
                freqHz = midiToHz(midi),
                stringNum = strNum,
                fret = 0,
                gain = 0.42f,
                warmth = 0.24f,
                durationSec = 1.7f,
                renderSec = 2.0f
            )
        }

        // 4. Standard chords (9 downstroke + 4 upstroke = 13)
        val chordsDown = listOf(
            "C" to listOf(48, 52, 55, 60, 64),
            "G" to listOf(43, 47, 50, 55, 59, 67),
            "Am" to listOf(45, 52, 57, 60, 64),
            "F" to listOf(41, 48, 53, 57, 60, 65),
            "D" to listOf(50, 57, 62, 66),
            "Em" to listOf(40, 47, 52, 55, 59, 64),
            "Dm" to listOf(50, 57, 62, 65),
            "G7" to listOf(43, 47, 50, 55, 59, 65),
            "Fmaj7" to listOf(48, 53, 57, 60, 64)
        )
        for ((chordName, midis) in chordsDown) {
            items += QaAudioSuiteItem(
                id = "chord_${chordName}_down",
                category = "chords_down",
                instrument = "steel_guitar",
                timbreMode = TIMBRE_STEEL,
                kind = QaClipKind.STRUM,
                chord = chordName,
                chordMidis = midis,
                gain = 0.34f,
                upstroke = false,
                durationSec = 2.2f,
                renderSec = 2.6f
            )
        }
        val chordsUp = chordsDown.take(4) // C, G, Am, F
        for ((chordName, midis) in chordsUp) {
            items += QaAudioSuiteItem(
                id = "chord_${chordName}_up",
                category = "chords_up",
                instrument = "steel_guitar",
                timbreMode = TIMBRE_STEEL,
                kind = QaClipKind.STRUM,
                chord = chordName,
                chordMidis = midis,
                gain = 0.30f,
                upstroke = true,
                durationSec = 2.2f,
                renderSec = 2.6f
            )
        }

        // 5. Tuner exact-pitch reference tones (7)
        val refs = listOf(
            Triple("E2", 40, 82.41f),
            Triple("A2", 45, 110.00f),
            Triple("D3", 50, 146.83f),
            Triple("G3", 55, 196.00f),
            Triple("B3", 59, 246.94f),
            Triple("E4", 64, 329.63f),
            Triple("A4", 69, 440.00f)
        )
        for ((idx, triple) in refs.withIndex()) {
            val (name, midi, hz) = triple
            items += QaAudioSuiteItem(
                id = "ref_${name}_exact",
                category = "tuner_ref",
                instrument = "reference_tone",
                timbreMode = TIMBRE_STEEL,
                kind = QaClipKind.PLUCK,
                noteName = name,
                midi = midi,
                freqHz = hz,
                stringNum = if (idx < 6) 6 - idx else 0,
                gain = 0.45f,
                warmth = 0.20f,
                exactPitch = true,
                durationSec = 1.85f,
                renderSec = 2.0f
            )
        }

        // 6. Percussion / metronome cues (6)
        val drums = listOf(
            "kick" to 1,
            "snare" to 2,
            "hihat" to 3,
            "rim" to 4,
            "accent" to 5,
            "click" to 6
        )
        for ((label, drumId) in drums) {
            items += QaAudioSuiteItem(
                id = "drum_${label}",
                category = "percussion",
                instrument = "drums",
                timbreMode = TIMBRE_STEEL,
                kind = QaClipKind.DRUM,
                noteName = label,
                drumId = drumId,
                gain = 0.65f,
                durationSec = 0.8f,
                renderSec = 1.2f
            )
        }

        return items
    }

    fun exportSuiteZip(
        context: Context,
        speakerOptimization: Boolean = false,
        onProgress: (done: Int, total: Int, currentId: String) -> Unit = { _, _, _ -> }
    ): QaSuiteExportResult {
        val gbankBytes = try {
            context.assets.open(GBANK_ASSET_PATH).use { it.readBytes() }
        } catch (_: Throwable) {
            ByteArray(0)
        }
        val outDir = File(context.filesDir, SUBDIR).apply { mkdirs() }
        val deviceModel = (Build.MODEL ?: "android").replace(Regex("[^A-Za-z0-9_-]"), "_")
        val outZip = File(outDir, "daishu_audio_qa_suite_${deviceModel}_${System.currentTimeMillis()}.zip")
        val appVersion = try { BuildConfig.VERSION_NAME } catch (_: Throwable) { "unknown" }
        val result = exportSuiteToZipFile(
            outZip = outZip,
            gbankBytes = gbankBytes,
            deviceManufacturer = Build.MANUFACTURER ?: "unknown",
            deviceModel = Build.MODEL ?: "unknown",
            androidSdkInt = Build.VERSION.SDK_INT,
            appVersion = appVersion,
            speakerOptimization = speakerOptimization,
            onProgress = onProgress
        )
        pruneOldZips(outDir)
        return result
    }

    fun exportSuiteToZipFile(
        outZip: File,
        gbankBytes: ByteArray = ByteArray(0),
        deviceManufacturer: String = "jvm",
        deviceModel: String = "host",
        androidSdkInt: Int = 0,
        appVersion: String = "test",
        speakerOptimization: Boolean = false,
        useNativeIfAvailable: Boolean = true,
        onProgress: (done: Int, total: Int, currentId: String) -> Unit = { _, _, _ -> }
    ): QaSuiteExportResult {
        val t0 = System.nanoTime()
        val catalog = buildCatalog()
        val useNative = useNativeIfAvailable && NativeGuitarEngineBridge.isNativeLoaded
        var offlineHandle = 0L
        var backend = "kotlin_fallback"

        if (useNative) {
            offlineHandle = NativeGuitarEngineBridge.nativeOfflineCreate(SAMPLE_RATE)
            if (offlineHandle != 0L) {
                if (gbankBytes.isNotEmpty()) {
                    NativeGuitarEngineBridge.nativeOfflineLoadGbank(offlineHandle, gbankBytes)
                }
                backend = "native_cpp_oboe_core"
            }
        }

        val gbankSha256 = if (gbankBytes.isNotEmpty()) sha256Hex(gbankBytes) else ""
        val manifestItems = JSONArray()
        var clippedItems = 0
        var maxPeakDbfs = -120.0
        var currentTimbre = -1

        try {
            outZip.parentFile?.mkdirs()
            ZipOutputStream(FileOutputStream(outZip).buffered()).use { zos ->
                for ((idx, item) in catalog.withIndex()) {
                    val pcm = if (offlineHandle != 0L) {
                        if (currentTimbre != item.timbreMode) {
                            NativeGuitarEngineBridge.nativeOfflineConfigure(offlineHandle, item.timbreMode, speakerOptimization)
                            currentTimbre = item.timbreMode
                        }
                        when (item.kind) {
                            QaClipKind.PLUCK -> NativeGuitarEngineBridge.nativeOfflineRenderPluckPcm16(
                                offlineHandle,
                                item.freqHz,
                                item.durationSec,
                                item.gain,
                                item.warmth,
                                item.stringNum,
                                item.isBass,
                                item.exactPitch,
                                item.renderSec
                            )
                            QaClipKind.STRUM -> NativeGuitarEngineBridge.nativeOfflineRenderStrumPcm16(
                                offlineHandle,
                                item.chordMidis.toIntArray(),
                                item.gain,
                                item.upstroke,
                                item.renderSec
                            )
                            QaClipKind.DRUM -> NativeGuitarEngineBridge.nativeOfflineRenderDrumPcm16(
                                offlineHandle,
                                item.drumId,
                                item.gain,
                                item.renderSec
                            )
                        }
                    } else {
                        renderFallbackPcm16(item)
                    }

                    val stats = measurePcmStats(pcm)
                    if (stats.clipped > 0) clippedItems++
                    if (stats.peakDbfs > maxPeakDbfs) maxPeakDbfs = stats.peakDbfs

                    val relPath = "wavs/${item.id}.wav"
                    zos.putNextEntry(ZipEntry(relPath))
                    zos.write(encodeMonoWavPcm16(pcm, SAMPLE_RATE))
                    zos.closeEntry()

                    val obj = JSONObject().apply {
                        put("id", item.id)
                        put("category", item.category)
                        put("instrument", item.instrument)
                        put("timbre_mode", item.timbreMode)
                        put("kind", item.kind.name.lowercase())
                        put("note_name", item.noteName)
                        put("midi", item.midi)
                        put("freq_hz", item.freqHz.toDouble())
                        put("string_num", item.stringNum)
                        put("fret", item.fret)
                        put("velocity_label", item.velocityLabel)
                        put("gain", item.gain.toDouble())
                        put("chord", item.chord)
                        put("wav_path", relPath)
                        put("duration_sec", pcm.size.toDouble() / SAMPLE_RATE.toDouble())
                        put("peak_dbfs", round2(stats.peakDbfs))
                        put("rms_dbfs", round2(stats.rmsDbfs))
                        put("clipped_samples", stats.clipped)
                    }
                    manifestItems.put(obj)
                    onProgress(idx + 1, catalog.size, item.id)
                }

                val manifest = JSONObject().apply {
                    put("schema_version", 1)
                    put("app_version", appVersion)
                    put("device_manufacturer", deviceManufacturer)
                    put("device_model", deviceModel)
                    put("android_sdk", androidSdkInt)
                    put("sample_rate", SAMPLE_RATE)
                    put("gbank_sha256", gbankSha256)
                    put("backend", backend)
                    put("speaker_opt", speakerOptimization)
                    put("total_items", catalog.size)
                    put("clipped_items", clippedItems)
                    put("max_peak_dbfs", round2(maxPeakDbfs))
                    put("items", manifestItems)
                }
                zos.putNextEntry(ZipEntry("manifest.json"))
                zos.write(manifest.toString(2).toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
        } finally {
            if (offlineHandle != 0L) {
                NativeGuitarEngineBridge.nativeOfflineDestroy(offlineHandle)
            }
        }

        val elapsedMs = (System.nanoTime() - t0) / 1_000_000L
        return QaSuiteExportResult(
            zipFile = outZip,
            totalItems = catalog.size,
            backend = backend,
            renderMs = elapsedMs,
            zipBytes = outZip.length(),
            clippedItems = clippedItems,
            maxPeakDbfs = round2(maxPeakDbfs)
        )
    }

    fun shareZip(context: Context, zipFile: File) {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            zipFile
        )
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/zip"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "DaishuTuner Audio QA Suite (76 WAVs)")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Share Audio QA Suite ZIP"))
    }

    private fun pruneOldZips(dir: File) {
        val zips = dir.listFiles { f -> f.isFile && f.name.endsWith(".zip") }
            ?.sortedByDescending { it.lastModified() }
            ?: return
        zips.drop(MAX_ZIPS_KEPT).forEach { runCatching { it.delete() } }
    }

    private data class PcmStats(val peakDbfs: Double, val rmsDbfs: Double, val clipped: Int)

    private fun measurePcmStats(pcm: ShortArray): PcmStats {
        if (pcm.isEmpty()) return PcmStats(-120.0, -120.0, 0)
        var peak = 0
        var sumSq = 0.0
        var clipped = 0
        for (s in pcm) {
            val a = abs(s.toInt())
            if (a > peak) peak = a
            if (a >= 32760) clipped++
            val f = s / 32767.0
            sumSq += f * f
        }
        val peakNorm = max(1e-6, peak / 32767.0)
        val rmsNorm = max(1e-6, sqrt(sumSq / pcm.size))
        return PcmStats(20.0 * log10(peakNorm), 20.0 * log10(rmsNorm), clipped)
    }

    internal fun encodeMonoWavPcm16(pcm: ShortArray, sampleRate: Int): ByteArray {
        val dataBytes = pcm.size * 2
        val buf = ByteBuffer.allocate(44 + dataBytes).order(ByteOrder.LITTLE_ENDIAN)
        buf.put("RIFF".toByteArray(Charsets.US_ASCII))
        buf.putInt(36 + dataBytes)
        buf.put("WAVE".toByteArray(Charsets.US_ASCII))
        buf.put("fmt ".toByteArray(Charsets.US_ASCII))
        buf.putInt(16)
        buf.putShort(1) // PCM
        buf.putShort(1) // mono
        buf.putInt(sampleRate)
        buf.putInt(sampleRate * 2)
        buf.putShort(2) // block align
        buf.putShort(16) // bits per sample
        buf.put("data".toByteArray(Charsets.US_ASCII))
        buf.putInt(dataBytes)
        for (s in pcm) buf.putShort(s)
        return buf.array()
    }

    private fun renderFallbackPcm16(item: QaAudioSuiteItem): ShortArray {
        val frames = max(4800, (item.renderSec * SAMPLE_RATE).roundToInt())
        val out = ShortArray(frames)
        val freqs = when (item.kind) {
            QaClipKind.PLUCK -> listOf(max(40f, item.freqHz) to 0.0)
            QaClipKind.STRUM -> {
                val ordered = if (item.upstroke) item.chordMidis.reversed() else item.chordMidis
                ordered.mapIndexed { idx, m -> midiToHz(m) to (idx * 0.015) }
            }
            QaClipKind.DRUM -> listOf((if (item.drumId == 1) 75f else 180f) to 0.0)
        }
        val decayTau = if (item.kind == QaClipKind.DRUM) 0.14 else 0.72
        val gainNorm = item.gain / max(1, freqs.size).toDouble().pow(0.55)
        for (i in 0 until frames) {
            val t = i.toDouble() / SAMPLE_RATE
            var acc = 0.0
            for ((f, delay) in freqs) {
                if (t < delay) continue
                val dt = t - delay
                val env = (1.0 - exp(-dt / 0.004)) * exp(-dt / decayTau)
                val w = 2.0 * PI * f * dt
                val body = sin(w) + 0.35 * sin(2.0 * w) + 0.16 * sin(3.0 * w)
                acc += body * env
            }
            val sample = (acc * gainNorm * 0.55).coerceIn(-0.98, 0.98)
            out[i] = (sample * 32767.0).roundToInt().toShort()
        }
        return out
    }

    private fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        val sb = StringBuilder(digest.size * 2)
        for (b in digest) sb.append(String.format("%02x", b))
        return sb.toString()
    }

    private fun round2(v: Double): Double = (v * 100.0).roundToInt() / 100.0
}

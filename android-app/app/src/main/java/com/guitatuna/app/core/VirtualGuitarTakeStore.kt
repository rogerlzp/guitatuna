package com.guitatuna.app.core

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.core.content.FileProvider
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.tanh

/**
 * 拟真吉他高保真事件级录音条目与 WAV 离线渲染导出库
 */
data class RecordedPluckEvent(
    val offsetMs: Long,
    val stringNum: Int,
    val fret: Int,
    val midi: Int,
    val gain: Double,
    val warmth: Double,
    val isBass: Boolean,
    val chordSymbol: String? = null
)

data class VirtualGuitarTake(
    val id: String,
    val name: String,
    val createdAtMs: Long,
    val instrumentId: String,
    val tuningId: String,
    val capo: Int,
    val timbreMode: Int,
    val durationMs: Long,
    val events: List<RecordedPluckEvent>
)

object VirtualGuitarTakeStore {

    private const val STORE_FILENAME = "virtual_guitar_takes.json"
    private const val MAX_TAKES = 30
    private const val MAX_RENDER_DURATION_MS = 90_000L

    fun serializeTakesToJson(takes: List<VirtualGuitarTake>): String {
        val arr = JSONArray()
        for (take in takes.take(MAX_TAKES)) {
            val obj = JSONObject().apply {
                put("id", take.id)
                put("name", take.name)
                put("created_at_ms", take.createdAtMs)
                put("instrument_id", take.instrumentId)
                put("tuning_id", take.tuningId)
                put("capo", take.capo)
                put("timbre_mode", take.timbreMode)
                put("duration_ms", take.durationMs)
                val evArr = JSONArray()
                for (ev in take.events) {
                    evArr.put(
                        JSONObject().apply {
                            put("offset_ms", ev.offsetMs)
                            put("string_num", ev.stringNum)
                            put("fret", ev.fret)
                            put("midi", ev.midi)
                            put("gain", ev.gain)
                            put("warmth", ev.warmth)
                            put("is_bass", ev.isBass)
                            if (!ev.chordSymbol.isNullOrBlank()) {
                                put("chord_symbol", ev.chordSymbol)
                            }
                        }
                    )
                }
                put("events", evArr)
            }
            arr.put(obj)
        }
        return arr.toString()
    }

    fun parseTakesFromJson(rawJson: String): List<VirtualGuitarTake> {
        if (rawJson.isBlank()) return emptyList()
        return try {
            val arr = JSONArray(rawJson)
            val out = ArrayList<VirtualGuitarTake>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val evArr = obj.optJSONArray("events") ?: JSONArray()
                val events = ArrayList<RecordedPluckEvent>(evArr.length())
                for (j in 0 until evArr.length()) {
                    val e = evArr.optJSONObject(j) ?: continue
                    events.add(
                        RecordedPluckEvent(
                            offsetMs = e.optLong("offset_ms", 0L).coerceAtLeast(0L),
                            stringNum = e.optInt("string_num", 1).coerceIn(1, 6),
                            fret = e.optInt("fret", 0).coerceIn(0, 24),
                            midi = e.optInt("midi", 40).coerceIn(24, 96),
                            gain = e.optDouble("gain", 0.42).coerceIn(0.05, 0.95),
                            warmth = e.optDouble("warmth", 0.22).coerceIn(0.08, 0.55),
                            isBass = e.optBoolean("is_bass", false),
                            chordSymbol = e.optString("chord_symbol", "").takeIf { it.isNotBlank() }
                        )
                    )
                }
                out.add(
                    VirtualGuitarTake(
                        id = obj.optString("id", "take_$i"),
                        name = obj.optString("name", "吉他录音 #${i + 1}"),
                        createdAtMs = obj.optLong("created_at_ms", 0L),
                        instrumentId = obj.optString("instrument_id", InstrumentPreset.STEEL_GUITAR.id),
                        tuningId = obj.optString("tuning_id", "guitar_standard"),
                        capo = obj.optInt("capo", 0).coerceIn(0, 12),
                        timbreMode = obj.optInt("timbre_mode", 2),
                        durationMs = obj.optLong("duration_ms", 0L).coerceAtLeast(0L),
                        events = events
                    )
                )
            }
            out
        } catch (_: Throwable) {
            emptyList()
        }
    }

    fun loadTakes(context: Context): List<VirtualGuitarTake> {
        val f = File(context.filesDir, STORE_FILENAME)
        if (!f.exists()) return emptyList()
        return parseTakesFromJson(f.readText(Charsets.UTF_8))
    }

    fun saveTake(context: Context, take: VirtualGuitarTake): List<VirtualGuitarTake> {
        val current = loadTakes(context).filterNot { it.id == take.id }
        val updated = (listOf(take) + current).take(MAX_TAKES)
        writeTakesAtomically(context, updated)
        return updated
    }

    fun deleteTake(context: Context, takeId: String): List<VirtualGuitarTake> {
        val updated = loadTakes(context).filterNot { it.id == takeId }
        writeTakesAtomically(context, updated)
        return updated
    }

    private fun writeTakesAtomically(context: Context, takes: List<VirtualGuitarTake>) {
        val target = File(context.filesDir, STORE_FILENAME)
        val tmp = File(context.filesDir, "$STORE_FILENAME.tmp")
        tmp.writeText(serializeTakesToJson(takes), Charsets.UTF_8)
        if (!tmp.renameTo(target)) {
            target.writeText(serializeTakesToJson(takes), Charsets.UTF_8)
            tmp.delete()
        }
    }

    /**
     * 将虚拟吉他事件流离线混音渲染为无噪声 PCM16 波形（用于本地 WAV 导出与回归验证）
     */
    fun renderTakeToPcm16(take: VirtualGuitarTake, sampleRate: Int = 22050): ShortArray {
        val clampedDurationMs = max(take.durationMs, take.events.maxOfOrNull { it.offsetMs + 1600L } ?: 1200L)
            .coerceIn(500L, MAX_RENDER_DURATION_MS)
        val totalSamples = ((clampedDurationMs / 1000.0) * sampleRate).toInt().coerceAtLeast(sampleRate / 2)
        val mix = FloatArray(totalSamples)

        // Track active note end/choke per string channel
        val sorted = take.events.sortedBy { it.offsetMs }
        for (ev in sorted) {
            val startIdx = ((ev.offsetMs.coerceAtLeast(0L) / 1000.0) * sampleRate).toInt()
            if (startIdx >= totalSamples) continue
            val hz = VirtualGuitarEngine.midiToHz(ev.midi)
            val noteBuf = AcousticGuitarSynthesizer.synthesizeString(
                freqHz = hz,
                durationSec = 1.65,
                gain = ev.gain.coerceIn(0.08, 0.90),
                toneWarmth = ev.warmth.coerceIn(0.08, 0.48),
                isBass = ev.isBass,
                exactPitch = false,
                sampleRate = sampleRate
            )
            val copyLen = min(noteBuf.size, totalSamples - startIdx)
            for (i in 0 until copyLen) {
                mix[startIdx + i] += noteBuf[i]
            }
        }

        var peak = 0f
        for (v in mix) {
            val av = abs(v)
            if (av > peak) peak = av
        }
        val normScale = if (peak > 0.92f) 0.92f / peak else 1.0f

        return ShortArray(totalSamples) { i ->
            val shaped = tanh((mix[i] * normScale).toDouble()).toFloat()
            (shaped * 32767f).roundToInt().coerceIn(-32767, 32767).toShort()
        }
    }

    fun encodePcm16ToWavBytes(pcm: ShortArray, sampleRate: Int = 22050): ByteArray {
        val dataSize = pcm.size * 2
        val totalSize = 36 + dataSize
        val baos = ByteArrayOutputStream(44 + dataSize)

        fun writeAscii(s: String) {
            for (ch in s) baos.write(ch.code)
        }
        fun writeLeInt(v: Int) {
            baos.write(v and 0xFF)
            baos.write((v shr 8) and 0xFF)
            baos.write((v shr 16) and 0xFF)
            baos.write((v shr 24) and 0xFF)
        }
        fun writeLeShort(v: Int) {
            baos.write(v and 0xFF)
            baos.write((v shr 8) and 0xFF)
        }

        writeAscii("RIFF")
        writeLeInt(totalSize)
        writeAscii("WAVE")
        writeAscii("fmt ")
        writeLeInt(16) // PCM chunk size
        writeLeShort(1) // PCM format
        writeLeShort(1) // mono
        writeLeInt(sampleRate)
        writeLeInt(sampleRate * 2) // byte rate
        writeLeShort(2) // block align
        writeLeShort(16) // bits per sample
        writeAscii("data")
        writeLeInt(dataSize)
        for (s in pcm) {
            val iv = s.toInt()
            baos.write(iv and 0xFF)
            baos.write((iv shr 8) and 0xFF)
        }
        return baos.toByteArray()
    }

    fun exportTakeToWavFile(context: Context, take: VirtualGuitarTake, sampleRate: Int = 22050): File {
        val dir = File(context.filesDir, "recordings").apply { mkdirs() }
        val safeId = take.id.replace(Regex("[^a-zA-Z0-9_-]"), "_")
        val outFile = File(dir, "$safeId.wav")
        val pcm = renderTakeToPcm16(take, sampleRate)
        outFile.writeBytes(encodePcm16ToWavBytes(pcm, sampleRate))
        return outFile
    }

    fun shareTakeWav(context: Context, take: VirtualGuitarTake, sampleRate: Int = 22050) {
        try {
            val wavFile = exportTakeToWavFile(context, take, sampleRate)
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", wavFile)
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "audio/wav"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, "袋鼠调音录音：${take.name}")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(sendIntent, "分享吉他录音 (.wav)")
            chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(chooser)
        } catch (t: Throwable) {
            Toast.makeText(context, "分享失败: ${t.message ?: "请先保存录音"}", Toast.LENGTH_SHORT).show()
        }
    }
}

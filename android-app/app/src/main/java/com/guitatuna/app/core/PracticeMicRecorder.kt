package com.guitatuna.app.core

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import androidx.core.content.FileProvider
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.util.UUID
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

data class RecordedJudgeMarker(
    val offsetMs: Long,
    val bar: Int,
    val targetChord: String,
    val detectedChord: String,
    val matched: Boolean,
    val confidence: Double,
    val timingTag: String
)

data class PracticeTakeSummary(
    val takeId: String,
    val songId: String,
    val songTitle: String,
    val createdAtMs: Long,
    val durationMs: Long,
    val sampleRate: Int,
    val wavPath: String,
    val hitCount: Int,
    val totalMarkers: Int,
    val markers: List<RecordedJudgeMarker>
)

/**
 * 实琴麦克风练习录音：22050 Hz 单声道 PCM16 RIFF WAV + 判分时间轴元数据。
 */
class PracticeMicRecorder(private val recordingsDir: File) {

    constructor(context: Context) : this(File(context.filesDir, "recordings/practice_mic"))

    init {
        recordingsDir.mkdirs()
    }

    companion object {
        const val SAMPLE_RATE = 22050
        private const val MAX_RETAINED_TAKES = 20
        private const val QUEUE_CAPACITY = 256
        private const val WRITER_THREAD_NAME = "daishu-wav-writer"

        fun writeWavHeader(dataSize: Int, sampleRate: Int = SAMPLE_RATE): ByteArray {
            val chunkSize = 36 + dataSize
            val header = ByteArray(44)
            fun putAscii(off: Int, s: String) {
                for (i in s.indices) header[off + i] = s[i].code.toByte()
            }
            fun putLeInt(off: Int, v: Int) {
                header[off] = (v and 0xFF).toByte()
                header[off + 1] = ((v shr 8) and 0xFF).toByte()
                header[off + 2] = ((v shr 16) and 0xFF).toByte()
                header[off + 3] = ((v shr 24) and 0xFF).toByte()
            }
            fun putLeShort(off: Int, v: Int) {
                header[off] = (v and 0xFF).toByte()
                header[off + 1] = ((v shr 8) and 0xFF).toByte()
            }
            putAscii(0, "RIFF")
            putLeInt(4, chunkSize)
            putAscii(8, "WAVE")
            putAscii(12, "fmt ")
            putLeInt(16, 16)
            putLeShort(20, 1)
            putLeShort(22, 1)
            putLeInt(24, sampleRate)
            putLeInt(28, sampleRate * 2)
            putLeShort(32, 2)
            putLeShort(34, 16)
            putAscii(36, "data")
            putLeInt(40, dataSize)
            return header
        }

        fun patchWavHeader(wavFile: File, dataSize: Int, sampleRate: Int = SAMPLE_RATE) {
            val header = writeWavHeader(dataSize, sampleRate)
            RandomAccessFile(wavFile, "rw").use { raf ->
                raf.seek(0)
                raf.write(header)
            }
        }

        fun activeMarkerAt(markers: List<RecordedJudgeMarker>, positionMs: Long): RecordedJudgeMarker? {
            if (markers.isEmpty()) return null
            return markers
                .asSequence()
                .filter {
                    val activationMs = if (it.offsetMs >= 600L) it.offsetMs - 600L else it.offsetMs
                    activationMs <= positionMs
                }
                .maxByOrNull { it.offsetMs }
        }

        fun serializeTakeSummary(take: PracticeTakeSummary): String {
            val markersArr = JSONArray()
            for (m in take.markers) {
                markersArr.put(
                    JSONObject().apply {
                        put("offset_ms", m.offsetMs)
                        put("bar", m.bar)
                        put("target_chord", m.targetChord)
                        put("detected_chord", m.detectedChord)
                        put("matched", m.matched)
                        put("confidence", m.confidence)
                        put("timing_tag", m.timingTag)
                    }
                )
            }
            return JSONObject().apply {
                put("take_id", take.takeId)
                put("song_id", take.songId)
                put("song_title", take.songTitle)
                put("created_at_ms", take.createdAtMs)
                put("duration_ms", take.durationMs)
                put("sample_rate", take.sampleRate)
                put("wav_path", take.wavPath)
                put("hit_count", take.hitCount)
                put("total_markers", take.totalMarkers)
                put("markers", markersArr)
            }.toString()
        }

        fun parseTakeSummary(json: String): PracticeTakeSummary? {
            if (json.isBlank()) return null
            return try {
                val obj = JSONObject(json)
                val markersArr = obj.optJSONArray("markers") ?: JSONArray()
                val markers = ArrayList<RecordedJudgeMarker>(markersArr.length())
                for (i in 0 until markersArr.length()) {
                    val m = markersArr.optJSONObject(i) ?: continue
                    markers.add(
                        RecordedJudgeMarker(
                            offsetMs = m.optLong("offset_ms", 0L).coerceAtLeast(0L),
                            bar = m.optInt("bar", 0),
                            targetChord = m.optString("target_chord", ""),
                            detectedChord = m.optString("detected_chord", ""),
                            matched = m.optBoolean("matched", false),
                            confidence = m.optDouble("confidence", 0.0).coerceIn(0.0, 1.0),
                            timingTag = m.optString("timing_tag", "")
                        )
                    )
                }
                PracticeTakeSummary(
                    takeId = obj.optString("take_id", ""),
                    songId = obj.optString("song_id", ""),
                    songTitle = obj.optString("song_title", ""),
                    createdAtMs = obj.optLong("created_at_ms", 0L),
                    durationMs = obj.optLong("duration_ms", 0L).coerceAtLeast(0L),
                    sampleRate = obj.optInt("sample_rate", SAMPLE_RATE),
                    wavPath = obj.optString("wav_path", ""),
                    hitCount = obj.optInt("hit_count", 0),
                    totalMarkers = obj.optInt("total_markers", markers.size),
                    markers = markers
                )
            } catch (_: Throwable) {
                null
            }
        }

        fun loadTakes(baseDir: File): List<PracticeTakeSummary> {
            if (!baseDir.isDirectory) return emptyList()
            return baseDir.listFiles { f -> f.isFile && f.name.endsWith(".json") }
                ?.mapNotNull { parseTakeSummary(it.readText(Charsets.UTF_8)) }
                ?.sortedByDescending { it.createdAtMs }
                ?: emptyList()
        }

        fun deleteTake(baseDir: File, takeId: String) {
            val safeId = takeId.replace(Regex("[^a-zA-Z0-9_-]"), "_")
            File(baseDir, "$safeId.wav").delete()
            File(baseDir, "$safeId.json").delete()
        }

        private fun trimOldTakes(baseDir: File) {
            val takes = loadTakes(baseDir)
            if (takes.size <= MAX_RETAINED_TAKES) return
            for (old in takes.drop(MAX_RETAINED_TAKES)) {
                deleteTake(baseDir, old.takeId)
            }
        }

        fun shareTakeWav(context: Context, take: PracticeTakeSummary) {
            val wavFile = File(take.wavPath)
            if (!wavFile.isFile) return
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", wavFile)
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "audio/wav"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, "DaishuTuner practice: ${take.songTitle}")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(sendIntent, "Share practice recording (.wav)")
            chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(chooser)
        }
    }

    private val recording = AtomicBoolean(false)
    private val stopRequested = AtomicBoolean(false)
    private val recordedSamples = AtomicLong(0L)
    private val finalizedSummary = AtomicReference<PracticeTakeSummary?>(null)

    @Volatile
    private var sessionId: String? = null
    private var sessionSongId: String = ""
    private var sessionSongTitle: String = ""
    private var sessionCreatedAtMs: Long = 0L
    private var wavFile: File? = null
    private var outputStream: BufferedOutputStream? = null

    private val frameQueue = LinkedBlockingQueue<ShortArray>(QUEUE_CAPACITY)
    private val markers = mutableListOf<RecordedJudgeMarker>()
    private val markersLock = Any()

    @Volatile
    private var writerThread: Thread? = null

    fun startSession(songId: String, songTitle: String): Boolean {
        if (recording.get()) return false
        synchronized(this) {
            if (recording.get()) return false
            finalizedSummary.set(null)
            val takeId = "pm_${UUID.randomUUID()}"
            sessionId = takeId
            sessionSongId = songId
            sessionSongTitle = songTitle
            sessionCreatedAtMs = System.currentTimeMillis()
            recordedSamples.set(0L)
            stopRequested.set(false)
            synchronized(markersLock) { markers.clear() }

            val safeId = takeId.replace(Regex("[^a-zA-Z0-9_-]"), "_")
            val out = File(recordingsDir, "$safeId.wav")
            wavFile = out
            outputStream = BufferedOutputStream(FileOutputStream(out)).also { bos ->
                bos.write(writeWavHeader(0, SAMPLE_RATE))
            }

            recording.set(true)
            writerThread = Thread(::writerLoop, WRITER_THREAD_NAME).also { it.start() }
            return true
        }
    }

    fun currentOffsetMs(): Long =
        (recordedSamples.get() * 1000L) / SAMPLE_RATE

    fun onPcmFrame(pcm16: ShortArray, length: Int) {
        if (!recording.get() || length <= 0) return
        val copy = pcm16.copyOf(length)
        frameQueue.offer(copy)
        recordedSamples.addAndGet(length.toLong())
    }

    fun recordMarker(
        bar: Int,
        targetChord: String,
        detectedChord: String,
        matched: Boolean,
        confidence: Double,
        timingTag: String
    ) {
        if (!recording.get()) return
        val offset = currentOffsetMs()
        val marker = RecordedJudgeMarker(
            offsetMs = offset,
            bar = bar,
            targetChord = targetChord,
            detectedChord = detectedChord,
            matched = matched,
            confidence = confidence.coerceIn(0.0, 1.0),
            timingTag = timingTag
        )
        synchronized(markersLock) { markers.add(marker) }
    }

    fun stopAndFinalize(): PracticeTakeSummary? {
        finalizedSummary.get()?.let { return it }
        synchronized(this) {
            finalizedSummary.get()?.let { return it }

            if (!recording.get() && sessionId == null) return null

            recording.set(false)
            stopRequested.set(true)
            writerThread?.join(5000L)
            writerThread = null

            val takeId = sessionId ?: return null
            val outFile = wavFile
            val bos = outputStream
            try {
                bos?.flush()
                bos?.close()
            } catch (_: Throwable) {
            }
            outputStream = null

            frameQueue.clear()

            val dataSize = if (outFile != null && outFile.exists()) {
                val totalBytes = outFile.length()
                val pcmBytes = (totalBytes - 44L).coerceAtLeast(0L).toInt()
                patchWavHeader(outFile, pcmBytes, SAMPLE_RATE)
                pcmBytes
            } else {
                0
            }

            val sampleCount = dataSize / 2
            val durationMs = (sampleCount * 1000L) / SAMPLE_RATE
            val markerSnapshot = synchronized(markersLock) { markers.toList() }
            val hits = markerSnapshot.count { it.matched }
            val safeId = takeId.replace(Regex("[^a-zA-Z0-9_-]"), "_")
            val wavPath = outFile?.absolutePath ?: File(recordingsDir, "$safeId.wav").absolutePath

            val summary = PracticeTakeSummary(
                takeId = takeId,
                songId = sessionSongId,
                songTitle = sessionSongTitle,
                createdAtMs = sessionCreatedAtMs,
                durationMs = durationMs,
                sampleRate = SAMPLE_RATE,
                wavPath = wavPath,
                hitCount = hits,
                totalMarkers = markerSnapshot.size,
                markers = markerSnapshot
            )

            val jsonFile = File(recordingsDir, "$safeId.json")
            jsonFile.writeText(serializeTakeSummary(summary), Charsets.UTF_8)
            trimOldTakes(recordingsDir)
            finalizedSummary.set(summary)
            sessionId = null
            return summary
        }
    }

    private fun writerLoop() {
        val bos = outputStream ?: return
        try {
            while (!stopRequested.get() || frameQueue.isNotEmpty()) {
                val frame = frameQueue.poll(50, TimeUnit.MILLISECONDS) ?: continue
                for (i in frame.indices) {
                    val v = frame[i].toInt()
                    bos.write(v and 0xFF)
                    bos.write((v shr 8) and 0xFF)
                }
            }
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        } catch (_: Throwable) {
        }
    }
}

/**
 * 练习录音 WAV 流式回放，playbackHeadPosition 换算毫秒偏移供 UI 对齐判分标记。
 */
class PracticeTakePlayer(private val take: PracticeTakeSummary) {
    private var audioTrack: AudioTrack? = null
    private val playing = AtomicBoolean(false)
    private var pcmData: ShortArray? = null

    val sampleRate: Int get() = take.sampleRate

    fun prepare(): Boolean {
        val file = File(take.wavPath)
        if (!file.isFile) return false
        val bytes = file.readBytes()
        if (bytes.size <= 44) return false
        val sampleCount = (bytes.size - 44) / 2
        val pcm = ShortArray(sampleCount)
        var bi = 44
        for (i in 0 until sampleCount) {
            val lo = bytes[bi].toInt() and 0xFF
            val hi = bytes[bi + 1].toInt()
            pcm[i] = ((hi shl 8) or lo).toShort()
            bi += 2
        }
        pcmData = pcm

        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(sampleRate / 5)
        audioTrack = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .build()
            )
            .setBufferSizeInBytes(minBuf)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
        return true
    }

    fun play() {
        val track = audioTrack ?: return
        val pcm = pcmData ?: return
        if (playing.getAndSet(true)) return
        track.play()
        Thread({
            try {
                var offset = 0
                val chunk = 2048
                while (offset < pcm.size && playing.get()) {
                    val wrote = track.write(pcm, offset, minOf(chunk, pcm.size - offset))
                    if (wrote <= 0) break
                    offset += wrote
                }
            } finally {
                playing.set(false)
            }
        }, "daishu-take-player").start()
    }

    fun stop() {
        playing.set(false)
        audioTrack?.pause()
        audioTrack?.flush()
    }

    fun release() {
        stop()
        audioTrack?.release()
        audioTrack = null
        pcmData = null
    }

    fun playbackPositionMs(): Long {
        val track = audioTrack ?: return 0L
        val frames = track.playbackHeadPosition.toLong().coerceAtLeast(0L)
        return (frames * 1000L) / sampleRate
    }

    fun isPlaying(): Boolean = playing.get()
}
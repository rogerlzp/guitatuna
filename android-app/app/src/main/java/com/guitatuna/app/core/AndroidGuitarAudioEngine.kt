package com.guitatuna.app.core

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.os.Handler
import android.os.Looper
import com.guitatuna.app.data.SongItem
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh
import kotlin.random.Random

/**
 * v3.3 Studio 级 48kHz 原生立体声混音引擎：
 * - 委托 [AcousticGuitarSynthesizer] 执行 Thiran 分数延迟双极化合成及多采样加载；
 * - 内置采样级精准节拍器 ([SampleAccurateMetronomeClock])，彻底脱离 UI 协程定时；
 * - 混音空闲超过 400ms 自动 pause AudioTrack 并挂起线程，消除空闲电量与音频会话占用。
 */
class AndroidGuitarAudioEngine : GuitarAudioEngine {

    override val engineName: String = "LegacyKotlinAudioTrack"

    /**
     * 纯双精度采样计数节拍器时钟（按 48000 Hz 样本数精确累进，60 秒零累积漂移）
     */
    class SampleAccurateMetronomeClock(private val sampleRate: Int = 48000) {
        @Volatile
        var running: Boolean = false
            private set

        @Volatile
        private var bpm: Int = 90

        @Volatile
        private var beatsPerBar: Int = 4

        private var currentBeat: Int = 0
        private var samplesUntilNextBeat: Double = 0.0

        @Synchronized
        fun start(bpm: Int, beatsPerBar: Int) {
            this.bpm = bpm.coerceIn(40, 220)
            this.beatsPerBar = beatsPerBar.coerceAtLeast(1)
            this.currentBeat = 0
            this.samplesUntilNextBeat = 0.0
            this.running = true
        }

        @Synchronized
        fun update(bpm: Int, beatsPerBar: Int) {
            this.bpm = bpm.coerceIn(40, 220)
            this.beatsPerBar = beatsPerBar.coerceAtLeast(1)
        }

        @Synchronized
        fun stop() {
            this.running = false
            this.currentBeat = 0
            this.samplesUntilNextBeat = 0.0
        }

        @Synchronized
        fun advanceSample(): Int {
            if (!running) return 0
            if (samplesUntilNextBeat <= 0.0) {
                currentBeat = (currentBeat % beatsPerBar) + 1
                samplesUntilNextBeat += (sampleRate.toDouble() * 60.0) / bpm
                samplesUntilNextBeat -= 1.0
                return currentBeat
            }
            samplesUntilNextBeat -= 1.0
            return 0
        }
    }

    private class StereoVoice(
        val pcmMono: FloatArray,
        val pan: Float,
        val stringChannel: Int, // 0=不互斥(鼓/节拍/提示音), 1..6=吉他1~6弦, 7=贝斯弦, 8..11=主音轮循轨
        var cursor: Int = 0,
        var isChoking: Boolean = false,
        var chokeGain: Float = 1.0f,
        var startOffset: Int = 0
    ) {
        val gainL: Float
        val gainR: Float

        init {
            val clampedPan = pan.coerceIn(-1.0f, 1.0f)
            val angle = (PI * 0.25 * (1.0 + clampedPan)).toFloat()
            gainL = cos(angle.toDouble()).toFloat()
            gainR = sin(angle.toDouble()).toFloat()
        }
    }

    private val voiceQueue = ConcurrentLinkedQueue<StereoVoice>()
    private val sampleRate = AcousticGuitarSynthesizer.DEFAULT_SAMPLE_RATE
    private val mixerWakeLock = Object()
    private val mainHandler: Handler? = try {
        Handler(Looper.getMainLooper())
    } catch (_: Throwable) {
        null
    }
    private val metronomeClock = SampleAccurateMetronomeClock(sampleRate)
    private val songSequencer = SongBackingSequencer()
    private val masteringProcessor = MobileMasteringProcessor(sampleRate)

    @Volatile
    private var guitarTimbreMode: Int = 0

    @Volatile
    private var masterTrimDb: Float = 0f

    @Volatile
    private var masterTrimGain: Float = 1f

    private val accentClickPcm = AcousticGuitarSynthesizer.synthesizeMetronomeClick(true, sampleRate)
    private val normalClickPcm = AcousticGuitarSynthesizer.synthesizeMetronomeClick(false, sampleRate)
    private val cachedDrums = mapOf(
        "kick" to AcousticGuitarSynthesizer.synthesizeAcousticDrum("kick", sampleRate),
        "snare" to AcousticGuitarSynthesizer.synthesizeAcousticDrum("snare", sampleRate),
        "hihat" to AcousticGuitarSynthesizer.synthesizeAcousticDrum("hihat", sampleRate),
        "rim" to AcousticGuitarSynthesizer.synthesizeAcousticDrum("rim", sampleRate),
        "accent" to accentClickPcm,
        "click" to normalClickPcm
    )
    private val chuckPcm = AcousticGuitarSynthesizer.synthesizeGuitarChuck(0.24, sampleRate)
    private val songVoiceCache = ConcurrentHashMap<String, FloatArray>()

    @Volatile
    private var metronomeBeatListener: ((Int) -> Unit)? = null

    @Volatile
    private var songProgressListener: ((Int, Int, String?) -> Unit)? = null

    @Volatile
    private var lastReportedBar = -1

    @Volatile
    private var lastReportedBeat = -1

    private val synthExecutor: ExecutorService = Executors.newSingleThreadExecutor { r ->
        Thread(r, "GuitaTuna-SynthWorker").apply {
            priority = Thread.NORM_PRIORITY + 1
            isDaemon = true
        }
    }

    @Volatile
    private var stopAllRequested = false

    @Volatile
    private var mixerRunning = false
    private var mixerThread: Thread? = null

    @Volatile
    private var isRecording = false
    private var recordThread: Thread? = null
    private val micLock = Any()

    @Volatile
    private var recordedTakePcm: ShortArray? = null

    @Volatile
    private var recordedTakeSampleRate: Int = 48000

    init {
        startPersistentStereoMixer()
    }

    override fun hasRecordedTake(): Boolean = (recordedTakePcm?.size ?: 0) > 1024

    override fun getRecordedDurationSec(): Double {
        val len = recordedTakePcm?.size ?: 0
        val sr = recordedTakeSampleRate.coerceAtLeast(8000)
        return ((len.toDouble() / sr) * 10.0).roundToInt() / 10.0
    }

    override fun allNotesOff() {
        stopAllRequested = true
        wakeMixer()
    }

    private fun wakeMixer() {
        synchronized(mixerWakeLock) {
            mixerWakeLock.notifyAll()
        }
    }

    override fun startMetronome(bpm: Int, beatsPerBar: Int, onBeat: (Int) -> Unit) {
        metronomeBeatListener = onBeat
        metronomeClock.start(bpm, beatsPerBar)
        if (!mixerRunning) startPersistentStereoMixer()
        wakeMixer()
    }

    override fun updateMetronome(bpm: Int, beatsPerBar: Int) {
        metronomeClock.update(bpm, beatsPerBar)
    }

    override fun stopMetronome() {
        metronomeClock.stop()
        metronomeBeatListener = null
    }

    override fun setSpeakerOptimization(enabled: Boolean) {
        masteringProcessor.speakerOptimizationEnabled = enabled
    }

    override fun isSpeakerOptimizationEnabled(): Boolean = masteringProcessor.speakerOptimizationEnabled

    override fun setGuitarTimbreMode(mode: Int) {
        guitarTimbreMode = mode.coerceIn(0, 4)
    }

    override fun getGuitarTimbreMode(): Int = guitarTimbreMode

    override fun setMasterTrimDb(db: Float) {
        val clamped = db.coerceIn(-6f, 6f)
        masterTrimDb = clamped
        masterTrimGain = if (kotlin.math.abs(clamped) < 1e-6f) 1f else 10.0.pow(clamped / 20.0).toFloat()
    }

    internal fun getMasterTrimDbForTest(): Float = masterTrimDb

    internal fun isBackgroundAudioActiveForTest(): Boolean =
        metronomeClock.running || songSequencer.running

    override fun prewarmSongAudio(song: SongItem, transpose: Int) {
        enqueueAsync {
            if (songVoiceCache.size > 160) {
                songVoiceCache.clear()
            }
            val timeline = SongBackingSequencer.buildTimeline(song)
            for (ev in timeline) {
                when (ev.stem) {
                    StemKind.LEAD -> ev.midis.forEach { raw ->
                        val m = (raw + transpose).coerceIn(28, 96)
                        val key = "lead:$m:${ev.tech}"
                        if (!songVoiceCache.containsKey(key)) {
                            val hz = 440.0 * 2.0.pow((m - 69.0) / 12.0)
                            songVoiceCache[key] = AcousticGuitarSynthesizer.synthesizeStringWithTechnique(
                                hz, 1.08, 0.35, 0.18, ev.tech, sampleRate
                            )
                        }
                    }
                    StemKind.GUITAR -> if (!ev.isChuck) {
                        ev.midis.forEach { raw ->
                            val m = (raw + transpose).coerceIn(28, 88)
                            val wTag = if (ev.upstroke) "up" else "dn"
                            val key = "gtr:$m:$wTag"
                            if (!songVoiceCache.containsKey(key)) {
                                val hz = 440.0 * 2.0.pow((m - 69.0) / 12.0)
                                val warmth = if (ev.upstroke) 0.19 else 0.24
                                songVoiceCache[key] = AcousticGuitarSynthesizer.synthesizeString(
                                    hz, 1.45, 0.25, warmth, isBass = false, exactPitch = false, sampleRate = sampleRate
                                )
                            }
                        }
                    }
                    StemKind.BASS -> ev.midis.forEach { raw ->
                        val m = (raw + transpose).coerceIn(24, 68)
                        val key = "bass:$m"
                        if (!songVoiceCache.containsKey(key)) {
                            val hz = 440.0 * 2.0.pow((m - 69.0) / 12.0)
                            songVoiceCache[key] = AcousticGuitarSynthesizer.synthesizeString(
                                hz, 1.25, 0.36, 0.36, isBass = true, exactPitch = false, sampleRate = sampleRate
                            )
                        }
                    }
                    StemKind.DRUMS -> Unit
                }
            }
        }
    }

    override fun startSongPlayback(
        song: SongItem,
        loopStartBar: Int,
        loopEndBar: Int,
        speed: Double,
        transpose: Int,
        mutedStems: Set<StemKind>,
        onProgress: (bar: Int, beat: Int, rawChord: String?) -> Unit
    ) {
        if (!ScoreTrustPolicy.canPlayMultiTrackBacking(song)) {
            stopSongPlayback()
            return
        }
        setMasterTrimDb(song.loudnessTrimDb)
        prewarmSongAudio(song, transpose)
        lastReportedBar = -1
        lastReportedBeat = -1
        songProgressListener = onProgress
        songSequencer.start(song, loopStartBar, loopEndBar, speed, transpose, mutedStems)
        if (!mixerRunning) startPersistentStereoMixer()
        wakeMixer()
    }

    override fun updateSongPlaybackParams(
        loopStartBar: Int,
        loopEndBar: Int,
        speed: Double,
        transpose: Int,
        mutedStems: Set<StemKind>
    ) {
        songSequencer.updateParams(loopStartBar, loopEndBar, speed, transpose, mutedStems)
    }

    override fun stopSongPlayback() {
        songSequencer.stop()
        songProgressListener = null
        setMasterTrimDb(0f)
        allNotesOff()
    }

    /**
     * 后台优先加载 assets/samples/guitar_v1.gbank，否则扫描 assets/samples/acoustic/midi_<N>.wav
     */
    override fun loadBundledSamplesAsync(context: Context) {
        enqueueAsync {
            try {
                val appCtx = context.applicationContext
                val rootSamples = appCtx.assets.list("samples") ?: emptyArray()
                if (rootSamples.contains("guitar_v1.gbank")) {
                    val gbankBytes = appCtx.assets.open("samples/guitar_v1.gbank").use { it.readBytes() }
                    val zones = parseGbankPreferredZones(gbankBytes)
                    for ((midi, floats, sr) in zones) {
                        AcousticGuitarSynthesizer.SampleZoneBank.registerSampleZone(midi, floats, sr)
                    }
                    if (AcousticGuitarSynthesizer.SampleZoneBank.zoneCount() > 0) return@enqueueAsync
                }
                val files = appCtx.assets.list("samples/acoustic") ?: return@enqueueAsync
                for (name in files) {
                    val m = Regex("^midi_(\\d+)\\.wav$", RegexOption.IGNORE_CASE).matchEntire(name) ?: continue
                    val midi = m.groupValues[1].toIntOrNull() ?: continue
                    val bytes = appCtx.assets.open("samples/acoustic/$name").use { it.readBytes() }
                    val parsed = AcousticGuitarSynthesizer.WavSampleParser.parsePcm16MonoWav(bytes) ?: continue
                    AcousticGuitarSynthesizer.SampleZoneBank.registerSampleZone(midi, parsed.first, parsed.second)
                }
            } catch (_: Throwable) {
            }
        }
    }

    companion object {
        private const val GBANK_MAGIC = 0x4B4E4247
        private const val GBANK_VERSION = 1
        private const val GBANK_CODEC_PCM16_LE = 0
        private const val GBANK_CODEC_IMA_ADPCM = 2
        private const val INSTR_NYLON_GUITAR = 0
        private const val INSTR_STEEL_GUITAR = 3

        private val kImaIndexTable = intArrayOf(
            -1, -1, -1, -1, 2, 4, 6, 8,
            -1, -1, -1, -1, 2, 4, 6, 8
        )

        private val kImaStepTable = intArrayOf(
            7, 8, 9, 10, 11, 12, 13, 14, 16, 17,
            19, 21, 23, 25, 28, 31, 34, 37, 41, 45,
            50, 55, 60, 66, 73, 80, 88, 97, 107, 118,
            130, 143, 157, 173, 190, 209, 230, 253, 279, 307,
            337, 371, 408, 449, 494, 544, 598, 658, 724, 796,
            876, 963, 1060, 1166, 1282, 1411, 1552, 1707, 1878, 2066,
            2272, 2499, 2749, 3024, 3327, 3660, 4026, 4428, 4871, 5358,
            5894, 6484, 7132, 7845, 8630, 9493, 10442, 11487, 12635, 13899,
            15289, 16818, 18500, 20350, 22385, 24623, 27086, 29794, 32767
        )

        private data class GbankZoneCandidate(
            val midi: Int,
            val velMax: Int,
            val sampleRate: Int,
            val dataStart: Int,
            val dataBytes: Int,
            val frameCount: Int
        )

        /**
         * 解码 GBNK IMA-ADPCM (`codec == 2`) 单声道块，算法与原生 C++ `SampleBank.cpp` 严格一致。
         */
        internal fun decodeImaAdpcmBlock(
            bytes: ByteArray,
            offset: Int,
            dataBytes: Int,
            frameCount: Int
        ): FloatArray? {
            if (frameCount < 1 || dataBytes < 4 || offset < 0) return null
            if (offset.toLong() + dataBytes.toLong() > bytes.size.toLong()) return null
            val remFrames = frameCount - 1
            val neededBytes = 4L + (remFrames.toLong() + 1L) / 2L
            if (dataBytes.toLong() < neededBytes) return null

            var predictor = ((bytes[offset].toInt() and 0xFF) or
                ((bytes[offset + 1].toInt() and 0xFF) shl 8)).toShort().toInt()
            var stepIdx = (bytes[offset + 2].toInt() and 0xFF).coerceIn(0, 88)

            val out = FloatArray(frameCount)
            out[0] = predictor / 32768f

            var outIdx = 1
            val nibStart = offset + 4
            val pairBytes = dataBytes - 4
            var b = 0
            while (b < pairBytes && outIdx < frameCount) {
                val packed = bytes[nibStart + b].toInt() and 0xFF
                for (shift in 0..4 step 4) {
                    if (outIdx >= frameCount) break
                    val nibble = (packed ushr shift) and 0x0F
                    val step = kImaStepTable[stepIdx]
                    var diff = step shr 3
                    if ((nibble and 1) != 0) diff += (step shr 2)
                    if ((nibble and 2) != 0) diff += (step shr 1)
                    if ((nibble and 4) != 0) diff += step
                    predictor = if ((nibble and 8) != 0) predictor - diff else predictor + diff
                    predictor = predictor.coerceIn(-32768, 32767)
                    stepIdx = (stepIdx + kImaIndexTable[nibble]).coerceIn(0, 88)
                    out[outIdx++] = predictor.toFloat() / 32768f
                }
                b++
            }
            return if (outIdx == frameCount) out else null
        }

        /**
         * 解析 GBNK v1 (`codec == 0` PCM16_LE 与 `codec == 2` IMA-ADPCM) 并提取最佳音区：
         * 优先 Steel (`instrId == 3`, `rr == 0`, 每 MIDI 最高 `velMax`)，无 Steel 时回退 Nylon (`instrId == 0`)。
         */
        internal fun parseGbankPreferredZones(gbankBytes: ByteArray): List<Triple<Int, FloatArray, Int>> {
            if (gbankBytes.size < 32) return emptyList()
            val bb = ByteBuffer.wrap(gbankBytes).order(ByteOrder.LITTLE_ENDIAN)
            val magic = bb.getInt()
            val version = bb.getShort().toInt() and 0xFFFF
            val codec = bb.getShort().toInt() and 0xFFFF
            val entryCount = bb.getInt()
            val headerSr = bb.getInt()
            val payloadOff = bb.getInt()
            if (magic != GBANK_MAGIC || version != GBANK_VERSION) return emptyList()
            if (codec != GBANK_CODEC_PCM16_LE && codec != GBANK_CODEC_IMA_ADPCM) return emptyList()
            if (entryCount <= 0 || headerSr <= 0 || payloadOff < 32 || payloadOff > gbankBytes.size) {
                return emptyList()
            }

            val steelBest = LinkedHashMap<Int, GbankZoneCandidate>()
            val nylonBest = LinkedHashMap<Int, GbankZoneCandidate>()

            for (i in 0 until entryCount) {
                val entryBase = 32L + i.toLong() * 24L
                if (entryBase + 24L > gbankBytes.size.toLong()) break
                bb.position(entryBase.toInt())
                val instrId = bb.get().toInt() and 0xFF
                val midi = bb.get().toInt() and 0xFF
                bb.get() // velMin
                val velMax = bb.get().toInt() and 0xFF
                val rr = bb.get().toInt() and 0xFF
                bb.get() // articulation
                val srOv = bb.getShort().toInt() and 0xFFFF
                val dOff = bb.getInt()
                val dBytes = bb.getInt()
                val fCnt = bb.getInt()

                if (rr != 0 || (instrId != INSTR_STEEL_GUITAR && instrId != INSTR_NYLON_GUITAR)) continue
                if (dOff < 0 || dBytes <= 0 || fCnt < 16) continue
                val dataStartLong = payloadOff.toLong() + dOff.toLong()
                if (dataStartLong + dBytes.toLong() > gbankBytes.size.toLong()) continue

                val sr = if (srOv > 0) srOv else headerSr
                val targetMap = if (instrId == INSTR_STEEL_GUITAR) steelBest else nylonBest
                val prev = targetMap[midi]
                if (prev == null || velMax > prev.velMax) {
                    targetMap[midi] = GbankZoneCandidate(
                        midi = midi,
                        velMax = velMax,
                        sampleRate = sr,
                        dataStart = dataStartLong.toInt(),
                        dataBytes = dBytes,
                        frameCount = fCnt
                    )
                }
            }

            fun decodeZones(candidates: Collection<GbankZoneCandidate>): List<Triple<Int, FloatArray, Int>> {
                val out = ArrayList<Triple<Int, FloatArray, Int>>(candidates.size)
                for (c in candidates) {
                    val floats = when (codec) {
                        GBANK_CODEC_PCM16_LE -> {
                            if (c.dataBytes.toLong() < c.frameCount.toLong() * 2L) null
                            else FloatArray(c.frameCount) { f ->
                                val p = c.dataStart + f * 2
                                val lo = gbankBytes[p].toInt() and 0xFF
                                val hi = gbankBytes[p + 1].toInt() shl 8
                                (hi or lo).toShort() / 32768.0f
                            }
                        }
                        GBANK_CODEC_IMA_ADPCM -> {
                            decodeImaAdpcmBlock(gbankBytes, c.dataStart, c.dataBytes, c.frameCount)
                        }
                        else -> null
                    } ?: continue
                    out.add(Triple(c.midi, floats, c.sampleRate))
                }
                return out
            }

            val steelDecoded = decodeZones(steelBest.values)
            if (steelDecoded.isNotEmpty()) return steelDecoded
            return decodeZones(nylonBest.values)
        }

        /**
         * C1 连续平滑母带级软膝限制器 (Smooth Mastering Limiter)：
         * |x| <= 0.72 时 100% 线性无失真；超出部分按连续可导 tanh 柔和收敛至 0.985，绝不折叠破音！
         */
        fun smoothMasterLimit(x: Float): Float = MobileMasteringProcessor.smoothMasterLimit(x)
    }

    private fun startPersistentStereoMixer() {
        if (mixerRunning) return
        mixerRunning = true
        mixerThread = Thread({
            val minBufBytes = max(
                4096,
                AudioTrack.getMinBufferSize(
                    sampleRate,
                    AudioFormat.CHANNEL_OUT_STEREO,
                    AudioFormat.ENCODING_PCM_16BIT
                )
            )
            // 预留 4 倍硬件环形缓冲 (约 80ms 容量)，配合 512 帧小分块写入，兼顾 ~10ms 极速响应与零欠载破音！
            val targetBufBytes = max(16384, minBufBytes * 4)

            val track = try {
                AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(sampleRate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                            .build()
                    )
                    .setBufferSizeInBytes(targetBufBytes)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()
            } catch (_: Throwable) {
                @Suppress("DEPRECATION")
                AudioTrack(
                    AudioManager.STREAM_MUSIC,
                    sampleRate,
                    AudioFormat.CHANNEL_OUT_STEREO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    targetBufBytes,
                    AudioTrack.MODE_STREAM
                )
            }

            val blockFrames = 512
            val mixL = FloatArray(blockFrames)
            val mixR = FloatArray(blockFrames)
            val outInterleaved = ShortArray(blockFrames * 2)
            val activeVoices = ArrayList<StereoVoice>(36)

            // 14ms 同弦平滑止音衰减步长 (672 samples @ 48kHz)
            val chokeStep = 1.0f / 672.0f
            var idleFrames = 0
            var trackPaused = false
            val idleSleepThresholdFrames = 19200 // 空闲 ~400ms 后暂停 AudioTrack 并休眠省电

            fun addVoiceWithChoke(voice: StereoVoice) {
                if (voice.stringChannel > 0) {
                    for (existing in activeVoices) {
                        if (existing.stringChannel == voice.stringChannel) {
                            existing.isChoking = true
                        }
                    }
                }
                if (activeVoices.size >= 34) {
                    activeVoices[0].isChoking = true
                    if (activeVoices.size >= 42) activeVoices.removeAt(0)
                }
                activeVoices.add(voice)
            }

            try {
                track.play()
                while (mixerRunning) {
                    if (stopAllRequested) {
                        stopAllRequested = false
                        for (v in activeVoices) v.isChoking = true
                    }

                    while (true) {
                        val incoming = voiceQueue.poll() ?: break
                        addVoiceWithChoke(incoming)
                    }

                    // 48kHz 采样级四轨伴奏调度（零协程抖动）
                    if (songSequencer.running) {
                        val triggered = songSequencer.advanceBlock(blockFrames, sampleRate)
                        val tr = songSequencer.getTranspose()
                        for (tEv in triggered) {
                            val ev = tEv.event
                            val off = tEv.sampleOffsetInBlock
                            when (ev.stem) {
                                StemKind.LEAD -> ev.midis.forEach { raw ->
                                    val m = (raw + tr).coerceIn(28, 96)
                                    val key = "lead:$m:${ev.tech}"
                                    val pcm = songVoiceCache[key]
                                    if (pcm != null) {
                                        addVoiceWithChoke(StereoVoice(pcm, 0.18f, 8 + (m and 3), startOffset = off))
                                    } else {
                                        enqueueAsync {
                                            val hz = 440.0 * 2.0.pow((m - 69.0) / 12.0)
                                            songVoiceCache[key] = AcousticGuitarSynthesizer.synthesizeStringWithTechnique(
                                                hz, 1.08, 0.35, 0.18, ev.tech, sampleRate
                                            )
                                        }
                                    }
                                }
                                StemKind.GUITAR -> if (ev.isChuck) {
                                    addVoiceWithChoke(StereoVoice(chuckPcm, -0.05f, 0, startOffset = off))
                                } else if (ev.midis.size == 1) {
                                    val m = (ev.midis[0] + tr).coerceIn(28, 88)
                                    val wTag = if (ev.upstroke) "up" else "dn"
                                    val key = "gtr:$m:$wTag"
                                    val pcm = songVoiceCache[key]
                                    val strCh = inferGuitarStringChannel(m)
                                    val pan = (-0.22f + (6 - strCh) * 0.06f).coerceIn(-0.26f, 0.12f)
                                    if (pcm != null) {
                                        addVoiceWithChoke(StereoVoice(pcm, pan, strCh, startOffset = off))
                                    } else {
                                        enqueueAsync {
                                            val hz = 440.0 * 2.0.pow((m - 69.0) / 12.0)
                                            val warmth = if (ev.upstroke) 0.19 else 0.24
                                            songVoiceCache[key] = AcousticGuitarSynthesizer.synthesizeString(
                                                hz, 1.45, 0.25, warmth, isBass = false, exactPitch = false, sampleRate = sampleRate
                                            )
                                        }
                                    }
                                } else {
                                    val sorted = ev.midis.sorted()
                                    val notes = if (ev.upstroke) sorted.takeLast(min(4, sorted.size)).reversed() else sorted
                                    var delaySamples = 0
                                    notes.forEachIndexed { idx, raw ->
                                        val m = (raw + tr).coerceIn(28, 88)
                                        val wTag = if (ev.upstroke) "up" else "dn"
                                        val key = "gtr:$m:$wTag"
                                        val pcm = songVoiceCache[key]
                                        val strCh = if (ev.upstroke) (idx + 1).coerceIn(1, 6) else (6 - idx).coerceIn(1, 6)
                                        val pan = (-0.26f + (6 - strCh) * 0.064f).coerceIn(-0.28f, 0.10f)
                                        if (pcm != null) {
                                            val totalOff = off + delaySamples
                                            if (totalOff < blockFrames) {
                                                addVoiceWithChoke(StereoVoice(pcm, pan, strCh, startOffset = totalOff))
                                            } else {
                                                val pad = totalOff - blockFrames
                                                val delayed = FloatArray(pad + pcm.size)
                                                System.arraycopy(pcm, 0, delayed, pad, pcm.size)
                                                voiceQueue.offer(StereoVoice(delayed, pan, strCh))
                                            }
                                        } else {
                                            enqueueAsync {
                                                val hz = 440.0 * 2.0.pow((m - 69.0) / 12.0)
                                                val warmth = if (ev.upstroke) 0.19 else 0.24
                                                songVoiceCache[key] = AcousticGuitarSynthesizer.synthesizeString(
                                                    hz, 1.45, 0.25, warmth, isBass = false, exactPitch = false, sampleRate = sampleRate
                                                )
                                            }
                                        }
                                        delaySamples += if (ev.upstroke) (sampleRate * 0.010).toInt() else (sampleRate * 0.015).toInt()
                                    }
                                }
                                StemKind.BASS -> ev.midis.forEach { raw ->
                                    val m = (raw + tr).coerceIn(24, 68)
                                    val key = "bass:$m"
                                    val pcm = songVoiceCache[key]
                                    if (pcm != null) {
                                        addVoiceWithChoke(StereoVoice(pcm, 0.0f, 7, startOffset = off))
                                    } else {
                                        enqueueAsync {
                                            val hz = 440.0 * 2.0.pow((m - 69.0) / 12.0)
                                            songVoiceCache[key] = AcousticGuitarSynthesizer.synthesizeString(
                                                hz, 1.25, 0.36, 0.36, isBass = true, exactPitch = false, sampleRate = sampleRate
                                            )
                                        }
                                    }
                                }
                                StemKind.DRUMS -> {
                                    val drumPcm = cachedDrums[ev.drumType.lowercase()] ?: cachedDrums["hihat"]!!
                                    val pan = if (ev.drumType == "hihat") 0.22f else if (ev.drumType == "snare") -0.05f else 0.0f
                                    addVoiceWithChoke(StereoVoice(drumPcm, pan, 0, startOffset = off))
                                }
                            }
                        }

                        val curBar = songSequencer.currentBar()
                        val curBeat = songSequencer.currentBeat()
                        if (curBar != lastReportedBar || curBeat != lastReportedBeat) {
                            lastReportedBar = curBar
                            lastReportedBeat = curBeat
                            val rawCh = songSequencer.currentRawChord()
                            val progListener = songProgressListener
                            if (progListener != null) {
                                mainHandler?.post { progListener(curBar, curBeat, rawCh) }
                            }
                        }
                    }

                    // 在 48kHz 混音块内逐采样点精确触发节拍器点击声
                    if (metronomeClock.running) {
                        for (i in 0 until blockFrames) {
                            val beat = metronomeClock.advanceSample()
                            if (beat > 0) {
                                val clickPcm = if (beat == 1) accentClickPcm else normalClickPcm
                                addVoiceWithChoke(StereoVoice(clickPcm, 0.0f, 0, startOffset = i))
                                val listener = metronomeBeatListener
                                if (listener != null) {
                                    mainHandler?.post { listener(beat) }
                                }
                            }
                        }
                    }

                    val isQuiet = activeVoices.isEmpty() && !metronomeClock.running && !songSequencer.running &&
                        masteringProcessor.isTailQuiet()
                    if (isQuiet) {
                        idleFrames += blockFrames
                        if (idleFrames >= idleSleepThresholdFrames) {
                            if (!trackPaused) {
                                try {
                                    track.pause()
                                    track.flush()
                                    trackPaused = true
                                } catch (_: Throwable) {
                                }
                            }
                            synchronized(mixerWakeLock) {
                                while (mixerRunning && voiceQueue.isEmpty() && !metronomeClock.running && !songSequencer.running && !stopAllRequested) {
                                    try {
                                        mixerWakeLock.wait()
                                    } catch (_: InterruptedException) {
                                    }
                                }
                            }
                            if (!mixerRunning) break
                            if (trackPaused) {
                                try {
                                    track.play()
                                    trackPaused = false
                                } catch (_: Throwable) {
                                }
                            }
                            idleFrames = 0
                            continue
                        }
                        outInterleaved.fill(0)
                        track.write(outInterleaved, 0, outInterleaved.size)
                        continue
                    }

                    idleFrames = 0
                    if (trackPaused) {
                        try {
                            track.play()
                            trackPaused = false
                        } catch (_: Throwable) {
                        }
                    }

                    mixL.fill(0f)
                    mixR.fill(0f)

                    val iter = activeVoices.iterator()
                    while (iter.hasNext()) {
                        val v = iter.next()
                        val startIdx = v.startOffset
                        val availInBlock = blockFrames - startIdx
                        val rem = v.pcmMono.size - v.cursor
                        val count = min(availInBlock, rem)
                        for (i in 0 until count) {
                            var s = v.pcmMono[v.cursor + i]
                            if (v.isChoking) {
                                v.chokeGain = max(0f, v.chokeGain - chokeStep)
                                s *= v.chokeGain
                            }
                            mixL[startIdx + i] += s * v.gainL
                            mixR[startIdx + i] += s * v.gainR
                        }
                        v.cursor += count
                        v.startOffset = 0
                        if (v.cursor >= v.pcmMono.size || (v.isChoking && v.chokeGain <= 0.0001f)) {
                            iter.remove()
                        }
                    }

                    val trimG = masterTrimGain
                    if (trimG != 1f) {
                        for (i in 0 until blockFrames) {
                            mixL[i] *= trimG
                            mixR[i] *= trimG
                        }
                    }

                    // 手机外放母带总线：心理声学低音激励 + 4通道 Hadamard FDN 混响 + 胶合压缩 + C1 软限幅
                    masteringProcessor.processBlock(mixL, mixR, blockFrames)
                    for (i in 0 until blockFrames) {
                        outInterleaved[i * 2] = (mixL[i] * 32200f).roundToInt().coerceIn(-32767, 32767).toShort()
                        outInterleaved[i * 2 + 1] = (mixR[i] * 32200f).roundToInt().coerceIn(-32767, 32767).toShort()
                    }

                    track.write(outInterleaved, 0, outInterleaved.size)
                }
            } catch (_: Throwable) {
            } finally {
                try {
                    track.stop()
                } catch (_: Throwable) {
                }
                track.release()
            }
        }, "GuitaTuna-StereoMasterMixer").apply {
            priority = Thread.MAX_PRIORITY
            isDaemon = true
            start()
        }
    }

    private fun enqueueVoice(samples: FloatArray, pan: Float = 0.0f, stringChannel: Int = 0) {
        if (!mixerRunning) startPersistentStereoMixer()
        voiceQueue.offer(StereoVoice(samples, pan, stringChannel))
        wakeMixer()
    }

    private fun enqueueAsync(task: () -> Unit) {
        if (synthExecutor.isShutdown) return
        try {
            synthExecutor.execute(task)
        } catch (_: Throwable) {
        }
    }

    private fun applyBandPass(buf: FloatArray, freqHz: Double, q: Double) {
        AcousticGuitarSynthesizer.applyBandPass(buf, freqHz, q, sampleRate)
    }

    private fun applyHighPass(buf: FloatArray, freqHz: Double, q: Double = 0.707) {
        AcousticGuitarSynthesizer.applyHighPass(buf, freqHz, q, sampleRate)
    }

    /**
     * 核心混合木吉他琴弦合成器（委托 v3.2 分数延迟双极化引擎）
     */
    private fun synthesizeStudioAcousticString(
        freqHz: Double,
        durationSec: Double,
        gain: Double,
        toneWarmth: Double = 0.24,
        isBass: Boolean = false,
        exactPitch: Boolean = false
    ): FloatArray {
        return AcousticGuitarSynthesizer.synthesizeString(
            freqHz = freqHz,
            durationSec = durationSec,
            gain = gain,
            toneWarmth = toneWarmth,
            isBass = isBass,
            exactPitch = exactPitch,
            sampleRate = sampleRate
        )
    }

    private fun inferGuitarStringChannel(midi: Int): Int {
        return when {
            midi < 45 -> 6
            midi < 50 -> 5
            midi < 55 -> 4
            midi < 59 -> 3
            midi < 64 -> 2
            else -> 1
        }
    }

    override fun pluckFrequency(
        freqHz: Double,
        durationSec: Double,
        gain: Double,
        brightness: Double
    ) {
        enqueueAsync {
            val warmth = (1.0 - brightness).coerceIn(0.002, 0.02) * 28.0
            val samples = synthesizeStudioAcousticString(freqHz, durationSec, gain, warmth.coerceIn(0.18, 0.30), false, exactPitch = true)
            val approxMidi = (69.0 + 12.0 * (kotlin.math.ln(freqHz.coerceAtLeast(30.0) / 440.0) / kotlin.math.ln(2.0))).roundToInt()
            val strCh = inferGuitarStringChannel(approxMidi)
            val pan = (-0.18f + (6 - strCh) * 0.06f).coerceIn(-0.25f, 0.25f)
            enqueueVoice(samples, pan, strCh)
        }
    }

    override fun pluckMidi(midi: Int, durationSec: Double, gain: Double) {
        enqueueAsync {
            val hz = 440.0 * 2.0.pow((midi - 69.0) / 12.0)
            val strCh = inferGuitarStringChannel(midi)
            val warmth = if (midi < 48) 0.27 else if (midi < 60) 0.23 else 0.19
            val pan = (-0.20f + (6 - strCh) * 0.07f).coerceIn(-0.25f, 0.22f)
            enqueueVoice(synthesizeStudioAcousticString(hz, durationSec, gain, warmth, false), pan, strCh)
        }
    }

    override fun pluckString(
        stringNum: Int,
        midi: Int,
        durationSec: Double,
        gain: Double,
        warmth: Double,
        isBass: Boolean
    ) {
        enqueueAsync {
            val clampedMidi = midi.coerceIn(24, 96)
            val hz = 440.0 * 2.0.pow((clampedMidi - 69.0) / 12.0)
            val ch = if (isBass) 7 else stringNum.coerceIn(1, 6)
            val pan = if (isBass) 0.0f else (-0.20f + (6 - ch) * 0.07f).coerceIn(-0.25f, 0.22f)
            // 按当前吉他音色模式微调拨弦温暖度：尼龙偏温润，清音/过载偏亮。
            val effectiveWarmth = when (guitarTimbreMode) {
                1 -> 0.35
                3, 4 -> 0.14
                else -> warmth
            }
            val pcm = synthesizeStudioAcousticString(
                hz,
                durationSec,
                gain.coerceIn(0.05, 0.95),
                effectiveWarmth.coerceIn(0.10, 0.48),
                isBass
            )
            enqueueVoice(pcm, pan, ch)
        }
    }

    override fun pluckReferenceFrequency(
        stringNum: Int,
        freqHz: Double,
        durationSec: Double,
        gain: Double,
        warmth: Double,
        isBass: Boolean
    ) {
        enqueueAsync {
            val ch = if (isBass) 7 else stringNum.coerceIn(1, 6)
            val pan = if (isBass) 0.0f else (-0.20f + (6 - ch) * 0.07f).coerceIn(-0.25f, 0.22f)
            val pcm = synthesizeStudioAcousticString(
                freqHz = freqHz,
                durationSec = durationSec,
                gain = gain.coerceIn(0.05, 0.95),
                toneWarmth = warmth.coerceIn(0.10, 0.48),
                isBass = isBass,
                exactPitch = true
            )
            enqueueVoice(pcm, pan, ch)
        }
    }

    /**
     * 主旋律独奏吉他声部：声像略偏右侧 (+0.18)，音色清亮歌唱感强，4 通道轮循避免主旋律快速连音截断
     */
    override fun pluckLeadMidi(midi: Int, durationSec: Double, gain: Double) {
        enqueueAsync {
            val hz = 440.0 * 2.0.pow((midi - 69.0) / 12.0)
            val leadCh = 8 + (midi and 3)
            enqueueVoice(synthesizeStudioAcousticString(hz, durationSec, gain, 0.18, false), 0.18f, leadCh)
        }
    }

    /**
     * 独立温暖指弹原声/电贝斯声部：居中稳固锚定低频，Channel 7 单音自动止音干净不糊
     */
    override fun playBassMidi(midi: Int, durationSec: Double, gain: Double) {
        enqueueAsync {
            val hz = 440.0 * 2.0.pow((midi - 69.0) / 12.0)
            enqueueVoice(synthesizeStudioAcousticString(hz, durationSec, gain, 0.38, true), 0.0f, 7)
        }
    }

    /**
     * 对标 Ample Guitar Strummer 的人性化扫弦动力学引擎：
     *   - 下扫 (↓, upstroke=false)：从低音弦扫向高音弦，弦间时差由 18ms 渐快至 11ms，根音饱满、高音柔和不刺耳；
     *   - 上挑 (↑, upstroke=true)：聚焦高音 3~4 根弦从 1 弦挑向 4 弦，时差 10ms，力度自动减轻 28% 且音色更轻快；
     *   - 每根弦进入各自独立的 1~6 弦通道触发 14ms 同弦旧音互斥止音，并自带 XY 双麦立体声宽度！
     */
    override fun strumMidiNotes(midis: List<Int>, gain: Double, upstroke: Boolean) {
        if (midis.isEmpty()) return
        enqueueAsync {
            val sortedLowToHigh = midis.sorted()
            val notesToPlay = if (upstroke) {
                sortedLowToHigh.takeLast(min(4, sortedLowToHigh.size)).reversed()
            } else {
                sortedLowToHigh
            }

            var delayAccSec = 0.0
            notesToPlay.forEachIndexed { idx, midi ->
                val hz = 440.0 * 2.0.pow((midi - 69.0) / 12.0)
                val strCh = if (upstroke) (idx + 1).coerceIn(1, 6) else (6 - idx).coerceIn(1, 6)

                val noteGain = if (upstroke) {
                    gain * 0.72 * (1.0 - idx * 0.05)
                } else {
                    val curve = when (idx) {
                        0 -> 1.04 // 根音扎实饱满
                        notesToPlay.lastIndex -> 0.84 // 1弦柔化防刺耳
                        else -> 0.92
                    }
                    gain * curve
                }

                val warmth = if (upstroke) 0.20 else (0.26 - idx * 0.012).coerceIn(0.19, 0.28)
                val rawNote = synthesizeStudioAcousticString(hz, 1.55, noteGain, warmth, false)

                val offsetSamples = (delayAccSec * sampleRate).toInt()
                val delayedBuf = if (offsetSamples > 0) {
                    FloatArray(offsetSamples + rawNote.size).also { dst ->
                        System.arraycopy(rawNote, 0, dst, offsetSamples, rawNote.size)
                    }
                } else rawNote

                // 模拟琴桥+音孔 XY 立体声拾音：低音弦略偏左 (-0.26)，高音弦居中偏右 (+0.06)
                val pan = (-0.26f + (6 - strCh) * 0.064f).coerceIn(-0.28f, 0.10f)
                enqueueVoice(delayedBuf, pan, strCh)

                delayAccSec += if (upstroke) 0.010 else (0.018 - idx * 0.0014).coerceAtLeast(0.010)
            }
        }
    }

    /**
     * 试听一段经过 C++17 NDK 效果器实时渲染的吉他 Riff（48kHz 高清无拉链噪声版本）
     */
    override fun auditionCppFxRiff() {
        val riffMidis = listOf(40, 47, 52, 55, 59, 64, 67, 64) // Em9 acoustic-electric riff
        val totalSec = 2.7
        val total = (sampleRate * totalSec).toInt()
        val floatMix = FloatArray(total)

        riffMidis.forEachIndexed { idx, m ->
            val hz = 440.0 * 2.0.pow((m - 69.0) / 12.0)
            val noteBuf = synthesizeStudioAcousticString(hz, 1.25, 0.36, 0.21, false)
            val offset = (idx * 0.24 * sampleRate).toInt()
            val len = min(noteBuf.size, total - offset)
            for (k in 0 until len) floatMix[offset + k] += noteBuf[k]
        }

        val pcm16 = ShortArray(total) { i ->
            (smoothMasterLimit(floatMix[i]) * 26000f).roundToInt().coerceIn(-32767, 32767).toShort()
        }
        NativeGuitarFxBridge.processBufferInPlace(pcm16, pcm16.size)
        val processedFloat = FloatArray(total) { i -> pcm16[i] / 32768.0f }
        enqueueVoice(processedFloat, 0.0f, 0)
    }

    override fun playSuccessChime() {
        val len = (sampleRate * 0.36).toInt()
        val out = FloatArray(len)
        for (i in 0 until len) {
            val t = i.toDouble() / sampleRate
            val att = if (i < 64) 0.5 * (1.0 - cos(PI * i / 64.0)) else 1.0
            val env1 = exp(-t * 12.0)
            val env2 = if (t > 0.055) exp(-(t - 0.055) * 10.5) else 0.0
            val sample = att * (0.24 * env1 * sin(2 * PI * 880.0 * t) +
                0.22 * env2 * sin(2 * PI * 1318.5 * t))
            out[i] = sample.toFloat()
        }
        enqueueVoice(out, 0.0f, 0)
    }

    /**
     * 录音棚级无毛刺原声鼓组与木鱼节拍器：
     *   - Kick：真实瞬时相位累加积分 (Phase Integration)，浑厚干净无负频反转杂音；
     *   - Snare：双模态木腔共鸣 + 二阶双二阶带通滤波响弦 (1850Hz)，彻底滤除刺耳白噪；
     *   - HiHat：6500Hz 二阶高通丝滑铜镲泛音，轻巧不抢戏；
     *   - Accent/Click：红木梆子圆润起音节拍声。
     */
    override fun playDrumHit(type: String) {
        val pcm = cachedDrums[type.lowercase()] ?: cachedDrums["hihat"]!!
        val pan = if (type == "hihat") 0.22f else if (type == "snare") -0.05f else 0.0f
        enqueueVoice(pcm, pan, 0)
    }

    override fun generateSyntheticGuitarFrame(freqHz: Double, sr: Int, count: Int): ShortArray {
        return ShortArray(count) { i ->
            val t = i.toDouble() / sr
            val sig = 0.48 * sin(2 * PI * freqHz * t) +
                0.36 * sin(2 * PI * freqHz * 2.0 * t) +
                0.14 * sin(2 * PI * freqHz * 3.0 * t) +
                Random.nextDouble(-0.01, 0.01)
            (sig * 24000.0).roundToInt().coerceIn(-32767, 32767).toShort()
        }
    }

    @SuppressLint("MissingPermission")
    private fun createCompatibleAudioRecord(sr: Int, bufferSize: Int, preferVoiceComm: Boolean = false): AudioRecord? {
        val sources = if (preferVoiceComm) {
            listOf(
                MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                MediaRecorder.AudioSource.UNPROCESSED,
                MediaRecorder.AudioSource.MIC
            )
        } else {
            listOf(
                MediaRecorder.AudioSource.UNPROCESSED,
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                MediaRecorder.AudioSource.MIC
            )
        }
        for (src in sources) {
            try {
                val rec = AudioRecord(
                    src,
                    sr,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufferSize
                )
                if (rec.state == AudioRecord.STATE_INITIALIZED) return rec
                rec.release()
            } catch (_: Throwable) {
            }
        }
        return null
    }

    @SuppressLint("MissingPermission")
    override fun startMicrophoneStream(
        sr: Int,
        enableAec: Boolean,
        onError: ((String) -> Unit)?,
        onPcmFrame: (ShortArray, Int) -> Unit
    ): Boolean = synchronized(micLock) {
        stopMicrophoneStreamLocked()
        val minBuf = AudioRecord.getMinBufferSize(
            sr, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBuf <= 0) return@synchronized false
        val record = createCompatibleAudioRecord(sr, max(minBuf * 2, 4096), preferVoiceComm = enableAec)
            ?: return@synchronized false

        val aec: AcousticEchoCanceler? = if (enableAec && AcousticEchoCanceler.isAvailable()) {
            try {
                AcousticEchoCanceler.create(record.audioSessionId)?.apply { enabled = true }
            } catch (_: Throwable) {
                null
            }
        } else null

        val startedOk = try {
            record.startRecording()
            record.recordingState == AudioRecord.RECORDSTATE_RECORDING
        } catch (_: Throwable) {
            false
        }
        if (!startedOk) {
            try { aec?.release() } catch (_: Throwable) {}
            try { record.stop() } catch (_: Throwable) {}
            try { record.release() } catch (_: Throwable) {}
            return@synchronized false
        }

        isRecording = true
        recordThread = Thread({
            val readBuf = ShortArray(1024)
            try {
                while (isRecording) {
                    val read = record.read(readBuf, 0, readBuf.size)
                    if (read > 0) {
                        onPcmFrame(readBuf, read)
                    } else if (read < 0) {
                        isRecording = false
                        mainHandler?.post { onError?.invoke("mic_read_error_$read") }
                        break
                    }
                }
            } catch (_: Throwable) {
                if (isRecording) {
                    isRecording = false
                    mainHandler?.post { onError?.invoke("mic_exception") }
                }
            } finally {
                try {
                    aec?.release()
                } catch (_: Throwable) {
                }
                try {
                    record.stop()
                } catch (_: Throwable) {
                }
                record.release()
            }
        }, "GuitaTuna-AudioRecord").apply {
            priority = Thread.MAX_PRIORITY
            start()
        }
        true
    }

    /**
     * 48kHz 原生高清练琴内录 + C++17 效果器染色录制（零阶梯混叠重采样，最长录制 25 秒）
     */
    @SuppressLint("MissingPermission")
    override fun startFxPracticeRecorder(onLevelUpdate: (Float) -> Unit): Boolean = synchronized(micLock) {
        stopMicrophoneStreamLocked()
        val sr = sampleRate // 48000Hz 1:1 对齐混音总线，回放零重采样失真
        val minBuf = AudioRecord.getMinBufferSize(
            sr, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBuf <= 0) return@synchronized false
        val record = createCompatibleAudioRecord(sr, max(minBuf * 2, 8192)) ?: return@synchronized false
        val startedOk = try {
            record.startRecording()
            record.recordingState == AudioRecord.RECORDSTATE_RECORDING
        } catch (_: Throwable) {
            false
        }
        if (!startedOk) {
            try { record.stop() } catch (_: Throwable) {}
            try { record.release() } catch (_: Throwable) {}
            return@synchronized false
        }
        recordedTakeSampleRate = sr

        isRecording = true
        recordThread = Thread({
            val readBuf = ShortArray(1024)
            val byteOut = ByteArrayOutputStream(sr * 2 * 25)
            val maxSamples = sr * 25
            var captured = 0
            try {
                while (isRecording && captured < maxSamples) {
                    val n = record.read(readBuf, 0, readBuf.size)
                    if (n > 0) {
                        NativeGuitarFxBridge.processBufferInPlace(readBuf, n)
                        var sq = 0.0
                        for (i in 0 until n) {
                            val s = readBuf[i].toInt()
                            byteOut.write(s and 0xFF)
                            byteOut.write((s shr 8) and 0xFF)
                            sq += (s / 32768.0) * (s / 32768.0)
                        }
                        captured += n
                        onLevelUpdate(sqrt(sq / n).toFloat())
                    } else if (n < 0) {
                        isRecording = false
                        break
                    }
                }
            } catch (_: Throwable) {
            } finally {
                try {
                    record.stop()
                } catch (_: Throwable) {
                }
                record.release()
                val rawBytes = byteOut.toByteArray()
                val shorts = ShortArray(rawBytes.size / 2) { idx ->
                    ((rawBytes[idx * 2].toInt() and 0xFF) or (rawBytes[idx * 2 + 1].toInt() shl 8)).toShort()
                }
                if (shorts.isNotEmpty()) recordedTakePcm = shorts
            }
        }, "GuitaTuna-FxRecorder").apply {
            priority = Thread.MAX_PRIORITY
            start()
        }
        true
    }

    override fun playLastRecordedTake() {
        val take = recordedTakePcm ?: return
        if (take.isEmpty()) return
        val floats = FloatArray(take.size) { i -> (take[i] / 32768.0f) * 0.92f }
        enqueueVoice(floats, 0.0f, 0)
    }

    override fun onAppBackgrounded() {
        stopSongPlayback()
        stopMetronome()
        stopMicrophoneStream()
    }

    override fun stopMicrophoneStream() {
        synchronized(micLock) {
            stopMicrophoneStreamLocked()
        }
    }

    private fun stopMicrophoneStreamLocked() {
        isRecording = false
        val t = recordThread
        recordThread = null
        if (t != null) {
            try {
                t.interrupt()
                t.join(320)
            } catch (_: Throwable) {
            }
        }
    }

    override fun readDiagnostics(): AudioEngineDiagnostics {
        return AudioEngineDiagnostics(
            activeEngine = engineName,
            isNativeActive = false,
            audioApi = "Android AudioTrack",
            sharingMode = "Shared (Java)",
            streamState = if (mixerRunning) "Active" else "Idle",
            sampleRateHz = sampleRate,
            framesPerBurst = 1024,
            bufferSizeFrames = 2048,
            bufferCapacityFrames = 4096,
            xrunCount = 0L,
            bufferTuneCount = 0L,
            loadedZones = 0,
            activeVoices = voiceQueue.size,
            realSamplesActive = false,
            samplePackSource = "Kotlin Waveguide Synth",
            guitarTimbreMode = guitarTimbreMode,
            outputRoute = if (isSpeakerOptimizationEnabled()) "Built-in Speaker" else "Headset / External",
            routeSource = "Kotlin AudioTrack Fallback",
            estimatedLatencyMs = (2048 * 1000.0) / sampleRate.toDouble()
        )
    }

    override fun shutdown() {
        stopSongPlayback()
        stopMetronome()
        stopMicrophoneStream()
        mixerRunning = false
        voiceQueue.clear()
        wakeMixer()
        synthExecutor.shutdownNow()
    }
}

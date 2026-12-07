package com.guitatuna.app.core

import com.guitatuna.app.data.SongItem
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

enum class StemKind {
    LEAD,
    GUITAR,
    BASS,
    DRUMS
}

data class SequencerEvent(
    val timeMs: Double,
    val stem: StemKind,
    val midis: List<Int>,
    val drumType: String = "",
    val upstroke: Boolean = false,
    val tech: String = "",
    val velocity: Double = 1.0,
    val isChuck: Boolean = false
)

data class TriggeredEvent(
    val sampleOffsetInBlock: Int,
    val event: SequencerEvent
)

/**
 * 48kHz 采样级四轨伴奏调度器（纯 Kotlin，零 Android 依赖）：
 * - 彻底取代 Compose delay(45L) 协程定时，在混音循环内按精确采样偏移触发全部四轨事件；
 * - 融合六线谱技法标签 (h/p/s/b/v/<>) 并自动补充民谣扫弦上挑与闷音切音律动；
 * - 全线程安全 (@Synchronized)，支持无缝 A-B 小节循环、实时变速、移调与单轨静音。
 */
class SongBackingSequencer {

    @Volatile
    var running: Boolean = false
        private set

    private var song: SongItem? = null
    private var timeline: List<SequencerEvent> = emptyList()
    private var cursorMs: Double = 0.0
    private var speed: Double = 1.0
    private var transpose: Int = 0
    private var beatsPerBar: Int = 4
    private var msPerBeat: Double = 750.0
    private var msPerBar: Double = 3000.0
    private var loopStartMs: Double = 0.0
    private var loopEndMs: Double = 8000.0
    private var mutedStems: Set<StemKind> = emptySet()

    @Synchronized
    fun start(
        song: SongItem,
        loopStartBar: Int,
        loopEndBar: Int,
        speed: Double,
        transpose: Int,
        mutedStems: Set<StemKind>
    ) {
        this.song = song
        this.beatsPerBar = song.beatsPerBar.coerceAtLeast(1)
        this.msPerBeat = 60000.0 / song.bpm.coerceAtLeast(40)
        this.msPerBar = this.msPerBeat * this.beatsPerBar
        this.timeline = buildTimeline(song)
        this.speed = speed.coerceIn(0.4, 1.5)
        this.transpose = transpose.coerceIn(-6, 6)
        this.mutedStems = mutedStems.toSet()

        val totalBars = song.tabMeasures.size.coerceAtLeast(1)
        val safeStart = loopStartBar.coerceIn(1, totalBars)
        val safeEnd = loopEndBar.coerceIn(safeStart, totalBars)
        this.loopStartMs = (safeStart - 1) * msPerBar
        this.loopEndMs = min(safeEnd * msPerBar, song.totalMs.coerceAtLeast(2000L).toDouble())
            .coerceAtLeast(this.loopStartMs + 500.0)
        this.cursorMs = this.loopStartMs
        this.running = true
    }

    @Synchronized
    fun updateParams(
        loopStartBar: Int,
        loopEndBar: Int,
        speed: Double,
        transpose: Int,
        mutedStems: Set<StemKind>
    ) {
        val s = song ?: return
        val totalBars = s.tabMeasures.size.coerceAtLeast(1)
        val safeStart = loopStartBar.coerceIn(1, totalBars)
        val safeEnd = loopEndBar.coerceIn(safeStart, totalBars)
        this.loopStartMs = (safeStart - 1) * msPerBar
        this.loopEndMs = min(safeEnd * msPerBar, s.totalMs.coerceAtLeast(2000L).toDouble())
            .coerceAtLeast(this.loopStartMs + 500.0)
        this.speed = speed.coerceIn(0.4, 1.5)
        this.transpose = transpose.coerceIn(-6, 6)
        this.mutedStems = mutedStems.toSet()
        if (cursorMs < loopStartMs || cursorMs >= loopEndMs) {
            cursorMs = loopStartMs
        }
    }

    @Synchronized
    fun stop() {
        running = false
    }

    @Synchronized
    fun getTranspose(): Int = transpose

    @Synchronized
    fun currentBar(): Int {
        if (msPerBar <= 0.0) return 1
        return (cursorMs / msPerBar).toInt() + 1
    }

    @Synchronized
    fun currentBeat(): Int {
        if (msPerBeat <= 0.0) return 1
        return ((cursorMs % msPerBar) / msPerBeat).toInt() + 1
    }

    @Synchronized
    fun currentRawChord(): String? {
        val s = song ?: return null
        val barIdx = (cursorMs / msPerBar).toInt()
        return s.tabMeasures.getOrNull(barIdx)?.events?.firstOrNull { !it.chord.isNullOrEmpty() }?.chord
    }

    @Synchronized
    fun getTimeline(): List<SequencerEvent> = timeline

    @Synchronized
    fun advanceBlock(blockFrames: Int, sampleRate: Int): List<TriggeredEvent> {
        if (!running || blockFrames <= 0 || sampleRate <= 0 || timeline.isEmpty()) {
            return emptyList()
        }
        val blockDurMs = (blockFrames * 1000.0 / sampleRate) * speed
        val loopSpan = max(1.0, loopEndMs - loopStartMs)
        val out = ArrayList<TriggeredEvent>()

        var remainingMs = blockDurMs
        var blockElapsedMs = 0.0

        while (remainingMs > 1e-6) {
            val segEnd = min(loopEndMs, cursorMs + remainingMs)
            val segDur = (segEnd - cursorMs).coerceAtLeast(0.0)

            for (ev in timeline) {
                if (ev.stem in mutedStems) continue
                if (ev.timeMs >= cursorMs - 1e-6 && ev.timeMs < segEnd - 1e-6) {
                    val deltaMs = blockElapsedMs + (ev.timeMs - cursorMs)
                    val offset = ((deltaMs / blockDurMs) * blockFrames).toInt().coerceIn(0, blockFrames - 1)
                    out.add(TriggeredEvent(offset, ev))
                }
            }

            blockElapsedMs += segDur
            remainingMs -= segDur
            cursorMs = segEnd
            if (cursorMs >= loopEndMs - 1e-6) {
                cursorMs = loopStartMs
                if (remainingMs > loopSpan) {
                    remainingMs %= loopSpan
                }
            }
        }

        return out
    }

    companion object {
        fun buildTimeline(song: SongItem): List<SequencerEvent> {
            val beatsPerBar = song.beatsPerBar.coerceAtLeast(1)
            val msPerBeat = 60000.0 / song.bpm.coerceAtLeast(40)
            val events = ArrayList<SequencerEvent>()

            // 1. 提取六线谱音符技法时间表，为 Lead 主旋律注入真实滑音/推弦/揉弦/击勾弦/泛音标记
            val techAnchors = ArrayList<Pair<Double, String>>()
            song.tabMeasures.forEachIndexed { mIdx, measure ->
                measure.events.forEach { ev ->
                    val evMs = (mIdx * beatsPerBar + (ev.beat - 1.0)) * msPerBeat
                    val tech = ev.notes.firstOrNull { it.tech.isNotEmpty() }?.tech.orEmpty()
                    if (tech.isNotEmpty()) {
                        techAnchors.add(evMs to tech)
                    }
                }
            }

            song.stems.lead.forEach { ev ->
                val matchedTech = techAnchors
                    .minByOrNull { abs(it.first - ev.ms) }
                    ?.takeIf { abs(it.first - ev.ms) <= 160.0 }
                    ?.second
                    .orEmpty()
                events.add(
                    SequencerEvent(
                        timeMs = ev.ms.toDouble(),
                        stem = StemKind.LEAD,
                        midis = ev.midis,
                        tech = matchedTech,
                        velocity = 1.0
                    )
                )
            }

            // 2. 吉他扫弦/分解轨：若曲库已包含 AI 编曲的精细律动（分解单音/upstroke/chuck）则直接还原，否则自动补全扫弦律动
            val guitarList = song.stems.guitar.sortedBy { it.ms }
            val hasPreArrangedGroove = guitarList.any { it.upstroke || it.isChuck || it.midis.size in 1..2 }
            if (hasPreArrangedGroove) {
                guitarList.forEach { ev ->
                    events.add(
                        SequencerEvent(
                            timeMs = ev.ms.toDouble(),
                            stem = StemKind.GUITAR,
                            midis = ev.midis,
                            upstroke = ev.upstroke,
                            velocity = ev.velocity,
                            isChuck = ev.isChuck
                        )
                    )
                }
            } else {
                guitarList.forEachIndexed { idx, ev ->
                    events.add(
                        SequencerEvent(
                            timeMs = ev.ms.toDouble(),
                            stem = StemKind.GUITAR,
                            midis = ev.midis,
                            upstroke = false,
                            velocity = ev.velocity
                        )
                    )
                    val nextMs = guitarList.getOrNull(idx + 1)?.ms?.toDouble() ?: song.totalMs.toDouble()
                    val gapMs = nextMs - ev.ms
                    if (gapMs >= msPerBeat * 1.85) {
                        // 第 2 拍补轻柔拍弦/闷音切音 (Chuck)
                        events.add(
                            SequencerEvent(
                                timeMs = ev.ms + msPerBeat,
                                stem = StemKind.GUITAR,
                                midis = emptyList(),
                                velocity = 0.48,
                                isChuck = true
                            )
                        )
                    }
                    if (gapMs >= msPerBeat * 2.3) {
                        // 2.5 拍补轻快上挑扫弦
                        events.add(
                            SequencerEvent(
                                timeMs = ev.ms + msPerBeat * 1.5,
                                stem = StemKind.GUITAR,
                                midis = ev.midis,
                                upstroke = true,
                                velocity = 0.68
                            )
                        )
                    }
                }
            }

            song.stems.bass.forEach { ev ->
                events.add(
                    SequencerEvent(
                        timeMs = ev.ms.toDouble(),
                        stem = StemKind.BASS,
                        midis = listOf(ev.midi),
                        velocity = ev.velocity
                    )
                )
            }

            song.stems.drums.forEach { ev ->
                events.add(
                    SequencerEvent(
                        timeMs = ev.ms.toDouble(),
                        stem = StemKind.DRUMS,
                        midis = emptyList(),
                        drumType = ev.type,
                        velocity = ev.velocity
                    )
                )
            }

            events.sortBy { it.timeMs }
            return events
        }
    }
}

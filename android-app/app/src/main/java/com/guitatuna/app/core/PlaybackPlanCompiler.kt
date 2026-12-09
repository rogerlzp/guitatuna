package com.guitatuna.app.core

import com.guitatuna.app.data.CatalogRepository
import com.guitatuna.app.data.SongItem
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * 将 [SongItem] 编译为 C++ AudioEngineCore 可直接零分配调度的 `GPL1` 二进制播放计划。
 * 协议对齐 `EngineTypes.h`:
 * - 32-byte Gpl1Header (Magic = 0x314C5047 "GPL1", PPQ = 960)
 * - N x 16-byte EventRecord (按 tick 升序)
 */
object PlaybackPlanCompiler {

    const val GPL1_MAGIC = 0x314C5047
    const val DEFAULT_PPQ = 960
    const val HEADER_BYTES = 32
    const val RECORD_BYTES = 16
    const val MAX_PLAN_EVENTS = 16384
    // Mirrors AudioEngineCore.cpp:551 (`rawDur = durationTicks * secPerTick * 1.06`)
    private const val ENGINE_DURATION_STRETCH = 1.06

    data class CompiledSongPlan(
        val gpl1Bytes: ByteArray,
        val eventCount: Int,
        val barChords: List<String?>,
        val ppq: Int = DEFAULT_PPQ
    )

    private data class RawEvent(
        val tick: Int,
        val durationTicks: Int,
        val stem: Int,
        val stringChannel: Int,
        val midiNote: Int,
        val velocity: Int,
        val articulation: Int,
        val drumType: Int,
        val panQ7: Int,
        val flags: Int
    )

    private fun mapTech(tech: String): Int = when (tech.trim().lowercase()) {
        "s" -> 3          // SLIDE
        "b" -> 4          // BEND
        "v" -> 5          // VIBRATO
        "h", "p" -> 6     // HAMMER_PULL
        "<>" -> 7         // HARMONIC
        "pm", "m" -> 8    // PALM_MUTE
        else -> 0
    }

    private fun mapDrumType(type: String): Int = when (type.trim().lowercase()) {
        "kick" -> 1
        "snare" -> 2
        "hihat", "closed_hihat" -> 3
        "rim", "crossstick" -> 4
        "accent" -> 5
        "click" -> 6
        "chuck" -> 7
        "chime" -> 8
        "open_hihat", "openhat" -> 9
        "crash" -> 10
        "ride" -> 11
        else -> 3
    }

    private fun msToTick(ms: Double, bpm: Int, ppq: Int): Int {
        val ticksPerMs = (bpm.toDouble() * ppq.toDouble()) / 60000.0
        return max(0, (ms * ticksPerMs).roundToInt())
    }

    fun compile(
        song: SongItem,
        chordChromaMap: Map<String, DoubleArray> = CatalogRepository.cachedChordChromaMap
    ): CompiledSongPlan {
        val bpm = song.bpm.coerceIn(40, 240)
        val beatsPerBar = song.beatsPerBar.coerceAtLeast(1)
        val totalBars = song.tabMeasures.size.coerceAtLeast(1)
        val msPerBeat = 60000.0 / bpm
        val ppq = DEFAULT_PPQ
        val ticksPerBar = beatsPerBar * ppq
        val totalTicks = max(totalBars * ticksPerBar, msToTick(song.totalMs.toDouble(), bpm, ppq))

        if (!ScoreTrustPolicy.canPlayMultiTrackBacking(song)) {
            val emptyBuf = ByteBuffer.allocate(HEADER_BYTES).order(ByteOrder.LITTLE_ENDIAN)
            emptyBuf.putInt(GPL1_MAGIC)
            emptyBuf.putShort(1)
            emptyBuf.putShort(ppq.toShort())
            emptyBuf.putShort(bpm.toShort())
            emptyBuf.putShort(beatsPerBar.toShort())
            emptyBuf.putInt(totalBars)
            emptyBuf.putInt(totalTicks)
            emptyBuf.putInt(0)
            emptyBuf.putInt(0)
            emptyBuf.putInt(totalTicks)
            return CompiledSongPlan(
                gpl1Bytes = emptyBuf.array(),
                eventCount = 0,
                barChords = emptyList(),
                ppq = ppq
            )
        }

        val events = ArrayList<RawEvent>(256)

        // 1. Extract technique anchors from tab measures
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

        val preferNylonFlag = if (song.preferNylon) 1 else 0
        val guitarList = song.stems.guitar.sortedBy { it.ms }

        // Collect chord-change ticks & pitch-class sets for harmony-aware let-ring
        val chordChanges = ArrayList<Pair<Int, String>>(32)
        var prevChord: String? = null
        song.tabMeasures.forEachIndexed { mIdx, measure ->
            measure.events.forEach { ev ->
                val ch = ev.chord
                if (!ch.isNullOrEmpty() && ch != prevChord) {
                    val chTick = msToTick((mIdx * beatsPerBar + (ev.beat - 1.0)) * msPerBeat, bpm, ppq)
                    chordChanges.add(chTick to ch)
                    prevChord = ch
                }
            }
        }
        chordChanges.add(totalTicks to "")

        val chordChangePcs: List<Pair<Int, Set<Int>>> = chordChanges.map { (chTick, chSym) ->
            val chroma = if (chSym.isNotEmpty()) chordChromaMap[chSym] else null
            val pcs = if (chroma != null && chroma.size == 12 && chroma.any { it > 0.01 }) {
                (0 until 12).filter { chroma[it] > 0.01 }.toSet()
            } else if (chSym.isNotEmpty()) {
                guitarList
                    .filter { ev ->
                        !ev.isChuck &&
                            msToTick(ev.ms.toDouble(), bpm, ppq) in chTick until (chTick + ppq)
                    }
                    .flatMap { it.midis }
                    .map { ((it % 12) + 12) % 12 }
                    .toSet()
            } else {
                emptySet()
            }
            chTick to pcs
        }

        val guardTicks = msToTick(40.0, bpm, ppq)
        val tail25Ticks = msToTick(25.0, bpm, ppq)
        fun encodeDurationTicks(targetTicks: Int): Int {
            return max(ppq / 10, (targetTicks.toDouble() / ENGINE_DURATION_STRETCH).roundToInt())
        }

        fun clampGuitarLetRingDurationTicks(startTick: Int, rawTicks: Int, midiNote: Int): Int {
            val pc = ((midiNote % 12) + 12) % 12
            var desiredEnd = startTick + rawTicks
            val firstIdx = chordChangePcs.indexOfFirst { it.first > startTick + guardTicks }
            if (firstIdx >= 0) {
                var crossed = 0
                for (idx in firstIdx until chordChangePcs.size) {
                    val (cTick, pcs) = chordChangePcs[idx]
                    if (cTick >= desiredEnd) break
                    if (pcs.isNotEmpty() && pc in pcs && crossed < 2 && idx < chordChangePcs.lastIndex) {
                        crossed += 1
                    } else {
                        desiredEnd = min(desiredEnd, cTick + tail25Ticks)
                        break
                    }
                }
            }
            return encodeDurationTicks(max(ppq / 10, desiredEnd - startTick))
        }

        fun clampBassDurationTicks(startTick: Int, rawTicks: Int): Int {
            val nextChg = chordChangePcs.firstOrNull { it.first > startTick + guardTicks }?.first ?: totalTicks
            val targetTicks = min(rawTicks, max(ppq / 10, nextChg - startTick))
            return encodeDurationTicks(targetTicks)
        }

        // 2. Lead stem (monophonic solo uses channel 8 so HAMMER_PULL legatoTo() triggers reliably)
        song.stems.lead.forEach { ev ->
            val matchedTech = techAnchors
                .minByOrNull { abs(it.first - ev.ms) }
                ?.takeIf { abs(it.first - ev.ms) <= 160.0 }
                ?.second
                .orEmpty()
            val art = mapTech(matchedTech)
            val tick = msToTick(ev.ms.toDouble(), bpm, ppq)
            val leadDurTicks = if (ev.durMs > 0L) {
                msToTick(ev.durMs.toDouble(), bpm, ppq).coerceAtLeast(ppq / 4)
            } else {
                ppq
            }
            val leadVel = (ev.velocity.coerceIn(0.2, 1.0) * 120.0).roundToInt().coerceIn(30, 127)
            ev.midis.forEachIndexed { idx, midi ->
                events.add(
                    RawEvent(
                        tick = tick,
                        durationTicks = leadDurTicks,
                        stem = 0, // LEAD
                        stringChannel = if (ev.midis.size == 1) 8 else 8 + (idx and 3),
                        midiNote = midi.coerceIn(0, 127),
                        velocity = leadVel,
                        articulation = art,
                        drumType = 0,
                        panQ7 = 13, // +0.10 centered singing presence
                        flags = preferNylonFlag
                    )
                )
            }
        }

        // 3. Guitar stem: support pre-arranged rich groove (arpeggio/upstroke/chuck) OR legacy strum enrichment
        val hasPreArrangedGroove = guitarList.any { it.upstroke || it.isChuck || it.midis.size in 1..2 }
        if (hasPreArrangedGroove) {
            var prevMultiChord: String? = null
            var prevMultiMs: Long = -1000L
            guitarList.forEach { ev ->
                val baseTick = msToTick(ev.ms.toDouble(), bpm, ppq)
                val baseVel = (ev.velocity.coerceIn(0.2, 1.0) * 124.0).roundToInt().coerceIn(28, 127)
                if (ev.isChuck) {
                    events.add(
                        RawEvent(
                            tick = baseTick,
                            durationTicks = ppq / 4,
                            stem = 1,
                            stringChannel = 0,
                            midiNote = 0,
                            velocity = baseVel,
                            articulation = 2, // CHUCK
                            drumType = 7,
                            panQ7 = -10,
                            flags = 0
                        )
                    )
                } else if (ev.midis.size == 1) {
                    val m = ev.midis[0].coerceIn(0, 127)
                    val strCh = when {
                        m < 45 -> 6
                        m < 50 -> 5
                        m < 55 -> 4
                        m < 59 -> 3
                        m < 64 -> 2
                        else -> 1
                    }
                    val pan = ((-0.50f + (6 - strCh) * 0.184f).coerceIn(-0.50f, 0.42f) * 127f).roundToInt()
                    val durTicks = if (ev.durMs > 0L) {
                        clampGuitarLetRingDurationTicks(baseTick, msToTick(ev.durMs.toDouble(), bpm, ppq).coerceAtLeast(ppq / 4), m)
                    } else {
                        clampGuitarLetRingDurationTicks(baseTick, (ppq * 1.5).roundToInt(), m)
                    }
                    events.add(
                        RawEvent(
                            tick = baseTick,
                            durationTicks = durTicks,
                            stem = 1,
                            stringChannel = strCh,
                            midiNote = m,
                            velocity = baseVel,
                            articulation = if (ev.upstroke) 1 else 0,
                            drumType = 0,
                            panQ7 = pan,
                            flags = preferNylonFlag
                        )
                    )
                } else {
                    val sorted = ev.midis.sorted()
                    val notes = if (ev.upstroke) sorted.takeLast(min(4, sorted.size)).reversed() else sorted
                    val isShortMuted = (ev.durMs in 1L..175L) || (ev.upstroke && ev.velocity < 0.58)
                    if (ev.chord.isNotEmpty() && prevMultiChord != null && ev.chord != prevMultiChord && (ev.ms - prevMultiMs) >= 140L) {
                        events.add(
                            RawEvent(
                                tick = max(0, baseTick - msToTick(48.0, bpm, ppq)),
                                durationTicks = msToTick(95.0, bpm, ppq),
                                stem = 1,
                                stringChannel = 0,
                                midiNote = sorted.firstOrNull()?.coerceIn(40, 74) ?: 45,
                                velocity = 26,
                                articulation = 9, // FRET_NOISE
                                drumType = 0,
                                panQ7 = -16,
                                flags = preferNylonFlag
                            )
                        )
                    }
                    if (ev.chord.isNotEmpty()) {
                        prevMultiChord = ev.chord
                        prevMultiMs = ev.ms
                    }
                    var accTicks = 0
                    val rawChordTicks = if (ev.durMs > 0L) {
                        msToTick(ev.durMs.toDouble(), bpm, ppq).coerceAtLeast(msToTick(65.0, bpm, ppq))
                    } else if (ev.upstroke) {
                        ppq
                    } else {
                        ppq * 2
                    }
                    val chordArt = if (isShortMuted) 8 else if (ev.upstroke) 1 else 0
                    val deltaMs = when ((baseTick / 240) % 3) {
                        0 -> -1.2
                        1 -> 0.0
                        else -> 1.4
                    }
                    notes.forEachIndexed { sIdx, midi ->
                        val strCh = if (ev.upstroke) (sIdx + 1).coerceIn(1, 6) else (6 - sIdx).coerceIn(1, 6)
                        val pan = ((-0.50f + (6 - strCh) * 0.184f).coerceIn(-0.50f, 0.42f) * 127f).roundToInt()
                        val noteVel = if (ev.upstroke) {
                            (baseVel * (0.94 - sIdx * 0.05)).roundToInt().coerceIn(28, 127)
                        } else {
                            val curve = if (sIdx == 0) 1.02 else if (sIdx == notes.lastIndex) 0.86 else 0.94
                            (baseVel * curve).roundToInt().coerceIn(28, 127)
                        }
                        val noteTick = baseTick + accTicks
                        events.add(
                            RawEvent(
                                tick = noteTick,
                                durationTicks = clampGuitarLetRingDurationTicks(noteTick, rawChordTicks, midi.coerceIn(0, 127)),
                                stem = 1,
                                stringChannel = strCh,
                                midiNote = midi.coerceIn(0, 127),
                                velocity = noteVel,
                                articulation = chordArt,
                                drumType = 0,
                                panQ7 = pan,
                                flags = preferNylonFlag
                            )
                        )
                        val stepMs = if (ev.upstroke) {
                            (8.5 + deltaMs * 0.5).coerceIn(6.5, 11.5)
                        } else {
                            max(8.5, 15.5 + deltaMs - sIdx * 1.1)
                        }
                        accTicks += msToTick(stepMs, bpm, ppq)
                    }
                }
            }
        } else {
            guitarList.forEachIndexed { idx, ev ->
                val sorted = ev.midis.sorted()
                var accTicks = 0
                val baseTick = msToTick(ev.ms.toDouble(), bpm, ppq)
                sorted.forEachIndexed { sIdx, midi ->
                    val strCh = (6 - sIdx).coerceIn(1, 6)
                    val pan = ((-0.50f + (6 - strCh) * 0.184f).coerceIn(-0.50f, 0.42f) * 127f).roundToInt()
                    val noteTick = baseTick + accTicks
                    events.add(
                        RawEvent(
                            tick = noteTick,
                            durationTicks = clampGuitarLetRingDurationTicks(noteTick, ppq * 2, midi.coerceIn(0, 127)),
                            stem = 1, // GUITAR
                            stringChannel = strCh,
                            midiNote = midi.coerceIn(0, 127),
                            velocity = if (sIdx == 0) 118 else if (sIdx == sorted.lastIndex) 98 else 108,
                            articulation = 0,
                            drumType = 0,
                            panQ7 = pan,
                            flags = 0
                        )
                    )
                    val stepMs = max(10.0, 18.0 - sIdx * 1.4)
                    accTicks += msToTick(stepMs, bpm, ppq)
                }

                val nextMs = guitarList.getOrNull(idx + 1)?.ms?.toDouble() ?: song.totalMs.toDouble()
                val gapMs = nextMs - ev.ms
                if (gapMs >= msPerBeat * 1.85) {
                    events.add(
                        RawEvent(
                            tick = msToTick(ev.ms + msPerBeat, bpm, ppq),
                            durationTicks = ppq / 4,
                            stem = 1,
                            stringChannel = 0,
                            midiNote = 0,
                            velocity = 84,
                            articulation = 2, // CHUCK
                            drumType = 7,
                            panQ7 = -10,
                            flags = 0
                        )
                    )
                }
                if (gapMs >= msPerBeat * 2.3) {
                    val upNotes = sorted.takeLast(min(4, sorted.size)).reversed()
                    var upAccTicks = 0
                    val upBaseTick = msToTick(ev.ms + msPerBeat * 1.5, bpm, ppq)
                    upNotes.forEachIndexed { uIdx, midi ->
                        val strCh = (uIdx + 1).coerceIn(1, 6)
                        val pan = ((-0.50f + (6 - strCh) * 0.184f).coerceIn(-0.50f, 0.42f) * 127f).roundToInt()
                        val uTick = upBaseTick + upAccTicks
                        events.add(
                            RawEvent(
                                tick = uTick,
                                durationTicks = clampGuitarLetRingDurationTicks(uTick, ppq, midi.coerceIn(0, 127)),
                                stem = 1,
                                stringChannel = strCh,
                                midiNote = midi.coerceIn(0, 127),
                                velocity = (88 - uIdx * 4).coerceIn(48, 110),
                                articulation = 1, // UPSTROKE
                                drumType = 0,
                                panQ7 = pan,
                                flags = 0
                            )
                        )
                        upAccTicks += msToTick(10.0, bpm, ppq)
                    }
                }
            }
        }

        // 4. Bass stem (honor chord-clamped durMs)
        song.stems.bass.forEach { ev ->
            val bTick = msToTick(ev.ms.toDouble(), bpm, ppq)
            val rawBassTicks = if (ev.durMs > 0L) {
                msToTick(ev.durMs.toDouble(), bpm, ppq).coerceAtLeast(ppq / 4)
            } else {
                ppq * 2
            }
            val bassVel = (ev.velocity.coerceIn(0.2, 1.0) * 124.0).roundToInt().coerceIn(30, 127)
            events.add(
                RawEvent(
                    tick = bTick,
                    durationTicks = clampBassDurationTicks(bTick, rawBassTicks),
                    stem = 2, // BASS
                    stringChannel = 7,
                    midiNote = ev.midi.coerceIn(0, 127),
                    velocity = bassVel,
                    articulation = 0,
                    drumType = 0,
                    panQ7 = 0,
                    flags = 0
                )
            )
        }

        // 5. Drums stem (wide overhead stereo kit stage)
        song.stems.drums.forEach { ev ->
            val pan = when (ev.type.trim().lowercase()) {
                "hihat", "closed_hihat" -> 54
                "open_hihat", "openhat" -> 64
                "ride" -> 72
                "crash" -> -64
                "snare" -> -18
                "rim", "crossstick" -> -34
                else -> 0
            }
            val drumVel = (ev.velocity.coerceIn(0.2, 1.0) * 124.0).roundToInt().coerceIn(30, 127)
            events.add(
                RawEvent(
                    tick = msToTick(ev.ms.toDouble(), bpm, ppq),
                    durationTicks = ppq / 4,
                    stem = 3, // DRUMS
                    stringChannel = 0,
                    midiNote = 0,
                    velocity = drumVel,
                    articulation = 0,
                    drumType = mapDrumType(ev.type),
                    panQ7 = pan,
                    flags = 0
                )
            )
        }

        events.sortBy { it.tick }
        val bounded = if (events.size > MAX_PLAN_EVENTS) events.subList(0, MAX_PLAN_EVENTS) else events

        val buf = ByteBuffer.allocate(HEADER_BYTES + bounded.size * RECORD_BYTES)
            .order(ByteOrder.LITTLE_ENDIAN)

        // 32-byte Gpl1Header
        buf.putInt(GPL1_MAGIC)
        buf.putShort(1)
        buf.putShort(ppq.toShort())
        buf.putShort(bpm.toShort())
        buf.putShort(beatsPerBar.toShort())
        buf.putInt(totalBars)
        buf.putInt(totalTicks)
        buf.putInt(bounded.size)
        buf.putInt(0)
        buf.putInt(totalTicks)

        // 16-byte EventRecord list
        for (ev in bounded) {
            buf.putInt(ev.tick)
            buf.putInt(ev.durationTicks)
            buf.put(ev.stem.toByte())
            buf.put(ev.stringChannel.toByte())
            buf.put(ev.midiNote.toByte())
            buf.put(ev.velocity.toByte())
            buf.put(ev.articulation.toByte())
            buf.put(ev.drumType.toByte())
            buf.put(ev.panQ7.toByte())
            buf.put(ev.flags.toByte())
        }

        val barChords = (0 until totalBars).map { barIdx ->
            song.tabMeasures.getOrNull(barIdx)?.events?.firstOrNull { !it.chord.isNullOrEmpty() }?.chord
        }

        return CompiledSongPlan(
            gpl1Bytes = buf.array(),
            eventCount = bounded.size,
            barChords = barChords,
            ppq = ppq
        )
    }

    fun muteMaskFromStems(mutedStems: Set<StemKind>): Int {
        var mask = 0
        if (StemKind.LEAD in mutedStems) mask = mask or (1 shl 0)
        if (StemKind.GUITAR in mutedStems) mask = mask or (1 shl 1)
        if (StemKind.BASS in mutedStems) mask = mask or (1 shl 2)
        if (StemKind.DRUMS in mutedStems) mask = mask or (1 shl 3)
        return mask
    }
}

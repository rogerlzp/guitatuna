package com.guitatuna.app.core

import com.guitatuna.app.data.SongItem
import java.io.File
import java.io.RandomAccessFile
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Targeted 2-bar drill recommendation derived from a recorded practice take's judge timeline.
 */
data class MissedBarDrillPlan(
    val loopStartBar: Int,
    val loopEndBar: Int,
    val missedBars: List<Int>,
    val initialSpeed: Double = 0.70,
    val targetSpeed: Double = 1.00,
    val focusChords: List<String> = emptyList()
)

/**
 * Pure Kotlin practice controller helpers (zero Compose/Android UI dependencies) extracted
 * from SongDetailScreen so tempo ramping, missed-bar diagnostics, waveform envelopes, and
 * score-informed MIDI extraction are deterministic and unit-testable.
 */
object SongPracticeController {

    /**
     * Picks the highest-error 2-bar window from recorded judge markers.
     * Error weight: +3 for missed chord, +1 for matched but non-PERFECT timing.
     */
    fun planMissedBarRamp(markers: List<RecordedJudgeMarker>, totalBars: Int): MissedBarDrillPlan? {
        if (markers.isEmpty()) return null
        val safeTotal = totalBars.coerceAtLeast(1)
        val barWeights = IntArray(safeTotal + 1)
        val errorBars = LinkedHashSet<Int>()

        for (m in markers) {
            val bar = m.bar.coerceIn(1, safeTotal)
            val w = when {
                !m.matched -> 3
                !m.timingTag.equals("PERFECT", ignoreCase = true) -> 1
                else -> 0
            }
            if (w > 0) {
                barWeights[bar] += w
                errorBars.add(bar)
            }
        }
        val totalWeight = barWeights.sum()
        if (totalWeight <= 0) return null

        var bestStart = 1
        var bestEnd = if (safeTotal >= 2) 2 else 1
        var bestScore = -1
        if (safeTotal >= 2) {
            for (s in 1 until safeTotal) {
                val e = s + 1
                val score = barWeights[s] + barWeights[e]
                if (score > bestScore) {
                    bestScore = score
                    bestStart = s
                    bestEnd = e
                }
            }
        }

        val missedInWindow = errorBars.filter { it in bestStart..bestEnd }.sorted()
        val finalMissed = if (missedInWindow.isNotEmpty()) missedInWindow else errorBars.sorted()
        val focusChords = markers
            .asSequence()
            .filter { it.bar.coerceIn(1, safeTotal) in bestStart..bestEnd && it.targetChord.isNotBlank() }
            .map { it.targetChord }
            .distinct()
            .toList()

        return MissedBarDrillPlan(
            loopStartBar = bestStart,
            loopEndBar = bestEnd,
            missedBars = finalMissed,
            initialSpeed = 0.70,
            targetSpeed = 1.00,
            focusChords = focusChords
        )
    }

    /**
     * Progressive Auto-Tempo ramp for targeted missed-bar drills:
     * - Accuracy >= 85% increments cleanLoopsStreak; reaching requiredStreak (default 3)
     *   advances speed by stepDelta (default +0.10, capped at 1.00).
     * - Accuracy < 60% steps speed down by stepDelta (floored at 0.60) and resets streak.
     * - Middle band resets streak while holding current speed steady.
     */
    fun evaluateProgressiveRampLoop(
        state: AutoTempoState,
        loopAccuracy: Double,
        requiredStreak: Int = 3,
        stepDelta: Double = 0.10
    ): AutoTempoState {
        if (!state.enabled) return state
        val req = requiredStreak.coerceAtLeast(1)
        val delta = stepDelta.coerceIn(0.05, 0.25)
        return when {
            loopAccuracy >= 0.85 -> {
                val nextStreak = state.cleanLoopsStreak + 1
                if (nextStreak >= req) {
                    val nextSpd = (((state.currentSpeed + delta) * 100.0).roundToInt() / 100.0).coerceAtMost(1.00)
                    val atTarget = nextSpd >= 0.999
                    val msg = if (nextSpd > state.currentSpeed + 0.005) {
                        "🚀 ${req}/${req} clean! ${(nextSpd * 100).roundToInt()}%"
                    } else {
                        "🏆 100%"
                    }
                    state.copy(
                        currentSpeed = nextSpd,
                        cleanLoopsStreak = if (atTarget && nextSpd <= state.currentSpeed + 0.005) nextStreak else 0,
                        lastAdjustmentMessage = msg
                    )
                } else {
                    state.copy(
                        cleanLoopsStreak = nextStreak,
                        lastAdjustmentMessage = "${nextStreak}/${req} @ ${(state.currentSpeed * 100).roundToInt()}%"
                    )
                }
            }
            loopAccuracy < 0.60 -> {
                val nextSpd = (((state.currentSpeed - delta) * 100.0).roundToInt() / 100.0).coerceAtLeast(0.60)
                state.copy(
                    currentSpeed = nextSpd,
                    cleanLoopsStreak = 0,
                    lastAdjustmentMessage = "🐢 ${(nextSpd * 100).roundToInt()}%"
                )
            }
            else -> {
                state.copy(
                    cleanLoopsStreak = 0,
                    lastAdjustmentMessage = "${(state.currentSpeed * 100).roundToInt()}%"
                )
            }
        }
    }

    /**
     * Streams a PCM16 RIFF WAV file from byte offset 44 in small chunks to compute a normalized
     * RMS amplitude envelope in [0f, 1f] without loading the full recording into memory.
     */
    fun computeWavRmsEnvelope(wavFile: File, bucketCount: Int = 32): FloatArray {
        val safeBuckets = bucketCount.coerceIn(4, 128)
        val out = FloatArray(safeBuckets)
        if (!wavFile.isFile) return out
        val totalLen = wavFile.length()
        if (totalLen <= 44L) return out

        val pcmBytes = totalLen - 44L
        val totalSamples = pcmBytes / 2L
        if (totalSamples <= 0L) return out

        val sqSums = DoubleArray(safeBuckets)
        val counts = LongArray(safeBuckets)
        val buf = ByteArray(4096)
        var sampleIdx = 0L

        runCatching {
            RandomAccessFile(wavFile, "r").use { raf ->
                raf.seek(44L)
                while (true) {
                    val read = raf.read(buf)
                    if (read < 2) break
                    val usable = read and 1.inv()
                    var i = 0
                    while (i < usable) {
                        val lo = buf[i].toInt() and 0xFF
                        val hi = buf[i + 1].toInt()
                        val s = ((hi shl 8) or lo).toShort() / 32768.0
                        val b = ((sampleIdx * safeBuckets) / totalSamples).toInt().coerceIn(0, safeBuckets - 1)
                        sqSums[b] += s * s
                        counts[b]++
                        sampleIdx++
                        i += 2
                    }
                }
            }
        }

        var maxRms = 1e-6
        val rmsVals = DoubleArray(safeBuckets)
        for (b in 0 until safeBuckets) {
            val r = if (counts[b] > 0L) sqrt(sqSums[b] / counts[b]) else 0.0
            rmsVals[b] = r
            if (r > maxRms) maxRms = r
        }
        for (b in 0 until safeBuckets) {
            out[b] = (rmsVals[b] / maxRms).toFloat().coerceIn(0f, 1f)
        }
        return out
    }

    /**
     * Extracts sorted distinct sounding MIDI pitches for a 1-based bar in a SongItem.
     */
    fun extractBarExpectedMidis(
        song: SongItem,
        barNumber: Int,
        tuningMidisHighToLow: List<Int> = listOf(64, 59, 55, 50, 45, 40),
        transposeSemitones: Int = 0
    ): IntArray {
        val measure = song.tabMeasures.getOrNull(barNumber - 1) ?: return IntArray(0)
        val midis = LinkedHashSet<Int>()
        for (ev in measure.events) {
            for (note in ev.notes) {
                val open = tuningMidisHighToLow.getOrElse(note.stringNum - 1) { 64 }
                midis.add((open + note.fret + transposeSemitones).coerceIn(0, 127))
            }
        }
        return midis.sorted().toIntArray()
    }
}

package com.daishu.makamtuner.core

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

data class MicrotonalTarget(
    val id: Int,
    val label: String,
    val subLabel: String,
    val targetHz: Double,
    val toleranceCents: Double = 4.0,
    val centOffsetFrom12Tet: Double = 0.0,
    val isThinSteel: Boolean = false,
    val hasOctaveBamString: Boolean = false,
    val referenceMode: MakamIntonationMode = MakamIntonationMode.THEORY_GRID,
    val referenceAdjustmentCents: Double = 0.0
)

data class MicrotonalPitchResult(
    val silent: Boolean,
    val detectedHz: Double,
    val targetHz: Double,
    val clarity: Double,
    val rms: Double,
    val matchedId: Int,
    val matchedLabel: String,
    val matchedSubLabel: String,
    val rawCents: Double,
    val clampedCents: Int,
    val commaOffsetFrom12Tet: Double,
    val inTune: Boolean,
    val isLocked: Boolean,
    val stabilityPct: Int
)

/**
 * Continuous-frequency McLeod Pitch Method (NSDF) microtonal engine (pure JVM).
 *
 * Unlike 12-TET tuners that round frequencies to integer MIDI notes and reject < 1.5 semitone steps,
 * this engine matches directly against explicit microtonal Hz targets (53-TET Holdrian comma /
 * 24-TET quarter-tone) and adapts smoothly to quarter-tone & comma steps.
 */
class MicrotonalPitchEngine(
    private val sampleRate: Int = 22050,
    private val frameSize: Int = 2048,
    private val hopSize: Int = 512
) {
    private val ring = FloatArray(frameSize)
    private var ringFill = 0
    private var hopCounter = 0

    private val workFrame = FloatArray(frameSize)
    private val nsdfBuffer = FloatArray(frameSize)

    private val medianBuf = DoubleArray(5)
    private var medianCount = 0
    private var medianPos = 0

    private val historyCents = IntArray(40)
    private var historyCount = 0
    private var historyPos = 0

    private var smoothedHz = 0.0
    private var pendingOctaveHz = 0.0
    private var pendingOctaveFrames = 0
    private var pendingStepHz = 0.0
    private var pendingStepFrames = 0

    private var activeMatchedId = -1
    private var pendingSwitchId = -1
    private var pendingSwitchFrames = 0
    private var lockCounter = 0
    private var silentFrameStreak = 0
    private var onsetFramesSkipped = 0
    private val onsetSkipFrames = 3

    @Synchronized
    fun reset() {
        ringFill = 0
        hopCounter = 0
        smoothedHz = 0.0
        pendingOctaveFrames = 0
        pendingStepFrames = 0
        medianCount = 0
        medianPos = 0
        historyCount = 0
        historyPos = 0
        activeMatchedId = -1
        pendingSwitchId = -1
        pendingSwitchFrames = 0
        lockCounter = 0
        silentFrameStreak = 0
        onsetFramesSkipped = 0
    }

    @Synchronized
    fun pushPcm16(
        pcm: ShortArray,
        length: Int,
        targets: List<MicrotonalTarget>,
        lockedTargetId: Int? = null
    ): MicrotonalPitchResult? {
        var lastOut: MicrotonalPitchResult? = null
        val n = min(length, pcm.size)
        for (i in 0 until n) {
            val s = pcm[i] / 32768.0f
            if (ringFill < frameSize) {
                ring[ringFill++] = s
            } else {
                System.arraycopy(ring, 1, ring, 0, frameSize - 1)
                ring[frameSize - 1] = s
            }
            hopCounter++
            if (ringFill == frameSize && hopCounter >= hopSize) {
                hopCounter = 0
                lastOut = analyzeWindow(targets, lockedTargetId)
            }
        }
        return lastOut
    }

    private fun analyzeWindow(
        targets: List<MicrotonalTarget>,
        lockedTargetId: Int?
    ): MicrotonalPitchResult {
        var mean = 0.0
        for (i in 0 until frameSize) {
            mean += ring[i].toDouble()
        }
        mean /= frameSize
        val minDetectHz = if (targets.any { it.targetHz < 62.0 }) 45.0 else 58.0
        val hpCutoffHz = if (minDetectHz >= 58.0) 55.0 else 38.0
        val hpAlpha = 1.0 / (1.0 + 2.0 * PI * hpCutoffHz / sampleRate)
        var prevX = ring[0].toDouble() - mean
        var prevY = 0.0
        var sumSq = 0.0
        for (i in 0 until frameSize) {
            val x = ring[i].toDouble() - mean
            sumSq += x * x
            val y = if (i == 0) 0.0 else hpAlpha * (prevY + x - prevX)
            prevX = x
            prevY = y
            workFrame[i] = y.toFloat()
        }
        val rms = sqrt(sumSq / frameSize)
        if (rms < 0.008) {
            silentFrameStreak++
            if (silentFrameStreak >= 4) {
                smoothedHz = 0.0
                medianCount = 0
                lockCounter = 0
                onsetFramesSkipped = 0
                activeMatchedId = -1
                pendingSwitchId = -1
                pendingSwitchFrames = 0
            }
            return MicrotonalPitchResult(
                silent = true,
                detectedHz = 0.0,
                targetHz = 0.0,
                clarity = 0.0,
                rms = rms,
                matchedId = -1,
                matchedLabel = "--",
                matchedSubLabel = "",
                rawCents = 0.0,
                clampedCents = 0,
                commaOffsetFrom12Tet = 0.0,
                inTune = false,
                isLocked = false,
                stabilityPct = 0
            )
        }
        silentFrameStreak = 0
        if (onsetFramesSkipped < onsetSkipFrames) {
            onsetFramesSkipped++
            return silentFallback(rms, 0.0)
        }

        val tauMin = max(14, sampleRate / 1200) // up to 1200 Hz
        val tauMax = min(frameSize - 2, (sampleRate / minDetectHz).toInt()) // exclude 50Hz mains hum for Oud/Bağlama (>=62Hz)

        var seenNegative = false
        var globalMax = 0f
        var peakTau = -1
        val nsdfStart = 256 // skip ~11ms 1-pole HPF settling edge to eliminate low-note bias
        for (tau in tauMin..tauMax) {
            var acf = 0.0
            var m = 0.0
            val limit = frameSize - tau
            for (j in nsdfStart until limit) {
                val a = workFrame[j].toDouble()
                val b = workFrame[j + tau].toDouble()
                acf += a * b
                m += a * a + b * b
            }
            val nsdf = if (m > 1e-9) (2.0 * acf / m).toFloat() else 0f
            nsdfBuffer[tau] = nsdf
            if (!seenNegative) {
                if (nsdf <= 0f) seenNegative = true
            } else if (nsdf > globalMax) {
                globalMax = nsdf
                peakTau = tau
            }
        }

        if (globalMax < 0.42f || peakTau < 0) {
            return silentFallback(rms, globalMax.toDouble())
        }

        // First significant peak (after initial zero-crossing) above 0.88 * globalMax
        val thresh = globalMax * 0.88f
        var chosenTau = peakTau
        var passedZero = false
        var inPos = false
        var localMax = -1f
        var localTau = -1
        for (tau in tauMin..tauMax) {
            val v = nsdfBuffer[tau]
            if (!passedZero) {
                if (v <= 0f) passedZero = true
                continue
            }
            if (v > 0f) {
                inPos = true
                if (v > localMax) {
                    localMax = v
                    localTau = tau
                }
            } else if (inPos) {
                if (localMax >= thresh && localTau > 0) {
                    chosenTau = localTau
                    break
                }
                inPos = false
                localMax = -1f
                localTau = -1
            }
        }

        // Missing-fundamental HPS check for low Oud/Bağlama Bam strings
        // Require BOTH fundamental (f/2) and odd 3rd harmonic (1.5*f) energy so 50 Hz AC hum
        // leaking into f/2 cannot trigger a false -1200c octave-down lock.
        val doubleTau = chosenTau * 2
        val fCand = sampleRate.toDouble() / chosenTau
        if (doubleTau + 3 < tauMax && fCand * 0.5 >= minDetectHz) {
            var subPeak = -1f
            var subTau = doubleTau
            for (t in max(tauMin, doubleTau - 4)..min(tauMax - 1, doubleTau + 4)) {
                if (nsdfBuffer[t] > subPeak) {
                    subPeak = nsdfBuffer[t]
                    subTau = t
                }
            }
            if (subPeak > nsdfBuffer[chosenTau] + 0.025f) {
                val mag2 = goertzel(workFrame, fCand)
                val mag1 = goertzel(workFrame, fCand * 0.5)
                val mag3 = goertzel(workFrame, fCand * 1.5)
                val denom = max(1e-6, mag2)
                if (mag1 / denom >= 0.18 && mag3 / denom >= 0.22) {
                    chosenTau = subTau
                }
            }
        }

        var refinedTau = chosenTau.toDouble()
        if (chosenTau > tauMin && chosenTau < tauMax - 1) {
            val y0 = nsdfBuffer[chosenTau - 1].toDouble()
            val y1 = nsdfBuffer[chosenTau].toDouble()
            val y2 = nsdfBuffer[chosenTau + 1].toDouble()
            val denom = 2.0 * (2.0 * y1 - y0 - y2)
            if (abs(denom) > 1e-9) {
                refinedTau = chosenTau + (y2 - y0) / denom
            }
        }

        val rawHz = sampleRate / refinedTau
        if (smoothedHz <= 0.0) {
            smoothedHz = pushMedian(rawHz)
        } else {
            val semiDiff = 12.0 * ln(rawHz / smoothedHz) / ln(2.0)
            val isOctaveJump = abs(abs(semiDiff) - 12.0) <= 1.3
            if (isOctaveJump) {
                if (pendingOctaveHz > 0.0 && abs(12.0 * ln(rawHz / pendingOctaveHz) / ln(2.0)) <= 1.2) {
                    pendingOctaveFrames++
                } else {
                    pendingOctaveHz = rawHz
                    pendingOctaveFrames = 1
                }
                if (pendingOctaveFrames >= 5) {
                    medianCount = 0
                    medianPos = 0
                    smoothedHz = pushMedian(rawHz)
                    pendingOctaveFrames = 0
                }
            } else {
                pendingOctaveFrames = 0
                // Microtonal responsiveness: allow clean 0.25+ semitone (~25 cent) transitions after 2 frames
                if (abs(semiDiff) > 0.28) {
                    if (pendingStepHz > 0.0 && abs(12.0 * ln(rawHz / pendingStepHz) / ln(2.0)) <= 0.30) {
                        pendingStepFrames++
                    } else {
                        pendingStepHz = rawHz
                        pendingStepFrames = 1
                    }
                    if (pendingStepFrames >= 2) {
                        medianCount = 0
                        medianPos = 0
                        smoothedHz = pushMedian(rawHz)
                        pendingStepFrames = 0
                        lockCounter = 0
                    }
                } else {
                    pendingStepFrames = 0
                    val med = pushMedian(rawHz)
                    smoothedHz = 0.55 * med + 0.45 * smoothedHz
                }
            }
        }

        return mapFrequency(smoothedHz, globalMax.toDouble(), rms, targets, lockedTargetId)
    }

    private fun mapFrequency(
        hz: Double,
        clarity: Double,
        rms: Double,
        targets: List<MicrotonalTarget>,
        lockedTargetId: Int?
    ): MicrotonalPitchResult {
        if (targets.isEmpty()) {
            val exactMidi = 69.0 + 12.0 * ln(hz / 440.0) / ln(2.0)
            val nearest = exactMidi.roundToInt()
            val cents = (exactMidi - nearest) * 100.0
            val inTune = abs(cents) <= 4.0
            lockCounter = if (inTune && clarity >= 0.50) min(30, lockCounter + 1) else max(0, lockCounter - 2)
            val stab = pushHistoryAndStability(cents.roundToInt().coerceIn(-50, 50))
            return MicrotonalPitchResult(
                silent = false,
                detectedHz = round1(hz),
                targetHz = round1(440.0 * Math.pow(2.0, (nearest - 69.0) / 12.0)),
                clarity = clarity,
                rms = rms,
                matchedId = -1,
                matchedLabel = noteName(nearest),
                matchedSubLabel = "Chromatic",
                rawCents = cents,
                clampedCents = cents.roundToInt().coerceIn(-50, 50),
                commaOffsetFrom12Tet = 0.0,
                inTune = inTune,
                isLocked = lockCounter >= 5,
                stabilityPct = stab
            )
        }

        val matched = resolveTarget(hz, targets, lockedTargetId)
        val rawCents = 1200.0 * ln(hz / matched.targetHz) / ln(2.0)
        val clamped = rawCents.roundToInt().coerceIn(-50, 50)
        val inTune = abs(rawCents) <= matched.toleranceCents
        lockCounter = if (clarity >= 0.48 && (inTune || (lockCounter > 0 && abs(rawCents) <= matched.toleranceCents + 1.0))) {
            min(30, lockCounter + 1)
        } else {
            max(0, lockCounter - 2)
        }
        val stab = pushHistoryAndStability(clamped)
        return MicrotonalPitchResult(
            silent = false,
            detectedHz = round1(hz),
            targetHz = round1(matched.targetHz),
            clarity = clarity,
            rms = rms,
            matchedId = matched.id,
            matchedLabel = matched.label,
            matchedSubLabel = matched.subLabel,
            rawCents = rawCents,
            clampedCents = clamped,
            commaOffsetFrom12Tet = matched.centOffsetFrom12Tet / HOLDRIAN_COMMA_CENTS,
            inTune = inTune,
            isLocked = lockCounter >= 5,
            stabilityPct = stab
        )
    }

    private fun resolveTarget(
        hz: Double,
        targets: List<MicrotonalTarget>,
        lockedTargetId: Int?
    ): MicrotonalTarget {
        if (lockedTargetId != null) {
            return targets.firstOrNull { it.id == lockedTargetId } ?: targets.first()
        }
        var best = targets.first()
        var bestCents = Double.MAX_VALUE
        var currentObj: MicrotonalTarget? = null
        var currentCents = Double.MAX_VALUE
        for (t in targets) {
            val diff = abs(1200.0 * ln(hz / t.targetHz) / ln(2.0))
            if (diff < bestCents) {
                bestCents = diff
                best = t
            }
            if (t.id == activeMatchedId) {
                currentObj = t
                currentCents = diff
            }
        }
        if (currentObj == null || best.id == activeMatchedId) {
            activeMatchedId = best.id
            pendingSwitchFrames = 0
            return best
        }
        // Prevent auto-mode upward course switch when tightening an active course continuously sharp
        // (e.g. Kısa Sap Orta G3=196Hz -> +3st=233Hz near Üst A3=220Hz), which would mask over-tension.
        if (hz > currentObj.targetHz && best.targetHz > currentObj.targetHz && currentCents <= 450.0) {
            pendingSwitchFrames = 0
            pendingSwitchId = -1
            return currentObj
        }
        if (best.id == pendingSwitchId) {
            pendingSwitchFrames++
        } else {
            pendingSwitchId = best.id
            pendingSwitchFrames = 1
        }
        val reqFrames = if (currentCents > 180.0) 2 else 3
        return if (pendingSwitchFrames >= reqFrames) {
            activeMatchedId = best.id
            pendingSwitchFrames = 0
            lockCounter = 0
            best
        } else {
            currentObj
        }
    }

    private fun pushMedian(v: Double): Double {
        medianBuf[medianPos] = v
        medianPos = (medianPos + 1) % medianBuf.size
        if (medianCount < medianBuf.size) medianCount++
        val sorted = medianBuf.copyOf(medianCount).sortedArray()
        return sorted[sorted.size / 2]
    }

    private fun pushHistoryAndStability(cents: Int): Int {
        historyCents[historyPos] = cents
        historyPos = (historyPos + 1) % historyCents.size
        if (historyCount < historyCents.size) historyCount++
        if (historyCount < 3) return 85
        var mean = 0.0
        for (i in 0 until historyCount) mean += historyCents[i]
        mean /= historyCount
        var varSum = 0.0
        for (i in 0 until historyCount) {
            val d = historyCents[i] - mean
            varSum += d * d
        }
        val std = sqrt(varSum / historyCount)
        return (100.0 - std * 3.0).roundToInt().coerceIn(20, 100)
    }

    private fun goertzel(frame: FloatArray, freqHz: Double): Double {
        val omega = 2.0 * PI * freqHz / sampleRate
        val coeff = 2.0 * kotlin.math.cos(omega)
        var q1 = 0.0
        var q2 = 0.0
        for (i in 0 until frameSize) {
            val q0 = coeff * q1 - q2 + frame[i]
            q2 = q1
            q1 = q0
        }
        return sqrt(max(0.0, q1 * q1 + q2 * q2 - q1 * q2 * coeff))
    }

    private fun silentFallback(rms: Double, clarity: Double): MicrotonalPitchResult {
        return MicrotonalPitchResult(
            silent = true,
            detectedHz = 0.0,
            targetHz = 0.0,
            clarity = clarity,
            rms = rms,
            matchedId = -1,
            matchedLabel = "--",
            matchedSubLabel = "",
            rawCents = 0.0,
            clampedCents = 0,
            commaOffsetFrom12Tet = 0.0,
            inTune = false,
            isLocked = false,
            stabilityPct = 0
        )
    }

    private fun noteName(midi: Int): String {
        val names = arrayOf("C", "C#", "D", "Eb", "E", "F", "F#", "G", "Ab", "A", "Bb", "B")
        val idx = ((midi % 12) + 12) % 12
        return "${names[idx]}${(midi / 12) - 1}"
    }

    private fun round1(v: Double): Double = (v * 10.0).roundToInt() / 10.0

    companion object {
        fun generateSyntheticTone(freqHz: Double, sr: Int = 22050, count: Int = 4096): ShortArray {
            val out = ShortArray(count)
            for (i in 0 until count) {
                val t = i.toDouble() / sr
                val wave = 0.72 * sin(2.0 * PI * freqHz * t) + 0.20 * sin(4.0 * PI * freqHz * t)
                out[i] = (wave * 18000.0).roundToInt().coerceIn(-32767, 32767).toShort()
            }
            return out
        }
    }
}

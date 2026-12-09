package com.daishu.makamtuner.core

import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.roundToInt

enum class MakamSafetyLevel {
    SAFE,
    CAUTION_HIGH_TENSION,
    DANGER_OVER_TARGET,
    BAM_OCTAVE_CONFUSION,
    WRONG_PEG_NO_CHANGE,
    EXTREME_FLAT_LOOSE,
    FLAT_NEEDS_TIGHTEN
}

data class MakamSafetyAssessment(
    val level: MakamSafetyLevel,
    val semitonesAboveTarget: Double,
    val centsFromTarget: Int,
    val isThinSteel: Boolean,
    val hasOctaveBamString: Boolean,
    val triggerHapticWarning: Boolean
)

/**
 * 4-layer anti-string-break safety guard tailored for Bağlama 0.18mm thin steel courses
 * and octave companion (Bam) courses (pure JVM).
 */
class MakamSafetyGuard {

    private data class PitchSample(val tsMs: Long, val semitones: Double)

    private val history = ArrayDeque<PitchSample>(260)
    private var activeCourseId: Int? = null

    @Synchronized
    fun reset() {
        history.clear()
        activeCourseId = null
    }

    @Synchronized
    fun evaluate(
        detectedHz: Double,
        targetHz: Double,
        isNewStringMode: Boolean,
        isThinSteel: Boolean = false,
        hasOctaveBamString: Boolean = false,
        nowMs: Long = System.currentTimeMillis(),
        courseId: Int? = null
    ): MakamSafetyAssessment {
        // Auto mode can move between courses without stopping capture. Never let one
        // course's pitch history influence another course's tension/stuck-peg verdict.
        if (courseId != null) {
            if (activeCourseId != null && activeCourseId != courseId) {
                history.clear()
            }
            activeCourseId = courseId
        }
        if (detectedHz <= 0.0 || targetHz <= 0.0 || !detectedHz.isFinite() || !targetHz.isFinite()) {
            return MakamSafetyAssessment(
                level = MakamSafetyLevel.SAFE,
                semitonesAboveTarget = 0.0,
                centsFromTarget = 0,
                isThinSteel = isThinSteel,
                hasOctaveBamString = hasOctaveBamString,
                triggerHapticWarning = false
            )
        }

        val semitonesAbove = 12.0 * ln(detectedHz / targetHz) / ln(2.0)
        val cents = (semitonesAbove * 100.0).roundToInt()

        while (history.isNotEmpty() && (nowMs - history.first().tsMs) > 4500L) {
            history.removeFirst()
        }
        if (history.size >= 260) {
            history.removeFirst()
        }

        val rapidRise = history.any { sample ->
            (nowMs - sample.tsMs) <= 1500L && (semitonesAbove - sample.semitones) > 2.0
        }
        history.addLast(PitchSample(nowMs, semitonesAbove))

        // Layer 2: Bam / Octave companion string confusion around +-12 semitones (only when Bam or sub-octave harmonic)
        if ((hasOctaveBamString || semitonesAbove < 0.0) &&
            (abs(semitonesAbove - 12.0) <= 1.5 || abs(semitonesAbove + 12.0) <= 1.5)
        ) {
            return MakamSafetyAssessment(
                level = MakamSafetyLevel.BAM_OCTAVE_CONFUSION,
                semitonesAboveTarget = semitonesAbove,
                centsFromTarget = cents,
                isThinSteel = isThinSteel,
                hasOctaveBamString = hasOctaveBamString,
                triggerHapticWarning = true
            )
        }

        // Layer 3a: Rapid tension rise while already sharp
        if (rapidRise && semitonesAbove > 0.7) {
            return MakamSafetyAssessment(
                level = MakamSafetyLevel.DANGER_OVER_TARGET,
                semitonesAboveTarget = semitonesAbove,
                centsFromTarget = cents,
                isThinSteel = isThinSteel,
                hasOctaveBamString = hasOctaveBamString,
                triggerHapticWarning = true
            )
        }

        // Layer 3b: Wrong-direction peg turn watchdog (already > +0.5 st yet rising 3 frames)
        if (history.size >= 3 && semitonesAbove > 0.5) {
            val n = history.size
            val s0 = history[n - 3]
            val s1 = history[n - 2]
            val s2 = history[n - 1]
            if (s0.semitones > 0.4 && s1.semitones > s0.semitones && s2.semitones > s1.semitones && (s2.semitones - s0.semitones) >= 0.25) {
                return MakamSafetyAssessment(
                    level = MakamSafetyLevel.DANGER_OVER_TARGET,
                    semitonesAboveTarget = semitonesAbove,
                    centsFromTarget = cents,
                    isThinSteel = isThinSteel,
                    hasOctaveBamString = hasOctaveBamString,
                    triggerHapticWarning = true
                )
            }
        }

        // Layer 1 & 4: Tightened tension ceiling for Bağlama thin steel strings
        val cautionSt = when {
            isNewStringMode && isThinSteel -> 1.2
            isNewStringMode -> 1.5
            isThinSteel -> 1.5
            else -> 2.0
        }
        val dangerSt = when {
            isNewStringMode && isThinSteel -> 2.0
            isNewStringMode -> 2.5
            isThinSteel -> 2.5
            else -> 3.2
        }

        if (semitonesAbove >= dangerSt) {
            return MakamSafetyAssessment(
                level = MakamSafetyLevel.DANGER_OVER_TARGET,
                semitonesAboveTarget = semitonesAbove,
                centsFromTarget = cents,
                isThinSteel = isThinSteel,
                hasOctaveBamString = hasOctaveBamString,
                triggerHapticWarning = true
            )
        }

        if (semitonesAbove >= cautionSt) {
            return MakamSafetyAssessment(
                level = MakamSafetyLevel.CAUTION_HIGH_TENSION,
                semitonesAboveTarget = semitonesAbove,
                centsFromTarget = cents,
                isThinSteel = isThinSteel,
                hasOctaveBamString = hasOctaveBamString,
                triggerHapticWarning = false
            )
        }

        // Layer 5: Wrong-peg / stuck-reading watchdog (>= 3.5s with <= 0.15 st variation while off-pitch)
        if (history.size >= 4 && (nowMs - history.first().tsMs) >= 3500L && abs(semitonesAbove) > 0.15) {
            var minSemi = Double.MAX_VALUE
            var maxSemi = -Double.MAX_VALUE
            for (s in history) {
                if (s.semitones < minSemi) minSemi = s.semitones
                if (s.semitones > maxSemi) maxSemi = s.semitones
            }
            if ((maxSemi - minSemi) <= 0.15) {
                return MakamSafetyAssessment(
                    level = MakamSafetyLevel.WRONG_PEG_NO_CHANGE,
                    semitonesAboveTarget = semitonesAbove,
                    centsFromTarget = cents,
                    isThinSteel = isThinSteel,
                    hasOctaveBamString = hasOctaveBamString,
                    triggerHapticWarning = true
                )
            }
        }

        // Layer 6: Extreme-flat wooden peg pop-out guard (<= -5.0 st)
        val level = when {
            semitonesAbove <= -5.0 -> MakamSafetyLevel.EXTREME_FLAT_LOOSE
            semitonesAbove <= -2.0 -> MakamSafetyLevel.FLAT_NEEDS_TIGHTEN
            else -> MakamSafetyLevel.SAFE
        }
        return MakamSafetyAssessment(
            level = level,
            semitonesAboveTarget = semitonesAbove,
            centsFromTarget = cents,
            isThinSteel = isThinSteel,
            hasOctaveBamString = hasOctaveBamString,
            triggerHapticWarning = false
        )
    }
}

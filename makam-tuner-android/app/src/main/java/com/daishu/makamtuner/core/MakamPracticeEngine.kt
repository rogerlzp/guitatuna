package com.daishu.makamtuner.core

import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.roundToInt

enum class PracticeMode {
    WAIT_FOR_NOTE,
    LIVE_TEMPO
}

enum class HitGrade {
    PERFECT,
    GOOD,
    OFF_PITCH,
    MISSED
}

enum class AiBottleneckType {
    NONE_MASTERED,
    KOMA_TOO_SHARP,
    KOMA_TOO_FLAT,
    PITCH_DRIFT,
    WEAK_PHRASE_SPEED
}

data class NoteAttempt(
    val noteIndex: Int,
    val labelTr: String,
    val targetHz: Double,
    val detectedHz: Double,
    val centsError: Double,
    val isMicrotonalKoma: Boolean,
    val grade: HitGrade
)

data class AiCoachDiagnosis(
    val score: Int,
    val stars: Int,
    val komaAccuracyPct: Int,
    val hitAccuracyPct: Int,
    val maxCombo: Int,
    val xpEarned: Int,
    val bottleneck: AiBottleneckType,
    val avgKomaCentsBias: Int,
    val drillStartIdx: Int,
    val drillEndIdx: Int,
    val recommendedSpeedPct: Int
)

/**
 * Pure-JVM Makam Song Practice Evaluator & On-Device AI Coach Diagnosis Engine.
 */
object MakamPracticeEvaluator {

    /**
     * Evaluate incoming detected frequency against target note.
     * Supports octave folding (div/mul by 2.0) so users without a Bağlama can hum or whistle to test Wait-for-Note!
     */
    fun evaluatePitchHit(
        detectedHz: Double,
        target: MakamNoteEvent,
        difficulty: MakamDifficulty
    ): Pair<HitGrade, Double> {
        if (detectedHz <= 20.0 || !detectedHz.isFinite()) {
            return HitGrade.OFF_PITCH to 0.0
        }
        val rawCents = 1200.0 * ln(detectedHz / target.targetHz) / ln(2.0)
        // Fold octave equivalents (e.g. male voice humming 1 octave below D4 at D3)
        var bestCents = rawCents
        for (octShift in listOf(-1200.0, 1200.0)) {
            val cand = rawCents + octShift
            if (abs(cand) < abs(bestCents)) {
                bestCents = cand
            }
        }
        val perfectTol = if (difficulty == MakamDifficulty.CIRAK) 26.0 else 18.0
        val goodTol = if (difficulty == MakamDifficulty.CIRAK) 48.0 else 36.0
        val absErr = abs(bestCents)
        val grade = when {
            absErr <= perfectTol -> HitGrade.PERFECT
            absErr <= goodTol -> HitGrade.GOOD
            else -> HitGrade.OFF_PITCH
        }
        return grade to bestCents
    }

    fun diagnoseSession(
        attempts: List<NoteAttempt>,
        maxCombo: Int,
        isWeeklyChallenge: Boolean
    ): AiCoachDiagnosis {
        if (attempts.isEmpty()) {
            return AiCoachDiagnosis(
                score = 0,
                stars = 0,
                komaAccuracyPct = 0,
                hitAccuracyPct = 0,
                maxCombo = 0,
                xpEarned = 10,
                bottleneck = AiBottleneckType.PITCH_DRIFT,
                avgKomaCentsBias = 0,
                drillStartIdx = 0,
                drillEndIdx = 0,
                recommendedSpeedPct = 65
            )
        }

        var points = 0.0
        var hitCount = 0
        val komaErrors = ArrayList<Double>()
        var komaHits = 0
        for (a in attempts) {
            when (a.grade) {
                HitGrade.PERFECT -> {
                    points += 1.0
                    hitCount++
                    if (a.isMicrotonalKoma) komaHits++
                }
                HitGrade.GOOD -> {
                    points += 0.78
                    hitCount++
                    if (a.isMicrotonalKoma) komaHits++
                }
                HitGrade.OFF_PITCH -> points += 0.25
                HitGrade.MISSED -> {}
            }
            if (a.isMicrotonalKoma && a.detectedHz > 0.0) {
                komaErrors.add(a.centsError)
            }
        }

        val rawScore = ((points / attempts.size) * 100.0).roundToInt().coerceIn(0, 100)
        val stars = when {
            rawScore >= 90 -> 3
            rawScore >= 75 -> 2
            rawScore >= 55 -> 1
            else -> 0
        }
        val hitAccuracyPct = ((hitCount * 100.0) / attempts.size).roundToInt().coerceIn(0, 100)
        val komaTotal = attempts.count { it.isMicrotonalKoma }
        val komaAccuracyPct = if (komaTotal > 0) {
            ((komaHits * 100.0) / komaTotal).roundToInt().coerceIn(0, 100)
        } else {
            hitAccuracyPct
        }

        val avgKomaBias = if (komaErrors.isNotEmpty()) {
            komaErrors.average().roundToInt()
        } else {
            0
        }

        // Find weakest consecutive 4-note phrase window for AI Targeted Drill
        val winSize = minOf(4, attempts.size)
        var worstStart = 0
        var worstCost = -1.0
        for (i in 0..(attempts.size - winSize)) {
            var cost = 0.0
            for (j in i until (i + winSize)) {
                cost += when (attempts[j].grade) {
                    HitGrade.MISSED -> 3.0
                    HitGrade.OFF_PITCH -> 2.0
                    HitGrade.GOOD -> 0.5
                    HitGrade.PERFECT -> 0.0
                }
                if (attempts[j].isMicrotonalKoma && attempts[j].grade != HitGrade.PERFECT) {
                    cost += 0.5
                }
            }
            if (cost > worstCost) {
                worstCost = cost
                worstStart = i
            }
        }
        val drillEnd = (worstStart + winSize - 1).coerceAtMost(attempts.lastIndex)

        val bottleneck = when {
            rawScore >= 92 && komaAccuracyPct >= 90 -> AiBottleneckType.NONE_MASTERED
            komaTotal > 0 && avgKomaBias >= 15 -> AiBottleneckType.KOMA_TOO_SHARP
            komaTotal > 0 && avgKomaBias <= -15 -> AiBottleneckType.KOMA_TOO_FLAT
            hitAccuracyPct < 75 -> AiBottleneckType.WEAK_PHRASE_SPEED
            else -> AiBottleneckType.PITCH_DRIFT
        }

        val baseXp = 15 + (rawScore / 4) + (stars * 10)
        val xpEarned = if (isWeeklyChallenge) (baseXp * 1.5).roundToInt() else baseXp

        return AiCoachDiagnosis(
            score = rawScore,
            stars = stars,
            komaAccuracyPct = komaAccuracyPct,
            hitAccuracyPct = hitAccuracyPct,
            maxCombo = maxCombo,
            xpEarned = xpEarned,
            bottleneck = bottleneck,
            avgKomaCentsBias = avgKomaBias,
            drillStartIdx = worstStart,
            drillEndIdx = drillEnd,
            recommendedSpeedPct = if (rawScore < 80) 65 else 85
        )
    }
}

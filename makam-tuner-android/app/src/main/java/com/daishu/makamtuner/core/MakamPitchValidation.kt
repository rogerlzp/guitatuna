package com.daishu.makamtuner.core

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.ln

/**
 * One independently labelled reference-vs-detector observation.
 *
 * targetHz must come from the declared theory/performer/custom reference profile;
 * detectedHz is the pitch engine output for the same annotated note.
 * Do not mix instruments, traditions, or recording sessions in one report.
 */
data class MakamPitchValidationSample(
    val sampleId: String,
    val scaleId: String,
    val degreeIndex: Int,
    val recordingSessionId: String,
    val instrumentId: String,
    val traditionId: String,
    val referenceMode: MakamIntonationMode,
    val targetHz: Double,
    val detectedHz: Double,
    val clarity: Double
)

data class MakamPitchValidationBucket(
    val sampleCount: Int,
    val meanBiasCents: Double,
    val meanAbsoluteErrorCents: Double,
    val p95AbsoluteErrorCents: Double,
    val withinTolerancePercent: Double
)

data class MakamPitchValidationReport(
    val instrumentId: String,
    val traditionId: String,
    val referenceMode: MakamIntonationMode,
    val sampleCount: Int,
    val rejectedSampleCount: Int,
    val recordingSessionCount: Int,
    val byScaleDegree: Map<String, MakamPitchValidationBucket>,
    val meanBiasCents: Double,
    val meanAbsoluteErrorCents: Double,
    val medianAbsoluteErrorCents: Double,
    val p95AbsoluteErrorCents: Double,
    val withinTolerancePercent: Double,
    val toleranceCents: Double
)

/**
 * Deterministic, auditable pitch validation metrics.
 *
 * This class does not certify a tuning system. It measures a detector against
 * externally labelled reference observations and refuses to combine unlike
 * instrument/tradition/reference cohorts.
 */
object MakamPitchValidation {
    fun evaluate(
        samples: List<MakamPitchValidationSample>,
        minClarity: Double = 0.50,
        toleranceCents: Double = 5.0
    ): MakamPitchValidationReport {
        require(samples.isNotEmpty()) { "At least one labelled pitch sample is required" }
        require(minClarity.isFinite() && minClarity in 0.0..1.0) { "minClarity must be in [0, 1]" }
        require(toleranceCents.isFinite() && toleranceCents > 0.0) { "toleranceCents must be positive" }

        require(samples.all { it.sampleId.isNotBlank() && it.recordingSessionId.isNotBlank() }) {
            "Every observation requires a sample ID and pseudonymous recording-session ID"
        }
        require(samples.map { it.sampleId }.toSet().size == samples.size) {
            "Duplicate sample IDs are not allowed in one validation report"
        }
        val instruments = samples.map { it.instrumentId }.toSet()
        val traditions = samples.map { it.traditionId }.toSet()
        val referenceModes = samples.map { it.referenceMode }.toSet()
        require(instruments.size == 1 && instruments.first().isNotBlank()) {
            "Do not mix instruments in one validation report"
        }
        require(traditions.size == 1 && traditions.first().isNotBlank()) {
            "Do not mix traditions/regions in one validation report"
        }
        require(referenceModes.size == 1) {
            "Do not mix theory-grid, performer-calibrated, and custom references"
        }

        val valid = samples.filter {
            it.scaleId.isNotBlank() &&
                it.degreeIndex > 0 &&
                it.targetHz.isFinite() && it.targetHz > 0.0 &&
                it.detectedHz.isFinite() && it.detectedHz > 0.0 &&
                it.clarity.isFinite() && it.clarity >= minClarity && it.clarity <= 1.0
        }
        require(valid.isNotEmpty()) { "No valid observations remain after quality filtering" }

        val errors = valid.map {
            1200.0 * ln(it.detectedHz / it.targetHz) / ln(2.0)
        }
        val absolute = errors.map(::abs).sorted()
        val medianAbs = if (absolute.size % 2 == 0) {
            (absolute[absolute.size / 2 - 1] + absolute[absolute.size / 2]) / 2.0
        } else {
            absolute[absolute.size / 2]
        }
        val p95Index = (ceil(0.95 * absolute.size).toInt() - 1).coerceIn(0, absolute.lastIndex)

        val byScaleDegree = valid.groupBy { it.scaleId to it.degreeIndex }
            .toSortedMap(compareBy<Pair<String, Int>> { it.first }.thenBy { it.second })
            .mapKeys { (key, _) -> "${key.first}#${key.second}" }
            .mapValues { (_, cohort) ->
                val cohortErrors = cohort.map {
                    1200.0 * ln(it.detectedHz / it.targetHz) / ln(2.0)
                }
                val cohortAbs = cohortErrors.map(::abs).sorted()
                val cohortP95 = (ceil(0.95 * cohortAbs.size).toInt() - 1).coerceIn(0, cohortAbs.lastIndex)
                MakamPitchValidationBucket(
                    sampleCount = cohort.size,
                    meanBiasCents = cohortErrors.average(),
                    meanAbsoluteErrorCents = cohortAbs.average(),
                    p95AbsoluteErrorCents = cohortAbs[cohortP95],
                    withinTolerancePercent = cohortAbs.count { it <= toleranceCents } * 100.0 / cohortAbs.size
                )
            }

        return MakamPitchValidationReport(
            instrumentId = instruments.first(),
            traditionId = traditions.first(),
            referenceMode = referenceModes.first(),
            sampleCount = valid.size,
            rejectedSampleCount = samples.size - valid.size,
            recordingSessionCount = valid.map { it.recordingSessionId }.toSet().size,
            byScaleDegree = byScaleDegree,
            meanBiasCents = errors.average(),
            meanAbsoluteErrorCents = absolute.average(),
            medianAbsoluteErrorCents = medianAbs,
            p95AbsoluteErrorCents = absolute[p95Index],
            withinTolerancePercent = absolute.count { it <= toleranceCents } * 100.0 / absolute.size,
            toleranceCents = toleranceCents
        )
    }
}

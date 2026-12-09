package com.daishu.makamtuner.core

/**
 * In-memory calibration accumulator. It stores only pitch deviations, never raw audio.
 * Callers must obtain explicit recording/analysis consent before adding observations.
 */
class MakamPerformanceCalibration(
    private val sourceId: String,
    private val sourceLabel: String,
    private val instrument: String,
    private val tradition: String,
    private val recordingConsentGranted: Boolean
) {
    private val observations = linkedMapOf<String, MutableMap<Int, MutableList<Double>>>()

    init {
        require(sourceId.isNotBlank()) { "Calibration source ID is required" }
        require(sourceLabel.isNotBlank()) { "Calibration source description is required" }
        require(instrument.isNotBlank()) { "Instrument context is required" }
        require(tradition.isNotBlank()) { "Tradition/region context is required" }
        require(recordingConsentGranted) { "Explicit recording/analysis consent is required" }
    }

    @Synchronized
    fun record(scaleId: String, degreeIndex: Int, centsFromTheoryReference: Double) {
        require(scaleId.isNotBlank()) { "Makam scale ID is required" }
        require(degreeIndex > 0) { "Scale degree index must be positive" }
        require(centsFromTheoryReference.isFinite() && kotlin.math.abs(centsFromTheoryReference) <= 100.0) {
            "Observed deviation must be finite and within +/-100 cents"
        }
        val byDegree = observations.getOrPut(scaleId) { linkedMapOf() }
        byDegree.getOrPut(degreeIndex) { mutableListOf() }.add(centsFromTheoryReference)
    }

    @Synchronized
    fun sampleCount(): Int = observations.values.sumOf { byDegree ->
        byDegree.values.sumOf { it.size }
    }

    /**
     * Uses the median per scale degree to reduce the influence of transient pitch errors.
     * Every included degree must meet the minimum sample count; partial profiles are rejected.
     */
    @Synchronized
    fun buildProfile(minSamplesPerDegree: Int = 5): MakamIntonationProfile {
        require(minSamplesPerDegree >= 3) { "At least three observations per degree are required" }
        require(observations.isNotEmpty()) { "No calibration observations recorded" }

        val offsets = linkedMapOf<String, Map<Int, Double>>()
        for ((scaleId, byDegree) in observations) {
            val degreeOffsets = linkedMapOf<Int, Double>()
            for ((degreeIndex, values) in byDegree) {
                require(values.size >= minSamplesPerDegree) {
                    "Insufficient samples for " + scaleId + " degree " + degreeIndex +
                        ": " + values.size + "/" + minSamplesPerDegree
                }
                val sorted = values.sorted()
                val mid = sorted.size / 2
                val median = if (sorted.size % 2 == 0) {
                    (sorted[mid - 1] + sorted[mid]) / 2.0
                } else {
                    sorted[mid]
                }
                degreeOffsets[degreeIndex] = median
            }
            offsets[scaleId] = degreeOffsets
        }

        return MakamIntonationProfile.performerCalibrated(
            id = "performer-" + sourceId,
            sourceLabel = sourceLabel,
            offsetsCentsByScaleDegree = offsets,
            sourceId = sourceId,
            instrument = instrument,
            tradition = tradition,
            sampleCount = sampleCount(),
            recordingConsentGranted = recordingConsentGranted,
            expertValidated = false
        )
    }
}

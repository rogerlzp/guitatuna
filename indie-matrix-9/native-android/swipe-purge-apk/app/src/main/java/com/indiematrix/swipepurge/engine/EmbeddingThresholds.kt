package com.indiematrix.swipepurge.engine

data class SemanticThresholds(
    val hybridMaxHamming: Int,
    val hybridMinCosine: Float,
    val rescueMaxHamming: Int,
    val rescueMinCosine: Float,
    val junkMinCosine: Float,
    val keepMaxCosine: Float,
    val junkMarginOverKeep: Float,
    val similarSearchMinCosine: Float
)

object EmbeddingThresholds {
    const val CALIBRATION_TAG = "uncalibrated-v2-2026-12-24"

    private val DEFAULT_THRESHOLDS = SemanticThresholds(
        hybridMaxHamming = ImageAnalyzer.SIMILAR_HAMMING_THRESHOLD,
        hybridMinCosine = 0.80f,
        rescueMaxHamming = 18,
        rescueMinCosine = 0.90f,
        junkMinCosine = 0.84f,
        keepMaxCosine = 0.86f,
        junkMarginOverKeep = 0.06f,
        similarSearchMinCosine = 0.72f
    )

    fun forVersion(embeddingVer: Int): SemanticThresholds = when (embeddingVer) {
        OnDeviceEmbeddingEngine.MODEL_VERSION_LITERT -> DEFAULT_THRESHOLDS
        OnDeviceEmbeddingEngine.MODEL_VERSION_LITERT_V1 -> DEFAULT_THRESHOLDS
        OnDeviceEmbeddingEngine.MODEL_VERSION_FALLBACK -> DEFAULT_THRESHOLDS
        else -> DEFAULT_THRESHOLDS
    }
}
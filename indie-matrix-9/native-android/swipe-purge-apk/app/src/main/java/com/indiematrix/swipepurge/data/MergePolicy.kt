package com.indiematrix.swipepurge.data

import com.indiematrix.swipepurge.engine.ScreenshotShieldClassifier
import com.indiematrix.swipepurge.model.Int8Embedding
import com.indiematrix.swipepurge.model.PhotoItem
import com.indiematrix.swipepurge.model.PhotoStatus

/**
 * Pure Kotlin per-item cache merge decision helper extracted from `MediaIndexRepository`.
 * Keeps non-destructive cache restoration rules directly unit-testable on the JVM.
 */
data class MergeOutcome(
    val item: PhotoItem,
    val newEntity: MediaIndexEntity? = null,
    val restorePatch: MediaStatusPatch? = null
)

object MergePolicy {
    fun mergeCached(
        item: PhotoItem,
        cached: MediaIndexEntity?,
        isSandbox: Boolean,
        nowMs: Long,
        toEntity: (PhotoItem, Long) -> MediaIndexEntity
    ): MergeOutcome {
        if (cached == null) {
            return MergeOutcome(
                item = item,
                newEntity = if (!isSandbox) toEntity(item, nowMs) else null
            )
        }

        val wasSystemTrashed = cached.systemTrashedAtMs > 0L
        val restorePatch = if (wasSystemTrashed) {
            MediaStatusPatch(
                id = item.id,
                status = PhotoStatus.PENDING.name,
                systemTrashedAtMs = 0L,
                updatedAtMs = nowMs
            )
        } else {
            null
        }
        val restoredStatus = if (wasSystemTrashed) {
            PhotoStatus.PENDING
        } else {
            runCatching { PhotoStatus.valueOf(cached.status) }
                .getOrDefault(PhotoStatus.PENDING)
        }
        val effectiveSystemTrashedAt = if (wasSystemTrashed) 0L else cached.systemTrashedAtMs

        val unchangedMeta = cached.dateModifiedSec == item.dateModifiedSec &&
            cached.sizeBytes == item.sizeBytes
        val unchangedAnalyzed = unchangedMeta && cached.analyzed

        val merged = when {
            unchangedAnalyzed -> {
                item.copy(
                    dHash = cached.dHash,
                    dHashHex = cached.dHashHex,
                    sharpnessScore = cached.sharpnessScore,
                    qualityScore = cached.qualityScore,
                    isBlurry = cached.isBlurry,
                    analyzed = true,
                    faceCount = cached.faceCount,
                    eyesOpenProb = cached.eyesOpenProb,
                    smileProb = cached.smileProb,
                    faceScore = cached.faceScore,
                    faceSharpness = cached.faceSharpness,
                    facePosePenalty = cached.facePosePenalty,
                    faceAnalyzed = cached.faceAnalyzed,
                    isProtectedDoc = cached.isProtectedDoc,
                    protectedReason = cached.protectedReason,
                    ocrText = ScreenshotShieldClassifier.sanitizeOcrForPersistence(
                        cached.ocrText,
                        cached.isProtectedDoc
                    ),
                    isDisposableExpired = cached.isDisposableExpired,
                    disposableReason = cached.disposableReason,
                    ocrAnalyzed = cached.ocrAnalyzed,
                    headHashHex = cached.headHashHex,
                    fullHashHex = cached.fullHashHex,
                    compressedOutputUri = cached.compressedOutputUri,
                    compressedSizeBytes = cached.compressedSizeBytes,
                    aestheticScore = cached.aestheticScore,
                    videoHash0 = cached.videoHash0,
                    videoHash1 = cached.videoHash1,
                    videoHash2 = cached.videoHash2,
                    isAccidentalClip = cached.isAccidentalClip,
                    accidentalReason = cached.accidentalReason,
                    videoAnalyzed = cached.videoAnalyzed,
                    embeddingInt8 = cached.embeddingBlob?.let { Int8Embedding(it) },
                    embeddingVer = cached.embeddingVer,
                    status = restoredStatus,
                    systemTrashedAtMs = effectiveSystemTrashedAt
                )
            }
            unchangedMeta -> {
                item.copy(
                    headHashHex = cached.headHashHex,
                    fullHashHex = cached.fullHashHex,
                    compressedOutputUri = cached.compressedOutputUri,
                    compressedSizeBytes = cached.compressedSizeBytes,
                    aestheticScore = cached.aestheticScore,
                    ocrText = ScreenshotShieldClassifier.sanitizeOcrForPersistence(
                        cached.ocrText,
                        cached.isProtectedDoc
                    ),
                    isDisposableExpired = cached.isDisposableExpired,
                    disposableReason = cached.disposableReason,
                    videoHash0 = cached.videoHash0,
                    videoHash1 = cached.videoHash1,
                    videoHash2 = cached.videoHash2,
                    isAccidentalClip = cached.isAccidentalClip,
                    accidentalReason = cached.accidentalReason,
                    videoAnalyzed = cached.videoAnalyzed,
                    embeddingInt8 = cached.embeddingBlob?.let { Int8Embedding(it) },
                    embeddingVer = cached.embeddingVer,
                    status = restoredStatus,
                    systemTrashedAtMs = effectiveSystemTrashedAt
                )
            }
            else -> {
                item.copy(
                    status = restoredStatus,
                    systemTrashedAtMs = effectiveSystemTrashedAt
                )
            }
        }
        return MergeOutcome(item = merged, restorePatch = restorePatch)
    }
}

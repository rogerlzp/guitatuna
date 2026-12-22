package com.guitatuna.app.core

import com.guitatuna.app.data.SongItem

/** 机读拦截码，与中文 blockReason 文案解耦，供 UI 分支与自动化断言使用。 */
enum class TrustBlockCode { NO_SOURCE_TAB, NEEDS_REVIEW, NO_STEMS }

/**
 * Single source of truth for DaishuTuner score-truthfulness and capability gating.
 * Shared across UI screens, playback compilers, audio engines, and follow-along engines
 * so unverified or source-less scores cannot silently upgrade into playable/public scores.
 */
object ScoreTrustPolicy {

    fun hasPlayableSourceTab(song: SongItem): Boolean {
        if (song.arrangementStatus.equals("NO_SOURCE_TAB", ignoreCase = true)) {
            return false
        }
        return song.tabMeasures.any { measure ->
            measure.events.any { ev -> ev.notes.isNotEmpty() }
        }
    }

    val ADVISORY_WARNING_CODES: Set<String> = setOf(
        "GP_COMPLEX_TUPLET_SIMPLIFIED",
        "GP_TRUNCATED_AT_256_BARS",
        "GPIF_TRUNCATED_AT_256_BARS",
        "MUSICXML_TRUNCATED_AT_256_BARS",
        "ADVISORY_TEMPO_CHANGES_FLATTENED"
    )

    fun isAdvisoryWarning(warning: String): Boolean {
        val clean = warning.trim()
        return clean in ADVISORY_WARNING_CODES
    }

    fun hasBlockingWarnings(song: SongItem): Boolean {
        return song.warnings.any { !isAdvisoryWarning(it) }
    }

    fun needsReview(song: SongItem): Boolean {
        return song.reviewState.equals("NEEDS_REVIEW", ignoreCase = true) ||
            song.confidenceStatus.equals("NEEDS_REVIEW", ignoreCase = true) ||
            hasBlockingWarnings(song)
    }

    fun hasPlayableStems(song: SongItem): Boolean {
        return song.stems.lead.isNotEmpty() ||
            song.stems.guitar.isNotEmpty() ||
            song.stems.bass.isNotEmpty() ||
            song.stems.drums.isNotEmpty()
    }

    fun canPlayMultiTrackBacking(song: SongItem): Boolean {
        return hasPlayableSourceTab(song) && !needsReview(song) && hasPlayableStems(song)
    }

    fun canRunNoteHighwayOrFollow(song: SongItem): Boolean {
        return hasPlayableSourceTab(song) && !needsReview(song)
    }

    fun canPublishToPublicCatalog(song: SongItem): Boolean {
        return !song.isPrivateImport &&
            song.reviewState == "VERIFIED" &&
            hasPlayableSourceTab(song) &&
            !needsReview(song) &&
            song.warnings.isEmpty()
    }

    fun blockReasonForPlayback(song: SongItem): String? {
        return when {
            !hasPlayableSourceTab(song) ->
                "当前曲谱缺少来源六线谱（NO_SOURCE_TAB），已禁止伪造多轨伴奏播放；请查看词谱与和弦图。"
            needsReview(song) ->
                "当前曲谱待人工复核（NEEDS_REVIEW），在核验确认前已禁止伴奏播放。"
            !hasPlayableStems(song) ->
                "当前曲谱未包含已生成的伴奏音轨。"
            else -> null
        }
    }

    fun blockReasonForFollow(song: SongItem): String? {
        return when {
            !hasPlayableSourceTab(song) ->
                "当前曲谱仅含歌词/和弦图（NO_SOURCE_TAB），已禁止进入六线谱与跟弹判分。"
            needsReview(song) ->
                "当前曲谱存在解析风险或待复核警告（NEEDS_REVIEW），已禁止进入 Note Highway 跟弹判分。"
            else -> null
        }
    }

    fun blockReasonForPublish(song: SongItem): String? {
        return when {
            song.isPrivateImport -> "私有导入草稿禁止公开发布。"
            !hasPlayableSourceTab(song) -> "缺少来源六线谱（NO_SOURCE_TAB），禁止公开发布。"
            needsReview(song) -> "待复核曲谱（NEEDS_REVIEW）禁止公开发布。"
            song.reviewState != "VERIFIED" -> "仅已人工核验（VERIFIED）的曲谱可公开发布。"
            else -> null
        }
    }

    fun playbackBlockCode(song: SongItem): TrustBlockCode? {
        return when {
            !hasPlayableSourceTab(song) -> TrustBlockCode.NO_SOURCE_TAB
            needsReview(song) -> TrustBlockCode.NEEDS_REVIEW
            !hasPlayableStems(song) -> TrustBlockCode.NO_STEMS
            else -> null
        }
    }

    fun followBlockCode(song: SongItem): TrustBlockCode? {
        return when {
            !hasPlayableSourceTab(song) -> TrustBlockCode.NO_SOURCE_TAB
            needsReview(song) -> TrustBlockCode.NEEDS_REVIEW
            else -> null
        }
    }
}

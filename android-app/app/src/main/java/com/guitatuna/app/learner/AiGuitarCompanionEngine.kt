package com.guitatuna.app.learner

import com.guitatuna.app.data.SongItem
import kotlin.math.roundToInt

enum class CompanionActionTarget {
    RESUME_SONG,
    OPEN_TUNER,
    OPEN_PLAY,
    OPEN_COURSE,
    OPEN_LIBRARY,
    OPEN_TOOLKIT
}

data class AiCompanionInsight(
    val badge: String,
    val title: String,
    val detail: String,
    val hardwareHint: String,
    val primaryCtaLabel: String,
    val actionTarget: CompanionActionTarget,
    val targetSongId: String? = null
)

object AiGuitarCompanionEngine {

    /**
     * Builds a grounded, single-action AI guitar companion insight from real learner state,
     * spaced-repetition due skills, 7-day course progress, and detected audio route.
     */
    fun buildInsight(
        learnerState: LearnerState,
        songs: List<SongItem>,
        savedTakesCount: Int,
        outputRouteLabel: String,
        completedCourseDays: Int = 0,
        nowMs: Long = System.currentTimeMillis()
    ): AiCompanionInsight {
        val hardwareHint = resolveHardwareHint(outputRouteLabel)
        val safeTakesCount = savedTakesCount.coerceAtLeast(0)
        val clampedCourseDays = completedCourseDays.coerceIn(0, 7)
        val todayStr = LearnerEngine.formatDateUtc8(nowMs)
        val streakDays = learnerState.streakDays(todayStr)
        val weekly = LearnerEngine.generateWeeklyReport(learnerState, nowMs)

        // 1. Resume pointer takes highest priority when the referenced song still exists.
        val resume = learnerState.resumePointer
        val resumeSong = resume?.let { rp -> songs.find { it.id == rp.songId } }
        if (resume != null && resumeSong != null) {
            val lastPct = (resume.lastBpmRatio * 100.0).roundToInt()
            val nextPct = (resume.nextSuggestedBpmRatio * 100.0).roundToInt()
            val sectionDesc = if (resume.sectionLabel.isNotBlank() && resume.sectionLabel != resume.sectionId) {
                "${resume.sectionLabel}（${resume.sectionId}）"
            } else {
                resume.sectionId
            }
            return AiCompanionInsight(
                badge = "✨ AI 琴伴 · 断点续练",
                title = "接着练《${resumeSong.title}》",
                detail = "上次练到 $sectionDesc · ${lastPct}% 速，本轮建议提至 ${nextPct}% 速；连续打卡 ${streakDays} 天，本地录音 ${safeTakesCount} 条。",
                hardwareHint = hardwareHint,
                primaryCtaLabel = "继续上次练习",
                actionTarget = CompanionActionTarget.RESUME_SONG,
                targetSongId = resumeSong.id
            )
        }

        // 2. Spaced-repetition due review skill.
        val dueSkill = learnerState.dueReviewSkills(nowMs).firstOrNull()
        if (dueSkill != null) {
            val skillName = LearnerEngine.displaySkillName(dueSkill.skillId)
            val masteryPct = (dueSkill.mastery * 100.0).roundToInt()
            return AiCompanionInsight(
                badge = "✨ AI 琴伴 · 遗忘曲线提醒",
                title = "建议复习：$skillName",
                detail = "该技能已到间隔复习节点（当前掌握度 ${masteryPct}%）；本周累计练琴 ${weekly.totalMinutes} 分钟（活跃 ${weekly.activeDays} 天），本地录音 ${safeTakesCount} 条。",
                hardwareHint = hardwareHint,
                primaryCtaLabel = "去自由弹练习",
                actionTarget = CompanionActionTarget.OPEN_PLAY
            )
        }

        // 3. First-time / beginner onboarding when no practice sessions have been recorded yet.
        if (learnerState.sessions.isEmpty() && clampedCourseDays < 7) {
            val (ctaLabel, target) = if (clampedCourseDays > 0) {
                "继续 7 天速通 (已完成 $clampedCourseDays/7 天)" to CompanionActionTarget.OPEN_COURSE
            } else {
                "打开智能调音台" to CompanionActionTarget.OPEN_TUNER
            }
            return AiCompanionInsight(
                badge = "✨ AI 琴伴 · 新手起步",
                title = "先把琴弦调准，再开启 7 天速通",
                detail = "7 天速通已完成 $clampedCourseDays/7 天，当前暂无曲目实测记录（本地录音 ${safeTakesCount} 条）。先校好标准音高，再每天 5 分钟稳步建立手感。",
                hardwareHint = hardwareHint,
                primaryCtaLabel = ctaLabel,
                actionTarget = target
            )
        }

        // 4. Weekly summary + top song recommendation.
        val recentSongIds = learnerState.sessions
            .takeLast(5)
            .flatMap { session -> session.attempts.map { it.songId } }
            .toSet()
        val topRec = LearnerEngine.recommendTop3(
            songs = songs,
            profile = learnerState.profile,
            skills = learnerState.skills,
            recentSongIds = recentSongIds
        ).firstOrNull()
        val planText = weekly.nextWeekPlan.firstOrNull() ?: weekly.narrativeSummary

        return if (topRec != null) {
            AiCompanionInsight(
                badge = "✨ AI 琴伴 · 本周练琴洞察",
                title = "推荐练《${topRec.song.title}》· 本周 ${weekly.totalMinutes} 分钟",
                detail = "${topRec.reason}；$planText（本周活跃 ${weekly.activeDays} 天，本地录音 ${safeTakesCount} 条）。",
                hardwareHint = hardwareHint,
                primaryCtaLabel = "弹奏推荐曲目",
                actionTarget = CompanionActionTarget.RESUME_SONG,
                targetSongId = topRec.song.id
            )
        } else {
            AiCompanionInsight(
                badge = "✨ AI 琴伴 · 本周练琴洞察",
                title = "本周已累计 ${weekly.totalMinutes} 分钟 · ${weekly.activeDays} 天打卡",
                detail = "$planText（本周完成 ${weekly.sessionsCount} 次练习，本地录音 ${safeTakesCount} 条）。",
                hardwareHint = hardwareHint,
                primaryCtaLabel = "浏览精选曲库",
                actionTarget = CompanionActionTarget.OPEN_LIBRARY
            )
        }
    }

    private fun resolveHardwareHint(outputRouteLabel: String): String {
        return when {
            outputRouteLabel.contains("USB", ignoreCase = true) ->
                "🔌 已连接 USB 外置声卡，推荐 48kHz 原声监听"
            outputRouteLabel.contains("有线", ignoreCase = true) ||
                outputRouteLabel.contains("Wired", ignoreCase = true) ->
                "🎧 已连接有线耳机，低延迟与抗啸叫状态良好"
            outputRouteLabel.contains("蓝牙", ignoreCase = true) ||
                outputRouteLabel.contains("Bluetooth", ignoreCase = true) ->
                "📶 蓝牙音频存在无线延迟，跟弹建议改用有线或扬声器"
            else ->
                "🔊 当前使用手机扬声器，拨弦后建议靠近麦克风收音"
        }
    }
}

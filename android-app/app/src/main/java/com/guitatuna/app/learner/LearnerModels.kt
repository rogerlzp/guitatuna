package com.guitatuna.app.learner

import com.guitatuna.app.core.HomeworkAssignment
import com.guitatuna.app.data.SongItem

enum class SelfLevel(val labelZh: String, val descZh: String) {
    UNSET("未设置", "跳过，按零基础推荐"),
    BEGINNER("零基础", "刚拿琴，想从最简单的开放和弦开始"),
    FEW_CHORDS("会几个和弦", "认识 C / G / Am / Em，但换和弦还不够稳"),
    STRUM_SING("能弹唱几首", "能弹唱简单民谣，想提速或攻克横按"),
    ADVANCED("进阶玩家", "想练指弹技巧、推弦揉弦音准与复杂节奏")
}

enum class SkillCategory(val labelZh: String) {
    CHORD("和弦"),
    CHANGE("换把"),
    RHYTHM("节奏"),
    TECH("技巧"),
    PITCH("音准"),
    EAR("练耳")
}

enum class SkillStage(val labelZh: String) {
    UNSEEN("未接触"),
    LEARNING("在练"),
    OK("会了"),
    MASTERED("熟练")
}

enum class PracticeMode(val labelZh: String) {
    LISTEN("试听"),
    SLOW("慢速跟弹"),
    WAIT("等你模式"),
    FULL("原速合奏")
}

enum class RecommendationSlot {
    PLAY_NOW,
    LEARN_ONE,
    PREFERENCE_HOT
}

enum class EvidenceSource {
    MICROPHONE,
    SELF_REPORT,
    SIMULATED,
    VIRTUAL_GUITAR
}

data class LearnerProfile(
    val learnerId: String,
    val instrument: String = "guitar",
    val selfLevel: SelfLevel = SelfLevel.UNSET,
    val goals: List<String> = listOf("弹唱"),
    val weeklyTargetMinutes: Int = 60,
    val handedness: String = "right",
    val targetSongId: String? = null,
    val createdAtMs: Long = 0L,
    val accountId: String? = null,
    val reminderEnabled: Boolean = false,
    val reminderHour: Int = 20,
    val onboardingAnswered: Boolean = false,
    val displayName: String = "琴友",
    val avatarEmoji: String = "🎸",
    val splashSoundEnabled: Boolean = true,
    val analyticsOptIn: Boolean = true,
    val hasCompletedWelcome: Boolean = false,
    val lastActiveTab: String = "tuner",
    val sessionCount: Int = 0,
    val preferredTimbreMode: Int = 0,
    val preferredPlayLevel: Int = 4,
    val themeMode: String = "dark"
)

data class SkillNode(
    val skillId: String,
    val displayName: String,
    val category: SkillCategory,
    val prerequisites: List<String> = emptyList(),
    val difficulty: Int = 1
)

data class SkillState(
    val skillId: String,
    val mastery: Double = 0.0,
    val stage: SkillStage = SkillStage.UNSEEN,
    val evidenceCount: Int = 0,
    val distinctDays: Set<String> = emptySet(),
    val lastPracticedAtMs: Long = 0L,
    val nextReviewAtMs: Long = 0L,
    val reviewStep: Int = 0,
    val bestChangeMs: Int? = null,
    val accuracy: Double? = null,
    val timingStdMs: Double? = null
)

data class SongSection(
    val sectionId: String,
    val label: String,
    val barStart: Int,
    val barEnd: Int,
    val sectionSkills: List<String>,
    val hardestChange: String?,
    val chords: List<String>
)

data class AdaptiveArrangement(
    val arrangementId: String,
    val songId: String,
    val type: String,
    val difficulty: Int,
    val key: String,
    val capo: Int,
    val transposeSemitones: Int,
    val bpm: Int,
    val simplifyBarre: Boolean,
    val chords: List<String>,
    val requiredSkills: List<String>,
    val missingSkills: List<String>,
    val license: String,
    val source: String,
    val adaptationReason: String? = null
)

data class PracticeIssue(
    val issueCode: String,
    val bar: Int?,
    val title: String,
    val detail: String,
    val confidence: Double,
    val drillTitle: String,
    val drillChords: List<String>,
    val drillBpm: Int,
    val drillDurationSec: Int = 60
)

data class PracticeAttempt(
    val attemptId: String,
    val timestampMs: Long,
    val songId: String,
    val songTitle: String,
    val arrangementId: String,
    val sectionId: String,
    val sectionLabel: String,
    val bpmRatio: Double,
    val mode: PracticeMode,
    val chordAccuracy: Double,
    val changeLatencyMs: Int,
    val timingMeanMs: Double,
    val timingStdMs: Double,
    val completion: Double,
    val confidence: Double,
    val primaryIssue: PracticeIssue?,
    val issues: List<PracticeIssue>,
    val userDisputed: Boolean = false,
    val evidenceSource: EvidenceSource = EvidenceSource.MICROPHONE
)

data class PracticeSession(
    val sessionId: String,
    val startedAtMs: Long,
    val durationSec: Int,
    val entry: String,
    val attempts: List<PracticeAttempt>
)

data class ResumePointer(
    val songId: String,
    val songTitle: String,
    val arrangementId: String,
    val sectionId: String,
    val sectionLabel: String,
    val lastBpmRatio: Double,
    val nextSuggestedBpmRatio: Double,
    val lastMode: PracticeMode,
    val transposeSemitones: Int = 0,
    val simplifyBarre: Boolean = false,
    val updatedAtMs: Long
)

data class DailyLog(
    val date: String,
    val minutes: Int,
    val sessions: Int,
    val goalMet: Boolean,
    val virtualGuitarMinutes: Int = 0
)

data class DeviceCalibration(
    val inputLatencyMs: Int = 45,
    val outputLatencyMs: Int = 35,
    val audioRoute: String = "speaker",
    val micGainProfile: Double = 1.0,
    val calibratedAtMs: Long = 0L,
    val isCalibrated: Boolean = false,
    val noiseFloorDbfs: Double = -60.0,
    val recommendedRmsGate: Double = 0.014,
    val calibratedDeviceModel: String = ""
) {
    val roundTripLatencyMs: Int
        get() = inputLatencyMs + outputLatencyMs

    fun matchesDevice(currentDeviceTag: String): Boolean =
        isCalibrated && (calibratedDeviceModel.isBlank() || calibratedDeviceModel.equals(currentDeviceTag, ignoreCase = true))

    fun effectiveRmsGateForDevice(currentDeviceTag: String): Double =
        if (matchesDevice(currentDeviceTag)) recommendedRmsGate.coerceIn(0.008, 0.032) else 0.014

    fun effectiveRoundTripLatencyForDevice(currentDeviceTag: String, fallbackMs: Int = 80): Int =
        if (matchesDevice(currentDeviceTag)) roundTripLatencyMs.coerceIn(10, 700) else fallbackMs
}

data class WeeklyReport(
    val periodLabel: String,
    val totalMinutes: Int,
    val activeDays: Int,
    val streakDays: Int,
    val sessionsCount: Int,
    val newlyMasteredSkills: List<String>,
    val bestImprovementText: String,
    val songsPracticed: List<String>,
    val songsCompleted: List<String>,
    val nextWeekPlan: List<String>,
    val narrativeSummary: String
)

data class RecommendationCard(
    val slotType: RecommendationSlot,
    val badge: String,
    val reason: String,
    val song: SongItem,
    val arrangement: AdaptiveArrangement,
    val missingChord: String?,
    val unlockCount: Int,
    val score: Double
)

data class PracticeLaunchConfig(
    val entry: String,
    val initialSectionId: String? = null,
    val initialSpeed: Double? = null,
    val initialTranspose: Int = 0,
    val initialSimplify: Boolean = false,
    val initialMode: PracticeMode = PracticeMode.SLOW,
    val homework: HomeworkAssignment? = null
)

data class ScoredChordEvent(
    val bar: Int,
    val targetChord: String,
    val prevChord: String?,
    val detectedChord: String,
    val confidence: Double,
    val rawOffsetMs: Int,
    val changeLatencyMs: Int,
    val evidenceSource: EvidenceSource = EvidenceSource.MICROPHONE
)

data class LearnerState(
    val profile: LearnerProfile,
    val skills: Map<String, SkillState> = emptyMap(),
    val sessions: List<PracticeSession> = emptyList(),
    val resumePointer: ResumePointer? = null,
    val dailyLogs: Map<String, DailyLog> = emptyMap(),
    val calibration: DeviceCalibration = DeviceCalibration()
) {
    fun knownChordSymbols(): Set<String> {
        val out = LinkedHashSet<String>()
        skills.values.forEach { st ->
            if (st.skillId.startsWith("chord:") && (st.stage == SkillStage.OK || st.stage == SkillStage.MASTERED)) {
                out.add(LearnerEngine.skillIdToChordSymbol(st.skillId))
            }
        }
        return out
    }

    fun learningOrKnownChordSymbols(): Set<String> {
        val out = LinkedHashSet<String>()
        skills.values.forEach { st ->
            if (st.skillId.startsWith("chord:") && st.stage != SkillStage.UNSEEN) {
                out.add(LearnerEngine.skillIdToChordSymbol(st.skillId))
            }
        }
        return out
    }

    fun dueReviewSkills(nowMs: Long): List<SkillState> {
        return skills.values
            .filter { it.stage != SkillStage.UNSEEN && it.nextReviewAtMs > 0L && it.nextReviewAtMs <= nowMs }
            .sortedBy { it.nextReviewAtMs }
    }

    fun streakDays(todayStr: String): Int {
        return LearnerEngine.computeStreakDays(dailyLogs, todayStr)
    }
}

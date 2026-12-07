package com.guitatuna.app.learner

import android.content.Context
import java.io.File
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * 离线优先学习者数据仓库：
 * - 全部数据默认保存在 App 私有目录 daishu_learner_state.json，不强制注册，不上传音频；
 * - 原子写入防损坏，提供线程安全的状态读写与更新入口。
 */
class LearnerRepository(context: Context) {

    private val appContext = context.applicationContext
    private val stateFile = File(appContext.filesDir, "daishu_learner_state.json")
    private val lock = Any()

    fun load(): LearnerState {
        synchronized(lock) {
            if (stateFile.exists()) {
                try {
                    val text = stateFile.readText(Charsets.UTF_8)
                    if (text.isNotBlank()) {
                        return LearnerSerializer.fromJson(text)
                    }
                } catch (_: Throwable) {
                }
            }
            val now = System.currentTimeMillis()
            val fresh = LearnerState(
                profile = LearnerProfile(
                    learnerId = "ds_${UUID.randomUUID().toString().replace("-", "").take(12)}",
                    createdAtMs = now
                )
            )
            saveLocked(fresh)
            return fresh
        }
    }

    fun save(state: LearnerState): LearnerState {
        synchronized(lock) {
            saveLocked(state)
            return state
        }
    }

    fun updateProfile(
        selfLevel: SelfLevel? = null,
        instrument: String? = null,
        onboardingAnswered: Boolean? = null,
        reminderEnabled: Boolean? = null,
        reminderHour: Int? = null,
        targetSongId: String? = null
    ): LearnerState {
        synchronized(lock) {
            val cur = load()
            val now = System.currentTimeMillis()
            val today = LearnerEngine.formatDateUtc8(now)
            val nextLevel = selfLevel ?: cur.profile.selfLevel
            val nextProfile = cur.profile.copy(
                selfLevel = nextLevel,
                instrument = instrument ?: cur.profile.instrument,
                onboardingAnswered = onboardingAnswered ?: cur.profile.onboardingAnswered,
                reminderEnabled = reminderEnabled ?: cur.profile.reminderEnabled,
                reminderHour = (reminderHour ?: cur.profile.reminderHour).coerceIn(8, 21),
                targetSongId = targetSongId ?: cur.profile.targetSongId
            )

            var nextSkills = cur.skills
            if (selfLevel != null && cur.skills.isEmpty()) {
                nextSkills = LearnerEngine.seedSkillsForSelfLevel(selfLevel, now, today)
            }

            return saveLocked(cur.copy(profile = nextProfile, skills = nextSkills))
        }
    }

    fun markSkillSelfReported(skillId: String): LearnerState {
        synchronized(lock) {
            val cur = load()
            val now = System.currentTimeMillis()
            val today = LearnerEngine.formatDateUtc8(now)
            val updated = LearnerEngine.updateSkillState(
                current = cur.skills[skillId],
                skillId = skillId,
                result = 0.85,
                confidence = 0.70,
                isSelfReport = true,
                nowMs = now,
                dateStr = today
            )
            val nextSkills = LinkedHashMap(cur.skills).apply { put(skillId, updated) }
            return saveLocked(cur.copy(skills = nextSkills))
        }
    }

    fun saveCalibration(
        inputLatencyMs: Int,
        outputLatencyMs: Int,
        audioRoute: String,
        micGainProfile: Double = 1.0
    ): LearnerState {
        synchronized(lock) {
            val cur = load()
            val cal = DeviceCalibration(
                inputLatencyMs = inputLatencyMs.coerceIn(5, 350),
                outputLatencyMs = outputLatencyMs.coerceIn(5, 350),
                audioRoute = audioRoute,
                micGainProfile = micGainProfile,
                calibratedAtMs = System.currentTimeMillis(),
                isCalibrated = true
            )
            return saveLocked(cur.copy(calibration = cal))
        }
    }

    fun recordPracticeAttempt(
        attempt: PracticeAttempt,
        events: List<ScoredChordEvent>,
        sessionEntry: String,
        sessionDurationSec: Int,
        transposeSemitones: Int,
        simplifyBarre: Boolean
    ): LearnerState {
        synchronized(lock) {
            val cur = load()
            val now = attempt.timestampMs
            val today = LearnerEngine.formatDateUtc8(now)
            val nextSkills = LinkedHashMap(cur.skills)

            if (attempt.confidence >= 0.55) {
                val validEvents = events.filter { it.confidence >= 0.55 }
                val byChord = validEvents.groupBy { it.targetChord }
                byChord.forEach { (ch, grp) ->
                    val sid = LearnerEngine.chordSymbolToSkillId(ch)
                    val acc = grp.count { it.detectedChord == it.targetChord }.toDouble() / grp.size
                    val avgConf = grp.map { it.confidence }.average()
                    nextSkills[sid] = LearnerEngine.updateSkillState(
                        current = nextSkills[sid],
                        skillId = sid,
                        result = acc,
                        confidence = avgConf,
                        isSelfReport = false,
                        nowMs = now,
                        dateStr = today,
                        accuracy = acc,
                        timingStdMs = attempt.timingStdMs
                    )
                }

                val byChange = validEvents
                    .filter { !it.prevChord.isNullOrEmpty() && it.prevChord != it.targetChord }
                    .groupBy { "${it.prevChord}>${it.targetChord}" }
                byChange.forEach { (pair, grp) ->
                    val sid = "change:$pair"
                    val acc = grp.count { it.detectedChord == it.targetChord }.toDouble() / grp.size
                    val avgConf = grp.map { it.confidence }.average()
                    val avgLat = grp.map { it.changeLatencyMs }.filter { it > 0 }
                        .let { if (it.isEmpty()) null else it.average().roundToInt() }
                    nextSkills[sid] = LearnerEngine.updateSkillState(
                        current = nextSkills[sid],
                        skillId = sid,
                        result = acc,
                        confidence = avgConf,
                        isSelfReport = false,
                        nowMs = now,
                        dateStr = today,
                        changeLatencyMs = avgLat,
                        accuracy = acc
                    )
                }
            }

            val minsToAdd = max(1, (sessionDurationSec / 60.0).roundToInt())
            val prevLog = cur.dailyLogs[today] ?: DailyLog(today, 0, 0, false)
            val dailyTarget = max(5, cur.profile.weeklyTargetMinutes / 5)
            val nextMinutes = prevLog.minutes + minsToAdd
            val nextDaily = LinkedHashMap(cur.dailyLogs).apply {
                put(
                    today,
                    prevLog.copy(
                        minutes = nextMinutes,
                        sessions = prevLog.sessions + 1,
                        goalMet = nextMinutes >= dailyTarget
                    )
                )
            }

            val newSession = PracticeSession(
                sessionId = "sess_${now}",
                startedAtMs = now - sessionDurationSec * 1000L,
                durationSec = sessionDurationSec.coerceAtLeast(15),
                entry = sessionEntry,
                attempts = listOf(attempt)
            )
            val nextSessions = (cur.sessions + newSession).takeLast(60)

            val suggestedNext = if (attempt.chordAccuracy >= 0.85 && attempt.confidence >= 0.60) {
                LearnerEngine.nextSuggestedSpeed(attempt.bpmRatio)
            } else {
                attempt.bpmRatio
            }
            val nextResume = ResumePointer(
                songId = attempt.songId,
                songTitle = attempt.songTitle,
                arrangementId = attempt.arrangementId,
                sectionId = attempt.sectionId,
                sectionLabel = attempt.sectionLabel,
                lastBpmRatio = attempt.bpmRatio,
                nextSuggestedBpmRatio = suggestedNext,
                lastMode = attempt.mode,
                transposeSemitones = transposeSemitones,
                simplifyBarre = simplifyBarre,
                updatedAtMs = now
            )

            return saveLocked(
                cur.copy(
                    skills = nextSkills,
                    sessions = nextSessions,
                    resumePointer = nextResume,
                    dailyLogs = nextDaily
                )
            )
        }
    }

    fun recordQuickDrillOrPitch(
        skillIds: List<String>,
        result: Double,
        minutes: Int = 1,
        entry: String = "drill"
    ): LearnerState {
        synchronized(lock) {
            val cur = load()
            val now = System.currentTimeMillis()
            val today = LearnerEngine.formatDateUtc8(now)
            val nextSkills = LinkedHashMap(cur.skills)
            skillIds.forEach { sid ->
                nextSkills[sid] = LearnerEngine.updateSkillState(
                    current = nextSkills[sid],
                    skillId = sid,
                    result = result,
                    confidence = 0.78,
                    isSelfReport = false,
                    nowMs = now,
                    dateStr = today
                )
            }
            val prevLog = cur.dailyLogs[today] ?: DailyLog(today, 0, 0, false)
            val dailyTarget = max(5, cur.profile.weeklyTargetMinutes / 5)
            val nextMins = prevLog.minutes + minutes.coerceAtLeast(1)
            val nextDaily = LinkedHashMap(cur.dailyLogs).apply {
                put(
                    today,
                    prevLog.copy(
                        minutes = nextMins,
                        sessions = prevLog.sessions + 1,
                        goalMet = nextMins >= dailyTarget
                    )
                )
            }
            val sess = PracticeSession(
                sessionId = "sess_${entry}_$now",
                startedAtMs = now - minutes * 60_000L,
                durationSec = minutes * 60,
                entry = entry,
                attempts = emptyList()
            )
            return saveLocked(
                cur.copy(
                    skills = nextSkills,
                    sessions = (cur.sessions + sess).takeLast(60),
                    dailyLogs = nextDaily
                )
            )
        }
    }

    fun disputeAttempt(attemptId: String): LearnerState {
        synchronized(lock) {
            val cur = load()
            val nextSessions = cur.sessions.map { sess ->
                sess.copy(
                    attempts = sess.attempts.map { att ->
                        if (att.attemptId == attemptId) att.copy(userDisputed = true) else att
                    }
                )
            }
            return saveLocked(cur.copy(sessions = nextSessions))
        }
    }

    private fun saveLocked(state: LearnerState): LearnerState {
        try {
            val tmp = File(stateFile.parentFile, "daishu_learner_state.tmp")
            tmp.writeText(LearnerSerializer.toJson(state), Charsets.UTF_8)
            if (!tmp.renameTo(stateFile)) {
                stateFile.writeText(LearnerSerializer.toJson(state), Charsets.UTF_8)
                tmp.delete()
            }
        } catch (_: Throwable) {
        }
        return state
    }
}

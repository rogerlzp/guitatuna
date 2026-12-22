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
        targetSongId: String? = null,
        displayName: String? = null,
        avatarEmoji: String? = null,
        splashSoundEnabled: Boolean? = null,
        analyticsOptIn: Boolean? = null,
        hasCompletedWelcome: Boolean? = null,
        lastActiveTab: String? = null,
        preferredTimbreMode: Int? = null,
        preferredPlayLevel: Int? = null,
        weeklyTargetMinutes: Int? = null,
        handedness: String? = null,
        themeMode: String? = null
    ): LearnerState {
        synchronized(lock) {
            val cur = load()
            val now = System.currentTimeMillis()
            val today = LearnerEngine.formatLocalDate(now)
            val nextLevel = selfLevel ?: cur.profile.selfLevel
            val nextProfile = cur.profile.copy(
                selfLevel = nextLevel,
                instrument = instrument ?: cur.profile.instrument,
                onboardingAnswered = onboardingAnswered ?: cur.profile.onboardingAnswered,
                reminderEnabled = reminderEnabled ?: cur.profile.reminderEnabled,
                reminderHour = (reminderHour ?: cur.profile.reminderHour).coerceIn(8, 21),
                targetSongId = targetSongId ?: cur.profile.targetSongId,
                displayName = displayName?.trim()?.take(16)?.ifEmpty { "琴友" } ?: cur.profile.displayName,
                avatarEmoji = avatarEmoji?.takeIf { it.isNotBlank() } ?: cur.profile.avatarEmoji,
                splashSoundEnabled = splashSoundEnabled ?: cur.profile.splashSoundEnabled,
                analyticsOptIn = analyticsOptIn ?: cur.profile.analyticsOptIn,
                hasCompletedWelcome = hasCompletedWelcome ?: cur.profile.hasCompletedWelcome,
                lastActiveTab = lastActiveTab?.takeIf { it.isNotBlank() } ?: cur.profile.lastActiveTab,
                preferredTimbreMode = (preferredTimbreMode ?: cur.profile.preferredTimbreMode).coerceIn(0, 4),
                preferredPlayLevel = (preferredPlayLevel ?: cur.profile.preferredPlayLevel).coerceIn(1, 4),
                weeklyTargetMinutes = (weeklyTargetMinutes ?: cur.profile.weeklyTargetMinutes).coerceIn(15, 360),
                handedness = handedness?.takeIf { it == "left" || it == "right" } ?: cur.profile.handedness,
                themeMode = themeMode?.takeIf { it == "light" || it == "dark" } ?: cur.profile.themeMode
            )

            var nextSkills = cur.skills
            if (selfLevel != null && cur.skills.isEmpty()) {
                nextSkills = LearnerEngine.seedSkillsForSelfLevel(selfLevel, now, today)
            }

            return saveLocked(cur.copy(profile = nextProfile, skills = nextSkills))
        }
    }

    fun incrementSessionCount(): LearnerState {
        synchronized(lock) {
            val cur = load()
            val nextProfile = cur.profile.copy(sessionCount = (cur.profile.sessionCount + 1).coerceAtLeast(1))
            return saveLocked(cur.copy(profile = nextProfile))
        }
    }

    fun exportStateJson(): String {
        synchronized(lock) {
            return LearnerSerializer.toJson(load())
        }
    }

    fun resetLocalData(): LearnerState {
        synchronized(lock) {
            val now = System.currentTimeMillis()
            val fresh = LearnerState(
                profile = LearnerProfile(
                    learnerId = "ds_${UUID.randomUUID().toString().replace("-", "").take(12)}",
                    createdAtMs = now,
                    hasCompletedWelcome = true
                )
            )
            return saveLocked(fresh)
        }
    }

    fun markSkillSelfReported(skillId: String): LearnerState {
        synchronized(lock) {
            val cur = load()
            val now = System.currentTimeMillis()
            val today = LearnerEngine.formatLocalDate(now)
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
            val deviceTag = currentDeviceTag()
            val cal = cur.calibration.copy(
                inputLatencyMs = inputLatencyMs.coerceIn(5, 350),
                outputLatencyMs = outputLatencyMs.coerceIn(5, 350),
                audioRoute = audioRoute,
                micGainProfile = micGainProfile,
                calibratedAtMs = System.currentTimeMillis(),
                isCalibrated = true,
                calibratedDeviceModel = deviceTag.ifBlank { cur.calibration.calibratedDeviceModel }
            )
            return saveLocked(cur.copy(calibration = cal))
        }
    }

    fun saveAcousticCalibration(
        inputLatencyMs: Int,
        outputLatencyMs: Int,
        audioRoute: String,
        noiseFloorDbfs: Double,
        recommendedRmsGate: Double,
        calibratedDeviceModel: String = currentDeviceTag(),
        micGainProfile: Double = 1.0
    ): LearnerState {
        synchronized(lock) {
            val cur = load()
            val measuredRt = inputLatencyMs + outputLatencyMs
            val inLat = if (measuredRt > 0) inputLatencyMs.coerceIn(5, 350) else cur.calibration.inputLatencyMs
            val outLat = if (measuredRt > 0) outputLatencyMs.coerceIn(5, 350) else cur.calibration.outputLatencyMs
            val cal = DeviceCalibration(
                inputLatencyMs = inLat,
                outputLatencyMs = outLat,
                audioRoute = audioRoute,
                micGainProfile = micGainProfile,
                calibratedAtMs = System.currentTimeMillis(),
                isCalibrated = true,
                noiseFloorDbfs = noiseFloorDbfs.coerceIn(-96.0, 0.0),
                recommendedRmsGate = recommendedRmsGate.coerceIn(0.008, 0.032),
                calibratedDeviceModel = calibratedDeviceModel
            )
            return saveLocked(cur.copy(calibration = cal))
        }
    }

    private fun currentDeviceTag(): String {
        val m = runCatching { android.os.Build.MANUFACTURER }.getOrNull().orEmpty()
        val d = runCatching { android.os.Build.MODEL }.getOrNull().orEmpty()
        return "$m:$d".trim(':')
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
            val hasOnlySimulatedEvents =
                (attempt.evidenceSource == EvidenceSource.SIMULATED && events.isEmpty()) ||
                (events.isNotEmpty() && events.all { it.evidenceSource == EvidenceSource.SIMULATED })
            if (hasOnlySimulatedEvents) {
                return cur
            }

            val now = attempt.timestampMs
            val today = LearnerEngine.formatLocalDate(now)
            val nextSkills = LinkedHashMap(cur.skills)

            if (attempt.confidence >= 0.55) {
                val validEvents = events.filter {
                    it.evidenceSource == EvidenceSource.MICROPHONE && it.confidence >= 0.55
                }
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
            val today = LearnerEngine.formatLocalDate(now)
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

    /**
     * 记录全屏虚拟吉他连弹练习（记入 virtualGuitarMinutes 与学习日志，不污染真琴 SkillState 掌握度）
     */
    fun recordVirtualGuitarPractice(
        songId: String,
        songTitle: String,
        hitRatePercent: Int,
        bestCombo: Int,
        durationSec: Int
    ): LearnerState {
        synchronized(lock) {
            val cur = load()
            val now = System.currentTimeMillis()
            val today = LearnerEngine.formatLocalDate(now)
            val minsToAdd = max(1, (durationSec / 60.0).roundToInt())
            val prevLog = cur.dailyLogs[today] ?: DailyLog(today, 0, 0, false)
            val dailyTarget = max(5, cur.profile.weeklyTargetMinutes / 5)
            val nextMins = prevLog.minutes + minsToAdd
            val nextDaily = LinkedHashMap(cur.dailyLogs).apply {
                put(
                    today,
                    prevLog.copy(
                        minutes = nextMins,
                        sessions = prevLog.sessions + 1,
                        goalMet = nextMins >= dailyTarget,
                        virtualGuitarMinutes = prevLog.virtualGuitarMinutes + minsToAdd
                    )
                )
            }
            val att = PracticeAttempt(
                attemptId = "vg_${now}",
                timestampMs = now,
                songId = songId,
                songTitle = songTitle,
                arrangementId = "vg_stage",
                sectionId = "sec_play_along",
                sectionLabel = "全屏拟真连弹 · 最高连击 $bestCombo",
                bpmRatio = 1.0,
                mode = PracticeMode.WAIT,
                chordAccuracy = (hitRatePercent.coerceIn(0, 100) / 100.0),
                changeLatencyMs = 0,
                timingMeanMs = 0.0,
                timingStdMs = 0.0,
                completion = 1.0,
                confidence = 1.0,
                primaryIssue = null,
                issues = emptyList(),
                userDisputed = false,
                evidenceSource = EvidenceSource.VIRTUAL_GUITAR
            )
            val sess = PracticeSession(
                sessionId = "sess_vg_$now",
                startedAtMs = now - durationSec.coerceAtLeast(15) * 1000L,
                durationSec = durationSec.coerceAtLeast(15),
                entry = "virtual_guitar_stage",
                attempts = listOf(att)
            )
            return saveLocked(
                cur.copy(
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

package com.guitatuna.app.learner

/**
 * 纯 Kotlin 轻量 JSON 编解码器（零 android.* / org.json.* 依赖，100% JVM 单元测试兼容）。
 */
object LearnerSerializer {

    fun toJson(state: LearnerState): String {
        val sb = StringBuilder(2048)
        sb.append('{')
        sb.append("\"profile\":")
        appendProfile(sb, state.profile)
        sb.append(",\"calibration\":")
        appendCalibration(sb, state.calibration)
        sb.append(",\"resumePointer\":")
        if (state.resumePointer == null) sb.append("null") else appendResumePointer(sb, state.resumePointer)
        sb.append(",\"skills\":[")
        state.skills.values.forEachIndexed { idx, s ->
            if (idx > 0) sb.append(',')
            appendSkillState(sb, s)
        }
        sb.append("],\"dailyLogs\":[")
        state.dailyLogs.values.forEachIndexed { idx, d ->
            if (idx > 0) sb.append(',')
            appendDailyLog(sb, d)
        }
        sb.append("],\"sessions\":[")
        state.sessions.forEachIndexed { idx, sess ->
            if (idx > 0) sb.append(',')
            appendSession(sb, sess)
        }
        sb.append("]}")
        return sb.toString()
    }

    fun fromJson(json: String): LearnerState {
        val root = Parser(json).parseValue() as? Map<*, *> ?: error("Invalid root JSON")
        val profile = parseProfile(root["profile"] as? Map<*, *>)
        val calibration = parseCalibration(root["calibration"] as? Map<*, *>)
        val resume = (root["resumePointer"] as? Map<*, *>)?.let { parseResumePointer(it) }

        val skillsMap = LinkedHashMap<String, SkillState>()
        (root["skills"] as? List<*>)?.forEach { item ->
            val m = item as? Map<*, *> ?: return@forEach
            val st = parseSkillState(m)
            skillsMap[st.skillId] = st
        }

        val dailyMap = LinkedHashMap<String, DailyLog>()
        (root["dailyLogs"] as? List<*>)?.forEach { item ->
            val m = item as? Map<*, *> ?: return@forEach
            val dl = parseDailyLog(m)
            dailyMap[dl.date] = dl
        }

        val sessions = ArrayList<PracticeSession>()
        (root["sessions"] as? List<*>)?.forEach { item ->
            val m = item as? Map<*, *> ?: return@forEach
            sessions.add(parseSession(m))
        }

        return LearnerState(
            profile = profile,
            skills = skillsMap,
            sessions = sessions,
            resumePointer = resume,
            dailyLogs = dailyMap,
            calibration = calibration
        )
    }

    private fun appendProfile(sb: StringBuilder, p: LearnerProfile) {
        sb.append('{')
        appendKv(sb, "learnerId", p.learnerId); sb.append(',')
        appendKv(sb, "instrument", p.instrument); sb.append(',')
        appendKv(sb, "selfLevel", p.selfLevel.name); sb.append(',')
        sb.append("\"goals\":"); appendStringList(sb, p.goals); sb.append(',')
        appendKv(sb, "weeklyTargetMinutes", p.weeklyTargetMinutes); sb.append(',')
        appendKv(sb, "handedness", p.handedness); sb.append(',')
        appendNullableKv(sb, "targetSongId", p.targetSongId); sb.append(',')
        appendKv(sb, "createdAtMs", p.createdAtMs); sb.append(',')
        appendNullableKv(sb, "accountId", p.accountId); sb.append(',')
        appendKv(sb, "reminderEnabled", p.reminderEnabled); sb.append(',')
        appendKv(sb, "reminderHour", p.reminderHour); sb.append(',')
        appendKv(sb, "onboardingAnswered", p.onboardingAnswered); sb.append(',')
        appendKv(sb, "displayName", p.displayName); sb.append(',')
        appendKv(sb, "avatarEmoji", p.avatarEmoji); sb.append(',')
        appendKv(sb, "splashSoundEnabled", p.splashSoundEnabled); sb.append(',')
        appendKv(sb, "analyticsOptIn", p.analyticsOptIn); sb.append(',')
        appendKv(sb, "hasCompletedWelcome", p.hasCompletedWelcome); sb.append(',')
        appendKv(sb, "lastActiveTab", p.lastActiveTab); sb.append(',')
        appendKv(sb, "sessionCount", p.sessionCount); sb.append(',')
        appendKv(sb, "preferredTimbreMode", p.preferredTimbreMode); sb.append(',')
        appendKv(sb, "preferredPlayLevel", p.preferredPlayLevel); sb.append(',')
        appendKv(sb, "themeMode", if (p.themeMode == "light") "light" else "dark")
        sb.append('}')
    }

    private fun appendCalibration(sb: StringBuilder, c: DeviceCalibration) {
        sb.append('{')
        appendKv(sb, "inputLatencyMs", c.inputLatencyMs); sb.append(',')
        appendKv(sb, "outputLatencyMs", c.outputLatencyMs); sb.append(',')
        appendKv(sb, "audioRoute", c.audioRoute); sb.append(',')
        appendKv(sb, "micGainProfile", c.micGainProfile); sb.append(',')
        appendKv(sb, "calibratedAtMs", c.calibratedAtMs); sb.append(',')
        appendKv(sb, "isCalibrated", c.isCalibrated); sb.append(',')
        appendKv(sb, "noiseFloorDbfs", c.noiseFloorDbfs); sb.append(',')
        appendKv(sb, "recommendedRmsGate", c.recommendedRmsGate); sb.append(',')
        appendKv(sb, "calibratedDeviceModel", c.calibratedDeviceModel)
        sb.append('}')
    }

    private fun appendResumePointer(sb: StringBuilder, r: ResumePointer) {
        sb.append('{')
        appendKv(sb, "songId", r.songId); sb.append(',')
        appendKv(sb, "songTitle", r.songTitle); sb.append(',')
        appendKv(sb, "arrangementId", r.arrangementId); sb.append(',')
        appendKv(sb, "sectionId", r.sectionId); sb.append(',')
        appendKv(sb, "sectionLabel", r.sectionLabel); sb.append(',')
        appendKv(sb, "lastBpmRatio", r.lastBpmRatio); sb.append(',')
        appendKv(sb, "nextSuggestedBpmRatio", r.nextSuggestedBpmRatio); sb.append(',')
        appendKv(sb, "lastMode", r.lastMode.name); sb.append(',')
        appendKv(sb, "transposeSemitones", r.transposeSemitones); sb.append(',')
        appendKv(sb, "simplifyBarre", r.simplifyBarre); sb.append(',')
        appendKv(sb, "updatedAtMs", r.updatedAtMs)
        sb.append('}')
    }

    private fun appendSkillState(sb: StringBuilder, s: SkillState) {
        sb.append('{')
        appendKv(sb, "skillId", s.skillId); sb.append(',')
        appendKv(sb, "mastery", s.mastery); sb.append(',')
        appendKv(sb, "stage", s.stage.name); sb.append(',')
        appendKv(sb, "evidenceCount", s.evidenceCount); sb.append(',')
        sb.append("\"distinctDays\":"); appendStringList(sb, s.distinctDays.toList()); sb.append(',')
        appendKv(sb, "lastPracticedAtMs", s.lastPracticedAtMs); sb.append(',')
        appendKv(sb, "nextReviewAtMs", s.nextReviewAtMs); sb.append(',')
        appendKv(sb, "reviewStep", s.reviewStep); sb.append(',')
        appendNullableIntKv(sb, "bestChangeMs", s.bestChangeMs); sb.append(',')
        appendNullableDoubleKv(sb, "accuracy", s.accuracy); sb.append(',')
        appendNullableDoubleKv(sb, "timingStdMs", s.timingStdMs)
        sb.append('}')
    }

    private fun appendDailyLog(sb: StringBuilder, d: DailyLog) {
        sb.append('{')
        appendKv(sb, "date", d.date); sb.append(',')
        appendKv(sb, "minutes", d.minutes); sb.append(',')
        appendKv(sb, "sessions", d.sessions); sb.append(',')
        appendKv(sb, "goalMet", d.goalMet); sb.append(',')
        appendKv(sb, "virtualGuitarMinutes", d.virtualGuitarMinutes)
        sb.append('}')
    }

    private fun appendSession(sb: StringBuilder, s: PracticeSession) {
        sb.append('{')
        appendKv(sb, "sessionId", s.sessionId); sb.append(',')
        appendKv(sb, "startedAtMs", s.startedAtMs); sb.append(',')
        appendKv(sb, "durationSec", s.durationSec); sb.append(',')
        appendKv(sb, "entry", s.entry); sb.append(',')
        sb.append("\"attempts\":[")
        s.attempts.forEachIndexed { idx, a ->
            if (idx > 0) sb.append(',')
            appendAttempt(sb, a)
        }
        sb.append("]}")
    }

    private fun appendAttempt(sb: StringBuilder, a: PracticeAttempt) {
        sb.append('{')
        appendKv(sb, "attemptId", a.attemptId); sb.append(',')
        appendKv(sb, "timestampMs", a.timestampMs); sb.append(',')
        appendKv(sb, "songId", a.songId); sb.append(',')
        appendKv(sb, "songTitle", a.songTitle); sb.append(',')
        appendKv(sb, "arrangementId", a.arrangementId); sb.append(',')
        appendKv(sb, "sectionId", a.sectionId); sb.append(',')
        appendKv(sb, "sectionLabel", a.sectionLabel); sb.append(',')
        appendKv(sb, "bpmRatio", a.bpmRatio); sb.append(',')
        appendKv(sb, "mode", a.mode.name); sb.append(',')
        appendKv(sb, "chordAccuracy", a.chordAccuracy); sb.append(',')
        appendKv(sb, "changeLatencyMs", a.changeLatencyMs); sb.append(',')
        appendKv(sb, "timingMeanMs", a.timingMeanMs); sb.append(',')
        appendKv(sb, "timingStdMs", a.timingStdMs); sb.append(',')
        appendKv(sb, "completion", a.completion); sb.append(',')
        appendKv(sb, "confidence", a.confidence); sb.append(',')
        sb.append("\"primaryIssue\":")
        if (a.primaryIssue == null) sb.append("null") else appendIssue(sb, a.primaryIssue)
        sb.append(",\"issues\":[")
        a.issues.forEachIndexed { idx, iss ->
            if (idx > 0) sb.append(',')
            appendIssue(sb, iss)
        }
        sb.append("],")
        appendKv(sb, "userDisputed", a.userDisputed); sb.append(',')
        appendKv(sb, "evidenceSource", a.evidenceSource.name)
        sb.append('}')
    }

    private fun appendIssue(sb: StringBuilder, iss: PracticeIssue) {
        sb.append('{')
        appendKv(sb, "issueCode", iss.issueCode); sb.append(',')
        appendNullableIntKv(sb, "bar", iss.bar); sb.append(',')
        appendKv(sb, "title", iss.title); sb.append(',')
        appendKv(sb, "detail", iss.detail); sb.append(',')
        appendKv(sb, "confidence", iss.confidence); sb.append(',')
        appendKv(sb, "drillTitle", iss.drillTitle); sb.append(',')
        sb.append("\"drillChords\":"); appendStringList(sb, iss.drillChords); sb.append(',')
        appendKv(sb, "drillBpm", iss.drillBpm); sb.append(',')
        appendKv(sb, "drillDurationSec", iss.drillDurationSec)
        sb.append('}')
    }

    private fun appendKv(sb: StringBuilder, k: String, v: String) {
        appendStr(sb, k); sb.append(':'); appendStr(sb, v)
    }

    private fun appendNullableKv(sb: StringBuilder, k: String, v: String?) {
        appendStr(sb, k); sb.append(':')
        if (v == null) sb.append("null") else appendStr(sb, v)
    }

    private fun appendKv(sb: StringBuilder, k: String, v: Int) {
        appendStr(sb, k); sb.append(':').append(v)
    }

    private fun appendNullableIntKv(sb: StringBuilder, k: String, v: Int?) {
        appendStr(sb, k); sb.append(':').append(v?.toString() ?: "null")
    }

    private fun appendKv(sb: StringBuilder, k: String, v: Long) {
        appendStr(sb, k); sb.append(':').append(v)
    }

    private fun appendKv(sb: StringBuilder, k: String, v: Double) {
        appendStr(sb, k); sb.append(':').append(v)
    }

    private fun appendNullableDoubleKv(sb: StringBuilder, k: String, v: Double?) {
        appendStr(sb, k); sb.append(':').append(v?.toString() ?: "null")
    }

    private fun appendKv(sb: StringBuilder, k: String, v: Boolean) {
        appendStr(sb, k); sb.append(':').append(v)
    }

    private fun appendStringList(sb: StringBuilder, list: List<String>) {
        sb.append('[')
        list.forEachIndexed { idx, s ->
            if (idx > 0) sb.append(',')
            appendStr(sb, s)
        }
        sb.append(']')
    }

    private fun appendStr(sb: StringBuilder, s: String) {
        sb.append('"')
        for (ch in s) {
            when (ch) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> if (ch.code < 0x20) {
                    sb.append(String.format("\\u%04x", ch.code))
                } else {
                    sb.append(ch)
                }
            }
        }
        sb.append('"')
    }

    private fun parseProfile(m: Map<*, *>?): LearnerProfile {
        if (m == null) return LearnerProfile(learnerId = "ds_default")
        val levelName = m["selfLevel"] as? String ?: SelfLevel.UNSET.name
        val level = SelfLevel.values().firstOrNull { it.name == levelName } ?: SelfLevel.UNSET
        return LearnerProfile(
            learnerId = m["learnerId"] as? String ?: "ds_default",
            instrument = m["instrument"] as? String ?: "guitar",
            selfLevel = level,
            goals = (m["goals"] as? List<*>)?.mapNotNull { it as? String } ?: listOf("弹唱"),
            weeklyTargetMinutes = asInt(m["weeklyTargetMinutes"], 60),
            handedness = m["handedness"] as? String ?: "right",
            targetSongId = m["targetSongId"] as? String,
            createdAtMs = asLong(m["createdAtMs"], 0L),
            accountId = m["accountId"] as? String,
            reminderEnabled = m["reminderEnabled"] as? Boolean ?: false,
            reminderHour = asInt(m["reminderHour"], 20),
            onboardingAnswered = m["onboardingAnswered"] as? Boolean ?: false,
            displayName = (m["displayName"] as? String)?.takeIf { it.isNotBlank() } ?: "琴友",
            avatarEmoji = (m["avatarEmoji"] as? String)?.takeIf { it.isNotBlank() } ?: "🎸",
            splashSoundEnabled = m["splashSoundEnabled"] as? Boolean ?: true,
            analyticsOptIn = m["analyticsOptIn"] as? Boolean ?: true,
            hasCompletedWelcome = m["hasCompletedWelcome"] as? Boolean ?: false,
            lastActiveTab = (m["lastActiveTab"] as? String)?.takeIf { it.isNotBlank() } ?: "tuner",
            sessionCount = asInt(m["sessionCount"], 0).coerceAtLeast(0),
            preferredTimbreMode = asInt(m["preferredTimbreMode"], 0).coerceIn(0, 4),
            preferredPlayLevel = asInt(m["preferredPlayLevel"], 4).coerceIn(1, 4),
            themeMode = if (m["themeMode"] as? String == "light") "light" else "dark"
        )
    }

    private fun parseCalibration(m: Map<*, *>?): DeviceCalibration {
        if (m == null) return DeviceCalibration()
        return DeviceCalibration(
            inputLatencyMs = asInt(m["inputLatencyMs"], 45),
            outputLatencyMs = asInt(m["outputLatencyMs"], 35),
            audioRoute = m["audioRoute"] as? String ?: "speaker",
            micGainProfile = asDouble(m["micGainProfile"], 1.0),
            calibratedAtMs = asLong(m["calibratedAtMs"], 0L),
            isCalibrated = m["isCalibrated"] as? Boolean ?: false,
            noiseFloorDbfs = asDouble(m["noiseFloorDbfs"], -60.0),
            recommendedRmsGate = asDouble(m["recommendedRmsGate"], 0.014).coerceIn(0.008, 0.032),
            calibratedDeviceModel = m["calibratedDeviceModel"] as? String ?: ""
        )
    }

    private fun parseResumePointer(m: Map<*, *>): ResumePointer {
        val modeName = m["lastMode"] as? String ?: PracticeMode.SLOW.name
        val mode = PracticeMode.values().firstOrNull { it.name == modeName } ?: PracticeMode.SLOW
        return ResumePointer(
            songId = m["songId"] as? String ?: "",
            songTitle = m["songTitle"] as? String ?: "",
            arrangementId = m["arrangementId"] as? String ?: "",
            sectionId = m["sectionId"] as? String ?: "",
            sectionLabel = m["sectionLabel"] as? String ?: "",
            lastBpmRatio = asDouble(m["lastBpmRatio"], 0.75),
            nextSuggestedBpmRatio = asDouble(m["nextSuggestedBpmRatio"], 0.85),
            lastMode = mode,
            transposeSemitones = asInt(m["transposeSemitones"], 0),
            simplifyBarre = m["simplifyBarre"] as? Boolean ?: false,
            updatedAtMs = asLong(m["updatedAtMs"], 0L)
        )
    }

    private fun parseSkillState(m: Map<*, *>): SkillState {
        val stageName = m["stage"] as? String ?: SkillStage.UNSEEN.name
        val stage = SkillStage.values().firstOrNull { it.name == stageName } ?: SkillStage.UNSEEN
        val days = (m["distinctDays"] as? List<*>)?.mapNotNull { it as? String }?.toSet() ?: emptySet()
        return SkillState(
            skillId = m["skillId"] as? String ?: "",
            mastery = asDouble(m["mastery"], 0.0),
            stage = stage,
            evidenceCount = asInt(m["evidenceCount"], 0),
            distinctDays = days,
            lastPracticedAtMs = asLong(m["lastPracticedAtMs"], 0L),
            nextReviewAtMs = asLong(m["nextReviewAtMs"], 0L),
            reviewStep = asInt(m["reviewStep"], 0),
            bestChangeMs = (m["bestChangeMs"] as? Number)?.toInt(),
            accuracy = (m["accuracy"] as? Number)?.toDouble(),
            timingStdMs = (m["timingStdMs"] as? Number)?.toDouble()
        )
    }

    private fun parseDailyLog(m: Map<*, *>): DailyLog {
        return DailyLog(
            date = m["date"] as? String ?: "",
            minutes = asInt(m["minutes"], 0),
            sessions = asInt(m["sessions"], 0),
            goalMet = m["goalMet"] as? Boolean ?: false,
            virtualGuitarMinutes = asInt(m["virtualGuitarMinutes"], 0)
        )
    }

    private fun parseSession(m: Map<*, *>): PracticeSession {
        val atts = (m["attempts"] as? List<*>)?.mapNotNull {
            (it as? Map<*, *>)?.let { am -> parseAttempt(am) }
        } ?: emptyList()
        return PracticeSession(
            sessionId = m["sessionId"] as? String ?: "",
            startedAtMs = asLong(m["startedAtMs"], 0L),
            durationSec = asInt(m["durationSec"], 0),
            entry = m["entry"] as? String ?: "library",
            attempts = atts
        )
    }

    private fun parseAttempt(m: Map<*, *>): PracticeAttempt {
        val modeName = m["mode"] as? String ?: PracticeMode.SLOW.name
        val mode = PracticeMode.values().firstOrNull { it.name == modeName } ?: PracticeMode.SLOW
        val primary = (m["primaryIssue"] as? Map<*, *>)?.let { parseIssue(it) }
        val issues = (m["issues"] as? List<*>)?.mapNotNull { (it as? Map<*, *>)?.let { im -> parseIssue(im) } } ?: emptyList()
        val srcName = m["evidenceSource"] as? String ?: EvidenceSource.MICROPHONE.name
        val src = EvidenceSource.values().firstOrNull { it.name == srcName } ?: EvidenceSource.MICROPHONE
        return PracticeAttempt(
            attemptId = m["attemptId"] as? String ?: "",
            timestampMs = asLong(m["timestampMs"], 0L),
            songId = m["songId"] as? String ?: "",
            songTitle = m["songTitle"] as? String ?: "",
            arrangementId = m["arrangementId"] as? String ?: "",
            sectionId = m["sectionId"] as? String ?: "",
            sectionLabel = m["sectionLabel"] as? String ?: "",
            bpmRatio = asDouble(m["bpmRatio"], 1.0),
            mode = mode,
            chordAccuracy = asDouble(m["chordAccuracy"], 0.0),
            changeLatencyMs = asInt(m["changeLatencyMs"], 0),
            timingMeanMs = asDouble(m["timingMeanMs"], 0.0),
            timingStdMs = asDouble(m["timingStdMs"], 0.0),
            completion = asDouble(m["completion"], 0.0),
            confidence = asDouble(m["confidence"], 0.0),
            primaryIssue = primary,
            issues = issues,
            userDisputed = m["userDisputed"] as? Boolean ?: false,
            evidenceSource = src
        )
    }

    private fun parseIssue(m: Map<*, *>): PracticeIssue {
        return PracticeIssue(
            issueCode = m["issueCode"] as? String ?: "",
            bar = (m["bar"] as? Number)?.toInt(),
            title = m["title"] as? String ?: "",
            detail = m["detail"] as? String ?: "",
            confidence = asDouble(m["confidence"], 0.0),
            drillTitle = m["drillTitle"] as? String ?: "",
            drillChords = (m["drillChords"] as? List<*>)?.mapNotNull { it as? String } ?: emptyList(),
            drillBpm = asInt(m["drillBpm"], 60),
            drillDurationSec = asInt(m["drillDurationSec"], 60)
        )
    }

    private fun asInt(v: Any?, def: Int): Int = (v as? Number)?.toInt() ?: def
    private fun asLong(v: Any?, def: Long): Long = (v as? Number)?.toLong() ?: def
    private fun asDouble(v: Any?, def: Double): Double = (v as? Number)?.toDouble() ?: def

    private class Parser(private val s: String) {
        private var pos = 0

        fun parseValue(): Any? {
            skipWs()
            if (pos >= s.length) error("Unexpected EOF")
            return when (val ch = s[pos]) {
                '{' -> parseObject()
                '[' -> parseArray()
                '"' -> parseString()
                't', 'f' -> parseBoolean()
                'n' -> parseNull()
                else -> if (ch == '-' || ch.isDigit()) parseNumber() else error("Unexpected char $ch at $pos")
            }
        }

        private fun parseObject(): Map<String, Any?> {
            pos++ // {
            val map = LinkedHashMap<String, Any?>()
            skipWs()
            if (pos < s.length && s[pos] == '}') {
                pos++
                return map
            }
            while (pos < s.length) {
                skipWs()
                val key = parseString()
                skipWs()
                if (pos >= s.length || s[pos] != ':') error("Expected ':' at $pos")
                pos++
                val v = parseValue()
                map[key] = v
                skipWs()
                if (pos < s.length && s[pos] == ',') {
                    pos++
                } else if (pos < s.length && s[pos] == '}') {
                    pos++
                    return map
                } else {
                    error("Expected ',' or '}' at $pos")
                }
            }
            error("Unterminated object")
        }

        private fun parseArray(): List<Any?> {
            pos++ // [
            val list = ArrayList<Any?>()
            skipWs()
            if (pos < s.length && s[pos] == ']') {
                pos++
                return list
            }
            while (pos < s.length) {
                list.add(parseValue())
                skipWs()
                if (pos < s.length && s[pos] == ',') {
                    pos++
                } else if (pos < s.length && s[pos] == ']') {
                    pos++
                    return list
                } else {
                    error("Expected ',' or ']' at $pos")
                }
            }
            error("Unterminated array")
        }

        private fun parseString(): String {
            if (s[pos] != '"') error("Expected '\"' at $pos")
            pos++
            val sb = StringBuilder()
            while (pos < s.length) {
                val ch = s[pos++]
                if (ch == '"') return sb.toString()
                if (ch == '\\') {
                    if (pos >= s.length) error("Unterminated escape")
                    when (val esc = s[pos++]) {
                        '"' -> sb.append('"')
                        '\\' -> sb.append('\\')
                        '/' -> sb.append('/')
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        't' -> sb.append('\t')
                        'b' -> sb.append('\b')
                        'f' -> sb.append('\u000C')
                        'u' -> {
                            val hex = s.substring(pos, pos + 4)
                            pos += 4
                            sb.append(hex.toInt(16).toChar())
                        }
                        else -> sb.append(esc)
                    }
                } else {
                    sb.append(ch)
                }
            }
            error("Unterminated string")
        }

        private fun parseBoolean(): Boolean {
            return if (s.startsWith("true", pos)) {
                pos += 4; true
            } else if (s.startsWith("false", pos)) {
                pos += 5; false
            } else {
                error("Invalid boolean at $pos")
            }
        }

        private fun parseNull(): Any? {
            if (s.startsWith("null", pos)) {
                pos += 4; return null
            }
            error("Invalid null at $pos")
        }

        private fun parseNumber(): Number {
            val start = pos
            if (s[pos] == '-') pos++
            while (pos < s.length && s[pos].isDigit()) pos++
            var isFloat = false
            if (pos < s.length && s[pos] == '.') {
                isFloat = true
                pos++
                while (pos < s.length && s[pos].isDigit()) pos++
            }
            if (pos < s.length && (s[pos] == 'e' || s[pos] == 'E')) {
                isFloat = true
                pos++
                if (pos < s.length && (s[pos] == '+' || s[pos] == '-')) pos++
                while (pos < s.length && s[pos].isDigit()) pos++
            }
            val raw = s.substring(start, pos)
            return if (isFloat) raw.toDouble() else raw.toLong()
        }

        private fun skipWs() {
            while (pos < s.length && s[pos].isWhitespace()) pos++
        }
    }
}

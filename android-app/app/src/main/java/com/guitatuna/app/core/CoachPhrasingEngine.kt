package com.guitatuna.app.core

import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

data class DiagnosisFacts(
    val issueCode: String,
    val targetChord: String,
    val detectedChord: String?,
    val timingDeltaMs: Int,
    val bottleneckBar: Int,
    val transitionKey: String? = null,
    val prescriptionMinutes: Int = 1
)

data class TeacherAdvice(
    val headline: String,
    val body: String,
    val oneMinuteAction: String,
    val factsEchoHash: String,
    val source: String
)

/**
 * L2 老师话术改写层（严格硬约束：只改写结构化事实 DiagnosisFacts，绝不凭空下演奏评判）：
 * - 默认走零延迟本地温润教练模板；
 * - 若后台可用且通过事实一致性护栏（确保文案不捏造未出现的和弦/结论），可叠加远端润色。
 */
object CoachPhrasingEngine {

    private val CONTRADICTION_WORDS = listOf("绝对完美", "毫无问题", "无需练习")

    fun computeFactsHash(facts: DiagnosisFacts): String {
        val raw = "${facts.issueCode}|${facts.targetChord}|${facts.detectedChord.orEmpty()}|" +
            "${facts.timingDeltaMs}|${facts.bottleneckBar}|${facts.transitionKey.orEmpty()}|${facts.prescriptionMinutes}"
        val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }.take(16)
    }

    fun renderLocalTemplate(facts: DiagnosisFacts): TeacherAdvice {
        val hash = computeFactsHash(facts)
        val chord = facts.targetChord.ifBlank { "当前和弦" }
        val barStr = if (facts.bottleneckBar > 0) "第 ${facts.bottleneckBar} 小节" else "这一小节"
        val mins = facts.prescriptionMinutes.coerceIn(1, 5)
        val pair = facts.transitionKey ?: chord

        return when (facts.issueCode.uppercase()) {
            "CHORD_MISMATCH", "MUTED_STRING" -> {
                val detHint = if (!facts.detectedChord.isNullOrBlank() && facts.detectedChord != chord) {
                    "刚才琴声更接近 ${facts.detectedChord}，"
                } else {
                    ""
                }
                TeacherAdvice(
                    headline = "先放慢半拍，把 $chord 的每一根弦按实",
                    body = "${detHint}在${barStr}换到 $chord 时左手发力还没来得及落稳。先把手指立起来，靠近品丝位置轻按，再逐弦拨响确认不闷弦。",
                    oneMinuteAction = "${mins} 分钟处方：用 0.75x「等你模式」单练${barStr}（$pair），按稳弹响 3 次再提速。",
                    factsEchoHash = hash,
                    source = "local_template"
                )
            }
            "TIMING_LATE", "SLOW_TRANSITION" -> {
                val lateMs = kotlin.math.abs(facts.timingDeltaMs)
                TeacherAdvice(
                    headline = "换和弦慢了约 ${lateMs}ms，属于常见转换卡点",
                    body = "${barStr}切换 $pair 稍微晚了一点点，不是手型错了，而是上一个和弦抬手偏晚。可以在上一拍末尾提前半拍松手准备。",
                    oneMinuteAction = "${mins} 分钟处方：开启 $pair 2 小节循环 + 节拍器预备拍，提前 0.5 拍移动无名指与食指。",
                    factsEchoHash = hash,
                    source = "local_template"
                )
            }
            "TIMING_EARLY" -> {
                val earlyMs = kotlin.math.abs(facts.timingDeltaMs)
                TeacherAdvice(
                    headline = "抢拍约 ${earlyMs}ms，稳住呼吸等一拍",
                    body = "你在${barStr}迫不及待切到了 $chord，说明手指反应很快，只需要等右手主拍落下再扫弦。",
                    oneMinuteAction = "${mins} 分钟处方：跟随鼓+贝斯轻点头数‘1-2-3-4’，重点压稳第 1 拍重音。",
                    factsEchoHash = hash,
                    source = "local_template"
                )
            }
            else -> {
                TeacherAdvice(
                    headline = "聚焦 ${barStr} 的 $chord 流畅连接",
                    body = "系统仅依据你在${barStr}的实测切换给出建议：先把难度切换到 Lv.2 简按或等你模式，连续过 3 遍就算达标。",
                    oneMinuteAction = "${mins} 分钟处方：用等你模式稳稳弹过${barStr}的 $pair。",
                    factsEchoHash = hash,
                    source = "local_template"
                )
            }
        }
    }

    /**
     * 硬护栏校验：远端改写后的文本必须提到目标和弦/转换关键点，且不得出现违背诊断事实的幻觉评语。
     */
    fun passesRewriteGuardrail(facts: DiagnosisFacts, candidate: TeacherAdvice): Boolean {
        if (candidate.headline.isBlank() || candidate.body.isBlank() || candidate.oneMinuteAction.isBlank()) {
            return false
        }
        val combined = "${candidate.headline} ${candidate.body} ${candidate.oneMinuteAction}"
        if (facts.targetChord.isNotBlank() && !combined.contains(facts.targetChord, ignoreCase = true)) {
            return false
        }
        if (facts.issueCode.uppercase() != "ALL_GOOD") {
            if (CONTRADICTION_WORDS.any { combined.contains(it) }) {
                return false
            }
        }
        return true
    }

    fun rewriteWithOptionalRemote(
        facts: DiagnosisFacts,
        backendBaseUrl: String?
    ): TeacherAdvice {
        val local = renderLocalTemplate(facts)
        val cleanUrl = backendBaseUrl?.trim()?.trimEnd('/').orEmpty()
        if (cleanUrl.isEmpty()) return local

        return try {
            val url = URL("$cleanUrl/api/coach/rewrite-diagnosis")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 1800
                readTimeout = 2200
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
            }
            val payload = JSONObject().apply {
                put("issue_code", facts.issueCode)
                put("target_chord", facts.targetChord)
                if (facts.detectedChord != null) put("detected_chord", facts.detectedChord)
                put("timing_delta_ms", facts.timingDeltaMs)
                put("bottleneck_bar", facts.bottleneckBar)
                if (facts.transitionKey != null) put("transition_key", facts.transitionKey)
                put("prescription_minutes", facts.prescriptionMinutes)
            }
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(payload.toString()) }
            val code = conn.responseCode
            if (code !in 200..299) return local
            val respStr = BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { it.readText() }
            val json = JSONObject(respStr)
            val remote = TeacherAdvice(
                headline = json.optString("headline", ""),
                body = json.optString("body", ""),
                oneMinuteAction = json.optString("one_minute_action", ""),
                factsEchoHash = local.factsEchoHash,
                source = "backend_rewrite"
            )
            if (passesRewriteGuardrail(facts, remote)) remote else local
        } catch (_: Throwable) {
            local
        }
    }

    fun recordAdviceFeedback(advice: TeacherAdvice, helpful: Boolean) {
        OpsTelemetryClient.track(
            "coach_advice_feedback",
            mapOf(
                "facts_hash" to advice.factsEchoHash,
                "source" to advice.source,
                "helpful" to helpful
            )
        )
    }
}

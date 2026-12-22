package com.indiematrix.swipepurge.engine

import com.indiematrix.swipepurge.model.OcrShieldState
import java.util.Calendar
import java.util.Locale

data class ShieldResult(
    val isProtected: Boolean,
    val category: String = "",
    val matchedKeyword: String = ""
)

data class OcrEvaluation(
    val state: OcrShieldState,
    val isProtected: Boolean,
    val isDisposableExpired: Boolean,
    val category: String = "",
    val reason: String = ""
)

data class DisposableRadarResult(
    val isDisposable: Boolean,
    val isExpired: Boolean,
    val category: String = "",
    val shortLifeScore: Float = 0f,
    val reason: String = ""
)

/**
 * 纯 Kotlin 截屏重要文档规则分类器（零 Android 框架依赖，可直接跑 JVM 单元测试）。
 *
 * 设计原则：
 * - 对「发票/财务、证件/身份、转账/回执、密码/密钥、合同/医疗」自动加盾牌防批量误删；
 * - 显式排除一次性「验证码、取件码、提货码、核销码」等短命截屏，防止误保护导致清理效率下降。
 */
object ScreenshotShieldClassifier {

    private data class RuleGroup(val category: String, val keywords: List<String>)

    private val DISPOSABLE_CODE_TERMS = listOf(
        "验证码", "取件码", "提货码", "核销码", "动态码", "排队号", "取餐码",
        "verification code", "otp", "pickup code"
    )

    private val RULE_GROUPS = listOf(
        RuleGroup(
            category = "发票/财务",
            keywords = listOf(
                "电子发票", "增值税", "发票号码", "发票代码", "发票", "税号", "invoice", "tax receipt"
            )
        ),
        RuleGroup(
            category = "证件/身份",
            keywords = listOf(
                "居民身份证", "公民身份号码", "身份证", "护照", "驾驶证", "行驶证",
                "营业执照", "房产证", "结婚证", "passport", "id card"
            )
        ),
        RuleGroup(
            category = "转账/回执",
            keywords = listOf(
                "电子回执", "回执", "转账成功", "付款凭证", "交易单号", "银行流水", "汇款凭证", "收款回单"
            )
        ),
        RuleGroup(
            category = "密码/密钥",
            keywords = listOf(
                "恢复密钥", "助记词", "安全码", "备用码", "密码", "password", "recovery key", "backup code"
            )
        ),
        RuleGroup(
            category = "合同/医疗",
            keywords = listOf(
                "协议书", "合同", "保险单", "保单", "体检报告", "诊断证明", "病历", "处方"
            )
        )
    )

    fun classify(ocrText: String, displayName: String = ""): ShieldResult {
        val rawCombined = "$displayName\n$ocrText"
        val normalized = rawCombined.lowercase(Locale.ROOT)
        if (normalized.isBlank()) return ShieldResult(false)

        // 先清除一次性短命码干扰词（如“取件码/验证码/提货码”），若同时包含真实重要词（如“发票”）仍会受保护
        var scrubbed = normalized
        for (disposable in DISPOSABLE_CODE_TERMS) {
            scrubbed = scrubbed.replace(disposable, " ")
        }

        for (group in RULE_GROUPS) {
            for (kw in group.keywords) {
                val targetKw = kw.lowercase(Locale.ROOT)
                if (scrubbed.contains(targetKw)) {
                    return ShieldResult(
                        isProtected = true,
                        category = group.category,
                        matchedKeyword = kw
                    )
                }
            }
        }
        return ShieldResult(false)
    }

    private val DISPOSABLE_CATEGORIES = listOf(
        "取件码/快递" to listOf("取件码", "提货码", "快递柜", "丰巢", "菜鸟驿站", "pickup code"),
        "验证码/动态码" to listOf("验证码", "动态码", "核销码", "verification code", "otp"),
        "取餐/排队码" to listOf("取餐码", "排队号", "叫号", "取餐"),
        "优惠券/满减" to listOf("满减", "神券", "优惠券", "立减", "代金券", "红包"),
        "车票/登机牌" to listOf("登机牌", "检票口", "候补车次", "座位号", "车次"),
        "停车/临时码" to listOf("停车位", "泊位", "车位号", "临时停车")
    )

    private val EXPIRED_KEYWORDS = listOf("已过期", "已失效", "已使用", "核销成功", "已核销", "expired")

    private val ULTRA_SHORT_LIVED_CATEGORIES = setOf("取件码/快递", "验证码/动态码", "取餐/排队码")

    private val DATE_REGEX = Regex("""(20\d{2})[-/.年](\d{1,2})[-/.月](\d{1,2})""")

    private const val DAY_MS = 86_400_000L

    /**
     * 过期短命截屏雷达（纯 Kotlin，可单测）：
     * - 安全铁律：先走护盾 classify()，命中发票/证件/回执/密码/合同一律永不标为可删过期图！
     * - 识别取件码/验证码/优惠券/登机牌等短命类别，并结合明确过期词、文本日期与拍摄天数给出透明理由。
     */
    fun classifyDisposable(
        ocrText: String,
        displayName: String = "",
        photoTimestampMs: Long = 0L,
        nowMs: Long = System.currentTimeMillis()
    ): DisposableRadarResult {
        if (classify(ocrText, displayName).isProtected) {
            return DisposableRadarResult(false, false, "", 0f, "")
        }

        val combined = "$displayName\n$ocrText".lowercase(Locale.ROOT)
        if (combined.isBlank()) return DisposableRadarResult(false, false)

        var matchedCat = ""
        for ((cat, kws) in DISPOSABLE_CATEGORIES) {
            if (kws.any { combined.contains(it.lowercase(Locale.ROOT)) }) {
                matchedCat = cat
                break
            }
        }
        val hasExpiredWord = EXPIRED_KEYWORDS.any { combined.contains(it.lowercase(Locale.ROOT)) }
        val hasDigits = combined.contains(Regex("""\d{4,}"""))

        if (matchedCat.isEmpty() && !hasExpiredWord) {
            return DisposableRadarResult(false, false)
        }

        var score = 0f
        if (matchedCat.isNotEmpty()) score += 0.38f
        if (hasExpiredWord) score += 0.34f
        if (hasDigits) score += 0.14f

        val ageDays = if (photoTimestampMs > 0L && nowMs > photoTimestampMs) {
            ((nowMs - photoTimestampMs) / DAY_MS).toInt()
        } else 0

        val parsedDateMs = parseLatestDateMs(combined)
        val dateExpired = parsedDateMs != null && nowMs > parsedDateMs + 2L * DAY_MS
        if (dateExpired) score += 0.28f

        val ultraShortAged = matchedCat in ULTRA_SHORT_LIVED_CATEGORIES && ageDays >= 7
        if (ultraShortAged) score += 0.25f

        val finalScore = score.coerceIn(0f, 1f)
        val isExpired = hasExpiredWord || dateExpired || ultraShortAged

        val reason = when {
            hasExpiredWord && matchedCat.isNotEmpty() -> "标注已过期 · $matchedCat"
            hasExpiredWord -> "文本标注已过期/已使用"
            dateExpired -> "日期已过期 · ${matchedCat.ifEmpty { "临时截屏" }}"
            ultraShortAged -> "${ageDays} 天前的$matchedCat"
            matchedCat.isNotEmpty() -> "疑似短命$matchedCat"
            else -> ""
        }
        return DisposableRadarResult(
            isDisposable = matchedCat.isNotEmpty() || hasExpiredWord,
            isExpired = isExpired,
            category = matchedCat,
            shortLifeScore = finalScore,
            reason = reason
        )
    }

    private fun parseLatestDateMs(text: String): Long? {
        var latest: Long? = null
        for (m in DATE_REGEX.findAll(text)) {
            val year = m.groupValues[1].toIntOrNull() ?: continue
            val month = m.groupValues[2].toIntOrNull() ?: continue
            val day = m.groupValues[3].toIntOrNull() ?: continue
            if (month !in 1..12 || day !in 1..31) continue
            val cal = Calendar.getInstance().apply {
                set(year, month - 1, day, 23, 59, 59)
                set(Calendar.MILLISECOND, 0)
            }
            val ts = cal.timeInMillis
            if (latest == null || ts > latest) latest = ts
        }
        return latest
    }

    /**
     * SP-07 三态保护性降级 OCR 分类器（纯 Kotlin，可单测）：
     * - 区分 PROTECTED / DISPOSABLE_EXPIRED / DISPOSABLE_ACTIVE / CLEAR_NORMAL / UNKNOWN_UNCERTAIN / OCR_FAILED
     * - OCR 失败、空文本或过短无法判断的截屏一律进入不确定态，批量清理默认跳过，绝不冒充“无价值截屏”。
     */
    fun evaluateScreenshot(
        ocrText: String?,
        ocrSucceeded: Boolean,
        displayName: String = "",
        photoTimestampMs: Long = 0L,
        nowMs: Long = System.currentTimeMillis()
    ): OcrEvaluation {
        if (!ocrSucceeded) {
            return OcrEvaluation(
                state = OcrShieldState.OCR_FAILED,
                isProtected = false,
                isDisposableExpired = false,
                reason = "OCR 识别失败，批量清理已保护跳过"
            )
        }
        val text = ocrText.orEmpty()
        val shield = classify(text, displayName)
        if (shield.isProtected) {
            return OcrEvaluation(
                state = OcrShieldState.PROTECTED,
                isProtected = true,
                isDisposableExpired = false,
                category = shield.category,
                reason = "${shield.category}·${shield.matchedKeyword}"
            )
        }
        val radar = classifyDisposable(text, displayName, photoTimestampMs, nowMs)
        if (radar.isExpired) {
            return OcrEvaluation(
                state = OcrShieldState.DISPOSABLE_EXPIRED,
                isProtected = false,
                isDisposableExpired = true,
                category = radar.category,
                reason = radar.reason
            )
        }
        if (radar.isDisposable) {
            return OcrEvaluation(
                state = OcrShieldState.DISPOSABLE_ACTIVE,
                isProtected = false,
                isDisposableExpired = false,
                category = radar.category,
                reason = radar.reason
            )
        }
        if (text.trim().length < 6) {
            return OcrEvaluation(
                state = OcrShieldState.UNKNOWN_UNCERTAIN,
                isProtected = false,
                isDisposableExpired = false,
                reason = "文本过少或无法辨认，批量清理默认跳过"
            )
        }
        return OcrEvaluation(
            state = OcrShieldState.CLEAR_NORMAL,
            isProtected = false,
            isDisposableExpired = false
        )
    }
}

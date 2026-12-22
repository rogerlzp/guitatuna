package com.guitatuna.app.billing

import java.util.Locale

/**
 * 袋鼠调音商业化权益边界（纯 JVM 可测，无 Android 依赖）。
 *
 * v4.0 免费上线口径：
 * - [PAYWALL_ENABLED_IN_4_0] = false：核心调音、防断弦安全护栏、虚拟吉他、精选曲库与本机无限导谱均永久免费且无广告；
 * - [ProProductId] / [EntitlementSnapshot] 预留为后续 Pro 买断边界，当前运行路径不限导入配额。
 */
const val PAYWALL_ENABLED_IN_4_0 = false

enum class PlanTier {
    FREE,
    PRO
}

enum class ProProductId(
    val sku: String,
    val isSubscription: Boolean,
    val fallbackPriceZh: String,
    val titleZh: String,
    val subtitleZh: String
) {
    PRO_YEARLY(
        sku = "daishu_pro_yearly",
        isSubscription = true,
        fallbackPriceZh = "¥198 / 年",
        titleZh = "Pro 年度会员",
        subtitleZh = "随时可在 Google Play 取消，到期前明示提醒，无隐藏扣费"
    ),
    PRO_LIFETIME(
        sku = "daishu_pro_lifetime",
        isSubscription = false,
        fallbackPriceZh = "¥328 终身",
        titleZh = "Pro 终身买断",
        subtitleZh = "一次买断，永久解锁全部 Pro 功能，无任何续费"
    )
}

enum class ProFeature {
    UNLIMITED_PRIVATE_IMPORT,
    HD_SOUND_PACK,
    AI_COACH_DIAGNOSTICS,
    CUSTOM_TUNING
}

const val FREE_MONTHLY_PRIVATE_IMPORT_LIMIT = 5

data class EntitlementSnapshot(
    val tier: PlanTier = PlanTier.FREE,
    val activeProductId: String? = null,
    val currentYearMonth: String = "",
    val privateImportsUsedThisMonth: Int = 0,
    val isDebugOverride: Boolean = false
) {
    val isPro: Boolean
        get() = tier == PlanTier.PRO

    fun normalizedForMonth(nowYearMonth: String): EntitlementSnapshot {
        if (nowYearMonth.isBlank() || nowYearMonth == currentYearMonth) {
            return this
        }
        return copy(
            currentYearMonth = nowYearMonth,
            privateImportsUsedThisMonth = 0
        )
    }

    fun remainingFreeImports(nowYearMonth: String = currentYearMonth): Int {
        if (isPro) return Int.MAX_VALUE
        val normalized = normalizedForMonth(nowYearMonth)
        return (FREE_MONTHLY_PRIVATE_IMPORT_LIMIT - normalized.privateImportsUsedThisMonth)
            .coerceAtLeast(0)
    }

    fun canImportPrivateScore(nowYearMonth: String = currentYearMonth): Boolean {
        return isPro || remainingFreeImports(nowYearMonth) > 0
    }

    fun recordPrivateImport(nowYearMonth: String): EntitlementSnapshot {
        val normalized = normalizedForMonth(nowYearMonth)
        return normalized.copy(
            privateImportsUsedThisMonth = normalized.privateImportsUsedThisMonth + 1
        )
    }

    fun canAccess(feature: ProFeature): Boolean = isPro

    companion object {
        private val ALWAYS_FREE_CORE_FEATURES = setOf(
            "tuner_guitar",
            "tuner_bass",
            "tuner_ukulele",
            "tuner_safety_guard",
            "zero_intrusive_ads"
        )

        fun isCoreFeatureAlwaysFree(featureKey: String): Boolean {
            return featureKey in ALWAYS_FREE_CORE_FEATURES
        }
    }
}

/**
 * 多币种一次性终身买断报价（v4.2 就绪模型）。
 *
 * 所有报价均为一次性买断：[isOneTimeLifetime] = true、[autoRenewing] = false，
 * 与 [ProProductId.PRO_LIFETIME] 一一对应；不含任何订阅语义。
 *
 * @param standardPriceMinorUnits 标准价（首发优惠结束后恢复），与 [priceMinorUnits] 相同时为常规报价。
 * @param isLaunchOffer 是否处于首发优惠价（如 CNY 首发 ¥68，标准 ¥128）。
 */
data class BuyoutCurrencyOffer(
    val currencyCode: String,
    val productId: ProProductId = ProProductId.PRO_LIFETIME,
    val priceLabel: String,
    val priceMinorUnits: Long,
    val standardPriceLabel: String? = null,
    val standardPriceMinorUnits: Long = priceMinorUnits,
    val isLaunchOffer: Boolean = false,
    val isOneTimeLifetime: Boolean = true,
    val autoRenewing: Boolean = false
) {
    init {
        require(currencyCode.isNotBlank()) { "currencyCode must not be blank" }
        require(priceMinorUnits > 0) { "priceMinorUnits must be positive" }
        require(!autoRenewing) { "buyout offer must never auto-renew" }
        require(isOneTimeLifetime) { "buyout offer must be one-time lifetime" }
    }
}

/**
 * 买断报价目录：纯内存静态表，无网络、无 Android 依赖。
 *
 * 首发口径：CNY ¥68（标准 ¥128），USD $9.99，EUR €9.99，JPY ¥1,500，GBP £8.99。
 */
object BuyoutOfferCatalog {
    val offers: List<BuyoutCurrencyOffer> = listOf(
        BuyoutCurrencyOffer(
            currencyCode = "CNY",
            priceLabel = "¥68",
            priceMinorUnits = 6800,
            standardPriceLabel = "¥128",
            standardPriceMinorUnits = 12800,
            isLaunchOffer = true
        ),
        BuyoutCurrencyOffer(
            currencyCode = "USD",
            priceLabel = "$9.99",
            priceMinorUnits = 999
        ),
        BuyoutCurrencyOffer(
            currencyCode = "EUR",
            priceLabel = "€9.99",
            priceMinorUnits = 999
        ),
        BuyoutCurrencyOffer(
            currencyCode = "JPY",
            priceLabel = "¥1,500",
            priceMinorUnits = 1500
        ),
        BuyoutCurrencyOffer(
            currencyCode = "GBP",
            priceLabel = "£8.99",
            priceMinorUnits = 899
        )
    )

    fun offerForCurrency(currencyCode: String): BuyoutCurrencyOffer? {
        val key = currencyCode.trim().uppercase(Locale.ROOT)
        return offers.firstOrNull { it.currencyCode == key }
    }

    /** 按 Locale 解析报价；优先使用 ISO-4217 货币代码，未知币种回退到 USD 报价。 */
    fun resolve(locale: Locale): BuyoutCurrencyOffer {
        val currencyCode = runCatching {
            java.util.Currency.getInstance(locale).currencyCode
        }.getOrNull() ?: when (locale.country.uppercase(Locale.ROOT)) {
            "CN" -> "CNY"
            "US" -> "USD"
            "JP" -> "JPY"
            "GB", "UK" -> "GBP"
            "DE", "FR", "IT", "ES", "NL", "BE", "AT", "PT", "IE", "FI", "GR" -> "EUR"
            else -> if (locale.language.lowercase(Locale.ROOT) == "zh") "CNY" else "USD"
        }
        return offerForCurrency(currencyCode)
            ?: offerForCurrency("USD")
            ?: offers.first()
    }
}

/**
 * 价值优先软提示门控（杜绝首日/新手期弹付费墙）。
 *
 * 返回 true 仅当同时满足：
 * - [paywallEnabled] = true（v4.x 免费上线口径下恒为 false，见 [PAYWALL_ENABLED_IN_4_0]）；
 * - 用户已形成使用价值：连续活跃 [streakDays] >= 7 或 已完成练习 [completedAttempts] >= 5。
 *
 * 其余情况（含任何 streakDays < 7 且 completedAttempts < 5 的组合）一律返回 false。
 */
fun shouldPresentSoftBuyoutOffer(
    streakDays: Int,
    completedAttempts: Int,
    totalSessions: Int,
    paywallEnabled: Boolean
): Boolean {
    if (!paywallEnabled) return false
    if (streakDays < 7 && completedAttempts < 5) return false
    return true
}

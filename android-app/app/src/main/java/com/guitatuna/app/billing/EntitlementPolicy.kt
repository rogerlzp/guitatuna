package com.guitatuna.app.billing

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

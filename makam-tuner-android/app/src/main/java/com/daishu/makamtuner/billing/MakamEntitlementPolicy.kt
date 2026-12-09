package com.daishu.makamtuner.billing

import com.daishu.makamtuner.core.MakamScale
import com.daishu.makamtuner.core.MakamSong
import com.daishu.makamtuner.core.MakamTuningPreset
import com.daishu.makamtuner.core.UsulPattern

/**
 * Makam Tuner Free / Pro entitlement rules (pure JVM).
 *
 * Core Bağlama & Oud standard tunings, 4-layer thin-steel safety guard,
 * Rast & Uşşak scales, basic Usul rhythms, and zero intrusive ads remain free forever.
 */
enum class PlanTier {
    FREE,
    PRO
}

enum class MakamProductId(
    val sku: String,
    val isSubscription: Boolean
) {
    MAKAM_PRO_YEARLY("makam_pro_yearly", true),
    MAKAM_PRO_LIFETIME("makam_pro_lifetime", false)
}

enum class MakamProFeature {
    REGIONAL_TUNINGS,
    ALL_MAKAM_SCALES,
    CUSTOM_CENT_OFFSET,
    KARAR_DRONE_TRANSPOSE,
    USUL_RHYTHMS
}

data class MakamEntitlementSnapshot(
    val tier: PlanTier = PlanTier.FREE,
    val activeProductId: String? = null,
    val isDebugOverride: Boolean = false
) {
    val isPro: Boolean
        get() = tier == PlanTier.PRO

    fun canUseTuning(preset: MakamTuningPreset): Boolean {
        return isCoreAlwaysFree(preset.id) || !preset.isProOnly || isPro
    }

    fun canUseScale(scale: MakamScale): Boolean {
        return isCoreAlwaysFree(scale.id) || !scale.isProOnly || isPro
    }

    fun canUseUsul(pattern: UsulPattern): Boolean {
        return isCoreAlwaysFree(pattern.id) || !pattern.isProOnly || isPro
    }

    fun canUseSong(song: MakamSong): Boolean {
        return isCoreAlwaysFree(song.id) || !song.isProOnly || isPro
    }

    fun canAccess(feature: MakamProFeature): Boolean = isPro

    companion object {
        private val ALWAYS_FREE_CORE = setOf(
            "baglama_kisa_duzen",
            "baglama_uzun_kara",
            "baglama_misket",
            "baglama_abdal",
            "cura_baglama",
            "divan_sazi",
            "oud_turkish_std",
            "oud_arabic_std",
            "rast",
            "ussak",
            "hicaz",
            "huseyni",
            "nihavend",
            "nim_sofyan",
            "sofyan",
            "aksak_9_8",
            "turk_aksagi_5_8",
            "devri_hindi_7_8",
            "katibim",
            "canakkale",
            "sari_gelin",
            "harmandali_9_8",
            "lamma_bada",
            "makam_safety_guard",
            "zero_intrusive_ads"
        )

        fun isCoreAlwaysFree(key: String): Boolean = key in ALWAYS_FREE_CORE
    }
}

package com.daishu.makamtuner.core

import kotlin.math.pow

/**
 * Turkish 53-TET Holdrian comma & Arabic 24-TET quarter-tone music theory model (pure JVM).
 */
const val HOLDRIAN_COMMA_CENTS = 1200.0 / 53.0 // ~22.6415 cents per koma

enum class MicrotonalSystem {
    TURKISH_53_TET,
    ARABIC_24_TET
}

enum class MakamInstrument {
    BAGLAMA_SHORT,
    BAGLAMA_LONG,
    OUD_TURKISH,
    OUD_ARABIC,
    REGIONAL_PRO
}

private val NOTE_NAMES_12 = arrayOf("C", "C#", "D", "Eb", "E", "F", "F#", "G", "Ab", "A", "Bb", "B")
private val SOLFEGE_NAMES_12 = arrayOf("Do", "Do#", "Re", "Mib", "Mi", "Fa", "Fa#", "Sol", "Sol#", "La", "Sib", "Si")

fun midiToNoteLabel(midi: Int): String {
    val idx = ((midi % 12) + 12) % 12
    val oct = (midi / 12) - 1
    return "${NOTE_NAMES_12[idx]}$oct"
}

fun midiToSolfege(midi: Int): String {
    val idx = ((midi % 12) + 12) % 12
    return SOLFEGE_NAMES_12[idx]
}

data class TekneKararGuide(
    val id: String,
    val bowlCmLabel: String,
    val kararTr: String,
    val kararEn: String,
    val semitoneShift: Int,
    val recommendedPresetId: String? = null
)

enum class UsulHit {
    DUM,
    TEK,
    KA,
    REST
}

data class UsulPattern(
    val id: String,
    val nameTr: String,
    val nameEn: String,
    val timeSignature: String,
    val subdivisionLabel: String,
    val defaultBpm: Int,
    val isProOnly: Boolean,
    val beats: List<UsulHit>
) {
    fun localizedName(isTurkish: Boolean): String = if (isTurkish) nameTr else nameEn

    fun localizedName(lang: String): String = when (lang) {
        "tr" -> nameTr
        "zh" -> ZH_USUL_NAMES[id] ?: nameEn
        else -> nameEn
    }
}

private val ZH_PRESET_TITLES = mapOf(
    "baglama_kisa_duzen" to "短颈 萨兹琴 · 标准定弦",
    "baglama_uzun_kara" to "长颈 萨兹琴 · Kara Düzen",
    "oud_turkish_std" to "土耳其乌德琴 · Bolahenk",
    "oud_arabic_std" to "阿拉伯乌德琴 · 标准",
    "baglama_misket" to "萨兹琴 · Misket 定弦",
    "baglama_mustezat" to "萨兹琴 · Müstezat 定弦",
    "baglama_abdal" to "萨兹琴 · Abdal / Bozuk",
    "baglama_fidayda" to "萨兹琴 · Fidayda 定弦",
    "cura_baglama" to "Cura 小萨兹琴",
    "divan_sazi" to "Divan 低音大萨兹",
    "tanbur_std" to "土耳其长颈 Tanbur",
    "cumbus_std" to "Cümbüş（铜腔乌德）",
    "qanun_ref" to "扬琴 Kanun · Rast 参考",
    "dombra_kazakh" to "冬不拉 Dombra (四度)",
    "persian_tar" to "波斯 Tar / Setar"
)

private val ZH_SCALE_NAMES = mapOf(
    "rast" to "Rast 调式（拉斯特）",
    "ussak" to "Uşşak / Bayati 调式",
    "hicaz" to "Hicaz 调式（希贾兹）",
    "huseyni" to "Hüseyni 调式（胡赛尼）",
    "kurdi" to "Kürdi 调式（库尔迪）",
    "segah" to "Segâh 调式（塞伽赫）",
    "saba" to "Saba 调式（萨巴）",
    "nihavend" to "Nihavend 调式（尼亚旺德）"
)

private val ZH_USUL_NAMES = mapOf(
    "nim_sofyan" to "Nim Sofyan (二拍)",
    "sofyan" to "Sofyan (四拍)",
    "aksak_9_8" to "Aksak 9/8 (土耳其跛脚拍)",
    "turk_aksagi_5_8" to "Türk Aksağı 5/8",
    "devri_hindi_7_8" to "Devr-i Hindi 7/8",
    "curcuna_10_8" to "Curcuna 10/8"
)

data class CourseTarget(
    val courseIndex: Int,
    val nameTr: String,
    val nameEn: String,
    val solfege: String,
    val noteLabel: String,
    val baseMidi: Int,
    val centOffset: Double = 0.0,
    val stringCount: Int = 2,
    val hasOctaveBamString: Boolean = false,
    val isThinSteel: Boolean = false
) {
    fun targetHz(
        a4Hz: Double = 440.0,
        kararTransposeSemitones: Int = 0,
        extraCentOffset: Double = 0.0
    ): Double {
        val totalSemitones = (baseMidi + kararTransposeSemitones - 69) + ((centOffset + extraCentOffset) / 100.0)
        return a4Hz * 2.0.pow(totalSemitones / 12.0)
    }

    fun transposedNoteLabel(kararTransposeSemitones: Int = 0): String {
        return if (kararTransposeSemitones == 0) noteLabel else midiToNoteLabel(baseMidi + kararTransposeSemitones)
    }

    fun transposedSolfege(kararTransposeSemitones: Int = 0): String {
        return if (kararTransposeSemitones == 0) solfege else midiToSolfege(baseMidi + kararTransposeSemitones)
    }

    fun displayTitle(kararTransposeSemitones: Int = 0, solfegeFirst: Boolean = true): String {
        val note = transposedNoteLabel(kararTransposeSemitones)
        val solf = transposedSolfege(kararTransposeSemitones)
        return if (solfegeFirst) "$solf ($note)" else "$note ($solf)"
    }

    fun localizedName(lang: String): String = when (lang) {
        "tr" -> nameTr
        "zh" -> when (nameEn) {
            "Bottom" -> "底弦"
            "Middle" -> "中弦"
            "Top (Bam)", "Top" -> "顶弦 (Bam)"
            else -> nameEn
        }
        else -> nameEn
    }
}

data class MakamTuningPreset(
    val id: String,
    val family: MakamInstrument,
    val titleTr: String,
    val titleEn: String,
    val subtitleEn: String,
    val isProOnly: Boolean,
    val courses: List<CourseTarget>
) {
    fun localizedTitle(isTurkish: Boolean): String = if (isTurkish) titleTr else titleEn

    fun localizedTitle(lang: String): String = when (lang) {
        "tr" -> titleTr
        "zh" -> ZH_PRESET_TITLES[id] ?: titleEn
        else -> titleEn
    }
}

data class MakamScaleDegree(
    val index: Int,
    val nameTr: String,
    val cents53Tet: Double,
    val cents24Tet: Double
) {
    fun centsFor(system: MicrotonalSystem): Double = when (system) {
        MicrotonalSystem.TURKISH_53_TET -> cents53Tet
        MicrotonalSystem.ARABIC_24_TET -> cents24Tet
    }
}

enum class MakamIntonationMode {
    THEORY_GRID,
    PERFORMER_CALIBRATED,
    CUSTOM
}

/**
 * Optional deviation from a theory-grid reference.
 * Performer profiles must carry provenance; offsets are observations, not universal maqam rules.
 * expertValidated is false unless a named/traceable expert review has actually occurred.
 */
data class MakamIntonationProfile(
    val id: String,
    val mode: MakamIntonationMode,
    val sourceLabel: String,
    val offsetsCentsByScaleDegree: Map<String, Map<Int, Double>> = emptyMap(),
    val expertValidated: Boolean = false,
    val sourceId: String? = null,
    val instrument: String? = null,
    val tradition: String? = null,
    val sampleCount: Int = 0,
    val recordingConsentGranted: Boolean = false,
    val expertValidationReference: String? = null
) {
    init {
        require(id.isNotBlank()) { "Intonation profile id is required" }
        require(sourceLabel.isNotBlank()) { "Intonation profile source is required" }
        require(offsetsCentsByScaleDegree.values.flatMap { it.values }.all {
            it.isFinite() && kotlin.math.abs(it) <= 100.0
        }) { "Intonation offsets must be finite and within +/-100 cents" }
        if (mode == MakamIntonationMode.THEORY_GRID) {
            require(offsetsCentsByScaleDegree.isEmpty()) { "Theory-grid profile cannot contain performer offsets" }
            require(!expertValidated) { "A theory grid is not a performer expert-validation claim" }
        }
        if (mode == MakamIntonationMode.PERFORMER_CALIBRATED) {
            require(!sourceId.isNullOrBlank()) { "Performer profile requires a traceable source ID" }
            require(!instrument.isNullOrBlank() && !tradition.isNullOrBlank()) {
                "Performer profile requires instrument and tradition context"
            }
            require(sampleCount > 0) { "Performer profile requires at least one source sample" }
            require(recordingConsentGranted) { "Performer profile requires documented recording consent" }
        }
        if (expertValidated) {
            require(!expertValidationReference.isNullOrBlank()) {
                "Expert validation requires a traceable review reference"
            }
        }
    }

    fun offsetCents(scaleId: String, degreeIndex: Int): Double =
        offsetsCentsByScaleDegree[scaleId]?.get(degreeIndex) ?: 0.0

    val statusLabel: String
        get() = when (mode) {
            MakamIntonationMode.THEORY_GRID -> "Theoretical reference"
            MakamIntonationMode.PERFORMER_CALIBRATED ->
                if (expertValidated) "Expert-reviewed performer profile" else "Performer-calibrated · unverified"
            MakamIntonationMode.CUSTOM -> "Custom intonation · unverified"
        }

    companion object {
        val THEORY_GRID = MakamIntonationProfile(
            id = "theory-grid",
            mode = MakamIntonationMode.THEORY_GRID,
            sourceLabel = "53-TET / 24-TET theoretical reference"
        )

        fun performerCalibrated(
            id: String,
            sourceLabel: String,
            offsetsCentsByScaleDegree: Map<String, Map<Int, Double>>,
            sourceId: String,
            instrument: String,
            tradition: String,
            sampleCount: Int,
            recordingConsentGranted: Boolean,
            expertValidated: Boolean = false,
            expertValidationReference: String? = null
        ) = MakamIntonationProfile(
            id = id,
            mode = MakamIntonationMode.PERFORMER_CALIBRATED,
            sourceLabel = sourceLabel,
            offsetsCentsByScaleDegree = offsetsCentsByScaleDegree,
            expertValidated = expertValidated,
            sourceId = sourceId,
            instrument = instrument,
            tradition = tradition,
            sampleCount = sampleCount,
            recordingConsentGranted = recordingConsentGranted,
            expertValidationReference = expertValidationReference
        )

        fun custom(
            id: String,
            sourceLabel: String,
            offsetsCentsByScaleDegree: Map<String, Map<Int, Double>>
        ) = MakamIntonationProfile(
            id, MakamIntonationMode.CUSTOM,
            sourceLabel, offsetsCentsByScaleDegree, false
        )
    }
}

data class MakamScale(
    val id: String,
    val nameTr: String,
    val nameEn: String,
    val isProOnly: Boolean,
    val degrees: List<MakamScaleDegree>
) {
    fun localizedName(isTurkish: Boolean): String = if (isTurkish) nameTr else nameEn

    fun localizedName(lang: String): String = when (lang) {
        "tr" -> nameTr
        "zh" -> ZH_SCALE_NAMES[id] ?: nameEn
        else -> nameEn
    }

    fun targetDegreesHz(
        kararMidi: Int,
        a4Hz: Double,
        system: MicrotonalSystem,
        intonationProfile: MakamIntonationProfile = MakamIntonationProfile.THEORY_GRID
    ): List<MicrotonalTarget> {
        val out = ArrayList<MicrotonalTarget>()
        var idx = 1
        for (oct in -1..1) {
            val baseOctMidi = kararMidi + oct * 12
            val octTag = if (oct < 0) "↓" else if (oct > 0) "↑" else ""
            for (deg in degrees) {
                val profileOffsetCents = intonationProfile.offsetCents(id, deg.index)
                val centsFromKarar = deg.centsFor(system) + profileOffsetCents
                val exactMidi = baseOctMidi + (centsFromKarar / 100.0)
                val hz = a4Hz * 2.0.pow((exactMidi - 69.0) / 12.0)
                if (hz < 45.0 || hz > 1200.0) continue
                val nearest12Tet = kotlin.math.round(exactMidi)
                val offset12Tet = (exactMidi - nearest12Tet) * 100.0
                out.add(
                    MicrotonalTarget(
                        id = idx++,
                        label = "${deg.nameTr}$octTag",
                        subLabel = formatMicrotonalOffset(offset12Tet, system),
                        targetHz = hz,
                        toleranceCents = 4.5,
                        centOffsetFrom12Tet = offset12Tet,
                        referenceMode = intonationProfile.mode,
                        referenceAdjustmentCents = profileOffsetCents
                    )
                )
            }
        }
        return out
    }
}

fun formatMicrotonalOffset(centOffsetFrom12Tet: Double, system: MicrotonalSystem): String {
    return when (system) {
        MicrotonalSystem.TURKISH_53_TET -> formatCommaSummary(centOffsetFrom12Tet)
        MicrotonalSystem.ARABIC_24_TET -> {
            val roundedCents = kotlin.math.round(centOffsetFrom12Tet).toInt()
            if (kotlin.math.abs(roundedCents) < 2) return "0qt / 0c"
            val qts = centOffsetFrom12Tet / 50.0
            val sign = if (qts >= 0) "+" else ""
            val qtStr = String.format(java.util.Locale.US, "%s%.1fqt", sign, qts)
            val centStr = String.format(java.util.Locale.US, "%s%dc", if (roundedCents >= 0) "+" else "", roundedCents)
            "$qtStr / $centStr"
        }
    }
}

fun formatCommaSummary(centOffsetFrom12Tet: Double): String {
    val komas = centOffsetFrom12Tet / HOLDRIAN_COMMA_CENTS
    val roundedCents = kotlin.math.round(centOffsetFrom12Tet).toInt()
    if (kotlin.math.abs(roundedCents) < 2) return "0k / 0c"
    val sign = if (komas >= 0) "+" else ""
    val komaStr = String.format(java.util.Locale.US, "%s%.1fk", sign, komas)
    val centStr = String.format(java.util.Locale.US, "%s%dc", if (roundedCents >= 0) "+" else "", roundedCents)
    return "$komaStr / $centStr"
}

object MakamTheoryCatalog {

    val TUNING_PRESETS: List<MakamTuningPreset> = listOf(
        // --- FREE CORE PRESETS (4) ---
        MakamTuningPreset(
            id = "baglama_kisa_duzen",
            family = MakamInstrument.BAGLAMA_SHORT,
            titleTr = "Kısa Sap · Bağlama Düzeni",
            titleEn = "Short-Neck Bağlama (Standard)",
            subtitleEn = "Alt D4 · Orta G3 · Üst A3 (Bam)",
            isProOnly = false,
            courses = listOf(
                CourseTarget(1, "Alt Tel", "Bottom", "Re", "D4", 62, stringCount = 3, isThinSteel = true),
                CourseTarget(2, "Orta Tel", "Middle", "Sol", "G3", 55, stringCount = 2),
                CourseTarget(3, "Üst Tel", "Top (Bam)", "La", "A3", 57, stringCount = 2, hasOctaveBamString = true)
            )
        ),
        MakamTuningPreset(
            id = "baglama_uzun_kara",
            family = MakamInstrument.BAGLAMA_LONG,
            titleTr = "Uzun Sap · Kara Düzen",
            titleEn = "Long-Neck Bağlama (Kara Düzen)",
            subtitleEn = "Alt A3 · Orta D3 · Üst G3 (Bam)",
            isProOnly = false,
            courses = listOf(
                CourseTarget(1, "Alt Tel", "Bottom", "La", "A3", 57, stringCount = 3, isThinSteel = true),
                CourseTarget(2, "Orta Tel", "Middle", "Re", "D3", 50, stringCount = 2),
                CourseTarget(3, "Üst Tel", "Top (Bam)", "Sol", "G3", 55, stringCount = 2, hasOctaveBamString = true)
            )
        ),
        MakamTuningPreset(
            id = "oud_turkish_std",
            family = MakamInstrument.OUD_TURKISH,
            titleTr = "Türk Udu · Bolahenk",
            titleEn = "Turkish Oud (Bolahenk)",
            subtitleEn = "C#2 · F#2 · B2 · E3 · A3 · D4",
            isProOnly = false,
            courses = listOf(
                CourseTarget(1, "1. Tel", "1st (Gerdaniye)", "Re", "D4", 62, stringCount = 2),
                CourseTarget(2, "2. Tel", "2nd (Neva)", "La", "A3", 57, stringCount = 2),
                CourseTarget(3, "3. Tel", "3rd (Hüseyni)", "Mi", "E3", 52, stringCount = 2),
                CourseTarget(4, "4. Tel", "4th (Dügâh)", "Si", "B2", 47, stringCount = 2),
                CourseTarget(5, "5. Tel", "5th (Aşiran)", "Fa#", "F#2", 42, stringCount = 2),
                CourseTarget(6, "6. Bam", "6th (Bam)", "Do#", "C#2", 37, stringCount = 1)
            )
        ),
        MakamTuningPreset(
            id = "oud_arabic_std",
            family = MakamInstrument.OUD_ARABIC,
            titleTr = "Arap Udu · Standart",
            titleEn = "Arabic Oud (Standard)",
            subtitleEn = "C2 · F2 · A2 · D3 · G3 · C4",
            isProOnly = false,
            courses = listOf(
                CourseTarget(1, "1. Tel", "1st (Kardān)", "Do", "C4", 60, stringCount = 2),
                CourseTarget(2, "2. Tel", "2nd (Nawā)", "Sol", "G3", 55, stringCount = 2),
                CourseTarget(3, "3. Tel", "3rd (Dūkāh)", "Re", "D3", 50, stringCount = 2),
                CourseTarget(4, "4. Tel", "4th (Huseynî)", "La", "A2", 45, stringCount = 2),
                CourseTarget(5, "5. Tel", "5th (Jahārkāh)", "Fa", "F2", 41, stringCount = 2),
                CourseTarget(6, "6. Bam", "6th (Rāst)", "Do", "C2", 36, stringCount = 1)
            )
        ),

        // --- OPENED FREE POPULAR BAGLAMA VARIANTS (4) ---
        MakamTuningPreset(
            id = "baglama_misket",
            family = MakamInstrument.BAGLAMA_SHORT,
            titleTr = "Misket Düzeni",
            titleEn = "Bağlama · Misket Düzeni",
            subtitleEn = "Alt F#3 · Orta D3 · Üst A3",
            isProOnly = false,
            courses = listOf(
                CourseTarget(1, "Alt Tel", "Bottom", "Fa#", "F#3", 54, stringCount = 3, isThinSteel = true),
                CourseTarget(2, "Orta Tel", "Middle", "Re", "D3", 50, stringCount = 2),
                CourseTarget(3, "Üst Tel", "Top (Bam)", "La", "A3", 57, stringCount = 2, hasOctaveBamString = true)
            )
        ),
        MakamTuningPreset(
            id = "baglama_mustezat",
            family = MakamInstrument.BAGLAMA_SHORT,
            titleTr = "Müstezat Düzeni",
            titleEn = "Bağlama · Müstezat Düzeni",
            subtitleEn = "Alt F3 · Orta D3 · Üst A3",
            isProOnly = true,
            courses = listOf(
                CourseTarget(1, "Alt Tel", "Bottom", "Fa", "F3", 53, stringCount = 3, isThinSteel = true),
                CourseTarget(2, "Orta Tel", "Middle", "Re", "D3", 50, stringCount = 2),
                CourseTarget(3, "Üst Tel", "Top (Bam)", "La", "A3", 57, stringCount = 2, hasOctaveBamString = true)
            )
        ),
        MakamTuningPreset(
            id = "baglama_abdal",
            family = MakamInstrument.BAGLAMA_LONG,
            titleTr = "Abdal / Bozuk Düzeni",
            titleEn = "Abdal / Bozuk Düzeni",
            subtitleEn = "Alt A3 · Orta D3 · Üst A2",
            isProOnly = false,
            courses = listOf(
                CourseTarget(1, "Alt Tel", "Bottom", "La", "A3", 57, stringCount = 3, isThinSteel = true),
                CourseTarget(2, "Orta Tel", "Middle", "Re", "D3", 50, stringCount = 2),
                CourseTarget(3, "Üst Tel", "Top (Bam)", "La", "A2", 45, stringCount = 2, hasOctaveBamString = true)
            )
        ),
        MakamTuningPreset(
            id = "baglama_fidayda",
            family = MakamInstrument.BAGLAMA_SHORT,
            titleTr = "Fidayda Düzeni",
            titleEn = "Bağlama · Fidayda Düzeni",
            subtitleEn = "Alt D4 · Orta G3 · Üst G3",
            isProOnly = true,
            courses = listOf(
                CourseTarget(1, "Alt Tel", "Bottom", "Re", "D4", 62, stringCount = 3, isThinSteel = true),
                CourseTarget(2, "Orta Tel", "Middle", "Sol", "G3", 55, stringCount = 2),
                CourseTarget(3, "Üst Tel", "Top", "Sol", "G3", 55, stringCount = 2, hasOctaveBamString = true)
            )
        ),
        MakamTuningPreset(
            id = "cura_baglama",
            family = MakamInstrument.BAGLAMA_SHORT,
            titleTr = "Cura Bağlama",
            titleEn = "Cura (Small Saz)",
            subtitleEn = "Alt G4 · Orta C4 · Üst D4",
            isProOnly = false,
            courses = listOf(
                CourseTarget(1, "Alt Tel", "Bottom", "Sol", "G4", 67, stringCount = 2, isThinSteel = true),
                CourseTarget(2, "Orta Tel", "Middle", "Do", "C4", 60, stringCount = 2),
                CourseTarget(3, "Üst Tel", "Top (Bam)", "Re", "D4", 62, stringCount = 2, hasOctaveBamString = true)
            )
        ),
        MakamTuningPreset(
            id = "divan_sazi",
            family = MakamInstrument.BAGLAMA_LONG,
            titleTr = "Divan Sazı (Meydan)",
            titleEn = "Divan Sazı (Bass Bağlama)",
            subtitleEn = "Alt E3 · Orta A2 · Üst D3 (Bam)",
            isProOnly = false,
            courses = listOf(
                CourseTarget(1, "Alt Tel", "Bottom", "Mi", "E3", 52, stringCount = 3, isThinSteel = true),
                CourseTarget(2, "Orta Tel", "Middle", "La", "A2", 45, stringCount = 2),
                CourseTarget(3, "Üst Tel", "Top (Bam)", "Re", "D3", 50, stringCount = 2, hasOctaveBamString = true)
            )
        ),
        MakamTuningPreset(
            id = "tanbur_std",
            family = MakamInstrument.REGIONAL_PRO,
            titleTr = "Türk Tanburu",
            titleEn = "Turkish Tanbur",
            subtitleEn = "Yegâh D2 · Aşiran A2 · D3",
            isProOnly = true,
            courses = listOf(
                CourseTarget(1, "Alt Çift", "1st Pair (D3)", "Re", "D3", 50, stringCount = 2, isThinSteel = true),
                CourseTarget(2, "Orta", "2nd (A2)", "La", "A2", 45, stringCount = 2),
                CourseTarget(3, "Bam", "3rd (D2)", "Re", "D2", 38, stringCount = 2, hasOctaveBamString = true)
            )
        ),
        MakamTuningPreset(
            id = "cumbus_std",
            family = MakamInstrument.REGIONAL_PRO,
            titleTr = "Cümbüş",
            titleEn = "Cümbüş (Turkish Oud Tuning)",
            subtitleEn = "E2 · A2 · D3 · G3 · B3 · E4",
            isProOnly = true,
            courses = listOf(
                CourseTarget(1, "1. Tel", "1st (E4)", "Mi", "E4", 64, stringCount = 2, isThinSteel = true),
                CourseTarget(2, "2. Tel", "2nd (B3)", "Si", "B3", 59, stringCount = 2),
                CourseTarget(3, "3. Tel", "3rd (G3)", "Sol", "G3", 55, stringCount = 2),
                CourseTarget(4, "4. Tel", "4th (D3)", "Re", "D3", 50, stringCount = 2),
                CourseTarget(5, "5. Tel", "5th (A2)", "La", "A2", 45, stringCount = 2),
                CourseTarget(6, "6. Bam", "6th (E2)", "Mi", "E2", 40, stringCount = 2)
            )
        ),
        MakamTuningPreset(
            id = "qanun_ref",
            family = MakamInstrument.REGIONAL_PRO,
            titleTr = "Kanun · Rast Referans",
            titleEn = "Kanun / Qanun (Rast Mandal Ref)",
            subtitleEn = "D3 · E3 · F#3(-1k) · G3 · A3 · B3(-1k)",
            isProOnly = true,
            courses = listOf(
                CourseTarget(1, "Rast", "D3 (Rast)", "Re", "D3", 50, 0.0, stringCount = 3),
                CourseTarget(2, "Dügâh", "E3", "Mi", "E3", 52, 0.0, stringCount = 3),
                CourseTarget(3, "Segâh", "F#3 (-1k)", "Fa#", "F#3", 54, -HOLDRIAN_COMMA_CENTS, stringCount = 3),
                CourseTarget(4, "Çargâh", "G3", "Sol", "G3", 55, 0.0, stringCount = 3),
                CourseTarget(5, "Nevâ", "A3", "La", "A3", 57, 0.0, stringCount = 3),
                CourseTarget(6, "Eviç", "B3 (-1k)", "Si", "B3", 59, -HOLDRIAN_COMMA_CENTS, stringCount = 3)
            )
        ),
        MakamTuningPreset(
            id = "dombra_kazakh",
            family = MakamInstrument.REGIONAL_PRO,
            titleTr = "Dombra (Quart Tuning)",
            titleEn = "Dombra (D3 - G3)",
            subtitleEn = "Alt G3 · Üst D3",
            isProOnly = true,
            courses = listOf(
                CourseTarget(1, "Üst", "Upper (G3)", "Sol", "G3", 55, stringCount = 1),
                CourseTarget(2, "Alt", "Lower (D3)", "Re", "D3", 50, stringCount = 1)
            )
        ),
        MakamTuningPreset(
            id = "persian_tar",
            family = MakamInstrument.REGIONAL_PRO,
            titleTr = "İran Tar / Setar",
            titleEn = "Persian Tar / Setar",
            subtitleEn = "1. Beyaz C4 · 2. Sarı G3 · 3. Bam C3",
            isProOnly = true,
            courses = listOf(
                CourseTarget(1, "1. Beyaz", "1st White (C4)", "Do", "C4", 60, stringCount = 2, isThinSteel = true),
                CourseTarget(2, "2. Sarı", "2nd Yellow (G3)", "Sol", "G3", 55, stringCount = 2),
                CourseTarget(3, "3. Bam", "3rd Bass (C3)", "Do", "C3", 48, stringCount = 2, hasOctaveBamString = true)
            )
        )
    )

    private fun koma(k: Int): Double = k * HOLDRIAN_COMMA_CENTS

    // 53-TET Holdrian comma step sizes vs 24-TET Arabic quarter-tone step sizes relative to Karar (0c)
    val MAKAM_SCALES: List<MakamScale> = listOf(
        MakamScale(
            id = "rast",
            nameTr = "Rast",
            nameEn = "Rast",
            isProOnly = false,
            degrees = listOf(
                MakamScaleDegree(1, "Karar", 0.0, 0.0),
                MakamScaleDegree(2, "2. (9k)", koma(9), 200.0),
                MakamScaleDegree(3, "Segâh (17k)", koma(17), 350.0),
                MakamScaleDegree(4, "4. (22k)", koma(22), 500.0),
                MakamScaleDegree(5, "5. (31k)", koma(31), 700.0),
                MakamScaleDegree(6, "6. (40k)", koma(40), 900.0),
                MakamScaleDegree(7, "Eviç (48k)", koma(48), 1050.0)
            )
        ),
        MakamScale(
            id = "ussak",
            nameTr = "Uşşak",
            nameEn = "Uşşak / Bayati",
            isProOnly = false,
            degrees = listOf(
                MakamScaleDegree(1, "Karar", 0.0, 0.0),
                MakamScaleDegree(2, "Segâh (8k)", koma(8), 150.0),
                MakamScaleDegree(3, "3. (13k)", koma(13), 300.0),
                MakamScaleDegree(4, "4. (22k)", koma(22), 500.0),
                MakamScaleDegree(5, "5. (31k)", koma(31), 700.0),
                MakamScaleDegree(6, "6. (35k)", koma(35), 800.0),
                MakamScaleDegree(7, "7. (44k)", koma(44), 1000.0)
            )
        ),
        MakamScale(
            id = "hicaz",
            nameTr = "Hicaz",
            nameEn = "Hicaz / Hijaz",
            isProOnly = false,
            degrees = listOf(
                MakamScaleDegree(1, "Karar", 0.0, 0.0),
                MakamScaleDegree(2, "Dik Kürdi (5k)", koma(5), 100.0),
                MakamScaleDegree(3, "Nim Hicaz (17k)", koma(17), 400.0),
                MakamScaleDegree(4, "4. (22k)", koma(22), 500.0),
                MakamScaleDegree(5, "5. (31k)", koma(31), 700.0),
                MakamScaleDegree(6, "6. (35k)", koma(35), 800.0),
                MakamScaleDegree(7, "7. (44k)", koma(44), 1000.0)
            )
        ),
        MakamScale(
            id = "huseyni",
            nameTr = "Hüseyni",
            nameEn = "Hüseyni",
            isProOnly = false,
            degrees = listOf(
                MakamScaleDegree(1, "Karar", 0.0, 0.0),
                MakamScaleDegree(2, "Segâh (8k)", koma(8), 150.0),
                MakamScaleDegree(3, "3. (13k)", koma(13), 300.0),
                MakamScaleDegree(4, "4. (22k)", koma(22), 500.0),
                MakamScaleDegree(5, "Hüseyni (31k)", koma(31), 700.0),
                MakamScaleDegree(6, "Eviç (39k)", koma(39), 850.0),
                MakamScaleDegree(7, "7. (44k)", koma(44), 1000.0)
            )
        ),
        MakamScale(
            id = "kurdi",
            nameTr = "Kürdi",
            nameEn = "Kürdi",
            isProOnly = true,
            degrees = listOf(
                MakamScaleDegree(1, "Karar", 0.0, 0.0),
                MakamScaleDegree(2, "Kürdi (4k)", koma(4), 100.0),
                MakamScaleDegree(3, "3. (13k)", koma(13), 300.0),
                MakamScaleDegree(4, "4. (22k)", koma(22), 500.0),
                MakamScaleDegree(5, "5. (31k)", koma(31), 700.0),
                MakamScaleDegree(6, "6. (35k)", koma(35), 800.0),
                MakamScaleDegree(7, "7. (44k)", koma(44), 1000.0)
            )
        ),
        MakamScale(
            id = "segah",
            nameTr = "Segâh",
            nameEn = "Segâh / Sikah",
            isProOnly = true,
            degrees = listOf(
                MakamScaleDegree(1, "Karar (Segâh)", 0.0, 0.0),
                MakamScaleDegree(2, "2. (5k)", koma(5), 150.0),
                MakamScaleDegree(3, "3. (14k)", koma(14), 350.0),
                MakamScaleDegree(4, "4. (23k)", koma(23), 500.0),
                MakamScaleDegree(5, "5. (31k)", koma(31), 700.0),
                MakamScaleDegree(6, "6. (36k)", koma(36), 850.0),
                MakamScaleDegree(7, "7. (45k)", koma(45), 1050.0)
            )
        ),
        MakamScale(
            id = "saba",
            nameTr = "Saba",
            nameEn = "Saba",
            isProOnly = true,
            degrees = listOf(
                MakamScaleDegree(1, "Karar", 0.0, 0.0),
                MakamScaleDegree(2, "Segâh (8k)", koma(8), 150.0),
                MakamScaleDegree(3, "3. (13k)", koma(13), 300.0),
                MakamScaleDegree(4, "Hicaz (18k)", koma(18), 400.0),
                MakamScaleDegree(5, "5. (31k)", koma(31), 700.0),
                MakamScaleDegree(6, "6. (35k)", koma(35), 800.0),
                MakamScaleDegree(7, "7. (44k)", koma(44), 1000.0)
            )
        ),
        MakamScale(
            id = "nihavend",
            nameTr = "Nihavend",
            nameEn = "Nihavend",
            isProOnly = false,
            degrees = listOf(
                MakamScaleDegree(1, "Karar", 0.0, 0.0),
                MakamScaleDegree(2, "2. (9k)", koma(9), 200.0),
                MakamScaleDegree(3, "3. (13k)", koma(13), 300.0),
                MakamScaleDegree(4, "4. (22k)", koma(22), 500.0),
                MakamScaleDegree(5, "5. (31k)", koma(31), 700.0),
                MakamScaleDegree(6, "6. (35k)", koma(35), 800.0),
                MakamScaleDegree(7, "7. (49k)", koma(49), 1100.0)
            )
        )
    )

    val KARAR_NOTES: List<Pair<String, Int>> = listOf(
        "La (A3)" to 57,
        "Re (D4)" to 62,
        "Sol (G3)" to 55,
        "Do (C4)" to 60,
        "Mi (E3)" to 52,
        "Si (B3)" to 59
    )

    // Tekne Boyu (Bağlama bowl length in cm) -> Safe default Karar pitch to prevent over-tension snaps
    // 42cm+ recommends switching directly to Uzun Sap · Kara Düzen (La Karar, A3-D3-G3) rather than distorting Kısa Sap intervals.
    val TEKNE_KARAR_GUIDES: List<TekneKararGuide> = listOf(
        TekneKararGuide("tekne_38", "38–39cm", "Re", "D", 0),
        TekneKararGuide("tekne_39", "39–40cm", "Do#", "C#", -1),
        TekneKararGuide("tekne_40", "40–41cm", "Do", "C", -2),
        TekneKararGuide("tekne_41", "41–42cm", "Si", "B", -3),
        TekneKararGuide("tekne_42", "42cm+", "La (Uzun)", "A (Long)", 0, recommendedPresetId = "baglama_uzun_kara")
    )

    // Eastern Usul Rhythm Patterns (Free: 2/4, 4/4, 9/8 Aksak; Pro: 5/8, 7/8, 10/8)
    val USUL_PATTERNS: List<UsulPattern> = listOf(
        UsulPattern(
            id = "nim_sofyan",
            nameTr = "Nim Sofyan",
            nameEn = "Nim Sofyan",
            timeSignature = "2/4",
            subdivisionLabel = "2",
            defaultBpm = 92,
            isProOnly = false,
            beats = listOf(UsulHit.DUM, UsulHit.TEK)
        ),
        UsulPattern(
            id = "sofyan",
            nameTr = "Sofyan",
            nameEn = "Sofyan",
            timeSignature = "4/4",
            subdivisionLabel = "2+2",
            defaultBpm = 96,
            isProOnly = false,
            beats = listOf(UsulHit.DUM, UsulHit.REST, UsulHit.TEK, UsulHit.KA)
        ),
        UsulPattern(
            id = "aksak_9_8",
            nameTr = "Aksak",
            nameEn = "Aksak (Zeybek / Oyun Havası)",
            timeSignature = "9/8",
            subdivisionLabel = "2+2+2+3",
            defaultBpm = 132,
            isProOnly = false,
            beats = listOf(
                UsulHit.DUM, UsulHit.REST,
                UsulHit.TEK, UsulHit.REST,
                UsulHit.DUM, UsulHit.REST,
                UsulHit.TEK, UsulHit.REST, UsulHit.KA
            )
        ),
        UsulPattern(
            id = "turk_aksagi_5_8",
            nameTr = "Türk Aksağı",
            nameEn = "Türk Aksağı",
            timeSignature = "5/8",
            subdivisionLabel = "2+3",
            defaultBpm = 126,
            isProOnly = false,
            beats = listOf(
                UsulHit.DUM, UsulHit.REST,
                UsulHit.TEK, UsulHit.REST, UsulHit.KA
            )
        ),
        UsulPattern(
            id = "devri_hindi_7_8",
            nameTr = "Devr-i Hindi",
            nameEn = "Devr-i Hindi",
            timeSignature = "7/8",
            subdivisionLabel = "3+2+2",
            defaultBpm = 130,
            isProOnly = false,
            beats = listOf(
                UsulHit.DUM, UsulHit.REST, UsulHit.TEK,
                UsulHit.DUM, UsulHit.REST,
                UsulHit.TEK, UsulHit.KA
            )
        ),
        UsulPattern(
            id = "curcuna_10_8",
            nameTr = "Curcuna",
            nameEn = "Curcuna",
            timeSignature = "10/8",
            subdivisionLabel = "3+2+2+3",
            defaultBpm = 136,
            isProOnly = true,
            beats = listOf(
                UsulHit.DUM, UsulHit.REST, UsulHit.KA,
                UsulHit.TEK, UsulHit.REST,
                UsulHit.DUM, UsulHit.REST,
                UsulHit.TEK, UsulHit.REST, UsulHit.KA
            )
        )
    )
}

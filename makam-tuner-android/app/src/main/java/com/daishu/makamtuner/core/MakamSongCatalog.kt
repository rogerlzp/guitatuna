package com.daishu.makamtuner.core

import kotlin.math.pow

enum class MakamDifficulty {
    CIRAK, // L1 Apprentice (single course simplified)
    KALFA, // L2 Journeyman (3 courses + real Koma)
    USTA   // L3 Master (full speed + tight tolerance + alternating Tezene)
}

enum class TezeneDir {
    DOWN,
    UP
}

data class MakamNoteEvent(
    val index: Int,
    val beatStart: Double,
    val durationBeats: Double,
    val courseIndex: Int,      // 1=Alt (D4/Re), 2=Orta (G3/Sol), 3=Üst (A3/La)
    val perdeFret: Int,        // 0=Open, 1..9 visual fretboard slot (microtonal positions highlighted when isMicrotonalKoma=true)
    val labelTr: String,
    val solfege: String,
    val targetHz: Double,
    val isMicrotonalKoma: Boolean = false,
    val tezene: TezeneDir = TezeneDir.DOWN
)

data class MakamSong(
    val id: String,
    val titleTr: String,
    val titleEn: String,
    val titleZh: String,
    val subtitleTr: String,
    val subtitleEn: String,
    val subtitleZh: String,
    val makamId: String,
    val usulId: String,
    val defaultBpm: Int,
    val system: MicrotonalSystem,
    val isProOnly: Boolean,
    val isWeeklyChallenge: Boolean = false,
    val notes: List<MakamNoteEvent>
) {
    fun localizedTitle(lang: String): String = when (lang) {
        "tr" -> titleTr
        "zh" -> titleZh
        else -> titleEn
    }

    fun localizedSubtitle(lang: String): String = when (lang) {
        "tr" -> subtitleTr
        "zh" -> subtitleZh
        else -> subtitleEn
    }
}

object MakamAdaptiveArranger {

    fun arrange(song: MakamSong, difficulty: MakamDifficulty): List<MakamNoteEvent> {
        return when (difficulty) {
            MakamDifficulty.CIRAK -> song.notes.mapIndexed { idx, n ->
                n.copy(
                    index = idx,
                    courseIndex = 1,
                    perdeFret = (n.perdeFret).coerceIn(0, 8),
                    tezene = TezeneDir.DOWN
                )
            }
            MakamDifficulty.KALFA -> song.notes.mapIndexed { idx, n -> n.copy(index = idx) }
            MakamDifficulty.USTA -> song.notes.mapIndexed { idx, n ->
                n.copy(
                    index = idx,
                    tezene = if (idx % 2 == 0) TezeneDir.DOWN else TezeneDir.UP
                )
            }
        }
    }
}

/**
 * 100% Public-Domain (Ottoman / Anonymous Traditional) Full A+B+C Bağlama & Oud Song Catalog (pure JVM).
 * Zero copyrighted modern repertoire is included.
 */
object MakamSongCatalog {

    private fun hzFromMidi(midi: Int, centsOffset: Double = 0.0): Double {
        return 440.0 * 2.0.pow(((midi - 69.0) + centsOffset / 100.0) / 12.0)
    }

    // Standard open/stopped pitches & authentic microtonal comma / quarter-tone notes
    private val B3_SEGAH_A = hzFromMidi(59, -45.3)       // Segâh on Dügâh(A3): ~2 komas flat of B3
    private val E4_EVIC_SEGAH = hzFromMidi(64, -22.64)   // ~1 koma flat Mi
    private val FS4_KOMA = hzFromMidi(66, -22.64)        // ~1 koma flat Fa# (Eviç / Mahur flavor)
    private val ARABIC_E4_QUARTER = hzFromMidi(64, -50.0)// 24-TET half-flat Mi
    private val ARABIC_B3_QUARTER = hzFromMidi(59, -50.0)// 24-TET half-flat Si

    private fun n(
        idx: Int,
        beat: Double,
        dur: Double,
        course: Int,
        fret: Int,
        label: String,
        solf: String,
        hz: Double,
        koma: Boolean = false,
        dir: TezeneDir = TezeneDir.DOWN
    ) = MakamNoteEvent(idx, beat, dur, course, fret, label, solf, hz, koma, dir)

    val SONGS: List<MakamSong> = listOf(
        // 1. Üsküdar'a Gider İken (Kâtibim) - Full 28-note A + B + Refrain (~22s)
        MakamSong(
            id = "katibim",
            titleTr = "Üsküdar'a Gider İken (Kâtibim)",
            titleEn = "Kâtibim (Üsküdar'a Gider İken)",
            titleZh = "前往于斯屈达尔 (Kâtibim · 完整段落)",
            subtitleTr = "Anonim · Nihavend · 4/4 Sofyan (Tam Bölüm)",
            subtitleEn = "Public Domain · Full A+B Arrangement · 4/4 Sofyan",
            subtitleZh = "百年奥斯曼公版完整段 · Nihavend · 4/4 Sofyan 节奏",
            makamId = "nihavend",
            usulId = "sofyan",
            defaultBpm = 94,
            system = MicrotonalSystem.TURKISH_53_TET,
            isProOnly = false,
            notes = listOf(
                // Phrase A: Üsküdar'a gider iken
                n(0, 0.0, 1.0, 1, 0, "Re", "Re", hzFromMidi(62)),
                n(1, 1.0, 1.0, 1, 2, "Mi", "Mi", hzFromMidi(64)),
                n(2, 2.0, 1.0, 1, 3, "Fa", "Fa", hzFromMidi(65)),
                n(3, 3.0, 1.0, 1, 5, "Sol", "Sol", hzFromMidi(67)),
                n(4, 4.0, 1.0, 1, 7, "La", "La", hzFromMidi(69), dir = TezeneDir.UP),
                n(5, 5.0, 1.0, 1, 5, "Sol", "Sol", hzFromMidi(67)),
                n(6, 6.0, 1.0, 1, 3, "Fa", "Fa", hzFromMidi(65)),
                n(7, 7.0, 1.0, 1, 2, "Mi", "Mi", hzFromMidi(64)),
                // Phrase A2: Aldı da bir yağmur
                n(8, 8.0, 1.0, 1, 3, "Fa", "Fa", hzFromMidi(65)),
                n(9, 9.0, 1.0, 1, 5, "Sol", "Sol", hzFromMidi(67)),
                n(10, 10.0, 1.0, 1, 3, "Fa", "Fa", hzFromMidi(65)),
                n(11, 11.0, 1.0, 1, 2, "Mi", "Mi", hzFromMidi(64)),
                n(12, 12.0, 1.0, 1, 0, "Re", "Re", hzFromMidi(62)),
                n(13, 13.0, 1.0, 3, 3, "Do", "Do", hzFromMidi(60)),
                n(14, 14.0, 2.0, 1, 0, "Re (Yarım Karar)", "Re", hzFromMidi(62)),
                // Phrase B: Kâtibimin setresi uzun (High octave flourish)
                n(15, 16.0, 1.0, 1, 5, "Sol", "Sol", hzFromMidi(67)),
                n(16, 17.0, 1.0, 1, 7, "La", "La", hzFromMidi(69), dir = TezeneDir.UP),
                n(17, 18.0, 1.0, 1, 7, "Si♭", "Si♭", hzFromMidi(70)),
                n(18, 19.0, 1.0, 1, 7, "La", "La", hzFromMidi(69)),
                n(19, 20.0, 1.0, 1, 5, "Sol", "Sol", hzFromMidi(67)),
                n(20, 21.0, 1.0, 1, 3, "Fa", "Fa", hzFromMidi(65)),
                n(21, 22.0, 1.0, 1, 5, "Sol", "Sol", hzFromMidi(67)),
                n(22, 23.0, 1.0, 1, 2, "Mi", "Mi", hzFromMidi(64)),
                // Refrain Cadence
                n(23, 24.0, 1.0, 1, 3, "Fa", "Fa", hzFromMidi(65)),
                n(24, 25.0, 1.0, 1, 2, "Mi", "Mi", hzFromMidi(64)),
                n(25, 26.0, 1.0, 1, 1, "Mi♭", "Mi♭", hzFromMidi(63)),
                n(26, 27.0, 1.0, 3, 3, "Do", "Do", hzFromMidi(60)),
                n(27, 28.0, 2.5, 1, 0, "Re (Karar)", "Re", hzFromMidi(62))
            )
        ),

        // 2. Çanakkale Türküsü - Full 26-note A + B Ballad (~23s)
        MakamSong(
            id = "canakkale",
            titleTr = "Çanakkale Türküsü",
            titleEn = "Ballad of Çanakkale",
            titleZh = "恰纳卡莱民谣（Koma 完整乐段）",
            subtitleTr = "Anonim · Hüseyni · 4/4 Sofyan (Tam Bölüm)",
            subtitleEn = "Public Domain · Hüseyni Full A+B (with Segâh Koma)",
            subtitleZh = "百年公版完整 A+B · Hüseyni 调式含 Segâh Koma",
            makamId = "huseyni",
            usulId = "sofyan",
            defaultBpm = 80,
            system = MicrotonalSystem.TURKISH_53_TET,
            isProOnly = false,
            notes = listOf(
                // A section
                n(0, 0.0, 1.0, 2, 0, "Sol", "Sol", hzFromMidi(55)),
                n(1, 1.0, 1.0, 3, 0, "La", "La", hzFromMidi(57)),
                n(2, 2.0, 1.0, 3, 2, "Segâh (-2k)", "Si♭k", B3_SEGAH_A, koma = true),
                n(3, 3.0, 1.0, 3, 3, "Do", "Do", hzFromMidi(60)),
                n(4, 4.0, 1.5, 1, 0, "Re", "Re", hzFromMidi(62)),
                n(5, 5.5, 1.0, 1, 2, "Mi (-1k)", "Mi♭k", E4_EVIC_SEGAH, koma = true),
                n(6, 6.5, 1.5, 1, 0, "Re", "Re", hzFromMidi(62)),
                n(7, 8.0, 1.0, 3, 3, "Do", "Do", hzFromMidi(60)),
                n(8, 9.0, 1.0, 3, 2, "Segâh (-2k)", "Si♭k", B3_SEGAH_A, koma = true),
                n(9, 10.0, 1.0, 3, 0, "La", "La", hzFromMidi(57)),
                n(10, 11.0, 1.0, 2, 0, "Sol", "Sol", hzFromMidi(55)),
                n(11, 12.0, 2.0, 3, 0, "La (Yarım Karar)", "La", hzFromMidi(57)),
                // B section: Çanakkale içinde vurdular beni
                n(12, 14.0, 1.0, 1, 0, "Re", "Re", hzFromMidi(62)),
                n(13, 15.0, 1.0, 1, 2, "Mi (-1k)", "Mi♭k", E4_EVIC_SEGAH, koma = true),
                n(14, 16.0, 1.0, 1, 3, "Fa", "Fa", hzFromMidi(65)),
                n(15, 17.0, 1.0, 1, 5, "Sol", "Sol", hzFromMidi(67), dir = TezeneDir.UP),
                n(16, 18.0, 1.0, 1, 3, "Fa", "Fa", hzFromMidi(65)),
                n(17, 19.0, 1.0, 1, 2, "Mi (-1k)", "Mi♭k", E4_EVIC_SEGAH, koma = true),
                n(18, 20.0, 1.5, 1, 0, "Re", "Re", hzFromMidi(62)),
                n(19, 21.5, 1.0, 3, 3, "Do", "Do", hzFromMidi(60)),
                n(20, 22.5, 1.0, 3, 2, "Segâh (-2k)", "Si♭k", B3_SEGAH_A, koma = true),
                n(21, 23.5, 1.0, 3, 0, "La", "La", hzFromMidi(57)),
                n(22, 24.5, 1.0, 3, 2, "Segâh (-2k)", "Si♭k", B3_SEGAH_A, koma = true),
                n(23, 25.5, 1.0, 3, 0, "La", "La", hzFromMidi(57)),
                n(24, 26.5, 1.0, 2, 0, "Sol", "Sol", hzFromMidi(55)),
                n(25, 27.5, 2.5, 3, 0, "La (Karar)", "La", hzFromMidi(57))
            )
        ),

        // 3. Sarı Gelin - Full 26-note Uşşak Anatolian Folk (~23s)
        MakamSong(
            id = "sari_gelin",
            titleTr = "Sarı Gelin",
            titleEn = "Sarı Gelin (Anatolian Folk)",
            titleZh = "黄色新娘 Sarı Gelin（Uşşak 完整版）",
            subtitleTr = "Anonim · Uşşak · 4/4 Sofyan (Tam Bölüm)",
            subtitleEn = "Public Domain · Full Uşşak A+B (Microtonal Koma)",
            subtitleZh = "百年安纳托利亚公版完整段 · Uşşak 微分音练习",
            makamId = "ussak",
            usulId = "sofyan",
            defaultBpm = 82,
            system = MicrotonalSystem.TURKISH_53_TET,
            isProOnly = false,
            notes = listOf(
                n(0, 0.0, 1.0, 1, 0, "Re", "Re", hzFromMidi(62)),
                n(1, 1.0, 1.0, 1, 2, "Mi (-1k)", "Mi♭k", E4_EVIC_SEGAH, koma = true),
                n(2, 2.0, 1.0, 1, 3, "Fa", "Fa", hzFromMidi(65)),
                n(3, 3.0, 1.0, 1, 5, "Sol", "Sol", hzFromMidi(67)),
                n(4, 4.0, 1.5, 1, 3, "Fa", "Fa", hzFromMidi(65)),
                n(5, 5.5, 1.0, 1, 2, "Mi (-1k)", "Mi♭k", E4_EVIC_SEGAH, koma = true),
                n(6, 6.5, 1.5, 1, 0, "Re", "Re", hzFromMidi(62)),
                n(7, 8.0, 1.0, 3, 3, "Do", "Do", hzFromMidi(60)),
                n(8, 9.0, 1.0, 3, 2, "Segâh (-2k)", "Si♭k", B3_SEGAH_A, koma = true),
                n(9, 10.0, 2.0, 3, 0, "La", "La", hzFromMidi(57)),
                // B phrase
                n(10, 12.0, 1.0, 1, 3, "Fa", "Fa", hzFromMidi(65)),
                n(11, 13.0, 1.0, 1, 5, "Sol", "Sol", hzFromMidi(67)),
                n(12, 14.0, 1.0, 1, 7, "La", "La", hzFromMidi(69), dir = TezeneDir.UP),
                n(13, 15.0, 1.0, 1, 5, "Sol", "Sol", hzFromMidi(67)),
                n(14, 16.0, 1.0, 1, 3, "Fa", "Fa", hzFromMidi(65)),
                n(15, 17.0, 1.0, 1, 2, "Mi (-1k)", "Mi♭k", E4_EVIC_SEGAH, koma = true),
                n(16, 18.0, 1.0, 1, 3, "Fa", "Fa", hzFromMidi(65)),
                n(17, 19.0, 1.0, 1, 2, "Mi (-1k)", "Mi♭k", E4_EVIC_SEGAH, koma = true),
                n(18, 20.0, 1.5, 1, 0, "Re", "Re", hzFromMidi(62)),
                n(19, 21.5, 1.0, 3, 3, "Do", "Do", hzFromMidi(60)),
                n(20, 22.5, 1.0, 3, 2, "Segâh (-2k)", "Si♭k", B3_SEGAH_A, koma = true),
                n(21, 23.5, 1.0, 3, 0, "La", "La", hzFromMidi(57)),
                n(22, 24.5, 1.0, 2, 0, "Sol", "Sol", hzFromMidi(55)),
                n(23, 25.5, 1.0, 3, 2, "Segâh (-2k)", "Si♭k", B3_SEGAH_A, koma = true),
                n(24, 26.5, 1.0, 3, 0, "La", "La", hzFromMidi(57)),
                n(25, 27.5, 2.5, 3, 0, "La (Karar)", "La", hzFromMidi(57))
            )
        ),

        // 4. Harmandalı Zeybeği - Weekly Arena Challenge 9/8 Aksak (Full 28-note A + B)
        MakamSong(
            id = "harmandali_9_8",
            titleTr = "Harmandalı Zeybeği (Haftalık Arena)",
            titleEn = "Harmandalı Zeybeği (Weekly Arena)",
            titleZh = "Harmandalı 9/8 泽贝克（周赛完整打榜曲）",
            subtitleTr = "Anonim Ege Zeybeği · Rast · 9/8 Aksak (Tam Bölüm)",
            subtitleEn = "Public Domain · Full 9/8 Aksak (2+2+2+3) Arena Challenge",
            subtitleZh = "爱琴海百年公版完整段 · 9/8 跛脚拍实战打榜",
            makamId = "rast",
            usulId = "aksak_9_8",
            defaultBpm = 110,
            system = MicrotonalSystem.TURKISH_53_TET,
            isProOnly = false,
            isWeeklyChallenge = true,
            notes = listOf(
                // 9/8 Cycle 1 (4.5 quarter beats = 9 eighths)
                n(0, 0.0, 1.0, 1, 5, "Sol", "Sol", hzFromMidi(67)),
                n(1, 1.0, 1.0, 1, 7, "La", "La", hzFromMidi(69), dir = TezeneDir.UP),
                n(2, 2.0, 1.0, 1, 5, "Sol", "Sol", hzFromMidi(67)),
                n(3, 3.0, 1.5, 1, 4, "Fa# (-1k)", "Fa#k", FS4_KOMA, koma = true),
                // Cycle 2
                n(4, 4.5, 1.0, 1, 2, "Mi", "Mi", hzFromMidi(64)),
                n(5, 5.5, 1.0, 1, 4, "Fa# (-1k)", "Fa#k", FS4_KOMA, koma = true),
                n(6, 6.5, 1.0, 1, 5, "Sol", "Sol", hzFromMidi(67)),
                n(7, 7.5, 1.5, 1, 2, "Mi (-1k)", "Mi♭k", E4_EVIC_SEGAH, koma = true),
                // Cycle 3 (Heroic Zeybek descent)
                n(8, 9.0, 1.0, 1, 0, "Re", "Re", hzFromMidi(62)),
                n(9, 10.0, 1.0, 1, 2, "Mi", "Mi", hzFromMidi(64)),
                n(10, 11.0, 1.0, 1, 4, "Fa# (-1k)", "Fa#k", FS4_KOMA, koma = true),
                n(11, 12.0, 1.5, 1, 5, "Sol", "Sol", hzFromMidi(67)),
                // Cycle 4
                n(12, 13.5, 1.0, 1, 7, "La", "La", hzFromMidi(69), dir = TezeneDir.UP),
                n(13, 14.5, 1.0, 1, 5, "Sol", "Sol", hzFromMidi(67)),
                n(14, 15.5, 1.0, 1, 4, "Fa# (-1k)", "Fa#k", FS4_KOMA, koma = true),
                n(15, 16.5, 1.5, 1, 2, "Mi (-1k)", "Mi♭k", E4_EVIC_SEGAH, koma = true),
                // Cycle 5 (B Motif)
                n(16, 18.0, 1.0, 1, 5, "Sol", "Sol", hzFromMidi(67)),
                n(17, 19.0, 1.0, 1, 4, "Fa# (-1k)", "Fa#k", FS4_KOMA, koma = true),
                n(18, 20.0, 1.0, 1, 2, "Mi", "Mi", hzFromMidi(64)),
                n(19, 21.0, 1.5, 1, 0, "Re", "Re", hzFromMidi(62)),
                // Cycle 6 (Final Karar Cadence)
                n(20, 22.5, 1.0, 3, 3, "Do", "Do", hzFromMidi(60)),
                n(21, 23.5, 1.0, 3, 2, "Segâh (-2k)", "Si♭k", B3_SEGAH_A, koma = true),
                n(22, 24.5, 1.0, 3, 0, "La", "La", hzFromMidi(57)),
                n(23, 25.5, 1.5, 1, 0, "Re", "Re", hzFromMidi(62)),
                n(24, 27.0, 1.0, 1, 2, "Mi (-1k)", "Mi♭k", E4_EVIC_SEGAH, koma = true),
                n(25, 28.0, 1.0, 1, 0, "Re", "Re", hzFromMidi(62)),
                n(26, 29.0, 1.0, 3, 0, "La", "La", hzFromMidi(57)),
                n(27, 30.0, 2.0, 1, 0, "Re (Karar)", "Re", hzFromMidi(62))
            )
        ),

        // 5. Lamma Bada Yatathanna - Centuries-old Arabic 24-TET 10/8 (Now FREE for Arabic & all testers!)
        MakamSong(
            id = "lamma_bada",
            titleTr = "Lamma Bada Yatathanna (Arap Klasiği)",
            titleEn = "Lamma Bada Yatathanna (Full A+B)",
            titleZh = "Lamma Bada（阿拉伯 10/8 经典完整版）",
            subtitleTr = "Anonim · 24-TET Çeyrek Ses · 10/8 Curcuna (Ücretsiz)",
            subtitleEn = "Public Domain · Full Arabic 24-TET · 10/8 Samai",
            subtitleZh = "阿拉伯百年公版完整段 · 24-TET 四分之一音 · 10/8 拍",
            makamId = "segah",
            usulId = "curcuna_10_8",
            defaultBpm = 114,
            system = MicrotonalSystem.ARABIC_24_TET,
            isProOnly = false,
            notes = listOf(
                n(0, 0.0, 1.5, 1, 0, "Re", "Re", hzFromMidi(62)),
                n(1, 1.5, 1.0, 1, 2, "Mi ½♭ (24-TET)", "Mi½♭", ARABIC_E4_QUARTER, koma = true),
                n(2, 2.5, 1.0, 1, 3, "Fa", "Fa", hzFromMidi(65)),
                n(3, 3.5, 1.5, 1, 5, "Sol", "Sol", hzFromMidi(67)),
                n(4, 5.0, 1.5, 1, 7, "La", "La", hzFromMidi(69), dir = TezeneDir.UP),
                n(5, 6.5, 1.0, 1, 5, "Sol", "Sol", hzFromMidi(67)),
                n(6, 7.5, 1.0, 1, 3, "Fa", "Fa", hzFromMidi(65)),
                n(7, 8.5, 1.5, 1, 2, "Mi ½♭ (24-TET)", "Mi½♭", ARABIC_E4_QUARTER, koma = true),
                n(8, 10.0, 1.5, 1, 3, "Fa", "Fa", hzFromMidi(65)),
                n(9, 11.5, 1.0, 1, 2, "Mi ½♭ (24-TET)", "Mi½♭", ARABIC_E4_QUARTER, koma = true),
                n(10, 12.5, 1.0, 1, 0, "Re", "Re", hzFromMidi(62)),
                n(11, 13.5, 1.5, 3, 3, "Do", "Do", hzFromMidi(60)),
                n(12, 15.0, 1.5, 3, 2, "Si ½♭ (24-TET)", "Si½♭", ARABIC_B3_QUARTER, koma = true),
                n(13, 16.5, 1.0, 3, 0, "La", "La", hzFromMidi(57)),
                n(14, 17.5, 1.0, 2, 0, "Sol", "Sol", hzFromMidi(55)),
                n(15, 18.5, 1.5, 3, 0, "La", "La", hzFromMidi(57)),
                // B Phrase
                n(16, 20.0, 1.5, 1, 5, "Sol", "Sol", hzFromMidi(67)),
                n(17, 21.5, 1.0, 1, 3, "Fa", "Fa", hzFromMidi(65)),
                n(18, 22.5, 1.0, 1, 2, "Mi ½♭ (24-TET)", "Mi½♭", ARABIC_E4_QUARTER, koma = true),
                n(19, 23.5, 1.5, 1, 0, "Re", "Re", hzFromMidi(62)),
                n(20, 25.0, 1.5, 3, 3, "Do", "Do", hzFromMidi(60)),
                n(21, 26.5, 1.0, 3, 2, "Si ½♭ (24-TET)", "Si½♭", ARABIC_B3_QUARTER, koma = true),
                n(22, 27.5, 1.0, 3, 0, "La", "La", hzFromMidi(57)),
                n(23, 28.5, 1.5, 1, 0, "Re", "Re", hzFromMidi(62)),
                n(24, 30.0, 1.5, 3, 2, "Si ½♭ (24-TET)", "Si½♭", ARABIC_B3_QUARTER, koma = true),
                n(25, 31.5, 2.5, 3, 0, "La (Karar)", "La", hzFromMidi(57))
            )
        ),

        // 6. Nihavend Longa - Santuri Ethem Efendi (d. 1926, Public Domain > 95 yrs) (Pro Master Showcase)
        MakamSong(
            id = "nihavend_longa",
            titleTr = "Nihavend Longa (Santuri Ethem, 1926)",
            titleEn = "Nihavend Longa (Master Etude)",
            titleZh = "Nihavend Longa（奥斯曼炫技大师全段）",
            subtitleTr = "Santuri Ethem (ö.1926) · 2/4 Nim Sofyan (Tam Hız)",
            subtitleEn = "Public Domain (1926) · Full Fast 2/4 Master Challenge",
            subtitleZh = "Santuri Ethem (1926逝) 绝对公版 · 2/4 极速炫技全段",
            makamId = "nihavend",
            usulId = "nim_sofyan",
            defaultBpm = 122,
            system = MicrotonalSystem.TURKISH_53_TET,
            isProOnly = true,
            notes = listOf(
                // A Theme
                n(0, 0.0, 0.5, 1, 5, "Sol", "Sol", hzFromMidi(67)),
                n(1, 0.5, 0.5, 1, 7, "La", "La", hzFromMidi(69), dir = TezeneDir.UP),
                n(2, 1.0, 0.5, 1, 5, "Sol", "Sol", hzFromMidi(67)),
                n(3, 1.5, 0.5, 1, 4, "Fa#", "Fa#", hzFromMidi(66), dir = TezeneDir.UP),
                n(4, 2.0, 0.5, 1, 5, "Sol", "Sol", hzFromMidi(67)),
                n(5, 2.5, 0.5, 1, 3, "Fa", "Fa", hzFromMidi(65), dir = TezeneDir.UP),
                n(6, 3.0, 0.5, 1, 1, "Mi♭", "Mi♭", hzFromMidi(63)),
                n(7, 3.5, 0.5, 1, 0, "Re", "Re", hzFromMidi(62), dir = TezeneDir.UP),
                n(8, 4.0, 0.5, 1, 1, "Mi♭", "Mi♭", hzFromMidi(63)),
                n(9, 4.5, 0.5, 1, 3, "Fa", "Fa", hzFromMidi(65), dir = TezeneDir.UP),
                n(10, 5.0, 0.5, 1, 5, "Sol", "Sol", hzFromMidi(67)),
                n(11, 5.5, 0.5, 1, 3, "Fa", "Fa", hzFromMidi(65), dir = TezeneDir.UP),
                n(12, 6.0, 0.5, 1, 1, "Mi♭", "Mi♭", hzFromMidi(63)),
                n(13, 6.5, 0.5, 1, 0, "Re", "Re", hzFromMidi(62), dir = TezeneDir.UP),
                n(14, 7.0, 1.0, 3, 3, "Do", "Do", hzFromMidi(60)),
                // B Theme (fast Longa run)
                n(15, 8.0, 0.5, 1, 0, "Re", "Re", hzFromMidi(62)),
                n(16, 8.5, 0.5, 1, 2, "Mi", "Mi", hzFromMidi(64), dir = TezeneDir.UP),
                n(17, 9.0, 0.5, 1, 3, "Fa", "Fa", hzFromMidi(65)),
                n(18, 9.5, 0.5, 1, 5, "Sol", "Sol", hzFromMidi(67), dir = TezeneDir.UP),
                n(19, 10.0, 0.5, 1, 7, "La", "La", hzFromMidi(69)),
                n(20, 10.5, 0.5, 1, 7, "Si♭", "Si♭", hzFromMidi(70), dir = TezeneDir.UP),
                n(21, 11.0, 0.5, 1, 7, "La", "La", hzFromMidi(69)),
                n(22, 11.5, 0.5, 1, 5, "Sol", "Sol", hzFromMidi(67), dir = TezeneDir.UP),
                n(23, 12.0, 0.5, 1, 3, "Fa", "Fa", hzFromMidi(65)),
                n(24, 12.5, 0.5, 1, 1, "Mi♭", "Mi♭", hzFromMidi(63), dir = TezeneDir.UP),
                n(25, 13.0, 0.5, 1, 0, "Re", "Re", hzFromMidi(62)),
                n(26, 13.5, 0.5, 3, 3, "Do", "Do", hzFromMidi(60), dir = TezeneDir.UP),
                n(27, 14.0, 0.5, 3, 2, "Segâh", "Si♭k", B3_SEGAH_A, koma = true),
                n(28, 14.5, 0.5, 3, 0, "La", "La", hzFromMidi(57), dir = TezeneDir.UP),
                n(29, 15.0, 0.5, 3, 3, "Do", "Do", hzFromMidi(60)),
                n(30, 15.5, 0.5, 1, 0, "Re", "Re", hzFromMidi(62), dir = TezeneDir.UP),
                n(31, 16.0, 1.5, 1, 0, "Re (Karar)", "Re", hzFromMidi(62))
            )
        )
    )
}

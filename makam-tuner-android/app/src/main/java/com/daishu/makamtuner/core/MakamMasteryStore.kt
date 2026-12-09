package com.daishu.makamtuner.core

import android.content.Context

enum class MakamRank(
    val minXp: Int,
    val titleTr: String,
    val titleEn: String,
    val titleZh: String,
    val badge: String
) {
    CIRAK(0, "Çırak", "Apprentice (Çırak)", "学徒 · Çırak", "🌱"),
    KALFA(150, "Kalfa", "Journeyman (Kalfa)", "匠人 · Kalfa", "🪵"),
    USTA(450, "Usta", "Master (Usta)", "师傅 · Usta", "🔥"),
    SAZENDE(1000, "Sazende", "Virtuoso (Sazende)", "演奏家 · Sazende", "⚡"),
    ASIK(2000, "Üstat / Âşık", "Grandmaster (Âşık)", "宗师 · Âşık", "👑");

    fun localizedTitle(lang: String): String = when (lang) {
        "tr" -> titleTr
        "zh" -> titleZh
        else -> titleEn
    }

    companion object {
        fun forXp(xp: Int): MakamRank {
            var current = CIRAK
            for (r in entries) {
                if (xp >= r.minXp) current = r
            }
            return current
        }

        fun nextRank(current: MakamRank): MakamRank? {
            val idx = entries.indexOf(current)
            return if (idx in 0 until entries.lastIndex) entries[idx + 1] else null
        }
    }
}

data class ArenaLeague(
    val id: String,
    val displayName: String,
    val flag: String
)

data class ArenaEntry(
    val rank: Int,
    val playerName: String,
    val cityTag: String,
    val score: Int,
    val komaPct: Int,
    val isCurrentUser: Boolean = false
)

data class MasteryProgressSnapshot(
    val totalXp: Int,
    val streakDays: Int,
    val selectedLeagueId: String,
    val songBestScores: Map<String, Int>,
    val songBestStars: Map<String, Int>
)

/**
 * Local persistent XP, 5-stage cultural rank & City/Diaspora Arena League store.
 */
object MakamMasteryStore {

    private const val PREFS_NAME = "makam_mastery_prefs"
    private const val KEY_XP = "total_xp"
    private const val KEY_STREAK = "streak_days"
    private const val KEY_LAST_DAY = "last_practice_day"
    private const val KEY_LEAGUE = "selected_league"
    private const val KEY_SONG_SCORE_PREFIX = "song_score_"
    private const val KEY_SONG_STARS_PREFIX = "song_stars_"

    val LEAGUES: List<ArenaLeague> = listOf(
        ArenaLeague("istanbul", "İstanbul", "🇹🇷"),
        ArenaLeague("berlin", "Berlin", "🇩🇪"),
        ArenaLeague("koln", "Köln", "🇩🇪"),
        ArenaLeague("munich", "München", "🇩🇪"),
        ArenaLeague("ankara", "Ankara", "🇹🇷"),
        ArenaLeague("izmir", "İzmir", "🇹🇷"),
        ArenaLeague("global", "Global", "🌍")
    )

    fun load(context: Context): MasteryProgressSnapshot {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val xp = prefs.getInt(KEY_XP, 0)
        val streak = prefs.getInt(KEY_STREAK, 1)
        val league = prefs.getString(KEY_LEAGUE, "istanbul") ?: "istanbul"
        val scores = HashMap<String, Int>()
        val stars = HashMap<String, Int>()
        for (song in MakamSongCatalog.SONGS) {
            val sc = prefs.getInt(KEY_SONG_SCORE_PREFIX + song.id, 0)
            val st = prefs.getInt(KEY_SONG_STARS_PREFIX + song.id, 0)
            if (sc > 0) scores[song.id] = sc
            if (st > 0) stars[song.id] = st
        }
        return MasteryProgressSnapshot(xp, streak, league, scores, stars)
    }

    fun selectLeague(context: Context, leagueId: String): MasteryProgressSnapshot {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_LEAGUE, leagueId).apply()
        return load(context)
    }

    fun recordSession(
        context: Context,
        songId: String,
        diagnosis: AiCoachDiagnosis
    ): MasteryProgressSnapshot {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val todayEpochDay = System.currentTimeMillis() / 86_400_000L
        val lastDay = prefs.getLong(KEY_LAST_DAY, -1L)
        var streak = prefs.getInt(KEY_STREAK, 0)
        if (lastDay < 0L) {
            streak = 1
        } else if (todayEpochDay == lastDay + 1L) {
            streak += 1
        } else if (todayEpochDay > lastDay + 1L) {
            streak = 1
        } else if (streak == 0) {
            streak = 1
        }

        val nextXp = prefs.getInt(KEY_XP, 0) + diagnosis.xpEarned
        val prevScore = prefs.getInt(KEY_SONG_SCORE_PREFIX + songId, 0)
        val prevStars = prefs.getInt(KEY_SONG_STARS_PREFIX + songId, 0)

        prefs.edit()
            .putInt(KEY_XP, nextXp)
            .putInt(KEY_STREAK, streak)
            .putLong(KEY_LAST_DAY, todayEpochDay)
            .putInt(KEY_SONG_SCORE_PREFIX + songId, maxOf(prevScore, diagnosis.score))
            .putInt(KEY_SONG_STARS_PREFIX + songId, maxOf(prevStars, diagnosis.stars))
            .apply()

        return load(context)
    }

    fun buildArenaLeaderboard(
        leagueId: String,
        userScore: Int,
        userName: String
    ): List<ArenaEntry> {
        val league = LEAGUES.firstOrNull { it.id == leagueId } ?: LEAGUES.first()
        val bots = when (leagueId) {
            "berlin", "koln", "munich" -> listOf(
                Triple("Emre_Kreuzberg", 96, 97),
                Triple("Aylin_SazDE", 91, 93),
                Triple("Kerem_Bağlama", 84, 88)
            )
            else -> listOf(
                Triple("Aşık_Can_TR", 97, 98),
                Triple("Zeynep_Bağlama", 92, 94),
                Triple("Mehmet_Ege", 85, 89)
            )
        }
        val combined = ArrayList<ArenaEntry>()
        bots.forEach { (name, sc, km) ->
            combined.add(ArenaEntry(0, name, "${league.flag} ${league.displayName}", sc, km, false))
        }
        combined.add(
            ArenaEntry(
                0,
                userName,
                "${league.flag} ${league.displayName}",
                userScore,
                if (userScore > 0) userScore else 0,
                true
            )
        )
        return combined.sortedByDescending { it.score }.mapIndexed { idx, e ->
            e.copy(rank = idx + 1)
        }
    }
}

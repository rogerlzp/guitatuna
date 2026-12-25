package com.indiematrix.bricklock.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class NeuroMilestone(
    val stageIndex: Int,
    val targetHours: Int,
    val title: String,
    val description: String
)

data class MicroAction(
    val emoji: String,
    val title: String,
    val description: String
)

data class PresetBlackholeApp(
    val packageName: String,
    val displayName: String,
    val category: String,
    val emoji: String,
    val demoDailyMinutes: Int,
    val defaultBlocked: Boolean = true
)

data class BrickLockState(
    val hasCompletedOnboarding: Boolean = true,
    val diagnosedDailyHours: Float = 3.5f,
    val selectedPainPoints: Set<String> = setOf("深夜躺床刷短视频停不下来", "工作学习每5分钟顺手摸手机"),
    val userPledge: String = "合上铁门，把这一刻的安静留给自己。",
    val isBrickLocked: Boolean = false,
    val lockStartEpochMs: Long = 0L,
    val lockDurationMinutes: Int = 0, // 0 = 仅刷信物/核验可开
    val lockSceneLabel: String = "铸铁专注锁",
    val pauseUntilEpochMs: Long = 0L,
    val pauseUsedCount: Int = 0,
    val boundNfcUid: String = "",
    val boundNfcNickname: String = "玄关门禁卡 / 贴纸",
    val boundNfcTech: String = "",
    val blockedPackages: Set<String> = emptySet(),
    val detoxStartEpochMs: Long = System.currentTimeMillis(),
    val bestDetoxHours: Int = 0,
    val totalInterceptCount: Int = 0,
    val todayInterceptCount: Int = 0,
    val lastInterceptedApp: String = "",
    val lastInterceptedEpochMs: Long = 0L,
    val accumulatedLockedMinutes: Int = 0
)

object BrickLockRepository {
    private const val PREFS_NAME = "im9_02_bricklock_native_prefs"

    const val TRIAL_LOCK_MINUTES = 15
    const val BREATHER_MINUTES = 10

    private const val KEY_ONBOARDED = "has_completed_onboarding"
    private const val KEY_DIAG_HOURS = "diagnosed_daily_hours"
    private const val KEY_PAIN_POINTS = "selected_pain_points"
    private const val KEY_USER_PLEDGE = "user_pledge_text"
    private const val KEY_IS_LOCKED = "is_brick_locked"
    private const val KEY_LOCK_START_MS = "lock_start_epoch_ms"
    private const val KEY_LOCK_DURATION_MIN = "lock_duration_minutes"
    private const val KEY_LOCK_SCENE = "lock_scene_label"
    private const val KEY_PAUSE_UNTIL_MS = "pause_until_epoch_ms"
    private const val KEY_PAUSE_USED_COUNT = "pause_used_count"
    private const val KEY_NFC_UID = "bound_nfc_uid"
    private const val KEY_NFC_NICKNAME = "bound_nfc_nickname"
    private const val KEY_NFC_TECH = "bound_nfc_tech"
    private const val KEY_BLOCKED_PKGS = "blocked_packages"
    private const val KEY_DETOX_START_MS = "detox_start_epoch_ms"
    private const val KEY_BEST_DETOX_HOURS = "best_detox_hours"
    private const val KEY_TOTAL_INTERCEPTS = "total_intercept_count"
    private const val KEY_TODAY_INTERCEPTS = "today_intercept_count"
    private const val KEY_TODAY_DATE = "today_intercept_date"
    private const val KEY_LAST_INTERCEPT_APP = "last_intercepted_app"
    private const val KEY_LAST_INTERCEPT_MS = "last_intercepted_ms"
    private const val KEY_ACCUM_LOCKED_MIN = "accumulated_locked_minutes"

    // 严格 45 字清醒誓言（禁止粘贴，必须逐字手打方可提前开栓）
    val MANIFESTO_OATHS: List<String> = listOf(
        "此刻顺手点开屏幕，五分钟就会滑走一整小时。我选择合上这扇铁门，把今晚的安静和清醒留给自己。",
        "信息流永远刷不完，短暂麻木换不来踏实休息。我放下无意识的滑动，先把眼前这一件事安稳地做完。",
        "每一次顺手妥协都会打散心神，零碎消遣只会偷走整块时间。现在停手落锁，守住我的专注与真自由。"
    )

    val NEURO_MILESTONES: List<NeuroMilestone> = listOf(
        NeuroMilestone(
            stageIndex = 1,
            targetHours = 24,
            title = "24 小时 · 心神开始落回地面",
            description = "停掉高频刷屏满一天，喝水、散步、看窗外这些日常小事会重新变得有滋味。"
        ),
        NeuroMilestone(
            stageIndex = 2,
            targetHours = 72,
            title = "72 小时 · 睡眠节律逐步回稳",
            description = "告别深夜屏幕亮光和零碎刺激满三天，晚上更好入睡，早晨起来脑子也更清爽。"
        ),
        NeuroMilestone(
            stageIndex = 3,
            targetHours = 24 * 7,
            title = "7 天 · 能稳稳坐住半小时",
            description = "不再每几分钟就下意识伸手摸手机，看书、写字或干活都能顺畅连成整块。"
        ),
        NeuroMilestone(
            stageIndex = 4,
            targetHours = 24 * 30,
            title = "30 天 · 冲动前多出三秒空档",
            description = "遇上烦躁或无聊，手伸出去前能自然停一下，先想清楚自己是不是真的想看。"
        ),
        NeuroMilestone(
            stageIndex = 5,
            targetHours = 24 * 90,
            title = "90 天 · 放下手机成为习惯",
            description = "不用天天咬牙硬撑，睡前扣上手机、醒来先做事，慢慢变成再自然不过的日常。"
        )
    )

    val MICRO_ACTIONS: List<MicroAction> = listOf(
        MicroAction(
            emoji = "WATER",
            title = "起身喝一大口温水或凉水",
            description = "吞咽和温度变化能帮手和脑子停下抓挠感，十几秒就能把念头打断。"
        ),
        MicroAction(
            emoji = "WINDOW",
            title = "走到窗边看远处 60 秒",
            description = "把视线从一尺内的屏幕拉到几十米外，肩膀和眉心会很快松下来。"
        ),
        MicroAction(
            emoji = "WASH",
            title = "用凉水拍拍脸颊 15 秒",
            description = "给发烫的眼皮和脑门降降温，比再刷十条短视频更能真正歇一口气。"
        ),
        MicroAction(
            emoji = "SQUAT",
            title = "原地做 15 个深蹲或伸展",
            description = "让身体动起来，把原本想往屏幕上耗的躁动甩进腿脚和肩背里。"
        )
    )

    val PRESET_BLACKHOLE_CATALOG: List<PresetBlackholeApp> = listOf(
        PresetBlackholeApp("com.ss.android.ugc.aweme", "抖音", "短视频", "VIDEO", 94, true),
        PresetBlackholeApp("com.xingin.xhs", "小红书", "图文信息流", "FEED", 58, true),
        PresetBlackholeApp("com.smile.gifmaker", "快手", "短视频", "VIDEO", 47, true),
        PresetBlackholeApp("tv.danmaku.bili", "哔哩哔哩", "长视频", "VIDEO", 63, true),
        PresetBlackholeApp("com.sina.weibo", "微博", "热搜动态", "FEED", 38, true),
        PresetBlackholeApp("com.tencent.tmgp.sgame", "王者荣耀", "竞技手游", "GAME", 76, true),
        PresetBlackholeApp("com.miHoYo.Yuanshen", "原神", "长线手游", "GAME", 52, true),
        PresetBlackholeApp("com.zhiliaoapp.musically", "TikTok", "短视频", "VIDEO", 45, true),
        PresetBlackholeApp("com.google.android.youtube", "YouTube / Shorts", "推荐视频", "VIDEO", 49, true),
        PresetBlackholeApp("com.taobao.taobao", "手机淘宝", "购物逛街", "SHOP", 31, false),
        PresetBlackholeApp("com.xunmeng.pinduoduo", "拼多多", "购物逛街", "SHOP", 27, false),
        PresetBlackholeApp("com.instagram.android", "Instagram Reels", "社交视频", "FEED", 34, true)
    )

    val PAIN_POINT_OPTIONS: List<String> = listOf(
        "深夜躺床刷短视频停不下来",
        "工作学习每 5 分钟顺手摸手机",
        "早晨睁眼第一件事先刷半小时",
        "明明很累却机械划屏停不下",
        "系统限额点「忽略限制」一秒破功"
    )

    @Volatile
    private var initialized = false

    @Volatile
    private var settingsGraceUntilMs: Long = 0L

    private val _state = MutableStateFlow(BrickLockState())
    val state: StateFlow<BrickLockState> = _state.asStateFlow()

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun todayKey(): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    @Synchronized
    fun ensureInitialized(context: Context) {
        if (initialized) {
            checkAndExpireTimedLockIfNeeded(context)
            return
        }
        val sp = prefs(context)
        val now = System.currentTimeMillis()
        if (!sp.contains(KEY_DETOX_START_MS)) {
            sp.edit().putLong(KEY_DETOX_START_MS, now - 6 * 3600_000L).apply()
        }
        if (!sp.contains(KEY_BLOCKED_PKGS)) {
            val defaults = PRESET_BLACKHOLE_CATALOG
                .filter { it.defaultBlocked }
                .map { it.packageName }
                .toSet()
            sp.edit().putStringSet(KEY_BLOCKED_PKGS, defaults).apply()
        }
        initialized = true
        reloadFromPrefs(context)
        checkAndExpireTimedLockIfNeeded(context)
    }

    @Synchronized
    fun reloadFromPrefs(context: Context): BrickLockState {
        val sp = prefs(context)
        val currentToday = todayKey()
        val savedDate = sp.getString(KEY_TODAY_DATE, currentToday) ?: currentToday
        var todayCount = sp.getInt(KEY_TODAY_INTERCEPTS, 0)
        if (savedDate != currentToday) {
            todayCount = 0
            sp.edit()
                .putString(KEY_TODAY_DATE, currentToday)
                .putInt(KEY_TODAY_INTERCEPTS, 0)
                .apply()
        }

        val defaultBlocked = PRESET_BLACKHOLE_CATALOG
            .filter { it.defaultBlocked }
            .map { it.packageName }
            .toSet()

        val loaded = BrickLockState(
            // 首日免配对免诊断墙：直接打开铸铁保险柜，一键试锁 15 分钟
            hasCompletedOnboarding = sp.getBoolean(KEY_ONBOARDED, true),
            diagnosedDailyHours = sp.getFloat(KEY_DIAG_HOURS, 3.5f),
            selectedPainPoints = sp.getStringSet(KEY_PAIN_POINTS, null)?.toSet()
                ?: setOf(PAIN_POINT_OPTIONS[0], PAIN_POINT_OPTIONS[1]),
            userPledge = sp.getString(KEY_USER_PLEDGE, "合上铁门，把这一刻的安静留给自己。")
                ?.ifBlank { "合上铁门，把这一刻的安静留给自己。" }
                ?: "合上铁门，把这一刻的安静留给自己。",
            isBrickLocked = sp.getBoolean(KEY_IS_LOCKED, false),
            lockStartEpochMs = sp.getLong(KEY_LOCK_START_MS, 0L),
            lockDurationMinutes = sp.getInt(KEY_LOCK_DURATION_MIN, 0),
            lockSceneLabel = sp.getString(KEY_LOCK_SCENE, "铸铁专注锁") ?: "铸铁专注锁",
            pauseUntilEpochMs = sp.getLong(KEY_PAUSE_UNTIL_MS, 0L),
            pauseUsedCount = sp.getInt(KEY_PAUSE_USED_COUNT, 0),
            boundNfcUid = sp.getString(KEY_NFC_UID, "") ?: "",
            boundNfcNickname = sp.getString(KEY_NFC_NICKNAME, "玄关门禁卡 / 贴纸") ?: "玄关门禁卡 / 贴纸",
            boundNfcTech = sp.getString(KEY_NFC_TECH, "") ?: "",
            blockedPackages = sp.getStringSet(KEY_BLOCKED_PKGS, defaultBlocked)?.toSet() ?: defaultBlocked,
            detoxStartEpochMs = sp.getLong(KEY_DETOX_START_MS, System.currentTimeMillis()),
            bestDetoxHours = sp.getInt(KEY_BEST_DETOX_HOURS, 6),
            totalInterceptCount = sp.getInt(KEY_TOTAL_INTERCEPTS, 0),
            todayInterceptCount = todayCount,
            lastInterceptedApp = sp.getString(KEY_LAST_INTERCEPT_APP, "") ?: "",
            lastInterceptedEpochMs = sp.getLong(KEY_LAST_INTERCEPT_MS, 0L),
            accumulatedLockedMinutes = sp.getInt(KEY_ACCUM_LOCKED_MIN, 0)
        )
        _state.value = loaded
        return loaded
    }

    fun checkAndExpireTimedLockIfNeeded(context: Context): Boolean {
        val sp = prefs(context)
        val locked = sp.getBoolean(KEY_IS_LOCKED, false)
        if (!locked) return false
        val now = System.currentTimeMillis()
        val pauseUntil = sp.getLong(KEY_PAUSE_UNTIL_MS, 0L)
        if (pauseUntil in 1..now) {
            sp.edit().putLong(KEY_PAUSE_UNTIL_MS, 0L).apply()
            reloadFromPrefs(context)
        } else if (pauseUntil > now) {
            return true
        }
        val durationMin = sp.getInt(KEY_LOCK_DURATION_MIN, 0)
        if (durationMin <= 0) return true
        val startMs = sp.getLong(KEY_LOCK_START_MS, 0L)
        val elapsedMin = ((now - startMs) / 60_000L).toInt().coerceAtLeast(0)
        if (elapsedMin >= durationMin) {
            unlockBrick(context)
            return false
        }
        return true
    }

    fun isLockedNow(context: Context): Boolean {
        ensureInitialized(context)
        return checkAndExpireTimedLockIfNeeded(context)
    }

    fun computeRemainingBreatherSeconds(
        pauseUntilMs: Long,
        nowMs: Long = System.currentTimeMillis()
    ): Long {
        if (pauseUntilMs <= nowMs) return 0L
        return ((pauseUntilMs - nowMs) + 999L) / 1000L
    }

    fun isPausedNow(context: Context, nowMs: Long = System.currentTimeMillis()): Boolean {
        val sp = prefs(context)
        if (!sp.getBoolean(KEY_IS_LOCKED, false)) return false
        val pauseUntil = sp.getLong(KEY_PAUSE_UNTIL_MS, 0L)
        if (pauseUntil <= 0L) return false
        if (pauseUntil <= nowMs) {
            // 10 分钟歇口气到点，自动续锁
            sp.edit().putLong(KEY_PAUSE_UNTIL_MS, 0L).apply()
            reloadFromPrefs(context)
            return false
        }
        return true
    }

    fun startTenMinuteBreather(
        context: Context,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        if (!isLockedNow(context)) return false
        val sp = prefs(context)
        val used = sp.getInt(KEY_PAUSE_USED_COUNT, 0)
        if (used >= 1) return false
        val pauseMs = BREATHER_MINUTES * 60_000L
        val currentDuration = sp.getInt(KEY_LOCK_DURATION_MIN, 0)
        val editor = sp.edit()
            .putLong(KEY_PAUSE_UNTIL_MS, nowMs + pauseMs)
            .putInt(KEY_PAUSE_USED_COUNT, used + 1)
        if (currentDuration > 0) {
            // 定时锁顺延 10 分钟，保证到点自动续锁仍有完整剩余时间
            editor.putInt(KEY_LOCK_DURATION_MIN, currentDuration + BREATHER_MINUTES)
        }
        editor.apply()
        reloadFromPrefs(context)
        return true
    }

    fun resumeFromBreatherNow(context: Context, nowMs: Long = System.currentTimeMillis()) {
        val sp = prefs(context)
        val pauseUntil = sp.getLong(KEY_PAUSE_UNTIL_MS, 0L)
        val currentDuration = sp.getInt(KEY_LOCK_DURATION_MIN, 0)
        val lockStart = sp.getLong(KEY_LOCK_START_MS, 0L)
        val editor = sp.edit().putLong(KEY_PAUSE_UNTIL_MS, 0L)
        if (pauseUntil > nowMs && currentDuration > 0) {
            val maxPauseMs = BREATHER_MINUTES * 60_000L
            val remainingPauseMs = (pauseUntil - nowMs).coerceIn(0L, maxPauseMs)
            val actualPausedMs = (maxPauseMs - remainingPauseMs).coerceAtLeast(0L)
            editor.putInt(KEY_LOCK_DURATION_MIN, (currentDuration - BREATHER_MINUTES).coerceAtLeast(1))
            if (lockStart > 0L) {
                editor.putLong(KEY_LOCK_START_MS, lockStart + actualPausedMs)
            }
        }
        editor.apply()
        reloadFromPrefs(context)
    }

    fun updateUserPledge(context: Context, pledge: String) {
        val trimmed = pledge.trim().take(48)
        if (trimmed.isEmpty()) return
        prefs(context).edit().putString(KEY_USER_PLEDGE, trimmed).apply()
        reloadFromPrefs(context)
    }

    fun grantSettingsGraceWindow(
        durationMs: Long = 90_000L,
        nowMs: Long = System.currentTimeMillis()
    ) {
        settingsGraceUntilMs = nowMs + durationMs.coerceAtLeast(1_000L)
    }

    fun isInSettingsGraceWindow(nowMs: Long = System.currentTimeMillis()): Boolean {
        return nowMs < settingsGraceUntilMs
    }

    fun completeOnboarding(context: Context, dailyHours: Float, painPoints: Set<String>) {
        prefs(context).edit()
            .putBoolean(KEY_ONBOARDED, true)
            .putFloat(KEY_DIAG_HOURS, dailyHours)
            .putStringSet(KEY_PAIN_POINTS, painPoints)
            .apply()
        reloadFromPrefs(context)
    }

    fun reopenOnboarding(context: Context) {
        prefs(context).edit()
            .putBoolean(KEY_ONBOARDED, false)
            .apply()
        reloadFromPrefs(context)
    }

    fun bindNfcToken(context: Context, uidHex: String, techSummary: String, nickname: String) {
        prefs(context).edit()
            .putString(KEY_NFC_UID, uidHex.uppercase(Locale.US))
            .putString(KEY_NFC_TECH, techSummary)
            .putString(KEY_NFC_NICKNAME, nickname.ifBlank { "玄关门禁卡 / 贴纸" })
            .apply()
        reloadFromPrefs(context)
    }

    fun unbindNfcToken(context: Context) {
        prefs(context).edit()
            .putString(KEY_NFC_UID, "")
            .putString(KEY_NFC_TECH, "")
            .apply()
        reloadFromPrefs(context)
    }

    fun toggleBlockedPackage(context: Context, packageName: String) {
        ensureInitialized(context)
        val current = _state.value.blockedPackages.toMutableSet()
        if (current.contains(packageName)) {
            current.remove(packageName)
        } else {
            current.add(packageName)
        }
        prefs(context).edit().putStringSet(KEY_BLOCKED_PKGS, current).apply()
        reloadFromPrefs(context)
    }

    fun setBlockedPackages(context: Context, packages: Set<String>) {
        prefs(context).edit().putStringSet(KEY_BLOCKED_PKGS, packages).apply()
        reloadFromPrefs(context)
    }

    fun engageTrialLock15m(context: Context) {
        engageBrickLock(context, TRIAL_LOCK_MINUTES, "试锁 15 分钟")
    }

    fun engageBrickLock(context: Context, durationMinutes: Int, sceneLabel: String) {
        val now = System.currentTimeMillis()
        settingsGraceUntilMs = 0L
        prefs(context).edit()
            .putBoolean(KEY_IS_LOCKED, true)
            .putLong(KEY_LOCK_START_MS, now)
            .putInt(KEY_LOCK_DURATION_MIN, durationMinutes)
            .putString(KEY_LOCK_SCENE, sceneLabel)
            .putLong(KEY_PAUSE_UNTIL_MS, 0L)
            .putInt(KEY_PAUSE_USED_COUNT, 0)
            .apply()
        reloadFromPrefs(context)
    }

    fun unlockBrick(context: Context) {
        val sp = prefs(context)
        val wasLocked = sp.getBoolean(KEY_IS_LOCKED, false)
        val startMs = sp.getLong(KEY_LOCK_START_MS, 0L)
        val prevAccum = sp.getInt(KEY_ACCUM_LOCKED_MIN, 0)
        val addedMin = if (wasLocked && startMs > 0L) {
            ((System.currentTimeMillis() - startMs) / 60_000L).toInt().coerceAtLeast(1)
        } else 0

        val detoxHours = ((System.currentTimeMillis() - sp.getLong(KEY_DETOX_START_MS, System.currentTimeMillis())) / 3600_000L).toInt()
        val bestHours = maxOf(sp.getInt(KEY_BEST_DETOX_HOURS, 0), detoxHours)
        settingsGraceUntilMs = 0L

        sp.edit()
            .putBoolean(KEY_IS_LOCKED, false)
            .putLong(KEY_LOCK_START_MS, 0L)
            .putLong(KEY_PAUSE_UNTIL_MS, 0L)
            .putInt(KEY_PAUSE_USED_COUNT, 0)
            .putInt(KEY_ACCUM_LOCKED_MIN, prevAccum + addedMin)
            .putInt(KEY_BEST_DETOX_HOURS, bestHours)
            .apply()
        reloadFromPrefs(context)
    }

    fun recordInterception(context: Context, appLabelOrPkg: String): BrickLockState {
        ensureInitialized(context)
        val sp = prefs(context)
        val now = System.currentTimeMillis()
        val today = todayKey()
        val savedDate = sp.getString(KEY_TODAY_DATE, today)
        val prevToday = if (savedDate == today) sp.getInt(KEY_TODAY_INTERCEPTS, 0) else 0
        val prevTotal = sp.getInt(KEY_TOTAL_INTERCEPTS, 0)

        sp.edit()
            .putString(KEY_TODAY_DATE, today)
            .putInt(KEY_TODAY_INTERCEPTS, prevToday + 1)
            .putInt(KEY_TOTAL_INTERCEPTS, prevTotal + 1)
            .putString(KEY_LAST_INTERCEPT_APP, appLabelOrPkg)
            .putLong(KEY_LAST_INTERCEPT_MS, now)
            .apply()
        return reloadFromPrefs(context)
    }

    fun resetDetoxStreakOnRelapse(context: Context) {
        val sp = prefs(context)
        val now = System.currentTimeMillis()
        val currentHours = ((now - sp.getLong(KEY_DETOX_START_MS, now)) / 3600_000L).toInt()
        val best = maxOf(sp.getInt(KEY_BEST_DETOX_HOURS, 0), currentHours)
        sp.edit()
            .putLong(KEY_DETOX_START_MS, now)
            .putInt(KEY_BEST_DETOX_HOURS, best)
            .apply()
        reloadFromPrefs(context)
    }

    fun computeNeuroProgress(detoxStartMs: Long, nowMs: Long = System.currentTimeMillis()): Triple<Int, Int, NeuroMilestone> {
        val elapsedHours = ((nowMs - detoxStartMs).coerceAtLeast(0L)) / 3600_000.0
        val currentMilestone = NEURO_MILESTONES.firstOrNull { elapsedHours < it.targetHours }
            ?: NEURO_MILESTONES.last()
        val prevHours = NEURO_MILESTONES
            .getOrNull(currentMilestone.stageIndex - 2)
            ?.targetHours?.toDouble() ?: 0.0
        val span = (currentMilestone.targetHours - prevHours).coerceAtLeast(1.0)
        val stagePct = (((elapsedHours - prevHours) / span) * 100.0).toInt().coerceIn(2, 100)
        return Triple(currentMilestone.stageIndex, stagePct, currentMilestone)
    }
}

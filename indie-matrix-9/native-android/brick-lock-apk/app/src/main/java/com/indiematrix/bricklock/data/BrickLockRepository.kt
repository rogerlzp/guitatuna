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
    val hasCompletedOnboarding: Boolean = false,
    val diagnosedDailyHours: Float = 3.5f,
    val selectedPainPoints: Set<String> = setOf("深夜刷短视频停不下来", "工作学习每5分钟手痒摸手机"),
    val isBrickLocked: Boolean = false,
    val lockStartEpochMs: Long = 0L,
    val lockDurationMinutes: Int = 0, // 0 = 无限期物理死锁(仅刷信物/兜底可解)
    val lockSceneLabel: String = "玄关物理断网死锁",
    val boundNfcUid: String = "",
    val boundNfcNickname: String = "玄关门禁/公交信物",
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

    private const val KEY_ONBOARDED = "has_completed_onboarding"
    private const val KEY_DIAG_HOURS = "diagnosed_daily_hours"
    private const val KEY_PAIN_POINTS = "selected_pain_points"
    private const val KEY_IS_LOCKED = "is_brick_locked"
    private const val KEY_LOCK_START_MS = "lock_start_epoch_ms"
    private const val KEY_LOCK_DURATION_MIN = "lock_duration_minutes"
    private const val KEY_LOCK_SCENE = "lock_scene_label"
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

    // 严格 45 字清醒誓言（禁止粘贴，必须逐字手打方可紧急破壁）
    val MANIFESTO_OATHS: List<String> = listOf(
        "我正被廉价多巴胺劫持，此刻刷手机只会带来空虚与懊悔。我选择夺回大脑控制权，回归真实的世界。",
        "算法永远喂不饱焦虑的大脑，短暂麻木换不来内心的平静。我放下无意义的滑动，专注当下每一分钟。",
        "每一次向冲动妥协都在削弱意志，短暂快感只会偷走宝贵时间。立刻切断诱惑，守护我的清醒与自由。"
    )

    val NEURO_MILESTONES: List<NeuroMilestone> = listOf(
        NeuroMilestone(
            stageIndex = 1,
            targetHours = 24,
            title = "24小时 · 纹状体 D2 多巴胺受体回升",
            description = "停止高频短视频轰炸满1天，受体脱敏开始逆转，喝水、吹风、散步的真实愉悦感重新浮现。"
        ),
        NeuroMilestone(
            stageIndex = 2,
            targetHours = 72,
            title = "72小时 · 松果体褪黑素节律修复",
            description = "切断深夜蓝光与情绪流刺激满3天，夜间皮质醇回落，入睡潜伏期显著缩短，深度睡眠增加。"
        ),
        NeuroMilestone(
            stageIndex = 3,
            targetHours = 24 * 7,
            title = "7天 · 默认模式网络(DMN)抗分心重塑",
            description = "大脑背景躁动显著降低，连续深度阅读或编程 30 分钟不再每 3 分钟下意识摸向手机。"
        ),
        NeuroMilestone(
            stageIndex = 4,
            targetHours = 24 * 30,
            title = "30天 · 前额叶皮层冲动抑制通路强化",
            description = "前额叶对杏仁核即时渴求信号的制动回路加固，面对诱惑自然形成“3秒清醒缓冲带”。"
        ),
        NeuroMilestone(
            stageIndex = 5,
            targetHours = 24 * 90,
            title = "90天 · 深度专注神经髓鞘回路定型",
            description = "旧成瘾突触完成修剪弱化，健康掌控型心流节律完成髓鞘化巩固，自律内化为本能。"
        )
    )

    val MICRO_ACTIONS: List<MicroAction> = listOf(
        MicroAction(
            emoji = "🧊",
            title = "起身大口喝下 200ml 温水或冰水",
            description = "吞咽动作与温度刺激直接激活迷走神经，15 秒内打断前额叶的焦虑抓挠感。"
        ),
        MicroAction(
            emoji = "🪟",
            title = "走到窗边凝视最远处建筑或绿植 60 秒",
            description = "从手机窄视野切换为全景视野（Panoramic Vision），快速解除交感神经紧绷警报。"
        ),
        MicroAction(
            emoji = "🚿",
            title = "去洗手间用冷水轻拍脸颊 15 秒",
            description = "触发哺乳动物潜水反射，瞬间平缓心率 10%~20%，给过热的多巴胺渴求物理降温。"
        ),
        MicroAction(
            emoji = "💪",
            title = "原地完成 15 个标准深蹲或俯卧撑",
            description = "将注意力强行引导至大肌群，释放天然内啡肽与脑源性神经营养因子（BDNF）。"
        )
    )

    val PRESET_BLACKHOLE_CATALOG: List<PresetBlackholeApp> = listOf(
        PresetBlackholeApp("com.ss.android.ugc.aweme", "抖音", "短视频无限流", "🎵", 94, true),
        PresetBlackholeApp("com.xingin.xhs", "小红书", "种草焦虑信息流", "📕", 58, true),
        PresetBlackholeApp("com.smile.gifmaker", "快手", "算法连播短视频", "🎬", 47, true),
        PresetBlackholeApp("tv.danmaku.bili", "哔哩哔哩", "深夜长视频养肥区", "📺", 63, true),
        PresetBlackholeApp("com.sina.weibo", "微博", "热搜情绪吃瓜黑洞", "👁️", 38, true),
        PresetBlackholeApp("com.tencent.tmgp.sgame", "王者荣耀", "高频竞技多巴胺", "🎮", 76, true),
        PresetBlackholeApp("com.miHoYo.Yuanshen", "原神", "沉浸抽卡日常任务", "⚔️", 52, true),
        PresetBlackholeApp("com.zhiliaoapp.musically", "TikTok", "海外短视频瀑布流", "🌐", 45, true),
        PresetBlackholeApp("com.google.android.youtube", "YouTube / Shorts", "推荐算法视频流", "▶️", 49, true),
        PresetBlackholeApp("com.taobao.taobao", "手机淘宝", "夜间冲动消费流", "🛒", 31, false),
        PresetBlackholeApp("com.xunmeng.pinduoduo", "拼多多", "弹窗助力消费黑洞", "🛍️", 27, false),
        PresetBlackholeApp("com.instagram.android", "Instagram Reels", "社交图片短视频", "📸", 34, true)
    )

    val PAIN_POINT_OPTIONS: List<String> = listOf(
        "深夜躺床刷短视频停不下来（报复性熬夜）",
        "工作学习每5分钟下意识解锁摸手机",
        "早晨睁眼第一件事先刷半小时信息流",
        "明明很累却机械滑动屏幕越刷越空虚",
        "普通屏幕时间限额点“忽略限制”一秒破功"
    )

    @Volatile
    private var initialized = false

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
            // 默认初始化为已开启 6 小时清醒戒断起点，方便用户即刻观察连胜秒表跳动，也可随时重置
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
            hasCompletedOnboarding = sp.getBoolean(KEY_ONBOARDED, false),
            diagnosedDailyHours = sp.getFloat(KEY_DIAG_HOURS, 3.5f),
            selectedPainPoints = sp.getStringSet(KEY_PAIN_POINTS, null)?.toSet()
                ?: setOf(PAIN_POINT_OPTIONS[0], PAIN_POINT_OPTIONS[1]),
            isBrickLocked = sp.getBoolean(KEY_IS_LOCKED, false),
            lockStartEpochMs = sp.getLong(KEY_LOCK_START_MS, 0L),
            lockDurationMinutes = sp.getInt(KEY_LOCK_DURATION_MIN, 0),
            lockSceneLabel = sp.getString(KEY_LOCK_SCENE, "玄关物理断网死锁") ?: "玄关物理断网死锁",
            boundNfcUid = sp.getString(KEY_NFC_UID, "") ?: "",
            boundNfcNickname = sp.getString(KEY_NFC_NICKNAME, "玄关门禁/公交信物") ?: "玄关门禁/公交信物",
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
        val durationMin = sp.getInt(KEY_LOCK_DURATION_MIN, 0)
        if (durationMin <= 0) return true
        val startMs = sp.getLong(KEY_LOCK_START_MS, 0L)
        val elapsedMin = ((System.currentTimeMillis() - startMs) / 60_000L).toInt().coerceAtLeast(0)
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
            .putString(KEY_NFC_NICKNAME, nickname.ifBlank { "玄关断网砖信物" })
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

    fun engageBrickLock(context: Context, durationMinutes: Int, sceneLabel: String) {
        val now = System.currentTimeMillis()
        prefs(context).edit()
            .putBoolean(KEY_IS_LOCKED, true)
            .putLong(KEY_LOCK_START_MS, now)
            .putInt(KEY_LOCK_DURATION_MIN, durationMinutes)
            .putString(KEY_LOCK_SCENE, sceneLabel)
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

        sp.edit()
            .putBoolean(KEY_IS_LOCKED, false)
            .putLong(KEY_LOCK_START_MS, 0L)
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

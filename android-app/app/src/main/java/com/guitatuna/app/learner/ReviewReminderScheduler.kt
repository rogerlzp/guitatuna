package com.guitatuna.app.learner

import android.content.Context
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequest
import androidx.work.WorkManager
import com.guitatuna.app.R
import java.util.Calendar
import java.util.TimeZone
import java.util.concurrent.TimeUnit

data class ReminderPayload(
    val title: String,
    val body: String,
    val targetSongId: String?,
    val targetSectionId: String?,
    val targetSpeed: Double?,
    val dueSkillCount: Int
)

/**
 * 方向 B3 · WorkManager 间隔复习提醒调度器：
 * - 严格遵守夜间免打扰静默窗（22:00–08:00），不会在夜间推送打扰用户；
 * - 优先依据学习者到期技能与 ResumePointer 断点生成带深链直达的通知内容；
 * - 注册唯一 OneTimeWorkRequest（精确贴合偏好小时）与 24h 兜底 PeriodicWorkRequest。
 */
object ReviewReminderScheduler {

    const val UNIQUE_NEXT_WORK = "daishu_spaced_review_next"
    const val UNIQUE_DAILY_WORK = "daishu_spaced_review_daily"
    const val EXTRA_DEEP_LINK_SONG_ID = "extra_deep_link_song_id"
    const val EXTRA_DEEP_LINK_SECTION_ID = "extra_deep_link_section_id"
    const val EXTRA_DEEP_LINK_SPEED = "extra_deep_link_speed"
    const val EXTRA_DEEP_LINK_FROM_REMINDER = "extra_deep_link_from_reminder"

    private const val MIN_DELAY_MS = 60_000L
    private const val PREF_REMINDER_META = "daishu_reminder_meta"
    private const val KEY_LAST_FIRED_LOCAL_DATE = "last_fired_local_date"

    @JvmOverloads
    fun computeNextTriggerDelayMs(
        nowMs: Long,
        reminderHour: Int,
        dueSkills: List<SkillState>,
        tz: TimeZone = TimeZone.getDefault(),
        allowQuickDueNudge: Boolean = true
    ): Long {
        val safeHour = reminderHour.coerceIn(8, 21)
        val cal = Calendar.getInstance(tz).apply { timeInMillis = nowMs }
        val curHour = cal.get(Calendar.HOUR_OF_DAY)

        // 若当前有到期复习技能且处于日间可打扰时段（08:00–21:29）且今日尚未触发过，先检查是否可 30 分钟后触发
        if (allowQuickDueNudge && dueSkills.isNotEmpty() && curHour in 8..21) {
            val quickCal = Calendar.getInstance(tz).apply {
                timeInMillis = nowMs + 30L * 60_000L
            }
            if (quickCal.get(Calendar.HOUR_OF_DAY) in 8..21) {
                return (quickCal.timeInMillis - nowMs).coerceAtLeast(MIN_DELAY_MS)
            }
        }

        // 若处于免打扰窗口 (22:00..07:59) 且有到期技能（且允许即时提醒），顺延至次日/当日上午 08:30
        if (allowQuickDueNudge && dueSkills.isNotEmpty() && (curHour >= 22 || curHour < 8)) {
            val morningCal = Calendar.getInstance(tz).apply {
                timeInMillis = nowMs
                if (curHour >= 22) add(Calendar.DAY_OF_YEAR, 1)
                set(Calendar.HOUR_OF_DAY, 8)
                set(Calendar.MINUTE, 30)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            return (morningCal.timeInMillis - nowMs).coerceAtLeast(MIN_DELAY_MS)
        }

        // 否则按偏好小时 safeHour（保证 8..21）调度
        val targetCal = Calendar.getInstance(tz).apply {
            timeInMillis = nowMs
            set(Calendar.HOUR_OF_DAY, safeHour)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= nowMs + MIN_DELAY_MS) {
                add(Calendar.DAY_OF_YEAR, 1)
            }
        }
        return (targetCal.timeInMillis - nowMs).coerceAtLeast(MIN_DELAY_MS)
    }

    fun computeScheduleDelayForPolicy(
        nowMs: Long,
        reminderHour: Int,
        dueSkills: List<SkillState>,
        alreadyFiredToday: Boolean,
        afterNotificationFired: Boolean,
        tz: TimeZone = TimeZone.getDefault()
    ): Long {
        val suppressQuick = alreadyFiredToday || afterNotificationFired
        var delayMs = computeNextTriggerDelayMs(
            nowMs = nowMs,
            reminderHour = reminderHour,
            dueSkills = dueSkills,
            tz = tz,
            allowQuickDueNudge = !suppressQuick
        )
        // Ensure a notification fired today never re-fires less than 4 hours later on the same day
        if (afterNotificationFired && delayMs < TimeUnit.HOURS.toMillis(4)) {
            val safeHour = reminderHour.coerceIn(8, 21)
            val nextDayCal = Calendar.getInstance(tz).apply {
                timeInMillis = nowMs
                add(Calendar.DAY_OF_YEAR, 1)
                set(Calendar.HOUR_OF_DAY, safeHour)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            delayMs = (nextDayCal.timeInMillis - nowMs).coerceAtLeast(MIN_DELAY_MS)
        }
        return delayMs
    }

    fun markReminderFiredToday(
        context: Context,
        nowMs: Long = System.currentTimeMillis(),
        tz: TimeZone = TimeZone.getDefault()
    ) {
        runCatching {
            val today = LearnerEngine.formatLocalDate(nowMs, tz)
            context.applicationContext
                .getSharedPreferences(PREF_REMINDER_META, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_LAST_FIRED_LOCAL_DATE, today)
                .apply()
        }
    }

    fun hasReminderFiredToday(
        context: Context,
        nowMs: Long = System.currentTimeMillis(),
        tz: TimeZone = TimeZone.getDefault()
    ): Boolean {
        return runCatching {
            val today = LearnerEngine.formatLocalDate(nowMs, tz)
            val last = context.applicationContext
                .getSharedPreferences(PREF_REMINDER_META, Context.MODE_PRIVATE)
                .getString(KEY_LAST_FIRED_LOCAL_DATE, null)
            last == today
        }.getOrDefault(false)
    }

    fun buildReminderPayload(
        context: Context,
        state: LearnerState,
        nowMs: Long = System.currentTimeMillis()
    ): ReminderPayload {
        val due = state.dueReviewSkills(nowMs)
        val rp = state.resumePointer
        val title = when {
            due.isNotEmpty() -> {
                val firstName = LearnerEngine.displaySkillName(due.first().skillId)
                if (due.size == 1) {
                    context.getString(R.string.reminder_notif_due_single, firstName)
                } else {
                    context.getString(R.string.reminder_notif_due_multi, firstName, due.size)
                }
            }
            rp != null -> context.getString(R.string.reminder_notif_resume_title, rp.songTitle)
            else -> context.getString(R.string.reminder_notif_daily_title)
        }

        val speedPct = rp?.nextSuggestedBpmRatio?.let { (it * 100).toInt() } ?: 100
        val body = when {
            rp != null && due.isNotEmpty() ->
                context.getString(R.string.reminder_notif_body_due_resume, rp.songTitle, rp.sectionLabel, speedPct)
            rp != null ->
                context.getString(R.string.reminder_notif_body_resume, rp.songTitle, rp.sectionLabel, speedPct)
            due.isNotEmpty() ->
                context.getString(R.string.reminder_notif_body_due)
            else ->
                context.getString(R.string.reminder_notif_body_daily)
        }

        return ReminderPayload(
            title = title,
            body = body,
            targetSongId = rp?.songId ?: state.profile.targetSongId,
            targetSectionId = rp?.sectionId,
            targetSpeed = rp?.nextSuggestedBpmRatio,
            dueSkillCount = due.size
        )
    }

    fun buildReminderPayload(state: LearnerState, nowMs: Long = System.currentTimeMillis()): ReminderPayload {
        val due = state.dueReviewSkills(nowMs)
        val rp = state.resumePointer
        val title = when {
            due.isNotEmpty() -> {
                val firstName = LearnerEngine.displaySkillName(due.first().skillId)
                if (due.size == 1) "今日到期复习：$firstName" else "今日到期复习：$firstName 等 ${due.size} 项"
            }
            rp != null -> "继续你的吉他进度：《${rp.songTitle}》"
            else -> "每天 10 分钟 · 吉他手感不掉线"
        }

        val speedPct = rp?.nextSuggestedBpmRatio?.let { (it * 100).toInt() }
        val body = when {
            rp != null && due.isNotEmpty() ->
                "记忆曲线提醒复习 · 点击直达《${rp.songTitle} · ${rp.sectionLabel}》(${speedPct}% 速度) 断点练琴"
            rp != null ->
                "点击直达断点《${rp.songTitle} · ${rp.sectionLabel}》，建议速度 ${speedPct}%，顺带巩固今日和弦手感"
            due.isNotEmpty() ->
                "1/3/7/14 天记忆曲线到期，花 5 分钟弹一遍即可推进至熟练期！"
            else ->
                "打开袋鼠调音开启伴奏或等你模式，保持每日连续练琴打卡"
        }

        return ReminderPayload(
            title = title,
            body = body,
            targetSongId = rp?.songId ?: state.profile.targetSongId,
            targetSectionId = rp?.sectionId,
            targetSpeed = rp?.nextSuggestedBpmRatio,
            dueSkillCount = due.size
        )
    }

    @JvmOverloads
    fun syncSchedule(
        context: Context,
        state: LearnerState,
        nowMs: Long = System.currentTimeMillis(),
        afterNotificationFired: Boolean = false
    ) {
        val wm = try {
            WorkManager.getInstance(context.applicationContext)
        } catch (_: Throwable) {
            return
        }

        // Single-source-of-truth scheduling: cancel any legacy PeriodicWorkRequest
        wm.cancelUniqueWork(UNIQUE_DAILY_WORK)

        if (!state.profile.reminderEnabled) {
            wm.cancelUniqueWork(UNIQUE_NEXT_WORK)
            return
        }

        val tz = TimeZone.getDefault()
        val alreadyFiredToday = hasReminderFiredToday(context, nowMs, tz)
        val delayMs = computeScheduleDelayForPolicy(
            nowMs = nowMs,
            reminderHour = state.profile.reminderHour,
            dueSkills = state.dueReviewSkills(nowMs),
            alreadyFiredToday = alreadyFiredToday,
            afterNotificationFired = afterNotificationFired,
            tz = tz
        )

        val nextReq = OneTimeWorkRequest.Builder(ReviewReminderWorker::class.java)
            .setInitialDelay(delayMs, TimeUnit.MILLISECONDS)
            .build()
        wm.enqueueUniqueWork(UNIQUE_NEXT_WORK, ExistingWorkPolicy.REPLACE, nextReq)
    }
}

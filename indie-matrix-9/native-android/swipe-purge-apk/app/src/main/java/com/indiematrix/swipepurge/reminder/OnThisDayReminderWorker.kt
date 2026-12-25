package com.indiematrix.swipepurge.reminder

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.indiematrix.swipepurge.MainActivity
import com.indiematrix.swipepurge.data.MediaIndexRepository
import com.indiematrix.swipepurge.engine.MediaStoreScanner
import com.indiematrix.swipepurge.model.StorageFormatter
import java.util.Calendar
import java.util.concurrent.TimeUnit

class OnThisDayReminderWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val isTest = inputData.getBoolean(KEY_IS_TEST, false)

        if (!hasNotificationPermission(applicationContext)) {
            return Result.success()
        }

        val hasGalleryPerm = hasGalleryPermission(applicationContext)
        val repo = MediaIndexRepository(applicationContext)
        val onThisDay = if (hasGalleryPerm) {
            runCatching {
                val raw = MediaStoreScanner.scanOnThisDayGallery(applicationContext)
                val merged = repo.mergeWithCache(raw, isSandbox = false)
                MediaStoreScanner.filterOnThisDay(merged)
            }.getOrDefault(emptyList())
        } else {
            emptyList()
        }

        val nowMs = System.currentTimeMillis()
        val expiringTrashCount = runCatching {
            repo.countSystemTrashExpiring(
                nowMs - 30L * 86_400_000L,
                nowMs - 27L * 86_400_000L
            )
        }.getOrDefault(0)
        val dupCopies = runCatching { repo.countPendingDuplicateCopies() }.getOrDefault(0)
        val dupBytes = runCatching { repo.sumPendingDuplicateBytes() }.getOrDefault(0L)
        val reminderPrefs = applicationContext.getSharedPreferences(
            REMINDER_PREFS_NAME,
            Context.MODE_PRIVATE
        )
        val lastDupNudgeMs = reminderPrefs.getLong(KEY_LAST_DUP_NUDGE_MS, 0L)

        val planned = ReminderContentPlanner.plan(
            onThisDayCount = onThisDay.size,
            onThisDayBytes = onThisDay.sumOf { it.sizeBytes },
            expiringTrashCount = expiringTrashCount,
            dupCopies = dupCopies,
            dupBytes = dupBytes,
            lastDupNudgeMs = lastDupNudgeMs,
            nowMs = nowMs
        )
        val plan = when {
            planned != null -> planned
            isTest -> ReminderPlan(
                title = "✨ 每日 2 分钟相册时光机（测试通知）",
                body = "本地 WorkManager 定时提醒已打通！有往年同日照片时将自动在此温柔唤醒你。",
                target = TARGET_ON_THIS_DAY
            )
            else -> return Result.success()
        }

        ensureChannel(applicationContext)

        val launchIntent = Intent(applicationContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_TARGET, plan.target)
            putExtra(EXTRA_OPEN_ON_THIS_DAY, plan.target == TARGET_ON_THIS_DAY)
        }
        val pendingFlags = PendingIntent.FLAG_UPDATE_CURRENT or
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0
        val pendingIntent = PendingIntent.getActivity(
            applicationContext,
            NOTIFICATION_ID,
            launchIntent,
            pendingFlags
        )

        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_gallery)
            .setContentTitle(plan.title)
            .setContentText(plan.body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(plan.body))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        runCatching {
            NotificationManagerCompat.from(applicationContext).notify(NOTIFICATION_ID, notification)
        }
        if (!isTest && plan.target == TARGET_EXACT_DUP) {
            reminderPrefs.edit().putLong(KEY_LAST_DUP_NUDGE_MS, nowMs).apply()
        }
        return Result.success()
    }

    private fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "历史上的今天回忆提醒",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "每天定时本地扫描往年今日照片，纯离线不联网。"
            }
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(channel)
        }
    }

    private fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    private fun hasGalleryPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.READ_MEDIA_IMAGES
            ) == PackageManager.PERMISSION_GRANTED ||
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
                ) == PackageManager.PERMISSION_GRANTED
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.READ_MEDIA_IMAGES
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.READ_EXTERNAL_STORAGE
            ) == PackageManager.PERMISSION_GRANTED
        }
    }

    companion object {
        const val CHANNEL_ID = "swipepurge_on_this_day"
        const val UNIQUE_WORK_NAME = "swipepurge_daily_on_this_day"
        const val EXTRA_OPEN_ON_THIS_DAY = "extra_open_on_this_day"
        const val EXTRA_OPEN_TARGET = "extra_open_target"
        const val TARGET_ON_THIS_DAY = "on_this_day"
        const val TARGET_EXACT_DUP = "exact_dup"
        const val TARGET_TRASH = "trash"
        const val KEY_IS_TEST = "is_test_trigger"
        const val NOTIFICATION_ID = 2201
        private const val REMINDER_PREFS_NAME = "swipepurge_reminder_prefs"
        private const val KEY_LAST_DUP_NUDGE_MS = "last_dup_nudge_ms"
    }
}

data class ReminderPlan(
    val title: String,
    val body: String,
    val target: String
)

object ReminderContentPlanner {
    private const val SEVEN_DAYS_MS = 7L * 86_400_000L
    const val MIN_DUP_COPIES_TO_NUDGE = 5

    fun plan(
        onThisDayCount: Int,
        onThisDayBytes: Long,
        expiringTrashCount: Int,
        dupCopies: Int,
        dupBytes: Long,
        lastDupNudgeMs: Long,
        nowMs: Long
    ): ReminderPlan? {
        return when {
            onThisDayCount > 0 -> ReminderPlan(
                title = "✨ 历史上的今天 · $onThisDayCount 份往年回忆等你翻阅",
                body = "顺手留住高光时刻、删掉废片，约占 ${StorageFormatter.formatSize(onThisDayBytes)}。点击直达「历史上的今天」。",
                target = OnThisDayReminderWorker.TARGET_ON_THIS_DAY
            )
            expiringTrashCount >= 1 -> ReminderPlan(
                title = "🗑️ 系统 30 天回收站有 $expiringTrashCount 项即将到期",
                body = "确认不需要后可彻底腾出空间，或趁到期前一键恢复。",
                target = OnThisDayReminderWorker.TARGET_TRASH
            )
            dupCopies >= MIN_DUP_COPIES_TO_NUDGE &&
                (lastDupNudgeMs <= 0L || nowMs - lastDupNudgeMs >= SEVEN_DAYS_MS) -> ReminderPlan(
                title = "📋 相册新增 $dupCopies 份 100% 重复副本",
                body = "约占 ${StorageFormatter.formatSize(dupBytes)}，点开一键无痛清副本（原件自动保留）。",
                target = OnThisDayReminderWorker.TARGET_EXACT_DUP
            )
            else -> null
        }
    }
}

object ReminderScheduler {

    /**
     * 纯 Kotlin 时间延迟计算（可直接跑 JVM 单元测试）：
     * 若今日目标时刻尚未到达，返回距今日目标时刻的毫秒数；否则顺延至明日同一时刻。
     */
    fun computeInitialDelayMs(
        targetHour: Int,
        targetMinute: Int,
        nowMs: Long = System.currentTimeMillis()
    ): Long {
        val safeHour = targetHour.coerceIn(0, 23)
        val safeMinute = targetMinute.coerceIn(0, 59)
        val target = Calendar.getInstance().apply {
            timeInMillis = nowMs
            set(Calendar.HOUR_OF_DAY, safeHour)
            set(Calendar.MINUTE, safeMinute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= nowMs) {
                add(Calendar.DAY_OF_MONTH, 1)
            }
        }
        return (target.timeInMillis - nowMs).coerceAtLeast(1_000L)
    }

    fun scheduleDaily(context: Context, hour: Int, minute: Int) {
        val delayMs = computeInitialDelayMs(hour, minute)
        val req = PeriodicWorkRequestBuilder<OnThisDayReminderWorker>(24, TimeUnit.HOURS, 15, TimeUnit.MINUTES)
            .setInitialDelay(delayMs, TimeUnit.MILLISECONDS)
            .build()
        WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
            OnThisDayReminderWorker.UNIQUE_WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            req
        )
    }

    fun cancelDaily(context: Context) {
        WorkManager.getInstance(context.applicationContext)
            .cancelUniqueWork(OnThisDayReminderWorker.UNIQUE_WORK_NAME)
    }

    fun triggerTestNow(context: Context) {
        val req = OneTimeWorkRequestBuilder<OnThisDayReminderWorker>()
            .setInputData(workDataOf(OnThisDayReminderWorker.KEY_IS_TEST to true))
            .build()
        WorkManager.getInstance(context.applicationContext).enqueue(req)
    }
}

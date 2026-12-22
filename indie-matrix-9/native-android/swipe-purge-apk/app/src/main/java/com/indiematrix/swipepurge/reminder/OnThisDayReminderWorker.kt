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
        val onThisDay = if (hasGalleryPerm) {
            runCatching {
                val raw = MediaStoreScanner.scanSystemGallery(applicationContext, maxScanCount = 1500)
                val merged = MediaIndexRepository(applicationContext).mergeWithCache(raw, isSandbox = false)
                MediaStoreScanner.filterOnThisDay(merged)
            }.getOrDefault(emptyList())
        } else {
            emptyList()
        }

        if (!isTest && onThisDay.isEmpty()) {
            return Result.success()
        }

        ensureChannel(applicationContext)

        val title = if (onThisDay.isNotEmpty()) {
            "✨ 历史上的今天 · ${onThisDay.size} 份往年回忆等你翻阅"
        } else {
            "✨ 每日 2 分钟相册时光机（测试通知）"
        }
        val body = if (onThisDay.isNotEmpty()) {
            val totalSize = StorageFormatter.formatSize(onThisDay.sumOf { it.sizeBytes })
            "顺手留住高光时刻、删掉废片，约占 $totalSize。点击直达「历史上的今天」。"
        } else {
            "本地 WorkManager 定时提醒已打通！有往年同日照片时将自动在此温柔唤醒你。"
        }

        val launchIntent = Intent(applicationContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_ON_THIS_DAY, true)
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
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(
                applicationContext,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        ) {
            try {
                NotificationManagerCompat.from(applicationContext).notify(NOTIFICATION_ID, notification)
            } catch (_: SecurityException) {
                // Permission revoked concurrently
            }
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
        const val KEY_IS_TEST = "is_test_trigger"
        const val NOTIFICATION_ID = 2201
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
        val req = PeriodicWorkRequestBuilder<OnThisDayReminderWorker>(24, TimeUnit.HOURS)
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

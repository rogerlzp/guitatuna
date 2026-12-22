package com.guitatuna.app.learner

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.work.Worker
import androidx.work.WorkerParameters
import com.guitatuna.app.MainActivity
import com.guitatuna.app.R
import com.guitatuna.app.core.OpsTelemetryClient

/**
 * 方向 B3 · 后台间隔复习提醒 Worker：
 * 触发时读取本地 LearnerState，发送携带 ResumePointer 深链参数的本地通知，并自动调度下一轮。
 */
class ReviewReminderWorker(
    appContext: Context,
    params: WorkerParameters
) : Worker(appContext, params) {

    override fun doWork(): Result {
        val repo = LearnerRepository(applicationContext)
        val state = repo.load()
        if (!state.profile.reminderEnabled) {
            return Result.success()
        }

        val nowMs = System.currentTimeMillis()
        val payload = ReviewReminderScheduler.buildReminderPayload(applicationContext, state, nowMs)

        val canNotify = Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(
            applicationContext,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED

        if (canNotify) {
            val nm = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            if (nm != null) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    val channel = NotificationChannel(
                        CHANNEL_ID,
                        applicationContext.getString(R.string.reminder_channel_name),
                        NotificationManager.IMPORTANCE_DEFAULT
                    ).apply {
                        description = applicationContext.getString(R.string.reminder_channel_desc)
                    }
                    nm.createNotificationChannel(channel)
                }

                val intent = Intent(applicationContext, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    putExtra(ReviewReminderScheduler.EXTRA_DEEP_LINK_FROM_REMINDER, true)
                    payload.targetSongId?.let { putExtra(ReviewReminderScheduler.EXTRA_DEEP_LINK_SONG_ID, it) }
                    payload.targetSectionId?.let { putExtra(ReviewReminderScheduler.EXTRA_DEEP_LINK_SECTION_ID, it) }
                    payload.targetSpeed?.let { putExtra(ReviewReminderScheduler.EXTRA_DEEP_LINK_SPEED, it) }
                }

                val pendingFlags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                val contentIntent = PendingIntent.getActivity(
                    applicationContext,
                    1001,
                    intent,
                    pendingFlags
                )

                val notif = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
                    .setSmallIcon(R.drawable.ic_tab_tuner)
                    .setContentTitle(payload.title)
                    .setContentText(payload.body)
                    .setStyle(NotificationCompat.BigTextStyle().bigText(payload.body))
                    .setContentIntent(contentIntent)
                    .setAutoCancel(true)
                    .build()

                nm.notify(NOTIF_ID, notif)
                ReviewReminderScheduler.markReminderFiredToday(applicationContext, nowMs)
                OpsTelemetryClient.track(
                    "reminder_notification_fired",
                    mapOf("due_skills" to payload.dueSkillCount, "has_resume" to (payload.targetSongId != null))
                )
            }
        }

        // 调度下一次提醒（避开 22:00-08:00 静默窗，且同日不再每 30 分钟连发）
        ReviewReminderScheduler.syncSchedule(
            context = applicationContext,
            state = state,
            nowMs = nowMs + 60_000L,
            afterNotificationFired = true
        )
        return Result.success()
    }

    companion object {
        const val CHANNEL_ID = "daishu_review_channel"
        const val NOTIF_ID = 3501
    }
}

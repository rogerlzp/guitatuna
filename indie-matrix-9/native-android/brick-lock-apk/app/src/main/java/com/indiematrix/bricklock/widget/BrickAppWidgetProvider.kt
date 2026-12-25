package com.indiematrix.bricklock.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.widget.RemoteViews
import com.indiematrix.bricklock.MainActivity
import com.indiematrix.bricklock.R
import com.indiematrix.bricklock.data.BrickLockRepository
import java.util.Locale

class BrickAppWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        for (widgetId in appWidgetIds) {
            renderWidget(context, appWidgetManager, widgetId)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_REFRESH_WIDGET) {
            updateAllWidgets(context)
        }
    }

    companion object {
        const val ACTION_REFRESH_WIDGET = "com.indiematrix.bricklock.ACTION_REFRESH_WIDGET"

        fun updateAllWidgets(context: Context) {
            runCatching {
                val appContext = context.applicationContext
                val manager = AppWidgetManager.getInstance(appContext)
                val component = ComponentName(appContext, BrickAppWidgetProvider::class.java)
                val ids = manager.getAppWidgetIds(component)
                if (ids != null && ids.isNotEmpty()) {
                    for (id in ids) {
                        renderWidget(appContext, manager, id)
                    }
                }
            }
        }

        fun getInstalledWidgetCount(context: Context): Int {
            return runCatching {
                val manager = AppWidgetManager.getInstance(context.applicationContext)
                val component = ComponentName(context.applicationContext, BrickAppWidgetProvider::class.java)
                manager.getAppWidgetIds(component)?.size ?: 0
            }.getOrDefault(0)
        }

        fun requestPinWidgetToHome(context: Context): Boolean {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
            return runCatching {
                val manager = AppWidgetManager.getInstance(context)
                if (!manager.isRequestPinAppWidgetSupported) return false
                val provider = ComponentName(context, BrickAppWidgetProvider::class.java)
                manager.requestPinAppWidget(provider, null, null)
            }.getOrDefault(false)
        }

        private fun renderWidget(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int
        ) {
            BrickLockRepository.ensureInitialized(context)
            val state = BrickLockRepository.reloadFromPrefs(context)
            val now = System.currentTimeMillis()
            val detoxElapsedMs = (now - state.detoxStartEpochMs).coerceAtLeast(0L)
            val totalHours = detoxElapsedMs / 3600_000L
            val days = totalHours / 24L
            val remHours = totalHours % 24L

            val (stageIndex, stagePct, _) = BrickLockRepository.computeNeuroProgress(
                state.detoxStartEpochMs,
                now
            )

            val views = RemoteViews(context.packageName, R.layout.widget_brick_lock)

            // 1. 门栓状态徽章
            val pauseRemainSec = BrickLockRepository.computeRemainingBreatherSeconds(state.pauseUntilEpochMs, now)
            if (state.isBrickLocked && pauseRemainSec > 0L) {
                val pauseMin = ((pauseRemainSec + 59L) / 60L).toInt().coerceAtLeast(1)
                views.setTextViewText(R.id.widget_lock_badge, "歇口气 · ${pauseMin}m")
                views.setTextColor(R.id.widget_lock_badge, Color.parseColor("#C8A458"))
                views.setInt(
                    R.id.widget_lock_badge,
                    "setBackgroundResource",
                    R.drawable.bg_widget_badge_locked
                )
            } else if (state.isBrickLocked) {
                val lockMin = ((now - state.lockStartEpochMs).coerceAtLeast(0L) / 60_000L).toInt()
                views.setTextViewText(R.id.widget_lock_badge, "已落锁 · ${lockMin}m")
                views.setTextColor(R.id.widget_lock_badge, Color.parseColor("#C8A458"))
                views.setInt(
                    R.id.widget_lock_badge,
                    "setBackgroundResource",
                    R.drawable.bg_widget_badge_locked
                )
            } else {
                views.setTextViewText(R.id.widget_lock_badge, "待命中")
                views.setTextColor(R.id.widget_lock_badge, Color.parseColor("#9C9488"))
                views.setInt(
                    R.id.widget_lock_badge,
                    "setBackgroundResource",
                    R.drawable.bg_widget_badge_standby
                )
            }

            // 2. 清醒连胜主读数
            views.setTextViewText(
                R.id.widget_streak_main,
                String.format(Locale.CHINA, "清醒连胜 %d 天 %02d 小时", days, remHours)
            )

            // 3. 恢复阶段与守住统计
            views.setTextViewText(
                R.id.widget_sub_stats,
                "阶段 $stageIndex/5 · 累计守住 ${state.totalInterceptCount} 次"
            )
            views.setProgressBar(R.id.widget_neuro_progress, 100, stagePct, false)

            // 4. 点击跳回主控台
            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pendingFlags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            val openPending = PendingIntent.getActivity(context, appWidgetId, openIntent, pendingFlags)

            views.setOnClickPendingIntent(R.id.widget_root, openPending)
            views.setOnClickPendingIntent(R.id.widget_action_btn, openPending)

            appWidgetManager.updateAppWidget(appWidgetId, views)
        }
    }
}

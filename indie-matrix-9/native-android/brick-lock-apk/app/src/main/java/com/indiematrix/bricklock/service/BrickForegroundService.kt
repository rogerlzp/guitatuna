package com.indiematrix.bricklock.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import com.indiematrix.bricklock.MainActivity
import com.indiematrix.bricklock.R
import com.indiematrix.bricklock.data.BrickLockRepository
import com.indiematrix.bricklock.widget.BrickAppWidgetProvider

class BrickForegroundService : Service() {

    private val handler = Handler(Looper.getMainLooper())
    private val tickerRunnable = object : Runnable {
        override fun run() {
            val stillLocked = BrickLockRepository.isLockedNow(this@BrickForegroundService)
            BrickAppWidgetProvider.updateAllWidgets(this@BrickForegroundService)
            if (!stillLocked) {
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return
            }
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            manager?.notify(NOTIFICATION_ID, buildGuardianNotification())
            handler.postDelayed(this, 30_000L)
        }
    }

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP_GUARDIAN) {
            handler.removeCallbacks(tickerRunnable)
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        ensureChannel()
        val notification = buildGuardianNotification()
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        }

        handler.removeCallbacks(tickerRunnable)
        handler.postDelayed(tickerRunnable, 30_000L)
        BrickAppWidgetProvider.updateAllWidgets(this)
        return START_STICKY
    }

    override fun onDestroy() {
        handler.removeCallbacks(tickerRunnable)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "BrickLock 硬核锁机常驻守护",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "保持 BrickLock 硬核物理断网锁常驻后台，防止系统杀后台导致防沉迷失效"
                setShowBadge(false)
            }
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            nm?.createNotificationChannel(channel)
        }
    }

    private fun buildGuardianNotification(): Notification {
        val state = BrickLockRepository.reloadFromPrefs(this)
        val elapsedMin = if (state.lockStartEpochMs > 0L) {
            ((System.currentTimeMillis() - state.lockStartEpochMs) / 60_000L).toInt().coerceAtLeast(0)
        } else 0

        val modeDesc = if (state.lockDurationMinutes > 0) {
            "限时锁 ${elapsedMin}/${state.lockDurationMinutes} 分钟"
        } else {
            "物理死锁已持续 $elapsedMin 分钟"
        }

        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(
            this,
            101,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_brick_notif)
            .setContentTitle("🧱 BrickLock 硬核锁机守护中 · ${state.lockSceneLabel}")
            .setContentText("$modeDesc · 已封锁 ${state.blockedPackages.size} 款黑洞应用 | 今日拦截 ${state.todayInterceptCount} 次")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(pi)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "bricklock_guardian_channel"
        private const val NOTIFICATION_ID = 2002
        private const val ACTION_STOP_GUARDIAN = "com.indiematrix.bricklock.STOP_GUARDIAN"

        fun startGuardian(context: Context) {
            runCatching {
                val appCtx = context.applicationContext
                val intent = Intent(appCtx, BrickForegroundService::class.java)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    appCtx.startForegroundService(intent)
                } else {
                    appCtx.startService(intent)
                }
            }
        }

        fun stopGuardian(context: Context) {
            runCatching {
                val appCtx = context.applicationContext
                val stopIntent = Intent(appCtx, BrickForegroundService::class.java).apply {
                    action = ACTION_STOP_GUARDIAN
                }
                appCtx.stopService(stopIntent)
            }
        }
    }
}

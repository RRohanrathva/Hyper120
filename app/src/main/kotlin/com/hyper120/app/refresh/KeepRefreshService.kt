package com.hyper120.app.refresh

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.database.ContentObserver
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import com.hyper120.app.MainActivity

class KeepRefreshService : Service() {
    companion object {
        private const val CHANNEL_ID = "hyper120_channel"
        private const val NOTIFICATION_ID = 120
    }

    private val handler = Handler(Looper.getMainLooper())

    private val enforceRunnable = Runnable {
        RefreshRateEngine.enforceIfActive(this)
    }

    private val observer = object : ContentObserver(handler) {
        override fun onChange(selfChange: Boolean) {
            handler.removeCallbacks(enforceRunnable)
            handler.postDelayed(enforceRunnable, 80L)
        }
    }

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_ON, Intent.ACTION_USER_PRESENT -> {
                    RefreshRateEngine.enforceIfActive(context)
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "120 Hz Keep-Alive", NotificationManager.IMPORTANCE_LOW)
        )

        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .setContentTitle("Hyper120 • 120 Hz Active")
            .setContentText("All apps locked at 120 Hz")
            .setContentIntent(openIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()

        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        for (key in RefreshRateEngine.SECURE_KEYS) {
            contentResolver.registerContentObserver(Settings.Secure.getUriFor(key), false, observer)
        }
        for (key in RefreshRateEngine.SYSTEM_KEYS) {
            contentResolver.registerContentObserver(Settings.System.getUriFor(key), false, observer)
        }

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        registerReceiver(screenReceiver, filter)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        RefreshRateEngine.enforceIfActive(this)
        return START_STICKY
    }

    override fun onDestroy() {
        handler.removeCallbacks(enforceRunnable)
        runCatching { contentResolver.unregisterContentObserver(observer) }
        runCatching { unregisterReceiver(screenReceiver) }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}

package com.smsforwarder.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log

/** Does no work itself: its ongoing notification stops Android from killing or sleeping the app. */
class KeepAliveService : Service() {
    // Held in a field: SharedPreferences only keeps a weak reference to listeners.
    private val logListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == ActivityLog.KEY) {
            getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification())
        }
    }

    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.channel), NotificationManager.IMPORTANCE_LOW)
                .apply { setShowBadge(false) }
        )
        show()
        Settings(this).prefs.registerOnSharedPreferenceChangeListener(logListener)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        show() // again, in case notifications were only just allowed
        return START_STICKY
    }

    private fun show() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIFICATION_ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION_ID, notification())
        }
    }

    override fun onDestroy() {
        Settings(this).prefs.unregisterOnSharedPreferenceChangeListener(logListener)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun notification(): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(getString(R.string.running))
            .setContentText(ActivityLog.read(this).lineSequence().first().ifEmpty { getString(R.string.waiting) })
            .setContentIntent(open)
            .setOngoing(true)
            .setShowWhen(false)
            .build()
    }

    companion object {
        private const val CHANNEL = "keep_alive"
        private const val NOTIFICATION_ID = 1

        /** Starts or stops the service to match the on/off switch. */
        fun sync(context: Context) {
            val intent = Intent(context, KeepAliveService::class.java)
            if (!Settings(context).enabled) {
                context.stopService(intent)
                return
            }
            try {
                context.startForegroundService(intent)
            } catch (e: IllegalStateException) {
                // Android 12+ can refuse a background start; SMS are still forwarded without it.
                Log.w("KeepAliveService", "Background start refused", e)
            }
        }
    }
}

/** Brings the service back after a reboot or an app update. */
class StartReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            KeepAliveService.sync(context)
        }
    }
}

package com.flowsync.app.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.flowsync.app.R
import com.flowsync.app.data.SettingsStore
import com.flowsync.app.data.UiPrefs
import com.flowsync.app.forward.CatchUp
import com.flowsync.app.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Optional "always on" mode: a quiet, permanent notification keeps FlowSync's process alive on
 * phones that stop background apps, and missed SMS are checked every 2 minutes.
 */
class AlwaysOnService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var pendingScan: Job? = null

    /** Any change in the SMS database (new, sent) → check a few seconds later. */
    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            pendingScan?.cancel()
            pendingScan = scope.launch {
                delay(4_000)
                try { CatchUp.scan(applicationContext) } catch (e: Exception) { }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        val text = UiPrefs.wrap(this)
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, text.getString(R.string.always_on_channel), NotificationManager.IMPORTANCE_MIN)
        )
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_flow)
            .setContentTitle(text.getString(R.string.app_name))
            .setContentText(text.getString(R.string.always_on_text))
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setOngoing(true)
            .setContentIntent(open)
            .build()
        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID,
            notification,
            if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0,
        )
        try {
            contentResolver.registerContentObserver(Uri.parse("content://sms"), true, observer)
        } catch (e: Exception) {
            // no access to SMS; the timer below still runs
        }
        scope.launch {
            while (isActive) {
                try {
                    CatchUp.scan(applicationContext)
                } catch (e: Exception) {
                    // keep running
                }
                delay(2 * 60 * 1000L)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!SettingsStore.get(this).alwaysOn) {
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    override fun onDestroy() {
        try { contentResolver.unregisterContentObserver(observer) } catch (e: Exception) { }
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val CHANNEL_ID = "always_on"
        private const val NOTIFICATION_ID = 1002

        /** Starts the service if the user turned the mode on. Safe to call from the app or at boot. */
        fun startIfEnabled(context: Context) {
            if (!SettingsStore.get(context).alwaysOn) return
            try {
                ContextCompat.startForegroundService(context, Intent(context, AlwaysOnService::class.java))
            } catch (e: Exception) {
                // Android may refuse while the app is in the background; it starts next time the app opens.
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, AlwaysOnService::class.java))
        }
    }
}

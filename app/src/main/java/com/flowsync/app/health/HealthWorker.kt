package com.flowsync.app.health

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.BatteryManager
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.flowsync.app.R
import com.flowsync.app.data.AppDatabase
import com.flowsync.app.data.RuleOptions
import com.flowsync.app.data.SettingsStore
import com.flowsync.app.data.Trigger
import com.flowsync.app.data.UiPrefs
import com.flowsync.app.forward.ActionRunner
import com.flowsync.app.forward.OutgoingMessage
import com.flowsync.app.forward.SendResult
import com.flowsync.app.notify.NotifListener
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * Runs about once an hour. Tells the user (on a destination they choose) when forwarding
 * may have stopped working, and optionally sends a daily "still running" message.
 */
class HealthWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val ctx = applicationContext
        val text = UiPrefs.wrap(ctx) // strings in the app's chosen language
        val settings = SettingsStore.get(ctx)
        val db = AppDatabase.get(ctx)
        val dest = settings.healthDestinationId.takeIf { it.isNotBlank() }
            ?.let { db.destinationDao().get(it) } ?: return Result.success()
        val now = System.currentTimeMillis()

        val problems = mutableListOf<Pair<String, String>>()
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECEIVE_SMS) != PackageManager.PERMISSION_GRANTED) {
            problems += "perm" to text.getString(R.string.health_perm)
        }
        val wantsNotifications = db.ruleDao().enabledRules().any { RuleOptions.parse(it.options).trigger == Trigger.NOTIFICATION }
        if (wantsNotifications && !NotifListener.isEnabled(ctx)) {
            problems += "notif" to text.getString(R.string.health_notif)
        }
        val failed = db.jobDao().failedSince(now - HOUR)
        if (failed >= 3) problems += "failed" to text.getString(R.string.health_failed, failed)
        val battery = ctx.getSystemService(BatteryManager::class.java)
            ?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
        val charging = ctx.getSystemService(BatteryManager::class.java)?.isCharging == true
        if (battery in 1..15 && !charging) problems += "battery" to text.getString(R.string.health_battery, battery)
        if (!settings.enabled) problems += "paused" to text.getString(R.string.health_paused)

        for ((key, message) in problems) {
            if (now - settings.lastAlertAt(key) < 12 * HOUR) continue
            if (send(dest, "⚠️ $message", now) == SendResult.Ok) settings.setLastAlertAt(key, now)
        }

        if (settings.dailyHeartbeat) {
            val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(now))
            val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
            if (hour >= 9 && settings.lastHeartbeatDay != today) {
                if (send(dest, "✅ " + text.getString(R.string.health_heartbeat), now) == SendResult.Ok) {
                    settings.lastHeartbeatDay = today
                }
            }
        }
        return Result.success()
    }

    private suspend fun send(dest: com.flowsync.app.data.DestinationEntity, body: String, now: Long): SendResult =
        ActionRunner.run(
            applicationContext,
            dest,
            OutgoingMessage(UUID.randomUUID().toString(), "FlowSync", body, now, -1, -1, "Health"),
        )

    companion object {
        private const val HOUR = 60L * 60 * 1000
        private const val NAME = "flowsync-health"

        /** Starts or stops the hourly check to match the settings. */
        fun schedule(context: Context) {
            val wm = WorkManager.getInstance(context)
            if (SettingsStore.get(context).healthDestinationId.isBlank()) {
                wm.cancelUniqueWork(NAME)
                return
            }
            val request = PeriodicWorkRequestBuilder<HealthWorker>(1, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            wm.enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}

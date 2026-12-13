package com.flowsync.app.forward

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import com.flowsync.app.R
import com.flowsync.app.data.AppDatabase
import com.flowsync.app.data.LogStatus
import com.flowsync.app.data.SettingsStore

class SendWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val logId = inputData.getLong(K_LOG, -1)
        val channel = inputData.getString(K_CHANNEL) ?: return Result.failure()
        val target = inputData.getString(K_TARGET) ?: return Result.failure()
        val text = inputData.getString(K_TEXT) ?: return Result.failure()
        val subId = inputData.getInt(K_SUB, -1)

        val dao = AppDatabase.get(applicationContext).logDao()
        val attempt = runAttemptCount + 1

        val result = when (channel) {
            Forwarder.CH_TELEGRAM ->
                TelegramSender.send(SettingsStore.get(applicationContext).telegramToken, target, text)
            Forwarder.CH_SMS ->
                SmsSender.send(applicationContext, target, text, subId)
            else -> SendResult.Fail("Unknown channel $channel")
        }

        return when (result) {
            SendResult.Ok -> {
                dao.update(logId, LogStatus.SENT, null, attempt)
                Result.success()
            }
            is SendResult.Retry -> {
                if (attempt >= MAX_ATTEMPTS) {
                    dao.update(logId, LogStatus.FAILED, result.reason, attempt)
                    Result.failure()
                } else {
                    dao.update(logId, LogStatus.RETRYING, result.reason, attempt)
                    Result.retry()
                }
            }
            is SendResult.Fail -> {
                dao.update(logId, LogStatus.FAILED, result.reason, attempt)
                Result.failure()
            }
        }
    }

    /** Only used on Android 11 and older, where fast (expedited) work shows a short notification. */
    override suspend fun getForegroundInfo(): ForegroundInfo {
        val ctx = applicationContext
        val manager = ctx.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                ctx.getString(R.string.notif_channel),
                NotificationManager.IMPORTANCE_LOW,
            )
        )
        val notification = NotificationCompat.Builder(ctx, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_flow)
            .setContentTitle(ctx.getString(R.string.app_name))
            .setContentText(ctx.getString(R.string.notif_working))
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .build()
        return ForegroundInfo(NOTIFICATION_ID, notification)
    }

    companion object {
        const val K_LOG = "log_id"
        const val K_CHANNEL = "channel"
        const val K_TARGET = "target"
        const val K_TEXT = "text"
        const val K_SUB = "sub_id"

        private const val MAX_ATTEMPTS = 8
        private const val CHANNEL_ID = "forwarding"
        private const val NOTIFICATION_ID = 1001
    }
}

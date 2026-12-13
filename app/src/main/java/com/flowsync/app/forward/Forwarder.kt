package com.flowsync.app.forward

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.flowsync.app.data.AppDatabase
import com.flowsync.app.data.LogDao
import com.flowsync.app.data.LogEntry
import com.flowsync.app.data.LogStatus
import com.flowsync.app.data.SettingsStore
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

data class IncomingSms(
    val sender: String,
    val body: String,
    val time: Long,
    val subId: Int,
    val slot: Int,
)

object Forwarder {
    const val CH_TELEGRAM = "TELEGRAM"
    const val CH_SMS = "SMS"

    private const val LOG_RETENTION_MS = 30L * 24 * 60 * 60 * 1000

    /** Queues the message for every configured destination. Returns how many were queued. */
    suspend fun dispatch(context: Context, sms: IncomingSms): Int {
        val settings = SettingsStore.get(context)
        val dao = AppDatabase.get(context).logDao()
        dao.deleteOlderThan(System.currentTimeMillis() - LOG_RETENTION_MS)

        if (!settings.enabled) {
            dao.insert(skipped(sms, "Forwarding is paused"))
            return 0
        }

        var queued = 0
        if (settings.telegramEnabled && settings.telegramToken.isNotBlank() && settings.telegramChatId.isNotBlank()) {
            enqueue(context, dao, sms, CH_TELEGRAM, settings.telegramChatId, formatTelegram(sms))
            queued++
        }
        if (settings.smsEnabled) {
            for (number in settings.phoneNumbers) {
                // Never send a message back to the number it came from (avoids loops between two phones).
                if (samePhone(number, sms.sender)) continue
                enqueue(context, dao, sms, CH_SMS, number, formatSms(sms))
                queued++
            }
        }
        if (queued == 0) dao.insert(skipped(sms, "No destination configured"))
        return queued
    }

    private suspend fun enqueue(
        context: Context,
        dao: LogDao,
        sms: IncomingSms,
        channel: String,
        target: String,
        text: String,
    ) {
        val logId = dao.insert(
            LogEntry(
                time = sms.time, sender = sms.sender, body = sms.body,
                channel = channel, target = target, status = LogStatus.PENDING,
            )
        )
        val request = OneTimeWorkRequestBuilder<SendWorker>()
            .setInputData(
                workDataOf(
                    SendWorker.K_LOG to logId,
                    SendWorker.K_CHANNEL to channel,
                    SendWorker.K_TARGET to target,
                    SendWorker.K_TEXT to text,
                    SendWorker.K_SUB to sms.subId,
                )
            )
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .apply {
                if (channel == CH_TELEGRAM) {
                    setConstraints(
                        Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
                    )
                }
            }
            .addTag("forward")
            .build()
        WorkManager.getInstance(context).enqueue(request)
    }

    private fun skipped(sms: IncomingSms, reason: String) = LogEntry(
        time = sms.time, sender = sms.sender, body = sms.body,
        channel = "-", target = "-", status = LogStatus.SKIPPED, error = reason,
    )

    private fun timeText(t: Long): String =
        SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()).format(Date(t))

    private fun simText(sms: IncomingSms): String =
        if (sms.slot >= 0) " · SIM ${sms.slot + 1}" else ""

    fun formatTelegram(sms: IncomingSms): String =
        "📩 ${sms.sender}\n\n${sms.body}\n\n🕒 ${timeText(sms.time)}${simText(sms)}"

    fun formatSms(sms: IncomingSms): String =
        "FlowSync | From: ${sms.sender}\n${sms.body}"

    private fun samePhone(a: String, b: String): Boolean {
        val da = a.filter { it.isDigit() }
        val db = b.filter { it.isDigit() }
        if (da.length < 6 || db.length < 6) return false
        return da.takeLast(10) == db.takeLast(10)
    }
}

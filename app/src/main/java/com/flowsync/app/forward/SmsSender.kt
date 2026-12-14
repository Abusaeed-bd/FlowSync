package com.flowsync.app.forward

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.telephony.SmsManager
import androidx.core.content.ContextCompat
import com.flowsync.app.sms.SmsStatusReceiver

object SmsSender {

    /** [jobId] lets SmsStatusReceiver record "sent" and "delivered" for that job. */
    fun send(context: Context, to: String, text: String, subId: Int, jobId: String? = null): SendResult {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED) {
            return SendResult.Fail("SEND_SMS permission is missing")
        }
        return try {
            val manager = smsManager(context, subId)
            val parts = manager.divideMessage(text)
            val sent = jobId?.let { status(context, SmsStatusReceiver.ACTION_SENT, it) }
            val delivered = jobId?.let { status(context, SmsStatusReceiver.ACTION_DELIVERED, it) }
            if (parts.size > 1) {
                manager.sendMultipartTextMessage(
                    to, null, parts,
                    sent?.let { pi -> ArrayList(List(parts.size) { pi }) },
                    delivered?.let { pi -> ArrayList(List(parts.size) { pi }) },
                )
            } else {
                manager.sendTextMessage(to, null, text, sent, delivered)
            }
            SendResult.Ok
        } catch (e: Exception) {
            // Not retried: a retry could send the same SMS twice and cost money twice.
            SendResult.Fail(e.message ?: "Could not send SMS")
        }
    }

    private fun status(context: Context, action: String, jobId: String): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            (action + jobId).hashCode(),
            Intent(context, SmsStatusReceiver::class.java).setAction(action).putExtra(SmsStatusReceiver.EXTRA_JOB, jobId),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    /** Sends from the same SIM the message arrived on, when known. */
    @Suppress("DEPRECATION")
    private fun smsManager(context: Context, subId: Int): SmsManager =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val base = context.getSystemService(SmsManager::class.java)
            if (subId >= 0) base.createForSubscriptionId(subId) else base
        } else {
            if (subId >= 0) SmsManager.getSmsManagerForSubscriptionId(subId) else SmsManager.getDefault()
        }
}

package com.flowsync.app.forward

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.telephony.SmsManager
import androidx.core.content.ContextCompat

object SmsSender {

    fun send(context: Context, to: String, text: String, subId: Int): SendResult {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED) {
            return SendResult.Fail("SEND_SMS permission is missing")
        }
        return try {
            val manager = smsManager(context, subId)
            val parts = manager.divideMessage(text)
            if (parts.size > 1) {
                manager.sendMultipartTextMessage(to, null, parts, null, null)
            } else {
                manager.sendTextMessage(to, null, text, null, null)
            }
            SendResult.Ok
        } catch (e: Exception) {
            // Not retried: a retry could send the same SMS twice and cost money twice.
            SendResult.Fail(e.message ?: "Could not send SMS")
        }
    }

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

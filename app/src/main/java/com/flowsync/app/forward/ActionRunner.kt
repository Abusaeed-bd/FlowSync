package com.flowsync.app.forward

import android.content.Context
import android.telephony.TelephonyManager
import com.flowsync.app.data.AppDatabase
import com.flowsync.app.data.DestConfig
import com.flowsync.app.data.DestType
import com.flowsync.app.data.DestinationEntity
import com.flowsync.app.data.EventEntity
import java.util.UUID
import com.flowsync.app.data.SettingsStore

/** Sends one message to one destination. Used by the background worker and by the Test button. */
object ActionRunner {

    suspend fun run(context: Context, dest: DestinationEntity, msg: OutgoingMessage, jobId: String? = null): SendResult {
        val settings = SettingsStore.get(context)
        val config = DestConfig.parse(dest.config)
        return when (dest.type) {
            DestType.TELEGRAM -> {
                val token = settings.secret(dest.id)
                val text = Formatter.telegram(msg, config.template)
                val first = TelegramSender.send(token, dest.target, text)
                if (first is SendResult.Migrated) {
                    // Save the new group ID so future messages go straight there, then resend.
                    AppDatabase.get(context).destinationDao()
                        .updateTarget(dest.id, first.newChatId, System.currentTimeMillis())
                    val second = TelegramSender.send(token, first.newChatId, text)
                    if (second is SendResult.Migrated) SendResult.Fail("Telegram group ID changed again") else second
                } else {
                    first
                }
            }
            DestType.SMS -> {
                if (settings.blockSmsRoaming && isRoaming(context, msg.subId)) {
                    SendResult.Fail("Not sent: phone is roaming (change in Settings)")
                } else {
                    val text = Formatter.sms(msg, config.template)
                    val result = SmsSender.send(context, dest.target, text, msg.subId, jobId)
                    if (result == SendResult.Ok) {
                        // Remember it, so "sent SMS" rules don't forward FlowSync's own forwards.
                        AppDatabase.get(context).eventDao().insert(
                            EventEntity(UUID.randomUUID().toString(), Forwarder.ownFingerprint(dest.target, text), System.currentTimeMillis())
                        )
                    }
                    result
                }
            }
            DestType.EMAIL -> EmailSender.send(
                host = config.host,
                port = config.port,
                user = config.user,
                password = settings.secret(dest.id),
                to = dest.target,
                subject = Formatter.emailSubject(msg),
                body = Formatter.email(msg, config.template),
            )
            DestType.WEBHOOK -> WebhookSender.send(dest.target, Formatter.webhook(msg), msg.id)
            else -> SendResult.Fail("Unknown destination type")
        }
    }

    private fun isRoaming(context: Context, subId: Int): Boolean =
        try {
            val base = context.getSystemService(TelephonyManager::class.java)
            val tm = if (subId >= 0) base.createForSubscriptionId(subId) else base
            tm.isNetworkRoaming
        } catch (e: Exception) {
            false
        }
}

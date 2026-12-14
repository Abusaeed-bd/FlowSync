package com.flowsync.app.forward

import android.content.Context
import com.flowsync.app.data.AppDatabase
import com.flowsync.app.data.DestType
import com.flowsync.app.data.DestinationEntity
import com.flowsync.app.data.SettingsStore

/** Sends one message to one destination. Used by the background worker and by the Test button. */
object ActionRunner {

    suspend fun run(context: Context, dest: DestinationEntity, msg: OutgoingMessage): SendResult =
        when (dest.type) {
            DestType.TELEGRAM -> {
                val token = SettingsStore.get(context).secret(dest.id)
                val text = Formatter.telegram(msg)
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
            DestType.SMS -> SmsSender.send(context, dest.target, Formatter.sms(msg), msg.subId)
            DestType.WEBHOOK -> WebhookSender.send(dest.target, Formatter.webhook(msg), msg.id)
            else -> SendResult.Fail("Unknown destination type")
        }
}

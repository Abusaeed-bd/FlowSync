package com.flowsync.app.sms

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import com.flowsync.app.forward.Forwarder
import com.flowsync.app.forward.IncomingSms
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class SmsReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val parts = Telephony.Sms.Intents.getMessagesFromIntent(intent)?.filterNotNull().orEmpty()
        if (parts.isEmpty()) return

        val extras = intent.extras
        val subId = when {
            extras == null -> -1
            extras.containsKey("android.telephony.extra.SUBSCRIPTION_INDEX") ->
                extras.getInt("android.telephony.extra.SUBSCRIPTION_INDEX", -1)
            extras.containsKey("subscription") -> extras.getInt("subscription", -1)
            else -> -1
        }
        // Slot index is not standard: different phone makers use different keys.
        val slot = when {
            extras == null -> -1
            extras.containsKey("android.telephony.extra.SLOT_INDEX") ->
                extras.getInt("android.telephony.extra.SLOT_INDEX", -1)
            extras.containsKey("slot") -> extras.getInt("slot", -1)
            extras.containsKey("simSlot") -> extras.getInt("simSlot", -1)
            else -> -1
        }

        com.flowsync.app.data.SettingsStore.get(context).rememberSimSlot(subId, slot)

        // A long SMS arrives in several parts: join them per sender.
        val messages = parts.groupBy { it.displayOriginatingAddress ?: it.originatingAddress ?: "Unknown" }
            .map { (sender, pieces) ->
                IncomingSms(
                    sender = sender,
                    body = pieces.joinToString("") { it.displayMessageBody ?: it.messageBody.orEmpty() },
                    time = pieces.first().timestampMillis.takeIf { it > 0 } ?: System.currentTimeMillis(),
                    subId = subId,
                    slot = slot,
                )
            }

        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                messages.forEach { Forwarder.dispatch(context.applicationContext, it) }
            } finally {
                pending.finish()
            }
        }
    }
}

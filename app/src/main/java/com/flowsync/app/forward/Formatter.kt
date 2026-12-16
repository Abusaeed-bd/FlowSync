package com.flowsync.app.forward

import com.flowsync.app.data.Trigger
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

data class OutgoingMessage(
    val id: String,
    val sender: String,
    val body: String,
    val time: Long,
    val slot: Int,
    val subId: Int,
    val ruleName: String,
    /** Trigger.SMS or Trigger.NOTIFICATION; for notifications [sender] is the app name. */
    val source: String = Trigger.SMS,
)

object Formatter {

    private fun localTime(t: Long): String =
        SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()).format(Date(t))

    private fun isoTime(t: Long): String =
        SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
            .apply { timeZone = TimeZone.getTimeZone("UTC") }
            .format(Date(t))

    private fun simLabel(m: OutgoingMessage): String? = if (m.slot >= 0) "SIM ${m.slot + 1}" else null

    private fun isNotification(m: OutgoingMessage) = m.source == Trigger.NOTIFICATION
    private fun isOutgoing(m: OutgoingMessage) = m.source == Trigger.SMS_OUT
    private fun senderLabel(m: OutgoingMessage) = when {
        isNotification(m) -> "App"
        isOutgoing(m) -> "To"
        else -> "From"
    }

    /** Plain substitution of known variables only; nothing in the template is executed. */
    fun applyTemplate(template: String, m: OutgoingMessage): String =
        template
            .replace("{sender}", m.sender)
            .replace("{app}", m.sender)
            .replace("{message}", m.body)
            .replace("{time}", localTime(m.time))
            .replace("{sim}", simLabel(m).orEmpty())
            .replace("{rule}", m.ruleName)

    fun telegram(m: OutgoingMessage, template: String = ""): String {
        if (template.isNotBlank()) return applyTemplate(template, m)
        val icon = when {
            isNotification(m) -> "🔔"
            isOutgoing(m) -> "📤"
            else -> "📩"
        }
        val sim = simLabel(m)?.let { " · $it" }.orEmpty()
        return "$icon ${m.sender}\n\n${m.body}\n\n🕒 ${localTime(m.time)}$sim"
    }

    fun sms(m: OutgoingMessage, template: String = ""): String {
        if (template.isNotBlank()) return applyTemplate(template, m)
        return "FlowSync | ${senderLabel(m)}: ${m.sender}\n${m.body}"
    }

    fun emailSubject(m: OutgoingMessage): String = "FlowSync: ${m.sender}"

    fun email(m: OutgoingMessage, template: String = ""): String {
        if (template.isNotBlank()) return applyTemplate(template, m)
        val label = senderLabel(m)
        val sim = simLabel(m)?.let { "\nSIM: $it" }.orEmpty()
        return "$label: ${m.sender}\nTime: ${localTime(m.time)}$sim\nRule: ${m.ruleName}\n\n${m.body}\n\n— Sent by FlowSync"
    }

    fun webhook(m: OutgoingMessage): String = JSONObject().apply {
        put("schema_version", "1.0")
        put("event_type", if (isNotification(m)) "notification.posted" else if (isOutgoing(m)) "sms.sent" else "sms.received")
        put("event_id", m.id)
        put("event_time", isoTime(m.time))
        put("sender", m.sender)
        put("sim_label", simLabel(m) ?: JSONObject.NULL)
        put("message", JSONObject().put("included", true).put("text", m.body))
        put("rule", JSONObject().put("name", m.ruleName))
    }.toString()
}

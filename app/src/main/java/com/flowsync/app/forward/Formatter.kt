package com.flowsync.app.forward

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
)

object Formatter {

    private fun localTime(t: Long): String =
        SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()).format(Date(t))

    private fun isoTime(t: Long): String =
        SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
            .apply { timeZone = TimeZone.getTimeZone("UTC") }
            .format(Date(t))

    private fun simLabel(m: OutgoingMessage): String? = if (m.slot >= 0) "SIM ${m.slot + 1}" else null

    fun telegram(m: OutgoingMessage): String {
        val sim = simLabel(m)?.let { " · $it" }.orEmpty()
        return "📩 ${m.sender}\n\n${m.body}\n\n🕒 ${localTime(m.time)}$sim"
    }

    fun sms(m: OutgoingMessage): String = "FlowSync | From: ${m.sender}\n${m.body}"

    fun webhook(m: OutgoingMessage): String = JSONObject().apply {
        put("schema_version", "1.0")
        put("event_type", "sms.received")
        put("event_id", m.id)
        put("event_time", isoTime(m.time))
        put("sender", m.sender)
        put("sim_label", simLabel(m) ?: JSONObject.NULL)
        put("message", JSONObject().put("included", true).put("text", m.body))
        put("rule", JSONObject().put("name", m.ruleName))
    }.toString()
}

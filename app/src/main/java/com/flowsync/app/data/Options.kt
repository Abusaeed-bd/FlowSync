package com.flowsync.app.data

import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

object ContactFilter {
    const val ANY = "ANY"
    const val IN = "IN"
    const val NOT_IN = "NOT_IN"
    val ALL = listOf(ANY, IN, NOT_IN)
}

/** Extra rule settings stored as JSON in RuleEntity.options. */
data class RuleOptions(
    val trigger: String = Trigger.SMS,
    /** -1 = any SIM, 0 = SIM 1, 1 = SIM 2. */
    val sim: Int = -1,
    /** Package names, for the notification trigger. */
    val apps: List<String> = emptyList(),
    val scheduleOn: Boolean = false,
    /** Calendar.SUNDAY (1) … Calendar.SATURDAY (7). */
    val days: Set<Int> = (1..7).toSet(),
    /** Minutes after midnight. */
    val start: Int = 9 * 60,
    val end: Int = 18 * 60,
    /** Send only the one-time code instead of the whole message, when one is found. */
    val otpOnly: Boolean = false,
    /** Contacts.ANY, Contacts.IN (sender is in my contacts) or Contacts.NOT_IN. */
    val contacts: String = ContactFilter.ANY,
) {
    fun toJson(): String = JSONObject().apply {
        put("trigger", trigger)
        put("sim", sim)
        put("apps", JSONArray(apps))
        put("scheduleOn", scheduleOn)
        put("days", JSONArray(days.sorted()))
        put("start", start)
        put("end", end)
        put("otpOnly", otpOnly)
        put("contacts", contacts)
    }.toString()

    /** True when the rule may run at [time]. A window that ends before it starts runs overnight. */
    fun inSchedule(time: Long): Boolean {
        if (!scheduleOn) return true
        val c = Calendar.getInstance().apply { timeInMillis = time }
        val day = c.get(Calendar.DAY_OF_WEEK)
        val minute = c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE)
        return when {
            start == end -> day in days
            start < end -> day in days && minute >= start && minute < end
            minute >= start -> day in days
            else -> (if (day == 1) 7 else day - 1) in days && minute < end
        }
    }

    companion object {
        fun parse(json: String?): RuleOptions {
            if (json.isNullOrBlank()) return RuleOptions()
            return try {
                val o = JSONObject(json)
                val apps = o.optJSONArray("apps")
                val days = o.optJSONArray("days")
                RuleOptions(
                    trigger = when (o.optString("trigger")) {
                        Trigger.NOTIFICATION -> Trigger.NOTIFICATION
                        Trigger.SMS_OUT -> Trigger.SMS_OUT
                        else -> Trigger.SMS
                    },
                    sim = o.optInt("sim", -1).coerceIn(-1, 1),
                    apps = if (apps == null) emptyList() else List(apps.length()) { apps.optString(it) }.filter { it.isNotBlank() },
                    scheduleOn = o.optBoolean("scheduleOn", false),
                    days = if (days == null) (1..7).toSet() else List(days.length()) { days.optInt(it) }.filter { it in 1..7 }.toSet(),
                    start = o.optInt("start", 9 * 60).coerceIn(0, 1439),
                    end = o.optInt("end", 18 * 60).coerceIn(0, 1439),
                    otpOnly = o.optBoolean("otpOnly", false),
                    contacts = o.optString("contacts", ContactFilter.ANY).takeIf { it in ContactFilter.ALL } ?: ContactFilter.ANY,
                )
            } catch (e: Exception) {
                RuleOptions()
            }
        }
    }
}

/** Extra destination settings stored as JSON in DestinationEntity.config. */
data class DestConfig(
    /** Empty = built-in format. Variables: {sender} {message} {time} {sim} {rule}. */
    val template: String = "",
    val host: String = "smtp.gmail.com",
    val port: Int = 465,
    val user: String = "",
    /** Destination to use when this one fails or there is no internet. Empty = none. */
    val fallbackId: String = "",
) {
    fun toJson(): String = JSONObject().apply {
        put("template", template)
        put("host", host)
        put("port", port)
        put("user", user)
        put("fallbackId", fallbackId)
    }.toString()

    companion object {
        fun parse(json: String?): DestConfig {
            if (json.isNullOrBlank()) return DestConfig()
            return try {
                val o = JSONObject(json)
                DestConfig(
                    template = o.optString("template", ""),
                    host = o.optString("host", "smtp.gmail.com"),
                    port = o.optInt("port", 465),
                    user = o.optString("user", ""),
                    fallbackId = o.optString("fallbackId", ""),
                )
            } catch (e: Exception) {
                DestConfig()
            }
        }
    }
}

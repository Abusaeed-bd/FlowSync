package com.flowsync.app.engine

import com.flowsync.app.data.Field
import com.flowsync.app.data.Logic
import com.flowsync.app.data.Op

/** Ready-made rules for common Bangladeshi senders. They only fill the editor; the user still chooses where to send. */
data class PresetCondition(val field: String, val op: String, val value: String)

data class Preset(
    val key: String,
    val name: String,
    val logic: String,
    val conditions: List<PresetCondition>,
    val otpOnly: Boolean = false,
)

object Presets {
    val ALL = listOf(
        Preset("bkash", "bKash", Logic.AND, listOf(PresetCondition(Field.SENDER, Op.CONTAINS, "bKash"))),
        Preset("nagad", "Nagad", Logic.AND, listOf(PresetCondition(Field.SENDER, Op.CONTAINS, "Nagad"))),
        Preset("rocket", "Rocket", Logic.AND, listOf(PresetCondition(Field.SENDER, Op.EQUALS, "16216"))),
        Preset("upay", "Upay", Logic.AND, listOf(PresetCondition(Field.SENDER, Op.CONTAINS, "upay"))),
        Preset(
            "bank", "Bank alerts", Logic.OR,
            listOf(
                PresetCondition(Field.BODY, Op.CONTAINS, "A/C"),
                PresetCondition(Field.BODY, Op.CONTAINS, "debited"),
                PresetCondition(Field.BODY, Op.CONTAINS, "credited"),
            ),
        ),
        Preset(
            "otp", "OTP codes", Logic.OR,
            listOf(
                PresetCondition(Field.BODY, Op.CONTAINS, "OTP"),
                PresetCondition(Field.BODY, Op.CONTAINS, "code"),
                PresetCondition(Field.BODY, Op.CONTAINS, "verification"),
            ),
            otpOnly = true,
        ),
    )

    fun get(key: String): Preset? = ALL.firstOrNull { it.key == key }
}

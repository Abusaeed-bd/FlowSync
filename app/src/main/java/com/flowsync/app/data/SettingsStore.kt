package com.flowsync.app.data

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/**
 * All settings live on the device only, encrypted with a key from the Android Keystore.
 * The Telegram bot token never leaves the phone except in the request to Telegram itself.
 */
class SettingsStore private constructor(private val prefs: SharedPreferences) {

    var enabled: Boolean
        get() = prefs.getBoolean(K_ENABLED, true)
        set(v) = prefs.edit { putBoolean(K_ENABLED, v) }

    var telegramEnabled: Boolean
        get() = prefs.getBoolean(K_TG_ENABLED, true)
        set(v) = prefs.edit { putBoolean(K_TG_ENABLED, v) }

    var telegramToken: String
        get() = prefs.getString(K_TG_TOKEN, "").orEmpty()
        set(v) = prefs.edit { putString(K_TG_TOKEN, v) }

    var telegramChatId: String
        get() = prefs.getString(K_TG_CHAT, "").orEmpty()
        set(v) = prefs.edit { putString(K_TG_CHAT, v) }

    var smsEnabled: Boolean
        get() = prefs.getBoolean(K_SMS_ENABLED, false)
        set(v) = prefs.edit { putBoolean(K_SMS_ENABLED, v) }

    var phoneNumbers: List<String>
        get() = prefs.getString(K_NUMBERS, "").orEmpty()
            .split("\n").map { it.trim() }.filter { it.isNotEmpty() }
        set(v) = prefs.edit { putString(K_NUMBERS, v.joinToString("\n")) }

    companion object {
        private const val FILE = "flowsync_secure_settings"
        private const val K_ENABLED = "enabled"
        private const val K_TG_ENABLED = "tg_enabled"
        private const val K_TG_TOKEN = "tg_token"
        private const val K_TG_CHAT = "tg_chat"
        private const val K_SMS_ENABLED = "sms_enabled"
        private const val K_NUMBERS = "numbers"

        @Volatile
        private var instance: SettingsStore? = null

        fun get(context: Context): SettingsStore =
            instance ?: synchronized(this) {
                instance ?: SettingsStore(open(context.applicationContext)).also { instance = it }
            }

        private fun open(ctx: Context): SharedPreferences {
            fun build(): SharedPreferences {
                val key = MasterKey.Builder(ctx)
                    .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                    .build()
                return EncryptedSharedPreferences.create(
                    ctx,
                    FILE,
                    key,
                    EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                    EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
                )
            }
            return try {
                build()
            } catch (e: Exception) {
                // Keystore key lost (e.g. after a restore) — start with fresh settings.
                ctx.deleteSharedPreferences(FILE)
                build()
            }
        }
    }
}

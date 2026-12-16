package com.flowsync.app.data

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/**
 * App settings and destination secrets, encrypted with a key from the Android Keystore.
 * Bot tokens never leave the phone except in the request to Telegram itself.
 */
class SettingsStore private constructor(private val prefs: SharedPreferences) {

    /** Global pause / resume. */
    var enabled: Boolean
        get() = prefs.getBoolean(K_ENABLED, true)
        set(v) = prefs.edit { putBoolean(K_ENABLED, v) }

    /** Keep a short preview of each message in Activity. Off by default. */
    var showPreview: Boolean
        get() = prefs.getBoolean(K_PREVIEW, false)
        set(v) = prefs.edit { putBoolean(K_PREVIEW, v) }

    /** Ask for the phone's screen lock when FlowSync opens. */
    var appLock: Boolean
        get() = prefs.getBoolean(K_APP_LOCK, false)
        set(v) = prefs.edit { putBoolean(K_APP_LOCK, v) }

    /** Don't send SMS forwards while the phone is roaming. */
    var blockSmsRoaming: Boolean
        get() = prefs.getBoolean(K_ROAMING, true)
        set(v) = prefs.edit { putBoolean(K_ROAMING, v) }

    /** First-run setup finished (or skipped). */
    var onboarded: Boolean
        get() = prefs.getBoolean(K_ONBOARDED, false)
        set(v) = prefs.edit { putBoolean(K_ONBOARDED, v) }

    /** Senders that are never forwarded. */
    var ignoredSenders: List<String>
        get() = prefs.getString(K_IGNORED, "").orEmpty().split("\n").map { it.trim() }.filter { it.isNotEmpty() }
        set(v) = prefs.edit { putString(K_IGNORED, v.joinToString("\n")) }

    /** Health alerts: where to send them (destination id), empty = off. */
    var healthDestinationId: String
        get() = prefs.getString(K_HEALTH_DEST, "").orEmpty()
        set(v) = prefs.edit { putString(K_HEALTH_DEST, v) }

    var dailyHeartbeat: Boolean
        get() = prefs.getBoolean(K_HEARTBEAT, false)
        set(v) = prefs.edit { putBoolean(K_HEARTBEAT, v) }

    var lastHeartbeatDay: String
        get() = prefs.getString(K_HEARTBEAT_DAY, "").orEmpty()
        set(v) = prefs.edit { putString(K_HEARTBEAT_DAY, v) }

    fun lastAlertAt(key: String): Long = prefs.getLong(K_ALERT + key, 0L)
    fun setLastAlertAt(key: String, time: Long) = prefs.edit { putLong(K_ALERT + key, time) }

    /** Keep a small foreground service running so the phone can't stop FlowSync. */
    var alwaysOn: Boolean
        get() = prefs.getBoolean(K_ALWAYS_ON, false)
        set(v) = prefs.edit { putBoolean(K_ALWAYS_ON, v) }

    /** Time of the last inbox scan for missed SMS; 0 = never. */
    var lastInboxScan: Long
        get() = prefs.getLong(K_INBOX_SCAN, 0L)
        set(v) = prefs.edit { putLong(K_INBOX_SCAN, v) }

    /** SIM subscription id → slot, learned from live SMS (so no phone-state permission is needed). */
    fun simSlotFor(subId: Int): Int = if (subId < 0) -1 else prefs.getInt(K_SIM + subId, -1)
    fun rememberSimSlot(subId: Int, slot: Int) {
        if (subId >= 0 && slot >= 0 && simSlotFor(subId) != slot) prefs.edit { putInt(K_SIM + subId, slot) }
    }

    /** Show contact names instead of numbers (needs contacts permission). */
    var showContactNames: Boolean
        get() = prefs.getBoolean(K_CONTACT_NAMES, false)
        set(v) = prefs.edit { putBoolean(K_CONTACT_NAMES, v) }

    // ---- Ledger ----
    var ledgerEnabled: Boolean
        get() = prefs.getBoolean(K_LEDGER, false)
        set(v) = prefs.edit { putBoolean(K_LEDGER, v) }

    /** Senders whose SMS are read into the ledger. */
    var ledgerSenders: List<String>
        get() = prefs.getString(K_LEDGER_SENDERS, null)?.split("\n")?.map { it.trim() }?.filter { it.isNotEmpty() }
            ?: listOf("bKash", "NAGAD", "16216", "upay", "FlexiLoad")
        set(v) = prefs.edit { putString(K_LEDGER_SENDERS, v.joinToString("\n")) }

    /** Google Apps Script web app URL; empty = off. */
    var ledgerSheetUrl: String
        get() = prefs.getString(K_SHEET_URL, "").orEmpty()
        set(v) = prefs.edit { putString(K_SHEET_URL, v) }

    var ledgerSheetSecret: String
        get() = prefs.getString(K_SHEET_SECRET, "").orEmpty()
        set(v) = prefs.edit { putString(K_SHEET_SECRET, v) }

    /** Destination for the daily ledger summary; empty = off. */
    var ledgerSummaryDest: String
        get() = prefs.getString(K_SUMMARY_DEST, "").orEmpty()
        set(v) = prefs.edit { putString(K_SUMMARY_DEST, v) }

    /** Hour of day (0–23) to send the summary. */
    var ledgerSummaryHour: Int
        get() = prefs.getInt(K_SUMMARY_HOUR, 21)
        set(v) = prefs.edit { putInt(K_SUMMARY_HOUR, v) }

    var ledgerLastSummaryDay: String
        get() = prefs.getString(K_SUMMARY_DAY, "").orEmpty()
        set(v) = prefs.edit { putString(K_SUMMARY_DAY, v) }

    // ---- PC / Web sync ----
    var webSyncKey: String
        get() = prefs.getString(K_WEB_KEY, "").orEmpty()
        set(v) = prefs.edit { putString(K_WEB_KEY, v) }

    var migratedV2: Boolean
        get() = prefs.getBoolean(K_MIGRATED_V2, false)
        set(v) = prefs.edit { putBoolean(K_MIGRATED_V2, v) }

    fun secret(destinationId: String): String = prefs.getString(K_SECRET + destinationId, "").orEmpty()

    fun setSecret(destinationId: String, value: String) = prefs.edit { putString(K_SECRET + destinationId, value) }

    fun removeSecret(destinationId: String) = prefs.edit { remove(K_SECRET + destinationId) }

    // ---- Settings from version 0.1, read once by LegacyMigration ----
    val legacyTelegramEnabled: Boolean get() = prefs.getBoolean("tg_enabled", true)
    val legacyTelegramToken: String get() = prefs.getString("tg_token", "").orEmpty()
    val legacyTelegramChatId: String get() = prefs.getString("tg_chat", "").orEmpty()
    val legacySmsEnabled: Boolean get() = prefs.getBoolean("sms_enabled", false)
    val legacyPhoneNumbers: List<String>
        get() = prefs.getString("numbers", "").orEmpty()
            .split("\n").map { it.trim() }.filter { it.isNotEmpty() }

    fun clearLegacy() = prefs.edit {
        remove("tg_enabled"); remove("tg_token"); remove("tg_chat"); remove("sms_enabled"); remove("numbers")
    }

    companion object {
        private const val FILE = "flowsync_secure_settings"
        private const val K_ENABLED = "enabled"
        private const val K_PREVIEW = "show_preview"
        private const val K_MIGRATED_V2 = "migrated_v2"
        private const val K_APP_LOCK = "app_lock"
        private const val K_ROAMING = "block_sms_roaming"
        private const val K_ONBOARDED = "onboarded"
        private const val K_ALWAYS_ON = "always_on"
        private const val K_SIM = "sim_slot_"
        private const val K_CONTACT_NAMES = "contact_names"
        private const val K_LEDGER = "ledger_on"
        private const val K_LEDGER_SENDERS = "ledger_senders"
        private const val K_SHEET_URL = "sheet_url"
        private const val K_SHEET_SECRET = "sheet_secret"
        private const val K_SUMMARY_DEST = "summary_dest"
        private const val K_SUMMARY_HOUR = "summary_hour"
        private const val K_SUMMARY_DAY = "summary_day"
        private const val K_WEB_KEY = "web_key"
        private const val K_INBOX_SCAN = "inbox_scan"
        private const val K_IGNORED = "ignored_senders"
        private const val K_HEALTH_DEST = "health_dest"
        private const val K_HEARTBEAT = "daily_heartbeat"
        private const val K_HEARTBEAT_DAY = "heartbeat_day"
        private const val K_ALERT = "alert_"
        private const val K_SECRET = "secret_"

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
                ctx.deleteSharedPreferences(FILE)
                build()
            }
        }
    }
}

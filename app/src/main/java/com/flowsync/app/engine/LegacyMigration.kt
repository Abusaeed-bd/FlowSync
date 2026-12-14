package com.flowsync.app.engine

import android.content.Context
import com.flowsync.app.data.AppDatabase
import com.flowsync.app.data.DestType
import com.flowsync.app.data.DestinationEntity
import com.flowsync.app.data.Logic
import com.flowsync.app.data.RuleActionEntity
import com.flowsync.app.data.RuleEntity
import com.flowsync.app.data.SettingsStore
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID

/**
 * Turns the single Telegram chat and phone list from version 0.1 into destinations plus an
 * "All messages" rule, so forwarding keeps working right after the update.
 */
object LegacyMigration {
    private val lock = Mutex()

    suspend fun ensure(context: Context) {
        val settings = SettingsStore.get(context)
        if (settings.migratedV2) return
        lock.withLock {
            if (settings.migratedV2) return
            val db = AppDatabase.get(context)
            val now = System.currentTimeMillis()
            val destinationIds = mutableListOf<String>()

            val token = settings.legacyTelegramToken
            val chat = settings.legacyTelegramChatId
            if (token.isNotBlank() && chat.isNotBlank()) {
                val id = UUID.randomUUID().toString()
                db.destinationDao().upsert(
                    DestinationEntity(id, "Telegram", DestType.TELEGRAM, settings.legacyTelegramEnabled, chat, now, now, null)
                )
                settings.setSecret(id, token)
                destinationIds += id
            }
            settings.legacyPhoneNumbers.forEachIndexed { i, number ->
                val id = UUID.randomUUID().toString()
                db.destinationDao().upsert(
                    DestinationEntity(id, number, DestType.SMS, settings.legacySmsEnabled, number, now + i + 1, now + i + 1, null)
                )
                destinationIds += id
            }

            if (destinationIds.isNotEmpty()) {
                val ruleId = UUID.randomUUID().toString()
                db.ruleDao().save(
                    RuleEntity(ruleId, "All messages", enabled = true, priority = 100, logic = Logic.AND, createdAt = now, updatedAt = now),
                    conditions = emptyList(),
                    actions = destinationIds.mapIndexed { i, d -> RuleActionEntity(UUID.randomUUID().toString(), ruleId, d, i) },
                )
            }
            settings.clearLegacy()
            settings.migratedV2 = true
        }
    }
}

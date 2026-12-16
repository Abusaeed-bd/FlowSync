package com.flowsync.app.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Upsert
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

object Field {
    const val SENDER = "SENDER"
    const val BODY = "BODY"
}

object Op {
    const val EQUALS = "EQUALS"
    const val CONTAINS = "CONTAINS"
    const val NOT_CONTAINS = "NOT_CONTAINS"
    const val STARTS_WITH = "STARTS_WITH"
    const val ENDS_WITH = "ENDS_WITH"
    const val REGEX = "REGEX"
    val ALL = listOf(CONTAINS, NOT_CONTAINS, EQUALS, STARTS_WITH, ENDS_WITH, REGEX)
}

object Logic {
    const val AND = "AND"
    const val OR = "OR"
}

object DestType {
    const val TELEGRAM = "TELEGRAM"
    const val SMS = "SMS"
    const val WEBHOOK = "WEBHOOK"
    const val EMAIL = "EMAIL"
    val ALL = listOf(TELEGRAM, SMS, EMAIL, WEBHOOK)
}

object Trigger {
    const val SMS = "SMS"
    /** SMS the user sent from this phone (read from the Sent box). */
    const val SMS_OUT = "SMS_OUT"
    const val NOTIFICATION = "NOTIFICATION"
}

object JobStatus {
    const val QUEUED = "QUEUED"
    const val RETRYING = "RETRYING"
    const val SENT = "SENT"
    const val DELIVERED = "DELIVERED"
    const val FAILED = "FAILED"
    const val SKIPPED = "SKIPPED"
}

@Entity(tableName = "rules")
data class RuleEntity(
    @PrimaryKey val id: String,
    val name: String,
    val enabled: Boolean,
    val priority: Int,
    val logic: String,
    val createdAt: Long,
    val updatedAt: Long,
    /** JSON from RuleOptions: trigger, SIM filter, apps, schedule. Null = defaults. */
    val options: String? = null,
)

@Entity(tableName = "rule_conditions", indices = [Index("ruleId")])
data class ConditionEntity(
    @PrimaryKey val id: String,
    val ruleId: String,
    val field: String,
    val operator: String,
    val value: String,
    val caseSensitive: Boolean,
    val position: Int,
)

/** target = Telegram chat ID, phone number, or webhook URL. Secrets (bot token) live in SettingsStore. */
@Entity(tableName = "destinations")
data class DestinationEntity(
    @PrimaryKey val id: String,
    val name: String,
    val type: String,
    val enabled: Boolean,
    val target: String,
    val createdAt: Long,
    val updatedAt: Long,
    val verifiedAt: Long?,
    /** JSON from DestConfig: message template, email server. Null = defaults. */
    val config: String? = null,
)

@Entity(tableName = "rule_actions", indices = [Index("ruleId"), Index("destinationId")])
data class RuleActionEntity(
    @PrimaryKey val id: String,
    val ruleId: String,
    val destinationId: String,
    val position: Int,
)

/** Short-lived event metadata, used only to drop duplicate deliveries of the same SMS. */
@Entity(tableName = "events", indices = [Index("fingerprint")])
data class EventEntity(
    @PrimaryKey val id: String,
    val fingerprint: String,
    val receivedAt: Long,
)

/**
 * One delivery of one message to one destination. Names are copied so history stays readable
 * after a rule or destination is deleted. [payload] holds the message only until it is delivered.
 */
@Entity(tableName = "jobs", indices = [Index("status"), Index("createdAt")])
data class JobEntity(
    @PrimaryKey val id: String,
    val eventId: String,
    val ruleId: String?,
    val ruleName: String,
    val destinationId: String?,
    val destinationName: String,
    val destinationType: String,
    val sender: String,
    val preview: String?,
    val payload: String?,
    val eventTime: Long,
    val subId: Int,
    val slot: Int,
    val status: String,
    val attempts: Int,
    val lastError: String?,
    val createdAt: Long,
    val updatedAt: Long,
    /** SMS or NOTIFICATION. Null for rows from version 0.2 (SMS). */
    val source: String? = null,
    /** Set when this job is the backup delivery of another job. */
    val parentJobId: String? = null,
)

/** One money movement read from a bKash / Nagad / Rocket / Upay / FlexiLoad style SMS. */
@Entity(tableName = "ledger", indices = [Index("time")])
data class LedgerEntity(
    @PrimaryKey val id: String,
    val time: Long,
    val provider: String,
    val kind: String,
    val amount: Double,
    val fee: Double?,
    val balance: Double?,
    val trxId: String?,
    val counterparty: String?,
    val fingerprint: String,
)

@Dao
interface LedgerDao {
    @Insert
    suspend fun insert(row: LedgerEntity)

    @Query("SELECT COUNT(*) FROM ledger WHERE fingerprint = :fingerprint")
    suspend fun countFingerprint(fingerprint: String): Int

    @Query("SELECT * FROM ledger WHERE time >= :since ORDER BY time DESC")
    fun observeSince(since: Long): Flow<List<LedgerEntity>>

    @Query("SELECT * FROM ledger WHERE time >= :since ORDER BY time DESC")
    suspend fun since(since: Long): List<LedgerEntity>

    @Query("SELECT * FROM ledger WHERE id = :id")
    suspend fun get(id: String): LedgerEntity?

    @Query("DELETE FROM ledger")
    suspend fun clear()
}

@Dao
abstract class RuleDao {
    @Query("SELECT * FROM rules ORDER BY priority ASC, createdAt ASC")
    abstract fun observeAll(): Flow<List<RuleEntity>>

    @Query("SELECT * FROM rule_conditions ORDER BY position ASC")
    abstract fun observeAllConditions(): Flow<List<ConditionEntity>>

    @Query("SELECT * FROM rule_actions ORDER BY position ASC")
    abstract fun observeAllActions(): Flow<List<RuleActionEntity>>

    @Query("SELECT COUNT(*) FROM rules WHERE enabled = 1")
    abstract fun observeActiveCount(): Flow<Int>

    @Query("SELECT * FROM rules WHERE enabled = 1 ORDER BY priority ASC, createdAt ASC")
    abstract suspend fun enabledRules(): List<RuleEntity>

    @Query("SELECT * FROM rules WHERE id = :id")
    abstract suspend fun get(id: String): RuleEntity?

    @Query("SELECT * FROM rules ORDER BY priority ASC, createdAt ASC")
    abstract suspend fun allRules(): List<RuleEntity>

    @Query("SELECT * FROM rule_conditions ORDER BY position ASC")
    abstract suspend fun allConditions(): List<ConditionEntity>

    @Query("SELECT * FROM rule_actions ORDER BY position ASC")
    abstract suspend fun allActions(): List<RuleActionEntity>

    @Query("DELETE FROM rules")
    abstract suspend fun deleteAllRules()

    @Query("DELETE FROM rule_conditions")
    abstract suspend fun deleteAllConditions()

    @Query("DELETE FROM rule_actions")
    abstract suspend fun deleteAllActions()

    @Query("SELECT * FROM rule_conditions WHERE ruleId = :ruleId ORDER BY position ASC")
    abstract suspend fun conditions(ruleId: String): List<ConditionEntity>

    @Query("SELECT * FROM rule_actions WHERE ruleId = :ruleId ORDER BY position ASC")
    abstract suspend fun actions(ruleId: String): List<RuleActionEntity>

    @Query("UPDATE rules SET enabled = :enabled, updatedAt = :now WHERE id = :id")
    abstract suspend fun setEnabled(id: String, enabled: Boolean, now: Long)

    @Upsert
    abstract suspend fun upsertRule(rule: RuleEntity)

    @Insert
    abstract suspend fun insertConditions(items: List<ConditionEntity>)

    @Insert
    abstract suspend fun insertActions(items: List<RuleActionEntity>)

    @Query("DELETE FROM rule_conditions WHERE ruleId = :ruleId")
    abstract suspend fun deleteConditions(ruleId: String)

    @Query("DELETE FROM rule_actions WHERE ruleId = :ruleId")
    abstract suspend fun deleteActions(ruleId: String)

    @Query("DELETE FROM rules WHERE id = :id")
    abstract suspend fun deleteRuleRow(id: String)

    @Transaction
    open suspend fun save(rule: RuleEntity, conditions: List<ConditionEntity>, actions: List<RuleActionEntity>) {
        upsertRule(rule)
        deleteConditions(rule.id)
        deleteActions(rule.id)
        insertConditions(conditions)
        insertActions(actions)
    }

    @Transaction
    open suspend fun delete(id: String) {
        deleteConditions(id)
        deleteActions(id)
        deleteRuleRow(id)
    }
}

@Dao
abstract class DestinationDao {
    @Query("SELECT * FROM destinations ORDER BY createdAt ASC")
    abstract fun observeAll(): Flow<List<DestinationEntity>>

    @Query("SELECT * FROM destinations WHERE id = :id")
    abstract suspend fun get(id: String): DestinationEntity?

    @Query("SELECT * FROM destinations ORDER BY createdAt ASC")
    abstract suspend fun all(): List<DestinationEntity>

    @Query("DELETE FROM destinations")
    abstract suspend fun deleteAll()

    @Upsert
    abstract suspend fun upsert(destination: DestinationEntity)

    @Query("UPDATE destinations SET target = :target, updatedAt = :now WHERE id = :id")
    abstract suspend fun updateTarget(id: String, target: String, now: Long)

    @Query("UPDATE destinations SET verifiedAt = :now WHERE id = :id")
    abstract suspend fun markVerified(id: String, now: Long)

    @Query("SELECT COUNT(DISTINCT ruleId) FROM rule_actions WHERE destinationId = :id")
    abstract suspend fun rulesUsing(id: String): Int

    @Query("DELETE FROM rule_actions WHERE destinationId = :id")
    abstract suspend fun deleteActionsFor(id: String)

    @Query("DELETE FROM destinations WHERE id = :id")
    abstract suspend fun deleteRow(id: String)

    @Transaction
    open suspend fun delete(id: String) {
        deleteActionsFor(id)
        deleteRow(id)
    }
}

@Dao
interface EventDao {
    @Insert
    suspend fun insert(event: EventEntity)

    @Query("SELECT COUNT(*) FROM events WHERE fingerprint = :fingerprint AND receivedAt > :since")
    suspend fun countRecent(fingerprint: String, since: Long): Int

    @Query("SELECT COUNT(*) FROM events WHERE fingerprint = :fingerprint AND receivedAt BETWEEN :from AND :to")
    suspend fun countBetween(fingerprint: String, from: Long, to: Long): Int

    @Query("DELETE FROM events WHERE receivedAt < :before")
    suspend fun deleteOlderThan(before: Long)
}

@Dao
interface JobDao {
    @Insert
    suspend fun insertAll(items: List<JobEntity>)

    @Query("SELECT * FROM jobs WHERE id = :id")
    suspend fun get(id: String): JobEntity?

    @Query("SELECT * FROM jobs ORDER BY createdAt DESC LIMIT 500")
    fun observe(): Flow<List<JobEntity>>

    @Query("SELECT * FROM jobs ORDER BY createdAt DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<JobEntity>>

    @Query("SELECT COUNT(*) FROM jobs WHERE status IN ('SENT', 'DELIVERED') AND createdAt >= :since")
    fun observeSentCount(since: Long): Flow<Int>

    @Query("SELECT COUNT(*) FROM jobs WHERE status = 'FAILED' AND updatedAt >= :since")
    suspend fun failedSince(since: Long): Int

    @Query("UPDATE jobs SET status = 'DELIVERED', updatedAt = :now WHERE id = :id AND status = 'SENT'")
    suspend fun markDelivered(id: String, now: Long)

    @Query("UPDATE jobs SET status = :status, attempts = :attempts, lastError = :error, updatedAt = :now WHERE id = :id")
    suspend fun update(id: String, status: String, attempts: Int, error: String?, now: Long)

    @Query("UPDATE jobs SET status = 'SENT', attempts = :attempts, lastError = NULL, payload = NULL, updatedAt = :now WHERE id = :id")
    suspend fun markSent(id: String, attempts: Int, now: Long)

    @Query("UPDATE jobs SET status = 'QUEUED', attempts = 0, lastError = NULL, updatedAt = :now WHERE id = :id")
    suspend fun resetForRetry(id: String, now: Long)

    @Query("SELECT COUNT(*) FROM jobs WHERE status = :status AND createdAt >= :since")
    fun observeCount(status: String, since: Long): Flow<Int>

    @Query("DELETE FROM jobs")
    suspend fun clear()

    @Query("DELETE FROM jobs WHERE createdAt < :before")
    suspend fun deleteOlderThan(before: Long)
}

@Database(
    entities = [
        RuleEntity::class, ConditionEntity::class, DestinationEntity::class,
        RuleActionEntity::class, EventEntity::class, JobEntity::class, LedgerEntity::class,
    ],
    version = 5,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun ruleDao(): RuleDao
    abstract fun destinationDao(): DestinationDao
    abstract fun eventDao(): EventDao
    abstract fun jobDao(): JobDao
    abstract fun ledgerDao(): LedgerDao

    companion object {
        @Volatile
        private var instance: AppDatabase? = null

        /** 0.2 → 0.3: new nullable columns only, so every rule and destination is kept. */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE rules ADD COLUMN options TEXT")
                db.execSQL("ALTER TABLE destinations ADD COLUMN config TEXT")
                db.execSQL("ALTER TABLE jobs ADD COLUMN source TEXT")
            }
        }

        /** 0.3 → 0.4: one nullable column for backup deliveries. */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE jobs ADD COLUMN parentJobId TEXT")
            }
        }

        /** 0.5 → 0.6: new ledger table (written to match what Room generates for LedgerEntity). */
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `ledger` (`id` TEXT NOT NULL, `time` INTEGER NOT NULL, " +
                        "`provider` TEXT NOT NULL, `kind` TEXT NOT NULL, `amount` REAL NOT NULL, `fee` REAL, " +
                        "`balance` REAL, `trxId` TEXT, `counterparty` TEXT, `fingerprint` TEXT NOT NULL, PRIMARY KEY(`id`))"
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_ledger_time` ON `ledger` (`time`)")
            }
        }

        fun get(context: Context): AppDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "flowsync.db",
                )
                    // Version 1 only held the old activity log; settings are carried over by LegacyMigration.
                    .fallbackToDestructiveMigrationFrom(1)
                    .addMigrations(MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5)
                    .build()
                    .also { instance = it }
            }
    }
}

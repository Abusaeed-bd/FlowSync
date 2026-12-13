package com.flowsync.app.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

object LogStatus {
    const val PENDING = "PENDING"
    const val RETRYING = "RETRYING"
    const val SENT = "SENT"
    const val FAILED = "FAILED"
    const val SKIPPED = "SKIPPED"
}

@Entity(tableName = "logs")
data class LogEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val time: Long,
    val sender: String,
    val body: String,
    val channel: String,
    val target: String,
    val status: String,
    val error: String? = null,
    val attempts: Int = 0,
)

@Dao
interface LogDao {
    @Insert
    suspend fun insert(entry: LogEntry): Long

    @Query("UPDATE logs SET status = :status, error = :error, attempts = :attempts WHERE id = :id")
    suspend fun update(id: Long, status: String, error: String?, attempts: Int)

    @Query("SELECT * FROM logs ORDER BY time DESC, id DESC LIMIT 500")
    fun observe(): Flow<List<LogEntry>>

    @Query("DELETE FROM logs")
    suspend fun clear()

    @Query("DELETE FROM logs WHERE time < :before")
    suspend fun deleteOlderThan(before: Long)
}

@Database(entities = [LogEntry::class], version = 1, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun logDao(): LogDao

    companion object {
        @Volatile
        private var instance: AppDatabase? = null

        fun get(context: Context): AppDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "flowsync.db",
                ).build().also { instance = it }
            }
    }
}

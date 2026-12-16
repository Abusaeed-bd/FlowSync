package com.flowsync.app.ledger

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.flowsync.app.R
import com.flowsync.app.data.AppDatabase
import com.flowsync.app.data.LedgerEntity
import com.flowsync.app.data.SettingsStore
import com.flowsync.app.data.UiPrefs
import com.flowsync.app.forward.ActionRunner
import com.flowsync.app.forward.OutgoingMessage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit

object Ledger {

    /** Called for every new (non-duplicate) incoming SMS. */
    suspend fun record(context: Context, sender: String, body: String, time: Long, fingerprint: String) {
        val settings = SettingsStore.get(context)
        if (!settings.ledgerEnabled || !LedgerParser.isLedgerSender(sender, settings.ledgerSenders)) return
        val parsed = LedgerParser.parse(sender, body) ?: return
        val dao = AppDatabase.get(context).ledgerDao()
        if (dao.countFingerprint(fingerprint) > 0) return
        val row = LedgerEntity(
            id = UUID.randomUUID().toString(),
            time = time,
            provider = parsed.provider,
            kind = parsed.kind,
            amount = parsed.amount,
            fee = parsed.fee,
            balance = parsed.balance,
            trxId = parsed.trxId,
            counterparty = parsed.counterparty,
            fingerprint = fingerprint,
        )
        dao.insert(row)
        if (settings.ledgerSheetUrl.isNotBlank()) {
            val request = OneTimeWorkRequestBuilder<SheetWorker>()
                .setInputData(workDataOf("id" to row.id))
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
                .build()
            WorkManager.getInstance(context).enqueue(request)
        }
    }

    fun rowJson(row: LedgerEntity, secret: String): String = JSONObject().apply {
        put("secret", secret)
        put("time", SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(row.time)))
        put("provider", row.provider)
        put("kind", row.kind)
        put("amount", row.amount)
        put("fee", row.fee ?: JSONObject.NULL)
        put("balance", row.balance ?: JSONObject.NULL)
        put("trxId", row.trxId ?: "")
        put("counterparty", row.counterparty ?: "")
    }.toString()

    /**
     * Posts to a Google Apps Script web app. Apps Script runs doPost and then answers with a
     * redirect, so 2xx and 3xx both mean the row was written.
     */
    suspend fun postToSheet(url: String, json: String): Boolean? = withContext(Dispatchers.IO) {
        var conn: HttpURLConnection? = null
        try {
            val u = URL(url.trim())
            if (u.protocol != "https") return@withContext false
            conn = (u.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                instanceFollowRedirects = false
                connectTimeout = 15_000
                readTimeout = 30_000
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            }
            conn.outputStream.use { it.write(json.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            when {
                code in 200..399 -> true
                code == 429 || code >= 500 -> null // try again later
                else -> false
            }
        } catch (e: IOException) {
            null
        } catch (e: Exception) {
            false
        } finally {
            conn?.disconnect()
        }
    }

    data class Summary(val count: Int, val byKind: Map<String, Double>, val lastBalance: Map<String, Double>)

    fun summarize(rows: List<LedgerEntity>): Summary {
        val byKind = rows.groupBy { it.kind }.mapValues { (_, r) -> r.sumOf { it.amount } }
        val lastBalance = rows.sortedBy { it.time }.filter { it.balance != null }
            .associate { it.provider to it.balance!! }
        return Summary(rows.size, byKind, lastBalance)
    }

    fun startOfToday(): Long = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    fun money(v: Double): String = "৳" + String.format(Locale.US, "%,.2f", v)

    fun scheduleSummary(context: Context) {
        val wm = WorkManager.getInstance(context)
        if (SettingsStore.get(context).ledgerSummaryDest.isBlank()) {
            wm.cancelUniqueWork(SUMMARY_WORK)
            return
        }
        val request = PeriodicWorkRequestBuilder<SummaryWorker>(1, TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        wm.enqueueUniquePeriodicWork(SUMMARY_WORK, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    private const val SUMMARY_WORK = "flowsync-ledger-summary"
}

/** Sends one ledger row to Google Sheets, retrying when offline. */
class SheetWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val id = inputData.getString("id") ?: return Result.failure()
        val settings = SettingsStore.get(applicationContext)
        val url = settings.ledgerSheetUrl
        if (url.isBlank()) return Result.success()
        val row = AppDatabase.get(applicationContext).ledgerDao().get(id) ?: return Result.success()
        return when (Ledger.postToSheet(url, Ledger.rowJson(row, settings.ledgerSheetSecret))) {
            true -> Result.success()
            null -> if (runAttemptCount < 8) Result.retry() else Result.failure()
            false -> Result.failure()
        }
    }
}

/** Once a day, at the chosen hour, sends "today's totals" to the chosen destination. */
class SummaryWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val ctx = applicationContext
        val settings = SettingsStore.get(ctx)
        val destId = settings.ledgerSummaryDest
        if (destId.isBlank() || !settings.ledgerEnabled) return Result.success()
        val now = Calendar.getInstance()
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(now.time)
        if (now.get(Calendar.HOUR_OF_DAY) < settings.ledgerSummaryHour || settings.ledgerLastSummaryDay == today) {
            return Result.success()
        }
        val db = AppDatabase.get(ctx)
        val dest = db.destinationDao().get(destId) ?: return Result.success()
        val text = UiPrefs.wrap(ctx)
        val s = Ledger.summarize(db.ledgerDao().since(Ledger.startOfToday()))
        val body = buildString {
            append(text.getString(R.string.ledger_summary_title, today)).append("\n\n")
            if (s.count == 0) append(text.getString(R.string.ledger_none_today)) else {
                s.byKind.forEach { (kind, total) -> append("• ").append(kindName(text, kind)).append(": ").append(Ledger.money(total)).append("\n") }
                if (s.lastBalance.isNotEmpty()) {
                    append("\n").append(text.getString(R.string.ledger_balances)).append("\n")
                    s.lastBalance.forEach { (p, b) -> append("• ").append(p).append(": ").append(Ledger.money(b)).append("\n") }
                }
                append("\n").append(text.getString(R.string.ledger_count, s.count))
            }
        }
        val result = ActionRunner.run(ctx, dest, OutgoingMessage(UUID.randomUUID().toString(), "FlowSync", body, System.currentTimeMillis(), -1, -1, "Ledger"))
        if (result == com.flowsync.app.forward.SendResult.Ok) settings.ledgerLastSummaryDay = today
        return Result.success()
    }
}

fun kindName(context: Context, kind: String): String = context.getString(
    when (kind) {
        Kind.CASH_IN -> R.string.kind_cash_in
        Kind.CASH_OUT -> R.string.kind_cash_out
        Kind.RECEIVED -> R.string.kind_received
        Kind.SENT -> R.string.kind_sent
        Kind.PAYMENT -> R.string.kind_payment
        Kind.RECHARGE -> R.string.kind_recharge
        else -> R.string.kind_other
    }
)

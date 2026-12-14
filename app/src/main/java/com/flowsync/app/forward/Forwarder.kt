package com.flowsync.app.forward

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.flowsync.app.data.AppDatabase
import com.flowsync.app.data.DestType
import com.flowsync.app.data.EventEntity
import com.flowsync.app.data.JobEntity
import com.flowsync.app.data.JobStatus
import com.flowsync.app.data.RuleOptions
import com.flowsync.app.data.SettingsStore
import com.flowsync.app.data.Trigger
import com.flowsync.app.engine.LegacyMigration
import com.flowsync.app.engine.RuleEvaluator
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.TimeUnit

data class IncomingSms(
    val sender: String,
    val body: String,
    val time: Long,
    val subId: Int,
    val slot: Int,
    /** Trigger.SMS, or Trigger.NOTIFICATION with [sender] = app name. */
    val source: String = Trigger.SMS,
    val packageName: String? = null,
)

/** Event pipeline: dedupe → match rules → create durable jobs → schedule delivery. */
object Forwarder {

    private const val JOB_RETENTION_MS = 30L * 24 * 60 * 60 * 1000
    private const val EVENT_RETENTION_MS = 3L * 24 * 60 * 60 * 1000
    private const val DEDUPE_WINDOW_MS = 90_000L
    private const val PREVIEW_LEN = 60

    /** Returns how many deliveries were queued. */
    suspend fun dispatch(context: Context, sms: IncomingSms): Int {
        LegacyMigration.ensure(context)
        val settings = SettingsStore.get(context)
        val db = AppDatabase.get(context)
        val now = System.currentTimeMillis()
        db.jobDao().deleteOlderThan(now - JOB_RETENTION_MS)
        db.eventDao().deleteOlderThan(now - EVENT_RETENTION_MS)

        val isSms = sms.source == Trigger.SMS
        val preview = if (settings.showPreview) sms.body.take(PREVIEW_LEN) else null

        if (!settings.enabled) {
            if (isSms) db.jobDao().insertAll(listOf(skipped(sms, preview, now, "Forwarding is paused")))
            return 0
        }

        // Rules for this kind of event, SIM and time of day.
        val candidates = db.ruleDao().enabledRules().filter { rule ->
            val o = RuleOptions.parse(rule.options)
            o.trigger == sms.source &&
                (isSms || sms.packageName in o.apps) &&
                (!isSms || o.sim < 0 || o.sim == sms.slot) &&
                o.inSchedule(now)
        }
        // Notifications that no rule asks for are ignored without a trace.
        if (!isSms && candidates.isEmpty()) return 0

        // Some phones deliver the same SMS twice; handle it only once.
        val fingerprint = sha256("${sms.source}|${sms.packageName}|${sms.sender}|${sms.body}|${sms.subId}")
        if (db.eventDao().countRecent(fingerprint, now - DEDUPE_WINDOW_MS) > 0) return 0
        val eventId = UUID.randomUUID().toString()
        db.eventDao().insert(EventEntity(eventId, fingerprint, now))

        val jobs = mutableListOf<JobEntity>()
        val usedDestinations = mutableSetOf<String>()
        for (rule in candidates) {
            val conditions = db.ruleDao().conditions(rule.id)
            if (!RuleEvaluator.matches(rule.logic, conditions, sms.sender, sms.body)) continue
            for (action in db.ruleDao().actions(rule.id)) {
                val dest = db.destinationDao().get(action.destinationId) ?: continue
                if (!dest.enabled) continue
                // Never send a message back to the number it came from.
                if (dest.type == DestType.SMS && RuleEvaluator.samePhone(dest.target, sms.sender)) continue
                // One delivery per destination, even if several rules point to it.
                if (!usedDestinations.add(dest.id)) continue
                jobs += JobEntity(
                    id = UUID.randomUUID().toString(),
                    eventId = eventId,
                    ruleId = rule.id,
                    ruleName = rule.name,
                    destinationId = dest.id,
                    destinationName = dest.name,
                    destinationType = dest.type,
                    sender = sms.sender,
                    preview = preview,
                    payload = sms.body,
                    eventTime = sms.time,
                    subId = sms.subId,
                    slot = sms.slot,
                    status = JobStatus.QUEUED,
                    attempts = 0,
                    lastError = null,
                    createdAt = now,
                    updatedAt = now,
                    source = sms.source,
                )
            }
        }

        if (jobs.isEmpty()) {
            if (isSms) db.jobDao().insertAll(listOf(skipped(sms, preview, now, "No rule matched")))
            return 0
        }
        db.jobDao().insertAll(jobs)
        jobs.forEach { enqueue(context, it.id, it.destinationType) }
        return jobs.size
    }

    /** Manual retry from the Activity screen. */
    suspend fun retry(context: Context, jobId: String) {
        val jobs = AppDatabase.get(context).jobDao()
        val job = jobs.get(jobId) ?: return
        jobs.resetForRetry(jobId, System.currentTimeMillis())
        enqueue(context, jobId, job.destinationType)
    }

    private fun enqueue(context: Context, jobId: String, type: String) {
        val request = OneTimeWorkRequestBuilder<SendWorker>()
            .setInputData(workDataOf(SendWorker.K_JOB to jobId))
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .apply {
                if (type != DestType.SMS) {
                    setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                }
            }
            .addTag("forward")
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork("job-$jobId", ExistingWorkPolicy.REPLACE, request)
    }

    private fun skipped(sms: IncomingSms, preview: String?, now: Long, reason: String) = JobEntity(
        id = UUID.randomUUID().toString(),
        eventId = "",
        ruleId = null,
        ruleName = "-",
        destinationId = null,
        destinationName = "-",
        destinationType = "-",
        sender = sms.sender,
        preview = preview,
        payload = null,
        eventTime = sms.time,
        subId = sms.subId,
        slot = sms.slot,
        status = JobStatus.SKIPPED,
        attempts = 0,
        lastError = reason,
        createdAt = now,
        updatedAt = now,
        source = sms.source,
    )

    private fun sha256(text: String): String =
        MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
}

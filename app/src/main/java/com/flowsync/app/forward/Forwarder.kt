package com.flowsync.app.forward

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.flowsync.app.data.AppDatabase
import com.flowsync.app.data.ContactFilter
import com.flowsync.app.engine.ContactsLookup
import com.flowsync.app.ledger.Ledger
import com.flowsync.app.data.DestConfig
import com.flowsync.app.data.DestinationEntity
import com.flowsync.app.data.DestType
import com.flowsync.app.data.EventEntity
import com.flowsync.app.data.JobEntity
import com.flowsync.app.data.JobStatus
import com.flowsync.app.data.RuleOptions
import com.flowsync.app.data.SettingsStore
import com.flowsync.app.data.Trigger
import com.flowsync.app.engine.LegacyMigration
import com.flowsync.app.engine.RuleEvaluator
import com.flowsync.app.engine.TextTools
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
    /** Found by the inbox scan rather than the live SMS broadcast. */
    val catchUp: Boolean = false,
)

/** Event pipeline: dedupe → match rules → create durable jobs → schedule delivery. */
object Forwarder {
    private val dedupeLock = Mutex()

    private const val JOB_RETENTION_MS = 30L * 24 * 60 * 60 * 1000
    private const val EVENT_RETENTION_MS = 3L * 24 * 60 * 60 * 1000
    /** Same sender + same text within ±10 minutes of the message time counts as one message. */
    private const val DEDUPE_WINDOW_MS = 10L * 60 * 1000
    private const val PREVIEW_LEN = 60

    /** Returns how many deliveries were queued. */
    suspend fun dispatch(context: Context, incoming: IncomingSms): Int {
        LegacyMigration.ensure(context)
        val settings = SettingsStore.get(context)
        // Inbox rows know the SIM's subscription id but not its slot; use what live SMS taught us.
        val sms = if (incoming.slot < 0 && incoming.subId >= 0) incoming.copy(slot = settings.simSlotFor(incoming.subId)) else incoming
        val db = AppDatabase.get(context)
        val now = System.currentTimeMillis()
        db.jobDao().deleteOlderThan(now - JOB_RETENTION_MS)
        db.eventDao().deleteOlderThan(now - EVENT_RETENTION_MS)

        val isSms = sms.source == Trigger.SMS
        val isNotification = sms.source == Trigger.NOTIFICATION

        // An SMS FlowSync itself sent (a forward) must never be forwarded again as "sent SMS".
        if (sms.source == Trigger.SMS_OUT &&
            db.eventDao().countBetween(ownFingerprint(sms.sender, sms.body), sms.time - DEDUPE_WINDOW_MS, sms.time + DEDUPE_WINDOW_MS) > 0
        ) return 0

        val preview = if (settings.showPreview) sms.body.take(PREVIEW_LEN) else null

        // Each message is handled once, whether it comes from the live broadcast (sometimes twice)
        // or later from the inbox scan. Events are keyed on content and dated by the message time.
        val fingerprint = fingerprintOf(sms)
        val eventId = UUID.randomUUID().toString()
        val duplicate = dedupeLock.withLock {
            val seen = db.eventDao().countBetween(fingerprint, sms.time - DEDUPE_WINDOW_MS, sms.time + DEDUPE_WINDOW_MS) > 0
            // Every SMS is recorded right away, even when paused or ignored, so a later scan won't send it.
            if (!seen && !isNotification) db.eventDao().insert(EventEntity(eventId, fingerprint, sms.time))
            seen
        }
        if (duplicate) return 0

        // Money SMS go into the ledger whatever the rules say.
        if (isSms) Ledger.record(context, sms.sender, sms.body, sms.time, fingerprint)

        // Contact name, looked up only when something needs it.
        var contactLooked = false
        var contactName: String? = null
        fun contact(): String? {
            if (!contactLooked) {
                contactLooked = true
                contactName = if (isNotification) null else ContactsLookup.nameFor(context, sms.sender)
            }
            return contactName
        }
        val shownSender = if (settings.showContactNames && !isNotification) contact()?.let { "$it (${sms.sender})" } ?: sms.sender else sms.sender

        if (!settings.enabled) {
            if (isSms) db.jobDao().insertAll(listOf(skipped(sms, preview, now, "Forwarding is paused")))
            return 0
        }

        if (settings.ignoredSenders.any { TextTools.matchesSender(sms.sender, it) }) {
            if (isSms) db.jobDao().insertAll(listOf(skipped(sms, preview, now, "Sender is on the ignore list")))
            return 0
        }

        // Rules for this kind of event, SIM and time of day.
        val candidates = db.ruleDao().enabledRules().filter { rule ->
            val o = RuleOptions.parse(rule.options)
            o.trigger == sms.source &&
                (!isNotification || sms.packageName in o.apps) &&
                (isNotification || o.sim < 0 || o.sim == sms.slot) &&
                o.inSchedule(sms.time) &&
                when (o.contacts) {
                    ContactFilter.IN -> contact() != null
                    ContactFilter.NOT_IN -> contact() == null
                    else -> true
                }
        }
        // Notifications that no rule asks for are ignored without a trace.
        if (!isSms && candidates.isEmpty()) return 0

        if (isNotification) db.eventDao().insert(EventEntity(eventId, fingerprint, sms.time))

        val jobs = mutableListOf<JobEntity>()
        val usedDestinations = mutableSetOf<String>()
        val online = hasInternet(context)
        for (rule in candidates) {
            val conditions = db.ruleDao().conditions(rule.id)
            if (!RuleEvaluator.matches(rule.logic, conditions, sms.sender, sms.body)) continue
            val options = RuleOptions.parse(rule.options)
            val payload = if (options.otpOnly) TextTools.extractOtp(sms.body)?.let { "OTP: $it" } ?: sms.body else sms.body
            for (action in db.ruleDao().actions(rule.id)) {
                val primary = db.destinationDao().get(action.destinationId) ?: continue
                if (!primary.enabled) continue
                // No internet right now: go straight to the backup destination, if one is set.
                val dest = if (!online && needsInternet(primary)) backupFor(context, primary) ?: primary else primary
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
                    sender = shownSender,
                    preview = preview,
                    payload = payload,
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

    /** Called when a delivery has failed for good: sends the same message to the backup destination once. */
    suspend fun fallback(context: Context, job: JobEntity, failed: DestinationEntity) {
        if (job.parentJobId != null || job.payload == null) return
        val backup = backupFor(context, failed) ?: return
        val now = System.currentTimeMillis()
        val copy = job.copy(
            id = UUID.randomUUID().toString(),
            destinationId = backup.id,
            destinationName = backup.name,
            destinationType = backup.type,
            status = JobStatus.QUEUED,
            attempts = 0,
            lastError = null,
            createdAt = now,
            updatedAt = now,
            parentJobId = job.id,
        )
        AppDatabase.get(context).jobDao().insertAll(listOf(copy))
        enqueue(context, copy.id, copy.destinationType)
    }

    private suspend fun backupFor(context: Context, dest: DestinationEntity): DestinationEntity? {
        val id = DestConfig.parse(dest.config).fallbackId
        if (id.isBlank() || id == dest.id) return null
        return AppDatabase.get(context).destinationDao().get(id)?.takeIf { it.enabled }
    }

    private fun needsInternet(dest: DestinationEntity) = dest.type != DestType.SMS

    private fun hasInternet(context: Context): Boolean =
        try {
            val cm = context.getSystemService(ConnectivityManager::class.java)
            val caps = cm.getNetworkCapabilities(cm.activeNetwork)
            caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        } catch (e: Exception) {
            true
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

    /** Marks an SMS that FlowSync sent, so the Sent-box scan can recognise it. */
    fun ownFingerprint(to: String, text: String): String {
        val digits = to.filter { it.isDigit() }
        return "own:" + sha256((if (digits.length >= 6) digits.takeLast(10) else to.trim().lowercase()) + "|" + text.trim())
    }

    fun fingerprintOf(sms: IncomingSms): String {
        val digits = sms.sender.filter { it.isDigit() }
        val sender = if (digits.length >= 6) digits.takeLast(10) else sms.sender.trim().lowercase()
        return sha256("${sms.source}|${sms.packageName.orEmpty()}|$sender|${sms.body.trim()}")
    }

    private fun sha256(text: String): String =
        MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
}

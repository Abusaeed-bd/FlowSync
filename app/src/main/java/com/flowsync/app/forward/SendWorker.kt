package com.flowsync.app.forward

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import com.flowsync.app.R
import com.flowsync.app.data.AppDatabase
import com.flowsync.app.data.JobStatus
import com.flowsync.app.data.Trigger

class SendWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val jobId = inputData.getString(K_JOB) ?: return Result.failure()
        val db = AppDatabase.get(applicationContext)
        val jobs = db.jobDao()
        val job = jobs.get(jobId) ?: return Result.failure()
        if (job.status == JobStatus.SENT) return Result.success()

        val dest = job.destinationId?.let { db.destinationDao().get(it) }
        if (dest == null) {
            jobs.update(jobId, JobStatus.FAILED, job.attempts, "Destination was deleted", now())
            return Result.failure()
        }
        val body = job.payload
        if (body == null) {
            jobs.update(jobId, JobStatus.FAILED, job.attempts, "Message is no longer stored", now())
            return Result.failure()
        }

        val attempt = job.attempts + 1
        val message = OutgoingMessage(
            job.id, job.sender, body, job.eventTime, job.slot, job.subId, job.ruleName,
            source = job.source ?: Trigger.SMS,
        )

        return when (val result = ActionRunner.run(applicationContext, dest, message, jobId = jobId)) {
            SendResult.Ok -> {
                jobs.markSent(jobId, attempt, now())
                Result.success()
            }
            is SendResult.Retry -> {
                if (attempt >= MAX_ATTEMPTS) {
                    jobs.update(jobId, JobStatus.FAILED, attempt, result.reason, now())
                    Forwarder.fallback(applicationContext, job, dest)
                    Result.failure()
                } else {
                    jobs.update(jobId, JobStatus.RETRYING, attempt, result.reason, now())
                    Result.retry()
                }
            }
            is SendResult.Fail -> {
                jobs.update(jobId, JobStatus.FAILED, attempt, result.reason, now())
                Forwarder.fallback(applicationContext, job, dest)
                Result.failure()
            }
            is SendResult.Migrated -> {
                jobs.update(jobId, JobStatus.FAILED, attempt, "Telegram group ID changed", now())
                Forwarder.fallback(applicationContext, job, dest)
                Result.failure()
            }
        }
    }

    private fun now() = System.currentTimeMillis()

    /** Only used on Android 11 and older, where fast (expedited) work shows a short notification. */
    override suspend fun getForegroundInfo(): ForegroundInfo {
        val ctx = applicationContext
        val manager = ctx.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, ctx.getString(R.string.notif_channel), NotificationManager.IMPORTANCE_LOW)
        )
        val notification = NotificationCompat.Builder(ctx, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_flow)
            .setContentTitle(ctx.getString(R.string.app_name))
            .setContentText(ctx.getString(R.string.notif_working))
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .build()
        return ForegroundInfo(NOTIFICATION_ID, notification)
    }

    companion object {
        const val K_JOB = "job_id"
        private const val MAX_ATTEMPTS = 5
        private const val CHANNEL_ID = "forwarding"
        private const val NOTIFICATION_ID = 1001
    }
}

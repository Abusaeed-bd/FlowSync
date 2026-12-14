package com.flowsync.app.sms

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.flowsync.app.data.AppDatabase
import com.flowsync.app.data.JobStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Records the phone network's "sent" and "delivered" reports for forwarded SMS. */
class SmsStatusReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val jobId = intent.getStringExtra(EXTRA_JOB) ?: return
        val ok = resultCode == Activity.RESULT_OK
        val code = resultCode
        val action = intent.action
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val jobs = AppDatabase.get(context.applicationContext).jobDao()
                val now = System.currentTimeMillis()
                when (action) {
                    ACTION_SENT -> if (!ok) {
                        val job = jobs.get(jobId)
                        if (job != null) jobs.update(jobId, JobStatus.FAILED, job.attempts, "SMS was not sent by the network (code $code)", now)
                    }
                    ACTION_DELIVERED -> if (ok) jobs.markDelivered(jobId, now)
                }
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_SENT = "com.flowsync.app.SMS_SENT"
        const val ACTION_DELIVERED = "com.flowsync.app.SMS_DELIVERED"
        const val EXTRA_JOB = "job_id"
    }
}

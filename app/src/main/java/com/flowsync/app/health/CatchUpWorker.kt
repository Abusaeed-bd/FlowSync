package com.flowsync.app.health

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.flowsync.app.forward.CatchUp
import java.util.concurrent.TimeUnit

/** Every 15 minutes (Android's minimum): look in the inbox for SMS the live signal missed. */
class CatchUpWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        CatchUp.scan(applicationContext)
        return Result.success()
    }

    companion object {
        private const val NAME = "flowsync-catchup"

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<CatchUpWorker>(15, TimeUnit.MINUTES).build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}

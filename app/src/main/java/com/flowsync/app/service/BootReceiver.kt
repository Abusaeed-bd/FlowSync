package com.flowsync.app.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.flowsync.app.forward.CatchUp
import com.flowsync.app.health.CatchUpWorker
import com.flowsync.app.health.HealthWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** After a restart or an app update: start always-on mode and check for SMS missed meanwhile. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val app = context.applicationContext
        AlwaysOnService.startIfEnabled(app)
        CatchUpWorker.schedule(app)
        HealthWorker.schedule(app)
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                CatchUp.scan(app)
            } finally {
                pending.finish()
            }
        }
    }
}

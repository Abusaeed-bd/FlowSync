package com.flowsync.app.forward

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import androidx.core.content.ContextCompat
import com.flowsync.app.data.AppDatabase
import com.flowsync.app.data.RuleOptions
import com.flowsync.app.data.SettingsStore
import com.flowsync.app.data.Trigger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Some phones stop FlowSync in the background, so the live "SMS received" signal never reaches it.
 * This reads recent messages from the inbox and sends any that were missed. Messages already
 * handled are recognised by Forwarder's duplicate check, so nothing is sent twice.
 */
object CatchUp {
    private val lock = Mutex()
    private const val OVERLAP_MS = 30L * 60 * 1000
    private const val MAX_AGE_MS = 48L * 60 * 60 * 1000
    private const val MAX_PER_SCAN = 100

    fun canRead(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED

    /** Returns how many missed messages were queued. */
    suspend fun scan(context: Context): Int = withContext(Dispatchers.IO) {
        if (!canRead(context)) return@withContext 0
        lock.withLock {
            val settings = SettingsStore.get(context)
            val now = System.currentTimeMillis()
            val last = settings.lastInboxScan
            if (last == 0L) {
                // First run: start from now, don't forward old history.
                settings.lastInboxScan = now
                return@withLock 0
            }
            val from = maxOf(last - OVERLAP_MS, now - MAX_AGE_MS)
            var queued = 0
            // Received SMS that the live signal missed, then SMS the user sent (for "sent SMS" rules).
            queued += scanBox(context, "content://sms/inbox", Trigger.SMS, from)
            if (hasSentRules(context)) queued += scanBox(context, "content://sms/sent", Trigger.SMS_OUT, from)
            settings.lastInboxScan = now
            queued
        }
    }

    private suspend fun hasSentRules(context: Context): Boolean =
        AppDatabase.get(context).ruleDao().enabledRules().any { RuleOptions.parse(it.options).trigger == Trigger.SMS_OUT }

    private suspend fun scanBox(context: Context, box: String, source: String, from: Long): Int {
        var queued = 0
        query(context, box, from)?.use { c ->
            val iAddress = c.getColumnIndex("address")
            val iBody = c.getColumnIndex("body")
            val iDate = c.getColumnIndex("date")
            val iSent = c.getColumnIndex("date_sent")
            val iSub = c.getColumnIndex("sub_id")
            var count = 0
            while (c.moveToNext() && count < MAX_PER_SCAN) {
                count++
                val address = if (iAddress >= 0) c.getString(iAddress) else null
                if (address.isNullOrBlank()) continue
                val body = if (iBody >= 0) c.getString(iBody).orEmpty() else ""
                val date = if (iDate >= 0) c.getLong(iDate) else 0L
                val sent = if (iSent >= 0) c.getLong(iSent) else 0L
                val sub = if (iSub >= 0) c.getInt(iSub) else -1
                queued += Forwarder.dispatch(
                    context.applicationContext,
                    IncomingSms(
                        sender = address,
                        body = body,
                        // The live SMS signal carries the network's send time, which the inbox keeps as date_sent.
                        time = if (source == Trigger.SMS && sent > 0) sent else date,
                        subId = sub,
                        slot = -1,
                        source = source,
                        catchUp = true,
                    ),
                )
            }
        }
        return queued
    }

    private fun query(context: Context, box: String, from: Long): Cursor? {
        val uri = Uri.parse(box)
        val selection = "date > ?"
        val args = arrayOf(from.toString())
        return try {
            context.contentResolver.query(uri, arrayOf("address", "body", "date", "date_sent", "sub_id"), selection, args, "date ASC")
        } catch (e: Exception) {
            // Some phones have no sub_id column.
            try {
                context.contentResolver.query(uri, arrayOf("address", "body", "date", "date_sent"), selection, args, "date ASC")
            } catch (e2: Exception) {
                null
            }
        }
    }
}

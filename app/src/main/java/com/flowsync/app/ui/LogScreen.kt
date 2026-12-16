@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.flowsync.app.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.flowsync.app.R
import com.flowsync.app.data.AppDatabase
import com.flowsync.app.data.JobEntity
import com.flowsync.app.data.JobStatus
import com.flowsync.app.data.SettingsStore
import com.flowsync.app.data.Trigger
import com.flowsync.app.forward.Forwarder
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val F_ALL = "ALL"
private const val F_PENDING = "PENDING"

@Composable
fun ActivityScreen() {
    val context = LocalContext.current
    val db = remember { AppDatabase.get(context) }
    val jobs by remember { db.jobDao().observe() }.collectAsState(initial = null)
    val scope = rememberCoroutineScope()
    var filter by rememberSaveable { mutableStateOf(F_ALL) }
    var confirmClear by remember { mutableStateOf(false) }

    val shown = jobs.orEmpty().filter {
        when (filter) {
            JobStatus.SENT -> it.status == JobStatus.SENT || it.status == JobStatus.DELIVERED
            JobStatus.FAILED -> it.status == JobStatus.FAILED
            F_PENDING -> it.status == JobStatus.QUEUED || it.status == JobStatus.RETRYING
            JobStatus.SKIPPED -> it.status == JobStatus.SKIPPED
            else -> true
        }
    }

    Column(Modifier.fillMaxSize()) {
        ScreenTitle(stringResource(R.string.tab_activity)) {
            if (!jobs.isNullOrEmpty()) {
                TextButton(onClick = { confirmClear = true }) { Text(stringResource(R.string.logs_clear)) }
            }
        }
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf(
                F_ALL to R.string.filter_all,
                JobStatus.SENT to R.string.status_sent,
                JobStatus.FAILED to R.string.status_failed,
                F_PENDING to R.string.status_pending,
                JobStatus.SKIPPED to R.string.status_skipped,
            ).forEach { (key, label) ->
                FilterChip(selected = filter == key, onClick = { filter = key }, label = { Text(stringResource(label)) })
            }
        }
        if (jobs != null && shown.isEmpty()) {
            EmptyState(stringResource(R.string.logs_empty))
        } else {
            LazyColumn(
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(shown, key = { it.id }) { job ->
                    JobItem(job, onRetry = { scope.launch { Forwarder.retry(context.applicationContext, job.id) } })
                }
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text(stringResource(R.string.logs_clear_title)) },
            text = { Text(stringResource(R.string.logs_clear_text)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmClear = false
                    scope.launch { db.jobDao().clear() }
                }) { Text(stringResource(R.string.logs_clear), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

private val timeFormat = SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault())

@Composable
private fun JobItem(job: JobEntity, onRetry: () -> Unit) {
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (job.destinationType == "-") job.sender
                else destTypeLabel(job.destinationType) + " → " + job.destinationName,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            StatusChip(job.status)
        }
        if (job.destinationType != "-") {
            Text(job.sender, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Hint(stringResource(R.string.logs_rule, job.ruleName))
        }
        job.preview?.let {
            Text(it + if (it.length >= 60) "…" else "", style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Hint(
            timeFormat.format(Date(job.createdAt)) +
                if (job.attempts > 1) "  ·  " + stringResource(R.string.logs_attempts, job.attempts) else "",
        )
        job.lastError?.let {
            Hint(it, color = if (job.status == JobStatus.FAILED) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (job.status == JobStatus.FAILED && job.payload != null && job.destinationId != null) {
            FilledTonalButton(onClick = onRetry) { Text(stringResource(R.string.logs_retry)) }
        }
        // Only for messages that weren't forwarded anyway, and only after asking: one wrong tap
        // here would stop an important sender for good.
        val alreadyIgnored = job.lastError == "Sender is on the ignore list"
        if (job.status == JobStatus.SKIPPED && !alreadyIgnored && job.source != Trigger.NOTIFICATION && job.sender.isNotBlank()) {
            val context = LocalContext.current
            val added = stringResource(R.string.ignore_added, job.sender)
            var confirm by remember { mutableStateOf(false) }
            TextButton(onClick = { confirm = true }) { Text(stringResource(R.string.ignore_sender)) }
            if (confirm) {
                AlertDialog(
                    onDismissRequest = { confirm = false },
                    title = { Text(stringResource(R.string.ignore_confirm_title)) },
                    text = { Text(stringResource(R.string.ignore_confirm_text, job.sender)) },
                    confirmButton = {
                        TextButton(onClick = {
                            confirm = false
                            val settings = SettingsStore.get(context)
                            if (settings.ignoredSenders.none { it.equals(job.sender, ignoreCase = true) }) {
                                settings.ignoredSenders = settings.ignoredSenders + job.sender
                            }
                            android.widget.Toast.makeText(context, added, android.widget.Toast.LENGTH_SHORT).show()
                        }) { Text(stringResource(R.string.ignore_sender)) }
                    },
                    dismissButton = { TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.cancel)) } },
                )
            }
        }
    }
}

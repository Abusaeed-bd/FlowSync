package com.flowsync.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.flowsync.app.R
import com.flowsync.app.data.AppDatabase
import com.flowsync.app.data.LogEntry
import com.flowsync.app.data.LogStatus
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun LogScreen() {
    val context = LocalContext.current
    val dao = remember { AppDatabase.get(context).logDao() }
    val flow = remember { dao.observe() }
    val logs by flow.collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 20.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(R.string.tab_logs),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            if (logs.isNotEmpty()) {
                TextButton(onClick = { scope.launch { dao.clear() } }) {
                    Text(stringResource(R.string.logs_clear))
                }
            }
        }
        if (logs.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                Text(
                    stringResource(R.string.logs_empty),
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(logs, key = { it.id }) { LogItem(it) }
            }
        }
    }
}

private val timeFormat = SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault())

@Composable
private fun LogItem(entry: LogEntry) {
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (entry.channel == "-") entry.sender else "${channelName(entry.channel)} → ${entry.target}",
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            StatusChip(entry.status)
        }
        if (entry.channel != "-") {
            Text(entry.sender, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        }
        Text(
            entry.body,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            timeFormat.format(Date(entry.time)) +
                if (entry.attempts > 1) "  ·  " + stringResource(R.string.logs_attempts, entry.attempts) else "",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        entry.error?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodySmall,
                color = if (entry.status == LogStatus.FAILED) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun channelName(channel: String) = when (channel) {
    "TELEGRAM" -> "Telegram"
    "SMS" -> "SMS"
    else -> channel
}

@Composable
private fun StatusChip(status: String) {
    val scheme = MaterialTheme.colorScheme
    val (label, bg, fg) = when (status) {
        LogStatus.SENT -> Triple(R.string.status_sent, scheme.primaryContainer, scheme.onPrimaryContainer)
        LogStatus.FAILED -> Triple(R.string.status_failed, scheme.errorContainer, scheme.onErrorContainer)
        LogStatus.RETRYING -> Triple(R.string.status_retrying, scheme.surfaceVariant, scheme.onSurfaceVariant)
        LogStatus.SKIPPED -> Triple(R.string.status_skipped, scheme.surfaceVariant, scheme.onSurfaceVariant)
        else -> Triple(R.string.status_pending, scheme.surfaceVariant, scheme.onSurfaceVariant)
    }
    Surface(color = bg, contentColor = fg, shape = MaterialTheme.shapes.small) {
        Text(
            stringResource(label),
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}


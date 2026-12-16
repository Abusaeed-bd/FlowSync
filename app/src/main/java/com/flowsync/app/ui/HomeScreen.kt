package com.flowsync.app.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.flowsync.app.R
import com.flowsync.app.data.AppDatabase
import com.flowsync.app.data.JobStatus
import com.flowsync.app.data.SettingsStore
import com.flowsync.app.util.Autostart
import com.flowsync.app.util.Permissions
import java.util.Calendar

private val recentTime = java.text.SimpleDateFormat("hh:mm a", java.util.Locale.getDefault())

private fun startOfToday(): Long = Calendar.getInstance().apply {
    set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
}.timeInMillis

@Composable
fun HomeScreen(nav: Nav, openTab: (Int) -> Unit) {
    val context = LocalContext.current
    val settings = remember { SettingsStore.get(context) }
    val db = remember { AppDatabase.get(context) }

    var enabled by remember { mutableStateOf(settings.enabled) }
    var refresh by remember { mutableIntStateOf(0) }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refresh++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { refresh++ }
    val perms = remember(refresh) { Permissions.status(context) }
    val batteryOk = remember(refresh) { Permissions.isIgnoringBattery(context) }

    val since = remember(refresh) { startOfToday() }
    val activeRules by remember { db.ruleDao().observeActiveCount() }.collectAsState(initial = 0)
    val sentToday by remember(since) { db.jobDao().observeSentCount(since) }.collectAsState(initial = 0)
    val recent by remember { db.jobDao().observeRecent(5) }.collectAsState(initial = emptyList())
    val ledgerOn = remember(refresh) { settings.ledgerEnabled }
    val ledgerToday by remember(since) { db.ledgerDao().observeSince(since) }.collectAsState(initial = emptyList())
    // The Quick Settings tile can change this while the app is in the background.
    LaunchedEffect(refresh) { enabled = settings.enabled }
    val failedToday by remember(since) { db.jobDao().observeCount(JobStatus.FAILED, since) }.collectAsState(initial = 0)
    val destinations by remember { db.destinationDao().observeAll() }.collectAsState(initial = null)

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        BrandHeader()

        SectionCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.status_title), style = MaterialTheme.typography.titleMedium)
                    Text(
                        stringResource(if (enabled) R.string.status_active else R.string.status_paused),
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = enabled, onCheckedChange = {
                    enabled = it
                    settings.enabled = it
                })
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatCard(stringResource(R.string.stat_active_rules), activeRules.toString(), Modifier.weight(1f)) { openTab(1) }
            StatCard(stringResource(R.string.stat_sent_today), sentToday.toString(), Modifier.weight(1f)) { openTab(2) }
            StatCard(stringResource(R.string.stat_failed_today), failedToday.toString(), Modifier.weight(1f)) { openTab(2) }
        }

        if (perms.any { !it.granted }) {
            SectionCard(title = stringResource(R.string.perm_title)) {
                Hint(stringResource(R.string.perm_missing_hint))
                perms.forEach { p ->
                    Row(Modifier.fillMaxWidth()) {
                        Text(stringResource(p.label), modifier = Modifier.weight(1f))
                        Text(
                            stringResource(if (p.granted) R.string.perm_granted else R.string.perm_missing),
                            color = if (p.granted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
                Button(onClick = { launcher.launch(Permissions.required()) }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.perm_grant_btn))
                }
            }
        }

        if (!batteryOk) {
            SectionCard(title = stringResource(R.string.battery_title)) {
                Text(stringResource(R.string.battery_warn), style = MaterialTheme.typography.bodyMedium)
                Hint(stringResource(R.string.battery_oem))
                OutlinedButton(onClick = { Permissions.openBatterySettings(context) }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.battery_btn))
                }
                OutlinedButton(onClick = { Autostart.open(context) }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.autostart_btn))
                }
            }
        }

        if (destinations?.isEmpty() == true) {
            SectionCard(title = stringResource(R.string.home_start_title)) {
                Hint(stringResource(R.string.home_start_desc))
                Button(onClick = { nav.push("destinations") }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.dest_add))
                }
            }
        }

        if (ledgerOn && ledgerToday.isNotEmpty()) {
            val s = com.flowsync.app.ledger.Ledger.summarize(ledgerToday)
            SectionCard(title = stringResource(R.string.ledger_today_card), onClick = { nav.push("ledger") }) {
                s.byKind.forEach { (kind, total) ->
                    Row {
                        Text(com.flowsync.app.ledger.kindName(context, kind), modifier = Modifier.weight(1f))
                        Text(com.flowsync.app.ledger.Ledger.money(total), fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        if (recent.isNotEmpty()) {
            SectionCard(title = stringResource(R.string.home_recent)) {
                recent.forEach { job ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(job.sender, style = MaterialTheme.typography.bodyLarge, maxLines = 1)
                            Hint(
                                (if (job.destinationType == "-") job.lastError.orEmpty() else "→ " + job.destinationName) +
                                    "  ·  " + recentTime.format(java.util.Date(job.createdAt)),
                            )
                        }
                        StatusChip(job.status)
                    }
                }
                TextButton(onClick = { openTab(2) }) { Text(stringResource(R.string.home_see_all)) }
            }
        }

        SectionCard(title = stringResource(R.string.home_quick_title)) {
            FilledTonalButton(onClick = { nav.push("rule/new") }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.rule_create))
            }
            OutlinedButton(onClick = { nav.push("destinations") }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.dest_manage))
            }
        }
    }
}

@Composable
private fun StatCard(label: String, value: String, modifier: Modifier, onClick: () -> Unit) {
    SectionCard(modifier = modifier, onClick = onClick) {
        Text(value, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
    }
}

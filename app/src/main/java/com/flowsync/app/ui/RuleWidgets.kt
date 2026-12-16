package com.flowsync.app.ui

import android.app.TimePickerDialog
import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.flowsync.app.R
import com.flowsync.app.data.RuleOptions
import com.flowsync.app.data.Trigger
import com.flowsync.app.notify.AppInfo
import com.flowsync.app.notify.InstalledApps
import com.flowsync.app.notify.NotifListener
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

fun formatMinutes(m: Int): String = String.format(Locale.US, "%02d:%02d", m / 60, m % 60)

fun pickTime(context: Context, current: Int, onPicked: (Int) -> Unit) {
    TimePickerDialog(context, { _, h, min -> onPicked(h * 60 + min) }, current / 60, current % 60, true).show()
}

@Composable
fun dayLabel(day: Int): String = stringResource(
    when (day) {
        1 -> R.string.day_sun
        2 -> R.string.day_mon
        3 -> R.string.day_tue
        4 -> R.string.day_wed
        5 -> R.string.day_thu
        6 -> R.string.day_fri
        else -> R.string.day_sat
    }
)

/** Short line for the rules list: app/SIM/schedule details, or empty. */
@Composable
fun optionsSummary(json: String?): String {
    val context = LocalContext.current
    val o = RuleOptions.parse(json)
    val parts = mutableListOf<String>()
    if (o.trigger == Trigger.SMS_OUT) parts += "📤 " + stringResource(R.string.trigger_sms_out)
    if (o.contacts == com.flowsync.app.data.ContactFilter.IN) parts += "👤 " + stringResource(R.string.contacts_in)
    if (o.contacts == com.flowsync.app.data.ContactFilter.NOT_IN) parts += "👤 " + stringResource(R.string.contacts_not_in)
    if (o.trigger == Trigger.NOTIFICATION) {
        parts += "🔔 " + o.apps.take(3).joinToString(", ") { NotifListener.appLabel(context, it) } +
            if (o.apps.size > 3) " +${o.apps.size - 3}" else ""
    } else if (o.sim >= 0) {
        parts += stringResource(if (o.sim == 0) R.string.sim_1 else R.string.sim_2)
    }
    if (o.scheduleOn) parts += "⏰ " + formatMinutes(o.start) + "–" + formatMinutes(o.end)
    return parts.joinToString("  ·  ")
}

@Composable
fun AppPickerDialog(selected: List<String>, onDismiss: () -> Unit, onDone: (List<String>) -> Unit) {
    val context = LocalContext.current
    var apps by remember { mutableStateOf<List<AppInfo>?>(null) }
    LaunchedEffect(Unit) { apps = withContext(Dispatchers.IO) { InstalledApps.list(context) } }
    val chosen = remember { mutableStateListOf<String>().apply { addAll(selected) } }
    var query by remember { mutableStateOf("") }

    fun toggle(pkg: String) {
        if (pkg in chosen) chosen.remove(pkg) else chosen.add(pkg)
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.rule_apps_choose), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text(stringResource(R.string.search)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                val list = apps
                if (list == null) {
                    Hint(stringResource(R.string.loading))
                } else {
                    val shown = list.filter {
                        query.isBlank() || it.label.contains(query, ignoreCase = true) || it.packageName.contains(query, ignoreCase = true)
                    }
                    LazyColumn(Modifier.heightIn(max = 380.dp)) {
                        items(shown, key = { it.packageName }) { app ->
                            Row(
                                Modifier.fillMaxWidth().clickable { toggle(app.packageName) },
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(checked = app.packageName in chosen, onCheckedChange = { toggle(app.packageName) })
                                Column {
                                    Text(app.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Hint(app.packageName)
                                }
                            }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
                    TextButton(onClick = { onDone(chosen.toList()) }) {
                        Text(stringResource(R.string.done_count, chosen.size))
                    }
                }
            }
        }
    }
}

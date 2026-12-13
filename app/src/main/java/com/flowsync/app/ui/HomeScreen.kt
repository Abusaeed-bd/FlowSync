package com.flowsync.app.ui

import android.widget.Toast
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.flowsync.app.R
import com.flowsync.app.data.SettingsStore
import com.flowsync.app.forward.Forwarder
import com.flowsync.app.forward.IncomingSms
import com.flowsync.app.util.Permissions
import kotlinx.coroutines.launch

@Composable
fun HomeScreen() {
    val context = LocalContext.current
    val settings = remember { SettingsStore.get(context) }
    val scope = rememberCoroutineScope()

    var enabled by remember { mutableStateOf(settings.enabled) }
    var refresh by remember { mutableIntStateOf(0) }

    // Re-check permissions and battery state whenever the user comes back to the app.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refresh++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        refresh++
    }
    val perms = remember(refresh) { Permissions.status(context) }
    val batteryOk = remember(refresh) { Permissions.isIgnoringBattery(context) }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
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

        SectionCard(title = stringResource(R.string.perm_title)) {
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
            if (perms.any { !it.granted }) {
                Button(onClick = { launcher.launch(Permissions.required()) }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.perm_grant_btn))
                }
            }
        }

        SectionCard(title = stringResource(R.string.battery_title)) {
            Text(
                stringResource(if (batteryOk) R.string.battery_ok else R.string.battery_warn),
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                stringResource(R.string.battery_oem),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedButton(onClick = { Permissions.openBatterySettings(context) }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.battery_btn))
            }
        }

        SectionCard(title = stringResource(R.string.test_title)) {
            Text(
                stringResource(R.string.test_desc),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FilledTonalButton(
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    scope.launch {
                        val count = Forwarder.dispatch(
                            context.applicationContext,
                            IncomingSms(
                                sender = context.getString(R.string.test_sender),
                                body = context.getString(R.string.test_body),
                                time = System.currentTimeMillis(),
                                subId = -1,
                                slot = -1,
                            ),
                        )
                        val msg = if (count > 0) context.getString(R.string.test_queued, count)
                        else context.getString(R.string.test_none)
                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                    }
                },
            ) { Text(stringResource(R.string.test_btn)) }
        }
    }
}

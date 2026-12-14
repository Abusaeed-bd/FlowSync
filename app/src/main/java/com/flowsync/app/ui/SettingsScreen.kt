package com.flowsync.app.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.flowsync.app.R
import com.flowsync.app.data.AppDatabase
import com.flowsync.app.data.SettingsStore
import com.flowsync.app.util.Permissions

@Composable
fun SettingsScreen(nav: Nav) {
    val context = LocalContext.current
    val settings = remember { SettingsStore.get(context) }
    val db = remember { AppDatabase.get(context) }
    val destinations by remember { db.destinationDao().observeAll() }.collectAsState(initial = emptyList())
    var showPreview by remember { mutableStateOf(settings.showPreview) }
    val version = remember {
        try {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: ""
        } catch (e: Exception) {
            ""
        }
    }

    Column(Modifier.fillMaxSize()) {
        ScreenTitle(stringResource(R.string.tab_settings))
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            SectionCard(onClick = { nav.push("destinations") }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.dest_title), style = MaterialTheme.typography.titleMedium)
                        Hint(stringResource(R.string.dest_count, destinations.size))
                    }
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
                }
            }

            SectionCard(title = stringResource(R.string.privacy_title)) {
                SwitchRow(
                    stringResource(R.string.privacy_preview),
                    showPreview,
                    stringResource(R.string.privacy_preview_hint),
                ) {
                    showPreview = it
                    settings.showPreview = it
                }
                Hint(stringResource(R.string.privacy_note))
            }

            SectionCard(title = stringResource(R.string.device_title)) {
                Hint(stringResource(R.string.battery_oem))
                OutlinedButton(onClick = { Permissions.openBatterySettings(context) }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.battery_btn))
                }
                OutlinedButton(
                    onClick = {
                        try {
                            context.startActivity(
                                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        } catch (e: Exception) {
                            // nothing to open
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(R.string.app_permissions_btn)) }
            }

            SectionCard(title = stringResource(R.string.about_title)) {
                Text(stringResource(R.string.about_version, version), style = MaterialTheme.typography.bodyMedium)
                Hint(stringResource(R.string.about_free))
            }
        }
    }
}

package com.flowsync.app.ui

import android.app.KeyguardManager
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.TextButton
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.flowsync.app.data.Backup
import com.flowsync.app.notify.NotifListener
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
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
import android.app.Activity
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.FilterChip
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.mutableStateListOf
import com.flowsync.app.data.UiPrefs
import com.flowsync.app.health.HealthWorker
import com.flowsync.app.service.AlwaysOnService
import com.flowsync.app.util.Autostart

@Composable
fun SettingsScreen(nav: Nav) {
    val context = LocalContext.current
    val settings = remember { SettingsStore.get(context) }
    val db = remember { AppDatabase.get(context) }
    val destinations by remember { db.destinationDao().observeAll() }.collectAsState(initial = emptyList())
    var showPreview by remember { mutableStateOf(settings.showPreview) }
    val ignored = remember { mutableStateListOf<String>().apply { addAll(settings.ignoredSenders) } }
    var newIgnored by remember { mutableStateOf("") }
    var healthDest by remember { mutableStateOf(settings.healthDestinationId) }
    var heartbeat by remember { mutableStateOf(settings.dailyHeartbeat) }
    var language by remember { mutableStateOf(UiPrefs.language(context)) }
    var appLock by remember { mutableStateOf(settings.appLock) }
    var blockRoaming by remember { mutableStateOf(settings.blockSmsRoaming) }
    var alwaysOn by remember { mutableStateOf(settings.alwaysOn) }
    var contactNames by remember { mutableStateOf(settings.showContactNames) }
    val contactsPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            contactNames = true
            settings.showContactNames = true
        }
    }
    var includeSecrets by remember { mutableStateOf(false) }
    var pendingImport by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) refresh++ }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val notifAccess = remember(refresh) { NotifListener.isEnabled(context) }

    val msgNoLock = stringResource(R.string.lock_no_screen_lock)
    val msgExported = stringResource(R.string.backup_exported)
    val msgFailed = stringResource(R.string.backup_failed)

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            scope.launch {
                val ok = try {
                    val json = Backup.export(context, includeSecrets)
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray(Charsets.UTF_8)) }
                    }
                    true
                } catch (e: Exception) {
                    false
                }
                Toast.makeText(context, if (ok) msgExported else msgFailed, Toast.LENGTH_SHORT).show()
            }
        }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                pendingImport = try {
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openInputStream(uri)?.use { input ->
                            val bytes = input.readBytes()
                            if (bytes.size > 2_000_000) null else String(bytes, Charsets.UTF_8)
                        }
                    }
                } catch (e: Exception) {
                    null
                }
                if (pendingImport == null) Toast.makeText(context, msgFailed, Toast.LENGTH_SHORT).show()
            }
        }
    }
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

            SectionCard(onClick = { nav.push("ledger") }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.ledger_title), style = MaterialTheme.typography.titleMedium)
                        Hint(stringResource(R.string.ledger_card_hint))
                    }
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
                }
            }

            SectionCard(onClick = { nav.push("pcsync") }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.web_title), style = MaterialTheme.typography.titleMedium)
                        Hint(stringResource(R.string.web_card_hint))
                    }
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
                }
            }

            SectionCard(title = stringResource(R.string.appearance_title)) {
                Hint(stringResource(R.string.theme_label))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        UiPrefs.THEME_SYSTEM to R.string.option_system,
                        UiPrefs.THEME_LIGHT to R.string.theme_light,
                        UiPrefs.THEME_DARK to R.string.theme_dark,
                    ).forEach { (key, label) ->
                        FilterChip(
                            selected = UiPrefs.theme.value == key,
                            onClick = { UiPrefs.setTheme(context, key) },
                            label = { Text(stringResource(label)) },
                        )
                    }
                }
                Hint(stringResource(R.string.language_label))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        UiPrefs.LANG_SYSTEM to stringResource(R.string.option_system),
                        UiPrefs.LANG_BN to "বাংলা",
                        UiPrefs.LANG_EN to "English",
                    ).forEach { (key, label) ->
                        FilterChip(
                            selected = language == key,
                            onClick = {
                                if (language != key) {
                                    language = key
                                    UiPrefs.setLanguage(context, key)
                                    (context as? Activity)?.recreate()
                                }
                            },
                            label = { Text(label) },
                        )
                    }
                }
            }

            SectionCard(title = stringResource(R.string.notif_access_title)) {
                Text(
                    stringResource(if (notifAccess) R.string.notif_access_on else R.string.notif_access_off),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (notifAccess) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Hint(stringResource(R.string.notif_access_hint))
                OutlinedButton(onClick = { NotifListener.openSettings(context) }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.notif_access_btn))
                }
            }

            SectionCard(title = stringResource(R.string.security_title)) {
                SwitchRow(stringResource(R.string.lock_title), appLock, stringResource(R.string.lock_hint)) { on ->
                    val km = context.getSystemService(KeyguardManager::class.java)
                    if (on && km?.isDeviceSecure != true) {
                        Toast.makeText(context, msgNoLock, Toast.LENGTH_LONG).show()
                    } else {
                        appLock = on
                        settings.appLock = on
                    }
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
                SwitchRow(stringResource(R.string.contact_names), contactNames, stringResource(R.string.contact_names_hint)) { on ->
                    if (!on) {
                        contactNames = false
                        settings.showContactNames = false
                    } else if (com.flowsync.app.engine.ContactsLookup.canRead(context)) {
                        contactNames = true
                        settings.showContactNames = true
                    } else {
                        contactsPermission.launch(android.Manifest.permission.READ_CONTACTS)
                    }
                }
                Hint(stringResource(R.string.privacy_note))
            }

            SectionCard(title = stringResource(R.string.ignore_title)) {
                Hint(stringResource(R.string.ignore_hint))
                ignored.forEach { sender ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(sender, modifier = Modifier.weight(1f))
                        IconButton(onClick = {
                            ignored.remove(sender)
                            settings.ignoredSenders = ignored.toList()
                        }) { Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.remove)) }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = newIgnored,
                        onValueChange = { newIgnored = it.take(60) },
                        placeholder = { Text(stringResource(R.string.cond_sender_hint)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions.Default,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = {
                        val v = newIgnored.trim()
                        if (v.isNotEmpty() && ignored.none { it.equals(v, ignoreCase = true) }) {
                            ignored.add(v)
                            settings.ignoredSenders = ignored.toList()
                        }
                        newIgnored = ""
                    }) { Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.settings_add)) }
                }
            }

            SectionCard(title = stringResource(R.string.health_title)) {
                Hint(stringResource(R.string.health_hint))
                val none = stringResource(R.string.health_off)
                OptionPicker(
                    options = listOf("") + destinations.map { it.id },
                    selected = if (destinations.any { it.id == healthDest }) healthDest else "",
                    label = { key -> destinations.firstOrNull { it.id == key }?.let { it.name + " · " + destTypeLabel(it.type) } ?: none },
                    onSelect = {
                        healthDest = it
                        settings.healthDestinationId = it
                        HealthWorker.schedule(context.applicationContext)
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                if (healthDest.isNotEmpty()) {
                    SwitchRow(stringResource(R.string.heartbeat_title), heartbeat, stringResource(R.string.heartbeat_hint)) {
                        heartbeat = it
                        settings.dailyHeartbeat = it
                    }
                }
            }

            SectionCard(title = stringResource(R.string.backup_title)) {
                Hint(stringResource(R.string.backup_hint))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = includeSecrets, onCheckedChange = { includeSecrets = it })
                    Text(stringResource(R.string.backup_include_secrets), style = MaterialTheme.typography.bodyMedium)
                }
                if (includeSecrets) Hint(stringResource(R.string.backup_secrets_warning), color = MaterialTheme.colorScheme.error)
                OutlinedButton(
                    onClick = {
                        val stamp = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
                        exportLauncher.launch("FlowSync-backup-$stamp.json")
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(R.string.backup_export)) }
                OutlinedButton(
                    onClick = { importLauncher.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(R.string.backup_import)) }
            }

            SectionCard(title = stringResource(R.string.device_title)) {
                SwitchRow(stringResource(R.string.always_on_title), alwaysOn, stringResource(R.string.always_on_hint)) { on ->
                    alwaysOn = on
                    settings.alwaysOn = on
                    if (on) AlwaysOnService.startIfEnabled(context.applicationContext) else AlwaysOnService.stop(context.applicationContext)
                }
                OutlinedButton(onClick = { Autostart.open(context) }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.autostart_btn))
                }
                SwitchRow(stringResource(R.string.roaming_title), blockRoaming, stringResource(R.string.roaming_hint)) {
                    blockRoaming = it
                    settings.blockSmsRoaming = it
                }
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
                Text(stringResource(R.string.copyright_line), style = MaterialTheme.typography.bodyMedium)
                Hint(stringResource(R.string.about_free))
                OutlinedButton(onClick = { nav.push("licenses") }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.licenses_title))
                }
            }
        }
    }

    val importText = pendingImport
    if (importText != null) {
        val msgImported = stringResource(R.string.backup_imported)
        AlertDialog(
            onDismissRequest = { pendingImport = null },
            title = { Text(stringResource(R.string.backup_import_title)) },
            text = { Text(stringResource(R.string.backup_import_text)) },
            confirmButton = {
                TextButton(onClick = {
                    pendingImport = null
                    scope.launch {
                        val message = try {
                            val (rules, dests) = Backup.import(context, importText)
                            String.format(msgImported, rules, dests)
                        } catch (e: Exception) {
                            msgFailed + ": " + (e.message ?: "")
                        }
                        Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                    }
                }) { Text(stringResource(R.string.backup_import_confirm), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { pendingImport = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

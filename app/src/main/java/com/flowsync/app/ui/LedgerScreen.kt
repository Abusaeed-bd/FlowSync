@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.flowsync.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.flowsync.app.R
import com.flowsync.app.data.AppDatabase
import com.flowsync.app.data.SettingsStore
import com.flowsync.app.ledger.Ledger
import com.flowsync.app.ledger.kindName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Google Apps Script the user pastes into their sheet (Extensions → Apps Script). */
const val SHEET_SCRIPT = """function doPost(e) {
  var SECRET = 'CHANGE_ME';
  var data = JSON.parse(e.postData.contents);
  if (data.secret !== SECRET) return ContentService.createTextOutput('forbidden');
  var book = SpreadsheetApp.getActiveSpreadsheet();
  var sheet = book.getSheetByName('FlowSync') || book.insertSheet('FlowSync');
  if (sheet.getLastRow() === 0) {
    sheet.appendRow(['Time', 'Provider', 'Type', 'Amount', 'Fee', 'Balance', 'TrxID', 'Counterparty']);
  }
  sheet.appendRow([data.time, data.provider, data.kind, data.amount, data.fee, data.balance, data.trxId, data.counterparty]);
  return ContentService.createTextOutput('ok');
}"""

@Composable
fun LedgerScreen(nav: Nav) {
    val context = LocalContext.current
    val settings = remember { SettingsStore.get(context) }
    val db = remember { AppDatabase.get(context) }
    val scope = rememberCoroutineScope()

    var enabled by remember { mutableStateOf(settings.ledgerEnabled) }
    var days by rememberSaveable { mutableStateOf(1) }
    val since = remember(days) { Ledger.startOfToday() - (days - 1) * 24L * 60 * 60 * 1000 }
    val rows by remember(since) { db.ledgerDao().observeSince(since) }.collectAsState(initial = emptyList())
    val summary = Ledger.summarize(rows)
    val destinations by remember { db.destinationDao().observeAll() }.collectAsState(initial = emptyList())

    val senders = remember { mutableStateListOf<String>().apply { addAll(settings.ledgerSenders) } }
    var newSender by remember { mutableStateOf("") }
    var sheetUrl by remember { mutableStateOf(settings.ledgerSheetUrl) }
    var sheetSecret by remember { mutableStateOf(settings.ledgerSheetSecret) }
    var summaryDest by remember { mutableStateOf(settings.ledgerSummaryDest) }
    var summaryHour by remember { mutableStateOf(settings.ledgerSummaryHour) }
    var showScript by remember { mutableStateOf(false) }

    val msgSaved = stringResource(R.string.saved)
    val msgCopied = stringResource(R.string.copied)
    val msgExported = stringResource(R.string.backup_exported)
    val msgFailed = stringResource(R.string.backup_failed)
    val msgSheetOk = stringResource(R.string.ledger_sheet_ok)
    val msgSheetFail = stringResource(R.string.ledger_sheet_fail)
    val timeFmt = remember { SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault()) }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) scope.launch {
            val ok = try {
                val all = db.ledgerDao().since(0)
                val csv = buildString {
                    append("Time,Provider,Type,Amount,Fee,Balance,TrxID,Counterparty\n")
                    val f = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
                    all.sortedBy { it.time }.forEach { r ->
                        append(f.format(Date(r.time))).append(',').append(r.provider).append(',').append(r.kind).append(',')
                            .append(r.amount).append(',').append(r.fee ?: "").append(',').append(r.balance ?: "").append(',')
                            .append(r.trxId.orEmpty()).append(',').append(r.counterparty.orEmpty()).append('\n')
                    }
                }
                withContext(Dispatchers.IO) { context.contentResolver.openOutputStream(uri)?.use { it.write(csv.toByteArray(Charsets.UTF_8)) } }
                true
            } catch (e: Exception) { false }
            Toast.makeText(context, if (ok) msgExported else msgFailed, Toast.LENGTH_SHORT).show()
        }
    }

    Column(Modifier.fillMaxSize()) {
        BackBar(stringResource(R.string.ledger_title), onBack = { nav.pop() })
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            SectionCard {
                SwitchRow(stringResource(R.string.ledger_enable), enabled, stringResource(R.string.ledger_enable_hint)) {
                    enabled = it
                    settings.ledgerEnabled = it
                    Ledger.scheduleSummary(context.applicationContext)
                }
            }

            if (enabled) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(1 to R.string.ledger_today, 7 to R.string.ledger_7days, 30 to R.string.ledger_30days).forEach { (d, label) ->
                        FilterChip(selected = days == d, onClick = { days = d }, label = { Text(stringResource(label)) })
                    }
                }

                SectionCard(title = stringResource(R.string.ledger_totals)) {
                    if (summary.count == 0) Hint(stringResource(R.string.ledger_empty))
                    summary.byKind.forEach { (kind, total) ->
                        Row {
                            Text(kindName(context, kind), modifier = Modifier.weight(1f))
                            Text(Ledger.money(total), fontWeight = FontWeight.SemiBold)
                        }
                    }
                    if (summary.lastBalance.isNotEmpty()) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Hint(stringResource(R.string.ledger_balances))
                        summary.lastBalance.forEach { (p, b) ->
                            Row {
                                Text(p, modifier = Modifier.weight(1f))
                                Text(Ledger.money(b))
                            }
                        }
                    }
                }

                if (rows.isNotEmpty()) {
                    SectionCard(title = stringResource(R.string.ledger_entries, rows.size)) {
                        rows.take(50).forEach { r ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(r.provider + " · " + kindName(context, r.kind), style = MaterialTheme.typography.bodyLarge)
                                    Hint(
                                        timeFmt.format(Date(r.time)) +
                                            (r.trxId?.let { "  ·  $it" } ?: "") +
                                            (r.counterparty?.let { "  ·  $it" } ?: ""),
                                    )
                                }
                                Text(Ledger.money(r.amount), fontWeight = FontWeight.SemiBold)
                            }
                        }
                        OutlinedButton(onClick = { exportLauncher.launch("FlowSync-ledger.csv") }, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.ledger_export))
                        }
                    }
                }

                SectionCard(title = stringResource(R.string.ledger_senders_title)) {
                    Hint(stringResource(R.string.ledger_senders_hint))
                    senders.forEach { s ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(s, modifier = Modifier.weight(1f))
                            IconButton(onClick = { senders.remove(s); settings.ledgerSenders = senders.toList() }) {
                                Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.remove))
                            }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = newSender, onValueChange = { newSender = it.take(40) },
                            placeholder = { Text(stringResource(R.string.cond_sender_hint)) },
                            singleLine = true, modifier = Modifier.weight(1f),
                        )
                        IconButton(onClick = {
                            val v = newSender.trim()
                            if (v.isNotEmpty() && senders.none { it.equals(v, true) }) { senders.add(v); settings.ledgerSenders = senders.toList() }
                            newSender = ""
                        }) { Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.settings_add)) }
                    }
                }

                SectionCard(title = stringResource(R.string.ledger_summary_card)) {
                    Hint(stringResource(R.string.ledger_summary_hint))
                    val none = stringResource(R.string.health_off)
                    OptionPicker(
                        options = listOf("") + destinations.map { it.id },
                        selected = if (destinations.any { it.id == summaryDest }) summaryDest else "",
                        label = { key -> destinations.firstOrNull { it.id == key }?.let { it.name + " · " + destTypeLabel(it.type) } ?: none },
                        onSelect = {
                            summaryDest = it
                            settings.ledgerSummaryDest = it
                            Ledger.scheduleSummary(context.applicationContext)
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (summaryDest.isNotEmpty()) {
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(18, 20, 21, 22, 23).forEach { h ->
                                FilterChip(
                                    selected = summaryHour == h,
                                    onClick = { summaryHour = h; settings.ledgerSummaryHour = h },
                                    label = { Text(formatMinutes(h * 60)) },
                                )
                            }
                        }
                    }
                }

                SectionCard(title = stringResource(R.string.ledger_sheet_title)) {
                    Hint(stringResource(R.string.ledger_sheet_steps))
                    OutlinedButton(onClick = { showScript = !showScript }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(if (showScript) R.string.ledger_sheet_hide_script else R.string.ledger_sheet_show_script))
                    }
                    if (showScript) {
                        Text(SHEET_SCRIPT, fontFamily = FontFamily.Monospace, fontSize = 11.sp, lineHeight = 15.sp)
                        OutlinedButton(onClick = {
                            val cm = context.getSystemService(ClipboardManager::class.java)
                            cm?.setPrimaryClip(ClipData.newPlainText("FlowSync script", SHEET_SCRIPT))
                            Toast.makeText(context, msgCopied, Toast.LENGTH_SHORT).show()
                        }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.copy_script)) }
                    }
                    OutlinedTextField(
                        value = sheetUrl, onValueChange = { sheetUrl = it.trim() },
                        label = { Text(stringResource(R.string.ledger_sheet_url)) },
                        placeholder = { Text("https://script.google.com/macros/s/…/exec") },
                        singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = sheetSecret, onValueChange = { sheetSecret = it.trim().take(64) },
                        label = { Text(stringResource(R.string.ledger_sheet_secret)) },
                        singleLine = true, modifier = Modifier.fillMaxWidth(),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = {
                            settings.ledgerSheetUrl = sheetUrl
                            settings.ledgerSheetSecret = sheetSecret
                            Toast.makeText(context, msgSaved, Toast.LENGTH_SHORT).show()
                        }, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.save)) }
                        OutlinedButton(onClick = {
                            settings.ledgerSheetUrl = sheetUrl
                            settings.ledgerSheetSecret = sheetSecret
                            scope.launch {
                                val test = com.flowsync.app.data.LedgerEntity(
                                    "test", System.currentTimeMillis(), "FlowSync", "TEST", 1.0, null, null, "TEST", null, "test",
                                )
                                val ok = Ledger.postToSheet(sheetUrl, Ledger.rowJson(test, sheetSecret)) == true
                                Toast.makeText(context, if (ok) msgSheetOk else msgSheetFail, Toast.LENGTH_LONG).show()
                            }
                        }, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.dest_test)) }
                    }
                }
            }
        }
    }
}

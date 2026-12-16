@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.flowsync.app.ui

import android.widget.Toast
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.flowsync.app.R
import com.flowsync.app.data.AppDatabase
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import com.flowsync.app.data.ConditionEntity
import com.flowsync.app.data.ContactFilter
import com.flowsync.app.data.Field
import com.flowsync.app.data.Logic
import com.flowsync.app.data.Op
import com.flowsync.app.data.RuleActionEntity
import com.flowsync.app.data.RuleEntity
import com.flowsync.app.data.RuleOptions
import com.flowsync.app.data.Trigger
import com.flowsync.app.notify.NotifListener
import com.flowsync.app.engine.Presets
import com.flowsync.app.engine.RuleEvaluator
import kotlinx.coroutines.launch
import java.util.UUID

private data class CondDraft(
    val id: String = UUID.randomUUID().toString(),
    val field: String = Field.BODY,
    val op: String = Op.CONTAINS,
    val value: String = "",
    val caseSensitive: Boolean = false,
)

@Composable
fun RuleEditorScreen(nav: Nav, id: String?, presetKey: String? = null) {
    val context = LocalContext.current
    val db = remember { AppDatabase.get(context) }
    val scope = rememberCoroutineScope()
    val ruleId = remember { id ?: UUID.randomUUID().toString() }

    var loaded by remember { mutableStateOf(id == null) }
    var existing by remember { mutableStateOf<RuleEntity?>(null) }
    var name by remember { mutableStateOf("") }
    var enabled by remember { mutableStateOf(false) } // new rules start turned off
    var priority by remember { mutableStateOf("100") }
    var logic by remember { mutableStateOf(Logic.AND) }
    val conditions = remember { mutableStateListOf<CondDraft>() }
    val selected = remember { mutableStateListOf<String>() }
    var error by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }

    var trigger by remember { mutableStateOf(Trigger.SMS) }
    var contacts by remember { mutableStateOf(ContactFilter.ANY) }
    var pendingContacts by remember { mutableStateOf<String?>(null) }
    val contactsPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) pendingContacts?.let { contacts = it }
        pendingContacts = null
    }
    var sim by remember { mutableIntStateOf(-1) }
    val apps = remember { mutableStateListOf<String>() }
    var scheduleOn by remember { mutableStateOf(false) }
    val days = remember { mutableStateListOf(1, 2, 3, 4, 5, 6, 7) }
    var startMin by remember { mutableIntStateOf(9 * 60) }
    var endMin by remember { mutableIntStateOf(18 * 60) }
    var showAppPicker by remember { mutableStateOf(false) }
    var otpOnly by remember { mutableStateOf(false) }
    // Everything beyond name / conditions / destinations stays folded away until asked for.
    var showAdvanced by remember { mutableStateOf(false) }

    LaunchedEffect(presetKey) {
        val preset = presetKey?.let { Presets.get(it) } ?: return@LaunchedEffect
        name = preset.name
        logic = preset.logic
        otpOnly = preset.otpOnly
        conditions.clear()
        conditions.addAll(preset.conditions.map { CondDraft(field = it.field, op = it.op, value = it.value) })
        if (preset.otpOnly || preset.logic == Logic.OR) showAdvanced = true
    }

    var sampleSender by remember { mutableStateOf("") }
    var sampleBody by remember { mutableStateOf("") }
    var sampleResult by remember { mutableStateOf<Boolean?>(null) }

    val destinations by remember { db.destinationDao().observeAll() }.collectAsState(initial = emptyList())

    LaunchedEffect(id) {
        if (id != null) {
            val rule = db.ruleDao().get(id)
            if (rule == null) {
                nav.pop()
                return@LaunchedEffect
            }
            existing = rule
            name = rule.name
            enabled = rule.enabled
            priority = rule.priority.toString()
            logic = rule.logic
            val o = RuleOptions.parse(rule.options)
            trigger = o.trigger
            sim = o.sim
            apps.clear(); apps.addAll(o.apps)
            scheduleOn = o.scheduleOn
            days.clear(); days.addAll(o.days.sorted())
            startMin = o.start
            endMin = o.end
            otpOnly = o.otpOnly
            contacts = o.contacts
            showAdvanced = o.sim >= 0 || o.scheduleOn || o.otpOnly || o.contacts != ContactFilter.ANY ||
                rule.logic == Logic.OR || rule.priority != 100
            conditions.clear()
            conditions.addAll(db.ruleDao().conditions(id).map { CondDraft(it.id, it.field, it.operator, it.value, it.caseSensitive) })
            selected.clear()
            selected.addAll(db.ruleDao().actions(id).map { it.destinationId })
            loaded = true
        }
    }

    val msgName = stringResource(R.string.rule_err_name)
    val msgValue = stringResource(R.string.rule_err_value)
    val msgRegex = stringResource(R.string.rule_err_regex)
    val msgDest = stringResource(R.string.rule_need_destination)
    val msgSaved = stringResource(R.string.saved)
    val msgApps = stringResource(R.string.rule_err_apps)
    val msgDays = stringResource(R.string.rule_err_days)

    fun buildOptions() = RuleOptions(
        trigger = trigger,
        sim = if (trigger != Trigger.NOTIFICATION) sim else -1,
        apps = if (trigger == Trigger.NOTIFICATION) apps.toList() else emptyList(),
        scheduleOn = scheduleOn,
        days = days.toSet(),
        start = startMin,
        end = endMin,
        otpOnly = otpOnly,
        contacts = if (trigger != Trigger.NOTIFICATION) contacts else ContactFilter.ANY,
    ).toJson()

    fun validate(): String? {
        val n = name.trim()
        if (n.isEmpty() || n.length > 60) return msgName
        conditions.forEach { c ->
            if (c.value.isBlank()) return msgValue
            if (c.op == Op.REGEX && !RuleEvaluator.isValidRegex(c.value)) return msgRegex
        }
        if (trigger == Trigger.NOTIFICATION && apps.isEmpty()) return msgApps
        if (scheduleOn && days.isEmpty()) return msgDays
        val validDest = selected.filter { s -> destinations.any { it.id == s } }
        if (enabled && validDest.isEmpty()) return msgDest
        return null
    }

    fun buildConditions(forRule: String) = conditions.mapIndexed { i, c ->
        ConditionEntity(
            id = if (forRule == ruleId) c.id else UUID.randomUUID().toString(),
            ruleId = forRule, field = c.field, operator = c.op, value = c.value.trim(),
            caseSensitive = c.caseSensitive, position = i,
        )
    }

    fun buildActions(forRule: String) = selected.filter { s -> destinations.any { it.id == s } }.mapIndexed { i, d ->
        RuleActionEntity(UUID.randomUUID().toString(), forRule, d, i)
    }

    fun save() {
        val problem = validate()
        if (problem != null) {
            error = problem
            return
        }
        val now = System.currentTimeMillis()
        val rule = RuleEntity(
            id = ruleId,
            name = name.trim(),
            enabled = enabled,
            priority = priority.toIntOrNull()?.coerceIn(1, 999) ?: 100,
            logic = logic,
            createdAt = existing?.createdAt ?: now,
            updatedAt = now,
            options = buildOptions(),
        )
        scope.launch {
            db.ruleDao().save(rule, buildConditions(ruleId), buildActions(ruleId))
            Toast.makeText(context, msgSaved, Toast.LENGTH_SHORT).show()
            nav.pop()
        }
    }

    val copySuffix = stringResource(R.string.rule_copy_suffix)
    val msgDuplicated = stringResource(R.string.rule_duplicated)
    fun duplicate() {
        val problem = validate()
        if (problem != null) {
            error = problem
            return
        }
        val now = System.currentTimeMillis()
        val newId = UUID.randomUUID().toString()
        val copy = RuleEntity(
            id = newId, name = (name.trim() + copySuffix).take(60), enabled = false,
            priority = priority.toIntOrNull()?.coerceIn(1, 999) ?: 100, logic = logic, createdAt = now, updatedAt = now,
            options = buildOptions(),
        )
        scope.launch {
            db.ruleDao().save(copy, buildConditions(newId), buildActions(newId))
            Toast.makeText(context, msgDuplicated, Toast.LENGTH_SHORT).show()
            nav.pop()
        }
    }

    Column(Modifier.fillMaxSize()) {
        BackBar(stringResource(if (id == null) R.string.rule_new else R.string.rule_edit), onBack = { nav.pop() })
        if (loaded) Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            SectionCard {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(60) },
                    label = { Text(stringResource(R.string.rule_name)) },
                    placeholder = { Text(stringResource(R.string.rule_name_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                SwitchRow(stringResource(R.string.rule_enabled), enabled, stringResource(R.string.rule_enabled_hint)) { enabled = it }
            }

            SectionCard(title = stringResource(R.string.rule_when)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = trigger == Trigger.SMS,
                        onClick = { trigger = Trigger.SMS },
                        label = { Text(stringResource(R.string.trigger_sms)) },
                    )
                    FilterChip(
                        selected = trigger == Trigger.SMS_OUT,
                        onClick = { trigger = Trigger.SMS_OUT },
                        label = { Text(stringResource(R.string.trigger_sms_out)) },
                    )
                    FilterChip(
                        selected = trigger == Trigger.NOTIFICATION,
                        onClick = { trigger = Trigger.NOTIFICATION },
                        label = { Text(stringResource(R.string.trigger_notification)) },
                    )
                }
                if (trigger == Trigger.SMS_OUT) {
                    Hint(stringResource(R.string.rule_sms_out_hint))
                    if (!com.flowsync.app.forward.CatchUp.canRead(context)) {
                        Hint(stringResource(R.string.web_need_read), color = MaterialTheme.colorScheme.error)
                    }
                }
                if (trigger != Trigger.NOTIFICATION) {
                    if (showAdvanced) {
                    Hint(stringResource(R.string.rule_sim))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(-1 to R.string.sim_any, 0 to R.string.sim_1, 1 to R.string.sim_2).forEach { (value, label) ->
                            FilterChip(selected = sim == value, onClick = { sim = value }, label = { Text(stringResource(label)) })
                        }
                    }
                    if (sim >= 0) Hint(stringResource(R.string.rule_sim_hint))
                    }
                } else {
                    val listenerOn = remember(showAppPicker) { NotifListener.isEnabled(context) }
                    if (!listenerOn) {
                        Hint(stringResource(R.string.notif_access_off), color = MaterialTheme.colorScheme.error)
                        OutlinedButton(onClick = { NotifListener.openSettings(context) }, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.notif_access_btn))
                        }
                    }
                    Hint(
                        if (apps.isEmpty()) stringResource(R.string.rule_apps_none)
                        else apps.joinToString(", ") { NotifListener.appLabel(context, it) },
                    )
                    OutlinedButton(onClick = { showAppPicker = true }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.rule_apps_choose))
                    }
                    Hint(stringResource(R.string.rule_notif_fields))
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                if (showAdvanced && conditions.size > 1) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = logic == Logic.AND,
                        onClick = { logic = Logic.AND },
                        label = { Text(stringResource(R.string.logic_and)) },
                    )
                    FilterChip(
                        selected = logic == Logic.OR,
                        onClick = { logic = Logic.OR },
                        label = { Text(stringResource(R.string.logic_or)) },
                    )
                }
                if (conditions.isEmpty()) {
                    Hint(stringResource(R.string.rule_no_conditions))
                }
                conditions.forEachIndexed { index, c ->
                    if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    ConditionRow(
                        draft = c,
                        showCase = showAdvanced,
                        onChange = { conditions[index] = it },
                        onRemove = { conditions.removeAt(index) },
                    )
                }
                if (conditions.size < 10) {
                    Row {
                        TextButton(onClick = { conditions.add(CondDraft(field = Field.SENDER, op = Op.EQUALS)) }) {
                            Icon(Icons.Filled.Add, contentDescription = null)
                            Text(stringResource(R.string.cond_add_sender))
                        }
                        TextButton(onClick = { conditions.add(CondDraft(field = Field.BODY, op = Op.CONTAINS)) }) {
                            Icon(Icons.Filled.Add, contentDescription = null)
                            Text(stringResource(R.string.cond_add_word))
                        }
                    }
                }
            }

            SectionCard(title = stringResource(R.string.rule_send_to)) {
                if (destinations.isEmpty()) {
                    Hint(stringResource(R.string.dest_none_yet))
                } else {
                    destinations.forEach { d ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = d.id in selected,
                                onCheckedChange = { on -> if (on) selected.add(d.id) else selected.remove(d.id) },
                            )
                            Column(Modifier.weight(1f)) {
                                Text(d.name, style = MaterialTheme.typography.bodyLarge)
                                Hint(destTypeLabel(d.type) + if (!d.enabled) " · " + stringResource(R.string.dest_disabled) else "")
                            }
                        }
                    }
                }
                TextButton(onClick = { nav.push("destinations") }) {
                    Text(stringResource(R.string.dest_manage))
                }
            }

            TextButton(onClick = { showAdvanced = !showAdvanced }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(if (showAdvanced) R.string.rule_less_options else R.string.rule_more_options))
            }

            if (showAdvanced) {
            SectionCard(title = stringResource(R.string.rule_otp_title)) {
                SwitchRow(stringResource(R.string.rule_otp_only), otpOnly, stringResource(R.string.rule_otp_hint)) { otpOnly = it }
            }

            if (trigger != Trigger.NOTIFICATION) {
                SectionCard(title = stringResource(R.string.contacts_title)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            ContactFilter.ANY to R.string.contacts_any,
                            ContactFilter.IN to R.string.contacts_in,
                            ContactFilter.NOT_IN to R.string.contacts_not_in,
                        ).forEach { (key, label) ->
                            FilterChip(
                                selected = contacts == key,
                                onClick = {
                                    if (key == ContactFilter.ANY || com.flowsync.app.engine.ContactsLookup.canRead(context)) {
                                        contacts = key
                                    } else {
                                        pendingContacts = key
                                        contactsPermission.launch(android.Manifest.permission.READ_CONTACTS)
                                    }
                                },
                                label = { Text(stringResource(label)) },
                            )
                        }
                    }
                    Hint(stringResource(R.string.contacts_hint))
                }
            }

            SectionCard(title = stringResource(R.string.schedule_title)) {
                SwitchRow(stringResource(R.string.schedule_on), scheduleOn, stringResource(R.string.schedule_hint)) { scheduleOn = it }
                if (scheduleOn) {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        // Week shown Saturday first.
                        listOf(7, 1, 2, 3, 4, 5, 6).forEach { d ->
                            FilterChip(
                                selected = d in days,
                                onClick = { if (d in days) days.remove(d) else days.add(d) },
                                label = { Text(dayLabel(d)) },
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedButton(onClick = { pickTime(context, startMin) { startMin = it } }, modifier = Modifier.weight(1f)) {
                            Text(stringResource(R.string.schedule_from) + " " + formatMinutes(startMin))
                        }
                        OutlinedButton(onClick = { pickTime(context, endMin) { endMin = it } }, modifier = Modifier.weight(1f)) {
                            Text(stringResource(R.string.schedule_to) + " " + formatMinutes(endMin))
                        }
                    }
                    if (endMin < startMin) Hint(stringResource(R.string.schedule_overnight))
                }
            }

            SectionCard(title = stringResource(R.string.rule_priority)) {
                OutlinedTextField(
                    value = priority,
                    onValueChange = { v -> priority = v.filter { it.isDigit() }.take(3) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
                Hint(stringResource(R.string.rule_priority_hint))
            }

            SectionCard(title = stringResource(R.string.rule_try_title)) {
                Hint(stringResource(R.string.rule_try_desc))
                OutlinedTextField(
                    value = sampleSender,
                    onValueChange = { sampleSender = it; sampleResult = null },
                    label = { Text(stringResource(R.string.field_sender)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = sampleBody,
                    onValueChange = { sampleBody = it; sampleResult = null },
                    label = { Text(stringResource(R.string.field_body)) },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedButton(
                    onClick = {
                        sampleResult = RuleEvaluator.matches(logic, buildConditions(ruleId), sampleSender, sampleBody)
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(R.string.rule_try_btn)) }
                sampleResult?.let { ok ->
                    Text(
                        stringResource(if (ok) R.string.rule_try_match else R.string.rule_try_no_match),
                        color = if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }

            }

            error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }

            Button(onClick = { save() }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.save)) }
            if (id != null) {
                OutlinedButton(onClick = { duplicate() }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.rule_duplicate))
                }
                TextButton(onClick = { confirmDelete = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }

    if (showAppPicker) {
        AppPickerDialog(
            selected = apps.toList(),
            onDismiss = { showAppPicker = false },
            onDone = { chosen ->
                apps.clear(); apps.addAll(chosen)
                showAppPicker = false
            },
        )
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.rule_delete_title)) },
            text = { Text(stringResource(R.string.rule_delete_text)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    scope.launch {
                        db.ruleDao().delete(ruleId)
                        nav.pop()
                    }
                }) { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun ConditionRow(draft: CondDraft, showCase: Boolean, onChange: (CondDraft) -> Unit, onRemove: () -> Unit) {
    val regexBad = draft.op == Op.REGEX && draft.value.isNotEmpty() && !RuleEvaluator.isValidRegex(draft.value)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OptionPicker(
                options = listOf(Field.SENDER, Field.BODY),
                selected = draft.field,
                label = { fieldLabel(it) },
                onSelect = { onChange(draft.copy(field = it)) },
                modifier = Modifier.weight(1f),
            )
            OptionPicker(
                options = Op.ALL,
                selected = draft.op,
                label = { opLabel(it) },
                onSelect = { onChange(draft.copy(op = it)) },
                modifier = Modifier.weight(1.3f),
            )
            IconButton(onClick = onRemove) {
                Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.remove))
            }
        }
        OutlinedTextField(
            value = draft.value,
            onValueChange = { onChange(draft.copy(value = it.take(500))) },
            placeholder = {
                Text(stringResource(if (draft.op == Op.REGEX) R.string.cond_regex_hint
                else if (draft.field == Field.SENDER) R.string.cond_sender_hint else R.string.cond_body_hint))
            },
            isError = regexBad,
            supportingText = if (regexBad) {
                { Text(stringResource(R.string.rule_err_regex)) }
            } else null,
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        if (showCase) Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = draft.caseSensitive, onCheckedChange = { onChange(draft.copy(caseSensitive = it)) })
            Text(stringResource(R.string.cond_match_case), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

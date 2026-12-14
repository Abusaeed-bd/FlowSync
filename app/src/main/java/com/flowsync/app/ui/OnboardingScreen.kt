@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.flowsync.app.R
import com.flowsync.app.data.AppDatabase
import com.flowsync.app.data.ConditionEntity
import com.flowsync.app.data.DestType
import com.flowsync.app.data.DestinationEntity
import com.flowsync.app.data.Field
import com.flowsync.app.data.Logic
import com.flowsync.app.data.Op
import com.flowsync.app.data.RuleActionEntity
import com.flowsync.app.data.RuleEntity
import com.flowsync.app.data.SettingsStore
import com.flowsync.app.forward.ActionRunner
import com.flowsync.app.forward.OutgoingMessage
import com.flowsync.app.forward.SendResult
import com.flowsync.app.util.Permissions
import kotlinx.coroutines.launch
import java.util.UUID

/** First-run setup: permissions → where to send → what to forward. */
@Composable
fun OnboardingScreen(onFinish: () -> Unit) {
    val context = LocalContext.current
    val db = remember { AppDatabase.get(context) }
    val settings = remember { SettingsStore.get(context) }
    val scope = rememberCoroutineScope()

    var step by remember { mutableIntStateOf(0) }
    var refresh by remember { mutableIntStateOf(0) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { refresh++ }
    val perms = remember(refresh) { Permissions.status(context) }

    var type by remember { mutableStateOf(DestType.TELEGRAM) }
    var token by remember { mutableStateOf("") }
    var target by remember { mutableStateOf("") }
    var savedDestId by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<Pair<Boolean, String>?>(null) }

    var allSms by remember { mutableStateOf(true) }
    var sender by remember { mutableStateOf("") }

    val errToken = stringResource(R.string.dest_err_token)
    val errChat = stringResource(R.string.dest_err_chat)
    val errPhone = stringResource(R.string.settings_invalid_number)
    val testOk = stringResource(R.string.dest_test_ok)
    val testSender = stringResource(R.string.test_sender)
    val testBody = stringResource(R.string.test_body)
    val savedText = stringResource(R.string.saved)

    fun saveDestination() {
        val t = if (type == DestType.SMS) target.filter { it.isDigit() || it == '+' } else target.trim()
        val problem = when (type) {
            DestType.TELEGRAM -> when {
                !token.trim().matches(Regex("^\\d+:[A-Za-z0-9_-]{20,}$")) -> errToken
                !t.matches(Regex("^-?\\d{3,20}$")) -> errChat
                else -> null
            }
            else -> if (t.matches(Regex("^\\+?[0-9]{6,15}$"))) null else errPhone
        }
        if (problem != null) {
            message = false to problem
            return
        }
        val id = savedDestId ?: UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        val dest = DestinationEntity(
            id = id,
            name = if (type == DestType.TELEGRAM) "Telegram" else t,
            type = type,
            enabled = true,
            target = t,
            createdAt = now,
            updatedAt = now,
            verifiedAt = null,
        )
        busy = true
        scope.launch {
            db.destinationDao().upsert(dest)
            if (type == DestType.TELEGRAM) settings.setSecret(id, token.trim())
            savedDestId = id
            message = if (type == DestType.TELEGRAM) {
                val result = ActionRunner.run(
                    context.applicationContext, dest,
                    OutgoingMessage(UUID.randomUUID().toString(), testSender, testBody, now, -1, -1, "Setup"),
                )
                if (result == SendResult.Ok) {
                    db.destinationDao().markVerified(id, System.currentTimeMillis())
                    true to testOk
                } else {
                    false to when (result) {
                        is SendResult.Fail -> result.reason
                        is SendResult.Retry -> result.reason
                        else -> "?"
                    }
                }
            } else {
                true to savedText
            }
            busy = false
        }
    }

    fun finish() {
        val destId = savedDestId
        if (destId == null) {
            onFinish()
            return
        }
        scope.launch {
            val now = System.currentTimeMillis()
            val ruleId = UUID.randomUUID().toString()
            val conditions = if (allSms || sender.isBlank()) emptyList() else listOf(
                ConditionEntity(UUID.randomUUID().toString(), ruleId, Field.SENDER, Op.EQUALS, sender.trim(), false, 0)
            )
            db.ruleDao().save(
                RuleEntity(
                    id = ruleId,
                    name = if (conditions.isEmpty()) "All SMS" else sender.trim(),
                    enabled = true,
                    priority = 100,
                    logic = Logic.AND,
                    createdAt = now,
                    updatedAt = now,
                ),
                conditions,
                listOf(RuleActionEntity(UUID.randomUUID().toString(), ruleId, destId, 0)),
            )
            onFinish()
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        BrandHeader()
        Text(
            stringResource(R.string.setup_step, step + 1, 3),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
        )

        when (step) {
            0 -> {
                Text(stringResource(R.string.setup_perm_title), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                Hint(stringResource(R.string.setup_perm_desc))
                SectionCard {
                    perms.forEach { p ->
                        Row(Modifier.fillMaxWidth()) {
                            Text(stringResource(p.label), modifier = Modifier.weight(1f))
                            Text(
                                stringResource(if (p.granted) R.string.perm_granted else R.string.perm_missing),
                                color = if (p.granted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                    if (perms.any { !it.granted }) {
                        Button(onClick = { launcher.launch(Permissions.required()) }, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.perm_grant_btn))
                        }
                    }
                    OutlinedButton(onClick = { Permissions.openBatterySettings(context) }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.battery_btn))
                    }
                    Hint(stringResource(R.string.battery_oem))
                }
                Button(onClick = { step = 1 }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.setup_next)) }
            }

            1 -> {
                Text(stringResource(R.string.setup_dest_title), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = type == DestType.TELEGRAM,
                        onClick = { type = DestType.TELEGRAM; message = null },
                        label = { Text(stringResource(R.string.dest_type_telegram)) },
                    )
                    FilterChip(
                        selected = type == DestType.SMS,
                        onClick = { type = DestType.SMS; message = null },
                        label = { Text(stringResource(R.string.dest_type_sms)) },
                    )
                }
                SectionCard {
                    if (type == DestType.TELEGRAM) {
                        OutlinedTextField(
                            value = token,
                            onValueChange = { token = it.trim() },
                            label = { Text(stringResource(R.string.settings_tg_token)) },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = target,
                            onValueChange = { target = it.trim() },
                            label = { Text(stringResource(R.string.settings_tg_chat)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Hint(stringResource(R.string.settings_tg_help))
                    } else {
                        OutlinedTextField(
                            value = target,
                            onValueChange = { target = it },
                            label = { Text(stringResource(R.string.dest_phone)) },
                            placeholder = { Text(stringResource(R.string.settings_number_hint)) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Hint(stringResource(R.string.settings_sms_cost))
                    }
                    FilledTonalButton(enabled = !busy, onClick = { saveDestination() }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(if (busy) R.string.dest_testing else if (type == DestType.TELEGRAM) R.string.dest_test else R.string.save))
                    }
                    message?.let { (ok, text) ->
                        Text(text, color = if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { step = 0 }) { Text(stringResource(R.string.back)) }
                    TextButton(onClick = onFinish) { Text(stringResource(R.string.setup_skip)) }
                    Button(enabled = savedDestId != null, onClick = { step = 2 }, modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.setup_next))
                    }
                }
            }

            else -> {
                Text(stringResource(R.string.setup_rule_title), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                SectionCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = allSms, onClick = { allSms = true })
                        Text(stringResource(R.string.setup_all_sms))
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = !allSms, onClick = { allSms = false })
                        Text(stringResource(R.string.setup_one_sender))
                    }
                    if (!allSms) {
                        OutlinedTextField(
                            value = sender,
                            onValueChange = { sender = it.take(60) },
                            placeholder = { Text(stringResource(R.string.cond_sender_hint)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Hint(stringResource(R.string.setup_rule_hint))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { step = 1 }) { Text(stringResource(R.string.back)) }
                    Button(
                        enabled = allSms || sender.isNotBlank(),
                        onClick = { finish() },
                        modifier = Modifier.weight(1f),
                    ) { Text(stringResource(R.string.setup_finish)) }
                }
            }
        }
    }
}

package com.flowsync.app.ui

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.flowsync.app.R
import com.flowsync.app.data.AppDatabase
import com.flowsync.app.data.DestConfig
import com.flowsync.app.data.DestType
import com.flowsync.app.data.DestinationEntity
import com.flowsync.app.data.SettingsStore
import com.flowsync.app.forward.ActionRunner
import com.flowsync.app.forward.OutgoingMessage
import com.flowsync.app.forward.SendResult
import com.flowsync.app.forward.WebhookSender
import kotlinx.coroutines.launch
import java.util.UUID

private val PHONE_REGEX = Regex("^\\+?[0-9]{6,15}$")

@Composable
fun DestinationEditorScreen(nav: Nav, id: String?, newType: String?) {
    val context = LocalContext.current
    val db = remember { AppDatabase.get(context) }
    val settings = remember { SettingsStore.get(context) }
    val scope = rememberCoroutineScope()
    val destId = remember { id ?: UUID.randomUUID().toString() }

    var loaded by remember { mutableStateOf(id == null) }
    var existing by remember { mutableStateOf<DestinationEntity?>(null) }
    var type by remember { mutableStateOf(newType ?: DestType.TELEGRAM) }
    var name by remember { mutableStateOf("") }
    var target by remember { mutableStateOf("") }
    var token by remember { mutableStateOf("") }
    var showToken by remember { mutableStateOf(false) }
    var enabled by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var testing by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    var deleteUses by remember { mutableIntStateOf(-1) }
    var template by remember { mutableStateOf("") }
    var smtpHost by remember { mutableStateOf("smtp.gmail.com") }
    var smtpPort by remember { mutableStateOf("465") }
    var smtpUser by remember { mutableStateOf("") }
    var fallbackId by remember { mutableStateOf("") }
    val allDestinations by remember { db.destinationDao().observeAll() }.collectAsState(initial = emptyList())

    LaunchedEffect(id) {
        if (id != null) {
            val d = db.destinationDao().get(id)
            if (d == null) {
                nav.pop()
                return@LaunchedEffect
            }
            existing = d
            type = d.type
            name = d.name
            target = d.target
            enabled = d.enabled
            token = settings.secret(d.id)
            val cfg = DestConfig.parse(d.config)
            template = cfg.template
            smtpHost = cfg.host
            smtpPort = cfg.port.toString()
            smtpUser = cfg.user
            fallbackId = cfg.fallbackId
            loaded = true
        }
    }

    val errName = stringResource(R.string.dest_err_name)
    val errToken = stringResource(R.string.dest_err_token)
    val errChat = stringResource(R.string.dest_err_chat)
    val errPhone = stringResource(R.string.settings_invalid_number)
    val errUrl = stringResource(R.string.dest_err_url)
    val errEmail = stringResource(R.string.dest_err_email)
    val errSmtp = stringResource(R.string.dest_err_smtp)
    val errPassword = stringResource(R.string.dest_err_password)
    val emailRegex = Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")
    val msgSaved = stringResource(R.string.saved)
    val testSender = stringResource(R.string.test_sender)
    val testBody = stringResource(R.string.test_body)
    val testOk = stringResource(R.string.dest_test_ok)

    fun cleanTarget(): String = when (type) {
        DestType.SMS -> target.filter { it.isDigit() || it == '+' }
        else -> target.trim()
    }

    fun validate(): String? {
        if (name.isBlank()) return errName
        val t = cleanTarget()
        return when (type) {
            DestType.TELEGRAM -> when {
                !token.trim().matches(Regex("^\\d+:[A-Za-z0-9_-]{20,}$")) -> errToken
                !t.matches(Regex("^-?\\d{3,20}$")) && !t.startsWith("@") -> errChat
                else -> null
            }
            DestType.SMS -> if (PHONE_REGEX.matches(t)) null else errPhone
            DestType.WEBHOOK -> if (WebhookSender.isValidUrl(t)) null else errUrl
            DestType.EMAIL -> when {
                !emailRegex.matches(t) -> errEmail
                smtpHost.isBlank() || (smtpPort.toIntOrNull() ?: 0) !in 1..65535 -> errSmtp
                !emailRegex.matches(smtpUser.trim()) -> errEmail
                token.isBlank() -> errPassword
                else -> null
            }
            else -> null
        }
    }

    /** Saves and returns the stored destination, or null if the form is invalid. */
    suspend fun persist(): DestinationEntity? {
        val problem = validate()
        if (problem != null) {
            error = problem
            return null
        }
        error = null
        val now = System.currentTimeMillis()
        val t = cleanTarget()
        val changedTarget = existing?.target != t
        val entity = DestinationEntity(
            id = destId,
            name = name.trim(),
            type = type,
            enabled = enabled,
            target = t,
            createdAt = existing?.createdAt ?: now,
            updatedAt = now,
            verifiedAt = if (changedTarget) null else existing?.verifiedAt,
            config = DestConfig(
                template = template.trim(),
                host = smtpHost.trim(),
                port = smtpPort.toIntOrNull() ?: 465,
                user = smtpUser.trim(),
                fallbackId = fallbackId,
            ).toJson(),
        )
        db.destinationDao().upsert(entity)
        if (type == DestType.TELEGRAM || type == DestType.EMAIL) settings.setSecret(destId, token.trim())
        existing = entity
        target = t
        return entity
    }

    val titleRes = when (type) {
        DestType.SMS -> R.string.dest_type_sms
        DestType.WEBHOOK -> R.string.dest_type_webhook
        DestType.EMAIL -> R.string.dest_type_email
        else -> R.string.dest_type_telegram
    }

    Column(Modifier.fillMaxSize()) {
        BackBar(stringResource(titleRes), onBack = { nav.pop() })
        if (loaded) Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            SectionCard {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(40) },
                    label = { Text(stringResource(R.string.dest_name)) },
                    placeholder = { Text(stringResource(R.string.dest_name_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                SwitchRow(stringResource(R.string.dest_enabled), enabled) { enabled = it }
            }

            SectionCard {
                when (type) {
                    DestType.TELEGRAM -> {
                        OutlinedTextField(
                            value = token,
                            onValueChange = { token = it.trim(); testResult = null },
                            label = { Text(stringResource(R.string.settings_tg_token)) },
                            singleLine = true,
                            visualTransformation = if (showToken) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = {
                                TextButton(onClick = { showToken = !showToken }) {
                                    Text(stringResource(if (showToken) R.string.hide else R.string.show))
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = target,
                            onValueChange = { target = it.trim(); testResult = null },
                            label = { Text(stringResource(R.string.settings_tg_chat)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Hint(stringResource(R.string.settings_tg_help))
                        Hint(stringResource(R.string.dest_tg_group_help))
                    }
                    DestType.SMS -> {
                        OutlinedTextField(
                            value = target,
                            onValueChange = { target = it; testResult = null },
                            label = { Text(stringResource(R.string.dest_phone)) },
                            placeholder = { Text(stringResource(R.string.settings_number_hint)) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Hint(stringResource(R.string.settings_sms_cost))
                    }
                    DestType.EMAIL -> {
                        OutlinedTextField(
                            value = target,
                            onValueChange = { target = it.trim(); testResult = null },
                            label = { Text(stringResource(R.string.dest_email_to)) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = smtpUser,
                            onValueChange = { smtpUser = it.trim(); testResult = null },
                            label = { Text(stringResource(R.string.dest_email_from)) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = token,
                            onValueChange = { token = it.replace(" ", ""); testResult = null },
                            label = { Text(stringResource(R.string.dest_email_password)) },
                            singleLine = true,
                            visualTransformation = if (showToken) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = {
                                TextButton(onClick = { showToken = !showToken }) {
                                    Text(stringResource(if (showToken) R.string.hide else R.string.show))
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Hint(stringResource(R.string.dest_email_help))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = smtpHost,
                                onValueChange = { smtpHost = it.trim(); testResult = null },
                                label = { Text(stringResource(R.string.dest_smtp_host)) },
                                singleLine = true,
                                modifier = Modifier.weight(2f),
                            )
                            OutlinedTextField(
                                value = smtpPort,
                                onValueChange = { v -> smtpPort = v.filter { it.isDigit() }.take(5); testResult = null },
                                label = { Text(stringResource(R.string.dest_smtp_port)) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                    else -> {
                        OutlinedTextField(
                            value = target,
                            onValueChange = { target = it.trim(); testResult = null },
                            label = { Text(stringResource(R.string.dest_url)) },
                            placeholder = { Text("https://example.com/flowsync") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Hint(stringResource(R.string.dest_webhook_help))
                    }
                }
            }

            if (type != DestType.WEBHOOK) {
                SectionCard(title = stringResource(R.string.template_title)) {
                    OutlinedTextField(
                        value = template,
                        onValueChange = { template = it.take(1000) },
                        placeholder = { Text(stringResource(R.string.template_placeholder)) },
                        minLines = 3,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Hint(stringResource(R.string.template_help))
                }
            }

            val others = allDestinations.filter { it.id != destId }
            if (others.isNotEmpty()) {
                SectionCard(title = stringResource(R.string.fallback_title)) {
                    val none = stringResource(R.string.fallback_none)
                    OptionPicker(
                        options = listOf("") + others.map { it.id },
                        selected = if (others.any { it.id == fallbackId }) fallbackId else "",
                        label = { key -> others.firstOrNull { it.id == key }?.let { it.name + " · " + destTypeLabel(it.type) } ?: none },
                        onSelect = { fallbackId = it },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Hint(stringResource(R.string.fallback_hint))
                }
            }

            error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }

            FilledTonalButton(
                enabled = !testing,
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    scope.launch {
                        val dest = persist() ?: return@launch
                        testing = true
                        testResult = null
                        val msg = OutgoingMessage(
                            id = UUID.randomUUID().toString(),
                            sender = testSender,
                            body = testBody,
                            time = System.currentTimeMillis(),
                            slot = -1,
                            subId = -1,
                            ruleName = "Test",
                        )
                        val result = ActionRunner.run(context.applicationContext, dest, msg)
                        testResult = when (result) {
                            SendResult.Ok -> {
                                db.destinationDao().markVerified(dest.id, System.currentTimeMillis())
                                db.destinationDao().get(dest.id)?.let { fresh ->
                                    existing = fresh
                                    target = fresh.target
                                }
                                true to testOk
                            }
                            is SendResult.Retry -> false to result.reason
                            is SendResult.Fail -> false to result.reason
                            is SendResult.Migrated -> false to result.newChatId
                        }
                        testing = false
                    }
                },
            ) { Text(stringResource(if (testing) R.string.dest_testing else R.string.dest_test)) }

            testResult?.let { (ok, text) ->
                Text(
                    text,
                    color = if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }

            Button(
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    scope.launch {
                        if (persist() != null) {
                            Toast.makeText(context, msgSaved, Toast.LENGTH_SHORT).show()
                            nav.pop()
                        }
                    }
                },
            ) { Text(stringResource(R.string.save)) }

            if (existing != null) {
                TextButton(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { scope.launch { deleteUses = db.destinationDao().rulesUsing(destId) } },
                ) { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) }
            }
        }
    }

    if (deleteUses >= 0) {
        AlertDialog(
            onDismissRequest = { deleteUses = -1 },
            title = { Text(stringResource(R.string.dest_delete_title)) },
            text = {
                Text(
                    if (deleteUses > 0) stringResource(R.string.dest_delete_used, deleteUses)
                    else stringResource(R.string.dest_delete_text),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    deleteUses = -1
                    scope.launch {
                        db.destinationDao().delete(destId)
                        settings.removeSecret(destId)
                        nav.pop()
                    }
                }) { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { deleteUses = -1 }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

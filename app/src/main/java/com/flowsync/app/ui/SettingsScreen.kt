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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.flowsync.app.R
import com.flowsync.app.data.SettingsStore

private val PHONE_REGEX = Regex("^\\+?[0-9]{6,15}$")

@Composable
fun SettingsScreen() {
    val context = LocalContext.current
    val store = remember { SettingsStore.get(context) }

    var tgEnabled by remember { mutableStateOf(store.telegramEnabled) }
    var token by remember { mutableStateOf(store.telegramToken) }
    var chatId by remember { mutableStateOf(store.telegramChatId) }
    var showToken by remember { mutableStateOf(false) }

    var smsEnabled by remember { mutableStateOf(store.smsEnabled) }
    val numbers = remember { mutableStateListOf<String>().apply { addAll(store.phoneNumbers) } }
    var newNumber by remember { mutableStateOf("") }
    var numberError by remember { mutableStateOf(false) }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            stringResource(R.string.tab_settings),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
        )

        SectionCard(title = stringResource(R.string.settings_telegram)) {
            SwitchRow(stringResource(R.string.settings_tg_enable), tgEnabled) { tgEnabled = it }
            OutlinedTextField(
                value = token,
                onValueChange = { token = it.trim() },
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
                value = chatId,
                onValueChange = { chatId = it.trim() },
                label = { Text(stringResource(R.string.settings_tg_chat)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                stringResource(R.string.settings_tg_help),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        SectionCard(title = stringResource(R.string.settings_sms)) {
            SwitchRow(stringResource(R.string.settings_sms_enable), smsEnabled) { smsEnabled = it }
            Text(
                stringResource(R.string.settings_sms_cost),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            numbers.forEach { number ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(number, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    IconButton(onClick = { numbers.remove(number) }) {
                        Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.settings_remove))
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = newNumber,
                    onValueChange = {
                        newNumber = it
                        numberError = false
                    },
                    placeholder = { Text(stringResource(R.string.settings_number_hint)) },
                    singleLine = true,
                    isError = numberError,
                    supportingText = if (numberError) {
                        { Text(stringResource(R.string.settings_invalid_number)) }
                    } else null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = {
                    val clean = newNumber.filter { it.isDigit() || it == '+' }
                    if (PHONE_REGEX.matches(clean)) {
                        if (clean !in numbers) numbers.add(clean)
                        newNumber = ""
                    } else {
                        numberError = true
                    }
                }) {
                    Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.settings_add))
                }
            }
        }

        Button(
            modifier = Modifier.fillMaxWidth(),
            onClick = {
                store.telegramEnabled = tgEnabled
                store.telegramToken = token.trim()
                store.telegramChatId = chatId.trim()
                store.smsEnabled = smsEnabled
                store.phoneNumbers = numbers.toList()
                Toast.makeText(context, context.getString(R.string.settings_saved), Toast.LENGTH_SHORT).show()
            },
        ) { Text(stringResource(R.string.settings_save)) }
    }
}

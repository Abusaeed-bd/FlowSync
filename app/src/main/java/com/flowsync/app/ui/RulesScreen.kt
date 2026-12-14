package com.flowsync.app.ui

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.flowsync.app.engine.Presets
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.flowsync.app.R
import com.flowsync.app.data.AppDatabase
import com.flowsync.app.data.ConditionEntity
import com.flowsync.app.data.Field
import com.flowsync.app.data.Logic
import com.flowsync.app.data.Op
import kotlinx.coroutines.launch

@Composable
fun RulesScreen(nav: Nav) {
    val context = LocalContext.current
    val db = remember { AppDatabase.get(context) }
    val scope = rememberCoroutineScope()

    val rules by remember { db.ruleDao().observeAll() }.collectAsState(initial = null)
    val conditions by remember { db.ruleDao().observeAllConditions() }.collectAsState(initial = emptyList())
    val actions by remember { db.ruleDao().observeAllActions() }.collectAsState(initial = emptyList())
    val destinations by remember { db.destinationDao().observeAll() }.collectAsState(initial = emptyList())
    val destNames = destinations.associate { it.id to it.name }
    var showPresets by remember { mutableStateOf(false) }

    if (showPresets) {
        AlertDialog(
            onDismissRequest = { showPresets = false },
            title = { Text(stringResource(R.string.presets_title)) },
            text = {
                Column {
                    Hint(stringResource(R.string.presets_hint))
                    Presets.ALL.forEach { preset ->
                        TextButton(
                            onClick = {
                                showPresets = false
                                nav.push("rule/preset/${preset.key}")
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text(preset.name, modifier = Modifier.fillMaxWidth()) }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { showPresets = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            ScreenTitle(stringResource(R.string.tab_rules)) {
                TextButton(onClick = { showPresets = true }) { Text(stringResource(R.string.presets_title)) }
            }
            val list = rules
            when {
                list == null -> {}
                list.isEmpty() -> EmptyState(
                    stringResource(R.string.rules_empty),
                    stringResource(R.string.rule_create),
                ) { nav.push("rule/new") }
                else -> LazyColumn(
                    contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(list, key = { it.id }) { rule ->
                        val ruleConditions = conditions.filter { it.ruleId == rule.id }
                        val ruleDests = actions.filter { it.ruleId == rule.id }.mapNotNull { destNames[it.destinationId] }
                        SectionCard(onClick = { nav.push("rule/${rule.id}") }) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    rule.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Switch(
                                    checked = rule.enabled,
                                    onCheckedChange = { on ->
                                        if (on && ruleDests.isEmpty()) {
                                            Toast.makeText(context, context.getString(R.string.rule_need_destination), Toast.LENGTH_SHORT).show()
                                        } else {
                                            scope.launch { db.ruleDao().setEnabled(rule.id, on, System.currentTimeMillis()) }
                                        }
                                    },
                                )
                            }
                            Text(
                                conditionSummary(rule.logic, ruleConditions),
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val extra = optionsSummary(rule.options)
                            if (extra.isNotEmpty()) Hint(extra)
                            Hint(
                                if (ruleDests.isEmpty()) stringResource(R.string.rule_no_destinations)
                                else "→ " + ruleDests.joinToString(", "),
                            )
                        }
                    }
                }
            }
        }
        if (!rules.isNullOrEmpty()) {
            ExtendedFloatingActionButton(
                onClick = { nav.push("rule/new") },
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text(stringResource(R.string.rule_new)) },
                modifier = Modifier.align(Alignment.BottomEnd).padding(20.dp),
            )
        }
    }
}

@Composable
fun conditionSummary(logic: String, conditions: List<ConditionEntity>): String {
    if (conditions.isEmpty()) return stringResource(R.string.rule_all_messages)
    val joiner = " " + stringResource(if (logic == Logic.OR) R.string.logic_or_short else R.string.logic_and_short) + " "
    val parts = conditions.take(3).map { "${fieldLabel(it.field)} ${opLabel(it.operator)} “${it.value}”" }
    val more = if (conditions.size > 3) " +${conditions.size - 3}" else ""
    return parts.joinToString(joiner) + more
}

@Composable
fun fieldLabel(field: String): String =
    stringResource(if (field == Field.SENDER) R.string.field_sender else R.string.field_body)

@Composable
fun opLabel(op: String): String = stringResource(
    when (op) {
        Op.EQUALS -> R.string.op_equals
        Op.NOT_CONTAINS -> R.string.op_not_contains
        Op.STARTS_WITH -> R.string.op_starts_with
        Op.ENDS_WITH -> R.string.op_ends_with
        Op.REGEX -> R.string.op_regex
        else -> R.string.op_contains
    }
)

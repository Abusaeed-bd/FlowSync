package com.flowsync.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.flowsync.app.R
import com.flowsync.app.data.AppDatabase
import com.flowsync.app.data.DestType

@Composable
fun DestinationsScreen(nav: Nav) {
    val context = LocalContext.current
    val db = remember { AppDatabase.get(context) }
    val destinations by remember { db.destinationDao().observeAll() }.collectAsState(initial = emptyList())

    Column(Modifier.fillMaxSize()) {
        BackBar(stringResource(R.string.dest_title), onBack = { nav.pop() })
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (destinations.isEmpty()) Hint(stringResource(R.string.dest_none_yet))
            destinations.forEach { d ->
                SectionCard(onClick = { nav.push("dest/${d.id}") }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            d.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Hint(stringResource(if (d.enabled) R.string.dest_on else R.string.dest_disabled))
                    }
                    Hint(
                        destTypeLabel(d.type) + " · " + d.target.take(40) +
                            if (d.verifiedAt != null) "  ✓ " + stringResource(R.string.dest_verified) else "",
                    )
                }
            }

            SectionCard(title = stringResource(R.string.dest_add)) {
                Hint(stringResource(R.string.dest_add_hint))
                listOf(DestType.TELEGRAM, DestType.SMS, DestType.WEBHOOK).forEach { type ->
                    OutlinedButton(onClick = { nav.push("dest/new/$type") }, modifier = Modifier.fillMaxWidth()) {
                        Text("+ " + destTypeLabel(type))
                    }
                }
            }
        }
    }
}

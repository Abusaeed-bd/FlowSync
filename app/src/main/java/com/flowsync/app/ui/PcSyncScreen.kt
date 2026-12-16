package com.flowsync.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.flowsync.app.R
import com.flowsync.app.data.SettingsStore
import com.flowsync.app.forward.CatchUp
import com.flowsync.app.web.WebSyncService

@Composable
fun PcSyncScreen(nav: Nav) {
    val context = LocalContext.current
    val settings = remember { SettingsStore.get(context) }
    val running = WebSyncService.running.value
    val url = WebSyncService.address.value
    var keyVersion by remember { mutableIntStateOf(0) }
    val key = remember(keyVersion, running) { settings.webSyncKey }

    Column(Modifier.fillMaxSize()) {
        BackBar(stringResource(R.string.web_title), onBack = { nav.pop() })
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            SectionCard {
                Text(stringResource(R.string.web_desc), style = MaterialTheme.typography.bodyMedium)
                if (!CatchUp.canRead(context)) Hint(stringResource(R.string.web_need_read), color = MaterialTheme.colorScheme.error)
                if (running) {
                    Button(onClick = { WebSyncService.stop(context.applicationContext) }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.web_stop))
                    }
                } else {
                    Button(onClick = { WebSyncService.start(context.applicationContext) }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.web_start))
                    }
                }
            }

            if (running) {
                SectionCard(title = stringResource(R.string.web_open_on_pc)) {
                    Text(
                        url ?: stringResource(R.string.web_no_wifi),
                        fontFamily = FontFamily.Monospace, fontSize = 20.sp, fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Hint(stringResource(R.string.web_key_label))
                    Text(key, fontFamily = FontFamily.Monospace, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                    Hint(stringResource(R.string.web_steps))
                }
            }

            SectionCard(title = stringResource(R.string.security_title)) {
                Hint(stringResource(R.string.web_security))
                OutlinedButton(
                    onClick = {
                        settings.webSyncKey = WebSyncService.newKey()
                        keyVersion++
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(R.string.web_new_key)) }
            }
        }
    }
}

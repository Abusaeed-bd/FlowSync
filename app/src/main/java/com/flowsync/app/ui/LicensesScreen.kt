package com.flowsync.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.flowsync.app.R

private val LIBRARIES = listOf(
    "AndroidX Core, Activity, Lifecycle" to "Apache-2.0",
    "Jetpack Compose & Material 3" to "Apache-2.0",
    "Room" to "Apache-2.0",
    "WorkManager" to "Apache-2.0",
    "AndroidX Security Crypto" to "Apache-2.0",
    "Kotlin standard library" to "Apache-2.0",
    "kotlinx.coroutines" to "Apache-2.0",
)

@Composable
fun LicensesScreen(nav: Nav) {
    val context = LocalContext.current
    var fullText by remember { mutableStateOf<String?>(null) }

    fun show(resId: Int) {
        fullText = try {
            context.resources.openRawResource(resId).bufferedReader().use { it.readText() }
        } catch (e: Exception) {
            null
        }
    }

    Column(Modifier.fillMaxSize()) {
        BackBar(stringResource(R.string.licenses_title), onBack = { if (fullText != null) fullText = null else nav.pop() })
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            val text = fullText
            if (text != null) {
                Text(text, fontFamily = FontFamily.Monospace, fontSize = 11.sp, lineHeight = 15.sp)
            } else {
                SectionCard(title = "FlowSync") {
                    Text(stringResource(R.string.copyright_line), style = MaterialTheme.typography.bodyMedium)
                    Hint(stringResource(R.string.gpl_notice))
                    Hint(stringResource(R.string.source_link))
                    OutlinedButton(onClick = { show(R.raw.license_gpl3) }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.licenses_view_gpl))
                    }
                }
                SectionCard(title = stringResource(R.string.licenses_libraries)) {
                    LIBRARIES.forEach { (name, license) ->
                        Column {
                            Text(name, style = MaterialTheme.typography.bodyLarge)
                            Hint(license)
                        }
                    }
                    OutlinedButton(onClick = { show(R.raw.license_apache2) }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.licenses_view_apache))
                    }
                }
            }
        }
    }
}

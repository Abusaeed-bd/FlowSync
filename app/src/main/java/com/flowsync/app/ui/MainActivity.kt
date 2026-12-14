package com.flowsync.app.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.flowsync.app.R
import com.flowsync.app.engine.LegacyMigration
import com.flowsync.app.ui.theme.FlowSyncTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            FlowSyncTheme { FlowSyncRoot() }
        }
    }
}

/** Simple navigation: four tabs, plus a stack of full-screen editors on top. */
class Nav(private val get: () -> String, private val set: (String) -> Unit) {
    val stack: List<String> get() = get().split("|").filter { it.isNotEmpty() }
    fun push(route: String) = set((stack + route).joinToString("|"))
    fun pop() = set(stack.dropLast(1).joinToString("|"))
}

@Composable
private fun FlowSyncRoot() {
    val context = LocalContext.current
    LaunchedEffect(Unit) { LegacyMigration.ensure(context.applicationContext) }

    var tab by rememberSaveable { mutableIntStateOf(0) }
    var stackText by rememberSaveable { mutableStateOf("") }
    val nav = Nav({ stackText }, { stackText = it })
    val top = nav.stack.lastOrNull()

    if (top != null) {
        BackHandler { nav.pop() }
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Box(Modifier.fillMaxSize().safeDrawingPadding()) {
                when {
                    top == "destinations" -> DestinationsScreen(nav)
                    top.startsWith("dest/new/") -> DestinationEditorScreen(nav, id = null, newType = top.removePrefix("dest/new/"))
                    top.startsWith("dest/") -> DestinationEditorScreen(nav, id = top.removePrefix("dest/"), newType = null)
                    top == "rule/new" -> RuleEditorScreen(nav, id = null)
                    top.startsWith("rule/") -> RuleEditorScreen(nav, id = top.removePrefix("rule/"))
                    else -> LaunchedEffect(top) { nav.pop() }
                }
            }
        }
        return
    }

    val tabs = listOf(
        Triple(R.string.tab_home, Icons.Filled.Home, 0),
        Triple(R.string.tab_rules, Icons.AutoMirrored.Filled.List, 1),
        Triple(R.string.tab_activity, Icons.Filled.Notifications, 2),
        Triple(R.string.tab_settings, Icons.Filled.Settings, 3),
    )
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                tabs.forEach { (label, icon, index) ->
                    NavigationBarItem(
                        selected = tab == index,
                        onClick = { tab = index },
                        icon = { Icon(icon, contentDescription = null) },
                        label = { Text(stringResource(label)) },
                    )
                }
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when (tab) {
                0 -> HomeScreen(nav, openTab = { tab = it })
                1 -> RulesScreen(nav)
                2 -> ActivityScreen()
                else -> SettingsScreen(nav)
            }
        }
    }
}

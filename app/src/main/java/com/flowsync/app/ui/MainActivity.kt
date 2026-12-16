package com.flowsync.app.ui

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.os.Bundle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Button
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.flowsync.app.data.AppDatabase
import com.flowsync.app.data.SettingsStore
import com.flowsync.app.data.UiPrefs
import com.flowsync.app.forward.CatchUp
import com.flowsync.app.health.CatchUpWorker
import com.flowsync.app.health.HealthWorker
import com.flowsync.app.service.AlwaysOnService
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
    override fun attachBaseContext(newBase: Context) {
        // Use the language chosen in Settings (or the phone's language).
        super.attachBaseContext(UiPrefs.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        UiPrefs.load(this)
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
    val settings = remember { SettingsStore.get(context) }
    // null = still checking; existing users with destinations skip the first-run setup.
    var onboarded by remember { mutableStateOf<Boolean?>(if (settings.onboarded) true else null) }
    LaunchedEffect(Unit) {
        LegacyMigration.ensure(context.applicationContext)
        HealthWorker.schedule(context.applicationContext)
        CatchUpWorker.schedule(context.applicationContext)
        com.flowsync.app.ledger.Ledger.scheduleSummary(context.applicationContext)
        AlwaysOnService.startIfEnabled(context.applicationContext)
        CatchUp.scan(context.applicationContext)
        if (onboarded == null) {
            val hasSetup = AppDatabase.get(context).destinationDao().all().isNotEmpty()
            if (hasSetup) settings.onboarded = true
            onboarded = hasSetup
        }
    }

    // App lock: ask for the phone's screen lock on open and after 30 s in the background.
    var unlocked by rememberSaveable { mutableStateOf(false) }
    var backgroundSince by remember { mutableLongStateOf(0L) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> backgroundSince = System.currentTimeMillis()
                Lifecycle.Event.ON_START -> {
                    if (backgroundSince > 0 && System.currentTimeMillis() - backgroundSince > 30_000) unlocked = false
                    backgroundSince = 0L
                }
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    if (settings.appLock && !unlocked) {
        LockScreen(onUnlocked = { unlocked = true })
        return
    }
    when (onboarded) {
        null -> {
            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {}
            return
        }
        false -> {
            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                Box(Modifier.fillMaxSize().safeDrawingPadding()) {
                    OnboardingScreen(onFinish = {
                        settings.onboarded = true
                        onboarded = true
                    })
                }
            }
            return
        }
        else -> {}
    }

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
                    top == "licenses" -> LicensesScreen(nav)
                    top == "ledger" -> LedgerScreen(nav)
                    top == "pcsync" -> PcSyncScreen(nav)
                    top == "rule/new" -> RuleEditorScreen(nav, id = null)
                    top.startsWith("rule/preset/") -> RuleEditorScreen(nav, id = null, presetKey = top.removePrefix("rule/preset/"))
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

@Composable
private fun LockScreen(onUnlocked: () -> Unit) {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (it.resultCode == Activity.RESULT_OK) onUnlocked()
    }
    val title = stringResource(R.string.app_name)
    val desc = stringResource(R.string.lock_prompt)
    fun ask() {
        val km = context.getSystemService(KeyguardManager::class.java)
        @Suppress("DEPRECATION")
        val intent = km?.createConfirmDeviceCredentialIntent(title, desc)
        // No screen lock set on the phone: nothing to check against.
        if (intent == null) onUnlocked() else launcher.launch(intent)
    }
    LaunchedEffect(Unit) { ask() }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier.fillMaxSize().padding(32.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            BrandHeader()
            Text(stringResource(R.string.lock_locked), style = MaterialTheme.typography.bodyLarge)
            Button(onClick = { ask() }) { Text(stringResource(R.string.lock_unlock)) }
        }
    }
}

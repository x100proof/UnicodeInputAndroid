package xyz.usr0.unicodeinput

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import rikka.shizuku.Shizuku
import xyz.usr0.unicodeinput.ui.FinderScreen
import xyz.usr0.unicodeinput.ui.MainActions
import xyz.usr0.unicodeinput.ui.MainState
import xyz.usr0.unicodeinput.ui.SettingsScreen
import xyz.usr0.unicodeinput.ui.SetupScreen
import xyz.usr0.unicodeinput.ui.UnicodeInputTheme
import java.util.concurrent.Executors

/**
 * Three screens (ui/): the symbol finder, which is the main page; Settings; and the setup
 * flow, shown on first launch and from "Turn on".
 */
class MainActivity : ComponentActivity() {
    private enum class Screen { FINDER, SETTINGS, SETUP }

    private var state by mutableStateOf(MainState())
    private var screen by mutableStateOf(Screen.FINDER)
    private val updateBg = Executors.newSingleThreadExecutor()
    private val shizukuListener = Shizuku.OnRequestPermissionResultListener { code, _ ->
        if (code == Updater.SHIZUKU_PERMISSION_REQ) runOnUiThread { refresh() }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        Diag.init(this)
        if (SymbolStore.table.size == 0) SymbolStore.reload(this)

        val actions = MainActions(
            openAccessibility = { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
            openAppInfo = {
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
            },
            openUrl = { url -> runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } },
            checkForUpdates = { checkForUpdates(interactive = true) },
            allowShizuku = {
                runCatching { Shizuku.requestPermission(Updater.SHIZUKU_PERMISSION_REQ) }
                    .onFailure { state = state.copy(updateStatus = "Shizuku isn't reachable. Start it first.") }
            },
        )
        // Someone who already turned the service on (before setup existed) needs no setup.
        if (!SymbolStore.setupDone(this) && serviceEnabled()) SymbolStore.setSetupDone(this, true)
        if (savedInstanceState == null && !SymbolStore.setupDone(this)) screen = Screen.SETUP
        setContent {
            UnicodeInputTheme {
                BackHandler(enabled = screen != Screen.FINDER) { screen = Screen.FINDER }
                when (screen) {
                    Screen.FINDER -> FinderScreen(
                        state,
                        onSettings = { screen = Screen.SETTINGS },
                        onSetup = { screen = Screen.SETUP },
                    )
                    Screen.SETTINGS -> SettingsScreen(
                        state, actions,
                        onBack = { screen = Screen.FINDER },
                        onSetup = { screen = Screen.SETUP },
                    )
                    Screen.SETUP -> SetupScreen(state, actions) {
                        SymbolStore.setSetupDone(this, true)
                        screen = Screen.FINDER
                    }
                }
            }
        }

        runCatching { Shizuku.addRequestPermissionResultListener(shizukuListener) }
        // Check once per launch, quietly: no browser and no permission prompt.
        if (savedInstanceState == null && Updater.enabled) checkForUpdates(interactive = false)
    }

    override fun onDestroy() {
        runCatching { Shizuku.removeRequestPermissionResultListener(shizukuListener) }
        super.onDestroy()
    }

    override fun onResume() {
        super.onResume()
        // The service logs when it connects or reloads, so this keeps the status current too.
        Diag.listener = { refresh() }
        refresh()
    }

    override fun onPause() {
        super.onPause()
        Diag.listener = null
    }

    private fun refresh() {
        state = state.copy(
            serviceOn = serviceEnabled(),
            commandCount = SymbolStore.table.size,
            activity = Diag.recent(),
            updatesEnabled = Updater.enabled,
            shizuku = Updater.shizukuState(),
            version = "Version ${BuildConfig.VERSION_NAME} · ${BuildConfig.BUILD_SHA}",
        )
    }

    private fun checkForUpdates(interactive: Boolean) {
        updateBg.execute {
            Updater(this) { msg -> runOnUiThread { state = state.copy(updateStatus = msg) } }
                .checkAndUpdate(interactive)
        }
    }

    private fun serviceEnabled(): Boolean =
        getSystemService(AccessibilityManager::class.java)
            ?.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
            ?.any { it.resolveInfo.serviceInfo.packageName == packageName } == true
}

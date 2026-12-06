package com.jio.franklin.settings

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jio.franklin.ui.bluetooth.FranklinBluetoothController
import com.jio.franklin.ui.theme.FranklinTvTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/**
 * Main M3E Monochrome Graphite TV Settings Activity (`TvSettingsActivity`).
 * 100% live Android 17 state & real controls.
 */
class TvSettingsActivity : ComponentActivity() {

    private lateinit var bluetoothController: FranklinBluetoothController
    private val settingsState = MutableStateFlow(TvSettingsUiState())
    private var wifiReceiverRegistered = false

    private val wifiScanReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent?) {
            refreshNetworkOnly()
        }
    }

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        bluetoothController.start(autoScan = false)
        SystemTelemetry.triggerWifiScan(this)
        refreshAllTelemetry()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        bluetoothController = FranklinBluetoothController(
            context = this,
            autoPairJioRemote = false,
            hogpOnlyScan = false,
        )

        registerReceiver(
            wifiScanReceiver,
            IntentFilter().apply {
                addAction(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION)
                addAction(WifiManager.WIFI_STATE_CHANGED_ACTION)
                addAction(WifiManager.NETWORK_STATE_CHANGED_ACTION)
            },
            Context.RECEIVER_EXPORTED,
        )
        wifiReceiverRegistered = true

        refreshAllTelemetry()
        applyInitialCategoryFromIntent(intent)

        setContent {
            FranklinTvTheme {
                val ui by settingsState.collectAsStateWithLifecycle()
                val bt by bluetoothController.state.collectAsStateWithLifecycle()

                TvSettingsRoot(
                    uiState = ui,
                    btState = bt,
                    onSelectCategory = { cat ->
                        settingsState.update { it.copy(selectedCategory = cat) }
                        if (cat == SettingsCategory.Network) SystemTelemetry.triggerWifiScan(this)
                        refreshAllTelemetry()
                    },
                    onToggleWifi = { enabled ->
                        SystemTelemetry.setWifiEnabled(this, enabled)
                        settingsState.update { it.copy(network = it.network.copy(wifiEnabled = enabled)) }
                    },
                    onScanWifi = {
                        SystemTelemetry.triggerWifiScan(this)
                        refreshNetworkOnly()
                    },
                    onConnectWifi = { ssid, password, secured ->
                        SystemTelemetry.connectWifi(this, ssid, password, secured)
                        settingsState.update { it.copy(wifiConnectStatus = "Connecting to $ssid...") }
                        refreshNetworkOnly()
                    },
                    onSelectDisplayMode = { modeId ->
                        val lp = window.attributes
                        lp.preferredDisplayModeId = modeId
                        window.attributes = lp
                        refreshAllTelemetry()
                    },
                    onSetMediaVolume = { percent ->
                        val actual = SystemTelemetry.setMediaVolumePercent(this, percent)
                        settingsState.update { it.copy(display = it.display.copy(mediaVolumePercent = actual)) }
                    },
                    onToggleCec = { enabled ->
                        runCatching {
                            Settings.Global.putInt(contentResolver, "hdmi_control_enabled", if (enabled) 1 else 0)
                        }
                        settingsState.update { it.copy(display = it.display.copy(cecEnabled = enabled)) }
                    },
                    onToggleSystemSounds = { enabled ->
                        runCatching {
                            Settings.System.putInt(contentResolver, Settings.System.SOUND_EFFECTS_ENABLED, if (enabled) 1 else 0)
                        }
                        settingsState.update { it.copy(display = it.display.copy(systemSoundsEnabled = enabled)) }
                    },
                    onToggleBluetooth = { enabled -> bluetoothController.setBluetoothEnabled(enabled) },
                    onStartBtScan = { bluetoothController.startScan() },
                    onStopBtScan = { bluetoothController.stopScan() },
                    onPairBtDevice = { dev -> bluetoothController.pairDevice(dev.address, fromActiveAdv = true) },
                    onConnectBtDevice = { dev -> bluetoothController.connectBondedDevice(dev.address) },
                    onDisconnectBtDevice = { dev -> bluetoothController.disconnectDevice(dev.address) },
                    onForgetBtDevice = { dev -> bluetoothController.forgetDevice(dev.address) },
                    onConfirmBtPairing = { accept -> bluetoothController.respondToPairingConfirmation(accept) },
                    onLaunchDedicatedRemotePair = {
                        runCatching { startActivity(Intent("com.jio.franklin.action.PAIR_REMOTE")) }
                    },
                    onOpenApp = { app ->
                        app.launchIntent?.let { runCatching { startActivity(it) } }
                    },
                    onForceStopApp = { pkg ->
                        SystemTelemetry.forceStopApp(this, pkg)
                    },
                    onUninstallApp = { pkg ->
                        val intent = Intent(Intent.ACTION_DELETE).apply {
                            data = Uri.fromParts("package", pkg, null)
                        }
                        runCatching { startActivity(intent) }
                    },
                    onOpenSystemAppDetails = { pkg ->
                        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                            data = Uri.fromParts("package", pkg, null)
                        }
                        runCatching { startActivity(intent) }
                    },
                    onCycleSleepTimer = {
                        val options = listOf(900_000, 1_800_000, 3_600_000, Int.MAX_VALUE)
                        val cur = settingsState.value.systemPrefs.sleepTimeoutMs
                        val nextIdx = (options.indexOfFirst { it >= cur }.takeIf { it >= 0 } ?: 0) + 1
                        val next = options[nextIdx % options.size]
                        SystemTelemetry.setSleepTimeout(this, next)
                        refreshAllTelemetry()
                    },
                    onToggleScreenSaver = { enabled ->
                        SystemTelemetry.setScreenSaverEnabled(this, enabled)
                        refreshAllTelemetry()
                    },
                    onOpenLanguageSettings = {
                        runCatching { startActivity(Intent(Settings.ACTION_LOCALE_SETTINGS)) }
                    },
                    onToggleAutoTime = { enabled ->
                        SystemTelemetry.setAutoTime(this, enabled)
                        refreshAllTelemetry()
                    },
                    onSelectIme = { imeId ->
                        SystemTelemetry.setActiveIme(this, imeId)
                        refreshAllTelemetry()
                    },
                    onToggleAdb = { enabled ->
                        runCatching {
                            Settings.Global.putInt(contentResolver, Settings.Global.ADB_ENABLED, if (enabled) 1 else 0)
                        }
                        settingsState.update { it.copy(about = it.about.copy(adbEnabled = enabled)) }
                    },
                    onReboot = { reason -> SystemTelemetry.requestReboot(this, reason) },
                )
            }
        }

        val required = arrayOf(
            Manifest.permission.BLUETOOTH_SCAN,
            Manifest.permission.BLUETOOTH_CONNECT,
            Manifest.permission.ACCESS_FINE_LOCATION,
        )
        if (required.any { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }) {
            permissionLauncher.launch(required)
        } else {
            bluetoothController.start(autoScan = false)
            SystemTelemetry.triggerWifiScan(this)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        applyInitialCategoryFromIntent(intent)
    }

    private fun applyInitialCategoryFromIntent(intent: Intent?) {
        val target = when (intent?.action) {
            Settings.ACTION_WIFI_SETTINGS -> SettingsCategory.Network
            Settings.ACTION_BLUETOOTH_SETTINGS -> SettingsCategory.Remotes
            Settings.ACTION_DISPLAY_SETTINGS -> SettingsCategory.Display
            Settings.ACTION_APPLICATION_SETTINGS -> SettingsCategory.Apps
            Settings.ACTION_DEVICE_INFO_SETTINGS -> SettingsCategory.About
            else -> return
        }
        settingsState.update { it.copy(selectedCategory = target) }
    }

    private fun refreshNetworkOnly() {
        val net = SystemTelemetry.readNetwork(this)
        settingsState.update { it.copy(network = net) }
    }

    private fun refreshAllTelemetry() {
        val net = SystemTelemetry.readNetwork(this)
        val disp = SystemTelemetry.readDisplay(this, display)
        val stor = SystemTelemetry.readStorage()
        val apps = SystemTelemetry.readInstalledApps(this)
        val sys = SystemTelemetry.readSystemPrefs(this)
        val about = SystemTelemetry.readAbout(this)
        settingsState.update {
            it.copy(
                network = net,
                display = disp,
                storage = stor,
                apps = apps,
                systemPrefs = sys,
                about = about,
            )
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (wifiReceiverRegistered) {
            runCatching { unregisterReceiver(wifiScanReceiver) }
            wifiReceiverRegistered = false
        }
        if (::bluetoothController.isInitialized) {
            bluetoothController.destroy()
        }
    }
}

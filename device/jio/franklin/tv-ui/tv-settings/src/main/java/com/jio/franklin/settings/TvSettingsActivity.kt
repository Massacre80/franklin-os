package com.jio.franklin.settings

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import android.net.wifi.SupplicantState
import android.net.wifi.WifiManager
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.jio.franklin.ui.bluetooth.FranklinBluetoothController
import com.jio.franklin.ui.theme.FranklinTvTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Main M3E Monochrome Graphite TV Settings Activity (`TvSettingsActivity`).
 * 100% live Android 17 state & real controls.
 */
class TvSettingsActivity : ComponentActivity() {

    private lateinit var bluetoothController: FranklinBluetoothController
    private val settingsState = MutableStateFlow(TvSettingsUiState())
    private var wifiReceiverRegistered = false
    private var categoryRefreshJob: Job? = null

    private val wifiScanReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent?) {
            if (intent?.action == WifiManager.SUPPLICANT_STATE_CHANGED_ACTION) {
                val err = intent.getIntExtra(WifiManager.EXTRA_SUPPLICANT_ERROR, -1)
                if (err == WifiManager.ERROR_AUTHENTICATING) {
                    settingsState.update {
                        it.copy(
                            isWifiConnecting = false,
                            wifiConnectError = "Wrong Wi-Fi password — please try again",
                            wifiConnectStatus = null,
                        )
                    }
                    return
                }
                val supState = intent.getParcelableExtra(WifiManager.EXTRA_NEW_STATE, SupplicantState::class.java)
                val stepText = when (supState) {
                    SupplicantState.ASSOCIATING, SupplicantState.ASSOCIATED -> "Associating with Wi-Fi..."
                    SupplicantState.AUTHENTICATING, SupplicantState.FOUR_WAY_HANDSHAKE, SupplicantState.GROUP_HANDSHAKE -> "Authenticating..."
                    SupplicantState.COMPLETED -> "Obtaining IP address..."
                    else -> null
                }
                if (stepText != null && settingsState.value.isWifiConnecting) {
                    settingsState.update { it.copy(wifiConnectStatus = stepText, wifiConnectError = null) }
                }
            }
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
        WindowCompat.setDecorFitsSystemWindows(window, false)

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
                addAction(WifiManager.SUPPLICANT_STATE_CHANGED_ACTION)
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
                        if (settingsState.value.selectedCategory != cat) {
                            settingsState.update { it.copy(selectedCategory = cat) }
                            refreshCategoryAsync(cat)
                        }
                    },
                    onToggleWifi = { enabled ->
                        SystemTelemetry.setWifiEnabled(this, enabled)
                        settingsState.update { it.copy(network = it.network.copy(wifiEnabled = enabled)) }
                    },
                    onToggleEthernet = { enabled ->
                        SystemTelemetry.setEthernetEnabled(this, enabled)
                        refreshNetworkOnly()
                    },
                    onScanWifi = {
                        SystemTelemetry.triggerWifiScan(this)
                        refreshNetworkOnly()
                    },
                    onConnectWifi = { ssid, password, secured ->
                        settingsState.update {
                            it.copy(
                                isWifiConnecting = true,
                                wifiConnectError = null,
                                wifiConnectStatus = "Connecting to $ssid...",
                            )
                        }
                        SystemTelemetry.connectWifi(
                            context = this,
                            ssid = ssid,
                            passphrase = password,
                            secured = secured,
                            onActionSuccess = {
                                runOnUiThread {
                                    settingsState.update { it.copy(wifiConnectStatus = "Authenticating with $ssid...") }
                                }
                            },
                            onActionFailure = { reason ->
                                runOnUiThread {
                                    settingsState.update {
                                        it.copy(
                                            isWifiConnecting = false,
                                            wifiConnectError = "Connection failed ($reason) — try again",
                                            wifiConnectStatus = null,
                                        )
                                    }
                                }
                            },
                        )
                        refreshNetworkOnly()
                    },
                    onConnectSavedWifi = { ssid, networkId ->
                        settingsState.update {
                            it.copy(
                                isWifiConnecting = true,
                                wifiConnectError = null,
                                wifiConnectStatus = "Connecting to $ssid...",
                            )
                        }
                        SystemTelemetry.connectSavedWifi(
                            context = this,
                            networkId = networkId,
                            onActionSuccess = {
                                runOnUiThread {
                                    settingsState.update { it.copy(wifiConnectStatus = "Connected to $ssid") }
                                    refreshNetworkOnly()
                                }
                            },
                            onActionFailure = { reason ->
                                runOnUiThread {
                                    settingsState.update {
                                        it.copy(
                                            isWifiConnecting = false,
                                            wifiConnectError = "Connection failed ($reason)",
                                            wifiConnectStatus = null,
                                        )
                                    }
                                }
                            },
                        )
                        refreshNetworkOnly()
                    },
                    onDisconnectWifi = {
                        SystemTelemetry.disconnectWifi(this)
                        settingsState.update {
                            it.copy(
                                isWifiConnecting = false,
                                wifiConnectError = null,
                                wifiConnectStatus = "Disconnected from Wi-Fi",
                            )
                        }
                        refreshNetworkOnly()
                    },
                    onForgetWifi = { ssid, networkId ->
                        SystemTelemetry.forgetWifi(this, ssid, networkId)
                        settingsState.update {
                            it.copy(
                                isWifiConnecting = false,
                                wifiConnectError = null,
                                wifiConnectStatus = "Forgot $ssid",
                            )
                        }
                        refreshNetworkOnly()
                    },
                    onSelectDisplayMode = { modeId ->
                        val globalOk = SystemTelemetry.setGlobalDisplayMode(this, display, modeId)
                        if (!globalOk) {
                            val lp = window.attributes
                            lp.preferredDisplayModeId = modeId
                            window.attributes = lp
                        }
                        refreshAllTelemetry()
                    },
                    onSelectHdrMode = { mode ->
                        SystemTelemetry.setHdrConversionMode(this, mode)
                        refreshAllTelemetry()
                    },
                    onSelectMatchFrameRate = { mode ->
                        SystemTelemetry.setMatchFrameRateMode(this, mode)
                        refreshAllTelemetry()
                    },
                    onSelectSurroundMode = { mode ->
                        SystemTelemetry.setSurroundSoundMode(this, mode)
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
                        // Handled natively inside SystemPane Language subpage
                    },
                    onSelectLocale = { locale ->
                        SystemTelemetry.setSystemLocale(locale)
                        refreshAllTelemetry()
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
                        refreshAllTelemetry()
                    },
                    onToggleDevOptions = { enabled ->
                        SystemTelemetry.setDeveloperOptionsEnabled(this, enabled)
                        if (!enabled && settingsState.value.selectedCategory == SettingsCategory.Developer) {
                            settingsState.update { it.copy(selectedCategory = SettingsCategory.About) }
                        }
                        refreshAllTelemetry()
                    },
                    onToggleStayAwake = { enabled ->
                        SystemTelemetry.setStayAwake(this, enabled)
                        refreshAllTelemetry()
                    },
                    onToggleVerifyAppsUsb = { enabled ->
                        SystemTelemetry.setVerifyAppsOverUsb(this, enabled)
                        refreshAllTelemetry()
                    },
                    onToggleWifiVerbose = { enabled ->
                        SystemTelemetry.setWifiVerboseLogging(this, enabled)
                        refreshAllTelemetry()
                    },
                    onToggleShowTaps = { enabled ->
                        SystemTelemetry.setShowTaps(this, enabled)
                        refreshAllTelemetry()
                    },
                    onTogglePointerLocation = { enabled ->
                        SystemTelemetry.setPointerLocation(this, enabled)
                        refreshAllTelemetry()
                    },
                    onToggleForceRtl = { enabled ->
                        SystemTelemetry.setForceRtl(this, enabled)
                        refreshAllTelemetry()
                    },
                    onCycleAnimScale = { key, cur ->
                        SystemTelemetry.cycleAnimationScale(this, key, cur)
                        refreshAllTelemetry()
                    },
                    onToggleWirelessAdb = { enabled ->
                        SystemTelemetry.setWirelessAdbEnabled(this, enabled)
                        refreshAllTelemetry()
                    },
                    onToggleUsbMassStorage = { enabled ->
                        SystemTelemetry.setUsbMassStorageEnabled(this, enabled)
                        refreshAllTelemetry()
                    },
                    onEjectUsbVolume = { volId ->
                        SystemTelemetry.ejectExternalVolume(this, volId)
                        refreshAllTelemetry()
                    },
                    onFactoryReset = { SystemTelemetry.requestFactoryReset(this) },
                    onRefreshHardware = { refreshAllTelemetry() },
                    onReboot = { reason -> SystemTelemetry.requestReboot(this, reason) },
                    onAddAccount = {
                        runCatching {
                            val am = android.accounts.AccountManager.get(this)
                            val type = am.authenticatorTypes.firstOrNull { it.type == "com.google" }?.type
                                ?: am.authenticatorTypes.firstOrNull()?.type
                                ?: "com.google"
                            am.addAccount(
                                type,
                                null,
                                null,
                                null,
                                this,
                                { runOnUiThread { refreshAllTelemetry() } },
                                null,
                            )
                        }
                    },
                    onSyncAccount = { name, type ->
                        SystemTelemetry.syncAccount(name, type)
                    },
                    onRemoveAccount = { name, type ->
                        val ok = SystemTelemetry.removeAccount(this, name, type)
                        refreshAllTelemetry()
                        ok
                    },
                    onToggleLocation = { enabled ->
                        SystemTelemetry.setLocationEnabled(this, enabled)
                        refreshAllTelemetry()
                    },
                    onToggleUsageDiagnostics = { enabled ->
                        SystemTelemetry.setUsageDiagnosticsEnabled(this, enabled)
                        refreshAllTelemetry()
                    },
                    onTogglePlayProtect = { enabled ->
                        SystemTelemetry.setPlayProtectEnabled(this, enabled)
                        refreshAllTelemetry()
                    },
                    onToggleUnknownSource = { pkg, uid, allowed ->
                        SystemTelemetry.setUnknownSourcesAllowed(this, pkg, uid, allowed)
                        refreshAllTelemetry()
                    },
                    onToggleSpecialAccess = { opStr, pkg, uid, allowed ->
                        SystemTelemetry.setAppOpAllowed(this, opStr, pkg, uid, allowed)
                        refreshAllTelemetry()
                    },
                    onSetDefaultAppRole = { roleName, pkg ->
                        SystemTelemetry.setDefaultAppRole(this, roleName, pkg) {
                            refreshAllTelemetry()
                        }
                    },
                    onOpenSystemAction = { action ->
                        runCatching { startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    },
                    onSetSecurityPin = { pin ->
                        SystemTelemetry.setSecurityPin(this, pin)
                        refreshAllTelemetry()
                    },
                    onVerifySecurityPin = { pin -> SystemTelemetry.verifySecurityPin(this, pin) },
                    onClearSecurityPin = {
                        SystemTelemetry.clearSecurityPin(this)
                        refreshAllTelemetry()
                    },
                    onToggleCaptions = { enabled ->
                        SystemTelemetry.setCaptionsEnabled(this, enabled)
                        refreshAllTelemetry()
                    },
                    onSelectFontScale = { scale ->
                        SystemTelemetry.setFontScale(this, scale)
                        refreshAllTelemetry()
                    },
                    onToggleBoldText = { enabled ->
                        SystemTelemetry.setBoldTextEnabled(this, enabled)
                        refreshAllTelemetry()
                    },
                    onToggleHighContrast = { enabled ->
                        SystemTelemetry.setHighContrastText(this, enabled)
                        refreshAllTelemetry()
                    },
                    onToggleAudioDescription = { enabled ->
                        SystemTelemetry.setAudioDescriptionEnabled(this, enabled)
                        refreshAllTelemetry()
                    },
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
            Settings.ACTION_PRIVACY_SETTINGS, Settings.ACTION_SECURITY_SETTINGS -> SettingsCategory.PrivacySecurity
            Settings.ACTION_ACCESSIBILITY_SETTINGS -> SettingsCategory.Accessibility
            Settings.ACTION_SYNC_SETTINGS -> SettingsCategory.Accounts
            Settings.ACTION_DEVICE_INFO_SETTINGS -> SettingsCategory.About
            else -> return
        }
        settingsState.update { it.copy(selectedCategory = target) }
    }

    private fun refreshNetworkOnly() {
        lifecycleScope.launch(Dispatchers.IO) {
            val net = SystemTelemetry.readNetwork(this@TvSettingsActivity)
            val connectedNow = net.transportLabel == "Wi-Fi" && net.ipAddress != "—"
            settingsState.update {
                val justFinishedConnecting = it.isWifiConnecting && connectedNow
                it.copy(
                    network = net,
                    isWifiConnecting = if (connectedNow) false else it.isWifiConnecting,
                    wifiConnectError = if (connectedNow) null else it.wifiConnectError,
                    wifiConnectStatus = if (justFinishedConnecting) "Connected · ${net.ipAddress}" else it.wifiConnectStatus,
                )
            }
        }
    }

    /**
     * Offloads per-category telemetry onto Dispatchers.IO with 120ms debounce so
     * rapid D-pad scrolling across the sidebar stays locked at 60 FPS with zero main-thread I/O.
     */
    private fun refreshCategoryAsync(cat: SettingsCategory) {
        categoryRefreshJob?.cancel()
        categoryRefreshJob = lifecycleScope.launch(Dispatchers.IO) {
            delay(120L)
            when (cat) {
                SettingsCategory.Network -> {
                    val net = SystemTelemetry.readNetwork(this@TvSettingsActivity)
                    settingsState.update { it.copy(network = net) }
                }
                SettingsCategory.Accounts -> {
                    val accounts = SystemTelemetry.readAccounts(this@TvSettingsActivity)
                    settingsState.update { it.copy(accounts = accounts) }
                }
                SettingsCategory.Display -> {
                    val disp = SystemTelemetry.readDisplay(this@TvSettingsActivity, display)
                    settingsState.update { it.copy(display = disp) }
                }
                SettingsCategory.Apps -> {
                    val stor = SystemTelemetry.readStorage()
                    val apps = SystemTelemetry.readInstalledApps(this@TvSettingsActivity)
                    settingsState.update { it.copy(storage = stor, apps = apps) }
                }
                SettingsCategory.PrivacySecurity -> {
                    val privSec = SystemTelemetry.readPrivacySecurity(this@TvSettingsActivity)
                    settingsState.update { it.copy(privacySecurity = privSec) }
                }
                SettingsCategory.Accessibility -> {
                    val a11y = SystemTelemetry.readAccessibility(this@TvSettingsActivity)
                    settingsState.update { it.copy(accessibility = a11y) }
                }
                SettingsCategory.Storage -> {
                    val stor = SystemTelemetry.readStorage()
                    val usb = SystemTelemetry.readUsb(this@TvSettingsActivity)
                    settingsState.update { it.copy(storage = stor, usb = usb) }
                }
                SettingsCategory.Power, SettingsCategory.System -> {
                    val sys = SystemTelemetry.readSystemPrefs(this@TvSettingsActivity)
                    settingsState.update { it.copy(systemPrefs = sys) }
                }
                SettingsCategory.Developer -> {
                    val dev = SystemTelemetry.readDeveloperOptions(this@TvSettingsActivity)
                    val usb = SystemTelemetry.readUsb(this@TvSettingsActivity)
                    settingsState.update { it.copy(devOptions = dev, usb = usb) }
                }
                SettingsCategory.About -> {
                    val about = SystemTelemetry.readAbout(this@TvSettingsActivity)
                    val net = SystemTelemetry.readNetwork(this@TvSettingsActivity)
                    settingsState.update { it.copy(about = about, network = net) }
                }
                SettingsCategory.Remotes -> Unit
            }
        }
    }

    private fun refreshAllTelemetry() {
        lifecycleScope.launch(Dispatchers.IO) {
            val net = SystemTelemetry.readNetwork(this@TvSettingsActivity)
            val disp = SystemTelemetry.readDisplay(this@TvSettingsActivity, display)
            val stor = SystemTelemetry.readStorage()
            val usb = SystemTelemetry.readUsb(this@TvSettingsActivity)
            val apps = SystemTelemetry.readInstalledApps(this@TvSettingsActivity)
            val sys = SystemTelemetry.readSystemPrefs(this@TvSettingsActivity)
            val dev = SystemTelemetry.readDeveloperOptions(this@TvSettingsActivity)
            val about = SystemTelemetry.readAbout(this@TvSettingsActivity)
            val accounts = SystemTelemetry.readAccounts(this@TvSettingsActivity)
            val privSec = SystemTelemetry.readPrivacySecurity(this@TvSettingsActivity)
            val a11y = SystemTelemetry.readAccessibility(this@TvSettingsActivity)
            settingsState.update {
                it.copy(
                    network = net,
                    display = disp,
                    storage = stor,
                    usb = usb,
                    apps = apps,
                    systemPrefs = sys,
                    devOptions = dev,
                    about = about,
                    accounts = accounts,
                    privacySecurity = privSec,
                    accessibility = a11y,
                )
            }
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

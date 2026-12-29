package com.jio.franklin.settings

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import com.jio.franklin.ui.components.setFranklinContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.jio.franklin.ui.bluetooth.FranklinBluetoothController
import com.jio.franklin.ui.theme.FranklinTvTheme
import com.jio.franklin.ui.wifi.FranklinWifiController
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

    companion object {
        /** With [Settings.ACTION_WIFI_SETTINGS]: open the Wi-Fi list at the password prompt of this SSID. */
        const val EXTRA_JOIN_WIFI_SSID = "com.jio.franklin.extra.JOIN_WIFI_SSID"

        /** With [Settings.ACTION_BLUETOOTH_SETTINGS]: open Remotes & Accessories at the pairing scan. */
        const val EXTRA_START_PAIRING = "com.jio.franklin.extra.START_PAIRING"

        // Settings actions without a public constant in the SDK.
        private const val ACTION_PICTURE_IN_PICTURE_SETTINGS = "android.settings.PICTURE_IN_PICTURE_SETTINGS"
        private const val ACTION_DEVICE_ADMIN_SETTINGS = "android.settings.DEVICE_ADMIN_SETTINGS"
        private const val ACTION_SPECIAL_APP_ACCESS_SETTINGS = "android.settings.SPECIAL_APP_ACCESS_SETTINGS"
        private const val ACTION_MANAGE_APP_PERMISSIONS_SETTINGS = "com.jio.franklin.action.APP_PERMISSIONS"

        /** After the open pane's own data, the rest of the telemetry loads this much later. */
        private const val STARTUP_FULL_REFRESH_DELAY_MS = 400L
    }

    private lateinit var bluetoothController: FranklinBluetoothController
    private lateinit var wifiController: FranklinWifiController
    private val settingsState = MutableStateFlow(TvSettingsUiState())
    private var categoryRefreshJob: Job? = null
    private var displayRefreshJob: Job? = null
    private var fullRefreshJob: Job? = null
    private var volumeReceiverRegistered = false

    private val volumeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            refreshDisplay()
        }
    }

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        bluetoothController.start(autoScan = false)
        wifiController.refresh()
        refreshAllTelemetry()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        observeDisplayChanges(this) { refreshDisplay() }
        AudioOutputRouter.observeChanges(this) { refreshDisplay() }
        lifecycleScope.launch(Dispatchers.IO) { DialCastService.start(applicationContext) }

        bluetoothController = FranklinBluetoothController(
            context = this,
            autoPairJioRemote = false,
            hogpOnlyScan = false,
        )
        wifiController = FranklinWifiController(context = this)
        wifiController.start()

        // First frame first: the layout shows at once with placeholder values, and every
        // telemetry read (all binder / storage / package-manager work, on Dispatchers.IO) starts
        // only after it has been drawn, the open pane's data before the rest.
        applyInitialCategoryFromIntent(intent, refresh = false)

        setFranklinContent {
            FranklinTvTheme {
                val ui by settingsState.collectAsStateWithLifecycle()
                val bt by bluetoothController.state.collectAsStateWithLifecycle()
                val wifi by wifiController.state.collectAsStateWithLifecycle()

                TvSettingsRoot(
                    uiState = ui,
                    wifiState = wifi,
                    btState = bt,
                    onPaneRequestHandled = { settingsState.update { it.copy(paneRequest = null) } },
                    onSelectCategory = { cat ->
                        if (settingsState.value.selectedCategory != cat) {
                            settingsState.update { it.copy(selectedCategory = cat) }
                            refreshCategoryAsync(cat)
                        }
                    },
                    onSetWifiVisible = { visible -> wifiController.setVisible(visible) },
                    onToggleWifi = { enabled -> wifiController.setWifiEnabled(enabled) },
                    onToggleEthernet = { enabled -> wifiController.setEthernetEnabled(enabled) },
                    onScanWifi = { wifiController.requestManualScan() },
                    onConnectWifi = { ssid, password, security, hidden ->
                        wifiController.connect(ssid = ssid, passphrase = password, security = security, hidden = hidden)
                    },
                    onConnectSavedWifi = { ssid, networkId -> wifiController.connectSaved(ssid, networkId) },
                    onCancelWifiConnect = { wifiController.cancelConnect() },
                    onClearWifiFailure = { ssid -> wifiController.clearFailure(ssid) },
                    onDisconnectWifi = { wifiController.disconnectWifi() },
                    onForgetWifi = { ssid, networkId -> wifiController.forgetWifi(ssid, networkId) },
                    onOpenCaptivePortal = { wifiController.openCaptivePortal() },
                    onSelectDisplayMode = { modeId ->
                        DisplayModeGuard.apply(this, modeId) { refreshDisplay() }
                    },
                    onSelectHdrMode = { mode ->
                        settingsState.update { it.copy(display = it.display.copy(hdrConversionMode = mode)) }
                        lifecycleScope.launch(Dispatchers.IO) {
                            SystemTelemetry.setHdrConversionMode(this@TvSettingsActivity, mode)
                            refreshDisplay()
                        }
                    },
                    onSelectMatchFrameRate = { mode ->
                        settingsState.update { it.copy(display = it.display.copy(matchFrameRateMode = mode)) }
                        lifecycleScope.launch(Dispatchers.IO) {
                            SystemTelemetry.setMatchFrameRateMode(this@TvSettingsActivity, mode)
                        }
                    },
                    onSelectSurroundMode = { mode ->
                        settingsState.update { it.copy(display = it.display.copy(surroundMode = mode)) }
                        lifecycleScope.launch(Dispatchers.IO) {
                            SystemTelemetry.setSurroundSoundMode(this@TvSettingsActivity, mode)
                        }
                    },
                    onSelectAudioOutput = { option ->
                        lifecycleScope.launch(Dispatchers.IO) {
                            AudioOutputRouter.selectOutput(
                                context = this@TvSettingsActivity,
                                option = option,
                                connectedBtAudio = bluetoothController.connectedAudioDevices(),
                            )
                            delay(240L)
                            refreshDisplay()
                        }
                    },
                    onSetMediaVolume = { percent ->
                        settingsState.update { it.copy(display = it.display.copy(mediaVolumePercent = percent)) }
                        lifecycleScope.launch(Dispatchers.IO) {
                            val actual = SystemTelemetry.setMediaVolumePercent(this@TvSettingsActivity, percent)
                            settingsState.update { it.copy(display = it.display.copy(mediaVolumePercent = actual)) }
                        }
                    },
                    onToggleCec = { enabled ->
                        settingsState.update { it.copy(display = it.display.copy(cecEnabled = enabled)) }
                        lifecycleScope.launch(Dispatchers.IO) {
                            SystemTelemetry.setHdmiCecEnabled(this@TvSettingsActivity, enabled)
                        }
                    },
                    onToggleCecVolumeControl = { enabled ->
                        settingsState.update { it.copy(display = it.display.copy(cecVolumeControlEnabled = enabled)) }
                        lifecycleScope.launch(Dispatchers.IO) {
                            SystemTelemetry.setHdmiCecVolumeControlEnabled(this@TvSettingsActivity, enabled)
                        }
                    },
                    onToggleSystemSounds = { enabled ->
                        settingsState.update { it.copy(display = it.display.copy(systemSoundsEnabled = enabled)) }
                        lifecycleScope.launch(Dispatchers.IO) {
                            SystemTelemetry.setSystemSoundsEnabled(this@TvSettingsActivity, enabled)
                        }
                    },
                    onToggleBluetooth = { enabled -> bluetoothController.setBluetoothEnabled(enabled) },
                    onSetBtDiscoverable = { disc -> bluetoothController.setDiscoverable(disc) },
                    onStartBtScan = { bluetoothController.startScan() },
                    onStopBtScan = { bluetoothController.stopScanning() },
                    onCancelBtPairing = { bluetoothController.cancelPairing(resumeScan = false) },
                    onAcknowledgeBtConnected = {
                        bluetoothController.acknowledgeConnected()
                        refreshDisplay()
                    },
                    onPairBtDevice = { dev -> bluetoothController.pairDevice(dev.address, fromActiveAdv = true) },
                    onConnectBtDevice = { dev -> bluetoothController.connectBondedDevice(dev.address) },
                    onDisconnectBtDevice = { dev -> bluetoothController.disconnectDevice(dev.address) },
                    onForgetBtDevice = { dev -> bluetoothController.forgetDevice(dev.address) },
                    onSetBtHdAudio = { dev, enabled -> bluetoothController.setHdAudioEnabled(dev.address, enabled) },
                    onUseBtForAudio = { dev ->
                        lifecycleScope.launch(Dispatchers.IO) {
                            AudioOutputRouter.switchBluetoothAudio(
                                context = this@TvSettingsActivity,
                                btController = bluetoothController,
                                address = dev.address,
                                useForTvAudio = true,
                            )
                            delay(240L)
                            refreshDisplay()
                        }
                    },
                    onSwitchToTvAudio = {
                        lifecycleScope.launch(Dispatchers.IO) {
                            AudioOutputRouter.switchToTvOutput(this@TvSettingsActivity)
                            delay(240L)
                            refreshDisplay()
                        }
                    },
                    onConfirmBtPairing = { accept -> bluetoothController.respondToPairingConfirmation(accept) },
                    onRenameBtDevice = { dev, name -> bluetoothController.renameDevice(dev.address, name) },
                    onRetryBtPairing = { addr -> bluetoothController.pairDevice(addr) },
                    onDismissBtPairingError = { bluetoothController.dismissPairingError() },
                    onLaunchDedicatedRemotePair = {
                        runCatching { startActivity(Intent("com.jio.franklin.action.PAIR_REMOTE")) }
                    },
                    onOpenApp = { app ->
                        app.launchIntent?.let { runCatching { startActivity(it) } }
                    },
                    onForceStopApp = { pkg ->
                        lifecycleScope.launch(Dispatchers.IO) {
                            SystemTelemetry.forceStopApp(this@TvSettingsActivity, pkg)
                        }
                    },
                    onUninstallApp = { pkg ->
                        val intent = Intent(Intent.ACTION_DELETE).apply {
                            data = Uri.fromParts("package", pkg, null)
                        }
                        runCatching { startActivity(intent) }
                    },
                    onCycleSleepTimer = {
                        val options = listOf(900_000, 1_800_000, 3_600_000, Int.MAX_VALUE)
                        val cur = settingsState.value.systemPrefs.sleepTimeoutMs
                        val nextIdx = (options.indexOfFirst { it >= cur }.takeIf { it >= 0 } ?: 0) + 1
                        val next = options[nextIdx % options.size]
                        settingsState.update { it.copy(systemPrefs = it.systemPrefs.copy(sleepTimeoutMs = next)) }
                        lifecycleScope.launch(Dispatchers.IO) {
                            SystemTelemetry.setSleepTimeout(this@TvSettingsActivity, next)
                        }
                    },
                    onToggleScreenSaver = { enabled ->
                        settingsState.update { it.copy(systemPrefs = it.systemPrefs.copy(screenSaverEnabled = enabled)) }
                        lifecycleScope.launch(Dispatchers.IO) {
                            SystemTelemetry.setScreenSaverEnabled(this@TvSettingsActivity, enabled)
                        }
                    },
                    onSelectLocale = { locale ->
                        lifecycleScope.launch(Dispatchers.IO) {
                            SystemTelemetry.setSystemLocale(locale)
                            refreshCategoryAsync(SettingsCategory.System, debounce = false)
                        }
                    },
                    onToggleAutoTime = { enabled ->
                        settingsState.update { it.copy(systemPrefs = it.systemPrefs.copy(autoTimeEnabled = enabled)) }
                        lifecycleScope.launch(Dispatchers.IO) {
                            SystemTelemetry.setAutoTime(this@TvSettingsActivity, enabled)
                        }
                    },
                    onSelectIme = { imeId ->
                        lifecycleScope.launch(Dispatchers.IO) {
                            SystemTelemetry.setActiveIme(this@TvSettingsActivity, imeId)
                            refreshCategoryAsync(SettingsCategory.System, debounce = false)
                        }
                    },
                    onToggleAdb = { enabled ->
                        settingsState.update {
                            it.copy(
                                devOptions = it.devOptions.copy(adbEnabled = enabled),
                                about = it.about.copy(adbEnabled = enabled),
                            )
                        }
                        lifecycleScope.launch(Dispatchers.IO) {
                            runCatching {
                                Settings.Global.putInt(contentResolver, Settings.Global.ADB_ENABLED, if (enabled) 1 else 0)
                            }
                        }
                    },
                    onToggleDevOptions = { enabled ->
                        settingsState.update {
                            it.copy(
                                devOptions = it.devOptions.copy(enabled = enabled),
                                selectedCategory = if (!enabled && it.selectedCategory == SettingsCategory.Developer) {
                                    SettingsCategory.About
                                } else {
                                    it.selectedCategory
                                },
                            )
                        }
                        lifecycleScope.launch(Dispatchers.IO) {
                            SystemTelemetry.setDeveloperOptionsEnabled(this@TvSettingsActivity, enabled)
                            refreshCategoryAsync(SettingsCategory.Developer, debounce = false)
                        }
                    },
                    onToggleStayAwake = { enabled ->
                        settingsState.update { it.copy(devOptions = it.devOptions.copy(stayAwake = enabled)) }
                        lifecycleScope.launch(Dispatchers.IO) {
                            SystemTelemetry.setStayAwake(this@TvSettingsActivity, enabled)
                        }
                    },
                    onToggleVerifyAppsUsb = { enabled ->
                        settingsState.update { it.copy(devOptions = it.devOptions.copy(verifyAppsOverUsb = enabled)) }
                        lifecycleScope.launch(Dispatchers.IO) {
                            SystemTelemetry.setVerifyAppsOverUsb(this@TvSettingsActivity, enabled)
                        }
                    },
                    onToggleWifiVerbose = { enabled ->
                        settingsState.update { it.copy(devOptions = it.devOptions.copy(wifiVerboseLogging = enabled)) }
                        lifecycleScope.launch(Dispatchers.IO) {
                            SystemTelemetry.setWifiVerboseLogging(this@TvSettingsActivity, enabled)
                        }
                    },
                    onToggleShowTaps = { enabled ->
                        settingsState.update { it.copy(devOptions = it.devOptions.copy(showTaps = enabled)) }
                        lifecycleScope.launch(Dispatchers.IO) {
                            SystemTelemetry.setShowTaps(this@TvSettingsActivity, enabled)
                        }
                    },
                    onTogglePointerLocation = { enabled ->
                        settingsState.update { it.copy(devOptions = it.devOptions.copy(pointerLocation = enabled)) }
                        lifecycleScope.launch(Dispatchers.IO) {
                            SystemTelemetry.setPointerLocation(this@TvSettingsActivity, enabled)
                        }
                    },
                    onToggleForceRtl = { enabled ->
                        settingsState.update { it.copy(devOptions = it.devOptions.copy(forceRtl = enabled)) }
                        lifecycleScope.launch(Dispatchers.IO) {
                            SystemTelemetry.setForceRtl(this@TvSettingsActivity, enabled)
                        }
                    },
                    onCycleAnimScale = { key, cur ->
                        lifecycleScope.launch(Dispatchers.IO) {
                            SystemTelemetry.cycleAnimationScale(this@TvSettingsActivity, key, cur)
                            refreshCategoryAsync(SettingsCategory.Developer, debounce = false)
                        }
                    },
                    onToggleWirelessAdb = { enabled ->
                        settingsState.update {
                            it.copy(
                                devOptions = it.devOptions.copy(wirelessAdbEnabled = enabled),
                                usb = it.usb.copy(wirelessAdbEnabled = enabled),
                            )
                        }
                        lifecycleScope.launch(Dispatchers.IO) {
                            SystemTelemetry.setWirelessAdbEnabled(this@TvSettingsActivity, enabled)
                        }
                    },
                    onEjectUsbVolume = { volId ->
                        lifecycleScope.launch(Dispatchers.IO) {
                            SystemTelemetry.ejectExternalVolume(this@TvSettingsActivity, volId)
                            refreshCategoryAsync(SettingsCategory.Storage, debounce = false)
                        }
                    },
                    onFactoryReset = {
                        lifecycleScope.launch(Dispatchers.IO) {
                            SystemTelemetry.requestFactoryReset(this@TvSettingsActivity)
                        }
                    },
                    onRefreshHardware = { refreshAllTelemetry() },
                    onReboot = { reason ->
                        lifecycleScope.launch(Dispatchers.IO) {
                            SystemTelemetry.requestReboot(this@TvSettingsActivity, reason)
                        }
                    },
                    onAddAccount = {
                        lifecycleScope.launch(Dispatchers.IO) {
                            runCatching {
                                val am = android.accounts.AccountManager.get(this@TvSettingsActivity)
                                val type = am.authenticatorTypes.firstOrNull { it.type == "com.google" }?.type
                                    ?: am.authenticatorTypes.firstOrNull()?.type
                                    ?: "com.google"
                                am.addAccount(
                                    type,
                                    null,
                                    null,
                                    null,
                                    this@TvSettingsActivity,
                                    { runOnUiThread { refreshCategoryAsync(SettingsCategory.Accounts, debounce = false) } },
                                    null,
                                )
                            }
                        }
                    },
                    onSyncAccount = { name, type ->
                        lifecycleScope.launch(Dispatchers.IO) {
                            SystemTelemetry.syncAccount(name, type)
                        }
                    },
                    onRemoveAccount = { name, type, onComplete ->
                        SystemTelemetry.removeAccount(this, name, type) { ok ->
                            refreshCategoryAsync(SettingsCategory.Accounts, debounce = false)
                            runOnUiThread { onComplete(ok) }
                        }
                    },
                    onToggleLocation = { enabled ->
                        settingsState.update { it.copy(privacySecurity = it.privacySecurity.copy(locationEnabled = enabled)) }
                        lifecycleScope.launch(Dispatchers.IO) {
                            SystemTelemetry.setLocationEnabled(this@TvSettingsActivity, enabled)
                        }
                    },
                    onToggleUsageDiagnostics = { enabled ->
                        settingsState.update { it.copy(privacySecurity = it.privacySecurity.copy(usageDiagnosticsEnabled = enabled)) }
                        lifecycleScope.launch(Dispatchers.IO) {
                            SystemTelemetry.setUsageDiagnosticsEnabled(this@TvSettingsActivity, enabled)
                        }
                    },
                    onTogglePlayProtect = { enabled ->
                        settingsState.update { it.copy(privacySecurity = it.privacySecurity.copy(playProtectVerifyEnabled = enabled)) }
                        lifecycleScope.launch(Dispatchers.IO) {
                            SystemTelemetry.setPlayProtectEnabled(this@TvSettingsActivity, enabled)
                        }
                    },
                    onSetDefaultAppRole = { roleName, pkg ->
                        lifecycleScope.launch(Dispatchers.IO) {
                            SystemTelemetry.setDefaultAppRole(this@TvSettingsActivity, roleName, pkg) {
                                refreshCategoryAsync(SettingsCategory.PrivacySecurity, debounce = false)
                            }
                        }
                    },
                    onAppsChanged = { refreshCategoryAsync(SettingsCategory.Apps, debounce = false) },
                    onRefreshCategory = { cat -> refreshCategoryAsync(cat, debounce = false) },
                    onExitToCaller = { finishToCaller() },
                    onSetSecurityPin = { pin ->
                        settingsState.update { it.copy(privacySecurity = it.privacySecurity.copy(pinEnabled = true)) }
                        lifecycleScope.launch(Dispatchers.IO) {
                            SystemTelemetry.setSecurityPin(this@TvSettingsActivity, pin)
                            refreshCategoryAsync(SettingsCategory.PrivacySecurity, debounce = false)
                        }
                    },
                    onVerifySecurityPin = { pin -> SystemTelemetry.verifySecurityPin(this, pin) },
                    onClearSecurityPin = {
                        settingsState.update { it.copy(privacySecurity = it.privacySecurity.copy(pinEnabled = false)) }
                        lifecycleScope.launch(Dispatchers.IO) {
                            SystemTelemetry.clearSecurityPin(this@TvSettingsActivity)
                        }
                    },
                    onToggleCaptions = { enabled ->
                        settingsState.update { it.copy(accessibility = it.accessibility.copy(captionsEnabled = enabled)) }
                        lifecycleScope.launch(Dispatchers.IO) {
                            SystemTelemetry.setCaptionsEnabled(this@TvSettingsActivity, enabled)
                        }
                    },
                    onSelectFontScale = { scale ->
                        settingsState.update { it.copy(accessibility = it.accessibility.copy(fontScale = scale)) }
                        lifecycleScope.launch(Dispatchers.IO) {
                            SystemTelemetry.setFontScale(this@TvSettingsActivity, scale)
                        }
                    },
                    onToggleBoldText = { enabled ->
                        settingsState.update { it.copy(accessibility = it.accessibility.copy(boldTextEnabled = enabled)) }
                        lifecycleScope.launch(Dispatchers.IO) {
                            SystemTelemetry.setBoldTextEnabled(this@TvSettingsActivity, enabled)
                        }
                    },
                    onToggleHighContrast = { enabled ->
                        settingsState.update { it.copy(accessibility = it.accessibility.copy(highContrastText = enabled)) }
                        lifecycleScope.launch(Dispatchers.IO) {
                            SystemTelemetry.setHighContrastText(this@TvSettingsActivity, enabled)
                        }
                    },
                    onToggleAudioDescription = { enabled ->
                        settingsState.update { it.copy(accessibility = it.accessibility.copy(audioDescriptionEnabled = enabled)) }
                        lifecycleScope.launch(Dispatchers.IO) {
                            SystemTelemetry.setAudioDescriptionEnabled(this@TvSettingsActivity, enabled)
                        }
                    },
                )
                DisplayModeConfirmDialog(this@TvSettingsActivity) { refreshDisplay() }
            }
        }

        val required = arrayOf(
            Manifest.permission.BLUETOOTH_SCAN,
            Manifest.permission.BLUETOOTH_CONNECT,
            Manifest.permission.BLUETOOTH_ADVERTISE,
            Manifest.permission.ACCESS_FINE_LOCATION,
            "android.permission.ACCESS_LOCAL_NETWORK",
        )
        // A message posted now runs after the first traversal (the window's first frame holds a
        // sync barrier until it is drawn), so none of this delays the first frame.
        window.decorView.post {
            if (isFinishing || isDestroyed) return@post
            refreshCategoryAsync(settingsState.value.selectedCategory, debounce = false)
            if (required.any { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }) {
                permissionLauncher.launch(required)
            } else {
                bluetoothController.start(autoScan = false)
                wifiController.refresh()
                lifecycleScope.launch {
                    delay(STARTUP_FULL_REFRESH_DELAY_MS)
                    refreshAllTelemetry()
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        if (!volumeReceiverRegistered) {
            val filter = IntentFilter().apply {
                addAction("android.media.VOLUME_CHANGED_ACTION")
                addAction("android.media.STREAM_MUTE_CHANGED_ACTION")
            }
            runCatching { registerReceiver(volumeReceiver, filter, RECEIVER_NOT_EXPORTED) }
            volumeReceiverRegistered = true
        }
    }

    override fun onStop() {
        if (volumeReceiverRegistered) {
            runCatching { unregisterReceiver(volumeReceiver) }
            volumeReceiverRegistered = false
        }
        if (::bluetoothController.isInitialized) {
            bluetoothController.setDiscoverable(false)
        }
        if (::wifiController.isInitialized) {
            wifiController.setVisible(false)
        }
        super.onStop()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= TRIM_MEMORY_UI_HIDDEN) {
            appIconCache.evictAll()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        applyInitialCategoryFromIntent(intent)
    }

    /** Action of the `ACTION_ADD_DEVICE_ADMIN` request being handled, to report its result. */
    private var pendingAdminRequest: android.content.ComponentName? = null

    /** Back from a page another app deep-linked to: return to that app, like AOSP Settings. */
    private fun finishToCaller() {
        pendingAdminRequest?.let { cn ->
            val dpm = getSystemService(android.app.admin.DevicePolicyManager::class.java)
            val active = runCatching { dpm?.isAdminActive(cn) == true }.getOrDefault(false)
            setResult(if (active) RESULT_OK else RESULT_CANCELED)
        }
        finish()
    }

    private fun packageOf(intent: Intent): String? =
        intent.data?.takeIf { it.scheme == "package" }?.schemeSpecificPart?.takeIf { it.isNotBlank() }
            ?: intent.getStringExtra("android.provider.extra.APP_PACKAGE")

    private fun special(type: SpecialAccessType, pkg: String?) =
        SettingsCategory.PrivacySecurity to PaneRequest.Access(AccessRoute.Special(type, pkg), external = true)

    /**
     * Maps the platform `Settings.ACTION_*` intents to a pane (and a page inside it). The TV image
     * has no AOSP Settings app, so these must resolve here or apps asking for them would fail.
     */
    private fun applyInitialCategoryFromIntent(intent: Intent?, refresh: Boolean = true) {
        if (intent == null) return
        val pkg = packageOf(intent)
        pendingAdminRequest = null
        val (target, request) = when (intent.action) {
            Settings.ACTION_SETTINGS, "com.jio.franklin.action.SETTINGS" ->
                settingsState.value.selectedCategory to null
            Settings.ACTION_WIFI_SETTINGS -> SettingsCategory.Network to
                intent.getStringExtra(EXTRA_JOIN_WIFI_SSID)?.takeIf { it.isNotBlank() }?.let { PaneRequest.JoinWifi(it) }
            Settings.ACTION_BLUETOOTH_SETTINGS -> SettingsCategory.Remotes to
                (if (intent.getBooleanExtra(EXTRA_START_PAIRING, false)) PaneRequest.PairAccessory else null)
            Settings.ACTION_DISPLAY_SETTINGS, Settings.ACTION_SOUND_SETTINGS -> SettingsCategory.Display to null
            Settings.ACTION_APPLICATION_SETTINGS -> SettingsCategory.Apps to null
            Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS, Settings.ACTION_MANAGE_ALL_APPLICATIONS_SETTINGS ->
                SettingsCategory.Apps to PaneRequest.Apps(AppsRoute.AllApps, external = true)
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Settings.ACTION_APP_NOTIFICATION_SETTINGS ->
                SettingsCategory.Apps to (pkg?.let { PaneRequest.Apps(AppsRoute.AppInfo(it), external = true) }
                    ?: PaneRequest.Apps(AppsRoute.AllApps, external = true))
            ACTION_MANAGE_APP_PERMISSIONS_SETTINGS ->
                SettingsCategory.Apps to (pkg?.let { PaneRequest.Apps(AppsRoute.Access(AccessRoute.AppPermissions(it)), external = true) }
                    ?: PaneRequest.Apps(AppsRoute.Access(AccessRoute.PermissionsHub), external = true))
            Settings.ACTION_PRIVACY_SETTINGS, Settings.ACTION_SECURITY_SETTINGS -> SettingsCategory.PrivacySecurity to null
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION -> special(SpecialAccessType.Overlay, pkg)
            Settings.ACTION_MANAGE_WRITE_SETTINGS -> special(SpecialAccessType.WriteSettings, pkg)
            Settings.ACTION_USAGE_ACCESS_SETTINGS -> special(SpecialAccessType.UsageAccess, pkg)
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES -> special(SpecialAccessType.InstallUnknown, pkg)
            Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION,
            Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION -> special(SpecialAccessType.AllFiles, pkg)
            Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM -> special(SpecialAccessType.ExactAlarms, pkg)
            ACTION_PICTURE_IN_PICTURE_SETTINGS -> special(SpecialAccessType.PictureInPicture, pkg)
            Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS -> special(SpecialAccessType.NotificationAccess, pkg)
            Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS -> special(
                SpecialAccessType.NotificationAccess,
                intent.getStringExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME)
                    ?.let { android.content.ComponentName.unflattenFromString(it)?.packageName } ?: pkg,
            )
            android.app.admin.DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN -> {
                val cn = intent.getParcelableExtra(
                    android.app.admin.DevicePolicyManager.EXTRA_DEVICE_ADMIN, android.content.ComponentName::class.java,
                )
                pendingAdminRequest = cn
                special(SpecialAccessType.DeviceAdmin, cn?.packageName)
            }
            ACTION_DEVICE_ADMIN_SETTINGS -> special(SpecialAccessType.DeviceAdmin, null)
            ACTION_SPECIAL_APP_ACCESS_SETTINGS ->
                SettingsCategory.PrivacySecurity to PaneRequest.Access(AccessRoute.SpecialHub, external = true)
            Settings.ACTION_ACCESSIBILITY_SETTINGS, Settings.ACTION_CAPTIONING_SETTINGS -> SettingsCategory.Accessibility to null
            Settings.ACTION_SYNC_SETTINGS, Settings.ACTION_ADD_ACCOUNT -> SettingsCategory.Accounts to null
            Settings.ACTION_INTERNAL_STORAGE_SETTINGS, Settings.ACTION_MEMORY_CARD_SETTINGS -> SettingsCategory.Storage to null
            Settings.ACTION_LOCALE_SETTINGS, Settings.ACTION_DATE_SETTINGS,
            Settings.ACTION_INPUT_METHOD_SETTINGS -> SettingsCategory.System to null
            Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS -> {
                val devEnabled = runCatching {
                    Settings.Global.getInt(contentResolver, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) == 1
                }.getOrDefault(settingsState.value.devOptions.enabled)
                (if (devEnabled) SettingsCategory.Developer else SettingsCategory.About) to null
            }
            Settings.ACTION_DEVICE_INFO_SETTINGS -> SettingsCategory.About to null
            // Actions with no page of their own here: open the pane that holds the setting.
            "android.settings.VPN_SETTINGS", "android.settings.WIRELESS_SETTINGS",
            "android.settings.AIRPLANE_MODE_SETTINGS", "android.settings.DATA_USAGE_SETTINGS",
            "android.settings.WIFI_IP_SETTINGS", "android.net.wifi.PICK_WIFI_NETWORK" -> SettingsCategory.Network to null
            "android.settings.CAST_SETTINGS" -> SettingsCategory.Display to null
            "android.settings.DREAM_SETTINGS", "android.settings.BATTERY_SAVER_SETTINGS" -> SettingsCategory.Power to null
            "android.settings.LOCATION_SOURCE_SETTINGS" -> SettingsCategory.PrivacySecurity to null
            "android.settings.NOTIFICATION_SETTINGS", "android.settings.ALL_APPS_NOTIFICATION_SETTINGS",
            "android.settings.IGNORE_BATTERY_OPTIMIZATION_SETTINGS" ->
                SettingsCategory.Apps to PaneRequest.Apps(AppsRoute.AllApps, external = true)
            "android.settings.APP_OPEN_BY_DEFAULT_SETTINGS" ->
                SettingsCategory.Apps to (pkg?.let { PaneRequest.Apps(AppsRoute.AppInfo(it), external = true) }
                    ?: PaneRequest.Apps(AppsRoute.AllApps, external = true))
            "android.settings.WEBVIEW_SETTINGS", "android.settings.APP_LOCALE_SETTINGS",
            "android.settings.HARD_KEYBOARD_SETTINGS" -> SettingsCategory.System to null
            "android.os.storage.action.MANAGE_STORAGE" -> SettingsCategory.Storage to null
            else -> return
        }
        settingsState.update {
            it.copy(selectedCategory = target, paneRequest = request, deepLinkNonce = it.deepLinkNonce + 1)
        }
        if (refresh) refreshCategoryAsync(target, debounce = false)
    }

    /**
     * Offloads per-category telemetry onto Dispatchers.IO with 120ms debounce so
     * rapid D-pad scrolling across the sidebar stays locked at 60 FPS with zero main-thread I/O.
     */
    private fun refreshCategoryAsync(cat: SettingsCategory, debounce: Boolean = true) {
        categoryRefreshJob?.cancel()
        categoryRefreshJob = lifecycleScope.launch(Dispatchers.IO) {
            if (debounce) delay(120L)
            when (cat) {
                SettingsCategory.Network -> {
                    if (::wifiController.isInitialized) wifiController.refresh()
                }
                SettingsCategory.Accounts -> {
                    val accounts = SystemTelemetry.readAccounts(this@TvSettingsActivity)
                    settingsState.update { it.copy(accounts = accounts) }
                }
                SettingsCategory.Display -> {
                    val disp = SystemTelemetry.readDisplay(this@TvSettingsActivity, display, connectedBtAudioSafe())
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
                    if (::wifiController.isInitialized) wifiController.refresh()
                    settingsState.update { it.copy(about = about) }
                }
                SettingsCategory.Remotes -> Unit
            }
        }
    }

    private fun connectedBtAudioSafe(): List<android.bluetooth.BluetoothDevice> =
        if (::bluetoothController.isInitialized) bluetoothController.connectedAudioDevices() else emptyList()

    private fun refreshDisplay() {
        displayRefreshJob?.cancel()
        displayRefreshJob = lifecycleScope.launch(Dispatchers.IO) {
            val disp = SystemTelemetry.readDisplay(this@TvSettingsActivity, display, connectedBtAudioSafe())
            settingsState.update { it.copy(display = disp) }
        }
    }

    private fun refreshAllTelemetry() {
        fullRefreshJob?.cancel()
        fullRefreshJob = lifecycleScope.launch(Dispatchers.IO) {
            if (::wifiController.isInitialized) wifiController.refresh()
            val disp = SystemTelemetry.readDisplay(this@TvSettingsActivity, display, connectedBtAudioSafe())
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
        if (::wifiController.isInitialized) {
            wifiController.destroy()
        }
        if (::bluetoothController.isInitialized) {
            bluetoothController.destroy()
        }
    }
}

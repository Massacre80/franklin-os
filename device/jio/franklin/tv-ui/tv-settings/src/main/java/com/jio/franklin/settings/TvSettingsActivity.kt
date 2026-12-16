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
import com.jio.franklin.ui.components.setFranklinContent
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
        observeDisplayChanges(this) { refreshDisplay() }
        AudioOutputRouter.observeChanges(this) { refreshDisplay() }
        lifecycleScope.launch(Dispatchers.IO) { DialCastService.start(applicationContext) }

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

        // First frame first: the layout shows at once with placeholder values, and every
        // telemetry read (all binder / storage / package-manager work, on Dispatchers.IO) starts
        // only after it has been drawn, the open pane's data before the rest.
        applyInitialCategoryFromIntent(intent, refresh = false)

        setFranklinContent {
            FranklinTvTheme {
                val ui by settingsState.collectAsStateWithLifecycle()
                val bt by bluetoothController.state.collectAsStateWithLifecycle()

                TvSettingsRoot(
                    uiState = ui,
                    btState = bt,
                    onPaneRequestHandled = { settingsState.update { it.copy(paneRequest = null) } },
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
                        DisplayModeGuard.apply(this, modeId) { refreshAllTelemetry() }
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
                    onSelectAudioOutput = { option ->
                        lifecycleScope.launch(Dispatchers.IO) {
                            AudioOutputRouter.selectOutput(
                                context = this@TvSettingsActivity,
                                option = option,
                                connectedBtAudio = bluetoothController.connectedAudioDevices(),
                            )
                            delay(240L)
                            val disp = SystemTelemetry.readDisplay(
                                this@TvSettingsActivity,
                                display,
                                bluetoothController.connectedAudioDevices(),
                            )
                            settingsState.update { it.copy(display = disp) }
                        }
                    },
                    onSetMediaVolume = { percent ->
                        val actual = SystemTelemetry.setMediaVolumePercent(this, percent)
                        settingsState.update { it.copy(display = it.display.copy(mediaVolumePercent = actual)) }
                    },
                    onToggleCec = { enabled ->
                        SystemTelemetry.setHdmiCecEnabled(this, enabled)
                        settingsState.update { it.copy(display = it.display.copy(cecEnabled = enabled)) }
                    },
                    onToggleSystemSounds = { enabled ->
                        SystemTelemetry.setSystemSoundsEnabled(this, enabled)
                        settingsState.update { it.copy(display = it.display.copy(systemSoundsEnabled = enabled)) }
                    },
                    onToggleBluetooth = { enabled -> bluetoothController.setBluetoothEnabled(enabled) },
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
                    onUseBtForAudio = { dev ->
                        lifecycleScope.launch(Dispatchers.IO) {
                            bluetoothController.setActiveAudioDevice(dev.address)
                            val current = AudioOutputRouter.readState(
                                this@TvSettingsActivity,
                                bluetoothController.connectedAudioDevices(),
                            )
                            val btOpt = current.options.firstOrNull {
                                it.isBluetooth && it.address.equals(dev.address, ignoreCase = true)
                            }
                            if (btOpt != null) {
                                AudioOutputRouter.selectOutput(
                                    this@TvSettingsActivity,
                                    btOpt,
                                    bluetoothController.connectedAudioDevices(),
                                )
                            }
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
                        SystemTelemetry.forceStopApp(this, pkg)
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
                    onSetDefaultAppRole = { roleName, pkg ->
                        SystemTelemetry.setDefaultAppRole(this, roleName, pkg) {
                            refreshAllTelemetry()
                        }
                    },
                    onAppsChanged = { refreshAllTelemetry() },
                    onRefreshCategory = { cat -> refreshCategoryAsync(cat, debounce = false) },
                    onExitToCaller = { finishToCaller() },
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
                DisplayModeConfirmDialog(this@TvSettingsActivity) { refreshAllTelemetry() }
            }
        }

        val required = arrayOf(
            Manifest.permission.BLUETOOTH_SCAN,
            Manifest.permission.BLUETOOTH_CONNECT,
            Manifest.permission.ACCESS_FINE_LOCATION,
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
                SystemTelemetry.triggerWifiScan(this)
                lifecycleScope.launch {
                    delay(STARTUP_FULL_REFRESH_DELAY_MS)
                    refreshAllTelemetry()
                }
            }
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
            Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS ->
                (if (settingsState.value.devOptions.enabled) SettingsCategory.Developer else SettingsCategory.About) to null
            Settings.ACTION_DEVICE_INFO_SETTINGS -> SettingsCategory.About to null
            else -> return
        }
        settingsState.update {
            it.copy(selectedCategory = target, paneRequest = request, deepLinkNonce = it.deepLinkNonce + 1)
        }
        if (refresh) refreshCategoryAsync(target, debounce = false)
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
    private fun refreshCategoryAsync(cat: SettingsCategory, debounce: Boolean = true) {
        categoryRefreshJob?.cancel()
        categoryRefreshJob = lifecycleScope.launch(Dispatchers.IO) {
            if (debounce) delay(120L)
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
                    val net = SystemTelemetry.readNetwork(this@TvSettingsActivity)
                    settingsState.update { it.copy(about = about, network = net) }
                }
                SettingsCategory.Remotes -> Unit
            }
        }
    }

    private fun connectedBtAudioSafe(): List<android.bluetooth.BluetoothDevice> =
        if (::bluetoothController.isInitialized) bluetoothController.connectedAudioDevices() else emptyList()

    private fun refreshDisplay() {
        lifecycleScope.launch(Dispatchers.IO) {
            val disp = SystemTelemetry.readDisplay(this@TvSettingsActivity, display, connectedBtAudioSafe())
            settingsState.update { it.copy(display = disp) }
        }
    }

    private fun refreshAllTelemetry() {
        lifecycleScope.launch(Dispatchers.IO) {
            val net = SystemTelemetry.readNetwork(this@TvSettingsActivity)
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

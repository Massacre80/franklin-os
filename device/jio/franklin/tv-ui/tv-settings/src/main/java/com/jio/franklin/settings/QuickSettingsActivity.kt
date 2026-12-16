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
import com.jio.franklin.ui.components.setFranklinContent
import androidx.compose.runtime.Immutable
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

/** Deep link the launcher answers with its own settings screen. */
private const val LAUNCHER_SETTINGS_URI = "nuvio://settings"

/** How long a Wi-Fi scan or connection may take before the sheet stops showing progress. */
private const val WIFI_SCAN_TIMEOUT_MS = 12_000L
private const val WIFI_CONNECT_TIMEOUT_MS = 20_000L

@Immutable
internal data class QuickSettingsUiState(
    /** False until the first telemetry read finishes. */
    val loaded: Boolean = false,
    val network: NetworkSnapshot = NetworkSnapshot(),
    val display: DisplaySnapshot = DisplaySnapshot(),
    val isScanningWifi: Boolean = false,
    /** SSID a connection was started to from the sheet, until it connects, fails or times out. */
    val connectingSsid: String? = null,
    val wifiError: String? = null,
    /** The current home app, when it answers [LAUNCHER_SETTINGS_URI]; null hides that option. */
    val launcherSettingsPackage: String? = null,
    val accessibility: AccessibilitySnapshot = AccessibilitySnapshot(),
    /** Screensavers are on and one is chosen, so "Start screensaver" can show it. */
    val screensaverAvailable: Boolean = false,
    /** The running lullaby (sleep timer that fades the volume out), or null when it is off. */
    val lullaby: Lullaby.Running? = null,
)

/** Places outside the sheet that it can open. Opening one closes the sheet. */
enum class QuickSettingsDestination {
    NetworkSettings,
    RemotesSettings,
    PairAccessory,
    AccessibilitySettings,
    LauncherSettings,
    AllSettings,
}

/** Everything the sheet can do; implemented by [QuickSettingsActivity]. */
internal interface QuickSettingsActions {
    fun setVolume(percent: Int)
    fun setMuted(muted: Boolean)
    fun setWifiEnabled(enabled: Boolean)
    fun scanWifi()
    fun connectSavedWifi(ssid: String, networkId: Int)
    fun connectOpenWifi(ssid: String)
    /** A secured network that is not saved: its password is entered in TV Settings. */
    fun joinSecuredWifi(ssid: String)
    fun turnOnBluetooth()
    fun connectBluetoothDevice(address: String)
    fun useBluetoothForAudio(address: String)
    fun selectAudioOutput(option: AudioOutputOption)
    fun selectDisplayMode(modeId: Int)
    fun selectMatchFrameRate(mode: Int)
    fun selectHdrConversion(mode: Int)
    fun selectSurround(mode: Int)
    fun setHdmiCecEnabled(enabled: Boolean)
    fun setUiSoundsEnabled(enabled: Boolean)
    fun setCaptionsEnabled(enabled: Boolean)
    fun setHighContrastText(enabled: Boolean)
    fun selectFontScale(scale: Float)
    /** Moves the lullaby to its next step (Off, 30 min, 1 h, 1 h 30, 2 h, Off). */
    fun cycleLullaby()
    fun startScreensaver()
    fun open(destination: QuickSettingsDestination)
    fun sleep()
    fun restart()
    fun dismiss()
}

/**
 * Right-docked Quick Settings sheet over any app. The status grid opens pages inside the sheet
 * (Network, Remotes & Bluetooth, Display & sound, Accessibility); cells marked as leaving the
 * sheet open TV Settings or the home app's own settings. System reads and writes run on
 * Dispatchers.IO.
 */
class QuickSettingsActivity : ComponentActivity(), QuickSettingsActions {

    private val uiState = MutableStateFlow(QuickSettingsUiState())
    private lateinit var bluetoothController: FranklinBluetoothController
    private var wifiReceiverRegistered = false
    private var scanTimeoutJob: Job? = null
    private var connectTimeoutJob: Job? = null

    private val wifiReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent?) {
            if (intent?.action == WifiManager.SCAN_RESULTS_AVAILABLE_ACTION) {
                scanTimeoutJob?.cancel()
                uiState.update { it.copy(isScanningWifi = false) }
            }
            refreshNetworkAsync()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)

        bluetoothController = FranklinBluetoothController(context = this)
        observeDisplayChanges(this) { refreshDisplayAsync() }
        AudioOutputRouter.observeChanges(this) { refreshDisplayAsync() }
        if (checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED) {
            bluetoothController.start(autoScan = false)
        }

        setFranklinContent {
            FranklinTvTheme {
                val state by uiState.collectAsStateWithLifecycle()
                val bluetooth by bluetoothController.state.collectAsStateWithLifecycle()
                QuickSettingsSheet(state = state, bluetooth = bluetooth, actions = this)
                DisplayModeConfirmDialog(this@QuickSettingsActivity) { refreshDisplayAsync() }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        registerReceiver(
            wifiReceiver,
            IntentFilter().apply {
                addAction(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION)
                addAction(WifiManager.WIFI_STATE_CHANGED_ACTION)
                addAction(WifiManager.NETWORK_STATE_CHANGED_ACTION)
            },
            Context.RECEIVER_EXPORTED,
        )
        wifiReceiverRegistered = true
        refreshTelemetryAsync()
    }

    override fun onStop() {
        if (wifiReceiverRegistered) {
            unregisterReceiver(wifiReceiver)
            wifiReceiverRegistered = false
        }
        super.onStop()
    }

    override fun onDestroy() {
        bluetoothController.destroy()
        super.onDestroy()
    }

    private fun refreshTelemetryAsync() {
        lifecycleScope.launch(Dispatchers.IO) {
            val net = SystemTelemetry.readNetwork(this@QuickSettingsActivity)
            val disp = SystemTelemetry.readDisplay(
                this@QuickSettingsActivity,
                display,
                if (::bluetoothController.isInitialized) bluetoothController.connectedAudioDevices() else emptyList(),
            )
            val launcherPackage = resolveLauncherSettingsPackage()
            val accessibility = SystemTelemetry.readAccessibility(this@QuickSettingsActivity)
            val screensaver = SystemPower.screensaverAvailable(this@QuickSettingsActivity)
            val lullaby = Lullaby.read(this@QuickSettingsActivity)
            uiState.update {
                it.copy(
                    loaded = true,
                    network = net,
                    display = disp,
                    launcherSettingsPackage = launcherPackage,
                    accessibility = accessibility,
                    screensaverAvailable = screensaver,
                    lullaby = lullaby,
                ).settleConnection()
            }
        }
    }

    private fun refreshNetworkAsync() {
        lifecycleScope.launch(Dispatchers.IO) {
            val net = SystemTelemetry.readNetwork(this@QuickSettingsActivity)
            uiState.update { it.copy(network = net).settleConnection() }
        }
    }

    private fun refreshDisplayAsync() {
        lifecycleScope.launch(Dispatchers.IO) {
            val disp = SystemTelemetry.readDisplay(
                this@QuickSettingsActivity,
                display,
                if (::bluetoothController.isInitialized) bluetoothController.connectedAudioDevices() else emptyList(),
            )
            uiState.update { it.copy(display = disp) }
        }
    }

    /** A pending connection is finished once the network it was for is the connected one. */
    private fun QuickSettingsUiState.settleConnection(): QuickSettingsUiState {
        val pending = connectingSsid ?: return this
        if (network.connectedWifi?.ssid != pending) return this
        connectTimeoutJob?.cancel()
        return copy(connectingSsid = null, wifiError = null)
    }

    /**
     * The package of the current home app if it handles [LAUNCHER_SETTINGS_URI]. When no home
     * app is chosen the resolver activity answers HOME, and it does not handle the link either.
     */
    private fun resolveLauncherSettingsPackage(): String? {
        val home = SystemTelemetry.homePackage(this) ?: return null
        val handled = packageManager.resolveActivity(launcherSettingsIntent(home), 0) != null
        return home.takeIf { handled }
    }

    private fun launcherSettingsIntent(homePackage: String): Intent =
        Intent(Intent.ACTION_VIEW, Uri.parse(LAUNCHER_SETTINGS_URI))
            .setPackage(homePackage)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    // region QuickSettingsActions

    override fun setVolume(percent: Int) {
        val applied = SystemTelemetry.setMediaVolumePercent(this, percent)
        // Changing the level unmutes, as the remote's volume keys do.
        val wasMuted = uiState.value.display.mediaMuted
        val muted = if (wasMuted && applied > 0) SystemTelemetry.setMediaMuted(this, false) else wasMuted
        uiState.update { it.copy(display = it.display.copy(mediaVolumePercent = applied, mediaMuted = muted)) }
    }

    override fun setMuted(muted: Boolean) {
        val now = SystemTelemetry.setMediaMuted(this, muted)
        uiState.update { it.copy(display = it.display.copy(mediaMuted = now)) }
    }

    override fun setWifiEnabled(enabled: Boolean) {
        uiState.update {
            it.copy(network = it.network.copy(wifiEnabled = enabled), wifiError = null, connectingSsid = null)
        }
        // Turning Wi-Fi on makes the platform scan by itself; show it until results arrive.
        if (enabled) showScanProgress()
        lifecycleScope.launch(Dispatchers.IO) { SystemTelemetry.setWifiEnabled(this@QuickSettingsActivity, enabled) }
    }

    override fun scanWifi() {
        if (!uiState.value.network.wifiEnabled) return
        showScanProgress()
        lifecycleScope.launch(Dispatchers.IO) { SystemTelemetry.triggerWifiScan(this@QuickSettingsActivity) }
    }

    private fun showScanProgress() {
        uiState.update { it.copy(isScanningWifi = true) }
        scanTimeoutJob?.cancel()
        scanTimeoutJob = lifecycleScope.launch {
            delay(WIFI_SCAN_TIMEOUT_MS)
            uiState.update { it.copy(isScanningWifi = false) }
        }
    }

    override fun connectSavedWifi(ssid: String, networkId: Int) {
        startConnecting(ssid) { onFailure ->
            SystemTelemetry.connectSavedWifi(this, networkId, onActionFailure = onFailure)
        }
    }

    override fun connectOpenWifi(ssid: String) {
        startConnecting(ssid) { onFailure ->
            SystemTelemetry.connectWifi(this, ssid, passphrase = null, secured = false, onActionFailure = onFailure)
        }
    }

    private fun startConnecting(ssid: String, connect: (onFailure: (String) -> Unit) -> Boolean) {
        uiState.update { it.copy(connectingSsid = ssid, wifiError = null) }
        val fail = {
            uiState.update {
                if (it.connectingSsid == ssid) it.copy(connectingSsid = null, wifiError = "Couldn't connect to $ssid") else it
            }
        }
        connectTimeoutJob?.cancel()
        connectTimeoutJob = lifecycleScope.launch {
            delay(WIFI_CONNECT_TIMEOUT_MS)
            fail()
        }
        lifecycleScope.launch(Dispatchers.IO) {
            val started = connect { _ -> fail() }
            if (!started) fail()
        }
    }

    override fun joinSecuredWifi(ssid: String) {
        startActivity(
            Intent(this, TvSettingsActivity::class.java)
                .setAction(Settings.ACTION_WIFI_SETTINGS)
                .putExtra(TvSettingsActivity.EXTRA_JOIN_WIFI_SSID, ssid),
        )
        finish()
    }

    override fun turnOnBluetooth() {
        bluetoothController.setBluetoothEnabled(true)
    }

    override fun connectBluetoothDevice(address: String) {
        bluetoothController.connectBondedDevice(address)
    }

    override fun useBluetoothForAudio(address: String) {
        lifecycleScope.launch(Dispatchers.IO) {
            bluetoothController.setActiveAudioDevice(address)
            val current = AudioOutputRouter.readState(
                this@QuickSettingsActivity,
                bluetoothController.connectedAudioDevices(),
            )
            val btOpt = current.options.firstOrNull {
                it.isBluetooth && it.address.equals(address, ignoreCase = true)
            }
            if (btOpt != null) {
                AudioOutputRouter.selectOutput(
                    this@QuickSettingsActivity,
                    btOpt,
                    bluetoothController.connectedAudioDevices(),
                )
            }
            delay(240L)
            refreshDisplayAsync()
        }
    }

    override fun selectAudioOutput(option: AudioOutputOption) {
        lifecycleScope.launch(Dispatchers.IO) {
            AudioOutputRouter.selectOutput(
                this@QuickSettingsActivity,
                option,
                bluetoothController.connectedAudioDevices(),
            )
            delay(240L)
            refreshDisplayAsync()
        }
    }

    override fun selectDisplayMode(modeId: Int) {
        val option = uiState.value.display.let { it.supportedModes + it.moreModes }.firstOrNull { it.modeId == modeId } ?: return
        uiState.update { it.copy(display = it.display.copy(currentModeId = modeId, currentModeLabel = option.label)) }
        DisplayModeGuard.apply(this, modeId) { refreshDisplayAsync() }
        refreshDisplayAsync()
    }

    override fun selectMatchFrameRate(mode: Int) = writeDisplaySetting({ copy(matchFrameRateMode = mode) }) {
        SystemTelemetry.setMatchFrameRateMode(this, mode)
    }

    override fun selectHdrConversion(mode: Int) = writeDisplaySetting({ copy(hdrConversionMode = mode) }) {
        SystemTelemetry.setHdrConversionMode(this, mode)
    }

    override fun selectSurround(mode: Int) = writeDisplaySetting({ copy(surroundMode = mode) }) {
        SystemTelemetry.setSurroundSoundMode(this, mode)
    }

    override fun setHdmiCecEnabled(enabled: Boolean) = writeDisplaySetting({ copy(cecEnabled = enabled) }) {
        SystemTelemetry.setHdmiCecEnabled(this, enabled)
    }

    override fun setUiSoundsEnabled(enabled: Boolean) = writeDisplaySetting({ copy(systemSoundsEnabled = enabled) }) {
        SystemTelemetry.setSystemSoundsEnabled(this, enabled)
    }

    override fun setCaptionsEnabled(enabled: Boolean) = writeAccessibility({ copy(captionsEnabled = enabled) }) {
        SystemTelemetry.setCaptionsEnabled(this, enabled)
    }

    override fun setHighContrastText(enabled: Boolean) = writeAccessibility({ copy(highContrastText = enabled) }) {
        SystemTelemetry.setHighContrastText(this, enabled)
    }

    override fun selectFontScale(scale: Float) = writeAccessibility({ copy(fontScale = scale) }) {
        SystemTelemetry.setFontScale(this, scale)
    }

    private fun writeAccessibility(change: AccessibilitySnapshot.() -> AccessibilitySnapshot, write: () -> Unit) {
        uiState.update { it.copy(accessibility = it.accessibility.change()) }
        lifecycleScope.launch(Dispatchers.IO) { write() }
    }

    override fun cycleLullaby() {
        val next = Lullaby.nextStep(uiState.value.lullaby?.minutes ?: 0)
        val running = Lullaby.set(this, next)
        uiState.update { it.copy(lullaby = running) }
    }

    override fun startScreensaver() {
        if (SystemPower.startScreensaver(this)) finish()
    }

    /** Shows [change] at once and writes the setting on Dispatchers.IO. */
    private fun writeDisplaySetting(change: DisplaySnapshot.() -> DisplaySnapshot, write: () -> Unit) {
        uiState.update { it.copy(display = it.display.change()) }
        lifecycleScope.launch(Dispatchers.IO) { write() }
    }

    override fun open(destination: QuickSettingsDestination) {
        val intent = when (destination) {
            QuickSettingsDestination.NetworkSettings -> settingsIntent(Settings.ACTION_WIFI_SETTINGS)
            QuickSettingsDestination.RemotesSettings -> settingsIntent(Settings.ACTION_BLUETOOTH_SETTINGS)
            QuickSettingsDestination.PairAccessory -> settingsIntent(Settings.ACTION_BLUETOOTH_SETTINGS)
                .putExtra(TvSettingsActivity.EXTRA_START_PAIRING, true)
            QuickSettingsDestination.AccessibilitySettings -> settingsIntent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
            QuickSettingsDestination.AllSettings -> settingsIntent(Settings.ACTION_SETTINGS)
            QuickSettingsDestination.LauncherSettings ->
                launcherSettingsIntent(uiState.value.launcherSettingsPackage ?: return)
        }
        runCatching { startActivity(intent) }
        finish()
    }

    private fun settingsIntent(action: String): Intent =
        Intent(this, TvSettingsActivity::class.java).setAction(action)

    override fun sleep() {
        // A lullaby belongs to this viewing: sleeping now ends it (and undoes any fade).
        Lullaby.cancel(this, restoreVolume = true)
        SystemPower.goToSleep(this)
        finish()
    }

    override fun restart() {
        Lullaby.cancel(this, restoreVolume = true)
        SystemTelemetry.requestReboot(this, null)
        finish()
    }

    override fun dismiss() {
        finish()
    }

    // endregion
}

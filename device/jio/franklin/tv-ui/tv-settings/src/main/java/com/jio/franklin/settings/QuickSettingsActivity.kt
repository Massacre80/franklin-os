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
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.jio.franklin.ui.bluetooth.FranklinBluetoothController
import com.jio.franklin.ui.components.setFranklinContent
import com.jio.franklin.ui.theme.FranklinTvTheme
import com.jio.franklin.ui.wifi.FranklinWifiController
import com.jio.franklin.ui.wifi.WifiSecurity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Deep link the launcher answers with its own settings screen. */
private const val LAUNCHER_SETTINGS_URI = "nuvio://settings"

@Immutable
internal data class QuickSettingsUiState(
    /** False until the first telemetry read finishes. */
    val loaded: Boolean = false,
    val display: DisplaySnapshot = DisplaySnapshot(),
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
    fun setWifiVisible(visible: Boolean)
    fun setWifiEnabled(enabled: Boolean)
    fun scanWifi()
    fun connectSavedWifi(ssid: String, networkId: Int)
    fun connectOpenWifi(ssid: String)
    fun cancelWifiConnect()
    fun clearWifiFailure(ssid: String)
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
 * Right-docked Quick Settings sheet over any app. Powered by the shared [FranklinWifiController]
 * and [FranklinBluetoothController] so Wi-Fi scanning, turning Wi-Fi off, and Bluetooth audio stay
 * 100% consistent with TV Settings (zero stuck "SCANNING" when Wi-Fi is off).
 */
class QuickSettingsActivity : ComponentActivity(), QuickSettingsActions {

    private val uiState = MutableStateFlow(QuickSettingsUiState())
    private lateinit var bluetoothController: FranklinBluetoothController
    private lateinit var wifiController: FranklinWifiController
    private var refreshTelemetryJob: Job? = null
    private var refreshDisplayJob: Job? = null
    private var volumeReceiverRegistered = false

    private val volumeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            refreshDisplayAsync()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        bluetoothController = FranklinBluetoothController(context = this)
        wifiController = FranklinWifiController(context = this)
        wifiController.start()
        observeDisplayChanges(this) { refreshDisplayAsync() }
        AudioOutputRouter.observeChanges(this) { refreshDisplayAsync() }
        if (checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED) {
            bluetoothController.start(autoScan = false)
        }
        lifecycleScope.launch {
            Lullaby.runningFlow.collect { running ->
                uiState.update { it.copy(lullaby = running) }
            }
        }

        setFranklinContent {
            FranklinTvTheme {
                val state by uiState.collectAsStateWithLifecycle()
                val wifi by wifiController.state.collectAsStateWithLifecycle()
                val bluetooth by bluetoothController.state.collectAsStateWithLifecycle()
                QuickSettingsSheet(state = state, wifi = wifi, bluetooth = bluetooth, actions = this)
                DisplayModeConfirmDialog(this@QuickSettingsActivity) { refreshDisplayAsync() }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        val act = intent.action
        if (act == "com.jio.franklin.action.QUICK_SETTINGS" ||
            act == "com.android.tv.action.OPEN_QUICK_SETTINGS" ||
            act == "android.settings.QUICK_SETTINGS"
        ) {
            finish()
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
        wifiController.refresh()
        refreshTelemetryAsync()
    }

    override fun onStop() {
        if (volumeReceiverRegistered) {
            runCatching { unregisterReceiver(volumeReceiver) }
            volumeReceiverRegistered = false
        }
        wifiController.setVisible(false)
        if (::bluetoothController.isInitialized) {
            bluetoothController.stopScanning()
            bluetoothController.setDiscoverable(false)
        }
        super.onStop()
    }

    override fun onDestroy() {
        wifiController.destroy()
        bluetoothController.destroy()
        super.onDestroy()
    }

    private fun refreshTelemetryAsync() {
        refreshTelemetryJob?.cancel()
        refreshTelemetryJob = lifecycleScope.launch(Dispatchers.IO) {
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
                    display = disp,
                    launcherSettingsPackage = launcherPackage,
                    accessibility = accessibility,
                    screensaverAvailable = screensaver,
                    lullaby = lullaby,
                )
            }
        }
    }

    private fun refreshDisplayAsync() {
        refreshDisplayJob?.cancel()
        refreshDisplayJob = lifecycleScope.launch(Dispatchers.IO) {
            val disp = SystemTelemetry.readDisplay(
                this@QuickSettingsActivity,
                display,
                if (::bluetoothController.isInitialized) bluetoothController.connectedAudioDevices() else emptyList(),
            )
            uiState.update { it.copy(display = disp) }
        }
    }

    private fun resolveLauncherSettingsPackage(): String? {
        val home = SystemTelemetry.homePackage(this) ?: return null
        val handled = packageManager.resolveActivity(
            launcherSettingsIntent(home),
            PackageManager.ResolveInfoFlags.of(0L),
        ) != null
        return home.takeIf { handled }
    }

    private fun launcherSettingsIntent(homePackage: String): Intent =
        Intent(Intent.ACTION_VIEW, Uri.parse(LAUNCHER_SETTINGS_URI))
            .setPackage(homePackage)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    // region QuickSettingsActions

    override fun setVolume(percent: Int) {
        uiState.update { it.copy(display = it.display.copy(mediaVolumePercent = percent, mediaMuted = if (percent > 0) false else it.display.mediaMuted)) }
        lifecycleScope.launch(Dispatchers.IO) {
            val applied = SystemTelemetry.setMediaVolumePercent(this@QuickSettingsActivity, percent)
            val audio = getSystemService(android.media.AudioManager::class.java)
            val isMutedNow = runCatching { audio?.isStreamMute(android.media.AudioManager.STREAM_MUSIC) == true }.getOrDefault(false)
            val muted = if (isMutedNow && applied > 0) SystemTelemetry.setMediaMuted(this@QuickSettingsActivity, false) else isMutedNow
            uiState.update { it.copy(display = it.display.copy(mediaVolumePercent = applied, mediaMuted = muted)) }
        }
    }

    override fun setMuted(muted: Boolean) {
        uiState.update { it.copy(display = it.display.copy(mediaMuted = muted)) }
        lifecycleScope.launch(Dispatchers.IO) {
            val now = SystemTelemetry.setMediaMuted(this@QuickSettingsActivity, muted)
            uiState.update { it.copy(display = it.display.copy(mediaMuted = now)) }
        }
    }

    override fun setWifiVisible(visible: Boolean) {
        wifiController.setVisible(visible)
    }

    override fun setWifiEnabled(enabled: Boolean) {
        wifiController.setWifiEnabled(enabled)
    }

    override fun scanWifi() {
        wifiController.requestManualScan()
    }

    override fun connectSavedWifi(ssid: String, networkId: Int) {
        wifiController.connectSaved(ssid, networkId)
    }

    override fun connectOpenWifi(ssid: String) {
        wifiController.connect(ssid = ssid, passphrase = null, security = WifiSecurity.Open, hidden = false)
    }

    override fun cancelWifiConnect() {
        wifiController.cancelConnect()
    }

    override fun clearWifiFailure(ssid: String) {
        wifiController.clearFailure(ssid)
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
            AudioOutputRouter.switchBluetoothAudio(
                context = this@QuickSettingsActivity,
                btController = bluetoothController,
                address = address,
                useForTvAudio = true,
            )
            delay(240L)
            refreshDisplayAsync()
        }
    }

    override fun selectAudioOutput(option: AudioOutputOption) {
        lifecycleScope.launch(Dispatchers.IO) {
            AudioOutputRouter.selectOutput(
                context = this@QuickSettingsActivity,
                option = option,
                connectedBtAudio = bluetoothController.connectedAudioDevices(),
            )
            delay(240L)
            refreshDisplayAsync()
        }
    }

    override fun selectDisplayMode(modeId: Int) {
        val option = uiState.value.display.let { it.supportedModes + it.moreModes }.firstOrNull { it.modeId == modeId } ?: return
        uiState.update { it.copy(display = it.display.copy(currentModeId = modeId, currentModeLabel = option.label)) }
        DisplayModeGuard.apply(this, modeId) { refreshDisplayAsync() }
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
        lifecycleScope.launch(Dispatchers.IO) {
            val running = Lullaby.set(this@QuickSettingsActivity, next)
            uiState.update { it.copy(lullaby = running) }
        }
    }

    override fun startScreensaver() {
        lifecycleScope.launch(Dispatchers.IO) {
            val ok = SystemPower.startScreensaver(this@QuickSettingsActivity)
            if (ok) runOnUiThread { finish() }
        }
    }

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
        lifecycleScope.launch(Dispatchers.IO) {
            Lullaby.cancel(this@QuickSettingsActivity, restoreVolume = true)
            SystemPower.goToSleep(this@QuickSettingsActivity)
            runOnUiThread { finish() }
        }
    }

    override fun restart() {
        lifecycleScope.launch(Dispatchers.IO) {
            Lullaby.cancel(this@QuickSettingsActivity, restoreVolume = true)
            SystemTelemetry.requestReboot(this@QuickSettingsActivity, null)
            runOnUiThread { finish() }
        }
    }

    override fun dismiss() {
        finish()
    }

    // endregion
}

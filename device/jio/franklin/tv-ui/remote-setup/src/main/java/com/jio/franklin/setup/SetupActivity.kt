package com.jio.franklin.setup

import android.Manifest
import android.accounts.AccountManager
import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.SupplicantState
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.net.wifi.WifiNetworkSuggestion
import java.lang.reflect.Proxy
import android.os.Bundle
import android.os.LocaleList
import android.provider.Settings
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jio.franklin.ui.bluetooth.FranklinBluetoothController
import com.jio.franklin.ui.theme.FranklinTvTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import java.util.Locale

/**
 * Sole First-Boot M3E Setup Wizard (`SetupActivity`).
 * Overrides Google's old `SetupWraithPrebuilt` UI while keeping 100% of MindTheGapps GMS
 * (Play Services, Play Store, Google Account Sign-In via AccountManager).
 */
class SetupActivity : ComponentActivity() {

    private lateinit var bluetoothController: FranklinBluetoothController
    private val wizardState = MutableStateFlow(SetupWizardUiState())
    private var wifiReceiverRegistered = false
    private var completed = false

    private val wifiReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent?) {
            when (intent?.action) {
                WifiManager.SUPPLICANT_STATE_CHANGED_ACTION -> {
                    val err = intent.getIntExtra(WifiManager.EXTRA_SUPPLICANT_ERROR, -1)
                    if (err == WifiManager.ERROR_AUTHENTICATING) {
                        wizardState.update {
                            it.copy(
                                isWifiConnecting = false,
                                wifiError = "Wrong Wi-Fi password — please try again",
                                wifiStatusNote = null,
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
                    if (stepText != null && wizardState.value.isWifiConnecting) {
                        wizardState.update { it.copy(wifiStatusNote = stepText, wifiError = null) }
                    }
                }
            }
            refreshNetworkState()
        }
    }

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        bluetoothController.start(autoScan = true)
        triggerWifiScan()
        refreshNetworkState()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)

        if (isAlreadyProvisioned()) {
            disableSelfAndExit()
            return
        }

        bluetoothController = FranklinBluetoothController(
            context = this,
            autoPairJioRemote = true,
            hogpOnlyScan = true,
        )

        registerReceiver(
            wifiReceiver,
            IntentFilter().apply {
                addAction(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION)
                addAction(WifiManager.WIFI_STATE_CHANGED_ACTION)
                addAction(WifiManager.NETWORK_STATE_CHANGED_ACTION)
                addAction(WifiManager.SUPPLICANT_STATE_CHANGED_ACTION)
            },
            Context.RECEIVER_EXPORTED,
        )
        wifiReceiverRegistered = true

        detectGappsAndAccounts()
        refreshNetworkState()

        setContent {
            FranklinTvTheme {
                val wiz by wizardState.collectAsStateWithLifecycle()
                val bt by bluetoothController.state.collectAsStateWithLifecycle()

                SetupWizardScreen(
                    wizardState = wiz,
                    btState = bt,
                    onPairRemote = { bluetoothController.pairDevice(it.address, fromActiveAdv = true) },
                    onCancelRemotePair = { bluetoothController.cancelPairing() },
                    onRescanRemote = { bluetoothController.startScan() },
                    onConfirmRemotePair = { bluetoothController.respondToPairingConfirmation(it) },
                    onAdvanceStep = { next ->
                        if (next == SetupStep.Wifi) {
                            triggerWifiScan()
                            refreshNetworkState()
                        } else if (next == SetupStep.GoogleSignIn || next == SetupStep.Ready) {
                            detectGappsAndAccounts()
                            refreshNetworkState()
                        }
                        wizardState.update { it.copy(step = next) }
                    },
                    onSelectLanguage = { choice ->
                        applySystemLocale(choice.tag)
                        wizardState.update {
                            it.copy(
                                selectedLanguageTag = choice.tag,
                                selectedLanguageLabel = choice.label,
                            )
                        }
                    },
                    onScanWifi = {
                        triggerWifiScan()
                        refreshNetworkState()
                    },
                    onConnectWifi = { ssid, password, secured ->
                        connectToWifi(ssid, password, secured)
                    },
                    onLaunchGoogleSignIn = { launchGmsGoogleSignIn() },
                    onToggleLocation = { enabled ->
                        runCatching {
                            Settings.Secure.putInt(
                                contentResolver,
                                "location_mode",
                                if (enabled) 3 else 0,
                            )
                        }
                        wizardState.update { it.copy(locationEnabled = enabled) }
                    },
                    onToggleDiagnostics = { enabled ->
                        runCatching {
                            Settings.Global.putInt(
                                contentResolver,
                                "send_action_app_error",
                                if (enabled) 1 else 0,
                            )
                        }
                        wizardState.update { it.copy(diagnosticsEnabled = enabled) }
                    },
                    onToggleAutoTime = { enabled ->
                        runCatching {
                            Settings.Global.putInt(
                                contentResolver,
                                Settings.Global.AUTO_TIME,
                                if (enabled) 1 else 0,
                            )
                        }
                        wizardState.update { it.copy(autoTimeEnabled = enabled) }
                    },
                    onSelectHomeLayout = { key, label ->
                        runCatching {
                            Settings.Global.putString(contentResolver, "franklin_home_layout", key)
                        }
                        wizardState.update {
                            it.copy(
                                selectedHomeLayoutKey = key,
                                selectedHomeLayoutLabel = label,
                            )
                        }
                    },
                    onFinishSetup = { completeSetupAndExit() },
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
            bluetoothController.start(autoScan = true)
            triggerWifiScan()
        }
    }

    private fun isAlreadyProvisioned(): Boolean {
        val provisioned = Settings.Global.getInt(contentResolver, Settings.Global.DEVICE_PROVISIONED, 0) == 1
        val userDone = Settings.Secure.getInt(contentResolver, "user_setup_complete", 0) == 1
        return provisioned && userDone
    }

    private fun applySystemLocale(languageTag: String) {
        runCatching {
            val locale = Locale.forLanguageTag(languageTag)
            val lpClass = Class.forName("com.android.internal.app.LocalePicker")
            val updateMethod = lpClass.getMethod("updateLocales", LocaleList::class.java)
            updateMethod.invoke(null, LocaleList(locale))
        }.onFailure { Log.w(TAG, "LocalePicker update fallback: ${it.message}") }
    }

    @SuppressLint("MissingPermission")
    private fun triggerWifiScan() {
        val wm = applicationContext.getSystemService(WifiManager::class.java) ?: return
        runCatching {
            if (!wm.isWifiEnabled) {
                WifiManager::class.java.getMethod("setWifiEnabled", Boolean::class.javaPrimitiveType)
                    .invoke(wm, true)
            }
            WifiManager::class.java.getMethod("startScan").invoke(wm)
        }
    }

    @SuppressLint("MissingPermission")
    private fun refreshNetworkState() {
        val cm = getSystemService(ConnectivityManager::class.java)
        val active = cm?.activeNetwork
        val caps = cm?.getNetworkCapabilities(active)
        val hasEthernet = caps?.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) == true
        val hasWifi = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        val hasInternet = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true

        val wifiInfo = caps?.transportInfo as? WifiInfo
        val connectedSsid = wifiInfo?.ssid?.trim('"')?.takeIf { it.isNotBlank() && it != "<unknown ssid>" }

        val wm = applicationContext.getSystemService(WifiManager::class.java)
        val scanned = runCatching {
            wm?.scanResults.orEmpty()
                .mapNotNull { sr ->
                    val ssid = sr.wifiSsid?.toString()?.trim('"').orEmpty()
                    if (ssid.isBlank()) null
                    else WifiOption(
                        ssid = ssid,
                        band = if (sr.frequency >= 5000) "5 GHz" else "2.4 GHz",
                        rssi = sr.level,
                        secured = sr.capabilities.contains("WPA") || sr.capabilities.contains("WEP"),
                    )
                }
                .distinctBy { it.ssid }
                .sortedByDescending { it.rssi }
        }.getOrDefault(emptyList())

        wizardState.update {
            val connectedNow = connectedSsid != null || hasEthernet
            it.copy(
                isOnline = hasInternet || hasEthernet || hasWifi,
                isWifiConnecting = if (connectedNow) false else it.isWifiConnecting,
                ethernetConnected = hasEthernet,
                connectedSsid = connectedSsid,
                wifiNetworks = scanned,
                wifiError = if (connectedNow) null else it.wifiError,
                wifiStatusNote = if (connectedSsid != null) "Connected to $connectedSsid" else it.wifiStatusNote,
            )
        }
    }

    @SuppressLint("MissingPermission")
    private fun connectToWifi(ssid: String, passphrase: String?, secured: Boolean) {
        val wm = applicationContext.getSystemService(WifiManager::class.java) ?: return
        wizardState.update {
            it.copy(
                isWifiConnecting = true,
                wifiError = null,
                wifiStatusNote = "Connecting to $ssid...",
            )
        }

        // Official AOSP WifiManager.connect(WifiConfiguration, ActionListener) with setSecurityParams()
        val invoked = runCatching {
            val cfgClass = Class.forName("android.net.wifi.WifiConfiguration")
            val cfg = cfgClass.getDeclaredConstructor().newInstance()
            cfgClass.getField("SSID").set(cfg, "\"$ssid\"")
            val setSecParams = cfgClass.getMethod("setSecurityParams", Int::class.javaPrimitiveType)
            if (secured && !passphrase.isNullOrEmpty()) {
                val srCaps = runCatching {
                    wm.scanResults.firstOrNull { it.wifiSsid?.toString()?.trim('"') == ssid }?.capabilities.orEmpty()
                }.getOrDefault("")
                val saeOnly = srCaps.contains("SAE") && !srCaps.contains("PSK")
                val secType = if (saeOnly) {
                    cfgClass.getField("SECURITY_TYPE_SAE").getInt(null)
                } else {
                    cfgClass.getField("SECURITY_TYPE_PSK").getInt(null)
                }
                setSecParams.invoke(cfg, secType)
                cfgClass.getField("preSharedKey").set(cfg, "\"$passphrase\"")
            } else {
                val secOpen = cfgClass.getField("SECURITY_TYPE_OPEN").getInt(null)
                setSecParams.invoke(cfg, secOpen)
            }

            val listenerClass = Class.forName("android.net.wifi.WifiManager\$ActionListener")
            val listenerProxy = Proxy.newProxyInstance(
                listenerClass.classLoader,
                arrayOf(listenerClass),
            ) { _, method, args ->
                when (method.name) {
                    "onSuccess" -> runOnUiThread {
                        wizardState.update { it.copy(wifiStatusNote = "Authenticating with $ssid...") }
                    }
                    "onFailure" -> {
                        val reason = args?.firstOrNull()?.toString() ?: "error"
                        runOnUiThread {
                            wizardState.update {
                                it.copy(
                                    isWifiConnecting = false,
                                    wifiError = "Connection failed ($reason) — try again",
                                )
                            }
                        }
                    }
                }
                null
            }
            WifiManager::class.java.getMethod("connect", cfgClass, listenerClass).invoke(wm, cfg, listenerProxy)
            true
        }.onFailure { err ->
            Log.e(TAG, "Privileged WifiManager.connect failed", err)
        }.getOrDefault(false)

        if (!invoked) {
            val suggestion = WifiNetworkSuggestion.Builder().setSsid(ssid).apply {
                if (secured && !passphrase.isNullOrEmpty()) setWpa2Passphrase(passphrase)
            }.build()
            runCatching { wm.addNetworkSuggestions(listOf(suggestion)) }
        }
    }

    @SuppressLint("MissingPermission")
    private fun detectGappsAndAccounts() {
        val hasGms = runCatching {
            packageManager.getPackageInfo("com.google.android.gms", PackageManager.PackageInfoFlags.of(0L))
            true
        }.getOrDefault(false)
        val googleAccount = runCatching {
            AccountManager.get(this).getAccountsByType("com.google").firstOrNull()?.name
        }.getOrNull()
        wizardState.update {
            it.copy(
                gappsAvailable = hasGms,
                signedInAccount = googleAccount,
            )
        }
    }

    private fun launchGmsGoogleSignIn() {
        wizardState.update { it.copy(googleSignInBusy = true) }
        runCatching {
            AccountManager.get(this).addAccount(
                "com.google",
                null,
                null,
                null,
                this,
                { future ->
                    runCatching { future.result }
                    runOnUiThread {
                        wizardState.update { it.copy(googleSignInBusy = false) }
                        detectGappsAndAccounts()
                    }
                },
                null,
            )
        }.onFailure {
            Log.w(TAG, "GMS addAccount failed: ${it.message}")
            wizardState.update { it.copy(googleSignInBusy = false) }
        }
    }

    private fun completeSetupAndExit() {
        if (completed) return
        completed = true
        runCatching {
            Settings.Global.putInt(contentResolver, Settings.Global.DEVICE_PROVISIONED, 1)
            Settings.Secure.putInt(contentResolver, "user_setup_complete", 1)
            Settings.Secure.putInt(contentResolver, "tv_user_setup_complete", 1)
        }.onFailure { Log.e(TAG, "Failed writing setup completion flags", it) }
        disableSelfAndExit()
    }

    private fun disableSelfAndExit() {
        runCatching {
            packageManager.setComponentEnabledSetting(
                ComponentName(this, SetupActivity::class.java),
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP,
            )
        }
        val next = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        runCatching { startActivity(next) }
        finish()
    }

    override fun onDestroy() {
        super.onDestroy()
        if (wifiReceiverRegistered) {
            runCatching { unregisterReceiver(wifiReceiver) }
            wifiReceiverRegistered = false
        }
        if (::bluetoothController.isInitialized) {
            bluetoothController.destroy()
        }
    }

    companion object {
        private const val TAG = "FranklinSetup"
    }
}

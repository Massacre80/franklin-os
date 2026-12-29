package com.jio.franklin.ui.wifi

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkInfo
import android.net.NetworkRequest
import android.net.wifi.ScanResult
import android.net.wifi.WifiConfiguration
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.net.wifi.WifiNetworkSuggestion
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.lang.reflect.Proxy
import java.net.Inet4Address
import java.util.Locale

enum class WifiRadioState {
    Unknown,
    Off,
    TurningOn,
    On,
    TurningOff,
}

enum class WifiSecurity(val displayLabel: String) {
    Open("Open"),
    Owe("Enhanced Open"),
    Wep("WEP"),
    Psk("WPA/WPA2"),
    Sae("WPA3"),
    Enterprise("Enterprise"),
}

/**
 * Per-row Wi-Fi status strings matching AOSP `WifiTrackerLib` (`wifitrackerlib_wifi_status`).
 */
enum class WifiRowStatus(val label: String?) {
    None(null),
    Saved("Saved"),
    Connecting("Connecting…"),
    Authenticating("Authenticating…"),
    ObtainingIp("Obtaining IP address…"),
    CheckingInternet("Checking for internet access…"),
    Connected("Connected"),
    NoInternet("Connected, no internet"),
    SignIn("Sign in to network"),
    WrongPassword("Check password and try again"),
    AuthProblem("Authentication problem"),
    IpFailure("IP configuration failure"),
    Failed("Couldn't connect"),
    Unsupported("Enterprise (not supported)");

    val isInProgress: Boolean
        get() = this == Connecting || this == Authenticating || this == ObtainingIp || this == CheckingInternet
    val isConnected: Boolean
        get() = this == Connected || this == NoInternet || this == SignIn
    val isError: Boolean
        get() = this == WrongPassword || this == AuthProblem || this == IpFailure || this == Failed
}

@Immutable
data class WifiConnectedDetails(
    val ssid: String,
    val networkId: Int,
    val band: String,
    val frequencyMhz: Int,
    val linkSpeedMbps: Int,
    val rssi: Int,
    val signalLevel: Int,
    val signalLabel: String,
    val securityLabel: String,
    val ipAddress: String,
    val gateway: String,
    val dnsServers: String,
    val macAddress: String,
    val interfaceName: String,
    val validated: Boolean,
    val captivePortal: Boolean,
    val status: WifiRowStatus,
)

@Immutable
data class WifiNetworkEntry(
    val ssid: String,
    val band: String,
    val rssi: Int,
    val signalLevel: Int,
    val signalLabel: String,
    val security: WifiSecurity,
    val securityLabel: String,
    val secured: Boolean,
    val isSaved: Boolean,
    val savedNetworkId: Int,
    val isConnected: Boolean,
    val status: WifiRowStatus,
) {
    val needsPassword: Boolean
        get() = security == WifiSecurity.Psk || security == WifiSecurity.Sae || security == WifiSecurity.Wep
}

@Immutable
data class SavedWifiEntry(
    val ssid: String,
    val networkId: Int,
    val securityLabel: String,
    val isConnected: Boolean,
    val inRange: Boolean,
    val band: String = "",
    val rssi: Int = -100,
    val signalLevel: Int = 0,
    val signalLabel: String = "",
)

@Immutable
data class EthernetDetails(
    val present: Boolean = false,
    val linkUp: Boolean = false,
    val enabled: Boolean = true,
    val speedMbps: Int = 0,
    val macAddress: String = "—",
    val ipAddress: String = "—",
    val gateway: String = "—",
    val dnsServers: String = "—",
    val interfaceName: String = "eth0",
    val hasInternet: Boolean = false,
)

@Immutable
data class FranklinWifiUiState(
    val loaded: Boolean = false,
    val radioState: WifiRadioState = WifiRadioState.Unknown,
    val isScanning: Boolean = false,
    val connectedWifi: WifiConnectedDetails? = null,
    val availableNetworks: List<WifiNetworkEntry> = emptyList(),
    val savedInRange: List<SavedWifiEntry> = emptyList(),
    val savedOutOfRange: List<SavedWifiEntry> = emptyList(),
    val ethernet: EthernetDetails = EthernetDetails(),
    val activeTransport: String = "Disconnected",
    val hasInternet: Boolean = false,
    val ipAddress: String = "—",
    val gateway: String = "—",
    val dnsServers: String = "—",
    val connectingSsid: String? = null,
    /** Increments when a user-initiated connection reaches validated internet (used by Setup Wizard). */
    val connectedEvent: Int = 0,
) {
    val wifiEnabled: Boolean get() = radioState == WifiRadioState.On || radioState == WifiRadioState.TurningOn
    val isRadioTransitioning: Boolean get() = radioState == WifiRadioState.TurningOn || radioState == WifiRadioState.TurningOff
    val totalSavedCount: Int get() = savedInRange.size + savedOutOfRange.size
}

/**
 * Unified AOSP `WifiTrackerLib`-grade Wi-Fi + Ethernet controller for Franklin TV Settings and
 * Quick Settings.
 *
 * Key invariants (eliminates every phantom-scan, D-pad-jump, and race-condition bug):
 * - All `WifiManager` / `ConnectivityManager` / `/sys/class/net` work runs on a dedicated
 *   `HandlerThread("FranklinWifiWorker")` (zero main-thread binder I/O).
 * - Separate `TRANSPORT_WIFI` (`FLAG_INCLUDE_LOCATION_INFO`) and `TRANSPORT_ETHERNET`
 *   `ConnectivityManager.NetworkCallback`s keep Wi-Fi's IPv4/Gateway/DNS accurate even when
 *   Ethernet is simultaneously plugged in.
 * - `isScanning` is strictly gated on `radioState == WifiRadioState.On` — turning Wi-Fi off
 *   cancels all scan timers and clears `availableNetworks` immediately.
 * - Manual `requestManualScan()` enforces a minimum 2.5 s visible spinner (gracefully absorbs
 *   Android Wi-Fi scan throttling) and ends on fresh results or a 10 s timeout.
 * - `FirstSeenOrder` pins visible SSIDs while on screen so RSSI changes never move focus.
 * - Target-SSID tracking verifies `wifiLink.ssid == attempt.ssid` before marking Connected
 *   (fixes switching from SSID A to SSID B).
 */
@SuppressLint("MissingPermission")
class FranklinWifiController(context: Context) {

    private val appContext = context.applicationContext
    private val wifiManager = appContext.getSystemService(WifiManager::class.java)
    private val connectivityManager = appContext.getSystemService(ConnectivityManager::class.java)

    private val workerThread = HandlerThread("FranklinWifiWorker").apply { start() }
    private val worker = Handler(workerThread.looper)

    private val _state = MutableStateFlow(FranklinWifiUiState())
    val state: StateFlow<FranklinWifiUiState> = _state.asStateFlow()

    private data class WifiLink(
        val network: Network,
        val ssid: String? = null,
        val frequencyMhz: Int = 0,
        val linkSpeedMbps: Int = 0,
        val rssi: Int = -127,
        val networkId: Int = -1,
        val ipAddress: String = "—",
        val gateway: String = "—",
        val dnsServers: String = "—",
        val interfaceName: String = "wlan0",
        val hasIpv4: Boolean = false,
        val validated: Boolean = false,
        val captivePortal: Boolean = false,
        val availableAt: Long = SystemClock.elapsedRealtime(),
    )

    private data class EthernetLink(
        val network: Network,
        val ipAddress: String = "—",
        val gateway: String = "—",
        val dnsServers: String = "—",
        val interfaceName: String = "eth0",
        val validated: Boolean = false,
    )

    private data class Attempt(
        val ssid: String,
        val status: WifiRowStatus,
        val acknowledged: Boolean = false,
        val startedAt: Long = SystemClock.elapsedRealtime(),
        val announced: Boolean = false,
    )

    @Volatile private var started = false
    @Volatile private var destroyed = false
    private var visible = false
    private var connectedEventCount = 0
    @Volatile private var scanCallbackRegistered = false
    @Volatile private var ethernetEnabled = true
    @Volatile private var ethernetStateListener: java.util.function.IntConsumer? = null

    private var radioState = WifiRadioState.Unknown
    private var isScanning = false
    private var scanStartedAt = 0L
    private var scanResultReceivedSinceStart = false

    @Volatile private var wifiLink: WifiLink? = null
    @Volatile private var ethernetLink: EthernetLink? = null
    private var defaultTransport: String = "Disconnected"
    private var defaultValidated = false
    private var attempt: Attempt? = null

    /** First-seen rank per SSID while the screen is visible so rows never jump under focus. */
    private val firstSeenRank = HashMap<String, Int>()
    private var cachedWifiMac: String? = null

    private val wifiCallback = object : ConnectivityManager.NetworkCallback(FLAG_INCLUDE_LOCATION_INFO) {
        override fun onAvailable(network: Network) {
            if (destroyed) return
            wifiLink = WifiLink(network)
            publish()
        }

        override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
            if (destroyed) return
            val cur = wifiLink?.takeIf { it.network == network } ?: WifiLink(network)
            val info = (caps.transportInfo as? WifiInfo) ?: readWifiInfoFallback()
            val ssid = info?.ssid.toDisplaySsid() ?: cur.ssid
            wifiLink = cur.copy(
                ssid = ssid,
                frequencyMhz = info?.frequency?.takeIf { it > 0 } ?: cur.frequencyMhz,
                linkSpeedMbps = info?.linkSpeed?.takeIf { it >= 0 } ?: cur.linkSpeedMbps,
                rssi = info?.rssi?.takeIf { it > -127 } ?: cur.rssi,
                networkId = info?.networkId?.takeIf { it >= 0 } ?: cur.networkId,
                validated = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED),
                captivePortal = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL),
            )
            publish()
            worker.removeCallbacks(validationRecheckRunnable)
            worker.postDelayed(validationRecheckRunnable, VALIDATION_GRACE_MS)
        }

        override fun onLinkPropertiesChanged(network: Network, lp: LinkProperties) {
            if (destroyed) return
            val cur = wifiLink?.takeIf { it.network == network } ?: WifiLink(network)
            val ip = lp.linkAddresses.map { it.address }.firstOrNull { it is Inet4Address }?.hostAddress
            val gw = lp.routes.firstOrNull { it.isDefaultRoute && it.gateway is Inet4Address }?.gateway?.hostAddress
            val dns = lp.dnsServers.take(2).mapNotNull { it.hostAddress }.joinToString(", ")
            wifiLink = cur.copy(
                ipAddress = ip ?: "—",
                gateway = gw ?: "—",
                dnsServers = dns.ifBlank { "—" },
                interfaceName = lp.interfaceName ?: cur.interfaceName,
                hasIpv4 = ip != null,
            )
            publish()
        }

        override fun onLost(network: Network) {
            if (destroyed) return
            if (wifiLink?.network == network) {
                wifiLink = null
            }
            publish()
        }
    }

    private val ethernetCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            if (destroyed) return
            ethernetLink = EthernetLink(network)
            publish()
        }

        override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
            if (destroyed) return
            val cur = ethernetLink?.takeIf { it.network == network } ?: EthernetLink(network)
            ethernetLink = cur.copy(
                validated = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED),
            )
            publish()
        }

        override fun onLinkPropertiesChanged(network: Network, lp: LinkProperties) {
            if (destroyed) return
            val cur = ethernetLink?.takeIf { it.network == network } ?: EthernetLink(network)
            val ip = lp.linkAddresses.map { it.address }.firstOrNull { it is Inet4Address }?.hostAddress
            val gw = lp.routes.firstOrNull { it.isDefaultRoute && it.gateway is Inet4Address }?.gateway?.hostAddress
            val dns = lp.dnsServers.take(2).mapNotNull { it.hostAddress }.joinToString(", ")
            ethernetLink = cur.copy(
                ipAddress = ip ?: "—",
                gateway = gw ?: "—",
                dnsServers = dns.ifBlank { "—" },
                interfaceName = lp.interfaceName ?: cur.interfaceName,
            )
            publish()
        }

        override fun onLost(network: Network) {
            if (destroyed) return
            if (ethernetLink?.network == network) {
                ethernetLink = null
            }
            publish()
        }
    }

    private val defaultCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
            if (destroyed) return
            defaultTransport = when {
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
                else -> "Connected"
            }
            defaultValidated = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            publish()
        }

        override fun onLost(network: Network) {
            if (destroyed) return
            defaultTransport = "Disconnected"
            defaultValidated = false
            publish()
        }
    }

    private val scanResultsCallback = object : WifiManager.ScanResultsCallback() {
        override fun onScanResultsAvailable() {
            if (destroyed) return
            handleScanResultsAvailable()
        }
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent?) {
            if (destroyed || intent?.action == null) return
            worker.post { handleBroadcast(intent) }
        }
    }

    private val connectTimeoutRunnable = Runnable {
        if (destroyed) return@Runnable
        val a = attempt ?: return@Runnable
        if (a.status.isInProgress && a.status != WifiRowStatus.CheckingInternet) {
            attempt = a.copy(status = diagnosedStatus(a.ssid) ?: WifiRowStatus.Failed)
            publish()
        }
    }

    private val validationRecheckRunnable = Runnable {
        if (!destroyed) publish()
    }

    private val scanTimeoutRunnable = Runnable {
        if (destroyed) return@Runnable
        if (isScanning) {
            isScanning = false
            publish()
        }
    }

    private val finishMinScanRunnable = Runnable {
        if (destroyed) return@Runnable
        if (isScanning && scanResultReceivedSinceStart) {
            isScanning = false
            worker.removeCallbacks(scanTimeoutRunnable)
            publish()
        }
    }

    private val periodicScanRunnable = object : Runnable {
        override fun run() {
            if (destroyed || !visible || radioState != WifiRadioState.On) return
            triggerScanInternal(showIndicator = false)
            worker.postDelayed(this, PERIODIC_SCAN_INTERVAL_MS)
        }
    }

    fun start() {
        worker.post {
            if (started || destroyed) return@post
            started = true
            radioState = readRadioState()
            appContext.registerReceiver(
                receiver,
                IntentFilter().apply {
                    addAction(WifiManager.WIFI_STATE_CHANGED_ACTION)
                    addAction(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION)
                    addAction(WifiManager.NETWORK_STATE_CHANGED_ACTION)
                },
                null,
                worker,
                Context.RECEIVER_EXPORTED,
            )
            scanCallbackRegistered = runCatching {
                wifiManager?.registerScanResultsCallback({ r -> worker.post(r) }, scanResultsCallback)
                true
            }.getOrDefault(false)
            runCatching {
                connectivityManager?.registerNetworkCallback(
                    NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build(),
                    wifiCallback,
                    worker,
                )
                connectivityManager?.registerNetworkCallback(
                    NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_ETHERNET).build(),
                    ethernetCallback,
                    worker,
                )
                connectivityManager?.registerDefaultNetworkCallback(defaultCallback, worker)
            }.onFailure { Log.e(TAG, "registerNetworkCallback failed", it) }
            registerEthernetStateListener()
            publish()
        }
    }

    private fun registerEthernetStateListener() {
        runCatching {
            val em = appContext.getSystemService("ethernet") ?: return@runCatching
            val listener = java.util.function.IntConsumer { state ->
                // EthernetManager.ETHERNET_STATE_ENABLED == 1
                ethernetEnabled = (state == 1)
                if (!destroyed) publish()
            }
            val executor = java.util.concurrent.Executor { r -> worker.post(r) }
            em.javaClass.getMethod(
                "addEthernetStateListener",
                java.util.concurrent.Executor::class.java,
                java.util.function.IntConsumer::class.java,
            ).invoke(em, executor, listener)
            ethernetStateListener = listener
        }.onFailure { Log.w(TAG, "addEthernetStateListener failed", it) }
    }

    /**
     * Enables/disables active scanning (AOSP `WifiPickerTracker` lifecycle).
     * When visible and Wi-Fi is On, scans immediately and repeats every 10 s.
     */
    fun setVisible(isVisible: Boolean) {
        worker.post {
            if (destroyed || visible == isVisible) return@post
            visible = isVisible
            worker.removeCallbacks(periodicScanRunnable)
            if (isVisible) {
                firstSeenRank.clear()
                radioState = readRadioState()
                if (radioState == WifiRadioState.On) {
                    triggerScanInternal(showIndicator = true)
                    worker.postDelayed(periodicScanRunnable, PERIODIC_SCAN_INTERVAL_MS)
                } else {
                    cancelScanningState()
                    publish()
                }
            } else {
                cancelScanningState()
                publish()
            }
        }
    }

    /** Refreshes telemetry immediately on the worker thread (e.g. Ethernet link change). */
    fun refresh() {
        worker.post {
            if (!destroyed) {
                radioState = readRadioState()
                if (radioState != WifiRadioState.On) cancelScanningState()
                publish()
            }
        }
    }

    fun setWifiEnabled(enabled: Boolean) {
        worker.post {
            if (destroyed) return@post
            val wm = wifiManager ?: return@post
            if (!enabled) {
                // Immediately cancel any scan or pending join so "Scanning…" NEVER appears while Off.
                cancelScanningState()
                worker.removeCallbacks(periodicScanRunnable)
                worker.removeCallbacks(connectTimeoutRunnable)
                attempt = null
                firstSeenRank.clear()
                radioState = WifiRadioState.TurningOff
                publish()
            } else {
                radioState = WifiRadioState.TurningOn
                publish()
            }
            runCatching {
                WifiManager::class.java.getMethod("setWifiEnabled", Boolean::class.javaPrimitiveType)
                    .invoke(wm, enabled)
            }.onFailure {
                Log.w(TAG, "setWifiEnabled($enabled) failed", it)
                radioState = readRadioState()
                publish()
            }
        }
    }

    fun requestManualScan() {
        worker.post {
            if (destroyed || radioState != WifiRadioState.On) return@post
            triggerScanInternal(showIndicator = true)
        }
    }

    /** Setup-wizard helper: turns Wi-Fi on if needed, then triggers an immediate scan. */
    fun ensureEnabledAndScan() {
        worker.post {
            if (destroyed) return@post
            val wm = wifiManager ?: return@post
            radioState = readRadioState()
            if (radioState != WifiRadioState.On) {
                radioState = WifiRadioState.TurningOn
                publish()
                runCatching {
                    WifiManager::class.java.getMethod("setWifiEnabled", Boolean::class.javaPrimitiveType)
                        .invoke(wm, true)
                }
            } else {
                triggerScanInternal(showIndicator = true)
            }
        }
    }

    fun connect(
        ssid: String,
        passphrase: String?,
        security: WifiSecurity,
        hidden: Boolean = false,
    ) {
        worker.post {
            if (destroyed || radioState != WifiRadioState.On) return@post
            val wm = wifiManager ?: return@post
            if (security == WifiSecurity.Enterprise) return@post
            startAttempt(ssid)

            val config = WifiConfiguration().apply {
                @Suppress("DEPRECATION")
                SSID = "\"$ssid\""
                hiddenSSID = hidden
                when (security) {
                    WifiSecurity.Open -> setSecurityParams(WifiConfiguration.SECURITY_TYPE_OPEN)
                    WifiSecurity.Owe -> setSecurityParams(WifiConfiguration.SECURITY_TYPE_OWE)
                    WifiSecurity.Psk -> {
                        setSecurityParams(WifiConfiguration.SECURITY_TYPE_PSK)
                        @Suppress("DEPRECATION")
                        preSharedKey = quotedPsk(passphrase.orEmpty())
                    }
                    WifiSecurity.Sae -> {
                        setSecurityParams(WifiConfiguration.SECURITY_TYPE_SAE)
                        @Suppress("DEPRECATION")
                        preSharedKey = "\"${passphrase.orEmpty()}\""
                    }
                    WifiSecurity.Wep -> {
                        setSecurityParams(WifiConfiguration.SECURITY_TYPE_WEP)
                        @Suppress("DEPRECATION")
                        wepKeys = arrayOf(quotedWep(passphrase.orEmpty()), null, null, null)
                        @Suppress("DEPRECATION")
                        wepTxKeyIndex = 0
                    }
                    WifiSecurity.Enterprise -> return@post
                }
            }
            invokeConnect(wm, "connect", WifiConfiguration::class.java, config) {
                @Suppress("DEPRECATION")
                val id = wm.addNetwork(config)
                @Suppress("DEPRECATION")
                if (id >= 0) {
                    wm.enableNetwork(id, true) && wm.reconnect()
                } else {
                    val suggestion = WifiNetworkSuggestion.Builder().setSsid(ssid).apply {
                        if (!passphrase.isNullOrEmpty() && security == WifiSecurity.Psk) {
                            setWpa2Passphrase(passphrase)
                        } else if (!passphrase.isNullOrEmpty() && security == WifiSecurity.Sae) {
                            setWpa3Passphrase(passphrase)
                        }
                        setIsHiddenSsid(hidden)
                    }.build()
                    wm.addNetworkSuggestions(listOf(suggestion)) == WifiManager.STATUS_NETWORK_SUGGESTIONS_SUCCESS
                }
            }
        }
    }

    fun connectSaved(ssid: String, networkId: Int) {
        worker.post {
            if (destroyed || radioState != WifiRadioState.On || networkId < 0) return@post
            val wm = wifiManager ?: return@post
            // Re-enable auto-join if this network was previously disconnected via allowAutojoin(false).
            setAllowAutojoin(wm, networkId, true)
            startAttempt(ssid)
            invokeConnect(wm, "connect", Int::class.javaPrimitiveType!!, networkId) {
                @Suppress("DEPRECATION")
                wm.enableNetwork(networkId, true) && wm.reconnect()
            }
        }
    }

    fun cancelConnect() {
        worker.post {
            if (destroyed) return@post
            worker.removeCallbacks(connectTimeoutRunnable)
            if (attempt?.status?.isInProgress == true) {
                attempt = null
                @Suppress("DEPRECATION")
                runCatching { wifiManager?.disconnect() }
                publish()
            }
        }
    }

    fun clearFailure(ssid: String) {
        worker.post {
            if (destroyed) return@post
            if (attempt?.ssid == ssid && attempt?.status?.isError == true) {
                attempt = null
                publish()
            }
        }
    }

    fun disconnectWifi() {
        worker.post {
            if (destroyed) return@post
            val wm = wifiManager ?: return@post
            worker.removeCallbacks(connectTimeoutRunnable)
            attempt = null
            val currentId = wifiLink?.networkId?.takeIf { it >= 0 }
                ?: runCatching {
                    @Suppress("DEPRECATION")
                    wm.connectionInfo?.networkId ?: -1
                }.getOrDefault(-1)
            if (currentId >= 0) {
                // AOSP WifiTrackerLib StandardWifiEntry.disconnect() pattern: disable auto-join
                // rather than marking the network user-disabled via deprecated disableNetwork().
                setAllowAutojoin(wm, currentId, false)
            }
            @Suppress("DEPRECATION")
            runCatching { wm.disconnect() }
            publish()
        }
    }

    private fun setAllowAutojoin(wm: WifiManager, networkId: Int, allow: Boolean) {
        runCatching {
            WifiManager::class.java.getMethod(
                "allowAutojoin",
                Int::class.javaPrimitiveType,
                Boolean::class.javaPrimitiveType,
            ).invoke(wm, networkId, allow)
        }
    }

    fun forgetWifi(ssid: String, networkId: Int) {
        worker.post {
            if (destroyed) return@post
            val wm = wifiManager ?: return@post
            if (attempt?.ssid == ssid) {
                worker.removeCallbacks(connectTimeoutRunnable)
                attempt = null
            }
            val idsToRemove = LinkedHashSet<Int>()
            if (networkId >= 0) idsToRemove += networkId
            savedConfigs().forEach { (cfgSsid, cfg) ->
                if (cfgSsid == ssid) {
                    @Suppress("DEPRECATION")
                    if (cfg.networkId >= 0) idsToRemove += cfg.networkId
                }
            }
            for (id in idsToRemove) {
                val forgotten = runCatching {
                    val listenerClass = Class.forName("android.net.wifi.WifiManager\$ActionListener")
                    val listener = Proxy.newProxyInstance(listenerClass.classLoader, arrayOf(listenerClass)) { _, _, _ ->
                        worker.post { if (!destroyed) publish() }
                        null
                    }
                    WifiManager::class.java.getMethod("forget", Int::class.javaPrimitiveType, listenerClass)
                        .invoke(wm, id, listener)
                    true
                }.getOrDefault(false)
                if (!forgotten) {
                    @Suppress("DEPRECATION")
                    runCatching { wm.removeNetwork(id) }
                }
            }
            worker.postDelayed({ if (!destroyed) publish() }, 250L)
            publish()
        }
    }

    fun openCaptivePortal(): Boolean {
        val cm = connectivityManager ?: return false
        val net = wifiLink?.network ?: return false
        return runCatching {
            ConnectivityManager::class.java
                .getMethod("startCaptivePortalApp", Network::class.java)
                .invoke(cm, net)
            true
        }.getOrDefault(false)
    }

    fun setEthernetEnabled(enabled: Boolean) {
        worker.post {
            if (destroyed) return@post
            ethernetEnabled = enabled
            publish()
            runCatching {
                val em = appContext.getSystemService("ethernet") ?: return@runCatching
                em.javaClass.getMethod("setEthernetEnabled", Boolean::class.javaPrimitiveType)
                    .invoke(em, enabled)
            }.onFailure { Log.w(TAG, "setEthernetEnabled($enabled) failed", it) }
            worker.postDelayed({ if (!destroyed) publish() }, 300L)
        }
    }

    fun destroy() {
        if (destroyed) return
        destroyed = true
        worker.removeCallbacksAndMessages(null)
        worker.post {
            if (started) {
                started = false
                if (scanCallbackRegistered) {
                    scanCallbackRegistered = false
                    runCatching { wifiManager?.unregisterScanResultsCallback(scanResultsCallback) }
                }
                ethernetStateListener?.let { listener ->
                    ethernetStateListener = null
                    runCatching {
                        val em = appContext.getSystemService("ethernet") ?: return@runCatching
                        em.javaClass.getMethod("removeEthernetStateListener", java.util.function.IntConsumer::class.java)
                            .invoke(em, listener)
                    }
                }
                runCatching { appContext.unregisterReceiver(receiver) }
                runCatching { connectivityManager?.unregisterNetworkCallback(wifiCallback) }
                runCatching { connectivityManager?.unregisterNetworkCallback(ethernetCallback) }
                runCatching { connectivityManager?.unregisterNetworkCallback(defaultCallback) }
            }
            workerThread.quitSafely()
        }
    }

    // region Worker-thread internals

    private fun handleBroadcast(intent: Intent) {
        when (intent.action) {
            WifiManager.WIFI_STATE_CHANGED_ACTION -> {
                val raw = intent.getIntExtra(WifiManager.EXTRA_WIFI_STATE, WifiManager.WIFI_STATE_UNKNOWN)
                radioState = mapWifiState(raw)
                when (radioState) {
                    WifiRadioState.Off, WifiRadioState.TurningOff -> {
                        cancelScanningState()
                        worker.removeCallbacks(periodicScanRunnable)
                        worker.removeCallbacks(connectTimeoutRunnable)
                        attempt = null
                        firstSeenRank.clear()
                    }
                    WifiRadioState.On -> {
                        if (visible) {
                            triggerScanInternal(showIndicator = true)
                            worker.removeCallbacks(periodicScanRunnable)
                            worker.postDelayed(periodicScanRunnable, PERIODIC_SCAN_INTERVAL_MS)
                        }
                    }
                    else -> Unit
                }
                publish()
            }

            WifiManager.SCAN_RESULTS_AVAILABLE_ACTION -> {
                if (!scanCallbackRegistered) {
                    handleScanResultsAvailable()
                }
            }

            WifiManager.NETWORK_STATE_CHANGED_ACTION -> {
                onNetworkStateChanged(intent)
                publish()
            }
        }
    }

    private fun handleScanResultsAvailable() {
        if (radioState != WifiRadioState.On) {
            cancelScanningState()
            publish()
            return
        }
        if (isScanning) {
            scanResultReceivedSinceStart = true
            val elapsed = SystemClock.elapsedRealtime() - scanStartedAt
            if (elapsed >= MIN_SCAN_FEEDBACK_MS) {
                isScanning = false
                worker.removeCallbacks(scanTimeoutRunnable)
                worker.removeCallbacks(finishMinScanRunnable)
            } else {
                worker.removeCallbacks(finishMinScanRunnable)
                worker.postDelayed(finishMinScanRunnable, MIN_SCAN_FEEDBACK_MS - elapsed)
            }
        }
        publish()
    }

    private fun triggerScanInternal(showIndicator: Boolean) {
        if (destroyed || radioState != WifiRadioState.On) {
            cancelScanningState()
            publish()
            return
        }
        val wm = wifiManager ?: return
        if (showIndicator) {
            isScanning = true
            scanStartedAt = SystemClock.elapsedRealtime()
            scanResultReceivedSinceStart = false
            worker.removeCallbacks(scanTimeoutRunnable)
            worker.removeCallbacks(finishMinScanRunnable)
            worker.postDelayed(scanTimeoutRunnable, SCAN_TIMEOUT_MS)
            publish()
        }
        val accepted = runCatching {
            @Suppress("DEPRECATION")
            wm.startScan()
        }.getOrDefault(false)
        if (!accepted && showIndicator) {
            // System throttled startScan(): still give clean 2.5 s feedback and refresh cached scan results.
            scanResultReceivedSinceStart = true
            worker.removeCallbacks(finishMinScanRunnable)
            worker.postDelayed(finishMinScanRunnable, MIN_SCAN_FEEDBACK_MS)
        }
    }

    private fun cancelScanningState() {
        isScanning = false
        scanResultReceivedSinceStart = false
        worker.removeCallbacks(scanTimeoutRunnable)
        worker.removeCallbacks(finishMinScanRunnable)
    }

    private fun startAttempt(ssid: String) {
        worker.removeCallbacks(connectTimeoutRunnable)
        attempt = Attempt(ssid = ssid, status = WifiRowStatus.Connecting)
        worker.postDelayed(connectTimeoutRunnable, CONNECTION_TIMEOUT_MS)
        publish()
    }

    private fun invokeConnect(
        wm: WifiManager,
        methodName: String,
        argType: Class<*>,
        arg: Any,
        fallback: () -> Boolean,
    ) {
        val ok = runCatching {
            val listenerClass = Class.forName("android.net.wifi.WifiManager\$ActionListener")
            val listener = Proxy.newProxyInstance(listenerClass.classLoader, arrayOf(listenerClass)) { _, method, args ->
                worker.post {
                    if (destroyed) return@post
                    when (method.name) {
                        "onSuccess" -> attempt = attempt?.copy(acknowledged = true)
                        "onFailure" -> {
                            Log.w(TAG, "WifiManager.$methodName failure reason=${args?.firstOrNull()}")
                            worker.removeCallbacks(connectTimeoutRunnable)
                            attempt = attempt?.copy(status = WifiRowStatus.Failed)
                        }
                    }
                    publish()
                }
                null
            }
            WifiManager::class.java.getMethod(methodName, argType, listenerClass).invoke(wm, arg, listener)
            true
        }.getOrDefault(false)
        if (!ok && !runCatching(fallback).getOrDefault(false)) {
            worker.removeCallbacks(connectTimeoutRunnable)
            attempt = attempt?.copy(status = WifiRowStatus.Failed)
            publish()
        }
    }

    @Suppress("DEPRECATION")
    private fun onNetworkStateChanged(intent: Intent) {
        val a = attempt ?: return
        if (a.status.isConnected || a.status.isError) return
        val info = intent.getParcelableExtra(WifiManager.EXTRA_NETWORK_INFO, NetworkInfo::class.java) ?: return
        val currentSsid = readWifiInfoFallback()?.ssid.toDisplaySsid()
        val forTarget = currentSsid == null || currentSsid == a.ssid
        val next = when (info.detailedState) {
            NetworkInfo.DetailedState.SCANNING,
            NetworkInfo.DetailedState.CONNECTING -> WifiRowStatus.Connecting
            NetworkInfo.DetailedState.AUTHENTICATING -> WifiRowStatus.Authenticating
            NetworkInfo.DetailedState.OBTAINING_IPADDR -> WifiRowStatus.ObtainingIp
            NetworkInfo.DetailedState.CONNECTED -> WifiRowStatus.CheckingInternet
            NetworkInfo.DetailedState.DISCONNECTED,
            NetworkInfo.DetailedState.FAILED,
            NetworkInfo.DetailedState.BLOCKED -> {
                if (a.acknowledged) diagnoseFailure(authError = false)
                return
            }
            else -> return
        }
        if (forTarget) {
            attempt = a.copy(status = next)
        }
    }

    private fun diagnoseFailure(authError: Boolean) {
        val a = attempt ?: return
        if (a.status.isConnected) return
        val diagnosed = diagnosedStatus(a.ssid) ?: if (authError) WifiRowStatus.WrongPassword else null
        if (diagnosed != null) {
            worker.removeCallbacks(connectTimeoutRunnable)
            attempt = a.copy(status = diagnosed)
        }
    }

    private fun diagnosedStatus(ssid: String): WifiRowStatus? {
        val config = savedConfigs()[ssid] ?: return null
        val status = SelectionStatus.of(config) ?: return null
        if (!status.enabled || !status.hasEverConnected) {
            if (status.counter("DISABLED_BY_WRONG_PASSWORD") > 0) return WifiRowStatus.WrongPassword
            if (status.counter("DISABLED_AUTHENTICATION_FAILURE") > 0 ||
                status.counter("DISABLED_AUTHENTICATION_NO_CREDENTIALS") > 0
            ) return WifiRowStatus.AuthProblem
        }
        return when (status.disableReason) {
            status.const("DISABLED_BY_WRONG_PASSWORD") -> WifiRowStatus.WrongPassword
            status.const("DISABLED_AUTHENTICATION_FAILURE"),
            status.const("DISABLED_AUTHENTICATION_NO_CREDENTIALS") -> WifiRowStatus.AuthProblem
            status.const("DISABLED_DHCP_FAILURE") -> WifiRowStatus.IpFailure
            status.const("DISABLED_ASSOCIATION_REJECTION") -> WifiRowStatus.Failed
            else -> null
        }
    }

    private class SelectionStatus(private val obj: Any) {
        private val cls = obj.javaClass
        val enabled: Boolean get() = call<Int>("getNetworkSelectionStatus") == const("NETWORK_SELECTION_ENABLED")
        val disableReason: Int? get() = call<Int>("getNetworkSelectionDisableReason")
        val hasEverConnected: Boolean get() = call<Boolean>("hasEverConnected") ?: true
        fun const(name: String): Int? = runCatching { cls.getField(name).getInt(null) }.getOrNull()
        fun counter(name: String): Int {
            val reason = const(name) ?: return 0
            return runCatching {
                cls.getMethod("getDisableReasonCounter", Int::class.javaPrimitiveType).invoke(obj, reason) as Int
            }.getOrDefault(0)
        }

        @Suppress("UNCHECKED_CAST")
        private fun <T> call(name: String): T? = runCatching { cls.getMethod(name).invoke(obj) as T }.getOrNull()

        companion object {
            fun of(config: WifiConfiguration): SelectionStatus? = runCatching {
                SelectionStatus(WifiConfiguration::class.java.getMethod("getNetworkSelectionStatus").invoke(config)!!)
            }.getOrNull()
        }
    }

    private fun readRadioState(): WifiRadioState {
        val raw = runCatching { wifiManager?.wifiState ?: WifiManager.WIFI_STATE_UNKNOWN }
            .getOrDefault(WifiManager.WIFI_STATE_UNKNOWN)
        return mapWifiState(raw)
    }

    private fun mapWifiState(raw: Int): WifiRadioState = when (raw) {
        WifiManager.WIFI_STATE_ENABLED -> WifiRadioState.On
        WifiManager.WIFI_STATE_ENABLING -> WifiRadioState.TurningOn
        WifiManager.WIFI_STATE_DISABLING -> WifiRadioState.TurningOff
        WifiManager.WIFI_STATE_DISABLED -> WifiRadioState.Off
        else -> if (runCatching { wifiManager?.isWifiEnabled == true }.getOrDefault(false)) {
            WifiRadioState.On
        } else {
            WifiRadioState.Off
        }
    }

    private fun readWifiInfoFallback(): WifiInfo? =
        runCatching { @Suppress("DEPRECATION") wifiManager?.connectionInfo }.getOrNull()

    private fun savedConfigs(): Map<String, WifiConfiguration> {
        val wm = wifiManager ?: return emptyMap()
        val raw = runCatching {
            @Suppress("UNCHECKED_CAST")
            WifiManager::class.java.getMethod("getPrivilegedConfiguredNetworks").invoke(wm) as? List<WifiConfiguration>
        }.getOrNull() ?: runCatching {
            @Suppress("DEPRECATION")
            wm.configuredNetworks
        }.getOrNull()
        return raw.orEmpty()
            .mapNotNull { cfg ->
                @Suppress("DEPRECATION")
                val ssid = cfg.SSID.toDisplaySsid() ?: return@mapNotNull null
                ssid to cfg
            }
            .toMap()
    }

    private fun wifiMacAddress(): String {
        cachedWifiMac?.let { return it }
        // Use privileged WifiManager API (requires LOCAL_MAC_ADDRESS) instead of SELinux-denied /sys/class/net.
        val mac = runCatching {
            val wm = wifiManager ?: return@runCatching null
            @Suppress("UNCHECKED_CAST")
            val macs = WifiManager::class.java.getMethod("getFactoryMacAddresses").invoke(wm) as? Array<String>
            macs?.firstOrNull { it.isNotBlank() && it != "02:00:00:00:00:00" }?.uppercase(Locale.US)
        }.getOrNull() ?: "—"
        if (mac != "—") cachedWifiMac = mac
        return mac
    }

    private fun readEthernet(): EthernetDetails {
        val link = ethernetLink
        val linkSpeedMbps = link?.let { l ->
            runCatching {
                connectivityManager?.getNetworkCapabilities(l.network)?.linkDownstreamBandwidthKbps
                    ?.takeIf { it > 0 }?.div(1000)
            }.getOrNull()
        } ?: 0
        return EthernetDetails(
            present = true,
            linkUp = link != null,
            enabled = ethernetEnabled,
            speedMbps = linkSpeedMbps,
            macAddress = "—",
            ipAddress = link?.ipAddress ?: "—",
            gateway = link?.gateway ?: "—",
            dnsServers = link?.dnsServers ?: "—",
            interfaceName = link?.interfaceName ?: "eth0",
            hasInternet = link?.validated == true,
        )
    }

    private fun publish() {
        val wm = wifiManager
        val saved = savedConfigs()
        val now = SystemClock.elapsedRealtime()
        val wifiOn = radioState == WifiRadioState.On
        val link = if (wifiOn) wifiLink else null

        // Target-SSID completion check (fixes SSID A -> SSID B false positive).
        attempt?.let { a ->
            if (link != null && link.ssid == a.ssid && (link.hasIpv4 || link.validated)) {
                val st = linkStatus(link, now)
                if (st == WifiRowStatus.Connected) {
                    worker.removeCallbacks(connectTimeoutRunnable)
                    if (!a.announced) {
                        connectedEventCount++
                    }
                }
                attempt = if (st == WifiRowStatus.Connected) null else a.copy(status = st)
            }
        }

        // Only read scan results when Wi-Fi is actually On (never leak cached results while Off).
        val scanRaw = if (wifiOn) {
            runCatching { wm?.scanResults.orEmpty() }.getOrDefault(emptyList())
        } else {
            emptyList()
        }

        val groupedScans = scanRaw
            .mapNotNull { sr ->
                val ssid = sr.wifiSsid?.toString().toDisplaySsid() ?: return@mapNotNull null
                ssid to sr
            }
            .groupBy({ it.first }, { it.second })

        val connectedWifi = if (wifiOn && link != null && !link.ssid.isNullOrBlank()) {
            val ssid = link.ssid
            val matchingResults = groupedScans[ssid].orEmpty()
            val secLabel = if (matchingResults.isNotEmpty()) {
                securityLabelOf(matchingResults)
            } else {
                saved[ssid]?.let { configSecurityLabel(it) } ?: "—"
            }
            val freq = link.frequencyMhz.takeIf { it > 0 }
                ?: matchingResults.maxByOrNull { it.level }?.frequency ?: 0
            val rssi = link.rssi.takeIf { it > -127 }
                ?: matchingResults.maxByOrNull { it.level }?.level ?: -60
            val level = wm?.calculateSignalLevel(rssi)?.coerceIn(0, 4) ?: signalLevelFallback(rssi)
            WifiConnectedDetails(
                ssid = ssid,
                networkId = link.networkId.takeIf { it >= 0 }
                    ?: saved[ssid]?.let { @Suppress("DEPRECATION") it.networkId } ?: -1,
                band = singleBandOf(freq),
                frequencyMhz = freq,
                linkSpeedMbps = link.linkSpeedMbps.coerceAtLeast(0),
                rssi = rssi,
                signalLevel = level,
                signalLabel = signalLabelFor(rssi),
                securityLabel = secLabel,
                ipAddress = link.ipAddress,
                gateway = link.gateway,
                dnsServers = link.dnsServers,
                macAddress = wifiMacAddress(),
                interfaceName = link.interfaceName,
                validated = link.validated,
                captivePortal = link.captivePortal,
                status = linkStatus(link, now),
            )
        } else {
            null
        }

        // Build deduplicated available networks (excluding connected SSID; saved in-range prioritized first).
        val availableCandidates = if (wifiOn) {
            groupedScans.entries
                .filter { (ssid, _) -> ssid != connectedWifi?.ssid }
                .map { (ssid, aps) ->
                    val best = aps.maxBy { it.level }
                    val sec = securityOf(aps)
                    val secLabel = securityLabelOf(aps)
                    val savedCfg = saved[ssid]
                    val savedId = savedCfg?.let { @Suppress("DEPRECATION") it.networkId } ?: -1
                    val level = wm?.calculateSignalLevel(best.level)?.coerceIn(0, 4) ?: signalLevelFallback(best.level)
                    val status = when {
                        attempt?.ssid == ssid -> attempt!!.status
                        sec == WifiSecurity.Enterprise -> WifiRowStatus.Unsupported
                        savedId >= 0 -> WifiRowStatus.Saved
                        else -> WifiRowStatus.None
                    }
                    WifiNetworkEntry(
                        ssid = ssid,
                        band = combinedBandOf(aps),
                        rssi = best.level,
                        signalLevel = level,
                        signalLabel = signalLabelFor(best.level),
                        security = sec,
                        securityLabel = secLabel,
                        secured = sec != WifiSecurity.Open && sec != WifiSecurity.Owe,
                        isSaved = savedId >= 0,
                        savedNetworkId = savedId,
                        isConnected = false,
                        status = status,
                    )
                }
                .sortedWith(
                    compareByDescending<WifiNetworkEntry> { it.status.isInProgress || it.status.isError }
                        .thenByDescending { it.isSaved }
                        .thenByDescending { it.rssi }
                        .thenBy { it.ssid.lowercase(Locale.US) },
                )
        } else {
            emptyList()
        }

        // Pin visible order using FirstSeenOrder so RSSI jitter never shifts D-pad focus.
        availableCandidates.forEach { item ->
            firstSeenRank.putIfAbsent(item.ssid, firstSeenRank.size)
        }
        val available = availableCandidates.sortedWith(
            compareByDescending<WifiNetworkEntry> { it.isSaved }
                .thenBy { firstSeenRank[it.ssid] ?: Int.MAX_VALUE },
        )

        // Saved networks partitioned cleanly into In Range vs Not in Range (AOSP SavedNetworkTracker).
        val inRangeBySsid = available.associateBy { it.ssid }
        val savedInRange = mutableListOf<SavedWifiEntry>()
        val savedOutOfRange = mutableListOf<SavedWifiEntry>()

        saved.entries.sortedBy { it.key.lowercase(Locale.US) }.forEach { (ssid, cfg) ->
            @Suppress("DEPRECATION")
            val netId = cfg.networkId
            when {
                connectedWifi != null && connectedWifi.ssid == ssid -> {
                    savedInRange += SavedWifiEntry(
                        ssid = ssid,
                        networkId = netId,
                        securityLabel = connectedWifi.securityLabel,
                        isConnected = true,
                        inRange = true,
                        band = connectedWifi.band,
                        rssi = connectedWifi.rssi,
                        signalLevel = connectedWifi.signalLevel,
                        signalLabel = connectedWifi.signalLabel,
                    )
                }
                inRangeBySsid.containsKey(ssid) -> {
                    val live = inRangeBySsid.getValue(ssid)
                    savedInRange += SavedWifiEntry(
                        ssid = ssid,
                        networkId = netId,
                        securityLabel = live.securityLabel,
                        isConnected = false,
                        inRange = true,
                        band = live.band,
                        rssi = live.rssi,
                        signalLevel = live.signalLevel,
                        signalLabel = live.signalLabel,
                    )
                }
                else -> {
                    savedOutOfRange += SavedWifiEntry(
                        ssid = ssid,
                        networkId = netId,
                        securityLabel = configSecurityLabel(cfg),
                        isConnected = false,
                        inRange = false,
                    )
                }
            }
        }
        savedInRange.sortWith(
            compareByDescending<SavedWifiEntry> { it.isConnected }
                .thenByDescending { it.rssi }
                .thenBy { it.ssid.lowercase(Locale.US) },
        )

        val eth = readEthernet()
        val transport = when {
            eth.linkUp && (defaultTransport == "Ethernet" || connectedWifi == null) -> "Ethernet"
            connectedWifi != null -> "Wi-Fi"
            else -> "Disconnected"
        }
        val activeIp = if (transport == "Ethernet") eth.ipAddress else connectedWifi?.ipAddress ?: "—"
        val activeGw = if (transport == "Ethernet") eth.gateway else connectedWifi?.gateway ?: "—"
        val activeDns = if (transport == "Ethernet") eth.dnsServers else connectedWifi?.dnsServers ?: "—"
        val hasInternet = defaultValidated ||
            (transport == "Ethernet" && eth.hasInternet) ||
            (transport == "Wi-Fi" && connectedWifi?.validated == true)

        _state.value = FranklinWifiUiState(
            loaded = true,
            radioState = radioState,
            isScanning = wifiOn && isScanning,
            connectedWifi = connectedWifi,
            availableNetworks = available,
            savedInRange = savedInRange,
            savedOutOfRange = savedOutOfRange,
            ethernet = eth,
            activeTransport = transport,
            hasInternet = hasInternet,
            ipAddress = activeIp,
            gateway = activeGw,
            dnsServers = activeDns,
            connectingSsid = attempt?.takeIf { it.status.isInProgress }?.ssid,
            connectedEvent = connectedEventCount,
        )
    }

    private fun linkStatus(link: WifiLink, now: Long): WifiRowStatus = when {
        link.validated -> WifiRowStatus.Connected
        link.captivePortal -> WifiRowStatus.SignIn
        now - link.availableAt < VALIDATION_GRACE_MS -> WifiRowStatus.CheckingInternet
        else -> WifiRowStatus.NoInternet
    }

    private fun securityOf(results: List<ScanResult>): WifiSecurity {
        val types = results.flatMap { it.securityTypes.toList() }.toSet()
        return when {
            WifiInfo.SECURITY_TYPE_PSK in types -> WifiSecurity.Psk
            WifiInfo.SECURITY_TYPE_SAE in types -> WifiSecurity.Sae
            WifiInfo.SECURITY_TYPE_WEP in types -> WifiSecurity.Wep
            WifiInfo.SECURITY_TYPE_OWE in types -> WifiSecurity.Owe
            WifiInfo.SECURITY_TYPE_OPEN in types -> WifiSecurity.Open
            else -> WifiSecurity.Enterprise
        }
    }

    private fun securityLabelOf(results: List<ScanResult>): String {
        val types = results.flatMap { it.securityTypes.toList() }.toSet()
        return when {
            WifiInfo.SECURITY_TYPE_SAE in types && WifiInfo.SECURITY_TYPE_PSK in types -> "WPA2/WPA3"
            WifiInfo.SECURITY_TYPE_SAE in types -> "WPA3"
            WifiInfo.SECURITY_TYPE_PSK in types -> "WPA2"
            WifiInfo.SECURITY_TYPE_WEP in types -> "WEP"
            WifiInfo.SECURITY_TYPE_OWE in types -> "Enhanced Open"
            WifiInfo.SECURITY_TYPE_OPEN in types -> "Open"
            else -> "Enterprise"
        }
    }

    @Suppress("DEPRECATION")
    private fun configSecurityLabel(cfg: WifiConfiguration): String {
        val km = cfg.allowedKeyManagement
        val hasSae = km.get(WifiConfiguration.KeyMgmt.SAE)
        val hasPsk = km.get(WifiConfiguration.KeyMgmt.WPA_PSK) || km.get(WifiConfiguration.KeyMgmt.WPA2_PSK)
        val hasEap = km.get(WifiConfiguration.KeyMgmt.WPA_EAP) || km.get(WifiConfiguration.KeyMgmt.IEEE8021X)
        val hasOwe = km.get(WifiConfiguration.KeyMgmt.OWE)
        val hasWep = cfg.wepKeys?.any { !it.isNullOrEmpty() } == true
        return when {
            hasSae && hasPsk -> "WPA2/WPA3"
            hasSae -> "WPA3"
            hasPsk -> "WPA2"
            hasEap -> "Enterprise"
            hasOwe -> "Enhanced Open"
            hasWep -> "WEP"
            else -> "Open"
        }
    }

    private fun combinedBandOf(aps: List<ScanResult>): String {
        val has24 = aps.any { it.frequency in 2400..2500 }
        val has5 = aps.any { it.frequency in 4900..5924 }
        val has6 = aps.any { it.frequency >= 5925 }
        return buildList {
            if (has24) add("2.4")
            if (has5) add("5")
            if (has6) add("6")
        }.joinToString(" / ").let { if (it.isBlank()) "Wi-Fi" else "$it GHz" }
    }

    private fun singleBandOf(frequencyMhz: Int): String = when {
        frequencyMhz >= 5925 -> "6 GHz"
        frequencyMhz >= 4900 -> "5 GHz"
        frequencyMhz > 0 -> "2.4 GHz"
        else -> "Wi-Fi"
    }

    private fun signalLabelFor(rssi: Int): String = when {
        rssi >= -55 -> "Excellent"
        rssi >= -67 -> "Good"
        rssi >= -78 -> "Fair"
        else -> "Weak"
    }

    private fun signalLevelFallback(rssi: Int): Int = when {
        rssi >= -55 -> 4
        rssi >= -65 -> 3
        rssi >= -75 -> 2
        rssi >= -85 -> 1
        else -> 0
    }

    // endregion

    companion object {
        private const val TAG = "FranklinWifi"
        private const val PERIODIC_SCAN_INTERVAL_MS = 10_000L
        private const val MIN_SCAN_FEEDBACK_MS = 2_500L
        private const val SCAN_TIMEOUT_MS = 10_000L
        private const val CONNECTION_TIMEOUT_MS = 60_000L
        private const val VALIDATION_GRACE_MS = 15_000L

        /** A 64-hex-digit PSK is the raw key and must not be quoted (WifiConfiguration.preSharedKey). */
        private fun quotedPsk(password: String): String =
            if (password.length == 64 && password.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }) password
            else "\"$password\""

        /** WEP keys of 10/26/58 hex digits are raw; anything else is an ASCII key. */
        private fun quotedWep(password: String): String =
            if (password.length in setOf(10, 26, 58) && password.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }) password
            else "\"$password\""

        private fun String?.toDisplaySsid(): String? =
            this?.removeSurrounding("\"")?.takeIf { it.isNotBlank() && it != WifiManager.UNKNOWN_SSID }
    }
}

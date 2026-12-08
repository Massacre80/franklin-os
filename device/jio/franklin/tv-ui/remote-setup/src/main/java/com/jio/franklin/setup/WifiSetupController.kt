package com.jio.franklin.setup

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
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.lang.reflect.Proxy
import java.net.Inet4Address

/**
 * Status of one row in the Wi-Fi list. Labels are the ones Android uses for the same states
 * (WifiTrackerLib `wifitrackerlib_wifi_status` and failure strings), shown inline under the SSID.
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
    Unsupported("Set up in Settings after setup");

    val isInProgress get() = this == Connecting || this == Authenticating || this == ObtainingIp || this == CheckingInternet
    val isConnected get() = this == Connected || this == NoInternet || this == SignIn
    val isError get() = this == WrongPassword || this == AuthProblem || this == IpFailure || this == Failed
}

enum class WifiSecurity { Open, Owe, Wep, Psk, Sae, Enterprise }

data class WifiOption(
    val ssid: String,
    val band: String,
    /** 0..4, from [WifiManager.calculateSignalLevel]. */
    val signalLevel: Int,
    val security: WifiSecurity,
    val savedNetworkId: Int = -1,
    val status: WifiRowStatus = WifiRowStatus.None,
) {
    val secured: Boolean get() = security != WifiSecurity.Open && security != WifiSecurity.Owe
    val needsPassword: Boolean get() = security == WifiSecurity.Psk || security == WifiSecurity.Sae || security == WifiSecurity.Wep
}

data class WifiUiState(
    val networks: List<WifiOption> = emptyList(),
    /** SSID of the Wi-Fi network that is up (L3 connected), from the NetworkCallback. */
    val connectedSsid: String? = null,
    /** Default network is VALIDATED (real internet), from the default NetworkCallback. */
    val internetValidated: Boolean = false,
    val ethernetConnected: Boolean = false,
    /** Increments when a connection the user started here reaches validated internet. */
    val connectedEvent: Int = 0,
)

/**
 * Wi-Fi state for the setup wizard, tracked the way AOSP TvSettings / WifiTrackerLib do:
 * - Connected / IP / internet come from [ConnectivityManager.NetworkCallback] registered with
 *   [ConnectivityManager.NetworkCallback.FLAG_INCLUDE_LOCATION_INFO] (so the WifiInfo SSID is not
 *   redacted): onAvailable, onLinkPropertiesChanged (IPv4 address), onCapabilitiesChanged
 *   (VALIDATED / CAPTIVE_PORTAL).
 * - Pre-L3 progress (Connecting / Authenticating / Obtaining IP) comes from
 *   NETWORK_STATE_CHANGED_ACTION's NetworkInfo, as in WifiEntry.getConnectingDescription.
 * - Failures come from the network's NetworkSelectionStatus, as in TvSettings
 *   ConnectState.diagnoseConnectionFailure, plus the WifiManager.connect ActionListener and a
 *   60 s timeout (ConnectState.CONNECTION_TIMEOUT).
 */
class WifiSetupController(context: Context) {

    private val appContext = context.applicationContext
    private val wifiManager = appContext.getSystemService(WifiManager::class.java)
    private val connectivityManager = appContext.getSystemService(ConnectivityManager::class.java)
    private val handler = Handler(Looper.getMainLooper())

    private val _state = MutableStateFlow(WifiUiState())
    val state: StateFlow<WifiUiState> = _state.asStateFlow()

    /** The Wi-Fi network currently up, as reported by the NetworkCallback. */
    private data class WifiLink(
        val network: Network,
        val ssid: String? = null,
        val hasIpv4: Boolean = false,
        val validated: Boolean = false,
        val captivePortal: Boolean = false,
        val availableAt: Long = SystemClock.elapsedRealtime(),
    )

    /** A connection the user started from this screen. */
    private data class Attempt(
        val ssid: String,
        val status: WifiRowStatus,
        val acknowledged: Boolean = false,
        val startedAt: Long = SystemClock.elapsedRealtime(),
        val announced: Boolean = false,
    )

    private var wifiLink: WifiLink? = null
    private var attempt: Attempt? = null
    private var started = false

    private val wifiCallback = object : ConnectivityManager.NetworkCallback(FLAG_INCLUDE_LOCATION_INFO) {
        override fun onAvailable(network: Network) {
            wifiLink = WifiLink(network)
            publish()
        }

        override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
            val current = wifiLink?.takeIf { it.network == network } ?: WifiLink(network)
            val ssid = (caps.transportInfo as? WifiInfo)?.ssid.toDisplaySsid()
            wifiLink = current.copy(
                ssid = ssid ?: current.ssid,
                validated = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED),
                captivePortal = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL),
            )
            publish()
            // "Checking for internet access" becomes "no internet" if validation never arrives.
            handler.removeCallbacks(republish)
            handler.postDelayed(republish, VALIDATION_GRACE_MS)
        }

        override fun onLinkPropertiesChanged(network: Network, lp: LinkProperties) {
            val current = wifiLink?.takeIf { it.network == network } ?: WifiLink(network)
            wifiLink = current.copy(hasIpv4 = lp.linkAddresses.any { it.address is Inet4Address })
            publish()
        }

        override fun onLost(network: Network) {
            if (wifiLink?.network == network) wifiLink = null
            publish()
        }
    }

    private val defaultCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
            _state.value = _state.value.copy(
                internetValidated = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED),
                ethernetConnected = caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET),
            )
            publish()
        }

        override fun onLost(network: Network) {
            _state.value = _state.value.copy(internetValidated = false, ethernetConnected = false)
            publish()
        }
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                WifiManager.NETWORK_STATE_CHANGED_ACTION -> onNetworkStateChanged(intent)
                WifiManager.SUPPLICANT_STATE_CHANGED_ACTION -> {
                    @Suppress("DEPRECATION")
                    val error = intent.getIntExtra(WifiManager.EXTRA_SUPPLICANT_ERROR, -1)
                    @Suppress("DEPRECATION")
                    if (error == WifiManager.ERROR_AUTHENTICATING) diagnoseFailure(authError = true)
                }
            }
            publish()
        }
    }

    private val timeout = Runnable {
        val a = attempt ?: return@Runnable
        if (a.status.isInProgress && a.status != WifiRowStatus.CheckingInternet) {
            attempt = a.copy(status = diagnosedStatus(a.ssid) ?: WifiRowStatus.Failed)
            publish()
        }
    }

    private val republish = Runnable { publish() }

    private val periodicScan = object : Runnable {
        override fun run() {
            scan()
            handler.postDelayed(this, SCAN_INTERVAL_MS)
        }
    }

    fun start() {
        if (started) return
        started = true
        appContext.registerReceiver(
            receiver,
            IntentFilter().apply {
                addAction(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION)
                addAction(WifiManager.WIFI_STATE_CHANGED_ACTION)
                addAction(WifiManager.NETWORK_STATE_CHANGED_ACTION)
                @Suppress("DEPRECATION")
                addAction(WifiManager.SUPPLICANT_STATE_CHANGED_ACTION)
            },
            Context.RECEIVER_NOT_EXPORTED,
        )
        runCatching {
            connectivityManager?.registerNetworkCallback(
                NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build(),
                wifiCallback,
                handler,
            )
            connectivityManager?.registerDefaultNetworkCallback(defaultCallback, handler)
        }.onFailure { Log.e(TAG, "registerNetworkCallback failed", it) }
        publish()
    }

    fun stop() {
        if (!started) return
        started = false
        handler.removeCallbacksAndMessages(null)
        runCatching { appContext.unregisterReceiver(receiver) }
        runCatching { connectivityManager?.unregisterNetworkCallback(wifiCallback) }
        runCatching { connectivityManager?.unregisterNetworkCallback(defaultCallback) }
    }

    /** Scan every 10 s while the Wi-Fi list is on screen (WifiPickerTracker's interval). */
    fun setScanning(active: Boolean) {
        handler.removeCallbacks(periodicScan)
        if (active) handler.post(periodicScan)
    }

    @SuppressLint("MissingPermission")
    fun scan() {
        val wm = wifiManager ?: return
        @Suppress("DEPRECATION")
        runCatching {
            if (!wm.isWifiEnabled) wm.setWifiEnabled(true)
            wm.startScan()
        }
        publish()
    }

    /** Connect to a network in range. Saved networks reconnect by id, like TvSettings KnownNetworkState. */
    @SuppressLint("MissingPermission")
    fun connect(option: WifiOption, password: String?) {
        val wm = wifiManager ?: return
        startAttempt(option.ssid)
        if (option.savedNetworkId >= 0 && password == null) {
            invokeConnect("connect", Int::class.javaPrimitiveType!!, option.savedNetworkId) {
                @Suppress("DEPRECATION")
                wm.enableNetwork(option.savedNetworkId, true) && wm.reconnect()
            }
            return
        }
        val config = WifiConfiguration().apply {
            @Suppress("DEPRECATION")
            SSID = "\"${option.ssid}\""
            when (option.security) {
                WifiSecurity.Open -> setSecurityParams(WifiConfiguration.SECURITY_TYPE_OPEN)
                WifiSecurity.Owe -> setSecurityParams(WifiConfiguration.SECURITY_TYPE_OWE)
                WifiSecurity.Psk -> {
                    setSecurityParams(WifiConfiguration.SECURITY_TYPE_PSK)
                    @Suppress("DEPRECATION")
                    preSharedKey = quotedPsk(password.orEmpty())
                }
                WifiSecurity.Sae -> {
                    setSecurityParams(WifiConfiguration.SECURITY_TYPE_SAE)
                    @Suppress("DEPRECATION")
                    preSharedKey = "\"${password.orEmpty()}\""
                }
                WifiSecurity.Wep -> {
                    setSecurityParams(WifiConfiguration.SECURITY_TYPE_WEP)
                    @Suppress("DEPRECATION")
                    wepKeys = arrayOf(quotedWep(password.orEmpty()), null, null, null)
                    @Suppress("DEPRECATION")
                    wepTxKeyIndex = 0
                }
                WifiSecurity.Enterprise -> return
            }
        }
        invokeConnect("connect", WifiConfiguration::class.java, config) {
            @Suppress("DEPRECATION")
            val id = wm.addNetwork(config)
            @Suppress("DEPRECATION")
            id >= 0 && wm.enableNetwork(id, true) && wm.reconnect()
        }
    }

    /** Clears an error row back to its plain state, e.g. when the password prompt is reopened. */
    fun clearFailure(ssid: String) {
        if (attempt?.ssid == ssid && attempt?.status?.isError == true) {
            attempt = null
            publish()
        }
    }

    private fun startAttempt(ssid: String) {
        handler.removeCallbacks(timeout)
        attempt = Attempt(ssid, WifiRowStatus.Connecting)
        handler.postDelayed(timeout, CONNECTION_TIMEOUT_MS)
        publish()
    }

    /**
     * `WifiManager.connect(WifiConfiguration|int, ActionListener)` is @SystemApi (not in the public
     * SDK this module compiles against); call it reflectively. Falls back to the deprecated
     * add/enableNetwork pair, which NETWORK_SETTINGS holders may still use.
     */
    private fun invokeConnect(name: String, argType: Class<*>, arg: Any, fallback: () -> Boolean) {
        val wm = wifiManager ?: return
        val ok = runCatching {
            val listenerClass = Class.forName("android.net.wifi.WifiManager\$ActionListener")
            val listener = Proxy.newProxyInstance(listenerClass.classLoader, arrayOf(listenerClass)) { _, method, args ->
                handler.post {
                    when (method.name) {
                        "onSuccess" -> attempt = attempt?.copy(acknowledged = true)
                        "onFailure" -> {
                            Log.w(TAG, "connect onFailure reason=${args?.firstOrNull()}")
                            attempt = attempt?.copy(status = WifiRowStatus.Failed)
                        }
                    }
                    publish()
                }
                null
            }
            WifiManager::class.java.getMethod(name, argType, listenerClass).invoke(wm, arg, listener)
            true
        }.onFailure { Log.e(TAG, "WifiManager.$name failed, using fallback", it) }.getOrDefault(false)
        if (!ok && !runCatching(fallback).getOrDefault(false)) {
            attempt = attempt?.copy(status = WifiRowStatus.Failed)
            publish()
        }
    }

    @Suppress("DEPRECATION")
    private fun onNetworkStateChanged(intent: Intent) {
        val a = attempt ?: return
        if (a.status.isConnected || a.status.isError) return
        val info = intent.getParcelableExtra(WifiManager.EXTRA_NETWORK_INFO, NetworkInfo::class.java) ?: return
        val currentSsid = runCatching { wifiManager?.connectionInfo?.ssid }.getOrNull().toDisplaySsid()
        val forTarget = currentSsid == null || currentSsid == a.ssid
        val next = when (info.detailedState) {
            NetworkInfo.DetailedState.SCANNING,
            NetworkInfo.DetailedState.CONNECTING -> WifiRowStatus.Connecting
            NetworkInfo.DetailedState.AUTHENTICATING -> WifiRowStatus.Authenticating
            NetworkInfo.DetailedState.OBTAINING_IPADDR -> WifiRowStatus.ObtainingIp
            // L3 is up; the NetworkCallback decides Connected vs. no internet from here.
            NetworkInfo.DetailedState.CONNECTED -> WifiRowStatus.CheckingInternet
            NetworkInfo.DetailedState.DISCONNECTED,
            NetworkInfo.DetailedState.FAILED,
            NetworkInfo.DetailedState.BLOCKED -> {
                if (a.acknowledged) diagnoseFailure(authError = false)
                return
            }
            else -> return
        }
        if (forTarget) attempt = a.copy(status = next)
    }

    private fun diagnoseFailure(authError: Boolean) {
        val a = attempt ?: return
        if (a.status.isConnected) return
        val diagnosed = diagnosedStatus(a.ssid)
            ?: if (authError) WifiRowStatus.WrongPassword else null
        if (diagnosed != null) {
            handler.removeCallbacks(timeout)
            attempt = a.copy(status = diagnosed)
        }
    }

    /** Same checks as TvSettings ConnectState.diagnoseConnectionFailure / WifiTrackerLib Utils. */
    @SuppressLint("MissingPermission")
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

    /** Reflection over the @SystemApi WifiConfiguration.NetworkSelectionStatus. */
    private class SelectionStatus(private val obj: Any) {
        private val cls = obj.javaClass
        val enabled get() = call<Int>("getNetworkSelectionStatus") == const("NETWORK_SELECTION_ENABLED")
        val disableReason get() = call<Int>("getNetworkSelectionDisableReason")
        val hasEverConnected get() = call<Boolean>("hasEverConnected") ?: true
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

    @SuppressLint("MissingPermission")
    private fun savedConfigs(): Map<String, WifiConfiguration> = runCatching {
        @Suppress("DEPRECATION")
        wifiManager?.configuredNetworks.orEmpty()
            .mapNotNull { cfg -> cfg.SSID.toDisplaySsid()?.let { it to cfg } }
            .toMap()
    }.getOrDefault(emptyMap())

    /** Rebuilds the list and each row's inline status. */
    @SuppressLint("MissingPermission")
    private fun publish() {
        val wm = wifiManager ?: return
        val saved = savedConfigs()
        val link = wifiLink
        val now = SystemClock.elapsedRealtime()

        // Advance the attempt from the NetworkCallback: this is what ends "Obtaining IP address…".
        attempt?.let { a ->
            if (link != null && link.ssid == a.ssid && (link.hasIpv4 || link.validated)) {
                val status = linkStatus(link, now)
                val reached = status == WifiRowStatus.Connected
                if (reached) handler.removeCallbacks(timeout)
                attempt = a.copy(status = status, announced = a.announced || reached)
                if (reached && !a.announced) {
                    _state.value = _state.value.copy(connectedEvent = _state.value.connectedEvent + 1)
                }
            }
        }

        val scanned = runCatching { wm.scanResults }.getOrDefault(emptyList())
            .filter { !it.wifiSsid?.toString().toDisplaySsid().isNullOrBlank() }
            .groupBy { it.wifiSsid.toString().toDisplaySsid()!! }
            .map { (ssid, results) ->
                val best = results.maxBy { it.level }
                WifiOption(
                    ssid = ssid,
                    band = bandOf(best.frequency),
                    signalLevel = wm.calculateSignalLevel(best.level).coerceIn(0, 4),
                    security = securityOf(results),
                    savedNetworkId = saved[ssid]?.let { @Suppress("DEPRECATION") it.networkId } ?: -1,
                )
            }
            .toMutableList()

        // The connected network may be missing from a stale scan cache.
        link?.ssid?.let { ssid ->
            if (scanned.none { it.ssid == ssid }) {
                scanned += WifiOption(ssid, "", 4, WifiSecurity.Psk, saved[ssid]?.let { @Suppress("DEPRECATION") it.networkId } ?: -1)
            }
        }

        val rows = scanned.map { option ->
            val status = when {
                link != null && link.ssid == option.ssid && (link.hasIpv4 || link.validated) -> linkStatus(link, now)
                attempt?.ssid == option.ssid -> attempt!!.status
                option.security == WifiSecurity.Enterprise -> WifiRowStatus.Unsupported
                option.savedNetworkId >= 0 -> WifiRowStatus.Saved
                else -> WifiRowStatus.None
            }
            option.copy(status = status)
        }.sortedWith(
            // WifiEntry.WIFI_PICKER_COMPARATOR order: connected/connecting first, then saved, then signal.
            compareByDescending<WifiOption> { it.status.isConnected }
                .thenByDescending { it.status.isInProgress || it.status.isError }
                .thenByDescending { it.savedNetworkId >= 0 }
                .thenByDescending { it.signalLevel }
                .thenBy { it.ssid.lowercase() },
        )

        _state.value = _state.value.copy(
            networks = rows,
            connectedSsid = link?.takeIf { it.hasIpv4 || it.validated }?.ssid,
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

    private fun bandOf(frequency: Int): String = when {
        frequency >= 5925 -> "6 GHz"
        frequency >= 4900 -> "5 GHz"
        else -> "2.4 GHz"
    }

    companion object {
        private const val TAG = "SetupWifi"
        private const val SCAN_INTERVAL_MS = 10_000L
        private const val CONNECTION_TIMEOUT_MS = 60_000L
        private const val VALIDATION_GRACE_MS = 15_000L

        /** A 64-hex-digit PSK is the raw key and must not be quoted (WifiConfiguration.preSharedKey). */
        private fun quotedPsk(password: String) =
            if (password.length == 64 && password.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }) password
            else "\"$password\""

        /** WEP keys of 10/26/58 hex digits are raw; anything else is an ASCII key. */
        private fun quotedWep(password: String) =
            if (password.length in setOf(10, 26, 58) && password.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }) password
            else "\"$password\""

        private fun String?.toDisplaySsid(): String? =
            this?.removeSurrounding("\"")?.takeIf { it.isNotBlank() && it != WifiManager.UNKNOWN_SSID }
    }
}

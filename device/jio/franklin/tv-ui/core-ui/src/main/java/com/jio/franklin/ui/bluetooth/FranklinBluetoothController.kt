package com.jio.franklin.ui.bluetooth

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.DeadObjectException
import android.os.Handler
import android.os.HandlerThread
import android.os.ParcelUuid
import android.os.RemoteException
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.Locale

enum class AccessoryCategory {
    Remote,
    Headphones,
    Speaker,
    Gamepad,
    Keyboard,
    Generic,
}

enum class PairingPhase {
    Idle,
    EnablingBluetooth,
    Scanning,
    Pairing,
    Connecting,
    Connected,
    Error,
}

@Immutable
data class BluetoothAccessory(
    val address: String,
    val name: String,
    val category: AccessoryCategory,
    val isJioRemote: Boolean,
    val isBonded: Boolean,
    val isConnected: Boolean,
    val isBonding: Boolean,
    val rssi: Int? = null,
    val batteryPercent: Int? = null,
    val isBle: Boolean = false,
    val isAudioDevice: Boolean = false,
    val isActiveAudio: Boolean = false,
    val isConnecting: Boolean = false,
    val isDisconnecting: Boolean = false,
    val connectError: String? = null,
    val droppedMessage: String? = null,
    val audioCodecLabel: String? = null,
    val hdAudioSupported: Boolean = false,
    val hdAudioEnabled: Boolean = false,
    val isLeAudio: Boolean = false,
)

@Immutable
data class PairingConfirmationPrompt(
    val deviceAddress: String,
    val deviceName: String,
    val passkey: String?,
    val variant: Int,
)

@Immutable
data class BluetoothUiState(
    val isBluetoothAvailable: Boolean = true,
    val isBluetoothEnabled: Boolean = false,
    val isDiscoverable: Boolean = false,
    val adapterName: String = "Franklin TV",
    val phase: PairingPhase = PairingPhase.Idle,
    val activeDeviceName: String? = null,
    val activeDeviceAddress: String? = null,
    val statusDetail: String? = null,
    val pairedDevices: List<BluetoothAccessory> = emptyList(),
    val nearbyDevices: List<BluetoothAccessory> = emptyList(),
    val confirmationPrompt: PairingConfirmationPrompt? = null,
    /** The accessory the user picked that failed to pair, for a "Couldn't pair" retry. */
    val failedDeviceAddress: String? = null,
    val failedDeviceName: String? = null,
    /** The adapter is turning on or off (STATE_TURNING_ON / STATE_TURNING_OFF). */
    val isAdapterChanging: Boolean = false,
)

/**
 * Unified Android 17 Bluetooth + BLE HOGP (0x1812) + A2DP / LE Audio controller for Franklin TV.
 *
 * Follows AOSP `SettingsLib` (`CachedBluetoothDevice`, `LocalBluetoothProfileManager`,
 * `BluetoothEventManager`, `AlwaysDiscoverable`) & `TvSettings` (`BluetoothDevicePairer`,
 * `A2dpDeviceCriteria`, `InputDeviceCriteria`) with RTL8822CS combo-radio hardening:
 * - Dedicated `HandlerThread("FranklinBtWorker")` for all binder IPC (zero main-thread jank).
 * - Syncs `Settings.Global.DEVICE_NAME` -> `adapter.setName()` and enables
 *   `SCAN_MODE_CONNECTABLE_DISCOVERABLE` while Bluetooth settings / pairing is open (restoring
 *   `SCAN_MODE_CONNECTABLE` on exit), plus handles inbound `ACTION_PAIRING_REQUEST`.
 * - Registers `ACTION_CLASS_CHANGED`, `ACTION_LOCAL_NAME_CHANGED`, `ACTION_SCAN_MODE_CHANGED`,
 *   and `ACTION_CODEC_CONFIG_CHANGED`.
 * - Preserves already-found devices across `Scan again` (prunes stale >35 s after scan ends)
 *   and pins rows in first-seen order so D-pad focus never jumps.
 * - Never sets `CONNECTION_POLICY_FORBIDDEN` on Disconnect (preserves auto-reconnect), gates
 *   profile connect calls by device type/CoD to prevent ACL collisions, backs off BLE scan mode
 *   after 10 s, and pauses background Classic inquiry while A2DP audio is actively streaming.
 */
@SuppressLint("MissingPermission")
class FranklinBluetoothController(
    context: Context,
    private val autoPairJioRemote: Boolean = false,
    private val hogpOnlyScan: Boolean = false,
    private val autoCompleteIfAlreadyConnected: Boolean = autoPairJioRemote,
) {
    private val appContext = context.applicationContext
    private val workerThread = HandlerThread("FranklinBtWorker").apply { start() }
    private val handler = Handler(workerThread.looper)
    private val adapter: BluetoothAdapter? =
        appContext.getSystemService(BluetoothManager::class.java)?.adapter

    private val _state = MutableStateFlow(
        BluetoothUiState(
            isBluetoothAvailable = adapter != null,
            isBluetoothEnabled = adapter?.isEnabled == true,
            isDiscoverable = runCatching {
                adapter?.scanMode == BluetoothAdapter.SCAN_MODE_CONNECTABLE_DISCOVERABLE
            }.getOrDefault(false),
            adapterName = runCatching { adapter?.name }.getOrNull()?.takeIf { it.isNotBlank() } ?: "Franklin TV",
        )
    )
    val state: StateFlow<BluetoothUiState> = _state.asStateFlow()

    // Discovery tracking: insertion order is pinned in [nearbyOrder] so D-pad rows never jump.
    private val discoveredMap = LinkedHashMap<String, BluetoothDevice>()
    private val discoveredNames = HashMap<String, String>()
    private val discoveredRssi = HashMap<String, Int>()
    private val discoveredLastSeen = HashMap<String, Long>()
    private val discoveredBle = HashSet<String>()
    private val discoveredClassic = HashSet<String>()
    private val discoveredClass = HashMap<String, BluetoothClass>()
    private val discoveredUsableLe = HashSet<String>()
    private val nearbyOrder = LinkedHashMap<String, Int>()
    private val batteryLevels = HashMap<String, Int>()

    // Per-device connection lifecycle tracking (CachedBluetoothDevice.isBusy() parity).
    private val connectingAddresses = HashSet<String>()
    private val disconnectingAddresses = HashSet<String>()
    private val userInitiatedDisconnects = HashSet<String>()
    private val connectTimeouts = HashMap<String, Runnable>()
    private val connectErrors = HashMap<String, String>()
    private val connectErrorClears = HashMap<String, Runnable>()
    private val droppedMessages = HashMap<String, String>()
    private val droppedMessageClears = HashMap<String, Runnable>()
    private val lastActiveAudioAddresses = HashSet<String>()
    private var lastHdToggleElapsedMs = 0L

    @Volatile private var hidProxy: BluetoothProfile? = null
    @Volatile private var a2dpProxy: BluetoothProfile? = null
    @Volatile private var headsetProxy: BluetoothProfile? = null
    @Volatile private var leAudioProxy: BluetoothProfile? = null
    private var leScanner: BluetoothLeScanner? = null

    private var targetDevice: BluetoothDevice? = null
    private var targetName: String? = null
    private var pendingSdpAddress: String? = null
    private var isLeScanning = false
    private var receiversRegistered = false
    private var waitingUnbondBeforePair = false
    private var retriedStaleBond = false
    private var autoPairTriggered = false
    @Volatile private var discoverableRequested = false
    private var lastDiscoverableReassertMs = 0L
    private var scanInitRetries = 0
    private var classicScanCycles = 0
    private var scanRefreshScheduled = false
    @Volatile private var destroyed = false

    private val scanRefreshRunnable = Runnable {
        scanRefreshScheduled = false
        if (!destroyed) refreshDeviceLists()
    }

    private val sdpFallbackRunnable = Runnable {
        val addr = pendingSdpAddress ?: return@Runnable
        pendingSdpAddress = null
        val dev = targetDevice?.takeIf { it.address == addr } ?: return@Runnable
        if (!destroyed && dev.bondState == BluetoothDevice.BOND_BONDED) {
            connectProfiles(dev)
        }
    }

    private val restartScan = Runnable {
        if (!destroyed && _state.value.phase != PairingPhase.Connected && targetDevice == null) {
            startScanInternal(clearExisting = false)
        }
    }

    /** Steps BLE scan down from LOW_LATENCY to BALANCED after 10 s to protect 2.4 GHz combo audio/Wi-Fi. */
    private val stepDownLeScanRunnable = Runnable {
        if (destroyed || !isLeScanning || _state.value.phase != PairingPhase.Scanning) return@Runnable
        val bt = adapter ?: return@Runnable
        if (!bt.isEnabled) return@Runnable
        val scanner = leScanner ?: return@Runnable
        runCatching {
            scanner.stopScan(leScanCallback)
            val filters = if (hogpOnlyScan) {
                listOf(ScanFilter.Builder().setServiceUuid(HOGP_SERVICE_UUID).build())
            } else {
                emptyList()
            }
            val balanced = ScanSettings.Builder()
                .setScanMode(ScanSettings.SCAN_MODE_BALANCED)
                .setCallbackType(ScanSettings.CALLBACK_TYPE_ALL_MATCHES)
                .build()
            scanner.startScan(filters, balanced, leScanCallback)
        }
    }

    private val scanWindowRunnable = Runnable {
        if (!destroyed && _state.value.phase == PairingPhase.Scanning && targetDevice == null) {
            stopScanningInternal(pruneStale = true)
        }
    }

    private val restartClassicDiscovery = Runnable {
        if (destroyed || hogpOnlyScan || _state.value.phase != PairingPhase.Scanning || targetDevice != null) {
            return@Runnable
        }
        val bt = adapter ?: return@Runnable
        // RTL8822CS combo-radio protection: skip background Classic inquiry while A2DP is actively streaming.
        if (isAnyA2dpStreaming()) return@Runnable
        if (bt.isEnabled && !bt.isDiscovering && classicScanCycles < MAX_CLASSIC_SCAN_CYCLES) {
            classicScanCycles++
            runCatching { bt.startDiscovery() }
        }
    }

    private fun markConnected(device: BluetoothDevice, name: String) {
        handler.removeCallbacks(bondTimeoutRunnable)
        handler.removeCallbacks(sdpFallbackRunnable)
        handler.removeCallbacks(restartScan)
        handler.removeCallbacks(restartClassicDiscovery)
        pendingSdpAddress = null
        clearConnectAttempt(device.address)
        clearConnectError(device.address)
        clearDroppedMessage(device.address)
        stopScanInternal()
        _state.update {
            it.copy(
                phase = PairingPhase.Connected,
                activeDeviceName = name,
                activeDeviceAddress = device.address,
                confirmationPrompt = null,
                statusDetail = null,
            )
        }
        refreshDeviceLists()
    }

    private val bondTimeoutRunnable = Runnable {
        val timedOut = targetDevice ?: return@Runnable
        if (destroyed) return@Runnable
        Log.w(TAG, "Pairing/connection timed out for ${timedOut.address}")
        handler.removeCallbacks(sdpFallbackRunnable)
        pendingSdpAddress = null
        clearConnectAttempt(timedOut.address)
        if (timedOut.bondState == BluetoothDevice.BOND_BONDING) {
            cancelBondProcessPrivileged(timedOut)
        }
        val timedOutName = targetName ?: resolvedName(timedOut).ifBlank { timedOut.address }
        val wasConnecting = timedOut.bondState == BluetoothDevice.BOND_BONDED
        targetDevice = null
        targetName = null
        waitingUnbondBeforePair = false
        autoPairTriggered = false
        _state.update {
            it.copy(
                phase = PairingPhase.Error,
                activeDeviceName = null,
                activeDeviceAddress = null,
                confirmationPrompt = null,
                failedDeviceAddress = timedOut.address,
                failedDeviceName = timedOutName,
                statusDetail = if (wasConnecting) {
                    "It paired but didn't connect. Turn it off and on, then try again."
                } else {
                    "It didn't respond. Put it in pairing mode, keep it close to the TV and try again."
                },
            )
        }
        refreshDeviceLists()
        if (autoPairJioRemote) {
            handler.postDelayed(restartScan, 2500L)
        }
    }

    private val profileListener = object : BluetoothProfile.ServiceListener {
        override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
            handler.post {
                if (destroyed) return@post
                when (profile) {
                    PROFILE_HID_HOST -> {
                        hidProxy = proxy
                        Log.i(TAG, "HID_HOST proxy connected")
                        if (autoCompleteIfAlreadyConnected && targetDevice == null) {
                            val existingJio = runCatching { proxy.connectedDevices }.getOrDefault(emptyList())
                                .firstOrNull { isJioRemote(safeName(it), it.address) }
                            if (existingJio != null) {
                                markConnected(existingJio, safeName(existingJio).ifBlank { JIO_REMOTE_NAME })
                            }
                        }
                    }
                    BluetoothProfile.A2DP -> {
                        a2dpProxy = proxy
                        Log.i(TAG, "A2DP proxy connected")
                    }
                    BluetoothProfile.HEADSET -> {
                        headsetProxy = proxy
                        Log.i(TAG, "HEADSET proxy connected")
                    }
                    PROFILE_LE_AUDIO -> {
                        leAudioProxy = proxy
                        Log.i(TAG, "LE_AUDIO proxy connected")
                    }
                }
                val target = targetDevice
                if (target != null && !waitingUnbondBeforePair && pendingSdpAddress == null &&
                    target.bondState == BluetoothDevice.BOND_BONDED && !isConnected(target)
                ) {
                    connectProfiles(target)
                }
                refreshDeviceLists()
            }
        }

        override fun onServiceDisconnected(profile: Int) {
            handler.post {
                when (profile) {
                    PROFILE_HID_HOST -> hidProxy = null
                    BluetoothProfile.A2DP -> a2dpProxy = null
                    BluetoothProfile.HEADSET -> headsetProxy = null
                    PROFILE_LE_AUDIO -> leAudioProxy = null
                }
                if (!destroyed) refreshDeviceLists()
            }
        }
    }

    private val leScanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult?) {
            if (destroyed || result == null) return
            handler.post {
                if (destroyed) return@post
                val device = result.device ?: return@post
                val addr = device.address ?: return@post
                if (device.bondState == BluetoothDevice.BOND_BONDING) return@post

                val recordName = result.scanRecord?.deviceName?.trim().orEmpty()
                val rawName = safeName(device).ifBlank { recordName }
                val isJio = isJioRemote(rawName, addr)

                if (!result.isConnectable && !isJio) return@post
                if (!hogpOnlyScan && rawName.isBlank() && !isJio) return@post

                val isNew = !discoveredMap.containsKey(addr)
                discoveredMap[addr] = device
                discoveredRssi[addr] = result.rssi
                discoveredLastSeen[addr] = SystemClock.elapsedRealtime()
                discoveredBle.add(addr)
                val advertised = result.scanRecord?.serviceUuids.orEmpty()
                    .map { it.uuid.toString().lowercase(Locale.US) }
                if (advertised.any { u -> USABLE_LE_SERVICE_PREFIXES.any { u.startsWith(it) } }) {
                    discoveredUsableLe.add(addr)
                }
                val nameImproved = updateCachedName(addr, rawName)

                if (isNew || nameImproved) {
                    scheduleScanRefresh()
                }

                if (autoPairJioRemote && isJio && !autoPairTriggered && targetDevice == null) {
                    autoPairTriggered = true
                    pairDeviceInternal(addr, fromActiveAdv = true)
                }
            }
        }

        override fun onScanFailed(errorCode: Int) {
            handler.post {
                Log.e(TAG, "BLE scan failed: $errorCode")
                isLeScanning = false
                if (errorCode == SCAN_FAILED_ALREADY_STARTED) {
                    isLeScanning = true
                    return@post
                }
                if (scanInitRetries < MAX_SCAN_INIT_RETRIES && !destroyed) {
                    scanInitRetries++
                    handler.postDelayed(restartScan, 1000L)
                } else {
                    _state.update {
                        it.copy(
                            phase = PairingPhase.Error,
                            statusDetail = "Bluetooth scan error ($errorCode)",
                        )
                    }
                }
            }
        }
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent?) {
            if (destroyed || intent?.action == null) return
            // Broadcasts are delivered directly on [handler] (FranklinBtWorker) via registerReceiver(..., handler).
            handleBroadcast(intent, isOrderedBroadcast) { abortBroadcast() }
        }
    }

    private fun handleBroadcast(
        intent: Intent,
        isOrdered: Boolean,
        abortOrderedBroadcast: () -> Unit,
    ) {
        when (intent.action) {
            BluetoothAdapter.ACTION_STATE_CHANGED -> {
                val btState = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR)
                if (btState == BluetoothAdapter.STATE_TURNING_ON || btState == BluetoothAdapter.STATE_TURNING_OFF) {
                    _state.update { it.copy(isAdapterChanging = true) }
                    if (btState == BluetoothAdapter.STATE_TURNING_OFF) stopScanInternal()
                    return
                }
                val enabled = btState == BluetoothAdapter.STATE_ON
                val syncedName = if (enabled) syncAdapterNameFromDeviceName() else _state.value.adapterName
                _state.update {
                    it.copy(
                        isBluetoothEnabled = enabled,
                        isAdapterChanging = false,
                        isDiscoverable = enabled && runCatching {
                            adapter?.scanMode == BluetoothAdapter.SCAN_MODE_CONNECTABLE_DISCOVERABLE
                        }.getOrDefault(false),
                        adapterName = syncedName,
                    )
                }
                if (!enabled && !autoPairJioRemote) {
                    handler.removeCallbacks(bondTimeoutRunnable)
                    handler.removeCallbacks(sdpFallbackRunnable)
                    handler.removeCallbacks(scanWindowRunnable)
                    targetDevice = null
                    targetName = null
                    pendingSdpAddress = null
                    waitingUnbondBeforePair = false
                    clearAllConnectAttempts()
                    _state.update {
                        it.copy(
                            phase = PairingPhase.Idle,
                            activeDeviceName = null,
                            activeDeviceAddress = null,
                            confirmationPrompt = null,
                            statusDetail = null,
                            failedDeviceAddress = null,
                            failedDeviceName = null,
                        )
                    }
                }
                if (enabled) {
                    scanInitRetries = 0
                    bindProxies()
                    if (discoverableRequested) {
                        applyScanMode(discoverable = true)
                    }
                    refreshDeviceLists()
                    if (autoPairJioRemote) {
                        handler.postDelayed(restartScan, 400L)
                    }
                } else {
                    stopScanInternal()
                    clearAllConnectAttempts()
                    refreshDeviceLists()
                }
            }

            BluetoothAdapter.ACTION_LOCAL_NAME_CHANGED -> {
                val newName = intent.getStringExtra(BluetoothAdapter.EXTRA_LOCAL_NAME)?.trim()
                    ?: runCatching { adapter?.name }.getOrNull()?.trim()
                if (!newName.isNullOrBlank()) {
                    _state.update { it.copy(adapterName = newName) }
                }
            }

            BluetoothAdapter.ACTION_SCAN_MODE_CHANGED -> {
                val mode = intent.getIntExtra(BluetoothAdapter.EXTRA_SCAN_MODE, BluetoothAdapter.SCAN_MODE_NONE)
                val disc = mode == BluetoothAdapter.SCAN_MODE_CONNECTABLE_DISCOVERABLE
                _state.update { it.copy(isDiscoverable = disc) }
                // AOSP AlwaysDiscoverable pattern: Android times out discoverable mode after ~120 s;
                // re-assert it automatically while the user is still on Bluetooth Settings / Pairing.
                if (!disc && discoverableRequested && !destroyed && adapter?.isEnabled == true) {
                    val now = SystemClock.elapsedRealtime()
                    if (now - lastDiscoverableReassertMs >= DISCOVERABLE_REASSERT_COOLDOWN_MS) {
                        lastDiscoverableReassertMs = now
                        applyScanMode(discoverable = true)
                    }
                }
            }

            BluetoothDevice.ACTION_FOUND -> {
                val device = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                    ?: return
                val addr = device.address ?: return
                val extraName = intent.getStringExtra(BluetoothDevice.EXTRA_NAME)?.trim().orEmpty()
                val name = safeName(device).ifBlank { extraName }
                val isJio = isJioRemote(name, addr)
                if (name.isBlank() && !isJio) return

                val isNew = !discoveredMap.containsKey(addr)
                val newlyClassic = discoveredClassic.add(addr)
                discoveredMap[addr] = device
                discoveredLastSeen[addr] = SystemClock.elapsedRealtime()
                intent.getParcelableExtra(BluetoothDevice.EXTRA_CLASS, BluetoothClass::class.java)
                    ?.let { discoveredClass[addr] = it }
                val rssi = intent.getShortExtra(BluetoothDevice.EXTRA_RSSI, Short.MIN_VALUE).toInt()
                if (rssi != Short.MIN_VALUE.toInt()) {
                    discoveredRssi[addr] = rssi
                }
                val nameImproved = updateCachedName(addr, name)
                if (isNew || nameImproved || newlyClassic) {
                    scheduleScanRefresh()
                }
            }

            BluetoothDevice.ACTION_CLASS_CHANGED -> {
                val device = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                    ?: return
                val addr = device.address ?: return
                intent.getParcelableExtra(BluetoothDevice.EXTRA_CLASS, BluetoothClass::class.java)
                    ?.let { discoveredClass[addr] = it }
                if (discoveredMap.containsKey(addr)) {
                    scheduleScanRefresh()
                }
            }

            BluetoothDevice.ACTION_NAME_CHANGED -> {
                val device = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                    ?: return
                val addr = device.address ?: return
                val extraName = intent.getStringExtra(BluetoothDevice.EXTRA_NAME)?.trim().orEmpty()
                val name = safeName(device).ifBlank { extraName }
                if (updateCachedName(addr, name)) {
                    if (device.bondState == BluetoothDevice.BOND_BONDED) {
                        refreshDeviceLists()
                    } else {
                        scheduleScanRefresh()
                    }
                }
            }

            ACTION_ALIAS_CHANGED -> refreshDeviceLists()

            BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> {
                if (_state.value.phase == PairingPhase.Scanning && !hogpOnlyScan && targetDevice == null) {
                    handler.removeCallbacks(restartClassicDiscovery)
                    handler.postDelayed(restartClassicDiscovery, 600L)
                }
            }

            BluetoothDevice.ACTION_UUID -> {
                val device = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                    ?: return
                if (pendingSdpAddress == device.address && device.bondState == BluetoothDevice.BOND_BONDED) {
                    pendingSdpAddress = null
                    handler.removeCallbacks(sdpFallbackRunnable)
                    connectProfiles(device)
                }
            }

            BluetoothDevice.ACTION_PAIRING_REQUEST -> {
                val device = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                    ?: return
                val variant = intent.getIntExtra(BluetoothDevice.EXTRA_PAIRING_VARIANT, BluetoothDevice.ERROR)
                val passkeyInt = intent.getIntExtra(BluetoothDevice.EXTRA_PAIRING_KEY, BluetoothDevice.ERROR)
                val passkey = if (passkeyInt != BluetoothDevice.ERROR) {
                    String.format(Locale.US, "%06d", passkeyInt)
                } else {
                    null
                }
                val isTarget = targetDevice?.address == device.address
                val isInbound = targetDevice == null && discoverableRequested
                val isJio = isJioRemote(resolvedName(device), device.address)

                if (isTarget && isJio && autoPairJioRemote) {
                    runCatching { device.setPairingConfirmation(true) }
                    if (isOrdered) abortOrderedBroadcast()
                } else if (isTarget) {
                    if (isOrdered) abortOrderedBroadcast()
                    if (variant == VARIANT_CONSENT || variant == VARIANT_PASSKEY_CONFIRMATION) {
                        val confirmed = runCatching { device.setPairingConfirmation(true) }
                            .getOrDefault(false)
                        if (confirmed) return
                        Log.w(TAG, "Auto-confirm failed for ${device.address}, asking the user")
                    }
                    when (variant) {
                        VARIANT_DISPLAY_PASSKEY -> runCatching { device.setPairingConfirmation(true) }
                        VARIANT_DISPLAY_PIN -> passkeyInt.takeIf { it != BluetoothDevice.ERROR }?.let {
                            runCatching { device.setPin(String.format(Locale.US, "%04d", it).toByteArray()) }
                        }
                    }
                    handler.removeCallbacks(bondTimeoutRunnable)
                    val shownKey = when (variant) {
                        VARIANT_DISPLAY_PIN -> passkeyInt.takeIf { it != BluetoothDevice.ERROR }
                            ?.let { String.format(Locale.US, "%04d", it) }
                        else -> passkey
                    }
                    _state.update {
                        it.copy(
                            confirmationPrompt = PairingConfirmationPrompt(
                                deviceAddress = device.address,
                                deviceName = resolvedName(device).ifBlank { device.address },
                                passkey = shownKey,
                                variant = variant,
                            )
                        )
                    }
                } else if (isInbound) {
                    // Another device (phone/laptop/accessory) initiated pairing while the TV is discoverable.
                    if (isOrdered) abortOrderedBroadcast()
                    targetDevice = device
                    targetName = resolvedName(device).ifBlank { device.address }
                    val shownKey = when (variant) {
                        VARIANT_DISPLAY_PIN -> passkeyInt.takeIf { it != BluetoothDevice.ERROR }
                            ?.let { String.format(Locale.US, "%04d", it) }
                        else -> passkey
                    }
                    _state.update {
                        it.copy(
                            phase = PairingPhase.Pairing,
                            activeDeviceName = targetName,
                            activeDeviceAddress = device.address,
                            confirmationPrompt = PairingConfirmationPrompt(
                                deviceAddress = device.address,
                                deviceName = targetName ?: device.address,
                                passkey = shownKey,
                                variant = variant,
                            ),
                        )
                    }
                }
            }

            BluetoothDevice.ACTION_BOND_STATE_CHANGED -> {
                val device = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                    ?: return
                val bondState = intent.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, BluetoothDevice.BOND_NONE)
                val prevState = intent.getIntExtra(BluetoothDevice.EXTRA_PREVIOUS_BOND_STATE, BluetoothDevice.BOND_NONE)

                // Purge cached state whenever ANY device is unbonded (locally or externally).
                if (bondState == BluetoothDevice.BOND_NONE && prevState == BluetoothDevice.BOND_BONDED) {
                    purgeDeviceCache(device.address)
                }

                if (targetDevice?.address != device.address) {
                    refreshDeviceLists()
                    return
                }

                if (bondState == BluetoothDevice.BOND_NONE && waitingUnbondBeforePair) {
                    waitingUnbondBeforePair = false
                    refreshDeviceLists()
                    handler.postDelayed({ startBond(device) }, 350L)
                    return
                }

                when (bondState) {
                    BluetoothDevice.BOND_BONDING -> {
                        _state.update {
                            it.copy(
                                phase = PairingPhase.Pairing,
                                activeDeviceName = targetName,
                                activeDeviceAddress = device.address,
                            )
                        }
                        refreshDeviceLists()
                    }
                    BluetoothDevice.BOND_BONDED -> {
                        if (isConnected(device)) {
                            activateIfAudio(device)
                            markConnected(device, targetName ?: resolvedName(device))
                        } else {
                            _state.update {
                                it.copy(
                                    phase = PairingPhase.Connecting,
                                    confirmationPrompt = null,
                                )
                            }
                            refreshDeviceLists()
                            initiatePostBondConnect(device)
                        }
                    }
                    BluetoothDevice.BOND_NONE -> {
                        if (prevState == BluetoothDevice.BOND_BONDING) {
                            handler.removeCallbacks(bondTimeoutRunnable)
                            handler.removeCallbacks(sdpFallbackRunnable)
                            pendingSdpAddress = null
                            if (!retriedStaleBond && isJioRemote(resolvedName(device), device.address)) {
                                retriedStaleBond = true
                                handler.postDelayed({ startBond(device) }, STALE_BOND_RETRY_DELAY_MS)
                            } else {
                                val failedName = targetName ?: resolvedName(device).ifBlank { device.address }
                                val reason = intent.getIntExtra(EXTRA_UNBOND_REASON, BluetoothDevice.ERROR)
                                targetDevice = null
                                targetName = null
                                autoPairTriggered = false
                                _state.update {
                                    it.copy(
                                        phase = PairingPhase.Error,
                                        activeDeviceName = null,
                                        activeDeviceAddress = null,
                                        confirmationPrompt = null,
                                        failedDeviceAddress = device.address,
                                        failedDeviceName = failedName,
                                        statusDetail = unbondReasonText(reason, failedName),
                                    )
                                }
                                refreshDeviceLists()
                                if (autoPairJioRemote) {
                                    handler.postDelayed(restartScan, 2500L)
                                }
                            }
                        } else {
                            refreshDeviceLists()
                        }
                    }
                }
            }

            ACTION_HID_CONNECTION_STATE_CHANGED,
            ACTION_A2DP_CONNECTION_STATE_CHANGED,
            ACTION_HEADSET_CONNECTION_STATE_CHANGED,
            ACTION_LE_AUDIO_CONNECTION_STATE_CHANGED -> {
                val device = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                    ?: return
                val connState = intent.getIntExtra(BluetoothProfile.EXTRA_STATE, BluetoothProfile.STATE_DISCONNECTED)
                val prevState = intent.getIntExtra(BluetoothProfile.EXTRA_PREVIOUS_STATE, BluetoothProfile.STATE_DISCONNECTED)
                val isAudioAction = intent.action == ACTION_A2DP_CONNECTION_STATE_CHANGED ||
                    intent.action == ACTION_LE_AUDIO_CONNECTION_STATE_CHANGED

                when (connState) {
                    BluetoothProfile.STATE_DISCONNECTING -> {
                        disconnectingAddresses.add(device.address)
                    }
                    BluetoothProfile.STATE_CONNECTED -> {
                        disconnectingAddresses.remove(device.address)
                        userInitiatedDisconnects.remove(device.address)
                        clearConnectAttempt(device.address)
                        clearConnectError(device.address)
                        clearDroppedMessage(device.address)
                    }
                    BluetoothProfile.STATE_DISCONNECTED -> {
                        disconnectingAddresses.remove(device.address)
                        val wasUserDisconnect = userInitiatedDisconnects.remove(device.address)
                        if (connectingAddresses.contains(device.address) && prevState == BluetoothProfile.STATE_CONNECTING) {
                            clearConnectAttempt(device.address)
                            recordConnectError(device.address, "Couldn't connect. Is it on and nearby?")
                        } else if (isAudioAction && !wasUserDisconnect && prevState == BluetoothProfile.STATE_CONNECTED &&
                            lastActiveAudioAddresses.contains(device.address)
                        ) {
                            recordDroppedMessage(device.address, "Disconnected · Sound is back on TV speakers")
                        }
                    }
                }

                val matchesTarget = targetDevice?.address == device.address
                val isJio = isJioRemote(resolvedName(device), device.address)

                if (connState == BluetoothProfile.STATE_CONNECTED) {
                    if (isAudioAction) {
                        activateIfAudio(device)
                    }
                    if (matchesTarget || (autoPairJioRemote && isJio)) {
                        val connectedName = targetName
                            ?: resolvedName(device).ifBlank { if (isJio) JIO_REMOTE_NAME else device.address }
                        markConnected(device, connectedName)
                        return
                    }
                }
                refreshDeviceLists()
            }

            ACTION_A2DP_ACTIVE_DEVICE_CHANGED,
            ACTION_LE_AUDIO_ACTIVE_DEVICE_CHANGED,
            ACTION_A2DP_CODEC_CONFIG_CHANGED,
            BluetoothDevice.ACTION_ACL_CONNECTED,
            BluetoothDevice.ACTION_ACL_DISCONNECTED -> {
                refreshDeviceLists()
            }

            ACTION_BATTERY_LEVEL_CHANGED -> {
                val device = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                    ?: return
                val level = intent.getIntExtra(EXTRA_BATTERY_LEVEL, -1)
                if (level in 0..100) {
                    batteryLevels[device.address] = level
                    refreshDeviceLists()
                }
            }
        }
    }

    fun start(autoScan: Boolean = true) {
        handler.post {
            if (destroyed) return@post
            registerReceivers()
            if (adapter == null) {
                _state.update {
                    it.copy(
                        isBluetoothAvailable = false,
                        phase = PairingPhase.Error,
                        statusDetail = "Bluetooth hardware unavailable.",
                    )
                }
                return@post
            }
            if (!adapter.isEnabled) {
                _state.update {
                    it.copy(
                        isBluetoothEnabled = false,
                        isDiscoverable = false,
                        phase = if (autoPairJioRemote) PairingPhase.EnablingBluetooth else PairingPhase.Idle,
                    )
                }
                if (autoPairJioRemote) {
                    enableBluetoothPrivileged(true)
                }
                return@post
            }
            val syncedName = syncAdapterNameFromDeviceName()
            val bt = adapter
            _state.update {
                it.copy(
                    isBluetoothEnabled = true,
                    adapterName = syncedName,
                    isDiscoverable = runCatching {
                        bt.scanMode == BluetoothAdapter.SCAN_MODE_CONNECTABLE_DISCOVERABLE
                    }.getOrDefault(false),
                )
            }
            bindProxies()
            refreshDeviceLists()
            if (autoScan) {
                startScanInternal(clearExisting = true)
            }
        }
    }

    /**
     * AOSP `AlwaysDiscoverable` pattern: makes this TV broadcast its real device name
     * (`SCAN_MODE_CONNECTABLE_DISCOVERABLE`) while the user is on Bluetooth Settings / Pairing,
     * and restores `SCAN_MODE_CONNECTABLE` as soon as they leave.
     */
    fun setDiscoverable(discoverable: Boolean) {
        handler.post {
            if (destroyed) return@post
            discoverableRequested = discoverable
            if (adapter?.isEnabled == true) {
                if (discoverable) {
                    val synced = syncAdapterNameFromDeviceName()
                    _state.update { it.copy(adapterName = synced) }
                }
                applyScanMode(discoverable)
            }
        }
    }

    fun setBluetoothEnabled(enabled: Boolean) {
        handler.post {
            if (destroyed || adapter == null) return@post
            if (!enabled) {
                discoverableRequested = false
                applyScanMode(false)
                stopScanInternal()
            }
            enableBluetoothPrivileged(enabled)
        }
    }

    fun startScan() {
        handler.post {
            // Keep existing discovered devices pinned in place on manual Scan again (zero blank flash).
            startScanInternal(clearExisting = false)
        }
    }

    private fun startScanInternal(clearExisting: Boolean) {
        if (destroyed || adapter == null || !adapter.isEnabled) return
        stopScanInternal()
        handler.removeCallbacks(scanRefreshRunnable)
        handler.removeCallbacks(restartClassicDiscovery)
        handler.removeCallbacks(stepDownLeScanRunnable)
        scanRefreshScheduled = false
        classicScanCycles = 0

        if (clearExisting) {
            discoveredMap.clear()
            discoveredNames.clear()
            discoveredRssi.clear()
            discoveredLastSeen.clear()
            discoveredBle.clear()
            discoveredClassic.clear()
            discoveredClass.clear()
            discoveredUsableLe.clear()
            nearbyOrder.clear()
        }
        targetDevice = null
        targetName = null
        pendingSdpAddress = null
        autoPairTriggered = false

        leScanner = adapter.bluetoothLeScanner
        if (leScanner == null) {
            if (scanInitRetries < MAX_SCAN_INIT_RETRIES) {
                scanInitRetries++
                _state.update { it.copy(phase = PairingPhase.EnablingBluetooth) }
                handler.postDelayed(restartScan, 500L * scanInitRetries)
            } else {
                _state.update {
                    it.copy(
                        phase = PairingPhase.Error,
                        statusDetail = "Bluetooth scanner unavailable.",
                    )
                }
            }
            return
        }

        val bt = adapter
        val filters = if (hogpOnlyScan) {
            listOf(ScanFilter.Builder().setServiceUuid(HOGP_SERVICE_UUID).build())
        } else {
            emptyList()
        }
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .setCallbackType(ScanSettings.CALLBACK_TYPE_ALL_MATCHES)
            .build()

        runCatching {
            leScanner?.startScan(filters, settings, leScanCallback)
            isLeScanning = true
            if (!hogpOnlyScan) {
                classicScanCycles = 1
                bt.startDiscovery()
            }
            scanInitRetries = 0
            _state.update {
                it.copy(
                    phase = PairingPhase.Scanning,
                    activeDeviceName = null,
                    activeDeviceAddress = null,
                    statusDetail = null,
                    confirmationPrompt = null,
                    failedDeviceAddress = null,
                    failedDeviceName = null,
                )
            }
            // Always step down BLE LOW_LATENCY -> BALANCED to protect the RTL8822CS 2.4 GHz combo radio.
            handler.postDelayed(
                stepDownLeScanRunnable,
                if (autoPairJioRemote) LE_AUTOPAIR_LOW_LATENCY_WINDOW_MS else LE_LOW_LATENCY_WINDOW_MS,
            )
            if (!autoPairJioRemote) {
                handler.postDelayed(scanWindowRunnable, SCAN_WINDOW_MS)
            }
            refreshDeviceLists()
        }.onFailure { err ->
            Log.e(TAG, "startScan failed", err)
            _state.update {
                it.copy(
                    phase = PairingPhase.Error,
                    statusDetail = "Unable to start Bluetooth scan.",
                )
            }
        }
    }

    fun stopScan() {
        handler.post { stopScanInternal() }
    }

    private fun stopScanInternal() {
        handler.removeCallbacks(scanWindowRunnable)
        handler.removeCallbacks(stepDownLeScanRunnable)
        handler.removeCallbacks(restartClassicDiscovery)
        handler.removeCallbacks(scanRefreshRunnable)
        scanRefreshScheduled = false
        val bt = adapter
        if (isLeScanning && bt?.isEnabled == true) {
            runCatching { leScanner?.stopScan(leScanCallback) }
        }
        isLeScanning = false
        if (bt?.isDiscovering == true) {
            runCatching { bt.cancelDiscovery() }
        }
    }

    fun stopScanning() {
        handler.post { stopScanningInternal(pruneStale = false) }
    }

    private fun stopScanningInternal(pruneStale: Boolean) {
        stopScanInternal()
        if (pruneStale) {
            val cutoff = SystemClock.elapsedRealtime() - STALE_NEARBY_MS
            val staleAddrs = discoveredLastSeen.entries
                .filter { it.value < cutoff && it.key != targetDevice?.address }
                .map { it.key }
            staleAddrs.forEach { addr ->
                discoveredMap.remove(addr)
                discoveredLastSeen.remove(addr)
                discoveredRssi.remove(addr)
                nearbyOrder.remove(addr)
            }
        }
        _state.update {
            if (it.phase == PairingPhase.Scanning || it.phase == PairingPhase.EnablingBluetooth) {
                it.copy(phase = PairingPhase.Idle)
            } else it
        }
        if (pruneStale) refreshDeviceLists()
    }

    fun dismissPairingError() {
        handler.post {
            _state.update {
                it.copy(
                    failedDeviceAddress = null,
                    failedDeviceName = null,
                    statusDetail = null,
                    phase = if (it.phase == PairingPhase.Error) PairingPhase.Idle else it.phase,
                )
            }
            startScanInternal(clearExisting = false)
        }
    }

    fun renameDevice(address: String, alias: String) {
        handler.post {
            val clean = alias.trim()
            if (clean.isEmpty()) return@post
            val device = runCatching { adapter?.getRemoteDevice(address) }.getOrNull() ?: return@post
            if (clean == resolvedName(device)) return@post
            runCatching { device.setAlias(clean) }
                .onFailure { Log.w(TAG, "setAlias failed for $address", it) }
            handler.postDelayed({ if (!destroyed) refreshDeviceLists() }, 300L)
        }
    }

    /**
     * Toggles A2DP optional/HD codecs (AAC / aptX / LDAC) with a 2 s debounce to prevent codec storms.
     */
    fun setHdAudioEnabled(address: String, enabled: Boolean) {
        handler.post {
            if (destroyed) return@post
            val now = SystemClock.elapsedRealtime()
            if (now - lastHdToggleElapsedMs < CODEC_DEBOUNCE_MS) return@post
            lastHdToggleElapsedMs = now
            val proxy = a2dpProxy ?: return@post
            val device = runCatching { adapter?.getRemoteDevice(address) }.getOrNull() ?: return@post
            safeProxyCall(BluetoothProfile.A2DP) {
                val methodName = if (enabled) "enableOptionalCodecs" else "disableOptionalCodecs"
                proxy.javaClass.getMethod(methodName, BluetoothDevice::class.java).invoke(proxy, device)
            }
            handler.postDelayed({ if (!destroyed) refreshDeviceLists() }, 450L)
        }
    }

    fun acknowledgeConnected() {
        handler.post {
            handler.removeCallbacks(bondTimeoutRunnable)
            handler.removeCallbacks(sdpFallbackRunnable)
            handler.removeCallbacks(restartScan)
            pendingSdpAddress = null
            targetDevice = null
            targetName = null
            autoPairTriggered = false
            _state.update {
                it.copy(
                    phase = PairingPhase.Idle,
                    activeDeviceName = null,
                    activeDeviceAddress = null,
                    confirmationPrompt = null,
                    statusDetail = null,
                    failedDeviceAddress = null,
                    failedDeviceName = null,
                )
            }
            refreshDeviceLists()
        }
    }

    fun pairDevice(address: String, fromActiveAdv: Boolean = true) {
        handler.post { pairDeviceInternal(address, fromActiveAdv) }
    }

    private fun pairDeviceInternal(address: String, fromActiveAdv: Boolean) {
        val bt = adapter ?: return
        if (destroyed) return
        val device = discoveredMap[address]
            ?: runCatching { bt.getRemoteDevice(address) }.getOrNull()
            ?: return
        val name = resolvedName(device).ifBlank {
            if (isJioRemote("", address)) JIO_REMOTE_NAME else address
        }

        stopScanInternal()
        _state.update { it.copy(failedDeviceAddress = null, failedDeviceName = null, statusDetail = null) }
        targetDevice = device
        targetName = name
        retriedStaleBond = false
        waitingUnbondBeforePair = false
        pendingSdpAddress = null
        discoveredMap.putIfAbsent(address, device)
        nearbyOrder.putIfAbsent(address, nearbyOrder.size)

        handler.removeCallbacks(bondTimeoutRunnable)
        handler.removeCallbacks(sdpFallbackRunnable)
        handler.postDelayed(bondTimeoutRunnable, BOND_TIMEOUT_MS)

        if (device.bondState == BluetoothDevice.BOND_BONDED) {
            val isJio = isJioRemote(name, address)
            if (fromActiveAdv && isJio) {
                waitingUnbondBeforePair = true
                _state.update {
                    it.copy(
                        phase = PairingPhase.Pairing,
                        activeDeviceName = name,
                        activeDeviceAddress = address,
                        statusDetail = null,
                    )
                }
                refreshDeviceLists()
                if (!removeBondPrivileged(device)) {
                    waitingUnbondBeforePair = false
                    handler.postDelayed({ startBond(device) }, STALE_BOND_RETRY_DELAY_MS)
                }
            } else {
                _state.update {
                    it.copy(
                        phase = PairingPhase.Connecting,
                        activeDeviceName = name,
                        activeDeviceAddress = address,
                        statusDetail = null,
                    )
                }
                refreshDeviceLists()
                initiatePostBondConnect(device)
            }
        } else {
            _state.update {
                it.copy(
                    phase = PairingPhase.Pairing,
                    activeDeviceName = name,
                    activeDeviceAddress = address,
                    statusDetail = null,
                )
            }
            refreshDeviceLists()
            startBond(device)
        }
    }

    fun respondToPairingConfirmation(accept: Boolean) {
        handler.post {
            val prompt = _state.value.confirmationPrompt ?: return@post
            val device = runCatching { adapter?.getRemoteDevice(prompt.deviceAddress) }.getOrNull()
            if (device != null) {
                if (accept) {
                    when (prompt.variant) {
                        VARIANT_PIN -> runCatching { device.setPin(DEFAULT_LEGACY_PIN.toByteArray()) }
                            .onFailure { Log.w(TAG, "setPin failed", it) }
                        VARIANT_PASSKEY -> {
                            // Numeric passkey confirmation: passkey entry without numeric input falls back to confirmation.
                            runCatching { device.setPairingConfirmation(true) }
                                .onFailure { Log.w(TAG, "setPairingConfirmation(passkey) failed", it) }
                        }
                        VARIANT_DISPLAY_PASSKEY, VARIANT_DISPLAY_PIN -> Unit
                        else -> runCatching { device.setPairingConfirmation(true) }
                            .onFailure { Log.w(TAG, "setPairingConfirmation failed", it) }
                    }
                } else {
                    if (prompt.variant != VARIANT_DISPLAY_PASSKEY && prompt.variant != VARIANT_DISPLAY_PIN) {
                        runCatching { device.setPairingConfirmation(false) }
                    }
                    runCatching { cancelBondProcessPrivileged(device) }
                }
            }
            _state.update { it.copy(confirmationPrompt = null) }
            if (accept) {
                handler.removeCallbacks(bondTimeoutRunnable)
                handler.postDelayed(bondTimeoutRunnable, BOND_TIMEOUT_MS)
            } else {
                cancelPairingInternal(resumeScan = true)
            }
        }
    }

    fun cancelPairing(resumeScan: Boolean = true) {
        handler.post { cancelPairingInternal(resumeScan) }
    }

    private fun cancelPairingInternal(resumeScan: Boolean) {
        handler.removeCallbacks(bondTimeoutRunnable)
        handler.removeCallbacks(sdpFallbackRunnable)
        handler.removeCallbacks(restartScan)
        pendingSdpAddress = null
        targetDevice?.let {
            if (it.bondState == BluetoothDevice.BOND_BONDING) {
                runCatching { cancelBondProcessPrivileged(it) }
            }
        }
        targetDevice = null
        targetName = null
        autoPairTriggered = false
        waitingUnbondBeforePair = false
        if (resumeScan) {
            startScanInternal(clearExisting = false)
        } else {
            stopScanInternal()
            _state.update {
                it.copy(
                    phase = PairingPhase.Idle,
                    activeDeviceName = null,
                    activeDeviceAddress = null,
                    confirmationPrompt = null,
                    statusDetail = null,
                )
            }
            refreshDeviceLists()
        }
    }

    fun connectBondedDevice(address: String) {
        handler.post {
            if (destroyed) return@post
            if (connectingAddresses.contains(address) || disconnectingAddresses.contains(address)) return@post
            val device = runCatching { adapter?.getRemoteDevice(address) }.getOrNull() ?: return@post
            stopScanInternal()
            clearConnectError(address)
            clearDroppedMessage(address)
            userInitiatedDisconnects.remove(address)
            connectingAddresses.add(address)
            connectTimeouts.remove(address)?.let { handler.removeCallbacks(it) }
            val timeout = Runnable {
                connectTimeouts.remove(address)
                if (connectingAddresses.remove(address) && !destroyed && !isConnected(device)) {
                    recordConnectError(address, "Couldn't connect. Is it on and nearby?")
                    refreshDeviceLists()
                }
            }
            connectTimeouts[address] = timeout
            handler.postDelayed(timeout, CONNECT_INDICATOR_TIMEOUT_MS)
            refreshDeviceLists()
            connectProfiles(device)
        }
    }

    fun disconnectDevice(address: String) {
        handler.post {
            if (destroyed) return@post
            if (disconnectingAddresses.contains(address)) return@post
            val device = runCatching { adapter?.getRemoteDevice(address) }.getOrNull() ?: return@post
            clearConnectAttempt(address)
            clearConnectError(address)
            userInitiatedDisconnects.add(address)
            disconnectingAddresses.add(address)
            refreshDeviceLists()
            // AOSP CachedBluetoothDevice.disconnect(): disconnect profiles ONLY — never set
            // CONNECTION_POLICY_FORBIDDEN, which would permanently block auto-reconnect later.
            disconnectProxyOnly(PROFILE_HID_HOST, hidProxy, device)
            disconnectProxyOnly(BluetoothProfile.A2DP, a2dpProxy, device)
            disconnectProxyOnly(BluetoothProfile.HEADSET, headsetProxy, device)
            disconnectProxyOnly(PROFILE_LE_AUDIO, leAudioProxy, device)
            handler.postDelayed({
                disconnectingAddresses.remove(address)
                if (!destroyed) refreshDeviceLists()
            }, 900L)
        }
    }

    fun forgetDevice(address: String) {
        handler.post {
            if (destroyed) return@post
            val device = runCatching { adapter?.getRemoteDevice(address) }.getOrNull() ?: return@post
            if (targetDevice?.address == address) {
                cancelPairingInternal(resumeScan = false)
            }
            userInitiatedDisconnects.add(address)
            purgeDeviceCache(address)
            disconnectProxyOnly(PROFILE_HID_HOST, hidProxy, device)
            disconnectProxyOnly(BluetoothProfile.A2DP, a2dpProxy, device)
            disconnectProxyOnly(BluetoothProfile.HEADSET, headsetProxy, device)
            disconnectProxyOnly(PROFILE_LE_AUDIO, leAudioProxy, device)
            removeBondPrivileged(device)
            handler.postDelayed({ if (!destroyed) refreshDeviceLists() }, 500L)
        }
    }

    fun setActiveAudioDevice(address: String): Boolean {
        val device = runCatching { adapter?.getRemoteDevice(address) }.getOrNull() ?: return false
        val ok = activateIfAudio(device)
        handler.postDelayed({ if (!destroyed) refreshDeviceLists() }, 250L)
        return ok
    }

    fun clearActiveAudioDevice(): Boolean {
        val bt = adapter ?: return false
        val ok = runCatching {
            val m = BluetoothAdapter::class.java.getMethod("removeActiveDevice", Int::class.javaPrimitiveType)
            m.invoke(bt, ACTIVE_DEVICE_AUDIO) as? Boolean ?: false
        }.getOrDefault(false)
        handler.postDelayed({ if (!destroyed) refreshDeviceLists() }, 250L)
        return ok
    }

    /** Currently connected Bluetooth A2DP or LE Audio devices (safe to call from any thread). */
    fun connectedAudioDevices(): List<BluetoothDevice> {
        val out = LinkedHashMap<String, BluetoothDevice>()
        runCatching { a2dpProxy?.connectedDevices.orEmpty() }.getOrDefault(emptyList())
            .forEach { out[it.address] = it }
        runCatching { leAudioProxy?.connectedDevices.orEmpty() }.getOrDefault(emptyList())
            .forEach { out[it.address] = it }
        return out.values.toList()
    }

    /** Returns true if [address] is currently connected over LE Audio (vs Classic A2DP). */
    fun isConnectedLeAudio(address: String): Boolean =
        runCatching {
            leAudioProxy?.connectedDevices.orEmpty().any { it.address.equals(address, ignoreCase = true) }
        }.getOrDefault(false)

    fun destroy() {
        if (destroyed) return
        destroyed = true
        handler.removeCallbacksAndMessages(null)
        handler.post {
            if (discoverableRequested && adapter?.isEnabled == true) {
                applyScanMode(false)
            }
            discoverableRequested = false
            stopScanInternal()
            if (receiversRegistered) {
                runCatching { appContext.unregisterReceiver(receiver) }
                receiversRegistered = false
            }
            hidProxy?.let { runCatching { adapter?.closeProfileProxy(PROFILE_HID_HOST, it) } }
            a2dpProxy?.let { runCatching { adapter?.closeProfileProxy(BluetoothProfile.A2DP, it) } }
            headsetProxy?.let { runCatching { adapter?.closeProfileProxy(BluetoothProfile.HEADSET, it) } }
            leAudioProxy?.let { runCatching { adapter?.closeProfileProxy(PROFILE_LE_AUDIO, it) } }
            hidProxy = null
            a2dpProxy = null
            headsetProxy = null
            leAudioProxy = null
            workerThread.quitSafely()
        }
    }

    // region Worker-thread helpers

    private fun clearConnectAttempt(address: String) {
        connectingAddresses.remove(address)
        connectTimeouts.remove(address)?.let { handler.removeCallbacks(it) }
    }

    private fun clearAllConnectAttempts() {
        connectingAddresses.clear()
        disconnectingAddresses.clear()
        connectTimeouts.values.forEach { handler.removeCallbacks(it) }
        connectTimeouts.clear()
    }

    private fun recordConnectError(address: String, message: String) {
        connectErrors[address] = message
        connectErrorClears.remove(address)?.let { handler.removeCallbacks(it) }
        val clear = Runnable {
            connectErrorClears.remove(address)
            if (connectErrors.remove(address) != null && !destroyed) refreshDeviceLists()
        }
        connectErrorClears[address] = clear
        handler.postDelayed(clear, CONNECT_ERROR_CLEAR_MS)
    }

    private fun clearConnectError(address: String) {
        connectErrors.remove(address)
        connectErrorClears.remove(address)?.let { handler.removeCallbacks(it) }
    }

    private fun recordDroppedMessage(address: String, message: String) {
        droppedMessages[address] = message
        droppedMessageClears.remove(address)?.let { handler.removeCallbacks(it) }
        val clear = Runnable {
            droppedMessageClears.remove(address)
            if (droppedMessages.remove(address) != null && !destroyed) refreshDeviceLists()
        }
        droppedMessageClears[address] = clear
        handler.postDelayed(clear, DROPPED_MESSAGE_CLEAR_MS)
    }

    private fun clearDroppedMessage(address: String) {
        droppedMessages.remove(address)
        droppedMessageClears.remove(address)?.let { handler.removeCallbacks(it) }
    }

    private fun purgeDeviceCache(address: String) {
        clearConnectAttempt(address)
        clearConnectError(address)
        clearDroppedMessage(address)
        disconnectingAddresses.remove(address)
        batteryLevels.remove(address)
        discoveredNames.remove(address)
        discoveredClass.remove(address)
    }

    private fun syncAdapterNameFromDeviceName(): String {
        val bt = adapter ?: return "Franklin TV"
        val current = runCatching { bt.name?.trim() }.getOrNull().orEmpty()
        val desired = runCatching {
            Settings.Global.getString(appContext.contentResolver, Settings.Global.DEVICE_NAME)?.trim()
        }.getOrNull().orEmpty()
        if (desired.isNotBlank() && desired != current) {
            runCatching { bt.setName(desired) }
            return desired
        }
        return current.ifBlank { desired.ifBlank { "Franklin TV" } }
    }

    private fun applyScanMode(discoverable: Boolean) {
        val bt = adapter ?: return
        if (!bt.isEnabled) return
        val mode = if (discoverable) {
            BluetoothAdapter.SCAN_MODE_CONNECTABLE_DISCOVERABLE
        } else {
            BluetoothAdapter.SCAN_MODE_CONNECTABLE
        }
        val status = runCatching {
            val m = BluetoothAdapter::class.java.getMethod("setScanMode", Int::class.javaPrimitiveType)
            m.invoke(bt, mode)
        }.onFailure { Log.w(TAG, "setScanMode($mode) reflection failed", it) }.getOrNull()
        val succeeded = (status as? Int == 0) || (status as? Boolean == true)
        if (!succeeded) {
            runCatching {
                val m = BluetoothAdapter::class.java.getMethod(
                    "setScanMode",
                    Int::class.javaPrimitiveType,
                    Long::class.javaPrimitiveType,
                )
                m.invoke(bt, mode, 0L)
            }.onFailure { Log.w(TAG, "setScanMode($mode, 0) fallback failed", it) }
        }
        _state.update {
            it.copy(
                isDiscoverable = runCatching {
                    bt.scanMode == BluetoothAdapter.SCAN_MODE_CONNECTABLE_DISCOVERABLE
                }.getOrDefault(false),
            )
        }
    }

    private fun isAnyA2dpStreaming(): Boolean {
        val proxy = a2dpProxy ?: return false
        return safeProxyCall(BluetoothProfile.A2DP) {
            val isPlaying = proxy.javaClass.getMethod("isA2dpPlaying", BluetoothDevice::class.java)
            proxy.connectedDevices.any { dev -> isPlaying.invoke(proxy, dev) as? Boolean == true }
        } ?: false
    }

    private fun readCodecInfo(device: BluetoothDevice, isLeAudioConnected: Boolean): CodecInfo {
        if (isLeAudioConnected) {
            return CodecInfo(label = "LE Audio", hdSupported = false, hdEnabled = false)
        }
        val proxy = a2dpProxy ?: return CodecInfo(null, false, false)
        return safeProxyCall(BluetoothProfile.A2DP) {
            val status = proxy.javaClass.getMethod("getCodecStatus", BluetoothDevice::class.java)
                .invoke(proxy, device)
            val config = status?.javaClass?.getMethod("getCodecConfig")?.invoke(status)
            val codecType = config?.javaClass?.getMethod("getCodecType")?.invoke(config) as? Int
            val codecLabel = when (codecType) {
                0 -> "SBC · Stereo"
                1 -> "AAC · Stereo"
                2 -> "aptX"
                3 -> "aptX HD"
                4 -> "LDAC"
                5 -> "LC3"
                6 -> "Opus"
                else -> null
            }
            val optSupported = (proxy.javaClass.getMethod("isOptionalCodecsSupported", BluetoothDevice::class.java)
                .invoke(proxy, device) as? Int) == FEATURE_SUPPORTED
            val optEnabled = (proxy.javaClass.getMethod("isOptionalCodecsEnabled", BluetoothDevice::class.java)
                .invoke(proxy, device) as? Int) == FEATURE_ENABLED
            CodecInfo(codecLabel, optSupported, optEnabled)
        } ?: CodecInfo(null, false, false)
    }

    private data class CodecInfo(
        val label: String?,
        val hdSupported: Boolean,
        val hdEnabled: Boolean,
    )

    private inline fun <T> safeProxyCall(profile: Int, block: () -> T): T? = try {
        block()
    } catch (e: DeadObjectException) {
        Log.w(TAG, "Bluetooth proxy $profile died; rebinding", e)
        invalidateProxy(profile)
        bindProxies()
        null
    } catch (e: RemoteException) {
        Log.w(TAG, "Bluetooth proxy $profile remote error", e)
        null
    } catch (t: Throwable) {
        if (t.cause is DeadObjectException) {
            invalidateProxy(profile)
            bindProxies()
        }
        null
    }

    private fun invalidateProxy(profile: Int) {
        when (profile) {
            PROFILE_HID_HOST -> hidProxy = null
            BluetoothProfile.A2DP -> a2dpProxy = null
            BluetoothProfile.HEADSET -> headsetProxy = null
            PROFILE_LE_AUDIO -> leAudioProxy = null
        }
    }

    private fun scheduleScanRefresh() {
        if (scanRefreshScheduled || destroyed) return
        scanRefreshScheduled = true
        handler.postDelayed(scanRefreshRunnable, SCAN_REFRESH_COALESCE_MS)
    }

    private fun updateCachedName(address: String, candidate: String): Boolean {
        val clean = candidate.trim()
        if (clean.isBlank()) return false
        val prev = discoveredNames[address]
        if (prev == clean) return false
        if (prev != null && prev.length > clean.length && prev.startsWith(clean, ignoreCase = true)) {
            return false
        }
        discoveredNames[address] = clean
        return true
    }

    private fun resolvedName(device: BluetoothDevice): String {
        val sys = safeName(device)
        val cached = discoveredNames[device.address].orEmpty()
        return when {
            sys.isNotBlank() && sys.length >= cached.length -> sys
            cached.isNotBlank() -> cached
            else -> sys
        }
    }

    private fun registerReceivers() {
        if (receiversRegistered) return
        val filter = IntentFilter().apply {
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
            addAction(BluetoothAdapter.ACTION_LOCAL_NAME_CHANGED)
            addAction(BluetoothAdapter.ACTION_SCAN_MODE_CHANGED)
            addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
            addAction(BluetoothDevice.ACTION_FOUND)
            addAction(BluetoothDevice.ACTION_CLASS_CHANGED)
            addAction(BluetoothDevice.ACTION_NAME_CHANGED)
            addAction(ACTION_ALIAS_CHANGED)
            addAction(BluetoothDevice.ACTION_UUID)
            addAction(BluetoothDevice.ACTION_PAIRING_REQUEST)
            addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED)
            addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
            addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
            addAction(ACTION_HID_CONNECTION_STATE_CHANGED)
            addAction(ACTION_A2DP_CONNECTION_STATE_CHANGED)
            addAction(ACTION_A2DP_ACTIVE_DEVICE_CHANGED)
            addAction(ACTION_A2DP_CODEC_CONFIG_CHANGED)
            addAction(ACTION_HEADSET_CONNECTION_STATE_CHANGED)
            addAction(ACTION_LE_AUDIO_CONNECTION_STATE_CHANGED)
            addAction(ACTION_LE_AUDIO_ACTIVE_DEVICE_CHANGED)
            addAction(ACTION_BATTERY_LEVEL_CHANGED)
            priority = IntentFilter.SYSTEM_HIGH_PRIORITY
        }
        appContext.registerReceiver(receiver, filter, null, handler, Context.RECEIVER_EXPORTED)
        receiversRegistered = true
    }

    private fun bindProxies() {
        val bt = adapter ?: return
        if (hidProxy == null) {
            runCatching { bt.getProfileProxy(appContext, profileListener, PROFILE_HID_HOST) }
        }
        if (a2dpProxy == null) {
            runCatching { bt.getProfileProxy(appContext, profileListener, BluetoothProfile.A2DP) }
        }
        if (headsetProxy == null) {
            runCatching { bt.getProfileProxy(appContext, profileListener, BluetoothProfile.HEADSET) }
        }
        if (leAudioProxy == null) {
            runCatching { bt.getProfileProxy(appContext, profileListener, PROFILE_LE_AUDIO) }
        }
    }

    private fun startBond(device: BluetoothDevice) {
        if (destroyed) return
        val isJio = isJioRemote(resolvedName(device), device.address)
        val isAudioClass = effectiveClass(device)?.majorDeviceClass == BluetoothClass.Device.Major.AUDIO_VIDEO
        val pureBle = device.type == BluetoothDevice.DEVICE_TYPE_LE &&
            !discoveredClassic.contains(device.address) &&
            !isAudioClass
        val preferLe = isJio || (hogpOnlyScan && discoveredBle.contains(device.address)) || pureBle

        val ok = if (preferLe) {
            createBondLePrivileged(device)
        } else {
            device.createBond()
        }
        if (!ok && device.bondState == BluetoothDevice.BOND_BONDED && !retriedStaleBond && isJio) {
            retriedStaleBond = true
            waitingUnbondBeforePair = true
            if (!removeBondPrivileged(device)) {
                waitingUnbondBeforePair = false
                handler.postDelayed({ if (!destroyed) createBondLePrivileged(device) }, STALE_BOND_RETRY_DELAY_MS)
            }
        }
    }

    private fun initiatePostBondConnect(device: BluetoothDevice) {
        if (destroyed) return
        if (isConnected(device)) {
            activateIfAudio(device)
            markConnected(device, targetName ?: resolvedName(device))
            return
        }
        val existingUuids = runCatching { device.uuids }.getOrNull()
        val isJio = isJioRemote(resolvedName(device), device.address)
        if (!existingUuids.isNullOrEmpty() || isJio) {
            handler.postDelayed({ if (!destroyed) connectProfiles(device) }, HID_CONNECT_DELAY_MS)
        } else {
            pendingSdpAddress = device.address
            runCatching { device.fetchUuidsWithSdp() }
            handler.removeCallbacks(sdpFallbackRunnable)
            handler.postDelayed(sdpFallbackRunnable, SDP_TIMEOUT_MS)
        }
    }

    /**
     * Connects only the profiles that match the device's actual transport & CoD/UUIDs so
     * single-antenna combo radios (RTL8822CS) don't suffer simultaneous HID+A2DP+LE Audio collisions.
     */
    private fun connectProfiles(device: BluetoothDevice) {
        if (destroyed) return
        if (isConnected(device)) {
            activateIfAudio(device)
            if (targetDevice?.address == device.address) {
                markConnected(device, targetName ?: resolvedName(device))
            } else {
                clearConnectAttempt(device.address)
                refreshDeviceLists()
            }
            return
        }

        val uuids = runCatching { device.uuids?.map { it.uuid.toString().lowercase(Locale.US) }.orEmpty() }
            .getOrDefault(emptyList())
        val hasUuids = uuids.isNotEmpty()
        val major = effectiveClass(device)?.majorDeviceClass
        val isJio = isJioRemote(resolvedName(device), device.address)
        val isPureLe = device.type == BluetoothDevice.DEVICE_TYPE_LE && !discoveredClassic.contains(device.address)

        val hasHidUuid = uuids.any { it.startsWith(UUID_PREFIX_HID) || it.startsWith(UUID_PREFIX_HOGP) }
        val hasA2dpUuid = uuids.any { it.startsWith(UUID_PREFIX_A2DP_SINK) }
        val hasHfpUuid = uuids.any { it.startsWith(UUID_PREFIX_HFP) || it.startsWith(UUID_PREFIX_HSP) }
        val hasLeAudioUuid = uuids.any {
            it.startsWith(UUID_PREFIX_LE_AUDIO) || it.startsWith(UUID_PREFIX_LE_AUDIO_BAP)
        }

        val wantsHid = when {
            isJio -> true
            hasUuids -> hasHidUuid
            major == BluetoothClass.Device.Major.PERIPHERAL -> true
            major == BluetoothClass.Device.Major.AUDIO_VIDEO -> false
            else -> isPureLe
        }
        val wantsLeAudio = !isJio && (
            hasLeAudioUuid || (!hasUuids && isPureLe && major == BluetoothClass.Device.Major.AUDIO_VIDEO)
        )
        val wantsA2dp = !isJio && !isPureLe && !wantsLeAudio && when {
            hasUuids -> hasA2dpUuid
            major == BluetoothClass.Device.Major.AUDIO_VIDEO -> true
            major == BluetoothClass.Device.Major.PERIPHERAL -> false
            else -> true
        }
        val wantsHeadset = !isJio && !isPureLe && hasHfpUuid

        if (wantsHid) allowAndConnectProxy(PROFILE_HID_HOST, hidProxy, device)
        if (wantsLeAudio) allowAndConnectProxy(PROFILE_LE_AUDIO, leAudioProxy, device)
        if (wantsA2dp) allowAndConnectProxy(BluetoothProfile.A2DP, a2dpProxy, device)
        if (wantsHeadset) allowAndConnectProxy(BluetoothProfile.HEADSET, headsetProxy, device)
    }

    private fun activateIfAudio(device: BluetoothDevice): Boolean {
        val bt = adapter ?: return false
        val isA2dp = safeProxyCall(BluetoothProfile.A2DP) {
            a2dpProxy?.getConnectionState(device) == BluetoothProfile.STATE_CONNECTED
        } ?: false
        val isLeAudio = safeProxyCall(PROFILE_LE_AUDIO) {
            leAudioProxy?.getConnectionState(device) == BluetoothProfile.STATE_CONNECTED
        } ?: false
        // Only activate once an audio profile is actually STATE_CONNECTED (AOSP setActiveDevice rule).
        if (!isA2dp && !isLeAudio) return false

        val setOnAdapter = runCatching {
            val m = BluetoothAdapter::class.java.getMethod(
                "setActiveDevice",
                BluetoothDevice::class.java,
                Int::class.javaPrimitiveType,
            )
            m.invoke(bt, device, ACTIVE_DEVICE_AUDIO) as? Boolean ?: false
        }.getOrDefault(false)
        if (setOnAdapter) return true

        val targetProfile = if (isLeAudio) PROFILE_LE_AUDIO else BluetoothProfile.A2DP
        val proxy = if (isLeAudio) leAudioProxy else a2dpProxy
        return safeProxyCall(targetProfile) {
            proxy?.javaClass?.getMethod("setActiveDevice", BluetoothDevice::class.java)
                ?.invoke(proxy, device) as? Boolean ?: false
        } ?: false
    }

    private fun activeAudioAddresses(): Set<String> {
        val bt = adapter ?: return emptySet()
        val result = HashSet<String>()
        listOf(BluetoothProfile.A2DP, PROFILE_LE_AUDIO).forEach { profile ->
            runCatching {
                val m = BluetoothAdapter::class.java.getMethod("getActiveDevices", Int::class.javaPrimitiveType)
                @Suppress("UNCHECKED_CAST")
                val list = m.invoke(bt, profile) as? List<BluetoothDevice?>
                list?.filterNotNull()?.forEach { result.add(it.address) }
            }
        }
        return result
    }

    private fun isConnected(device: BluetoothDevice): Boolean {
        val hidConn = safeProxyCall(PROFILE_HID_HOST) {
            hidProxy?.getConnectionState(device) == BluetoothProfile.STATE_CONNECTED
        } ?: false
        val a2dpConn = safeProxyCall(BluetoothProfile.A2DP) {
            a2dpProxy?.getConnectionState(device) == BluetoothProfile.STATE_CONNECTED
        } ?: false
        val hfpConn = safeProxyCall(BluetoothProfile.HEADSET) {
            headsetProxy?.getConnectionState(device) == BluetoothProfile.STATE_CONNECTED
        } ?: false
        val leConn = safeProxyCall(PROFILE_LE_AUDIO) {
            leAudioProxy?.getConnectionState(device) == BluetoothProfile.STATE_CONNECTED
        } ?: false
        return hidConn || a2dpConn || hfpConn || leConn
    }

    private fun isAudioCapable(device: BluetoothDevice): Boolean {
        val a2dpConn = safeProxyCall(BluetoothProfile.A2DP) {
            a2dpProxy?.getConnectionState(device) == BluetoothProfile.STATE_CONNECTED
        } ?: false
        if (a2dpConn) return true
        val leConn = safeProxyCall(PROFILE_LE_AUDIO) {
            leAudioProxy?.getConnectionState(device) == BluetoothProfile.STATE_CONNECTED
        } ?: false
        if (leConn) return true
        if (effectiveClass(device)?.majorDeviceClass == BluetoothClass.Device.Major.AUDIO_VIDEO) return true
        val uuids = runCatching { device.uuids?.map { it.uuid.toString().lowercase(Locale.US) }.orEmpty() }
            .getOrDefault(emptyList())
        return uuids.any {
            it.startsWith(UUID_PREFIX_A2DP_SINK) ||
                it.startsWith(UUID_PREFIX_LE_AUDIO) ||
                it.startsWith(UUID_PREFIX_LE_AUDIO_BAP)
        }
    }

    private fun refreshDeviceLists() {
        val bondedSet = runCatching { adapter?.bondedDevices.orEmpty() }.getOrDefault(emptySet())
        val bondedAddresses = bondedSet.map { it.address }.toSet()
        val activeAudio = activeAudioAddresses()
        lastActiveAudioAddresses.clear()
        lastActiveAudioAddresses.addAll(activeAudio)

        val paired = bondedSet.map { dev ->
            val name = resolvedName(dev).ifBlank { dev.address }
            val jio = isJioRemote(name, dev.address)
            val connected = isConnected(dev)
            val audioCapable = !jio && isAudioCapable(dev)
            val leAudioConn = connected && isConnectedLeAudio(dev.address)
            val codecInfo = if (connected && audioCapable) {
                readCodecInfo(dev, leAudioConn)
            } else {
                CodecInfo(null, false, false)
            }
            val battery = batteryLevels[dev.address] ?: getBatteryLevelPrivileged(dev)
            BluetoothAccessory(
                address = dev.address,
                name = name,
                category = classifyDevice(dev, name, jio, audioCapable),
                isJioRemote = jio,
                isBonded = true,
                isConnected = connected,
                isBonding = dev.bondState == BluetoothDevice.BOND_BONDING,
                batteryPercent = battery,
                isBle = dev.type == BluetoothDevice.DEVICE_TYPE_LE,
                isAudioDevice = audioCapable,
                isActiveAudio = connected && activeAudio.contains(dev.address),
                isConnecting = !connected && connectingAddresses.contains(dev.address),
                isDisconnecting = connected && disconnectingAddresses.contains(dev.address),
                connectError = if (!connected) connectErrors[dev.address] else null,
                droppedMessage = if (!connected) droppedMessages[dev.address] else null,
                audioCodecLabel = codecInfo.label,
                hdAudioSupported = codecInfo.hdSupported,
                hdAudioEnabled = codecInfo.hdEnabled,
                isLeAudio = leAudioConn,
            )
        }.sortedWith(
            compareByDescending<BluetoothAccessory> { it.isActiveAudio }
                .thenByDescending { it.isConnected }
                .thenByDescending { it.isJioRemote }
                .thenBy { it.name.lowercase(Locale.US) }
        )

        val currentState = _state.value
        val activeAddr = targetDevice?.address ?: currentState.activeDeviceAddress
        val keepActiveInNearby = activeAddr != null && currentState.phase in setOf(
            PairingPhase.Pairing,
            PairingPhase.Connecting,
            PairingPhase.Connected,
        )

        val nearbyCandidates = LinkedHashMap<String, BluetoothDevice>()
        discoveredMap.forEach { (addr, dev) ->
            val isBonded = bondedAddresses.contains(addr)
            val isActiveTarget = keepActiveInNearby && addr == activeAddr
            val isAutoJio = autoPairJioRemote && isJioRemote(resolvedName(dev), addr)
            if (isActiveTarget || isAutoJio || (!isBonded && isUsableAccessory(dev))) {
                nearbyCandidates[addr] = dev
            }
        }
        if (keepActiveInNearby && activeAddr != null && !nearbyCandidates.containsKey(activeAddr)) {
            val activeDev = targetDevice ?: runCatching { adapter?.getRemoteDevice(activeAddr) }.getOrNull()
            if (activeDev != null) {
                nearbyCandidates[activeAddr] = activeDev
            }
        }

        val nearby = nearbyCandidates.values.map { dev ->
            nearbyOrder.putIfAbsent(dev.address, nearbyOrder.size)
            val name = resolvedName(dev).ifBlank {
                if (isJioRemote("", dev.address)) JIO_REMOTE_NAME else "Bluetooth Accessory (${dev.address.takeLast(5)})"
            }
            val jio = isJioRemote(name, dev.address)
            val audioCapable = !jio && isAudioCapable(dev)
            val connected = isConnected(dev)
            BluetoothAccessory(
                address = dev.address,
                name = name,
                category = classifyDevice(dev, name, jio, audioCapable),
                isJioRemote = jio,
                isBonded = dev.bondState == BluetoothDevice.BOND_BONDED,
                isConnected = connected,
                isBonding = dev.bondState == BluetoothDevice.BOND_BONDING,
                rssi = discoveredRssi[dev.address],
                isBle = discoveredBle.contains(dev.address) && !discoveredClassic.contains(dev.address),
                isAudioDevice = audioCapable,
                isActiveAudio = connected && activeAudio.contains(dev.address),
                isConnecting = activeAddr == dev.address && currentState.phase == PairingPhase.Connecting,
            )
        }.sortedWith(
            if (autoPairJioRemote) {
                compareByDescending<BluetoothAccessory> { it.isJioRemote }
                    .thenBy { nearbyOrder[it.address] ?: Int.MAX_VALUE }
            } else {
                compareBy { nearbyOrder[it.address] ?: Int.MAX_VALUE }
            }
        )

        _state.update {
            it.copy(
                pairedDevices = paired,
                nearbyDevices = nearby,
            )
        }
    }

    private fun classifyDevice(
        dev: BluetoothDevice,
        name: String,
        isJio: Boolean,
        isAudioCapable: Boolean,
    ): AccessoryCategory {
        if (isJio) return AccessoryCategory.Remote
        val lower = name.lowercase(Locale.US)
        if ("remote" in lower || "rcu" in lower) return AccessoryCategory.Remote
        if ("gamepad" in lower || "controller" in lower || "xbox" in lower || "dualsense" in lower || "dualshock" in lower) {
            return AccessoryCategory.Gamepad
        }
        if ("keyboard" in lower) return AccessoryCategory.Keyboard
        if ("speaker" in lower || "soundbar" in lower || "boombox" in lower || "homepod" in lower || "echo" in lower) {
            return AccessoryCategory.Speaker
        }
        if ("airpods" in lower || "buds" in lower || "headphone" in lower || "earbud" in lower || "airdopes" in lower || "rockerz" in lower || "wh-1000" in lower || "wf-1000" in lower) {
            return AccessoryCategory.Headphones
        }
        val btClass = effectiveClass(dev)
        return when (btClass?.majorDeviceClass) {
            BluetoothClass.Device.Major.AUDIO_VIDEO -> {
                val devClass = btClass.deviceClass
                if (devClass == BluetoothClass.Device.AUDIO_VIDEO_LOUDSPEAKER ||
                    devClass == BluetoothClass.Device.AUDIO_VIDEO_HIFI_AUDIO
                ) {
                    AccessoryCategory.Speaker
                } else {
                    AccessoryCategory.Headphones
                }
            }
            BluetoothClass.Device.Major.PERIPHERAL -> {
                val devClass = btClass.deviceClass
                if (devClass == 0x0508 || devClass == 0x0504) {
                    AccessoryCategory.Gamepad
                } else if (devClass == 0x0540 || devClass == 0x05C0) {
                    AccessoryCategory.Keyboard
                } else {
                    AccessoryCategory.Remote
                }
            }
            else -> if (isAudioCapable) AccessoryCategory.Headphones else AccessoryCategory.Generic
        }
    }

    private fun effectiveClass(dev: BluetoothDevice): BluetoothClass? {
        val live = runCatching { dev.bluetoothClass }.getOrNull()
        val liveMajor = live?.majorDeviceClass
        if (live != null && liveMajor != BluetoothClass.Device.Major.UNCATEGORIZED && live.deviceClass != 0) {
            return live
        }
        return discoveredClass[dev.address] ?: live
    }

    private fun isUsableAccessory(dev: BluetoothDevice): Boolean {
        if (hogpOnlyScan) return true
        if (isJioRemote(resolvedName(dev), dev.address)) return true
        if (discoveredUsableLe.contains(dev.address)) return true
        val btClass = effectiveClass(dev)
        when (btClass?.majorDeviceClass) {
            BluetoothClass.Device.Major.AUDIO_VIDEO -> return btClass.deviceClass in TV_AUDIO_CLASSES
            BluetoothClass.Device.Major.PERIPHERAL -> return (btClass.deviceClass and TV_INPUT_MINOR_MASK) != 0
        }
        val uuids = runCatching { dev.uuids?.map { it.uuid.toString().lowercase(Locale.US) }.orEmpty() }
            .getOrDefault(emptyList())
        return uuids.any { u ->
            u.startsWith(UUID_PREFIX_A2DP_SINK) || u.startsWith(UUID_PREFIX_HID) ||
                USABLE_LE_SERVICE_PREFIXES.any { u.startsWith(it) }
        }
    }

    private fun safeName(device: BluetoothDevice): String =
        runCatching { device.alias.orEmpty().trim().trimEnd('\u0000') }.getOrDefault("")
            .ifBlank { runCatching { device.name.orEmpty().trim().trimEnd('\u0000') }.getOrDefault("") }

    private fun unbondReasonText(reason: Int, name: String): String = when (reason) {
        UNBOND_REASON_AUTH_FAILED -> "The PIN or code didn't match. Try again and check the code on $name."
        UNBOND_REASON_AUTH_REJECTED -> "$name rejected the pairing."
        UNBOND_REASON_REMOTE_DEVICE_DOWN -> "Can't reach $name. Make sure it's on, in pairing mode and close to the TV."
        UNBOND_REASON_AUTH_TIMEOUT, UNBOND_REASON_REMOTE_AUTH_CANCELED ->
            "Pairing timed out on $name. Put it in pairing mode and try again."
        else -> "Make sure $name is in pairing mode and close to the TV, then try again."
    }

    private fun enableBluetoothPrivileged(enable: Boolean) {
        val methodName = if (enable) "enable" else "disable"
        runCatching {
            BluetoothAdapter::class.java.getMethod(methodName).invoke(adapter)
        }
    }

    private fun createBondLePrivileged(device: BluetoothDevice): Boolean =
        runCatching {
            val m = BluetoothDevice::class.java.getMethod("createBond", Int::class.javaPrimitiveType)
            m.invoke(device, BluetoothDevice.TRANSPORT_LE) as? Boolean ?: false
        }.getOrElse { device.createBond() }

    private fun removeBondPrivileged(device: BluetoothDevice): Boolean =
        runCatching {
            BluetoothDevice::class.java.getMethod("removeBond").invoke(device) as? Boolean ?: false
        }.getOrDefault(false)

    private fun cancelBondProcessPrivileged(device: BluetoothDevice) {
        runCatching {
            BluetoothDevice::class.java.getMethod("cancelBondProcess").invoke(device)
        }
    }

    private fun allowAndConnectProxy(profile: Int, proxy: BluetoothProfile?, device: BluetoothDevice) {
        if (proxy == null) return
        safeProxyCall(profile) {
            setConnectionPolicyPrivileged(proxy, device, CONNECTION_POLICY_ALLOWED)
            proxy.javaClass.getMethod("connect", BluetoothDevice::class.java).invoke(proxy, device)
        }
    }

    private fun disconnectProxyOnly(profile: Int, proxy: BluetoothProfile?, device: BluetoothDevice) {
        if (proxy == null) return
        safeProxyCall(profile) {
            proxy.javaClass.getMethod("disconnect", BluetoothDevice::class.java).invoke(proxy, device)
        }
    }

    private fun setConnectionPolicyPrivileged(proxy: BluetoothProfile?, device: BluetoothDevice, policy: Int) {
        if (proxy == null) return
        runCatching {
            val m = proxy.javaClass.getMethod("setConnectionPolicy", BluetoothDevice::class.java, Int::class.javaPrimitiveType)
            m.invoke(proxy, device, policy)
        }
    }

    private fun getBatteryLevelPrivileged(device: BluetoothDevice): Int? =
        runCatching {
            val level = BluetoothDevice::class.java.getMethod("getBatteryLevel").invoke(device) as? Int ?: -1
            if (level in 0..100) level else null
        }.getOrNull()

    // endregion

    companion object {
        private const val TAG = "FranklinBluetooth"
        private const val PROFILE_HID_HOST = 4
        private const val PROFILE_LE_AUDIO = 22
        private const val ACTIVE_DEVICE_AUDIO = 0
        private const val CONNECTION_POLICY_ALLOWED = 100
        private const val FEATURE_SUPPORTED = 1
        private const val FEATURE_ENABLED = 1

        private const val ACTION_HID_CONNECTION_STATE_CHANGED =
            "android.bluetooth.input.profile.action.CONNECTION_STATE_CHANGED"
        private const val ACTION_A2DP_CONNECTION_STATE_CHANGED =
            "android.bluetooth.a2dp.profile.action.CONNECTION_STATE_CHANGED"
        private const val ACTION_A2DP_ACTIVE_DEVICE_CHANGED =
            "android.bluetooth.a2dp.profile.action.ACTIVE_DEVICE_CHANGED"
        private const val ACTION_A2DP_CODEC_CONFIG_CHANGED =
            "android.bluetooth.a2dp.profile.action.CODEC_CONFIG_CHANGED"
        private const val ACTION_HEADSET_CONNECTION_STATE_CHANGED =
            "android.bluetooth.headset.profile.action.CONNECTION_STATE_CHANGED"
        private const val ACTION_LE_AUDIO_CONNECTION_STATE_CHANGED =
            "android.bluetooth.action.LE_AUDIO_CONNECTION_STATE_CHANGED"
        private const val ACTION_LE_AUDIO_ACTIVE_DEVICE_CHANGED =
            "android.bluetooth.action.LE_AUDIO_ACTIVE_DEVICE_CHANGED"
        private const val ACTION_BATTERY_LEVEL_CHANGED =
            "android.bluetooth.device.action.BATTERY_LEVEL_CHANGED"
        private const val EXTRA_BATTERY_LEVEL =
            "android.bluetooth.device.extra.BATTERY_LEVEL"

        private val HOGP_SERVICE_UUID = ParcelUuid.fromString("00001812-0000-1000-8000-00805f9b34fb")
        private const val UUID_PREFIX_HID = "00001124"
        private const val UUID_PREFIX_HOGP = "00001812"
        private const val UUID_PREFIX_A2DP_SINK = "0000110b"
        private const val UUID_PREFIX_HFP = "0000111e"
        private const val UUID_PREFIX_HSP = "00001108"
        private const val UUID_PREFIX_LE_AUDIO = "0000184e"
        private const val UUID_PREFIX_LE_AUDIO_BAP = "00001853"

        private const val VARIANT_PIN = 0
        private const val VARIANT_PASSKEY = 1
        private const val VARIANT_PASSKEY_CONFIRMATION = 2
        private const val VARIANT_CONSENT = 3
        private const val VARIANT_DISPLAY_PASSKEY = 4
        private const val VARIANT_DISPLAY_PIN = 5
        private const val DEFAULT_LEGACY_PIN = "0000"

        private val USABLE_LE_SERVICE_PREFIXES = listOf("00001812", "00001850", "0000184e", "00001853")

        private val TV_AUDIO_CLASSES = setOf(
            BluetoothClass.Device.AUDIO_VIDEO_UNCATEGORIZED,
            BluetoothClass.Device.AUDIO_VIDEO_WEARABLE_HEADSET,
            BluetoothClass.Device.AUDIO_VIDEO_HEADPHONES,
            BluetoothClass.Device.AUDIO_VIDEO_LOUDSPEAKER,
            BluetoothClass.Device.AUDIO_VIDEO_PORTABLE_AUDIO,
            BluetoothClass.Device.AUDIO_VIDEO_HIFI_AUDIO,
            BluetoothClass.Device.AUDIO_VIDEO_VIDEO_DISPLAY_AND_LOUDSPEAKER,
            BluetoothClass.Device.AUDIO_VIDEO_HANDSFREE,
            BluetoothClass.Device.AUDIO_VIDEO_SET_TOP_BOX,
            1036,
        )

        private const val TV_INPUT_MINOR_MASK = 0x80 or 0x04 or 0x08 or 0x40 or 0x0C

        private const val JIO_REMOTE_NAME = "JIO BLE Remote"
        private val JIO_RCU_OUIS = setOf(
            "54:A9:C8",
            "60:74:B1",
            "D4:B8:FF",
            "18:46:44",
            "00:E0:46",
        )

        private const val SCAN_REFRESH_COALESCE_MS = 250L
        private const val HID_CONNECT_DELAY_MS = 250L
        private const val SDP_TIMEOUT_MS = 1400L
        private const val STALE_BOND_RETRY_DELAY_MS = 1800L
        private const val BOND_TIMEOUT_MS = 60_000L
        private const val LE_LOW_LATENCY_WINDOW_MS = 10_000L
        private const val LE_AUTOPAIR_LOW_LATENCY_WINDOW_MS = 12_000L
        private const val SCAN_WINDOW_MS = 30_000L
        private const val STALE_NEARBY_MS = 35_000L
        private const val CONNECT_INDICATOR_TIMEOUT_MS = 15_000L
        private const val CONNECT_ERROR_CLEAR_MS = 8_000L
        private const val DROPPED_MESSAGE_CLEAR_MS = 10_000L
        private const val DISCOVERABLE_REASSERT_COOLDOWN_MS = 1_500L
        private const val CODEC_DEBOUNCE_MS = 2_000L
        private const val ACTION_ALIAS_CHANGED = "android.bluetooth.device.action.ALIAS_CHANGED"
        private const val EXTRA_UNBOND_REASON = "android.bluetooth.device.extra.REASON"
        private const val UNBOND_REASON_AUTH_FAILED = 1
        private const val UNBOND_REASON_AUTH_REJECTED = 2
        private const val UNBOND_REASON_REMOTE_DEVICE_DOWN = 4
        private const val UNBOND_REASON_AUTH_TIMEOUT = 6
        private const val UNBOND_REASON_REMOTE_AUTH_CANCELED = 8
        private const val MAX_SCAN_INIT_RETRIES = 6
        private const val MAX_CLASSIC_SCAN_CYCLES = 3

        fun isJioRemote(name: String?, address: String?): Boolean {
            val trimmed = name?.trim().orEmpty()
            if (trimmed.equals(JIO_REMOTE_NAME, ignoreCase = true) ||
                trimmed.uppercase(Locale.US).startsWith("JIO")
            ) {
                return true
            }
            if (!address.isNullOrBlank() && address.length >= 8) {
                return JIO_RCU_OUIS.contains(address.substring(0, 8).uppercase(Locale.US))
            }
            return false
        }
    }
}

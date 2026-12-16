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
import android.os.Handler
import android.os.Looper
import android.os.ParcelUuid
import android.util.Log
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
)

data class PairingConfirmationPrompt(
    val deviceAddress: String,
    val deviceName: String,
    val passkey: String?,
    val variant: Int,
)

data class BluetoothUiState(
    val isBluetoothAvailable: Boolean = true,
    val isBluetoothEnabled: Boolean = false,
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
 * Follows stock AOSP TvSettings (`BluetoothDevicePairer`, `BluetoothA2dpConnector`,
 * `BluetoothLeAudioConnector`, `AccessoryUtils`) edge-case handling:
 * - Stable first-seen list ordering with coalesced scan updates (never re-sorts on RSSI ticks).
 * - Filters non-connectable BLE beacon noise; preserves active device visibility through
 *   Pairing -> Connecting -> Connected until the UI acknowledges completion.
 * - Selects proper bond transport (`TRANSPORT_LE` for pure BLE / HOGP remotes; `TRANSPORT_AUTO`
 *   for Classic & Dual-mode audio headphones/speakers/gamepads).
 * - Fetches SDP UUIDs (`fetchUuidsWithSdp()` + `ACTION_UUID` with timeout fallback) before
 *   connecting matching profiles (`HID_HOST`, `A2DP`, `HEADSET`, `LE_AUDIO`), and activates
 *   connected audio sinks via `BluetoothAdapter.setActiveDevice(..., ACTIVE_DEVICE_AUDIO)`.
 */
@SuppressLint("MissingPermission")
class FranklinBluetoothController(
    context: Context,
    private val autoPairJioRemote: Boolean = false,
    private val hogpOnlyScan: Boolean = false,
) {
    private val appContext = context.applicationContext
    private val handler = Handler(Looper.getMainLooper())
    private val adapter: BluetoothAdapter? =
        appContext.getSystemService(BluetoothManager::class.java)?.adapter

    private val _state = MutableStateFlow(
        BluetoothUiState(
            isBluetoothAvailable = adapter != null,
            isBluetoothEnabled = adapter?.isEnabled == true,
            adapterName = runCatching { adapter?.name }.getOrNull() ?: "Franklin TV",
        )
    )
    val state: StateFlow<BluetoothUiState> = _state.asStateFlow()

    // Discovery tracking: insertion order is pinned in [nearbyOrder] so D-pad rows never jump.
    private val discoveredMap = LinkedHashMap<String, BluetoothDevice>()
    private val discoveredNames = HashMap<String, String>()
    private val discoveredRssi = HashMap<String, Int>()
    private val discoveredBle = HashSet<String>()
    private val discoveredClassic = HashSet<String>()
    /** Class of device from the inquiry result; the stack can drop it again (e.g. after Forget). */
    private val discoveredClass = HashMap<String, BluetoothClass>()
    /** Addresses whose BLE advertisement lists a service the TV can use (HOGP / LE Audio). */
    private val discoveredUsableLe = HashSet<String>()
    private val nearbyOrder = LinkedHashMap<String, Int>()
    private val batteryLevels = HashMap<String, Int>()
    private val connectingAddresses = HashSet<String>()

    private var hidProxy: BluetoothProfile? = null
    private var a2dpProxy: BluetoothProfile? = null
    private var headsetProxy: BluetoothProfile? = null
    private var leAudioProxy: BluetoothProfile? = null
    private var leScanner: BluetoothLeScanner? = null

    private var targetDevice: BluetoothDevice? = null
    private var targetName: String? = null
    private var pendingSdpAddress: String? = null
    private var isLeScanning = false
    private var receiversRegistered = false
    private var waitingUnbondBeforePair = false
    private var retriedStaleBond = false
    private var autoPairTriggered = false
    private var scanInitRetries = 0
    private var classicScanCycles = 0
    private var scanRefreshScheduled = false
    private var destroyed = false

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

    /**
     * Every delayed scan restart goes through this one runnable so a successful connection can
     * cancel all of them (prevents stale restarts from overwriting PairingPhase.Connected).
     */
    private val restartScan = Runnable {
        if (!destroyed && _state.value.phase != PairingPhase.Connected && targetDevice == null) {
            startScan()
        }
    }

    /**
     * Ends a pairing scan after its window. Stock TvSettings keeps discovering while its pairing
     * screen is open; here the scan is bounded so a connected Bluetooth speaker doesn't stutter
     * (inquiry shares the radio with A2DP), and "Scan again" starts another window.
     */
    private val scanWindowRunnable = Runnable {
        if (!destroyed && _state.value.phase == PairingPhase.Scanning && targetDevice == null) {
            stopScanning()
        }
    }

    private val restartClassicDiscovery = Runnable {
        if (destroyed || hogpOnlyScan || _state.value.phase != PairingPhase.Scanning || targetDevice != null) {
            return@Runnable
        }
        val bt = adapter ?: return@Runnable
        if (bt.isEnabled && !bt.isDiscovering && classicScanCycles < MAX_CLASSIC_SCAN_CYCLES) {
            classicScanCycles++
            runCatching { bt.startDiscovery() }
        }
    }

    /** The target (or, while auto-pairing, the bundled remote) is connected: settle on Connected. */
    private fun markConnected(device: BluetoothDevice, name: String) {
        handler.removeCallbacks(bondTimeoutRunnable)
        handler.removeCallbacks(sdpFallbackRunnable)
        handler.removeCallbacks(restartScan)
        handler.removeCallbacks(restartClassicDiscovery)
        pendingSdpAddress = null
        connectingAddresses.remove(device.address)
        stopScan()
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
        connectingAddresses.remove(timedOut.address)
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
            if (destroyed) return
            when (profile) {
                PROFILE_HID_HOST -> {
                    hidProxy = proxy
                    Log.i(TAG, "HID_HOST proxy connected")
                    if (autoPairJioRemote && targetDevice == null) {
                        val existingJio = proxy.connectedDevices.firstOrNull {
                            isJioRemote(safeName(it), it.address)
                        }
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

        override fun onServiceDisconnected(profile: Int) {
            when (profile) {
                PROFILE_HID_HOST -> hidProxy = null
                BluetoothProfile.A2DP -> a2dpProxy = null
                BluetoothProfile.HEADSET -> headsetProxy = null
                PROFILE_LE_AUDIO -> leAudioProxy = null
            }
            refreshDeviceLists()
        }
    }

    private val leScanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult?) {
            if (destroyed || result == null) return
            val device = result.device ?: return
            val addr = device.address ?: return
            if (device.bondState == BluetoothDevice.BOND_BONDING) return

            val recordName = result.scanRecord?.deviceName?.trim().orEmpty()
            val rawName = safeName(device).ifBlank { recordName }
            val isJio = isJioRemote(rawName, addr)

            // Drop non-connectable BLE beacons (Apple Continuity, Fast Pair spam, trackers).
            if (!result.isConnectable && !isJio) return
            if (!hogpOnlyScan && rawName.isBlank() && !isJio) return

            val isNew = !discoveredMap.containsKey(addr)
            discoveredMap[addr] = device
            discoveredRssi[addr] = result.rssi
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
                pairDevice(addr, fromActiveAdv = true)
            }
        }

        override fun onScanFailed(errorCode: Int) {
            Log.e(TAG, "BLE scan failed: $errorCode")
            isLeScanning = false
            if (errorCode == SCAN_FAILED_ALREADY_STARTED) {
                isLeScanning = true
                return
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

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent?) {
            if (destroyed || intent?.action == null) return
            when (intent.action) {
                BluetoothAdapter.ACTION_STATE_CHANGED -> {
                    val btState = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR)
                    if (btState == BluetoothAdapter.STATE_TURNING_ON || btState == BluetoothAdapter.STATE_TURNING_OFF) {
                        // SettingsLib ignores profile changes while turning off; the UI only
                        // shows the transition on the toggle.
                        _state.update { it.copy(isAdapterChanging = true) }
                        if (btState == BluetoothAdapter.STATE_TURNING_OFF) stopScan()
                        return
                    }
                    val enabled = btState == BluetoothAdapter.STATE_ON
                    _state.update {
                        it.copy(
                            isBluetoothEnabled = enabled,
                            isAdapterChanging = false,
                            adapterName = if (enabled) runCatching { adapter?.name }.getOrNull() ?: it.adapterName else it.adapterName,
                        )
                    }
                    if (!enabled && !autoPairJioRemote) {
                        // A pairing can't survive the adapter going off: end it cleanly.
                        handler.removeCallbacks(bondTimeoutRunnable)
                        handler.removeCallbacks(sdpFallbackRunnable)
                        handler.removeCallbacks(scanWindowRunnable)
                        targetDevice = null
                        targetName = null
                        pendingSdpAddress = null
                        waitingUnbondBeforePair = false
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
                        refreshDeviceLists()
                        if (autoPairJioRemote) {
                            handler.postDelayed(restartScan, 400L)
                        }
                    } else {
                        stopScan()
                        connectingAddresses.clear()
                        refreshDeviceLists()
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
                    val isJio = isJioRemote(resolvedName(device), device.address)

                    if (isTarget && isJio && autoPairJioRemote) {
                        runCatching { device.setPairingConfirmation(true) }
                        if (isOrderedBroadcast) abortBroadcast()
                    } else if (isTarget) {
                        if (isOrderedBroadcast) abortBroadcast()
                        // Stock Android TV: a pairing the user started from system Settings
                        // needs no second "Pair?" question for consent / numeric-comparison
                        // pairing; the accessory has no screen to compare a code on anyway.
                        if (variant == VARIANT_CONSENT || variant == VARIANT_PASSKEY_CONFIRMATION) {
                            val confirmed = runCatching { device.setPairingConfirmation(true) }
                                .getOrDefault(false)
                            if (confirmed) return
                            Log.w(TAG, "Auto-confirm failed for ${device.address}, asking the user")
                        }
                        // The keyboard variants only show a code to type on the accessory; the TV
                        // side answers straight away, as stock does.
                        when (variant) {
                            VARIANT_DISPLAY_PASSKEY -> runCatching { device.setPairingConfirmation(true) }
                            VARIANT_DISPLAY_PIN -> passkeyInt.takeIf { it != BluetoothDevice.ERROR }?.let {
                                runCatching { device.setPin(String.format(Locale.US, "%04d", it).toByteArray()) }
                            }
                        }
                        // The user may take a while to read or type: the pairing timeout must not
                        // fire while the prompt is on screen. It restarts when they answer.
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
                    }
                }

                BluetoothDevice.ACTION_BOND_STATE_CHANGED -> {
                    val device = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                        ?: return
                    val bondState = intent.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, BluetoothDevice.BOND_NONE)
                    val prevState = intent.getIntExtra(BluetoothDevice.EXTRA_PREVIOUS_BOND_STATE, BluetoothDevice.BOND_NONE)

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
                            // HOGP remotes can establish HID before the bond broadcast arrives.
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
                    val isAudioAction = intent.action == ACTION_A2DP_CONNECTION_STATE_CHANGED ||
                        intent.action == ACTION_LE_AUDIO_CONNECTION_STATE_CHANGED

                    if (connState == BluetoothProfile.STATE_CONNECTED || connState == BluetoothProfile.STATE_DISCONNECTED) {
                        connectingAddresses.remove(device.address)
                    }

                    val matchesTarget = targetDevice?.address == device.address
                    val isJio = isJioRemote(resolvedName(device), device.address)

                    if (connState == BluetoothProfile.STATE_CONNECTED) {
                        if (isAudioAction) {
                            // Make newly connected A2DP / LE Audio sink the active audio device.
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
    }

    fun start(autoScan: Boolean = true) {
        registerReceivers()
        if (adapter == null) {
            _state.update {
                it.copy(
                    isBluetoothAvailable = false,
                    phase = PairingPhase.Error,
                    statusDetail = "Bluetooth hardware unavailable.",
                )
            }
            return
        }
        if (!adapter.isEnabled) {
            _state.update { it.copy(isBluetoothEnabled = false, phase = PairingPhase.EnablingBluetooth) }
            if (autoPairJioRemote) {
                enableBluetoothPrivileged(true)
            }
            return
        }
        _state.update { it.copy(isBluetoothEnabled = true) }
        bindProxies()
        refreshDeviceLists()
        if (autoScan) {
            startScan()
        }
    }

    fun setBluetoothEnabled(enabled: Boolean) {
        if (adapter == null) return
        enableBluetoothPrivileged(enabled)
        if (!enabled) {
            stopScan()
        }
    }

    fun startScan() {
        if (destroyed || adapter == null || !adapter.isEnabled) return
        stopScan()
        handler.removeCallbacks(scanRefreshRunnable)
        handler.removeCallbacks(restartClassicDiscovery)
        scanRefreshScheduled = false
        classicScanCycles = 0

        discoveredMap.clear()
        discoveredNames.clear()
        discoveredRssi.clear()
        discoveredBle.clear()
        discoveredClassic.clear()
        discoveredClass.clear()
        discoveredUsableLe.clear()
        nearbyOrder.clear()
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

        val bt = adapter ?: return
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
        handler.removeCallbacks(scanWindowRunnable)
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

    /** The user stopped the scan (or it ran its window): found devices stay listed. */
    fun stopScanning() {
        stopScan()
        _state.update {
            if (it.phase == PairingPhase.Scanning || it.phase == PairingPhase.EnablingBluetooth) {
                it.copy(phase = PairingPhase.Idle)
            } else it
        }
    }

    /** "Close" on Couldn't pair: SettingsLib/TvSettings restart discovery after a failure. */
    fun dismissPairingError() {
        _state.update {
            it.copy(
                failedDeviceAddress = null,
                failedDeviceName = null,
                statusDetail = null,
                phase = if (it.phase == PairingPhase.Error) PairingPhase.Idle else it.phase,
            )
        }
        startScan()
    }

    /**
     * Sets the name this TV shows for a paired accessory (stock Rename: ignored when empty or
     * unchanged). The accessory keeps its own name; ALIAS_CHANGED refreshes the lists.
     */
    fun renameDevice(address: String, alias: String) {
        val clean = alias.trim()
        if (clean.isEmpty()) return
        val device = runCatching { adapter?.getRemoteDevice(address) }.getOrNull() ?: return
        if (clean == resolvedName(device)) return
        runCatching { device.setAlias(clean) }
            .onFailure { Log.w(TAG, "setAlias failed for $address", it) }
        handler.postDelayed({ if (!destroyed) refreshDeviceLists() }, 300L)
    }

    /**
     * Called by Settings after showing the brief "Connected" confirmation and transitioning
     * back to the Paired Accessories view, so future pairing sessions start from a clean Idle state.
     */
    fun acknowledgeConnected() {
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

    fun pairDevice(address: String, fromActiveAdv: Boolean = true) {
        val bt = adapter ?: return
        if (destroyed) return
        val device = discoveredMap[address]
            ?: runCatching { bt.getRemoteDevice(address) }.getOrNull()
            ?: return
        val name = resolvedName(device).ifBlank {
            if (isJioRemote("", address)) JIO_REMOTE_NAME else address
        }

        stopScan()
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
            // Only clear stale bonds automatically for Jio BLE HOGP remotes re-advertising in pairing mode.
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
        val prompt = _state.value.confirmationPrompt ?: return
        val device = runCatching { adapter?.getRemoteDevice(prompt.deviceAddress) }.getOrNull()
        val proceed = accept && prompt.variant != VARIANT_PASSKEY
        if (device != null) {
            if (proceed) {
                when (prompt.variant) {
                    // Legacy PIN accessories: the TV has no PIN pad here; 0000 is the default PIN
                    // of practically every such accessory.
                    VARIANT_PIN -> runCatching { device.setPin(DEFAULT_LEGACY_PIN.toByteArray()) }
                    // Already answered when the code was shown; the keyboard finishes it.
                    VARIANT_DISPLAY_PASSKEY, VARIANT_DISPLAY_PIN -> Unit
                    else -> runCatching { device.setPairingConfirmation(true) }
                }
            } else {
                if (prompt.variant != VARIANT_DISPLAY_PASSKEY && prompt.variant != VARIANT_DISPLAY_PIN) {
                    runCatching { device.setPairingConfirmation(false) }
                }
                runCatching { cancelBondProcessPrivileged(device) }
            }
        }
        _state.update { it.copy(confirmationPrompt = null) }
        if (proceed) {
            handler.removeCallbacks(bondTimeoutRunnable)
            handler.postDelayed(bondTimeoutRunnable, BOND_TIMEOUT_MS)
        } else {
            cancelPairing()
        }
    }

    fun cancelPairing(resumeScan: Boolean = true) {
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
            startScan()
        } else {
            stopScan()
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
        val device = runCatching { adapter?.getRemoteDevice(address) }.getOrNull() ?: return
        stopScan()
        connectingAddresses.add(address)
        refreshDeviceLists()
        connectProfiles(device)
        handler.postDelayed({
            if (connectingAddresses.remove(address) && !destroyed) {
                refreshDeviceLists()
            }
        }, CONNECT_INDICATOR_TIMEOUT_MS)
    }

    fun disconnectDevice(address: String) {
        val device = runCatching { adapter?.getRemoteDevice(address) }.getOrNull() ?: return
        connectingAddresses.remove(address)
        disconnectProxyPrivileged(hidProxy, device)
        disconnectProxyPrivileged(a2dpProxy, device)
        disconnectProxyPrivileged(headsetProxy, device)
        disconnectProxyPrivileged(leAudioProxy, device)
        handler.postDelayed({ if (!destroyed) refreshDeviceLists() }, 500L)
    }

    fun forgetDevice(address: String) {
        val device = runCatching { adapter?.getRemoteDevice(address) }.getOrNull() ?: return
        connectingAddresses.remove(address)
        disconnectProxyPrivileged(hidProxy, device)
        disconnectProxyPrivileged(a2dpProxy, device)
        disconnectProxyPrivileged(headsetProxy, device)
        disconnectProxyPrivileged(leAudioProxy, device)
        removeBondPrivileged(device)
        handler.postDelayed({ if (!destroyed) refreshDeviceLists() }, 500L)
    }

    /** Activates a connected Bluetooth A2DP / LE Audio accessory as the system audio device. */
    fun setActiveAudioDevice(address: String): Boolean {
        val device = runCatching { adapter?.getRemoteDevice(address) }.getOrNull() ?: return false
        val ok = activateIfAudio(device)
        handler.postDelayed({ if (!destroyed) refreshDeviceLists() }, 250L)
        return ok
    }

    /** Deactivates Bluetooth audio routing (keeps the device connected so HDMI/TV can play). */
    fun clearActiveAudioDevice(): Boolean {
        val bt = adapter ?: return false
        val ok = runCatching {
            val m = BluetoothAdapter::class.java.getMethod("removeActiveDevice", Int::class.javaPrimitiveType)
            m.invoke(bt, ACTIVE_DEVICE_AUDIO) as? Boolean ?: false
        }.getOrDefault(false)
        handler.postDelayed({ if (!destroyed) refreshDeviceLists() }, 250L)
        return ok
    }

    /** Currently connected Bluetooth A2DP or LE Audio devices (even if not currently active). */
    fun connectedAudioDevices(): List<BluetoothDevice> {
        val out = LinkedHashMap<String, BluetoothDevice>()
        runCatching { a2dpProxy?.connectedDevices.orEmpty() }.getOrDefault(emptyList())
            .forEach { out[it.address] = it }
        runCatching { leAudioProxy?.connectedDevices.orEmpty() }.getOrDefault(emptyList())
            .forEach { out[it.address] = it }
        return out.values.toList()
    }

    fun destroy() {
        destroyed = true
        handler.removeCallbacksAndMessages(null)
        stopScan()
        if (receiversRegistered) {
            runCatching { appContext.unregisterReceiver(receiver) }
            receiversRegistered = false
        }
        hidProxy?.let { adapter?.closeProfileProxy(PROFILE_HID_HOST, it) }
        a2dpProxy?.let { adapter?.closeProfileProxy(BluetoothProfile.A2DP, it) }
        headsetProxy?.let { adapter?.closeProfileProxy(BluetoothProfile.HEADSET, it) }
        leAudioProxy?.let { adapter?.closeProfileProxy(PROFILE_LE_AUDIO, it) }
        hidProxy = null
        a2dpProxy = null
        headsetProxy = null
        leAudioProxy = null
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
        // Never overwrite a fuller name with a shorter truncated BLE advertisement name.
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
            addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
            addAction(BluetoothDevice.ACTION_FOUND)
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
            addAction(ACTION_HEADSET_CONNECTION_STATE_CHANGED)
            addAction(ACTION_LE_AUDIO_CONNECTION_STATE_CHANGED)
            addAction(ACTION_LE_AUDIO_ACTIVE_DEVICE_CHANGED)
            addAction(ACTION_BATTERY_LEVEL_CHANGED)
            priority = IntentFilter.SYSTEM_HIGH_PRIORITY
        }
        appContext.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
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
        val isAudioClass = device.bluetoothClass?.majorDeviceClass == BluetoothClass.Device.Major.AUDIO_VIDEO
        // Stock AOSP rule: only force TRANSPORT_LE for pure BLE devices / HOGP remotes.
        // Dual-mode headphones, speakers & controllers MUST use TRANSPORT_AUTO (createBond()).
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

    /**
     * Stock TvSettings pattern: fetch SDP UUIDs after bonding so A2DP/LE Audio/HID profile
     * selection knows exact remote capabilities, with a short fallback timer if SDP is silent.
     */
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

    private fun connectProfiles(device: BluetoothDevice) {
        if (destroyed) return
        if (isConnected(device)) {
            activateIfAudio(device)
            if (targetDevice?.address == device.address) {
                markConnected(device, targetName ?: resolvedName(device))
            } else {
                connectingAddresses.remove(device.address)
                refreshDeviceLists()
            }
            return
        }

        val uuids = runCatching { device.uuids?.map { it.uuid.toString().lowercase(Locale.US) }.orEmpty() }
            .getOrDefault(emptyList())
        val hasUuids = uuids.isNotEmpty()
        val major = device.bluetoothClass?.majorDeviceClass
        val isJio = isJioRemote(resolvedName(device), device.address)

        val wantsHid = isJio ||
            major == BluetoothClass.Device.Major.PERIPHERAL ||
            uuids.any { it.startsWith(UUID_PREFIX_HID) || it.startsWith(UUID_PREFIX_HOGP) } ||
            !hasUuids
        val wantsA2dp = !isJio && (
            major == BluetoothClass.Device.Major.AUDIO_VIDEO ||
                uuids.any { it.startsWith(UUID_PREFIX_A2DP_SINK) } ||
                !hasUuids
            )
        val wantsHeadset = !isJio && uuids.any { it.startsWith(UUID_PREFIX_HFP) || it.startsWith(UUID_PREFIX_HSP) }
        val wantsLeAudio = !isJio && (
            uuids.any { it.startsWith(UUID_PREFIX_LE_AUDIO) || it.startsWith(UUID_PREFIX_LE_AUDIO_BAP) } ||
                (!hasUuids && device.type == BluetoothDevice.DEVICE_TYPE_LE)
            )

        if (wantsHid) allowAndConnectProxy(hidProxy, device)
        if (wantsA2dp) allowAndConnectProxy(a2dpProxy, device)
        if (wantsHeadset) allowAndConnectProxy(headsetProxy, device)
        if (wantsLeAudio) allowAndConnectProxy(leAudioProxy, device)
    }

    private fun activateIfAudio(device: BluetoothDevice): Boolean {
        val bt = adapter ?: return false
        val isA2dp = runCatching { a2dpProxy?.getConnectionState(device) == BluetoothProfile.STATE_CONNECTED }.getOrDefault(false)
        val isLeAudio = runCatching { leAudioProxy?.getConnectionState(device) == BluetoothProfile.STATE_CONNECTED }.getOrDefault(false)
        if (!isA2dp && !isLeAudio && !isAudioCapable(device)) return false

        val setOnAdapter = runCatching {
            val m = BluetoothAdapter::class.java.getMethod(
                "setActiveDevice",
                BluetoothDevice::class.java,
                Int::class.javaPrimitiveType,
            )
            m.invoke(bt, device, ACTIVE_DEVICE_AUDIO) as? Boolean ?: false
        }.getOrDefault(false)
        if (setOnAdapter) return true

        val proxy = if (isLeAudio) leAudioProxy else a2dpProxy
        return runCatching {
            proxy?.javaClass?.getMethod("setActiveDevice", BluetoothDevice::class.java)
                ?.invoke(proxy, device) as? Boolean ?: false
        }.getOrDefault(false)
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
        val hidConn = runCatching { hidProxy?.getConnectionState(device) == BluetoothProfile.STATE_CONNECTED }.getOrDefault(false)
        val a2dpConn = runCatching { a2dpProxy?.getConnectionState(device) == BluetoothProfile.STATE_CONNECTED }.getOrDefault(false)
        val hfpConn = runCatching { headsetProxy?.getConnectionState(device) == BluetoothProfile.STATE_CONNECTED }.getOrDefault(false)
        val leConn = runCatching { leAudioProxy?.getConnectionState(device) == BluetoothProfile.STATE_CONNECTED }.getOrDefault(false)
        return hidConn || a2dpConn || hfpConn || leConn
    }

    private fun isAudioCapable(device: BluetoothDevice): Boolean {
        if (runCatching { a2dpProxy?.getConnectionState(device) == BluetoothProfile.STATE_CONNECTED }.getOrDefault(false)) return true
        if (runCatching { leAudioProxy?.getConnectionState(device) == BluetoothProfile.STATE_CONNECTED }.getOrDefault(false)) return true
        if (device.bluetoothClass?.majorDeviceClass == BluetoothClass.Device.Major.AUDIO_VIDEO) return true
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

        val paired = bondedSet.map { dev ->
            val name = resolvedName(dev).ifBlank { dev.address }
            val jio = isJioRemote(name, dev.address)
            val connected = isConnected(dev)
            val audioCapable = !jio && isAudioCapable(dev)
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
                // Strictly preserve first-seen order so D-pad rows NEVER jump while scanning.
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
        if ("speaker" in lower || "soundbar" in lower || "boombox" in lower || "homepod" in lower) {
            return AccessoryCategory.Speaker
        }
        if ("airpods" in lower || "buds" in lower || "headphone" in lower || "earbud" in lower || "wh-1000" in lower || "wf-1000" in lower) {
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

    /** The stack's class of device, or the one seen at inquiry when the stack has none. */
    private fun effectiveClass(dev: BluetoothDevice): BluetoothClass? {
        val live = runCatching { dev.bluetoothClass }.getOrNull()
        val liveMajor = live?.majorDeviceClass
        if (live != null && liveMajor != BluetoothClass.Device.Major.UNCATEGORIZED && live.deviceClass != 0) {
            return live
        }
        return discoveredClass[dev.address] ?: live
    }

    /**
     * Nearby-list filter, after AOSP TvSettings `A2dpDeviceCriteria` / `InputDeviceCriteria`: show
     * only what a TV can use (audio sinks and input peripherals), plus BLE accessories that
     * advertise HID-over-GATT or LE Audio. Phones, watches, PCs and the extra uncategorized
     * addresses that smart speakers (e.g. an Echo's Alexa/BLE side) advertise next to their real
     * audio address are left out, so each accessory appears once and under its real type.
     */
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

    /** The alias (the user's rename, else the device name), as SettingsLib's getName(). */
    private fun safeName(device: BluetoothDevice): String =
        runCatching { device.alias.orEmpty().trim().trimEnd('\u0000') }.getOrDefault("")
            .ifBlank { runCatching { device.name.orEmpty().trim().trimEnd('\u0000') }.getOrDefault("") }

    /** SettingsLib BluetoothEventManager's bond-failure messages, worded for a TV. */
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

    private fun allowAndConnectProxy(proxy: BluetoothProfile?, device: BluetoothDevice) {
        if (proxy == null) return
        setConnectionPolicyPrivileged(proxy, device, CONNECTION_POLICY_ALLOWED)
        // setConnectionPolicy(ALLOWED) can be a no-op if already ALLOWED; also call connect(device).
        runCatching {
            proxy.javaClass.getMethod("connect", BluetoothDevice::class.java).invoke(proxy, device)
        }
    }

    private fun disconnectProxyPrivileged(proxy: BluetoothProfile?, device: BluetoothDevice) {
        if (proxy == null) return
        val disconnected = runCatching {
            proxy.javaClass.getMethod("disconnect", BluetoothDevice::class.java).invoke(proxy, device) as? Boolean ?: false
        }.getOrDefault(false)
        if (!disconnected) {
            setConnectionPolicyPrivileged(proxy, device, CONNECTION_POLICY_FORBIDDEN)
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

    companion object {
        private const val TAG = "FranklinBluetooth"
        private const val PROFILE_HID_HOST = 4
        private const val PROFILE_LE_AUDIO = 22
        private const val ACTIVE_DEVICE_AUDIO = 0
        private const val CONNECTION_POLICY_FORBIDDEN = 0
        private const val CONNECTION_POLICY_ALLOWED = 100

        private const val ACTION_HID_CONNECTION_STATE_CHANGED =
            "android.bluetooth.input.profile.action.CONNECTION_STATE_CHANGED"
        private const val ACTION_A2DP_CONNECTION_STATE_CHANGED =
            "android.bluetooth.a2dp.profile.action.CONNECTION_STATE_CHANGED"
        private const val ACTION_A2DP_ACTIVE_DEVICE_CHANGED =
            "android.bluetooth.a2dp.profile.action.ACTIVE_DEVICE_CHANGED"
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

        // BluetoothDevice.PAIRING_VARIANT_* values.
        private const val VARIANT_PIN = 0
        private const val VARIANT_PASSKEY = 1
        private const val VARIANT_PASSKEY_CONFIRMATION = 2
        private const val VARIANT_CONSENT = 3
        private const val VARIANT_DISPLAY_PASSKEY = 4
        private const val VARIANT_DISPLAY_PIN = 5
        private const val DEFAULT_LEGACY_PIN = "0000"

        /** BLE services a TV can use: HID over GATT, LE Audio (PACS, BAP/ASCS, CAP). */
        private val USABLE_LE_SERVICE_PREFIXES = listOf("00001812", "00001850", "0000184e", "00001853")

        /** AOSP TvSettings `A2dpDeviceCriteria` audio classes. */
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
            1036, // AUDIO_VIDEO_RESERVED, as in AOSP
        )

        /** AOSP TvSettings `InputDeviceCriteria`: pointing, joystick, gamepad, keyboard, remote. */
        private const val TV_INPUT_MINOR_MASK = 0x80 or 0x04 or 0x08 or 0x40 or 0x0C

        private const val JIO_REMOTE_NAME = "JIO BLE Remote"
        private val JIO_RCU_OUIS = setOf(
            "54:A9:C8",
            "60:74:B1",
            "D4:B8:FF",
            "18:46:44",
            "00:E0:46",
            "00:E0:4C",
        )

        private const val SCAN_REFRESH_COALESCE_MS = 250L
        private const val HID_CONNECT_DELAY_MS = 250L
        private const val SDP_TIMEOUT_MS = 1400L
        private const val STALE_BOND_RETRY_DELAY_MS = 1800L
        // TvSettings AddAccessoryActivity allows 60 s for CONNECTING (120 s for PAIRING); one
        // 60 s limit covers both here and restarts whenever the user answers a prompt.
        private const val BOND_TIMEOUT_MS = 60000L
        private const val SCAN_WINDOW_MS = 30000L
        private const val ACTION_ALIAS_CHANGED = "android.bluetooth.device.action.ALIAS_CHANGED"
        private const val EXTRA_UNBOND_REASON = "android.bluetooth.device.extra.REASON"
        // BluetoothDevice.UNBOND_REASON_* (hidden).
        private const val UNBOND_REASON_AUTH_FAILED = 1
        private const val UNBOND_REASON_AUTH_REJECTED = 2
        private const val UNBOND_REASON_REMOTE_DEVICE_DOWN = 4
        private const val UNBOND_REASON_AUTH_TIMEOUT = 6
        private const val UNBOND_REASON_REMOTE_AUTH_CANCELED = 8
        private const val CONNECT_INDICATOR_TIMEOUT_MS = 12000L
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

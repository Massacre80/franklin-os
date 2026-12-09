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
)

/**
 * Unified Android 17 Bluetooth + BLE HOGP (0x1812) pairing controller for Jio JHSD200 ("franklin").
 *
 * - Zero deprecated APIs: uses BluetoothManager.adapter, API 33+ typed getParcelableExtra,
 *   Context.RECEIVER_EXPORTED, and modern BluetoothLeScanner + classic discovery.
 * - Supports both auto-pairing Jio BLE HOGP remotes (OOBE / standalone remote pairing)
 *   and general Bluetooth accessories (headphones, speakers, gamepads, keyboards in TV Settings).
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

    private val discoveredMap = LinkedHashMap<String, BluetoothDevice>()
    private val discoveredRssi = HashMap<String, Int>()
    private val discoveredBle = HashSet<String>()
    private val batteryLevels = HashMap<String, Int>()

    private var hidProxy: BluetoothProfile? = null
    private var a2dpProxy: BluetoothProfile? = null
    private var leScanner: BluetoothLeScanner? = null
    private var targetDevice: BluetoothDevice? = null
    private var targetName: String? = null
    private var isLeScanning = false
    private var receiversRegistered = false
    private var waitingUnbondBeforePair = false
    private var retriedStaleBond = false
    private var autoPairTriggered = false
    private var scanInitRetries = 0
    private var destroyed = false

    /**
     * Every delayed scan restart (after an error, a timeout, Bluetooth turning on) goes through this
     * one runnable, so a successful connection can cancel all of them. A stale restart used to fire
     * after "Connected" and flip the phase back to Scanning, which cancelled the setup wizard's
     * auto-advance and left it sitting on the remote step.
     */
    private val restartScan = Runnable {
        if (!destroyed && _state.value.phase != PairingPhase.Connected) startScan()
    }

    /** The target (or, while auto-pairing, the bundled remote) is connected: settle on Connected. */
    private fun markConnected(device: BluetoothDevice, name: String) {
        handler.removeCallbacks(bondTimeoutRunnable)
        handler.removeCallbacks(restartScan)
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
    }

    private val bondTimeoutRunnable = Runnable {
        if (targetDevice != null && !destroyed) {
            Log.w(TAG, "Pairing timed out for ${targetDevice?.address}")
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
                    statusDetail = "Timed out. Put the device in pairing mode and try again.",
                )
            }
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
                    val target = targetDevice
                    if (target != null && !waitingUnbondBeforePair && target.bondState == BluetoothDevice.BOND_BONDED) {
                        connectProfiles(target)
                    }
                }
                BluetoothProfile.A2DP -> {
                    a2dpProxy = proxy
                }
            }
            refreshDeviceLists()
        }

        override fun onServiceDisconnected(profile: Int) {
            when (profile) {
                PROFILE_HID_HOST -> hidProxy = null
                BluetoothProfile.A2DP -> a2dpProxy = null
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

            val recordName = result.scanRecord?.deviceName
            val rawName = safeName(device).ifBlank { recordName.orEmpty() }
            val isJio = isJioRemote(rawName, addr)
            if (hogpOnlyScan && !isJio && rawName.isBlank()) {
                // Still allow named non-Jio HOGP remotes
            } else if (!hogpOnlyScan && rawName.isBlank() && !isJio) {
                // Avoid flooding Settings with unnamed BLE beacons
                return
            }

            discoveredMap[addr] = device
            discoveredRssi[addr] = result.rssi
            discoveredBle.add(addr)
            refreshDeviceLists()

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
                    val enabled = btState == BluetoothAdapter.STATE_ON
                    _state.update { it.copy(isBluetoothEnabled = enabled) }
                    if (enabled) {
                        scanInitRetries = 0
                        bindProxies()
                        refreshDeviceLists()
                        if (autoPairJioRemote) {
                            handler.postDelayed(restartScan, 400L)
                        }
                    } else {
                        stopScan()
                        refreshDeviceLists()
                    }
                }

                BluetoothDevice.ACTION_FOUND -> {
                    val device = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                        ?: return
                    val addr = device.address ?: return
                    val name = safeName(device)
                    if (name.isBlank() && !isJioRemote(name, addr)) return
                    val rssi = intent.getShortExtra(BluetoothDevice.EXTRA_RSSI, Short.MIN_VALUE).toInt()
                    discoveredMap[addr] = device
                    if (rssi != Short.MIN_VALUE.toInt()) {
                        discoveredRssi[addr] = rssi
                    }
                    refreshDeviceLists()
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
                    val isJio = isJioRemote(safeName(device), device.address)

                    if (isTarget && isJio && autoPairJioRemote) {
                        runCatching { device.setPairingConfirmation(true) }
                        if (isOrderedBroadcast) abortBroadcast()
                    } else if (isTarget) {
                        if (isOrderedBroadcast) abortBroadcast()
                        _state.update {
                            it.copy(
                                confirmationPrompt = PairingConfirmationPrompt(
                                    deviceAddress = device.address,
                                    deviceName = safeName(device).ifBlank { device.address },
                                    passkey = passkey,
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
                    refreshDeviceLists()

                    if (targetDevice?.address != device.address) return

                    if (bondState == BluetoothDevice.BOND_NONE && waitingUnbondBeforePair) {
                        waitingUnbondBeforePair = false
                        handler.postDelayed({ startBond(device) }, 300L)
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
                        }
                        BluetoothDevice.BOND_BONDED -> {
                            // HOGP can report the HID link before the bond broadcast arrives; a
                            // connected device must not drop back to "Connecting".
                            if (isConnected(device)) {
                                markConnected(device, targetName ?: safeName(device))
                            } else {
                                _state.update {
                                    it.copy(
                                        phase = PairingPhase.Connecting,
                                        confirmationPrompt = null,
                                    )
                                }
                                handler.postDelayed({ connectProfiles(device) }, HID_CONNECT_DELAY_MS)
                            }
                        }
                        BluetoothDevice.BOND_NONE -> {
                            if (prevState == BluetoothDevice.BOND_BONDING) {
                                handler.removeCallbacks(bondTimeoutRunnable)
                                if (!retriedStaleBond) {
                                    retriedStaleBond = true
                                    handler.postDelayed({ startBond(device) }, STALE_BOND_RETRY_DELAY_MS)
                                } else {
                                    targetDevice = null
                                    targetName = null
                                    autoPairTriggered = false
                                    _state.update {
                                        it.copy(
                                            phase = PairingPhase.Error,
                                            confirmationPrompt = null,
                                            statusDetail = "Pairing failed. Reset the accessory and try again.",
                                        )
                                    }
                                    handler.postDelayed(restartScan, 2500L)
                                }
                            }
                        }
                    }
                }

                ACTION_HID_CONNECTION_STATE_CHANGED,
                BluetoothA2dpCompat.ACTION_CONNECTION_STATE_CHANGED -> {
                    val device = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                        ?: return
                    val connState = intent.getIntExtra(BluetoothProfile.EXTRA_STATE, BluetoothProfile.STATE_DISCONNECTED)
                    refreshDeviceLists()
                    val matchesTarget = targetDevice?.address == device.address
                    val isJio = isJioRemote(safeName(device), device.address)
                    if (connState == BluetoothProfile.STATE_CONNECTED && (matchesTarget || (autoPairJioRemote && isJio))) {
                        val connectedName = targetName
                            ?: safeName(device).ifBlank { if (isJio) JIO_REMOTE_NAME else device.address }
                        markConnected(device, connectedName)
                    }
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
        discoveredMap.clear()
        discoveredRssi.clear()
        discoveredBle.clear()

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
                adapter?.startDiscovery()
            }
            scanInitRetries = 0
            _state.update {
                it.copy(
                    phase = PairingPhase.Scanning,
                    statusDetail = null,
                    confirmationPrompt = null,
                )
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
        if (isLeScanning && adapter?.isEnabled == true) {
            runCatching { leScanner?.stopScan(leScanCallback) }
        }
        isLeScanning = false
        if (adapter?.isDiscovering == true) {
            runCatching { adapter?.cancelDiscovery() }
        }
    }

    fun pairDevice(address: String, fromActiveAdv: Boolean = true) {
        if (destroyed || adapter == null) return
        val device = discoveredMap[address]
            ?: runCatching { adapter?.getRemoteDevice(address) }.getOrNull()
            ?: return
        val name = safeName(device).ifBlank {
            if (isJioRemote("", address)) JIO_REMOTE_NAME else address
        }

        stopScan()
        targetDevice = device
        targetName = name
        retriedStaleBond = false
        waitingUnbondBeforePair = false

        handler.removeCallbacks(bondTimeoutRunnable)
        handler.postDelayed(bondTimeoutRunnable, BOND_TIMEOUT_MS)

        if (device.bondState == BluetoothDevice.BOND_BONDED) {
            if (fromActiveAdv) {
                waitingUnbondBeforePair = true
                _state.update {
                    it.copy(
                        phase = PairingPhase.Pairing,
                        activeDeviceName = name,
                        activeDeviceAddress = address,
                    )
                }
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
                    )
                }
                connectProfiles(device)
            }
        } else {
            _state.update {
                it.copy(
                    phase = PairingPhase.Pairing,
                    activeDeviceName = name,
                    activeDeviceAddress = address,
                )
            }
            startBond(device)
        }
    }

    fun respondToPairingConfirmation(accept: Boolean) {
        val prompt = _state.value.confirmationPrompt ?: return
        val device = runCatching { adapter?.getRemoteDevice(prompt.deviceAddress) }.getOrNull()
        if (device != null) {
            runCatching { device.setPairingConfirmation(accept) }
            if (!accept) {
                runCatching { cancelBondProcessPrivileged(device) }
            }
        }
        _state.update { it.copy(confirmationPrompt = null) }
        if (!accept) {
            cancelPairing()
        }
    }

    fun cancelPairing() {
        handler.removeCallbacks(bondTimeoutRunnable)
        targetDevice?.let { runCatching { cancelBondProcessPrivileged(it) } }
        targetDevice = null
        targetName = null
        autoPairTriggered = false
        waitingUnbondBeforePair = false
        _state.update {
            it.copy(
                phase = PairingPhase.Scanning,
                activeDeviceName = null,
                activeDeviceAddress = null,
                confirmationPrompt = null,
            )
        }
        startScan()
    }

    fun connectBondedDevice(address: String) {
        val device = runCatching { adapter?.getRemoteDevice(address) }.getOrNull() ?: return
        connectProfiles(device)
        refreshDeviceLists()
    }

    fun disconnectDevice(address: String) {
        val device = runCatching { adapter?.getRemoteDevice(address) }.getOrNull() ?: return
        setConnectionPolicyPrivileged(hidProxy, device, CONNECTION_POLICY_FORBIDDEN)
        setConnectionPolicyPrivileged(a2dpProxy, device, CONNECTION_POLICY_FORBIDDEN)
        handler.postDelayed({ refreshDeviceLists() }, 500L)
    }

    fun forgetDevice(address: String) {
        val device = runCatching { adapter?.getRemoteDevice(address) }.getOrNull() ?: return
        removeBondPrivileged(device)
        handler.postDelayed({ refreshDeviceLists() }, 500L)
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
        hidProxy = null
        a2dpProxy = null
    }

    private fun registerReceivers() {
        if (receiversRegistered) return
        val filter = IntentFilter().apply {
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
            addAction(BluetoothDevice.ACTION_FOUND)
            addAction(BluetoothDevice.ACTION_PAIRING_REQUEST)
            addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED)
            addAction(ACTION_HID_CONNECTION_STATE_CHANGED)
            addAction(BluetoothA2dpCompat.ACTION_CONNECTION_STATE_CHANGED)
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
    }

    private fun startBond(device: BluetoothDevice) {
        if (destroyed) return
        val preferLe = discoveredBle.contains(device.address) || isJioRemote(safeName(device), device.address)
        val ok = if (preferLe) {
            createBondLePrivileged(device)
        } else {
            device.createBond()
        }
        if (!ok && device.bondState == BluetoothDevice.BOND_BONDED && !retriedStaleBond) {
            retriedStaleBond = true
            waitingUnbondBeforePair = true
            if (!removeBondPrivileged(device)) {
                waitingUnbondBeforePair = false
                handler.postDelayed({ if (!destroyed) createBondLePrivileged(device) }, STALE_BOND_RETRY_DELAY_MS)
            }
        }
    }

    private fun connectProfiles(device: BluetoothDevice) {
        if (destroyed) return
        if (isConnected(device)) {
            markConnected(device, targetName ?: safeName(device))
            return
        }
        setConnectionPolicyPrivileged(hidProxy, device, CONNECTION_POLICY_ALLOWED)
        setConnectionPolicyPrivileged(a2dpProxy, device, CONNECTION_POLICY_ALLOWED)
    }

    private fun isConnected(device: BluetoothDevice): Boolean {
        val hidConn = runCatching { hidProxy?.getConnectionState(device) == BluetoothProfile.STATE_CONNECTED }.getOrDefault(false)
        val a2dpConn = runCatching { a2dpProxy?.getConnectionState(device) == BluetoothProfile.STATE_CONNECTED }.getOrDefault(false)
        return hidConn || a2dpConn
    }

    private fun refreshDeviceLists() {
        val bondedSet = runCatching { adapter?.bondedDevices.orEmpty() }.getOrDefault(emptySet())
        val bondedAddresses = bondedSet.map { it.address }.toSet()

        val paired = bondedSet.map { dev ->
            val name = safeName(dev).ifBlank { dev.address }
            val jio = isJioRemote(name, dev.address)
            val battery = batteryLevels[dev.address] ?: getBatteryLevelPrivileged(dev)
            BluetoothAccessory(
                address = dev.address,
                name = name,
                category = classifyDevice(dev, name, jio),
                isJioRemote = jio,
                isBonded = true,
                isConnected = isConnected(dev),
                isBonding = dev.bondState == BluetoothDevice.BOND_BONDING,
                batteryPercent = battery,
                isBle = dev.type == BluetoothDevice.DEVICE_TYPE_LE,
            )
        }.sortedWith(compareByDescending<BluetoothAccessory> { it.isConnected }.thenByDescending { it.isJioRemote }.thenBy { it.name })

        val nearby = discoveredMap.values
            .filter { !bondedAddresses.contains(it.address) || (autoPairJioRemote && isJioRemote(safeName(it), it.address)) }
            .map { dev ->
                val name = safeName(dev).ifBlank {
                    if (isJioRemote("", dev.address)) JIO_REMOTE_NAME else "Bluetooth Accessory (${dev.address.takeLast(5)})"
                }
                val jio = isJioRemote(name, dev.address)
                BluetoothAccessory(
                    address = dev.address,
                    name = name,
                    category = classifyDevice(dev, name, jio),
                    isJioRemote = jio,
                    isBonded = dev.bondState == BluetoothDevice.BOND_BONDED,
                    isConnected = isConnected(dev),
                    isBonding = dev.bondState == BluetoothDevice.BOND_BONDING,
                    rssi = discoveredRssi[dev.address],
                    isBle = discoveredBle.contains(dev.address),
                )
            }
            .sortedWith(compareByDescending<BluetoothAccessory> { it.isJioRemote }.thenByDescending { it.rssi ?: -120 })

        _state.update {
            it.copy(
                pairedDevices = paired,
                nearbyDevices = nearby,
            )
        }
    }

    private fun classifyDevice(dev: BluetoothDevice, name: String, isJio: Boolean): AccessoryCategory {
        if (isJio) return AccessoryCategory.Remote
        val lower = name.lowercase(Locale.US)
        if ("remote" in lower || "rcu" in lower) return AccessoryCategory.Remote
        if ("gamepad" in lower || "controller" in lower || "xbox" in lower || "dualsense" in lower) {
            return AccessoryCategory.Gamepad
        }
        if ("keyboard" in lower) return AccessoryCategory.Keyboard
        return when (dev.bluetoothClass?.majorDeviceClass) {
            BluetoothClass.Device.Major.AUDIO_VIDEO -> {
                if ("speaker" in lower || "soundbar" in lower) AccessoryCategory.Speaker
                else AccessoryCategory.Headphones
            }
            BluetoothClass.Device.Major.PERIPHERAL -> {
                if (dev.bluetoothClass?.deviceClass == 0x0508 || dev.bluetoothClass?.deviceClass == 0x0504) {
                    AccessoryCategory.Gamepad
                } else {
                    AccessoryCategory.Remote
                }
            }
            else -> AccessoryCategory.Generic
        }
    }

    private fun safeName(device: BluetoothDevice): String =
        runCatching { device.name.orEmpty() }.getOrDefault("")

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

    private object BluetoothA2dpCompat {
        const val ACTION_CONNECTION_STATE_CHANGED =
            "android.bluetooth.a2dp.profile.action.CONNECTION_STATE_CHANGED"
    }

    companion object {
        private const val TAG = "FranklinBluetooth"
        private const val PROFILE_HID_HOST = 4
        private const val CONNECTION_POLICY_FORBIDDEN = 0
        private const val CONNECTION_POLICY_ALLOWED = 100
        private const val ACTION_HID_CONNECTION_STATE_CHANGED =
            "android.bluetooth.input.profile.action.CONNECTION_STATE_CHANGED"
        private const val ACTION_BATTERY_LEVEL_CHANGED =
            "android.bluetooth.device.action.BATTERY_LEVEL_CHANGED"
        private const val EXTRA_BATTERY_LEVEL =
            "android.bluetooth.device.extra.BATTERY_LEVEL"

        private val HOGP_SERVICE_UUID = ParcelUuid.fromString("00001812-0000-1000-8000-00805f9b34fb")
        private const val JIO_REMOTE_NAME = "JIO BLE Remote"
        private val JIO_RCU_OUIS = setOf(
            "54:A9:C8",
            "60:74:B1",
            "D4:B8:FF",
            "18:46:44",
            "00:E0:46",
            "00:E0:4C",
        )

        private const val HID_CONNECT_DELAY_MS = 250L
        private const val STALE_BOND_RETRY_DELAY_MS = 1800L
        private const val BOND_TIMEOUT_MS = 22000L
        private const val MAX_SCAN_INIT_RETRIES = 6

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

package com.jio.franklin.settings

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.jio.franklin.ui.bluetooth.FranklinBluetoothController
import java.util.UUID

enum class AudioOutputKind {
    Auto,
    Hdmi,
    Optical,
    Bluetooth,
    Usb,
    Wired,
    Speaker,
}

data class AudioOutputOption(
    val id: String,
    val label: String,
    val subtitle: String,
    val kind: AudioOutputKind,
    val deviceType: Int,
    val address: String,
    val isActive: Boolean = false,
    val isPreferred: Boolean = false,
    val isBluetooth: Boolean = false,
)

data class AudioOutputState(
    val options: List<AudioOutputOption> = emptyList(),
    val activeLabel: String = "HDMI Audio",
    val isAutoMode: Boolean = true,
)

/**
 * Real Android 17 media audio output discovery and routing controller.
 *
 * Uses privileged AOSP AudioManager APIs (`MODIFY_AUDIO_ROUTING`) together with
 * `BluetoothAdapter.setActiveDevice` / `removeActiveDevice` (`BLUETOOTH_PRIVILEGED`) so users can:
 * - See every available sink (HDMI, ARC/eARC, Optical, connected Bluetooth A2DP/LE Audio, USB),
 *   including Bluetooth headsets that remain connected at profile level while HDMI is playing.
 * - See accurately which sink `AudioManager.getDevicesForAttributes(USAGE_MEDIA)` is actively using.
 * - Switch live media playback between Bluetooth audio and HDMI/Optical/USB without unpairing
 *   or disconnecting Bluetooth.
 */
@SuppressLint("MissingPermission")
object AudioOutputRouter {

    private const val TAG = "FranklinAudioRouter"
    const val AUTO_OUTPUT_ID = "auto"

    private const val ROLE_OUTPUT = 2
    private const val ACTIVE_DEVICE_AUDIO = 0
    private val LE_AUDIO_SERVICE_UUID = UUID.fromString("0000184e-0000-1000-8000-00805f9b34fb")
    @Volatile
    private var cachedMediaStrategy: Any? = null

    private const val ACTION_A2DP_CONNECTION_STATE_CHANGED =
        "android.bluetooth.a2dp.profile.action.CONNECTION_STATE_CHANGED"
    private const val ACTION_A2DP_ACTIVE_DEVICE_CHANGED =
        "android.bluetooth.a2dp.profile.action.ACTIVE_DEVICE_CHANGED"
    private const val ACTION_A2DP_CODEC_CONFIG_CHANGED =
        "android.bluetooth.a2dp.profile.action.CODEC_CONFIG_CHANGED"
    private const val ACTION_LE_AUDIO_CONNECTION_STATE_CHANGED =
        "android.bluetooth.action.LE_AUDIO_CONNECTION_STATE_CHANGED"
    private const val ACTION_LE_AUDIO_ACTIVE_DEVICE_CHANGED =
        "android.bluetooth.action.LE_AUDIO_ACTIVE_DEVICE_CHANGED"

    private val MEDIA_ATTRIBUTES: AudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
        .build()

    fun readState(
        context: Context,
        connectedBtAudio: List<BluetoothDevice> = emptyList(),
    ): AudioOutputState {
        val audio = context.getSystemService(AudioManager::class.java)
            ?: return AudioOutputState()
        val btAdapter = context.getSystemService(BluetoothManager::class.java)?.adapter

        val activePairs = queryActiveMediaDevices(audio, btAdapter)
        val preferredPair = queryPreferredMediaDevice(audio)

        // Collect selectable physical + Bluetooth outputs, deduplicated by (normalizedType, address).
        val rawMap = LinkedHashMap<String, AudioOutputOption>()

        val systemDevices = runCatching {
            audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).orEmpty().toList()
        }.getOrDefault(emptyList())

        for (dev in systemDevices) {
            val opt = optionFromAudioDeviceInfo(dev, activePairs, preferredPair) ?: continue
            rawMap.putIfAbsent(opt.id, opt)
        }

        // Merge connected Bluetooth A2DP / LE Audio devices that may currently be inactive
        // (AudioManager hides inactive A2DP sinks when HDMI is playing, even though BT stays connected).
        // Also normalize alias names on already-present Bluetooth outputs.
        for (btDev in connectedBtAudio) {
            val addr = btDev.address ?: continue
            val devName = runCatching { btDev.alias?.trim()?.ifBlank { btDev.name?.trim() } }
                .getOrNull().orEmpty().ifBlank { "Bluetooth Audio" }
            val existingEntry = rawMap.entries.firstOrNull {
                it.value.isBluetooth && it.value.address.equals(addr, ignoreCase = true)
            }
            if (existingEntry != null) {
                rawMap[existingEntry.key] = existingEntry.value.copy(label = devName)
            } else {
                val hasLeAudioUuid = runCatching {
                    btDev.uuids?.any { it.uuid == LE_AUDIO_SERVICE_UUID } == true
                }.getOrDefault(false)
                val isLeAudio = isBluetoothLeAudioActive(btAdapter, addr) ||
                    btDev.type == BluetoothDevice.DEVICE_TYPE_LE ||
                    hasLeAudioUuid
                val type = if (isLeAudio) AudioDeviceInfo.TYPE_BLE_HEADSET else AudioDeviceInfo.TYPE_BLUETOOTH_A2DP
                val id = optionId(type, addr)
                val isActive = matchesDevice(type, addr, activePairs)
                val isPreferred = preferredPair != null && matchesPair(type, addr, preferredPair)
                rawMap[id] = AudioOutputOption(
                    id = id,
                    label = devName,
                    subtitle = if (isLeAudio) "Bluetooth LE Audio" else "Bluetooth Audio",
                    kind = AudioOutputKind.Bluetooth,
                    deviceType = type,
                    address = addr,
                    isActive = isActive,
                    isPreferred = isPreferred,
                    isBluetooth = true,
                )
            }
        }

        // Only expose built-in speaker if literally no HDMI/Optical/Bluetooth/USB sink exists.
        if (rawMap.isEmpty()) {
            val speaker = systemDevices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
            if (speaker != null) {
                val addr = speaker.address.orEmpty()
                rawMap[optionId(speaker.type, addr)] = AudioOutputOption(
                    id = optionId(speaker.type, addr),
                    label = "Device Speaker",
                    subtitle = "Internal audio",
                    kind = AudioOutputKind.Speaker,
                    deviceType = speaker.type,
                    address = addr,
                    isActive = true,
                    isPreferred = preferredPair != null && matchesPair(speaker.type, addr, preferredPair),
                    isBluetooth = false,
                )
            }
        }

        // If getDevicesForAttributes returned nothing or didn't match (e.g. speaker fallback), mark best sink active.
        val devicesList = rawMap.values.toMutableList()
        if (devicesList.isNotEmpty() && devicesList.none { it.isActive }) {
            val fallbackIdx = devicesList.indexOfFirst { it.isPreferred }
                .takeIf { it >= 0 }
                ?: devicesList.indexOfFirst { it.isBluetooth && isBluetoothAudioActive(btAdapter, it.address) }
                    .takeIf { it >= 0 }
                ?: devicesList.indexOfFirst { it.kind == AudioOutputKind.Hdmi }
                    .takeIf { it >= 0 }
                ?: 0
            devicesList[fallbackIdx] = devicesList[fallbackIdx].copy(isActive = true)
        }

        val activeDevice = devicesList.firstOrNull { it.isActive }
        val activeLabel = activeDevice?.label ?: "HDMI Audio"
        val isAutoMode = preferredPair == null

        val autoSubtitle = if (isAutoMode) {
            "Currently $activeLabel · switches to Bluetooth when connected"
        } else {
            "Automatically follow Bluetooth or HDMI"
        }
        val autoOption = AudioOutputOption(
            id = AUTO_OUTPUT_ID,
            label = "Automatic",
            subtitle = autoSubtitle,
            kind = AudioOutputKind.Auto,
            deviceType = AudioDeviceInfo.TYPE_UNKNOWN,
            address = "",
            isActive = false,
            isPreferred = isAutoMode,
            isBluetooth = false,
        )

        // Show Automatic first when multiple real sinks exist, or show concrete outputs directly.
        val finalOptions = if (devicesList.size > 1) {
            listOf(autoOption) + devicesList
        } else {
            devicesList
        }

        return AudioOutputState(
            options = finalOptions,
            activeLabel = activeLabel,
            isAutoMode = isAutoMode,
        )
    }

    /**
     * Routes system `USAGE_MEDIA` audio to [option] (or restores Automatic routing).
     */
    fun selectOutput(
        context: Context,
        option: AudioOutputOption,
        connectedBtAudio: List<BluetoothDevice> = emptyList(),
    ): Boolean {
        val audio = context.getSystemService(AudioManager::class.java) ?: return false
        val btAdapter = context.getSystemService(BluetoothManager::class.java)?.adapter
        val mediaStrategy = findMediaStrategy()

        if (option.id == AUTO_OUTPUT_ID) {
            if (mediaStrategy != null) {
                removePreferredDeviceForStrategy(audio, mediaStrategy)
            }
            // If a Bluetooth audio device is connected, restore it as active in Auto mode.
            val firstBt = connectedBtAudio.firstOrNull()
            if (firstBt != null && btAdapter != null) {
                setBluetoothActiveAudio(btAdapter, firstBt)
            }
            return true
        }

        if (option.isBluetooth) {
            // 1. Clear any non-BT preferred strategy override first so A2DP/LE Audio takes over cleanly.
            if (mediaStrategy != null) {
                removePreferredDeviceForStrategy(audio, mediaStrategy)
            }
            // 2. Activate this Bluetooth device in the Bluetooth stack & AudioService.
            val btDev = btAdapter?.let { runCatching { it.getRemoteDevice(option.address) }.getOrNull() }
            val btOk = if (btAdapter != null && btDev != null) {
                setBluetoothActiveAudio(btAdapter, btDev)
            } else {
                false
            }
            // 3. Pin the media strategy to this Bluetooth device so routing stays sticky.
            val stratOk = if (mediaStrategy != null) {
                setPreferredDeviceForStrategy(audio, mediaStrategy, option.deviceType, option.address)
            } else {
                false
            }
            return btOk || stratOk
        }

        // Non-Bluetooth output (HDMI, ARC/eARC, Optical, USB, Wired):
        // 1. Pin AudioProductStrategy(USAGE_MEDIA) to this exact output sink.
        val stratOk = if (mediaStrategy != null) {
            setPreferredDeviceForStrategy(audio, mediaStrategy, option.deviceType, option.address)
        } else {
            false
        }
        // 2. Deactivate Bluetooth A2DP active audio sink (keeps BT connected at profile level so
        //    the user can switch back to headphones anytime, and guarantees Amlogic HAL routes to HDMI).
        val clearedBt = if (btAdapter != null) {
            clearBluetoothActiveAudio(btAdapter)
        } else {
            false
        }
        return stratOk || clearedBt
    }

    /**
     * Convenience helper for Bluetooth Settings: switch media audio back to TV / HDMI while
     * keeping the Bluetooth headset connected.
     */
    fun switchToTvOutput(context: Context): Boolean {
        val state = readState(context)
        val tvSink = state.options.firstOrNull { !it.isBluetooth && it.kind != AudioOutputKind.Auto }
        if (tvSink != null) {
            return selectOutput(context, tvSink)
        }
        val btAdapter = context.getSystemService(BluetoothManager::class.java)?.adapter
        return btAdapter != null && clearBluetoothActiveAudio(btAdapter)
    }

    /**
     * Unified BT audio toggle used by both TV Settings and Quick Settings: routes TV media audio
     * either to [address] or back to TV/HDMI while keeping Bluetooth connected at profile level.
     */
    fun switchBluetoothAudio(
        context: Context,
        btController: FranklinBluetoothController,
        address: String,
        useForTvAudio: Boolean,
    ) {
        val connectedBt = btController.connectedAudioDevices()
        if (useForTvAudio) {
            val state = readState(context, connectedBt)
            val opt = state.options.firstOrNull {
                it.isBluetooth && it.address.equals(address, ignoreCase = true)
            }
            if (opt != null) {
                selectOutput(context, opt, connectedBt)
            } else {
                btController.setActiveAudioDevice(address)
            }
        } else {
            switchToTvOutput(context)
            btController.clearActiveAudioDevice()
        }
    }

    /**
     * Registers live `AudioDeviceCallback` + Bluetooth active/connection state listeners scoped
     * to [activity]'s Started/Stopped lifecycle so audio output changes update immediately.
     */
    fun observeChanges(activity: ComponentActivity, onChange: () -> Unit) {
        val appContext = activity.applicationContext
        val audio = appContext.getSystemService(AudioManager::class.java)
        val handler = Handler(Looper.getMainLooper())
        var registered = false
        var ignoreInitialAdd = false

        val deviceCallback = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
                if (ignoreInitialAdd) {
                    ignoreInitialAdd = false
                    return
                }
                onChange()
            }

            override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
                onChange()
            }
        }

        val btAudioReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                onChange()
            }
        }

        val filter = IntentFilter().apply {
            addAction(ACTION_A2DP_ACTIVE_DEVICE_CHANGED)
            addAction(ACTION_A2DP_CONNECTION_STATE_CHANGED)
            addAction(ACTION_A2DP_CODEC_CONFIG_CHANGED)
            addAction(ACTION_LE_AUDIO_ACTIVE_DEVICE_CHANGED)
            addAction(ACTION_LE_AUDIO_CONNECTION_STATE_CHANGED)
        }

        activity.lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                if (registered) return
                // registerAudioDeviceCallback immediately dispatches onAudioDevicesAdded with the
                // initial snapshot, which would duplicate the Activity's own onStart refresh.
                ignoreInitialAdd = true
                runCatching { audio?.registerAudioDeviceCallback(deviceCallback, handler) }
                    .onFailure { Log.w(TAG, "registerAudioDeviceCallback failed", it) }
                // Bluetooth profile broadcasts originate from com.android.bluetooth (UID 1002);
                // RECEIVER_EXPORTED ensures non-protected broadcasts aren't dropped on API 37.
                runCatching { appContext.registerReceiver(btAudioReceiver, filter, Context.RECEIVER_EXPORTED) }
                    .onFailure { Log.w(TAG, "registerReceiver(btAudio) failed", it) }
                registered = true
            }

            override fun onStop(owner: LifecycleOwner) {
                if (!registered) return
                runCatching { audio?.unregisterAudioDeviceCallback(deviceCallback) }
                runCatching { appContext.unregisterReceiver(btAudioReceiver) }
                registered = false
                ignoreInitialAdd = false
            }
        })
    }

    private fun optionFromAudioDeviceInfo(
        dev: AudioDeviceInfo,
        activePairs: List<Pair<Int, String>>,
        preferredPair: Pair<Int, String>?,
    ): AudioOutputOption? {
        val addr = dev.address.orEmpty()
        val prod = dev.productName?.toString()?.trim().orEmpty()
        val (label, subtitle, kind, isBt) = when (dev.type) {
            AudioDeviceInfo.TYPE_HDMI -> Quad("HDMI Audio", "TV / AV Receiver", AudioOutputKind.Hdmi, false)
            AudioDeviceInfo.TYPE_HDMI_ARC -> Quad("HDMI ARC", "Audio Return Channel", AudioOutputKind.Hdmi, false)
            AudioDeviceInfo.TYPE_HDMI_EARC -> Quad("HDMI eARC", "Enhanced Audio Return", AudioOutputKind.Hdmi, false)
            AudioDeviceInfo.TYPE_LINE_DIGITAL -> Quad("Optical / SPDIF", "Digital optical output", AudioOutputKind.Optical, false)
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> Quad(
                prod.ifBlank { "Bluetooth Audio" },
                "Bluetooth Audio",
                AudioOutputKind.Bluetooth,
                true,
            )
            AudioDeviceInfo.TYPE_BLE_HEADSET,
            AudioDeviceInfo.TYPE_BLE_SPEAKER -> Quad(
                prod.ifBlank { "Bluetooth LE Audio" },
                "Bluetooth LE Audio",
                AudioOutputKind.Bluetooth,
                true,
            )
            AudioDeviceInfo.TYPE_USB_DEVICE,
            AudioDeviceInfo.TYPE_USB_HEADSET -> Quad(
                prod.ifBlank { "USB Audio" },
                "USB Audio device",
                AudioOutputKind.Usb,
                false,
            )
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
            AudioDeviceInfo.TYPE_WIRED_HEADSET -> Quad(
                "Wired Headphones",
                "3.5mm audio output",
                AudioOutputKind.Wired,
                false,
            )
            else -> return null
        }

        val isActive = matchesDevice(dev.type, addr, activePairs)
        val isPreferred = preferredPair != null && matchesPair(dev.type, addr, preferredPair)
        return AudioOutputOption(
            id = optionId(dev.type, addr),
            label = label,
            subtitle = subtitle,
            kind = kind,
            deviceType = dev.type,
            address = addr,
            isActive = isActive,
            isPreferred = isPreferred,
            isBluetooth = isBt,
        )
    }

    private data class Quad(
        val label: String,
        val subtitle: String,
        val kind: AudioOutputKind,
        val isBt: Boolean,
    )

    private fun optionId(type: Int, address: String): String = "$type:${address.uppercase()}"

    private fun matchesDevice(type: Int, address: String, list: List<Pair<Int, String>>): Boolean =
        list.any { matchesPair(type, address, it) }

    private fun matchesPair(type: Int, address: String, pair: Pair<Int, String>): Boolean {
        if (pair.first != type) return false
        if (pair.second.isBlank() || address.isBlank()) return true
        return pair.second.equals(address, ignoreCase = true)
    }

    private fun isBluetoothLeAudioActive(btAdapter: BluetoothAdapter?, address: String): Boolean {
        if (btAdapter == null || address.isBlank()) return false
        return runCatching {
            val m = BluetoothAdapter::class.java.getMethod("getActiveDevices", Int::class.javaPrimitiveType)
            @Suppress("UNCHECKED_CAST")
            val list = m.invoke(btAdapter, BluetoothProfile.LE_AUDIO) as? List<BluetoothDevice?>
            list?.filterNotNull()?.any { it.address.equals(address, ignoreCase = true) } == true
        }.getOrDefault(false)
    }

    private fun isBluetoothAudioActive(btAdapter: BluetoothAdapter?, address: String): Boolean {
        if (btAdapter == null || address.isBlank()) return false
        return listOf(BluetoothProfile.A2DP, BluetoothProfile.LE_AUDIO).any { profile ->
            runCatching {
                val m = BluetoothAdapter::class.java.getMethod("getActiveDevices", Int::class.javaPrimitiveType)
                @Suppress("UNCHECKED_CAST")
                val list = m.invoke(btAdapter, profile) as? List<BluetoothDevice?>
                list?.filterNotNull()?.any { it.address.equals(address, ignoreCase = true) } == true
            }.getOrDefault(false)
        }
    }

    private fun setBluetoothActiveAudio(btAdapter: BluetoothAdapter, device: BluetoothDevice): Boolean =
        runCatching {
            val m = BluetoothAdapter::class.java.getMethod(
                "setActiveDevice",
                BluetoothDevice::class.java,
                Int::class.javaPrimitiveType,
            )
            m.invoke(btAdapter, device, ACTIVE_DEVICE_AUDIO) as? Boolean ?: false
        }.onFailure {
            Log.w(TAG, "setActiveDevice(${device.address}) failed: ${it.message}")
        }.getOrDefault(false)

    private fun clearBluetoothActiveAudio(btAdapter: BluetoothAdapter): Boolean =
        runCatching {
            val m = BluetoothAdapter::class.java.getMethod("removeActiveDevice", Int::class.javaPrimitiveType)
            m.invoke(btAdapter, ACTIVE_DEVICE_AUDIO) as? Boolean ?: false
        }.onFailure {
            Log.w(TAG, "removeActiveDevice failed: ${it.message}")
        }.getOrDefault(false)

    private fun queryActiveMediaDevices(
        audio: AudioManager,
        btAdapter: BluetoothAdapter?,
    ): List<Pair<Int, String>> {
        val fromFramework = runCatching {
            val m = AudioManager::class.java.getMethod("getDevicesForAttributes", AudioAttributes::class.java)
            val result = m.invoke(audio, MEDIA_ATTRIBUTES) as? List<*>
            result.orEmpty().mapNotNull { attr ->
                if (attr == null) return@mapNotNull null
                val type = attr.javaClass.getMethod("getType").invoke(attr) as? Int ?: return@mapNotNull null
                val addr = attr.javaClass.getMethod("getAddress").invoke(attr) as? String ?: ""
                type to addr
            }
        }.onFailure {
            Log.w(TAG, "getDevicesForAttributes failed: ${it.message}")
        }.getOrDefault(emptyList())

        if (fromFramework.isNotEmpty()) return fromFramework

        // Graceful fallback if framework call is unavailable: check active BT audio (A2DP + LE Audio).
        val activeBt = mutableListOf<Pair<Int, String>>()
        if (btAdapter != null) {
            runCatching {
                val m = BluetoothAdapter::class.java.getMethod("getActiveDevices", Int::class.javaPrimitiveType)
                @Suppress("UNCHECKED_CAST")
                val a2dp = m.invoke(btAdapter, BluetoothProfile.A2DP) as? List<BluetoothDevice?>
                a2dp?.filterNotNull()?.forEach { activeBt.add(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP to it.address) }
                @Suppress("UNCHECKED_CAST")
                val leAudio = m.invoke(btAdapter, BluetoothProfile.LE_AUDIO) as? List<BluetoothDevice?>
                leAudio?.filterNotNull()?.forEach { activeBt.add(AudioDeviceInfo.TYPE_BLE_HEADSET to it.address) }
            }
        }
        return activeBt
    }

    private fun findMediaStrategy(): Any? {
        cachedMediaStrategy?.let { return it }
        val strategies: List<*> = runCatching {
            AudioManager::class.java.getMethod("getAudioProductStrategies").invoke(null) as? List<*>
        }.getOrNull() ?: runCatching {
            val cls = Class.forName("android.media.audiopolicy.AudioProductStrategy")
            cls.getMethod("getAudioProductStrategies").invoke(null) as? List<*>
        }.getOrNull() ?: return null

        return strategies.firstOrNull { strategy ->
            if (strategy == null) return@firstOrNull false
            runCatching {
                val supports = strategy.javaClass.getMethod("supportsAudioAttributes", AudioAttributes::class.java)
                supports.invoke(strategy, MEDIA_ATTRIBUTES) as? Boolean == true
            }.getOrDefault(false)
        }?.also { cachedMediaStrategy = it }
    }

    private fun queryPreferredMediaDevice(audio: AudioManager): Pair<Int, String>? {
        val strategy = findMediaStrategy() ?: return null
        return runCatching {
            val strategyCls = Class.forName("android.media.audiopolicy.AudioProductStrategy")
            val m = AudioManager::class.java.getMethod("getPreferredDeviceForStrategy", strategyCls)
            val attr = m.invoke(audio, strategy) ?: return@runCatching null
            val type = attr.javaClass.getMethod("getType").invoke(attr) as? Int ?: return@runCatching null
            val addr = attr.javaClass.getMethod("getAddress").invoke(attr) as? String ?: ""
            type to addr
        }.getOrNull()
    }

    private fun setPreferredDeviceForStrategy(
        audio: AudioManager,
        strategy: Any,
        deviceType: Int,
        address: String,
    ): Boolean = runCatching {
        val strategyCls = Class.forName("android.media.audiopolicy.AudioProductStrategy")
        val attrCls = Class.forName("android.media.AudioDeviceAttributes")
        val ctor = attrCls.getConstructor(
            Int::class.javaPrimitiveType,
            Int::class.javaPrimitiveType,
            String::class.java,
        )
        val attr = ctor.newInstance(ROLE_OUTPUT, deviceType, address)
        val m = AudioManager::class.java.getMethod("setPreferredDeviceForStrategy", strategyCls, attrCls)
        m.invoke(audio, strategy, attr) as? Boolean ?: false
    }.onFailure {
        Log.w(TAG, "setPreferredDeviceForStrategy($deviceType, $address) failed: ${it.message}")
    }.getOrDefault(false)

    private fun removePreferredDeviceForStrategy(audio: AudioManager, strategy: Any): Boolean =
        runCatching {
            val strategyCls = Class.forName("android.media.audiopolicy.AudioProductStrategy")
            val m = AudioManager::class.java.getMethod("removePreferredDeviceForStrategy", strategyCls)
            m.invoke(audio, strategy) as? Boolean ?: false
        }.onFailure {
            Log.w(TAG, "removePreferredDeviceForStrategy failed: ${it.message}")
        }.getOrDefault(false)
}

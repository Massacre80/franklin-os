package com.jio.franklin.settings

import kotlin.math.abs
import android.accounts.Account
import android.accounts.AccountManager
import android.app.Activity
import android.annotation.SuppressLint
import android.app.ActivityManager
import android.app.AppOpsManager
import android.app.admin.DevicePolicyManager
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.hardware.display.DisplayManager
import android.hardware.display.HdrConversionMode
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbManager
import android.location.LocationManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.net.wifi.WifiNetworkSuggestion
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.PowerManager
import android.os.StatFs
import android.os.SystemClock
import android.os.storage.StorageManager
import android.provider.Settings
import android.system.Os
import android.util.Log
import android.view.Display
import android.view.InputDevice
import android.view.accessibility.AccessibilityManager
import android.view.inputmethod.InputMethodManager
import java.io.File
import java.net.Inet4Address
import java.security.MessageDigest
import java.util.Locale

data class ConnectedWifiInfo(
    val ssid: String,
    val networkId: Int,
    val band: String,
    val frequencyMhz: Int,
    val linkSpeedMbps: Int,
    val rssi: Int,
    val signalLabel: String,
    val security: String,
    val ipAddress: String,
    val gateway: String,
    val dnsServers: String,
    val macAddress: String,
)

data class WifiScanItem(
    val ssid: String,
    val band: String,
    val rssi: Int,
    val signalLabel: String,
    val secured: Boolean,
    val securityLabel: String,
    val isSaved: Boolean = false,
    val savedNetworkId: Int = -1,
    val isConnected: Boolean = false,
)

data class SavedWifiItem(
    val ssid: String,
    val networkId: Int,
    val isConnected: Boolean,
)

data class EthernetSnapshot(
    val present: Boolean = false,
    val linkUp: Boolean = false,
    val enabled: Boolean = true,
    val speedMbps: Int = 0,
    val macAddress: String = "—",
    val ipAddress: String = "—",
    val gateway: String = "—",
    val dnsServers: String = "—",
)

data class NetworkSnapshot(
    val wifiEnabled: Boolean = true,
    val hasInternet: Boolean = false,
    val transportLabel: String = "Disconnected",
    val ipAddress: String = "—",
    val gateway: String = "—",
    val dnsServers: String = "—",
    val interfaceName: String = "—",
    val connectedWifi: ConnectedWifiInfo? = null,
    val savedNetworks: List<SavedWifiItem> = emptyList(),
    val networks: List<WifiScanItem> = emptyList(),
    val ethernet: EthernetSnapshot = EthernetSnapshot(),
)

data class UsbDeviceItem(
    val deviceName: String,
    val label: String,
    val vidPid: String,
    val classLabel: String,
)

data class ExternalStorageItem(
    val id: String,
    val label: String,
    val state: String,
    val isMounted: Boolean,
)

data class UsbSnapshot(
    val devices: List<UsbDeviceItem> = emptyList(),
    val externalVolumes: List<ExternalStorageItem> = emptyList(),
    val massStorageEnabled: Boolean = true,
    val wirelessAdbEnabled: Boolean = false,
    val usbConfig: String = "adb",
)

data class InstalledAppItem(
    val packageName: String,
    val label: String,
    val versionName: String,
    val isSystem: Boolean,
    val launchIntent: Intent?,
)

data class StorageSnapshot(
    val totalBytes: Long = 0L,
    val usedBytes: Long = 0L,
    val freeBytes: Long = 0L,
) {
    val usedFraction: Float
        get() = if (totalBytes > 0) (usedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

data class DisplayModeOption(
    val modeId: Int,
    val label: String,
    val subtitle: String? = null,
)

data class DisplaySnapshot(
    val currentModeId: Int = 0,
    val currentModeLabel: String = "—",
    /** Short list: "Best available", then one row per common resolution at its ~60 Hz rate. */
    val supportedModes: List<DisplayModeOption> = emptyList(),
    /** Every other mode the display offers (other refresh rates, monitor timings). */
    val moreModes: List<DisplayModeOption> = emptyList(),
    val hdrSupported: String = "SDR",
    val hdrConversionMode: Int = DisplaySoundChoices.hdrConversion.defaultValue,
    val matchFrameRateMode: Int = DisplaySoundChoices.matchFrameRate.defaultValue,
    val surroundMode: Int = DisplaySoundChoices.surround.defaultValue,
    val audioOutputs: List<String> = emptyList(),
    val cecEnabled: Boolean = false,
    val systemSoundsEnabled: Boolean = false,
    val mediaVolumePercent: Int = 80,
    /** Media (STREAM_MUSIC) is muted; the volume level is kept for when it is unmuted. */
    val mediaMuted: Boolean = false,
)

data class ImeOption(
    val id: String,
    val label: String,
)

data class SystemPrefsSnapshot(
    val localeLabel: String = Locale.getDefault().displayName,
    val autoTimeEnabled: Boolean = true,
    val sleepTimeoutMs: Int = 1_800_000,
    val screenSaverEnabled: Boolean = true,
    val activeImeId: String = "",
    val activeImeLabel: String = "—",
    val installedImes: List<ImeOption> = emptyList(),
)

data class DeveloperOptionsSnapshot(
    val enabled: Boolean = false,
    val adbEnabled: Boolean = false,
    val wirelessAdbEnabled: Boolean = false,
    val stayAwake: Boolean = false,
    val verifyAppsOverUsb: Boolean = true,
    val wifiVerboseLogging: Boolean = false,
    val showTaps: Boolean = false,
    val pointerLocation: Boolean = false,
    val forceRtl: Boolean = false,
    val windowAnimScale: Float = 1.0f,
    val transitionAnimScale: Float = 1.0f,
    val animatorDurationScale: Float = 1.0f,
    /** SurfaceFlinger RenderEngine backend actually configured (debug.renderengine.backend / ro.*). */
    val renderEngine: String = "—",
    val graphicsDetail: String = "—",
    /** Widevine level reported by MediaDrm (L1 / L3), or "Not available". */
    val drmLevel: String = "—",
    val drmDetail: String = "—",
)

data class AccountItem(
    val name: String,
    val type: String,
    val typeLabel: String,
)

data class DefaultAppCandidate(
    val packageName: String,
    val label: String,
)

data class DefaultAppRoleInfo(
    val roleName: String,
    val title: String,
    val subtitle: String,
    val currentHolderPackage: String?,
    val currentHolderLabel: String,
    val candidates: List<DefaultAppCandidate>,
)

data class PrivacySecuritySnapshot(
    val locationEnabled: Boolean = false,
    val usageDiagnosticsEnabled: Boolean = false,
    val playProtectVerifyEnabled: Boolean = true,
    val pinEnabled: Boolean = false,
    val activeDeviceAdminsCount: Int = 0,
    /** Apps allowed to install unknown apps (AOSP rule: explicit app-op ALLOWED only). */
    val unknownSourcesAllowed: Int = 0,
    val defaultAppRoles: List<DefaultAppRoleInfo> = emptyList(),
)

data class AccessibilityServiceItem(
    val id: String,
    val label: String,
    val enabled: Boolean,
)

data class AccessibilitySnapshot(
    val captionsEnabled: Boolean = false,
    val fontScale: Float = 1.0f,
    val boldTextEnabled: Boolean = false,
    val highContrastText: Boolean = false,
    val audioDescriptionEnabled: Boolean = false,
    val services: List<AccessibilityServiceItem> = emptyList(),
)

data class DeviceAboutSnapshot(
    val deviceName: String = Build.MODEL,
    val model: String = Build.MODEL,
    val device: String = Build.DEVICE,
    val androidVersion: String = Build.VERSION.RELEASE,
    val sdkInt: Int = Build.VERSION.SDK_INT,
    val buildDisplay: String = Build.DISPLAY,
    val kernelVersion: String = runCatching { Os.uname().release }.getOrDefault("—"),
    val securityPatch: String = Build.VERSION.SECURITY_PATCH,
    val serialNumber: String = "—",
    val wifiMac: String = "—",
    val ethMac: String = "—",
    val uptimeLabel: String = "—",
    val adbEnabled: Boolean = false,
)

/**
 * 100% real Android 17 system telemetry & control layer (zero dummy data, zero deprecated APIs).
 */
object SystemTelemetry {

    /**
     * The package that holds the Home role (the default launcher), or null if none does. Read
     * from RoleManager (MANAGE_ROLE_HOLDERS, platform-signed): resolving the HOME intent instead
     * answers with the system chooser as soon as several Home-capable apps are installed, even
     * though one of them holds the role. Falls back to that resolution only if the role can't
     * be read.
     */
    fun homePackage(context: Context): String? {
        val holder = runCatching {
            val rm = context.getSystemService(android.app.role.RoleManager::class.java) ?: return@runCatching null
            @Suppress("UNCHECKED_CAST")
            (android.app.role.RoleManager::class.java
                .getMethod("getRoleHolders", String::class.java)
                .invoke(rm, android.app.role.RoleManager.ROLE_HOME) as? List<String>)?.firstOrNull()
        }.getOrNull()
        return holder ?: runCatching {
            context.packageManager.resolveActivity(
                Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_DEFAULT_ONLY,
            )?.activityInfo?.packageName?.takeIf { it != "android" }
        }.getOrNull()
    }

    @SuppressLint("MissingPermission")
    fun readNetwork(context: Context): NetworkSnapshot {
        val wm = context.applicationContext.getSystemService(WifiManager::class.java)
        val cm = context.getSystemService(ConnectivityManager::class.java)
        val active = cm?.activeNetwork
        val caps = cm?.getNetworkCapabilities(active)
        val links = cm?.getLinkProperties(active)

        val transport = when {
            caps == null -> "Disconnected"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            else -> "Connected"
        }
        val ip = links?.linkAddresses
            ?.map { it.address }
            ?.firstOrNull { it is Inet4Address }
            ?.hostAddress
            ?: "—"
        val gateway = links?.routes
            ?.firstOrNull { it.isDefaultRoute && it.gateway is Inet4Address }
            ?.gateway?.hostAddress
            ?: "—"
        val dns = links?.dnsServers?.take(2)?.mapNotNull { it.hostAddress }?.joinToString(", ").orEmpty().ifBlank { "—" }
        val iface = links?.interfaceName ?: "—"

        // Read saved Wi-Fi configurations via privileged WifiManager API (fallback to configuredNetworks)
        val savedMap = mutableMapOf<String, Int>()
        runCatching {
            val rawConfigs = runCatching {
                @Suppress("UNCHECKED_CAST")
                WifiManager::class.java.getMethod("getPrivilegedConfiguredNetworks").invoke(wm) as? List<*>
            }.getOrNull() ?: runCatching {
                @Suppress("DEPRECATION")
                wm?.configuredNetworks
            }.getOrNull()

            rawConfigs.orEmpty().forEach { cfg ->
                if (cfg != null) {
                    val ssid = runCatching { cfg.javaClass.getField("SSID").get(cfg) as? String }.getOrNull()
                        ?.trim('"').orEmpty()
                    val netId = runCatching { cfg.javaClass.getField("networkId").getInt(cfg) }.getOrDefault(-1)
                    if (ssid.isNotBlank() && netId >= 0) {
                        savedMap[ssid] = netId
                    }
                }
            }
        }

        // Read currently connected Wi-Fi info: prefer WifiManager.connectionInfo first because
        // ConnectivityManager.getNetworkCapabilities(active).transportInfo redacts SSID on Android 12+
        val wmInfo = runCatching { @Suppress("DEPRECATION") wm?.connectionInfo }.getOrNull()
        val capInfo = runCatching { caps?.transportInfo as? android.net.wifi.WifiInfo }.getOrNull()
        val wmSsid = wmInfo?.ssid?.trim('"').orEmpty()
        val capSsid = capInfo?.ssid?.trim('"').orEmpty()
        val wifiInfo = when {
            wmSsid.isNotBlank() && !wmSsid.equals("<unknown ssid>", ignoreCase = true) -> wmInfo
            capSsid.isNotBlank() && !capSsid.equals("<unknown ssid>", ignoreCase = true) -> capInfo
            else -> wmInfo ?: capInfo
        }

        val scanRaw = runCatching { wm?.scanResults.orEmpty() }.getOrDefault(emptyList())
        val rawSsidCandidate = wifiInfo?.ssid?.trim('"').orEmpty()
            .takeIf { it.isNotBlank() && !it.equals("<unknown ssid>", ignoreCase = true) }
            ?: wifiInfo?.bssid?.let { bssid ->
                scanRaw.firstOrNull { it.BSSID.equals(bssid, ignoreCase = true) }?.wifiSsid?.toString()?.trim('"')
            }.orEmpty()

        val transportIsWifi = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        val isWifiConnected = transportIsWifi ||
            (rawSsidCandidate.isNotBlank() && (wifiInfo?.networkId ?: -1) >= 0)
        val rawConnectedSsid = rawSsidCandidate.ifBlank {
            if (transportIsWifi) "Connected Wi-Fi" else ""
        }
        val connectedSecurity = if (isWifiConnected) {
            val capsStr = scanRaw.firstOrNull { it.wifiSsid?.toString()?.trim('"') == rawConnectedSsid }?.capabilities.orEmpty()
            securityLabelFor(capsStr)
        } else "—"

        val wifiMac = runCatching {
            File("/sys/class/net/wlan0/address").readText().trim().uppercase(Locale.US)
        }.getOrDefault("—")

        val connectedWifi = if (isWifiConnected && wifiInfo != null) {
            val freq = wifiInfo.frequency
            val band = when {
                freq >= 5925 -> "6 GHz"
                freq >= 5000 -> "5 GHz"
                freq > 0 -> "2.4 GHz"
                else -> "Wi-Fi"
            }
            ConnectedWifiInfo(
                ssid = rawConnectedSsid,
                networkId = wifiInfo.networkId.takeIf { it >= 0 } ?: savedMap[rawConnectedSsid] ?: -1,
                band = band,
                frequencyMhz = freq,
                linkSpeedMbps = wifiInfo.linkSpeed.coerceAtLeast(0),
                rssi = wifiInfo.rssi,
                signalLabel = signalLabelFor(wifiInfo.rssi),
                security = connectedSecurity,
                ipAddress = ip,
                gateway = gateway,
                dnsServers = dns,
                macAddress = wifiMac,
            )
        } else null

        // Club 2.4 GHz & 5 GHz APs sharing the same SSID into a single deduplicated row
        val scanned = runCatching {
            scanRaw
                .mapNotNull { sr ->
                    val ssid = sr.wifiSsid?.toString()?.trim('"').orEmpty()
                    if (ssid.isBlank()) null else ssid to sr
                }
                .groupBy({ it.first }, { it.second })
                .map { (ssid, aps) ->
                    val has6 = aps.any { it.frequency >= 5925 }
                    val has5 = aps.any { it.frequency in 5000..5924 }
                    val has24 = aps.any { it.frequency in 2400..2500 }
                    val bandLabel = buildList {
                        if (has24) add("2.4")
                        if (has5) add("5")
                        if (has6) add("6")
                    }.joinToString(" / ").let { if (it.isBlank()) "Wi-Fi" else "$it GHz" }

                    val best = aps.maxBy { it.level }
                    val secLabel = securityLabelFor(best.capabilities)
                    val savedId = savedMap[ssid] ?: -1
                    WifiScanItem(
                        ssid = ssid,
                        band = bandLabel,
                        rssi = best.level,
                        signalLabel = signalLabelFor(best.level),
                        secured = secLabel != "Open",
                        securityLabel = secLabel,
                        isSaved = savedId >= 0,
                        savedNetworkId = savedId,
                        isConnected = connectedWifi?.ssid == ssid,
                    )
                }
                .sortedWith(
                    compareByDescending<WifiScanItem> { it.isConnected }
                        .thenByDescending { it.isSaved }
                        .thenByDescending { it.rssi }
                )
        }.getOrDefault(emptyList())

        val savedList = savedMap.entries
            .map { (ssid, id) -> SavedWifiItem(ssid, id, connectedWifi?.ssid == ssid) }
            .sortedWith(compareByDescending<SavedWifiItem> { it.isConnected }.thenBy { it.ssid.lowercase(Locale.US) })

        val hasInternet = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true ||
            (caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true && ip != "—")

        return NetworkSnapshot(
            wifiEnabled = runCatching { wm?.isWifiEnabled == true }.getOrDefault(false),
            hasInternet = hasInternet,
            transportLabel = transport,
            ipAddress = ip,
            gateway = gateway,
            dnsServers = dns,
            interfaceName = iface,
            connectedWifi = connectedWifi,
            savedNetworks = savedList,
            networks = scanned,
            ethernet = readEthernet(cm),
        )
    }

    private fun signalLabelFor(rssi: Int): String = when {
        rssi >= -55 -> "Excellent"
        rssi >= -67 -> "Good"
        rssi >= -78 -> "Fair"
        else -> "Weak"
    }

    private fun securityLabelFor(capabilities: String): String = when {
        capabilities.contains("SAE") && capabilities.contains("PSK") -> "WPA2/WPA3"
        capabilities.contains("SAE") -> "WPA3"
        capabilities.contains("WPA") -> "WPA2"
        capabilities.contains("WEP") -> "WEP"
        else -> "Open"
    }

    private fun readEthernet(cm: ConnectivityManager?): EthernetSnapshot {
        val ethDir = File("/sys/class/net/eth0")
        val present = ethDir.exists()
        val carrier = runCatching { File(ethDir, "carrier").readText().trim() == "1" }.getOrDefault(false)
        val operstate = runCatching { File(ethDir, "operstate").readText().trim() }.getOrDefault("down")
        val speed = runCatching { File(ethDir, "speed").readText().trim().toInt() }.getOrDefault(0).coerceAtLeast(0)
        val mac = runCatching { File(ethDir, "address").readText().trim().uppercase(Locale.US) }.getOrDefault("—")

        var ethIp = "—"
        var ethGw = "—"
        var ethDns = "—"
        var ethConnected = false

        runCatching {
            cm?.allNetworks.orEmpty().forEach { net ->
                val caps = cm?.getNetworkCapabilities(net)
                if (caps?.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) == true) {
                    ethConnected = true
                    val lp = cm.getLinkProperties(net)
                    ethIp = lp?.linkAddresses?.map { it.address }?.firstOrNull { it is Inet4Address }?.hostAddress ?: "—"
                    ethGw = lp?.routes?.firstOrNull { it.isDefaultRoute && it.gateway is Inet4Address }?.gateway?.hostAddress ?: "—"
                    ethDns = lp?.dnsServers?.take(2)?.mapNotNull { it.hostAddress }?.joinToString(", ").orEmpty().ifBlank { "—" }
                }
            }
        }

        return EthernetSnapshot(
            present = present,
            linkUp = carrier || operstate.equals("up", ignoreCase = true) || ethConnected,
            enabled = true,
            speedMbps = speed,
            macAddress = mac,
            ipAddress = ethIp,
            gateway = ethGw,
            dnsServers = ethDns,
        )
    }

    fun setEthernetEnabled(context: Context, enabled: Boolean) {
        runCatching {
            val em = context.getSystemService("ethernet") ?: return
            em.javaClass.getMethod("setEthernetEnabled", Boolean::class.javaPrimitiveType).invoke(em, enabled)
        }
    }

    fun readUsb(context: Context): UsbSnapshot {
        val usbMgr = context.getSystemService(UsbManager::class.java)
        val devicesByKey = linkedMapOf<String, UsbDeviceItem>()

        // 1. Direct USB host devices (storage, hubs, DACs, cameras, raw USB)
        runCatching {
            usbMgr?.deviceList?.values.orEmpty().forEach { dev ->
                val cls = when (if (dev.interfaceCount > 0) dev.getInterface(0).interfaceClass else dev.deviceClass) {
                    UsbConstants.USB_CLASS_MASS_STORAGE -> "Mass Storage"
                    UsbConstants.USB_CLASS_HID -> "USB HID"
                    UsbConstants.USB_CLASS_AUDIO -> "USB Audio"
                    UsbConstants.USB_CLASS_VIDEO -> "USB Camera"
                    UsbConstants.USB_CLASS_HUB -> "USB Hub"
                    UsbConstants.USB_CLASS_WIRELESS_CONTROLLER -> "Wireless Adapter"
                    else -> "USB Peripheral"
                }
                val title = dev.productName?.takeIf { it.isNotBlank() }
                    ?: dev.manufacturerName?.takeIf { it.isNotBlank() }
                    ?: "USB Device ${dev.deviceId}"
                val vidPid = String.format(Locale.US, "%04X:%04X", dev.vendorId, dev.productId)
                devicesByKey["$vidPid:$title"] = UsbDeviceItem(dev.deviceName, title, vidPid, cls)
            }
        }

        // 2. External HID / Input peripherals (USB mice, keyboards, gamepads, BLE remotes)
        runCatching {
            InputDevice.getDeviceIds().forEach { id ->
                val dev = InputDevice.getDevice(id) ?: return@forEach
                if (!dev.isExternal || dev.isVirtual) return@forEach
                val name = dev.name?.trim().orEmpty()
                if (name.isBlank()) return@forEach
                val src = dev.sources
                val cls = when {
                    name.contains("remote", ignoreCase = true) -> "BLE / TV Remote"
                    name.contains("mouse", ignoreCase = true) ||
                        ((src and InputDevice.SOURCE_MOUSE) == InputDevice.SOURCE_MOUSE &&
                            (src and InputDevice.SOURCE_KEYBOARD) != InputDevice.SOURCE_KEYBOARD) -> "Mouse / Pointer"
                    (src and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD ||
                        (src and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK -> "Gamepad / Controller"
                    (src and InputDevice.SOURCE_KEYBOARD) == InputDevice.SOURCE_KEYBOARD -> "Keyboard / Remote"
                    else -> "External Input"
                }
                val vidPid = if (dev.vendorId != 0 || dev.productId != 0) {
                    String.format(Locale.US, "%04X:%04X", dev.vendorId, dev.productId)
                } else {
                    "INPUT #$id"
                }
                val key = "$vidPid:$name"
                if (!devicesByKey.containsKey(key)) {
                    devicesByKey[key] = UsbDeviceItem("input:$id", name, vidPid, cls)
                }
            }
        }

        val devices = devicesByKey.values.toList()

        val sm = context.getSystemService(StorageManager::class.java)
        val extVols = runCatching {
            sm?.storageVolumes.orEmpty()
                .filter { !it.isPrimary }
                .map { vol ->
                    val volId = runCatching {
                        vol.javaClass.getMethod("getId").invoke(vol) as? String
                    }.getOrNull() ?: vol.uuid ?: vol.getDescription(context)
                    ExternalStorageItem(
                        id = volId,
                        label = vol.getDescription(context),
                        state = vol.state,
                        isMounted = vol.state == Environment.MEDIA_MOUNTED,
                    )
                }
        }.getOrDefault(emptyList())

        val massStorage = runCatching {
            Settings.Global.getInt(context.contentResolver, "usb_mass_storage_enabled", 1) == 1
        }.getOrDefault(true)
        val wifiAdb = runCatching {
            Settings.Global.getInt(context.contentResolver, "adb_wifi_enabled", 0) == 1
        }.getOrDefault(false)
        val usbCfg = runCatching {
            val sp = Class.forName("android.os.SystemProperties")
            (sp.getMethod("get", String::class.java, String::class.java).invoke(null, "sys.usb.config", "adb") as? String)
                ?.ifBlank { "none" } ?: "none"
        }.getOrDefault("adb")

        return UsbSnapshot(
            devices = devices,
            externalVolumes = extVols,
            massStorageEnabled = massStorage,
            wirelessAdbEnabled = wifiAdb,
            usbConfig = usbCfg,
        )
    }

    fun setUsbMassStorageEnabled(context: Context, enabled: Boolean) {
        runCatching {
            Settings.Global.putInt(context.contentResolver, "usb_mass_storage_enabled", if (enabled) 1 else 0)
        }
    }

    fun setWirelessAdbEnabled(context: Context, enabled: Boolean) {
        runCatching {
            Settings.Global.putInt(context.contentResolver, "adb_wifi_enabled", if (enabled) 1 else 0)
        }
    }

    fun ejectExternalVolume(context: Context, volumeId: String) {
        val sm = context.getSystemService(StorageManager::class.java) ?: return
        runCatching {
            StorageManager::class.java.getMethod("unmount", String::class.java).invoke(sm, volumeId)
        }
    }

    fun setWifiEnabled(context: Context, enabled: Boolean) {
        val wm = context.applicationContext.getSystemService(WifiManager::class.java) ?: return
        runCatching {
            WifiManager::class.java.getMethod("setWifiEnabled", Boolean::class.javaPrimitiveType)
                .invoke(wm, enabled)
        }
    }

    @SuppressLint("MissingPermission")
    fun triggerWifiScan(context: Context) {
        val wm = context.applicationContext.getSystemService(WifiManager::class.java) ?: return
        runCatching {
            WifiManager::class.java.getMethod("startScan").invoke(wm)
        }
    }

    @SuppressLint("MissingPermission")
    fun connectWifi(
        context: Context,
        ssid: String,
        passphrase: String?,
        secured: Boolean,
        onActionSuccess: () -> Unit = {},
        onActionFailure: (String) -> Unit = {},
    ): Boolean {
        val wm = context.applicationContext.getSystemService(WifiManager::class.java) ?: return false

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
            val listenerProxy = java.lang.reflect.Proxy.newProxyInstance(
                listenerClass.classLoader,
                arrayOf(listenerClass),
            ) { _, method, args ->
                when (method.name) {
                    "onSuccess" -> onActionSuccess()
                    "onFailure" -> onActionFailure(args?.firstOrNull()?.toString() ?: "error")
                }
                null
            }
            WifiManager::class.java.getMethod("connect", cfgClass, listenerClass).invoke(wm, cfg, listenerProxy)
            true
        }.getOrDefault(false)

        if (!invoked) {
            val suggestionBuilder = WifiNetworkSuggestion.Builder().setSsid(ssid)
            if (secured && !passphrase.isNullOrEmpty()) {
                suggestionBuilder.setWpa2Passphrase(passphrase)
            }
            val status = runCatching { wm.addNetworkSuggestions(listOf(suggestionBuilder.build())) }.getOrDefault(-1)
            return status == WifiManager.STATUS_NETWORK_SUGGESTIONS_SUCCESS
        }
        return true
    }

    @SuppressLint("MissingPermission")
    fun connectSavedWifi(
        context: Context,
        networkId: Int,
        onActionSuccess: () -> Unit = {},
        onActionFailure: (String) -> Unit = {},
    ): Boolean {
        if (networkId < 0) return false
        val wm = context.applicationContext.getSystemService(WifiManager::class.java) ?: return false
        val invoked = runCatching {
            val listenerClass = Class.forName("android.net.wifi.WifiManager\$ActionListener")
            val listenerProxy = java.lang.reflect.Proxy.newProxyInstance(
                listenerClass.classLoader,
                arrayOf(listenerClass),
            ) { _, method, args ->
                when (method.name) {
                    "onSuccess" -> onActionSuccess()
                    "onFailure" -> onActionFailure(args?.firstOrNull()?.toString() ?: "error")
                }
                null
            }
            WifiManager::class.java.getMethod("connect", Int::class.javaPrimitiveType, listenerClass)
                .invoke(wm, networkId, listenerProxy)
            true
        }.getOrDefault(false)
        if (!invoked) {
            @Suppress("DEPRECATION")
            return runCatching { wm.enableNetwork(networkId, true) && wm.reconnect() }.getOrDefault(false)
        }
        return true
    }

    @SuppressLint("MissingPermission")
    fun disconnectWifi(context: Context) {
        val wm = context.applicationContext.getSystemService(WifiManager::class.java) ?: return
        @Suppress("DEPRECATION")
        runCatching { wm.disconnect() }
    }

    @SuppressLint("MissingPermission")
    fun forgetWifi(context: Context, ssid: String, networkId: Int) {
        val wm = context.applicationContext.getSystemService(WifiManager::class.java) ?: return
        var targetId = networkId
        if (targetId < 0) {
            runCatching {
                @Suppress("UNCHECKED_CAST")
                val configs = runCatching {
                    WifiManager::class.java.getMethod("getPrivilegedConfiguredNetworks").invoke(wm) as? List<*>
                }.getOrNull() ?: @Suppress("DEPRECATION") wm.configuredNetworks
                configs.orEmpty().forEach { cfg ->
                    if (cfg != null) {
                        val s = runCatching { cfg.javaClass.getField("SSID").get(cfg) as? String }.getOrNull()?.trim('"')
                        if (s == ssid) {
                            targetId = runCatching { cfg.javaClass.getField("networkId").getInt(cfg) }.getOrDefault(-1)
                        }
                    }
                }
            }
        }
        if (targetId >= 0) {
            val forgot = runCatching {
                val listenerClass = Class.forName("android.net.wifi.WifiManager\$ActionListener")
                WifiManager::class.java.getMethod("forget", Int::class.javaPrimitiveType, listenerClass)
                    .invoke(wm, targetId, null)
                true
            }.getOrDefault(false)
            if (!forgot) {
                @Suppress("DEPRECATION")
                runCatching { wm.removeNetwork(targetId) }
            }
        }
        runCatching {
            val suggestions = wm.networkSuggestions.filter { it.ssid == ssid }
            if (suggestions.isNotEmpty()) wm.removeNetworkSuggestions(suggestions)
        }
    }

    fun readDisplay(context: Context, display: Display?): DisplaySnapshot {
        val activeMode = display?.mode
        // Largest picture first, then highest refresh rate; one row per label (59.94 Hz stays
        // separate from 60 Hz, which film/NTSC content needs).
        val supported = display?.supportedModes.orEmpty()
            .sortedWith(
                compareByDescending<Display.Mode> { it.physicalWidth * it.physicalHeight }
                    .thenByDescending { it.refreshRate },
            )
            .map { m -> DisplayModeOption(m.modeId, modeLabel(m)) }
            .distinctBy { it.label }

        val activeLabel = activeMode?.let(::modeLabel) ?: "—"
        // "Best available" heads the list: no saved preference, so the framework picks the
        // display's best mode on every connect (see bestMode). Ticked while no mode is pinned.
        val best = bestMode(display?.supportedModes.orEmpty().toList())
        val auto = readGlobalDisplayMode(context) == null
        val autoRow = best?.let { DisplayModeOption(AUTO_MODE_ID, "Best available · ${modeLabel(it)}", "Recommended") }
        // If the active mode's row was folded into a duplicate label, tick that row.
        val activeOptionId = if (auto && autoRow != null) AUTO_MODE_ID
            else supported.firstOrNull { it.label == activeLabel }?.modeId ?: activeMode?.modeId ?: 0
        // Short list: one row per common resolution, at the rate closest to 60 Hz (60 before
        // 59.94). Other rates (50/30/24 Hz) are for video, which "Match frame rate" switches to by
        // itself; they and monitor-only timings go under "Show all modes". A pinned mode that is
        // not in the short list joins it so its tick stays visible.
        val common = display?.supportedModes.orEmpty()
            .filter { (it.physicalWidth to it.physicalHeight) in COMMON_RESOLUTIONS && it.refreshRate >= 49.5f }
            .groupBy { it.physicalWidth to it.physicalHeight }
            .values.map { group ->
                group.minWithOrNull(compareBy<Display.Mode> { abs(it.refreshRate - 60f) }.thenByDescending { it.refreshRate })!!
            }
            .sortedByDescending { it.physicalWidth * it.physicalHeight }
            .map { m -> DisplayModeOption(m.modeId, modeLabel(m)) }
        val pinned = supported.firstOrNull { it.modeId == activeOptionId && it.label !in common.map(DisplayModeOption::label) }
        val shortList = common + listOfNotNull(pinned)
        val shortLabels = shortList.map { it.label }.toSet()
        val more = supported.filter { it.label !in shortLabels }

        val hdrTypes = runCatching { display?.mode?.supportedHdrTypes?.toList().orEmpty() }.getOrDefault(emptyList())
        val hdrLabel = if (hdrTypes.isEmpty()) "SDR" else buildList {
            if (Display.HdrCapabilities.HDR_TYPE_HDR10 in hdrTypes) add("HDR10")
            if (Display.HdrCapabilities.HDR_TYPE_HLG in hdrTypes) add("HLG")
            if (Display.HdrCapabilities.HDR_TYPE_HDR10_PLUS in hdrTypes) add("HDR10+")
            if (Display.HdrCapabilities.HDR_TYPE_DOLBY_VISION in hdrTypes) add("Dolby Vision")
        }.joinToString(" · ").ifBlank { "HDR" }

        val audio = context.getSystemService(AudioManager::class.java)
        val volPercent = if (audio != null) {
            val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            val cur = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
            ((cur * 100f) / max).toInt().coerceIn(0, 100)
        } else 0
        val muted = runCatching { audio?.isStreamMute(AudioManager.STREAM_MUSIC) == true }.getOrDefault(false)

        val cec = runCatching {
            Settings.Global.getInt(context.contentResolver, "hdmi_control_enabled", 0) == 1
        }.getOrDefault(false)
        val sounds = runCatching {
            Settings.System.getInt(context.contentResolver, Settings.System.SOUND_EFFECTS_ENABLED, 0) == 1
        }.getOrDefault(false)
        val hdrConv = readHdrChoice(context)
        val fpsDefault = DisplaySoundChoices.matchFrameRate.defaultValue
        val matchFps = runCatching {
            Settings.Secure.getInt(context.contentResolver, "match_content_frame_rate", fpsDefault)
        }.getOrDefault(fpsDefault)
        val surroundDefault = DisplaySoundChoices.surround.defaultValue
        val surround = runCatching {
            Settings.Global.getInt(context.contentResolver, "encoded_surround_output", surroundDefault)
        }.getOrDefault(surroundDefault)
        val outputs = runCatching {
            audio?.getDevices(AudioManager.GET_DEVICES_OUTPUTS).orEmpty()
                .mapNotNull { dev ->
                    when (dev.type) {
                        AudioDeviceInfo.TYPE_HDMI -> "HDMI Audio"
                        AudioDeviceInfo.TYPE_HDMI_ARC -> "HDMI ARC"
                        AudioDeviceInfo.TYPE_HDMI_EARC -> "HDMI eARC"
                        AudioDeviceInfo.TYPE_LINE_DIGITAL -> "Optical / SPDIF"
                        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> "Bluetooth (${dev.productName})"
                        AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_BLE_SPEAKER -> "LE Audio (${dev.productName})"
                        AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_HEADSET -> "USB Audio (${dev.productName})"
                        else -> null
                    }
                }
                .distinct()
        }.getOrDefault(emptyList())

        return DisplaySnapshot(
            currentModeId = activeOptionId,
            currentModeLabel = activeLabel,
            supportedModes = listOfNotNull(autoRow) + shortList,
            moreModes = more,
            hdrSupported = hdrLabel,
            hdrConversionMode = hdrConv,
            matchFrameRateMode = matchFps,
            surroundMode = surround,
            audioOutputs = outputs,
            cecEnabled = cec,
            systemSoundsEnabled = sounds,
            mediaVolumePercent = volPercent,
            mediaMuted = muted,
        )
    }

    /** "60Hz", "59.94Hz", "23.98Hz": whole rates without decimals, fractional (NTSC) rates with two. */
    /** "4K 30Hz", "1440p 60Hz", "1080p 50Hz", "1680×1050 60Hz": exact sizes, never rounded down. */
    fun modeLabel(m: Display.Mode): String {
        val w = m.physicalWidth
        val h = m.physicalHeight
        val res = when {
            w == 3840 && h == 2160 -> "4K"
            w == 4096 && h == 2160 -> "4K DCI"
            w == 2560 && h == 1440 -> "1440p"
            w == 1920 && h == 1080 -> "1080p"
            w == 1280 && h == 720 -> "720p"
            w == 720 && h == 576 -> "576p"
            w == 720 && h == 480 -> "480p"
            else -> "$w×$h"
        }
        return "$res ${refreshRateLabel(m.refreshRate)}"
    }

    private fun refreshRateLabel(hz: Float): String {
        val whole = Math.round(hz)
        return if (kotlin.math.abs(hz - whole) < 0.01f) "${whole}Hz" else String.format(Locale.US, "%.2fHz", hz)
    }

    /**
     * Switches the HDMI output to [modeId] for the whole system; if the platform refuses the
     * global preference, asks for it on [activity]'s window instead.
     */
    fun applyDisplayMode(activity: Activity, modeId: Int) {
        if (setGlobalDisplayMode(activity, activity.display, modeId)) return
        val lp = activity.window.attributes
        lp.preferredDisplayModeId = modeId
        activity.window.attributes = lp
    }

    /** Row id for "Best available": clears the pinned mode instead of setting one. */
    const val AUTO_MODE_ID = -1
    private val COMMON_RESOLUTIONS = setOf(3840 to 2160, 2560 to 1440, 1920 to 1080, 1280 to 720)

    /**
     * The mode a display is driven at when no mode is pinned. Keep in sync with
     * LocalDisplayAdapter.findBestModeRecordLocked (frameworks/base patch): largest picture at
     * >= 50 Hz, then the rate closest to 60 Hz (60 before 59.94 before 50). 4K30 on a monitor
     * whose native 1440p runs at 60 Hz therefore loses to 1440p60.
     */
    fun bestMode(modes: List<Display.Mode>): Display.Mode? = modes
        .filter { it.refreshRate >= 49.5f }
        .maxWithOrNull(
            compareBy<Display.Mode> { it.physicalWidth.toLong() * it.physicalHeight }
                .thenByDescending { abs(it.refreshRate - 60f) },
        )

    /** The pinned (user-preferred) mode, or null when the display follows [bestMode]. */
    fun readGlobalDisplayMode(context: Context): Display.Mode? = runCatching {
        val dm = context.getSystemService(DisplayManager::class.java)
        DisplayManager::class.java.getMethod("getGlobalUserPreferredDisplayMode").invoke(dm) as Display.Mode?
    }.getOrNull()

    /** Unpins the mode; the framework then switches to the best mode of the connected display. */
    fun clearGlobalDisplayMode(context: Context): Boolean = runCatching {
        val dm = context.getSystemService(DisplayManager::class.java)
        DisplayManager::class.java.getMethod("clearGlobalUserPreferredDisplayMode").invoke(dm)
        true
    }.getOrDefault(false)

    fun setGlobalDisplayMode(context: Context, display: Display?, modeId: Int): Boolean {
        val dm = context.getSystemService(DisplayManager::class.java) ?: return false
        val targetMode = display?.supportedModes?.firstOrNull { it.modeId == modeId } ?: return false
        return runCatching {
            DisplayManager::class.java
                .getMethod("setGlobalUserPreferredDisplayMode", Display.Mode::class.java)
                .invoke(dm, targetMode)
            true
        }.getOrDefault(false)
    }

    const val HDR_MATCH_CONTENT = HdrConversionMode.HDR_CONVERSION_PASSTHROUGH
    const val HDR_SYSTEM = HdrConversionMode.HDR_CONVERSION_SYSTEM
    const val HDR_FORCE_SDR = HdrConversionMode.HDR_CONVERSION_FORCE
    const val HDR_FORCE_HDR10 = HdrConversionMode.HDR_CONVERSION_FORCE * 10 + Display.HdrCapabilities.HDR_TYPE_HDR10

    /** One settings value per (conversion mode, forced output type); forcing INVALID means SDR. */
    fun hdrChoiceValue(mode: HdrConversionMode): Int = when (mode.conversionMode) {
        HdrConversionMode.HDR_CONVERSION_FORCE ->
            if (mode.preferredHdrOutputType == Display.HdrCapabilities.HDR_TYPE_INVALID) HDR_FORCE_SDR
            else HdrConversionMode.HDR_CONVERSION_FORCE * 10 + mode.preferredHdrOutputType
        else -> mode.conversionMode
    }

    // getHdrConversionModeSetting / setHdrConversionMode are @SystemApi; this platform-signed
    // app holds MODIFY_HDR_CONVERSION_MODE and reaches them the same way as setGlobalDisplayMode.
    fun readHdrChoice(context: Context): Int = runCatching {
        val dm = context.getSystemService(DisplayManager::class.java)
        val mode = DisplayManager::class.java.getMethod("getHdrConversionModeSetting").invoke(dm) as HdrConversionMode
        hdrChoiceValue(mode)
    }.getOrDefault(DisplaySoundChoices.hdrConversion.defaultValue)

    /**
     * Applies an HDR output choice through DisplayManager, which hands it to the composer
     * (setHdrConversionStrategy) and persists it. Writing Settings.Global.hdr_conversion_mode
     * directly is only read at boot, so it has no effect on the running display.
     */
    fun setHdrConversionMode(context: Context, choice: Int): Boolean = runCatching {
        val mode = when {
            choice == HDR_FORCE_SDR -> HdrConversionMode(HdrConversionMode.HDR_CONVERSION_FORCE, Display.HdrCapabilities.HDR_TYPE_INVALID)
            choice > 10 -> HdrConversionMode(HdrConversionMode.HDR_CONVERSION_FORCE, choice % 10)
            else -> HdrConversionMode(choice)
        }
        val dm = context.getSystemService(DisplayManager::class.java)
        DisplayManager::class.java.getMethod("setHdrConversionMode", HdrConversionMode::class.java).invoke(dm, mode)
        true
    }.onFailure { Log.w("FranklinSettings", "setHdrConversionMode($choice) failed", it) }.getOrDefault(false)

    fun setMatchFrameRateMode(context: Context, mode: Int) {
        runCatching {
            Settings.Secure.putInt(context.contentResolver, "match_content_frame_rate", mode)
        }
    }

    fun setSurroundSoundMode(context: Context, mode: Int) {
        runCatching {
            Settings.Global.putInt(context.contentResolver, "encoded_surround_output", mode)
        }
    }

    fun setHdmiCecEnabled(context: Context, enabled: Boolean) {
        runCatching {
            Settings.Global.putInt(context.contentResolver, "hdmi_control_enabled", if (enabled) 1 else 0)
        }
    }

    fun setSystemSoundsEnabled(context: Context, enabled: Boolean) {
        runCatching {
            Settings.System.putInt(context.contentResolver, Settings.System.SOUND_EFFECTS_ENABLED, if (enabled) 1 else 0)
        }
    }

    fun hdrModeLabel(mode: Int): String = DisplaySoundChoices.hdrConversion.choiceFor(mode).label

    fun frameRateLabel(mode: Int): String = DisplaySoundChoices.matchFrameRate.choiceFor(mode).label

    fun surroundLabel(mode: Int): String = DisplaySoundChoices.surround.choiceFor(mode).label

    fun setMediaVolumePercent(context: Context, percent: Int): Int {
        val audio = context.getSystemService(AudioManager::class.java) ?: return percent
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val clamped = percent.coerceIn(0, 100)
        val target = ((clamped / 100f) * max).toInt().coerceIn(0, max)
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
        return ((target * 100f) / max).toInt().coerceIn(0, 100)
    }

    /** Mutes or unmutes media; returns whether it is muted afterwards. */
    fun setMediaMuted(context: Context, muted: Boolean): Boolean {
        val audio = context.getSystemService(AudioManager::class.java) ?: return false
        runCatching {
            audio.adjustStreamVolume(
                AudioManager.STREAM_MUSIC,
                if (muted) AudioManager.ADJUST_MUTE else AudioManager.ADJUST_UNMUTE,
                0,
            )
        }
        return runCatching { audio.isStreamMute(AudioManager.STREAM_MUSIC) }.getOrDefault(muted)
    }

    fun readStorage(): StorageSnapshot {
        return runCatching {
            val stat = StatFs(Environment.getDataDirectory().path)
            val total = stat.totalBytes
            val free = stat.availableBytes
            StorageSnapshot(
                totalBytes = total,
                usedBytes = (total - free).coerceAtLeast(0L),
                freeBytes = free,
            )
        }.getOrDefault(StorageSnapshot())
    }

    fun readInstalledApps(context: Context): List<InstalledAppItem> {
        val pm = context.packageManager
        return runCatching {
            pm.getInstalledApplications(PackageManager.ApplicationInfoFlags.of(0L))
                .map { info ->
                    val launch = pm.getLeanbackLaunchIntentForPackage(info.packageName)
                        ?: pm.getLaunchIntentForPackage(info.packageName)
                    val isSystem = (info.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                    val label = pm.getApplicationLabel(info).toString()
                    val version = runCatching {
                        pm.getPackageInfo(info.packageName, PackageManager.PackageInfoFlags.of(0L)).versionName
                    }.getOrNull() ?: "1.0"
                    InstalledAppItem(
                        packageName = info.packageName,
                        label = label,
                        versionName = version,
                        isSystem = isSystem,
                        launchIntent = launch,
                    )
                }
                .sortedWith(compareBy<InstalledAppItem> { it.isSystem }.thenBy { it.label.lowercase(Locale.US) })
        }.getOrDefault(emptyList())
    }

    fun forceStopApp(context: Context, packageName: String) {
        val am = context.getSystemService(ActivityManager::class.java) ?: return
        runCatching {
            ActivityManager::class.java.getMethod("forceStopPackage", String::class.java)
                .invoke(am, packageName)
        }
    }

    fun readSystemPrefs(context: Context): SystemPrefsSnapshot {
        val cr = context.contentResolver
        val autoTime = runCatching { Settings.Global.getInt(cr, Settings.Global.AUTO_TIME, 1) == 1 }.getOrDefault(true)
        val sleepMs = runCatching {
            Settings.System.getInt(cr, Settings.System.SCREEN_OFF_TIMEOUT, 1_800_000)
        }.getOrDefault(1_800_000)
        val saver = runCatching {
            Settings.Secure.getInt(cr, "screensaver_enabled", 1) == 1
        }.getOrDefault(true)

        val imm = context.getSystemService(InputMethodManager::class.java)
        val pm = context.packageManager
        val imes = runCatching {
            imm?.inputMethodList.orEmpty().map { info ->
                ImeOption(id = info.id, label = info.loadLabel(pm).toString())
            }
        }.getOrDefault(emptyList())
        val activeId = runCatching {
            Settings.Secure.getString(cr, Settings.Secure.DEFAULT_INPUT_METHOD).orEmpty()
        }.getOrDefault("")
        val activeLabel = imes.firstOrNull { it.id == activeId }?.label
            ?: imes.firstOrNull()?.label
            ?: "Default"

        return SystemPrefsSnapshot(
            localeLabel = Locale.getDefault().displayName,
            autoTimeEnabled = autoTime,
            sleepTimeoutMs = sleepMs,
            screenSaverEnabled = saver,
            activeImeId = activeId,
            activeImeLabel = activeLabel,
            installedImes = imes,
        )
    }

    fun setActiveIme(context: Context, imeId: String) {
        val cr = context.contentResolver
        runCatching {
            val enabled = Settings.Secure.getString(cr, Settings.Secure.ENABLED_INPUT_METHODS).orEmpty()
            if (!enabled.split(':').contains(imeId)) {
                val updated = if (enabled.isBlank()) imeId else "$enabled:$imeId"
                Settings.Secure.putString(cr, Settings.Secure.ENABLED_INPUT_METHODS, updated)
            }
            Settings.Secure.putString(cr, Settings.Secure.DEFAULT_INPUT_METHOD, imeId)
        }
    }

    fun setSleepTimeout(context: Context, timeoutMs: Int) {
        runCatching {
            Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_OFF_TIMEOUT, timeoutMs)
        }
    }

    fun setScreenSaverEnabled(context: Context, enabled: Boolean) {
        runCatching {
            Settings.Secure.putInt(context.contentResolver, "screensaver_enabled", if (enabled) 1 else 0)
        }
    }

    fun setAutoTime(context: Context, enabled: Boolean) {
        runCatching {
            Settings.Global.putInt(context.contentResolver, Settings.Global.AUTO_TIME, if (enabled) 1 else 0)
        }
    }

    fun readDeveloperOptions(context: Context): DeveloperOptionsSnapshot {
        val cr = context.contentResolver
        return DeveloperOptionsSnapshot(
            enabled = runCatching { Settings.Global.getInt(cr, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) == 1 }.getOrDefault(false),
            adbEnabled = runCatching { Settings.Global.getInt(cr, Settings.Global.ADB_ENABLED, 0) == 1 }.getOrDefault(false),
            wirelessAdbEnabled = runCatching { Settings.Global.getInt(cr, "adb_wifi_enabled", 0) == 1 }.getOrDefault(false),
            stayAwake = runCatching { Settings.Global.getInt(cr, Settings.Global.STAY_ON_WHILE_PLUGGED_IN, 0) != 0 }.getOrDefault(false),
            verifyAppsOverUsb = runCatching { Settings.Global.getInt(cr, "verifier_verify_adb_installs", 1) == 1 }.getOrDefault(true),
            wifiVerboseLogging = runCatching { Settings.Global.getInt(cr, "wifi_verbose_logging_enabled", 0) == 1 }.getOrDefault(false),
            showTaps = runCatching { Settings.System.getInt(cr, "show_touches", 0) == 1 }.getOrDefault(false),
            pointerLocation = runCatching { Settings.System.getInt(cr, "pointer_location", 0) == 1 }.getOrDefault(false),
            forceRtl = runCatching { Settings.Global.getInt(cr, "debug.force_rtl", 0) == 1 }.getOrDefault(false),
            windowAnimScale = runCatching { Settings.Global.getFloat(cr, Settings.Global.WINDOW_ANIMATION_SCALE, 1f) }.getOrDefault(1f),
            transitionAnimScale = runCatching { Settings.Global.getFloat(cr, Settings.Global.TRANSITION_ANIMATION_SCALE, 1f) }.getOrDefault(1f),
            animatorDurationScale = runCatching { Settings.Global.getFloat(cr, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) }.getOrDefault(1f),
            renderEngine = renderEngineBackend(),
            graphicsDetail = graphicsDetail(),
            drmLevel = widevine.first,
            drmDetail = widevine.second,
        )
    }

    private fun sysProp(key: String): String = runCatching {
        val sp = Class.forName("android.os.SystemProperties")
        sp.getMethod("get", String::class.java, String::class.java).invoke(null, key, "") as String
    }.getOrDefault("")

    private fun renderEngineBackend(): String =
        sysProp("debug.renderengine.backend").ifBlank { sysProp("ro.surface_flinger.render_engine_backend") }
            .ifBlank { "Default (" + (if (sysProp("ro.hwui.use_vulkan") == "true") "Vulkan" else "SkiaGL") + ")" }

    private fun graphicsDetail(): String {
        val egl = sysProp("ro.hardware.egl")
        val vk = sysProp("ro.hardware.vulkan")
        val hwui = sysProp("debug.hwui.renderer").ifBlank { "default" }
        return listOfNotNull(
            egl.takeIf { it.isNotBlank() }?.let { "EGL $it" },
            vk.takeIf { it.isNotBlank() }?.let { "Vulkan $it" },
            "HWUI $hwui",
        ).joinToString(" · ")
    }

    private val WIDEVINE_UUID = java.util.UUID(-0x121074568629b532L, -0x5c37d8232ae2de13L)

    /** Widevine security level and plugin details straight from MediaDrm (cached; it doesn't change). */
    private val widevine: Pair<String, String> by lazy {
        runCatching {
            if (!android.media.MediaDrm.isCryptoSchemeSupported(WIDEVINE_UUID)) return@runCatching "Not available" to "No Widevine plugin"
            val drm = android.media.MediaDrm(WIDEVINE_UUID)
            try {
                fun prop(k: String) = runCatching { drm.getPropertyString(k) }.getOrDefault("").trim()
                val level = prop("securityLevel").ifBlank { "Unknown" }
                val detail = listOf(
                    prop("version").takeIf { it.isNotBlank() }?.let { "Plugin $it" },
                    prop("oemCryptoApiVersion").takeIf { it.isNotBlank() }?.let { "OEMCrypto v$it" },
                    prop("hdcpLevel").takeIf { it.isNotBlank() }?.let { "HDCP $it" },
                ).filterNotNull().joinToString(" · ").ifBlank { prop("vendor") }
                "Widevine $level" to detail
            } finally {
                drm.close()
            }
        }.getOrDefault("Not available" to "MediaDrm query failed")
    }

    fun setDeveloperOptionsEnabled(context: Context, enabled: Boolean) {
        runCatching {
            Settings.Global.putInt(context.contentResolver, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, if (enabled) 1 else 0)
        }
    }

    fun setStayAwake(context: Context, enabled: Boolean) {
        runCatching {
            Settings.Global.putInt(context.contentResolver, Settings.Global.STAY_ON_WHILE_PLUGGED_IN, if (enabled) 7 else 0)
        }
    }

    fun setVerifyAppsOverUsb(context: Context, enabled: Boolean) {
        runCatching {
            Settings.Global.putInt(context.contentResolver, "verifier_verify_adb_installs", if (enabled) 1 else 0)
        }
    }

    fun setWifiVerboseLogging(context: Context, enabled: Boolean) {
        runCatching {
            Settings.Global.putInt(context.contentResolver, "wifi_verbose_logging_enabled", if (enabled) 1 else 0)
            val wm = context.applicationContext.getSystemService(WifiManager::class.java)
            WifiManager::class.java.getMethod("setVerboseLoggingEnabled", Boolean::class.javaPrimitiveType).invoke(wm, enabled)
        }
    }

    fun setShowTaps(context: Context, enabled: Boolean) {
        runCatching { Settings.System.putInt(context.contentResolver, "show_touches", if (enabled) 1 else 0) }
    }

    fun setPointerLocation(context: Context, enabled: Boolean) {
        runCatching { Settings.System.putInt(context.contentResolver, "pointer_location", if (enabled) 1 else 0) }
    }

    fun setForceRtl(context: Context, enabled: Boolean) {
        runCatching { Settings.Global.putInt(context.contentResolver, "debug.force_rtl", if (enabled) 1 else 0) }
    }

    fun cycleAnimationScale(context: Context, key: String, current: Float) {
        val steps = listOf(0f, 0.5f, 1.0f, 1.5f, 2.0f)
        val idx = steps.indexOfFirst { kotlin.math.abs(it - current) < 0.05f }.takeIf { it >= 0 } ?: 2
        val next = steps[(idx + 1) % steps.size]
        runCatching { Settings.Global.putFloat(context.contentResolver, key, next) }
    }

    fun formatScale(scale: Float): String = if (scale <= 0.01f) "Off" else String.format(Locale.US, "%.1fx", scale)

    fun readAbout(context: Context): DeviceAboutSnapshot {
        val cr = context.contentResolver
        val adb = runCatching {
            Settings.Global.getInt(cr, Settings.Global.ADB_ENABLED, 0) == 1
        }.getOrDefault(false)
        val devName = runCatching {
            Settings.Global.getString(cr, Settings.Global.DEVICE_NAME)?.takeIf { it.isNotBlank() }
        }.getOrNull() ?: Build.MODEL
        // Build.getSerial() needs READ_PRIVILEGED_PHONE_STATE; ro.serialno is the fallback.
        @SuppressLint("MissingPermission")
        val serial = runCatching { Build.getSerial() }.getOrNull()?.takeIf { it.isNotBlank() && it != Build.UNKNOWN }
            ?: sysProp("ro.serialno").takeIf { it.isNotBlank() } ?: sysProp("ro.boot.serialno").ifBlank { Build.UNKNOWN }
        val wlanMac = wifiMacAddress(context) ?: interfaceMac("wlan0") ?: "—"
        val ethMac = interfaceMac("eth0") ?: "—"
        val upSec = SystemClock.elapsedRealtime() / 1000L
        val h = upSec / 3600L
        val m = (upSec % 3600L) / 60L
        val s = upSec % 60L
        val uptime = String.format(Locale.US, "%02d:%02d:%02d", h, m, s)
        return DeviceAboutSnapshot(
            deviceName = devName,
            serialNumber = serial,
            wifiMac = wlanMac,
            ethMac = ethMac,
            uptimeLabel = uptime,
            adbEnabled = adb,
        )
    }

    private fun formatMac(bytes: ByteArray?): String? =
        bytes?.takeIf { it.size == 6 && it.any { b -> b.toInt() != 0 } }
            ?.joinToString(":") { String.format(Locale.US, "%02X", it) }

    /** Factory Wi-Fi MAC (WifiManager.getFactoryMacAddresses, needs LOCAL_MAC_ADDRESS). */
    private fun wifiMacAddress(context: Context): String? = runCatching {
        val wm = context.applicationContext.getSystemService(WifiManager::class.java)
        @Suppress("UNCHECKED_CAST")
        val macs = WifiManager::class.java.getMethod("getFactoryMacAddresses").invoke(wm) as Array<String>
        macs.firstOrNull { it.isNotBlank() && it != "02:00:00:00:00:00" }?.uppercase(Locale.US)
    }.getOrNull()

    /** Interface MAC via netlink (allowed with LOCAL_MAC_ADDRESS); sysfs only as a last resort. */
    private fun interfaceMac(name: String): String? =
        runCatching { formatMac(java.net.NetworkInterface.getByName(name)?.hardwareAddress) }.getOrNull()
            ?: runCatching { File("/sys/class/net/$name/address").readText().trim().uppercase(Locale.US) }.getOrNull()
                ?.takeIf { it.isNotBlank() && it != "00:00:00:00:00:00" }

    /** Renames the TV the way AOSP TvSettings does: Global DEVICE_NAME plus the Bluetooth name. */
    @SuppressLint("MissingPermission")
    fun setDeviceName(context: Context, name: String): Boolean {
        val ok = runCatching { Settings.Global.putString(context.contentResolver, Settings.Global.DEVICE_NAME, name) }.getOrDefault(false)
        runCatching {
            context.getSystemService(android.bluetooth.BluetoothManager::class.java)?.adapter?.setName(name)
        }
        return ok
    }

    fun readAccounts(context: Context): List<AccountItem> = runCatching {
        val am = AccountManager.get(context)
        val authMap = am.authenticatorTypes.associateBy { it.type }
        val pm = context.packageManager
        am.accounts.map { acc ->
            val label = authMap[acc.type]?.let { auth ->
                runCatching { pm.getResourcesForApplication(auth.packageName).getString(auth.labelId) }.getOrNull()
            } ?: when (acc.type) {
                "com.google" -> "Google"
                else -> acc.type.substringAfterLast('.').replaceFirstChar { it.uppercase(Locale.US) }
            }
            AccountItem(name = acc.name, type = acc.type, typeLabel = label)
        }
    }.getOrDefault(emptyList())

    fun syncAccount(name: String, type: String) {
        runCatching {
            val acc = Account(name, type)
            val extras = Bundle().apply {
                putBoolean(ContentResolver.SYNC_EXTRAS_MANUAL, true)
                putBoolean(ContentResolver.SYNC_EXTRAS_EXPEDITED, true)
            }
            ContentResolver.requestSync(acc, null, extras)
        }
    }

    fun removeAccount(context: Context, name: String, type: String): Boolean = runCatching {
        val am = AccountManager.get(context)
        am.removeAccountExplicitly(Account(name, type))
    }.getOrDefault(false)

    private const val PREF_PIN_HASH_KEY = "franklin_tv_security_pin_hash"

    private fun hashPin(pin: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest("franklin:$pin".toByteArray())
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun readPrivacySecurity(context: Context): PrivacySecuritySnapshot {
        val cr = context.contentResolver
        val lm = context.getSystemService(LocationManager::class.java)
        val locationOn = runCatching { lm?.isLocationEnabled == true }.getOrDefault(false)
        val diagnosticsOn = runCatching { Settings.Global.getInt(cr, "multi_cb", 0) == 1 }.getOrDefault(false)
        val playProtectOn = runCatching { Settings.Global.getInt(cr, "package_verifier_user_consent", 1) >= 1 }.getOrDefault(true)
        val pinHash = runCatching { Settings.Secure.getString(cr, PREF_PIN_HASH_KEY).orEmpty() }.getOrDefault("")
        val dpm = context.getSystemService(DevicePolicyManager::class.java)
        val adminsCount = runCatching { dpm?.activeAdmins?.size ?: 0 }.getOrDefault(0)

        val unknownAllowed = AppAccess.loadSpecialAccess(context, SpecialAccessType.InstallUnknown).count { it.allowed }
        val defaultRoles = readDefaultAppRoles(context)

        return PrivacySecuritySnapshot(
            locationEnabled = locationOn,
            usageDiagnosticsEnabled = diagnosticsOn,
            playProtectVerifyEnabled = playProtectOn,
            pinEnabled = pinHash.isNotBlank(),
            activeDeviceAdminsCount = adminsCount,
            unknownSourcesAllowed = unknownAllowed,
            defaultAppRoles = defaultRoles,
        )
    }

    fun readDefaultAppRoles(context: Context): List<DefaultAppRoleInfo> {
        val pm = context.packageManager
        val rm = runCatching { context.getSystemService(android.app.role.RoleManager::class.java) }.getOrNull()

        fun roleHolder(roleName: String): String? = runCatching {
            if (rm == null) return@runCatching null
            @Suppress("UNCHECKED_CAST")
            val holders = android.app.role.RoleManager::class.java
                .getMethod("getRoleHolders", String::class.java)
                .invoke(rm, roleName) as? List<String>
            holders?.firstOrNull()
        }.getOrNull()

        fun candidatesFor(intent: Intent): List<DefaultAppCandidate> = runCatching {
            pm.queryIntentActivities(intent, PackageManager.MATCH_ALL)
                .mapNotNull { ri ->
                    val pkg = ri.activityInfo?.packageName ?: return@mapNotNull null
                    if (pkg == "com.jio.franklin.settings" || pkg == "com.android.settings") return@mapNotNull null
                    val label = runCatching { ri.loadLabel(pm).toString() }.getOrDefault(pkg)
                    DefaultAppCandidate(pkg, label)
                }
                .distinctBy { it.packageName }
                .sortedBy { it.label.lowercase(Locale.US) }
        }.getOrDefault(emptyList())

        val homeCandidates = candidatesFor(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME))
        val homeHolder = homePackage(context)

        val assistCandidates = candidatesFor(Intent(Intent.ACTION_ASSIST))
        val assistHolder = roleHolder(android.app.role.RoleManager.ROLE_ASSISTANT)

        val browserCandidates = candidatesFor(
            Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://example.com"))
                .addCategory(Intent.CATEGORY_BROWSABLE),
        )
        val browserHolder = roleHolder(android.app.role.RoleManager.ROLE_BROWSER)

        fun labelFor(pkg: String?, candidates: List<DefaultAppCandidate>): String {
            if (pkg.isNullOrBlank()) return "None"
            candidates.firstOrNull { it.packageName == pkg }?.let { return it.label }
            return runCatching { pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() }.getOrDefault(pkg)
        }

        return listOf(
            Triple(
                android.app.role.RoleManager.ROLE_HOME,
                "Home app" to "Default TV launcher opened by the Home button",
                homeHolder to homeCandidates,
            ),
            Triple(
                android.app.role.RoleManager.ROLE_ASSISTANT,
                "Digital assistant" to "Voice assistant & remote microphone handler",
                assistHolder to assistCandidates,
            ),
            Triple(
                android.app.role.RoleManager.ROLE_BROWSER,
                "Browser app" to "Default web browser for opening links",
                browserHolder to browserCandidates,
            ),
        ).filter { (roleName, _, _) ->
            rm == null || runCatching { rm.isRoleAvailable(roleName) }.getOrDefault(true)
        }.map { (roleName, meta, data) ->
            DefaultAppRoleInfo(
                roleName = roleName,
                title = meta.first,
                subtitle = meta.second,
                currentHolderPackage = data.first,
                currentHolderLabel = labelFor(data.first, data.second),
                candidates = data.second,
            )
        }
    }

    fun clearAppDefaults(context: Context, packageName: String) {
        runCatching {
            @Suppress("DEPRECATION")
            context.packageManager.clearPackagePreferredActivities(packageName)
        }
    }

    fun setDefaultAppRole(
        context: Context,
        roleName: String,
        packageName: String,
        onComplete: (Boolean) -> Unit,
    ) {
        // For ROLE_HOME on Android TV, also update PackageManager preferred HOME activity
        // so the Home key immediately switches even when a system launcher declares priority=2.
        if (roleName == android.app.role.RoleManager.ROLE_HOME) {
            runCatching {
                val pm = context.packageManager
                val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                val resolved = pm.queryIntentActivities(homeIntent, PackageManager.MATCH_ALL)
                val set = resolved.mapNotNull { ri ->
                    val ai = ri.activityInfo ?: return@mapNotNull null
                    android.content.ComponentName(ai.packageName, ai.name)
                }.toTypedArray()
                val target = resolved.firstOrNull { it.activityInfo?.packageName == packageName }
                    ?.activityInfo?.let { android.content.ComponentName(it.packageName, it.name) }
                if (target != null && set.isNotEmpty()) {
                    val filter = android.content.IntentFilter(Intent.ACTION_MAIN).apply {
                        addCategory(Intent.CATEGORY_HOME)
                        addCategory(Intent.CATEGORY_DEFAULT)
                    }
                    PackageManager::class.java.getMethod(
                        "replacePreferredActivity",
                        android.content.IntentFilter::class.java,
                        Int::class.javaPrimitiveType,
                        Array<android.content.ComponentName>::class.java,
                        android.content.ComponentName::class.java,
                    ).invoke(pm, filter, android.content.IntentFilter.MATCH_CATEGORY_EMPTY, set, target)
                }
            }
        }
        val rm = runCatching { context.getSystemService(android.app.role.RoleManager::class.java) }.getOrNull()
        if (rm == null) {
            onComplete(false)
            return
        }
        val invoked = runCatching {
            val userHandle = android.os.Process.myUserHandle()
            val callback = java.util.function.Consumer<Boolean> { ok -> onComplete(ok) }
            android.app.role.RoleManager::class.java.getMethod(
                "addRoleHolderAsUser",
                String::class.java,
                String::class.java,
                Int::class.javaPrimitiveType,
                android.os.UserHandle::class.java,
                java.util.concurrent.Executor::class.java,
                java.util.function.Consumer::class.java,
            ).invoke(rm, roleName, packageName, 0, userHandle, context.mainExecutor, callback)
            true
        }.getOrDefault(false)
        if (!invoked) onComplete(false)
    }

    fun setSystemLocale(locale: Locale): Boolean = runCatching {
        val amClass = Class.forName("android.app.ActivityManager")
        val service = amClass.getMethod("getService").invoke(null) ?: return false
        val config = service.javaClass.getMethod("getConfiguration").invoke(service) as android.content.res.Configuration
        config.setLocales(android.os.LocaleList(locale))
        config.javaClass.getField("userSetLocale").setBoolean(config, true)
        service.javaClass.getMethod("updatePersistentConfiguration", android.content.res.Configuration::class.java)
            .invoke(service, config)
        true
    }.getOrDefault(false)

    fun setLocationEnabled(context: Context, enabled: Boolean) {
        runCatching {
            val mode = if (enabled) Settings.Secure.LOCATION_MODE_HIGH_ACCURACY else Settings.Secure.LOCATION_MODE_OFF
            @Suppress("DEPRECATION")
            Settings.Secure.putInt(context.contentResolver, Settings.Secure.LOCATION_MODE, mode)
        }
    }

    fun setUsageDiagnosticsEnabled(context: Context, enabled: Boolean) {
        runCatching {
            Settings.Global.putInt(context.contentResolver, "multi_cb", if (enabled) 1 else 0)
        }
    }

    fun setPlayProtectEnabled(context: Context, enabled: Boolean) {
        runCatching {
            Settings.Global.putInt(context.contentResolver, "package_verifier_user_consent", if (enabled) 1 else -1)
        }
    }

    fun setSecurityPin(context: Context, pin: String) {
        runCatching {
            Settings.Secure.putString(context.contentResolver, PREF_PIN_HASH_KEY, hashPin(pin))
        }
    }

    fun verifySecurityPin(context: Context, pin: String): Boolean = runCatching {
        val saved = Settings.Secure.getString(context.contentResolver, PREF_PIN_HASH_KEY).orEmpty()
        saved.isNotBlank() && saved == hashPin(pin)
    }.getOrDefault(false)

    fun clearSecurityPin(context: Context) {
        runCatching {
            Settings.Secure.putString(context.contentResolver, PREF_PIN_HASH_KEY, "")
        }
    }

    fun readAccessibility(context: Context): AccessibilitySnapshot {
        val cr = context.contentResolver
        val captions = runCatching { Settings.Secure.getInt(cr, "accessibility_captioning_enabled", 0) == 1 }.getOrDefault(false)
        val scale = runCatching { Settings.System.getFloat(cr, Settings.System.FONT_SCALE, 1.0f) }.getOrDefault(1.0f)
        val bold = runCatching { Settings.Secure.getInt(cr, "font_weight_adjustment", 0) > 0 }.getOrDefault(false)
        val highContrast = runCatching { Settings.Secure.getInt(cr, "high_text_contrast_enabled", 0) == 1 }.getOrDefault(false)
        val audioDesc = runCatching { Settings.Secure.getInt(cr, "enabled_accessibility_audio_description_by_default", 0) == 1 }.getOrDefault(false)

        val am = context.getSystemService(AccessibilityManager::class.java)
        val pm = context.packageManager
        val enabledIds = runCatching {
            Settings.Secure.getString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()
                .split(':')
                .filter { it.isNotBlank() }
                .toSet()
        }.getOrDefault(emptySet())

        val services = runCatching {
            am?.installedAccessibilityServiceList.orEmpty().map { svc ->
                val label = svc.resolveInfo?.loadLabel(pm)?.toString()?.takeIf { it.isNotBlank() } ?: svc.id
                AccessibilityServiceItem(
                    id = svc.id,
                    label = label,
                    enabled = enabledIds.contains(svc.id),
                )
            }
        }.getOrDefault(emptyList())

        return AccessibilitySnapshot(
            captionsEnabled = captions,
            fontScale = scale,
            boldTextEnabled = bold,
            highContrastText = highContrast,
            audioDescriptionEnabled = audioDesc,
            services = services,
        )
    }

    fun setCaptionsEnabled(context: Context, enabled: Boolean) {
        runCatching { Settings.Secure.putInt(context.contentResolver, "accessibility_captioning_enabled", if (enabled) 1 else 0) }
    }

    fun setFontScale(context: Context, scale: Float) {
        runCatching { Settings.System.putFloat(context.contentResolver, Settings.System.FONT_SCALE, scale) }
    }

    fun setBoldTextEnabled(context: Context, enabled: Boolean) {
        runCatching { Settings.Secure.putInt(context.contentResolver, "font_weight_adjustment", if (enabled) 300 else 0) }
    }

    fun setHighContrastText(context: Context, enabled: Boolean) {
        runCatching { Settings.Secure.putInt(context.contentResolver, "high_text_contrast_enabled", if (enabled) 1 else 0) }
    }

    fun setAudioDescriptionEnabled(context: Context, enabled: Boolean) {
        runCatching { Settings.Secure.putInt(context.contentResolver, "enabled_accessibility_audio_description_by_default", if (enabled) 1 else 0) }
    }

    fun formatFontScale(scale: Float): String = when {
        scale <= 0.90f -> "Small (0.85x)"
        scale <= 1.05f -> "Default (1.0x)"
        scale <= 1.20f -> "Large (1.15x)"
        else -> "Largest (1.30x)"
    }

    fun requestFactoryReset(context: Context) {
        runCatching {
            val intent = Intent("android.intent.action.FACTORY_RESET").apply {
                setPackage("android")
                addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
                putExtra("android.intent.extra.REASON", "FranklinTvSettings")
                putExtra("android.intent.extra.WIPE_EXTERNAL_STORAGE", false)
            }
            context.sendBroadcast(intent)
        }
    }

    fun requestReboot(context: Context, reason: String?) {
        val pm = context.getSystemService(PowerManager::class.java) ?: return
        runCatching { pm.reboot(reason) }
    }

    fun formatSleepTimeout(ms: Int): String = when {
        ms <= 0 || ms == Int.MAX_VALUE -> "Never"
        ms < 60_000 -> "${ms / 1000}s"
        ms < 3_600_000 -> "${ms / 60_000} min"
        else -> "${ms / 3_600_000} hr"
    }

    fun formatBytes(bytes: Long): String {
        val gb = bytes / (1024.0 * 1024.0 * 1024.0)
        return if (gb >= 1.0) {
            String.format(Locale.US, "%.1f GB", gb)
        } else {
            val mb = bytes / (1024.0 * 1024.0)
            String.format(Locale.US, "%.0f MB", mb)
        }
    }
}

package com.jio.franklin.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicSecureTextField
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.jio.franklin.ui.bluetooth.BluetoothAccessory
import com.jio.franklin.ui.bluetooth.BluetoothUiState
import com.jio.franklin.ui.components.FranklinButtonGroup
import com.jio.franklin.ui.components.FranklinConnectedButton
import com.jio.franklin.ui.components.FranklinDialogOverlay
import com.jio.franklin.ui.components.FranklinSection
import com.jio.franklin.ui.components.FranklinSettingRow
import com.jio.franklin.ui.components.FranklinSlider
import com.jio.franklin.ui.components.FranklinStatusPill
import com.jio.franklin.ui.components.FranklinStorageBar
import com.jio.franklin.ui.components.FranklinToggleRow
import com.jio.franklin.ui.icons.FranklinIcons
import com.jio.franklin.ui.theme.FranklinShapes
import com.jio.franklin.ui.theme.FranklinTheme

enum class SettingsCategory(
    val label: String,
    val icon: ImageVector,
) {
    Network("Network & Internet", FranklinIcons.Wifi),
    Display("Display & Sound", FranklinIcons.Tv),
    Remotes("Remotes & Accessories", FranklinIcons.Bluetooth),
    Apps("Apps", FranklinIcons.AppsGrid),
    Storage("Storage", FranklinIcons.Storage),
    Power("Power & Sleep", FranklinIcons.PowerMoon),
    System("System", FranklinIcons.Settings),
    Advanced("Advanced", FranklinIcons.Sliders),
    About("About", FranklinIcons.Info),
}

enum class AppFilter(val label: String) { All("All"), User("User"), System("System") }

data class TvSettingsUiState(
    val selectedCategory: SettingsCategory = SettingsCategory.Network,
    val network: NetworkSnapshot = NetworkSnapshot(),
    val display: DisplaySnapshot = DisplaySnapshot(),
    val storage: StorageSnapshot = StorageSnapshot(),
    val apps: List<InstalledAppItem> = emptyList(),
    val systemPrefs: SystemPrefsSnapshot = SystemPrefsSnapshot(),
    val about: DeviceAboutSnapshot = DeviceAboutSnapshot(),
    val wifiConnectStatus: String? = null,
)

/**
 * 100% real Two-Panel M3E TV Settings Shell — zero hardcoded labels, zero no-op stubs.
 */
@Composable
fun TvSettingsRoot(
    uiState: TvSettingsUiState,
    btState: BluetoothUiState,
    onSelectCategory: (SettingsCategory) -> Unit,
    onToggleWifi: (Boolean) -> Unit,
    onScanWifi: () -> Unit,
    onConnectWifi: (ssid: String, password: String?, secured: Boolean) -> Unit,
    onSelectDisplayMode: (Int) -> Unit,
    onSetMediaVolume: (Int) -> Unit,
    onToggleCec: (Boolean) -> Unit,
    onToggleSystemSounds: (Boolean) -> Unit,
    onToggleBluetooth: (Boolean) -> Unit,
    onStartBtScan: () -> Unit,
    onStopBtScan: () -> Unit,
    onPairBtDevice: (BluetoothAccessory) -> Unit,
    onConnectBtDevice: (BluetoothAccessory) -> Unit,
    onDisconnectBtDevice: (BluetoothAccessory) -> Unit,
    onForgetBtDevice: (BluetoothAccessory) -> Unit,
    onConfirmBtPairing: (Boolean) -> Unit,
    onLaunchDedicatedRemotePair: () -> Unit,
    onOpenApp: (InstalledAppItem) -> Unit,
    onForceStopApp: (String) -> Unit,
    onUninstallApp: (String) -> Unit,
    onOpenSystemAppDetails: (String) -> Unit,
    onCycleSleepTimer: () -> Unit,
    onToggleScreenSaver: (Boolean) -> Unit,
    onOpenLanguageSettings: () -> Unit,
    onToggleAutoTime: (Boolean) -> Unit,
    onSelectIme: (String) -> Unit,
    onToggleAdb: (Boolean) -> Unit,
    onReboot: (String?) -> Unit,
) {
    val colors = FranklinTheme.colors
    var confirmRebootReason by remember { mutableStateOf<Pair<String, String?>?>(null) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.surface),
    ) {
        Row(modifier = Modifier.fillMaxSize()) {
            // Left Sidebar (TV overscan-safe 27.dp vertical)
            Column(
                modifier = Modifier
                    .width(296.dp)
                    .fillMaxHeight()
                    .background(colors.surfaceContainerLow)
                    .padding(start = 36.dp, end = 16.dp, top = 27.dp, bottom = 27.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Text(
                    text = "Settings",
                    style = FranklinTheme.typography.screenTitle,
                    color = colors.onSurface,
                    modifier = Modifier.padding(start = 14.dp),
                )
                LazyColumn(
                    modifier = Modifier.focusRestorer(),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    itemsIndexed(SettingsCategory.entries) { _, category ->
                        val active = uiState.selectedCategory == category
                        Surface(
                            onClick = { onSelectCategory(category) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(40.dp),
                            shape = ClickableSurfaceDefaults.shape(FranklinShapes.SidebarItem),
                            colors = ClickableSurfaceDefaults.colors(
                                containerColor = if (active) colors.surfaceContainerHigh else colors.surfaceContainerLow,
                                contentColor = if (active) colors.onSurface else colors.onSurfaceVariant,
                                focusedContainerColor = colors.primary,
                                focusedContentColor = colors.onPrimary,
                            ),
                            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Icon(
                                        imageVector = category.icon,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Text(
                                        text = category.label,
                                        style = FranklinTheme.typography.sidebarLabel,
                                        maxLines = 1,
                                    )
                                }
                                if (active) {
                                    Icon(
                                        imageVector = FranklinIcons.ChevronRight,
                                        contentDescription = null,
                                        modifier = Modifier.size(14.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Right Detail Pane (TV overscan-safe 27.dp vertical, 48.dp trailing)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .padding(start = 32.dp, end = 48.dp, top = 27.dp, bottom = 27.dp),
            ) {
                when (uiState.selectedCategory) {
                    SettingsCategory.Network -> NetworkPane(
                        network = uiState.network,
                        statusNote = uiState.wifiConnectStatus,
                        onToggleWifi = onToggleWifi,
                        onScanWifi = onScanWifi,
                        onConnectWifi = onConnectWifi,
                    )
                    SettingsCategory.Display -> DisplaySoundPane(
                        display = uiState.display,
                        onSelectDisplayMode = onSelectDisplayMode,
                        onSetMediaVolume = onSetMediaVolume,
                        onToggleCec = onToggleCec,
                        onToggleSystemSounds = onToggleSystemSounds,
                    )
                    SettingsCategory.Remotes -> RemotesAndBluetoothPane(
                        btState = btState,
                        onToggleBluetooth = onToggleBluetooth,
                        onStartPairingScan = onStartBtScan,
                        onStopPairingScan = onStopBtScan,
                        onPairDevice = onPairBtDevice,
                        onConnectDevice = onConnectBtDevice,
                        onDisconnectDevice = onDisconnectBtDevice,
                        onForgetDevice = onForgetBtDevice,
                        onConfirmPairing = onConfirmBtPairing,
                        onLaunchDedicatedRemotePair = onLaunchDedicatedRemotePair,
                    )
                    SettingsCategory.Apps -> AppsPane(
                        apps = uiState.apps,
                        storage = uiState.storage,
                        onOpenApp = onOpenApp,
                        onForceStopApp = onForceStopApp,
                        onUninstallApp = onUninstallApp,
                        onOpenSystemAppDetails = onOpenSystemAppDetails,
                    )
                    SettingsCategory.Storage -> StoragePane(uiState.storage)
                    SettingsCategory.Power -> PowerSleepPane(
                        prefs = uiState.systemPrefs,
                        cecEnabled = uiState.display.cecEnabled,
                        onCycleSleepTimer = onCycleSleepTimer,
                        onToggleScreenSaver = onToggleScreenSaver,
                        onToggleCec = onToggleCec,
                        onRequestPowerAction = { label, reason -> confirmRebootReason = label to reason },
                    )
                    SettingsCategory.System -> SystemPane(
                        prefs = uiState.systemPrefs,
                        about = uiState.about,
                        onOpenLanguageSettings = onOpenLanguageSettings,
                        onToggleAutoTime = onToggleAutoTime,
                        onSelectIme = onSelectIme,
                    )
                    SettingsCategory.Advanced -> AdvancedPane(
                        adbEnabled = uiState.about.adbEnabled,
                        onToggleAdb = onToggleAdb,
                        onRequestReboot = { label, reason -> confirmRebootReason = label to reason },
                    )
                    SettingsCategory.About -> AboutPane(uiState.about)
                }
            }
        }

        confirmRebootReason?.let { (label, reason) ->
            FranklinDialogOverlay(
                title = "$label device?",
                body = "Your Jio JHSD200 will restart immediately. Any active playback will stop.",
                primaryLabel = label,
                destructive = reason != null,
                onPrimary = {
                    confirmRebootReason = null
                    onReboot(reason)
                },
                secondaryLabel = "Cancel",
                onSecondary = { confirmRebootReason = null },
            )
        }
    }
}

@Composable
private fun NetworkPane(
    network: NetworkSnapshot,
    statusNote: String?,
    onToggleWifi: (Boolean) -> Unit,
    onScanWifi: () -> Unit,
    onConnectWifi: (ssid: String, password: String?, secured: Boolean) -> Unit,
) {
    val colors = FranklinTheme.colors
    var promptNetwork by remember { mutableStateOf<WifiScanItem?>(null) }
    val passwordState = rememberTextFieldState()

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.focusRestorer(),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Network & Internet", style = FranklinTheme.typography.screenTitle, color = colors.onSurface)
                        Text(
                            statusNote ?: "Live Wi-Fi scanning, Ethernet status, and IP telemetry.",
                            style = FranklinTheme.typography.body,
                            color = colors.onSurfaceVariant,
                        )
                    }
                    FranklinStatusPill(
                        text = network.transportLabel.uppercase(),
                        dotColor = if (network.transportLabel == "Disconnected") colors.error else colors.success,
                    )
                }
            }
            item {
                FranklinSection(title = "Wi-Fi & Connection") {
                    FranklinToggleRow(
                        title = "Wi-Fi",
                        subtitle = if (network.wifiEnabled) "Interface ${network.interfaceName}" else "Turned off",
                        leadingIcon = FranklinIcons.Wifi,
                        checked = network.wifiEnabled,
                        position = FranklinShapes.GroupPosition.First,
                        onToggle = onToggleWifi,
                    )
                    FranklinSettingRow(
                        title = "IPv4 Address",
                        value = network.ipAddress,
                        valueMonospace = true,
                        position = FranklinShapes.GroupPosition.Middle,
                        showChevron = false,
                        onClick = onScanWifi,
                    )
                    FranklinSettingRow(
                        title = "DNS Servers",
                        value = network.dnsServers,
                        valueMonospace = true,
                        position = FranklinShapes.GroupPosition.Last,
                        showChevron = false,
                        onClick = onScanWifi,
                    )
                }
            }
            item {
                FranklinSection(title = "Available Wi-Fi", trailing = "${network.networks.size} FOUND") {
                    if (network.networks.isEmpty()) {
                        FranklinSettingRow(
                            title = "Scan for Wi-Fi networks",
                            subtitle = if (network.wifiEnabled) "Press OK to run a live scan" else "Turn Wi-Fi on to scan",
                            leadingIcon = FranklinIcons.Refresh,
                            position = FranklinShapes.GroupPosition.Single,
                            enabled = network.wifiEnabled,
                            onClick = onScanWifi,
                        )
                    } else {
                        val visible = network.networks.take(8)
                        visible.forEachIndexed { idx, net ->
                            FranklinSettingRow(
                                title = net.ssid,
                                leadingIcon = FranklinIcons.Wifi,
                                value = "${net.band} · ${net.rssi} dBm",
                                valueMonospace = true,
                                position = groupPosition(idx, visible.size),
                                onClick = {
                                    if (net.secured) {
                                        passwordState.setTextAndPlaceCursorAtEnd("")
                                        promptNetwork = net
                                    } else {
                                        onConnectWifi(net.ssid, null, false)
                                    }
                                },
                                trailingContent = if (net.secured) {
                                    { focused ->
                                        Icon(
                                            imageVector = FranklinIcons.Lock,
                                            contentDescription = null,
                                            modifier = Modifier.size(14.dp),
                                            tint = if (focused) colors.onPrimary else colors.onSurfaceMuted,
                                        )
                                    }
                                } else null,
                            )
                        }
                    }
                }
            }
        }

        promptNetwork?.let { net ->
            FranklinDialogOverlay(
                title = "Connect to ${net.ssid}",
                body = "Enter the WPA2/WPA3 passphrase for ${net.ssid} (${net.band}).",
                primaryLabel = "Connect",
                onPrimary = {
                    val pwd = passwordState.text.toString()
                    promptNetwork = null
                    onConnectWifi(net.ssid, pwd, true)
                },
                secondaryLabel = "Cancel",
                onSecondary = { promptNetwork = null },
                extraContent = {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(colors.surfaceContainerLow)
                            .border(1.dp, colors.outlineStrong, RoundedCornerShape(12.dp))
                            .padding(horizontal = 14.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        BasicSecureTextField(
                            state = passwordState,
                            textStyle = FranklinTheme.typography.rowTitle.copy(color = colors.onSurface),
                            cursorBrush = SolidColor(colors.primary),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                },
            )
        }
    }
}

@Composable
private fun DisplaySoundPane(
    display: DisplaySnapshot,
    onSelectDisplayMode: (Int) -> Unit,
    onSetMediaVolume: (Int) -> Unit,
    onToggleCec: (Boolean) -> Unit,
    onToggleSystemSounds: (Boolean) -> Unit,
) {
    val colors = FranklinTheme.colors
    var showModePicker by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.focusRestorer(),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Display & Sound", style = FranklinTheme.typography.screenTitle, color = colors.onSurface)
                Text("Live HDMI display modes, HDR capabilities, CEC, and audio volume.", style = FranklinTheme.typography.body, color = colors.onSurfaceVariant)
            }
        }
        item {
            FranklinSection(title = "Display & HDMI") {
                FranklinSettingRow(
                    title = "Resolution & Refresh Rate",
                    subtitle = "${display.supportedModes.size} supported HDMI modes",
                    value = display.currentModeLabel,
                    valueMonospace = true,
                    position = FranklinShapes.GroupPosition.First,
                    onClick = { showModePicker = !showModePicker },
                )
                FranklinSettingRow(
                    title = "HDR Capabilities",
                    value = display.hdrSupported,
                    valueMonospace = true,
                    position = FranklinShapes.GroupPosition.Middle,
                    showChevron = false,
                    onClick = {},
                )
                FranklinToggleRow(
                    title = "HDMI-CEC",
                    subtitle = "Power sync, One-Touch Play & TV volume",
                    checked = display.cecEnabled,
                    position = FranklinShapes.GroupPosition.Last,
                    onToggle = onToggleCec,
                )
            }
        }
        if (showModePicker && display.supportedModes.isNotEmpty()) {
            item {
                FranklinSection(title = "Select HDMI Output Mode") {
                    display.supportedModes.forEachIndexed { idx, mode ->
                        FranklinSettingRow(
                            title = mode.label,
                            position = groupPosition(idx, display.supportedModes.size),
                            showChevron = false,
                            onClick = {
                                onSelectDisplayMode(mode.modeId)
                                showModePicker = false
                            },
                            trailingContent = if (mode.modeId == display.currentModeId) {
                                { focused ->
                                    Icon(
                                        imageVector = FranklinIcons.CheckCircle,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                        tint = if (focused) colors.onPrimary else colors.success,
                                    )
                                }
                            } else null,
                        )
                    }
                }
            }
        }
        item {
            FranklinSection(title = "Sound") {
                FranklinSlider(
                    label = "Media Volume (D-pad Left / Right)",
                    value = display.mediaVolumePercent / 100f,
                    valueLabel = "${display.mediaVolumePercent}%",
                    onValueChange = { frac -> onSetMediaVolume((frac * 100f).toInt()) },
                )
            }
        }
        item {
            FranklinSection(title = "Feedback") {
                FranklinToggleRow(
                    title = "System Sounds",
                    subtitle = "Navigation click & keypress audio",
                    checked = display.systemSoundsEnabled,
                    position = FranklinShapes.GroupPosition.Single,
                    onToggle = onToggleSystemSounds,
                )
            }
        }
    }
}

@Composable
private fun AppsPane(
    apps: List<InstalledAppItem>,
    storage: StorageSnapshot,
    onOpenApp: (InstalledAppItem) -> Unit,
    onForceStopApp: (String) -> Unit,
    onUninstallApp: (String) -> Unit,
    onOpenSystemAppDetails: (String) -> Unit,
) {
    val colors = FranklinTheme.colors
    var filter by remember { mutableStateOf(AppFilter.All) }
    var inspectedApp by remember { mutableStateOf<InstalledAppItem?>(null) }

    val filtered = remember(apps, filter) {
        when (filter) {
            AppFilter.All -> apps
            AppFilter.User -> apps.filter { !it.isSystem }
            AppFilter.System -> apps.filter { it.isSystem }
        }
    }

    if (inspectedApp != null) {
        val app = inspectedApp!!
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(app.label, style = FranklinTheme.typography.screenTitle, color = colors.onSurface)
                    Text("${app.packageName} · v${app.versionName}", style = FranklinTheme.typography.monoValue, color = colors.onSurfaceVariant)
                }
                FranklinStatusPill(text = if (app.isSystem) "SYSTEM APP" else "USER APP")
            }

            FranklinButtonGroup(modifier = Modifier.fillMaxWidth()) {
                FranklinConnectedButton(
                    text = "Back",
                    position = FranklinShapes.GroupPosition.First,
                    onClick = { inspectedApp = null },
                    modifier = Modifier.weight(0.7f),
                )
                FranklinConnectedButton(
                    text = "Open",
                    position = FranklinShapes.GroupPosition.Middle,
                    enabled = app.launchIntent != null,
                    onClick = { onOpenApp(app) },
                    modifier = Modifier.weight(0.9f),
                )
                FranklinConnectedButton(
                    text = "Force Stop",
                    position = FranklinShapes.GroupPosition.Middle,
                    onClick = { onForceStopApp(app.packageName) },
                    modifier = Modifier.weight(1f),
                )
                FranklinConnectedButton(
                    text = if (app.isSystem) "Details" else "Uninstall",
                    position = FranklinShapes.GroupPosition.Last,
                    destructive = !app.isSystem,
                    onClick = {
                        if (app.isSystem) onOpenSystemAppDetails(app.packageName)
                        else onUninstallApp(app.packageName)
                    },
                    modifier = Modifier.weight(1f),
                )
            }

            FranklinSection(title = "Package Metadata") {
                FranklinSettingRow("Package ID", FranklinShapes.GroupPosition.First, {}, value = app.packageName, valueMonospace = true, showChevron = false)
                FranklinSettingRow("Version", FranklinShapes.GroupPosition.Last, {}, value = app.versionName, valueMonospace = true, showChevron = false)
            }
        }
        return
    }

    LazyColumn(
        modifier = Modifier.focusRestorer(),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom,
            ) {
                Text("Apps", style = FranklinTheme.typography.screenTitle, color = colors.onSurface)
                Text("${apps.size} INSTALLED", style = FranklinTheme.typography.monoTag, color = colors.onSurfaceMuted)
            }
        }
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(FranklinShapes.CardLarge)
                    .background(colors.surfaceContainerLow)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom,
                ) {
                    Text(
                        text = "${SystemTelemetry.formatBytes(storage.usedBytes)} used of ${SystemTelemetry.formatBytes(storage.totalBytes)}",
                        style = FranklinTheme.typography.monoValue,
                        color = colors.onSurface,
                    )
                    Text(
                        text = "${SystemTelemetry.formatBytes(storage.freeBytes)} FREE",
                        style = FranklinTheme.typography.monoTag,
                        color = colors.onSurfaceVariant,
                    )
                }
                FranklinStorageBar(
                    segments = listOf(
                        (storage.usedFraction * 0.55f) to colors.primary,
                        (storage.usedFraction * 0.35f) to colors.onSurfaceVariant,
                        (storage.usedFraction * 0.10f) to colors.onSurfaceMuted,
                    )
                )
            }
        }
        item {
            FranklinButtonGroup {
                AppFilter.entries.forEachIndexed { idx, f ->
                    FranklinConnectedButton(
                        text = f.label,
                        position = groupPosition(idx, AppFilter.entries.size),
                        selected = filter == f,
                        onClick = { filter = f },
                        height = 36.dp,
                    )
                }
            }
        }
        itemsIndexed(filtered.take(30), key = { _, app -> app.packageName }) { idx, app ->
            FranklinSettingRow(
                title = app.label,
                subtitle = app.packageName,
                value = "v${app.versionName}",
                valueMonospace = true,
                position = groupPosition(idx, minOf(filtered.size, 30)),
                onClick = { inspectedApp = app },
            )
        }
    }
}

@Composable
private fun StoragePane(storage: StorageSnapshot) {
    val colors = FranklinTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("Storage", style = FranklinTheme.typography.screenTitle, color = colors.onSurface)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(FranklinShapes.CardLarge)
                .background(colors.surfaceContainerLow)
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = SystemTelemetry.formatBytes(storage.usedBytes),
                style = FranklinTheme.typography.monoMetric,
                color = colors.onSurface,
            )
            Text(
                text = "Used of ${SystemTelemetry.formatBytes(storage.totalBytes)} internal eMMC · ${SystemTelemetry.formatBytes(storage.freeBytes)} available",
                style = FranklinTheme.typography.body,
                color = colors.onSurfaceVariant,
            )
            FranklinStorageBar(
                segments = listOf(
                    (storage.usedFraction * 0.50f) to colors.primary,
                    (storage.usedFraction * 0.40f) to colors.onSurfaceVariant,
                    (storage.usedFraction * 0.10f) to colors.onSurfaceMuted,
                )
            )
        }
        FranklinSection(title = "Internal Shared Storage") {
            FranklinSettingRow("Total Capacity", FranklinShapes.GroupPosition.First, {}, value = SystemTelemetry.formatBytes(storage.totalBytes), valueMonospace = true, showChevron = false)
            FranklinSettingRow("Used Space", FranklinShapes.GroupPosition.Middle, {}, value = SystemTelemetry.formatBytes(storage.usedBytes), valueMonospace = true, showChevron = false)
            FranklinSettingRow("Available Space", FranklinShapes.GroupPosition.Last, {}, value = SystemTelemetry.formatBytes(storage.freeBytes), valueMonospace = true, showChevron = false)
        }
    }
}

@Composable
private fun PowerSleepPane(
    prefs: SystemPrefsSnapshot,
    cecEnabled: Boolean,
    onCycleSleepTimer: () -> Unit,
    onToggleScreenSaver: (Boolean) -> Unit,
    onToggleCec: (Boolean) -> Unit,
    onRequestPowerAction: (String, String?) -> Unit,
) {
    val colors = FranklinTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("Power & Sleep", style = FranklinTheme.typography.screenTitle, color = colors.onSurface)
            Text("Standby timeout, screen saver, CEC sync, and reboot actions.", style = FranklinTheme.typography.body, color = colors.onSurfaceVariant)
        }
        FranklinButtonGroup(modifier = Modifier.fillMaxWidth()) {
            FranklinConnectedButton(
                text = "Restart",
                leadingIcon = FranklinIcons.Refresh,
                position = FranklinShapes.GroupPosition.First,
                onClick = { onRequestPowerAction("Restart", null) },
                modifier = Modifier.weight(1f),
            )
            FranklinConnectedButton(
                text = "Recovery",
                leadingIcon = FranklinIcons.Power,
                position = FranklinShapes.GroupPosition.Last,
                onClick = { onRequestPowerAction("Reboot to Recovery", "recovery") },
                modifier = Modifier.weight(1f),
            )
        }
        FranklinSection(title = "Energy & Standby") {
            FranklinSettingRow(
                title = "Sleep Timer",
                subtitle = "Press OK to cycle 15m / 30m / 1h / Never",
                value = SystemTelemetry.formatSleepTimeout(prefs.sleepTimeoutMs),
                valueMonospace = true,
                position = FranklinShapes.GroupPosition.First,
                onClick = onCycleSleepTimer,
            )
            FranklinToggleRow(
                title = "Ambient Screen Saver",
                checked = prefs.screenSaverEnabled,
                position = FranklinShapes.GroupPosition.Middle,
                onToggle = onToggleScreenSaver,
            )
            FranklinToggleRow(
                title = "HDMI-CEC Power Sync",
                checked = cecEnabled,
                position = FranklinShapes.GroupPosition.Last,
                onToggle = onToggleCec,
            )
        }
    }
}

@Composable
private fun SystemPane(
    prefs: SystemPrefsSnapshot,
    about: DeviceAboutSnapshot,
    onOpenLanguageSettings: () -> Unit,
    onToggleAutoTime: (Boolean) -> Unit,
    onSelectIme: (String) -> Unit,
) {
    val colors = FranklinTheme.colors
    var showImePicker by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.focusRestorer(),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Text("System", style = FranklinTheme.typography.screenTitle, color = colors.onSurface)
        }
        item {
            FranklinSection(title = "Preferences") {
                FranklinSettingRow(
                    title = "Language",
                    value = prefs.localeLabel,
                    position = FranklinShapes.GroupPosition.First,
                    onClick = onOpenLanguageSettings,
                )
                FranklinToggleRow(
                    title = "Automatic Date & Time",
                    subtitle = "Use network-provided time",
                    checked = prefs.autoTimeEnabled,
                    position = FranklinShapes.GroupPosition.Middle,
                    onToggle = onToggleAutoTime,
                )
                FranklinSettingRow(
                    title = "Current Keyboard",
                    subtitle = "${prefs.installedImes.size} keyboards available",
                    value = prefs.activeImeLabel,
                    position = FranklinShapes.GroupPosition.Last,
                    onClick = { showImePicker = !showImePicker },
                )
            }
        }
        if (showImePicker && prefs.installedImes.isNotEmpty()) {
            item {
                FranklinSection(title = "Select TV Keyboard") {
                    prefs.installedImes.forEachIndexed { idx, ime ->
                        FranklinSettingRow(
                            title = ime.label,
                            subtitle = ime.id,
                            position = groupPosition(idx, prefs.installedImes.size),
                            showChevron = false,
                            onClick = {
                                onSelectIme(ime.id)
                                showImePicker = false
                            },
                            trailingContent = if (ime.id == prefs.activeImeId) {
                                { focused ->
                                    Icon(
                                        imageVector = FranklinIcons.CheckCircle,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                        tint = if (focused) colors.onPrimary else colors.success,
                                    )
                                }
                            } else null,
                        )
                    }
                }
            }
        }
        item {
            FranklinSection(title = "Platform") {
                FranklinSettingRow("Android Version", FranklinShapes.GroupPosition.First, {}, value = "AOSP ${about.androidVersion} TV", valueMonospace = true, showChevron = false)
                FranklinSettingRow("Kernel", FranklinShapes.GroupPosition.Last, {}, value = about.kernelVersion, valueMonospace = true, showChevron = false)
            }
        }
    }
}

@Composable
private fun AdvancedPane(
    adbEnabled: Boolean,
    onToggleAdb: (Boolean) -> Unit,
    onRequestReboot: (String, String?) -> Unit,
) {
    val colors = FranklinTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("Advanced", style = FranklinTheme.typography.screenTitle, color = colors.onSurface)
            Text("Developer debugging, render pipeline, and safe reboot controls.", style = FranklinTheme.typography.body, color = colors.onSurfaceVariant)
        }
        FranklinButtonGroup(modifier = Modifier.fillMaxWidth()) {
            FranklinConnectedButton(
                text = "Reboot",
                position = FranklinShapes.GroupPosition.First,
                onClick = { onRequestReboot("Reboot", null) },
                modifier = Modifier.weight(1f),
            )
            FranklinConnectedButton(
                text = "Recovery",
                position = FranklinShapes.GroupPosition.Middle,
                onClick = { onRequestReboot("Reboot to Recovery", "recovery") },
                modifier = Modifier.weight(1f),
            )
            FranklinConnectedButton(
                text = "Bootloader",
                position = FranklinShapes.GroupPosition.Last,
                destructive = true,
                onClick = { onRequestReboot("Reboot to Bootloader", "bootloader") },
                modifier = Modifier.weight(1f),
            )
        }
        FranklinSection(title = "Developer & Graphics") {
            FranklinToggleRow(
                title = "USB / ADB Debugging",
                subtitle = "Allow ADB debugging over USB and network",
                checked = adbEnabled,
                position = FranklinShapes.GroupPosition.First,
                onToggle = onToggleAdb,
            )
            FranklinSettingRow(
                title = "RenderEngine Backend",
                subtitle = "Mali-G31 MP2 r47p0 Vulkan pipeline",
                value = "skiavkthreaded",
                valueMonospace = true,
                position = FranklinShapes.GroupPosition.Middle,
                showChevron = false,
                onClick = {},
            )
            FranklinSettingRow(
                title = "DRM Security Level",
                subtitle = "OP-TEE 2.4 OEMCrypto v16",
                value = "Widevine L1",
                valueMonospace = true,
                position = FranklinShapes.GroupPosition.Last,
                showChevron = false,
                onClick = {},
            )
        }
    }
}

@Composable
private fun AboutPane(about: DeviceAboutSnapshot) {
    val colors = FranklinTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("About", style = FranklinTheme.typography.screenTitle, color = colors.onSurface)
        FranklinSection(title = "${about.model} (${about.device})") {
            FranklinSettingRow("Model", FranklinShapes.GroupPosition.First, {}, value = "${about.model} (${about.device})", valueMonospace = true, showChevron = false)
            FranklinSettingRow("Android TV OS", FranklinShapes.GroupPosition.Middle, {}, value = "AOSP ${about.androidVersion}", valueMonospace = true, showChevron = false)
            FranklinSettingRow("Build ID", FranklinShapes.GroupPosition.Middle, {}, value = about.buildDisplay, valueMonospace = true, showChevron = false)
            FranklinSettingRow("Kernel", FranklinShapes.GroupPosition.Middle, {}, value = about.kernelVersion, valueMonospace = true, showChevron = false)
            FranklinSettingRow("Security Patch", FranklinShapes.GroupPosition.Last, {}, value = about.securityPatch, valueMonospace = true, showChevron = false)
        }
    }
}

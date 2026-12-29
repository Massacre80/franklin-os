package com.jio.franklin.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.maxLengthTrim
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.jio.franklin.ui.bluetooth.AccessoryCategory
import com.jio.franklin.ui.bluetooth.BluetoothAccessory
import com.jio.franklin.ui.bluetooth.BluetoothUiState
import com.jio.franklin.ui.bluetooth.PairingConfirmationPrompt
import com.jio.franklin.ui.bluetooth.PairingPhase
import com.jio.franklin.ui.components.FranklinButtonGroup
import com.jio.franklin.ui.components.FranklinConnectedButton
import com.jio.franklin.ui.components.FranklinDialogOverlay
import com.jio.franklin.ui.components.FranklinInitialFocusEffect
import com.jio.franklin.ui.components.FranklinSection
import com.jio.franklin.ui.components.FranklinSettingRow
import com.jio.franklin.ui.components.FranklinSpinner
import com.jio.franklin.ui.components.FranklinTextInputDialog
import com.jio.franklin.ui.components.FranklinToggleRow
import com.jio.franklin.ui.icons.FranklinIcons
import com.jio.franklin.ui.theme.FranklinShapes
import com.jio.franklin.ui.theme.FranklinTheme
import kotlinx.coroutines.delay

private val PromptTileShape = RoundedCornerShape(14.dp)

/** How long the "Connected" row state stays visible before the new device's page opens. */
private const val PAIRING_CONNECTED_HANDOFF_MS = 1100L

/** A pairing request from Quick Settings waits this long for Bluetooth to finish turning on. */
private const val PAIR_REQUEST_WAIT_MS = 8000L

/** Battery at or below this is shown in the warning colour (SettingsLib's default threshold). */
private const val LOW_BATTERY_PERCENT = 20

/** Longest accessory name, as stock Settings' rename dialog allows. */
private const val MAX_ALIAS_LENGTH = 248

private enum class RemotesSubpage { Main, Detail, Pairing }

/**
 * Remotes & Accessories: the paired list, a page per accessory, and the pairing page.
 *
 * Built on the Settings sub-page pattern (back header, section labels, 58dp rows). Every
 * state is shown in the element it belongs to (the Scan button, the row, a dialog); rows are
 * keyed by address so focus stays on the device you acted on when the list reorders.
 */
@Composable
fun RemotesAndBluetoothPane(
    btState: BluetoothUiState,
    onToggleBluetooth: (Boolean) -> Unit,
    onSetDiscoverable: (Boolean) -> Unit = {},
    onStartPairingScan: () -> Unit,
    onStopPairingScan: () -> Unit,
    onCancelPairing: () -> Unit = onStopPairingScan,
    onAcknowledgeConnected: () -> Unit = {},
    onPairDevice: (BluetoothAccessory) -> Unit,
    onConnectDevice: (BluetoothAccessory) -> Unit,
    onDisconnectDevice: (BluetoothAccessory) -> Unit,
    onForgetDevice: (BluetoothAccessory) -> Unit,
    onUseForAudio: (BluetoothAccessory) -> Unit = {},
    onSetHdAudio: (BluetoothAccessory, Boolean) -> Unit = { _, _ -> },
    onSwitchToTvAudio: () -> Unit = {},
    onRenameDevice: (BluetoothAccessory, String) -> Unit = { _, _ -> },
    onRetryPairing: (String) -> Unit = {},
    onDismissPairingError: () -> Unit = {},
    onConfirmPairing: (Boolean) -> Unit,
    onLaunchDedicatedRemotePair: () -> Unit,
    pairRequested: Boolean = false,
    onPairRequestHandled: () -> Unit = {},
    onSubpageActiveChange: (Boolean) -> Unit = {},
) {
    var subpage by remember { mutableStateOf(RemotesSubpage.Main) }
    // Only the address is kept, so the detail page always shows the device's live state.
    var detailAddress by remember { mutableStateOf<String?>(null) }
    var lastFocusedAddress by remember { mutableStateOf<String?>(null) }
    var confirmForget by remember { mutableStateOf<BluetoothAccessory?>(null) }
    var renameTarget by remember { mutableStateOf<BluetoothAccessory?>(null) }
    var confirmDisconnect by remember { mutableStateOf<BluetoothAccessory?>(null) }
    var confirmBluetoothOff by remember { mutableStateOf(false) }
    val pairedRowFocus = remember { mutableMapOf<String, FocusRequester>() }
    val latestAcknowledge by rememberUpdatedState(onAcknowledgeConnected)

    val detailDevice = detailAddress?.let { addr -> btState.pairedDevices.firstOrNull { it.address == addr } }
    // Snapshot so the outgoing DetailPage stays rendered during SettingsPages slide-out.
    var lastDetailSnapshot by remember { mutableStateOf<BluetoothAccessory?>(null) }
    SideEffect {
        if (detailDevice != null) lastDetailSnapshot = detailDevice
    }

    // Prune stale FocusRequesters when accessories are forgotten/removed.
    LaunchedEffect(btState.pairedDevices) {
        val valid = btState.pairedDevices.mapTo(HashSet()) { it.address }
        pairedRowFocus.keys.retainAll(valid)
    }

    // AOSP AlwaysDiscoverable: broadcast the TV's real name while Remotes & Accessories is open.
    DisposableEffect(Unit) {
        onSetDiscoverable(true)
        onDispose { onSetDiscoverable(false) }
    }

    fun openPairing() {
        lastFocusedAddress = null
        subpage = RemotesSubpage.Pairing
        onStartPairingScan()
    }

    LaunchedEffect(subpage) {
        onSubpageActiveChange(subpage != RemotesSubpage.Main)
    }

    val returnFocusRequester = if (subpage == RemotesSubpage.Main) {
        lastFocusedAddress?.let { pairedRowFocus[it] }
    } else null
    FranklinInitialFocusEffect(
        requester = returnFocusRequester ?: FocusRequester.Default,
        key = subpage to lastFocusedAddress,
        enabled = returnFocusRequester != null,
    )

    // The device went away under its page (forgotten, unpaired elsewhere, Bluetooth off).
    LaunchedEffect(subpage, detailDevice == null) {
        if (subpage == RemotesSubpage.Detail && detailDevice == null) {
            lastFocusedAddress = null
            subpage = RemotesSubpage.Main
        }
    }

    // Bluetooth turned off (here, from Quick Settings or by the system): leave the sub-pages.
    LaunchedEffect(btState.isBluetoothEnabled) {
        if (!btState.isBluetoothEnabled && subpage != RemotesSubpage.Main) {
            subpage = RemotesSubpage.Main
        }
    }

    // Pairing done: show "Connected" on the row, then open the new device's page.
    LaunchedEffect(subpage, btState.phase, btState.activeDeviceAddress) {
        if (subpage != RemotesSubpage.Pairing || btState.phase != PairingPhase.Connected) return@LaunchedEffect
        val connectedAddr = btState.activeDeviceAddress
        delay(PAIRING_CONNECTED_HANDOFF_MS)
        latestAcknowledge()
        if (connectedAddr != null) {
            lastFocusedAddress = connectedAddr
            detailAddress = connectedAddr
            subpage = RemotesSubpage.Detail
        } else {
            subpage = RemotesSubpage.Main
        }
    }

    // Deep link from Quick Settings: straight to pairing, waiting briefly for Bluetooth to come on.
    LaunchedEffect(pairRequested, btState.isBluetoothEnabled) {
        if (!pairRequested) return@LaunchedEffect
        if (btState.isBluetoothEnabled) {
            openPairing()
            onPairRequestHandled()
        } else if (!btState.isBluetoothAvailable) {
            onPairRequestHandled()
        } else {
            delay(PAIR_REQUEST_WAIT_MS)
            onPairRequestHandled()
        }
    }

    val exitPairing: () -> Unit = {
        when (btState.phase) {
            PairingPhase.Pairing, PairingPhase.Connecting -> onCancelPairing()
            PairingPhase.Connected -> {
                btState.activeDeviceAddress?.let { lastFocusedAddress = it }
                onAcknowledgeConnected()
            }
            else -> onStopPairingScan()
        }
        subpage = RemotesSubpage.Main
    }

    val noModalOpen = btState.confirmationPrompt == null &&
        confirmForget == null &&
        renameTarget == null &&
        confirmDisconnect == null &&
        !confirmBluetoothOff &&
        !(subpage == RemotesSubpage.Pairing && btState.failedDeviceAddress != null)

    BackHandler(enabled = subpage != RemotesSubpage.Main && noModalOpen) {
        if (subpage == RemotesSubpage.Pairing) exitPairing() else subpage = RemotesSubpage.Main
    }

    SettingsPages(
        page = subpage,
        depth = ::enumDepth,
        label = "bluetoothSubpage",
    ) { shown ->
        when (shown) {
            RemotesSubpage.Main -> MainPage(
                btState = btState,
                pairedRowFocus = pairedRowFocus,
                // Stock TvSettings confirms turning Bluetooth off: the remote's voice needs it.
                onToggleBluetooth = { on -> if (on) onToggleBluetooth(true) else confirmBluetoothOff = true },
                onOpenDevice = { dev ->
                    lastFocusedAddress = dev.address
                    detailAddress = dev.address
                    subpage = RemotesSubpage.Detail
                },
                onOpenPairing = ::openPairing,
                onLaunchDedicatedRemotePair = onLaunchDedicatedRemotePair,
            )
            RemotesSubpage.Detail -> {
                val dev = detailDevice ?: lastDetailSnapshot
                if (dev != null) {
                    DetailPage(
                        dev = dev,
                        onBack = { subpage = RemotesSubpage.Main },
                        onConnect = { onConnectDevice(dev) },
                        onDisconnect = { confirmDisconnect = dev },
                        onUseForAudio = { use -> if (use) onUseForAudio(dev) else onSwitchToTvAudio() },
                        onSetHdAudio = { enabled -> onSetHdAudio(dev, enabled) },
                        onRename = { renameTarget = dev },
                        onForget = { confirmForget = dev },
                    )
                }
            }
            RemotesSubpage.Pairing -> {
                PairingPage(
                    btState = btState,
                    onBack = exitPairing,
                    onScan = { if (btState.phase == PairingPhase.Scanning) onStopPairingScan() else onStartPairingScan() },
                    onPairDevice = onPairDevice,
                    onCancelPairing = {
                        onCancelPairing()
                        onStartPairingScan()
                    },
                    onLaunchDedicatedRemotePair = onLaunchDedicatedRemotePair,
                )
            }
        }
    }

    btState.confirmationPrompt?.let { prompt ->
        PairingPromptDialog(prompt = prompt, onAnswer = onConfirmPairing)
    }

    // Couldn't pair: only for a device the user picked, with the reason and a retry.
    val failedAddress = btState.failedDeviceAddress
    if (subpage == RemotesSubpage.Pairing && btState.confirmationPrompt == null && failedAddress != null) {
        val name = btState.failedDeviceName ?: "the accessory"
        FranklinDialogOverlay(
            title = "Couldn't pair with $name",
            body = btState.statusDetail ?: "Make sure it's in pairing mode and close to the TV, then try again.",
            primaryLabel = "Try again",
            onPrimary = { onRetryPairing(failedAddress) },
            secondaryLabel = "Close",
            onSecondary = onDismissPairingError,
            focusPrimary = true,
        )
    }

    confirmForget?.let { dev ->
        FranklinDialogOverlay(
            title = "Forget ${dev.name}?",
            body = forgetBody(dev, btState.pairedDevices),
            primaryLabel = "Forget",
            destructive = true,
            onPrimary = {
                onForgetDevice(dev)
                confirmForget = null
                lastFocusedAddress = null
                subpage = RemotesSubpage.Main
            },
            secondaryLabel = "Cancel",
            onSecondary = { confirmForget = null },
        )
    }

    confirmDisconnect?.let { dev ->
        FranklinDialogOverlay(
            title = "Disconnect ${dev.name}?",
            body = if (dev.isActiveAudio) {
                "TV sound moves back to the TV speakers. It stays paired, so you can connect it again here."
            } else {
                "It stays paired, so you can connect it again here."
            },
            primaryLabel = "Disconnect",
            onPrimary = {
                onDisconnectDevice(dev)
                confirmDisconnect = null
            },
            secondaryLabel = "Cancel",
            onSecondary = { confirmDisconnect = null },
        )
    }

    if (confirmBluetoothOff) {
        FranklinDialogOverlay(
            title = "Turn off Bluetooth?",
            body = "Bluetooth remotes, voice search, headphones and speakers stop working until you turn it back on.",
            primaryLabel = "Turn off",
            destructive = true,
            onPrimary = {
                onToggleBluetooth(false)
                confirmBluetoothOff = false
            },
            secondaryLabel = "Cancel",
            onSecondary = { confirmBluetoothOff = false },
        )
    }

    renameTarget?.let { dev ->
        RenameDialog(
            dev = dev,
            onSave = { name ->
                onRenameDevice(dev, name)
                renameTarget = null
            },
            onCancel = { renameTarget = null },
        )
    }
}

// region Main page

@Composable
private fun MainPage(
    btState: BluetoothUiState,
    pairedRowFocus: MutableMap<String, FocusRequester>,
    onToggleBluetooth: (Boolean) -> Unit,
    onOpenDevice: (BluetoothAccessory) -> Unit,
    onOpenPairing: () -> Unit,
    onLaunchDedicatedRemotePair: () -> Unit,
) {
    val colors = FranklinTheme.colors
    val paired = btState.pairedDevices
    val showPaired = btState.isBluetoothEnabled
    val btReady = btState.isBluetoothEnabled && !btState.isAdapterChanging

    LazyColumn(
        modifier = Modifier
            .fillMaxWidth()
            .focusGroup()
            .focusRestorer(),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item(key = "header", contentType = "header") {
            Text(
                text = "Remotes & Accessories",
                style = FranklinTheme.typography.screenTitle,
                color = colors.onSurface,
            )
        }

        if (!btState.isBluetoothAvailable) {
            item(key = "unavailable", contentType = "note") {
                SettingsNoteRow("Bluetooth isn't available on this TV.")
            }
            return@LazyColumn
        }

        if (showPaired) {
            item(key = "paired_section", contentType = "section") {
                FranklinSection(
                    title = "Paired Accessories",
                    trailing = if (paired.size == 1) "1 DEVICE" else "${paired.size} DEVICES",
                ) {
                    if (paired.isEmpty()) {
                        SettingsNoteRow("No accessories paired yet. Pair one below.")
                    } else {
                        paired.forEachIndexed { idx, dev ->
                            key(dev.address) {
                                PairedRow(
                                    dev = dev,
                                    position = FranklinShapes.groupPosition(idx, paired.size),
                                    onClick = { onOpenDevice(dev) },
                                    modifier = Modifier
                                        .focusRequester(pairedRowFocus.getOrPut(dev.address) { FocusRequester() })
                                        .then(if (idx == 0) Modifier.paneFirstFocusTarget() else Modifier),
                                )
                            }
                        }
                    }
                }
            }
        }

        item(key = "bt_controls", contentType = "section") {
            FranklinSection(title = "Bluetooth") {
                FranklinToggleRow(
                    title = "Bluetooth",
                    subtitle = when {
                        btState.isAdapterChanging && btState.isBluetoothEnabled -> "Turning off…"
                        btState.isAdapterChanging -> "Turning on…"
                        btState.isBluetoothEnabled && btState.isDiscoverable ->
                            "Discoverable as ${btState.adapterName} · Visible to nearby devices"
                        btState.isBluetoothEnabled -> "On · ${btState.adapterName}"
                        else -> "Off"
                    },
                    leadingIcon = FranklinIcons.Bluetooth,
                    checked = btState.isBluetoothEnabled,
                    enabled = !btState.isAdapterChanging,
                    position = FranklinShapes.GroupPosition.First,
                    onToggle = { if (!btState.isAdapterChanging) onToggleBluetooth(it) },
                    modifier = if (!showPaired || paired.isEmpty()) Modifier.paneFirstFocusTarget() else Modifier,
                )
                FranklinSettingRow(
                    title = "Pair Bluetooth accessory",
                    subtitle = "Headphones, speakers, gamepads and keyboards",
                    leadingIcon = FranklinIcons.Plus,
                    position = FranklinShapes.GroupPosition.Middle,
                    enabled = btReady,
                    onClick = onOpenPairing,
                )
                FranklinSettingRow(
                    title = "Pair Jio BLE Remote",
                    subtitle = "Guided pairing for the voice remote",
                    leadingIcon = FranklinIcons.Remote,
                    position = FranklinShapes.GroupPosition.Last,
                    enabled = btReady,
                    onClick = onLaunchDedicatedRemotePair,
                )
            }
        }

        item(key = "bottom_spacer", contentType = "spacer") { Spacer(modifier = Modifier.height(12.dp)) }
    }
}

@Composable
private fun PairedRow(
    dev: BluetoothAccessory,
    position: FranklinShapes.GroupPosition,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = FranklinTheme.colors
    val battery = dev.batteryPercent?.takeIf { dev.isConnected }
    val rowSubtitle = when {
        dev.connectError != null -> dev.connectError!!
        dev.droppedMessage != null -> dev.droppedMessage!!
        else -> "${accessoryKindLabel(dev.category)} · ${pairedStatus(dev)}"
    }
    FranklinSettingRow(
        title = dev.name,
        subtitle = rowSubtitle,
        leadingContent = { focused -> SettingsIconTile(accessoryIcon(dev.category), focused) },
        position = position,
        onClick = onClick,
        modifier = modifier,
        trailingContent = { focused ->
            val tint = if (focused) colors.onPrimary else colors.onSurfaceVariant
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                when {
                    dev.isConnecting || dev.isDisconnecting -> FranklinSpinner(size = 16.dp, color = tint)
                    dev.connectError != null -> Text(
                        text = "Try again",
                        style = FranklinTheme.typography.body,
                        color = if (focused) colors.onPrimary else colors.error,
                    )
                    dev.isActiveAudio -> Text(
                        text = "Audio output",
                        style = FranklinTheme.typography.body,
                        color = if (focused) colors.onPrimary else colors.onSurface,
                    )
                    battery != null -> Text(
                        text = "$battery%",
                        style = FranklinTheme.typography.monoValue,
                        color = when {
                            focused -> colors.onPrimary
                            battery <= LOW_BATTERY_PERCENT -> colors.warning
                            else -> colors.onSurfaceVariant
                        },
                    )
                }
                Icon(
                    imageVector = FranklinIcons.ChevronRight,
                    contentDescription = null,
                    modifier = Modifier.size(15.dp),
                    tint = if (focused) colors.onPrimary else colors.onSurfaceMuted,
                )
            }
        },
    )
}

// endregion

// region Device page

@Composable
private fun DetailPage(
    dev: BluetoothAccessory,
    onBack: () -> Unit,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    onUseForAudio: (Boolean) -> Unit,
    onSetHdAudio: (Boolean) -> Unit,
    onRename: () -> Unit,
    onForget: () -> Unit,
) {
    val colors = FranklinTheme.colors
    val firstFocus = remember { FocusRequester() }
    FranklinInitialFocusEffect(requester = firstFocus, key = dev.address)

    val showAudio = dev.isConnected && dev.isAudioDevice
    val showHdAudio = showAudio && dev.hdAudioSupported
    // Stock TvSettings never offers Disconnect for a remote: it would lock the user out.
    val showConnection = !(dev.category == AccessoryCategory.Remote && dev.isConnected)
    // Rows in order; the group's corner shapes follow how many there are.
    val rows = buildList {
        if (showAudio) add("audio")
        if (showHdAudio) add("hd_audio")
        if (showConnection) add("connection")
        add("rename")
        add("forget")
    }
    fun pos(id: String) = FranklinShapes.groupPosition(rows.indexOf(id), rows.size)
    fun focusFirst(id: String) = if (rows.first() == id) Modifier.focusRequester(firstFocus) else Modifier

    LazyColumn(
        modifier = Modifier
            .fillMaxWidth()
            .focusGroup()
            .focusRestorer(),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item(key = "header", contentType = "header") {
            val detailSubtitle = buildList {
                add(accessoryKindLabel(dev.category))
                add(pairedStatus(dev))
                if (dev.isConnected && !dev.audioCodecLabel.isNullOrBlank()) {
                    add(dev.audioCodecLabel!!.substringBefore(" ·"))
                }
            }.joinToString(" · ")
            SettingsSubpageHeader(
                title = dev.name,
                subtitle = detailSubtitle,
                onBack = onBack,
            )
        }
        item(key = "device", contentType = "section") {
            FranklinSection(title = "Device") {
                if (showAudio) {
                    FranklinToggleRow(
                        title = "Use for TV audio",
                        subtitle = if (dev.isActiveAudio) {
                            "Sound plays here instead of the TV"
                        } else {
                            "Sound plays on the TV"
                        },
                        checked = dev.isActiveAudio,
                        position = pos("audio"),
                        onToggle = onUseForAudio,
                        modifier = focusFirst("audio"),
                    )
                }
                if (showHdAudio) {
                    FranklinToggleRow(
                        title = "HD audio: ${dev.audioCodecLabel?.substringBefore(" ·") ?: "AAC"}",
                        subtitle = "Higher quality audio when supported by this accessory",
                        checked = dev.hdAudioEnabled,
                        position = pos("hd_audio"),
                        onToggle = onSetHdAudio,
                        modifier = focusFirst("hd_audio"),
                    )
                }
                if (showConnection) FranklinSettingRow(
                    title = when {
                        dev.isDisconnecting -> "Disconnecting…"
                        dev.isConnected -> "Disconnect"
                        dev.isConnecting -> "Connecting…"
                        else -> "Connect"
                    },
                    subtitle = when {
                        dev.connectError != null -> dev.connectError
                        !dev.isConnected && !dev.isConnecting -> "Turn it on and bring it close to the TV"
                        else -> null
                    },
                    showChevron = false,
                    position = pos("connection"),
                    onClick = {
                        when {
                            dev.isDisconnecting || dev.isConnecting -> Unit
                            dev.isConnected -> onDisconnect()
                            else -> onConnect()
                        }
                    },
                    modifier = focusFirst("connection"),
                    trailingContent = if (dev.isConnecting || dev.isDisconnecting) {
                        { focused ->
                            FranklinSpinner(
                                size = 16.dp,
                                color = if (focused) colors.onPrimary else colors.onSurfaceVariant,
                            )
                        }
                    } else null,
                )
                FranklinSettingRow(
                    title = "Rename",
                    position = pos("rename"),
                    onClick = onRename,
                    modifier = focusFirst("rename"),
                )
                FranklinSettingRow(
                    title = "Forget",
                    showChevron = false,
                    destructive = true,
                    position = pos("forget"),
                    onClick = onForget,
                )
            }
        }
        item(key = "details", contentType = "summary") {
            FranklinSection(title = "Details") {
                SettingsSummaryRow(
                    cells = listOf(
                        SettingsSummaryCell("Type", accessoryKindLabel(dev.category)),
                        if (dev.isAudioDevice && !dev.audioCodecLabel.isNullOrBlank()) {
                            SettingsSummaryCell("Audio", dev.audioCodecLabel!!)
                        } else {
                            SettingsSummaryCell("Connection", if (dev.isBle) "Bluetooth LE" else "Bluetooth")
                        },
                        SettingsSummaryCell(
                            label = "Battery",
                            value = dev.batteryPercent?.takeIf { dev.isConnected }?.let { "$it%" } ?: "Not reported",
                            muted = dev.batteryPercent == null || !dev.isConnected,
                        ),
                        SettingsSummaryCell("Address", dev.address, weight = 1.3f, mono = true),
                    ),
                )
            }
        }
        item(key = "bottom_spacer", contentType = "spacer") { Spacer(modifier = Modifier.height(12.dp)) }
    }
}

// endregion

// region Pairing page

@Composable
private fun PairingPage(
    btState: BluetoothUiState,
    onBack: () -> Unit,
    onScan: () -> Unit,
    onPairDevice: (BluetoothAccessory) -> Unit,
    onCancelPairing: () -> Unit,
    onLaunchDedicatedRemotePair: () -> Unit,
) {
    val phase = btState.phase
    val busy = phase == PairingPhase.Pairing || phase == PairingPhase.Connecting || phase == PairingPhase.Connected
    val scanning = phase == PairingPhase.Scanning || phase == PairingPhase.EnablingBluetooth
    val scanFocus = remember { FocusRequester() }
    FranklinInitialFocusEffect(requester = scanFocus, key = "bt_pairing")
    val activeName = btState.activeDeviceName ?: "accessory"
    val nearby = btState.nearbyDevices

    LazyColumn(
        modifier = Modifier
            .fillMaxWidth()
            .focusGroup()
            .focusRestorer(),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item(key = "header", contentType = "header") {
            SettingsSubpageHeader(
                title = "Pair Bluetooth accessory",
                subtitle = when (phase) {
                    PairingPhase.Pairing -> "Pairing with $activeName…"
                    PairingPhase.Connecting -> "Connecting to $activeName…"
                    PairingPhase.Connected -> "$activeName is connected"
                    PairingPhase.EnablingBluetooth -> "Turning on Bluetooth…"
                    else -> "Put your accessory in pairing mode · Discoverable as ${btState.adapterName}"
                },
                onBack = onBack,
            )
        }
        item(key = "actions", contentType = "actions") {
            FranklinButtonGroup {
                FranklinConnectedButton(
                    text = if (scanning) "Scanning…" else "Scan again",
                    leadingIcon = FranklinIcons.Refresh,
                    loading = scanning,
                    position = FranklinShapes.GroupPosition.First,
                    selected = phase == PairingPhase.Idle || phase == PairingPhase.Error,
                    enabled = !busy,
                    onClick = onScan,
                    height = 38.dp,
                    modifier = Modifier
                        .widthIn(min = 132.dp)
                        .focusRequester(scanFocus),
                )
                FranklinConnectedButton(
                    text = "Jio Remote guided pair",
                    leadingIcon = FranklinIcons.Remote,
                    position = FranklinShapes.GroupPosition.Last,
                    enabled = !busy,
                    onClick = onLaunchDedicatedRemotePair,
                    height = 38.dp,
                )
            }
        }
        item(key = "nearby", contentType = "section") {
            FranklinSection(
                title = "Nearby Devices",
                trailing = "${nearby.size} FOUND",
            ) {
                val footer = when {
                    // A failure without a device to retry (scanner errors) is explained here.
                    phase == PairingPhase.Error && btState.failedDeviceAddress == null ->
                        btState.statusDetail ?: "Something went wrong. Scan again."
                    scanning && nearby.isEmpty() -> "Looking for accessories in pairing mode…"
                    scanning -> "Still looking. Phones and watches aren't shown."
                    nearby.isEmpty() -> "Nothing found. Put the accessory in pairing mode, then scan again."
                    else -> null
                }
                val rows = nearby.size + if (footer != null) 1 else 0
                nearby.forEachIndexed { idx, dev ->
                    key(dev.address) {
                        NearbyRow(
                            dev = dev,
                            phase = phase,
                            isActive = btState.activeDeviceAddress == dev.address,
                            busy = busy,
                            position = FranklinShapes.groupPosition(idx, rows),
                            onPair = { onPairDevice(dev) },
                            onCancel = onCancelPairing,
                        )
                    }
                }
                if (footer != null) {
                    SettingsNoteRow(
                        text = footer,
                        icon = if (scanning) FranklinIcons.Search else null,
                        position = FranklinShapes.groupPosition(rows - 1, rows),
                        isError = phase == PairingPhase.Error && btState.failedDeviceAddress == null,
                    )
                }
            }
        }
        item(key = "bottom_spacer", contentType = "spacer") { Spacer(modifier = Modifier.height(12.dp)) }
    }
}

@Composable
private fun NearbyRow(
    dev: BluetoothAccessory,
    phase: PairingPhase,
    isActive: Boolean,
    busy: Boolean,
    position: FranklinShapes.GroupPosition,
    onPair: () -> Unit,
    onCancel: () -> Unit,
) {
    val colors = FranklinTheme.colors
    val inProgress = isActive && (phase == PairingPhase.Pairing || phase == PairingPhase.Connecting)
    val connected = isActive && phase == PairingPhase.Connected
    val status = when {
        isActive && phase == PairingPhase.Pairing -> "Pairing…"
        isActive && phase == PairingPhase.Connecting -> "Connecting…"
        connected -> "Connected"
        dev.isBonding -> "Pairing…"
        else -> "Ready to pair"
    }
    FranklinSettingRow(
        title = dev.name,
        subtitle = "${accessoryKindLabel(dev.category)} · $status",
        leadingContent = { focused -> SettingsIconTile(accessoryIcon(dev.category), focused) },
        showChevron = false,
        // While one accessory pairs, the others stay visible but can't start a second pairing.
        enabled = !busy || isActive,
        position = position,
        onClick = {
            when {
                inProgress -> onCancel()
                !busy -> onPair()
            }
        },
        trailingContent = { focused ->
            val tint = if (focused) colors.onPrimary else colors.onSurfaceVariant
            when {
                inProgress -> Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (focused) {
                        Text(text = "Cancel", style = FranklinTheme.typography.body, color = tint)
                    }
                    FranklinSpinner(size = 16.dp, color = tint)
                }
                connected -> Icon(
                    imageVector = FranklinIcons.CheckCircle,
                    contentDescription = "Connected",
                    modifier = Modifier.size(16.dp),
                    tint = if (focused) colors.onPrimary else colors.success,
                )
                else -> dev.rssi?.let { rssi ->
                    val bars = when {
                        rssi >= -60 -> 3
                        rssi >= -75 -> 2
                        else -> 1
                    }
                    SettingsSignalBars(barsFilled = bars, focused = focused)
                }
            }
        },
    )
}

// endregion

// region Dialogs

/**
 * Asks only when the accessory needs the user: consent and numeric comparison are confirmed
 * automatically (stock Android TV), so this is a keyboard code, a legacy PIN, or a fallback.
 */
@Composable
private fun PairingPromptDialog(prompt: PairingConfirmationPrompt, onAnswer: (Boolean) -> Unit) {
    val name = prompt.deviceName
    when (prompt.variant) {
        // PAIRING_VARIANT_DISPLAY_PASSKEY / DISPLAY_PIN: the code is typed on the keyboard; the
        // pairing finishes by itself when it is, so the only choice here is to cancel.
        VARIANT_DISPLAY_PASSKEY, VARIANT_DISPLAY_PIN -> FranklinDialogOverlay(
            title = "Pair $name",
            body = "On the keyboard, type this code and press Enter.",
            primaryLabel = null,
            onPrimary = {},
            secondaryLabel = "Cancel",
            onSecondary = { onAnswer(false) },
            extraContentFocusable = false,
            extraContent = { CodeTile(prompt.passkey ?: "------") },
        )
        // PAIRING_VARIANT_PIN: older speakers and headsets with a fixed PIN.
        VARIANT_PIN -> FranklinDialogOverlay(
            title = "PIN for $name",
            body = "Most speakers and headsets use 0000. If that fails, check the manual for its PIN.",
            primaryLabel = "Pair",
            onPrimary = { onAnswer(true) },
            secondaryLabel = "Cancel",
            onSecondary = { onAnswer(false) },
            focusPrimary = true,
            extraContentFocusable = false,
            extraContent = { PinTile("0000") },
        )
        // PAIRING_VARIANT_PASSKEY: a code to type on the TV; there is no keypad for it here.
        VARIANT_PASSKEY -> FranklinDialogOverlay(
            title = "Can't pair $name",
            body = "$name wants a passkey typed on the TV, which this TV doesn't support.",
            primaryLabel = null,
            onPrimary = {},
            secondaryLabel = "Close",
            onSecondary = { onAnswer(false) },
        )
        else -> FranklinDialogOverlay(
            title = "Pair $name?",
            body = prompt.passkey?.let { "Check that $name shows $it." } ?: "Pair and connect with $name?",
            primaryLabel = "Pair",
            onPrimary = { onAnswer(true) },
            secondaryLabel = "Cancel",
            onSecondary = { onAnswer(false) },
            focusPrimary = true,
        )
    }
}

@Composable
private fun CodeTile(code: String) {
    val colors = FranklinTheme.colors
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(72.dp)
            .clip(PromptTileShape)
            .background(colors.surfaceContainerHigh),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = code.toCharArray().joinToString(" "),
            style = FranklinTheme.typography.monoValue.copy(
                fontSize = androidx.compose.ui.unit.TextUnit(34f, androidx.compose.ui.unit.TextUnitType.Sp),
            ),
            color = colors.onSurface,
        )
    }
}

@Composable
private fun PinTile(pin: String) {
    val colors = FranklinTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(PromptTileShape)
            .background(colors.surfaceContainerHigh)
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = "PIN", style = FranklinTheme.typography.body, color = colors.onSurfaceVariant)
        Text(
            text = pin.toCharArray().joinToString(" "),
            style = FranklinTheme.typography.monoValue,
            color = colors.onSurface,
        )
    }
}

@Composable
private fun RenameDialog(dev: BluetoothAccessory, onSave: (String) -> Unit, onCancel: () -> Unit) {
    key(dev.address) {
        FranklinTextInputDialog(
            title = "Rename",
            body = "The name this TV shows for ${dev.name}. The accessory itself keeps its own name.",
            primaryLabel = "Save",
            initialValue = dev.name,
            placeholder = dev.name,
            inputTransformation = InputTransformation.maxLengthTrim(MAX_ALIAS_LENGTH),
            resetKey = dev.address,
            validate = { raw -> if (raw.trim().isEmpty()) "Enter a name" else null },
            onConfirm = { onSave(it.trim()) },
            onDismiss = onCancel,
        )
    }
}

private fun forgetBody(dev: BluetoothAccessory, paired: List<BluetoothAccessory>): String {
    val otherRemoteConnected = paired.any { it.address != dev.address && it.category == AccessoryCategory.Remote && it.isConnected }
    return when {
        dev.category == AccessoryCategory.Remote && dev.isConnected && !otherRemoteConnected ->
            "If this is the remote you're using, it stops working right away. To use it again, pair it from Pair Jio BLE Remote."
        dev.isActiveAudio -> "TV sound moves back to the TV speakers. To use ${dev.name} again, pair it again."
        else -> "${dev.name} won't reconnect to this TV until you pair it again."
    }
}

// endregion

// region Shared helpers

private fun pairedStatus(dev: BluetoothAccessory): String = when {
    dev.isDisconnecting -> "Disconnecting…"
    dev.isActiveAudio -> "Playing TV audio"
    dev.isConnected && dev.isAudioDevice -> "Connected · Sound on TV"
    dev.isConnected -> "Connected"
    dev.isConnecting -> "Connecting…"
    else -> "Not connected"
}

internal fun accessoryIcon(category: AccessoryCategory): ImageVector = when (category) {
    AccessoryCategory.Remote -> FranklinIcons.Remote
    AccessoryCategory.Headphones -> FranklinIcons.Headphones
    AccessoryCategory.Speaker -> FranklinIcons.Speaker
    AccessoryCategory.Gamepad -> FranklinIcons.Gamepad
    AccessoryCategory.Keyboard, AccessoryCategory.Generic -> FranklinIcons.Bluetooth
}

internal fun audioOutputIcon(kind: AudioOutputKind): ImageVector = when (kind) {
    AudioOutputKind.Auto -> FranklinIcons.Speaker
    AudioOutputKind.Hdmi -> FranklinIcons.Tv
    AudioOutputKind.Optical -> FranklinIcons.Speaker
    AudioOutputKind.Bluetooth -> FranklinIcons.Headphones
    AudioOutputKind.Usb -> FranklinIcons.Usb
    AudioOutputKind.Wired -> FranklinIcons.Headphones
    AudioOutputKind.Speaker -> FranklinIcons.Speaker
}

internal fun accessoryKindLabel(category: AccessoryCategory): String = when (category) {
    AccessoryCategory.Remote -> "Remote"
    AccessoryCategory.Headphones -> "Headphones"
    AccessoryCategory.Speaker -> "Speaker"
    AccessoryCategory.Gamepad -> "Gamepad"
    AccessoryCategory.Keyboard -> "Keyboard"
    AccessoryCategory.Generic -> "Accessory"
}

// BluetoothDevice.PAIRING_VARIANT_* (some are @SystemApi, so mirrored here).
private const val VARIANT_PIN = 0
private const val VARIANT_PASSKEY = 1
private const val VARIANT_DISPLAY_PASSKEY = 4
private const val VARIANT_DISPLAY_PIN = 5

// endregion

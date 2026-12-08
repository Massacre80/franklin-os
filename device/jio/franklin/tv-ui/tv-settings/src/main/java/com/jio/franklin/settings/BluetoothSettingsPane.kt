package com.jio.franklin.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import com.jio.franklin.ui.bluetooth.PairingPhase
import com.jio.franklin.ui.components.FranklinButtonGroup
import com.jio.franklin.ui.components.FranklinConnectedButton
import com.jio.franklin.ui.components.FranklinDialogOverlay
import com.jio.franklin.ui.components.FranklinSection
import com.jio.franklin.ui.components.FranklinSettingRow
import com.jio.franklin.ui.components.FranklinStatusPill
import com.jio.franklin.ui.components.FranklinToggleRow
import com.jio.franklin.ui.icons.FranklinIcons
import com.jio.franklin.ui.theme.FranklinShapes
import com.jio.franklin.ui.theme.FranklinTheme

/**
 * Remotes & Accessories + Full Bluetooth Pairing Screen (BLE HOGP + Classic Bluetooth).
 * Uses standard androidx.compose.foundation.lazy.LazyColumn (NO deprecated tv-foundation).
 */
@Composable
fun RemotesAndBluetoothPane(
    btState: BluetoothUiState,
    onToggleBluetooth: (Boolean) -> Unit,
    onStartPairingScan: () -> Unit,
    onStopPairingScan: () -> Unit,
    onPairDevice: (BluetoothAccessory) -> Unit,
    onConnectDevice: (BluetoothAccessory) -> Unit,
    onDisconnectDevice: (BluetoothAccessory) -> Unit,
    onForgetDevice: (BluetoothAccessory) -> Unit,
    onConfirmPairing: (Boolean) -> Unit,
    onLaunchDedicatedRemotePair: () -> Unit,
    pairRequested: Boolean = false,
    onPairRequestHandled: () -> Unit = {},
    onSubpageActiveChange: (Boolean) -> Unit = {},
) {
    var pairingMode by remember { mutableStateOf(false) }
    var selectedPaired by remember { mutableStateOf<BluetoothAccessory?>(null) }
    var confirmForget by remember { mutableStateOf<BluetoothAccessory?>(null) }

    val panelFocus = remember { FocusRequester() }
    val pairedRowFocus = remember { mutableMapOf<String, FocusRequester>() }
    var lastSelectedAddress by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(pairingMode, selectedPaired) {
        onSubpageActiveChange(pairingMode || selectedPaired != null)
        val sel = selectedPaired
        if (sel != null) {
            lastSelectedAddress = sel.address
            // Let the action panel compose, then move focus into it.
            kotlinx.coroutines.delay(32)
            runCatching { panelFocus.requestFocus() }
        } else if (!pairingMode) {
            lastSelectedAddress?.let { addr -> runCatching { pairedRowFocus[addr]?.requestFocus() } }
        }
    }

    // The accessory action panel is a sub-level: Back closes it and returns to the device row.
    BackHandler(enabled = selectedPaired != null && !pairingMode && confirmForget == null) {
        selectedPaired = null
    }

    // Deep link from Quick Settings: go straight to the pairing scan (Bluetooth must be on).
    LaunchedEffect(pairRequested) {
        if (!pairRequested) return@LaunchedEffect
        if (btState.isBluetoothEnabled) {
            pairingMode = true
            onStartPairingScan()
        }
        onPairRequestHandled()
    }

    val colors = FranklinTheme.colors

    if (pairingMode) {
        BackHandler {
            onStopPairingScan()
            pairingMode = false
        }
        val pairingFirstFocus = remember { FocusRequester() }
        LaunchedEffect(Unit) { runCatching { pairingFirstFocus.requestFocus() } }
        // Dedicated Bluetooth Pairing Screen inside Settings
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Pair Bluetooth Accessory",
                        style = FranklinTheme.typography.screenTitle,
                        color = colors.onSurface,
                    )
                    Text(
                        text = "Put your remote, headphones, speaker, or gamepad into pairing mode.",
                        style = FranklinTheme.typography.body,
                        color = colors.onSurfaceVariant,
                    )
                }
                val (badgeText, dotColor) = when (btState.phase) {
                    PairingPhase.Scanning -> "SCANNING" to colors.secondary
                    PairingPhase.Pairing -> "PAIRING" to colors.warning
                    PairingPhase.Connecting -> "CONNECTING" to colors.secondary
                    PairingPhase.Connected -> "CONNECTED" to colors.success
                    PairingPhase.Error -> "ERROR" to colors.error
                    else -> "IDLE" to colors.onSurfaceMuted
                }
                FranklinStatusPill(text = badgeText, dotColor = dotColor)
            }

            FranklinButtonGroup {
                FranklinConnectedButton(
                    text = "Back",
                    position = FranklinShapes.GroupPosition.First,
                    onClick = {
                        onStopPairingScan()
                        pairingMode = false
                    },
                    height = 38.dp,
                    modifier = Modifier.focusRequester(pairingFirstFocus),
                )
                FranklinConnectedButton(
                    text = "Scan again",
                    leadingIcon = FranklinIcons.Refresh,
                    position = FranklinShapes.GroupPosition.Middle,
                    selected = btState.phase != PairingPhase.Scanning,
                    onClick = onStartPairingScan,
                    height = 38.dp,
                )
                FranklinConnectedButton(
                    text = "Jio Remote Guided Pair",
                    leadingIcon = FranklinIcons.Remote,
                    position = FranklinShapes.GroupPosition.Last,
                    onClick = onLaunchDedicatedRemotePair,
                    height = 38.dp,
                )
            }

            btState.statusDetail?.let { detail ->
                Text(
                    text = detail,
                    style = FranklinTheme.typography.body,
                    color = colors.error,
                )
            }

            FranklinSection(
                title = "Nearby Devices",
                trailing = "${btState.nearbyDevices.size} FOUND",
            ) {
                if (btState.nearbyDevices.isEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(64.dp)
                            .clip(FranklinShapes.Card)
                            .background(colors.surfaceContainerLow)
                            .border(1.dp, colors.outline, FranklinShapes.Card)
                            .padding(horizontal = 18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(
                            imageVector = FranklinIcons.Bluetooth,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = colors.secondary,
                        )
                        Text(
                            text = "Searching for BLE remotes and classic Bluetooth accessories...",
                            style = FranklinTheme.typography.body,
                            color = colors.onSurfaceVariant,
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.focusRestorer(),
                        verticalArrangement = Arrangement.spacedBy(FranklinShapes.GroupGap),
                    ) {
                        itemsIndexed(btState.nearbyDevices, key = { _, item -> item.address }) { idx, dev ->
                            val pos = FranklinShapes.groupPosition(idx, btState.nearbyDevices.size)
                            val active = btState.activeDeviceAddress == dev.address
                            val statusText = when {
                                active && btState.phase == PairingPhase.Pairing -> "Pairing..."
                                active && btState.phase == PairingPhase.Connecting -> "Connecting..."
                                active && btState.phase == PairingPhase.Connected -> "Connected"
                                dev.isBle -> "BLE"
                                else -> "BT"
                            }
                            FranklinSettingRow(
                                title = dev.name,
                                subtitle = dev.address + (dev.rssi?.let { "  ·  ${it} dBm" } ?: ""),
                                leadingIcon = accessoryIcon(dev.category),
                                value = statusText,
                                valueMonospace = true,
                                position = pos,
                                onClick = { onPairDevice(dev) },
                            )
                        }
                    }
                }
            }
        }
    } else {
        // Main Remotes & Accessories pane
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .focusRestorer(),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Remotes & Accessories",
                        style = FranklinTheme.typography.screenTitle,
                        color = colors.onSurface,
                    )
                    Text(
                        text = "Pair BLE remotes, Bluetooth headphones, speakers, and game controllers.",
                        style = FranklinTheme.typography.body,
                        color = colors.onSurfaceVariant,
                    )
                }
            }

            item {
                FranklinSection(title = "Bluetooth") {
                    FranklinToggleRow(
                        title = "Bluetooth",
                        subtitle = if (btState.isBluetoothEnabled) "Visible as ${btState.adapterName}" else "Turned off",
                        leadingIcon = FranklinIcons.Bluetooth,
                        checked = btState.isBluetoothEnabled,
                        position = FranklinShapes.GroupPosition.First,
                        onToggle = onToggleBluetooth,
                        modifier = Modifier.paneFirstFocusTarget(),
                    )
                    FranklinSettingRow(
                        title = "Pair Bluetooth accessory",
                        subtitle = "Scan for nearby remotes, headphones, speakers & gamepads",
                        leadingIcon = FranklinIcons.Plus,
                        position = FranklinShapes.GroupPosition.Middle,
                        enabled = btState.isBluetoothEnabled,
                        onClick = {
                            pairingMode = true
                            onStartPairingScan()
                        },
                    )
                    FranklinSettingRow(
                        title = "Pair Jio BLE Remote",
                        subtitle = "Guided automatic HOGP pairing flow",
                        leadingIcon = FranklinIcons.Remote,
                        position = FranklinShapes.GroupPosition.Last,
                        enabled = btState.isBluetoothEnabled,
                        onClick = onLaunchDedicatedRemotePair,
                    )
                }
            }

            item {
                FranklinSection(
                    title = "Paired Accessories",
                    trailing = "${btState.pairedDevices.size} SAVED",
                ) {
                    if (btState.pairedDevices.isEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(56.dp)
                                .clip(FranklinShapes.Card)
                                .background(colors.surfaceContainerLow)
                                .padding(horizontal = 18.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "No Bluetooth accessories paired yet.",
                                style = FranklinTheme.typography.body,
                                color = colors.onSurfaceVariant,
                            )
                        }
                    } else {
                        btState.pairedDevices.forEachIndexed { idx, dev ->
                            val pos = FranklinShapes.groupPosition(idx, btState.pairedDevices.size)
                            val detail = buildString {
                                append(if (dev.isConnected) "Connected" else "Saved")
                                dev.batteryPercent?.let { append(" · $it%") }
                            }
                            FranklinSettingRow(
                                title = dev.name,
                                subtitle = dev.address,
                                leadingIcon = accessoryIcon(dev.category),
                                value = detail,
                                valueMonospace = dev.batteryPercent != null,
                                position = pos,
                                onClick = {
                                    selectedPaired = if (selectedPaired?.address == dev.address) null else dev
                                },
                                modifier = Modifier.focusRequester(pairedRowFocus.getOrPut(dev.address) { FocusRequester() }),
                            )
                        }
                    }
                }
            }

            selectedPaired?.let { dev ->
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(FranklinShapes.Card)
                            .background(colors.surfaceContainerLow)
                            .border(1.dp, colors.outline, FranklinShapes.Card)
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = dev.name,
                                style = FranklinTheme.typography.rowTitleFocused,
                                color = colors.onSurface,
                            )
                            Text(
                                text = dev.address,
                                style = FranklinTheme.typography.monoTag,
                                color = colors.onSurfaceMuted,
                            )
                        }
                        FranklinButtonGroup(modifier = Modifier.fillMaxWidth()) {
                            FranklinConnectedButton(
                                text = if (dev.isConnected) "Disconnect" else "Connect",
                                position = FranklinShapes.GroupPosition.First,
                                selected = !dev.isConnected,
                                onClick = {
                                    if (dev.isConnected) onDisconnectDevice(dev) else onConnectDevice(dev)
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .focusRequester(panelFocus),
                                height = 40.dp,
                            )
                            FranklinConnectedButton(
                                text = "Forget",
                                position = FranklinShapes.GroupPosition.Last,
                                destructive = true,
                                onClick = { confirmForget = dev },
                                modifier = Modifier.weight(1f),
                                height = 40.dp,
                            )
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(12.dp)) }
        }
    }

    // M3E Bluetooth Passkey / Confirmation Dialog
    btState.confirmationPrompt?.let { prompt ->
        val body = if (prompt.passkey != null) {
            "Verify passkey ${prompt.passkey} matches on ${prompt.deviceName} before pairing."
        } else {
            "Pair and connect with ${prompt.deviceName}?"
        }
        FranklinDialogOverlay(
            title = "Pair ${prompt.deviceName}?",
            body = body,
            primaryLabel = "Pair",
            onPrimary = { onConfirmPairing(true) },
            secondaryLabel = "Cancel",
            onSecondary = { onConfirmPairing(false) },
        )
    }

    // Forget accessory confirmation dialog
    confirmForget?.let { dev ->
        FranklinDialogOverlay(
            title = "Forget ${dev.name}?",
            body = "Your TV will no longer automatically reconnect to this Bluetooth accessory until you pair it again.",
            primaryLabel = "Forget",
            destructive = true,
            onPrimary = {
                onForgetDevice(dev)
                if (selectedPaired?.address == dev.address) selectedPaired = null
                confirmForget = null
            },
            secondaryLabel = "Cancel",
            onSecondary = { confirmForget = null },
        )
    }
}

internal fun accessoryIcon(category: AccessoryCategory): ImageVector = when (category) {
    AccessoryCategory.Remote -> FranklinIcons.Remote
    AccessoryCategory.Headphones -> FranklinIcons.Headphones
    AccessoryCategory.Speaker -> FranklinIcons.Speaker
    AccessoryCategory.Gamepad -> FranklinIcons.Gamepad
    AccessoryCategory.Keyboard, AccessoryCategory.Generic -> FranklinIcons.Bluetooth
}


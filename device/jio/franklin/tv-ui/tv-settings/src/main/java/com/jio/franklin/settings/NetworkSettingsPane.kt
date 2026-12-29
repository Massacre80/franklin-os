package com.jio.franklin.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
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
import com.jio.franklin.ui.wifi.EthernetDetails
import com.jio.franklin.ui.wifi.FranklinWifiUiState
import com.jio.franklin.ui.wifi.SavedWifiEntry
import com.jio.franklin.ui.wifi.WifiConnectedDetails
import com.jio.franklin.ui.wifi.WifiNetworkEntry
import com.jio.franklin.ui.wifi.WifiRadioState
import com.jio.franklin.ui.wifi.WifiRowStatus
import com.jio.franklin.ui.wifi.WifiSecurity
import kotlinx.coroutines.delay

/** Maximum time to wait for a deep-linked Quick Settings SSID to appear in scan results. */
private const val JOIN_REQUEST_WAIT_MS = 8000L

private sealed interface NetworkPageRoute {
    data object Main : NetworkPageRoute
    data class WifiDetails(val ssid: String, val returnToSaved: Boolean = false) : NetworkPageRoute
    data object SavedNetworks : NetworkPageRoute
    data object AddNetwork : NetworkPageRoute
    data object Ethernet : NetworkPageRoute

    val depth: Int
        get() = when (this) {
            Main -> 0
            SavedNetworks, AddNetwork, Ethernet -> 1
            is WifiDetails -> if (returnToSaved) 2 else 1
        }
}

/**
 * Paper `Settings · 07 / 07b / 07c / 07d / 07e / 07f` — Flattened AOSP TvSettings Network & Wi-Fi pane.
 *
 * - Wi-Fi toggle + top `Scanning… / Scan again` + `Add network` live directly on `Network & Internet`.
 * - Turning Wi-Fi off collapses the scan bar & available list immediately (zero phantom "Scanning…").
 * - Saved in-range networks appear once at the top of `Available Networks`; all saved networks
 *   (split into `In Range` vs `Not in Range`) live in the `Saved networks` internal subpage.
 * - Dialog vs. Subpage: multi-action/multi-field flows use internal subpages; single-field password
 *   entry & destructive Forget confirmations use modal overlays.
 */
@Composable
internal fun NetworkSettingsPane(
    wifi: FranklinWifiUiState,
    onSetWifiVisible: (Boolean) -> Unit,
    onToggleWifi: (Boolean) -> Unit,
    onToggleEthernet: (Boolean) -> Unit,
    onScanWifi: () -> Unit,
    onConnectWifi: (ssid: String, password: String?, security: WifiSecurity, hidden: Boolean) -> Unit,
    onConnectSavedWifi: (ssid: String, networkId: Int) -> Unit,
    onCancelConnect: () -> Unit,
    onClearWifiFailure: (String) -> Unit,
    onDisconnectWifi: () -> Unit,
    onForgetWifi: (ssid: String, networkId: Int) -> Unit,
    onOpenCaptivePortal: () -> Unit,
    joinWifiRequest: String? = null,
    onJoinWifiRequestHandled: () -> Unit = {},
    onSubpageActiveChange: (Boolean) -> Unit = {},
) {
    var route by remember { mutableStateOf<NetworkPageRoute>(NetworkPageRoute.Main) }
    var passwordPrompt by remember { mutableStateOf<WifiNetworkEntry?>(null) }
    var confirmForget by remember { mutableStateOf<Pair<String, Int>?>(null) }
    val rowFocusBySsid = remember { mutableMapOf<String, FocusRequester>() }
    var lastFocusedSsid by remember { mutableStateOf<String?>(null) }

    DisposableEffect(Unit) {
        onSetWifiVisible(true)
        onDispose { onSetWifiVisible(false) }
    }

    LaunchedEffect(wifi.connectedWifi?.ssid, wifi.availableNetworks) {
        val valid = buildSet {
            wifi.connectedWifi?.ssid?.let(::add)
            wifi.availableNetworks.forEach { add(it.ssid) }
        }
        rowFocusBySsid.keys.retainAll(valid)
    }

    LaunchedEffect(route) {
        onSubpageActiveChange(route != NetworkPageRoute.Main)
    }

    val returnFocusRequester = if (route == NetworkPageRoute.Main) {
        lastFocusedSsid?.let { rowFocusBySsid[it] }
    } else null
    FranklinInitialFocusEffect(
        requester = returnFocusRequester ?: FocusRequester.Default,
        key = route to lastFocusedSsid,
        enabled = returnFocusRequester != null,
    )

    // Deep link from Quick Settings to join a specific secured SSID, bounded by timeout.
    LaunchedEffect(joinWifiRequest, wifi.availableNetworks) {
        val ssid = joinWifiRequest ?: return@LaunchedEffect
        route = NetworkPageRoute.Main
        val match = wifi.availableNetworks.firstOrNull { it.ssid == ssid }
        if (match != null) {
            passwordPrompt = match
            onJoinWifiRequestHandled()
        } else {
            delay(JOIN_REQUEST_WAIT_MS)
            onJoinWifiRequestHandled()
        }
    }

    val noModalOpen = passwordPrompt == null && confirmForget == null
    BackHandler(enabled = route != NetworkPageRoute.Main && noModalOpen) {
        route = when (val r = route) {
            is NetworkPageRoute.WifiDetails -> if (r.returnToSaved) NetworkPageRoute.SavedNetworks else NetworkPageRoute.Main
            else -> NetworkPageRoute.Main
        }
    }

    Box(modifier = Modifier.fillMaxWidth()) {
        SettingsPages(
            page = route,
            depth = { it.depth },
            label = "networkSubpage",
        ) { shown ->
            when (shown) {
                NetworkPageRoute.Main -> NetworkMainPage(
                    wifi = wifi,
                    rowFocusBySsid = rowFocusBySsid,
                    onToggleWifi = onToggleWifi,
                    onScanWifi = onScanWifi,
                    onOpenAddNetwork = {
                        lastFocusedSsid = null
                        route = NetworkPageRoute.AddNetwork
                    },
                    onOpenConnectedDetails = { ssid ->
                        lastFocusedSsid = ssid
                        route = NetworkPageRoute.WifiDetails(ssid, returnToSaved = false)
                    },
                    onOpenCaptivePortal = onOpenCaptivePortal,
                    onClickAvailable = { net ->
                        lastFocusedSsid = net.ssid
                        when {
                            net.status.isInProgress -> onCancelConnect()
                            net.status == WifiRowStatus.Unsupported -> Unit
                            net.status.isError -> {
                                onClearWifiFailure(net.ssid)
                                if (net.secured) {
                                    passwordPrompt = net
                                } else {
                                    onConnectWifi(net.ssid, null, net.security, false)
                                }
                            }
                            net.isSaved -> {
                                // Internal subpage (matches BT · 02): Connect (first focus) + Forget + Signal.
                                route = NetworkPageRoute.WifiDetails(net.ssid, returnToSaved = false)
                            }
                            net.secured -> passwordPrompt = net
                            else -> onConnectWifi(net.ssid, null, net.security, false)
                        }
                    },
                    onOpenSavedNetworks = {
                        lastFocusedSsid = null
                        route = NetworkPageRoute.SavedNetworks
                    },
                    onOpenEthernet = {
                        lastFocusedSsid = null
                        route = NetworkPageRoute.Ethernet
                    },
                )

                is NetworkPageRoute.WifiDetails -> {
                    val backTarget = if (shown.returnToSaved) NetworkPageRoute.SavedNetworks else NetworkPageRoute.Main
                    WifiDetailsSubpage(
                        ssid = shown.ssid,
                        wifi = wifi,
                        onBack = { route = backTarget },
                        onConnectSaved = { ssid, id ->
                            onConnectSavedWifi(ssid, id)
                            route = NetworkPageRoute.Main
                        },
                        onEnterNewPassword = { net ->
                            onClearWifiFailure(net.ssid)
                            passwordPrompt = net
                        },
                        onDisconnect = {
                            onDisconnectWifi()
                            route = backTarget
                        },
                        onRequestForget = { ssid, id -> confirmForget = ssid to id },
                        onOpenCaptivePortal = onOpenCaptivePortal,
                    )
                }

                NetworkPageRoute.SavedNetworks -> SavedNetworksSubpage(
                    wifi = wifi,
                    onBack = { route = NetworkPageRoute.Main },
                    onOpenInRangeDetails = { ssid ->
                        route = NetworkPageRoute.WifiDetails(ssid, returnToSaved = true)
                    },
                    onRequestForgetOutOfRange = { entry ->
                        // Out-of-range saved network has only 1 possible action (Forget): open confirmation directly.
                        confirmForget = entry.ssid to entry.networkId
                    },
                )

                NetworkPageRoute.AddNetwork -> AddHiddenNetworkSubpage(
                    onBack = { route = NetworkPageRoute.Main },
                    onConnect = { ssid, security, password ->
                        onConnectWifi(ssid, password, security, true)
                        route = NetworkPageRoute.Main
                    },
                )

                NetworkPageRoute.Ethernet -> EthernetSubpage(
                    eth = wifi.ethernet,
                    onToggleEthernet = onToggleEthernet,
                    onBack = { route = NetworkPageRoute.Main },
                )
            }
        }

        confirmForget?.let { (ssid, netId) ->
            FranklinDialogOverlay(
                title = "Forget $ssid?",
                body = "This TV will disconnect and remove the saved password for $ssid.",
                primaryLabel = "Forget",
                destructive = true,
                onPrimary = {
                    confirmForget = null
                    onForgetWifi(ssid, netId)
                    if (route is NetworkPageRoute.WifiDetails) {
                        val r = route as NetworkPageRoute.WifiDetails
                        route = if (r.returnToSaved) NetworkPageRoute.SavedNetworks else NetworkPageRoute.Main
                    }
                },
                secondaryLabel = "Cancel",
                onSecondary = { confirmForget = null },
            )
        }

        passwordPrompt?.let { net ->
            key(net.ssid) {
                FranklinTextInputDialog(
                    title = "Connect to ${net.ssid}",
                    body = "Enter the ${net.securityLabel} password for ${net.ssid} (${net.band}).",
                    primaryLabel = "Connect",
                    placeholder = "Wi-Fi password",
                    isPassword = true,
                    resetKey = net.ssid,
                    validate = { pwd ->
                        val isWpa = net.security == WifiSecurity.Psk || net.security == WifiSecurity.Sae
                        when {
                            isWpa && pwd.length !in 8..64 -> "Password must be 8–64 characters"
                            !isWpa && pwd.isEmpty() -> "Enter a Wi-Fi password"
                            else -> null
                        }
                    },
                    onConfirm = { pwd ->
                        passwordPrompt = null
                        onConnectWifi(net.ssid, pwd, net.security, false)
                        if (route is NetworkPageRoute.WifiDetails) {
                            route = NetworkPageRoute.Main
                        }
                    },
                    onDismiss = { passwordPrompt = null },
                )
            }
        }
    }
}

// region Main page (`Settings · 07` & `07b`)

@Composable
private fun NetworkMainPage(
    wifi: FranklinWifiUiState,
    rowFocusBySsid: MutableMap<String, FocusRequester>,
    onToggleWifi: (Boolean) -> Unit,
    onScanWifi: () -> Unit,
    onOpenAddNetwork: () -> Unit,
    onOpenConnectedDetails: (String) -> Unit,
    onOpenCaptivePortal: () -> Unit,
    onClickAvailable: (WifiNetworkEntry) -> Unit,
    onOpenSavedNetworks: () -> Unit,
    onOpenEthernet: () -> Unit,
) {
    val colors = FranklinTheme.colors
    val wifiOn = wifi.radioState == WifiRadioState.On
    val connected = wifi.connectedWifi
    val available = wifi.availableNetworks
    val eth = wifi.ethernet

    LazyColumn(
        modifier = Modifier
            .fillMaxWidth()
            .focusGroup()
            .focusRestorer(),
        contentPadding = PaddingValues(bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(key = "header", contentType = "header") {
            Text(
                text = "Network & Internet",
                style = FranklinTheme.typography.screenTitle,
                color = colors.onSurface,
            )
        }

        // Master Wi-Fi toggle (grouped with clean Off note when Wi-Fi is Off/TurningOff)
        item(key = "wifi_toggle", contentType = "toggle_group") {
            val showOffNote = wifi.radioState == WifiRadioState.Off || wifi.radioState == WifiRadioState.TurningOff
            Column(verticalArrangement = Arrangement.spacedBy(FranklinShapes.GroupGap)) {
                FranklinToggleRow(
                    title = "Wi-Fi",
                    subtitle = when (wifi.radioState) {
                        WifiRadioState.Unknown -> "Checking…"
                        WifiRadioState.TurningOn -> "Turning on…"
                        WifiRadioState.TurningOff -> "Turning off…"
                        WifiRadioState.On -> "On"
                        WifiRadioState.Off -> "Off"
                    },
                    leadingContent = { focused ->
                        Box(
                            modifier = Modifier.size(30.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (wifi.isRadioTransitioning) {
                                FranklinSpinner(
                                    size = 16.dp,
                                    color = if (focused) colors.onPrimary else colors.onSurfaceVariant,
                                )
                            } else {
                                Icon(
                                    imageVector = if (wifi.wifiEnabled) FranklinIcons.Wifi else FranklinIcons.WifiOff,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                    tint = if (focused) colors.onPrimary else colors.onSurfaceVariant,
                                )
                            }
                        }
                    },
                    checked = wifi.wifiEnabled,
                    enabled = !wifi.isRadioTransitioning && wifi.radioState != WifiRadioState.Unknown,
                    position = if (showOffNote) FranklinShapes.GroupPosition.First else FranklinShapes.GroupPosition.Single,
                    onToggle = onToggleWifi,
                    modifier = Modifier.paneFirstFocusTarget(),
                )
                if (showOffNote) {
                    SettingsNoteRow(
                        text = "Wi-Fi is turned off. Turn it on to scan and connect to networks.",
                        icon = FranklinIcons.Info,
                        position = FranklinShapes.GroupPosition.Last,
                    )
                }
            }
        }

        // Top action group (ONLY when Wi-Fi is On — never buried below the network list!)
        if (wifiOn) {
            item(key = "wifi_actions", contentType = "actions") {
                FranklinButtonGroup {
                    FranklinConnectedButton(
                        text = if (wifi.isScanning) "Scanning…" else "Scan again",
                        leadingIcon = FranklinIcons.Refresh,
                        loading = wifi.isScanning,
                        position = FranklinShapes.GroupPosition.First,
                        onClick = onScanWifi,
                        height = 38.dp,
                        modifier = Modifier.widthIn(min = 132.dp),
                    )
                    FranklinConnectedButton(
                        text = "Add network",
                        leadingIcon = FranklinIcons.Plus,
                        position = FranklinShapes.GroupPosition.Last,
                        onClick = onOpenAddNetwork,
                        height = 38.dp,
                    )
                }
            }
        }

        // Connected Network
        if (wifiOn && connected != null) {
            item(key = "connected_section", contentType = "connected") {
                FranklinSection(title = "Connected Network") {
                    ConnectedWifiRow(
                        connected = connected,
                        onClick = {
                            if (connected.captivePortal) {
                                onOpenCaptivePortal()
                            } else {
                                onOpenConnectedDetails(connected.ssid)
                            }
                        },
                        modifier = Modifier.focusRequester(
                            rowFocusBySsid.getOrPut(connected.ssid) { FocusRequester() },
                        ),
                    )
                }
            }
        }

        // Available Networks (saved in-range prioritized first, zero duplication, FirstSeenOrder pinned)
        if (wifiOn) {
            item(key = "available_section", contentType = "available") {
                val footerText = when {
                    wifi.isScanning && available.isEmpty() -> "Looking for nearby Wi-Fi networks…"
                    wifi.isScanning -> "Still scanning for nearby networks…"
                    available.isEmpty() -> "No Wi-Fi networks found. Press Scan again to retry."
                    else -> null
                }
                val totalRows = available.size + if (footerText != null) 1 else 0
                FranklinSection(
                    title = "Available Networks",
                    trailing = "${available.size} FOUND",
                ) {
                    available.forEachIndexed { idx, net ->
                        key(net.ssid) {
                            AvailableWifiRow(
                                net = net,
                                position = FranklinShapes.groupPosition(idx, totalRows),
                                onClick = { onClickAvailable(net) },
                                modifier = Modifier.focusRequester(
                                    rowFocusBySsid.getOrPut(net.ssid) { FocusRequester() },
                                ),
                            )
                        }
                    }
                    if (footerText != null) {
                        SettingsNoteRow(
                            text = footerText,
                            icon = if (wifi.isScanning) FranklinIcons.Search else FranklinIcons.Info,
                            position = FranklinShapes.groupPosition(totalRows - 1, totalRows),
                        )
                    }
                }
            }
        }

        // Ethernet & Saved (always accessible, even while Wi-Fi is Off)
        item(key = "ethernet_saved", contentType = "footer_group") {
            val showSaved = wifi.totalSavedCount > 0
            FranklinSection(title = "Ethernet & Saved") {
                if (showSaved) {
                    val savedSummary = buildString {
                        append("${wifi.totalSavedCount} saved")
                        if (wifi.savedOutOfRange.isNotEmpty()) {
                            append(" · ${wifi.savedOutOfRange.size} not in range")
                        }
                    }
                    FranklinSettingRow(
                        title = "Saved networks",
                        subtitle = if (!wifiOn) "$savedSummary · Manage or forget networks" else null,
                        value = if (wifiOn) savedSummary else null,
                        leadingContent = { focused -> SettingsIconTile(FranklinIcons.Bookmark, focused) },
                        position = FranklinShapes.GroupPosition.First,
                        onClick = onOpenSavedNetworks,
                    )
                }
                FranklinSettingRow(
                    title = "Ethernet",
                    subtitle = if (!wifiOn) {
                        if (eth.linkUp) "Connected · ${eth.speedMbps.takeIf { it > 0 } ?: 100} Mbps · ${eth.ipAddress}"
                        else "Cable unplugged · ${eth.interfaceName}"
                    } else null,
                    value = if (wifiOn) {
                        if (eth.linkUp) "${eth.speedMbps.takeIf { it > 0 } ?: 100} Mbps" else "Cable unplugged"
                    } else null,
                    valueMonospace = wifiOn && eth.linkUp,
                    leadingContent = { focused -> SettingsIconTile(FranklinIcons.Ethernet, focused) },
                    position = if (showSaved) FranklinShapes.GroupPosition.Last else FranklinShapes.GroupPosition.Single,
                    onClick = onOpenEthernet,
                )
            }
        }
    }
}

@Composable
private fun ConnectedWifiRow(
    connected: WifiConnectedDetails,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = FranklinTheme.colors
    val isWarning = connected.status == WifiRowStatus.NoInternet || connected.status == WifiRowStatus.SignIn
    val statusText = buildList {
        add(connected.status.label ?: "Connected")
        if (connected.band.isNotBlank()) add(connected.band)
        if (connected.linkSpeedMbps > 0 && !isWarning) add("${connected.linkSpeedMbps} Mbps")
    }.joinToString(" · ")

    FranklinSettingRow(
        title = connected.ssid,
        subtitle = statusText,
        leadingContent = { focused ->
            SettingsIconTile(
                icon = FranklinIcons.Wifi,
                focused = focused,
                iconTintOverride = if (isWarning && !focused) colors.warning else null,
            )
        },
        value = if (connected.captivePortal) "Sign in" else "Details",
        position = FranklinShapes.GroupPosition.Single,
        onClick = onClick,
        modifier = modifier,
    )
}

@Composable
private fun AvailableWifiRow(
    net: WifiNetworkEntry,
    position: FranklinShapes.GroupPosition,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = FranklinTheme.colors
    val subtitle = when {
        net.status.isInProgress -> net.status.label ?: "Connecting…"
        net.status.isError -> net.status.label ?: "Couldn't connect"
        net.status == WifiRowStatus.Unsupported -> net.status.label ?: "Enterprise (not supported)"
        else -> buildList {
            if (net.isSaved) add("Saved")
            add(net.securityLabel)
            if (net.band.isNotBlank()) add(net.band)
        }.joinToString(" · ")
    }

    FranklinSettingRow(
        title = net.ssid,
        subtitle = subtitle,
        leadingContent = { focused -> SettingsIconTile(FranklinIcons.Wifi, focused) },
        showChevron = false,
        enabled = net.status != WifiRowStatus.Unsupported,
        position = position,
        onClick = onClick,
        modifier = modifier,
        trailingContent = { focused ->
            val tint = if (focused) colors.onPrimary else colors.onSurfaceVariant
            when {
                net.status.isInProgress -> Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (focused) {
                        Text(text = "Cancel", style = FranklinTheme.typography.body, color = tint)
                    }
                    FranklinSpinner(size = 16.dp, color = tint)
                }
                net.status.isError -> Text(
                    text = "Try again",
                    style = FranklinTheme.typography.body,
                    color = if (focused) colors.onPrimary else colors.error,
                )
                else -> Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(modifier = Modifier.width(14.dp), contentAlignment = Alignment.Center) {
                        if (net.secured) {
                            Icon(
                                imageVector = FranklinIcons.Lock,
                                contentDescription = "Secured",
                                modifier = Modifier.size(13.dp),
                                tint = if (focused) colors.onPrimary else colors.onSurfaceMuted,
                            )
                        }
                    }
                    SettingsSignalBars(
                        barsFilled = when {
                            net.signalLevel >= 3 -> 3
                            net.signalLevel == 2 -> 2
                            else -> 1
                        },
                        focused = focused,
                    )
                }
            }
        },
    )
}

// endregion

// region Wi-Fi Details Subpage (`Settings · 07c`) — handles both Connected & Saved-in-Range

@Composable
private fun WifiDetailsSubpage(
    ssid: String,
    wifi: FranklinWifiUiState,
    onBack: () -> Unit,
    onConnectSaved: (ssid: String, networkId: Int) -> Unit,
    onEnterNewPassword: (WifiNetworkEntry) -> Unit,
    onDisconnect: () -> Unit,
    onRequestForget: (ssid: String, networkId: Int) -> Unit,
    onOpenCaptivePortal: () -> Unit,
) {
    val connected = wifi.connectedWifi?.takeIf { it.ssid == ssid }
    val inRange = wifi.availableNetworks.firstOrNull { it.ssid == ssid }
    val saved = wifi.savedInRange.firstOrNull { it.ssid == ssid }
        ?: wifi.savedOutOfRange.firstOrNull { it.ssid == ssid }

    // If the network disappeared (e.g. forgotten elsewhere or Wi-Fi turned off), return cleanly.
    LaunchedEffect(connected == null && inRange == null && saved == null) {
        if (connected == null && inRange == null && saved == null) onBack()
    }

    val firstFocus = remember { FocusRequester() }
    FranklinInitialFocusEffect(requester = firstFocus, key = ssid)

    val networkId = connected?.networkId?.takeIf { it >= 0 }
        ?: inRange?.savedNetworkId?.takeIf { it >= 0 }
        ?: saved?.networkId
        ?: -1

    val headerSubtitle = when {
        connected != null -> buildList {
            add(connected.status.label ?: "Connected")
            add(connected.band)
            if (connected.linkSpeedMbps > 0) add("${connected.linkSpeedMbps} Mbps")
            if (connected.validated) add("Internet OK")
        }.joinToString(" · ")
        inRange != null -> "Saved · In range · ${inRange.band} · ${inRange.securityLabel}"
        else -> "Saved · Not in range"
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxWidth()
            .focusGroup()
            .focusRestorer(),
        contentPadding = PaddingValues(bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item(key = "header", contentType = "header") {
            SettingsSubpageHeader(
                title = ssid,
                subtitle = headerSubtitle,
                onBack = onBack,
            )
        }

        item(key = "actions", contentType = "section") {
            FranklinSection(title = "Network") {
                if (connected != null) {
                    val rows = buildList {
                        if (connected.captivePortal) add("signin")
                        add("disconnect")
                        if (networkId >= 0) add("forget")
                    }
                    fun pos(id: String) = FranklinShapes.groupPosition(rows.indexOf(id), rows.size)
                    fun focusFirst(id: String) = if (rows.first() == id) Modifier.focusRequester(firstFocus) else Modifier

                    if (connected.captivePortal) {
                        FranklinSettingRow(
                            title = "Sign in to network",
                            subtitle = "Opens captive portal login page",
                            position = pos("signin"),
                            onClick = onOpenCaptivePortal,
                            modifier = focusFirst("signin"),
                        )
                    }
                    FranklinSettingRow(
                        title = "Disconnect",
                        showChevron = false,
                        position = pos("disconnect"),
                        onClick = onDisconnect,
                        modifier = focusFirst("disconnect"),
                    )
                    if (networkId >= 0) {
                        FranklinSettingRow(
                            title = "Forget network",
                            showChevron = false,
                            destructive = true,
                            position = pos("forget"),
                            onClick = { onRequestForget(ssid, networkId) },
                        )
                    }
                } else {
                    val canConnect = inRange != null && networkId >= 0
                    val canUpdatePwd = inRange != null && inRange.secured
                    val rows = buildList {
                        if (canConnect) add("connect")
                        if (canUpdatePwd) add("password")
                        if (networkId >= 0) add("forget")
                    }
                    fun pos(id: String) = FranklinShapes.groupPosition(rows.indexOf(id), rows.size)
                    fun focusFirst(id: String) = if (rows.firstOrNull() == id) Modifier.focusRequester(firstFocus) else Modifier

                    if (canConnect) {
                        FranklinSettingRow(
                            title = "Connect",
                            subtitle = "Connect using saved credentials",
                            showChevron = false,
                            position = pos("connect"),
                            onClick = { onConnectSaved(ssid, networkId) },
                            modifier = focusFirst("connect"),
                        )
                    }
                    if (canUpdatePwd) {
                        FranklinSettingRow(
                            title = "Change password",
                            subtitle = "Enter a new passphrase for $ssid",
                            position = pos("password"),
                            onClick = { onEnterNewPassword(inRange) },
                            modifier = focusFirst("password"),
                        )
                    }
                    if (networkId >= 0) {
                        FranklinSettingRow(
                            title = "Forget network",
                            showChevron = false,
                            destructive = true,
                            position = pos("forget"),
                            onClick = { onRequestForget(ssid, networkId) },
                            modifier = focusFirst("forget"),
                        )
                    }
                }
            }
        }

        if (connected != null) {
            item(key = "signal_link", contentType = "summary") {
                FranklinSection(title = "Signal & Link") {
                    SettingsSummaryRow(
                        cells = listOf(
                            SettingsSummaryCell("Signal", connected.signalLabel),
                            SettingsSummaryCell("Band", connected.band),
                            SettingsSummaryCell(
                                "Link speed",
                                if (connected.linkSpeedMbps > 0) "${connected.linkSpeedMbps} Mbps" else "—",
                                mono = true,
                            ),
                            SettingsSummaryCell("Security", connected.securityLabel, weight = 1.1f),
                        ),
                    )
                }
            }
            item(key = "ip_hw", contentType = "summary") {
                FranklinSection(title = "IP & Hardware") {
                    SettingsSummaryRow(
                        cells = listOf(
                            SettingsSummaryCell("IPv4 address", connected.ipAddress, weight = 1.15f, mono = true),
                            SettingsSummaryCell("Gateway", connected.gateway, mono = true),
                            SettingsSummaryCell("DNS", connected.dnsServers, weight = 0.95f, mono = true),
                            SettingsSummaryCell("Wi-Fi MAC", connected.macAddress, weight = 1.3f, mono = true),
                        ),
                    )
                }
            }
        } else if (inRange != null) {
            item(key = "signal_saved", contentType = "summary") {
                FranklinSection(title = "Signal & Security") {
                    SettingsSummaryRow(
                        cells = listOf(
                            SettingsSummaryCell("Signal", "${inRange.signalLabel} (${inRange.rssi} dBm)"),
                            SettingsSummaryCell("Band", inRange.band),
                            SettingsSummaryCell("Security", inRange.securityLabel),
                            SettingsSummaryCell("Status", "Saved · In range"),
                        ),
                    )
                }
            }
        }
    }
}

// endregion

// region Saved Networks Subpage (`Settings · 07e`)

@Composable
private fun SavedNetworksSubpage(
    wifi: FranklinWifiUiState,
    onBack: () -> Unit,
    onOpenInRangeDetails: (String) -> Unit,
    onRequestForgetOutOfRange: (SavedWifiEntry) -> Unit,
) {
    val colors = FranklinTheme.colors
    val inRange = wifi.savedInRange
    val outOfRange = wifi.savedOutOfRange
    val firstFocus = remember { FocusRequester() }
    val hasRows = inRange.isNotEmpty() || outOfRange.isNotEmpty()

    FranklinInitialFocusEffect(requester = firstFocus, key = "saved_networks", enabled = hasRows)

    LazyColumn(
        modifier = Modifier
            .fillMaxWidth()
            .focusGroup()
            .focusRestorer(),
        contentPadding = PaddingValues(bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item(key = "header", contentType = "header") {
            SettingsSubpageHeader(
                title = "Saved networks",
                subtitle = "${wifi.totalSavedCount} saved networks · In-range networks can connect; out-of-range can be forgotten",
                onBack = onBack,
            )
        }

        if (inRange.isEmpty() && outOfRange.isEmpty()) {
            item(key = "empty", contentType = "note") {
                SettingsNoteRow(
                    text = "No saved Wi-Fi networks on this TV.",
                    icon = FranklinIcons.Info,
                )
            }
        }

        if (inRange.isNotEmpty()) {
            item(key = "in_range", contentType = "section") {
                FranklinSection(title = "In Range", trailing = "${inRange.size}") {
                    inRange.forEachIndexed { idx, entry ->
                        key("in:${entry.ssid}") {
                            FranklinSettingRow(
                                title = entry.ssid,
                                subtitle = if (entry.isConnected) {
                                    "Connected · ${entry.band}"
                                } else {
                                    "In range · ${entry.securityLabel} · ${entry.band}"
                                },
                                leadingContent = { focused -> SettingsIconTile(FranklinIcons.Wifi, focused) },
                                position = FranklinShapes.groupPosition(idx, inRange.size),
                                onClick = { onOpenInRangeDetails(entry.ssid) },
                                modifier = if (idx == 0) Modifier.focusRequester(firstFocus) else Modifier,
                                trailingContent = { focused ->
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        if (entry.isConnected) {
                                            Text(
                                                text = "Details",
                                                style = FranklinTheme.typography.body,
                                                color = if (focused) colors.onPrimary else colors.onSurfaceVariant,
                                            )
                                        } else {
                                            SettingsSignalBars(
                                                barsFilled = when {
                                                    entry.signalLevel >= 3 -> 3
                                                    entry.signalLevel == 2 -> 2
                                                    else -> 1
                                                },
                                                focused = focused,
                                            )
                                        }
                                        Icon(
                                            imageVector = FranklinIcons.ChevronRight,
                                            contentDescription = null,
                                            modifier = Modifier.size(14.dp),
                                            tint = if (focused) colors.onPrimary else colors.onSurfaceMuted,
                                        )
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }

        if (outOfRange.isNotEmpty()) {
            item(key = "out_of_range", contentType = "section") {
                FranklinSection(title = "Not in Range", trailing = "${outOfRange.size}") {
                    outOfRange.forEachIndexed { idx, entry ->
                        key("out:${entry.ssid}") {
                            FranklinSettingRow(
                                title = entry.ssid,
                                subtitle = "Saved · Not in range",
                                leadingContent = { focused ->
                                    SettingsIconTile(
                                        icon = FranklinIcons.WifiOff,
                                        focused = focused,
                                        muted = true,
                                    )
                                },
                                showChevron = false,
                                position = FranklinShapes.groupPosition(idx, outOfRange.size),
                                onClick = { onRequestForgetOutOfRange(entry) },
                                modifier = if (inRange.isEmpty() && idx == 0) Modifier.focusRequester(firstFocus) else Modifier,
                                trailingContent = { focused ->
                                    if (focused) {
                                        Text(
                                            text = "Forget",
                                            style = FranklinTheme.typography.rowTitleFocused,
                                            color = colors.onPrimary,
                                        )
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

// endregion

// region Add Hidden Network Subpage (`Settings · 07f`)

@Composable
private fun AddHiddenNetworkSubpage(
    onBack: () -> Unit,
    onConnect: (ssid: String, security: WifiSecurity, password: String?) -> Unit,
) {
    val colors = FranklinTheme.colors
    val securityChoices = remember { listOf(WifiSecurity.Psk, WifiSecurity.Sae, WifiSecurity.Open) }
    var ssid by remember { mutableStateOf("") }
    var securityIdx by remember { mutableStateOf(0) }
    var password by remember { mutableStateOf("") }
    var editingSsid by remember { mutableStateOf(false) }
    var editingPassword by remember { mutableStateOf(false) }
    val security = securityChoices[securityIdx]
    val needsPassword = security != WifiSecurity.Open
    val canConnect = ssid.trim().isNotEmpty() && (!needsPassword || password.length in 8..64)

    val firstFocus = remember { FocusRequester() }
    FranklinInitialFocusEffect(requester = firstFocus, key = "add_hidden_network")

    Box(modifier = Modifier.fillMaxWidth()) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .focusGroup()
                .focusRestorer(),
            contentPadding = PaddingValues(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item(key = "header", contentType = "header") {
                SettingsSubpageHeader(
                    title = "Add network",
                    subtitle = "Connect to a hidden Wi-Fi network",
                    onBack = onBack,
                )
            }

            item(key = "fields", contentType = "section") {
                val rowCount = if (needsPassword) 3 else 2
                FranklinSection(title = "Network Details") {
                    FranklinSettingRow(
                        title = "Network name (SSID)",
                        subtitle = "Exact case-sensitive name of the hidden network",
                        value = ssid.ifBlank { "Enter name" },
                        valueMonospace = ssid.isNotBlank(),
                        position = FranklinShapes.groupPosition(0, rowCount),
                        onClick = { editingSsid = true },
                        modifier = Modifier.focusRequester(firstFocus),
                    )
                    FranklinSettingRow(
                        title = "Security",
                        subtitle = "Press OK to cycle Open, WPA/WPA2, or WPA3",
                        value = when (security) {
                            WifiSecurity.Psk -> "WPA / WPA2"
                            WifiSecurity.Sae -> "WPA3"
                            else -> "Open (None)"
                        },
                        position = FranklinShapes.groupPosition(1, rowCount),
                        onClick = { securityIdx = (securityIdx + 1) % securityChoices.size },
                    )
                    if (needsPassword) {
                        FranklinSettingRow(
                            title = "Password",
                            subtitle = "8–64 character passphrase",
                            value = if (password.isNotEmpty()) "•".repeat(password.length.coerceAtMost(12)) else "Enter password",
                            valueMonospace = password.isNotEmpty(),
                            position = FranklinShapes.groupPosition(2, rowCount),
                            onClick = { editingPassword = true },
                        )
                    }
                }
            }

            item(key = "buttons", contentType = "actions") {
                FranklinButtonGroup {
                    FranklinConnectedButton(
                        text = "Connect",
                        position = FranklinShapes.GroupPosition.First,
                        enabled = canConnect,
                        selected = canConnect,
                        onClick = {
                            if (canConnect) {
                                onConnect(ssid.trim(), security, if (needsPassword) password else null)
                            }
                        },
                        height = 40.dp,
                    )
                    FranklinConnectedButton(
                        text = "Cancel",
                        position = FranklinShapes.GroupPosition.Last,
                        onClick = onBack,
                        height = 40.dp,
                    )
                }
            }

            item(key = "note", contentType = "note") {
                Text(
                    text = "Saves with hiddenSSID enabled so the TV probes for this network directly.",
                    style = FranklinTheme.typography.caption,
                    color = colors.onSurfaceMuted,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
        }

        if (editingSsid) {
            FranklinTextInputDialog(
                title = "Network name (SSID)",
                body = "Enter the exact name of your hidden Wi-Fi network.",
                primaryLabel = "Save",
                initialValue = ssid,
                placeholder = "Network SSID",
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Text,
                    autoCorrectEnabled = false,
                    imeAction = ImeAction.Done,
                ),
                validate = { raw -> if (raw.trim().isEmpty()) "Enter a network name" else null },
                onConfirm = {
                    ssid = it.trim()
                    editingSsid = false
                },
                onDismiss = { editingSsid = false },
            )
        }

        if (editingPassword) {
            FranklinTextInputDialog(
                title = "Wi-Fi password",
                body = "Enter the passphrase for ${ssid.ifBlank { "this network" }}.",
                primaryLabel = "Save",
                initialValue = password,
                placeholder = "Wi-Fi password",
                isPassword = true,
                validate = { pwd -> if (pwd.length !in 8..64) "Password must be 8–64 characters" else null },
                onConfirm = {
                    password = it
                    editingPassword = false
                },
                onDismiss = { editingPassword = false },
            )
        }
    }
}

// endregion

// region Ethernet Subpage

@Composable
private fun EthernetSubpage(
    eth: EthernetDetails,
    onToggleEthernet: (Boolean) -> Unit,
    onBack: () -> Unit,
) {
    val firstFocus = remember { FocusRequester() }
    FranklinInitialFocusEffect(requester = firstFocus, key = "ethernet_subpage")

    LazyColumn(
        modifier = Modifier
            .fillMaxWidth()
            .focusGroup()
            .focusRestorer(),
        contentPadding = PaddingValues(bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item(key = "header", contentType = "header") {
            SettingsSubpageHeader(
                title = "Ethernet (${eth.interfaceName})",
                subtitle = if (eth.linkUp) {
                    "Wired RJ45 link active · ${if (eth.speedMbps > 0) "${eth.speedMbps} Mbps" else "Up"}"
                } else {
                    "Connect an Ethernet cable to the rear RJ45 port."
                },
                onBack = onBack,
            )
        }
        item(key = "control", contentType = "section") {
            FranklinSection(title = "Interface Control") {
                FranklinToggleRow(
                    title = "Enable Ethernet",
                    subtitle = if (eth.linkUp) {
                        "Link up · ${if (eth.speedMbps > 0) "${eth.speedMbps} Mbps" else "Auto"}"
                    } else {
                        "Cable unplugged"
                    },
                    leadingIcon = FranklinIcons.Ethernet,
                    checked = eth.enabled,
                    position = FranklinShapes.GroupPosition.Single,
                    onToggle = onToggleEthernet,
                    modifier = Modifier.focusRequester(firstFocus),
                )
            }
        }
        item(key = "ip", contentType = "summary") {
            FranklinSection(title = "IPv4 & Hardware") {
                SettingsSummaryRow(
                    cells = listOf(
                        SettingsSummaryCell("IPv4 address", eth.ipAddress, weight = 1.15f, mono = true),
                        SettingsSummaryCell("Gateway", eth.gateway, mono = true),
                        SettingsSummaryCell("DNS", eth.dnsServers, weight = 0.95f, mono = true),
                        SettingsSummaryCell("MAC", eth.macAddress, weight = 1.3f, mono = true),
                    ),
                )
            }
        }
    }
}

// endregion

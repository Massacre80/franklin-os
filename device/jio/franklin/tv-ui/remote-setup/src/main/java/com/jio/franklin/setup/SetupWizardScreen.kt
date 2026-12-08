package com.jio.franklin.setup

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicSecureTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.NetworkWifi1Bar
import androidx.compose.material.icons.rounded.NetworkWifi2Bar
import androidx.compose.material.icons.rounded.NetworkWifi3Bar
import androidx.compose.material.icons.rounded.SignalWifi0Bar
import androidx.compose.material.icons.rounded.SignalWifi4Bar
import androidx.compose.runtime.Composable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.produceState
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.jio.franklin.ui.bluetooth.BluetoothAccessory
import com.jio.franklin.ui.bluetooth.BluetoothUiState
import com.jio.franklin.ui.components.FranklinButtonGroup
import com.jio.franklin.ui.components.FranklinConnectedButton
import com.jio.franklin.ui.components.FranklinDialogOverlay
import com.jio.franklin.ui.components.FranklinPillButton
import com.jio.franklin.ui.components.FranklinSection
import com.jio.franklin.ui.components.FranklinSettingRow
import com.jio.franklin.ui.components.FranklinStatusPill
import com.jio.franklin.ui.components.FranklinToggleRow
import com.jio.franklin.ui.icons.FranklinIcons
import com.jio.franklin.ui.motion.FranklinMotion
import com.jio.franklin.ui.motion.franklinStaggerEntrance
import com.jio.franklin.ui.theme.FranklinShapes
import com.jio.franklin.ui.theme.FranklinTheme
import kotlinx.coroutines.delay

/** Order follows Google TV setup: remote, welcome/language, network, account, privacy, done. */
enum class SetupStep { RemotePairing, Language, Wifi, GoogleSignIn, Privacy, Ready }

data class SetupWizardUiState(
    val step: SetupStep = SetupStep.RemotePairing,
    val currentLanguage: LanguageChoice? = null,
    val languages: List<LanguageChoice> = emptyList(),
    /** Set while the region list of one language is shown (TvSettings CountryPickerFragment). */
    val regionsFor: LanguageChoice? = null,
    val regions: List<LanguageChoice> = emptyList(),
    val locationEnabled: Boolean = false,
    val autoTimeEnabled: Boolean = true,
    val gappsAvailable: Boolean = false,
    val signedInAccount: String? = null,
    val googleSignInBusy: Boolean = false,
)

@Composable
fun SetupWizardScreen(
    wizardState: SetupWizardUiState,
    wifiState: WifiUiState,
    btState: BluetoothUiState,
    onPairRemote: (BluetoothAccessory) -> Unit,
    onCancelRemotePair: () -> Unit,
    onRescanRemote: () -> Unit,
    onConfirmRemotePair: (Boolean) -> Unit,
    onGoToStep: (SetupStep) -> Unit,
    onWifiVisible: (Boolean) -> Unit,
    onSelectLanguage: (LanguageChoice) -> Unit,
    onCloseRegions: () -> Unit,
    onScanWifi: () -> Unit,
    onConnectWifi: (WifiOption, password: String?) -> Unit,
    onClearWifiFailure: (ssid: String) -> Unit,
    onLaunchGoogleSignIn: () -> Unit,
    onToggleLocation: (Boolean) -> Unit,
    onToggleAutoTime: (Boolean) -> Unit,
    onFinishSetup: () -> Unit,
) {
    // Steps shown with a number; Google sign-in only exists when GMS is installed.
    val flow = listOfNotNull(
        SetupStep.Language,
        SetupStep.Wifi,
        SetupStep.GoogleSignIn.takeIf { wizardState.gappsAvailable },
        SetupStep.Privacy,
        SetupStep.Ready,
    )
    fun next(step: SetupStep) = flow.getOrNull(flow.indexOf(step) + 1) ?: SetupStep.Ready
    fun previous(step: SetupStep) = flow.getOrNull(flow.indexOf(step) - 1) ?: SetupStep.RemotePairing
    val step = wizardState.step
    val stepNumber = flow.indexOf(step) + 1

    // Back goes to the previous step, as in Google TV setup.
    BackHandler(enabled = step != SetupStep.RemotePairing) {
        if (step == SetupStep.Language && wizardState.regionsFor != null) onCloseRegions()
        else onGoToStep(previous(step))
    }

    AnimatedContent(
        targetState = step,
        transitionSpec = {
            FranklinMotion.stepTransition(forward = targetState.ordinal >= initialState.ordinal)
        },
        label = "setupWizardStep",
    ) { current ->
        when (current) {
            SetupStep.RemotePairing -> RemotePairingScreen(
                state = btState,
                isFirstBoot = true,
                onPairDevice = onPairRemote,
                onCancelPairing = onCancelRemotePair,
                onRescan = onRescanRemote,
                onConfirmPairing = onConfirmRemotePair,
                onContinueOrSkip = { onGoToStep(SetupStep.Language) },
            )

            SetupStep.Language -> LanguageStep(
                stepNumber = stepNumber,
                total = flow.size,
                state = wizardState,
                onSelect = onSelectLanguage,
            )

            SetupStep.Wifi -> WifiStep(
                stepNumber = stepNumber,
                total = flow.size,
                wifi = wifiState,
                onVisible = onWifiVisible,
                onScan = onScanWifi,
                onConnect = onConnectWifi,
                onClearFailure = onClearWifiFailure,
                onContinue = { onGoToStep(next(SetupStep.Wifi)) },
            )

            SetupStep.GoogleSignIn -> GoogleStep(
                stepNumber = stepNumber,
                total = flow.size,
                state = wizardState,
                online = wifiState.internetValidated,
                onSignIn = onLaunchGoogleSignIn,
                onContinue = { onGoToStep(next(SetupStep.GoogleSignIn)) },
            )

            SetupStep.Privacy -> PrivacyStep(
                stepNumber = stepNumber,
                total = flow.size,
                state = wizardState,
                onToggleLocation = onToggleLocation,
                onToggleAutoTime = onToggleAutoTime,
                onBack = { onGoToStep(previous(SetupStep.Privacy)) },
                onContinue = { onGoToStep(SetupStep.Ready) },
            )

            SetupStep.Ready -> ReadyStep(
                stepNumber = stepNumber,
                total = flow.size,
                state = wizardState,
                wifi = wifiState,
                remotePaired = btState.activeDeviceName != null || btState.pairedDevices.isNotEmpty(),
                onFinish = onFinishSetup,
            )
        }
    }
}

@Composable
private fun LanguageStep(
    stepNumber: Int,
    total: Int,
    state: SetupWizardUiState,
    onSelect: (LanguageChoice) -> Unit,
) {
    val regionParent = state.regionsFor
    SetupTwoPaneShell(
        step = stepNumber,
        total = total,
        icon = FranklinIcons.Globe,
        title = if (regionParent == null) "Welcome" else regionParent.label,
        description = if (regionParent == null) {
            "Choose your language to start setting up your TV."
        } else {
            "Choose your region."
        },
    ) {
        val current = state.currentLanguage
        val listState = rememberLazyListState()
        val focus = remember { FocusRequester() }

        // Rows: region list, or "Suggested" + "All languages" (Settings / Google TV setup sections).
        val sections: List<Pair<String, List<LanguageChoice>>> = if (regionParent != null) {
            listOf(regionParent.label to state.regions)
        } else {
            val suggested = buildList {
                current?.let { add(it) }
                state.languages.filter { it.suggested && it.tag != current?.tag }.forEach { add(it) }
            }
            listOf(
                "Suggested" to suggested,
                "All languages" to state.languages.filterNot { it.suggested },
            )
        }.filter { it.second.isNotEmpty() }

        fun isCurrent(choice: LanguageChoice): Boolean {
            val c = current?.locale ?: return false
            return if (choice.locale.country.isNotEmpty() || regionParent != null) {
                choice.tag == current.tag
            } else {
                choice.locale.language == c.language && choice.locale.script == c.script
            }
        }

        // Focus the current language (first row of "Suggested", or the current region).
        val focusKey = sections.flatMap { it.second }.firstOrNull { isCurrent(it) }?.tag
            ?: sections.firstOrNull { it.second.isNotEmpty() }?.second?.first()?.tag
        LaunchedEffect(regionParent?.tag, state.languages.size) {
            var index = 0
            run {
                sections.forEach { (_, rows) ->
                    index++ // header
                    rows.forEach { if (it.tag == focusKey) return@run; index++ }
                }
            }
            runCatching { listState.scrollToItem((index - 1).coerceAtLeast(0)) }
            delay(50)
            runCatching { focus.requestFocus() }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f, fill = false)
                .focusRestorer(),
            contentPadding = PaddingValues(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(FranklinShapes.GroupGap),
        ) {
            sections.forEach { (title, rows) ->
                listHeader(title)
                itemsIndexed(rows, key = { _, it -> "$title/${it.tag}" }) { idx, lang ->
                    val selected = isCurrent(lang)
                    FranklinSettingRow(
                        title = lang.label,
                        subtitle = lang.subtitle,
                        position = FranklinShapes.groupPosition(idx, rows.size),
                        showChevron = regionParent == null && lang.locale.country.isEmpty(),
                        onClick = { onSelect(lang) },
                        modifier = if (lang.tag == focusKey) Modifier.focusRequester(focus) else Modifier,
                        trailingContent = if (selected) {
                            { focused ->
                                Icon(
                                    imageVector = FranklinIcons.CheckCircle,
                                    contentDescription = "Current language",
                                    modifier = Modifier.size(17.dp),
                                    tint = if (focused) FranklinTheme.colors.onPrimary else FranklinTheme.colors.primary,
                                )
                            }
                        } else null,
                    )
                }
            }
            if (state.languages.isEmpty() && regionParent == null) {
                item(key = "loading") {
                    FranklinSettingRow(
                        title = current?.label ?: "Loading languages…",
                        position = FranklinShapes.GroupPosition.Single,
                        showChevron = false,
                        onClick = { current?.let(onSelect) },
                    )
                }
            }
        }
    }
}

private fun LazyListScope.listHeader(title: String, trailing: String? = null) {
    item(key = "header/$title") {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 4.dp, end = 4.dp, top = 10.dp, bottom = 3.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = title,
                style = FranklinTheme.typography.sectionTitle,
                color = FranklinTheme.colors.focusSurface,
            )
            if (trailing != null) {
                Text(
                    text = trailing,
                    style = FranklinTheme.typography.monoTag,
                    color = FranklinTheme.colors.onSurfaceMuted,
                )
            }
        }
    }
}

@Composable
private fun WifiStep(
    stepNumber: Int,
    total: Int,
    wifi: WifiUiState,
    onVisible: (Boolean) -> Unit,
    onScan: () -> Unit,
    onConnect: (WifiOption, String?) -> Unit,
    onClearFailure: (String) -> Unit,
    onContinue: () -> Unit,
) {
    val colors = FranklinTheme.colors
    var promptNet by remember { mutableStateOf<WifiOption?>(null) }
    var confirmSkip by remember { mutableStateOf(false) }
    val firstRowFocus = remember { FocusRequester() }
    var initialFocusDone by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onVisible(true)
        onDispose { onVisible(false) }
    }

    // A connection started here that reaches validated internet shows "Connected", then moves on
    // (TvSettings SuccessState / Google TV setup).
    val eventAtEntry = remember { wifi.connectedEvent }
    LaunchedEffect(wifi.connectedEvent) {
        if (wifi.connectedEvent > eventAtEntry) {
            delay(1500)
            onContinue()
        }
    }

    val online = wifi.internetValidated || wifi.ethernetConnected
    val hasRows = wifi.networks.isNotEmpty() || wifi.ethernetConnected
    LaunchedEffect(hasRows) {
        if (hasRows && !initialFocusDone) {
            initialFocusDone = true
            delay(50)
            runCatching { firstRowFocus.requestFocus() }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        SetupTwoPaneShell(
            step = stepNumber,
            total = total,
            icon = FranklinIcons.Wifi,
            title = "Connect to Wi-Fi",
            description = "Connect to the internet to sign in with Google, install apps from Play Store, and stream.",
        ) {
            LazyColumn(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .focusRestorer(),
                contentPadding = PaddingValues(vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(FranklinShapes.GroupGap),
            ) {
                listHeader("Available networks")
                val count = wifi.networks.size + if (wifi.ethernetConnected) 1 else 0
                if (count == 0) {
                    item(key = "searching") {
                        FranklinSettingRow(
                            title = "Searching for networks…",
                            leadingIcon = FranklinIcons.Refresh,
                            position = FranklinShapes.GroupPosition.Single,
                            showChevron = false,
                            onClick = onScan,
                        )
                    }
                }
                if (wifi.ethernetConnected) {
                    item(key = "ethernet") {
                        FranklinSettingRow(
                            title = "Ethernet",
                            subtitle = if (wifi.internetValidated) "Connected" else "Connected, no internet",
                            leadingIcon = FranklinIcons.Ethernet,
                            position = FranklinShapes.groupPosition(0, count),
                            showChevron = false,
                            onClick = onContinue,
                            modifier = Modifier.focusRequester(firstRowFocus),
                            trailingContent = { focused -> StatusIcon(WifiRowStatus.Connected, false, focused) },
                        )
                    }
                }
                val offset = if (wifi.ethernetConnected) 1 else 0
                itemsIndexed(wifi.networks, key = { _, n -> n.ssid }) { idx, net ->
                    FranklinSettingRow(
                        title = net.ssid,
                        subtitle = net.status.label,
                        leadingContent = { focused ->
                            Icon(
                                imageVector = signalIcon(net.signalLevel),
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                                tint = if (focused) colors.onPrimary else colors.onSurfaceVariant,
                            )
                        },
                        value = net.band.ifEmpty { null },
                        valueMonospace = true,
                        position = FranklinShapes.groupPosition(idx + offset, count),
                        showChevron = false,
                        enabled = net.status != WifiRowStatus.Unsupported,
                        modifier = if (idx + offset == 0) Modifier.focusRequester(firstRowFocus) else Modifier,
                        onClick = {
                            when {
                                net.status.isConnected -> onContinue()
                                net.status.isInProgress -> Unit
                                net.savedNetworkId >= 0 && !net.status.isError -> onConnect(net, null)
                                net.needsPassword -> {
                                    onClearFailure(net.ssid)
                                    promptNet = net
                                }
                                else -> onConnect(net, null)
                            }
                        },
                        trailingContent = { focused -> StatusIcon(net.status, net.secured, focused) },
                    )
                }
            }

            FranklinButtonGroup(modifier = Modifier.fillMaxWidth()) {
                FranklinConnectedButton(
                    text = "Rescan",
                    leadingIcon = FranklinIcons.Refresh,
                    position = FranklinShapes.GroupPosition.First,
                    onClick = onScan,
                    modifier = Modifier.weight(0.8f),
                )
                FranklinConnectedButton(
                    text = if (online) "Continue" else "Skip for now",
                    position = FranklinShapes.GroupPosition.Last,
                    onClick = { if (online) onContinue() else confirmSkip = true },
                    modifier = Modifier.weight(1.2f),
                )
            }
        }

        promptNet?.let { net ->
            WifiPasswordDialog(
                net = net,
                onConnect = { password ->
                    promptNet = null
                    onConnect(net, password)
                },
                onCancel = { promptNet = null },
            )
        }

        if (confirmSkip) {
            FranklinDialogOverlay(
                title = "Skip Wi-Fi setup?",
                body = "Without a network connection you can't sign in, download apps, or stream. You can connect later in Settings.",
                primaryLabel = "Skip",
                onPrimary = {
                    confirmSkip = false
                    onContinue()
                },
                secondaryLabel = "Go back",
                onSecondary = { confirmSkip = false },
            )
        }
    }
}

@Composable
private fun StatusIcon(status: WifiRowStatus, secured: Boolean, focused: Boolean) {
    val colors = FranklinTheme.colors
    val (icon, tint) = when {
        status == WifiRowStatus.Connected -> FranklinIcons.CheckCircle to colors.success
        status.isError -> Icons.Rounded.ErrorOutline to colors.error
        secured -> FranklinIcons.Lock to colors.onSurfaceMuted
        else -> return
    }
    Icon(
        imageVector = icon,
        contentDescription = null,
        modifier = Modifier.size(if (icon == FranklinIcons.Lock) 14.dp else 17.dp),
        tint = if (focused) colors.onPrimary else tint,
    )
}

private fun signalIcon(level: Int): ImageVector = when (level) {
    0 -> Icons.Rounded.SignalWifi0Bar
    1 -> Icons.Rounded.NetworkWifi1Bar
    2 -> Icons.Rounded.NetworkWifi2Bar
    3 -> Icons.Rounded.NetworkWifi3Bar
    else -> Icons.Rounded.SignalWifi4Bar
}

@Composable
private fun WifiPasswordDialog(
    net: WifiOption,
    onConnect: (String) -> Unit,
    onCancel: () -> Unit,
) {
    val colors = FranklinTheme.colors
    val passwordState = rememberTextFieldState()
    val passwordFocus = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    var inputFocused by remember { mutableStateOf(false) }
    var showPassword by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(net.ssid) {
        passwordState.setTextAndPlaceCursorAtEnd("")
        runCatching { passwordFocus.requestFocus() }
        keyboardController?.show()
    }

    // WPA/WPA3 keys are 8–63 characters (or 64 hex digits); same check as TvSettings EnterPasswordState.
    fun submit() {
        val pwd = passwordState.text.toString()
        val valid = when (net.security) {
            WifiSecurity.Psk, WifiSecurity.Sae -> pwd.length in 8..64
            else -> pwd.isNotEmpty()
        }
        if (!valid) {
            error = "Password must be at least 8 characters"
            return
        }
        keyboardController?.hide()
        onConnect(pwd)
    }

    FranklinDialogOverlay(
        title = net.ssid,
        body = if (net.status == WifiRowStatus.WrongPassword || net.status == WifiRowStatus.AuthProblem) {
            "Check the password and try again."
        } else {
            "Enter the Wi-Fi password."
        },
        primaryLabel = "Connect",
        onPrimary = ::submit,
        secondaryLabel = "Cancel",
        onSecondary = {
            keyboardController?.hide()
            onCancel()
        },
        extraContent = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .clip(FranklinShapes.Field)
                        .background(colors.surfaceContainerLow)
                        .border(
                            width = 1.dp,
                            color = when {
                                error != null -> colors.error
                                inputFocused -> colors.primary
                                else -> colors.outlineStrong
                            },
                            shape = FranklinShapes.Field,
                        )
                        .padding(horizontal = 14.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (passwordState.text.isEmpty()) {
                        Text(
                            text = "Password",
                            style = FranklinTheme.typography.body,
                            color = colors.onSurfaceMuted,
                        )
                    }
                    BasicSecureTextField(
                        state = passwordState,
                        textObfuscationMode = if (showPassword) TextObfuscationMode.Visible else TextObfuscationMode.RevealLastTyped,
                        textStyle = FranklinTheme.typography.rowTitle.copy(color = colors.onSurface),
                        cursorBrush = SolidColor(colors.primary),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        onKeyboardAction = { submit() },
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(passwordFocus)
                            .onFocusChanged {
                                inputFocused = it.isFocused
                                if (it.isFocused) error = null
                            },
                    )
                }
                error?.let {
                    Text(text = it, style = FranklinTheme.typography.caption, color = colors.error)
                }
                FranklinToggleRow(
                    title = "Show password",
                    leadingIcon = if (showPassword) FranklinIcons.Eye else FranklinIcons.EyeOff,
                    checked = showPassword,
                    position = FranklinShapes.GroupPosition.Single,
                    onToggle = { showPassword = it },
                )
            }
        },
    )
}

@Composable
private fun GoogleStep(
    stepNumber: Int,
    total: Int,
    state: SetupWizardUiState,
    online: Boolean,
    onSignIn: () -> Unit,
    onContinue: () -> Unit,
) {
    val colors = FranklinTheme.colors
    SetupTwoPaneShell(
        step = stepNumber,
        total = total,
        icon = FranklinIcons.Account,
        title = "Sign in with Google",
        description = "Sign in to get apps from Google Play, sync your subscriptions, and get recommendations.",
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(FranklinShapes.CardLarge)
                .background(colors.surfaceContainerLow)
                .border(1.dp, colors.outline, FranklinShapes.CardLarge)
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val account = state.signedInAccount
            if (account != null) {
                FranklinStatusPill(text = "Signed in · $account", dotColor = colors.success, monospace = false)
                Text(
                    text = "Your Google account is ready.",
                    style = FranklinTheme.typography.body,
                    color = colors.onSurfaceVariant,
                )
            } else {
                Text(
                    text = if (online) "Use your Google account" else "You're offline",
                    style = FranklinTheme.typography.rowTitleFocused,
                    color = colors.onSurface,
                )
                Text(
                    text = if (online) {
                        "Google's sign-in opens next. You can also skip and sign in later from Settings."
                    } else {
                        "Go back to connect to a network, or skip and sign in later from Settings."
                    },
                    style = FranklinTheme.typography.body,
                    color = colors.onSurfaceVariant,
                )
            }
        }

        FranklinButtonGroup(modifier = Modifier.fillMaxWidth()) {
            if (state.signedInAccount != null) {
                FranklinConnectedButton(
                    text = "Continue",
                    position = FranklinShapes.GroupPosition.Single,
                    onClick = onContinue,
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                FranklinConnectedButton(
                    text = if (state.googleSignInBusy) "Opening…" else "Sign in",
                    position = FranklinShapes.GroupPosition.First,
                    enabled = online && !state.googleSignInBusy,
                    onClick = onSignIn,
                    modifier = Modifier.weight(1.3f),
                )
                FranklinConnectedButton(
                    text = "Skip",
                    position = FranklinShapes.GroupPosition.Last,
                    onClick = onContinue,
                    modifier = Modifier.weight(0.7f),
                )
            }
        }
    }
}

@Composable
private fun PrivacyStep(
    stepNumber: Int,
    total: Int,
    state: SetupWizardUiState,
    onToggleLocation: (Boolean) -> Unit,
    onToggleAutoTime: (Boolean) -> Unit,
    onBack: () -> Unit,
    onContinue: () -> Unit,
) {
    val context = LocalContext.current
    var zone by remember { mutableStateOf(TimeZones.current()) }
    var pickingZone by remember { mutableStateOf(false) }
    val zoneRow = remember { FocusRequester() }
    if (pickingZone) {
        BackHandler { pickingZone = false }
        TimeZoneStep(
            stepNumber = stepNumber,
            total = total,
            currentId = zone?.id,
            country = state.currentLanguage?.locale?.country.orEmpty(),
            onPick = { id ->
                runCatching { TimeZones.set(context, id) }
                zone = TimeZones.current()
                pickingZone = false
            },
        )
        return
    }
    LaunchedEffect(Unit) { if (zone != null) runCatching { zoneRow.requestFocus() } }
    SetupTwoPaneShell(
        step = stepNumber,
        total = total,
        icon = FranklinIcons.Shield,
        title = "Location & time",
        description = "You can change these anytime in Settings.",
    ) {
        FranklinSection(title = "Preferences") {
            FranklinToggleRow(
                title = "Use location",
                subtitle = "Let apps use Wi-Fi to estimate this TV's location",
                checked = state.locationEnabled,
                position = FranklinShapes.GroupPosition.First,
                onToggle = onToggleLocation,
            )
            FranklinToggleRow(
                title = "Automatic date & time",
                subtitle = "Use network-provided time",
                checked = state.autoTimeEnabled,
                position = FranklinShapes.GroupPosition.Middle,
                onToggle = onToggleAutoTime,
            )
            // No SIM or location time zone provider here: the zone is always chosen, never detected.
            FranklinSettingRow(
                title = "Time zone",
                subtitle = zone?.subtitle,
                value = zone?.title,
                position = FranklinShapes.GroupPosition.Last,
                onClick = { pickingZone = true },
                modifier = Modifier.focusRequester(zoneRow),
            )
        }

        FranklinButtonGroup(modifier = Modifier.fillMaxWidth()) {
            FranklinConnectedButton(
                text = "Back",
                position = FranklinShapes.GroupPosition.First,
                onClick = onBack,
                modifier = Modifier.weight(0.7f),
            )
            FranklinConnectedButton(
                text = "Continue",
                position = FranklinShapes.GroupPosition.Last,
                onClick = onContinue,
                modifier = Modifier.weight(1.3f),
            )
        }
    }
}

/** Time zones, the language's country first ("Suggested"), as in the Language step. */
@Composable
private fun TimeZoneStep(
    stepNumber: Int,
    total: Int,
    currentId: String?,
    country: String,
    onPick: (String) -> Unit,
) {
    SetupTwoPaneShell(
        step = stepNumber,
        total = total,
        icon = FranklinIcons.Globe,
        title = "Time zone",
        description = "Choose where this TV is, so the clock and TV guide show your local time.",
    ) {
        val all by produceState(emptyList<TimeZoneChoice>()) {
            value = withContext(Dispatchers.Default) { TimeZones.all() }
        }
        val suggestedIds = remember(country) { TimeZones.forCountry(country).toSet() }
        val sections = listOf(
            "Suggested" to all.filter { it.id in suggestedIds || it.id == currentId },
            "All time zones" to all,
        ).filter { it.second.isNotEmpty() }
        val listState = rememberLazyListState()
        val focus = remember { FocusRequester() }
        val focusKey = "Suggested/${currentId ?: suggestedIds.firstOrNull()}".takeIf { sections.firstOrNull()?.first == "Suggested" }
            ?: sections.firstOrNull()?.let { (t, rows) -> "$t/${(rows.firstOrNull { it.id == currentId } ?: rows.first()).id}" }
        LaunchedEffect(all.size) {
            if (all.isEmpty()) return@LaunchedEffect
            if (focusKey?.startsWith("All") == true) {
                val idx = all.indexOfFirst { "All time zones/${it.id}" == focusKey }
                runCatching { listState.scrollToItem((idx + 1).coerceAtLeast(0)) }
            }
            delay(50)
            runCatching { focus.requestFocus() }
        }
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f, fill = false)
                .focusRestorer(),
            contentPadding = PaddingValues(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(FranklinShapes.GroupGap),
        ) {
            sections.forEach { (title, rows) ->
                listHeader(title)
                itemsIndexed(rows, key = { _, it -> "$title/${it.id}" }) { idx, tz ->
                    FranklinSettingRow(
                        title = tz.title,
                        subtitle = tz.subtitle,
                        position = FranklinShapes.groupPosition(idx, rows.size),
                        showChevron = false,
                        onClick = { onPick(tz.id) },
                        modifier = if ("$title/${tz.id}" == focusKey) Modifier.focusRequester(focus) else Modifier,
                        trailingContent = if (tz.id == currentId) {
                            { focused ->
                                Icon(
                                    imageVector = FranklinIcons.CheckCircle,
                                    contentDescription = "Current time zone",
                                    modifier = Modifier.size(17.dp),
                                    tint = if (focused) FranklinTheme.colors.onPrimary else FranklinTheme.colors.primary,
                                )
                            }
                        } else null,
                    )
                }
            }
        }
    }
}

@Composable
private fun ReadyStep(
    stepNumber: Int,
    total: Int,
    state: SetupWizardUiState,
    wifi: WifiUiState,
    remotePaired: Boolean,
    onFinish: () -> Unit,
) {
    val startFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(50)
        runCatching { startFocus.requestFocus() }
    }
    SetupTwoPaneShell(
        step = stepNumber,
        total = total,
        icon = FranklinIcons.CheckCircle,
        title = "You're all set",
        description = "Your TV is ready to use.",
    ) {
        val rows = listOfNotNull(
            "Language" to (state.currentLanguage?.label ?: "—"),
            "Remote" to if (remotePaired) "Paired" else "Not paired",
            "Network" to (wifi.connectedSsid ?: if (wifi.ethernetConnected) "Ethernet" else "Not connected"),
            "Time zone" to (TimeZones.current()?.let { "${it.title} (${TimeZones.gmtOffset(it.offsetMs)})" } ?: "—"),
            ("Google account" to (state.signedInAccount ?: "Not signed in")).takeIf { state.gappsAvailable },
        )
        FranklinSection(title = "Summary") {
            rows.forEachIndexed { idx, (title, value) ->
                FranklinSettingRow(
                    title = title,
                    position = FranklinShapes.groupPosition(idx, rows.size),
                    onClick = {},
                    value = value,
                    showChevron = false,
                )
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        FranklinPillButton(
            text = "Start",
            trailingIcon = FranklinIcons.ArrowRight,
            emphasized = true,
            onClick = onFinish,
            modifier = Modifier.focusRequester(startFocus),
        )
    }
}

@Composable
private fun SetupTwoPaneShell(
    step: Int,
    total: Int,
    icon: ImageVector,
    title: String,
    description: String,
    rightContent: @Composable ColumnScope.() -> Unit,
) {
    val colors = FranklinTheme.colors
    Row(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.surface)
            .padding(horizontal = 58.dp, vertical = 48.dp),
        horizontalArrangement = Arrangement.spacedBy(56.dp),
    ) {
        Column(
            modifier = Modifier
                .width(344.dp)
                .fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(28.dp),
        ) {
            Column(
                modifier = Modifier
                    .width(156.dp)
                    .franklinStaggerEntrance(index = 0, key = step),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "STEP $step OF $total",
                    style = FranklinTheme.typography.monoTag,
                    color = colors.onSurfaceMuted,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    for (i in 1..total) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(4.dp)
                                .clip(CircleShape)
                                .background(if (i <= step) colors.primary else colors.surfaceContainerHigh),
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .franklinStaggerEntrance(index = 1, key = step)
                        .clip(RoundedCornerShape(16.dp))
                        .background(colors.surfaceContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        modifier = Modifier.size(22.dp),
                        tint = colors.onSurface,
                    )
                }
                Column(
                    modifier = Modifier.franklinStaggerEntrance(index = 2, key = step),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = title,
                        style = FranklinTheme.typography.displayTitle,
                        color = colors.onSurface,
                    )
                    Text(
                        text = description,
                        style = FranklinTheme.typography.body,
                        color = colors.onSurfaceVariant,
                    )
                }
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .franklinStaggerEntrance(index = 2, key = step),
            verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically),
            content = rightContent,
        )
    }
}

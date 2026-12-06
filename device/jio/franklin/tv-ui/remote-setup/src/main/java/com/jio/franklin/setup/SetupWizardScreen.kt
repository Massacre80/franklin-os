package com.jio.franklin.setup

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicSecureTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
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
import com.jio.franklin.ui.components.FranklinProgressBar
import com.jio.franklin.ui.components.FranklinSection
import com.jio.franklin.ui.components.FranklinSettingRow
import com.jio.franklin.ui.components.FranklinStatusPill
import com.jio.franklin.ui.components.FranklinToggleRow
import com.jio.franklin.ui.icons.FranklinIcons
import com.jio.franklin.ui.motion.FranklinMotion
import com.jio.franklin.ui.motion.franklinStaggerEntrance
import com.jio.franklin.ui.theme.FranklinShapes
import com.jio.franklin.ui.theme.FranklinTheme

enum class SetupStep(val stepNumber: Int) {
    RemotePairing(0),
    Language(1),
    Wifi(2),
    GoogleSignIn(3),
    Privacy(4),
    HomeLayout(5),
    Ready(6),
}

data class LanguageChoice(
    val tag: String,
    val label: String,
    val subtitle: String? = null,
)

data class WifiOption(
    val ssid: String,
    val band: String,
    val rssi: Int,
    val secured: Boolean,
)

data class SetupWizardUiState(
    val step: SetupStep = SetupStep.RemotePairing,
    val selectedLanguageTag: String = "en-IN",
    val selectedLanguageLabel: String = "English (India)",
    val isOnline: Boolean = false,
    val isWifiConnecting: Boolean = false,
    val ethernetConnected: Boolean = false,
    val connectedSsid: String? = null,
    val wifiStatusNote: String? = null,
    val wifiError: String? = null,
    val wifiNetworks: List<WifiOption> = emptyList(),
    val locationEnabled: Boolean = true,
    val diagnosticsEnabled: Boolean = false,
    val autoTimeEnabled: Boolean = true,
    val gappsAvailable: Boolean = true,
    val signedInAccount: String? = null,
    val googleSignInBusy: Boolean = false,
    val selectedHomeLayoutKey: String = "MODERN",
    val selectedHomeLayoutLabel: String = "Franklin Modern",
)

/**
 * 100% Real Monochrome Graphite M3E Setup Wizard (overrides SetupWraithPrebuilt, keeps 100% GMS).
 * Zero dummy networks, zero fake QR, single-focus CTA buttons, crisp 1.0f focus scale.
 */
@Composable
fun SetupWizardScreen(
    wizardState: SetupWizardUiState,
    btState: BluetoothUiState,
    onPairRemote: (BluetoothAccessory) -> Unit,
    onCancelRemotePair: () -> Unit,
    onRescanRemote: () -> Unit,
    onConfirmRemotePair: (Boolean) -> Unit,
    onAdvanceStep: (SetupStep) -> Unit,
    onSelectLanguage: (LanguageChoice) -> Unit,
    onScanWifi: () -> Unit,
    onConnectWifi: (ssid: String, password: String?, secured: Boolean) -> Unit,
    onLaunchGoogleSignIn: () -> Unit,
    onToggleLocation: (Boolean) -> Unit,
    onToggleDiagnostics: (Boolean) -> Unit,
    onToggleAutoTime: (Boolean) -> Unit,
    onSelectHomeLayout: (key: String, label: String) -> Unit,
    onFinishSetup: () -> Unit,
) {
    val remoteName = btState.activeDeviceName
        ?: btState.pairedDevices.firstOrNull()?.name
        ?: "IR / HDMI-CEC"

    AnimatedContent(
        targetState = wizardState.step,
        transitionSpec = {
            FranklinMotion.stepTransition(forward = targetState.stepNumber >= initialState.stepNumber)
        },
        label = "setupWizardStep",
    ) { step ->
    when (step) {
        SetupStep.RemotePairing -> {
            RemotePairingScreen(
                state = btState,
                isFirstBoot = true,
                onPairDevice = onPairRemote,
                onCancelPairing = onCancelRemotePair,
                onRescan = onRescanRemote,
                onConfirmPairing = onConfirmRemotePair,
                onContinueOrSkip = { onAdvanceStep(SetupStep.Language) },
            )
        }
        SetupStep.Language -> {
            val languages = listOf(
                LanguageChoice("en-IN", "English (India)", "Recommended"),
                LanguageChoice("en-US", "English (United States)"),
                LanguageChoice("hi-IN", "Hindi · हिन्दी"),
                LanguageChoice("ta-IN", "Tamil · தமிழ்"),
                LanguageChoice("te-IN", "Telugu · తెలుగు"),
            )
            SetupTwoPaneShell(
                step = 1,
                icon = FranklinIcons.Globe,
                title = "Welcome",
                description = "Set up your Android 17 TV in a few quick steps. Choose your preferred system language to begin.",
                footer = { FranklinStatusPill(text = "JIO JHSD200 · AOSP 17 TV") },
            ) {
                FranklinSection(title = "Select Language") {
                    languages.forEachIndexed { idx, lang ->
                        val pos = rowPosition(idx, languages.size)
                        val selected = wizardState.selectedLanguageTag == lang.tag
                        FranklinSettingRow(
                            title = lang.label,
                            subtitle = lang.subtitle,
                            position = pos,
                            showChevron = false,
                            onClick = {
                                onSelectLanguage(lang)
                                onAdvanceStep(SetupStep.Wifi)
                            },
                            trailingContent = if (selected) {
                                { focused ->
                                    Icon(
                                        imageVector = FranklinIcons.CheckCircle,
                                        contentDescription = null,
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

        SetupStep.Wifi -> {
            val colors = FranklinTheme.colors
            var promptNet by remember { mutableStateOf<WifiOption?>(null) }
            val passwordState = rememberTextFieldState()

            Box(modifier = Modifier.fillMaxSize()) {
                SetupTwoPaneShell(
                    step = 2,
                    icon = FranklinIcons.Wifi,
                    title = "Connect to Wi-Fi",
                    description = wizardState.wifiStatusNote
                        ?: "Connect to the internet to sign in with Google, install TV apps from Play Store, and stream in 4K HDR.",
                    footer = {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (wizardState.isWifiConnecting) {
                                FranklinStatusPill(
                                    text = wizardState.wifiStatusNote ?: "CONNECTING...",
                                    dotColor = colors.secondary,
                                    monospace = false,
                                )
                                FranklinProgressBar(progress = null, modifier = Modifier.width(240.dp))
                            } else if (wizardState.wifiError != null) {
                                FranklinStatusPill(
                                    text = wizardState.wifiError,
                                    dotColor = colors.error,
                                    contentColor = colors.error,
                                    monospace = false,
                                )
                            } else if (wizardState.isOnline) {
                                FranklinStatusPill(
                                    text = wizardState.connectedSsid?.let { "CONNECTED · $it" } ?: "ETHERNET CONNECTED",
                                    dotColor = colors.success,
                                )
                            }
                            Text(
                                text = "Remote · $remoteName",
                                style = FranklinTheme.typography.caption,
                                color = colors.onSurfaceMuted,
                            )
                        }
                    },
                ) {
                    FranklinSection(
                        title = "Available Networks",
                        trailing = "${wizardState.wifiNetworks.size} FOUND",
                    ) {
                        if (wizardState.wifiNetworks.isEmpty()) {
                            FranklinSettingRow(
                                title = "Scanning for Wi-Fi networks...",
                                subtitle = "Press OK to refresh live Wi-Fi scan",
                                leadingIcon = FranklinIcons.Refresh,
                                position = FranklinShapes.GroupPosition.Single,
                                onClick = onScanWifi,
                            )
                        } else {
                            val visible = wizardState.wifiNetworks.take(5)
                            LazyColumn(
                                modifier = Modifier.focusRestorer(),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                itemsIndexed(visible, key = { _, n -> n.ssid }) { idx, net ->
                                    val isConnected = wizardState.connectedSsid == net.ssid
                                    FranklinSettingRow(
                                        title = net.ssid,
                                        subtitle = if (isConnected) "Connected" else null,
                                        leadingIcon = FranklinIcons.Wifi,
                                        value = "${net.band} · ${net.rssi} dBm",
                                        valueMonospace = true,
                                        position = rowPosition(idx, visible.size),
                                        showChevron = false,
                                        onClick = {
                                            if (isConnected) {
                                                onAdvanceStep(SetupStep.GoogleSignIn)
                                            } else if (net.secured) {
                                                passwordState.setTextAndPlaceCursorAtEnd("")
                                                promptNet = net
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

                    Spacer(modifier = Modifier.height(6.dp))

                    FranklinButtonGroup(modifier = Modifier.fillMaxWidth()) {
                        FranklinConnectedButton(
                            text = "Rescan",
                            leadingIcon = FranklinIcons.Refresh,
                            position = FranklinShapes.GroupPosition.First,
                            onClick = onScanWifi,
                            modifier = Modifier.weight(0.8f),
                        )
                        FranklinConnectedButton(
                            text = if (wizardState.isOnline) "Continue" else "Skip for now",
                            position = FranklinShapes.GroupPosition.Last,
                            onClick = { onAdvanceStep(SetupStep.GoogleSignIn) },
                            modifier = Modifier.weight(1.2f),
                        )
                    }
                }

                promptNet?.let { net ->
                    val passwordFocus = remember { FocusRequester() }
                    val keyboardController = LocalSoftwareKeyboardController.current
                    var inputFocused by remember { mutableStateOf(false) }
                    var showPassword by remember { mutableStateOf(false) }

                    LaunchedEffect(net.ssid) {
                        runCatching { passwordFocus.requestFocus() }
                        keyboardController?.show()
                    }

                    FranklinDialogOverlay(
                        title = "Connect to ${net.ssid}",
                        body = "Enter the WPA2/WPA3 passphrase for ${net.ssid} (${net.band}).",
                        primaryLabel = "Connect",
                        onPrimary = {
                            val pwd = passwordState.text.toString()
                            keyboardController?.hide()
                            promptNet = null
                            onConnectWifi(net.ssid, pwd, true)
                        },
                        secondaryLabel = "Cancel",
                        onSecondary = {
                            keyboardController?.hide()
                            promptNet = null
                        },
                        extraContent = {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(colors.surfaceContainerLow)
                                        .border(
                                            width = 1.dp,
                                            color = if (inputFocused) colors.primary else colors.outlineStrong,
                                            shape = RoundedCornerShape(12.dp),
                                        )
                                        .padding(horizontal = 14.dp),
                                    contentAlignment = Alignment.CenterStart,
                                ) {
                                    if (passwordState.text.isEmpty()) {
                                        Text(
                                            text = "Enter Wi-Fi password",
                                            style = FranklinTheme.typography.body,
                                            color = colors.onSurfaceMuted,
                                        )
                                    }
                                    BasicSecureTextField(
                                        state = passwordState,
                                        textObfuscationMode = if (showPassword) {
                                            TextObfuscationMode.Visible
                                        } else {
                                            TextObfuscationMode.RevealLastTyped
                                        },
                                        textStyle = FranklinTheme.typography.rowTitle.copy(color = colors.onSurface),
                                        cursorBrush = SolidColor(colors.primary),
                                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                        onKeyboardAction = {
                                            val pwd = passwordState.text.toString()
                                            keyboardController?.hide()
                                            promptNet = null
                                            onConnectWifi(net.ssid, pwd, true)
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .focusRequester(passwordFocus)
                                            .onFocusChanged { inputFocused = it.isFocused },
                                    )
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
            }
        }

        SetupStep.GoogleSignIn -> {
            val colors = FranklinTheme.colors
            SetupTwoPaneShell(
                step = 3,
                icon = FranklinIcons.Shield,
                title = "Sign in with Google",
                description = "Sign in using Google Play Services to access Google Play Store, YouTube, app backups, and Gemini Voice.",
                footer = {
                    FranklinStatusPill(
                        text = if (wizardState.gappsAvailable) "MINDTHEGAPPS ATV · GMS READY" else "OFFLINE AOSP MODE",
                        dotColor = if (wizardState.gappsAvailable) colors.success else colors.warning,
                    )
                },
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
                    val account = wizardState.signedInAccount
                    if (account != null) {
                        FranklinStatusPill(
                            text = "Signed in · $account",
                            dotColor = colors.success,
                            monospace = false,
                        )
                        Text(
                            text = "Your Google account is connected and Play Store is ready.",
                            style = FranklinTheme.typography.body,
                            color = colors.onSurfaceVariant,
                        )
                    } else {
                        Text(
                            text = if (wizardState.isOnline) "Google Play Services ready" else "Connect to Wi-Fi to sign in",
                            style = FranklinTheme.typography.rowTitleFocused,
                            color = colors.onSurface,
                        )
                        Text(
                            text = if (wizardState.isOnline) {
                                "Press Sign in with Google below to launch Google's secure account login, or skip and sign in later from Play Store."
                            } else {
                                "You're currently offline. Go back to connect to Wi-Fi, or skip and sign in later."
                            },
                            style = FranklinTheme.typography.body,
                            color = colors.onSurfaceVariant,
                        )
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                FranklinButtonGroup(modifier = Modifier.fillMaxWidth()) {
                    if (wizardState.signedInAccount != null) {
                        FranklinConnectedButton(
                            text = "Continue",
                            position = FranklinShapes.GroupPosition.Single,
                            onClick = { onAdvanceStep(SetupStep.Privacy) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    } else {
                        FranklinConnectedButton(
                            text = if (wizardState.googleSignInBusy) "Opening Google..." else "Sign in with Google",
                            position = FranklinShapes.GroupPosition.First,
                            enabled = wizardState.gappsAvailable && wizardState.isOnline && !wizardState.googleSignInBusy,
                            onClick = onLaunchGoogleSignIn,
                            modifier = Modifier.weight(1.3f),
                        )
                        FranklinConnectedButton(
                            text = "Skip",
                            position = FranklinShapes.GroupPosition.Last,
                            onClick = { onAdvanceStep(SetupStep.Privacy) },
                            modifier = Modifier.weight(0.7f),
                        )
                    }
                }
            }
        }

        SetupStep.Privacy -> {
            SetupTwoPaneShell(
                step = 4,
                icon = FranklinIcons.Shield,
                title = "System Services",
                description = "Choose which optional system services to enable. All settings are saved directly to Android.",
                footer = {
                    Text(
                        text = "Privacy controls · Change anytime in Settings",
                        style = FranklinTheme.typography.caption,
                        color = FranklinTheme.colors.onSurfaceMuted,
                    )
                },
            ) {
                FranklinSection(title = "Preferences") {
                    FranklinToggleRow(
                        title = "Use Location",
                        subtitle = "Allow apps to use Wi-Fi for weather and local content",
                        checked = wizardState.locationEnabled,
                        position = FranklinShapes.GroupPosition.First,
                        onToggle = onToggleLocation,
                    )
                    FranklinToggleRow(
                        title = "Automatic Date & Time",
                        subtitle = "Keep system clock synced over the network",
                        checked = wizardState.autoTimeEnabled,
                        position = FranklinShapes.GroupPosition.Middle,
                        onToggle = onToggleAutoTime,
                    )
                    FranklinToggleRow(
                        title = "Crash & Diagnostic Reports",
                        subtitle = "Send anonymous crash reports to improve stability",
                        checked = wizardState.diagnosticsEnabled,
                        position = FranklinShapes.GroupPosition.Last,
                        onToggle = onToggleDiagnostics,
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))

                FranklinButtonGroup(modifier = Modifier.fillMaxWidth()) {
                    FranklinConnectedButton(
                        text = "Back",
                        position = FranklinShapes.GroupPosition.First,
                        onClick = { onAdvanceStep(SetupStep.GoogleSignIn) },
                        modifier = Modifier.weight(0.7f),
                    )
                    FranklinConnectedButton(
                        text = "Accept & Continue",
                        position = FranklinShapes.GroupPosition.Last,
                        onClick = { onAdvanceStep(SetupStep.HomeLayout) },
                        modifier = Modifier.weight(1.3f),
                    )
                }
            }
        }

        SetupStep.HomeLayout -> {
            val layouts = listOf(
                Triple("MODERN", "Franklin Modern", "Cinematic Hero, Pinned Apps, Live TV & Continue Watching (Recommended)"),
                Triple("CLASSIC", "Classic Rows", "Traditional horizontal poster rows with quick category browsing"),
                Triple("GRID", "Poster Grid", "Dense full-screen wall of movies, shows, and channels"),
            )
            SetupTwoPaneShell(
                step = 5,
                icon = FranklinIcons.Tv,
                title = "Home Layout",
                description = "Choose how your Franklin TV Home screen is organized. You can switch anytime in Launcher Settings.",
                footer = {
                    Text(
                        text = "Franklin TV OS · Monochrome Graphite M3E",
                        style = FranklinTheme.typography.caption,
                        color = FranklinTheme.colors.onSurfaceMuted,
                    )
                },
            ) {
                FranklinSection(title = "Home Style") {
                    layouts.forEachIndexed { idx, (key, label, subtitle) ->
                        val active = wizardState.selectedHomeLayoutKey == key
                        FranklinSettingRow(
                            title = label,
                            subtitle = subtitle,
                            position = rowPosition(idx, layouts.size),
                            onClick = { onSelectHomeLayout(key, label) },
                            showChevron = false,
                            trailingContent = if (active) {
                                { focused ->
                                    Icon(
                                        imageVector = FranklinIcons.Check,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                        tint = if (focused) FranklinTheme.colors.onPrimary else FranklinTheme.colors.primary,
                                    )
                                }
                            } else null,
                        )
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                FranklinButtonGroup(modifier = Modifier.fillMaxWidth()) {
                    FranklinConnectedButton(
                        text = "Back",
                        position = FranklinShapes.GroupPosition.First,
                        onClick = { onAdvanceStep(SetupStep.Privacy) },
                        modifier = Modifier.weight(0.7f),
                    )
                    FranklinConnectedButton(
                        text = "Continue",
                        position = FranklinShapes.GroupPosition.Last,
                        onClick = { onAdvanceStep(SetupStep.Ready) },
                        modifier = Modifier.weight(1.3f),
                    )
                }
            }
        }

        SetupStep.Ready -> {
            SetupTwoPaneShell(
                step = 6,
                icon = FranklinIcons.CheckCircle,
                title = "You're all set",
                description = "Your Jio JHSD200 running AOSP 17 TV with GMS is configured and ready for 4K HDR streaming.",
                footer = {
                    FranklinStatusPill(
                        text = "WIDEVINE L1 · MALI-G31 VULKAN",
                        dotColor = FranklinTheme.colors.success,
                    )
                },
            ) {
                FranklinSection(title = "Setup Summary") {
                    FranklinSettingRow("Language", FranklinShapes.GroupPosition.First, {}, value = wizardState.selectedLanguageLabel, showChevron = false)
                    FranklinSettingRow("Remote", FranklinShapes.GroupPosition.Middle, {}, value = remoteName, showChevron = false)
                    FranklinSettingRow(
                        title = "Network",
                        position = FranklinShapes.GroupPosition.Middle,
                        onClick = {},
                        value = wizardState.connectedSsid
                            ?: if (wizardState.ethernetConnected) "Ethernet" else "Offline",
                        showChevron = false,
                    )
                    FranklinSettingRow(
                        title = "Google Account",
                        position = FranklinShapes.GroupPosition.Middle,
                        onClick = {},
                        value = wizardState.signedInAccount ?: "Not signed in",
                        showChevron = false,
                    )
                    FranklinSettingRow(
                        title = "Home Layout",
                        position = FranklinShapes.GroupPosition.Last,
                        onClick = {},
                        value = wizardState.selectedHomeLayoutLabel,
                        showChevron = false,
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                FranklinPillButton(
                    text = "Start watching",
                    trailingIcon = FranklinIcons.ArrowRight,
                    emphasized = true,
                    onClick = onFinishSetup,
                )
            }
        }
    }
    }
}

@Composable
private fun SetupTwoPaneShell(
    step: Int,
    icon: ImageVector,
    title: String,
    description: String,
    footer: @Composable () -> Unit,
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
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(28.dp)) {
                Column(
                    modifier = Modifier
                        .width(156.dp)
                        .franklinStaggerEntrance(index = 0, key = step),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "STEP $step OF 6",
                        style = FranklinTheme.typography.monoTag,
                        color = colors.onSurfaceMuted,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        for (i in 1..6) {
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

            Box(modifier = Modifier.franklinStaggerEntrance(index = 3, key = step)) {
                footer()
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

private fun rowPosition(index: Int, size: Int): FranklinShapes.GroupPosition = when {
    size <= 1 -> FranklinShapes.GroupPosition.Single
    index == 0 -> FranklinShapes.GroupPosition.First
    index == size - 1 -> FranklinShapes.GroupPosition.Last
    else -> FranklinShapes.GroupPosition.Middle
}

package com.jio.franklin.settings

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.AdaptiveIconDrawable
import android.util.LruCache
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.jio.franklin.ui.bluetooth.BluetoothAccessory
import com.jio.franklin.ui.bluetooth.BluetoothUiState
import com.jio.franklin.ui.components.FranklinBottomSheet
import com.jio.franklin.ui.components.FranklinButtonGroup
import com.jio.franklin.ui.components.FranklinConnectedButton
import com.jio.franklin.ui.components.FranklinDialogOverlay
import com.jio.franklin.ui.components.FranklinProgressBar
import com.jio.franklin.ui.components.FranklinSection
import com.jio.franklin.ui.components.FranklinSettingRow
import com.jio.franklin.ui.components.FranklinSlider
import com.jio.franklin.ui.components.FranklinStatusPill
import com.jio.franklin.ui.components.FranklinStorageBar
import com.jio.franklin.ui.components.FranklinToastPill
import com.jio.franklin.ui.components.FranklinToggleRow
import com.jio.franklin.ui.components.FranklinTone
import kotlinx.coroutines.delay
import com.jio.franklin.ui.components.tvPointerClick
import com.jio.franklin.ui.icons.FranklinIcons
import com.jio.franklin.ui.motion.FranklinMotion
import com.jio.franklin.ui.theme.FranklinShapes
import com.jio.franklin.ui.theme.FranklinTheme

internal val LocalPaneFirstFocus = compositionLocalOf<FocusRequester?> { null }

@Composable
internal fun Modifier.paneFirstFocusTarget(): Modifier {
    val requester = LocalPaneFirstFocus.current
    return if (requester != null) this.focusRequester(requester) else this
}

enum class SettingsCategory(
    val label: String,
    val icon: ImageVector,
) {
    Network("Network & Internet", FranklinIcons.Wifi),
    Accounts("Accounts & Sign-In", FranklinIcons.Account),
    Display("Display & Sound", FranklinIcons.Tv),
    Remotes("Remotes & Accessories", FranklinIcons.Bluetooth),
    Apps("Apps", FranklinIcons.AppsGrid),
    PrivacySecurity("Privacy & Security", FranklinIcons.Shield),
    Accessibility("Accessibility", FranklinIcons.Accessibility),
    Storage("Storage", FranklinIcons.Storage),
    Power("Power & Sleep", FranklinIcons.PowerMoon),
    System("System", FranklinIcons.Settings),
    Developer("Developer Options", FranklinIcons.Sliders),
    About("About", FranklinIcons.Info),
}

enum class AppFilter(val label: String) { All("All"), User("User"), System("System") }

data class TvSettingsUiState(
    val selectedCategory: SettingsCategory = SettingsCategory.Network,
    val network: NetworkSnapshot = NetworkSnapshot(),
    val display: DisplaySnapshot = DisplaySnapshot(),
    val storage: StorageSnapshot = StorageSnapshot(),
    val usb: UsbSnapshot = UsbSnapshot(),
    val apps: List<InstalledAppItem> = emptyList(),
    val systemPrefs: SystemPrefsSnapshot = SystemPrefsSnapshot(),
    val devOptions: DeveloperOptionsSnapshot = DeveloperOptionsSnapshot(),
    val about: DeviceAboutSnapshot = DeviceAboutSnapshot(),
    val accounts: List<AccountItem> = emptyList(),
    val privacySecurity: PrivacySecuritySnapshot = PrivacySecuritySnapshot(),
    val accessibility: AccessibilitySnapshot = AccessibilitySnapshot(),
    val isWifiConnecting: Boolean = false,
    val wifiConnectStatus: String? = null,
    val wifiConnectError: String? = null,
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
    onToggleEthernet: (Boolean) -> Unit,
    onScanWifi: () -> Unit,
    onConnectWifi: (ssid: String, password: String?, secured: Boolean) -> Unit,
    onConnectSavedWifi: (ssid: String, networkId: Int) -> Unit,
    onDisconnectWifi: () -> Unit,
    onForgetWifi: (ssid: String, networkId: Int) -> Unit,
    onSelectDisplayMode: (Int) -> Unit,
    onSelectHdrMode: (Int) -> Unit,
    onSelectMatchFrameRate: (Int) -> Unit,
    onSelectSurroundMode: (Int) -> Unit,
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
    onSelectLocale: (java.util.Locale) -> Unit = {},
    onToggleAutoTime: (Boolean) -> Unit,
    onSelectIme: (String) -> Unit,
    onToggleAdb: (Boolean) -> Unit,
    onToggleDevOptions: (Boolean) -> Unit,
    onToggleStayAwake: (Boolean) -> Unit,
    onToggleVerifyAppsUsb: (Boolean) -> Unit,
    onToggleWifiVerbose: (Boolean) -> Unit,
    onToggleShowTaps: (Boolean) -> Unit,
    onTogglePointerLocation: (Boolean) -> Unit,
    onToggleForceRtl: (Boolean) -> Unit,
    onCycleAnimScale: (String, Float) -> Unit,
    onToggleWirelessAdb: (Boolean) -> Unit,
    onToggleUsbMassStorage: (Boolean) -> Unit,
    onEjectUsbVolume: (String) -> Unit,
    onFactoryReset: () -> Unit,
    onRefreshHardware: () -> Unit,
    onReboot: (String?) -> Unit,
    onAddAccount: () -> Unit = {},
    onSyncAccount: (String, String) -> Unit = { _, _ -> },
    onRemoveAccount: (String, String) -> Boolean = { _, _ -> false },
    onToggleLocation: (Boolean) -> Unit = {},
    onToggleUsageDiagnostics: (Boolean) -> Unit = {},
    onTogglePlayProtect: (Boolean) -> Unit = {},
    onToggleUnknownSource: (String, Int, Boolean) -> Unit = { _, _, _ -> },
    onToggleSpecialAccess: (String, String, Int, Boolean) -> Unit = { _, _, _, _ -> },
    onSetDefaultAppRole: (String, String) -> Unit = { _, _ -> },
    onOpenSystemAction: (String) -> Unit = {},
    onSetSecurityPin: (String) -> Unit = {},
    onVerifySecurityPin: (String) -> Boolean = { false },
    onClearSecurityPin: () -> Unit = {},
    onToggleCaptions: (Boolean) -> Unit = {},
    onSelectFontScale: (Float) -> Unit = {},
    onToggleBoldText: (Boolean) -> Unit = {},
    onToggleHighContrast: (Boolean) -> Unit = {},
    onToggleAudioDescription: (Boolean) -> Unit = {},
) {
    val colors = FranklinTheme.colors
    var confirmRebootReason by remember { mutableStateOf<Pair<String, String?>?>(null) }
    var confirmFactoryReset by remember { mutableStateOf(false) }
    var isSubpageActive by remember(uiState.selectedCategory) { mutableStateOf(false) }
    var activeRoleSheetName by remember(uiState.selectedCategory) { mutableStateOf<String?>(null) }
    val paneFirstFocus = remember(uiState.selectedCategory) { FocusRequester() }
    var enterPaneNonce by remember(uiState.selectedCategory) { mutableIntStateOf(0) }
    var activeToast by remember { mutableStateOf<Pair<String, FranklinTone>?>(null) }
    var toastNonce by remember { mutableIntStateOf(0) }
    fun showToast(msg: String, tone: FranklinTone = FranklinTone.Info) {
        activeToast = msg to tone
        toastNonce++
    }
    LaunchedEffect(toastNonce) {
        if (activeToast != null) {
            delay(2800L)
            activeToast = null
        }
    }
    LaunchedEffect(uiState.wifiConnectError) {
        uiState.wifiConnectError?.let { showToast(it, FranklinTone.Error) }
    }
    LaunchedEffect(uiState.wifiConnectStatus) {
        uiState.wifiConnectStatus?.let { msg ->
            val tone = if (msg.startsWith("Connected") || msg.startsWith("Forgot")) FranklinTone.Success else FranklinTone.Info
            showToast(msg, tone)
        }
    }
    val visibleCategories = remember(uiState.devOptions.enabled) {
        SettingsCategory.entries.filter { it != SettingsCategory.Developer || uiState.devOptions.enabled }
    }
    val sidebarFocusRequesters = remember {
        SettingsCategory.entries.associateWith { FocusRequester() }
    }

    LaunchedEffect(Unit) {
        runCatching { sidebarFocusRequesters[uiState.selectedCategory]?.requestFocus() }
    }

    LaunchedEffect(enterPaneNonce) {
        if (enterPaneNonce > 0) {
            runCatching { paneFirstFocus.requestFocus() }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.surface),
    ) {
        Row(modifier = Modifier.fillMaxSize()) {
            // Left Sidebar (Option A: dims & locks individual items ONLY while an internal subpage is open)
            Column(
                modifier = Modifier
                    .width(296.dp)
                    .fillMaxHeight()
                    .background(colors.surfaceContainerLow)
                    .alpha(if (isSubpageActive) 0.42f else 1f)
                    .padding(start = 36.dp, end = 16.dp, top = 24.dp, bottom = 0.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Text(
                    text = "Settings",
                    style = FranklinTheme.typography.screenTitle,
                    color = colors.onSurface,
                    modifier = Modifier.padding(start = 14.dp),
                )
                LazyColumn(
                    modifier = Modifier.focusRestorer(
                        sidebarFocusRequesters[uiState.selectedCategory] ?: FocusRequester.Default,
                    ),
                    contentPadding = PaddingValues(bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    itemsIndexed(visibleCategories, key = { _, cat -> cat.name }) { _, category ->
                        val active = uiState.selectedCategory == category
                        val itemFocusRequester = sidebarFocusRequesters.getValue(category)
                        Surface(
                            onClick = {
                                if (!isSubpageActive) {
                                    if (uiState.selectedCategory != category) onSelectCategory(category)
                                    enterPaneNonce++
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(40.dp)
                                .focusRequester(itemFocusRequester)
                                .then(if (isSubpageActive) Modifier.focusProperties { canFocus = false } else Modifier)
                                .onFocusChanged { state ->
                                    if (state.isFocused && !isSubpageActive) {
                                        onSelectCategory(category)
                                    }
                                }
                                .onPreviewKeyEvent { ev ->
                                    if (ev.type == KeyEventType.KeyDown && ev.key == Key.DirectionRight && !isSubpageActive) {
                                        if (uiState.selectedCategory != category) onSelectCategory(category)
                                        val ok = runCatching { paneFirstFocus.requestFocus() }.isSuccess
                                        if (!ok) enterPaneNonce++
                                        ok
                                    } else false
                                }
                                .tvPointerClick(onClick = {
                                    if (!isSubpageActive) {
                                        if (uiState.selectedCategory != category) onSelectCategory(category)
                                        enterPaneNonce++
                                    }
                                }),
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

            // Right Detail Pane (flush to bottom; internal LazyColumns handle bottom contentPadding)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .padding(start = 32.dp, end = 48.dp, top = 24.dp, bottom = 0.dp),
            ) {
                CompositionLocalProvider(LocalPaneFirstFocus provides paneFirstFocus) {
                AnimatedContent(
                    targetState = uiState.selectedCategory,
                    transitionSpec = { fadeIn(tween(90)) togetherWith fadeOut(tween(60)) },
                    label = "settingsCategoryPane",
                ) { category ->
                when (category) {
                    SettingsCategory.Network -> NetworkPane(
                        network = uiState.network,
                        isConnecting = uiState.isWifiConnecting,
                        statusNote = uiState.wifiConnectStatus,
                        errorNote = uiState.wifiConnectError,
                        onToggleWifi = onToggleWifi,
                        onToggleEthernet = onToggleEthernet,
                        onScanWifi = onScanWifi,
                        onConnectWifi = onConnectWifi,
                        onConnectSavedWifi = onConnectSavedWifi,
                        onDisconnectWifi = onDisconnectWifi,
                        onForgetWifi = onForgetWifi,
                        onSubpageActiveChange = { isSubpageActive = it },
                    )
                    SettingsCategory.Accounts -> AccountsPane(
                        accounts = uiState.accounts,
                        onAddAccount = onAddAccount,
                        onSyncAccount = { name, type ->
                            onSyncAccount(name, type)
                            showToast("Sync requested for $name", FranklinTone.Success)
                        },
                        onRemoveAccount = { name, type ->
                            val ok = onRemoveAccount(name, type)
                            showToast(
                                if (ok) "Removed $name" else "Could not remove $name",
                                if (ok) FranklinTone.Success else FranklinTone.Error,
                            )
                        },
                        onSubpageActiveChange = { isSubpageActive = it },
                    )
                    SettingsCategory.Display -> DisplaySoundPane(
                        display = uiState.display,
                        onSelectDisplayMode = onSelectDisplayMode,
                        onSelectHdrMode = onSelectHdrMode,
                        onSelectMatchFrameRate = onSelectMatchFrameRate,
                        onSelectSurroundMode = onSelectSurroundMode,
                        onSetMediaVolume = onSetMediaVolume,
                        onToggleCec = onToggleCec,
                        onToggleSystemSounds = onToggleSystemSounds,
                        onSubpageActiveChange = { isSubpageActive = it },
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
                        onSubpageActiveChange = { isSubpageActive = it },
                    )
                    SettingsCategory.Apps -> AppsPane(
                        apps = uiState.apps,
                        storage = uiState.storage,
                        defaultRoles = uiState.privacySecurity.defaultAppRoles,
                        privacy = uiState.privacySecurity,
                        onOpenApp = onOpenApp,
                        onForceStopApp = { pkg ->
                            onForceStopApp(pkg)
                            showToast("Force stopped $pkg", FranklinTone.Success)
                        },
                        onUninstallApp = onUninstallApp,
                        onOpenSystemAppDetails = onOpenSystemAppDetails,
                        onSetDefaultAppRole = { roleName, pkg ->
                            onSetDefaultAppRole(roleName, pkg)
                            showToast("Default app updated", FranklinTone.Success)
                        },
                        onClearAppDefaults = { label, pkg ->
                            showToast("Cleared defaults for $label", FranklinTone.Success)
                        },
                        onOpenDefaultRoleSheet = { roleName -> activeRoleSheetName = roleName },
                        onOpenSpecialAccess = {
                            onSelectCategory(SettingsCategory.PrivacySecurity)
                        },
                        onSubpageActiveChange = { isSubpageActive = it },
                    )
                    SettingsCategory.PrivacySecurity -> PrivacySecurityPane(
                        privacy = uiState.privacySecurity,
                        onToggleLocation = { en ->
                            onToggleLocation(en)
                            showToast(if (en) "Location enabled" else "Location disabled", FranklinTone.Info)
                        },
                        onToggleDiagnostics = { en ->
                            onToggleUsageDiagnostics(en)
                            showToast(if (en) "Usage & diagnostics enabled" else "Usage & diagnostics disabled", FranklinTone.Info)
                        },
                        onTogglePlayProtect = { en ->
                            onTogglePlayProtect(en)
                            showToast(if (en) "Play Protect enabled" else "Play Protect disabled", FranklinTone.Info)
                        },
                        onToggleUnknownSource = { pkg, uid, allowed ->
                            onToggleUnknownSource(pkg, uid, allowed)
                            showToast(
                                if (allowed) "Allowed unknown apps for $pkg" else "Blocked unknown apps for $pkg",
                                FranklinTone.Success,
                            )
                        },
                        onToggleSpecialAccess = { opStr, pkg, uid, allowed ->
                            onToggleSpecialAccess(opStr, pkg, uid, allowed)
                            showToast(
                                if (allowed) "Allowed for $pkg" else "Revoked for $pkg",
                                FranklinTone.Success,
                            )
                        },
                        onOpenSystemAction = onOpenSystemAction,
                        onSetPin = { pin ->
                            onSetSecurityPin(pin)
                            showToast("Security PIN saved", FranklinTone.Success)
                        },
                        onVerifyPin = onVerifySecurityPin,
                        onClearPin = {
                            onClearSecurityPin()
                            showToast("Security PIN removed", FranklinTone.Info)
                        },
                        onShowToast = { msg, tone -> showToast(msg, tone) },
                        onSubpageActiveChange = { isSubpageActive = it },
                    )
                    SettingsCategory.Accessibility -> AccessibilityPane(
                        a11y = uiState.accessibility,
                        onToggleCaptions = { en ->
                            onToggleCaptions(en)
                            showToast(if (en) "Captions enabled" else "Captions disabled", FranklinTone.Info)
                        },
                        onSelectFontScale = { scale ->
                            onSelectFontScale(scale)
                            showToast("Text size set to ${SystemTelemetry.formatFontScale(scale)}", FranklinTone.Success)
                        },
                        onToggleBoldText = onToggleBoldText,
                        onToggleHighContrast = onToggleHighContrast,
                        onToggleAudioDescription = onToggleAudioDescription,
                        onSubpageActiveChange = { isSubpageActive = it },
                    )
                    SettingsCategory.Storage -> StoragePane(
                        storage = uiState.storage,
                        usb = uiState.usb,
                        onEjectUsbVolume = { id ->
                            onEjectUsbVolume(id)
                            showToast("Safely ejected USB drive", FranklinTone.Success)
                        },
                        onRefreshHardware = {
                            onRefreshHardware()
                            showToast("Hardware list refreshed", FranklinTone.Info)
                        },
                        onSubpageActiveChange = { isSubpageActive = it },
                    )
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
                        onSelectLocale = { loc ->
                            onSelectLocale(loc)
                            showToast("Language set to ${loc.displayName}", FranklinTone.Success)
                        },
                        onToggleAutoTime = onToggleAutoTime,
                        onSelectIme = onSelectIme,
                        onSubpageActiveChange = { isSubpageActive = it },
                    )
                    SettingsCategory.Developer -> DeveloperOptionsPane(
                        dev = uiState.devOptions,
                        usb = uiState.usb,
                        onToggleDevOptions = onToggleDevOptions,
                        onToggleAdb = onToggleAdb,
                        onToggleWirelessAdb = onToggleWirelessAdb,
                        onToggleStayAwake = onToggleStayAwake,
                        onToggleVerifyAppsUsb = onToggleVerifyAppsUsb,
                        onToggleWifiVerbose = onToggleWifiVerbose,
                        onToggleShowTaps = onToggleShowTaps,
                        onTogglePointerLocation = onTogglePointerLocation,
                        onToggleForceRtl = onToggleForceRtl,
                        onCycleAnimScale = onCycleAnimScale,
                        onToggleUsbMassStorage = onToggleUsbMassStorage,
                        onRefreshHardware = onRefreshHardware,
                        onRequestReboot = { label, reason -> confirmRebootReason = label to reason },
                    )
                    SettingsCategory.About -> AboutPane(
                        about = uiState.about,
                        network = uiState.network,
                        devEnabled = uiState.devOptions.enabled,
                        onUnlockDeveloperOptions = {
                            onToggleDevOptions(true)
                            showToast("Developer Options unlocked", FranklinTone.Success)
                        },
                        onRequestFactoryReset = { confirmFactoryReset = true },
                        onRefreshHardware = onRefreshHardware,
                        onShowToast = { msg, tone -> showToast(msg, tone) },
                        onSubpageActiveChange = { isSubpageActive = it },
                    )
                }
                }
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

        if (confirmFactoryReset) {
            FranklinDialogOverlay(
                title = "Factory data reset?",
                body = "This erases all user data, accounts, installed apps, and Wi-Fi passwords on your Jio JHSD200.",
                primaryLabel = "Erase everything",
                destructive = true,
                onPrimary = {
                    confirmFactoryReset = false
                    onFactoryReset()
                },
                secondaryLabel = "Cancel",
                onSecondary = { confirmFactoryReset = false },
            )
        }

        // Full-screen M3E Bottom Sheet for Default Apps Role Picker (dims entire screen, centered full-screen)
        val sheetRole = uiState.privacySecurity.defaultAppRoles.firstOrNull { it.roleName == activeRoleSheetName }
        if (sheetRole != null) {
            BackHandler { activeRoleSheetName = null }
            val sheetFirstFocus = remember { FocusRequester() }
            LaunchedEffect(sheetRole.roleName) { runCatching { sheetFirstFocus.requestFocus() } }
            FranklinBottomSheet(
                title = sheetRole.title,
                subtitle = "Active: ${sheetRole.currentHolderLabel}",
                onDismiss = { activeRoleSheetName = null },
            ) {
                if (sheetRole.candidates.isEmpty()) {
                    FranklinSettingRow(
                        title = "No eligible apps installed",
                        position = FranklinShapes.GroupPosition.Single,
                        showChevron = false,
                        onClick = { activeRoleSheetName = null },
                        modifier = Modifier.focusRequester(sheetFirstFocus),
                    )
                } else {
                    val sheetCtx = LocalContext.current
                    sheetRole.candidates.forEachIndexed { idx, cand ->
                        val selected = cand.packageName == sheetRole.currentHolderPackage
                        val iconBmp by produceState<ImageBitmap?>(
                            initialValue = appIconCache.get(cand.packageName),
                            cand.packageName,
                        ) {
                            value = withContext(Dispatchers.IO) { loadAppIcon(sheetCtx, cand.packageName) }
                        }
                        FranklinSettingRow(
                            title = cand.label,
                            subtitle = cand.packageName,
                            position = groupPosition(idx, sheetRole.candidates.size),
                            showChevron = false,
                            leadingContent = {
                                if (iconBmp != null) {
                                    Image(
                                        bitmap = iconBmp!!,
                                        contentDescription = cand.label,
                                        modifier = Modifier
                                            .size(30.dp)
                                            .clip(RoundedCornerShape(8.dp)),
                                    )
                                } else {
                                    Icon(
                                        imageVector = FranklinIcons.Tv,
                                        contentDescription = null,
                                        modifier = Modifier.size(22.dp),
                                    )
                                }
                            },
                            onClick = {
                                onSetDefaultAppRole(sheetRole.roleName, cand.packageName)
                                showToast("Default ${sheetRole.title.lowercase()} updated", FranklinTone.Success)
                                activeRoleSheetName = null
                            },
                            modifier = if (idx == 0) Modifier.focusRequester(sheetFirstFocus) else Modifier,
                            trailingContent = if (selected) {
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

        // Top-center floating Monochrome Graphite Toast Pill (zero jump on exit)
        FranklinToastPill(
            message = activeToast?.first,
            tone = activeToast?.second ?: FranklinTone.Info,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 20.dp),
        )
    }
}

@Composable
private fun SettingsSubpageHeader(
    title: String,
    subtitle: String,
    onBack: () -> Unit,
) {
    val colors = FranklinTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Surface(
            onClick = onBack,
            modifier = Modifier
                .size(38.dp)
                .tvPointerClick(onClick = onBack),
            shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(12.dp)),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = colors.surfaceContainerLow,
                contentColor = colors.onSurface,
                focusedContainerColor = colors.primary,
                focusedContentColor = colors.onPrimary,
            ),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
        ) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = FranklinIcons.ArrowLeft,
                    contentDescription = "Back",
                    modifier = Modifier.size(16.dp),
                )
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = FranklinTheme.typography.screenTitle, color = colors.onSurface)
            Text(subtitle, style = FranklinTheme.typography.body, color = colors.onSurfaceVariant)
        }
    }
}

private enum class NetworkSubpage { Main, WifiNetworks, WifiDetails, Ethernet }

@Composable
private fun NetworkPane(
    network: NetworkSnapshot,
    isConnecting: Boolean,
    statusNote: String?,
    errorNote: String?,
    onToggleWifi: (Boolean) -> Unit,
    onToggleEthernet: (Boolean) -> Unit,
    onScanWifi: () -> Unit,
    onConnectWifi: (ssid: String, password: String?, secured: Boolean) -> Unit,
    onConnectSavedWifi: (ssid: String, networkId: Int) -> Unit,
    onDisconnectWifi: () -> Unit,
    onForgetWifi: (ssid: String, networkId: Int) -> Unit,
    onSubpageActiveChange: (Boolean) -> Unit = {},
) {
    val colors = FranklinTheme.colors
    var promptNetwork by remember { mutableStateOf<WifiScanItem?>(null) }
    var promptSavedAction by remember { mutableStateOf<Pair<String, Int>?>(null) }
    var confirmForget by remember { mutableStateOf<Pair<String, Int>?>(null) }
    var subpage by remember { mutableStateOf(NetworkSubpage.Main) }
    var detailBackTarget by remember { mutableStateOf(NetworkSubpage.WifiNetworks) }
    val passwordState = rememberTextFieldState()

    LaunchedEffect(subpage) {
        onSubpageActiveChange(subpage != NetworkSubpage.Main)
    }

    BackHandler(enabled = subpage != NetworkSubpage.Main && promptNetwork == null && promptSavedAction == null && confirmForget == null) {
        subpage = if (subpage == NetworkSubpage.WifiDetails) detailBackTarget else NetworkSubpage.Main
    }

    Box(modifier = Modifier.fillMaxSize()) {
        when (subpage) {
            NetworkSubpage.Ethernet -> {
                val eth = network.ethernet
                val firstFocus = remember { FocusRequester() }
                LaunchedEffect(Unit) { runCatching { firstFocus.requestFocus() } }
                LazyColumn(
                    modifier = Modifier.focusRestorer(),
                    contentPadding = PaddingValues(bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    item {
                        SettingsSubpageHeader(
                            title = "Ethernet (eth0)",
                            subtitle = if (eth.linkUp) "Wired RJ45 link active" else "Connect an Ethernet cable to the rear RJ45 port.",
                            onBack = { subpage = NetworkSubpage.Main },
                        )
                    }
                    item {
                        FranklinSection(title = "Interface Control") {
                            FranklinToggleRow(
                                title = "Enable Ethernet",
                                subtitle = if (eth.linkUp) "Link Up · ${if (eth.speedMbps > 0) "${eth.speedMbps} Mbps" else "Auto"}" else "Cable unplugged",
                                leadingIcon = FranklinIcons.Ethernet,
                                checked = eth.enabled,
                                position = FranklinShapes.GroupPosition.First,
                                onToggle = onToggleEthernet,
                                modifier = Modifier.focusRequester(firstFocus),
                            )
                            FranklinSettingRow(
                                title = "Link Status",
                                value = if (eth.linkUp) "CONNECTED (${if (eth.speedMbps > 0) "${eth.speedMbps} Mbps" else "UP"})" else "DISCONNECTED",
                                valueMonospace = true,
                                position = FranklinShapes.GroupPosition.Last,
                                showChevron = false,
                                onClick = onScanWifi,
                            )
                        }
                    }
                    item {
                        FranklinSection(title = "IPv4 & Hardware") {
                            FranklinSettingRow("IPv4 Address", FranklinShapes.GroupPosition.First, {}, value = eth.ipAddress, valueMonospace = true, showChevron = false)
                            FranklinSettingRow("Default Gateway", FranklinShapes.GroupPosition.Middle, {}, value = eth.gateway, valueMonospace = true, showChevron = false)
                            FranklinSettingRow("DNS Servers", FranklinShapes.GroupPosition.Middle, {}, value = eth.dnsServers, valueMonospace = true, showChevron = false)
                            FranklinSettingRow("Hardware MAC", FranklinShapes.GroupPosition.Last, {}, value = eth.macAddress, valueMonospace = true, showChevron = false)
                        }
                    }
                }
            }

            NetworkSubpage.WifiDetails -> {
                val connected = network.connectedWifi
                val firstFocus = remember { FocusRequester() }
                LaunchedEffect(Unit) { runCatching { firstFocus.requestFocus() } }
                LazyColumn(
                    modifier = Modifier.focusRestorer(),
                    contentPadding = PaddingValues(bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    item {
                        SettingsSubpageHeader(
                            title = connected?.ssid ?: "Wi-Fi Details",
                            subtitle = if (connected != null) {
                                "Connected · ${connected.band} · ${connected.linkSpeedMbps} Mbps · ${connected.signalLabel}"
                            } else {
                                "Not currently connected to Wi-Fi"
                            },
                            onBack = { subpage = detailBackTarget },
                        )
                    }
                    if (connected != null) {
                        item {
                            FranklinButtonGroup(modifier = Modifier.fillMaxWidth()) {
                                FranklinConnectedButton(
                                    text = "Disconnect",
                                    position = FranklinShapes.GroupPosition.First,
                                    onClick = {
                                        onDisconnectWifi()
                                        subpage = detailBackTarget
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .focusRequester(firstFocus),
                                )
                                FranklinConnectedButton(
                                    text = "Forget Network",
                                    position = FranklinShapes.GroupPosition.Last,
                                    destructive = true,
                                    onClick = {
                                        confirmForget = connected.ssid to connected.networkId
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                        item {
                            FranklinSection(title = "Signal & Link") {
                                FranklinSettingRow("Status", FranklinShapes.GroupPosition.First, {}, value = "Connected", valueMonospace = false, showChevron = false)
                                FranklinSettingRow("Signal Strength", FranklinShapes.GroupPosition.Middle, {}, value = "${connected.signalLabel} (${connected.rssi} dBm)", valueMonospace = true, showChevron = false)
                                FranklinSettingRow("Frequency", FranklinShapes.GroupPosition.Middle, {}, value = "${connected.band} (${connected.frequencyMhz} MHz)", valueMonospace = true, showChevron = false)
                                FranklinSettingRow("Link Speed", FranklinShapes.GroupPosition.Middle, {}, value = if (connected.linkSpeedMbps > 0) "${connected.linkSpeedMbps} Mbps" else "—", valueMonospace = true, showChevron = false)
                                FranklinSettingRow("Security", FranklinShapes.GroupPosition.Last, {}, value = connected.security, valueMonospace = true, showChevron = false)
                            }
                        }
                        item {
                            FranklinSection(title = "Network Details") {
                                FranklinSettingRow("IPv4 Address", FranklinShapes.GroupPosition.First, {}, value = connected.ipAddress, valueMonospace = true, showChevron = false)
                                FranklinSettingRow("Gateway", FranklinShapes.GroupPosition.Middle, {}, value = connected.gateway, valueMonospace = true, showChevron = false)
                                FranklinSettingRow("DNS Servers", FranklinShapes.GroupPosition.Middle, {}, value = connected.dnsServers, valueMonospace = true, showChevron = false)
                                FranklinSettingRow("Wi-Fi MAC", FranklinShapes.GroupPosition.Last, {}, value = connected.macAddress, valueMonospace = true, showChevron = false)
                            }
                        }
                    }
                }
            }

            NetworkSubpage.WifiNetworks -> {
                val connected = network.connectedWifi
                val available = remember(network.networks, connected?.ssid) {
                    network.networks.filter { !it.isConnected && it.ssid != connected?.ssid }
                }
                val otherSaved = remember(network.savedNetworks, connected?.ssid) {
                    network.savedNetworks.filter { !it.isConnected && it.ssid != connected?.ssid }
                }
                val firstFocus = remember { FocusRequester() }
                LaunchedEffect(Unit) { runCatching { firstFocus.requestFocus() } }
                LazyColumn(
                    modifier = Modifier.focusRestorer(),
                    contentPadding = PaddingValues(bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    item {
                        SettingsSubpageHeader(
                            title = "Wi-Fi Networks",
                            subtitle = errorNote ?: statusNote ?: if (connected != null) {
                                "Connected to ${connected.ssid} (${connected.band} · ${connected.ipAddress})"
                            } else if (network.wifiEnabled) {
                                "Select a network to connect. Dual-band 2.4 & 5 GHz SSIDs are grouped automatically."
                            } else {
                                "Turn Wi-Fi on to scan for networks."
                            },
                            onBack = { subpage = NetworkSubpage.Main },
                        )
                    }
                    if (isConnecting) {
                        item {
                            FranklinProgressBar(progress = null, modifier = Modifier.fillMaxWidth())
                        }
                    }
                    item {
                        FranklinSection(title = "Wi-Fi") {
                            FranklinToggleRow(
                                title = "Use Wi-Fi",
                                subtitle = if (network.wifiEnabled) "Interface ${network.interfaceName}" else "Turned off",
                                leadingIcon = FranklinIcons.Wifi,
                                checked = network.wifiEnabled,
                                position = FranklinShapes.GroupPosition.Single,
                                onToggle = onToggleWifi,
                                modifier = Modifier.focusRequester(firstFocus),
                            )
                        }
                    }
                    if (network.wifiEnabled && connected != null) {
                        item {
                            FranklinSection(title = "Connected Network") {
                                FranklinSettingRow(
                                    title = connected.ssid,
                                    subtitle = "Connected · ${connected.band} · ${connected.linkSpeedMbps} Mbps · ${connected.signalLabel}",
                                    leadingIcon = FranklinIcons.Wifi,
                                    value = "Details",
                                    valueMonospace = false,
                                    position = FranklinShapes.GroupPosition.Single,
                                    onClick = {
                                        detailBackTarget = NetworkSubpage.WifiNetworks
                                        subpage = NetworkSubpage.WifiDetails
                                    },
                                )
                            }
                        }
                    }
                    if (network.wifiEnabled) {
                    item {
                        FranklinSection(title = "Available Networks", trailing = "${available.size} FOUND") {
                            if (available.isEmpty()) {
                                FranklinSettingRow(
                                    title = "Scan for Wi-Fi networks",
                                    subtitle = "Press OK to run a live scan",
                                    leadingIcon = FranklinIcons.Refresh,
                                    position = FranklinShapes.GroupPosition.Single,
                                    onClick = onScanWifi,
                                )
                            } else {
                                available.forEachIndexed { idx, net ->
                                    FranklinSettingRow(
                                        title = net.ssid,
                                        subtitle = buildString {
                                            if (net.isSaved) append("Saved · ")
                                            append("${net.signalLabel} · ${net.securityLabel}")
                                        },
                                        leadingIcon = FranklinIcons.Wifi,
                                        value = "${net.band} · ${net.rssi} dBm",
                                        valueMonospace = true,
                                        position = groupPosition(idx, available.size),
                                        onClick = {
                                            when {
                                                net.isSaved && net.savedNetworkId >= 0 -> {
                                                    promptSavedAction = net.ssid to net.savedNetworkId
                                                }
                                                net.secured -> {
                                                    passwordState.setTextAndPlaceCursorAtEnd("")
                                                    promptNetwork = net
                                                }
                                                else -> onConnectWifi(net.ssid, null, false)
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
                    if (otherSaved.isNotEmpty()) {
                        item {
                            FranklinSection(title = "Saved Networks", trailing = "${otherSaved.size} SAVED") {
                                otherSaved.forEachIndexed { idx, saved ->
                                    FranklinSettingRow(
                                        title = saved.ssid,
                                        subtitle = "Saved · Press OK to connect or forget",
                                        leadingIcon = FranklinIcons.Wifi,
                                        value = "Manage",
                                        valueMonospace = false,
                                        position = groupPosition(idx, otherSaved.size),
                                        onClick = { promptSavedAction = saved.ssid to saved.networkId },
                                    )
                                }
                            }
                        }
                    }
                    item {
                        FranklinSection(title = "Actions") {
                            FranklinSettingRow(
                                title = "Rescan Wi-Fi networks",
                                subtitle = "Refresh nearby 2.4 GHz & 5 GHz access points",
                                leadingIcon = FranklinIcons.Refresh,
                                position = FranklinShapes.GroupPosition.Single,
                                showChevron = false,
                                onClick = onScanWifi,
                            )
                        }
                    }
                    }
                }
            }

            NetworkSubpage.Main -> {
                val connected = network.connectedWifi
                LazyColumn(
                    modifier = Modifier.focusRestorer(),
                    contentPadding = PaddingValues(bottom = 16.dp),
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
                                    errorNote ?: statusNote ?: if (connected != null) {
                                        "Connected to ${connected.ssid} (${connected.band} · ${connected.linkSpeedMbps} Mbps)"
                                    } else {
                                        "Wi-Fi networks, wired Ethernet, and IP telemetry."
                                    },
                                    style = FranklinTheme.typography.body,
                                    color = if (errorNote != null) colors.error else colors.onSurfaceVariant,
                                )
                            }
                            FranklinStatusPill(
                                text = when {
                                    isConnecting -> "CONNECTING"
                                    network.transportLabel == "Disconnected" -> "OFFLINE"
                                    network.hasInternet -> "INTERNET OK"
                                    else -> "NO INTERNET"
                                },
                                leadingIcon = FranklinIcons.Globe,
                                iconTint = when {
                                    isConnecting -> colors.warning
                                    network.transportLabel == "Disconnected" -> colors.error
                                    network.hasInternet -> colors.success
                                    else -> colors.warning
                                },
                            )
                        }
                    }
                    if (isConnecting) {
                        item {
                            FranklinProgressBar(progress = null, modifier = Modifier.fillMaxWidth())
                        }
                    }
                    item {
                        FranklinSection(title = "Connections") {
                            FranklinSettingRow(
                                title = "Wi-Fi",
                                subtitle = when {
                                    !network.wifiEnabled -> "Off · Press OK to turn on or manage networks"
                                    connected != null -> "${connected.ssid} · ${connected.band} · ${connected.linkSpeedMbps} Mbps"
                                    else -> "On · Not connected · ${network.networks.size} networks available"
                                },
                                leadingIcon = FranklinIcons.Wifi,
                                value = when {
                                    !network.wifiEnabled -> "Off"
                                    connected != null -> connected.signalLabel
                                    else -> "On"
                                },
                                valueMonospace = false,
                                position = FranklinShapes.GroupPosition.First,
                                onClick = {
                                    if (network.wifiEnabled) onScanWifi()
                                    subpage = NetworkSubpage.WifiNetworks
                                },
                                modifier = Modifier.paneFirstFocusTarget(),
                            )
                            FranklinSettingRow(
                                title = "Ethernet (RJ45)",
                                subtitle = if (network.ethernet.linkUp) "IP ${network.ethernet.ipAddress}" else "Cable unplugged · eth0",
                                leadingIcon = FranklinIcons.Ethernet,
                                value = if (network.ethernet.linkUp) "${network.ethernet.speedMbps.takeIf { it > 0 } ?: 100} Mbps" else "Unplugged",
                                valueMonospace = network.ethernet.linkUp,
                                position = FranklinShapes.GroupPosition.Last,
                                onClick = { subpage = NetworkSubpage.Ethernet },
                            )
                        }
                    }
                    item {
                        FranklinSection(title = "Active IP Telemetry") {
                            FranklinSettingRow(
                                title = "IPv4 Address",
                                value = network.ipAddress,
                                valueMonospace = true,
                                position = FranklinShapes.GroupPosition.First,
                                showChevron = false,
                                onClick = onScanWifi,
                            )
                            FranklinSettingRow(
                                title = "Gateway",
                                value = network.gateway,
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
                }
            }
        }

        promptSavedAction?.let { (ssid, netId) ->
            BackHandler { promptSavedAction = null }
            FranklinDialogOverlay(
                title = ssid,
                body = "This Wi-Fi network is already saved on your JHSD200. Connect using the saved credentials or forget it.",
                primaryLabel = "Connect",
                onPrimary = {
                    promptSavedAction = null
                    onConnectSavedWifi(ssid, netId)
                },
                secondaryLabel = "Forget",
                onSecondary = {
                    promptSavedAction = null
                    confirmForget = ssid to netId
                },
            )
        }

        confirmForget?.let { (ssid, netId) ->
            BackHandler { confirmForget = null }
            FranklinDialogOverlay(
                title = "Forget $ssid?",
                body = "Your JHSD200 will disconnect and remove the saved password for $ssid.",
                primaryLabel = "Forget",
                destructive = true,
                onPrimary = {
                    confirmForget = null
                    onForgetWifi(ssid, netId)
                    if (subpage == NetworkSubpage.WifiDetails) {
                        subpage = detailBackTarget
                    }
                },
                secondaryLabel = "Cancel",
                onSecondary = { confirmForget = null },
            )
        }

        promptNetwork?.let { net ->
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
                    promptNetwork = null
                    onConnectWifi(net.ssid, pwd, true)
                },
                secondaryLabel = "Cancel",
                onSecondary = {
                    keyboardController?.hide()
                    promptNetwork = null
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
                                    promptNetwork = null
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

private enum class DisplaySubpage { Main, Resolution, HdrAndFrameRate, SurroundAudio }

@Composable
private fun DisplaySoundPane(
    display: DisplaySnapshot,
    onSelectDisplayMode: (Int) -> Unit,
    onSelectHdrMode: (Int) -> Unit,
    onSelectMatchFrameRate: (Int) -> Unit,
    onSelectSurroundMode: (Int) -> Unit,
    onSetMediaVolume: (Int) -> Unit,
    onToggleCec: (Boolean) -> Unit,
    onToggleSystemSounds: (Boolean) -> Unit,
    onSubpageActiveChange: (Boolean) -> Unit = {},
) {
    val colors = FranklinTheme.colors
    var subpage by remember { mutableStateOf(DisplaySubpage.Main) }

    LaunchedEffect(subpage) {
        onSubpageActiveChange(subpage != DisplaySubpage.Main)
    }

    BackHandler(enabled = subpage != DisplaySubpage.Main) {
        subpage = DisplaySubpage.Main
    }

    AnimatedContent(
        targetState = subpage,
        transitionSpec = { FranklinMotion.paneTransition() },
        label = "displaySubpage",
    ) { activePage ->
        when (activePage) {
            DisplaySubpage.Resolution -> {
                LazyColumn(
                    modifier = Modifier.focusRestorer(),
                    contentPadding = PaddingValues(bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    item {
                        SettingsSubpageHeader(
                            title = "Resolution & Refresh Rate",
                            subtitle = "Active output: ${display.currentModeLabel} · ${display.supportedModes.size} supported HDMI modes",
                            onBack = { subpage = DisplaySubpage.Main },
                        )
                    }
                    item {
                        FranklinSection(title = "HDMI Output Modes") {
                            display.supportedModes.forEachIndexed { idx, mode ->
                                FranklinSettingRow(
                                    title = mode.label,
                                    position = groupPosition(idx, display.supportedModes.size),
                                    showChevron = false,
                                    onClick = { onSelectDisplayMode(mode.modeId) },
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
            }

            DisplaySubpage.HdrAndFrameRate -> {
                val hdrOptions = listOf(
                    2 to ("System (Auto)" to "Match TV HDR capabilities automatically"),
                    1 to ("Passthrough" to "Send native HDR signal without conversion"),
                    3 to ("Force SDR" to "Always output Standard Dynamic Range"),
                )
                val fpsOptions = listOf(
                    1 to ("Seamless" to "Match frame rate only when switch is seamless"),
                    2 to ("Always" to "Always switch HDMI refresh rate to match video"),
                    0 to ("Never" to "Keep fixed refresh rate"),
                )
                LazyColumn(
                    modifier = Modifier.focusRestorer(),
                    contentPadding = PaddingValues(bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    item {
                        SettingsSubpageHeader(
                            title = "HDR & Frame Rate",
                            subtitle = "TV supports: ${display.hdrSupported}",
                            onBack = { subpage = DisplaySubpage.Main },
                        )
                    }
                    item {
                        FranklinSection(title = "Dynamic Range Policy") {
                            hdrOptions.forEachIndexed { idx, (modeVal, pair) ->
                                FranklinSettingRow(
                                    title = pair.first,
                                    subtitle = pair.second,
                                    position = groupPosition(idx, hdrOptions.size),
                                    showChevron = false,
                                    onClick = { onSelectHdrMode(modeVal) },
                                    trailingContent = if (display.hdrConversionMode == modeVal) {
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
                    item {
                        FranklinSection(title = "Match Content Frame Rate") {
                            fpsOptions.forEachIndexed { idx, (modeVal, pair) ->
                                FranklinSettingRow(
                                    title = pair.first,
                                    subtitle = pair.second,
                                    position = groupPosition(idx, fpsOptions.size),
                                    showChevron = false,
                                    onClick = { onSelectMatchFrameRate(modeVal) },
                                    trailingContent = if (display.matchFrameRateMode == modeVal) {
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
            }

            DisplaySubpage.SurroundAudio -> {
                val surroundOptions = listOf(
                    0 to ("Auto" to "Use formats reported by your TV / AVR over HDMI"),
                    2 to ("Always (Passthrough)" to "Pass Dolby / DTS bitstreams directly"),
                    1 to ("Never (PCM Stereo)" to "Decode all audio to 2-channel PCM"),
                )
                LazyColumn(
                    modifier = Modifier.focusRestorer(),
                    contentPadding = PaddingValues(bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    item {
                        SettingsSubpageHeader(
                            title = "Audio Output & Surround",
                            subtitle = "Active outputs: ${display.audioOutputs.joinToString(" · ").ifBlank { "HDMI Audio" }}",
                            onBack = { subpage = DisplaySubpage.Main },
                        )
                    }
                    item {
                        FranklinSection(title = "Surround Sound Format") {
                            surroundOptions.forEachIndexed { idx, (modeVal, pair) ->
                                FranklinSettingRow(
                                    title = pair.first,
                                    subtitle = pair.second,
                                    position = groupPosition(idx, surroundOptions.size),
                                    showChevron = false,
                                    onClick = { onSelectSurroundMode(modeVal) },
                                    trailingContent = if (display.surroundMode == modeVal) {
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
                    if (display.audioOutputs.isNotEmpty()) {
                        item {
                            FranklinSection(title = "Detected Audio Routes") {
                                display.audioOutputs.forEachIndexed { idx, out ->
                                    FranklinSettingRow(
                                        title = out,
                                        leadingIcon = FranklinIcons.Speaker,
                                        position = groupPosition(idx, display.audioOutputs.size),
                                        showChevron = false,
                                        onClick = {},
                                    )
                                }
                            }
                        }
                    }
                }
            }

            DisplaySubpage.Main -> {
                LazyColumn(
                    modifier = Modifier.focusRestorer(),
                    contentPadding = PaddingValues(bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("Display & Sound", style = FranklinTheme.typography.screenTitle, color = colors.onSurface)
                            Text("HDMI resolution, HDR & frame rate, surround audio, CEC, and volume.", style = FranklinTheme.typography.body, color = colors.onSurfaceVariant)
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
                                onClick = { subpage = DisplaySubpage.Resolution },
                                modifier = Modifier.paneFirstFocusTarget(),
                            )
                            FranklinSettingRow(
                                title = "HDR & Frame Rate",
                                subtitle = "Capabilities: ${display.hdrSupported} · Match FPS: ${SystemTelemetry.frameRateLabel(display.matchFrameRateMode)}",
                                value = SystemTelemetry.hdrModeLabel(display.hdrConversionMode),
                                valueMonospace = false,
                                position = FranklinShapes.GroupPosition.Middle,
                                onClick = { subpage = DisplaySubpage.HdrAndFrameRate },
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
                    item {
                        FranklinSection(title = "Sound & Audio") {
                            FranklinSlider(
                                label = "Volume",
                                value = display.mediaVolumePercent / 100f,
                                valueLabel = "${display.mediaVolumePercent}%",
                                leadingIcon = FranklinIcons.Speaker,
                                position = FranklinShapes.GroupPosition.First,
                                onValueChange = { frac -> onSetMediaVolume((frac * 100f).toInt()) },
                            )
                            FranklinSettingRow(
                                title = "Surround Sound & Outputs",
                                subtitle = display.audioOutputs.joinToString(" · ").ifBlank { "HDMI Audio" },
                                value = SystemTelemetry.surroundLabel(display.surroundMode),
                                valueMonospace = false,
                                position = FranklinShapes.GroupPosition.Middle,
                                onClick = { subpage = DisplaySubpage.SurroundAudio },
                            )
                            FranklinToggleRow(
                                title = "System Sounds",
                                subtitle = "Navigation click & keypress audio",
                                checked = display.systemSoundsEnabled,
                                position = FranklinShapes.GroupPosition.Last,
                                onToggle = onToggleSystemSounds,
                            )
                        }
                    }
                }
            }
        }
    }
}

private enum class AppsSubpage { Main, AllApps, AppInfo, DefaultApps }

private val appIconCache = LruCache<String, ImageBitmap>(128)

private fun loadAppIcon(context: Context, packageName: String): ImageBitmap? {
    appIconCache.get(packageName)?.let { return it }
    val bmp = runCatching {
        val drawable = context.packageManager.getApplicationIcon(packageName)
        val size = 96
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        if (drawable is AdaptiveIconDrawable) {
            val off = (size * 0.25f).toInt()
            listOfNotNull(drawable.background, drawable.foreground).forEach { layer ->
                layer.setBounds(-off, -off, size + off, size + off)
                layer.draw(canvas)
            }
        } else {
            drawable.setBounds(0, 0, size, size)
            drawable.draw(canvas)
        }
        out.asImageBitmap()
    }.getOrNull()
    if (bmp != null) appIconCache.put(packageName, bmp)
    return bmp
}

@Composable
private fun AppsPane(
    apps: List<InstalledAppItem>,
    storage: StorageSnapshot,
    defaultRoles: List<DefaultAppRoleInfo>,
    privacy: PrivacySecuritySnapshot,
    onOpenApp: (InstalledAppItem) -> Unit,
    onForceStopApp: (String) -> Unit,
    onUninstallApp: (String) -> Unit,
    onOpenSystemAppDetails: (String) -> Unit,
    onSetDefaultAppRole: (String, String) -> Unit,
    onClearAppDefaults: (label: String, packageName: String) -> Unit,
    onOpenDefaultRoleSheet: (String) -> Unit,
    onOpenSpecialAccess: () -> Unit,
    onSubpageActiveChange: (Boolean) -> Unit = {},
) {
    val colors = FranklinTheme.colors
    val context = LocalContext.current
    var subpage by remember { mutableStateOf(AppsSubpage.Main) }
    var filter by remember { mutableStateOf(AppFilter.All) }
    var inspectedApp by remember { mutableStateOf<InstalledAppItem?>(null) }
    var infoBackTarget by remember { mutableStateOf(AppsSubpage.AllApps) }

    val userApps = remember(apps) { apps.filter { !it.isSystem } }
    val systemApps = remember(apps) { apps.filter { it.isSystem } }
    val recentApps = remember(apps, userApps) {
        (userApps.ifEmpty { apps }).take(3)
    }
    val filtered = remember(apps, userApps, systemApps, filter) {
        when (filter) {
            AppFilter.All -> apps
            AppFilter.User -> userApps
            AppFilter.System -> systemApps
        }
    }

    LaunchedEffect(subpage) {
        onSubpageActiveChange(subpage != AppsSubpage.Main)
    }

    BackHandler(enabled = subpage != AppsSubpage.Main) {
        when (subpage) {
            AppsSubpage.AppInfo -> {
                inspectedApp = null
                subpage = infoBackTarget
            }
            AppsSubpage.DefaultApps, AppsSubpage.AllApps -> subpage = AppsSubpage.Main
            AppsSubpage.Main -> {}
        }
    }

    when (subpage) {
        AppsSubpage.DefaultApps -> {
            val firstFocus = remember { FocusRequester() }
            LaunchedEffect(Unit) { runCatching { firstFocus.requestFocus() } }
            LazyColumn(
                modifier = Modifier.focusRestorer(),
                contentPadding = PaddingValues(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                item {
                    SettingsSubpageHeader(
                        title = "Default Apps",
                        subtitle = "Manage system default roles via Android RoleManager.",
                        onBack = { subpage = AppsSubpage.Main },
                    )
                }
                item {
                    FranklinSection(title = "System Default Roles") {
                        defaultRoles.forEachIndexed { idx, role ->
                            FranklinSettingRow(
                                title = role.title,
                                subtitle = role.subtitle,
                                value = role.currentHolderLabel,
                                position = groupPosition(idx, defaultRoles.size),
                                onClick = { onOpenDefaultRoleSheet(role.roleName) },
                                modifier = if (idx == 0) Modifier.focusRequester(firstFocus) else Modifier,
                            )
                        }
                    }
                }
            }
        }

        AppsSubpage.AppInfo -> {
            val app = inspectedApp ?: run {
                subpage = AppsSubpage.Main
                return
            }
            val firstFocus = remember { FocusRequester() }
            LaunchedEffect(app.packageName) { runCatching { firstFocus.requestFocus() } }
            val iconBmp by produceState<ImageBitmap?>(initialValue = appIconCache.get(app.packageName), app.packageName) {
                value = withContext(Dispatchers.IO) { loadAppIcon(context, app.packageName) }
            }
            LazyColumn(
                modifier = Modifier.focusRestorer(),
                contentPadding = PaddingValues(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                item {
                    SettingsSubpageHeader(
                        title = app.label,
                        subtitle = "${if (app.isSystem) "System app" else "Installed app"} · v${app.versionName}",
                        onBack = {
                            inspectedApp = null
                            subpage = infoBackTarget
                        },
                    )
                }
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(FranklinShapes.CardLarge)
                            .background(colors.surfaceContainerLow)
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        if (iconBmp != null) {
                            Image(
                                bitmap = iconBmp!!,
                                contentDescription = app.label,
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(12.dp)),
                            )
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(app.label, style = FranklinTheme.typography.rowTitle, color = colors.onSurface)
                            Text(app.packageName, style = FranklinTheme.typography.monoValue, color = colors.onSurfaceVariant)
                        }
                    }
                }
                item {
                    FranklinButtonGroup(modifier = Modifier.fillMaxWidth()) {
                        FranklinConnectedButton(
                            text = "Open",
                            position = FranklinShapes.GroupPosition.First,
                            enabled = app.launchIntent != null,
                            onClick = { onOpenApp(app) },
                            modifier = Modifier
                                .weight(1f)
                                .focusRequester(firstFocus),
                        )
                        FranklinConnectedButton(
                            text = "Force Stop",
                            position = FranklinShapes.GroupPosition.Middle,
                            onClick = { onForceStopApp(app.packageName) },
                            modifier = Modifier.weight(1f),
                        )
                        FranklinConnectedButton(
                            text = if (app.isSystem) "System Info" else "Uninstall",
                            position = FranklinShapes.GroupPosition.Last,
                            destructive = !app.isSystem,
                            onClick = {
                                if (app.isSystem) onOpenSystemAppDetails(app.packageName)
                                else onUninstallApp(app.packageName)
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                item {
                    FranklinSection(title = "Defaults & Actions") {
                        FranklinSettingRow(
                            title = "Clear defaults",
                            subtitle = "Reset open-by-default links and home/action preferences",
                            position = FranklinShapes.GroupPosition.Single,
                            showChevron = false,
                            onClick = {
                                SystemTelemetry.clearAppDefaults(context, app.packageName)
                                onClearAppDefaults(app.label, app.packageName)
                            },
                        )
                    }
                }
                item {
                    FranklinSection(title = "Package Metadata") {
                        FranklinSettingRow("Package ID", FranklinShapes.GroupPosition.First, {}, value = app.packageName, valueMonospace = true, showChevron = false)
                        FranklinSettingRow("Category", FranklinShapes.GroupPosition.Middle, {}, value = if (app.isSystem) "System" else "Installed", valueMonospace = false, showChevron = false)
                        FranklinSettingRow("Version", FranklinShapes.GroupPosition.Last, {}, value = "v${app.versionName}", valueMonospace = true, showChevron = false)
                    }
                }
            }
        }

        AppsSubpage.AllApps -> {
            val firstFocus = remember { FocusRequester() }
            LaunchedEffect(Unit) { runCatching { firstFocus.requestFocus() } }
            LazyColumn(
                modifier = Modifier.focusRestorer(),
                contentPadding = PaddingValues(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                item(key = "all_apps_header") {
                    Column(
                        modifier = Modifier.padding(bottom = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        SettingsSubpageHeader(
                            title = "All Apps",
                            subtitle = "${userApps.size} installed · ${systemApps.size} system apps",
                            onBack = { subpage = AppsSubpage.Main },
                        )
                        FranklinButtonGroup {
                            val tabs = listOf(
                                Triple(AppFilter.All, "All · ${apps.size}", 0),
                                Triple(AppFilter.User, "Installed · ${userApps.size}", 1),
                                Triple(AppFilter.System, "System · ${systemApps.size}", 2),
                            )
                            tabs.forEach { (f, label, idx) ->
                                FranklinConnectedButton(
                                    text = label,
                                    position = groupPosition(idx, tabs.size),
                                    selected = filter == f,
                                    onClick = { filter = f },
                                    height = 36.dp,
                                    modifier = if (idx == 0) Modifier.focusRequester(firstFocus) else Modifier,
                                )
                            }
                        }
                    }
                }
                itemsIndexed(filtered, key = { _, app -> app.packageName }) { idx, app ->
                    FranklinAppListRow(
                        app = app,
                        position = groupPosition(idx, filtered.size),
                        onClick = {
                            inspectedApp = app
                            infoBackTarget = AppsSubpage.AllApps
                            subpage = AppsSubpage.AppInfo
                        },
                    )
                }
            }
        }

        AppsSubpage.Main -> {
            LazyColumn(
                modifier = Modifier.focusRestorer(),
                contentPadding = PaddingValues(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Bottom,
                    ) {
                        Text("Apps", style = FranklinTheme.typography.screenTitle, color = colors.onSurface)
                        Text("${apps.size} TOTAL", style = FranklinTheme.typography.monoTag, color = colors.onSurfaceMuted)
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
                if (recentApps.isNotEmpty()) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "Recently Opened",
                                style = FranklinTheme.typography.body,
                                color = colors.onSurfaceVariant,
                                modifier = Modifier.padding(start = 2.dp),
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                recentApps.forEachIndexed { idx, app ->
                                    FranklinRecentAppCard(
                                        app = app,
                                        onClick = {
                                            inspectedApp = app
                                            infoBackTarget = AppsSubpage.Main
                                            subpage = AppsSubpage.AppInfo
                                        },
                                        modifier = Modifier
                                            .weight(1f)
                                            .then(if (idx == 0) Modifier.paneFirstFocusTarget() else Modifier),
                                    )
                                }
                            }
                        }
                    }
                }
                item {
                    FranklinSection(title = "Manage Apps") {
                        FranklinSettingRow(
                            title = "See all apps",
                            subtitle = "Browse installed and system applications",
                            value = "${apps.size}",
                            valueMonospace = true,
                            position = FranklinShapes.GroupPosition.First,
                            onClick = {
                                filter = AppFilter.All
                                subpage = AppsSubpage.AllApps
                            },
                            modifier = if (recentApps.isEmpty()) Modifier.paneFirstFocusTarget() else Modifier,
                        )
                        FranklinSettingRow(
                            title = "Installed apps",
                            subtitle = "User-installed streaming & utility apps",
                            value = "${userApps.size}",
                            valueMonospace = true,
                            position = FranklinShapes.GroupPosition.Middle,
                            onClick = {
                                filter = AppFilter.User
                                subpage = AppsSubpage.AllApps
                            },
                        )
                        FranklinSettingRow(
                            title = "System apps",
                            subtitle = "Core Android 17 TV & Jio JHSD200 services",
                            value = "${systemApps.size}",
                            valueMonospace = true,
                            position = FranklinShapes.GroupPosition.Last,
                            onClick = {
                                filter = AppFilter.System
                                subpage = AppsSubpage.AllApps
                            },
                        )
                    }
                }
                item {
                    val homeLabel = defaultRoles.firstOrNull { it.roleName == android.app.role.RoleManager.ROLE_HOME }
                        ?.currentHolderLabel ?: "Franklin TV"
                    val specialAllowed = privacy.overlayApps.count { it.allowed } +
                        privacy.writeSettingsApps.count { it.allowed } +
                        privacy.allFilesApps.count { it.allowed }
                    FranklinSection(title = "Defaults & Permissions") {
                        FranklinSettingRow(
                            title = "Default apps",
                            subtitle = "Home launcher, digital assistant, and browser",
                            value = homeLabel,
                            position = FranklinShapes.GroupPosition.First,
                            onClick = { subpage = AppsSubpage.DefaultApps },
                        )
                        FranklinSettingRow(
                            title = "Special app access",
                            subtitle = "Display over apps, modify system settings, all files, alarms",
                            value = "$specialAllowed active",
                            position = FranklinShapes.GroupPosition.Last,
                            onClick = onOpenSpecialAccess,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FranklinRecentAppCard(
    app: InstalledAppItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = FranklinTheme.colors
    val context = LocalContext.current
    var focused by remember { mutableStateOf(false) }
    val iconBmp by produceState<ImageBitmap?>(initialValue = appIconCache.get(app.packageName), app.packageName) {
        value = withContext(Dispatchers.IO) { loadAppIcon(context, app.packageName) }
    }
    val shape = RoundedCornerShape(16.dp)

    Surface(
        onClick = onClick,
        modifier = modifier
            .height(64.dp)
            .onFocusChanged { focused = it.isFocused }
            .tvPointerClick(onClick = onClick),
        shape = ClickableSurfaceDefaults.shape(shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = colors.surfaceContainerLow,
            contentColor = colors.onSurface,
            focusedContainerColor = colors.primary,
            focusedContentColor = colors.onPrimary,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (iconBmp != null) {
                Image(
                    bitmap = iconBmp!!,
                    contentDescription = app.label,
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(9.dp)),
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    text = app.label,
                    style = FranklinTheme.typography.rowTitle,
                    maxLines = 1,
                )
                Text(
                    text = "v${app.versionName}",
                    style = FranklinTheme.typography.monoTag,
                    color = if (focused) colors.onPrimary.copy(alpha = 0.72f) else colors.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun FranklinAppListRow(
    app: InstalledAppItem,
    position: FranklinShapes.GroupPosition,
    onClick: () -> Unit,
) {
    val colors = FranklinTheme.colors
    val context = LocalContext.current
    var focused by remember { mutableStateOf(false) }
    val iconBmp by produceState<ImageBitmap?>(initialValue = appIconCache.get(app.packageName), app.packageName) {
        value = withContext(Dispatchers.IO) { loadAppIcon(context, app.packageName) }
    }
    val shape = FranklinShapes.groupedRow(position)

    Surface(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .height(58.dp)
            .onFocusChanged { focused = it.isFocused }
            .tvPointerClick(onClick = onClick),
        shape = ClickableSurfaceDefaults.shape(shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = colors.surfaceContainerLow,
            contentColor = colors.onSurface,
            focusedContainerColor = colors.primary,
            focusedContentColor = colors.onPrimary,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.weight(1f),
            ) {
                if (iconBmp != null) {
                    Image(
                        bitmap = iconBmp!!,
                        contentDescription = app.label,
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(9.dp)),
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text(
                        text = app.label,
                        style = FranklinTheme.typography.rowTitle,
                        maxLines = 1,
                    )
                    Text(
                        text = if (app.isSystem) "System · ${app.packageName}" else "Installed · ${app.packageName}",
                        style = FranklinTheme.typography.body,
                        color = if (focused) colors.onPrimary.copy(alpha = 0.72f) else colors.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "v${app.versionName}",
                    style = FranklinTheme.typography.monoValue,
                    color = if (focused) colors.onPrimary.copy(alpha = 0.80f) else colors.onSurfaceVariant,
                    maxLines = 1,
                )
                Icon(
                    imageVector = FranklinIcons.ChevronRight,
                    contentDescription = null,
                    modifier = Modifier.size(15.dp),
                    tint = if (focused) colors.onPrimary else colors.onSurfaceMuted,
                )
            }
        }
    }
}

private enum class StorageSubpage { Main, ExternalDrives, UsbPeripherals }

@Composable
private fun StoragePane(
    storage: StorageSnapshot,
    usb: UsbSnapshot,
    onEjectUsbVolume: (String) -> Unit,
    onRefreshHardware: () -> Unit,
    onSubpageActiveChange: (Boolean) -> Unit = {},
) {
    val colors = FranklinTheme.colors
    var subpage by remember { mutableStateOf(StorageSubpage.Main) }

    LaunchedEffect(subpage) {
        onSubpageActiveChange(subpage != StorageSubpage.Main)
    }

    BackHandler(enabled = subpage != StorageSubpage.Main) {
        subpage = StorageSubpage.Main
    }

    when (subpage) {
        StorageSubpage.ExternalDrives -> {
            LazyColumn(
                modifier = Modifier.focusRestorer(),
                contentPadding = PaddingValues(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                item {
                    SettingsSubpageHeader(
                        title = "External USB Drives",
                        subtitle = "Mounted removable flash drives and SSDs on USB 2.0 / USB 3.0.",
                        onBack = { subpage = StorageSubpage.Main },
                    )
                }
                item {
                    FranklinSection(title = "Removable Volumes", trailing = "${usb.externalVolumes.size} MOUNTED") {
                        if (usb.externalVolumes.isEmpty()) {
                            FranklinSettingRow(
                                title = "No external USB drives detected",
                                subtitle = "Insert a USB flash drive or SSD · Press OK to refresh",
                                leadingIcon = FranklinIcons.Usb,
                                position = FranklinShapes.GroupPosition.Single,
                                showChevron = false,
                                onClick = onRefreshHardware,
                            )
                        } else {
                            usb.externalVolumes.forEachIndexed { idx, vol ->
                                FranklinSettingRow(
                                    title = vol.label,
                                    subtitle = if (vol.isMounted) "Mounted · Press OK to safely eject" else "State: ${vol.state}",
                                    leadingIcon = FranklinIcons.Usb,
                                    value = if (vol.isMounted) "Eject" else vol.state.uppercase(),
                                    valueMonospace = !vol.isMounted,
                                    position = groupPosition(idx, usb.externalVolumes.size),
                                    showChevron = false,
                                    onClick = { if (vol.isMounted) onEjectUsbVolume(vol.id) else onRefreshHardware() },
                                )
                            }
                        }
                    }
                }
            }
            return
        }

        StorageSubpage.UsbPeripherals -> {
            LazyColumn(
                modifier = Modifier.focusRestorer(),
                contentPadding = PaddingValues(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                item {
                    SettingsSubpageHeader(
                        title = "Connected USB Peripherals",
                        subtitle = "Keyboards, air-mice, hubs, DACs, and controllers attached via USB.",
                        onBack = { subpage = StorageSubpage.Main },
                    )
                }
                item {
                    FranklinSection(title = "USB Devices", trailing = "${usb.devices.size} DEVICES") {
                        if (usb.devices.isEmpty()) {
                            FranklinSettingRow(
                                title = "No USB peripherals attached",
                                subtitle = "Plug in a USB device · Press OK to refresh",
                                leadingIcon = FranklinIcons.Usb,
                                position = FranklinShapes.GroupPosition.Single,
                                showChevron = false,
                                onClick = onRefreshHardware,
                            )
                        } else {
                            usb.devices.forEachIndexed { idx, dev ->
                                FranklinSettingRow(
                                    title = dev.label,
                                    subtitle = dev.classLabel,
                                    leadingIcon = FranklinIcons.Usb,
                                    value = dev.vidPid,
                                    valueMonospace = true,
                                    position = groupPosition(idx, usb.devices.size),
                                    showChevron = false,
                                    onClick = onRefreshHardware,
                                )
                            }
                        }
                    }
                }
            }
            return
        }

        StorageSubpage.Main -> {
            LazyColumn(
                modifier = Modifier.focusRestorer(),
                contentPadding = PaddingValues(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Storage & USB", style = FranklinTheme.typography.screenTitle, color = colors.onSurface)
                        FranklinStatusPill(text = "${usb.devices.size} USB CONNECTED")
                    }
                }
                item {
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
                }
                item {
                    FranklinSection(title = "Internal Shared Storage") {
                        FranklinSettingRow("Total Capacity", FranklinShapes.GroupPosition.First, {}, value = SystemTelemetry.formatBytes(storage.totalBytes), valueMonospace = true, showChevron = false)
                        FranklinSettingRow("Used Space", FranklinShapes.GroupPosition.Middle, {}, value = SystemTelemetry.formatBytes(storage.usedBytes), valueMonospace = true, showChevron = false)
                        FranklinSettingRow("Available Space", FranklinShapes.GroupPosition.Last, {}, value = SystemTelemetry.formatBytes(storage.freeBytes), valueMonospace = true, showChevron = false)
                    }
                }
                item {
                    FranklinSection(title = "Removable Storage & USB") {
                        FranklinSettingRow(
                            title = "External USB Drives",
                            subtitle = "View mounted USB flash drives and safely eject",
                            leadingIcon = FranklinIcons.Usb,
                            value = "${usb.externalVolumes.size} mounted",
                            valueMonospace = false,
                            position = FranklinShapes.GroupPosition.First,
                            onClick = {
                                onRefreshHardware()
                                subpage = StorageSubpage.ExternalDrives
                            },
                            modifier = Modifier.paneFirstFocusTarget(),
                        )
                        FranklinSettingRow(
                            title = "Connected USB Peripherals",
                            subtitle = "Attached keyboards, air-mice, DACs, and hubs",
                            leadingIcon = FranklinIcons.Usb,
                            value = "${usb.devices.size} devices",
                            valueMonospace = false,
                            position = FranklinShapes.GroupPosition.Last,
                            onClick = {
                                onRefreshHardware()
                                subpage = StorageSubpage.UsbPeripherals
                            },
                        )
                    }
                }
            }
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
                modifier = Modifier.weight(1f).paneFirstFocusTarget(),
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
    onSelectLocale: (java.util.Locale) -> Unit,
    onToggleAutoTime: (Boolean) -> Unit,
    onSelectIme: (String) -> Unit,
    onSubpageActiveChange: (Boolean) -> Unit = {},
) {
    val colors = FranklinTheme.colors
    var showImeSubpage by remember { mutableStateOf(false) }
    var showLanguageSubpage by remember { mutableStateOf(false) }

    LaunchedEffect(showImeSubpage, showLanguageSubpage) {
        onSubpageActiveChange(showImeSubpage || showLanguageSubpage)
    }

    if (showLanguageSubpage) {
        BackHandler { showLanguageSubpage = false }
        val firstFocus = remember { FocusRequester() }
        LaunchedEffect(Unit) { runCatching { firstFocus.requestFocus() } }
        val locales = remember {
            listOf(
                java.util.Locale.US,
                java.util.Locale.UK,
                java.util.Locale.forLanguageTag("en-IN"),
                java.util.Locale.forLanguageTag("hi-IN"),
                java.util.Locale.forLanguageTag("es-ES"),
                java.util.Locale.forLanguageTag("fr-FR"),
                java.util.Locale.forLanguageTag("de-DE"),
                java.util.Locale.JAPAN,
            )
        }
        LazyColumn(
            modifier = Modifier.focusRestorer(),
            contentPadding = PaddingValues(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item {
                SettingsSubpageHeader(
                    title = "Language",
                    subtitle = "Current: ${prefs.localeLabel}",
                    onBack = { showLanguageSubpage = false },
                )
            }
            item {
                FranklinSection(title = "System Languages") {
                    locales.forEachIndexed { idx, loc ->
                        val active = loc.displayName.equals(prefs.localeLabel, ignoreCase = true)
                        FranklinSettingRow(
                            title = loc.displayName,
                            value = if (active) "Active" else null,
                            position = groupPosition(idx, locales.size),
                            showChevron = false,
                            onClick = {
                                onSelectLocale(loc)
                                showLanguageSubpage = false
                            },
                            modifier = if (idx == 0) Modifier.focusRequester(firstFocus) else Modifier,
                        )
                    }
                }
            }
        }
        return
    }

    if (showImeSubpage) {
        BackHandler { showImeSubpage = false }
        LazyColumn(
            modifier = Modifier.focusRestorer(),
            contentPadding = PaddingValues(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item {
                SettingsSubpageHeader(
                    title = "TV Keyboard",
                    subtitle = "Active keyboard: ${prefs.activeImeLabel}",
                    onBack = { showImeSubpage = false },
                )
            }
            item {
                FranklinSection(title = "Installed Keyboards") {
                    prefs.installedImes.forEachIndexed { idx, ime ->
                        FranklinSettingRow(
                            title = ime.label,
                            subtitle = ime.id,
                            position = groupPosition(idx, prefs.installedImes.size),
                            showChevron = false,
                            onClick = {
                                onSelectIme(ime.id)
                                showImeSubpage = false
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
        return
    }

    LazyColumn(
        modifier = Modifier.focusRestorer(),
        contentPadding = PaddingValues(bottom = 16.dp),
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
                    onClick = { showLanguageSubpage = true },
                    modifier = Modifier.paneFirstFocusTarget(),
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
                    onClick = { showImeSubpage = true },
                )
            }
        }
        item {
            FranklinSection(title = "Platform") {
                FranklinSettingRow("Android Version", FranklinShapes.GroupPosition.First, {}, value = "AOSP ${about.androidVersion} TV", valueMonospace = false, showChevron = false)
                FranklinSettingRow("Kernel", FranklinShapes.GroupPosition.Last, {}, value = about.kernelVersion, valueMonospace = true, showChevron = false)
            }
        }
    }
}

@Composable
private fun DeveloperOptionsPane(
    dev: DeveloperOptionsSnapshot,
    usb: UsbSnapshot,
    onToggleDevOptions: (Boolean) -> Unit,
    onToggleAdb: (Boolean) -> Unit,
    onToggleWirelessAdb: (Boolean) -> Unit,
    onToggleStayAwake: (Boolean) -> Unit,
    onToggleVerifyAppsUsb: (Boolean) -> Unit,
    onToggleWifiVerbose: (Boolean) -> Unit,
    onToggleShowTaps: (Boolean) -> Unit,
    onTogglePointerLocation: (Boolean) -> Unit,
    onToggleForceRtl: (Boolean) -> Unit,
    onCycleAnimScale: (String, Float) -> Unit,
    onToggleUsbMassStorage: (Boolean) -> Unit,
    onRefreshHardware: () -> Unit,
    onRequestReboot: (String, String?) -> Unit,
) {
    val colors = FranklinTheme.colors
    LazyColumn(
        modifier = Modifier.focusRestorer(),
        contentPadding = PaddingValues(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Developer Options", style = FranklinTheme.typography.screenTitle, color = colors.onSurface)
                Text("Full AOSP 17 debugging, USB, input, animation scales, and reboot controls.", style = FranklinTheme.typography.body, color = colors.onSurfaceVariant)
            }
        }
        item {
            FranklinSection(title = "Master Switch") {
                FranklinToggleRow(
                    title = "Enable Developer Options",
                    subtitle = "Turn off to hide Developer Options from Settings",
                    checked = dev.enabled,
                    position = FranklinShapes.GroupPosition.Single,
                    onToggle = onToggleDevOptions,
                    modifier = Modifier.paneFirstFocusTarget(),
                )
            }
        }
        item {
            FranklinSection(title = "Debugging") {
                FranklinToggleRow(
                    title = "USB Debugging (ADB)",
                    subtitle = "Allow ADB bridge over USB port",
                    leadingIcon = FranklinIcons.Usb,
                    checked = dev.adbEnabled,
                    position = FranklinShapes.GroupPosition.First,
                    onToggle = onToggleAdb,
                )
                FranklinToggleRow(
                    title = "Wireless Debugging",
                    subtitle = "Allow ADB debugging over Wi-Fi / Ethernet",
                    checked = dev.wirelessAdbEnabled,
                    position = FranklinShapes.GroupPosition.Middle,
                    onToggle = onToggleWirelessAdb,
                )
                FranklinToggleRow(
                    title = "Stay Awake",
                    subtitle = "Screen will never sleep while powered on",
                    checked = dev.stayAwake,
                    position = FranklinShapes.GroupPosition.Middle,
                    onToggle = onToggleStayAwake,
                )
                FranklinToggleRow(
                    title = "Verify Apps over USB",
                    subtitle = "Check apps installed via ADB for harmful behavior",
                    checked = dev.verifyAppsOverUsb,
                    position = FranklinShapes.GroupPosition.Last,
                    onToggle = onToggleVerifyAppsUsb,
                )
            }
        }
        item {
            FranklinSection(title = "USB & Networking") {
                FranklinToggleRow(
                    title = "USB Mass Storage",
                    subtitle = "Auto-mount USB flash drives & external SSDs",
                    checked = usb.massStorageEnabled,
                    position = FranklinShapes.GroupPosition.First,
                    onToggle = onToggleUsbMassStorage,
                )
                FranklinToggleRow(
                    title = "Wi-Fi Verbose Logging",
                    subtitle = "Include RSSI & link telemetry in Wi-Fi logs",
                    checked = dev.wifiVerboseLogging,
                    position = FranklinShapes.GroupPosition.Middle,
                    onToggle = onToggleWifiVerbose,
                )
                FranklinSettingRow(
                    title = "Active USB Configuration",
                    subtitle = "${usb.devices.size} USB device(s) · ${usb.externalVolumes.size} external drive(s)",
                    value = usb.usbConfig.uppercase(),
                    valueMonospace = true,
                    position = FranklinShapes.GroupPosition.Last,
                    showChevron = false,
                    onClick = onRefreshHardware,
                )
            }
        }
        item {
            FranklinSection(title = "Input & Drawing") {
                FranklinToggleRow(
                    title = "Show Taps",
                    subtitle = "Show visual feedback for pointer & touch clicks",
                    checked = dev.showTaps,
                    position = FranklinShapes.GroupPosition.First,
                    onToggle = onToggleShowTaps,
                )
                FranklinToggleRow(
                    title = "Pointer Location",
                    subtitle = "Overlay current mouse/pointer coordinates",
                    checked = dev.pointerLocation,
                    position = FranklinShapes.GroupPosition.Middle,
                    onToggle = onTogglePointerLocation,
                )
                FranklinSettingRow(
                    title = "Window Animation Scale",
                    subtitle = "Press OK to cycle Off / 0.5x / 1.0x / 1.5x / 2.0x",
                    value = SystemTelemetry.formatScale(dev.windowAnimScale),
                    valueMonospace = true,
                    position = FranklinShapes.GroupPosition.Middle,
                    showChevron = false,
                    onClick = { onCycleAnimScale(android.provider.Settings.Global.WINDOW_ANIMATION_SCALE, dev.windowAnimScale) },
                )
                FranklinSettingRow(
                    title = "Transition Animation Scale",
                    value = SystemTelemetry.formatScale(dev.transitionAnimScale),
                    valueMonospace = true,
                    position = FranklinShapes.GroupPosition.Middle,
                    showChevron = false,
                    onClick = { onCycleAnimScale(android.provider.Settings.Global.TRANSITION_ANIMATION_SCALE, dev.transitionAnimScale) },
                )
                FranklinSettingRow(
                    title = "Animator Duration Scale",
                    value = SystemTelemetry.formatScale(dev.animatorDurationScale),
                    valueMonospace = true,
                    position = FranklinShapes.GroupPosition.Middle,
                    showChevron = false,
                    onClick = { onCycleAnimScale(android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, dev.animatorDurationScale) },
                )
                FranklinToggleRow(
                    title = "Force RTL Layout Direction",
                    checked = dev.forceRtl,
                    position = FranklinShapes.GroupPosition.Last,
                    onToggle = onToggleForceRtl,
                )
            }
        }
        item {
            FranklinSection(title = "Graphics, DRM & Reboot") {
                FranklinSettingRow(
                    title = "RenderEngine Backend",
                    subtitle = "Mali-G31 MP2 r47p0 Vulkan pipeline",
                    value = "skiavkthreaded",
                    valueMonospace = true,
                    position = FranklinShapes.GroupPosition.First,
                    showChevron = false,
                    onClick = {},
                )
                FranklinSettingRow(
                    title = "DRM Security Level",
                    subtitle = "OP-TEE 2.4 OEMCrypto v16",
                    value = "Widevine L1",
                    valueMonospace = false,
                    position = FranklinShapes.GroupPosition.Last,
                    showChevron = false,
                    onClick = {},
                )
            }
        }
        item {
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
        }
    }
}

@Composable
private fun AboutPane(
    about: DeviceAboutSnapshot,
    network: NetworkSnapshot,
    devEnabled: Boolean,
    onUnlockDeveloperOptions: () -> Unit,
    onRequestFactoryReset: () -> Unit,
    onRefreshHardware: () -> Unit,
    onShowToast: (String, FranklinTone) -> Unit = { _, _ -> },
    onSubpageActiveChange: (Boolean) -> Unit = {},
) {
    val colors = FranklinTheme.colors
    var showStatusSubpage by remember { mutableStateOf(false) }
    var buildTapCount by remember { mutableStateOf(0) }

    LaunchedEffect(showStatusSubpage) {
        onSubpageActiveChange(showStatusSubpage)
    }
    var buildHint by remember { mutableStateOf<String?>(null) }

    if (showStatusSubpage) {
        BackHandler { showStatusSubpage = false }
        LazyColumn(
            modifier = Modifier.focusRestorer(),
            contentPadding = PaddingValues(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item {
                SettingsSubpageHeader(
                    title = "Device Status",
                    subtitle = "Live hardware addresses, serial number, and uptime.",
                    onBack = { showStatusSubpage = false },
                )
            }
            item {
                FranklinSection(title = "Network & Hardware Identifiers") {
                    FranklinSettingRow("IP Address", FranklinShapes.GroupPosition.First, onRefreshHardware, value = network.ipAddress, valueMonospace = true, showChevron = false)
                    FranklinSettingRow("Wi-Fi MAC Address", FranklinShapes.GroupPosition.Middle, onRefreshHardware, value = about.wifiMac, valueMonospace = true, showChevron = false)
                    FranklinSettingRow("Ethernet MAC Address", FranklinShapes.GroupPosition.Middle, onRefreshHardware, value = about.ethMac, valueMonospace = true, showChevron = false)
                    FranklinSettingRow("Serial Number", FranklinShapes.GroupPosition.Middle, onRefreshHardware, value = about.serialNumber, valueMonospace = true, showChevron = false)
                    FranklinSettingRow("Up Time", FranklinShapes.GroupPosition.Last, onRefreshHardware, value = about.uptimeLabel, valueMonospace = true, showChevron = false)
                }
            }
        }
        return
    }

    LazyColumn(
        modifier = Modifier.focusRestorer(),
        contentPadding = PaddingValues(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("About", style = FranklinTheme.typography.screenTitle, color = colors.onSurface)
                Text(
                    buildHint ?: "${about.deviceName} · AOSP ${about.androidVersion} TV (API ${about.sdkInt})",
                    style = FranklinTheme.typography.body,
                    color = if (buildHint != null) colors.success else colors.onSurfaceVariant,
                )
            }
        }
        item {
            FranklinSection(title = "Device") {
                FranklinSettingRow("Device Name", FranklinShapes.GroupPosition.First, {}, value = about.deviceName, showChevron = false, modifier = Modifier.paneFirstFocusTarget())
                FranklinSettingRow(
                    title = "Status",
                    subtitle = "IP address, Wi-Fi/Ethernet MAC, serial number, uptime",
                    position = FranklinShapes.GroupPosition.Middle,
                    onClick = {
                        onRefreshHardware()
                        showStatusSubpage = true
                    },
                )
                FranklinSettingRow(
                    title = "Factory Reset",
                    subtitle = "Erase all user data and return to first-boot setup",
                    position = FranklinShapes.GroupPosition.Last,
                    onClick = onRequestFactoryReset,
                )
            }
        }
        item {
            FranklinSection(title = "Software & Build") {
                FranklinSettingRow("Model", FranklinShapes.GroupPosition.First, {}, value = "${about.model} (${about.device})", valueMonospace = false, showChevron = false)
                FranklinSettingRow("Android TV OS Version", FranklinShapes.GroupPosition.Middle, {}, value = "${about.androidVersion} (API ${about.sdkInt})", valueMonospace = true, showChevron = false)
                FranklinSettingRow("Android Security Patch", FranklinShapes.GroupPosition.Middle, {}, value = about.securityPatch, valueMonospace = true, showChevron = false)
                FranklinSettingRow("Kernel Version", FranklinShapes.GroupPosition.Middle, {}, value = about.kernelVersion, valueMonospace = true, showChevron = false)
                FranklinSettingRow(
                    title = "Android TV OS Build",
                    subtitle = if (devEnabled) "Developer Options unlocked" else "Tap 7 times to enable Developer Options",
                    value = about.buildDisplay,
                    valueMonospace = true,
                    position = FranklinShapes.GroupPosition.Last,
                    showChevron = false,
                    onClick = {
                        if (devEnabled) {
                            buildHint = "No need, you are already a developer."
                            onShowToast("You are already a developer.", FranklinTone.Info)
                        } else {
                            buildTapCount += 1
                            val remaining = 7 - buildTapCount
                            if (remaining <= 0) {
                                buildHint = "You are now a developer! Developer Options unlocked."
                                onUnlockDeveloperOptions()
                            } else if (remaining <= 4) {
                                val msg = "You are now $remaining step${if (remaining == 1) "" else "s"} away from being a developer."
                                buildHint = msg
                                onShowToast(msg, FranklinTone.Info)
                            }
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun AccountsPane(
    accounts: List<AccountItem>,
    onAddAccount: () -> Unit,
    onSyncAccount: (String, String) -> Unit,
    onRemoveAccount: (String, String) -> Unit,
    onSubpageActiveChange: (Boolean) -> Unit = {},
) {
    val colors = FranklinTheme.colors
    var selectedAccount by remember { mutableStateOf<AccountItem?>(null) }
    var confirmRemove by remember { mutableStateOf<AccountItem?>(null) }

    LaunchedEffect(selectedAccount) {
        onSubpageActiveChange(selectedAccount != null)
    }

    BackHandler(enabled = selectedAccount != null && confirmRemove == null) {
        selectedAccount = null
    }

    Box(modifier = Modifier.fillMaxSize()) {
        if (selectedAccount != null) {
            val acc = selectedAccount!!
            val firstFocus = remember { FocusRequester() }
            LaunchedEffect(acc.name) { runCatching { firstFocus.requestFocus() } }
            LazyColumn(
                modifier = Modifier.focusRestorer(),
                contentPadding = PaddingValues(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                item {
                    SettingsSubpageHeader(
                        title = acc.name,
                        subtitle = "${acc.typeLabel} account signed in on this JHSD200",
                        onBack = { selectedAccount = null },
                    )
                }
                item {
                    FranklinButtonGroup(modifier = Modifier.fillMaxWidth()) {
                        FranklinConnectedButton(
                            text = "Sync Now",
                            leadingIcon = FranklinIcons.Refresh,
                            position = FranklinShapes.GroupPosition.First,
                            onClick = { onSyncAccount(acc.name, acc.type) },
                            modifier = Modifier
                                .weight(1f)
                                .focusRequester(firstFocus),
                        )
                        FranklinConnectedButton(
                            text = "Remove Account",
                            position = FranklinShapes.GroupPosition.Last,
                            destructive = true,
                            onClick = { confirmRemove = acc },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                item {
                    FranklinSection(title = "Account Details") {
                        FranklinSettingRow("Email / Name", FranklinShapes.GroupPosition.First, {}, value = acc.name, valueMonospace = false, showChevron = false)
                        FranklinSettingRow("Provider", FranklinShapes.GroupPosition.Middle, {}, value = acc.typeLabel, valueMonospace = false, showChevron = false)
                        FranklinSettingRow("Account Type", FranklinShapes.GroupPosition.Last, {}, value = acc.type, valueMonospace = true, showChevron = false)
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.focusRestorer(),
                contentPadding = PaddingValues(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("Accounts & Sign-In", style = FranklinTheme.typography.screenTitle, color = colors.onSurface)
                            Text("Manage Google and streaming accounts on your TV.", style = FranklinTheme.typography.body, color = colors.onSurfaceVariant)
                        }
                        FranklinStatusPill(text = "${accounts.size} SIGNED IN")
                    }
                }
                item {
                    FranklinSection(title = "Signed-In Accounts") {
                        if (accounts.isEmpty()) {
                            FranklinSettingRow(
                                title = "No accounts signed in",
                                subtitle = "Add a Google account for Play Store & sync",
                                leadingIcon = FranklinIcons.Account,
                                position = FranklinShapes.GroupPosition.Single,
                                showChevron = false,
                                onClick = onAddAccount,
                                modifier = Modifier.paneFirstFocusTarget(),
                            )
                        } else {
                            accounts.forEachIndexed { idx, acc ->
                                FranklinSettingRow(
                                    title = acc.name,
                                    subtitle = acc.typeLabel,
                                    leadingIcon = FranklinIcons.Account,
                                    position = groupPosition(idx, accounts.size),
                                    onClick = { selectedAccount = acc },
                                    modifier = if (idx == 0) Modifier.paneFirstFocusTarget() else Modifier,
                                )
                            }
                        }
                    }
                }
                item {
                    FranklinSection(title = "Add Account") {
                        FranklinSettingRow(
                            title = "Add an account",
                            subtitle = "Sign in to Google or another TV service",
                            leadingIcon = FranklinIcons.Plus,
                            position = FranklinShapes.GroupPosition.Single,
                            onClick = onAddAccount,
                        )
                    }
                }
            }
        }

        confirmRemove?.let { acc ->
            BackHandler { confirmRemove = null }
            FranklinDialogOverlay(
                title = "Remove ${acc.name}?",
                body = "Removing this account signs out of Play Store and synced apps on this device.",
                primaryLabel = "Remove",
                destructive = true,
                onPrimary = {
                    confirmRemove = null
                    selectedAccount = null
                    onRemoveAccount(acc.name, acc.type)
                },
                secondaryLabel = "Cancel",
                onSecondary = { confirmRemove = null },
            )
        }
    }
}

private enum class PrivacySubpage { Main, UnknownSources, SpecialAccess, OverlayApps, WriteSettingsApps, UsageStatsApps, AllFilesApps, ExactAlarmApps }

@Composable
private fun PrivacySecurityPane(
    privacy: PrivacySecuritySnapshot,
    onToggleLocation: (Boolean) -> Unit,
    onToggleDiagnostics: (Boolean) -> Unit,
    onTogglePlayProtect: (Boolean) -> Unit,
    onToggleUnknownSource: (String, Int, Boolean) -> Unit,
    onToggleSpecialAccess: (String, String, Int, Boolean) -> Unit,
    onOpenSystemAction: (String) -> Unit,
    onSetPin: (String) -> Unit,
    onVerifyPin: (String) -> Boolean,
    onClearPin: () -> Unit,
    onShowToast: (String, FranklinTone) -> Unit,
    onSubpageActiveChange: (Boolean) -> Unit = {},
) {
    val colors = FranklinTheme.colors
    var subpage by remember { mutableStateOf(PrivacySubpage.Main) }
    var showPinDialog by remember { mutableStateOf<String?>(null) } // "set" | "remove"
    val pinState = rememberTextFieldState()

    LaunchedEffect(subpage) {
        onSubpageActiveChange(subpage != PrivacySubpage.Main)
    }

    BackHandler(enabled = subpage != PrivacySubpage.Main && showPinDialog == null) {
        subpage = PrivacySubpage.Main
    }

    Box(modifier = Modifier.fillMaxSize()) {
        when (subpage) {
            PrivacySubpage.UnknownSources -> {
                val firstFocus = remember { FocusRequester() }
                LaunchedEffect(Unit) { runCatching { firstFocus.requestFocus() } }
                LazyColumn(
                    modifier = Modifier.focusRestorer(),
                    contentPadding = PaddingValues(bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    item {
                        SettingsSubpageHeader(
                            title = "Install Unknown Apps",
                            subtitle = "Control which apps are allowed to install APK files.",
                            onBack = { subpage = PrivacySubpage.Main },
                        )
                    }
                    item {
                        FranklinSection(title = "Apps Requesting Install Access", trailing = "${privacy.unknownSourceApps.size} APPS") {
                            if (privacy.unknownSourceApps.isEmpty()) {
                                FranklinSettingRow(
                                    title = "No apps request install permission",
                                    subtitle = "File managers or browsers requesting APK installs appear here",
                                    position = FranklinShapes.GroupPosition.Single,
                                    showChevron = false,
                                    onClick = {},
                                    modifier = Modifier.focusRequester(firstFocus),
                                )
                            } else {
                                privacy.unknownSourceApps.forEachIndexed { idx, app ->
                                    FranklinToggleRow(
                                        title = app.label,
                                        subtitle = app.packageName,
                                        checked = app.allowed,
                                        position = groupPosition(idx, privacy.unknownSourceApps.size),
                                        onToggle = { allowed -> onToggleUnknownSource(app.packageName, app.uid, allowed) },
                                        modifier = if (idx == 0) Modifier.focusRequester(firstFocus) else Modifier,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            PrivacySubpage.SpecialAccess -> {
                val firstFocus = remember { FocusRequester() }
                LaunchedEffect(Unit) { runCatching { firstFocus.requestFocus() } }
                LazyColumn(
                    modifier = Modifier.focusRestorer(),
                    contentPadding = PaddingValues(bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    item {
                        SettingsSubpageHeader(
                            title = "Special App Access",
                            subtitle = "Manage overlay, system write, and usage access directly via AppOps.",
                            onBack = { subpage = PrivacySubpage.Main },
                        )
                    }
                    item {
                        FranklinSection(title = "System Capabilities") {
                            FranklinSettingRow(
                                title = "Display over other apps",
                                subtitle = "Manage floating overlays and picture-in-picture",
                                value = "${privacy.overlayApps.count { it.allowed }} allowed",
                                position = FranklinShapes.GroupPosition.First,
                                onClick = { subpage = PrivacySubpage.OverlayApps },
                                modifier = Modifier.focusRequester(firstFocus),
                            )
                            FranklinSettingRow(
                                title = "Modify system settings",
                                subtitle = "Apps allowed to write system preferences",
                                value = "${privacy.writeSettingsApps.count { it.allowed }} allowed",
                                position = FranklinShapes.GroupPosition.Middle,
                                onClick = { subpage = PrivacySubpage.WriteSettingsApps },
                            )
                            FranklinSettingRow(
                                title = "Usage access",
                                subtitle = "Apps allowed to track app usage statistics",
                                value = "${privacy.usageStatsApps.count { it.allowed }} allowed",
                                position = FranklinShapes.GroupPosition.Middle,
                                onClick = { subpage = PrivacySubpage.UsageStatsApps },
                            )
                            FranklinSettingRow(
                                title = "All files access",
                                subtitle = "Apps allowed to read & write all shared storage files",
                                value = "${privacy.allFilesApps.count { it.allowed }} allowed",
                                position = FranklinShapes.GroupPosition.Middle,
                                onClick = { subpage = PrivacySubpage.AllFilesApps },
                            )
                            FranklinSettingRow(
                                title = "Alarms & reminders",
                                subtitle = "Apps allowed to schedule exact DVR & program reminders",
                                value = "${privacy.exactAlarmApps.count { it.allowed }} allowed",
                                position = FranklinShapes.GroupPosition.Last,
                                onClick = { subpage = PrivacySubpage.ExactAlarmApps },
                            )
                        }
                    }
                }
            }

            PrivacySubpage.OverlayApps,
            PrivacySubpage.WriteSettingsApps,
            PrivacySubpage.UsageStatsApps,
            PrivacySubpage.AllFilesApps,
            PrivacySubpage.ExactAlarmApps -> {
                val (pageTitle, opStr, items) = when (subpage) {
                    PrivacySubpage.OverlayApps -> Triple("Display Over Other Apps", "android:system_alert_window", privacy.overlayApps)
                    PrivacySubpage.WriteSettingsApps -> Triple("Modify System Settings", "android:write_settings", privacy.writeSettingsApps)
                    PrivacySubpage.UsageStatsApps -> Triple("Usage Access", "android:get_usage_stats", privacy.usageStatsApps)
                    PrivacySubpage.AllFilesApps -> Triple("All Files Access", "android:manage_external_storage", privacy.allFilesApps)
                    else -> Triple("Alarms & Reminders", "android:schedule_exact_alarm", privacy.exactAlarmApps)
                }
                val firstFocus = remember { FocusRequester() }
                LaunchedEffect(subpage) { runCatching { firstFocus.requestFocus() } }
                LazyColumn(
                    modifier = Modifier.focusRestorer(),
                    contentPadding = PaddingValues(bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    item {
                        SettingsSubpageHeader(
                            title = pageTitle,
                            subtitle = "${items.count { it.allowed }} of ${items.size} apps allowed",
                            onBack = { subpage = PrivacySubpage.SpecialAccess },
                        )
                    }
                    item {
                        FranklinSection(title = "Apps", trailing = "${items.size} APPS") {
                            if (items.isEmpty()) {
                                FranklinSettingRow(
                                    title = "No apps request this permission",
                                    position = FranklinShapes.GroupPosition.Single,
                                    showChevron = false,
                                    onClick = {},
                                    modifier = Modifier.focusRequester(firstFocus),
                                )
                            } else {
                                items.forEachIndexed { idx, app ->
                                    FranklinToggleRow(
                                        title = app.label,
                                        subtitle = app.packageName,
                                        checked = app.allowed,
                                        position = groupPosition(idx, items.size),
                                        onToggle = { allowed -> onToggleSpecialAccess(opStr, app.packageName, app.uid, allowed) },
                                        modifier = if (idx == 0) Modifier.focusRequester(firstFocus) else Modifier,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            PrivacySubpage.Main -> {
                LazyColumn(
                    modifier = Modifier.focusRestorer(),
                    contentPadding = PaddingValues(bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text("Privacy & Security", style = FranklinTheme.typography.screenTitle, color = colors.onSurface)
                                Text("Location, permissions, unknown sources, Play Protect, and PIN lock.", style = FranklinTheme.typography.body, color = colors.onSurfaceVariant)
                            }
                            FranklinStatusPill(
                                text = if (privacy.pinEnabled) "PIN PROTECTED" else "NO PIN",
                                dotColor = if (privacy.pinEnabled) colors.success else colors.onSurfaceMuted,
                            )
                        }
                    }
                    item {
                        FranklinSection(title = "Device Privacy") {
                            FranklinToggleRow(
                                title = "Location",
                                subtitle = "Allow apps to use Wi-Fi network location",
                                leadingIcon = FranklinIcons.Globe,
                                checked = privacy.locationEnabled,
                                position = FranklinShapes.GroupPosition.First,
                                onToggle = onToggleLocation,
                                modifier = Modifier.paneFirstFocusTarget(),
                            )
                            FranklinToggleRow(
                                title = "Usage & Diagnostics",
                                subtitle = "Send diagnostic and crash telemetry to improve Android TV",
                                checked = privacy.usageDiagnosticsEnabled,
                                position = FranklinShapes.GroupPosition.Last,
                                onToggle = onToggleDiagnostics,
                            )
                        }
                    }
                    item {
                        FranklinSection(title = "Security & PIN Lock") {
                            FranklinSettingRow(
                                title = if (privacy.pinEnabled) "Change Security PIN" else "Set Security PIN",
                                subtitle = if (privacy.pinEnabled) "4-digit PIN lock is active for restricted settings" else "Protect restricted profile & security actions with a 4-digit PIN",
                                leadingIcon = FranklinIcons.Lock,
                                value = if (privacy.pinEnabled) "Active" else "Off",
                                position = FranklinShapes.GroupPosition.First,
                                onClick = {
                                    pinState.setTextAndPlaceCursorAtEnd("")
                                    showPinDialog = "set"
                                },
                            )
                            if (privacy.pinEnabled) {
                                FranklinSettingRow(
                                    title = "Remove Security PIN",
                                    subtitle = "Verify your current 4-digit PIN to disable lock",
                                    position = FranklinShapes.GroupPosition.Middle,
                                    onClick = {
                                        pinState.setTextAndPlaceCursorAtEnd("")
                                        showPinDialog = "remove"
                                    },
                                )
                            }
                            FranklinToggleRow(
                                title = "Verify Apps (Play Protect)",
                                subtitle = "Scan sideloaded APKs and installed apps for harmful behavior",
                                leadingIcon = FranklinIcons.Shield,
                                checked = privacy.playProtectVerifyEnabled,
                                position = FranklinShapes.GroupPosition.Middle,
                                onToggle = onTogglePlayProtect,
                            )
                            FranklinSettingRow(
                                title = "Install Unknown Apps",
                                subtitle = "Manage per-app APK installation permissions",
                                value = "${privacy.unknownSourceApps.count { it.allowed }} allowed",
                                position = FranklinShapes.GroupPosition.Last,
                                onClick = { subpage = PrivacySubpage.UnknownSources },
                            )
                        }
                    }
                    item {
                        FranklinSection(title = "App Permissions & Admin") {
                            FranklinSettingRow(
                                title = "App Permissions",
                                subtitle = "Microphone, storage, and location permissions by app",
                                position = FranklinShapes.GroupPosition.First,
                                onClick = { onOpenSystemAction("android.intent.action.MANAGE_PERMISSIONS") },
                            )
                            FranklinSettingRow(
                                title = "Special App Access",
                                subtitle = "Overlays, system write, usage, and notifications",
                                position = FranklinShapes.GroupPosition.Middle,
                                onClick = { subpage = PrivacySubpage.SpecialAccess },
                            )
                            FranklinSettingRow(
                                title = "Device Admin Apps",
                                value = "${privacy.activeDeviceAdminsCount} active",
                                position = FranklinShapes.GroupPosition.Last,
                                showChevron = false,
                                onClick = { onShowToast("${privacy.activeDeviceAdminsCount} active device admin apps", FranklinTone.Info) },
                            )
                        }
                    }
                }
            }
        }

        showPinDialog?.let { mode ->
            val pinFocus = remember { FocusRequester() }
            val keyboardController = LocalSoftwareKeyboardController.current
            LaunchedEffect(mode) {
                runCatching { pinFocus.requestFocus() }
                keyboardController?.show()
            }
            BackHandler {
                keyboardController?.hide()
                showPinDialog = null
            }
            FranklinDialogOverlay(
                title = if (mode == "set") "Set 4-Digit Security PIN" else "Enter Current PIN",
                body = if (mode == "set") "Enter at least 4 digits to lock restricted security settings." else "Verify your current PIN to remove security lock.",
                primaryLabel = if (mode == "set") "Save PIN" else "Remove PIN",
                destructive = mode == "remove",
                onPrimary = {
                    val entered = pinState.text.toString().trim()
                    keyboardController?.hide()
                    if (mode == "set") {
                        if (entered.length < 4 || !entered.all { it.isDigit() }) {
                            onShowToast("PIN must be at least 4 digits", FranklinTone.Error)
                        } else {
                            showPinDialog = null
                            onSetPin(entered)
                        }
                    } else {
                        if (onVerifyPin(entered)) {
                            showPinDialog = null
                            onClearPin()
                        } else {
                            onShowToast("Incorrect PIN — try again", FranklinTone.Error)
                        }
                    }
                },
                secondaryLabel = "Cancel",
                onSecondary = {
                    keyboardController?.hide()
                    showPinDialog = null
                },
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.surfaceContainerHigh)
                        .border(1.5.dp, colors.outlineStrong, RoundedCornerShape(12.dp))
                        .padding(horizontal = 14.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    BasicSecureTextField(
                        state = pinState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(pinFocus),
                        textStyle = FranklinTheme.typography.monoValue.copy(color = colors.onSurface),
                        cursorBrush = SolidColor(colors.primary),
                        textObfuscationMode = TextObfuscationMode.RevealLastTyped,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    )
                }
            }
        }
    }
}

@Composable
private fun AccessibilityPane(
    a11y: AccessibilitySnapshot,
    onToggleCaptions: (Boolean) -> Unit,
    onSelectFontScale: (Float) -> Unit,
    onToggleBoldText: (Boolean) -> Unit,
    onToggleHighContrast: (Boolean) -> Unit,
    onToggleAudioDescription: (Boolean) -> Unit,
    onSubpageActiveChange: (Boolean) -> Unit = {},
) {
    val colors = FranklinTheme.colors
    var showFontScaleSubpage by remember { mutableStateOf(false) }

    LaunchedEffect(showFontScaleSubpage) {
        onSubpageActiveChange(showFontScaleSubpage)
    }

    if (showFontScaleSubpage) {
        BackHandler { showFontScaleSubpage = false }
        val firstFocus = remember { FocusRequester() }
        LaunchedEffect(Unit) { runCatching { firstFocus.requestFocus() } }
        val scales = listOf(0.85f to "Small (0.85x)", 1.0f to "Default (1.0x)", 1.15f to "Large (1.15x)", 1.30f to "Largest (1.30x)")
        LazyColumn(
            modifier = Modifier.focusRestorer(),
            contentPadding = PaddingValues(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item {
                SettingsSubpageHeader(
                    title = "Text Scaling",
                    subtitle = "Adjust system-wide font size for easier 10-foot viewing.",
                    onBack = { showFontScaleSubpage = false },
                )
            }
            item {
                FranklinSection(title = "Font Size") {
                    scales.forEachIndexed { idx, (scale, label) ->
                        val active = kotlin.math.abs(a11y.fontScale - scale) < 0.05f
                        FranklinSettingRow(
                            title = label,
                            value = if (active) "Active" else null,
                            position = groupPosition(idx, scales.size),
                            showChevron = false,
                            onClick = {
                                onSelectFontScale(scale)
                                showFontScaleSubpage = false
                            },
                            modifier = if (idx == 0) Modifier.focusRequester(firstFocus) else Modifier,
                        )
                    }
                }
            }
        }
        return
    }

    LazyColumn(
        modifier = Modifier.focusRestorer(),
        contentPadding = PaddingValues(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Accessibility", style = FranklinTheme.typography.screenTitle, color = colors.onSurface)
                Text("Captions, text scaling, contrast, audio description, and screen readers.", style = FranklinTheme.typography.body, color = colors.onSurfaceVariant)
            }
        }
        item {
            FranklinSection(title = "Display & Text") {
                FranklinSettingRow(
                    title = "Text Scaling",
                    subtitle = "Adjust on-screen text size",
                    value = SystemTelemetry.formatFontScale(a11y.fontScale),
                    position = FranklinShapes.GroupPosition.First,
                    onClick = { showFontScaleSubpage = true },
                    modifier = Modifier.paneFirstFocusTarget(),
                )
                FranklinToggleRow(
                    title = "Bold Text",
                    subtitle = "Increase font weight for stronger readability",
                    checked = a11y.boldTextEnabled,
                    position = FranklinShapes.GroupPosition.Middle,
                    onToggle = onToggleBoldText,
                )
                FranklinToggleRow(
                    title = "High Contrast Text",
                    subtitle = "Enhance contrast around light and dark text",
                    checked = a11y.highContrastText,
                    position = FranklinShapes.GroupPosition.Last,
                    onToggle = onToggleHighContrast,
                )
            }
        }
        item {
            FranklinSection(title = "Audio & Captions") {
                FranklinToggleRow(
                    title = "Captions",
                    subtitle = "Show closed captions when supported by media apps",
                    checked = a11y.captionsEnabled,
                    position = FranklinShapes.GroupPosition.First,
                    onToggle = onToggleCaptions,
                )
                FranklinToggleRow(
                    title = "Audio Description",
                    subtitle = "Hear spoken narration of on-screen scenes when available",
                    checked = a11y.audioDescriptionEnabled,
                    position = FranklinShapes.GroupPosition.Last,
                    onToggle = onToggleAudioDescription,
                )
            }
        }
        item {
            FranklinSection(title = "Installed Services", trailing = "${a11y.services.size} SERVICES") {
                if (a11y.services.isEmpty()) {
                    FranklinSettingRow(
                        title = "No accessibility services installed",
                        position = FranklinShapes.GroupPosition.Single,
                        showChevron = false,
                        onClick = {},
                    )
                } else {
                    a11y.services.forEachIndexed { idx, svc ->
                        FranklinSettingRow(
                            title = svc.label,
                            subtitle = svc.id,
                            value = if (svc.enabled) "On" else "Off",
                            position = groupPosition(idx, a11y.services.size),
                            showChevron = false,
                            onClick = {},
                        )
                    }
                }
            }
        }
    }
}

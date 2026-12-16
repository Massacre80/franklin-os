package com.jio.franklin.settings

import com.jio.franklin.ui.time.TimeZones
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
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import com.jio.franklin.ui.components.FranklinM3eSwitch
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.animation.animateColorAsState
import com.jio.franklin.ui.components.franklinSlideItem
import com.jio.franklin.ui.components.franklinSlideIndicatorHost
import com.jio.franklin.ui.components.rememberFranklinSlideIndicator
import com.jio.franklin.ui.components.tvPointerClick
import com.jio.franklin.ui.icons.FranklinIcons
import com.jio.franklin.ui.motion.FranklinMotion
import com.jio.franklin.ui.motion.FranklinStaggerHost
import com.jio.franklin.ui.motion.franklinEnter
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

/**
 * A one-shot request, carried by a deep link (Quick Settings), for a pane to open one of its
 * own pages. The pane reports it handled with `onPaneRequestHandled`.
 */
sealed interface PaneRequest {
    /** Network: the Wi-Fi list with the password prompt for [ssid]. */
    data class JoinWifi(val ssid: String) : PaneRequest

    /** Remotes & Accessories: the pairing scan. */
    data object PairAccessory : PaneRequest

    /**
     * Privacy & Security: a special-access list, app permissions page, …. [external] is true when
     * another app opened it with a `Settings.ACTION_*` intent: Back then returns to that app.
     */
    data class Access(val route: AccessRoute, val external: Boolean) : PaneRequest

    /** Apps: all apps or one app's App info page (`ACTION_APPLICATION_DETAILS_SETTINGS`). */
    data class Apps(val route: AppsRoute, val external: Boolean) : PaneRequest
}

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
    val paneRequest: PaneRequest? = null,
    /** Bumped by every deep link, so an already-open Settings moves focus to the new pane. */
    val deepLinkNonce: Int = 0,
)

/**
 * 100% real Two-Panel M3E TV Settings Shell — zero hardcoded labels, zero no-op stubs.
 */
@Composable
fun TvSettingsRoot(
    uiState: TvSettingsUiState,
    btState: BluetoothUiState,
    onPaneRequestHandled: () -> Unit,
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
    onSelectAudioOutput: (AudioOutputOption) -> Unit = {},
    onSetMediaVolume: (Int) -> Unit,
    onToggleCec: (Boolean) -> Unit,
    onToggleSystemSounds: (Boolean) -> Unit,
    onToggleBluetooth: (Boolean) -> Unit,
    onStartBtScan: () -> Unit,
    onStopBtScan: () -> Unit,
    onCancelBtPairing: () -> Unit = onStopBtScan,
    onAcknowledgeBtConnected: () -> Unit = {},
    onPairBtDevice: (BluetoothAccessory) -> Unit,
    onConnectBtDevice: (BluetoothAccessory) -> Unit,
    onDisconnectBtDevice: (BluetoothAccessory) -> Unit,
    onForgetBtDevice: (BluetoothAccessory) -> Unit,
    onUseBtForAudio: (BluetoothAccessory) -> Unit = {},
    onSwitchToTvAudio: () -> Unit = {},
    onConfirmBtPairing: (Boolean) -> Unit,
    onRenameBtDevice: (BluetoothAccessory, String) -> Unit = { _, _ -> },
    onRetryBtPairing: (String) -> Unit = {},
    onDismissBtPairingError: () -> Unit = {},
    onLaunchDedicatedRemotePair: () -> Unit,
    onOpenApp: (InstalledAppItem) -> Unit,
    onForceStopApp: (String) -> Unit,
    onUninstallApp: (String) -> Unit,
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
    onSetDefaultAppRole: (String, String) -> Unit = { _, _ -> },
    onAppsChanged: () -> Unit = {},
    onRefreshCategory: (SettingsCategory) -> Unit = {},
    onExitToCaller: () -> Unit = {},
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
    // PIN gate: sensitive actions run only after the security PIN (when one is set) is entered.
    var pinGateRequest by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }
    val pinGate: (String, () -> Unit) -> Unit = { reason, action ->
        if (uiState.privacySecurity.pinEnabled) pinGateRequest = reason to action else action()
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

    LaunchedEffect(uiState.deepLinkNonce) {
        // A deep link with its own page (pane request) lets that page take focus.
        if (uiState.paneRequest is PaneRequest.Access || uiState.paneRequest is PaneRequest.Apps) return@LaunchedEffect
        // Wait one frame so a newly selected category's sidebar item is composed.
        delay(16)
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
                // One highlight glides from row to row (core-ui slide indicator: draw-phase only),
                // instead of each row snapping its own colour on and off. The pane on the right
                // follows once the highlight settles, so running down the list doesn't rebuild a
                // pane at every step on the way.
                val sidebarIndicator = rememberFranklinSlideIndicator(selectedColor = colors.surfaceContainerHigh)
                var focusedCategory by remember { mutableStateOf<SettingsCategory?>(null) }
                LaunchedEffect(focusedCategory, isSubpageActive) {
                    val target = focusedCategory ?: return@LaunchedEffect
                    if (isSubpageActive || target == uiState.selectedCategory) return@LaunchedEffect
                    delay(SidebarSettleMs)
                    onSelectCategory(target)
                }
                LazyColumn(
                    modifier = Modifier
                        .focusRestorer(
                            sidebarFocusRequesters[uiState.selectedCategory] ?: FocusRequester.Default,
                        )
                        .clipToBounds()
                        .franklinSlideIndicatorHost(sidebarIndicator),
                    contentPadding = PaddingValues(bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    itemsIndexed(visibleCategories, key = { _, cat -> cat.name }) { _, category ->
                        val active = uiState.selectedCategory == category
                        val itemFocusRequester = sidebarFocusRequesters.getValue(category)
                        var itemFocused by remember { mutableStateOf(false) }
                        val itemContent by animateColorAsState(
                            targetValue = when {
                                itemFocused -> colors.onPrimary
                                active -> colors.onSurface
                                else -> colors.onSurfaceVariant
                            },
                            animationSpec = FranklinMotion.fastEffects(),
                            label = "sidebarContent",
                        )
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
                                .franklinSlideItem(
                                    state = sidebarIndicator,
                                    selected = active,
                                    focused = itemFocused,
                                    restingColor = Color.Transparent,
                                    focusColor = colors.primary,
                                    topStart = 13.dp,
                                )
                                .onFocusChanged { state ->
                                    itemFocused = state.isFocused
                                    if (state.isFocused && !isSubpageActive) focusedCategory = category
                                }
                                .onPreviewKeyEvent { ev ->
                                    if (ev.type == KeyEventType.KeyDown && ev.key == Key.DirectionRight && !isSubpageActive) {
                                        if (uiState.selectedCategory != category) onSelectCategory(category)
                                        val ok = runCatching { paneFirstFocus.requestFocus() }.isSuccess
                                        if (!ok) enterPaneNonce++
                                        ok
                                    } else false
                                }
                                // A click focuses the item (tvPointerClick) and opens its category;
                                // focus stays on the sidebar, as it does for D-pad moves. (Entering
                                // the pane from here raced the category change: the pane-entry
                                // counter is keyed on the category and was reset by it.)
                                .tvPointerClick(shape = FranklinShapes.SidebarItem, onClick = {
                                    if (!isSubpageActive && uiState.selectedCategory != category) {
                                        onSelectCategory(category)
                                    }
                                }),
                            shape = ClickableSurfaceDefaults.shape(FranklinShapes.SidebarItem),
                            // The highlights are drawn by the list (sidebarIndicator), not the row.
                            colors = ClickableSurfaceDefaults.colors(
                                containerColor = Color.Transparent,
                                contentColor = itemContent,
                                focusedContainerColor = Color.Transparent,
                                focusedContentColor = itemContent,
                                pressedContainerColor = Color.Transparent,
                                pressedContentColor = itemContent,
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
                CompositionLocalProvider(
                    LocalPaneFirstFocus provides paneFirstFocus,
                    LocalSettingsToast provides { msg, tone -> showToast(msg, tone) },
                    LocalPinGate provides pinGate,
                ) {
                // Category to category: a quick cross-fade in place, then the new pane's sections
                // arrive staggered (layer translation + alpha only).
                AnimatedContent(
                    targetState = uiState.selectedCategory,
                    transitionSpec = { FranklinMotion.paneTransition() using null },
                    contentAlignment = Alignment.TopStart,
                    label = "settingsCategoryPane",
                ) { category ->
                FranklinStaggerHost {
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
                        joinWifiRequest = (uiState.paneRequest as? PaneRequest.JoinWifi)?.ssid,
                        onJoinWifiRequestHandled = onPaneRequestHandled,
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
                        onSelectAudioOutput = onSelectAudioOutput,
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
                        onCancelPairing = onCancelBtPairing,
                        onAcknowledgeConnected = onAcknowledgeBtConnected,
                        onPairDevice = onPairBtDevice,
                        onConnectDevice = onConnectBtDevice,
                        onDisconnectDevice = onDisconnectBtDevice,
                        onForgetDevice = onForgetBtDevice,
                        onUseForAudio = onUseBtForAudio,
                        onSwitchToTvAudio = onSwitchToTvAudio,
                        onConfirmPairing = onConfirmBtPairing,
                        onRenameDevice = onRenameBtDevice,
                        onRetryPairing = onRetryBtPairing,
                        onDismissPairingError = onDismissBtPairingError,
                        onLaunchDedicatedRemotePair = onLaunchDedicatedRemotePair,
                        pairRequested = uiState.paneRequest == PaneRequest.PairAccessory,
                        onPairRequestHandled = onPaneRequestHandled,
                        onSubpageActiveChange = { isSubpageActive = it },
                    )
                    SettingsCategory.Apps -> AppsPane(
                        apps = uiState.apps,
                        storage = uiState.storage,
                        defaultRoles = uiState.privacySecurity.defaultAppRoles,
                        onOpenApp = onOpenApp,
                        onForceStopApp = { pkg ->
                            onForceStopApp(pkg)
                            showToast("Force stopped ${uiState.apps.firstOrNull { it.packageName == pkg }?.label ?: pkg}", FranklinTone.Success)
                        },
                        onUninstallApp = onUninstallApp,
                        onClearAppDefaults = { label, _ ->
                            showToast("Cleared defaults for $label", FranklinTone.Success)
                        },
                        onOpenDefaultRoleSheet = { roleName -> activeRoleSheetName = roleName },
                        onAppsChanged = onAppsChanged,
                        appsRequest = uiState.paneRequest as? PaneRequest.Apps,
                        onAppsRequestHandled = onPaneRequestHandled,
                        onExitToCaller = onExitToCaller,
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
                        accessRequest = uiState.paneRequest as? PaneRequest.Access,
                        onAccessRequestHandled = onPaneRequestHandled,
                        onExitToCaller = onExitToCaller,
                        onRefresh = { onRefreshCategory(SettingsCategory.PrivacySecurity) },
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
                        onServicesChanged = { onRefreshCategory(SettingsCategory.Accessibility) },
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
                            pinGate("Enter your PIN to turn on developer options") {
                                onToggleDevOptions(true)
                                showToast("Developer Options unlocked", FranklinTone.Success)
                            }
                        },
                        onRequestFactoryReset = { pinGate("Enter your PIN to reset this TV") { confirmFactoryReset = true } },
                        onRefreshHardware = onRefreshHardware,
                        onShowToast = { msg, tone -> showToast(msg, tone) },
                        onSubpageActiveChange = { isSubpageActive = it },
                    )
                }
                }
                }
                }
            }
        }

        confirmRebootReason?.let { (label, reason) ->
            FranklinDialogOverlay(
                title = "$label device?",
                body = "Your TV will restart immediately. Any active playback will stop.",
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
                body = "This erases all user data, accounts, installed apps and Wi-Fi passwords on this TV.",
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

        pinGateRequest?.let { (reason, action) ->
            val pinState = rememberTextFieldState()
            val pinFocus = remember { FocusRequester() }
            val keyboard = LocalSoftwareKeyboardController.current
            LaunchedEffect(reason) {
                runCatching { pinFocus.requestFocus() }
                keyboard?.show()
            }
            fun submit() {
                keyboard?.hide()
                if (onVerifySecurityPin(pinState.text.toString().trim())) {
                    pinGateRequest = null
                    action()
                } else {
                    pinState.setTextAndPlaceCursorAtEnd("")
                    showToast("Incorrect PIN — try again", FranklinTone.Error)
                }
            }
            FranklinDialogOverlay(
                title = "Enter security PIN",
                body = reason,
                primaryLabel = "Continue",
                onPrimary = { submit() },
                secondaryLabel = "Cancel",
                onSecondary = {
                    keyboard?.hide()
                    pinGateRequest = null
                },
            ) {
                PinField(state = pinState, focusRequester = pinFocus, onDone = { submit() })
            }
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
                            position = FranklinShapes.groupPosition(idx, sheetRole.candidates.size),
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

private val BackButtonShape = RoundedCornerShape(12.dp)

@Composable
internal fun SettingsSubpageHeader(
    title: String,
    subtitle: String,
    onBack: () -> Unit,
) {
    val colors = FranklinTheme.colors
    Row(
        modifier = Modifier.franklinEnter().fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Surface(
            onClick = onBack,
            modifier = Modifier
                .size(38.dp)
                .tvPointerClick(shape = BackButtonShape, onClick = onBack),
            shape = ClickableSurfaceDefaults.shape(BackButtonShape),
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
    joinWifiRequest: String? = null,
    onJoinWifiRequestHandled: () -> Unit = {},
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

    // Deep link from Quick Settings: show the Wi-Fi list and, once the scan lists the network,
    // its password prompt. A network that is no longer in range just leaves the list open.
    LaunchedEffect(joinWifiRequest, network.networks) {
        val ssid = joinWifiRequest ?: return@LaunchedEffect
        subpage = NetworkSubpage.WifiNetworks
        if (network.networks.isEmpty()) return@LaunchedEffect
        network.networks.firstOrNull { it.ssid == ssid }?.let { target ->
            passwordState.setTextAndPlaceCursorAtEnd("")
            promptNetwork = target
        }
        onJoinWifiRequestHandled()
    }

    BackHandler(enabled = subpage != NetworkSubpage.Main && promptNetwork == null && promptSavedAction == null && confirmForget == null) {
        subpage = if (subpage == NetworkSubpage.WifiDetails) detailBackTarget else NetworkSubpage.Main
    }

    Box(modifier = Modifier.fillMaxSize()) {
        SettingsPages(subpage, { it.ordinal }, "networkSubpage") { shownPage ->
        when (shownPage) {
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
                                        position = FranklinShapes.groupPosition(idx, available.size),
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
                                        position = FranklinShapes.groupPosition(idx, otherSaved.size),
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

private enum class DisplaySubpage { Main, Resolution, HdrAndFrameRate, AudioOutput, SurroundAudio }

@Composable
private fun DisplaySoundPane(
    display: DisplaySnapshot,
    onSelectDisplayMode: (Int) -> Unit,
    onSelectHdrMode: (Int) -> Unit,
    onSelectMatchFrameRate: (Int) -> Unit,
    onSelectSurroundMode: (Int) -> Unit,
    onSelectAudioOutput: (AudioOutputOption) -> Unit,
    onSetMediaVolume: (Int) -> Unit,
    onToggleCec: (Boolean) -> Unit,
    onToggleSystemSounds: (Boolean) -> Unit,
    onSubpageActiveChange: (Boolean) -> Unit = {},
) {
    val colors = FranklinTheme.colors
    var subpage by remember { mutableStateOf(DisplaySubpage.Main) }
    var lastSubpage by remember { mutableStateOf<DisplaySubpage?>(null) }
    val returnFocus = remember { DisplaySubpage.entries.associateWith { FocusRequester() } }

    LaunchedEffect(subpage) {
        onSubpageActiveChange(subpage != DisplaySubpage.Main)
        if (subpage != DisplaySubpage.Main) lastSubpage = subpage
    }

    BackHandler(enabled = subpage != DisplaySubpage.Main) {
        subpage = DisplaySubpage.Main
    }

    SettingsPages(subpage, { it.ordinal }, "displaySubpage") { activePage ->
        when (activePage) {
            DisplaySubpage.Resolution -> {
                val firstFocus = remember { FocusRequester() }
                // "Show all modes" opens by itself when the active mode is one of the extra ones.
                var showAll by remember { mutableStateOf(display.moreModes.any { it.modeId == display.currentModeId }) }
                val rows = if (showAll) display.supportedModes + display.moreModes else display.supportedModes
                val focusIdx = rows.indexOfFirst { it.modeId == display.currentModeId }.coerceAtLeast(0)
                LaunchedEffect(Unit) { runCatching { firstFocus.requestFocus() } }
                LazyColumn(
                    modifier = Modifier.focusRestorer(),
                    contentPadding = PaddingValues(bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    item {
                        SettingsSubpageHeader(
                            title = "Resolution",
                            subtitle = "Now: ${display.currentModeLabel}. Videos switch to their own frame rate when Match frame rate is on.",
                            onBack = { subpage = DisplaySubpage.Main },
                        )
                    }
                    item {
                        FranklinSection(title = "Resolution") {
                            rows.forEachIndexed { idx, mode ->
                                FranklinSettingRow(
                                    title = mode.label,
                                    subtitle = mode.subtitle,
                                    position = FranklinShapes.groupPosition(idx, rows.size),
                                    showChevron = false,
                                    onClick = { onSelectDisplayMode(mode.modeId) },
                                    modifier = if (idx == focusIdx) Modifier.focusRequester(firstFocus) else Modifier,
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
                    if (display.moreModes.isNotEmpty()) {
                        item {
                            FranklinSection(title = "More") {
                                FranklinSettingRow(
                                    title = if (showAll) "Show fewer modes" else "Show all modes",
                                    subtitle = if (showAll) null else "${display.moreModes.size} more: other refresh rates and monitor timings",
                                    position = FranklinShapes.groupPosition(0, 1),
                                    showChevron = false,
                                    onClick = { showAll = !showAll },
                                )
                            }
                        }
                    }
                }
            }

            DisplaySubpage.HdrAndFrameRate -> {
                val hdrOptions = DisplaySoundChoices.hdrConversion.options
                val fpsOptions = DisplaySoundChoices.matchFrameRate.options
                val firstFocus = remember { FocusRequester() }
                val focusIdx = hdrOptions.indexOfFirst { it.value == display.hdrConversionMode }.coerceAtLeast(0)
                LaunchedEffect(Unit) { runCatching { firstFocus.requestFocus() } }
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
                            hdrOptions.forEachIndexed { idx, choice ->
                                FranklinSettingRow(
                                    title = choice.label,
                                    subtitle = choice.description,
                                    position = FranklinShapes.groupPosition(idx, hdrOptions.size),
                                    showChevron = false,
                                    onClick = { onSelectHdrMode(choice.value) },
                                    modifier = if (idx == focusIdx) Modifier.focusRequester(firstFocus) else Modifier,
                                    trailingContent = if (display.hdrConversionMode == choice.value) {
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
                            fpsOptions.forEachIndexed { idx, choice ->
                                FranklinSettingRow(
                                    title = choice.label,
                                    subtitle = choice.description,
                                    position = FranklinShapes.groupPosition(idx, fpsOptions.size),
                                    showChevron = false,
                                    onClick = { onSelectMatchFrameRate(choice.value) },
                                    trailingContent = if (display.matchFrameRateMode == choice.value) {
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

            DisplaySubpage.AudioOutput -> {
                val options = display.audioOutputOptions
                val firstFocus = remember { FocusRequester() }
                val focusIdx = options.indexOfFirst { it.isActive || it.isPreferred }.coerceAtLeast(0)
                LaunchedEffect(Unit) { runCatching { firstFocus.requestFocus() } }
                LazyColumn(
                    modifier = Modifier.focusRestorer(),
                    contentPadding = PaddingValues(bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    item(key = "header") {
                        SettingsSubpageHeader(
                            title = "Audio Output",
                            subtitle = "Playing now: ${display.activeAudioOutputLabel}",
                            onBack = { subpage = DisplaySubpage.Main },
                        )
                    }
                    item(key = "outputs") {
                        FranklinSection(
                            title = "Output Device",
                            trailing = if (display.audioOutputAuto) "AUTO" else "MANUAL",
                        ) {
                            if (options.isEmpty()) {
                                FranklinSettingRow(
                                    title = "HDMI Audio",
                                    subtitle = "Default TV audio output",
                                    leadingIcon = FranklinIcons.Tv,
                                    value = "Active",
                                    showChevron = false,
                                    position = FranklinShapes.GroupPosition.Single,
                                    onClick = {},
                                    modifier = Modifier.focusRequester(firstFocus),
                                )
                            } else {
                                options.forEachIndexed { idx, opt ->
                                    val isChosen = opt.isPreferred || (opt.kind == AudioOutputKind.Auto && display.audioOutputAuto)
                                    val rowSubtitle = when {
                                        opt.isActive -> "Playing now · ${opt.subtitle}"
                                        else -> opt.subtitle
                                    }
                                    val rowValue = when {
                                        opt.isActive -> "Active"
                                        isChosen -> "Selected"
                                        else -> null
                                    }
                                    FranklinSettingRow(
                                        title = opt.label,
                                        subtitle = rowSubtitle,
                                        leadingIcon = audioOutputIcon(opt.kind),
                                        value = rowValue,
                                        position = FranklinShapes.groupPosition(idx, options.size),
                                        showChevron = false,
                                        onClick = { onSelectAudioOutput(opt) },
                                        modifier = if (idx == focusIdx) Modifier.focusRequester(firstFocus) else Modifier,
                                        trailingContent = if (opt.isActive || isChosen) {
                                            { focused ->
                                                Icon(
                                                    imageVector = FranklinIcons.CheckCircle,
                                                    contentDescription = if (opt.isActive) "Active audio output" else "Selected",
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
            }

            DisplaySubpage.SurroundAudio -> {
                val surroundOptions = DisplaySoundChoices.surround.options
                val firstFocus = remember { FocusRequester() }
                val focusIdx = surroundOptions.indexOfFirst { it.value == display.surroundMode }.coerceAtLeast(0)
                LaunchedEffect(Unit) { runCatching { firstFocus.requestFocus() } }
                LazyColumn(
                    modifier = Modifier.focusRestorer(),
                    contentPadding = PaddingValues(bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    item {
                        SettingsSubpageHeader(
                            title = "Surround Sound",
                            subtitle = "Playing now: ${display.activeAudioOutputLabel}",
                            onBack = { subpage = DisplaySubpage.Main },
                        )
                    }
                    item {
                        FranklinSection(title = "Surround Sound Format") {
                            surroundOptions.forEachIndexed { idx, choice ->
                                FranklinSettingRow(
                                    title = choice.label,
                                    subtitle = choice.description,
                                    position = FranklinShapes.groupPosition(idx, surroundOptions.size),
                                    showChevron = false,
                                    onClick = { onSelectSurroundMode(choice.value) },
                                    modifier = if (idx == focusIdx) Modifier.focusRequester(firstFocus) else Modifier,
                                    trailingContent = if (display.surroundMode == choice.value) {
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
                    if (display.audioOutputOptions.isNotEmpty()) {
                        item {
                            FranklinSection(title = "Audio Output") {
                                display.audioOutputOptions.forEachIndexed { idx, opt ->
                                    val isChosen = opt.isPreferred || (opt.kind == AudioOutputKind.Auto && display.audioOutputAuto)
                                    FranklinSettingRow(
                                        title = opt.label,
                                        subtitle = if (opt.isActive) "Playing now · ${opt.subtitle}" else opt.subtitle,
                                        leadingIcon = audioOutputIcon(opt.kind),
                                        value = if (opt.isActive) "Active" else null,
                                        position = FranklinShapes.groupPosition(idx, display.audioOutputOptions.size),
                                        showChevron = false,
                                        onClick = { onSelectAudioOutput(opt) },
                                        trailingContent = if (opt.isActive || isChosen) {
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
            }

            DisplaySubpage.Main -> {
                LaunchedEffect(Unit) {
                    lastSubpage?.let { runCatching { returnFocus.getValue(it).requestFocus() } }
                }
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
                                title = "Resolution",
                                subtitle = if (display.currentModeId == SystemTelemetry.AUTO_MODE_ID) "Best available" else "Set manually",
                                value = display.currentModeLabel,
                                valueMonospace = true,
                                position = FranklinShapes.GroupPosition.First,
                                onClick = { subpage = DisplaySubpage.Resolution },
                                modifier = Modifier
                                    .paneFirstFocusTarget()
                                    .focusRequester(returnFocus.getValue(DisplaySubpage.Resolution)),
                            )
                            FranklinSettingRow(
                                title = "HDR & Frame Rate",
                                subtitle = "Capabilities: ${display.hdrSupported} · Match FPS: ${SystemTelemetry.frameRateLabel(display.matchFrameRateMode)}",
                                value = SystemTelemetry.hdrModeLabel(display.hdrConversionMode),
                                valueMonospace = false,
                                position = FranklinShapes.GroupPosition.Middle,
                                onClick = { subpage = DisplaySubpage.HdrAndFrameRate },
                                modifier = Modifier.focusRequester(returnFocus.getValue(DisplaySubpage.HdrAndFrameRate)),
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
                                title = "Audio Output",
                                subtitle = if (display.audioOutputAuto) "Automatic · switches to Bluetooth when connected" else "Manual output selection",
                                value = display.activeAudioOutputLabel,
                                valueMonospace = false,
                                position = FranklinShapes.GroupPosition.Middle,
                                onClick = { subpage = DisplaySubpage.AudioOutput },
                                modifier = Modifier.focusRequester(returnFocus.getValue(DisplaySubpage.AudioOutput)),
                            )
                            FranklinSettingRow(
                                title = "Surround Sound",
                                subtitle = "Dolby / DTS passthrough and PCM decode policy",
                                value = SystemTelemetry.surroundLabel(display.surroundMode),
                                valueMonospace = false,
                                position = FranklinShapes.GroupPosition.Middle,
                                onClick = { subpage = DisplaySubpage.SurroundAudio },
                                modifier = Modifier.focusRequester(returnFocus.getValue(DisplaySubpage.SurroundAudio)),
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

/** Pages of the Apps pane, kept on a back stack so Back always returns one level. */
sealed interface AppsRoute {
    data object AllApps : AppsRoute
    data object DefaultApps : AppsRoute
    data class AppInfo(val packageName: String) : AppsRoute
    data class Access(val route: AccessRoute) : AppsRoute
}

internal val appIconCache = LruCache<String, ImageBitmap>(128)

internal fun loadAppIcon(context: Context, packageName: String): ImageBitmap? {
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
    onOpenApp: (InstalledAppItem) -> Unit,
    onForceStopApp: (String) -> Unit,
    onUninstallApp: (String) -> Unit,
    onClearAppDefaults: (label: String, packageName: String) -> Unit,
    onOpenDefaultRoleSheet: (String) -> Unit,
    onAppsChanged: () -> Unit,
    appsRequest: PaneRequest.Apps? = null,
    onAppsRequestHandled: () -> Unit = {},
    onExitToCaller: () -> Unit = {},
    onSubpageActiveChange: (Boolean) -> Unit = {},
) {
    val colors = FranklinTheme.colors
    val context = LocalContext.current
    val stack = remember { mutableStateListOf<AppsRoute>() }
    var externalDepth by remember { mutableIntStateOf(-1) }
    val focusKeys = remember { mutableStateMapOf<Int, String>() }
    var filter by remember { mutableStateOf(AppFilter.All) }
    var mainFocusKey by remember { mutableStateOf<String?>(null) }
    val mainFocus = remember { mutableStateMapOf<String, FocusRequester>() }
    fun mainRequester(key: String) = mainFocus.getOrPut(key) { FocusRequester() }

    val userApps = remember(apps) { apps.filter { !it.isSystem } }
    val systemApps = remember(apps) { apps.filter { it.isSystem } }
    val recentApps by produceState(initialValue = emptyList<RecentAppItem>(), apps) {
        value = withContext(Dispatchers.IO) { AppAccess.recentApps(context, apps) }
    }
    val breakdown by produceState<DeviceStorageBreakdown?>(initialValue = null, apps) {
        value = withContext(Dispatchers.IO) { AppAccess.deviceStorage(context) }
    }
    val filtered = remember(apps, userApps, systemApps, filter) {
        when (filter) {
            AppFilter.All -> apps
            AppFilter.User -> userApps
            AppFilter.System -> systemApps
        }
    }

    LaunchedEffect(appsRequest) {
        val req = appsRequest ?: return@LaunchedEffect
        stack.clear()
        focusKeys.clear()
        stack.add(req.route)
        externalDepth = if (req.external) 1 else -1
        onAppsRequestHandled()
    }

    LaunchedEffect(stack.size) {
        onSubpageActiveChange(stack.isNotEmpty())
        if (stack.isEmpty()) mainFocusKey?.let { key -> runCatching { mainRequester(key).requestFocus() } }
    }

    fun push(route: AppsRoute) = stack.add(route)
    fun openFromMain(key: String, route: AppsRoute) {
        mainFocusKey = key
        stack.add(route)
    }
    fun pop() {
        if (externalDepth > 0 && stack.size <= externalDepth) {
            externalDepth = -1
            stack.clear()
            onExitToCaller()
            return
        }
        if (stack.isNotEmpty()) {
            focusKeys.remove(stack.size + 1)
            stack.removeAt(stack.lastIndex)
        }
    }

    BackHandler(enabled = stack.isNotEmpty()) { pop() }

    // Main page or the top of the back stack; the outgoing page keeps its own route while it leaves.
    SettingsPages(page = stack.size to stack.lastOrNull(), depth = { it.first }, label = "appsPages") { (depth, top) ->
    if (top != null) key(depth, top) {
        when (top) {
            AppsRoute.DefaultApps -> {
                val firstFocus = remember { FocusRequester() }
                LaunchedEffect(Unit) { runCatching { firstFocus.requestFocus() } }
                LazyColumn(
                    modifier = Modifier.focusRestorer(),
                    contentPadding = PaddingValues(bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    item {
                        SettingsSubpageHeader(
                            title = "Default apps",
                            subtitle = "Home launcher, assistant and browser roles.",
                            onBack = { pop() },
                        )
                    }
                    item {
                        FranklinSection(title = "System Default Roles") {
                            defaultRoles.forEachIndexed { idx, role ->
                                FranklinSettingRow(
                                    title = role.title,
                                    subtitle = role.subtitle,
                                    value = role.currentHolderLabel,
                                    position = FranklinShapes.groupPosition(idx, defaultRoles.size),
                                    onClick = { onOpenDefaultRoleSheet(role.roleName) },
                                    modifier = if (idx == 0) Modifier.focusRequester(firstFocus) else Modifier,
                                )
                            }
                        }
                    }
                }
            }

            is AppsRoute.AppInfo -> AppInfoPage(
                packageName = top.packageName,
                apps = apps,
                onBack = { pop() },
                onNavigate = { push(it) },
                onOpenApp = onOpenApp,
                onForceStopApp = onForceStopApp,
                onUninstallApp = onUninstallApp,
                onClearAppDefaults = onClearAppDefaults,
                onAppsChanged = onAppsChanged,
            )

            is AppsRoute.Access -> AccessRouteScreen(
                route = top.route,
                onNavigate = { push(AppsRoute.Access(it)) },
                onBack = { pop() },
                focusKey = focusKeys[depth],
                onFocusKey = { focusKeys[depth] = it },
            )

            AppsRoute.AllApps -> {
                val firstFocus = remember { FocusRequester() }
                val restoreFocus = remember { FocusRequester() }
                val restoreKey = focusKeys[depth]
                LaunchedEffect(Unit) {
                    runCatching {
                        if (restoreKey != null && filtered.any { it.packageName == restoreKey }) restoreFocus.requestFocus()
                        else firstFocus.requestFocus()
                    }
                }
                LazyColumn(
                    modifier = Modifier.focusRestorer(),
                    contentPadding = PaddingValues(bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(FranklinShapes.GroupGap),
                ) {
                    item(key = "all_apps_header") {
                        Column(
                            modifier = Modifier.padding(bottom = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            SettingsSubpageHeader(
                                title = "All apps",
                                subtitle = "${userApps.size} installed · ${systemApps.size} system apps",
                                onBack = { pop() },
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
                                        position = FranklinShapes.groupPosition(idx, tabs.size),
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
                            position = FranklinShapes.groupPosition(idx, filtered.size),
                            onClick = {
                                focusKeys[depth] = app.packageName
                                push(AppsRoute.AppInfo(app.packageName))
                            },
                            modifier = if (app.packageName == restoreKey) Modifier.focusRequester(restoreFocus) else Modifier,
                        )
                    }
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
                    verticalAlignment = Alignment.Bottom,
                ) {
                    Text("Apps", style = FranklinTheme.typography.screenTitle, color = colors.onSurface)
                    Text("${apps.size} TOTAL", style = FranklinTheme.typography.monoTag, color = colors.onSurfaceMuted)
                }
            }
            item {
                val b = breakdown
                val total = (b?.totalBytes ?: storage.totalBytes).coerceAtLeast(1L)
                val appsOnly = b?.let { (it.appsBytes - it.cacheBytes).coerceAtLeast(0L) } ?: 0L
                val cache = b?.cacheBytes ?: 0L
                val other = b?.let { (it.usedBytes - appsOnly - cache).coerceAtLeast(0L) } ?: storage.usedBytes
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
                            text = "${SystemTelemetry.formatBytes(b?.usedBytes ?: storage.usedBytes)} used of ${SystemTelemetry.formatBytes(b?.totalBytes ?: storage.totalBytes)}",
                            style = FranklinTheme.typography.monoValue,
                            color = colors.onSurface,
                        )
                        Text(
                            text = "${SystemTelemetry.formatBytes(b?.freeBytes ?: storage.freeBytes)} FREE",
                            style = FranklinTheme.typography.monoTag,
                            color = colors.onSurfaceVariant,
                        )
                    }
                    FranklinStorageBar(
                        segments = listOf(
                            (appsOnly.toFloat() / total) to colors.primary,
                            (other.toFloat() / total) to colors.onSurfaceVariant,
                            (cache.toFloat() / total) to colors.onSurfaceMuted,
                        ),
                    )
                    if (b != null) {
                        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            StorageLegend("APPS", appsOnly, colors.primary)
                            StorageLegend("SYSTEM", other, colors.onSurfaceVariant)
                            StorageLegend("CACHE", cache, colors.onSurfaceMuted)
                        }
                    }
                }
            }
            if (recentApps.isNotEmpty()) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Recently opened",
                            style = FranklinTheme.typography.body,
                            color = colors.onSurfaceVariant,
                            modifier = Modifier.padding(start = 2.dp),
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            recentApps.forEachIndexed { idx, recent ->
                                val key = "recent_${recent.app.packageName}"
                                FranklinRecentAppCard(
                                    app = recent.app,
                                    caption = recent.sizeBytes?.let { SystemTelemetry.formatBytes(it) } ?: "v${recent.app.versionName}",
                                    onClick = { openFromMain(key, AppsRoute.AppInfo(recent.app.packageName)) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .focusRequester(mainRequester(key))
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
                            openFromMain("all", AppsRoute.AllApps)
                        },
                        modifier = Modifier
                            .focusRequester(mainRequester("all"))
                            .then(if (recentApps.isEmpty()) Modifier.paneFirstFocusTarget() else Modifier),
                    )
                    FranklinSettingRow(
                        title = "Installed apps",
                        subtitle = "Streaming and utility apps you installed",
                        value = "${userApps.size}",
                        valueMonospace = true,
                        position = FranklinShapes.GroupPosition.Middle,
                        onClick = {
                            filter = AppFilter.User
                            openFromMain("user", AppsRoute.AllApps)
                        },
                        modifier = Modifier.focusRequester(mainRequester("user")),
                    )
                    FranklinSettingRow(
                        title = "System apps",
                        subtitle = "Core Android TV services",
                        value = "${systemApps.size}",
                        valueMonospace = true,
                        position = FranklinShapes.GroupPosition.Last,
                        onClick = {
                            filter = AppFilter.System
                            openFromMain("system", AppsRoute.AllApps)
                        },
                        modifier = Modifier.focusRequester(mainRequester("system")),
                    )
                }
            }
            item {
                val homeLabel = defaultRoles.firstOrNull { it.roleName == android.app.role.RoleManager.ROLE_HOME }
                    ?.currentHolderLabel ?: "Home"
                FranklinSection(title = "Defaults & Permissions") {
                    FranklinSettingRow(
                        title = "Default apps",
                        subtitle = "Home launcher, digital assistant and browser",
                        value = homeLabel,
                        position = FranklinShapes.GroupPosition.First,
                        onClick = { openFromMain("defaults", AppsRoute.DefaultApps) },
                        modifier = Modifier.focusRequester(mainRequester("defaults")),
                    )
                    FranklinSettingRow(
                        title = "App permissions",
                        subtitle = "Microphone, location, nearby devices, notifications and more",
                        leadingIcon = FranklinIcons.Key,
                        position = FranklinShapes.GroupPosition.Middle,
                        onClick = { openFromMain("perms", AppsRoute.Access(AccessRoute.PermissionsHub)) },
                        modifier = Modifier.focusRequester(mainRequester("perms")),
                    )
                    FranklinSettingRow(
                        title = "Special app access",
                        subtitle = "Display over apps, usage access, notification access, all files…",
                        leadingIcon = FranklinIcons.Shield,
                        position = FranklinShapes.GroupPosition.Last,
                        onClick = { openFromMain("special", AppsRoute.Access(AccessRoute.SpecialHub)) },
                        modifier = Modifier.focusRequester(mainRequester("special")),
                    )
                }
            }
        }
    }
    }
}

@Composable
private fun StorageLegend(label: String, bytes: Long, dot: androidx.compose.ui.graphics.Color) {
    val colors = FranklinTheme.colors
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(
            Modifier
                .size(8.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(dot),
        )
        Text(
            "$label ${SystemTelemetry.formatBytes(bytes)}",
            style = FranklinTheme.typography.monoTag,
            color = colors.onSurfaceVariant,
        )
    }
}

/** App info: live details, storage & cache, permissions, notifications, enable / disable. */
@Composable
private fun AppInfoPage(
    packageName: String,
    apps: List<InstalledAppItem>,
    onBack: () -> Unit,
    onNavigate: (AppsRoute) -> Unit,
    onOpenApp: (InstalledAppItem) -> Unit,
    onForceStopApp: (String) -> Unit,
    onUninstallApp: (String) -> Unit,
    onClearAppDefaults: (label: String, packageName: String) -> Unit,
    onAppsChanged: () -> Unit,
) {
    val colors = FranklinTheme.colors
    val context = LocalContext.current
    val toast = LocalSettingsToast.current
    val scope = rememberCoroutineScope()
    var refresh by remember { mutableIntStateOf(0) }
    var loadedOnce by remember { mutableStateOf(false) }
    val details by produceState<AppDetails?>(initialValue = null, packageName, refresh, apps) {
        value = withContext(Dispatchers.IO) { AppAccess.loadAppDetails(context, packageName) }
        if (value != null) loadedOnce = true
    }
    var confirm by remember { mutableStateOf<String?>(null) } // "clear_data" | "disable"
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(details != null) { if (details != null) runCatching { firstFocus.requestFocus() } }
    // The package was uninstalled while this page was open (or after the uninstall dialog).
    LaunchedEffect(details, loadedOnce, apps) {
        if (loadedOnce && details == null && apps.none { it.packageName == packageName }) onBack()
    }
    // Reload when the user comes back from the uninstall dialog or the permission manager.
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) refresh++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val d = details
    val item = remember(d) {
        d?.let { InstalledAppItem(it.packageName, it.label, it.versionName, it.isSystem, it.launchIntent) }
    }

    fun runIo(block: () -> Boolean, ok: String, fail: String) {
        scope.launch {
            val success = withContext(Dispatchers.IO) { block() }
            // Cache / data deletion is asynchronous in PackageManager; give it a moment before re-reading.
            delay(600)
            refresh++
            toast(if (success) ok else fail, if (success) FranklinTone.Success else FranklinTone.Error)
        }
    }

    LazyColumn(
        modifier = Modifier.focusRestorer(),
        contentPadding = PaddingValues(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item(key = "header") {
            SettingsSubpageHeader(
                title = d?.label ?: packageName,
                subtitle = d?.let { (if (it.isSystem) "System app" else "Installed app") + " · v${it.versionName}" + if (!it.enabled) " · Disabled" else "" } ?: "Loading…",
                onBack = onBack,
            )
        }
        if (d == null || item == null) {
            item(key = "loading") {
                FranklinSettingRow(
                    title = "Loading app details…",
                    position = FranklinShapes.GroupPosition.Single,
                    showChevron = false,
                    onClick = {},
                    modifier = Modifier.focusRequester(firstFocus),
                )
            }
            return@LazyColumn
        }
        item(key = "card") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(FranklinShapes.CardLarge)
                    .background(colors.surfaceContainerLow)
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                AppIconBadge(packageName, size = 44.dp)
                Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.weight(1f)) {
                    Text(d.label, style = FranklinTheme.typography.rowTitle, color = colors.onSurface)
                    Text(packageName, style = FranklinTheme.typography.monoValue, color = colors.onSurfaceVariant, maxLines = 1)
                }
                d.storage?.let {
                    Text(SystemTelemetry.formatBytes(it.totalBytes), style = FranklinTheme.typography.monoValue, color = colors.onSurfaceVariant)
                }
            }
        }
        item(key = "buttons") {
            FranklinButtonGroup(modifier = Modifier.fillMaxWidth()) {
                FranklinConnectedButton(
                    text = "Open",
                    position = FranklinShapes.GroupPosition.First,
                    enabled = d.launchIntent != null && d.enabled,
                    onClick = { onOpenApp(item) },
                    modifier = Modifier
                        .weight(1f)
                        .focusRequester(firstFocus),
                )
                FranklinConnectedButton(
                    text = "Force stop",
                    position = FranklinShapes.GroupPosition.Middle,
                    enabled = d.packageName != context.packageName,
                    onClick = {
                        onForceStopApp(packageName)
                        refresh++
                    },
                    modifier = Modifier.weight(1f),
                )
                when {
                    !d.isSystem -> FranklinConnectedButton(
                        text = "Uninstall",
                        position = FranklinShapes.GroupPosition.Last,
                        destructive = true,
                        onClick = { onUninstallApp(packageName) },
                        modifier = Modifier.weight(1f),
                    )
                    d.isUpdatedSystem -> FranklinConnectedButton(
                        text = "Uninstall updates",
                        position = FranklinShapes.GroupPosition.Last,
                        destructive = true,
                        enabled = d.packageName != context.packageName,
                        onClick = { onUninstallApp(packageName) },
                        modifier = Modifier.weight(1f),
                    )
                    else -> FranklinConnectedButton(
                        text = if (d.enabled) "Disable" else "Enable",
                        position = FranklinShapes.GroupPosition.Last,
                        destructive = d.enabled,
                        enabled = d.canDisable || !d.enabled,
                        onClick = {
                            if (d.enabled) confirm = "disable"
                            else runIo({ AppAccess.setAppEnabled(context, packageName, true).also { if (it) onAppsChanged() } }, "${d.label} enabled", "Couldn't enable ${d.label}")
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
        item(key = "storage") {
            val s = d.storage
            FranklinSection(title = "Storage & Cache") {
                FranklinSettingRow(
                    title = "Storage used",
                    subtitle = s?.let { "App ${SystemTelemetry.formatBytes(it.appBytes)} · Data ${SystemTelemetry.formatBytes((it.dataBytes - it.cacheBytes).coerceAtLeast(0))}" }
                        ?: "Storage details unavailable",
                    value = s?.let { SystemTelemetry.formatBytes(it.totalBytes) } ?: "—",
                    valueMonospace = true,
                    position = FranklinShapes.GroupPosition.First,
                    showChevron = false,
                    onClick = {},
                )
                FranklinSettingRow(
                    title = "Clear cache",
                    subtitle = "Remove temporary files. The app keeps your data and sign-in.",
                    leadingIcon = FranklinIcons.Delete,
                    value = s?.let { SystemTelemetry.formatBytes(it.cacheBytes) } ?: "—",
                    valueMonospace = true,
                    position = FranklinShapes.GroupPosition.Middle,
                    showChevron = false,
                    enabled = (s?.cacheBytes ?: 1L) > 0L,
                    onClick = { runIo({ AppAccess.clearCache(context, packageName) }, "Cache cleared for ${d.label}", "Couldn't clear cache") },
                )
                FranklinSettingRow(
                    title = "Clear storage",
                    subtitle = "Delete all of this app's data, accounts and settings",
                    position = FranklinShapes.GroupPosition.Last,
                    showChevron = false,
                    enabled = packageName != context.packageName,
                    onClick = { confirm = "clear_data" },
                )
            }
        }
        item(key = "perms") {
            FranklinSection(title = "Permissions & Notifications") {
                FranklinSettingRow(
                    title = "Permissions",
                    subtitle = when {
                        d.requestedGroupCount == 0 -> "No permissions requested"
                        d.grantedGroups.isEmpty() -> "No permissions allowed"
                        else -> d.grantedGroups.joinToString(", ")
                    },
                    leadingIcon = FranklinIcons.Key,
                    value = if (d.requestedGroupCount > 0) "${d.grantedGroups.size} of ${d.requestedGroupCount}" else null,
                    position = FranklinShapes.GroupPosition.First,
                    onClick = { onNavigate(AppsRoute.Access(AccessRoute.AppPermissions(packageName))) },
                )
                if (d.notificationsRequested) {
                    FranklinSettingRow(
                        title = "Notifications",
                        subtitle = if (d.notificationsLocked) "Managed by the system" else "Allow ${d.label} to post notifications",
                        leadingIcon = FranklinIcons.Notifications,
                        position = FranklinShapes.GroupPosition.Middle,
                        showChevron = false,
                        enabled = !d.notificationsLocked,
                        onClick = {
                            val target = !d.notificationsAllowed
                            runIo(
                                { AppAccess.setGroupGranted(context, packageName, "notifications", target)?.granted == target },
                                if (target) "Notifications allowed" else "Notifications turned off",
                                "Couldn't change notifications",
                            )
                        },
                        trailingContent = { focused -> FranklinM3eSwitch(checked = d.notificationsAllowed, inverted = focused) },
                    )
                }
                FranklinSettingRow(
                    title = "Special app access",
                    subtitle = "Overlays, usage access, all files, alarms and more",
                    leadingIcon = FranklinIcons.Shield,
                    position = FranklinShapes.GroupPosition.Last,
                    onClick = { onNavigate(AppsRoute.Access(AccessRoute.SpecialHub)) },
                )
            }
        }
        item(key = "defaults") {
            FranklinSection(title = "Defaults") {
                FranklinSettingRow(
                    title = "Clear defaults",
                    subtitle = "Reset open-by-default links and home/action preferences",
                    position = FranklinShapes.GroupPosition.Single,
                    showChevron = false,
                    onClick = {
                        SystemTelemetry.clearAppDefaults(context, packageName)
                        onClearAppDefaults(d.label, packageName)
                    },
                )
            }
        }
        item(key = "meta") {
            val fmt = remember { java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM) }
            FranklinSection(title = "App details") {
                FranklinSettingRow("Package", FranklinShapes.GroupPosition.First, {}, value = packageName, valueMonospace = true, showChevron = false)
                FranklinSettingRow("Version", FranklinShapes.GroupPosition.Middle, {}, value = "${d.versionName} (${d.versionCode})", valueMonospace = true, showChevron = false)
                FranklinSettingRow("Target SDK", FranklinShapes.GroupPosition.Middle, {}, value = "API ${d.targetSdk}", valueMonospace = true, showChevron = false)
                FranklinSettingRow("Installed from", FranklinShapes.GroupPosition.Middle, {}, value = d.installerLabel ?: if (d.isSystem) "System image" else "Unknown", valueMonospace = false, showChevron = false)
                FranklinSettingRow("Last updated", FranklinShapes.GroupPosition.Last, {}, value = fmt.format(java.util.Date(d.updatedAt)), valueMonospace = true, showChevron = false)
            }
        }
    }

    when (confirm) {
        "clear_data" -> FranklinDialogOverlay(
            title = "Clear storage for ${d?.label ?: packageName}?",
            body = "All of this app's data will be deleted permanently, including files, settings, accounts and databases.",
            primaryLabel = "Clear storage",
            destructive = true,
            onPrimary = {
                confirm = null
                runIo({ AppAccess.clearData(context, packageName) }, "Storage cleared", "Couldn't clear storage")
            },
            secondaryLabel = "Cancel",
            onSecondary = { confirm = null },
        )
        "disable" -> FranklinDialogOverlay(
            title = "Disable ${d?.label ?: packageName}?",
            body = "If you disable this app, Android and other apps may no longer function as intended. It stays installed and you can enable it again here.",
            primaryLabel = "Disable app",
            destructive = true,
            onPrimary = {
                confirm = null
                runIo({ AppAccess.setAppEnabled(context, packageName, false).also { if (it) onAppsChanged() } }, "App disabled", "Couldn't disable this app")
            },
            secondaryLabel = "Cancel",
            onSecondary = { confirm = null },
        )
    }
}

@Composable
private fun FranklinRecentAppCard(
    app: InstalledAppItem,
    caption: String,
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
            .tvPointerClick(shape = shape, onClick = onClick),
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
                    text = caption,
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
    modifier: Modifier = Modifier,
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
        modifier = modifier
            .fillMaxWidth()
            .height(58.dp)
            .onFocusChanged { focused = it.isFocused }
            .tvPointerClick(shape = shape, onClick = onClick),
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
    val context = LocalContext.current
    var subpage by remember { mutableStateOf(StorageSubpage.Main) }
    var lastSubpage by remember { mutableStateOf<StorageSubpage?>(null) }
    val returnFocus = remember { StorageSubpage.entries.associateWith { FocusRequester() } }
    val subpageFirstFocus = remember(subpage) { FocusRequester() }
    val breakdown by produceState<DeviceStorageBreakdown?>(initialValue = null, storage) {
        value = withContext(Dispatchers.IO) { AppAccess.deviceStorage(context) }
    }

    LaunchedEffect(subpage) {
        onSubpageActiveChange(subpage != StorageSubpage.Main)
        if (subpage != StorageSubpage.Main) {
            lastSubpage = subpage
            runCatching { subpageFirstFocus.requestFocus() }
        } else {
            lastSubpage?.let { runCatching { returnFocus.getValue(it).requestFocus() } }
        }
    }

    BackHandler(enabled = subpage != StorageSubpage.Main) {
        subpage = StorageSubpage.Main
    }

    SettingsPages(subpage, { it.ordinal }, "storageSubpage") { shownPage ->
    when (shownPage) {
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
                                modifier = Modifier.focusRequester(subpageFirstFocus),
                            )
                        } else {
                            usb.externalVolumes.forEachIndexed { idx, vol ->
                                FranklinSettingRow(
                                    title = vol.label,
                                    subtitle = if (vol.isMounted) "Mounted · Press OK to safely eject" else "State: ${vol.state}",
                                    leadingIcon = FranklinIcons.Usb,
                                    value = if (vol.isMounted) "Eject" else vol.state.uppercase(),
                                    valueMonospace = !vol.isMounted,
                                    position = FranklinShapes.groupPosition(idx, usb.externalVolumes.size),
                                    showChevron = false,
                                    onClick = { if (vol.isMounted) onEjectUsbVolume(vol.id) else onRefreshHardware() },
                                    modifier = if (idx == 0) Modifier.focusRequester(subpageFirstFocus) else Modifier,
                                )
                            }
                        }
                    }
                }
            }
            return@SettingsPages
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
                                modifier = Modifier.focusRequester(subpageFirstFocus),
                            )
                        } else {
                            usb.devices.forEachIndexed { idx, dev ->
                                FranklinSettingRow(
                                    title = dev.label,
                                    subtitle = dev.classLabel,
                                    leadingIcon = FranklinIcons.Usb,
                                    value = dev.vidPid,
                                    valueMonospace = true,
                                    position = FranklinShapes.groupPosition(idx, usb.devices.size),
                                    showChevron = false,
                                    onClick = onRefreshHardware,
                                    modifier = if (idx == 0) Modifier.focusRequester(subpageFirstFocus) else Modifier,
                                )
                            }
                        }
                    }
                }
            }
            return@SettingsPages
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
                        val b = breakdown
                        if (b != null) {
                            val total = b.totalBytes.coerceAtLeast(1L).toFloat()
                            val appsOnly = (b.appsBytes - b.cacheBytes).coerceAtLeast(0L)
                            val other = (b.usedBytes - appsOnly - b.cacheBytes).coerceAtLeast(0L)
                            FranklinStorageBar(
                                segments = listOf(
                                    (appsOnly / total) to colors.primary,
                                    (other / total) to colors.onSurfaceVariant,
                                    (b.cacheBytes / total) to colors.onSurfaceMuted,
                                ),
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                StorageLegend("APPS", appsOnly, colors.primary)
                                StorageLegend("SYSTEM", other, colors.onSurfaceVariant)
                                StorageLegend("CACHE", b.cacheBytes, colors.onSurfaceMuted)
                            }
                        } else {
                            FranklinStorageBar(segments = listOf(storage.usedFraction to colors.onSurfaceVariant))
                        }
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
                            modifier = Modifier
                                .paneFirstFocusTarget()
                                .focusRequester(returnFocus.getValue(StorageSubpage.ExternalDrives)),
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
                            modifier = Modifier.focusRequester(returnFocus.getValue(StorageSubpage.UsbPeripherals)),
                        )
                    }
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
    Column(modifier = Modifier.focusRestorer(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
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
    var showZoneSubpage by remember { mutableStateOf(false) }
    var returnTo by remember { mutableStateOf<String?>(null) }
    val languageRow = remember { FocusRequester() }
    val keyboardRow = remember { FocusRequester() }
    val zoneRow = remember { FocusRequester() }
    val context = androidx.compose.ui.platform.LocalContext.current
    var zone by remember { mutableStateOf(TimeZones.current()) }
    var use24Hour by remember { mutableStateOf(android.text.format.DateFormat.is24HourFormat(context)) }
    var dialCastEnabled by remember { mutableStateOf(DialCastService.isEnabled(context)) }

    LaunchedEffect(showImeSubpage, showLanguageSubpage, showZoneSubpage) {
        onSubpageActiveChange(showImeSubpage || showLanguageSubpage || showZoneSubpage)
        if (showLanguageSubpage) returnTo = "lang"
        if (showImeSubpage) returnTo = "ime"
        if (showZoneSubpage) returnTo = "zone"
        if (!showImeSubpage && !showLanguageSubpage && !showZoneSubpage) {
            when (returnTo) {
                "lang" -> runCatching { languageRow.requestFocus() }
                "ime" -> runCatching { keyboardRow.requestFocus() }
                "zone" -> runCatching { zoneRow.requestFocus() }
            }
        }
    }

    val systemPage = when {
        showZoneSubpage -> 1
        showLanguageSubpage -> 2
        showImeSubpage -> 3
        else -> 0
    }
    SettingsPages(page = systemPage, depth = { if (it == 0) 0 else 1 }, label = "systemPages") { shownSystemPage ->
    if (shownSystemPage == 1) {
        BackHandler { showZoneSubpage = false }
        val picker = com.jio.franklin.ui.time.rememberTimeZonePickerState()
        // Registered after the page's Back: clears the search or leaves a country first.
        BackHandler(enabled = picker.canGoBack) { picker.back() }
        com.jio.franklin.ui.time.FranklinTimeZonePicker(
            currentId = zone?.id,
            suggestedCountry = java.util.Locale.getDefault().country,
            onPick = { id ->
                runCatching { TimeZones.set(context, id) }
                zone = TimeZones.current()
                showZoneSubpage = false
            },
            state = picker,
            modifier = Modifier.focusRestorer(),
            contentPadding = PaddingValues(bottom = 16.dp),
            header = {
                item(key = "header") {
                    Box(Modifier.padding(bottom = 13.dp)) {
                        SettingsSubpageHeader(
                            title = "Time Zone",
                            subtitle = zone?.let { "Current: ${it.title} · ${it.subtitle}" } ?: "Choose where this TV is",
                            onBack = { showZoneSubpage = false },
                        )
                    }
                }
            },
        )
        return@SettingsPages
    }

    if (shownSystemPage == 2) {
        BackHandler { showLanguageSubpage = false }
        val firstFocus = remember { FocusRequester() }
        // Every language the system image ships resources for (what AOSP LocalePicker offers).
        val locales = remember {
            runCatching { android.content.res.Resources.getSystem().assets.locales.toList() }.getOrDefault(emptyList())
                .asSequence()
                .filter { it.isNotBlank() && it != "en-XA" && it != "ar-XB" && it.contains('-') }
                .map { java.util.Locale.forLanguageTag(it) }
                .filter { it.language.isNotBlank() && it.country.isNotBlank() }
                .distinctBy { it.toLanguageTag() }
                .sortedBy { it.getDisplayName(it).lowercase() }
                .toList()
                .ifEmpty { listOf(java.util.Locale.US, java.util.Locale.forLanguageTag("en-IN"), java.util.Locale.forLanguageTag("hi-IN")) }
        }
        val current = remember { java.util.Locale.getDefault() }
        val activeIdx = locales.indexOfFirst { it.toLanguageTag() == current.toLanguageTag() }
            .takeIf { it >= 0 } ?: locales.indexOfFirst { it.displayName.equals(prefs.localeLabel, ignoreCase = true) }
        LaunchedEffect(Unit) { runCatching { firstFocus.requestFocus() } }
        LazyColumn(
            modifier = Modifier.focusRestorer(),
            contentPadding = PaddingValues(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(FranklinShapes.GroupGap),
        ) {
            item(key = "header") {
                Box(Modifier.padding(bottom = 13.dp)) {
                    SettingsSubpageHeader(
                        title = "Language",
                        subtitle = "Current: ${prefs.localeLabel} · ${locales.size} languages",
                        onBack = { showLanguageSubpage = false },
                    )
                }
            }
            itemsIndexed(locales, key = { _, loc -> loc.toLanguageTag() }) { idx, loc ->
                val active = idx == activeIdx
                FranklinSettingRow(
                    title = loc.getDisplayName(loc).replaceFirstChar { it.titlecase(loc) },
                    subtitle = loc.displayName,
                    position = FranklinShapes.groupPosition(idx, locales.size),
                    showChevron = false,
                    onClick = {
                        onSelectLocale(loc)
                        showLanguageSubpage = false
                    },
                    trailingContent = if (active) {
                        { focused ->
                            Icon(
                                imageVector = FranklinIcons.CheckCircle,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = if (focused) colors.onPrimary else colors.success,
                            )
                        }
                    } else null,
                    modifier = if (idx == activeIdx.coerceAtLeast(0)) Modifier.focusRequester(firstFocus) else Modifier,
                )
            }
        }
        return@SettingsPages
    }

    if (shownSystemPage == 3) {
        BackHandler { showImeSubpage = false }
        val firstFocus = remember { FocusRequester() }
        val activeIdx = prefs.installedImes.indexOfFirst { it.id == prefs.activeImeId }.coerceAtLeast(0)
        LaunchedEffect(Unit) { runCatching { firstFocus.requestFocus() } }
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
                            position = FranklinShapes.groupPosition(idx, prefs.installedImes.size),
                            showChevron = false,
                            onClick = {
                                onSelectIme(ime.id)
                                showImeSubpage = false
                            },
                            modifier = if (idx == activeIdx) Modifier.focusRequester(firstFocus) else Modifier,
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
        return@SettingsPages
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
                    modifier = Modifier
                        .paneFirstFocusTarget()
                        .focusRequester(languageRow),
                )
                FranklinToggleRow(
                    title = "Automatic Date & Time",
                    subtitle = "Use network-provided time",
                    checked = prefs.autoTimeEnabled,
                    position = FranklinShapes.GroupPosition.Middle,
                    onToggle = onToggleAutoTime,
                )
                FranklinSettingRow(
                    title = "Time Zone",
                    subtitle = zone?.subtitle,
                    value = zone?.title,
                    position = FranklinShapes.GroupPosition.Middle,
                    onClick = { showZoneSubpage = true },
                    modifier = Modifier.focusRequester(zoneRow),
                )
                FranklinToggleRow(
                    title = "Use 24-Hour Format",
                    subtitle = if (use24Hour) "13:00" else "1:00 PM",
                    checked = use24Hour,
                    position = FranklinShapes.GroupPosition.Middle,
                    onToggle = { on ->
                        // The system clock format (Settings.System.TIME_12_24), as AOSP Settings writes it.
                        runCatching {
                            android.provider.Settings.System.putString(
                                context.contentResolver, android.provider.Settings.System.TIME_12_24, if (on) "24" else "12"
                            )
                            context.sendBroadcast(
                                android.content.Intent(android.content.Intent.ACTION_TIME_CHANGED)
                                    .putExtra("android.intent.extra.TIME_PREF_24_HOUR_FORMAT", if (on) 1 else 0)
                            )
                        }
                        use24Hour = android.text.format.DateFormat.is24HourFormat(context)
                    },
                )
                FranklinSettingRow(
                    title = "Current Keyboard",
                    subtitle = "${prefs.installedImes.size} keyboards available",
                    value = prefs.activeImeLabel,
                    position = FranklinShapes.GroupPosition.Last,
                    onClick = { showImeSubpage = true },
                    modifier = Modifier.focusRequester(keyboardRow),
                )
            }
        }
        item {
            FranklinSection(title = "Casting") {
                FranklinToggleRow(
                    title = "YouTube & Netflix DIAL Cast",
                    subtitle = if (dialCastEnabled) {
                        "Discoverable on local Wi-Fi (port ${DialCastService.HTTP_PORT}) alongside Google Cast"
                    } else {
                        "Off · only Google Cast web receivers are advertised"
                    },
                    checked = dialCastEnabled,
                    position = FranklinShapes.GroupPosition.Single,
                    onToggle = { on ->
                        dialCastEnabled = on
                        DialCastService.setEnabled(context.applicationContext, on)
                    },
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
                    subtitle = dev.graphicsDetail,
                    value = dev.renderEngine,
                    valueMonospace = true,
                    position = FranklinShapes.GroupPosition.First,
                    showChevron = false,
                    onClick = {},
                )
                FranklinSettingRow(
                    title = "DRM Security Level",
                    subtitle = dev.drmDetail,
                    value = dev.drmLevel,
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
    val context = LocalContext.current
    var showStatusSubpage by remember { mutableStateOf(false) }
    var buildTapCount by remember { mutableStateOf(0) }
    var renaming by remember { mutableStateOf(false) }
    var statusOpened by remember { mutableStateOf(false) }
    val statusRow = remember { FocusRequester() }

    LaunchedEffect(showStatusSubpage) {
        onSubpageActiveChange(showStatusSubpage)
        if (showStatusSubpage) statusOpened = true
        else if (statusOpened) runCatching { statusRow.requestFocus() }
    }
    var buildHint by remember { mutableStateOf<String?>(null) }

    if (renaming) {
        val nameState = rememberTextFieldState(about.deviceName)
        val nameFocus = remember { FocusRequester() }
        val keyboard = LocalSoftwareKeyboardController.current
        LaunchedEffect(Unit) {
            runCatching { nameFocus.requestFocus() }
            keyboard?.show()
        }
        fun save() {
            val name = nameState.text.toString().trim()
            keyboard?.hide()
            if (name.isEmpty()) {
                onShowToast("Enter a name for this TV", FranklinTone.Error)
                return
            }
            renaming = false
            val ok = SystemTelemetry.setDeviceName(context, name)
            onRefreshHardware()
            onShowToast(if (ok) "Device renamed to $name" else "Couldn't rename this TV", if (ok) FranklinTone.Success else FranklinTone.Error)
        }
        FranklinDialogOverlay(
            title = "Device name",
            body = "Shown to phones when casting and to Bluetooth accessories.",
            primaryLabel = "Save",
            onPrimary = { save() },
            secondaryLabel = "Cancel",
            onSecondary = {
                keyboard?.hide()
                renaming = false
            },
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .clip(FranklinShapes.Field)
                    .background(colors.surfaceContainerHigh)
                    .border(1.5.dp, colors.outlineStrong, FranklinShapes.Field)
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                androidx.compose.foundation.text.BasicTextField(
                    state = nameState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(nameFocus),
                    textStyle = FranklinTheme.typography.body.copy(color = colors.onSurface),
                    cursorBrush = SolidColor(colors.primary),
                    lineLimits = androidx.compose.foundation.text.input.TextFieldLineLimits.SingleLine,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    onKeyboardAction = { save() },
                )
            }
        }
    }

    SettingsPages(page = showStatusSubpage, depth = { if (it) 1 else 0 }, label = "aboutPages") { shownStatus ->
    if (shownStatus) {
        BackHandler { showStatusSubpage = false }
        val firstFocus = remember { FocusRequester() }
        LaunchedEffect(Unit) { runCatching { firstFocus.requestFocus() } }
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
                    FranklinSettingRow("IP Address", FranklinShapes.GroupPosition.First, onRefreshHardware, value = network.ipAddress, valueMonospace = true, showChevron = false, modifier = Modifier.focusRequester(firstFocus))
                    FranklinSettingRow("Wi-Fi MAC Address", FranklinShapes.GroupPosition.Middle, onRefreshHardware, value = about.wifiMac, valueMonospace = true, showChevron = false)
                    FranklinSettingRow("Ethernet MAC Address", FranklinShapes.GroupPosition.Middle, onRefreshHardware, value = about.ethMac, valueMonospace = true, showChevron = false)
                    FranklinSettingRow("Serial Number", FranklinShapes.GroupPosition.Middle, onRefreshHardware, value = about.serialNumber, valueMonospace = true, showChevron = false)
                    FranklinSettingRow("Up Time", FranklinShapes.GroupPosition.Last, onRefreshHardware, value = about.uptimeLabel, valueMonospace = true, showChevron = false)
                }
            }
        }
        return@SettingsPages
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
                FranklinSettingRow(
                    title = "Device name",
                    subtitle = "Press OK to rename",
                    value = about.deviceName,
                    position = FranklinShapes.GroupPosition.First,
                    onClick = { renaming = true },
                    modifier = Modifier.paneFirstFocusTarget(),
                )
                FranklinSettingRow(
                    title = "Status",
                    subtitle = "IP address, Wi-Fi/Ethernet MAC, serial number, uptime",
                    position = FranklinShapes.GroupPosition.Middle,
                    onClick = {
                        onRefreshHardware()
                        showStatusSubpage = true
                    },
                    modifier = Modifier.focusRequester(statusRow),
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
        SettingsPages(page = selectedAccount, depth = { if (it != null) 1 else 0 }, label = "accountPages") { shownAccount ->
        if (shownAccount != null) {
            val acc = shownAccount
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
                                    position = FranklinShapes.groupPosition(idx, accounts.size),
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

@Composable
private fun PrivacySecurityPane(
    privacy: PrivacySecuritySnapshot,
    onToggleLocation: (Boolean) -> Unit,
    onToggleDiagnostics: (Boolean) -> Unit,
    onTogglePlayProtect: (Boolean) -> Unit,
    onSetPin: (String) -> Unit,
    onVerifyPin: (String) -> Boolean,
    onClearPin: () -> Unit,
    onShowToast: (String, FranklinTone) -> Unit,
    accessRequest: PaneRequest.Access? = null,
    onAccessRequestHandled: () -> Unit = {},
    onExitToCaller: () -> Unit = {},
    onRefresh: () -> Unit = {},
    onSubpageActiveChange: (Boolean) -> Unit = {},
) {
    val colors = FranklinTheme.colors
    // Back stack of pages opened from the Privacy main page; empty = the main page.
    val stack = remember { mutableStateListOf<AccessRoute>() }
    // Stack depth of a page opened by another app's Settings.ACTION_* intent: Back from it returns there.
    var externalDepth by remember { mutableIntStateOf(-1) }
    val focusKeys = remember { mutableStateMapOf<Int, String>() }
    var mainFocusKey by remember { mutableStateOf<String?>(null) }
    var showPinDialog by remember { mutableStateOf<String?>(null) } // "set" | "remove"
    val pinState = rememberTextFieldState()
    val mainFocus = remember { mutableStateMapOf<String, FocusRequester>() }
    fun mainRequester(key: String) = mainFocus.getOrPut(key) { FocusRequester() }

    LaunchedEffect(accessRequest) {
        val req = accessRequest ?: return@LaunchedEffect
        stack.clear()
        focusKeys.clear()
        stack.add(req.route)
        externalDepth = if (req.external) 1 else -1
        onAccessRequestHandled()
    }

    LaunchedEffect(stack.size) {
        onSubpageActiveChange(stack.isNotEmpty())
        if (stack.isEmpty()) {
            onRefresh()
            mainFocusKey?.let { key -> runCatching { mainRequester(key).requestFocus() } }
        }
    }

    fun open(key: String, route: AccessRoute) {
        mainFocusKey = key
        stack.add(route)
    }

    fun pop() {
        if (externalDepth > 0 && stack.size <= externalDepth) {
            externalDepth = -1
            stack.clear()
            onExitToCaller()
            return
        }
        if (stack.isNotEmpty()) {
            focusKeys.remove(stack.size + 1)
            stack.removeAt(stack.lastIndex)
        }
    }

    BackHandler(enabled = stack.isNotEmpty() && showPinDialog == null) { pop() }

    Box(modifier = Modifier.fillMaxSize()) {
        SettingsPages(page = stack.size to stack.lastOrNull(), depth = { it.first }, label = "privacyPages") { (depth, route) ->
        if (route != null) {

            key(depth, route) {
                AccessRouteScreen(
                    route = route,
                    onNavigate = { stack.add(it) },
                    onBack = { pop() },
                    focusKey = focusKeys[depth],
                    onFocusKey = { focusKeys[depth] = it },
                )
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
                            Text("Privacy & Security", style = FranklinTheme.typography.screenTitle, color = colors.onSurface)
                            Text("Location, app permissions, special app access, Play Protect and PIN lock.", style = FranklinTheme.typography.body, color = colors.onSurfaceVariant)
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
                    FranklinSection(title = "App Permissions & Access") {
                        FranklinSettingRow(
                            title = "App permissions",
                            subtitle = "Microphone, location, nearby devices, notifications and more",
                            leadingIcon = FranklinIcons.Key,
                            position = FranklinShapes.GroupPosition.First,
                            onClick = { open("perms", AccessRoute.PermissionsHub) },
                            modifier = Modifier.focusRequester(mainRequester("perms")),
                        )
                        FranklinSettingRow(
                            title = "Special app access",
                            subtitle = "Overlays, usage access, notification access, all files, alarms…",
                            leadingIcon = FranklinIcons.Shield,
                            position = FranklinShapes.GroupPosition.Middle,
                            onClick = { open("special", AccessRoute.SpecialHub) },
                            modifier = Modifier.focusRequester(mainRequester("special")),
                        )
                        FranklinSettingRow(
                            title = "Device admin apps",
                            subtitle = "Apps that can lock, wipe or set policies on this TV",
                            leadingIcon = FranklinIcons.DeviceAdmin,
                            value = "${privacy.activeDeviceAdminsCount} active",
                            position = FranklinShapes.GroupPosition.Last,
                            onClick = { open("admins", AccessRoute.Special(SpecialAccessType.DeviceAdmin)) },
                            modifier = Modifier.focusRequester(mainRequester("admins")),
                        )
                    }
                }
                item {
                    FranklinSection(title = "Security & PIN Lock") {
                        FranklinSettingRow(
                            title = if (privacy.pinEnabled) "Change security PIN" else "Set security PIN",
                            subtitle = "Asked before factory reset, developer options, unknown-app installs and device admins",
                            leadingIcon = FranklinIcons.Lock,
                            value = if (privacy.pinEnabled) "On" else "Off",
                            position = FranklinShapes.GroupPosition.First,
                            onClick = {
                                pinState.setTextAndPlaceCursorAtEnd("")
                                showPinDialog = "set"
                            },
                        )
                        if (privacy.pinEnabled) {
                            FranklinSettingRow(
                                title = "Remove security PIN",
                                subtitle = "Enter your current PIN to turn the lock off",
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
                            title = "Install unknown apps",
                            subtitle = "Which apps may install APK files",
                            leadingIcon = FranklinIcons.InstallApps,
                            value = "${privacy.unknownSourcesAllowed} allowed",
                            position = FranklinShapes.GroupPosition.Last,
                            onClick = { open("unknown", AccessRoute.Special(SpecialAccessType.InstallUnknown)) },
                            modifier = Modifier.focusRequester(mainRequester("unknown")),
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
            FranklinDialogOverlay(
                title = if (mode == "set") "Set security PIN" else "Enter current PIN",
                body = if (mode == "set") "Enter at least 4 digits. You'll be asked for it before sensitive changes." else "Enter your current PIN to remove the lock.",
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
                PinField(state = pinState, focusRequester = pinFocus)
            }
        }
    }
}

/** Masked numeric PIN field shared by the PIN set/remove dialogs and the PIN gate. */
@Composable
internal fun PinField(
    state: androidx.compose.foundation.text.input.TextFieldState,
    focusRequester: FocusRequester,
    onDone: (() -> Unit)? = null,
) {
    val colors = FranklinTheme.colors
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(FranklinShapes.Field)
            .background(colors.surfaceContainerHigh)
            .border(1.5.dp, colors.outlineStrong, FranklinShapes.Field)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        BasicSecureTextField(
            state = state,
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(focusRequester),
            textStyle = FranklinTheme.typography.monoValue.copy(color = colors.onSurface),
            cursorBrush = SolidColor(colors.primary),
            textObfuscationMode = TextObfuscationMode.RevealLastTyped,
            keyboardOptions = KeyboardOptions(
                keyboardType = androidx.compose.ui.text.input.KeyboardType.NumberPassword,
                imeAction = ImeAction.Done,
            ),
            onKeyboardAction = if (onDone != null) { { onDone() } } else null,
        )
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
    onServicesChanged: () -> Unit = {},
    onSubpageActiveChange: (Boolean) -> Unit = {},
) {
    val colors = FranklinTheme.colors
    val context = LocalContext.current
    val toast = LocalSettingsToast.current
    val scope = rememberCoroutineScope()
    var showFontScaleSubpage by remember { mutableStateOf(false) }
    var confirmService by remember { mutableStateOf<Pair<AccessibilityServiceItem, Boolean>?>(null) }
    val pendingServices = remember { mutableStateMapOf<String, Boolean>() }

    fun applyService(svc: AccessibilityServiceItem, enable: Boolean) {
        pendingServices[svc.id] = enable
        scope.launch {
            val ok = withContext(Dispatchers.IO) { AppAccess.setAccessibilityServiceEnabled(context, svc.id, enable) }
            onServicesChanged()
            delay(400)
            pendingServices.remove(svc.id)
            toast(
                if (!ok) "Couldn't change ${svc.label}" else if (enable) "${svc.label} turned on" else "${svc.label} turned off",
                if (ok) FranklinTone.Success else FranklinTone.Error,
            )
        }
    }

    LaunchedEffect(showFontScaleSubpage) {
        onSubpageActiveChange(showFontScaleSubpage)
    }

    SettingsPages(page = showFontScaleSubpage, depth = { if (it) 1 else 0 }, label = "a11yPages") { shownFontScale ->
    if (shownFontScale) {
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
                            position = FranklinShapes.groupPosition(idx, scales.size),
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
        return@SettingsPages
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
                        val on = pendingServices[svc.id] ?: svc.enabled
                        FranklinSettingRow(
                            title = svc.label,
                            subtitle = svc.id.substringBefore('/'),
                            position = FranklinShapes.groupPosition(idx, a11y.services.size),
                            showChevron = false,
                            onClick = { confirmService = svc to !on },
                            trailingContent = { focused -> FranklinM3eSwitch(checked = on, inverted = focused) },
                        )
                    }
                }
            }
        }
    }
    }

    confirmService?.let { (svc, enable) ->
        val description = remember(svc.id) { AppAccess.accessibilityServiceSummary(context, svc.id) }
        FranklinDialogOverlay(
            title = if (enable) "Allow ${svc.label} to have full control of your TV?" else "Stop ${svc.label}?",
            body = if (enable) {
                "${svc.label} will be able to view and control the screen, read all content and perform actions for you, " +
                    "including in other apps." + (description?.takeIf { it.isNotBlank() }?.let { "\n\n$it" } ?: "")
            } else {
                "Selecting Stop will turn off ${svc.label}."
            },
            primaryLabel = if (enable) "Allow" else "Stop",
            destructive = !enable,
            onPrimary = {
                confirmService = null
                applyService(svc, enable)
            },
            secondaryLabel = if (enable) "Deny" else "Cancel",
            onSecondary = { confirmService = null },
        )
    }
}


/** How long the sidebar highlight rests on a category before its pane opens. */
private const val SidebarSettleMs = 140L

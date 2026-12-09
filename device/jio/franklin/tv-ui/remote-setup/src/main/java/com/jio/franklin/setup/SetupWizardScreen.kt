package com.jio.franklin.setup

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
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
import com.jio.franklin.ui.motion.FranklinNoStagger
import com.jio.franklin.ui.motion.FranklinStaggerHost
import com.jio.franklin.ui.motion.franklinEnter
import com.jio.franklin.ui.theme.FranklinShapes
import com.jio.franklin.ui.theme.FranklinTheme
import com.jio.franklin.ui.time.FranklinTimeZonePicker
import com.jio.franklin.ui.time.TimeZones
import com.jio.franklin.ui.time.rememberTimeZonePickerState
import kotlinx.coroutines.delay

/** Order follows Google TV setup: remote, welcome/language, network, account, privacy, done. */
enum class SetupStep { RemotePairing, Language, Wifi, GoogleSignIn, Privacy, Ready }

data class SetupWizardUiState(
    val step: SetupStep = SetupStep.RemotePairing,
    val currentLanguage: LanguageChoice? = null,
    val languages: List<LanguageChoice> = emptyList(),
    /** English (India): the box is sold in India, so it is offered first ("Recommended"). */
    val recommendedLanguage: LanguageChoice? = null,
    /** True once a language/region was chosen in this run (focus then returns to it). */
    val languagePicked: Boolean = false,
    /** Set while the region list of one language is shown (TvSettings CountryPickerFragment). */
    val regionsFor: LanguageChoice? = null,
    val regions: List<LanguageChoice> = emptyList(),
    val locationEnabled: Boolean = false,
    val autoTimeEnabled: Boolean = true,
    val gappsAvailable: Boolean = false,
    val signedInAccount: String? = null,
    val googleSignInBusy: Boolean = false,
)

/**
 * One screen of the wizard, sub-pages included (a language's region list, the time zone list).
 * The page carries the data it shows, so a page that is sliding OUT keeps drawing what it showed
 * instead of re-reading live state: picking a region used to flip the outgoing page back to the
 * language list for the length of the transition, which read as the region step repeating.
 */
private data class SetupPage(
    val step: SetupStep,
    val regionParent: LanguageChoice? = null,
    val regions: List<LanguageChoice> = emptyList(),
    val pickingZone: Boolean = false,
) {
    /** Order in the flow; a page with a larger value is "forward". */
    val depth: Int get() = step.ordinal * 2 + if (regionParent != null || pickingZone) 1 else 0
}

/** How far a page travels as it steps in (the outgoing one drifts half of it). */
private val PageStepDistance = 48.dp

/** Waits a frame (so a page that just entered is laid out), then focuses [requester]. */
private suspend fun focusAfterLayout(requester: FocusRequester) {
    withFrameNanos { }
    runCatching { requester.requestFocus() }
}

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
    val colors = FranklinTheme.colors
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

    // The time zone list is a sub-page of Location & time; leaving the step closes it.
    var pickingZone by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(step) { if (step != SetupStep.Privacy) pickingZone = false }

    val page = SetupPage(
        step = step,
        regionParent = wizardState.regionsFor.takeIf { step == SetupStep.Language },
        regions = if (step == SetupStep.Language && wizardState.regionsFor != null) wizardState.regions else emptyList(),
        pickingZone = pickingZone && step == SetupStep.Privacy,
    )

    // Back goes to the previous page, as in Google TV setup. (The time zone picker registers its
    // own handlers for clearing a search or leaving a country; they run first.)
    BackHandler(enabled = step != SetupStep.RemotePairing) {
        when {
            page.pickingZone -> pickingZone = false
            page.regionParent != null -> onCloseRegions()
            else -> onGoToStep(previous(step))
        }
    }

    val transition = updateTransition(targetState = page, label = "setupPage")
    val stepPx = with(LocalDensity.current) { PageStepDistance.roundToPx() }

    // One opaque surface behind every page: the cross-fade between two pages never shows the
    // window (black) through. While a page is moving, D-pad keys wait so focus never lands on the
    // page that is leaving; Back still goes through.
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.surface)
            .onPreviewKeyEvent { transition.isRunning && it.key != Key.Back },
    ) {
        transition.AnimatedContent(
            transitionSpec = {
                FranklinMotion.pageStep(forward = targetState.depth >= initialState.depth, distancePx = stepPx) using null
            },
            contentKey = { it },
        ) { shown ->
            FranklinStaggerHost {
                when (shown.step) {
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
                        page = shown,
                        state = wizardState,
                        onSelect = onSelectLanguage,
                    )

                    SetupStep.Wifi -> WifiStep(
                        wifi = wifiState,
                        onVisible = onWifiVisible,
                        onScan = onScanWifi,
                        onConnect = onConnectWifi,
                        onClearFailure = onClearWifiFailure,
                        onContinue = { onGoToStep(next(SetupStep.Wifi)) },
                    )

                    SetupStep.GoogleSignIn -> GoogleStep(
                        state = wizardState,
                        online = wifiState.internetValidated,
                        onSignIn = onLaunchGoogleSignIn,
                        onContinue = { onGoToStep(next(SetupStep.GoogleSignIn)) },
                    )

                    SetupStep.Privacy -> if (shown.pickingZone) {
                        TimeZoneStep(
                            country = wizardState.currentLanguage?.locale?.country.orEmpty(),
                            onPicked = { pickingZone = false },
                        )
                    } else {
                        PrivacyStep(
                            state = wizardState,
                            onToggleLocation = onToggleLocation,
                            onToggleAutoTime = onToggleAutoTime,
                            onPickZone = { pickingZone = true },
                            onBack = { onGoToStep(previous(SetupStep.Privacy)) },
                            onContinue = { onGoToStep(SetupStep.Ready) },
                        )
                    }

                    SetupStep.Ready -> ReadyStep(
                        state = wizardState,
                        wifi = wifiState,
                        remotePaired = btState.activeDeviceName != null || btState.pairedDevices.isNotEmpty(),
                        onFinish = onFinishSetup,
                    )
                }
            }
        }

        // The progress header stays put across the numbered steps (it is not part of the moving
        // page); only its fill advances.
        AnimatedVisibility(
            visible = stepNumber > 0,
            enter = fadeIn(FranklinMotion.quick()),
            exit = fadeOut(FranklinMotion.instant()),
            modifier = Modifier.padding(start = SetupScreenMarginHorizontal, top = SetupScreenMarginVertical),
        ) {
            StepProgress(step = stepNumber.coerceAtLeast(1), total = flow.size)
        }
    }
}

/** "STEP n OF m" over a segmented bar; the fill moves on the standard curve, read in draw only. */
@Composable
private fun StepProgress(step: Int, total: Int) {
    val colors = FranklinTheme.colors
    val fill by animateFloatAsState(
        targetValue = step.toFloat(),
        animationSpec = FranklinMotion.base(),
        label = "setupProgress",
    )
    Column(
        modifier = Modifier
            .width(SetupProgressWidth)
            .height(SetupProgressHeight),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = "STEP $step OF $total",
            style = FranklinTheme.typography.monoTag,
            color = colors.onSurfaceMuted,
        )
        val track = colors.surfaceContainerHigh
        val active = colors.primary
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .drawBehind {
                    val gap = 4.dp.toPx()
                    val segW = (size.width - gap * (total - 1)) / total
                    val r = CornerRadius(size.height / 2f)
                    val f = fill
                    for (i in 0 until total) {
                        val x = i * (segW + gap)
                        drawRoundRect(track, Offset(x, 0f), Size(segW, size.height), r)
                        val part = (f - i).coerceIn(0f, 1f)
                        if (part > 0f) drawRoundRect(active, Offset(x, 0f), Size(segW * part, size.height), r)
                    }
                },
        )
    }
}

@Composable
private fun LanguageStep(
    page: SetupPage,
    state: SetupWizardUiState,
    onSelect: (LanguageChoice) -> Unit,
) {
    val regionParent = page.regionParent
    SetupTwoPaneShell(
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
        val recommendedCountry = TimeZones.RECOMMENDED_COUNTRY

        // Rows: region list (India first as "Recommended"), or "Recommended" (English (India)) +
        // "Suggested" + "All languages" (Settings / Google TV setup sections).
        val sections: List<Pair<String, List<LanguageChoice>>> = if (regionParent != null) {
            val india = page.regions.filter { it.locale.country == recommendedCountry }
            listOf(
                "Recommended" to india,
                regionParent.label to page.regions.filterNot { it.locale.country == recommendedCountry },
            )
        } else {
            val recommended = state.recommendedLanguage?.takeIf { it.tag != current?.tag }
            // LocaleStore suggests script variants of the same locale (ur-IN / ur-Arab-IN, ...)
            // that read identically; one row each.
            val suggested = buildList {
                current?.let { add(it) }
                state.languages.filter { it.suggested && it.tag != current?.tag && it.tag != recommended?.tag }.forEach { add(it) }
            }.distinctBy { it.label to it.subtitle }
            listOf(
                "Recommended" to listOfNotNull(recommended),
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

        // Focus: until a language is chosen in this run, the recommended (India) row; after that,
        // the current language / region. Otherwise the first row.
        val all = sections.flatMap { it.second }
        val recommendedRow = sections.firstOrNull { it.first == "Recommended" }?.second?.firstOrNull()
        val focusKey = (if (!state.languagePicked) recommendedRow?.tag else null)
            ?: all.firstOrNull { isCurrent(it) }?.tag
            ?: all.firstOrNull()?.tag
        LaunchedEffect(regionParent?.tag, state.languages.isEmpty()) {
            var index = 0
            run {
                sections.forEach { (_, rows) ->
                    index++ // header
                    rows.forEach { if (it.tag == focusKey) return@run; index++ }
                }
            }
            runCatching { listState.scrollToItem((index - 1).coerceAtLeast(0)) }
            focusAfterLayout(focus)
        }

        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f, fill = false)
                .setupListEdges()
                .focusRestorer(),
            contentPadding = SetupListPadding,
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
            if (state.languages.isEmpty() && regionParent == null && all.isEmpty()) {
                item(key = "loading") {
                    FranklinSettingRow(
                        title = "Loading languages…",
                        position = FranklinShapes.GroupPosition.Single,
                        showChevron = false,
                        onClick = {},
                        modifier = Modifier.focusRequester(focus),
                    )
                }
            }
        }
    }
}

/** The screen's side margin. */
private val SetupScreenMarginHorizontal = 58.dp

/** The persistent progress header: "STEP n OF m" (14sp line) + 8dp + 4dp bar. */
private val SetupProgressWidth = 156.dp
private val SetupProgressHeight = 26.dp

/** The screen's top and bottom margin (outside the lists, which scroll into it). */
private val SetupScreenMarginVertical = 48.dp

/** A list's padding: it starts and ends at the screen margin, but scrolls on to the screen edge. */
private val SetupListPadding = PaddingValues(top = SetupScreenMarginVertical, bottom = SetupScreenMarginVertical)

/** Fades a list out at the top and bottom screen edges, so rows scroll away instead of being cut. */
private fun Modifier.setupListEdges(): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        val h = size.height
        if (h <= 0f) return@drawWithContent
        val top = (32.dp.toPx() / h).coerceAtMost(0.3f)
        val bottom = (56.dp.toPx() / h).coerceAtMost(0.3f)
        drawRect(
            brush = Brush.verticalGradient(
                0f to Color.Transparent, top to Color.Black, 1f - bottom to Color.Black, 1f to Color.Transparent,
            ),
            blendMode = BlendMode.DstIn,
        )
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
    val continueFocus = remember { FocusRequester() }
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
    // Focus on arrival: the first network, or (while the scan has found nothing yet) the
    // Continue / Skip button, so OK always does something. When networks appear later, focus moves
    // to the first one once.
    LaunchedEffect(hasRows) {
        if (initialFocusDone) return@LaunchedEffect
        if (hasRows) {
            initialFocusDone = true
            focusAfterLayout(firstRowFocus)
        } else {
            focusAfterLayout(continueFocus)
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        SetupTwoPaneShell(
            icon = FranklinIcons.Wifi,
            title = "Connect to Wi-Fi",
            description = "Connect to the internet to sign in with Google, install apps from Play Store, and stream.",
        ) {
            LazyColumn(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .setupListEdges()
                    .focusRestorer(),
                // Buttons follow this list: they keep the screen's bottom margin below them.
                contentPadding = PaddingValues(top = SetupScreenMarginVertical, bottom = 8.dp),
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

            FranklinButtonGroup(modifier = Modifier.fillMaxWidth().padding(bottom = SetupScreenMarginVertical)) {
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
                    modifier = Modifier
                        .weight(1.2f)
                        .focusRequester(continueFocus),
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
    state: SetupWizardUiState,
    online: Boolean,
    onSignIn: () -> Unit,
    onContinue: () -> Unit,
) {
    val colors = FranklinTheme.colors
    val primaryFocus = remember { FocusRequester() }
    val skipFocus = remember { FocusRequester() }
    // Focus: Sign in when it can be used, otherwise Continue / Skip.
    val signInUsable = state.signedInAccount == null && online && !state.googleSignInBusy
    LaunchedEffect(state.signedInAccount != null, signInUsable) {
        focusAfterLayout(if (state.signedInAccount != null || signInUsable) primaryFocus else skipFocus)
    }
    SetupTwoPaneShell(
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
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(primaryFocus),
                )
            } else {
                FranklinConnectedButton(
                    text = if (state.googleSignInBusy) "Opening…" else "Sign in",
                    position = FranklinShapes.GroupPosition.First,
                    enabled = online && !state.googleSignInBusy,
                    onClick = onSignIn,
                    modifier = Modifier
                        .weight(1.3f)
                        .focusRequester(primaryFocus),
                )
                FranklinConnectedButton(
                    text = "Skip",
                    position = FranklinShapes.GroupPosition.Last,
                    onClick = onContinue,
                    modifier = Modifier
                        .weight(0.7f)
                        .focusRequester(skipFocus),
                )
            }
        }
    }
}

@Composable
private fun PrivacyStep(
    state: SetupWizardUiState,
    onToggleLocation: (Boolean) -> Unit,
    onToggleAutoTime: (Boolean) -> Unit,
    onPickZone: () -> Unit,
    onBack: () -> Unit,
    onContinue: () -> Unit,
) {
    // Read when the page is composed: TimeZones.set updates this process's zone at once, so
    // coming back from the picker shows the zone just chosen.
    val zone = remember { TimeZones.current() }
    val zoneRow = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusAfterLayout(zoneRow) }
    SetupTwoPaneShell(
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
                onClick = onPickZone,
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

/** The time zone list (shared with Settings): Recommended (India), countries A–Z, search. */
@Composable
private fun TimeZoneStep(
    country: String,
    onPicked: () -> Unit,
) {
    val context = LocalContext.current
    val picker = rememberTimeZonePickerState()
    val currentId = remember { TimeZones.current()?.id }
    // Registered after the wizard's Back: clears the search or leaves a country first.
    BackHandler(enabled = picker.canGoBack) { picker.back() }
    SetupTwoPaneShell(
        icon = FranklinIcons.Globe,
        title = "Time zone",
        description = "Choose where this TV is, so the clock and TV guide show your local time.",
    ) {
        FranklinTimeZonePicker(
            currentId = currentId,
            suggestedCountry = country,
            onPick = { id ->
                runCatching { TimeZones.set(context, id) }
                onPicked()
            },
            state = picker,
            modifier = Modifier
                .weight(1f, fill = false)
                .setupListEdges()
                .focusRestorer(),
            contentPadding = SetupListPadding,
        )
    }
}

@Composable
private fun ReadyStep(
    state: SetupWizardUiState,
    wifi: WifiUiState,
    remotePaired: Boolean,
    onFinish: () -> Unit,
) {
    val startFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusAfterLayout(startFocus) }
    SetupTwoPaneShell(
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

/**
 * The numbered steps' layout: header on the left (space reserved for the persistent progress
 * header drawn by [SetupWizardScreen]), content on the right. The page itself slides as one; in
 * it, the icon, the title and the content arrive one after another (staggered entrance).
 */
@Composable
private fun SetupTwoPaneShell(
    icon: ImageVector,
    title: String,
    description: String,
    rightContent: @Composable ColumnScope.() -> Unit,
) {
    val colors = FranklinTheme.colors
    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = SetupScreenMarginHorizontal),
        horizontalArrangement = Arrangement.spacedBy(56.dp),
    ) {
        Column(
            modifier = Modifier
                .width(344.dp)
                .fillMaxHeight()
                .padding(vertical = SetupScreenMarginVertical),
            verticalArrangement = Arrangement.spacedBy(28.dp),
        ) {
            Spacer(modifier = Modifier.height(SetupProgressHeight))

            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Box(
                    modifier = Modifier
                        .franklinEnter()
                        .size(48.dp)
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
                    modifier = Modifier.franklinEnter(),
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

        // No vertical margin here: lists run to the screen edge and fade out there (setupListEdges,
        // SetupListPadding) instead of stopping short with their last row cut by the margin.
        // The right side arrives as one block (its rows don't stagger on their own).
        Column(
            modifier = Modifier
                .franklinEnter()
                .weight(1f)
                .fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically),
        ) {
            FranklinNoStagger {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically),
                    content = rightContent,
                )
            }
        }
    }
}

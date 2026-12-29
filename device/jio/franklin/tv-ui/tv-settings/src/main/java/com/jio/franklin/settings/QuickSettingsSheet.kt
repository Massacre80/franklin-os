package com.jio.franklin.settings

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.jio.franklin.ui.bluetooth.AccessoryCategory
import com.jio.franklin.ui.bluetooth.BluetoothAccessory
import com.jio.franklin.ui.bluetooth.BluetoothUiState
import com.jio.franklin.ui.components.FranklinButtonGroup
import com.jio.franklin.ui.components.FranklinConnectedButton
import com.jio.franklin.ui.components.FranklinDialogOverlay
import com.jio.franklin.ui.components.FranklinIconButton
import com.jio.franklin.ui.components.FranklinInitialFocusEffect
import com.jio.franklin.ui.components.FranklinSection
import com.jio.franklin.ui.components.FranklinSettingRow
import com.jio.franklin.ui.components.FranklinSkeletonBox
import com.jio.franklin.ui.components.FranklinSkeletonHost
import com.jio.franklin.ui.components.FranklinSpinner
import com.jio.franklin.ui.components.FranklinToggleRow
import com.jio.franklin.ui.components.suppressSelectKeyUp
import com.jio.franklin.ui.components.tvPointerClick
import com.jio.franklin.ui.motion.FranklinMotion
import com.jio.franklin.ui.motion.FranklinNoStagger
import com.jio.franklin.ui.motion.FranklinStaggerHost
import com.jio.franklin.ui.motion.franklinEnter
import com.jio.franklin.ui.theme.FranklinShapes
import com.jio.franklin.ui.theme.FranklinTheme
import com.jio.franklin.ui.wifi.FranklinWifiUiState
import com.jio.franklin.ui.wifi.WifiRadioState
import com.jio.franklin.ui.wifi.WifiRowStatus
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/**
 * Paper `Quick Settings v3`: a 400dp sheet, 16dp from the screen edges, 16dp inner padding.
 * Every block inside has [FranklinShapes.CardRadius] outer corners, 6dp inner corners and 3dp
 * gaps, and blocks sit [BlockGap] apart.
 */
private val SheetWidth = 400.dp
private val SheetMargin = 16.dp
private val SheetPadding = 16.dp

/** Outer corner of every block in the sheet (tiles, cells, the volume control, row groups). */
private val CellRadius = FranklinShapes.CardRadius

/** Concentric with the power block in the bottom corners: cell corner + inset (20 + 16). */
private val SheetShape = RoundedCornerShape(CellRadius + SheetPadding)

/** Gap between the blocks of a page (status grid, volume, links, power, sections). */
private val BlockGap = 12.dp

/** Main page header (title, date and time). */
private val MainHeaderHeight = 34.dp

/** Sub-page header: back button beside a title and a one-line status. */
private val SubHeaderHeight = 40.dp

/** How far a page drifts as it steps in (shared axis X); the outgoing page drifts half that. */
private val PageStepDistance = 32.dp

/** The pages of the sheet; every page but [Main] is opened from [Main]. */
private enum class QuickSettingsPage { Main, Network, Remotes, DisplaySound, AudioOutput, Accessibility }

@Composable
internal fun QuickSettingsSheet(
    state: QuickSettingsUiState,
    wifi: FranklinWifiUiState,
    bluetooth: BluetoothUiState,
    actions: QuickSettingsActions,
) {
    val colors = FranklinTheme.colors
    val density = LocalDensity.current
    // One state drives the scrim and the sheet, so they start and end together; the activity
    // finishes when the exit has actually ended (it follows the system animator scale).
    val sheetVisibility = remember { MutableTransitionState(false).apply { targetState = true } }
    var page by remember { mutableStateOf(QuickSettingsPage.Main) }
    // The page Main was last left for: its tile gets focus back when Main returns.
    var lastSubPage by remember { mutableStateOf<QuickSettingsPage?>(null) }
    var showRestartConfirm by remember { mutableStateOf(false) }
    val entryFocus = remember {
        mapOf(
            QuickSettingsPage.Network to FocusRequester(),
            QuickSettingsPage.Remotes to FocusRequester(),
            QuickSettingsPage.DisplaySound to FocusRequester(),
            QuickSettingsPage.AudioOutput to FocusRequester(),
            QuickSettingsPage.Accessibility to FocusRequester(),
        )
    }

    fun dismissSmoothly() {
        if (!sheetVisibility.targetState) return
        sheetVisibility.targetState = false
    }

    LaunchedEffect(sheetVisibility) {
        snapshotFlow { sheetVisibility.isIdle && !sheetVisibility.currentState && !sheetVisibility.targetState }
            .first { it }
        actions.dismiss()
    }

    fun openPage(target: QuickSettingsPage) {
        lastSubPage = target
        page = target
    }

    BackHandler {
        when {
            showRestartConfirm -> showRestartConfirm = false
            page != QuickSettingsPage.Main -> page = QuickSettingsPage.Main
            else -> dismissSmoothly()
        }
    }

    val pageTransition = updateTransition(targetState = page, label = "quickSettingsPage")
    // While the sheet or a page is moving, D-pad keys wait: focus never lands on a page that is
    // leaving. BACK still goes through, so a quick double BACK closes the sheet.
    val moving = !sheetVisibility.isIdle || pageTransition.isRunning

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onPreviewKeyEvent { event -> moving && event.key != Key.Back && event.key != Key.Escape },
    ) {
        AnimatedVisibility(
            visibleState = sheetVisibility,
            enter = fadeIn(FranklinMotion.surfaceEnter()),
            exit = fadeOut(FranklinMotion.surfaceExit()),
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(colors.scrim)
                    .pointerInput(Unit) { detectTapGestures(onTap = { dismissSmoothly() }) },
            )
        }

        // The sheet slides in from the right edge of the screen (its full width plus the margin)
        // and leaves the same way. No fade and no overshoot: it is a surface, not a dialog.
        AnimatedVisibility(
            visibleState = sheetVisibility,
            enter = slideInHorizontally(FranklinMotion.surfaceEnter()) { fullWidth -> fullWidth },
            exit = slideOutHorizontally(FranklinMotion.surfaceExit()) { fullWidth -> fullWidth },
            modifier = Modifier.align(Alignment.CenterEnd),
        ) {
            Box(
                modifier = Modifier
                    .padding(SheetMargin)
                    .width(SheetWidth)
                    .fillMaxHeight()
                    .clip(SheetShape)
                    .background(colors.surface)
                    .border(1.dp, colors.outlineStrong, SheetShape)
                    .pointerInput(Unit) { detectTapGestures { /* taps inside the sheet stay here */ } }
                    .suppressSelectKeyUp()
                    .focusGroup()
                    .padding(SheetPadding),
            ) {
                val stepPx = with(density) { PageStepDistance.roundToPx() }
                pageTransition.AnimatedContent(
                    transitionSpec = {
                        FranklinMotion.sharedAxisX(
                            forward = targetState != QuickSettingsPage.Main,
                            distancePx = stepPx,
                        ) using null // every page fills the sheet; no size change to animate
                    },
                ) { shown ->
                    val back = { page = QuickSettingsPage.Main }
                    // Each page's blocks / rows arrive staggered as it steps in. The page the
                    // sheet opens on does not: it rides in with the sheet as one surface, so the
                    // sideways slide is the only motion on the opening frames.
                    val opensWithSheet = remember { !sheetVisibility.currentState }
                    val pageContent = @Composable {
                    when (shown) {
                        QuickSettingsPage.Main -> MainPage(
                            state = state,
                            wifi = wifi,
                            bluetooth = bluetooth,
                            actions = actions,
                            entryFocus = entryFocus,
                            focusOnEnter = lastSubPage ?: QuickSettingsPage.Network,
                            onOpenPage = ::openPage,
                            onRequestRestart = { showRestartConfirm = true },
                        )
                        QuickSettingsPage.Network -> NetworkPage(wifi = wifi, actions = actions, onBack = back)
                        QuickSettingsPage.Remotes -> RemotesPage(bluetooth = bluetooth, actions = actions, onBack = back)
                        QuickSettingsPage.DisplaySound -> DisplaySoundPage(
                            display = state.display,
                            actions = actions,
                            onBack = back,
                        )
                        QuickSettingsPage.AudioOutput -> AudioOutputPage(
                            display = state.display,
                            bluetooth = bluetooth,
                            actions = actions,
                            onBack = back,
                        )
                        QuickSettingsPage.Accessibility -> AccessibilityPage(
                            accessibility = state.accessibility,
                            actions = actions,
                            onBack = back,
                        )
                    }
                    }
                    if (opensWithSheet) FranklinNoStagger(pageContent) else FranklinStaggerHost(content = pageContent)
                }
            }
        }

        if (showRestartConfirm) {
            FranklinDialogOverlay(
                title = "Restart device?",
                body = "The device will restart and return to the home screen.",
                primaryLabel = "Restart",
                onPrimary = {
                    showRestartConfirm = false
                    actions.restart()
                },
                secondaryLabel = "Cancel",
                onSecondary = { showRestartConfirm = false },
                destructive = true,
            )
        }
    }
}

// region Main page

/**
 * Grouped by purpose, top to bottom: status grid (opens pages in the sheet), sound, places that
 * leave the sheet, and power in the bottom corners, concentric with the sheet.
 */
@Composable
private fun MainPage(
    state: QuickSettingsUiState,
    wifi: FranklinWifiUiState,
    bluetooth: BluetoothUiState,
    actions: QuickSettingsActions,
    entryFocus: Map<QuickSettingsPage, FocusRequester>,
    focusOnEnter: QuickSettingsPage,
    onOpenPage: (QuickSettingsPage) -> Unit,
    onRequestRestart: () -> Unit,
) {
    val context = LocalContext.current
    val timeFormat = remember(context) { android.text.format.DateFormat.getTimeFormat(context) }
    val realAudioOutputs = remember(state.display.audioOutputOptions) {
        state.display.audioOutputOptions.filter { it.kind != AudioOutputKind.Auto }
    }
    val activeAudioKind = remember(realAudioOutputs) {
        realAudioOutputs.firstOrNull { it.isActive }?.kind ?: AudioOutputKind.Speaker
    }
    val network = remember(wifi) { networkTile(wifi) }
    val remotes = remember(bluetooth.isBluetoothAvailable, bluetooth.isBluetoothEnabled, bluetooth.pairedDevices) {
        remotesTile(bluetooth)
    }

    FranklinInitialFocusEffect(
        requester = entryFocus.getValue(focusOnEnter),
        key = focusOnEnter,
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            // Restorer before the group, so it applies to this Column's own focus target. With
            // nothing to restore (a fresh page) it falls back to the tile this page opens on.
            .focusRestorer(entryFocus.getValue(focusOnEnter))
            .focusGroup(),
        verticalArrangement = Arrangement.spacedBy(BlockGap),
    ) {
        MainHeader(modifier = Modifier.franklinEnter())

        // Status grid: what is connected and how the picture and sound are set; each opens a page.
        Column(
            modifier = Modifier.franklinEnter(),
            verticalArrangement = Arrangement.spacedBy(FranklinShapes.GroupGap),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(FranklinShapes.GroupGap)) {
                StatusTile(
                    content = network,
                    shape = gridCell(row = 0, col = 0, rows = 2, cols = 2),
                    onClick = { onOpenPage(QuickSettingsPage.Network) },
                    modifier = Modifier
                        .weight(1f)
                        .focusRequester(entryFocus.getValue(QuickSettingsPage.Network)),
                )
                StatusTile(
                    content = remotes,
                    shape = gridCell(row = 0, col = 1, rows = 2, cols = 2),
                    onClick = { onOpenPage(QuickSettingsPage.Remotes) },
                    modifier = Modifier
                        .weight(1f)
                        .focusRequester(entryFocus.getValue(QuickSettingsPage.Remotes)),
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(FranklinShapes.GroupGap)) {
                StatusTile(
                    content = TileContent(
                        icon = QuickSettingsIcons.Display,
                        title = "Display & sound",
                        subtitle = if (state.loaded) state.display.currentModeLabel else "Checking…",
                    ),
                    shape = gridCell(row = 1, col = 0, rows = 2, cols = 2),
                    onClick = { onOpenPage(QuickSettingsPage.DisplaySound) },
                    modifier = Modifier
                        .weight(1f)
                        .focusRequester(entryFocus.getValue(QuickSettingsPage.DisplaySound)),
                )
                StatusTile(
                    content = TileContent(
                        icon = QuickSettingsIcons.Accessibility,
                        title = "Accessibility",
                        subtitle = if (state.loaded) accessibilitySummary(state.accessibility) else "Checking…",
                    ),
                    shape = gridCell(row = 1, col = 1, rows = 2, cols = 2),
                    onClick = { onOpenPage(QuickSettingsPage.Accessibility) },
                    modifier = Modifier
                        .weight(1f)
                        .focusRequester(entryFocus.getValue(QuickSettingsPage.Accessibility)),
                )
            }
        }

        // Sound: one full-width volume row (Left/Right adjust, OK mutes), then the output it plays on.
        Column(
            modifier = Modifier.franklinEnter(),
            verticalArrangement = Arrangement.spacedBy(FranklinShapes.GroupGap),
        ) {
            QuickVolumeRow(
                percent = state.display.mediaVolumePercent,
                muted = state.display.mediaMuted,
                shape = gridCell(row = 0, col = 0, rows = 2, cols = 1),
                onVolume = actions::setVolume,
                onToggleMute = { actions.setMuted(!state.display.mediaMuted) },
            )
            // A Bluetooth output shows what the accessory is (speaker, headphones…).
            val activeBt = if (activeAudioKind == AudioOutputKind.Bluetooth) {
                bluetooth.pairedDevices.firstOrNull { it.isActiveAudio }
            } else null
            QuickCell(
                icon = activeBt?.let { quickAccessoryIcon(it.category) } ?: quickAudioOutputIcon(activeAudioKind),
                title = if (state.loaded) state.display.activeAudioOutputLabel else "Checking…",
                subtitle = "Output",
                trailingIcon = QuickSettingsIcons.ChevronRight,
                shape = gridCell(row = 1, col = 0, rows = 2, cols = 1),
                onClick = { onOpenPage(QuickSettingsPage.AudioOutput) },
                contentDescription = "Audio output: ${state.display.activeAudioOutputLabel}",
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .focusRequester(entryFocus.getValue(QuickSettingsPage.AudioOutput)),
            )
        }

        // Places that leave the sheet.
        Row(
            modifier = Modifier.franklinEnter(),
            horizontalArrangement = Arrangement.spacedBy(FranklinShapes.GroupGap),
        ) {
            val homeApp = state.launcherSettingsPackage != null
            if (homeApp) {
                QuickCell(
                    icon = QuickSettingsIcons.Home,
                    title = "Home settings",
                    // Half-width: the label needs the room, so the ↗ mark only shows full-width.
                    trailingIcon = null,
                    shape = gridCell(row = 0, col = 0, rows = 1, cols = 2),
                    onClick = { actions.open(QuickSettingsDestination.LauncherSettings) },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp),
                )
            }
            QuickCell(
                icon = QuickSettingsIcons.Settings,
                title = "All settings",
                trailingIcon = if (homeApp) null else QuickSettingsIcons.External,
                shape = if (homeApp) gridCell(row = 0, col = 1, rows = 1, cols = 2) else RoundedCornerShape(CellRadius),
                onClick = { actions.open(QuickSettingsDestination.AllSettings) },
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp),
            )
        }

        Spacer(modifier = Modifier.weight(1f))

        // Power, in the sheet's bottom corners.
        Column(
            modifier = Modifier.franklinEnter(),
            verticalArrangement = Arrangement.spacedBy(FranklinShapes.GroupGap),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(FranklinShapes.GroupGap)) {
                val screensaver = state.screensaverAvailable
                if (screensaver) {
                    QuickCell(
                        icon = QuickSettingsIcons.Screensaver,
                        iconSize = 22.dp,
                        title = "Screensaver",
                        subtitle = "Start now",
                        shape = gridCell(row = 0, col = 0, rows = 2, cols = 2),
                        onClick = actions::startScreensaver,
                        modifier = Modifier
                            .weight(1f)
                            .height(60.dp),
                    )
                }
                // Lullaby: a sleep timer that fades the volume out over its last minutes.
                val lullaby = state.lullaby
                QuickCell(
                    icon = QuickSettingsIcons.Lullaby,
                    iconSize = 22.dp,
                    title = "Lullaby",
                    subtitle = if (lullaby == null) "Off" else "Sleeps at ${timeFormat.format(Date(lullaby.endWallMillis))}",
                    shape = if (screensaver) gridCell(row = 0, col = 1, rows = 2, cols = 2) else gridCell(row = 0, col = 0, rows = 2, cols = 1),
                    onClick = actions::cycleLullaby,
                    modifier = Modifier
                        .weight(1f)
                        .height(60.dp),
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(FranklinShapes.GroupGap)) {
                QuickCell(
                    icon = QuickSettingsIcons.Sleep,
                    title = "Sleep",
                    centered = true,
                    shape = gridCell(row = 1, col = 0, rows = 2, cols = 2),
                    onClick = actions::sleep,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp),
                )
                QuickCell(
                    icon = QuickSettingsIcons.Restart,
                    title = "Restart",
                    centered = true,
                    shape = gridCell(row = 1, col = 1, rows = 2, cols = 2),
                    onClick = onRequestRestart,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp),
                )
            }
        }
    }
}

/** Volume steps per Left/Right press; held keys repeat. */
private const val VolumeStep = 2

/** Gap between the volume row's edge and its level fill. */
private val FillInset = 4.dp

/** Concentric fill shape matching QuickVolumeRow's top outer corners (`CellRadius - FillInset`). */
private val VolumeFillShape = RoundedCornerShape(
    topStart = FranklinShapes.concentric(CellRadius, FillInset),
    topEnd = FranklinShapes.concentric(CellRadius, FillInset),
    bottomStart = FranklinShapes.NestedMinCorner,
    bottomEnd = FranklinShapes.NestedMinCorner,
)

/**
 * The sheet's volume bar. Nothing sits beside it, so Left/Right change the level directly
 * (unmuting first, as the remote's volume keys do) and OK toggles mute. Up/Down leave the row.
 * The row stays dark; focus turns the level fill white (focusSurface), since white means focus in
 * this system, without inverting the row.
 *
 * Colours are design tokens only. The level fill is onSurfaceVariant (grey) at rest and
 * focusSurface (white) when focused; muted uses the dimmer onSurfaceMuted, onSurfaceVariant when
 * focused. The label and number are drawn twice, over the track and clipped to the fill, each in its
 * own "on" colour, so they stay readable wherever the fill ends.
 * Contrast (WCAG): fill against track 4.6:1 at rest and 11.5:1 focused; text 6.4:1 or better
 * (muted is an inactive state: fill 2.2-4.6:1, text 5.1:1 or better).
 */
@Composable
private fun QuickVolumeRow(
    percent: Int,
    muted: Boolean,
    shape: Shape,
    onVolume: (Int) -> Unit,
    onToggleMute: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = FranklinTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val latestPercent by rememberUpdatedState(percent)
    val level = (percent.coerceIn(0, 100)) / 100f
    val onTrack = colors.onSurface
    val fill = when {
        focused && muted -> colors.onSurfaceVariant
        focused -> colors.focusSurface
        muted -> colors.onSurfaceMuted
        // Not white at rest: white means focus in this system.
        else -> colors.onSurfaceVariant
    }
    val onFill = when {
        focused && muted -> colors.onPrimary
        muted -> colors.onSurface
        focused -> colors.onFocusSurface
        else -> colors.onPrimary
    }
    Surface(
        onClick = onToggleMute,
        interactionSource = interactionSource,
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp)
            .semantics { contentDescription = if (muted) "Volume, muted" else "Volume $percent" }
            .onPreviewKeyEvent { ev ->
                when (ev.key) {
                    Key.DirectionLeft, Key.DirectionRight -> {
                        if (ev.type == KeyEventType.KeyDown) {
                            val delta = if (ev.key == Key.DirectionLeft) -VolumeStep else VolumeStep
                            onVolume((latestPercent + delta).coerceIn(0, 100))
                        }
                        true
                    }
                    else -> false
                }
            }
            .tvPointerClick(shape = shape, onClick = onToggleMute),
        shape = ClickableSurfaceDefaults.shape(shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = colors.surfaceContainerHigh,
            contentColor = colors.onSurface,
            // The row stays dark when focused; the level fill turns white instead.
            focusedContainerColor = colors.surfaceContainerHigh,
            focusedContentColor = colors.onSurface,
            pressedContainerColor = colors.surfaceContainerHigh,
            pressedContentColor = colors.onSurface,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(level)
                    .fillMaxHeight()
                    .padding(FillInset)
                    .clip(VolumeFillShape)
                    .background(fill),
            )
            QuickVolumeLabel(muted = muted, percent = percent, focused = focused, color = onTrack)
            if (onFill != onTrack) {
                QuickVolumeLabel(
                    muted = muted,
                    percent = percent,
                    focused = focused,
                    color = onFill,
                    modifier = Modifier.drawWithContent {
                        // The fill spans [inset, level * width - inset]; only text inside it is drawn here.
                        clipRect(right = size.width * level - FillInset.toPx()) {
                            this@drawWithContent.drawContent()
                        }
                    },
                )
            }
        }
    }
}

/** The volume row's icon, title and level (or "Muted"), all in [color]. */
@Composable
private fun QuickVolumeLabel(
    muted: Boolean,
    percent: Int,
    focused: Boolean,
    color: Color,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 18.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = if (muted) QuickSettingsIcons.VolumeMuted else QuickSettingsIcons.Volume,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = color,
            )
            Text(
                text = "Volume",
                style = if (focused) FranklinTheme.typography.rowTitleFocused else FranklinTheme.typography.rowTitle,
                color = color,
            )
        }
        Text(
            text = if (muted) "Muted" else "$percent",
            style = if (muted) FranklinTheme.typography.caption else FranklinTheme.typography.monoValue,
            color = color,
        )
    }
}

/** A cell of a connected grid in the sheet: [CellRadius] outer corners, 6dp inner corners. */
private fun gridCell(row: Int, col: Int, rows: Int, cols: Int): Shape =
    FranklinShapes.groupedGridCell(row = row, col = col, rows = rows, cols = cols, outer = CellRadius)

/** Title on the left; weekday, date and time on the right, refreshed every 15 seconds. */
@Composable
private fun MainHeader(modifier: Modifier = Modifier) {
    val colors = FranklinTheme.colors
    val context = LocalContext.current
    val currentLocale = LocalConfiguration.current.locales[0] ?: Locale.getDefault()
    val timeFormat = remember(context, currentLocale) { android.text.format.DateFormat.getTimeFormat(context) }
    val dateFormat = remember(currentLocale) {
        java.text.SimpleDateFormat(
            android.text.format.DateFormat.getBestDateTimePattern(currentLocale, "EEEdMMM"),
            currentLocale,
        )
    }
    var now by remember { mutableStateOf(Date()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = Date()
            delay(15_000L)
        }
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(MainHeaderHeight)
            .padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = "Quick Settings", style = FranklinTheme.typography.headline, color = colors.onSurface)
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text = dateFormat.format(now), style = FranklinTheme.typography.caption, color = colors.onSurfaceVariant)
            Text(text = timeFormat.format(now), style = FranklinTheme.typography.monoValue, color = colors.onSurface)
        }
    }
}

private data class TileContent(val icon: ImageVector, val title: String, val subtitle: String)

private fun networkTile(wifi: FranklinWifiUiState): TileContent {
    val connected = wifi.connectedWifi
    return when {
        !wifi.loaded -> TileContent(QuickSettingsIcons.Wifi, "Wi-Fi", "Checking…")
        connected != null -> TileContent(
            QuickSettingsIcons.Wifi,
            connected.ssid,
            if (connected.status == WifiRowStatus.NoInternet) "No internet" else "${connected.band} · ${connected.signalLabel}",
        )
        wifi.activeTransport == "Ethernet" -> TileContent(QuickSettingsIcons.Ethernet, "Ethernet", "Connected")
        wifi.radioState == WifiRadioState.TurningOn -> TileContent(QuickSettingsIcons.Wifi, "Wi-Fi", "Turning on…")
        wifi.radioState == WifiRadioState.TurningOff -> TileContent(QuickSettingsIcons.WifiOff, "Wi-Fi", "Turning off…")
        !wifi.wifiEnabled -> TileContent(QuickSettingsIcons.WifiOff, "Wi-Fi", "Off")
        else -> TileContent(QuickSettingsIcons.Wifi, "Wi-Fi", "Not connected")
    }
}

private fun remotesTile(bluetooth: BluetoothUiState): TileContent {
    val connected = bluetooth.pairedDevices.filter { it.isConnected }
    val lead = connected.firstOrNull { it.category == AccessoryCategory.Remote } ?: connected.firstOrNull()
    return when {
        !bluetooth.isBluetoothAvailable -> TileContent(QuickSettingsIcons.Bluetooth, "Bluetooth", "Unavailable")
        !bluetooth.isBluetoothEnabled -> TileContent(QuickSettingsIcons.Bluetooth, "Bluetooth", "Off")
        lead == null -> TileContent(QuickSettingsIcons.Remote, "Remotes", "No device connected")
        else -> TileContent(
            icon = quickAccessoryIcon(lead.category),
            title = lead.name,
            subtitle = if (connected.size > 1) {
                "${connected.size} connected"
            } else {
                listOfNotNull("Connected", lead.batteryPercent?.let { "$it%" }).joinToString(" · ")
            },
        )
    }
}

private fun accessibilitySummary(a11y: AccessibilitySnapshot): String {
    val captions = if (a11y.captionsEnabled) "Captions on" else "Captions off"
    val text = when {
        a11y.fontScale > 1.05f -> "Large text"
        a11y.fontScale < 0.95f -> "Small text"
        else -> null
    }
    return listOfNotNull(captions, text).joinToString(" · ")
}

private fun quickAccessoryIcon(category: AccessoryCategory): ImageVector = when (category) {
    AccessoryCategory.Remote -> QuickSettingsIcons.Remote
    AccessoryCategory.Headphones -> QuickSettingsIcons.Headphones
    AccessoryCategory.Speaker -> QuickSettingsIcons.Speaker
    AccessoryCategory.Gamepad -> QuickSettingsIcons.Gamepad
    AccessoryCategory.Keyboard -> QuickSettingsIcons.Keyboard
    AccessoryCategory.Generic -> QuickSettingsIcons.Bluetooth
}

private fun quickAudioOutputIcon(kind: AudioOutputKind): ImageVector = when (kind) {
    AudioOutputKind.Auto -> QuickSettingsIcons.Speaker
    AudioOutputKind.Hdmi -> QuickSettingsIcons.Display
    AudioOutputKind.Optical -> QuickSettingsIcons.Speaker
    AudioOutputKind.Bluetooth -> QuickSettingsIcons.Headphones
    AudioOutputKind.Usb -> QuickSettingsIcons.Speaker
    AudioOutputKind.Wired -> QuickSettingsIcons.Headphones
    AudioOutputKind.Speaker -> QuickSettingsIcons.Speaker
}

/** A status tile of the grid: 24dp icon at the side, name and state; opens a page in the sheet. */
@Composable
private fun StatusTile(
    content: TileContent,
    shape: Shape,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    QuickCell(
        icon = content.icon,
        iconSize = 24.dp,
        title = content.title,
        subtitle = content.subtitle,
        shape = shape,
        onClick = onClick,
        modifier = modifier.height(64.dp),
    )
}

/**
 * One cell of the sheet's connected groups. Icon on the leading side, then a title (and
 * optional status line), or the icon alone when [title] is null. [centered] centres a short
 * action label (Sleep, Restart). Resting `surfaceContainerHigh`; focused, a white fill.
 */
@Composable
private fun QuickCell(
    icon: ImageVector,
    shape: Shape,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    title: String? = null,
    subtitle: String? = null,
    iconSize: Dp = 20.dp,
    centered: Boolean = false,
    trailingIcon: ImageVector? = null,
    contentDescription: String? = null,
) {
    val colors = FranklinTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val iconTint = if (focused) colors.onPrimary else colors.onSurfaceVariant

    Surface(
        onClick = onClick,
        interactionSource = interactionSource,
        modifier = modifier
            .then(
                if (contentDescription != null) {
                    Modifier.semantics { this.contentDescription = contentDescription }
                } else {
                    Modifier
                },
            )
            .tvPointerClick(shape = shape, onClick = onClick),
        shape = ClickableSurfaceDefaults.shape(shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = colors.surfaceContainerHigh,
            contentColor = colors.onSurface,
            focusedContainerColor = colors.primary,
            focusedContentColor = colors.onPrimary,
            pressedContainerColor = colors.primary,
            pressedContentColor = colors.onPrimary,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
    ) {
        if (title == null) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(iconSize), tint = iconTint)
            }
            return@Surface
        }
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 16.dp, end = 14.dp),
            horizontalArrangement = if (centered) {
                Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
            } else {
                Arrangement.spacedBy(12.dp)
            },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(iconSize), tint = iconTint)
            val titleStyle = when {
                centered -> FranklinTheme.typography.button
                focused -> FranklinTheme.typography.rowTitleFocused
                else -> FranklinTheme.typography.rowTitle
            }
            if (centered) {
                Text(text = title, style = titleStyle, maxLines = 1)
            } else {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(1.dp),
                ) {
                    Text(text = title, style = titleStyle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (subtitle != null) {
                        Text(
                            text = subtitle,
                            style = FranklinTheme.typography.caption,
                            color = if (focused) colors.onPrimary.copy(alpha = 0.74f) else colors.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (trailingIcon != null) {
                    Icon(
                        imageVector = trailingIcon,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp),
                        tint = if (focused) colors.onPrimary else colors.onSurfaceMuted,
                    )
                }
            }
        }
    }
}

// endregion

// region Sub-pages

/**
 * Frame of a sub-page: back button and title, then the page's sections in a lazy list.
 * Focus goes to [firstFocus] (the page's first control) when the page opens.
 */
@Composable
private fun SubPage(
    title: String,
    subtitle: String,
    onBack: () -> Unit,
    firstFocus: FocusRequester,
    content: LazyListScope.() -> Unit,
) {
    val colors = FranklinTheme.colors
    FranklinInitialFocusEffect(requester = firstFocus, key = title)

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(BlockGap),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(SubHeaderHeight)
                .padding(start = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FranklinIconButton(
                icon = QuickSettingsIcons.Back,
                contentDescription = "Back",
                onClick = onBack,
            )
            Column {
                Text(
                    text = title,
                    style = FranklinTheme.typography.headline,
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = FranklinTheme.typography.caption,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .focusGroup()
                .focusRestorer(firstFocus),
            verticalArrangement = Arrangement.spacedBy(BlockGap),
            content = content,
        )
    }
}

@Composable
private fun NetworkPage(
    wifi: FranklinWifiUiState,
    actions: QuickSettingsActions,
    onBack: () -> Unit,
) {
    val colors = FranklinTheme.colors
    val connectedWifi = wifi.connectedWifi
    val onEthernet = wifi.activeTransport == "Ethernet"
    val wifiOn = wifi.radioState == WifiRadioState.On
    val saved = remember(wifi.availableNetworks) { wifi.availableNetworks.filter { it.isSaved } }
    val others = remember(wifi.availableNetworks) { wifi.availableNetworks.filter { !it.isSaved } }
    val listedAtOpen = remember { wifi.availableNetworks.map { it.ssid }.toSet() }
    val firstFocus = remember { FocusRequester() }

    DisposableEffect(Unit) {
        actions.setWifiVisible(true)
        onDispose { actions.setWifiVisible(false) }
    }

    SubPage(
        title = "Network",
        subtitle = when {
            !wifi.loaded -> "Checking…"
            connectedWifi != null -> when (connectedWifi.status) {
                WifiRowStatus.NoInternet -> "${connectedWifi.ssid} · No internet"
                WifiRowStatus.SignIn -> "${connectedWifi.ssid} · Sign in required"
                else -> "Connected to ${connectedWifi.ssid}"
            }
            onEthernet -> "Connected with Ethernet"
            wifi.radioState == WifiRadioState.TurningOn -> "Turning Wi-Fi on…"
            wifi.radioState == WifiRadioState.TurningOff -> "Turning Wi-Fi off…"
            !wifi.wifiEnabled -> "Wi-Fi is off"
            else -> "Not connected"
        },
        onBack = onBack,
        firstFocus = firstFocus,
    ) {
        item(key = "wifi", contentType = "toggle") {
            FranklinToggleRow(
                title = "Wi-Fi",
                subtitle = when (wifi.radioState) {
                    WifiRadioState.Unknown -> "Checking…"
                    WifiRadioState.TurningOn -> "Turning on…"
                    WifiRadioState.TurningOff -> "Turning off…"
                    WifiRadioState.On -> "On"
                    WifiRadioState.Off -> "Off"
                },
                leadingIcon = if (wifi.wifiEnabled) QuickSettingsIcons.Wifi else QuickSettingsIcons.WifiOff,
                checked = wifi.wifiEnabled,
                enabled = !wifi.isRadioTransitioning,
                position = FranklinShapes.GroupPosition.Single,
                onToggle = actions::setWifiEnabled,
                modifier = Modifier.focusRequester(firstFocus),
            )
        }

        if (connectedWifi != null || onEthernet) {
            item(key = "current", contentType = "section") {
                FranklinSection(title = "Current network") {
                    FranklinSettingRow(
                        title = connectedWifi?.ssid ?: "Ethernet",
                        subtitle = if (connectedWifi != null) {
                            "${connectedWifi.status.label ?: "Connected"} · ${connectedWifi.band} · ${connectedWifi.signalLabel}"
                        } else {
                            "Connected · ${wifi.ethernet.ipAddress}"
                        },
                        leadingIcon = if (connectedWifi != null) QuickSettingsIcons.Wifi else QuickSettingsIcons.Ethernet,
                        position = FranklinShapes.GroupPosition.Single,
                        onClick = { actions.open(QuickSettingsDestination.NetworkSettings) },
                        trailingContent = { focused -> ExternalMark(focused) },
                    )
                }
            }
        }

        if (wifiOn && saved.isNotEmpty()) {
            item(key = "saved", contentType = "section") {
                FranklinSection(title = "Saved networks", trailing = "${saved.size}") {
                    saved.forEachIndexed { index, net ->
                        key(net.ssid) {
                            val sub = when {
                                net.status.isInProgress -> net.status.label ?: "Connecting…"
                                net.status.isError -> net.status.label ?: "Couldn't connect"
                                else -> "${net.signalLabel} · ${net.band}"
                            }
                            FranklinSettingRow(
                                title = net.ssid,
                                subtitle = sub,
                                leadingIcon = QuickSettingsIcons.Wifi,
                                showChevron = false,
                                position = FranklinShapes.groupPosition(index, saved.size),
                                onClick = {
                                    when {
                                        net.status.isInProgress -> actions.cancelWifiConnect()
                                        net.status.isError -> {
                                            actions.clearWifiFailure(net.ssid)
                                            actions.joinSecuredWifi(net.ssid)
                                        }
                                        else -> actions.connectSavedWifi(net.ssid, net.savedNetworkId)
                                    }
                                },
                                trailingContent = when {
                                    net.status.isInProgress -> { focused ->
                                        FranklinSpinner(
                                            size = 16.dp,
                                            color = if (focused) colors.onPrimary else colors.onSurfaceVariant,
                                        )
                                    }
                                    net.status.isError -> { focused ->
                                        Text(
                                            text = "Retry",
                                            style = FranklinTheme.typography.caption,
                                            color = if (focused) colors.onPrimary else colors.error,
                                        )
                                    }
                                    else -> null
                                },
                                modifier = Modifier.fadeInOnArrival(arrived = net.ssid !in listedAtOpen),
                            )
                        }
                    }
                }
            }
        }

        if (wifiOn) {
            item(key = "others", contentType = "section") {
                FranklinSkeletonHost {
                    FranklinSection(
                        title = "Other networks",
                        trailingContent = { ScanStatusTag(scanning = wifi.isScanning, count = others.size) },
                    ) {
                        if (others.isEmpty() && wifi.isScanning) {
                            val placeholders = 3
                            repeat(placeholders) { index ->
                                PlaceholderRow(position = FranklinShapes.groupPosition(index, placeholders))
                            }
                        }
                        if (others.isEmpty() && !wifi.isScanning) {
                            FranklinSettingRow(
                                title = "Scan again",
                                subtitle = "No other networks found",
                                leadingIcon = QuickSettingsIcons.Refresh,
                                showChevron = false,
                                position = FranklinShapes.GroupPosition.Single,
                                onClick = actions::scanWifi,
                            )
                        }
                        others.forEachIndexed { index, net ->
                            key(net.ssid) {
                                val sub = when {
                                    net.status.isInProgress -> net.status.label ?: "Connecting…"
                                    net.status.isError -> net.status.label ?: "Couldn't connect"
                                    net.status == WifiRowStatus.Unsupported -> net.status.label ?: "Enterprise (not supported)"
                                    else -> listOf(net.securityLabel, net.signalLabel, net.band).joinToString(" · ")
                                }
                                FranklinSettingRow(
                                    title = net.ssid,
                                    subtitle = sub,
                                    leadingIcon = QuickSettingsIcons.Wifi,
                                    showChevron = false,
                                    enabled = net.status != WifiRowStatus.Unsupported,
                                    position = FranklinShapes.groupPosition(index, others.size),
                                    onClick = {
                                        when {
                                            net.status.isInProgress -> actions.cancelWifiConnect()
                                            net.secured -> actions.joinSecuredWifi(net.ssid)
                                            else -> actions.connectOpenWifi(net.ssid)
                                        }
                                    },
                                    trailingContent = when {
                                        net.status.isInProgress -> { focused ->
                                            FranklinSpinner(
                                                size = 16.dp,
                                                color = if (focused) colors.onPrimary else colors.onSurfaceVariant,
                                            )
                                        }
                                        net.secured -> { focused ->
                                            Icon(
                                                imageVector = QuickSettingsIcons.Lock,
                                                contentDescription = "Secured",
                                                modifier = Modifier.size(14.dp),
                                                tint = if (focused) colors.onPrimary else colors.onSurfaceMuted,
                                            )
                                        }
                                        else -> null
                                    },
                                    modifier = Modifier.fadeInOnArrival(arrived = net.ssid !in listedAtOpen),
                                )
                            }
                        }
                    }
                }
            }
        }

        item(key = "settings", contentType = "row") {
            FranklinSettingRow(
                title = "Network & internet settings",
                leadingIcon = QuickSettingsIcons.Settings,
                position = FranklinShapes.GroupPosition.Single,
                onClick = { actions.open(QuickSettingsDestination.NetworkSettings) },
                trailingContent = { focused -> ExternalMark(focused) },
            )
        }
    }
}

@Composable
private fun RemotesPage(
    bluetooth: BluetoothUiState,
    actions: QuickSettingsActions,
    onBack: () -> Unit,
) {
    val paired = bluetooth.pairedDevices
    val connectedCount = remember(paired) { paired.count { it.isConnected } }
    val firstFocus = remember { FocusRequester() }
    val listFirst = bluetooth.isBluetoothEnabled && paired.isNotEmpty()
    val initialFocusAddress = remember(paired.isEmpty()) { paired.firstOrNull()?.address }

    SubPage(
        title = "Remotes & Bluetooth",
        subtitle = when {
            !bluetooth.isBluetoothAvailable -> "Bluetooth unavailable"
            !bluetooth.isBluetoothEnabled -> "Bluetooth is off"
            connectedCount == 1 -> "1 device connected"
            else -> "$connectedCount devices connected"
        },
        onBack = onBack,
        firstFocus = firstFocus,
    ) {
        if (bluetooth.isBluetoothAvailable && !bluetooth.isBluetoothEnabled) {
            item(key = "enable", contentType = "row") {
                FranklinSettingRow(
                    title = "Turn on Bluetooth",
                    subtitle = "Needed for remotes and accessories",
                    leadingIcon = QuickSettingsIcons.Bluetooth,
                    showChevron = false,
                    position = FranklinShapes.GroupPosition.Single,
                    onClick = actions::turnOnBluetooth,
                    modifier = Modifier.focusRequester(firstFocus),
                )
            }
        }

        if (listFirst) {
            item(key = "paired", contentType = "section") {
                FranklinSection(title = "Paired devices", trailing = "${paired.size}") {
                    paired.forEachIndexed { index, device ->
                        // Keyed by address: when a switch reorders the list, focus moves with
                        // the device rather than staying on the row's old position.
                        key(device.address) {
                            QuickPairedRow(
                                device = device,
                                position = FranklinShapes.groupPosition(index, paired.size),
                                actions = actions,
                                modifier = if (device.address == initialFocusAddress) {
                                    Modifier.focusRequester(firstFocus)
                                } else Modifier,
                            )
                        }
                    }
                }
            }
        }

        item(key = "actions", contentType = "section") {
            FranklinSection(title = "") {
                FranklinSettingRow(
                    title = "Pair remote or accessory",
                    subtitle = "Opens Bluetooth pairing",
                    leadingIcon = QuickSettingsIcons.Add,
                    position = FranklinShapes.GroupPosition.First,
                    enabled = bluetooth.isBluetoothEnabled,
                    onClick = { actions.open(QuickSettingsDestination.PairAccessory) },
                    trailingContent = { focused -> ExternalMark(focused) },
                    modifier = if (bluetooth.isBluetoothEnabled && !listFirst) {
                        Modifier.focusRequester(firstFocus)
                    } else {
                        Modifier
                    },
                )
                FranklinSettingRow(
                    title = "Remotes & accessories settings",
                    leadingIcon = QuickSettingsIcons.Bluetooth,
                    position = FranklinShapes.GroupPosition.Last,
                    onClick = { actions.open(QuickSettingsDestination.RemotesSettings) },
                    trailingContent = { focused -> ExternalMark(focused) },
                    modifier = if (!bluetooth.isBluetoothAvailable) Modifier.focusRequester(firstFocus) else Modifier,
                )
            }
        }
    }
}

/** A paired accessory in the sheet: OK connects it, or makes a connected speaker the output. */
@Composable
private fun QuickPairedRow(
    device: BluetoothAccessory,
    position: FranklinShapes.GroupPosition,
    actions: QuickSettingsActions,
    modifier: Modifier = Modifier,
) {
    val colors = FranklinTheme.colors
    val kind = accessoryKindLabel(device.category)
    val status = when {
        device.connectError != null -> device.connectError!!
        device.droppedMessage != null -> device.droppedMessage!!
        device.isDisconnecting -> "Disconnecting…"
        device.isActiveAudio -> "Playing TV audio"
        device.isConnected && device.isAudioDevice -> "Connected · OK to play here"
        device.isConnected -> "Connected"
        device.isConnecting -> "Connecting…"
        else -> "Not connected"
    }
    FranklinSettingRow(
        title = device.name,
        subtitle = if (device.connectError != null || device.droppedMessage != null) status else "$kind · $status",
        leadingIcon = quickAccessoryIcon(device.category),
        value = device.batteryPercent?.takeIf { device.isConnected }?.let { "$it%" },
        valueMonospace = true,
        showChevron = false,
        position = position,
        onClick = {
            when {
                device.isConnected && device.isAudioDevice && !device.isActiveAudio ->
                    actions.useBluetoothForAudio(device.address)
                !device.isConnected && !device.isConnecting && !device.isDisconnecting ->
                    actions.connectBluetoothDevice(device.address)
            }
        },
        modifier = modifier,
        trailingContent = when {
            device.isConnecting || device.isDisconnecting -> { focused ->
                FranklinSpinner(size = 16.dp, color = if (focused) colors.onPrimary else colors.onSurfaceVariant)
            }
            device.connectError != null -> { focused ->
                Text(
                    text = "Try again",
                    style = FranklinTheme.typography.caption,
                    color = if (focused) colors.onPrimary else colors.error,
                )
            }
            device.isActiveAudio -> { focused -> OutputCheck(focused) }
            else -> null
        },
    )
}

@Composable
private fun AudioOutputPage(
    display: DisplaySnapshot,
    bluetooth: BluetoothUiState,
    actions: QuickSettingsActions,
    onBack: () -> Unit,
) {
    val colors = FranklinTheme.colors
    val options = display.audioOutputOptions
    // Paired audio accessories that are switched off or out of range: listed after the live
    // outputs so OK can try to connect them (stock Output switcher does the same).
    val offlineBt = remember(options, bluetooth.pairedDevices) {
        val liveBtAddresses = options.filter { it.isBluetooth }.mapTo(HashSet()) { it.address.uppercase(Locale.US) }
        bluetooth.pairedDevices.filter {
            it.isAudioDevice && !it.isConnected && it.address.uppercase(Locale.US) !in liveBtAddresses
        }
    }
    val firstFocus = remember { FocusRequester() }
    // Focus opens on the output playing now and is keyed to it, not to its position: when the
    // list reorders after a switch, focus moves with the device instead of staying on the slot.
    val initialFocusId = remember(options.isEmpty()) {
        (options.firstOrNull { it.isActive } ?: options.firstOrNull { it.isPreferred } ?: options.firstOrNull())?.id
    }
    val rowCount = options.size + offlineBt.size

    SubPage(
        title = "Sound output",
        subtitle = "Playing on ${display.activeAudioOutputLabel}",
        onBack = onBack,
        firstFocus = firstFocus,
    ) {
        item(key = "outputs", contentType = "section") {
            FranklinSection(
                title = "Output device",
                trailing = if (display.audioOutputAuto) "Auto" else "Manual",
            ) {
                if (rowCount == 0) {
                    SettingsNoteRow(
                        text = "TV speakers (HDMI) active.",
                        icon = QuickSettingsIcons.Display,
                    )
                }
                options.forEachIndexed { index, opt ->
                    key(opt.id) {
                        val isChosen = opt.isActive ||
                            (!options.any { it.isActive } && (opt.isPreferred || (opt.kind == AudioOutputKind.Auto && display.audioOutputAuto)))
                        val bt = if (opt.isBluetooth) {
                            bluetooth.pairedDevices.firstOrNull { it.address.equals(opt.address, ignoreCase = true) }
                        } else null
                        val optionSubtitle = if (bt != null && !bt.audioCodecLabel.isNullOrBlank()) {
                            "Bluetooth ${accessoryKindLabel(bt.category).lowercase()} · ${bt.audioCodecLabel!!.substringBefore(" ·")}"
                        } else {
                            opt.subtitle
                        }
                        FranklinSettingRow(
                            title = bt?.name ?: opt.label,
                            subtitle = optionSubtitle,
                            leadingIcon = bt?.let { quickAccessoryIcon(it.category) } ?: quickAudioOutputIcon(opt.kind),
                            showChevron = false,
                            position = FranklinShapes.groupPosition(index, rowCount),
                            onClick = { if (!opt.isActive) actions.selectAudioOutput(opt) },
                            modifier = if (opt.id == initialFocusId) Modifier.focusRequester(firstFocus) else Modifier,
                            trailingContent = if (isChosen) {
                                { focused -> OutputCheck(focused) }
                            } else null,
                        )
                    }
                }
                offlineBt.forEachIndexed { i, dev ->
                    key("bt:${dev.address}") {
                        FranklinSettingRow(
                            title = dev.name,
                            subtitle = when {
                                dev.isConnecting -> "Connecting…"
                                dev.connectError != null -> dev.connectError!!
                                else -> "Not connected"
                            },
                            leadingIcon = quickAccessoryIcon(dev.category),
                            showChevron = false,
                            position = FranklinShapes.groupPosition(options.size + i, rowCount),
                            onClick = { if (!dev.isConnecting) actions.connectBluetoothDevice(dev.address) },
                            modifier = if (rowCount > 0 && options.isEmpty() && i == 0) {
                                Modifier.focusRequester(firstFocus)
                            } else Modifier,
                            trailingContent = when {
                                dev.isConnecting -> { focused ->
                                    FranklinSpinner(
                                        size = 16.dp,
                                        color = if (focused) colors.onPrimary else colors.onSurfaceVariant,
                                    )
                                }
                                dev.connectError != null -> { focused ->
                                    Text(
                                        text = "Try again",
                                        style = FranklinTheme.typography.caption,
                                        color = if (focused) colors.onPrimary else colors.error,
                                    )
                                }
                                else -> null
                            },
                        )
                    }
                }
            }
        }
        item(key = "pair", contentType = "row") {
            FranklinSettingRow(
                title = "Pair headphones or speaker",
                leadingIcon = QuickSettingsIcons.Add,
                position = FranklinShapes.GroupPosition.Single,
                enabled = bluetooth.isBluetoothAvailable,
                onClick = {
                    if (!bluetooth.isBluetoothEnabled) actions.turnOnBluetooth()
                    actions.open(QuickSettingsDestination.PairAccessory)
                },
                modifier = if (rowCount == 0) Modifier.focusRequester(firstFocus) else Modifier,
            )
        }
    }
}

@Composable
private fun OutputCheck(focused: Boolean) {
    val colors = FranklinTheme.colors
    Icon(
        imageVector = QuickSettingsIcons.Check,
        contentDescription = "Playing here",
        modifier = Modifier.size(16.dp),
        tint = if (focused) colors.onPrimary else colors.success,
    )
}

@Composable
private fun DisplaySoundPage(
    display: DisplaySnapshot,
    actions: QuickSettingsActions,
    onBack: () -> Unit,
) {
    val colors = FranklinTheme.colors
    val modes = display.supportedModes
    val firstFocus = remember { FocusRequester() }

    SubPage(
        title = "Display & sound",
        subtitle = "${display.currentModeLabel} · ${SystemTelemetry.surroundLabel(display.surroundMode)}",
        onBack = onBack,
        firstFocus = firstFocus,
    ) {
        if (modes.isNotEmpty()) {
            item(key = "resolution", contentType = "section") {
                FranklinSection(title = "Resolution") {
                    modes.forEachIndexed { index, mode ->
                        FranklinSettingRow(
                            title = mode.label,
                            subtitle = mode.subtitle,
                            showChevron = false,
                            position = FranklinShapes.groupPosition(index, modes.size),
                            onClick = { actions.selectDisplayMode(mode.modeId) },
                            modifier = if (index == 0) Modifier.focusRequester(firstFocus) else Modifier,
                            trailingContent = if (mode.modeId == display.currentModeId) {
                                { focused ->
                                    Icon(
                                        imageVector = QuickSettingsIcons.Check,
                                        contentDescription = "Current",
                                        modifier = Modifier.size(16.dp),
                                        tint = if (focused) colors.onPrimary else colors.success,
                                    )
                                }
                            } else {
                                null
                            },
                        )
                    }
                }
            }
        }
        item(key = "frameRate", contentType = "choice") {
            ChoiceSection(
                title = "Match frame rate",
                choices = DisplaySoundChoices.matchFrameRate,
                selected = display.matchFrameRateMode,
                onSelect = actions::selectMatchFrameRate,
                modifier = if (modes.isEmpty()) Modifier.focusRequester(firstFocus) else Modifier,
            )
        }
        item(key = "surround", contentType = "choice") {
            ChoiceSection(
                title = "Surround sound",
                choices = DisplaySoundChoices.surround,
                selected = display.surroundMode,
                onSelect = actions::selectSurround,
            )
        }
        item(key = "hdr", contentType = "choice") {
            ChoiceSection(
                title = "HDR format",
                choices = DisplaySoundChoices.hdrConversion,
                selected = display.hdrConversionMode,
                onSelect = actions::selectHdrConversion,
            )
        }
        item(key = "hdmiSounds", contentType = "section") {
            FranklinSection(title = "HDMI & sounds") {
                FranklinToggleRow(
                    title = "HDMI-CEC",
                    subtitle = "TV power and volume control",
                    checked = display.cecEnabled,
                    position = FranklinShapes.GroupPosition.First,
                    onToggle = actions::setHdmiCecEnabled,
                )
                FranklinToggleRow(
                    title = "UI sounds",
                    subtitle = "Navigation clicks",
                    checked = display.systemSoundsEnabled,
                    position = FranklinShapes.GroupPosition.Last,
                    onToggle = actions::setUiSoundsEnabled,
                )
            }
        }
    }
}

/**
 * A single-choice setting as a connected button group, with the chosen option's description
 * under it. [modifier] goes on the first option (focus target).
 */
@Composable
private fun ChoiceSection(
    title: String,
    choices: SettingChoiceSet,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val current = choices.choiceFor(selected)
    FranklinSection(title = title) {
        FranklinButtonGroup(modifier = Modifier.fillMaxWidth()) {
            choices.options.forEachIndexed { index, choice ->
                FranklinConnectedButton(
                    text = choice.shortLabel,
                    position = FranklinShapes.groupPosition(index, choices.options.size),
                    selected = choice.value == current.value,
                    onClick = { onSelect(choice.value) },
                    modifier = Modifier
                        .weight(1f)
                        .then(if (index == 0) modifier else Modifier),
                )
            }
        }
        Text(
            text = current.description,
            style = FranklinTheme.typography.caption,
            color = FranklinTheme.colors.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 4.dp),
        )
    }
}

/** Text sizes offered in Quick Settings, as font scales; the same steps as Accessibility settings. */
private val FontScales = listOf(0.85f, 1.0f, 1.15f, 1.3f)

private val TextSizeChoices = SettingChoiceSet(
    defaultValue = 1,
    options = listOf(
        SettingChoice(0, "Small", "Small", "Smaller text in menus and apps"),
        SettingChoice(1, "Default", "Default", "Text in menus and apps"),
        SettingChoice(2, "Large", "Large", "Larger text in menus and apps"),
        SettingChoice(3, "Largest", "Largest", "Largest text in menus and apps"),
    ),
)

/** The [FontScales] step closest to [scale]. */
private fun fontScaleIndex(scale: Float): Int =
    FontScales.indices.minBy { abs(FontScales[it] - scale) }

/**
 * Viewing aids that are safe to flip from the sofa: captions, high-contrast text and text size.
 * TalkBack is not here: it changes how the remote works, so it stays in Accessibility settings
 * behind its confirmation (and the system shortcut).
 */
@Composable
private fun AccessibilityPage(
    accessibility: AccessibilitySnapshot,
    actions: QuickSettingsActions,
    onBack: () -> Unit,
) {
    val firstFocus = remember { FocusRequester() }
    val textChoice = TextSizeChoices.choiceFor(fontScaleIndex(accessibility.fontScale))

    SubPage(
        title = "Accessibility",
        subtitle = listOf(
            if (accessibility.captionsEnabled) "Captions on" else "Captions off",
            "Text ${textChoice.shortLabel.lowercase()}",
        ).joinToString(" · "),
        onBack = onBack,
        firstFocus = firstFocus,
    ) {
        item(key = "aids", contentType = "section") {
            Column(verticalArrangement = Arrangement.spacedBy(FranklinShapes.GroupGap)) {
                FranklinToggleRow(
                    title = "Captions",
                    subtitle = "Show captions when a video has them",
                    leadingIcon = QuickSettingsIcons.Captions,
                    checked = accessibility.captionsEnabled,
                    position = FranklinShapes.GroupPosition.First,
                    onToggle = actions::setCaptionsEnabled,
                    modifier = Modifier.focusRequester(firstFocus),
                )
                FranklinToggleRow(
                    title = "High-contrast text",
                    subtitle = "Outlines text for legibility",
                    leadingIcon = QuickSettingsIcons.Contrast,
                    checked = accessibility.highContrastText,
                    position = FranklinShapes.GroupPosition.Last,
                    onToggle = actions::setHighContrastText,
                )
            }
        }
        item(key = "textSize", contentType = "choice") {
            ChoiceSection(
                title = "Text size",
                choices = TextSizeChoices,
                selected = textChoice.value,
                onSelect = { index -> actions.selectFontScale(FontScales[index]) },
            )
        }
        item(key = "settings", contentType = "row") {
            FranklinSettingRow(
                title = "Accessibility settings",
                subtitle = "TalkBack, caption style, more",
                leadingIcon = QuickSettingsIcons.Accessibility,
                position = FranklinShapes.GroupPosition.Single,
                onClick = { actions.open(QuickSettingsDestination.AccessibilitySettings) },
                trailingContent = { focused -> ExternalMark(focused) },
            )
        }
    }
}

/** A row that arrives while the page is open fades in once; rows present at open cost zero allocations. */
@Composable
private fun Modifier.fadeInOnArrival(arrived: Boolean): Modifier {
    if (!arrived) return this
    val alpha = remember { Animatable(0f) }
    var settled by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        alpha.animateTo(
            targetValue = 1f,
            animationSpec = FranklinMotion.entrance(),
        )
        settled = true
    }
    // The layer is dropped once the row is fully in, so a row at rest has none.
    return if (settled) this else this.graphicsLayer { this.alpha = alpha.value }
}

private val PlaceholderBarShape = RoundedCornerShape(FranklinShapes.NestedMinCorner)

/**
 * Section header status for the network list: a quiet "Scanning" tag with a single-clock
 * pulsing dot while a scan runs, the network count otherwise. Always 14dp tall.
 */
@Composable
private fun ScanStatusTag(scanning: Boolean, count: Int) {
    val colors = FranklinTheme.colors
    Box(modifier = Modifier.height(14.dp), contentAlignment = Alignment.CenterEnd) {
        if (!scanning) {
            Text(text = "$count", style = FranklinTheme.typography.monoTag, color = colors.onSurfaceMuted)
            return@Box
        }
        Row(
            modifier = Modifier
                .fillMaxHeight()
                .clip(CircleShape)
                .background(colors.surfaceContainerHigh)
                .padding(horizontal = 7.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FranklinSkeletonBox(
                modifier = Modifier.size(5.dp),
                shape = CircleShape,
                baseColor = colors.onSurfaceMuted,
                pulseColor = colors.onSurface,
            )
            Text(text = "SCANNING", style = FranklinTheme.typography.monoTag, color = colors.onSurfaceVariant)
        }
    }
}

/**
 * Stand-in for a network row while the first scan runs: shares the enclosing
 * [FranklinSkeletonHost] clock so zero extra [rememberInfiniteTransition] clocks are spawned.
 */
@Composable
private fun PlaceholderRow(position: FranklinShapes.GroupPosition) {
    val colors = FranklinTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(58.dp)
            .clip(FranklinShapes.groupedRow(position))
            .background(colors.surfaceContainerLow)
            .padding(horizontal = 18.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FranklinSkeletonBox(
            modifier = Modifier.size(18.dp),
            shape = PlaceholderBarShape,
            baseColor = colors.surfaceContainerHigh,
            pulseColor = colors.onSurfaceMuted,
        )
        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
            FranklinSkeletonBox(
                modifier = Modifier.width(132.dp).height(10.dp),
                shape = PlaceholderBarShape,
                baseColor = colors.surfaceContainerHigh,
                pulseColor = colors.onSurfaceMuted,
            )
            FranklinSkeletonBox(
                modifier = Modifier.width(84.dp).height(8.dp),
                shape = PlaceholderBarShape,
                baseColor = colors.surfaceContainerHigh,
                pulseColor = colors.onSurfaceMuted,
            )
        }
    }
}

/** Marks a row that leaves the sheet (opens TV Settings or another app). */
@Composable
private fun ExternalMark(focused: Boolean) {
    val colors = FranklinTheme.colors
    Icon(
        imageVector = QuickSettingsIcons.External,
        contentDescription = null,
        modifier = Modifier.size(15.dp),
        tint = if (focused) colors.onPrimary else colors.onSurfaceMuted,
    )
}

// endregion

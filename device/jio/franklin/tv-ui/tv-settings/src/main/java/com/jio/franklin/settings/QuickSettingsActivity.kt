package com.jio.franklin.settings

import android.content.Intent
import android.os.Bundle
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.jio.franklin.ui.components.FranklinButtonGroup
import com.jio.franklin.ui.components.FranklinConnectedButton
import com.jio.franklin.ui.components.FranklinDialogOverlay
import com.jio.franklin.ui.components.FranklinSection
import com.jio.franklin.ui.components.FranklinSettingRow
import com.jio.franklin.ui.components.FranklinSlider
import com.jio.franklin.ui.components.tvPointerClick
import com.jio.franklin.ui.icons.FranklinIcons
import com.jio.franklin.ui.theme.FranklinShapes
import com.jio.franklin.ui.theme.FranklinTheme
import com.jio.franklin.ui.theme.FranklinTvTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val SheetShape = RoundedCornerShape(26.dp)
private val BadgeShape = RoundedCornerShape(8.dp)
private val TileShape = RoundedCornerShape(16.dp)
private val TogglePillShape = RoundedCornerShape(14.dp)

@Immutable
private data class QuickSettingsUiState(
    val wifiSsid: String = "Wi-Fi",
    val wifiBand: String = "—",
    val displayBadge: String = "1080p",
    val audioSummary: String = "Display & Audio",
    val cecEnabled: Boolean = true,
    val soundsEnabled: Boolean = true,
    val volumePercent: Int = 50,
)

/**
 * M3E Monochrome Graphite right-docked Quick Settings side sheet.
 * - Zero main-thread I/O: telemetry loads asynchronously on Dispatchers.IO and refreshes onResume.
 * - Direct deep-links to Network, Remotes, Display & Sound, and All Settings.
 * - Official Compose for TV focusGroup + focusRestorer + initial FocusRequester + safe Restart confirmation.
 */
class QuickSettingsActivity : ComponentActivity() {

    private val uiState = MutableStateFlow(QuickSettingsUiState())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        refreshTelemetryAsync()

        setContent {
            FranklinTvTheme {
                val state by uiState.collectAsStateWithLifecycle()

                QuickSettingsSideSheet(
                    state = state,
                    onToggleCec = {
                        val next = !uiState.value.cecEnabled
                        uiState.update { it.copy(cecEnabled = next) }
                        lifecycleScope.launch(Dispatchers.IO) {
                            runCatching {
                                Settings.Global.putInt(contentResolver, "hdmi_control_enabled", if (next) 1 else 0)
                            }
                        }
                    },
                    onToggleSounds = {
                        val next = !uiState.value.soundsEnabled
                        uiState.update { it.copy(soundsEnabled = next) }
                        lifecycleScope.launch(Dispatchers.IO) {
                            runCatching {
                                Settings.System.putInt(contentResolver, Settings.System.SOUND_EFFECTS_ENABLED, if (next) 1 else 0)
                            }
                        }
                    },
                    onSetVolume = { pct ->
                        val applied = SystemTelemetry.setMediaVolumePercent(this, pct)
                        uiState.update { it.copy(volumePercent = applied) }
                    },
                    onOpenWifiSettings = { openSettingsAction(Settings.ACTION_WIFI_SETTINGS) },
                    onOpenRemotesSettings = { openSettingsAction(Settings.ACTION_BLUETOOTH_SETTINGS) },
                    onOpenDisplaySettings = { openSettingsAction(Settings.ACTION_DISPLAY_SETTINGS) },
                    onOpenAllSettings = { openSettingsAction(Settings.ACTION_SETTINGS) },
                    onSleep = {
                        runCatching {
                            val pm = getSystemService(PowerManager::class.java)
                            PowerManager::class.java.getMethod(
                                "goToSleep",
                                Long::class.javaPrimitiveType,
                            ).invoke(pm, SystemClock.uptimeMillis())
                        }
                        finish()
                    },
                    onRestart = {
                        SystemTelemetry.requestReboot(this, null)
                        finish()
                    },
                    onDismiss = { finish() },
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshTelemetryAsync()
    }

    private fun openSettingsAction(action: String) {
        startActivity(Intent(this, TvSettingsActivity::class.java).apply { this.action = action })
        finish()
    }

    private fun refreshTelemetryAsync() {
        lifecycleScope.launch(Dispatchers.IO) {
            val net = SystemTelemetry.readNetwork(this@QuickSettingsActivity)
            val disp = SystemTelemetry.readDisplay(this@QuickSettingsActivity, display)
            uiState.value = QuickSettingsUiState(
                wifiSsid = net.connectedWifi?.ssid ?: net.transportLabel,
                wifiBand = net.connectedWifi?.band ?: if (net.wifiEnabled) "ON" else "OFF",
                displayBadge = disp.currentModeLabel.ifBlank { "1080p" },
                audioSummary = "${SystemTelemetry.surroundLabel(disp.surroundMode)} · ${disp.currentModeLabel}",
                cecEnabled = disp.cecEnabled,
                soundsEnabled = disp.systemSoundsEnabled,
                volumePercent = disp.mediaVolumePercent,
            )
        }
    }
}

@Composable
private fun QuickSettingsSideSheet(
    state: QuickSettingsUiState,
    onToggleCec: () -> Unit,
    onToggleSounds: () -> Unit,
    onSetVolume: (Int) -> Unit,
    onOpenWifiSettings: () -> Unit,
    onOpenRemotesSettings: () -> Unit,
    onOpenDisplaySettings: () -> Unit,
    onOpenAllSettings: () -> Unit,
    onSleep: () -> Unit,
    onRestart: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = FranklinTheme.colors
    val scope = rememberCoroutineScope()
    val firstFocus = remember { FocusRequester() }
    var visible by remember { mutableStateOf(false) }
    var showRestartConfirm by remember { mutableStateOf(false) }
    var clockText by remember { mutableStateOf(formatTime()) }
    var dateText by remember { mutableStateOf(formatDate()) }

    fun dismissSmoothly() {
        if (!visible) return
        visible = false
        scope.launch {
            delay(170L)
            onDismiss()
        }
    }

    LaunchedEffect(Unit) {
        visible = true
        while (true) {
            clockText = formatTime()
            dateText = formatDate()
            delay(15_000L)
        }
    }

    BackHandler {
        if (showRestartConfirm) {
            showRestartConfirm = false
        } else {
            dismissSmoothly()
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // Dimmed backdrop + ambient clock & date
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(150)),
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xB80E0F12))
                    .pointerInput(Unit) { detectTapGestures(onTap = { dismissSmoothly() }) },
            ) {
                Column(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(start = 52.dp, top = 44.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = clockText,
                        style = FranklinTheme.typography.monoMetric.copy(fontSize = 44.sp),
                        color = colors.onSurface.copy(alpha = 0.22f),
                    )
                    Text(
                        text = dateText,
                        style = FranklinTheme.typography.body,
                        color = colors.onSurface.copy(alpha = 0.18f),
                    )
                }
            }
        }

        // Right-docked floating M3E Graphite Side Sheet
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(tween(160)) + slideInHorizontally(tween(220)) { it / 3 },
            exit = fadeOut(tween(140)) + slideOutHorizontally(tween(160)) { it / 3 },
            modifier = Modifier.align(Alignment.CenterEnd),
        ) {
            LaunchedEffect(Unit) {
                runCatching { firstFocus.requestFocus() }
            }
            Column(
                modifier = Modifier
                    .padding(18.dp)
                    .width(366.dp)
                    .fillMaxHeight()
                    .clip(SheetShape)
                    .background(colors.surfaceContainerLow)
                    .border(1.dp, colors.outline, SheetShape)
                    .pointerInput(Unit) { detectTapGestures { /* consume clicks inside sheet */ } }
                    .focusGroup()
                    .focusRestorer()
                    .padding(20.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    // Header: Quick Settings | [1080p 60Hz] [03:58]
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Quick Settings",
                            style = FranklinTheme.typography.screenTitle.copy(fontSize = 20.sp),
                            color = colors.onSurface,
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .clip(BadgeShape)
                                    .background(colors.surfaceContainer)
                                    .padding(horizontal = 8.dp, vertical = 3.dp),
                            ) {
                                Text(
                                    text = state.displayBadge,
                                    style = FranklinTheme.typography.monoTag,
                                    color = colors.onSurfaceVariant,
                                )
                            }
                            Text(
                                text = clockText,
                                style = FranklinTheme.typography.monoValue,
                                color = colors.onSurfaceVariant,
                            )
                        }
                    }

                    // 2x2 Quick Tile Grid
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusGroup()
                            .focusRestorer(),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            QuickSquareTile(
                                title = state.wifiSsid,
                                badge = state.wifiBand,
                                icon = FranklinIcons.Wifi,
                                onClick = onOpenWifiSettings,
                                modifier = Modifier
                                    .weight(1f)
                                    .focusRequester(firstFocus),
                            )
                            QuickSquareTile(
                                title = "Remotes",
                                badge = "BLE",
                                icon = FranklinIcons.Bluetooth,
                                onClick = onOpenRemotesSettings,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            QuickTogglePill(
                                label = "HDMI-CEC",
                                active = state.cecEnabled,
                                onClick = onToggleCec,
                                modifier = Modifier.weight(1f),
                            )
                            QuickTogglePill(
                                label = "UI Sounds",
                                active = state.soundsEnabled,
                                onClick = onToggleSounds,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }

                    // Pill-Fill Volume Slider
                    FranklinSlider(
                        label = "Volume",
                        value = state.volumePercent / 100f,
                        valueLabel = "${state.volumePercent}%",
                        leadingIcon = FranklinIcons.Speaker,
                        pillStyle = true,
                        onValueChange = { frac -> onSetVolume((frac * 100f).toInt()) },
                    )

                    // Grouped Navigation Rows
                    FranklinSection(title = "") {
                        FranklinSettingRow(
                            title = "Display & Sound",
                            subtitle = state.audioSummary,
                            leadingIcon = FranklinIcons.Tv,
                            position = FranklinShapes.GroupPosition.First,
                            onClick = onOpenDisplaySettings,
                        )
                        FranklinSettingRow(
                            title = "All Settings",
                            leadingIcon = FranklinIcons.Settings,
                            position = FranklinShapes.GroupPosition.Last,
                            onClick = onOpenAllSettings,
                        )
                    }
                }

                // Bottom Connected Pair: Sleep | Restart
                FranklinButtonGroup(modifier = Modifier.fillMaxWidth()) {
                    FranklinConnectedButton(
                        text = "Sleep",
                        leadingIcon = FranklinIcons.Power,
                        position = FranklinShapes.GroupPosition.First,
                        onClick = onSleep,
                        modifier = Modifier.weight(1f),
                    )
                    FranklinConnectedButton(
                        text = "Restart",
                        leadingIcon = FranklinIcons.Refresh,
                        position = FranklinShapes.GroupPosition.Last,
                        onClick = { showRestartConfirm = true },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        if (showRestartConfirm) {
            FranklinDialogOverlay(
                title = "Restart device?",
                body = "Your JioSTB will reboot and return to the home screen.",
                primaryLabel = "Restart",
                onPrimary = {
                    showRestartConfirm = false
                    onRestart()
                },
                secondaryLabel = "Cancel",
                onSecondary = { showRestartConfirm = false },
                destructive = true,
            )
        }
    }
}

@Composable
private fun QuickSquareTile(
    title: String,
    badge: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = FranklinTheme.colors

    Surface(
        onClick = onClick,
        modifier = modifier
            .height(74.dp)
            .tvPointerClick(onClick = onClick),
        shape = ClickableSurfaceDefaults.shape(TileShape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = colors.surfaceContainerHigh,
            contentColor = colors.onSurface,
            focusedContainerColor = colors.primary,
            focusedContentColor = colors.onPrimary,
            pressedContainerColor = colors.primary,
            pressedContentColor = colors.onPrimary,
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border.None,
            focusedBorder = Border(BorderStroke(1.dp, colors.primary), shape = TileShape),
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = badge,
                    style = FranklinTheme.typography.monoTag,
                    color = LocalContentColor.current.copy(alpha = 0.72f),
                    maxLines = 1,
                )
            }
            Text(
                text = title,
                style = FranklinTheme.typography.rowTitle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun QuickTogglePill(
    label: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = FranklinTheme.colors

    Surface(
        onClick = onClick,
        modifier = modifier
            .height(44.dp)
            .tvPointerClick(onClick = onClick),
        shape = ClickableSurfaceDefaults.shape(TogglePillShape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (active) colors.surfaceContainerHigh else colors.surfaceContainer,
            contentColor = if (active) colors.onSurface else colors.onSurfaceVariant,
            focusedContainerColor = colors.primary,
            focusedContentColor = colors.onPrimary,
            pressedContainerColor = colors.primary,
            pressedContentColor = colors.onPrimary,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = FranklinTheme.typography.body,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = if (active) "ON" else "OFF",
                style = FranklinTheme.typography.monoTag,
                color = LocalContentColor.current.copy(alpha = if (active) 0.78f else 0.56f),
                maxLines = 1,
            )
        }
    }
}

private fun formatTime(): String = SimpleDateFormat("HH:mm", Locale.US).format(Date())
private fun formatDate(): String = SimpleDateFormat("EEEE, MMM d", Locale.US).format(Date())

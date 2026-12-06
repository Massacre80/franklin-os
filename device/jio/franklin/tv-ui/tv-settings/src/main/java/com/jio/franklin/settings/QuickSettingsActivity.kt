package com.jio.franklin.settings

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.jio.franklin.ui.components.FranklinButtonGroup
import com.jio.franklin.ui.components.FranklinConnectedButton
import com.jio.franklin.ui.components.FranklinSection
import com.jio.franklin.ui.components.FranklinSettingRow
import com.jio.franklin.ui.icons.FranklinIcons
import com.jio.franklin.ui.theme.FranklinShapes
import com.jio.franklin.ui.theme.FranklinTheme
import com.jio.franklin.ui.theme.FranklinTvTheme

/**
 * Exact Paper `System · 01 Side Sheet (Quick Settings)` right-docked M3E overlay.
 */
class QuickSettingsActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val net = SystemTelemetry.readNetwork(this)
        val disp = SystemTelemetry.readDisplay(this, display)

        setContent {
            FranklinTvTheme {
                QuickSettingsSideSheet(
                    networkLabel = net.transportLabel,
                    displayMode = disp.currentModeLabel,
                    volumePercent = disp.mediaVolumePercent,
                    onOpenPairRemote = {
                        runCatching { startActivity(Intent("com.jio.franklin.action.PAIR_REMOTE")) }
                        finish()
                    },
                    onOpenAllSettings = {
                        startActivity(Intent(this, TvSettingsActivity::class.java))
                        finish()
                    },
                    onRestart = { SystemTelemetry.requestReboot(this, null) },
                    onDismiss = { finish() },
                )
            }
        }
    }
}

@Composable
private fun QuickSettingsSideSheet(
    networkLabel: String,
    displayMode: String,
    volumePercent: Int,
    onOpenPairRemote: () -> Unit,
    onOpenAllSettings: () -> Unit,
    onRestart: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = FranklinTheme.colors
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.scrim),
        contentAlignment = Alignment.CenterEnd,
    ) {
        Column(
            modifier = Modifier
                .width(360.dp)
                .fillMaxHeight()
                .clip(FranklinShapes.SideSheet)
                .background(colors.surfaceContainerLow)
                .border(1.dp, colors.outline, FranklinShapes.SideSheet)
                .padding(24.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Quick Settings",
                        style = FranklinTheme.typography.screenTitle,
                        color = colors.onSurface,
                    )
                    Text(
                        text = "Jio JHSD200 · AOSP 17 TV",
                        style = FranklinTheme.typography.monoTag,
                        color = colors.onSurfaceMuted,
                    )
                }

                FranklinSection(title = "Controls") {
                    FranklinSettingRow(
                        title = "Network",
                        leadingIcon = FranklinIcons.Wifi,
                        value = networkLabel,
                        position = FranklinShapes.GroupPosition.First,
                        onClick = onOpenAllSettings,
                    )
                    FranklinSettingRow(
                        title = "Bluetooth & Remotes",
                        leadingIcon = FranklinIcons.Bluetooth,
                        value = "Pair",
                        position = FranklinShapes.GroupPosition.Middle,
                        onClick = onOpenPairRemote,
                    )
                    FranklinSettingRow(
                        title = "Display Output",
                        leadingIcon = FranklinIcons.Tv,
                        value = displayMode,
                        valueMonospace = true,
                        position = FranklinShapes.GroupPosition.Middle,
                        onClick = onOpenAllSettings,
                    )
                    FranklinSettingRow(
                        title = "Media Volume",
                        leadingIcon = FranklinIcons.Speaker,
                        value = "$volumePercent%",
                        valueMonospace = true,
                        position = FranklinShapes.GroupPosition.Last,
                        onClick = onOpenAllSettings,
                    )
                }
            }

            FranklinButtonGroup(modifier = Modifier.fillMaxWidth()) {
                FranklinConnectedButton(
                    text = "All Settings",
                    leadingIcon = FranklinIcons.Settings,
                    position = FranklinShapes.GroupPosition.First,
                    selected = true,
                    onClick = onOpenAllSettings,
                    modifier = Modifier.weight(1.2f),
                )
                FranklinConnectedButton(
                    text = "Restart",
                    leadingIcon = FranklinIcons.Refresh,
                    position = FranklinShapes.GroupPosition.Middle,
                    onClick = onRestart,
                    modifier = Modifier.weight(0.9f),
                )
                FranklinConnectedButton(
                    text = "Close",
                    position = FranklinShapes.GroupPosition.Last,
                    onClick = onDismiss,
                    modifier = Modifier.weight(0.75f),
                )
            }
        }
    }
}

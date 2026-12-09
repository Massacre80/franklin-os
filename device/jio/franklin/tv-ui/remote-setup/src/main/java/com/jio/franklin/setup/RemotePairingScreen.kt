package com.jio.franklin.setup

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import com.jio.franklin.ui.components.tvPointerClick
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import com.jio.franklin.ui.theme.JetBrainsMonoFontFamily
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.jio.franklin.ui.bluetooth.BluetoothAccessory
import com.jio.franklin.ui.bluetooth.BluetoothUiState
import com.jio.franklin.ui.bluetooth.FranklinRemoteIllustration
import com.jio.franklin.ui.bluetooth.PairingPhase
import com.jio.franklin.ui.components.FranklinDialogOverlay
import com.jio.franklin.ui.components.FranklinPillButton
import com.jio.franklin.ui.icons.FranklinIcons
import com.jio.franklin.ui.theme.FranklinTheme
import kotlinx.coroutines.delay

/**
 * The product shows no brand names: the bundled remote advertises a branded Bluetooth name, so it
 * is shown as "Remote". Other accessories keep their own names.
 */
internal fun neutralRemoteName(name: String?): String {
    if (name.isNullOrBlank()) return "Remote"
    return if (BRANDED_REMOTE.containsMatchIn(name)) "Remote" else name
}

private val BRANDED_REMOTE = Regex("\\bjio\\b", RegexOption.IGNORE_CASE)

/** How long "Remote connected" shows before the wizard moves on by itself. */
private const val CONNECTED_CONFIRM_MS = 1200L

private val AccessoryRowShape = RoundedCornerShape(16.dp)

/**
 * Exact Jetpack Compose for TV implementation of Paper `02 · Remote Pairing`
 * (`01 Searching`, `02 Pairing`, `03 Connected`).
 */
@Composable
fun RemotePairingScreen(
    state: BluetoothUiState,
    isFirstBoot: Boolean,
    onPairDevice: (BluetoothAccessory) -> Unit,
    onCancelPairing: () -> Unit,
    onRescan: () -> Unit,
    onConfirmPairing: (Boolean) -> Unit,
    onContinueOrSkip: () -> Unit,
) {
    val colors = FranklinTheme.colors
    val primaryActionFocus = remember { FocusRequester() }

    // Once a remote has connected, this screen stays on "Remote connected": later Bluetooth
    // updates (a stale scan restart, the bond broadcast arriving after the HID link) used to flip
    // the phase back for a moment, which restarted, or cancelled, the auto-advance below and left
    // the wizard sitting on a "connected" screen.
    // A plain latch, not state: setting it is idempotent and needs no extra recomposition.
    val latch = remember { BooleanArray(1) }
    if (state.phase == PairingPhase.Connected) latch[0] = true
    val connected = latch[0]
    val phase = if (connected) PairingPhase.Connected else state.phase
    val currentOnContinue by rememberUpdatedState(onContinueOrSkip)

    // Every phase has exactly one primary action (Skip, Cancel, Scan again or Continue), so it
    // always holds focus: a remote's OK works even before scanning starts (Idle, enabling BT).
    // Waits one frame so the phase's new button is laid out before it is focused.
    LaunchedEffect(phase) {
        withFrameNanos { }
        runCatching { primaryActionFocus.requestFocus() }
    }

    // Connected: confirm briefly with Continue focused, then move on by itself (OK moves on now).
    LaunchedEffect(connected) {
        if (!connected) return@LaunchedEffect
        delay(CONNECTED_CONFIRM_MS)
        currentOnContinue()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.surface),
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 72.dp, vertical = 48.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Left column: sleek remote vector illustration
            Box(
                modifier = Modifier
                    .weight(0.42f)
                    .fillMaxHeight(),
                contentAlignment = Alignment.Center,
            ) {
                FranklinRemoteIllustration(phase = phase)
            }

            Spacer(modifier = Modifier.width(36.dp))

            // Right column: title, instructions, Nearby/Paired Accessories card, CTA pill
            Column(
                modifier = Modifier.weight(0.58f),
                verticalArrangement = Arrangement.spacedBy(22.dp),
            ) {
                // Heading + subtitle
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val heading = when (phase) {
                        PairingPhase.Pairing, PairingPhase.Connecting -> "Pairing your remote"
                        PairingPhase.Connected -> "Remote connected"
                        else -> "Pair your remote"
                    }
                    Text(
                        text = heading,
                        style = FranklinTheme.typography.displayTitle,
                        color = colors.onSurface,
                    )
                    when (phase) {
                        PairingPhase.Pairing, PairingPhase.Connecting -> {
                            Text(
                                text = "Keep your remote nearby while it connects.",
                                style = FranklinTheme.typography.body,
                                color = colors.onSurfaceVariant,
                            )
                        }
                        PairingPhase.Connected -> {
                            Text(
                                text = "Your remote is paired and ready to use.",
                                style = FranklinTheme.typography.body,
                                color = colors.onSurfaceVariant,
                            )
                        }
                        PairingPhase.Error -> {
                            Text(
                                text = state.statusDetail
                                    ?: "Hold Back + Home for 3s or 7 + 9 for 5s to enter pairing mode.",
                                style = FranklinTheme.typography.body,
                                color = colors.error,
                            )
                        }
                        else -> {
                            val instruction = buildAnnotatedString {
                                append("Press and hold Back + Home for ")
                                withStyle(
                                    SpanStyle(
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontWeight = FontWeight.Medium,
                                        color = colors.onSurface,
                                    )
                                ) {
                                    append("3s")
                                }
                                append(" (or ")
                                withStyle(
                                    SpanStyle(
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontWeight = FontWeight.Medium,
                                        color = colors.onSurface,
                                    )
                                ) {
                                    append("7 + 9")
                                }
                                append(" for ")
                                withStyle(
                                    SpanStyle(
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontWeight = FontWeight.Medium,
                                        color = colors.onSurface,
                                    )
                                ) {
                                    append("5s")
                                }
                                append("). Your remote will pair automatically.")
                            }
                            Text(
                                text = instruction,
                                style = FranklinTheme.typography.body,
                                color = colors.onSurfaceVariant,
                            )
                        }
                    }
                }

                // Accessories status / picker card
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = if (phase == PairingPhase.Connected) "Paired Accessories" else "Nearby Accessories",
                        style = FranklinTheme.typography.sectionTitle,
                        color = colors.onSurface,
                    )

                    when (phase) {
                        PairingPhase.Pairing, PairingPhase.Connecting -> {
                            val label = if (phase == PairingPhase.Connecting) "Connecting..." else "Pairing..."
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(58.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(colors.primary)
                                    .padding(horizontal = 18.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Icon(
                                        imageVector = FranklinIcons.Bluetooth,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                        tint = colors.onPrimary,
                                    )
                                    Text(
                                        text = neutralRemoteName(state.activeDeviceName),
                                        style = FranklinTheme.typography.rowTitleFocused,
                                        color = colors.onPrimary,
                                    )
                                }
                                Text(
                                    text = label,
                                    style = FranklinTheme.typography.body,
                                    color = colors.onSecondary,
                                )
                            }
                        }

                        PairingPhase.Connected -> {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(58.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(colors.surfaceContainerLow)
                                    .border(1.dp, colors.outline, RoundedCornerShape(16.dp))
                                    .padding(horizontal = 18.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Icon(
                                        imageVector = FranklinIcons.CheckCircle,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                        tint = colors.success,
                                    )
                                    Text(
                                        text = neutralRemoteName(state.activeDeviceName),
                                        style = FranklinTheme.typography.rowTitle,
                                        color = colors.onSurface,
                                    )
                                }
                                Text(
                                    text = "Connected",
                                    style = FranklinTheme.typography.body,
                                    color = colors.success,
                                )
                            }
                        }

                        else -> {
                            if (state.nearbyDevices.isEmpty()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(58.dp)
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(colors.surfaceContainerLow)
                                        .border(1.dp, colors.outline, RoundedCornerShape(16.dp))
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
                                        text = if (phase == PairingPhase.EnablingBluetooth) {
                                            "Enabling Bluetooth..."
                                        } else {
                                            "Searching for remotes..."
                                        },
                                        style = FranklinTheme.typography.rowTitle,
                                        color = colors.onSurfaceVariant,
                                    )
                                }
                            } else {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    state.nearbyDevices.take(3).forEach { accessory ->
                                        Surface(
                                            onClick = { onPairDevice(accessory) },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(54.dp)
                                                .tvPointerClick(shape = AccessoryRowShape) { onPairDevice(accessory) },
                                            shape = ClickableSurfaceDefaults.shape(AccessoryRowShape),
                                            colors = ClickableSurfaceDefaults.colors(
                                                containerColor = colors.surfaceContainerLow,
                                                contentColor = colors.onSurface,
                                                focusedContainerColor = colors.primary,
                                                focusedContentColor = colors.onPrimary,
                                            ),
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .padding(horizontal = 18.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                            ) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                                ) {
                                                    Icon(
                                                        imageVector = FranklinIcons.Bluetooth,
                                                        contentDescription = null,
                                                        modifier = Modifier.size(16.dp),
                                                    )
                                                    Text(
                                                        text = neutralRemoteName(accessory.name),
                                                        style = FranklinTheme.typography.rowTitle,
                                                    )
                                                }
                                                Text(
                                                    text = accessory.address,
                                                    style = FranklinTheme.typography.monoTag,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Bottom action pill matching Paper `02 · Remote Pairing`
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    when (phase) {
                        PairingPhase.Pairing, PairingPhase.Connecting -> {
                            FranklinPillButton(
                                text = "Cancel",
                                onClick = onCancelPairing,
                                emphasized = false,
                                modifier = Modifier.focusRequester(primaryActionFocus),
                            )
                        }
                        PairingPhase.Connected -> {
                            FranklinPillButton(
                                text = "Continue",
                                trailingIcon = FranklinIcons.ArrowRight,
                                onClick = onContinueOrSkip,
                                emphasized = true,
                                modifier = Modifier.focusRequester(primaryActionFocus),
                            )
                        }
                        PairingPhase.Error -> {
                            FranklinPillButton(
                                text = "Scan again",
                                leadingIcon = FranklinIcons.Refresh,
                                onClick = onRescan,
                                emphasized = true,
                                modifier = Modifier.focusRequester(primaryActionFocus),
                            )
                            FranklinPillButton(
                                text = if (isFirstBoot) "Skip for now" else "Close",
                                onClick = onContinueOrSkip,
                                emphasized = false,
                            )
                        }
                        else -> {
                            FranklinPillButton(
                                text = if (isFirstBoot) "Skip for now" else "Close",
                                onClick = onContinueOrSkip,
                                emphasized = false,
                                modifier = Modifier.focusRequester(primaryActionFocus),
                            )
                        }
                    }
                }
            }
        }

        // M3E Bluetooth Passkey / Confirmation Dialog if a non-JustWorks accessory requests it
        state.confirmationPrompt?.let { prompt ->
            val body = if (prompt.passkey != null) {
                "Confirm that ${neutralRemoteName(prompt.deviceName)} displays passkey ${prompt.passkey} before pairing."
            } else {
                "Allow ${neutralRemoteName(prompt.deviceName)} to pair and connect as a Bluetooth accessory?"
            }
            FranklinDialogOverlay(
                title = "Pair ${neutralRemoteName(prompt.deviceName)}?",
                body = body,
                primaryLabel = "Pair",
                onPrimary = { onConfirmPairing(true) },
                secondaryLabel = "Cancel",
                onSecondary = { onConfirmPairing(false) },
            )
        }
    }
}

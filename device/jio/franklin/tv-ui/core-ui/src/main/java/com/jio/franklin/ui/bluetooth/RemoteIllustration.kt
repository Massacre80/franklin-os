package com.jio.franklin.ui.bluetooth

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.jio.franklin.ui.theme.FranklinTheme

/**
 * Exact Paper `02 · Remote Pairing` Jio BLE Remote vector illustration.
 * Animates the status LED and center OK key based on live [PairingPhase].
 */
@Composable
fun FranklinRemoteIllustration(
    phase: PairingPhase,
    modifier: Modifier = Modifier,
) {
    val colors = FranklinTheme.colors
    val infinite = rememberInfiniteTransition(label = "remotePulse")
    val pulseScale by infinite.animateFloat(
        initialValue = 0.92f,
        targetValue = 1.28f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "pulseScale",
    )
    val pulseAlpha by infinite.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "pulseAlpha",
    )

    val ledColor by animateColorAsState(
        targetValue = when (phase) {
            PairingPhase.Connected -> colors.success
            PairingPhase.Pairing, PairingPhase.Connecting -> colors.secondary
            PairingPhase.Error -> colors.error
            else -> colors.onSurfaceMuted
        },
        animationSpec = tween(250),
        label = "ledColor",
    )

    val centerButtonColor by animateColorAsState(
        targetValue = when (phase) {
            PairingPhase.Pairing, PairingPhase.Connecting -> colors.secondary
            PairingPhase.Connected -> colors.surfaceContainerHigh
            else -> colors.primary
        },
        animationSpec = tween(250),
        label = "centerBtnColor",
    )

    Box(
        modifier = modifier.size(width = 160.dp, height = 340.dp),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.size(width = 112.dp, height = 316.dp)) {
            val w = size.width
            val h = size.height
            val cx = w / 2f

            // Remote body
            drawRoundRect(
                color = colors.surfaceContainerLow,
                topLeft = Offset.Zero,
                size = Size(w, h),
                cornerRadius = CornerRadius(24.dp.toPx(), 24.dp.toPx()),
            )
            drawRoundRect(
                color = colors.outlineStrong,
                topLeft = Offset.Zero,
                size = Size(w, h),
                cornerRadius = CornerRadius(24.dp.toPx(), 24.dp.toPx()),
                style = Stroke(width = 1.2.dp.toPx()),
            )

            // Top status LED (with soft halo when pairing or connected)
            val ledCenter = Offset(cx, 24.dp.toPx())
            if (phase == PairingPhase.Pairing || phase == PairingPhase.Connecting || phase == PairingPhase.Connected) {
                drawCircle(
                    color = ledColor.copy(alpha = 0.25f),
                    radius = 8.dp.toPx(),
                    center = ledCenter,
                )
            }
            drawCircle(
                color = ledColor,
                radius = 3.2.dp.toPx(),
                center = ledCenter,
            )

            // D-pad ring
            val dpadCenter = Offset(cx, 88.dp.toPx())
            val dpadRadius = 36.dp.toPx()

            if (phase == PairingPhase.Scanning || phase == PairingPhase.EnablingBluetooth || phase == PairingPhase.Pairing) {
                drawCircle(
                    color = (if (phase == PairingPhase.Pairing) colors.secondary else colors.primary)
                        .copy(alpha = pulseAlpha),
                    radius = dpadRadius * pulseScale,
                    center = dpadCenter,
                    style = Stroke(width = 1.5.dp.toPx()),
                )
            }

            drawCircle(
                color = colors.surfaceContainer,
                radius = dpadRadius,
                center = dpadCenter,
            )
            drawCircle(
                color = colors.outlineStrong,
                radius = dpadRadius,
                center = dpadCenter,
                style = Stroke(width = 1.dp.toPx()),
            )

            // Center OK button
            drawCircle(
                color = centerButtonColor,
                radius = 15.dp.toPx(),
                center = dpadCenter,
            )

            // 2x2 action keys (Back, Home, Voice, Menu)
            val keyColor = colors.surfaceContainerHigh
            val keyRadius = 9.dp.toPx()
            val row1Y = 160.dp.toPx()
            val row2Y = 190.dp.toPx()
            val leftX = cx - 18.dp.toPx()
            val rightX = cx + 18.dp.toPx()

            drawCircle(color = keyColor, radius = keyRadius, center = Offset(leftX, row1Y))
            drawCircle(color = keyColor, radius = keyRadius, center = Offset(rightX, row1Y))
            drawCircle(color = keyColor, radius = keyRadius, center = Offset(leftX, row2Y))
            drawCircle(color = keyColor, radius = keyRadius, center = Offset(rightX, row2Y))

            // Volume rocker pill
            val rockerW = 14.dp.toPx()
            val rockerH = 42.dp.toPx()
            drawRoundRect(
                color = keyColor,
                topLeft = Offset(cx - rockerW / 2f, 224.dp.toPx()),
                size = Size(rockerW, rockerH),
                cornerRadius = CornerRadius(rockerW / 2f, rockerW / 2f),
            )

            // Bottom subtle mic/logo bar
            val barW = 28.dp.toPx()
            val barH = 4.dp.toPx()
            drawRoundRect(
                color = colors.outlineStrong,
                topLeft = Offset(cx - barW / 2f, 286.dp.toPx()),
                size = Size(barW, barH),
                cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
            )
        }
    }
}

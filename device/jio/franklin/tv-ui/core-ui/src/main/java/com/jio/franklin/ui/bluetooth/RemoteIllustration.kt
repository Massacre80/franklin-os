package com.jio.franklin.ui.bluetooth

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.jio.franklin.ui.motion.FranklinMotion
import com.jio.franklin.ui.motion.rememberMotionEnabled
import com.jio.franklin.ui.theme.FranklinTheme

/**
 * Exact Paper `02 · Remote Pairing` Jio BLE Remote vector illustration.
 * Animates the status LED and center OK key based on live [PairingPhase].
 *
 * All animated color and pulse values are read inside `drawWithCache` / `onDrawBehind`
 * (Draw phase only) so transitions never trigger recomposition or geometry reallocations.
 */
@Composable
fun FranklinRemoteIllustration(
    phase: PairingPhase,
    modifier: Modifier = Modifier,
) {
    val colors = FranklinTheme.colors
    val motionEnabled = rememberMotionEnabled()
    val pulsing = motionEnabled &&
        (phase == PairingPhase.Scanning || phase == PairingPhase.EnablingBluetooth || phase == PairingPhase.Pairing)
    val pulse = remember { Animatable(0f) }
    LaunchedEffect(pulsing) {
        if (!pulsing) {
            pulse.snapTo(0f)
            return@LaunchedEffect
        }
        while (true) {
            pulse.snapTo(0f)
            pulse.animateTo(1f, tween(durationMillis = 1900, easing = LinearEasing))
        }
    }

    val ledColor = animateColorAsState(
        targetValue = when (phase) {
            PairingPhase.Connected -> colors.success
            PairingPhase.Pairing, PairingPhase.Connecting -> colors.secondary
            PairingPhase.Error -> colors.error
            else -> colors.onSurfaceMuted
        },
        animationSpec = FranklinMotion.quick(),
        label = "ledColor",
    )

    val centerButtonColor = animateColorAsState(
        targetValue = when (phase) {
            PairingPhase.Pairing, PairingPhase.Connecting -> colors.secondary
            PairingPhase.Connected -> colors.surfaceContainerHigh
            else -> colors.primary
        },
        animationSpec = FranklinMotion.quick(),
        label = "centerBtnColor",
    )

    val showLedHalo = phase == PairingPhase.Pairing || phase == PairingPhase.Connecting || phase == PairingPhase.Connected
    val pulseBaseColor = if (phase == PairingPhase.Pairing) colors.secondary else colors.primary

    Box(
        modifier = modifier.size(width = 160.dp, height = 340.dp),
        contentAlignment = Alignment.Center,
    ) {
        Spacer(
            modifier = Modifier
                .size(width = 112.dp, height = 316.dp)
                .drawWithCache {
                    val w = size.width
                    val h = size.height
                    val cx = w / 2f
                    val bodySize = Size(w, h)
                    val bodyRadius = CornerRadius(24.dp.toPx(), 24.dp.toPx())
                    val bodyStroke = Stroke(width = 1.2.dp.toPx())
                    val ledCenter = Offset(cx, 24.dp.toPx())
                    val ledHaloRadius = 8.dp.toPx()
                    val ledRadius = 3.2.dp.toPx()
                    val dpadCenter = Offset(cx, 88.dp.toPx())
                    val dpadRadius = 36.dp.toPx()
                    val pulseStroke = Stroke(width = 1.5.dp.toPx())
                    val dpadStroke = Stroke(width = 1.dp.toPx())
                    val okRadius = 15.dp.toPx()
                    val keyRadius = 9.dp.toPx()
                    val row1Y = 160.dp.toPx()
                    val row2Y = 190.dp.toPx()
                    val leftX = cx - 18.dp.toPx()
                    val rightX = cx + 18.dp.toPx()
                    val key1 = Offset(leftX, row1Y)
                    val key2 = Offset(rightX, row1Y)
                    val key3 = Offset(leftX, row2Y)
                    val key4 = Offset(rightX, row2Y)
                    val rockerW = 14.dp.toPx()
                    val rockerH = 42.dp.toPx()
                    val rockerTopLeft = Offset(cx - rockerW / 2f, 224.dp.toPx())
                    val rockerSize = Size(rockerW, rockerH)
                    val rockerRadius = CornerRadius(rockerW / 2f, rockerW / 2f)
                    val barW = 28.dp.toPx()
                    val barH = 4.dp.toPx()
                    val barTopLeft = Offset(cx - barW / 2f, 286.dp.toPx())
                    val barSize = Size(barW, barH)
                    val barRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())

                    onDrawBehind {
                        drawRoundRect(
                            color = colors.surfaceContainerLow,
                            topLeft = Offset.Zero,
                            size = bodySize,
                            cornerRadius = bodyRadius,
                        )
                        drawRoundRect(
                            color = colors.outlineStrong,
                            topLeft = Offset.Zero,
                            size = bodySize,
                            cornerRadius = bodyRadius,
                            style = bodyStroke,
                        )

                        val currentLed = ledColor.value
                        if (showLedHalo) {
                            drawCircle(
                                color = currentLed.copy(alpha = 0.25f),
                                radius = ledHaloRadius,
                                center = ledCenter,
                            )
                        }
                        drawCircle(
                            color = currentLed,
                            radius = ledRadius,
                            center = ledCenter,
                        )

                        if (pulsing) {
                            val t = FranklinMotion.Ease.Standard.transform(pulse.value)
                            drawCircle(
                                color = pulseBaseColor.copy(alpha = 0.35f * (1f - t)),
                                radius = dpadRadius * (0.92f + 0.36f * t),
                                center = dpadCenter,
                                style = pulseStroke,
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
                            style = dpadStroke,
                        )

                        drawCircle(
                            color = centerButtonColor.value,
                            radius = okRadius,
                            center = dpadCenter,
                        )

                        val keyColor = colors.surfaceContainerHigh
                        drawCircle(color = keyColor, radius = keyRadius, center = key1)
                        drawCircle(color = keyColor, radius = keyRadius, center = key2)
                        drawCircle(color = keyColor, radius = keyRadius, center = key3)
                        drawCircle(color = keyColor, radius = keyRadius, center = key4)

                        drawRoundRect(
                            color = keyColor,
                            topLeft = rockerTopLeft,
                            size = rockerSize,
                            cornerRadius = rockerRadius,
                        )

                        drawRoundRect(
                            color = colors.outlineStrong,
                            topLeft = barTopLeft,
                            size = barSize,
                            cornerRadius = barRadius,
                        )
                    }
                },
        )
    }
}

package com.jio.franklin.ui.components

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.jio.franklin.ui.theme.FranklinTheme

private val SpinnerArcEasing = CubicBezierEasing(0.333f, 0f, 0.667f, 1f)

/**
 * The one circular indeterminate spinner for all Franklin TV surfaces.
 *
 * Pure Compose draw-phase rendering (`drawWithCache` + `onDrawBehind`): reading the animation
 * state inside the draw lambda avoids recomposition and layout work every frame on low-end TV
 * hardware. Replaces mobile `CircularProgressIndicator` and ad-hoc spinners.
 */
@Composable
fun FranklinSpinner(
    modifier: Modifier = Modifier,
    size: Dp = 32.dp,
    strokeWidth: Dp = (size.value * 0.1f).coerceIn(2f, 4.5f).dp,
    color: Color = Color.Unspecified,
    trackColor: Color = Color.Transparent,
) {
    val resolvedColor = if (color == Color.Unspecified) FranklinTheme.colors.primary else color
    val frame = rememberInfiniteTransition(label = "franklinSpinner").animateFloat(
        initialValue = 0f,
        targetValue = 60f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 1800, easing = LinearEasing)),
        label = "franklinSpinnerFrame",
    )
    Spacer(
        modifier = modifier
            .size(size)
            .semantics { progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate }
            .drawWithCache {
                val strokePx = strokeWidth.toPx()
                val inset = strokePx / 2f
                val arcSize = Size(
                    (this.size.width - strokePx).coerceAtLeast(1f),
                    (this.size.height - strokePx).coerceAtLeast(1f),
                )
                val topLeft = Offset(inset, inset)
                val stroke = Stroke(width = strokePx, cap = StrokeCap.Round)
                onDrawBehind {
                    if (trackColor != Color.Transparent) {
                        drawArc(
                            color = trackColor,
                            startAngle = 0f,
                            sweepAngle = 360f,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = stroke,
                        )
                    }
                    val f = frame.value
                    val start = lerp(0f, 99f, SpinnerArcEasing.transform(((f - 10f) / 50f).coerceIn(0f, 1f)))
                    val end = lerp(1f, 100f, SpinnerArcEasing.transform((f / 50f).coerceIn(0f, 1f)))
                    val sweep = ((end - start) * 3.6f).coerceAtLeast(12f)
                    drawArc(
                        color = resolvedColor,
                        startAngle = -90f + f / 60f * 360f + start * 3.6f,
                        sweepAngle = sweep,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = stroke,
                    )
                }
            },
    )
}

@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.nuvio.tv.ui.screens.settings

import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.jio.franklin.ui.components.FranklinSettingRow
import com.jio.franklin.ui.theme.FranklinTheme
import com.nuvio.tv.ui.util.isRtlLayout
import com.nuvio.tv.ui.util.keepLtr
import kotlin.math.roundToInt

@Composable
internal fun SliderSettingsItem(
    title: String,
    value: Int,
    valueText: String,
    minValue: Int,
    maxValue: Int,
    step: Int,
    onValueChange: (Int) -> Unit,
    subtitle: String? = null,
    onFocused: () -> Unit = {},
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    showStepper: Boolean = true
) {
    val span = (maxValue - minValue).toFloat()
    val progress = if (span > 0f) (value - minValue).toFloat() / span else 0f

    SliderSettingsItemLayout(
        title = title,
        valueText = valueText,
        subtitle = subtitle,
        enabled = enabled,
        progressFraction = progress,
        sliderValue = value.toFloat(),
        sliderRange = minValue.toFloat()..maxValue.toFloat(),
        onSliderProgressChange = { target ->
            val newValue = target.roundToInt().coerceIn(minValue, maxValue)
            if (newValue != value) onValueChange(newValue)
        },
        onDecrease = {
            val newValue = (value - step).coerceAtLeast(minValue)
            if (newValue != value) onValueChange(newValue)
        },
        onIncrease = {
            val newValue = (value + step).coerceAtMost(maxValue)
            if (newValue != value) onValueChange(newValue)
        },
        onFocused = onFocused,
        modifier = modifier,
        showStepper = showStepper
    )
}

@Composable
internal fun SliderSettingsItem(
    title: String,
    values: List<Int>,
    selected: Int,
    valueText: String,
    onValueChange: (Int) -> Unit,
    subtitle: String? = null,
    onFocused: () -> Unit = {},
    enabled: Boolean = true,
    modifier: Modifier = Modifier
) {
    require(values.isNotEmpty()) { "SliderSettingsItem.values must not be empty" }

    val index = values.indexOf(selected).coerceAtLeast(0)
    val lastIndex = values.lastIndex
    val progress = if (lastIndex > 0) index.toFloat() / lastIndex.toFloat() else 0f

    SliderSettingsItemLayout(
        title = title,
        valueText = valueText,
        subtitle = subtitle,
        enabled = enabled,
        progressFraction = progress,
        sliderValue = index.toFloat(),
        sliderRange = 0f..lastIndex.toFloat(),
        onSliderProgressChange = { target ->
            val newValue = values[target.roundToInt().coerceIn(0, lastIndex)]
            if (newValue != selected) onValueChange(newValue)
        },
        onDecrease = {
            val newValue = values[(index - 1).coerceAtLeast(0)]
            if (newValue != selected) onValueChange(newValue)
        },
        onIncrease = {
            val newValue = values[(index + 1).coerceAtMost(lastIndex)]
            if (newValue != selected) onValueChange(newValue)
        },
        onFocused = onFocused,
        modifier = modifier
    )
}

/**
 * A value moved with Left and Right on the remote: a settings row with a track and the value at
 * its end (Paper "Text size": "Press left or right to change"). One focus stop.
 * `showStepper` is kept for callers; the row has no plus and minus buttons any more.
 */
@Composable
private fun SliderSettingsItemLayout(
    title: String,
    valueText: String,
    subtitle: String?,
    enabled: Boolean,
    progressFraction: Float,
    sliderValue: Float,
    sliderRange: ClosedFloatingPointRange<Float>,
    onSliderProgressChange: (Float) -> Unit,
    onDecrease: () -> Unit,
    onIncrease: () -> Unit,
    onFocused: () -> Unit,
    modifier: Modifier,
    @Suppress("UNUSED_PARAMETER") showStepper: Boolean = true
) {
    val colors = FranklinTheme.colors
    val isRtl = isRtlLayout()
    FranklinSettingRow(
        title = title,
        subtitle = subtitle,
        position = settingsRowPosition(),
        onClick = {},
        enabled = enabled,
        showChevron = false,
        leadingContent = settingsIndented(null),
        trailingContent = { focused ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .width(140.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(if (focused) colors.onPrimary.copy(alpha = 0.2f) else colors.surfaceContainerHighest)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(progressFraction.coerceIn(0f, 1f))
                            .fillMaxHeight()
                            .clip(CircleShape)
                            .background(if (focused) colors.onPrimary else colors.primary)
                    )
                }
                Text(
                    text = valueText.keepLtr(),
                    style = FranklinTheme.typography.monoValue,
                    color = if (focused) colors.onPrimary else colors.onSurfaceVariant,
                    maxLines = 1
                )
            }
        },
        modifier = modifier
            .settingsRow(enabled, onFocused)
            .onPreviewKeyEvent { event ->
                if (!enabled) return@onPreviewKeyEvent false
                if (event.nativeKeyEvent.action != KeyEvent.ACTION_DOWN) return@onPreviewKeyEvent false
                when (event.nativeKeyEvent.keyCode) {
                    KeyEvent.KEYCODE_DPAD_LEFT -> {
                        if (isRtl) onIncrease() else onDecrease()
                        true
                    }
                    KeyEvent.KEYCODE_DPAD_RIGHT -> {
                        if (isRtl) onDecrease() else onIncrease()
                        true
                    }
                    else -> false
                }
            }
            .semantics {
                if (!enabled) disabled()
                progressBarRangeInfo = ProgressBarRangeInfo(sliderValue, sliderRange)
                setProgress { target ->
                    onSliderProgressChange(target)
                    true
                }
            }
    )
}

/** A colour setting: the row and a swatch of the colour (checkered when transparent). */
@Composable
internal fun ColorSettingsItem(
    title: String,
    currentColor: Color,
    showTransparent: Boolean = false,
    onClick: () -> Unit,
    onFocused: () -> Unit = {},
    enabled: Boolean = true
) {
    val colors = FranklinTheme.colors
    FranklinSettingRow(
        title = title,
        position = settingsRowPosition(),
        onClick = { if (enabled) onClick() },
        enabled = enabled,
        showChevron = false,
        leadingContent = settingsIndented(null),
        trailingContent = { focused ->
            val ring = if (focused) colors.onPrimary.copy(alpha = 0.4f) else colors.outlineStrong
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .then(
                        if (showTransparent || currentColor.alpha == 0f) {
                            Modifier.background(Brush.linearGradient(listOf(Color.White, Color.Gray, Color.White)))
                        } else {
                            Modifier.background(currentColor)
                        }
                    )
                    .border(1.dp, ring, CircleShape)
            )
        },
        modifier = Modifier
            .settingsRow(enabled, onFocused)
            .semantics {
                if (!enabled) disabled()
                role = Role.Button
            }
    )
}

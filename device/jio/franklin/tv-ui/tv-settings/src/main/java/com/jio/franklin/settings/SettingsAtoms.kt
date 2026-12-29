package com.jio.franklin.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.jio.franklin.ui.motion.franklinEnter
import com.jio.franklin.ui.theme.FranklinShapes
import com.jio.franklin.ui.theme.FranklinTheme

private val IconTileShape = RoundedCornerShape(8.dp)
private val SignalBarShape = RoundedCornerShape(1.dp)
private val SignalBarHeights = listOf(4.dp, 7.dp, 11.dp)
private val SingleRowShape = FranklinShapes.groupedRow(FranklinShapes.GroupPosition.Single)

/**
 * Shared 30 dp concentric rounded icon tile used in Wi-Fi, Bluetooth, and settings rows
 * (`18 dp` row radius − `10 dp` vertical inset = `8 dp` concentric tile radius).
 */
@Composable
internal fun SettingsIconTile(
    icon: ImageVector,
    focused: Boolean,
    muted: Boolean = false,
    iconTintOverride: Color? = null,
) {
    val colors = FranklinTheme.colors
    val tileBg = when {
        focused -> colors.onFocusSurface
        muted -> colors.surfaceContainer
        else -> colors.surfaceContainerHigh
    }
    val tint = iconTintOverride ?: when {
        focused -> colors.focusSurface
        muted -> colors.onSurfaceMuted
        else -> colors.onSurface
    }
    Box(
        modifier = Modifier
            .size(30.dp)
            .clip(IconTileShape)
            .background(tileBg),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(16.dp),
            tint = tint,
        )
    }
}

/**
 * Shared non-focusable informational / empty-state row matching the grouped row lane
 * (`18 dp` horizontal padding, optional `30 dp` icon slot, concentric `GroupPosition` shape).
 */
@Composable
internal fun SettingsNoteRow(
    text: String,
    icon: ImageVector? = null,
    position: FranklinShapes.GroupPosition = FranklinShapes.GroupPosition.Single,
    isError: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val colors = FranklinTheme.colors
    val shape = if (position == FranklinShapes.GroupPosition.Single) SingleRowShape else FranklinShapes.groupedRow(position)
    Row(
        modifier = modifier
            .franklinEnter()
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(shape)
            .background(colors.surfaceContainerLow)
            .padding(horizontal = 18.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (icon != null) {
            Box(
                modifier = Modifier.size(30.dp),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(15.dp),
                    tint = colors.onSurfaceMuted,
                )
            }
        }
        Text(
            text = text,
            style = FranklinTheme.typography.body,
            color = if (isError) colors.error else colors.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Shared 3-bar signal strength indicator (`1..3` filled bars out of 3), hoisted shapes/heights
 * so zero allocations occur during recomposition.
 */
@Composable
internal fun SettingsSignalBars(
    barsFilled: Int,
    focused: Boolean,
) {
    val colors = FranklinTheme.colors
    val filled = barsFilled.coerceIn(1, 3)
    val activeColor = if (focused) colors.onPrimary else colors.onSurfaceVariant
    val inactiveColor = if (focused) colors.onPrimary.copy(alpha = 0.25f) else colors.onSurfaceMuted.copy(alpha = 0.28f)
    Row(
        modifier = Modifier.size(width = 16.dp, height = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.Bottom,
    ) {
        SignalBarHeights.forEachIndexed { idx, h ->
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(h)
                    .clip(SignalBarShape)
                    .background(if (idx < filled) activeColor else inactiveColor),
            )
        }
    }
}

@Immutable
internal data class SettingsSummaryCell(
    val label: String,
    val value: String,
    val weight: Float = 1f,
    val mono: Boolean = false,
    val muted: Boolean = false,
)

/**
 * Shared read-only 4-column summary card (Wi-Fi Signal/IP, Bluetooth Details, Ethernet Info).
 */
@Composable
internal fun SettingsSummaryRow(
    cells: List<SettingsSummaryCell>,
    modifier: Modifier = Modifier,
) {
    val colors = FranklinTheme.colors
    Row(
        modifier = modifier
            .franklinEnter()
            .fillMaxWidth()
            .height(58.dp)
            .clip(SingleRowShape)
            .background(colors.surfaceContainerLow)
            .padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        cells.forEach { cell ->
            Column(
                modifier = Modifier.weight(cell.weight),
                verticalArrangement = Arrangement.spacedBy(1.dp),
            ) {
                Text(
                    text = cell.label,
                    style = FranklinTheme.typography.caption,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = cell.value,
                    style = if (cell.mono) FranklinTheme.typography.monoValue else FranklinTheme.typography.rowTitle,
                    color = if (cell.muted || cell.value == "—") colors.onSurfaceMuted else colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

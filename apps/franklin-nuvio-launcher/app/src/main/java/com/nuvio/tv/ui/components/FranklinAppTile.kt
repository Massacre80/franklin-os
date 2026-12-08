package com.nuvio.tv.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.jio.franklin.ui.theme.FranklinLayout
import com.jio.franklin.ui.theme.FranklinTheme
import com.nuvio.tv.core.apps.AppTileVisual
import com.nuvio.tv.core.apps.InstalledApp

/**
 * The app tile's size: Home's pinned row and the Apps page grid use the same tile, five across the
 * content width, so a pinned app lines up with its place on the Apps page.
 */
object FranklinAppTileDefaults {
    const val Columns = 5
    val Gap = 12.dp
    val Height = 62.dp
    val Width = (FranklinLayout.ContentWidth - Gap * (Columns - 1)) / Columns
    val Radius = 15.dp
    val IconSize = 26.dp
}

/**
 * An app tile (Paper "Pinned app"): the app's icon and name on a soft tint of the icon's colour.
 * Focused, the whole tile fills primary with onPrimary text (Paper "Filled Focused"), no ring.
 * [visual] comes from InstalledAppsViewModel.tileVisual, so the icon (icon pack, picked image or
 * the app's own) is the same wherever the tile is shown.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun FranklinAppTile(
    app: InstalledApp,
    visual: AppTileVisual?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    onFocused: () -> Unit = {},
) {
    val colors = FranklinTheme.colors
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(FranklinAppTileDefaults.Radius)
    val base = colors.surfaceContainer
    val tint = visual?.tintColor?.let { Color(it) } ?: base
    val gradient = remember(tint, base) {
        Brush.linearGradient(listOf(tint, base), start = Offset.Zero, end = Offset(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY))
    }
    Surface(
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = modifier
            .height(FranklinAppTileDefaults.Height)
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocused()
            }
            // Mouse / touch: TV Surface only reacts to D-pad and Enter.
            .pointerInput(app.packageName) {
                detectTapGestures(onTap = { onClick() }, onLongPress = onLongClick?.let { { _ -> it() } })
            },
        shape = ClickableSurfaceDefaults.shape(shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent,
            focusedContainerColor = colors.primary,
            contentColor = colors.onSurface,
            focusedContentColor = colors.onPrimary
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(BorderStroke(1.dp, colors.outline), shape = shape),
            focusedBorder = Border.None
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .then(if (focused) Modifier else Modifier.background(gradient, shape))
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(9.dp, Alignment.CenterHorizontally)
        ) {
            visual?.foreground?.let { bmp ->
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.size(FranklinAppTileDefaults.IconSize)
                )
            }
            Text(
                text = app.label,
                style = FranklinTheme.typography.sidebarLabel.copy(fontWeight = FontWeight.SemiBold),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

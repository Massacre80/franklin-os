package com.jio.franklin.ui.components

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import com.jio.franklin.ui.icons.FranklinHugeIcons
import androidx.tv.material3.Icon
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import android.view.KeyEvent as NativeKeyEvent
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.Text
import com.jio.franklin.ui.theme.FranklinShapes
import com.jio.franklin.ui.theme.FranklinTheme

/** Aspect ratios of media tiles: portrait poster (2:3), landscape still (16:9), square. */
object FranklinPosterAspect {
    const val Portrait = 2f / 3f
    const val Landscape = 16f / 9f
    const val Square = 1f
}

/**
 * Media tile (Paper "Movies & TV" / Discover poster card): the artwork fills the tile, a soft
 * fade into the page surface carries the title and a caption line inside the bottom edge.
 *
 * Resting: 1dp outline. Focused: 2dp primary border, no scale (the same focus as [FranklinCard]),
 * so a dense grid never overlaps its neighbours.
 *
 * Top edge (Paper): [tag] chip at the left (maturity rating, source app), [rating] chip with a
 * star at the right. [badge] adds marks before the tag (e.g. watched). [progress] (0..1) draws a
 * playback bar under the caption (Continue Watching). [image] draws the artwork (the app supplies
 * its image loader).
 *
 * Corners are concentric: chips sit [ContentInset] inside the tile, so their radius is the
 * tile's 16dp minus that inset.
 */
@Composable
fun FranklinPosterCard(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    caption: String? = null,
    aspectRatio: Float = FranklinPosterAspect.Portrait,
    onLongClick: (() -> Unit)? = null,
    tag: String? = null,
    rating: String? = null,
    progress: Float? = null,
    badge: (@Composable () -> Unit)? = null,
    image: @Composable BoxScope.() -> Unit,
) {
    val colors = FranklinTheme.colors
    val typography = FranklinTheme.typography
    // A plain focusable box instead of tv-material's clickable Surface: Surface animates its zIndex
    // (and scale) with animate*AsState read during composition, so every D-pad step recomposed the
    // card losing focus and the card gaining it on each frame of a ~300 ms animation, plus a
    // `composed` key handler per tile. This tile has no scale, glow or colour change on focus, so the
    // only focus visual (1dp outline -> 2dp primary) is drawn here and read in the draw phase only.
    val interactionSource = remember { MutableInteractionSource() }
    val focused = interactionSource.collectIsFocusedAsState()
    val longClicked = remember { booleanArrayOf(false) }
    val shape = FranklinShapes.MediaCard
    val outline = colors.outline
    val focusedOutline = colors.primary
    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(aspectRatio)
            // Same keys and long-press rule as tv-material's Surface (DPAD_CENTER / ENTER; the
            // first key repeat is a long press, the release after it is not a click).
            .onKeyEvent { event ->
                val native = event.nativeKeyEvent
                if (native.keyCode != NativeKeyEvent.KEYCODE_DPAD_CENTER &&
                    native.keyCode != NativeKeyEvent.KEYCODE_ENTER &&
                    native.keyCode != NativeKeyEvent.KEYCODE_NUMPAD_ENTER
                ) return@onKeyEvent false
                when (native.action) {
                    NativeKeyEvent.ACTION_DOWN -> if (native.repeatCount == 1 && onLongClick != null) {
                        longClicked[0] = true
                        onLongClick()
                    }
                    NativeKeyEvent.ACTION_UP -> if (longClicked[0]) longClicked[0] = false else onClick()
                }
                true
            }
            .focusable(interactionSource = interactionSource)
            .semantics(mergeDescendants = true) {
                role = Role.Button
                onClick { onClick(); true }
                if (onLongClick != null) onLongClick { onLongClick(); true }
            }
            .tvPointerClick(onClick = onClick)
            .drawWithCache {
                val resting = Stroke(width = 1.dp.toPx())
                val active = Stroke(width = 2.dp.toPx())
                fun outlineFor(stroke: Stroke) = shape.createOutline(
                    Size(size.width - stroke.width, size.height - stroke.width), layoutDirection, this
                )
                val restingOutline = outlineFor(resting)
                val activeOutline = outlineFor(active)
                onDrawWithContent {
                    drawContent()
                    // Inset by half the stroke so the line sits inside the tile like Modifier.border.
                    if (focused.value) {
                        translate(active.width / 2, active.width / 2) {
                            drawOutline(activeOutline, focusedOutline, style = active)
                        }
                    } else {
                        translate(resting.width / 2, resting.width / 2) {
                            drawOutline(restingOutline, outline, style = resting)
                        }
                    }
                }
            }
            .clip(shape)
            .background(colors.surfaceContainer),
    ) {
        CompositionLocalProvider(LocalContentColor provides colors.onSurface) {
            image()
            // Paper: surface 0% at 45% of the height -> 92% at the bottom edge. Drawn only over the
            // lower 55% (the upper part is fully transparent), so the GPU blends 45% fewer pixels
            // per tile than a full-tile gradient, and the brush is built once per size.
            val scrimColor = colors.surface
            Spacer(
                modifier = Modifier
                    .matchParentSize()
                    .drawWithCache {
                        val top = size.height * 0.45f
                        val brush = Brush.verticalGradient(
                            0f to scrimColor.copy(alpha = 0f),
                            1f to scrimColor.copy(alpha = 0.92f),
                            startY = top,
                            endY = size.height,
                        )
                        onDrawBehind {
                            drawRect(brush, topLeft = Offset(0f, top), size = Size(size.width, size.height - top))
                        }
                    }
            )
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(ContentInset),
                verticalArrangement = Arrangement.spacedBy(1.dp),
            ) {
                Text(
                    text = title,
                    // A step under body (12.5) so two lines hold longer titles on a 141dp tile.
                    style = typography.buttonCompact,
                    color = colors.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!caption.isNullOrBlank()) {
                    Text(
                        text = caption,
                        style = typography.caption,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (progress != null) {
                    Box(
                        modifier = Modifier
                            .padding(top = 5.dp)
                            .fillMaxWidth()
                            .height(3.dp)
                            .background(colors.onSurface.copy(alpha = 0.22f), CircleShape)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(progress.coerceIn(0f, 1f))
                                .fillMaxHeight()
                                .background(colors.primary, CircleShape)
                        )
                    }
                }
            }
            if (badge != null || !tag.isNullOrBlank() || !rating.isNullOrBlank()) {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .fillMaxWidth()
                        .padding(ContentInset),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        badge?.invoke()
                        if (!tag.isNullOrBlank()) FranklinTileChip(text = tag)
                    }
                    if (!rating.isNullOrBlank()) FranklinTileChip(text = rating, icon = FranklinHugeIcons.Star)
                }
            }
        }
    }
}

/** Inset of the chips and text from the tile edge. */
private val ContentInset = 8.dp

/** Chip radius, concentric with the tile: tile radius minus [ContentInset]. */
private val ChipRadius = 16.dp - ContentInset

/** Chip on a media tile (Paper poster chip): page surface at 78%, concentric corners, 10sp SemiBold. */
@Composable
fun FranklinTileChip(text: String, icon: ImageVector? = null) {
    val colors = FranklinTheme.colors
    Row(
        modifier = Modifier
            .background(colors.surface.copy(alpha = 0.78f), RoundedCornerShape(ChipRadius))
            .padding(horizontal = 6.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(imageVector = icon, contentDescription = null, tint = colors.onSurface, modifier = Modifier.size(10.dp))
        }
        Text(
            text = text,
            style = FranklinTheme.typography.caption.copy(fontSize = 10.sp, lineHeight = 12.sp, fontWeight = FontWeight.SemiBold),
            color = colors.onSurface,
            maxLines = 1,
        )
    }
}

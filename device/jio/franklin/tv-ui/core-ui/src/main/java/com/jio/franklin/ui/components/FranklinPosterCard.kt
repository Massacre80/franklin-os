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
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.roundToInt
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.Text
import com.jio.franklin.ui.motion.franklinFocusLift
import com.jio.franklin.ui.motion.rememberFranklinRestingCache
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
 *
 * [drawContainer]: the surfaceContainer fill behind the artwork. An app whose [image] paints that
 * colour itself while loading (placeholder) can pass false: the fill is otherwise hidden under
 * the artwork but still shaded by the GPU on every frame (the tile's rounded clip makes the
 * artwork draw blended, so the fill underneath is never culled).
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
    drawContainer: Boolean = true,
    /** Title lines: 2 for posters; 1 for wide tiles whose art should show (Paper Calendar agenda). */
    titleMaxLines: Int = 2,
    /** [badge] at the top right instead of before the tag (Paper Calendar agenda: Premiere, New, Live). */
    badgeAtEnd: Boolean = false,
    /** Focus scale lift (Google TV / Apple TV–style borderless focus). Pass 1.0f in ultra-tight grids. */
    focusedScale: Float = 1.055f,
    /** Reuse the resting tile as one cached texture while it scrolls. False for a tile whose content animates. */
    cacheAtRest: Boolean = true,
    image: @Composable BoxScope.() -> Unit,
) {
    val colors = FranklinTheme.colors
    val typography = FranklinTheme.typography
    // Borderless media-card focus (Google TV / Apple TV pattern): smooth GPU-only graphicsLayer
    // scale lift + soft elevation shadow + zIndex + 150ms press (back to resting size while OK is held) + subtle specular glass edge,
    // with zero harsh white border box cluttering artwork and zero recomposition per animation frame.
    val interactionSource = remember { MutableInteractionSource() }
    val focused = interactionSource.collectIsFocusedAsState()
    val restingCache = rememberFranklinRestingCache { cacheAtRest && !focused.value }
    val longClicked = remember { booleanArrayOf(false) }
    val pressedDown = remember { booleanArrayOf(false) }
    val activePress = remember { arrayOfNulls<PressInteraction.Press>(1) }
    val shape = FranklinShapes.MediaCard
    val restingOutline = colors.outline.copy(alpha = 0.55f)
    val specularEdge = Color.White.copy(alpha = 0.22f)
    val focusSheen = Color.White.copy(alpha = 0.05f)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(aspectRatio)
            .franklinFocusLift(
                interactionSource = interactionSource,
                shape = shape,
                focusedScale = focusedScale,
            )
            // A press is released by the KeyUp on this card. If focus leaves while OK is still
            // down (a dialog or overlay takes it, the list moves focus), that KeyUp goes elsewhere:
            // cancel the press here, or the lift would rest at the pressed scale for good.
            .onFocusChanged { state ->
                if (!state.isFocused) {
                    pressedDown[0] = false
                    longClicked[0] = false
                    activePress[0]?.let {
                        interactionSource.tryEmit(PressInteraction.Cancel(it))
                        activePress[0] = null
                    }
                }
            }
            // Same keys and long-press rule as tv-material's Surface (DPAD_CENTER / ENTER; the
            // first key repeat is a long press, the release after it is not a click). Emits
            // PressInteraction so franklinFocusLift plays the press response, and ignores
            // straggler KeyUp events without a matching KeyDown on this card.
            .onKeyEvent { event ->
                if (!event.key.isTvSelectKey()) return@onKeyEvent false
                when (event.type) {
                    KeyEventType.KeyDown -> {
                        if (event.nativeKeyEvent.repeatCount == 0) {
                            pressedDown[0] = true
                            longClicked[0] = false
                            val press = PressInteraction.Press(Offset.Zero)
                            activePress[0] = press
                            interactionSource.tryEmit(press)
                        } else if (event.nativeKeyEvent.repeatCount == 1 && pressedDown[0] && onLongClick != null) {
                            longClicked[0] = true
                            activePress[0]?.let {
                                interactionSource.tryEmit(PressInteraction.Cancel(it))
                                activePress[0] = null
                            }
                            onLongClick()
                        }
                    }
                    KeyEventType.KeyUp -> {
                        activePress[0]?.let {
                            interactionSource.tryEmit(PressInteraction.Release(it))
                            activePress[0] = null
                        }
                        if (!pressedDown[0]) return@onKeyEvent false
                        pressedDown[0] = false
                        if (longClicked[0]) {
                            longClicked[0] = false
                        } else {
                            onClick()
                        }
                    }
                    else -> return@onKeyEvent false
                }
                true
            }
            .focusable(interactionSource = interactionSource)
            .semantics(mergeDescendants = true) {
                role = Role.Button
                onClick { onClick(); true }
                if (onLongClick != null) onLongClick { onLongClick(); true }
            }
            .tvPointerClick(shape = shape, onLongClick = onLongClick, onClick = onClick)
            // A resting tile is rendered once into its own texture and that texture is reused on
            // every frame of a scroll: one textured quad per tile instead of its seven or so
            // clipped draws (artwork, scrim, rounded clip, chips, star, outline, text), which on a
            // grid of 24 tiles is what kept the render thread over its frame budget (measured on
            // franklin: ~170 draws, 10.6 ms of render-thread work per frame). The texture is
            // redrawn only when the tile's own content changes (its artwork arriving). The focused
            // tile draws directly instead, so its scaled-up text and art stay sharp.
            .graphicsLayer {
                compositingStrategy =
                    if (restingCache.value && !focused.value) CompositingStrategy.Offscreen else CompositingStrategy.Auto
            }
            .drawWithCache {
                val hairline = Stroke(width = 0.75.dp.toPx())
                val insetOutline = shape.createOutline(
                    Size(size.width - hairline.width, size.height - hairline.width),
                    layoutDirection,
                    this,
                )
                val fullOutline = shape.createOutline(size, layoutDirection, this)
                onDrawWithContent {
                    drawContent()
                    if (focused.value) {
                        // Delicate tvOS-style glass sheen + specular hairline — no heavy border box.
                        drawOutline(fullOutline, focusSheen)
                        translate(hairline.width / 2, hairline.width / 2) {
                            drawOutline(insetOutline, specularEdge, style = hairline)
                        }
                    } else {
                        translate(hairline.width / 2, hairline.width / 2) {
                            drawOutline(insetOutline, restingOutline, style = hairline)
                        }
                    }
                }
            }
            .clip(shape)
            .then(if (drawContainer) Modifier.background(colors.surfaceContainer) else Modifier),
    ) {
        run {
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
                            // The ramp is a small pre-rendered bitmap stretched with bilinear filtering
                            // (one texture lookup per pixel instead of a gradient evaluated per pixel
                            // on every frame, for a dozen-plus tiles on a weak TV GPU); same colours.
                            val top = size.height * 0.45f
                            val ramp = posterScrimRamp(scrimColor)
                            val dstOffset = IntOffset(0, top.roundToInt())
                            val dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt() - dstOffset.y)
                            onDrawBehind {
                                drawImage(ramp, dstOffset = dstOffset, dstSize = dstSize, filterQuality = FilterQuality.Low)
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
                        // Constant SemiBold avoids Paragraph re-shaping on every focus move.
                        style = typography.buttonCompact,
                        color = colors.onSurface,
                        maxLines = titleMaxLines,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!caption.isNullOrBlank()) {
                        Text(
                            text = caption,
                            style = typography.caption,
                            // Constant colour keeps focused.value strictly in the draw/layer phase
                            // (0 recompositions per D-pad focus step across poster rows and grids).
                            color = colors.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (progress != null) {
                        val clampedProgress = progress.coerceIn(0f, 1f)
                        val trackColor = colors.onSurface.copy(alpha = 0.22f)
                        val fillColor = colors.primary
                        Spacer(
                            modifier = Modifier
                                .padding(top = 5.dp)
                                .fillMaxWidth()
                                .height(3.dp)
                                .drawBehind {
                                    val r = CornerRadius(size.height / 2f, size.height / 2f)
                                    drawRoundRect(color = trackColor, cornerRadius = r)
                                    if (clampedProgress > 0f) {
                                        drawRoundRect(
                                            color = fillColor,
                                            size = Size(size.width * clampedProgress, size.height),
                                            cornerRadius = r,
                                        )
                                    }
                                },
                        )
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
                            if (!badgeAtEnd) badge?.invoke()
                            if (!tag.isNullOrBlank()) FranklinTileChip(text = tag)
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (badgeAtEnd) badge?.invoke()
                            if (!rating.isNullOrBlank()) FranklinTileChip(text = rating, icon = FranklinHugeIcons.Star)
                        }
                    }
                }
            }
        }
    }
}

private var posterScrimCache: Pair<Color, ImageBitmap>? = null

/** The tile scrim (surface 0% -> 92%, top to bottom) baked once per surface colour. */
private fun posterScrimRamp(surface: Color): ImageBitmap {
    posterScrimCache?.let { (color, bitmap) -> if (color == surface) return bitmap }
    val bitmap = ImageBitmap(4, 128)
    CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(bitmap), Size(4f, 128f)) {
        drawRect(Brush.verticalGradient(0f to surface.copy(alpha = 0f), 1f to surface.copy(alpha = 0.92f)))
    }
    bitmap.prepareToDraw()
    posterScrimCache = surface to bitmap
    return bitmap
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

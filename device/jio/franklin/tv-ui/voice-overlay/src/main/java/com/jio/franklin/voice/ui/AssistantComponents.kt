package com.jio.franklin.voice.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.jio.franklin.ui.theme.FranklinTheme
import com.jio.franklin.ui.theme.InterFontFamily
import com.jio.franklin.ui.theme.JetBrainsMonoFontFamily
import com.jio.franklin.voice.engine.Chip
import com.jio.franklin.voice.engine.Tile
import com.jio.franklin.voice.engine.TileShape

internal object Spec {
    val PillWidth = 640.dp
    val PillHeight = 56.dp
    val PillBottom = 32.dp
    val Gap = 14.dp
    val ChipHeight = 36.dp
    val ConnectedGap = 3.dp
    val Inner = 6.dp
    val CardRadius = 32.dp
    val CardPadding = 18.dp
    val TileRadius = 14.dp
    val PillBg = Color(0xF0202127)
    val CardBg = Color(0xF5202127)
    val ChipBg = Color(0xF031343D)
    val Red = Color(0xFFE83929)
    val LiveDot = Color(0xFFF87171)
    val OnFocusMuted = Color(0xFF4A4D57)

    fun text(size: Int, line: Int, weight: FontWeight = FontWeight.Normal, tracking: Float = 0f) =
        TextStyle(fontFamily = InterFontFamily, fontSize = size.sp, lineHeight = line.sp, fontWeight = weight, letterSpacing = (tracking * size).sp)

    val Answer = text(22, 28, FontWeight.Medium, -0.015f)
    val Transcript = text(18, 24, tracking = -0.01f)
    val ChipText = text(14, 20, FontWeight.Medium)
    val Meta = text(12, 16, FontWeight.Medium)
    val Quote = text(14, 20)
    val TileTitle = text(14, 18, FontWeight.SemiBold)
    val Label = TextStyle(fontFamily = JetBrainsMonoFontFamily, fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.48.sp)
    val Badge = TextStyle(fontFamily = JetBrainsMonoFontFamily, fontSize = 10.sp, lineHeight = 12.sp, fontWeight = FontWeight.SemiBold)
}

/** Shape of item [index] of [count] in a connected group: pill ends, 6 dp inner corners. */
internal fun connectedShape(index: Int, count: Int, end: Dp = 999.dp): Shape = when {
    count == 1 -> RoundedCornerShape(end)
    index == 0 -> RoundedCornerShape(topStart = end, bottomStart = end, topEnd = Spec.Inner, bottomEnd = Spec.Inner)
    index == count - 1 -> RoundedCornerShape(topStart = Spec.Inner, bottomStart = Spec.Inner, topEnd = end, bottomEnd = end)
    else -> RoundedCornerShape(Spec.Inner)
}

/** Focus is a white fill (primary + onPrimary): no ring, no scale (spec 05). */
@Composable
internal fun FocusSurface(
    onClick: () -> Unit,
    shape: Shape,
    container: Color,
    modifier: Modifier = Modifier,
    onFocused: (() -> Unit)? = null,
    content: @Composable (focused: Boolean) -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val c = FranklinTheme.colors
    Surface(
        onClick = onClick,
        modifier = modifier.onFocusChanged {
            focused = it.isFocused
            if (it.isFocused) onFocused?.invoke()
        },
        shape = ClickableSurfaceDefaults.shape(shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = container, contentColor = c.onSurface,
            focusedContainerColor = c.primary, focusedContentColor = c.onPrimary,
            pressedContainerColor = c.primary, pressedContentColor = c.onPrimary,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f, pressedScale = 0.97f),
    ) { content(focused) }
}

@Composable
internal fun ChipGroup(chips: List<Chip>, onClick: (Chip) -> Unit, container: Color = Spec.ChipBg, modifier: Modifier = Modifier, firstModifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(Spec.ConnectedGap)) {
        chips.forEachIndexed { i, chip ->
            FocusSurface(
                onClick = { onClick(chip) },
                shape = connectedShape(i, chips.size),
                container = container,
                modifier = (if (i == 0) firstModifier else Modifier).height(Spec.ChipHeight),
            ) { focused ->
                Row(
                    Modifier.fillMaxHeight().padding(start = if (i == 0) 16.dp else 14.dp, end = if (i == chips.lastIndex) 16.dp else 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (chip.dot) Box(Modifier.size(6.dp).background(Spec.Red, CircleShape))
                    Text(chip.label, style = Spec.ChipText, maxLines = 1)
                    if (chip.external) Icon(
                        AssistantIcons.External, null, Modifier.size(14.dp),
                        tint = if (focused) FranklinTheme.colors.onPrimary else FranklinTheme.colors.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/** 44 dp button inside the pill (radius 22 = 28 − 6). */
@Composable
internal fun PillButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    label: String? = null,
    stopGlyph: Boolean = false,
    container: Color = FranklinTheme.colors.surfaceContainerHigh,
) {
    FocusSurface(onClick, RoundedCornerShape(22.dp), container, modifier.height(44.dp)) { focused ->
        val fg = if (focused) FranklinTheme.colors.onPrimary else FranklinTheme.colors.onSurface
        Row(
            Modifier.fillMaxHeight().padding(horizontal = if (label != null) 16.dp else 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (stopGlyph) Box(Modifier.size(12.dp).background(fg, RoundedCornerShape(3.dp)))
            icon?.let { Icon(it, label, Modifier.size(20.dp), tint = fg) }
            label?.let { Text(it, style = Spec.text(14, 20, FontWeight.SemiBold), color = fg) }
        }
    }
}

/** The 24 dp orb: the bloom in a circle (spec 02 glyph). */
@Composable
internal fun Orb(offline: Boolean, modifier: Modifier = Modifier) {
    val base = if (offline) Color(0xFFB9BAC0) else Color(0xFFE8D3D1)
    Box(
        modifier
            .size(24.dp)
            .clip(CircleShape)
            .background(base)
            .background(Brush.radialGradient(listOf(Color(0xFFFBFAF5), Color(0x00FBFAF5)), center = androidx.compose.ui.geometry.Offset(24f, 22f), radius = 30f))
            .background(Brush.radialGradient(listOf(if (offline) Color(0xFF8A8C93) else Spec.Red, Color.Transparent), center = androidx.compose.ui.geometry.Offset(50f, 46f), radius = 40f))
            .background(Brush.radialGradient(listOf(if (offline) Color(0xFF6F7178) else Color(0xFF4C6CB3), Color.Transparent), center = androidx.compose.ui.geometry.Offset(14f, 52f), radius = 40f)),
    )
}

internal val WideTileWidth = 145.dp
internal val PosterTileWidth = 112.dp

private val TileShapeRounded = RoundedCornerShape(Spec.TileRadius)
private val TileArtBg = Brush.verticalGradient(listOf(Color(0xFF2A2C36), Color(0xFF16171B)))
private val BadgeScrim = Color(0xB3000000)

@Composable
internal fun ResultTile(
    tile: Tile,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    large: Boolean = false,
    onFocused: (() -> Unit)? = null,
) {
    val width = if (tile.shape == TileShape.Wide) WideTileWidth else PosterTileWidth
    val artHeight = when {
        tile.shape == TileShape.Wide -> 78.dp
        large -> 168.dp
        else -> 150.dp
    }
    val c = FranklinTheme.colors
    FocusSurface(
        onClick = onClick,
        shape = TileShapeRounded,
        container = c.surfaceContainerHigh,
        modifier = modifier.width(width),
        onFocused = onFocused,
    ) { focused ->
        Column {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(artHeight)
                    .background(TileArtBg),
                contentAlignment = Alignment.Center,
            ) {
                if (tile.more) {
                    Box(Modifier.size(36.dp).background(c.surfaceContainerHighest, CircleShape), contentAlignment = Alignment.Center) {
                        Icon(AssistantIcons.Arrow, null, Modifier.size(16.dp), tint = c.onSurface)
                    }
                } else {
                    val monogram: @Composable () -> Unit = {
                        tile.monogram?.let {
                            Text(
                                if (tile.shape == TileShape.Wide) monogramOf(it) else it,
                                style = Spec.text(if (tile.shape == TileShape.Wide) 22 else 15, if (tile.shape == TileShape.Wide) 26 else 20, FontWeight.Bold, -0.02f),
                                color = Color(0xFFE8ECF6), maxLines = 3, overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(10.dp),
                            )
                        }
                    }
                    RemoteImage(
                        tile.imageUrl, maxPx = if (tile.shape == TileShape.Wide) 320 else 360,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = if (tile.live) androidx.compose.ui.layout.ContentScale.Fit else androidx.compose.ui.layout.ContentScale.Crop,
                        fallback = monogram,
                    )
                }
                // Top-left: LIVE channel pill or subtle MOVIE / SERIES pill
                val leftBadge = tile.badge ?: tile.mediaType?.takeIf { !tile.more && tile.shape == TileShape.Poster }
                if (leftBadge != null) {
                    Row(
                        Modifier
                            .align(Alignment.TopStart)
                            .padding(6.dp)
                            .height(18.dp)
                            .background(BadgeScrim, CircleShape)
                            .padding(horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        if (tile.live) Box(Modifier.size(5.dp).background(Spec.LiveDot, CircleShape))
                        Text(leftBadge, style = Spec.Badge, color = Color(0xFFF5F6FA), maxLines = 1)
                    }
                }
                // Top-right: Rating badge (★ 8.4)
                tile.rating?.let { rating ->
                    Row(
                        Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                            .height(18.dp)
                            .background(BadgeScrim, CircleShape)
                            .padding(horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("★ $rating", style = Spec.Badge, color = Color(0xFFF5F6FA), maxLines = 1)
                    }
                }
                // Bottom: Watch progress or Live EPG progress bar
                tile.progress?.let { p ->
                    Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp).background(Color(0x66000000))) {
                        Box(Modifier.fillMaxHeight().fillMaxWidth(p.coerceIn(0, 100) / 100f).background(Spec.Red))
                    }
                }
            }
            Column(Modifier.padding(start = 10.dp, end = 10.dp, top = 8.dp, bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(tile.title, style = Spec.TileTitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    tile.subtitle.orEmpty(), style = Spec.Meta, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = if (focused) Spec.OnFocusMuted else c.onSurfaceVariant,
                )
            }
        }
    }
}

/** Focused metadata detail bar (Apple TV / Google TV Assistant detail strip). */
@Composable
internal fun FocusedTileDetailBar(tile: Tile?, modifier: Modifier = Modifier) {
    if (tile == null || tile.more) return
    val meta = tile.detailMeta
    val overview = tile.overview
    if (meta.isNullOrBlank() && overview.isNullOrBlank()) return
    val c = FranklinTheme.colors
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 2.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        if (!meta.isNullOrBlank()) {
            Text(
                text = "${tile.title} · $meta",
                style = Spec.Meta,
                color = c.onSurface.copy(alpha = 0.88f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (!overview.isNullOrBlank() && overview != tile.subtitle) {
            Text(
                text = overview,
                style = Spec.Meta.copy(fontWeight = FontWeight.Normal),
                color = c.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private fun monogramOf(name: String): String {
    val words = name.split(' ', '-', '_').filter { it.isNotBlank() }
    return when {
        name.length <= 8 -> name.uppercase()
        words.size >= 2 -> words.take(3).joinToString("") { it.first().uppercase() }
        else -> name.take(6).uppercase()
    }
}

@Composable
internal fun CardSurface(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(
        modifier
            .width(Spec.PillWidth)
            .clip(RoundedCornerShape(Spec.CardRadius))
            .background(Spec.CardBg)
            .border(1.dp, Color(0x14FFFFFF), RoundedCornerShape(Spec.CardRadius))
            .padding(Spec.CardPadding),
    ) { content() }
}

internal val NoPadding = PaddingValues(0.dp)

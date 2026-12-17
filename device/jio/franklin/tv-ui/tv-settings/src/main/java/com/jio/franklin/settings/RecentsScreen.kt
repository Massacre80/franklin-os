package com.jio.franklin.settings

import android.view.KeyEvent as NativeKeyEvent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyHorizontalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.jio.franklin.ui.components.FranklinActionMenu
import com.jio.franklin.ui.components.FranklinBarButton
import com.jio.franklin.ui.components.FranklinEmptyState
import com.jio.franklin.ui.components.FranklinMenuAction
import com.jio.franklin.ui.components.tvPointerClick
import com.jio.franklin.ui.icons.FranklinHugeIcons
import com.jio.franklin.ui.icons.FranklinIcons
import com.jio.franklin.ui.theme.FranklinLayout
import com.jio.franklin.ui.theme.FranklinShapes
import com.jio.franklin.ui.theme.FranklinTheme

/** Backdrop over the app Recent apps was opened from. */
private const val RecentsScrimAlpha = 0.88f

/** Inset of the app chip from the tile edge, as the media tile's chips. */
private val ChipInset = 8.dp

/** Chip radius, concentric with the tile: tile radius minus [ChipInset]. */
private val ChipRadius = FranklinShapes.MediaCardRadius - ChipInset

/**
 * Recent apps (Paper "15 · Recent apps"): over the app it was opened from, two rows of live
 * previews that scroll sideways, each with its app chip; Close all in the top bar. OK switches to
 * the app; Hold OK opens the same menu as a pinned app ([FranklinActionMenu]).
 */
@Composable
internal fun RecentsScreen(state: RecentsUiState, actions: RecentsActions) {
    val colors = FranklinTheme.colors
    // Darker than the shared scrim (72%): the previews must stand clear of the app behind.
    Box(Modifier.fillMaxSize().background(colors.scrim.copy(alpha = RecentsScrimAlpha))) {
        val cards = state.cards ?: return@Box
        TopBar(showCloseAll = cards.isNotEmpty(), onCloseAll = actions::closeAll)
        if (cards.isEmpty()) {
            FranklinEmptyState(
                title = "No apps open",
                message = "Apps you open show up here, so you can jump back to them.",
                icon = FranklinHugeIcons.Apps,
                modifier = Modifier.fillMaxSize().padding(FranklinLayout.screenPadding(topBar = true)),
            )
        } else {
            Grid(cards, state.initialIndex, actions)
        }
    }
}

@Composable
private fun TopBar(showCloseAll: Boolean, onCloseAll: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = FranklinLayout.ScreenMarginHorizontal,
                end = FranklinLayout.ScreenMarginHorizontal,
                top = FranklinLayout.ScreenMarginTop,
            )
            .height(FranklinLayout.TopBarHeight),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Recent apps", style = FranklinTheme.typography.headline, color = FranklinTheme.colors.onSurface)
        Spacer(Modifier.weight(1f))
        if (showCloseAll) FranklinBarButton(text = "Close all", onClick = onCloseAll, leadingIcon = FranklinHugeIcons.Delete)
    }
}

@Composable
private fun Grid(cards: List<RecentCard>, initialIndex: Int, actions: RecentsActions) {
    val first = remember { FocusRequester() }
    var menuFor by remember { mutableStateOf<Int?>(null) }
    // Compose focus docs: request initial focus from a side effect, never during composition.
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
    LazyHorizontalGrid(
        rows = GridCells.Fixed(2),
        contentPadding = PaddingValues(
            start = FranklinLayout.ScreenMarginHorizontal,
            end = FranklinLayout.ScreenMarginHorizontal,
            top = FranklinLayout.ContentTop,
            bottom = FranklinLayout.ScreenMarginBottom,
        ),
        horizontalArrangement = Arrangement.spacedBy(FranklinLayout.TileGap),
        verticalArrangement = Arrangement.spacedBy(FranklinLayout.TileGap),
        modifier = Modifier.fillMaxSize().focusRestorer(),
    ) {
        itemsIndexed(cards, key = { _, c -> c.app.taskId }) { index, card ->
            Box {
                RecentTile(
                    card = card,
                    onClick = { actions.open(card) },
                    onLongClick = { menuFor = card.app.taskId },
                    modifier = if (index == initialIndex) Modifier.focusRequester(first) else Modifier,
                )
                if (menuFor == card.app.taskId) {
                    // As a pinned app's menu (launcher FranklinAppMenu): sections, destructive last.
                    FranklinActionMenu(
                        sections = listOf(
                            listOf(FranklinMenuAction(label = "Open", icon = Icons.Rounded.PlayArrow) { actions.open(card) }),
                            listOf(
                                FranklinMenuAction(label = "Close app", icon = FranklinIcons.Close, destructive = true) {
                                    actions.close(card)
                                },
                            ),
                        ),
                        onDismiss = { menuFor = null },
                        width = 232.dp,
                    )
                }
            }
        }
    }
}

/**
 * One app: its preview (else banner, else icon) with the app chip. Focus as the media tile
 * (FranklinPosterCard): a plain focusable box, 1dp outline at rest and 2dp primary when focused,
 * read in the draw phase only, so moving focus recomposes nothing and nothing scales.
 */
@Composable
private fun RecentTile(
    card: RecentCard,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = FranklinTheme.colors
    val interaction = remember { MutableInteractionSource() }
    val focused = interaction.collectIsFocusedAsState()
    val longClicked = remember { booleanArrayOf(false) }
    val shape = FranklinShapes.MediaCard
    val outline = colors.outline
    val focusedOutline = colors.primary
    Box(
        modifier = modifier
            .size(TILE_W_DP.dp, TILE_H_DP.dp)
            // Same keys and long-press rule as the media tile: the first key repeat is a long press,
            // and the release after it is not a click.
            .onKeyEvent { event ->
                val native = event.nativeKeyEvent
                if (native.keyCode != NativeKeyEvent.KEYCODE_DPAD_CENTER &&
                    native.keyCode != NativeKeyEvent.KEYCODE_ENTER &&
                    native.keyCode != NativeKeyEvent.KEYCODE_NUMPAD_ENTER
                ) return@onKeyEvent false
                when (native.action) {
                    NativeKeyEvent.ACTION_DOWN -> if (native.repeatCount == 1) {
                        longClicked[0] = true
                        onLongClick()
                    }
                    NativeKeyEvent.ACTION_UP -> if (longClicked[0]) longClicked[0] = false else onClick()
                }
                true
            }
            .focusable(interactionSource = interaction)
            .semantics(mergeDescendants = true) {
                role = Role.Button
                onClick { onClick(); true }
                onLongClick { onLongClick(); true }
            }
            .tvPointerClick(shape = shape, onLongClick = onLongClick, onClick = onClick)
            .drawWithCache {
                val resting = Stroke(width = 1.dp.toPx())
                val active = Stroke(width = 2.dp.toPx())
                fun outlineFor(stroke: Stroke) =
                    shape.createOutline(Size(size.width - stroke.width, size.height - stroke.width), layoutDirection, this)
                val restingOutline = outlineFor(resting)
                val activeOutline = outlineFor(active)
                onDrawWithContent {
                    drawContent()
                    if (focused.value) {
                        translate(active.width / 2, active.width / 2) { drawOutline(activeOutline, focusedOutline, style = active) }
                    } else {
                        translate(resting.width / 2, resting.width / 2) { drawOutline(restingOutline, outline, style = resting) }
                    }
                }
            }
            .clip(shape)
            .background(colors.surfaceContainer),
    ) {
        when {
            card.preview != null ->
                Image(card.preview, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            card.banner != null ->
                Image(card.banner, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            card.icon != null ->
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Image(card.icon, contentDescription = null, modifier = Modifier.size(56.dp))
                }
        }
        AppChip(card, Modifier.align(Alignment.TopStart).padding(ChipInset))
    }
}

/** The app chip on a tile: icon, name, and a chevron for the Hold OK menu (Paper app chip). */
@Composable
private fun AppChip(card: RecentCard, modifier: Modifier = Modifier) {
    val colors = FranklinTheme.colors
    Row(
        modifier = modifier
            .background(colors.surface.copy(alpha = 0.78f), RoundedCornerShape(ChipRadius))
            .padding(start = 5.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        card.icon?.let {
            Image(it, contentDescription = null, modifier = Modifier.size(16.dp).clip(RoundedCornerShape(4.dp)))
        }
        Text(
            text = card.app.label,
            style = FranklinTheme.typography.buttonCompact,
            color = colors.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Icon(
            imageVector = FranklinHugeIcons.ChevronDown,
            contentDescription = null,
            tint = colors.onSurfaceVariant,
            modifier = Modifier.size(12.dp),
        )
    }
}

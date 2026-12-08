package com.jio.franklin.ui.theme

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.unit.dp

/**
 * Launcher screen layout (Paper `03 · Home Launcher` artboards, 960x540dp).
 *
 * Every launcher screen uses the same frame:
 * - [ScreenMarginHorizontal] on the left and right of all content, top bar included.
 * - The top bar sits [ScreenMarginTop] from the top and is [TopBarHeight] tall.
 * - [ContentTop] is the safe area under the top bar: where the first content line starts before
 *   any scrolling (y = 68). Nothing focusable or readable starts above it.
 * - Backgrounds and hero artwork stay full-bleed and are not clipped to these margins
 *   (Android TV layouts guide: "Fill the full screen").
 */
object FranklinLayout {
    val ScreenMarginHorizontal = 32.dp
    val ScreenMarginTop = 18.dp
    val ScreenMarginBottom = 26.dp
    val TopBarHeight = 36.dp

    /** Gap between the top bar and the first line of content, the same on every screen. */
    val TopBarGap = 14.dp

    /** Gap between page sections. */
    val SectionGap = 18.dp

    /** Safe area under the top bar (first content line before scrolling). */
    val ContentTop = ScreenMarginTop + TopBarHeight + TopBarGap

    /** Screen width the launcher is laid out for (Android TV design size, 960x540dp). */
    val ScreenWidth = 960.dp

    /** Width between the side margins. */
    val ContentWidth = ScreenWidth - ScreenMarginHorizontal * 2

    /** Gap between media tiles in rows and grids (Paper Movies & TV / Discover). */
    val TileGap = 10.dp

    /** Portrait (2:3) tiles: six across the content width, in rows and grids alike. */
    const val PosterColumns = 6
    val PosterTileWidth = (ContentWidth - TileGap * (PosterColumns - 1)) / PosterColumns

    /** Landscape (16:9) tiles: four across the content width. */
    const val LandscapeColumns = 4
    val LandscapeTileWidth = (ContentWidth - TileGap * (LandscapeColumns - 1)) / LandscapeColumns

    /** Content padding for a launcher screen; [topBar] = whether the top bar is shown above it. */
    fun screenPadding(topBar: Boolean): PaddingValues = PaddingValues(
        start = ScreenMarginHorizontal,
        end = ScreenMarginHorizontal,
        top = if (topBar) ContentTop else ScreenMarginTop,
        bottom = ScreenMarginBottom,
    )
}

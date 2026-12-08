package com.jio.franklin.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Material 3 Expressive shape helpers.
 *
 * CRITICAL CORNER-CLAMPING RULE:
 * For horizontal connected button groups, ALWAYS pair exact half-height outer pill corners
 * (`height / 2`) with `6.dp` inner corners and `3.dp` spacing — NEVER mix `999.dp` with `6.dp`.
 */
object FranklinShapes {
    val SidebarItem = RoundedCornerShape(13.dp)
    val Card = RoundedCornerShape(20.dp)
    /** Media tiles: posters, landscape stills (Paper Movies & TV / Discover poster card). */
    val MediaCard = RoundedCornerShape(16.dp)
    /** Text fields and PIN boxes (Paper `radius-md`, TV keyboard field). */
    val Field = RoundedCornerShape(14.dp)
    val CardLarge = RoundedCornerShape(22.dp)
    val Dialog = RoundedCornerShape(26.dp)
    val SideSheet = RoundedCornerShape(topStart = 26.dp, bottomStart = 26.dp)
    val Pill = RoundedCornerShape(50)

    enum class GroupPosition { Single, First, Middle, Last }

    /** Position of item [index] in a group of [size] items, for grouped rows and connected buttons. */
    fun groupPosition(index: Int, size: Int): GroupPosition = when {
        size <= 1 -> GroupPosition.Single
        index == 0 -> GroupPosition.First
        index == size - 1 -> GroupPosition.Last
        else -> GroupPosition.Middle
    }

    /** Corner radius of [Card] (panels, toasts, the outer corners of connected grids). */
    val CardRadius: Dp = 20.dp

    /** Corner radius of [MediaCard] (posters, landscape stills). */
    val MediaCardRadius: Dp = 16.dp

    /** Inner corner of connected groups (buttons, grid cells): 6dp, the same everywhere. */
    val GroupInnerCorner: Dp = 6.dp

    /** Gap between the cells of a connected group (buttons, grid cells, grouped rows). */
    val GroupGap: Dp = 3.dp

    /** Smallest corner a nested shape keeps, so it never turns sharp. */
    val NestedMinCorner: Dp = 4.dp

    /**
     * Concentric corners: a rounded shape [inset] inside a container whose corner is [outer]
     * takes `outer - inset`, so both curves stay parallel (20dp panel, 8dp padding: 12dp items;
     * 16dp tile, 8dp inset: 8dp chip). Never below [min].
     */
    fun concentric(outer: Dp, inset: Dp, min: Dp = NestedMinCorner): Dp =
        if (outer - inset < min) min else outer - inset

    /**
     * A cell of a 2D connected group (calendar grid): every corner is [GroupInnerCorner] except
     * the block's four outer corners, which take [outer] ([CardRadius]). With [GroupGap] gaps
     * between cells the whole grid reads as one connected button group. A one-column grid is a
     * vertical grouped list.
     */
    fun groupedGridCell(row: Int, col: Int, rows: Int, cols: Int, outer: Dp = CardRadius): Shape {
        val c = groupedGridCorners(row, col, rows, cols, outer)
        return RoundedCornerShape(topStart = c[0], topEnd = c[1], bottomEnd = c[2], bottomStart = c[3])
    }

    /** The corners of [groupedGridCell]: top-start, top-end, bottom-end, bottom-start. */
    fun groupedGridCorners(row: Int, col: Int, rows: Int, cols: Int, outer: Dp = CardRadius): List<Dp> {
        val inner = GroupInnerCorner
        val top = row == 0
        val bottom = row == rows - 1
        val start = col == 0
        val end = col == cols - 1
        return listOf(
            if (top && start) outer else inner,
            if (top && end) outer else inner,
            if (bottom && end) outer else inner,
            if (bottom && start) outer else inner,
        )
    }

    /**
     * The shape of something placed [inset] inside a [groupedGridCell] against its start edge
     * (a thumbnail in a grouped row): its start corners concentric with the cell's, its end
     * corners (away from the cell's edge) at [NestedMinCorner].
     */
    fun groupedGridCellStartInset(row: Int, col: Int, rows: Int, cols: Int, inset: Dp): Shape {
        val c = groupedGridCorners(row, col, rows, cols)
        return RoundedCornerShape(
            topStart = concentric(c[0], inset),
            topEnd = NestedMinCorner,
            bottomEnd = NestedMinCorner,
            bottomStart = concentric(c[3], inset),
        )
    }

    /** Vertical M3E grouped setting list row shape. */
    fun groupedRow(position: GroupPosition, focused: Boolean = false): Shape {
        // Connected group: outer corners round, every inner corner GroupInnerCorner (6dp) whether
        // focused or not, so focus never reshapes a row.
        val inner = GroupInnerCorner
        val outer = CardRadius
        return when (position) {
            GroupPosition.Single -> RoundedCornerShape(outer)
            GroupPosition.First -> RoundedCornerShape(
                topStart = outer,
                topEnd = outer,
                bottomStart = inner,
                bottomEnd = inner,
            )
            GroupPosition.Middle -> RoundedCornerShape(inner)
            GroupPosition.Last -> RoundedCornerShape(
                topStart = inner,
                topEnd = inner,
                bottomStart = outer,
                bottomEnd = outer,
            )
        }
    }

    /**
     * Horizontal M3E continuous connected button group shape.
     * Uses exact `height / 2` outer pill radius + `6.dp` inner radius so corners stay crisp.
     */
    fun connectedButton(position: GroupPosition, height: Dp): Shape {
        val outer = height / 2f
        val inner = 6.dp
        return when (position) {
            GroupPosition.Single -> RoundedCornerShape(outer)
            GroupPosition.First -> RoundedCornerShape(
                topStart = outer,
                bottomStart = outer,
                topEnd = inner,
                bottomEnd = inner,
            )
            GroupPosition.Middle -> RoundedCornerShape(inner)
            GroupPosition.Last -> RoundedCornerShape(
                topStart = inner,
                bottomStart = inner,
                topEnd = outer,
                bottomEnd = outer,
            )
        }
    }
}

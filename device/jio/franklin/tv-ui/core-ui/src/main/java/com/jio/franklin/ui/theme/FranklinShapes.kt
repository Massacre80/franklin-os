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
    val CardLarge = RoundedCornerShape(22.dp)
    val Dialog = RoundedCornerShape(26.dp)
    val SideSheet = RoundedCornerShape(topStart = 26.dp, bottomStart = 26.dp)
    val Pill = RoundedCornerShape(50)

    enum class GroupPosition { Single, First, Middle, Last }

    /** Vertical M3E grouped setting list row shape. */
    fun groupedRow(position: GroupPosition, focused: Boolean = false): Shape {
        val inner = if (focused) 6.dp else 4.dp
        val outer = 20.dp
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

package com.nuvio.tv.ui.screens.home

import org.junit.Assert.assertEquals
import org.junit.Test

class FranklinHomeBringIntoViewTest {

    @Test
    fun `focused row is moved below the floating navigation`() {
        assertEquals(
            -24f,
            franklinHomeBringIntoViewDistance(
                offset = 96f,
                size = 40f,
                topMargin = 120f,
                bottomMargin = 440f,
            ),
            0.001f,
        )
    }

    @Test
    fun `focused row near the bottom collapses the hero above the navigation`() {
        assertEquals(
            290f,
            franklinHomeBringIntoViewDistance(
                offset = 410f,
                size = 60f,
                topMargin = 120f,
                bottomMargin = 440f,
            ),
            0.001f,
        )
    }

    @Test
    fun `hero height adapts to viewport and stays within content bounds`() {
        assertEquals(313.2f, franklinHomeHeroHeight(540).value, 0.1f)
        assertEquals(280f, franklinHomeHeroHeight(360).value, 0.1f)
        assertEquals(338f, franklinHomeHeroHeight(900).value, 0.1f)
    }

    @Test
    fun `visible row within safe margins does not move the list`() {
        assertEquals(
            0f,
            franklinHomeBringIntoViewDistance(
                offset = 180f,
                size = 80f,
                topMargin = 120f,
                bottomMargin = 440f,
            ),
            0.001f,
        )
    }
}

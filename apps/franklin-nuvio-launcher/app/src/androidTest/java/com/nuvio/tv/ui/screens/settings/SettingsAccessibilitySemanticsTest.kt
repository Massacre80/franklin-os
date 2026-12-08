package com.nuvio.tv.ui.screens.settings

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.jio.franklin.ui.components.FranklinNavPill
import com.jio.franklin.ui.components.FranklinNavPillItem
import com.nuvio.tv.ui.theme.NuvioTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Settings' category bar ([FranklinNavPill]) tells TalkBack each item is a tab, and which is open. */
@RunWith(AndroidJUnit4::class)
class SettingsAccessibilitySemanticsTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun categoryTabsExposeNameTabRoleAndSelectedState() {
        composeRule.setContent {
            NuvioTheme {
                FranklinNavPill(
                    items = listOf(FranklinNavPillItem("Display"), FranklinNavPillItem("Playback")),
                    selectedIndex = 1,
                    onSelect = {}
                )
            }
        }

        val selected = composeRule.onAllNodes(hasText("Playback"), useUnmergedTree = false)
        selected.assertCountEquals(1)
        val selectedNode = selected.fetchSemanticsNodes().single()
        assertEquals(Role.Tab, selectedNode.config[SemanticsProperties.Role])
        assertEquals(true, selectedNode.config[SemanticsProperties.Selected])

        val other = composeRule.onAllNodes(hasText("Display")).fetchSemanticsNodes().single()
        assertEquals(Role.Tab, other.config[SemanticsProperties.Role])
        assertEquals(false, other.config[SemanticsProperties.Selected])
    }
}

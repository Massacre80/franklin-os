package com.nuvio.tv.ui.screens.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsCatalogTest {

    @Test
    fun `primary profile in advanced debug build sees every section in tab order`() {
        val categories = visibleSettingsCategories(
            isPrimaryProfile = true,
            isEssentialMode = false,
            isDebugBuild = true,
            isWatchPartyAvailable = true
        )

        assertEquals(
            listOf(
                SettingsCategory.ACCOUNT,
                SettingsCategory.PROFILES,
                SettingsCategory.SHARING,
                SettingsCategory.WATCH_PARTY,
                SettingsCategory.APPEARANCE,
                SettingsCategory.LAYOUT,
                SettingsCategory.SIDE_MENU,
                SettingsCategory.PLAYBACK,
                SettingsCategory.LIVE_TV,
                SettingsCategory.ON_DEMAND,
                SettingsCategory.SPORTS,
                SettingsCategory.CALENDAR,
                SettingsCategory.CONTENT_DISCOVERY,
                SettingsCategory.INTEGRATION,
                SettingsCategory.TRACKING,
                SettingsCategory.REMOTE_BUTTONS,
                SettingsCategory.ADVANCED,
                SettingsCategory.ABOUT,
                SettingsCategory.DEBUG
            ),
            categories
        )
    }

    @Test
    fun `tabs are account, display, playback, live tv, sources and system`() {
        val categories = visibleSettingsCategories(true, isEssentialMode = false, isDebugBuild = false)
        assertEquals(
            listOf(
                SettingsTab.ACCOUNT,
                SettingsTab.DISPLAY,
                SettingsTab.PLAYBACK,
                SettingsTab.LIVE_TV,
                SettingsTab.SOURCES,
                SettingsTab.SYSTEM
            ),
            categories.visibleTabs()
        )
        assertEquals(
            listOf(SettingsCategory.APPEARANCE, SettingsCategory.LAYOUT, SettingsCategory.SIDE_MENU),
            categories.sectionsOf(SettingsTab.DISPLAY)
        )
        assertEquals(
            listOf(
                SettingsCategory.CONTENT_DISCOVERY,
                SettingsCategory.INTEGRATION,
                SettingsCategory.TRACKING
            ),
            categories.sectionsOf(SettingsTab.SOURCES)
        )
    }

    @Test
    fun `secondary profile keeps the account tab for sync only`() {
        val categories = visibleSettingsCategories(
            isPrimaryProfile = false,
            isEssentialMode = false,
            isDebugBuild = false
        )

        assertFalse(SettingsCategory.ACCOUNT in categories)
        assertFalse(SettingsCategory.PROFILES in categories)
        assertEquals(listOf(SettingsCategory.SHARING), categories.sectionsOf(SettingsTab.ACCOUNT))
        assertEquals(SettingsTab.ACCOUNT, categories.visibleTabs().first())
    }

    @Test
    fun `debug is hidden in release builds and in essential mode`() {
        assertFalse(SettingsCategory.DEBUG in visibleSettingsCategories(true, isEssentialMode = false, isDebugBuild = false))
        assertFalse(SettingsCategory.DEBUG in visibleSettingsCategories(true, isEssentialMode = true, isDebugBuild = true))
    }

    @Test
    fun `experience and vpn never appear as sections`() {
        allCombinations().forEach { categories ->
            assertFalse(SettingsCategory.EXPERIENCE in categories)
            assertFalse(SettingsCategory.VPN in categories)
        }
    }

    @Test
    fun `about is the last regular section`() {
        allCombinations().forEach { categories ->
            val withoutDebug = categories - SettingsCategory.DEBUG
            assertEquals(SettingsCategory.ABOUT, withoutDebug.last())
        }
    }

    @Test
    fun `each tab's sections are contiguous in every configuration`() {
        allCombinations().forEach { categories ->
            val runs = categories.map { it.tab }.fold(mutableListOf<SettingsTab>()) { acc, tab ->
                if (acc.lastOrNull() != tab) acc.add(tab)
                acc
            }
            assertEquals(runs.distinct(), runs)
            assertEquals(categories.visibleTabs(), runs)
        }
    }

    @Test
    fun `watch party shows for every profile only while available`() {
        listOf(true, false).forEach { primary ->
            val available = visibleSettingsCategories(primary, isEssentialMode = false, isDebugBuild = false, isWatchPartyAvailable = true)
            val unavailable = visibleSettingsCategories(primary, isEssentialMode = false, isDebugBuild = false, isWatchPartyAvailable = false)
            assertTrue(SettingsCategory.WATCH_PARTY in available)
            assertFalse(SettingsCategory.WATCH_PARTY in unavailable)
        }
        assertEquals(
            listOf(
                SettingsCategory.ACCOUNT,
                SettingsCategory.PROFILES,
                SettingsCategory.SHARING,
                SettingsCategory.WATCH_PARTY
            ),
            visibleSettingsCategories(true, isEssentialMode = false, isDebugBuild = false, isWatchPartyAvailable = true)
                .sectionsOf(SettingsTab.ACCOUNT)
        )
    }

    private fun allCombinations(): List<List<SettingsCategory>> =
        listOf(true, false).flatMap { primary ->
            listOf(true, false).flatMap { essential ->
                listOf(true, false).flatMap { debug ->
                    listOf(true, false).map { watchParty ->
                        visibleSettingsCategories(primary, essential, debug, watchParty)
                    }
                }
            }
        }
}

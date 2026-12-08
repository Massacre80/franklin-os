package com.nuvio.tv.livetv.ui

import com.nuvio.tv.livetv.model.ChannelGroup
import org.junit.Assert.assertEquals
import org.junit.Test

class LiveTvQuickFiltersTest {
    private val groups = listOf(
        ChannelGroup(ChannelGroup.SEARCH, "Search", 0, special = true),
        ChannelGroup(ChannelGroup.FAVORITES, "Favorites", count = 5, special = true),
        ChannelGroup(ChannelGroup.RECENT, "Recently watched", count = 3, special = true),
        ChannelGroup(ChannelGroup.ALL, "All channels", count = 20, special = true),
        ChannelGroup("sport", "Sports · Live", count = 12),
        ChannelGroup("news", "World News", count = 4)
    )

    @Test
    fun chipsAreFavoritesAndAll() {
        assertEquals(listOf("Favorites", "All"), liveTvQuickFilters(groups).map { it.label })
        assertEquals(listOf(ChannelGroup.FAVORITES, ChannelGroup.ALL), liveTvQuickFilters(groups).map { it.group.id })
    }

    @Test
    fun dropdownHasEveryOtherGroupButNotSearch() {
        assertEquals(listOf(ChannelGroup.RECENT, "sport", "news"), liveTvPickerGroups(groups).map { it.id })
    }

    @Test
    fun hiddenSpecialGroupsAreNotInvented() {
        val noSpecials = groups.filter { !it.special }
        assertEquals(emptyList<String>(), liveTvQuickFilters(noSpecials).map { it.label })
        assertEquals(listOf("sport", "news"), liveTvPickerGroups(noSpecials).map { it.id })
    }
}

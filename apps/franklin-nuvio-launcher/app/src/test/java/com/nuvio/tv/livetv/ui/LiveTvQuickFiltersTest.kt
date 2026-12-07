package com.nuvio.tv.livetv.ui

import com.nuvio.tv.livetv.model.ChannelGroup
import org.junit.Assert.assertEquals
import org.junit.Test

class LiveTvQuickFiltersTest {
    @Test
    fun exposesPaperCategoriesOnlyWhenTheirRealGroupsExist() {
        val groups = listOf(
            ChannelGroup(ChannelGroup.ALL, "All channels", count = 20, special = true),
            ChannelGroup(ChannelGroup.FAVORITES, "Favorites", count = 5, special = true),
            ChannelGroup("sport", "Sports · Live", count = 12),
            ChannelGroup("news", "World News", count = 4),
            ChannelGroup("kids", "Kids Cartoons", count = 5),
            ChannelGroup("drama", "Drama", count = 8)
        )

        assertEquals(
            listOf("Favorites", "Sports", "News", "Kids", "All"),
            liveTvQuickFilters(groups).map { it.label }
        )
        assertEquals(
            listOf(ChannelGroup.FAVORITES, "sport", "news", "kids", ChannelGroup.ALL),
            liveTvQuickFilters(groups).map { it.group.id }
        )
    }

    @Test
    fun keepsAllAndFavoritesWithoutInventingMissingCategories() {
        val groups = listOf(
            ChannelGroup(ChannelGroup.ALL, "All channels", count = 20, special = true),
            ChannelGroup(ChannelGroup.FAVORITES, "Favorites", count = 0, special = true)
        )

        assertEquals(listOf("Favorites", "All"), liveTvQuickFilters(groups).map { it.label })
    }
}

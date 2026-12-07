package com.nuvio.tv.livetv.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.nuvio.tv.livetv.model.ChannelGroup
import com.nuvio.tv.ui.theme.NuvioTheme

internal data class LiveTvQuickFilter(val label: String, val group: ChannelGroup)

internal fun liveTvQuickFilters(groups: List<ChannelGroup>): List<LiveTvQuickFilter> {
    val filters = buildList {
        groups.firstOrNull { it.id == ChannelGroup.FAVORITES }?.let {
            add(LiveTvQuickFilter("Favorites", it))
        }
        val categories = listOf(
            "Sports" to listOf("sport"),
            "News" to listOf("news"),
            "Movies" to listOf("movie", "film"),
            "Kids" to listOf("kid", "children", "cartoon")
        )
        categories.forEach { (label, needles) ->
            groups.firstOrNull { group ->
                group.id != ChannelGroup.ALL && group.id != ChannelGroup.FAVORITES &&
                    needles.any { it in group.title.lowercase() }
            }?.let { add(LiveTvQuickFilter(label, it)) }
        }
        groups.firstOrNull { it.id == ChannelGroup.ALL }?.let {
            add(LiveTvQuickFilter("All", it))
        }
    }
    return filters.distinctBy { it.group.id }
}

@Composable
internal fun LiveTvQuickFilterBar(
    groups: List<ChannelGroup>,
    selectedGroupId: String,
    onSelect: (ChannelGroup) -> Unit,
    modifier: Modifier = Modifier
) {
    val filters = liveTvQuickFilters(groups)
    if (filters.isEmpty()) return
    LazyRow(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = NuvioTheme.spacing.xs),
        horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm),
        verticalAlignment = Alignment.CenterVertically
    ) {
        items(filters, key = { it.group.id }) { filter ->
            val selected = filter.group.id == selectedGroupId
            Button(
                onClick = { onSelect(filter.group) },
                modifier = Modifier.heightIn(min = 40.dp),
                colors = ButtonDefaults.colors(
                    containerColor = if (selected) NuvioTheme.colors.Secondary else NuvioTheme.colors.BackgroundCard,
                    focusedContainerColor = NuvioTheme.colors.FocusBackground,
                    contentColor = if (selected) NuvioTheme.colors.OnSecondary else NuvioTheme.colors.TextSecondary,
                    focusedContentColor = NuvioTheme.colors.TextPrimary
                ),
                shape = ButtonDefaults.shape(
                    shape = RoundedCornerShape(NuvioTheme.radii.full)
                ),
                contentPadding = PaddingValues(horizontal = NuvioTheme.spacing.md, vertical = NuvioTheme.spacing.xs)
            ) {
                Text(filter.label, maxLines = 1)
            }
        }
    }
}

@Composable
internal fun LiveTvHeroAction(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    emphasized: Boolean = false,
    enabled: Boolean = true
) {
    val background = if (emphasized) NuvioTheme.colors.Secondary else NuvioTheme.colors.BackgroundCard
    val foreground = if (emphasized) NuvioTheme.colors.OnSecondary else NuvioTheme.colors.TextPrimary
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.heightIn(min = 36.dp),
        colors = ButtonDefaults.colors(
            containerColor = background,
            focusedContainerColor = if (emphasized) background else NuvioTheme.colors.FocusBackground,
            contentColor = foreground,
            focusedContentColor = if (emphasized) foreground else NuvioTheme.colors.TextPrimary,
            disabledContainerColor = NuvioTheme.colors.DisabledContainer,
            disabledContentColor = NuvioTheme.colors.DisabledContent
        ),
        shape = ButtonDefaults.shape(
            shape = RoundedCornerShape(NuvioTheme.radii.md)
        ),
        contentPadding = PaddingValues(horizontal = NuvioTheme.spacing.md, vertical = NuvioTheme.spacing.xs)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xs)
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
            Text(label, maxLines = 1)
        }
    }
}

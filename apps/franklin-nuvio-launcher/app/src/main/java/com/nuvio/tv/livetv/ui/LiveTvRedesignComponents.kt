package com.nuvio.tv.livetv.ui

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PlatformImeOptions
import androidx.compose.ui.unit.dp
import com.jio.franklin.ui.components.FranklinButtonGroup
import com.jio.franklin.ui.components.FranklinButtonSize
import com.jio.franklin.ui.components.FranklinConnectedButton
import com.jio.franklin.ui.components.FranklinDropdownOption
import com.jio.franklin.ui.components.FranklinFilterDropdown
import com.jio.franklin.ui.components.FranklinTextField
import com.jio.franklin.ui.icons.FranklinHugeIcons
import com.jio.franklin.ui.motion.FranklinMotion
import com.jio.franklin.ui.theme.FranklinShapes
import com.nuvio.tv.livetv.model.ChannelGroup

internal data class LiveTvQuickFilter(val label: String, val group: ChannelGroup)

/** The guide's main groups, as chips: Favorites and All channels (each when it is shown). */
internal fun liveTvQuickFilters(groups: List<ChannelGroup>): List<LiveTvQuickFilter> = listOfNotNull(
    groups.firstOrNull { it.id == ChannelGroup.FAVORITES }?.let { LiveTvQuickFilter("Favorites", it) },
    groups.firstOrNull { it.id == ChannelGroup.ALL }?.let { LiveTvQuickFilter("All", it) },
)

/**
 * Every group that isn't a chip, for the Group dropdown: Recently watched, then your own and the
 * playlists' groups in the guide's order. (Search is the search field, not a group to pick.)
 */
internal fun liveTvPickerGroups(groups: List<ChannelGroup>): List<ChannelGroup> {
    val chips = liveTvQuickFilters(groups).mapTo(HashSet()) { it.group.id }
    return groups.filter { it.id != ChannelGroup.SEARCH && it.id !in chips }
}

/**
 * Paper `Live TV v2 · Guide header`: the main-group chips on the left with [afterChips] (the
 * Group dropdown) beside them, and [trailing] (channel count, search, guide actions) on the
 * right. Always laid out, even with no groups, so the guide actions stay reachable.
 * [chipModifier] goes on each chip (focus properties).
 */
@Composable
internal fun LiveTvQuickFilterBar(
    groups: List<ChannelGroup>,
    selectedGroupId: String,
    onSelect: (ChannelGroup) -> Unit,
    modifier: Modifier = Modifier,
    chipModifier: Modifier = Modifier,
    afterChips: @Composable RowScope.() -> Unit = {},
    trailing: @Composable RowScope.() -> Unit = {},
) {
    val filters = liveTvQuickFilters(groups)
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (filters.isNotEmpty()) {
            FranklinButtonGroup {
                filters.forEachIndexed { index, filter ->
                    FranklinConnectedButton(
                        text = filter.label,
                        position = FranklinShapes.groupPosition(index, filters.size),
                        selected = filter.group.id == selectedGroupId,
                        size = FranklinButtonSize.Compact,
                        height = GuideChipHeight,
                        onClick = { onSelect(filter.group) },
                        modifier = chipModifier
                    )
                }
            }
        }
        afterChips()
        Spacer(Modifier.weight(1f))
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = trailing
        )
    }
}

/**
 * The Group dropdown beside the chips: every [groups] entry, with its channel count when
 * [showCounts] is on. Shows "Group: <name>" while one of them is on screen, otherwise how many
 * there are. Holding OK on a group opens its menu ([onGroupMenu]: rename, favorite, lock, hide,
 * reorder…).
 */
@Composable
internal fun LiveTvGroupPicker(
    groups: List<ChannelGroup>,
    selectedGroupId: String,
    showCounts: Boolean,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    onSelect: (ChannelGroup) -> Unit,
    onGroupMenu: (ChannelGroup) -> Unit,
    modifier: Modifier = Modifier,
) {
    val options = remember(groups, showCounts) {
        groups.map { g ->
            FranklinDropdownOption(
                label = g.title,
                value = g.id,
                trailing = listOfNotNull(
                    "★".takeIf { g.favorite },
                    if (g.locked) "Locked" else g.count.toString().takeIf { showCounts },
                ).joinToString(" ").ifEmpty { null }
            )
        }
    }
    val selected = groups.firstOrNull { it.id == selectedGroupId }
    FranklinFilterDropdown(
        label = if (selected != null) "Group" else null,
        value = selected?.title ?: if (groups.size == 1) "1 group" else "${groups.size} groups",
        options = options,
        selectedValue = selected?.id,
        expanded = expanded,
        onExpandedChange = onExpandedChange,
        onSelect = { option -> groups.firstOrNull { it.id == option.value }?.let(onSelect) },
        onOptionLongClick = { option -> groups.firstOrNull { it.id == option.value }?.let(onGroupMenu) },
        modifier = modifier,
    )
}

/**
 * The guide's channel search, in the header row beside the guide actions. A core-ui text field,
 * so the remote works as the Android TV text-input guidance describes: focusing it opens the
 * keyboard (placed on the right, under the field), Back closes the keyboard, a second Back leaves.
 * Wider while in use. The keyboard's search key calls [onDone] (go to the results). Not
 * [enabled] (shown, but not focusable) while there is nothing to search.
 */
@Composable
internal fun GuideSearchField(
    value: String,
    onValueChange: (String) -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val width by animateDpAsState(
        targetValue = if (focused || value.isNotEmpty()) 240.dp else 200.dp,
        animationSpec = FranklinMotion.fastSpatial(),
        label = "guideSearchWidth"
    )
    FranklinTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.width(width),
        placeholder = "Search channels",
        enabled = enabled,
        keyboardOptions = KeyboardOptions(
            imeAction = ImeAction.Search,
            platformImeOptions = PlatformImeOptions("horizontalAlignment=right")
        ),
        keyboardActions = KeyboardActions(onSearch = { onDone() }),
        interactionSource = interactionSource,
        leadingIcon = FranklinHugeIcons.Search,
        compact = true,
    )
}

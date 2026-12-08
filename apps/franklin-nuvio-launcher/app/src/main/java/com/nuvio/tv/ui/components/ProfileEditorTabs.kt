package com.nuvio.tv.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.jio.franklin.ui.components.FranklinButtonGroup
import com.jio.franklin.ui.components.FranklinButtonSize
import com.jio.franklin.ui.components.FranklinConnectedButton
import com.jio.franklin.ui.theme.FranklinShapes
import com.nuvio.tv.R

enum class ProfileEditorTab {
    Avatar,
    Background
}

/** Avatar / Background switch of the profile editor (Paper `Profiles · Edit`): a compact connected group. */
@Composable
fun ProfileEditorTabs(
    selectedTab: ProfileEditorTab,
    showBackgroundTab: Boolean,
    onTabSelected: (ProfileEditorTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val tabs = buildList {
        add(ProfileEditorTab.Avatar to stringResource(R.string.profile_editor_tab_avatar))
        if (showBackgroundTab) add(ProfileEditorTab.Background to stringResource(R.string.profile_editor_tab_background))
    }
    FranklinButtonGroup(modifier = modifier) {
        tabs.forEachIndexed { index, (tab, label) ->
            FranklinConnectedButton(
                text = label,
                position = FranklinShapes.groupPosition(index, tabs.size),
                selected = tab == selectedTab,
                size = FranklinButtonSize.Compact,
                onClick = { onTabSelected(tab) }
            )
        }
    }
}

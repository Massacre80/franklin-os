package com.nuvio.tv.ui.screens.profile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.jio.franklin.ui.components.FranklinDialogOverlay
import com.jio.franklin.ui.components.FranklinSection
import com.jio.franklin.ui.components.FranklinSettingRow
import com.jio.franklin.ui.components.FranklinToggleRow
import com.jio.franklin.ui.icons.FranklinIcons
import com.jio.franklin.ui.theme.FranklinShapes
import com.jio.franklin.ui.theme.FranklinTheme
import com.nuvio.tv.R
import com.nuvio.tv.domain.model.UserProfile

/** New profile: start fresh or copy another profile's TV settings once. */
@Composable
internal fun ProfileSettingsSourceDialog(
    profiles: List<UserProfile>,
    selectedSourceProfileId: Int?,
    copyProviderCredentials: Boolean,
    keepMatched: Boolean = false,
    onDismiss: () -> Unit,
    onConfirm: (sourceProfileId: Int?, copyProviderCredentials: Boolean, keepMatched: Boolean) -> Unit
) {
    var pendingSourceProfileId by remember(selectedSourceProfileId) { mutableStateOf(selectedSourceProfileId) }
    var pendingCopyProviderCredentials by remember(copyProviderCredentials) { mutableStateOf(copyProviderCredentials) }
    var pendingKeepMatched by remember(keepMatched) { mutableStateOf(keepMatched) }
    val focusRequester = remember { FocusRequester() }
    RequestInitialFocus(focusRequester)

    FranklinDialogOverlay(
        title = stringResource(R.string.profile_copy_settings_setup_title),
        body = stringResource(R.string.profile_copy_settings_setup_subtitle),
        primaryLabel = stringResource(R.string.profile_copy_settings_apply),
        onPrimary = {
            onConfirm(
                pendingSourceProfileId,
                pendingCopyProviderCredentials,
                pendingKeepMatched && pendingSourceProfileId != null
            )
        },
        secondaryLabel = stringResource(R.string.profile_cancel),
        onSecondary = onDismiss
    ) {
        ScrollingDialogBody {
            // One choice: the source. "Start fresh" first, then every profile.
            val choices: List<Pair<Int?, String>> =
                listOf<Pair<Int?, String>>(null to stringResource(R.string.profile_copy_settings_start_fresh)) +
                    profiles.map { it.id to it.copySourceLabel() }
            FranklinSection(title = "") {
                choices.forEachIndexed { index, (id, label) ->
                    ChoiceRow(
                        title = label,
                        selected = id == pendingSourceProfileId,
                        position = FranklinShapes.groupPosition(index, choices.size),
                        modifier = if (id == selectedSourceProfileId) Modifier.focusRequester(focusRequester) else Modifier,
                        onClick = {
                            pendingSourceProfileId = id
                            if (id == null) {
                                pendingCopyProviderCredentials = false
                                pendingKeepMatched = false
                            }
                        }
                    )
                }
            }
            if (pendingSourceProfileId != null) {
                FranklinSection(title = "") {
                    FranklinToggleRow(
                        title = stringResource(R.string.profile_copy_api_keys),
                        checked = pendingCopyProviderCredentials,
                        position = FranklinShapes.GroupPosition.First,
                        onToggle = { pendingCopyProviderCredentials = it }
                    )
                    FranklinToggleRow(
                        title = stringResource(R.string.profile_keep_matched),
                        checked = pendingKeepMatched,
                        position = FranklinShapes.GroupPosition.Last,
                        onToggle = { pendingKeepMatched = it }
                    )
                }
                if (pendingKeepMatched) Note(stringResource(R.string.profile_keep_matched_details))
            }
            Note(stringResource(R.string.profile_copy_settings_exclusions))
        }
    }
}

/** Copy another profile's TV settings onto [targetProfile] (profile options). */
@Composable
internal fun CopyProfileSettingsDialog(
    profiles: List<UserProfile>,
    targetProfile: UserProfile,
    isCopying: Boolean,
    errorMessage: String?,
    onDismiss: () -> Unit,
    onCopy: (sourceProfileId: Int, copyProviderCredentials: Boolean, copyLiveTv: Boolean, keepMatched: Boolean) -> Unit,
    /** Opens Settings › Profiles & Sync to copy only some settings to this profile. */
    onChooseSettings: (() -> Unit)? = null
) {
    val sourceProfiles = remember(profiles, targetProfile.id) {
        profiles.filterNot { it.id == targetProfile.id }
    }
    val defaultSourceId = remember(sourceProfiles, targetProfile.id) {
        sourceProfiles.firstOrNull { it.isPrimary }?.id ?: sourceProfiles.firstOrNull()?.id
    }
    var selectedSourceId by remember(sourceProfiles, targetProfile.id) { mutableStateOf(defaultSourceId) }
    var copyProviderCredentials by remember(targetProfile.id) { mutableStateOf(false) }
    var copyLiveTv by remember(targetProfile.id) { mutableStateOf(true) }
    var keepMatched by remember(targetProfile.id) { mutableStateOf(false) }
    val focusRequester = remember(targetProfile.id) { FocusRequester() }
    RequestInitialFocus(focusRequester)

    FranklinDialogOverlay(
        title = stringResource(R.string.profile_copy_settings_title, targetProfile.name),
        body = stringResource(R.string.profile_copy_settings_subtitle),
        primaryLabel = if (isCopying) {
            stringResource(R.string.profile_copy_settings_copying)
        } else {
            stringResource(R.string.profile_copy_settings_action)
        },
        onPrimary = {
            val sourceProfileId = selectedSourceId
            if (!isCopying && sourceProfileId != null) {
                onCopy(sourceProfileId, copyProviderCredentials, copyLiveTv || keepMatched, keepMatched)
            }
        },
        secondaryLabel = stringResource(R.string.profile_cancel),
        onSecondary = { if (!isCopying) onDismiss() }
    ) {
        ScrollingDialogBody {
            FranklinSection(title = stringResource(R.string.profile_copy_settings_from)) {
                sourceProfiles.forEachIndexed { index, profile ->
                    ChoiceRow(
                        title = profile.copySourceLabel(),
                        selected = profile.id == selectedSourceId,
                        enabled = !isCopying,
                        position = FranklinShapes.groupPosition(index, sourceProfiles.size),
                        modifier = if (profile.id == defaultSourceId) Modifier.focusRequester(focusRequester) else Modifier,
                        onClick = { selectedSourceId = profile.id }
                    )
                }
            }
            FranklinSection(title = "") {
                FranklinToggleRow(
                    title = stringResource(R.string.profile_copy_api_keys),
                    checked = copyProviderCredentials,
                    position = FranklinShapes.GroupPosition.First,
                    onToggle = { if (!isCopying) copyProviderCredentials = it }
                )
                FranklinToggleRow(
                    title = stringResource(R.string.profile_copy_live_tv),
                    // Matched profiles always share Live TV.
                    checked = copyLiveTv || keepMatched,
                    position = FranklinShapes.GroupPosition.Middle,
                    onToggle = { if (!isCopying && !keepMatched) copyLiveTv = it }
                )
                FranklinToggleRow(
                    title = stringResource(R.string.profile_keep_matched),
                    checked = keepMatched,
                    position = FranklinShapes.GroupPosition.Last,
                    onToggle = { if (!isCopying) keepMatched = it }
                )
            }
            if (keepMatched) Note(stringResource(R.string.profile_keep_matched_details))
            Note(stringResource(R.string.profile_copy_settings_live_tv_details))
            Note(stringResource(R.string.profile_copy_settings_details))
            if (onChooseSettings != null) {
                FranklinSettingRow(
                    title = stringResource(R.string.sharing_choose_settings),
                    subtitle = stringResource(R.string.sharing_choose_settings_summary),
                    position = FranklinShapes.GroupPosition.Single,
                    enabled = !isCopying,
                    onClick = onChooseSettings
                )
            }
        }
        // Next to the buttons so it's on screen however far the list above is scrolled.
        if (errorMessage != null) {
            Text(
                text = errorMessage,
                style = FranklinTheme.typography.body,
                color = FranklinTheme.colors.error
            )
        }
    }
}

/** A row of a single-choice list: a check marks the chosen one. */
@Composable
private fun ChoiceRow(
    title: String,
    selected: Boolean,
    position: FranklinShapes.GroupPosition,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val colors = FranklinTheme.colors
    FranklinSettingRow(
        title = title,
        position = position,
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        showChevron = false,
        trailingContent = if (selected) {
            { focused ->
                Icon(
                    imageVector = FranklinIcons.Check,
                    contentDescription = stringResource(R.string.cd_selected),
                    modifier = Modifier.size(18.dp),
                    tint = if (focused) colors.onPrimary else colors.onSurface
                )
            }
        } else {
            null
        }
    )
}

@Composable
private fun Note(text: String) {
    Text(
        text = text,
        style = FranklinTheme.typography.caption,
        color = FranklinTheme.colors.onSurfaceMuted
    )
}

/**
 * The middle of a Copy Settings dialog: scrolls (following focus) when it's taller than the
 * screen, so the buttons after it always stay on screen.
 */
@Composable
private fun ColumnScope.ScrollingDialogBody(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .weight(1f, fill = false)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        content = content
    )
}

/** Focuses [focusRequester] once the dialog window is attached. */
@Composable
internal fun RequestInitialFocus(focusRequester: FocusRequester, key: Any? = Unit) {
    LaunchedEffect(key) {
        repeat(2) { withFrameNanos { } }
        runCatching { focusRequester.requestFocus() }
    }
}

@Composable
private fun UserProfile.copySourceLabel(): String {
    return if (isPrimary) {
        stringResource(R.string.profile_copy_settings_primary_source, name)
    } else {
        name
    }
}

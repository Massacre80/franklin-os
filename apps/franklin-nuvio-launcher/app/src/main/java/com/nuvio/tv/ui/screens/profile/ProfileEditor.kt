package com.nuvio.tv.ui.screens.profile

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.jio.franklin.ui.components.FranklinButtonGroup
import com.jio.franklin.ui.components.FranklinConnectedButton
import com.jio.franklin.ui.components.FranklinSettingRow
import com.jio.franklin.ui.components.FranklinTextField
import com.jio.franklin.ui.theme.FranklinShapes
import com.jio.franklin.ui.theme.FranklinTheme
import com.nuvio.tv.R
import com.nuvio.tv.data.remote.supabase.AvatarCatalogItem
import com.nuvio.tv.data.remote.supabase.ProfileBackgroundCatalogItem
import com.nuvio.tv.domain.model.UserProfile
import com.nuvio.tv.ui.components.AvatarPickerGrid
import com.nuvio.tv.ui.components.ProfileAvatarCircle
import com.nuvio.tv.ui.components.ProfileBackgroundPicker
import com.nuvio.tv.ui.components.ProfileEditorTab
import com.nuvio.tv.ui.components.ProfileEditorTabs

/** Paper `Profiles · Edit`: setup-wizard layout, a 300dp form column and the picker beside it. */
private val EditorPaddingHorizontal = 48.dp
private val EditorPaddingVertical = 48.dp
private val EditorFormWidth = 300.dp
private val EditorColumnGap = 56.dp
private val EditorPreviewAvatarSize = 72.dp
private const val ProfileNameMaxLength = 20
private const val DefaultProfileColorHex = "#1E88E5"

/** New profile: name, picture and (optionally) whose settings to start from. */
@Composable
internal fun CreateProfileOverlay(
    profiles: List<UserProfile>,
    avatarCatalog: List<AvatarCatalogItem>,
    isCreating: Boolean,
    onDismiss: () -> Unit,
    onCreateProfile: (
        name: String,
        colorHex: String,
        avatarId: String?,
        copyFromProfileId: Int?,
        copyProviderCredentials: Boolean,
        keepMatched: Boolean
    ) -> Unit
) {
    var profileName by remember { mutableStateOf("") }
    var selectedColorHex by remember { mutableStateOf(DefaultProfileColorHex) }
    var selectedAvatarId by remember { mutableStateOf<String?>(null) }
    var focusedAvatarName by remember { mutableStateOf<String?>(null) }
    var selectedCopySourceId by remember { mutableStateOf<Int?>(null) }
    var copyProviderCredentials by remember { mutableStateOf(false) }
    var keepMatched by remember { mutableStateOf(false) }
    var showSettingsSourceDialog by remember { mutableStateOf(false) }
    val selectedAvatar = remember(avatarCatalog, selectedAvatarId) {
        avatarCatalog.find { it.id == selectedAvatarId }
    }
    val nameFocusRequester = remember { FocusRequester() }
    val avatarFocusRequester = remember { FocusRequester() }
    val rightEntry = avatarFocusRequester.takeIf { avatarCatalog.isNotEmpty() }
    val selectedCopySource = profiles.firstOrNull { it.id == selectedCopySourceId }

    ProfileEditorLayout(
        title = stringResource(R.string.profile_create_title),
        body = stringResource(R.string.profile_create_intro),
        previewName = profileName,
        previewColorHex = selectedColorHex,
        previewImageUrl = selectedAvatar?.imageUrl,
        previewCaption = selectedAvatar?.displayName,
        profileName = profileName,
        onProfileNameChange = { if (it.length <= ProfileNameMaxLength) profileName = it },
        nameFocusRequester = nameFocusRequester,
        rightEntry = rightEntry,
        confirmLabel = if (isCreating) {
            stringResource(R.string.profile_creating)
        } else {
            stringResource(R.string.profile_create_btn)
        },
        confirmEnabled = profileName.isNotBlank() && !isCreating,
        cancelEnabled = !isCreating,
        onConfirm = {
            onCreateProfile(
                profileName,
                selectedColorHex,
                selectedAvatarId,
                selectedCopySourceId,
                copyProviderCredentials,
                keepMatched && selectedCopySourceId != null
            )
        },
        onDismiss = onDismiss,
        extraFormContent = { rightFocus ->
            FranklinSettingRow(
                title = if (selectedCopySource == null) {
                    stringResource(R.string.profile_copy_settings_create_fresh)
                } else {
                    stringResource(R.string.profile_copy_settings_create_source, selectedCopySource.name)
                },
                position = FranklinShapes.GroupPosition.Single,
                enabled = !isCreating,
                modifier = rightFocus,
                onClick = { showSettingsSourceDialog = true }
            )
        }
    ) {
        AvatarPane(
            avatarCatalog = avatarCatalog,
            selectedAvatarId = selectedAvatarId,
            focusedAvatarName = focusedAvatarName,
            entryFocusRequester = avatarFocusRequester,
            onAvatarFocused = { focusedAvatarName = it?.displayName },
            onAvatarSelected = { avatar ->
                if (selectedAvatarId == avatar.id) {
                    selectedAvatarId = null
                    selectedColorHex = DefaultProfileColorHex
                } else {
                    selectedAvatarId = avatar.id
                    avatar.bgColor?.let { selectedColorHex = it }
                }
            }
        )
    }

    if (showSettingsSourceDialog) {
        ProfileSettingsSourceDialog(
            profiles = profiles,
            selectedSourceProfileId = selectedCopySourceId,
            copyProviderCredentials = copyProviderCredentials,
            keepMatched = keepMatched,
            onDismiss = { showSettingsSourceDialog = false },
            onConfirm = { sourceProfileId, shouldCopyProviderCredentials, shouldKeepMatched ->
                selectedCopySourceId = sourceProfileId
                copyProviderCredentials = shouldCopyProviderCredentials
                keepMatched = shouldKeepMatched
                showSettingsSourceDialog = false
            }
        )
    }
}

/** Edit a profile: name, picture and (with access) its background. */
@Composable
internal fun EditProfileOverlay(
    profile: UserProfile,
    avatarCatalog: List<AvatarCatalogItem>,
    profileBackgroundCatalog: List<ProfileBackgroundCatalogItem>,
    hasProfileBackgroundAccess: Boolean,
    isSaving: Boolean,
    avatarUrlResolver: (String?) -> String?,
    onDismiss: () -> Unit,
    onSaveProfile: (UserProfile) -> Unit
) {
    var profileName by remember { mutableStateOf(profile.name) }
    var selectedColorHex by remember { mutableStateOf(profile.avatarColorHex) }
    var selectedAvatarId by remember(profile.id, profile.avatarId) { mutableStateOf(profile.avatarId) }
    var selectedBackgroundId by remember(profile.id, profile.profileBackgroundId) {
        mutableStateOf(profile.profileBackgroundId)
    }
    var selectedBackgroundUrl by remember(profile.id, profile.profileBackgroundUrl) {
        mutableStateOf(profile.profileBackgroundUrl?.takeIf { it.isNotBlank() })
    }
    var selectedEditorTab by remember(profile.id) { mutableStateOf(ProfileEditorTab.Avatar) }
    var focusedAvatarName by remember { mutableStateOf<String?>(null) }
    val selectedAvatar = remember(avatarCatalog, selectedAvatarId) {
        avatarCatalog.find { it.id == selectedAvatarId }
    }
    val hasChangedAvatarSelection = selectedAvatarId != profile.avatarId
    val previewAvatarImageUrl = when {
        selectedAvatar != null -> selectedAvatar.imageUrl
        !hasChangedAvatarSelection -> profile.avatarUrl?.takeIf { it.isNotBlank() }
            ?: avatarUrlResolver(profile.avatarId)
        else -> null
    }
    val nameFocusRequester = remember { FocusRequester() }
    val avatarFocusRequester = remember { FocusRequester() }
    val backgroundFocusRequester = remember { FocusRequester() }
    val rightEntry = when (selectedEditorTab) {
        ProfileEditorTab.Avatar -> avatarFocusRequester.takeIf { avatarCatalog.isNotEmpty() }
        ProfileEditorTab.Background -> backgroundFocusRequester
    }

    LaunchedEffect(hasProfileBackgroundAccess) {
        if (!hasProfileBackgroundAccess) selectedEditorTab = ProfileEditorTab.Avatar
    }

    ProfileEditorLayout(
        title = stringResource(R.string.profile_edit_header),
        body = stringResource(R.string.profile_edit_intro),
        previewName = profileName,
        previewColorHex = selectedColorHex,
        previewImageUrl = previewAvatarImageUrl,
        previewCaption = selectedAvatar?.displayName,
        profileName = profileName,
        onProfileNameChange = { if (it.length <= ProfileNameMaxLength) profileName = it },
        nameFocusRequester = nameFocusRequester,
        rightEntry = rightEntry,
        confirmLabel = if (isSaving) stringResource(R.string.profile_saving) else stringResource(R.string.profile_save),
        confirmEnabled = profileName.isNotBlank() && !isSaving,
        cancelEnabled = true,
        onConfirm = {
            onSaveProfile(
                profile.copy(
                    name = profileName,
                    avatarColorHex = selectedColorHex,
                    avatarId = selectedAvatarId,
                    avatarUrl = if (hasChangedAvatarSelection) null else profile.avatarUrl,
                    profileBackgroundId = selectedBackgroundId,
                    profileBackgroundUrl = selectedBackgroundUrl
                )
            )
        },
        onDismiss = onDismiss
    ) {
        if (hasProfileBackgroundAccess) {
            ProfileEditorTabs(
                selectedTab = selectedEditorTab,
                showBackgroundTab = true,
                onTabSelected = { selectedEditorTab = it }
            )
        }
        when (selectedEditorTab) {
            ProfileEditorTab.Avatar -> AvatarPane(
                avatarCatalog = avatarCatalog,
                selectedAvatarId = selectedAvatarId,
                focusedAvatarName = focusedAvatarName,
                entryFocusRequester = avatarFocusRequester,
                onAvatarFocused = { focusedAvatarName = it?.displayName },
                onAvatarSelected = { avatar ->
                    if (selectedAvatarId == avatar.id) {
                        selectedAvatarId = null
                        selectedColorHex = profile.avatarColorHex
                    } else {
                        selectedAvatarId = avatar.id
                        avatar.bgColor?.let { selectedColorHex = it }
                    }
                }
            )
            ProfileEditorTab.Background -> {
                ProfileBackgroundPicker(
                    backgrounds = profileBackgroundCatalog,
                    selectedBackgroundId = selectedBackgroundId,
                    customBackgroundUrl = profile.profileBackgroundUrl,
                    selectedBackgroundUrl = selectedBackgroundUrl,
                    onStandardBackgroundSelected = {
                        selectedBackgroundId = null
                        selectedBackgroundUrl = null
                    },
                    onBackgroundSelected = { background ->
                        selectedBackgroundId = if (
                            selectedBackgroundUrl == null && selectedBackgroundId == background.id
                        ) {
                            null
                        } else {
                            background.id
                        }
                        selectedBackgroundUrl = null
                    },
                    onCustomBackgroundSelected = {
                        val customUrl = profile.profileBackgroundUrl?.takeIf { it.isNotBlank() }
                        if (selectedBackgroundId == null && selectedBackgroundUrl == customUrl) {
                            selectedBackgroundUrl = null
                        } else {
                            selectedBackgroundId = null
                            selectedBackgroundUrl = customUrl
                        }
                    },
                    entryFocusRequester = backgroundFocusRequester,
                    modifier = Modifier.weight(1f)
                )
                PaneNote(stringResource(R.string.profile_background_member_note))
            }
        }
    }
}

/**
 * The editor page: title, intro and a live preview at the top of the form column, the name field
 * and Cancel / confirm at its bottom, the picker filling the rest. Right from anything in the
 * form goes to [rightEntry] (the picker's remembered item); Left from the picker comes back to the
 * form item it left.
 */
@Composable
private fun ProfileEditorLayout(
    title: String,
    body: String,
    previewName: String,
    previewColorHex: String,
    previewImageUrl: String?,
    previewCaption: String?,
    profileName: String,
    onProfileNameChange: (String) -> Unit,
    nameFocusRequester: FocusRequester,
    rightEntry: FocusRequester?,
    confirmLabel: String,
    confirmEnabled: Boolean,
    cancelEnabled: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    extraFormContent: (@Composable (rightFocus: Modifier) -> Unit)? = null,
    pane: @Composable ColumnScope.() -> Unit
) {
    val colors = FranklinTheme.colors
    val typography = FranklinTheme.typography
    BackHandler(onBack = onDismiss)
    LaunchedEffect(Unit) {
        repeat(2) { withFrameNanos { } }
        runCatching { nameFocusRequester.requestFocus() }
    }
    val toPane = Modifier.focusProperties { if (rightEntry != null) end = rightEntry }

    Row(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.surface)
            .pointerInput(Unit) { detectTapGestures { } }
            .padding(horizontal = EditorPaddingHorizontal, vertical = EditorPaddingVertical),
        horizontalArrangement = Arrangement.spacedBy(EditorColumnGap)
    ) {
        Column(
            modifier = Modifier
                .width(EditorFormWidth)
                .fillMaxHeight()
                .focusRestorer(),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(28.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(text = title, style = typography.displayTitle, color = colors.onSurface)
                    Text(text = body, style = typography.body, color = colors.onSurfaceVariant)
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    ProfileAvatarCircle(
                        name = previewName.ifEmpty { "?" },
                        colorHex = previewColorHex,
                        size = EditorPreviewAvatarSize,
                        avatarImageUrl = previewImageUrl
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = previewName.ifBlank { stringResource(R.string.profile_name_placeholder) },
                            style = typography.headline,
                            color = if (previewName.isBlank()) colors.onSurfaceMuted else colors.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (previewCaption != null) {
                            Text(
                                text = previewCaption,
                                style = typography.caption,
                                color = colors.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
                FranklinTextField(
                    value = profileName,
                    onValueChange = onProfileNameChange,
                    label = stringResource(R.string.profile_name_label),
                    placeholder = stringResource(R.string.profile_name_placeholder),
                    modifier = Modifier
                        .focusRequester(nameFocusRequester)
                        .then(toPane)
                )
                extraFormContent?.invoke(toPane)
                FranklinButtonGroup(modifier = Modifier.fillMaxWidth()) {
                    FranklinConnectedButton(
                        text = stringResource(R.string.profile_cancel),
                        position = FranklinShapes.GroupPosition.First,
                        onClick = onDismiss,
                        enabled = cancelEnabled,
                        modifier = Modifier
                            .weight(1f)
                            .then(toPane)
                    )
                    FranklinConnectedButton(
                        text = confirmLabel,
                        position = FranklinShapes.GroupPosition.Last,
                        onClick = onConfirm,
                        selected = true,
                        enabled = confirmEnabled,
                        modifier = Modifier
                            .weight(1f)
                            .then(toPane)
                    )
                }
            }
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            content = pane
        )
    }
}

/** Avatar tab: category chips, the avatar grid and the focused avatar's name under it. */
@Composable
private fun ColumnScope.AvatarPane(
    avatarCatalog: List<AvatarCatalogItem>,
    selectedAvatarId: String?,
    focusedAvatarName: String?,
    entryFocusRequester: FocusRequester,
    onAvatarFocused: (AvatarCatalogItem?) -> Unit,
    onAvatarSelected: (AvatarCatalogItem) -> Unit
) {
    if (avatarCatalog.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentAlignment = Alignment.Center
        ) {
            PaneNote(stringResource(R.string.profile_custom_avatar_web_panel_note))
        }
        return
    }
    AvatarPickerGrid(
        avatars = avatarCatalog,
        selectedAvatarId = selectedAvatarId,
        onAvatarSelected = onAvatarSelected,
        onAvatarFocused = onAvatarFocused,
        entryFocusRequester = entryFocusRequester,
        modifier = Modifier.weight(1f)
    )
    PaneNote(
        text = focusedAvatarName ?: stringResource(R.string.profile_custom_avatar_web_panel_note),
        emphasized = focusedAvatarName != null
    )
}

@Composable
private fun PaneNote(text: String, emphasized: Boolean = false) {
    Text(
        text = text,
        style = FranklinTheme.typography.caption,
        color = if (emphasized) FranklinTheme.colors.onSurfaceVariant else FranklinTheme.colors.onSurfaceMuted,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(top = 2.dp)
    )
}

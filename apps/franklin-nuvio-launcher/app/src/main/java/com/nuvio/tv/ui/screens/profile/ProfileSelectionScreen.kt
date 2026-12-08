package com.nuvio.tv.ui.screens.profile

import android.view.KeyEvent as AndroidKeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.jio.franklin.ui.components.FranklinAvatarBadge
import com.jio.franklin.ui.components.FranklinAvatarButton
import com.jio.franklin.ui.components.FranklinBottomSheet
import com.jio.franklin.ui.components.FranklinDialogOverlay
import com.jio.franklin.ui.components.FranklinSettingRow
import com.jio.franklin.ui.components.FranklinToastPill
import com.jio.franklin.ui.icons.FranklinIcons
import com.jio.franklin.ui.motion.FranklinMotion
import com.jio.franklin.ui.theme.FranklinLayout
import com.jio.franklin.ui.theme.FranklinShapes
import com.jio.franklin.ui.theme.FranklinTheme
import com.nuvio.tv.R
import com.nuvio.tv.core.sync.SetProfilePinResult
import com.nuvio.tv.data.remote.supabase.ProfileBackgroundCatalogItem
import com.nuvio.tv.domain.model.ProfileBackgroundSelection
import com.nuvio.tv.domain.model.UserProfile
import com.nuvio.tv.domain.model.resolveProfileBackgroundSelection
import com.nuvio.tv.ui.components.CustomProfileBackgroundImage
import com.nuvio.tv.ui.components.ProfileAvatarCircle
import com.nuvio.tv.ui.components.ProfileBackgroundImage
import com.nuvio.tv.ui.membership.Membership
import kotlinx.coroutines.delay

/** Paper `Profiles · Who's watching`: 84dp avatars in 96dp focus circles, 112dp per profile. */
private val ProfileAvatarSlot = 96.dp
private val ProfileAvatarSize = 84.dp
private val ProfileItemWidth = 112.dp
private val ProfileItemGap = 16.dp
private val HeaderToProfilesGap = 44.dp

/** How long a profile action's confirmation stays on screen. */
private const val ActionMessageMillis = 2600L

/** A profile's chosen background as it is drawn behind the profiles. */
private sealed interface ProfileBackgroundArtwork {
    data class Catalog(val background: ProfileBackgroundCatalogItem) : ProfileBackgroundArtwork
    data class Custom(val url: String) : ProfileBackgroundArtwork
}

enum class ProfileSelectionMode {
    Selection,
    Management
}

/**
 * Who's watching (start-up, profile switch) and Manage profiles (from the top bar). Picking a
 * profile signs into it, asking for its PIN first when it has one; holding OK (or MENU) on a
 * profile, or picking it in Manage, opens its options: edit, copy settings, matched profiles,
 * PIN, delete.
 */
@Composable
fun ProfileSelectionScreen(
    onProfileSelected: () -> Unit,
    onProfileClicked: () -> Unit = {},
    onProfileSelectionFailed: () -> Unit = {},
    onProfileFocusChanged: ((colorHex: String?, backgroundUrl: String?, memoryCacheKey: String?) -> Unit)? = null,
    onProfileThemeFocused: ((com.nuvio.tv.domain.model.AppTheme?) -> Unit)? = null,
    screenMode: ProfileSelectionMode = ProfileSelectionMode.Selection,
    onBackPress: (() -> Unit)? = null,
    viewModel: ProfileSelectionViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val profiles by viewModel.profiles.collectAsState()
    val activeProfileId by viewModel.activeProfileId.collectAsState()
    val avatarCatalog by viewModel.avatarCatalog.collectAsState()
    val profileBackgroundCatalog by viewModel.profileBackgroundCatalog.collectAsState()
    val hasProfileBackgroundAccess by viewModel.hasProfileBackgroundAccess.collectAsState()
    val isCreating by viewModel.isCreating.collectAsState()
    val isSaving by viewModel.isSaving.collectAsState()
    val isCopyingSettings by viewModel.isCopyingSettings.collectAsState()
    val profileMatchGroups by viewModel.profileMatchGroups.collectAsState()
    val profilePinEnabled by viewModel.profilePinEnabled.collectAsState()
    val isPinOperationInProgress by viewModel.isPinOperationInProgress.collectAsState()
    val profileThemes by viewModel.profileThemes.collectAsState()
    val avatarImageUrlsById = remember(avatarCatalog, profiles) {
        buildMap {
            avatarCatalog.forEach { avatar -> put(avatar.id, avatar.imageUrl) }
            profiles.mapNotNull(UserProfile::avatarId).forEach { avatarId ->
                viewModel.getAvatarImageUrl(avatarId)?.let { imageUrl -> putIfAbsent(avatarId, imageUrl) }
            }
        }
    }
    val profileBackgroundsById = remember(profileBackgroundCatalog) {
        profileBackgroundCatalog.associateBy { it.id }
    }
    val memberAccess = Membership.access
    var focusedProfileId by remember { mutableStateOf<Int?>(null) }
    var showCreateProfile by remember { mutableStateOf(false) }
    val createOverlayVisibility = remember { MutableTransitionState(false) }
    createOverlayVisibility.targetState = showCreateProfile
    var optionsProfile by remember { mutableStateOf<UserProfile?>(null) }
    var profileToDelete by remember { mutableStateOf<UserProfile?>(null) }
    var profileToEdit by remember { mutableStateOf<UserProfile?>(null) }
    var settingsCopyTarget by remember { mutableStateOf<UserProfile?>(null) }
    var settingsCopyError by remember { mutableStateOf<String?>(null) }
    var pinOverlayState by remember { mutableStateOf<ProfilePinOverlayState?>(null) }
    var pinOverlayError by remember { mutableStateOf<String?>(null) }
    var profileActionMessage by remember { mutableStateOf<String?>(null) }
    val focusedProfile = profiles.firstOrNull { it.id == focusedProfileId }
    val isManagementMode = screenMode == ProfileSelectionMode.Management
    fun avatarUrlOf(profile: UserProfile): String? =
        profile.avatarUrl?.takeIf { it.isNotBlank() } ?: profile.avatarId?.let(avatarImageUrlsById::get)

    val selectProfile: (Int) -> Unit = { profileId ->
        if (!viewModel.isSelectingProfile) {
            onProfileClicked()
            viewModel.selectProfile(
                id = profileId,
                onComplete = onProfileSelected,
                onFailure = {
                    onProfileSelectionFailed()
                    profileActionMessage = context.getString(R.string.account_error_generic_retry)
                }
            )
        }
    }
    val pinLockedMessage: (Int) -> String = { seconds -> context.getString(R.string.profile_pin_locked, seconds) }

    if (onBackPress != null) {
        BackHandler(onBack = onBackPress)
    }

    LaunchedEffect(profiles, activeProfileId) {
        val targetProfile = profiles.firstOrNull { it.id == focusedProfileId }
            ?: profiles.firstOrNull { it.id == activeProfileId }
            ?: profiles.firstOrNull()
        targetProfile?.let { focusedProfileId = it.id }
    }

    LaunchedEffect(profileToEdit, hasProfileBackgroundAccess) {
        if (profileToEdit != null && hasProfileBackgroundAccess) {
            viewModel.preloadProfileBackgrounds()
        }
    }

    LaunchedEffect(profileActionMessage) {
        if (profileActionMessage != null) {
            delay(ActionMessageMillis)
            profileActionMessage = null
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(FranklinTheme.colors.surface)) {
        val backgroundProfile = pinOverlayState?.profile ?: focusedProfile
        val backgroundSelection = resolveProfileBackgroundSelection(
            profile = backgroundProfile,
            entitlements = memberAccess.entitlements
        )
        LaunchedEffect(backgroundSelection) {
            val selectedId = (backgroundSelection as? ProfileBackgroundSelection.Catalog)?.id
            if (selectedId != null) viewModel.loadProfileBackground(selectedId)
        }
        val profileBackground = when (backgroundSelection) {
            is ProfileBackgroundSelection.Catalog -> profileBackgroundsById[backgroundSelection.id]
                ?.takeIf { it.imageFile != null }
                ?.let { ProfileBackgroundArtwork.Catalog(it) }
            is ProfileBackgroundSelection.Custom -> ProfileBackgroundArtwork.Custom(backgroundSelection.url)
            null -> null
        }

        // Keep the splash in step with the focused profile, so it matches once the profile opens.
        LaunchedEffect(profileBackground, backgroundProfile) {
            val bgUrl = when (profileBackground) {
                is ProfileBackgroundArtwork.Custom -> profileBackground.url
                is ProfileBackgroundArtwork.Catalog -> profileBackground.background.imageFile?.toURI()?.toString()
                null -> null
            }
            val cacheKey = when (profileBackground) {
                is ProfileBackgroundArtwork.Catalog -> "profile-background-${profileBackground.background.id}-v${profileBackground.background.assetVersion}"
                is ProfileBackgroundArtwork.Custom -> "custom-profile-background-${profileBackground.url}"
                null -> null
            }
            onProfileFocusChanged?.invoke(backgroundProfile?.avatarColorHex, bgUrl, cacheKey)
        }

        LaunchedEffect(focusedProfileId, profileThemes) {
            val theme = focusedProfileId?.let { profileThemes[it] }
            onProfileThemeFocused?.invoke(theme)
        }

        ProfileSelectionBackground(profileBackground = profileBackground)

        AnimatedContent(
            targetState = pinOverlayState,
            transitionSpec = {
                fadeIn(FranklinMotion.defaultEffects()) togetherWith fadeOut(FranklinMotion.fastEffects())
            },
            modifier = Modifier.fillMaxSize(),
            label = "profilePinTransition"
        ) { activePinOverlay ->
            if (activePinOverlay == null) {
                ProfileSelectionMainContent(
                    isManagementMode = isManagementMode,
                    enabled = !createOverlayVisibility.currentState &&
                        !createOverlayVisibility.targetState && profileToEdit == null,
                    profiles = profiles,
                    activeProfileId = activeProfileId,
                    canAddProfile = viewModel.canAddProfile,
                    profilePinEnabled = profilePinEnabled,
                    avatarImageUrlsById = avatarImageUrlsById,
                    onProfileFocused = { profile -> focusedProfileId = profile?.id },
                    onProfileSelected = { profile ->
                        if (isManagementMode) {
                            optionsProfile = profile
                        } else if (profilePinEnabled[profile.id] == true) {
                            pinOverlayError = null
                            pinOverlayState = ProfilePinOverlayState.Unlock(profile)
                        } else {
                            selectProfile(profile.id)
                        }
                    },
                    onProfileLongPress = { profile -> optionsProfile = profile },
                    onAddProfileClick = { showCreateProfile = true }
                )
            } else {
                ProfilePinOverlay(
                    state = activePinOverlay,
                    avatarImageUrl = avatarUrlOf(activePinOverlay.profile),
                    isWorking = isPinOperationInProgress,
                    errorMessage = pinOverlayError,
                    onClearError = { pinOverlayError = null },
                    onDismiss = {
                        pinOverlayState = null
                        pinOverlayError = null
                    },
                    onSubmit = { pin ->
                        val profile = activePinOverlay.profile
                        when (activePinOverlay) {
                            is ProfilePinOverlayState.Set -> {
                                viewModel.setProfilePin(profile.id, pin, activePinOverlay.currentPin) { result ->
                                    when (result) {
                                        is SetProfilePinResult.Success -> {
                                            pinOverlayState = null
                                            pinOverlayError = null
                                            profileActionMessage = context.getString(R.string.profile_pin_saved_for_profile, profile.name)
                                        }
                                        is SetProfilePinResult.CurrentPinRequired -> {
                                            pinOverlayState = ProfilePinOverlayState.VerifyCurrentForChange(profile)
                                            pinOverlayError = context.getString(R.string.profile_pin_current_required)
                                        }
                                        is SetProfilePinResult.Failure -> {
                                            pinOverlayError = context.getString(R.string.profile_pin_save_error)
                                        }
                                    }
                                }
                            }

                            is ProfilePinOverlayState.Unlock -> {
                                viewModel.verifyProfilePin(profile.id, pin) { result ->
                                    result.onSuccess { verify ->
                                        if (verify.unlocked) {
                                            pinOverlayError = null
                                            pinOverlayState = null
                                            selectProfile(profile.id)
                                        } else {
                                            pinOverlayError = if (verify.retryAfterSeconds > 0) {
                                                pinLockedMessage(verify.retryAfterSeconds)
                                            } else {
                                                context.getString(R.string.profile_pin_invalid)
                                            }
                                        }
                                    }.onFailure {
                                        pinOverlayError = context.getString(R.string.profile_pin_verify_error)
                                    }
                                }
                            }

                            is ProfilePinOverlayState.VerifyCurrentForChange -> {
                                viewModel.verifyProfilePin(profile.id, pin) { result ->
                                    result.onSuccess { verify ->
                                        if (verify.unlocked) {
                                            pinOverlayError = null
                                            pinOverlayState = ProfilePinOverlayState.Set(profile = profile, currentPin = pin)
                                        } else {
                                            pinOverlayError = if (verify.retryAfterSeconds > 0) {
                                                pinLockedMessage(verify.retryAfterSeconds)
                                            } else {
                                                context.getString(R.string.profile_pin_incorrect)
                                            }
                                        }
                                    }.onFailure {
                                        pinOverlayError = context.getString(R.string.profile_pin_verify_error)
                                    }
                                }
                            }

                            is ProfilePinOverlayState.VerifyCurrentForRemove -> {
                                viewModel.clearProfilePin(profileId = profile.id, currentPin = pin) { success ->
                                    if (success) {
                                        pinOverlayError = null
                                        pinOverlayState = null
                                        profileActionMessage = context.getString(R.string.profile_pin_lock_removed_for_profile, profile.name)
                                    } else {
                                        pinOverlayError = context.getString(R.string.profile_pin_incorrect)
                                    }
                                }
                            }

                            is ProfilePinOverlayState.VerifyCurrentForDelete -> {
                                viewModel.verifyProfilePin(profile.id, pin) { result ->
                                    result.onSuccess { verify ->
                                        if (verify.unlocked) {
                                            pinOverlayError = null
                                            pinOverlayState = null
                                            profileToDelete = profile
                                        } else {
                                            pinOverlayError = if (verify.retryAfterSeconds > 0) {
                                                pinLockedMessage(verify.retryAfterSeconds)
                                            } else {
                                                context.getString(R.string.profile_pin_incorrect)
                                            }
                                        }
                                    }.onFailure {
                                        pinOverlayError = context.getString(R.string.profile_pin_verify_error)
                                    }
                                }
                            }
                        }
                    }
                )
            }
        }

        AnimatedVisibility(
            visibleState = createOverlayVisibility,
            enter = fadeIn(FranklinMotion.defaultEffects()),
            exit = fadeOut(FranklinMotion.fastEffects())
        ) {
            CreateProfileOverlay(
                profiles = profiles,
                avatarCatalog = avatarCatalog,
                isCreating = isCreating,
                onDismiss = { if (!isCreating) showCreateProfile = false },
                onCreateProfile = { name, colorHex, avatarId, copyFromProfileId, copyProviderCredentials, keepMatched ->
                    viewModel.createProfile(
                        name = name,
                        avatarColorHex = colorHex,
                        avatarId = avatarId,
                        copyFromProfileId = copyFromProfileId,
                        copyProviderCredentials = copyProviderCredentials,
                        keepMatched = keepMatched
                    ) { result ->
                        when (result) {
                            is CreateProfileResult.Created -> {
                                showCreateProfile = false
                                val sourceName = profiles.firstOrNull { it.id == copyFromProfileId }?.name
                                if (result.settingsCopyResult?.isSuccess == true && sourceName != null) {
                                    profileActionMessage = context.getString(R.string.profile_copy_settings_created_success, sourceName)
                                } else if (result.settingsCopyResult?.isFailure == true) {
                                    profileActionMessage = context.getString(R.string.profile_copy_settings_created_error)
                                }
                            }
                            CreateProfileResult.Failed -> {
                                profileActionMessage = context.getString(R.string.profile_create_error)
                            }
                        }
                    }
                }
            )
        }

        profileToEdit?.let { profile ->
            EditProfileOverlay(
                profile = profile,
                avatarCatalog = avatarCatalog,
                profileBackgroundCatalog = profileBackgroundCatalog,
                hasProfileBackgroundAccess = hasProfileBackgroundAccess,
                isSaving = isSaving,
                avatarUrlResolver = { avatarId -> viewModel.getAvatarImageUrl(avatarId) },
                onDismiss = { profileToEdit = null },
                onSaveProfile = { updated ->
                    viewModel.updateProfile(updated)
                    profileToEdit = null
                }
            )
        }

        FranklinToastPill(
            message = profileActionMessage,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = FranklinLayout.ScreenMarginBottom + 24.dp)
        )

        optionsProfile?.let { profile ->
            val hasPin = profilePinEnabled[profile.id] == true
            val matchedWith = profileMatchGroups.firstOrNull { profile.id in it }
                ?.let { group -> profiles.filter { it.id in group && it.id != profile.id } }
                .orEmpty()
            ProfileOptionsSheet(
                profile = profile,
                subtitle = when {
                    matchedWith.isNotEmpty() -> stringResource(
                        R.string.profile_matched_with,
                        matchedWith.joinToString(", ") { it.name }
                    )
                    hasPin -> stringResource(R.string.profile_locked_with_pin)
                    profile.isPrimary -> stringResource(R.string.profile_primary_label)
                    else -> null
                },
                options = buildList {
                    add(
                        ProfileOption(stringResource(R.string.profile_edit_header), Icons.Outlined.Edit) {
                            profileToEdit = profile
                        }
                    )
                    if (profiles.size > 1) {
                        add(
                            ProfileOption(stringResource(R.string.profile_copy_settings_label), Icons.Outlined.ContentCopy) {
                                settingsCopyError = null
                                settingsCopyTarget = profile
                            }
                        )
                    }
                    if (matchedWith.isNotEmpty()) {
                        add(
                            ProfileOption(stringResource(R.string.profile_stop_matching), Icons.Outlined.LinkOff) {
                                viewModel.stopMatching(profile.id)
                                profileActionMessage = context.getString(R.string.profile_stopped_matching, profile.name)
                            }
                        )
                    }
                    add(
                        ProfileOption(
                            title = stringResource(if (hasPin) R.string.profile_pin_change else R.string.profile_pin_set),
                            icon = FranklinIcons.Lock
                        ) {
                            pinOverlayError = null
                            pinOverlayState = if (hasPin) {
                                ProfilePinOverlayState.VerifyCurrentForChange(profile)
                            } else {
                                ProfilePinOverlayState.Set(profile)
                            }
                        }
                    )
                    if (hasPin) {
                        add(
                            ProfileOption(stringResource(R.string.profile_pin_remove), Icons.Outlined.LockOpen) {
                                pinOverlayError = null
                                pinOverlayState = ProfilePinOverlayState.VerifyCurrentForRemove(profile)
                            }
                        )
                    }
                    if (!profile.isPrimary) {
                        add(
                            ProfileOption(
                                title = stringResource(R.string.profile_delete_btn),
                                icon = Icons.Outlined.DeleteOutline,
                                destructive = true
                            ) {
                                if (hasPin) {
                                    pinOverlayError = null
                                    pinOverlayState = ProfilePinOverlayState.VerifyCurrentForDelete(profile)
                                } else {
                                    profileToDelete = profile
                                }
                            }
                        )
                    }
                },
                onDismiss = { optionsProfile = null }
            )
        }

        settingsCopyTarget?.let { targetProfile ->
            CopyProfileSettingsDialog(
                profiles = profiles,
                targetProfile = targetProfile,
                isCopying = isCopyingSettings,
                errorMessage = settingsCopyError,
                onDismiss = {
                    settingsCopyError = null
                    settingsCopyTarget = null
                },
                onChooseSettings = if (isManagementMode && onBackPress != null && activeProfileId == 1) {
                    {
                        settingsCopyError = null
                        settingsCopyTarget = null
                        com.nuvio.tv.settings.sharing.SharingLaunch.copyTarget = targetProfile.id
                        com.nuvio.tv.settings.sharing.SharingLaunch.pending.value = com.nuvio.tv.settings.sharing.SharingLaunch.Mode.COPY
                        onBackPress()
                    }
                } else null,
                onCopy = { sourceProfileId, copyProviderCredentials, copyLiveTv, keepMatched ->
                    settingsCopyError = null
                    val sourceName = profiles.firstOrNull { it.id == sourceProfileId }?.name.orEmpty()
                    viewModel.copyProfileSettings(
                        sourceProfileId = sourceProfileId,
                        targetProfileId = targetProfile.id,
                        copyProviderCredentials = copyProviderCredentials,
                        copyLiveTv = copyLiveTv,
                        keepMatched = keepMatched
                    ) { result ->
                        if (result.isSuccess) {
                            settingsCopyTarget = null
                            profileActionMessage = context.getString(
                                R.string.profile_copy_settings_success,
                                sourceName,
                                targetProfile.name
                            )
                        } else {
                            settingsCopyError = context.getString(R.string.profile_copy_settings_error)
                        }
                    }
                }
            )
        }

        profileToDelete?.let { profile ->
            // Cancel takes the first focus (FranklinDialogOverlay), so OK can't delete by accident.
            FranklinDialogOverlay(
                title = stringResource(R.string.profile_delete_confirm_title),
                body = stringResource(R.string.profile_delete_confirm_subtitle),
                primaryLabel = stringResource(R.string.profile_delete_btn),
                onPrimary = {
                    viewModel.deleteProfile(profile.id)
                    profileToDelete = null
                },
                secondaryLabel = stringResource(R.string.profile_cancel),
                onSecondary = { profileToDelete = null },
                destructive = true
            )
        }
    }
}

/**
 * The page behind the profiles: plain surface, or the focused profile's background image under
 * a surface scrim so the names stay readable.
 */
@Composable
private fun ProfileSelectionBackground(profileBackground: ProfileBackgroundArtwork?) {
    AnimatedContent(
        targetState = profileBackground,
        transitionSpec = {
            fadeIn(FranklinMotion.defaultEffects()) togetherWith fadeOut(FranklinMotion.fastEffects())
        },
        contentKey = { background ->
            when (background) {
                is ProfileBackgroundArtwork.Catalog -> "catalog:${background.background.id}"
                is ProfileBackgroundArtwork.Custom -> "custom:${background.url}"
                null -> null
            }
        },
        modifier = Modifier.fillMaxSize(),
        label = "profileBackground"
    ) { background ->
        if (background != null) {
            Box(modifier = Modifier.fillMaxSize()) {
                when (background) {
                    is ProfileBackgroundArtwork.Catalog -> ProfileBackgroundImage(
                        background = background.background,
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize()
                    )
                    is ProfileBackgroundArtwork.Custom -> CustomProfileBackgroundImage(
                        imageUrl = background.url,
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(FranklinTheme.colors.surface.copy(alpha = BackgroundScrimAlpha))
                )
            }
        }
    }
}

private const val BackgroundScrimAlpha = 0.6f

@Composable
private fun ProfileSelectionMainContent(
    isManagementMode: Boolean,
    enabled: Boolean,
    profiles: List<UserProfile>,
    activeProfileId: Int,
    canAddProfile: Boolean,
    profilePinEnabled: Map<Int, Boolean>,
    avatarImageUrlsById: Map<String, String>,
    onProfileFocused: (UserProfile?) -> Unit,
    onProfileSelected: (UserProfile) -> Unit,
    onProfileLongPress: (UserProfile) -> Unit,
    onAddProfileClick: () -> Unit
) {
    val colors = FranklinTheme.colors
    val typography = FranklinTheme.typography
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = FranklinLayout.ScreenMarginHorizontal)
    ) {
        Column(
            modifier = Modifier.align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(HeaderToProfilesGap)
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = stringResource(
                        if (isManagementMode) R.string.profile_manage_title else R.string.profile_selection_title
                    ),
                    style = typography.displayTitle,
                    color = colors.onSurface
                )
                Text(
                    text = stringResource(
                        if (isManagementMode) R.string.profile_manage_subtitle else R.string.profile_selection_subtitle
                    ),
                    style = typography.body,
                    color = colors.onSurfaceVariant
                )
            }
            ProfileGrid(
                profiles = profiles,
                activeProfileId = activeProfileId,
                isManagementMode = isManagementMode,
                enabled = enabled,
                canAddProfile = canAddProfile,
                profilePinEnabled = profilePinEnabled,
                avatarImageUrlsById = avatarImageUrlsById,
                onProfileFocused = onProfileFocused,
                onProfileSelected = onProfileSelected,
                onProfileLongPress = onProfileLongPress,
                onAddProfileClick = onAddProfileClick
            )
        }
        Text(
            text = stringResource(
                if (isManagementMode) R.string.profile_manage_hint else R.string.profile_selection_hint
            ),
            style = typography.caption,
            color = colors.onSurfaceMuted,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = FranklinLayout.ScreenMarginBottom)
        )
    }
}

/**
 * The row of profiles and Add profile. First focus goes to the active profile; after an overlay
 * closes, focus goes back to the item that had it.
 */
@Composable
internal fun ProfileGrid(
    profiles: List<UserProfile>,
    activeProfileId: Int,
    isManagementMode: Boolean,
    enabled: Boolean,
    canAddProfile: Boolean,
    profilePinEnabled: Map<Int, Boolean>,
    avatarImageUrlsById: Map<String, String>,
    onProfileFocused: (UserProfile?) -> Unit,
    onProfileSelected: (UserProfile) -> Unit,
    onProfileLongPress: (UserProfile) -> Unit,
    onAddProfileClick: () -> Unit
) {
    val colors = FranklinTheme.colors
    val totalItems = profiles.size + if (canAddProfile) 1 else 0
    val initialFocusIndex = remember(profiles, activeProfileId, canAddProfile) {
        profiles.indexOfFirst { it.id == activeProfileId }.takeIf { it >= 0 } ?: if (totalItems > 0) 0 else -1
    }
    val focusRequesters = remember(totalItems) { List(totalItems) { FocusRequester() } }
    var lastFocusedIndex by remember { mutableStateOf<Int?>(null) }

    LaunchedEffect(totalItems, initialFocusIndex, isManagementMode, enabled) {
        repeat(2) { withFrameNanos { } }
        val focusIndex = lastFocusedIndex?.takeIf { it in focusRequesters.indices } ?: initialFocusIndex
        if (enabled && focusIndex in focusRequesters.indices) {
            runCatching { focusRequesters[focusIndex].requestFocus() }
        }
    }

    if (totalItems == 0) {
        Text(
            text = stringResource(R.string.profile_selection_empty),
            style = FranklinTheme.typography.body,
            color = colors.onSurfaceVariant
        )
        return
    }

    Row(
        modifier = Modifier.focusRestorer(),
        horizontalArrangement = Arrangement.spacedBy(ProfileItemGap),
        verticalAlignment = Alignment.Top
    ) {
        profiles.forEachIndexed { index, profile ->
            ProfileItem(
                name = profile.name,
                caption = if (profile.isPrimary) stringResource(R.string.profile_primary_label) else null,
                focusRequester = focusRequesters[index],
                enabled = enabled,
                onFocused = {
                    lastFocusedIndex = index
                    onProfileFocused(profile)
                },
                onClick = { onProfileSelected(profile) },
                onLongPress = { onProfileLongPress(profile) },
                badge = if (profilePinEnabled[profile.id] == true) {
                    { FranklinAvatarBadge(icon = FranklinIcons.Lock) }
                } else {
                    null
                }
            ) {
                ProfileAvatarCircle(
                    name = profile.name,
                    colorHex = profile.avatarColorHex,
                    size = ProfileAvatarSize,
                    avatarImageUrl = profile.avatarUrl?.takeIf { it.isNotBlank() }
                        ?: profile.avatarId?.let(avatarImageUrlsById::get)
                )
            }
        }
        if (canAddProfile) {
            ProfileItem(
                name = stringResource(R.string.profile_add_new),
                caption = null,
                focusRequester = focusRequesters[profiles.size],
                enabled = enabled,
                onFocused = {
                    lastFocusedIndex = profiles.size
                    onProfileFocused(null)
                },
                onClick = onAddProfileClick,
                onLongPress = null
            ) {
                Box(
                    modifier = Modifier
                        .size(ProfileAvatarSize)
                        .background(colors.surfaceContainerHigh),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = FranklinIcons.Plus,
                        contentDescription = null,
                        modifier = Modifier.size(28.dp),
                        tint = colors.onSurfaceVariant
                    )
                }
            }
        }
    }
}

/** One profile (or Add profile): avatar with the ring of focus fill, name and caption under it. */
@Composable
private fun ProfileItem(
    name: String,
    caption: String?,
    focusRequester: FocusRequester,
    enabled: Boolean,
    onFocused: () -> Unit,
    onClick: () -> Unit,
    onLongPress: (() -> Unit)?,
    badge: (@Composable () -> Unit)? = null,
    avatar: @Composable () -> Unit
) {
    val colors = FranklinTheme.colors
    val typography = FranklinTheme.typography
    FranklinAvatarButton(
        onClick = onClick,
        onLongClick = onLongPress,
        size = ProfileAvatarSlot,
        enabled = enabled,
        badge = badge,
        modifier = Modifier
            .width(ProfileItemWidth)
            .focusRequester(focusRequester)
            .focusProperties { canFocus = enabled }
            .onFocusChanged { if (it.isFocused) onFocused() }
            .onPreviewKeyEvent { event ->
                // MENU opens the options straight away, like holding OK.
                val native = event.nativeKeyEvent
                if (onLongPress != null && enabled && native.keyCode == AndroidKeyEvent.KEYCODE_MENU) {
                    if (native.action == AndroidKeyEvent.ACTION_DOWN && native.repeatCount == 0) onLongPress()
                    true
                } else {
                    false
                }
            },
        label = { focused ->
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = name,
                    style = if (focused) typography.rowTitleFocused else typography.rowTitle,
                    color = if (focused) colors.onSurface else colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (caption != null) {
                    Text(text = caption, style = typography.caption, color = colors.onSurfaceMuted)
                }
            }
        }
    ) {
        avatar()
    }
}

private data class ProfileOption(
    val title: String,
    val icon: ImageVector,
    val destructive: Boolean = false,
    val onClick: () -> Unit
)

/** Options for one profile (Paper `Profiles · Manage`): a bottom sheet of grouped rows. */
@Composable
private fun ProfileOptionsSheet(
    profile: UserProfile,
    subtitle: String?,
    options: List<ProfileOption>,
    onDismiss: () -> Unit
) {
    val colors = FranklinTheme.colors
    val firstRowFocus = remember(profile.id) { FocusRequester() }
    RequestInitialFocus(firstRowFocus, profile.id)
    FranklinBottomSheet(title = profile.name, subtitle = subtitle, onDismiss = onDismiss) {
        Column(
            modifier = Modifier.ignoreSelectKeyUpWithoutDown(),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            options.forEachIndexed { index, option ->
                FranklinSettingRow(
                    title = option.title,
                    position = FranklinShapes.groupPosition(index, options.size),
                    onClick = {
                        onDismiss()
                        option.onClick()
                    },
                    modifier = if (index == 0) Modifier.focusRequester(firstRowFocus) else Modifier,
                    leadingContent = { focused ->
                        Icon(
                            imageVector = option.icon,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = when {
                                focused -> colors.onPrimary
                                option.destructive -> colors.error
                                else -> colors.onSurfaceVariant
                            }
                        )
                    }
                )
            }
        }
    }
}

/**
 * The sheet opens while OK (or MENU) is still held on a profile: the release that follows must
 * not press the row that just took focus. Swallows select/MENU key events here until a fresh
 * press starts inside the sheet.
 */
private fun Modifier.ignoreSelectKeyUpWithoutDown(): Modifier = composed {
    val sawPress = remember { booleanArrayOf(false) }
    onPreviewKeyEvent { event ->
        val native = event.nativeKeyEvent
        val isSelectOrMenu = native.keyCode == AndroidKeyEvent.KEYCODE_DPAD_CENTER ||
            native.keyCode == AndroidKeyEvent.KEYCODE_ENTER ||
            native.keyCode == AndroidKeyEvent.KEYCODE_NUMPAD_ENTER ||
            native.keyCode == AndroidKeyEvent.KEYCODE_MENU
        if (!isSelectOrMenu || sawPress[0]) return@onPreviewKeyEvent false
        if (native.action == AndroidKeyEvent.ACTION_DOWN && native.repeatCount == 0) {
            sawPress[0] = true
            false
        } else {
            true
        }
    }
}

@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.nuvio.tv.ui.screens.settings

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.jio.franklin.ui.components.FranklinBarButton
import com.jio.franklin.ui.components.FranklinBarChip
import com.jio.franklin.ui.components.FranklinNavPill
import com.jio.franklin.ui.components.FranklinNavPillItem
import com.jio.franklin.ui.components.FranklinButtonGroup
import com.jio.franklin.ui.components.FranklinButtonSize
import com.jio.franklin.ui.components.FranklinConnectedButton
import com.jio.franklin.ui.theme.FranklinShapes
import com.jio.franklin.ui.icons.FranklinHugeIcons
import com.jio.franklin.ui.icons.FranklinSettingsIcons
import com.jio.franklin.ui.motion.FranklinMotion
import com.jio.franklin.ui.theme.FranklinLayout
import com.jio.franklin.ui.theme.FranklinTheme
import com.nuvio.tv.BuildConfig
import com.nuvio.tv.R
import com.nuvio.tv.core.build.AppFeaturePolicy
import com.nuvio.tv.domain.model.ExperienceMode
import com.nuvio.tv.domain.model.UserProfile
import com.nuvio.tv.ui.screens.party.PartySettingsContent
import com.nuvio.tv.ui.screens.party.PartyViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.map

private enum class IntegrationSettingsSection {
    Hub,
    Debrid,
    Usenet,
    Tmdb,
    MdbList,
    AnimeSkip
}

/**
 * How long a tab has to keep focus before its page opens. Moving along a tab row quickly passes
 * over pages without building each one (Android TV tabs guide: content follows the focused tab).
 */
private const val SETTINGS_TAB_SELECT_DELAY_MS = 140L

private sealed interface ExperienceModeLoadState {
    data object Loading : ExperienceModeLoadState
    data class Loaded(val mode: ExperienceMode?) : ExperienceModeLoadState
}

@Composable
private fun settingsTabItem(tab: SettingsTab): FranklinNavPillItem = when (tab) {
    SettingsTab.ACCOUNT -> FranklinNavPillItem(stringResource(R.string.settings_tab_account), FranklinSettingsIcons.Account)
    SettingsTab.DISPLAY -> FranklinNavPillItem(stringResource(R.string.settings_tab_display), FranklinSettingsIcons.Display)
    SettingsTab.PLAYBACK -> FranklinNavPillItem(stringResource(R.string.settings_tab_playback), FranklinHugeIcons.Play)
    SettingsTab.LIVE_TV -> FranklinNavPillItem(stringResource(R.string.settings_tab_live_tv), FranklinHugeIcons.LiveTv)
    SettingsTab.SOURCES -> FranklinNavPillItem(stringResource(R.string.settings_tab_sources), FranklinSettingsIcons.Sources)
    SettingsTab.SYSTEM -> FranklinNavPillItem(stringResource(R.string.settings_tab_system), FranklinHugeIcons.Settings)
}

@Composable
private fun settingsSectionTitle(category: SettingsCategory): String = when (category) {
    SettingsCategory.ACCOUNT -> stringResource(R.string.settings_account)
    SettingsCategory.PROFILES -> stringResource(R.string.settings_profiles)
    SettingsCategory.SHARING -> stringResource(R.string.settings_section_sync)
    SettingsCategory.WATCH_PARTY -> stringResource(R.string.party_title)
    SettingsCategory.APPEARANCE -> stringResource(R.string.appearance_title)
    SettingsCategory.LAYOUT -> stringResource(R.string.settings_layout)
    SettingsCategory.SIDE_MENU -> stringResource(R.string.settings_section_pages)
    SettingsCategory.PLAYBACK -> stringResource(R.string.playback_tab_player)
    SettingsCategory.PLAYBACK_STREAMS -> stringResource(R.string.playback_tab_streams)
    SettingsCategory.PLAYBACK_AUDIO -> stringResource(R.string.playback_tab_audio_subtitles)
    SettingsCategory.PLAYBACK_VIDEO -> stringResource(R.string.playback_tab_video)
    SettingsCategory.PLAYBACK_NETWORK -> stringResource(R.string.playback_tab_network)
    SettingsCategory.LIVE_TV -> stringResource(R.string.iptv_settings_live_tv)
    SettingsCategory.ON_DEMAND -> stringResource(R.string.iptv_settings_on_demand)
    SettingsCategory.SPORTS -> stringResource(R.string.settings_section_sports)
    SettingsCategory.CALENDAR -> stringResource(R.string.settings_section_calendar)
    SettingsCategory.CONTENT_DISCOVERY -> stringResource(R.string.settings_section_content_discovery)
    SettingsCategory.INTEGRATION -> stringResource(R.string.settings_integration)
    SettingsCategory.TRACKING -> stringResource(R.string.settings_tracking_title)
    SettingsCategory.REMOTE_BUTTONS -> stringResource(R.string.remote_buttons_title)
    SettingsCategory.ADVANCED -> stringResource(R.string.settings_advanced)
    SettingsCategory.ABOUT -> stringResource(R.string.about_title)
    SettingsCategory.DEBUG -> stringResource(R.string.settings_debug)
    SettingsCategory.EXPERIENCE -> stringResource(R.string.settings_experience)
    SettingsCategory.VPN -> stringResource(com.nuvio.vpn.android.R.string.vpn_profiles_title)
}

/**
 * The launcher's Settings: a full-screen page with its own top bar (Paper `04 · TV Settings`).
 *
 * - Top bar: "‹ Settings" (the way out), the category tabs in a pill (Account · Display ·
 *   Playback · Live TV · Sources · System) and whose settings these are.
 * - Under it, the sections of the open category in a bar-indicator tab row, then the section.
 * - Focus starts on the open category. Back steps out one level at a time: from a section to its
 *   tab, from the tabs to the category bar, and from the bar out of Settings ([onExit]).
 */
@Composable
fun SettingsScreen(
    onExit: () -> Unit,
    onNavigateToLiveTv: () -> Unit = {},
    onNavigateToAddons: () -> Unit = {},
    onNavigateToPlugins: () -> Unit = {},
    onNavigateToHomeRows: () -> Unit = {},
    onNavigateToAuthQrSignIn: () -> Unit = {},
    onNavigateToManageProfiles: () -> Unit = {},
    onNavigateToLicensesAttributions: () -> Unit = {},
    onNavigateToWatchParty: () -> Unit = {},
    profileViewModel: ProfileSettingsViewModel = hiltViewModel(),
    experienceModeViewModel: ExperienceModeSettingsViewModel = hiltViewModel(),
    partyViewModel: PartyViewModel = hiltViewModel()
) {
    val isPrimaryProfileActive by profileViewModel.isPrimaryProfileActive.collectAsStateWithLifecycle()
    val isAddonManagementReadOnly by profileViewModel.isAddonManagementReadOnly.collectAsStateWithLifecycle()
    val activeProfile by profileViewModel.activeProfile.collectAsStateWithLifecycle()
    val isWatchPartyAvailable by partyViewModel.party.available.collectAsStateWithLifecycle()
    val experienceModeState by remember(experienceModeViewModel) {
        experienceModeViewModel.mode.map<ExperienceMode?, ExperienceModeLoadState> {
            ExperienceModeLoadState.Loaded(it)
        }
    }.collectAsStateWithLifecycle(initialValue = ExperienceModeLoadState.Loading)

    // Back leaves Settings even before the page has loaded.
    BackHandler(onBack = onExit)

    val loadedState = experienceModeState as? ExperienceModeLoadState.Loaded
    if (loadedState == null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(FranklinTheme.colors.surface)
        )
        return
    }
    val isEssentialMode = loadedState.mode == ExperienceMode.ESSENTIAL

    val visibleCategories = remember(isPrimaryProfileActive, isEssentialMode, isWatchPartyAvailable) {
        visibleSettingsCategories(
            isPrimaryProfile = isPrimaryProfileActive,
            isEssentialMode = isEssentialMode,
            isDebugBuild = BuildConfig.IS_DEBUG_BUILD,
            isWatchPartyAvailable = isWatchPartyAvailable
        )
    }
    val tabs = remember(visibleCategories) { visibleCategories.visibleTabs() }

    var selectedCategoryName by rememberSaveable { mutableStateOf(visibleCategories.first().name) }
    val selectedCategory = visibleCategories.firstOrNull { it.name == selectedCategoryName }
        ?: visibleCategories.first()
    val selectedTab = selectedCategory.tab
    val sections = remember(visibleCategories, selectedTab) { visibleCategories.sectionsOf(selectedTab) }
    // The section each category was left on, so coming back to a category reopens it.
    val lastSectionByTab = remember { mutableStateMapOf<SettingsTab, SettingsCategory>() }

    // A tab that took focus opens its page once focus has rested on it for a moment.
    var pendingCategory by remember { mutableStateOf<SettingsCategory?>(null) }
    LaunchedEffect(pendingCategory) {
        val target = pendingCategory ?: return@LaunchedEffect
        delay(SETTINGS_TAB_SELECT_DELAY_MS)
        selectedCategoryName = target.name
        lastSectionByTab[target.tab] = target
        pendingCategory = null
    }
    val openTab: (SettingsTab) -> Unit = { tab ->
        pendingCategory = lastSectionByTab[tab]?.takeIf { it in visibleCategories }
            ?: visibleCategories.sectionsOf(tab).first()
    }
    val openSection: (SettingsCategory) -> Unit = { section -> pendingCategory = section }

    var integrationSection by remember { mutableStateOf(IntegrationSettingsSection.Hub) }
    var integrationHubReturnSection by remember { mutableStateOf(IntegrationSettingsSection.Hub) }
    LaunchedEffect(selectedCategory) {
        if (selectedCategory != SettingsCategory.INTEGRATION) {
            integrationSection = IntegrationSettingsSection.Hub
            integrationHubReturnSection = IntegrationSettingsSection.Hub
        }
    }

    val categoryFocusRequester = remember { FocusRequester() }
    val sectionFocusRequester = remember { FocusRequester() }
    val contentFocusRequesters = remember { SettingsCategory.entries.associateWith { FocusRequester() } }
    val integrationFocusRequesters = remember {
        IntegrationSettingsSection.entries.associateWith { FocusRequester() }
    }
    // Whether the open section may take focus itself: only once the user has stepped down into it
    // (and so again when coming back from a screen it opened), never while moving along the tabs.
    var contentAutofocus by rememberSaveable { mutableStateOf(false) }
    var sectionTabsHaveFocus by remember { mutableStateOf(false) }
    var contentHasFocus by remember { mutableStateOf(false) }
    val showSectionTabs = sections.size > 1

    val focusCategoryBar: () -> Unit = {
        contentAutofocus = false
        runCatching { categoryFocusRequester.requestFocus() }
    }

    // Back from a section or the section tabs goes up to the category bar; Back on the bar leaves
    // Settings (the first BackHandler). Sections with levels of their own (Integrations' pages,
    // Sync's pages) declare their own Back handler later in composition, so they are asked first.
    BackHandler(enabled = contentHasFocus || sectionTabsHaveFocus, onBack = focusCategoryBar)

    // Opening Settings puts focus on the open category, unless the user is coming back from a
    // screen a section opened, where the section takes it back.
    LaunchedEffect(Unit) {
        if (contentAutofocus) return@LaunchedEffect
        repeat(10) {
            if (runCatching { categoryFocusRequester.requestFocus() }.getOrDefault(false)) return@LaunchedEffect
            withFrameNanos { }
        }
    }

    // The Sports page asked for its setup: Live TV › Sports (which opens Teams and leagues).
    val sportsLaunch by com.nuvio.tv.livetv.sports.SportsLaunch.openFollowSettings.collectAsStateWithLifecycle()
    LaunchedEffect(sportsLaunch) {
        if (sportsLaunch && SettingsCategory.SPORTS in visibleCategories) {
            contentAutofocus = true
            selectedCategoryName = SettingsCategory.SPORTS.name
            lastSectionByTab[SettingsCategory.SPORTS.tab] = SettingsCategory.SPORTS
        }
    }

    val sharingLaunch by com.nuvio.tv.settings.sharing.SharingLaunch.pending.collectAsStateWithLifecycle()
    LaunchedEffect(sharingLaunch) {
        if (sharingLaunch != null && SettingsCategory.SHARING in visibleCategories) {
            contentAutofocus = true
            selectedCategoryName = SettingsCategory.SHARING.name
            lastSectionByTab[SettingsTab.ACCOUNT] = SettingsCategory.SHARING
        }
    }

    // D-pad Down from a tab row steps into the page, which may then put focus on its first option.
    val stepIntoContent = Modifier.onPreviewKeyEvent { event ->
        if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionDown) {
            pendingCategory?.let { target ->
                selectedCategoryName = target.name
                lastSectionByTab[target.tab] = target
                pendingCategory = null
            }
            if (!showSectionTabs || sectionTabsHaveFocus) contentAutofocus = true
        }
        false
    }

    // A page can put one control at the end of the section tabs row (Teams and leagues' search).
    val sectionAccessory = remember { SettingsSectionAccessory() }
    androidx.compose.runtime.CompositionLocalProvider(LocalSettingsSectionAccessory provides sectionAccessory) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(FranklinTheme.colors.surface)
            // No bottom margin: the pages' lists run to the screen's edge under a fade and keep
            // their own bottom padding (SettingsListBottomPadding) for the end of the list.
            .padding(
                start = FranklinLayout.ScreenMarginHorizontal,
                end = FranklinLayout.ScreenMarginHorizontal,
                top = FranklinLayout.ScreenMarginTop
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(FranklinLayout.TopBarHeight),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FranklinBarButton(
                text = stringResource(R.string.nav_settings),
                leadingIcon = FranklinSettingsIcons.Back,
                onClick = onExit
            )
            Spacer(modifier = Modifier.width(FranklinLayout.TileGap))
            FranklinNavPill(
                items = tabs.map { settingsTabItem(it) },
                selectedIndex = tabs.indexOf(selectedTab),
                onSelect = { index -> tabs.getOrNull(index)?.let(openTab) },
                selectedItemFocusRequester = categoryFocusRequester,
                modifier = Modifier
                    .weight(1f, fill = false)
                    .onFocusChanged { if (it.hasFocus) contentAutofocus = false }
                    .then(stepIntoContent)
            )
            Spacer(modifier = Modifier.weight(1f))
            activeProfile?.let { profile ->
                Spacer(modifier = Modifier.width(FranklinLayout.TileGap))
                SettingsProfileScope(profile)
            }
        }

        Spacer(modifier = Modifier.height(FranklinLayout.TopBarGap))

        val accessory = sectionAccessory.content
        if (showSectionTabs || accessory != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(FranklinLayout.TileGap)
            ) {
                if (showSectionTabs) {
                    SettingsSectionTabs(
                        titles = sections.map { settingsSectionTitle(it) },
                        selectedIndex = sections.indexOf(selectedCategory).coerceAtLeast(0),
                        onSelect = { index -> sections.getOrNull(index)?.let(openSection) },
                        selectedFocusRequester = sectionFocusRequester,
                        modifier = Modifier
                            .onFocusChanged { state ->
                                sectionTabsHaveFocus = state.hasFocus
                                if (state.hasFocus) contentAutofocus = false
                            }
                            .then(stepIntoContent)
                    )
                }
                if (accessory != null) {
                    Box(Modifier.weight(1f)) { accessory() }
                }
            }
            Spacer(modifier = Modifier.height(FranklinLayout.TopBarGap))
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .onFocusChanged { state ->
                    contentHasFocus = state.hasFocus
                    if (state.hasFocus) contentAutofocus = true
                }
        ) {
            AnimatedContent(
                targetState = selectedCategory,
                modifier = Modifier.fillMaxSize(),
                transitionSpec = {
                    // The page slides the way focus moved along the tabs.
                    val forward = targetState.ordinal >= initialState.ordinal
                    (slideInHorizontally(FranklinMotion.defaultSpatial()) { width -> if (forward) width / 8 else -width / 8 } +
                        fadeIn(FranklinMotion.defaultEffects()))
                        .togetherWith(
                            slideOutHorizontally(FranklinMotion.fastSpatial()) { width -> if (forward) -width / 8 else width / 8 } +
                                fadeOut(FranklinMotion.fastEffects())
                        )
                },
                label = "settingsSection"
            ) { category ->
                SettingsDetailPane(
                    selectedCategory = category,
                    isEssentialMode = isEssentialMode,
                    initialFocusRequester = contentFocusRequesters.getValue(category).takeIf { contentAutofocus },
                    sharingFocusRequester = contentFocusRequesters.getValue(SettingsCategory.SHARING),
                    contentAutofocus = contentAutofocus,
                    experienceModeViewModel = experienceModeViewModel,
                    integrationSection = integrationSection,
                    onSelectIntegrationSection = { section ->
                        if (section != IntegrationSettingsSection.Hub) {
                            integrationHubReturnSection = section
                        }
                        integrationSection = section
                    },
                    integrationHubReturnSection = integrationHubReturnSection,
                    integrationFocusRequesters = integrationFocusRequesters,
                    onSharingBack = focusCategoryBar,
                    onNavigateToManageProfiles = onNavigateToManageProfiles,
                    onNavigateToAddons = onNavigateToAddons,
                    onNavigateToPlugins = onNavigateToPlugins,
                    onNavigateToHomeRows = onNavigateToHomeRows,
                    isAddonManagementReadOnly = isAddonManagementReadOnly,
                    onNavigateToAuthQrSignIn = onNavigateToAuthQrSignIn,
                    onNavigateToLicensesAttributions = onNavigateToLicensesAttributions,
                    onNavigateToWatchParty = onNavigateToWatchParty,
                )
            }
        }
    }
    }
}

/** One control a page shows at the end of the section tabs row, set while the page is open. */
internal class SettingsSectionAccessory {
    var content by mutableStateOf<(@Composable () -> Unit)?>(null)
}

internal val LocalSettingsSectionAccessory =
    androidx.compose.runtime.staticCompositionLocalOf<SettingsSectionAccessory?> { null }

/**
 * The sections of the open category: a compact connected button group (Paper "Sections · Button
 * Group (compact)"). A section opens when it takes focus; entering the row lands on the open one.
 */
@Composable
private fun SettingsSectionTabs(
    titles: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    selectedFocusRequester: FocusRequester,
    modifier: Modifier = Modifier
) {
    FranklinButtonGroup(
        modifier = modifier.focusProperties { onEnter = { selectedFocusRequester.requestFocus() } }
    ) {
        titles.forEachIndexed { index, title ->
            val selected = index == selectedIndex
            FranklinConnectedButton(
                text = title,
                position = FranklinShapes.groupPosition(index, titles.size),
                onClick = { onSelect(index) },
                selected = selected,
                size = FranklinButtonSize.Compact,
                modifier = Modifier
                    .then(if (selected) Modifier.focusRequester(selectedFocusRequester) else Modifier)
                    .onFocusChanged { if (it.isFocused && !selected) onSelect(index) }
                    .semantics { role = Role.Tab }
            )
        }
    }
}

/** "Settings for <profile>": settings belong to the profile that is on. */
@Composable
private fun SettingsProfileScope(profile: UserProfile) {
    val colors = FranklinTheme.colors
    val avatarColor = remember(profile.avatarColorHex) {
        runCatching { Color(android.graphics.Color.parseColor(profile.avatarColorHex)) }
            .getOrDefault(colors.surfaceContainerHighest)
    }
    FranklinBarChip {
        Box(
            modifier = Modifier
                .size(24.dp)
                .clip(CircleShape)
                .background(avatarColor),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = profile.name.take(1).uppercase(),
                style = FranklinTheme.typography.caption,
                color = colors.primary
            )
        }
        Text(
            text = stringResource(R.string.settings_scope_profile, profile.name),
            style = FranklinTheme.typography.caption,
            color = colors.onSurfaceVariant,
            maxLines = 1
        )
    }
}

@Composable
private fun SettingsDetailPane(
    selectedCategory: SettingsCategory,
    isEssentialMode: Boolean,
    initialFocusRequester: FocusRequester?,
    sharingFocusRequester: FocusRequester,
    contentAutofocus: Boolean,
    experienceModeViewModel: ExperienceModeSettingsViewModel,
    integrationSection: IntegrationSettingsSection,
    onSelectIntegrationSection: (IntegrationSettingsSection) -> Unit,
    integrationHubReturnSection: IntegrationSettingsSection,
    integrationFocusRequesters: Map<IntegrationSettingsSection, FocusRequester>,
    onSharingBack: () -> Unit,
    onNavigateToManageProfiles: () -> Unit,
    onNavigateToAddons: () -> Unit,
    onNavigateToPlugins: () -> Unit,
    onNavigateToHomeRows: () -> Unit,
    isAddonManagementReadOnly: Boolean,
    onNavigateToAuthQrSignIn: () -> Unit,
    onNavigateToLicensesAttributions: () -> Unit,
    onNavigateToWatchParty: () -> Unit,
) {
    when (selectedCategory) {
        SettingsCategory.VPN -> VpnSettingsContent(initialFocusRequester = initialFocusRequester)
        SettingsCategory.EXPERIENCE -> EssentialAdvancedSettingsContent(
            experienceModeViewModel = experienceModeViewModel,
            initialFocusRequester = initialFocusRequester
        )
        SettingsCategory.SHARING -> SharingSettingsContent(
            onBack = onSharingBack,
            initialFocusRequester = sharingFocusRequester,
            allowDetailAutofocus = contentAutofocus
        )
        SettingsCategory.PROFILES -> ProfileSettingsContent(
            onManageProfiles = onNavigateToManageProfiles,
            initialFocusRequester = initialFocusRequester
        )
        SettingsCategory.WATCH_PARTY -> PartySettingsContent(
            onOpen = onNavigateToWatchParty,
            initialFocusRequester = initialFocusRequester
        )
        SettingsCategory.APPEARANCE -> ThemeSettingsContent(initialFocusRequester = initialFocusRequester)
        SettingsCategory.LAYOUT -> LayoutSettingsContent(
            initialFocusRequester = initialFocusRequester,
            essentialMode = isEssentialMode
        )
        SettingsCategory.PLAYBACK -> if (isEssentialMode) {
            EssentialPlaybackSettingsContent(initialFocusRequester = initialFocusRequester)
        } else {
            PlaybackSettingsContent(initialFocusRequester = initialFocusRequester, page = PlaybackPage.PLAYER)
        }
        SettingsCategory.PLAYBACK_STREAMS -> PlaybackSettingsContent(initialFocusRequester = initialFocusRequester, page = PlaybackPage.STREAMS)
        SettingsCategory.PLAYBACK_AUDIO -> PlaybackSettingsContent(initialFocusRequester = initialFocusRequester, page = PlaybackPage.AUDIO_SUBTITLES)
        SettingsCategory.PLAYBACK_VIDEO -> PlaybackSettingsContent(initialFocusRequester = initialFocusRequester, page = PlaybackPage.VIDEO)
        SettingsCategory.PLAYBACK_NETWORK -> PlaybackSettingsContent(initialFocusRequester = initialFocusRequester, page = PlaybackPage.NETWORK)
        SettingsCategory.ADVANCED -> if (isEssentialMode) {
            EssentialAdvancedSettingsContent(
                experienceModeViewModel = experienceModeViewModel,
                initialFocusRequester = initialFocusRequester
            )
        } else {
            AdvancedSettingsContent(
                initialFocusRequester = initialFocusRequester,
                experienceModeViewModel = experienceModeViewModel
            )
        }
        SettingsCategory.INTEGRATION -> IntegrationSettingsContent(
            selectedSection = integrationSection,
            onSelectSection = onSelectIntegrationSection,
            hubReturnSection = integrationHubReturnSection,
            initialFocusRequester = initialFocusRequester,
            focusRequesters = integrationFocusRequesters,
            autoFocusEnabled = contentAutofocus
        )
        SettingsCategory.ABOUT -> AboutSettingsContent(
            onNavigateToLicensesAttributions = onNavigateToLicensesAttributions,
            initialFocusRequester = initialFocusRequester
        )
        SettingsCategory.CONTENT_DISCOVERY -> ContentDiscoverySettingsContent(
            onNavigateToAddons = onNavigateToAddons,
            onNavigateToPlugins = onNavigateToPlugins,
            onNavigateToHomeRows = onNavigateToHomeRows,
            showPlugins = AppFeaturePolicy.pluginsEnabled && !isEssentialMode,
            showHomeRows = !isEssentialMode && !isAddonManagementReadOnly,
            initialFocusRequester = initialFocusRequester
        )
        SettingsCategory.ACCOUNT -> AccountSettingsInline(
            onNavigateToAuthQrSignIn = onNavigateToAuthQrSignIn,
            initialFocusRequester = initialFocusRequester
        )
        SettingsCategory.TRACKING -> TrackingSettingsContent(initialFocusRequester = initialFocusRequester)
        SettingsCategory.DEBUG -> DebugSettingsContent()
        SettingsCategory.LIVE_TV -> LiveTvSettingsContent(
            page = LiveTvPage.HUB,
            onOpenSharing = {
                com.nuvio.tv.settings.sharing.SharingLaunch.pending.value =
                    com.nuvio.tv.settings.sharing.SharingLaunch.Mode.SYNC
            },
            initialFocusRequester = initialFocusRequester
        )
        SettingsCategory.ON_DEMAND -> LiveTvSettingsContent(
            page = LiveTvPage.ON_DEMAND,
            initialFocusRequester = initialFocusRequester
        )
        SettingsCategory.SIDE_MENU -> SideMenuSettingsContent(initialFocusRequester = initialFocusRequester)
        SettingsCategory.CALENDAR -> CalendarSettingsContent(initialFocusRequester = initialFocusRequester)
        SettingsCategory.REMOTE_BUTTONS -> com.nuvio.tv.remote.ui.RemoteButtonsSettingsContent(
            initialFocusRequester = initialFocusRequester
        )
        SettingsCategory.SPORTS -> SportsSettingsContent(initialFocusRequester = initialFocusRequester)
    }
}

@Composable
private fun EssentialAdvancedSettingsContent(
    experienceModeViewModel: ExperienceModeSettingsViewModel,
    initialFocusRequester: FocusRequester?
) {
    var showConfirmation by remember { mutableStateOf(false) }

    LaunchedEffect(initialFocusRequester) {
        initialFocusRequester?.let { runCatching { it.requestFocus() } }
    }

    SettingsGroupCard(
        modifier = Modifier.fillMaxWidth(),
        subtitle = stringResource(R.string.experience_mode_switch_to_advanced_header_subtitle)
    ) {
        SettingsActionRow(
            title = stringResource(R.string.experience_mode_switch_to_advanced),
            subtitle = stringResource(R.string.experience_mode_switch_to_advanced_subtitle),
            value = stringResource(R.string.experience_mode_essential),
            onClick = { showConfirmation = true },
            modifier = if (initialFocusRequester != null) Modifier.focusRequester(initialFocusRequester) else Modifier
        )
    }

    if (showConfirmation) {
        ExperienceModeConfirmationDialog(
            targetMode = ExperienceMode.ADVANCED,
            onConfirm = { experienceModeViewModel.setMode(ExperienceMode.ADVANCED) },
            onDismiss = { showConfirmation = false }
        )
    }
}

@Composable
private fun AccountSettingsInline(
    onNavigateToAuthQrSignIn: () -> Unit,
    initialFocusRequester: FocusRequester?
) {
    val accountViewModel: com.nuvio.tv.ui.screens.account.AccountViewModel = hiltViewModel()
    val accountUiState by accountViewModel.uiState.collectAsStateWithLifecycle()

    com.nuvio.tv.ui.screens.account.AccountSettingsContent(
        uiState = accountUiState,
        viewModel = accountViewModel,
        onNavigateToAuthQrSignIn = onNavigateToAuthQrSignIn,
        initialFocusRequester = initialFocusRequester
    )
}

/**
 * Sources › Integrations: the services, in two groups (Paper "Sources › Integrations"). Each opens
 * its own page here; Back returns to the list, on the service that was open.
 */
@Composable
private fun IntegrationSettingsContent(
    selectedSection: IntegrationSettingsSection,
    onSelectSection: (IntegrationSettingsSection) -> Unit,
    hubReturnSection: IntegrationSettingsSection,
    initialFocusRequester: FocusRequester?,
    focusRequesters: Map<IntegrationSettingsSection, FocusRequester>,
    autoFocusEnabled: Boolean
) {
    BackHandler(enabled = selectedSection != IntegrationSettingsSection.Hub) {
        onSelectSection(IntegrationSettingsSection.Hub)
    }
    // The row to land on in the list: the service just left, or the first one.
    val hubEntrySection = hubReturnSection.takeIf { it != IntegrationSettingsSection.Hub }
        ?: IntegrationSettingsSection.Debrid
    val hubEntryFocusRequester = if (hubReturnSection == IntegrationSettingsSection.Hub && initialFocusRequester != null) {
        initialFocusRequester
    } else {
        focusRequesters.getValue(hubEntrySection)
    }

    LaunchedEffect(selectedSection, autoFocusEnabled) {
        if (!autoFocusEnabled) return@LaunchedEffect
        val requester = if (selectedSection == IntegrationSettingsSection.Hub) {
            hubEntryFocusRequester
        } else {
            focusRequesters.getValue(selectedSection)
        }
        repeat(5) {
            if (runCatching { requester.requestFocus() }.getOrDefault(false)) return@LaunchedEffect
            withFrameNanos { }
        }
    }

    @Composable
    fun hubRow(
        section: IntegrationSettingsSection,
        title: String,
        subtitle: String,
        icon: ImageVector? = null,
        rawIcon: Int? = null
    ) {
        SettingsActionRow(
            title = title,
            subtitle = subtitle,
            leadingIcon = icon,
            leadingRawIconRes = rawIcon,
            leadingArtworkSize = 18.dp,
            onClick = { onSelectSection(section) },
            modifier = if (section == hubEntrySection) Modifier.focusRequester(hubEntryFocusRequester) else Modifier
        )
    }

    // Sub-pages (a service's own page) get a back pill in their header, the same as Back.
    androidx.compose.runtime.CompositionLocalProvider(
        LocalSettingsDetailBack provides { onSelectSection(IntegrationSettingsSection.Hub) }.takeIf {
            selectedSection != IntegrationSettingsSection.Hub
        }
    ) {
    when (selectedSection) {
        IntegrationSettingsSection.Hub -> Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(bottom = SettingsListBottomPadding),
            verticalArrangement = Arrangement.spacedBy(FranklinLayout.SectionGap)
        ) {
            SettingsGroupCard(title = stringResource(R.string.settings_integrations_streaming)) {
                hubRow(
                    IntegrationSettingsSection.Debrid,
                    stringResource(R.string.debrid_title),
                    stringResource(R.string.settings_debrid_subtitle),
                    icon = Icons.Rounded.CloudDownload
                )
                hubRow(
                    IntegrationSettingsSection.Usenet,
                    stringResource(R.string.usenet_title),
                    stringResource(R.string.settings_usenet_subtitle),
                    icon = Icons.Rounded.Dns
                )
            }
            SettingsGroupCard(title = stringResource(R.string.settings_integrations_metadata)) {
                hubRow(
                    IntegrationSettingsSection.Tmdb,
                    stringResource(R.string.tmdb_title),
                    stringResource(R.string.settings_tmdb_subtitle),
                    rawIcon = R.raw.mdblist_tmdb
                )
                hubRow(
                    IntegrationSettingsSection.MdbList,
                    stringResource(R.string.mdblist_title),
                    stringResource(R.string.settings_mdblist_subtitle),
                    rawIcon = R.raw.mdblist_logo
                )
                hubRow(
                    IntegrationSettingsSection.AnimeSkip,
                    stringResource(R.string.animeskip_title),
                    stringResource(R.string.settings_animeskip_subtitle),
                    icon = Icons.Rounded.FastForward
                )
            }
        }

        IntegrationSettingsSection.Debrid ->
            DebridSettingsContent(initialFocusRequester = focusRequesters.getValue(IntegrationSettingsSection.Debrid))

        IntegrationSettingsSection.Usenet ->
            UsenetSettingsContent(initialFocusRequester = focusRequesters.getValue(IntegrationSettingsSection.Usenet))

        IntegrationSettingsSection.Tmdb ->
            TmdbSettingsContent(initialFocusRequester = focusRequesters.getValue(IntegrationSettingsSection.Tmdb))

        IntegrationSettingsSection.MdbList ->
            MDBListSettingsContent(initialFocusRequester = focusRequesters.getValue(IntegrationSettingsSection.MdbList))

        IntegrationSettingsSection.AnimeSkip ->
            AnimeSkipSettingsContent(initialFocusRequester = focusRequesters.getValue(IntegrationSettingsSection.AnimeSkip))
    }
    }
}

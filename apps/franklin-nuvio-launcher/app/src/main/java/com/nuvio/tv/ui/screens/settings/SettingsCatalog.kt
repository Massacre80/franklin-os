package com.nuvio.tv.ui.screens.settings

/**
 * The category tabs along the top of Settings (Paper `04 · TV Settings`). Each groups the
 * sections shown in the bar-indicator tab row under it. Order here is the order on screen.
 */
internal enum class SettingsTab {
    ACCOUNT,
    DISPLAY,
    PLAYBACK,
    LIVE_TV,
    SOURCES,
    SYSTEM
}

/** One settings section: a tab in the row under its [tab]. Order here is the order on screen. */
internal enum class SettingsCategory(val tab: SettingsTab) {
    // Account: who is signed in, the profiles, what is shared and synced between them.
    ACCOUNT(SettingsTab.ACCOUNT),
    PROFILES(SettingsTab.ACCOUNT),
    SHARING(SettingsTab.ACCOUNT),
    WATCH_PARTY(SettingsTab.ACCOUNT),

    // Display: how the launcher looks and which pages it has.
    APPEARANCE(SettingsTab.DISPLAY),
    LAYOUT(SettingsTab.DISPLAY),
    SIDE_MENU(SettingsTab.DISPLAY),

    // Playback: one tab per part of watching (Paper `04 · TV Settings`). PLAYBACK is the Player tab.
    PLAYBACK(SettingsTab.PLAYBACK),
    PLAYBACK_STREAMS(SettingsTab.PLAYBACK),
    PLAYBACK_AUDIO(SettingsTab.PLAYBACK),
    PLAYBACK_VIDEO(SettingsTab.PLAYBACK),
    PLAYBACK_NETWORK(SettingsTab.PLAYBACK),

    // Live TV: the guide and the pages built on it.
    LIVE_TV(SettingsTab.LIVE_TV),
    ON_DEMAND(SettingsTab.LIVE_TV),
    SPORTS(SettingsTab.LIVE_TV),
    CALENDAR(SettingsTab.LIVE_TV),

    // Sources: where content, metadata and watch history come from.
    CONTENT_DISCOVERY(SettingsTab.SOURCES),
    INTEGRATION(SettingsTab.SOURCES),
    TRACKING(SettingsTab.SOURCES),

    // System: the remote, the app itself.
    REMOTE_BUTTONS(SettingsTab.SYSTEM),
    ADVANCED(SettingsTab.SYSTEM),
    ABOUT(SettingsTab.SYSTEM),
    DEBUG(SettingsTab.SYSTEM),

    /** Shown in place of [ADVANCED] in essential mode; never a tab of its own. */
    EXPERIENCE(SettingsTab.SYSTEM),

    /** VPN profiles live in the system's network settings on this box, not here. */
    VPN(SettingsTab.SYSTEM)
}

internal fun visibleSettingsCategories(
    isPrimaryProfile: Boolean,
    isEssentialMode: Boolean,
    isDebugBuild: Boolean,
    isWatchPartyAvailable: Boolean = false
): List<SettingsCategory> = SettingsCategory.entries.filter { category ->
    when (category) {
        SettingsCategory.ACCOUNT,
        SettingsCategory.PROFILES -> isPrimaryProfile
        SettingsCategory.WATCH_PARTY -> isWatchPartyAvailable
        SettingsCategory.DEBUG -> isDebugBuild && !isEssentialMode
        // Essential mode has one short Playback page of its own.
        SettingsCategory.PLAYBACK_STREAMS,
        SettingsCategory.PLAYBACK_AUDIO,
        SettingsCategory.PLAYBACK_VIDEO,
        SettingsCategory.PLAYBACK_NETWORK -> !isEssentialMode
        SettingsCategory.EXPERIENCE,
        SettingsCategory.VPN -> false
        else -> true
    }
}

/** The category tabs that have at least one visible section, in order. */
internal fun List<SettingsCategory>.visibleTabs(): List<SettingsTab> =
    SettingsTab.entries.filter { tab -> any { it.tab == tab } }

/** The visible sections of [tab], in order. */
internal fun List<SettingsCategory>.sectionsOf(tab: SettingsTab): List<SettingsCategory> =
    filter { it.tab == tab }

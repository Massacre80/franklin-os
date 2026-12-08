package com.nuvio.tv.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.nuvio.tv.R
import com.nuvio.tv.data.local.AutoSkipSegmentType
import com.nuvio.tv.data.local.PlayerSettings
import com.nuvio.tv.ui.components.P2pConsentDialog

internal object PlaybackSettingsTestTags {
    fun section(section: PlaybackSection): String = "playback_section_${section.name.lowercase()}"
    fun group(key: String): String = "playback_group_$key"
}

/** The section tabs of Settings › Playback (Paper `04 · TV Settings`). */
enum class PlaybackPage { PLAYER, STREAMS, AUDIO_SUBTITLES, VIDEO, NETWORK }

/** One group of a Playback page: its label and its rows. */
private class PlaybackGroup(
    val key: String,
    val title: String?,
    val subtitle: String? = null,
    val content: @Composable ColumnScope.() -> Unit
)

/**
 * The groups of one Playback page ([page]; null: every page, for the standalone screen). Each
 * group is a label over connected rows, the groups a section gap apart; long, rarely changed
 * parts (Up Next, Skip segments, Seek thumbnails, This TV) fold into accordions in their group.
 */
@Composable
internal fun PlaybackSettingsSections(
    playerSettings: PlayerSettings,
    p2p: P2pSettingsUi,
    transparentLetterbox: Boolean,
    zeroDoviLevel5: Boolean,
    releaseDecoderOnBackground: Boolean,
    onUpdate: PlaybackSettingsUpdate,
    onOpenDialog: (PlaybackDialog) -> Unit,
    onMemorySettingChanged: () -> Unit,
    onClearTorrentCache: () -> Unit,
    page: PlaybackPage? = null,
    initialFocusRequester: FocusRequester? = null
) {
    val listState = rememberLazyListState()
    var upNextOpen by rememberSaveable { mutableStateOf(false) }
    var skipOpen by rememberSaveable { mutableStateOf(false) }
    var thumbnailsOpen by rememberSaveable { mutableStateOf(false) }
    var tvSetupOpen by rememberSaveable { mutableStateOf(false) }

    val on = stringResource(R.string.settings_value_on)
    val off = stringResource(R.string.settings_value_off)
    val skipTypes = listOf(
        AutoSkipSegmentType.INTRO,
        AutoSkipSegmentType.RECAP,
        AutoSkipSegmentType.OUTRO,
        AutoSkipSegmentType.MOVIE_CREDITS
    )
    val skipSummary = if (playerSettings.skipIntroEnabled) {
        stringResource(
            R.string.settings_value_n_of_m_on,
            skipTypes.count { it in playerSettings.autoSkipSegmentTypes },
            skipTypes.size
        )
    } else {
        off
    }

    val groups = buildList {
        val pages = page?.let { listOf(it) } ?: PlaybackPage.entries
        for (shown in pages) when (shown) {
            PlaybackPage.PLAYER -> {
                add(PlaybackGroup("player", stringResource(PlaybackSection.PLAYER.title)) {
                    PlaybackPlayerSection(playerSettings, releaseDecoderOnBackground, onUpdate, onOpenDialog)
                })
                add(PlaybackGroup("after_episode", stringResource(R.string.playback_group_after_episode)) {
                    SettingsAccordion(
                        title = stringResource(PlaybackSection.UP_NEXT.title),
                        subtitle = stringResource(PlaybackSection.UP_NEXT.description),
                        summary = if (playerSettings.streamAutoPlayNextEpisodeEnabled) on else off,
                        expanded = upNextOpen,
                        onToggle = { upNextOpen = !upNextOpen },
                        modifier = Modifier.testTag(PlaybackSettingsTestTags.section(PlaybackSection.UP_NEXT))
                    ) {
                        PlaybackUpNextSection(playerSettings, onUpdate, onOpenDialog)
                    }
                    SettingsAccordion(
                        title = stringResource(PlaybackSection.SKIP_SEGMENTS.title),
                        subtitle = stringResource(PlaybackSection.SKIP_SEGMENTS.description),
                        summary = skipSummary,
                        expanded = skipOpen,
                        onToggle = { skipOpen = !skipOpen },
                        modifier = Modifier.testTag(PlaybackSettingsTestTags.section(PlaybackSection.SKIP_SEGMENTS))
                    ) {
                        PlaybackSkipSegmentsSection(playerSettings, onUpdate)
                    }
                })
                add(PlaybackGroup("while_watching", stringResource(R.string.playback_group_while_watching)) {
                    PlaybackPlayerInterfaceSection(playerSettings, onUpdate)
                    SettingsAccordion(
                        title = stringResource(PlaybackSection.SEEK_THUMBNAILS.title),
                        subtitle = stringResource(PlaybackSection.SEEK_THUMBNAILS.description),
                        expanded = thumbnailsOpen,
                        onToggle = { thumbnailsOpen = !thumbnailsOpen },
                        modifier = Modifier.testTag(PlaybackSettingsTestTags.section(PlaybackSection.SEEK_THUMBNAILS))
                    ) {
                        PlaybackSeekThumbnailSection()
                    }
                })
                add(PlaybackGroup("this_tv", stringResource(R.string.playback_group_this_tv)) {
                    // Closed, the check does not run: it starts when the accordion opens.
                    SettingsAccordion(
                        title = stringResource(PlaybackSection.TV_SETUP.title),
                        subtitle = stringResource(PlaybackSection.TV_SETUP.description),
                        expanded = tvSetupOpen,
                        onToggle = { tvSetupOpen = !tvSetupOpen },
                        modifier = Modifier.testTag(PlaybackSettingsTestTags.section(PlaybackSection.TV_SETUP))
                    ) {
                        PlaybackTvSetupSection()
                    }
                })
            }
            PlaybackPage.STREAMS -> {
                add(PlaybackGroup("stream_selection", stringResource(PlaybackSection.STREAM_SELECTION.title)) {
                    PlaybackStreamSelectionSection(playerSettings, onUpdate, onOpenDialog)
                })
                add(PlaybackGroup("p2p", stringResource(PlaybackSection.P2P.title)) {
                    PlaybackP2pSection(p2p, onUpdate, onOpenDialog, onClearTorrentCache)
                })
            }
            PlaybackPage.AUDIO_SUBTITLES -> {
                add(PlaybackGroup(
                    "audio",
                    stringResource(PlaybackSection.AUDIO.title),
                    stringResource(R.string.audio_passthrough_info)
                ) {
                    PlaybackAudioSection(playerSettings, onUpdate, onOpenDialog)
                })
                add(PlaybackGroup("subtitles", stringResource(PlaybackSection.SUBTITLES.title)) {
                    PlaybackSubtitlesSection(playerSettings, onUpdate, onOpenDialog)
                })
            }
            PlaybackPage.VIDEO -> {
                add(PlaybackGroup("video", stringResource(PlaybackSection.VIDEO.title)) {
                    PlaybackVideoSection(playerSettings, transparentLetterbox, zeroDoviLevel5, onUpdate, onOpenDialog)
                })
            }
            PlaybackPage.NETWORK -> {
                add(PlaybackGroup("buffer_network", stringResource(PlaybackSection.BUFFER_NETWORK.title)) {
                    if (playerSettings.usesExoPlayerEngine) {
                        PlaybackBufferNetworkSection(playerSettings, onUpdate, onMemorySettingChanged)
                    } else {
                        SettingsNote(text = stringResource(R.string.playback_network_exo_only))
                    }
                })
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = SettingsListBottomPadding),
            verticalArrangement = Arrangement.spacedBy(com.jio.franklin.ui.theme.FranklinLayout.SectionGap)
        ) {
            items(items = groups, key = { it.key }) { group ->
                SettingsGroupCard(
                    title = group.title,
                    subtitle = group.subtitle,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag(PlaybackSettingsTestTags.group(group.key))
                        // Coming in from the section tabs: the page's first row.
                        .then(
                            if (group === groups.first() && initialFocusRequester != null) {
                                Modifier.focusRequester(initialFocusRequester).focusGroup()
                            } else Modifier
                        )
                ) {
                    group.content(this)
                }
            }
        }
        SettingsVerticalScrollIndicators(state = listState)
    }
}

@Composable
internal fun PlaybackSettingsDialogs(
    dialog: PlaybackDialog?,
    settings: PlayerSettings,
    p2p: P2pSettingsUi,
    installedAddonNames: List<String>,
    enabledPluginNames: List<String>,
    onUpdate: PlaybackSettingsUpdate,
    onDismiss: () -> Unit
) {
    when (dialog) {
        null -> Unit
        PlaybackDialog.PLAYER_PREFERENCE -> PlayerPreferenceDialog(
            currentPreference = settings.playerPreference,
            onPreferenceSelected = { preference ->
                onUpdate { setPlayerPreference(preference) }
                onDismiss()
            },
            onDismiss = onDismiss
        )
        PlaybackDialog.INTERNAL_ENGINE -> InternalPlayerEngineDialog(
            currentEngine = settings.internalPlayerEngine,
            onEngineSelected = { engine ->
                onUpdate { setInternalPlayerEngine(engine) }
                onDismiss()
            },
            onDismiss = onDismiss
        )
        PlaybackDialog.P2P_CONSENT -> P2pConsentDialog(
            onEnableP2p = {
                onUpdate { setP2pEnabled(true) }
                onDismiss()
            },
            onDismiss = onDismiss
        )
        else -> {
            AutoPlaySettingsDialogs(dialog, settings, installedAddonNames, enabledPluginNames, onUpdate, onDismiss)
            AudioSettingsDialogs(dialog, settings, onUpdate, onDismiss)
            SubtitleSettingsDialogs(dialog, settings, onUpdate, onDismiss)
            VideoSettingsDialogs(dialog, settings, onUpdate, onDismiss)
            P2pSettingsDialogs(dialog, p2p, onUpdate, onDismiss)
        }
    }
}

package com.nuvio.tv.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Tune
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.livetv.record.LiveTvNotice
import com.nuvio.tv.livetv.sports.ChannelRegions
import com.nuvio.tv.livetv.sports.SportsCatalog
import com.nuvio.tv.livetv.sports.SportsScoreDelay
import com.nuvio.tv.livetv.sports.SportsSettings
import com.nuvio.tv.livetv.sports.SportsViewModel
import com.jio.franklin.ui.components.FranklinDialog
import com.jio.franklin.ui.components.FranklinSettingRow
import com.jio.franklin.ui.theme.FranklinShapes
import com.jio.franklin.ui.theme.FranklinTheme
import com.nuvio.tv.ui.screens.detail.requestFocusAfterFrames

private val REMIND_TIMES = listOf(0, 5, 10, 15, 30, 60)

private fun remindLabel(m: Int): String = if (m <= 0) "When it starts" else "$m minutes before"

private enum class ChannelCheckMode(val title: String, val shortLabel: String, val description: String) {
    OFF("Off", "Off", "Skip automatic checks."),
    IDLE("Auto when idle", "Idle only", "Check when no stream is open."),
    WHILE_WATCHING(
        "Auto with preview",
        "With preview",
        "Check while live video plays if that IPTV login has a spare connection."
    )
}

/** One channel-check policy and picker for Sports and grouped Live TV stations. */
@Composable
internal fun ChannelChecksSetting(repo: com.nuvio.tv.livetv.sports.SportsRepository) {
    val s by repo.settings.collectAsStateWithLifecycle()
    var open by remember { mutableStateOf(false) }
    val channelCheckMode = when {
        !s.autoCheckChannels -> ChannelCheckMode.OFF
        s.checkChannelsDuringPlayback -> ChannelCheckMode.WHILE_WATCHING
        else -> ChannelCheckMode.IDLE
    }
    SettingsActionRow(
        title = "Channel Checks",
        subtitle = "Checks channel availability, resolution and FPS.",
        value = channelCheckMode.shortLabel,
        leadingIcon = Icons.Default.Tune,
        onClick = { open = true }
    )
    if (open) SettingsSingleChoiceDialog(
        title = "Channel Checks",
        options = ChannelCheckMode.entries.map { SettingsPickerOption(it, it.title, description = it.description) },
        selectedValue = channelCheckMode,
        onOptionSelected = { mode ->
            repo.updateSettings {
                it.copy(
                    autoCheckChannels = mode != ChannelCheckMode.OFF,
                    checkChannelsDuringPlayback = mode == ChannelCheckMode.WHILE_WATCHING
                )
            }
            open = false
        },
        onDismiss = { open = false },
        subtitle = "Checks run on game pages and on grouped stations in the TV guide."
    )
}

/** Sports, in the launcher's settings (next to Live TV). */
@Composable
fun SportsSettingsContent(
    initialFocusRequester: FocusRequester? = null,
    viewModel: SportsViewModel = hiltViewModel()
) {
    val s by viewModel.settings.collectAsStateWithLifecycle()
    val f by viewModel.follows.collectAsStateWithLifecycle()
    var dialog by remember { mutableStateOf<String?>(null) }
    // Teams and leagues: a page of its own inside this section (Back returns to its row). The
    // Sports page asks for it with SportsLaunch.openFollowSettings.
    var teamsPage by rememberSaveable { mutableStateOf(com.nuvio.tv.livetv.sports.SportsLaunch.openFollowSettings.value) }
    LaunchedEffect(Unit) { com.nuvio.tv.livetv.sports.SportsLaunch.openFollowSettings.value = false }
    val teamsRow = remember { FocusRequester() }
    var backToTeamsRow by remember { mutableStateOf(false) }
    if (teamsPage) {
        SportsFollowPage(viewModel = viewModel, onBack = { teamsPage = false; backToTeamsRow = true })
        return
    }
    LaunchedEffect(backToTeamsRow) {
        if (backToTeamsRow) { teamsRow.requestFocusAfterFrames(); backToTeamsRow = false }
    }
    fun update(t: (SportsSettings) -> SportsSettings) = viewModel.repo.updateSettings(t)
    val region = SportsCatalog.regionOf(s)
    val shownCount = SportsCatalog.leagues.count { SportsCatalog.shown(it, s) }
    val links = s.networkChannels.size + s.teamChannels.size + s.leagueChannels.size + s.eventChannels.size
    val fixes = links + s.blocked.size


    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(com.jio.franklin.ui.theme.FranklinLayout.SectionGap)
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxWidth().weight(1f),
            contentPadding = PaddingValues(bottom = SettingsListBottomPadding),
            verticalArrangement = Arrangement.spacedBy(com.jio.franklin.ui.theme.FranklinLayout.SectionGap)
        ) {
            if (!s.showInSidebar) item(key = "off") {
                SettingsGroupCard {
                    SettingsActionRow(
                        title = "Sports Is Turned Off",
                        subtitle = "The Sports page, game reminders and scores on the info bar are off. It's switched on and off in Settings → Menu & Features.",
                        value = "Turn On",
                        onClick = { update { it.copy(showInSidebar = true) } }
                    )
                }
            }
            item(key = "teams") {
                SettingsGroupCard(title = "Your Teams") {
                    val names = (f.teams.map { it.name } + f.pins.mapNotNull { SportsCatalog.league(it)?.name } + f.words.map { "\"$it\"" })
                    SettingsActionRow(
                        title = "Teams and Leagues",
                        subtitle = if (names.isEmpty()) "Nothing yet. Follow teams and leagues to see them on My Sports."
                        else names.take(6).joinToString(", ") + if (names.size > 6) " and ${names.size - 6} more" else "",
                        value = if (names.isEmpty()) null else names.size.toString(),
                        leadingIcon = Icons.Default.Star,
                        onClick = { teamsPage = true },
                        modifier = Modifier.focusRequester(teamsRow)
                            .then(if (initialFocusRequester != null) Modifier.focusRequester(initialFocusRequester) else Modifier)
                    )
                    SettingsActionRow(
                        title = "Arrange My Sports",
                        subtitle = "The order of your teams' and leagues' rows on My Sports",
                        leadingIcon = Icons.Default.Tune,
                        enabled = !f.isEmpty,
                        onClick = { dialog = "arrange" }
                    )
                    SettingsActionRow(
                        title = "Follow a Name",
                        subtitle = "A player, driver or fighter: TV guide shows with it in the title come up on My Sports",
                        value = if (f.words.isEmpty()) null else f.words.size.toString(),
                        leadingIcon = Icons.Default.Add,
                        onClick = { dialog = "word" }
                    )
                    SettingsActionRow(
                        title = "Excluded Guide Titles",
                        subtitle = "Sports listings whose guide title contains one of these are hidden",
                        value = if (f.excludedGuideTitles.isEmpty()) "None" else f.excludedGuideTitles.size.toString(),
                        leadingIcon = Icons.Default.Block,
                        onClick = { dialog = "exclude" }
                    )
                    SettingsActionRow(
                        title = "Your Region",
                        subtitle = "All Events shows your region's leagues, plus anything you follow",
                        value = SportsCatalog.regionName(region) + if (s.region.isBlank()) " (this TV)" else "",
                        leadingIcon = Icons.Default.Public,
                        onClick = { dialog = "region" }
                    )
                }
            }
            item(key = "watching") {
                SettingsGroupCard(title = "Watching") {
                    SettingsToggleRow(
                        "Hide Scores",
                        "For when you're watching on catch-up or later. Games show who's playing and when, but not the score",
                        s.hideScores,
                        { update { it.copy(hideScores = !it.hideScores) } }
                    )
                    if (!s.hideScores) {
                        SettingsActionRow(
                            title = "Score Delay",
                            subtitle = "IPTV runs behind the live game. Scores, game clocks, results and scoring alerts wait this long so they don't show before you see it",
                            value = SportsScoreDelay.label(s.scoreDelaySeconds),
                            leadingIcon = Icons.Default.Timer,
                            onClick = { dialog = "scoreDelay" }
                        )
                    }
                    SettingsToggleRow(
                        "Score on the Info Bar",
                        "Shows the live score on Live TV's info bar while you watch a game",
                        s.scoreOnInfoBar,
                        { update { it.copy(scoreOnInfoBar = !it.scoreOnInfoBar) } }
                    )
                    if (s.scoreOnInfoBar) {
                        SettingsToggleRow(
                            "Game Card on the Info Panel",
                            "Shows the game's card in the top right corner when you press OK while watching. Off: only the small score on the info bar",
                            s.cornerCard,
                            { update { it.copy(cornerCard = !it.cornerCard) } }
                        )
                    }
                    SettingsToggleRow(
                        "Pinned Scoreboards",
                        "Pin up to 3 live games (from the info bar or a game's page) and their scores stay in the top-left corner while you watch. Off: the pin button is hidden",
                        s.pinnedScores,
                        { update { it.copy(pinnedScores = !it.pinnedScores) } }
                    )
                    SettingsToggleRow(
                        "Goal Pop-ups While Watching",
                        "When the game you're watching full screen scores, a card shows the new score and where the team now sits in the live table. OK on it opens the game panel",
                        s.goalPopups,
                        { update { it.copy(goalPopups = !it.goalPopups) } }
                    )
                    SettingsToggleRow(
                        "Video Window in Sports",
                        "Games play in a window on the Sports page while you browse. Off: games open full screen, and the page uses the whole width",
                        s.videoWindow,
                        { update { it.copy(videoWindow = !it.videoWindow) } }
                    )
                    SettingsToggleRow(
                        "Only Games on My Channels",
                        "Leaves out games none of your channels show. Games of teams you follow always show",
                        s.onlyOnMyChannels,
                        { update { it.copy(onlyOnMyChannels = !it.onlyOnMyChannels) } }
                    )
                    SettingsToggleRow(
                        "Best Channel First",
                        "Sorts by resolution, then FPS. With checks on, working feeds come first.",
                        s.bestChannelFirst,
                        { update { it.copy(bestChannelFirst = !it.bestChannelFirst) } }
                    )
                    ChannelChecksSetting(viewModel.repo)
                }
            }
            item(key = "reminders") {
                SettingsGroupCard(title = "Reminders") {
                    SettingsToggleRow(
                        "Remind Me About My Teams",
                        "A message before your teams play, with a button to watch. Games you set a reminder on are always reminded",
                        s.remindMyTeams,
                        { update { it.copy(remindMyTeams = !it.remindMyTeams) } }
                    )
                    SettingsActionRow(
                        title = "How Early",
                        subtitle = "When the reminder comes up",
                        value = remindLabel(s.remindMinutes),
                        leadingIcon = Icons.Default.Notifications,
                        onClick = { dialog = "remind" }
                    )
                    SettingsToggleRow(
                        "Switch to the Game Automatically",
                        "When a reminder goes off, the TV switches to the game a minute before it starts (with 10 seconds to cancel). Only while the launcher is open. Each game's own choice on its page comes first",
                        s.autoSwitch,
                        { update { it.copy(autoSwitch = !it.autoSwitch) } }
                    )
                    SettingsToggleRow(
                        "Scoring Alerts for My Teams",
                        "A small card in the corner when one of your teams scores, and the final score when the game ends, wherever you are in the app",
                        s.scoringAlerts,
                        { update { it.copy(scoringAlerts = !it.scoringAlerts) } }
                    )
                }
            }
            item(key = "channels") {
                SettingsGroupCard(title = "Channels") {
                    // The same Channel Order as Live TV settings (Backups, Quick Channels and game pages).
                    SettingsActionRow(
                        title = stringResource(R.string.iptv_backup_order_title),
                        subtitle = stringResource(R.string.iptv_backup_order_row_subtitle),
                        leadingIcon = Icons.Default.Tune,
                        onClick = { dialog = "channelOrder" }
                    )
                    SettingsActionRow(
                        title = "Find Channels Again",
                        subtitle = "Looks through your channels and guide for today's games now",
                        leadingIcon = Icons.Default.Refresh,
                        onClick = { viewModel.repo.refreshNow(); LiveTvNotice.show("Updating Sports…") }
                    )
                    SettingsActionRow(
                        title = "Channels From",
                        subtitle = "Each game lists only this region's (or language's) channels, with the others one click away. " +
                            "Also on each game's page",
                        value = ChannelRegions.shortName(s.channelRegion),
                        leadingIcon = Icons.Default.Public,
                        onClick = { dialog = "channelRegion" }
                    )
                    SettingsActionRow(
                        title = "Preferred Channel Groups",
                        subtitle = "Channels in these groups go to the top of every game's list (your UK sports channels, say). " +
                            "Without any, channels from your region come first",
                        value = if (s.preferredGroups.isEmpty()) "None" else s.preferredGroups.size.toString(),
                        leadingIcon = Icons.Default.Star,
                        onClick = { dialog = "groups" }
                    )
                    SettingsActionRow(
                        title = "Your Channel Links",
                        subtitle = "Channels you picked with Fix Channel for a network, a team, a league or one game. See them, or remove one",
                        value = if (links == 0) "None" else links.toString(),
                        leadingIcon = Icons.Default.LiveTv,
                        onClick = { dialog = "links" }
                    )
                    SettingsActionRow(
                        title = "Forget My Channel Fixes",
                        subtitle = "All channels you picked (or took off) with Fix Channel, including the ones used for whole networks",
                        value = if (fixes == 0) "None" else fixes.toString(),
                        leadingIcon = Icons.Default.Refresh,
                        enabled = fixes > 0,
                        onClick = { dialog = "clear" }
                    )
                }
            }
            item(key = "replays") {
                SettingsGroupCard(title = "Replays & Highlights") {
                    SettingsToggleRow(
                        "Show Highlights",
                        "A finished game's page lists highlights, recaps and big plays. Off: only replays of the whole game (and condensed games, if they're on)",
                        s.showHighlights,
                        { update { it.copy(showHighlights = !it.showHighlights) } }
                    )
                    SettingsToggleRow(
                        "Show Condensed Games",
                        "A finished game's page lists condensed games: the whole game cut down to the action",
                        s.showCondensed,
                        { update { it.copy(showCondensed = !it.showCondensed) } }
                    )
                }
            }
            item(key = "about") {
                SettingsNote(
                    text = "Scores, schedules, team logos and colors come from ESPN's free public feed. " +
                        "Some event dates come from sporting-events.org, and the wrestling schedule and logos from TheSportsDB. " +
                        "Darts, snooker, rugby and other sports they don't cover are found in your own TV guide.",
                )
            }
        }
    }

    val close: () -> Unit = { dialog = null }
    when (dialog) {
        "channelOrder" -> {
            val live by viewModel.liveSettings.collectAsStateWithLifecycle(initialValue = null)
            val playlists by viewModel.playlists.collectAsStateWithLifecycle(initialValue = null)
            val current = live
            if (current != null && playlists != null) BackupOrderDialog(
                settings = current,
                playlists = playlists.orEmpty(),
                addonNames = { viewModel.repo.liveStreamAddonNames() },
                groupNames = viewModel::groupNames,
                onUpdate = viewModel::updateLiveSettings,
                onDismiss = close
            )
        }

        "region" -> SettingsSingleChoiceDialog(
            title = "Your region",
            options = listOf(SettingsPickerOption("", "Same as this TV (${SportsCatalog.regionName(SportsCatalog.deviceRegion())})")) +
                SportsCatalog.regions.map { SettingsPickerOption(it.first, it.second) },
            selectedValue = s.region,
            onOptionSelected = { v -> update { it.copy(region = v) }; close() },
            onDismiss = close
        )
        "channelRegion" -> SettingsSingleChoiceDialog(
            title = "Channels from",
            options = ChannelRegions.all.map { SettingsPickerOption(it.first, it.second) },
            selectedValue = s.channelRegion,
            onOptionSelected = { v -> update { it.copy(channelRegion = v) }; close() },
            onDismiss = close
        )
        "scoreDelay" -> SettingsSingleChoiceDialog(
            title = "Score Delay",
            options = SportsScoreDelay.CHOICES.map { SettingsPickerOption(it, SportsScoreDelay.label(it)) },
            selectedValue = s.scoreDelaySeconds,
            onOptionSelected = { v -> update { it.copy(scoreDelaySeconds = v) }; close() },
            onDismiss = close
        )
        "remind" -> SettingsSingleChoiceDialog(
            title = "Remind me",
            options = REMIND_TIMES.map { SettingsPickerOption(it, remindLabel(it)) },
            selectedValue = s.remindMinutes,
            onOptionSelected = { v -> update { it.copy(remindMinutes = v) }; close() },
            onDismiss = close
        )
        "arrange" -> SportsArrangeDialog(f, viewModel, onDismiss = close)
        "word" -> SportsTextInputDialog(
            title = "Follow a name",
            subtitle = "A player, driver, fighter or team. TV guide shows with it in the title come up on My Sports.",
            placeholder = "Name",
            confirmLabel = "Follow",
            onDismiss = close,
            onConfirm = { w -> viewModel.repo.addWord(w); close() }
        )
        "exclude" -> SportsExcludedTitlesDialog(
            titles = f.excludedGuideTitles,
            onSave = { previous, title -> viewModel.repo.updateFollows { it.withExcludedGuideTitle(previous, title) } },
            onRemove = { title -> viewModel.repo.updateFollows { it.withoutExcludedGuideTitle(title) } },
            onDismiss = close
        )
        "groups" -> {
            val groups = remember {
                viewModel.repo.channelsForPicker()
                    .filter { it.group.isNotBlank() }
                    .groupingBy { it.group }.eachCount()
                    .entries
                    .sortedWith(
                        compareByDescending<Map.Entry<String, Int>> { it.key.contains("sport", ignoreCase = true) }
                            .thenBy { it.key.lowercase() }
                    )
                    .map { it.key to it.value }
            }
            val options = groups.map { (g, n) -> SettingsPickerOption(g.lowercase().trim(), g, trailing = n.toString()) }
            SettingsMultiChoiceDialog(
                title = "Preferred channel groups",
                subtitle = if (groups.isEmpty()) "No channel groups yet. Add a playlist in Live TV first."
                else "Their channels go to the top of each game's list. Channels you picked with Fix Channel still come first.",
                options = options,
                selectedValues = options.map { it.value }.filter { it in s.preferredGroups },
                onValuesSelected = { picked ->
                    // Groups no longer in the playlists stay chosen.
                    val shown = options.map { it.value }.toSet()
                    update { cur -> cur.copy(preferredGroups = cur.preferredGroups.filterNot { it in shown }.toSet() + picked) }
                    close()
                },
                onDismiss = close
            )
        }
        "links" -> LinksDialog(s, viewModel, onForgetAll = { dialog = "clear" }, onDismiss = close)
        "clear" -> FranklinDialog(
            onDismiss = close,
            title = "Forget your channel fixes?",
            subtitle = "Sports goes back to finding channels by itself. Your teams and settings stay.",
            suppressFirstKeyUp = false
        ) {
            val first = remember { FocusRequester() }
            LaunchedEffect(Unit) { first.requestFocusAfterFrames() }
            SettingsDialogActionRow {
                SettingsDialogActionButton(
                    text = stringResource(R.string.action_cancel),
                    onClick = close,
                    position = FranklinShapes.GroupPosition.First,
                    modifier = Modifier.focusRequester(first)
                )
                SettingsDialogActionButton(
                    text = "Forget Them",
                    onClick = { viewModel.repo.clearFixes(); close() },
                    destructive = true,
                    position = FranklinShapes.GroupPosition.Last
                )
            }
        }
    }
}

/** Your channel links, by kind; OK removes one. */
@Composable
private fun LinksDialog(s: SportsSettings, viewModel: SportsViewModel, onForgetAll: () -> Unit, onDismiss: () -> Unit) {
    val links = remember(s.networkChannels, s.teamChannels, s.leagueChannels, s.eventChannels) { viewModel.repo.channelLinks() }
    val requesters = remember(links) { links.map { FocusRequester() } }
    val forgetAll = remember { FocusRequester() }
    // Where focus goes after a removal (the row that took its place), or -1 on opening.
    var focusAt by remember { mutableStateOf(-1) }
    FranklinDialog(
        onDismiss = onDismiss,
        title = "Your channel links",
        subtitle = if (links.isEmpty()) "No links yet. On a game, hold OK, then Fix Channel, pick the right channel and choose a network or a team to keep using it."
        else "OK removes a link. Its games go back to finding their channel by themselves.",
        width = 560.dp,
        suppressFirstKeyUp = false
    ) {
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 340.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            links.forEachIndexed { i, l ->
                if (i == 0 || links[i - 1].kind != l.kind) item(key = "h:" + l.kind.name) {
                    Text(
                        l.kind.heading,
                        style = FranklinTheme.typography.sectionTitle,
                        color = FranklinTheme.colors.onSurfaceVariant,
                        modifier = Modifier.padding(start = 4.dp, top = if (i == 0) 0.dp else 10.dp, bottom = 4.dp)
                    )
                }
                item(key = l.kind.name + ":" + l.key) {
                    val first = i == 0 || links[i - 1].kind != l.kind
                    val last = i == links.size - 1 || links[i + 1].kind != l.kind
                    FranklinSettingRow(
                        title = l.label,
                        subtitle = l.channelName ?: "Channel no longer in your playlists",
                        position = when {
                            first && last -> FranklinShapes.GroupPosition.Single
                            first -> FranklinShapes.GroupPosition.First
                            last -> FranklinShapes.GroupPosition.Last
                            else -> FranklinShapes.GroupPosition.Middle
                        },
                        showChevron = false,
                        onClick = {
                            viewModel.repo.removeLink(l)
                            LiveTvNotice.show("Removed: ${l.label}")
                            focusAt = i
                        },
                        modifier = Modifier.focusRequester(requesters[i])
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        SettingsDialogActionRow {
            SettingsDialogActionButton(
                text = "Forget All Channel Fixes",
                onClick = onForgetAll,
                destructive = true,
                modifier = Modifier.focusRequester(forgetAll)
            )
        }
    }
    LaunchedEffect(links) {
        val target = when {
            links.isEmpty() -> forgetAll
            focusAt < 0 -> requesters.first()
            else -> requesters[focusAt.coerceAtMost(links.size - 1)]
        }
        target.requestFocusAfterFrames()
    }
}

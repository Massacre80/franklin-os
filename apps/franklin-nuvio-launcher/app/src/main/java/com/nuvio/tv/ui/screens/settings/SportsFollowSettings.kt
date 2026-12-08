@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.nuvio.tv.ui.screens.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.jio.franklin.ui.components.FranklinButtonSize
import com.jio.franklin.ui.components.FranklinConnectedButton
import com.jio.franklin.ui.components.FranklinDialog
import com.jio.franklin.ui.components.FranklinIconButton
import com.jio.franklin.ui.components.FranklinTextField
import com.jio.franklin.ui.components.tvPointerClick
import com.jio.franklin.ui.icons.FranklinHugeIcons
import com.jio.franklin.ui.icons.FranklinIcons
import com.jio.franklin.ui.theme.FranklinShapes
import com.jio.franklin.ui.theme.FranklinTheme
import com.nuvio.tv.livetv.sports.League
import com.nuvio.tv.livetv.sports.LeagueKind
import com.nuvio.tv.livetv.sports.LeagueMark
import com.nuvio.tv.livetv.sports.Sport
import com.nuvio.tv.livetv.sports.SportsCatalog
import com.nuvio.tv.livetv.sports.SportsEventListings
import com.nuvio.tv.livetv.sports.SportsFollows
import com.nuvio.tv.livetv.sports.SportsListingSourceChoices
import com.nuvio.tv.livetv.sports.SportsRows
import com.nuvio.tv.livetv.sports.SportsViewModel
import com.nuvio.tv.livetv.sports.TeamInfo
import com.nuvio.tv.livetv.sports.TeamLogo
import com.nuvio.tv.livetv.sports.teamPickerSearchResults
import com.nuvio.tv.ui.screens.detail.requestFocusAfterFrames
import kotlinx.coroutines.delay

/*
 * Settings › Live TV › Sports › Teams and leagues (Paper "Sports · 04"): what the Sports page
 * follows. Sports down the left (with Following first), the picked sport's leagues across the
 * top, its teams below. OK follows or unfollows. The search field opens the keyboard only when
 * OK is pressed on it.
 */

private const val FOLLOWING = "following"

/** Corner of a row/cell inside a grouped list or grid. */
private val Outer = FranklinShapes.CardRadius
private val Inner = FranklinShapes.GroupInnerCorner

@Composable
internal fun SportsFollowPage(viewModel: SportsViewModel, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val follows by viewModel.follows.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val listingSourceLeagues by viewModel.listingSourceLeagues.collectAsStateWithLifecycle()
    val colors = FranklinTheme.colors
    val sports = remember(settings) { SportsCatalog.sportsOrder(settings) }
    var picked by rememberSaveable {
        mutableStateOf(if (follows.isEmpty) sports.firstOrNull()?.name ?: Sport.FOOTBALL.name else FOLLOWING)
    }
    var query by rememberSaveable { mutableStateOf("") }
    val searching = SportsCatalog.norm(query).trim().length >= 2
    val firstRow = remember { FocusRequester() }
    LaunchedEffect(Unit) { firstRow.requestFocusAfterFrames() }

    fun hasListingChoice(l: League): Boolean = SportsEventListings.hasSourceChoice(l) ||
        (l.guideOnly && l.id in listingSourceLeagues) || l.id in follows.listingSources

    // The search sits at the end of Settings' section tabs row (Paper "Teams and leagues"), so it
    // shares a line with Guide · On Demand · Sports · Calendar. Without that row: in the header.
    val accessory = LocalSettingsSectionAccessory.current
    val search: @Composable () -> Unit = remember { { SportsSearchField(query, onChange = { query = it }) } }
    if (accessory != null) {
        androidx.compose.runtime.DisposableEffect(accessory) {
            accessory.content = search
            onDispose { if (accessory.content === search) accessory.content = null }
        }
    }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
    // Sub-page header: where you came from in a small muted line over the page's headline.
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Column(Modifier.weight(1f).padding(start = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Icon(
                    FranklinIcons.ChevronRight,
                    contentDescription = null,
                    tint = colors.onSurfaceMuted,
                    modifier = Modifier.size(12.dp).rotate(180f)
                )
                Text(text = "Sports", style = FranklinTheme.typography.caption, color = colors.onSurfaceMuted, maxLines = 1)
            }
            Text(
                text = "Teams and leagues",
                style = FranklinTheme.typography.headline,
                color = colors.onSurface,
                maxLines = 1
            )
        }
        if (accessory == null) SportsSearchField(query, onChange = { query = it }, modifier = Modifier.width(320.dp))
    }
    Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Column(Modifier.width(290.dp).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val entries = remember(sports) { listOf<Sport?>(null) + sports }
            LazyColumn(
                Modifier.fillMaxWidth().weight(1f).focusRestorer(firstRow),
                verticalArrangement = Arrangement.spacedBy(3.dp),
                contentPadding = PaddingValues(bottom = 24.dp)
            ) {
                itemsIndexed(entries, key = { _, s -> s?.name ?: FOLLOWING }) { i, s ->
                    val key = s?.name ?: FOLLOWING
                    val count = if (s == null) followCount(follows) else
                        follows.teams.count { SportsCatalog.league(it.leagueId)?.sport == s } +
                            follows.pins.count { SportsCatalog.league(it)?.sport == s }
                    SportsPickRow(
                        title = s?.label ?: "Following",
                        value = when {
                            count == 0 -> null
                            s == null -> count.toString()
                            else -> "$count followed"
                        },
                        selected = picked == key && !searching,
                        shape = FranklinShapes.groupedRow(FranklinShapes.groupPosition(i, entries.size)),
                        onClick = { query = ""; picked = key },
                        onFocused = { if (!searching) picked = key },
                        modifier = if (key == picked || (i == 0 && picked !in entries.map { it?.name ?: FOLLOWING })) Modifier.focusRequester(firstRow) else Modifier
                    )
                }
            }
        }
        Column(Modifier.weight(1f).fillMaxHeight()) {
            when {
                searching -> SearchResultsPane(query, follows, viewModel, onOpenLeague = { l -> query = ""; picked = l.sport.name })
                picked == FOLLOWING -> FollowingPane(follows, viewModel)
                else -> LeaguePane(
                    sport = runCatching { Sport.valueOf(picked) }.getOrDefault(Sport.FOOTBALL),
                    follows = follows,
                    viewModel = viewModel,
                    hasListingChoice = ::hasListingChoice
                )
            }
        }
    }
    }
}

private fun followCount(f: SportsFollows) = f.teams.size + f.pins.size + f.words.size

/** The search field: focus alone never opens the keyboard; OK on it does. */
@Composable
private fun SportsSearchField(query: String, onChange: (String) -> Unit, modifier: Modifier = Modifier) {
    val keyboard = LocalSoftwareKeyboardController.current
    FranklinTextField(
        value = query,
        onValueChange = onChange,
        placeholder = "Team, league or any name",
        leadingIcon = FranklinHugeIcons.Search,
        compact = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search, showKeyboardOnFocus = false),
        keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
        modifier = modifier.onPreviewKeyEvent { e ->
            val ok = e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter
            if (ok && e.type == KeyEventType.KeyUp) keyboard?.show()
            false
        }
    )
}

/** A row or grid cell: grey at rest, the selected one lighter with an outline, white with focus. */
@Composable
private fun SportsPickRow(
    title: String,
    value: String?,
    selected: Boolean,
    shape: Shape,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onFocused: () -> Unit = {},
    height: Dp = 42.dp,
    subtitle: String? = null,
    checked: Boolean = false,
    leading: (@Composable () -> Unit)? = null
) {
    val colors = FranklinTheme.colors
    var focused by remember { mutableStateOf(false) }
    Surface(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = height)
            .onFocusChanged { focused = it.isFocused; if (it.isFocused) onFocused() }
            .tvPointerClick(onClick = onClick),
        shape = ClickableSurfaceDefaults.shape(shape = shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (selected) colors.surfaceContainerHighest else colors.surfaceContainerLow,
            contentColor = colors.onSurface,
            focusedContainerColor = colors.primary,
            focusedContentColor = colors.onPrimary,
            pressedContainerColor = colors.primary,
            pressedContentColor = colors.onPrimary
        ),
        border = ClickableSurfaceDefaults.border(
            border = if (selected) Border(BorderStroke(1.dp, colors.outlineStrong), shape = shape) else Border.None,
            focusedBorder = Border.None
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f)
    ) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = height).padding(start = if (leading != null) 12.dp else 14.dp, end = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            leading?.invoke()
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    style = if (focused || selected) FranklinTheme.typography.rowTitleFocused else FranklinTheme.typography.rowTitle,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                if (subtitle != null) Text(
                    subtitle, style = FranklinTheme.typography.caption,
                    color = if (focused) colors.onPrimary.copy(alpha = 0.74f) else colors.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
            if (value != null) Text(
                value, style = FranklinTheme.typography.caption,
                color = if (focused) colors.onPrimary else colors.onSurfaceVariant, maxLines = 1
            )
            if (checked) Icon(
                FranklinIcons.Check, contentDescription = "Following",
                tint = if (focused) colors.onPrimary else colors.onSurface, modifier = Modifier.size(16.dp)
            )
        }
    }
}

/** Corners of cell [index] in a grid of [count] cells, [cols] across: round only on the grid's outside. */
private fun gridShape(index: Int, count: Int, cols: Int): Shape {
    val rows = (count + cols - 1) / cols
    val r = index / cols
    val c = index % cols
    val lastInRow = c == cols - 1 || index == count - 1
    val bottom = r == rows - 1 || (r == rows - 2 && index + cols >= count)
    return RoundedCornerShape(
        topStart = if (r == 0 && c == 0) Outer else Inner,
        topEnd = if (r == 0 && lastInRow) Outer else Inner,
        bottomEnd = if (bottom && lastInRow) Outer else Inner,
        bottomStart = if (r == rows - 1 && c == 0) Outer else Inner
    )
}

@Composable
private fun TeamCells(
    teams: List<TeamInfo>,
    follows: SportsFollows,
    viewModel: SportsViewModel,
    showLeague: Boolean,
    modifier: Modifier = Modifier
) {
    val first = remember { FocusRequester() }
    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        modifier = modifier.focusRestorer(first),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
        contentPadding = PaddingValues(bottom = 8.dp)
    ) {
        itemsIndexed(teams, key = { _, t -> t.key }) { i, t ->
            SportsPickRow(
                title = t.name,
                value = null,
                subtitle = if (showLeague) SportsCatalog.league(t.leagueId)?.name else null,
                height = if (showLeague) 50.dp else 42.dp,
                selected = false,
                checked = follows.followsTeam(t.leagueId, t.id),
                shape = gridShape(i, teams.size, 2),
                leading = { TeamLogo(t, 22.dp) },
                onClick = { viewModel.repo.toggleTeam(t) },
                modifier = if (i == 0) Modifier.focusRequester(first) else Modifier
            )
        }
    }
}

@Composable
private fun PaneNote(text: String) {
    Text(
        text, style = FranklinTheme.typography.body, color = FranklinTheme.colors.onSurfaceVariant,
        maxLines = 4, modifier = Modifier.padding(start = 4.dp, end = 4.dp, bottom = 10.dp)
    )
}

@Composable
private fun ColumnScope.LeaguePane(
    sport: Sport,
    follows: SportsFollows,
    viewModel: SportsViewModel,
    hasListingChoice: (League) -> Boolean
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val leagues = remember(sport, settings) {
        SportsCatalog.ordered(settings).filter { it.sport == sport }.sortedByDescending { SportsCatalog.shown(it, settings) }
    }
    var leagueId by rememberSaveable(sport) { mutableStateOf(leagues.firstOrNull()?.id) }
    val league = leagues.firstOrNull { it.id == leagueId } ?: leagues.firstOrNull()
    if (league == null) { PaneNote("Nothing to follow in ${sport.label} yet."); return }
    val teams by produceState<List<TeamInfo>?>(null, league.id) {
        value = null
        value = if (league.espnPath != null || league.id.startsWith("tsdb/")) viewModel.teams(league) else emptyList()
    }
    val leagueFirst = remember { FocusRequester() }
    val leagueRow = rememberLazyListState()
    LazyRow(
        state = leagueRow,
        modifier = Modifier.fillMaxWidth().focusRestorer(leagueFirst),
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        itemsIndexed(leagues, key = { _, l -> l.id }) { i, l ->
            FranklinConnectedButton(
                text = l.name,
                position = FranklinShapes.groupPosition(i, leagues.size),
                selected = l.id == league.id,
                trailingText = if (l.id in follows.pins) "★" else null,
                size = FranklinButtonSize.Compact,
                onClick = { leagueId = l.id },
                modifier = if (l.id == league.id) Modifier.focusRequester(leagueFirst) else Modifier
            )
        }
    }
    Spacer(Modifier.height(10.dp))
    val sourceAvailable = hasListingChoice(league)
    when {
        league.guideOnly -> PaneNote(
            "${league.name} comes from your own TV guide: live shows with \"${league.guideWords.firstOrNull() ?: league.name}\" in the title. " +
                "Follow it to see them on My Sports."
        )
        league.kind == LeagueKind.EVENT -> PaneNote(
            "${league.name} is listed by event (each race, card or tournament). Follow it to see every one on My Sports."
        )
        teams == null -> PaneNote("Getting the teams…")
        teams.orEmpty().isEmpty() -> PaneNote("Couldn't get this league's teams. Try again in a little while.")
    }
    val list = teams.orEmpty()
    if (list.isNotEmpty() && !league.guideOnly && league.kind != LeagueKind.EVENT) {
        TeamCells(list.sortedBy { it.name.lowercase() }, follows, viewModel, showLeague = false, modifier = Modifier.weight(1f))
    } else {
        Spacer(Modifier.weight(1f))
    }
    Spacer(Modifier.height(8.dp))
    SettingsGroupCard {
        SettingsToggleRow(
            title = "Every ${league.name} game",
            subtitle = if (league.kind == LeagueKind.EVENT || league.guideOnly) "Its events show on My Sports"
            else "Its own row on My Sports, as well as your teams",
            checked = league.id in follows.pins,
            onToggle = { viewModel.repo.togglePin(league.id) }
        )
        if (leagues.size > 1) {
            val k = leagues.count { it.id in follows.pins }
            SettingsActionRow(
                title = if (k == leagues.size) "Following every ${sport.label} league" else "Follow every ${sport.label} league",
                value = "$k of ${leagues.size}",
                trailingIcon = null,
                onClick = { viewModel.repo.setPins(leagues.map { it.id }, k != leagues.size) }
            )
        }
    }
    if (sourceAvailable) {
        Spacer(Modifier.height(10.dp))
        SportsListingSourceChoices(follows.listingSource(league.id)) { source ->
            viewModel.repo.updateFollows { it.withListingSource(league.id, source) }
        }
    }
}

@Composable
private fun ColumnScope.SearchResultsPane(query: String, follows: SportsFollows, viewModel: SportsViewModel, onOpenLeague: (League) -> Unit) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val q = SportsCatalog.norm(query).trim()
    val leagues = remember(q, settings) {
        SportsCatalog.ordered(settings).filter { l ->
            (listOf(l.name, l.short) + l.guideWords).any { SportsCatalog.norm(it).contains(q) }
        }.sortedWith(compareByDescending<League> { SportsCatalog.norm(it.name).trim().startsWith(q) }
            .thenByDescending { SportsCatalog.shown(it, settings) })
    }
    val teams by produceState<List<TeamInfo>?>(null, q) {
        value = null
        delay(350)
        fun teamLeague(l: League) = l.espnPath != null && l.kind == LeagueKind.TEAMS && !l.national
        val searchIn = (viewModel.repo.activeLeagues().filter(::teamLeague) +
            SportsCatalog.ordered(settings).filter(::teamLeague) +
            SportsCatalog.leagues.filter { it.national }.distinctBy { it.nationalGroup } + SportsCatalog.extra).distinctBy { it.id }
        teamPickerSearchResults(searchIn, q, viewModel::teams).collect { value = it }
    }
    if (leagues.isNotEmpty()) {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            itemsIndexed(leagues, key = { _, l -> "l" + l.id }) { i, l ->
                FranklinConnectedButton(
                    text = l.name,
                    position = FranklinShapes.groupPosition(i, leagues.size),
                    trailingText = if (l.id in follows.pins) "★" else null,
                    size = FranklinButtonSize.Compact,
                    onClick = { onOpenLeague(l) }
                )
            }
        }
        Spacer(Modifier.height(10.dp))
    }
    val found = teams
    when {
        found == null -> PaneNote("Searching teams…")
        found.isEmpty() && leagues.isEmpty() -> {
            // Not a dead end: follow the words, and guide shows that mention them turn up on My Sports.
            val name = query.trim()
            val already = follows.words.any { it.equals(name, ignoreCase = true) }
            PaneNote("\"$name\" isn't in the leagues listed here. Follow it as a name and any show in your TV guide with it in the title shows on My Sports.")
            SettingsGroupCard {
                SettingsActionRow(
                    title = if (already) "Following \"$name\"" else "Follow \"$name\" as a name",
                    trailingIcon = null,
                    onClick = { if (!already) viewModel.repo.addWord(name) }
                )
            }
        }
        found.isEmpty() -> PaneNote("No teams match \"${query.trim()}\".")
        else -> TeamCells(found, follows, viewModel, showLeague = true, modifier = Modifier.weight(1f))
    }
}

/** Everything followed, in one list; OK takes one off. */
@Composable
private fun ColumnScope.FollowingPane(follows: SportsFollows, viewModel: SportsViewModel) {
    class Entry(val key: String, val title: String, val kind: String, val leading: (@Composable () -> Unit)?, val remove: () -> Unit)
    val entries = buildList {
        follows.teams.forEach { t ->
            add(Entry("t" + t.key, t.name, SportsCatalog.league(t.leagueId)?.name ?: "Team",
                { TeamLogo(TeamInfo(t.leagueId, t.teamId, t.name, t.name, t.abbr, null, t.color, null, t.logo), 22.dp) }) {
                viewModel.repo.updateFollows { f -> f.copy(teams = f.teams.filterNot { it.key == t.key }) }
            })
        }
        follows.pins.forEach { id ->
            val l = SportsCatalog.league(id)
            add(Entry("l$id", l?.name ?: id, "Every game", { LeagueMark(l, 20.dp) }) { viewModel.repo.togglePin(id) })
        }
        follows.words.forEach { w -> add(Entry("w$w", "“$w”", "Name in the TV guide", null) { viewModel.repo.removeWord(w) }) }
    }
    if (entries.isEmpty()) {
        PaneNote("Nothing followed yet. Pick a sport on the left, then the teams and leagues you want on the Sports page.")
        return
    }
    PaneNote("OK on one stops following it.")
    val first = remember { FocusRequester() }
    LazyColumn(
        Modifier.fillMaxWidth().weight(1f).focusRestorer(first),
        verticalArrangement = Arrangement.spacedBy(3.dp),
        contentPadding = PaddingValues(bottom = 24.dp)
    ) {
        itemsIndexed(entries, key = { _, e -> e.key }) { i, e ->
            SportsPickRow(
                title = e.title,
                value = null,
                subtitle = e.kind,
                height = 50.dp,
                selected = false,
                checked = true,
                leading = e.leading,
                shape = FranklinShapes.groupedRow(FranklinShapes.groupPosition(i, entries.size)),
                onClick = e.remove,
                modifier = if (i == 0) Modifier.focusRequester(first) else Modifier
            )
        }
    }
}

/**
 * Arrange My Sports: My Sports' rows top to bottom, each with up and down buttons. The highlight
 * stays on the button pressed, so pressing again keeps moving the row.
 */
@Composable
internal fun SportsArrangeDialog(follows: SportsFollows, viewModel: SportsViewModel, onDismiss: () -> Unit) {
    val keys = remember(follows) { SportsRows.rowKeys(follows) }
    val reqs = remember { HashMap<String, FocusRequester>() }
    fun req(k: String) = reqs.getOrPut(k) { FocusRequester() }
    val listState = rememberLazyListState()
    var refocus by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(keys, refocus) {
        val target = refocus ?: return@LaunchedEffect
        val i = keys.indexOf(target.substringAfter('#'))
        if (i >= 0) {
            if (listState.layoutInfo.visibleItemsInfo.none { it.index == i }) runCatching { listState.scrollToItem(i) }
            withFrameNanos { }
            runCatching { req(target).requestFocus() }
        }
        refocus = null
    }
    LaunchedEffect(Unit) { keys.firstOrNull()?.let { req("down#$it").requestFocusAfterFrames() } }
    FranklinDialog(
        onDismiss = onDismiss,
        title = "Arrange My Sports",
        subtitle = "The order of the rows on My Sports. Live & Upcoming always comes first.",
        width = 560.dp,
        suppressFirstKeyUp = false
    ) {
        if (keys.isEmpty()) {
            Text("Follow some teams or leagues first.", style = FranklinTheme.typography.body, color = FranklinTheme.colors.onSurfaceVariant)
        }
        LazyColumn(state = listState, modifier = Modifier.fillMaxWidth().heightIn(max = 340.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            itemsIndexed(keys, key = { _, k -> k }) { i, k ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 46.dp)
                        .background(FranklinTheme.colors.surfaceContainerLow, FranklinShapes.groupedRow(FranklinShapes.groupPosition(i, keys.size)))
                        .padding(start = 16.dp, end = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("${i + 1}", style = FranklinTheme.typography.monoValue, color = FranklinTheme.colors.onSurfaceMuted, modifier = Modifier.width(22.dp))
                    Text(arrangeName(k, follows), style = FranklinTheme.typography.rowTitle, color = FranklinTheme.colors.onSurface,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    FranklinIconButton(
                        icon = FranklinHugeIcons.ChevronDown, contentDescription = "Move up",
                        modifier = Modifier.focusRequester(req("up#$k")).rotate(180f),
                        onClick = { if (i > 0) { refocus = "up#$k"; viewModel.repo.moveRow(k, -1) } }
                    )
                    FranklinIconButton(
                        icon = FranklinHugeIcons.ChevronDown, contentDescription = "Move down",
                        modifier = Modifier.focusRequester(req("down#$k")),
                        onClick = { if (i < keys.size - 1) { refocus = "down#$k"; viewModel.repo.moveRow(k, 1) } }
                    )
                }
            }
        }
    }
}

private fun arrangeName(key: String, follows: SportsFollows): String = when {
    key.startsWith("t:") -> follows.teams.firstOrNull { "t:${it.key}" == key }?.name ?: key
    key.startsWith("l:") -> SportsCatalog.league(key.removePrefix("l:"))?.name ?: key.removePrefix("l:")
    else -> "“" + key.removePrefix("w:") + "”"
}

/** One line of text, in a core-ui dialog: the field opens the keyboard only on OK. */
@Composable
internal fun SportsTextInputDialog(
    title: String,
    subtitle: String?,
    placeholder: String,
    confirmLabel: String,
    initial: String = "",
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var text by rememberSaveable { mutableStateOf(initial) }
    val keyboard = LocalSoftwareKeyboardController.current
    val field = remember { FocusRequester() }
    LaunchedEffect(Unit) { field.requestFocusAfterFrames() }
    FranklinDialog(onDismiss = onDismiss, title = title, subtitle = subtitle, suppressFirstKeyUp = false) {
        FranklinTextField(
            value = text,
            onValueChange = { text = it },
            placeholder = placeholder,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done, showKeyboardOnFocus = false),
            keyboardActions = KeyboardActions(onDone = { keyboard?.hide(); if (text.isNotBlank()) onConfirm(text.trim()) }),
            modifier = Modifier
                .focusRequester(field)
                .onPreviewKeyEvent { e ->
                    val ok = e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter
                    if (ok && e.type == KeyEventType.KeyUp) keyboard?.show()
                    false
                }
        )
        Spacer(Modifier.height(14.dp))
        SettingsDialogActionRow {
            SettingsDialogActionButton(
                text = androidx.compose.ui.res.stringResource(com.nuvio.tv.R.string.action_cancel),
                onClick = onDismiss,
                position = FranklinShapes.GroupPosition.First
            )
            SettingsDialogActionButton(
                text = confirmLabel,
                onClick = { if (text.isNotBlank()) onConfirm(text.trim()) },
                enabled = text.isNotBlank(),
                primary = true,
                position = FranklinShapes.GroupPosition.Last
            )
        }
    }
}

/** Guide titles left out of the Sports page: add, edit or remove one. */
@Composable
internal fun SportsExcludedTitlesDialog(
    titles: List<String>,
    onSave: (String?, String) -> Unit,
    onRemove: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var editing by rememberSaveable { mutableStateOf(false) }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    val title = selected
    when {
        editing -> SportsTextInputDialog(
            title = if (title == null) "Exclude a title" else "Edit excluded title",
            subtitle = "Listings whose guide title contains this are left out.",
            placeholder = "Programme title or phrase",
            confirmLabel = androidx.compose.ui.res.stringResource(com.nuvio.tv.R.string.action_save),
            initial = title.orEmpty(),
            onDismiss = { editing = false },
            onConfirm = { onSave(title, it); selected = null; editing = false }
        )
        title != null -> SettingsSingleChoiceDialog(
            title = title,
            options = listOf(SettingsPickerOption("edit", "Edit"), SettingsPickerOption("remove", "Remove")),
            selectedValue = "edit",
            onOptionSelected = { if (it == "edit") editing = true else { onRemove(title); selected = null } },
            onDismiss = { selected = null }
        )
        else -> SettingsSingleChoiceDialog(
            title = "Excluded guide titles",
            subtitle = "Sports listings whose guide title contains one of these are hidden.",
            options = listOf(SettingsPickerOption<String?>(null, "Add a title…")) + titles.map { SettingsPickerOption<String?>(it, it) },
            selectedValue = null,
            onOptionSelected = { v -> if (v == null) editing = true else selected = v },
            onDismiss = onDismiss
        )
    }
}

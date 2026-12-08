package com.nuvio.tv.livetv.calendar

import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import com.jio.franklin.ui.components.FranklinButtonGroup
import com.jio.franklin.ui.components.FranklinButtonSize
import com.jio.franklin.ui.components.FranklinChip
import com.jio.franklin.ui.components.FranklinConnectedButton
import com.jio.franklin.ui.components.FranklinDropdownOption
import com.jio.franklin.ui.components.FranklinFilterDropdown
import com.jio.franklin.ui.icons.FranklinIcons
import com.jio.franklin.ui.components.FranklinBadge
import com.jio.franklin.ui.components.FranklinBadgeTone
import com.jio.franklin.ui.components.FranklinIconButton
import com.jio.franklin.ui.components.FranklinProgressToast
import com.jio.franklin.ui.components.FranklinRangeStepper
import com.jio.franklin.ui.components.FranklinSettingRow
import com.jio.franklin.ui.icons.FranklinHugeIcons
import com.jio.franklin.ui.theme.FranklinLayout
import com.jio.franklin.ui.theme.FranklinShapes
import com.jio.franklin.ui.theme.FranklinTheme
import com.nuvio.tv.livetv.record.LiveTvNotice
import com.nuvio.tv.livetv.sports.SportsLook
import com.nuvio.tv.livetv.sports.bandColor
import com.nuvio.tv.livetv.ui.LIVE_RED
import com.nuvio.tv.livetv.ui.LiveFocusRow
import com.nuvio.tv.livetv.ui.LiveTag
import com.nuvio.tv.livetv.ui.LiveText
import com.nuvio.tv.livetv.ui.focusedTextColor
import com.nuvio.tv.livetv.ui.formatClock
import com.nuvio.tv.livetv.ui.guideBackdrop
import com.nuvio.tv.ui.theme.NuvioTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

private enum class CalTab { UPCOMING, RECENT, AIRING, FOLLOWING, HIDDEN }
private enum class CalKind { ALL, SHOWS, MOVIES, SPORTS, ON_TV }

/** Launcher grid: content sits 32 dp in from the left and right edges (Paper launcher frame). */
private val EDGE = FranklinLayout.ScreenMarginHorizontal
/** Holding Up/Down in the List view moves one row this often (ms). */
private const val HELD_ROW_MS = 180L
/** Space between the header row's controls (the filter pills' own spacing). */
private val HEADER_GAP = 8.dp
/** The period stepper's label keeps this width, so the pill doesn't jump as it changes. */
private val STEPPER_LABEL_W = 104.dp
/** Space between media tiles in a row or grid, and between agenda rows' cards. */
private val CARD_GAP = 14.dp
/** The agenda's date column. */
private val DATE_COL_W = 64.dp
/** Airing today and Following: posters across. */
private const val POSTER_COLUMNS = 7

/** Called when the card Back returns to (the first one, or today) gets the focus. */
private val LocalAtHome = staticCompositionLocalOf<() -> Unit> { {} }

/** Marks the card Back returns to. */
@Composable
internal fun Modifier.homeMark(): Modifier {
    val mark = LocalAtHome.current
    return this.onFocusChanged { if (it.hasFocus) mark() }
}

/**
 * The card the highlight is on, so coming back to the Calendar (from a game, a show page, the
 * player) puts it back on that card instead of the first one.
 */
private class CardFocus(val requester: (String) -> FocusRequester, val onFocused: (String) -> Unit)
private val LocalCardFocus = staticCompositionLocalOf<CardFocus?> { null }

/** Marks a card (or a day in the month) by [key], so the highlight can come back to it. */
@Composable
internal fun Modifier.cardFocus(key: String): Modifier {
    val cf = LocalCardFocus.current ?: return this
    return this.focusRequester(cf.requester(key)).onFocusChanged { if (it.hasFocus) cf.onFocused(key) }
}

/**
 * Focus can't leave this row ([right]) or column ([down]) that way: at the end of a row, Right
 * stays put instead of jumping to a card in another row (or up to the buttons).
 */
internal fun Modifier.keepFocusIn(right: Boolean = false, down: Boolean = false): Modifier =
    this.focusProperties {
        onExit = {
            val d = requestedFocusDirection
            if ((right && d == FocusDirection.Right) || (down && d == FocusDirection.Down)) cancelFocusChange()
        }
    }.focusGroup()

/** Calendar card keys for a day in the month view. */
internal fun dayKey(day: LocalDate) = "day|$day"

/**
 * The Calendar: your shows' and movies' release dates as rows of big cards by day (or a week,
 * or a month), what's airing today, and the shows you follow. The highlighted entry fills the
 * top, like Nuvio's Home. Live TV comes first: OK on an episode in your guide opens its Live TV
 * options (watch, from the start, record it or every new episode, remind, channel).
 */
@Composable
fun CalendarScreen(
    /** Opens a show's or movie's page (at the episode, when there is one). */
    onOpenDetail: (id: String, type: String, addonBaseUrl: String?, season: Int?, episode: Int?) -> Unit,
    /** Finds sources for an episode that's out. */
    onFindSources: (CalendarEntry) -> Unit,
    /** Live TV is tuned: open it full screen. */
    onOpenLive: () -> Unit,
    /** Opens a game on the Sports page. */
    onOpenGame: (eventId: String) -> Unit = {},
    /** Plays a finished recording (address, title, poster, recording id). */
    onPlayRecording: (url: String, title: String, poster: String?, recordingId: String) -> Unit = { _, _, _, _ -> },
    viewModel: CalendarViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val airing by viewModel.airing.collectAsStateWithLifecycle()
    val follows by viewModel.follows.collectAsStateWithLifecycle()
    val following by viewModel.following.collectAsStateWithLifecycle()
    val hidden by viewModel.hidden.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val use24h by viewModel.use24h.collectAsStateWithLifecycle()
    val now by viewModel.now.collectAsStateWithLifecycle()
    // Anything Live TV changes (recordings, plans, reminders, picks) redraws the badges and menus.
    viewModel.schedules.collectAsStateWithLifecycle().value
    viewModel.channelPicks.collectAsStateWithLifecycle().value
    viewModel.plans.collectAsStateWithLifecycle().value
    viewModel.reminders.collectAsStateWithLifecycle().value
    viewModel.recordings.collectAsStateWithLifecycle().value

    var tab by rememberSaveable { mutableStateOf(CalTab.UPCOMING) }
    var kind by rememberSaveable { mutableStateOf(CalKind.ALL) }
    var airFilter by rememberSaveable { mutableStateOf(AirFilter.ALL) }
    val view = settings.calendarView.takeIf { it == "WEEK" || it == "MONTH" } ?: "LIST"
    val grid = view != "LIST"
    val span = if (view == "WEEK") GridSpan.WEEK else GridSpan.MONTH
    // The grid's selected day (it sets the week or month shown); kept when you leave and come back.
    var gridDay by rememberSaveable { mutableStateOf(LocalDate.now()) }
    // Kept when you leave (a game, a show page) so the same entry is up top when you come back.
    var heroKey by rememberSaveable { mutableStateOf<String?>(null) }
    // The card (or month day) the highlight was last on: coming back puts it there again.
    var lastCard by rememberSaveable { mutableStateOf<String?>(null) }
    val cardRequesters = remember { HashMap<String, FocusRequester>() }
    val focusedCard = remember { arrayOfNulls<String>(1) }
    val cardFocuses = remember {
        CardFocus(
            requester = { k -> cardRequesters.getOrPut(k) { FocusRequester() } },
            onFocused = { k -> lastCard = k; focusedCard[0] = k }
        )
    }
    // The header's dropdown that is open ("kind", "air" or "view"; null: none). One at a time.
    var openDropdown by remember { mutableStateOf<String?>(null) }
    // What the highlight was on when this screen opened (null: a fresh start).
    val restoreKey = remember { lastCard }
    var options by remember { mutableStateOf<CalendarEntry?>(null) }
    var liveCard by remember { mutableStateOf<CalendarEntry?>(null) }
    var followOptions by remember { mutableStateOf<CalendarFollowing?>(null) }
    var picker by remember { mutableStateOf<Pair<CalendarEntry, Boolean>?>(null) }
    var channelFor by remember { mutableStateOf<CalendarEntry?>(null) }
    val firstItem = remember { FocusRequester() }
    val tabFocus = remember { FocusRequester() }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    // Back: deep in the cards, back to the first one (or today); from there, the top bar.
    var resetKey by remember { mutableStateOf(0) }
    var atHome by remember { mutableStateOf(true) }
    var inContent by remember { mutableStateOf(false) }
    // Anything on this page has the highlight (false: it was lost, e.g. its card went away).
    var screenFocused by remember { mutableStateOf(false) }
    // Launcher frame: content starts under the top bar (safe line); picking this tab in the top
    // bar leaves the highlight there, and Down from the top bar lands on the selected tab.
    val safeTop = com.nuvio.tv.LocalLauncherScreenPadding.current.calculateTopPadding()
    val topBarHasFocus by androidx.compose.runtime.rememberUpdatedState(com.nuvio.tv.LocalTopBarHasFocus.current)
    val contentFocus = com.nuvio.tv.LocalContentFocusRequester.current
    // Back in the page first returns it to its start; from there the launcher takes Back up
    // to the top bar.
    BackHandler(enabled = !topBarHasFocus && inContent && !atHome) {
        resetKey++; atHome = true
    }

    LaunchedEffect(tab) { if (tab == CalTab.AIRING) viewModel.loadAiring() }

    val today = LocalDate.now()
    val all = state.entries
    val zone = ZoneId.systemDefault()
    val filtered = if (kind == CalKind.ON_TV) {
        // Live status also reads scheduler and recorder state; keep it fresh on every redraw.
        all.filter { it.guide != null || viewModel.status(it).let { st -> st.waitRecord || st.waitRemind || st.series || st.recordedId != null } }
    } else {
        rememberCalendarKindEntries(all, when (kind) {
            CalKind.SHOWS -> CalendarKind.EPISODE
            CalKind.MOVIES -> CalendarKind.MOVIE
            CalKind.SPORTS -> CalendarKind.GAME
            else -> null
        })
    }
    val (upcoming, recent) = rememberCalendarPeriods(filtered, today, now, settings.calendarHideWatched, zone)
    val airingShown = rememberCalendarAiring(airing.entries, airFilter, follows, zone)
    val pool = when (tab) {
        CalTab.UPCOMING -> upcoming
        CalTab.RECENT -> recent
        CalTab.AIRING -> airingShown
        else -> emptyList()
    }
    // Following: each followed show up top as its episode on now, else its next one, else the
    // last one aired. With nothing at all, a plain card ("follow|…" key) with a line about it.
    fun followEntry(f: CalendarFollow): CalendarEntry {
        val ids = setOf(f.id, f.imdbId ?: f.id)
        val mine = all.filter { it.contentId in ids || it.key == f.id }
        mine.firstOrNull { whenOf(it) <= now && whenOf(it) + (it.runtimeMin ?: 30) * 60_000L > now }?.let { return it }
        mine.firstOrNull { whenOf(it) > now }?.let { return it }
        if (!f.isAiring) mine.lastOrNull { whenOf(it) <= now }?.let { return it }
        val note = when {
            f.isAiring -> "On ${f.channelName ?: "TV"} · ${dayWord(java.time.Instant.ofEpochMilli(f.startMs).atZone(ZoneId.systemDefault()).toLocalDate(), today)} ${formatClock(f.startMs, use24h)}"
            f.type == "movie" -> "Waiting to come out"
            else -> "Nothing announced yet"
        }
        return CalendarEntry(
            key = "follow|" + f.id, kind = if (f.type == "movie") CalendarKind.MOVIE else CalendarKind.EPISODE,
            contentId = f.imdbId ?: f.id, type = if (f.type == "movie") "movie" else "series", title = f.name,
            poster = f.poster, background = f.background, day = today, note = note
        )
    }
    fun isPlainFollow(e: CalendarEntry) = e.key.startsWith("follow|")
    val followRows = if (tab == CalTab.FOLLOWING) following.map { it.follow to followEntry(it.follow) } else emptyList()
    // The entry shown big at the top: the one highlighted, else the next thing coming.
    val hero = if (tab == CalTab.FOLLOWING) (followRows.firstOrNull { "follow|" + it.first.id == heroKey } ?: followRows.firstOrNull())?.second
        else pool.firstOrNull { it.key == heroKey } ?: pool.firstOrNull()

    fun channels(e: CalendarEntry) = viewModel.repo.channelsOf(e)
    fun isFollowed(e: CalendarEntry) = follows.any { it.id == e.contentId || it.imdbId == e.contentId || it.id == e.key }
    fun page(e: CalendarEntry) {
        if (e.kind == CalendarKind.GAME) { e.eventId?.let(onOpenGame); return }
        if (e.kind == CalendarKind.MOVIE && !e.contentId.startsWith("tt")) return
        if (!hasPage(e)) return
        val today2 = e.key.startsWith("today|")
        onOpenDetail(e.contentId, e.type, e.addonBaseUrl, if (today2) null else e.season, if (today2) null else e.episode)
    }
    /** OK: an episode or movie airing in your guide opens its Live TV options (unless set to open the page). */
    fun open(e: CalendarEntry) {
        if (e.kind == CalendarKind.GAME) { page(e); return }
        val inGuide = channels(e).any { it.stopMs > now || it.catchup }
        val tvFirst = settings.calendarOkAction != "PAGE"
        // A show with no page (TVmaze only knows it, like many news shows): its Live TV options either way.
        if (!hasPage(e) || (inGuide && (tvFirst || (e.kind == CalendarKind.MOVIE && !e.contentId.startsWith("tt"))))) liveCard = e else page(e)
    }
    /**
     * Watch live / record. Looks in the guide again first (a guide that finished loading since
     * counts). Then the channel saved for the show or its network; watching with only one
     * channel showing it goes straight there. Recording with nothing saved (or [forceList], hold
     * OK) opens the channel list, so you always see which channel it is.
     */
    fun act(e0: CalendarEntry, record: Boolean, forceList: Boolean = false) {
        scope.launch {
            val e = viewModel.fresh(e0)
            if (forceList) { picker = e to record; return@launch }
            val opts = channels(e)
            val t = System.currentTimeMillis()
            if (record) opts.firstOrNull { viewModel.repo.isRecording(it) }?.let { viewModel.record(e, it); return@launch }
            val usable = if (!record) opts.filter { t in it.startMs until it.stopMs } else opts.filter { it.stopMs > t }
            val saved = opts.firstOrNull { it.mine }?.channelKey ?: viewModel.repo.savedKey(e)
            val direct = usable.firstOrNull { it.channelKey == saved } ?: if (!record) usable.singleOrNull() else null
            if (direct == null) { picker = e to record; return@launch }
            if (record) viewModel.record(e, direct)
            else if (viewModel.watchLive(direct)) onOpenLive()
        }
    }
    /**
     * The highlighted card is about to go away (hidden, taken off, bell off): once it's gone, the
     * highlight goes to the card next to it (else the first card, else the tabs) instead of being
     * lost, which left the remote doing nothing until a press picked something at random.
     */
    fun focusAfterRemoving(neighbour: String?) {
        scope.launch {
            // Saving the change can take a moment: wait (up to a couple of seconds) for the card to
            // go. Only when nothing on the page has the highlight any more.
            repeat(12) {
                delay(150)
                if (topBarHasFocus) return@launch
                if (screenFocused) return@repeat
                if (neighbour != null && runCatching { cardFocuses.requester(neighbour).requestFocus() }.isSuccess) return@launch
                if (runCatching { firstItem.requestFocus() }.isFailure) runCatching { tabFocus.requestFocus() }
                return@launch
            }
        }
    }
    /** The card next to [e] that stays when its whole show goes (the next one, else the one before). */
    fun neighbourOf(e: CalendarEntry): String? {
        val list = (if (grid || tab == CalTab.AIRING) (if (tab == CalTab.AIRING) airingShown else filtered) else pool).distinctBy { it.key }
        val i = list.indexOfFirst { it.key == e.key }
        if (i < 0) return null
        return (list.drop(i + 1) + list.take(i).reversed()).firstOrNull { it.contentId != e.contentId }?.key
    }
    fun playRecording(e: CalendarEntry, id: String) {
        val (url, title) = viewModel.recordingToPlay(id) ?: run { LiveTvNotice.show("That recording isn't there any more"); return }
        onPlayRecording(url, title, e.poster, id)
    }
    fun handlers(e: CalendarEntry, close: () -> Unit): LiveMenuHandlers {
        val st = viewModel.status(e)
        val mine = viewModel.repo.showChannel(e.contentId)?.let { k -> viewModel.repo.channelsForPicker().firstOrNull { it.key == k }?.name }
        return LiveMenuHandlers(
            watch = { close(); act(e, record = false) },
            fromStart = {
                close()
                val replay = channels(e).firstOrNull { it.catchup && it.startMs <= now }
                if (replay != null && viewModel.watchFromStart(e, replay)) onOpenLive()
                else LiveTvNotice.show("This channel can't replay it from the start")
            },
            record = { close(); act(e, record = true) },
            series = { close(); viewModel.toggleSeries(e) },
            remind = { close(); viewModel.repo.bestHit(e)?.let { viewModel.toggleReminder(e, it) } },
            choose = { close(); act(e, record = channels(e).none { now in it.startMs until it.stopMs }, forceList = true) },
            waitRecord = { close(); viewModel.toggleWait(e, CalendarPlan.RECORD) },
            waitRemind = { close(); viewModel.toggleWait(e, CalendarPlan.REMIND) },
            playRecording = st.recordedId?.let { id -> { close(); playRecording(e, id) } },
            setChannel = { close(); channelFor = e },
            myChannel = mine
        )
    }
    fun liveList(e: CalendarEntry, close: () -> Unit): List<MenuAction> = liveActions(
        e, viewModel.status(e), channels(e), viewModel.repo.bestHit(e), now, use24h,
        viewModel.repo.canWaitForGuide(e), handlers(e, close)
    )

    Box(Modifier.fillMaxSize().guideBackdrop(settings.guideBackdrop).onFocusChanged { screenFocused = it.hasFocus }) {
        val showHero = hero != null && when (tab) {
            CalTab.UPCOMING, CalTab.RECENT -> !grid
            CalTab.AIRING -> true
            CalTab.FOLLOWING -> following.isNotEmpty()
            else -> false
        }
        // v1's wide picture of the highlighted entry, behind the header and the strip under it.
        if (showHero) HeroBackdrop(
            hero,
            height = safeTop + FranklinButtonSize.Compact.height + FranklinLayout.SectionGap * 3 + INFO_STRIP_H + CARD_GAP * 4
        )
        Column(Modifier.fillMaxSize()) {
            // The header row starts on the launcher safe line (ContentTop), on every view.
            Spacer(Modifier.height(safeTop))
            // ---------------------------------------------------------------- one row: sections left; filter, view, refresh right
            // Left: where you are, as one compact button group. Right, against the edge: what you
            // see (dropdown pills and an on/off chip), the view, and Refresh. Up leaves for the top
            // bar, Down goes into the cards.
            Row(
                Modifier.fillMaxWidth().padding(horizontal = EDGE),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val sections = buildList<Triple<String, Boolean, () -> Unit>> {
                    if (grid) {
                        add(Triple("My calendar", tab == CalTab.UPCOMING || tab == CalTab.RECENT) { tab = CalTab.UPCOMING })
                    } else {
                        add(Triple("Upcoming", tab == CalTab.UPCOMING) { tab = CalTab.UPCOMING; heroKey = null })
                        add(Triple("Recently aired", tab == CalTab.RECENT) { tab = CalTab.RECENT; heroKey = null })
                    }
                    add(Triple("Airing today", tab == CalTab.AIRING) { tab = CalTab.AIRING; heroKey = null })
                    add(Triple("Following", tab == CalTab.FOLLOWING) { tab = CalTab.FOLLOWING })
                    if (hidden.isNotEmpty() || tab == CalTab.HIDDEN) add(Triple("Hidden", tab == CalTab.HIDDEN) { tab = CalTab.HIDDEN })
                }
                FranklinButtonGroup {
                    sections.forEachIndexed { i, (label, on, pick) ->
                        FranklinConnectedButton(
                            text = label,
                            position = FranklinShapes.groupPosition(i, sections.size),
                            selected = on,
                            size = FranklinButtonSize.Compact,
                            // The selected section is where Down from the top bar (and a fresh start) lands.
                            modifier = (if (on) Modifier.focusRequester(tabFocus).focusRequester(contentFocus) else Modifier)
                                .semantics { role = Role.Tab; selected = on },
                            onClick = pick
                        )
                    }
                }
                // The grid's period, one control in this row: Left / Right step it, OK goes to today.
                if (grid && (tab == CalTab.UPCOMING || tab == CalTab.RECENT)) {
                    Spacer(Modifier.width(HEADER_GAP))
                    FranklinRangeStepper(
                        label = gridPeriodLabel(span, gridDay),
                        onPrevious = { gridDay = gridStep(span, gridDay, forward = false, today = LocalDate.now()) },
                        onNext = { gridDay = gridStep(span, gridDay, forward = true, today = LocalDate.now()) },
                        onClick = { gridDay = LocalDate.now() },
                        labelMinWidth = STEPPER_LABEL_W,
                        contentDescription = (if (span == GridSpan.MONTH) "Month" else "Week") + ". Left or Right to change, OK for today"
                    )
                }
                Spacer(Modifier.weight(1f))
                // Right-aligned by the weighted space before it; never wraps (scrolls if ever too wide).
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(HEADER_GAP),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    fun toggle(id: String, open: Boolean) { openDropdown = if (open) id else null }
                    when (tab) {
                        CalTab.UPCOMING, CalTab.RECENT -> {
                            val kinds = buildList {
                                add(CalKind.ALL to "All"); add(CalKind.SHOWS to "Shows"); add(CalKind.MOVIES to "Movies")
                                if (kind == CalKind.SPORTS || all.any { it.kind == CalendarKind.GAME }) add(CalKind.SPORTS to "Sports")
                                add(CalKind.ON_TV to "On my TV")
                            }
                            FranklinFilterDropdown(
                                label = "Show",
                                value = kinds.firstOrNull { it.first == kind }?.second ?: "All",
                                options = kinds.map { (id, label) -> FranklinDropdownOption(label, id.name) },
                                selectedValue = kind.name,
                                expanded = openDropdown == "kind",
                                onExpandedChange = { toggle("kind", it) },
                                onSelect = { o -> kind = CalKind.valueOf(o.value); heroKey = null }
                            )
                            if (tab == CalTab.RECENT && !grid) {
                                val on = settings.calendarHideWatched
                                FranklinChip(
                                    label = "Unwatched only",
                                    selected = on,
                                    leadingIcon = if (on) FranklinIcons.Check else null,
                                    modifier = Modifier.semantics { role = Role.Switch; toggleableState = ToggleableState(on) },
                                    onClick = { viewModel.setHideWatched(!on); heroKey = null }
                                )
                            }
                            val views = listOf("LIST" to "Agenda", "WEEK" to "Week", "MONTH" to "Month")
                            FranklinFilterDropdown(
                                label = "View",
                                value = views.first { it.first == view }.second,
                                options = views.map { (id, label) -> FranklinDropdownOption(label, id) },
                                selectedValue = view,
                                expanded = openDropdown == "view",
                                onExpandedChange = { toggle("view", it) },
                                onSelect = { o ->
                                    if (o.value != view) {
                                        viewModel.setView(o.value); heroKey = null
                                        if (o.value != "LIST") tab = CalTab.UPCOMING
                                    }
                                }
                            )
                        }
                        CalTab.AIRING -> {
                            val filters = listOf(AirFilter.ALL to "All", AirFilter.PRIME to "Prime time", AirFilter.STREAMING to "Streaming", AirFilter.FOLLOWING to "Following")
                            FranklinFilterDropdown(
                                label = "Show",
                                value = filters.first { it.first == airFilter }.second,
                                options = filters.map { (id, label) -> FranklinDropdownOption(label, id.name) },
                                selectedValue = airFilter.name,
                                expanded = openDropdown == "air",
                                onExpandedChange = { toggle("air", it) },
                                onSelect = { o -> airFilter = AirFilter.valueOf(o.value); heroKey = null }
                            )
                            // A switch, not a filter: news and talk shows in the list, or left out.
                            val on = !settings.calendarSkipNewsTalk
                            FranklinChip(
                                label = "News & talk shows",
                                selected = on,
                                leadingIcon = if (on) FranklinIcons.Check else null,
                                modifier = Modifier.semantics { role = Role.Switch; toggleableState = ToggleableState(on) },
                                onClick = { viewModel.setSkipNewsTalk(on) }
                            )
                        }
                        else -> Unit
                    }
                    // Refresh, the row's last button: Right stays here.
                    FranklinIconButton(
                        icon = FranklinIcons.Refresh,
                        contentDescription = "Refresh",
                        modifier = Modifier.focusProperties { right = FocusRequester.Cancel },
                        onClick = { if (tab == CalTab.AIRING) viewModel.loadAiring(force = true) else viewModel.refresh() }
                    )
                }
            }
            Spacer(Modifier.height(FranklinLayout.SectionGap))
            // ---------------------------------------------------------------- the highlighted entry, under the header
            if (showHero && hero != null) {
                InfoStrip(hero, viewModel.status(hero), now, use24h, Modifier.padding(horizontal = EDGE))
                Spacer(Modifier.height(FranklinLayout.SectionGap))
            }
            // ---------------------------------------------------------------- what's on
            Box(
                Modifier.weight(1f).fillMaxWidth()
                    .onFocusChanged { inContent = it.hasFocus }
                    // Any move among the cards leaves "home" (landing back on it marks it again).
                    .onPreviewKeyEvent { k ->
                        if (k.type == KeyEventType.KeyDown) {
                            when (k.nativeKeyEvent.keyCode) {
                                android.view.KeyEvent.KEYCODE_DPAD_DOWN, android.view.KeyEvent.KEYCODE_DPAD_UP,
                                android.view.KeyEvent.KEYCODE_DPAD_LEFT, android.view.KeyEvent.KEYCODE_DPAD_RIGHT -> atHome = false
                            }
                        }
                        false
                    }
            ) { CompositionLocalProvider(LocalAtHome provides { atHome = true }, LocalCardFocus provides cardFocuses) {
                val onFocus: (CalendarEntry) -> Unit = { heroKey = it.key }
                val status: (CalendarEntry) -> CalendarLiveStatus = { viewModel.status(it) }
                when (tab) {
                    CalTab.UPCOMING, CalTab.RECENT -> when {
                        grid -> CalendarGrid(
                            span = span, selected = gridDay, onSelect = { gridDay = it },
                            entries = filtered, use24h = use24h, now = now, firstFocus = firstItem,
                            status = status, onOpen = ::open, onOptions = { options = it }
                        )
                        pool.isEmpty() && state.problem != null && state.entries.isEmpty() -> EmptyNote(
                            text = "Check your connection and try again.",
                            headline = "Couldn't load the calendar",
                            action = "Retry", actionFocus = firstItem, onAction = { viewModel.refresh() }
                        )
                        pool.isEmpty() -> {
                            val loadingNow = state.loading && state.entries.isEmpty()
                            val (headline, text) = when {
                                loadingNow -> "Your calendar is on its way" to null
                                state.showCount == 0 -> "Nothing here yet" to "Shows you watch, your Library and shows you ring the bell on show up here with their new episodes."
                                kind == CalKind.ON_TV -> "None on your TV right now" to "None of your shows are in your Live TV guide right now. Your guide usually covers the next few days."
                                tab == CalTab.UPCOMING -> "Nothing coming up" to "Nothing in the next four months."
                                settings.calendarHideWatched -> "You're all caught up" to null
                                else -> "Nothing aired lately" to "Nothing aired in the last month."
                            }
                            if (loadingNow || tab == CalTab.RECENT) EmptyNote(text, headline, loading = loadingNow)
                            else EmptyNote(text, headline, action = "See what's airing today", actionFocus = firstItem, onAction = { tab = CalTab.AIRING; heroKey = null })
                        }
                        else -> AgendaRows(
                            entries = pool,
                            newestFirst = tab == CalTab.RECENT,
                            use24h = use24h, now = now, firstFocus = firstItem, reset = resetKey, restore = restoreKey,
                            status = status,
                            onFocus = onFocus, onOpen = ::open, onOptions = { options = it }
                        )
                    }
                    CalTab.AIRING -> when {
                        airing.problem != null && airing.entries.isEmpty() -> EmptyNote(
                            text = airing.problem!!, headline = "Couldn't load today's shows",
                            action = "Retry", actionFocus = firstItem, onAction = { viewModel.loadAiring(force = true) }
                        )
                        airing.entries.isEmpty() ->
                            if (airing.loading) EmptyNote(null, "Today's shows are on their way", loading = true)
                            else EmptyNote(null, "No new episodes found for today", action = "Refresh", actionFocus = firstItem, onAction = { viewModel.loadAiring(force = true) })
                        airingShown.isEmpty() -> EmptyNote(null, "Nothing here with this filter")
                        else -> PosterGrid(
                            title = "Airing today",
                            entries = airingShown, use24h = use24h, now = now, firstFocus = firstItem, reset = resetKey,
                            isFollowed = ::isFollowed, status = status,
                            onFocus = onFocus, onOpen = ::open, onOptions = { options = it }
                        )
                    }
                    CalTab.FOLLOWING -> {
                        if (following.isEmpty()) EmptyNote(
                            "Shows you're watching or keep in your Library (and your Trakt, Simkl or MDBList lists) are followed for you. " +
                                "Ring the bell on a show's page, in Live TV or in Search (hold OK) to add one.",
                            headline = if (state.loading) "Your shows are on their way" else "Nothing followed yet",
                            action = "See what's airing today", actionFocus = firstItem, onAction = { tab = CalTab.AIRING; heroKey = null }
                        )
                        else FollowingGrid(
                            count = "${following.size} followed · ${following.count { it.bell }} with the bell on",
                            following = following, entries = all, now = now, use24h = use24h, firstFocus = firstItem, reset = resetKey,
                            seriesOn = { f -> viewModel.plans.value.any { it.kind == CalendarPlan.SERIES && (it.contentId == f.id || it.contentId == f.imdbId) } },
                            statusOf = { f -> followEntry(f).takeIf { !isPlainFollow(it) }?.let { e -> viewModel.status(e) } },
                            onFocus = { f -> heroKey = "follow|" + f.id },
                            onOpen = { fw ->
                                val f = fw.follow
                                // No page for a show TVmaze alone knows: its options instead.
                                if (f.id.startsWith("tvmaze:")) followOptions = fw
                                else if (!f.isAiring) onOpenDetail(f.id, f.type, f.addonBaseUrl, null, null)
                                else f.imdbId?.let { onOpenDetail(it, "movie", null, null, null) }
                            },
                            onOptions = { followOptions = it }
                        )
                    }
                    CalTab.HIDDEN -> {
                        if (hidden.isEmpty()) EmptyNote(null, "No hidden shows")
                        else HiddenList(hidden.distinctBy { it.id }, firstItem) { h -> viewModel.unhide(h); focusAfterRemoving(null) }
                    }
                }
            } }
        }

        // Opening the Calendar: back on the card you were on (coming back from a game, a show page
        // or the player), else straight onto the first card, else the tabs.
        LaunchedEffect(Unit) {
            delay(300)
            // Picked from the top bar: the highlight stays on the top bar (Down comes in here).
            if (topBarHasFocus) return@LaunchedEffect
            val back = restoreKey
            if (back != null) {
                // Back isn't "at home" unless the card it lands on is the first one (it marks itself).
                atHome = false
                // The rows put that card on screen as they open; give them a moment if needed.
                repeat(6) {
                    runCatching { cardFocuses.requester(back).requestFocus() }
                    delay(80)
                    if (focusedCard[0] == back) return@LaunchedEffect
                }
                atHome = true
            }
            // A fresh start: the selected section, so Down goes into the page and Up to the top bar.
            if (runCatching { tabFocus.requestFocus() }.isFailure) runCatching { firstItem.requestFocus() }
        }
        // Back in the grid: today's week or month, on today.
        LaunchedEffect(resetKey) {
            if (resetKey == 0 || !grid) return@LaunchedEffect
            gridDay = LocalDate.now()
            delay(80)
            runCatching { firstItem.requestFocus() }
        }

        // Looking up your shows: a toast in the corner that never takes the focus, gone when done.
        val airingLoading = tab == CalTab.AIRING && airing.loading
        FranklinProgressToast(
            visible = state.loading || airingLoading,
            message = if (airingLoading) "Getting today's shows" else "Looking up your shows",
            progress = if (airingLoading) null else state.progress?.let { (a, b) -> if (b > 0) a.toFloat() / b else null },
            detail = if (airingLoading) null else state.progress?.let { (a, b) -> "$a of $b" },
            icon = FranklinHugeIcons.Calendar,
            modifier = Modifier.align(Alignment.BottomEnd).padding(end = EDGE, bottom = FranklinLayout.ScreenMarginBottom)
        )

        // OK on an episode in your guide: its Live TV options.
        liveCard?.let { e ->
            val close = { liveCard = null }
            CalendarMenu(
                kicker = "LIVE TV",
                title = e.title,
                subtitle = entryLine(e, use24h),
                status = viewModel.status(e),
                actions = liveList(e, close) + listOfNotNull(MenuAction(
                    if (e.kind == CalendarKind.MOVIE) "Open movie page" else "Show page",
                    if (e.kind == CalendarKind.EPISODE) "Episodes, and your sources to watch on demand" else null
                ) { close(); page(e) }.takeIf { hasPage(e) }),
                onDismiss = close
            )
        }
        // Hold OK: everything for it.
        options?.let { e ->
            val close = { options = null }
            val fromAiringToday = e.key.startsWith("today|")
            val airingFollow = e.key.startsWith("air|")
            val followed = isFollowed(e)
            val extra = buildList {
                if (e.kind == CalendarKind.GAME) {
                    add(MenuAction("Open in Sports") { close(); page(e) })
                    return@buildList
                }
                if (e.kind == CalendarKind.EPISODE && e.videoId != null && whenOf(e) <= now) {
                    add(MenuAction("Find sources for this episode") { close(); onFindSources(e) })
                }
                if ((e.contentId.startsWith("tt") || e.kind == CalendarKind.EPISODE) && hasPage(e)) {
                    add(MenuAction(
                        when {
                            e.kind == CalendarKind.MOVIE -> "Open movie page"
                            e.episode != null && !fromAiringToday -> "Open show page at this episode"
                            else -> "Open show page"
                        }
                    ) { close(); page(e) })
                }
                if (e.kind == CalendarKind.EPISODE) {
                    add(MenuAction(if (followed) "Turn off the bell" else "Ring the bell",
                        if (followed) null else "Follow it: its new episodes on Home and here") { close(); viewModel.toggleFollow(e) })
                }
                when {
                    airingFollow -> add(MenuAction("Take it off your Calendar") { val n = neighbourOf(e); close(); viewModel.toggleFollow(e); focusAfterRemoving(n) })
                    // Airing Today lists every show on today: nothing there is yours to take off.
                    fromAiringToday -> Unit
                    e.kind == CalendarKind.MOVIE && followed -> add(MenuAction("Turn off the bell") { val n = neighbourOf(e); close(); viewModel.toggleFollow(e); focusAfterRemoving(n) })
                    else -> add(MenuAction("Hide this ${if (e.kind == CalendarKind.MOVIE) "movie" else "show"} from the Calendar",
                        "It comes back from Hidden") { val n = neighbourOf(e); close(); viewModel.hide(e); focusAfterRemoving(n) })
                }
            }
            CalendarMenu(
                kicker = null,
                title = e.title,
                subtitle = entryLine(e, use24h),
                status = viewModel.status(e),
                actions = liveList(e, close) + extra,
                onDismiss = close
            )
        }
        followOptions?.let { fw ->
            val f = fw.follow
            val close = { followOptions = null }
            val fe = followEntry(f).takeIf { !isPlainFollow(it) }
            CalendarMenu(
                kicker = null, title = f.name, subtitle = fe?.let { entryLine(it, use24h) }, status = fe?.let { viewModel.status(it) },
                actions = buildList {
                    if (fe != null) addAll(liveList(fe, close))
                    if ((!f.isAiring || f.imdbId != null) && !f.id.startsWith("tvmaze:")) add(MenuAction("Open ${if (f.type == "series") "show" else "movie"} page") {
                        close()
                        if (f.isAiring) onOpenDetail(f.imdbId!!, "movie", null, null, null) else onOpenDetail(f.id, f.type, f.addonBaseUrl, null, null)
                    })
                    val list = following
                    val i = list.indexOfFirst { it.follow.id == f.id }
                    val n = (list.getOrNull(i + 1) ?: list.getOrNull(i - 1))?.let { "follow|" + it.follow.id }
                    if (fw.bell) {
                        // Still followed for you (you're watching it, it's in your Library): it stays.
                        val left = fw.reasons - CalendarReason.BELL
                        val stays = !f.isAiring && left.isNotEmpty()
                        val because = when {
                            CalendarReason.WATCHING in left -> "you're watching it"
                            CalendarReason.LIBRARY in left -> "it's in your Library"
                            else -> "it's on your lists"
                        }
                        add(MenuAction(if (f.isAiring) "Take it off your Calendar" else "Turn off the bell",
                            if (stays) "It stays on your Calendar: $because" else null) {
                            close(); viewModel.toggleFollow(f); if (!stays) focusAfterRemoving(n)
                        })
                    } else {
                        add(MenuAction("Ring the bell", "Its new episodes on Home too") { close(); viewModel.toggleFollow(f) })
                        add(MenuAction("Take it off your Calendar", "It comes back from Hidden") {
                            close(); viewModel.hide(f); focusAfterRemoving(n)
                        })
                    }
                },
                onDismiss = close
            )
        }
        picker?.let { (e, record) ->
            val saved = viewModel.repo.savedChoice(e)
            ChannelPicker(
                label = { viewModel.repo.channelLabel(it) },
                savedText = saved?.first,
                onForget = if (saved == null) null else ({
                    picker = null
                    viewModel.forgetSaved(saved.second)
                }),
                onSearchAll = { picker = null; channelFor = e },
                entry = e,
                record = record,
                options = channels(e).filter { it.stopMs > now || it.catchup },
                now = now,
                use24h = use24h,
                pickedKey = viewModel.repo.savedKey(e),
                isRecording = { viewModel.repo.isRecording(it) },
                onDismiss = { picker = null },
                onPick = { hit, always, holdRecord ->
                    picker = null
                    val had = viewModel.repo.savedKey(e)
                    if (always && had != hit.channelKey) viewModel.setAlways(e, hit)
                    else if (!always && had != null) viewModel.setAlways(e, null)
                    // OK on a channel that isn't showing it yet records it there.
                    if (holdRecord || record || now !in hit.startMs until hit.stopMs) viewModel.record(e, hit)
                    else if (viewModel.watchLive(hit)) onOpenLive()
                }
            )
        }
        channelFor?.let { e ->
            ShowChannelPicker(
                title = e.title,
                initial = e.network.orEmpty(),
                channels = viewModel.repo.channelsForPicker(),
                hasPick = viewModel.repo.showChannel(e.contentId) != null,
                onPick = { ch -> channelFor = null; viewModel.setShowChannel(e, ch) },
                onDismiss = { channelFor = null }
            )
        }
    }
}

/** "S2 · E5 · Tonight 10:00 PM · FX". */
private fun entryLine(e: CalendarEntry, use24h: Boolean): String = listOfNotNull(
    e.episodeCode,
    e.league,
    dayWord(e.day, LocalDate.now()) + (e.airMs?.takeIf { !e.streaming }?.let { " " + formatClock(it, use24h) } ?: ""),
    e.guide?.channelName ?: e.network
).joinToString(" · ")

// -------------------------------------------------------------------- the agenda: rows of cards, by day

/** One day of the agenda: its date on the left, everything that day in one row. */
private data class DayRow(val day: LocalDate, val list: List<CalendarEntry>)

/**
 * The agenda: a row per day, the date down the left side (today on a filled circle) and that
 * day's episodes, movies and games across as landscape media tiles ([EntryCard]).
 */
@Composable
private fun AgendaRows(
    entries: List<CalendarEntry>,
    newestFirst: Boolean,
    use24h: Boolean,
    now: Long,
    firstFocus: FocusRequester,
    reset: Int,
    /** The card to come back to (its row is put on screen, scrolled to it). */
    restore: String? = null,
    status: (CalendarEntry) -> CalendarLiveStatus,
    onFocus: (CalendarEntry) -> Unit,
    onOpen: (CalendarEntry) -> Unit,
    onOptions: (CalendarEntry) -> Unit
) {
    val today = LocalDate.now()
    val listState = rememberLazyListState()
    val rowStates = remember { HashMap<String, LazyListState>() }
    // Back: to the top, and the first card.
    LaunchedEffect(reset) {
        if (reset == 0) return@LaunchedEffect
        listState.scrollToItem(0)
        rowStates.values.forEach { runCatching { it.scrollToItem(0) } }
        delay(80)
        runCatching { firstFocus.requestFocus() }
    }
    val rows = remember(entries, newestFirst) {
        entries.distinctBy { it.key }.groupBy { it.day }.toList()
            .let { if (newestFirst) it.sortedByDescending { d -> d.first } else it.sortedBy { d -> d.first } }
            .map { (day, list) -> DayRow(day, list) }
    }
    // Coming back: the card's row on screen and scrolled across to it, so it can take the highlight.
    val restoreAt = remember {
        restore?.let { k ->
            rows.withIndex().firstNotNullOfOrNull { (ri, r) ->
                r.list.indexOfFirst { it.key == k }.takeIf { it >= 0 }?.let { ci -> Triple(ri, r.day.toString(), ci) }
            }
        }
    }
    LaunchedEffect(Unit) {
        val (ri, _, _) = restoreAt ?: return@LaunchedEffect
        if (listState.layoutInfo.visibleItemsInfo.none { it.index == ri }) runCatching { listState.scrollToItem(ri) }
    }
    // Holding Up/Down: one row at a steady pace (the remote repeats far faster than the rows can
    // scroll and draw), and the strip up top waits until the highlight rests.
    var held by remember { mutableStateOf(false) }
    var lastStep by remember { mutableStateOf(0L) }
    var resting by remember { mutableStateOf<CalendarEntry?>(null) }
    LaunchedEffect(resting, held) {
        val e = resting ?: return@LaunchedEffect
        if (!held) onFocus(e)
    }
    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(bottom = FranklinLayout.ScreenMarginBottom),
        verticalArrangement = Arrangement.spacedBy(FranklinLayout.SectionGap),
        modifier = Modifier.onPreviewKeyEvent { k ->
            val code = k.nativeKeyEvent.keyCode
            // A fresh press of any key means nothing is held (the release may have gone elsewhere).
            if (k.type == KeyEventType.KeyDown && k.nativeKeyEvent.repeatCount == 0) held = false
            if (code != android.view.KeyEvent.KEYCODE_DPAD_DOWN && code != android.view.KeyEvent.KEYCODE_DPAD_UP) return@onPreviewKeyEvent false
            when (k.type) {
                KeyEventType.KeyUp -> { held = false; false }
                KeyEventType.KeyDown -> {
                    val t = android.os.SystemClock.uptimeMillis()
                    if (k.nativeKeyEvent.repeatCount > 0) {
                        held = true
                        if (t - lastStep < HELD_ROW_MS) return@onPreviewKeyEvent true
                    }
                    lastStep = t
                    false
                }
                else -> false
            }
        }
    ) {
        itemsIndexed(rows, key = { _, r -> r.day.toString() }) { rowIndex, r ->
            val rowKey = r.day.toString()
            Row(verticalAlignment = Alignment.CenterVertically) {
                AgendaDate(r.day, today, Modifier.padding(start = EDGE).width(DATE_COL_W))
                LazyRow(
                    // Right at the end of a row stays there (no jumping to a card in the next row).
                    modifier = Modifier.weight(1f).keepFocusIn(right = true),
                    state = rowStates.getOrPut(rowKey) {
                        LazyListState(restoreAt?.takeIf { it.second == rowKey }?.let { (it.third - 1).coerceAtLeast(0) } ?: 0)
                    },
                    contentPadding = PaddingValues(start = CARD_GAP, end = EDGE),
                    horizontalArrangement = Arrangement.spacedBy(CARD_GAP)
                ) {
                    itemsIndexed(r.list, key = { _, e -> e.key }) { i, e ->
                        EntryCard(
                            e = e, use24h = use24h, now = now, st = status(e),
                            modifier = (if (rowIndex == 0 && i == 0) Modifier.focusRequester(firstFocus).homeMark() else Modifier).cardFocus(e.key),
                            onFocus = { resting = e }, onClick = { onOpen(e) }, onLongClick = { onOptions(e) }
                        )
                    }
                }
            }
        }
    }
}

/** "8 episodes" for a season (or part of one) that comes out at once. */
internal fun seasonDrop(e: CalendarEntry): String? {
    val first = e.episode ?: return null
    val last = e.lastEpisode?.takeIf { it > first } ?: return null
    return "${last - first + 1} episodes" + if (first == 1) " (whole season)" else ""
}

// -------------------------------------------------------------------- posters (Airing today, Following)

/**
 * A poster grid under a one-line section header ([title] and a muted count): the launcher's
 * v1 poster tiles ([PosterTile]): the time and one tag as chips on the poster, the name under it.
 */
@Composable
private fun PosterGrid(
    title: String,
    entries: List<CalendarEntry>,
    use24h: Boolean,
    now: Long,
    firstFocus: FocusRequester,
    reset: Int,
    isFollowed: (CalendarEntry) -> Boolean,
    status: (CalendarEntry) -> CalendarLiveStatus,
    onFocus: (CalendarEntry) -> Unit,
    onOpen: (CalendarEntry) -> Unit,
    onOptions: (CalendarEntry) -> Unit
) {
    val list = remember(entries) { entries.distinctBy { it.key } }
    val gridState = rememberLazyGridState()
    LaunchedEffect(reset) {
        if (reset == 0) return@LaunchedEffect
        gridState.scrollToItem(0); delay(80); runCatching { firstFocus.requestFocus() }
    }
    Column(Modifier.fillMaxSize().padding(horizontal = EDGE)) {
        SectionHeader(title, showCount(list.size), inset = 0.dp)
        LazyVerticalGrid(
            state = gridState,
            columns = GridCells.Fixed(POSTER_COLUMNS),
            contentPadding = PaddingValues(bottom = FranklinLayout.ScreenMarginBottom),
            horizontalArrangement = Arrangement.spacedBy(CARD_GAP),
            verticalArrangement = Arrangement.spacedBy(CARD_GAP)
        ) {
            itemsIndexed(list, key = { _, e -> e.key }) { i, e ->
                val st = status(e)
                PosterTile(
                    title = e.title,
                    caption = listOfNotNull(e.episodeCode, channelOf(e)).joinToString(" · "),
                    poster = e.poster,
                    bell = e.followed || isFollowed(e),
                    onClick = { onOpen(e) },
                    onLongClick = { onOptions(e) },
                    modifier = (if (i == 0) Modifier.focusRequester(firstFocus).homeMark() else Modifier)
                        .cardFocus(e.key)
                        .onFocusChanged { if (it.hasFocus) onFocus(e) }
                ) {
                    if (isOnNow(e, now)) FranklinBadge("Live", tone = FranklinBadgeTone.Live) else FranklinBadge(cardTime(e, use24h))
                    e.tags.firstOrNull { it != CalendarTag.NEW && it != CalendarTag.ON_TV }?.let { TagBadge(it) }
                    if (st.recording) FranklinBadge("Rec", tone = FranklinBadgeTone.Live)
                }
            }
        }
    }
}

@Composable
private fun FollowingGrid(
    count: String,
    following: List<CalendarFollowing>,
    entries: List<CalendarEntry>,
    now: Long,
    use24h: Boolean,
    firstFocus: FocusRequester,
    reset: Int,
    seriesOn: (CalendarFollow) -> Boolean,
    /** The status of the show's episode up top (recording, reminder…); null when it has none. */
    statusOf: (CalendarFollow) -> CalendarLiveStatus?,
    onFocus: (CalendarFollow) -> Unit,
    onOpen: (CalendarFollowing) -> Unit,
    onOptions: (CalendarFollowing) -> Unit
) {
    val today = LocalDate.now()
    val gridState = rememberLazyGridState()
    LaunchedEffect(reset) {
        if (reset == 0) return@LaunchedEffect
        gridState.scrollToItem(0); delay(80); runCatching { firstFocus.requestFocus() }
    }
    Column(Modifier.fillMaxSize().padding(horizontal = EDGE)) {
        SectionHeader("Following", count, inset = 0.dp)
        LazyVerticalGrid(
            state = gridState,
            columns = GridCells.Fixed(POSTER_COLUMNS),
            contentPadding = PaddingValues(bottom = FranklinLayout.ScreenMarginBottom),
            horizontalArrangement = Arrangement.spacedBy(CARD_GAP),
            verticalArrangement = Arrangement.spacedBy(CARD_GAP)
        ) {
            itemsIndexed(following, key = { _, fw -> fw.follow.id }) { i, fw ->
                val f = fw.follow
                val next = entries.firstOrNull { (it.contentId == (f.imdbId ?: f.id) || it.contentId == f.id || it.key == f.id) && whenOf(it) > now }
                val caption = when {
                    f.isAiring -> "On ${f.channelName ?: "TV"} · ${dayWord(java.time.Instant.ofEpochMilli(f.startMs).atZone(ZoneId.systemDefault()).toLocalDate(), today)} ${formatClock(f.startMs, use24h)}"
                    next != null -> "Next: ${dayWord(next.day, today)}" + (next.episodeCode?.let { " · $it" } ?: "")
                    f.type == "movie" -> "Waiting to come out"
                    else -> "Nothing announced yet"
                }
                val st = (statusOf(f) ?: CalendarLiveStatus()).let { if (seriesOn(f)) it.copy(series = true) else it }
                PosterTile(
                    title = f.name,
                    caption = caption,
                    poster = f.poster,
                    bell = fw.bell,
                    onClick = { onOpen(fw) },
                    onLongClick = { onOptions(fw) },
                    modifier = (if (i == 0) Modifier.focusRequester(firstFocus).homeMark() else Modifier)
                        .cardFocus("follow|" + f.id)
                        .onFocusChanged { if (it.hasFocus) onFocus(f) }
                ) {
                    // Why it's followed for you ("Watching", "Library", "Your lists"); the bell shows itself.
                    fw.why?.let { FranklinBadge(it) }
                    if (st != CalendarLiveStatus()) LiveBadges(st, compact = true)
                }
            }
        }
    }
}

/** Shows left off the Calendar: one grouped list; OK puts one back. */
@Composable
private fun HiddenList(list: List<CalendarHidden>, firstFocus: FocusRequester, onUnhide: (CalendarHidden) -> Unit) {
    Column(Modifier.fillMaxSize().padding(horizontal = EDGE)) {
        SectionHeader("Left off your Calendar", showCount(list.size), inset = 0.dp)
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(FranklinShapes.GroupGap),
            contentPadding = PaddingValues(bottom = FranklinLayout.ScreenMarginBottom)
        ) {
            itemsIndexed(list, key = { _, h -> h.id }) { i, h ->
                FranklinSettingRow(
                    title = h.name.ifBlank { h.id },
                    position = FranklinShapes.groupPosition(i, list.size),
                    value = "Show it again",
                    showChevron = false,
                    modifier = if (i == 0) Modifier.focusRequester(firstFocus).homeMark() else Modifier,
                    onClick = { onUnhide(h) }
                )
            }
        }
    }
}

// -------------------------------------------------------------------- small parts

/**
 * Nothing to show, or it couldn't load: the launcher's one empty state ([headline] as its title,
 * [text] under it) and, when there is one, the thing to do. Centered in the space under the
 * filters, inside the launcher margins.
 */
@Composable
private fun EmptyNote(
    text: String?,
    headline: String? = null,
    action: String? = null,
    actionFocus: FocusRequester? = null,
    onAction: () -> Unit = {},
    /** Still looking: no icon, nothing to do yet. */
    loading: Boolean = false
) {
    com.jio.franklin.ui.components.FranklinEmptyState(
        title = headline ?: text.orEmpty(),
        message = if (headline != null) text else null,
        icon = if (loading) null else FranklinHugeIcons.Calendar,
        actionLabel = action,
        onAction = if (action != null) onAction else null,
        actionFocusRequester = actionFocus,
        modifier = Modifier
            .fillMaxSize()
            .padding(start = EDGE, end = EDGE, bottom = FranklinLayout.ScreenMarginBottom)
    )
}

private fun whenOf(e: CalendarEntry): Long =
    calendarWhenOf(e, ZoneId.systemDefault())

/** The time chip on a poster: its clock time, else where it's out ("Streaming", "At home"). */
private fun cardTime(e: CalendarEntry, use24h: Boolean): String {
    val airMs = e.airMs
    return when {
        e.kind == CalendarKind.MOVIE && CalendarTag.ON_TV in e.tags && airMs != null -> formatClock(airMs, use24h)
        e.kind == CalendarKind.MOVIE -> if (CalendarTag.IN_THEATERS in e.tags) "In theaters" else if (CalendarTag.ON_DISC in e.tags) "On disc" else "At home"
        airMs != null && !e.streaming -> formatClock(airMs, use24h)
        e.streaming -> "Streaming"
        else -> "All day"
    }
}

internal fun dayWord(day: LocalDate, today: LocalDate): String = when (ChronoUnit.DAYS.between(today, day)) {
    0L -> "Today"
    1L -> "Tomorrow"
    -1L -> "Yesterday"
    in 2L..6L -> day.format(DateTimeFormatter.ofPattern("EEEE"))
    else -> day.format(DateTimeFormatter.ofPattern("EEE MMM d"))
}

/** Whether it has a show or movie page to open (shows TVmaze alone knows, like many news shows, don't). */
private fun hasPage(e: CalendarEntry): Boolean = !e.contentId.startsWith("tvmaze:")

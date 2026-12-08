package com.nuvio.tv.livetv.calendar

import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.luminance
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.jio.franklin.ui.components.FranklinGridCell
import com.jio.franklin.ui.components.FranklinGridCellDefaults
import com.jio.franklin.ui.components.FranklinLiveDot
import com.jio.franklin.ui.components.tvPointerClick
import com.jio.franklin.ui.theme.FranklinLayout
import com.jio.franklin.ui.theme.FranklinShapes
import com.jio.franklin.ui.theme.FranklinTheme
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import java.time.temporal.WeekFields
import java.util.Locale

/** The calendar grid's span: one week (1 x 7) or one month (5 or 6 x 7). */
internal enum class GridSpan { WEEK, MONTH }

/** The selected day's panel beside the grid (Paper "Calendar v3": 272dp). */
private val PANEL_W = 272.dp

/** A row in the day panel: an 80 x 45 thumbnail inside the cell's padding. */
private val PANEL_THUMB_W = 80.dp
private val PANEL_THUMB_H = 45.dp
private val PANEL_ROW_H = PANEL_THUMB_H + FranklinGridCellDefaults.ContentPadding * 2

/** Space between a panel row's thumbnail and its text. */
private val PANEL_THUMB_GAP = 10.dp

/** Today's date sits on a filled circle this big (the rest of the date line is as tall). */
private val TODAY_DOT = 20.dp

/** First day of the week where you are (Sunday in the US). */
internal fun firstDayOfWeek(locale: Locale = Locale.getDefault()): DayOfWeek = WeekFields.of(locale).firstDayOfWeek

internal fun weekStartOf(day: LocalDate, locale: Locale = Locale.getDefault()): LocalDate =
    day.with(TemporalAdjusters.previousOrSame(firstDayOfWeek(locale)))

/** "December 2026" or "Dec 6 – 12" ("Nov 29 – Dec 5" across months). */
internal fun gridPeriodLabel(span: GridSpan, selected: LocalDate, locale: Locale = Locale.getDefault()): String {
    if (span == GridSpan.MONTH) return selected.format(DateTimeFormatter.ofPattern("MMMM yyyy", locale))
    val start = weekStartOf(selected, locale)
    val end = start.plusDays(6)
    val mmm = DateTimeFormatter.ofPattern("MMM d", locale)
    return start.format(mmm) + " – " + if (end.month == start.month) end.dayOfMonth.toString() else end.format(mmm)
}

/**
 * The day selected after stepping a period back or forward: today when the new period holds it,
 * else its first day.
 */
internal fun gridStep(span: GridSpan, selected: LocalDate, forward: Boolean, today: LocalDate): LocalDate {
    val n = if (forward) 1L else -1L
    return if (span == GridSpan.MONTH) {
        val m = YearMonth.from(selected).plusMonths(n)
        if (YearMonth.from(today) == m) today else m.atDay(1)
    } else {
        val start = weekStartOf(selected).plusWeeks(n)
        if (!today.isBefore(start) && today.isBefore(start.plusDays(7))) today else start
    }
}

/** "Today, Mon 7 Dec", "Tomorrow, Tue 8 Dec", or "Wed 9 Dec". */
internal fun dayTitle(day: LocalDate, today: LocalDate, locale: Locale = Locale.getDefault()): String {
    val plain = day.format(DateTimeFormatter.ofPattern("EEE d MMM", locale))
    return when (ChronoUnit.DAYS.between(today, day)) {
        0L -> "Today, $plain"
        1L -> "Tomorrow, $plain"
        -1L -> "Yesterday, $plain"
        else -> plain
    }
}

/** "1 show", "5 shows". */
internal fun showCount(n: Int): String = if (n == 1) "1 show" else "$n shows"

/**
 * The calendar as one connected grid (the connected button group extended to 2D,
 * [FranklinGridCell]). Month: five or six rows of day buttons, each with its date (today on a
 * filled circle), then as many entries as fit as text (live games with a red dot), the last line
 * "+N more"; the selected day's entries in the panel beside it. Week: [WeekGrid].
 *
 * D-pad: focusing a cell selects its day; OK moves into that day's list; coming back into the grid
 * from anywhere (the header, the list) lands on the selected day. Days of other months are
 * greyed and skipped.
 */
@Composable
internal fun CalendarGrid(
    span: GridSpan,
    selected: LocalDate,
    onSelect: (LocalDate) -> Unit,
    entries: List<CalendarEntry>,
    use24h: Boolean,
    now: Long,
    /** Fresh start and Back land here: the selected day. */
    firstFocus: FocusRequester,
    status: (CalendarEntry) -> CalendarLiveStatus,
    onOpen: (CalendarEntry) -> Unit,
    onOptions: (CalendarEntry) -> Unit
) {
    if (span == GridSpan.WEEK) {
        WeekGrid(selected, onSelect, entries, use24h, now, firstFocus, status, onOpen, onOptions)
        return
    }
    val today = LocalDate.now()
    val locale = remember { Locale.getDefault() }
    val firstDow = remember(locale) { firstDayOfWeek(locale) }
    val byDay = remember(entries) {
        // On now first, then by the time it's on.
        entries.distinctBy { it.key }.groupBy { it.day }
            .mapValues { (_, l) -> l.sortedWith(compareByDescending<CalendarEntry> { isOnNow(it, now) }.thenBy { it.airMs ?: Long.MAX_VALUE }) }
    }
    val month = YearMonth.from(selected)
    val start: LocalDate
    val rows: Int
    if (span == GridSpan.WEEK) {
        start = weekStartOf(selected, locale)
        rows = 1
    } else {
        val first = month.atDay(1)
        start = weekStartOf(first, locale)
        rows = ((ChronoUnit.DAYS.between(start, first) + month.lengthOfMonth() + 6) / 7).toInt()
    }
    val cellFocus = remember { HashMap<LocalDate, FocusRequester>() }
    fun cell(day: LocalDate) = cellFocus.getOrPut(day) { FocusRequester() }
    val panelFocus = remember { FocusRequester() }
    val list = byDay[selected].orEmpty()

    Row(
        Modifier.fillMaxSize().padding(
            start = FranklinLayout.ScreenMarginHorizontal,
            end = FranklinLayout.ScreenMarginHorizontal,
            bottom = FranklinLayout.ScreenMarginBottom
        ),
        horizontalArrangement = Arrangement.spacedBy(FranklinLayout.SectionGap)
    ) {
        Column(Modifier.weight(1f).fillMaxHeight()) {
            WeekdayNames(firstDow, locale)
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    // Coming in (Down from the header, Left from the list): the selected day.
                    .focusProperties { onEnter = { runCatching { cell(selected).requestFocus() } } }
                    .focusGroup(),
                verticalArrangement = Arrangement.spacedBy(FranklinShapes.GroupGap)
            ) {
                for (r in 0 until rows) {
                    Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(FranklinShapes.GroupGap)) {
                        for (c in 0 until 7) {
                            val day = start.plusDays((r * 7 + c).toLong())
                            val inPeriod = span == GridSpan.WEEK || YearMonth.from(day) == month
                            val dayList = byDay[day].orEmpty()
                            FranklinGridCell(
                                row = r, col = c, rows = rows, cols = 7,
                                selected = day == selected,
                                enabled = inPeriod,
                                onClick = { if (dayList.isNotEmpty()) runCatching { panelFocus.requestFocus() } },
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .focusRequester(cell(day))
                                    .then(if (day == selected) Modifier.focusRequester(firstFocus) else Modifier)
                                    .then(if (day == today) Modifier.homeMark() else Modifier)
                                    .cardFocus(dayKey(day))
                                    .onFocusChanged { if (it.isFocused && day != selected) onSelect(day) }
                            ) { focused ->
                                DayCellContent(day, today, dayList, focused, inPeriod, now)
                            }
                        }
                    }
                }
            }
        }
        DayPanel(
            day = selected,
            today = today,
            entries = list,
            use24h = use24h,
            now = now,
            firstFocus = panelFocus,
            status = status,
            onOpen = onOpen,
            onOptions = onOptions,
            modifier = Modifier.width(PANEL_W).fillMaxHeight()
        )
    }
}

/** The weekday names over the grid: caption, muted, in sentence case. */
@Composable
private fun WeekdayNames(firstDow: DayOfWeek, locale: Locale) {
    Row(
        Modifier.fillMaxWidth().padding(bottom = FranklinGridCellDefaults.HeadingGap),
        horizontalArrangement = Arrangement.spacedBy(FranklinShapes.GroupGap)
    ) {
        for (d in 0 until 7) {
            Text(
                firstDow.plus(d.toLong()).getDisplayName(java.time.format.TextStyle.SHORT, locale),
                style = FranklinTheme.typography.caption,
                color = FranklinTheme.colors.onSurfaceVariant,
                maxLines = 1,
                modifier = Modifier.weight(1f).padding(start = FranklinGridCellDefaults.ContentPadding)
            )
        }
    }
}

/** A day in the grid: its date, then what's on it, as many lines as fit. */
@Composable
private fun ColumnScope.DayCellContent(
    day: LocalDate,
    today: LocalDate,
    list: List<CalendarEntry>,
    focused: Boolean,
    enabled: Boolean,
    now: Long
) {
    val colors = FranklinTheme.colors
    val type = FranklinTheme.typography
    val main = FranklinGridCellDefaults.contentColor(focused, enabled)
    val sub = FranklinGridCellDefaults.secondaryContentColor(focused, enabled)
    val past = day.isBefore(today)
    Box(Modifier.height(TODAY_DOT), contentAlignment = Alignment.CenterStart) {
        if (day == today) {
            Box(
                Modifier.size(TODAY_DOT).clip(CircleShape).background(if (focused) colors.onPrimary else colors.primary),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    day.dayOfMonth.toString(),
                    style = type.caption.copy(fontWeight = FontWeight.SemiBold),
                    color = if (focused) colors.primary else colors.onPrimary
                )
            }
        } else {
            Text(
                day.dayOfMonth.toString(),
                style = type.body.copy(fontWeight = FontWeight.SemiBold),
                color = if (past) sub else main
            )
        }
    }
    if (list.isEmpty() || !enabled) return
    Spacer(Modifier.height(FranklinGridCellDefaults.HeadingGap))
    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
        val line = with(LocalDensity.current) { type.caption.lineHeight.toDp() }
        val fit = (maxHeight / line).toInt()
        val shown = if (list.size <= fit) list else list.take((fit - 1).coerceAtLeast(0))
        Column {
            shown.forEach { e ->
                val ink = if (past) sub else main
                if (isOnNow(e, now)) LiveLine(shortName(e), ink) else Text(
                    shortName(e), style = type.caption, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
            if (shown.size < list.size && fit > 0) Text(
                "+${list.size - shown.size} more", style = type.caption, color = sub, maxLines = 1
            )
        }
    }
}

/**
 * The selected day beside the grid: a one-line section header ("Today, Mon 7 Dec" and a count),
 * then each entry as a row of one connected list (a one-column [FranklinGridCell] group), with
 * a thumbnail concentric with its row.
 */
@Composable
private fun DayPanel(
    day: LocalDate,
    today: LocalDate,
    entries: List<CalendarEntry>,
    use24h: Boolean,
    now: Long,
    firstFocus: FocusRequester,
    status: (CalendarEntry) -> CalendarLiveStatus,
    onOpen: (CalendarEntry) -> Unit,
    onOptions: (CalendarEntry) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier) {
        SectionHeader(dayTitle(day, today), if (entries.isEmpty()) null else showCount(entries.size))
        if (entries.isEmpty()) {
            Text(
                "Nothing on this day",
                style = FranklinTheme.typography.body,
                color = FranklinTheme.colors.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = FranklinGridCellDefaults.ContentPadding)
            )
            return@Column
        }
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth().keepFocusIn(right = true, down = true),
            verticalArrangement = Arrangement.spacedBy(FranklinShapes.GroupGap)
        ) {
            itemsIndexed(entries, key = { _, e -> e.key }) { i, e ->
                FranklinGridCell(
                    row = i, col = 0, rows = entries.size, cols = 1,
                    onClick = { onOpen(e) },
                    onLongClick = { onOptions(e) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(PANEL_ROW_H)
                        .then(if (i == 0) Modifier.focusRequester(firstFocus) else Modifier)
                        .cardFocus(e.key)
                ) { focused ->
                    Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                        PanelThumb(e, FranklinShapes.groupedGridCellStartInset(i, 0, entries.size, 1, FranklinGridCellDefaults.ContentPadding))
                        Spacer(Modifier.width(PANEL_THUMB_GAP))
                        PanelText(e, status(e), focused, use24h, now)
                    }
                }
            }
        }
    }
}

/** A panel row's picture: the episode still, or a game's mini scoreboard. */
@Composable
private fun PanelThumb(e: CalendarEntry, shape: androidx.compose.ui.graphics.Shape) {
    val colors = FranklinTheme.colors
    val type = FranklinTheme.typography
    Box(
        Modifier.size(PANEL_THUMB_W, PANEL_THUMB_H).clip(shape).background(colors.surfaceContainerHighest),
        contentAlignment = Alignment.Center
    ) {
        if (isMatch(e)) {
            Column(
                Modifier.fillMaxSize().background(colors.surfaceContainerHigh).padding(horizontal = FranklinGridCellDefaults.ContentPadding),
                verticalArrangement = Arrangement.Center
            ) {
                e.teams.forEach { t ->
                    Row(Modifier.fillMaxWidth()) {
                        Text(
                            t.abbr ?: t.name, style = type.caption.copy(fontWeight = FontWeight.SemiBold), color = colors.onSurface,
                            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
                        )
                        t.score?.let { Text(it, style = type.caption.copy(fontWeight = FontWeight.SemiBold), color = colors.onSurface, maxLines = 1) }
                    }
                }
            }
        } else {
            val art = when {
                e.kind == CalendarKind.GAME -> e.poster
                e.spoiler -> e.background ?: e.poster
                else -> e.episodeImage ?: e.background ?: e.poster
            }
            if (art != null) coil3.compose.AsyncImage(
                model = art, contentDescription = null,
                contentScale = if (e.kind == CalendarKind.GAME) ContentScale.Fit else ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

/** A panel row's text: the name, then when / where (a red dot first while it's on). */
@Composable
private fun androidx.compose.foundation.layout.RowScope.PanelText(
    e: CalendarEntry,
    st: CalendarLiveStatus,
    focused: Boolean,
    use24h: Boolean,
    now: Long
) {
    val type = FranklinTheme.typography
    val main = FranklinGridCellDefaults.contentColor(focused)
    val sub = FranklinGridCellDefaults.secondaryContentColor(focused)
    Column(Modifier.weight(1f)) {
        Text(
            if (isMatch(e)) e.teams.joinToString(" v ") { it.name } else e.title,
            style = type.body.copy(fontWeight = FontWeight.SemiBold), color = main,
            maxLines = 1, overflow = TextOverflow.Ellipsis
        )
        val live = isOnNow(e, now)
        val line = listOfNotNull(
            if (live && e.kind != CalendarKind.GAME) "Live" else null,
            captionOf(e, use24h).ifBlank { null },
            e.tags.firstOrNull { it != CalendarTag.ON_TV }?.label,
            when {
                st.recording -> "Rec"
                st.reminder -> "Reminder"
                else -> null
            }
        ).joinToString(" · ")
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (live) {
                FranklinLiveDot()
                Spacer(Modifier.width(FranklinShapes.NestedMinCorner))
            }
            Text(line, style = type.caption, color = sub, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

// -------------------------------------------------------------------- the week

/** A week tile: its 16:9 picture, then its name and one line. */
private val TILE_TEXT_GAP = 4.dp

/** Tiles sit [FranklinGridCellDefaults.ContentPadding] inside a 6dp cell: concentric corners. */
private val TILE_RADIUS = FranklinShapes.concentric(FranklinShapes.GroupInnerCorner, FranklinGridCellDefaults.ContentPadding)
private val TILE_SHAPE = androidx.compose.foundation.shape.RoundedCornerShape(TILE_RADIUS)

/** A chip on a tile's picture sits this far in; its corners are concentric with the picture. */
private val TILE_CHIP_INSET = FranklinShapes.NestedMinCorner
private val TILE_CHIP_SHAPE = androidx.compose.foundation.shape.RoundedCornerShape(FranklinShapes.concentric(TILE_RADIUS, TILE_CHIP_INSET))

/** The name and line under a tile's picture sit this far in, so the focus fill has room around them. */
private val TILE_CAPTION_PAD_H = 6.dp
private val TILE_CAPTION_PAD_V = 4.dp

/** Room under a scoreboard's last row. */
private val LINE_GAP = 2.dp

/** Between a week day's name and its date. */
private val DAY_HEADING_GAP = 6.dp

/** Focused, a tile's picture sits this far inside its primary fill (Paper: the white frame). */
private val TILE_FOCUS_FRAME = 2.dp
private val TILE_FOCUSED_PICTURE_SHAPE = androidx.compose.foundation.shape.RoundedCornerShape(FranklinShapes.concentric(TILE_RADIUS, TILE_FOCUS_FRAME))

/** WCAG 2.2 non-text contrast: a team's colour mark must reach 3:1 against the tile. */
private const val TEAM_MARK_MIN_CONTRAST = 3f

/**
 * [team] (the feed's brand colour) lightened, hue kept, until it reaches 3:1 against [surface]:
 * navy, purple and dark green marks otherwise vanish on the dark tile.
 */
internal fun legibleTeamColor(team: Color, surface: Color): Color {
    fun contrast(a: Color) = (maxOf(a.luminance(), surface.luminance()) + 0.05f) / (minOf(a.luminance(), surface.luminance()) + 0.05f)
    if (contrast(team) >= TEAM_MARK_MIN_CONTRAST) return team
    val hsl = FloatArray(3)
    androidx.core.graphics.ColorUtils.colorToHSL(team.toArgb(), hsl)
    var out = team
    while (hsl[2] < 1f && contrast(out) < TEAM_MARK_MIN_CONTRAST) {
        hsl[2] = (hsl[2] + 0.01f).coerceAtMost(1f)
        out = Color(androidx.core.graphics.ColorUtils.HSLToColor(hsl))
    }
    return out
}

/** A team's colour mark on a scoreboard row. */
private val TEAM_BAR_W = 3.dp
private val TEAM_BAR_H = 11.dp
private val TEAM_BAR_GAP = 5.dp

/** "9p", "9:30p", "11a" (or "21:00"): a clock short enough for a narrow day column. */
internal fun shortClock(ms: Long, use24h: Boolean): String {
    val t = java.time.Instant.ofEpochMilli(ms).atZone(java.time.ZoneId.systemDefault()).toLocalTime()
    if (use24h) return "%02d:%02d".format(t.hour, t.minute)
    val h = (t.hour % 12).let { if (it == 0) 12 else it }
    val ap = if (t.hour < 12) "a" else "p"
    return if (t.minute == 0) "$h$ap" else "$h:%02d$ap".format(t.minute)
}

/**
 * A score split for a narrow scoreboard: "142/6 (16.2 ov)" -> "142/6" and "16.2"; a Test's
 * "287 & 120/3" -> "120/3" (the innings on now); "98" -> "98".
 */
internal fun splitScore(score: String): Pair<String, String?> {
    val innings = score.substringAfterLast("&").trim()
    val main = innings.substringBefore("(").trim()
    val extra = innings.substringAfter("(", "").substringBefore(")").replace("ov", "").trim().ifBlank { null }
    return main to extra
}

/** A week day's column: wide enough for real pictures; the week scrolls across (about 4.8 days on screen). */
private val DAY_W = 184.dp

/** Between a day's tiles. */
private val TILE_GAP = 8.dp

/**
 * The week: seven tall day columns in one connected row (the month grid's cells,
 * [com.jio.franklin.ui.components.FranklinGridCellContainer]), wide enough for real pictures, so
 * the row scrolls across (Left / Right). Each day names itself ("Tue 8", or "Today" on a filled
 * circle), then shows every entry as a media tile: the 16:9 episode still (a game: a scoreboard
 * with team colours, runs and overs for cricket) with its time or a Live chip, its name and the
 * episode or how the game stands. A day's tiles scroll down. The focused tile's day is selected.
 */
@Composable
private fun WeekGrid(
    selected: LocalDate,
    onSelect: (LocalDate) -> Unit,
    entries: List<CalendarEntry>,
    use24h: Boolean,
    now: Long,
    firstFocus: FocusRequester,
    status: (CalendarEntry) -> CalendarLiveStatus,
    onOpen: (CalendarEntry) -> Unit,
    onOptions: (CalendarEntry) -> Unit
) {
    val today = LocalDate.now()
    val locale = remember { Locale.getDefault() }
    val start = weekStartOf(selected, locale)
    val days = (0 until 7).map { start.plusDays(it.toLong()) }
    val byDay = remember(entries) {
        // On now first, then by the time it's on.
        entries.distinctBy { it.key }.groupBy { it.day }
            .mapValues { (_, l) -> l.sortedWith(compareByDescending<CalendarEntry> { isOnNow(it, now) }.thenBy { it.airMs ?: Long.MAX_VALUE }) }
    }
    val firstTile = remember { HashMap<LocalDate, FocusRequester>() }
    fun first(day: LocalDate) = firstTile.getOrPut(day) { FocusRequester() }
    // Where a fresh start, Back and Down from the header land: the selected day's first tile, else
    // the nearest day after (or before) it that has one.
    val landing = (days.filter { !it.isBefore(selected) } + days.filter { it.isBefore(selected) }.reversed())
        .firstOrNull { byDay[it].orEmpty().isNotEmpty() }
    val rowState = androidx.compose.foundation.lazy.rememberLazyListState()
    // A new week (the stepper): its selected day on screen, with the day before it for context.
    androidx.compose.runtime.LaunchedEffect(start) {
        rowState.scrollToItem((days.indexOf(selected) - 1).coerceAtLeast(0))
    }
    androidx.compose.foundation.lazy.LazyRow(
        state = rowState,
        modifier = Modifier
            .fillMaxSize()
            .padding(bottom = FranklinLayout.ScreenMarginBottom)
            .focusProperties { onEnter = { landing?.let { d -> runCatching { first(d).requestFocus() } } } }
            .focusGroup(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = FranklinLayout.ScreenMarginHorizontal),
        horizontalArrangement = Arrangement.spacedBy(FranklinShapes.GroupGap)
    ) {
        items(days.size, key = { days[it].toString() }) { c ->
            val day = days[c]
            val list = byDay[day].orEmpty()
            val past = day.isBefore(today)
            com.jio.franklin.ui.components.FranklinGridCellContainer(
                row = 0, col = c, rows = 1, cols = 7,
                selected = day == selected,
                modifier = Modifier.width(DAY_W).fillMaxHeight()
            ) {
                DayHeading(day, today, locale)
                Spacer(Modifier.height(FranklinGridCellDefaults.HeadingGap))
                if (list.isEmpty()) {
                    Text(
                        "Nothing on", style = FranklinTheme.typography.caption,
                        color = FranklinTheme.colors.onSurfaceVariant, maxLines = 1
                    )
                    return@FranklinGridCellContainer
                }
                LazyColumn(
                    // Down at the end of a day stays there (no sliding into the next day).
                    modifier = Modifier.weight(1f).fillMaxWidth().keepFocusIn(down = true),
                    verticalArrangement = Arrangement.spacedBy(TILE_GAP)
                ) {
                    itemsIndexed(list, key = { _, e -> e.key }) { i, e ->
                        WeekTile(
                            e = e, use24h = use24h, now = now, st = status(e), past = past,
                            modifier = Modifier
                                .then(if (i == 0) Modifier.focusRequester(first(day)) else Modifier)
                                .then(if (i == 0 && day == landing) Modifier.focusRequester(firstFocus) else Modifier)
                                .then(if (i == 0 && day == today) Modifier.homeMark() else Modifier)
                                .cardFocus(e.key)
                                .onFocusChanged { if (it.isFocused && day != selected) onSelect(day) },
                            onClick = { onOpen(e) }, onLongClick = { onOptions(e) }
                        )
                    }
                }
            }
        }
    }
}

/** A week day's name and date: "Tue 8", or "Today" and the date on a filled circle. */
@Composable
private fun DayHeading(day: LocalDate, today: LocalDate, locale: Locale) {
    val colors = FranklinTheme.colors
    val type = FranklinTheme.typography
    val isToday = day == today
    val past = day.isBefore(today)
    Row(
        Modifier.height(TODAY_DOT),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(DAY_HEADING_GAP)
    ) {
        Text(
            if (isToday) "Today" else day.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, locale),
            style = if (isToday) type.caption.copy(fontWeight = FontWeight.SemiBold) else type.caption,
            color = if (isToday) colors.onSurface else colors.onSurfaceVariant
        )
        if (isToday) {
            Box(Modifier.size(TODAY_DOT).clip(CircleShape).background(colors.primary), contentAlignment = Alignment.Center) {
                Text(day.dayOfMonth.toString(), style = type.caption.copy(fontWeight = FontWeight.SemiBold), color = colors.onPrimary)
            }
        } else {
            Text(
                day.dayOfMonth.toString(), style = type.body.copy(fontWeight = FontWeight.SemiBold),
                color = if (past) colors.onSurfaceVariant else colors.onSurface
            )
        }
    }
}

/**
 * One entry of a week day: its 16:9 still (a game: a scoreboard) with the time or a Live / Final chip,
 * then its name and the episode (or, for a game, how it stands: "AUS need 46 off 22", or the
 * league). Focus: the media tiles' 2dp primary border.
 */
@Composable
private fun WeekTile(
    e: CalendarEntry,
    use24h: Boolean,
    now: Long,
    st: CalendarLiveStatus,
    past: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val colors = FranklinTheme.colors
    val type = FranklinTheme.typography
    val live = isOnNow(e, now)
    val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val match = isMatch(e)
    // Filled states, no rings (the month grid's and the connected buttons' language): focused, the
    // tile fills with primary under its picture (a scoreboard fills whole) and its text turns onPrimary.
    androidx.tv.material3.Surface(
        onClick = onClick,
        onLongClick = onLongClick,
        interactionSource = interaction,
        modifier = modifier.fillMaxWidth().tvPointerClick(onClick = onClick),
        shape = androidx.tv.material3.ClickableSurfaceDefaults.shape(TILE_SHAPE),
        colors = androidx.tv.material3.ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent, contentColor = colors.onSurface,
            focusedContainerColor = colors.primary, focusedContentColor = colors.onPrimary,
            pressedContainerColor = colors.primary, pressedContentColor = colors.onPrimary
        ),
        border = androidx.tv.material3.ClickableSurfaceDefaults.border(
            border = androidx.tv.material3.Border.None,
            focusedBorder = androidx.tv.material3.Border.None
        ),
        scale = androidx.tv.material3.ClickableSurfaceDefaults.scale(focusedScale = 1.0f)
    ) {
        Column {
            // Focused, the picture (or scoreboard) sits inside the tile's primary fill, a concentric
            // frame; it keeps its own dark surface, so its text stays light and readable.
            Box(
                Modifier.fillMaxWidth()
                    .then(if (focused) Modifier.padding(start = TILE_FOCUS_FRAME, top = TILE_FOCUS_FRAME, end = TILE_FOCUS_FRAME) else Modifier)
                    .aspectRatio(16f / 9f)
                    .clip(if (focused) TILE_FOCUSED_PICTURE_SHAPE else TILE_SHAPE)
                    .background(if (focused) colors.surfaceContainerHigh else colors.surfaceContainerLow)
            ) {
                if (match) {
                    Scoreboard(e, if (focused) colors.surfaceContainerHigh else colors.surfaceContainerLow, Modifier.align(Alignment.BottomStart))
                } else {
                    val art = when {
                        e.kind == CalendarKind.GAME -> null
                        e.spoiler -> e.background ?: e.poster
                        else -> e.episodeImage ?: e.background ?: e.poster
                    }
                    if (art != null) coil3.compose.AsyncImage(model = art, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    else if (e.kind == CalendarKind.GAME && e.poster != null) coil3.compose.AsyncImage(
                        model = e.poster, contentDescription = null, contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize().padding(FranklinGridCellDefaults.ContentPadding)
                    )
                }
                Row(Modifier.align(Alignment.TopStart).padding(TILE_CHIP_INSET), horizontalArrangement = Arrangement.spacedBy(TILE_CHIP_INSET)) {
                    when {
                        live -> com.jio.franklin.ui.components.FranklinBadge("Live", tone = com.jio.franklin.ui.components.FranklinBadgeTone.Live, shape = TILE_CHIP_SHAPE)
                        isFinal(e) -> com.jio.franklin.ui.components.FranklinBadge("Final", shape = TILE_CHIP_SHAPE)
                        else -> e.airMs?.takeIf { !e.streaming }?.let { com.jio.franklin.ui.components.FranklinBadge(shortClock(it, use24h), shape = TILE_CHIP_SHAPE) }
                            ?: e.tags.firstOrNull { it != CalendarTag.ON_TV }?.let {
                                com.jio.franklin.ui.components.FranklinBadge(
                                    it.label,
                                    tone = if (it == CalendarTag.NEW || it == CalendarTag.SEASON_PREMIERE || it == CalendarTag.SERIES_PREMIERE) com.jio.franklin.ui.components.FranklinBadgeTone.Accent else com.jio.franklin.ui.components.FranklinBadgeTone.Neutral,
                                    shape = TILE_CHIP_SHAPE
                                )
                            }
                    }
                    if (st.recording) com.jio.franklin.ui.components.FranklinBadge("Rec", tone = com.jio.franklin.ui.components.FranklinBadgeTone.Live, shape = TILE_CHIP_SHAPE)
                }
            }
            Column(
                Modifier.fillMaxWidth().padding(horizontal = TILE_CAPTION_PAD_H, vertical = TILE_CAPTION_PAD_V),
                verticalArrangement = Arrangement.spacedBy(TILE_TEXT_GAP / 2)
            ) {
                Text(
                    shortName(e), style = type.body.copy(fontWeight = FontWeight.SemiBold),
                    color = if (past && !focused) colors.onSurfaceVariant else FranklinGridCellDefaults.contentColor(focused),
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                Text(
                    when (e.kind) {
                        CalendarKind.GAME -> listOfNotNull(
                            if (e.live) liveState(e) else null,
                            e.note ?: e.league
                        ).firstOrNull() ?: channelOf(e).orEmpty()
                        CalendarKind.MOVIE -> e.note ?: "Movie"
                        else -> listOfNotNull(e.episodeCode, channelOf(e)).joinToString(" · ")
                    },
                    style = type.caption, color = FranklinGridCellDefaults.secondaryContentColor(focused),
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * A game's two sides on a week tile, along the bottom (the chip sits at the top): each team's
 * colour (made legible on [surface]), its short name and its score; cricket's overs muted after
 * the runs. A finished game's loser is dimmed. Always light text on the scoreboard's own surface.
 */
@Composable
private fun Scoreboard(e: CalendarEntry, surface: Color, modifier: Modifier) {
    val colors = FranklinTheme.colors
    val type = FranklinTheme.typography
    val bold = type.caption.copy(fontWeight = FontWeight.SemiBold)
    val nums = e.teams.map { t -> t.score?.let { splitScore(it).first.substringBefore("/").toDoubleOrNull() } }
    Column(
        modifier.fillMaxWidth().padding(
            start = FranklinGridCellDefaults.ContentPadding,
            end = FranklinGridCellDefaults.ContentPadding,
            bottom = TILE_CHIP_INSET + LINE_GAP
        )
    ) {
        e.teams.forEachIndexed { i, t ->
            val mine = nums.getOrNull(i)
            val other = nums.getOrNull(1 - i)
            val lost = isFinal(e) && mine != null && other != null && mine < other
            val ink = if (lost) colors.onSurfaceVariant else colors.onSurface
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(TEAM_BAR_W, TEAM_BAR_H).clip(androidx.compose.foundation.shape.RoundedCornerShape(TEAM_BAR_W))
                        .background(t.color?.let { legibleTeamColor(Color(it).copy(alpha = 1f), surface) } ?: colors.outlineStrong)
                )
                Spacer(Modifier.width(TEAM_BAR_GAP))
                // No score yet: the team's name has the room.
                Text(
                    if (t.score == null) t.name else t.abbr ?: t.name, style = bold, color = ink,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
                )
                t.score?.let { s ->
                    val (main, overs) = splitScore(s)
                    Text(main, style = bold, color = ink, maxLines = 1)
                    if (overs != null) Text(" $overs", style = type.caption, color = colors.onSurfaceVariant, maxLines = 1)
                }
            }
        }
    }
}

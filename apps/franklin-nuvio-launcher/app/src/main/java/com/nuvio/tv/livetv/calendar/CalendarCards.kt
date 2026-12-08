package com.nuvio.tv.livetv.calendar

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.jio.franklin.ui.components.FranklinBadge
import com.jio.franklin.ui.components.FranklinBadgeTone
import com.jio.franklin.ui.components.FranklinLiveDot
import com.jio.franklin.ui.components.FranklinPosterAspect
import com.jio.franklin.ui.components.FranklinPosterCard
import com.jio.franklin.ui.components.tvPointerClick
import com.jio.franklin.ui.theme.FranklinShapes
import com.jio.franklin.ui.theme.FranklinTheme
import com.nuvio.tv.livetv.ui.formatClock
import java.time.LocalDate

/** Landscape entry cards (Agenda rows): 192 x 108dp. */
internal val ENTRY_CARD_W = 192.dp

/** Space between chips, and between a live dot and its text. */
private val CHIP_GAP = FranklinShapes.NestedMinCorner
/** A game card's padding, the same on every side so its chips stay concentric with it (16 - 8 = 8). */
private val MATCH_PAD = 8.dp
/** A game card's rows: the league line (a chip's height), then each team. */
private val MATCH_TOP_H = 18.dp
private val TEAM_ROW_H = 22.dp
private val TEAM_LOGO = 20.dp
private val MATCH_ROW_GAP = 3.dp
/** A league logo on a game card without both teams; lifted clear of the title in the fade. */
private val LEAGUE_LOGO = 44.dp
private val LEAGUE_LOGO_LIFT = 24.dp
/** Media tile outline and focus ring (FranklinPosterCard's). */
private val TILE_OUTLINE = 1.dp
private val TILE_FOCUS = 2.dp
/** The info strip under the header: its title line and text width. */
private val INFO_TITLE_H = 24.dp
private val INFO_TEXT_W = 560.dp
private val INFO_LINE_GAP = 2.dp
/** The agenda's date: today's circle, and the gap between its lines. */
private val AGENDA_DAY_DOT = 30.dp
private val AGENDA_LINE_GAP = 3.dp

/** On right now: a live game, or an episode inside its air slot. */
internal fun isOnNow(e: CalendarEntry, now: Long): Boolean {
    val airMs = e.airMs
    return e.live || (airMs != null && now in airMs until airMs + (e.runtimeMin ?: 30) * 60_000L)
}

/** A game with both teams known (drawn as a scoreboard instead of a picture). */
internal fun isMatch(e: CalendarEntry): Boolean = e.kind == CalendarKind.GAME && e.teams.size == 2

/** A game that has finished ("Final", "Final · 3–2"). */
internal fun isFinal(e: CalendarEntry): Boolean = !e.live && e.score?.startsWith("Final") == true

/** The clock time it airs, when it has one (not for streaming drops). */
internal fun clockOf(e: CalendarEntry, use24h: Boolean): String? =
    e.airMs?.takeIf { !e.streaming }?.let { formatClock(it, use24h) }

/** Where it's on: your guide's channel, else its network or service. */
internal fun channelOf(e: CalendarEntry): String? = e.guide?.channelName ?: e.network

/** The short name of a game in dense places (a grid cell): "LAL v BOS". */
internal fun shortName(e: CalendarEntry): String =
    if (isMatch(e)) e.teams.joinToString(" v ") { it.abbr ?: it.name } else e.title

/** A live game's state after its scores ("Q4 2:41"), from "Live · 98–102 · Q4 2:41". */
internal fun liveState(e: CalendarEntry): String? {
    val parts = e.score?.split(" · ") ?: return null
    val hasScores = e.teams.any { it.score != null }
    return parts.drop(if (hasScores) 2 else 1).joinToString(" · ").ifBlank { null }
}

/** The line under a title: "9:00 PM · S2 · E4 · FX", "At home · In theaters Mar 20", "NBA · 7:30 PM". */
internal fun captionOf(e: CalendarEntry, use24h: Boolean): String = when (e.kind) {
    CalendarKind.GAME -> listOfNotNull(
        if (e.live) liveState(e) ?: "Live" else if (isFinal(e)) "Final" else clockOf(e, use24h),
        e.note ?: e.league,
        channelOf(e)
    ).joinToString(" · ")
    CalendarKind.MOVIE -> listOfNotNull(
        clockOf(e, use24h).takeIf { CalendarTag.ON_TV in e.tags },
        e.note ?: "Movie"
    ).joinToString(" · ")
    else -> listOfNotNull(clockOf(e, use24h), e.episodeCode, channelOf(e)).joinToString(" · ")
}

/** The one badge a card shows: Live first, then its tag, then Watched. */
@Composable
internal fun EntryBadge(e: CalendarEntry, now: Long) {
    when {
        isOnNow(e, now) -> FranklinBadge("Live", tone = FranklinBadgeTone.Live)
        e.tags.firstOrNull { it != CalendarTag.ON_TV } != null -> TagBadge(e.tags.first { it != CalendarTag.ON_TV })
        e.watched -> FranklinBadge("Watched")
        else -> Unit
    }
}

/** A Calendar tag as a badge, in sentence case. */
@Composable
internal fun TagBadge(tag: CalendarTag) {
    val tone = when (tag) {
        CalendarTag.NEW, CalendarTag.SERIES_PREMIERE, CalendarTag.SEASON_PREMIERE -> FranklinBadgeTone.Accent
        CalendarTag.AT_HOME -> FranklinBadgeTone.Success
        else -> FranklinBadgeTone.Neutral
    }
    FranklinBadge(tag.label, tone = tone)
}

/**
 * One entry as a landscape card. Episodes and movies: [FranklinPosterCard] (art, title and the
 * caption line in the bottom fade, one badge top-right). Games with both teams: [MatchCard].
 */
@Composable
internal fun EntryCard(
    e: CalendarEntry,
    use24h: Boolean,
    now: Long,
    st: CalendarLiveStatus,
    modifier: Modifier = Modifier,
    onFocus: () -> Unit = {},
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val m = modifier.width(ENTRY_CARD_W).onFocusChanged { if (it.isFocused) onFocus() }
    if (isMatch(e)) {
        MatchCard(e, use24h, st, m, onClick, onLongClick)
        return
    }
    FranklinPosterCard(
        title = e.title,
        caption = captionOf(e, use24h),
        aspectRatio = FranklinPosterAspect.Landscape,
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = m,
        badge = {
            Row(horizontalArrangement = Arrangement.spacedBy(CHIP_GAP)) {
                if (st != CalendarLiveStatus()) LiveBadges(st, compact = true)
                EntryBadge(e, now)
            }
        }
    ) {
        val art = when {
            e.kind == CalendarKind.GAME -> null
            e.spoiler -> e.background ?: e.poster
            else -> e.episodeImage ?: e.background ?: e.poster
        }
        if (art != null) {
            coil3.compose.AsyncImage(model = art, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else if (e.kind == CalendarKind.GAME && e.poster != null) {
            // A game without both teams (a race, a tournament day): its league's logo.
            coil3.compose.AsyncImage(
                model = e.poster, contentDescription = null, contentScale = ContentScale.Fit,
                modifier = Modifier.align(Alignment.Center).padding(bottom = LEAGUE_LOGO_LIFT).size(LEAGUE_LOGO)
            )
        }
    }
}

/**
 * A game as a scoreboard card, the same size, surface and focus as [FranklinPosterCard]: the
 * league and a Live / Final badge, each team (logo, name, score), then the state or start time
 * and the channel. The loser of a finished game is dimmed.
 */
@Composable
internal fun MatchCard(
    e: CalendarEntry,
    use24h: Boolean,
    st: CalendarLiveStatus,
    modifier: Modifier,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val c = FranklinTheme.colors
    val type = FranklinTheme.typography
    Surface(
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = modifier.height(ENTRY_CARD_W * 9f / 16f).tvPointerClick(onClick = onClick),
        shape = ClickableSurfaceDefaults.shape(FranklinShapes.MediaCard),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = c.surfaceContainer, contentColor = c.onSurface,
            focusedContainerColor = c.surfaceContainer, focusedContentColor = c.onSurface
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(BorderStroke(TILE_OUTLINE, c.outline)),
            focusedBorder = Border(BorderStroke(TILE_FOCUS, c.primary))
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f)
    ) {
        Column(Modifier.fillMaxSize().padding(MATCH_PAD), verticalArrangement = Arrangement.spacedBy(MATCH_ROW_GAP)) {
            Row(Modifier.fillMaxWidth().height(MATCH_TOP_H), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    e.note ?: e.league.orEmpty(), style = type.caption, color = c.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
                )
                if (st.recording || st.series) { LiveBadges(st, compact = true); Spacer(Modifier.width(CHIP_GAP)) }
                when {
                    e.live -> FranklinBadge("Live", tone = FranklinBadgeTone.Live)
                    isFinal(e) -> FranklinBadge("Final")
                    else -> Unit
                }
            }
            val sa = e.teams[0].score?.let { splitScore(it).first.substringBefore("/").toDoubleOrNull() }
            val sb = e.teams[1].score?.let { splitScore(it).first.substringBefore("/").toDoubleOrNull() }
            e.teams.forEachIndexed { i, t ->
                val mine = if (i == 0) sa else sb
                val other = if (i == 0) sb else sa
                TeamLine(t, dim = isFinal(e) && mine != null && other != null && mine < other)
            }
            Spacer(Modifier.weight(1f))
            Text(
                listOfNotNull(
                    if (e.live) liveState(e) else if (isFinal(e)) null else clockOf(e, use24h) ?: "All day",
                    channelOf(e)
                ).joinToString(" · "),
                style = type.caption, color = c.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** A team in a game: its logo (or its colour with its letters), name and score. */
@Composable
private fun TeamLine(t: CalendarTeam, dim: Boolean) {
    val c = FranklinTheme.colors
    val type = FranklinTheme.typography
    val ink = if (dim) c.onSurfaceVariant else c.onSurface
    Row(Modifier.fillMaxWidth().height(TEAM_ROW_H), verticalAlignment = Alignment.CenterVertically) {
        TeamMark(t, TEAM_LOGO)
        Spacer(Modifier.width(MATCH_PAD))
        Text(
            t.name, style = type.body.copy(fontWeight = FontWeight.SemiBold), color = ink,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
        )
        // Cricket: the runs big, the overs muted ("142/6  16.2"); a long score steps down a size.
        t.score?.let { sc ->
            val (main, overs) = splitScore(sc)
            Text(main, style = if (main.length <= 4) type.headline else type.rowTitleFocused, color = ink, maxLines = 1)
            if (overs != null) Text(" $overs", style = type.caption, color = FranklinTheme.colors.onSurfaceVariant, maxLines = 1)
        }
    }
}

/** A team's logo, or a circle in its colour with its short name. */
@Composable
internal fun TeamMark(t: CalendarTeam, size: Dp) {
    if (t.logo != null) {
        com.nuvio.tv.livetv.sports.SportsLogoImage(t.logo, size, t.name, Modifier.size(size))
    } else {
        Box(
            Modifier.size(size).clip(CircleShape).background(t.color?.let { Color(it).copy(alpha = 1f) } ?: FranklinTheme.colors.surfaceContainerHighest),
            contentAlignment = Alignment.Center
        ) {
            Text(
                (t.abbr ?: t.name).take(if (size < AGENDA_DAY_DOT) 2 else 3),
                style = FranklinTheme.typography.caption.copy(fontWeight = FontWeight.SemiBold),
                color = FranklinTheme.colors.onSurface, maxLines = 1
            )
        }
    }
}

/**
 * The highlighted entry under the header row (Agenda, Airing today, Following): its name and one
 * badge, the episode and when, and one line about it. A fixed 64dp, so the rows under it never
 * jump as the highlight moves.
 */
@Composable
internal fun InfoStrip(e: CalendarEntry, st: CalendarLiveStatus, now: Long, use24h: Boolean, modifier: Modifier = Modifier) {
    val c = FranklinTheme.colors
    val type = FranklinTheme.typography
    val today = LocalDate.now()
    val plain = e.key.startsWith("follow|")
    Column(modifier.fillMaxWidth().height(INFO_STRIP_H), verticalArrangement = Arrangement.spacedBy(INFO_LINE_GAP)) {
        Row(Modifier.height(INFO_TITLE_H), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(MATCH_PAD)) {
            Text(
                if (isMatch(e)) e.teams.joinToString(" v ") { it.name } else e.title,
                style = type.headline, color = c.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            if (!plain) EntryBadge(e, now)
            if (st != CalendarLiveStatus()) LiveBadges(st, compact = true)
        }
        val what = if (plain) e.note.orEmpty() else when (e.kind) {
            CalendarKind.GAME -> listOfNotNull(e.league, e.note, if (e.live) liveState(e) else e.score).joinToString(" · ")
            CalendarKind.MOVIE -> e.note ?: if (CalendarTag.AT_HOME in e.tags) "Out to watch at home" else "Movie"
            else -> listOfNotNull(e.episodeCode, seasonDrop(e), if (e.spoiler) "Title hidden: you're not there yet" else e.episodeTitle).joinToString(" · ")
        }
        val whenLine = if (plain) null else listOfNotNull(
            dayWord(e.day, today) + (clockOf(e, use24h)?.let { " $it" } ?: if (e.streaming && e.kind == CalendarKind.EPISODE) " · Streaming" else ""),
            channelOf(e),
            e.runtimeMin?.let { "$it min" }
        ).joinToString(" · ")
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (what.isNotBlank()) Text(what, style = type.body, color = c.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            if (whenLine != null) Text(
                (if (what.isNotBlank()) "  ·  " else "") + whenLine,
                style = type.body, color = c.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
        val about = e.description?.takeIf { !e.spoiler && it.isNotBlank() }
        if (about != null) Text(
            about, style = type.body, color = c.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.width(INFO_TEXT_W)
        )
    }
}

internal val INFO_STRIP_H = 64.dp

/** The Agenda's date down the left: weekday (or Today), the day, the month; today's day on a filled circle. */
@Composable
internal fun AgendaDate(day: LocalDate, today: LocalDate, modifier: Modifier = Modifier) {
    val c = FranklinTheme.colors
    val type = FranklinTheme.typography
    val locale = java.util.Locale.getDefault()
    val isToday = day == today
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(AGENDA_LINE_GAP)) {
        Text(
            if (isToday) "Today" else day.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, locale),
            style = if (isToday) type.caption.copy(fontWeight = FontWeight.SemiBold) else type.caption,
            color = if (isToday) c.onSurface else c.onSurfaceVariant
        )
        Box(
            Modifier.size(AGENDA_DAY_DOT).then(if (isToday) Modifier.clip(CircleShape).background(c.primary) else Modifier),
            contentAlignment = Alignment.Center
        ) {
            Text(
                day.dayOfMonth.toString(),
                style = if (isToday) type.rowTitleFocused else type.headline,
                color = if (isToday) c.onPrimary else c.onSurface
            )
        }
        Text(
            day.month.getDisplayName(java.time.format.TextStyle.SHORT, locale) + if (day.year != today.year) " ${day.year}" else "",
            style = type.caption, color = c.onSurfaceVariant
        )
    }
}

/** The live dot plus a short line, for dense rows. */
@Composable
internal fun LiveLine(text: String, color: Color, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(CHIP_GAP)) {
        FranklinLiveDot()
        Text(text, style = FranklinTheme.typography.caption.copy(fontWeight = FontWeight.SemiBold), color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * A section's one-line header, the launcher's row-header pattern (Home rows, Discover): the title
 * in the section-title style (sidebarLabel SemiBold) on the left, a muted caption count on the
 * right ("5 shows"). It sits the grid's cell padding in, so it lines up with the cells' text.
 */
@Composable
internal fun SectionHeader(
    title: String,
    count: String?,
    modifier: Modifier = Modifier,
    // Inside a grid cell the header lines up with the cell's content; over a poster row, with the posters (0).
    inset: Dp = com.jio.franklin.ui.components.FranklinGridCellDefaults.ContentPadding
) {
    Row(
        modifier
            .fillMaxWidth()
            .padding(
                start = inset,
                end = inset,
                bottom = com.jio.franklin.ui.components.FranklinGridCellDefaults.HeadingGap
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            title,
            style = FranklinTheme.typography.sidebarLabel.copy(fontWeight = FontWeight.SemiBold),
            color = FranklinTheme.colors.onSurface,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (count != null) Text(count, style = FranklinTheme.typography.caption, color = FranklinTheme.colors.onSurfaceVariant, maxLines = 1)
    }
}

/** A poster's chips and bell sit this far in from its corner (badge corners stay concentric). */
private val POSTER_INSET = 8.dp
/** The bell mark on a followed show's poster, and its icon. */
private val BELL_SIZE = 20.dp
private val BELL_ICON = 12.dp
/** Between a poster and its name under it. */
private val POSTER_TEXT_GAP = 6.dp

/**
 * Airing today and Following (the v1 layout people liked): a 2:3 poster on the launcher's media
 * tile surface (MediaCard corners, 1dp outline, 2dp primary focus ring, no scale) with its time and
 * one tag as chips top-left and the bell top-right, then its name and one line under it, outside
 * the picture, so posters stay clean. [FranklinPosterCard] puts the name inside the picture,
 * which this grid deliberately doesn't.
 */
@Composable
internal fun PosterTile(
    title: String,
    caption: String,
    poster: String?,
    bell: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    chips: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {}
) {
    val c = FranklinTheme.colors
    val type = FranklinTheme.typography
    Column(modifier, verticalArrangement = Arrangement.spacedBy(POSTER_TEXT_GAP)) {
        Surface(
            onClick = onClick,
            onLongClick = onLongClick,
            modifier = Modifier.fillMaxWidth().aspectRatio(2f / 3f).tvPointerClick(onClick = onClick),
            shape = ClickableSurfaceDefaults.shape(FranklinShapes.MediaCard),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = c.surfaceContainer, contentColor = c.onSurface,
                focusedContainerColor = c.surfaceContainer, focusedContentColor = c.onSurface
            ),
            border = ClickableSurfaceDefaults.border(
                border = Border(BorderStroke(TILE_OUTLINE, c.outline)),
                focusedBorder = Border(BorderStroke(TILE_FOCUS, c.primary))
            ),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f)
        ) {
            Box(Modifier.fillMaxSize()) {
                if (poster != null) {
                    coil3.compose.AsyncImage(model = poster, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                } else {
                    Text(
                        title, style = type.body.copy(fontWeight = FontWeight.SemiBold), color = c.onSurfaceVariant,
                        maxLines = 3, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.align(Alignment.Center).padding(POSTER_INSET)
                    )
                }
                Row(
                    Modifier.align(Alignment.TopStart).fillMaxWidth().padding(POSTER_INSET),
                    horizontalArrangement = Arrangement.spacedBy(CHIP_GAP),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    chips()
                    Spacer(Modifier.weight(1f))
                    if (bell) Box(
                        Modifier.size(BELL_SIZE).clip(CircleShape).background(c.secondaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        androidx.tv.material3.Icon(
                            androidx.compose.material.icons.Icons.Rounded.Notifications, contentDescription = "Bell on",
                            tint = c.onSecondaryContainer, modifier = Modifier.size(BELL_ICON)
                        )
                    }
                }
            }
        }
        Column {
            Text(title, style = type.body.copy(fontWeight = FontWeight.SemiBold), color = c.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (caption.isNotBlank()) Text(caption, style = type.caption, color = c.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/**
 * The highlighted entry's wide picture behind the top of the page (top right), fading into the
 * page to the left and the bottom, as in v1. The gradients are alpha masks on the picture, not
 * colours: it blends into whatever background the launcher has.
 */
@Composable
internal fun HeroBackdrop(e: CalendarEntry?, height: Dp) {
    val art = when {
        e == null || e.kind == CalendarKind.GAME -> null
        e.spoiler -> e.background
        else -> e.background ?: e.episodeImage
    }
    Box(Modifier.fillMaxWidth().height(height)) {
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .fillMaxWidth(BACKDROP_WIDTH)
                .fillMaxHeight()
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    drawRect(
                        Brush.horizontalGradient(0f to Color.Transparent, 0.5f to Color.Black),
                        blendMode = BlendMode.DstIn
                    )
                    drawRect(
                        Brush.verticalGradient(0f to Color.Black, 0.45f to Color.Black, 1f to Color.Transparent),
                        blendMode = BlendMode.DstIn
                    )
                }
        ) {
            androidx.compose.animation.Crossfade(
                targetState = art,
                animationSpec = com.jio.franklin.ui.motion.FranklinMotion.defaultEffects(),
                label = "calendarBackdrop"
            ) { url ->
                if (url != null) coil3.compose.AsyncImage(
                    model = url, contentDescription = null, contentScale = ContentScale.Crop,
                    alignment = Alignment.TopCenter, modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}

/** The backdrop covers this much of the width, from the right. */
private const val BACKDROP_WIDTH = 0.62f

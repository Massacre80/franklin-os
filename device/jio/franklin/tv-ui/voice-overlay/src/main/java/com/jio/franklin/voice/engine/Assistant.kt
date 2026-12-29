package com.jio.franklin.voice.engine

import android.content.Context
import android.os.CancellationSignal
import android.os.SystemClock
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import java.text.DateFormat
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.Calendar
import java.util.Date
import java.util.Locale

sealed interface Outcome {
    data class Show(val answer: Answer) : Outcome
    /** Do it and close: tune, resume, open an app or a settings page. */
    data class Act(val action: AssistAction.Launch) : Outcome
    data object Dismiss : Outcome
    data class Fail(val kind: ErrorKind) : Outcome
}

/** Turns a [Command] into an [Outcome], using only data that is really on the box. Runs off the main thread. */
class Assistant(context: Context) {

    val launcher = LauncherSource(context)
    val apps = AppIndex(context)
    val device = DeviceActions(context)
    private val global = GlobalSearchSource(context) { launcher.homePackage }

    @Volatile private var cachedIdle: Pair<List<Chip>, List<Chip>>? = null
    @Volatile private var cachedIdleAtMs: Long = 0L

    fun destroy() {
        apps.destroy()
    }

    fun thinkingText(cmd: Command, query: String): AnnotatedString = when (cmd) {
        is Command.Live -> when {
            cmd.group != null -> bold("Finding live ", cmd.group, " channels…")
            else -> bold("Finding ", cmd.query ?: query, " in Live TV…")
        }
        is Command.WhatsOn -> if (cmd.channel != null) bold("Checking what's on ", cmd.channel, "…")
            else AnnotatedString("Checking what's on now…")
        is Command.Continue -> AnnotatedString("Checking Continue Watching…")
        is Command.Calendar -> if (cmd.title != null) bold("Checking schedule for ", cmd.title, "…")
            else AnnotatedString("Checking the TV guide & calendar…")
        is Command.Search -> if (cmd.app != null && apps.match(cmd.app) != null) bold("Searching ", appTitle(cmd.app), " for ", cmd.query, "…")
            else bold("Searching for ", cmd.query, "…")
        is Command.Play -> bold("Looking for ", cmd.what, "…")
        is Command.OpenApp -> bold("Opening ", cmd.name, "…")
        else -> AnnotatedString("One moment…")
    }

    suspend fun run(
        cmd: Command,
        query: String,
        hypotheses: List<String> = listOf(query),
        onPartial: ((Answer) -> Unit)? = null,
    ): Outcome = when (cmd) {
        Command.Dismiss -> Outcome.Dismiss
        Command.Help -> Outcome.Show(help(query))
        is Command.Volume -> volume(cmd, query)
        is Command.Media -> media(cmd, query)
        is Command.Settings -> Outcome.Act(AssistAction.Launch(device.settingsIntent(cmd.page)))
        Command.PairRemote -> Outcome.Act(AssistAction.Launch(device.pairRemoteIntent()))
        Command.Guide -> launcher.guideIntent()?.let { Outcome.Act(AssistAction.Launch(it)) }
            ?: Outcome.Show(note(query, "Live TV isn't set up on this box yet."))
        is Command.Live -> live(cmd, query, hypotheses)
        is Command.WhatsOn -> whatsOn(cmd, query)
        is Command.Continue -> continueWatching(cmd, query)
        is Command.Calendar -> calendar(cmd, query)
        is Command.OpenApp -> openApp(cmd, query, hypotheses, onPartial)
        is Command.Play -> play(cmd, query, hypotheses, onPartial)
        is Command.Search -> search(cmd, query, onPartial)
    }

    // ---- Device ---------------------------------------------------------------------------

    private fun volume(cmd: Command.Volume, query: String): Outcome {
        val level = device.volume(cmd.op, cmd.level)
        val text = if (level == null) AnnotatedString("Sound is muted.")
        else bold("Volume ", "${level.first} of ${level.second}", ".")
        return Outcome.Show(Answer(query, text, historyTitle = query.cap(), historySubtitle = text.text, autoDismissMs = 1600))
    }

    private fun media(cmd: Command.Media, query: String): Outcome {
        device.media(cmd.key)
        val word = when (cmd.key) {
            MediaOp.Play -> "Playing"; MediaOp.Pause -> "Paused"; MediaOp.Stop -> "Stopped"
            MediaOp.Next -> "Skipped ahead"; MediaOp.Previous -> "Went back"
            MediaOp.Rewind -> "Rewinding"; MediaOp.FastForward -> "Fast-forwarding"
        }
        return Outcome.Show(Answer(query, bold("", word, "."), historyTitle = query.cap(), historySubtitle = "$word.", autoDismissMs = 1200))
    }

    // ---- Live TV --------------------------------------------------------------------------

    private fun live(cmd: Command.Live, query: String, hypotheses: List<String> = listOf(query)): Outcome {
        if (launcher.authority == null) return Outcome.Show(note(query, "Live TV isn't set up on this box yet."))
        val group = cmd.group
        if (group != null) {
            val channels = launcher.live(group = group, limit = 16)
            if (channels.isEmpty()) {
                return Outcome.Show(note(query, "I couldn't find any $group channels in Live TV.", guideChip()))
            }
            val first = channels.first()
            val others = channels.size - 1
            val text = buildAnnotatedString {
                append(first.title); append(" is live")
                first.nowTitle?.let { append(" with "); withStyle(BOLD) { append(it) } }
                append(". ")
                if (others > 0) append("${count(others).cap()} more $group channel${if (others == 1) " is" else "s are"} on now.")
            }
            val alt = if (group == "sports") "news" else "sports"
            val altChip = Chip("${alt.cap()} instead", AssistAction.Ask("play $alt"))
            return Outcome.Show(
                Answer(
                    query, text, channels.map(::liveTile),
                    followUps = listOfNotNull(guideChip(), altChip),
                    historyTitle = query.cap(), historySubtitle = "${first.title} · ${channels.size} channel${if (channels.size == 1) "" else "s"}",
                )
            )
        }
        val q = cmd.query?.trim().orEmpty()
        var channels = launcher.live(q = q, limit = 16)
        // If primary speech transcript missed a channel name, try secondary recognition hypotheses.
        if (channels.isEmpty() && hypotheses.size > 1) {
            for (alt in hypotheses.drop(1)) {
                val altCmd = CommandParser.parse(alt)
                val altQ = (altCmd as? Command.Live)?.query ?: alt
                val altHits = launcher.live(q = altQ, limit = 16)
                if (altHits.isNotEmpty()) {
                    channels = altHits
                    break
                }
            }
        }
        val exact = channels.firstOrNull { it.channelNumber?.toString() == q || AppIndex.key(it.title) == AppIndex.key(q) }
        if (cmd.tune && (exact != null || channels.size == 1)) {
            val target = exact ?: channels.first()
            target.intent?.let { return Outcome.Act(AssistAction.Launch(it)) }
        }
        if (channels.isEmpty()) return Outcome.Show(note(query, "There's no channel called “$q” in Live TV.", guideChip(), searchChip(q)))
        return Outcome.Show(
            Answer(
                query, bold("Found ", count(channels.size, "channel"), " for “$q”."), channels.map(::liveTile),
                followUps = listOfNotNull(guideChip()), historyTitle = query.cap(), historySubtitle = "${channels.size} channels",
            )
        )
    }

    private fun rangeBounds(range: CalendarRange): Triple<Long, Long, String> {
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        fun at(d: LocalDate, t: LocalTime) = d.atTime(t).atZone(zone).toInstant().toEpochMilli()
        val now = System.currentTimeMillis()
        return when (range) {
            CalendarRange.Today -> Triple(now - 3_600_000L, at(today.plusDays(1), LocalTime.MIN), "today")
            CalendarRange.Tonight -> Triple(maxOf(at(today, LocalTime.of(17, 0)), now - 3_600_000L), at(today.plusDays(1), LocalTime.of(4, 0)), "tonight")
            CalendarRange.Tomorrow -> Triple(at(today.plusDays(1), LocalTime.MIN), at(today.plusDays(2), LocalTime.MIN), "tomorrow")
            CalendarRange.Week -> Triple(now - 3_600_000L, now + 7 * 86_400_000L, "this week")
        }
    }

    private fun whatsOn(cmd: Command.WhatsOn, query: String): Outcome {
        if (launcher.authority == null) return Outcome.Show(note(query, "Live TV isn't set up on this box yet."))
        val bounds = cmd.range?.let(::rangeBounds)
        val channels = if (bounds != null) {
            launcher.live(q = cmd.channel, nowOnly = false, fromMs = bounds.first, toMs = bounds.second, limit = 16)
        } else {
            launcher.live(q = cmd.channel, nowOnly = true, limit = 16)
        }
        if (channels.isEmpty()) {
            val whenText = bounds?.third ?: "right now"
            val msg = if (cmd.channel != null) "I don't have a guide listing for “${cmd.channel}” $whenText."
            else "There's no guide information for your channels $whenText."
            return Outcome.Show(note(query, msg, guideChip(), cmd.channel?.let(::searchChip)))
        }
        val first = channels.first()
        val text = buildAnnotatedString {
            append(first.title)
            if (first.airMs != null && first.airMs > System.currentTimeMillis()) {
                append(" airs ")
                withStyle(BOLD) { append(first.nowTitle ?: "a programme") }
                append(" ${dayTime(first.airMs)}.")
            } else {
                append(" is showing ")
                withStyle(BOLD) { append(first.nowTitle ?: "a live programme") }
                first.nowEndMs?.let { append(" until ${time(it)}") }
                append(".")
            }
            if (cmd.channel == null && channels.size > 1) append(" Here's what else is on.")
        }
        return Outcome.Show(
            Answer(
                query, text, channels.map(::liveTile), followUps = listOfNotNull(guideChip()),
                historyTitle = query.cap(), historySubtitle = "${first.title} · ${first.nowTitle ?: "Live"}",
            )
        )
    }

    // ---- Library --------------------------------------------------------------------------

    private fun continueWatching(cmd: Command.Continue, query: String): Outcome {
        if (launcher.authority == null) return Outcome.Fail(ErrorKind.NotHeard)
        val items = launcher.continueWatching(q = cmd.title, limit = 12)
        if (cmd.title != null) {
            items.firstOrNull()?.intent?.let { return Outcome.Act(AssistAction.Launch(it)) }
            return Outcome.Show(note(query, "Nothing in Continue Watching matches “${cmd.title}”.", searchChip(cmd.title)))
        }
        if (items.isEmpty()) return Outcome.Show(note(query, "There's nothing to continue right now."))
        val first = items.first()
        val text = buildAnnotatedString {
            append("Pick up "); withStyle(BOLD) { append(first.title) }
            first.subtitle?.let { append(" — $it") }
            append(".")
        }
        return Outcome.Show(Answer(query, text, items.map(::posterTile), historyTitle = query.cap(), historySubtitle = "${items.size} to continue"))
    }

    private suspend fun calendar(cmd: Command.Calendar, query: String): Outcome = coroutineScope {
        if (launcher.authority == null) return@coroutineScope Outcome.Fail(ErrorKind.NotHeard)
        val (from, to, label) = rangeBounds(cmd.range)
        val calDeferred = async { launcher.calendar(from, to, q = cmd.title, limit = 20) }
        // Also search Live TV EPG for time-qualified queries ("when is cricket on?", "what's on tonight").
        val epgDeferred = async {
            if (cmd.title != null || cmd.range == CalendarRange.Tonight) {
                launcher.live(q = cmd.title, nowOnly = false, fromMs = from, toMs = to, limit = 12)
            } else {
                emptyList()
            }
        }
        val items = calDeferred.await()
        val epgItems = epgDeferred.await()
        if (items.isEmpty() && epgItems.isEmpty()) {
            val msg = if (cmd.title != null) "I don't see “${cmd.title}” on Live TV or your calendar $label."
            else "Nothing new is airing $label from your channels or shows."
            val week = if (cmd.range != CalendarRange.Week && cmd.title == null) Chip("This week", AssistAction.Ask("new episodes this week")) else null
            return@coroutineScope Outcome.Show(note(query, msg, week, guideChip(), cmd.title?.let(::searchChip)))
        }
        if (items.isEmpty() && epgItems.isNotEmpty()) {
            val first = epgItems.first()
            val text = buildAnnotatedString {
                withStyle(BOLD) { append(first.nowTitle ?: first.title) }
                append(" on ${first.title}")
                first.airMs?.let { append(" · ${dayTime(it)}") }
                append(".")
            }
            return@coroutineScope Outcome.Show(
                Answer(
                    query, text, epgItems.map(::liveTile), followUps = listOfNotNull(guideChip()),
                    historyTitle = query.cap(), historySubtitle = "${epgItems.size} on Live TV",
                )
            )
        }
        val text = if (cmd.title != null) {
            val e = items.first()
            buildAnnotatedString {
                withStyle(BOLD) { append(e.title) }
                e.nowTitle?.let { append(" · $it") }
                append(" airs ")
                withStyle(BOLD) { append(e.airMs?.let(::dayTime) ?: "soon") }
                append(".")
            }
        } else bold("", count(items.size, "new episode"), " ${if (items.size == 1) "airs" else "air"} $label.")
        val week = if (cmd.range != CalendarRange.Week) Chip("This week", AssistAction.Ask("new episodes this week")) else null
        val combinedTiles = items.map(::posterTile) + epgItems.take(6).map(::liveTile)
        Outcome.Show(
            Answer(
                query, text, combinedTiles,
                followUps = listOfNotNull(week, guideChip()),
                historyTitle = query.cap(), historySubtitle = "${items.size} episodes $label",
            )
        )
    }

    // ---- Apps, play, search ----------------------------------------------------------------

    private suspend fun openApp(
        cmd: Command.OpenApp,
        query: String,
        hypotheses: List<String>,
        onPartial: ((Answer) -> Unit)?,
    ): Outcome {
        apps.match(cmd.name)?.let { return Outcome.Act(AssistAction.Launch(it.launch)) }
        for (alt in hypotheses.drop(1)) {
            val altName = (CommandParser.parse(alt) as? Command.OpenApp)?.name ?: alt
            apps.match(altName)?.let { return Outcome.Act(AssistAction.Launch(it.launch)) }
        }
        launcher.live(q = cmd.name, limit = 2).firstOrNull { AppIndex.key(it.title) == AppIndex.key(cmd.name) }?.intent
            ?.let { return Outcome.Act(AssistAction.Launch(it)) }
        return search(Command.Search(cmd.name, null), query, onPartial)
    }

    private suspend fun play(
        cmd: Command.Play,
        query: String,
        hypotheses: List<String>,
        onPartial: ((Answer) -> Unit)?,
    ): Outcome {
        val what = cmd.what
        launcher.live(q = what, limit = 4).firstOrNull { AppIndex.key(it.title) == AppIndex.key(what) || it.channelNumber?.toString() == what }
            ?.intent?.let { return Outcome.Act(AssistAction.Launch(it)) }
        launcher.continueWatching(q = what, limit = 3).firstOrNull { AppIndex.similarity(AppIndex.key(it.title), AppIndex.key(what)) >= 0.8 }
            ?.intent?.let { return Outcome.Act(AssistAction.Launch(it)) }
        apps.match(what)?.let { return Outcome.Act(AssistAction.Launch(it.launch)) }
        for (alt in hypotheses.drop(1)) {
            val altWhat = (CommandParser.parse(alt) as? Command.Play)?.what ?: alt
            apps.match(altWhat)?.let { return Outcome.Act(AssistAction.Launch(it.launch)) }
        }
        return search(Command.Search(what, null), query, onPartial)
    }

    private suspend fun search(
        cmd: Command.Search,
        query: String,
        onPartial: ((Answer) -> Unit)?,
    ): Outcome = coroutineScope {
        val matchedApp = cmd.app?.let { apps.match(it) }
        // If "<X> on/in <Y>" didn't match any installed app (e.g. "life in color"), search the full phrase instead!
        val effectiveApp = if (matchedApp != null) cmd.app else null
        val q = (if (cmd.app != null && matchedApp == null) "${cmd.query} in ${cmd.app}" else cmd.query).trim()
        val online = device.isOnline()
        val signal = CancellationSignal()
        val appFilter = matchedApp?.packageName
        val now = System.currentTimeMillis()

        // Launch Stage 1 (local <150 ms) and Stage 2 (network add-ons + global apps) in parallel.
        val liveDeferred = async {
            if (cmd.type != null || effectiveApp != null) emptyList()
            else launcher.live(q = q, fromMs = now, toMs = now + 24 * 3_600_000L, limit = 10)
        }
        val continueDeferred = async {
            if (effectiveApp != null) emptyList() else launcher.continueWatching(q = q, limit = 4)
        }
        val catalogDeferred = async {
            if (!online || effectiveApp != null) emptyList()
            else withTimeoutOrNull(4_500L) { launcher.catalog(q, cmd.type, 24, signal) }.orEmpty()
        }
        val appDeferred = async {
            if (!online) emptyList()
            else withTimeoutOrNull(3_000L) { global.search(q, perApp = 8, signal) }.orEmpty()
                .filter { appFilter == null || it.packageName == appFilter }
        }

        // Stage 1: emit instant local results while Stage 2 add-on catalogs finish!
        val l = liveDeferred.await()
        val cw = continueDeferred.await()
        if (onPartial != null && (l.isNotEmpty() || cw.isNotEmpty()) && online && !catalogDeferred.isCompleted) {
            val stage1Tiles = cw.map(::posterTile) + l.map(::liveTile)
            val stage1Headline = if (l.isNotEmpty()) {
                bold("Found ", count(l.size, "live channel"), " for “$q”.")
            } else {
                bold("Found ", count(cw.size, "match"), " in Continue Watching.")
            }
            onPartial(
                Answer(
                    query = query,
                    headline = stage1Headline,
                    tiles = stage1Tiles,
                    followUps = listOfNotNull(guideChip()),
                    historyTitle = query.cap(),
                    historySubtitle = "${stage1Tiles.size} local",
                    searchingMore = true,
                )
            )
        }

        val c = catalogDeferred.await()
        val a = appDeferred.await()
        signal.cancel()

        if (c.isEmpty() && l.isEmpty() && cw.isEmpty() && a.isEmpty()) {
            return@coroutineScope if (!online) Outcome.Fail(ErrorKind.Offline)
            else Outcome.Show(
                note(
                    query,
                    "I couldn't find “$q” on your add-ons, Live TV or apps.",
                    launcher.searchIntent(q)?.let { Chip("Search in Nuvio", AssistAction.Launch(it), external = true) },
                    guideChip(),
                    Chip("Try again", AssistAction.Listen),
                )
            )
        }

        val followUps = buildList {
            if (l.isNotEmpty() && c.isNotEmpty()) {
                add(Chip("Live TV (${l.size})", AssistAction.Ask("watch $q channel"), dot = true))
            }
            if (c.isNotEmpty() && cmd.type != "movie" && c.any { it.kind == "movie" } && c.any { it.kind == "series" }) {
                add(Chip("Only movies", AssistAction.Ask("search movies $q")))
            }
            if (c.isNotEmpty() && cmd.type != "series" && c.any { it.kind == "movie" } && c.any { it.kind == "series" }) {
                add(Chip("Only shows", AssistAction.Ask("search shows $q")))
            }
            if (c.isNotEmpty()) a.map { it.appLabel }.distinct().take(2).forEach { add(Chip("On $it", AssistAction.Ask("$q on $it"))) }
            if (l.isNotEmpty()) guideChip()?.let { add(it) }
        }.take(4)

        val qKey = AppIndex.key(q)
        val hasStrongLiveMatch = l.any { AppIndex.key(it.title) == qKey || it.channelNumber?.toString() == q }

        val answer = when {
            c.isNotEmpty() || cw.isNotEmpty() -> {
                val best = c.firstOrNull { AppIndex.key(it.title) == qKey } ?: c.firstOrNull() ?: cw.first()
                val totalVod = c.size
                val text = buildAnnotatedString {
                    if (hasStrongLiveMatch && l.isNotEmpty()) {
                        withStyle(BOLD) { append(l.first().title) }
                        append(" is on Live TV, plus ")
                        withStyle(BOLD) { append(count(totalVod, "title")) }
                        append(" on your add-ons.")
                    } else if (totalVod > 0) {
                        append("Found ")
                        withStyle(BOLD) { append(if (totalVod >= 24) "24+ results" else count(totalVod, "result")) }
                        if (l.isNotEmpty()) append(" and ${count(l.size, "live channel")}")
                        append(". ")
                        withStyle(BOLD) { append(best.title) }
                        best.rating?.let { append(" (★ $it)") }
                        append(if (best === c.firstOrNull()) " is the top match." else " is an exact match.")
                    } else {
                        append("Found ")
                        withStyle(BOLD) { append(best.title) }
                        append(" in Continue Watching.")
                    }
                }
                val liveTiles = l.take(4).map(::liveTile)
                val vodOrdered = if (c.isNotEmpty()) (listOf(best) + c.filter { it !== best }).map(::posterTile) else emptyList()
                val cwTiles = cw.filter { item -> c.none { AppIndex.key(it.title) == AppIndex.key(item.title) } }.map(::posterTile)
                val mergedTiles = ArrayList<Tile>()
                if (hasStrongLiveMatch) {
                    mergedTiles += liveTiles
                    mergedTiles += cwTiles
                    mergedTiles += vodOrdered
                } else {
                    mergedTiles += cwTiles
                    mergedTiles += vodOrdered
                    // Never drop Live TV hits when catalog hits exist!
                    mergedTiles += liveTiles
                }
                launcher.searchIntent(q)?.let {
                    mergedTiles += Tile("more", "See all", "in Search", null, TileShape.Poster, AssistAction.Launch(it), more = true)
                }
                val subParts = listOfNotNull(
                    totalVod.takeIf { it > 0 }?.let { "$it titles" },
                    l.size.takeIf { it > 0 }?.let { "$it live" },
                ).joinToString(" · ").ifBlank { "${mergedTiles.size} found" }
                Answer(query, text, mergedTiles, followUps, historyTitle = query.cap(), historySubtitle = subParts)
            }
            a.isNotEmpty() -> {
                val appLabels = a.map { it.appLabel }.distinct()
                val text = buildAnnotatedString {
                    withStyle(BOLD) { append(appLabels.first()) }
                    if (appLabels.size > 1) append(" and ${appLabels.size - 1} more app${if (appLabels.size > 2) "s" else ""}")
                    append(" ${if (appLabels.size > 1) "have" else "has"} results for “$q”.")
                }
                Answer(query, text, a.map(::appTile) + l.map(::liveTile), followUps, historyTitle = query.cap(), historySubtitle = appLabels.joinToString(" · "))
            }
            else -> Answer(query, bold("Found ", count(l.size, "channel"), " for “$q” in Live TV."), l.map(::liveTile), listOfNotNull(guideChip()), historyTitle = query.cap(), historySubtitle = "${l.size} channels")
        }
        Outcome.Show(answer)
    }

    // ---- Suggestions (cached for 60s to avoid 6 blocking IPCs on every mic press) ----------

    fun idleChips(): Pair<List<Chip>, List<Chip>> {
        val now = SystemClock.elapsedRealtime()
        cachedIdle?.let { if (now - cachedIdleAtMs < IDLE_CACHE_TTL_MS) return it }
        val built = suggestions() to tryChips()
        cachedIdle = built
        cachedIdleAtMs = now
        return built
    }

    /** Idle chips, from what's actually on the box (minimal IPCs). */
    fun suggestions(): List<Chip> {
        val out = ArrayList<Chip>()
        if (launcher.authority != null) {
            val st = launcher.status()
            if (st == null || st.live) {
                out += Chip("What's on now?", AssistAction.Ask("what's on now"), dot = true)
                out += Chip("Play sports", AssistAction.Ask("play sports"))
            }
            if (st == null || st.continueWatching) {
                launcher.continueWatching(limit = 1).firstOrNull()?.let { c ->
                    c.intent?.let { out += Chip("Continue ${c.title}", AssistAction.Launch(it)) }
                }
            }
            if (out.size < 4 && (st == null || st.calendar)) {
                out += Chip("New episodes today", AssistAction.Ask("new episodes today"))
            }
        }
        listOf("youtube", "play store").forEach { name ->
            if (out.size < 4) apps.match(name)?.let { out += Chip("Open ${it.label.substringBefore(" for ")}", AssistAction.Launch(it.launch)) }
        }
        return out.take(4)
    }

    /** "Try saying" chips for the didn't-catch-that state (zero extra IPCs). */
    fun tryChips(): List<Chip> = buildList {
        if (launcher.authority != null) {
            add(Chip("“What's on now?”", AssistAction.Ask("what's on now")))
            add(Chip("“Play sports”", AssistAction.Ask("play sports")))
        }
        add(Chip("“Volume down”", AssistAction.Ask("volume down")))
        apps.match("youtube")?.let { add(Chip("“Open YouTube”", AssistAction.Ask("open youtube"))) }
    }.take(4)

    private fun help(query: String) = Answer(
        query,
        AnnotatedString("I can switch channels, find movies and shows on your add-ons, continue what you were watching, check new episodes, open apps and change the volume."),
        followUps = tryChips(), historyTitle = "Help", historySubtitle = "What I can do",
    )

    // ---- Helpers --------------------------------------------------------------------------

    private fun note(query: String, text: String, vararg chips: Chip?) =
        Answer(query, AnnotatedString(text), followUps = chips.filterNotNull(), historyTitle = query.cap(), historySubtitle = text)

    private fun guideChip(): Chip? = launcher.guideIntent()?.let { Chip("Open the guide", AssistAction.Launch(it), external = true) }

    private fun searchChip(q: String): Chip = Chip("Search for “$q”", AssistAction.Ask("search $q"))

    private fun liveTile(i: LauncherItem): Tile {
        val chBadge = i.channelNumber?.let { "CH $it" } ?: "LIVE"
        val timeWindow = when {
            i.nowStartMs != null && i.nowEndMs != null -> "${time(i.nowStartMs)} – ${time(i.nowEndMs)}"
            i.airMs != null -> dayTime(i.airMs)
            i.nowEndMs != null -> "Until ${time(i.nowEndMs)}"
            else -> null
        }
        val detailMeta = listOfNotNull(
            i.channelNumber?.let { "CH $it" },
            i.group,
            timeWindow,
            i.source,
        ).joinToString(" · ").ifBlank { null }
        return Tile(
            key = "live:" + (i.data ?: i.title),
            title = i.title,
            subtitle = i.nowTitle ?: i.group,
            imageUrl = i.image,
            shape = TileShape.Wide,
            action = i.intent?.let { AssistAction.Launch(it) } ?: AssistAction.Ask("tune to ${i.title}"),
            badge = chBadge,
            live = true,
            progress = i.progress,
            monogram = i.title,
            mediaType = "LIVE",
            detailMeta = detailMeta,
            overview = i.nowTitle,
        )
    }

    private fun posterTile(i: LauncherItem): Tile {
        val sub = when (i.kind) {
            "calendar" -> listOfNotNull(i.nowTitle, i.airMs?.let(::dayTime)).joinToString(" · ").ifBlank { i.subtitle }
            "continue" -> i.subtitle
            else -> i.subtitle ?: listOfNotNull(i.year?.toString(), i.durationMs?.let(::duration)).joinToString(" · ").ifBlank { null }
        }
        val typeLabel = i.mediaType?.uppercase(Locale.ROOT) ?: when (i.kind) {
            "series" -> "SERIES"
            "movie" -> "MOVIE"
            "continue" -> "RESUME"
            "calendar" -> "AIRING"
            else -> null
        }
        val detailMeta = listOfNotNull(
            i.mediaType,
            i.year?.toString(),
            i.durationMs?.let(::duration),
            i.genres,
            i.rating?.let { "★ $it" },
        ).joinToString(" · ").ifBlank { sub }
        return Tile(
            key = i.kind + ":" + (i.data ?: i.title),
            title = i.title,
            subtitle = sub,
            imageUrl = i.image ?: i.backdrop,
            shape = TileShape.Poster,
            action = i.intent?.let { AssistAction.Launch(it) } ?: AssistAction.Ask("search ${i.title}"),
            progress = i.progress,
            monogram = i.title,
            rating = i.rating,
            mediaType = typeLabel,
            detailMeta = detailMeta,
            overview = i.overview,
        )
    }

    private fun appTile(r: AppResult) = Tile(
        key = "app:${r.packageName}:${r.title}",
        title = r.title,
        subtitle = r.subtitle ?: r.appLabel,
        imageUrl = r.image,
        shape = TileShape.Wide,
        action = AssistAction.Launch(r.intent),
        monogram = r.appLabel,
        mediaType = r.appLabel.uppercase(Locale.ROOT).take(10),
        detailMeta = listOfNotNull(r.appLabel, r.subtitle).joinToString(" · ").ifBlank { null },
    )

    private fun appTitle(spoken: String) = apps.match(spoken)?.label ?: spoken.split(' ').joinToString(" ") { it.cap() }

    companion object {
        private const val IDLE_CACHE_TTL_MS = 60_000L
        private val BOLD = SpanStyle(fontWeight = FontWeight.Bold)

        fun bold(before: String, strong: String, after: String) = buildAnnotatedString {
            append(before); withStyle(BOLD) { append(strong) }; append(after)
        }

        fun bold(a: String, b: String, c: String, d: String, e: String) = buildAnnotatedString {
            append(a); withStyle(BOLD) { append(b) }; append(c); withStyle(BOLD) { append(d) }; append(e)
        }

        private val words = listOf("no", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten", "eleven", "twelve")
        fun count(n: Int): String = words.getOrNull(n) ?: n.toString()
        fun count(n: Int, noun: String): String = "${count(n)} $noun${if (n == 1) "" else "s"}"

        fun time(ms: Long): String = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(ms))

        fun dayTime(ms: Long): String {
            val cal = Calendar.getInstance().apply { timeInMillis = ms }
            val today = Calendar.getInstance()
            val days = ((LocalDate.of(cal.get(Calendar.YEAR), cal.get(Calendar.MONTH) + 1, cal.get(Calendar.DAY_OF_MONTH)).toEpochDay()) -
                LocalDate.of(today.get(Calendar.YEAR), today.get(Calendar.MONTH) + 1, today.get(Calendar.DAY_OF_MONTH)).toEpochDay())
            val day = when (days) {
                0L -> "Today"; 1L -> "Tomorrow"
                else -> cal.getDisplayName(Calendar.DAY_OF_WEEK, Calendar.LONG, Locale.getDefault()) ?: ""
            }
            return "$day ${time(ms)}"
        }

        fun duration(ms: Long): String {
            val m = ms / 60_000
            return if (m >= 60) "${m / 60}h ${m % 60}m" else "${m}m"
        }

        fun String.cap(): String = replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString() }
    }
}

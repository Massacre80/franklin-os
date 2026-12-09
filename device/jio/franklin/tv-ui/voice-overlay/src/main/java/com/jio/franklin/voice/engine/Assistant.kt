package com.jio.franklin.voice.engine

import android.content.Context
import android.os.CancellationSignal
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

    fun thinkingText(cmd: Command, query: String): AnnotatedString = when (cmd) {
        is Command.Live -> when {
            cmd.group != null -> bold("Finding live ", cmd.group, " channels…")
            else -> bold("Finding ", cmd.query ?: query, " in Live TV…")
        }
        is Command.WhatsOn -> AnnotatedString("Checking what's on now…")
        is Command.Continue -> AnnotatedString("Checking Continue Watching…")
        is Command.Calendar -> AnnotatedString("Checking the calendar…")
        is Command.Search -> if (cmd.app != null) bold("Searching ", appTitle(cmd.app), " for ", cmd.query, "…")
            else bold("Searching for ", cmd.query, "…")
        is Command.Play -> bold("Looking for ", cmd.what, "…")
        is Command.OpenApp -> bold("Opening ", cmd.name, "…")
        else -> AnnotatedString("One moment…")
    }

    suspend fun run(cmd: Command, query: String): Outcome = when (cmd) {
        Command.Dismiss -> Outcome.Dismiss
        Command.Help -> Outcome.Show(help(query))
        is Command.Volume -> volume(cmd, query)
        is Command.Media -> media(cmd, query)
        is Command.Settings -> Outcome.Act(AssistAction.Launch(device.settingsIntent(cmd.page)))
        Command.PairRemote -> Outcome.Act(AssistAction.Launch(device.pairRemoteIntent()))
        Command.Guide -> launcher.guideIntent()?.let { Outcome.Act(AssistAction.Launch(it)) }
            ?: Outcome.Show(note(query, "Live TV isn't set up on this box yet."))
        is Command.Live -> live(cmd, query)
        is Command.WhatsOn -> whatsOn(cmd, query)
        is Command.Continue -> continueWatching(cmd, query)
        is Command.Calendar -> calendar(cmd, query)
        is Command.OpenApp -> openApp(cmd, query)
        is Command.Play -> play(cmd, query)
        is Command.Search -> search(cmd, query)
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

    private fun live(cmd: Command.Live, query: String): Outcome {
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
            val altChip = launcher.live(group = alt, limit = 1).firstOrNull()?.let { Chip("${alt.cap()} instead", AssistAction.Ask("play $alt")) }
            return Outcome.Show(
                Answer(
                    query, text, channels.map(::liveTile),
                    followUps = listOfNotNull(guideChip(), altChip),
                    historyTitle = query.cap(), historySubtitle = "${first.title} · ${channels.size} channel${if (channels.size == 1) "" else "s"}",
                )
            )
        }
        val q = cmd.query?.trim().orEmpty()
        val channels = launcher.live(q = q, limit = 16)
        val exact = channels.firstOrNull { it.channelNumber?.toString() == q || AppIndex.key(it.title) == AppIndex.key(q) }
        if (cmd.tune && (exact != null || channels.size == 1)) {
            val target = exact ?: channels.first()
            target.intent?.let { return Outcome.Act(AssistAction.Launch(it)) }
        }
        if (channels.isEmpty()) return Outcome.Show(note(query, "There's no channel called “$q” in Live TV.", guideChip()))
        return Outcome.Show(
            Answer(
                query, bold("Found ", count(channels.size, "channel"), " for “$q”."), channels.map(::liveTile),
                followUps = listOfNotNull(guideChip()), historyTitle = query.cap(), historySubtitle = "${channels.size} channels",
            )
        )
    }

    private fun whatsOn(cmd: Command.WhatsOn, query: String): Outcome {
        if (launcher.authority == null) return Outcome.Show(note(query, "Live TV isn't set up on this box yet."))
        val channels = launcher.live(q = cmd.channel, nowOnly = true, limit = 16)
        if (channels.isEmpty()) {
            val msg = if (cmd.channel != null) "I don't have a guide listing for “${cmd.channel}” right now."
            else "There's no guide information for your channels right now."
            return Outcome.Show(note(query, msg, guideChip()))
        }
        val first = channels.first()
        val text = buildAnnotatedString {
            append(first.title); append(" is showing ")
            withStyle(BOLD) { append(first.nowTitle ?: "a live programme") }
            first.nowEndMs?.let { append(" until ${time(it)}") }
            append(".")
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

    private fun calendar(cmd: Command.Calendar, query: String): Outcome {
        if (launcher.authority == null) return Outcome.Fail(ErrorKind.NotHeard)
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        fun at(d: LocalDate, t: LocalTime) = d.atTime(t).atZone(zone).toInstant().toEpochMilli()
        val now = System.currentTimeMillis()
        val (from, to, label) = when (cmd.range) {
            CalendarRange.Today -> Triple(at(today, LocalTime.MIN), at(today.plusDays(1), LocalTime.MIN), "today")
            CalendarRange.Tonight -> Triple(maxOf(at(today, LocalTime.of(17, 0)), now - 3_600_000), at(today.plusDays(1), LocalTime.of(4, 0)), "tonight")
            CalendarRange.Tomorrow -> Triple(at(today.plusDays(1), LocalTime.MIN), at(today.plusDays(2), LocalTime.MIN), "tomorrow")
            CalendarRange.Week -> Triple(now - 3_600_000, now + 7 * 86_400_000L, "this week")
        }
        val items = launcher.calendar(from, to, q = cmd.title, limit = 20)
        if (items.isEmpty()) {
            val msg = if (cmd.title != null) "I don't see a new episode of “${cmd.title}” coming up this week."
            else "Nothing new is airing $label from the shows you follow."
            val week = if (cmd.range != CalendarRange.Week && cmd.title == null) Chip("This week", AssistAction.Ask("new episodes this week")) else null
            return Outcome.Show(note(query, msg, week))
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
        return Outcome.Show(
            Answer(query, text, items.map(::posterTile), followUps = listOfNotNull(week), historyTitle = query.cap(), historySubtitle = "${items.size} episodes $label")
        )
    }

    // ---- Apps, play, search ----------------------------------------------------------------

    private suspend fun openApp(cmd: Command.OpenApp, query: String): Outcome {
        apps.match(cmd.name)?.let { return Outcome.Act(AssistAction.Launch(it.launch)) }
        launcher.live(q = cmd.name, limit = 2).firstOrNull { AppIndex.key(it.title) == AppIndex.key(cmd.name) }?.intent
            ?.let { return Outcome.Act(AssistAction.Launch(it)) }
        return search(Command.Search(cmd.name, null), query)
    }

    private suspend fun play(cmd: Command.Play, query: String): Outcome {
        val what = cmd.what
        launcher.live(q = what, limit = 4).firstOrNull { AppIndex.key(it.title) == AppIndex.key(what) || it.channelNumber?.toString() == what }
            ?.intent?.let { return Outcome.Act(AssistAction.Launch(it)) }
        launcher.continueWatching(q = what, limit = 3).firstOrNull { AppIndex.similarity(AppIndex.key(it.title), AppIndex.key(what)) >= 0.8 }
            ?.intent?.let { return Outcome.Act(AssistAction.Launch(it)) }
        apps.match(what)?.let { return Outcome.Act(AssistAction.Launch(it.launch)) }
        return search(Command.Search(what, null), query)
    }

    private suspend fun search(cmd: Command.Search, query: String): Outcome = coroutineScope {
        val q = cmd.query.trim()
        val online = device.isOnline()
        val signal = CancellationSignal()
        val appFilter = cmd.app?.let { name -> apps.match(name)?.packageName }

        val catalog = async {
            if (!online || cmd.app != null) emptyList() else withTimeoutOrNull(9_000) { launcher.catalog(q, cmd.type, 24, signal) } ?: emptyList()
        }
        val liveHits = async { if (cmd.type != null || cmd.app != null) emptyList() else launcher.live(q = q, limit = 8) }
        val appHits = async {
            if (!online) emptyList()
            else withTimeoutOrNull(6_000) { global.search(q, perApp = 8, signal) }.orEmpty()
                .filter { appFilter == null || it.packageName == appFilter }
        }
        val c = catalog.await()
        val l = liveHits.await()
        val a = appHits.await()
        signal.cancel()

        if (cmd.app != null && appFilter == null) {
            return@coroutineScope Outcome.Show(note(query, "${appTitle(cmd.app)} isn't installed on this box."))
        }
        if (c.isEmpty() && l.isEmpty() && a.isEmpty()) {
            return@coroutineScope if (!online) Outcome.Fail(ErrorKind.Offline)
            else Outcome.Show(note(query, "I couldn't find “$q” on your add-ons, Live TV or apps."))
        }

        val followUps = buildList {
            if (c.isNotEmpty() && cmd.type != "movie" && c.any { it.kind == "movie" } && c.any { it.kind == "series" }) add(Chip("Only movies", AssistAction.Ask("search movies $q")))
            if (c.isNotEmpty() && cmd.type != "series" && c.any { it.kind == "movie" } && c.any { it.kind == "series" }) add(Chip("Only shows", AssistAction.Ask("search shows $q")))
            if (c.isNotEmpty()) a.map { it.appLabel }.distinct().take(2).forEach { add(Chip("On $it", AssistAction.Ask("$q on $it"))) }
            if (l.isNotEmpty() && c.isNotEmpty()) l.first().intent?.let { add(Chip("Watch ${l.first().title}", AssistAction.Launch(it), dot = true)) }
        }

        val answer = when {
            c.isNotEmpty() -> {
                val best = c.firstOrNull { AppIndex.key(it.title) == AppIndex.key(q) } ?: c.first()
                val text = buildAnnotatedString {
                    append("Found "); withStyle(BOLD) { append(count(c.size, "result").let { if (c.size >= 24) "24+ results" else it }) }
                    append(" on your add-ons. ")
                    withStyle(BOLD) { append(best.title) }
                    append(if (best === c.first()) " is the closest match." else " is an exact match.")
                }
                val tiles = (listOf(best) + c.filter { it !== best }).map(::posterTile).toMutableList()
                launcher.searchIntent(q)?.let { tiles += Tile("more", "See all", "in Search", null, TileShape.Poster, AssistAction.Launch(it), more = true) }
                Answer(query, text, tiles, followUps, historyTitle = query.cap(), historySubtitle = "${c.size} found")
            }
            a.isNotEmpty() -> {
                val apps = a.map { it.appLabel }.distinct()
                val text = buildAnnotatedString {
                    withStyle(BOLD) { append(apps.first()) }
                    if (apps.size > 1) append(" and ${apps.size - 1} more app${if (apps.size > 2) "s" else ""}")
                    append(" ${if (apps.size > 1) "have" else "has"} results for “$q”.")
                }
                Answer(query, text, a.map(::appTile) + l.map(::liveTile), followUps, historyTitle = query.cap(), historySubtitle = apps.joinToString(" · "))
            }
            else -> Answer(query, bold("Found ", count(l.size, "channel"), " for “$q” in Live TV."), l.map(::liveTile), listOfNotNull(guideChip()), historyTitle = query.cap(), historySubtitle = "${l.size} channels")
        }
        Outcome.Show(answer)
    }

    // ---- Suggestions -----------------------------------------------------------------------

    /** Idle chips, from what's actually on the box. */
    fun suggestions(): List<Chip> {
        val out = ArrayList<Chip>()
        if (launcher.authority != null) {
            if (launcher.live(group = "news", limit = 1).isNotEmpty()) out += Chip("Play the news", AssistAction.Ask("play the news"), dot = true)
            launcher.continueWatching(limit = 1).firstOrNull()?.let { c -> c.intent?.let { out += Chip("Continue ${c.title}", AssistAction.Launch(it)) } }
            if (launcher.live(nowOnly = true, limit = 1).isNotEmpty()) out += Chip("What's on now?", AssistAction.Ask("what's on now"))
            val now = System.currentTimeMillis()
            if (out.size < 4 && launcher.calendar(now - 3_600_000, now + 86_400_000, limit = 1).isNotEmpty()) out += Chip("New episodes today", AssistAction.Ask("new episodes today"))
        }
        listOf("youtube", "play store").forEach { name ->
            if (out.size < 4) apps.match(name)?.let { out += Chip("Open ${it.label.substringBefore(" for ")}", AssistAction.Launch(it.launch)) }
        }
        return out.take(4)
    }

    /** "Try saying" chips for the didn't-catch-that state. */
    fun tryChips(): List<Chip> = buildList {
        if (launcher.authority != null && launcher.live(group = "news", limit = 1).isNotEmpty()) add(Chip("“Play the news”", AssistAction.Ask("play the news")))
        add(Chip("“Volume down”", AssistAction.Ask("volume down")))
        if (launcher.authority != null && launcher.live(nowOnly = true, limit = 1).isNotEmpty()) add(Chip("“What's on now?”", AssistAction.Ask("what's on now")))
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

    private fun liveTile(i: LauncherItem) = Tile(
        key = "live:" + (i.data ?: i.title), title = i.title, subtitle = i.nowTitle ?: i.group, imageUrl = i.image,
        shape = TileShape.Wide, action = i.intent?.let { AssistAction.Launch(it) } ?: AssistAction.Ask("tune to ${i.title}"),
        badge = i.channelNumber?.toString(), live = true, monogram = i.title,
    )

    private fun posterTile(i: LauncherItem): Tile {
        val sub = when (i.kind) {
            "calendar" -> listOfNotNull(i.nowTitle, i.airMs?.let(::dayTime)).joinToString(" · ").ifBlank { i.subtitle }
            "continue" -> i.subtitle
            else -> i.subtitle ?: listOfNotNull(i.year?.toString(), i.durationMs?.let(::duration)).joinToString(" · ").ifBlank { null }
        }
        return Tile(
            key = i.kind + ":" + (i.data ?: i.title), title = i.title, subtitle = sub, imageUrl = i.image ?: i.backdrop,
            shape = TileShape.Poster, action = i.intent?.let { AssistAction.Launch(it) } ?: AssistAction.Ask("search ${i.title}"),
            progress = i.progress, monogram = i.title,
        )
    }

    private fun appTile(r: AppResult) = Tile(
        key = "app:${r.packageName}:${r.title}", title = r.title, subtitle = r.subtitle ?: r.appLabel, imageUrl = r.image,
        shape = TileShape.Wide, action = AssistAction.Launch(r.intent), monogram = r.appLabel,
    )

    private fun appTitle(spoken: String) = apps.match(spoken)?.label ?: spoken.split(' ').joinToString(" ") { it.cap() }

    companion object {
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

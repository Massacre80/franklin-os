package com.jio.franklin.voice.engine

import java.text.Normalizer
import java.util.Locale

sealed interface Command {
    data class Volume(val op: VolumeOp, val level: Int? = null) : Command
    data class Media(val key: MediaOp) : Command
    data class Settings(val page: SettingsPage) : Command
    data object PairRemote : Command
    data object Guide : Command
    /** Live TV: by channel name/number ([query]) or group ("news"); [tune] = play right away when exact. */
    data class Live(val query: String?, val group: String?, val tune: Boolean) : Command
    data class WhatsOn(val channel: String?, val range: CalendarRange? = null) : Command
    data class Continue(val title: String?) : Command
    data class Calendar(val range: CalendarRange, val title: String?) : Command
    data class OpenApp(val name: String) : Command
    /** "play X" with no better match: try live, apps and catalogs. */
    data class Play(val what: String) : Command
    data class Search(val query: String, val type: String?, val app: String? = null) : Command
    data object Help : Command
    data object Dismiss : Command
}

enum class VolumeOp { Up, Down, Mute, Unmute, Set }
enum class MediaOp { Play, Pause, Stop, Next, Previous, Rewind, FastForward }
enum class SettingsPage { Home, Wifi, Bluetooth, Display, Apps, DateTime, Language, Accessibility, Storage, Keyboard, Quick }
enum class CalendarRange { Today, Tonight, Tomorrow, Week }

/** Local English grammar for TV commands. Anything it doesn't recognise becomes a search. */
object CommandParser {

    val liveGroups = listOf("news", "sports", "sport", "kids", "movies", "music", "entertainment", "documentary", "documentaries", "business", "comedy", "religious", "lifestyle", "cricket", "football")

    fun parse(raw: String): Command {
        val t = normalize(raw)
        if (t.isEmpty()) return Command.Help

        when (t) {
            "cancel", "never mind", "nevermind", "close", "exit", "dismiss", "go away", "nothing", "stop listening" -> return Command.Dismiss
            "help", "what can you do", "what can i say", "what can i ask" -> return Command.Help
            "pause", "pause it", "pause this", "pause video", "pause the video", "hold on" -> return Command.Media(MediaOp.Pause)
            "play", "resume", "play it", "resume playback", "unpause", "continue playing", "keep playing" -> return Command.Media(MediaOp.Play)
            "stop", "stop playback", "stop playing", "stop the video" -> return Command.Media(MediaOp.Stop)
            "next", "next episode", "next track", "next song", "skip", "skip this", "play next" -> return Command.Media(MediaOp.Next)
            "previous", "previous episode", "previous track", "go back to previous", "last episode" -> return Command.Media(MediaOp.Previous)
            "rewind", "go back", "go back 10 seconds", "rewind 10 seconds" -> return Command.Media(MediaOp.Rewind)
            "fast forward", "forward", "skip ahead", "skip forward" -> return Command.Media(MediaOp.FastForward)
            "mute", "mute it", "mute the tv", "mute sound", "sound off", "be quiet", "silence" -> return Command.Volume(VolumeOp.Mute)
            "unmute", "unmute it", "sound on", "unmute the tv" -> return Command.Volume(VolumeOp.Unmute)
            "louder", "volume up", "turn it up", "turn up the volume", "turn the volume up", "increase volume", "increase the volume", "raise the volume", "more volume" -> return Command.Volume(VolumeOp.Up)
            "quieter", "softer", "volume down", "turn it down", "turn down the volume", "turn the volume down", "decrease volume", "decrease the volume", "lower the volume", "less volume", "too loud" -> return Command.Volume(VolumeOp.Down)
            "guide", "tv guide", "open the guide", "open guide", "show the guide", "show guide", "program guide", "programme guide", "epg", "live tv", "open live tv", "show live tv", "watch live tv", "watch tv", "tv channels", "channels" -> return Command.Guide
        }

        Regex("""^(?:set |change )?(?:the )?volume (?:to |at )?(\d{1,3})(?: percent| %)?$""").find(t)?.let {
            return Command.Volume(VolumeOp.Set, it.groupValues[1].toInt())
        }

        settingsPage(t)?.let { return Command.Settings(it) }
        if (Regex("""^(?:pair|connect|add)(?: a| my| the| new)? (?:bluetooth )?(?:remote|controller|accessory|device|bluetooth device|headphones|speaker)s?$""").matches(t) ||
            t in setOf("pair", "pair bluetooth", "bluetooth pairing", "pairing mode")
        ) return Command.PairRemote

        // "what's on HBO tonight", "what's on Star Sports", "what's playing on ESPN", "what's on now"
        Regex("""^what(?:'s| is| are)? (?:on|playing|showing|airing)(?: right)?(?: now)? (?:on |in )(.+?)(?: (tonight|tomorrow|today|later))?$""").find(t)?.let {
            val target = stripChannelWords(it.groupValues[1])
            val range = when (it.groupValues[2]) {
                "tonight", "later" -> CalendarRange.Tonight
                "tomorrow" -> CalendarRange.Tomorrow
                "today" -> CalendarRange.Today
                else -> null
            }
            if (target.isNotEmpty() && target != "tv" && target != "live tv" && target != "television") {
                return Command.WhatsOn(target, range)
            }
        }
        Regex("""^what(?:'s| is| are)? (?:on|playing|showing|airing)(?: right)?(?: now| tv| live tv| television)?$""").find(t)?.let {
            return Command.WhatsOn(null, null)
        }
        // "is cricket on right now?", "is IPL on tonight?"
        Regex("""^(?:is|are) (.+?) (?:on|playing|airing)(?: right now| now| live| on tv)?(?: (tonight|tomorrow|today))?$""").find(t)?.let {
            val range = when (it.groupValues[2]) {
                "tonight" -> CalendarRange.Tonight
                "tomorrow" -> CalendarRange.Tomorrow
                "today" -> CalendarRange.Today
                else -> CalendarRange.Today
            }
            return Command.WhatsOn(stripChannelWords(it.groupValues[1]), range)
        }

        Regex("""^(?:continue|resume|keep watching|carry on with|pick up|finish)(?: watching)?(?: (.+))?$""").find(t)?.let {
            return Command.Continue(it.groupValues[1].ifBlank { null }?.removePrefix("the ")?.let { s -> s.removeSuffix(" where i left off") })
        }

        calendar(t)?.let { return it }

        Regex("""^(?:play|watch|tune to|tune into|switch to|change to|go to|put on|turn on|open|show)(?: me)?(?: the)? (?:channel |live )?(\d{1,4})$""").find(t)?.let {
            return Command.Live(it.groupValues[1], null, tune = true)
        }
        Regex("""^(?:channel) (\d{1,4})$""").find(t)?.let { return Command.Live(it.groupValues[1], null, tune = true) }

        Regex("""^(?:play|watch|show|put on|open|switch to|tune to)(?: me)?(?: the| some| live)? (${liveGroups.joinToString("|")})(?: channels?| live)?(?: on live tv)?$""").find(t)?.let {
            return Command.Live(null, normalizeGroup(it.groupValues[1]), tune = false)
        }
        Regex("""^(?:tune to|tune into|switch to|change to|change the channel to|switch the channel to)(?: the)? (?:channel )?(.+)$""").find(t)?.let {
            return Command.Live(stripChannelWords(it.groupValues[1]), null, tune = true)
        }
        Regex("""^(?:play|watch|put on|show)(?: the)? (.+?) (?:channel|live|on live tv|live tv)$""").find(t)?.let {
            return Command.Live(it.groupValues[1], null, tune = true)
        }

        Regex("""^(?:open|launch|start|run|go to|take me to|switch to)(?: the)? (.+?)(?: app| application)?$""").find(t)?.let {
            return Command.OpenApp(it.groupValues[1])
        }

        // Dynamic "<query> on/in <app>" (validated against installed apps in Assistant.kt).
        Regex("""^(?:search(?: for)? |find |look for |play |watch )?(.+?) (?:on|in) ([a-z0-9][a-z0-9 ]{1,24})$""").find(t)?.let {
            val qPart = it.groupValues[1].removePrefix("the ").trim()
            val appPart = it.groupValues[2].trim()
            if (qPart.isNotEmpty() && appPart !in setOf("live tv", "tv", "guide", "tv guide", "today", "tonight", "tomorrow", "english", "hindi", "4k", "hd")) {
                return Command.Search(qPart, null, appPart)
            }
        }

        Regex("""^(?:search|search for|find|find me|look for|look up|show me|show)(?: me)? (?:the )?(?:(movie|film|show|series|tv show)s? )?(.+?)(?: (movie|film|show|series)s?)?$""").find(t)?.let {
            val type = typeOf(it.groupValues[1]) ?: typeOf(it.groupValues[3])
            return Command.Search(it.groupValues[2], type)
        }

        Regex("""^(?:play|watch|stream|put on)(?: me)?(?: the)? (?:(movie|film|show|series) )?(.+)$""").find(t)?.let {
            val type = typeOf(it.groupValues[1])
            return if (type != null) Command.Search(it.groupValues[2], type) else Command.Play(it.groupValues[2])
        }

        return Command.Search(t, null)
    }

    private fun settingsPage(t: String): SettingsPage? {
        val m = Regex("""^(?:open |show |go to |take me to )?(?:the )?(?:(.+?) )?settings?$""").find(t)
            ?: Regex("""^(?:open |show )(.+?) (?:settings?|options|menu)$""").find(t)
            ?: return null
        val what = m.groupValues[1].removePrefix("my ").trim()
        return when {
            what.isEmpty() || what in setOf("tv", "system", "device", "all") -> SettingsPage.Home
            what.contains("wifi") || what.contains("wi fi") || what.contains("network") || what.contains("internet") -> SettingsPage.Wifi
            what.contains("bluetooth") || what.contains("remote") -> SettingsPage.Bluetooth
            what.contains("display") || what.contains("picture") || what.contains("screen") || what.contains("resolution") || what.contains("sound") || what.contains("audio") -> SettingsPage.Display
            what.contains("app") -> SettingsPage.Apps
            what.contains("date") || what.contains("time") || what.contains("clock") -> SettingsPage.DateTime
            what.contains("language") -> SettingsPage.Language
            what.contains("accessibility") || what.contains("caption") || what.contains("subtitle") -> SettingsPage.Accessibility
            what.contains("storage") -> SettingsPage.Storage
            what.contains("keyboard") || what.contains("input") -> SettingsPage.Keyboard
            what.contains("quick") -> SettingsPage.Quick
            else -> null
        }
    }

    private fun calendar(t: String): Command.Calendar? {
        val range = when {
            t.contains("tonight") -> CalendarRange.Tonight
            t.contains("tomorrow") -> CalendarRange.Tomorrow
            t.contains("this week") || t.contains("week") -> CalendarRange.Week
            else -> CalendarRange.Today
        }
        Regex("""^when(?: is|'s)(?: the)? next(?: new)? episode of (.+)$""").find(t)?.let {
            return Command.Calendar(CalendarRange.Week, it.groupValues[1])
        }
        Regex("""^when(?: is|'s| does) (.+?) (?:on|airing|coming out|next|back)$""").find(t)?.let {
            return Command.Calendar(CalendarRange.Week, it.groupValues[1])
        }
        Regex("""^what(?:'s| is)? (?:on|new|airing|coming)(?: tv)? (?:tonight|tomorrow|this week|later|today)$""").find(t)?.let {
            return Command.Calendar(range, null)
        }
        val calendarWords = listOf("calendar", "new episode", "new episodes", "upcoming", "airing", "coming up", "what's new", "what is new", "schedule", "releases")
        if (calendarWords.any { t.contains(it) } && !t.startsWith("search")) return Command.Calendar(range, null)
        return null
    }

    private fun typeOf(word: String): String? = when (word) {
        "movie", "film", "movies", "films" -> "movie"
        "show", "series", "tv show", "shows" -> "series"
        else -> null
    }

    private fun normalizeGroup(g: String): String = when (g) {
        "sport" -> "sports"
        "documentaries" -> "documentary"
        else -> g
    }

    private fun stripChannelWords(s: String): String =
        s.removePrefix("channel ").removeSuffix(" channel").removeSuffix(" live").trim()

    fun normalize(raw: String): String {
        var t = Normalizer.normalize(raw, Normalizer.Form.NFKC).lowercase(Locale.ROOT)
            .replace('’', '\'')
            .replace(Regex("""[!?.,;:"“”]"""), " ")
            .replace("wi-fi", "wifi").replace("t.v.", "tv").replace(Regex("""\s+"""), " ").trim()
        val fillers = listOf("hey assistant ", "ok assistant ", "okay ", "ok ", "hey ", "please ", "can you ", "could you ", "would you ", "will you ", "i want to ", "i'd like to ", "i would like to ", "let's ", "lets ", "just ")
        var changed = true
        while (changed) {
            changed = false
            for (f in fillers) if (t.startsWith(f)) { t = t.removePrefix(f).trim(); changed = true }
        }
        return t.removeSuffix(" please").removeSuffix(" for me").trim()
    }
}

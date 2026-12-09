package com.jio.franklin.ui.time

import android.app.AlarmManager
import android.content.Context
import android.icu.text.Collator
import android.icu.text.TimeZoneNames
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.jio.franklin.ui.components.FranklinSettingRow
import com.jio.franklin.ui.components.FranklinTextField
import com.jio.franklin.ui.icons.FranklinIcons
import com.jio.franklin.ui.theme.FranklinShapes
import com.jio.franklin.ui.theme.FranklinTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.text.Normalizer
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** One time zone: "Kolkata", "GMT+05:30 · India Standard Time", in [countryName] ([country] ISO code). */
data class TimeZoneChoice(
    val id: String,
    val city: String,
    val country: String,
    val countryName: String,
    val subtitle: String,
    val offsetMs: Int,
) {
    /** "India · Kolkata", or just the name when the city is the country (Singapore). */
    val title: String
        get() = when {
            countryName.isBlank() -> city
            countryName.equals(city, ignoreCase = true) -> countryName
            else -> "$countryName · $city"
        }
}

/** A country and its zones (one for most, several for the US, Australia, Russia…). */
data class TimeZoneCountry(val code: String, val name: String, val zones: List<TimeZoneChoice>)

/**
 * Time zones as AOSP Settings offers them: ICU's canonical location zones (one per place, no
 * aliases), named by country and city. This box has no SIM and no location time zone provider, so
 * automatic time zone never finds a zone on its own: the zone has to be chosen.
 */
object TimeZones {
    private val canonical = android.icu.util.TimeZone.SystemTimeZoneType.CANONICAL_LOCATION

    fun all(locale: Locale = Locale.getDefault()): List<TimeZoneChoice> {
        val now = System.currentTimeMillis()
        val names = TimeZoneNames.getInstance(locale)
        val zones = android.icu.util.TimeZone.getAvailableIDs(canonical, null, null)
            .mapNotNull { choice(it, now, locale, names) }
        return (zones + listOfNotNull(choice("UTC", now, locale, names)))
            .sortedWith(compareBy<TimeZoneChoice>({ it.offsetMs }, { it.title }))
    }

    /** Countries A–Z (in the TV's language), each with its zones by offset. */
    fun countries(all: List<TimeZoneChoice>, locale: Locale = Locale.getDefault()): List<TimeZoneCountry> {
        val collator = Collator.getInstance(locale)
        return all.filter { it.country.isNotBlank() }
            .groupBy { it.country }
            .map { (code, zones) -> TimeZoneCountry(code, zones.first().countryName, zones) }
            .sortedWith { a, b -> collator.compare(a.name, b.name) }
    }

    /** The zones of [country] (ISO code), e.g. "IN" -> Asia/Kolkata. */
    fun forCountry(country: String): List<String> =
        if (country.isBlank()) emptyList()
        else runCatching { android.icu.util.TimeZone.getAvailableIDs(canonical, country, null).toList() }
            .getOrDefault(emptyList())

    fun current(locale: Locale = Locale.getDefault()): TimeZoneChoice? =
        choice(TimeZone.getDefault().id, System.currentTimeMillis(), locale, TimeZoneNames.getInstance(locale))

    /** The box is sold in India: India is the recommended region wherever one is picked. */
    const val RECOMMENDED_COUNTRY: String = "IN"

    /**
     * Sets the zone (AlarmManager, needs SET_TIME_ZONE) and turns automatic time zone off, as
     * Settings does. AlarmManager only tells running processes about the new zone later, by
     * broadcast, so this process's default is updated here too: a [current] read right after a
     * pick used to return the OLD zone, the row kept showing it, and the pick looked like it had
     * not stuck (so it was made twice).
     */
    fun set(context: Context, id: String) {
        runCatching { Settings.Global.putInt(context.contentResolver, Settings.Global.AUTO_TIME_ZONE, 0) }
        context.getSystemService(AlarmManager::class.java).setTimeZone(id)
        TimeZone.getTimeZone(id).takeIf { it.id == id }?.let { TimeZone.setDefault(it) }
    }

    fun gmtOffset(offsetMs: Int): String {
        val sign = if (offsetMs < 0) "-" else "+"
        val minutes = Math.abs(offsetMs) / 60_000
        return "GMT%s%02d:%02d".format(Locale.US, sign, minutes / 60, minutes % 60)
    }

    private fun choice(id: String, now: Long, locale: Locale, names: TimeZoneNames): TimeZoneChoice? {
        val tz = TimeZone.getTimeZone(id)
        if (tz.id != id) return null
        val region = runCatching { android.icu.util.TimeZone.getRegion(id) }.getOrNull()
            ?.takeIf { it.length == 2 }.orEmpty()
        val countryName = if (region.isEmpty()) "" else Locale("", region).getDisplayCountry(locale)
        val city = if (id == "UTC") {
            tz.getDisplayName(false, TimeZone.LONG, locale)
        } else {
            runCatching { names.getExemplarLocationName(id) }.getOrNull()
                ?: id.substringAfterLast('/').replace('_', ' ')
        }
        val offset = tz.getOffset(now)
        val zoneName = tz.getDisplayName(tz.inDaylightTime(Date(now)), TimeZone.LONG, locale)
        val subtitle = if (id == "UTC") gmtOffset(offset) else "${gmtOffset(offset)} · $zoneName"
        return TimeZoneChoice(id, city, region, countryName, subtitle, offset)
    }
}

/** Where the picker is: searching, inside one country, or on the country list. */
@Stable
class TimeZonePickerState {
    var query by mutableStateOf("")
    var country by mutableStateOf<String?>(null)

    /** Back should first clear the search or leave the country (wire to the host's BackHandler). */
    val canGoBack: Boolean get() = query.isNotEmpty() || country != null

    fun back() {
        if (query.isNotEmpty()) query = "" else country = null
    }
}

@Composable
fun rememberTimeZonePickerState(): TimeZonePickerState = remember { TimeZonePickerState() }

/**
 * Time zone picker for the TV: a search box, then "Suggested" (this TV's country), then every country
 * A–Z under letter headings. A country with one zone is picked straight away; one with several opens
 * its cities. Search matches country, city, zone name or offset ("India", "Kolkata", "GMT+5:30").
 * The host handles Back with [TimeZonePickerState.canGoBack] / [TimeZonePickerState.back].
 */
@Composable
fun FranklinTimeZonePicker(
    currentId: String?,
    suggestedCountry: String?,
    onPick: (String) -> Unit,
    modifier: Modifier = Modifier,
    state: TimeZonePickerState = rememberTimeZonePickerState(),
    listState: LazyListState = rememberLazyListState(),
    contentPadding: PaddingValues = PaddingValues(),
    header: (LazyListScope.() -> Unit)? = null,
) {
    val colors = FranklinTheme.colors
    val all by produceState(emptyList<TimeZoneChoice>()) {
        value = withContext(Dispatchers.Default) { TimeZones.all() }
    }
    val countries = remember(all) { TimeZones.countries(all) }
    val current = all.firstOrNull { it.id == currentId }
    val focus = remember { FocusRequester() }
    var focusKey by remember { mutableStateOf<String?>(null) }

    // "Recommended": India first (where the box is sold), then this TV's current zone's country
    // and the language's country when they differ.
    val suggested = remember(countries, suggestedCountry, current) {
        listOfNotNull(TimeZones.RECOMMENDED_COUNTRY, current?.country, suggestedCountry?.uppercase())
            .filter { it.isNotBlank() }.distinct()
            .mapNotNull { code -> countries.firstOrNull { it.code == code } }
    }
    val openCountry = state.country?.let { code -> countries.firstOrNull { it.code == code } }
    val results = remember(all, state.query) { search(all, state.query) }

    // Focus where you are: the current zone (or your country) on entry, the first city in a country.
    LaunchedEffect(all.size, state.country) {
        if (all.isEmpty()) return@LaunchedEffect
        focusKey = when {
            openCountry != null -> "z/${(openCountry.zones.firstOrNull { it.id == currentId } ?: openCountry.zones.first()).id}"
            suggested.isNotEmpty() -> "s/${(suggested.firstOrNull { c -> c.zones.any { it.id == currentId } } ?: suggested.first()).code}"
            else -> null
        }
        if (focusKey == null) return@LaunchedEffect
        delay(50)
        runCatching { focus.requestFocus() }
    }

    fun Modifier.focusIf(key: String) = if (key == focusKey) this.focusRequester(focus) else this

    @Composable
    fun Check(selected: Boolean, focused: Boolean) {
        if (selected) Icon(
            imageVector = FranklinIcons.CheckCircle,
            contentDescription = "Current time zone",
            modifier = Modifier.size(17.dp),
            tint = if (focused) colors.onPrimary else colors.primary,
        )
    }

    fun LazyListScope.zoneRows(prefix: String, zones: List<TimeZoneChoice>, fullTitle: Boolean) {
        itemsIndexed(zones, key = { _, z -> "$prefix/${z.id}" }) { idx, z ->
            FranklinSettingRow(
                title = if (fullTitle) z.title else z.city,
                subtitle = z.subtitle,
                position = FranklinShapes.groupPosition(idx, zones.size),
                showChevron = false,
                onClick = { onPick(z.id) },
                modifier = Modifier.focusIf("$prefix/${z.id}"),
                trailingContent = if (z.id == currentId) { focused -> Check(true, focused) } else null,
            )
        }
    }

    fun LazyListScope.countryRows(prefix: String, rows: List<TimeZoneCountry>) {
        itemsIndexed(rows, key = { _, c -> "$prefix/${c.code}" }) { idx, c ->
            val single = c.zones.singleOrNull()
            val selected = c.zones.any { it.id == currentId }
            FranklinSettingRow(
                title = c.name,
                subtitle = single?.subtitle ?: (current?.takeIf { selected }?.let { "${it.city} · ${it.subtitle}" }
                    ?: "${c.zones.size} time zones"),
                position = FranklinShapes.groupPosition(idx, rows.size),
                showChevron = single == null,
                onClick = { if (single != null) onPick(single.id) else state.country = c.code },
                modifier = Modifier.focusIf("$prefix/${c.code}"),
                trailingContent = if (selected && single != null) { focused -> Check(true, focused) } else null,
            )
        }
    }

    LazyColumn(
        state = listState,
        modifier = modifier,
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(FranklinShapes.GroupGap),
    ) {
        header?.invoke(this)
        item(key = "search") {
            FranklinTextField(
                value = state.query,
                onValueChange = { state.query = it; state.country = null },
                placeholder = "Search country, city or GMT+5:30",
                leadingIcon = FranklinIcons.Search,
                compact = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        when {
            state.query.isNotBlank() -> {
                pickerHeading("Results", if (results.isEmpty()) "No matches" else "${results.size}")
                zoneRows("r", results, fullTitle = true)
            }
            openCountry != null -> {
                pickerHeading(openCountry.name, "${openCountry.zones.size} time zones")
                zoneRows("z", openCountry.zones, fullTitle = false)
            }
            else -> {
                if (suggested.isNotEmpty()) {
                    pickerHeading("Recommended")
                    countryRows("s", suggested)
                }
                countries.groupBy { initial(it.name) }.forEach { (letter, rows) ->
                    pickerHeading(letter)
                    countryRows("c", rows)
                }
                all.firstOrNull { it.id == "UTC" }?.let { utc ->
                    pickerHeading("Other")
                    zoneRows("o", listOf(utc), fullTitle = true)
                }
            }
        }
    }
}

private fun LazyListScope.pickerHeading(title: String, trailing: String? = null) {
    item(key = "h/$title") {
        androidx.compose.foundation.layout.Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 4.dp, end = 4.dp, top = 10.dp, bottom = 3.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(title, style = FranklinTheme.typography.sectionTitle, color = FranklinTheme.colors.focusSurface)
            if (trailing != null) {
                Text(trailing, style = FranklinTheme.typography.monoTag, color = FranklinTheme.colors.onSurfaceMuted)
            }
        }
    }
}

private fun fold(s: String): String =
    Normalizer.normalize(s, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").lowercase(Locale.ROOT)

/** The heading letter for a country: "Åland" under A, "Österreich" under O. */
private fun initial(name: String): String = fold(name).firstOrNull()?.uppercase() ?: "#"

/**
 * Matches every word of the query against country, city, zone name and offset (with or without
 * the 0), then ranks the hits so the country name wins: exact country, country prefix, exact
 * city, city prefix, a word of the country or city starting with the query, then anything that
 * merely contains it (zone names, offsets, ids). Ties keep the A–Z order.
 */
private fun search(all: List<TimeZoneChoice>, query: String): List<TimeZoneChoice> {
    val q = fold(query).trim().replace(Regex("\\s+"), " ")
    val words = q.split(' ').filter { it.isNotBlank() }
    if (words.isEmpty()) return emptyList()
    return all.mapNotNull { z ->
        val country = fold(z.countryName)
        val city = fold(z.city)
        val hay = "$country $city ${fold(z.subtitle)} ${fold(z.id.replace('_', ' '))} " +
            fold(z.subtitle.substringBefore(' ').replace(Regex("([+-])0"), "$1"))
        if (!words.all { hay.contains(it) }) return@mapNotNull null
        fun wordPrefix(text: String) = text.split(' ', '-', '/').any { it.startsWith(q) }
        val rank = when {
            country == q -> 0
            country.startsWith(q) -> 1
            city == q -> 2
            city.startsWith(q) -> 3
            wordPrefix(country) || wordPrefix(city) -> 4
            country.contains(q) || city.contains(q) -> 5
            else -> 6
        }
        rank to z
    }.sortedWith(compareBy<Pair<Int, TimeZoneChoice>>({ it.first }, { it.second.countryName }, { it.second.city }))
        .map { it.second }
}

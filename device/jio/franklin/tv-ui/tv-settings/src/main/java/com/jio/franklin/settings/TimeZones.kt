package com.jio.franklin.settings

import android.app.AlarmManager
import android.content.Context
import android.icu.text.TimeZoneNames
import android.provider.Settings
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** One time zone as the picker lists it: "India · Kolkata", "GMT+05:30 · India Standard Time". */
internal data class TimeZoneChoice(val id: String, val title: String, val subtitle: String, val offsetMs: Int)

/**
 * Time zones as AOSP Settings offers them: ICU's canonical location zones (one per place, no aliases),
 * named by country and city, sorted by UTC offset. This box has no SIM and no location time zone
 * provider, so automatic time zone never finds a zone on its own: the zone has to be chosen.
 */
internal object TimeZones {
    private val icuCanonical = android.icu.util.TimeZone.SystemTimeZoneType.CANONICAL_LOCATION

    fun all(locale: Locale = Locale.getDefault()): List<TimeZoneChoice> {
        val now = System.currentTimeMillis()
        val names = TimeZoneNames.getInstance(locale)
        return android.icu.util.TimeZone.getAvailableIDs(icuCanonical, null, null)
            .mapNotNull { choice(it, now, locale, names) }
            .sortedWith(compareBy<TimeZoneChoice>({ it.offsetMs }, { it.title }))
    }

    /** The zones of [country] (ISO code), e.g. "IN" -> Asia/Kolkata. */
    fun forCountry(country: String): List<String> =
        if (country.isBlank()) emptyList()
        else runCatching { android.icu.util.TimeZone.getAvailableIDs(icuCanonical, country, null).toList() }
            .getOrDefault(emptyList())

    fun current(locale: Locale = Locale.getDefault()): TimeZoneChoice? =
        choice(TimeZone.getDefault().id, System.currentTimeMillis(), locale, TimeZoneNames.getInstance(locale))

    /** Sets the zone (AlarmManager, SET_TIME_ZONE) and turns automatic time zone off, as Settings does. */
    fun set(context: Context, id: String) {
        runCatching { Settings.Global.putInt(context.contentResolver, Settings.Global.AUTO_TIME_ZONE, 0) }
        context.getSystemService(AlarmManager::class.java).setTimeZone(id)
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
        val country = region?.takeIf { it.length == 2 }?.let { Locale("", it).getDisplayCountry(locale) }.orEmpty()
        val city = runCatching { names.getExemplarLocationName(id) }.getOrNull()
            ?: id.substringAfterLast('/').replace('_', ' ')
        val title = when {
            country.isBlank() -> city
            country.equals(city, ignoreCase = true) -> country
            else -> "$country · $city"
        }
        val offset = tz.getOffset(now)
        val zoneName = tz.getDisplayName(tz.inDaylightTime(Date(now)), TimeZone.LONG, locale)
        return TimeZoneChoice(id, title, "${gmtOffset(offset)} · $zoneName", offset)
    }
}

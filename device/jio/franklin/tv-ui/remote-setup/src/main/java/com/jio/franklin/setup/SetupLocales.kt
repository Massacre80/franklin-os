package com.jio.franklin.setup

import android.app.ActivityManager
import android.content.Context
import android.content.res.Resources
import android.icu.util.ULocale
import android.os.LocaleList
import android.util.Log
import androidx.compose.runtime.Immutable
import java.util.Locale

/** One row of the language picker. [info] is the platform's `LocaleStore.LocaleInfo`. */
@Immutable
data class LanguageChoice(
    val tag: String,
    /** Native name, e.g. "हिन्दी (भारत)". */
    val label: String,
    /** Name in the current UI language, e.g. "Hindi (India)"; null when it equals [label]. */
    val subtitle: String?,
    val locale: Locale,
    val suggested: Boolean,
    val info: Any? = null,
)

/**
 * Language data straight from the platform, as TvSettings' LanguagePickerFragment and
 * CountryPickerFragment get it: `com.android.internal.app.LocaleStore` (every locale in
 * `locale_config.xml` / `LocalePicker.getSupportedLocales`, with the platform's suggestions) and
 * `LocaleHelper.LocaleInfoComparator` for ordering. The locale is applied with
 * `ActivityManager.setDeviceLocales`, which TvSettings also uses (it calls
 * `LocalePicker.updateLocales`). These are internal / @SystemApi, so they are reached by
 * reflection; this app is platform-signed and exempt from hidden-API checks.
 */
object SetupLocales {
    private const val TAG = "SetupLocales"

    private val storeClass by lazy { runCatching { Class.forName("com.android.internal.app.LocaleStore") }.getOrNull() }
    private val infoClass by lazy { runCatching { Class.forName("com.android.internal.app.LocaleStore\$LocaleInfo") }.getOrNull() }

    fun currentLocale(): Locale = Resources.getSystem().configuration.locales[0]

    /** Language tier: suggested locales first, then every language. */
    fun languages(context: Context): List<LanguageChoice> =
        runCatching { levelLocales(context, parent = null, countryMode = false) }
            .onFailure { Log.w(TAG, "LocaleStore unavailable, reading locale_config", it) }
            .getOrNull()
            ?.takeIf { it.isNotEmpty() }
            ?: fallbackLanguages()

    /** Region tier for [language]: one entry per country. A single entry means no choice is needed. */
    fun regions(context: Context, language: LanguageChoice): List<LanguageChoice> {
        if (language.info == null) return emptyList()
        return runCatching { levelLocales(context, language.info, countryMode = true) }
            .onFailure { Log.w(TAG, "LocaleStore region list failed", it) }
            .getOrDefault(emptyList())
    }

    /** The current system locale as a picker row (native name from the platform). */
    fun choiceFor(locale: Locale): LanguageChoice = runCatching {
        val info = storeClass!!.getMethod("getLocaleInfo", Locale::class.java).invoke(null, locale)!!
        toChoice(info, countryMode = false)
    }.getOrElse { icuChoice(locale) }

    /** Sets the device locale the platform way (TvSettings LanguagePickerFragment). */
    fun apply(context: Context, locale: Locale): Boolean {
        val locales = LocaleList(locale)
        val viaActivityManager = runCatching {
            ActivityManager::class.java.getMethod("setDeviceLocales", LocaleList::class.java)
                .invoke(context.getSystemService(ActivityManager::class.java), locales)
            true
        }.onFailure { Log.w(TAG, "setDeviceLocales failed", it) }.getOrDefault(false)
        if (viaActivityManager) return true
        return runCatching {
            Class.forName("com.android.internal.app.LocalePicker")
                .getMethod("updateLocales", LocaleList::class.java)
                .invoke(null, locales)
            true
        }.onFailure { Log.e(TAG, "LocalePicker.updateLocales failed", it) }.getOrDefault(false)
    }

    private fun levelLocales(context: Context, parent: Any?, countryMode: Boolean): List<LanguageChoice> {
        val store = storeClass ?: error("no LocaleStore")
        val info = infoClass ?: error("no LocaleInfo")
        val set = store.getMethod(
            "getLevelLocales", Context::class.java, Set::class.java, info, Boolean::class.javaPrimitiveType,
        ).invoke(null, context, emptySet<String>(), parent, false) as Set<*>

        @Suppress("UNCHECKED_CAST")
        val comparator = Class.forName("com.android.internal.app.LocaleHelper\$LocaleInfoComparator")
            .getConstructor(Locale::class.java, Boolean::class.javaPrimitiveType)
            .newInstance(Locale.getDefault(), countryMode) as Comparator<Any>

        return set.filterNotNull().sortedWith(comparator).map { toChoice(it, countryMode) }
    }

    private fun toChoice(info: Any, countryMode: Boolean): LanguageChoice {
        val cls = info.javaClass
        fun str(name: String) = runCatching { cls.getMethod(name).invoke(info) as String }.getOrNull()
        val locale = cls.getMethod("getLocale").invoke(info) as Locale
        val native = (if (countryMode) str("getFullCountryNameNative") else str("getFullNameNative"))
            ?.takeIf { it.isNotBlank() } ?: locale.getDisplayName(locale)
        val ui = if (countryMode) locale.displayCountry else str("getFullNameInUiLanguage") ?: locale.displayName
        return LanguageChoice(
            tag = locale.toLanguageTag(),
            label = native,
            subtitle = ui.takeIf { !it.equals(native, ignoreCase = true) },
            locale = locale,
            suggested = runCatching { cls.getMethod("isSuggested").invoke(info) as Boolean }.getOrDefault(false),
            info = info,
        )
    }

    /** Flat list from `com.android.internal.R.array.supported_locales` if LocaleStore is unreachable. */
    private fun fallbackLanguages(): List<LanguageChoice> {
        val res = Resources.getSystem()
        val id = res.getIdentifier("supported_locales", "array", "android")
        val tags = if (id != 0) res.getStringArray(id).toList() else res.assets.locales.toList()
        return tags.asSequence()
            .map { Locale.forLanguageTag(it) }
            .filter { it.language.isNotEmpty() && !LocaleList.isPseudoLocale(ULocale.forLocale(it)) }
            .distinctBy { it.toLanguageTag() }
            .map { icuChoice(it) }
            .sortedBy { it.label.lowercase() }
            .toList()
    }

    private fun icuChoice(locale: Locale): LanguageChoice {
        val native = ULocale.getDisplayNameWithDialect(locale.toLanguageTag(), ULocale.forLocale(locale))
            .replaceFirstChar { it.titlecase(locale) }
        val ui = locale.displayName
        return LanguageChoice(
            tag = locale.toLanguageTag(),
            label = native,
            subtitle = ui.takeIf { !it.equals(native, ignoreCase = true) },
            locale = locale,
            suggested = false,
        )
    }
}

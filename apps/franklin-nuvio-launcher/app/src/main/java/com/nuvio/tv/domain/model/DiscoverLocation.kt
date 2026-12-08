package com.nuvio.tv.domain.model

enum class DiscoverLocation {
    OFF,
    IN_SEARCH,
    /** Discover is a page of its own, a tab in the launcher's top bar. */
    IN_TOP_BAR;

    companion object {
        /** Name saved before the side menu became the top bar. */
        private const val LEGACY_IN_SIDEBAR = "IN_SIDEBAR"

        fun fromLegacySearchDiscoverEnabled(enabled: Boolean): DiscoverLocation =
            if (enabled) IN_SEARCH else OFF

        /** A saved or synced value; the side menu's old value is the top bar's. Null when unknown. */
        fun fromStored(value: String?): DiscoverLocation? = when (value) {
            null -> null
            LEGACY_IN_SIDEBAR -> IN_TOP_BAR
            else -> entries.firstOrNull { it.name == value }
        }
    }
}

package com.nuvio.tv.data.local

import androidx.datastore.preferences.core.emptyPreferences
import com.nuvio.tv.domain.model.DiscoverLocation
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DiscoverLocationMigrationTest {

    private val legacyKey = legacySearchDiscoverEnabledKey
    private val newKey = discoverLocationKey
    private val lastNonOffKey = lastNonOffDiscoverLocationKey

    @Test
    fun `shouldMigrate is true when legacy key present`() = runBlocking {
        val prefs = emptyPreferences().toMutablePreferences().apply {
            this[legacyKey] = true
        }.toPreferences()
        assertTrue(discoverLocationMigration.shouldMigrate(prefs))
    }

    @Test
    fun `shouldMigrate is false when legacy key absent`() = runBlocking {
        assertFalse(discoverLocationMigration.shouldMigrate(emptyPreferences()))
    }

    @Test
    fun `migrate with legacy true and no remembered yields IN_SEARCH`() = runBlocking {
        val prefs = emptyPreferences().toMutablePreferences().apply {
            this[legacyKey] = true
        }.toPreferences()
        val migrated = discoverLocationMigration.migrate(prefs)
        assertEquals(DiscoverLocation.IN_SEARCH.name, migrated[newKey])
        assertNull(migrated[legacyKey])
    }

    @Test
    fun `migrate with legacy false yields OFF`() = runBlocking {
        val prefs = emptyPreferences().toMutablePreferences().apply {
            this[legacyKey] = false
        }.toPreferences()
        val migrated = discoverLocationMigration.migrate(prefs)
        assertEquals(DiscoverLocation.OFF.name, migrated[newKey])
        assertNull(migrated[legacyKey])
    }

    @Test
    fun `migrate with legacy true and remembered IN_TOP_BAR restores IN_TOP_BAR`() = runBlocking {
        val prefs = emptyPreferences().toMutablePreferences().apply {
            this[legacyKey] = true
            this[lastNonOffKey] = DiscoverLocation.IN_TOP_BAR.name
        }.toPreferences()
        val migrated = discoverLocationMigration.migrate(prefs)
        assertEquals(DiscoverLocation.IN_TOP_BAR.name, migrated[newKey])
    }

    @Test
    fun `migrate maps the side menu's remembered IN_SIDEBAR to IN_TOP_BAR`() = runBlocking {
        val prefs = emptyPreferences().toMutablePreferences().apply {
            this[legacyKey] = true
            this[lastNonOffKey] = "IN_SIDEBAR"
        }.toPreferences()
        val migrated = discoverLocationMigration.migrate(prefs)
        assertEquals(DiscoverLocation.IN_TOP_BAR.name, migrated[newKey])
    }

    @Test
    fun `fromStored reads the side menu's value as the top bar and rejects unknown values`() {
        assertEquals(DiscoverLocation.IN_TOP_BAR, DiscoverLocation.fromStored("IN_SIDEBAR"))
        assertEquals(DiscoverLocation.IN_TOP_BAR, DiscoverLocation.fromStored("IN_TOP_BAR"))
        assertEquals(DiscoverLocation.IN_SEARCH, DiscoverLocation.fromStored("IN_SEARCH"))
        assertNull(DiscoverLocation.fromStored("SOMETHING_ELSE"))
        assertNull(DiscoverLocation.fromStored(null))
    }

    @Test
    fun `migrate ignores OFF as remembered fallback`() = runBlocking {
        val prefs = emptyPreferences().toMutablePreferences().apply {
            this[legacyKey] = true
            this[lastNonOffKey] = DiscoverLocation.OFF.name
        }.toPreferences()
        val migrated = discoverLocationMigration.migrate(prefs)
        assertEquals(DiscoverLocation.IN_SEARCH.name, migrated[newKey])
    }

    @Test
    fun `migrate does not overwrite existing new key`() = runBlocking {
        val prefs = emptyPreferences().toMutablePreferences().apply {
            this[legacyKey] = false
            this[newKey] = DiscoverLocation.IN_TOP_BAR.name
        }.toPreferences()
        val migrated = discoverLocationMigration.migrate(prefs)
        assertEquals(DiscoverLocation.IN_TOP_BAR.name, migrated[newKey])
        assertNull(migrated[legacyKey])
    }

    @Test
    fun `migrate is idempotent across runs`() = runBlocking {
        val prefs = emptyPreferences().toMutablePreferences().apply {
            this[legacyKey] = true
        }.toPreferences()
        val first = discoverLocationMigration.migrate(prefs)
        assertFalse(discoverLocationMigration.shouldMigrate(first))
        val second = discoverLocationMigration.migrate(first)
        assertEquals(first[newKey], second[newKey])
    }
}

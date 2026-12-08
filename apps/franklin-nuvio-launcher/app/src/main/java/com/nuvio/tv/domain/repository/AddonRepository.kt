package com.nuvio.tv.domain.repository

import com.nuvio.tv.core.network.NetworkResult
import com.nuvio.tv.domain.model.Addon
import kotlinx.coroutines.flow.Flow

interface AddonRepository {
    fun getInstalledAddons(): Flow<List<Addon>>
    suspend fun fetchAddon(baseUrl: String): NetworkResult<Addon>
    suspend fun addAddon(url: String)
    suspend fun removeAddon(url: String)
    suspend fun setAddonOrder(urls: List<String>)
    suspend fun setAddonEnabled(url: String, enabled: Boolean)

    /**
     * Re-fetch the manifest of every enabled addon that has none cached, e.g. when Nuvio started
     * without internet and those addons are still catalog-less placeholders. Returns true when at
     * least one addon was missing and a fetch was started.
     */
    suspend fun retryUnavailableAddons(): Boolean = false
}

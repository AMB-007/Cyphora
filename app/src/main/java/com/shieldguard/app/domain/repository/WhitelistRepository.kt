package com.shieldguard.app.domain.repository

import com.shieldguard.app.domain.model.WhitelistApp
import kotlinx.coroutines.flow.Flow

interface WhitelistRepository {
    fun observeWhitelist(): Flow<List<WhitelistApp>>

    suspend fun getWhitelistedPackageNames(): Set<String>

    suspend fun addToWhitelist(packageName: String, label: String)

    suspend fun removeFromWhitelist(packageName: String)
}

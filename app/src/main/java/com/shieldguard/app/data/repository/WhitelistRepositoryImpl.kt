package com.shieldguard.app.data.repository

import com.shieldguard.app.data.local.WhitelistDao
import com.shieldguard.app.data.local.WhitelistEntity
import com.shieldguard.app.di.IoDispatcher
import com.shieldguard.app.domain.model.WhitelistApp
import com.shieldguard.app.domain.repository.WhitelistRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class WhitelistRepositoryImpl @Inject constructor(
    private val whitelistDao: WhitelistDao,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : WhitelistRepository {

    override fun observeWhitelist(): Flow<List<WhitelistApp>> =
        whitelistDao.observeAll().map { entities ->
            entities.map { entity ->
                WhitelistApp(
                    packageName = entity.packageName,
                    label = entity.label,
                    addedAt = entity.addedAt,
                )
            }
        }

    override suspend fun getWhitelistedPackageNames(): Set<String> = withContext(ioDispatcher) {
        whitelistDao.getAllPackageNames().toSet()
    }

    override suspend fun addToWhitelist(packageName: String, label: String) {
        withContext(ioDispatcher) {
            whitelistDao.insert(
                WhitelistEntity(
                    packageName = packageName,
                    label = label,
                    addedAt = System.currentTimeMillis(),
                ),
            )
        }
    }

    override suspend fun removeFromWhitelist(packageName: String) {
        withContext(ioDispatcher) {
            whitelistDao.deleteByPackageName(packageName)
        }
    }
}

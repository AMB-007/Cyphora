package com.shieldguard.app.di

import com.shieldguard.app.data.preferences.PreferencesRepositoryImpl
import com.shieldguard.app.data.repository.AppSecurityRepositoryImpl
import com.shieldguard.app.data.repository.JunkRepositoryImpl
import com.shieldguard.app.data.repository.ScanHistoryRepositoryImpl
import com.shieldguard.app.data.repository.WhitelistRepositoryImpl
import com.shieldguard.app.data.scanner.AndroidApkArchiveInspector
import com.shieldguard.app.data.scanner.AndroidMediaScanNotifier
import com.shieldguard.app.data.scanner.AndroidPackageInfoProvider
import com.shieldguard.app.data.scanner.ApkArchiveInspector
import com.shieldguard.app.data.scanner.MediaScanNotifier
import com.shieldguard.app.data.scanner.PackageInfoProvider
import com.shieldguard.app.domain.repository.AppSecurityRepository
import com.shieldguard.app.domain.repository.JunkRepository
import com.shieldguard.app.domain.repository.PreferencesRepository
import com.shieldguard.app.domain.repository.ScanHistoryRepository
import com.shieldguard.app.domain.repository.WhitelistRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {

    @Binds
    @Singleton
    abstract fun bindAppSecurityRepository(
        impl: AppSecurityRepositoryImpl,
    ): AppSecurityRepository

    @Binds
    @Singleton
    abstract fun bindJunkRepository(
        impl: JunkRepositoryImpl,
    ): JunkRepository

    @Binds
    @Singleton
    abstract fun bindWhitelistRepository(
        impl: WhitelistRepositoryImpl,
    ): WhitelistRepository

    @Binds
    @Singleton
    abstract fun bindScanHistoryRepository(
        impl: ScanHistoryRepositoryImpl,
    ): ScanHistoryRepository

    @Binds
    @Singleton
    abstract fun bindPreferencesRepository(
        impl: PreferencesRepositoryImpl,
    ): PreferencesRepository

    @Binds
    @Singleton
    abstract fun bindPackageInfoProvider(
        impl: AndroidPackageInfoProvider,
    ): PackageInfoProvider

    @Binds
    @Singleton
    abstract fun bindApkArchiveInspector(
        impl: AndroidApkArchiveInspector,
    ): ApkArchiveInspector

    @Binds
    @Singleton
    abstract fun bindMediaScanNotifier(
        impl: AndroidMediaScanNotifier,
    ): MediaScanNotifier
}

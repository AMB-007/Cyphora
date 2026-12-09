package com.shieldguard.app.worker

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.shieldguard.app.data.scanner.PackageInfoProvider
import com.shieldguard.app.domain.repository.PreferencesRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Dynamically registered receiver inside [ProtectionService] for `Intent.ACTION_PACKAGE_ADDED`.
 * Note: manifest-declared `ACTION_PACKAGE_ADDED` receivers are blocked by implicit-broadcast
 * restrictions on Android 8.0+ (API 26+), so dynamic registration inside a foreground service
 * is required for reliable real-time detection.
 */
class PackageAddedReceiver(
    private val preferencesRepository: PreferencesRepository,
    private val packageInfoProvider: PackageInfoProvider,
    private val workScheduler: WorkScheduler,
    private val ioDispatcher: CoroutineDispatcher,
) : BroadcastReceiver() {

    private val receiverScope = CoroutineScope(SupervisorJob() + ioDispatcher)

    override fun onReceive(context: Context?, intent: Intent?) {
        if (intent?.action != Intent.ACTION_PACKAGE_ADDED) return
        val packageName = intent.data?.schemeSpecificPart ?: return
        if (packageName == packageInfoProvider.selfPackageName) return

        val isReplacing = intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)
        val pendingResult = goAsync()

        receiverScope.launch {
            try {
                val currentVersion = packageInfoProvider.getPackage(packageName)?.versionCode
                if (isReplacing) {
                    val previousVersion = preferencesRepository.getKnownPackageVersion(packageName)
                    if (previousVersion != null && currentVersion != null && previousVersion == currentVersion) {
                        return@launch
                    }
                }
                if (currentVersion != null) {
                    preferencesRepository.setKnownPackageVersion(packageName, currentVersion)
                }
                workScheduler.enqueueSinglePackageScan(packageName)
            } finally {
                pendingResult.finish()
            }
        }
    }
}

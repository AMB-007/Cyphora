package com.shieldguard.app.worker

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.shieldguard.app.domain.model.ScheduledScanInterval
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class WorkScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
    private val workManager: WorkManager,
) {
    fun schedulePeriodicScan(interval: ScheduledScanInterval) {
        val constraints = Constraints.Builder()
            .setRequiresBatteryNotLow(true)
            .build()

        val request = PeriodicWorkRequestBuilder<PeriodicScanWorker>(
            repeatInterval = interval.hours,
            repeatIntervalTimeUnit = TimeUnit.HOURS,
        )
            .setConstraints(constraints)
            .setBackoffCriteria(
                BackoffPolicy.EXPONENTIAL,
                15L,
                TimeUnit.MINUTES,
            )
            .build()

        workManager.enqueueUniquePeriodicWork(
            PERIODIC_SCAN_WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            request,
        )
    }

    fun cancelPeriodicScan() {
        workManager.cancelUniqueWork(PERIODIC_SCAN_WORK_NAME)
    }

    fun enqueueSinglePackageScan(packageName: String) {
        val request = OneTimeWorkRequestBuilder<SinglePackageScanWorker>()
            .setInputData(workDataOf(SinglePackageScanWorker.KEY_PACKAGE_NAME to packageName))
            .build()

        workManager.enqueueUniqueWork(
            "cyphora_pkg_scan_$packageName",
            ExistingWorkPolicy.REPLACE,
            request,
        )
    }

    fun startProtectionService(): Boolean {
        val intent = Intent(context, ProtectionService::class.java)
        return runCatching {
            ContextCompat.startForegroundService(context, intent)
            true
        }.getOrDefault(false)
    }

    fun stopProtectionService() {
        val intent = Intent(context, ProtectionService::class.java)
        runCatching {
            context.stopService(intent)
        }
    }

    companion object {
        const val PERIODIC_SCAN_WORK_NAME = "cyphora_periodic_scan"
    }
}

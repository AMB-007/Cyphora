package com.shieldguard.app.worker

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.shieldguard.app.domain.model.Severity
import com.shieldguard.app.domain.repository.AppSecurityRepository
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException

@HiltWorker
class SinglePackageScanWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val appSecurityRepository: AppSecurityRepository,
    private val notificationHelper: NotificationHelper,
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val packageName = inputData.getString(KEY_PACKAGE_NAME) ?: return Result.failure()

        return try {
            val findings = appSecurityRepository.scanSinglePackage(packageName)
            val actionable = findings.filter { it.severity.scorePenalty >= Severity.MEDIUM.scorePenalty }
            val topFinding = actionable.maxByOrNull { it.severity.scorePenalty }
            if (topFinding != null) {
                notificationHelper.postPackageThreatNotification(topFinding)
            }
            Result.success()
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            Result.retry()
        }
    }

    companion object {
        const val KEY_PACKAGE_NAME = "package_name"
    }
}

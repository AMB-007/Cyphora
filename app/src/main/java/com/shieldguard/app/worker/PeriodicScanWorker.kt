package com.shieldguard.app.worker

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.shieldguard.app.domain.model.JunkScanState
import com.shieldguard.app.domain.model.ScanHistoryRecord
import com.shieldguard.app.domain.model.ScanType
import com.shieldguard.app.domain.repository.AppSecurityRepository
import com.shieldguard.app.domain.repository.JunkRepository
import com.shieldguard.app.domain.repository.PreferencesRepository
import com.shieldguard.app.domain.repository.ScanHistoryRepository
import com.shieldguard.app.domain.repository.WhitelistRepository
import com.shieldguard.app.domain.usecase.CalculateHealthScoreUseCase
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException

@HiltWorker
class PeriodicScanWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val appSecurityRepository: AppSecurityRepository,
    private val junkRepository: JunkRepository,
    private val whitelistRepository: WhitelistRepository,
    private val scanHistoryRepository: ScanHistoryRepository,
    private val preferencesRepository: PreferencesRepository,
    private val calculateHealthScoreUseCase: CalculateHealthScoreUseCase,
    private val notificationHelper: NotificationHelper,
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val startMs = System.currentTimeMillis()
        return try {
            val appOutput = appSecurityRepository.scanInstalledApps()

            var junkBytesFound = 0L
            if (junkRepository.hasStorageAccess()) {
                junkRepository.scanJunk().collect { state ->
                    if (state is JunkScanState.Result) {
                        junkBytesFound = state.totalBytes
                    }
                }
            }

            val completedAtMs = System.currentTimeMillis()
            val durationMs = (completedAtMs - startMs).coerceAtLeast(1L)
            val whitelisted = whitelistRepository.getWhitelistedPackageNames()
            val healthScore = calculateHealthScoreUseCase(
                findings = appOutput.findings,
                whitelistedPackages = whitelisted,
                junkBytes = junkBytesFound,
                lastScanTimestampMs = completedAtMs,
                nowMs = completedAtMs,
            )

            scanHistoryRepository.saveHistory(
                ScanHistoryRecord(
                    timestamp = completedAtMs,
                    type = ScanType.SCHEDULED_SCAN,
                    durationMs = durationMs,
                    appsScanned = appOutput.appsScanned,
                    threatsFound = appOutput.findings.size,
                    junkBytesFound = junkBytesFound,
                    junkBytesCleaned = 0L,
                    score = healthScore.score,
                ),
            )

            preferencesRepository.updateLastScanSummary(
                timestamp = completedAtMs,
                score = healthScore.score,
                appsScanned = appOutput.appsScanned,
                threatsFound = appOutput.findings.size,
                junkBytesFound = junkBytesFound,
            )

            val currentKeys = appOutput.findings
                .map { "${it.packageName}:${it.type.name}" }
                .toSet()
            val previousKeys = preferencesRepository.getLastAlertedFindingKeys()
            val newFindings = appOutput.findings.filter {
                "${it.packageName}:${it.type.name}" !in previousKeys
            }
            preferencesRepository.setLastAlertedFindingKeys(currentKeys)

            if (newFindings.isNotEmpty()) {
                val topLabel = newFindings.maxBy { it.severity.scorePenalty }.appLabel
                notificationHelper.postScheduledScanAlert(
                    newFindingsCount = newFindings.size,
                    topFindingLabel = topLabel,
                )
            }

            Result.success()
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            Result.retry()
        }
    }
}

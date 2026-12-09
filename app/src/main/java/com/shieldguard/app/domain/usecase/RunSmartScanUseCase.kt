package com.shieldguard.app.domain.usecase

import com.shieldguard.app.domain.model.JunkScanState
import com.shieldguard.app.domain.model.ScanHistoryRecord
import com.shieldguard.app.domain.model.ScanResult
import com.shieldguard.app.domain.model.ScanType
import com.shieldguard.app.domain.model.SmartScanPhase
import com.shieldguard.app.domain.model.SmartScanProgress
import com.shieldguard.app.domain.repository.PreferencesRepository
import com.shieldguard.app.domain.repository.ScanHistoryRepository
import com.shieldguard.app.domain.repository.WhitelistRepository
import javax.inject.Inject

/**
 * Sequentially executes an installed-app security scan followed by a storage junk scan
 * (when storage access is granted), computes the updated health score, persists a
 * [ScanHistoryRecord], and updates preference summary metadata.
 */
class RunSmartScanUseCase @Inject constructor(
    private val scanAppsUseCase: ScanAppsUseCase,
    private val scanJunkUseCase: ScanJunkUseCase,
    private val calculateHealthScoreUseCase: CalculateHealthScoreUseCase,
    private val whitelistRepository: WhitelistRepository,
    private val scanHistoryRepository: ScanHistoryRepository,
    private val preferencesRepository: PreferencesRepository,
) {
    suspend operator fun invoke(
        onProgress: (SmartScanProgress) -> Unit = {},
    ): ScanResult {
        val startMs = System.currentTimeMillis()
        val hasStorageAccess = scanJunkUseCase.hasStorageAccess()
        val appWeight = if (hasStorageAccess) 0.6f else 0.9f

        onProgress(SmartScanProgress(SmartScanPhase.SCANNING_APPS, 0.02f, ""))
        val appOutput = scanAppsUseCase { appProgress ->
            val fraction = if (appProgress.totalCount > 0) {
                appProgress.scannedCount.toFloat() / appProgress.totalCount.toFloat()
            } else {
                0f
            }
            onProgress(
                SmartScanProgress(
                    phase = SmartScanPhase.SCANNING_APPS,
                    progress = (fraction * appWeight).coerceIn(0f, appWeight),
                    currentItem = appProgress.currentPackage,
                ),
            )
        }

        var junkBytesFound = 0L
        if (hasStorageAccess) {
            onProgress(SmartScanProgress(SmartScanPhase.SCANNING_JUNK, appWeight, ""))
            scanJunkUseCase().collect { junkState ->
                when (junkState) {
                    is JunkScanState.Scanning -> {
                        val junkFraction = junkState.progress.coerceIn(0f, 1f)
                        onProgress(
                            SmartScanProgress(
                                phase = SmartScanPhase.SCANNING_JUNK,
                                progress = appWeight + junkFraction * 0.3f,
                                currentItem = junkState.currentPath,
                            ),
                        )
                    }
                    is JunkScanState.Result -> {
                        junkBytesFound = junkState.totalBytes
                    }
                    is JunkScanState.Error -> {
                        // Keep partial app scan result if storage scan fails unexpectedly
                        junkBytesFound = 0L
                    }
                    JunkScanState.Idle -> Unit
                }
            }
        }

        onProgress(SmartScanProgress(SmartScanPhase.SAVING_RESULTS, 0.94f, ""))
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
                type = ScanType.SMART_SCAN,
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

        onProgress(SmartScanProgress(SmartScanPhase.COMPLETED, 1f, ""))
        return ScanResult(
            timestamp = completedAtMs,
            type = ScanType.SMART_SCAN,
            durationMs = durationMs,
            appsScanned = appOutput.appsScanned,
            findings = appOutput.findings,
            junkBytesFound = junkBytesFound,
            junkBytesCleaned = 0L,
            healthScore = healthScore,
        )
    }
}

package com.shieldguard.app.domain.usecase

import com.shieldguard.app.domain.model.HealthScore
import com.shieldguard.app.domain.model.ScoreBand
import com.shieldguard.app.domain.model.ThreatFinding
import javax.inject.Inject
import kotlin.math.roundToInt

/**
 * Computes a deterministic 0–100 device security & storage health score.
 *
 * Formula:
 * 1. Start at 100.
 * 2. For every unwhitelisted [ThreatFinding], subtract severity penalty:
 *    - CRITICAL: 25
 *    - HIGH: 12
 *    - MEDIUM: 5
 *    - LOW: 2
 * 3. For recoverable junk above 1 GiB (1,073,741,824 bytes), subtract up to 15 points
 *    scaled linearly across the 1 GiB to 5 GiB range (saturating at 5 GiB = 15 points).
 * 4. Subtract 10 points if no scan has completed within the last 7 days (or never scanned).
 * 5. Clamp the final score to [0, 100].
 */
class CalculateHealthScoreUseCase @Inject constructor() {

    operator fun invoke(
        findings: List<ThreatFinding>,
        whitelistedPackages: Set<String> = emptySet(),
        junkBytes: Long = 0L,
        lastScanTimestampMs: Long? = null,
        nowMs: Long = System.currentTimeMillis(),
    ): HealthScore {
        val threatPenalty = findings
            .asSequence()
            .filterNot { it.packageName in whitelistedPackages }
            .sumOf { it.severity.scorePenalty }

        val junkPenalty = if (junkBytes <= ONE_GIB_BYTES) {
            0
        } else {
            val excessBytes = (junkBytes - ONE_GIB_BYTES).coerceAtMost(JUNK_LINEAR_RANGE_BYTES)
            ((excessBytes.toDouble() / JUNK_LINEAR_RANGE_BYTES.toDouble()) * MAX_JUNK_PENALTY)
                .roundToInt()
                .coerceIn(0, MAX_JUNK_PENALTY)
        }

        val stalenessPenalty = if (
            lastScanTimestampMs == null ||
            (nowMs - lastScanTimestampMs) > SEVEN_DAYS_MS
        ) {
            STALENESS_PENALTY
        } else {
            0
        }

        val score = (BASE_SCORE - threatPenalty - junkPenalty - stalenessPenalty).coerceIn(0, 100)
        val band = when {
            score >= 80 -> ScoreBand.HEALTHY
            score >= 50 -> ScoreBand.ATTENTION
            else -> ScoreBand.CRITICAL
        }

        return HealthScore(
            score = score,
            band = band,
            threatPenalty = threatPenalty,
            junkPenalty = junkPenalty,
            stalenessPenalty = stalenessPenalty,
        )
    }

    companion object {
        const val BASE_SCORE = 100
        const val ONE_GIB_BYTES = 1_073_741_824L
        const val JUNK_LINEAR_RANGE_BYTES = 4L * ONE_GIB_BYTES // Saturates at 5 GiB
        const val MAX_JUNK_PENALTY = 15
        const val SEVEN_DAYS_MS = 7L * 24L * 60L * 60L * 1000L
        const val STALENESS_PENALTY = 10
    }
}

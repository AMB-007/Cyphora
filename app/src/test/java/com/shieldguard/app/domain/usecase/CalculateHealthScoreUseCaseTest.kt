package com.shieldguard.app.domain.usecase

import com.shieldguard.app.domain.model.ScoreBand
import com.shieldguard.app.domain.model.Severity
import com.shieldguard.app.domain.model.ThreatFinding
import com.shieldguard.app.domain.model.ThreatType
import org.junit.Assert.assertEquals
import org.junit.Test

class CalculateHealthScoreUseCaseTest {

    private val useCase = CalculateHealthScoreUseCase()
    private val nowMs = 1_700_000_000_000L

    private fun fakeFinding(
        pkg: String,
        severity: Severity,
        type: ThreatType = ThreatType.RISKY_PERMISSIONS,
    ) = ThreatFinding(
        packageName = pkg,
        appLabel = pkg,
        versionName = "1.0",
        type = type,
        severity = severity,
        reasons = listOf("test"),
        sha256 = "abc",
    )

    @Test
    fun `returns 100 healthy when clean, low junk, and recently scanned`() {
        val result = useCase(
            findings = emptyList(),
            whitelistedPackages = emptySet(),
            junkBytes = 500_000_000L,
            lastScanTimestampMs = nowMs - 60_000L,
            nowMs = nowMs,
        )
        assertEquals(100, result.score)
        assertEquals(ScoreBand.HEALTHY, result.band)
        assertEquals(0, result.threatPenalty)
        assertEquals(0, result.junkPenalty)
        assertEquals(0, result.stalenessPenalty)
    }

    @Test
    fun `subtracts severity penalties and ignores whitelisted packages`() {
        val findings = listOf(
            fakeFinding("com.bad.critical", Severity.CRITICAL), // 25
            fakeFinding("com.bad.high", Severity.HIGH), // 12
            fakeFinding("com.bad.medium", Severity.MEDIUM), // 5
            fakeFinding("com.bad.low", Severity.LOW), // 2
            fakeFinding("com.trusted.app", Severity.CRITICAL), // excluded
        )

        val result = useCase(
            findings = findings,
            whitelistedPackages = setOf("com.trusted.app"),
            junkBytes = 0L,
            lastScanTimestampMs = nowMs,
            nowMs = nowMs,
        )

        assertEquals(44, result.threatPenalty)
        assertEquals(56, result.score)
        assertEquals(ScoreBand.ATTENTION, result.band)
    }

    @Test
    fun `applies linear junk penalty above 1 GiB up to 15 points`() {
        val oneGb = CalculateHealthScoreUseCase.ONE_GIB_BYTES
        val atThreshold = useCase(
            findings = emptyList(),
            junkBytes = oneGb,
            lastScanTimestampMs = nowMs,
            nowMs = nowMs,
        )
        val atMidpoint = useCase(
            findings = emptyList(),
            junkBytes = 3L * oneGb,
            lastScanTimestampMs = nowMs,
            nowMs = nowMs,
        )
        val aboveMax = useCase(
            findings = emptyList(),
            junkBytes = 10L * oneGb,
            lastScanTimestampMs = nowMs,
            nowMs = nowMs,
        )

        assertEquals(0, atThreshold.junkPenalty)
        assertEquals(8, atMidpoint.junkPenalty)
        assertEquals(15, aboveMax.junkPenalty)
        assertEquals(85, aboveMax.score)
    }

    @Test
    fun `subtracts 10 when never scanned or older than 7 days`() {
        val neverScanned = useCase(
            findings = emptyList(),
            lastScanTimestampMs = null,
            nowMs = nowMs,
        )
        val staleScan = useCase(
            findings = emptyList(),
            lastScanTimestampMs = nowMs - CalculateHealthScoreUseCase.SEVEN_DAYS_MS - 1L,
            nowMs = nowMs,
        )
        val boundaryScan = useCase(
            findings = emptyList(),
            lastScanTimestampMs = nowMs - CalculateHealthScoreUseCase.SEVEN_DAYS_MS,
            nowMs = nowMs,
        )

        assertEquals(10, neverScanned.stalenessPenalty)
        assertEquals(90, neverScanned.score)
        assertEquals(10, staleScan.stalenessPenalty)
        assertEquals(0, boundaryScan.stalenessPenalty)
    }

    @Test
    fun `clamps score between 0 and 100 and reports critical band below 50`() {
        val findings = List(6) { index ->
            fakeFinding("com.bad.$index", Severity.CRITICAL)
        }
        val result = useCase(
            findings = findings,
            junkBytes = 10L * CalculateHealthScoreUseCase.ONE_GIB_BYTES,
            lastScanTimestampMs = null,
            nowMs = nowMs,
        )

        assertEquals(0, result.score)
        assertEquals(ScoreBand.CRITICAL, result.band)
    }
}

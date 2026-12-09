package com.shieldguard.app.domain.model

/**
 * Severity classification for detected security findings.
 * [scorePenalty] defines the deterministic point deduction used by the health score calculator.
 */
enum class Severity(val scorePenalty: Int) {
    CRITICAL(25),
    HIGH(12),
    MEDIUM(5),
    LOW(2),
}

enum class ThreatType {
    KNOWN_MALWARE,
    RISKY_PERMISSIONS,
    SIDELOADED,
    HIDDEN_ICON,
    DEVICE_ADMIN,
}

data class ThreatFinding(
    val packageName: String,
    val appLabel: String,
    val versionName: String,
    val type: ThreatType,
    val severity: Severity,
    val reasons: List<String>,
    val sha256: String,
)

data class ThreatSignature(
    val sha256: String,
    val name: String,
    val family: String,
    val severity: Severity,
    val description: String,
)

data class ThreatDatabase(
    val version: Int,
    val updatedAt: String,
    val entries: List<ThreatSignature>,
)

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
    YARA_MATCH,
    ML_HEURISTIC,
    RISKY_PERMISSIONS,
    NOTIFICATION_LISTENER,
    DEBUG_CERTIFICATE,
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
    val mlRiskPercent: Int? = null,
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

enum class YaraPatternKind {
    TEXT,
    HEX,
    REGEX,
}

enum class YaraTargetScope {
    MANIFEST,
    DEX,
    ASSETS,
    SO_NAMES,
}

enum class YaraMatchMode {
    ALL,
    ANY,
    AT_LEAST,
}

data class YaraPatternSpec(
    val id: String,
    val kind: YaraPatternKind,
    val value: String,
    val caseSensitive: Boolean = true,
    val weight: Double = 1.0,
)

data class YaraRuleSpec(
    val id: String,
    val name: String,
    val family: String,
    val severity: Severity,
    val description: String,
    val scopes: Set<YaraTargetScope>,
    val mode: YaraMatchMode,
    val minMatchCount: Int = 1,
    val patterns: List<YaraPatternSpec>,
)

data class YaraRuleHit(
    val ruleId: String,
    val ruleName: String,
    val family: String,
    val severity: Severity,
    val description: String,
    val matchedEvidence: List<String>,
)

data class MlFeatureAttribution(
    val featureKey: String,
    val label: String,
    val value: Double,
    val weight: Double,
    val contribution: Double,
)

data class MlClassificationResult(
    val probability: Double,
    val riskPercent: Int,
    val severity: Severity?,
    val topReasons: List<MlFeatureAttribution>,
)

enum class ThreatDbSource {
    BUNDLED_SIGNED,
    USER_IMPORTED_SIGNED,
}

data class ThreatIntelStatus(
    val version: Int,
    val updatedAt: String,
    val signatureCount: Int,
    val yaraRuleCount: Int,
    val mlModelVersion: Int,
    val mlFeatureCount: Int,
    val source: ThreatDbSource,
    val verifiedSignatureValid: Boolean,
    val keyId: String,
)

data class BundleImportResult(
    val success: Boolean,
    val version: Int = 0,
    val updatedAt: String = "",
    val errorMessage: String? = null,
)

data class PreInstallApkReport(
    val fileName: String,
    val packageName: String,
    val appLabel: String,
    val versionName: String,
    val versionCode: Long,
    val sha256: String,
    val sizeBytes: Long,
    val signerSha256s: List<String>,
    val isDebugSigned: Boolean,
    val requestedPermissions: List<String>,
    val dangerousPermissions: List<String>,
    val yaraHits: List<YaraRuleHit>,
    val mlResult: MlClassificationResult,
    val findings: List<ThreatFinding>,
)

data class DormantAppInfo(
    val packageName: String,
    val appLabel: String,
    val versionName: String,
    val lastUsedTimestampMs: Long?,
    val daysSinceLastUse: Int?,
    val neverUsedSinceStatsWindow: Boolean,
    val apkBytes: Long,
)

package com.shieldguard.app.data.assets

import kotlinx.serialization.Serializable

/**
 * Cryptographically signed offline threat intelligence envelope.
 * [canonicalPayload] holds the exact UTF-8 serialized [ThreatBundlePayloadDto] signed by ECDSA.
 */
@Serializable
data class SignedThreatBundleEnvelope(
    val algorithm: String,
    val keyId: String,
    val canonicalPayload: String,
    val signatureBase64: String,
)

@Serializable
data class ThreatBundlePayloadDto(
    val version: Int,
    val updatedAt: String,
    val signatures: List<ThreatEntryDto>,
    val yaraRules: List<YaraRuleDto>,
    val mlModel: MalwareMlModelDto,
)

@Serializable
data class YaraRuleDto(
    val id: String,
    val name: String,
    val family: String,
    val severity: String,
    val description: String,
    val scopes: List<String>,
    val mode: String,
    val minMatchCount: Int = 1,
    val patterns: List<YaraPatternDto>,
)

@Serializable
data class YaraPatternDto(
    val id: String,
    val kind: String,
    val value: String,
    val caseSensitive: Boolean = true,
    val weight: Double = 1.0,
)

@Serializable
data class MalwareMlModelDto(
    val modelVersion: Int,
    val bias: Double,
    val thresholdMedium: Double,
    val thresholdHigh: Double,
    val thresholdCritical: Double,
    val features: List<MlFeatureWeightDto>,
)

@Serializable
data class MlFeatureWeightDto(
    val key: String,
    val label: String,
    val weight: Double,
)

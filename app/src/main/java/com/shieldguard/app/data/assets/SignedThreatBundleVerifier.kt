package com.shieldguard.app.data.assets

import com.shieldguard.app.domain.model.Severity
import com.shieldguard.app.domain.model.ThreatDbSource
import com.shieldguard.app.domain.model.ThreatIntelStatus
import com.shieldguard.app.domain.model.ThreatSignature
import com.shieldguard.app.domain.model.YaraMatchMode
import com.shieldguard.app.domain.model.YaraPatternKind
import com.shieldguard.app.domain.model.YaraPatternSpec
import com.shieldguard.app.domain.model.YaraRuleSpec
import com.shieldguard.app.domain.model.YaraTargetScope
import kotlinx.serialization.json.Json
import java.security.KeyFactory
import java.security.PublicKey
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

data class VerifiedThreatBundle(
    val version: Int,
    val updatedAt: String,
    val keyId: String,
    val signatureIndex: ThreatSignatureIndex,
    val yaraRules: List<YaraRuleSpec>,
    val mlModel: MalwareMlModelDto,
    val source: ThreatDbSource,
) {
    fun toStatus(): ThreatIntelStatus = ThreatIntelStatus(
        version = version,
        updatedAt = updatedAt,
        signatureCount = signatureIndex.entryCount,
        yaraRuleCount = yaraRules.size,
        mlModelVersion = mlModel.modelVersion,
        mlFeatureCount = mlModel.features.size,
        source = source,
        verifiedSignatureValid = true,
        keyId = keyId,
    )
}

/**
 * Cryptographically verifies offline threat intelligence bundles using SHA256withECDSA (P-256).
 * Enforces algorithm allowlisting, key-id matching, verify-before-parse ordering, and
 * monotonic version anti-rollback.
 */
@Singleton
class SignedThreatBundleVerifier(
    private val publicKeyBase64: String,
    private val expectedKeyId: String,
) {
    @Inject
    constructor() : this(
        publicKeyBase64 = EMBEDDED_EC_PUBLIC_KEY_B64,
        expectedKeyId = DEFAULT_KEY_ID,
    )

    private val jsonParser = Json {
        ignoreUnknownKeys = true
    }

    private val publicKey: PublicKey by lazy {
        val keyBytes = Base64.getDecoder().decode(publicKeyBase64)
        KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(keyBytes))
    }

    fun verifyAndParse(
        rawEnvelopeJson: String,
        source: ThreatDbSource,
        minimumAllowedVersion: Int = 1,
    ): Result<VerifiedThreatBundle> = runCatching {
        val envelope = jsonParser.decodeFromString<SignedThreatBundleEnvelope>(rawEnvelopeJson)
        require(envelope.algorithm == EXPECTED_ALGORITHM) {
            "Unsupported bundle signature algorithm: ${envelope.algorithm}"
        }
        require(envelope.keyId == expectedKeyId) {
            "Unrecognized signing key id: ${envelope.keyId}"
        }
        require(envelope.canonicalPayload.isNotBlank()) {
            "Threat bundle payload is empty"
        }

        val signatureBytes = Base64.getDecoder().decode(envelope.signatureBase64.trim())
        val verifier = Signature.getInstance(EXPECTED_ALGORITHM)
        verifier.initVerify(publicKey)
        verifier.update(envelope.canonicalPayload.toByteArray(Charsets.UTF_8))
        check(verifier.verify(signatureBytes)) {
            "ECDSA signature verification failed — bundle may be corrupted or tampered with."
        }

        val payload = jsonParser.decodeFromString<ThreatBundlePayloadDto>(envelope.canonicalPayload)
        require(payload.version >= minimumAllowedVersion) {
            "Threat bundle version ${payload.version} is older than active version $minimumAllowedVersion."
        }
        require(payload.signatures.isNotEmpty() && payload.yaraRules.isNotEmpty()) {
            "Threat bundle payload missing required signatures or YARA rules."
        }

        val sigs = payload.signatures.map { dto ->
            require(dto.sha256.trim().length == 64) {
                "Invalid SHA-256 signature entry: ${dto.name}"
            }
            ThreatSignature(
                sha256 = dto.sha256.trim().lowercase(Locale.ROOT),
                name = dto.name,
                family = dto.family,
                severity = parseSeverity(dto.severity),
                description = dto.description,
            )
        }

        val rules = payload.yaraRules.map { ruleDto ->
            YaraRuleSpec(
                id = ruleDto.id,
                name = ruleDto.name,
                family = ruleDto.family,
                severity = parseSeverity(ruleDto.severity),
                description = ruleDto.description,
                scopes = ruleDto.scopes.mapNotNull { scopeName ->
                    runCatching { YaraTargetScope.valueOf(scopeName.uppercase(Locale.ROOT)) }.getOrNull()
                }.toSet(),
                mode = runCatching {
                    YaraMatchMode.valueOf(ruleDto.mode.uppercase(Locale.ROOT))
                }.getOrDefault(YaraMatchMode.ALL),
                minMatchCount = ruleDto.minMatchCount,
                patterns = ruleDto.patterns.map { patDto ->
                    YaraPatternSpec(
                        id = patDto.id,
                        kind = runCatching {
                            YaraPatternKind.valueOf(patDto.kind.uppercase(Locale.ROOT))
                        }.getOrDefault(YaraPatternKind.TEXT),
                        value = patDto.value,
                        caseSensitive = patDto.caseSensitive,
                        weight = patDto.weight,
                    )
                },
            )
        }

        VerifiedThreatBundle(
            version = payload.version,
            updatedAt = payload.updatedAt,
            keyId = envelope.keyId,
            signatureIndex = ThreatSignatureIndex(
                version = payload.version,
                updatedAt = payload.updatedAt,
                signatures = sigs,
            ),
            yaraRules = rules,
            mlModel = payload.mlModel,
            source = source,
        )
    }

    private fun parseSeverity(raw: String): Severity =
        runCatching { Severity.valueOf(raw.trim().uppercase(Locale.ROOT)) }
            .getOrDefault(Severity.HIGH)

    companion object {
        const val EXPECTED_ALGORITHM = "SHA256withECDSA"
        const val DEFAULT_KEY_ID = "cyphora-offline-p256-v1"
        const val EMBEDDED_EC_PUBLIC_KEY_B64 =
            "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEf4uUbVUZefx9xVsekzR4/haOEV5b4m8CkLhTzTTb8z/LedJ6XmPnXOpLcnuiDzb2enmFP6cYgH4PevUgl6kuPw=="
    }
}

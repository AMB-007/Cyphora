package com.shieldguard.app.data.assets

import com.shieldguard.app.domain.model.ThreatDbSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.charset.StandardCharsets
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.util.Base64

class SignedThreatBundleVerifierTest {

    @Test
    fun `bundled signed threat bundle passes ECDSA P-256 verification`() {
        val assetFile = listOf(
            File("src/main/assets/threat_bundle.json"),
            File("app/src/main/assets/threat_bundle.json"),
        ).firstOrNull { it.isFile }
            ?: error("Could not locate threat_bundle.json from working directory ${File(".").absolutePath}")

        val rawJson = assetFile.readText(Charsets.UTF_8)
        val verifier = SignedThreatBundleVerifier()
        val result = verifier.verifyAndParse(
            rawEnvelopeJson = rawJson,
            source = ThreatDbSource.BUNDLED_SIGNED,
            minimumAllowedVersion = 1,
        )

        assertTrue("Expected bundled asset signature to verify: ${result.exceptionOrNull()}", result.isSuccess)
        val verified = result.getOrThrow()
        assertEquals(20261209, verified.version)
        assertTrue(verified.signatureIndex.entryCount >= 14)
        assertTrue(verified.yaraRules.size >= 8)
        assertTrue(verified.mlModel.features.size >= 14)
        assertTrue(verified.signatureIndex.match("275a021bbfb6489e54d471899f7db9d1663fc695ec2fe2a2c4538aabf651fd0f") != null)
    }

    @Test
    fun `tampered payload fails ECDSA verification`() {
        val assetFile = listOf(
            File("src/main/assets/threat_bundle.json"),
            File("app/src/main/assets/threat_bundle.json"),
        ).first { it.isFile }

        val tampered = assetFile.readText(Charsets.UTF_8)
            .replace("EICAR.Test.Signature", "Tampered.Entry.Name")

        val verifier = SignedThreatBundleVerifier()
        val result = verifier.verifyAndParse(
            rawEnvelopeJson = tampered,
            source = ThreatDbSource.USER_IMPORTED_SIGNED,
        )
        assertTrue("Tampered payload must be rejected", result.isFailure)
    }

    @Test
    fun `anti-rollback rejects valid signed bundle with older version`() {
        val kpg = KeyPairGenerator.getInstance("EC").apply {
            initialize(ECGenParameterSpec("secp256r1"))
        }
        val kp = kpg.generateKeyPair()
        val pubB64 = Base64.getEncoder().encodeToString(kp.public.encoded)
        val verifier = SignedThreatBundleVerifier(
            publicKeyBase64 = pubB64,
            expectedKeyId = "test-key",
        )

        val oldEnvelope = buildSignedEnvelope(kp.private, version = 10, keyId = "test-key")
        val newEnvelope = buildSignedEnvelope(kp.private, version = 12, keyId = "test-key")

        assertTrue(
            verifier.verifyAndParse(newEnvelope, ThreatDbSource.USER_IMPORTED_SIGNED, minimumAllowedVersion = 10).isSuccess,
        )
        assertTrue(
            "Downgrade version 10 below active 12 must fail",
            verifier.verifyAndParse(oldEnvelope, ThreatDbSource.USER_IMPORTED_SIGNED, minimumAllowedVersion = 12).isFailure,
        )
    }

    private fun buildSignedEnvelope(
        privateKey: java.security.PrivateKey,
        version: Int,
        keyId: String,
    ): String {
        val payload = """
            {"version":$version,"updatedAt":"2026-12-09","signatures":[{"sha256":"275a021bbfb6489e54d471899f7db9d1663fc695ec2fe2a2c4538aabf651fd0f","name":"EICAR","family":"Test","severity":"CRITICAL","description":"Test"}],"yaraRules":[{"id":"Y1","name":"Rule","family":"Test","severity":"HIGH","description":"Test rule","scopes":["ASSETS"],"mode":"ANY","minMatchCount":1,"patterns":[{"id":"p1","kind":"TEXT","value":"EICAR","caseSensitive":true,"weight":1.0}]}],"mlModel":{"modelVersion":1,"bias":-3.0,"thresholdMedium":0.55,"thresholdHigh":0.78,"thresholdCritical":0.92,"features":[{"key":"sideloaded","label":"Sideloaded","weight":1.0}]}}
        """.trimIndent().replace("\n", "")

        val signer = Signature.getInstance("SHA256withECDSA").apply {
            initSign(privateKey)
            update(payload.toByteArray(StandardCharsets.UTF_8))
        }
        val sigB64 = Base64.getEncoder().encodeToString(signer.sign())
        val escaped = payload.replace("\\", "\\\\").replace("\"", "\\\"")
        return """{"algorithm":"SHA256withECDSA","keyId":"$keyId","canonicalPayload":"$escaped","signatureBase64":"$sigB64"}"""
    }
}

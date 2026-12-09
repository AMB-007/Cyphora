package com.shieldguard.app.data.scanner

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.os.Build
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.ByteArrayInputStream
import java.security.MessageDigest
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

data class CertInspectionResult(
    val signerSha256s: List<String> = emptyList(),
    val isDebugSigned: Boolean = false,
    val subjectSummary: String? = null,
)

/**
 * Inspects APK signing certificates using [PackageManager.GET_SIGNING_CERTIFICATES] (API 28+)
 * with legacy [PackageManager.GET_SIGNATURES] fallback on API 26–27, identifying non-production
 * debug/test keys and computing lowercase SHA-256 certificate fingerprints.
 */
@Singleton
class SigningCertificateInspector @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    fun inspectInstalledPackage(packageName: String): CertInspectionResult {
        val pm = context.packageManager
        val pkgInfo = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(
                    packageName,
                    PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong()),
                )
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(packageName, PackageManager.GET_SIGNING_CERTIFICATES)
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(packageName, PackageManager.GET_SIGNATURES)
            }
        }.getOrNull() ?: return CertInspectionResult()

        return inspectPackageInfo(pkgInfo)
    }

    fun inspectPackageInfo(pkgInfo: PackageInfo): CertInspectionResult {
        val rawSignatures: List<Signature> = extractSignatures(pkgInfo)
        if (rawSignatures.isEmpty()) return CertInspectionResult()

        val digests = ArrayList<String>(rawSignatures.size)
        var debugDetected = false
        var firstSubject: String? = null

        val certFactory = runCatching { CertificateFactory.getInstance("X.509") }.getOrNull()
        val digestEngine = runCatching { MessageDigest.getInstance("SHA-256") }.getOrNull()

        for (sig in rawSignatures) {
            val encoded = sig.toByteArray()
            if (digestEngine != null) {
                digestEngine.reset()
                digests += HashCalculator.toLowerHex(digestEngine.digest(encoded))
            }
            val x509 = runCatching {
                certFactory?.generateCertificate(ByteArrayInputStream(encoded)) as? X509Certificate
            }.getOrNull()
            if (x509 != null) {
                val subject = x509.subjectX500Principal?.name.orEmpty()
                val issuer = x509.issuerX500Principal?.name.orEmpty()
                if (firstSubject == null && subject.isNotBlank()) {
                    firstSubject = subject
                }
                if (isDebugPrincipal(subject) || isDebugPrincipal(issuer)) {
                    debugDetected = true
                }
            }
        }

        return CertInspectionResult(
            signerSha256s = digests.distinct(),
            isDebugSigned = debugDetected,
            subjectSummary = firstSubject,
        )
    }

    @Suppress("DEPRECATION")
    private fun extractSignatures(pkgInfo: PackageInfo): List<Signature> {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val signingInfo = pkgInfo.signingInfo
            if (signingInfo != null) {
                val history = if (signingInfo.hasMultipleSigners()) {
                    signingInfo.apkContentsSigners
                } else {
                    signingInfo.signingCertificateHistory
                }
                val list = history?.filterNotNull().orEmpty()
                if (list.isNotEmpty()) return list
            }
        }
        return pkgInfo.signatures?.filterNotNull().orEmpty()
    }

    companion object {
        fun isDebugPrincipal(principalName: String): Boolean {
            val lower = principalName.lowercase(Locale.ROOT)
            return lower.contains("cn=android debug") ||
                lower.contains("test-keys") ||
                (lower.contains("o=android") && lower.contains("android debug"))
        }
    }
}

package com.shieldguard.app.data.scanner

import android.Manifest
import com.shieldguard.app.data.assets.ThreatSignatureIndex
import com.shieldguard.app.domain.model.Severity
import com.shieldguard.app.domain.model.ThreatDatabase
import com.shieldguard.app.domain.model.ThreatSignature
import com.shieldguard.app.domain.model.ThreatType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppThreatEvaluatorTest {

    private val evaluator = AppThreatEvaluator()

    private val testDb = ThreatSignatureIndex.fromDomain(
        ThreatDatabase(
            version = 1,
            updatedAt = "2026-12-01",
            entries = listOf(
                ThreatSignature(
                    sha256 = "deadbeef".repeat(8),
                    name = "TestMalware",
                    family = "TestFamily",
                    severity = Severity.CRITICAL,
                    description = "Known test hash",
                ),
            ),
        ),
    )

    private fun basePackage(
        packageName: String = "com.example.suspect",
        isSystemApp: Boolean = false,
        requestedPermissions: List<GrantedPermissionEntry> = emptyList(),
        hasAccessibilityDeclared: Boolean = false,
        isAccessibilityEnabled: Boolean = false,
        isOverlayGranted: Boolean = false,
        hasLauncherActivity: Boolean = true,
        isLauncherDisabled: Boolean = false,
        isKnownHeadlessLegit: Boolean = false,
        installer: String? = "com.android.vending",
        originating: String? = null,
        isActiveDeviceAdmin: Boolean = false,
    ) = InspectedPackageInfo(
        packageName = packageName,
        appLabel = "Suspect App",
        versionName = "1.0",
        versionCode = 1L,
        isSystemApp = isSystemApp,
        baseApkPath = "/data/app/base.apk",
        splitApkPaths = emptyList(),
        requestedPermissions = requestedPermissions,
        servicePermissions = if (hasAccessibilityDeclared) {
            listOf(Manifest.permission.BIND_ACCESSIBILITY_SERVICE)
        } else {
            emptyList()
        },
        hasAccessibilityServiceDeclared = hasAccessibilityDeclared,
        isAccessibilityServiceEnabled = isAccessibilityEnabled,
        isOverlayOpAllowed = isOverlayGranted,
        isOverlayGranted = isOverlayGranted,
        hasLauncherActivity = hasLauncherActivity,
        isLauncherComponentDisabled = isLauncherDisabled,
        isKnownHeadlessLegit = isKnownHeadlessLegit,
        installingPackageName = installer,
        initiatingPackageName = installer,
        originatingPackageName = originating,
        isActiveDeviceAdmin = isActiveDeviceAdmin,
    )

    @Test
    fun `known hash match produces CRITICAL finding`() {
        val pkg = basePackage()
        val findings = evaluator.evaluate(
            pkg = pkg,
            apkHashes = listOf(ApkFileHash("/data/app/base.apk", "deadbeef".repeat(8))),
            signatureIndex = testDb,
            selfPackageName = "com.shieldguard.app",
            whitelistedPackages = emptySet(),
        )
        assertEquals(1, findings.size)
        assertEquals(ThreatType.KNOWN_MALWARE, findings.first().type)
        assertEquals(Severity.CRITICAL, findings.first().severity)
    }

    @Test
    fun `accessibility plus overlay is HIGH when disabled and CRITICAL when enabled`() {
        val disabledA11y = basePackage(
            hasAccessibilityDeclared = true,
            isAccessibilityEnabled = false,
            isOverlayGranted = true,
        )
        val enabledA11y = disabledA11y.copy(isAccessibilityServiceEnabled = true)

        val fDisabled = evaluator.evaluate(
            pkg = disabledA11y,
            apkHashes = emptyList(),
            signatureIndex = testDb,
            selfPackageName = "com.shieldguard.app",
            whitelistedPackages = emptySet(),
        )
        val fEnabled = evaluator.evaluate(
            pkg = enabledA11y,
            apkHashes = emptyList(),
            signatureIndex = testDb,
            selfPackageName = "com.shieldguard.app",
            whitelistedPackages = emptySet(),
        )

        assertEquals(Severity.HIGH, fDisabled.single { it.type == ThreatType.RISKY_PERMISSIONS }.severity)
        assertEquals(Severity.CRITICAL, fEnabled.single { it.type == ThreatType.RISKY_PERMISSIONS }.severity)
    }

    @Test
    fun `accessibility plus READ_SMS is HIGH and all three is CRITICAL`() {
        val a11yAndSms = basePackage(
            hasAccessibilityDeclared = true,
            isAccessibilityEnabled = false,
            requestedPermissions = listOf(
                GrantedPermissionEntry(Manifest.permission.READ_SMS, true),
            ),
        )
        val allThree = a11yAndSms.copy(isOverlayOpAllowed = true, isOverlayGranted = true)

        val fTwo = evaluator.evaluate(
            pkg = a11yAndSms,
            apkHashes = emptyList(),
            signatureIndex = testDb,
            selfPackageName = "com.shieldguard.app",
            whitelistedPackages = emptySet(),
        )
        val fThree = evaluator.evaluate(
            pkg = allThree,
            apkHashes = emptyList(),
            signatureIndex = testDb,
            selfPackageName = "com.shieldguard.app",
            whitelistedPackages = emptySet(),
        )

        assertEquals(Severity.HIGH, fTwo.single { it.type == ThreatType.RISKY_PERMISSIONS }.severity)
        assertEquals(Severity.CRITICAL, fThree.single { it.type == ThreatType.RISKY_PERMISSIONS }.severity)
    }

    @Test
    fun `ignores system apps, self package, and whitelisted packages`() {
        val riskyTemplate = basePackage(
            hasAccessibilityDeclared = true,
            isAccessibilityEnabled = true,
            isOverlayGranted = true,
        )

        assertTrue(
            evaluator.evaluate(
                pkg = riskyTemplate.copy(isSystemApp = true),
                apkHashes = emptyList(),
                signatureIndex = testDb,
                selfPackageName = "com.shieldguard.app",
                whitelistedPackages = emptySet(),
            ).isEmpty(),
        )
        assertTrue(
            evaluator.evaluate(
                pkg = riskyTemplate.copy(packageName = "com.shieldguard.app"),
                apkHashes = emptyList(),
                signatureIndex = testDb,
                selfPackageName = "com.shieldguard.app",
                whitelistedPackages = emptySet(),
            ).isEmpty(),
        )
        assertTrue(
            evaluator.evaluate(
                pkg = riskyTemplate,
                apkHashes = emptyList(),
                signatureIndex = testDb,
                selfPackageName = "com.shieldguard.app",
                whitelistedPackages = setOf(riskyTemplate.packageName),
            ).isEmpty(),
        )
    }

    @Test
    fun `flags hidden icon except legitimate headless apps and flags sideloaded + device admin`() {
        val hiddenSpy = basePackage(
            hasLauncherActivity = false,
            requestedPermissions = listOf(GrantedPermissionEntry(Manifest.permission.READ_SMS, true)),
            installer = "com.android.chrome",
            isActiveDeviceAdmin = true,
        )
        val headlessIme = basePackage(
            hasLauncherActivity = false,
            requestedPermissions = listOf(GrantedPermissionEntry(Manifest.permission.RECORD_AUDIO, true)),
            isKnownHeadlessLegit = true,
        )

        val spyFindings = evaluator.evaluate(
            pkg = hiddenSpy,
            apkHashes = emptyList(),
            signatureIndex = testDb,
            selfPackageName = "com.shieldguard.app",
            whitelistedPackages = emptySet(),
        )
        val imeFindings = evaluator.evaluate(
            pkg = headlessIme,
            apkHashes = emptyList(),
            signatureIndex = testDb,
            selfPackageName = "com.shieldguard.app",
            whitelistedPackages = emptySet(),
        )

        val types = spyFindings.map { it.type }.toSet()
        assertTrue(ThreatType.HIDDEN_ICON in types)
        assertTrue(ThreatType.SIDELOADED in types)
        assertTrue(ThreatType.DEVICE_ADMIN in types)
        assertEquals(Severity.HIGH, spyFindings.first { it.type == ThreatType.DEVICE_ADMIN }.severity)
        assertTrue(imeFindings.isEmpty())
    }

    @Test
    fun `flags enabled notification listener debug signing certificate and YARA hit`() {
        val pkg = basePackage(
            installer = "com.android.packageinstaller",
            isOverlayGranted = true,
        )
        val findings = evaluator.evaluate(
            pkg = pkg,
            apkHashes = emptyList(),
            signatureIndex = testDb,
            selfPackageName = "com.shieldguard.app",
            whitelistedPackages = emptySet(),
            extra = ExtraSecuritySignals(
                notificationListenerDeclared = true,
                notificationListenerEnabled = true,
                certInspection = CertInspectionResult(
                    signerSha256s = listOf("ab".repeat(32)),
                    isDebugSigned = true,
                    subjectSummary = "CN=Android Debug,O=Android,C=US",
                ),
                yaraHits = listOf(
                    com.shieldguard.app.domain.model.YaraRuleHit(
                        ruleId = "Y-TEST",
                        ruleName = "Dropper",
                        family = "Dropper",
                        severity = Severity.HIGH,
                        description = "Test YARA match",
                        matchedEvidence = listOf("\$elf in assets/bin"),
                    ),
                ),
                mlResult = com.shieldguard.app.domain.model.MlClassificationResult(
                    probability = 0.89,
                    riskPercent = 89,
                    severity = Severity.HIGH,
                    topReasons = emptyList(),
                ),
            ),
        )

        val byType = findings.associateBy { it.type }
        assertEquals(Severity.HIGH, byType[ThreatType.NOTIFICATION_LISTENER]?.severity)
        assertEquals(Severity.HIGH, byType[ThreatType.DEBUG_CERTIFICATE]?.severity)
        assertEquals(Severity.HIGH, byType[ThreatType.YARA_MATCH]?.severity)
        assertEquals(89, byType[ThreatType.ML_HEURISTIC]?.mlRiskPercent)
    }

    @Test
    fun `merges multiple YARA hits for a single app into one unique YARA_MATCH finding`() {
        val pkg = basePackage(packageName = "com.example.multiyara")

        val findings = evaluator.evaluate(
            pkg = pkg,
            apkHashes = emptyList(),
            signatureIndex = testDb,
            selfPackageName = "com.shieldguard.app",
            whitelistedPackages = emptySet(),
            extra = ExtraSecuritySignals(
                yaraHits = listOf(
                    com.shieldguard.app.domain.model.YaraRuleHit(
                        ruleId = "Y-1",
                        ruleName = "Dynamic Dex Dropper",
                        family = "Dropper",
                        severity = Severity.MEDIUM,
                        description = "Loads secondary dex",
                        matchedEvidence = listOf("p1"),
                    ),
                    com.shieldguard.app.domain.model.YaraRuleHit(
                        ruleId = "Y-2",
                        ruleName = "OTP Exfil Bot",
                        family = "SmsSpy",
                        severity = Severity.CRITICAL,
                        description = "Targets Telegram bot endpoint",
                        matchedEvidence = listOf("p2"),
                    ),
                ),
            ),
        )

        val yaraFindings = findings.filter { it.type == ThreatType.YARA_MATCH }
        assertEquals(1, yaraFindings.size)
        assertEquals(Severity.CRITICAL, yaraFindings.single().severity)
        assertTrue(yaraFindings.single().reasons.any { it.contains("Dynamic Dex Dropper") })
        assertTrue(yaraFindings.single().reasons.any { it.contains("OTP Exfil Bot") })
    }
}

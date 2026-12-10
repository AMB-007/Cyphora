package com.shieldguard.app.data.scanner

import android.Manifest
import android.os.Build
import com.shieldguard.app.data.assets.ThreatSignatureIndex
import com.shieldguard.app.domain.model.AuditedAppPermission
import com.shieldguard.app.domain.model.DangerousPermissionGroup
import com.shieldguard.app.domain.model.MlClassificationResult
import com.shieldguard.app.domain.model.Severity
import com.shieldguard.app.domain.model.ThreatFinding
import com.shieldguard.app.domain.model.ThreatType
import com.shieldguard.app.domain.model.YaraRuleHit
import javax.inject.Inject
import javax.inject.Singleton

data class ExtraSecuritySignals(
    val notificationListenerDeclared: Boolean = false,
    val notificationListenerEnabled: Boolean = false,
    val certInspection: CertInspectionResult = CertInspectionResult(),
    val yaraHits: List<YaraRuleHit> = emptyList(),
    val mlResult: MlClassificationResult? = null,
)

/**
 * Pure, unit-testable multi-layered threat evaluation engine implementing Cyphora's detection stack:
 * 1. Known SHA-256 signature matching (base + split APKs) -> CRITICAL
 * 2. YARA-style DEX / Manifest / Asset rule matches -> configured rule severity
 * 3. Risky permission combinations (Accessibility + Overlay / SMS) -> HIGH / CRITICAL
 * 4. Notification Listener & Debug-Cert detection -> MEDIUM / HIGH
 * 5. Non-system active Device Admin -> MEDIUM / HIGH
 * 6. Hidden launcher icon on non-system sensitive apps -> MEDIUM
 * 7. Untrusted install sources (sideloading) -> LOW / MEDIUM
 * 8. Explainable on-device ML risk classification -> MEDIUM / HIGH / CRITICAL
 */
@Singleton
class AppThreatEvaluator @Inject constructor() {

    fun evaluate(
        pkg: InspectedPackageInfo,
        apkHashes: List<ApkFileHash>,
        signatureIndex: ThreatSignatureIndex,
        selfPackageName: String,
        whitelistedPackages: Set<String>,
        extra: ExtraSecuritySignals = ExtraSecuritySignals(),
    ): List<ThreatFinding> {
        if (pkg.isSystemApp) return emptyList()
        if (pkg.packageName == selfPackageName) return emptyList()
        if (pkg.packageName in whitelistedPackages) return emptyList()

        val primaryHash = apkHashes.firstOrNull()?.sha256.orEmpty()
        val findings = mutableListOf<ThreatFinding>()

        // 1. Known malware signature check across base & split APKs
        val matchedSignatures = apkHashes.mapNotNull { fileHash ->
            signatureIndex.match(fileHash.sha256)?.let { fileHash to it }
        }
        if (matchedSignatures.isNotEmpty()) {
            val reasons = matchedSignatures.map { (fileHash, sig) ->
                "Matched signature ${sig.name} (${sig.family}) on ${fileHash.path.substringAfterLast('/')}: ${sig.description}"
            }
            findings += ThreatFinding(
                packageName = pkg.packageName,
                appLabel = pkg.appLabel,
                versionName = pkg.versionName,
                type = ThreatType.KNOWN_MALWARE,
                severity = Severity.CRITICAL,
                reasons = reasons,
                sha256 = matchedSignatures.first().first.sha256,
            )
        }

        // 2. YARA-style DEX/Manifest/Asset rules (merged into one card per app so lists stay deduplicated)
        if (extra.yaraHits.isNotEmpty()) {
            val highestSeverity = extra.yaraHits.minByOrNull { it.severity.ordinal }?.severity ?: Severity.HIGH
            val mergedReasons = buildList {
                extra.yaraHits.forEach { hit ->
                    add("[${hit.ruleId}] ${hit.ruleName} (${hit.family}): ${hit.description}")
                    hit.matchedEvidence.take(2).forEach { ev -> add("Evidence: $ev") }
                }
            }
            findings += ThreatFinding(
                packageName = pkg.packageName,
                appLabel = pkg.appLabel,
                versionName = pkg.versionName,
                type = ThreatType.YARA_MATCH,
                severity = highestSeverity,
                reasons = mergedReasons,
                sha256 = primaryHash,
            )
        }

        // 3. Risky permission combinations
        evaluateRiskyPermissions(pkg, primaryHash)?.let(findings::add)

        // 4. Notification Listener inspection
        evaluateNotificationListener(pkg, primaryHash, extra)?.let(findings::add)

        // 5. Debug / Test signing certificate inspection
        evaluateDebugCertificate(pkg, primaryHash, extra)?.let(findings::add)

        // 6. Active Device Administrator
        if (pkg.isActiveDeviceAdmin) {
            val hasElevatedRisk = pkg.hasAccessibilityServiceDeclared ||
                pkg.isOverlayGranted ||
                pkg.hasSmsAccess() ||
                isSideloaded(pkg)
            val adminSeverity = if (hasElevatedRisk) Severity.HIGH else Severity.MEDIUM
            findings += ThreatFinding(
                packageName = pkg.packageName,
                appLabel = pkg.appLabel,
                versionName = pkg.versionName,
                type = ThreatType.DEVICE_ADMIN,
                severity = adminSeverity,
                reasons = buildList {
                    add("Holds an active Device Administrator policy, which can lock the device or block uninstallation.")
                    if (hasElevatedRisk) {
                        add("Combined with sideloading or sensitive permissions, raising risk.")
                    }
                },
                sha256 = primaryHash,
            )
        }

        // 7. Hidden launcher icon heuristic
        evaluateHiddenIcon(pkg, primaryHash)?.let(findings::add)

        // 8. Sideloaded source check
        evaluateSideload(pkg, primaryHash)?.let(findings::add)

        // 9. Explainable ML Heuristic Classifier (surface when risky signals compound)
        evaluateMlHeuristic(pkg, primaryHash, extra)?.let(findings::add)

        return findings
    }

    private fun evaluateRiskyPermissions(
        pkg: InspectedPackageInfo,
        primaryHash: String,
    ): ThreatFinding? {
        val hasA11y = pkg.hasAccessibilityServiceDeclared
        val hasOverlay = pkg.isOverlayGranted
        val hasSms = pkg.hasSmsAccess()

        if (!hasA11y) return null
        if (!hasOverlay && !hasSms) return null

        val severity = when {
            hasOverlay && hasSms -> Severity.CRITICAL
            pkg.isAccessibilityServiceEnabled -> Severity.CRITICAL
            else -> Severity.HIGH
        }

        val reasons = buildList {
            if (pkg.isAccessibilityServiceEnabled) {
                add("Declares BIND_ACCESSIBILITY_SERVICE and is currently ENABLED, allowing screen reading and automated UI gestures.")
            } else {
                add("Declares BIND_ACCESSIBILITY_SERVICE (currently disabled), capable of observing screen content and UI events.")
            }
            if (hasOverlay) {
                val viaOp = if (pkg.isOverlayOpAllowed) "active AppOps grant" else "granted permission"
                add("Granted SYSTEM_ALERT_WINDOW ($viaOp), enabling tapjacking or phishing overlays.")
            }
            if (hasSms) {
                add("Granted SMS access (READ_SMS / RECEIVE_SMS), enabling interception of 2FA codes and messages.")
            }
        }

        return ThreatFinding(
            packageName = pkg.packageName,
            appLabel = pkg.appLabel,
            versionName = pkg.versionName,
            type = ThreatType.RISKY_PERMISSIONS,
            severity = severity,
            reasons = reasons,
            sha256 = primaryHash,
        )
    }

    private fun evaluateHiddenIcon(
        pkg: InspectedPackageInfo,
        primaryHash: String,
    ): ThreatFinding? {
        if (pkg.isKnownHeadlessLegit) return null

        val requestsSensitive = pkg.hasAccessibilityServiceDeclared ||
            pkg.isOverlayGranted ||
            SENSITIVE_HIDDEN_ICON_PERMISSIONS.any { pkg.hasRequestedPermission(it) }

        val reasons = buildList {
            if (pkg.isLauncherComponentDisabled) {
                add("Launcher activity component is explicitly disabled while remaining installed.")
            } else if (!pkg.hasLauncherActivity && requestsSensitive) {
                add("No CATEGORY_LAUNCHER activity found despite requesting sensitive permissions.")
            }
            if (requestsSensitive) {
                val matched = SENSITIVE_HIDDEN_ICON_PERMISSIONS
                    .filter { pkg.hasRequestedPermission(it) }
                    .map { it.substringAfterLast('.') }
                if (matched.isNotEmpty()) {
                    add("Sensitive permissions requested: ${matched.joinToString(", ")}.")
                }
            }
        }

        if (!pkg.isLauncherComponentDisabled && (pkg.hasLauncherActivity || !requestsSensitive)) {
            return null
        }

        return ThreatFinding(
            packageName = pkg.packageName,
            appLabel = pkg.appLabel,
            versionName = pkg.versionName,
            type = ThreatType.HIDDEN_ICON,
            severity = Severity.MEDIUM,
            reasons = reasons,
            sha256 = primaryHash,
        )
    }

    private fun evaluateSideload(
        pkg: InspectedPackageInfo,
        primaryHash: String,
    ): ThreatFinding? {
        if (!isSideloaded(pkg)) return null

        val installing = pkg.installingPackageName
        val initiating = pkg.initiatingPackageName
        val originating = pkg.originatingPackageName

        val hasNonStoreOrigin = originating != null && originating !in TRUSTED_INSTALLER_PACKAGES
        val isGenericInstaller = installing == null || installing in GENERIC_SIDELOAD_INSTALLERS
        val severity = if (hasNonStoreOrigin || !isGenericInstaller) {
            Severity.MEDIUM
        } else {
            Severity.LOW
        }

        val sourceLabel = installing ?: initiating ?: "unknown installer"
        val reasons = buildList {
            add("Installed outside Google Play or recognized OEM app stores (installer: $sourceLabel).")
            if (!originating.isNullOrBlank() && originating != installing) {
                add("Originating source package: $originating.")
            }
        }

        return ThreatFinding(
            packageName = pkg.packageName,
            appLabel = pkg.appLabel,
            versionName = pkg.versionName,
            type = ThreatType.SIDELOADED,
            severity = severity,
            reasons = reasons,
            sha256 = primaryHash,
        )
    }

    private fun evaluateNotificationListener(
        pkg: InspectedPackageInfo,
        primaryHash: String,
        extra: ExtraSecuritySignals,
    ): ThreatFinding? {
        if (!extra.notificationListenerEnabled && !extra.notificationListenerDeclared) return null
        val sideloaded = isSideloaded(pkg)
        if (!extra.notificationListenerEnabled && !sideloaded) return null

        val highRiskCombo = extra.notificationListenerEnabled &&
            (sideloaded || pkg.isOverlayGranted || pkg.hasSmsAccess() || pkg.hasAccessibilityServiceDeclared)
        val severity = if (highRiskCombo) Severity.HIGH else Severity.MEDIUM

        val reasons = buildList {
            if (extra.notificationListenerEnabled) {
                add("Notification Listener service is actively ENABLED and can read incoming OTPs, 2FA messages, and private alerts.")
            } else {
                add("Declares BIND_NOTIFICATION_LISTENER_SERVICE while installed from an untrusted source.")
            }
            if (highRiskCombo) {
                add("Combined with sideloading or screen/SMS capabilities, elevating interception risk.")
            }
        }

        return ThreatFinding(
            packageName = pkg.packageName,
            appLabel = pkg.appLabel,
            versionName = pkg.versionName,
            type = ThreatType.NOTIFICATION_LISTENER,
            severity = severity,
            reasons = reasons,
            sha256 = primaryHash,
        )
    }

    private fun evaluateDebugCertificate(
        pkg: InspectedPackageInfo,
        primaryHash: String,
        extra: ExtraSecuritySignals,
    ): ThreatFinding? {
        if (!extra.certInspection.isDebugSigned) return null
        val elevated = isSideloaded(pkg) || pkg.hasAccessibilityServiceDeclared || pkg.isOverlayGranted
        val severity = if (elevated) Severity.HIGH else Severity.MEDIUM
        val subject = extra.certInspection.subjectSummary ?: "CN=Android Debug / test-keys"
        return ThreatFinding(
            packageName = pkg.packageName,
            appLabel = pkg.appLabel,
            versionName = pkg.versionName,
            type = ThreatType.DEBUG_CERTIFICATE,
            severity = severity,
            reasons = listOf(
                "Signed with a development/debug certificate ($subject) rather than a verified release key.",
                "Debug-signed packages bypass standard Play publisher integrity guarantees and are common in repacked APKs.",
            ),
            sha256 = primaryHash,
        )
    }

    private fun evaluateMlHeuristic(
        pkg: InspectedPackageInfo,
        primaryHash: String,
        extra: ExtraSecuritySignals,
    ): ThreatFinding? {
        val ml = extra.mlResult ?: return null
        val mlSeverity = ml.severity ?: return null
        val reasons = buildList {
            add("On-device ML classifier scored ${ml.riskPercent}% suspicious signal alignment across permissions, code structure, and provenance.")
            ml.topReasons.forEach { attr ->
                add("${attr.label} (+${"%.2f".format(attr.contribution)} log-odds)")
            }
        }
        return ThreatFinding(
            packageName = pkg.packageName,
            appLabel = pkg.appLabel,
            versionName = pkg.versionName,
            type = ThreatType.ML_HEURISTIC,
            severity = mlSeverity,
            reasons = reasons,
            sha256 = primaryHash,
            mlRiskPercent = ml.riskPercent,
        )
    }

    internal fun isSideloaded(pkg: InspectedPackageInfo): Boolean {
        val installer = pkg.installingPackageName ?: pkg.initiatingPackageName
        if (installer in TRUSTED_INSTALLER_PACKAGES) {
            val origin = pkg.originatingPackageName
            return origin != null && origin !in TRUSTED_INSTALLER_PACKAGES
        }
        return true
    }

    fun toAuditedPermission(pkg: InspectedPackageInfo): AuditedAppPermission? {
        if (pkg.isSystemApp) return null
        val groups = linkedSetOf<DangerousPermissionGroup>()
        val grantedNames = mutableListOf<String>()

        fun addIfGranted(perm: String, group: DangerousPermissionGroup) {
            if (pkg.hasGrantedPermission(perm)) {
                groups += group
                grantedNames += perm.substringAfterLast('.')
            }
        }

        addIfGranted(Manifest.permission.CAMERA, DangerousPermissionGroup.CAMERA)
        addIfGranted(Manifest.permission.RECORD_AUDIO, DangerousPermissionGroup.MICROPHONE)
        addIfGranted(Manifest.permission.ACCESS_FINE_LOCATION, DangerousPermissionGroup.LOCATION)
        addIfGranted(Manifest.permission.ACCESS_COARSE_LOCATION, DangerousPermissionGroup.LOCATION)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            addIfGranted(Manifest.permission.ACCESS_BACKGROUND_LOCATION, DangerousPermissionGroup.LOCATION)
        }
        addIfGranted(Manifest.permission.READ_SMS, DangerousPermissionGroup.SMS)
        addIfGranted(Manifest.permission.RECEIVE_SMS, DangerousPermissionGroup.SMS)
        addIfGranted(Manifest.permission.READ_CONTACTS, DangerousPermissionGroup.CONTACTS)
        addIfGranted(Manifest.permission.READ_CALL_LOG, DangerousPermissionGroup.CALL_LOG)

        if (pkg.isOverlayGranted) {
            groups += DangerousPermissionGroup.OVERLAY
            grantedNames += "SYSTEM_ALERT_WINDOW"
        }
        if (pkg.hasAccessibilityServiceDeclared) {
            groups += DangerousPermissionGroup.ACCESSIBILITY
            grantedNames += if (pkg.isAccessibilityServiceEnabled) {
                "BIND_ACCESSIBILITY_SERVICE (ENABLED)"
            } else {
                "BIND_ACCESSIBILITY_SERVICE (DECLARED)"
            }
        }

        if (groups.isEmpty()) return null

        val riskScore = groups.sumOf { groupWeight(it, pkg.isAccessibilityServiceEnabled) }
        return AuditedAppPermission(
            packageName = pkg.packageName,
            appLabel = pkg.appLabel,
            versionName = pkg.versionName,
            grantedGroups = groups,
            grantedPermissions = grantedNames.distinct(),
            riskScore = riskScore,
        )
    }

    private fun groupWeight(
        group: DangerousPermissionGroup,
        a11yEnabled: Boolean,
    ): Int = when (group) {
        DangerousPermissionGroup.ACCESSIBILITY -> if (a11yEnabled) 10 else 6
        DangerousPermissionGroup.OVERLAY -> 7
        DangerousPermissionGroup.SMS -> 8
        DangerousPermissionGroup.CALL_LOG -> 6
        DangerousPermissionGroup.LOCATION -> 5
        DangerousPermissionGroup.MICROPHONE -> 5
        DangerousPermissionGroup.CAMERA -> 4
        DangerousPermissionGroup.CONTACTS -> 4
    }

    private fun InspectedPackageInfo.hasSmsAccess(): Boolean =
        hasGrantedPermission(Manifest.permission.READ_SMS) ||
            hasGrantedPermission(Manifest.permission.RECEIVE_SMS)

    companion object {
        val TRUSTED_INSTALLER_PACKAGES = setOf(
            "com.android.vending",
            "com.sec.android.app.samsungapps",
            "com.amazon.venezia",
            "com.huawei.appmarket",
            "com.xiaomi.mipicks",
            "com.oppo.market",
            "com.heytap.market",
            "com.vivo.appstore",
            "com.oneplus.store",
        )

        private val GENERIC_SIDELOAD_INSTALLERS = setOf(
            "com.android.packageinstaller",
            "com.google.android.packageinstaller",
            "com.android.shell",
        )

        private val SENSITIVE_HIDDEN_ICON_PERMISSIONS = setOf(
            Manifest.permission.READ_SMS,
            Manifest.permission.RECEIVE_SMS,
            Manifest.permission.READ_CALL_LOG,
            Manifest.permission.RECORD_AUDIO,
            Manifest.permission.CAMERA,
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.READ_CONTACTS,
            Manifest.permission.SYSTEM_ALERT_WINDOW,
        )
    }
}

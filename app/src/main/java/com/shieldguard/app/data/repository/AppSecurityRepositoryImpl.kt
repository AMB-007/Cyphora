package com.shieldguard.app.data.repository

import android.Manifest
import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import com.shieldguard.app.data.assets.ThreatAssetLoader
import com.shieldguard.app.data.scanner.ApkMlFeatureInput
import com.shieldguard.app.data.scanner.ApkStaticSignals
import com.shieldguard.app.data.scanner.AppThreatEvaluator
import com.shieldguard.app.data.scanner.ExtraSecuritySignals
import com.shieldguard.app.data.scanner.HashCalculator
import com.shieldguard.app.data.scanner.MalwareMlClassifier
import com.shieldguard.app.data.scanner.NotificationListenerDetector
import com.shieldguard.app.data.scanner.NotificationListenerSnapshot
import com.shieldguard.app.data.scanner.PackageInfoProvider
import com.shieldguard.app.data.scanner.SigningCertificateInspector
import com.shieldguard.app.data.scanner.UnusedAppsProvider
import com.shieldguard.app.data.scanner.YaraApkScanOutput
import com.shieldguard.app.data.scanner.YaraRuleEngine
import com.shieldguard.app.di.IoDispatcher
import com.shieldguard.app.domain.model.AppScanOutput
import com.shieldguard.app.domain.model.AppScanProgress
import com.shieldguard.app.domain.model.AuditedAppPermission
import com.shieldguard.app.domain.model.BundleImportResult
import com.shieldguard.app.domain.model.DormantAppInfo
import com.shieldguard.app.domain.model.PreInstallApkReport
import com.shieldguard.app.domain.model.Severity
import com.shieldguard.app.domain.model.ThreatFinding
import com.shieldguard.app.domain.model.ThreatIntelStatus
import com.shieldguard.app.domain.model.ThreatType
import com.shieldguard.app.domain.repository.AppSecurityRepository
import com.shieldguard.app.domain.repository.WhitelistRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AppSecurityRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    private val packageInfoProvider: PackageInfoProvider,
    private val hashCalculator: HashCalculator,
    private val threatAssetLoader: ThreatAssetLoader,
    private val threatEvaluator: AppThreatEvaluator,
    private val yaraRuleEngine: YaraRuleEngine,
    private val malwareMlClassifier: MalwareMlClassifier,
    private val signingCertificateInspector: SigningCertificateInspector,
    private val notificationListenerDetector: NotificationListenerDetector,
    private val unusedAppsProvider: UnusedAppsProvider,
    private val whitelistRepository: WhitelistRepository,
) : AppSecurityRepository {

    private val yaraScanMutex = Mutex()

    override suspend fun scanInstalledApps(
        onProgress: (AppScanProgress) -> Unit,
    ): AppScanOutput = withContext(ioDispatcher) {
        val packages = packageInfoProvider.getInstalledPackages()
        val bundle = threatAssetLoader.getVerifiedBundle()
        val whitelisted = whitelistRepository.getWhitelistedPackageNames()
        val notifSnapshot = notificationListenerDetector.captureSnapshot()

        val targetPackages = packages.filterNot { pkg ->
            pkg.isSystemApp || pkg.packageName == packageInfoProvider.selfPackageName
        }

        val total = targetPackages.size
        if (total == 0) {
            onProgress(AppScanProgress(0, 0, "", 0))
            return@withContext AppScanOutput(appsScanned = packages.size, findings = emptyList())
        }

        val completed = AtomicInteger(0)
        val findingsCount = AtomicInteger(0)
        val lastProgressAt = java.util.concurrent.atomic.AtomicLong(0L)
        val findings = java.util.Collections.synchronizedList(mutableListOf<ThreatFinding>())
        val semaphore = Semaphore(HASH_PARALLELISM)

        coroutineScope {
            targetPackages.map { pkg ->
                async {
                    semaphore.withPermit {
                        coroutineContext.ensureActive()
                        val pkgFindings = try {
                            evaluateInstalledPackage(
                                pkg = pkg,
                                bundle = bundle,
                                whitelisted = whitelisted,
                                notifSnapshot = notifSnapshot,
                            )
                        } catch (ce: CancellationException) {
                            throw ce
                        } catch (_: Throwable) {
                            emptyList()
                        }
                        if (pkgFindings.isNotEmpty()) {
                            findings.addAll(pkgFindings)
                            findingsCount.addAndGet(pkgFindings.size)
                        }
                        val count = completed.incrementAndGet()
                        val now = System.currentTimeMillis()
                        val prev = lastProgressAt.get()
                        if (count == total || now - prev >= 120L) {
                            lastProgressAt.set(now)
                            onProgress(
                                AppScanProgress(
                                    scannedCount = count,
                                    totalCount = total,
                                    currentPackage = pkg.appLabel.ifBlank { pkg.packageName },
                                    findingsCount = findingsCount.get(),
                                ),
                            )
                        }
                    }
                }
            }.awaitAll()
        }

        val sorted = findings.sortedWith(
            compareBy<ThreatFinding> { it.severity.ordinal }
                .thenByDescending { it.mlRiskPercent ?: 0 }
                .thenBy { it.appLabel.lowercase() },
        )
        AppScanOutput(appsScanned = total, findings = sorted)
    }

    override suspend fun scanSinglePackage(packageName: String): List<ThreatFinding> =
        withContext(ioDispatcher) {
            val pkg = packageInfoProvider.getPackage(packageName) ?: return@withContext emptyList()
            val bundle = threatAssetLoader.getVerifiedBundle()
            val whitelisted = whitelistRepository.getWhitelistedPackageNames()
            val notifSnapshot = notificationListenerDetector.captureSnapshot()
            evaluateInstalledPackage(pkg, bundle, whitelisted, notifSnapshot)
        }

    override suspend fun auditInstalledAppPermissions(): List<AuditedAppPermission> =
        withContext(ioDispatcher) {
            packageInfoProvider.getInstalledPackages()
                .mapNotNull { threatEvaluator.toAuditedPermission(it) }
                .sortedByDescending { it.riskScore }
        }

    override suspend fun getSignatureDbInfo(): Pair<Int, String> {
        val bundle = threatAssetLoader.getVerifiedBundle()
        return bundle.signatureIndex.entryCount to bundle.updatedAt
    }

    override suspend fun getThreatIntelStatus(): ThreatIntelStatus =
        threatAssetLoader.getVerifiedBundle().toStatus()

    override suspend fun importSignedThreatBundle(rawJson: String): BundleImportResult =
        threatAssetLoader.importSignedBundle(rawJson)

    override suspend fun inspectPreInstallApk(
        apkUriString: String,
        displayNameHint: String?,
    ): Result<PreInstallApkReport> = withContext(ioDispatcher) {
        runCatching {
            val uri = Uri.parse(apkUriString)
            val resolvedName = displayNameHint ?: resolveDisplayName(uri) ?: "selected.apk"
            val tempApk = File(context.cacheDir, "inspect_${UUID.randomUUID()}.apk")
            try {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(tempApk).use { out ->
                        val buffer = ByteArray(8 * 1024)
                        while (true) {
                            coroutineContext.ensureActive()
                            val n = input.read(buffer)
                            if (n <= 0) break
                            out.write(buffer, 0, n)
                        }
                    }
                } ?: error("Unable to open the selected APK stream")

                val sizeBytes = tempApk.length()
                require(sizeBytes > 0L) { "Selected APK file is empty" }

                val bundle = threatAssetLoader.getVerifiedBundle()
                val sha256 = hashCalculator.sha256(tempApk)
                val yaraOutput = yaraRuleEngine.scanApkFile(tempApk, bundle.yaraRules)

                val pm = context.packageManager
                val archiveInfo = getPackageArchiveInfoCompat(pm, tempApk.absolutePath)
                val pkgName = archiveInfo?.packageName ?: "unknown.package"
                val appLabel = archiveInfo?.applicationInfo?.let { appInfo ->
                    appInfo.sourceDir = tempApk.absolutePath
                    appInfo.publicSourceDir = tempApk.absolutePath
                    runCatching { appInfo.loadLabel(pm).toString() }.getOrNull()
                }?.takeIf { it.isNotBlank() } ?: resolvedName.removeSuffix(".apk")
                val versionName = archiveInfo?.versionName ?: "unknown"
                val versionCode = archiveInfo?.let {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) it.longVersionCode
                    else @Suppress("DEPRECATION") it.versionCode.toLong()
                } ?: 0L

                val certInfo = archiveInfo?.let { signingCertificateInspector.inspectPackageInfo(it) }
                    ?: com.shieldguard.app.data.scanner.CertInspectionResult()

                val requestedPerms = archiveInfo?.requestedPermissions?.toList().orEmpty()
                val a11yDeclared = archiveInfo?.services?.any {
                    it.permission == Manifest.permission.BIND_ACCESSIBILITY_SERVICE
                } == true
                val notifDeclared = archiveInfo?.services?.any {
                    it.permission == Manifest.permission.BIND_NOTIFICATION_LISTENER_SERVICE
                } == true
                val hasOverlay = Manifest.permission.SYSTEM_ALERT_WINDOW in requestedPerms
                val hasSms = Manifest.permission.READ_SMS in requestedPerms ||
                    Manifest.permission.RECEIVE_SMS in requestedPerms
                val hasInstallPackages = Manifest.permission.REQUEST_INSTALL_PACKAGES in requestedPerms
                val dangerousMatches = requestedPerms.filter { it in PRE_INSTALL_DANGEROUS_PERMS }
                val surveillanceCount = SURVEILLANCE_PERMS.count { it in requestedPerms }

                val mlResult = malwareMlClassifier.classify(
                    input = ApkMlFeatureInput(
                        hasA11yService = a11yDeclared,
                        isA11yEnabled = false,
                        hasOverlay = hasOverlay,
                        hasSmsAccess = hasSms,
                        hasNotificationListener = notifDeclared,
                        hasDeviceAdmin = false,
                        hasRequestInstallPackages = hasInstallPackages,
                        surveillancePermCount = surveillanceCount,
                        isSideloaded = true,
                        isHiddenLauncher = false,
                        isDebugSignedCert = certInfo.isDebugSigned,
                        hasEmbeddedExecutableAsset = yaraOutput.signals.hasEmbeddedExecutableAsset,
                        hasDynamicDexLoader = yaraOutput.signals.hasDynamicDexLoader,
                        yaraHitsCount = yaraOutput.hits.size,
                        dangerousPermCount = dangerousMatches.size,
                        totalPermCount = requestedPerms.size,
                    ),
                    model = bundle.mlModel,
                )

                val findings = buildList {
                    bundle.signatureIndex.match(sha256)?.let { sig ->
                        add(
                            ThreatFinding(
                                packageName = pkgName,
                                appLabel = appLabel,
                                versionName = versionName,
                                type = ThreatType.KNOWN_MALWARE,
                                severity = Severity.CRITICAL,
                                reasons = listOf("Matches known malware SHA-256 signature: ${sig.name} (${sig.family})"),
                                sha256 = sha256,
                            ),
                        )
                    }
                    if (yaraOutput.hits.isNotEmpty()) {
                        val highestSeverity = yaraOutput.hits.minByOrNull { it.severity.ordinal }?.severity ?: Severity.HIGH
                        add(
                            ThreatFinding(
                                packageName = pkgName,
                                appLabel = appLabel,
                                versionName = versionName,
                                type = ThreatType.YARA_MATCH,
                                severity = highestSeverity,
                                reasons = yaraOutput.hits.flatMap { hit ->
                                    listOf("[${hit.ruleId}] ${hit.ruleName}: ${hit.description}") +
                                        hit.matchedEvidence.take(2).map { "Evidence: $it" }
                                },
                                sha256 = sha256,
                            ),
                        )
                    }
                    if (certInfo.isDebugSigned) {
                        add(
                            ThreatFinding(
                                packageName = pkgName,
                                appLabel = appLabel,
                                versionName = versionName,
                                type = ThreatType.DEBUG_CERTIFICATE,
                                severity = Severity.HIGH,
                                reasons = listOf("APK is signed with a debug/test certificate (${certInfo.subjectSummary ?: "Android Debug"})."),
                                sha256 = sha256,
                            ),
                        )
                    }
                    if (a11yDeclared && (hasOverlay || hasSms)) {
                        add(
                            ThreatFinding(
                                packageName = pkgName,
                                appLabel = appLabel,
                                versionName = versionName,
                                type = ThreatType.RISKY_PERMISSIONS,
                                severity = if (hasOverlay && hasSms) Severity.CRITICAL else Severity.HIGH,
                                reasons = listOf("Declares Accessibility Service alongside Overlay and/or SMS permissions."),
                                sha256 = sha256,
                            ),
                        )
                    }
                    if (notifDeclared) {
                        add(
                            ThreatFinding(
                                packageName = pkgName,
                                appLabel = appLabel,
                                versionName = versionName,
                                type = ThreatType.NOTIFICATION_LISTENER,
                                severity = Severity.MEDIUM,
                                reasons = listOf("Declares a Notification Listener service capable of reading incoming notifications and OTPs."),
                                sha256 = sha256,
                            ),
                        )
                    }
                    mlResult.severity?.let { mlSev ->
                        add(
                            ThreatFinding(
                                packageName = pkgName,
                                appLabel = appLabel,
                                versionName = versionName,
                                type = ThreatType.ML_HEURISTIC,
                                severity = mlSev,
                                reasons = listOf("Pre-install ML classifier scored ${mlResult.riskPercent}% suspicion:") +
                                    mlResult.topReasons.map { "${it.label} (+${"%.2f".format(it.contribution)})" },
                                sha256 = sha256,
                                mlRiskPercent = mlResult.riskPercent,
                            ),
                        )
                    }
                }.sortedBy { it.severity.ordinal }

                PreInstallApkReport(
                    fileName = resolvedName,
                    packageName = pkgName,
                    appLabel = appLabel,
                    versionName = versionName,
                    versionCode = versionCode,
                    sha256 = sha256,
                    sizeBytes = sizeBytes,
                    signerSha256s = certInfo.signerSha256s,
                    isDebugSigned = certInfo.isDebugSigned,
                    requestedPermissions = requestedPerms,
                    dangerousPermissions = dangerousMatches,
                    yaraHits = yaraOutput.hits,
                    mlResult = mlResult,
                    findings = findings,
                )
            } finally {
                tempApk.delete()
            }
        }
    }

    override suspend fun findDormantApps(minInactiveDays: Int): List<DormantAppInfo> =
        unusedAppsProvider.findDormantApps(minInactiveDays)

    private suspend fun evaluateInstalledPackage(
        pkg: com.shieldguard.app.data.scanner.InspectedPackageInfo,
        bundle: com.shieldguard.app.data.assets.VerifiedThreatBundle,
        whitelisted: Set<String>,
        notifSnapshot: NotificationListenerSnapshot,
    ): List<ThreatFinding> {
        if (pkg.isSystemApp || pkg.packageName == packageInfoProvider.selfPackageName || pkg.packageName in whitelisted) {
            return emptyList()
        }

        val apkHashes = hashCalculator.hashApkFiles(pkg.baseApkPath, pkg.splitApkPaths)

        val yaraOutput = pkg.baseApkPath
            ?.takeIf { it.isNotBlank() }
            ?.let { path ->
                yaraScanMutex.withLock {
                    yaraRuleEngine.scanApkFile(File(path), bundle.yaraRules)
                }
            }
            ?: YaraApkScanOutput(emptyList(), ApkStaticSignals())

        val certInfo = signingCertificateInspector.inspectInstalledPackage(pkg.packageName)
        val notifDeclared = notifSnapshot.isDeclared(pkg.packageName)
        val notifEnabled = notifSnapshot.isEnabled(pkg.packageName)

        val dangerousCount = pkg.requestedPermissions.count {
            it.isGranted && it.permission in PRE_INSTALL_DANGEROUS_PERMS
        }
        val surveillanceCount = SURVEILLANCE_PERMS.count { pkg.hasGrantedPermission(it) }
        val mlResult = malwareMlClassifier.classify(
            input = ApkMlFeatureInput(
                hasA11yService = pkg.hasAccessibilityServiceDeclared,
                isA11yEnabled = pkg.isAccessibilityServiceEnabled,
                hasOverlay = pkg.isOverlayGranted,
                hasSmsAccess = pkg.hasGrantedPermission(Manifest.permission.READ_SMS) ||
                    pkg.hasGrantedPermission(Manifest.permission.RECEIVE_SMS),
                hasNotificationListener = notifEnabled || notifDeclared,
                hasDeviceAdmin = pkg.isActiveDeviceAdmin,
                hasRequestInstallPackages = pkg.hasRequestedPermission(Manifest.permission.REQUEST_INSTALL_PACKAGES),
                surveillancePermCount = surveillanceCount,
                isSideloaded = threatEvaluator.isSideloaded(pkg),
                isHiddenLauncher = pkg.isLauncherComponentDisabled || (!pkg.hasLauncherActivity && !pkg.isKnownHeadlessLegit),
                isDebugSignedCert = certInfo.isDebugSigned,
                hasEmbeddedExecutableAsset = yaraOutput.signals.hasEmbeddedExecutableAsset,
                hasDynamicDexLoader = yaraOutput.signals.hasDynamicDexLoader,
                yaraHitsCount = yaraOutput.hits.size,
                dangerousPermCount = dangerousCount,
                totalPermCount = pkg.requestedPermissions.size,
            ),
            model = bundle.mlModel,
        )

        return threatEvaluator.evaluate(
            pkg = pkg,
            apkHashes = apkHashes,
            signatureIndex = bundle.signatureIndex,
            selfPackageName = packageInfoProvider.selfPackageName,
            whitelistedPackages = whitelisted,
            extra = ExtraSecuritySignals(
                notificationListenerDeclared = notifDeclared,
                notificationListenerEnabled = notifEnabled,
                certInspection = certInfo,
                yaraHits = yaraOutput.hits,
                mlResult = mlResult,
            ),
        )
    }

    @Suppress("DEPRECATION")
    private fun getPackageArchiveInfoCompat(pm: PackageManager, apkPath: String): PackageInfo? {
        val baseFlags = PackageManager.GET_PERMISSIONS or PackageManager.GET_SERVICES
        val fullFlags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            baseFlags or PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            baseFlags or PackageManager.GET_SIGNATURES
        }
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageArchiveInfo(apkPath, PackageManager.PackageInfoFlags.of(fullFlags.toLong()))
            } else {
                pm.getPackageArchiveInfo(apkPath, fullFlags)
            }
        }.getOrNull()
    }

    private fun resolveDisplayName(uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
    }.getOrNull()

    companion object {
        private const val HASH_PARALLELISM = 2

        private val SURVEILLANCE_PERMS = setOf(
            Manifest.permission.CAMERA,
            Manifest.permission.RECORD_AUDIO,
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.READ_CONTACTS,
            Manifest.permission.READ_CALL_LOG,
        )

        private val PRE_INSTALL_DANGEROUS_PERMS = setOf(
            Manifest.permission.READ_SMS,
            Manifest.permission.RECEIVE_SMS,
            Manifest.permission.SEND_SMS,
            Manifest.permission.CAMERA,
            Manifest.permission.RECORD_AUDIO,
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION,
            Manifest.permission.READ_CONTACTS,
            Manifest.permission.READ_CALL_LOG,
            Manifest.permission.SYSTEM_ALERT_WINDOW,
            Manifest.permission.REQUEST_INSTALL_PACKAGES,
        )
    }
}

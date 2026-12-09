package com.shieldguard.app.data.scanner

import com.shieldguard.app.data.assets.ThreatAssetLoader
import com.shieldguard.app.di.DefaultDispatcher
import com.shieldguard.app.domain.model.AppScanOutput
import com.shieldguard.app.domain.model.AppScanProgress
import com.shieldguard.app.domain.model.AuditedAppPermission
import com.shieldguard.app.domain.model.ThreatFinding
import com.shieldguard.app.domain.repository.WhitelistRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class PackageScanner @Inject constructor(
    private val packageInfoProvider: PackageInfoProvider,
    private val hashCalculator: HashCalculator,
    private val threatAssetLoader: ThreatAssetLoader,
    private val threatEvaluator: AppThreatEvaluator,
    private val whitelistRepository: WhitelistRepository,
    @DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher,
) {
    suspend fun scanAll(
        onProgress: (AppScanProgress) -> Unit = {},
    ): AppScanOutput = withContext(defaultDispatcher) {
        val signatureIndex = threatAssetLoader.getSignatureIndex()
        val whitelisted = whitelistRepository.getWhitelistedPackageNames()
        val allPackages = packageInfoProvider.getInstalledPackages()
        val userPackages = allPackages.filterNot {
            it.isSystemApp || it.packageName == packageInfoProvider.selfPackageName
        }

        val totalCount = userPackages.size
        if (totalCount == 0) {
            onProgress(AppScanProgress(0, 0, "", 0))
            return@withContext AppScanOutput(appsScanned = 0, findings = emptyList())
        }

        val semaphore = Semaphore(MAX_HASH_PARALLELISM)
        val scannedCounter = AtomicInteger(0)
        val findingsCounter = AtomicInteger(0)

        val findings = coroutineScope {
            userPackages.map { pkg ->
                async {
                    coroutineContext.ensureActive()
                    val pkgFindings = if (pkg.packageName in whitelisted) {
                        emptyList()
                    } else {
                        val hashes = semaphore.withPermit {
                            coroutineContext.ensureActive()
                            hashCalculator.hashApkFiles(pkg.baseApkPath, pkg.splitApkPaths)
                        }
                        threatEvaluator.evaluate(
                            pkg = pkg,
                            apkHashes = hashes,
                            signatureIndex = signatureIndex,
                            selfPackageName = packageInfoProvider.selfPackageName,
                            whitelistedPackages = whitelisted,
                        )
                    }
                    val completed = scannedCounter.incrementAndGet()
                    val foundTotal = if (pkgFindings.isNotEmpty()) {
                        findingsCounter.addAndGet(pkgFindings.size)
                    } else {
                        findingsCounter.get()
                    }
                    onProgress(
                        AppScanProgress(
                            scannedCount = completed,
                            totalCount = totalCount,
                            currentPackage = pkg.appLabel,
                            findingsCount = foundTotal,
                        ),
                    )
                    pkgFindings
                }
            }.awaitAll().flatten()
        }.sortedByDescending { it.severity.scorePenalty }

        AppScanOutput(
            appsScanned = totalCount,
            findings = findings,
        )
    }

    suspend fun scanSinglePackage(packageName: String): List<ThreatFinding> =
        withContext(defaultDispatcher) {
            val pkg = packageInfoProvider.getPackage(packageName) ?: return@withContext emptyList()
            val signatureIndex = threatAssetLoader.getSignatureIndex()
            val whitelisted = whitelistRepository.getWhitelistedPackageNames()
            val hashes = hashCalculator.hashApkFiles(pkg.baseApkPath, pkg.splitApkPaths)
            threatEvaluator.evaluate(
                pkg = pkg,
                apkHashes = hashes,
                signatureIndex = signatureIndex,
                selfPackageName = packageInfoProvider.selfPackageName,
                whitelistedPackages = whitelisted,
            ).sortedByDescending { it.severity.scorePenalty }
        }

    suspend fun auditPermissions(): List<AuditedAppPermission> =
        withContext(defaultDispatcher) {
            packageInfoProvider.getInstalledPackages()
                .asSequence()
                .filter { it.packageName != packageInfoProvider.selfPackageName }
                .mapNotNull { threatEvaluator.toAuditedPermission(it) }
                .sortedWith(
                    compareByDescending<AuditedAppPermission> { it.riskScore }
                        .thenByDescending { it.grantedGroups.size }
                        .thenBy { it.appLabel.lowercase() },
                )
                .toList()
        }

    suspend fun getSignatureDbInfo(): Pair<Int, String> {
        val index = threatAssetLoader.getSignatureIndex()
        return index.version to index.updatedAt
    }

    companion object {
        const val MAX_HASH_PARALLELISM = 4
    }
}

package com.shieldguard.app.data.assets

import android.content.Context
import com.shieldguard.app.di.IoDispatcher
import com.shieldguard.app.domain.model.BundleImportResult
import com.shieldguard.app.domain.model.Severity
import com.shieldguard.app.domain.model.ThreatDatabase
import com.shieldguard.app.domain.model.ThreatDbSource
import com.shieldguard.app.domain.model.ThreatSignature
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
data class ThreatDatabaseDto(
    val version: Int,
    val updatedAt: String,
    val entries: List<ThreatEntryDto>,
)

@Serializable
data class ThreatEntryDto(
    val sha256: String,
    val name: String,
    val family: String,
    val severity: String,
    val description: String,
)

/**
 * Parses and holds threat signatures in an O(1) lookup [HashMap] keyed by lowercase SHA-256.
 */
class ThreatSignatureIndex(
    val version: Int,
    val updatedAt: String,
    signatures: List<ThreatSignature>,
) {
    private val lookupMap: HashMap<String, ThreatSignature> =
        HashMap<String, ThreatSignature>(signatures.size * 2).apply {
            for (sig in signatures) {
                put(sig.sha256.trim().lowercase(Locale.ROOT), sig)
            }
        }

    val entryCount: Int get() = lookupMap.size

    fun match(sha256: String): ThreatSignature? {
        if (sha256.isBlank()) return null
        return lookupMap[sha256.trim().lowercase(Locale.ROOT)]
    }

    companion object {
        private val jsonParser = Json {
            ignoreUnknownKeys = true
        }

        fun fromJsonString(rawJson: String): ThreatSignatureIndex {
            val dto = jsonParser.decodeFromString<ThreatDatabaseDto>(rawJson)
            val entries = dto.entries.map { entry ->
                val parsedSeverity = runCatching {
                    Severity.valueOf(entry.severity.uppercase(Locale.ROOT))
                }.getOrDefault(Severity.HIGH)
                ThreatSignature(
                    sha256 = entry.sha256.trim().lowercase(Locale.ROOT),
                    name = entry.name,
                    family = entry.family,
                    severity = parsedSeverity,
                    description = entry.description,
                )
            }
            return ThreatSignatureIndex(
                version = dto.version,
                updatedAt = dto.updatedAt,
                signatures = entries,
            )
        }

        fun fromDomain(db: ThreatDatabase): ThreatSignatureIndex =
            ThreatSignatureIndex(
                version = db.version,
                updatedAt = db.updatedAt,
                signatures = db.entries,
            )
    }
}

@Singleton
class ThreatAssetLoader @Inject constructor(
    @ApplicationContext private val context: Context,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    private val bundleVerifier: SignedThreatBundleVerifier,
) {
    private val loadMutex = Mutex()

    @Volatile
    private var cachedBundle: VerifiedThreatBundle? = null

    suspend fun getVerifiedBundle(): VerifiedThreatBundle {
        cachedBundle?.let { return it }
        return loadMutex.withLock {
            cachedBundle?.let { return it }
            withContext(ioDispatcher) {
                val bundledRaw = context.assets.open(THREAT_BUNDLE_ASSET_FILE)
                    .bufferedReader()
                    .use { it.readText() }
                val bundledVerified = bundleVerifier.verifyAndParse(
                    rawEnvelopeJson = bundledRaw,
                    source = ThreatDbSource.BUNDLED_SIGNED,
                    minimumAllowedVersion = 1,
                ).getOrThrow()

                val importedFile = File(context.filesDir, IMPORTED_BUNDLE_FILE)
                val active = if (importedFile.isFile && importedFile.canRead()) {
                    val importedRaw = runCatching { importedFile.readText(Charsets.UTF_8) }.getOrNull()
                    if (importedRaw != null) {
                        bundleVerifier.verifyAndParse(
                            rawEnvelopeJson = importedRaw,
                            source = ThreatDbSource.USER_IMPORTED_SIGNED,
                            minimumAllowedVersion = bundledVerified.version,
                        ).getOrNull() ?: bundledVerified
                    } else {
                        bundledVerified
                    }
                } else {
                    bundledVerified
                }

                cachedBundle = active
                active
            }
        }
    }

    suspend fun getSignatureIndex(): ThreatSignatureIndex =
        getVerifiedBundle().signatureIndex

    /**
     * Imports a locally picked signed threat bundle JSON after verifying its ECDSA P-256 signature
     * and ensuring version monotonicity against the active database. Zero network access is used.
     */
    suspend fun importSignedBundle(rawJson: String): BundleImportResult = loadMutex.withLock {
        withContext(ioDispatcher) {
            val currentMin = runCatching {
                cachedBundle?.version ?: loadBundledOnlyVersion()
            }.getOrDefault(1)

            val result = bundleVerifier.verifyAndParse(
                rawEnvelopeJson = rawJson,
                source = ThreatDbSource.USER_IMPORTED_SIGNED,
                minimumAllowedVersion = currentMin,
            )

            result.fold(
                onSuccess = { verified ->
                    val target = File(context.filesDir, IMPORTED_BUNDLE_FILE)
                    val temp = File(context.filesDir, "$IMPORTED_BUNDLE_FILE.tmp")
                    temp.writeText(rawJson, Charsets.UTF_8)
                    if (!temp.renameTo(target)) {
                        temp.copyTo(target, overwrite = true)
                        temp.delete()
                    }
                    cachedBundle = verified
                    BundleImportResult(
                        success = true,
                        version = verified.version,
                        updatedAt = verified.updatedAt,
                    )
                },
                onFailure = { error ->
                    BundleImportResult(
                        success = false,
                        errorMessage = error.message ?: "Signature verification failed",
                    )
                },
            )
        }
    }

    private fun loadBundledOnlyVersion(): Int {
        val raw = context.assets.open(THREAT_BUNDLE_ASSET_FILE).bufferedReader().use { it.readText() }
        return bundleVerifier.verifyAndParse(
            rawEnvelopeJson = raw,
            source = ThreatDbSource.BUNDLED_SIGNED,
            minimumAllowedVersion = 1,
        ).map { it.version }.getOrDefault(1)
    }

    companion object {
        const val THREAT_BUNDLE_ASSET_FILE = "threat_bundle.json"
        const val IMPORTED_BUNDLE_FILE = "imported_threat_bundle.json"
    }
}

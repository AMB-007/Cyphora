package com.shieldguard.app.data.assets

import android.content.Context
import com.shieldguard.app.di.IoDispatcher
import com.shieldguard.app.domain.model.Severity
import com.shieldguard.app.domain.model.ThreatDatabase
import com.shieldguard.app.domain.model.ThreatSignature
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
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
) {
    private val loadMutex = Mutex()

    @Volatile
    private var cachedIndex: ThreatSignatureIndex? = null

    suspend fun getSignatureIndex(): ThreatSignatureIndex {
        cachedIndex?.let { return it }
        return loadMutex.withLock {
            cachedIndex?.let { return it }
            withContext(ioDispatcher) {
                val raw = context.assets.open(THREATS_ASSET_FILE).bufferedReader().use { it.readText() }
                ThreatSignatureIndex.fromJsonString(raw).also { loaded ->
                    cachedIndex = loaded
                }
            }
        }
    }

    companion object {
        const val THREATS_ASSET_FILE = "threats.json"
    }
}

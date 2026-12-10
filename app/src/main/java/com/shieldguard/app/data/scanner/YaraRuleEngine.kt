package com.shieldguard.app.data.scanner

import com.shieldguard.app.di.DefaultDispatcher
import com.shieldguard.app.di.IoDispatcher
import com.shieldguard.app.domain.model.YaraMatchMode
import com.shieldguard.app.domain.model.YaraPatternKind
import com.shieldguard.app.domain.model.YaraPatternSpec
import com.shieldguard.app.domain.model.YaraRuleHit
import com.shieldguard.app.domain.model.YaraRuleSpec
import com.shieldguard.app.domain.model.YaraTargetScope
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.util.Locale
import java.util.zip.ZipFile
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.coroutineContext

data class ApkStaticSignals(
    val hasEmbeddedExecutableAsset: Boolean = false,
    val hasDynamicDexLoader: Boolean = false,
    val dexCount: Int = 0,
    val nativeLibNames: List<String> = emptyList(),
)

data class YaraApkScanOutput(
    val hits: List<YaraRuleHit>,
    val signals: ApkStaticSignals,
)

/**
 * Low-memory streaming YARA-style APK/ZIP byte & string scanner.
 *
 * Streams one ZIP entry at a time using bounded sliding windows (~256 KB chunk + 1 KB overlap)
 * so large multi-DEX / game APKs are inspected cleanly within ~1 MB peak heap without OOMs.
 */
@Singleton
class YaraRuleEngine @Inject constructor(
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    @DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher,
) {
    private data class CompiledPattern(
        val spec: YaraPatternSpec,
        val utf8Bytes: ByteArray?,
        val utf16Bytes: ByteArray?,
        val lowerUtf8: ByteArray?,
        val upperUtf8: ByteArray?,
        val hexExpected: IntArray?,
        val regex: Regex?,
    )

    suspend fun scanApkFile(
        apkFile: File,
        rules: List<YaraRuleSpec>,
    ): YaraApkScanOutput = withContext(ioDispatcher) {
        if (!apkFile.isFile || !apkFile.canRead() || rules.isEmpty()) {
            return@withContext YaraApkScanOutput(emptyList(), ApkStaticSignals())
        }

        val nativeLibNames = mutableListOf<String>()
        var dexCount = 0
        var hasEmbeddedExec = false
        var hasDexLoader = false
        var hasCrypto = false

        val matchedEvidenceByRule = HashMap<String, LinkedHashMap<String, String>>()
        val compiledByRule = rules.associate { rule ->
            rule.id to rule.patterns.map { compilePattern(it) }
        }

        runCatching {
            ZipFile(apkFile).use { zip ->
                val entries = zip.entries()
                var totalDexBytesRead = 0L
                val windowBuffer = ByteArray(STREAM_CHUNK_BYTES + STREAM_OVERLAP_BYTES)

                while (entries.hasMoreElements()) {
                    coroutineContext.ensureActive()
                    val entry = entries.nextElement()
                    if (entry.isDirectory) continue
                    val entryName = entry.name

                    if (entryName.startsWith("classes") && entryName.endsWith(".dex")) {
                        dexCount++
                    }
                    if (entryName.startsWith("lib/") && entryName.endsWith(".so")) {
                        nativeLibNames += entryName.substringAfterLast('/')
                    }

                    val scope = classifyEntryScope(entryName) ?: continue
                    if (scope == YaraTargetScope.SO_NAMES) {
                        val nameBytes = entryName.toByteArray(Charsets.UTF_8)
                        matchRulesAgainstChunk(
                            scope = scope,
                            entryPath = entryName,
                            chunk = nameBytes,
                            length = nameBytes.size,
                            rules = rules,
                            compiledByRule = compiledByRule,
                            evidenceByRule = matchedEvidenceByRule,
                        )
                        continue
                    }

                    val maxEntryBytes = when (scope) {
                        YaraTargetScope.MANIFEST -> MAX_MANIFEST_BYTES
                        YaraTargetScope.DEX -> MAX_DEX_ENTRY_BYTES
                        YaraTargetScope.ASSETS -> MAX_ASSET_HEADER_BYTES
                        YaraTargetScope.SO_NAMES -> 0
                    }
                    if (scope == YaraTargetScope.DEX && totalDexBytesRead >= MAX_TOTAL_DEX_SCAN_BYTES) {
                        continue
                    }

                    zip.getInputStream(entry).use { input ->
                        var entryBytesRead = 0
                        var carry = 0
                        while (entryBytesRead < maxEntryBytes) {
                            coroutineContext.ensureActive()
                            val toRead = minOf(STREAM_CHUNK_BYTES, maxEntryBytes - entryBytesRead)
                            val read = readUpTo(input, windowBuffer, carry, toRead)
                            if (read <= 0) break

                            val validLen = carry + read
                            entryBytesRead += read
                            if (scope == YaraTargetScope.DEX) {
                                totalDexBytesRead += read
                            }

                            if (scope == YaraTargetScope.ASSETS && entryBytesRead == read) {
                                // Check executable ELF/DEX headers only on first asset chunk
                                if (containsBytes(windowBuffer, validLen, ELF_MAGIC) ||
                                    containsBytes(windowBuffer, validLen, DEX_MAGIC)
                                ) {
                                    hasEmbeddedExec = true
                                }
                            }
                            if (scope == YaraTargetScope.DEX) {
                                if (!hasDexLoader && (
                                        containsBytes(windowBuffer, validLen, DEX_CLASS_LOADER_BYTES) ||
                                            containsBytes(windowBuffer, validLen, IN_MEMORY_DEX_BYTES)
                                        )
                                ) {
                                    hasDexLoader = true
                                } else if (!hasCrypto &&
                                    containsBytes(windowBuffer, validLen, PATH_CLASS_LOADER_BYTES) &&
                                    containsBytes(windowBuffer, validLen, CRYPTO_CIPHER_BYTES)
                                ) {
                                    hasCrypto = true
                                }
                            }

                            matchRulesAgainstChunk(
                                scope = scope,
                                entryPath = entryName,
                                chunk = windowBuffer,
                                length = validLen,
                                rules = rules,
                                compiledByRule = compiledByRule,
                                evidenceByRule = matchedEvidenceByRule,
                            )

                            if (read < toRead) break
                            val overlap = minOf(STREAM_OVERLAP_BYTES, validLen)
                            System.arraycopy(windowBuffer, validLen - overlap, windowBuffer, 0, overlap)
                            carry = overlap
                        }
                    }
                }
            }
        }

        val hits = withContext(defaultDispatcher) {
            finalizeHits(rules, matchedEvidenceByRule)
        }
        val signals = ApkStaticSignals(
            hasEmbeddedExecutableAsset = hasEmbeddedExec,
            hasDynamicDexLoader = hasDexLoader || hasCrypto,
            dexCount = dexCount,
            nativeLibNames = nativeLibNames.distinct(),
        )
        YaraApkScanOutput(hits = hits, signals = signals)
    }

    /**
     * Pure in-memory matcher exposed for deterministic unit tests without filesystem I/O.
     */
    fun scanInMemoryEntries(
        entriesByPath: Map<String, ByteArray>,
        rules: List<YaraRuleSpec>,
    ): YaraApkScanOutput {
        val nativeLibNames = mutableListOf<String>()
        var dexCount = 0
        var hasEmbeddedExec = false
        var hasDexLoader = false

        val matchedEvidenceByRule = HashMap<String, LinkedHashMap<String, String>>()
        val compiledByRule = rules.associate { rule ->
            rule.id to rule.patterns.map { compilePattern(it) }
        }

        for ((path, rawBytes) in entriesByPath) {
            if (path.startsWith("classes") && path.endsWith(".dex")) dexCount++
            if (path.startsWith("lib/") && path.endsWith(".so")) {
                nativeLibNames += path.substringAfterLast('/')
            }
            val scope = classifyEntryScope(path) ?: continue
            val payload = if (scope == YaraTargetScope.SO_NAMES) {
                path.toByteArray(Charsets.UTF_8)
            } else {
                rawBytes
            }
            if (scope == YaraTargetScope.ASSETS && (
                    containsBytes(payload, payload.size, ELF_MAGIC) ||
                        containsBytes(payload, payload.size, DEX_MAGIC)
                    )
            ) {
                hasEmbeddedExec = true
            }
            if (scope == YaraTargetScope.DEX && (
                    containsBytes(payload, payload.size, DEX_CLASS_LOADER_BYTES) ||
                        containsBytes(payload, payload.size, IN_MEMORY_DEX_BYTES)
                    )
            ) {
                hasDexLoader = true
            }

            matchRulesAgainstChunk(
                scope = scope,
                entryPath = path,
                chunk = payload,
                length = payload.size,
                rules = rules,
                compiledByRule = compiledByRule,
                evidenceByRule = matchedEvidenceByRule,
            )
        }

        return YaraApkScanOutput(
            hits = finalizeHits(rules, matchedEvidenceByRule),
            signals = ApkStaticSignals(
                hasEmbeddedExecutableAsset = hasEmbeddedExec,
                hasDynamicDexLoader = hasDexLoader,
                dexCount = dexCount,
                nativeLibNames = nativeLibNames.distinct(),
            ),
        )
    }

    private fun matchRulesAgainstChunk(
        scope: YaraTargetScope,
        entryPath: String,
        chunk: ByteArray,
        length: Int,
        rules: List<YaraRuleSpec>,
        compiledByRule: Map<String, List<CompiledPattern>>,
        evidenceByRule: MutableMap<String, LinkedHashMap<String, String>>,
    ) {
        if (length <= 0) return
        var lazyUtf8: String? = null
        var lazyUtf16: String? = null

        for (rule in rules) {
            if (scope !in rule.scopes || rule.patterns.isEmpty()) continue
            val ruleEvidence = evidenceByRule.getOrPut(rule.id) { LinkedHashMap() }
            if (ruleEvidence.size >= rule.patterns.size) continue

            val compiledPatterns = compiledByRule[rule.id].orEmpty()
            for (compiled in compiledPatterns) {
                val patternId = compiled.spec.id
                if (patternId in ruleEvidence) continue

                val matched = when (compiled.spec.kind) {
                    YaraPatternKind.TEXT -> matchesText(compiled, chunk, length, scanUtf16 = (scope == YaraTargetScope.MANIFEST))
                    YaraPatternKind.HEX -> compiled.hexExpected?.let { matchHexPattern(chunk, length, it) } ?: false
                    YaraPatternKind.REGEX -> {
                        val regex = compiled.regex ?: continue
                        val utf8 = lazyUtf8 ?: String(chunk, 0, length, Charsets.ISO_8859_1).also { lazyUtf8 = it }
                        if (regex.containsMatchIn(utf8)) {
                            true
                        } else if (scope == YaraTargetScope.MANIFEST && length >= 4) {
                            val utf16 = lazyUtf16 ?: String(chunk, 0, length, Charsets.UTF_16LE).also { lazyUtf16 = it }
                            regex.containsMatchIn(utf16)
                        } else {
                            false
                        }
                    }
                }
                if (matched) {
                    ruleEvidence[patternId] = "$patternId in $entryPath"
                }
            }
        }
    }

    private fun finalizeHits(
        rules: List<YaraRuleSpec>,
        evidenceByRule: Map<String, LinkedHashMap<String, String>>,
    ): List<YaraRuleHit> {
        val hits = mutableListOf<YaraRuleHit>()
        for (rule in rules) {
            if (rule.patterns.isEmpty()) continue
            val matchedCount = evidenceByRule[rule.id]?.size ?: 0
            val triggered = when (rule.mode) {
                YaraMatchMode.ALL -> matchedCount == rule.patterns.size
                YaraMatchMode.ANY -> matchedCount >= 1
                YaraMatchMode.AT_LEAST -> matchedCount >= rule.minMatchCount.coerceAtLeast(1)
            }
            if (triggered) {
                hits += YaraRuleHit(
                    ruleId = rule.id,
                    ruleName = rule.name,
                    family = rule.family,
                    severity = rule.severity,
                    description = rule.description,
                    matchedEvidence = evidenceByRule[rule.id]?.values?.toList().orEmpty(),
                )
            }
        }
        return hits
    }

    private fun compilePattern(spec: YaraPatternSpec): CompiledPattern = when (spec.kind) {
        YaraPatternKind.TEXT -> CompiledPattern(
            spec = spec,
            utf8Bytes = spec.value.toByteArray(Charsets.UTF_8),
            utf16Bytes = spec.value.toByteArray(Charsets.UTF_16LE),
            lowerUtf8 = if (!spec.caseSensitive) spec.value.lowercase(Locale.ROOT).toByteArray(Charsets.UTF_8) else null,
            upperUtf8 = if (!spec.caseSensitive) spec.value.uppercase(Locale.ROOT).toByteArray(Charsets.UTF_8) else null,
            hexExpected = null,
            regex = null,
        )

        YaraPatternKind.HEX -> {
            val tokens = spec.value.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
            val expected = if (tokens.isEmpty()) {
                null
            } else {
                IntArray(tokens.size) { idx ->
                    val token = tokens[idx]
                    if (token == "??" || token == "?") -1 else (token.toIntOrNull(16) ?: return@compilePattern CompiledPattern(spec, null, null, null, null, null, null))
                }
            }
            CompiledPattern(spec, null, null, null, null, expected, null)
        }

        YaraPatternKind.REGEX -> {
            val options = if (spec.caseSensitive) emptySet() else setOf(RegexOption.IGNORE_CASE)
            val regex = runCatching { Regex(spec.value, options) }.getOrNull()
            CompiledPattern(spec, null, null, null, null, null, regex)
        }
    }

    private fun matchesText(
        compiled: CompiledPattern,
        haystack: ByteArray,
        haystackLen: Int,
        scanUtf16: Boolean,
    ): Boolean {
        val exact = compiled.utf8Bytes ?: return false
        if (containsBytes(haystack, haystackLen, exact)) return true
        if (!compiled.spec.caseSensitive) {
            val lower = compiled.lowerUtf8
            val upper = compiled.upperUtf8
            if (lower != null && containsBytes(haystack, haystackLen, lower)) return true
            if (upper != null && containsBytes(haystack, haystackLen, upper)) return true
        }
        if (scanUtf16) {
            val utf16 = compiled.utf16Bytes
            if (utf16 != null && containsBytes(haystack, haystackLen, utf16)) return true
        }
        return false
    }

    private fun classifyEntryScope(entryName: String): YaraTargetScope? {
        val lower = entryName.lowercase(Locale.ROOT)
        return when {
            lower == "androidmanifest.xml" -> YaraTargetScope.MANIFEST
            lower.startsWith("classes") && lower.endsWith(".dex") -> YaraTargetScope.DEX
            lower.startsWith("lib/") && lower.endsWith(".so") -> YaraTargetScope.SO_NAMES
            lower.startsWith("assets/") || lower.startsWith("res/raw/") -> YaraTargetScope.ASSETS
            else -> null
        }
    }

    private fun containsBytes(haystack: ByteArray, haystackLen: Int, needle: ByteArray): Boolean {
        if (needle.isEmpty()) return true
        if (haystackLen < needle.size) return false
        val first = needle[0]
        val maxStart = haystackLen - needle.size
        var i = 0
        while (i <= maxStart) {
            if (haystack[i] != first) {
                i++
                continue
            }
            var j = 1
            while (j < needle.size && haystack[i + j] == needle[j]) {
                j++
            }
            if (j == needle.size) return true
            i++
        }
        return false
    }

    private fun matchHexPattern(haystack: ByteArray, haystackLen: Int, expectedBytes: IntArray): Boolean {
        if (expectedBytes.isEmpty() || haystackLen < expectedBytes.size) return false
        val maxStart = haystackLen - expectedBytes.size
        outer@ for (i in 0..maxStart) {
            for (j in expectedBytes.indices) {
                val expected = expectedBytes[j]
                if (expected != -1 && (haystack[i + j].toInt() and 0xFF) != expected) {
                    continue@outer
                }
            }
            return true
        }
        return false
    }

    private fun readUpTo(input: InputStream, dest: ByteArray, offset: Int, maxRead: Int): Int {
        var total = 0
        while (total < maxRead) {
            val read = input.read(dest, offset + total, maxRead - total)
            if (read <= 0) break
            total += read
        }
        return total
    }

    companion object {
        private const val STREAM_CHUNK_BYTES = 256 * 1024
        private const val STREAM_OVERLAP_BYTES = 1024
        private const val MAX_MANIFEST_BYTES = 2 * 1024 * 1024
        private const val MAX_DEX_ENTRY_BYTES = 12 * 1024 * 1024
        private const val MAX_TOTAL_DEX_SCAN_BYTES = 24 * 1024 * 1024
        private const val MAX_ASSET_HEADER_BYTES = 64 * 1024

        private val ELF_MAGIC = byteArrayOf(0x7F, 0x45, 0x4C, 0x46)
        private val DEX_MAGIC = byteArrayOf(0x64, 0x65, 0x78, 0x0A, 0x30, 0x33)
        private val DEX_CLASS_LOADER_BYTES = "DexClassLoader".toByteArray(Charsets.UTF_8)
        private val IN_MEMORY_DEX_BYTES = "InMemoryDexClassLoader".toByteArray(Charsets.UTF_8)
        private val PATH_CLASS_LOADER_BYTES = "PathClassLoader".toByteArray(Charsets.UTF_8)
        private val CRYPTO_CIPHER_BYTES = "Ljavax/crypto/Cipher;".toByteArray(Charsets.UTF_8)
    }
}

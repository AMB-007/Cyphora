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
 * Pure-Kotlin YARA-style APK/ZIP byte & string rule matcher supporting:
 * - TEXT patterns (matches both UTF-8 and UTF-16LE for compiled binary AXML manifests)
 * - HEX byte signatures with optional `??` byte wildcards
 * - REGEX patterns over bounded decoded ASCII/UTF-8 strings
 * - ALL / ANY / AT_LEAST(minMatchCount) rule conditions
 */
@Singleton
class YaraRuleEngine @Inject constructor(
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    @DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher,
) {
    suspend fun scanApkFile(
        apkFile: File,
        rules: List<YaraRuleSpec>,
    ): YaraApkScanOutput = withContext(ioDispatcher) {
        if (!apkFile.isFile || !apkFile.canRead()) {
            return@withContext YaraApkScanOutput(emptyList(), ApkStaticSignals())
        }

        val scopedEntries = HashMap<YaraTargetScope, MutableList<Pair<String, ByteArray>>>()
        val nativeLibNames = mutableListOf<String>()
        var dexCount = 0

        runCatching {
            ZipFile(apkFile).use { zip ->
                val entries = zip.entries()
                var totalBytesRead = 0L
                while (entries.hasMoreElements()) {
                    coroutineContext.ensureActive()
                    val entry = entries.nextElement()
                    if (entry.isDirectory) continue
                    val entryName = entry.name

                    val scope = classifyEntryScope(entryName)
                    if (entryName.startsWith("classes") && entryName.endsWith(".dex")) {
                        dexCount++
                    }
                    if (entryName.startsWith("lib/") && entryName.endsWith(".so")) {
                        nativeLibNames += entryName.substringAfterLast('/')
                    }
                    if (scope == null) continue
                    if (scope == YaraTargetScope.SO_NAMES) {
                        val bytes = entryName.toByteArray(Charsets.UTF_8)
                        scopedEntries.getOrPut(scope) { mutableListOf() }.add(entryName to bytes)
                        continue
                    }

                    val expectedSize = entry.size
                    if (expectedSize > MAX_ENTRY_BYTES || totalBytesRead >= MAX_TOTAL_APK_SCAN_BYTES) {
                        continue
                    }

                    val bytes = zip.getInputStream(entry).use { input ->
                        readBoundedBytes(input, MAX_ENTRY_BYTES)
                    }
                    totalBytesRead += bytes.size
                    if (bytes.isNotEmpty()) {
                        scopedEntries.getOrPut(scope) { mutableListOf() }.add(entryName to bytes)
                    }
                }
            }
        }

        val hits = withContext(defaultDispatcher) {
            matchRules(scopedEntries, rules)
        }
        val signals = extractStaticSignals(scopedEntries, dexCount, nativeLibNames)
        YaraApkScanOutput(hits = hits, signals = signals)
    }

    /**
     * Pure in-memory matcher exposed for deterministic unit tests without filesystem I/O.
     */
    fun scanInMemoryEntries(
        entriesByPath: Map<String, ByteArray>,
        rules: List<YaraRuleSpec>,
    ): YaraApkScanOutput {
        val scopedEntries = HashMap<YaraTargetScope, MutableList<Pair<String, ByteArray>>>()
        val nativeLibNames = mutableListOf<String>()
        var dexCount = 0

        for ((path, rawBytes) in entriesByPath) {
            val bounded = if (rawBytes.size > MAX_ENTRY_BYTES) rawBytes.copyOf(MAX_ENTRY_BYTES) else rawBytes
            if (path.startsWith("classes") && path.endsWith(".dex")) dexCount++
            if (path.startsWith("lib/") && path.endsWith(".so")) {
                nativeLibNames += path.substringAfterLast('/')
            }
            val scope = classifyEntryScope(path) ?: continue
            val payload = if (scope == YaraTargetScope.SO_NAMES) {
                path.toByteArray(Charsets.UTF_8)
            } else {
                bounded
            }
            scopedEntries.getOrPut(scope) { mutableListOf() }.add(path to payload)
        }

        return YaraApkScanOutput(
            hits = matchRules(scopedEntries, rules),
            signals = extractStaticSignals(scopedEntries, dexCount, nativeLibNames),
        )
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

    private fun extractStaticSignals(
        scopedEntries: Map<YaraTargetScope, List<Pair<String, ByteArray>>>,
        dexCount: Int,
        nativeLibNames: List<String>,
    ): ApkStaticSignals {
        val assetEntries = scopedEntries[YaraTargetScope.ASSETS].orEmpty()
        val hasEmbeddedExec = assetEntries.any { (_, bytes) ->
            containsBytes(bytes, ELF_MAGIC) || containsBytes(bytes, DEX_MAGIC)
        }
        val dexEntries = scopedEntries[YaraTargetScope.DEX].orEmpty()
        val hasDynamicDexLoader = dexEntries.any { (_, bytes) ->
            containsAsciiOrUtf16(bytes, "DexClassLoader", scanUtf16 = false) ||
                containsAsciiOrUtf16(bytes, "InMemoryDexClassLoader", scanUtf16 = false) ||
                containsAsciiOrUtf16(bytes, "PathClassLoader", scanUtf16 = false) &&
                containsAsciiOrUtf16(bytes, "Ljavax/crypto/Cipher;", scanUtf16 = false)
        }
        return ApkStaticSignals(
            hasEmbeddedExecutableAsset = hasEmbeddedExec,
            hasDynamicDexLoader = hasDynamicDexLoader,
            dexCount = dexCount,
            nativeLibNames = nativeLibNames.distinct(),
        )
    }

    private fun matchRules(
        scopedEntries: Map<YaraTargetScope, List<Pair<String, ByteArray>>>,
        rules: List<YaraRuleSpec>,
    ): List<YaraRuleHit> {
        if (rules.isEmpty() || scopedEntries.isEmpty()) return emptyList()
        val hits = mutableListOf<YaraRuleHit>()

        for (rule in rules) {
            val targetBuckets = rule.scopes.flatMap { scope ->
                scopedEntries[scope].orEmpty().map { scope to it }
            }
            if (targetBuckets.isEmpty() || rule.patterns.isEmpty()) continue

            val matchedEvidence = mutableListOf<String>()
            var matchedPatternCount = 0

            for (pattern in rule.patterns) {
                var patternMatchedLocation: String? = null
                for ((scope, entry) in targetBuckets) {
                    val (entryPath, bytes) = entry
                    if (matchesPattern(pattern, bytes, scanUtf16 = (scope == YaraTargetScope.MANIFEST))) {
                        patternMatchedLocation = "${pattern.id} in $entryPath"
                        break
                    }
                }
                if (patternMatchedLocation != null) {
                    matchedPatternCount++
                    matchedEvidence += patternMatchedLocation
                }
            }

            val ruleTriggered = when (rule.mode) {
                YaraMatchMode.ALL -> matchedPatternCount == rule.patterns.size
                YaraMatchMode.ANY -> matchedPatternCount >= 1
                YaraMatchMode.AT_LEAST -> matchedPatternCount >= rule.minMatchCount.coerceAtLeast(1)
            }

            if (ruleTriggered) {
                hits += YaraRuleHit(
                    ruleId = rule.id,
                    ruleName = rule.name,
                    family = rule.family,
                    severity = rule.severity,
                    description = rule.description,
                    matchedEvidence = matchedEvidence,
                )
            }
        }
        return hits
    }

    private fun matchesPattern(
        pattern: YaraPatternSpec,
        haystack: ByteArray,
        scanUtf16: Boolean,
    ): Boolean {
        if (haystack.isEmpty() || pattern.value.isEmpty()) return false
        return when (pattern.kind) {
            YaraPatternKind.TEXT -> {
                if (pattern.caseSensitive) {
                    containsAsciiOrUtf16(haystack, pattern.value, scanUtf16 = scanUtf16)
                } else {
                    val lower = pattern.value.lowercase(Locale.ROOT)
                    val upper = pattern.value.uppercase(Locale.ROOT)
                    containsAsciiOrUtf16(haystack, lower, scanUtf16) ||
                        containsAsciiOrUtf16(haystack, upper, scanUtf16) ||
                        containsAsciiOrUtf16(haystack, pattern.value, scanUtf16)
                }
            }

            YaraPatternKind.HEX -> matchHexPattern(haystack, pattern.value)

            YaraPatternKind.REGEX -> {
                val options = if (pattern.caseSensitive) emptySet() else setOf(RegexOption.IGNORE_CASE)
                val regex = runCatching { Regex(pattern.value, options) }.getOrNull() ?: return false
                val decodedUtf8 = haystack.toString(Charsets.UTF_8)
                if (regex.containsMatchIn(decodedUtf8)) return true
                if (scanUtf16 && haystack.size >= 4) {
                    val decodedUtf16 = haystack.toString(Charsets.UTF_16LE)
                    regex.containsMatchIn(decodedUtf16)
                } else {
                    false
                }
            }
        }
    }

    private fun containsAsciiOrUtf16(
        haystack: ByteArray,
        needle: String,
        scanUtf16: Boolean,
    ): Boolean {
        val utf8Bytes = needle.toByteArray(Charsets.UTF_8)
        if (containsBytes(haystack, utf8Bytes)) return true
        if (scanUtf16) {
            val utf16Bytes = needle.toByteArray(Charsets.UTF_16LE)
            if (containsBytes(haystack, utf16Bytes)) return true
        }
        return false
    }

    private fun containsBytes(haystack: ByteArray, needle: ByteArray): Boolean {
        if (needle.isEmpty()) return true
        if (haystack.size < needle.size) return false
        val first = needle[0]
        val maxStart = haystack.size - needle.size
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

    private fun matchHexPattern(haystack: ByteArray, hexSpec: String): Boolean {
        val tokens = hexSpec.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (tokens.isEmpty() || haystack.size < tokens.size) return false

        val expectedBytes = IntArray(tokens.size) { idx ->
            val token = tokens[idx]
            if (token == "??" || token == "?") {
                -1
            } else {
                token.toIntOrNull(16) ?: return false
            }
        }

        val maxStart = haystack.size - expectedBytes.size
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

    private suspend fun readBoundedBytes(
        input: java.io.InputStream,
        maxBytes: Int,
    ): ByteArray {
        val buffer = ByteArray(8 * 1024)
        val out = java.io.ByteArrayOutputStream()
        var total = 0
        while (total < maxBytes) {
            coroutineContext.ensureActive()
            val toRead = minOf(buffer.size, maxBytes - total)
            val read = input.read(buffer, 0, toRead)
            if (read <= 0) break
            out.write(buffer, 0, read)
            total += read
        }
        return out.toByteArray()
    }

    companion object {
        const val MAX_ENTRY_BYTES = 12 * 1024 * 1024
        const val MAX_TOTAL_APK_SCAN_BYTES = 36 * 1024 * 1024

        private val ELF_MAGIC = byteArrayOf(0x7F, 0x45, 0x4C, 0x46)
        private val DEX_MAGIC = byteArrayOf(0x64, 0x65, 0x78, 0x0A, 0x30, 0x33)
    }
}

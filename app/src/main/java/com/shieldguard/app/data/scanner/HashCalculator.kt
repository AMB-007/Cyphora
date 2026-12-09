package com.shieldguard.app.data.scanner

import com.shieldguard.app.di.IoDispatcher
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.RandomAccessFile
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

data class ApkFileHash(
    val path: String,
    val sha256: String,
)

@Singleton
class HashCalculator @Inject constructor(
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) {
    /**
     * Streams [file] in 8 KB chunks on [ioDispatcher] and returns its lowercase SHA-256 hex digest.
     * Supports cooperative cancellation between buffer reads.
     */
    suspend fun sha256(file: File): String = withContext(ioDispatcher) {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(BUFFER_SIZE_BYTES)
        BufferedInputStream(FileInputStream(file), BUFFER_SIZE_BYTES).use { input ->
            while (true) {
                coroutineContext.ensureActive()
                val bytesRead = input.read(buffer)
                if (bytesRead == -1) break
                digest.update(buffer, 0, bytesRead)
            }
        }
        toLowerHex(digest.digest())
    }

    /**
     * Computes a fast structural digest using file size + first 8 KB + last 8 KB so duplicate
     * scanning eliminates distinct files without reading entire large binaries upfront.
     */
    suspend fun quickPartialSha256(file: File): String = withContext(ioDispatcher) {
        val len = file.length()
        if (len <= PARTIAL_WINDOW_BYTES * 2L) {
            return@withContext sha256(file)
        }
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(len.toString().toByteArray(Charsets.UTF_8))
        val buf = ByteArray(PARTIAL_WINDOW_BYTES)
        RandomAccessFile(file, "r").use { raf ->
            coroutineContext.ensureActive()
            val headRead = raf.read(buf, 0, PARTIAL_WINDOW_BYTES)
            if (headRead > 0) digest.update(buf, 0, headRead)
            coroutineContext.ensureActive()
            raf.seek(len - PARTIAL_WINDOW_BYTES)
            val tailRead = raf.read(buf, 0, PARTIAL_WINDOW_BYTES)
            if (tailRead > 0) digest.update(buf, 0, tailRead)
        }
        toLowerHex(digest.digest())
    }

    /**
     * Hashes the base APK and every split APK that exists and is readable.
     */
    suspend fun hashApkFiles(
        baseApkPath: String?,
        splitApkPaths: List<String>,
    ): List<ApkFileHash> = withContext(ioDispatcher) {
        val paths = buildList {
            if (!baseApkPath.isNullOrBlank()) add(baseApkPath)
            splitApkPaths.filterTo(this) { it.isNotBlank() }
        }
        val results = ArrayList<ApkFileHash>(paths.size)
        for (path in paths) {
            coroutineContext.ensureActive()
            val file = File(path)
            if (file.isFile && file.canRead()) {
                runCatching { sha256(file) }
                    .onSuccess { hash -> results.add(ApkFileHash(path = path, sha256 = hash)) }
            }
        }
        results
    }

    companion object {
        const val BUFFER_SIZE_BYTES = 8 * 1024
        const val PARTIAL_WINDOW_BYTES = 8 * 1024
        private val HEX_CHARS = charArrayOf(
            '0', '1', '2', '3', '4', '5', '6', '7',
            '8', '9', 'a', 'b', 'c', 'd', 'e', 'f',
        )

        fun toLowerHex(bytes: ByteArray): String {
            val chars = CharArray(bytes.size * 2)
            for (i in bytes.indices) {
                val value = bytes[i].toInt() and 0xFF
                chars[i * 2] = HEX_CHARS[value ushr 4]
                chars[i * 2 + 1] = HEX_CHARS[value and 0x0F]
            }
            return String(chars)
        }
    }
}

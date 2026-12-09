package com.shieldguard.app.worker

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import com.shieldguard.app.data.scanner.CacheStatsProvider
import com.shieldguard.app.di.IoDispatcher
import com.shieldguard.app.domain.model.ShizukuCacheCleanResult
import com.shieldguard.app.domain.model.ShizukuStatus
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import moe.shizuku.server.IShizukuService
import rikka.shizuku.Shizuku
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.coroutineContext

/**
 * Integrates Shizuku (v13.1.5) power-user IPC to clear Android app caches system-wide in a
 * single instant command (`pm trim-caches`) without Accessibility UI automation.
 * Falls back transparently when Shizuku is not installed, stopped, or ungranted.
 */
@Singleton
class ShizukuCacheCleaner @Inject constructor(
    @ApplicationContext private val context: Context,
    private val cacheStatsProvider: CacheStatsProvider,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) {
    private val _status = MutableStateFlow(computeCurrentStatus())
    val status: StateFlow<ShizukuStatus> = _status.asStateFlow()

    private val initialized = AtomicBoolean(false)

    private val binderReceivedListener = Shizuku.OnBinderReceivedListener {
        refreshStatus()
    }

    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        refreshStatus()
    }

    private val permissionResultListener =
        Shizuku.OnRequestPermissionResultListener { requestCode, _ ->
            if (requestCode == SHIZUKU_PERMISSION_REQUEST_CODE) {
                refreshStatus()
            }
        }

    fun ensureInitialized() {
        if (initialized.compareAndSet(false, true)) {
            runCatching {
                Shizuku.addBinderReceivedListenerSticky(binderReceivedListener)
                Shizuku.addBinderDeadListener(binderDeadListener)
                Shizuku.addRequestPermissionResultListener(permissionResultListener)
            }
        }
        refreshStatus()
    }

    fun refreshStatus() {
        _status.value = computeCurrentStatus()
    }

    fun requestPermission() {
        ensureInitialized()
        if (runCatching { Shizuku.pingBinder() }.getOrDefault(false)) {
            runCatching {
                if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
                    Shizuku.requestPermission(SHIZUKU_PERMISSION_REQUEST_CODE)
                }
            }
        }
    }

    fun launchShizukuManagerApp(): Boolean {
        val intent = context.packageManager.getLaunchIntentForPackage(SHIZUKU_MANAGER_PACKAGE)
            ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    suspend fun clearAllAppCachesInstant(): ShizukuCacheCleanResult = withContext(ioDispatcher) {
        ensureInitialized()
        val current = computeCurrentStatus()
        if (current !is ShizukuStatus.Ready) {
            return@withContext ShizukuCacheCleanResult(
                success = false,
                freedBytes = 0L,
                appsRemainingWithCache = 0,
                message = "Shizuku service is not active or permission not granted.",
            )
        }

        val beforeApps = cacheStatsProvider.queryAppCaches()
        val beforeTotal = beforeApps.sumOf { it.cacheBytes }

        val binder = Shizuku.getBinder()
            ?: return@withContext ShizukuCacheCleanResult(
                success = false,
                freedBytes = 0L,
                appsRemainingWithCache = beforeApps.size,
                message = "Shizuku binder is unavailable.",
            )

        val execOutcome = runCatching {
            val service = IShizukuService.Stub.asInterface(binder)
            val remoteProcess = service.newProcess(
                arrayOf("pm", "trim-caches", TRIM_TARGET_BYTES_STRING),
                null,
                null,
            ) ?: error("Shizuku refused to spawn cache trim process")

            coroutineContext.ensureActive()
            val finished = runCatching {
                remoteProcess.waitForTimeout(15L, TimeUnit.SECONDS.name)
            }.getOrElse {
                remoteProcess.waitFor()
                true
            }
            val stderrText = runCatching {
                android.os.ParcelFileDescriptor.AutoCloseInputStream(remoteProcess.errorStream)
                    .bufferedReader().readText()
            }.getOrDefault("")
            runCatching { remoteProcess.inputStream?.close() }
            runCatching { remoteProcess.outputStream?.close() }

            if (!finished) {
                runCatching { remoteProcess.destroy() }
                error("pm trim-caches timed out")
            }
            val exitCode = remoteProcess.exitValue()
            exitCode to stderrText
        }

        if (execOutcome.isFailure) {
            return@withContext ShizukuCacheCleanResult(
                success = false,
                freedBytes = 0L,
                appsRemainingWithCache = beforeApps.size,
                message = execOutcome.exceptionOrNull()?.message ?: "Shizuku IPC failed.",
            )
        }

        val (exitCode, stderrText) = execOutcome.getOrThrow()
        delay(500L)
        val afterApps = cacheStatsProvider.queryAppCaches()
        val afterTotal = afterApps.sumOf { it.cacheBytes }
        val freed = (beforeTotal - afterTotal).coerceAtLeast(0L)

        if (exitCode != 0) {
            return@withContext ShizukuCacheCleanResult(
                success = false,
                freedBytes = freed,
                appsRemainingWithCache = afterApps.size,
                message = stderrText.ifBlank { "pm trim-caches exited with code $exitCode" },
            )
        }

        ShizukuCacheCleanResult(
            success = true,
            freedBytes = freed,
            appsRemainingWithCache = afterApps.size,
            message = "Cleared app caches across device via Shizuku.",
        )
    }

    private fun computeCurrentStatus(): ShizukuStatus {
        val installed = isPackageInstalled(SHIZUKU_MANAGER_PACKAGE)
        val binderAlive = runCatching { Shizuku.pingBinder() }.getOrDefault(false)
        if (!binderAlive) {
            return if (installed) ShizukuStatus.ServiceNotRunning else ShizukuStatus.NotInstalled
        }
        val permGranted = runCatching {
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
        if (!permGranted) {
            return ShizukuStatus.PermissionRequired
        }
        val uid = runCatching { Shizuku.getUid() }.getOrDefault(-1)
        val version = runCatching { Shizuku.getVersion() }.getOrDefault(0)
        return ShizukuStatus.Ready(uid = uid, version = version)
    }

    private fun isPackageInstalled(pkg: String): Boolean {
        val pm = context.packageManager
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(pkg, 0)
            }
            true
        }.getOrDefault(false)
    }

    companion object {
        const val SHIZUKU_MANAGER_PACKAGE = "moe.shizuku.privileged.api"
        private const val SHIZUKU_PERMISSION_REQUEST_CODE = 1042
        private const val TRIM_TARGET_BYTES_STRING = "10995116277760"
    }
}

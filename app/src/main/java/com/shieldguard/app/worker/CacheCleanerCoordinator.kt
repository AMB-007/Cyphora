package com.shieldguard.app.worker

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import com.shieldguard.app.MainActivity
import com.shieldguard.app.di.IoDispatcher
import com.shieldguard.app.di.MainDispatcher
import com.shieldguard.app.domain.model.AppCacheInfo
import com.shieldguard.app.domain.repository.JunkRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

enum class CacheCleanStage {
    IDLE,
    OPENING_APP_INFO,
    IN_STORAGE_PAGE,
    ADVANCING,
}

sealed interface CacheCleaningState {
    data object Idle : CacheCleaningState

    data class Running(
        val totalCount: Int,
        val currentIndex: Int,
        val currentAppLabel: String,
        val currentPackage: String,
        val clearedCount: Int,
        val skippedCount: Int,
        val targetTotalBytes: Long,
    ) : CacheCleaningState

    data class Completed(
        val clearedCount: Int,
        val skippedCount: Int,
        val freedBytes: Long,
        val wasCancelled: Boolean,
    ) : CacheCleaningState
}

/**
 * Coordinates one-click sequential cache clearing across multiple packages via
 * [CacheCleanerAccessibilityService] with strict per-package timeouts and safety label matching.
 */
@Singleton
class CacheCleanerCoordinator @Inject constructor(
    @ApplicationContext private val context: Context,
    private val junkRepository: JunkRepository,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    @MainDispatcher private val mainDispatcher: CoroutineDispatcher,
) {
    private val scope = CoroutineScope(SupervisorJob() + mainDispatcher)
    private val _state = MutableStateFlow<CacheCleaningState>(CacheCleaningState.Idle)
    val state: StateFlow<CacheCleaningState> = _state.asStateFlow()

    private var queue: List<AppCacheInfo> = emptyList()
    private var initialBytesByPkg: Map<String, Long> = emptyMap()
    private var currentIndex: Int = -1
    private var clearedCount: Int = 0
    private var skippedCount: Int = 0
    private var currentStage: CacheCleanStage = CacheCleanStage.IDLE
    private var lastActionTimeMs: Long = 0L
    private var watchdogJob: Job? = null

    val isRunning: Boolean
        get() = _state.value is CacheCleaningState.Running

    fun isAccessibilityAssistantEnabled(): Boolean {
        val expectedComponent = ComponentName(context, CacheCleanerAccessibilityService::class.java)
        val expectedFlat = expectedComponent.flattenToString()
        val expectedShort = expectedComponent.flattenToShortString()

        val enabledServices = runCatching {
            Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            )
        }.getOrNull().orEmpty()

        val enabledInSettings = enabledServices
            .split(':')
            .any { it.equals(expectedFlat, ignoreCase = true) || it.equals(expectedShort, ignoreCase = true) }

        if (enabledInSettings) return true

        val am = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
            ?: return false
        return runCatching {
            am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
                .any { info ->
                    val si = info.resolveInfo?.serviceInfo
                    si?.packageName == context.packageName &&
                        si.name == CacheCleanerAccessibilityService::class.java.name
                }
        }.getOrDefault(false)
    }

    fun startBulkClean(apps: List<AppCacheInfo>) {
        if (apps.isEmpty() || isRunning) return
        watchdogJob?.cancel()

        queue = apps.sortedByDescending { it.cacheBytes }
        initialBytesByPkg = queue.associate { it.packageName to it.cacheBytes }
        currentIndex = 0
        clearedCount = 0
        skippedCount = 0
        lastActionTimeMs = 0L

        launchCurrentTarget()
    }

    fun stopBulkClean() {
        if (!isRunning) return
        finishSession(wasCancelled = true)
    }

    fun dismissCompleted() {
        if (_state.value is CacheCleaningState.Completed) {
            _state.value = CacheCleaningState.Idle
        }
    }

    fun currentTarget(): AppCacheInfo? {
        if (!isRunning) return null
        return queue.getOrNull(currentIndex)
    }

    fun currentStageSnapshot(): CacheCleanStage = currentStage

    fun canPerformActionNow(nowMs: Long = System.currentTimeMillis()): Boolean {
        if (!isRunning || currentStage == CacheCleanStage.ADVANCING) return false
        return (nowMs - lastActionTimeMs) >= ACTION_DEBOUNCE_MS
    }

    fun markStorageEntered(nowMs: Long = System.currentTimeMillis()) {
        lastActionTimeMs = nowMs
        currentStage = CacheCleanStage.IN_STORAGE_PAGE
    }

    fun markPackageHandled(packageName: String, cleared: Boolean, nowMs: Long = System.currentTimeMillis()) {
        val current = currentTarget() ?: return
        if (current.packageName != packageName) return
        if (currentStage == CacheCleanStage.ADVANCING) return

        currentStage = CacheCleanStage.ADVANCING
        lastActionTimeMs = nowMs
        watchdogJob?.cancel()

        if (cleared) clearedCount++ else skippedCount++

        scope.launch {
            delay(POST_CLEAR_SETTLE_MS)
            currentIndex++
            if (currentIndex >= queue.size) {
                finishSession(wasCancelled = false)
            } else {
                launchCurrentTarget()
            }
        }
    }

    private fun launchCurrentTarget() {
        val target = queue.getOrNull(currentIndex)
        if (target == null) {
            finishSession(wasCancelled = false)
            return
        }

        currentStage = CacheCleanStage.OPENING_APP_INFO
        _state.value = CacheCleaningState.Running(
            totalCount = queue.size,
            currentIndex = currentIndex,
            currentAppLabel = target.appLabel,
            currentPackage = target.packageName,
            clearedCount = clearedCount,
            skippedCount = skippedCount,
            targetTotalBytes = initialBytesByPkg.values.sum(),
        )

        val settingsIntent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", target.packageName, null),
        ).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TASK or
                Intent.FLAG_ACTIVITY_NO_ANIMATION
        }
        runCatching { context.startActivity(settingsIntent) }

        watchdogJob?.cancel()
        watchdogJob = scope.launch {
            delay(PER_PACKAGE_TIMEOUT_MS)
            val active = currentTarget()
            if (active != null && active.packageName == target.packageName && isRunning) {
                markPackageHandled(target.packageName, cleared = false)
            }
        }
    }

    private fun finishSession(wasCancelled: Boolean) {
        watchdogJob?.cancel()
        currentStage = CacheCleanStage.IDLE
        val processedSnapshot = initialBytesByPkg
        val finalCleared = clearedCount
        val finalSkipped = skippedCount
        queue = emptyList()
        currentIndex = -1

        val returnIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        runCatching { context.startActivity(returnIntent) }

        scope.launch {
            delay(400L)
            val updatedCaches = withContext(ioDispatcher) {
                runCatching { junkRepository.queryAppCaches() }.getOrDefault(emptyList())
            }
            val updatedMap = updatedCaches.associate { it.packageName to it.cacheBytes }
            val freedBytes = processedSnapshot.entries.sumOf { (pkg, beforeBytes) ->
                val afterBytes = updatedMap[pkg] ?: 0L
                (beforeBytes - afterBytes).coerceAtLeast(0L)
            }
            _state.value = CacheCleaningState.Completed(
                clearedCount = finalCleared,
                skippedCount = finalSkipped,
                freedBytes = freedBytes,
                wasCancelled = wasCancelled,
            )
        }
    }

    companion object {
        const val ACTION_DEBOUNCE_MS = 450L
        const val POST_CLEAR_SETTLE_MS = 450L
        const val PER_PACKAGE_TIMEOUT_MS = 5_500L

        private val STORAGE_LABELS = setOf(
            "storage & cache",
            "storage and cache",
            "storage usage",
            "storage",
            "app storage",
        )

        private val CLEAR_CACHE_LABELS = setOf(
            "clear cache",
            "empty cache",
            "delete cache",
        )

        private val FORBIDDEN_TERMS = listOf(
            "data",
            "storage",
            "all",
            "uninstall",
            "force",
            "disable",
        )

        fun isStorageEntryLabel(rawLabel: CharSequence?): Boolean {
            val normalized = rawLabel?.toString()?.trim()?.lowercase(Locale.ROOT) ?: return false
            if (normalized.isEmpty()) return false
            if (normalized in STORAGE_LABELS) return true
            return normalized.startsWith("storage") &&
                !normalized.contains("permission") &&
                !normalized.contains("usb") &&
                !normalized.contains("external") &&
                !normalized.contains("clear")
        }

        fun isClearCacheButtonLabel(rawLabel: CharSequence?): Boolean {
            val normalized = rawLabel?.toString()?.trim()?.lowercase(Locale.ROOT) ?: return false
            if (normalized.isEmpty()) return false
            if (FORBIDDEN_TERMS.any { normalized.contains(it) }) return false
            return normalized in CLEAR_CACHE_LABELS || normalized.startsWith("clear cache")
        }
    }
}

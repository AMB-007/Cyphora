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
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.lang.ref.WeakReference
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

enum class CacheCleanStage {
    IDLE,
    OPENING_APP_INFO,
    IN_STORAGE_PAGE,
    AWAITING_CONFIRM_OR_DONE,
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
 * [CacheCleanerAccessibilityService] with active 250ms window polling, separate stage
 * timers, a "Computing..." grace period, and strict safety label guards.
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

    private var serviceRef: WeakReference<CacheCleanerAccessibilityService>? = null
    private var queue: List<AppCacheInfo> = emptyList()
    private var initialBytesByPkg: Map<String, Long> = emptyMap()
    private var currentIndex: Int = -1
    private var clearedCount: Int = 0
    private var skippedCount: Int = 0

    @Volatile
    private var currentStage: CacheCleanStage = CacheCleanStage.IDLE

    @Volatile
    private var stageEnteredAtMs: Long = 0L

    @Volatile
    private var lastStorageClickMs: Long = 0L

    @Volatile
    private var lastClearClickMs: Long = 0L

    @Volatile
    private var scrolledForCurrentTarget: Boolean = false

    private var watchdogJob: Job? = null
    private var pollingJob: Job? = null

    val isRunning: Boolean
        get() = _state.value is CacheCleaningState.Running

    fun registerService(service: CacheCleanerAccessibilityService) {
        serviceRef = WeakReference(service)
    }

    fun unregisterService(service: CacheCleanerAccessibilityService) {
        if (serviceRef?.get() === service) {
            serviceRef = null
        }
    }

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
        pollingJob?.cancel()

        queue = apps.sortedByDescending { it.cacheBytes }
        initialBytesByPkg = queue.associate { it.packageName to it.cacheBytes }
        currentIndex = 0
        clearedCount = 0
        skippedCount = 0
        lastStorageClickMs = 0L
        lastClearClickMs = 0L

        launchCurrentTarget()
        startActivePolling()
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

    fun elapsedInCurrentStage(nowMs: Long = System.currentTimeMillis()): Long =
        (nowMs - stageEnteredAtMs).coerceAtLeast(0L)

    fun canClickStorageRow(nowMs: Long = System.currentTimeMillis()): Boolean =
        isRunning &&
            currentStage == CacheCleanStage.OPENING_APP_INFO &&
            (nowMs - lastStorageClickMs) >= STORAGE_CLICK_COOLDOWN_MS

    fun canClickClearButton(nowMs: Long = System.currentTimeMillis()): Boolean =
        isRunning &&
            currentStage != CacheCleanStage.ADVANCING &&
            (nowMs - lastClearClickMs) >= CLEAR_CLICK_COOLDOWN_MS

    fun canScrollForStorage(nowMs: Long = System.currentTimeMillis()): Boolean =
        isRunning &&
            currentStage == CacheCleanStage.OPENING_APP_INFO &&
            !scrolledForCurrentTarget &&
            elapsedInCurrentStage(nowMs) >= SCROLL_WAIT_MS

    fun markScrolled() {
        scrolledForCurrentTarget = true
    }

    fun markStorageEntered(nowMs: Long = System.currentTimeMillis()) {
        lastStorageClickMs = nowMs
        stageEnteredAtMs = nowMs
        currentStage = CacheCleanStage.IN_STORAGE_PAGE
    }

    fun markClearButtonClicked(packageName: String, nowMs: Long = System.currentTimeMillis()) {
        val current = currentTarget() ?: return
        if (current.packageName != packageName) return
        if (currentStage == CacheCleanStage.ADVANCING) return
        lastClearClickMs = nowMs
        currentStage = CacheCleanStage.AWAITING_CONFIRM_OR_DONE

        // If no confirmation dialog follows within settle time, advance cleanly.
        scope.launch {
            delay(POST_CLEAR_SETTLE_MS)
            val active = currentTarget()
            if (active != null && active.packageName == packageName &&
                currentStage == CacheCleanStage.AWAITING_CONFIRM_OR_DONE
            ) {
                markPackageHandled(packageName, cleared = true, nowMs = System.currentTimeMillis())
            }
        }
    }

    fun markPackageHandled(packageName: String, cleared: Boolean, nowMs: Long = System.currentTimeMillis()) {
        val current = currentTarget() ?: return
        if (current.packageName != packageName) return
        if (currentStage == CacheCleanStage.ADVANCING) return

        currentStage = CacheCleanStage.ADVANCING
        stageEnteredAtMs = nowMs
        watchdogJob?.cancel()

        if (cleared) clearedCount++ else skippedCount++

        scope.launch {
            delay(NEXT_APP_DELAY_MS)
            currentIndex++
            if (currentIndex >= queue.size) {
                finishSession(wasCancelled = false)
            } else {
                launchCurrentTarget()
            }
        }
    }

    private fun startActivePolling() {
        pollingJob?.cancel()
        pollingJob = scope.launch {
            while (isActive && isRunning) {
                delay(POLL_INTERVAL_MS)
                serviceRef?.get()?.processActiveWindow()
            }
        }
    }

    private fun launchCurrentTarget() {
        val target = queue.getOrNull(currentIndex)
        if (target == null) {
            finishSession(wasCancelled = false)
            return
        }

        val now = System.currentTimeMillis()
        currentStage = CacheCleanStage.OPENING_APP_INFO
        stageEnteredAtMs = now
        scrolledForCurrentTarget = false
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
        pollingJob?.cancel()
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
            delay(450L)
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
        const val POLL_INTERVAL_MS = 250L
        const val STORAGE_CLICK_COOLDOWN_MS = 650L
        const val CLEAR_CLICK_COOLDOWN_MS = 500L
        const val COMPUTING_GRACE_MS = 1_400L
        const val SCROLL_WAIT_MS = 750L
        const val POST_CLEAR_SETTLE_MS = 450L
        const val NEXT_APP_DELAY_MS = 250L
        const val PER_PACKAGE_TIMEOUT_MS = 6_500L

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

        private val CONFIRM_CACHE_BUTTON_LABELS = setOf(
            "ok",
            "clear",
            "clear cache",
            "confirm",
            "yes",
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

        fun isSafeCacheConfirmButton(rawLabel: CharSequence?): Boolean {
            val normalized = rawLabel?.toString()?.trim()?.lowercase(Locale.ROOT) ?: return false
            if (normalized.isEmpty()) return false
            if (FORBIDDEN_TERMS.any { normalized.contains(it) }) return false
            return normalized in CONFIRM_CACHE_BUTTON_LABELS
        }
    }
}

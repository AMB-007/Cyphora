package com.shieldguard.app.worker

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import dagger.hilt.android.AndroidEntryPoint
import java.util.Locale
import javax.inject.Inject

/**
 * User-consented Accessibility assistant that automates tapping
 * `Storage & cache -> Clear cache` inside System Settings when the user initiates
 * a one-click bulk cache clean.
 *
 * Registers with [CacheCleanerCoordinator] so active polling complements event callbacks
 * and prevents missed screen transitions or premature skips during "Computing...".
 */
@AndroidEntryPoint
class CacheCleanerAccessibilityService : AccessibilityService() {

    @Inject
    lateinit var coordinator: CacheCleanerCoordinator

    override fun onServiceConnected() {
        super.onServiceConnected()
        coordinator.registerService(this)
    }

    override fun onUnbind(intent: Intent?): Boolean {
        coordinator.unregisterService(this)
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        coordinator.unregisterService(this)
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        processActiveWindow()
    }

    fun processActiveWindow() {
        val target = coordinator.currentTarget() ?: return
        val root = runCatching { rootInActiveWindow }.getOrNull() ?: return

        val pkgName = root.packageName?.toString().orEmpty()
        if (!isSystemSettingsPackage(pkgName)) return

        val now = System.currentTimeMillis()
        val stage = coordinator.currentStageSnapshot()

        // Step 0: Handle optional OEM confirmation dialog ("Clear cache?" -> "OK" / "Clear")
        if (stage == CacheCleanStage.AWAITING_CONFIRM_OR_DONE) {
            if (windowMentionsOnlyCacheConfirmation(root)) {
                val confirmBtn = findMatchingNode(root) { node ->
                    node.isEnabled &&
                        (CacheCleanerCoordinator.isSafeCacheConfirmButton(node.text) ||
                            CacheCleanerCoordinator.isSafeCacheConfirmButton(node.contentDescription))
                }
                if (confirmBtn != null) {
                    val clickable = findClickableAncestorOrSelf(confirmBtn) ?: confirmBtn
                    if (clickable.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                        coordinator.markPackageHandled(target.packageName, cleared = true, nowMs = now)
                    }
                }
            }
            return
        }

        // Step 1: Look for "Clear cache" button directly
        val clearCacheNode = findMatchingNode(root) { node ->
            CacheCleanerCoordinator.isClearCacheButtonLabel(node.text) ||
                CacheCleanerCoordinator.isClearCacheButtonLabel(node.contentDescription)
        }

        if (clearCacheNode != null) {
            val clickable = findClickableAncestorOrSelf(clearCacheNode)
            val isNodeEnabled = clearCacheNode.isEnabled && (clickable == null || clickable.isEnabled)

            if (isNodeEnabled) {
                if (coordinator.canClickClearButton(now)) {
                    val actionTarget = clickable ?: clearCacheNode
                    if (actionTarget.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                        coordinator.markClearButtonClicked(target.packageName, nowMs = now)
                    }
                }
            } else if (coordinator.elapsedInCurrentStage(now) >= CacheCleanerCoordinator.COMPUTING_GRACE_MS) {
                // Only treat disabled "Clear cache" as 0 B after giving Settings time to finish "Computing..."
                coordinator.markPackageHandled(target.packageName, cleared = false, nowMs = now)
            }
            return
        }

        // Step 2: On App Info page, locate & click "Storage & cache" / "Storage usage" / "Storage"
        if (stage == CacheCleanStage.OPENING_APP_INFO) {
            val storageNode = findMatchingNode(root) { node ->
                CacheCleanerCoordinator.isStorageEntryLabel(node.text) ||
                    CacheCleanerCoordinator.isStorageEntryLabel(node.contentDescription)
            }
            if (storageNode != null && coordinator.canClickStorageRow(now)) {
                val clickable = findClickableAncestorOrSelf(storageNode) ?: storageNode
                if (clickable.isEnabled && clickable.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                    coordinator.markStorageEntered(nowMs = now)
                }
            } else if (storageNode == null && coordinator.canScrollForStorage(now)) {
                val scrollable = findMatchingNode(root) { it.isScrollable }
                if (scrollable != null) {
                    coordinator.markScrolled()
                    scrollable.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
                }
            }
        }
    }

    override fun onInterrupt() = Unit

    private fun windowMentionsOnlyCacheConfirmation(root: AccessibilityNodeInfo): Boolean {
        var mentionsCache = false
        var mentionsDanger = false
        val stack = ArrayDeque<AccessibilityNodeInfo>()
        stack.addLast(root)
        while (stack.isNotEmpty()) {
            val node = stack.removeLast()
            val text = node.text?.toString()?.lowercase(Locale.ROOT).orEmpty()
            if (text.contains("cache")) mentionsCache = true
            if (text.contains("clear data") || text.contains("clear all data") || text.contains("delete app data")) {
                mentionsDanger = true
            }
            for (i in (node.childCount - 1) downTo 0) {
                node.getChild(i)?.let { stack.addLast(it) }
            }
        }
        return mentionsCache && !mentionsDanger
    }

    private fun isSystemSettingsPackage(pkgName: String): Boolean {
        if (pkgName.isBlank() || pkgName == packageName) return false
        return pkgName in KNOWN_SETTINGS_PACKAGES ||
            pkgName.contains("settings", ignoreCase = true) ||
            pkgName.contains("securitycenter", ignoreCase = true)
    }

    private fun findMatchingNode(
        root: AccessibilityNodeInfo,
        predicate: (AccessibilityNodeInfo) -> Boolean,
    ): AccessibilityNodeInfo? {
        val stack = ArrayDeque<AccessibilityNodeInfo>()
        stack.addLast(root)
        while (stack.isNotEmpty()) {
            val node = stack.removeLast()
            if (predicate(node)) return node
            for (i in (node.childCount - 1) downTo 0) {
                node.getChild(i)?.let { stack.addLast(it) }
            }
        }
        return null
    }

    private fun findClickableAncestorOrSelf(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var current: AccessibilityNodeInfo? = node
        repeat(6) {
            val candidate = current ?: return null
            if (candidate.isClickable) return candidate
            current = candidate.parent
        }
        return null
    }

    companion object {
        private val KNOWN_SETTINGS_PACKAGES = setOf(
            "com.android.settings",
            "com.oplus.settings",
            "com.coloros.settings",
            "com.miui.securitycenter",
            "com.samsung.android.lool",
            "com.vivo.settings",
            "com.iqoo.secure",
            "com.huawei.systemmanager",
        )
    }
}

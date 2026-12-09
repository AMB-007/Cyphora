package com.shieldguard.app.worker

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * User-consented Accessibility assistant that automates tapping
 * `Storage & cache -> Clear cache` inside System Settings when the user initiates
 * a one-click bulk cache clean from [com.shieldguard.app.ui.screens.cache.AppCacheScreen].
 *
 * Strictly inactive whenever [CacheCleanerCoordinator.isRunning] is false, and
 * explicitly prohibited from clicking any destructive data/uninstall buttons.
 */
@AndroidEntryPoint
class CacheCleanerAccessibilityService : AccessibilityService() {

    @Inject
    lateinit var coordinator: CacheCleanerCoordinator

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val target = coordinator.currentTarget() ?: return
        val root = rootInActiveWindow ?: return

        val pkgName = root.packageName?.toString().orEmpty()
        if (!isSystemSettingsPackage(pkgName)) return

        val now = System.currentTimeMillis()
        if (!coordinator.canPerformActionNow(now)) return

        // Step 1: Look for "Clear cache" button directly (some OEMs place it on the main App Info page,
        // and AOSP/ColorOS/OneUI show it immediately once inside Storage & cache / Storage usage).
        val clearCacheNode = findMatchingNode(root) { node ->
            CacheCleanerCoordinator.isClearCacheButtonLabel(node.text) ||
                CacheCleanerCoordinator.isClearCacheButtonLabel(node.contentDescription)
        }

        if (clearCacheNode != null) {
            val clickable = findClickableAncestorOrSelf(clearCacheNode)
            val canClick = clearCacheNode.isEnabled && (clickable?.isEnabled == true)
            if (canClick) {
                val clicked = clickable.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                if (clicked) {
                    coordinator.markPackageHandled(target.packageName, cleared = true, nowMs = now)
                }
            } else {
                // Button is disabled -> cache is already 0 B on this screen; move cleanly to next app.
                coordinator.markPackageHandled(target.packageName, cleared = false, nowMs = now)
            }
            return
        }

        // Step 2: If we are on the App Info page, tap "Storage & cache" / "Storage usage" / "Storage".
        if (coordinator.currentStageSnapshot() == CacheCleanStage.OPENING_APP_INFO) {
            val storageNode = findMatchingNode(root) { node ->
                CacheCleanerCoordinator.isStorageEntryLabel(node.text) ||
                    CacheCleanerCoordinator.isStorageEntryLabel(node.contentDescription)
            }
            if (storageNode != null) {
                val clickable = findClickableAncestorOrSelf(storageNode)
                if (clickable != null && clickable.isEnabled) {
                    if (clickable.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                        coordinator.markStorageEntered(nowMs = now)
                    }
                }
            }
        }
    }

    override fun onInterrupt() = Unit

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
        repeat(5) {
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

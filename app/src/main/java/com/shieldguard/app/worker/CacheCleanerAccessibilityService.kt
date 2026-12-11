package com.shieldguard.app.worker

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import dagger.hilt.android.AndroidEntryPoint
import java.util.Locale
import javax.inject.Inject

/**
 * Accessibility assistant automating `Clear cache` clicks inside Android / OEM App Info screens.
 *
 * Handles AOSP, Samsung OneUI, ColorOS, and Xiaomi MIUI/HyperOS layouts across multi-window
 * sheets/dialogs (`flagRetrieveInteractiveWindows`) and automatically completes on direct clear
 * without waiting out the full per-package timeout.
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

    override fun onInterrupt() = Unit

    fun processActiveWindow() {
        val target = coordinator.currentTarget() ?: return
        val roots = collectSettingsRoots()
        if (roots.isEmpty()) return

        val now = System.currentTimeMillis()
        val stage = coordinator.currentStageSnapshot()
        if (stage == CacheCleanStage.ADVANCING || stage == CacheCleanStage.IDLE) return

        // Step 1: After clicking "Clear cache", confirm safe prompt OR complete once direct-clear settles.
        if (stage == CacheCleanStage.AWAITING_CONFIRM_OR_DONE) {
            handleAwaitingConfirmOrDone(roots, target.packageName, now)
            return
        }

        // Step 2: Check for a safe "Clear cache" button directly across all active settings windows.
        val clearCacheNode = findMatchingNode(roots) { node ->
            CacheCleanerCoordinator.isClearCacheButtonLabel(node.text) ||
                CacheCleanerCoordinator.isClearCacheButtonLabel(node.contentDescription)
        }
        if (clearCacheNode != null) {
            val clickable = findClickableAncestorOrSelf(clearCacheNode)
            val isNodeEnabled = clearCacheNode.isEnabled && (clickable == null || clickable.isEnabled)
            if (isNodeEnabled) {
                if (coordinator.canClickAction(CacheCleanerCoordinator.CLEAR_CLICK_COOLDOWN_MS, now)) {
                    val actionTarget = clickable ?: clearCacheNode
                    if (actionTarget.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                        coordinator.markClearButtonClicked(nowMs = now)
                    }
                }
            } else if (coordinator.elapsedInCurrentStage(now) >= CacheCleanerCoordinator.COMPUTING_GRACE_MS) {
                coordinator.markPackageHandled(target.packageName, cleared = false, nowMs = now)
            }
            return
        }

        // Inside MIUI two-step chooser ("Clear all data" / "Clear cache"), wait briefly then skip if absent.
        if (stage == CacheCleanStage.IN_CLEAR_MENU) {
            if (coordinator.elapsedInCurrentStage(now) >= CacheCleanerCoordinator.COMPUTING_GRACE_MS) {
                coordinator.markPackageHandled(target.packageName, cleared = false, nowMs = now)
            }
            return
        }

        // Step 3: On App Info top page, prefer entering "Storage & cache" / "Storage usage".
        if (stage == CacheCleanStage.OPENING_APP_INFO) {
            val storageNode = findMatchingNode(roots) { node ->
                CacheCleanerCoordinator.isStorageEntryLabel(node.text) ||
                    CacheCleanerCoordinator.isStorageEntryLabel(node.contentDescription)
            }
            if (storageNode != null) {
                if (coordinator.canClickAction(CacheCleanerCoordinator.STORAGE_CLICK_COOLDOWN_MS, now)) {
                    val clickable = findClickableAncestorOrSelf(storageNode) ?: storageNode
                    if (clickable.isEnabled && clickable.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                        coordinator.markStorageEntered(nowMs = now)
                    }
                }
                return
            }

            // MIUI / HyperOS top bar fallback: tap "Clear data" ONLY on com.miui.securitycenter main App Info
            // (where Force stop / Uninstall is visible and no destructive prompt is open) to reveal its
            // "Clear all data" / "Clear cache" bottom-sheet chooser.
            val isMiuiSecurityCenter = roots.any {
                it.packageName?.toString().equals(MIUI_SECURITY_CENTER_PKG, ignoreCase = true)
            }
            if (isMiuiSecurityCenter &&
                !hasDangerConfirmationText(roots) &&
                hasAppInfoTopMarkers(roots)
            ) {
                val miuiTrigger = findMatchingNode(roots) { node ->
                    node.isEnabled &&
                        (CacheCleanerCoordinator.isMiuiTwoStepClearTrigger(node.text) ||
                            CacheCleanerCoordinator.isMiuiTwoStepClearTrigger(node.contentDescription))
                }
                if (miuiTrigger != null &&
                    coordinator.canClickAction(CacheCleanerCoordinator.MENU_CLICK_COOLDOWN_MS, now)
                ) {
                    val clickable = findClickableAncestorOrSelf(miuiTrigger) ?: miuiTrigger
                    if (clickable.isEnabled && clickable.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                        coordinator.markMiuiMenuEntered(nowMs = now)
                    }
                    return
                }
            }

            if (coordinator.canScrollForStorage(now)) {
                val scrollable = findMatchingNode(roots) { it.isScrollable }
                if (scrollable != null) {
                    coordinator.markScrolled()
                    scrollable.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
                }
            }
        }
    }

    private fun handleAwaitingConfirmOrDone(
        roots: List<AccessibilityNodeInfo>,
        targetPackage: String,
        nowMs: Long,
    ) {
        val safeConfirmBtn = findSafeConfirmButtonAcrossWindows(roots)
        if (safeConfirmBtn != null) {
            val clickable = findClickableAncestorOrSelf(safeConfirmBtn) ?: safeConfirmBtn
            if (clickable.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                coordinator.markPackageHandled(targetPackage, cleared = true, nowMs = nowMs)
                return
            }
        }

        // Direct clear (Android 12–15 AOSP / HyperOS without confirmation modal): once elapsed > settle delay
        // and no confirm dialog is visible, advance as soon as Clear cache disables or sheet closes.
        if (coordinator.elapsedInCurrentStage(nowMs) >= CacheCleanerCoordinator.DIRECT_CLEAR_SETTLE_MS &&
            roots.none { windowMentionsOnlyCacheConfirmation(listOf(it)) }
        ) {
            val clearNode = findMatchingNode(roots) { node ->
                CacheCleanerCoordinator.isClearCacheButtonLabel(node.text) ||
                    CacheCleanerCoordinator.isClearCacheButtonLabel(node.contentDescription)
            }
            val directClearFinished = clearNode == null || !clearNode.isEnabled
            if (directClearFinished) {
                coordinator.markPackageHandled(targetPackage, cleared = true, nowMs = nowMs)
            }
        }
    }

    private fun findSafeConfirmButtonAcrossWindows(
        roots: List<AccessibilityNodeInfo>,
    ): AccessibilityNodeInfo? {
        val isMultiWindowOverlay = roots.size > 1
        for (windowRoot in roots) {
            if (!windowMentionsOnlyCacheConfirmation(listOf(windowRoot))) continue
            // Avoid mistaking the base Storage screen itself for a confirm modal when Cancel isn't shown.
            if (!isMultiWindowOverlay && !windowHasCancelOrDialogQuestion(windowRoot)) continue

            val confirmBtn = findMatchingNode(listOf(windowRoot)) { node ->
                node.isEnabled && (
                    CacheCleanerCoordinator.isSafeCacheConfirmButton(node.text) ||
                        CacheCleanerCoordinator.isSafeCacheConfirmButton(node.contentDescription) ||
                        node.viewIdResourceName == "android:id/button1"
                    )
            }
            if (confirmBtn != null) return confirmBtn
        }
        return null
    }

    private fun windowHasCancelOrDialogQuestion(windowRoot: AccessibilityNodeInfo): Boolean {
        var looksLikeDialog = false
        traverseNodes(listOf(windowRoot)) { node ->
            val text = node.text?.toString()?.lowercase(Locale.ROOT).orEmpty()
            val desc = node.contentDescription?.toString()?.lowercase(Locale.ROOT).orEmpty()
            if (node.viewIdResourceName == "android:id/button2" ||
                text == "cancel" ||
                desc == "cancel" ||
                text.contains("clear cache?") ||
                text.contains("delete cached")
            ) {
                looksLikeDialog = true
            }
            !looksLikeDialog
        }
        return looksLikeDialog
    }

    private fun collectSettingsRoots(): List<AccessibilityNodeInfo> {
        val result = ArrayList<AccessibilityNodeInfo>(4)
        val seenHashes = HashSet<Int>(4)

        runCatching { windows }.getOrNull()
            ?.sortedByDescending { it.layer }
            ?.forEach { window ->
                val root = runCatching { window.root }.getOrNull() ?: return@forEach
                val pkg = root.packageName?.toString().orEmpty()
                if (isSystemSettingsPackage(pkg) && seenHashes.add(System.identityHashCode(root))) {
                    result.add(root)
                }
            }

        runCatching { rootInActiveWindow }.getOrNull()?.let { activeRoot ->
            val pkg = activeRoot.packageName?.toString().orEmpty()
            if (isSystemSettingsPackage(pkg) && seenHashes.add(System.identityHashCode(activeRoot))) {
                result.add(activeRoot)
            }
        }

        return result
    }

    private fun hasAppInfoTopMarkers(roots: List<AccessibilityNodeInfo>): Boolean {
        var foundAction = false
        traverseNodes(roots) { node ->
            val text = node.text?.toString()?.lowercase(Locale.ROOT).orEmpty()
            if (text == "force stop" || text == "uninstall" || text == "uninstall updates") {
                foundAction = true
            }
            !foundAction
        }
        return foundAction
    }

    private fun hasDangerConfirmationText(roots: List<AccessibilityNodeInfo>): Boolean {
        var hasDanger = false
        traverseNodes(roots) { node ->
            val text = node.text?.toString()?.lowercase(Locale.ROOT).orEmpty()
            if (text.contains("clear all data") ||
                text.contains("delete app data") ||
                text.contains("erase all")
            ) {
                hasDanger = true
            }
            !hasDanger
        }
        return hasDanger
    }

    private fun windowMentionsOnlyCacheConfirmation(roots: List<AccessibilityNodeInfo>): Boolean {
        var mentionsCache = false
        var mentionsDanger = false
        traverseNodes(roots) { node ->
            val text = node.text?.toString()?.lowercase(Locale.ROOT).orEmpty()
            if (text.contains("cache") && !text.contains("clear all data")) {
                mentionsCache = true
            }
            if (text.contains("clear all data") ||
                text.contains("delete app data") ||
                text.contains("erase all")
            ) {
                mentionsDanger = true
            }
            !mentionsDanger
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
        roots: List<AccessibilityNodeInfo>,
        predicate: (AccessibilityNodeInfo) -> Boolean,
    ): AccessibilityNodeInfo? {
        for (root in roots) {
            val stack = ArrayDeque<AccessibilityNodeInfo>()
            stack.addLast(root)
            while (stack.isNotEmpty()) {
                val node = stack.removeLast()
                if (predicate(node)) return node
                for (i in (node.childCount - 1) downTo 0) {
                    node.getChild(i)?.let { stack.addLast(it) }
                }
            }
        }
        return null
    }

    private inline fun traverseNodes(
        roots: List<AccessibilityNodeInfo>,
        onVisit: (AccessibilityNodeInfo) -> Boolean,
    ) {
        for (root in roots) {
            val stack = ArrayDeque<AccessibilityNodeInfo>()
            stack.addLast(root)
            while (stack.isNotEmpty()) {
                val node = stack.removeLast()
                if (!onVisit(node)) return
                for (i in (node.childCount - 1) downTo 0) {
                    node.getChild(i)?.let { stack.addLast(it) }
                }
            }
        }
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
        private const val MIUI_SECURITY_CENTER_PKG = "com.miui.securitycenter"

        private val KNOWN_SETTINGS_PACKAGES = setOf(
            "com.android.settings",
            "com.oplus.settings",
            "com.coloros.settings",
            MIUI_SECURITY_CENTER_PKG,
            "com.samsung.android.lool",
            "com.vivo.settings",
            "com.iqoo.secure",
            "com.huawei.systemmanager",
        )
    }
}

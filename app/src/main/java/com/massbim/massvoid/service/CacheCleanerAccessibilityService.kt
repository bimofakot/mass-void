package com.massbim.massvoid.service

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.massbim.massvoid.MassVoidApp
import com.massbim.massvoid.domain.cachecleaner.AccessibilityNodeSnapshot
import com.massbim.massvoid.domain.cachecleaner.CacheAccessibilityNodeMatcher
import com.massbim.massvoid.domain.cachecleaner.CacheNodeMatchResult

/**
 * Layanan Aksesibilitas opsional untuk Mode Batch App Cache Cleaner.
 * Bekerja HANYA ketika pengguna memulai sesi batch dari Mass Void dan hanya memeriksa
 * jendela Setelan / OEM Security Center dengan batas keamanan keras terhadap "Hapus data".
 */
class CacheCleanerAccessibilityService : AccessibilityService() {

    private var lastActionPackage: String? = null
    private var lastActionElapsedMs: Long = 0L

    override fun onServiceConnected() {
        super.onServiceConnected()
        val app = application as? MassVoidApp
        app?.batchCacheCleanCoordinator?.registerAccessibilityBackHandler {
            performGlobalAction(GLOBAL_ACTION_BACK)
        }
        app?.batchCacheCleanCoordinator?.registerAccessibilityDisableHandler {
            disableSelfSafely()
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val app = application as? MassVoidApp ?: return
        val coordinator = app.batchCacheCleanCoordinator
        if (!coordinator.isBatchSessionActive()) return

        val targetPackage = coordinator.currentTargetPackage() ?: return
        val eventPkg = event?.packageName?.toString()
        val rootNode = rootInActiveWindow ?: return
        val rootPkg = rootNode.packageName?.toString() ?: eventPkg

        if (!CacheAccessibilityNodeMatcher.isSupportedSettingsPackage(rootPkg)) {
            return
        }

        val nowMs = System.currentTimeMillis()
        // Debounce aksi pada paket yang sama agar tidak mengetuk ganda sebelum animasi jendela selesai
        if (lastActionPackage == targetPackage && (nowMs - lastActionElapsedMs) < 350L) {
            return
        }

        val snapshot = captureSnapshot(rootNode)
        val allowStorageClick = !coordinator.hasClickedStorageForCurrentTarget(targetPackage)
        when (
            val match = CacheAccessibilityNodeMatcher.matchAction(
                root = snapshot,
                allowStorageNavigation = allowStorageClick,
            )
        ) {
            is CacheNodeMatchResult.ClickClearCache -> {
                val targetNode = findClickableNodeByPath(rootNode, match.pathFromRoot)
                if (targetNode != null && clickIfSafe(targetNode)) {
                    lastActionPackage = targetPackage
                    lastActionElapsedMs = nowMs
                    coordinator.notifyClearCacheClicked(targetPackage)
                }
            }

            is CacheNodeMatchResult.AlreadyClearedOrDisabled -> {
                lastActionPackage = targetPackage
                lastActionElapsedMs = nowMs
                coordinator.notifyAlreadyCleared(targetPackage)
            }

            is CacheNodeMatchResult.ClickStorageEntry -> {
                val targetNode = findClickableNodeByPath(rootNode, match.pathFromRoot)
                if (targetNode != null && clickIfSafe(targetNode)) {
                    lastActionPackage = targetPackage
                    lastActionElapsedMs = nowMs
                    coordinator.notifyStorageRowClicked(targetPackage)
                }
            }

            CacheNodeMatchResult.NoMatch -> Unit
        }
    }

    override fun onInterrupt() {
        val app = application as? MassVoidApp
        app?.batchCacheCleanCoordinator?.stopBatch("Layanan Aksesibilitas dijeda oleh sistem.")
        disableSelfSafely()
    }

    override fun onDestroy() {
        val app = application as? MassVoidApp
        app?.batchCacheCleanCoordinator?.registerAccessibilityBackHandler(null)
        app?.batchCacheCleanCoordinator?.registerAccessibilityDisableHandler(null)
        super.onDestroy()
    }

    private fun disableSelfSafely() {
        try {
            disableSelf()
        } catch (_: IllegalStateException) {
            // Layanan sudah tidak terhubung ke sistem.
        } catch (_: SecurityException) {
            // Diabaikan bila sistem menolak penonaktifan mandiri.
        }
    }

    private fun clickIfSafe(node: AccessibilityNodeInfo): Boolean {
        val selfSnapshot = AccessibilityNodeSnapshot(
            text = node.text?.toString(),
            contentDescription = node.contentDescription?.toString(),
            viewIdResourceName = node.viewIdResourceName,
            isClickable = node.isClickable,
            isEnabled = node.isEnabled,
            isVisibleToUser = node.isVisibleToUser,
        )
        if (CacheAccessibilityNodeMatcher.containsForbiddenKeyword(selfSnapshot)) {
            return false
        }
        return runCatching {
            node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        }.getOrDefault(false)
    }

    private fun findClickableNodeByPath(
        root: AccessibilityNodeInfo,
        path: List<Int>,
    ): AccessibilityNodeInfo? {
        var current: AccessibilityNodeInfo? = root
        for (index in path) {
            val node = current ?: return null
            if (index < 0 || index >= node.childCount) return null
            current = node.getChild(index)
        }
        var walk: AccessibilityNodeInfo? = current
        var depth = 0
        while (walk != null && depth < 5) {
            if (walk.isClickable && walk.isEnabled) {
                return walk
            }
            walk = walk.parent
            depth++
        }
        return current?.takeIf { it.isEnabled }
    }

    private fun captureSnapshot(
        node: AccessibilityNodeInfo,
        path: List<Int> = emptyList(),
        depth: Int = 0,
    ): AccessibilityNodeSnapshot {
        val children = if (depth >= MAX_TREE_DEPTH) {
            emptyList()
        } else {
            val count = node.childCount.coerceAtMost(MAX_CHILDREN_PER_NODE)
            val list = ArrayList<AccessibilityNodeSnapshot>(count)
            for (i in 0 until count) {
                val child = node.getChild(i) ?: continue
                list.add(captureSnapshot(child, path + i, depth + 1))
            }
            list
        }
        return AccessibilityNodeSnapshot(
            text = node.text?.toString(),
            contentDescription = node.contentDescription?.toString(),
            viewIdResourceName = node.viewIdResourceName,
            className = node.className?.toString(),
            isClickable = node.isClickable,
            isEnabled = node.isEnabled,
            isVisibleToUser = node.isVisibleToUser,
            pathFromRoot = path,
            children = children,
        )
    }

    private companion object {
        const val MAX_TREE_DEPTH = 14
        const val MAX_CHILDREN_PER_NODE = 60
    }
}

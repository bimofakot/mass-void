package com.massbim.massvoid.domain.cachecleaner

import java.util.Locale

data class AccessibilityNodeSnapshot(
    val text: String? = null,
    val contentDescription: String? = null,
    val viewIdResourceName: String? = null,
    val className: String? = null,
    val isClickable: Boolean = false,
    val isEnabled: Boolean = true,
    val isVisibleToUser: Boolean = true,
    val pathFromRoot: List<Int> = emptyList(),
    val children: List<AccessibilityNodeSnapshot> = emptyList(),
)

sealed interface CacheNodeMatchResult {
    data class ClickClearCache(
        val pathFromRoot: List<Int>,
        val matchedLabel: String,
    ) : CacheNodeMatchResult

    data class AlreadyClearedOrDisabled(
        val matchedLabel: String,
    ) : CacheNodeMatchResult

    data class ClickStorageEntry(
        val pathFromRoot: List<Int>,
        val matchedLabel: String,
    ) : CacheNodeMatchResult

    data object NoMatch : CacheNodeMatchResult
}

/**
 * Pencocok node UI Aksesibilitas Dual-Locale (Indonesia & Inggris) + ID OEM lintas merk ROM.
 * Menjamin keamanan mutlak dengan menolak keras tombol "Hapus data" / "Clear data".
 */
object CacheAccessibilityNodeMatcher {

    val SUPPORTED_SETTINGS_PACKAGES: Set<String> = setOf(
        "com.android.settings",
        "com.miui.securitycenter",
        "com.samsung.android.lool",
        "com.samsung.android.settings",
        "com.coloros.safecenter",
        "com.oplus.safecenter",
        "com.iqoo.secure",
        "com.vivo.permissionmanager",
        "com.huawei.systemmanager",
    )

    private val CLEAR_CACHE_LABELS: List<String> = listOf(
        "hapus cache",
        "bersihkan cache",
        "kosongkan cache",
        "hapus tembolok",
        "hapus singgahan",
        "clear cache",
        "delete cache",
        "empty cache",
        "wipe cache",
    )

    private val CLEAR_CACHE_VIEW_ID_SUFFIXES: List<String> = listOf(
        ":id/clear_cache_button",
        ":id/btn_clear_cache",
        ":id/button_clear_cache",
        ":id/clear_cache",
        ":id/action_clear_cache",
        ":id/button2", // AOSP / OEM dual-action bar, wajib lolos pengecekan label aman / non-forbidden
    )

    private val STORAGE_ENTRY_LABELS: List<String> = listOf(
        "penyimpanan & cache",
        "penyimpanan dan cache",
        "penyimpanan",
        "penggunaan penyimpanan",
        "storage & cache",
        "storage and cache",
        "storage usage",
        "storage",
    )

    private val STORAGE_VIEW_ID_SUFFIXES: List<String> = listOf(
        ":id/storage",
        ":id/app_storage",
        ":id/storage_usage",
    )

    private val FORBIDDEN_KEYWORDS: List<String> = listOf(
        "hapus data",
        "hapus semua data",
        "hapus penyimpanan",
        "bersihkan data",
        "bersihkan penyimpanan",
        "clear data",
        "clear storage",
        "clear all data",
        "delete data",
        "wipe data",
        "manage space",
        "kelola ruang",
        "paksa berhenti",
        "force stop",
        "copot",
        "uninstall",
        "data seluler",
        "mobile data",
        "penggunaan data",
        "data usage",
    )

    fun isSupportedSettingsPackage(packageName: String?): Boolean {
        if (packageName.isNullOrBlank()) return false
        return packageName.trim().lowercase(Locale.ROOT) in SUPPORTED_SETTINGS_PACKAGES
    }

    fun matchAction(
        root: AccessibilityNodeSnapshot?,
        allowStorageNavigation: Boolean = true,
    ): CacheNodeMatchResult {
        if (root == null) return CacheNodeMatchResult.NoMatch

        val allNodes = flattenVisible(root)

        // Prioritas 1: Cari tombol "Hapus cache" / "Clear cache" atau View-ID OEM khusus cache.
        var disabledCacheLabel: String? = null
        for (node in allNodes) {
            if (containsForbiddenKeyword(node)) continue
            val clearCacheMatch = matchClearCacheLabelOrId(node) ?: continue
            if (node.isEnabled) {
                return CacheNodeMatchResult.ClickClearCache(
                    pathFromRoot = node.pathFromRoot,
                    matchedLabel = clearCacheMatch,
                )
            } else if (disabledCacheLabel == null) {
                disabledCacheLabel = clearCacheMatch
            }
        }

        if (disabledCacheLabel != null) {
            return CacheNodeMatchResult.AlreadyClearedOrDisabled(disabledCacheLabel)
        }

        // Prioritas 2: Cari baris "Penyimpanan" / "Storage" di halaman Info Aplikasi.
        if (allowStorageNavigation) {
            for (node in allNodes) {
                if (!node.isEnabled || containsForbiddenKeyword(node)) continue
                val storageMatch = matchStorageEntry(node) ?: continue
                return CacheNodeMatchResult.ClickStorageEntry(
                    pathFromRoot = node.pathFromRoot,
                    matchedLabel = storageMatch,
                )
            }
        }

        return CacheNodeMatchResult.NoMatch
    }

    fun containsForbiddenKeyword(node: AccessibilityNodeSnapshot): Boolean {
        val combined = normalizeLabelPair(node.text, node.contentDescription)
        if (combined.isEmpty()) return false
        return FORBIDDEN_KEYWORDS.any { forbidden -> combined.contains(forbidden) }
    }

    private fun matchClearCacheLabelOrId(node: AccessibilityNodeSnapshot): String? {
        val textNorm = normalizeSingle(node.text)
        val descNorm = normalizeSingle(node.contentDescription)
        val resIdNorm = node.viewIdResourceName?.trim()?.lowercase(Locale.ROOT).orEmpty()

        val labelMatch = CLEAR_CACHE_LABELS.firstOrNull { label ->
            textNorm == label ||
                descNorm == label ||
                textNorm.startsWith("$label ") ||
                descNorm.startsWith("$label ")
        }
        if (labelMatch != null) {
            return node.text?.takeIf { it.isNotBlank() } ?: node.contentDescription ?: labelMatch
        }

        // Untuk ID generik seperti :id/button2, tetap wajib memiliki kata "cache" atau "tembolok"
        // agar tidak pernah salah klik di ROM yang menukar posisi tombol Clear Data dan Clear Cache.
        val isExplicitCacheId = CLEAR_CACHE_VIEW_ID_SUFFIXES.any { suffix ->
            suffix != ":id/button2" && resIdNorm.endsWith(suffix)
        }
        if (isExplicitCacheId) {
            return resIdNorm
        }

        if (resIdNorm.endsWith(":id/button2")) {
            val combined = "$textNorm $descNorm"
            if (combined.contains("cache") || combined.contains("tembolok") || combined.contains("singgahan")) {
                return node.text?.takeIf { it.isNotBlank() } ?: resIdNorm
            }
        }

        return null
    }

    private fun matchStorageEntry(node: AccessibilityNodeSnapshot): String? {
        val textNorm = normalizeSingle(node.text)
        val descNorm = normalizeSingle(node.contentDescription)
        val resIdNorm = node.viewIdResourceName?.trim()?.lowercase(Locale.ROOT).orEmpty()

        val matchedLabel = STORAGE_ENTRY_LABELS.firstOrNull { label ->
            textNorm == label || descNorm == label
        }
        if (matchedLabel != null) {
            return node.text?.takeIf { it.isNotBlank() } ?: node.contentDescription ?: matchedLabel
        }

        val matchedId = STORAGE_VIEW_ID_SUFFIXES.firstOrNull { suffix ->
            resIdNorm.endsWith(suffix)
        }
        if (matchedId != null) {
            return node.text?.takeIf { it.isNotBlank() } ?: matchedId
        }
        return null
    }

    private fun flattenVisible(root: AccessibilityNodeSnapshot): List<AccessibilityNodeSnapshot> {
        val out = ArrayList<AccessibilityNodeSnapshot>()
        val stack = ArrayDeque<AccessibilityNodeSnapshot>()
        stack.addLast(root)
        while (stack.isNotEmpty()) {
            val current = stack.removeLast()
            if (current.isVisibleToUser) {
                out.add(current)
            }
            for (i in current.children.lastIndex downTo 0) {
                stack.addLast(current.children[i])
            }
        }
        return out
    }

    private fun normalizeSingle(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        return raw.trim()
            .replace(Regex("\\s+"), " ")
            .lowercase(Locale.ROOT)
    }

    private fun normalizeLabelPair(a: String?, b: String?): String {
        val na = normalizeSingle(a)
        val nb = normalizeSingle(b)
        return when {
            na.isEmpty() -> nb
            nb.isEmpty() -> na
            else -> "$na $nb"
        }
    }
}

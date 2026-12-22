package com.massbim.massvoid.domain.update

import com.massbim.core.network.update.SemVerComparator

/**
 * Status sesi berjalan untuk penundaan ("Nanti Saja") dialog pembaruan.
 * Sengaja disimpan hanya di memori proses (bukan DataStore permanen) agar jika
 * aplikasi ditutup total dan dibuka lagi, pengingat pembaruan muncul kembali.
 */
class UpdateSessionState {

    @Volatile
    private var postponedVersionNormalized: String? = null

    fun postponeForCurrentSession(versionTag: String) {
        postponedVersionNormalized = SemVerComparator.normalizeVersionTag(versionTag)
    }

    fun shouldShowAutoPrompt(availableVersionTag: String): Boolean {
        val postponed = postponedVersionNormalized ?: return true
        val normalizedAvailable = SemVerComparator.normalizeVersionTag(availableVersionTag)
        return normalizedAvailable != postponed
    }

    fun currentPostponedVersion(): String? = postponedVersionNormalized
}

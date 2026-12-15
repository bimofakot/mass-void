package com.massvoid.massbim.ui.model

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoDelete
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.FolderSpecial
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.RestoreFromTrash
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.ui.graphics.vector.ImageVector

enum class ModuleArea {
    EXPLORE,
    TRASH,
}

data class UpcomingModuleSpec(
    val id: String,
    val title: String,
    val summary: String,
    val details: String,
    val targetVersion: String,
    val area: ModuleArea,
    val icon: ImageVector,
)

object RoadmapCatalog {
    val exploreModules: List<UpcomingModuleSpec> = listOf(
        UpcomingModuleSpec(
            id = "junk_cache_scanner",
            title = "Pemindai Cache & File Sampah Aman",
            summary = "Scan folder sementara, log aplikasi, dan residu thumbnail tanpa menyentuh data penting.",
            details = "Menggunakan aturan kurasi terbuka dan pengukuran blok fisik nyata (DiskBlockStat) untuk memastikan byte yang ditampilkan sesuai dengan ruang yang benar-benar kembali.",
            targetVersion = "v0.2.0",
            area = ModuleArea.EXPLORE,
            icon = Icons.Outlined.CleaningServices,
        ),
        UpcomingModuleSpec(
            id = "smart_duplicate_finder",
            title = "Deteksi File Duplikat Cerdas",
            summary = "Temukan file kembar identik dengan sparseHash48k cepat lalu verifikasi penuh SHA-256.",
            details = "Menggunakan FileHashCacheEntity di Room 3 dengan indeks komposit (fileSize, sparseHash48k) sehingga pemindaian ulang berlangsung instan tanpa membaca ulang file yang tidak berubah.",
            targetVersion = "v0.3.0",
            area = ModuleArea.EXPLORE,
            icon = Icons.Outlined.ContentCopy,
        ),
        UpcomingModuleSpec(
            id = "similar_media_audit",
            title = "Audit Foto Serupa & Media",
            summary = "Identifikasi foto buram atau beruntun memakai dHash64 dengan pelindung Motion/HDR.",
            details = "Menjaga foto Live/Motion dan HDR agar tidak terdeteksi keliru, serta membiarkan pengguna meninjau berdampingan sebelum dipindahkan ke Trash.",
            targetVersion = "v0.4.0",
            area = ModuleArea.EXPLORE,
            icon = Icons.Outlined.PhotoLibrary,
        ),
        UpcomingModuleSpec(
            id = "large_files_apk_empty",
            title = "File Besar, APK Sisa, & Folder Kosong",
            summary = "Kelompokkan file berukuran besar, installer APK lama, dan direktori kosong bertingkat.",
            details = "Menampilkan jalur folder secara transparan dan memperhitungkan Whitelist agar folder bawaan aplikasi atau dokumen kerja tidak ikut terhapus.",
            targetVersion = "v0.5.0",
            area = ModuleArea.EXPLORE,
            icon = Icons.Outlined.FolderSpecial,
        ),
        UpcomingModuleSpec(
            id = "whitelist_saf_guard",
            title = "Whitelist & Proteksi SAF",
            summary = "Lindungi folder penting melalui Storage Access Framework dan WhitelistEntity.",
            details = "Setiap direktori atau file yang masuk Whitelist akan dikecualikan permanen dari seluruh mesin Scan dan rekomendasi pembersihan.",
            targetVersion = "v0.6.0",
            area = ModuleArea.EXPLORE,
            icon = Icons.Outlined.Security,
        ),
        UpcomingModuleSpec(
            id = "shizuku_bridge",
            title = "Mode Shizuku Opsional (Non-Root)",
            summary = "Akses pembersihan cache internal lintas aplikasi via Shizuku bila diaktifkan pengguna.",
            details = "100% opsional tanpa memaksa root. Tetap menghormati izin eksplisit dari Shizuku Manager.",
            targetVersion = "v0.7.0",
            area = ModuleArea.EXPLORE,
            icon = Icons.Outlined.Terminal,
        ),
        UpcomingModuleSpec(
            id = "glance_widget_scheduler",
            title = "Widget Glance & Jadwal Audit",
            summary = "Pantau ruang bebas langsung dari layar utama dan jadwalkan pengingat ringan via WorkManager.",
            details = "Menggunakan Jetpack Glance 1.2.0 dan WorkManager hemat baterai tanpa layanan latar belakang agresif.",
            targetVersion = "v0.8.0",
            area = ModuleArea.EXPLORE,
            icon = Icons.Outlined.Schedule,
        ),
        UpcomingModuleSpec(
            id = "offline_bug_draft",
            title = "Draft Laporan Bug Offline",
            summary = "Simpan laporan bug & info teknis perangkat lokal dengan BugDraftEntity sebelum dikirim.",
            details = "Dirancang agar pengguna bisa melampirkan detail teknis secara jujur tanpa telemetri otomatis di latar belakang.",
            targetVersion = "v0.9.0",
            area = ModuleArea.EXPLORE,
            icon = Icons.Outlined.BugReport,
        ),
    )

    val trashModules: List<UpcomingModuleSpec> = listOf(
        UpcomingModuleSpec(
            id = "void_trash_restore",
            title = "Karantina Lokal & Restore 1-Ketuk",
            summary = "File yang dihapus dipindahkan ke .massvoid_trash lebih dulu dengan masa tunggu aman.",
            details = "Didukung VoidTrashEntity di database Room 3 (WAL) yang mencatat originalPath, ukuran blok fisik, dan jadwal kedaluwarsa sehingga file bisa di-Restore kapan saja sebelum dihapus permanen.",
            targetVersion = "v0.2.0",
            area = ModuleArea.TRASH,
            icon = Icons.Outlined.RestoreFromTrash,
        ),
        UpcomingModuleSpec(
            id = "void_trash_auto_purge",
            title = "Pembersihan Otomatis Trash Kedaluwarsa",
            summary = "Hapus permanen item Trash yang melewati batas hari secara terjadwal dan terverifikasi.",
            details = "Setiap penghapusan permanen memakai FileSafeguards untuk memverifikasi hasil Boolean dan mencatat penghematan nyata ke CleanupHistoryEntity.",
            targetVersion = "v0.3.0",
            area = ModuleArea.TRASH,
            icon = Icons.Outlined.AutoDelete,
        ),
    )
}

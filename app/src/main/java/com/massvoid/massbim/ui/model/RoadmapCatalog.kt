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
            title = "Pemindai Sampah Aman & Messenger",
            summary = "Scan residu .thumbnails/.tmp/.nomedia dan media WhatsApp/Telegram dengan zona aman vs tinjau dulu.",
            details = "Memisahkan Zona Aman dan Zona Tinjau Dulu serta melindungi folder Sent/ agar dokumen terkirim tidak terhapus keliru.",
            targetVersion = "v0.4.0",
            area = ModuleArea.EXPLORE,
            icon = Icons.Outlined.CleaningServices,
        ),
        UpcomingModuleSpec(
            id = "smart_duplicate_finder",
            title = "Deteksi Duplikat & Foto Serupa (dHash64)",
            summary = "3-Stage Progressive Hashing, deteksi foto mirip/buram dHash64, Smart APK, dan CorpseFinder.",
            details = "Memanfaatkan FileHashCacheEntity di Room 3 dengan indeks komposit agar pemindaian ulang instan tanpa membaca ulang file identik.",
            targetVersion = "v0.5.0",
            area = ModuleArea.EXPLORE,
            icon = Icons.Outlined.ContentCopy,
        ),
        UpcomingModuleSpec(
            id = "swipe_media_squeezer",
            title = "Swipe Declutter & Media Squeezer",
            summary = "Tinjau foto cepat dengan gestur usap serta kompresi media yang menjaga EXIF, Motion Photo, dan Ultra HDR.",
            details = "Menjaga foto penting dan HDR Gainmap tetap utuh sebelum dipindahkan ke Hybrid Safe Trash.",
            targetVersion = "v0.7.0",
            area = ModuleArea.EXPLORE,
            icon = Icons.Outlined.PhotoLibrary,
        ),
        UpcomingModuleSpec(
            id = "app_cache_cleaner",
            title = "Dual-Mode App Cache Cleaner",
            summary = "Pembersih cache aplikasi non-root lewat StorageStatsManager, Info Aplikasi, atau Shizuku opsional.",
            details = "Mematuhi aturan akses sistem Android tanpa memaksa root dan mendukung mode Info Aplikasi universal.",
            targetVersion = "v0.8.0",
            area = ModuleArea.EXPLORE,
            icon = Icons.Outlined.Terminal,
        ),
        UpcomingModuleSpec(
            id = "glance_widget_scheduler",
            title = "Widget Glance & Jadwal Audit",
            summary = "Pantau ruang bebas dari layar utama (Jetpack Glance) dan pengingat ringan via WorkManager.",
            details = "Didesain hemat baterai tanpa layanan latar belakang agresif.",
            targetVersion = "v0.9.0",
            area = ModuleArea.EXPLORE,
            icon = Icons.Outlined.Schedule,
        ),
        UpcomingModuleSpec(
            id = "offline_bug_draft",
            title = "Auto-Update & Laporan Bug Terstruktur",
            summary = "Cek rilis GitHub terverifikasi SHA-256 dan kirim laporan bug dengan diagnostik lokal transparan.",
            details = "Menggunakan BugDraftEntity untuk menyusun info teknis bebas pelacak sebelum dikirim atas persetujuan pengguna.",
            targetVersion = "v1.0.0",
            area = ModuleArea.EXPLORE,
            icon = Icons.Outlined.BugReport,
        ),
    )

    val trashModules: List<UpcomingModuleSpec> = listOf(
        UpcomingModuleSpec(
            id = "void_trash_restore",
            title = "Hybrid Safe Trash & Restore 1-Ketuk",
            summary = "Karantina MediaStore.createTrashRequest() dan .massvoid_trash/ dengan manifest pemulihan.",
            details = "Didukung VoidTrashEntity di database Room 3 (WAL) dan .trash_manifest.json untuk pemulihan aman sebelum dihapus permanen.",
            targetVersion = "v0.6.0",
            area = ModuleArea.TRASH,
            icon = Icons.Outlined.RestoreFromTrash,
        ),
        UpcomingModuleSpec(
            id = "void_trash_auto_purge",
            title = "Pembersihan Otomatis Trash Kedaluwarsa",
            summary = "Auto-purge terjadwal via WorkManager untuk item Trash yang melewati batas hari aman.",
            details = "Setiap penghapusan permanen memakai FileSafeguards untuk memverifikasi hasil Boolean dan mencatat penghematan nyata ke CleanupHistoryEntity.",
            targetVersion = "v0.6.0",
            area = ModuleArea.TRASH,
            icon = Icons.Outlined.AutoDelete,
        ),
    )
}

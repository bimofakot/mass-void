# Peta Jalan Pengembangan Mass Void (Roadmap)

Proyek ini dikembangkan secara bertahap dan jujur tanpa fitur palsu. Setiap rilis berfokus pada satu kelompok kemampuan yang teruji penuh sebelum naik versi.

- [x] **v0.1.0 — Fondasi Arsitektur, Desain, & Audit Kapasitas**
  - Sistem desain *Tactile Clean Utility* (Material 3, Plus Jakarta Sans, Inter, JetBrains Mono `tnum`).
  - Fondasi database `androidx.room3` (`WAL` mode) dengan 5 entitas inti (`VoidTrashEntity`, `FileHashCacheEntity`, `WhitelistEntity`, `CleanupHistoryEntity`, `BugDraftEntity`).
  - Pembungkus keamanan berkas `FileSafeguards` dan formatter SI desimal `id-ID` / `Locale.ROOT`.
  - Onboarding jujur, izin penyimpanan *Just-in-Time* non-blocking, navigasi 4 tab adaptif (Navigation 3 + `NavigationSuiteScaffold`), pengukur kapasitas nyata (`StorageStatsManager` / `StatFs` + `DiskBlockStat`), serta penggantian 4 ikon adaptif.
- [x] **v0.2.0 — Manajemen Whitelist, Proteksi SAF, & Backup Pengaturan JSON**
  - Pengelolaan folder **Whitelist** (`WhitelistEntity` Room 3 WAL) lewat *Storage Access Framework* (`OpenDocumentTree`) serta *fallback* **Pemilih Folder Internal** untuk custom ROM yang di-debloat.
  - Resolusi URI SAF (`SafUriResolver`) dan pencocok batas pemisah folder (`WhitelistMatcher`) agar tidak terjadi *prefix match* palsu.
  - Ekspor & Impor pengaturan + daftar Whitelist ke berkas `.json` (`MassVoidBackupPayload`, `SettingsBackupManager`) dengan validasi `appId` dan `schemaVersion`.
- [ ] **v0.3.0 — Pemindai Cache Aman & Void Trash**
  - Mesin *Scan* folder sementara, file log, dan residu yang aman dibersihkan.
  - Karantina lokal `.massvoid_trash` dan alur **Restore** 1-ketuk berbasis `VoidTrashEntity`.
- [ ] **v0.4.0 — Deteksi File Duplikat Cerdas & Auto-Purge Trash**
  - Hashing bertingkat (`sparseHash48k` + verifikasi penuh `SHA-256`) memanfaatkan `FileHashCacheEntity`.
  - Pembersihan otomatis item Trash yang kedaluwarsa.
- [ ] **v0.5.0 — Audit Media & Foto Serupa (`dHash64`)**
  - Pengelompokan foto mirip berbasis *perceptual hash* (`dHash64`) dengan pelindung Motion Photo & HDR.
- [ ] **v0.6.0 — Audit File Besar, APK Sisa, & Folder Kosong**
  - Penelusuran file berukuran besar, berkas APK installer usang, dan direktori kosong bertingkat.
- [ ] **v0.7.0 — Mode Shizuku Opsional (Non-Root)**
  - Pembersihan cache aplikasi lintas paket melalui integrasi Shizuku (`dev.rikka.shizuku:api`) bila diizinkan pengguna.
- [ ] **v0.8.0 — Widget Glance & Penjadwalan WorkManager**
  - Widget ringkasan kapasitas layar utama (`androidx.glance`) dan pengingat audit ringan via `WorkManager`.
- [ ] **v0.9.0 — Draft Laporan Bug Offline & Diagnostik Lokal**
  - Penyusunan laporan bug terstruktur memakai `BugDraftEntity` dan lampiran informasi perangkat bebas pelacak.
- [ ] **v1.0.0 — Rilis Stabil Penuh**
  - Audit menyeluruh aksesibilitas TalkBack, performa pada jutaan file, verifikasi reproduksibilitas build, dan dukungan bahasa lengkap.

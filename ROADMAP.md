# Peta Jalan Pengembangan Mass Void (Roadmap)

Proyek ini dikembangkan bertahap dengan prinsip 100% jujur tanpa fitur palsu. Setiap rilis berfokus pada satu kemampuan inti yang teruji penuh sebelum naik versi.

---

### Fase 1: Pondasi & Proteksi Data

- [x] **v0.1.0 — Fondasi Arsitektur & Audit Kapasitas**
  - Sistem desain *Tactile Clean Utility* (Material 3, Jakarta Sans, Inter, JetBrains Mono `tnum`).
  - Database `androidx.room3` (`WAL`) dengan 5 entitas inti, `FileSafeguards`, & formatter `id-ID` / `Locale.ROOT`.
  - Onboarding jujur, izin penyimpanan *Just-in-Time*, navigasi 4 tab adaptif, & audit kapasitas nyata *(4 ikon adaptif dihapus pada `v0.9.4`)*.

- [x] **v0.2.0 — Manajemen Whitelist**
  - Whitelist folder via SAF (`OpenDocumentTree`) serta *fallback* pemilih folder internal (custom ROM debloat).
  - Resolusi URI (`SafUriResolver`) & pencocok path (`WhitelistMatcher`) anti-*prefix match* palsu.
  - ~~Ekspor & Impor pengaturan + Whitelist ke `.json` (`SettingsBackupManager`).~~ *(Dihapus pada `v0.9.4`; gunakan Android Auto Backup OS.)*

---

### Fase 2: Mesin Pemindai Lintas-OEM

- [x] **v0.3.0 — Mesin Penjelajah & Peta Ruang Interaktif**
  - Penjelajah non-rekursif `ArrayDeque` (kedalaman maks 64, anti-*symlink loop*, skip profil terkunci, blok disk `Os.stat`).
  - Pengunci `ScanMutex`, *adaptive thermal throttling* (`PowerManager`), & `ScanForegroundService` dengan ETA (*EMA*).
  - Deteksi **MicroSD / USB OTG**, tips penghemat baterai OEM, & **Peta Ruang Interaktif (*Treemap*)**.

- [x] **v0.4.0 — Pemindai Sampah Aman & *Messenger Cleaner***
  - Pemisahan tegas **Zona Aman** (otomatis tercentang) dan **Zona Tinjau Dulu** (tidak tercentang).
  - Pemindai `.thumbnails`, file temp (masa tenggang 10 menit), `0 Byte`, folder kosong, `.trashed-*`, `.nomedia`, & *Large/Old Files*.
  - ***Messenger Cleaner***: **WA Pribadi**, **WA Business**, & **Telegram** (lindungi `Sent/`, *Voice Notes*, *Stickers*, `.Statuses`, `msgstore-*.crypt*`).
  - Gestur *Long-Press* multi-select, pratinjau in-app aman (`onDispose`), *Pull-to-Refresh*, & filter real-time.

- [x] **v0.4.1 — *In-App Auto-Update* Aman**
  - Cek `releases/latest` GitHub via ETag (`If-None-Match`) dan penyimpanan cache di DataStore.
  - Verifikasi `SHA256SUMS.txt` & sertifikat *signing key* sebelum instalasi, unduhan aman ke `cacheDir/updates/` (`FileProvider`), & cek manual di Pengaturan.

- [x] **v0.5.0 — *Progressive Hashing*, Duplikat, & *CorpseFinder***
  - *3-Stage Progressive Hashing* (`sparseHash48k` $\rightarrow$ *Full SHA-256*) terhubung ke `FileHashCacheEntity`.
  - *Exact Duplicate* (lindungi `DCIM/Camera`) & *Similar/Blurry Photo* (`dHash64` hemat memori).
  - *Smart APK Manager* (deteksi `QUERY_ALL_PACKAGES`), *Cross-Brand Screenshot*, & *CorpseFinder* (+ opsional Shizuku `13.1.5`).

---

### Fase 3: Penghapusan Aman & Alat Utilitas

- [x] **v0.6.0 — *Hybrid Safe Trash* & *Disaster Recovery*** *(+ patch `v0.6.1–v0.6.2`)*
  - Dialog konfirmasi transparan + pilihan *Pindah ke Trash* atau *Hapus Permanen*.
  - Tier 1 Media Android 11+ (`MediaStore.createTrashRequest()` batching) & Tier 2 Non-Media/SD (`.massvoid_trash/` UUID + `.nomedia` + `PENDING_TRASH`).
  - Jurnal atomik `.trash_manifest.json`, tab **Trash** (*Restore*, *WorkManager auto-purge* 7/14/30 hari), `MediaScannerConnection`, & pengamanan status *MediaStore* (`v0.6.1`).
  - Integrasi awal `android-core:v0.1.0` (`CrashRecoveryManager`), pemisahan workflow `ci.yml` & `release.yml`, serta migrasi `applicationId` & package ke `com.massbim.massvoid` (`v0.6.2`).

- [x] **v0.7.0 — *Swipe Declutter*, *Media Squeezer*, & *AppControl***
  - *Swipe Declutter ("Swiper")* dengan tumpukan kartu gestur geser kanan/kiri, Undo bertumpuk, filter sumber/urutan, perlindungan folder Whitelist, tata letak adaptif, & eksekusi antrean lewat *Hybrid Safe Trash*.
  - *Media Squeezer* (kompresor foto dengan proteksi EXIF/GPS, penguncian otomatis *Motion Photos*, preservasi *Ultra HDR Gainmap* API 34+, preset kualitas, & cadangan opsional ke *Safe Trash*).
  - *AppControl & APK Extractor* (ekstrak Single `.apk` & Split APK `.apks` ZIP ke `Download/MassVoid_APKs/`, berbagi via `FileProvider`, & *Unused Apps Detector* berbasis *Usage Access* *Just-in-Time*).

- [x] **v0.8.0 — *Dual-Mode App Cache Cleaner* (Non-Root)** *(+ patch `v0.8.1`)*
  - Pembacaan cache asli via `StorageStatsManager` (`PACKAGE_USAGE_STATS`).
  - Mode Universal (*Info Aplikasi* + kartu panduan) & Mode Batch (`AccessibilityService` *Dual-Locale Matcher* + ID OEM + *auto-stop* 15 detik).
  - Panduan *Restricted Settings* (Android 13+), fallback *Advanced Protection Mode* (Android 17), opsi **Shizuku**, & helper `suspendRunCatching` (`v0.8.1`).

---

### Fase 4: Ekosistem Android, Integrasi Core & Perapihan

- [x] **v0.9.0 — Widget Glance, *Shortcuts*, & Status Sistem** *(+ patch `v0.9.1–v0.9.2`)*
  - Home Screen Widget **Jetpack Glance `1.2.0`** responsif (`SizeMode.Responsive`, murni vektor/teks patuh batas memori Android 17).
  - *App Shortcuts* launcher dinamis (langsung menargetkan `MainActivity` sejak `v0.9.4`), pengingat ringan `WorkManager` (`7 / 14 hari` opsional), & halaman **Status Sistem & Izin**.
  - Perbaikan pembaruan UI/Switch tertahan pada *Navigation 3* dengan memindahkan koleksi `StateFlow` ke dalam cakupan `NavEntry` (`v0.9.1`).
  - Optimasi *motion* & performa UI (`MotionScheme.standard()`, *drag* kartu *Swipe Declutter* fase *layer*, shimmer & progres fase *draw*, hapus *alpha layer* treemap berlebih, & thumbnail daftar tanpa *crossfade*) (`v0.9.2`).

- [x] **v0.9.3–v0.9.7 — Hardening CI, Laporan Bug Online & Polish UI**
  - Upgrade `android-core:v0.5.1` (`:core-common`, `:core-network`, `:core-ui`, `:core-update`), hardening `release.yml` (JDK 21 runner, Job Summary kustom, `SHA-256` & `versionTag` prefix `v`), serta pengecualian Dependabot (`v0.9.3`).
  - Pembersihan warning Kotlin/Compose, penghapusan fitur Backup JSON manual, Ganti Ikon Aplikasi, & `MinSdkUnsupportedScreen` (`v0.9.4`).
  - Migrasi `UpdateAvailableSheet` (`:core-ui`) dan fitur **Kirim Laporan Bug** online ke `report.massbim.my.id` (`BugReportSheet` + fallback email + log `CrashRecoveryManager`) (`v0.9.5`).
  - Perampingan onboarding & Beranda, perbaikan *double padding* `WindowInsets.safeDrawing` (`v0.9.6`).
  - Ekstraksi string UI ke `strings.xml`, pelonggaran `maxLines = 1` / `heightIn(min = 48.dp)`, & tata letak adaptif `sw >= 600dp` (`v0.9.7`).

---

### Fase 5: Stabilisasi Audit Sapu Jagat & Rilis Stabil

- [x] **v0.9.8 — Keamanan File, Kompresi & Messenger**
  - `MediaSqueezerEngine.kt`: samakan ekstensi & format `.png` (cegah JPEG korup/hilang transparansi), cek izin/`MediaStore` saat `backupOriginalToTrash = false`, tolak fallback lintas-volume ke internal, lempar ulang `CancellationException`, lewati dot-file & bersihkan `squeezer_tmp`.
  - `FileSafeguards.kt`: cegah *symbolic link* traversal pada `safeDeleteRecursively` & `moveDirectoryCrossPartition`.
  - `PhotoMetadataProtector.kt`: perbaiki rasio Gainmap Ultra HDR pada foto rotasi 90°/270°.
  - `MessengerCleanerAnalyzer.kt`: jangan centang default media pribadi non-cache & perbaiki pencocokan folder `.contains("files")`.

- [x] **v0.9.9 — Keamanan Sampah, Journal, SAF & Auto-Purge**
  - `HybridTrashEngine.kt` & `TrashPurgeWorker.kt`: tangani batas auto-purge `MEDIASTORE` Android 11+, perbarui widget setelah purge, bedakan error permanen vs *retry*, rollback fisik + hapus `PENDING_TRASH` jika update DB gagal, & perbaiki fallback lintas-volume.
  - `TrashManifestJournalManager.kt` & `HybridTrashEngine.kt`: validasi *path traversal* `.trash_manifest.json` & perbaiki `inspectDisasterRecoveryCandidate` (hapus blokir `existingCount > 0`, filter kedaluwarsa, cek eksistensi URI).
  - `SafUriResolver.kt`: normalisasi `canonicalPath` & dukung provider selain `externalstorage`.

- [x] **v0.9.10 — Kontrol Scan, Mutex, FGS, Update & Storage**
  - Kontrol Batal/`BackHandler`, reset `scanMutex`, `NonCancellable`, `stopSelf()` + `onTimeout()` `ScanForegroundService`.
  - Jangan timpa `_exploreUiState` ke `Scanning` sebelum kunci mutex didapat (`MainViewModel` & `V07ToolsDelegate`).
  - Perbaikan update HTTP 304 lokal (`AppUpdateCoordinator`), cegah re-trigger `LaunchedEffect(verifiedApkFile)` saat rotasi (`AppUpdateDialog`), & cek `savedInstanceState == null` untuk shortcut (`MainActivity`).
  - Filter akurat `StorageVolumeDetector`, formatter SI konsisten, & `try-catch ActivityNotFoundException`.

- [x] **v0.9.11 — Izin, Anti-Blokir Bank, Shizuku, Worker & Pengaturan**
  - `disableSelf()` otomatis Aksesibilitas, deep-link OEM + *rationale*, 4-state Shizuku + `<queries>`, `Dynamic Color` API-aware, & bagian *Tentang* standar.
  - `AuditReminderWorker`: cek `daysSince < intervalDays` & jangan reset *initial delay* `UPDATE` tiap *cold start*.
  - Cache Cleaner: cegah *refresh* bertumpuk (`LifecycleResumeEffect`), 2× *back* aksesibilitas, pisahkan `AlreadyClearedOrDisabled`, cek live Shizuku, perbaiki `onGuidedFinish`, & hapus hardcode `/storage/emulated/0`.
  - Kecualikan `datastore/massvoid_preferences.preferences_pb` dari `backup_rules.xml` & `data_extraction_rules.xml`.
  - `BugReportSheet` (`.imePadding()` + `verticalScroll`) & fallback `POST_NOTIFICATIONS` permanen di `SystemStatusInspector`.

- [x] **v0.9.12 — Performa Scan, ETA Jujur, SAF & App/APK**
  - Kurangi syscall walker, cegah scan ganda `ALL`, batch Room, ETA jujur, persistensi SAF SD Card, & perketat `CorpseFinderAnalyzer`.
  - `AppControlAnalyzer` & `CacheStatsReader`: gunakan `appInfo.storageUuid` & batasi konkurensi IPC.
  - `ApkExtractor`: beri ekstensi `.apks` hanya jika >1 split benar-benar terbaca.
  - `SimilarPhotoFinder` (simpan sharpness di cache + `ensureActive()` + *prune* DB), `SwipeDeclutterScanner` (potong sebelum decode), & pindahkan I/O shortcut/`resolveDisplayName` ke `Dispatchers.IO`.

- [x] **v0.9.13 — Navigasi, Kontras WCAG, Bahasa, State & Polish**
  - Perapihan 4 navbar + badge Sampah, alur 2 tahap (*1. Pilih & Pindai → 2. Tinjau & Bersihkan*), pengelompokan alat Jelajah, & Kamus Bahasa Kanonik (`strings.xml`).
  - Naikkan kontras `LightSecondary` (`Color.kt`) & `brand_secondary` (`colors.xml`) ke `#046C4E` serta simpan state dialog/menu/pilihan dengan `rememberSaveable`.
  - `SafeMediaPreviewBottomSheet`: `prepareAsync()`, `AudioFocusRequest`, `OnErrorListener`, & jeda saat `ON_STOP`.
  - `.heightIn(min = 48.dp)`, touch target widget, fokus TalkBack tab, `tnum` pada badge & subtitle hasil, serta filter symlink + `BackHandler` di `InAppFolderPickerSheet` & `WhitelistScreen`.

- [ ] **v0.9.14 — Test Suite, Dead Code & Uji Perangkat Fisik
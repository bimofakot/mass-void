# Changelog

Semua perubahan penting pada **Mass Void** dicatat dalam berkas ini mengikuti format [Keep a Changelog](https://keepachangelog.com/id-ID/1.1.0/) dan [Semantic Versioning](https://semver.org/).

## [0.9.13] - 2026-12-25

### Changed & Polished
- **Kontras WCAG AA Tema Terang (`Color.kt`, `colors.xml`):**
  - Menaikkan kontras `LightSecondary` dan `brand_secondary` dari `#10B981` menjadi `#046C4E` agar teks, badge, dan ikon sekunder di tema terang memenuhi standar WCAG AA (≥ 5,2:1 di atas `LightSurfaceContainer` dan ≥ 6,4:1 dengan teks putih).
- **Navigasi 4 Tab, Badge Sampah, & Alur 2 Tahap (`MassVoidNavigation.kt`, `ExploreScreen.kt`, `ExploreResultsView.kt`):**
  - Memendekkan label tab `nav_explore` menjadi **Jelajah**, menyetel warna ikon/teks tak terpilih secara konsisten pada `NavigationBar` dan `NavigationRail` (`sw >= 600dp`), menghapus duplikasi `contentDescription` pada ikon tab, serta menambahkan badge jumlah item **Sampah** (`99+` dengan `tnum` dan deskripsi TalkBack).
  - Mengelompokkan 13 alat Jelajah ke dalam 3 grup semantik (*Pembersihan Cepat*, *Media & Berkas*, *Aplikasi & Residu*), menonjolkan kartu pindai gabungan cepat di bagian atas, menghapus pengulangan badge `"Aktif"` pada setiap kartu, dan menambahkan indikator visual alur 2 tahap (**1. Pilih & Pindai → 2. Tinjau & Bersihkan**) tanpa mengubah struktur route maupun layout adaptif 2 kolom.
- **Ketahanan State, Keamanan Pratinjau Audio, & Pemilih Folder (`HomeScreen.kt`, `TrashScreen.kt`, `CleanupConfirmDialog.kt`, `ExploreResultsView.kt`, `AppControlView.kt`, `SwipeDeclutterView.kt`, `CacheCleanerView.kt`, `WhitelistScreen.kt`, `SafeMediaPreviewBottomSheet.kt`, `InAppFolderPickerSheet.kt`):**
  - Mengonversi state UI/dialog sementara (`showTechDetail`, `showTechInfo`, `selectedIds` Sampah dengan `Saver`, `selectedMode`, `showSortMenu` pada layar hasil/alat, serta `showInternalFolderPicker`) ke `rememberSaveable` dan menambahkan `BackHandler` di `WhitelistScreen` serta navigasi naik folder di `InAppFolderPickerSheet`.
  - Memperbarui `VoiceNoteAudioPreviewCard` di `SafeMediaPreviewBottomSheet` agar memakai `prepareAsync()`, `AudioFocusRequest`, `OnErrorListener`, jeda otomatis saat `Lifecycle.Event.ON_STOP`, serta penjagaan `disposed`.
  - Menyaring *symbolic link* (`Files.isSymbolicLink`) saat menelusuri subfolder di `InAppFolderPickerSheet`.
- **Target Sentuh, Font Scaling, Widget, & Kamus Bahasa Kanonik (`ModulePreviewBottomSheet.kt`, `HomeAuditComponents.kt`, `AppUpdateDialog.kt`, `MassVoidStorageWidget.kt`, `strings.xml`):**
  - Mengganti `.height(48.dp)` tetap menjadi `.heightIn(min = 48.dp)` agar aman saat skala font sistem diperbesar, serta membungkus tombol muat ulang widget dalam area sentuh `48.dp` dan memperbesar tinggi tombol aksi cepat pada mode diperluas.
  - Menyelaraskan istilah Bahasa Indonesia di `strings.xml` (`Geser & Pilah Foto`, `Kompres Foto`, `APK Tunggal`/`APK Terpisah`, `Akses Penggunaan`, `Pemindai Sisa Aplikasi`, `Pembersih Cache Aplikasi`, `Setelan Terbatas`, `Mode Perlindungan Lanjutan`, `Warna Dinamis`), menyeragamkan sapaan menjadi `kamu`, dan menambahkan string baru untuk badge Sampah serta alur 2 tahap Jelajah.

## [0.9.12] - 2026-12-25

### Changed & Fixed
- **Performa Walker, Pemindaian Tunggal Mode `ALL`, Batch Room, ETA Jujur, SAF, & CorpseFinder (`NonRecursiveFileWalker.kt`, `DiskBlockStat.kt`, `SafeJunkScanner.kt`, `MessengerCleanerAnalyzer.kt`, `FileHashCacheDao.kt`, `ProgressiveFileHasher.kt`, `ScanProgressState.kt`, `SpaceScanCoordinator.kt`, `SafUriResolver.kt`, `StorageVolumeDetector.kt`, `MainViewModel.kt`, `CorpseFinderAnalyzer.kt`):**
  - Mengurangi syscall berlebih pada `NonRecursiveFileWalker` dan `DiskBlockStat` dengan satu panggilan `Os.lstat`/`Os.stat` terpadu, cache `canonicalPath` di `WalkFrame`, komposisi path anak tanpa `canonicalPath` ulang untuk file reguler non-symlink, serta menghapus `canRead()` redundan.
  - Menghilangkan pemindaian ganda pada mode `ALL` melalui `MessengerCleanerAnalyzer.SinglePassCollector` dalam satu lintasan `traverseVolume`.
  - Menambahkan operasi batch (`upsertAll`, `getAllCanonicalPaths`, `deleteByPaths`) di `FileHashCacheDao` tanpa mengubah skema Room dan memigrasikan `ProgressiveFileHasher` ke *batch upsert*.
  - Memperketat `EmaEtaCalculator` agar tidak menampilkan estimasi palsu di awal, saat kecepatan tidak stabil, saat melewati batas ukuran estimasi, atau saat memindai subfolder SAF (`overrideRoot != null`).
  - Memusatkan persistensi izin SAF di `SafUriResolver` (`takePersistablePermission` & `hasPersistedPermissionForVolume`) dan memakainya di `StorageVolumeDetector` serta `MainViewModel`.
  - Memperketat `CorpseFinderAnalyzer`: menghentikan pemindaian secara jujur saat kueri paket dibatasi OEM (`isQueryRestricted`), memperluas daftar pengecualian folder standar/OEM, mewajibkan format nama paket di `Android/media|data|obb`, dan melewati folder kosong 0 byte.
- **AppControl, CacheStatsReader, & ApkExtractor (`AppControlAnalyzer.kt`, `CacheStatsReader.kt`, `ApkExtractor.kt`):**
  - Menggunakan `appInfo.storageUuid` secara tepat pada `StorageStatsManager.queryStatsForPackage` dan membatasi konkurensi IPC dengan `Semaphore(3)` agar terhindar dari throttle/ANR sistem.
  - Menentukan ekstensi `.apks` hanya jika > 1 APK (base + minimal 1 split APK unik yang benar-benar terbaca & berukuran > 0 byte); bila hanya 1 base APK terbaca, tetap memakai `.apk` dan MIME APK tunggal.
- **SimilarPhotoFinder, SwipeDeclutterScanner, & `Dispatchers.IO` (`SimilarPhotoFinder.kt`, `SwipeDeclutterScanner.kt`, `BugReportViewModel.kt`, `MassVoidApp.kt`):**
  - Menyimpan skor *sharpness* dalam cache memori terbatas di `SimilarPhotoFinder`, melakukan *batch upsert*, menambahkan `ensureActive()` pada loop pengelompokan berat, serta memangkas entri `file_hash_cache` di bawah root pindai yang filenya sudah hilang.
  - Menyaring, mengurutkan, dan memotong kandidat hingga `MAX_DECK_ITEMS` sebelum memproses decode dimensi bitmap di `SwipeDeclutterScanner`.
  - Memindahkan sinkronisasi dynamic shortcut saat *cold start* (`MassVoidApp.onCreate`) dan kueri `resolveDisplayName` (`BugReportViewModel`) ke `Dispatchers.IO`.
- **Kompatibilitas Unit Test Windows (`WhitelistMatcher.kt`):**
  - Mengganti seluruh penggunaan `File.separator` dan `File.separatorChar` menjadi `"/"` dan `'/'` agar normalisasi dan pencocokan path selalu konsisten lintas Linux maupun Windows.

## [0.9.11] - 2026-12-24

### Changed & Fixed
- **Izin, Proteksi Anti-Blokir Bank, Shizuku, & Cache Cleaner (`ShizukuBridge.kt`, `AndroidManifest.xml`, `StoragePermissionLauncher.kt`, `CacheCleanerAccessibilityService.kt`, `BatchCacheCleanCoordinator.kt`, `CacheCleanerView.kt`, `CacheCleanerCards.kt`, `V08CacheCleanerDelegate.kt`, `MainViewModel.kt`):**
  - Menambahkan 4 status koneksi `ShizukuConnectionState` (`NOT_INSTALLED`, `NOT_RUNNING`, `NEEDS_PERMISSION`, `READY`), `<queries>` untuk paket `moe.shizuku.privileged.api`, pelindung `isPreV11()`, pembungkus aman `runShizukuSafely` terhadap `IllegalStateException`/`SecurityException`/`UnsupportedOperationException`, dan memusatkan alur sambung via `ShizukuBridge.initiateConnection(context)` di `Dispatchers.IO`.
  - Menambahkan dialog penjelasan ramah pengguna (`PermissionPermanentDenialDialog`) beserta *fallback* ke pengaturan sistem saat izin penyimpanan/notifikasi ditolak permanen.
  - Memanggil `disableSelf()` otomatis di `CacheCleanerAccessibilityService` saat sesi batch selesai atau terputus (`onInterrupt()`), serta menambahkan edukasi anti-blokir perbankan/e-wallet dan aksi langsung `DISABLE_ACCESSIBILITY` di Status Sistem.
  - Mencegah *refresh* bertumpuk pada `LifecycleResumeEffect` di `CacheCleanerView` (`rememberUpdatedState` + guard `isBatchRunning`), menambahkan *2× back* bila baris penyimpanan sempat diketuk, memisahkan status `ALREADY_CLEAR` tanpa memalsukan angka `0L` saat statistik null, melakukan pengecekan live Shizuku sebelum batch, memperbaiki `onGuidedFinish()` dengan pengukuran ulang langsung + guard ketuk ganda, serta menghapus hardcode `/storage/emulated/0` dengan provider root penyimpanan aman.
- **Worker Pengingat & Pembersihan Sampah (`AuditReminderWorker.kt`, `TrashPurgeWorker.kt`, `MainViewModel.kt`, `WidgetShortcutAndReminderTest.kt`):**
  - Memperbaiki `AuditReminderEvaluator.evaluate` agar hanya memicu notifikasi bila `daysSince == null || daysSince >= intervalDays`, serta menambahkan `preserveExistingSchedule` (`ExistingPeriodicWorkPolicy.KEEP` saat *cold start* / interval tidak berubah vs `UPDATE` saat berubah) agar *initial delay* WorkManager tidak ter-reset setiap kali aplikasi dibuka.
  - Menambahkan pemeriksaan `isStopped`, kendala `setRequiresBatteryNotLow(true)`, batas waktu kueri `isReminderEnqueued` (3 detik + penanganan `InterruptedException`), serta *guard* `IllegalStateException`/`SecurityException` di `AuditReminderWorker` dan `TrashPurgeWorker`.
- **OEM Battery, Pengaturan, Backup Rules, & UI (`OemBatteryDetector.kt`, `HomeScreen.kt`, `SystemStatusInspector.kt`, `SystemStatusScreen.kt`, `SettingsScreen.kt`, `MassVoidPreferences.kt`, `BugReportSheet.kt`, `backup_rules.xml`, `data_extraction_rules.xml`, `strings.xml`):**
  - Menambahkan *deep-link* pengaturan baterai khusus OEM (Xiaomi/HyperOS, Samsung/OneUI, Oppo/Realme/ColorOS, Vivo/iQOO/FuntouchOS) dengan *fallback* AOSP aman di `OemBatteryDetector.openBatterySettings`.
  - Membuat sakelar *Dynamic Color* sadar API (API 31+) dan tersanitasi di `MassVoidPreferences` dengan penanganan `IOException` pada `safeDataFlow`, menambahkan kartu edukasi keamanan aplikasi bank/e-wallet, serta melengkapi bagian *Tentang* standar (ID Paket, lisensi GNU GPL v3.0, privasi lokal).
  - Menambahkan tindakan `OPEN_NOTIFICATION_SETTINGS` dan *fallback* dialog penolakan permanen `POST_NOTIFICATIONS` di `SystemStatusScreen` & `SettingsScreen`, mengecualikan `datastore/massvoid_preferences.preferences_pb` dari `backup_rules.xml` & `data_extraction_rules.xml`, serta menambahkan `.imePadding()` + `verticalScroll` di `BugReportSheet.kt`.

## [0.9.10] - 2026-12-24

### Fixed
- **Kontrol Scan, Mutex, & `ScanForegroundService` (`MainViewModel.kt`, `V07ToolsDelegate.kt`, `V08CacheCleanerDelegate.kt`, `SpaceScanCoordinator.kt`, `ScanForegroundService.kt`, `ExploreScreen.kt`):**
  - Menyimpan `Job` coroutine (`CoroutineStart.LAZY` dengan lock sinkronisasi) untuk `startExploreScan`, `startSwipeDeclutter`, `startMediaSqueezer`, `APP_CONTROL`, dan `V08CacheCleanerDelegate`, lalu membatalkannya secara bersih saat `closeExploreResults()`, tombol **Batalkan**, atau `BackHandler` dipanggil agar `scanMutex` tidak pernah macet oleh coroutine yatim.
  - Menahan pembaruan `_exploreUiState` ke `Scanning` / `isRefreshing = true` hingga kunci `scanMutex` benar-benar diperoleh (`onLockAcquired`); ketuk ganda atau bentrok dengan audit Beranda tidak menimpa progres scan aktif dan hanya menampilkan snackbar sibuk.
  - Menangani pembatalan `SpaceScanCoordinator.executeScan` di dalam `scanMutex.withScanLock` memakai `withContext(NonCancellable)` agar status terbatalkan terkirim sebelum kunci dilepas tanpa *race condition*, serta mengaitkan `currentCoroutineContext()[Job]` bila `activeJob` belum terpasang.
  - Menambahkan `stopSelf()` di `ScanForegroundService` saat `scanMutex` sudah terkunci oleh proses lain serta mengimplementasikan `onTimeout(startId: Int, fgsType: Int)` untuk Android 15–17 (`dataSync`).
  - Menambahkan tombol eksplisit **Batalkan** (`heightIn(min = 48.dp)`) di layar pemindaian Jelajah selain `BackHandler`.
- **Shortcut & Pembaruan Aplikasi (`MainActivity.kt`, `AppUpdateDialog.kt`, `AppUpdateCoordinator.kt`):**
  - Membungkus `viewModel.dispatchShortcutFromIntent(intent)` di `MainActivity.onCreate` dengan `if (savedInstanceState == null)` agar rotasi layar tidak mengeksekusi ulang intent shortcut.
  - Menambahkan penanda `autoInstallLaunched` pada `UpdateUiState.ReadyToInstall` sehingga `LaunchedEffect(updateState.verifiedApkFile)` di `AppUpdateDialog` tidak memicu ulang sesi installer saat rotasi/re-compose.
  - Mengirim `cachedEtag = null` saat cek pembaruan manual di `AppUpdateCoordinator.checkManually()` dan mengevaluasi `UpdateCheckResult.NotModified` terhadap `cached.releaseJson` menggunakan `GitHubUpdateClient.parseReleaseJson` + `SemVerComparator.isNewerVersion` untuk mencegah HTTP 304 permanen dari DataStore.
- **Deteksi Penyimpanan, Formatter SI, & Proteksi `ActivityNotFoundException` (`StorageVolumeDetector.kt`, `StorageStatsProvider.kt`, `LocaleFormatters.kt`, `HomeAuditComponents.kt`, `StoragePermissionLauncher.kt`, `SettingsScreen.kt`, `BugReportSheet.kt`, `SystemStatusScreen.kt`):**
  - Menyaring volume `MEDIA_MOUNTED_READ_ONLY` dan entri bayangan di `StorageVolumeDetector`, serta mengganti label mentah (`android`, `caf-999`, UUID) menjadi label ramah awam tanpa duplikasi teks pada `HomeAuditComponents`.
  - Menyeragamkan formatter ukuran penyimpanan ke SI desimal (`1000.0`, locale `id-ID`) lewat delegasi ke `com.massbim.core.common.util.LocaleFormatters` dan memusatkan pembacaan kapasitas di `StorageStatsProvider`.
  - Membungkus `startActivity(intent)` / launcher izin & Photo Picker (`StoragePermissionLauncher.kt`, tombol Buka GitHub dan izin notifikasi di `SettingsScreen.kt`, Photo Picker di `BugReportSheet.kt`, dan izin notifikasi di `SystemStatusScreen.kt`) dengan `try-catch ActivityNotFoundException` disertai fallback aman dan pesan ramah pengguna.

## [0.9.9] - 2026-12-23

### Fixed
- **Keamanan Sampah, Rollback 2-Phase, & Auto-Purge (`HybridTrashEngine.kt`, `MediaStoreTrashHelper.kt`, `TrashPurgeWorker.kt`, `TrashModels.kt`, `VoidTrashDao.kt`):**
  - Menangani `SecurityException` / `RecoverableSecurityException` saat auto-purge `MEDIASTORE` di Android 11+ tanpa `MANAGE_EXTERNAL_STORAGE` dengan menandai item ke status `PURGE_REQUIRES_CONSENT` (tetap tampil di tab Sampah untuk penghapusan manual berbasis consent tanpa memicu *retry* latar belakang berulang atau menumpuk diam-diam, sembari tetap membersihkan item `PRIVATE_TRASH` lain).
  - Memperbarui widget Glance (`MassVoidWidgetUpdater.notifyStorageChanged`) dari `TrashPurgeWorker` setelah `purgeExpiredItems()` membebaskan ruang serta membedakan error permanen (`Result.failure()`) vs transien (`Result.retry()` hingga batas percobaan).
  - Menambahkan rollback fisik memindahkan berkas kembali ke `originalPath` dan menghapus baris `PENDING_TRASH` apabila `voidTrashDao.updateState(insertedId, TRASHED) <= 0` pada `moveItemToPrivateTrashTwoPhase`.
  - Menghapus fallback diam-diam ke penyimpanan internal (`firstOrNull()`) dan folder induk di `resolveVolumeRootForPath` / `HybridTrashEngine` sehingga file lintas volume tidak pernah disalin keliru ke memori internal.
  - Memperbaiki `inspectDisasterRecoveryCandidate()` dan `TrashScreen.kt` agar tetap mendeteksi entri `.trash_manifest.json` baru walau database tidak kosong (`existingCount > 0`), menyaring entri kedaluwarsa (`expiresAtEpochMs`), dan memverifikasi status URI `MEDIASTORE` pasca-reinstall.
- **Anti-*Path Traversal* Manifest & SAF (`TrashManifestJournalManager.kt`, `SafUriResolver.kt`, `PathSecurityGuards.kt`):**
  - Memvalidasi entri `.trash_manifest.json` pada `readManifest()`, `discoverRecoverableEntries()`, `recoverFromManifest()`, `restoreTrashItems()`, dan `permanentlyDeleteTrashItems()` (`trashPath` harus berada tepat di dalam `<volumeRoot>/.massvoid_trash/` atau URI `content://media/` valid; `originalPath` menolak `..`, `\u0000`, serta jalur privat `/data/data/`, `/data/user/`, `/data/user_de/`).
  - Menormalkan path `raw:` dan `File(volumeRoot, relativePath)` di `SafUriResolver` memakai `canonicalPath` dengan batas root volume ketat, memperluas dukungan SAF untuk `com.android.providers.downloads.documents` dan provider lokal OEM yang aman, serta mengembalikan kode error terstruktur (`SafResolutionError`) tanpa *crash* untuk provider cloud/tak didukung.

## [0.9.8] - 2026-12-23

### Fixed
- **Keamanan File & Anti-*Symlink Traversal* (`FileSafeguards.kt`):**
  - Menambahkan helper `isSymbolicLink` berbasis NIO `Files.isSymbolicLink` (minSdk 26+) dengan fallback `Os.lstat` tanpa mengikuti target tautan.
  - Memperbarui `safeDeleteRecursively` agar menghapus tautan *symbolic link* itu sendiri (termasuk tautan rusak) tanpa pernah menelusuri atau menghapus isi direktori target di luar subtree.
  - Mengamankan `safeMoveFileOrDirectory`, `moveDirectoryCrossPartition`, dan `safeCopyAndVerify` agar menolak *symbolic link* secara aman (membersihkan salinan parsial dan membiarkan sumber serta target eksternal tetap utuh).
- **Keamanan Kompresi Media Squeezer & Ultra HDR Gainmap (`MediaSqueezerEngine.kt`, `PhotoMetadataProtector.kt`):**
  - Menyamakan format kompresi `.png` menjadi `Bitmap.CompressFormat.PNG` lossless agar file `.png` tidak lagi ditulis sebagai JPEG atau kehilangan kanal transparansi (file yang tidak menyusut ≥ 5% dilewati aman sebagai optimal).
  - Menambahkan pemeriksaan izin tulis langsung (`canWriteDirectly`) beserta fallback `MediaStore` saat `backupOriginalToTrash = false` sehingga berkas asli tidak pernah terhapus atau tertimpa diam-diam bila penulisan gagal.
  - Mengganti resolusi root volume pada `MediaSqueezerEngine` menjadi pencocokan eksak (`resolveExactVolumeRootForPath`) tanpa fallback ke penyimpanan internal (`firstOrNull()`) atau folder induk berkas.
  - Melempar ulang `CancellationException` terlebih dahulu sebelum blok `catch (_: Throwable)` disertai pembersihan aman berkas sementara dan pemulihan cadangan sementara bila dibatalkan.
  - Melewati *dot-file* dan folder tersembunyi saat pemindaian kandidat serta membersihkan berkas sementara yatim di `cacheDir/squeezer_tmp` tiap kali pemindaian baru dimulai.
  - Memperbaiki perhitungan rasio `ratioX`/`ratioY` pada `PhotoMetadataProtector.preserveGainmapIfSupported` memakai dimensi sumber sesudah rotasi EXIF (`90°`/`270°`/`TRANSPOSE`/`TRANSVERSE`) serta menolak aman Gainmap dengan pencatatan alasan bila dimensi atau orientasi tidak konsisten.
- **Klasifikasi Keamanan Messenger Cleaner (`MessengerCleanerAnalyzer.kt`):**
  - Memindahkan media pribadi yang diterima (foto, video, dokumen PDF/Office, pesan suara/audio non-cache, dan stiker) ke `ScanZone.REVIEW` dengan `isDefaultChecked = false` sambil mempertahankan proteksi folder `Sent/`.
  - Membatasi pencentangan bawaan (`ScanZone.SAFE`, `isDefaultChecked = true`) hanya pada cache/temp/sampah aman sejati (`.Statuses`, `.thumbs`, `cache`, `.shared`, dan cadangan chat `msgstore-*.crypt*` lama selain yang terbaru).
  - Mengganti pencocokan longgar `.contains("files")` dan `.contains(...)` pada `classifyMessengerSubcategory` dengan pencocokan nama segmen folder resmi yang persis.

## [0.9.7] - 2026-12-22

### Changed
- **Bahasa Indonesia Natural & Ekstraksi String (`strings.xml`, `AppUpdateCoordinator.kt`, `AppUpdateDialog.kt`, `SettingsScreen.kt`, `CacheCleanerCards.kt`, `SafeMediaPreviewBottomSheet.kt`, `StorageTreemapCard.kt`, `ExploreResultsView.kt`, `ExploreV05Components.kt`, `MediaSqueezerView.kt`):**
  - Memindahkan sisa teks UI hardcoded (pesan error pembaruan APK, label clipboard email, pratinjau berkas/folder, jumlah file treemap, prefix panduan cache, filter/label temuan Jelajah, serta lencana EXIF) ke `strings.xml` tanpa mengubah nama resource key lama.
  - Merapikan istilah campuran Inggris–Indonesia agar lebih ramah pengguna awam (mis. "Trash" → "Sampah", "Restore" → "Pulihkan", "Whitelist" → "Daftar Pengecualian", "Scan" → "Pindai", "Auto-Purge" → "Hapus Otomatis", "Default" → "Bawaan", "Undo" → "Urungkan", "Screenshot" → "Tangkapan Layar").
- **Keamanan Font Scaling Besar:**
  - Melonggarkan batas `maxLines = 1` menjadi `maxLines = 2` + `TextOverflow.Ellipsis` dan mengubah tinggi tetap `height(48.dp)` pada tombol teks/chip menjadi `heightIn(min = 48.dp)` di `SwipeDeclutterView`, `TrashScreen`, `StorageTreemapCard`, `SafeMediaPreviewBottomSheet`, `MassVoidNavigation`, dan seluruh sub-layar tab Jelajah (`ExploreScreen`, `ExploreResultsView`, `ExploreV05Components`, `AppControlView`, `CacheCleanerView`, `CacheCleanerCards`, `MediaSqueezerView`).
- **Layout Adaptif Layar Lebar (`sw >= 600dp` — API 37):**
  - Menyeragamkan batas lebar maksimum `1040.dp` dan tata letak 2 kolom yang ringkas (tanpa duplikasi blok kode) di `HomeScreen`, `SettingsScreen`, `TrashScreen`, `ExploreScreen`, `ExploreResultsView`, `AppControlView`, `CacheCleanerView`, dan `MediaSqueezerView`.

## [0.9.6] - 2026-12-22

### Changed
- **Onboarding Lebih Ramping (`ConsentScreen.kt`, `StoragePermissionScreen.kt`):**
  - Menyatukan 3 janji privasi pada `ConsentScreen` ke dalam satu kartu terpadu dengan ikon header lebih kecil, teks lebih padat, dan tombol CTA tetap mudah dijangkau di bagian bawah sambil mempertahankan penyimpanan `consentAccepted`.
  - Merampingkan `StoragePermissionScreen` dengan ikon header ringkas, penjelasan langsung ke inti untuk pengguna awam, serta tombol **Izinkan** dan **Nanti Saja** (`>= 48.dp`).
- **Beranda Ramah Awam (`HomeScreen.kt`, `HomeAuditComponents.kt`, `strings.xml`):**
  - Menghilangkan jargon teknis mentah (`DiskBlockStat`, `st_blocks × 512 B`, `StorageStatsManager`, `StatFs`) dari tampilan utama Beranda dan memindahkannya ke balik ikon info yang dapat diperluas.
  - Menyusun ulang kartu Beranda agar lebih compact dan tidak menumpuk saat baru dibuka tanpa izin (status kapasitas + tombol audit utama langsung menonjol, kartu volume hanya muncul bila ada > 1 volume atau butuh SAF, serta kartu riwayat/penggunaan aplikasi diringkas).
  - Memindahkan seluruh string yang sebelumnya hardcoded di `HomeScreen.kt` dan `HomeAuditComponents.kt` (`"%.1f file/detik"`, `"($fileCount file)"`, dan label volume eksternal) ke `strings.xml`.

### Fixed
- **Perbaikan `WindowInsets` Edge-to-Edge (`MassVoidNavigation.kt`):** Menghapus `.windowInsetsPadding(WindowInsets.safeDrawing)` ganda di dalam `NavigationSuiteScaffold` dan beralih ke `Scaffold(contentWindowInsets = WindowInsets.safeDrawing)` + `.consumeWindowInsets(innerPadding)` agar area status bar, navigation bar, dan navigation rail bersih tanpa double padding.

## [0.9.5] - 2026-12-22

### Added
- **Kirim Laporan Bug Online (tanpa draf offline):**
  - Mengaktifkan fitur **Kirim Laporan Bug** langsung dari tab Pengaturan (`BugReportSheet`, `BugReportViewModel`) memakai `BugReportForm` & `BugReportFormState` dari `:core-ui:v0.5.1` dan `BugReportRepository` (`BugReportConfig(appName = "MassVoid")`, endpoint default `https://report.massbim.my.id`) dari `:core-network:v0.5.1`.
  - Mendukung lampiran foto hingga 3 gambar lewat *Android Photo Picker* tanpa izin penyimpanan tambahan, *toggle* opsional teks `CrashRecoveryManager` (`includeCrashLog`) tanpa menyentuh database Room, serta *fallback* email melalui `BugReportEmailIntentFactory.buildFallbackEmailIntent(...)`.
  - Menambahkan `cache-path` `bug_report_uploads/` di `file_paths.xml` untuk dukungan lampiran `FileProvider` pada *fallback* email.

### Changed
- **Dependensi `android-core v0.5.1`:** Menambahkan `core-ui:v0.5.1` dan `core-network:v0.5.1` secara eksplisit di `gradle/libs.versions.toml` dan `app/build.gradle.kts`.
- **Tampilan Update Lebih Ringkas (`AppUpdateDialog.kt`):** Mengganti `AlertDialog` penuh pada status `Available` dengan `UpdateAvailableSheet` (`ModalBottomSheet` Material 3 stateless dari `:core-ui`) sambil mempertahankan seluruh alur status lain (`Downloading`, `Verifying` dengan tombol Batal setelah 10 detik, `PermissionRequired`, `ReadyToInstall`, dan `Error`).
- **Sinkronisasi Tema `:core-ui` (`Theme.kt`):** Menyediakan `LocalMassbimSemanticColors` dan `LocalReduceMotion` dari `:core-ui` di dalam `MassVoidTheme`.
- **Pembersihan Katalog Usang (`RoadmapCatalog.kt`, `ExploreScreen.kt`):** Menghapus entri `offline_bug_draft` ("Auto-Update & Laporan Bug Terstruktur — Direncanakan • Belum Aktif") dan menyembunyikan header modul lanjutan saat kosong.

## [0.9.4] - 2026-12-22

### Changed
- **Tahap 1A — Perapihan warning kompiler & konfigurasi:**
  - Membersihkan warning unused `runCatching`/`getOrNull`, `!!`/`?.`/`?:` redundan (`SimilarPhotoFinder`, `SmartApkAnalyzer`), ikon `Icons.AutoMirrored.Outlined.Sort` (`ExploreResultsView`), serta migrasi `rememberModalBottomSheetState` ke `rememberBottomSheetState` dengan `SheetValue.Hidden` dan `enabledValues`.
  - Menghapus properti usang `googleServices.missing.passthrough=true` di `gradle.properties`, komentar usang di `app/build.gradle.kts`, dan 7 import ikon tak terpakai di `RoadmapCatalog.kt`.
- **Tahap 1B — Penyederhanaan fitur & *dead code*:**
  - Menghapus fitur **Backup & Restore manual (JSON)** (`SettingsBackupManager`, `SettingsBackupManagerTest`, `upsertFromBackup`, `applyRestoredSettings`, UI & string terkait) tanpa menyentuh Android Auto Backup OS (`backup_rules.xml`, `data_extraction_rules.xml`).
  - Menghapus fitur **Ganti Ikon Aplikasi** (`AppIconManager`, 4 `<activity-alias>` di `AndroidManifest.xml`, resource ikon alternatif, UI & string terkait), mempromosikan `MainActivity` sebagai `LAUNCHER` utama, dan menyederhanakan `MassVoidShortcutRouter`.
  - Menghapus *dead code* `MinSdkUnsupportedScreen` beserta guard `!isDeviceSdkSupported`.

## [0.9.3] - 2026-12-22

### Changed
- Migrasi penuh alur *self-update* lokal ke `com.massbim.core.update.*` (`android-core:v0.5.1`) dengan GitHub REST API + ETag utama dan fallback otomatis `version.json` (skema kanonik 8 field, ADR-05).
- Sinkronisasi `.github/workflows/ci.yml` dengan `paths-ignore` dokumentasi dan ringkasan warning kompiler non-mendesak.

### Fixed
- Pengamanan `ShizukuBridge` terpusat: sanitasi input path, timeout `waitFor()`, dan validasi exit code asli beserta unit test (`ShizukuBridgeSafetyTest`).
- Penambahan tombol batal cadangan pada dialog verifikasi pembaruan dan perbaikan *bottom inset* `NavigationRail` pada layar lebar.

## [0.9.2] - 2026-12-19

### Dioptimalkan
- **Skema *Motion* Standar & Deteksi *Reduce Motion* Dinamis (`Theme.kt`):**
  - Mengganti default global `MotionScheme.expressive()` menjadi `MotionScheme.standard()` agar kontrol aplikasi utilitas (*Switch*, tombol, dialog, *sheet*) terasa lebih tegas dan responsif.
  - Menyegarkan nilai `LocalReduceMotion` melalui `LifecycleResumeEffect` sehingga perubahan *Animator Duration Scale* di pengaturan sistem langsung berlaku saat kembali ke aplikasi.
- **Animasi *Swipe Declutter* Bebas *Recomposition* per Piksel (`SwipeDeclutterView.kt`):**
  - Memindahkan pembacaan offset geser ke fase *layer* (`graphicsLayer`), membatasi *recomposition* warna batas hanya saat melewati ambang batas (`derivedStateOf`), mengganti pemanggilan coroutine per event sentuh dengan pembaruan `mutableFloatStateOf`, mempercepat animasi lempar keluar (`tween 120ms`), serta menonaktifkan *crossfade* kartu aktif.
- **Optimasi Shimmer, Bar Progres, & Treemap Beranda (`HomeAuditComponents.kt`, `HomeScreen.kt`, `StorageTreemapCard.kt`):**
  - Menyatukan animasi shimmer kartu *loading* ke satu `rememberInfiniteTransition` bersama dan menggeser `Brush` yang di-cache di `drawWithCache` (nol alokasi `Brush` di komposisi).
  - Menggambar animasi progres kapasitas penyimpanan pada `drawBehind` tanpa memicu *layout pass* ulang di tiap *frame*.
  - Menghapus efek *fade* `0.94f -> 1f` `.alpha(revealScale)` pada `StorageTreemapCard` untuk menghindari *offscreen layer* dan *recomposition* ekstra.
- **Thumbnail Daftar Tanpa *Crossfade* (`ExploreResultsView.kt`, `TrashScreen.kt`, `MediaSqueezerView.kt`, `ExploreV05Components.kt`):**
  - Menonaktifkan transisi *crossfade* pada thumbnail kecil (`42dp–56dp`) di dalam *list/grid* agar *scroll* cepat tetap ringan dan instan.

## [0.9.1] - 2026-12-19

### Diperbaiki
- **Pembaruan UI & *Toggle* Tertahan di *Navigation 3* (`MainActivity.kt` & `MassVoidNavigation.kt`):**
  - Memperbaiki bug akibat *closure* usang pada `NavDisplay` / `rememberDecoratedNavEntries` (`androidx.navigation3:navigation3-runtime:1.2.2`) yang hanya mengingat isi `NavEntry` berdasarkan `backStack.toList()`.
  - Memindahkan pemanggilan `collectAsStateWithLifecycle()` dari root `MainActivity` ke dalam masing-masing `NavEntry(key)` pada `MassVoidMainShell` dengan meneruskan referensi `StateFlow` sehingga klik halaman dan perubahan tombol *Switch* langsung diperbarui tanpa harus berpindah tab terlebih dahulu sekaligus mengurangi *recomposition* di tingkat root.

## [0.9.0] - 2026-12-19

### Ditambahkan
- **Home Screen Widget *Jetpack Glance `1.2.0`* (`widget/MassVoidStorageWidget.kt` & `WidgetSnapshotLoader.kt`):**
  - Tata letak murni vektor dan teks (`SizeMode.Responsive` untuk ukuran ringkas, sedang, dan lebar) tanpa alokasi bitmap besar agar sepenuhnya aman terhadap batas memori widget Android 17.
  - Menampilkan kapasitas tersedia & persentase terpakai (SI desimal dari `StorageStatsProvider`), total ruang dihemat dari `CleanupHistoryDao`, aksi refresh langsung (`RefreshStorageWidgetAction` berkonstruktor tanpa argumen & aturan keep R8), serta pintasan cepat menuju **Audit Ruang** dan **Cache Cleaner**.
- ***App Shortcuts* Launcher Adaptif (`shortcuts/MassVoidShortcutRouter.kt`):**
  - Mendaftarkan 4 pintasan dinamis via `ShortcutManagerCompat` (*Audit Ruang*, *Scan Sampah*, *Cache Cleaner*, *Buka Trash*) yang selalu menargetkan `<activity-alias>` ikon peluncur yang sedang aktif (termasuk saat ganti gaya ikon) dan ditangani mulus di `MainActivity` (`launchMode="singleTop"` + `onNewIntent`).
- **Pengingat Audit Ringan Berbasis *WorkManager* (`worker/AuditReminderWorker.kt`):**
  - Opsi jadwal **Pengingat Audit Ringan** (`Nonaktif` [Default], `Tiap 7 hari`, `Tiap 14 hari`) di tab Pengaturan (`MassVoidPreferencesRepository`), menggunakan `Constraints.Builder().setRequiresBatteryNotLow(true)` dan `ExistingPeriodicWorkPolicy.UPDATE` yang otomatis batal saat dinonaktifkan serta menghormati izin `POST_NOTIFICATIONS` Android 13+.
- **Halaman *Status Sistem & Izin* (`domain/status/SystemStatusInspector.kt` & `SystemStatusScreen.kt`):**
  - Menu baru di Pengaturan untuk mengaudit kondisi nyata izin penyimpanan (*All Files* / *Legacy*), *Usage Access*, Aksesibilitas Mode Batch (+ *Restricted Settings* Android 13+ dan *Advanced Protection Mode* Android 17), Notifikasi, Pemasangan APK, Shizuku, optimasi baterai OEM (`OemBatteryDetector`), serta status tugas terjadwal *WorkManager*.
- **Pengujian Unit & Robolectric (`4.18.1`):** Penambahan `SystemStatusInspectorTest` dan `WidgetShortcutAndReminderTest`.

### Diubah
- **Navigasi & Katalog Modul (`RoadmapCatalog.kt`):** Memindahkan entri *Widget Glance & Jadwal Audit* dari daftar modul mendatang `ExploreScreen` karena kini telah aktif penuh pada `v0.9.0`.

## [0.8.1] - 2026-12-19

### Ditambahkan
- **Helper `suspendRunCatching` (`core/util/CoroutineUtils.kt`):** Menambahkan utilitas `suspend inline fun <T> suspendRunCatching(...)` untuk menjaga *structured concurrency* dengan melempar ulang `CancellationException` secara konsisten saat membungkus pemanggilan fungsi `suspend`.

### Diubah
- **Migrasi Pemanggilan Coroutine Aman:** Mengadopsi `suspendRunCatching` pada alur `MainViewModel.refreshStorageStats`, `V07ToolsDelegate.startAppControl`, `V08CacheCleanerDelegate.launchCacheCleaner`, dan `TrashPurgeWorker.doWork` serta penambahan unit test `CoroutineUtilsTest`.

## [0.8.0] - 2026-12-18

### Ditambahkan
- ***Dual-Mode App Cache Cleaner* (Non-Root) (`domain/cachecleaner/` & `CacheCleanerView`):**
  - **Audit Cache Nyata via `StorageStatsManager` (`CacheStatsReader`):** Membaca `cacheBytes` (serta `externalCacheBytes` pada Android 12+ / API 31+) setiap aplikasi terpasang setelah izin *Usage Access* (`PACKAGE_USAGE_STATS`) diberikan secara *Just-in-Time*, lengkap dengan penyortiran (*Cache Terbesar*, *Nama A–Z*), pencarian, filter aplikasi ber-cache (`> 0 B`), dan toggle aplikasi sistem.
  - **Mode Universal (*Guided App Details*):** Panduan interaktif langkah demi langkah lintas merk OEM (Samsung One UI, Xiaomi HyperOS/MIUI, Oppo/Realme ColorOS, Vivo FuntouchOS, & AOSP) yang membuka `ACTION_APPLICATION_DETAILS_SETTINGS` tiap aplikasi dan memverifikasi pengurangan byte cache nyata saat kembali ke Mass Void (`LifecycleResumeEffect`) sebelum mencatat penghematan ke `CleanupHistoryEntity`.
  - **Mode Batch Otomatis (`CacheCleanerAccessibilityService` & `BatchCacheCleanCoordinator`):** Layanan Aksesibilitas khusus yang hanya aktif selama sesi batch Mass Void, menggunakan ***Dual-Locale Matcher* (Indonesia & Inggris)** + View-ID OEM (`CacheAccessibilityNodeMatcher`), menolak keras tombol *"Hapus data"* / *"Clear data"*, serta menegakkan ***auto-stop watchdog* 15 detik** per aplikasi dengan hitung mundur langsung dan tombol *Hentikan*.
  - **Panduan *Restricted Settings* (Android 13+), Fallback *Advanced Protection Mode* (Android 17), & Opsi Shizuku:** Menampilkan panduan membuka *"Izinkan setelan terbatas"* di Info Aplikasi Mass Void, mendeteksi `AdvancedProtectionManager` agar otomatis beralih ke Mode Universal/Shizuku bila Aksesibilitas dibatasi sistem, serta menyediakan opsi **Shizuku** (`Android/data/*/cache` & `pm trim-caches`) tanpa pernah menjalankan `pm clear`.
- **Pengujian Unit & Robolectric (`4.18.1`):** Penambahan `CacheAccessibilityNodeMatcherTest` dan `CacheCleanerEngineTest`.

## [0.7.0] - 2026-12-18

### Ditambahkan
- ***Swipe Declutter ("Swiper")* (`domain/swiper/` & `SwipeDeclutterView`):**
  - Peninjau media cepat dengan tumpukan kartu interaktif (*geser kanan untuk Simpan*, *geser kiri untuk tandai ke Trash*, *Skip*), dukungan *Reduce Motion*, dan **Undo bertumpuk** instan.
  - Filter sumber (*Semua Media*, *Kamera*, *Screenshot*, *Messenger*), pengurutan (*Terbaru*, *Terbesar*, *Terlama*), tombol **Lindungi Folder ke Whitelist**, serta tata letak adaptif (`BoxWithConstraints` 1 kolom vs 2 panel pada layar `>= 600.dp`).
  - Seluruh antrean Trash tetap melewati validasi ulang `HybridTrashEngine` dan `CleanupConfirmDialog` sebelum dipindahkan ke brankas aman atau dihapus permanen.
- ***Media Squeezer* (`domain/squeezer/` & `MediaSqueezerView`):**
  - Pemindai foto beresolusi tinggi (`>= 150 KB`, menghormati `WhitelistMatcher`) dengan 3 preset kompresi (`Kualitas Tinggi 90%`, `Seimbang 82% / 2048px`, `Hemat Maksimal 70% / 1600px`) dan ambang lewati otomatis bila penghematan `< 5%`.
  - **Perlindungan Metadata (`PhotoMetadataProtector`):** Menyalin tag EXIF/GPS/kamera (`ExifInterface`), mengunci otomatis *Motion Photos* (`MVIMG_`, XMP, *trailer* MP4/SEF) agar klip video tidak hilang, serta mendeteksi *Ultra HDR Gainmap* dan mempertahankannya di Android 14+ (`API 34+`) atau menguncinya di `API < 34`.
  - Opsi aman **Cadangkan Asli ke Safe Trash** (Two-Phase Commit di `VoidTrashDao` + manifest `.massvoid_trash` + rollback otomatis bila gagal) dan pencatatan penghematan ke `CleanupHistoryEntity`.
- ***AppControl, APK Extractor, & Unused Apps Detector* (`domain/appcontrol/` & `AppControlView`):**
  - Daftar aplikasi terpasang lengkap dengan deteksi Split APK, pencarian, filter tab (*Semua*, *Jarang Dipakai*, *Terbesar*, *Split APK*), toggle aplikasi sistem, serta deteksi jujur pembatasan paket oleh ROM OEM (`QUERY_ALL_PACKAGES`).
  - **Ekstraktor APK (`ApkExtractor`):** Mengekstrak **Single APK (`.apk`)** maupun **Split APK Bundle (`.apks` ZIP)** ke `Download/MassVoid_APKs/` (`MediaStore.Downloads` pada API 29+ atau `FileSafeguards`), berbagi via `FileProvider` (`ACTION_SEND`), serta pintasan *Info Aplikasi* & *Copot Pemasangan*.
  - ***Unused Apps Detector* (*Just-in-Time*):** Meminta izin *Usage Access* (`PACKAGE_USAGE_STATS`) hanya saat fitur dibutuhkan, membaca statistik penggunaan (`UsageStatsManager`) & ukuran asli (`StorageStatsManager`), serta menyaring aplikasi yang tidak dibuka selama `30 / 60 / 90` hari.
- **Pengujian Unit & Robolectric (`4.18.1`):** Penambahan `SwipeDeclutterEngineTest`, `MediaSqueezerEngineTest`, dan `AppControlAnalyzerTest`.

## [0.6.2] - 2026-12-18

### Diubah
- **Migrasi `applicationId` & Package ke `com.massbim.massvoid`:** Menyelaraskan identitas paket aplikasi dari `com.massvoid.massbim` menjadi `com.massbim.massvoid` di seluruh modul, aturan ProGuard, dan ekspor skema Room 3, sekaligus menjaga kompatibilitas impor cadangan `.json` lama pada pemetaan alias ikon peluncur (`LauncherIconStyle`).
  - **Catatan Pemasangan:** Karena `applicationId` berubah, pengguna rilis `v0.6.1` ke bawah perlu memasang APK `v0.6.2` secara manual dari GitHub Releases (dan dapat menghapus versi lama `com.massvoid.massbim` setelahnya).

### Ditambahkan
- **Pemulihan Crash Dasar (`android-core:v0.1.0`):** Mengintegrasikan `CrashRecoveryManager` dari library `com.github.bimofakot:android-core:v0.1.0` pada `MassVoidApp` serta memisahkan alur GitHub Actions `ci.yml` dan `release.yml`.

## [0.6.1] - 2026-12-16

### Diperbaiki
- **Ikon Notifikasi Monokrom (`ic_notification.xml`):** Mengganti ikon notifikasi pada layanan pemindaian latar depan dan ringkasan pembersihan Trash dari `mipmap/ic_launcher` menjadi vektor monokrom `#FFFFFF` `24dp` agar tampil rapi di bilah status semua ROM Android.
- **Ketahanan Pemeriksaan Yatim MediaStore (`MediaStoreUriStatus`):** Memisahkan status `MISSING` (baris benar-benar terhapus) dari `UNAVAILABLE` (gagal kueri sementara / *storage* sedang *mount* ulang) sehingga pembersih yatim di Room 3 dan `completeMediaStoreConsentBatch` tidak keliru menghapus catatan Trash saat penyimpanan sibuk.
- **Pesan Snackbar Parsial di Tab Trash:** Menambahkan pelaporan jumlah item gagal/dibatalkan saat *Restore* atau hapus permanen campuran item *Private Trash* dan *MediaStore*.

## [0.6.0] - 2026-12-16

### Ditambahkan
- **Mesin *Hybrid Safe Trash* 3-Tier (`domain/trash/`):**
  - **Validasi Ulang & Dialog Konfirmasi Transparan:** Memeriksa ulang keabsahan berkas (`isStillValidForCleanup`) sebelum eksekusi dan menampilkan ringkasan item, total blok disk fisik (`DiskBlockStat` + `id-ID`), daftar path asli ringkas, serta pilihan mode **Pindahkan ke Trash (Default)** atau **Hapus Permanen**.
  - **Tier 1 Media Android 11+ (`MediaStore.createTrashRequest()`):** Memecah permintaan trash media menjadi batch maksimal **100 URI** (`chunked(100)`) untuk mencegah `TransactionTooLargeException`, menangani *partial cancel* sistem secara jujur, dan mencatat ke `VoidTrashEntity` (`tierType = "MEDIASTORE"`).
  - **Tier 2 Non-Media, Android 8–10, & MicroSD (`.massvoid_trash/`):** Menyimpan file/folder dengan nama UUID unik dan `.nomedia`, memeriksa sisa ruang (`usableSpace > (fileSize * 1.1)`), memakai *Two-Phase Commit* di Room 3 (`PENDING_TRASH` $\rightarrow$ `TRASHED`), serta menulis jurnal `.trash_manifest.json` secara atomik via `.trash_manifest.json.tmp` (`Locale.ROOT`) dan `FileSafeguards.safeRenameTo()`.
  - **Tier 3 Hapus Permanen & Sinkronisasi Galeri:** Penghapusan permanen via `FileSafeguards` dan pemanggilan `MediaScannerConnection.scanFile()` untuk mencegah *ghost thumbnail* di Galeri, lengkap dengan pencatatan ke `CleanupHistoryEntity`, Snackbar hasil, dan notifikasi ringkas.
- **Tab "Trash" Lengkap, *Restore*, *Orphan Cleanup*, & *Disaster Recovery*:**
  - Daftar item `TRASHED` dengan ukuran fisik, path asli ringkas, dan sisa hari sebelum *Auto-Purge*, tombol **Restore** (membuat ulang folder induk via `FileSafeguards.safeMkdirs()` serta mendukung pemulihan `MediaStore` API 30+), serta aksi hapus permanen / **Kosongkan Trash**.
  - Pembersih catatan yatim otomatis (*Orphan Cleanup*) jika berkas fisik di `.massvoid_trash/` telah dihapus dari luar aplikasi, serta fitur **Disaster Recovery** untuk mengimpor kembali daftar Trash dari `.trash_manifest.json` jika database `VoidTrashEntity` kosong.
- **Auto-Purge Terjadwal (`WorkManager 2.12.0`):** `TrashPurgeWorker` terjadwal tiap 24 jam (`ExistingPeriodicWorkPolicy.KEEP`) dan pengaturan **Retensi Auto-Purge Trash** (`7 / 14 / 30 hari`, default `14 hari`) di tab Pengaturan (DataStore).
- **Pengujian Unit & Robolectric (`4.18.1`):** Penambahan `HybridTrashEngineTest`, `TrashManifestJournalTest`, dan `TrashRetentionPolicyTest`.

## [0.5.0] - 2026-12-16

### Ditambahkan
- ***3-Stage Progressive Hashing* & *Smart Hash Cache* (`ProgressiveFileHasher`):** Pemindai duplikat hemat I/O dengan 3 tahap penyaringan—Stage 1 pengelompokan ukuran eksak (`file.length() > 0`), Stage 2 *sparse sampling* 48 KB (`16 KB awal + 16 KB tengah + 16 KB akhir`), dan Stage 3 *Full SHA-256* hanya bila `sparseHash48k` bentrok—terhubung ke cache Room `3.0.3` (`WAL`) `FileHashCacheEntity`, serta menghormati `ThermalThrottleMonitor` dan `WhitelistMatcher`.
- **Pencari Duplikat Eksak (`ExactDuplicateFinder`) & Perlindungan Salinan Asli:** Mengelompokkan file identik berbasis `fullSha256` dan otomatis mengunci 1 berkas sebagai **"Asli (Dilindungi)"** (memprioritaskan salinan di `DCIM/Camera`, lalu file dengan waktu modifikasi tertua) agar tidak bisa tercentang, sementara salinan lain masuk ke **Zona Tinjau Dulu** (`ScanZone.REVIEW`).
- **Deteksi Foto Mirip & Buram (`DHashCalculator` & `SimilarPhotoFinder`):** Perhitungan *64-bit perceptual difference hash* (`dHash64` grayscale `9x8`) dengan *OOM-safe downsampling* (`inJustDecodeBounds` $\rightarrow$ `inSampleSize` $\sim 64\times64$ + `bitmap.recycle()`), penyimpanan `dHash64` ke `FileHashCacheEntity`, pengelompokan foto mirip/burst (*Hamming Distance* $\le 5$), dan deteksi foto buram berbasis varians tepi ke **Zona Tinjau Dulu**.
- ***Smart APK Manager* (`SmartApkAnalyzer`):** Membaca metadata `.apk` (`packageName`, `versionName`, `versionCode`) via `PackageManager.getPackageArchiveInfo()`, mendeklarasikan `QUERY_ALL_PACKAGES`, mendeteksi pembatasan daftar paket oleh ROM OEM secara jujur di UI, serta memisahkan APK *"Sudah Terpasang (Versi Sama / Lebih Lama)"* (`ScanZone.SAFE`) dan *"Belum Terpasang / Versi Lebih Baru"* (`ScanZone.REVIEW`).
- ***Cross-Brand Screenshot Manager* (`ScreenshotManagerAnalyzer`):** Deteksi folder screenshot lintas merk HP (One UI, HyperOS/MIUI, ColorOS, FuntouchOS, AOSP) dengan pratinjau grid Coil `3.7.0` dan filter usia (*Semua*, *> 30 hari*, *> 90 hari*) di **Zona Tinjau Dulu**.
- ***CorpseFinder* & Dukungan Opsional Shizuku `13.1.5` (`ShizukuBridge` & `CorpseFinderAnalyzer`):** Pemindaian sisa folder aplikasi terhapus pada penyimpanan publik (`/sdcard/<NamaApp>`, `Android/media/<pkg>`) dengan pengecualian folder sistem standar dan `WhitelistMatcher`. Jika Shizuku aktif dan diizinkan, pemindaian diperluas secara aman ke `Android/data/<pkg>` dan `Android/obb/<pkg>`; bila tidak aktif, tampil penjelasan jujur tentang batasan Android 11+ disertai tombol opsional **Hubungkan Shizuku (Opsional)**.
- **Integrasi Tab "Jelajah & Alat" & Pengujian Unit (`Robolectric 4.18.1`):** Penambahan 5 kartu alat baru di tab **Jelajah & Alat** serta unit test `ProgressiveFileHasherTest`, `DHashCalculatorTest`, `DuplicateAndApkAnalyzerTest`, dan `CorpseFinderAnalyzerTest`.

## [0.4.1] - 2026-12-16

### Ditambahkan
- ***In-App Auto-Update* Aman dari GitHub Releases:** Pengecekan otomatis versi terbaru (`releases/latest`) secara non-blocking saat *Cold Start* serta tombol **Periksa Pembaruan** manual di tab Pengaturan. Menggunakan header `If-None-Match` (`ETag`) dan cache DataStore agar hemat kuota API GitHub (`304 Not Modified`).
- **Verifikasi Berlapis Sebelum Instalasi:** Setiap berkas APK yang diunduh (`MassVoid-v*.apk`) wajib lolos pemeriksaan digest **SHA-256** terhadap `SHA256SUMS.txt` dan pencocokan sidik jari sertifikat *signing key* dengan aplikasi Mass Void yang terpasang; berkas langsung dihapus otomatis via `FileSafeguards` jika verifikasi gagal.
- **Penyimpanan Cache Bersih & Pemasangan Nyaman:** Unduhan APK disimpan di cache internal (`cacheDir/updates/`) lewat `FileProvider` agar tidak mengotori folder Download, sisa file lama dibersihkan otomatis saat startup, disertai dialog catatan rilis (*Changelog*), progres unduhan real-time (`JetBrains Mono` `tnum`), dan panduan izin *Install Unknown Apps* *Just-in-Time*.
- **Pengujian Unit & Robolectric (`4.18.1`):** Penambahan `SemVerComparatorTest`, `Sha256SumsParserTest`, dan `UpdateSessionStateTest`.

## [0.4.0] - 2026-12-16

### Ditambahkan
- **Pemisahan Tegas Zona Aman vs Zona Tinjau Dulu:** Seluruh hasil pemindaian dipisahkan menjadi **Zona Aman** (tercentang otomatis) dan **Zona Tinjau Dulu** (tidak tercentang otomatis untuk mencegah penghapusan keliru).
- **Pemindai Sampah Aman & Temp (`SafeJunkScanner`):** Terintegrasi ke `NonRecursiveFileWalker` dengan `WhitelistMatcher`, anti-*double counting* (`canonicalPath`), dan `DiskBlockStat`. Mendeteksi `.thumbnails`, file sementara (`.tmp`, `.temp`, `.log`, `.bak`, `.crdownload`, `.part`) dengan **masa tenggang wajib 10 menit** (`600_000 ms`) serta helper `isStillValidForCleanup`, file `0 Byte` (mengecualikan `.nomedia`), folder kosong bertingkat *bottom-up*, residu `.trashed-*`, **Auditor `.nomedia`** pada folder media umum, serta **File Besar & Lama** (`>= 50 MB` atau `>= 180 hari`) dengan ambang yang dapat disesuaikan.
- ***Messenger Cleaner* (`MessengerCleanerAnalyzer`):** Pemindaian terpisah untuk **WhatsApp Pribadi (`com.whatsapp`)**, **WhatsApp Business (`com.whatsapp.w4b`)**, dan **Telegram (`org.telegram.messenger` / `Telegram/`)** pada jalur `Android/media/` maupun folder klasik Android 8–10. Mengklasifikasikan *Voice Notes*, *Stickers*, `.Statuses`, database backup lama `msgstore-*.crypt*` (selalu melindungi `msgstore.db.crypt*` dan backup terbaru), serta perlindungan wajib subfolder `Sent/` ke **Zona Tinjau Dulu**.
- **Tab "Jelajah & Alat", Pratinjau In-App Aman, & Gestur Interaksi:** Mengaktifkan kartu kategori pemindai, pencarian, filter & pengurutan real-time, *Pull-to-Refresh*, *Long-Press* multi-select dengan *haptic feedback*, menu titik tiga (`⋮`) (*Pratinjau Detail*, *Lindungi Folder ke Whitelist*, *Pilih Semua di Folder Ini*), pratinjau foto via Coil `3.7.0` dan pemutar audio `MediaPlayer` untuk *Voice Notes* (`DisposableEffect` -> `onDispose`), serta bar aksi bawah dengan ringkasan audit transparan menjelang eksekusi *Hybrid Safe Trash* di `v0.6.0`.
- **Pengujian Unit & Robolectric (`4.18.1`):** Penambahan `SafeJunkScannerTest`, `MessengerCleanerAnalyzerTest`, dan `ScanResultFilterSortTest`.

## [0.3.0] - 2026-12-15

### Ditambahkan
- **Mesin Penjelajah Non-Rekursif Lintas-OEM:** `NonRecursiveFileWalker` berbasis `ArrayDeque` dengan batas kedalaman maksimal `64`, proteksi *symlink loop* & penghitungan ganda berbasis `canonicalPath` (`Locale.ROOT`), penghormatan `WhitelistMatcher`, pengaman jalur lintas-profil (*Dual Apps / Work Profile / Private Space*), serta pengukuran ukuran fisik disk nyata (`DiskBlockStat` `Os.stat` `st_blocks * 512L`).
- **Keamanan & Kestabilan Pemindaian:** `ScanMutex` untuk memastikan hanya satu proses audit berjalan pada satu waktu, serta `ThermalThrottleMonitor` yang membaca status termal (`PowerManager.addThermalStatusListener`) dan mode hemat daya untuk menerapkan jeda adaptif ringan.
- **Layanan Latar Depan, MicroSD/OTG, & Deteksi Baterai OEM:** `ScanForegroundService` (`dataSync`) dengan notifikasi progres real-time dan tombol **Hentikan**, `StorageVolumeDetector` untuk memantau penyimpanan internal maupun **MicroSD / USB OTG**, serta `OemBatteryDetector` dengan tips ramah pemula dan pintasan pengaturan baterai per merek OEM.
- **Peta Ruang Interaktif (*Treemap*) & Live ETA di Beranda:** Tombol **Audit Ruang Penyimpanan** dengan *live counter* (jumlah file, ukuran fisik, kecepatan file/detik, folder aktif, dan ETA berbasis *Exponential Moving Average* / `EMA`), efek *skeleton shimmer* ramah *Reduce Motion*, dan visualisasi *Treemap* proporsional dengan `ModalBottomSheet` rincian folder teratas.
- **Pengujian Unit & Robolectric (`4.18.1`):** Penambahan `NonRecursiveFileWalkerTest`, `TreemapLayoutCalculatorTest`, dan `ThermalThrottleMonitorTest` untuk menguji batas kedalaman, anti-*symlink loop*, ETA *EMA*, proporsi *Treemap*, dan *thermal throttling*.

## [0.2.0] - 2026-12-15

### Ditambahkan
- **Manajemen Whitelist Folder Tanpa Ketik Path:** Pengelolaan folder yang dilindungi lewat menu **Daftar Whitelist** di tab Pengaturan menggunakan `WhitelistDao` & `WhitelistRepository` (Room 3 `WAL`) dengan pencegahan duplikat berbasis `canonicalPath` dan dialog konfirmasi hapus.
- **Resolusi SAF & Anti-Prefix Palsu:** `SafUriResolver` untuk memetakan URI *Storage Access Framework* (`primary` maupun SD card/OTG) ke `canonicalPath`, serta `WhitelistMatcher` yang memeriksa batas pemisah folder (`File.separator`) agar folder bernama mirip tidak keliru dianggap terlindungi.
- **Fallback Pemilih Folder Internal (Custom ROM Debloat):** Penanganan otomatis `ActivityNotFoundException` saat `OpenDocumentTree` tidak tersedia dengan menampilkan `ModalBottomSheet` Pemilih Folder Internal yang dapat dinavigasi hanya lewat ketukan.
- **Backup & Restore Pengaturan (`.json`):** Fitur **Ekspor** (`MassVoid-Backup-v0.2.0.json`) dan **Impor** pengaturan (`dynamicColorEnabled`, `themeMode`, `selectedLauncherAlias`) beserta daftar Whitelist lewat `MassVoidBackupPayload` dan `SettingsBackupManager` (`Locale.ROOT`), lengkap dengan validasi `appId`, `schemaVersion`, dan *upsert* aman.
- **Pengujian Unit & Robolectric (`4.18.1`):** Penambahan `WhitelistMatcherTest`, `WhitelistRepositoryTest`, dan `SettingsBackupManagerTest` untuk memverifikasi pencocokan path, integritas Room 3, *round-trip* JSON, dan ketahanan terhadap berkas korup.

## [0.1.0] - 2026-12-14

### Ditambahkan
- **Fondasi Aplikasi & Cold Start Cepat:** Inisialisasi `MassVoidApp` tanpa beban I/O berat dan dukungan `core-splashscreen`.
- **Database Lokal Room 3 (`WAL`):** `MassVoidDatabase` memakai `AndroidSQLiteDriver` dengan mode `PRAGMA journal_mode=WAL;` dan 5 entitas siap pakai (`VoidTrashEntity`, `FileHashCacheEntity`, `WhitelistEntity`, `CleanupHistoryEntity`, `BugDraftEntity`).
- **Audit Kapasitas Real-Time:** Dashboard Beranda menggunakan `StorageStatsManager` dengan fallback `StatFs`, audit blok fisik `DiskBlockStat` (`st_blocks * 512L`), dan ringkasan `CleanupHistoryEntity`.
- **Keamanan & Standar Locale:** `FileSafeguards` untuk memeriksa nilai balik `Boolean` setiap operasi `File`, serta `LocaleFormatters` (`id-ID` SI desimal untuk UI dan `Locale.ROOT` untuk logika internal).
- **Sistem Desain *Tactile Clean Utility*:** Dukungan tema Terang/Gelap/Sistem, toggle *Dynamic Color* (default nonaktif), tipografi Plus Jakarta Sans + Inter + JetBrains Mono (`tnum`), dan dukungan *Reduce Motion*.
- **Onboarding & Izin Jujur:** Layar fallback SDK minimum, layar persetujuan awal 100% offline, dan permintaan izin penyimpanan *Just-in-Time* yang tetap memberi akses Beranda dengan banner pengingat bila ditolak.
- **Navigasi Adaptif & Pengganti Ikon:** Navigasi 4 tab (`NavigationSuiteScaffold` + Navigation 3 dengan *Predictive Back*) serta 4 variasi ikon adaptif (`Default`, `Emerald`, `Mono`, `Slate`) via `<activity-alias>`.
- **Pengujian, Smart CI/CD, & Standar Open-Source:** Unit & Robolectric test (`FileSafeguardsTest`, `FormatterLocaleTest`, `MassVoidDatabaseTest`), workflow GitHub Actions aman untuk *fork*, Dependabot, lisensi GPL-3.0, serta dokumentasi komunitas.

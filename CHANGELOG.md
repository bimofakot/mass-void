# Changelog

Semua perubahan penting pada **Mass Void** dicatat dalam berkas ini mengikuti format [Keep a Changelog](https://keepachangelog.com/id-ID/1.1.0/) dan [Semantic Versioning](https://semver.org/).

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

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

### Fase 4: Ekosistem Android & Rilis Final

- [x] **v0.9.0 — Widget Glance, *Shortcuts*, & Status Sistem** *(+ patch `v0.9.1–v0.9.2`)*
  - Home Screen Widget **Jetpack Glance `1.2.0`** responsif (`SizeMode.Responsive`, murni vektor/teks patuh batas memori Android 17).
  - *App Shortcuts* launcher dinamis (langsung menargetkan `MainActivity` sejak `v0.9.4`), pengingat ringan `WorkManager` (`7 / 14 hari` opsional), & halaman **Status Sistem & Izin**.
  - Perbaikan pembaruan UI/Switch tertahan pada *Navigation 3* dengan memindahkan koleksi `StateFlow` ke dalam cakupan `NavEntry` (`v0.9.1`).
  - Optimasi *motion* & performa UI (`MotionScheme.standard()`, *drag* kartu *Swipe Declutter* fase *layer*, shimmer & progres fase *draw*, hapus *alpha layer* treemap berlebih, & thumbnail daftar tanpa *crossfade*) (`v0.9.2`).

- [ ] **v1.0.0 — Bug Report, *Crash Catcher*, & Rilis Stabil**
  - **Laporkan Bug / Masukan** ke `report.massbim.my.id` (`app_id = "mass_void"`, max 3 screenshot, *Locked ON*, `PathSanitizer`, cooldown 5 menit) & *Local Crash Catcher*.
  - Halaman *Tentang & Privasi*, `fastlane` metadata (`id-ID`/`en-US`), audit akhir TalkBack/performa, & `README.md` ber-GIF demo.
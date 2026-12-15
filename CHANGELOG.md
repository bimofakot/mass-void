# Changelog

Semua perubahan penting pada **Mass Void** dicatat dalam berkas ini mengikuti format [Keep a Changelog](https://keepachangelog.com/id-ID/1.1.0/) dan [Semantic Versioning](https://semver.org/).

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

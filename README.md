<div align="center">
  <img src="assets/banner.svg" alt="Mass Void Banner" width="100%" />

  <br /><br />

  [![Build & Release](https://img.shields.io/github/actions/workflow/status/bimofakot/mass-void/ci-release.yml?branch=main&style=for-the-badge&label=CI%20%26%20Rilis)](https://github.com/bimofakot/mass-void/actions/workflows/ci-release.yml)
  [![Rilis Terbaru](https://img.shields.io/github/v/release/bimofakot/mass-void?include_prereleases&style=for-the-badge&label=Rilis&color=3B5BFD)](https://github.com/bimofakot/mass-void/releases)
  [![Lisensi GPL-3.0](https://img.shields.io/github/license/bimofakot/mass-void?style=for-the-badge&label=Lisensi&color=10B981)](LICENSE)
  [![Platform Android](https://img.shields.io/badge/Android-8.0%2B%20(API%2026)-34D399?style=for-the-badge&logo=android&logoColor=white)](https://github.com/bimofakot/mass-void)

  <br />

  **Pembersih dan audit penyimpanan Android 100% jujur, non-root, gratis, bebas iklan, dan bebas pelacak pihak ketiga.**
  <br />
  Dibangun oleh **Massbim Dev** (`bimo@massbim.my.id`) • Lisensi **GNU GPL-3.0**
</div>

---

## Kenapa Mass Void Ada?

Banyak aplikasi pembersih di Android penuh iklan agresif, angka kapasitas yang dilebih-lebihkan, atau klaim "boost RAM" palsu. **Mass Void** hadir dengan pendekatan sebaliknya:

- **100% Jujur & Transparan:** Membaca kapasitas asli perangkat lewat `StorageStatsManager` / `StatFs` dengan satuan desimal SI standar Android (`1 GB = 1.000.000.000 byte`) dan mengaudit blok disk fisik nyata lewat `DiskBlockStat` (`Os.stat().st_blocks * 512L`).
- **Offline & Tanpa Pelacak:** Tidak ada SDK iklan, tidak ada telemetri, dan tidak ada unggah data ke server mana pun.
- **Aman untuk Pemula:** Rencana perlindungan `Whitelist` dan karantina lokal `.massvoid_trash` (*Restore* sebelum hapus permanen) agar berkas penting tidak hilang karena salah ketuk.

---

## Status Rilis Saat Ini: `v0.1.0`

> [!NOTE]
> Versi **`v0.1.0`** adalah rilis fondasi yang berfokus pada arsitektur bersih, database lokal `Room 3` (`WAL`), sistem desain, izin jujur, dan audit kapasitas real-time. Fitur pembersihan aktif akan dirilis bertahap sesuai [ROADMAP.md](ROADMAP.md).

<details>
<summary><strong>Lihat Fitur & Arsitektur di v0.1.0</strong></summary>

1. **Cold Start Cepat:** `MassVoidApp` tanpa I/O berat di `onCreate()` + `core-splashscreen`.
2. **Database Room 3 (`WAL`):** 5 entitas inti siap pakai (`VoidTrashEntity`, `FileHashCacheEntity`, `WhitelistEntity`, `CleanupHistoryEntity`, `BugDraftEntity`) menggunakan `AndroidSQLiteDriver`.
3. **Desain *Tactile Clean Utility*:** Material 3 dengan toggle *Dynamic Color* (default nonaktif), pilihan mode tema (Ikuti Sistem / Terang / Gelap), tipografi Plus Jakarta Sans + Inter + JetBrains Mono (`tnum`), dan hormat *Reduce Motion*.
4. **Onboarding Jujur & Izin *Just-in-Time*:** Layar persetujuan awal, izin penyimpanan adaptif (`MANAGE_EXTERNAL_STORAGE` Android 11+ / `READ+WRITE` Android 8–10), serta fallback ramah jika dilewati.
5. **Navigasi 4 Tab Adaptif:** `NavigationSuiteScaffold` + Navigation 3 dengan *Predictive Back*, dashboard kapasitas real-time, daftar modul mendatang interaktif, dan pengubah 4 variasi ikon peluncur (`Default`, `Emerald`, `Mono`, `Slate`).

</details>

---

## Tumpukan Teknologi

| Komponen | Teknologi |
| --- | --- |
| Bahasa & UI | Kotlin `2.5.0`, Jetpack Compose BOM `2026.12.00`, Material 3 |
| Navigasi | Jetpack Navigation 3 (`1.2.2`) + `NavigationSuiteScaffold` |
| Database & Preferensi | `androidx.room3` (`3.0.3`, `WAL`) + `AndroidSQLiteDriver` + DataStore |
| Pengujian | JUnit 4 + Robolectric `4.18.1` |
| Toolchain | Gradle `9.9.4`, AGP `9.5.3`, Java 17 (Compile) / JDK 21 (CI) |

---

## Cara Build & Uji Lokal

```bash
# 1. Klon repositori
git clone https://github.com/bimofakot/mass-void.git
cd mass-void

# 2. Jalankan Unit & Robolectric Tests
./gradlew testDebugUnitTest

# 3. Bangun APK Debug
./gradlew assembleDebug
```

---

## Berkontribusi & Dukungan

- Peta jalan fitur lengkap tersedia di [ROADMAP.md](ROADMAP.md).
- Catatan rilis tersedia di [CHANGELOG.md](CHANGELOG.md).
- Panduan kontribusi tersedia di [CONTRIBUTING.md](CONTRIBUTING.md).
- Pertanyaan, masukan, atau laporan keamanan: **[bimo@massbim.my.id](mailto:bimo@massbim.my.id)**.

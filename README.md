<div align="center">
  <img src=".github/assets/banner.svg" alt="Mass Void Banner" width="100%" />

  <br /><br />

  <!-- Baris Badge Utama -->
  <a href="https://github.com/bimofakot/mass-void/releases/latest">
    <img src="https://img.shields.io/github/v/release/bimofakot/mass-void?style=for-the-badge&color=3B5BFD&label=Rilis%20Terbaru" alt="Rilis Terbaru" />
  </a>
  <a href="https://github.com/bimofakot/mass-void/releases">
    <img src="https://img.shields.io/github/downloads/bimofakot/mass-void/total?style=for-the-badge&color=10B981&label=Total%20Unduhan" alt="Total Unduhan" />
  </a>
  <a href="https://github.com/bimofakot/mass-void/actions/workflows/ci.yml">
    <img src="https://img.shields.io/github/actions/workflow/status/bimofakot/mass-void/ci.yml?branch=main&style=for-the-badge&label=CI%20Build" alt="CI Build" />
  </a>
  <a href="LICENSE">
    <img src="https://img.shields.io/github/license/bimofakot/mass-void?style=for-the-badge&color=334155&label=Lisensi" alt="Lisensi GPL-3.0" />
  </a>

  <br />

  <!-- Baris Badge Teknologi -->
  <img src="https://img.shields.io/badge/Android-8.0%20--%2017-0F172A?style=flat-square&logo=android&logoColor=34D399" alt="Android 8.0 - 17" />
  <img src="https://img.shields.io/badge/Kotlin-2.5.0-0F172A?style=flat-square&logo=kotlin&logoColor=8FA8FF" alt="Kotlin 2.5.0" />
  <img src="https://img.shields.io/badge/Jetpack%20Compose-Material%203-0F172A?style=flat-square&logo=jetpackcompose&logoColor=34D399" alt="Jetpack Compose" />
  <img src="https://img.shields.io/badge/Pelacak%20%26%20Iklan-0%25-0F172A?style=flat-square&logo=adguard&logoColor=10B981" alt="Nol Iklan" />

  <br /><br />

  <p align="center">
    <strong>Aplikasi pembersih &amp; audit penyimpanan Android yang 100% jujur, ringan, bebas iklan, dan open-source.</strong><br />
    Dibangun dengan arsitektur modern oleh <strong>Massbim Dev</strong> untuk pengguna awam maupun <em>power user</em>.
  </p>

  <p align="center">
    <a href="https://github.com/bimofakot/mass-void/releases/latest"><strong>Unduh APK</strong></a> •
    <a href="#tampilan-aplikasi">Tampilan</a> •
    <a href="#fitur-unggulan">Fitur</a> •
    <a href="ROADMAP.md">Roadmap</a> •
    <a href="CHANGELOG.md">Changelog</a> •
    <a href="https://github.com/bimofakot/mass-void/issues">Laporkan Bug</a>
  </p>
</div>

---

> [!IMPORTANT]
> **Janji Kejujuran Mass Void:** Tidak ada tombol palsu seperti *"RAM Booster"*, *"CPU Cooler"*, atau animasi pembersihan fiktif. Semua angka kapasitas dihitung langsung dari blok disk fisik sistem (`Os.stat`) menggunakan satuan SI desimal (`1 GB = 1.000.000.000 byte`) agar identik dengan Setelan HP Android.

---

## Mengapa Memilih Mass Void?

<table>
  <tr>
    <td width="50%" valign="top">
      <h3>Nol Iklan &amp; Nol Pelacak</h3>
      Tidak ada SDK iklan, tidak ada analitik tersembunyi, dan tidak ada pengiriman data pribadi. Semua pemindaian berjalan 100% lokal di perangkatmu.
    </td>
    <td width="50%" valign="top">
      <h3>Tinggal Beberapa Klik Beres</h3>
      Hasil audit dipisah tegas menjadi <strong>Zona Aman</strong> (otomatis terpilih) dan <strong>Zona Tinjau Dulu</strong> agar foto, dokumen, atau media penting tidak pernah terhapus tanpa sengaja.
    </td>
  </tr>
  <tr>
    <td width="50%" valign="top">
      <h3>Tahan Lintas Merk HP</h3>
      Dirancang khusus menghadapi keunikan ROM Samsung (One UI), Xiaomi (HyperOS/MIUI), Oppo/Realme (ColorOS), Vivo (FuntouchOS), hingga AOSP murni.
    </td>
    <td width="50%" valign="top">
      <h3>Desain Adaptif &amp; Nyaman</h3>
      Mengusung gaya <em>Tactile Clean Utility</em> berbasis Material 3 dengan tema Gelap/Terang/Dynamic Color, 4 variasi ikon, dukungan TalkBack, dan tata letak responsif hingga layar tablet.
    </td>
  </tr>
</table>

---

## Tampilan Aplikasi

<div align="center">
  <img src=".github/assets/preview.svg" alt="Pratinjau Antarmuka Mass Void" width="100%" />
  <br />
  <sub><i>Ilustrasi antarmuka Tactile Clean Utility Mass Void — screenshot perangkat asli &amp; demo GIF penuh akan ditambahkan saat rilis v1.0.0.</i></sub>
</div>

---

## Fitur Unggulan

> [!TIP]
> Aplikasi ini dikembangkan bertahap menuju rilis stabil `v1.0.0`. Pantau progres fitur yang sedang dikerjakan maupun yang akan datang di **[ROADMAP.md](ROADMAP.md)**.

- **Audit Penyimpanan Real-Time:** Penjelajah direktori non-rekursif (*anti-symlink loop*), penghitung blok disk fisik, estimasi sisa waktu (*ETA*), dukungan **MicroSD / USB OTG**, serta **Peta Ruang Interaktif (*Treemap*)**.
- **Perlindungan Data Cerdas:** Pengelolaan **Whitelist** folder tanpa ketik path manual (SAF + *fallback* pemilih folder internal untuk custom ROM) serta **Backup/Restore** pengaturan ke berkas `.json`.
- **Ketahanan Perangkat:** Pengaturan suhu adaptif (*thermal throttling*) saat memindai puluhan ribu file agar HP tidak cepat panas atau *lag*.
- **Pembersih & Utilitas Jujur Non-Root (`v0.9.0`):** Pembersih sampah aman &amp; WhatsApp/Telegram (`Android/media`), deteksi duplikat 3-tahap &amp; foto mirip (`dHash64`), *Smart APK Manager*, *CorpseFinder* (+ Shizuku opsional), *Hybrid Safe Trash* 3-Tier terintegrasi Galeri + *Auto-Purge*, ***Swipe Declutter*** adaptif dengan Undo, ***Media Squeezer*** (penjagaan EXIF, *Motion Photo*, &amp; *Ultra HDR Gainmap*), ***AppControl &amp; APK Extractor*** (`.apk` / `.apks` + *Unused Apps Detector*), ***Dual-Mode App Cache Cleaner*** (*StorageStatsManager*, Mode Universal lintas-OEM, Mode Batch *AccessibilityService* 15 detik, panduan *Restricted Settings* &amp; *Advanced Protection*, serta Shizuku), serta *In-App Auto-Update* terverifikasi `SHA256SUMS.txt`.
- **Ekosistem Android (`v0.9.0`):** Home Screen Widget **Jetpack Glance `1.2.0`** murni vektor/teks, ***App Shortcuts* launcher**, **Pengingat Audit Ringan** opsional berbasis `WorkManager`, dan halaman **Status Sistem &amp; Izin**. *(Tahap akhir: Laporkan Bug &amp; Rilis Stabil `v1.0.0`).*
- **Stabilitas & Optimasi Performa (`v0.9.1–v0.9.2`):** Perbaikan pembaruan UI/Switch tertahan pada *Navigation 3* (`v0.9.1`), serta optimasi *motion* standar, gestur *Swipe Declutter* fase *layer*, shimmer &amp; bar progres fase *draw*, penghapusan *alpha layer* treemap berlebih, dan *scroll* thumbnail tanpa *crossfade* (`v0.9.2`).

---

## Cara Pasang & Verifikasi

1. Unduh berkas `MassVoid-v*.apk` terbaru dari halaman **[GitHub Releases](https://github.com/bimofakot/mass-void/releases/latest)**.
2. *(Disarankan untuk pembaruan otomatis)* Pasang lewat **[Obtainium](https://github.com/ImranR98/Obtainium)** dengan menyalin URL repositori berikut:
   ```text
   https://github.com/bimofakot/mass-void
   ```
3. Verifikasi keaslian berkas APK sebelum dipasang menggunakan berkas `SHA256SUMS.txt` yang selalu disertakan pada setiap rilis:
   ```bash
   sha256sum -c SHA256SUMS.txt
   ```

> [!NOTE]
> Mulai **v0.6.2**, identitas paket (`applicationId`) resmi berubah dari `com.massvoid.massbim` menjadi **`com.massbim.massvoid`**. Pengguna versi `v0.6.1` ke bawah perlu memasang APK `v0.6.2` secara manual dari GitHub Releases (dan dapat menghapus versi lama setelahnya).

<details>
<summary><b>Transparansi Izin Android (Klik untuk melihat alasan setiap izin)</b></summary>
<br />

Mass Void menerapkan prinsip **Just-in-Time Permission** (izin baru diminta tepat saat kamu memakai fiturnya):

| Izin | Kapan Diminta? | Tujuan Jujur |
| :--- | :--- | :--- |
| **Akses Semua File** (`MANAGE_EXTERNAL_STORAGE` / Storage) | Setelah layar persetujuan awal | Memindai folder sementara, `.thumbnails`, duplikat, dan *Messenger Cleaner* di penyimpanan internal/SD. |
| **Notifikasi** (`POST_NOTIFICATIONS`) | Saat memulai audit latar belakang / pengingat | Menampilkan progres pemindaian real-time dengan tombol Hentikan. |
| **Akses Penggunaan** (`PACKAGE_USAGE_STATS`) | Saat membuka fitur Cache / Aplikasi Jarang Dipakai | Membaca ukuran cache asli dari `StorageStatsManager` sistem. |
| **Aksesibilitas** *(Opsional)* | Hanya jika memilih Mode Otomatis *Cache Cleaner* | Membantu menekan tombol *"Hapus Cache"* pada halaman Info Aplikasi secara bertahap. |
| **Shizuku** *(Opsional)* | Hanya jika pengguna mengaktifkannya | Memperluas jangkauan pembersihan cache & sisa folder pada Android 11+. |

</details>

<details>
<summary><b>Arsitektur &amp; Cara Build dari Source Code</b></summary>
<br />

- **Toolchain:** AGP `9.5.3` • Gradle `9.9.4` • Kotlin `2.5.0` • KSP `2.3.16` • Target Kompilasi `JDK 17` *(CI memakai `JDK 21` untuk Robolectric SDK 36 & Job Summary)*
- **UI & Navigasi:** Jetpack Compose (`2026.12.00`) • Material 3 • Navigation 3 `1.2.2` • Coil `3.7.0`
- **Database & Utilitas:** Room 3 (`3.0.3` mode `WAL`) • DataStore `1.3.0` • WorkManager `2.12.0` • `android-core v0.5.1`
- **Keamanan Build:** `dependenciesInfo` & `vcsInfo` dinonaktifkan agar bersih dan *reproducible* untuk F-Droid/Obtainium.

```bash
git clone https://github.com/bimofakot/mass-void.git
cd mass-void
./gradlew testDebugUnitTest assembleDebug
```

</details>

---

## Kontribusi, Keamanan, & Lisensi

Kontribusi kode, terjemahan, maupun laporan bug sangat kami hargai:

- **[CONTRIBUTING.md](CONTRIBUTING.md)** — Panduan kontribusi & konvensi commit.
- **[CODE_OF_CONDUCT.md](CODE_OF_CONDUCT.md)** — Kode etik komunitas.
- **[SECURITY.md](SECURITY.md)** — Kebijakan pelaporan celah keamanan.
- **Kontak Pengembang:** Massbim Dev (`bimo@massbim.my.id`)

<div align="center">
  <br />
  <sub>Dilisensikan di bawah <a href="LICENSE"><b>GNU General Public License v3.0 (GPL-3.0)</b></a> • Dibangun dengan jujur oleh <b>Massbim Dev</b></sub>
</div>
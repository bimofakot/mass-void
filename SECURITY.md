# Kebijakan Keamanan (Security Policy)

Keamanan data pengguna dan keutuhan penyimpanan perangkat adalah prioritas utama **Mass Void**. Kami berkomitmen menjaga aplikasi ini 100% bebas iklan, bebas pelacak, dan transparan.

## Versi yang Didukung

Sebagai proyek rilis bergulir (*rolling release*), pembaruan keamanan hanya diberikan untuk rilis terbaru di branch `main` dan halaman [GitHub Releases](https://github.com/bimofakot/mass-void/releases/latest).

| Versi | Status Dukungan |
| :--- | :---: |
| **Rilis terbaru** (`latest` di GitHub Releases) | ✅ Didukung |
| **Versi lama** (di bawah rilis terbaru) | ❌ Tidak Didukung |

## Melaporkan Celah Keamanan

> **Penting:** Mohon **jangan** melaporkan celah keamanan melalui *GitHub Issues* publik agar pengguna lain tidak berisiko sebelum perbaikan dirilis.

Kirimkan laporan kerentanan secara privat melalui salah satu jalur berikut:
- **GitHub Security Advisories (Disarankan):** Tab **Security → Advisories → Report a vulnerability** di repositori `bimofakot/mass-void`.
- **Email:** `bimo@massbim.my.id`
- **Subjek:** `[SECURITY] Mass Void - <Ringkasan Masalah>`

Sertakan informasi berikut bila memungkinkan:
1. Versi **Mass Void**, versi Android, dan merk/ROM perangkat (misal: HyperOS, One UI, ColorOS, AOSP).
2. Langkah reproduksi yang jelas atau *proof-of-concept*.
3. Dampak potensial (misal: *path traversal*, *symlink* traversal, korupsi/kehilangan data, *Intent hijacking*, atau celah izin `AccessibilityService` / `Shizuku`).

### Waktu Respons
- **Konfirmasi penerimaan:** Maksimal `48 jam`.
- **Evaluasi & rencana perbaikan:** Maksimal `7 hari kerja`.

## Verifikasi Keaslian Rilis
Setiap berkas APK resmi di GitHub Releases selalu ditandatangani dengan *signing key* privat milik **Massbim Dev** dan disertai berkas `SHA256SUMS.txt` untuk verifikasi integritas.

## Catatan Ruang Lingkup Izin
Izin sensitif (`MANAGE_EXTERNAL_STORAGE`, `PACKAGE_USAGE_STATS`, `BIND_ACCESSIBILITY_SERVICE`, `QUERY_ALL_PACKAGES`, dan `REQUEST_INSTALL_PACKAGES`) digunakan semata-mata untuk fungsi inti pembersihan, analisis penyimpanan, serta pembaruan mandiri (*self-update* APK terverifikasi) pada distribusi GitHub Releases. Tidak ada pengiriman isi file pengguna atau pelacakan pihak ketiga.
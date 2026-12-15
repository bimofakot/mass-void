# Kebijakan Keamanan (Security Policy)

Keamanan data pengguna dan keutuhan penyimpanan perangkat adalah prioritas utama **Mass Void**. Kami berkomitmen menjaga aplikasi ini 100% bebas iklan, bebas pelacak, dan transparan.

## Versi yang Didukung

Pembaruan keamanan hanya diberikan untuk rilis terbaru di branch `main` dan halaman [GitHub Releases](https://github.com/bimofakot/mass-void/releases).

| Versi | Status Dukungan |
| :--- | :---: |
| `0.3.x` (Terbaru) | ✅ Didukung |
| `< 0.3.0` | ❌ Tidak Didukung |

## Melaporkan Celah Keamanan

> **Penting:** Mohon **jangan** melaporkan celah keamanan melalui *GitHub Issues* publik agar pengguna lain tidak berisiko sebelum perbaikan dirilis.

Kirimkan laporan kerentanan secara privat melalui email ke:
- **Email:** `bimo@massbim.my.id`
- **Subjek:** `[SECURITY] Mass Void - <Ringkasan Masalah>`

Sertakan informasi berikut bila memungkinkan:
1. Versi **Mass Void**, versi Android, dan merk/ROM perangkat (misal: HyperOS, One UI, ColorOS, AOSP).
2. Langkah reproduksi yang jelas atau *proof-of-concept*.
3. Dampak potensial (misal: *path traversal*, penghapusan di luar target, *Intent hijacking*, atau celah izin `AccessibilityService` / `Shizuku`).

### Waktu Respons
- **Konfirmasi penerimaan:** Maksimal `48 jam`.
- **Evaluasi & rencana perbaikan:** Maksimal `7 hari kerja`.

## Verifikasi Keaslian Rilis
Setiap berkas APK resmi di GitHub Releases selalu ditandatangani dengan *signing key* privat milik **Massbim Dev** dan disertai berkas `SHA256SUMS.txt` untuk verifikasi integritas.
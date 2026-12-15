# Panduan Kontribusi Mass Void

Terima kasih sudah tertarik ikut membangun **Mass Void**! Proyek ini bertujuan menghadirkan aplikasi pembersih & audit penyimpanan Android yang **100% jujur, non-root, tanpa iklan, dan tanpa pelacak**.

## Alur Kontribusi

1. **Fork** repositori `bimofakot/mass-void`.
2. Buat branch baru dari `main` dengan nama yang jelas:
   - `feat/nama-fitur` untuk fitur baru
   - `fix/ringkasan-bug` untuk perbaikan bug
   - `docs/ringkasan` untuk pembaruan dokumentasi
3. Pastikan seluruh pengujian lulus sebelum membuat *Pull Request*:
   ```bash
   ./gradlew testDebugUnitTest
   ```
4. Buat **Pull Request** ke branch `main` dan jelaskan perubahanmu dengan ringkas.

## Aturan Teknis Wajib

Setiap kontribusi kode wajib mematuhi standar arsitektur **Mass Void**:

- **Tanpa Fitur Palsu & Tanpa Pelacak:** Dilarang keras menambahkan SDK iklan, analitik, telemetri, atau fitur palsu (*RAM booster*, *CPU cooler*).
- **Kepatuhan Kotlin `2.5.0`:** Semua operasi `File.delete()`, `File.renameTo()`, dan `File.mkdirs()` wajib dibungkus melalui `FileSafeguards` (mematuhi *Unused Return Value Checker*).
- **Compose `1.13+` & Aksesibilitas:** Hindari API *deprecated*; gunakan `MaterialTheme.motionScheme`, `ModalBottomSheet(skipPartiallyExpanded = true)`, area sentuh minimal `48.dp`, dan dukungan *TalkBack*.
- **Aturan Locale:** Gunakan `id-ID` + `Formatter.formatFileSize()` untuk tampilan ukuran file di UI, serta `Locale.ROOT` untuk logika path, database `Room 3`, dan serialisasi JSON.
- **Database `Room 3` (`androidx.room3`):** Setiap perubahan skema tabel wajib menyertakan ekspor skema dan `AutoMigration` agar data *Trash* dan *Whitelist* pengguna tidak hilang.

## Konvensi Pesan Commit

Gunakan format *Conventional Commits*:
- `feat:` penambahan fitur baru
- `fix:` perbaikan bug
- `docs:` perubahan dokumentasi (`README.md`, `ROADMAP.md`, `CHANGELOG.md`)
- `test:` penambahan atau perbaikan unit/Robolectric test
- `chore:` pembaruan dependensi atau konfigurasi CI/CD

## Kontak
Jika ada pertanyaan teknis sebelum memulai kontribusi besar, silakan buka *Discussion/Issue* atau hubungi **Massbim Dev** di `bimo@massbim.my.id`.
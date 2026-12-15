## Ringkasan Perubahan

Jelaskan secara singkat apa yang diubah atau ditambahkan di PR ini.

## Jenis Perubahan

- [ ] Perbaikan bug (*Bug fix*)
- [ ] Fitur baru (*Feature*)
- [ ] Refactor / Pembersihan kode
- [ ] Dokumentasi / CI/CD

## Daftar Periksa Wajib

- [ ] Kode memakai Kotlin & Jetpack Compose sesuai aturan proyek.
- [ ] Operasi `File.delete()`, `renameTo()`, dan `mkdirs()` dibungkus lewat `FileSafeguards`.
- [ ] Teks UI berada di `strings.xml` (Bahasa Indonesia) dan ukuran file memakai `Locale("id", "ID")`.
- [ ] Logika internal, database, dan JSON memakai `Locale.ROOT`.
- [ ] `./gradlew testDebugUnitTest` lulus tanpa error.

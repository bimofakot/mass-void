# Panduan Berkontribusi di Mass Void

Terima kasih telah tertarik ikut membangun **Mass Void**! Proyek ini berlisensi **GNU GPL-3.0** dan menjunjung prinsip **100% jujur, non-root, bebas iklan, dan bebas pelacak**.

## Prinsip Utama Kode

1. **Bahasa & Locale:**
   - UI memakai Bahasa Indonesia yang santai, jelas, dan ramah pemula dengan tetap mempertahankan istilah teknis umum (*Cache, Trash, Scan, Whitelist, Hash, Draft, Changelog, CI/CD, Restore, Backup*).
   - Format ukuran file di UI wajib memakai `LocaleFormatters.formatFileSizeDisplay()` (`id-ID`, SI desimal `1 GB = 1.000.000.000 B`).
   - Logika internal, SQL, dan JSON wajib memakai `Locale.ROOT`.
2. **Keamanan Berkas (`FileSafeguards`):**
   - Jangan memanggil `File.delete()`, `File.renameTo()`, atau `File.mkdirs()` secara langsung tanpa memeriksa hasil `Boolean`-nya—selalu gunakan `FileSafeguards`.
3. **UI & Aksesibilitas:**
   - Ikuti palet *Tactile Clean Utility*, ukuran target sentuh minimal `48.dp`, hormati *Reduce Motion*, dan gunakan komponen Material 3 modern (`FlexBox`, `NavigationSuiteScaffold`, `ModalBottomSheet(skipPartiallyExpanded = true)`).

## Menjalankan Uji Lokal

```bash
./gradlew testDebugUnitTest
```

## Alur Pull Request

1. *Fork* repositori `https://github.com/bimofakot/mass-void` dan buat cabang baru (`feat/...` atau `fix/...`).
2. Pastikan seluruh unit test dan Robolectric test hijau.
3. Kirim Pull Request menggunakan template yang tersedia.

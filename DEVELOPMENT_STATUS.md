# Status Pengembangan Alzawy Launcher

Fase aktual: **PHASE 2 (Java Runtime) sedang dikerjakan.** Kriteria PHASE 2 belum terpenuhi karena JVM belum terbukti jalan di Android.

| Komponen | Status | Bukti |
|---|---|---|
| Proyek Android (Compose) | VERIFIED | APK dibangun GitHub Actions, berjalan di HP (screenshot) |
| Rust core | VERIFIED | `cargo test` 7/7 di host; dipanggil dari HP |
| JNI `init` | VERIFIED | Dashboard HP menampilkan "Inti Rust: siap" |
| JNI `importRuntime`, `listRuntimes` | IMPLEMENTED | Tes di host; belum diuji di HP |
| SQLite + migrasi | VERIFIED | `schema=2` tampil di HP |
| Runtime Manager: impor, ekstraksi aman, cek ABI, checksum | IMPLEMENTED | Tes unit (zip, tar.xz, path traversal, ABI salah, checksum salah) |
| Runtime Manager: unduh dari provider | NOT IMPLEMENTED | Belum ada sumber terverifikasi (URL dan checksum) |
| Runtime Manager: hapus runtime | NOT IMPLEMENTED | |
| JVM benar-benar jalan di Android | NOT IMPLEMENTED | Butuh arsip runtime arm64 dan uji di HP |
| Layar Java, dashboard, video latar | IMPLEMENTED | Terlihat di HP |
| Sidebar rel ikon + overlay | VERIFIED | Dites pemilik proyek di HP (buka-tutup berfungsi, sedikit patah) |
| Lensa kaca sidebar, animasi buka-tutup baru | IMPLEMENTED | Belum dites di HP |
| Layar Instance, Mod, Unduhan, Performa, Server, Pengaturan, Akun | NOT IMPLEMENTED | Hanya penanda fase |
| Minecraft Engine, Game Execution | NOT IMPLEMENTED | |
| Rilis ditandatangani | IMPLEMENTED | Workflow siap; menunggu secret keystore dari pemilik proyek |

## Masalah diketahui
- P2: video latar sumbernya 576x320, tidak bisa setajam HD asli. Butuh footage sumber beresolusi tinggi.
- P2: kode Kotlin hanya dikompilasi oleh GitHub Actions, belum ada tes Android otomatis.
- Belum ada benchmark (RAM, CPU, startup).

## Catatan perubahan
- 0.4.0: efek lensa kaca di sidebar (tekan lalu geser, monokrom, haptic), animasi buka-tutup menu lewat graphicsLayer, daftar menu tanpa scroll dengan tinggi baris adaptif.
- 0.3.0: sidebar rel ikon + overlay (perbaikan menu terpotong), kartu dashboard tidak terpotong, halaman dashboard bisa di-scroll, video loop 60 fps, ikon APK legacy.

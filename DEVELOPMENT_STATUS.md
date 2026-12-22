# Status Pengembangan Alzawy Launcher

Fase aktual: **PHASE 2 (Java Runtime) sedang dikerjakan.** Kriteria PHASE 2 belum terpenuhi: JVM belum terbukti jalan di Android.

| Komponen | Status | Bukti |
|---|---|---|
| Proyek Android (Compose) | VERIFIED | APK dibangun GitHub Actions, berjalan di HP |
| Rust core, JNI `init`, SQLite + migrasi | VERIFIED | `schema=2` dan "Inti Rust: siap" tampil di HP; `cargo test` 9/9 |
| Runtime Manager: impor, ekstraksi aman, cek ABI | VERIFIED | HP: runtime Java 1.8.0_472 aarch64 terdaftar `structure_ok` |
| Runtime Manager: tolak impor ganda, hapus runtime | IMPLEMENTED | Tes unit (host); belum dites di HP |
| Pengaturan tersimpan (SQLite via Rust) + saklar animasi latar | IMPLEMENTED | Tes unit (host); belum dites di HP |
| Runtime Manager: unduh dari provider | NOT IMPLEMENTED | Belum ada sumber terverifikasi (URL, checksum) |
| Unpack jar `.pack` pada runtime | NOT IMPLEMENTED | Lihat temuan JRE di bawah |
| JVM benar-benar jalan di Android | NOT IMPLEMENTED | Perlu langkah unpack, uji di HP, dan proses terpisah |
| Sidebar rel ikon + overlay | VERIFIED | Dites pemilik proyek di HP |
| Lensa kaca sidebar | IMPLEMENTED | Rekaman HP menunjukkan isi lensa tidak sejajar; diperbaiki di 0.4.1, belum dites ulang |
| Layar Instance, Mod, Unduhan, Performa, Server, Akun | NOT IMPLEMENTED | Hanya penanda fase |
| Minecraft Engine (PHASE 3), Game Execution (PHASE 4) | NOT IMPLEMENTED | |
| Rilis ditandatangani | IMPLEMENTED | Workflow siap; menunggu secret keystore dari pemilik proyek |

## Temuan JRE yang diimpor (JRE_ARM64_extracted.zip)
- Java 8 (1.8.0_472), `libjvm.so` aarch64, di-link ke linker Android (`/system/bin/linker64`), dependensi hanya libc/libm/libdl.
- Jar utama (`rt.jar`, `charsets.jar`, dll.) masih berformat `.pack` (sekitar 19 MB). JVM tidak bisa start sebelum jar ini di-unpack (Pack200). Opsi: jalankan `bin/unpack200` lewat linker, atau sertakan sebagai library native. Perlu diuji di HP.
- Java 8 hanya cocok untuk Minecraft lama. Minecraft 1.21.x butuh Java 21, jadi perlu runtime kedua.

## Masalah diketahui
- P2: video latar sumbernya 576x320, tidak bisa setajam HD asli. Butuh footage sumber beresolusi tinggi.
- P2: kode Kotlin hanya dikompilasi oleh GitHub Actions, belum ada tes Android otomatis.
- Belum ada benchmark (RAM, CPU, startup).

## Catatan perubahan
- 0.4.1: isi lensa kaca sejajar dengan item asli; saklar animasi latar di Pengaturan (mati = gambar diam, tanpa decoder); impor runtime ganda ditolak; tombol hapus runtime; inti Rust dibuka sekali di level aplikasi.
- 0.4.0: lensa kaca sidebar, animasi menu lewat graphicsLayer, daftar menu tanpa scroll dengan tinggi baris adaptif.
- 0.3.0: sidebar rel ikon + overlay, kartu dashboard tidak terpotong, video loop 60 fps, ikon APK legacy.

# Status Pengembangan Alzawy Launcher

Fase aktual: **0.6.0 — engine Rust (pemasangan versi + instance) terpasang; verifikasi APK baru di HP
masih ditunggu.** Kriteria PHASE 2 tetap baru terpenuhi setelah tombol "Uji JVM" berhasil di HP
(status runtime menjadi `jvm_ok`).

| Komponen | Status | Bukti |
|---|---|---|
| Proyek Android (Compose) | VERIFIED sampai 0.5.0 | APK 0.5.0 dibangun GitHub Actions, berjalan di HP; perubahan 0.6.0 belum di-build/diuji di HP |
| Rust core, JNI `init`, SQLite + migrasi | IMPLEMENTED (0.6.0) | Skema 3 (tabel `minecraft_versions`, `instances`); `cargo test` 23/23 di host; `schema=3` belum dilihat di HP |
| Runtime Manager: impor, ekstraksi aman, cek ABI | VERIFIED | HP: runtime Java 1.8.0_472 aarch64 terdaftar `structure_ok` |
| Runtime Manager: tolak impor ganda, hapus runtime | IMPLEMENTED | Tes unit (host); belum dites di HP |
| Pengaturan tersimpan (SQLite via Rust) + saklar animasi latar | IMPLEMENTED | Tes unit (host); belum dites di HP |
| Runtime Manager: unduh dari provider | NOT IMPLEMENTED | Belum ada sumber terverifikasi (URL, checksum) |
| Unpack jar `.pack` (Java 8) | NOT IMPLEMENTED | Tidak diprioritaskan: target Minecraft 1.21+ memakai Java 21/25 |
| Uji start JVM (dlopen libjvm + JNI_CreateJavaVM, proses terpisah) | IMPLEMENTED | Jalur dites dengan JDK 21 x86-64 di host (`cargo test`); belum diuji di Android arm64 |
| Runtime Java 21 dan 25 arm64 | IMPLEMENTED | Diaudit statis: build Android, modular, tanpa `.pack`; JRE 25 butuh `libc++_shared.so` (disertakan dari NDK oleh Gradle) |
| Daftar versi Minecraft 1.21+ dari manifest resmi (layar Unduhan) | IMPLEMENTED | Penyaringan dites dengan fixture manifest 936 versi; parsing 2x lebih cepat |
| Pemasangan versi Minecraft (client, library, asset) | IMPLEMENTED (engine + tombol UI) | `download.rs`/`install.rs`: unduhan paralel, mirror BMCLAPI, verifikasi SHA-1, `.part` atomik, skip file yang sudah ada, catat ke SQLite. Dites end-to-end dengan server HTTP lokal (unduh 4 berkas, jalan ulang 0 terunduh); **belum** diuji ke server Mojang/BMCLAPI asli dari HP |
| Manajemen instance + penyusun argumen launch | IMPLEMENTED (engine) | `instances.rs` (CRUD + folder), `launch.rs` (classpath, aturan OS, argumen JVM/game); tes unit; belum ada tombol Launch di UI |
| Loader Fabric/Forge/NeoForge | NOT IMPLEMENTED | Kolom `loader`/`loader_version` sudah ada di instance |
| Performa: optimasi engine | VERIFIED (host) | Lihat tabel benchmark di README; tes 23/23 |
| Performa: startup + RAM aplikasi di HP | INSTRUMENTED | `Perf.kt` (frame pertama, PSS, init core) → logcat `AlzawyPerf` + layar Pengaturan; video latar ditunda setelah frame pertama; angka HP belum ada |
| Sidebar rel ikon + overlay | VERIFIED | Dites pemilik proyek di HP |
| Lensa kaca sidebar | IMPLEMENTED | Ditulis ulang di 0.5.0; belum dites ulang di HP |
| Layar Instance, Mod, Performa, Server, Akun | NOT IMPLEMENTED | Hanya penanda fase |
| Minecraft Engine (PHASE 3), Game Execution (PHASE 4) | SEBAGIAN | Engine pasang versi/instance/argumen ada; eksekusi game dari UI belum |
| Rilis ditandatangani | IMPLEMENTED | Workflow siap; menunggu secret keystore dari pemilik proyek |

## Temuan JRE
- JRE 21 (21.0.1) dan JRE 25 (25.0.5): aarch64, linker Android, `lib/modules`, `libjvm.so` di `lib/server`. JRE 21 hanya butuh libc/libm/libdl. JRE 25 juga butuh `libc++_shared.so`.
- JRE 8 (JRE_ARM64_extracted.zip):
- Java 8 (1.8.0_472), `libjvm.so` aarch64, di-link ke linker Android (`/system/bin/linker64`), dependensi hanya libc/libm/libdl.
- Jar utama (`rt.jar`, `charsets.jar`, dll.) masih berformat `.pack` (sekitar 19 MB). JVM tidak bisa start sebelum jar ini di-unpack (Pack200). Opsi: jalankan `bin/unpack200` lewat linker, atau sertakan sebagai library native. Perlu diuji di HP.
- Java 8 hanya cocok untuk Minecraft lama. Minecraft 1.21.x butuh Java 21, jadi perlu runtime kedua.

## Lisensi
- Sejak 0.6.0 proyek ini **GPL-3.0** karena mem-port sebagian logika Nux Launcher (GPL-3.0).
  Atribusi lengkap di `NOTICE.md`; teks lisensi di `LICENSE`.
- Versi 0.5.0 dan sebelumnya dirilis MIT; versi 0.6.0 ke atas GPL-3.0.

## Masalah diketahui
- P2: video latar sumbernya 576x320, tidak bisa setajam HD asli. Butuh footage sumber beresolusi tinggi.
- P2: kode Kotlin hanya dikompilasi oleh GitHub Actions, belum ada tes Android otomatis; perubahan 0.6.0 belum terkompilasi lokal.
- Target "2x" baru terukur di sebagian jalur engine (hash SHA-256 ~4-6x, parsing manifest ~2x, DB baru ~2x); impor `.tar.xz` tetap lambat (dekompresi liblzma ~3.7 dtk untuk JRE 25). Startup + RAM seluruh aplikasi di HP belum terukur; jangan klaim 2x untuk keduanya sebelum ada log `AlzawyPerf` dari perangkat.
- Ekstraksi `.tar.xz` memakai decoder paralel liblzma; arsip JRE yang diuji hanya satu blok/laju tetap lambat.
- `listInstalledVersions` mencatat versi Minecraft di tabel `minecraft_versions`; pemasangan aset besar (ratusan MB) belum diuji pada jaringan nyata.

## Catatan perubahan
- 0.6.0: engine Rust untuk pemasangan versi Minecraft (manifest, library, asset, SHA-1, unduhan paralel + mirror BMCLAPI), instance, penyusun argumen launch; UI Unduhan dengan tombol Pasang + progres; instrumentasi performa (frame pertama, PSS, init core) dan tampilan di Pengaturan; video latar ditunda setelah frame pertama; optimasi engine (buffer 256 KB, SHA-NI/ASM sha2, liblzma paralel, parsing manifest tanpa alokasi, DB satu transaksi + pragma NORMAL, busy_timeout); lisensi pindah ke GPL-3.0 + `NOTICE.md`; versi 0.6.0 (versionCode 2).
- 0.5.0: lensa tanpa isi kembar (item asli dipotong di bawah lensa) dan lebih mulus; tombol Uji JVM (service proses `:jvm`); layar Unduhan menampilkan versi Minecraft 1.21+; izin INTERNET; libc++_shared.so disertakan.
- 0.4.1: isi lensa kaca sejajar dengan item asli; saklar animasi latar di Pengaturan (mati = gambar diam, tanpa decoder); impor runtime ganda ditolak; tombol hapus runtime; inti Rust dibuka sekali di level aplikasi.
- 0.4.0: lensa kaca sidebar, animasi menu lewat graphicsLayer, daftar menu tanpa scroll dengan tinggi baris adaptif.
- 0.3.0: sidebar rel ikon + overlay, kartu dashboard tidak terpotong, video loop 60 fps, ikon APK legacy.

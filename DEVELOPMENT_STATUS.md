# Status Pengembangan Alzawy Launcher

## Rilis 0.7.0 (31 Des 2026) — "Launcher lengkap + konsol"

| Area | Status | Bukti |
|---|---|---|
| Akun offline (UUID resmi), simpan/hapus/pilih | IMPLEMENTED | Tes Rust `accounts`; layar Akun |
| Instance terisolasi (folder game sendiri) | IMPLEMENTED | Tes Rust `instances`; layar Instance |
| Semua versi MC (rilis/snapshot/alpha-beta) + cari + filter | IMPLEMENTED | `versions` filter `since=""`; layar Unduhan |
| Unduhan client/lib/aset + SHA-1 + lanjut + mirror BMCLAPI + progress | IMPLEMENTED | `install.rs` + `Installer.kt` |
| Penyusunan argumen JVM/game (aturan OS/fitur, placeholder, arg lama & baru) | IMPLEMENTED | Tes `launch` (2 skenario) + `vmodel` |
| Peluncuran JVM + pemanggilan `main(String[])` di proses `:jvm` + konsol log live | IMPLEMENTED (belum uji HP) | `jvm::start_game`, `GameLaunchService`, `LaunchScreen` |
| Wallpaper Galaxy / anime AniList (fallback nekos.best) / gambar galeri + redup | IMPLEMENTED | `Wallpaper.kt` |
| CI: APK rilis ditandatangani + rilis bergulir `latest` (aset nama tetap) | IMPLEMENTED | `.github/workflows/build.yml`, secret keystore |
| Lapisan grafis Android (LWJGL/EGL + kontrol sentuh) | NOT IMPLEMENTED | PHASE 4 — game berhenti di inisialisasi LWJGL; penyebab tampil di konsol |

Catatan: `launch.rs`, `instances.rs`, `download.rs` (sebelumnya modul WIP yang tidak di-wire) sebagian
diaktifkan: `launch` + `instances` kini terpasang; `download.rs` (engine ureq) tetap belum dipakai
karena transport saat ini di Kotlin. Migrasi DB kini sampai `004_accounts`. Tes Rust: **24 lulus**.

---

Fase aktual sebelumnya: **PHASE 2 hampir selesai, PHASE 3 dimulai.** Kriteria PHASE 2 baru terpenuhi setelah tombol "Uji JVM" berhasil di HP (status runtime menjadi `jvm_ok`).

| Komponen | Status | Bukti |
|---|---|---|
| Proyek Android (Compose) | VERIFIED | APK dibangun GitHub Actions, berjalan di HP |
| Rust core, JNI `init`, SQLite + migrasi | VERIFIED | `schema=2` dan "Inti Rust: siap" tampil di HP; `cargo test` 9/9 |
| Runtime Manager: impor, ekstraksi aman, cek ABI | VERIFIED | HP: runtime Java 1.8.0_472 aarch64 terdaftar `structure_ok` |
| Runtime Manager: tolak impor ganda, hapus runtime | IMPLEMENTED | Tes unit (host); belum dites di HP |
| Pengaturan tersimpan (SQLite via Rust) + saklar animasi latar | IMPLEMENTED | Tes unit (host); belum dites di HP |
| Runtime Manager: unduh dari provider | NOT IMPLEMENTED | Belum ada sumber terverifikasi (URL, checksum) |
| Unpack jar `.pack` (Java 8) | NOT IMPLEMENTED | Tidak diprioritaskan: target Minecraft 1.21+ memakai Java 21/25 |
| Uji start JVM (dlopen libjvm + JNI_CreateJavaVM, proses terpisah) | IMPLEMENTED | Jalur dites dengan JDK 21 x86-64 di host (`cargo test`); belum diuji di Android arm64 |
| Runtime Java 21 dan 25 arm64 | IMPLEMENTED | Diaudit statis: build Android, modular, tanpa `.pack`; JRE 25 butuh `libc++_shared.so` (disertakan dari NDK oleh Gradle) |
| Daftar versi Minecraft 1.21+ dari manifest resmi (layar Unduhan) | IMPLEMENTED | Penyaringan dites dengan fixture; unduh manifest belum diuji (jaringan ke Mojang tidak bisa diakses dari lingkungan pengembangan) |
| Pemasangan versi Minecraft (client, library, asset; SHA-1; lanjutkan yang terputus) | IMPLEMENTED | Resolver dan SHA-1 dites di host; unduhan belum diuji di HP. Transfer HTTP di Kotlin, resolver dan verifikasi di Rust. Natives Android: PHASE 4 |
| Sidebar rel ikon + overlay | VERIFIED | Dites pemilik proyek di HP |
| Lensa kaca sidebar | IMPLEMENTED | Ditulis ulang di 0.5.0 (isi lensa satu lapis, gerak tanpa komposisi ulang); belum dites ulang di HP |
| Layar Instance, Mod, Unduhan, Performa, Server, Akun | NOT IMPLEMENTED | Hanya penanda fase |
| Minecraft Engine (PHASE 3), Game Execution (PHASE 4) | NOT IMPLEMENTED | |
| Rilis ditandatangani | IMPLEMENTED | Workflow siap; menunggu secret keystore dari pemilik proyek |

## Temuan JRE
- JRE 21 (21.0.1) dan JRE 25 (25.0.5): aarch64, linker Android, `lib/modules`, `libjvm.so` di `lib/server`. JRE 21 hanya butuh libc/libm/libdl. JRE 25 juga butuh `libc++_shared.so`.
- JRE 8 (JRE_ARM64_extracted.zip):
- Java 8 (1.8.0_472), `libjvm.so` aarch64, di-link ke linker Android (`/system/bin/linker64`), dependensi hanya libc/libm/libdl.
- Jar utama (`rt.jar`, `charsets.jar`, dll.) masih berformat `.pack` (sekitar 19 MB). JVM tidak bisa start sebelum jar ini di-unpack (Pack200). Opsi: jalankan `bin/unpack200` lewat linker, atau sertakan sebagai library native. Perlu diuji di HP.
- Java 8 hanya cocok untuk Minecraft lama. Minecraft 1.21.x butuh Java 21, jadi perlu runtime kedua.

## Masalah diketahui
- P2: video latar sumbernya 576x320, tidak bisa setajam HD asli. Butuh footage sumber beresolusi tinggi.
- P2: kode Kotlin hanya dikompilasi oleh GitHub Actions, belum ada tes Android otomatis.
- Belum ada benchmark (RAM, CPU, startup).

## Catatan perubahan
- 0.6.0: lensa mengikuti jari tanpa jeda (hanya graphicsLayer), video latar SurfaceView 1280x576 30 fps, pemasangan versi Minecraft di layar Unduhan.
- 0.5.0: lensa tanpa isi kembar (item asli dipotong di bawah lensa) dan lebih mulus; tombol Uji JVM (service proses `:jvm`); layar Unduhan menampilkan versi Minecraft 1.21+; izin INTERNET; libc++_shared.so disertakan.
- 0.4.1: isi lensa kaca sejajar dengan item asli; saklar animasi latar di Pengaturan (mati = gambar diam, tanpa decoder); impor runtime ganda ditolak; tombol hapus runtime; inti Rust dibuka sekali di level aplikasi.
- 0.4.0: lensa kaca sidebar, animasi menu lewat graphicsLayer, daftar menu tanpa scroll dengan tinggi baris adaptif.
- 0.3.0: sidebar rel ikon + overlay, kartu dashboard tidak terpotong, video loop 60 fps, ikon APK legacy.

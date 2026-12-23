# Alzawy Launcher

Launcher Minecraft Java untuk Android: Kotlin + Jetpack Compose (UI), Rust (engine) lewat JNI.

Lisensi: **GPL-3.0** (lihat `LICENSE` dan `NOTICE.md`). Proyek ini mem-port sebagian logika dari
Nux Launcher (GPL-3.0), sehingga seluruh proyek mengikuti lisensi tersebut.

## Status: 0.6.0 — engine Rust untuk pemasangan versi Minecraft
- **Engine Rust (`rust-core/`)**: unduh manifest/version JSON dari Mojang, unduhan paralel client +
  library + asset dengan mirror BMCLAPI dan verifikasi SHA-1, catat versi terpasang ke SQLite,
  manajemen instance, penyusun classpath + argumen JVM/game.
- **UI Unduhan**: tombol "Pasang" per versi + progres pemasangan (diambil dari engine Rust).
- **Performa**: pengukuran startup + RAM di HP (logcat tag `AlzawyPerf`, ringkasan di Pengaturan);
  video latar ditunda sampai setelah frame pertama; engine dioptimalkan (lihat tabel benchmark).
- **UI**: 10 layar bernavigasi, tema gelap, lensa kaca sidebar, video black hole di latar.
- Belum: loader Fabric/Forge/NeoForge, layar Instance/Mod/Server/Akun/Pengaturan lanjutan,
  peluncuran game dari UI (builder argumen sudah ada di engine), verifikasi APK 0.6.0 di HP.

## Benchmark engine
Diukur di host aarch64 (Termux, profil `bench`), median milidetik, sebelum vs sesudah optimasi.
Cara: `cargo build --profile bench --example bench` lalu jalankan dengan manifest resmi (936 versi)
dan arsip JRE. Baseline = commit sebelum 0.6.0.

| Jalur | Baseline | 0.6.0 | Perubahan |
|---|---:|---:|---:|
| `init_core` DB baru (file) | 10.2–13.3 ms | 3.9–7.3 ms | ~2x |
| `init_core` DB sudah ada | 0.16 ms | 0.16–0.26 ms | setara |
| `versions::list` (release / all) | 0.65–0.73 ms | 0.26–0.36 ms | ~2x |
| `sha256_file` 17 MB (JRE8 zip) | 109.2 ms | 17.7 ms | ~6x |
| `sha256_file` 36 MB (JRE25 tar.xz) | 199.1 ms | 52.1 ms | ~3.8x |
| `runtime::import` 17 MB zip (hash+ekstrak) | 470 ms | 289 ms | ~1.6x |
| `runtime::import` 36 MB tar.xz | 3.80 s | 3.69 s | ~1x |
| `runtime::inspect` | 0.16 ms | 0.12 ms | setara |

RAM proses engine (VmRSS) ~6.5 MB setelah startup; puncak ~15 MB saat mengimpor tar.xz 36 MB.
Catatan jujur: target "2x" tercapai di beberapa jalur engine (hash, parsing manifest, DB baru),
belum tentu 2x untuk startup + RAM seluruh aplikasi. Angka startup dan PSS aplikasi di HP diukur
sendiri oleh launcher (lihat `Perf.kt`, tampil di layar Pengaturan) dan belum tersedia sebelum
APK 0.6.0 diuji di perangkat. Ekstraksi `.tar.xz` belum naik signifikan (dekompresi liblzma).

## Build
Lokal: `cargo install cargo-ndk`, `rustup target add aarch64-linux-android`, set `ANDROID_NDK_HOME`, lalu `gradle assembleDebug`.
Atau push ke GitHub: workflow `build.yml` menjalankan tes Rust dan menghasilkan APK debug sebagai artifact.

## Tes core
`cd rust-core && cargo test` (23 tes).

Benchmark: `cargo build --profile bench --example bench` (di host, dengan `CFLAGS=-O2` bila RAM
terbatas), lalu `target/release/examples/bench manifest.json [arsip-runtime] [folder-jre]`.

## Aset
- Font: Michroma dan Rajdhani (SIL OFL, Google Fonts), di `res/font`.
- Video latar `res/raw/bg_galaxy.mp4`: turunan hitam-putih dari video kiriman pemilik proyek (sumber TikTok). Ganti dengan footage milik sendiri/berlisensi sebelum rilis publik.
- Ikon aplikasi: gambar logo AL milik pemilik proyek.
- Metadata Minecraft (manifest, version JSON, asset index) diunduh saat runtime dari server Mojang; tidak disertakan di repo.

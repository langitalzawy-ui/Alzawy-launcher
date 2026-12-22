# Alzawy Launcher

Launcher Minecraft Java untuk Android: Kotlin + Jetpack Compose (UI), Rust (core) lewat JNI.

## Status: PHASE 1 selesai (terbukti jalan di HP), PHASE 2 sebagian
Sudah: kerangka Android, Rust core + JNI, SQLite dengan migrasi, navigasi 10 layar, tema gelap, logging (Rust -> logcat).
PHASE 2 (sebagian; lihat DEVELOPMENT_STATUS.md): Runtime Manager di Rust (impor .zip/.tar.xz, ekstraksi aman, cek ABI arm64, catat ke DB), layar Java Runtime. Belum: unduh runtime dari sumber, hapus runtime, uji JVM benar-benar jalan. Layout landscape, black hole digambar lewat kode.
Belum: fitur lain (layar selain Dashboard hanya penanda fase).

## Build
Lokal: `cargo install cargo-ndk`, `rustup target add aarch64-linux-android`, set `ANDROID_NDK_HOME`, lalu `gradle assembleDebug`.
Atau push ke GitHub: workflow `build.yml` menjalankan tes Rust dan menghasilkan APK debug sebagai artifact.

## Tes core
`cd rust-core && cargo test`

## Aset
- Font: Michroma dan Rajdhani (SIL OFL, Google Fonts), di `res/font`.
- Video latar `res/raw/bg_galaxy.mp4`: turunan hitam-putih dari video kiriman pemilik proyek (sumber TikTok). Ganti dengan footage milik sendiri/berlisensi sebelum rilis publik.
- Ikon aplikasi: gambar logo AL milik pemilik proyek.

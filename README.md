# Alzawy Launcher

Launcher Minecraft Java untuk Android: Kotlin + Jetpack Compose (UI), Rust (core) lewat JNI.

## Status: PHASE 1 (fondasi)
Sudah: kerangka Android, Rust core + JNI, SQLite dengan migrasi, navigasi 10 layar, tema gelap, logging (Rust -> logcat).
Belum: semua fitur lain (layar selain Dashboard hanya penanda fase).

## Build
Lokal: `cargo install cargo-ndk`, `rustup target add aarch64-linux-android`, set `ANDROID_NDK_HOME`, lalu `gradle assembleDebug`.
Atau push ke GitHub: workflow `build.yml` menjalankan tes Rust dan menghasilkan APK debug sebagai artifact.

## Tes core
`cd rust-core && cargo test`

# NOTICE — Kode pihak ketiga & atribusi

Alzawy Launcher adalah proyek independen dan **tidak berafiliasi** dengan Mojang Studios, Microsoft,
Zalith Launcher, PojavLauncher, maupun Nux Launcher.

## Nux Launcher (GPL-3.0)

Beberapa bagian engine Rust di `rust-core/` merupakan port/terjemahan dari logika proyek
[Nux Launcher / nuxlabs](https://github.com/IsraaDeveloper/nuxlabs) (Kotlin, lisensi GPL-3.0):

- `rust-core/src/install.rs` — model manifest/version JSON, aturan OS, pemilihan pustaka, alur pemasangan
  (dari `core/models/MinecraftModels.kt`, `core/manifest/MojangManifestService.kt`,
  `core/download/MinecraftDownloader.kt`).
- `rust-core/src/download.rs` — pemetaan mirror BMCLAPI, unduhan paralel dengan verifikasi SHA-1
  (dari `core/download/MinecraftDownloader.kt`).
- `rust-core/src/launch.rs` — penyusunan classpath dan argumen JVM/game
  (dari `core/launch/GameLauncher.kt`).
- `rust-core/src/instances.rs` — manajemen instance terisolasi (dari `core/instance/InstanceManager.kt`).

Karena itu, sesuai lisensi GPL-3.0, **seluruh proyek ini didistribusikan di bawah GNU General Public
License v3.0** (lihat `LICENSE`). Nux Launcher sendiri adalah fork dari
[ZalithLauncher2](https://github.com/ZalithLauncher/ZalithLauncher2) dan
[PojavLauncher](https://github.com/PojavLauncherTeam/PojavLauncher), jadi atribusi tersebut juga berlaku.

## Mojang / Minecraft

Metadata versi (manifest, version JSON, asset index) diambil dari server resmi Mojang saat runtime
dan tidak dimasukkan ke dalam repositori. Minecraft adalah merek dagang Mojang Studios / Microsoft.
Proyek ini tidak menyertakan file game.

## Aset & font

- Font Michroma dan Rajdhani — SIL Open Font License (Google Fonts).
- Video latar `bg_galaxy` dan ikon aplikasi — milik pemilik proyek.

## Runtime Java bawaan
`android/app/src/main/assets/runtimes/`: build OpenJDK 21 dan 25 untuk Android arm64, lisensi GPLv2 dengan Classpath Exception. Sumber OpenJDK: https://github.com/openjdk

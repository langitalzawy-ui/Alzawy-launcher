# Alzawy Launcher

Launcher **Minecraft Java Edition untuk Android** dengan **inti Rust** (manifest, unduhan, verifikasi,
runtime Java, akun, instance, argumen peluncuran) dan UI **Kotlin + Jetpack Compose** yang
modern, clean, dan **landscape**.

> Proyek independen, tidak berafiliasi dengan Mojang/Microsoft. Minecraft adalah merek dagang
> Mojang Studios. Tidak ada file game yang disertakan; semua diunduh dari server resmi/Mirror.

## Fitur (0.7.0)

- **Semua versi Minecraft Java** di manifest resmi: rilis, snapshot, hingga alpha/beta klasik —
  dengan pencarian dan filter.
- **Unduhan lengkap**: client, library, dan aset; verifikasi SHA-1; lanjut otomatis; unduhan
  paralel yang bisa diatur; **cermin BMCLAPI** sebagai cadangan saat Mojang lambat.
- **Akun offline** (UUID resmi `OfflinePlayer:<nama>`) — tambah, pilih, hapus. Login Microsoft menyusul.
- **Instance terisolasi** (folder game/saves/mods sendiri) tanpa menggandakan unduhan.
- **Manajer Java Runtime**: impor `.zip/.tar.xz`, cek ABI arm64, uji JVM di proses `:jvm`.
  JRE 21 & 25 arm64 **sudah dibundel** di APK dan dipasang otomatis.
- **Layar Mainkan**: pilih versi/akun/instance, pengaturan memori, tombol main/hentikan,
  dan **konsol log live** (JVM + game) dengan tombol salin.
- **Wallpaper**: video Galaxy bawaan, **anime landscape acak dari AniList** (cadangan nekos.best),
  atau **gambar sendiri dari galeri**, plus pengatur tingkat gelap.
- **Performa**: pengatur memori & jalur unduhan, statistik RAM/PSS, pembersih berkas `.part`.
- UI landscape dengan sidebar ringan, aksen gradien, dan latar yang bisa dimatikan animasinya
  demi hemat baterai/RAM.

## Status engine game

Bagian manajemen/unduhan dan penyusunan perintah JVM sudah lengkap dan teruji (24 tes Rust).
Game dijalankan lewat JVM OpenJDK arm64 di proses terpisah. **Lapisan grafis Android
(LWJGL/EGL + kontrol sentuh)** adalah komponen engine berikutnya (PHASE 4) — tanpa lapisan itu
Minecraft akan berhenti saat inisialisasi LWJGL; penyebabnya terlihat jelas di konsol log.
Untuk bermain penuh hari ini, alternatif matang berbasis engine Pojav/Zalith adalah
[NUX Launcher](https://github.com/IsraaDeveloper/nuxlabs) (referensi arsitektur proyek ini).

## Unduh APK

- **Rilis stabil (ditandatangani, nama berkas tetap):**
  <https://github.com/langitalzawy-ui/Alzawy-launcher/releases/download/latest/AlzawyLauncher-arm64.apk>
- Atau dari halaman **Actions** → run hijau → artefak `alzawy-apk` (APK debug).

APK hanya untuk **arm64-v8a** (Android 8.0+). Karena rilis lama (≤0.6.0) bertanda tangan debug
sementara 0.7.0 memakai kunci rilis tetap, **hapus instalasi lama** sebelum memasang 0.7.0.
Rilis berikutnya bisa di-update langsung (tanda tangan sama).

## Build dari sumber

Di GitHub Actions (otomatis): push ke `main` → tes Rust → `cargo ndk` (arm64) →
`assembleRelease` (bila secret keystore ada) → unggah artefak + rilis `latest`.

Lokal (butuh Android SDK/NDK + Rust target `aarch64-linux-android` + `cargo-ndk`):

```bash
cargo test --manifest-path rust-core/Cargo.toml
gradle assembleDebug      # atau assembleRelease dengan KEYSTORE_FILE dkk.
```

## Rahasia rilis (GitHub Secrets)

`KEYSTORE_B64` (keystore JKS dalam base64), `KEYSTORE_PASSWORD`, `KEY_ALIAS`.
Tanpa secret, CI membangun APK debug.

## Tes inti

```bash
cd rust-core && cargo test
```

## Lisensi & atribusi

GPL-3.0 — lihat [LICENSE](LICENSE) dan [NOTICE.md](NOTICE.md). Logika Rust diport dari
[Nux Launcher / nuxlabs](https://github.com/IsraaDeveloper/nuxlabs) (GPL-3.0), yang merupakan
fork dari [ZalithLauncher2](https://github.com/ZalithLauncher/ZalithLauncher2) dan
[PojavLauncher](https://github.com/PojavLauncherTeam/PojavLauncher).
Font Michroma & Rajdhani (SIL OFL). Video latar milik pemilik proyek (sumber TikTok).

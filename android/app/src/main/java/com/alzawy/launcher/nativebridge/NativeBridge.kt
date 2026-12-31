package com.alzawy.launcher.nativebridge

object NativeBridge {
    init { System.loadLibrary("alzawy_core") }

    /** Buka DB + migrasi di Rust. Hasil: "OK core=.. schema=.." atau "ERROR ..". */
    external fun init(dbPath: String): String?

    /** Impor runtime Java dari arsip (.zip/.tar.xz). sha256 kosong = tidak diverifikasi. Hasil: "OK ..." / "ERROR ...". */
    external fun importRuntime(archive: String, destRoot: String, sha256: String, license: String): String?

    /** Satu baris per runtime: "id|versi|arsitektur|status". */
    external fun listRuntimes(): String?

    /** Hapus runtime (folder dan catatan). Hasil: "OK" / "ERROR ...". */
    external fun removeRuntime(id: Long, destRoot: String): String?

    /** Baca/simpan pengaturan di SQLite. getSetting mengembalikan default kalau belum ada. */
    external fun getSetting(key: String, default: String): String?
    external fun setSetting(key: String, value: String): String?

    /** Uji start JVM untuk runtime id. HANYA dipanggil dari proses terpisah (JvmProbeService). */
    external fun probeJvm(id: Long, workDir: String): String?

    /** Baris "id|type|releaseTime|url" dari manifest versi Minecraft, disaring waktu rilis dan jenis (release/snapshot/all). */
    external fun listVersions(json: String, since: String, kind: String): String?

    /** Daftar berkas "sha1|ukuran|path|url" untuk client, library, dan asset index satu versi. */
    external fun planVersion(id: String, json: String): String?
    external fun planAssets(json: String): String?
    external fun verifySha1(path: String, sha1: String): Boolean

    /** Muat kelas utama Minecraft versi terpasang di JVM. Hanya dari JvmProbeService. */
    external fun checkGame(root: String, id: String, workDir: String): String?

    // ---- Akun ----
    external fun accountAddOffline(username: String, uuid: String): String?
    /** Baris "uuid|username|kind|lastUsed". */
    external fun accountList(): String?
    external fun accountRemove(uuid: String): String?

    // ---- Instance ----
    external fun instanceCreate(root: String, name: String, mcVersion: String, loader: String, loaderVersion: String, javaRuntime: String): String?
    /** Baris "id|nama|versi|loader|versiLoader|runtime". */
    external fun instanceList(): String?
    external fun instanceRemove(root: String, id: String): String?

    // ---- Peluncuran ----
    /** JSON {mainClass, javaMajor, jvmArgs:[...], gameArgs:[...]} atau "ERROR ...". */
    external fun buildLaunchCommand(
        root: String, id: String, username: String, uuid: String,
        accessToken: String, userType: String, memoryMb: Int, gameDir: String,
    ): String?

    /** Bangun perintah lalu jalankan game di JVM. Memblokir; HANYA dari GameLaunchService (:jvm). */
    external fun launchGame(
        root: String, id: String, username: String, uuid: String,
        accessToken: String, userType: String, memoryMb: Int, gameDir: String, workDir: String,
    ): String?
}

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

    /** Baris "id|type|releaseTime" dari manifest versi Minecraft, disaring waktu rilis dan jenis (release/snapshot/all). */
    external fun listVersions(json: String, since: String, kind: String): String?

    /** Daftar berkas "sha1|ukuran|path|url" untuk client, library, dan asset index satu versi. */
    external fun planVersion(id: String, json: String): String?
    external fun planAssets(json: String): String?
    external fun verifySha1(path: String, sha1: String): Boolean

    /** Muat kelas utama Minecraft versi terpasang di JVM. Hanya dari JvmProbeService. */
    external fun checkGame(root: String, id: String, workDir: String): String?
}

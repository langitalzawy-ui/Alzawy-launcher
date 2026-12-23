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

    // ---- Engine pemasangan versi Minecraft + instance (Rust) ----

    /** Pasang versi Minecraft (client, library, asset) ke root. Hasil: "OK ..." / "ERROR ...". */
    external fun installVersion(versionId: String, root: String): String?

    /** Kemajuan pemasangan: "done|total|bytes|skipped|failed|fase". */
    external fun getInstallProgress(): String?

    /** Satu baris per versi terpasang: "id|type|main_class|java_major|asset_index". */
    external fun listInstalledVersions(): String?

    /** Buat instance terisolasi. Hasil: "OK <id>" / "ERROR ...". */
    external fun createInstance(name: String, mcVersion: String, loader: String, loaderVersion: String, javaRuntime: String, root: String): String?

    /** Satu baris per instance: "id|nama|versi|loader|versi_loader|runtime". */
    external fun listInstances(): String?

    /** Hapus instance beserta foldernya. Hasil: "OK" / "ERROR ...". */
    external fun removeInstance(id: String, root: String): String?
}

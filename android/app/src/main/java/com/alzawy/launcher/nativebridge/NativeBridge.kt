package com.alzawy.launcher.nativebridge

object NativeBridge {
    init { System.loadLibrary("alzawy_core") }

    /** Buka DB + migrasi di Rust. Hasil: "OK core=.. schema=.." atau "ERROR ..". */
    external fun init(dbPath: String): String?
}

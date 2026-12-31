package com.alzawy.launcher

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.alzawy.launcher.nativebridge.NativeBridge
import java.util.UUID

data class Account(val uuid: String, val name: String, val kind: String) {
    val displayKind: String get() = if (kind == "msa") "Microsoft" else "Offline"
}

/**
 * Daftar akun tersimpan di Rust/SQLite. Akun offline memakai UUID resmi Java
 * (UUID.nameUUIDFromBytes("OfflinePlayer:<nama>")) sehingga UUID-nya sama dengan launcher lain.
 */
object Accounts {
    var items by mutableStateOf<List<Account>>(emptyList())
        private set
    var activeUuid by mutableStateOf("")
        private set

    fun refresh(ctx: Context) {
        val rows = NativeBridge.accountList().orEmpty()
        items = rows.lines().filter { it.isNotBlank() }.mapNotNull { line ->
            val p = line.split("|")
            if (p.size >= 3) Account(p[0], p[1], p[2]) else null
        }
        activeUuid = NativeBridge.getSetting("active_account", "").orEmpty()
        if (activeUuid.isBlank() || items.none { it.uuid == activeUuid }) {
            activeUuid = items.firstOrNull()?.uuid.orEmpty()
        }
    }

    fun active(): Account? = items.firstOrNull { it.uuid == activeUuid } ?: items.firstOrNull()

    fun select(ctx: Context, uuid: String) {
        activeUuid = uuid
        NativeBridge.setSetting("active_account", uuid)
    }

    /** Tambah akun offline. Mengembalikan pesan "OK ..." atau "ERROR ...". */
    fun addOffline(ctx: Context, name: String): String {
        val clean = name.trim()
        if (clean.length !in 2..16 || !clean.all { it.isLetterOrDigit() || it == '_' }) {
            return "ERROR Nama 2-16 karakter: huruf, angka, atau garis bawah."
        }
        val uuid = UUID.nameUUIDFromBytes("OfflinePlayer:$clean".toByteArray()).toString().replace("-", "")
        val r = NativeBridge.accountAddOffline(clean, uuid).orEmpty()
        if (r.startsWith("OK")) {
            refresh(ctx)
            select(ctx, uuid)
        }
        return r.ifBlank { "ERROR hasil kosong" }
    }

    fun remove(ctx: Context, uuid: String) {
        NativeBridge.accountRemove(uuid)
        if (activeUuid == uuid) {
            NativeBridge.setSetting("active_account", "")
        }
        refresh(ctx)
    }
}

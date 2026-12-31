package com.alzawy.launcher

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.alzawy.launcher.nativebridge.NativeBridge

data class GameInstance(
    val id: String,
    val name: String,
    val version: String,
    val loader: String,
    val loaderVersion: String,
    val runtime: String,
)

/** Instance terisolasi: folder game sendiri di filesDir/instances/<id>/minecraft. */
object Instances {
    var items by mutableStateOf<List<GameInstance>>(emptyList())
        private set
    var selectedId by mutableStateOf("")
        private set

    fun root(ctx: Context) = ctx.filesDir.path

    fun refresh(ctx: Context) {
        val rows = NativeBridge.instanceList().orEmpty()
        items = rows.lines().filter { it.isNotBlank() }.mapNotNull { line ->
            val p = line.split("|")
            if (p.size >= 6) GameInstance(p[0], p[1], p[2], p[3], p[4], p[5]) else null
        }
        selectedId = NativeBridge.getSetting("selected_instance", "").orEmpty()
        if (selectedId.isNotBlank() && items.none { it.id == selectedId }) selectedId = ""
    }

    fun selected(): GameInstance? = items.firstOrNull { it.id == selectedId }

    fun select(ctx: Context, id: String) {
        selectedId = id
        NativeBridge.setSetting("selected_instance", id)
    }

    /** Hasil: "OK <id>" atau "ERROR ...". */
    fun create(ctx: Context, name: String, version: String): String {
        val r = NativeBridge.instanceCreate(root(ctx), name, version, "vanilla", "", "auto").orEmpty()
        if (r.startsWith("OK")) refresh(ctx)
        return r.ifBlank { "ERROR hasil kosong" }
    }

    fun remove(ctx: Context, id: String) {
        NativeBridge.instanceRemove(root(ctx), id)
        if (selectedId == id) {
            selectedId = ""
            NativeBridge.setSetting("selected_instance", "")
        }
        refresh(ctx)
    }
}

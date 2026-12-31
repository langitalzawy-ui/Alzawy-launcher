//! Instance game terisolasi: catatan di SQLite + folder `instances/<id>/minecraft`.
//! Alur di-port dari `InstanceManager` Nux Launcher (penyimpanan JSON -> SQLite di engine Rust).
use rusqlite::{params, Connection};
use std::fs;
use std::path::Path;
use std::sync::atomic::{AtomicU64, Ordering};
use std::time::{SystemTime, UNIX_EPOCH};

static SEQ: AtomicU64 = AtomicU64::new(0);

fn new_id() -> String {
    let nanos = SystemTime::now().duration_since(UNIX_EPOCH).map(|d| d.as_nanos()).unwrap_or(0);
    let seq = SEQ.fetch_add(1, Ordering::Relaxed);
    format!("inst-{nanos:x}-{seq:x}")
}

fn clean_name(name: &str) -> Result<String, String> {
    let n = name.trim();
    if n.is_empty() {
        return Err("nama instance kosong".into());
    }
    if n.chars().count() > 64 {
        return Err("nama instance terlalu panjang (maks 64 karakter)".into());
    }
    Ok(n.to_string())
}

fn normalize_loader(loader: &str) -> Result<String, String> {
    match loader.trim().to_ascii_lowercase().as_str() {
        "" | "vanilla" => Ok("vanilla".into()),
        "fabric" => Ok("fabric".into()),
        other => Err(format!("loader belum didukung: {other}")),
    }
}

/// Buat instance baru; folder game `instances/<id>/minecraft` langsung dibuat.
pub fn create(
    conn: &Connection,
    root: &Path,
    name: &str,
    mc_version: &str,
    loader: &str,
    loader_version: &str,
    java_runtime: &str,
) -> Result<String, String> {
    let name = clean_name(name)?;
    let loader = normalize_loader(loader)?;
    // Penanda pemasangan ditulis Kotlin Installer: <root>/minecraft/versions/<id>/.installed
    let marker = root.join("minecraft").join("versions").join(mc_version).join(".installed");
    if !marker.is_file() {
        return Err(format!("versi Minecraft {mc_version} belum dipasang; pasang dulu di layar Unduhan"));
    }
    let id = new_id();
    let inst_dir = root.join("instances").join(&id);
    let game_dir = inst_dir.join("minecraft");
    fs::create_dir_all(&game_dir).map_err(|e| format!("mkdir {}: {e}", game_dir.display()))?;
    let jr = if java_runtime.trim().is_empty() { "auto" } else { java_runtime.trim() };
    conn.execute(
        "INSERT INTO instances(id, name, mc_version, loader, loader_version, java_runtime) VALUES (?1,?2,?3,?4,?5,?6)",
        params![id, name, mc_version, loader, loader_version.trim(), jr],
    )
    .map_err(|e| {
        let _ = fs::remove_dir_all(&inst_dir);
        e.to_string()
    })?;
    Ok(id)
}

/// Satu baris per instance: "id|nama|versi|loader|versi_loader|runtime".
pub fn list(conn: &Connection) -> rusqlite::Result<String> {
    let mut st = conn.prepare(
        "SELECT id, name, mc_version, loader, loader_version, java_runtime FROM instances ORDER BY created_at DESC, id",
    )?;
    let rows = st.query_map([], |r| {
        Ok(format!(
            "{}|{}|{}|{}|{}|{}",
            r.get::<_, String>(0)?,
            r.get::<_, String>(1)?,
            r.get::<_, String>(2)?,
            r.get::<_, String>(3)?,
            r.get::<_, String>(4)?,
            r.get::<_, String>(5)?
        ))
    })?;
    Ok(rows.collect::<Result<Vec<_>, _>>()?.join("\n"))
}

/// Hapus instance: folder `instances/<id>` dan barisnya. Id divalidasi supaya tidak keluar folder.
pub fn remove(conn: &Connection, root: &Path, id: &str) -> Result<(), String> {
    let ok = id.starts_with("inst-") && id.len() <= 64 && id.chars().all(|c| c.is_ascii_alphanumeric() || c == '-');
    if !ok {
        return Err("id instance tidak valid".into());
    }
    let exists = conn.query_row("SELECT 1 FROM instances WHERE id=?1", [id], |_| Ok(())).is_ok();
    if !exists {
        return Err("instance tidak ditemukan".into());
    }
    let dir = root.join("instances").join(id);
    if dir.starts_with(root.join("instances")) && dir.exists() {
        fs::remove_dir_all(&dir).map_err(|e| e.to_string())?;
    }
    conn.execute("DELETE FROM instances WHERE id=?1", [id]).map_err(|e| e.to_string())?;
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;

    fn db_with_version() -> Connection {
        let c = crate::db::open(":memory:").unwrap();
        c.execute(
            "INSERT INTO minecraft_versions(id, type, main_class, asset_index, java_major) VALUES ('1.21.4','release','net.minecraft.client.main.Main','19',21)",
            [],
        )
        .unwrap();
        c
    }

    #[test]
    fn buat_daftar_dan_hapus_instance() {
        let c = db_with_version();
        let root = std::env::temp_dir().join(format!("alzawy-inst-test-{}", std::process::id()));
        let _ = fs::remove_dir_all(&root);
        // versi 1.21.4 "terpasang" kalau penanda .installed ada
        let vdir = root.join("minecraft/versions/1.21.4");
        fs::create_dir_all(&vdir).unwrap();
        fs::write(vdir.join(".installed"), b"ok").unwrap();
        let id = create(&c, &root, "  Survival ", "1.21.4", "", "", "").unwrap();
        assert!(root.join("instances").join(&id).join("minecraft").is_dir());
        assert_eq!(list(&c).unwrap(), format!("{id}|Survival|1.21.4|vanilla||auto"));
        let id2 = create(&c, &root, "Fabric", "1.21.4", "Fabric", "0.16.9", "jre-21").unwrap();
        assert_eq!(list(&c).unwrap().lines().count(), 2);
        assert!(list(&c).unwrap().contains(&format!("{id2}|Fabric|1.21.4|fabric|0.16.9|jre-21")));
        remove(&c, &root, &id).unwrap();
        assert!(!root.join("instances").join(&id).exists());
        assert_eq!(list(&c).unwrap().lines().count(), 1);
        // validasi
        assert!(create(&c, &root, "X", "1.20", "vanilla", "", "").unwrap_err().contains("belum dipasang"));
        assert!(create(&c, &root, " ", "1.21.4", "vanilla", "", "").unwrap_err().contains("kosong"));
        assert!(create(&c, &root, "X", "1.21.4", "forge", "", "").unwrap_err().contains("belum didukung"));
        assert!(remove(&c, &root, "../escape").unwrap_err().contains("tidak valid"));
        assert!(remove(&c, &root, "inst-tidak-ada").unwrap_err().contains("tidak ditemukan"));
        let _ = fs::remove_dir_all(&root);
    }
}

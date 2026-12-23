use rusqlite::Connection;

// Migrasi baru = tambah satu file SQL di database/migrations dan satu baris di sini.
const MIGRATIONS: &[&str] = &[
    include_str!("../../database/migrations/001_init.sql"),
    include_str!("../../database/migrations/002_java_runtimes.sql"),
    include_str!("../../database/migrations/003_minecraft.sql"),
];

/// Buka DB dengan setelan ramah HP: sinkronisasi NORMAL, busy timeout 5 detik supaya koneksi kedua
/// (mis. `installVersion` di thread IO) tidak langsung gagal, dan migrasi sekaligus saat DB baru/upgrade.
pub fn open(path: &str) -> rusqlite::Result<Connection> {
    let mut c = Connection::open(path)?;
    c.busy_timeout(std::time::Duration::from_millis(5000))?;
    // Setelan per-koneksi (murah, tidak menyentuh disk).
    c.execute_batch("PRAGMA synchronous=NORMAL; PRAGMA foreign_keys=ON;")?;
    // Jalur startup normal (DB sudah versi terbaru): tidak perlu menyentuh disk sama sekali.
    let current: usize = c.pragma_query_value(None, "user_version", |r| r.get(0))?;
    if current < MIGRATIONS.len() {
        c.execute_batch("PRAGMA temp_store=MEMORY; PRAGMA cache_size=-4000;")?;
        migrate(&mut c)?;
    }
    Ok(c)
}

// Versi skema disimpan di PRAGMA user_version; semua migrasi tertunda jalan dalam SATU transaksi
// (satu fsync saat start pertama, dan tidak ada skema setengah jadi bila proses mati di tengah).
pub fn migrate(c: &mut Connection) -> rusqlite::Result<()> {
    let current: usize = c.pragma_query_value(None, "user_version", |r| r.get(0))?;
    if current >= MIGRATIONS.len() {
        return Ok(());
    }
    let tx = c.transaction()?;
    for (i, sql) in MIGRATIONS.iter().enumerate().skip(current) {
        tx.execute_batch(sql)?;
        tx.pragma_update(None, "user_version", i + 1)?;
    }
    tx.commit()
}

pub fn schema_version(c: &Connection) -> i64 {
    c.pragma_query_value(None, "user_version", |r| r.get(0)).unwrap_or(-1)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn migrasi_idempoten_dan_skema_berlaku() {
        let mut c = open(":memory:").unwrap();
        assert_eq!(schema_version(&c), MIGRATIONS.len() as i64);
        migrate(&mut c).unwrap(); // jalan kedua kali tidak boleh error
        c.execute("INSERT INTO launcher_settings(setting_key, setting_value) VALUES ('a','1')", []).unwrap();
        // kunci unik harus ditolak
        assert!(c.execute("INSERT INTO launcher_settings(setting_key, setting_value) VALUES ('a','2')", []).is_err());
    }
}

use rusqlite::Connection;

// Migrasi baru = tambah satu file SQL di database/migrations dan satu baris di sini.
const MIGRATIONS: &[&str] = &[
    include_str!("../../database/migrations/001_init.sql"),
    include_str!("../../database/migrations/002_java_runtimes.sql"),
    include_str!("../../database/migrations/003_minecraft.sql"),
    include_str!("../../database/migrations/004_accounts.sql"),
];

pub fn open(path: &str) -> rusqlite::Result<Connection> {
    let mut c = Connection::open(path)?;
    c.pragma_update(None, "foreign_keys", true)?;
    // Main process dan proses :jvm bisa membuka DB yang sama; tunggu kunci, jangan langsung BUSY.
    c.busy_timeout(std::time::Duration::from_secs(5))?;
    migrate(&mut c)?;
    Ok(c)
}

// Versi skema disimpan di PRAGMA user_version; tiap migrasi jalan dalam satu transaksi.
pub fn migrate(c: &mut Connection) -> rusqlite::Result<()> {
    let current: usize = c.pragma_query_value(None, "user_version", |r| r.get(0))?;
    for (i, sql) in MIGRATIONS.iter().enumerate().skip(current) {
        let tx = c.transaction()?;
        tx.execute_batch(sql)?;
        tx.pragma_update(None, "user_version", i + 1)?;
        tx.commit()?;
    }
    Ok(())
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

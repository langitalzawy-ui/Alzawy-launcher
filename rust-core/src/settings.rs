//! Pengaturan launcher di tabel launcher_settings (SQLite).
use rusqlite::{params, Connection, OptionalExtension};

pub fn get(c: &Connection, key: &str) -> rusqlite::Result<Option<String>> {
    c.query_row("SELECT setting_value FROM launcher_settings WHERE setting_key=?1", [key], |r| r.get(0)).optional()
}

pub fn set(c: &Connection, key: &str, value: &str) -> rusqlite::Result<()> {
    c.execute(
        "INSERT INTO launcher_settings(setting_key, setting_value, updated_at) VALUES (?1, ?2, strftime('%s','now')) \
         ON CONFLICT(setting_key) DO UPDATE SET setting_value=excluded.setting_value, updated_at=excluded.updated_at",
        params![key, value],
    )?;
    Ok(())
}

#[cfg(test)]
mod tests {
    #[test]
    fn simpan_baca_dan_timpa() {
        let c = crate::db::open(":memory:").unwrap();
        assert_eq!(super::get(&c, "bg_animation").unwrap(), None);
        super::set(&c, "bg_animation", "0").unwrap();
        assert_eq!(super::get(&c, "bg_animation").unwrap().as_deref(), Some("0"));
        super::set(&c, "bg_animation", "1").unwrap();
        assert_eq!(super::get(&c, "bg_animation").unwrap().as_deref(), Some("1"));
    }
}

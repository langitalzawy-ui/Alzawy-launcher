//! Akun pemain. Akun offline menyimpan UUID hasil `OfflinePlayer:<nama>` (dihitung di Kotlin
//! memakai `UUID.nameUUIDFromBytes`, lalu dinormalisasi tanpa tanda hubung di sini).
//! Akun Microsoft (kind = "msa") memakai tabel yang sama; token diisi alur OAuth menyusul.
use rusqlite::{params, Connection};

#[derive(Clone, Debug, PartialEq, Eq)]
pub struct Account {
    pub uuid: String,
    pub username: String,
    pub kind: String,
}

/// Nama pemain Minecraft: 2-16 karakter, huruf/angka/garis bawah.
pub fn valid_name(name: &str) -> bool {
    let n = name.trim();
    let chars = n.chars().count();
    (2..=16).contains(&chars) && n.chars().all(|c| c.is_ascii_alphanumeric() || c == '_')
}

/// Normalisasi UUID: buang tanda hubung dan pastikan 32 digit heksadesimal.
pub fn normalize_uuid(uuid: &str) -> Result<String, String> {
    let h: String = uuid.trim().chars().filter(|c| *c != '-').collect();
    if h.len() != 32 || !h.bytes().all(|b| b.is_ascii_hexdigit()) {
        return Err("UUID tidak valid".into());
    }
    Ok(h.to_ascii_lowercase())
}

pub fn add_offline(conn: &Connection, username: &str, uuid: &str) -> Result<Account, String> {
    let name = username.trim();
    if !valid_name(name) {
        return Err("Nama pemain 2-16 karakter: huruf, angka, atau garis bawah.".into());
    }
    let uuid = normalize_uuid(uuid)?;
    conn.execute(
        "INSERT INTO accounts(uuid, username, kind, access_token, refresh_token, xuid, last_used)
         VALUES (?1, ?2, 'offline', '0', '', '', strftime('%s','now'))
         ON CONFLICT(uuid) DO UPDATE SET
            username = excluded.username,
            last_used = strftime('%s','now')",
        params![uuid, name],
    )
    .map_err(|e| e.to_string())?;
    Ok(Account { uuid, username: name.to_string(), kind: "offline".into() })
}

/// Baris: "uuid|username|kind|last_used". Yang terakhir dipakai paling atas.
pub fn list(conn: &Connection) -> rusqlite::Result<String> {
    let mut st = conn.prepare(
        "SELECT uuid, username, kind, last_used FROM accounts ORDER BY last_used DESC, rowid DESC",
    )?;
    let rows = st.query_map([], |r| {
        Ok(format!(
            "{}|{}|{}|{}",
            r.get::<_, String>(0)?,
            r.get::<_, String>(1)?,
            r.get::<_, String>(2)?,
            r.get::<_, i64>(3)?
        ))
    })?;
    Ok(rows.collect::<Result<Vec<_>, _>>()?.join("\n"))
}

pub fn remove(conn: &Connection, uuid: &str) -> Result<(), String> {
    let uuid = normalize_uuid(uuid)?;
    let n = conn.execute("DELETE FROM accounts WHERE uuid=?1", params![uuid]).map_err(|e| e.to_string())?;
    if n == 0 {
        return Err("Akun tidak ditemukan.".into());
    }
    Ok(())
}

/// Tandai akun ini yang terakhir dipakai (dipanggil saat meluncurkan game).
pub fn touch(conn: &Connection, uuid: &str) -> Result<(), String> {
    let uuid = normalize_uuid(uuid)?;
    conn.execute("UPDATE accounts SET last_used=strftime('%s','now') WHERE uuid=?1", params![uuid])
        .map_err(|e| e.to_string())?;
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn nama_dan_uuid_divalidasi() {
        assert!(valid_name("Steve_12"));
        assert!(!valid_name("A"));
        assert!(!valid_name("nama dengan spasi"));
        assert_eq!(normalize_uuid("01234567-89ab-cdef-0123-456789abcdef").unwrap(), "0123456789abcdef0123456789abcdef");
        assert!(normalize_uuid("xyz").is_err());
    }

    #[test]
    fn tambah_daftar_dan_hapus_akun_offline() {
        let c = crate::db::open(":memory:").unwrap();
        let u = "0123456789abcdef0123456789abcdef";
        add_offline(&c, "  Steve ", u).unwrap();
        // UUID berbentuk bertanda hubung juga diterima dan dinormalisasi
        add_offline(&c, "Steve", "01234567-89ab-cdef-0123-456789abcdef").unwrap();
        let l = list(&c).unwrap();
        assert_eq!(l.lines().count(), 1, "upsert berdasarkan UUID yang sama");
        assert!(l.starts_with(&format!("{u}|Steve|offline|")));
        assert!(add_offline(&c, "X", u).is_err());
        remove(&c, u).unwrap();
        assert_eq!(list(&c).unwrap(), "");
        assert!(remove(&c, u).is_err());
    }
}

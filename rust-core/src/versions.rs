//! Daftar versi Minecraft dari manifest resmi (version_manifest_v2.json). Hanya parsing dan penyaringan;
//! pengunduhan manifest dilakukan pemanggil.
//! Field dipinjam langsung dari JSON (`&str`) dan keluaran ditulis ke satu String berkapasitas awal:
//! tanpa alokasi per-versi, jalur ini cukup cepat dipanggil tiap ganti filter di layar Unduhan.
use serde::Deserialize;

#[derive(Deserialize)]
struct Manifest<'a> {
    #[serde(borrow)]
    versions: Vec<Entry<'a>>,
}

#[derive(Deserialize)]
struct Entry<'a> {
    #[serde(borrow)]
    id: &'a str,
    #[serde(borrow, rename = "type")]
    kind: &'a str,
    #[serde(borrow, rename = "releaseTime")]
    release_time: &'a str,
}

/// Satu baris per versi: "id|type|releaseTime". `since` = batas waktu rilis (ISO, mis. "2024-06-13"),
/// `kind` = "release", "snapshot", atau "all". Urutan mengikuti manifest (terbaru dulu).
pub fn list(json: &str, since: &str, kind: &str) -> Result<String, String> {
    let m: Manifest = serde_json::from_str(json).map_err(|e| format!("manifest tidak valid: {e}"))?;
    let mut out = String::with_capacity(m.versions.len().saturating_mul(48));
    for v in &m.versions {
        if v.release_time >= since && (kind == "all" || v.kind == kind) {
            if !out.is_empty() {
                out.push('\n');
            }
            out.push_str(v.id);
            out.push('|');
            out.push_str(v.kind);
            out.push('|');
            out.push_str(v.release_time);
        }
    }
    Ok(out)
}

#[cfg(test)]
mod tests {
    const FIXTURE: &str = r#"{"latest":{"release":"26.1","snapshot":"26.2-snapshot-1"},"versions":[
      {"id":"26.2-snapshot-1","type":"snapshot","url":"u","time":"t","releaseTime":"2026-11-01T10:00:00+00:00"},
      {"id":"26.1","type":"release","url":"u","time":"t","releaseTime":"2026-09-01T10:00:00+00:00"},
      {"id":"1.21","type":"release","url":"u","time":"t","releaseTime":"2024-06-13T08:24:03+00:00"},
      {"id":"1.20.6","type":"release","url":"u","time":"t","releaseTime":"2024-04-29T10:00:00+00:00"}]}"#;

    #[test]
    fn saring_release_snapshot_dan_batas_waktu() {
        let rel = super::list(FIXTURE, "2024-06-13", "release").unwrap();
        assert_eq!(rel.lines().map(|l| l.split('|').next().unwrap()).collect::<Vec<_>>(), ["26.1", "1.21"]);
        assert_eq!(super::list(FIXTURE, "2024-06-13", "all").unwrap().lines().count(), 3);
        assert!(super::list("bukan json", "2024", "all").is_err());
    }

    #[test]
    fn keluaran_kosong_tanpa_baris_kosong() {
        assert_eq!(super::list(FIXTURE, "2030-01-01", "all").unwrap(), "");
        // semua terfilter: tidak ada newline di awal/akhir
        assert!(!super::list(FIXTURE, "2024-06-13", "release").unwrap().starts_with('\n'));
    }
}

//! Daftar versi Minecraft dari manifest resmi (version_manifest_v2.json). Hanya parsing dan penyaringan;
//! pengunduhan manifest dilakukan pemanggil.
use serde::Deserialize;

#[derive(Deserialize)]
struct Manifest {
    versions: Vec<Entry>,
}

#[derive(Deserialize)]
struct Entry {
    id: String,
    #[serde(rename = "type")]
    kind: String,
    #[serde(rename = "releaseTime")]
    release_time: String,
    url: String,
}

/// Satu baris per versi: "id|type|releaseTime|url". `since` = batas waktu rilis (ISO, mis. "2024-06-13"),
/// `kind` = "release", "snapshot", atau "all". Urutan mengikuti manifest (terbaru dulu).
pub fn list(json: &str, since: &str, kind: &str) -> Result<String, String> {
    let m: Manifest = serde_json::from_str(json).map_err(|e| format!("manifest tidak valid: {e}"))?;
    let rows: Vec<String> = m
        .versions
        .iter()
        .filter(|v| v.release_time.as_str() >= since && (kind == "all" || v.kind == kind))
        .map(|v| format!("{}|{}|{}|{}", v.id, v.kind, v.release_time, v.url))
        .collect();
    Ok(rows.join("\n"))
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
}

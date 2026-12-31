//! Resolver pemasangan Minecraft: dari version JSON dan asset index menjadi daftar berkas "sha1|ukuran|path|url",
//! plus verifikasi SHA-1. Transfer HTTP dilakukan sisi Android supaya APK tidak membawa tumpukan TLS sendiri.
use serde_json::Value;
use sha1::{Digest, Sha1};
use std::collections::BTreeMap;
use std::path::Path;

const ASSET_BASE: &str = "https://resources.download.minecraft.net";

fn safe(p: &str) -> bool {
    !p.contains(['|', '\n', '\\']) && p.split('/').all(|s| !s.is_empty() && s != "." && s != "..")
}

fn is_sha1(s: &str) -> bool {
    s.len() == 40 && s.bytes().all(|b| b.is_ascii_hexdigit())
}

fn line(v: &Value, path: String) -> Result<String, String> {
    let sha = v["sha1"].as_str().filter(|s| is_sha1(s)).ok_or_else(|| format!("sha1 tidak valid untuk {path}"))?;
    let url = v["url"].as_str().filter(|u| u.starts_with("https://") && !u.contains(['|', '\n'])).ok_or_else(|| format!("url tidak valid untuk {path}"))?;
    if !safe(&path) {
        return Err(format!("path berbahaya: {path}"));
    }
    Ok(format!("{sha}|{}|{path}|{url}", v["size"].as_u64().unwrap_or(0)))
}

/// Aturan library Mojang; Android diperlakukan sebagai "linux", aturan berbasis fitur diabaikan.
fn allowed(rules: &Value) -> bool {
    let Some(rules) = rules.as_array() else { return true };
    let mut ok = false;
    for r in rules.iter().filter(|r| r.get("features").is_none()) {
        if r["os"]["name"].as_str().is_none_or(|n| n == "linux") {
            ok = r["action"] == "allow";
        }
    }
    ok
}

/// Client jar, library Java, dan asset index. Natives desktop dilewati (Android butuh build sendiri, PHASE 4).
pub fn plan(id: &str, json: &str) -> Result<String, String> {
    if !safe(id) || id.contains('/') {
        return Err("id versi tidak valid".into());
    }
    let v: Value = serde_json::from_str(json).map_err(|e| format!("version JSON tidak valid: {e}"))?;
    let mut out = vec![line(&v["downloads"]["client"], format!("versions/{id}/{id}.jar"))?];
    for l in v["libraries"].as_array().ok_or("daftar library tidak ada")? {
        if !allowed(&l["rules"]) || l["name"].as_str().is_some_and(|n| n.contains(":natives-")) {
            continue;
        }
        let a = &l["downloads"]["artifact"];
        if let Some(p) = a["path"].as_str() {
            out.push(line(a, format!("libraries/{p}"))?);
        } else if let Some(name) = l["name"].as_str() {
            // Library lama tanpa downloads.artifact: lewati entri native, sisanya turunkan path Maven.
            let native_only = l["natives"].is_object()
                || (l["downloads"]["classifiers"].is_object() && a.is_null())
                || name.contains(":natives-");
            if native_only {
                continue;
            }
            if let Some(rel) = crate::vmodel::maven_path(name) {
                let base = l["url"]
                    .as_str()
                    .unwrap_or("https://libraries.minecraft.net/")
                    .replace("http://", "https://");
                let base = base.trim_end_matches('/');
                // sha1/size kosong: Kotlin melewati verifikasi untuk baris ini.
                out.push(format!("|0|libraries/{rel}|{base}/{rel}"));
            }
        }
    }
    // Asset index selalu ada di JSON modern (dan JSON lama yang dipublikasikan ulang Mojang),
    // tapi dibuat opsional supaya versi yang sangat aneh tetap bisa dipasang jar-nya.
    if let Some(idx) = v["assetIndex"]["id"].as_str() {
        if safe(idx) {
            let ai = &v["assetIndex"];
            let sha = ai["sha1"].as_str().filter(|s| is_sha1(s)).unwrap_or("");
            let size = ai["size"].as_u64().unwrap_or(0);
            let url = ai["url"]
                .as_str()
                .filter(|u| u.starts_with("https://"))
                .ok_or("url assetIndex tidak valid")?;
            out.push(format!("{sha}|{size}|assets/indexes/{idx}.json|{url}"));
        }
    }
    Ok(out.join("\n"))
}

/// Dari versi yang sudah terpasang: (classpath, kelas utama, versi Java minimum). Gagal kalau ada jar yang hilang.
pub fn game_classpath(root: &Path, id: &str) -> Result<(String, String, u32), String> {
    if !safe(id) || id.contains('/') {
        return Err("id versi tidak valid".into());
    }
    let json = std::fs::read_to_string(root.join(format!("versions/{id}/{id}.json"))).map_err(|_| "versi belum terpasang")?;
    let v: Value = serde_json::from_str(&json).map_err(|e| e.to_string())?;
    let jars: Vec<_> = plan(id, &json)?.lines().filter_map(|l| l.split('|').nth(2)).filter(|p| p.ends_with(".jar")).map(|p| root.join(p)).collect();
    let missing = jars.iter().filter(|p| !p.is_file()).count();
    if missing > 0 {
        return Err(format!("{missing} berkas jar hilang, pasang ulang versinya"));
    }
    let cp = jars.iter().map(|p| p.to_string_lossy()).collect::<Vec<_>>().join(":");
    let main = v["mainClass"].as_str().ok_or("mainClass tidak ada")?.to_string();
    Ok((cp, main, v["javaVersion"]["majorVersion"].as_u64().unwrap_or(8) as u32))
}

pub fn plan_assets(json: &str) -> Result<String, String> {
    let v: Value = serde_json::from_str(json).map_err(|e| format!("asset index tidak valid: {e}"))?;
    let mut uniq = BTreeMap::new(); // beberapa nama bisa menunjuk berkas yang sama
    for o in v["objects"].as_object().ok_or("objects tidak ada")?.values() {
        let h = o["hash"].as_str().filter(|h| is_sha1(h)).ok_or("hash asset tidak valid")?;
        uniq.insert(h.to_string(), o["size"].as_u64().unwrap_or(0));
    }
    Ok(uniq.iter().map(|(h, s)| format!("{h}|{s}|assets/objects/{p}/{h}|{ASSET_BASE}/{p}/{h}", p = &h[..2])).collect::<Vec<_>>().join("\n"))
}

pub fn sha1_matches(path: &Path, expected: &str) -> bool {
    let Ok(mut f) = std::fs::File::open(path) else { return false };
    let mut h = Sha1::new();
    std::io::copy(&mut f, &mut h).is_ok() && format!("{:x}", h.finalize()).eq_ignore_ascii_case(expected)
}

#[cfg(test)]
mod tests {
    use super::*;
    const H: &str = "a9993e364706816aba3e25717850c26c9cd0d89d"; // sha1("abc")

    #[test]
    fn rencana_pemasangan_aturan_dan_keamanan() {
        let f = format!(r#"{{"sha1":"{H}","size":3,"url":"https://x/y"}}"#);
        let lib = |name: &str, path: &str, rules: &str| format!(r#"{{"name":"{name}",{rules}"downloads":{{"artifact":{{"path":"{path}","sha1":"{H}","size":3,"url":"https://x/l"}}}}}}"#);
        let json = |libs: String| format!(r#"{{"downloads":{{"client":{f}}},"assetIndex":{{"id":"17","sha1":"{H}","size":3,"url":"https://x/i"}},"libraries":[{libs}]}}"#);
        let ok = json([lib("a:a:1", "a/a.jar", ""), lib("m:m:1", "m.jar", r#""rules":[{"action":"allow","os":{"name":"osx"}}],"#), lib("l:l:1:natives-linux", "n.jar", "")].join(","));
        let p = plan("1.21", &ok).unwrap();
        assert_eq!(p.lines().count(), 3);
        assert!(p.contains("libraries/a/a.jar") && !p.contains("m.jar") && !p.contains("n.jar"));
        assert!(plan("1.21", &json(lib("e:e:1", "../../x.jar", ""))).unwrap_err().contains("berbahaya"));
        assert!(plan("../x", &ok).is_err());
    }

    #[test]
    fn classpath_versi_terpasang() {
        let root = std::env::temp_dir().join(format!("cp-{}", std::process::id()));
        std::fs::create_dir_all(root.join("versions/t")).unwrap();
        let f = format!(r#"{{"sha1":"{H}","size":3,"url":"https://x/y"}}"#);
        std::fs::write(root.join("versions/t/t.json"), format!(r#"{{"mainClass":"a.Main","javaVersion":{{"majorVersion":21}},"downloads":{{"client":{f}}},"assetIndex":{{"id":"1","sha1":"{H}","size":3,"url":"https://x/i"}},"libraries":[]}}"#)).unwrap();
        assert!(game_classpath(&root, "t").unwrap_err().contains("hilang"));
        std::fs::write(root.join("versions/t/t.jar"), "x").unwrap();
        let (cp, main, java) = game_classpath(&root, "t").unwrap();
        assert!(cp.ends_with("t.jar") && main == "a.Main" && java == 21);
    }

    #[test]
    fn asset_unik_dan_sha1() {
        let j = format!(r#"{{"objects":{{"a":{{"hash":"{H}","size":3}},"b":{{"hash":"{H}","size":3}}}}}}"#);
        assert_eq!(plan_assets(&j).unwrap().lines().count(), 1);
        let p = std::env::temp_dir().join(format!("sha1-{}", std::process::id()));
        std::fs::write(&p, "abc").unwrap();
        assert!(sha1_matches(&p, H) && !sha1_matches(&p, &"0".repeat(40)));
    }
}

//! Pemasangan versi Minecraft: manifest resmi Mojang, version JSON, aturan OS, pustaka (library),
//! asset index + objek asset, verifikasi SHA-1, dan pencatatan ke SQLite.
//! Alur & model di-port dari Nux Launcher (`MojangManifestService`, `MinecraftModels`, `MinecraftDownloader`)
//! lalu ditulis ulang di Rust; unduhan paralel ada di `download.rs`.
use crate::download::{self, FetchStats, Progress, Task};
use rusqlite::{params, Connection};
use serde::Deserialize;
use std::collections::{HashMap, HashSet};
use std::fs;
use std::path::Path;
use std::time::{Duration, Instant, SystemTime};

pub const MANIFEST_URL: &str = "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json";
pub const RESOURCES_URL: &str = "https://resources.download.minecraft.net";
const MANIFEST_CACHE: &str = "version_manifest_v2.json";
const MANIFEST_TTL: Duration = Duration::from_secs(3600);

#[derive(Deserialize, Debug)]
struct Manifest {
    versions: Vec<ManifestEntry>,
}

#[derive(Deserialize, Debug, Clone)]
struct ManifestEntry {
    id: String,
    url: String,
    #[serde(default)]
    sha1: Option<String>,
}

#[derive(Deserialize, Clone, Debug)]
#[serde(rename_all = "camelCase")]
pub struct JavaVersion {
    #[serde(default)]
    pub major_version: Option<u32>,
}

#[derive(Deserialize, Clone, Debug, Default)]
pub struct OsRule {
    #[serde(default)]
    pub name: Option<String>,
    #[serde(default)]
    pub version: Option<String>,
    #[serde(default)]
    pub arch: Option<String>,
}

#[derive(Deserialize, Clone, Debug, Default)]
pub struct Rule {
    #[serde(default)]
    pub action: String,
    #[serde(default)]
    pub os: Option<OsRule>,
    #[serde(default)]
    pub features: Option<HashMap<String, bool>>,
}

#[derive(Deserialize, Clone, Debug, Default)]
pub struct Artifact {
    #[serde(default)]
    pub path: Option<String>,
    #[serde(default)]
    pub sha1: Option<String>,
    #[serde(default)]
    pub size: Option<u64>,
    #[serde(default)]
    pub url: Option<String>,
}

#[derive(Deserialize, Clone, Debug, Default)]
pub struct Downloads {
    #[serde(default)]
    pub client: Option<Artifact>,
}

#[derive(Deserialize, Clone, Debug, Default)]
pub struct LibraryDownloads {
    #[serde(default)]
    pub artifact: Option<Artifact>,
    #[serde(default)]
    pub classifiers: Option<HashMap<String, Artifact>>,
}

#[derive(Deserialize, Clone, Debug)]
pub struct Library {
    pub name: String,
    #[serde(default)]
    pub downloads: Option<LibraryDownloads>,
    #[serde(default)]
    pub rules: Option<Vec<Rule>>,
    #[serde(default)]
    pub natives: Option<HashMap<String, String>>,
    #[serde(default)]
    pub extract: Option<serde_json::Value>,
    #[serde(default)]
    pub url: Option<String>,
}

#[derive(Deserialize, Clone, Debug, Default)]
#[serde(rename_all = "camelCase")]
pub struct AssetIndex {
    #[serde(default)]
    pub id: String,
    #[serde(default)]
    pub sha1: String,
    #[serde(default)]
    pub size: u64,
    #[serde(default)]
    pub total_size: u64,
    #[serde(default)]
    pub url: String,
}

#[derive(Deserialize, Clone, Debug, Default)]
pub struct AssetObject {
    #[serde(default)]
    pub hash: String,
    #[serde(default)]
    pub size: u64,
}

#[derive(Deserialize, Clone, Debug, Default)]
pub struct AssetIndexFile {
    #[serde(default)]
    pub objects: HashMap<String, AssetObject>,
}

#[derive(Deserialize, Clone, Debug)]
#[serde(untagged)]
pub enum ArgValue {
    One(String),
    Many(Vec<String>),
}

impl ArgValue {
    pub fn extend_into(&self, out: &mut Vec<String>) {
        match self {
            ArgValue::One(s) => out.push(s.clone()),
            ArgValue::Many(v) => out.extend(v.iter().cloned()),
        }
    }
}

#[derive(Deserialize, Clone, Debug)]
#[serde(untagged)]
pub enum ArgEntry {
    Plain(String),
    Conditional { rules: Vec<Rule>, value: ArgValue },
}

#[derive(Deserialize, Clone, Debug, Default)]
pub struct Arguments {
    #[serde(default)]
    pub game: Vec<ArgEntry>,
    #[serde(default)]
    pub jvm: Vec<ArgEntry>,
}

#[derive(Deserialize, Clone, Debug, Default)]
#[serde(rename_all = "camelCase")]
pub struct VersionDetail {
    #[serde(default)]
    pub id: String,
    #[serde(default)]
    pub main_class: Option<String>,
    #[serde(default)]
    pub minecraft_arguments: Option<String>,
    #[serde(default)]
    pub arguments: Option<Arguments>,
    #[serde(default)]
    pub downloads: Option<Downloads>,
    #[serde(default)]
    pub libraries: Vec<Library>,
    #[serde(default)]
    pub asset_index: Option<AssetIndex>,
    #[serde(default)]
    pub assets: Option<String>,
    #[serde(default)]
    pub java_version: Option<JavaVersion>,
    #[serde(default, rename = "type")]
    pub kind: Option<String>,
}

impl VersionDetail {
    pub fn main_class(&self) -> &str {
        self.main_class.as_deref().filter(|s| !s.is_empty()).unwrap_or("net.minecraft.client.main.Main")
    }

    pub fn kind_name(&self) -> &str {
        self.kind.as_deref().filter(|s| !s.is_empty()).unwrap_or("release")
    }

    pub fn asset_index_id(&self) -> String {
        self.asset_index
            .as_ref()
            .map(|a| a.id.clone())
            .filter(|s| !s.is_empty())
            .or_else(|| self.assets.clone())
            .unwrap_or_else(|| self.id.clone())
    }

    /// Java minimum dari metadata Mojang; versi lama tanpa `javaVersion` memakai Java 8.
    pub fn java_major(&self) -> u32 {
        self.java_version.as_ref().and_then(|j| j.major_version).unwrap_or(8)
    }
}

/// Lingkungan evaluasi aturan. Android diperlakukan sebagai Linux/arm64 (sama seperti Nux/Pojav).
#[derive(Clone, Copy, Debug)]
pub struct Env {
    pub os: &'static str,
    pub arch: &'static str,
}

pub const ANDROID_ENV: Env = Env { os: "linux", arch: "arm64" };

fn os_rule_matches(rule: &OsRule, env: Env) -> bool {
    if let Some(name) = &rule.name {
        if !name.eq_ignore_ascii_case(env.os) {
            return false;
        }
    }
    if let Some(arch) = &rule.arch {
        let ok = match arch.to_ascii_lowercase().as_str() {
            "arm64" | "aarch64" => env.arch == "arm64",
            "x86" | "i386" | "x86_64" | "amd64" => false,
            other => other == env.arch,
        };
        if !ok {
            return false;
        }
    }
    // os.version (regex versi OS desktop) tidak berlaku di Android; aturan seperti itu tidak cocok.
    if rule.version.is_some() {
        return false;
    }
    true
}

/// Aturan Mojang: tanpa aturan = boleh; kalau ada aturan, mulai dari tolak lalu aturan yang cocok
/// mengubah keputusan sesuai urutan. Fitur (demo, resolusi kustom) dianggap tidak aktif.
pub fn rules_allow(rules: &[Rule], env: Env) -> bool {
    if rules.is_empty() {
        return true;
    }
    let mut allow = false;
    for r in rules {
        let os_ok = r.os.as_ref().map_or(true, |o| os_rule_matches(o, env));
        let feat_ok = r.features.as_ref().map_or(true, |f| f.values().all(|v| !*v));
        if os_ok && feat_ok {
            allow = r.action == "allow";
        }
    }
    allow
}

/// `group:artifact:version[:classifier][@ext]` -> path relatif Maven.
pub fn maven_path(coord: &str) -> Option<String> {
    let (coord, ext) = match coord.split_once('@') {
        Some((c, e)) => (c, e),
        None => (coord, "jar"),
    };
    let parts: Vec<&str> = coord.split(':').collect();
    if parts.len() < 3 || parts[0].is_empty() || parts[1].is_empty() || parts[2].is_empty() {
        return None;
    }
    let (group, artifact, version) = (parts[0], parts[1], parts[2]);
    let mut file = format!("{artifact}-{version}");
    if let Some(c) = parts.get(3).filter(|c| !c.is_empty()) {
        file.push('-');
        file.push_str(c);
    }
    file.push('.');
    file.push_str(ext);
    Some(format!("{}/{artifact}/{version}/{file}", group.replace('.', "/")))
}

impl Library {
    pub fn allowed(&self, env: Env) -> bool {
        self.rules.as_ref().map_or(true, |r| rules_allow(r, env))
    }

    pub fn artifact(&self) -> Option<&Artifact> {
        self.downloads.as_ref()?.artifact.as_ref()
    }

    pub fn artifact_path(&self) -> Option<String> {
        if let Some(p) = self.artifact().and_then(|a| a.path.clone()).filter(|p| !p.is_empty()) {
            return Some(p);
        }
        maven_path(&self.name)
    }
}

fn safe_component(s: &str) -> bool {
    !s.is_empty()
        && s.len() <= 128
        && s.chars().all(|c| c.is_ascii_alphanumeric() || matches!(c, '.' | '_' | '-' | '+'))
        && !s.starts_with('.')
}

fn write_atomic(path: &Path, bytes: &[u8]) -> Result<(), String> {
    let parent = path.parent().ok_or_else(|| format!("path tidak valid: {}", path.display()))?;
    fs::create_dir_all(parent).map_err(|e| format!("mkdir {}: {e}", parent.display()))?;
    let part = parent.join(format!(
        ".{}.part",
        path.file_name().and_then(|n| n.to_str()).unwrap_or("tmp")
    ));
    fs::write(&part, bytes).map_err(|e| format!("tulis {}: {e}", part.display()))?;
    fs::rename(&part, path).map_err(|e| format!("pindah {}: {e}", path.display()))
}

fn cache_fresh(path: &Path) -> bool {
    fs::metadata(path)
        .and_then(|m| m.modified())
        .ok()
        .and_then(|t| SystemTime::now().duration_since(t).ok())
        .map_or(false, |age| age < MANIFEST_TTL)
}

fn fetch_manifest(agent: &ureq::Agent, root: &Path, manifest_url: &str) -> Result<Manifest, String> {
    let cache = root.join(MANIFEST_CACHE);
    if cache_fresh(&cache) {
        if let Ok(bytes) = fs::read(&cache) {
            if let Ok(m) = serde_json::from_slice::<Manifest>(&bytes) {
                return Ok(m);
            }
        }
    }
    match download::get_bytes_mirrored(agent, manifest_url) {
        Ok(bytes) => {
            let manifest: Manifest = serde_json::from_slice(&bytes).map_err(|e| format!("manifest tidak valid: {e}"))?;
            let _ = write_atomic(&cache, &bytes);
            Ok(manifest)
        }
        Err(e) => match fs::read(&cache) {
            Ok(bytes) => serde_json::from_slice::<Manifest>(&bytes)
                .map_err(|_| format!("gagal mengunduh manifest ({e}) dan cache rusak")),
            Err(_) => Err(format!("gagal mengunduh manifest dan tidak ada cache: {e}")),
        },
    }
}

/// Ambil version JSON dari manifest resmi (cache di `versions/<id>/<id>.json`, diverifikasi SHA-1).
pub fn fetch_detail(agent: &ureq::Agent, root: &Path, version_id: &str, manifest_url: &str) -> Result<VersionDetail, String> {
    if !safe_component(version_id) {
        return Err(format!("id versi tidak valid: {version_id}"));
    }
    let manifest = fetch_manifest(agent, root, manifest_url)?;
    let entry = manifest
        .versions
        .into_iter()
        .find(|v| v.id == version_id)
        .ok_or_else(|| format!("versi {version_id} tidak ada di manifest Mojang"))?;
    let json_path = root.join("versions").join(version_id).join(format!("{version_id}.json"));
    let want_sha1 = entry.sha1.as_deref().map(str::trim).filter(|s| !s.is_empty()).map(str::to_ascii_lowercase);

    let mut bytes: Option<Vec<u8>> = None;
    if let Ok(cached) = fs::read(&json_path) {
        let ok = match &want_sha1 {
            Some(h) => download::sha1_bytes(&cached) == *h,
            None => !cached.is_empty(),
        };
        if ok {
            bytes = Some(cached);
        }
    }
    let bytes = match bytes {
        Some(b) => b,
        None => {
            let fresh = download::get_bytes_mirrored(agent, &entry.url)?;
            if let Some(want) = &want_sha1 {
                let got = download::sha1_bytes(&fresh);
                if got != *want {
                    return Err(format!("sha1 version JSON tidak cocok: dapat {got}, harus {want}"));
                }
            }
            write_atomic(&json_path, &fresh)?;
            fresh
        }
    };
    serde_json::from_slice::<VersionDetail>(&bytes).map_err(|e| format!("version JSON {version_id} tidak valid: {e}"))
}

pub fn client_task(detail: &VersionDetail, root: &Path) -> Option<Task> {
    if !safe_component(&detail.id) {
        return None;
    }
    let a = detail.downloads.as_ref()?.client.as_ref()?;
    let url = a.url.clone().filter(|u| !u.is_empty())?;
    let dest = root.join("versions").join(&detail.id).join(format!("{}.jar", detail.id));
    Some(Task { url, sha1: a.sha1.clone(), size: a.size, dest })
}

/// Semua pustaka yang lolos aturan OS untuk perangkat ini (artefak utama, tanpa classifier native desktop).
pub fn library_tasks(detail: &VersionDetail, root: &Path, env: Env) -> Vec<Task> {
    let mut out = Vec::new();
    let mut seen: HashSet<std::path::PathBuf> = HashSet::new();
    for lib in &detail.libraries {
        if !lib.allowed(env) {
            continue;
        }
        let Some(a) = lib.artifact() else { continue };
        let Some(url) = a.url.clone().filter(|u| !u.is_empty()) else { continue };
        let Some(rel) = lib.artifact_path() else { continue };
        if rel.starts_with('/') || rel.split('/').any(|p| p == ".." || p.is_empty()) {
            continue;
        }
        let dest = root.join("libraries").join(rel);
        if seen.insert(dest.clone()) {
            out.push(Task { url, sha1: a.sha1.clone(), size: a.size, dest });
        }
    }
    out
}

pub fn asset_index_task(detail: &VersionDetail, root: &Path) -> Option<(Task, std::path::PathBuf)> {
    let idx = detail.asset_index.as_ref()?;
    let id = detail.asset_index_id();
    if !safe_component(&id) || idx.url.is_empty() {
        return None;
    }
    let dest = root.join("assets").join("indexes").join(format!("{id}.json"));
    let task = Task {
        url: idx.url.clone(),
        sha1: if idx.sha1.trim().is_empty() { None } else { Some(idx.sha1.clone()) },
        size: if idx.size > 0 { Some(idx.size) } else { None },
        dest: dest.clone(),
    };
    Some((task, dest))
}

/// Objek asset unik dari isi asset index; hash yang sama tidak diunduh dua kali.
pub fn asset_tasks(index_json: &[u8], root: &Path) -> Result<Vec<Task>, String> {
    asset_tasks_from(index_json, root, RESOURCES_URL)
}

pub fn asset_tasks_from(index_json: &[u8], root: &Path, base_url: &str) -> Result<Vec<Task>, String> {
    let idx: AssetIndexFile = serde_json::from_slice(index_json).map_err(|e| format!("asset index tidak valid: {e}"))?;
    let mut seen = HashSet::new();
    let mut out = Vec::with_capacity(idx.objects.len());
    let base = base_url.trim_end_matches('/');
    for obj in idx.objects.values() {
        let hash = obj.hash.to_ascii_lowercase();
        if hash.len() < 3 || !hash.chars().all(|c| c.is_ascii_hexdigit()) {
            continue;
        }
        if !seen.insert(hash.clone()) {
            continue;
        }
        let prefix = &hash[..2];
        let dest = root.join("assets").join("objects").join(prefix).join(&hash);
        out.push(Task {
            url: format!("{base}/{prefix}/{hash}"),
            sha1: Some(hash.clone()),
            size: if obj.size > 0 { Some(obj.size) } else { None },
            dest,
        });
    }
    // Berkas besar dulu supaya ekor antrean paralel pendek.
    out.sort_by(|a, b| b.size.unwrap_or(0).cmp(&a.size.unwrap_or(0)));
    Ok(out)
}

#[derive(Debug, Clone, Default)]
pub struct InstallReport {
    pub id: String,
    pub downloaded: usize,
    pub skipped: usize,
    pub bytes: u64,
    pub files: usize,
    pub elapsed_ms: u128,
}

fn merge(into: &mut FetchStats, from: FetchStats) {
    into.downloaded += from.downloaded;
    into.skipped += from.skipped;
    into.failed += from.failed;
    into.bytes += from.bytes;
}

fn upsert_version(conn: &Connection, detail: &VersionDetail) -> rusqlite::Result<()> {
    let client_sha1 = detail
        .downloads
        .as_ref()
        .and_then(|d| d.client.as_ref())
        .and_then(|c| c.sha1.clone())
        .unwrap_or_default();
    conn.execute(
        "INSERT INTO minecraft_versions(id, type, main_class, asset_index, java_major, client_sha1) \
         VALUES (?1,?2,?3,?4,?5,?6) \
         ON CONFLICT(id) DO UPDATE SET type=excluded.type, main_class=excluded.main_class, \
         asset_index=excluded.asset_index, java_major=excluded.java_major, client_sha1=excluded.client_sha1, \
         installed_at=strftime('%s','now')",
        params![
            detail.id,
            detail.kind_name(),
            detail.main_class(),
            detail.asset_index_id(),
            detail.java_major() as i64,
            client_sha1
        ],
    )?;
    Ok(())
}

/// Pasang satu versi Minecraft ke `root` (`versions/`, `libraries/`, `assets/`).
pub fn install(
    conn: &Connection,
    root: &Path,
    version_id: &str,
    threads: usize,
    progress: &Progress,
) -> Result<InstallReport, String> {
    install_from(conn, root, version_id, MANIFEST_URL, threads, progress)
}

pub fn install_from(
    conn: &Connection,
    root: &Path,
    version_id: &str,
    manifest_url: &str,
    threads: usize,
    progress: &Progress,
) -> Result<InstallReport, String> {
    install_full(conn, root, version_id, manifest_url, RESOURCES_URL, threads, progress)
}

fn install_full(
    conn: &Connection,
    root: &Path,
    version_id: &str,
    manifest_url: &str,
    resources_url: &str,
    threads: usize,
    progress: &Progress,
) -> Result<InstallReport, String> {
    let t0 = Instant::now();
    if !safe_component(version_id) {
        return Err(format!("id versi tidak valid: {version_id}"));
    }
    fs::create_dir_all(root).map_err(|e| format!("mkdir {}: {e}", root.display()))?;
    let agent = download::new_agent();
    progress.reset("metadata");
    let detail = fetch_detail(&agent, root, version_id, manifest_url)?;

    // Fase 1: client jar, pustaka, asset index.
    let mut files: Vec<Task> = Vec::with_capacity(detail.libraries.len() + 2);
    if let Some(t) = client_task(&detail, root) {
        files.push(t);
    }
    files.extend(library_tasks(&detail, root, ANDROID_ENV));
    let index_dest = asset_index_task(&detail, root);
    if let Some((t, _)) = &index_dest {
        files.push(t.clone());
    }
    files.sort_by(|a, b| b.size.unwrap_or(0).cmp(&a.size.unwrap_or(0)));
    let mut stats = FetchStats::default();
    progress.start_phase("files", files.len());
    merge(&mut stats, download::fetch_all(&agent, &files, threads, progress)?);

    // Fase 2: objek asset dari asset index.
    if let Some((_, index_path)) = index_dest {
        if let Ok(index_bytes) = fs::read(&index_path) {
            let assets = asset_tasks_from(&index_bytes, root, resources_url)?;
            progress.start_phase("assets", assets.len());
            merge(&mut stats, download::fetch_all(&agent, &assets, threads, progress)?);
        }
    }

    upsert_version(conn, &detail).map_err(|e| format!("gagal mencatat versi ke DB: {e}"))?;
    progress.set_phase("done");
    Ok(InstallReport {
        id: detail.id.clone(),
        downloaded: stats.downloaded,
        skipped: stats.skipped,
        bytes: stats.bytes,
        files: stats.downloaded + stats.skipped,
        elapsed_ms: t0.elapsed().as_millis(),
    })
}

/// Satu baris per versi terpasang: "id|type|main_class|java_major|asset_index".
pub fn list_installed(conn: &Connection) -> rusqlite::Result<String> {
    let mut st = conn.prepare("SELECT id, type, main_class, java_major, asset_index FROM minecraft_versions ORDER BY installed_at DESC, id")?;
    let rows = st.query_map([], |r| {
        Ok(format!(
            "{}|{}|{}|{}|{}",
            r.get::<_, String>(0)?,
            r.get::<_, String>(1)?,
            r.get::<_, String>(2)?,
            r.get::<_, i64>(3)?,
            r.get::<_, String>(4)?
        ))
    })?;
    Ok(rows.collect::<Result<Vec<_>, _>>()?.join("\n"))
}

pub fn is_installed(conn: &Connection, id: &str) -> bool {
    conn.query_row("SELECT 1 FROM minecraft_versions WHERE id=?1", [id], |_| Ok(())).is_ok()
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn aturan_os_linux_arm64() {
        let allow_linux: Vec<Rule> = serde_json::from_str(r#"[{"action":"allow","os":{"name":"linux"}}]"#).unwrap();
        let allow_osx: Vec<Rule> = serde_json::from_str(r#"[{"action":"allow","os":{"name":"osx"}}]"#).unwrap();
        let allow_win_or_linux: Vec<Rule> = serde_json::from_str(
            r#"[{"action":"allow","os":{"name":"windows"}},{"action":"allow","os":{"name":"linux"}},{"action":"disallow","os":{"name":"osx"}}]"#,
        )
        .unwrap();
        assert!(rules_allow(&[], ANDROID_ENV));
        assert!(rules_allow(&allow_linux, ANDROID_ENV));
        assert!(!rules_allow(&allow_osx, ANDROID_ENV));
        assert!(rules_allow(&allow_win_or_linux, ANDROID_ENV));
        // fitur (demo) tidak aktif -> argumen dilewati
        let demo: Vec<Rule> =
            serde_json::from_str(r#"[{"action":"allow","features":{"is_demo_user":true}}]"#).unwrap();
        assert!(!rules_allow(&demo, ANDROID_ENV));
    }

    #[test]
    fn path_maven() {
        assert_eq!(
            maven_path("org.ow2.asm:asm:9.6").as_deref(),
            Some("org/ow2/asm/asm/9.6/asm-9.6.jar")
        );
        assert_eq!(
            maven_path("io.netty:netty-transport-native-epoll:4.1.97.Final:linux-aarch_64").as_deref(),
            Some("io/netty/netty-transport-native-epoll/4.1.97.Final/netty-transport-native-epoll-4.1.97.Final-linux-aarch_64.jar")
        );
        assert_eq!(maven_path("org.lwjgl:lwjgl:3.3.3@zip").as_deref(), Some("org/lwjgl/lwjgl/3.3.3/lwjgl-3.3.3.zip"));
        assert_eq!(maven_path("bukan:koordinat"), None);
        assert!(!safe_component("../evil"));
        assert!(safe_component("1.21.4-rc-1"));
    }

    #[test]
    fn rencana_pustaka_dan_asset() {
        let json = r#"{
          "id":"1.21.4","type":"release","mainClass":"net.minecraft.client.main.Main",
          "javaVersion":{"component":"java-runtime-delta","majorVersion":21},
          "assetIndex":{"id":"19","sha1":"aa","size":5,"totalSize":9,"url":"https://piston-meta.mojang.com/x/19.json"},
          "downloads":{"client":{"sha1":"cc","size":10,"url":"https://piston-data.mojang.com/client.jar"}},
          "libraries":[
            {"name":"org.ow2.asm:asm:9.6","downloads":{"artifact":{"path":"org/ow2/asm/asm/9.6/asm-9.6.jar","sha1":"11","size":3,"url":"https://libraries.minecraft.net/asm.jar"}}},
            {"name":"ca.weblite:java-objc-bridge:1.1","rules":[{"action":"allow","os":{"name":"osx"}}],"downloads":{"artifact":{"path":"ca/weblite/x.jar","sha1":"22","size":4,"url":"https://libraries.minecraft.net/mac.jar"}}},
            {"name":"tanpa:artefak:1","downloads":{"artifact":null}}
          ]}"#;
        let d: VersionDetail = serde_json::from_str(json).unwrap();
        assert_eq!(d.java_major(), 21);
        assert_eq!(d.asset_index_id(), "19");
        let root = Path::new("/tmp/mc-root");
        let libs = library_tasks(&d, root, ANDROID_ENV);
        assert_eq!(libs.len(), 1);
        assert_eq!(libs[0].dest, root.join("libraries/org/ow2/asm/asm/9.6/asm-9.6.jar"));
        assert!(client_task(&d, root).unwrap().dest.ends_with("versions/1.21.4/1.21.4.jar"));
        let (idx_task, idx_dest) = asset_index_task(&d, root).unwrap();
        assert_eq!(idx_task.sha1.as_deref(), Some("aa"));
        assert_eq!(idx_dest, root.join("assets/indexes/19.json"));
        let index = br#"{"objects":{"a":{"hash":"aa11","size":2},"b":{"hash":"aa11","size":2},"c":{"hash":"bb22","size":1}}}"#;
        let tasks = asset_tasks(index, root).unwrap();
        assert_eq!(tasks.len(), 2);
        assert!(tasks.iter().all(|t| t.url.starts_with("https://resources.download.minecraft.net/")));
        assert!(tasks.iter().any(|t| t.dest.ends_with("assets/objects/bb/bb22")));
    }

    #[test]
    fn catat_dan_daftar_versi_terpasang() {
        let c = crate::db::open(":memory:").unwrap();
        let d: VersionDetail = serde_json::from_str(r#"{"id":"1.21.4","type":"release","javaVersion":{"majorVersion":21},"assetIndex":{"id":"19"}}"#).unwrap();
        upsert_version(&c, &d).unwrap();
        upsert_version(&c, &d).unwrap();
        assert_eq!(list_installed(&c).unwrap(), "1.21.4|release|net.minecraft.client.main.Main|21|19");
        assert!(is_installed(&c, "1.21.4"));
        assert!(!is_installed(&c, "1.20"));
    }

    /// Uji ujung-ke-ujung dengan server HTTP lokal: manifest -> version JSON -> client/pustaka/index/asset,
    /// termasuk verifikasi SHA-1 dan pemakaian ulang berkas yang sudah ada (idempoten).
    #[test]
    fn pasang_lengkap_lewat_http_lokal() {
        use std::io::{Read, Write};
        use std::net::TcpListener;
        use std::sync::Arc;

        fn sha(data: &[u8]) -> String {
            download::sha1_bytes(data)
        }

        let client = Arc::new(vec![b'C'; 2048]);
        let lib = Arc::new(vec![b'L'; 1024]);
        let asset = Arc::new(vec![b'A'; 512]);
        let asset_hash = sha(&asset);
        let index = Arc::new(format!(r#"{{"objects":{{"suara.ogg":{{"hash":"{asset_hash}","size":512}}}}}}"#).into_bytes());
        // Ikatan alamat dulu supaya URL di dalam fixture langsung benar.
        let listener = TcpListener::bind("127.0.0.1:0").unwrap();
        let addr = listener.local_addr().unwrap().to_string();
        let detail = Arc::new(
            format!(
                r#"{{
                "id":"1.21.4","type":"release","mainClass":"net.minecraft.client.main.Main",
                "javaVersion":{{"majorVersion":21}},
                "assetIndex":{{"id":"19","sha1":"{ish}","size":{isz},"url":"http://{addr}/index.json"}},
                "downloads":{{"client":{{"sha1":"{csh}","size":{csz},"url":"http://{addr}/client.jar"}}}},
                "libraries":[{{"name":"org.ow2.asm:asm:9.6","downloads":{{"artifact":{{"path":"org/ow2/asm/asm/9.6/asm-9.6.jar","sha1":"{lsh}","size":{lsz},"url":"http://{addr}/asm.jar"}}}}}}]
            }}"#,
                ish = sha(&index),
                isz = index.len(),
                csh = sha(&client),
                csz = client.len(),
                lsh = sha(&lib),
                lsz = lib.len(),
            )
            .into_bytes(),
        );
        let manifest = Arc::new(
            format!(
                r#"{{"versions":[{{"id":"1.21.4","type":"release","url":"http://{addr}/1.21.4.json","sha1":"{dsh}"}}]}}"#,
                dsh = sha(&detail)
            )
            .into_bytes(),
        );
        let routes: HashMap<String, Arc<Vec<u8>>> = HashMap::from([
            ("/manifest.json".to_string(), manifest),
            ("/1.21.4.json".to_string(), detail),
            ("/client.jar".to_string(), client),
            ("/asm.jar".to_string(), lib),
            ("/index.json".to_string(), index),
            (format!("/{}/{asset_hash}", &asset_hash[..2]), asset),
        ]);
        let routes = Arc::new(routes);
        std::thread::spawn(move || {
            for conn in listener.incoming().flatten() {
                let routes = routes.clone();
                std::thread::spawn(move || {
                    let mut c = conn;
                    let mut buf = [0u8; 4096];
                    let n = c.read(&mut buf).unwrap_or(0);
                    let req = String::from_utf8_lossy(&buf[..n]);
                    let path = req.split_whitespace().nth(1).unwrap_or("/").to_string();
                    let body: &[u8] = routes.get(&path).map(|v| v.as_slice()).unwrap_or(b"");
                    let status = if routes.contains_key(&path) { "200 OK" } else { "404 Not Found" };
                    let head = format!("HTTP/1.1 {status}\r\nContent-Length: {}\r\nConnection: close\r\n\r\n", body.len());
                    let _ = c.write_all(head.as_bytes());
                    let _ = c.write_all(body);
                });
            }
        });

        let root = std::env::temp_dir().join(format!("alzawy-install-test-{}", std::process::id()));
        let _ = fs::remove_dir_all(&root);
        fs::create_dir_all(&root).unwrap();
        let conn = crate::db::open(":memory:").unwrap();
        let p = Progress::new();
        let manifest_url = format!("http://{addr}/manifest.json");
        let resources_url = format!("http://{addr}");
        let r = install_full(&conn, &root, "1.21.4", &manifest_url, &resources_url, 4, &p).unwrap();
        assert_eq!(r.id, "1.21.4");
        assert_eq!(r.downloaded, 4, "{r:?}");
        assert!(root.join("versions/1.21.4/1.21.4.jar").exists());
        assert!(root.join("libraries/org/ow2/asm/asm/9.6/asm-9.6.jar").exists());
        assert!(root.join(format!("assets/objects/{}/{asset_hash}", &asset_hash[..2])).exists());
        assert_eq!(list_installed(&conn).unwrap(), "1.21.4|release|net.minecraft.client.main.Main|21|19");
        assert_eq!(download::snapshot(&p).split('|').nth(5), Some("done"));
        // Impor kedua: semua berkas sudah ada -> 0 unduhan baru.
        let r2 = install_full(&conn, &root, "1.21.4", &manifest_url, &resources_url, 4, &p).unwrap();
        assert_eq!(r2.downloaded, 0, "{r2:?}");
        assert_eq!(r2.files, 4);
        let _ = fs::remove_dir_all(&root);
    }
}

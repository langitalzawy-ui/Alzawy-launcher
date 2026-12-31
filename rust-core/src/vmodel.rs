//! Model `version.json` Mojang + evaluasi aturan (rules) OS/fitur.
//! Dipakai penyusun argumen peluncuran (`launch.rs`). Android diperlakukan sebagai `linux`
//! untuk aturan OS, dan semua fitur peluncur (demo, quick-play, resolusi kustom) dianggap nonaktif.
use serde::Deserialize;

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum Env {
    Windows,
    Osx,
    Linux,
    Android,
}

/// Lingkungan target launcher ini.
pub const ANDROID_ENV: Env = Env::Android;

impl Env {
    fn os_name(self) -> &'static str {
        match self {
            Env::Windows => "windows",
            Env::Osx => "osx",
            Env::Linux | Env::Android => "linux",
        }
    }
}

#[derive(Deserialize, Clone, Debug, Default)]
pub struct OsRule {
    #[serde(default)]
    pub name: Option<String>,
}

#[derive(Deserialize, Clone, Debug, Default)]
pub struct FeatureRules {
    #[serde(default)]
    pub is_demo_user: bool,
    #[serde(default)]
    pub has_custom_resolution: bool,
    #[serde(default)]
    pub has_quick_plays_support: bool,
    #[serde(default)]
    pub is_quick_play_singleplayer: bool,
    #[serde(default)]
    pub is_quick_play_multiplayer: bool,
    #[serde(default)]
    pub is_quick_play_realms: bool,
}

#[derive(Deserialize, Clone, Debug)]
pub struct Rule {
    pub action: String,
    #[serde(default)]
    pub os: Option<OsRule>,
    #[serde(default)]
    pub features: Option<FeatureRules>,
}

impl Rule {
    /// Aturan cocok kalau OS cocok (jika disyaratkan) dan semua fitur yang diminta aktif.
    /// Karena launcher sederhana ini tidak mengaktifkan fitur khusus, aturan berbasis fitur
    /// yang meminta fitur aktif dianggap tidak cocok.
    fn matches(&self, env: Env) -> bool {
        if let Some(os) = &self.os {
            if let Some(name) = &os.name {
                if name != env.os_name() {
                    return false;
                }
            }
        }
        if let Some(f) = &self.features {
            let wants_feature = f.is_demo_user
                || f.has_custom_resolution
                || f.has_quick_plays_support
                || f.is_quick_play_singleplayer
                || f.is_quick_play_multiplayer
                || f.is_quick_play_realms;
            if wants_feature {
                return false;
            }
        }
        true
    }
}

/// Evaluasi aturan standar Mojang: aturan dievaluasi berurutan; aturan terakhir yang cocok
/// menentukan `allow`/`disallow`. Tanpa aturan berarti diizinkan.
pub fn rules_allow(rules: &[Rule], env: Env) -> bool {
    let mut allow = false;
    for r in rules {
        if r.matches(env) {
            allow = r.action == "allow";
        }
    }
    allow
}

/// Nilai argumen bisa satu string atau array string.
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

/// Satu entri di `arguments.jvm` / `arguments.game`: string polos atau objek bersyarat.
#[derive(Deserialize, Clone, Debug)]
#[serde(untagged)]
pub enum ArgEntry {
    Plain(String),
    Conditional { rules: Vec<Rule>, value: ArgValue },
}

#[derive(Deserialize, Clone, Debug)]
pub struct Artifact {
    #[serde(default)]
    pub path: Option<String>,
}

#[derive(Deserialize, Clone, Debug)]
pub struct LibraryDownloads {
    #[serde(default)]
    pub artifact: Option<Artifact>,
    #[serde(default)]
    pub classifiers: Option<serde_json::Value>,
}

#[derive(Deserialize, Clone, Debug)]
pub struct Library {
    pub name: String,
    #[serde(default)]
    pub rules: Option<Vec<Rule>>,
    #[serde(default)]
    pub downloads: Option<LibraryDownloads>,
    /// Format lama: peta classifier native, mis. {"linux":"natives-linux"}.
    #[serde(default)]
    pub natives: Option<serde_json::Value>,
    #[serde(default)]
    pub url: Option<String>,
}

/// Ubah koordinat Maven `grup:artefak:versi[:klasifier][@ekstensi]` menjadi path relatif.
pub fn maven_path(name: &str) -> Option<String> {
    let (coord, ext) = match name.rsplit_once('@') {
        Some((c, e)) if !e.is_empty() => (c, e),
        _ => (name, "jar"),
    };
    let p: Vec<&str> = coord.split(':').collect();
    if p.len() < 3 || p[0].is_empty() || p[1].is_empty() || p[2].is_empty() {
        return None;
    }
    let (g, a, v) = (p[0], p[1], p[2]);
    let classifier = p.get(3).copied().filter(|c| !c.is_empty());
    let gpath = g.replace('.', "/");
    let file = match classifier {
        Some(c) => format!("{a}-{v}-{c}.{ext}"),
        None => format!("{a}-{v}.{ext}"),
    };
    Some(format!("{gpath}/{a}/{v}/{file}"))
}

impl Library {
    pub fn allowed(&self, env: Env) -> bool {
        self.rules.as_ref().map(|rs| rules_allow(rs, env)).unwrap_or(true)
    }

    /// Entri yang hanya membawa native classifier (tidak ada jar artefak utama).
    pub fn is_native_classifier(&self) -> bool {
        if self.natives.is_some() {
            return true;
        }
        if let Some(d) = &self.downloads {
            if d.artifact.is_none() && d.classifiers.is_some() {
                return true;
            }
        }
        self.name.contains(":natives-")
    }

    /// Path relatif jar utama: pakai `downloads.artifact.path` bila ada; kalau tidak,
    /// turunkan dari koordinat Maven (library lama). Entri native murni mengembalikan `None`.
    pub fn artifact_path(&self) -> Option<String> {
        if let Some(p) = self
            .downloads
            .as_ref()
            .and_then(|d| d.artifact.as_ref())
            .and_then(|a| a.path.clone())
        {
            return Some(p);
        }
        if self.is_native_classifier() {
            return None;
        }
        maven_path(&self.name)
    }
}

#[derive(Deserialize, Clone, Debug)]
pub struct AssetIndexRef {
    #[serde(default)]
    pub id: Option<String>,
}

#[derive(Deserialize, Clone, Debug)]
pub struct JavaVersion {
    #[serde(rename = "majorVersion", default)]
    pub major_version: u32,
}

#[derive(Deserialize, Clone, Debug, Default)]
pub struct Arguments {
    #[serde(default)]
    pub game: Vec<ArgEntry>,
    #[serde(default)]
    pub jvm: Vec<ArgEntry>,
}

/// Hanya field yang dipakai launcher; field lain di JSON diabaikan serde.
#[derive(Deserialize, Clone, Debug)]
pub struct VersionDetail {
    pub id: String,
    #[serde(rename = "type", default)]
    pub kind: String,
    // Default kosong supaya JSON minimal/tidak lengkap tetap bisa diparse; JSON asli selalu memuatnya.
    #[serde(rename = "mainClass", default)]
    pub main_class: String,
    #[serde(default)]
    pub arguments: Option<Arguments>,
    #[serde(rename = "minecraftArguments", default)]
    pub minecraft_arguments: Option<String>,
    #[serde(default)]
    pub libraries: Vec<Library>,
    #[serde(rename = "assetIndex", default)]
    pub asset_index: Option<AssetIndexRef>,
    #[serde(default)]
    pub assets: Option<String>,
    #[serde(rename = "javaVersion", default)]
    pub java_version: Option<JavaVersion>,
}

impl VersionDetail {
    pub fn asset_index_id(&self) -> String {
        self.asset_index
            .as_ref()
            .and_then(|a| a.id.clone())
            .or_else(|| self.assets.clone())
            .filter(|s| !s.is_empty())
            .unwrap_or_else(|| "legacy".to_string())
    }

    pub fn kind_name(&self) -> &str {
        if self.kind.is_empty() {
            "release"
        } else {
            &self.kind
        }
    }

    pub fn main_class(&self) -> &str {
        &self.main_class
    }

    pub fn java_major(&self) -> u32 {
        self.java_version.as_ref().map(|j| j.major_version).unwrap_or(8)
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn path_maven_dari_koordinat() {
        assert_eq!(
            maven_path("com.example:foo:1.2.3").as_deref(),
            Some("com/example/foo/1.2.3/foo-1.2.3.jar")
        );
        assert_eq!(
            maven_path("org.lwjgl:lwjgl:3.3.3:natives-linux").as_deref(),
            Some("org/lwjgl/lwjgl/3.3.3/lwjgl-3.3.3-natives-linux.jar")
        );
        assert_eq!(maven_path("kurang:komponen").as_deref(), None);
    }

    #[test]
    fn aturan_os_android_diperlakukan_linux() {
        let linux_only: Rule = serde_json::from_str(r#"{"action":"allow","os":{"name":"linux"}}"#).unwrap();
        let osx_only: Rule = serde_json::from_str(r#"{"action":"allow","os":{"name":"osx"}}"#).unwrap();
        assert!(rules_allow(&[linux_only.clone()], Env::Android));
        assert!(!rules_allow(&[osx_only.clone()], Env::Android));
        // aturan terakhir yang cocok menang
        let deny_then_allow: Vec<Rule> = serde_json::from_str(
            r#"[{"action":"allow","os":{"name":"linux"}},{"action":"disallow","os":{"name":"linux"}}]"#,
        )
        .unwrap();
        assert!(!rules_allow(&deny_then_allow, Env::Android));
        // aturan fitur demo tidak cocok di launcher ini
        let demo: Rule = serde_json::from_str(r#"{"action":"allow","features":{"is_demo_user":true}}"#).unwrap();
        assert!(!rules_allow(&[demo], Env::Android));
    }

    #[test]
    fn library_tanpa_artifact_diturunkan_kecuali_native() {
        let old: Library = serde_json::from_str(r#"{"name":"net.minecraft:launchwrapper:1.12"}"#).unwrap();
        assert_eq!(old.artifact_path().as_deref(), Some("net/minecraft/launchwrapper/1.12/launchwrapper-1.12.jar"));
        let native: Library = serde_json::from_str(
            r#"{"name":"org.lwjgl.lwjgl:lwjgl-platform:2.9.0","natives":{"linux":"natives-linux"}}"#,
        )
        .unwrap();
        assert_eq!(native.artifact_path(), None);
    }
}

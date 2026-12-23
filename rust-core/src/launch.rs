//! Penyusun argumen peluncuran JVM + game (port dari `GameLauncher` Nux Launcher, bagian murni tanpa Android):
//! classpath dari pustaka yang lolos aturan, argumen JVM/game bercabang aturan, dan penggantian placeholder.
use crate::install::{rules_allow, ArgEntry, Env, VersionDetail};
use std::collections::HashSet;
use std::path::{Path, PathBuf};

#[derive(Clone, Debug)]
pub struct Account {
    pub username: String,
    /// UUID tanpa tanda hubung (format yang dikirim ke server Minecraft).
    pub uuid: String,
    pub access_token: String,
    /// "msa" untuk akun Microsoft, "legacy"/"mojang" untuk offline/lama.
    pub user_type: String,
}

impl Account {
    pub fn offline(username: &str, uuid: &str) -> Self {
        Self { username: username.to_string(), uuid: uuid.to_string(), access_token: "0".into(), user_type: "legacy".into() }
    }
}

#[derive(Clone, Debug)]
pub struct LaunchPaths<'a> {
    pub game_dir: &'a Path,
    pub assets_dir: &'a Path,
    pub natives_dir: &'a Path,
    pub libraries_dir: &'a Path,
    pub client_jar: &'a Path,
}

#[derive(Clone, Debug, PartialEq, Eq)]
pub struct LaunchCommand {
    pub jvm_args: Vec<String>,
    pub main_class: String,
    pub game_args: Vec<String>,
}

/// Classpath: pustaka yang lolos aturan (opsional tanpa LWJGL desktop) lalu client jar di akhir.
pub fn classpath(detail: &VersionDetail, paths: &LaunchPaths, env: Env, skip_lwjgl: bool) -> Vec<String> {
    let mut seen = HashSet::new();
    let mut out = Vec::new();
    for lib in &detail.libraries {
        if !lib.allowed(env) {
            continue;
        }
        if skip_lwjgl && lib.name.contains("org.lwjgl") {
            continue;
        }
        let Some(rel) = lib.artifact_path() else { continue };
        if rel.starts_with('/') || rel.split('/').any(|p| p == ".." || p.is_empty()) {
            continue;
        }
        let entry: PathBuf = paths.libraries_dir.join(rel);
        let s = entry.to_string_lossy().into_owned();
        if seen.insert(s.clone()) {
            out.push(s);
        }
    }
    let client = paths.client_jar.to_string_lossy().into_owned();
    if seen.insert(client.clone()) {
        out.push(client);
    }
    out
}

fn collect_argv(entries: &[ArgEntry], env: Env, out: &mut Vec<String>) {
    for e in entries {
        match e {
            ArgEntry::Plain(s) => out.push(s.clone()),
            ArgEntry::Conditional { rules, value } => {
                if rules_allow(rules, env) {
                    value.extend_into(out);
                }
            }
        }
    }
}

fn default_jvm_args() -> Vec<String> {
    [
        "-Djava.library.path=${natives_directory}",
        "-Djna.tmpdir=${natives_directory}",
        "-Dorg.lwjgl.system.SharedLibraryExtractPath=${natives_directory}",
        "-Dio.netty.native.workdir=${natives_directory}",
        "-Dminecraft.launcher.brand=${launcher_name}",
        "-Dminecraft.launcher.version=${launcher_version}",
        "-cp",
        "${classpath}",
    ]
    .iter()
    .map(|s| s.to_string())
    .collect()
}

/// Ganti `${kunci}` yang dikenal, lalu kosongkan placeholder tak dikenal (fitur tidak aktif).
fn substitute(tokens: &mut [String], vars: &[(&str, String)]) {
    for tok in tokens.iter_mut() {
        if !tok.contains("${") {
            continue;
        }
        for (k, v) in vars {
            if tok.contains("${") {
                let needle = format!("${{{k}}}");
                if tok.contains(&needle) {
                    *tok = tok.replace(&needle, v);
                }
            }
        }
        while let Some(start) = tok.find("${") {
            match tok[start..].find('}') {
                Some(rel_end) => tok.replace_range(start..start + rel_end + 1, ""),
                None => break,
            }
        }
    }
}

/// Susun argumen JVM dan argumen game. `memory_mb = 0` berarti tanpa `-Xmx`.
pub fn build_command(
    detail: &VersionDetail,
    paths: &LaunchPaths,
    account: &Account,
    memory_mb: u32,
    env: Env,
    skip_lwjgl: bool,
) -> Result<LaunchCommand, String> {
    let cp = classpath(detail, paths, env, skip_lwjgl);
    if cp.is_empty() {
        return Err("classpath kosong".into());
    }
    let cp_joined = cp.join(":");
    let asset_index = detail.asset_index_id();
    let token = if account.access_token.trim().is_empty() { "0" } else { account.access_token.as_str() };
    let uuid = account.uuid.replace('-', "");
    let auth_session = format!("token:{token}:{uuid}");
    let natives = paths.natives_dir.to_string_lossy().into_owned();
    let vars: Vec<(&str, String)> = vec![
        ("auth_player_name", account.username.clone()),
        ("version_name", detail.id.clone()),
        ("game_directory", paths.game_dir.to_string_lossy().into_owned()),
        ("assets_root", paths.assets_dir.to_string_lossy().into_owned()),
        ("game_assets", paths.assets_dir.to_string_lossy().into_owned()),
        ("assets_index_name", asset_index),
        ("auth_uuid", uuid),
        ("auth_access_token", token.to_string()),
        ("auth_session", auth_session),
        ("clientid", String::new()),
        ("auth_xuid", String::new()),
        ("user_type", account.user_type.clone()),
        ("version_type", detail.kind_name().to_string()),
        ("natives_directory", natives),
        ("launcher_name", "AlzawyLauncher".into()),
        ("launcher_version", env!("CARGO_PKG_VERSION").into()),
        ("classpath", cp_joined),
        ("library_directory", paths.libraries_dir.to_string_lossy().into_owned()),
        ("classpath_separator", ":".into()),
        ("user_properties", "{}".into()),
    ];

    let mut jvm_args = match &detail.arguments {
        Some(a) if !a.jvm.is_empty() => {
            let mut v = Vec::new();
            collect_argv(&a.jvm, env, &mut v);
            v
        }
        _ => default_jvm_args(),
    };
    substitute(&mut jvm_args, &vars);
    if memory_mb > 0 {
        jvm_args.insert(0, format!("-Xmx{memory_mb}m"));
    }

    let mut game_args = match &detail.arguments {
        Some(a) if !a.game.is_empty() => {
            let mut v = Vec::new();
            collect_argv(&a.game, env, &mut v);
            v
        }
        _ => detail
            .minecraft_arguments
            .as_deref()
            .unwrap_or("")
            .split_whitespace()
            .map(|s| s.to_string())
            .collect(),
    };
    substitute(&mut game_args, &vars);

    Ok(LaunchCommand {
        jvm_args,
        main_class: detail.main_class().to_string(),
        game_args,
    })
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::install::ANDROID_ENV;
    use std::path::Path;

    #[test]
    fn argumen_modern_dan_aturan_os() {
        let detail: VersionDetail = serde_json::from_str(
            r#"{
            "id":"1.21.4","type":"release","mainClass":"net.minecraft.client.main.Main",
            "assetIndex":{"id":"19"},
            "libraries":[
              {"name":"org.ow2.asm:asm:9.6","downloads":{"artifact":{"path":"org/ow2/asm/asm/9.6/asm-9.6.jar","url":"u"}}},
              {"name":"org.lwjgl:lwjgl:3.3.3","downloads":{"artifact":{"path":"org/lwjgl/lwjgl/3.3.3/lwjgl-3.3.3.jar","url":"u"}}},
              {"name":"ca.weblite:java-objc-bridge:1.1","rules":[{"action":"allow","os":{"name":"osx"}}],"downloads":{"artifact":{"path":"ca/weblite/x.jar","url":"u"}}}
            ],
            "arguments":{
              "jvm":[
                {"rules":[{"action":"allow","os":{"name":"osx"}}],"value":["-XstartOnFirstThread"]},
                {"rules":[{"action":"allow","os":{"name":"linux"}}],"value":"-Xss1M"},
                "-Djava.library.path=${natives_directory}",
                "-Dminecraft.launcher.brand=${launcher_name}",
                "-cp","${classpath}"
              ],
              "game":[
                "--username","${auth_player_name}","--version","${version_name}",
                "--gameDir","${game_directory}","--assetsDir","${assets_root}",
                "--assetIndex","${assets_index_name}","--uuid","${auth_uuid}",
                "--accessToken","${auth_access_token}","--userType","${user_type}",
                "--versionType","${version_type}",
                {"rules":[{"action":"allow","features":{"is_demo_user":true}}],"value":"--demo"}
              ]
            }}"#,
        )
        .unwrap();
        let paths = LaunchPaths {
            game_dir: Path::new("/data/game"),
            assets_dir: Path::new("/data/assets"),
            natives_dir: Path::new("/data/natives"),
            libraries_dir: Path::new("/data/libraries"),
            client_jar: Path::new("/data/versions/1.21.4/1.21.4.jar"),
        };
        let acc = Account { username: "Pemain".into(), uuid: "01234567-89ab-cdef-0123-456789abcdef".into(), access_token: "tok".into(), user_type: "msa".into() };
        let cmd = build_command(&detail, &paths, &acc, 2048, ANDROID_ENV, true).unwrap();
        assert_eq!(cmd.main_class, "net.minecraft.client.main.Main");
        assert_eq!(cmd.jvm_args[0], "-Xmx2048m");
        assert!(cmd.jvm_args.contains(&"-Xss1M".to_string()));
        assert!(!cmd.jvm_args.contains(&"-XstartOnFirstThread".to_string()));
        assert!(cmd.jvm_args.iter().all(|a| !a.contains("${")), "{:?}", cmd.jvm_args);
        let cp_arg = cmd.jvm_args.iter().find(|a| a.contains("asm-9.6.jar")).unwrap();
        assert!(!cp_arg.contains("lwjgl"), "LWJGL desktop dilewati di Android: {cp_arg}");
        assert!(!cp_arg.contains("java-objc-bridge"), "pustaka khusus macOS tidak ikut");
        assert!(cp_arg.ends_with("/data/versions/1.21.4/1.21.4.jar"));
        assert!(!cmd.game_args.contains(&"--demo".to_string()));
        assert!(cmd.game_args.windows(2).any(|w| w[0] == "--username" && w[1] == "Pemain"));
        assert!(cmd.game_args.windows(2).any(|w| w[0] == "--uuid" && w[1] == "0123456789abcdef0123456789abcdef"));
        assert!(cmd.game_args.windows(2).any(|w| w[0] == "--accessToken" && w[1] == "tok"));
        assert!(cmd.game_args.windows(2).any(|w| w[0] == "--assetIndex" && w[1] == "19"));
    }

    #[test]
    fn argumen_lama_minecraft_arguments() {
        let detail: VersionDetail = serde_json::from_str(
            r#"{"id":"1.8.9","type":"release","minecraftArguments":"--username ${auth_player_name} --version ${version_name} --gameDir ${game_directory} --assetsDir ${assets_root} --assetIndex ${assets_index_name} --uuid ${auth_uuid} --accessToken ${auth_access_token} --userProperties ${user_properties} --userType ${user_type}"}"#,
        )
        .unwrap();
        let paths = LaunchPaths {
            game_dir: Path::new("/g"),
            assets_dir: Path::new("/a"),
            natives_dir: Path::new("/n"),
            libraries_dir: Path::new("/l"),
            client_jar: Path::new("/v/1.8.9.jar"),
        };
        let cmd = build_command(&detail, &paths, &Account::offline("Steve", "abc"), 0, ANDROID_ENV, true).unwrap();
        assert!(cmd.jvm_args.iter().any(|a| a == "-Djava.library.path=/n"));
        assert!(cmd.jvm_args.iter().any(|a| a == "/v/1.8.9.jar"));
        assert_eq!(cmd.game_args.iter().filter(|a| a.as_str() == "abc").count(), 1);
        assert!(cmd.game_args.iter().any(|a| a == "legacy"));
        assert!(!cmd.game_args.iter().any(|a| a.contains("${")));
    }
}

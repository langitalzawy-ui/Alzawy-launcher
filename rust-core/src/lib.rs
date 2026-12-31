mod accounts;
pub mod db;
mod install;
mod instances;
mod jvm;
mod launch;
pub mod runtime;
mod settings;
mod vmodel;
pub mod versions;

use jni::objects::{JObject, JString};
use jni::sys::{jint, jstring};
use jni::JNIEnv;
use rusqlite::Connection;
use std::panic::catch_unwind;
use std::path::{Path, PathBuf};
use std::sync::Mutex;

static DB: Mutex<Option<Connection>> = Mutex::new(None);

/// Buka DB + migrasi. Mengembalikan "OK core=.. schema=.." atau "ERROR ..".
pub fn init_core(db_path: &str) -> String {
    #[cfg(target_os = "android")]
    android_logger::init_once(
        android_logger::Config::default().with_max_level(log::LevelFilter::Info).with_tag("AlzawyCore"),
    );
    match db::open(db_path) {
        Ok(c) => {
            let v = db::schema_version(&c);
            log::info!("core siap, skema v{v}");
            *DB.lock().unwrap_or_else(|e| e.into_inner()) = Some(c);
            format!("OK core={} schema={v}", env!("CARGO_PKG_VERSION"))
        }
        Err(e) => {
            log::error!("DB gagal dibuka: {e}");
            format!("ERROR {e}")
        }
    }
}

fn arg(env: &mut JNIEnv, s: &JString) -> Option<String> {
    env.get_string(s).ok().map(Into::into)
}

fn ret(env: &JNIEnv, s: String) -> jstring {
    env.new_string(s).map(|s| s.into_raw()).unwrap_or(std::ptr::null_mut())
}

fn with_db(f: impl FnOnce(&Connection) -> String) -> String {
    match DB.lock().unwrap_or_else(|e| e.into_inner()).as_ref() {
        Some(c) => f(c),
        None => "ERROR core belum diinisialisasi".into(),
    }
}

// panic tidak boleh menembus batas FFI
fn guarded(f: impl FnOnce() -> String + std::panic::UnwindSafe) -> String {
    catch_unwind(f).unwrap_or_else(|_| "ERROR panic di core".into())
}

#[no_mangle]
pub extern "system" fn Java_com_alzawy_launcher_nativebridge_NativeBridge_init(mut env: JNIEnv, _this: JObject, db_path: JString) -> jstring {
    let Some(path) = arg(&mut env, &db_path) else { return std::ptr::null_mut() };
    ret(&env, guarded(|| init_core(&path)))
}

#[no_mangle]
pub extern "system" fn Java_com_alzawy_launcher_nativebridge_NativeBridge_importRuntime(
    mut env: JNIEnv, _this: JObject, archive: JString, dest_root: JString, sha256: JString, license: JString,
) -> jstring {
    let (Some(a), Some(d), Some(h), Some(l)) = (arg(&mut env, &archive), arg(&mut env, &dest_root), arg(&mut env, &sha256), arg(&mut env, &license)) else {
        return std::ptr::null_mut();
    };
    ret(&env, guarded(|| with_db(|c| match runtime::import(c, Path::new(&a), Path::new(&d), &h, &l) {
        Ok(i) => format!("OK Java {} (libjvm: {})", i.version, i.libjvm.file_name().map_or(String::new(), |n| n.to_string_lossy().into())),
        Err(e) => format!("ERROR {e}"),
    })))
}

#[no_mangle]
pub extern "system" fn Java_com_alzawy_launcher_nativebridge_NativeBridge_listRuntimes(env: JNIEnv, _this: JObject) -> jstring {
    ret(&env, guarded(|| with_db(|c| runtime::list(c).unwrap_or_else(|e| format!("ERROR {e}")))))
}

#[no_mangle]
pub extern "system" fn Java_com_alzawy_launcher_nativebridge_NativeBridge_removeRuntime(
    mut env: JNIEnv, _this: JObject, id: jni::sys::jlong, dest_root: JString,
) -> jstring {
    let Some(d) = arg(&mut env, &dest_root) else { return std::ptr::null_mut() };
    ret(&env, guarded(|| with_db(|c| match runtime::remove(c, id, Path::new(&d)) {
        Ok(()) => "OK".into(),
        Err(e) => format!("ERROR {e}"),
    })))
}

#[no_mangle]
pub extern "system" fn Java_com_alzawy_launcher_nativebridge_NativeBridge_getSetting(mut env: JNIEnv, _this: JObject, key: JString, default: JString) -> jstring {
    let (Some(k), Some(d)) = (arg(&mut env, &key), arg(&mut env, &default)) else { return std::ptr::null_mut() };
    ret(&env, guarded(|| with_db(|c| settings::get(c, &k).ok().flatten().unwrap_or(d))))
}

#[no_mangle]
pub extern "system" fn Java_com_alzawy_launcher_nativebridge_NativeBridge_setSetting(mut env: JNIEnv, _this: JObject, key: JString, value: JString) -> jstring {
    let (Some(k), Some(v)) = (arg(&mut env, &key), arg(&mut env, &value)) else { return std::ptr::null_mut() };
    ret(&env, guarded(|| with_db(|c| match settings::set(c, &k, &v) { Ok(()) => "OK".into(), Err(e) => format!("ERROR {e}") })))
}

/// Uji start JVM untuk runtime `id`. Jalankan hanya di proses terpisah (lihat jvm.rs).
#[no_mangle]
pub extern "system" fn Java_com_alzawy_launcher_nativebridge_NativeBridge_probeJvm(mut env: JNIEnv, _this: JObject, id: jni::sys::jlong, work_dir: JString) -> jstring {
    let Some(w) = arg(&mut env, &work_dir) else { return std::ptr::null_mut() };
    ret(&env, guarded(|| with_db(|c| {
        let path: String = match c.query_row("SELECT runtime_path FROM java_runtimes WHERE id=?1", [id], |r| r.get(0)) {
            Ok(p) => p,
            Err(_) => return "ERROR runtime tidak ditemukan".into(),
        };
        let dir = Path::new(&path);
        let work = Path::new(&w);
        let result = runtime::inspect(dir)
            .and_then(|info| runtime::ready_for_jvm(dir, &info).map(|_| info))
            .and_then(|info| jvm::start_and_probe(&info.libjvm, dir, work, Some(&work.join("jvm.log")), None));
        match result {
            Ok(msg) => {
                let _ = c.execute("UPDATE java_runtimes SET validation_status='jvm_ok' WHERE id=?1", [id]);
                msg
            }
            Err(e) => format!("ERROR {e}"),
        }
    })))
}

#[no_mangle]
pub extern "system" fn Java_com_alzawy_launcher_nativebridge_NativeBridge_listVersions(mut env: JNIEnv, _this: JObject, json: JString, since: JString, kind: JString) -> jstring {
    let (Some(j), Some(s), Some(k)) = (arg(&mut env, &json), arg(&mut env, &since), arg(&mut env, &kind)) else { return std::ptr::null_mut() };
    ret(&env, guarded(|| versions::list(&j, &s, &k).unwrap_or_else(|e| format!("ERROR {e}"))))
}

#[no_mangle]
pub extern "system" fn Java_com_alzawy_launcher_nativebridge_NativeBridge_planVersion(mut env: JNIEnv, _this: JObject, id: JString, json: JString) -> jstring {
    let (Some(i), Some(j)) = (arg(&mut env, &id), arg(&mut env, &json)) else { return std::ptr::null_mut() };
    ret(&env, guarded(|| install::plan(&i, &j).unwrap_or_else(|e| format!("ERROR {e}"))))
}

#[no_mangle]
pub extern "system" fn Java_com_alzawy_launcher_nativebridge_NativeBridge_planAssets(mut env: JNIEnv, _this: JObject, json: JString) -> jstring {
    let Some(j) = arg(&mut env, &json) else { return std::ptr::null_mut() };
    ret(&env, guarded(|| install::plan_assets(&j).unwrap_or_else(|e| format!("ERROR {e}"))))
}

#[no_mangle]
pub extern "system" fn Java_com_alzawy_launcher_nativebridge_NativeBridge_verifySha1(mut env: JNIEnv, _this: JObject, path: JString, sha1: JString) -> jni::sys::jboolean {
    let (Some(p), Some(h)) = (arg(&mut env, &path), arg(&mut env, &sha1)) else { return 0 };
    catch_unwind(|| install::sha1_matches(Path::new(&p), &h)).unwrap_or(false) as jni::sys::jboolean
}

/// Muat kelas utama versi terpasang dengan runtime yang sudah `jvm_ok`. Hanya di proses terpisah.
fn check_game(c: &Connection, root: &Path, id: &str, work: &Path) -> Result<String, String> {
    let (cp, main, java) = install::game_classpath(root, id)?;
    let mut st = c.prepare("SELECT runtime_path FROM java_runtimes").map_err(|e| e.to_string())?;
    let paths: Vec<String> = st.query_map([], |r| r.get(0)).map_err(|e| e.to_string())?.flatten().collect();
    let (dir, info) = paths
        .iter()
        .filter_map(|p| runtime::inspect(Path::new(p)).ok().map(|i| (Path::new(p), i)))
        .filter(|(_, i)| runtime::compatible(i.major, java))
        .min_by_key(|(_, i)| i.major)
        .ok_or_else(|| format!("butuh runtime Java {java} (impor di layar Java)"))?;
    jvm::start_and_probe(&info.libjvm, dir, work, Some(&work.join("jvm.log")), Some((cp, main)))
}

#[no_mangle]
pub extern "system" fn Java_com_alzawy_launcher_nativebridge_NativeBridge_checkGame(mut env: JNIEnv, _this: JObject, root: JString, id: JString, work_dir: JString) -> jstring {
    let (Some(r), Some(i), Some(w)) = (arg(&mut env, &root), arg(&mut env, &id), arg(&mut env, &work_dir)) else { return std::ptr::null_mut() };
    ret(&env, guarded(|| with_db(|c| check_game(c, Path::new(&r), &i, Path::new(&w)).unwrap_or_else(|e| format!("ERROR {e}")))))
}

// ===================== Akun =====================

#[no_mangle]
pub extern "system" fn Java_com_alzawy_launcher_nativebridge_NativeBridge_accountAddOffline(
    mut env: JNIEnv, _this: JObject, username: JString, uuid: JString,
) -> jstring {
    let (Some(u), Some(id)) = (arg(&mut env, &username), arg(&mut env, &uuid)) else { return std::ptr::null_mut() };
    ret(&env, guarded(|| with_db(|c| match accounts::add_offline(c, &u, &id) {
        Ok(a) => format!("OK {}|{}|{}", a.uuid, a.username, a.kind),
        Err(e) => format!("ERROR {e}"),
    })))
}

#[no_mangle]
pub extern "system" fn Java_com_alzawy_launcher_nativebridge_NativeBridge_accountList(env: JNIEnv, _this: JObject) -> jstring {
    ret(&env, guarded(|| with_db(|c| accounts::list(c).unwrap_or_else(|e| format!("ERROR {e}")))))
}

#[no_mangle]
pub extern "system" fn Java_com_alzawy_launcher_nativebridge_NativeBridge_accountRemove(
    mut env: JNIEnv, _this: JObject, uuid: JString,
) -> jstring {
    let Some(u) = arg(&mut env, &uuid) else { return std::ptr::null_mut() };
    ret(&env, guarded(|| with_db(|c| match accounts::remove(c, &u) {
        Ok(()) => "OK".into(),
        Err(e) => format!("ERROR {e}"),
    })))
}

// ===================== Instance =====================

#[no_mangle]
pub extern "system" fn Java_com_alzawy_launcher_nativebridge_NativeBridge_instanceCreate(
    mut env: JNIEnv, _this: JObject,
    root: JString, name: JString, mc_version: JString, loader: JString, loader_version: JString, java_runtime: JString,
) -> jstring {
    let (Some(r), Some(n), Some(v), Some(l), Some(lv), Some(jr)) = (
        arg(&mut env, &root), arg(&mut env, &name), arg(&mut env, &mc_version),
        arg(&mut env, &loader), arg(&mut env, &loader_version), arg(&mut env, &java_runtime),
    ) else {
        return std::ptr::null_mut();
    };
    ret(&env, guarded(|| with_db(|c| match instances::create(c, Path::new(&r), &n, &v, &l, &lv, &jr) {
        Ok(id) => format!("OK {id}"),
        Err(e) => format!("ERROR {e}"),
    })))
}

#[no_mangle]
pub extern "system" fn Java_com_alzawy_launcher_nativebridge_NativeBridge_instanceList(env: JNIEnv, _this: JObject) -> jstring {
    ret(&env, guarded(|| with_db(|c| instances::list(c).unwrap_or_else(|e| format!("ERROR {e}")))))
}

#[no_mangle]
pub extern "system" fn Java_com_alzawy_launcher_nativebridge_NativeBridge_instanceRemove(
    mut env: JNIEnv, _this: JObject, root: JString, id: JString,
) -> jstring {
    let (Some(r), Some(i)) = (arg(&mut env, &root), arg(&mut env, &id)) else { return std::ptr::null_mut() };
    ret(&env, guarded(|| with_db(|c| match instances::remove(c, Path::new(&r), &i) {
        Ok(()) => "OK".into(),
        Err(e) => format!("ERROR {e}"),
    })))
}

// ===================== Peluncuran =====================

struct Prepared {
    cmd: launch::LaunchCommand,
    java_major: u32,
}

/// Bangun perintah peluncuran dari version JSON + folder game. `game_dir` kosong = root game bersama.
fn prepare_launch(
    root: &str, id: &str, username: &str, uuid: &str, token: &str, user_type: &str,
    memory_mb: i32, game_dir: &str,
) -> Result<Prepared, String> {
    let mem = memory_mb.max(256).min(16_384) as u32;
    let rootp = Path::new(root);
    let json = std::fs::read_to_string(rootp.join(format!("versions/{id}/{id}.json")))
        .map_err(|_| format!("Versi {id} belum terpasang (version JSON tidak ditemukan)."))?;
    let detail: vmodel::VersionDetail =
        serde_json::from_str(&json).map_err(|e| format!("Version JSON rusak: {e}"))?;
    let java_major = detail.java_major();

    let game_pb = if game_dir.trim().is_empty() {
        rootp.to_path_buf()
    } else {
        PathBuf::from(game_dir)
    };
    let assets = rootp.join("assets");
    let natives = rootp.join("natives").join(id);
    let libraries = rootp.join("libraries");
    let client = rootp.join(format!("versions/{id}/{id}.jar"));
    let paths = launch::LaunchPaths {
        game_dir: &game_pb,
        assets_dir: &assets,
        natives_dir: &natives,
        libraries_dir: &libraries,
        client_jar: &client,
    };
    let account = launch::Account {
        username: username.to_string(),
        uuid: uuid.to_string(),
        access_token: token.to_string(),
        user_type: user_type.to_string(),
    };
    let cmd = launch::build_command(&detail, &paths, &account, mem, vmodel::Env::Android, false)?;
    Ok(Prepared { cmd, java_major })
}

fn launch_plan_json(
    root: &str, id: &str, username: &str, uuid: &str, token: &str, user_type: &str,
    memory_mb: i32, game_dir: &str,
) -> Result<String, String> {
    let p = prepare_launch(root, id, username, uuid, token, user_type, memory_mb, game_dir)?;
    Ok(serde_json::json!({
        "mainClass": p.cmd.main_class,
        "javaMajor": p.java_major,
        "jvmArgs": p.cmd.jvm_args,
        "gameArgs": p.cmd.game_args,
    })
    .to_string())
}

/// Pilih runtime Java terpasang dengan major version terendah yang masih kompatibel.
fn pick_runtime(c: &Connection, required_major: u32) -> Result<(PathBuf, runtime::RuntimeInfo), String> {
    let mut st = c
        .prepare("SELECT runtime_path FROM java_runtimes")
        .map_err(|e| e.to_string())?;
    let paths: Vec<String> = st
        .query_map([], |r| r.get(0))
        .map_err(|e| e.to_string())?
        .flatten()
        .collect();
    let mut best: Option<(PathBuf, runtime::RuntimeInfo)> = None;
    for p in paths {
        let dir = PathBuf::from(&p);
        if let Ok(info) = runtime::inspect(&dir) {
            if runtime::compatible(info.major, required_major)
                && best.as_ref().map_or(true, |(_, b)| info.major < b.major)
            {
                best = Some((dir, info));
            }
        }
    }
    best.ok_or_else(|| {
        format!("Tidak ada runtime Java yang cocok (butuh Java {required_major}). Pasang di layar Java Runtime.")
    })
}

/// Bangun argumen lalu jalankan JVM + kelas utama game. Memblokir; hanya panggil di proses `:jvm`.
fn run_launch(
    c: &Connection, root: &str, id: &str, username: &str, uuid: &str, token: &str,
    user_type: &str, memory_mb: i32, game_dir: &str, work: &Path,
) -> Result<String, String> {
    let p = prepare_launch(root, id, username, uuid, token, user_type, memory_mb, game_dir)?;
    let _ = accounts::touch(c, uuid);
    let (dir, info) = pick_runtime(c, p.java_major)?;
    runtime::ready_for_jvm(&dir, &info)?;
    std::fs::create_dir_all(work).map_err(|e| e.to_string())?;
    let log = work.join("launch.log");
    jvm::start_game(
        &info.libjvm, &dir, work, Some(&log),
        &p.cmd.jvm_args, &p.cmd.main_class, &p.cmd.game_args,
    )
}

#[no_mangle]
pub extern "system" fn Java_com_alzawy_launcher_nativebridge_NativeBridge_buildLaunchCommand(
    mut env: JNIEnv, _this: JObject,
    root: JString, id: JString, username: JString, uuid: JString, token: JString, user_type: JString,
    memory_mb: jint, game_dir: JString,
) -> jstring {
    let (Some(r), Some(i), Some(u), Some(idu), Some(t), Some(ut), Some(gd)) = (
        arg(&mut env, &root), arg(&mut env, &id), arg(&mut env, &username), arg(&mut env, &uuid),
        arg(&mut env, &token), arg(&mut env, &user_type), arg(&mut env, &game_dir),
    ) else {
        return std::ptr::null_mut();
    };
    ret(&env, guarded(|| {
        launch_plan_json(&r, &i, &u, &idu, &t, &ut, memory_mb, &gd)
            .unwrap_or_else(|e| format!("ERROR {e}"))
    }))
}

#[no_mangle]
pub extern "system" fn Java_com_alzawy_launcher_nativebridge_NativeBridge_launchGame(
    mut env: JNIEnv, _this: JObject,
    root: JString, id: JString, username: JString, uuid: JString, token: JString, user_type: JString,
    memory_mb: jint, game_dir: JString, work_dir: JString,
) -> jstring {
    let (Some(r), Some(i), Some(u), Some(idu), Some(t), Some(ut), Some(gd), Some(w)) = (
        arg(&mut env, &root), arg(&mut env, &id), arg(&mut env, &username), arg(&mut env, &uuid),
        arg(&mut env, &token), arg(&mut env, &user_type), arg(&mut env, &game_dir), arg(&mut env, &work_dir),
    ) else {
        return std::ptr::null_mut();
    };
    ret(&env, guarded(|| with_db(|c| {
        run_launch(c, &r, &i, &u, &idu, &t, &ut, memory_mb, &gd, Path::new(&w))
            .unwrap_or_else(|e| format!("ERROR {e}"))
    })))
}

#[cfg(test)]
mod tests {
    #[test]
    fn init_core_ok() {
        assert!(super::init_core(":memory:").starts_with("OK core=0.1.0 schema=4"));
    }
    #[test]
    fn init_core_path_buruk_error() {
        assert!(super::init_core("/tidak/ada/dir/x.db").starts_with("ERROR"));
    }
}

pub mod db;
pub mod download;
pub mod install;
pub mod instances;
pub mod jvm;
pub mod launch;
pub mod runtime;
pub mod settings;
pub mod versions;

use jni::objects::{JObject, JString};
use jni::sys::jstring;
use jni::JNIEnv;
use rusqlite::Connection;
use std::panic::catch_unwind;
use std::path::Path;
use std::sync::Mutex;

static DB: Mutex<Option<Connection>> = Mutex::new(None);
static DB_PATH: Mutex<Option<String>> = Mutex::new(None);
/// Status kemajuan pemasangan versi Minecraft (dibaca UI lewat `getInstallProgress`).
pub static INSTALL_PROGRESS: download::Progress = download::Progress::new();

fn default_install_threads() -> usize {
    std::thread::available_parallelism().map(|n| (n.get() * 2).clamp(4, 24)).unwrap_or(8)
}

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
            *DB_PATH.lock().unwrap_or_else(|e| e.into_inner()) = Some(db_path.to_string());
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
            .and_then(|info| jvm::start_and_probe(&info.libjvm, dir, work, Some(&work.join("jvm.log"))));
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

/// Pasang versi Minecraft `id` ke `root` (versions/libraries/assets) memakai engine Rust.
/// Hasil: "OK <ringkasan>" atau "ERROR ..". Bisa dipanggil dari thread IO; tidak menahan kunci DB utama.
#[no_mangle]
pub extern "system" fn Java_com_alzawy_launcher_nativebridge_NativeBridge_installVersion(
    mut env: JNIEnv, _this: JObject, version_id: JString, root: JString,
) -> jstring {
    let (Some(id), Some(root)) = (arg(&mut env, &version_id), arg(&mut env, &root)) else {
        return std::ptr::null_mut();
    };
    ret(&env, guarded(move || {
        let db_path = DB_PATH.lock().unwrap_or_else(|e| e.into_inner()).clone();
        let Some(db_path) = db_path else { return "ERROR core belum diinisialisasi".into() };
        let threads = DB
            .lock()
            .unwrap_or_else(|e| e.into_inner())
            .as_ref()
            .and_then(|c| settings::get(c, "install_threads").ok().flatten())
            .and_then(|s| s.parse::<usize>().ok())
            .filter(|n| *n > 0)
            .unwrap_or_else(default_install_threads);
        match db::open(&db_path) {
            Ok(conn) => match install::install(&conn, Path::new(&root), &id, threads, &INSTALL_PROGRESS) {
                Ok(r) => format!(
                    "OK {} terpasang: {} berkas, {} diunduh, {} dilewati, {} KB, {} ms",
                    r.id, r.files, r.downloaded, r.skipped, r.bytes / 1024, r.elapsed_ms
                ),
                Err(e) => {
                    INSTALL_PROGRESS.set_phase("error");
                    format!("ERROR {e}")
                }
            },
            Err(e) => format!("ERROR buka DB: {e}"),
        }
    }))
}

/// Kemajuan pemasangan: "done|total|bytes|skipped|failed|fase".
#[no_mangle]
pub extern "system" fn Java_com_alzawy_launcher_nativebridge_NativeBridge_getInstallProgress(env: JNIEnv, _this: JObject) -> jstring {
    ret(&env, download::snapshot(&INSTALL_PROGRESS))
}

/// Satu baris per versi Minecraft terpasang: "id|type|main_class|java_major|asset_index".
#[no_mangle]
pub extern "system" fn Java_com_alzawy_launcher_nativebridge_NativeBridge_listInstalledVersions(env: JNIEnv, _this: JObject) -> jstring {
    ret(&env, guarded(|| with_db(|c| install::list_installed(c).unwrap_or_else(|e| format!("ERROR {e}")))))
}

#[no_mangle]
pub extern "system" fn Java_com_alzawy_launcher_nativebridge_NativeBridge_createInstance(
    mut env: JNIEnv, _this: JObject, name: JString, mc_version: JString, loader: JString, loader_version: JString,
    java_runtime: JString, root: JString,
) -> jstring {
    let (Some(name), Some(mc), Some(loader), Some(lv), Some(jr), Some(root)) = (
        arg(&mut env, &name), arg(&mut env, &mc_version), arg(&mut env, &loader),
        arg(&mut env, &loader_version), arg(&mut env, &java_runtime), arg(&mut env, &root),
    ) else {
        return std::ptr::null_mut();
    };
    ret(&env, guarded(move || with_db(|c| match instances::create(c, Path::new(&root), &name, &mc, &loader, &lv, &jr) {
        Ok(id) => format!("OK {id}"),
        Err(e) => format!("ERROR {e}"),
    })))
}

/// Satu baris per instance: "id|nama|versi|loader|versi_loader|runtime".
#[no_mangle]
pub extern "system" fn Java_com_alzawy_launcher_nativebridge_NativeBridge_listInstances(env: JNIEnv, _this: JObject) -> jstring {
    ret(&env, guarded(|| with_db(|c| instances::list(c).unwrap_or_else(|e| format!("ERROR {e}")))))
}

#[no_mangle]
pub extern "system" fn Java_com_alzawy_launcher_nativebridge_NativeBridge_removeInstance(
    mut env: JNIEnv, _this: JObject, id: JString, root: JString,
) -> jstring {
    let (Some(id), Some(root)) = (arg(&mut env, &id), arg(&mut env, &root)) else {
        return std::ptr::null_mut();
    };
    ret(&env, guarded(move || with_db(|c| match instances::remove(c, Path::new(&root), &id) {
        Ok(()) => "OK".into(),
        Err(e) => format!("ERROR {e}"),
    })))
}

#[cfg(test)]
mod tests {
    #[test]
    fn init_core_ok() {
        assert!(super::init_core(":memory:").starts_with("OK core=0.1.0 schema=3"));
    }
    #[test]
    fn init_core_path_buruk_error() {
        assert!(super::init_core("/tidak/ada/dir/x.db").starts_with("ERROR"));
    }
}

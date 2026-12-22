mod db;
mod runtime;
mod settings;

use jni::objects::{JObject, JString};
use jni::sys::jstring;
use jni::JNIEnv;
use rusqlite::Connection;
use std::panic::catch_unwind;
use std::path::Path;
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

#[cfg(test)]
mod tests {
    #[test]
    fn init_core_ok() {
        assert!(super::init_core(":memory:").starts_with("OK core=0.1.0 schema=2"));
    }
    #[test]
    fn init_core_path_buruk_error() {
        assert!(super::init_core("/tidak/ada/dir/x.db").starts_with("ERROR"));
    }
}

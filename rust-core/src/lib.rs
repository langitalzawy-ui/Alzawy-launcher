mod db;

use jni::objects::{JObject, JString};
use jni::sys::jstring;
use jni::JNIEnv;
use std::panic::catch_unwind;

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
            format!("OK core={} schema={v}", env!("CARGO_PKG_VERSION"))
        }
        Err(e) => {
            log::error!("DB gagal dibuka: {e}");
            format!("ERROR {e}")
        }
    }
}

#[no_mangle]
pub extern "system" fn Java_com_alzawy_launcher_nativebridge_NativeBridge_init(
    mut env: JNIEnv,
    _this: JObject,
    db_path: JString,
) -> jstring {
    let path: String = match env.get_string(&db_path) {
        Ok(s) => s.into(),
        Err(_) => return std::ptr::null_mut(),
    };
    // panic tidak boleh menembus batas FFI
    let out = catch_unwind(|| init_core(&path)).unwrap_or_else(|_| "ERROR panic di core".into());
    env.new_string(out).map(|s| s.into_raw()).unwrap_or(std::ptr::null_mut())
}

#[cfg(test)]
mod tests {
    #[test]
    fn init_core_ok() {
        assert!(super::init_core(":memory:").starts_with("OK core=0.1.0 schema=1"));
    }
    #[test]
    fn init_core_path_buruk_error() {
        assert!(super::init_core("/tidak/ada/dir/x.db").starts_with("ERROR"));
    }
}

//! Uji start JVM di dalam proses: dlopen libjvm.so lalu JNI_CreateJavaVM.
//! HotSpot tidak bisa dibuat ulang setelah dihancurkan, jadi uji ini HARUS jalan di proses terpisah yang
//! dibunuh setelah selesai (di Android: service dengan android:process=":jvm").
use jni::objects::{JString, JValue};
use jni::sys::{jint, JavaVM, JavaVMInitArgs, JavaVMOption, JNI_TRUE, JNI_VERSION_1_8};
use jni::JNIEnv;
use std::ffi::{c_char, c_void, CStr, CString};
use std::path::Path;

type CreateVm = unsafe extern "system" fn(*mut *mut JavaVM, *mut *mut c_void, *mut c_void) -> jint;

/// Mengembalikan "OK Java <versi> (<nama VM>, <arsitektur>)" atau pesan galat.
/// `log`: kalau diisi, stdout dan stderr proses dialihkan ke file ini (output HotSpot tidak muncul di logcat).
/// `game`: (classpath, kelas utama). Kalau diisi, kelas utama ikut dimuat untuk membuktikan classpath benar.
pub fn start_and_probe(libjvm: &Path, java_home: &Path, tmp: &Path, log: Option<&Path>, game: Option<(String, String)>) -> Result<String, String> {
    let (lj, jh, tm, lg) = (libjvm.to_owned(), java_home.to_owned(), tmp.to_owned(), log.map(|p| p.to_owned()));
    // thread sendiri dengan stack besar; HotSpot memakai thread pemanggil sebagai thread utama
    std::thread::Builder::new()
        .stack_size(16 << 20)
        .spawn(move || unsafe { run(&lj, &jh, &tm, lg.as_deref(), game) })
        .map_err(|e| e.to_string())?
        .join()
        .map_err(|_| "thread uji JVM panic".to_string())?
}

unsafe fn dl_error() -> String {
    let e = libc::dlerror();
    if e.is_null() { "tidak diketahui".into() } else { CStr::from_ptr(e).to_string_lossy().into_owned() }
}

unsafe fn run(libjvm: &Path, java_home: &Path, tmp: &Path, log: Option<&Path>, game: Option<(String, String)>) -> Result<String, String> {
    if let Some(l) = log {
        if let Ok(c) = CString::new(l.to_string_lossy().as_bytes()) {
            let fd = libc::open(c.as_ptr(), libc::O_WRONLY | libc::O_CREAT | libc::O_TRUNC, 0o644);
            if fd >= 0 {
                libc::dup2(fd, 1);
                libc::dup2(fd, 2);
                libc::close(fd);
            }
        }
    }
    let lib = CString::new(libjvm.to_string_lossy().as_bytes()).map_err(|e| e.to_string())?;
    let h = libc::dlopen(lib.as_ptr(), libc::RTLD_NOW | libc::RTLD_GLOBAL);
    if h.is_null() {
        return Err(format!("dlopen libjvm gagal: {}", dl_error()));
    }
    let sym = libc::dlsym(h, c"JNI_CreateJavaVM".as_ptr());
    if sym.is_null() {
        return Err("JNI_CreateJavaVM tidak ditemukan di libjvm".into());
    }
    let create: CreateVm = std::mem::transmute(sym);

    let mut opts = vec![
        format!("-Djava.home={}", java_home.display()),
        format!("-Djava.io.tmpdir={}", tmp.display()),
        format!("-XX:ErrorFile={}/hs_err.log", tmp.display()),
        "-Xmx128m".into(),
        "-Xms16m".into(),
        "-Xshare:off".into(), // arsip CDS bisa gagal dipetakan di Android
        "-XX:-UsePerfData".into(), // Android tidak punya /tmp untuk hsperfdata
        "-XX:+UseSerialGC".into(),
    ];
    if let Some((cp, _)) = &game {
        opts.push(format!("-Djava.class.path={cp}"));
    }
    let cstrs: Vec<CString> = opts.iter().map(|s: &String| CString::new(s.as_str()).unwrap()).collect();
    let mut options: Vec<JavaVMOption> = cstrs
        .iter()
        .map(|c| JavaVMOption { optionString: c.as_ptr() as *mut c_char, extraInfo: std::ptr::null_mut() })
        .collect();
    let mut args = JavaVMInitArgs { version: JNI_VERSION_1_8, nOptions: options.len() as jint, options: options.as_mut_ptr(), ignoreUnrecognized: JNI_TRUE };
    let mut vm: *mut JavaVM = std::ptr::null_mut();
    let mut env_ptr: *mut c_void = std::ptr::null_mut();
    let rc = create(&mut vm, &mut env_ptr, &mut args as *mut JavaVMInitArgs as *mut c_void);
    if rc != 0 {
        return Err(format!("JNI_CreateJavaVM gagal (kode {rc})"));
    }
    let mut env = JNIEnv::from_raw(env_ptr as *mut jni::sys::JNIEnv).map_err(|e| e.to_string())?;
    let ver = prop(&mut env, "java.version")?;
    let name = prop(&mut env, "java.vm.name")?;
    let arch = prop(&mut env, "os.arch")?;
    let mut out = format!("OK Java {ver} ({name}, {arch})");
    if let Some((cp, main)) = &game {
        if env.find_class(main.replace('.', "/")).is_err() {
            let _ = env.exception_describe(); // tercatat di jvm.log
            return Err(format!("kelas {main} gagal dimuat (lihat jvm.log)"));
        }
        out += &format!("; kelas {main} termuat, classpath {} berkas", cp.split(':').count());
    }
    Ok(out)
}

fn prop(env: &mut JNIEnv, key: &str) -> Result<String, String> {
    let k = env.new_string(key).map_err(|e| e.to_string())?;
    let v = env
        .call_static_method("java/lang/System", "getProperty", "(Ljava/lang/String;)Ljava/lang/String;", &[JValue::Object(&k)])
        .and_then(|v| v.l())
        .map_err(|e| e.to_string())?;
    if v.is_null() {
        return Ok(String::new());
    }
    env.get_string(&JString::from(v)).map(Into::into).map_err(|e| e.to_string())
}

#[cfg(test)]
mod tests {
    use std::path::Path;

    // Memakai JDK x86-64 milik mesin pengembang (kalau ada) untuk membuktikan jalur dlopen -> CreateJavaVM -> getProperty.
    // Uji ini hanya boleh satu per proses: HotSpot tidak bisa dibuat dua kali.
    #[test]
    fn start_jvm_dan_baca_versi() {
        let home = Path::new("/usr/lib/jvm/java-21-openjdk-amd64");
        let libjvm = home.join("lib/server/libjvm.so");
        if !libjvm.exists() {
            return;
        }
        let tmp = std::env::temp_dir();
        let r = super::start_and_probe(&libjvm, home, &tmp, None, Some(("/tidak/ada.jar".into(), "java.util.ArrayList".into()))).unwrap();
        assert!(r.starts_with("OK Java 21") && r.contains("ArrayList termuat"), "{r}");
    }
}

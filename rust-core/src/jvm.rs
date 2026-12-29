//! Uji start JVM di dalam proses: dlopen libjvm.so lalu JNI_CreateJavaVM.
//! HotSpot tidak bisa dibuat ulang setelah dihancurkan, jadi uji ini HARUS jalan di proses terpisah yang
//! dibunuh setelah selesai (di Android: service dengan android:process=":jvm").
use jni::objects::{JObject, JString, JValue};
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
    let _ = std::env::set_current_dir(tmp); // log4j menulis relatif ke folder kerja; di Android defaultnya "/"
    let lib = CString::new(libjvm.to_string_lossy().as_bytes()).map_err(|e| e.to_string())?;
    let h = libc::dlopen(lib.as_ptr(), libc::RTLD_NOW | libc::RTLD_GLOBAL);
    if h.is_null() {
        return Err(format!("dlopen libjvm gagal: {}", dl_error()));
    }
    preload(&java_home.join("lib"));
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
            return Err(format!("kelas {main} gagal dimuat: {}", why(&mut env)));
        }
        out += &format!("; kelas {main} termuat, classpath {} berkas", cp.split(':').count());
    }
    Ok(out)
}

/// Android tidak mencari dependensi di folder library sebelahnya (LD_LIBRARY_PATH diabaikan setelah proses jalan),
/// jadi semua .so runtime dimuat dulu dengan path penuh; diulang sampai tidak ada kemajuan supaya urutan
/// dependensi terpenuhi. Mengembalikan jumlah yang tetap gagal.
unsafe fn preload(dir: &Path) -> usize {
    let mut pending: Vec<CString> = std::fs::read_dir(dir)
        .into_iter()
        .flatten()
        .flatten()
        .map(|e| e.path())
        // libjsig menyadap fungsi sinyal; jangan dimuat paksa
        .filter(|p| p.extension().is_some_and(|x| x == "so") && !p.ends_with("libjsig.so"))
        .filter_map(|p| CString::new(p.to_string_lossy().as_bytes()).ok())
        .collect();
    loop {
        let before = pending.len();
        pending.retain(|p| libc::dlopen(p.as_ptr(), libc::RTLD_NOW | libc::RTLD_GLOBAL).is_null());
        if pending.len() == before {
            return before;
        }
    }
}

/// Rantai penyebab exception Java ("A <- B <- C"), supaya alasan gagal terlihat di layar.
fn why(env: &mut JNIEnv) -> String {
    let Ok(t) = env.exception_occurred() else { return "penyebab tidak terbaca".into() };
    let _ = env.exception_describe(); // jejak lengkap ke jvm.log, sekaligus membersihkan exception
    let mut cur = JObject::from(t);
    let mut parts = Vec::new();
    while !cur.is_null() && parts.len() < 5 {
        let text = env.call_method(&cur, "toString", "()Ljava/lang/String;", &[]).and_then(|v| v.l());
        let Ok(text) = text else { break };
        parts.push(env.get_string(&JString::from(text)).map(String::from).unwrap_or_default());
        let Ok(next) = env.call_method(&cur, "getCause", "()Ljava/lang/Throwable;", &[]).and_then(|v| v.l()) else { break };
        cur = next;
    }
    let _ = env.exception_clear();
    parts.join(" <- ")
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
    fn preload_menyelesaikan_dependensi_antar_library() {
        let dir = std::env::temp_dir().join(format!("preload-{}", std::process::id()));
        std::fs::create_dir_all(&dir).unwrap();
        std::fs::write(dir.join("base.c"), "int alz_base(void){return 1;}").unwrap();
        std::fs::write(dir.join("dep.c"), "int alz_base(void); int alz_dep(void){return alz_base();}").unwrap();
        let cc = |args: &[&str]| assert!(std::process::Command::new("cc").args(args).current_dir(&dir).status().unwrap().success());
        cc(&["-shared", "-fPIC", "base.c", "-o", "libalzbase.so", "-Wl,-soname,libalzbase.so"]);
        cc(&["-shared", "-fPIC", "dep.c", "-o", "libalzdep.so", "-L.", "-lalzbase"]); // tanpa rpath
        assert_eq!(unsafe { super::preload(&dir) }, 0);
    }

    #[test]
    fn start_jvm_muat_kelas_dari_classpath_dan_laporkan_penyebab() {
        // butuh JDK lengkap (ada javac); bisa ditunjuk lewat ALZAWY_TEST_JAVA_HOME
        let home = std::env::var("ALZAWY_TEST_JAVA_HOME").unwrap_or_else(|_| "/usr/lib/jvm/java-21-openjdk-amd64".into());
        let home = Path::new(&home);
        let (libjvm, javac) = (home.join("lib/server/libjvm.so"), home.join("bin/javac"));
        if !libjvm.exists() || !javac.exists() {
            return;
        }
        let dir = std::env::temp_dir().join(format!("jvm-cp-{}", std::process::id()));
        std::fs::create_dir_all(&dir).unwrap();
        std::fs::write(dir.join("Boom.java"), "public class Boom { static int x; static { if (x == 0) throw new IllegalStateException(\"sengaja\"); } }").unwrap();
        assert!(std::process::Command::new(javac).arg("-d").arg(&dir).arg(dir.join("Boom.java")).status().unwrap().success());
        let cp = dir.to_string_lossy().into_owned();
        let err = super::start_and_probe(&libjvm, home, &dir, None, Some((cp, "Boom".into()))).unwrap_err();
        assert!(err.contains("ExceptionInInitializerError") && err.contains("sengaja"), "{err}");
    }
}

//! Uji start JVM di dalam proses: dlopen libjvm.so lalu JNI_CreateJavaVM.
//! HotSpot tidak bisa dibuat ulang setelah dihancurkan, jadi uji ini HARUS jalan di proses terpisah yang
//! dibunuh setelah selesai (di Android: service dengan android:process=":jvm").
use jni::objects::{JObject, JString, JValue};
use jni::sys::{jint, jsize, JavaVM, JavaVMInitArgs, JavaVMOption, JNI_TRUE, JNI_VERSION_1_8};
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

/// Ubah argumen gaya baris perintah Minecraft menjadi opsi yang dimengerti JNI_CreateJavaVM.
///
/// - `-cp <cp>` / `-classpath <cp>` (dua token) digabung menjadi `-Djava.class.path=<cp>`,
///   karena API Invocation tidak memproses opsi launcher `-cp`.
/// - `--add-opens <mod=paket>` (dua token) digabung menjadi `--add-opens=<mod=paket>`;
///   hal sama untuk `--add-exports` dan `--add-reads`.
/// - Tambahkan properti aman Android (tanpa hsperfdata, CDS mati, tmpdir terarah).
pub fn prepare_options(raw: &[String], tmp: &Path) -> Vec<String> {
    let mut out: Vec<String> = Vec::with_capacity(raw.len() + 6);
    let mut cp: Option<String> = None;
    let mut i = 0;
    while i < raw.len() {
        let a = raw[i].as_str();
        match a {
            "-cp" | "-classpath" => {
                if i + 1 < raw.len() {
                    cp = Some(raw[i + 1].clone());
                    i += 2;
                    continue;
                }
            }
            "--add-opens" | "--add-exports" | "--add-reads" => {
                if i + 1 < raw.len() && !raw[i + 1].starts_with('-') {
                    out.push(format!("{a}={}", raw[i + 1]));
                    i += 2;
                    continue;
                }
            }
            _ => {}
        }
        out.push(raw[i].clone());
        i += 1;
    }
    if let Some(cp) = cp {
        out.retain(|o| !o.starts_with("-Djava.class.path="));
        out.push(format!("-Djava.class.path={cp}"));
    }
    out.push(format!("-Djava.io.tmpdir={}", tmp.display()));
    out.push("-XX:-UsePerfData".to_string());
    out.push("-Xshare:off".to_string());
    out
}

/// Jalankan kelas utama game dengan argumen lengkap. Memblokir sampai JVM/game berhenti;
/// WAJIB dipanggil dari proses terpisah (`:jvm`) karena HotSpot hanya boleh dibuat sekali per proses.
/// `raw_jvm` sudah termasuk `-Xmx...` dan `-cp ...` dari `launch::build_command`.
pub fn start_game(
    libjvm: &Path,
    java_home: &Path,
    tmp: &Path,
    log: Option<&Path>,
    raw_jvm: &[String],
    main_class: &str,
    game_args: &[String],
) -> Result<String, String> {
    let (lj, jh, tm, lg) = (
        libjvm.to_owned(),
        java_home.to_owned(),
        tmp.to_owned(),
        log.map(|p| p.to_owned()),
    );
    let jvm_args = raw_jvm.to_vec();
    let main = main_class.to_owned();
    let gargs = game_args.to_vec();
    std::thread::Builder::new()
        .stack_size(32 << 20) // thread utama game memakai stack besar
        .spawn(move || unsafe { run_game(&lj, &jh, &tm, lg.as_deref(), &jvm_args, &main, &gargs) })
        .map_err(|e| e.to_string())?
        .join()
        .map_err(|_| "thread game panic".to_string())?
}

unsafe fn run_game(
    libjvm: &Path,
    java_home: &Path,
    tmp: &Path,
    log: Option<&Path>,
    raw_jvm: &[String],
    main_class: &str,
    game_args: &[String],
) -> Result<String, String> {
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
    let _ = std::env::set_current_dir(tmp);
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

    let mut opts = prepare_options(raw_jvm, tmp);
    opts.push(format!("-Djava.home={}", java_home.display()));
    opts.push(format!("-XX:ErrorFile={}/hs_err.log", tmp.display()));
    let cstrs: Vec<CString> = opts.iter().map(|s| CString::new(s.as_str()).unwrap()).collect();
    let mut options: Vec<JavaVMOption> = cstrs
        .iter()
        .map(|c| JavaVMOption { optionString: c.as_ptr() as *mut c_char, extraInfo: std::ptr::null_mut() })
        .collect();
    let mut args = JavaVMInitArgs {
        version: JNI_VERSION_1_8,
        nOptions: options.len() as jint,
        options: options.as_mut_ptr(),
        ignoreUnrecognized: JNI_TRUE,
    };
    let mut vm: *mut JavaVM = std::ptr::null_mut();
    let mut env_ptr: *mut c_void = std::ptr::null_mut();
    let rc = create(&mut vm, &mut env_ptr, &mut args as *mut JavaVMInitArgs as *mut c_void);
    if rc != 0 {
        return Err(format!("JNI_CreateJavaVM gagal (kode {rc})"));
    }
    let mut env = JNIEnv::from_raw(env_ptr as *mut jni::sys::JNIEnv).map_err(|e| e.to_string())?;

    let main_slash = main_class.replace('.', "/");
    if env.find_class(main_slash.clone()).is_err() {
        return Err(format!("Kelas utama {main_class} gagal dimuat: {}", why(&mut env)));
    }

    // String[] argumen game
    let arr = env
        .new_object_array(game_args.len() as jsize, "java/lang/String", JObject::null())
        .map_err(|e| e.to_string())?;
    for (idx, a) in game_args.iter().enumerate() {
        let js = env.new_string(a).map_err(|e| e.to_string())?;
        env.set_object_array_element(&arr, idx as jsize, &js).map_err(|e| e.to_string())?;
    }

    let call = env.call_static_method(
        main_slash.as_str(),
        "main",
        "([Ljava/lang/String;)V",
        &[JValue::Object(&arr)],
    );
    if let Err(e) = call {
        let cause = why(&mut env);
        return Err(format!("Game berhenti: {e}{}", if cause.is_empty() { String::new() } else { format!(" | {cause}") }));
    }
    // main() bisa kembali sementara exception masih tertunda
    if let Ok(t) = env.exception_occurred() {
        let t = JObject::from(t);
        if !t.is_null() {
            return Err(format!("Game berhenti dengan exception: {}", why(&mut env)));
        }
    }
    Ok("Game ditutup secara normal.".to_string())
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

    #[test]
    fn opsi_disiapkan_dari_argumen_baris_perintah() {
        let tmp = std::path::Path::new("/data/tmp");
        let raw = vec![
            "-Xmx2048m".to_string(),
            "--add-opens".to_string(),
            "java.base/java.lang=ALL-UNNAMED".to_string(),
            "-Dfoo=bar".to_string(),
            "-cp".to_string(),
            "/a.jar:/b.jar".to_string(),
        ];
        let o = super::prepare_options(&raw, tmp);
        assert!(o.iter().any(|x| x == "-Xmx2048m"));
        assert!(o.iter().any(|x| x == "--add-opens=java.base/java.lang=ALL-UNNAMED"));
        assert!(o.iter().any(|x| x == "-Dfoo=bar"));
        assert!(o.iter().any(|x| x == "-Djava.class.path=/a.jar:/b.jar"));
        assert!(!o.iter().any(|x| x == "-cp"));
        assert!(o.iter().any(|x| x.starts_with("-Djava.io.tmpdir=")));
        // tidak ada --add-opens yang menggantung tanpa nilai
        assert!(!o.iter().any(|x| x == "--add-opens"));
    }
}

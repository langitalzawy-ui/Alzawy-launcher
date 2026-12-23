//! Bench engine (bukan bagian APK): `cargo run --profile bench --example bench -- <manifest.json> [runtime-archive] [jre-dir]`
//! Mengukur jalur yang menentukan startup & RAM launcher: buka DB, parsing manifest, inspeksi runtime,
//! dan impor runtime (hash + ekstrak). Angka dicetak dalam milidetik (median dari beberapa kali).
use std::path::{Path, PathBuf};
use std::time::Instant;

fn median(mut v: Vec<f64>) -> f64 {
    v.sort_by(|a, b| a.partial_cmp(b).unwrap());
    v[v.len() / 2]
}

fn bench(label: &str, n: usize, mut f: impl FnMut() -> f64) {
    for _ in 0..2 {
        f();
    }
    let samples: Vec<f64> = (0..n).map(|_| f()).collect();
    println!("{label}: median {:.3} ms (min {:.3}, max {:.3}, n={n})", median(samples.clone()), samples.iter().cloned().fold(f64::MAX, f64::min), samples.iter().cloned().fold(0.0, f64::max));
}

fn ms(d: std::time::Duration) -> f64 {
    d.as_secs_f64() * 1000.0
}

fn main() {
    let args: Vec<String> = std::env::args().collect();
    let manifest_path = args.get(1).cloned().unwrap_or_else(|| "manifest.json".into());
    let manifest = std::fs::read_to_string(&manifest_path).expect("baca manifest json");

    // 1) Startup core: buka DB + migrasi (file nyata di disk, seperti di HP)
    let db_path = std::env::temp_dir().join(format!("alzawy-bench-{}.db", std::process::id()));
    bench("init_core(file DB)", 20, || {
        let _ = std::fs::remove_file(&db_path);
        let t = Instant::now();
        let r = alzawy_core::init_core(db_path.to_str().unwrap());
        let d = t.elapsed();
        assert!(r.starts_with("OK"), "{r}");
        ms(d)
    });
    let _ = std::fs::remove_file(&db_path);
    // Panggilan init_core saat aplikasi dibuka normal: file DB sudah ada, hanya cek skema.
    assert!(alzawy_core::init_core(db_path.to_str().unwrap()).starts_with("OK"));
    bench("init_core(file DB existing)", 100, || {
        let t = Instant::now();
        let r = alzawy_core::init_core(db_path.to_str().unwrap());
        let d = t.elapsed();
        assert!(r.starts_with("OK"), "{r}");
        ms(d)
    });
    bench("init_core(:memory:)", 50, || {
        let t = Instant::now();
        let r = alzawy_core::init_core(":memory:");
        let d = t.elapsed();
        assert!(r.starts_with("OK"), "{r}");
        ms(d)
    });

    // 2) Parsing manifest versi (layar Unduhan memanggil ini tiap ganti filter)
    bench("versions::list(manifest 936 versi)", 50, || {
        let t = Instant::now();
        let r = alzawy_core::versions::list(&manifest, "2024-06-13", "release").unwrap();
        let d = t.elapsed();
        assert!(!r.is_empty());
        ms(d)
    });
    bench("versions::list(all)", 50, || {
        let t = Instant::now();
        let r = alzawy_core::versions::list(&manifest, "2024-06-13", "all").unwrap();
        let d = t.elapsed();
        assert!(!r.is_empty());
        ms(d)
    });

    // 3) Impor runtime (hash SHA-256 + ekstraksi zip/tar.xz)
    if let Some(archive) = args.get(2) {
        let archive = PathBuf::from(archive);
        let data = std::fs::metadata(&archive).map(|m| m.len()).unwrap_or(0);
        bench(&format!("runtime::sha256_file({} MB)", data / 1_048_576), 5, || {
            let t = Instant::now();
            let h = alzawy_core::runtime::sha256_file(&archive).unwrap();
            let d = t.elapsed();
            assert_eq!(h.len(), 64);
            ms(d)
        });
        bench(&format!("runtime::import({} MB)", data / 1_048_576), 3, || {
            let root = std::env::temp_dir().join(format!("alzawy-bench-rt-{}", std::process::id()));
            let _ = std::fs::remove_dir_all(&root);
            let c = alzawy_core::db::open(":memory:").unwrap();
            let t = Instant::now();
            let r = alzawy_core::runtime::import(&c, &archive, &root, "", "bench");
            let d = t.elapsed();
            assert!(r.is_ok(), "{:?}", r.err());
            let _ = std::fs::remove_dir_all(&root);
            ms(d)
        });
    }
    if let Some(jre) = args.get(3) {
        let jre = PathBuf::from(jre);
        bench("runtime::inspect(JRE)", 50, || {
            let t = Instant::now();
            let r = alzawy_core::runtime::inspect(&jre).unwrap();
            let d = t.elapsed();
            assert!(!r.version.is_empty());
            ms(d)
        });
    }
    let _ = Path::new(&manifest_path);
    // RAM proses engine (bukan seluruh aplikasi): berguna untuk membandingkan puncak pemakaian memori.
    if let Ok(s) = std::fs::read_to_string("/proc/self/status") {
        for l in s.lines().filter(|l| l.starts_with("VmHWM:") || l.starts_with("VmRSS:")) {
            println!("engine {l}");
        }
    }
}

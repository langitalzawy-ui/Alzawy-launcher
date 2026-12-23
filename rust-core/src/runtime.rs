//! Runtime Java Android: impor arsip, verifikasi, ekstraksi aman, validasi struktur, catat ke DB.
//! Belum menjalankan JVM; status "structure_ok" berarti struktur dan ABI cocok, bukan JVM terbukti jalan.
use rusqlite::{params, Connection};
use sha2::{Digest, Sha256};
use std::fs::{self, File};
use std::io::{self, Read, Write};
use std::path::{Path, PathBuf};

const EM_AARCH64: u16 = 183;
/// Buffer besar untuk hash/ekstrak: mengurangi syscall baca-tulis secara signifikan.
const IO_BUF: usize = 256 * 1024;

#[derive(Debug)]
pub struct RuntimeInfo {
    pub version: String,
    pub major: u32,
    pub libjvm: PathBuf,
}

/// "1.8.0_302" -> 8, "17.0.9" -> 17, "21" -> 21
fn parse_major(v: &str) -> Option<u32> {
    let mut it = v.split('.');
    let first = it.next()?;
    let part = if first == "1" { it.next()? } else { first };
    let digits: String = part.chars().take_while(|c| c.is_ascii_digit()).collect();
    digits.parse().ok()
}

/// shortcut: runtime >= kebutuhan dianggap cocok; Forge/mod lama bisa butuh versi persis, perketat saat Phase 6.
pub fn compatible(runtime_major: u32, required_major: u32) -> bool {
    runtime_major >= required_major
}

fn find_file(dir: &Path, name: &str, depth: u8) -> Option<PathBuf> {
    if depth == 0 {
        return None;
    }
    for e in fs::read_dir(dir).ok()?.flatten() {
        let p = e.path();
        let ft = e.file_type().ok()?; // tidak mengikuti symlink
        if ft.is_file() && e.file_name() == name {
            return Some(p);
        }
        if ft.is_dir() {
            if let Some(f) = find_file(&p, name, depth - 1) {
                return Some(f);
            }
        }
    }
    None
}

fn elf_is_aarch64(p: &Path) -> bool {
    let mut h = [0u8; 20];
    File::open(p).and_then(|mut f| f.read_exact(&mut h)).is_ok()
        && &h[..4] == b"\x7fELF"
        && u16::from_le_bytes([h[18], h[19]]) == EM_AARCH64
}

pub fn inspect(dir: &Path) -> Result<RuntimeInfo, String> {
    let release = fs::read_to_string(dir.join("release")).map_err(|_| "file 'release' tidak ada")?;
    let version = release
        .lines()
        .find_map(|l| l.strip_prefix("JAVA_VERSION=").map(|v| v.trim_matches('"').to_string()))
        .ok_or("JAVA_VERSION tidak ada di file release")?;
    let major = parse_major(&version).ok_or_else(|| format!("versi Java tidak terbaca: {version}"))?;
    let libjvm = find_file(&dir.join("lib"), "libjvm.so", 4).ok_or("libjvm.so tidak ditemukan")?;
    if !elf_is_aarch64(&libjvm) {
        return Err("libjvm.so bukan arm64 (aarch64)".into());
    }
    Ok(RuntimeInfo { version, major, libjvm })
}

pub fn sha256_file(path: &Path) -> Result<String, String> {
    let mut f = File::open(path).map_err(|e| e.to_string())?;
    let mut h = Sha256::new();
    let mut buf = vec![0u8; IO_BUF];
    loop {
        let n = match f.read(&mut buf) {
            Ok(0) => break,
            Ok(n) => n,
            Err(e) if e.kind() == io::ErrorKind::Interrupted => continue,
            Err(e) => return Err(e.to_string()),
        };
        h.update(&buf[..n]);
    }
    Ok(format!("{:x}", h.finalize()))
}

pub fn verify_sha256(path: &Path, expected: &str) -> Result<(), String> {
    let got = sha256_file(path)?;
    if got.eq_ignore_ascii_case(expected.trim()) { Ok(()) } else { Err(format!("checksum tidak cocok (didapat {got})")) }
}

/// Deteksi format dari magic bytes, bukan dari nama file.
fn extract(archive: &Path, dest: &Path) -> Result<(), String> {
    let mut magic = [0u8; 6];
    File::open(archive).and_then(|mut f| f.read_exact(&mut magic)).map_err(|e| e.to_string())?;
    let f = File::open(archive).map_err(|e| e.to_string())?;
    if magic.starts_with(b"PK") {
        let mut z = zip::ZipArchive::new(f).map_err(|e| e.to_string())?;
        let mut buf = vec![0u8; IO_BUF];
        let mut dirs: std::collections::HashSet<PathBuf> = std::collections::HashSet::new();
        for i in 0..z.len() {
            let mut e = z.by_index(i).map_err(|e| e.to_string())?;
            let Some(rel) = e.enclosed_name() else { continue }; // buang "../" dan path absolut
            let out = dest.join(rel);
            if e.is_dir() {
                if dirs.insert(out.clone()) {
                    fs::create_dir_all(&out).map_err(|e| e.to_string())?;
                }
            } else {
                if let Some(p) = out.parent() {
                    if dirs.insert(p.to_path_buf()) {
                        fs::create_dir_all(p).map_err(|e| e.to_string())?;
                    }
                }
                let mut o = File::create(&out).map_err(|e| e.to_string())?;
                loop {
                    let n = match e.read(&mut buf) {
                        Ok(0) => break,
                        Ok(n) => n,
                        Err(err) if err.kind() == io::ErrorKind::Interrupted => continue,
                        Err(err) => return Err(err.to_string()),
                    };
                    o.write_all(&buf[..n]).map_err(|e| e.to_string())?;
                }
            }
        }
        Ok(())
    } else if magic.starts_with(&[0xFD, b'7', b'z', b'X', b'Z']) {
        // tar::unpack_in menolak entri yang keluar dari folder tujuan
        let dec = liblzma::bufread::XzDecoder::new_parallel(io::BufReader::with_capacity(IO_BUF, f));
        let mut t = tar::Archive::new(dec);
        let mut buf = vec![0u8; IO_BUF];
        for e in t.entries().map_err(|e| e.to_string())? {
            let mut e = e.map_err(|e| e.to_string())?;
            let kind = e.header().entry_type();
            if kind.is_dir() || kind.is_symlink() || kind.is_hard_link() {
                e.unpack_in(dest).map_err(|e| e.to_string())?;
                continue;
            }
            // File biasa: validasi path dengan aturan tar crate, lalu salin dengan buffer besar.
            let rel = e.path().map_err(|e| e.to_string())?.into_owned();
            if rel.components().any(|c| !matches!(c, std::path::Component::Normal(_) | std::path::Component::CurDir)) {
                continue; // tolak path absolut / ".."
            }
            let out = dest.join(&rel);
            if let Some(p) = out.parent() { fs::create_dir_all(p).map_err(|e| e.to_string())?; }
            let mut o = File::create(&out).map_err(|e| e.to_string())?;
            loop {
                let n = match e.read(&mut buf) {
                    Ok(0) => break,
                    Ok(n) => n,
                    Err(err) if err.kind() == io::ErrorKind::Interrupted => continue,
                    Err(err) => return Err(err.to_string()),
                };
                o.write_all(&buf[..n]).map_err(|e| e.to_string())?;
            }
            if let Ok(mode) = e.header().mode() {
                use std::os::unix::fs::PermissionsExt;
                let _ = fs::set_permissions(&out, fs::Permissions::from_mode(mode & 0o777));
            }
        }
        Ok(())
    } else {
        Err("format arsip tidak dikenal (dukung: .zip, .tar.xz)".into())
    }
}

fn only_child_dir(dir: &Path) -> Option<PathBuf> {
    let mut it = fs::read_dir(dir).ok()?.flatten();
    let first = it.next()?;
    (it.next().is_none() && first.file_type().ok()?.is_dir()).then(|| first.path())
}

/// Impor runtime dari arsip lokal. Gagal di tengah jalan tidak meninggalkan folder setengah jadi.
pub fn import(conn: &Connection, archive: &Path, dest_root: &Path, sha256: &str, license: &str) -> Result<RuntimeInfo, String> {
    // checksum arsip selalu dihitung dan disimpan: dipakai juga untuk menolak impor ganda
    let digest = sha256_file(archive)?;
    if !sha256.trim().is_empty() && !digest.eq_ignore_ascii_case(sha256.trim()) {
        return Err(format!("checksum tidak cocok (didapat {digest})"));
    }
    if let Ok(id) = conn.query_row("SELECT id FROM java_runtimes WHERE checksum=?1", [&digest], |r| r.get::<_, i64>(0)) {
        return Err(format!("runtime ini sudah terpasang (id {id})"));
    }
    fs::create_dir_all(dest_root).map_err(|e| e.to_string())?;
    let tag = std::time::SystemTime::now().duration_since(std::time::UNIX_EPOCH).map_or(0, |d| d.as_nanos());
    let tmp = dest_root.join(format!(".tmp-{tag}"));
    fs::create_dir_all(&tmp).map_err(|e| e.to_string())?;
    let result = (|| {
        extract(archive, &tmp)?;
        let root = if tmp.join("release").exists() { tmp.clone() } else { only_child_dir(&tmp).ok_or("isi arsip bukan runtime Java")? };
        let info = inspect(&root)?;
        let final_dir = dest_root.join(format!("jre{}-{tag}", info.major));
        fs::rename(&root, &final_dir).map_err(|e| e.to_string())?;
        conn.execute(
            "INSERT INTO java_runtimes(version, architecture, runtime_path, provider, checksum, license, validation_status) VALUES (?1,'aarch64',?2,'local-import',?3,?4,'structure_ok')",
            params![info.version, final_dir.to_string_lossy(), digest, license],
        ).map_err(|e| { let _ = fs::remove_dir_all(&final_dir); e.to_string() })?;
        Ok(info)
    })();
    let _ = fs::remove_dir_all(&tmp);
    result
}

/// Java 8 dari Pojav menyimpan jar utamanya sebagai .pack; tanpa unpack JVM tidak bisa start.
pub fn ready_for_jvm(dir: &Path, info: &RuntimeInfo) -> Result<(), String> {
    if info.major <= 8 && !dir.join("lib/rt.jar").exists() {
        return Err("runtime Java 8 ini masih berformat .pack (rt.jar.pack); unpack belum didukung".into());
    }
    Ok(())
}

/// Hapus runtime: folder dan barisnya. Menolak path di luar folder runtime launcher.
pub fn remove(conn: &Connection, id: i64, root: &Path) -> Result<(), String> {
    let path: String = conn
        .query_row("SELECT runtime_path FROM java_runtimes WHERE id=?1", [id], |r| r.get(0))
        .map_err(|_| "runtime tidak ditemukan".to_string())?;
    if !Path::new(&path).starts_with(root) || Path::new(&path) == root {
        return Err("lokasi runtime di luar folder runtime launcher, tidak dihapus".into());
    }
    match fs::remove_dir_all(&path) {
        Ok(()) => {}
        Err(e) if e.kind() == io::ErrorKind::NotFound => {}
        Err(e) => return Err(e.to_string()),
    }
    conn.execute("DELETE FROM java_runtimes WHERE id=?1", [id]).map_err(|e| e.to_string())?;
    Ok(())
}

/// Satu baris per runtime: "id|versi|arsitektur|status".
pub fn list(conn: &Connection) -> rusqlite::Result<String> {
    let mut st = conn.prepare("SELECT id, version, architecture, validation_status FROM java_runtimes ORDER BY id")?;
    let rows = st.query_map([], |r| Ok(format!("{}|{}|{}|{}", r.get::<_, i64>(0)?, r.get::<_, String>(1)?, r.get::<_, String>(2)?, r.get::<_, String>(3)?)))?;
    Ok(rows.collect::<Result<Vec<_>, _>>()?.join("\n"))
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::io::Write;

    fn fake_elf(machine: u16) -> Vec<u8> {
        let mut b = vec![0u8; 64];
        b[..4].copy_from_slice(b"\x7fELF");
        b[18..20].copy_from_slice(&machine.to_le_bytes());
        b
    }
    fn tmpdir(n: &str) -> PathBuf {
        let d = std::env::temp_dir().join(format!("alzawy-test-{n}-{}", std::process::id()));
        let _ = fs::remove_dir_all(&d);
        fs::create_dir_all(&d).unwrap();
        d
    }
    fn make_zip(path: &Path, machine: u16, evil: bool) {
        let mut z = zip::ZipWriter::new(File::create(path).unwrap());
        let o = zip::write::SimpleFileOptions::default();
        z.start_file("jre17/release", o).unwrap();
        z.write_all(b"JAVA_VERSION=\"17.0.9\"\n").unwrap();
        z.start_file("jre17/lib/server/libjvm.so", o).unwrap();
        z.write_all(&fake_elf(machine)).unwrap();
        if evil {
            z.start_file("../evil.txt", o).unwrap();
            z.write_all(b"x").unwrap();
        }
        z.finish().unwrap();
    }

    #[test]
    fn versi_dan_kompatibilitas() {
        assert_eq!(parse_major("1.8.0_302"), Some(8));
        assert_eq!(parse_major("17.0.9"), Some(17));
        assert_eq!(parse_major("21"), Some(21));
        assert!(compatible(21, 17) && !compatible(8, 17));
    }

    #[test]
    fn impor_zip_ok_dan_tolak_path_traversal() {
        let d = tmpdir("zip");
        let a = d.join("rt.zip");
        make_zip(&a, EM_AARCH64, true);
        let c = crate::db::open(":memory:").unwrap();
        let info = import(&c, &a, &d.join("runtimes"), "", "GPLv2+CE").unwrap();
        assert_eq!(info.major, 17);
        assert!(!d.join("runtimes").join("evil.txt").exists() && !d.join("evil.txt").exists());
        assert_eq!(list(&c).unwrap(), "1|17.0.9|aarch64|structure_ok");
    }

    #[test]
    fn tolak_abi_salah_dan_checksum_salah() {
        let d = tmpdir("abi");
        let a = d.join("rt.zip");
        make_zip(&a, 62, false); // x86-64
        let c = crate::db::open(":memory:").unwrap();
        assert!(import(&c, &a, &d.join("r"), "", "").unwrap_err().contains("arm64"));
        assert!(import(&c, &a, &d.join("r"), "00", "").unwrap_err().contains("checksum"));
        assert_eq!(list(&c).unwrap(), ""); // tidak ada yang tercatat
        assert!(fs::read_dir(d.join("r")).unwrap().next().is_none()); // tidak ada sisa folder
    }

    #[test]
    fn impor_ganda_ditolak_dan_hapus_aman() {
        let d = tmpdir("dup");
        let a = d.join("rt.zip");
        make_zip(&a, EM_AARCH64, false);
        let c = crate::db::open(":memory:").unwrap();
        let root = d.join("rts");
        import(&c, &a, &root, "", "x").unwrap();
        assert!(import(&c, &a, &root, "", "x").unwrap_err().contains("sudah terpasang"));
        let dir = fs::read_dir(&root).unwrap().flatten().map(|e| e.path()).find(|p| p.is_dir()).unwrap();
        remove(&c, 1, &root).unwrap();
        assert!(!dir.exists());
        assert_eq!(list(&c).unwrap(), "");
        // path di luar folder runtime tidak boleh dihapus
        c.execute("INSERT INTO java_runtimes(id, version, architecture, runtime_path, provider, validation_status) VALUES (99,'8','aarch64','/tmp/bukan-punya-kita','x','x')", []).unwrap();
        assert!(remove(&c, 99, &root).unwrap_err().contains("di luar"));
    }

    #[test]
    fn impor_tar_xz() {
        let d = tmpdir("txz");
        let a = d.join("rt.tar.xz");
        let mut t = tar::Builder::new(liblzma::write::XzEncoder::new(File::create(&a).unwrap(), 1));
        for (name, data) in [("release", b"JAVA_VERSION=\"1.8.0_302\"\n".to_vec()), ("lib/aarch64/server/libjvm.so", fake_elf(EM_AARCH64))] {
            let mut h = tar::Header::new_gnu();
            h.set_size(data.len() as u64);
            h.set_mode(0o644);
            h.set_cksum();
            t.append_data(&mut h, name, &data[..]).unwrap();
        }
        t.into_inner().unwrap().finish().unwrap();
        let c = crate::db::open(":memory:").unwrap();
        assert_eq!(import(&c, &a, &d.join("r"), "", "").unwrap().major, 8);
    }
}

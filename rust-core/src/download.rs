//! Transport unduhan engine: HTTP (ureq + rustls), mirror BMCLAPI (port dari Nux Launcher
//! `MinecraftDownloader.getMirrorUrls`), verifikasi SHA-1 saat streaming, file sementara atomik,
//! dan eksekusi paralel dengan antrean indeks atomik (tanpa channel, tanpa alokasi per tugas).
use sha1::{Digest, Sha1};
use std::fs::{self, File};
use std::io::{Read, Write};
use std::path::{Path, PathBuf};
use std::sync::atomic::{AtomicU64, AtomicUsize, Ordering};
use std::sync::Mutex;
use std::time::Duration;

pub const USER_AGENT: &str = concat!("AlzawyLauncher/", env!("CARGO_PKG_VERSION"), " (Android)");
const READ_BUF: usize = 64 * 1024; // 64 KB, sama seperti buffer Nux MinecraftDownloader
const DEFAULT_RETRIES: u32 = 2;

/// Satu berkas yang harus ada di disk setelah unduhan selesai.
#[derive(Clone, Debug)]
pub struct Task {
    pub url: String,
    /// `None` = tidak diverifikasi (mis. beberapa artefak pustaka lama tanpa sha1).
    pub sha1: Option<String>,
    pub size: Option<u64>,
    pub dest: PathBuf,
}

pub fn new_agent() -> ureq::Agent {
    ureq::AgentBuilder::new()
        .timeout_connect(Duration::from_secs(15))
        .timeout_read(Duration::from_secs(30))
        .timeout_write(Duration::from_secs(30))
        .user_agent(USER_AGENT)
        .build()
}

/// URL asli dulu, lalu cermin BMCLAPI kalau host dikenal (sama seperti Nux Launcher).
pub fn candidate_urls(url: &str) -> Vec<String> {
    let mut out = vec![url.to_string()];
    const MIRRORS: &[(&str, &str)] = &[
        ("https://piston-data.mojang.com", "https://bmclapi2.bangbang93.com"),
        ("https://piston-meta.mojang.com", "https://bmclapi2.bangbang93.com"),
        ("https://libraries.minecraft.net", "https://bmclapi2.bangbang93.com/libraries"),
        ("https://resources.download.minecraft.net", "https://bmclapi2.bangbang93.com/assets"),
        ("https://meta.fabricmc.net", "https://bmclapi2.bangbang93.com/fabric-meta"),
        ("https://maven.fabricmc.net", "https://bmclapi2.bangbang93.com/maven"),
    ];
    for (from, to) in MIRRORS {
        if let Some(rest) = url.strip_prefix(from) {
            out.push(format!("{to}{rest}"));
            break;
        }
    }
    out
}

/// Status kemajuan yang bisa dibaca dari thread UI (JNI) tanpa memblokir pekerjaan unduhan.
pub struct Progress {
    pub phase: Mutex<String>,
    pub done: AtomicUsize,
    pub total: AtomicUsize,
    pub bytes: AtomicU64,
    pub skipped: AtomicUsize,
    pub failed: AtomicUsize,
}

impl Progress {
    pub const fn new() -> Self {
        Self {
            phase: Mutex::new(String::new()),
            done: AtomicUsize::new(0),
            total: AtomicUsize::new(0),
            bytes: AtomicU64::new(0),
            skipped: AtomicUsize::new(0),
            failed: AtomicUsize::new(0),
        }
    }

    pub fn reset(&self, phase: &str) {
        *self.phase.lock().unwrap_or_else(|e| e.into_inner()) = phase.to_string();
        self.done.store(0, Ordering::Relaxed);
        self.total.store(0, Ordering::Relaxed);
        self.bytes.store(0, Ordering::Relaxed);
        self.skipped.store(0, Ordering::Relaxed);
        self.failed.store(0, Ordering::Relaxed);
    }

    pub fn set_phase(&self, phase: &str) {
        *self.phase.lock().unwrap_or_else(|e| e.into_inner()) = phase.to_string();
    }

    pub fn start_phase(&self, phase: &str, total: usize) {
        *self.phase.lock().unwrap_or_else(|e| e.into_inner()) = phase.to_string();
        self.done.store(0, Ordering::Relaxed);
        self.total.store(total, Ordering::Relaxed);
    }

    pub fn phase_name(&self) -> String {
        self.phase.lock().unwrap_or_else(|e| e.into_inner()).clone()
    }
}

impl Default for Progress {
    fn default() -> Self {
        Self::new()
    }
}

/// "done|total|bytes|skipped|failed|fase" — satu baris untuk UI.
pub fn snapshot(p: &Progress) -> String {
    format!(
        "{}|{}|{}|{}|{}|{}",
        p.done.load(Ordering::Relaxed),
        p.total.load(Ordering::Relaxed),
        p.bytes.load(Ordering::Relaxed),
        p.skipped.load(Ordering::Relaxed),
        p.failed.load(Ordering::Relaxed),
        p.phase_name()
    )
}

pub fn sha1_bytes(data: &[u8]) -> String {
    let mut h = Sha1::new();
    h.update(data);
    format!("{:x}", h.finalize())
}

/// Unduh isi kecil (manifest/JSON) ke memori. Maksimal 32 MB.
pub fn get_bytes(agent: &ureq::Agent, url: &str) -> Result<Vec<u8>, String> {
    let resp = agent.get(url).call().map_err(|e| format!("gagal mengunduh {url}: {e}"))?;
    let mut buf = Vec::new();
    resp.into_reader()
        .take(32 * 1024 * 1024)
        .read_to_end(&mut buf)
        .map_err(|e| format!("gagal membaca {url}: {e}"))?;
    Ok(buf)
}

/// Ambil URL dengan cadangan mirror; mengembalikan isi dan URL yang berhasil.
pub fn get_bytes_mirrored(agent: &ureq::Agent, url: &str) -> Result<Vec<u8>, String> {
    let mut last = String::new();
    for cand in candidate_urls(url) {
        match get_bytes(agent, &cand) {
            Ok(b) => return Ok(b),
            Err(e) => last = e,
        }
    }
    Err(last)
}

/// Unduh satu berkas ke `dest` lewat berkas sementara `.part` di folder yang sama.
/// Mengembalikan jumlah byte yang ditulis; `0` berarti berkas lama sudah cocok dan dilewati.
fn fetch_one(agent: &ureq::Agent, task: &Task) -> Result<u64, String> {
    let expected_size = task.size.filter(|s| *s > 0);
    if let Ok(meta) = fs::metadata(&task.dest) {
        if meta.is_file() && meta.len() > 0 && (expected_size.is_none() || expected_size == Some(meta.len())) {
            // Jalur cepat seperti Nux: ukuran cocok = anggap sudah terpasang.
            return Ok(0);
        }
    }
    let parent = task.dest.parent().ok_or_else(|| format!("tujuan tidak valid: {}", task.dest.display()))?;
    fs::create_dir_all(parent).map_err(|e| format!("mkdir {}: {e}", parent.display()))?;
    let file_name = task.dest.file_name().and_then(|n| n.to_str()).ok_or("nama berkas tujuan tidak valid")?;
    let part = parent.join(format!(".{file_name}.part"));
    let want_sha1 = task.sha1.as_deref().map(str::trim).filter(|s| !s.is_empty()).map(str::to_ascii_lowercase);

    let mut last_err = String::from("tidak ada URL kandidat");
    for cand in candidate_urls(&task.url) {
        for attempt in 0..DEFAULT_RETRIES {
            match download_to_part(agent, &cand, &part, expected_size, want_sha1.as_deref()) {
                Ok(written) => {
                    if let Err(e) = fs::rename(&part, &task.dest) {
                        let _ = fs::remove_file(&part);
                        return Err(format!("gagal memindahkan {}: {e}", task.dest.display()));
                    }
                    return Ok(written);
                }
                Err(e) => {
                    let _ = fs::remove_file(&part);
                    last_err = e;
                    if attempt + 1 < DEFAULT_RETRIES {
                        std::thread::sleep(Duration::from_millis(150 * (attempt as u64 + 1)));
                    }
                }
            }
        }
    }
    Err(format!("{}: {last_err}", task.dest.display()))
}

fn download_to_part(agent: &ureq::Agent, url: &str, part: &Path, expected_size: Option<u64>, want_sha1: Option<&str>) -> Result<u64, String> {
    let resp = agent.get(url).call().map_err(|e| format!("HTTP {url}: {e}"))?;
    let mut reader = resp.into_reader();
    let mut file = File::create(part).map_err(|e| format!("buat {}: {e}", part.display()))?;
    let mut hasher = Sha1::new();
    let mut buf = vec![0u8; READ_BUF];
    let mut written: u64 = 0;
    let hard_cap = expected_size.map(|s| s + 8 * 1024 * 1024).unwrap_or(512 * 1024 * 1024);
    loop {
        let n = reader.read(&mut buf).map_err(|e| format!("baca {url}: {e}"))?;
        if n == 0 {
            break;
        }
        written += n as u64;
        if written > hard_cap {
            return Err(format!("berkas {url} melebihi ukuran yang diharapkan"));
        }
        hasher.update(&buf[..n]);
        file.write_all(&buf[..n]).map_err(|e| format!("tulis {}: {e}", part.display()))?;
    }
    file.flush().map_err(|e| e.to_string())?;
    drop(file);
    if let Some(want) = expected_size {
        if written != want {
            return Err(format!("ukuran tidak cocok untuk {url}: dapat {written}, harus {want}"));
        }
    }
    if let Some(want) = want_sha1 {
        let got = format!("{:x}", hasher.finalize());
        if got != want {
            return Err(format!("sha1 tidak cocok untuk {url}: dapat {got}, harus {want}"));
        }
    }
    Ok(written)
}

#[derive(Clone, Copy, Debug, Default, PartialEq, Eq)]
pub struct FetchStats {
    pub downloaded: usize,
    pub skipped: usize,
    pub failed: usize,
    pub bytes: u64,
}

/// Jalankan semua tugas dengan `threads` pekerja. Tugas yang gagal dicatat; pemanggil mendapat
/// galat pertama setelah semua pekerja selesai supaya berkas lain tetap terpasang untuk dilanjutkan.
pub fn fetch_all(agent: &ureq::Agent, tasks: &[Task], threads: usize, progress: &Progress) -> Result<FetchStats, String> {
    if tasks.is_empty() {
        return Ok(FetchStats::default());
    }
    let workers = threads.clamp(1, 32).min(tasks.len());
    let next = AtomicUsize::new(0);
    let stats = Mutex::new(FetchStats::default());
    let first_error: Mutex<Option<String>> = Mutex::new(None);
    std::thread::scope(|scope| {
        for _ in 0..workers {
            scope.spawn(|| loop {
                let i = next.fetch_add(1, Ordering::Relaxed);
                if i >= tasks.len() {
                    break;
                }
                match fetch_one(agent, &tasks[i]) {
                    Ok(bytes) => {
                        let mut s = stats.lock().unwrap_or_else(|e| e.into_inner());
                        if bytes == 0 {
                            s.skipped += 1;
                            progress.skipped.fetch_add(1, Ordering::Relaxed);
                        } else {
                            s.downloaded += 1;
                            s.bytes += bytes;
                            progress.bytes.fetch_add(bytes, Ordering::Relaxed);
                        }
                    }
                    Err(e) => {
                        let mut s = stats.lock().unwrap_or_else(|e| e.into_inner());
                        s.failed += 1;
                        progress.failed.fetch_add(1, Ordering::Relaxed);
                        let mut fe = first_error.lock().unwrap_or_else(|e| e.into_inner());
                        if fe.is_none() {
                            *fe = Some(e);
                        }
                    }
                }
                progress.done.fetch_add(1, Ordering::Relaxed);
            });
        }
    });
    let s = *stats.lock().unwrap_or_else(|e| e.into_inner());
    if s.failed > 0 {
        let msg = first_error.lock().unwrap_or_else(|e| e.into_inner()).clone().unwrap_or_else(|| "unduhan gagal".into());
        return Err(format!("{} berkas gagal diunduh; galat pertama: {msg}", s.failed));
    }
    Ok(s)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn mirror_memeta_dan_libraries() {
        let a = candidate_urls("https://piston-meta.mojang.com/v1/packages/x/1.21.json");
        assert_eq!(a[0], "https://piston-meta.mojang.com/v1/packages/x/1.21.json");
        assert_eq!(a[1], "https://bmclapi2.bangbang93.com/v1/packages/x/1.21.json");
        let b = candidate_urls("https://libraries.minecraft.net/com/x/a.jar");
        assert_eq!(b[1], "https://bmclapi2.bangbang93.com/libraries/com/x/a.jar");
        let c = candidate_urls("https://resources.download.minecraft.net/ab/abcd");
        assert_eq!(c[1], "https://bmclapi2.bangbang93.com/assets/ab/abcd");
        assert_eq!(candidate_urls("https://contoh.id/a.jar").len(), 1);
    }

    #[test]
    fn sha1_benar() {
        assert_eq!(sha1_bytes(b"abc"), "a9993e364706816aba3e25717850c26c9cd0d89d");
    }

    #[test]
    fn berkas_lama_cocok_dilewati() {
        let dir = std::env::temp_dir().join(format!("alzawy-dl-test-{}", std::process::id()));
        let _ = fs::remove_dir_all(&dir);
        fs::create_dir_all(&dir).unwrap();
        let dest = dir.join("a.bin");
        fs::write(&dest, b"halo").unwrap();
        let task = Task { url: "http://127.0.0.1:1/tidak-dipakai".into(), sha1: None, size: Some(4), dest: dest.clone() };
        let agent = new_agent();
        let p = Progress::new();
        p.start_phase("files", 1);
        let st = fetch_all(&agent, &[task], 2, &p).unwrap();
        assert_eq!(st.skipped, 1);
        assert_eq!(st.downloaded, 0);
        assert_eq!(snapshot(&p), "1|1|0|1|0|files");
        let _ = fs::remove_dir_all(&dir);
    }
}

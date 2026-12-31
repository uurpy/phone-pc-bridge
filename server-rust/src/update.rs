use base64::{engine::general_purpose::STANDARD, Engine};
use ring::{digest, signature};
use std::{
    ffi::c_void,
    fs,
    io::Write,
    ptr::{null, null_mut},
    sync::Mutex,
    time::{Duration, Instant},
};
use windows_sys::{core::w, Win32::Networking::WinHttp::*};

type Result<T> = std::result::Result<T, Box<dyn std::error::Error>>;
const CURRENT: &str = env!("CARGO_PKG_VERSION");
const KEY: &[u8] = include_bytes!("../../android/app/src/main/res/raw/update_key.der");
const BASE: &str = "/uurpy/phone-pc-bridge/releases/";
struct Handle(*mut c_void);
impl Handle {
    fn new(p: *mut c_void) -> Result<Self> {
        if p.is_null() {
            return Err(std::io::Error::last_os_error().into());
        }
        Ok(Self(p))
    }
}
impl Drop for Handle {
    fn drop(&mut self) {
        unsafe {
            WinHttpCloseHandle(self.0);
        }
    }
}

fn download(path: &str, limit: usize) -> Result<Vec<u8>> {
    let url: Vec<u16> = format!("{BASE}{path}").encode_utf16().chain([0]).collect();
    unsafe {
        let session = Handle::new(WinHttpOpen(
            w!("PhonePCBridge"),
            WINHTTP_ACCESS_TYPE_AUTOMATIC_PROXY,
            null(),
            null(),
            0,
        ))?;
        WinHttpSetTimeouts(session.0, 8000, 8000, 8000, 15000);
        let conn = Handle::new(WinHttpConnect(session.0, w!("github.com"), 443, 0))?;
        let req = Handle::new(WinHttpOpenRequest(
            conn.0,
            w!("GET"),
            url.as_ptr(),
            null(),
            null(),
            null(),
            WINHTTP_FLAG_SECURE,
        ))?;
        let mut status = 0u32;
        let mut len = 4u32;
        if WinHttpSendRequest(req.0, null(), 0, null(), 0, 0, 0) == 0
            || WinHttpReceiveResponse(req.0, null_mut()) == 0
            || WinHttpQueryHeaders(
                req.0,
                WINHTTP_QUERY_STATUS_CODE | WINHTTP_QUERY_FLAG_NUMBER,
                null(),
                (&mut status as *mut u32).cast(),
                &mut len,
                null_mut(),
            ) == 0
            || status != 200
        {
            return Err("Download failed".into());
        }
        let mut out = Vec::new();
        let mut buf = [0u8; 16384];
        loop {
            let mut n = 0;
            if WinHttpReadData(req.0, buf.as_mut_ptr().cast(), buf.len() as u32, &mut n) == 0
                || out.len() + n as usize > limit
            {
                return Err("Download interrupted".into());
            }
            if n == 0 {
                return Ok(out);
            }
            out.extend_from_slice(&buf[..n as usize]);
        }
    }
}

fn version(s: &str) -> Result<[u32; 3]> {
    let mut parts = s.split('.');
    let mut nums = [0; 3];
    for n in &mut nums {
        let part = parts.next().ok_or("Missing version")?;
        if part.len() > 5 || !part.bytes().all(|b| b.is_ascii_digit()) {
            return Err("Invalid version".into());
        }
        *n = part.parse()?;
    }
    if parts.next().is_some() {
        return Err("Invalid version".into());
    }
    Ok(nums)
}

#[derive(Clone)]
struct Release {
    tag: String,
    number: String,
    hash: String,
}
fn parse(bytes: &[u8]) -> Result<Release> {
    let env: serde_json::Value = serde_json::from_slice(bytes)?;
    let payload = STANDARD.decode(env["payload"].as_str().ok_or("No data")?)?;
    let sig = STANDARD.decode(env["signature"].as_str().ok_or("No signature")?)?;
    // P-256 SubjectPublicKeyInfo ends with the 65-byte uncompressed public point.
    signature::UnparsedPublicKey::new(&signature::ECDSA_P256_SHA256_ASN1, &KEY[KEY.len() - 65..])
        .verify(&payload, &sig)
        .map_err(|_| "Invalid signature")?;
    let info: serde_json::Value = serde_json::from_slice(&payload)?;
    let tag = info["tag"].as_str().ok_or("No tag")?.to_owned();
    let number = info["exe"]["version"]
        .as_str()
        .ok_or("No version")?
        .to_owned();
    let hash = info["exe"]["sha256"]
        .as_str()
        .ok_or("No digest")?
        .to_owned();
    version(&tag)?;
    version(&number)?;
    if hash.len() != 64 || !hash.bytes().all(|b| b.is_ascii_hexdigit()) {
        return Err("Invalid digest".into());
    }
    Ok(Release { tag, number, hash })
}
fn latest() -> Result<Release> {
    parse(&download("latest/download/updates.json", 16384)?)
}
fn verified_bytes(r: &Release) -> Result<Vec<u8>> {
    let bytes = download(
        &format!("download/v{}/phone-pc-bridge.exe", r.tag),
        32 * 1024 * 1024,
    )?;
    let sum: String = digest::digest(&digest::SHA256, &bytes)
        .as_ref()
        .iter()
        .map(|b| format!("{b:02x}"))
        .collect();
    if sum != r.hash {
        return Err("Digest mismatch".into());
    }
    Ok(bytes)
}

fn install(r: &Release) -> Result<()> {
    if version(&r.number)? <= version(CURRENT)? {
        return Err("Not an upgrade".into());
    }
    let bytes = verified_bytes(r)?;
    let exe = std::env::current_exe()?;
    let temp = exe.with_extension(format!("{}.part", std::process::id()));
    let backup = exe.with_extension(format!("{}.previous", CURRENT));
    if backup.try_exists()? {
        return Err("Backup exists".into());
    }
    let mut file = fs::File::create_new(&temp)?;
    let result = (|| -> Result<()> {
        file.write_all(&bytes)?;
        file.sync_all()?;
        drop(file);
        fs::rename(&exe, &backup)?;
        if let Err(e) = fs::rename(&temp, &exe) {
            fs::rename(&backup, &exe)?;
            return Err(e.into());
        }
        if let Err(e) = std::process::Command::new(&exe)
            .args(std::env::args_os().skip(1))
            .env("BRIDGE_UPDATE_PARENT", std::process::id().to_string())
            .spawn()
        {
            fs::rename(&exe, &temp)?;
            fs::rename(&backup, &exe)?;
            return Err(e.into());
        }
        Ok(())
    })();
    if result.is_err() {
        let _ = fs::remove_file(temp);
    }
    result
}

pub fn wait_previous() {
    use windows_sys::Win32::{
        Foundation::CloseHandle,
        System::Threading::{OpenProcess, WaitForSingleObject, PROCESS_SYNCHRONIZE},
    };
    if let Some(pid) = std::env::var("BRIDGE_UPDATE_PARENT")
        .ok()
        .and_then(|v| v.parse().ok())
    {
        std::env::remove_var("BRIDGE_UPDATE_PARENT");
        unsafe {
            let handle = OpenProcess(PROCESS_SYNCHRONIZE, 0, pid);
            if !handle.is_null() {
                WaitForSingleObject(handle, 15000);
                CloseHandle(handle);
            }
        }
    }
}

#[derive(Default)]
struct State {
    checked: Option<Instant>,
    busy: bool,
    ready: Option<Release>,
    label: String,
    notify: bool,
    exit: bool,
}
static STATE: std::sync::LazyLock<Mutex<State>> =
    std::sync::LazyLock::new(|| Mutex::new(State::default()));
pub fn start(manual: bool) {
    let mut s = STATE.lock().unwrap();
    if s.busy
        || s.exit
        || (!manual
            && s.checked
                .is_some_and(|t| t.elapsed() < Duration::from_secs(21600)))
    {
        return;
    }
    let install_now = manual.then(|| s.ready.clone()).flatten();
    s.busy = true;
    s.checked = Some(Instant::now());
    s.label = if install_now.is_some() {
        "İndiriliyor…"
    } else {
        "Kontrol ediliyor…"
    }
    .into();
    std::thread::spawn(move || {
        if let Some(release) = install_now {
            let ok = install(&release).is_ok();
            let mut s = STATE.lock().unwrap();
            s.exit = ok;
            s.busy = false;
            s.label = if ok {
                "Yeniden başlatılıyor…"
            } else {
                "Hata · Tekrar güncelle"
            }
            .into();
            return;
        }
        let found = latest();
        let mut s = STATE.lock().unwrap();
        s.busy = false;
        match found {
            Ok(r) if version(&r.number).unwrap() > version(CURRENT).unwrap() => {
                s.notify = s.ready.as_ref().is_none_or(|old| old.number != r.number);
                s.label = format!("Güncelle · {}", r.number);
                s.ready = Some(r);
            }
            Ok(_) => {
                s.ready = None;
                s.label = if manual {
                    format!("Güncel · {CURRENT}")
                } else {
                    format!("Güncelleme ara · {CURRENT}")
                };
            }
            Err(_) => {
                // Retry in 15 minutes if Windows started before the network.
                s.checked = Instant::now().checked_sub(Duration::from_secs(21600 - 900));
                s.label = if let Some(r) = &s.ready {
                    format!("Güncelle · {}", r.number)
                } else if manual {
                    "Hata · Tekrar kontrol et".into()
                } else {
                    format!("Güncelleme ara · {CURRENT}")
                }
            }
        }
    });
}
pub fn status() -> (String, bool, bool) {
    let mut s = STATE.lock().unwrap();
    (s.label.clone(), std::mem::take(&mut s.notify), s.exit)
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn releases() {
        assert!(version("1.10.0").unwrap() > version("1.9.9").unwrap());
        assert!(version("1.0.1/other").is_err());
        assert!(parse(br#"{"payload":"YWJj","signature":"YWJj"}"#).is_err());
    }
    #[test]
    #[ignore = "requires signed local release"]
    fn signed_manifest() -> Result<()> {
        let dir = std::path::PathBuf::from(std::env::var("BRIDGE_TEST_RELEASE")?);
        let r = parse(&fs::read(dir.join("updates.json"))?)?;
        assert_eq!(r.number, CURRENT);
        let bytes = fs::read(dir.join("phone-pc-bridge.exe"))?;
        let hash: String = digest::digest(&digest::SHA256, &bytes)
            .as_ref()
            .iter()
            .map(|b| format!("{b:02x}"))
            .collect();
        assert_eq!(hash, r.hash);
        Ok(())
    }
}

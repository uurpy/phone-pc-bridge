use base64::{engine::general_purpose::URL_SAFE_NO_PAD as B64, Engine};
use ring::{
    digest::{digest, SHA256},
    rand::{SecureRandom, SystemRandom},
};
use rustls::{
    pki_types::{CertificateDer, PrivatePkcs8KeyDer},
    ServerConfig,
};
use serde_json::{json, Value};
use std::{
    fs, io,
    path::PathBuf,
    ptr::{null, null_mut},
    sync::{Arc, Mutex},
    time::{Duration, Instant},
};
use subtle::ConstantTimeEq;
use windows_sys::Win32::{
    Foundation::LocalFree,
    Security::Cryptography::{
        CryptProtectData, CryptUnprotectData, CRYPTPROTECT_UI_FORBIDDEN, CRYPT_INTEGER_BLOB,
    },
};

type Result<T> = std::result::Result<T, Box<dyn std::error::Error>>;
fn random() -> Result<String> {
    let mut bytes = [0; 32];
    SystemRandom::new()
        .fill(&mut bytes)
        .map_err(|_| "randomness unavailable")?;
    Ok(B64.encode(bytes))
}
fn hash(bytes: &[u8]) -> String {
    B64.encode(digest(&SHA256, bytes).as_ref())
}

// DPAPI binds the identity and device list to the current Windows user.
fn protect(bytes: &[u8], encrypt: bool) -> Result<Vec<u8>> {
    let input = CRYPT_INTEGER_BLOB {
        cbData: bytes.len().try_into()?,
        pbData: bytes.as_ptr() as *mut u8,
    };
    let mut out = CRYPT_INTEGER_BLOB {
        cbData: 0,
        pbData: null_mut(),
    };
    unsafe {
        let ok = if encrypt {
            CryptProtectData(
                &input,
                null(),
                null(),
                null(),
                null(),
                CRYPTPROTECT_UI_FORBIDDEN,
                &mut out,
            )
        } else {
            CryptUnprotectData(
                &input,
                null_mut(),
                null(),
                null(),
                null(),
                CRYPTPROTECT_UI_FORBIDDEN,
                &mut out,
            )
        };
        if ok == 0 {
            return Err(io::Error::last_os_error().into());
        }
        let data = std::slice::from_raw_parts(out.pbData, out.cbData as usize).to_vec();
        LocalFree(out.pbData.cast());
        Ok(data)
    }
}

struct Devices {
    file: PathBuf,
    identity: Value,
    invite: Option<(String, Instant)>,
}
impl Devices {
    fn save(&self) -> Result<()> {
        let temp = self.file.with_extension(random()?);
        fs::write(&temp, protect(&serde_json::to_vec(&self.identity)?, true)?)?;
        fs::rename(temp, &self.file)?;
        Ok(())
    }
    fn update(&mut self, devices: Value) -> Result<()> {
        let old = self.identity["devices"].take();
        self.identity["devices"] = devices;
        if let Err(err) = self.save() {
            self.identity["devices"] = old;
            return Err(err);
        }
        self.invite = None;
        Ok(())
    }
    fn invite(&self) -> Option<&str> {
        self.invite
            .as_ref()
            .filter(|(_, at)| at.elapsed() < Duration::from_secs(120))
            .map(|(s, _)| s.as_str())
    }
}

pub struct Security {
    pub tls: Arc<ServerConfig>,
    _instance: Option<fs::File>,
    pin: String,
    state: Mutex<Devices>,
}
impl Security {
    pub fn load() -> Result<Self> {
        let dir = PathBuf::from(std::env::var_os("LOCALAPPDATA").ok_or("no user directory")?)
            .join("PhonePCBridge");
        fs::create_dir_all(&dir)?;
        let lock = fs::OpenOptions::new()
            .read(true)
            .write(true)
            .create(true)
            .truncate(false)
            .open(dir.join("server.lock"))?;
        lock.try_lock()?;
        let mut app = Self::open(dir.join("identity.dat"))?;
        app._instance = Some(lock);
        Ok(app)
    }
    fn open(file: PathBuf) -> Result<Self> {
        let fresh = !file.try_exists()?;
        let identity: Value = if fresh {
            let pair = rcgen::generate_simple_self_signed(vec!["bridge.invalid".into()])?;
            json!({"cert":B64.encode(pair.cert.der()),"key":B64.encode(pair.signing_key.serialize_der()),"devices":[]})
        } else {
            serde_json::from_slice(&protect(&fs::read(&file)?, false)?)?
        };
        let cert = B64.decode(identity["cert"].as_str().ok_or("missing cert")?)?;
        let key = B64.decode(identity["key"].as_str().ok_or("missing key")?)?;
        let pin = hash(&cert);
        let tls =
            ServerConfig::builder_with_provider(Arc::new(rustls::crypto::ring::default_provider()))
                .with_safe_default_protocol_versions()?
                .with_no_client_auth()
                .with_single_cert(
                    vec![CertificateDer::from(cert)],
                    PrivatePkcs8KeyDer::from(key).into(),
                )?;
        let empty = identity["devices"]
            .as_array()
            .ok_or("missing device list")?
            .is_empty();
        let devices = Devices {
            file,
            identity,
            invite: None,
        };
        if fresh {
            devices.save()?;
        }
        let security = Self {
            _instance: None,
            tls: Arc::new(tls),
            pin,
            state: Mutex::new(devices),
        };
        if empty {
            security.renew()?;
        }
        Ok(security)
    }
    pub fn renew(&self) -> Result<()> {
        self.state.lock().unwrap().invite = Some((random()?, Instant::now()));
        Ok(())
    }
    pub fn cancel(&self) {
        self.state.lock().unwrap().invite = None;
    }
    pub fn revoke(&self) -> Result<()> {
        self.state.lock().unwrap().update(json!([]))?;
        self.renew()
    }
    pub fn payload(&self, ip: &str, port: u16) -> String {
        self.state
            .lock()
            .unwrap()
            .invite()
            .map(|secret| {
                format!(
                    "phonepcbridge://pair?host={ip}&port={port}&pin={}&code={secret}",
                    self.pin
                )
            })
            .unwrap_or_default()
    }
    pub fn enroll(&self, code: &str) -> Option<String> {
        let mut state = self.state.lock().ok()?;
        if !bool::from(state.invite()?.as_bytes().ct_eq(code.as_bytes())) {
            return None;
        }
        let token = random().ok()?;
        let mut devices = state.identity["devices"].clone();
        let list = devices.as_array_mut()?;
        if list.len() >= 64 {
            return None;
        }
        list.push(json!(hash(token.as_bytes())));
        state.update(devices).ok()?;
        Some(token)
    }
    pub fn authorized(&self, header: Option<&str>) -> bool {
        let Some(token) = header.and_then(|s| s.strip_prefix("Bearer ")) else {
            return false;
        };
        if token.len() != 43 {
            return false;
        }
        let value = hash(token.as_bytes());
        let Ok(state) = self.state.lock() else {
            return false;
        };
        state.identity["devices"].as_array().is_some_and(|devices| {
            devices.iter().any(|key| {
                key.as_str()
                    .is_some_and(|s| bool::from(s.as_bytes().ct_eq(value.as_bytes())))
            })
        })
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn enrollment_lifecycle() -> Result<()> {
        let file = std::env::temp_dir().join(random()?);
        let s = Security::open(file.clone())?;
        assert!(!s.authorized(None));
        assert!(!s.authorized(Some("Bearer ")));
        let code = s
            .payload("127.0.0.1", 8765)
            .split("code=")
            .last()
            .unwrap()
            .to_owned();
        assert!(s.enroll("invalid").is_none());
        let header = format!("Bearer {}", s.enroll(&code).unwrap());
        assert!(s.enroll(&code).is_none());
        assert!(s.authorized(Some(&header)));
        let second = Security::open(file.clone())?;
        assert_eq!(s.pin, second.pin);
        assert!(second.authorized(Some(&header)));
        second.revoke()?;
        assert!(!second.authorized(Some(&header)));
        second.state.lock().unwrap().invite =
            Some((code.clone(), Instant::now() - Duration::from_secs(121)));
        assert!(second.enroll(&code).is_none());
        assert!(!Security::open(file.clone())?.authorized(Some(&header)));
        fs::remove_file(file)?;
        Ok(())
    }

    #[test]
    #[ignore = "requires JDK 17"]
    fn android_tls_interop() -> Result<()> {
        use std::{
            io::Write,
            net::TcpListener,
            process::{Command, Stdio},
            sync::atomic::{AtomicBool, Ordering},
            thread,
        };
        let dir = std::env::temp_dir().join(random()?);
        fs::create_dir(&dir)?;
        let root = PathBuf::from(env!("CARGO_MANIFEST_DIR"));
        assert!(Command::new("javac")
            .arg("-d")
            .arg(&dir)
            .arg(root.join("../android/app/src/main/java/com/ugur/phonepclauncher/SecurePc.java"))
            .arg(root.join("tests/SecurePcCheck.java"))
            .status()?
            .success());
        let auth = Arc::new(Security::open(dir.join("identity.dat"))?);
        let listener = TcpListener::bind("127.0.0.1:0")?;
        let qr = auth.payload("127.0.0.1", listener.local_addr()?.port());
        listener.set_nonblocking(true)?;
        let mut child = Command::new("java")
            .arg("-cp")
            .arg(&dir)
            .arg("com.ugur.phonepclauncher.SecurePcCheck")
            .stdin(Stdio::piped())
            .spawn()?;
        writeln!(child.stdin.take().unwrap(), "{qr}")?;
        let stop = AtomicBool::new(false);
        let result = thread::scope(|scope| {
            scope.spawn(|| {
                while !stop.load(Ordering::Relaxed) {
                    if let Ok((socket, _)) = listener.accept() {
                        socket.set_nonblocking(false).unwrap();
                        let auth = auth.clone();
                        scope.spawn(move || crate::handle_connection(socket, &auth));
                    } else {
                        thread::sleep(Duration::from_millis(5));
                    }
                }
            });
            let result = child.wait();
            stop.store(true, Ordering::Relaxed);
            result
        });
        fs::remove_dir_all(dir)?;
        assert!(result?.success());
        Ok(())
    }
}

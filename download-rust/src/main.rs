use std::env;
use std::fs;
use std::io::{Read, Write};
use std::net::{TcpListener, TcpStream};
use std::path::PathBuf;
use std::thread;

fn apk_path() -> PathBuf {
    if let Ok(p) = env::var("PHONE_PC_APK") {
        return PathBuf::from(p);
    }
    let base = env::current_exe()
        .ok()
        .and_then(|p| p.parent().map(|p| p.to_path_buf()))
        .unwrap_or_else(|| PathBuf::from("."));
    let sibling = base.join("phone-pc-bridge.apk");
    if sibling.exists() {
        return sibling;
    }
    let cwd = env::current_dir().unwrap_or_else(|_| PathBuf::from("."));
    let cand = cwd.join("android/app/build/outputs/apk/debug/app-debug.apk");
    if cand.exists() {
        return cand;
    }
    sibling
}

fn pc_exe_path() -> PathBuf {
    if let Ok(p) = env::var("PHONE_PC_EXE") {
        return PathBuf::from(p);
    }
    let base = env::current_exe()
        .ok()
        .and_then(|p| p.parent().map(|p| p.to_path_buf()))
        .unwrap_or_else(|| PathBuf::from("."));
    let sibling = base.join("phone-pc-bridge.exe");
    if sibling.exists() {
        return sibling;
    }
    let cwd = env::current_dir().unwrap_or_else(|_| PathBuf::from("."));
    let cand = cwd.join("server/phone-pc-bridge-rust.exe");
    if cand.exists() {
        return cand;
    }
    sibling
}

fn format_size(bytes: u64, exists: bool, missing_label: &str) -> String {
    if !exists {
        missing_label.to_string()
    } else if bytes >= 1024 * 1024 {
        format!("{:.1} MB", bytes as f64 / (1024.0 * 1024.0))
    } else {
        format!("{} KB", (bytes as f64 / 1024.0).round() as u64)
    }
}

fn html(apk_size: u64, apk_exists: bool, exe_size: u64, exe_exists: bool) -> String {
    let apk_meta = format_size(apk_size, apk_exists, "APK yok");
    let exe_meta = format_size(exe_size, exe_exists, "EXE yok");
    format!(
        r#"<!doctype html>
<html lang="tr">
<head>
  <meta charset="utf-8">
  <meta name="viewport" content="width=device-width, initial-scale=1">
  <title>Phone PC Bridge — İndir</title>
  <style>
    :root {{ color-scheme: dark; --ink:#f4efe9; --muted:#a89e94; --panel:#1a1715; --line:#332c27; --gold:#d9825b; --mint:#67c49b; }}
    * {{ box-sizing: border-box; }}
    body {{ margin:0; min-height:100vh; display:grid; place-items:center; padding:24px; background:radial-gradient(circle at 82% 12%, rgba(217,130,91,.14), transparent 28rem), #0c0b0a; color:var(--ink); font-family:Inter,"Segoe UI",sans-serif; }}
    main {{ width:min(480px,100%); border:1px solid var(--line); border-radius:24px; background:rgba(26,23,21,.96); padding:28px; box-shadow:0 24px 70px rgba(0,0,0,.42); }}
    .mark {{ width:64px; height:64px; display:grid; place-items:center; border-radius:18px; background:var(--gold); color:#1b2024; font-size:28px; font-weight:900; letter-spacing:-.06em; }}
    h1 {{ margin:20px 0 8px; font-size:clamp(28px,8vw,40px); line-height:1; letter-spacing:-.04em; }}
    p {{ color:var(--muted); line-height:1.55; margin:12px 0; }}
    .download {{ display:flex; align-items:center; justify-content:space-between; gap:16px; margin-top:14px; min-height:64px; border-radius:14px; border:1px solid #7c4b36; background:var(--gold); color:#16100d; padding:14px 18px; text-decoration:none; font-weight:800; }}
    .download:hover {{ background:#e39572; }}
    .download.pc {{ background:#222826; border-color:#3a5248; color:var(--ink); }}
    .download.pc:hover {{ background:#2a3330; }}
    .sub {{ display:block; font-size:12px; font-weight:500; opacity:.82; margin-top:2px; }}
    .arrow {{ font-size:24px; }}
    .meta {{ display:flex; justify-content:space-between; border-top:1px solid var(--line); margin-top:22px; padding-top:16px; font-size:13px; color:var(--muted); }}
  </style>
</head>
<body>
  <main>
    <div class="mark">PC</div>
    <h1>Phone PC Bridge</h1>
    <p>Bilgisayar ve telefon arasında doğrudan yerel ağ köprüsü. Önce bilgisayara sunucuyu indirip çalıştır, ardından telefona APK kurup QR kod veya ağ keşfi ile bağlan.</p>
    <a class="download pc" href="/phone-pc-bridge.exe" download="phone-pc-bridge.exe">
      <span>1. Bilgisayar için indir (Windows)<span class="sub">phone-pc-bridge.exe • {exe_meta}</span></span>
      <span class="arrow" aria-hidden="true">→</span>
    </a>
    <a class="download" href="/phone-pc-bridge.apk" download="phone-pc-bridge.apk">
      <span>2. Telefon için indir (Android)<span class="sub">phone-pc-bridge.apk • {apk_meta}</span></span>
      <span class="arrow" aria-hidden="true">→</span>
    </a>
    <div class="meta">
      <span>Windows 10/11 + Android 8.0+</span>
      <span>QR &amp; Yerel Ağ</span>
    </div>
  </main>
</body>
</html>"#
    )
}

fn respond(
    mut stream: TcpStream,
    status: u16,
    content_type: &str,
    body: &[u8],
    head_only: bool,
    extra_headers: &str,
) {
    let reason = match status {
        200 => "OK",
        404 => "Not Found",
        405 => "Method Not Allowed",
        _ => "OK",
    };
    let header = format!(
        "HTTP/1.1 {status} {reason}\r\nContent-Type: {content_type}\r\nContent-Length: {}\r\nCache-Control: no-store\r\nConnection: close\r\n{extra_headers}\r\n",
        body.len()
    );
    let _ = stream.write_all(header.as_bytes());
    if !head_only {
        let _ = stream.write_all(body);
    }
    let _ = stream.flush();
}

fn handle(mut stream: TcpStream, apk: &PathBuf, pc_exe: &PathBuf) {
    let mut buf = [0u8; 4096];
    let n = match stream.read(&mut buf) {
        Ok(0) | Err(_) => return,
        Ok(n) => n,
    };
    let req = String::from_utf8_lossy(&buf[..n]);
    let mut parts = req.lines().next().unwrap_or("").split_whitespace();
    let method = parts.next().unwrap_or("");
    let path = parts.next().unwrap_or("/");
    let head_only = method == "HEAD";
    if method != "GET" && method != "HEAD" {
        respond(stream, 405, "text/plain; charset=utf-8", b"Method Not Allowed", false, "");
        return;
    }
    match path {
        "/" | "/index.html" => {
            let apk_meta = fs::metadata(apk).ok();
            let apk_size = apk_meta.as_ref().map(|m| m.len()).unwrap_or(0);
            let exe_meta = fs::metadata(pc_exe).ok();
            let exe_size = exe_meta.as_ref().map(|m| m.len()).unwrap_or(0);
            let body = html(apk_size, apk_meta.is_some(), exe_size, exe_meta.is_some()).into_bytes();
            respond(stream, 200, "text/html; charset=utf-8", &body, head_only, "");
        }
        "/phone-pc-bridge.apk" | "/app-debug.apk" => match fs::read(apk) {
            Ok(bytes) => {
                let extra = "Content-Disposition: attachment; filename=\"phone-pc-bridge.apk\"\r\n";
                respond(stream, 200, "application/vnd.android.package-archive", &bytes, head_only, extra);
            }
            Err(_) => respond(stream, 404, "text/plain; charset=utf-8", b"APK not found", head_only, ""),
        },
        "/phone-pc-bridge.exe" => match fs::read(pc_exe) {
            Ok(bytes) => {
                let extra = "Content-Disposition: attachment; filename=\"phone-pc-bridge.exe\"\r\n";
                respond(stream, 200, "application/octet-stream", &bytes, head_only, extra);
            }
            Err(_) => respond(stream, 404, "text/plain; charset=utf-8", b"EXE not found", head_only, ""),
        },
        "/health" => respond(stream, 200, "text/plain; charset=utf-8", b"ok", head_only, ""),
        _ => respond(stream, 404, "text/plain; charset=utf-8", b"Not Found", head_only, ""),
    }
}

fn main() {
    let port = env::var("PORT").unwrap_or_else(|_| "8088".to_string());
    let addr = format!("0.0.0.0:{port}");
    let apk = apk_path();
    let pc_exe = pc_exe_path();
    let listener = TcpListener::bind(&addr).expect("bind failed");
    println!(
        "phone-pc-bridge-download listening on http://{addr} (apk={}, exe={})",
        apk.display(),
        pc_exe.display()
    );
    for stream in listener.incoming().flatten() {
        let apk = apk.clone();
        let pc_exe = pc_exe.clone();
        thread::spawn(move || handle(stream, &apk, &pc_exe));
    }
}

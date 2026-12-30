// OBS WebSocket v5 minimal client (stdlib + base64 + serde_json).
use base64::{engine::general_purpose::STANDARD as B64, Engine as _};
use serde_json::{json, Value};
use std::env;
use std::fs;
use std::io::{Read, Write};
use std::net::{TcpStream, ToSocketAddrs};
use std::path::PathBuf;
use std::time::{Duration, SystemTime, UNIX_EPOCH};

fn now_nanos() -> u64 {
    SystemTime::now().duration_since(UNIX_EPOCH).unwrap_or_default().as_nanos() as u64
}

// ------------------------------------------------------------- SHA-256 (FIPS 180-4)
const K: [u32; 64] = [
    0x428a2f98, 0x71374491, 0xb5c0fbcf, 0xe9b5dba5, 0x3956c25b, 0x59f111f1, 0x923f82a4, 0xab1c5ed5,
    0xd807aa98, 0x12835b01, 0x243185be, 0x550c7dc3, 0x72be5d74, 0x80deb1fe, 0x9bdc06a7, 0xc19bf174,
    0xe49b69c1, 0xefbe4786, 0x0fc19dc6, 0x240ca1cc, 0x2de92c6f, 0x4a7484aa, 0x5cb0a9dc, 0x76f988da,
    0x983e5152, 0xa831c66d, 0xb00327c8, 0xbf597fc7, 0xc6e00bf3, 0xd5a79147, 0x06ca6351, 0x14292967,
    0x27b70a85, 0x2e1b2138, 0x4d2c6dfc, 0x53380d13, 0x650a7354, 0x766a0abb, 0x81c2c92e, 0x92722c85,
    0xa2bfe8a1, 0xa81a664b, 0xc24b8b70, 0xc76c51a3, 0xd192e819, 0xd6990624, 0xf40e3585, 0x106aa070,
    0x19a4c116, 0x1e376c08, 0x2748774c, 0x34b0bcb5, 0x391c0cb3, 0x4ed8aa4a, 0x5b9cca4f, 0x682e6ff3,
    0x748f82ee, 0x78a5636f, 0x84c87814, 0x8cc70208, 0x90befffa, 0xa4506ceb, 0xbef9a3f7, 0xc67178f2,
];

fn sha256(data: &[u8]) -> [u8; 32] {
    let mut h: [u32; 8] = [
        0x6a09e667, 0xbb67ae85, 0x3c6ef372, 0xa54ff53a, 0x510e527f, 0x9b05688c, 0x1f83d9ab, 0x5be0cd19,
    ];
    let bit_len = (data.len() as u64).wrapping_mul(8);
    let mut msg = data.to_vec();
    msg.push(0x80);
    while msg.len() % 64 != 56 {
        msg.push(0);
    }
    msg.extend_from_slice(&bit_len.to_be_bytes());
    for chunk in msg.chunks_exact(64) {
        let mut w = [0u32; 64];
        for i in 0..16 {
            w[i] = u32::from_be_bytes([chunk[i * 4], chunk[i * 4 + 1], chunk[i * 4 + 2], chunk[i * 4 + 3]]);
        }
        for i in 16..64 {
            let s0 = w[i - 15].rotate_right(7) ^ w[i - 15].rotate_right(18) ^ (w[i - 15] >> 3);
            let s1 = w[i - 2].rotate_right(17) ^ w[i - 2].rotate_right(19) ^ (w[i - 2] >> 10);
            w[i] = w[i - 16].wrapping_add(s0).wrapping_add(w[i - 7]).wrapping_add(s1);
        }
        let [mut a, mut b, mut c, mut d, mut e, mut f, mut g, mut hh] = h;
        for i in 0..64 {
            let s1 = e.rotate_right(6) ^ e.rotate_right(11) ^ e.rotate_right(25);
            let ch = (e & f) ^ ((!e) & g);
            let t1 = hh.wrapping_add(s1).wrapping_add(ch).wrapping_add(K[i]).wrapping_add(w[i]);
            let s0 = a.rotate_right(2) ^ a.rotate_right(13) ^ a.rotate_right(22);
            let maj = (a & b) ^ (a & c) ^ (b & c);
            let t2 = s0.wrapping_add(maj);
            hh = g; g = f; f = e; e = d.wrapping_add(t1);
            d = c; c = b; b = a; a = t1.wrapping_add(t2);
        }
        h[0] = h[0].wrapping_add(a); h[1] = h[1].wrapping_add(b);
        h[2] = h[2].wrapping_add(c); h[3] = h[3].wrapping_add(d);
        h[4] = h[4].wrapping_add(e); h[5] = h[5].wrapping_add(f);
        h[6] = h[6].wrapping_add(g); h[7] = h[7].wrapping_add(hh);
    }
    let mut out = [0u8; 32];
    for i in 0..8 {
        out[i * 4..i * 4 + 4].copy_from_slice(&h[i].to_be_bytes());
    }
    out
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn sha256_vectors() {
        assert_eq!(hex(&sha256(b"")), "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855");
        assert_eq!(hex(&sha256(b"abc")), "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
    }
    fn hex(b: &[u8]) -> String {
        b.iter().map(|v| format!("{:02x}", v)).collect()
    }
}

// ------------------------------------------------------------- WebSocket frames
fn read_exact(sock: &mut TcpStream, len: usize) -> Result<Vec<u8>, String> {
    let mut buf = vec![0u8; len];
    sock.read_exact(&mut buf).map_err(|e| format!("OBS WebSocket closed: {e}"))?;
    Ok(buf)
}

fn ws_send(sock: &mut TcpStream, payload: &[u8]) -> Result<(), String> {
    let mut head = vec![0x81u8];
    let len = payload.len();
    if len < 126 {
        head.push(0x80 | (len as u8));
    } else if len < 65536 {
        head.push(0x80 | 126);
        head.extend_from_slice(&(len as u16).to_be_bytes());
    } else {
        head.push(0x80 | 127);
        head.extend_from_slice(&(len as u64).to_be_bytes());
    }
    let mut key = [0u8; 4];
    let seed = now_nanos();
    for i in 0..4 {
        key[i] = ((seed >> (i * 8)) as u8) ^ (std::process::id() as u8).wrapping_mul(31);
    }
    head.extend_from_slice(&key);
    let masked: Vec<u8> = payload.iter().enumerate().map(|(i, b)| b ^ key[i % 4]).collect();
    sock.write_all(&head).map_err(|e| format!("OBS send failed: {e}"))?;
    sock.write_all(&masked).map_err(|e| format!("OBS send failed: {e}"))?;
    Ok(())
}

fn ws_recv(sock: &mut TcpStream) -> Result<Value, String> {
    let mut text = Vec::new();
    loop {
        let head = read_exact(sock, 2)?;
        let opcode = head[0] & 0x0f;
        let mut len = (head[1] & 0x7f) as usize;
        if len == 126 {
            let ext = read_exact(sock, 2)?;
            len = u16::from_be_bytes([ext[0], ext[1]]) as usize;
        } else if len == 127 {
            let ext = read_exact(sock, 8)?;
            len = u64::from_be_bytes(ext.try_into().unwrap()) as usize;
        }
        if len > 8 * 1024 * 1024 {
            return Err("OBS WebSocket frame too large".into());
        }
        let mask = if head[1] & 0x80 != 0 { Some(read_exact(sock, 4)?) } else { None };
        let mut payload = read_exact(sock, len)?;
        if let Some(m) = mask {
            for (i, b) in payload.iter_mut().enumerate() {
                *b ^= m[i % 4];
            }
        }
        match opcode {
            0x1 | 0x0 => text.extend_from_slice(&payload),
            0x8 => return Err("OBS WebSocket closed".into()),
            0x9 => {
                let pong = [0x8au8, 0x80, 0, 0, 0, 0];
                sock.write_all(&pong).map_err(|e| format!("OBS pong failed: {e}"))?;
                continue;
            }
            0xa => continue,
            _ => continue,
        }
        // Fragmented messages continue until a final frame (bit 7 of first byte).
        if head[0] & 0x80 != 0 {
            return serde_json::from_slice(&text).map_err(|e| format!("OBS invalid JSON: {e}"));
        }
    }
}

fn obs_password() -> String {
    if let Ok(v) = env::var("OBS_WEBSOCKET_PASSWORD") {
        return v;
    }
    let appdata = env::var("APPDATA").unwrap_or_default();
    let path: PathBuf = PathBuf::from(appdata)
        .join("obs-studio")
        .join("plugin_config")
        .join("obs-websocket")
        .join("config.json");
    if let Ok(text) = fs::read_to_string(path) {
        if let Ok(cfg) = serde_json::from_str::<Value>(&text) {
            if cfg.get("auth_required").and_then(Value::as_bool).unwrap_or(false) {
                return cfg.get("server_password").and_then(Value::as_str).unwrap_or("").to_string();
            }
        }
    }
    String::new()
}

fn obs_request(request_type: &str, request_data: Value) -> Result<Value, String> {
    let cfg_path = env::args().nth(1)
        .map(PathBuf::from)
        .or_else(|| env::current_exe().ok().and_then(|e| e.parent().map(|d| d.join("actions.json"))))
        .or_else(|| env::current_dir().ok().map(|d| d.join("actions.json")))
        .unwrap_or_else(|| PathBuf::from("actions.json"));
    let cfg: Value = serde_json::from_str(&fs::read_to_string(cfg_path).unwrap_or_default()).unwrap_or(Value::Null);
    let obs_cfg = cfg.get("obs").unwrap_or(&Value::Null);
    let host = obs_cfg.get("host").and_then(Value::as_str).unwrap_or("127.0.0.1");
    let port = obs_cfg.get("port").and_then(Value::as_u64).unwrap_or(4455) as u16;
    let password = obs_password();

    let mut sock = TcpStream::connect_timeout(
        &format!("{host}:{port}").to_socket_addrs().map_err(|e| e.to_string())?.next().ok_or("OBS address unavailable")?,
        Duration::from_secs(3),
    ).map_err(|e| format!("OBS WebSocket unreachable: {e}"))?;
    sock.set_read_timeout(Some(Duration::from_secs(4))).ok();
    sock.set_write_timeout(Some(Duration::from_secs(4))).ok();
    let key = B64.encode(now_nanos().to_be_bytes());
    let handshake = format!(
        "GET / HTTP/1.1\r\nHost: {host}:{port}\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Key: {key}\r\nSec-WebSocket-Version: 13\r\n\r\n"
    );
    sock.write_all(handshake.as_bytes()).map_err(|e| format!("OBS handshake failed: {e}"))?;
    let mut response = Vec::new();
    let mut byte = [0u8; 1];
    loop {
        sock.read_exact(&mut byte).map_err(|e| format!("OBS handshake failed: {e}"))?;
        response.push(byte[0]);
        if response.ends_with(b"\r\n\r\n") { break; }
        if response.len() > 8192 { return Err("OBS handshake response too large".into()); }
    }
    if !response.starts_with(b"HTTP/1.1 101") {
        return Err("OBS WebSocket upgrade was rejected".into());
    }
    let greeting = ws_recv(&mut sock)?;
    if greeting.get("op").and_then(Value::as_i64) != Some(0) {
        return Err("Unexpected OBS WebSocket greeting".into());
    }
    let mut identify = json!({ "rpcVersion": 1 });
    if let Some(auth) = greeting.get("d").and_then(|d| d.get("authentication")) {
        let salt = auth.get("salt").and_then(Value::as_str).unwrap_or("");
        let challenge = auth.get("challenge").and_then(Value::as_str).unwrap_or("");
        let secret = B64.encode(sha256(format!("{password}{salt}").as_bytes()));
        let response_key = B64.encode(sha256(format!("{secret}{challenge}").as_bytes()));
        identify["authentication"] = json!(response_key);
    }
    let identify_frame = serde_json::to_vec(&json!({ "op": 1, "d": identify })).unwrap();
    ws_send(&mut sock, &identify_frame)?;
    let identified = ws_recv(&mut sock)?;
    if identified.get("op").and_then(Value::as_i64) != Some(2) {
        return Err("OBS WebSocket authentication failed".into());
    }
    let request_id = format!("{}-{}", std::process::id(), now_nanos());
    let req = serde_json::to_vec(&json!({
        "op": 6,
        "d": {
            "requestType": request_type,
            "requestId": request_id,
            "requestData": request_data,
        }
    })).unwrap();
    ws_send(&mut sock, &req)?;
    loop {
        let message = ws_recv(&mut sock)?;
        if message.get("op").and_then(Value::as_i64) != Some(7) { continue; }
        let d = message.get("d").unwrap_or(&Value::Null);
        if d.get("requestId").and_then(Value::as_str) != Some(request_id.as_str()) { continue; }
        let status = d.get("requestStatus").unwrap_or(&Value::Null);
        if status.get("result").and_then(Value::as_bool) != Some(true) {
            return Err(status.get("comment").and_then(Value::as_str).unwrap_or("OBS request failed").to_string());
        }
        return Ok(d.get("responseData").cloned().unwrap_or(Value::Null));
    }
}

pub fn get_scenes() -> (u16, Value) {
    match obs_request("GetSceneList", json!({})) {
        Ok(data) => {
            let scenes: Vec<String> = data.get("scenes")
                .and_then(Value::as_array)
                .map(|arr| arr.iter().filter_map(|s| s.get("sceneName").and_then(Value::as_str).map(String::from)).collect())
                .unwrap_or_default();
            (200, json!({
                "available": true,
                "currentProgramSceneName": data.get("currentProgramSceneName").and_then(Value::as_str).unwrap_or(""),
                "scenes": scenes,
            }))
        }
        Err(error) => (503, json!({ "available": false, "error": error, "scenes": [] })),
    }
}

pub fn set_scene(scene_name: &str) -> (u16, Value) {
    if scene_name.is_empty() || scene_name.len() > 128 {
        return (400, json!({ "error": "invalid scene name" }));
    }
    match obs_request("SetCurrentProgramScene", json!({ "sceneName": scene_name })) {
        Ok(_) => (200, json!({ "status": "scene changed", "scene": scene_name })),
        Err(error) => (503, json!({ "error": error })),
    }
}

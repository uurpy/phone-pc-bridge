#![windows_subsystem = "windows"]

// Phone PC Bridge - Rust sunucusu (doğrudan PC <-> Telefon köprüsü)
// Telefon uygulaması bu sunucuya aynı ağdan (UDP keşif veya QR eşleşmesi) doğrudan bağlanır.
//
// Uçlar: GET /health, GET /status, GET /pair, GET /pair/info,
// GET|PUT /volume, POST /launch/<action>,
// POST /mouse/move|click|scroll, POST /keyboard/key, POST /keyboard/text
// UDP keşif: PHONE_PC_BRIDGE_DISCOVER -> JSON yanıt (bkz. discovery_loop)
// OBS uçları (/obs/scenes, /obs/scene/<ad>) obs.rs üzerinden WebSocket v5 ile konuşur.

mod obs;
mod steam;
mod ui;

use serde_json::{json, Value};
use std::collections::HashSet;
use std::collections::hash_map::DefaultHasher;
use std::ffi::c_void;
use std::io::{BufRead, BufReader, Read, Write};
use std::net::{IpAddr, TcpListener, TcpStream, UdpSocket};
use std::path::{Path, PathBuf};
use std::os::windows::ffi::OsStrExt;
use std::os::windows::process::CommandExt;
use std::hash::{Hash, Hasher};
use std::process::{Command, Stdio};

const CREATE_NO_WINDOW: u32 = 0x08000000;

fn silent_command<S: AsRef<std::ffi::OsStr>>(program: S) -> Command {
    let mut cmd = Command::new(program);
    cmd.creation_flags(CREATE_NO_WINDOW);
    cmd
}
use std::sync::{mpsc, Mutex, OnceLock};
use std::time::{Duration, SystemTime, UNIX_EPOCH};
use windows::core::HSTRING;
use windows::Media::Control::GlobalSystemMediaTransportControlsSessionManager;
use windows::Win32::System::WinRT::{RoInitialize, RO_INIT_MULTITHREADED};

const DEFAULT_SERVER_PORT: u16 = 8765;
const DISCOVERY_MESSAGE: &str = "PHONE_PC_BRIDGE_DISCOVER";
const TOKEN_ENV: &str = "PHONE_PC_BRIDGE_TOKEN";
const LEGACY_TOKEN_ENV: &str = "PHONE_PC_LAUNCHER_TOKEN";
const BEARER_PREFIX: &str = "Bearer ";

// ---------------------------------------------------------------- Win32 FFI

#[repr(C)]
struct Point {
    x: i32,
    y: i32,
}

#[repr(C)]
#[derive(Clone, Copy)]
struct FileTime {
    low: u32,
    high: u32,
}

#[repr(C)]
struct MemoryStatusEx {
    dw_length: u32,
    memory_load: u32,
    total_phys: u64,
    avail_phys: u64,
    total_page_file: u64,
    avail_page_file: u64,
    total_virtual: u64,
    avail_virtual: u64,
    avail_extended_virtual: u64,
}

#[repr(C)]
#[derive(Clone, Copy)]
struct Guid {
    data1: u32,
    data2: u16,
    data3: u16,
    data4: [u8; 8],
}

const CLSID_MMDEVICE_ENUMERATOR: Guid = Guid {
    data1: 0xBCDE0395,
    data2: 0xE52F,
    data3: 0x467C,
    data4: [0x8E, 0x3D, 0xC4, 0x57, 0x92, 0x91, 0x69, 0x2E],
};
const IID_IMMDEVICE_ENUMERATOR: Guid = Guid {
    data1: 0xA95664D2,
    data2: 0x9614,
    data3: 0x4F35,
    data4: [0xA7, 0x46, 0xDE, 0x8D, 0xB6, 0x36, 0x17, 0xE6],
};
const IID_IAUDIO_ENDPOINT_VOLUME: Guid = Guid {
    data1: 0x5CDF2C82,
    data2: 0x841E,
    data3: 0x4546,
    data4: [0x97, 0x22, 0x0C, 0xF7, 0x40, 0x78, 0x22, 0x9A],
};

#[repr(C)]
struct WaveInCaps {
    w_mid: u16,
    w_pid: u16,
    version: u32,
    name: [u16; 32],
    formats: u32,
    channels: u16,
    reserved1: u16,
}

type Hwnd = *mut c_void;

const MOUSEEVENTF_LEFTDOWN: u32 = 0x0002;
const MOUSEEVENTF_LEFTUP: u32 = 0x0004;
const MOUSEEVENTF_RIGHTDOWN: u32 = 0x0008;
const MOUSEEVENTF_RIGHTUP: u32 = 0x0010;
const MOUSEEVENTF_MIDDLEDOWN: u32 = 0x0020;
const MOUSEEVENTF_MIDDLEUP: u32 = 0x0040;
const MOUSEEVENTF_WHEEL: u32 = 0x0800;
const KEYEVENTF_KEYUP: u32 = 0x0002;
const KEYEVENTF_UNICODE: u32 = 0x0004;
const INPUT_KEYBOARD: u32 = 1;

#[repr(C)]
#[derive(Clone, Copy)]
struct KeybdInput {
    vk: u16,
    scan: u16,
    flags: u32,
    time: u32,
    extra_info: usize,
}

#[repr(C)]
union InputData {
    keyboard: KeybdInput,
    _placeholder: [u8; 32],
}

#[repr(C)]
struct Input {
    kind: u32,
    _pad: u32,
    data: InputData,
}

#[link(name = "user32")]
extern "system" {
    fn GetCursorPos(point: *mut Point) -> i32;
    fn SetCursorPos(x: i32, y: i32) -> i32;
    fn mouse_event(flags: u32, dx: u32, dy: u32, data: u32, extra_info: usize);
    fn keybd_event(vk: u8, scan: u8, flags: u32, extra_info: usize);
    fn GetForegroundWindow() -> Hwnd;
    fn GetWindowTextLengthW(hwnd: Hwnd) -> i32;
    fn GetWindowTextW(hwnd: Hwnd, text: *mut u16, len: i32) -> i32;
    fn PostMessageW(hwnd: Hwnd, msg: u32, wparam: usize, lparam: isize) -> i32;
    fn IsWindowVisible(hwnd: Hwnd) -> i32;
    fn IsWindow(hwnd: Hwnd) -> i32;
    fn IsIconic(hwnd: Hwnd) -> i32;
    fn ShowWindow(hwnd: Hwnd, command: i32) -> i32;
    fn SetForegroundWindow(hwnd: Hwnd) -> i32;
    fn GetWindowThreadProcessId(hwnd: Hwnd, pid: *mut u32) -> u32;
    fn GetWindowRect(hwnd: Hwnd, rect: *mut Rect) -> i32;
    fn EnumWindows(callback: extern "system" fn(Hwnd, isize) -> i32, lparam: isize) -> i32;
    fn SendInput(count: u32, inputs: *mut Input, size: i32) -> u32;
}

#[link(name = "shell32")]
extern "system" {
    fn ShellExecuteW(hwnd: Hwnd, operation: *const u16, file: *const u16, parameters: *const u16,
        directory: *const u16, show_command: i32) -> isize;
}

#[link(name = "kernel32")]
extern "system" {
    fn OpenProcess(access: u32, inherit: i32, pid: u32) -> *mut c_void;
    fn QueryFullProcessImageNameW(handle: *mut c_void, flags: u32, path: *mut u16, len: *mut u32) -> i32;
    fn CloseHandle(handle: *mut c_void) -> i32;
    fn GetSystemTimes(idle: *mut FileTime, kernel: *mut FileTime, user: *mut FileTime) -> i32;
    fn GlobalMemoryStatusEx(status: *mut MemoryStatusEx) -> i32;
}

#[link(name = "winmm")]
extern "system" {
    fn waveInGetNumDevs() -> u32;
    fn waveInGetDevCapsW(device: u32, caps: *mut WaveInCaps, size: u32) -> u32;
}

#[link(name = "ole32")]
extern "system" {
    fn CoInitializeEx(reserved: *mut c_void, co_init: u32) -> i32;
    fn CoCreateInstance(
        rclsid: *const Guid,
        outer: *mut c_void,
        context: u32,
        riid: *const Guid,
        ppv: *mut *mut c_void,
    ) -> i32;
}

// ------------------------------------------------------------------- Fare

fn get_cursor_pos() -> (i32, i32) {
    let mut point = Point { x: 0, y: 0 };
    unsafe {
        GetCursorPos(&mut point);
    }
    (point.x, point.y)
}

fn mouse_move_relative(dx: i32, dy: i32) {
    let (x, y) = get_cursor_pos();
    unsafe {
        SetCursorPos(x + dx, y + dy);
    }
}

fn mouse_click(button: &str) -> Result<(), String> {
    let (down, up) = match button {
        "left" => (MOUSEEVENTF_LEFTDOWN, MOUSEEVENTF_LEFTUP),
        "right" => (MOUSEEVENTF_RIGHTDOWN, MOUSEEVENTF_RIGHTUP),
        "middle" => (MOUSEEVENTF_MIDDLEDOWN, MOUSEEVENTF_MIDDLEUP),
        _ => return Err("button must be left, right or middle".to_string()),
    };
    unsafe {
        mouse_event(down, 0, 0, 0, 0);
        mouse_event(up, 0, 0, 0, 0);
    }
    Ok(())
}

fn mouse_scroll(delta: i32) {
    // Windows: pozitif delta yukarı kaydırır (tekerlek ileri).
    unsafe {
        mouse_event(MOUSEEVENTF_WHEEL, 0, 0, (delta * 120) as u32, 0);
    }
}

// ----------------------------------------------------------------- Klavye

fn send_key(vk: u8) {
    unsafe {
        keybd_event(vk, 0, 0, 0);
        keybd_event(vk, 0, KEYEVENTF_KEYUP, 0);
    }
}

fn vk_for_key(name: &str) -> Option<u8> {
    let upper = name.trim().to_uppercase();
    match upper.as_str() {
        "CTRL" | "CONTROL" => Some(0x11),
        "SHIFT" => Some(0x10),
        "ALT" => Some(0x12),
        "WIN" | "LWIN" => Some(0x5B),
        "SPACE" => Some(0x20),
        "ENTER" | "RETURN" => Some(0x0D),
        "ESC" | "ESCAPE" => Some(0x1B),
        "TAB" => Some(0x09),
        "BACKSPACE" => Some(0x08),
        "DELETE" | "DEL" => Some(0x2E),
        "INSERT" | "INS" => Some(0x2D),
        "HOME" => Some(0x24),
        "END" => Some(0x23),
        "PAGEUP" | "PRIOR" => Some(0x21),
        "PAGEDOWN" | "NEXT" => Some(0x22),
        "CAPSLOCK" => Some(0x14),
        "NUMLOCK" => Some(0x90),
        "PRINTSCREEN" => Some(0x2C),
        "PAUSE" => Some(0x13),
        "MENU" => Some(0x5D),
        "LEFT" => Some(0x25),
        "UP" => Some(0x26),
        "RIGHT" => Some(0x27),
        "DOWN" => Some(0x28),
        _ => {
            let mut chars = upper.chars();
            if let Some(c) = chars.next() {
                if chars.next().is_none() && c.is_ascii_alphanumeric() {
                    // '0'..='9' -> 0x30..0x39, 'A'..='Z' -> 0x41..0x5A (ASCII ile aynı)
                    if c.is_ascii_alphabetic() {
                        return Some(c as u8);
                    }
                    return Some(c as u8);
                }
            }
            if let Some(rest) = upper.strip_prefix('F') {
                if let Ok(v) = rest.parse::<u8>() {
                    if (1..=12).contains(&v) {
                        return Some(0x70 + v - 1);
                    }
                }
            }
            None
        }
    }
}

fn send_hotkey(keys: &[String]) -> Result<(), String> {
    let mut codes: Vec<u8> = Vec::new();
    for key in keys {
        match vk_for_key(key) {
            Some(code) => codes.push(code),
            None => return Err(format!("unknown key: {key}")),
        }
    }
    unsafe {
        for code in &codes {
            keybd_event(*code, 0, 0, 0);
        }
        for code in codes.iter().rev() {
            keybd_event(*code, 0, KEYEVENTF_KEYUP, 0);
        }
    }
    Ok(())
}

fn press_named_key(name: &str) -> Result<(), String> {
    match vk_for_key(name) {
        Some(code) => {
            send_key(code);
            Ok(())
        }
        None => Err(format!("unknown key: {name}")),
    }
}

fn unicode_input(scan_code: u16, key_up: bool) -> Input {
    Input {
        kind: INPUT_KEYBOARD,
        _pad: 0,
        data: InputData {
            keyboard: KeybdInput {
                vk: 0,
                scan: scan_code,
                flags: KEYEVENTF_UNICODE | if key_up { KEYEVENTF_KEYUP } else { 0 },
                time: 0,
                extra_info: 0,
            },
        },
    }
}

// Metni odaklanmış uygulamaya Unicode olarak yazar (Türkçe karakterler dahil).
fn type_text(text: &str) -> Result<usize, String> {
    let units: Vec<u16> = text.encode_utf16().collect();
    for chunk in units.chunks(128) {
        let mut inputs: Vec<Input> = Vec::with_capacity(chunk.len() * 2);
        for unit in chunk {
            inputs.push(unicode_input(*unit, false));
            inputs.push(unicode_input(*unit, true));
        }
        let sent = unsafe {
            SendInput(
                inputs.len() as u32,
                inputs.as_mut_ptr(),
                std::mem::size_of::<Input>() as i32,
            )
        };
        if sent as usize != inputs.len() {
            return Err("SendInput metni yazamadı".to_string());
        }
    }
    Ok(text.chars().count())
}

// ------------------------------------------------------------- Sistem durumu

fn filetime_value(t: &FileTime) -> u64 {
    ((t.high as u64) << 32) | (t.low as u64)
}

fn cpu_times() -> (u64, u64, u64) {
    let mut idle = FileTime { low: 0, high: 0 };
    let mut kernel = FileTime { low: 0, high: 0 };
    let mut user = FileTime { low: 0, high: 0 };
    unsafe {
        GetSystemTimes(&mut idle, &mut kernel, &mut user);
    }
    (
        filetime_value(&idle),
        filetime_value(&kernel),
        filetime_value(&user),
    )
}

fn cpu_percent_between(prev: (u64, u64, u64), now: (u64, u64, u64)) -> f64 {
    let idle_delta = now.0.saturating_sub(prev.0) as f64;
    let kernel_delta = now.1.saturating_sub(prev.1) as f64;
    let user_delta = now.2.saturating_sub(prev.2) as f64;
    let total = kernel_delta + user_delta;
    if total <= 0.0 {
        return 0.0;
    }
    let value = ((total - idle_delta) * 100.0 / total).max(0.0);
    (value * 10.0).round() / 10.0
}

static CPU_SAMPLE: Mutex<Option<(u64, u64, u64)>> = Mutex::new(None);

fn get_cpu_percent() -> f64 {
    let mut previous = CPU_SAMPLE.lock().unwrap();
    let now = cpu_times();
    previous.replace(now).map(|start| cpu_percent_between(start, now)).unwrap_or(0.0)
}

fn round1(value: f64) -> f64 {
    (value * 10.0).round() / 10.0
}

fn get_memory_status() -> (f64, f64, f64) {
    let mut status = MemoryStatusEx {
        dw_length: std::mem::size_of::<MemoryStatusEx>() as u32,
        memory_load: 0,
        total_phys: 0,
        avail_phys: 0,
        total_page_file: 0,
        avail_page_file: 0,
        total_virtual: 0,
        avail_virtual: 0,
        avail_extended_virtual: 0,
    };
    let ok = unsafe { GlobalMemoryStatusEx(&mut status) };
    if ok == 0 {
        return (0.0, 0.0, 0.0);
    }
    const GIB: f64 = 1073741824.0;
    let total_gb = status.total_phys as f64 / GIB;
    let used_gb = status
        .total_phys
        .saturating_sub(status.avail_phys) as f64
        / GIB;
    let percent = if status.total_phys > 0 {
        status.memory_load as f64
    } else {
        0.0
    };
    (round1(used_gb), round1(total_gb), round1(percent))
}

fn get_foreground_window_title() -> String {
    unsafe {
        let hwnd = GetForegroundWindow();
        if hwnd.is_null() {
            return String::new();
        }
        let length = GetWindowTextLengthW(hwnd);
        if length <= 0 {
            return String::new();
        }
        let mut buffer = vec![0u16; (length as usize) + 1];
        let copied = GetWindowTextW(hwnd, buffer.as_mut_ptr(), buffer.len() as i32);
        if copied <= 0 {
            return String::new();
        }
        buffer.truncate(copied as usize);
        String::from_utf16_lossy(&buffer)
    }
}

static MEDIA_CACHE: OnceLock<Mutex<Value>> = OnceLock::new();

struct MediaSeekCommand {
    delta_ms: i64,
    reply: mpsc::Sender<Result<(), String>>,
}

static MEDIA_SEEK_TX: OnceLock<mpsc::Sender<MediaSeekCommand>> = OnceLock::new();

fn media_cache() -> &'static Mutex<Value> {
    MEDIA_CACHE.get_or_init(|| Mutex::new(json!({"mediaAvailable": false})))
}

fn poll_media_once(
    manager_slot: &mut Option<GlobalSystemMediaTransportControlsSessionManager>,
) -> Value {
    let result = (|| -> windows::core::Result<Value> {
        if manager_slot.is_none() {
            *manager_slot = Some(
                GlobalSystemMediaTransportControlsSessionManager::RequestAsync()?.join()?,
            );
        }
        let manager = manager_slot.as_ref().unwrap();
        let session = match manager.GetCurrentSession() {
            Ok(session) => session,
            Err(_) => return Ok(json!({"mediaAvailable": false})),
        };
        let props = session.TryGetMediaPropertiesAsync()?.join()?;
        let timeline = session.GetTimelineProperties()?;
        let playback = session.GetPlaybackInfo()?;
        let duration_ms = ((timeline.EndTime()?.Duration.max(0)) / 10_000) as i64;
        let position_ms = ((timeline.Position()?.Duration.max(0)) / 10_000) as i64;
        let artist: HSTRING = props.Artist()?;
        let title: HSTRING = props.Title()?;
        let source: HSTRING = session.SourceAppUserModelId()?;
        let status = playback.PlaybackStatus()?.0;
        Ok(json!({
            "mediaAvailable": true,
            "mediaTitle": title.to_string(),
            "mediaArtist": artist.to_string(),
            "mediaSource": source.to_string(),
            "mediaPlaying": status == 4,
            "mediaPositionMs": position_ms,
            "mediaDurationMs": duration_ms
        }))
    })();
    match result {
        Ok(value) => value,
        Err(_) => {
            *manager_slot = None;
            json!({"mediaAvailable": false})
        }
    }
}

// WinRT MTA bu thread'de bir kez başlatılır ve süreç boyunca açık kalır.
// Önceden her /status isteğinde RoInitialize + RoUninitialize çağrıldığı için
// FactoryCache içinde saklanan GlobalSystemMediaTransportControlsSessionManager
// işaretçisi bozuluyor ve 0xc0000005 ile tüm sunucu çöküyordu.
fn media_status_loop() {
    let _ = unsafe { RoInitialize(RO_INIT_MULTITHREADED) };
    let mut manager: Option<GlobalSystemMediaTransportControlsSessionManager> = None;
    loop {
        let snapshot = poll_media_once(&mut manager);
        if let Ok(mut guard) = media_cache().lock() {
            *guard = snapshot;
        }
        std::thread::sleep(Duration::from_secs(1));
    }
}

fn get_media_status() -> Value {
    media_cache()
        .lock()
        .map(|guard| guard.clone())
        .unwrap_or_else(|_| json!({"mediaAvailable": false}))
}

fn media_seek_worker() -> mpsc::Sender<MediaSeekCommand> {
    MEDIA_SEEK_TX
        .get_or_init(|| {
            let (tx, rx) = mpsc::channel::<MediaSeekCommand>();
            std::thread::spawn(move || {
                let _ = unsafe { RoInitialize(RO_INIT_MULTITHREADED) };
                let mut manager: Option<GlobalSystemMediaTransportControlsSessionManager> = None;
                while let Ok(command) = rx.recv() {
                    let result = (|| -> windows::core::Result<()> {
                        if manager.is_none() {
                            manager = Some(
                                GlobalSystemMediaTransportControlsSessionManager::RequestAsync()?.join()?,
                            );
                        }
                        let session = manager
                            .as_ref()
                            .ok_or_else(windows::core::Error::empty)?
                            .GetCurrentSession()?;
                        let timeline = session.GetTimelineProperties()?;
                        let current = timeline.Position()?.Duration.max(0);
                        let duration = timeline.EndTime()?.Duration.max(0);
                        let target = (current + command.delta_ms * 10_000).clamp(0, duration);
                        if !session.TryChangePlaybackPositionAsync(target)?.join()? {
                            return Err(windows::core::Error::empty());
                        }
                        Ok(())
                    })()
                    .map_err(|error| format!("media seek failed: {error}"));
                    if result.is_err() {
                        manager = None;
                    }
                    let _ = command.reply.send(result);
                }
            });
            tx
        })
        .clone()
}

fn seek_media(delta_seconds: i64) -> Result<(), String> {
    let (reply_tx, reply_rx) = mpsc::channel();
    media_seek_worker()
        .send(MediaSeekCommand {
            delta_ms: delta_seconds * 1000,
            reply: reply_tx,
        })
        .map_err(|_| "media seek worker is unavailable".to_string())?;
    reply_rx
        .recv_timeout(Duration::from_secs(3))
        .map_err(|_| "media seek timed out".to_string())?
}

fn get_microphone_names() -> Vec<String> {
    let count = unsafe { waveInGetNumDevs() };
    let mut names = Vec::new();
    for device in 0..count {
        let mut caps = WaveInCaps {
            w_mid: 0,
            w_pid: 0,
            version: 0,
            name: [0; 32],
            formats: 0,
            channels: 0,
            reserved1: 0,
        };
        let result = unsafe {
            waveInGetDevCapsW(
                device,
                &mut caps,
                std::mem::size_of::<WaveInCaps>() as u32,
            )
        };
        if result == 0 {
            let end = caps
                .name
                .iter()
                .position(|&c| c == 0)
                .unwrap_or(caps.name.len());
            let name = String::from_utf16_lossy(&caps.name[..end]);
            if !name.is_empty() {
                names.push(name);
            }
        }
    }
    names
}

// ------------------------------------------------------------------ Ses (COM)

fn com_function<T>(object: *mut c_void, index: usize) -> T {
    unsafe {
        let vtable = *(object as *const *const *mut c_void);
        let function = *vtable.add(index);
        std::mem::transmute_copy(&function)
    }
}

fn com_release(object: *mut c_void) {
    if object.is_null() {
        return;
    }
    type ReleaseFn = unsafe extern "system" fn(*mut c_void) -> u32;
    let release: ReleaseFn = com_function(object, 2);
    unsafe {
        release(object);
    }
}

fn ensure_com_initialized() {
    thread_local! {
        static COM_INITIALIZED: bool = {
            unsafe {
                let _ = CoInitializeEx(std::ptr::null_mut(), 0);
            }
            true
        };
    }
    COM_INITIALIZED.with(|_| {});
}

fn audio_endpoint_volume(capture: bool) -> Result<*mut c_void, String> {
    ensure_com_initialized();
    unsafe {
        let mut enumerator: *mut c_void = std::ptr::null_mut();
        let hr = CoCreateInstance(
            &CLSID_MMDEVICE_ENUMERATOR,
            std::ptr::null_mut(),
            23, // CLSCTX_ALL
            &IID_IMMDEVICE_ENUMERATOR,
            &mut enumerator,
        );
        if hr < 0 || enumerator.is_null() {
            return Err("Windows audio service is unavailable".to_string());
        }
        let mut device: *mut c_void = std::ptr::null_mut();
        type GetDefaultFn =
            unsafe extern "system" fn(*mut c_void, i32, i32, *mut *mut c_void) -> i32;
        let get_default: GetDefaultFn = com_function(enumerator, 4);
        // dataFlow: eRender=0, eCapture=1; role: eConsole=0
        let hr = get_default(
            enumerator,
            if capture { 1 } else { 0 },
            0,
            &mut device,
        );
        com_release(enumerator);
        if hr < 0 || device.is_null() {
            return Err("Default audio endpoint is unavailable".to_string());
        }
        let mut volume: *mut c_void = std::ptr::null_mut();
        type ActivateFn = unsafe extern "system" fn(
            *mut c_void,
            *const Guid,
            u32,
            *mut c_void,
            *mut *mut c_void,
        ) -> i32;
        let activate: ActivateFn = com_function(device, 3);
        let hr = activate(
            device,
            &IID_IAUDIO_ENDPOINT_VOLUME,
            23,
            std::ptr::null_mut(),
            &mut volume,
        );
        com_release(device);
        if hr < 0 || volume.is_null() {
            return Err("Audio endpoint volume control is unavailable".to_string());
        }
        Ok(volume)
    }
}

fn read_endpoint_volume(capture: bool) -> Result<Value, String> {
    let endpoint = audio_endpoint_volume(capture)?;
    let result = unsafe {
        type GetScalarFn = unsafe extern "system" fn(*mut c_void, *mut f32) -> i32;
        let get_scalar: GetScalarFn = com_function(endpoint, 9);
        let mut scalar = 0.0f32;
        let hr = get_scalar(endpoint, &mut scalar);
        if hr < 0 {
            Err("Unable to read audio volume".to_string())
        } else {
            type GetMuteFn = unsafe extern "system" fn(*mut c_void, *mut i32) -> i32;
            let get_mute: GetMuteFn = com_function(endpoint, 15);
            let mut muted = 0i32;
            let _ = get_mute(endpoint, &mut muted);
            Ok(json!({
                "volume": (scalar.clamp(0.0, 1.0) * 100.0).round() as i64,
                "muted": muted != 0,
                "available": true,
            }))
        }
    };
    com_release(endpoint);
    result
}

fn write_endpoint_volume(value: f64, capture: bool) -> Result<Value, String> {
    let endpoint = audio_endpoint_volume(capture)?;
    let scalar = (value / 100.0).clamp(0.0, 1.0) as f32;
    let result = unsafe {
        type SetScalarFn =
            unsafe extern "system" fn(*mut c_void, f32, *const Guid) -> i32;
        let set_scalar: SetScalarFn = com_function(endpoint, 7);
        let hr = set_scalar(endpoint, scalar, std::ptr::null());
        if hr < 0 {
            Err("Unable to change audio volume".to_string())
        } else {
            Ok(())
        }
    };
    com_release(endpoint);
    result?;
    read_endpoint_volume(capture)
}

fn unavailable_volume(error: String) -> Value {
    json!({
        "volume": 0,
        "muted": false,
        "available": false,
        "error": error,
    })
}

fn volume_response() -> (u16, Value) {
    let output = read_endpoint_volume(false);
    let input = read_endpoint_volume(true);
    match (&output, &input) {
        (Err(output_error), Err(input_error)) => (
            503,
            json!({ "error": format!("output: {output_error}; input: {input_error}") }),
        ),
        _ => (
            200,
            json!({
                "output": output.unwrap_or_else(unavailable_volume),
                "input": input.unwrap_or_else(unavailable_volume),
            }),
        ),
    }
}

fn get_system_status() -> Value {
    let (used_gb, total_gb, percent) = get_memory_status();
    json!({
        "cpuPercent": get_cpu_percent(),
        "ramUsedGb": used_gb,
        "ramTotalGb": total_gb,
        "ramPercent": percent,
        "microphones": get_microphone_names(),
    })
}

// ------------------------------------------------------------------ Yapılandırma

fn config_path() -> PathBuf {
    let mut candidates: Vec<PathBuf> = Vec::new();
    if let Some(arg) = std::env::args().nth(1) {
        candidates.push(PathBuf::from(arg));
    }
    if let Ok(exe) = std::env::current_exe() {
        if let Some(dir) = exe.parent() {
            candidates.push(dir.join("actions.json"));
        }
    }
    if let Ok(cwd) = std::env::current_dir() {
        candidates.push(cwd.join("actions.json"));
        candidates.push(cwd.join("server").join("actions.json"));
        candidates.push(cwd.join("..").join("server").join("actions.json"));
    }
    for candidate in candidates {
        if candidate.exists() {
            return candidate;
        }
    }
    PathBuf::from("actions.json")
}

const DEFAULT_ACTIONS_JSON: &str = include_str!("../../server/actions.json");

fn load_config() -> Value {
    let path = config_path();
    let text = std::fs::read_to_string(&path).unwrap_or_else(|_| DEFAULT_ACTIONS_JSON.to_string());
    serde_json::from_str(&text).unwrap_or(Value::Null)
}

fn configured_port(config: &Value) -> u16 {
    config
        .get("port")
        .and_then(|v| v.as_u64())
        .unwrap_or(DEFAULT_SERVER_PORT as u64) as u16
}

fn configured_discovery_port(config: &Value, port: u16) -> u16 {
    config
        .get("discoveryPort")
        .and_then(|v| v.as_u64())
        .unwrap_or(port.saturating_add(1) as u64) as u16
}

fn push_ipv4_token(token: &str, result: &mut Vec<String>, seen: &mut HashSet<String>) {
    let parts: Vec<&str> = token.split('.').collect();
    if parts.len() != 4 {
        return;
    }
    let mut octets = [0u8; 4];
    for (i, part) in parts.iter().enumerate() {
        if part.is_empty() || part.len() > 3 || !part.bytes().all(|b| b.is_ascii_digit()) {
            return;
        }
        match part.parse::<u8>() {
            Ok(value) => octets[i] = value,
            Err(_) => return,
        }
    }
    // Loopback, geçersiz, link-local ve maske/broadcast adreslerini koyma.
    if octets[0] == 0 || octets[0] == 127 || octets[0] == 255
        || (octets[0] == 169 && octets[1] == 254) {
        return;
    }
    if seen.insert(token.to_string()) {
        result.push(token.to_string());
    }
}

// PC'nin yerel IPv4 adreslerini bulur. Sunucu Windows'a özgü olduğu için
// ipconfig çıktısındaki IPv4 desenlerini toplamak yeterlidir; etiket dili
// (TR/EN) çıktıyı etkilemez.
fn local_ipv4_addresses() -> Vec<String> {
    let mut result = Vec::new();
    let mut seen = HashSet::new();
    let output = match silent_command("ipconfig").output() {
        Ok(output) => output,
        Err(_) => return result,
    };
    let text = String::from_utf8_lossy(&output.stdout);
    // Yalnız "IPv4 ..." satırlarındaki adresler bu makinenindir; maske ve
    // gateway satırları aynı çıktıda olduğundan tüm desenleri toplamak
    // yanlış adresler üretir.
    for line in text.lines() {
        if !line.contains("IPv4") {
            continue;
        }
        let mut token = String::new();
        for ch in line.chars() {
            if ch.is_ascii_digit() || ch == '.' {
                token.push(ch);
            } else {
                push_ipv4_token(&token, &mut result, &mut seen);
                token.clear();
            }
        }
        push_ipv4_token(&token, &mut result, &mut seen);
    }
    result
}

fn pairing_payload(ip: &str, port: u16) -> String {
    format!("phonepcbridge://pair?host={ip}&port={port}")
}

fn render_qr_svg(payload: &str) -> String {
    let Ok(code) = qrcode::QrCode::new(payload.as_bytes()) else {
        return format!("<div class='qr'>{payload}</div>");
    };
    let width = code.width();
    let colors = code.to_colors();
    let quiet = 2usize;
    let total = width + quiet * 2;
    let mut rects = String::new();
    for y in 0..width {
        for x in 0..width {
            if colors[y * width + x] == qrcode::Color::Dark {
                rects.push_str(&format!(
                    "<rect x='{}' y='{}' width='1' height='1'/>",
                    x + quiet,
                    y + quiet
                ));
            }
        }
    }
    format!(
        "<div class='qr'><svg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 {total} {total}' shape-rendering='crispEdges'>\
         <rect width='{total}' height='{total}' fill='#ffffff'/>\
         <g fill='#111827'>{rects}</g></svg></div>"
    )
}

fn pair_page(port: u16, discovery_port: u16) -> String {
    let mut addresses = local_ipv4_addresses();
    if addresses.is_empty() {
        addresses.push("127.0.0.1".to_string());
    }
    let pc_name = std::env::var("COMPUTERNAME").unwrap_or_else(|_| "PC".to_string());
    let mut cards = String::new();
    for ip in &addresses {
        let endpoint = format!("{ip}:{port}");
        let payload = pairing_payload(ip, port);
        cards.push_str(&format!(
            "<section class='card'><h2>{endpoint}</h2>{}\
             <p>Adres: <code>{endpoint}</code></p>\
             <p class='muted'>Eşleştirme verisi: <code>{payload}</code></p></section>",
            render_qr_svg(&payload)
        ));
    }
    format!(
        "<!doctype html><html lang='tr'><head><meta charset='utf-8'>\
         <meta name='viewport' content='width=device-width,initial-scale=1'>\
         <title>Phone PC Bridge — Eşleştirme ({pc_name})</title>\
         <style>body{{font-family:system-ui,sans-serif;background:#111827;color:#f9fafb;margin:24px}}\
         .card{{background:#1f2937;border-radius:16px;padding:18px;margin:16px 0;max-width:440px}}\
         .qr{{background:#fff;border-radius:12px;padding:12px;display:inline-block}}\
         .qr svg{{width:min(280px,75vw);height:auto;display:block}}\
         code{{background:#111827;padding:2px 6px;border-radius:6px}}code,.muted{{overflow-wrap:anywhere}}.muted{{color:#d1d5db}}</style></head>\
         <body><h1>Telefonu PC’ye Eşleştir ({pc_name})</h1>\
         <p>Telefon uygulamasındaki <strong>QR Tara</strong> düğmesiyle kodu okut ya da telefon kamerasını kullan. \
         Alternatif olarak aynı Wi‑Fi / USB ağında <strong>Ağda bul</strong> düğmesine dokunabilirsin.</p>\
         {cards}\
         <p class='muted'>UDP keşif portu: {discovery_port} • Doğrudan yerel ağ köprüsü</p>\
         </body></html>"
    )
}

fn str_field<'a>(value: &'a Value, key: &str) -> &'a str {
    value.get(key).and_then(|v| v.as_str()).unwrap_or("")
}

fn string_list(value: &Value, key: &str) -> Vec<String> {
    value
        .get(key)
        .and_then(|v| v.as_array())
        .map(|items| {
            items
                .iter()
                .filter_map(|item| item.as_str().map(|s| s.to_string()))
                .collect()
        })
        .unwrap_or_default()
}

// ------------------------------------------------------------------ Eylemler

fn send_magic_packet(mac_address: &str, broadcast: &str) -> Result<(), String> {
    let hex: String = mac_address
        .chars()
        .filter(|c| c.is_ascii_hexdigit())
        .collect();
    if hex.len() != 12 {
        return Err("Invalid MAC address".to_string());
    }
    let mut mac = [0u8; 6];
    for i in 0..6 {
        mac[i] = u8::from_str_radix(&hex[i * 2..i * 2 + 2], 16)
            .map_err(|_| "Invalid MAC address".to_string())?;
    }
    let mut packet = [0xffu8; 6].to_vec();
    for _ in 0..16 {
        packet.extend_from_slice(&mac);
    }
    let socket = UdpSocket::bind("0.0.0.0:0").map_err(|e| e.to_string())?;
    socket.set_broadcast(true).map_err(|e| e.to_string())?;
    socket
        .send_to(&packet, (broadcast, 9))
        .map_err(|e| e.to_string())?;
    Ok(())
}

fn spawn_command(command: &mut Command) -> Result<(), String> {
    command.spawn().map_err(|e| e.to_string())?;
    Ok(())
}

fn shell_open(target: &str) -> Result<(), String> {
    let operation: Vec<u16> = "open\0".encode_utf16().collect();
    let file: Vec<u16> = target.encode_utf16().chain(Some(0)).collect();
    let result = unsafe {
        ShellExecuteW(
            std::ptr::null_mut(),
            operation.as_ptr(),
            file.as_ptr(),
            std::ptr::null(),
            std::ptr::null(),
            1,
        )
    };
    if result > 32 {
        Ok(())
    } else {
        Err(format!("Windows açılamadı ({result})"))
    }
}

fn is_allowed_url(raw: &str) -> bool {
    let trimmed = raw.trim();
    if trimmed.is_empty() || trimmed.len() > 2048 {
        return false;
    }
    if trimmed.chars().any(|c| c.is_control()) {
        return false;
    }
    let lower = trimmed.to_ascii_lowercase();
    const ALLOWED_SCHEMES: &[&str] = &[
        "https://",
        "http://",
        "steam://",
        "spotify://",
        "spotify:",
        "discord://",
        "com.epicgames.launcher://",
    ];
    ALLOWED_SCHEMES.iter().any(|scheme| lower.starts_with(scheme))
}

fn open_url_action(raw: &str) -> ActionResult {
    let url = raw.trim();
    if !is_allowed_url(url) {
        return Err((400, "Geçersiz veya izin verilmeyen link".to_string()));
    }
    shell_open(url).map_err(|e| (500, e))?;
    Ok((200, json!({ "status": "opened", "url": url })))
}

fn screenshot(output_dir: &str) -> Result<(), String> {
    let dir = Path::new(output_dir);
    std::fs::create_dir_all(dir).map_err(|e| e.to_string())?;
    let secs = SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|d| d.as_secs())
        .unwrap_or(0);
    let output_file = dir.join(format!("screenshot-{secs}.png"));
    let script_file = dir.join("capture-screen.ps1");
    let script = format!(
        "Add-Type -AssemblyName System.Windows.Forms\n\
         Add-Type -AssemblyName System.Drawing\n\
         $bounds = [System.Windows.Forms.Screen]::PrimaryScreen.Bounds\n\
         $bitmap = New-Object System.Drawing.Bitmap($bounds.Width, $bounds.Height)\n\
         $graphics = [System.Drawing.Graphics]::FromImage($bitmap)\n\
         $graphics.CopyFromScreen($bounds.Location, [System.Drawing.Point]::Empty, $bounds.Size)\n\
         $graphics.Dispose()\n\
         $bitmap.Save('{file}', [System.Drawing.Imaging.ImageFormat]::Png)\n\
         $bitmap.Dispose()\n\
         Start-Process '{folder}'\n",
        file = output_file.to_string_lossy(),
        folder = dir.to_string_lossy(),
    );
    std::fs::write(&script_file, script).map_err(|e| e.to_string())?;
    spawn_command(
        silent_command("powershell.exe")
            .args([
                "-NoProfile",
                "-WindowStyle",
                "Hidden",
                "-ExecutionPolicy",
                "Bypass",
                "-File",
            ])
            .arg(&script_file),
    )
}

type ActionResult = Result<(u16, Value), (u16, String)>;

fn expand_env_vars(input: &str) -> String {
    let mut out = String::with_capacity(input.len());
    let mut rest = input;
    while let Some(start) = rest.find('%') {
        out.push_str(&rest[..start]);
        let after_start = &rest[start + 1..];
        if let Some(end) = after_start.find('%') {
            let var_name = &after_start[..end];
            if !var_name.is_empty() {
                if let Ok(value) = std::env::var(var_name) {
                    out.push_str(&value);
                } else {
                    out.push('%');
                    out.push_str(var_name);
                    out.push('%');
                }
                rest = &after_start[end + 1..];
                continue;
            }
        }
        out.push('%');
        rest = after_start;
    }
    out.push_str(rest);
    out
}

pub fn resolve_action(config: &Value, name: &str) -> Option<Value> {
    let actions = config.get("actions")?.as_object()?;
    // Older actions.json files predate these tiles. Keep explicit overrides.
    actions.get(name).cloned().or_else(|| {
        if !matches!(name, "steam" | "spotify" | "browser") {
            return None;
        }
        let defaults: Value = serde_json::from_str(DEFAULT_ACTIONS_JSON).ok()?;
        defaults.get("actions")?.get(name).cloned()
    })
}

fn spotify_exe() -> Option<PathBuf> {
    std::env::var_os("APPDATA").map(|dir| PathBuf::from(dir).join(r"Spotify\Spotify.exe"))
        .filter(|path| path.is_file())
}

fn launch_spotify() -> Result<(), String> {
    // Avoid Windows' app chooser when no Spotify handler is installed.
    if let Some(exe) = spotify_exe() {
        if spawn_command(&mut Command::new(exe)).is_ok() { return Ok(()); }
    }
    let registered = [
        r"HKCR\spotify\shell\open\command",
        r"HKCU\Software\Microsoft\Windows\Shell\Associations\UrlAssociations\spotify\UserChoice",
    ].iter().any(|key| silent_command("reg.exe").args(["query", key])
        .output().is_ok_and(|output| output.status.success()));
    if registered && shell_open("spotify:").is_ok() { return Ok(()); }
    shell_open("https://open.spotify.com/")
}

fn launch_action(name: &str) -> ActionResult {
    let config = load_config();
    let action = resolve_action(&config, name)
        .ok_or_else(|| (404, "unknown action".to_string()))?;
    let kind = str_field(&action, "kind");
    let kind = if kind.is_empty() { "executable" } else { kind };
    let target = expand_env_vars(str_field(&action, "target"));
    let args: Vec<String> = string_list(&action, "args")
        .into_iter()
        .map(|arg| expand_env_vars(&arg))
        .collect();

    let launched = |status: &str| {
        Ok((
            200,
            json!({ "status": status, "action": name }),
        ))
    };

    match kind {
        "wake" => {
            if target.trim().is_empty() {
                return Err((400, "MAC adresi actions.json içinde ayarlanmamış".to_string()));
            }
            let broadcast = args.first().map(|s| s.as_str()).unwrap_or("255.255.255.255");
            send_magic_packet(&target, broadcast)
                .map_err(|e| (500, e))?;
            launched("wake packet sent")
        }
        "media_key" => {
            let code = match target.to_uppercase().as_str() {
                "PLAY_PAUSE" => 0xB3,
                "NEXT" => 0xB0,
                "PREVIOUS" => 0xB1,
                "VOLUME_UP" => 0xAF,
                "VOLUME_DOWN" => 0xAE,
                "VOLUME_MUTE" => 0xAD,
                "SPACE" => 0x20,
                "LEFT" => 0x25,
                "RIGHT" => 0x27,
                _ => return Err((400, "unknown media key".to_string())),
            };
            send_key(code);
            launched("media key sent")
        }
        "media_seek" => {
            let seconds: i64 = target
                .parse()
                .map_err(|_| (400, "invalid media seek seconds".to_string()))?;
            seek_media(seconds).map_err(|error| (409, error))?;
            launched("media seek sent")
        }
        "hotkey" => {
            let keys: Vec<String> = target
                .to_uppercase()
                .split('+')
                .map(|s| s.to_string())
                .collect();
            send_hotkey(&keys).map_err(|e| (400, e))?;
            launched("hotkey sent")
        }
        "mouse_click" => {
            mouse_click(&target.to_lowercase()).map_err(|e| (400, e))?;
            launched("mouse click sent")
        }
        "mouse_scroll" => {
            let delta: i32 = target.parse().map_err(|_| (400, "invalid scroll delta".to_string()))?;
            mouse_scroll(delta);
            launched("mouse scroll sent")
        }
        "mouse_move_rel" => {
            let dx: i32 = args
                .first()
                .and_then(|s| s.parse().ok())
                .ok_or((400, "mouse_move_rel needs dx dy".to_string()))?;
            let dy: i32 = args
                .get(1)
                .and_then(|s| s.parse().ok())
                .ok_or((400, "mouse_move_rel needs dx dy".to_string()))?;
            mouse_move_relative(dx, dy);
            launched("mouse move sent")
        }
        "folder" => {
            spawn_command(Command::new("explorer.exe").arg(&target))
                .map_err(|e| (500, e))?;
            launched("launched")
        }
        "shutdown" => {
            spawn_command(Command::new("shutdown.exe").args(&args))
                .map_err(|e| (500, e))?;
            launched("launched")
        }
        "screenshot" => {
            screenshot(&target).map_err(|e| (500, e))?;
            launched("launched")
        }
        "protocol" => {
            if name == "steam" && target.eq_ignore_ascii_case("steam://open/main") {
                steam::launch(None).map_err(|e| (500, e))?;
            } else if name == "spotify" && target.eq_ignore_ascii_case("spotify:") {
                launch_spotify().map_err(|e| (500, e))?;
            } else if is_allowed_url(&target) {
                shell_open(&target).map_err(|e| (500, e))?;
            } else {
                spawn_command(
                    Command::new("cmd.exe")
                        .args(["/d", "/c", "start", ""])
                        .arg(&target),
                )
                .map_err(|e| (500, e))?;
            }
            launched("launched")
        }
        _ => {
            let mut command = Command::new(&target);
            command.args(&args);
            if let Some(parent) = Path::new(&target).parent() {
                if !parent.as_os_str().is_empty() {
                    command.current_dir(parent);
                }
            }
            spawn_command(&mut command).map_err(|e| (500, e))?;
            launched("launched")
        }
    }
}

fn shortcut_roots() -> Vec<(PathBuf, usize, &'static str)> {
    let mut roots = Vec::new();
    if let Ok(appdata) = std::env::var("APPDATA") {
        roots.push((
            PathBuf::from(appdata).join("Microsoft/Windows/Start Menu/Programs"),
            6,
            "",
        ));
    }
    if let Ok(program_data) = std::env::var("ProgramData") {
        roots.push((
            PathBuf::from(program_data).join("Microsoft/Windows/Start Menu/Programs"),
            6,
            "",
        ));
    }
    if let Ok(profile) = std::env::var("USERPROFILE") {
        roots.push((PathBuf::from(profile).join("Desktop"), 2, "Masaüstü"));
    }
    if let Ok(public) = std::env::var("PUBLIC") {
        roots.push((PathBuf::from(public).join("Desktop"), 2, "Masaüstü"));
    }
    roots
}

fn parse_vdf_value(line: &str, key: &str) -> Option<String> {
    let trimmed = line.trim();
    let prefix = format!("\"{key}\"");
    if !trimmed.to_ascii_lowercase().starts_with(&prefix.to_ascii_lowercase()) {
        return None;
    }
    let rest = trimmed[prefix.len()..].trim();
    let rest = rest.strip_prefix('"')?;
    let mut out = String::new();
    let mut chars = rest.chars();
    while let Some(ch) = chars.next() {
        if ch == '\\' {
            if let Some(next) = chars.next() {
                out.push(next);
            }
        } else if ch == '"' {
            return Some(out);
        } else {
            out.push(ch);
        }
    }
    None
}

fn steam_library_dirs() -> Vec<PathBuf> {
    let mut libs = Vec::new();
    let mut seen = HashSet::new();
    for steam_root in steam::roots() {
        if !steam_root.exists() {
            continue;
        }
        let key = steam_root.to_string_lossy().to_ascii_lowercase();
        if seen.insert(key) {
            libs.push(steam_root.clone());
        }
        let vdf = steam_root.join("steamapps").join("libraryfolders.vdf");
        if let Ok(text) = std::fs::read_to_string(vdf) {
            for line in text.lines() {
                if let Some(path_str) = parse_vdf_value(line, "path") {
                    let lib_path = PathBuf::from(path_str);
                    if lib_path.exists() {
                        let lib_key = lib_path.to_string_lossy().to_ascii_lowercase();
                        if seen.insert(lib_key) {
                            libs.push(lib_path);
                        }
                    }
                }
            }
        }
    }
    libs
}

fn steam_installed_games() -> Vec<Value> {
    let mut games = Vec::new();
    let mut seen_ids = HashSet::new();
    for lib in steam_library_dirs() {
        let steamapps = lib.join("steamapps");
        let entries = match std::fs::read_dir(&steamapps) {
            Ok(entries) => entries,
            Err(_) => continue,
        };
        for entry in entries.flatten() {
            let path = entry.path();
            let file_name = path
                .file_name()
                .and_then(|v| v.to_str())
                .unwrap_or("")
                .to_ascii_lowercase();
            if !file_name.starts_with("appmanifest_") || !file_name.ends_with(".acf") {
                continue;
            }
            let text = match std::fs::read_to_string(&path) {
                Ok(t) => t,
                Err(_) => continue,
            };
            let mut appid = String::new();
            let mut name = String::new();
            for line in text.lines() {
                if appid.is_empty() {
                    if let Some(v) = parse_vdf_value(line, "appid") {
                        appid = v;
                    }
                }
                if name.is_empty() {
                    if let Some(v) = parse_vdf_value(line, "name") {
                        name = v;
                    }
                }
            }
            if appid.is_empty()
                || name.is_empty()
                || !appid.bytes().all(|b| b.is_ascii_digit())
            {
                continue;
            }
            let lower_name = name.to_ascii_lowercase();
            if lower_name.contains("steamworks common redistributables")
                || lower_name.starts_with("proton ")
                || lower_name.starts_with("steam linux runtime")
            {
                continue;
            }
            if seen_ids.insert(appid.clone()) {
                games.push(json!({
                    "id": format!("steam:{appid}"),
                    "name": name,
                    "group": "Steam"
                }));
            }
        }
    }
    games
}

fn installed_app_shortcuts() -> Vec<Value> {
    let mut apps = steam_installed_games();
    let mut seen_names = HashSet::new();
    for g in &apps {
        if let Some(n) = g.get("name").and_then(Value::as_str) {
            seen_names.insert(n.to_ascii_lowercase());
        }
    }
    for (root, max_depth, default_group) in shortcut_roots() {
        let mut stack = vec![(root, 0usize)];
        while let Some((dir, depth)) = stack.pop() {
            let entries = match std::fs::read_dir(&dir) {
                Ok(entries) => entries,
                Err(_) => continue,
            };
            for entry in entries.flatten() {
                let path = entry.path();
                if path.is_dir() {
                    if depth < max_depth {
                        stack.push((path, depth + 1));
                    }
                    continue;
                }
                let ext = path
                    .extension()
                    .and_then(|value| value.to_str())
                    .unwrap_or("")
                    .to_ascii_lowercase();
                if !["lnk", "url", "appref-ms"].contains(&ext.as_str()) {
                    continue;
                }
                let name = match path.file_stem().and_then(|value| value.to_str()) {
                    Some(value) if !value.trim().is_empty() => value.trim(),
                    _ => continue,
                };
                let lower_name = name.to_ascii_lowercase();
                if ["uninstall", "readme"].iter().any(|skip| lower_name == *skip) {
                    continue;
                }
                if !seen_names.insert(lower_name) {
                    continue;
                }
                let mut hasher = DefaultHasher::new();
                path.to_string_lossy().to_lowercase().hash(&mut hasher);
                let id = format!("{:016x}", hasher.finish());
                let group = if !default_group.is_empty() {
                    default_group
                } else {
                    path.parent()
                        .and_then(|parent| parent.file_name())
                        .and_then(|value| value.to_str())
                        .unwrap_or("")
                };
                apps.push(json!({"id": id, "name": name, "group": group}));
            }
        }
    }
    apps.sort_by(|a, b| {
        a["name"]
            .as_str()
            .unwrap_or("")
            .to_lowercase()
            .cmp(&b["name"].as_str().unwrap_or("").to_lowercase())
    });
    apps
}

fn launch_installed_app(id: &str) -> ActionResult {
    if let Some(appid) = id.strip_prefix("steam:") {
        if appid.is_empty() || !appid.bytes().all(|b| b.is_ascii_digit()) {
            return Err((400, "invalid steam app id".into()));
        }
        steam::launch(Some(appid)).map_err(|e| (500, e))?;
        return Ok((200, json!({"status": "launched", "app": id})));
    }
    if id.len() != 16 || !id.bytes().all(|byte| byte.is_ascii_hexdigit()) {
        return Err((400, "invalid app id".into()));
    }
    for (root, max_depth, _) in shortcut_roots() {
        let mut stack = vec![(root, 0usize)];
        while let Some((dir, depth)) = stack.pop() {
            for entry in std::fs::read_dir(dir).into_iter().flatten().flatten() {
                let path = entry.path();
                if path.is_dir() {
                    if depth < max_depth {
                        stack.push((path, depth + 1));
                    }
                    continue;
                }
                let mut hasher = DefaultHasher::new();
                path.to_string_lossy().to_lowercase().hash(&mut hasher);
                if format!("{:016x}", hasher.finish()) == id {
                    let target = path.to_string_lossy().to_string();
                    shell_open(&target).map_err(|e| (500, e))?;
                    return Ok((200, json!({"status": "launched", "app": id})));
                }
            }
        }
    }
    Err((404, "installed app not found".into()))
}

const CLOSE_ALLOWLIST: &[(&str, &str)] = &[
    ("discord", "Discord.exe"), ("obs", "obs64.exe"), ("firefox", "firefox.exe"),
    ("vscode", "Code.exe"), ("obsidian", "Obsidian.exe"), ("tlauncher", "TLauncher.exe"),
    ("terminal", "WindowsTerminal.exe"), ("animecix", "AnimeciX.exe"),
    ("t3code", "T3 Code (Beta).exe"),
    ("wallpaper_engine", "wallpaper64.exe"), ("steam", "steam.exe"),
    ("spotify", "Spotify.exe"),
    ("androidstudio", "studio64.exe"), ("android_studio", "studio64.exe"),
];

fn close_app(name: &str) -> ActionResult {
    let process = CLOSE_ALLOWLIST.iter()
        .find(|(key, _)| *key == name.trim().to_ascii_lowercase())
        .map(|(_, process)| *process)
        .ok_or_else(|| (400, "Bu uygulamayı kapatma izni yok".to_string()))?;
    let output = silent_command("taskkill")
        .args(["/IM", process, "/F"])
        .output()
        .map_err(|e| (500, format!("Kapatma komutu başlatılamadı: {e}")))?;
    if output.status.success() {
        Ok((200, json!({"status":"closed","app":name,"process":process})))
    } else {
        let text = String::from_utf8_lossy(&output.stdout);
        let stderr = String::from_utf8_lossy(&output.stderr);
        if text.contains("NOT FOUND") || stderr.contains("NOT FOUND") || text.contains("bulunamad") || stderr.contains("bulunamad") {
            Ok((200, json!({"status":"already_closed","app":name,"process":process})))
        } else {
            Err((500, format!("Uygulama kapatılamadı: {}", text.trim().chars().take(200).collect::<String>())))
        }
    }
}

fn listed_window(list: &Value, pid: u32, expected: Option<u64>) -> Option<u64> {
    if pid == 0 || pid == std::process::id() { return None; }
    list.get("apps")?.as_array()?.iter().find_map(|app| {
        let hwnd = app.get("hwnd")?.as_u64()?;
        let owner = app.get("pid")?.as_u64()?;
        (owner == u64::from(pid) && hwnd != 0 && expected.is_none_or(|id| id == hwnd))
            .then_some(hwnd)
    })
}

fn close_window(pid: u32, expected: Option<u64>) -> ActionResult {
    const WM_CLOSE: u32 = 0x0010;
    let address = listed_window(&running_apps(), pid, expected)
        .ok_or_else(|| (404, "Pencere artık listede yok".to_string()))?;
    let hwnd = address as Hwnd;
    let mut owner = 0;
    unsafe {
        GetWindowThreadProcessId(hwnd, &mut owner);
        if owner != pid || IsWindowVisible(hwnd) == 0 {
            return Err((404, "Pencere değişti, listeyi yenile".into()));
        }
        // Same request as clicking X. The app can still prompt to save changes.
        if PostMessageW(hwnd, WM_CLOSE, 0, 0) == 0 {
            let error = std::io::Error::last_os_error();
            return Err((500, format!("Windows kapatma isteğini iletemedi ({error})")));
        }
    }
    Ok((200, json!({"status":"close_requested","pid":pid,"hwnd":address})))
}

fn close_selected_window(body: &Value) -> ActionResult {
    let pid = body["pid"].as_u64().and_then(|p| u32::try_from(p).ok()).filter(|p| *p > 0);
    let hwnd = body["hwnd"].as_u64().filter(|h| *h > 0);
    match (pid, hwnd) {
        (Some(pid), Some(hwnd)) => close_window(pid, Some(hwnd)),
        _ => Err((400, "Geçersiz pencere bilgisi".into())),
    }
}

#[cfg(test)]
mod close_tests {
    use super::*;

    #[test]
    fn close_only_targets_the_listed_window_and_owner() {
        let pid = std::process::id() + 1;
        let list = json!({"apps":[{"pid":pid,"hwnd":42},{"pid":std::process::id(),"hwnd":43}]});
        assert_eq!(listed_window(&list, pid, Some(42)), Some(42));
        assert_eq!(listed_window(&list, pid, None), Some(42));
        assert_eq!(listed_window(&list, pid, Some(43)), None);
        assert_eq!(listed_window(&list, pid + 1, Some(42)), None);
        assert_eq!(listed_window(&list, std::process::id(), Some(43)), None);
    }

    #[test]
    fn invalid_targets_do_not_fall_back_to_pid() {
        for body in [json!({"pid":1}), json!({"pid":1,"hwnd":0}), json!({"pid":-1,"hwnd":42}),
                     json!({"pid":4294967296u64,"hwnd":42})] {
            assert_eq!(close_selected_window(&body).unwrap_err().0, 400);
        }
    }
}

fn focus_window(raw: &str) -> ActionResult {
    let address: usize = raw.trim().parse().map_err(|_| (400, "geçersiz pencere".to_string()))?;
    let hwnd = address as Hwnd;
    if unsafe { IsWindow(hwnd) } == 0 { return Err((404, "pencere bulunamadı".into())); }
    unsafe {
        if IsIconic(hwnd) != 0 { ShowWindow(hwnd, 9); } else { ShowWindow(hwnd, 5); }
        keybd_event(0x12, 0, 0, 0);
        SetForegroundWindow(hwnd);
        keybd_event(0x12, 0, 2, 0);
    }
    Ok((200, json!({"status":"focused","hwnd":address as i64})))
}

fn tile_icon(action: &str) -> Result<Vec<u8>, String> {
    // Never interpret a request parameter as a file path.
    let names: &[&str] = match action {
        "steam" => &["Steam"],
        "spotify" => &["Spotify", "Spotify Music"],
        "obs" => &["OBS Studio", "OBS Studio (64bit)"],
        "firefox" => &["Firefox", "Mozilla Firefox"],
        "discord" => &["Discord"],
        "vscode" => &["Visual Studio Code"],
        "terminal" => &["Windows Terminal", "Windows PowerShell"],
        "obsidian" => &["Obsidian"],
        "tlauncher" => &["TLauncher"],
        "wallpaper_engine" => &["Wallpaper Engine"],
        "t3code" => &["T3 Code"],
        _ => return Err("unknown tile".into()),
    };
    for app in installed_app_shortcuts() {
        let id = str_field(&app, "id");
        if id.len() == 16 && id.bytes().all(|c| c.is_ascii_hexdigit())
            && names.iter().any(|n| n.eq_ignore_ascii_case(str_field(&app, "name")))
        {
            if let Ok(icon) = installed_app_icon(id) {
                return Ok(icon);
            }
        }
    }
    let exe = match action {
        "steam" => steam::roots().into_iter().map(|p| p.join("steam.exe")).find(|p| p.is_file()),
        "spotify" => spotify_exe(),
        _ => resolve_action(&load_config(), action)
            .filter(|a| str_field(a, "kind") == "executable")
            .map(|a| PathBuf::from(expand_env_vars(str_field(&a, "target")))),
    }.ok_or("no executable")?;
    if !exe.is_absolute() || !exe.is_file() || !exe.extension().is_some_and(|e| e.eq_ignore_ascii_case("exe")) {
        return Err("invalid executable".into());
    }
    extract_icon(&exe)
}

fn game_icon(id: &str) -> Result<Vec<u8>, String> {
    if id.is_empty() || id.len() > 10 || !id.bytes().all(|c| c.is_ascii_digit()) {
        return Err("invalid game".into());
    }
    for root in steam::roots() {
        let dir = root.join("appcache").join("librarycache").join(id);
        for entry in std::fs::read_dir(dir).into_iter().flatten().flatten() {
            let path = entry.path();
            let stem = path.file_stem().and_then(|s| s.to_str()).unwrap_or("");
            if stem.len() == 40 && stem.bytes().all(|c| c.is_ascii_hexdigit())
                && path.extension().is_some_and(|s| s == "jpg")
                && entry.metadata().is_ok_and(|m| m.len() <= 524288)
            {
                if let Ok(data) = std::fs::read(path) {
                    if data.starts_with(&[0xff, 0xd8]) { return Ok(data); }
                }
            }
        }
    }
    Err("no cached game icon".into())
}

fn installed_app_icon(id: &str) -> Result<Vec<u8>, String> {
    use std::collections::VecDeque;
    use std::time::Instant;
    type Icons = VecDeque<(String, Instant, Vec<u8>)>;
    static CACHE: OnceLock<Mutex<Icons>> = OnceLock::new();
    let cache = CACHE.get_or_init(|| Mutex::new(VecDeque::new()));
    if let Ok(icons) = cache.lock() {
        if let Some((_, _, data)) = icons.iter().rev().find(|(key, at, _)|
            key == id && at.elapsed() < Duration::from_secs(300)) {
            return Ok(data.clone());
        }
    }
    // Never hold the lock during disk access or nested tile lookups.
    let data = load_app_icon(id)?;
    if data.len() <= 65536 {
        if let Ok(mut icons) = cache.lock() {
            if icons.len() >= 128 { icons.pop_front(); }
            icons.push_back((id.to_owned(), Instant::now(), data.clone()));
        }
    }
    Ok(data)
}

fn load_app_icon(id: &str) -> Result<Vec<u8>, String> {
    if let Some(action) = id.strip_prefix("tile:") { return tile_icon(action); }
    if let Some(game) = id.strip_prefix("steam:") { return game_icon(game); }
    if id.len() != 16 || !id.bytes().all(|byte| byte.is_ascii_hexdigit()) { return Err("invalid app id".into()); }
    let mut shortcut = None;
    for (root, max_depth, _) in shortcut_roots() {
        let mut stack = vec![(root, 0usize)];
        while let Some((dir, depth)) = stack.pop() {
            for entry in std::fs::read_dir(dir).into_iter().flatten().flatten() {
                let path = entry.path();
                if path.is_dir() {
                    if depth < max_depth {
                        stack.push((path, depth + 1));
                    }
                    continue;
                }
                let mut hasher = DefaultHasher::new();
                path.to_string_lossy().to_lowercase().hash(&mut hasher);
                if format!("{:016x}", hasher.finish()) == id {
                    shortcut = Some(path);
                    break;
                }
            }
            if shortcut.is_some() {
                break;
            }
        }
        if shortcut.is_some() {
            break;
        }
    }
    let shortcut = shortcut.ok_or("app not found")?;
    extract_icon(&shortcut)
}

fn extract_icon(shortcut: &Path) -> Result<Vec<u8>, String> {
    use base64::{Engine, engine::general_purpose::STANDARD};
    let path64 = STANDARD.encode(shortcut.to_string_lossy().as_bytes());
    let script = include_str!("app-icon.ps1").replace("PATH_BASE64", &path64);
    let encoded = STANDARD.encode(script.encode_utf16().flat_map(u16::to_le_bytes).collect::<Vec<_>>());
    let output = silent_command("powershell.exe")
        .args(["-NoProfile", "-NonInteractive", "-WindowStyle", "Hidden", "-EncodedCommand", &encoded])
        .output().map_err(|e| e.to_string())?;
    if !output.status.success() || !output.stdout.starts_with(b"\x89PNG") {
        return Err("icon unavailable".into());
    }
    Ok(output.stdout)
}

// ------------------------------------------------------------------ HTTP sunucusu

struct Request {
    method: String,
    path: String,
    query: String,
    body: Vec<u8>,
    close: bool,
    authorization: Option<String>,
}

fn configured_token() -> Option<String> {
    // Token yalnızca çalışma zamanı ortamından okunur; atanmamışsa kapalı kalır.
    let token = std::env::var(TOKEN_ENV)
        .ok()
        .filter(|v| !v.is_empty())
        .or_else(|| std::env::var(LEGACY_TOKEN_ENV).ok().filter(|v| !v.is_empty()))
        .unwrap_or_default();
    if token.is_empty() {
        None
    } else {
        Some(token)
    }
}

fn token_matches(request: &Request, expected: &str) -> bool {
    let presented = request
        .authorization
        .as_deref()
        .and_then(|header| header.strip_prefix(BEARER_PREFIX))
        .unwrap_or("");
    // Sabit zamanlı karşılaştırma: önce uzunluk kontrolü, sonra tüm baytların
    // XOR ile biriktirilmesi. Yeni bağımlılık gerektirmez; boş/eksik token
    // (uzunluk uyuşmadığından) reddedilir.
    let presented = presented.as_bytes();
    let expected = expected.as_bytes();
    if presented.len() != expected.len() {
        return false;
    }
    let mut diff = 0u8;
    for (a, b) in presented.iter().zip(expected.iter()) {
        diff |= *a ^ *b;
    }
    diff == 0
}

fn percent_decode(input: &str) -> String {
    let bytes = input.as_bytes();
    let mut out: Vec<u8> = Vec::with_capacity(bytes.len());
    let mut i = 0;
    while i < bytes.len() {
        if bytes[i] == b'%' && i + 2 < bytes.len() {
            if let Ok(value) = u8::from_str_radix(
                std::str::from_utf8(&bytes[i + 1..i + 3]).unwrap_or(""),
                16,
            ) {
                out.push(value);
                i += 3;
                continue;
            }
        }
        out.push(bytes[i]);
        i += 1;
    }
    String::from_utf8_lossy(&out).into_owned()
}

fn read_request(reader: &mut BufReader<TcpStream>) -> Option<Request> {
    let mut request_line = String::new();
    loop {
        request_line.clear();
        match reader.read_line(&mut request_line) {
            Ok(0) => return None,
            Ok(_) => {}
            Err(_) => return None,
        }
        if request_line.trim().is_empty() {
            continue; // boş satırları atla
        }
        break;
    }
    let mut parts = request_line.split_whitespace();
    let method = parts.next()?.to_string();
    let target = parts.next()?.to_string();
    let version = parts.next().unwrap_or("HTTP/1.0").to_string();

    let mut content_length: usize = 0;
    let mut close = version == "HTTP/1.0";
    let mut authorization: Option<String> = None;
    loop {
        let mut line = String::new();
        match reader.read_line(&mut line) {
            Ok(0) => return None,
            Ok(_) => {}
            Err(_) => return None,
        }
        let trimmed = line.trim_end();
        if trimmed.is_empty() {
            break;
        }
        if let Some((name, value)) = trimmed.split_once(':') {
            let name = name.trim().to_ascii_lowercase();
            let value = value.trim();
            if name == "content-length" {
                content_length = value.parse().unwrap_or(0);
            } else if name == "connection" && value.eq_ignore_ascii_case("close") {
                close = true;
            } else if name == "authorization" {
                authorization = Some(value.to_string());
            }
        }
    }
    if content_length > 1024 * 1024 {
        return None;
    }
    let mut body = vec![0u8; content_length];
    if content_length > 0 && reader.read_exact(&mut body).is_err() {
        return None;
    }
    let mut parts = target.splitn(2, '?');
    let path = parts.next().unwrap_or("").to_string();
    let query = parts.next().unwrap_or("").to_string();
    Some(Request {
        method,
        path,
        query,
        body,
        close,
        authorization,
    })
}

fn body_json(request: &Request) -> Value {
    serde_json::from_slice(&request.body).unwrap_or(Value::Null)
}

fn int_field(value: &Value, key: &str, default: i64) -> i64 {
    value
        .get(key)
        .and_then(|v| v.as_i64())
        .unwrap_or(default)
}

fn friendly_process_name(process: &str) -> String {
    let lower = process.to_ascii_lowercase();
    let known: &[(&str, &str)] = &[
        ("discord.exe", "Discord"), ("obs64.exe", "OBS Studio"), ("firefox.exe", "Firefox"),
        ("code.exe", "VS Code"), ("obsidian.exe", "Obsidian"), ("tlauncher.exe", "TLauncher"),
        ("steam.exe", "Steam"), ("spotify.exe", "Spotify"), ("chrome.exe", "Chrome"), ("msedge.exe", "Edge"),
        ("explorer.exe", "Dosya Gezgini"), ("windowsterminal.exe", "Terminal"),
        ("powershell.exe", "PowerShell"), ("pwsh.exe", "PowerShell"), ("cmd.exe", "Komut İstemi"),
        ("studio64.exe", "Android Studio"), ("wallpaper64.exe", "Wallpaper Engine"),
        ("t3 code (beta).exe", "T3 Code"),
        ("animexix.exe", "AnimeciX"), ("winrar.exe", "WinRAR"), ("settings.exe", "Ayarlar"),
        ("systemsettings.exe", "Ayarlar"), ("applicationframehost.exe", "Ayarlar"),
        ("steamwebhelper.exe", "Steam"), ("taskmgr.exe", "Görev Yöneticisi"),
    ];
    for (key, label) in known {
        if lower == *key { return (*label).to_string(); }
    }
    process.trim_end_matches(".exe").to_string()
}

#[repr(C)]
struct Rect { left: i32, top: i32, right: i32, bottom: i32 }

fn window_process_name(pid: u32) -> Option<String> {
    const PROCESS_QUERY_LIMITED_INFORMATION: u32 = 0x1000;
    let mut path = [0u16; 1024];
    let mut len = path.len() as u32;
    unsafe {
        let handle = OpenProcess(PROCESS_QUERY_LIMITED_INFORMATION, 0, pid);
        if handle.is_null() { return None; }
        let ok = QueryFullProcessImageNameW(handle, 0, path.as_mut_ptr(), &mut len);
        CloseHandle(handle);
        if ok == 0 { return None; }
    }
    let full = String::from_utf16_lossy(&path[..len as usize]);
    Some(Path::new(&full).file_name()?.to_string_lossy().into_owned())
}

fn running_apps() -> Value {
    let mut pid_names = std::collections::HashMap::<u32, String>::new();
    struct Context { windows: Vec<(Hwnd, u32, String, i64)> }
    extern "system" fn collect(hwnd: Hwnd, lparam: isize) -> i32 {
        unsafe {
            if IsWindowVisible(hwnd) == 0 { return 1; }
            let len = GetWindowTextLengthW(hwnd);
            if len <= 0 { return 1; }
            let mut buffer = vec![0u16; len as usize + 1];
            let count = GetWindowTextW(hwnd, buffer.as_mut_ptr(), buffer.len() as i32);
            if count <= 0 { return 1; }
            let title = String::from_utf16_lossy(&buffer[..count as usize]);
            if title.trim().is_empty() || title == "Program Manager" { return 1; }
            let mut rect = Rect { left: 0, top: 0, right: 0, bottom: 0 };
            let area = if GetWindowRect(hwnd, &mut rect) != 0 {
                (rect.right - rect.left).max(0) as i64 * (rect.bottom - rect.top).max(0) as i64
            } else { 0 };
            let mut pid = 0u32;
            GetWindowThreadProcessId(hwnd, &mut pid);
            let context = &mut *(lparam as *mut Context);
            context.windows.push((hwnd, pid, title, area));
        }
        1
    }
    let mut context = Context { windows: Vec::new() };
    unsafe { EnumWindows(collect, &mut context as *mut Context as isize); }
    let mut apps: Vec<Value> = Vec::new();
    let mut areas: Vec<i64> = Vec::new();
    let mut best: std::collections::HashMap<String, usize> = std::collections::HashMap::new();
    const IGNORE: &[&str] = &["textinputhost.exe", "shellexperiencehost.exe", "searchhost.exe",
        "startmenuexperiencehost.exe", "runtimebroker.exe", "dwm.exe", "sihost.exe", "ctfmon.exe"];
    for (hwnd, pid, title, area) in context.windows {
        if pid == std::process::id() || pid == 0 { continue; }
        let process = pid_names.entry(pid).or_insert_with(||
            window_process_name(pid).unwrap_or_else(|| format!("PID {pid}"))
        ).clone();
        if IGNORE.contains(&process.to_ascii_lowercase().as_str()) { continue; }
        let name = friendly_process_name(&process);
        let entry = json!({ "name": name, "process": process, "pid": pid, "hwnd": hwnd as i64, "title": title });
        if let Some(&idx) = best.get(&name) {
            if area > areas[idx] {
                apps[idx] = entry;
                areas[idx] = area;
            }
        } else {
            best.insert(name, apps.len());
            apps.push(entry);
            areas.push(area);
        }
    }
    apps.sort_by(|a, b| a["name"].as_str().unwrap_or("").to_ascii_lowercase()
        .cmp(&b["name"].as_str().unwrap_or("").to_ascii_lowercase()));
    json!({ "count": apps.len(), "apps": apps })
}

fn handle(request: &Request) -> (u16, Value) {
    let path = request.path.as_str();
    match (request.method.as_str(), path) {
        ("GET", "/health") => (200, json!({ "status": "ok" })),
        ("GET", "/pair/info") => {
            let config = load_config();
            let port = configured_port(&config);
            let discovery_port = configured_discovery_port(&config, port);
            let name = std::env::var("COMPUTERNAME").unwrap_or_default();
            (
                200,
                json!({
                    "app": "phone-pc-bridge",
                    "version": 1,
                    "name": name,
                    "port": port,
                    "discoveryPort": discovery_port,
                    "addresses": local_ipv4_addresses(),
                }),
            )
        }
        ("GET", "/status") => {
            let mut status = json!({
                "status": "ok",
                "nowPlaying": get_foreground_window_title(),
            });
            if let (Value::Object(map), Value::Object(media)) = (&mut status, get_media_status()) {
                for (key, value) in media { map.insert(key, value); }
            }
            if let (Value::Object(map), Value::Object(extra)) = (&mut status, get_system_status())
            {
                for (key, value) in extra {
                    map.insert(key, value);
                }
            }
            (200, status)
        }
        ("GET", "/apps") => (200, json!({"apps": installed_app_shortcuts()})),
        ("GET", "/running-apps") => (200, running_apps()),
        ("GET", "/volume") => volume_response(),
        ("PUT", "/volume") => {
            let payload = body_json(request);
            let endpoint = payload
                .get("endpoint")
                .and_then(|v| v.as_str())
                .unwrap_or("");
            if endpoint != "output" && endpoint != "input" {
                (400, json!({ "error": "endpoint must be output or input" }))
            } else if let Some(value) = payload.get("volume").and_then(|v| v.as_f64()) {
                match write_endpoint_volume(value, endpoint == "input") {
                    Ok(result) => (
                        200,
                        json!({
                            "endpoint": endpoint,
                            "volume": result.get("volume").cloned().unwrap_or(json!(0)),
                            "muted": result.get("muted").cloned().unwrap_or(json!(false)),
                            "available": true,
                        }),
                    ),
                    Err(error) => (503, json!({ "error": error })),
                }
            } else {
                (400, json!({ "error": "volume must be a number" }))
            }
        }
        ("GET", "/obs/scenes") => obs::get_scenes(),
        ("POST", "/mouse/move") => {
            let payload = body_json(request);
            let dx = int_field(&payload, "dx", 0).clamp(-500, 500) as i32;
            let dy = int_field(&payload, "dy", 0).clamp(-1000, 1000) as i32;
            mouse_move_relative(dx, dy);
            (200, json!({ "status": "ok", "dx": dx, "dy": dy }))
        }
        ("POST", "/mouse/click") => {
            let payload = body_json(request);
            let button = payload
                .get("button")
                .and_then(|v| v.as_str())
                .unwrap_or("left")
                .to_lowercase();
            match mouse_click(&button) {
                Ok(()) => (200, json!({ "status": "ok", "button": button })),
                Err(error) => (400, json!({ "error": error })),
            }
        }
        ("POST", "/mouse/scroll") => {
            let payload = body_json(request);
            let delta = int_field(&payload, "delta", 0).clamp(-10, 10) as i32;
            mouse_scroll(delta);
            (200, json!({ "status": "ok", "delta": delta }))
        }
        ("POST", "/keyboard/key") => {
            let payload = body_json(request);
            if let Some(keys) = payload.get("keys").and_then(|v| v.as_array()) {
                let names: Vec<String> = keys
                    .iter()
                    .filter_map(|v| v.as_str().map(|s| s.to_string()))
                    .collect();
                if names.is_empty() {
                    (400, json!({ "error": "keys must not be empty" }))
                } else {
                    match send_hotkey(&names) {
                        Ok(()) => (200, json!({ "status": "ok", "keys": names })),
                        Err(error) => (400, json!({ "error": error })),
                    }
                }
            } else if let Some(key) = payload.get("key").and_then(|v| v.as_str()) {
                let result = if key.contains('+') {
                    let names: Vec<String> =
                        key.split('+').map(|s| s.trim().to_string()).collect();
                    send_hotkey(&names)
                } else {
                    press_named_key(key)
                };
                match result {
                    Ok(()) => (200, json!({ "status": "ok", "key": key })),
                    Err(error) => (400, json!({ "error": error })),
                }
            } else {
                (400, json!({ "error": "key or keys is required" }))
            }
        }
        ("POST", "/keyboard/text") => {
            let payload = body_json(request);
            match payload.get("text").and_then(|v| v.as_str()) {
                Some(text) => {
                    if text.chars().count() > 2000 {
                        (400, json!({ "error": "text is too long" }))
                    } else {
                        match type_text(text) {
                            Ok(count) => (200, json!({ "status": "ok", "chars": count })),
                            Err(error) => (500, json!({ "error": error })),
                        }
                    }
                }
                None => (400, json!({ "error": "text is required" })),
            }
        }
        ("POST", "/open-url") => {
            let payload = body_json(request);
            let url = payload.get("url").and_then(|v| v.as_str()).unwrap_or("");
            match open_url_action(url) {
                Ok((status, body)) => (status, body),
                Err((status, error)) => (status, json!({ "error": error })),
            }
        }
        _ if request.method == "POST" && path.starts_with("/launch/") => {
            let name = percent_decode(&path["/launch/".len()..]);
            match launch_action(&name) {
                Ok((status, payload)) => (status, payload),
                Err((status, error)) => (status, json!({ "error": error })),
            }
        }
        _ if request.method == "POST" && path.starts_with("/launch-installed/") => {
            match launch_installed_app(&path["/launch-installed/".len()..]) {
                Ok((status, payload)) => (status, payload),
                Err((status, error)) => (status, json!({"error": error})),
            }
        }
        _ if request.method == "POST" && path.starts_with("/focus/") => {
            match focus_window(&path["/focus/".len()..]) {
                Ok((status, payload)) => (status, payload),
                Err((status, error)) => (status, json!({ "error": error })),
            }
        }
        ("POST", "/close-window") => {
            match close_selected_window(&body_json(request)) {
                Ok(response) => response,
                Err((status, error)) => (status, json!({ "error": error })),
            }
        }
        // Older Android clients only send a PID. Resolve it against the same visible list.
        _ if request.method == "POST" && path.starts_with("/close-pid/") => {
            let pid = path["/close-pid/".len()..].parse::<u32>().unwrap_or(0);
            match close_window(pid, None) {
                Ok((status, payload)) => (status, payload),
                Err((status, error)) => (status, json!({ "error": error })),
            }
        }
        _ if request.method == "POST" && path.starts_with("/close/") => {
            let name = percent_decode(&path["/close/".len()..]);
            match close_app(&name) {
                Ok((status, payload)) => (status, payload),
                Err((status, error)) => (status, json!({ "error": error })),
            }
        }
        _ if request.method == "POST" && path.starts_with("/obs/scene/") => {
            let scene = percent_decode(&path["/obs/scene/".len()..]);
            obs::set_scene(&scene)
        }
        _ => (404, json!({ "error": "not found" })),
    }
}

fn status_text(code: u16) -> &'static str {
    match code {
        200 => "OK",
        401 => "Unauthorized",
        400 => "Bad Request",
        404 => "Not Found",
        500 => "Internal Server Error",
        503 => "Service Unavailable",
        _ => "OK",
    }
}

fn write_response(writer: &mut TcpStream, code: u16, payload: &Value, close: bool) -> bool {
    let body = serde_json::to_vec(payload).unwrap_or_default();
    let head = format!(
        "HTTP/1.1 {} {}\r\n\
         Content-Type: application/json; charset=utf-8\r\n\
         Content-Length: {}\r\n\
         Cache-Control: no-store\r\n\
         Connection: {}\r\n\
         \r\n",
        code,
        status_text(code),
        body.len(),
        if close { "close" } else { "keep-alive" }
    );
    writer.write_all(head.as_bytes()).is_ok()
        && writer.write_all(&body).is_ok()
        && writer.flush().is_ok()
}

fn write_binary_response(
    writer: &mut TcpStream,
    code: u16,
    content_type: &str,
    body: &[u8],
    close: bool,
) -> bool {
    let head = format!(
        "HTTP/1.1 {} {}\r\n\
         Content-Type: {}\r\n\
         Content-Length: {}\r\n\
         Cache-Control: no-store\r\n\
         Connection: {}\r\n\
         \r\n",
        code,
        status_text(code),
        content_type,
        body.len(),
        if close { "close" } else { "keep-alive" }
    );
    writer.write_all(head.as_bytes()).is_ok()
        && writer.write_all(body).is_ok()
        && writer.flush().is_ok()
}

fn query_u32(query: &str, key: &str, default: u32) -> u32 {
    for pair in query.split('&') {
        if let Some((k, v)) = pair.split_once('=') {
            if k == key {
                if let Ok(parsed) = v.parse::<u32>() {
                    return parsed;
                }
            }
        }
    }
    default
}

fn is_authorized(request: &Request) -> bool {
    match configured_token() {
        Some(expected) => token_matches(request, &expected),
        None => true,
    }
}

fn write_html_response(writer: &mut TcpStream, code: u16, html: &str, close: bool) -> bool {
    let body = html.as_bytes();
    let head = format!(
        "HTTP/1.1 {} {}\r\n\
         Content-Type: text/html; charset=utf-8\r\n\
         Content-Length: {}\r\n\
         Cache-Control: no-store\r\n\
         Connection: {}\r\n\
         \r\n",
        code,
        status_text(code),
        body.len(),
        if close { "close" } else { "keep-alive" }
    );
    writer.write_all(head.as_bytes()).is_ok()
        && writer.write_all(body).is_ok()
        && writer.flush().is_ok()
}

fn handle_connection(stream: TcpStream) {
    let allowed = stream.peer_addr().ok().map(|address| match address.ip() {
        IpAddr::V4(ip) => {
            ip.is_loopback() || ip.is_private() || ip.is_link_local()
        }
        IpAddr::V6(ip) => ip.is_loopback(),
    }).unwrap_or(false);
    if !allowed { return; }
    // Küçük istek/yanıtlarda Nagle gecikmesini kapat.
    let _ = stream.set_nodelay(true);
    let _ = stream.set_read_timeout(Some(Duration::from_secs(60)));
    let mut writer = match stream.try_clone() {
        Ok(writer) => writer,
        Err(_) => return,
    };
    let mut reader = BufReader::new(stream);
    loop {
        let request = match read_request(&mut reader) {
            Some(request) => request,
            None => break,
        };
        let close = request.close;
        // Sunucu tokeni atanmamışsa hiçbir uç açılmaz (fail closed).
        if request.method == "GET" && (request.path == "/pair" || request.path == "/pair.html") {
            let config = load_config();
            let port = configured_port(&config);
            let discovery_port = configured_discovery_port(&config, port);
            let html = pair_page(port, discovery_port);
            if !write_html_response(&mut writer, 200, &html, close) || close {
                break;
            }
            continue;
        }
        let public = request.method == "GET"
            && (request.path == "/health" || request.path == "/pair/info");
        if !public && !is_authorized(&request) {
            let err = json!({ "error": "unauthorized" });
            if !write_response(&mut writer, 401, &err, close) || close {
                break;
            }
            continue;
        }
        if request.method == "GET" && request.path.starts_with("/app-icon/") {
            match installed_app_icon(&request.path["/app-icon/".len()..]) {
                Ok(data) => {
                    let mime = if data.starts_with(&[0xff, 0xd8]) { "image/jpeg" } else { "image/png" };
                    if !write_binary_response(&mut writer, 200, mime, &data, close) || close { break; }
                }
                Err(_) => { let err = json!({"error":"icon unavailable"}); if !write_response(&mut writer, 404, &err, close) || close { break; } }
            }
            continue;
        }
        let (code, payload) = handle(&request);
        if !write_response(&mut writer, code, &payload, close) || close {
            break;
        }
    }
}

fn adb_candidates() -> Vec<PathBuf> {
    let mut candidates = vec![PathBuf::from("adb")];
    if let Ok(local) = std::env::var("LOCALAPPDATA") {
        candidates.push(
            PathBuf::from(local)
                .join("Android")
                .join("Sdk")
                .join("platform-tools")
                .join("adb.exe"),
        );
    }
    candidates
}

// Telefon USB ile bağlıyken adb reverse kurar: telefondaki localhost:8765
// bu sunucuya USB üzerinden ulaşır. Cihaz yoksa sessizce başarısız olur.
fn adb_reverse_loop(port: u16) {
    let spec = format!("tcp:{port}");
    let mut announced = false;
    loop {
        let mut success = false;
        for candidate in adb_candidates() {
            let result = silent_command(&candidate)
                .args(["reverse", &spec, &spec])
                .stdout(Stdio::null())
                .stderr(Stdio::null())
                .status();
            if let Ok(status) = result {
                if status.success() {
                    success = true;
                    break;
                }
            }
        }
        if success && !announced {
            println!("ADB reverse aktif: {spec} -> PC:{port}");
            let _ = std::io::stdout().flush();
            announced = true;
        } else if !success {
            announced = false;
        }
        std::thread::sleep(Duration::from_secs(15));
    }
}

// Telefon aynı ağdayken (Wi-Fi veya USB bağlama) broadcast ile PC'yi bulur.
// Yanıtın kaynak adresi, ilgili arayüzdeki PC adresidir; bu yüzden QR'a
// gerek kalmadan doğru adres (örn. tethering adresi) kendiliğinden gelir.
fn discovery_loop(port: u16, discovery_port: u16) {
    let socket = match UdpSocket::bind(("0.0.0.0", discovery_port)) {
        Ok(socket) => socket,
        Err(error) => {
            eprintln!("UDP keşif portu {discovery_port} açılamadı: {error}");
            return;
        }
    };
    let name = std::env::var("COMPUTERNAME").unwrap_or_default();
    let mut buffer = [0u8; 1024];
    loop {
        match socket.recv_from(&mut buffer) {
            Ok((len, source)) => {
                let message = String::from_utf8_lossy(&buffer[..len]);
                if message.contains(DISCOVERY_MESSAGE) {
                    let payload = json!({
                        "app": "phone-pc-bridge",
                        "version": 1,
                        "port": port,
                        "discoveryPort": discovery_port,
                        "name": name,
                    })
                    .to_string();
                    let _ = socket.send_to(payload.as_bytes(), source);
                }
            }
            Err(_) => std::thread::sleep(Duration::from_millis(100)),
        }
    }
}

fn main() {
    // Prime the first CPU sample without blocking the first status request.
    CPU_SAMPLE.lock().unwrap().replace(cpu_times());
    // T3 Code and other Electron hosts may inject this flag into child
    // processes. Leaving it set makes Electron apps such as Antigravity run
    // in Node mode and exit without opening their UI when launched by us.
    std::env::remove_var("ELECTRON_RUN_AS_NODE");
    let config = load_config();
    let host = str_field(&config, "host");
    let host = if host.is_empty() { "0.0.0.0" } else { host };
    let mut port = configured_port(&config);
    let listener = match TcpListener::bind((host, port)) {
        Ok(l) => l,
        Err(_) => {
            let mut bound = None;
            for candidate in (port + 1)..=(port + 20) {
                if let Ok(l) = TcpListener::bind((host, candidate)) {
                    port = candidate;
                    bound = Some(l);
                    break;
                }
            }
            match bound {
                Some(l) => l,
                None => {
                    ui::show_error("Phone PC Bridge", &format!("Port {port} ve yedek portlar açılamadı."));
                    return;
                }
            }
        }
    };
    let discovery_port = configured_discovery_port(&config, port);
    println!("Phone PC Bridge (Rust) listening on http://{host}:{port} config={}", config_path().display());
    let addrs = local_ipv4_addresses();
    if addrs.is_empty() {
        println!("Eşleştirme (QR): http://127.0.0.1:{port}/pair (UDP keşif: {discovery_port})");
    } else {
        for ip in &addrs {
            println!("Eşleştirme (QR): http://{ip}:{port}/pair");
        }
        println!("UDP keşif portu: {discovery_port}");
    }
    let _ = std::io::stdout().flush();
    std::thread::spawn(media_status_loop);
    std::thread::spawn(move || adb_reverse_loop(port));
    std::thread::spawn(move || discovery_loop(port, discovery_port));
    std::thread::spawn(move || {
        for stream in listener.incoming() {
            match stream {
                Ok(stream) => {
                    std::thread::spawn(move || handle_connection(stream));
                }
                Err(_) => continue,
            }
        }
    });
    let pc_name = std::env::var("COMPUTERNAME").unwrap_or_else(|_| "PC".to_string());
    let ui_addrs = if addrs.is_empty() {
        vec!["127.0.0.1".to_string()]
    } else {
        addrs
    };
    ui::run_window(port, discovery_port, pc_name, ui_addrs);
}

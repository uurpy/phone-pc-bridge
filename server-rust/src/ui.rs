use qrcode::{Color, QrCode};
use std::sync::Mutex;
use windows::core::w;
use windows::Win32::Foundation::{COLORREF, HWND, LPARAM, LRESULT, POINT, RECT, WPARAM};
use windows::Win32::Graphics::Gdi::{
    BeginPaint, CreateFontW, CreateSolidBrush, DeleteObject, DrawTextW, EndPaint, FillRect,
    InvalidateRect, SelectObject, SetBkMode, SetTextColor, DT_CENTER, DT_LEFT, DT_SINGLELINE,
    DT_WORDBREAK, FONT_CHARSET, FONT_CLIP_PRECISION, FONT_OUTPUT_PRECISION, FONT_QUALITY, HBRUSH,
    HDC, PAINTSTRUCT, TRANSPARENT,
};
use windows::Win32::System::LibraryLoader::GetModuleHandleW;
use windows::Win32::UI::Shell::{
    Shell_NotifyIconW, NIF_INFO, NIM_MODIFY, NIF_ICON, NIF_MESSAGE, NIF_TIP, NIM_ADD, NIM_DELETE, NOTIFYICONDATAW,
};
use windows::Win32::UI::WindowsAndMessaging::{
    GetDlgItem, FindWindowW, PostMessageW, SetWindowTextW, SetTimer, WM_TIMER, MB_YESNO, IDYES, AppendMenuW, CreatePopupMenu, CreateWindowExW, DefWindowProcW, DestroyMenu, DispatchMessageW,
    GetCursorPos, GetMessageW, LoadCursorW, LoadIconW, MessageBoxW, PostQuitMessage,
    RegisterClassW, SetForegroundWindow, ShowWindow, TrackPopupMenu, TranslateMessage,
    BS_PUSHBUTTON, CW_USEDEFAULT, HMENU, IDC_ARROW, IDI_APPLICATION, MB_ICONERROR, MB_OK,
    MF_STRING, MSG, SW_HIDE, SW_SHOW, TPM_BOTTOMALIGN, TPM_LEFTALIGN, WM_APP, WM_CLOSE, WM_COMMAND,
    WM_CREATE, WM_DESTROY, WM_LBUTTONDBLCLK, WM_LBUTTONUP, WM_PAINT, WM_RBUTTONUP, WNDCLASSW,
    WS_CAPTION, WS_CHILD, WS_MINIMIZEBOX, WS_OVERLAPPED, WS_SYSMENU, WS_VISIBLE,
};

const WM_TRAYICON: u32 = WM_APP + 1;
const ID_TRAY_OPEN: usize = 1001;
const ID_TRAY_EXIT: usize = 1002;
const ID_BTN_NEXT_IP: usize = 2001;
const ID_BTN_TRAY: usize = 2002;
const ID_BTN_PAIR: usize = 2003;
const ID_BTN_REVOKE: usize = 2005;
const ID_STARTUP: usize = 2006;
const ID_UPDATE: usize = 2007;
const ID_BTN_EXIT: usize = 2004;

struct UiState {
    port: u16,
    discovery_port: u16,
    pc_name: String,
    addresses: Vec<String>,
    selected_idx: usize,
}

static UI_STATE: Mutex<Option<UiState>> = Mutex::new(None);

fn to_wide_null(s: &str) -> Vec<u16> {
    s.encode_utf16().chain(std::iter::once(0)).collect()
}

fn current_endpoint_and_payload() -> (String, String, String, u16, u16, usize) {
    let guard = UI_STATE.lock().unwrap();
    if let Some(st) = guard.as_ref() {
        let ip = st
            .addresses
            .get(st.selected_idx)
            .cloned()
            .unwrap_or_else(|| "127.0.0.1".to_string());
        let payload = super::security().payload(&ip, st.port);
        (
            ip,
            payload,
            st.pc_name.clone(),
            st.port,
            st.discovery_port,
            st.addresses.len(),
        )
    } else {
        (
            "127.0.0.1".to_string(),
            String::new(),
            "PC".to_string(),
            8765,
            8766,
            1,
        )
    }
}

pub fn restore_existing() -> bool {
    unsafe {
        if let Ok(window) = FindWindowW(w!("PhonePcBridgeWindowClass"), w!("Phone PC Bridge")) {
            if !super::startup::requested() {
                let _ = PostMessageW(Some(window), WM_COMMAND, WPARAM(ID_TRAY_OPEN), LPARAM(0));
            }
            return true;
        }
    }
    false
}

fn startup_label() -> &'static str {
    if super::startup::enabled() {"Windows ile başlat · Açık"} else {"Windows ile başlat · Kapalı"}
}

unsafe fn label(hwnd: HWND, id: usize, text: &str) {
    if let Ok(button) = GetDlgItem(Some(hwnd), id as i32) {
        let wide = to_wide_null(text);
        let _ = SetWindowTextW(button,windows::core::PCWSTR(wide.as_ptr()));
    }
}

unsafe fn check_update(hwnd: HWND, manual: bool) {
    super::update::start(manual);
    let (text, notify, exit) = super::update::status();
    if exit {
        remove_tray_icon(hwnd);
        std::process::exit(0);
    }
    label(hwnd,ID_UPDATE,&text);
    if notify {
        let mut nid = NOTIFYICONDATAW::default();
        nid.cbSize = std::mem::size_of::<NOTIFYICONDATAW>() as u32;
        nid.hWnd=hwnd;
        nid.uID=1;
        nid.uFlags=NIF_INFO;
        let title=to_wide_null("PC Bridge güncellemesi var");
        let body=to_wide_null("Yüklemek için PC Bridge penceresindeki Güncelle düğmesine bas.");
        nid.szInfoTitle[..title.len()].copy_from_slice(&title);
        nid.szInfo[..body.len()].copy_from_slice(&body);
        let _=Shell_NotifyIconW(NIM_MODIFY,&nid);
    }
}

unsafe fn add_tray_icon(hwnd: HWND) {
    let mut nid = NOTIFYICONDATAW::default();
    nid.cbSize = std::mem::size_of::<NOTIFYICONDATAW>() as u32;
    nid.hWnd = hwnd;
    nid.uID = 1;
    nid.uFlags = NIF_MESSAGE | NIF_ICON | NIF_TIP;
    nid.uCallbackMessage = WM_TRAYICON;
    nid.hIcon = LoadIconW(None, IDI_APPLICATION).unwrap_or_default();
    let tip = to_wide_null("Phone PC Bridge (Aktif)");
    let len = tip.len().min(nid.szTip.len());
    nid.szTip[..len].copy_from_slice(&tip[..len]);
    let _ = Shell_NotifyIconW(NIM_ADD, &nid);
}

unsafe fn remove_tray_icon(hwnd: HWND) {
    let mut nid = NOTIFYICONDATAW::default();
    nid.cbSize = std::mem::size_of::<NOTIFYICONDATAW>() as u32;
    nid.hWnd = hwnd;
    nid.uID = 1;
    let _ = Shell_NotifyIconW(NIM_DELETE, &nid);
}

unsafe fn create_button(
    parent: HWND,
    text: &str,
    id: usize,
    x: i32,
    y: i32,
    w_px: i32,
    h_px: i32,
) {
    let wide = to_wide_null(text);
    let _ = CreateWindowExW(
        Default::default(),
        w!("BUTTON"),
        windows::core::PCWSTR(wide.as_ptr()),
        WS_CHILD | WS_VISIBLE | windows::Win32::UI::WindowsAndMessaging::WINDOW_STYLE(BS_PUSHBUTTON as u32),
        x,
        y,
        w_px,
        h_px,
        Some(parent),
        Some(HMENU(id as *mut _)),
        None,
        None,
    );
}

unsafe fn draw_ui(_hwnd: HWND, hdc: HDC) {
    let (ip, payload, pc_name, port, discovery_port, addr_count) = current_endpoint_and_payload();

    let bg_brush: HBRUSH = CreateSolidBrush(COLORREF(0x00151312));
    let full_rect = RECT {
        left: 0,
        top: 0,
        right: 460,
        bottom: 670,
    };
    FillRect(hdc, &full_rect, bg_brush);
    let _ = DeleteObject(bg_brush.into());

    let _ = SetBkMode(hdc, TRANSPARENT);

    let title_font = CreateFontW(
        26, 0, 0, 0, 700, 0, 0, 0, FONT_CHARSET(1), FONT_OUTPUT_PRECISION(0),
        FONT_CLIP_PRECISION(0), FONT_QUALITY(0), 0, w!("Segoe UI"),
    );
    let body_font = CreateFontW(
        16, 0, 0, 0, 400, 0, 0, 0, FONT_CHARSET(1), FONT_OUTPUT_PRECISION(0),
        FONT_CLIP_PRECISION(0), FONT_QUALITY(0), 0, w!("Segoe UI"),
    );
    let bold_font = CreateFontW(
        18, 0, 0, 0, 600, 0, 0, 0, FONT_CHARSET(1), FONT_OUTPUT_PRECISION(0),
        FONT_CLIP_PRECISION(0), FONT_QUALITY(0), 0, w!("Segoe UI"),
    );

    let old_font = SelectObject(hdc, title_font.into());
    SetTextColor(hdc, COLORREF(0x00E9EFF4));
    let mut title_rect = RECT {
        left: 24,
        top: 20,
        right: 436,
        bottom: 54,
    };
    let mut title_w: Vec<u16> = "Phone PC Bridge".encode_utf16().collect();
    DrawTextW(hdc, &mut title_w, &mut title_rect, DT_LEFT | DT_SINGLELINE);

    SelectObject(hdc, body_font.into());
    SetTextColor(hdc, COLORREF(0x009BC467));
    let mut status_rect = RECT {
        left: 24,
        top: 56,
        right: 436,
        bottom: 80,
    };
    let status_str = format!(
        "TLS etkin  •  {pc_name}  •  UDP {discovery_port}"
    );
    let mut status_w: Vec<u16> = status_str.encode_utf16().collect();
    DrawTextW(hdc, &mut status_w, &mut status_rect, DT_LEFT | DT_SINGLELINE);

    SetTextColor(hdc, COLORREF(0x00949EA8));
    let mut hint_rect = RECT {
        left: 24,
        top: 84,
        right: 436,
        bottom: 124,
    };
    let mut hint_w: Vec<u16> =
        "Telefonda QR Tara’ya dokun. Kod tek kullanımlıktır ve 2 dakika geçerlidir. Kodu paylaşma."
            .encode_utf16()
            .collect();
    DrawTextW(hdc, &mut hint_w, &mut hint_rect, DT_LEFT | DT_WORDBREAK);

    // QR Code white card
    let qr_box = RECT {
        left: 90,
        top: 134,
        right: 370,
        bottom: 414,
    };
    let white_brush = CreateSolidBrush(COLORREF(0x00FFFFFF));
    FillRect(hdc, &qr_box, white_brush);
    let _ = DeleteObject(white_brush.into());

    if payload.is_empty() {
        SetTextColor(hdc, COLORREF(0x00101A20));
        let mut rect = RECT { left: 106, top: 245, right: 354, bottom: 345 };
        let mut text: Vec<u16> = "Yeni telefon bağlamak için Yeni QR düğmesine bas.".encode_utf16().collect();
        DrawTextW(hdc, &mut text, &mut rect, DT_CENTER | DT_WORDBREAK);
    } else if let Ok(code) = QrCode::new(payload.as_bytes()) {
        let modules = code.width() as i32;
        let colors = code.to_colors();
        let pad = 16;
        let avail = (qr_box.right - qr_box.left) - pad * 2;
        let cell = (avail / modules).max(2);
        let qr_px = cell * modules;
        let start_x = qr_box.left + ((qr_box.right - qr_box.left) - qr_px) / 2;
        let start_y = qr_box.top + ((qr_box.bottom - qr_box.top) - qr_px) / 2;
        let dark_brush = CreateSolidBrush(COLORREF(0x00111827));
        for y in 0..modules {
            for x in 0..modules {
                if colors[(y * modules + x) as usize] == Color::Dark {
                    let r = RECT {
                        left: start_x + x * cell,
                        top: start_y + y * cell,
                        right: start_x + (x + 1) * cell,
                        bottom: start_y + (y + 1) * cell,
                    };
                    FillRect(hdc, &r, dark_brush);
                }
            }
        }
        let _ = DeleteObject(dark_brush.into());
    }

    SelectObject(hdc, bold_font.into());
    SetTextColor(hdc, COLORREF(0x005B82D9));
    let mut addr_rect = RECT {
        left: 24,
        top: 426,
        right: 436,
        bottom: 454,
    };
    let addr_str = if addr_count > 1 {
        format!("Adres: {ip}:{port}  ({} ağ arayüzü)", addr_count)
    } else {
        format!("Adres: {ip}:{port}")
    };
    let mut addr_w: Vec<u16> = addr_str.encode_utf16().collect();
    DrawTextW(hdc, &mut addr_w, &mut addr_rect, DT_CENTER | DT_SINGLELINE);

    SelectObject(hdc, old_font);
    let _ = DeleteObject(title_font.into());
    let _ = DeleteObject(body_font.into());
    let _ = DeleteObject(bold_font.into());
}

unsafe extern "system" fn wnd_proc(
    hwnd: HWND,
    msg: u32,
    wparam: WPARAM,
    lparam: LPARAM,
) -> LRESULT {
    match msg {
        WM_CREATE => {
            add_tray_icon(hwnd);
            create_button(hwnd, "Sonraki Ağ IP", ID_BTN_NEXT_IP, 24, 470, 130, 38);
            create_button(hwnd, "Yeni QR", ID_BTN_PAIR, 165, 470, 130, 38);
            create_button(hwnd, "Arka Plana Al", ID_BTN_TRAY, 306, 470, 130, 38);
            create_button(hwnd, "Eşleşmeleri sil", ID_BTN_REVOKE, 24, 518, 200, 38);
            create_button(hwnd, "Uygulamayı kapat", ID_BTN_EXIT, 236, 518, 200, 38);
            create_button(hwnd, startup_label(), ID_STARTUP, 24, 566, 214, 38);
            create_button(hwnd, "Güncelleme ara", ID_UPDATE, 244, 566, 192, 38);
            check_update(hwnd,false);
            let _ = SetTimer(Some(hwnd), 1, 2000, None);
            LRESULT(0)
        }
        WM_TIMER => {
            check_update(hwnd,false);
            let _ = InvalidateRect(Some(hwnd), None, false);
            LRESULT(0)
        }
        WM_PAINT => {
            let mut ps = PAINTSTRUCT::default();
            let hdc = BeginPaint(hwnd, &mut ps);
            draw_ui(hwnd, hdc);
            let _ = EndPaint(hwnd, &ps);
            LRESULT(0)
        }
        WM_COMMAND => {
            let id = wparam.0 & 0xFFFF;
            match id {
                ID_STARTUP => {
                    if !super::startup::toggle() {show_error("PC Bridge","Başlangıç ayarı kaydedilemedi.");}
                    label(hwnd, ID_STARTUP, startup_label());
                }
                ID_UPDATE => check_update(hwnd,true),
                ID_BTN_NEXT_IP => {
                    if let Ok(mut guard) = UI_STATE.lock() {
                        if let Some(st) = guard.as_mut() {
                            if !st.addresses.is_empty() {
                                st.selected_idx = (st.selected_idx + 1) % st.addresses.len();
                            }
                        }
                    }
                    let _ = InvalidateRect(Some(hwnd), None, true);
                }
                ID_BTN_PAIR => {
                    if super::security().renew().is_err() { show_error("Bridge", "QR oluşturulamadı"); }
                    let _ = InvalidateRect(Some(hwnd), None, true);
                }
                ID_BTN_REVOKE => {
                    if MessageBoxW(Some(hwnd), w!("Kayıtlı tüm telefonların erişimi kaldırılsın mı?"), w!("Phone PC Bridge"), MB_YESNO) == IDYES {
                        if super::security().revoke().is_err() { show_error("Bridge", "Eşleşmeler silinemedi"); }
                        let _ = InvalidateRect(Some(hwnd), None, true);
                    }
                }
                ID_BTN_TRAY => {
                    super::security().cancel();
                    let _ = ShowWindow(hwnd, SW_HIDE);
                }
                ID_BTN_EXIT | ID_TRAY_EXIT => {
                    remove_tray_icon(hwnd);
                    PostQuitMessage(0);
                    std::process::exit(0);
                }
                ID_TRAY_OPEN => {
                    let _ = ShowWindow(hwnd, SW_SHOW);
                    let _ = SetForegroundWindow(hwnd);
                }
                _ => {}
            }
            LRESULT(0)
        }
        WM_TRAYICON => {
            let event = (lparam.0 as u32) & 0xFFFF;
            if event == WM_LBUTTONUP || event == WM_LBUTTONDBLCLK || event == 0x405 {
                let _ = ShowWindow(hwnd, SW_SHOW);
                let _ = SetForegroundWindow(hwnd);
            } else if event == WM_RBUTTONUP {
                let mut pt = POINT::default();
                let _ = GetCursorPos(&mut pt);
                if let Ok(menu) = CreatePopupMenu() {
                    let _ = AppendMenuW(menu, MF_STRING, ID_TRAY_OPEN, w!("Pencereyi Aç"));
                    let _ = AppendMenuW(menu, MF_STRING, ID_TRAY_EXIT, w!("Çıkış"));
                    let _ = SetForegroundWindow(hwnd);
                    let _ = TrackPopupMenu(
                        menu,
                        TPM_BOTTOMALIGN | TPM_LEFTALIGN,
                        pt.x,
                        pt.y,
                        None,
                        hwnd,
                        None,
                    );
                    let _ = DestroyMenu(menu);
                }
            }
            LRESULT(0)
        }
        WM_CLOSE => {
            super::security().cancel();
            // Pencereyi kapatmak yerine sistem tepsisine küçült.
            let _ = ShowWindow(hwnd, SW_HIDE);
            LRESULT(0)
        }
        WM_DESTROY => {
            remove_tray_icon(hwnd);
            PostQuitMessage(0);
            LRESULT(0)
        }
        _ => DefWindowProcW(hwnd, msg, wparam, lparam),
    }
}

pub fn confirm_network(message: &str) -> bool {
    let msg = to_wide_null(message);
    unsafe {
        MessageBoxW(None, windows::core::PCWSTR(msg.as_ptr()), w!("Phone PC Bridge"), MB_YESNO) == IDYES
    }
}

pub fn show_error(title: &str, message: &str) {
    let title_w = to_wide_null(title);
    let msg_w = to_wide_null(message);
    unsafe {
        MessageBoxW(
            None,
            windows::core::PCWSTR(msg_w.as_ptr()),
            windows::core::PCWSTR(title_w.as_ptr()),
            MB_OK | MB_ICONERROR,
        );
    }
}

pub fn run_window(port: u16, discovery_port: u16, pc_name: String, addresses: Vec<String>) {
    {
        let mut guard = UI_STATE.lock().unwrap();
        *guard = Some(UiState {
            port,
            discovery_port,
            pc_name,
            addresses,
            selected_idx: 0,
        });
    }
    unsafe {
        let hinstance = GetModuleHandleW(None).unwrap_or_default();
        let class_name = w!("PhonePcBridgeWindowClass");
        let wc = WNDCLASSW {
            lpfnWndProc: Some(wnd_proc),
            hInstance: hinstance.into(),
            lpszClassName: class_name,
            hCursor: LoadCursorW(None, IDC_ARROW).unwrap_or_default(),
            hIcon: LoadIconW(None, IDI_APPLICATION).unwrap_or_default(),
            ..Default::default()
        };
        RegisterClassW(&wc);

        let hidden = super::startup::requested() && super::security().payload("127.0.0.1",port).is_empty();
        let mut style = WS_OVERLAPPED | WS_CAPTION | WS_SYSMENU | WS_MINIMIZEBOX;
        if !hidden {style |= WS_VISIBLE;}
        let hwnd = CreateWindowExW(
            Default::default(),
            class_name,
            w!("Phone PC Bridge"),
            style,
            CW_USEDEFAULT,
            CW_USEDEFAULT,
            476,
            662,
            None,
            None,
            Some(hinstance.into()),
            None,
        );

        if let Ok(hwnd) = hwnd {
            if !hidden {let _ = ShowWindow(hwnd, SW_SHOW);}
            let mut msg = MSG::default();
            while GetMessageW(&mut msg, None, 0, 0).into() {
                let _ = TranslateMessage(&msg);
                DispatchMessageW(&msg);
            }
        }
    }
}

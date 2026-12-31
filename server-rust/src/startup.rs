use std::os::windows::ffi::OsStrExt;
use windows_sys::{core::w, Win32::System::Registry::*};

const RUN: *const u16 = w!("Software\\Microsoft\\Windows\\CurrentVersion\\Run");
const NAME: *const u16 = w!("PhonePCBridge");

pub fn requested() -> bool {
    std::env::args_os().nth(1).is_some_and(|a| a == "--startup")
}

fn command() -> std::io::Result<Vec<u16>> {
    let exe = std::env::current_exe()?;
    let mut arg = std::ffi::OsString::from("\"");
    arg.push(exe);
    arg.push("\" --startup");
    Ok(arg.encode_wide().chain([0]).collect())
}

pub fn enabled() -> bool {
    let Ok(expected) = command() else {
        return false;
    };
    let mut buf = vec![0u16; expected.len()];
    let mut len = (buf.len() * 2) as u32;
    let status = unsafe {
        RegGetValueW(
            HKEY_CURRENT_USER,
            RUN,
            NAME,
            RRF_RT_REG_SZ,
            std::ptr::null_mut(),
            buf.as_mut_ptr().cast(),
            &mut len,
        )
    };
    status == 0 && buf == expected
}

pub fn toggle() -> bool {
    let Ok(cmd) = command() else { return false };
    let remove = enabled();
    let result = unsafe {
        if remove {
            RegDeleteKeyValueW(HKEY_CURRENT_USER, RUN, NAME)
        } else if cmd.len() <= 260 {
            RegSetKeyValueW(
                HKEY_CURRENT_USER,
                RUN,
                NAME,
                REG_SZ,
                cmd.as_ptr().cast(),
                (cmd.len() * 2) as u32,
            )
        } else {
            return false;
        }
    };
    result == 0 && enabled() != remove
}

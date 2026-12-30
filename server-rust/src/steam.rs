use super::{shell_open, spawn_command, PathBuf};
use std::process::Command;

#[link(name = "advapi32")]
extern "system" {
    fn RegGetValueW(
        key: isize,
        subkey: *const u16,
        value: *const u16,
        flags: u32,
        kind: *mut u32,
        data: *mut std::ffi::c_void,
        bytes: *mut u32,
    ) -> i32;
}

fn registry_path(key: i32, name: &str, view: u32) -> Option<PathBuf> {
    let wide = |s: &str| s.encode_utf16().chain(Some(0)).collect::<Vec<_>>();
    let mut buf = vec![0u16; 32768];
    let mut bytes = (buf.len() * 2) as u32;
    // RRF_RT_REG_SZ, with the requested registry view. HKEY constants are sign extended.
    let status = unsafe {
        RegGetValueW(
            key as isize,
            wide(r"Software\Valve\Steam").as_ptr(),
            wide(name).as_ptr(),
            2 | view,
            std::ptr::null_mut(),
            buf.as_mut_ptr().cast(),
            &mut bytes,
        )
    };
    if status != 0 {
        return None;
    }
    let raw = String::from_utf16(&buf[..buf.iter().position(|&c| c == 0)?]).ok()?;
    let path = PathBuf::from(raw.trim_matches('"').replace('/', "\\"));
    path.is_absolute().then_some(path)
}

pub fn roots() -> Vec<PathBuf> {
    const USER: i32 = 0x80000001u32 as i32;
    const MACHINE: i32 = 0x80000002u32 as i32;
    let mut paths = Vec::new();
    if let Some(exe) = registry_path(USER, "SteamExe", 0) {
        if let Some(dir) = exe.parent() {
            paths.push(dir.to_owned());
        }
    }
    paths.extend(registry_path(USER, "SteamPath", 0));
    paths.extend(registry_path(MACHINE, "InstallPath", 0x20000));
    paths.extend(registry_path(MACHINE, "InstallPath", 0));
    for var in ["ProgramFiles(x86)", "ProgramFiles"] {
        if let Some(base) = std::env::var_os(var) {
            paths.push(PathBuf::from(base).join("Steam"));
        }
    }
    let mut seen = std::collections::HashSet::new();
    paths.retain(|p| p.is_absolute() && seen.insert(p.to_string_lossy().to_ascii_lowercase()));
    paths
}

fn command(dir: &std::path::Path, game: Option<&str>) -> Command {
    let mut cmd = Command::new(dir.join("steam.exe"));
    cmd.current_dir(dir);
    if let Some(id) = game {
        cmd.args(["-applaunch", id]);
    } else {
        cmd.arg("steam://open/games");
    }
    cmd
}

pub fn launch(game: Option<&str>) -> Result<(), String> {
    for dir in roots() {
        if dir.join("steam.exe").is_file() && spawn_command(&mut command(&dir, game)).is_ok() {
            return Ok(());
        }
    }
    let url = match game {
        Some(id) => format!("steam://rungameid/{id}"),
        None => "steam://open/games".into(),
    };
    shell_open(&url)
}

#[cfg(test)]
mod tests {
    use super::*;
    use serde_json::json;
    use crate::resolve_action;

    #[test]
    fn legacy_config_fills_missing_tiles() {
        let old = json!({"actions": {}});
        assert_eq!(
            resolve_action(&old, "steam").unwrap()["target"],
            "steam://open/main"
        );
        assert_eq!(resolve_action(&old, "spotify").unwrap()["target"], "spotify:");
        assert!(resolve_action(&old, "shutdown").is_none());
        let custom = json!({"actions":{"steam":{"target":"custom"}}});
        assert_eq!(
            resolve_action(&custom, "steam").unwrap()["target"],
            "custom"
        );
    }

    #[test]
    fn custom_drive_and_spaces() {
        let root = std::path::Path::new(r"D:\My Games\Steam");
        let client = command(root, None);
        assert_eq!(client.get_program(), root.join("steam.exe"));
        assert_eq!(client.get_current_dir(), Some(root));
        assert_eq!(
            client.get_args().collect::<Vec<_>>(),
            ["steam://open/games"]
        );
        assert_eq!(
            command(root, Some("123")).get_args().collect::<Vec<_>>(),
            ["-applaunch", "123"]
        );
    }
}

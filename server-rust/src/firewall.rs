use crate::{silent_command, ui};
use std::path::PathBuf;

const SCRIPT: &str = include_str!("firewall.ps1");

fn run(pid: u32, tcp: u16, udp: u16, apply: bool) -> Option<i32> {
    let system = PathBuf::from(std::env::var_os("SystemRoot")?).join("System32");
    let shell = system.join(r"WindowsPowerShell\v1.0\powershell.exe");
    let command = format!("$bridgeId={pid};$tcp={tcp};$udp={udp};$elevate=${apply};{SCRIPT}");
    silent_command(shell)
        .current_dir(system)
        .args(["-NoProfile", "-NonInteractive", "-Command", &command])
        .status()
        .ok()?
        .code()
}

pub fn ensure(tcp: u16, udp: u16) -> bool {
    let pid = std::process::id();
    let check = || run(pid, tcp, udp, false);
    let mut status = check();
    // A Wi-Fi profile can take a few seconds to become available after sign-in.
    if crate::startup::requested() {
        for _ in 0..12 {
            if status != Some(2) { break; }
            std::thread::sleep(std::time::Duration::from_secs(5));
            status = check();
        }
    }
    let problem = match status {
        Some(0) => return true,
        Some(4) => "Telefon bağlantısı için Windows ağ izni gerekiyor.",
        Some(5) => "Windows bu uygulamayı engelliyor. Uygulamanın özel ağ engelini sınırlı bir izne çevirmek gerekiyor.",
        result => {
            let msg = match result {
                Some(2) => "Etkin özel ağ bulunamadı. Ev ağınıza güveniyorsanız Windows ağ profilini Özel yapıp uygulamayı tekrar açın.",
                Some(3) => "Özel bir engelleme kuralı bulundu. Kural değiştirilmedi. Windows Güvenlik Duvarı ayarlarını yöneticinizle kontrol edin.",
                _ => "Windows ağ izinleri kontrol edilemedi. Güvenlik duvarı ayarlarını kontrol edip tekrar açın.",
            };
            ui::show_error("Phone PC Bridge", msg);
            return false;
        }
    };
    if !ui::confirm_network(&format!("{problem}\n\nYalnızca bu uygulamaya, özel ağdaki yerel cihazlar için TCP {tcp} ve UDP {udp} izni verilsin mi?\n\nWindows, PowerShell için yönetici onayı isteyebilir. Hayır derseniz uygulama kapanır.")) {
        return false;
    }
    if run(pid, tcp, udp, true) != Some(0) || check() != Some(0) {
        ui::show_error(
            "Phone PC Bridge",
            "Ağ izni doğrulanamadı. Uygulamayı yeniden açıp Windows yönetici isteğini onaylayın.",
        );
        return false;
    }
    true
}

#[cfg(test)]
mod tests {
    #[test]
    fn firewall_scenarios() {
        let system =
            std::path::PathBuf::from(std::env::var_os("SystemRoot").unwrap()).join("System32");
        let test = std::path::Path::new(env!("CARGO_MANIFEST_DIR")).join("tests/firewall.ps1");
        let result = crate::silent_command(system.join(r"WindowsPowerShell\v1.0\powershell.exe"))
            .args(["-NoProfile", "-NonInteractive", "-File"])
            .arg(test)
            .status()
            .unwrap();
        assert!(result.success());
    }
}

/// Validates package names and enforces safety guardrails so Frostify never
/// force-stops critical OS components (SystemUI, Telecomm/Dialer, Alarm Clock, IME keyboards, Shizuku, or itself).

const PROTECTED_EXACT_PACKAGES: &[&str] = &[
    "android",
    "com.android.systemui",
    "com.android.settings",
    "com.android.phone",
    "com.android.server.telecom",
    "com.android.incallui",
    "com.android.mms",
    "com.android.providers.telephony",
    "com.android.providers.calendar",
    "com.android.providers.downloads",
    "com.android.deskclock",
    "com.google.android.deskclock",
    "com.sec.android.app.clockpackage",
    "com.android.NFC",
    "com.android.nfc",
    "com.android.bluetooth",
    "com.google.android.gms",
    "com.google.android.gsf",
    "com.google.android.dialer",
    "com.google.android.apps.messaging",
    "com.google.android.inputmethod.latin",
    "com.samsung.android.honeyboard",
    "com.samsung.android.dialer",
    "com.samsung.android.incallui",
    "vng.android.labankey",
    "moe.shizuku.privileged.api",
    // Root Managers (Magisk, KernelSU, KernelSU-Next, APatch, SuperSU) must never be force-stopped
    "com.topjohnwu.magisk",
    "io.github.vvb2060.magisk",
    "io.github.huskydg.magisk",
    "me.weishu.kernelsu",
    "com.rifsxd.ksunext",
    "me.bmax.apatch",
    "eu.chainfire.supersu",
    "vn.dormant.app",
    "vn.dormant.app.debug",
];

const PROTECTED_SUBSTRINGS: &[&str] = &[
    ".inputmethod",
    ".deskclock",
    "clockpackage",
    ".telecom",
    ".incallui",
    ".systemui",
    "launcher",
];

/// Strictly validates Android package name syntax (`com.example.app_1`) to prevent command injection.
pub fn is_valid_package_name(pkg: &str) -> bool {
    let len = pkg.len();
    if !(3..=255).contains(&len) || !pkg.contains('.') {
        return false;
    }

    for segment in pkg.split('.') {
        if segment.is_empty() {
            return false;
        }
        let mut chars = segment.chars();
        match chars.next() {
            Some(first) if first.is_ascii_alphabetic() => {}
            _ => return false,
        }
        if !chars.all(|c| c.is_ascii_alphanumeric() || c == '_') {
            return false;
        }
    }
    true
}

/// Returns true if force-stopping this package could disrupt alarms, phone calls, keyboard, launcher, or OS stability.
pub fn is_critical_package(pkg: &str) -> bool {
    let trimmed = pkg.trim();
    if PROTECTED_EXACT_PACKAGES.contains(&trimmed) {
        return true;
    }
    let lower = trimmed.to_ascii_lowercase();
    PROTECTED_SUBSTRINGS.iter().any(|needle| lower.contains(needle))
}

/// Filters and validates a list of newline-delimited packages into safe targets for Shizuku execution.
pub fn sanitize_packages_for_shizuku(raw_list: &str) -> Vec<String> {
    let mut result = Vec::new();
    for line in raw_list.lines() {
        let pkg = line.trim();
        if pkg.is_empty() {
            continue;
        }
        if is_valid_package_name(pkg) && !is_critical_package(pkg) && !result.iter().any(|p| p == pkg) {
            result.push(pkg.to_string());
        }
    }
    result
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn rejects_shell_injection_attempts() {
        assert!(is_valid_package_name("com.facebook.katana"));
        assert!(is_valid_package_name("org.telegram.messenger.web"));
        assert!(!is_valid_package_name("com.app; rm -rf /"));
        assert!(!is_valid_package_name("com.app && reboot"));
        assert!(!is_valid_package_name("../etc/passwd"));
        assert!(!is_valid_package_name("singleword"));
    }

    #[test]
    fn protects_critical_packages() {
        assert!(is_critical_package("com.android.systemui"));
        assert!(is_critical_package("com.google.android.deskclock"));
        assert!(is_critical_package("moe.shizuku.privileged.api"));
        assert!(is_critical_package("com.google.android.apps.nexuslauncher"));
        assert!(!is_critical_package("com.zhiliaoapp.musically"));
    }
}

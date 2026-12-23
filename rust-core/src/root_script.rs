use crate::safety::{is_critical_package, is_valid_package_name, sanitize_packages_for_shizuku};

/// Generates an injection-proof POSIX shell batch script to execute inside a single `su` session (`uid=0`).
///
/// When `deep_restrict` is enabled (Root Deep Hibernation):
/// - Force-stops the package (`cmd activity force-stop --user current <pkg>`)
/// - Blocks background self-restart & rogue wakelocks via AppOps:
///   `RUN_ANY_IN_BACKGROUND ignore`, `RUN_IN_BACKGROUND ignore`, `WAKE_LOCK ignore`
/// - Places the package into the Android 12+ `restricted` App Standby Bucket while keeping its
///   launcher icon intact so the user can open it normally at any time.
pub fn build_root_hibernate_script(raw_packages: &str, deep_restrict: bool) -> String {
    let packages = sanitize_packages_for_shizuku(raw_packages);
    if packages.is_empty() {
        return String::new();
    }

    let mut script = String::with_capacity(packages.len() * 220 + 128);
    script.push_str("OK_COUNT=0\n");

    for pkg in &packages {
        // Double-assert strict character whitelist (`[a-zA-Z0-9._]`) before emitting to uid=0 shell
        if !is_valid_package_name(pkg) || is_critical_package(pkg) {
            continue;
        }

        script.push_str("if cmd activity force-stop --user current ");
        script.push_str(pkg);
        script.push_str(" >/dev/null 2>&1 || am force-stop ");
        script.push_str(pkg);
        script.push_str(" >/dev/null 2>&1; then\n");
        script.push_str("  OK_COUNT=$((OK_COUNT + 1))\n");
        script.push_str("  echo \"FROSTIFY_PROGRESS:");
        script.push_str(pkg);
        script.push_str("\"\n");

        if deep_restrict {
            script.push_str("  cmd appops set ");
            script.push_str(pkg);
            script.push_str(" RUN_ANY_IN_BACKGROUND ignore >/dev/null 2>&1 || true\n");

            script.push_str("  cmd appops set ");
            script.push_str(pkg);
            script.push_str(" RUN_IN_BACKGROUND ignore >/dev/null 2>&1 || true\n");

            script.push_str("  cmd appops set ");
            script.push_str(pkg);
            script.push_str(" WAKE_LOCK ignore >/dev/null 2>&1 || true\n");

            script.push_str("  cmd activity set-standby-bucket ");
            script.push_str(pkg);
            script.push_str(" restricted >/dev/null 2>&1 || true\n");
        }

        script.push_str("fi\n");
    }

    script.push_str("echo \"FROSTIFY_DONE:${OK_COUNT}\"\n");
    script.push_str("exit 0\n");
    script
}

/// Restores default background AppOps & standby bucket when an app is removed from Deep Hibernation or whitelisted.
pub fn build_root_restore_script(package_name: &str) -> String {
    let pkg = package_name.trim();
    if !is_valid_package_name(pkg) || is_critical_package(pkg) {
        return String::new();
    }

    let mut script = String::with_capacity(256);
    script.push_str("cmd appops set ");
    script.push_str(pkg);
    script.push_str(" RUN_ANY_IN_BACKGROUND allow >/dev/null 2>&1 || true\n");

    script.push_str("cmd appops set ");
    script.push_str(pkg);
    script.push_str(" RUN_IN_BACKGROUND allow >/dev/null 2>&1 || true\n");

    script.push_str("cmd appops set ");
    script.push_str(pkg);
    script.push_str(" WAKE_LOCK allow >/dev/null 2>&1 || true\n");

    script.push_str("cmd activity set-standby-bucket ");
    script.push_str(pkg);
    script.push_str(" active >/dev/null 2>&1 || true\n");
    script.push_str("exit 0\n");
    script
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn generates_clean_root_script_and_strips_magisk() {
        let input = "com.facebook.katana\ncom.topjohnwu.magisk\nbad;rm -rf /\ncom.zhiliaoapp.musically";
        let script = build_root_hibernate_script(input, true);

        assert!(script.contains("cmd activity force-stop --user current com.facebook.katana"));
        assert!(script.contains("cmd appops set com.zhiliaoapp.musically RUN_ANY_IN_BACKGROUND ignore"));
        assert!(!script.contains("magisk"));
        assert!(!script.contains("rm -rf"));
    }
}

package vn.dormant.app.nativebridge

import java.io.File

data class SystemMemoryInfo(
    val totalMb: Long,
    val usedMb: Long,
    val availableMb: Long,
    val swapUsedMb: Long,
    val pressurePercent: Int,
    val isNativeRustActive: Boolean
)

enum class AccessibilityActionType {
    WAIT,
    CLICK_NODE,
    ALREADY_STOPPED,
    SCROLL_FORWARD,
    SAFETY_ABORT
}

data class AccessibilityStepDecision(
    val action: AccessibilityActionType,
    val nodeIndex: Int
)

/**
 * JNI Bridge into `libfrostify_core.so` (written in Rust).
 * Includes a deterministic Kotlin mirror fallback only if the native library is unavailable
 * (such as inside Android Studio Compose Previews or host JVM tests).
 */
object RustBridge {

    val isNativeLoaded: Boolean = runCatching {
        System.loadLibrary("frostify_core")
        true
    }.getOrDefault(false)

    @JvmStatic
    private external fun nativeEngineVersion(): String

    @JvmStatic
    private external fun nativeReadMemorySnapshot(): LongArray

    @JvmStatic
    private external fun nativeIsCriticalPackage(packageName: String): Boolean

    @JvmStatic
    private external fun nativeComputeHibernateScore(
        isAwake: Boolean,
        isUserTargeted: Boolean,
        isSystemApp: Boolean,
        category: Int,
        minutesSinceLastUsed: Long,
        hasBackgroundServices: Boolean
    ): Int

    @JvmStatic
    private external fun nativeDecideAccessibilityStep(
        stage: Int,
        serializedNodes: String,
        scrollAttempts: Int
    ): IntArray

    @JvmStatic
    private external fun nativeSanitizePackagesForShizuku(rawPackages: String): String

    @JvmStatic
    private external fun nativeBuildRootHibernateScript(
        rawPackages: String,
        deepRestrict: Boolean
    ): String

    @JvmStatic
    private external fun nativeBuildRootRestoreScript(packageName: String): String

    fun engineVersion(): String {
        return if (isNativeLoaded) {
            runCatching { nativeEngineVersion() }.getOrDefault("Frostify Rust Core v1.0.0")
        } else {
            "Frostify Fallback Core (JVM Mode)"
        }
    }

    fun readMemorySnapshot(): SystemMemoryInfo {
        if (isNativeLoaded) {
            val arr = runCatching { nativeReadMemorySnapshot() }.getOrNull()
            if (arr != null && arr.size >= 5) {
                return SystemMemoryInfo(
                    totalMb = arr[0],
                    usedMb = arr[1],
                    availableMb = arr[2],
                    swapUsedMb = arr[3],
                    pressurePercent = arr[4].toInt(),
                    isNativeRustActive = true
                )
            }
        }
        return readMemoryFallback()
    }

    fun isCriticalPackage(packageName: String): Boolean {
        if (isNativeLoaded) {
            return runCatching { nativeIsCriticalPackage(packageName) }
                .getOrElse { isCriticalFallback(packageName) }
        }
        return isCriticalFallback(packageName)
    }

    fun computeHibernateScore(
        isAwake: Boolean,
        isUserTargeted: Boolean,
        isSystemApp: Boolean,
        category: Int,
        minutesSinceLastUsed: Long,
        hasBackgroundServices: Boolean
    ): Int {
        if (isNativeLoaded) {
            return runCatching {
                nativeComputeHibernateScore(
                    isAwake,
                    isUserTargeted,
                    isSystemApp,
                    category,
                    minutesSinceLastUsed,
                    hasBackgroundServices
                )
            }.getOrDefault(if (isAwake) 60 else 0)
        }
        if (!isAwake) return if (isUserTargeted) 15 else 0
        var score = 45 + (if (isUserTargeted) 25 else 0) + (if (!isSystemApp) 10 else -20)
        if (minutesSinceLastUsed > 180) score += 12
        if (hasBackgroundServices) score += 8
        return score.coerceIn(0, 100)
    }

    fun decideAccessibilityStep(
        stage: Int,
        serializedNodes: String,
        scrollAttempts: Int
    ): AccessibilityStepDecision {
        if (isNativeLoaded) {
            val res = runCatching {
                nativeDecideAccessibilityStep(stage, serializedNodes, scrollAttempts)
            }.getOrNull()
            if (res != null && res.size >= 2) {
                val action = when (res[0]) {
                    1 -> AccessibilityActionType.CLICK_NODE
                    2 -> AccessibilityActionType.ALREADY_STOPPED
                    3 -> AccessibilityActionType.SCROLL_FORWARD
                    4 -> AccessibilityActionType.SAFETY_ABORT
                    else -> AccessibilityActionType.WAIT
                }
                return AccessibilityStepDecision(action = action, nodeIndex = res[1])
            }
        }
        return decideAccessibilityFallback(stage, serializedNodes, scrollAttempts)
    }

    fun sanitizePackagesForShizuku(packages: List<String>): List<String> {
        val joined = packages.joinToString("\n")
        if (isNativeLoaded) {
            val out = runCatching { nativeSanitizePackagesForShizuku(joined) }.getOrNull()
            if (out != null) {
                return out.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
            }
        }
        val pkgRegex = Regex("^[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z][a-zA-Z0-9_]*)+$")
        return packages
            .map { it.trim() }
            .filter { it.matches(pkgRegex) && !isCriticalFallback(it) }
            .distinct()
    }

    fun buildRootHibernateScript(packages: List<String>, deepRestrict: Boolean): String {
        val joined = packages.joinToString("\n")
        if (isNativeLoaded) {
            val out = runCatching { nativeBuildRootHibernateScript(joined, deepRestrict) }.getOrNull()
            if (out != null) return out
        }
        val safe = sanitizePackagesForShizuku(packages)
        if (safe.isEmpty()) return ""
        return buildString {
            appendLine("OK_COUNT=0")
            for (pkg in safe) {
                appendLine("if cmd activity force-stop --user current $pkg >/dev/null 2>&1 || am force-stop $pkg >/dev/null 2>&1; then")
                appendLine("  OK_COUNT=\$((OK_COUNT + 1))")
                appendLine("  echo \"FROSTIFY_PROGRESS:$pkg\"")
                if (deepRestrict) {
                    appendLine("  cmd appops set $pkg RUN_ANY_IN_BACKGROUND ignore >/dev/null 2>&1 || true")
                    appendLine("  cmd appops set $pkg RUN_IN_BACKGROUND ignore >/dev/null 2>&1 || true")
                    appendLine("  cmd appops set $pkg WAKE_LOCK ignore >/dev/null 2>&1 || true")
                    appendLine("  cmd activity set-standby-bucket $pkg restricted >/dev/null 2>&1 || true")
                }
                appendLine("fi")
            }
            appendLine("echo \"FROSTIFY_DONE:\${OK_COUNT}\"")
            appendLine("exit 0")
        }
    }

    fun buildRootRestoreScript(packageName: String): String {
        if (isNativeLoaded) {
            val out = runCatching { nativeBuildRootRestoreScript(packageName) }.getOrNull()
            if (out != null) return out
        }
        val safe = sanitizePackagesForShizuku(listOf(packageName)).firstOrNull() ?: return ""
        return """
            cmd appops set $safe RUN_ANY_IN_BACKGROUND allow >/dev/null 2>&1 || true
            cmd appops set $safe RUN_IN_BACKGROUND allow >/dev/null 2>&1 || true
            cmd appops set $safe WAKE_LOCK allow >/dev/null 2>&1 || true
            cmd activity set-standby-bucket $safe active >/dev/null 2>&1 || true
            exit 0
        """.trimIndent()
    }

    private fun readMemoryFallback(): SystemMemoryInfo {
        return runCatching {
            val map = mutableMapOf<String, Long>()
            File("/proc/meminfo").forEachLine { line ->
                val parts = line.split(":")
                if (parts.size == 2) {
                    val value = parts[1].trim().split(Regex("\\s+")).firstOrNull()?.toLongOrNull() ?: 0L
                    map[parts[0].trim()] = value
                }
            }
            val totalKb = map["MemTotal"] ?: 0L
            val availKb = map["MemAvailable"] ?: ((map["MemFree"] ?: 0L) + (map["Cached"] ?: 0L))
            val usedKb = (totalKb - availKb).coerceAtLeast(0L)
            val swapUsedKb = ((map["SwapTotal"] ?: 0L) - (map["SwapFree"] ?: 0L)).coerceAtLeast(0L)
            val pressure = if (totalKb > 0) ((usedKb * 100L) / totalKb).toInt().coerceIn(0, 100) else 0
            SystemMemoryInfo(
                totalMb = totalKb / 1024,
                usedMb = usedKb / 1024,
                availableMb = availKb / 1024,
                swapUsedMb = swapUsedKb / 1024,
                pressurePercent = pressure,
                isNativeRustActive = false
            )
        }.getOrDefault(SystemMemoryInfo(0, 0, 0, 0, 0, false))
    }

    private fun isCriticalFallback(pkg: String): Boolean {
        val lower = pkg.trim().lowercase()
        val exact = setOf(
            "android", "com.android.systemui", "com.android.settings",
            "com.android.phone", "com.google.android.gms", "moe.shizuku.privileged.api",
            "com.topjohnwu.magisk", "io.github.vvb2060.magisk", "io.github.huskydg.magisk",
            "me.weishu.kernelsu", "com.rifsxd.ksunext", "me.bmax.apatch", "eu.chainfire.supersu",
            "vn.dormant.app", "vn.dormant.app.debug"
        )
        if (pkg in exact) return true
        return listOf(".inputmethod", ".deskclock", "clockpackage", ".telecom", ".incallui", "launcher")
            .any { lower.contains(it) }
    }

    private fun decideAccessibilityFallback(
        stage: Int,
        serializedNodes: String,
        scrollAttempts: Int
    ): AccessibilityStepDecision {
        val forceStopLabels = listOf("buộc dừng", "buoc dung", "force stop", "force close")
        val confirmLabels = listOf("ok", "đồng ý", "buộc dừng", "force stop", "xác nhận")
        val cancelLabels = listOf("hủy", "huỷ", "cancel")
        val dangerous = listOf("uninstall", "gỡ cài đặt", "xóa dữ liệu", "clear data", "clear storage")

        data class Parsed(
            val idx: Int,
            val id: String,
            val text: String,
            val desc: String,
            val clickable: Boolean,
            val enabled: Boolean,
            val scrollable: Boolean
        )

        val nodes = serializedNodes.lineSequence().filter { it.isNotBlank() }.mapNotNull { line ->
            val p = line.split('\t')
            if (p.size < 8) null else Parsed(
                idx = p[0].toIntOrNull() ?: return@mapNotNull null,
                id = p[1].lowercase(),
                text = p[3].trim().lowercase(),
                desc = p[4].trim().lowercase(),
                clickable = p[5] == "1",
                enabled = p[6] == "1",
                scrollable = p[7] == "1"
            )
        }.toList()

        val isDialog = nodes.any {
            it.id == "android:id/button1" || it.id == "android:id/button2" || it.text in cancelLabels
        }

        if (stage == 1 || isDialog) {
            if (isDialog) {
                val btn = nodes.firstOrNull { n ->
                    val safe = dangerous.none { n.text.contains(it) || n.desc.contains(it) }
                    safe && n.enabled && (n.id.endsWith(":id/button1") || (n.clickable && n.text in confirmLabels))
                }
                if (btn != null) return AccessibilityStepDecision(AccessibilityActionType.CLICK_NODE, btn.idx)
            }
            if (stage == 1) return AccessibilityStepDecision(AccessibilityActionType.WAIT, -1)
        }

        for (n in nodes) {
            if (dangerous.any { n.text.contains(it) || n.desc.contains(it) }) continue
            val matched = forceStopLabels.any { n.text.contains(it) || n.desc.contains(it) } ||
                n.id.contains("force_stop")
            if (matched) {
                return if (!n.enabled) {
                    AccessibilityStepDecision(AccessibilityActionType.ALREADY_STOPPED, -1)
                } else if (n.clickable) {
                    AccessibilityStepDecision(AccessibilityActionType.CLICK_NODE, n.idx)
                } else {
                    continue
                }
            }
        }

        if (scrollAttempts < 2) {
            val scrollable = nodes.firstOrNull { it.scrollable }
            if (scrollable != null) {
                return AccessibilityStepDecision(AccessibilityActionType.SCROLL_FORWARD, scrollable.idx)
            }
        }
        return AccessibilityStepDecision(AccessibilityActionType.WAIT, -1)
    }
}

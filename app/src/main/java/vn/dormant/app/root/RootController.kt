package vn.dormant.app.root

import android.content.Context
import android.content.Intent
import vn.dormant.app.model.RootEnvironmentInfo
import vn.dormant.app.model.RootStatus
import vn.dormant.app.model.TargetQueueItem
import vn.dormant.app.nativebridge.RustBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Manages Superuser (`uid=0`) detection, permission verification, and single-session batch
 * execution across Magisk, KernelSU / KernelSU-Next, APatch, and classic `su` binaries.
 *
 * Non-intrusive design:
 * - Passive startup probe checks binary/manager presence WITHOUT popping up unsolicited `su` dialogs.
 * - Active `su` request runs only when the user selects Root mode or taps "Cấp quyền Root".
 */
object RootController {

    private val KNOWN_SU_PATHS = listOf(
        "/system/bin/su",
        "/system/xbin/su",
        "/sbin/su",
        "/debug_ramdisk/su",
        "/product/bin/su",
        "/vendor/bin/su",
        "/odm/bin/su"
    )

    private val KNOWN_ROOT_MANAGERS = listOf(
        "me.weishu.kernelsu" to "KernelSU",
        "com.rifsxd.ksunext" to "KernelSU Next",
        "me.bmax.apatch" to "APatch",
        "com.topjohnwu.magisk" to "Magisk",
        "io.github.vvb2060.magisk" to "Magisk Alpha",
        "io.github.huskydg.magisk" to "Kitsune Magisk"
    )

    private val _environment = MutableStateFlow(RootEnvironmentInfo())
    val environment: StateFlow<RootEnvironmentInfo> = _environment.asStateFlow()

    /**
     * Passive check that never triggers an unsolicited Superuser popup dialog on unconfigured launches.
     */
    fun probePassive(context: Context): RootEnvironmentInfo {
        val current = _environment.value
        val installedManager = detectInstalledRootManager(context)
        val hasSuBinary = KNOWN_SU_PATHS.any { path ->
            runCatching { File(path).exists() }.getOrDefault(false)
        }

        if (current.status == RootStatus.GRANTED) {
            return current
        }

        val updated = when {
            installedManager != null -> RootEnvironmentInfo(
                status = RootStatus.AVAILABLE_NEED_GRANT,
                providerName = installedManager.second,
                managerPackage = installedManager.first
            )
            hasSuBinary -> RootEnvironmentInfo(
                status = RootStatus.AVAILABLE_NEED_GRANT,
                providerName = "Superuser (su)",
                managerPackage = null
            )
            else -> RootEnvironmentInfo(
                status = current.status,
                providerName = current.providerName,
                managerPackage = null
            )
        }
        _environment.value = updated
        return updated
    }

    /**
     * Actively invokes `su` to request/verify `uid=0` access (triggers Magisk popup if not yet granted,
     * or verifies KernelSU / APatch Superuser grant).
     */
    suspend fun requestAndVerifyRoot(context: Context): RootEnvironmentInfo = withContext(Dispatchers.IO) {
        val installedManager = detectInstalledRootManager(context)

        val probeResult = runCatching {
            val process = ProcessBuilder("su", "-c", "id; su -v 2>/dev/null || true")
                .redirectErrorStream(true)
                .start()

            val finished = process.waitFor(12L, TimeUnit.SECONDS)
            if (!finished) {
                process.destroyForcibly()
                return@runCatching null
            }

            val output = process.inputStream.bufferedReader().use { it.readText() }
            if (process.exitValue() == 0 && output.contains("uid=0")) {
                output
            } else {
                ""
            }
        }.getOrNull()

        val nextState = when {
            !probeResult.isNullOrEmpty() -> {
                val detectedProvider = parseRootProvider(probeResult, installedManager?.second)
                RootEnvironmentInfo(
                    status = RootStatus.GRANTED,
                    providerName = detectedProvider,
                    managerPackage = installedManager?.first
                )
            }
            probeResult == "" -> {
                // `su` executed or exited non-zero (denied or KernelSU/APatch switch not enabled yet)
                RootEnvironmentInfo(
                    status = RootStatus.DENIED,
                    providerName = installedManager?.second ?: "Superuser",
                    managerPackage = installedManager?.first
                )
            }
            installedManager != null -> {
                RootEnvironmentInfo(
                    status = RootStatus.AVAILABLE_NEED_GRANT,
                    providerName = installedManager.second,
                    managerPackage = installedManager.first
                )
            }
            else -> {
                RootEnvironmentInfo(
                    status = RootStatus.NOT_DETECTED,
                    providerName = "Chưa phát hiện Root",
                    managerPackage = null
                )
            }
        }

        _environment.value = nextState
        nextState
    }

    fun openRootManagerIfInstalled(context: Context): Boolean {
        val managerPkg = _environment.value.managerPackage
            ?: detectInstalledRootManager(context)?.first
            ?: return false

        val intent = context.packageManager.getLaunchIntentForPackage(managerPkg)
            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ?: return false

        return runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    /**
     * Executes ultra-fast single-session `su` hibernation using an injection-proof script
     * compiled by the Rust core (`libfrostify_core.so`).
     */
    suspend fun hibernateBatch(
        context: Context,
        targets: List<TargetQueueItem>,
        deepBackgroundRestrict: Boolean,
        onProgress: (index: Int, total: Int, item: TargetQueueItem) -> Unit
    ): Result<Int> = withContext(Dispatchers.IO) {
        if (_environment.value.status != RootStatus.GRANTED) {
            val verified = requestAndVerifyRoot(context)
            if (verified.status != RootStatus.GRANTED) {
                return@withContext Result.failure(
                    IllegalStateException("Chưa được cấp quyền Root (uid=0). Hãy cấp quyền trong Magisk / KernelSU / APatch.")
                )
            }
        }

        val script = RustBridge.buildRootHibernateScript(
            packages = targets.map { it.packageName },
            deepRestrict = deepBackgroundRestrict
        )
        if (script.isBlank()) {
            return@withContext Result.success(0)
        }

        val targetByPkg = targets.associateBy { it.packageName }
        val total = targetByPkg.size

        return@withContext runCatching {
            val process = ProcessBuilder("su")
                .redirectErrorStream(true)
                .start()

            process.outputStream.bufferedWriter().use { writer ->
                writer.write(script)
                writer.flush()
            }

            var progressIdx = 0
            var reportedDoneCount = -1

            process.inputStream.bufferedReader().useLines { lines ->
                lines.forEach { line ->
                    when {
                        line.startsWith("FROSTIFY_PROGRESS:") -> {
                            val pkg = line.removePrefix("FROSTIFY_PROGRESS:").trim()
                            val matched = targetByPkg[pkg]
                            if (matched != null) {
                                progressIdx++
                                onProgress(progressIdx, total, matched)
                            }
                        }
                        line.startsWith("FROSTIFY_DONE:") -> {
                            reportedDoneCount = line.removePrefix("FROSTIFY_DONE:")
                                .trim()
                                .toIntOrNull() ?: progressIdx
                        }
                    }
                }
            }

            val completed = process.waitFor(15L, TimeUnit.SECONDS)
            if (!completed) {
                process.destroyForcibly()
                throw IllegalStateException("Tiến trình Root quá thời gian phản hồi.")
            }

            if (reportedDoneCount >= 0) reportedDoneCount else progressIdx
        }
    }

    /**
     * Restores standard background AppOps (`RUN_ANY_IN_BACKGROUND allow`, `WAKE_LOCK allow`)
     * if an app previously placed in Root Deep Freeze is whitelisted or untargeted.
     */
    suspend fun restoreDeepRestrictedPackage(packageName: String) = withContext(Dispatchers.IO) {
        if (_environment.value.status != RootStatus.GRANTED) return@withContext
        val script = RustBridge.buildRootRestoreScript(packageName)
        if (script.isBlank()) return@withContext

        runCatching {
            val process = ProcessBuilder("su")
                .redirectErrorStream(true)
                .start()
            process.outputStream.bufferedWriter().use {
                it.write(script)
                it.flush()
            }
            process.waitFor(5L, TimeUnit.SECONDS)
        }
    }

    private fun detectInstalledRootManager(context: Context): Pair<String, String>? {
        val pm = context.packageManager
        for ((pkg, name) in KNOWN_ROOT_MANAGERS) {
            val installed = runCatching {
                pm.getPackageInfo(pkg, 0)
                true
            }.getOrDefault(false)
            if (installed) return pkg to name
        }
        return null
    }

    private fun parseRootProvider(rawOutput: String, fallbackManager: String?): String {
        val lower = rawOutput.lowercase()
        return when {
            lower.contains("kernelsu") || lower.contains("ksu") -> {
                val ver = rawOutput.lines().lastOrNull { it.isNotBlank() && !it.contains("uid=0") }?.trim()
                if (!ver.isNullOrEmpty()) "KernelSU ($ver)" else "KernelSU"
            }
            lower.contains("apatch") -> "APatch"
            lower.contains("magisk") -> {
                val ver = rawOutput.lines().lastOrNull { it.lowercase().contains("magisk") }?.trim()
                ver ?: "Magisk"
            }
            !fallbackManager.isNullOrBlank() -> fallbackManager
            else -> "Superuser (uid=0)"
        }
    }
}

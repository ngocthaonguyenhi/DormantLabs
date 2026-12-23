package vn.dormant.app.shizuku

import android.content.Context
import android.os.Process
import androidx.annotation.Keep
import kotlin.system.exitProcess

/**
 * Runs inside Shizuku's privileged daemon process (`shell` UID 2000 or `root` UID 0).
 * Uses official Android `cmd activity force-stop` without hidden-API reflection so it works
 * cleanly on Android 11, 12, 13, 14, 15, and 16+.
 */
class ShizukuForceStopService : IShizukuForceStopService.Stub {

    @Keep
    constructor() : super()

    @Keep
    @Suppress("UNUSED_PARAMETER")
    constructor(context: Context) : super()

    override fun destroy() {
        exitProcess(0)
    }

    override fun forceStopPackage(packageName: String?): Int {
        val pkg = packageName?.trim().orEmpty()
        if (!isSafeSyntax(pkg)) return -1
        return executeForceStopCommand(pkg)
    }

    override fun forceStopBatch(newlineSeparatedPackages: String?): Int {
        if (newlineSeparatedPackages.isNullOrBlank()) return 0
        var successCount = 0
        for (raw in newlineSeparatedPackages.lineSequence()) {
            val pkg = raw.trim()
            if (pkg.isNotEmpty() && isSafeSyntax(pkg) && executeForceStopCommand(pkg) == 0) {
                successCount++
            }
        }
        return successCount
    }

    override fun getPrivilegedUid(): Int = Process.myUid()

    private fun executeForceStopCommand(pkg: String): Int {
        return try {
            // `cmd activity force-stop --user current <pkg>` is faster than spawning `am` script wrapper on Android 10-15+
            val proc = ProcessBuilder("cmd", "activity", "force-stop", "--user", "current", pkg)
                .redirectErrorStream(true)
                .start()
            val code = proc.waitFor()
            if (code == 0) {
                0
            } else {
                // Fallback to classic `am force-stop <pkg>`
                val fallback = ProcessBuilder("am", "force-stop", pkg)
                    .redirectErrorStream(true)
                    .start()
                fallback.waitFor()
            }
        } catch (_: Throwable) {
            -2
        }
    }

    private fun isSafeSyntax(pkg: String): Boolean {
        if (pkg.length !in 3..255 || !pkg.contains('.')) return false
        return pkg.all { it.isLetterOrDigit() || it == '.' || it == '_' }
    }
}

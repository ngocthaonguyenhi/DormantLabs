package vn.dormant.app.data

import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.Process
import android.provider.Settings
import vn.dormant.app.model.ManagedAppInfo
import vn.dormant.app.nativebridge.RustBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Modern Android 11 - 15+ Background App State Scanner.
 *
 * Uses [ApplicationInfo.FLAG_STOPPED] (the OS PackageManager ground-truth flag indicating whether
 * a package is hibernated/force-stopped or awake and able to run background receivers/jobs/services),
 * enriched with optional [UsageStatsManager] telemetry and native Rust priority scoring.
 */
object AppScanner {

    fun hasUsageStatsPermission(context: Context): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager
            ?: return false
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    fun openUsageAccessSettings(context: Context) {
        val intent = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }

    suspend fun scanInstalledApps(
        context: Context,
        targetedPackages: Set<String>,
        whitelistedPackages: Set<String>,
        includeSystemApps: Boolean
    ): List<ManagedAppInfo> = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val myPkg = context.packageName
        val nowMs = System.currentTimeMillis()

        // Dynamically detect user's active Home Launcher & Keyboard IME to protect them automatically
        val dynamicProtected = resolveDynamicCriticalPackages(context, pm)
        val usageLastUsedMap = queryRecentUsageMap(context, nowMs)

        val installedPackages: List<PackageInfo> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getInstalledPackages(
                PackageManager.PackageInfoFlags.of(PackageManager.GET_SERVICES.toLong())
            )
        } else {
            @Suppress("DEPRECATION")
            pm.getInstalledPackages(PackageManager.GET_SERVICES)
        }

        val results = ArrayList<ManagedAppInfo>(installedPackages.size)

        for (pkgInfo in installedPackages) {
            val appInfo = pkgInfo.applicationInfo ?: continue
            val pkgName = appInfo.packageName
            if (pkgName == myPkg || !appInfo.enabled) continue

            val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0 &&
                (appInfo.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0

            val isTargeted = pkgName in targetedPackages
            val isWhitelisted = pkgName in whitelistedPackages
            val isCritical = pkgName in dynamicProtected || RustBridge.isCriticalPackage(pkgName)

            if (isSystem && !includeSystemApps && !isTargeted && !isWhitelisted) {
                continue
            }

            // Ground-truth Android hibernation flag:
            // When FLAG_STOPPED is 0, the package is awake and allowed to execute background jobs/receivers/services.
            val isAwake = (appInfo.flags and ApplicationInfo.FLAG_STOPPED) == 0

            val label = runCatching { pm.getApplicationLabel(appInfo).toString().trim() }
                .getOrDefault(pkgName)
                .ifEmpty { pkgName }

            val icon = runCatching { pm.getApplicationIcon(appInfo) }.getOrNull()
            val servicesCount = pkgInfo.services?.size ?: 0
            val lastUsedMs = usageLastUsedMap[pkgName] ?: 0L
            val minutesSinceUsed = if (lastUsedMs > 0L) {
                ((nowMs - lastUsedMs) / 60_000L).coerceAtLeast(0L)
            } else {
                240L
            }

            val categoryCode = appInfo.category
            val score = RustBridge.computeHibernateScore(
                isAwake = isAwake,
                isUserTargeted = isTargeted,
                isSystemApp = isSystem,
                category = categoryCode,
                minutesSinceLastUsed = minutesSinceUsed,
                hasBackgroundServices = servicesCount > 0
            )

            results.add(
                ManagedAppInfo(
                    packageName = pkgName,
                    label = label,
                    icon = icon,
                    isAwake = isAwake,
                    isTargeted = isTargeted,
                    isWhitelisted = isWhitelisted,
                    isCriticalProtected = isCritical,
                    isSystemApp = isSystem,
                    categoryLabel = mapCategoryLabelVi(categoryCode, isSystem),
                    hibernateScore = score,
                    lastUsedTimestampMs = lastUsedMs,
                    declaredServicesCount = servicesCount
                )
            )
        }

        // Sort: Targeted first -> higher Rust priority score -> alphabetical
        results.sortedWith(
            compareByDescending<ManagedAppInfo> { it.isTargeted }
                .thenByDescending { it.isAwake }
                .thenByDescending { it.hibernateScore }
                .thenBy { it.label.lowercase() }
        )
    }

    private fun resolveDynamicCriticalPackages(context: Context, pm: PackageManager): Set<String> {
        val set = mutableSetOf<String>()
        // Default Home Launcher
        val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val resolveHome = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.resolveActivity(homeIntent, PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()))
        } else {
            @Suppress("DEPRECATION")
            pm.resolveActivity(homeIntent, PackageManager.MATCH_DEFAULT_ONLY)
        }
        resolveHome?.activityInfo?.packageName?.let { set.add(it) }

        // Default Input Method (Keyboard)
        val defaultIme = runCatching {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
        }.getOrNull()
        defaultIme?.substringBefore('/')?.takeIf { it.contains('.') }?.let { set.add(it) }

        return set
    }

    private fun queryRecentUsageMap(context: Context, nowMs: Long): Map<String, Long> {
        if (!hasUsageStatsPermission(context)) return emptyMap()
        val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
            ?: return emptyMap()
        val startMs = nowMs - 48L * 60L * 60L * 1000L // Last 48 hours
        val stats = runCatching {
            usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, startMs, nowMs)
        }.getOrNull() ?: return emptyMap()

        val map = HashMap<String, Long>(stats.size)
        for (entry in stats) {
            val prev = map[entry.packageName] ?: 0L
            if (entry.lastTimeUsed > prev) {
                map[entry.packageName] = entry.lastTimeUsed
            }
        }
        return map
    }

    private fun mapCategoryLabelVi(category: Int, isSystem: Boolean): String {
        return when (category) {
            ApplicationInfo.CATEGORY_SOCIAL -> "Mạng xã hội"
            ApplicationInfo.CATEGORY_GAME -> "Trò chơi"
            ApplicationInfo.CATEGORY_VIDEO -> "Video & Giải trí"
            ApplicationInfo.CATEGORY_AUDIO -> "Âm thanh & Nhạc"
            ApplicationInfo.CATEGORY_IMAGE -> "Ảnh & Đồ họa"
            ApplicationInfo.CATEGORY_NEWS -> "Tin tức"
            ApplicationInfo.CATEGORY_MAPS -> "Bản đồ & Di chuyển"
            ApplicationInfo.CATEGORY_PRODUCTIVITY -> "Công việc"
            else -> if (isSystem) "Hệ thống" else "Ứng dụng"
        }
    }
}

package vn.dormant.app.service

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import vn.dormant.app.MainActivity
import vn.dormant.app.data.AppScanner
import vn.dormant.app.data.FrostifyPreferences
import vn.dormant.app.model.EngineMode
import vn.dormant.app.model.RootStatus
import vn.dormant.app.model.ShizukuStatus
import vn.dormant.app.model.TargetQueueItem
import vn.dormant.app.root.RootController
import vn.dormant.app.shizuku.ShizukuController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Android Quick Settings Tile ("Ngủ đông nhanh") for instant 1-tap background cleanup from the status bar.
 * Supports silent in-place hibernation when Root or Shizuku is active, or launches Accessibility flow.
 */
class HibernateTileService : TileService() {

    private var tileScope: CoroutineScope? = null

    override fun onStartListening() {
        super.onStartListening()
        tileScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        refreshTileSubtitle()
    }

    override fun onStopListening() {
        tileScope?.cancel()
        tileScope = null
        super.onStopListening()
    }

    override fun onClick() {
        super.onClick()
        val scope = tileScope ?: CoroutineScope(SupervisorJob() + Dispatchers.Main)
        scope.launch {
            val prefs = FrostifyPreferences(applicationContext)
            val settings = prefs.settingsFlow.first()
            val apps = AppScanner.scanInstalledApps(
                context = applicationContext,
                targetedPackages = settings.targetedPackages,
                whitelistedPackages = settings.whitelistedPackages,
                includeSystemApps = settings.showSystemApps
            )
            val targets = apps
                .filter { it.isAwake && it.isTargeted && !it.isWhitelisted && !it.isCriticalProtected }
                .map { TargetQueueItem(it.packageName, it.label) }

            val rootReady = settings.engineMode == EngineMode.ROOT ||
                (settings.engineMode == EngineMode.SMART_HYBRID &&
                    (RootController.environment.value.status == RootStatus.GRANTED || settings.rootPreviouslyGranted))

            if (targets.isNotEmpty() && rootReady) {
                qsTile?.apply {
                    state = Tile.STATE_ACTIVE
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        subtitle = "Root: đang đóng ${targets.size} ứng dụng..."
                    }
                    updateTile()
                }
                val rootResult = RootController.hibernateBatch(
                    context = applicationContext,
                    targets = targets,
                    deepBackgroundRestrict = settings.rootDeepFreeze
                ) { _, _, _ -> }

                if (rootResult.isSuccess) {
                    refreshTileSubtitle()
                    return@launch
                }
            }

            val shizukuReady = (settings.engineMode == EngineMode.SHIZUKU ||
                settings.engineMode == EngineMode.SMART_HYBRID) &&
                ShizukuController.refreshStatus(applicationContext) == ShizukuStatus.READY

            if (targets.isNotEmpty() && shizukuReady) {
                qsTile?.apply {
                    state = Tile.STATE_ACTIVE
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        subtitle = "Shizuku: đang đóng ${targets.size} ứng dụng..."
                    }
                    updateTile()
                }
                ShizukuController.hibernateBatch(applicationContext, targets) { _, _, _ -> }
                refreshTileSubtitle()
            } else {
                // Launch Frostify quick hibernate flow (collapses Quick Settings shade cleanly on Android 14/15+)
                val intent = Intent(applicationContext, MainActivity::class.java).apply {
                    action = "vn.dormant.app.ACTION_QUICK_HIBERNATE"
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    val pi = PendingIntent.getActivity(
                        applicationContext,
                        101,
                        intent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                    startActivityAndCollapse(pi)
                } else {
                    @Suppress("DEPRECATION")
                    startActivityAndCollapse(intent)
                }
            }
        }
    }

    private fun refreshTileSubtitle() {
        val tile = qsTile ?: return
        tileScope?.launch {
            val prefs = FrostifyPreferences(applicationContext)
            val settings = prefs.settingsFlow.first()
            val apps = AppScanner.scanInstalledApps(
                context = applicationContext,
                targetedPackages = settings.targetedPackages,
                whitelistedPackages = settings.whitelistedPackages,
                includeSystemApps = settings.showSystemApps
            )
            val awakeTargets = apps.count {
                it.isAwake && it.isTargeted && !it.isWhitelisted && !it.isCriticalProtected
            }
            tile.state = if (awakeTargets > 0) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            tile.label = "Ngủ đông nhanh"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                tile.subtitle = if (awakeTargets > 0) {
                    "$awakeTargets ứng dụng đang thức"
                } else {
                    "Mọi ứng dụng đã ngủ"
                }
            }
            tile.updateTile()
        }
    }
}

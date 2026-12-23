package vn.dormant.app.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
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
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Listens for screen-off events while Frostify is active and triggers automatic hibernation
 * after a configurable grace period (cancelling immediately if the user wakes the screen,
 * and respecting active music/media playback via [AudioManager.isMusicActive]).
 */
object ScreenOffHibernateManager {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var pendingJob: Job? = null
    private var registered = false

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> scheduleScreenOffHibernation(context.applicationContext)
                Intent.ACTION_SCREEN_ON, Intent.ACTION_USER_PRESENT -> {
                    pendingJob?.cancel()
                    pendingJob = null
                }
            }
        }
    }

    fun register(context: Context) {
        if (registered) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        context.applicationContext.registerReceiver(receiver, filter)
        registered = true
    }

    private fun scheduleScreenOffHibernation(appContext: Context) {
        pendingJob?.cancel()
        pendingJob = scope.launch {
            val prefs = FrostifyPreferences(appContext)
            val snapshot = prefs.settingsFlow.first()
            if (!snapshot.autoHibernateOnScreenOff) return@launch

            // Wait grace delay (default 45s) so quick screen lock/unlock doesn't kill active work
            delay(snapshot.screenOffDelaySeconds.coerceAtLeast(5) * 1000L)

            // Guard: If user is listening to Spotify / YouTube Music / Podcast with screen off, protect audio apps!
            val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            val isPlayingAudio = audioManager?.isMusicActive == true

            val apps = AppScanner.scanInstalledApps(
                context = appContext,
                targetedPackages = snapshot.targetedPackages,
                whitelistedPackages = snapshot.whitelistedPackages,
                includeSystemApps = snapshot.showSystemApps
            )

            val awakeTargets = apps
                .filter { app ->
                    app.isAwake &&
                        app.isTargeted &&
                        !app.isWhitelisted &&
                        !app.isCriticalProtected &&
                        !(isPlayingAudio && app.categoryLabel == "Âm thanh & Nhạc")
                }
                .map { TargetQueueItem(it.packageName, it.label) }

            if (awakeTargets.isEmpty()) return@launch

            // Priority cascade when screen is off: Root (uid=0) -> Shizuku (uid=2000) -> Accessibility
            val canUseRoot = snapshot.engineMode == EngineMode.ROOT ||
                (snapshot.engineMode == EngineMode.SMART_HYBRID &&
                    (RootController.environment.value.status == RootStatus.GRANTED || snapshot.rootPreviouslyGranted))

            if (canUseRoot) {
                val res = RootController.hibernateBatch(
                    context = appContext,
                    targets = awakeTargets,
                    deepBackgroundRestrict = snapshot.rootDeepFreeze
                ) { _, _, _ -> }
                if (res.isSuccess) return@launch
            }

            val canUseShizuku = (snapshot.engineMode == EngineMode.SHIZUKU ||
                snapshot.engineMode == EngineMode.SMART_HYBRID) &&
                ShizukuController.refreshStatus(appContext) == ShizukuStatus.READY

            if (canUseShizuku) {
                ShizukuController.hibernateBatch(appContext, awakeTargets) { _, _, _ -> }
            } else if (FrostifyAccessibilityService.isConnected.value) {
                FrostifyAccessibilityService.startBatchHibernation(
                    targets = awakeTargets,
                    showCurtainOverlay = false
                )
            }
        }
    }
}

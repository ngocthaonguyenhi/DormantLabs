package vn.dormant.app

import android.app.Application
import vn.dormant.app.data.FrostifyPreferences
import vn.dormant.app.model.EngineMode
import vn.dormant.app.nativebridge.RustBridge
import vn.dormant.app.root.RootController
import vn.dormant.app.service.ScreenOffHibernateManager
import vn.dormant.app.shizuku.ShizukuController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class FrostifyApp : Application() {

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        // Pre-warm native Rust core (`libfrostify_core.so`)
        RustBridge.engineVersion()

        // Passive non-intrusive probe for Root Managers (Magisk / KernelSU / APatch) & Shizuku
        RootController.probePassive(this)
        ShizukuController.initialize(this)
        ScreenOffHibernateManager.register(this)

        // If user previously authorized Root or selected Root mode, silently warm up uid=0 status
        appScope.launch {
            val prefs = FrostifyPreferences(this@FrostifyApp).settingsFlow.first()
            if (prefs.rootPreviouslyGranted || prefs.engineMode == EngineMode.ROOT) {
                RootController.requestAndVerifyRoot(this@FrostifyApp)
            }
        }
    }
}

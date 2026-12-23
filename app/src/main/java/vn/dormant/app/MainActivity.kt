package vn.dormant.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import vn.dormant.app.ui.FrostifyHomeScreen
import vn.dormant.app.ui.MainViewModel
import vn.dormant.app.ui.theme.FrostifyTheme

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleQuickActionIntent(intent)

        setContent {
            FrostifyTheme {
                val state by viewModel.uiState.collectAsStateWithLifecycle()

                FrostifyHomeScreen(
                    state = state,
                    onRefresh = { viewModel.refreshSystemAndApps(showLoadingSpinner = true) },
                    onSearchChange = viewModel::onSearchQueryChange,
                    onSelectTab = viewModel::onSelectTab,
                    onToggleTarget = viewModel::toggleTargetApp,
                    onSelectRecommended = viewModel::selectRecommendedAwakeApps,
                    onToggleWhitelist = viewModel::toggleWhitelistApp,
                    onHibernateAllTargets = { viewModel.triggerHibernation(null) },
                    onHibernateSingle = { app -> viewModel.triggerHibernation(app) },
                    onSelectEngine = viewModel::setEngineMode,
                    onRequestRoot = viewModel::requestRootAccess,
                    onToggleRootDeepFreeze = viewModel::setRootDeepFreeze,
                    onToggleCurtainOverlay = viewModel::setUseCurtainOverlay,
                    onToggleShowSystemApps = viewModel::setShowSystemApps,
                    onToggleAutoScreenOff = viewModel::setAutoHibernateOnScreenOff,
                    onChangeScreenOffDelay = viewModel::setScreenOffDelaySeconds,
                    onDismissSetupPrompt = viewModel::dismissSetupPrompt,
                    onDismissBanner = viewModel::dismissResultBanner
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleQuickActionIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        // Refresh FLAG_STOPPED, Accessibility, UsageStats, and Shizuku states upon returning
        viewModel.refreshSystemAndApps(showLoadingSpinner = false)
    }

    private fun handleQuickActionIntent(intent: Intent?) {
        if (intent?.action == "vn.dormant.app.ACTION_QUICK_HIBERNATE") {
            intent.action = Intent.ACTION_MAIN
            window.decorView.postDelayed({
                viewModel.triggerHibernation(null)
            }, 350L)
        }
    }
}

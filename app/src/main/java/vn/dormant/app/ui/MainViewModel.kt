package vn.dormant.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import vn.dormant.app.data.AppScanner
import vn.dormant.app.data.FrostifyPreferences
import vn.dormant.app.data.UserSettingsSnapshot
import vn.dormant.app.model.AppListTab
import vn.dormant.app.model.EngineMode
import vn.dormant.app.model.HibernationSessionState
import vn.dormant.app.model.ManagedAppInfo
import vn.dormant.app.model.RootEnvironmentInfo
import vn.dormant.app.model.RootStatus
import vn.dormant.app.model.ShizukuStatus
import vn.dormant.app.model.TargetQueueItem
import vn.dormant.app.nativebridge.RustBridge
import vn.dormant.app.nativebridge.SystemMemoryInfo
import vn.dormant.app.root.RootController
import vn.dormant.app.service.FrostifyAccessibilityService
import vn.dormant.app.shizuku.ShizukuController
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class RequiredSetupPrompt {
    NONE,
    ENABLE_ACCESSIBILITY,
    ENABLE_SHIZUKU,
    ENABLE_ROOT
}

data class FrostifyUiState(
    val isLoading: Boolean = true,
    val apps: List<ManagedAppInfo> = emptyList(),
    val searchQuery: String = "",
    val selectedTab: AppListTab = AppListTab.AWAKE,
    val settings: UserSettingsSnapshot = UserSettingsSnapshot(),
    val memoryInfo: SystemMemoryInfo = SystemMemoryInfo(0, 0, 0, 0, 0, false),
    val rustEngineVersion: String = RustBridge.engineVersion(),
    val isAccessibilityEnabled: Boolean = false,
    val shizukuStatus: ShizukuStatus = ShizukuStatus.NOT_INSTALLED,
    val rootEnv: RootEnvironmentInfo = RootEnvironmentInfo(),
    val hasUsageStatsPermission: Boolean = false,
    val session: HibernationSessionState = HibernationSessionState(),
    val setupPrompt: RequiredSetupPrompt = RequiredSetupPrompt.NONE
) {
    val awakeApps: List<ManagedAppInfo>
        get() = apps.filter { it.isAwake && !it.isWhitelisted && !it.isCriticalProtected }

    val hibernatedApps: List<ManagedAppInfo>
        get() = apps.filter { !it.isAwake && !it.isWhitelisted && !it.isCriticalProtected }

    val protectedApps: List<ManagedAppInfo>
        get() = apps.filter { it.isWhitelisted || it.isCriticalProtected }

    val readyToHibernateTargets: List<ManagedAppInfo>
        get() = awakeApps.filter { it.isTargeted }

    val effectiveEngineLabel: String
        get() = when (settings.engineMode) {
            EngineMode.ACCESSIBILITY -> "Trợ lý Trợ năng"
            EngineMode.SHIZUKU -> "Shizuku Tăng tốc"
            EngineMode.ROOT -> "Root (${rootEnv.providerName})"
            EngineMode.SMART_HYBRID -> when {
                rootEnv.status == RootStatus.GRANTED -> "Tự động (Root)"
                shizukuStatus == ShizukuStatus.READY -> "Tự động (Shizuku)"
                else -> "Tự động (Trợ năng)"
            }
        }
}

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val preferences = FrostifyPreferences(appContext)

    private val _isLoading = MutableStateFlow(true)
    private val _rawApps = MutableStateFlow<List<ManagedAppInfo>>(emptyList())
    private val _searchQuery = MutableStateFlow("")
    private val _selectedTab = MutableStateFlow(AppListTab.AWAKE)
    private val _memoryInfo = MutableStateFlow(RustBridge.readMemorySnapshot())
    private val _accessibilitySettingEnabled = MutableStateFlow(
        FrostifyAccessibilityService.isEnabledInSystemSettings(appContext)
    )
    private val _hasUsageStats = MutableStateFlow(AppScanner.hasUsageStatsPermission(appContext))
    private val _setupPrompt = MutableStateFlow(RequiredSetupPrompt.NONE)
    private val _latestSettings = MutableStateFlow(UserSettingsSnapshot())

    val uiState: StateFlow<FrostifyUiState> = combine(
        combine(_isLoading, _rawApps, _searchQuery, _selectedTab) { loading, apps, query, tab ->
            Quad(loading, apps, query, tab)
        },
        combine(
            preferences.settingsFlow,
            _memoryInfo,
            FrostifyAccessibilityService.isConnected,
            ShizukuController.status
        ) { settings, mem, a11yConnected, shizuku ->
            Quad(settings, mem, a11yConnected || _accessibilitySettingEnabled.value, shizuku)
        },
        combine(
            RootController.environment,
            FrostifyAccessibilityService.sessionState,
            _hasUsageStats,
            _setupPrompt
        ) { rootEnv, session, usagePerm, prompt ->
            Quad(rootEnv, session, usagePerm, prompt)
        }
    ) { listPart, sysPart, extraPart ->
        val settings = sysPart.first
        _latestSettings.value = settings

        val syncedApps = listPart.second.map { app ->
            app.copy(
                isTargeted = app.packageName in settings.targetedPackages,
                isWhitelisted = app.packageName in settings.whitelistedPackages
            )
        }

        FrostifyUiState(
            isLoading = listPart.first,
            apps = syncedApps,
            searchQuery = listPart.third,
            selectedTab = listPart.fourth,
            settings = settings,
            memoryInfo = sysPart.second,
            rustEngineVersion = RustBridge.engineVersion(),
            isAccessibilityEnabled = sysPart.third,
            shizukuStatus = sysPart.fourth,
            rootEnv = extraPart.first,
            hasUsageStatsPermission = extraPart.third,
            session = extraPart.second,
            setupPrompt = extraPart.fourth
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = FrostifyUiState()
    )

    init {
        refreshSystemAndApps(showLoadingSpinner = true)

        viewModelScope.launch {
            var wasRunning = false
            FrostifyAccessibilityService.sessionState.collect { session ->
                if (wasRunning && !session.isRunning) {
                    delay(300L)
                    refreshSystemAndApps(showLoadingSpinner = false)
                }
                wasRunning = session.isRunning
            }
        }
    }

    fun refreshSystemAndApps(showLoadingSpinner: Boolean = false) {
        viewModelScope.launch {
            if (showLoadingSpinner) _isLoading.value = true
            _memoryInfo.value = RustBridge.readMemorySnapshot()
            _accessibilitySettingEnabled.value =
                FrostifyAccessibilityService.isEnabledInSystemSettings(appContext)
            _hasUsageStats.value = AppScanner.hasUsageStatsPermission(appContext)
            ShizukuController.refreshStatus(appContext)
            RootController.probePassive(appContext)

            val s = _latestSettings.value
            val scanned = AppScanner.scanInstalledApps(
                context = appContext,
                targetedPackages = s.targetedPackages,
                whitelistedPackages = s.whitelistedPackages,
                includeSystemApps = s.showSystemApps
            )
            _rawApps.value = scanned
            _isLoading.value = false
        }
    }

    fun onSearchQueryChange(query: String) {
        _searchQuery.value = query
    }

    fun onSelectTab(tab: AppListTab) {
        _selectedTab.value = tab
    }

    fun dismissSetupPrompt() {
        _setupPrompt.value = RequiredSetupPrompt.NONE
    }

    fun dismissResultBanner() {
        FrostifyAccessibilityService.clearBanner()
    }

    fun toggleTargetApp(packageName: String) {
        viewModelScope.launch {
            val added = preferences.toggleTargetedPackage(packageName)
            if (!added) {
                // If user removed app from hibernation targets, restore any Root Deep Freeze AppOps
                RootController.restoreDeepRestrictedPackage(packageName)
            }
        }
    }

    fun selectRecommendedAwakeApps() {
        viewModelScope.launch {
            val recommended = _rawApps.value
                .filter {
                    it.isAwake &&
                        !it.isSystemApp &&
                        !it.isWhitelisted &&
                        !it.isCriticalProtected &&
                        it.hibernateScore >= 60
                }
                .map { it.packageName }
            if (recommended.isNotEmpty()) {
                preferences.addTargetedPackages(recommended)
            }
        }
    }

    fun toggleWhitelistApp(packageName: String) {
        viewModelScope.launch {
            val whitelisted = preferences.toggleWhitelistedPackage(packageName)
            if (whitelisted) {
                // Restore full background & wakelock AppOps immediately when whitelisted
                RootController.restoreDeepRestrictedPackage(packageName)
            }
        }
    }

    fun setEngineMode(mode: EngineMode) {
        viewModelScope.launch {
            preferences.setEngineMode(mode)
            if (mode == EngineMode.ROOT) {
                requestRootAccess()
            } else {
                ShizukuController.refreshStatus(appContext)
            }
        }
    }

    fun requestRootAccess() {
        viewModelScope.launch {
            val env = RootController.requestAndVerifyRoot(appContext)
            preferences.setRootPreviouslyGranted(env.status == RootStatus.GRANTED)
        }
    }

    fun setRootDeepFreeze(enabled: Boolean) {
        viewModelScope.launch {
            preferences.setRootDeepFreeze(enabled)
        }
    }

    fun setUseCurtainOverlay(enabled: Boolean) {
        viewModelScope.launch {
            preferences.setUseCurtainOverlay(enabled)
        }
    }

    fun setShowSystemApps(enabled: Boolean) {
        viewModelScope.launch {
            preferences.setShowSystemApps(enabled)
            delay(100L)
            refreshSystemAndApps(showLoadingSpinner = true)
        }
    }

    fun setAutoHibernateOnScreenOff(enabled: Boolean) {
        viewModelScope.launch {
            preferences.setAutoHibernateOnScreenOff(enabled)
        }
    }

    fun setScreenOffDelaySeconds(seconds: Int) {
        viewModelScope.launch {
            preferences.setScreenOffDelaySeconds(seconds)
        }
    }

    /**
     * Triggers hibernation routing across the 3 engines:
     * - Default: Accessibility Service (non-intrusive)
     * - Optional ADB: Shizuku UserService
     * - Optional Highest Privilege: Root Superuser (`uid=0` + optional AppOps Deep Freeze)
     * - Smart Hybrid: `Root -> Shizuku -> Accessibility`
     */
    fun triggerHibernation(singleApp: ManagedAppInfo? = null) {
        val state = uiState.value
        val candidates = if (singleApp != null) {
            listOf(singleApp).filter { it.isAwake && !it.isCriticalProtected }
        } else {
            state.readyToHibernateTargets
        }

        if (candidates.isEmpty()) return

        val queue = candidates.map { TargetQueueItem(it.packageName, it.label) }
        val rootReady = RootController.environment.value.status == RootStatus.GRANTED
        val shizukuReady = ShizukuController.refreshStatus(appContext) == ShizukuStatus.READY
        val a11yReady = FrostifyAccessibilityService.isConnected.value

        when (state.settings.engineMode) {
            EngineMode.ROOT -> {
                if (rootReady) {
                    executeRootHibernation(queue, state.settings.rootDeepFreeze)
                } else {
                    viewModelScope.launch {
                        val verified = RootController.requestAndVerifyRoot(appContext)
                        if (verified.status == RootStatus.GRANTED) {
                            preferences.setRootPreviouslyGranted(true)
                            executeRootHibernation(queue, state.settings.rootDeepFreeze)
                        } else {
                            _setupPrompt.value = RequiredSetupPrompt.ENABLE_ROOT
                        }
                    }
                }
            }

            EngineMode.SHIZUKU -> {
                if (!shizukuReady) {
                    _setupPrompt.value = RequiredSetupPrompt.ENABLE_SHIZUKU
                    return
                }
                executeShizukuHibernation(queue)
            }

            EngineMode.SMART_HYBRID -> {
                when {
                    rootReady -> executeRootHibernation(queue, state.settings.rootDeepFreeze)
                    shizukuReady -> executeShizukuHibernation(queue)
                    a11yReady -> startAccessibilityFlow(queue, state.settings.useCurtainOverlay)
                    else -> _setupPrompt.value = RequiredSetupPrompt.ENABLE_ACCESSIBILITY
                }
            }

            EngineMode.ACCESSIBILITY -> {
                startAccessibilityFlow(queue, state.settings.useCurtainOverlay)
            }
        }
    }

    private fun startAccessibilityFlow(queue: List<TargetQueueItem>, showOverlay: Boolean) {
        if (!FrostifyAccessibilityService.isConnected.value) {
            _setupPrompt.value = RequiredSetupPrompt.ENABLE_ACCESSIBILITY
            return
        }
        val started = FrostifyAccessibilityService.startBatchHibernation(
            targets = queue,
            showCurtainOverlay = showOverlay
        )
        if (!started) {
            _setupPrompt.value = RequiredSetupPrompt.ENABLE_ACCESSIBILITY
        }
    }

    private fun executeRootHibernation(queue: List<TargetQueueItem>, deepFreeze: Boolean) {
        viewModelScope.launch {
            val startTime = System.currentTimeMillis()
            FrostifyAccessibilityService.updateExternalSessionState(
                HibernationSessionState(
                    isRunning = true,
                    activeEngine = EngineMode.ROOT,
                    currentIndex = 0,
                    totalCount = queue.size,
                    currentAppLabel = queue.first().label,
                    currentPackageName = queue.first().packageName
                )
            )

            val result = RootController.hibernateBatch(
                context = appContext,
                targets = queue,
                deepBackgroundRestrict = deepFreeze
            ) { idx, total, item ->
                FrostifyAccessibilityService.updateExternalSessionState(
                    HibernationSessionState(
                        isRunning = true,
                        activeEngine = EngineMode.ROOT,
                        currentIndex = idx,
                        totalCount = total,
                        currentAppLabel = item.label,
                        currentPackageName = item.packageName
                    )
                )
            }

            val elapsedMs = (System.currentTimeMillis() - startTime).coerceAtLeast(1L)
            val provider = RootController.environment.value.providerName
            val modeTag = if (deepFreeze) "ngủ đông sâu" else "đóng chạy nền"

            val banner = result.fold(
                onSuccess = { count ->
                    "🔥 Root ($provider) đã $modeTag $count ứng dụng trong ${elapsedMs}ms!"
                },
                onFailure = { err ->
                    "Lỗi quyền Root: ${err.message ?: "Không xác định"}"
                }
            )

            FrostifyAccessibilityService.updateExternalSessionState(
                HibernationSessionState(
                    isRunning = false,
                    activeEngine = EngineMode.ROOT,
                    hibernatedCount = result.getOrDefault(0),
                    lastResultBanner = banner
                )
            )

            delay(160L)
            refreshSystemAndApps(showLoadingSpinner = false)
        }
    }

    private fun executeShizukuHibernation(queue: List<TargetQueueItem>) {
        viewModelScope.launch {
            val startTime = System.currentTimeMillis()
            FrostifyAccessibilityService.updateExternalSessionState(
                HibernationSessionState(
                    isRunning = true,
                    activeEngine = EngineMode.SHIZUKU,
                    currentIndex = 0,
                    totalCount = queue.size,
                    currentAppLabel = queue.first().label,
                    currentPackageName = queue.first().packageName
                )
            )

            val result = ShizukuController.hibernateBatch(
                context = appContext,
                targets = queue
            ) { idx, total, item ->
                FrostifyAccessibilityService.updateExternalSessionState(
                    HibernationSessionState(
                        isRunning = true,
                        activeEngine = EngineMode.SHIZUKU,
                        currentIndex = idx,
                        totalCount = total,
                        currentAppLabel = item.label,
                        currentPackageName = item.packageName
                    )
                )
            }

            val elapsedMs = (System.currentTimeMillis() - startTime).coerceAtLeast(1L)
            val banner = result.fold(
                onSuccess = { count ->
                    "⚡ Shizuku đã đóng chạy nền $count ứng dụng trong ${elapsedMs}ms!"
                },
                onFailure = { err ->
                    "Lỗi Shizuku: ${err.message ?: "Không xác định"}"
                }
            )

            FrostifyAccessibilityService.updateExternalSessionState(
                HibernationSessionState(
                    isRunning = false,
                    activeEngine = EngineMode.SHIZUKU,
                    hibernatedCount = result.getOrDefault(0),
                    lastResultBanner = banner
                )
            )

            delay(180L)
            refreshSystemAndApps(showLoadingSpinner = false)
        }
    }
}

private data class Quad<A, B, C, D>(
    val first: A,
    val second: B,
    val third: C,
    val fourth: D
)

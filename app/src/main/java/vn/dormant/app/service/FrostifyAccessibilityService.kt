package vn.dormant.app.service

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import vn.dormant.app.MainActivity
import vn.dormant.app.model.EngineMode
import vn.dormant.app.model.HibernationSessionState
import vn.dormant.app.model.TargetQueueItem
import vn.dormant.app.nativebridge.AccessibilityActionType
import vn.dormant.app.nativebridge.RustBridge
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.ArrayDeque

/**
 * Default Non-Intrusive Hibernation Engine powered by Android AccessibilityService + Native Rust FSM.
 *
 * Features:
 * - Zero system tampering (no Root, no ADB required).
 * - Uses [WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY] to render a calm frosted dark curtain
 *   during automated hibernation so users don't see rapid Settings screen flashes.
 * - Delegates UI node matching and anti-uninstall guardrails to `libfrostify_core.so` (Rust).
 */
class FrostifyAccessibilityService : AccessibilityService() {

    companion object {
        private const val STAGE_FIND_FORCE_STOP = 0
        private const val STAGE_CONFIRM_DIALOG = 1
        private const val PER_APP_TIMEOUT_MS = 4500L
        private const val WATCHDOG_INTERVAL_MS = 320L

        @Volatile
        private var instance: FrostifyAccessibilityService? = null

        private val _isConnected = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

        private val _sessionState = MutableStateFlow(HibernationSessionState())
        val sessionState: StateFlow<HibernationSessionState> = _sessionState.asStateFlow()

        fun isEnabledInSystemSettings(context: Context): Boolean {
            if (_isConnected.value && instance != null) return true
            val expected = ComponentName(context, FrostifyAccessibilityService::class.java)
            val enabledServices = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: return false

            val splitter = TextUtils.SimpleStringSplitter(':')
            splitter.setString(enabledServices)
            while (splitter.hasNext()) {
                val component = ComponentName.unflattenFromString(splitter.next())
                if (component == expected) return true
            }
            return false
        }

        fun openAccessibilitySettings(context: Context) {
            val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { context.startActivity(intent) }
        }

        fun updateExternalSessionState(state: HibernationSessionState) {
            _sessionState.value = state
        }

        fun clearBanner() {
            _sessionState.value = _sessionState.value.copy(lastResultBanner = null)
        }

        fun startBatchHibernation(
            targets: List<TargetQueueItem>,
            showCurtainOverlay: Boolean = true
        ): Boolean {
            val service = instance ?: return false
            val safePackageSet = RustBridge.sanitizePackagesForShizuku(
                targets.map { it.packageName }
            ).toSet()
            val safeTargets = targets.filter { it.packageName in safePackageSet }
            if (safeTargets.isEmpty()) return false
            service.enqueueHibernationSession(safeTargets, showCurtainOverlay)
            return true
        }

        fun cancelActiveSession() {
            instance?.abortSession(reasonBanner = "Đã dừng tiến trình ngủ đông theo yêu cầu.")
        }
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val pendingQueue = ArrayDeque<TargetQueueItem>()

    private var currentTarget: TargetQueueItem? = null
    private var currentStage: Int = STAGE_FIND_FORCE_STOP
    private var scrollAttempts: Int = 0
    private var lastActionTimestampMs: Long = 0L
    private var appStartedTimestampMs: Long = 0L
    private var totalQueued: Int = 0
    private var processedIndex: Int = 0
    private var hibernatedCounter: Int = 0
    private var alreadyStoppedCounter: Int = 0
    private var useOverlayCurtain: Boolean = true

    // Frosted Accessibility Overlay views
    private var windowManager: WindowManager? = null
    private var overlayRootView: View? = null
    private var overlayCounterText: TextView? = null
    private var overlayAppNameText: TextView? = null
    private var overlayProgressBar: ProgressBar? = null

    private val watchdogRunnable = object : Runnable {
        override fun run() {
            val active = currentTarget ?: return
            val now = System.currentTimeMillis()
            if (now - appStartedTimestampMs > PER_APP_TIMEOUT_MS) {
                // Safety timeout for this package: back out and proceed to next app
                performGlobalAction(GLOBAL_ACTION_BACK)
                mainHandler.postDelayed({ advanceToNextPackage() }, 220L)
                return
            }
            inspectCurrentWindowAndAct(active)
            mainHandler.postDelayed(this, WATCHDOG_INTERVAL_MS)
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        windowManager = getSystemService(Context.WINDOW_SERVICE) as? WindowManager
        _isConnected.value = true
    }

    override fun onUnbind(intent: Intent?): Boolean {
        abortSession(reasonBanner = null)
        instance = null
        _isConnected.value = false
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        removeOverlayCurtain()
        instance = null
        _isConnected.value = false
        super.onDestroy()
    }

    override fun onInterrupt() {
        abortSession(reasonBanner = "Trợ lý Trợ năng bị gián đoạn.")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val active = currentTarget ?: return
        val pkg = event?.packageName?.toString().orEmpty()
        // Ignore our own overlay events
        if (pkg == packageName) return
        inspectCurrentWindowAndAct(active)
    }

    private fun enqueueHibernationSession(
        targets: List<TargetQueueItem>,
        showOverlay: Boolean
    ) {
        mainHandler.post {
            mainHandler.removeCallbacks(watchdogRunnable)
            pendingQueue.clear()
            pendingQueue.addAll(targets)
            totalQueued = targets.size
            processedIndex = 0
            hibernatedCounter = 0
            alreadyStoppedCounter = 0
            useOverlayCurtain = showOverlay

            if (useOverlayCurtain) {
                showOrUpdateOverlayCurtain()
            }

            advanceToNextPackage()
        }
    }

    private fun advanceToNextPackage() {
        mainHandler.removeCallbacks(watchdogRunnable)
        val next = pendingQueue.pollFirst()
        if (next == null) {
            finishSessionCleanly()
            return
        }

        currentTarget = next
        processedIndex++
        currentStage = STAGE_FIND_FORCE_STOP
        scrollAttempts = 0
        appStartedTimestampMs = System.currentTimeMillis()
        lastActionTimestampMs = 0L

        _sessionState.value = HibernationSessionState(
            isRunning = true,
            activeEngine = EngineMode.ACCESSIBILITY,
            currentIndex = processedIndex,
            totalCount = totalQueued,
            currentAppLabel = next.label,
            currentPackageName = next.packageName,
            hibernatedCount = hibernatedCounter,
            alreadySleepingCount = alreadyStoppedCounter
        )

        if (useOverlayCurtain) {
            showOrUpdateOverlayCurtain()
        }

        openAppDetailsSettings(next.packageName)
        mainHandler.postDelayed(watchdogRunnable, 280L)
    }

    private fun openAppDetailsSettings(targetPackage: String) {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", targetPackage, null)
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_NO_ANIMATION or
                    Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS
            )
        }
        runCatching { startActivity(intent) }
    }

    private fun inspectCurrentWindowAndAct(target: TargetQueueItem) {
        val now = System.currentTimeMillis()
        // Debounce rapid consecutive clicks (180ms guard)
        if (now - lastActionTimestampMs < 180L) return

        val root = findSettingsWindowRoot() ?: return
        val actionNodes = ArrayList<AccessibilityNodeInfo>(64)
        val serializedBuilder = StringBuilder(1024)

        collectAndSerializeNodes(root, actionNodes, serializedBuilder)
        if (actionNodes.isEmpty()) return

        val decision = RustBridge.decideAccessibilityStep(
            stage = currentStage,
            serializedNodes = serializedBuilder.toString(),
            scrollAttempts = scrollAttempts
        )

        when (decision.action) {
            AccessibilityActionType.CLICK_NODE -> {
                val targetNode = actionNodes.getOrNull(decision.nodeIndex) ?: return
                lastActionTimestampMs = now
                val clicked = targetNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                if (clicked) {
                    if (currentStage == STAGE_FIND_FORCE_STOP) {
                        currentStage = STAGE_CONFIRM_DIALOG
                    } else {
                        // Confirmation dialog clicked -> app is now hibernated!
                        hibernatedCounter++
                        currentTarget = null
                        mainHandler.removeCallbacks(watchdogRunnable)
                        mainHandler.postDelayed({
                            performGlobalAction(GLOBAL_ACTION_BACK)
                            mainHandler.postDelayed({ advanceToNextPackage() }, 180L)
                        }, 160L)
                    }
                }
            }

            AccessibilityActionType.ALREADY_STOPPED -> {
                alreadyStoppedCounter++
                currentTarget = null
                lastActionTimestampMs = now
                mainHandler.removeCallbacks(watchdogRunnable)
                performGlobalAction(GLOBAL_ACTION_BACK)
                mainHandler.postDelayed({ advanceToNextPackage() }, 160L)
            }

            AccessibilityActionType.SCROLL_FORWARD -> {
                val scrollNode = actionNodes.getOrNull(decision.nodeIndex) ?: return
                scrollAttempts++
                lastActionTimestampMs = now
                scrollNode.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
            }

            AccessibilityActionType.SAFETY_ABORT -> {
                // Unexpected dangerous dialog (e.g., Uninstall) -> dismiss immediately without clicking
                currentTarget = null
                lastActionTimestampMs = now
                mainHandler.removeCallbacks(watchdogRunnable)
                performGlobalAction(GLOBAL_ACTION_BACK)
                mainHandler.postDelayed({
                    performGlobalAction(GLOBAL_ACTION_BACK)
                    mainHandler.postDelayed({ advanceToNextPackage() }, 220L)
                }, 150L)
            }

            AccessibilityActionType.WAIT -> Unit
        }
    }

    private fun findSettingsWindowRoot(): AccessibilityNodeInfo? {
        val interactiveWindows = runCatching { windows }.getOrNull()
        if (!interactiveWindows.isNullOrEmpty()) {
            // Prefer non-Frostify active/top dialog or application window (Settings / SecurityCenter)
            val candidate = interactiveWindows.firstOrNull { win ->
                val r = win.root ?: return@firstOrNull false
                val pkg = r.packageName?.toString().orEmpty()
                pkg.isNotEmpty() && pkg != packageName && win.type == android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION
            }
            if (candidate?.root != null) return candidate.root
        }
        val activeRoot = rootInActiveWindow ?: return null
        if (activeRoot.packageName?.toString() == packageName) return null
        return activeRoot
    }

    /**
     * Flattens AccessibilityNodeInfo hierarchy into Rust FSM TSV lines while resolving
     * clickable ancestor containers (needed for Samsung OneUI & Xiaomi HyperOS compound action views).
     */
    private fun collectAndSerializeNodes(
        node: AccessibilityNodeInfo,
        actionNodes: MutableList<AccessibilityNodeInfo>,
        out: StringBuilder
    ) {
        if (actionNodes.size >= 180) return

        if (node.isVisibleToUser) {
            val rawText = sanitizeField(node.text)
            val rawDesc = sanitizeField(node.contentDescription)
            val viewId = sanitizeField(node.viewIdResourceName)
            val className = sanitizeField(node.className)

            val clickableDelegate = when {
                node.isClickable -> node
                rawText.isNotEmpty() || rawDesc.isNotEmpty() -> findClickableParent(node, maxDepth = 2)
                else -> null
            }

            val effectiveClickable = clickableDelegate != null
            val effectiveEnabled = node.isEnabled && (clickableDelegate?.isEnabled ?: true)
            val isScrollable = node.isScrollable

            if (rawText.isNotEmpty() || rawDesc.isNotEmpty() || viewId.isNotEmpty() || isScrollable || node.isClickable) {
                val index = actionNodes.size
                actionNodes.add(clickableDelegate ?: node)

                out.append(index).append('\t')
                    .append(viewId).append('\t')
                    .append(className).append('\t')
                    .append(rawText).append('\t')
                    .append(rawDesc).append('\t')
                    .append(if (effectiveClickable) '1' else '0').append('\t')
                    .append(if (effectiveEnabled) '1' else '0').append('\t')
                    .append(if (isScrollable) '1' else '0')
                    .append('\n')
            }
        }

        val count = node.childCount
        for (i in 0 until count) {
            val child = node.getChild(i) ?: continue
            collectAndSerializeNodes(child, actionNodes, out)
        }
    }

    private fun findClickableParent(node: AccessibilityNodeInfo, maxDepth: Int): AccessibilityNodeInfo? {
        var current: AccessibilityNodeInfo? = node.parent
        var depth = 0
        while (current != null && depth < maxDepth) {
            if (current.isClickable) return current
            current = current.parent
            depth++
        }
        return null
    }

    private fun sanitizeField(cs: CharSequence?): String {
        if (cs.isNullOrEmpty()) return ""
        return cs.toString()
            .replace('\t', ' ')
            .replace('\n', ' ')
            .replace('\r', ' ')
            .trim()
    }

    private fun finishSessionCleanly() {
        currentTarget = null
        pendingQueue.clear()
        removeOverlayCurtain()

        val summary = buildString {
            append("Đã ngủ đông $hibernatedCounter ứng dụng")
            if (alreadyStoppedCounter > 0) {
                append(" ($alreadyStoppedCounter đã nghỉ sẵn)")
            }
            append(" bằng Trợ lý Trợ năng.")
        }

        _sessionState.value = HibernationSessionState(
            isRunning = false,
            activeEngine = EngineMode.ACCESSIBILITY,
            hibernatedCount = hibernatedCounter,
            alreadySleepingCount = alreadyStoppedCounter,
            lastResultBanner = summary
        )

        // Return smoothly to Frostify
        val returnIntent = Intent(this, MainActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP
            )
        }
        runCatching { startActivity(returnIntent) }
    }

    private fun abortSession(reasonBanner: String?) {
        mainHandler.post {
            mainHandler.removeCallbacks(watchdogRunnable)
            currentTarget = null
            pendingQueue.clear()
            removeOverlayCurtain()
            _sessionState.value = HibernationSessionState(
                isRunning = false,
                lastResultBanner = reasonBanner
            )
        }
    }

    private fun showOrUpdateOverlayCurtain() {
        val wm = windowManager ?: return
        val state = _sessionState.value

        if (overlayRootView == null) {
            val container = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setBackgroundColor(Color.parseColor("#EA091514"))
                setPadding(dp(28), dp(32), dp(28), dp(32))
            }

            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dp(28).toFloat()
                    setColor(Color.parseColor("#FF112523"))
                    setStroke(dp(1), Color.parseColor("#335EEAD4"))
                }
                setPadding(dp(28), dp(28), dp(28), dp(24))
            }

            val badge = TextView(this).apply {
                text = "❄ FROSTIFY • ĐANG NGỦ ĐÔNG"
                setTextColor(Color.parseColor("#5EEAD4"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                typeface = Typeface.DEFAULT_BOLD
                letterSpacing = 0.08f
            }

            val appTitle = TextView(this).apply {
                text = state.currentAppLabel.ifEmpty { "Đang chuẩn bị..." }
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                setPadding(0, dp(14), 0, dp(6))
            }

            val counter = TextView(this).apply {
                text = "Ứng dụng ${state.currentIndex} / ${state.totalCount}"
                setTextColor(Color.parseColor("#A7C4C0"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                gravity = Gravity.CENTER
            }

            val progress = ProgressBar(
                this,
                null,
                android.R.attr.progressBarStyleHorizontal
            ).apply {
                max = state.totalCount.coerceAtLeast(1)
                this.progress = state.currentIndex
                setPadding(0, dp(18), 0, dp(18))
            }

            val stopBtn = Button(this).apply {
                text = "Dừng ngay"
                isAllCaps = false
                setTextColor(Color.parseColor("#FFDAD6"))
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dp(18).toFloat()
                    setColor(Color.parseColor("#3393000A"))
                    setStroke(dp(1), Color.parseColor("#66FFB4AB"))
                }
                setPadding(dp(22), dp(10), dp(22), dp(10))
                setOnClickListener { cancelActiveSession() }
            }

            card.addView(badge)
            card.addView(appTitle)
            card.addView(counter)
            card.addView(
                progress,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            )
            card.addView(stopBtn)

            container.addView(
                card,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            )

            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            )

            runCatching {
                wm.addView(container, params)
                overlayRootView = container
                overlayAppNameText = appTitle
                overlayCounterText = counter
                overlayProgressBar = progress
            }
        } else {
            overlayAppNameText?.text = state.currentAppLabel
            overlayCounterText?.text = "Ứng dụng ${state.currentIndex} / ${state.totalCount}"
            overlayProgressBar?.max = state.totalCount.coerceAtLeast(1)
            overlayProgressBar?.progress = state.currentIndex
        }
    }

    private fun removeOverlayCurtain() {
        val view = overlayRootView ?: return
        runCatching { windowManager?.removeViewImmediate(view) }
        overlayRootView = null
        overlayAppNameText = null
        overlayCounterText = null
        overlayProgressBar = null
    }

    private fun dp(value: Int): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            resources.displayMetrics
        ).toInt()
    }
}

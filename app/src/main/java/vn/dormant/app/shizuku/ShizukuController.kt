package vn.dormant.app.shizuku

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.net.Uri
import android.os.IBinder
import vn.dormant.app.BuildConfig
import vn.dormant.app.model.ShizukuStatus
import vn.dormant.app.model.TargetQueueItem
import vn.dormant.app.nativebridge.RustBridge
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import rikka.shizuku.Shizuku

/**
 * Manages Shizuku binder lifecycle, runtime permission requests, and privileged AIDL UserService execution.
 */
object ShizukuController {

    private const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"
    private const val REQUEST_CODE_PERMISSION = 4091

    private val _status = MutableStateFlow(ShizukuStatus.NOT_INSTALLED)
    val status: StateFlow<ShizukuStatus> = _status.asStateFlow()

    private val bindMutex = Mutex()
    private var cachedService: IShizukuForceStopService? = null
    private var isInitialized = false

    private val binderReceivedListener = Shizuku.OnBinderReceivedListener {
        refreshStatusInternal(hasPackageInstalled = true)
    }

    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        cachedService = null
        _status.value = ShizukuStatus.NOT_RUNNING
    }

    private val permissionResultListener =
        Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
            if (requestCode == REQUEST_CODE_PERMISSION) {
                _status.value = if (grantResult == PackageManager.PERMISSION_GRANTED) {
                    ShizukuStatus.READY
                } else {
                    ShizukuStatus.PERMISSION_NEEDED
                }
            }
        }

    fun initialize(context: Context) {
        if (!isInitialized) {
            isInitialized = true
            runCatching {
                Shizuku.addBinderReceivedListenerSticky(binderReceivedListener)
                Shizuku.addBinderDeadListener(binderDeadListener)
                Shizuku.addRequestPermissionResultListener(permissionResultListener)
            }
        }
        refreshStatus(context)
    }

    fun refreshStatus(context: Context): ShizukuStatus {
        val installed = isShizukuInstalled(context)
        refreshStatusInternal(installed)
        return _status.value
    }

    private fun refreshStatusInternal(hasPackageInstalled: Boolean) {
        val alive = runCatching { Shizuku.pingBinder() }.getOrDefault(false)
        if (!alive) {
            _status.value = if (hasPackageInstalled) {
                ShizukuStatus.NOT_RUNNING
            } else {
                ShizukuStatus.NOT_INSTALLED
            }
            return
        }

        val preV11 = runCatching { Shizuku.isPreV11() }.getOrDefault(true)
        if (preV11) {
            _status.value = ShizukuStatus.PERMISSION_NEEDED
            return
        }

        val granted = runCatching {
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)

        _status.value = if (granted) ShizukuStatus.READY else ShizukuStatus.PERMISSION_NEEDED
    }

    fun isShizukuInstalled(context: Context): Boolean {
        return runCatching {
            context.packageManager.getPackageInfo(SHIZUKU_PACKAGE, 0)
            true
        }.getOrDefault(false)
    }

    fun requestPermissionOrOpenShizuku(context: Context) {
        val current = refreshStatus(context)
        when (current) {
            ShizukuStatus.PERMISSION_NEEDED -> {
                runCatching {
                    if (!Shizuku.shouldShowRequestPermissionRationale()) {
                        Shizuku.requestPermission(REQUEST_CODE_PERMISSION)
                    } else {
                        openShizukuApp(context)
                    }
                }.onFailure { openShizukuApp(context) }
            }
            ShizukuStatus.NOT_RUNNING, ShizukuStatus.READY -> openShizukuApp(context)
            ShizukuStatus.NOT_INSTALLED -> {
                val intent = Intent(
                    Intent.ACTION_VIEW,
                    Uri.parse("https://shizuku.rikka.app/")
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                runCatching { context.startActivity(intent) }
            }
        }
    }

    fun openShizukuApp(context: Context) {
        val launch = context.packageManager.getLaunchIntentForPackage(SHIZUKU_PACKAGE)
            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (launch != null) {
            runCatching { context.startActivity(launch) }
        }
    }

    /**
     * Executes ultra-fast silent hibernation via Shizuku UserService after Rust safety validation.
     */
    suspend fun hibernateBatch(
        context: Context,
        targets: List<TargetQueueItem>,
        onProgress: (index: Int, total: Int, item: TargetQueueItem) -> Unit
    ): Result<Int> = withContext(Dispatchers.IO) {
        if (refreshStatus(context) != ShizukuStatus.READY) {
            return@withContext Result.failure(IllegalStateException("Shizuku chưa sẵn sàng hoặc chưa được cấp quyền."))
        }

        val safePackageSet = RustBridge.sanitizePackagesForShizuku(
            targets.map { it.packageName }
        ).toSet()

        val filteredTargets = targets.filter { it.packageName in safePackageSet }
        if (filteredTargets.isEmpty()) {
            return@withContext Result.success(0)
        }

        val service = obtainUserService(context)
            ?: return@withContext Result.failure(IllegalStateException("Không thể kết nối tiến trình Shizuku UserService."))

        var succeeded = 0
        filteredTargets.forEachIndexed { index, item ->
            onProgress(index + 1, filteredTargets.size, item)
            val exitCode = runCatching { service.forceStopPackage(item.packageName) }.getOrDefault(-1)
            if (exitCode == 0) {
                succeeded++
            }
        }

        Result.success(succeeded)
    }

    private suspend fun obtainUserService(context: Context): IShizukuForceStopService? =
        bindMutex.withLock {
            cachedService?.let { existing ->
                if (existing.asBinder().isBinderAlive) return@withLock existing
            }

            val deferred = CompletableDeferred<IShizukuForceStopService>()
            val args = Shizuku.UserServiceArgs(
                ComponentName(context.packageName, ShizukuForceStopService::class.java.name)
            )
                .daemon(false)
                .processNameSuffix("frostify_shizuku")
                .debuggable(BuildConfig.DEBUG)
                .version(BuildConfig.VERSION_CODE)

            val connection = object : ServiceConnection {
                override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                    if (binder != null && binder.pingBinder()) {
                        val iface = IShizukuForceStopService.Stub.asInterface(binder)
                        cachedService = iface
                        if (!deferred.isCompleted) deferred.complete(iface)
                    }
                }

                override fun onServiceDisconnected(name: ComponentName?) {
                    cachedService = null
                }
            }

            return@withLock try {
                Shizuku.bindUserService(args, connection)
                withTimeoutOrNull(4500L) { deferred.await() }
            } catch (_: Throwable) {
                null
            }
        }
}

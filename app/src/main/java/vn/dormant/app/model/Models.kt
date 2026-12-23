package vn.dormant.app.model

import android.graphics.drawable.Drawable

/**
 * Execution mode selected by the user.
 * Defaults to [ACCESSIBILITY] (non-intrusive, standalone without ADB/Root),
 * with seamless support for [SHIZUKU], [ROOT] (Magisk / KernelSU / APatch), and [SMART_HYBRID].
 */
enum class EngineMode(val storageKey: String, val titleVi: String, val subtitleVi: String) {
    ACCESSIBILITY(
        storageKey = "accessibility",
        titleVi = "Trợ lý Trợ năng (Mặc định)",
        subtitleVi = "Không can thiệp sâu hệ thống • Tự động nhấn Buộc dừng kèm màn phủ mờ"
    ),
    SHIZUKU(
        storageKey = "shizuku",
        titleVi = "Shizuku Tăng tốc (ADB)",
        subtitleVi = "Đóng chạy nền tức thì (<0.2 giây) dưới nền • Không cần mở khóa Root"
    ),
    ROOT(
        storageKey = "root",
        titleVi = "Quyền Root Cao Nhất (Superuser)",
        subtitleVi = "Thực thi trực tiếp uid=0 (Magisk / KernelSU / APatch) • Hỗ trợ Ngủ đông sâu chặn WakeLock"
    ),
    SMART_HYBRID(
        storageKey = "smart_hybrid",
        titleVi = "Tự động Thông minh",
        subtitleVi = "Tự động ưu tiên bậc cao nhất sẵn có: Root ➔ Shizuku ➔ Trợ lý Trợ năng"
    );

    companion object {
        fun fromKey(key: String?): EngineMode =
            entries.firstOrNull { it.storageKey == key } ?: ACCESSIBILITY
    }
}

enum class ShizukuStatus {
    NOT_INSTALLED,
    NOT_RUNNING,
    PERMISSION_NEEDED,
    READY
}

enum class RootStatus {
    NOT_DETECTED,
    AVAILABLE_NEED_GRANT,
    DENIED,
    GRANTED
}

data class RootEnvironmentInfo(
    val status: RootStatus = RootStatus.NOT_DETECTED,
    /** Detected provider name, e.g. "Magisk", "KernelSU", "APatch", or "Superuser" */
    val providerName: String = "Superuser",
    val managerPackage: String? = null
)

data class ManagedAppInfo(
    val packageName: String,
    val label: String,
    val icon: Drawable?,
    /** True when `(ApplicationInfo.flags and ApplicationInfo.FLAG_STOPPED) == 0` */
    val isAwake: Boolean,
    /** Selected by user into Greenify-style hibernation list */
    val isTargeted: Boolean,
    /** Protected by user whitelist */
    val isWhitelisted: Boolean,
    /** Protected by Rust core safety guardrails (SystemUI, Alarm, Keyboard, Dialer, Shizuku, Root Manager) */
    val isCriticalProtected: Boolean,
    val isSystemApp: Boolean,
    val categoryLabel: String,
    /** 0..100 priority score computed by native Rust scorer */
    val hibernateScore: Int,
    val lastUsedTimestampMs: Long,
    val declaredServicesCount: Int
)

data class TargetQueueItem(
    val packageName: String,
    val label: String
)

data class HibernationSessionState(
    val isRunning: Boolean = false,
    val activeEngine: EngineMode = EngineMode.ACCESSIBILITY,
    val currentIndex: Int = 0,
    val totalCount: Int = 0,
    val currentAppLabel: String = "",
    val currentPackageName: String = "",
    val hibernatedCount: Int = 0,
    val alreadySleepingCount: Int = 0,
    val lastResultBanner: String? = null
)

enum class AppListTab(val titleVi: String) {
    AWAKE("Đang chạy nền"),
    HIBERNATED("Đã ngủ đông"),
    PROTECTED("Bảo vệ / Hệ thống")
}

package vn.dormant.app.ui.components

import vn.dormant.app.ui.theme.FrostifyIcons

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import vn.dormant.app.data.AppScanner
import vn.dormant.app.model.EngineMode
import vn.dormant.app.model.RootStatus
import vn.dormant.app.model.ShizukuStatus
import vn.dormant.app.root.RootController
import vn.dormant.app.service.FrostifyAccessibilityService
import vn.dormant.app.shizuku.ShizukuController
import vn.dormant.app.ui.FrostifyUiState
import vn.dormant.app.ui.theme.FrostAmber
import vn.dormant.app.ui.theme.FrostEmerald

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EngineConfigBottomSheet(
    state: FrostifyUiState,
    onSelectEngine: (EngineMode) -> Unit,
    onRequestRoot: () -> Unit,
    onToggleRootDeepFreeze: (Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = "Phương thức đóng chạy nền",
                style = MaterialTheme.typography.titleLarge
            )
            Text(
                text = "Mặc định Frostify dùng Trợ lý Trợ năng để không can thiệp hệ thống. Nếu máy bạn có Shizuku hoặc đã bẻ khóa Root (Magisk / KernelSU / APatch), bạn có thể bật chế độ đặc quyền tốc độ cao.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            // Option 1: Default Accessibility Engine
            EngineChoiceCard(
                selected = state.settings.engineMode == EngineMode.ACCESSIBILITY,
                title = EngineMode.ACCESSIBILITY.titleVi,
                subtitle = EngineMode.ACCESSIBILITY.subtitleVi,
                statusText = if (state.isAccessibilityEnabled) {
                    "Đã kích hoạt • Sẵn sàng"
                } else {
                    "Chưa bật trong Cài đặt Trợ năng"
                },
                statusReady = state.isAccessibilityEnabled,
                icon = {
                    Icon(
                        imageVector = FrostifyIcons.AccessibilityNew,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                },
                onClick = { onSelectEngine(EngineMode.ACCESSIBILITY) },
                actionContent = {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { FrostifyAccessibilityService.openAccessibilitySettings(context) }
                        ) {
                            Text(if (state.isAccessibilityEnabled) "Kiểm tra Trợ năng" else "Bật Trợ lý Trợ năng")
                        }
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !state.isAccessibilityEnabled) {
                            OutlinedButton(onClick = { openOwnAppDetails(context) }) {
                                Text("Mở khóa hạn chế")
                            }
                        }
                    }

                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !state.isAccessibilityEnabled) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surface
                            ),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Info,
                                    contentDescription = null,
                                    tint = FrostAmber,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Mẹo Android 13–15+: Nếu mục Trợ năng bị làm mờ (Cài đặt bị hạn chế), nhấn \"Mở khóa hạn chế\" -> bấm dấu ⋮ góc trên phải -> chọn \"Cho phép cài đặt bị hạn chế\".",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            )

            // Option 2: Shizuku ADB Engine
            val shizukuStatusText = when (state.shizukuStatus) {
                ShizukuStatus.READY -> "Shizuku đang chạy & đã cấp quyền ⚡"
                ShizukuStatus.PERMISSION_NEEDED -> "Shizuku đang chạy • Cần nhấn Cấp quyền"
                ShizukuStatus.NOT_RUNNING -> "Đã cài Shizuku nhưng dịch vụ chưa khởi động"
                ShizukuStatus.NOT_INSTALLED -> "Chưa cài đặt ứng dụng Shizuku trên máy"
            }

            EngineChoiceCard(
                selected = state.settings.engineMode == EngineMode.SHIZUKU,
                title = EngineMode.SHIZUKU.titleVi,
                subtitle = EngineMode.SHIZUKU.subtitleVi,
                statusText = shizukuStatusText,
                statusReady = state.shizukuStatus == ShizukuStatus.READY,
                icon = {
                    Icon(
                        imageVector = FrostifyIcons.Bolt,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                },
                onClick = { onSelectEngine(EngineMode.SHIZUKU) },
                actionContent = {
                    OutlinedButton(
                        onClick = { ShizukuController.requestPermissionOrOpenShizuku(context) }
                    ) {
                        val btnText = when (state.shizukuStatus) {
                            ShizukuStatus.PERMISSION_NEEDED -> "Cấp quyền Shizuku ngay"
                            ShizukuStatus.NOT_RUNNING -> "Mở ứng dụng Shizuku"
                            ShizukuStatus.READY -> "Mở Shizuku"
                            ShizukuStatus.NOT_INSTALLED -> "Tìm hiểu / Tải Shizuku"
                        }
                        Text(btnText)
                        Spacer(modifier = Modifier.width(6.dp))
                        Icon(
                            imageVector = FrostifyIcons.OpenInNew,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
            )

            // Option 3: Highest Privilege Root Engine (Magisk / KernelSU / APatch)
            val rootStatusText = when (state.rootEnv.status) {
                RootStatus.GRANTED -> "Đã cấp quyền uid=0 • ${state.rootEnv.providerName} 🔥"
                RootStatus.AVAILABLE_NEED_GRANT -> "Phát hiện ${state.rootEnv.providerName} • Nhấn để yêu cầu quyền Root"
                RootStatus.DENIED -> "Chưa được cấp quyền su (Nếu dùng KernelSU / APatch, hãy bật công tắc trong Manager)"
                RootStatus.NOT_DETECTED -> "Chưa phát hiện su (Hoặc bị ẩn bởi KernelSU / APatch khi chưa cấp quyền)"
            }

            EngineChoiceCard(
                selected = state.settings.engineMode == EngineMode.ROOT,
                title = EngineMode.ROOT.titleVi,
                subtitle = EngineMode.ROOT.subtitleVi,
                statusText = rootStatusText,
                statusReady = state.rootEnv.status == RootStatus.GRANTED,
                icon = {
                    Icon(
                        imageVector = FrostifyIcons.AdminPanelSettings,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                },
                onClick = { onSelectEngine(EngineMode.ROOT) },
                actionContent = {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = onRequestRoot) {
                            Text(
                                if (state.rootEnv.status == RootStatus.GRANTED) {
                                    "Đã kết nối Root"
                                } else {
                                    "Yêu cầu quyền Root"
                                }
                            )
                        }
                        if (state.rootEnv.managerPackage != null) {
                            OutlinedButton(
                                onClick = { RootController.openRootManagerIfInstalled(context) }
                            ) {
                                Text("Mở ${state.rootEnv.providerName}")
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surface
                        ),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onToggleRootDeepFreeze(!state.settings.rootDeepFreeze) }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Ngủ đông sâu (Khóa tự thức ngầm & WakeLock)",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "Chặn AppOps RUN_ANY_IN_BACKGROUND & WAKE_LOCK nhưng vẫn giữ nguyên icon trên màn hình chính",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Switch(
                                checked = state.settings.rootDeepFreeze,
                                onCheckedChange = onToggleRootDeepFreeze
                            )
                        }
                    }
                }
            )

            // Option 4: Smart Auto Hybrid Cascade (Root -> Shizuku -> Accessibility)
            val hybridStatus = when {
                state.rootEnv.status == RootStatus.GRANTED ->
                    "Đang tự động dùng quyền Root (${state.rootEnv.providerName}) 🔥"
                state.shizukuStatus == ShizukuStatus.READY ->
                    "Đang tự động dùng Shizuku ⚡"
                state.isAccessibilityEnabled ->
                    "Đang tự động dùng Trợ lý Trợ năng"
                else ->
                    "Cần bật ít nhất một trong ba: Root, Shizuku hoặc Trợ năng"
            }

            EngineChoiceCard(
                selected = state.settings.engineMode == EngineMode.SMART_HYBRID,
                title = EngineMode.SMART_HYBRID.titleVi,
                subtitle = EngineMode.SMART_HYBRID.subtitleVi,
                statusText = hybridStatus,
                statusReady = state.rootEnv.status == RootStatus.GRANTED ||
                    state.shizukuStatus == ShizukuStatus.READY ||
                    state.isAccessibilityEnabled,
                icon = {
                    Icon(
                        imageVector = FrostifyIcons.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                },
                onClick = { onSelectEngine(EngineMode.SMART_HYBRID) },
                actionContent = {}
            )

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun EngineChoiceCard(
    selected: Boolean,
    title: String,
    subtitle: String,
    statusText: String,
    statusReady: Boolean,
    icon: @Composable () -> Unit,
    onClick: () -> Unit,
    actionContent: @Composable () -> Unit
) {
    Card(
        shape = RoundedCornerShape(22.dp),
        border = if (selected) {
            BorderStroke(1.8.dp, MaterialTheme.colorScheme.primary)
        } else {
            BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
        },
        colors = CardDefaults.cardColors(
            containerColor = if (selected) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.24f)
            } else {
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
            }
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                icon()
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                RadioButton(selected = selected, onClick = onClick)
            }

            Spacer(modifier = Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    modifier = Modifier.size(15.dp),
                    tint = if (statusReady) FrostEmerald else FrostAmber
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = if (statusReady) FrostEmerald else FrostAmber
                )
            }

            Spacer(modifier = Modifier.height(8.dp))
            actionContent()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AdvancedSettingsBottomSheet(
    state: FrostifyUiState,
    onToggleCurtainOverlay: (Boolean) -> Unit,
    onToggleRootDeepFreeze: (Boolean) -> Unit,
    onToggleShowSystemApps: (Boolean) -> Unit,
    onToggleAutoScreenOff: (Boolean) -> Unit,
    onChangeScreenOffDelay: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = "Tùy chỉnh & Tự động hóa",
                style = MaterialTheme.typography.titleLarge
            )

            SettingSwitchRow(
                title = "Màn phủ mờ khi ngủ đông (Trợ năng)",
                subtitle = "Che hiệu ứng chuyển màn hình Cài đặt bằng giao diện băng mờ êm mắt",
                checked = state.settings.useCurtainOverlay,
                onCheckedChange = onToggleCurtainOverlay
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.18f))

            SettingSwitchRow(
                title = "Ngủ đông sâu bằng Root (AppOps & WakeLock)",
                subtitle = "Khi dùng quyền Root: khóa tự thức dậy ngầm & WakeLock, tự động mở lại khi đưa vào Danh sách trắng",
                checked = state.settings.rootDeepFreeze,
                onCheckedChange = onToggleRootDeepFreeze
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.18f))

            SettingSwitchRow(
                title = "Tự động đóng nền khi tắt màn hình",
                subtitle = "Tự động ngủ đông danh sách mục tiêu sau khi khóa máy • Tự bảo vệ ứng dụng đang phát nhạc",
                checked = state.settings.autoHibernateOnScreenOff,
                onCheckedChange = onToggleAutoScreenOff
            )

            if (state.settings.autoHibernateOnScreenOff) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Độ trễ sau khi tắt màn hình:",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    val delayOptions = listOf(15 to "15 giây", 45 to "45 giây", 120 to "2 phút", 300 to "5 phút")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        delayOptions.forEach { (sec, label) ->
                            FilterChip(
                                selected = state.settings.screenOffDelaySeconds == sec,
                                onClick = { onChangeScreenOffDelay(sec) },
                                label = { Text(label) }
                            )
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.18f))

            SettingSwitchRow(
                title = "Hiển thị cả ứng dụng hệ thống",
                subtitle = "Các thành phần cốt lõi (Bàn phím, Báo thức, Cuộc gọi, SystemUI, Root Manager) luôn được khóa bảo vệ bởi Rust",
                checked = state.settings.showSystemApps,
                onCheckedChange = onToggleShowSystemApps
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.18f))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Phân tích thời gian chạy ngầm (Usage Access)",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = if (state.hasUsageStatsPermission) {
                            "Đã cấp quyền • Điểm ưu tiên Rust đang dùng dữ liệu thời gian thực"
                        } else {
                            "Tùy chọn: Giúp phát hiện ứng dụng không mở lâu nhưng vẫn tự thức ngầm"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                OutlinedButton(onClick = { AppScanner.openUsageAccessSettings(context) }) {
                    Text(if (state.hasUsageStatsPermission) "Đã bật" else "Cấp quyền")
                }
            }

            Text(
                text = "Nhân xử lý: ${state.rustEngineVersion}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                modifier = Modifier.padding(top = 4.dp, bottom = 18.dp)
            )
        }
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.titleMedium)
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

private fun openOwnAppDetails(context: Context) {
    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
        data = Uri.fromParts("package", context.packageName, null)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(intent) }
}

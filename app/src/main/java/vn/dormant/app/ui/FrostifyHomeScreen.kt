package vn.dormant.app.ui

import vn.dormant.app.ui.theme.FrostifyIcons

import android.content.res.Configuration
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import vn.dormant.app.data.UserSettingsSnapshot
import vn.dormant.app.model.AppListTab
import vn.dormant.app.model.EngineMode
import vn.dormant.app.model.HibernationSessionState
import vn.dormant.app.model.ManagedAppInfo
import vn.dormant.app.model.ShizukuStatus
import vn.dormant.app.nativebridge.SystemMemoryInfo
import vn.dormant.app.ui.components.AdvancedSettingsBottomSheet
import vn.dormant.app.ui.components.AppIconImage
import vn.dormant.app.ui.components.DashboardHeaderCard
import vn.dormant.app.ui.components.EngineConfigBottomSheet
import vn.dormant.app.ui.theme.FrostAmber
import vn.dormant.app.ui.theme.FrostCoral
import vn.dormant.app.ui.theme.FrostEmerald
import vn.dormant.app.ui.theme.FrostifyTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FrostifyHomeScreen(
    state: FrostifyUiState,
    onRefresh: () -> Unit,
    onSearchChange: (String) -> Unit,
    onSelectTab: (AppListTab) -> Unit,
    onToggleTarget: (String) -> Unit,
    onSelectRecommended: () -> Unit,
    onToggleWhitelist: (String) -> Unit,
    onHibernateAllTargets: () -> Unit,
    onHibernateSingle: (ManagedAppInfo) -> Unit,
    onSelectEngine: (vn.dormant.app.model.EngineMode) -> Unit,
    onRequestRoot: () -> Unit,
    onToggleRootDeepFreeze: (Boolean) -> Unit,
    onToggleCurtainOverlay: (Boolean) -> Unit,
    onToggleShowSystemApps: (Boolean) -> Unit,
    onToggleAutoScreenOff: (Boolean) -> Unit,
    onChangeScreenOffDelay: (Int) -> Unit,
    onDismissSetupPrompt: () -> Unit,
    onDismissBanner: () -> Unit
) {
    var showEngineSheet by remember { mutableStateOf(false) }
    var showSettingsSheet by remember { mutableStateOf(false) }

    // Automatically open Engine/Permission setup sheet if user tapped Hibernate before enabling service
    LaunchedEffect(state.setupPrompt) {
        if (state.setupPrompt != RequiredSetupPrompt.NONE) {
            showEngineSheet = true
            onDismissSetupPrompt()
        }
    }

    val tabItems = when (state.selectedTab) {
        AppListTab.AWAKE -> state.awakeApps
        AppListTab.HIBERNATED -> state.hibernatedApps
        AppListTab.PROTECTED -> state.protectedApps
    }

    val filteredApps = remember(tabItems, state.searchQuery) {
        val q = state.searchQuery.trim().lowercase()
        if (q.isEmpty()) {
            tabItems
        } else {
            tabItems.filter {
                it.label.lowercase().contains(q) || it.packageName.lowercase().contains(q)
            }
        }
    }

    val awakeTargetCount = state.readyToHibernateTargets.size

    Scaffold(
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                ),
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = FrostifyIcons.AcUnit,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Frostify",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }
                },
                actions = {
                    IconButton(onClick = onRefresh) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Làm mới trạng thái"
                        )
                    }
                    IconButton(onClick = { showSettingsSheet = true }) {
                        Icon(
                            imageVector = Icons.Rounded.Settings,
                            contentDescription = "Tùy chỉnh"
                        )
                    }
                }
            )
        },
        floatingActionButton = {
            AnimatedVisibility(visible = awakeTargetCount > 0 && !state.session.isRunning) {
                ExtendedFloatingActionButton(
                    onClick = onHibernateAllTargets,
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    shape = RoundedCornerShape(20.dp),
                    icon = {
                        Icon(
                            imageVector = FrostifyIcons.AcUnit,
                            contentDescription = null
                        )
                    },
                    text = {
                        Text(
                            text = "Ngủ đông ngay ($awakeTargetCount)",
                            fontWeight = FontWeight.Bold
                        )
                    }
                )
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            DashboardHeaderCard(
                state = state,
                onOpenEngineSheet = { showEngineSheet = true },
                onDismissBanner = onDismissBanner
            )

            Spacer(modifier = Modifier.height(12.dp))

            // Search Bar + Smart Recommend Action
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = state.searchQuery,
                    onValueChange = onSearchChange,
                    placeholder = { Text("Tìm ứng dụng hoặc tên gói...") },
                    singleLine = true,
                    shape = RoundedCornerShape(18.dp),
                    leadingIcon = {
                        Icon(imageVector = Icons.Rounded.Search, contentDescription = null)
                    },
                    trailingIcon = {
                        if (state.searchQuery.isNotEmpty()) {
                            IconButton(onClick = { onSearchChange("") }) {
                                Icon(imageVector = Icons.Rounded.Clear, contentDescription = "Xóa")
                            }
                        }
                    },
                    colors = OutlinedTextFieldDefaults.colors(
                        unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
                    ),
                    modifier = Modifier.weight(1f)
                )

                if (state.selectedTab == AppListTab.AWAKE) {
                    AssistChip(
                        onClick = onSelectRecommended,
                        label = { Text("Đề xuất") },
                        leadingIcon = {
                            Icon(
                                imageVector = FrostifyIcons.AutoFixHigh,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        shape = RoundedCornerShape(14.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // 3-Tab Filter Chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val tabCounts = mapOf(
                    AppListTab.AWAKE to state.awakeApps.size,
                    AppListTab.HIBERNATED to state.hibernatedApps.size,
                    AppListTab.PROTECTED to state.protectedApps.size
                )

                AppListTab.entries.forEach { tab ->
                    val selected = state.selectedTab == tab
                    FilterChip(
                        selected = selected,
                        onClick = { onSelectTab(tab) },
                        label = {
                            Text(
                                text = "${tab.titleVi} (${tabCounts[tab] ?: 0})",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        shape = RoundedCornerShape(14.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            if (state.isLoading) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator()
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "Đang phân tích tiến trình nền bằng Rust...",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else if (filteredApps.isEmpty()) {
                EmptyStateView(selectedTab = state.selectedTab)
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 6.dp,
                        bottom = 96.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(
                        items = filteredApps,
                        key = { it.packageName }
                    ) { app ->
                        ManagedAppCard(
                            app = app,
                            onToggleTarget = { onToggleTarget(app.packageName) },
                            onToggleWhitelist = { onToggleWhitelist(app.packageName) },
                            onHibernateSingle = { onHibernateSingle(app) }
                        )
                    }
                }
            }
        }
    }

    if (showEngineSheet) {
        EngineConfigBottomSheet(
            state = state,
            onSelectEngine = onSelectEngine,
            onRequestRoot = onRequestRoot,
            onToggleRootDeepFreeze = onToggleRootDeepFreeze,
            onDismiss = { showEngineSheet = false }
        )
    }

    if (showSettingsSheet) {
        AdvancedSettingsBottomSheet(
            state = state,
            onToggleCurtainOverlay = onToggleCurtainOverlay,
            onToggleRootDeepFreeze = onToggleRootDeepFreeze,
            onToggleShowSystemApps = onToggleShowSystemApps,
            onToggleAutoScreenOff = onToggleAutoScreenOff,
            onChangeScreenOffDelay = onChangeScreenOffDelay,
            onDismiss = { showSettingsSheet = false }
        )
    }
}

@Composable
private fun ManagedAppCard(
    app: ManagedAppInfo,
    onToggleTarget: () -> Unit,
    onToggleWhitelist: () -> Unit,
    onHibernateSingle: () -> Unit
) {
    val isSelectable = !app.isCriticalProtected && !app.isWhitelisted

    Card(
        shape = RoundedCornerShape(20.dp),
        border = if (app.isTargeted && app.isAwake) {
            BorderStroke(1.2.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f))
        } else {
            null
        },
        colors = CardDefaults.cardColors(
            containerColor = if (app.isTargeted) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.22f)
            } else {
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f)
            }
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = isSelectable) { onToggleTarget() }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AppIconImage(
                packageName = app.packageName,
                drawable = app.icon,
                contentDescription = app.label
            )

            Spacer(modifier = Modifier.width(13.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = app.label,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    PriorityOrStateBadge(app = app)
                }

                Spacer(modifier = Modifier.height(2.dp))

                Text(
                    text = "${app.categoryLabel} • ${app.packageName}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                if (app.declaredServicesCount > 0 && app.isAwake && !app.isCriticalProtected) {
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = "${app.declaredServicesCount} dịch vụ nền • ${if (app.isTargeted) "Đã thêm vào danh sách ngủ đông" else "Chạm để thêm vào danh sách"}",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (app.isTargeted) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
                        }
                    )
                }
            }

            Spacer(modifier = Modifier.width(6.dp))

            // Right-side Quick Actions
            if (app.isCriticalProtected) {
                Icon(
                    imageVector = Icons.Rounded.Lock,
                    contentDescription = "Bảo vệ cốt lõi bởi Rust",
                    tint = MaterialTheme.colorScheme.outline,
                    modifier = Modifier
                        .padding(8.dp)
                        .size(20.dp)
                )
            } else {
                // Quick freeze single awake app immediately
                if (app.isAwake && !app.isWhitelisted) {
                    IconButton(
                        onClick = onHibernateSingle,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = FrostifyIcons.AcUnit,
                            contentDescription = "Ngủ đông ngay ứng dụng này",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                // Toggle Whitelist Protection
                IconButton(
                    onClick = onToggleWhitelist,
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = if (app.isWhitelisted) FrostifyIcons.VerifiedUser else FrostifyIcons.Shield,
                        contentDescription = "Chuyển danh sách trắng bảo vệ",
                        tint = if (app.isWhitelisted) {
                            FrostEmerald
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
                        },
                        modifier = Modifier.size(19.dp)
                    )
                }

                // Target selection indicator
                if (!app.isWhitelisted) {
                    IconButton(
                        onClick = onToggleTarget,
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            imageVector = if (app.isTargeted) {
                                Icons.Rounded.CheckCircle
                            } else {
                                FrostifyIcons.PlayCircleOutline
                            },
                            contentDescription = "Chọn ngủ đông",
                            tint = if (app.isTargeted) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
                            },
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PriorityOrStateBadge(app: ManagedAppInfo) {
    val (bgColor, fgColor, text) = when {
        app.isCriticalProtected -> Triple(
            MaterialTheme.colorScheme.outline.copy(alpha = 0.18f),
            MaterialTheme.colorScheme.onSurfaceVariant,
            "Hệ thống lõi"
        )
        app.isWhitelisted -> Triple(
            FrostEmerald.copy(alpha = 0.18f),
            FrostEmerald,
            "Danh sách trắng"
        )
        !app.isAwake -> Triple(
            FrostEmerald.copy(alpha = 0.15f),
            FrostEmerald,
            "zZz Đã ngủ"
        )
        app.hibernateScore >= 75 -> Triple(
            FrostCoral.copy(alpha = 0.18f),
            FrostCoral,
            "Ngốn nền ${app.hibernateScore}"
        )
        app.hibernateScore >= 55 -> Triple(
            FrostAmber.copy(alpha = 0.18f),
            FrostAmber,
            "Điểm ${app.hibernateScore}"
        )
        else -> Triple(
            MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
            MaterialTheme.colorScheme.primary,
            "Nhẹ ${app.hibernateScore}"
        )
    }

    Surface(
        shape = CircleShape,
        color = bgColor
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = fgColor,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
        )
    }
}

@Composable
private fun EmptyStateView(selectedTab: AppListTab) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = FrostifyIcons.Bedtime,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(48.dp)
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = when (selectedTab) {
                    AppListTab.AWAKE -> "Tuyệt vời! Không có ứng dụng nào đang thức ngầm"
                    AppListTab.HIBERNATED -> "Chưa có ứng dụng nào ở trạng thái ngủ đông"
                    AppListTab.PROTECTED -> "Danh sách bảo vệ trống"
                },
                style = MaterialTheme.typography.titleMedium
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Frostify giúp tiết kiệm pin và giải phóng RAM mà không can thiệp sâu hệ thống.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Preview(
    name = "Frostify Dark Dashboard",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = 412,
    heightDp = 892
)
@Composable
fun FrostifyHomeScreenPreview() {
    val sampleApps = listOf(
        ManagedAppInfo(
            packageName = "com.zhiliaoapp.musically",
            label = "TikTok",
            icon = null,
            isAwake = true,
            isTargeted = true,
            isWhitelisted = false,
            isCriticalProtected = false,
            isSystemApp = false,
            categoryLabel = "Video & Giải trí",
            hibernateScore = 88,
            lastUsedTimestampMs = 0L,
            declaredServicesCount = 14
        ),
        ManagedAppInfo(
            packageName = "com.facebook.katana",
            label = "Facebook",
            icon = null,
            isAwake = true,
            isTargeted = true,
            isWhitelisted = false,
            isCriticalProtected = false,
            isSystemApp = false,
            categoryLabel = "Mạng xã hội",
            hibernateScore = 84,
            lastUsedTimestampMs = 0L,
            declaredServicesCount = 19
        ),
        ManagedAppInfo(
            packageName = "com.shopee.vn",
            label = "Shopee",
            icon = null,
            isAwake = true,
            isTargeted = false,
            isWhitelisted = false,
            isCriticalProtected = false,
            isSystemApp = false,
            categoryLabel = "Ứng dụng",
            hibernateScore = 71,
            lastUsedTimestampMs = 0L,
            declaredServicesCount = 9
        )
    )

    FrostifyTheme(darkTheme = true) {
        FrostifyHomeScreen(
            state = FrostifyUiState(
                isLoading = false,
                apps = sampleApps,
                settings = UserSettingsSnapshot(
                    engineMode = EngineMode.ACCESSIBILITY,
                    targetedPackages = setOf("com.zhiliaoapp.musically", "com.facebook.katana")
                ),
                memoryInfo = SystemMemoryInfo(
                    totalMb = 8192,
                    usedMb = 4915,
                    availableMb = 3277,
                    swapUsedMb = 1024,
                    pressurePercent = 60,
                    isNativeRustActive = true
                ),
                isAccessibilityEnabled = true,
                shizukuStatus = ShizukuStatus.READY,
                session = HibernationSessionState(
                    lastResultBanner = "Đã ngủ đông 5 ứng dụng bằng Trợ lý Trợ năng."
                )
            ),
            onRefresh = {},
            onSearchChange = {},
            onSelectTab = {},
            onToggleTarget = {},
            onSelectRecommended = {},
            onToggleWhitelist = {},
            onHibernateAllTargets = {},
            onHibernateSingle = {},
            onSelectEngine = {},
            onRequestRoot = {},
            onToggleRootDeepFreeze = {},
            onToggleCurtainOverlay = {},
            onToggleShowSystemApps = {},
            onToggleAutoScreenOff = {},
            onChangeScreenOffDelay = {},
            onDismissSetupPrompt = {},
            onDismissBanner = {}
        )
    }
}

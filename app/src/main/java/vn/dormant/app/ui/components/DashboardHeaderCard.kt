package vn.dormant.app.ui.components

import vn.dormant.app.ui.theme.FrostifyIcons

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import vn.dormant.app.model.EngineMode
import vn.dormant.app.model.RootStatus
import vn.dormant.app.model.ShizukuStatus
import vn.dormant.app.ui.FrostifyUiState
import vn.dormant.app.ui.theme.FrostAmber
import vn.dormant.app.ui.theme.FrostEmerald
import vn.dormant.app.ui.theme.FrostMint

@Composable
fun DashboardHeaderCard(
    state: FrostifyUiState,
    onOpenEngineSheet: () -> Unit,
    onDismissBanner: () -> Unit
) {
    val awakeTargetsCount = state.readyToHibernateTargets.size
    val totalAwakeCount = state.awakeApps.size
    val hibernatedCount = state.hibernatedApps.size
    val mem = state.memoryInfo

    val ramRatio by animateFloatAsState(
        targetValue = (mem.pressurePercent / 100f).coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 700, easing = FastOutSlowInEasing),
        label = "ramGauge"
    )

    val engineReady = when (state.settings.engineMode) {
        EngineMode.ACCESSIBILITY -> state.isAccessibilityEnabled
        EngineMode.SHIZUKU -> state.shizukuStatus == ShizukuStatus.READY
        EngineMode.ROOT -> state.rootEnv.status == RootStatus.GRANTED
        EngineMode.SMART_HYBRID -> state.rootEnv.status == RootStatus.GRANTED ||
            state.shizukuStatus == ShizukuStatus.READY ||
            state.isAccessibilityEnabled
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Card(
            shape = RoundedCornerShape(26.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
            ),
            modifier = Modifier.fillMaxWidth()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.linearGradient(
                            colors = listOf(
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f),
                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f)
                            )
                        )
                    )
                    .padding(18.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (awakeTargetsCount > 0) {
                                    "$awakeTargetsCount mục tiêu đang chạy nền"
                                } else {
                                    "Môi trường nền tối ưu"
                                },
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "$hibernatedCount đã ngủ đông • $totalAwakeCount ứng dụng đang thức",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        // Circular RAM Ring powered by Rust `/proc/meminfo`
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.size(68.dp)
                        ) {
                            val trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
                            val gaugeColor = when {
                                mem.pressurePercent >= 82 -> FrostAmber
                                else -> FrostMint
                            }
                            Canvas(modifier = Modifier.size(64.dp)) {
                                drawArc(
                                    color = trackColor,
                                    startAngle = -90f,
                                    sweepAngle = 360f,
                                    useCenter = false,
                                    style = Stroke(width = 7.dp.toPx(), cap = StrokeCap.Round)
                                )
                                drawArc(
                                    color = gaugeColor,
                                    startAngle = -90f,
                                    sweepAngle = 360f * ramRatio,
                                    useCenter = false,
                                    style = Stroke(width = 7.dp.toPx(), cap = StrokeCap.Round)
                                )
                            }
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = "${mem.pressurePercent}%",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "RAM",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    // System Telemetry & Engine Pill Bar
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = FrostifyIcons.Memory,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = MaterialTheme.colorScheme.primary
                            )
                            val usedGb = "%.1f".format(mem.usedMb / 1024f)
                            val totalGb = "%.1f".format(mem.totalMb / 1024f)
                            val rustTag = if (mem.isNativeRustActive) "Rust JNI" else "JVM"
                            Text(
                                text = "$usedGb / $totalGb GB • $rustTag",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        // Tappable Engine Status Pill
                        Surface(
                            shape = CircleShape,
                            color = if (engineReady) {
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                            } else {
                                FrostAmber.copy(alpha = 0.20f)
                            },
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable { onOpenEngineSheet() }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = when {
                                        !engineReady -> FrostifyIcons.WarningAmber
                                        state.settings.engineMode == EngineMode.ROOT ||
                                            (state.settings.engineMode == EngineMode.SMART_HYBRID &&
                                                state.rootEnv.status == RootStatus.GRANTED) -> FrostifyIcons.AdminPanelSettings
                                        state.settings.engineMode == EngineMode.SHIZUKU ||
                                            (state.settings.engineMode == EngineMode.SMART_HYBRID &&
                                                state.shizukuStatus == ShizukuStatus.READY) -> FrostifyIcons.Bolt
                                        else -> FrostifyIcons.Shield
                                    },
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp),
                                    tint = if (engineReady) MaterialTheme.colorScheme.primary else FrostAmber
                                )
                                Text(
                                    text = if (engineReady) {
                                        state.effectiveEngineLabel
                                    } else {
                                        "Cấp quyền ${state.effectiveEngineLabel}"
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (engineReady) MaterialTheme.colorScheme.primary else FrostAmber
                                )
                                Icon(
                                    imageVector = FrostifyIcons.Tune,
                                    contentDescription = null,
                                    modifier = Modifier.size(13.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    // Live progress bar if Shizuku or Accessibility session is running
                    AnimatedVisibility(visible = state.session.isRunning) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "Đang đóng nền (${state.session.currentIndex}/${state.session.totalCount}): ${state.session.currentAppLabel}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                            LinearProgressIndicator(
                                progress = {
                                    if (state.session.totalCount > 0) {
                                        state.session.currentIndex.toFloat() / state.session.totalCount.toFloat()
                                    } else 0f
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(CircleShape)
                            )
                        }
                    }
                }
            }
        }

        // Last completed hibernation banner
        AnimatedVisibility(visible = !state.session.lastResultBanner.isNullOrBlank()) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = FrostEmerald.copy(alpha = 0.16f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = FrostEmerald,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = state.session.lastResultBanner.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = onDismissBanner,
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Đóng thông báo",
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }
}

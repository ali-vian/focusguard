package com.focusguard.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.QueryStats
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.focusguard.app.ui.MainUiState
import com.focusguard.app.ui.components.SectionCard
import com.focusguard.app.ui.components.StatusPill
import com.focusguard.app.ui.theme.AccentCyan
import com.focusguard.app.ui.theme.StatusAmber
import com.focusguard.app.ui.theme.StatusGreen
import com.focusguard.app.ui.theme.StatusRed
import com.focusguard.app.ui.theme.TextSecondary
import com.focusguard.app.util.PermissionHelper
import com.focusguard.app.util.TimeUtils

@Composable
fun DashboardScreen(
    state: MainUiState,
    onToggleMonitor: (Boolean) -> Unit,
    onRefresh: () -> Unit
) {
    val context = LocalContext.current
    val perms = state.permissions
    val coreReady = perms.coreReady

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "FocusGuard v1.0",
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Self-control 100% lokal (tanpa izin internet)",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
                StatusPill(
                    text = if (coreReady) "Siap" else "Perlu Izin",
                    color = if (coreReady) StatusGreen else StatusAmber
                )
            }
        }

        // Ringkasan cepat status F1 / F2 / F3
        item {
            SectionCard(
                borderColor = if (coreReady) StatusGreen.copy(alpha = 0.4f) else StatusAmber.copy(alpha = 0.45f)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Pemantau Screen Time (F1)",
                            fontWeight = FontWeight.SemiBold,
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = if (state.monitorServiceRunning) {
                                "Berjalan • Reset ${TimeUtils.formatTimeOfDay(state.settings.resetHour, state.settings.resetMinute)}"
                            } else {
                                "Tidak aktif"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                    Switch(
                        checked = state.settings.monitorServiceEnabled,
                        onCheckedChange = onToggleMonitor
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MetricChip(
                        modifier = Modifier.weight(1f),
                        label = "App Dibatasi",
                        value = "${state.appLimits.count { it.enabled }}"
                    )
                    MetricChip(
                        modifier = Modifier.weight(1f),
                        label = "Keyword",
                        value = "${state.keywords.count { it.enabled }}"
                    )
                    MetricChip(
                        modifier = Modifier.weight(1f),
                        label = "Guard DNS",
                        value = if (state.settings.f3DnsGuardEnabled && perms.accessibilityEnabled) "ON" else "OFF"
                    )
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Status Izin & Layanan Inti",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = AccentCyan
                )
                OutlinedButton(onClick = onRefresh) {
                    Text("Segarkan", fontSize = 12.sp)
                }
            }
        }

        item {
            PermissionStatusCard(
                icon = Icons.Default.QueryStats,
                title = "Usage Access (F1)",
                description = "Diperlukan untuk menghitung durasi aktif harian aplikasi target.",
                granted = perms.usageAccessGranted,
                required = true,
                actionLabel = "Buka Usage Access",
                onAction = { PermissionHelper.openUsageAccessSettings(context) }
            )
        }

        item {
            PermissionStatusCard(
                icon = Icons.Default.Layers,
                title = "Display Over Other Apps (F1)",
                description = "Menampilkan layar blokir penuh tanpa tombol geser/snooze waktu.",
                granted = perms.overlayGranted,
                required = true,
                actionLabel = "Buka Izin Overlay",
                onAction = { PermissionHelper.openOverlaySettings(context) }
            )
        }

        item {
            PermissionStatusCard(
                icon = Icons.Default.Security,
                title = "Accessibility Service (F3 & F2 Cadangan)",
                description = "Mendeteksi akses Private DNS di Settings dan query terlarang di browser/Google.",
                granted = perms.accessibilityEnabled,
                required = true,
                actionLabel = "Buka Aksesibilitas",
                onAction = { PermissionHelper.openAccessibilitySettings(context) }
            )
        }

        item {
            PermissionStatusCard(
                icon = Icons.Default.Keyboard,
                title = "Default Keyboard (F2 Utama — Opsional)",
                description = if (perms.imeIsDefault) {
                    "FocusGuard Keyboard aktif sebagai keyboard default."
                } else if (perms.imeEnabled) {
                    "Sudah diaktifkan, ketuk 'Pilih Keyboard' untuk menjadikannya default."
                } else {
                    "Aktifkan FocusGuard Keyboard untuk memfilter kata kunci sebelum terkirim."
                },
                granted = perms.imeIsDefault,
                required = false,
                actionLabel = if (perms.imeEnabled) "Pilih Keyboard" else "Aktifkan Keyboard",
                onAction = {
                    if (perms.imeEnabled) {
                        PermissionHelper.showInputMethodPicker(context)
                    } else {
                        PermissionHelper.openInputMethodSettings(context)
                    }
                }
            )
        }

        item {
            PermissionStatusCard(
                icon = Icons.Default.BatteryChargingFull,
                title = "Baterai Unrestricted (Disarankan)",
                description = "Mencegah OEM (MIUI/One UI/dll.) mematikan FocusGuard di latar belakang.",
                granted = perms.ignoringBatteryOptimizations,
                required = false,
                actionLabel = "Atur Baterai",
                onAction = { PermissionHelper.openBatteryOptimizationSettings(context) }
            )
        }

        item {
            SectionCard {
                Text(
                    text = "Catatan Self-Control",
                    fontWeight = FontWeight.SemiBold,
                    style = MaterialTheme.typography.titleSmall
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Di HP pribadi tanpa Device Owner, layanan tetap bisa dimatikan melalui menu Aksesibilitas, Safe Mode, atau force stop. Fokus aplikasi ini adalah menambah friksi agar tidak bertindak impulsif.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            }
            Spacer(modifier = Modifier.height(20.dp))
        }
    }
}

@Composable
private fun MetricChip(
    modifier: Modifier = Modifier,
    label: String,
    value: String
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = value,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            color = AccentCyan
        )
        Text(
            text = label,
            fontSize = 11.sp,
            color = TextSecondary
        )
    }
}

@Composable
private fun PermissionStatusCard(
    icon: ImageVector,
    title: String,
    description: String,
    granted: Boolean,
    required: Boolean,
    actionLabel: String,
    onAction: () -> Unit
) {
    val statusColor = when {
        granted -> StatusGreen
        required -> StatusRed
        else -> StatusAmber
    }
    SectionCard(
        borderColor = if (granted) StatusGreen.copy(alpha = 0.35f) else statusColor.copy(alpha = 0.35f)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = statusColor,
                modifier = Modifier.size(24.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = title,
                        fontWeight = FontWeight.SemiBold,
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    StatusPill(
                        text = if (granted) "Aktif" else if (required) "Wajib" else "Opsional",
                        color = statusColor
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (!granted) {
                        Button(onClick = onAction) {
                            Text(actionLabel, fontSize = 13.sp)
                        }
                    } else {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = StatusGreen,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Terpasang & siap",
                            color = StatusGreen,
                            fontSize = 12.sp
                        )
                        Spacer(modifier = Modifier.weight(1f))
                        OutlinedButton(onClick = onAction) {
                            Text("Buka", fontSize = 12.sp)
                        }
                    }
                    if (!granted && required) {
                        Icon(
                            imageVector = Icons.Default.Warning,
                            contentDescription = null,
                            tint = StatusRed,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }
}

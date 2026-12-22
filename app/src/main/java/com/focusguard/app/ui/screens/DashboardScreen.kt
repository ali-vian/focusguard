package com.focusguard.app.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.QueryStats
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.focusguard.app.data.local.AppLimitEntity
import com.focusguard.app.data.local.EventLogEntity
import com.focusguard.app.ui.MainUiState
import com.focusguard.app.ui.components.SectionCard
import com.focusguard.app.ui.components.StatusPill
import com.focusguard.app.ui.theme.BorderHairline
import com.focusguard.app.ui.theme.GoogleAmber
import com.focusguard.app.ui.theme.GoogleAmberBar
import com.focusguard.app.ui.theme.GoogleBlue
import com.focusguard.app.ui.theme.GoogleBlueSoft
import com.focusguard.app.ui.theme.GoogleGreen
import com.focusguard.app.ui.theme.GoogleRed
import com.focusguard.app.ui.theme.SurfaceTint
import com.focusguard.app.ui.theme.TextPrimary
import com.focusguard.app.ui.theme.TextSecondary
import com.focusguard.app.ui.theme.TextTertiary
import com.focusguard.app.util.PermissionHelper
import com.focusguard.app.util.TimeUtils
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private data class DayStat(val label: String, val count: Int)

@Composable
fun DashboardScreen(
    state: MainUiState,
    onToggleMonitor: (Boolean) -> Unit,
    onRefresh: () -> Unit
) {
    val context = LocalContext.current
    val perms = state.permissions
    val coreReady = perms.coreReady

    val enabledLimits = remember(state.appLimits) { state.appLimits.filter { it.enabled } }
    val totalUsedMillis = remember(enabledLimits) { enabledLimits.sumOf { it.usedMillisToday } }
    val totalQuotaMillis = remember(enabledLimits) { enabledLimits.sumOf { it.dailyLimitMinutes * 60_000L } }
    val usageRatio = if (totalQuotaMillis > 0L) {
        (totalUsedMillis.toFloat() / totalQuotaMillis.toFloat()).coerceIn(0f, 1f)
    } else 0f

    val blockLogs = remember(state.logs) {
        state.logs.filter { log ->
            (log.module == "F1" && log.detail.contains("Kuota habis", ignoreCase = true)) ||
                log.module == "F2_IME" ||
                log.module == "F2_A11Y" ||
                log.module == "F3"
        }
    }

    val cycleStart = remember(state.settings.resetHour, state.settings.resetMinute) {
        TimeUtils.getCurrentCycleStartMillis(state.settings.resetHour, state.settings.resetMinute)
    }
    val todayBlocks = remember(blockLogs, cycleStart) {
        blockLogs.filter { it.timestamp >= cycleStart }
    }
    val f1Count = remember(blockLogs) { blockLogs.count { it.module == "F1" } }
    val f2Count = remember(blockLogs) { blockLogs.count { it.module.startsWith("F2") } }
    val f3Count = remember(blockLogs) { blockLogs.count { it.module == "F3" } }

    val weeklyStats = remember(blockLogs) { computeLast7Days(blockLogs) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "FocusGuard",
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Medium,
                        color = TextPrimary
                    )
                    Text(
                        text = "Ringkasan & analisis fokus harian",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StatusPill(
                        text = if (coreReady) "Aktif" else "Perlu Izin",
                        color = if (coreReady) GoogleGreen else GoogleAmber
                    )
                    IconButton(onClick = onRefresh) {
                        Icon(
                            Icons.Outlined.Refresh,
                            contentDescription = "Segarkan",
                            tint = TextSecondary
                        )
                    }
                }
            }
        }

        // Hero Card bergaya Google Digital Wellbeing — Donut Screen Time
        item {
            SectionCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ScreenTimeRing(
                        progress = usageRatio,
                        centerValue = formatCompactDuration(totalUsedMillis),
                        centerLabel = "hari ini",
                        ringColor = when {
                            usageRatio >= 1f -> GoogleRed
                            usageRatio >= 0.8f -> GoogleAmberBar
                            else -> GoogleBlue
                        }
                    )
                    Spacer(modifier = Modifier.width(20.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Screen time terpantau",
                            style = MaterialTheme.typography.labelMedium,
                            color = TextSecondary
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = if (totalQuotaMillis > 0L) {
                                "${(usageRatio * 100).toInt()}% dari kuota"
                            } else {
                                "Belum ada kuota"
                            },
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Medium,
                            color = TextPrimary
                        )
                        Text(
                            text = if (totalQuotaMillis > 0L) {
                                "Sisa ${formatCompactDuration((totalQuotaMillis - totalUsedMillis).coerceAtLeast(0L))}"
                            } else {
                                "Tambah aplikasi di tab Kuota"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Reset ${TimeUtils.formatTimeOfDay(state.settings.resetHour, state.settings.resetMinute)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = GoogleBlue,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(GoogleBlueSoft)
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                            Text(
                                text = "${enabledLimits.size} app",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary
                            )
                        }
                    }
                }
            }
        }

        // KPI Ringkas — Analisis Blokir
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                AnalyticsMetricCard(
                    modifier = Modifier.weight(1f),
                    label = "Blokir hari ini",
                    value = "${todayBlocks.size}",
                    accent = GoogleBlue
                )
                AnalyticsMetricCard(
                    modifier = Modifier.weight(1f),
                    label = "Keyword dicegah",
                    value = "$f2Count",
                    accent = GoogleAmber
                )
                AnalyticsMetricCard(
                    modifier = Modifier.weight(1f),
                    label = "DNS dicegah",
                    value = "$f3Count",
                    accent = GoogleGreen
                )
            }
        }

        // Grafik Aktivitas Blokir 7 Hari Terakhir
        item {
            SectionCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "Aktivitas blokir (7 hari)",
                            fontWeight = FontWeight.Medium,
                            style = MaterialTheme.typography.titleSmall,
                            color = TextPrimary
                        )
                        Text(
                            text = "Total ${blockLogs.size} intervensi • F1: $f1Count, F2: $f2Count, F3: $f3Count",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
                WeeklyBarChart(stats = weeklyStats)
            }
        }

        // Breakdown Pemakaian Per Aplikasi
        if (enabledLimits.isNotEmpty()) {
            item {
                SectionCard {
                    Text(
                        text = "Pemakaian per aplikasi",
                        fontWeight = FontWeight.Medium,
                        style = MaterialTheme.typography.titleSmall,
                        color = TextPrimary
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    val sorted = enabledLimits.sortedByDescending { it.usedMillisToday }
                    sorted.forEachIndexed { index, item ->
                        AppUsageBarRow(entity = item)
                        if (index < sorted.lastIndex) {
                            Spacer(modifier = Modifier.height(10.dp))
                        }
                    }
                }
            }
        }

        // Kontrol Pemantau Cepat + Izin Inti (Gaya Daftar Google Settings)
        item {
            SectionCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Pemantau screen time",
                            fontWeight = FontWeight.Medium,
                            color = TextPrimary
                        )
                        Text(
                            text = if (state.monitorServiceRunning) "Layanan aktif di latar belakang" else "Layanan berhenti",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                    Switch(
                        checked = state.settings.monitorServiceEnabled,
                        onCheckedChange = onToggleMonitor
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))
                HorizontalDivider(color = BorderHairline)

                PermissionRow(
                    icon = Icons.Outlined.QueryStats,
                    title = "Usage Access",
                    subtitle = "Hitung durasi aplikasi (F1)",
                    granted = perms.usageAccessGranted,
                    required = true,
                    onClick = { PermissionHelper.openUsageAccessSettings(context) }
                )
                HorizontalDivider(color = BorderHairline)
                PermissionRow(
                    icon = Icons.Outlined.Layers,
                    title = "Display Over Other Apps",
                    subtitle = "Layar blokir & notifikasi (F1)",
                    granted = perms.overlayGranted,
                    required = true,
                    onClick = { PermissionHelper.openOverlaySettings(context) }
                )
                HorizontalDivider(color = BorderHairline)
                PermissionRow(
                    icon = Icons.Outlined.Security,
                    title = "Accessibility Service",
                    subtitle = "Guard DNS (F3) & browser (F2)",
                    granted = perms.accessibilityEnabled,
                    required = true,
                    onClick = { PermissionHelper.openAccessibilitySettings(context) }
                )
                HorizontalDivider(color = BorderHairline)
                PermissionRow(
                    icon = Icons.Outlined.Keyboard,
                    title = "FocusGuard Keyboard",
                    subtitle = if (perms.imeIsDefault) "Keyboard default aktif" else "Opsional • filter saat mengetik",
                    granted = perms.imeIsDefault,
                    required = false,
                    onClick = {
                        if (perms.imeEnabled) PermissionHelper.showInputMethodPicker(context)
                        else PermissionHelper.openInputMethodSettings(context)
                    }
                )
                HorizontalDivider(color = BorderHairline)
                PermissionRow(
                    icon = Icons.Outlined.BatteryChargingFull,
                    title = "Baterai Unrestricted",
                    subtitle = "Cegah layanan dimatikan OEM",
                    granted = perms.ignoringBatteryOptimizations,
                    required = false,
                    onClick = { PermissionHelper.openBatteryOptimizationSettings(context) }
                )
            }
            Spacer(modifier = Modifier.height(20.dp))
        }
    }
}

@Composable
private fun ScreenTimeRing(
    progress: Float,
    centerValue: String,
    centerLabel: String,
    ringColor: Color
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(116.dp)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val stroke = 12.dp.toPx()
            val inset = stroke / 2f
            val arcSize = Size(size.width - stroke, size.height - stroke)
            drawArc(
                color = SurfaceTint,
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round)
            )
            if (progress > 0f) {
                drawArc(
                    color = ringColor,
                    startAngle = -90f,
                    sweepAngle = 360f * progress.coerceIn(0f, 1f),
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = Stroke(width = stroke, cap = StrokeCap.Round)
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = centerValue,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                color = TextPrimary
            )
            Text(
                text = centerLabel,
                fontSize = 11.sp,
                color = TextSecondary
            )
        }
    }
}

@Composable
private fun AnalyticsMetricCard(
    modifier: Modifier = Modifier,
    label: String,
    value: String,
    accent: Color
) {
    SectionCard(modifier = modifier) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(accent)
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = value,
            fontSize = 22.sp,
            fontWeight = FontWeight.Medium,
            color = TextPrimary
        )
        Text(
            text = label,
            fontSize = 11.sp,
            color = TextSecondary,
            lineHeight = 14.sp
        )
    }
}

@Composable
private fun WeeklyBarChart(stats: List<DayStat>) {
    val maxVal = (stats.maxOfOrNull { it.count } ?: 0).coerceAtLeast(1)

    Column(modifier = Modifier.fillMaxWidth()) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(104.dp)
        ) {
            val count = stats.size.coerceAtLeast(1)
            val slotWidth = size.width / count
            val barWidth = (slotWidth * 0.42f).coerceAtMost(24.dp.toPx())
            val maxHeight = size.height - 6.dp.toPx()

            stats.forEachIndexed { index, day ->
                val x = index * slotWidth + (slotWidth - barWidth) / 2f
                // Track abu-abu tipis
                drawRoundRect(
                    color = SurfaceTint,
                    topLeft = Offset(x, 0f),
                    size = Size(barWidth, maxHeight),
                    cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
                )
                if (day.count > 0) {
                    val ratio = day.count.toFloat() / maxVal.toFloat()
                    val barHeight = (maxHeight * ratio).coerceAtLeast(8.dp.toPx())
                    val isToday = index == stats.lastIndex
                    drawRoundRect(
                        color = if (isToday) GoogleBlue else GoogleBlue.copy(alpha = 0.55f),
                        topLeft = Offset(x, maxHeight - barHeight),
                        size = Size(barWidth, barHeight),
                        cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Row(modifier = Modifier.fillMaxWidth()) {
            stats.forEachIndexed { index, day ->
                val isToday = index == stats.lastIndex
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = if (day.count > 0) "${day.count}" else "",
                        fontSize = 10.sp,
                        color = if (isToday) GoogleBlue else TextTertiary,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = day.label,
                        fontSize = 11.sp,
                        color = if (isToday) TextPrimary else TextSecondary,
                        fontWeight = if (isToday) FontWeight.SemiBold else FontWeight.Normal
                    )
                }
            }
        }
    }
}

@Composable
private fun AppUsageBarRow(entity: AppLimitEntity) {
    val limitMillis = (entity.dailyLimitMinutes * 60_000L).coerceAtLeast(1L)
    val ratio = (entity.usedMillisToday.toFloat() / limitMillis.toFloat()).coerceIn(0f, 1f)
    val isExhausted = entity.usedMillisToday >= limitMillis

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = entity.appLabel,
                style = MaterialTheme.typography.bodyMedium,
                color = TextPrimary,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = "${formatCompactDuration(entity.usedMillisToday)} / ${entity.dailyLimitMinutes}m",
                style = MaterialTheme.typography.bodySmall,
                color = if (isExhausted) GoogleRed else TextSecondary
            )
        }
        Spacer(modifier = Modifier.height(5.dp))
        LinearProgressIndicator(
            progress = { ratio },
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(4.dp)),
            color = if (isExhausted) GoogleRed else if (ratio >= 0.8f) GoogleAmberBar else GoogleBlue,
            trackColor = SurfaceTint
        )
    }
}

@Composable
private fun PermissionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    granted: Boolean,
    required: Boolean,
    onClick: () -> Unit
) {
    val tint = when {
        granted -> GoogleGreen
        required -> GoogleRed
        else -> GoogleAmber
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(22.dp)
        )
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.Medium, style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
        }
        if (granted) {
            Icon(
                imageVector = Icons.Outlined.CheckCircle,
                contentDescription = "Aktif",
                tint = GoogleGreen,
                modifier = Modifier.size(20.dp)
            )
        } else {
            StatusPill(text = if (required) "Wajib" else "Opsional", color = tint)
            Icon(
                imageVector = Icons.Outlined.ChevronRight,
                contentDescription = null,
                tint = TextTertiary
            )
        }
    }
}

private fun formatCompactDuration(millis: Long): String {
    val totalMinutes = (millis / 60_000L).coerceAtLeast(0L)
    val hours = totalMinutes / 60L
    val mins = totalMinutes % 60L
    return when {
        hours > 0L -> "${hours}j ${mins}m"
        totalMinutes > 0L -> "${mins}m"
        else -> "0m"
    }
}

private fun computeLast7Days(logs: List<EventLogEntity>): List<DayStat> {
    val fmt = SimpleDateFormat("EEE", Locale("id", "ID"))
    val cal = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }
    val starts = mutableListOf<Long>()
    for (i in 6 downTo 0) {
        val c = cal.clone() as Calendar
        c.add(Calendar.DAY_OF_YEAR, -i)
        starts.add(c.timeInMillis)
    }
    return starts.mapIndexed { idx, dayStart ->
        val dayEnd = if (idx < starts.lastIndex) starts[idx + 1] else Long.MAX_VALUE
        val count = logs.count { it.timestamp in dayStart until dayEnd }
        val label = fmt.format(Date(dayStart)).take(3)
        DayStat(label = label, count = count)
    }
}

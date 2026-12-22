package com.focusguard.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.focusguard.app.data.local.AppLimitEntity
import com.focusguard.app.ui.MainUiState
import com.focusguard.app.ui.components.CooldownConfirmDialog
import com.focusguard.app.ui.components.SectionCard
import com.focusguard.app.ui.components.StatusPill
import com.focusguard.app.ui.components.TimeEditDialog
import com.focusguard.app.ui.theme.BorderHairline
import com.focusguard.app.ui.theme.GoogleBlue
import com.focusguard.app.ui.theme.GoogleGreen
import com.focusguard.app.ui.theme.GoogleRed
import com.focusguard.app.ui.theme.SurfaceTint
import com.focusguard.app.ui.theme.SurfaceWhite
import com.focusguard.app.ui.theme.TextPrimary
import com.focusguard.app.ui.theme.TextSecondary
import com.focusguard.app.util.InstalledAppInfo
import com.focusguard.app.util.TimeUtils

private data class PendingFrictionAction(
    val title: String,
    val message: String,
    val onConfirmed: () -> Unit
)

@Composable
fun ScreenTimeScreen(
    state: MainUiState,
    onAddLimit: (String, String, Int) -> Unit,
    onUpdateQuota: (AppLimitEntity, Int) -> Unit,
    onToggleEnabled: (AppLimitEntity, Boolean) -> Unit,
    onDeleteLimit: (AppLimitEntity) -> Unit,
    onSetResetTime: (Int, Int) -> Unit,
    onSetActiveWindow: (Boolean, Int, Int, Int, Int) -> Unit,
    onSetCooldownSeconds: (Int) -> Unit,
    onReloadApps: () -> Unit
) {
    var showAppPicker by remember { mutableStateOf(false) }
    var showResetTimeDialog by remember { mutableStateOf(false) }
    var showStartTimeDialog by remember { mutableStateOf(false) }
    var showEndTimeDialog by remember { mutableStateOf(false) }
    var editingLimit by remember { mutableStateOf<AppLimitEntity?>(null) }
    var pendingFriction by remember { mutableStateOf<PendingFrictionAction?>(null) }
    var cooldownInput by remember(state.settings.confirmCooldownSeconds) {
        mutableStateOf(state.settings.confirmCooldownSeconds.toString())
    }

    val settings = state.settings
    val lockedByWindow = state.activeWindowNow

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
                    Text("Kuota aplikasi", fontSize = 22.sp, fontWeight = FontWeight.Medium, color = TextPrimary)
                    Text(
                        "Layar blokir penuh tanpa tombol tambah waktu",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
                Button(
                    onClick = {
                        onReloadApps()
                        showAppPicker = true
                    }
                ) {
                    Icon(Icons.Outlined.Add, contentDescription = null)
                    Spacer(Modifier.width(4.dp))
                    Text("Tambah")
                }
            }
        }

        // Pengaturan Reset, Jam Aktif, & Cooldown Ubah Kuota
        item {
            SectionCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("Jam reset harian", fontWeight = FontWeight.Medium, color = TextPrimary)
                        Text(
                            "Reset setiap pukul ${TimeUtils.formatTimeOfDay(settings.resetHour, settings.resetMinute)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                    OutlinedButton(onClick = { showResetTimeDialog = true }) {
                        Icon(Icons.Outlined.Schedule, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text(TimeUtils.formatTimeOfDay(settings.resetHour, settings.resetMinute))
                    }
                }

                Spacer(Modifier.height(12.dp))
                HorizontalDivider(color = BorderHairline)
                Spacer(Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Kunci ubah di jam aktif", fontWeight = FontWeight.Medium, color = TextPrimary)
                        Text(
                            "Tahan perubahan kuota selama rentang jam aktif.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                    Switch(
                        checked = settings.activeWindowEnabled,
                        onCheckedChange = { enable ->
                            if (!enable && lockedByWindow) {
                                pendingFriction = PendingFrictionAction(
                                    title = "Matikan kunci jam aktif?",
                                    message = "Saat ini masih berada dalam jam aktif perlindungan.",
                                    onConfirmed = {
                                        onSetActiveWindow(
                                            false,
                                            settings.activeStartHour,
                                            settings.activeStartMinute,
                                            settings.activeEndHour,
                                            settings.activeEndMinute
                                        )
                                    }
                                )
                            } else {
                                onSetActiveWindow(
                                    enable,
                                    settings.activeStartHour,
                                    settings.activeStartMinute,
                                    settings.activeEndHour,
                                    settings.activeEndMinute
                                )
                            }
                        }
                    )
                }

                if (settings.activeWindowEnabled) {
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            modifier = Modifier.weight(1f),
                            onClick = { showStartTimeDialog = true }
                        ) {
                            Text("Mulai ${TimeUtils.formatTimeOfDay(settings.activeStartHour, settings.activeStartMinute)}")
                        }
                        OutlinedButton(
                            modifier = Modifier.weight(1f),
                            onClick = { showEndTimeDialog = true }
                        ) {
                            Text("Selesai ${TimeUtils.formatTimeOfDay(settings.activeEndHour, settings.activeEndMinute)}")
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))
                HorizontalDivider(color = BorderHairline)
                Spacer(Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = cooldownInput,
                        onValueChange = { cooldownInput = it.filter { ch -> ch.isDigit() } },
                        label = { Text("Cooldown ubah kuota (detik)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = {
                            val sec = cooldownInput.toIntOrNull()?.coerceIn(10, 300) ?: 30
                            cooldownInput = sec.toString()
                            onSetCooldownSeconds(sec)
                        }
                    ) {
                        Text("Simpan")
                    }
                }
            }
        }

        if (state.appLimits.isEmpty()) {
            item {
                SectionCard {
                    Text(
                        "Belum ada aplikasi yang dibatasi",
                        fontWeight = FontWeight.Medium,
                        color = TextPrimary
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Ketuk tombol Tambah untuk memilih aplikasi yang ingin dibatasi kuota hariannya.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
            }
        } else {
            items(state.appLimits, key = { it.id }) { item ->
                AppLimitCard(
                    entity = item,
                    onEdit = { editingLimit = item },
                    onToggle = { enabled -> onToggleEnabled(item, enabled) },
                    // Hapus langsung tanpa cooldown sesuai revisi
                    onDelete = { onDeleteLimit(item) }
                )
            }
        }

        item { Spacer(modifier = Modifier.height(20.dp)) }
    }

    if (showAppPicker) {
        AppPickerDialog(
            apps = state.installedApps,
            existingPackages = state.appLimits.map { it.packageName }.toSet(),
            onDismiss = { showAppPicker = false },
            onSelect = { app, minutes ->
                onAddLimit(app.packageName, app.label, minutes)
                showAppPicker = false
            }
        )
    }

    editingLimit?.let { current ->
        EditQuotaDialog(
            entity = current,
            onDismiss = { editingLimit = null },
            onSave = { newMinutes ->
                editingLimit = null
                if (newMinutes <= current.dailyLimitMinutes) {
                    onUpdateQuota(current, newMinutes)
                } else {
                    pendingFriction = PendingFrictionAction(
                        title = "Perbesar kuota ${current.appLabel}?",
                        message = "Menaikkan kuota dari ${current.dailyLimitMinutes} mnt menjadi $newMinutes mnt memerlukan cooldown.",
                        onConfirmed = { onUpdateQuota(current, newMinutes) }
                    )
                }
            }
        )
    }

    pendingFriction?.let { action ->
        CooldownConfirmDialog(
            title = action.title,
            message = action.message,
            cooldownSeconds = settings.confirmCooldownSeconds,
            isBlockedByActiveWindow = lockedByWindow,
            onDismiss = { pendingFriction = null },
            onConfirm = {
                val cb = action.onConfirmed
                pendingFriction = null
                cb()
            }
        )
    }

    if (showResetTimeDialog) {
        TimeEditDialog(
            title = "Jam reset harian",
            initialHour = settings.resetHour,
            initialMinute = settings.resetMinute,
            onDismiss = { showResetTimeDialog = false },
            onSave = { h, m ->
                showResetTimeDialog = false
                onSetResetTime(h, m)
            }
        )
    }

    if (showStartTimeDialog) {
        TimeEditDialog(
            title = "Mulai jam aktif",
            initialHour = settings.activeStartHour,
            initialMinute = settings.activeStartMinute,
            onDismiss = { showStartTimeDialog = false },
            onSave = { h, m ->
                showStartTimeDialog = false
                onSetActiveWindow(true, h, m, settings.activeEndHour, settings.activeEndMinute)
            }
        )
    }

    if (showEndTimeDialog) {
        TimeEditDialog(
            title = "Selesai jam aktif",
            initialHour = settings.activeEndHour,
            initialMinute = settings.activeEndMinute,
            onDismiss = { showEndTimeDialog = false },
            onSave = { h, m ->
                showEndTimeDialog = false
                onSetActiveWindow(true, settings.activeStartHour, settings.activeStartMinute, h, m)
            }
        )
    }
}

@Composable
private fun AppLimitCard(
    entity: AppLimitEntity,
    onEdit: () -> Unit,
    onToggle: (Boolean) -> Unit,
    onDelete: () -> Unit
) {
    val limitMillis = entity.dailyLimitMinutes * 60_000L
    val progress = (entity.usedMillisToday.toFloat() / limitMillis.coerceAtLeast(1L).toFloat()).coerceIn(0f, 1f)
    val isExhausted = entity.enabled && entity.usedMillisToday >= limitMillis

    SectionCard(
        borderColor = if (isExhausted) GoogleRed.copy(alpha = 0.45f) else BorderHairline
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(entity.appLabel, fontWeight = FontWeight.Medium, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                Text(entity.packageName, style = MaterialTheme.typography.labelSmall, color = TextSecondary)
            }
            Switch(checked = entity.enabled, onCheckedChange = onToggle)
        }

        Spacer(Modifier.height(10.dp))
        LinearProgressIndicator(
            progress = { progress },
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(4.dp)),
            color = if (isExhausted) GoogleRed else if (entity.enabled) GoogleBlue else TextSecondary,
            trackColor = SurfaceTint
        )
        Spacer(Modifier.height(6.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "${TimeUtils.formatDuration(entity.usedMillisToday)} / ${entity.dailyLimitMinutes} mnt",
                style = MaterialTheme.typography.bodySmall,
                color = if (isExhausted) GoogleRed else TextSecondary
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusPill(
                    text = if (!entity.enabled) "Nonaktif" else if (isExhausted) "Terkunci" else "Aman",
                    color = if (!entity.enabled) TextSecondary else if (isExhausted) GoogleRed else GoogleGreen
                )
                IconButton(onClick = onEdit) {
                    Icon(Icons.Outlined.Edit, contentDescription = "Ubah kuota", tint = TextSecondary)
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Outlined.DeleteOutline, contentDescription = "Hapus", tint = GoogleRed)
                }
            }
        }
    }
}

@Composable
private fun AppPickerDialog(
    apps: List<InstalledAppInfo>,
    existingPackages: Set<String>,
    onDismiss: () -> Unit,
    onSelect: (InstalledAppInfo, Int) -> Unit
) {
    var search by remember { mutableStateOf("") }
    var defaultMinutes by remember { mutableStateOf("30") }

    val filtered = remember(apps, search, existingPackages) {
        apps.filter {
            it.packageName !in existingPackages &&
                (search.isBlank() ||
                    it.label.contains(search, ignoreCase = true) ||
                    it.packageName.contains(search, ignoreCase = true))
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceWhite,
        title = { Text("Pilih aplikasi target", fontWeight = FontWeight.SemiBold, color = TextPrimary) },
        text = {
            Column {
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    label = { Text("Cari nama atau paket") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = defaultMinutes,
                    onValueChange = { defaultMinutes = it.filter { ch -> ch.isDigit() } },
                    label = { Text("Kuota harian (menit)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                LazyColumn(modifier = Modifier.heightIn(max = 260.dp)) {
                    items(filtered, key = { it.packageName }) { app ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    val mins = defaultMinutes.toIntOrNull()?.coerceIn(1, 720) ?: 30
                                    onSelect(app, mins)
                                }
                                .padding(vertical = 10.dp)
                        ) {
                            Text(app.label, fontWeight = FontWeight.Medium, color = TextPrimary)
                            Text(app.packageName, style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                        }
                        HorizontalDivider(color = BorderHairline)
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Tutup") }
        }
    )
}

@Composable
private fun EditQuotaDialog(
    entity: AppLimitEntity,
    onDismiss: () -> Unit,
    onSave: (Int) -> Unit
) {
    var minutes by remember { mutableIntStateOf(entity.dailyLimitMinutes) }
    var text by remember { mutableStateOf(entity.dailyLimitMinutes.toString()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceWhite,
        title = { Text("Kuota ${entity.appLabel}", fontWeight = FontWeight.SemiBold, color = TextPrimary) },
        text = {
            Column {
                Text(
                    "Menurunkan kuota langsung berlaku. Menaikkan kuota memerlukan cooldown.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = text,
                    onValueChange = {
                        text = it.filter { ch -> ch.isDigit() }
                        minutes = text.toIntOrNull() ?: entity.dailyLimitMinutes
                    },
                    label = { Text("Kuota harian (menit)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Batal") }
        },
        confirmButton = {
            Button(onClick = { onSave(minutes.coerceIn(1, 720)) }) {
                Text("Simpan")
            }
        }
    )
}

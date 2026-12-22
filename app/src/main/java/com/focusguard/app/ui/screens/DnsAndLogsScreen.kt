package com.focusguard.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.focusguard.app.data.local.DnsPatternEntity
import com.focusguard.app.data.local.MonitoredPackageEntity
import com.focusguard.app.data.local.PackageCategory
import com.focusguard.app.ui.MainUiState
import com.focusguard.app.ui.components.SectionCard
import com.focusguard.app.ui.components.StatusPill
import com.focusguard.app.ui.theme.GoogleAmber
import com.focusguard.app.ui.theme.GoogleBlue
import com.focusguard.app.ui.theme.GoogleGreen
import com.focusguard.app.ui.theme.GoogleRed
import com.focusguard.app.ui.theme.TextPrimary
import com.focusguard.app.ui.theme.TextSecondary
import com.focusguard.app.util.TimeUtils

@Composable
fun DnsAndLogsScreen(
    state: MainUiState,
    onSetDnsGuardEnabled: (Boolean) -> Unit,
    onSetDnsCooldownMs: (Long) -> Unit,
    onAddDnsPattern: (String, (Boolean) -> Unit) -> Unit,
    onToggleDnsPattern: (DnsPatternEntity, Boolean) -> Unit,
    onDeleteDnsPattern: (DnsPatternEntity) -> Unit,
    onAddSettingsPackage: (String, (Boolean) -> Unit) -> Unit,
    onToggleSettingsPackage: (MonitoredPackageEntity, Boolean) -> Unit,
    onDeleteSettingsPackage: (MonitoredPackageEntity) -> Unit,
    onClearLogs: () -> Unit
) {
    var patternInput by remember { mutableStateOf("") }
    var settingsPkgInput by remember { mutableStateOf("") }
    var cooldownInput by remember(state.settings.f3CooldownMillis) {
        mutableStateOf(state.settings.f3CooldownMillis.toString())
    }
    var logFilter by remember { mutableStateOf("ALL") }

    val settingsPackages = remember(state.monitoredPackages) {
        state.monitoredPackages.filter { it.category == PackageCategory.SETTINGS.name }
    }

    val filteredLogs = remember(state.logs, logFilter) {
        if (logFilter == "ALL") state.logs
        else state.logs.filter { it.module.startsWith(logFilter) }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Spacer(modifier = Modifier.height(6.dp))
            Text("Private DNS & log", fontSize = 22.sp, fontWeight = FontWeight.Medium, color = TextPrimary)
            Text(
                "Menahan akses ke menu Private DNS tanpa mengganggu Wi-Fi, Bluetooth, atau Baterai.",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )
        }

        // Kontrol F3
        item {
            SectionCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Private DNS Guard", fontWeight = FontWeight.Medium, color = TextPrimary)
                        Text(
                            if (state.permissions.accessibilityEnabled) "Accessibility Service terhubung"
                            else "Perlu aktifkan Accessibility di Beranda",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (state.permissions.accessibilityEnabled) GoogleGreen else GoogleAmber
                        )
                    }
                    Switch(
                        checked = state.settings.f3DnsGuardEnabled,
                        onCheckedChange = onSetDnsGuardEnabled
                    )
                }

                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = cooldownInput,
                        onValueChange = { cooldownInput = it.filter { ch -> ch.isDigit() } },
                        label = { Text("Cooldown redirect (ms)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = {
                            val ms = cooldownInput.toLongOrNull()?.coerceIn(500L, 10_000L) ?: 2000L
                            cooldownInput = ms.toString()
                            onSetDnsCooldownMs(ms)
                        }
                    ) {
                        Text("Simpan")
                    }
                }
            }
        }

        // Pola Label Private DNS
        item {
            SectionCard {
                Text("Pola label Private DNS", fontWeight = FontWeight.Medium, color = GoogleBlue)
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = patternInput,
                        onValueChange = { patternInput = it },
                        label = { Text("mis. DNS pribadi / OEM label") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = {
                            onAddDnsPattern(patternInput) { ok ->
                                if (ok) patternInput = ""
                            }
                        }
                    ) {
                        Text("Tambah")
                    }
                }
                Spacer(Modifier.height(8.dp))
                state.dnsPatterns.forEach { p ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(p.pattern, style = MaterialTheme.typography.bodySmall, color = TextPrimary, modifier = Modifier.weight(1f))
                        Switch(
                            checked = p.enabled,
                            onCheckedChange = { onToggleDnsPattern(p, it) }
                        )
                        if (!p.isDefault) {
                            IconButton(onClick = { onDeleteDnsPattern(p) }) {
                                Icon(Icons.Outlined.DeleteOutline, contentDescription = "Hapus", tint = GoogleRed)
                            }
                        }
                    }
                }
            }
        }

        // Paket Settings OEM
        item {
            SectionCard {
                Text("Paket Settings sistem / OEM", fontWeight = FontWeight.Medium, color = GoogleBlue)
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = settingsPkgInput,
                        onValueChange = { settingsPkgInput = it },
                        label = { Text("com.vendor.settings") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = {
                            onAddSettingsPackage(settingsPkgInput) { ok ->
                                if (ok) settingsPkgInput = ""
                            }
                        }
                    ) {
                        Text("Tambah")
                    }
                }
                Spacer(Modifier.height(8.dp))
                settingsPackages.forEach { pkg ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(pkg.packageName, style = MaterialTheme.typography.bodySmall, color = TextPrimary, modifier = Modifier.weight(1f))
                        Switch(
                            checked = pkg.enabled,
                            onCheckedChange = { onToggleSettingsPackage(pkg, it) }
                        )
                        if (!pkg.isDefault) {
                            IconButton(onClick = { onDeleteSettingsPackage(pkg) }) {
                                Icon(Icons.Outlined.DeleteOutline, contentDescription = "Hapus", tint = GoogleRed)
                            }
                        }
                    }
                }
            }
        }

        // Log Lokal Ringan
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Log aktivitas (${filteredLogs.size})",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium,
                    color = TextPrimary
                )
                OutlinedButton(onClick = onClearLogs) {
                    Text("Hapus log", fontSize = 12.sp)
                }
            }
            Spacer(Modifier.height(6.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(listOf("ALL", "F1", "F2", "F3", "SYSTEM")) { mod ->
                    FilterChip(
                        selected = logFilter == mod,
                        onClick = { logFilter = mod },
                        label = { Text(mod) }
                    )
                }
            }
        }

        if (filteredLogs.isEmpty()) {
            item {
                SectionCard {
                    Text(
                        "Belum ada log. Event juga dikirim ke Logcat (tag: FocusGuard).",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
            }
        } else {
            items(filteredLogs, key = { it.id }) { log ->
                val color = when {
                    log.module.startsWith("F1") -> GoogleRed
                    log.module.startsWith("F2") -> GoogleAmber
                    log.module.startsWith("F3") -> GoogleBlue
                    else -> GoogleGreen
                }
                SectionCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        StatusPill(text = log.module, color = color)
                        Text(
                            text = TimeUtils.formatTimestamp(log.timestamp),
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            color = TextSecondary
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = log.packageName,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        color = TextPrimary
                    )
                    Text(
                        text = log.detail,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
            }
        }

        item { Spacer(modifier = Modifier.height(20.dp)) }
    }
}

package com.focusguard.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.focusguard.app.data.local.BlockedKeywordEntity
import com.focusguard.app.data.local.KeywordMatchMode
import com.focusguard.app.data.local.MonitoredPackageEntity
import com.focusguard.app.data.local.PackageCategory
import com.focusguard.app.ui.MainUiState
import com.focusguard.app.ui.components.SectionCard
import com.focusguard.app.ui.components.StatusPill
import com.focusguard.app.ui.theme.BorderHairline
import com.focusguard.app.ui.theme.GoogleAmber
import com.focusguard.app.ui.theme.GoogleBlue
import com.focusguard.app.ui.theme.GoogleGreen
import com.focusguard.app.ui.theme.GoogleRed
import com.focusguard.app.ui.theme.TextPrimary
import com.focusguard.app.ui.theme.TextSecondary
import com.focusguard.app.util.PermissionHelper

@Composable
fun KeywordsScreen(
    state: MainUiState,
    onSetImeEnabled: (Boolean) -> Unit,
    onSetA11yEnabled: (Boolean) -> Unit,
    onSetBrowserOnly: (Boolean) -> Unit,
    onSetRedirectHomeOnMatch: (Boolean) -> Unit,
    onSetHideKeywords: (Boolean) -> Unit,
    onAddKeyword: (String, KeywordMatchMode, Boolean, (Boolean) -> Unit) -> Unit,
    onToggleKeyword: (BlockedKeywordEntity, Boolean) -> Unit,
    onDeleteKeyword: (BlockedKeywordEntity) -> Unit,
    onAddBrowserPackage: (String, (Boolean) -> Unit) -> Unit,
    onToggleBrowserPackage: (MonitoredPackageEntity, Boolean) -> Unit,
    onDeleteBrowserPackage: (MonitoredPackageEntity) -> Unit
) {
    val context = LocalContext.current
    var keywordInput by remember { mutableStateOf("") }
    var matchMode by remember { mutableStateOf(KeywordMatchMode.CONTAINS) }
    var hashOnly by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf<String?>(null) }
    var feedbackIsError by remember { mutableStateOf(false) }
    var pkgInput by remember { mutableStateOf("") }

    val browserPackages = remember(state.monitoredPackages) {
        state.monitoredPackages.filter { it.category == PackageCategory.BROWSER.name }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Spacer(modifier = Modifier.height(6.dp))
            Text("Blokir kata kunci", fontSize = 22.sp, fontWeight = FontWeight.Medium, color = TextPrimary)
            Text(
                "Keyboard FocusGuard (utama) + perlindungan browser untuk paste/voice",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )
        }

        // Kontrol 2 lapis
        item {
            SectionCard {
                ToggleRow(
                    title = "Keyboard FocusGuard",
                    subtitle = "Saring kata kunci sebelum terkirim saat mengetik.",
                    checked = state.settings.f2ImeEnabled,
                    onCheckedChange = onSetImeEnabled
                )
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = BorderHairline)
                ToggleRow(
                    title = "Lapisan browser (Accessibility)",
                    subtitle = "Deteksi kata kunci dari paste, autocomplete & voice search.",
                    checked = state.settings.f2AccessibilityEnabled,
                    onCheckedChange = onSetA11yEnabled
                )
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = BorderHairline)
                ToggleRow(
                    title = "Tutup aplikasi saat terdeteksi",
                    subtitle = "Nonaktif = hanya bersihkan kolom pencarian tanpa keluar app.",
                    checked = state.settings.f2RedirectHomeOnMatch,
                    onCheckedChange = onSetRedirectHomeOnMatch
                )
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = BorderHairline)
                ToggleRow(
                    title = "Hanya browser & pencarian",
                    subtitle = "Tidak mengganggu aplikasi chat sehari-hari.",
                    checked = state.settings.f2BrowserOnlyMode,
                    onCheckedChange = onSetBrowserOnly
                )
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = BorderHairline)
                ToggleRow(
                    title = "Sembunyikan daftar kata kunci",
                    subtitle = "Tampilkan teks tersamar di layar.",
                    checked = state.settings.hideKeywordsInUi,
                    onCheckedChange = onSetHideKeywords
                )
                Spacer(Modifier.height(10.dp))
                OutlinedButton(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        if (state.permissions.imeEnabled) {
                            PermissionHelper.showInputMethodPicker(context)
                        } else {
                            PermissionHelper.openInputMethodSettings(context)
                        }
                    }
                ) {
                    Text(
                        if (state.permissions.imeIsDefault) "FocusGuard Keyboard aktif (ganti)"
                        else "Pilih FocusGuard Keyboard"
                    )
                }
            }
        }

        // Tambah keyword baru
        item {
            SectionCard {
                Text("Tambah kata kunci", fontWeight = FontWeight.Medium, color = GoogleBlue)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = keywordInput,
                    onValueChange = {
                        keywordInput = it
                        feedback = null
                    },
                    label = { Text("Kata atau frasa (min. 2 huruf)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = !hashOnly && matchMode == KeywordMatchMode.CONTAINS,
                        onClick = {
                            hashOnly = false
                            matchMode = KeywordMatchMode.CONTAINS
                        },
                        label = { Text("Contains") }
                    )
                    FilterChip(
                        selected = matchMode == KeywordMatchMode.EXACT,
                        onClick = { matchMode = KeywordMatchMode.EXACT },
                        label = { Text("Exact Match") }
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = hashOnly,
                        onCheckedChange = {
                            hashOnly = it
                            if (it) matchMode = KeywordMatchMode.EXACT
                        }
                    )
                    Text(
                        "Simpan hanya hash SHA-256 (Exact Match)",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
                feedback?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (feedbackIsError) GoogleRed else GoogleGreen
                    )
                    Spacer(Modifier.height(4.dp))
                }
                Button(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        val raw = keywordInput
                        onAddKeyword(raw, matchMode, hashOnly) { ok ->
                            if (ok) {
                                keywordInput = ""
                                feedbackIsError = false
                                feedback = "Kata kunci tersimpan lokal."
                            } else {
                                feedbackIsError = true
                                feedback = "Gagal menyimpan (terlalu pendek atau sudah ada)."
                            }
                        }
                    }
                ) {
                    Icon(Icons.Outlined.Add, contentDescription = null)
                    Spacer(Modifier.width(4.dp))
                    Text("Tambahkan")
                }
            }
        }

        // Daftar keyword (hapus langsung tanpa cooldown!)
        item {
            Text(
                "Daftar kata kunci (${state.keywords.size})",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Medium,
                color = TextPrimary
            )
        }

        if (state.keywords.isEmpty()) {
            item {
                SectionCard {
                    Text("Belum ada kata kunci terblokir.", color = TextSecondary, style = MaterialTheme.typography.bodySmall)
                }
            }
        } else {
            items(state.keywords, key = { it.id }) { kw ->
                SectionCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = state.decryptKeywordForDisplay(kw),
                                fontWeight = FontWeight.Medium,
                                color = TextPrimary
                            )
                            Spacer(Modifier.height(4.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                StatusPill(text = kw.matchMode, color = GoogleBlue)
                                if (kw.isHashedOnly) {
                                    StatusPill(text = "HASHED", color = GoogleAmber)
                                }
                            }
                        }
                        Switch(
                            checked = kw.enabled,
                            onCheckedChange = { onToggleKeyword(kw, it) }
                        )
                        // Hapus langsung tanpa cooldown sesuai revisi
                        IconButton(onClick = { onDeleteKeyword(kw) }) {
                            Icon(Icons.Outlined.DeleteOutline, contentDescription = "Hapus", tint = GoogleRed)
                        }
                    }
                }
            }
        }

        // Daftar paket browser
        item {
            Spacer(Modifier.height(4.dp))
            SectionCard {
                Text("Paket browser terpantau", fontWeight = FontWeight.Medium, color = GoogleBlue)
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = pkgInput,
                        onValueChange = { pkgInput = it },
                        label = { Text("com.example.browser") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = {
                            onAddBrowserPackage(pkgInput) { ok ->
                                if (ok) pkgInput = ""
                            }
                        }
                    ) {
                        Text("Tambah")
                    }
                }
                Spacer(Modifier.height(8.dp))
                browserPackages.forEach { pkg ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = pkg.packageName,
                            style = MaterialTheme.typography.bodySmall,
                            color = TextPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        Switch(
                            checked = pkg.enabled,
                            onCheckedChange = { onToggleBrowserPackage(pkg, it) }
                        )
                        if (!pkg.isDefault) {
                            IconButton(onClick = { onDeleteBrowserPackage(pkg) }) {
                                Icon(Icons.Outlined.DeleteOutline, contentDescription = "Hapus", tint = GoogleRed)
                            }
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(20.dp))
        }
    }
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.Medium, color = TextPrimary)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
        }
        Spacer(Modifier.width(8.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

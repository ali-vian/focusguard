package com.focusguard.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.focusguard.app.ui.theme.BorderHairline
import com.focusguard.app.ui.theme.GoogleAmber
import com.focusguard.app.ui.theme.GoogleBlue
import com.focusguard.app.ui.theme.GoogleGreen
import com.focusguard.app.ui.theme.GoogleRed
import com.focusguard.app.ui.theme.SurfaceWhite
import com.focusguard.app.ui.theme.TextPrimary
import com.focusguard.app.ui.theme.TextSecondary
import kotlinx.coroutines.delay

@Composable
fun SectionCard(
    modifier: Modifier = Modifier,
    borderColor: Color = BorderHairline,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
        border = BorderStroke(1.dp, borderColor),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.5.dp)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            content = content
        )
    }
}

@Composable
fun StatusPill(
    text: String,
    color: Color
) {
    Surface(
        shape = RoundedCornerShape(50),
        color = color.copy(alpha = 0.12f)
    ) {
        Text(
            text = text,
            color = color,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

/**
 * Dialog friksi self-control (dipakai hanya saat melonggarkan kuota/menonaktifkan jam aktif).
 * Penghapusan aplikasi & kata kunci TIDAK menggunakan cooldown.
 */
@Composable
fun CooldownConfirmDialog(
    title: String,
    message: String,
    cooldownSeconds: Int,
    confirmLabel: String = "Lanjutkan",
    isBlockedByActiveWindow: Boolean = false,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    var remaining by remember(cooldownSeconds) { mutableIntStateOf(cooldownSeconds.coerceAtLeast(10)) }

    LaunchedEffect(cooldownSeconds, isBlockedByActiveWindow) {
        if (!isBlockedByActiveWindow) {
            while (remaining > 0) {
                delay(1000L)
                remaining--
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceWhite,
        title = {
            Text(
                text = title,
                color = if (isBlockedByActiveWindow) GoogleRed else TextPrimary,
                fontWeight = FontWeight.SemiBold
            )
        },
        text = {
            Column {
                Text(text = message, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                Spacer(modifier = Modifier.height(14.dp))
                if (isBlockedByActiveWindow) {
                    StatusPill(
                        text = "Terkunci selama jam aktif",
                        color = GoogleRed
                    )
                } else {
                    val progress = 1f - (remaining.toFloat() / cooldownSeconds.coerceAtLeast(10).toFloat())
                    LinearProgressIndicator(
                        progress = { progress.coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth(),
                        color = if (remaining == 0) GoogleGreen else GoogleBlue
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = if (remaining > 0) {
                            "Tunggu $remaining detik sebelum perubahan diizinkan."
                        } else {
                            "Siap dikonfirmasi."
                        },
                        color = TextSecondary,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) {
                Text("Batal")
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                enabled = !isBlockedByActiveWindow && remaining == 0,
                colors = ButtonDefaults.buttonColors(containerColor = if (remaining == 0) GoogleBlue else GoogleAmber)
            ) {
                Text(if (remaining > 0 && !isBlockedByActiveWindow) "Tunggu (${remaining}d)" else confirmLabel)
            }
        }
    )
}

@Composable
fun TimeEditDialog(
    title: String,
    initialHour: Int,
    initialMinute: Int,
    onDismiss: () -> Unit,
    onSave: (Int, Int) -> Unit
) {
    var hour by remember { mutableIntStateOf(initialHour) }
    var minute by remember { mutableIntStateOf(initialMinute) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceWhite,
        title = { Text(title, fontWeight = FontWeight.SemiBold, color = TextPrimary) },
        text = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                NumberStepper(
                    label = "Jam",
                    value = hour,
                    min = 0,
                    max = 23,
                    onChange = { hour = it }
                )
                Spacer(modifier = Modifier.width(16.dp))
                Text(":", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                Spacer(modifier = Modifier.width(16.dp))
                NumberStepper(
                    label = "Menit",
                    value = minute,
                    min = 0,
                    max = 59,
                    onChange = { minute = it }
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Batal") }
        },
        confirmButton = {
            Button(onClick = { onSave(hour, minute) }) { Text("Simpan") }
        }
    )
}

@Composable
private fun NumberStepper(
    label: String,
    value: Int,
    min: Int,
    max: Int,
    onChange: (Int) -> Unit
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = TextSecondary)
        TextButton(onClick = { onChange(if (value >= max) min else value + 1) }) {
            Text("▲", fontSize = 18.sp, color = GoogleBlue)
        }
        Text(
            text = "%02d".format(value),
            fontSize = 28.sp,
            fontWeight = FontWeight.Medium,
            color = TextPrimary
        )
        TextButton(onClick = { onChange(if (value <= min) max else value - 1) }) {
            Text("▼", fontSize = 18.sp, color = GoogleBlue)
        }
    }
}

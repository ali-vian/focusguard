package com.focusguard.app.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "app_limits",
    indices = [Index(value = ["packageName"], unique = true)]
)
data class AppLimitEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val packageName: String,
    val appLabel: String,
    val dailyLimitMinutes: Int,
    val enabled: Boolean = true,
    val usedMillisToday: Long = 0L,
    val lastResetDayKey: String = "",
    val updatedAt: Long = System.currentTimeMillis()
)

enum class KeywordMatchMode {
    CONTAINS,
    EXACT
}

@Entity(
    tableName = "blocked_keywords",
    indices = [Index(value = ["valueHash"], unique = true)]
)
data class BlockedKeywordEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** Teks terenkripsi AES-GCM (kosong jika isHashedOnly = true). */
    val encryptedValue: String,
    /** SHA-256 hash dari kata kunci ternormalisasi (dipakai untuk deduplikasi & mode hash exact). */
    val valueHash: String,
    /** Pratinjau singkat tersamar untuk UI saat disembunyikan (mis. "c***h"). */
    val maskedPreview: String,
    val matchMode: String = KeywordMatchMode.CONTAINS.name,
    val isHashedOnly: Boolean = false,
    val enabled: Boolean = true,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "dns_patterns",
    indices = [Index(value = ["pattern"], unique = true)]
)
data class DnsPatternEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val pattern: String,
    val enabled: Boolean = true,
    val isDefault: Boolean = false
)

enum class PackageCategory {
    SETTINGS,
    BROWSER
}

@Entity(
    tableName = "monitored_packages",
    indices = [Index(value = ["packageName", "category"], unique = true)]
)
data class MonitoredPackageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val packageName: String,
    val category: String,
    val enabled: Boolean = true,
    val isDefault: Boolean = false
)

@Entity(tableName = "event_logs")
data class EventLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestamp: Long = System.currentTimeMillis(),
    /** F1, F2_IME, F2_A11Y, F3, SYSTEM */
    val module: String,
    val packageName: String,
    /** Alasan/ringkasan singkat TANPA menyimpan isi ketikan penuh */
    val detail: String
)

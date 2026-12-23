package com.focusguard.app.data

import android.util.Log
import com.focusguard.app.data.local.AppLimitEntity
import com.focusguard.app.data.local.BlockedKeywordEntity
import com.focusguard.app.data.local.DnsPatternEntity
import com.focusguard.app.data.local.EventLogEntity
import com.focusguard.app.data.local.FocusGuardDatabase
import com.focusguard.app.data.local.KeywordMatchMode
import com.focusguard.app.data.local.MonitoredPackageEntity
import com.focusguard.app.data.local.PackageCategory
import com.focusguard.app.data.preferences.PreferencesRepository
import com.focusguard.app.util.CryptoUtils
import kotlinx.coroutines.flow.Flow

class FocusGuardRepository(
    private val db: FocusGuardDatabase,
    val prefs: PreferencesRepository
) {
    private val appLimitDao = db.appLimitDao()
    private val keywordDao = db.blockedKeywordDao()
    private val dnsPatternDao = db.dnsPatternDao()
    private val monitoredPkgDao = db.monitoredPackageDao()
    private val eventLogDao = db.eventLogDao()

    val appLimitsFlow: Flow<List<AppLimitEntity>> = appLimitDao.observeAll()
    val keywordsFlow: Flow<List<BlockedKeywordEntity>> = keywordDao.observeAll()
    val dnsPatternsFlow: Flow<List<DnsPatternEntity>> = dnsPatternDao.observeAll()
    val monitoredPackagesFlow: Flow<List<MonitoredPackageEntity>> = monitoredPkgDao.observeAll()
    val eventLogsFlow: Flow<List<EventLogEntity>> = eventLogDao.observeRecent()

    suspend fun ensureDefaultsSeeded() {
        // Selalu tambahkan paket/pola default baru via IGNORE agar user yang upgrade APK tetap mendapat update daftar browser/OEM
        dnsPatternDao.insertAll(
            FocusGuardDatabase.DEFAULT_DNS_PATTERNS.map {
                DnsPatternEntity(pattern = it, enabled = true, isDefault = true)
            }
        )
        monitoredPkgDao.insertAll(
            FocusGuardDatabase.DEFAULT_SETTINGS_PACKAGES.map {
                MonitoredPackageEntity(
                    packageName = it,
                    category = PackageCategory.SETTINGS.name,
                    enabled = true,
                    isDefault = true
                )
            } + FocusGuardDatabase.DEFAULT_BROWSER_PACKAGES.map {
                MonitoredPackageEntity(
                    packageName = it,
                    category = PackageCategory.BROWSER.name,
                    enabled = true,
                    isDefault = true
                )
            }
        )
        val current = prefs.getSettingsOnce()
        if (!current.defaultsSeeded) {
            prefs.markDefaultsSeeded()
            logEvent("SYSTEM", "com.focusguard.app", "Inisialisasi aturan default selesai")
        }
    }

    // --- F1: App Limits ---
    suspend fun getEnabledAppLimitsOnce(): List<AppLimitEntity> = appLimitDao.getEnabledOnce()

    suspend fun upsertAppLimit(entity: AppLimitEntity) {
        appLimitDao.upsert(entity.copy(updatedAt = System.currentTimeMillis()))
    }

    suspend fun updateAppLimit(entity: AppLimitEntity) {
        appLimitDao.update(entity.copy(updatedAt = System.currentTimeMillis()))
    }

    suspend fun deleteAppLimit(entity: AppLimitEntity) {
        appLimitDao.delete(entity)
    }

    suspend fun updateAppUsage(packageName: String, usedMillis: Long, dayKey: String) {
        appLimitDao.updateUsage(packageName, usedMillis, dayKey)
    }

    suspend fun resetAllUsage(dayKey: String) {
        appLimitDao.resetAllUsage(dayKey)
        logEvent("F1", "system", "Reset kuota harian ($dayKey)")
    }

    // --- F2: Keywords ---
    suspend fun getEnabledKeywordsOnce(): List<BlockedKeywordEntity> = keywordDao.getEnabledOnce()

    suspend fun addKeyword(rawInput: String, mode: KeywordMatchMode, hashOnly: Boolean): Boolean {
        val normalized = CryptoUtils.normalize(rawInput)
        if (normalized.length < 2) return false

        val effectiveMode = if (hashOnly) KeywordMatchMode.EXACT else mode
        val hash = CryptoUtils.sha256(normalized)
        val encrypted = if (hashOnly) "" else CryptoUtils.encrypt(normalized)
        val masked = maskPreview(normalized)

        val rowId = keywordDao.insert(
            BlockedKeywordEntity(
                encryptedValue = encrypted,
                valueHash = hash,
                maskedPreview = masked,
                matchMode = effectiveMode.name,
                isHashedOnly = hashOnly,
                enabled = true
            )
        )
        if (rowId != -1L) {
            logEvent("F2", "config", "Keyword ditambah (${effectiveMode.name}, hashOnly=$hashOnly)")
            return true
        }
        return false
    }

    suspend fun updateKeyword(entity: BlockedKeywordEntity) = keywordDao.update(entity)
    suspend fun deleteKeyword(entity: BlockedKeywordEntity) = keywordDao.delete(entity)

    private fun maskPreview(normalized: String): String {
        return when {
            normalized.length <= 2 -> "*".repeat(normalized.length)
            normalized.length <= 4 -> "${normalized.first()}${"*".repeat(normalized.length - 1)}"
            else -> "${normalized.first()}${"*".repeat((normalized.length - 2).coerceAtMost(6))}${normalized.last()}"
        }
    }

    // --- F3: DNS Patterns ---
    suspend fun getEnabledDnsPatternsOnce(): List<DnsPatternEntity> = dnsPatternDao.getEnabledOnce()

    suspend fun addDnsPattern(rawPattern: String): Boolean {
        val normalized = CryptoUtils.normalize(rawPattern)
        if (normalized.length < 3) return false
        val id = dnsPatternDao.insert(DnsPatternEntity(pattern = normalized, enabled = true, isDefault = false))
        return id != -1L
    }

    suspend fun updateDnsPattern(entity: DnsPatternEntity) = dnsPatternDao.update(entity)
    suspend fun deleteDnsPattern(entity: DnsPatternEntity) = dnsPatternDao.delete(entity)

    // --- Monitored Packages ---
    suspend fun getEnabledPackagesByCategory(category: PackageCategory): Set<String> {
        return monitoredPkgDao.getEnabledByCategory(category.name).map { it.packageName }.toSet()
    }

    suspend fun addMonitoredPackage(packageName: String, category: PackageCategory): Boolean {
        val trimmed = packageName.trim()
        if (!trimmed.contains('.') || trimmed.contains(' ')) return false
        val id = monitoredPkgDao.insert(
            MonitoredPackageEntity(
                packageName = trimmed,
                category = category.name,
                enabled = true,
                isDefault = false
            )
        )
        return id != -1L
    }

    suspend fun updateMonitoredPackage(entity: MonitoredPackageEntity) = monitoredPkgDao.update(entity)
    suspend fun deleteMonitoredPackage(entity: MonitoredPackageEntity) = monitoredPkgDao.delete(entity)

    // --- Logs ---
    suspend fun logEvent(module: String, packageName: String, detail: String) {
        val safeDetail = detail.take(120)
        Log.i("FocusGuard", "[$module] pkg=$packageName | $safeDetail")
        eventLogDao.insert(
            EventLogEntity(
                timestamp = System.currentTimeMillis(),
                module = module,
                packageName = packageName,
                detail = safeDetail
            )
        )
        eventLogDao.trimOldLogs(300)
    }

    suspend fun clearLogs() {
        eventLogDao.clearAll()
    }
}

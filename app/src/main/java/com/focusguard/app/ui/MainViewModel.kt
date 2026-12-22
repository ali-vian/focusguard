package com.focusguard.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.focusguard.app.FocusGuardApp
import com.focusguard.app.data.local.AppLimitEntity
import com.focusguard.app.data.local.BlockedKeywordEntity
import com.focusguard.app.data.local.DnsPatternEntity
import com.focusguard.app.data.local.EventLogEntity
import com.focusguard.app.data.local.KeywordMatchMode
import com.focusguard.app.data.local.MonitoredPackageEntity
import com.focusguard.app.data.local.PackageCategory
import com.focusguard.app.data.preferences.GuardSettings
import com.focusguard.app.service.DailyResetScheduler
import com.focusguard.app.service.ScreenTimeMonitorService
import com.focusguard.app.util.CryptoUtils
import com.focusguard.app.util.InstalledAppInfo
import com.focusguard.app.util.PermissionHelper
import com.focusguard.app.util.PermissionStatus
import com.focusguard.app.util.TimeUtils
import com.focusguard.app.util.UsageStatsHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class MainUiState(
    val permissions: PermissionStatus = PermissionStatus(
        usageAccessGranted = false,
        overlayGranted = false,
        accessibilityEnabled = false,
        imeEnabled = false,
        imeIsDefault = false,
        ignoringBatteryOptimizations = false
    ),
    val monitorServiceRunning: Boolean = false,
    val settings: GuardSettings = GuardSettings(),
    val appLimits: List<AppLimitEntity> = emptyList(),
    val keywords: List<BlockedKeywordEntity> = emptyList(),
    val dnsPatterns: List<DnsPatternEntity> = emptyList(),
    val monitoredPackages: List<MonitoredPackageEntity> = emptyList(),
    val logs: List<EventLogEntity> = emptyList(),
    val installedApps: List<InstalledAppInfo> = emptyList()
) {
    val activeWindowNow: Boolean
        get() = settings.activeWindowEnabled && TimeUtils.isWithinActiveWindow(
            settings.activeStartHour,
            settings.activeStartMinute,
            settings.activeEndHour,
            settings.activeEndMinute
        )

    fun decryptKeywordForDisplay(entity: BlockedKeywordEntity): String {
        if (entity.isHashedOnly) return "SHA-256: ${entity.valueHash.take(12)}…"
        if (settings.hideKeywordsInUi) return entity.maskedPreview
        return CryptoUtils.decrypt(entity.encryptedValue).ifBlank { entity.maskedPreview }
    }
}

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as FocusGuardApp
    private val repo = app.repository

    private val _permissions = MutableStateFlow(PermissionHelper.getStatus(app))
    private val _serviceRunning = MutableStateFlow(ScreenTimeMonitorService.isRunning)
    private val _installedApps = MutableStateFlow<List<InstalledAppInfo>>(emptyList())

    private val baseFlow = combine(
        _permissions,
        _serviceRunning,
        repo.prefs.settingsFlow,
        repo.appLimitsFlow,
        repo.keywordsFlow
    ) { perms, running, settings, limits, keywords ->
        BaseSlice(perms, running, settings, limits, keywords)
    }

    private val secondaryFlow = combine(
        repo.dnsPatternsFlow,
        repo.monitoredPackagesFlow,
        repo.eventLogsFlow,
        _installedApps
    ) { dns, pkgs, logs, apps ->
        SecondarySlice(dns, pkgs, logs, apps)
    }

    val uiState: StateFlow<MainUiState> = combine(baseFlow, secondaryFlow) { base, sec ->
        MainUiState(
            permissions = base.perms,
            monitorServiceRunning = base.running,
            settings = base.settings,
            appLimits = base.limits,
            keywords = base.keywords,
            dnsPatterns = sec.dns,
            monitoredPackages = sec.pkgs,
            logs = sec.logs,
            installedApps = sec.apps
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = MainUiState(permissions = PermissionHelper.getStatus(app))
    )

    private data class BaseSlice(
        val perms: PermissionStatus,
        val running: Boolean,
        val settings: GuardSettings,
        val limits: List<AppLimitEntity>,
        val keywords: List<BlockedKeywordEntity>
    )

    private data class SecondarySlice(
        val dns: List<DnsPatternEntity>,
        val pkgs: List<MonitoredPackageEntity>,
        val logs: List<EventLogEntity>,
        val apps: List<InstalledAppInfo>
    )

    init {
        refreshPermissionsAndService()
        loadInstalledApps()
    }

    fun refreshPermissionsAndService() {
        val status = PermissionHelper.getStatus(app)
        _permissions.value = status
        _serviceRunning.value = ScreenTimeMonitorService.isRunning

        viewModelScope.launch {
            val settings = repo.prefs.getSettingsOnce()
            if (settings.monitorServiceEnabled && status.usageAccessGranted && !ScreenTimeMonitorService.isRunning) {
                ScreenTimeMonitorService.start(app)
                _serviceRunning.value = true
            }
        }
    }

    fun loadInstalledApps() {
        viewModelScope.launch(Dispatchers.IO) {
            _installedApps.value = UsageStatsHelper.getLaunchableApps(app)
        }
    }

    fun toggleMonitorService(enabled: Boolean) {
        viewModelScope.launch {
            repo.prefs.setMonitorServiceEnabled(enabled)
            if (enabled && PermissionHelper.hasUsageStatsPermission(app)) {
                ScreenTimeMonitorService.start(app)
                _serviceRunning.value = true
                repo.logEvent("F1", app.packageName, "Layanan pemantau diaktifkan")
            } else {
                ScreenTimeMonitorService.stop(app)
                _serviceRunning.value = false
                repo.logEvent("F1", app.packageName, "Layanan pemantau dihentikan")
            }
        }
    }

    // --- F1 Actions ---
    fun addOrUpdateAppLimit(pkg: String, label: String, dailyLimitMinutes: Int) {
        val clamped = dailyLimitMinutes.coerceIn(1, 720)
        viewModelScope.launch {
            val settings = repo.prefs.getSettingsOnce()
            val cycleStart = TimeUtils.getCurrentCycleStartMillis(settings.resetHour, settings.resetMinute)
            val dayKey = TimeUtils.getDayKey(cycleStart)
            repo.upsertAppLimit(
                AppLimitEntity(
                    packageName = pkg,
                    appLabel = label,
                    dailyLimitMinutes = clamped,
                    enabled = true,
                    usedMillisToday = 0L,
                    lastResetDayKey = dayKey
                )
            )
            repo.logEvent("F1", pkg, "Kuota harian diset: $clamped menit")
        }
    }

    fun updateAppLimitQuota(entity: AppLimitEntity, newMinutes: Int) {
        val clamped = newMinutes.coerceIn(1, 720)
        viewModelScope.launch {
            repo.updateAppLimit(entity.copy(dailyLimitMinutes = clamped))
            repo.logEvent("F1", entity.packageName, "Kuota diubah: ${entity.dailyLimitMinutes} -> $clamped mnt")
        }
    }

    fun setAppLimitEnabled(entity: AppLimitEntity, enabled: Boolean) {
        viewModelScope.launch {
            repo.updateAppLimit(entity.copy(enabled = enabled))
            repo.logEvent("F1", entity.packageName, if (enabled) "Batas diaktifkan" else "Batas dinonaktifkan")
        }
    }

    fun deleteAppLimit(entity: AppLimitEntity) {
        viewModelScope.launch {
            repo.deleteAppLimit(entity)
            repo.logEvent("F1", entity.packageName, "Aplikasi dihapus dari daftar batas")
        }
    }

    fun setResetTime(hour: Int, minute: Int) {
        viewModelScope.launch {
            repo.prefs.setResetTime(hour, minute)
            DailyResetScheduler.scheduleNextReset(app, hour, minute)
            repo.logEvent("F1", "system", "Jam reset harian diubah ke ${TimeUtils.formatTimeOfDay(hour, minute)}")
        }
    }

    fun setActiveWindow(enabled: Boolean, startH: Int, startM: Int, endH: Int, endM: Int) {
        viewModelScope.launch {
            repo.prefs.setActiveWindow(enabled, startH, startM, endH, endM)
        }
    }

    fun setConfirmCooldownSeconds(seconds: Int) {
        viewModelScope.launch {
            repo.prefs.setConfirmCooldownSeconds(seconds)
        }
    }

    // --- F2 Actions ---
    fun setF2ImeEnabled(enabled: Boolean) {
        viewModelScope.launch { repo.prefs.setF2ImeEnabled(enabled) }
    }

    fun setF2AccessibilityEnabled(enabled: Boolean) {
        viewModelScope.launch { repo.prefs.setF2AccessibilityEnabled(enabled) }
    }

    fun setF2BrowserOnlyMode(enabled: Boolean) {
        viewModelScope.launch { repo.prefs.setF2BrowserOnlyMode(enabled) }
    }

    fun setF2RedirectHomeOnMatch(enabled: Boolean) {
        viewModelScope.launch { repo.prefs.setF2RedirectHomeOnMatch(enabled) }
    }

    fun setHideKeywordsInUi(hidden: Boolean) {
        viewModelScope.launch { repo.prefs.setHideKeywordsInUi(hidden) }
    }

    fun addKeyword(raw: String, mode: KeywordMatchMode, hashOnly: Boolean, onResult: (Boolean) -> Unit) {
        viewModelScope.launch {
            val ok = repo.addKeyword(raw, mode, hashOnly)
            onResult(ok)
        }
    }

    fun setKeywordEnabled(entity: BlockedKeywordEntity, enabled: Boolean) {
        viewModelScope.launch { repo.updateKeyword(entity.copy(enabled = enabled)) }
    }

    fun deleteKeyword(entity: BlockedKeywordEntity) {
        viewModelScope.launch {
            repo.deleteKeyword(entity)
            repo.logEvent("F2", "config", "Aturan keyword #${entity.id} dihapus")
        }
    }

    // --- F3 Actions ---
    fun setF3DnsGuardEnabled(enabled: Boolean) {
        viewModelScope.launch { repo.prefs.setF3DnsGuardEnabled(enabled) }
    }

    fun setF3CooldownMillis(millis: Long) {
        viewModelScope.launch { repo.prefs.setF3CooldownMillis(millis) }
    }

    fun addDnsPattern(raw: String, onResult: (Boolean) -> Unit) {
        viewModelScope.launch { onResult(repo.addDnsPattern(raw)) }
    }

    fun setDnsPatternEnabled(entity: DnsPatternEntity, enabled: Boolean) {
        viewModelScope.launch { repo.updateDnsPattern(entity.copy(enabled = enabled)) }
    }

    fun deleteDnsPattern(entity: DnsPatternEntity) {
        viewModelScope.launch { repo.deleteDnsPattern(entity) }
    }

    // --- Monitored Packages ---
    fun addMonitoredPackage(pkg: String, category: PackageCategory, onResult: (Boolean) -> Unit) {
        viewModelScope.launch { onResult(repo.addMonitoredPackage(pkg, category)) }
    }

    fun setMonitoredPackageEnabled(entity: MonitoredPackageEntity, enabled: Boolean) {
        viewModelScope.launch { repo.updateMonitoredPackage(entity.copy(enabled = enabled)) }
    }

    fun deleteMonitoredPackage(entity: MonitoredPackageEntity) {
        viewModelScope.launch { repo.deleteMonitoredPackage(entity) }
    }

    // --- Logs ---
    fun clearLogs() {
        viewModelScope.launch { repo.clearLogs() }
    }
}

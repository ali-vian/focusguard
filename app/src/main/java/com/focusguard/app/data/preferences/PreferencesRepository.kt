package com.focusguard.app.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.focusGuardDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "focusguard_settings"
)

data class GuardSettings(
    val monitorServiceEnabled: Boolean = true,
    val resetHour: Int = 0,
    val resetMinute: Int = 0,
    val activeWindowEnabled: Boolean = false,
    val activeStartHour: Int = 7,
    val activeStartMinute: Int = 0,
    val activeEndHour: Int = 23,
    val activeEndMinute: Int = 0,
    val confirmCooldownSeconds: Int = 30,
    val f2ImeEnabled: Boolean = true,
    val f2AccessibilityEnabled: Boolean = true,
    val f2BrowserOnlyMode: Boolean = true,
    val f2RedirectHomeOnMatch: Boolean = false,
    val hideKeywordsInUi: Boolean = false,
    val f3DnsGuardEnabled: Boolean = true,
    val f3CooldownMillis: Long = 2000L,
    val defaultsSeeded: Boolean = false
)

class PreferencesRepository(private val context: Context) {

    private object Keys {
        val MONITOR_SERVICE_ENABLED = booleanPreferencesKey("monitor_service_enabled")
        val RESET_HOUR = intPreferencesKey("reset_hour")
        val RESET_MINUTE = intPreferencesKey("reset_minute")
        val ACTIVE_WINDOW_ENABLED = booleanPreferencesKey("active_window_enabled")
        val ACTIVE_START_HOUR = intPreferencesKey("active_start_hour")
        val ACTIVE_START_MINUTE = intPreferencesKey("active_start_minute")
        val ACTIVE_END_HOUR = intPreferencesKey("active_end_hour")
        val ACTIVE_END_MINUTE = intPreferencesKey("active_end_minute")
        val CONFIRM_COOLDOWN_SECONDS = intPreferencesKey("confirm_cooldown_seconds")
        val F2_IME_ENABLED = booleanPreferencesKey("f2_ime_enabled")
        val F2_ACCESSIBILITY_ENABLED = booleanPreferencesKey("f2_accessibility_enabled")
        val F2_BROWSER_ONLY_MODE = booleanPreferencesKey("f2_browser_only_mode")
        val F2_REDIRECT_HOME_ON_MATCH = booleanPreferencesKey("f2_redirect_home_on_match")
        val HIDE_KEYWORDS_IN_UI = booleanPreferencesKey("hide_keywords_in_ui")
        val F3_DNS_GUARD_ENABLED = booleanPreferencesKey("f3_dns_guard_enabled")
        val F3_COOLDOWN_MILLIS = longPreferencesKey("f3_cooldown_millis")
        val DEFAULTS_SEEDED = booleanPreferencesKey("defaults_seeded")
    }

    val settingsFlow: Flow<GuardSettings> = context.focusGuardDataStore.data.map { prefs ->
        GuardSettings(
            monitorServiceEnabled = prefs[Keys.MONITOR_SERVICE_ENABLED] ?: true,
            resetHour = prefs[Keys.RESET_HOUR] ?: 0,
            resetMinute = prefs[Keys.RESET_MINUTE] ?: 0,
            activeWindowEnabled = prefs[Keys.ACTIVE_WINDOW_ENABLED] ?: false,
            activeStartHour = prefs[Keys.ACTIVE_START_HOUR] ?: 7,
            activeStartMinute = prefs[Keys.ACTIVE_START_MINUTE] ?: 0,
            activeEndHour = prefs[Keys.ACTIVE_END_HOUR] ?: 23,
            activeEndMinute = prefs[Keys.ACTIVE_END_MINUTE] ?: 0,
            confirmCooldownSeconds = prefs[Keys.CONFIRM_COOLDOWN_SECONDS] ?: 30,
            f2ImeEnabled = prefs[Keys.F2_IME_ENABLED] ?: true,
            f2AccessibilityEnabled = prefs[Keys.F2_ACCESSIBILITY_ENABLED] ?: true,
            f2BrowserOnlyMode = prefs[Keys.F2_BROWSER_ONLY_MODE] ?: true,
            f2RedirectHomeOnMatch = prefs[Keys.F2_REDIRECT_HOME_ON_MATCH] ?: false,
            hideKeywordsInUi = prefs[Keys.HIDE_KEYWORDS_IN_UI] ?: false,
            f3DnsGuardEnabled = prefs[Keys.F3_DNS_GUARD_ENABLED] ?: true,
            f3CooldownMillis = prefs[Keys.F3_COOLDOWN_MILLIS] ?: 2000L,
            defaultsSeeded = prefs[Keys.DEFAULTS_SEEDED] ?: false
        )
    }

    suspend fun getSettingsOnce(): GuardSettings = settingsFlow.first()

    suspend fun setMonitorServiceEnabled(enabled: Boolean) {
        context.focusGuardDataStore.edit { it[Keys.MONITOR_SERVICE_ENABLED] = enabled }
    }

    suspend fun setResetTime(hour: Int, minute: Int) {
        context.focusGuardDataStore.edit {
            it[Keys.RESET_HOUR] = hour.coerceIn(0, 23)
            it[Keys.RESET_MINUTE] = minute.coerceIn(0, 59)
        }
    }

    suspend fun setActiveWindow(
        enabled: Boolean,
        startHour: Int,
        startMinute: Int,
        endHour: Int,
        endMinute: Int
    ) {
        context.focusGuardDataStore.edit {
            it[Keys.ACTIVE_WINDOW_ENABLED] = enabled
            it[Keys.ACTIVE_START_HOUR] = startHour.coerceIn(0, 23)
            it[Keys.ACTIVE_START_MINUTE] = startMinute.coerceIn(0, 59)
            it[Keys.ACTIVE_END_HOUR] = endHour.coerceIn(0, 23)
            it[Keys.ACTIVE_END_MINUTE] = endMinute.coerceIn(0, 59)
        }
    }

    suspend fun setConfirmCooldownSeconds(seconds: Int) {
        context.focusGuardDataStore.edit {
            it[Keys.CONFIRM_COOLDOWN_SECONDS] = seconds.coerceIn(10, 300)
        }
    }

    suspend fun setF2ImeEnabled(enabled: Boolean) {
        context.focusGuardDataStore.edit { it[Keys.F2_IME_ENABLED] = enabled }
    }

    suspend fun setF2AccessibilityEnabled(enabled: Boolean) {
        context.focusGuardDataStore.edit { it[Keys.F2_ACCESSIBILITY_ENABLED] = enabled }
    }

    suspend fun setF2BrowserOnlyMode(enabled: Boolean) {
        context.focusGuardDataStore.edit { it[Keys.F2_BROWSER_ONLY_MODE] = enabled }
    }

    suspend fun setF2RedirectHomeOnMatch(enabled: Boolean) {
        context.focusGuardDataStore.edit { it[Keys.F2_REDIRECT_HOME_ON_MATCH] = enabled }
    }

    suspend fun setHideKeywordsInUi(hidden: Boolean) {
        context.focusGuardDataStore.edit { it[Keys.HIDE_KEYWORDS_IN_UI] = hidden }
    }

    suspend fun setF3DnsGuardEnabled(enabled: Boolean) {
        context.focusGuardDataStore.edit { it[Keys.F3_DNS_GUARD_ENABLED] = enabled }
    }

    suspend fun setF3CooldownMillis(millis: Long) {
        context.focusGuardDataStore.edit { it[Keys.F3_COOLDOWN_MILLIS] = millis.coerceIn(500L, 10_000L) }
    }

    suspend fun markDefaultsSeeded() {
        context.focusGuardDataStore.edit { it[Keys.DEFAULTS_SEEDED] = true }
    }
}

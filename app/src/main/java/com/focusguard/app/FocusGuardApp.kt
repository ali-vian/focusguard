package com.focusguard.app

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import com.focusguard.app.data.FocusGuardRepository
import com.focusguard.app.data.local.FocusGuardDatabase
import com.focusguard.app.data.preferences.PreferencesRepository
import com.focusguard.app.service.DailyResetScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class FocusGuardApp : Application() {

    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    lateinit var database: FocusGuardDatabase
        private set

    lateinit var repository: FocusGuardRepository
        private set

    override fun onCreate() {
        super.onCreate()
        database = FocusGuardDatabase.getInstance(this)
        repository = FocusGuardRepository(database, PreferencesRepository(this))
        createNotificationChannels()

        appScope.launch {
            repository.ensureDefaultsSeeded()
            val settings = repository.prefs.getSettingsOnce()
            DailyResetScheduler.scheduleNextReset(this@FocusGuardApp, settings.resetHour, settings.resetMinute)
            DailyResetScheduler.schedulePeriodicFallback(this@FocusGuardApp)
        }
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_MONITOR,
                getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notification_channel_desc)
                setShowBadge(false)
            }
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
    }

    companion object {
        const val CHANNEL_MONITOR = "focusguard_monitor_channel"
    }
}

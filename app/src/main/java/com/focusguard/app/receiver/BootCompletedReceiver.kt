package com.focusguard.app.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.focusguard.app.FocusGuardApp
import com.focusguard.app.service.DailyResetScheduler
import com.focusguard.app.service.ScreenTimeMonitorService
import com.focusguard.app.util.PermissionHelper
import kotlinx.coroutines.launch

class BootCompletedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED &&
            action != Intent.ACTION_LOCKED_BOOT_COMPLETED &&
            action != Intent.ACTION_MY_PACKAGE_REPLACED
        ) {
            return
        }

        val pendingResult = goAsync()
        val app = context.applicationContext as FocusGuardApp
        app.appScope.launch {
            try {
                val settings = app.repository.prefs.getSettingsOnce()
                DailyResetScheduler.scheduleNextReset(app, settings.resetHour, settings.resetMinute)
                DailyResetScheduler.schedulePeriodicFallback(app)

                if (settings.monitorServiceEnabled && PermissionHelper.hasUsageStatsPermission(app)) {
                    ScreenTimeMonitorService.start(app)
                    app.repository.logEvent("SYSTEM", app.packageName, "Layanan dipulihkan setelah $action")
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}

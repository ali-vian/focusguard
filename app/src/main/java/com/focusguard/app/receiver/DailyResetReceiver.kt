package com.focusguard.app.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.focusguard.app.FocusGuardApp
import com.focusguard.app.service.BlockOverlayManager
import com.focusguard.app.service.DailyResetScheduler
import com.focusguard.app.util.TimeUtils
import kotlinx.coroutines.launch

class DailyResetReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val pendingResult = goAsync()
        val app = context.applicationContext as FocusGuardApp
        app.appScope.launch {
            try {
                val settings = app.repository.prefs.getSettingsOnce()
                val cycleStart = TimeUtils.getCurrentCycleStartMillis(settings.resetHour, settings.resetMinute)
                val dayKey = TimeUtils.getDayKey(cycleStart)
                app.repository.resetAllUsage(dayKey)
                BlockOverlayManager.hideHardBlock()
                DailyResetScheduler.scheduleNextReset(app, settings.resetHour, settings.resetMinute)
            } finally {
                pendingResult.finish()
            }
        }
    }
}

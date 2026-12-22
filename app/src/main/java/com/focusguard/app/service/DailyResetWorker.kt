package com.focusguard.app.service

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.focusguard.app.FocusGuardApp
import com.focusguard.app.util.TimeUtils

class DailyResetWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as FocusGuardApp
        val settings = app.repository.prefs.getSettingsOnce()
        val cycleStart = TimeUtils.getCurrentCycleStartMillis(settings.resetHour, settings.resetMinute)
        val dayKey = TimeUtils.getDayKey(cycleStart)

        val limits = app.repository.getEnabledAppLimitsOnce()
        val needsReset = limits.any { it.lastResetDayKey != dayKey }
        if (needsReset) {
            app.repository.resetAllUsage(dayKey)
            BlockOverlayManager.hideHardBlock()
        }
        DailyResetScheduler.scheduleNextReset(applicationContext, settings.resetHour, settings.resetMinute)
        return Result.success()
    }
}

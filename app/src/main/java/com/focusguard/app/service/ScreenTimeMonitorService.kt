package com.focusguard.app.service

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.focusguard.app.FocusGuardApp
import com.focusguard.app.MainActivity
import com.focusguard.app.R
import com.focusguard.app.util.PermissionHelper
import com.focusguard.app.util.TimeUtils
import com.focusguard.app.util.UsageStatsHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * F1 Foreground Service:
 * - Memantau aplikasi aktif & durasi harian via UsageStatsManager/UsageEvents.
 * - Berhenti polling saat layar mati (ACTION_SCREEN_OFF) agar hemat baterai.
 * - Menutup akses ke aplikasi yang kuotanya habis dengan overlay penuh tanpa tombol snooze.
 */
class ScreenTimeMonitorService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var monitorJob: Job? = null
    private var isScreenInteractive = true
    private var lastLoggedBlockPkg: String? = null
    private var lastLoggedBlockAt: Long = 0L
    private var lastDbSyncAt: Long = 0L
    private var lastActiveDayKey: String = ""

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    isScreenInteractive = false
                    BlockOverlayManager.hideHardBlock()
                }
                Intent.ACTION_SCREEN_ON,
                Intent.ACTION_USER_PRESENT -> {
                    isScreenInteractive = true
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        isScreenInteractive = pm.isInteractive

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        registerReceiver(screenReceiver, filter)
        startForegroundWithNotification("Memantau batas screen time lokal")
        startMonitoringLoop()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    override fun onDestroy() {
        isRunning = false
        monitorJob?.cancel()
        serviceScope.cancel()
        BlockOverlayManager.hideHardBlock()
        try {
            unregisterReceiver(screenReceiver)
        } catch (_: Exception) {
        }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startForegroundWithNotification(statusText: String) {
        val openAppIntent = Intent(this, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification: Notification = NotificationCompat.Builder(this, FocusGuardApp.CHANNEL_MONITOR)
            .setSmallIcon(R.drawable.ic_shield_notif)
            .setContentTitle("FocusGuard Aktif")
            .setContentText(statusText)
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(pendingIntent)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun startMonitoringLoop() {
        val app = application as FocusGuardApp
        monitorJob?.cancel()
        monitorJob = serviceScope.launch {
            while (isActive) {
                if (!isScreenInteractive) {
                    delay(3000L)
                    continue
                }

                try {
                    val settings = app.repository.prefs.getSettingsOnce()
                    if (!settings.monitorServiceEnabled) {
                        BlockOverlayManager.hideHardBlock()
                        delay(2500L)
                        continue
                    }

                    if (!PermissionHelper.hasUsageStatsPermission(this@ScreenTimeMonitorService)) {
                        BlockOverlayManager.hideHardBlock()
                        delay(3500L)
                        continue
                    }

                    val limits = app.repository.getEnabledAppLimitsOnce()
                    if (limits.isEmpty()) {
                        BlockOverlayManager.hideHardBlock()
                        delay(3000L)
                        continue
                    }

                    val now = System.currentTimeMillis()
                    val cycleStart = TimeUtils.getCurrentCycleStartMillis(
                        settings.resetHour,
                        settings.resetMinute,
                        now
                    )
                    val dayKey = TimeUtils.getDayKey(cycleStart)

                    // Deteksi pergantian hari logis secara otomatis
                    if (lastActiveDayKey.isNotEmpty() && lastActiveDayKey != dayKey) {
                        app.repository.resetAllUsage(dayKey)
                        BlockOverlayManager.hideHardBlock()
                        DailyResetScheduler.scheduleNextReset(app, settings.resetHour, settings.resetMinute)
                    }
                    lastActiveDayKey = dayKey

                    val targetPackages = limits.map { it.packageName }.toSet()
                    val snapshot = UsageStatsHelper.queryUsageSnapshot(
                        context = this@ScreenTimeMonitorService,
                        targetPackages = targetPackages,
                        cycleStartMillis = cycleStart,
                        nowMillis = now
                    )

                    // Sinkronisasi durasi ke Room DB setiap 5 detik agar dashboard selalu akurat tanpa boros I/O
                    if (now - lastDbSyncAt >= 5000L) {
                        for (limit in limits) {
                            val used = snapshot.durationsMillis[limit.packageName] ?: 0L
                            app.repository.updateAppUsage(limit.packageName, used, dayKey)
                        }
                        lastDbSyncAt = now
                    }

                    val fgPkg = snapshot.foregroundPackage
                    val matchedLimit = fgPkg?.let { pkg -> limits.firstOrNull { it.packageName == pkg } }

                    if (matchedLimit != null && matchedLimit.packageName != packageName) {
                        val usedMillis = snapshot.durationsMillis[matchedLimit.packageName] ?: 0L
                        val limitMillis = matchedLimit.dailyLimitMinutes * 60_000L
                        if (usedMillis >= limitMillis) {
                            BlockOverlayManager.showHardBlock(
                                context = this@ScreenTimeMonitorService,
                                packageName = matchedLimit.packageName,
                                appLabel = matchedLimit.appLabel,
                                dailyLimitMinutes = matchedLimit.dailyLimitMinutes,
                                nextResetHour = settings.resetHour,
                                nextResetMinute = settings.resetMinute
                            )
                            if (lastLoggedBlockPkg != matchedLimit.packageName || now - lastLoggedBlockAt > 15_000L) {
                                app.repository.logEvent(
                                    "F1",
                                    matchedLimit.packageName,
                                    "Kuota habis (${matchedLimit.dailyLimitMinutes} mnt) - layar blokir tampil"
                                )
                                lastLoggedBlockPkg = matchedLimit.packageName
                                lastLoggedBlockAt = now
                            }
                        } else if (BlockOverlayManager.currentPackage() == matchedLimit.packageName) {
                            BlockOverlayManager.hideHardBlock()
                        }
                    } else if (fgPkg != null && fgPkg != BlockOverlayManager.currentPackage()) {
                        BlockOverlayManager.hideHardBlock()
                    }
                } catch (_: Exception) {
                    // Jangan biarkan error tunggal mematikan layanan
                }

                delay(1500L)
            }
        }
    }

    companion object {
        const val NOTIFICATION_ID = 1001
        const val ACTION_STOP = "com.focusguard.app.ACTION_STOP_MONITOR"

        @Volatile
        var isRunning: Boolean = false
            private set

        fun start(context: Context) {
            val intent = Intent(context, ScreenTimeMonitorService::class.java)
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, ScreenTimeMonitorService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }
}

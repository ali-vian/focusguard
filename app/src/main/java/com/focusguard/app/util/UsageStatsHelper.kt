package com.focusguard.app.util

import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build

data class InstalledAppInfo(
    val packageName: String,
    val label: String
)

object UsageStatsHelper {

    data class UsageSnapshot(
        val foregroundPackage: String?,
        val durationsMillis: Map<String, Long>
    )

    /**
     * Menghitung durasi foreground akurat dari UsageEvents sejak awal siklus reset,
     * sekaligus mendeteksi paket yang saat ini sedang berada di layar depan.
     */
    fun queryUsageSnapshot(
        context: Context,
        targetPackages: Set<String>,
        cycleStartMillis: Long,
        nowMillis: Long = System.currentTimeMillis()
    ): UsageSnapshot {
        val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val eventStart = cycleStartMillis.coerceAtMost(nowMillis - 60_000L)
        val events = usm.queryEvents(eventStart, nowMillis)
        val event = UsageEvents.Event()

        val activeSince = mutableMapOf<String, Long>()
        val totals = mutableMapOf<String, Long>()
        var lastForegroundPkg: String? = null
        var lastForegroundTime = 0L

        val resumedEventType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            UsageEvents.Event.ACTIVITY_RESUMED
        } else {
            @Suppress("DEPRECATION")
            UsageEvents.Event.MOVE_TO_FOREGROUND
        }

        val pausedEventType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            UsageEvents.Event.ACTIVITY_PAUSED
        } else {
            @Suppress("DEPRECATION")
            UsageEvents.Event.MOVE_TO_BACKGROUND
        }

        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            val pkg = event.packageName ?: continue
            val ts = event.timeStamp

            when (event.eventType) {
                resumedEventType -> {
                    if (ts >= lastForegroundTime) {
                        lastForegroundTime = ts
                        lastForegroundPkg = pkg
                    }
                    if (pkg in targetPackages) {
                        // Catat sesi baru jika belum aktif
                        activeSince.putIfAbsent(pkg, ts.coerceAtLeast(cycleStartMillis))
                    }
                }
                pausedEventType -> {
                    if (pkg in targetPackages) {
                        val start = activeSince.remove(pkg)
                        if (start != null && ts > start) {
                            totals[pkg] = (totals[pkg] ?: 0L) + (ts - start)
                        }
                    }
                }
                else -> {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                        event.eventType == UsageEvents.Event.ACTIVITY_STOPPED &&
                        pkg in targetPackages
                    ) {
                        val start = activeSince.remove(pkg)
                        if (start != null && ts > start) {
                            totals[pkg] = (totals[pkg] ?: 0L) + (ts - start)
                        }
                    }
                }
            }
        }

        // Tambahkan durasi sesi yang masih berlangsung hingga sekarang
        for ((pkg, start) in activeSince) {
            if (pkg == lastForegroundPkg && nowMillis > start) {
                totals[pkg] = (totals[pkg] ?: 0L) + (nowMillis - start)
            }
        }

        return UsageSnapshot(
            foregroundPackage = lastForegroundPkg,
            durationsMillis = totals
        )
    }

    fun getDefaultLauncherPackage(context: Context): String? {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val resolveInfo = context.packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
        return resolveInfo?.activityInfo?.packageName
    }

    fun getLaunchableApps(context: Context): List<InstalledAppInfo> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = pm.queryIntentActivities(intent, 0)
        val ownPkg = context.packageName
        val launcherPkg = getDefaultLauncherPackage(context)

        return resolved
            .mapNotNull { info ->
                val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
                if (pkg == ownPkg || pkg == launcherPkg || pkg == "com.android.settings") {
                    return@mapNotNull null
                }
                val label = info.loadLabel(pm)?.toString()?.takeIf { it.isNotBlank() } ?: pkg
                InstalledAppInfo(packageName = pkg, label = label)
            }
            .distinctBy { it.packageName }
            .sortedBy { it.label.lowercase() }
    }
}

package com.focusguard.app.util

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

object TimeUtils {

    /**
     * Menghitung waktu mulai hari logis berdasarkan jam & menit reset (default 00:00).
     * Contoh: jika reset jam 04:00 dan sekarang pukul 02:30, maka awal hari adalah kemarin 04:00.
     */
    fun getCurrentCycleStartMillis(resetHour: Int, resetMinute: Int, nowMillis: Long = System.currentTimeMillis()): Long {
        val cal = Calendar.getInstance().apply {
            timeInMillis = nowMillis
            set(Calendar.HOUR_OF_DAY, resetHour.coerceIn(0, 23))
            set(Calendar.MINUTE, resetMinute.coerceIn(0, 59))
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (cal.timeInMillis > nowMillis) {
            cal.add(Calendar.DAY_OF_YEAR, -1)
        }
        return cal.timeInMillis
    }

    fun getNextResetMillis(resetHour: Int, resetMinute: Int, nowMillis: Long = System.currentTimeMillis()): Long {
        val cal = Calendar.getInstance().apply {
            timeInMillis = nowMillis
            set(Calendar.HOUR_OF_DAY, resetHour.coerceIn(0, 23))
            set(Calendar.MINUTE, resetMinute.coerceIn(0, 59))
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (cal.timeInMillis <= nowMillis) {
            cal.add(Calendar.DAY_OF_YEAR, 1)
        }
        return cal.timeInMillis
    }

    fun getDayKey(cycleStartMillis: Long): String {
        return SimpleDateFormat("yyyy-MM-dd_HHmm", Locale.US).format(Date(cycleStartMillis))
    }

    fun isWithinActiveWindow(
        startHour: Int,
        startMinute: Int,
        endHour: Int,
        endMinute: Int,
        nowMillis: Long = System.currentTimeMillis()
    ): Boolean {
        val cal = Calendar.getInstance().apply { timeInMillis = nowMillis }
        val currentMinutes = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        val startMinutes = startHour.coerceIn(0, 23) * 60 + startMinute.coerceIn(0, 59)
        val endMinutes = endHour.coerceIn(0, 23) * 60 + endMinute.coerceIn(0, 59)

        return if (startMinutes <= endMinutes) {
            currentMinutes in startMinutes..endMinutes
        } else {
            // Rentang melewati tengah malam, mis. 22:00 - 06:00
            currentMinutes >= startMinutes || currentMinutes <= endMinutes
        }
    }

    fun formatDuration(millis: Long): String {
        val totalSeconds = (millis / 1000L).coerceAtLeast(0L)
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return when {
            hours > 0 -> "${hours}j ${minutes}m"
            minutes > 0 -> "${minutes}m ${seconds}d"
            else -> "${seconds}d"
        }
    }

    fun formatTimeOfDay(hour: Int, minute: Int): String {
        return String.format(Locale.US, "%02d:%02d", hour.coerceIn(0, 23), minute.coerceIn(0, 59))
    }

    fun formatTimestamp(millis: Long): String {
        return SimpleDateFormat("dd/MM HH:mm:ss", Locale.US).format(Date(millis))
    }
}

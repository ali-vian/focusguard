package com.focusguard.app

import com.focusguard.app.util.TimeUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class TimeUtilsTest {

    @Test
    fun cycleStart_beforeResetHour_usesPreviousDay() {
        val now = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 22, 2, 30, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val start = TimeUtils.getCurrentCycleStartMillis(resetHour = 4, resetMinute = 0, nowMillis = now)
        val cal = Calendar.getInstance().apply { timeInMillis = start }

        assertEquals(21, cal.get(Calendar.DAY_OF_MONTH))
        assertEquals(4, cal.get(Calendar.HOUR_OF_DAY))
        assertEquals(0, cal.get(Calendar.MINUTE))
    }

    @Test
    fun cycleStart_afterResetHour_usesSameDay() {
        val now = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 22, 10, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val start = TimeUtils.getCurrentCycleStartMillis(resetHour = 4, resetMinute = 0, nowMillis = now)
        val cal = Calendar.getInstance().apply { timeInMillis = start }

        assertEquals(22, cal.get(Calendar.DAY_OF_MONTH))
        assertEquals(4, cal.get(Calendar.HOUR_OF_DAY))
    }

    @Test
    fun activeWindow_handlesOvernightRange() {
        val lateNight = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 22, 23, 30, 0)
        }.timeInMillis
        val noon = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 22, 12, 0, 0)
        }.timeInMillis

        assertTrue(TimeUtils.isWithinActiveWindow(22, 0, 6, 0, lateNight))
        assertFalse(TimeUtils.isWithinActiveWindow(22, 0, 6, 0, noon))
    }

    @Test
    fun formatDuration_formatsProperly() {
        assertEquals("45d", TimeUtils.formatDuration(45_000L))
        assertEquals("5m 10d", TimeUtils.formatDuration(310_000L))
        assertEquals("1j 2m", TimeUtils.formatDuration(3_720_000L))
    }
}

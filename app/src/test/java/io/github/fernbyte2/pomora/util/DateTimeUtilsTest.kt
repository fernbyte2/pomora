package io.github.fernbyte2.pomora.util

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Calendar

class DateTimeUtilsTest {

    private fun cal(y: Int, m: Int, d: Int): Long =
        Calendar.getInstance().apply {
            clear()
            set(y, m - 1, d, 12, 0, 0)
        }.timeInMillis

    @Test
    fun startOfWeek_returnsMondayMidnight() {
        // 2026-10-28 是周三
        val ts = cal(2026, 10, 28)
        val start = DateTimeUtils.startOfWeek(ts)
        val cal = Calendar.getInstance().apply { timeInMillis = start }
        assertEquals(Calendar.MONDAY, cal.get(Calendar.DAY_OF_WEEK))
        assertEquals(2026, cal.get(Calendar.YEAR))
        assertEquals(10, cal.get(Calendar.MONTH) + 1)
        assertEquals(26, cal.get(Calendar.DAY_OF_MONTH)) // 2026-10-26 是周一
    }

    @Test
    fun startOfWeek_whenMonday_staysSameDay() {
        val ts = cal(2026, 10, 26) // 周一
        val start = DateTimeUtils.startOfWeek(ts)
        val cal = Calendar.getInstance().apply { timeInMillis = start }
        assertEquals(Calendar.MONDAY, cal.get(Calendar.DAY_OF_WEEK))
        assertEquals(26, cal.get(Calendar.DAY_OF_MONTH))
    }

    @Test
    fun startOfMonth_returnsFirstDay() {
        val ts = cal(2026, 10, 28)
        val start = DateTimeUtils.startOfMonth(ts)
        val cal = Calendar.getInstance().apply { timeInMillis = start }
        assertEquals(1, cal.get(Calendar.DAY_OF_MONTH))
        assertEquals(10, cal.get(Calendar.MONTH) + 1)
    }

    @Test
    fun startAndEndOfDay_boundInclusive() {
        val ts = cal(2026, 10, 28)
        val start = DateTimeUtils.startOfDay(ts)
        val end = DateTimeUtils.endOfDay(ts)
        val startCal = Calendar.getInstance().apply { timeInMillis = start }
        val endCal = Calendar.getInstance().apply { timeInMillis = end }
        assertEquals(0, startCal.get(Calendar.HOUR_OF_DAY))
        assertEquals(23, endCal.get(Calendar.HOUR_OF_DAY))
        assertEquals(999, endCal.get(Calendar.MILLISECOND))
    }
}

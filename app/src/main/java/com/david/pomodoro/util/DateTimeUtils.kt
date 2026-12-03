package com.david.pomodoro.util

import java.util.Calendar

object DateTimeUtils {

    fun startOfDay(timestamp: Long): Long {
        val cal = Calendar.getInstance().apply { timeInMillis = timestamp }
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }

    fun endOfDay(timestamp: Long): Long {
        val cal = Calendar.getInstance().apply { timeInMillis = timestamp }
        cal.set(Calendar.HOUR_OF_DAY, 23)
        cal.set(Calendar.MINUTE, 59)
        cal.set(Calendar.SECOND, 59)
        cal.set(Calendar.MILLISECOND, 999)
        return cal.timeInMillis
    }

    /** 本周周一零点。 */
    fun startOfWeek(timestamp: Long): Long {
        val cal = Calendar.getInstance().apply { timeInMillis = startOfDay(timestamp) }
        val dayOfWeek = cal.get(Calendar.DAY_OF_WEEK) // Sunday=1 .. Saturday=7
        val diff = (dayOfWeek - Calendar.MONDAY + 7) % 7
        cal.add(Calendar.DAY_OF_MONTH, -diff)
        return cal.timeInMillis
    }

    /** 本月 1 号零点。 */
    fun startOfMonth(timestamp: Long): Long {
        val cal = Calendar.getInstance().apply { timeInMillis = startOfDay(timestamp) }
        cal.set(Calendar.DAY_OF_MONTH, 1)
        return cal.timeInMillis
    }
}

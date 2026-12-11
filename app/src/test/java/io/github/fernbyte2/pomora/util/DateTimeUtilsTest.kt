package io.github.fernbyte2.pomora.util

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

class DateTimeUtilsTest {

    private fun epochMillis(y: Int, m: Int, d: Int, h: Int = 12, zone: ZoneId = ZoneId.systemDefault()): Long =
        ZonedDateTime.of(y, m, d, h, 0, 0, 0, zone).toInstant().toEpochMilli()

    @Test
    fun startOfWeek_returnsMondayMidnight() {
        val zone = ZoneId.of("Asia/Shanghai")
        // 2026-10-28 是周三
        val ts = epochMillis(2026, 10, 28, zone = zone)
        val start = DateTimeUtils.startOfWeek(ts, zone)
        val zdt = Instant.ofEpochMilli(start).atZone(zone)
        assertEquals(DayOfWeek.MONDAY, zdt.dayOfWeek)
        assertEquals(LocalDate.of(2026, 10, 26), zdt.toLocalDate())
        assertEquals(0, zdt.hour)
        assertEquals(0, zdt.minute)
    }

    @Test
    fun startOfWeek_whenMonday_staysSameDay() {
        val zone = ZoneId.of("Asia/Shanghai")
        val ts = epochMillis(2026, 10, 26, zone = zone) // 周一
        val start = DateTimeUtils.startOfWeek(ts, zone)
        val zdt = Instant.ofEpochMilli(start).atZone(zone)
        assertEquals(DayOfWeek.MONDAY, zdt.dayOfWeek)
        assertEquals(LocalDate.of(2026, 10, 26), zdt.toLocalDate())
    }

    @Test
    fun startOfMonth_returnsFirstDay() {
        val zone = ZoneId.of("Asia/Shanghai")
        val ts = epochMillis(2026, 10, 28, zone = zone)
        val start = DateTimeUtils.startOfMonth(ts, zone)
        val zdt = Instant.ofEpochMilli(start).atZone(zone)
        assertEquals(LocalDate.of(2026, 10, 1), zdt.toLocalDate())
        assertEquals(0, zdt.hour)
    }

    @Test
    fun startAndEndOfDay_boundInclusive() {
        val zone = ZoneId.of("Asia/Shanghai")
        val ts = epochMillis(2026, 10, 28, zone = zone)
        val start = DateTimeUtils.startOfDay(ts, zone)
        val end = DateTimeUtils.endOfDay(ts, zone)
        val next = DateTimeUtils.startOfNextDay(ts, zone)
        assertEquals(next - 1L, end)
        val startZdt = Instant.ofEpochMilli(start).atZone(zone)
        val endZdt = Instant.ofEpochMilli(end).atZone(zone)
        assertEquals(0, startZdt.hour)
        assertEquals(23, endZdt.hour)
        assertEquals(999_000_000, endZdt.nano)
    }

    @Test
    fun dstSpringForward_23HourDay_exactDayBoundariesAndOffsets() {
        // America/New_York: 2026-03-08 02:00 -> 03:00 (23-hour day)
        val ny = ZoneId.of("America/New_York")
        val springDayNoon = epochMillis(2026, 3, 8, h = 12, zone = ny)
        val start = DateTimeUtils.startOfDay(springDayNoon, ny)
        val nextStart = DateTimeUtils.startOfNextDay(springDayNoon, ny)

        assertEquals(23L * 3_600_000L, nextStart - start)
        assertEquals(
            ZonedDateTime.of(2026, 3, 7, 0, 0, 0, 0, ny).toInstant().toEpochMilli(),
            DateTimeUtils.startOfDaysAgo(springDayNoon, 1, ny),
        )
        assertEquals(
            ZonedDateTime.of(2026, 3, 8, 0, 0, 0, 0, ny).toInstant().toEpochMilli(),
            DateTimeUtils.startOfDaysAgo(epochMillis(2026, 3, 9, h = 10, zone = ny), 1, ny),
        )
    }

    @Test
    fun dstFallBack_25HourDay_exactDayBoundariesAndOffsets() {
        // America/New_York: 2026-11-01 02:00 -> 01:00 (25-hour day)
        val ny = ZoneId.of("America/New_York")
        val fallDayNoon = epochMillis(2026, 11, 1, h = 12, zone = ny)
        val start = DateTimeUtils.startOfDay(fallDayNoon, ny)
        val nextStart = DateTimeUtils.startOfNextDay(fallDayNoon, ny)

        assertEquals(25L * 3_600_000L, nextStart - start)
        assertEquals(
            ZonedDateTime.of(2026, 11, 1, 0, 0, 0, 0, ny).toInstant().toEpochMilli(),
            DateTimeUtils.startOfDaysAgo(epochMillis(2026, 11, 2, h = 9, zone = ny), 1, ny),
        )
        assertEquals(
            1L,
            DateTimeUtils.daysBetween(fallDayNoon, LocalDate.of(2026, 11, 2), ny),
        )
    }

    @Test
    fun europeLondonDstTransition_daysBetweenRemainsExact() {
        // Europe/London: 2026-03-29 01:00 -> 02:00 (23-hour day)
        val london = ZoneId.of("Europe/London")
        val dayBefore = epochMillis(2026, 3, 28, h = 23, zone = london)
        val dstDay = epochMillis(2026, 3, 29, h = 23, zone = london)
        val dayAfter = LocalDate.of(2026, 3, 30)

        assertEquals(2L, DateTimeUtils.daysBetween(dayBefore, dayAfter, london))
        assertEquals(1L, DateTimeUtils.daysBetween(dstDay, dayAfter, london))
    }
}

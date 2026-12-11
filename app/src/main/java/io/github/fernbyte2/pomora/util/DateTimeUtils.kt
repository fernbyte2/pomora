package io.github.fernbyte2.pomora.util

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

/**
 * 统计与历史明细统一的日历边界工具（基于 `java.time`，API 26+ 原生支持）。
 *
 * 跨零点归属规则（单一权威定义）：
 * 每条会话按 `startTime` 在本地时区 [zone] 对应的自然日归属，不拆分跨零点时段；
 * 所有日区间查询均采用半开区间 `[startOfDay, startOfNextDay)`，在夏令时（DST）
 * 23 小时或 25 小时切换日下保持零误差。
 */
object DateTimeUtils {

    fun localDate(
        timestamp: Long,
        zone: ZoneId = ZoneId.systemDefault(),
    ): LocalDate = Instant.ofEpochMilli(timestamp).atZone(zone).toLocalDate()

    fun startOfDay(
        timestamp: Long,
        zone: ZoneId = ZoneId.systemDefault(),
    ): Long = localDate(timestamp, zone).atStartOfDay(zone).toInstant().toEpochMilli()

    /** 次日零点（半开区间上界），在 23/25 小时夏令时切换日下严格精确。 */
    fun startOfNextDay(
        timestamp: Long,
        zone: ZoneId = ZoneId.systemDefault(),
    ): Long = localDate(timestamp, zone).plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()

    /** 当天最后一毫秒（等于 `startOfNextDay - 1`）。 */
    fun endOfDay(
        timestamp: Long,
        zone: ZoneId = ZoneId.systemDefault(),
    ): Long = startOfNextDay(timestamp, zone) - 1L

    /** [daysAgo] 天前的自然日零点（`daysAgo == 0` 即今天零点）。 */
    fun startOfDaysAgo(
        now: Long,
        daysAgo: Int,
        zone: ZoneId = ZoneId.systemDefault(),
    ): Long = localDate(now, zone)
        .minusDays(daysAgo.toLong())
        .atStartOfDay(zone)
        .toInstant()
        .toEpochMilli()

    /** 计算 [fromTimestamp] 所属自然日到 [toDate] 相差的自然天数（同一天为 0，昨天为 1）。 */
    fun daysBetween(
        fromTimestamp: Long,
        toDate: LocalDate,
        zone: ZoneId = ZoneId.systemDefault(),
    ): Long = ChronoUnit.DAYS.between(localDate(fromTimestamp, zone), toDate)

    /** 本周周一零点。 */
    fun startOfWeek(
        timestamp: Long,
        zone: ZoneId = ZoneId.systemDefault(),
    ): Long = localDate(timestamp, zone)
        .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        .atStartOfDay(zone)
        .toInstant()
        .toEpochMilli()

    /** 本月 1 号零点。 */
    fun startOfMonth(
        timestamp: Long,
        zone: ZoneId = ZoneId.systemDefault(),
    ): Long = localDate(timestamp, zone)
        .withDayOfMonth(1)
        .atStartOfDay(zone)
        .toInstant()
        .toEpochMilli()
}

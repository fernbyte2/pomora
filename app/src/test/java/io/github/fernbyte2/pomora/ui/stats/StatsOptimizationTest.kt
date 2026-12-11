package io.github.fernbyte2.pomora.ui.stats

import io.github.fernbyte2.pomora.data.model.PomoraSession
import io.github.fernbyte2.pomora.data.model.SessionPhase
import io.github.fernbyte2.pomora.data.model.SessionStatus
import io.github.fernbyte2.pomora.data.repository.DailyMinutes
import io.github.fernbyte2.pomora.data.repository.SessionRepository
import io.github.fernbyte2.pomora.data.repository.StatsOverview
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

class StatsOptimizationTest {

    @Test
    fun bucketDailyMinutes_aggregatesWorkBreakAndTodayCountInSinglePass() {
        val zone = ZoneId.of("Asia/Shanghai")
        val todayDate = LocalDate.of(2026, 10, 28)
        fun at(date: LocalDate, hour: Int): Long =
            ZonedDateTime.of(date.year, date.monthValue, date.dayOfMonth, hour, 0, 0, 0, zone)
                .toInstant()
                .toEpochMilli()

        val sessions = listOf(
            // 今天：2 次专注 (25+30) + 1 次休息 (5) + 1 次取消（应忽略）
            PomoraSession(startTime = at(todayDate, 1), durationMinutes = 25, status = SessionStatus.COMPLETED, phase = SessionPhase.WORK),
            PomoraSession(startTime = at(todayDate, 2), durationMinutes = 30, status = SessionStatus.COMPLETED, phase = SessionPhase.WORK),
            PomoraSession(startTime = at(todayDate, 3), durationMinutes = 5, status = SessionStatus.COMPLETED, phase = SessionPhase.BREAK),
            PomoraSession(startTime = at(todayDate, 4), durationMinutes = 10, status = SessionStatus.CANCELLED, phase = SessionPhase.WORK),
            // 昨天：1 次专注 (40)
            PomoraSession(startTime = at(todayDate.minusDays(1), 10), durationMinutes = 40, status = SessionStatus.COMPLETED, phase = SessionPhase.WORK),
            // 364 天前（窗口第一天）：1 次专注 (15)
            PomoraSession(startTime = at(todayDate.minusDays(364), 9), durationMinutes = 15, status = SessionStatus.COMPLETED, phase = SessionPhase.WORK),
            // 365 天前（窗口之外，应忽略）
            PomoraSession(startTime = at(todayDate.minusDays(365), 9), durationMinutes = 99, status = SessionStatus.COMPLETED, phase = SessionPhase.WORK),
        )

        val result = SessionRepository.bucketDailyMinutes(
            sessions = sessions,
            days = 365,
            todayDate = todayDate,
            zone = zone,
        )

        assertEquals(365, result.dailyMinutes.size)
        assertEquals(2, result.todayWorkCount)
        assertEquals(DailyMinutes(focus = 55, breakMinutes = 5), result.dailyMinutes[364])
        assertEquals(DailyMinutes(focus = 40, breakMinutes = 0), result.dailyMinutes[363])
        assertEquals(DailyMinutes(focus = 15, breakMinutes = 0), result.dailyMinutes[0])
    }

    @Test
    fun bucketDailyMinutes_acrossSpringForwardAndFallBackDst_noBucketDrift() {
        val ny = ZoneId.of("America/New_York")
        fun at(y: Int, m: Int, d: Int, h: Int): Long =
            ZonedDateTime.of(y, m, d, h, 30, 0, 0, ny).toInstant().toEpochMilli()

        // 春季 23 小时切换日（2026-03-08）：观察日为 2026-03-09
        val springResult = SessionRepository.bucketDailyMinutes(
            sessions = listOf(
                PomoraSession(startTime = at(2026, 3, 7, 23), durationMinutes = 25, status = SessionStatus.COMPLETED, phase = SessionPhase.WORK),
                PomoraSession(startTime = at(2026, 3, 8, 10), durationMinutes = 30, status = SessionStatus.COMPLETED, phase = SessionPhase.WORK),
                PomoraSession(startTime = at(2026, 3, 9, 8), durationMinutes = 45, status = SessionStatus.COMPLETED, phase = SessionPhase.WORK),
            ),
            days = 7,
            todayDate = LocalDate.of(2026, 3, 9),
            zone = ny,
        )
        assertEquals(25, springResult.dailyMinutes[4].focus) // 2026-03-07
        assertEquals(30, springResult.dailyMinutes[5].focus) // 2026-03-08 (23h DST day)
        assertEquals(45, springResult.dailyMinutes[6].focus) // 2026-03-09
        assertEquals(1, springResult.todayWorkCount)

        // 秋季 25 小时切换日（2026-11-01）：观察日为 2026-11-02
        val fallResult = SessionRepository.bucketDailyMinutes(
            sessions = listOf(
                PomoraSession(startTime = at(2026, 10, 31, 22), durationMinutes = 20, status = SessionStatus.COMPLETED, phase = SessionPhase.WORK),
                PomoraSession(startTime = at(2026, 11, 1, 23), durationMinutes = 35, status = SessionStatus.COMPLETED, phase = SessionPhase.WORK),
                PomoraSession(startTime = at(2026, 11, 2, 0), durationMinutes = 50, status = SessionStatus.COMPLETED, phase = SessionPhase.WORK),
            ),
            days = 7,
            todayDate = LocalDate.of(2026, 11, 2),
            zone = ny,
        )
        assertEquals(20, fallResult.dailyMinutes[4].focus) // 2026-10-31
        assertEquals(35, fallResult.dailyMinutes[5].focus) // 2026-11-01 (25h DST day)
        assertEquals(50, fallResult.dailyMinutes[6].focus) // 2026-11-02
        assertEquals(1, fallResult.todayWorkCount)
    }

    @Test
    fun initialState_prepopulatesZeroBarsForAllRanges() {
        val state = StatsUiState.initial(dailyGoalMinutes = 200)

        assertEquals(200, state.dailyGoalMinutes)
        assertEquals(7, state.statsOf(StatsRange.Week).focusBars.size)
        assertEquals(30, state.statsOf(StatsRange.Month).focusBars.size)
        assertEquals(53, state.statsOf(StatsRange.Year).focusBars.size)
    }

    @Test
    fun fromOverview_slicesRangesAndCachesDerivedListReferences() {
        val yearDaily = MutableList(365) { DailyMinutes(0, 0) }
        yearDaily[364] = DailyMinutes(focus = 50, breakMinutes = 10) // 今天
        yearDaily[358] = DailyMinutes(focus = 20, breakMinutes = 0)  // 6 天前（近 7 天首日）
        yearDaily[335] = DailyMinutes(focus = 30, breakMinutes = 0)  // 29 天前（近 30 天首日）
        yearDaily[0] = DailyMinutes(focus = 40, breakMinutes = 0)    // 364 天前（近 1 年首日）

        val overview = StatsOverview(
            dayStartMillis = 1_000L,
            todayFocusMinutes = 50,
            todayBreakMinutes = 10,
            todayCount = 2,
            totalFocusMinutes = 500,
            totalCount = 20,
            yearDailyMinutes = yearDaily,
        )

        val state = StatsUiState.fromOverview(overview = overview, dailyGoalMinutes = 100)

        assertEquals(50, state.todayFocusMinutes)
        assertEquals(10, state.todayBreakMinutes)
        assertEquals(0.5f, state.goalProgress, 0.0001f)
        assertEquals(70, state.statsOf(StatsRange.Week).focusMinutes)
        assertEquals(100, state.statsOf(StatsRange.Month).focusMinutes)
        assertEquals(140, state.statsOf(StatsRange.Year).focusMinutes)

        val yearStats = state.statsOf(StatsRange.Year)
        assertEquals(53, yearStats.focusBars.size)
        assertEquals(40, yearStats.focusBars.first())
        assertEquals(70, yearStats.focusBars.last())
        // 派生列表必须缓存同一引用，避免 Compose 重组时破坏强跳过。
        assertSame(yearStats.focusBars, yearStats.focusBars)
    }
}

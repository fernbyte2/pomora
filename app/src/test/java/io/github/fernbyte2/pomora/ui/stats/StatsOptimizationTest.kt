package io.github.fernbyte2.pomora.ui.stats

import io.github.fernbyte2.pomora.data.model.PomoraSession
import io.github.fernbyte2.pomora.data.model.SessionPhase
import io.github.fernbyte2.pomora.data.model.SessionStatus
import io.github.fernbyte2.pomora.data.repository.DailyMinutes
import io.github.fernbyte2.pomora.data.repository.SessionRepository
import io.github.fernbyte2.pomora.data.repository.StatsOverview
import io.github.fernbyte2.pomora.util.DateTimeUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import java.util.Calendar

class StatsOptimizationTest {

    private val dayMillis = 86_400_000L

    @Test
    fun bucketDailyMinutes_aggregatesWorkBreakAndTodayCountInSinglePass() {
        val todayNoon = Calendar.getInstance().apply {
            clear()
            set(2026, Calendar.OCTOBER, 28, 12, 0, 0)
        }.timeInMillis
        val todayStart = DateTimeUtils.startOfDay(todayNoon)

        val sessions = listOf(
            // 今天：2 次专注 (25+30) + 1 次休息 (5) + 1 次取消（应忽略）
            PomoraSession(startTime = todayStart + 3_600_000L, durationMinutes = 25, status = SessionStatus.COMPLETED, phase = SessionPhase.WORK),
            PomoraSession(startTime = todayStart + 7_200_000L, durationMinutes = 30, status = SessionStatus.COMPLETED, phase = SessionPhase.WORK),
            PomoraSession(startTime = todayStart + 8_000_000L, durationMinutes = 5, status = SessionStatus.COMPLETED, phase = SessionPhase.BREAK),
            PomoraSession(startTime = todayStart + 9_000_000L, durationMinutes = 10, status = SessionStatus.CANCELLED, phase = SessionPhase.WORK),
            // 昨天：1 次专注 (40)
            PomoraSession(startTime = todayStart - dayMillis + 3_600_000L, durationMinutes = 40, status = SessionStatus.COMPLETED, phase = SessionPhase.WORK),
            // 364 天前（窗口第一天）：1 次专注 (15)
            PomoraSession(startTime = todayStart - 364 * dayMillis + 3_600_000L, durationMinutes = 15, status = SessionStatus.COMPLETED, phase = SessionPhase.WORK),
            // 365 天前（窗口之外，应忽略）
            PomoraSession(startTime = todayStart - 365 * dayMillis + 3_600_000L, durationMinutes = 99, status = SessionStatus.COMPLETED, phase = SessionPhase.WORK),
        )

        val result = SessionRepository.bucketDailyMinutes(
            sessions = sessions,
            days = 365,
            todayStart = todayStart,
        )

        assertEquals(365, result.dailyMinutes.size)
        assertEquals(2, result.todayWorkCount)
        assertEquals(DailyMinutes(focus = 55, breakMinutes = 5), result.dailyMinutes[364])
        assertEquals(DailyMinutes(focus = 40, breakMinutes = 0), result.dailyMinutes[363])
        assertEquals(DailyMinutes(focus = 15, breakMinutes = 0), result.dailyMinutes[0])
    }

    @Test
    fun initialState_prepopulatesZeroBarsForAllRanges() {
        val state = StatsUiState.initial(dailyGoalMinutes = 200)

        assertEquals(200, state.dailyGoalMinutes)
        assertEquals(7, state.statsOf(StatsRange.Week).focusBars.size)
        assertEquals(30, state.statsOf(StatsRange.Month).focusBars.size)
        assertEquals(53, state.statsOf(StatsRange.Year).focusBars.size)
        assertEquals(7, state.statsOf(StatsRange.Week).barLabels.size)
        assertEquals(30, state.statsOf(StatsRange.Month).barLabels.size)
        assertEquals(53, state.statsOf(StatsRange.Year).barLabels.size)
    }

    @Test
    fun fromOverview_slicesRangesAndCachesDerivedListReferences() {
        val yearDaily = MutableList(365) { DailyMinutes(0, 0) }
        yearDaily[364] = DailyMinutes(focus = 50, breakMinutes = 10) // 今天
        yearDaily[358] = DailyMinutes(focus = 20, breakMinutes = 0)  // 6 天前（本周首日）
        yearDaily[335] = DailyMinutes(focus = 30, breakMinutes = 0)  // 29 天前（本月首日）
        yearDaily[0] = DailyMinutes(focus = 40, breakMinutes = 0)    // 364 天前（今年首日）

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
        assertSame(yearStats.barLabels, yearStats.barLabels)
        assertSame(yearStats.barAxisLabels, yearStats.barAxisLabels)
    }
}

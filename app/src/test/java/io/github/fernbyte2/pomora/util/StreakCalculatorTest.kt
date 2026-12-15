package io.github.fernbyte2.pomora.util

import io.github.fernbyte2.pomora.data.repository.StatsOverview
import io.github.fernbyte2.pomora.ui.stats.StatsUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class StreakCalculatorTest {

    @Test
    fun emptyHistory_returnsAllZeroes() {
        val result = StreakCalculator.calculate(
            dailyFocusByDate = emptyMap(),
            today = LocalDate.of(2026, 12, 11),
            dailyGoalMinutes = 100,
        )
        assertEquals(StreakStats(currentStreak = 0, longestStreak = 0, todayReached = false), result)
    }

    @Test
    fun todayReached_countsConsecutiveDaysIncludingToday() {
        val today = LocalDate.of(2026, 12, 11)
        val result = StreakCalculator.calculate(
            dailyFocusByDate = mapOf(
                today to 120,
                today.minusDays(1) to 100,
                today.minusDays(2) to 150,
                today.minusDays(3) to 50, // 未达标，断档
                today.minusDays(4) to 200,
            ),
            today = today,
            dailyGoalMinutes = 100,
        )
        assertTrue(result.todayReached)
        assertEquals(3, result.currentStreak)
        assertEquals(3, result.longestStreak)
    }

    @Test
    fun todayNotReachedYet_yesterdayReached_preservesCurrentStreak() {
        val today = LocalDate.of(2026, 12, 11)
        val result = StreakCalculator.calculate(
            dailyFocusByDate = mapOf(
                today to 25, // 今天还没达标
                today.minusDays(1) to 100,
                today.minusDays(2) to 125,
                today.minusDays(3) to 100,
            ),
            today = today,
            dailyGoalMinutes = 100,
        )
        assertFalse(result.todayReached)
        assertEquals(3, result.currentStreak)
        assertEquals(3, result.longestStreak)
    }

    @Test
    fun todayAndYesterdayMissed_resetsCurrentStreakButKeepsLongest() {
        val today = LocalDate.of(2026, 12, 11)
        val result = StreakCalculator.calculate(
            dailyFocusByDate = mapOf(
                today.minusDays(2) to 100,
                today.minusDays(3) to 100,
                today.minusDays(4) to 100,
                today.minusDays(5) to 100,
            ),
            today = today,
            dailyGoalMinutes = 100,
        )
        assertFalse(result.todayReached)
        assertEquals(0, result.currentStreak)
        assertEquals(4, result.longestStreak)
    }

    @Test
    fun crossMonthYearAndLeapDay_computedExactly() {
        // 闰年 2024-02-28 -> 2024-02-29 -> 2024-03-01（3 天）
        // 跨年 2025-12-30 -> 2025-12-31 -> 2026-01-01 -> 2026-01-02（4 天）
        val today = LocalDate.of(2026, 1, 2)
        val result = StreakCalculator.calculate(
            dailyFocusByDate = mapOf(
                LocalDate.of(2024, 2, 28) to 60,
                LocalDate.of(2024, 2, 29) to 60,
                LocalDate.of(2024, 3, 1) to 60,
                LocalDate.of(2025, 12, 30) to 60,
                LocalDate.of(2025, 12, 31) to 60,
                LocalDate.of(2026, 1, 1) to 60,
                LocalDate.of(2026, 1, 2) to 60,
            ),
            today = today,
            dailyGoalMinutes = 60,
        )
        assertTrue(result.todayReached)
        assertEquals(4, result.currentStreak)
        assertEquals(4, result.longestStreak)
    }

    @Test
    fun zeroDailyGoal_anyPositiveFocusQualifies() {
        val today = LocalDate.of(2026, 12, 11)
        val result = StreakCalculator.calculate(
            dailyFocusByDate = mapOf(
                today to 1,
                today.minusDays(1) to 25,
                today.minusDays(2) to 0,
                today.minusDays(3) to 50,
            ),
            today = today,
            dailyGoalMinutes = 0,
        )
        assertTrue(result.todayReached)
        assertEquals(2, result.currentStreak)
        assertEquals(2, result.longestStreak)
    }

    @Test
    fun changingDailyGoal_reevaluatesStreakImmediately() {
        val today = LocalDate.of(2026, 12, 11)
        val overview = StatsOverview(
            dayStartMillis = 1_700_000_000_000L,
            todayFocusMinutes = 50,
            todayBreakMinutes = 10,
            todayCount = 2,
            totalFocusMinutes = 150,
            totalCount = 6,
            yearDailyMinutes = emptyList(),
            todayDate = today,
            allTimeDailyFocus = mapOf(
                today to 50,
                today.minusDays(1) to 50,
                today.minusDays(2) to 50,
            ),
        )

        val stateStrict = StatsUiState.fromOverview(overview, dailyGoalMinutes = 100)
        assertEquals(0, stateStrict.streak.currentStreak)

        val stateRelaxed = stateStrict.withDailyGoal(50)
        assertEquals(3, stateRelaxed.streak.currentStreak)
        assertEquals(3, stateRelaxed.streak.longestStreak)
        assertTrue(stateRelaxed.streak.todayReached)
    }
}

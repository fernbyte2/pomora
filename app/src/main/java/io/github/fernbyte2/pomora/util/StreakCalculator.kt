package io.github.fernbyte2.pomora.util

import androidx.compose.runtime.Immutable
import java.time.LocalDate

/**
 * 连续达标打卡统计结果。
 *
 * @property currentStreak 当前连续达标天数（若今日未达标但昨日达标，保持截至昨日的连续数）
 * @property longestStreak 历史最长连续达标天数
 * @property todayReached 今日是否已达标
 */
@Immutable
data class StreakStats(
    val currentStreak: Int = 0,
    val longestStreak: Int = 0,
    val todayReached: Boolean = false,
)

/**
 * 连续目标（Streak）纯 Kotlin 计算器，基于 `java.time.LocalDate` 保证跨月/跨年/闰年精确。
 *
 * 单一事实口径：
 * - `dailyGoalMinutes > 0`：自然日专注总时长 `>= dailyGoalMinutes` 算达标；
 * - `dailyGoalMinutes <= 0`（不设每日目标）：自然日专注总时长 `> 0` 即算打卡；
 * - 若今日未达标但昨日达标，保持截至昨日的连续记录不归零，提示「今日完成后延续」；
 * - 始终按当前 `dailyGoalMinutes` 口径重新评估全部历史日桶。
 */
object StreakCalculator {

    fun calculate(
        dailyFocusByDate: Map<LocalDate, Int>,
        today: LocalDate,
        dailyGoalMinutes: Int,
    ): StreakStats {
        if (dailyFocusByDate.isEmpty()) return StreakStats()

        val qualifiedDates = HashSet<LocalDate>()
        for ((date, minutes) in dailyFocusByDate) {
            if (!date.isAfter(today) && isQualified(minutes, dailyGoalMinutes)) {
                qualifiedDates.add(date)
            }
        }
        if (qualifiedDates.isEmpty()) return StreakStats()

        val todayReached = today in qualifiedDates
        val currentStreak = computeCurrentStreak(qualifiedDates, today, todayReached)
        val longestStreak = computeLongestStreak(qualifiedDates)

        return StreakStats(
            currentStreak = currentStreak,
            longestStreak = longestStreak,
            todayReached = todayReached,
        )
    }

    private fun isQualified(minutes: Int, dailyGoalMinutes: Int): Boolean =
        if (dailyGoalMinutes > 0) minutes >= dailyGoalMinutes else minutes > 0

    private fun computeCurrentStreak(
        qualifiedDates: Set<LocalDate>,
        today: LocalDate,
        todayReached: Boolean,
    ): Int {
        var cursor = when {
            todayReached -> today
            today.minusDays(1) in qualifiedDates -> today.minusDays(1)
            else -> return 0
        }
        var count = 0
        while (cursor in qualifiedDates) {
            count++
            cursor = cursor.minusDays(1)
        }
        return count
    }

    private fun computeLongestStreak(qualifiedDates: Set<LocalDate>): Int {
        val sorted = qualifiedDates.sorted()
        var longest = 0
        var run = 0
        var previous: LocalDate? = null
        for (date in sorted) {
            run = if (previous != null && date == previous.plusDays(1)) run + 1 else 1
            if (run > longest) longest = run
            previous = date
        }
        return longest
    }
}

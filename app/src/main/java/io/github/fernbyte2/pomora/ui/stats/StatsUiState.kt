package io.github.fernbyte2.pomora.ui.stats

import android.content.res.Resources
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalResources
import io.github.fernbyte2.pomora.R
import io.github.fernbyte2.pomora.data.repository.DailyMinutes
import io.github.fernbyte2.pomora.data.repository.StatsOverview

/**
 * 统计页的时间跨度。
 *
 * 照 Tomato 的三档：近 7 天 / 近 30 天 / 近 1 年。
 * [days] 一律按**自然日**算（含今天），不是 Tomato 那种「最近 N 行有数据的日期」——
 * 后者在中断几天之后会把柱状图的横轴悄悄压缩，看起来像「天天都在专注」。
 */
enum class StatsRange(val label: String, val days: Int) {
    Week("近 7 天", 7),
    Month("近 30 天", 30),
    Year("近 1 年", 365);

    /** 详情页顶栏用的短标题资源。 */
    @get:StringRes
    val cardTitleRes: Int
        get() = when (this) {
            Week -> R.string.stats_range_week
            Month -> R.string.stats_range_month
            Year -> R.string.stats_range_year
        }

    /** 详情页顶栏用的短标题。 */
    val cardTitle: String
        get() = when (this) {
            Week -> "本周"
            Month -> "本月"
            Year -> "今年"
        }

    /** 预分配的横轴刻度标签，避免每次重组新建列表。 */
    val axisLabels: List<String>
        get() = when (this) {
            Week -> WeekAxisLabels
            Month -> MonthAxisLabels
            Year -> YearAxisLabels
        }
}

private val WeekAxisLabels = listOf("6 天前", "今天")
private val MonthAxisLabels = listOf("30 天前", "15 天前", "今天")
private val YearAxisLabels = listOf("1 年前", "半年前", "今天")

private val WeekBarLabels = buildDayLabels(7)
private val MonthBarLabels = buildDayLabels(30)
private val YearBarLabels = buildWeekLabels(53)

private fun buildDayLabels(count: Int): List<String> =
    (count - 1 downTo 0).map { daysAgo ->
        when (daysAgo) {
            0 -> "今天"
            1 -> "昨天"
            else -> "$daysAgo 天前"
        }
    }

private fun buildWeekLabels(count: Int): List<String> =
    (count - 1 downTo 0).map { weeksAgo ->
        if (weeksAgo == 0) "本周" else "$weeksAgo 周前"
    }

/** 按当前应用语言生成并缓存横轴刻度标签。 */
@Composable
internal fun StatsRange.localizedAxisLabels(): List<String> {
    val res = LocalResources.current
    return remember(this, res) {
        when (this) {
            StatsRange.Week -> listOf(
                res.getString(R.string.stats_axis_6_days_ago),
                res.getString(R.string.stats_axis_today),
            )
            StatsRange.Month -> listOf(
                res.getString(R.string.stats_axis_30_days_ago),
                res.getString(R.string.stats_axis_15_days_ago),
                res.getString(R.string.stats_axis_today),
            )
            StatsRange.Year -> listOf(
                res.getString(R.string.stats_axis_1_year_ago),
                res.getString(R.string.stats_axis_half_year_ago),
                res.getString(R.string.stats_axis_today),
            )
        }
    }
}

/** 按当前应用语言生成并缓存柱顶气泡标签。 */
@Composable
internal fun RangeStats.localizedBarLabels(): List<String> {
    val res = LocalResources.current
    val count = focusBars.size
    return remember(range, count, res) {
        if (range == StatsRange.Year) {
            buildLocalizedWeekLabels(res, count)
        } else {
            buildLocalizedDayLabels(res, count)
        }
    }
}

private fun buildLocalizedDayLabels(res: Resources, count: Int): List<String> =
    (count - 1 downTo 0).map { daysAgo ->
        when (daysAgo) {
            0 -> res.getString(R.string.stats_axis_today)
            1 -> res.getString(R.string.stats_axis_yesterday)
            else -> res.getString(R.string.stats_axis_days_ago, daysAgo)
        }
    }

private fun buildLocalizedWeekLabels(res: Resources, count: Int): List<String> =
    (count - 1 downTo 0).map { weeksAgo ->
        if (weeksAgo == 0) {
            res.getString(R.string.stats_axis_this_week)
        } else {
            res.getString(R.string.stats_axis_weeks_ago, weeksAgo)
        }
    }

/**
 * 单个跨度内的统计数据。
 *
 * 所有派生字段（总时长、日均、柱状图序列与标签）在构造时一次性算好并缓存，
 * 并标注 `@Immutable`：统计页重组时不再在主线程重复扫描 365 天列表或新建 `List` 引用，
 * Compose 强跳过模式可直接跳过未变化的 `RangeCard` / `BarChart`。
 */
@Immutable
data class RangeStats(
    val range: StatsRange,
    val dailyMinutes: List<DailyMinutes> = emptyList(),
    val hourMinutes: List<Int> = emptyList()
) {
    /** 跨度内专注总时长（分钟）。 */
    val focusMinutes: Int = dailyMinutes.sumOf { it.focus }

    /** 跨度内休息总时长（分钟）。 */
    val breakMinutes: Int = dailyMinutes.sumOf { it.breakMinutes }

    /** 跨度内平均每天专注时长（分钟）。 */
    val averageFocusMinutes: Int =
        if (dailyMinutes.isEmpty()) 0 else focusMinutes / dailyMinutes.size

    /** 最专注的整点（0..23），没有数据时为 null；并列取较早的那个。 */
    val peakHour: Int? = run {
        val max = hourMinutes.maxOrNull() ?: 0
        if (max <= 0) null else hourMinutes.indexOf(max).takeIf { it >= 0 }
    }

    /** 休息占比 0..1；专注与休息都为零时为 0。 */
    val breakShare: Float = run {
        val total = focusMinutes + breakMinutes
        if (total <= 0) 0f else breakMinutes.toFloat() / total
    }

    /** 是否有任何数据，用来判断要不要显示空态文案。 */
    val hasData: Boolean = focusMinutes > 0 || breakMinutes > 0

    /**
     * 画柱用的数据：近 1 年按周合并（365 根柱子在手机宽度下会糊成一片），
     * 其余两档逐日。
     */
    val focusBars: List<Int> = when (range) {
        StatsRange.Year -> weekly(dailyMinutes)
        else -> dailyMinutes.map { it.focus }
    }

    /** 横轴的两三个刻度标签，等差数列铺在柱状图下方。 */
    val barAxisLabels: List<String> = range.axisLabels

    /**
     * 每根柱子点开时气泡上显示的标题，与 [focusBars] 等长。
     *
     * 常见长度（7 / 30 / 53）直接复用静态列表，零分配；异常长度按需生成并缓存。
     */
    val barLabels: List<String> = when {
        range == StatsRange.Week && focusBars.size == 7 -> WeekBarLabels
        range == StatsRange.Month && focusBars.size == 30 -> MonthBarLabels
        range == StatsRange.Year && focusBars.size == 53 -> YearBarLabels
        range == StatsRange.Year -> buildWeekLabels(focusBars.size)
        else -> buildDayLabels(focusBars.size)
    }

    companion object {
        private val ZeroDay = DailyMinutes(focus = 0, breakMinutes = 0)

        /** 预置的全零占位数据，保证首帧预组合就能把柱状图与卡片高度一次排齐。 */
        val EmptyRanges: Map<StatsRange, RangeStats> = StatsRange.entries.associateWith { range ->
            RangeStats(
                range = range,
                dailyMinutes = List(range.days) { ZeroDay },
            )
        }

        private fun weekly(daily: List<DailyMinutes>): List<Int> {
            if (daily.isEmpty()) return emptyList()
            // 从最近一天往回按 7 天切，切完再翻回来：这样最右边那块总是完整的今天，
            // 而不是把余数丢在最近的一周里。
            val bucketCount = (daily.size + 6) / 7
            val result = IntArray(bucketCount)
            var outIndex = bucketCount - 1
            var i = daily.size - 1
            while (i >= 0) {
                var sum = 0
                val start = (i - 6).coerceAtLeast(0)
                for (j in start..i) {
                    sum += daily[j].focus
                }
                result[outIndex--] = sum
                i -= 7
            }
            return result.asList()
        }
    }
}

/**
 * 统计页状态。
 *
 * 三档数据由一次 365 天查询切片生成：卡片上要显示每档的「总时长 + 迷你柱状图」，
 * 启动预组合阶段即以零值占位，数据到达后原地更新数值而不触发布局结构跳变。
 */
@Immutable
data class StatsUiState(
    val todayFocusMinutes: Int = 0,
    val todayBreakMinutes: Int = 0,
    val todayCount: Int = 0,
    val ranges: Map<StatsRange, RangeStats> = RangeStats.EmptyRanges,
    val dailyGoalMinutes: Int = 0,
    val totalFocusMinutes: Int = 0,
    val totalCount: Int = 0
) {
    fun statsOf(range: StatsRange): RangeStats =
        ranges[range] ?: RangeStats.EmptyRanges.getValue(range)

    /** 今日目标完成度 0..1；没设目标时为 0。 */
    val goalProgress: Float = if (dailyGoalMinutes <= 0) {
        0f
    } else {
        (todayFocusMinutes.toFloat() / dailyGoalMinutes.toFloat()).coerceIn(0f, 1f)
    }

    companion object {
        fun initial(dailyGoalMinutes: Int): StatsUiState =
            StatsUiState(dailyGoalMinutes = dailyGoalMinutes)

        fun fromOverview(
            overview: StatsOverview,
            dailyGoalMinutes: Int,
        ): StatsUiState {
            val year = overview.yearDailyMinutes
            val ranges = mapOf(
                StatsRange.Week to RangeStats(
                    range = StatsRange.Week,
                    dailyMinutes = year.takeLast(StatsRange.Week.days),
                ),
                StatsRange.Month to RangeStats(
                    range = StatsRange.Month,
                    dailyMinutes = year.takeLast(StatsRange.Month.days),
                ),
                StatsRange.Year to RangeStats(
                    range = StatsRange.Year,
                    dailyMinutes = year,
                ),
            )
            return StatsUiState(
                todayFocusMinutes = overview.todayFocusMinutes,
                todayBreakMinutes = overview.todayBreakMinutes,
                todayCount = overview.todayCount,
                ranges = ranges,
                dailyGoalMinutes = dailyGoalMinutes,
                totalFocusMinutes = overview.totalFocusMinutes,
                totalCount = overview.totalCount,
            )
        }
    }
}

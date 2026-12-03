package com.david.pomodoro.ui.stats

import com.david.pomodoro.data.repository.DailyMinutes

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

    /** 详情页顶栏用的短标题。 */
    val cardTitle: String
        get() = when (this) {
            Week -> "本周"
            Month -> "本月"
            Year -> "今年"
        }
}

/**
 * 单个跨度内的统计数据。
 *
 * 主页面三张卡片与三个详情页都只读这一个结构，
 * 免得到处重复「总时长 / 日均 / 高峰时段」这几段算法。
 */
data class RangeStats(
    val range: StatsRange,
    val dailyMinutes: List<DailyMinutes> = emptyList(),
    val hourMinutes: List<Int> = emptyList()
) {
    /** 跨度内专注总时长（分钟）。 */
    val focusMinutes: Int get() = dailyMinutes.sumOf { it.focus }

    /** 跨度内休息总时长（分钟）。 */
    val breakMinutes: Int get() = dailyMinutes.sumOf { it.breakMinutes }

    /** 跨度内平均每天专注时长（分钟）。 */
    val averageFocusMinutes: Int
        get() = if (dailyMinutes.isEmpty()) 0 else focusMinutes / dailyMinutes.size

    /** 最专注的整点（0..23），没有数据时为 null；并列取较早的那个。 */
    val peakHour: Int?
        get() {
            val max = hourMinutes.maxOrNull() ?: 0
            if (max <= 0) return null
            return hourMinutes.indexOf(max).takeIf { it >= 0 }
        }

    /** 休息占比 0..1；专注与休息都为零时为 0。 */
    val breakShare: Float
        get() {
            val total = focusMinutes + breakMinutes
            return if (total <= 0) 0f else breakMinutes.toFloat() / total
        }

    /** 是否有任何数据，用来判断要不要显示空态文案。 */
    val hasData: Boolean get() = focusMinutes > 0 || breakMinutes > 0

    /**
     * 画柱用的数据：近 1 年按周合并（365 根柱子在手机宽度下会糊成一片），
     * 其余两档逐日。
     */
    val focusBars: List<Int>
        get() = when (range) {
            StatsRange.Year -> weekly(dailyMinutes.map { it.focus })
            else -> dailyMinutes.map { it.focus }
        }

    /** 横轴的两三个刻度标签，等差数列铺在柱状图下方。 */
    val barAxisLabels: List<String>
        get() = when (range) {
            StatsRange.Week -> listOf("6 天前", "今天")
            StatsRange.Month -> listOf("30 天前", "15 天前", "今天")
            StatsRange.Year -> listOf("1 年前", "半年前", "今天")
        }

    /**
     * 每根柱子点开时气泡上显示的标题，与 [focusBars] 等长。
     *
     * 用「今天 / 昨天 / N 天前」而不是具体日期：柱状图本身不标日期，
     * 点开时给相对时间最省心，也不会因为月份缩写占宽而把气泡撑得很长。
     * 近 1 年那档的柱子是按周合并的，所以换成「本周 / N 周前」。
     */
    val barLabels: List<String>
        get() = when (range) {
            StatsRange.Year -> focusBars.indices.reversed().map { weeksAgo ->
                if (weeksAgo == 0) "本周" else "$weeksAgo 周前"
            }
            else -> focusBars.indices.reversed().map { daysAgo ->
                when (daysAgo) {
                    0 -> "今天"
                    1 -> "昨天"
                    else -> "$daysAgo 天前"
                }
            }
        }

    private fun weekly(daily: List<Int>): List<Int> {
        if (daily.isEmpty()) return emptyList()
        // 从最近一天往回按 7 天切，切完再翻回来：这样最右边那块总是完整的今天，
        // 而不是把余数丢在最近的一周里。
        val chunks = daily.asReversed().chunked(7).map { it.sum() }
        return chunks.asReversed()
    }
}

/**
 * 统计页状态。
 *
 * 三档数据一次全部加载：卡片上要显示每档的「总时长 + 迷你柱状图」，
 * 切档时再查会让卡片闪一下空白。
 */
data class StatsUiState(
    val todayFocusMinutes: Int = 0,
    val todayBreakMinutes: Int = 0,
    val todayCount: Int = 0,
    val ranges: Map<StatsRange, RangeStats> = emptyMap(),
    val dailyGoalMinutes: Int = 0,
    val totalFocusMinutes: Int = 0,
    val totalCount: Int = 0
) {
    fun statsOf(range: StatsRange): RangeStats = ranges[range] ?: RangeStats(range)

    /** 今日目标完成度 0..1；没设目标时为 0。 */
    val goalProgress: Float
        get() = if (dailyGoalMinutes <= 0) {
            0f
        } else {
            (todayFocusMinutes.toFloat() / dailyGoalMinutes.toFloat()).coerceIn(0f, 1f)
        }
}

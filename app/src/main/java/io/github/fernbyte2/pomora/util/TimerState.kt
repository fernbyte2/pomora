package io.github.fernbyte2.pomora.util

import androidx.annotation.StringRes
import io.github.fernbyte2.pomora.R

/** 番茄钟的阶段。 */
enum class TimerPhase(val label: String, @StringRes val labelRes: Int) {
    WORK("专注", R.string.phase_work),
    SHORT_BREAK("短休", R.string.phase_short_break),
    LONG_BREAK("长休", R.string.phase_long_break)
}

/** 计时状态机状态。 */
enum class TimerStatus {
    IDLE,
    RUNNING,
    PAUSED,
    COMPLETED
}

/** 计时配置。阶段 3 用默认值，阶段 6 由设置页持久化后覆盖。 */
data class TimerConfig(
    val workMillis: Long = 25 * 60_000L,
    val shortBreakMillis: Long = 5 * 60_000L,
    val longBreakMillis: Long = 15 * 60_000L,
    val longBreakInterval: Int = 4
) {
    fun durationOf(phase: TimerPhase): Long = when (phase) {
        TimerPhase.WORK -> workMillis
        TimerPhase.SHORT_BREAK -> shortBreakMillis
        TimerPhase.LONG_BREAK -> longBreakMillis
    }

    companion object {
        /**
         * 调试用极速配置：工作 5 秒、短休 65 秒、长休 70 秒、2 轮长休。
         *
         * 休息段特意留到 1 分钟以上：`TimerSessionWriter.MIN_BREAK_RECORD_MILLIS`
         * 会把不足 1 分钟的休息过滤掉，休息若只配 3 秒，这个调试开关就永远
         * 验证不到「休息落库」这条路径 —— 而它存在的意义正是验证数据写入。
         */
        val DebugFast = TimerConfig(
            workMillis = 5_000L,
            shortBreakMillis = 65_000L,
            longBreakMillis = 70_000L,
            longBreakInterval = 2
        )
    }
}

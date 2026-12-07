package io.github.fernbyte2.pomora.timer

import android.content.res.Resources
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalResources
import io.github.fernbyte2.pomora.R
import io.github.fernbyte2.pomora.util.TimerPhase
import io.github.fernbyte2.pomora.util.TimerStatus
import io.github.fernbyte2.pomora.util.formatMillisAsMinutesText
import kotlin.math.ceil

/**
 * 计时页 UI 状态。
 *
 * 阶段 11 起多带三样东西，都是从 Tomato 那边借来的「可预期性」：
 * [upcomingPhase] 与 [upcomingMillis] 用来预告下一段，
 * [roundPhases] 是整轮时间线，横屏右侧栏与「本轮」卡片都用它。
 *
 * 本轮改动加了两样：
 * - [alarmRinging]：阶段走完后闹钟还在响、下一阶段停在起点等用户按停。
 * - [roundElapsedMillis]/[roundTotalMillis]：整轮进度，通知栏默认展示整个工作时段。
 */
data class TimerUiState(
    val phase: TimerPhase = TimerPhase.WORK,
    val status: TimerStatus = TimerStatus.IDLE,
    val remainingMillis: Long = 0L,
    val totalMillis: Long = 0L,
    val completedWorkSessions: Int = 0,
    val longBreakInterval: Int = 4,
    val taskTitle: String? = null,
    val upcomingPhase: TimerPhase = TimerPhase.SHORT_BREAK,
    val upcomingMillis: Long = 5 * 60_000L,
    val roundPhases: List<TimerPhase> = emptyList(),
    val currentPhaseIndex: Int = 0,
    val roundElapsedMillis: Long = 0L,
    val roundTotalMillis: Long = 0L,
    val alarmRinging: Boolean = false,
    /** 刚自然结束、正在响铃等待按停的阶段（与已推进的下一阶段 [phase] 区分）。 */
    val completedPhase: TimerPhase? = null,
) {
    val progress: Float
        get() = if (totalMillis <= 0L) {
            0f
        } else {
            (1f - remainingMillis.toFloat() / totalMillis.toFloat()).coerceIn(0f, 1f)
        }

    /** 整轮进度 0..1；通知栏「完整进度」模式用它。 */
    val roundProgress: Float
        get() = if (roundTotalMillis <= 0L) {
            0f
        } else {
            (roundElapsedMillis.toFloat() / roundTotalMillis.toFloat()).coerceIn(0f, 1f)
        }

    val timeText: String
        get() {
            val seconds = ceil(remainingMillis / 1000.0).toLong().coerceAtLeast(0L)
            return "%02d:%02d".format(seconds / 60, seconds % 60)
        }

    fun roundText(resources: Resources): String {
        val interval = longBreakInterval.coerceAtLeast(1)
        val round = completedWorkSessions % interval + 1
        return when (phase) {
            TimerPhase.WORK -> resources.getString(R.string.timer_round_work, round, interval)
            TimerPhase.SHORT_BREAK, TimerPhase.LONG_BREAK ->
                resources.getQuantityString(
                    R.plurals.timer_round_break,
                    completedWorkSessions,
                    completedWorkSessions,
                )
        }
    }

    @Composable
    fun roundText(): String = roundText(LocalResources.current)

    /** 「即将开始」一行：阶段名 + 时长，如「短休 · 5 分钟」/「Short Break · 5 min」。 */
    fun upcomingText(resources: Resources): String = resources.getString(
        R.string.timer_upcoming,
        resources.getString(upcomingPhase.labelRes),
        formatMillisAsMinutesText(resources, upcomingMillis),
    )

    @Composable
    fun upcomingText(): String = upcomingText(LocalResources.current)
}

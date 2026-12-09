package io.github.fernbyte2.pomora.timer

import io.github.fernbyte2.pomora.util.TimerConfig
import io.github.fernbyte2.pomora.util.TimerPhase
import io.github.fernbyte2.pomora.util.TimerStatus
import kotlinx.serialization.Serializable

/**
 * 进行中计时的持久化快照。
 *
 * 单独存一份、不混进用户设置，也不写进 JSON 备份文件：
 * - 它描述的是「此刻这台设备上的一个计时实例」，换机恢复没有意义；
 * - 设置项（`AppSettings`）的键值结构比这里简单，混在一起反而会互相牵连。
 *
 * 字段全部用基础类型与已有枚举，配合 `ignoreUnknownKeys = true` 保证版本向前兼容。
 */
@Serializable
data class ActiveTimerSnapshot(
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val phase: TimerPhase,
    val status: TimerStatus,
    /** 剩余毫秒；RUNNING 态下它只是写入瞬间的值，恢复以 [elapsedDeadline] / [wallDeadline] 为准。 */
    val remainingMillis: Long,
    val workMillis: Long,
    val shortBreakMillis: Long,
    val longBreakMillis: Long,
    val longBreakInterval: Int,
    val completedWorkSessions: Int,
    val taskId: Long? = null,
    val taskTitle: String? = null,
    /** 当前阶段的开始墙钟时刻，落库时作为 `start_time`。 */
    val phaseStartedAtWall: Long,
    /** 当前阶段实例的全局唯一 ID，兼作 Room `sessions.completion_key` 的幂等键。 */
    val phaseInstanceId: String,
    /** RUNNING 态下的单调时钟截止时刻（同一次开机内精确有效）。 */
    val elapsedDeadline: Long? = null,
    /** RUNNING 态下的墙钟截止时刻（跨重启的兜底基准）。 */
    val wallDeadline: Long? = null,
    /** 写入快照时的设备 BOOT_COUNT；恢复时用它判断是否经历过重启。 */
    val bootCount: Int = -1,
    /** 是否处于「阶段已走完、等待按停闹钟」状态。 */
    val alarmRinging: Boolean = false,
    /** 刚结束、等待按停的阶段；响铃期间通知栏标题要用它。 */
    val completedPhase: TimerPhase? = null,
    /** 写入快照时的墙钟时刻；恢复时用它判断这次提醒已经过期多久。 */
    val savedAtWall: Long,
) {
    /** 还原成状态机可用的配置快照；越界值一律钳到合理区间，防止脏快照把计时器搞坏。 */
    fun toTimerConfig(): TimerConfig = TimerConfig(
        workMillis = workMillis.coerceAtLeast(1_000L),
        shortBreakMillis = shortBreakMillis.coerceAtLeast(1_000L),
        longBreakMillis = longBreakMillis.coerceAtLeast(1_000L),
        longBreakInterval = longBreakInterval.coerceIn(1, 12),
    )

    /** 当前阶段在快照配置里的应有总时长。 */
    fun phaseDurationMillis(): Long = toTimerConfig().durationOf(phase)

    companion object {
        const val CURRENT_SCHEMA_VERSION = 1
    }
}

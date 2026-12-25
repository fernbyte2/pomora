package io.github.fernbyte2.pomora.data.model

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import io.github.fernbyte2.pomora.settings.AppSettings
import io.github.fernbyte2.pomora.util.TimerConfig
import kotlinx.serialization.Serializable

/**
 * 计时方案预设（Room v5 `timer_plans` 表）。
 *
 * 方案仅承载 4 个时长/间隔参数，响铃、振动、自动开始与勿扰保持在全局设置中，
 * 避免每建一套方案都要重复配置十几个开关。
 */
@Entity(tableName = "timer_plans")
@Serializable
data class TimerPlan(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    @ColumnInfo(name = "name")
    val name: String,
    @ColumnInfo(name = "work_minutes")
    val workMinutes: Int = AppSettings.DEFAULT_WORK_MINUTES,
    @ColumnInfo(name = "short_break_minutes")
    val shortBreakMinutes: Int = AppSettings.DEFAULT_SHORT_BREAK_MINUTES,
    @ColumnInfo(name = "long_break_minutes")
    val longBreakMinutes: Int = AppSettings.DEFAULT_LONG_BREAK_MINUTES,
    @ColumnInfo(name = "long_break_interval")
    val longBreakInterval: Int = AppSettings.DEFAULT_LONG_BREAK_INTERVAL,
    @ColumnInfo(name = "created_at")
    val createdAt: Long = System.currentTimeMillis(),
) {
    /** 转换为状态机可用的 [TimerConfig]，数值按合法上下限钳位。 */
    fun toTimerConfig(): TimerConfig = TimerConfig(
        workMillis = AppSettings.clampWorkMinutes(workMinutes) * 60_000L,
        shortBreakMillis = AppSettings.clampShortBreakMinutes(shortBreakMinutes) * 60_000L,
        longBreakMillis = AppSettings.clampLongBreakMinutes(longBreakMinutes) * 60_000L,
        longBreakInterval = AppSettings.clampLongBreakInterval(longBreakInterval),
    )

    /** 归一化名称与时长边界，用于持久化与备份恢复防注入。 */
    fun sanitized(fallbackName: String = ""): TimerPlan = copy(
        name = name.trim().ifEmpty { fallbackName },
        workMinutes = AppSettings.clampWorkMinutes(workMinutes),
        shortBreakMinutes = AppSettings.clampShortBreakMinutes(shortBreakMinutes),
        longBreakMinutes = AppSettings.clampLongBreakMinutes(longBreakMinutes),
        longBreakInterval = AppSettings.clampLongBreakInterval(longBreakInterval),
    )
}

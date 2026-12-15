package io.github.fernbyte2.pomora.data.model

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

/**
 * 任务。
 *
 * v1.4.0（Room v4）新增 [targetPomodoros] 与 [isArchived]，均提供默认值以保持
 * Backup schema v1 / v2 反序列化向下兼容。
 */
@Entity(tableName = "tasks")
@Serializable
data class Task(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val title: String = "",
    val description: String = "",
    @ColumnInfo(name = "created_at")
    val createdAt: Long = System.currentTimeMillis(),
    @ColumnInfo(name = "completed_pomodoros")
    val completedPomodoros: Int = 0,
    @ColumnInfo(name = "is_active")
    val isActive: Boolean = true,
    /** 目标番茄数（0 表示不设目标，范围 0..99）。 */
    @ColumnInfo(name = "target_pomodoros", defaultValue = "0")
    val targetPomodoros: Int = 0,
    /** 是否已归档（归档任务从主列表折叠隐藏，但完整保留历史会话与备份导出）。 */
    @ColumnInfo(name = "is_archived", defaultValue = "0")
    val isArchived: Boolean = false,
)

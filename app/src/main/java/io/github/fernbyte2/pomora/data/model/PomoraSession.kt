package io.github.fernbyte2.pomora.data.model

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

/**
 * 一次番茄钟会话记录。
 *
 * 字段与计划文档保持一致：id / task_id / start_time / duration_minutes / status / completed_at。
 * 任务被删除时通过 SET_NULL 保留历史记录。
 *
 * 阶段 11 起多一个 [phase]：休息阶段也落库，统计页才算得出「专注时长 / 休息时长」。
 * 旧数据默认 WORK（migration 1→2 用 DEFAULT 'WORK' 补齐）。
 */
@Entity(
    tableName = "sessions",
    foreignKeys = [
        ForeignKey(
            entity = Task::class,
            parentColumns = ["id"],
            childColumns = ["task_id"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [Index("task_id")]
)
@Serializable
data class PomoraSession(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    @ColumnInfo(name = "task_id")
    val taskId: Long? = null,
    @ColumnInfo(name = "start_time")
    val startTime: Long = System.currentTimeMillis(),
    @ColumnInfo(name = "duration_minutes")
    val durationMinutes: Int = 25,
    @ColumnInfo(name = "status")
    val status: SessionStatus = SessionStatus.COMPLETED,
    @ColumnInfo(name = "completed_at")
    val completedAt: Long? = null,
    @ColumnInfo(name = "phase", defaultValue = "WORK")
    val phase: SessionPhase = SessionPhase.WORK
)

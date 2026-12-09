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
    indices = [
        Index("task_id"),
        // 幂等键：同一个阶段实例（phaseInstanceId）最多落一条记录，同时让
        // COMPLETED 与 CANCELLED 天然互斥。历史记录为 null，而 SQLite 的唯一索引
        // 允许多个 NULL 并存，所以老数据不会被卡住。
        Index(value = ["completion_key"], unique = true),
        // 统计页按「状态 + 时间区间」聚合最频繁，走这个联合索引就不必回表扫描。
        Index(value = ["status", "start_time"]),
    ]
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
    val phase: SessionPhase = SessionPhase.WORK,
    /**
     * 幂等去重键，取值是产生这条记录的阶段实例 ID（`ActiveTimerSnapshot.phaseInstanceId`）。
     *
     * 默认 null 是有意的：v1 的历史记录与旧备份文件都没有这个字段，
     * 导入时必须能无损落回数据库。
     */
    @ColumnInfo(name = "completion_key")
    val completionKey: String? = null
)

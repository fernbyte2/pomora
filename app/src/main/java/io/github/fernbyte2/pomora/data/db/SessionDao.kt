package io.github.fernbyte2.pomora.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import io.github.fernbyte2.pomora.data.model.PomoraSession
import io.github.fernbyte2.pomora.data.model.SessionPhase
import io.github.fernbyte2.pomora.data.model.SessionStatus
import kotlinx.coroutines.flow.Flow

@Dao
interface SessionDao {

    @Insert
    suspend fun insert(session: PomoraSession): Long

    /**
     * 幂等插入：命中 `completion_key` 唯一索引时忽略并返回 -1。
     *
     * 到点结算有三条可能先到的路径（前台协程 tick、AlarmManager 广播、重启后的恢复结算），
     * 它们都会尝试写同一条记录；靠数据库的唯一索引互斥，比在内存里加锁可靠得多
     * —— 进程被杀时锁也没了，而索引还在。
     */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(session: PomoraSession): Long

    @Query("SELECT * FROM sessions ORDER BY start_time DESC")
    suspend fun getAll(): List<PomoraSession>

    @Query("SELECT * FROM sessions ORDER BY start_time DESC")
    fun observeAll(): Flow<List<PomoraSession>>

    /** 按开始时间倒序联表查询最近 [limit] 条会话及关联任务标题，供「专注记录明细页」展示。 */
    @Query(
        "SELECT s.id, s.task_id AS taskId, t.title AS taskTitle, " +
            "s.start_time AS startTime, s.duration_minutes AS durationMinutes, " +
            "s.status, s.phase " +
            "FROM sessions s LEFT JOIN tasks t ON s.task_id = t.id " +
            "ORDER BY s.start_time DESC LIMIT :limit"
    )
    fun observeRecentWithTask(limit: Int = 200): Flow<List<SessionWithTask>>

    /** [from, to) 区间内的会话，按开始时间倒序。 */
    @Query("SELECT * FROM sessions WHERE start_time >= :from AND start_time < :to ORDER BY start_time DESC")
    suspend fun getByDateRange(from: Long, to: Long): List<PomoraSession>

    /**
     * [from, to) 区间内指定状态的会话（不排序，专供日桶聚合一次扫描使用）。
     *
     * 省去 SQLite 在无索引 `start_time` 上的临时排序，同时过滤掉 CANCELLED 行减少反序列化。
     */
    @Query("SELECT * FROM sessions WHERE status = :status AND start_time >= :from AND start_time < :to")
    suspend fun getByStatusAndDateRange(
        status: SessionStatus,
        from: Long,
        to: Long
    ): List<PomoraSession>

    /**
     * [from, to) 区间内某阶段的会话数。
     *
     * 阶段 11 起休息也会落库，所以「几个番茄」必须带 phase 过滤，
     * 否则一次专注 + 一次休息会被数成 2 个番茄。
     */
    @Query(
        "SELECT COUNT(*) FROM sessions " +
            "WHERE status = :status AND phase = :phase " +
            "AND start_time >= :startOfDay AND start_time < :endOfDay"
    )
    suspend fun getTodayCount(
        status: SessionStatus,
        phase: SessionPhase,
        startOfDay: Long,
        endOfDay: Long
    ): Int

    @Query("DELETE FROM sessions WHERE id = :id")
    suspend fun deleteById(id: Long): Int

    /** [from, to) 区间内某阶段 COMPLETED 会话数（用于今日/本周/本月统计）。 */
    @Query(
        "SELECT COUNT(*) FROM sessions " +
            "WHERE status = :status AND phase = :phase " +
            "AND start_time >= :from AND start_time < :to"
    )
    suspend fun countInRange(
        status: SessionStatus,
        phase: SessionPhase,
        from: Long,
        to: Long
    ): Int

    /**
     * [from, to) 区间内某阶段的总时长（分钟）。
     *
     * 用 SUM 而不是把行捞回来再累加：一次统计要算今日/本周/本月/累计四组，
     * 每组再分专注与休息，交给 SQLite 聚合比在 Kotlin 里遍历快得多。
     */
    @Query(
        "SELECT COALESCE(SUM(duration_minutes), 0) FROM sessions " +
            "WHERE status = :status AND phase = :phase AND start_time >= :from AND start_time < :to"
    )
    suspend fun sumMinutes(
        status: SessionStatus,
        phase: SessionPhase,
        from: Long,
        to: Long
    ): Int

    /** 全部历史某阶段的总时长（分钟），用于「累计」卡片。 */
    @Query(
        "SELECT COALESCE(SUM(duration_minutes), 0) FROM sessions " +
            "WHERE status = :status AND phase = :phase"
    )
    suspend fun sumMinutesAll(status: SessionStatus, phase: SessionPhase): Int

    /** 全部历史某阶段 COMPLETED 会话数。 */
    @Query("SELECT COUNT(*) FROM sessions WHERE status = :status AND phase = :phase")
    suspend fun countAll(status: SessionStatus, phase: SessionPhase): Int

    /** 一次扫描同时拿到全部历史某阶段的总时长与次数，避免累计卡片扫两遍表。 */
    @Query(
        "SELECT COALESCE(SUM(duration_minutes), 0) AS totalMinutes, COUNT(*) AS totalCount " +
            "FROM sessions WHERE status = :status AND phase = :phase"
    )
    suspend fun getTotalsAll(status: SessionStatus, phase: SessionPhase): SessionTotals

    /**
     * [from, to) 区间内专注时长按「本地整点」分桶，只返回有时长的桶。
     *
     * 用 SQLite 的 `localtime` 修饰符而不是在 Kotlin 里换算：
     * 跨时区、夏令时都由系统库处理，且聚合在 SQL 侧完成。
     */
    @Query(
        "SELECT CAST(strftime('%H', start_time / 1000, 'unixepoch', 'localtime') AS INTEGER) AS hour, " +
            "SUM(duration_minutes) AS minutes FROM sessions " +
            "WHERE status = :status AND phase = :phase AND start_time >= :from AND start_time < :to " +
            "GROUP BY hour ORDER BY hour"
    )
    suspend fun focusMinutesByHour(
        status: SessionStatus,
        phase: SessionPhase,
        from: Long,
        to: Long
    ): List<HourBucket>

    @Query(
        "SELECT s.task_id AS taskId, t.title AS taskTitle, " +
            "COALESCE(t.is_archived, 0) AS isArchived, " +
            "COALESCE(SUM(s.duration_minutes), 0) AS totalMinutes, " +
            "COUNT(*) AS completedCount " +
            "FROM sessions s LEFT JOIN tasks t ON s.task_id = t.id " +
            "WHERE s.status = :status AND s.phase = :phase " +
            "AND s.start_time >= :from AND s.start_time < :to " +
            "GROUP BY s.task_id " +
            "ORDER BY totalMinutes DESC"
    )
    suspend fun focusByTaskInRange(
        status: SessionStatus,
        phase: SessionPhase,
        from: Long,
        to: Long,
    ): List<TaskFocusAggregate>

    @Query(
        "SELECT s.task_id AS taskId, t.title AS taskTitle, " +
            "COALESCE(t.is_archived, 0) AS isArchived, " +
            "COALESCE(SUM(s.duration_minutes), 0) AS totalMinutes, " +
            "COUNT(*) AS completedCount " +
            "FROM sessions s LEFT JOIN tasks t ON s.task_id = t.id " +
            "WHERE s.status = :status AND s.phase = :phase " +
            "GROUP BY s.task_id " +
            "ORDER BY totalMinutes DESC"
    )
    suspend fun focusByTaskAll(
        status: SessionStatus,
        phase: SessionPhase,
    ): List<TaskFocusAggregate>

    /** 全历史已完成专注的时间切片（轻量列投影，供 StreakCalculator 按自然日聚合）。 */
    @Query(
        "SELECT start_time AS startTime, duration_minutes AS durationMinutes " +
            "FROM sessions WHERE status = :status AND phase = :phase"
    )
    suspend fun getTimeSlicesAll(
        status: SessionStatus,
        phase: SessionPhase,
    ): List<SessionTimeSlice>

    @Query("DELETE FROM sessions")
    suspend fun deleteAll()
}

/** 永久记录卡片聚合结果：总时长（分钟）与完成番茄数。 */
data class SessionTotals(
    val totalMinutes: Int,
    val totalCount: Int,
)

/** 按任务聚合的专注统计项（`taskId == null` 表示未关联或已删除任务）。 */
data class TaskFocusAggregate(
    val taskId: Long?,
    val taskTitle: String?,
    val isArchived: Boolean,
    val totalMinutes: Int,
    val completedCount: Int,
)

/** 仅含开始时间与时长的轻量投影，供全历史连续打卡（Streak）统计使用。 */
data class SessionTimeSlice(
    val startTime: Long,
    val durationMinutes: Int,
)

/** 会话明细（联表带任务标题），供专注记录明细页展示与事务性删除。 */
data class SessionWithTask(
    val id: Long,
    val taskId: Long?,
    val taskTitle: String?,
    val startTime: Long,
    val durationMinutes: Int,
    val status: SessionStatus,
    val phase: SessionPhase,
)

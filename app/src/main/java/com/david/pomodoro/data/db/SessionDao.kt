package com.david.pomodoro.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.david.pomodoro.data.model.PomodoroSession
import com.david.pomodoro.data.model.SessionPhase
import com.david.pomodoro.data.model.SessionStatus
import kotlinx.coroutines.flow.Flow

@Dao
interface SessionDao {

    @Insert
    suspend fun insert(session: PomodoroSession): Long

    @Query("SELECT * FROM sessions ORDER BY start_time DESC")
    suspend fun getAll(): List<PomodoroSession>

    @Query("SELECT * FROM sessions ORDER BY start_time DESC")
    fun observeAll(): Flow<List<PomodoroSession>>

    /** [from, to) 区间内的会话，按开始时间倒序。 */
    @Query("SELECT * FROM sessions WHERE start_time >= :from AND start_time < :to ORDER BY start_time DESC")
    suspend fun getByDateRange(from: Long, to: Long): List<PomodoroSession>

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

    @Query("DELETE FROM sessions")
    suspend fun deleteAll()
}

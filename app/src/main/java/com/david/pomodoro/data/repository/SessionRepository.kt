package com.david.pomodoro.data.repository

import com.david.pomodoro.data.db.HourBucket
import com.david.pomodoro.data.db.SessionDao
import com.david.pomodoro.data.model.PomodoroSession
import com.david.pomodoro.data.model.SessionPhase
import com.david.pomodoro.data.model.SessionStatus
import com.david.pomodoro.util.DateTimeUtils
import kotlinx.coroutines.flow.Flow

/**
 * 番茄钟会话仓库。
 *
 * 阶段 11 起统计口径从「数番茄」扩到「算时长」：专注与休息都落库，
 * 于是能回答「今天专注了多久」「一天里什么时候最高产」这类问题。
 */
class SessionRepository(private val sessionDao: SessionDao) {

    fun observeAll(): Flow<List<PomodoroSession>> = sessionDao.observeAll()

    suspend fun getAll(): List<PomodoroSession> = sessionDao.getAll()

    suspend fun getByDateRange(from: Long, to: Long): List<PomodoroSession> =
        sessionDao.getByDateRange(from, to)

    /** 今日已完成的番茄数（只数专注，休息不算）。 */
    suspend fun getTodayCount(now: Long = System.currentTimeMillis()): Int =
        sessionDao.getTodayCount(
            status = SessionStatus.COMPLETED,
            phase = SessionPhase.WORK,
            startOfDay = DateTimeUtils.startOfDay(now),
            endOfDay = DateTimeUtils.endOfDay(now) + 1
        )

    /** 本周（周一起）已完成的番茄数。 */
    suspend fun getWeekCount(now: Long = System.currentTimeMillis()): Int {
        val startOfWeek = DateTimeUtils.startOfWeek(now)
        return sessionDao.countInRange(
            status = SessionStatus.COMPLETED,
            phase = SessionPhase.WORK,
            from = startOfWeek,
            to = DateTimeUtils.endOfDay(now) + 1
        )
    }

    /** 本月（月初起）已完成的番茄数。 */
    suspend fun getMonthCount(now: Long = System.currentTimeMillis()): Int {
        val startOfMonth = DateTimeUtils.startOfMonth(now)
        return sessionDao.countInRange(
            status = SessionStatus.COMPLETED,
            phase = SessionPhase.WORK,
            from = startOfMonth,
            to = DateTimeUtils.endOfDay(now) + 1
        )
    }

    /** 最近 [days] 天（含今天）每天的完成数，索引 0 是最早那天，索引 days-1 是今天。 */
    suspend fun getDailyCounts(days: Int, now: Long = System.currentTimeMillis()): List<Int> {
        val todayStart = DateTimeUtils.startOfDay(now)
        val from = todayStart - (days - 1) * 86_400_000L
        val sessions = sessionDao.getByDateRange(from, now + 1)
        val counts = IntArray(days)
        for (session in sessions) {
            if (session.status != SessionStatus.COMPLETED) continue
            if (session.phase != SessionPhase.WORK) continue
            val sessionDay = DateTimeUtils.startOfDay(session.startTime)
            val offsetDays = ((sessionDay - todayStart) / 86_400_000L).toInt()
            val index = days - 1 + offsetDays
            if (index in 0 until days) {
                counts[index]++
            }
        }
        return counts.toList()
    }

    /**
     * 最近 [days] 天（含今天）每天的专注时长（分钟），索引 0 是最早那天。
     *
     * 与 [getDailyCounts] 分开：柱状图按「时长」画才有意义 ——
     * 改过专注时长设置后，一个 50 分钟的番茄和两个 25 分钟的番茄在次数上差一倍，
     * 在实际投入上是一样的。
     */
    suspend fun getDailyFocusMinutes(days: Int, now: Long = System.currentTimeMillis()): List<Int> {
        val todayStart = DateTimeUtils.startOfDay(now)
        val from = todayStart - (days - 1) * 86_400_000L
        val sessions = sessionDao.getByDateRange(from, now + 1)
        val minutes = IntArray(days)
        for (session in sessions) {
            if (session.status != SessionStatus.COMPLETED) continue
            if (session.phase != SessionPhase.WORK) continue
            val sessionDay = DateTimeUtils.startOfDay(session.startTime)
            val offsetDays = ((sessionDay - todayStart) / 86_400_000L).toInt()
            val index = days - 1 + offsetDays
            if (index in 0 until days) {
                minutes[index] += session.durationMinutes
            }
        }
        return minutes.toList()
    }

    /**
     * 最近 [days] 天（含今天）每天的专注与休息时长（分钟），索引 0 是最早那天。
     *
     * 一次查询同时给出两种时长：统计页的每张卡片都要画柱状图，
     * 分开查等于把同一段会话扫两遍。
     */
    suspend fun getDailyMinutes(
        days: Int,
        now: Long = System.currentTimeMillis()
    ): List<DailyMinutes> {
        val todayStart = DateTimeUtils.startOfDay(now)
        val from = todayStart - (days - 1) * 86_400_000L
        val sessions = sessionDao.getByDateRange(from, now + 1)
        val focus = IntArray(days)
        val breaks = IntArray(days)
        for (session in sessions) {
            if (session.status != SessionStatus.COMPLETED) continue
            val sessionDay = DateTimeUtils.startOfDay(session.startTime)
            val offsetDays = ((sessionDay - todayStart) / 86_400_000L).toInt()
            val index = days - 1 + offsetDays
            if (index !in 0 until days) continue
            when (session.phase) {
                SessionPhase.WORK -> focus[index] += session.durationMinutes
                SessionPhase.BREAK -> breaks[index] += session.durationMinutes
            }
        }
        return List(days) { DailyMinutes(focus = focus[it], breakMinutes = breaks[it]) }
    }

    /** 今日某阶段的总时长（分钟）。 */
    suspend fun getTodayMinutes(
        phase: SessionPhase,
        now: Long = System.currentTimeMillis()
    ): Int = sessionDao.sumMinutes(
        status = SessionStatus.COMPLETED,
        phase = phase,
        from = DateTimeUtils.startOfDay(now),
        to = DateTimeUtils.endOfDay(now) + 1
    )

    /** 最近 [days] 天某阶段的总时长（分钟）。 */
    suspend fun getMinutesInLastDays(
        phase: SessionPhase,
        days: Int,
        now: Long = System.currentTimeMillis()
    ): Int {
        val todayStart = DateTimeUtils.startOfDay(now)
        return sessionDao.sumMinutes(
            status = SessionStatus.COMPLETED,
            phase = phase,
            from = todayStart - (days - 1) * 86_400_000L,
            to = DateTimeUtils.endOfDay(now) + 1
        )
    }

    /** 全部历史的专注时长（分钟），「累计」卡片用。 */
    suspend fun getTotalFocusMinutes(): Int =
        sessionDao.sumMinutesAll(status = SessionStatus.COMPLETED, phase = SessionPhase.WORK)

    /** 全部历史的完成番茄数。 */
    suspend fun getTotalCount(): Int =
        sessionDao.countAll(status = SessionStatus.COMPLETED, phase = SessionPhase.WORK)

    /**
     * 最近 [days] 天的专注时长按整点分桶，固定返回 24 项（无数据的整点补 0）。
     *
     * 固定 24 项而不是「有几个返回几个」：柱状图要按小时定位，
     * 缺项会让后面的桶整体左移。
     */
    suspend fun getFocusMinutesByHour(
        days: Int,
        now: Long = System.currentTimeMillis()
    ): List<Int> {
        val todayStart = DateTimeUtils.startOfDay(now)
        val buckets = sessionDao.focusMinutesByHour(
            status = SessionStatus.COMPLETED,
            phase = SessionPhase.WORK,
            from = todayStart - (days - 1) * 86_400_000L,
            to = DateTimeUtils.endOfDay(now) + 1
        )
        val result = IntArray(24)
        for (bucket in buckets) {
            if (bucket.hour in 0..23) {
                result[bucket.hour] = bucket.minutes
            }
        }
        return result.toList()
    }

    suspend fun recordCompleted(
        taskId: Long?,
        durationMinutes: Int,
        startTime: Long,
        completedAt: Long = startTime + durationMinutes * 60_000L,
        phase: SessionPhase = SessionPhase.WORK
    ): Long = sessionDao.insert(
        PomodoroSession(
            taskId = taskId,
            startTime = startTime,
            durationMinutes = durationMinutes,
            status = SessionStatus.COMPLETED,
            completedAt = completedAt,
            phase = phase
        )
    )

    suspend fun recordCancelled(
        taskId: Long?,
        durationMinutes: Int,
        startTime: Long,
        phase: SessionPhase = SessionPhase.WORK
    ): Long = sessionDao.insert(
        PomodoroSession(
            taskId = taskId,
            startTime = startTime,
            durationMinutes = durationMinutes,
            status = SessionStatus.CANCELLED,
            completedAt = null,
            phase = phase
        )
    )

    suspend fun deleteById(id: Long): Int = sessionDao.deleteById(id)

    suspend fun deleteAll() = sessionDao.deleteAll()
}

/** 供统计页直接使用的时段聚合。 */
typealias HourBuckets = List<HourBucket>

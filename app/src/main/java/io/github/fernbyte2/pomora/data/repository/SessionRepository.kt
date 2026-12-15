package io.github.fernbyte2.pomora.data.repository

import androidx.room.withTransaction
import io.github.fernbyte2.pomora.data.db.AppDatabase
import io.github.fernbyte2.pomora.data.db.HourBucket
import io.github.fernbyte2.pomora.data.db.SessionDao
import io.github.fernbyte2.pomora.data.db.SessionTimeSlice
import io.github.fernbyte2.pomora.data.db.SessionWithTask
import io.github.fernbyte2.pomora.data.db.TaskDao
import io.github.fernbyte2.pomora.data.db.TaskFocusAggregate
import io.github.fernbyte2.pomora.data.model.PomoraSession
import io.github.fernbyte2.pomora.data.model.SessionPhase
import io.github.fernbyte2.pomora.data.model.SessionStatus
import io.github.fernbyte2.pomora.util.DateTimeUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId

/**
 * 番茄钟会话仓库。
 *
 * 阶段 11 起统计口径从「数番茄」扩到「算时长」：专注与休息都落库，
 * 于是能回答「今天专注了多久」「一天里什么时候最高产」这类问题。
 *
 * 日历口径（v1.3.0）：所有自然日边界与日桶索引统一由 [DateTimeUtils] 基于 `java.time` 计算，
 * 跨零点会话按 `startTime` 归属到开始当天，彻底消除夏令时（DST）23/25 小时日偏移。
 */
class SessionRepository(private val sessionDao: SessionDao) {

    fun observeAll(): Flow<List<PomoraSession>> = sessionDao.observeAll()

    fun observeRecentWithTask(limit: Int = DEFAULT_HISTORY_LIMIT): Flow<List<SessionWithTask>> =
        sessionDao.observeRecentWithTask(limit)

    suspend fun getAll(): List<PomoraSession> = sessionDao.getAll()

    suspend fun getByDateRange(from: Long, to: Long): List<PomoraSession> =
        sessionDao.getByDateRange(from, to)

    /** 今日已完成的番茄数（只数专注，休息不算）。 */
    suspend fun getTodayCount(
        now: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): Int = sessionDao.getTodayCount(
        status = SessionStatus.COMPLETED,
        phase = SessionPhase.WORK,
        startOfDay = DateTimeUtils.startOfDay(now, zone),
        endOfDay = DateTimeUtils.startOfNextDay(now, zone),
    )

    /** 本周（周一起）已完成的番茄数。 */
    suspend fun getWeekCount(
        now: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): Int {
        val startOfWeek = DateTimeUtils.startOfWeek(now, zone)
        return sessionDao.countInRange(
            status = SessionStatus.COMPLETED,
            phase = SessionPhase.WORK,
            from = startOfWeek,
            to = DateTimeUtils.startOfNextDay(now, zone),
        )
    }

    /** 本月（月初起）已完成的番茄数。 */
    suspend fun getMonthCount(
        now: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): Int {
        val startOfMonth = DateTimeUtils.startOfMonth(now, zone)
        return sessionDao.countInRange(
            status = SessionStatus.COMPLETED,
            phase = SessionPhase.WORK,
            from = startOfMonth,
            to = DateTimeUtils.startOfNextDay(now, zone),
        )
    }

    /** 最近 [days] 天（含今天）每天的完成数，索引 0 是最早那天，索引 days-1 是今天。 */
    suspend fun getDailyCounts(
        days: Int,
        now: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): List<Int> {
        val todayDate = DateTimeUtils.localDate(now, zone)
        val from = DateTimeUtils.startOfDaysAgo(now, days - 1, zone)
        val sessions = sessionDao.getByDateRange(from, DateTimeUtils.startOfNextDay(now, zone))
        val counts = IntArray(days)
        for (session in sessions) {
            if (session.status != SessionStatus.COMPLETED) continue
            if (session.phase != SessionPhase.WORK) continue
            val daysAgo = DateTimeUtils.daysBetween(session.startTime, todayDate, zone)
            if (daysAgo !in 0L until days.toLong()) continue
            counts[days - 1 - daysAgo.toInt()]++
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
    suspend fun getDailyFocusMinutes(
        days: Int,
        now: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): List<Int> {
        val todayDate = DateTimeUtils.localDate(now, zone)
        val from = DateTimeUtils.startOfDaysAgo(now, days - 1, zone)
        val sessions = sessionDao.getByDateRange(from, DateTimeUtils.startOfNextDay(now, zone))
        val minutes = IntArray(days)
        for (session in sessions) {
            if (session.status != SessionStatus.COMPLETED) continue
            if (session.phase != SessionPhase.WORK) continue
            val daysAgo = DateTimeUtils.daysBetween(session.startTime, todayDate, zone)
            if (daysAgo !in 0L until days.toLong()) continue
            minutes[days - 1 - daysAgo.toInt()] += session.durationMinutes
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
        now: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): List<DailyMinutes> = withContext(Dispatchers.IO) {
        val todayDate = DateTimeUtils.localDate(now, zone)
        val from = DateTimeUtils.startOfDaysAgo(now, days - 1, zone)
        val endOfToday = DateTimeUtils.startOfNextDay(now, zone)
        val sessions = sessionDao.getByStatusAndDateRange(
            status = SessionStatus.COMPLETED,
            from = from,
            to = endOfToday,
        )
        bucketDailyMinutes(
            sessions = sessions,
            days = days,
            todayDate = todayDate,
            zone = zone,
        ).dailyMinutes
    }

    /**
     * 统计首页所需全部数据的一次性聚合（2 条并发 SQL + 单次 IO 线程日桶扫描）。
     *
     * 合并为 1 条 365 天范围查询 + 1 条永久记录聚合后，今日 / 近 7 天 / 近 30 天 / 近 1 年
     * 全部由同一份 365 天日桶切片得出，彻底脱离主线程且大幅缩短冷启动与刷新耗时。
     */
    suspend fun loadStatsOverview(
        days: Int = OVERVIEW_DAYS,
        now: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): StatsOverview = withContext(Dispatchers.IO) {
        val todayDate = DateTimeUtils.localDate(now, zone)
        val todayStart = todayDate.atStartOfDay(zone).toInstant().toEpochMilli()
        val endOfToday = DateTimeUtils.startOfNextDay(now, zone)
        val from = DateTimeUtils.startOfDaysAgo(now, days - 1, zone)

        val (sessions, totals, timeSlices, allTimeTaskStats) = coroutineScope {
            val sessionsDeferred = async {
                sessionDao.getByStatusAndDateRange(
                    status = SessionStatus.COMPLETED,
                    from = from,
                    to = endOfToday,
                )
            }
            val totalsDeferred = async {
                sessionDao.getTotalsAll(
                    status = SessionStatus.COMPLETED,
                    phase = SessionPhase.WORK,
                )
            }
            val slicesDeferred = async {
                sessionDao.getTimeSlicesAll(
                    status = SessionStatus.COMPLETED,
                    phase = SessionPhase.WORK,
                )
            }
            val taskStatsDeferred = async {
                sessionDao.focusByTaskAll(
                    status = SessionStatus.COMPLETED,
                    phase = SessionPhase.WORK,
                )
            }
            StatsOverviewRaw(
                sessions = sessionsDeferred.await(),
                totals = totalsDeferred.await(),
                timeSlices = slicesDeferred.await(),
                allTimeTaskStats = taskStatsDeferred.await(),
            )
        }

        val bucketed = bucketDailyMinutes(
            sessions = sessions,
            days = days,
            todayDate = todayDate,
            zone = zone,
        )
        val today = bucketed.dailyMinutes.lastOrNull()
        StatsOverview(
            dayStartMillis = todayStart,
            todayFocusMinutes = today?.focus ?: 0,
            todayBreakMinutes = today?.breakMinutes ?: 0,
            todayCount = bucketed.todayWorkCount,
            totalFocusMinutes = totals.totalMinutes,
            totalCount = totals.totalCount,
            yearDailyMinutes = bucketed.dailyMinutes,
            todayDate = todayDate,
            allTimeDailyFocus = aggregateDailyFocusByDate(timeSlices, zone),
            allTimeTaskStats = allTimeTaskStats,
        )
    }

    /** 今日某阶段的总时长（分钟）。 */
    suspend fun getTodayMinutes(
        phase: SessionPhase,
        now: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): Int = sessionDao.sumMinutes(
        status = SessionStatus.COMPLETED,
        phase = phase,
        from = DateTimeUtils.startOfDay(now, zone),
        to = DateTimeUtils.startOfNextDay(now, zone),
    )

    /** 最近 [days] 天某阶段的总时长（分钟）。 */
    suspend fun getMinutesInLastDays(
        phase: SessionPhase,
        days: Int,
        now: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): Int = sessionDao.sumMinutes(
        status = SessionStatus.COMPLETED,
        phase = phase,
        from = DateTimeUtils.startOfDaysAgo(now, days - 1, zone),
        to = DateTimeUtils.startOfNextDay(now, zone),
    )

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
        now: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): List<Int> {
        val buckets = sessionDao.focusMinutesByHour(
            status = SessionStatus.COMPLETED,
            phase = SessionPhase.WORK,
            from = DateTimeUtils.startOfDaysAgo(now, days - 1, zone),
            to = DateTimeUtils.startOfNextDay(now, zone),
        )
        val result = IntArray(24)
        for (bucket in buckets) {
            if (bucket.hour in 0..23) {
                result[bucket.hour] = bucket.minutes
            }
        }
        return result.toList()
    }

    /** 最近 [days] 天按任务聚合的专注统计（含未关联 / 已删除任务分组，仅计 COMPLETED + WORK）。 */
    suspend fun getFocusByTaskInLastDays(
        days: Int,
        now: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): List<TaskFocusAggregate> = withContext(Dispatchers.IO) {
        sessionDao.focusByTaskInRange(
            status = SessionStatus.COMPLETED,
            phase = SessionPhase.WORK,
            from = DateTimeUtils.startOfDaysAgo(now, days - 1, zone),
            to = DateTimeUtils.startOfNextDay(now, zone),
        )
    }

    /** 全部历史按任务聚合的专注统计（供「永久记录 / 全部」展示）。 */
    suspend fun getFocusByTaskAll(): List<TaskFocusAggregate> = withContext(Dispatchers.IO) {
        sessionDao.focusByTaskAll(
            status = SessionStatus.COMPLETED,
            phase = SessionPhase.WORK,
        )
    }

    /** 全部历史已完成专注按自然日汇总的分钟数（供连续目标 Streak 计算）。 */
    suspend fun getAllTimeDailyFocusByDate(
        zone: ZoneId = ZoneId.systemDefault(),
    ): Map<LocalDate, Int> = withContext(Dispatchers.IO) {
        aggregateDailyFocusByDate(
            slices = sessionDao.getTimeSlicesAll(
                status = SessionStatus.COMPLETED,
                phase = SessionPhase.WORK,
            ),
            zone = zone,
        )
    }

    /**
     * 写入一条完成的会话，返回新记录 id。
     *
     * 传了 [completionKey] 时走「命中唯一索引即忽略」，重复调用返回 `-1L`，
     * 调用方据此判断是否还要累加任务番茄数。
     */
    suspend fun recordCompleted(
        taskId: Long?,
        durationMinutes: Int,
        startTime: Long,
        completedAt: Long = startTime + durationMinutes * 60_000L,
        phase: SessionPhase = SessionPhase.WORK,
        completionKey: String? = null,
    ): Long = sessionDao.insertIgnore(
        PomoraSession(
            taskId = taskId,
            startTime = startTime,
            durationMinutes = durationMinutes,
            status = SessionStatus.COMPLETED,
            completedAt = completedAt,
            phase = phase,
            completionKey = completionKey,
        )
    )

    /**
     * 写入一条中途放弃的会话。
     *
     * 与 [recordCompleted] 共用幂等键：同一阶段实例不可能既记完成又记放弃 ——
     * 谁先落库谁生效，后来者被唯一索引挡掉。
     */
    suspend fun recordCancelled(
        taskId: Long?,
        durationMinutes: Int,
        startTime: Long,
        phase: SessionPhase = SessionPhase.WORK,
        completionKey: String? = null,
    ): Long = sessionDao.insertIgnore(
        PomoraSession(
            taskId = taskId,
            startTime = startTime,
            durationMinutes = durationMinutes,
            status = SessionStatus.CANCELLED,
            completedAt = null,
            phase = phase,
            completionKey = completionKey,
        )
    )

    suspend fun deleteById(id: Long): Int = sessionDao.deleteById(id)

    /**
     * 在同一 Room 事务内删除单条会话记录并同步扣减任务完成番茄数。
     *
     * 仅当记录确实存在且为 `COMPLETED + WORK` 并关联了 `taskId` 时扣减（下限为 0），
     * 删除休息或中途放弃记录不改任务计数。
     */
    suspend fun deleteSessionAndSyncTask(
        session: SessionWithTask,
        database: AppDatabase,
        taskDao: TaskDao,
    ): Boolean = deleteSessionAndSyncTask(
        session = session,
        runInTransaction = { block -> database.withTransaction { block() } },
        decrementTaskPomodoros = { taskId -> taskDao.decrementCompletedPomodoros(taskId) },
    )

    internal suspend fun deleteSessionAndSyncTask(
        session: SessionWithTask,
        runInTransaction: suspend (suspend () -> Boolean) -> Boolean,
        decrementTaskPomodoros: suspend (Long) -> Int,
    ): Boolean = runInTransaction {
        val deleted = sessionDao.deleteById(session.id)
        if (deleted > 0 && shouldDecrementTaskOnDelete(session)) {
            session.taskId?.let { decrementTaskPomodoros(it) }
        }
        deleted > 0
    }

    suspend fun deleteAll() = sessionDao.deleteAll()

    companion object {
        const val OVERVIEW_DAYS = 365
        const val DEFAULT_HISTORY_LIMIT = 200

        internal fun shouldDecrementTaskOnDelete(session: SessionWithTask): Boolean =
            session.status == SessionStatus.COMPLETED &&
                session.phase == SessionPhase.WORK &&
                session.taskId != null

        internal fun aggregateDailyFocusByDate(
            slices: List<SessionTimeSlice>,
            zone: ZoneId = ZoneId.systemDefault(),
        ): Map<LocalDate, Int> {
            if (slices.isEmpty()) return emptyMap()
            val byDate = HashMap<LocalDate, Int>()
            for (slice in slices) {
                val date = DateTimeUtils.localDate(slice.startTime, zone)
                byDate[date] = (byDate[date] ?: 0) + slice.durationMinutes
            }
            return byDate
        }

        internal fun bucketDailyMinutes(
            sessions: List<PomoraSession>,
            days: Int,
            todayDate: LocalDate,
            zone: ZoneId = ZoneId.systemDefault(),
        ): DailyBucketResult {
            val focus = IntArray(days)
            val breaks = IntArray(days)
            var todayWorkCount = 0
            for (session in sessions) {
                if (session.status != SessionStatus.COMPLETED) continue
                val daysAgo = DateTimeUtils.daysBetween(session.startTime, todayDate, zone)
                if (daysAgo !in 0L until days.toLong()) continue
                val index = days - 1 - daysAgo.toInt()
                when (session.phase) {
                    SessionPhase.WORK -> {
                        focus[index] += session.durationMinutes
                        if (index == days - 1) todayWorkCount++
                    }
                    SessionPhase.BREAK -> breaks[index] += session.durationMinutes
                }
            }
            return DailyBucketResult(
                dailyMinutes = List(days) { DailyMinutes(focus = focus[it], breakMinutes = breaks[it]) },
                todayWorkCount = todayWorkCount,
            )
        }
    }
}

internal data class DailyBucketResult(
    val dailyMinutes: List<DailyMinutes>,
    val todayWorkCount: Int,
)

private data class StatsOverviewRaw(
    val sessions: List<PomoraSession>,
    val totals: io.github.fernbyte2.pomora.data.db.SessionTotals,
    val timeSlices: List<SessionTimeSlice>,
    val allTimeTaskStats: List<TaskFocusAggregate>,
)

/** 统计首页一次性加载快照，包含今日、365 天日桶、全历史日专注（Streak）与全历史任务分布。 */
data class StatsOverview(
    val dayStartMillis: Long,
    val todayFocusMinutes: Int,
    val todayBreakMinutes: Int,
    val todayCount: Int,
    val totalFocusMinutes: Int,
    val totalCount: Int,
    val yearDailyMinutes: List<DailyMinutes>,
    val todayDate: LocalDate = DateTimeUtils.localDate(dayStartMillis),
    val allTimeDailyFocus: Map<LocalDate, Int> = emptyMap(),
    val allTimeTaskStats: List<TaskFocusAggregate> = emptyList(),
)

/** 供统计页直接使用的时段聚合。 */
typealias HourBuckets = List<HourBucket>

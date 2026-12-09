package io.github.fernbyte2.pomora.data.repository

import io.github.fernbyte2.pomora.data.db.HourBucket
import io.github.fernbyte2.pomora.data.db.SessionDao
import io.github.fernbyte2.pomora.data.model.PomoraSession
import io.github.fernbyte2.pomora.data.model.SessionPhase
import io.github.fernbyte2.pomora.data.model.SessionStatus
import io.github.fernbyte2.pomora.util.DateTimeUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.util.Calendar

/**
 * 番茄钟会话仓库。
 *
 * 阶段 11 起统计口径从「数番茄」扩到「算时长」：专注与休息都落库，
 * 于是能回答「今天专注了多久」「一天里什么时候最高产」这类问题。
 */
class SessionRepository(private val sessionDao: SessionDao) {

    fun observeAll(): Flow<List<PomoraSession>> = sessionDao.observeAll()

    suspend fun getAll(): List<PomoraSession> = sessionDao.getAll()

    suspend fun getByDateRange(from: Long, to: Long): List<PomoraSession> =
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
    ): List<DailyMinutes> = withContext(Dispatchers.IO) {
        val calendar = Calendar.getInstance()
        val todayStart = DateTimeUtils.startOfDay(now, calendar)
        val from = todayStart - (days - 1) * DAY_MILLIS
        val sessions = sessionDao.getByStatusAndDateRange(
            status = SessionStatus.COMPLETED,
            from = from,
            to = now + 1,
        )
        bucketDailyMinutes(sessions, days = days, todayStart = todayStart, calendar = calendar).dailyMinutes
    }

    /**
     * 统计首页所需全部数据的一次性聚合（2 条并发 SQL + 单次 IO 线程日桶扫描）。
     *
     * 早先 `StatsViewModel.refresh()` 要顺序 + 并发跑 11 条 SQL（其中 3 条全表 `strftime` 时段聚合
     * 首页根本不展示，且近 7 天 / 30 天 / 1 年把同一批会话扫了 3 遍并在主线程逐条 `Calendar.getInstance()`）。
     * 合并为 1 条 365 天范围查询 + 1 条永久记录聚合后，今日 / 近 7 天 / 近 30 天 / 近 1 年
     * 全部由同一份 365 天日桶切片得出，彻底脱离主线程且大幅缩短冷启动与刷新耗时。
     */
    suspend fun loadStatsOverview(
        days: Int = OVERVIEW_DAYS,
        now: Long = System.currentTimeMillis(),
    ): StatsOverview = withContext(Dispatchers.IO) {
        val calendar = Calendar.getInstance()
        val todayStart = DateTimeUtils.startOfDay(now, calendar)
        val endOfToday = DateTimeUtils.endOfDay(now) + 1
        val from = todayStart - (days - 1) * DAY_MILLIS

        val (sessions, totals) = coroutineScope {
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
            sessionsDeferred.await() to totalsDeferred.await()
        }

        val bucketed = bucketDailyMinutes(
            sessions = sessions,
            days = days,
            todayStart = todayStart,
            calendar = calendar,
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
        )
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

    suspend fun deleteAll() = sessionDao.deleteAll()

    companion object {
        private const val DAY_MILLIS = 86_400_000L
        const val OVERVIEW_DAYS = 365

        internal fun bucketDailyMinutes(
            sessions: List<PomoraSession>,
            days: Int,
            todayStart: Long,
            calendar: Calendar = Calendar.getInstance(),
        ): DailyBucketResult {
            val focus = IntArray(days)
            val breaks = IntArray(days)
            var todayWorkCount = 0
            for (session in sessions) {
                if (session.status != SessionStatus.COMPLETED) continue
                val sessionDay = DateTimeUtils.startOfDay(session.startTime, calendar)
                val offsetDays = ((sessionDay - todayStart) / DAY_MILLIS).toInt()
                val index = days - 1 + offsetDays
                if (index !in 0 until days) continue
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

/** 统计首页一次性加载快照，包含今日、365 天日桶（可切片出近 7 天与近 30 天）与永久累计。 */
data class StatsOverview(
    val dayStartMillis: Long,
    val todayFocusMinutes: Int,
    val todayBreakMinutes: Int,
    val todayCount: Int,
    val totalFocusMinutes: Int,
    val totalCount: Int,
    val yearDailyMinutes: List<DailyMinutes>,
)

/** 供统计页直接使用的时段聚合。 */
typealias HourBuckets = List<HourBucket>

package io.github.fernbyte2.pomora.data.repository

import io.github.fernbyte2.pomora.data.model.SessionPhase
import io.github.fernbyte2.pomora.logger.Logger

/**
 * 把计时结果写入数据层的小封装：完成专注时记一条 COMPLETED 会话并累加任务番茄数；
 * 中途放弃时（超过阈值）记一条 CANCELLED 会话。
 *
 * 休息阶段也落库（phase = BREAK），统计页才能画出「专注 vs 休息」的对比。
 * 休息不计入任务的番茄数 —— 那是专注的成就。
 *
 * 幂等：调用方把「阶段实例 ID」当 [completionKey] 传进来，落库命中唯一索引时返回 false。
 * 到点这件事有三条路径可能同时到（协程 tick、闹钟广播、重启恢复结算），
 * 靠 `insertIgnore` + 唯一索引做数据库级互斥，才能保证「只记一条、任务番茄数只 +1」。
 */
class TimerSessionWriter(
    private val taskRepository: TaskRepository,
    private val sessionRepository: SessionRepository,
    private val runInTransaction: suspend (suspend () -> Unit) -> Unit = { it() },
) {

    /**
     * 记录一次完成的专注。
     *
     * @return 是否真的写入了新记录。重复调用（同一 [completionKey]）返回 false，
     *   并且**不会**再累加任务的番茄数。
     */
    suspend fun recordCompletedWork(
        taskId: Long?,
        startedAt: Long,
        durationMillis: Long,
        completedAt: Long,
        completionKey: String? = null,
    ): Boolean {
        val minutes = (durationMillis / 60_000L).toInt().coerceAtLeast(1)
        var inserted = false
        runInTransaction {
            // 防止关联任务在计时途中已被删除或被备份替换导致外键约束异常而丢弃整条会话。
            val validTaskId = taskId?.takeIf { taskRepository.getById(it) != null }
            val id = sessionRepository.recordCompleted(
                taskId = validTaskId,
                durationMinutes = minutes,
                startTime = startedAt,
                completedAt = completedAt,
                phase = SessionPhase.WORK,
                completionKey = completionKey,
            )
            inserted = id != IGNORED_ID
            if (inserted && validTaskId != null) {
                taskRepository.incrementCompletedPomodoros(validTaskId)
            }
            if (inserted) {
                Logger.d("DB", "写入完成记录 id=$id taskId=$validTaskId ${minutes}min")
            } else {
                Logger.i("DB", "跳过重复完成写入 completionKey=$completionKey")
            }
        }
        return inserted
    }

    /**
     * 记录一次走完的休息。
     *
     * 不足 [MIN_BREAK_RECORD_MILLIS] 的不记：短休设置到 1 分钟时，
     * 那些被跳过或瞬间走完的休息只会污染统计。
     *
     * @return 是否真的写入了新记录。
     */
    suspend fun recordCompletedBreak(
        startedAt: Long,
        durationMillis: Long,
        completedAt: Long,
        completionKey: String? = null,
    ): Boolean {
        val minutes = (durationMillis / 60_000L).toInt()
        if (minutes < 1) return false
        val id = sessionRepository.recordCompleted(
            taskId = null,
            durationMinutes = minutes,
            startTime = startedAt,
            completedAt = completedAt,
            phase = SessionPhase.BREAK,
            completionKey = completionKey,
        )
        val inserted = id != IGNORED_ID
        if (inserted) {
            Logger.d("DB", "写入休息记录 id=$id ${minutes}min")
        } else {
            Logger.i("DB", "跳过重复休息写入 completionKey=$completionKey")
        }
        return inserted
    }

    /**
     * 记录一次中途放弃的专注。
     *
     * @return 是否真的写入了新记录；同一 [completionKey] 已经记过完成时返回 false。
     */
    suspend fun recordAbandonedWork(
        taskId: Long?,
        startedAt: Long,
        elapsedMillis: Long,
        completionKey: String? = null,
    ): Boolean {
        if (elapsedMillis < MIN_ABANDON_MILLIS) return false
        val minutes = (elapsedMillis / 60_000L).toInt().coerceAtLeast(1)
        var inserted = false
        runInTransaction {
            val validTaskId = taskId?.takeIf { taskRepository.getById(it) != null }
            val id = sessionRepository.recordCancelled(
                taskId = validTaskId,
                durationMinutes = minutes,
                startTime = startedAt,
                phase = SessionPhase.WORK,
                completionKey = completionKey,
            )
            inserted = id != IGNORED_ID
            if (inserted) {
                Logger.d("DB", "写入放弃记录 id=$id taskId=$validTaskId ${minutes}min")
            } else {
                Logger.i("DB", "跳过重复放弃写入 completionKey=$completionKey")
            }
        }
        return inserted
    }

    companion object {
        /** 不足 1 分钟就放弃的不记录，避免产生噪音数据。 */
        const val MIN_ABANDON_MILLIS = 60_000L

        /** 休息不足 1 分钟不记录。 */
        const val MIN_BREAK_RECORD_MILLIS = 60_000L

        /** `@Insert(onConflict = IGNORE)` 被唯一索引挡下时的返回值。 */
        const val IGNORED_ID = -1L
    }
}

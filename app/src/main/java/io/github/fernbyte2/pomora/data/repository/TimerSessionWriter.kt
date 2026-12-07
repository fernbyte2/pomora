package io.github.fernbyte2.pomora.data.repository

import io.github.fernbyte2.pomora.data.model.SessionPhase
import io.github.fernbyte2.pomora.logger.Logger

/**
 * 把计时结果写入数据层的小封装：完成专注时记一条 COMPLETED 会话并累加任务番茄数；
 * 中途放弃时（超过阈值）记一条 CANCELLED 会话。
 *
 * 休息阶段也落库（phase = BREAK），统计页才能画出「专注 vs 休息」的对比。
 * 休息不计入任务的番茄数 —— 那是专注的成就。
 */
class TimerSessionWriter(
    private val taskRepository: TaskRepository,
    private val sessionRepository: SessionRepository,
    private val runInTransaction: suspend (suspend () -> Unit) -> Unit = { it() },
) {

    suspend fun recordCompletedWork(
        taskId: Long?,
        startedAt: Long,
        durationMillis: Long,
        completedAt: Long
    ) {
        val minutes = (durationMillis / 60_000L).toInt().coerceAtLeast(1)
        runInTransaction {
            // 防止关联任务在计时途中已被删除或被备份替换导致外键约束异常而丢弃整条会话。
            val validTaskId = taskId?.takeIf { taskRepository.getById(it) != null }
            val id = sessionRepository.recordCompleted(
                taskId = validTaskId,
                durationMinutes = minutes,
                startTime = startedAt,
                completedAt = completedAt,
                phase = SessionPhase.WORK
            )
            if (validTaskId != null) {
                taskRepository.incrementCompletedPomodoros(validTaskId)
            }
            Logger.d("DB", "写入完成记录 id=$id taskId=$validTaskId ${minutes}min")
        }
    }

    /**
     * 记录一次走完的休息。
     *
     * 不足 [MIN_BREAK_RECORD_MILLIS] 的不记：短休设置到 1 分钟时，
     * 那些被跳过或瞬间走完的休息只会污染统计。
     */
    suspend fun recordCompletedBreak(
        startedAt: Long,
        durationMillis: Long,
        completedAt: Long
    ) {
        val minutes = (durationMillis / 60_000L).toInt()
        if (minutes < 1) return
        val id = sessionRepository.recordCompleted(
            taskId = null,
            durationMinutes = minutes,
            startTime = startedAt,
            completedAt = completedAt,
            phase = SessionPhase.BREAK
        )
        Logger.d("DB", "写入休息记录 id=$id ${minutes}min")
    }

    suspend fun recordAbandonedWork(
        taskId: Long?,
        startedAt: Long,
        elapsedMillis: Long
    ) {
        if (elapsedMillis < MIN_ABANDON_MILLIS) return
        val minutes = (elapsedMillis / 60_000L).toInt().coerceAtLeast(1)
        runInTransaction {
            val validTaskId = taskId?.takeIf { taskRepository.getById(it) != null }
            val id = sessionRepository.recordCancelled(
                taskId = validTaskId,
                durationMinutes = minutes,
                startTime = startedAt,
                phase = SessionPhase.WORK
            )
            Logger.d("DB", "写入放弃记录 id=$id taskId=$validTaskId ${minutes}min")
        }
    }

    companion object {
        /** 不足 1 分钟就放弃的不记录，避免产生噪音数据。 */
        const val MIN_ABANDON_MILLIS = 60_000L

        /** 休息不足 1 分钟不记录。 */
        const val MIN_BREAK_RECORD_MILLIS = 60_000L
    }
}

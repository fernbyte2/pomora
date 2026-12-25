package io.github.fernbyte2.pomora.data.repository

import io.github.fernbyte2.pomora.data.db.TimerPlanDao
import io.github.fernbyte2.pomora.data.model.TimerPlan
import io.github.fernbyte2.pomora.settings.AppSettings
import io.github.fernbyte2.pomora.util.TimerConfig
import kotlinx.coroutines.flow.Flow

/** 计时方案仓库：保证始终至少存在 1 套方案，并提供老用户平滑迁移初始化。 */
class TimerPlanRepository(private val timerPlanDao: TimerPlanDao) {

    fun observeAll(): Flow<List<TimerPlan>> = timerPlanDao.observeAll()

    suspend fun getAll(): List<TimerPlan> = timerPlanDao.getAll()

    suspend fun getById(id: Long): TimerPlan? = timerPlanDao.getById(id)

    suspend fun count(): Int = timerPlanDao.count()

    suspend fun create(
        name: String,
        workMinutes: Int,
        shortBreakMinutes: Int,
        longBreakMinutes: Int,
        longBreakInterval: Int,
    ): TimerPlan {
        val clean = TimerPlan(
            name = name.trim(),
            workMinutes = AppSettings.clampWorkMinutes(workMinutes),
            shortBreakMinutes = AppSettings.clampShortBreakMinutes(shortBreakMinutes),
            longBreakMinutes = AppSettings.clampLongBreakMinutes(longBreakMinutes),
            longBreakInterval = AppSettings.clampLongBreakInterval(longBreakInterval),
        )
        val id = timerPlanDao.insert(clean)
        return clean.copy(id = id)
    }

    suspend fun update(plan: TimerPlan): Int = timerPlanDao.update(plan.sanitized())

    /**
     * 安全删除方案：至少保留 1 套方案，若当前仅剩 1 套则返回 `false` 拒绝删除。
     */
    suspend fun deleteIfNotLast(id: Long): Boolean {
        if (timerPlanDao.count() <= 1) return false
        return timerPlanDao.deleteById(id) > 0
    }

    /**
     * 若 `timer_plans` 表为空，按现有 [initialConfig] 自动生成默认方案（老用户零感知升级）。
     */
    suspend fun ensureDefaultPlan(
        defaultName: String,
        initialConfig: TimerConfig,
    ): List<TimerPlan> {
        val existing = timerPlanDao.getAll()
        if (existing.isNotEmpty()) return existing
        val created = create(
            name = defaultName,
            workMinutes = (initialConfig.workMillis / 60_000L).toInt(),
            shortBreakMinutes = (initialConfig.shortBreakMillis / 60_000L).toInt(),
            longBreakMinutes = (initialConfig.longBreakMillis / 60_000L).toInt(),
            longBreakInterval = initialConfig.longBreakInterval,
        )
        return listOf(created)
    }
}

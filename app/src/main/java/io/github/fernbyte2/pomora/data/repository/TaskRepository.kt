package io.github.fernbyte2.pomora.data.repository

import io.github.fernbyte2.pomora.data.db.TaskDao
import io.github.fernbyte2.pomora.data.model.Task
import kotlinx.coroutines.flow.Flow

/** 任务数据仓库。UI 只依赖这一层，不直接碰 DAO。 */
class TaskRepository(private val taskDao: TaskDao) {

    fun observeAll(): Flow<List<Task>> = taskDao.observeAll()

    fun observeActive(): Flow<List<Task>> = taskDao.observeActive()

    fun observeArchived(): Flow<List<Task>> = taskDao.observeArchived()

    suspend fun getAll(): List<Task> = taskDao.getAll()

    suspend fun getById(id: Long): Task? = taskDao.getById(id)

    suspend fun create(
        title: String,
        description: String = "",
        targetPomodoros: Int = 0,
    ): Long = taskDao.insert(
        Task(
            title = title.trim(),
            description = description.trim(),
            targetPomodoros = targetPomodoros.coerceIn(0, MAX_TARGET_POMODOROS),
        )
    )

    suspend fun update(task: Task): Int = taskDao.update(
        task.copy(targetPomodoros = task.targetPomodoros.coerceIn(0, MAX_TARGET_POMODOROS))
    )

    suspend fun delete(task: Task): Int = taskDao.delete(task)

    suspend fun deleteById(id: Long): Int = taskDao.deleteById(id)

    suspend fun setActive(id: Long, active: Boolean): Int = taskDao.setActive(id, active)

    suspend fun setArchived(id: Long, archived: Boolean): Int = taskDao.setArchived(id, archived)

    suspend fun incrementCompletedPomodoros(id: Long): Int =
        taskDao.incrementCompletedPomodoros(id)

    companion object {
        const val MAX_TARGET_POMODOROS = 99
    }
}

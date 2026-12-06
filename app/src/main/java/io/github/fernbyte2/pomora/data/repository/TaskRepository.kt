package io.github.fernbyte2.pomora.data.repository

import io.github.fernbyte2.pomora.data.db.TaskDao
import io.github.fernbyte2.pomora.data.model.Task
import kotlinx.coroutines.flow.Flow

/** 任务数据仓库。UI 只依赖这一层，不直接碰 DAO。 */
class TaskRepository(private val taskDao: TaskDao) {

    fun observeAll(): Flow<List<Task>> = taskDao.observeAll()

    suspend fun getAll(): List<Task> = taskDao.getAll()

    suspend fun getById(id: Long): Task? = taskDao.getById(id)

    suspend fun create(title: String, description: String = ""): Long =
        taskDao.insert(Task(title = title.trim(), description = description.trim()))

    suspend fun update(task: Task): Int = taskDao.update(task)

    suspend fun delete(task: Task): Int = taskDao.delete(task)

    suspend fun deleteById(id: Long): Int = taskDao.deleteById(id)

    suspend fun setActive(id: Long, active: Boolean): Int = taskDao.setActive(id, active)

    suspend fun incrementCompletedPomodoros(id: Long): Int =
        taskDao.incrementCompletedPomodoros(id)
}

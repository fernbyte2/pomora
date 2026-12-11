package io.github.fernbyte2.pomora.data.db

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import io.github.fernbyte2.pomora.data.model.Task
import kotlinx.coroutines.flow.Flow

@Dao
interface TaskDao {

    @Query("SELECT * FROM tasks ORDER BY created_at DESC")
    fun observeAll(): Flow<List<Task>>

    @Query("SELECT * FROM tasks ORDER BY created_at DESC")
    suspend fun getAll(): List<Task>

    @Query("SELECT * FROM tasks WHERE id = :id")
    suspend fun getById(id: Long): Task?

    @Insert
    suspend fun insert(task: Task): Long

    @Update
    suspend fun update(task: Task): Int

    @Delete
    suspend fun delete(task: Task): Int

    @Query("DELETE FROM tasks WHERE id = :id")
    suspend fun deleteById(id: Long): Int

    /** 完成一个番茄钟后累加该任务的完成数。 */
    @Query("UPDATE tasks SET completed_pomodoros = completed_pomodoros + 1 WHERE id = :id")
    suspend fun incrementCompletedPomodoros(id: Long): Int

    /** 删除一条已完成专注记录时扣减对应任务的完成数（下限为 0，防止减为负数）。 */
    @Query("UPDATE tasks SET completed_pomodoros = MAX(completed_pomodoros - 1, 0) WHERE id = :id")
    suspend fun decrementCompletedPomodoros(id: Long): Int

    @Query("UPDATE tasks SET is_active = :active WHERE id = :id")
    suspend fun setActive(id: Long, active: Boolean): Int
}

package io.github.fernbyte2.pomora.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import io.github.fernbyte2.pomora.data.model.TimerPlan
import kotlinx.coroutines.flow.Flow

@Dao
interface TimerPlanDao {

    @Query("SELECT * FROM timer_plans ORDER BY created_at ASC, id ASC")
    fun observeAll(): Flow<List<TimerPlan>>

    @Query("SELECT * FROM timer_plans ORDER BY created_at ASC, id ASC")
    suspend fun getAll(): List<TimerPlan>

    @Query("SELECT * FROM timer_plans WHERE id = :id")
    suspend fun getById(id: Long): TimerPlan?

    @Query("SELECT COUNT(*) FROM timer_plans")
    suspend fun count(): Int

    @Insert
    suspend fun insert(plan: TimerPlan): Long

    @Update
    suspend fun update(plan: TimerPlan): Int

    @Query("DELETE FROM timer_plans WHERE id = :id")
    suspend fun deleteById(id: Long): Int

    @Query("DELETE FROM timer_plans")
    suspend fun deleteAll()
}

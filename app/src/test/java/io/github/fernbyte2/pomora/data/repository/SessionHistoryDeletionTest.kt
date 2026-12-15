package io.github.fernbyte2.pomora.data.repository

import io.github.fernbyte2.pomora.data.db.HourBucket
import io.github.fernbyte2.pomora.data.db.SessionDao
import io.github.fernbyte2.pomora.data.db.SessionTimeSlice
import io.github.fernbyte2.pomora.data.db.SessionTotals
import io.github.fernbyte2.pomora.data.db.SessionWithTask
import io.github.fernbyte2.pomora.data.db.TaskFocusAggregate
import io.github.fernbyte2.pomora.data.model.PomoraSession
import io.github.fernbyte2.pomora.data.model.SessionPhase
import io.github.fernbyte2.pomora.data.model.SessionStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionHistoryDeletionTest {

    private class FakeSessionDao(private val existingIds: MutableSet<Long>) : SessionDao {
        override suspend fun insert(session: PomoraSession): Long = error("unused")
        override suspend fun insertIgnore(session: PomoraSession): Long = error("unused")
        override suspend fun getAll(): List<PomoraSession> = error("unused")
        override fun observeAll(): Flow<List<PomoraSession>> = emptyFlow()
        override fun observeRecentWithTask(limit: Int): Flow<List<SessionWithTask>> = emptyFlow()
        override suspend fun getByDateRange(from: Long, to: Long): List<PomoraSession> = error("unused")
        override suspend fun getByStatusAndDateRange(
            status: SessionStatus,
            from: Long,
            to: Long,
        ): List<PomoraSession> = error("unused")

        override suspend fun getTodayCount(
            status: SessionStatus,
            phase: SessionPhase,
            startOfDay: Long,
            endOfDay: Long,
        ): Int = error("unused")

        override suspend fun deleteById(id: Long): Int = if (existingIds.remove(id)) 1 else 0
        override suspend fun countInRange(
            status: SessionStatus,
            phase: SessionPhase,
            from: Long,
            to: Long,
        ): Int = error("unused")

        override suspend fun sumMinutes(
            status: SessionStatus,
            phase: SessionPhase,
            from: Long,
            to: Long,
        ): Int = error("unused")

        override suspend fun sumMinutesAll(status: SessionStatus, phase: SessionPhase): Int = error("unused")
        override suspend fun countAll(status: SessionStatus, phase: SessionPhase): Int = error("unused")
        override suspend fun getTotalsAll(status: SessionStatus, phase: SessionPhase): SessionTotals = error("unused")
        override suspend fun focusMinutesByHour(
            status: SessionStatus,
            phase: SessionPhase,
            from: Long,
            to: Long,
        ): List<HourBucket> = error("unused")

        override suspend fun focusByTaskInRange(
            status: SessionStatus,
            phase: SessionPhase,
            from: Long,
            to: Long,
        ): List<TaskFocusAggregate> = error("unused")

        override suspend fun focusByTaskAll(
            status: SessionStatus,
            phase: SessionPhase,
        ): List<TaskFocusAggregate> = error("unused")

        override suspend fun getTimeSlicesAll(
            status: SessionStatus,
            phase: SessionPhase,
        ): List<SessionTimeSlice> = error("unused")

        override suspend fun deleteAll() = existingIds.clear()
    }

    @Test
    fun deleteCompletedWorkWithTask_deletesRowAndDecrementsTaskOnce() = runBlocking {
        val dao = FakeSessionDao(mutableSetOf(10L))
        val repo = SessionRepository(dao)
        val decrementedTaskIds = mutableListOf<Long>()
        val target = SessionWithTask(
            id = 10L,
            taskId = 42L,
            taskTitle = "写代码",
            startTime = 1_700_000_000_000L,
            durationMinutes = 25,
            status = SessionStatus.COMPLETED,
            phase = SessionPhase.WORK,
        )

        val firstDeleted = repo.deleteSessionAndSyncTask(
            session = target,
            runInTransaction = { it() },
            decrementTaskPomodoros = { id ->
                decrementedTaskIds += id
                1
            },
        )
        // 二次重复删除（例如连点）必须幂等，不再扣减任务计数。
        val secondDeleted = repo.deleteSessionAndSyncTask(
            session = target,
            runInTransaction = { it() },
            decrementTaskPomodoros = { id ->
                decrementedTaskIds += id
                1
            },
        )

        assertTrue(firstDeleted)
        assertFalse(secondDeleted)
        assertEquals(listOf(42L), decrementedTaskIds)
    }

    @Test
    fun deleteBreakCancelledOrUnlinked_neverDecrementsTask() = runBlocking {
        val dao = FakeSessionDao(mutableSetOf(1L, 2L, 3L))
        val repo = SessionRepository(dao)
        val decrementedTaskIds = mutableListOf<Long>()

        val nonDecrementing = listOf(
            SessionWithTask(1L, 42L, "任务", 1000L, 5, SessionStatus.COMPLETED, SessionPhase.BREAK),
            SessionWithTask(2L, 42L, "任务", 2000L, 10, SessionStatus.CANCELLED, SessionPhase.WORK),
            SessionWithTask(3L, null, null, 3000L, 25, SessionStatus.COMPLETED, SessionPhase.WORK),
        )

        for (session in nonDecrementing) {
            val deleted = repo.deleteSessionAndSyncTask(
                session = session,
                runInTransaction = { it() },
                decrementTaskPomodoros = { id ->
                    decrementedTaskIds += id
                    1
                },
            )
            assertTrue(deleted)
        }

        assertTrue(decrementedTaskIds.isEmpty())
    }
}

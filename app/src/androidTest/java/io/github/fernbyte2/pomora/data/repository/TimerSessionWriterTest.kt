package io.github.fernbyte2.pomora.data.repository

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.fernbyte2.pomora.data.db.AppDatabase
import io.github.fernbyte2.pomora.data.db.SessionDao
import io.github.fernbyte2.pomora.data.db.TaskDao
import io.github.fernbyte2.pomora.data.model.SessionStatus
import io.github.fernbyte2.pomora.data.model.Task
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TimerSessionWriterTest {

    private lateinit var db: AppDatabase
    private lateinit var taskDao: TaskDao
    private lateinit var sessionDao: SessionDao
    private lateinit var writer: TimerSessionWriter

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            AppDatabase::class.java
        ).build()
        taskDao = db.taskDao()
        sessionDao = db.sessionDao()
        writer = TimerSessionWriter(TaskRepository(taskDao), SessionRepository(sessionDao))
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun recordCompletedWork_writesSessionAndIncrementsTask() = runBlocking {
        val taskId = taskDao.insert(Task(title = "写阶段 3"))
        val startedAt = 1_700_000_000_000L
        val completedAt = startedAt + 25 * 60_000L

        writer.recordCompletedWork(
            taskId = taskId,
            startedAt = startedAt,
            durationMillis = 25 * 60_000L,
            completedAt = completedAt
        )

        val sessions = sessionDao.getAll()
        assertEquals(1, sessions.size)
        val session = sessions.first()
        assertEquals(taskId, session.taskId)
        assertEquals(SessionStatus.COMPLETED, session.status)
        assertEquals(25, session.durationMinutes)
        assertEquals(startedAt, session.startTime)
        assertEquals(completedAt, session.completedAt)
        assertEquals(1, taskDao.getById(taskId)!!.completedPomodoros)
    }

    @Test
    fun recordCompletedWork_withoutTask_stillWritesSession() = runBlocking {
        writer.recordCompletedWork(
            taskId = null,
            startedAt = 1_000L,
            durationMillis = 25 * 60_000L,
            completedAt = 2_000L
        )

        val sessions = sessionDao.getAll()
        assertEquals(1, sessions.size)
        assertNull(sessions.first().taskId)
    }

    @Test
    fun recordAbandonedWork_belowOneMinute_isIgnored() = runBlocking {
        writer.recordAbandonedWork(taskId = null, startedAt = 1_000L, elapsedMillis = 30_000L)

        assertTrue(sessionDao.getAll().isEmpty())
    }

    @Test
    fun recordAbandonedWork_recordsCancelledSession() = runBlocking {
        val startedAt = 1_700_000_000_000L

        writer.recordAbandonedWork(
            taskId = null,
            startedAt = startedAt,
            elapsedMillis = 3 * 60_000L
        )

        val sessions = sessionDao.getAll()
        assertEquals(1, sessions.size)
        assertEquals(SessionStatus.CANCELLED, sessions.first().status)
        assertEquals(3, sessions.first().durationMinutes)
        assertNull(sessions.first().completedAt)
    }
}

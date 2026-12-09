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
import org.junit.Assert.assertFalse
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

    /**
     * 到点这件事有两条路径可能同时到（协程 tick 与 AlarmManager 广播）。
     *
     * 同一个 `completionKey` 写两次只能落一条，而且任务的番茄数只加 1 ——
     * 否则用户会看到「练了半小时，番茄数 +2」这种荒唐结果。
     */
    @Test
    fun recordCompletedWork_sameCompletionKeyTwice_insertsOnceAndIncrementsTaskOnce() = runBlocking {
        val taskId = taskDao.insert(Task(title = "幂等专注"))
        val startedAt = 1_700_000_000_000L
        val completedAt = startedAt + 25 * 60_000L

        val first = writer.recordCompletedWork(
            taskId = taskId,
            startedAt = startedAt,
            durationMillis = 25 * 60_000L,
            completedAt = completedAt,
            completionKey = "phase-instance-1",
        )
        val second = writer.recordCompletedWork(
            taskId = taskId,
            startedAt = startedAt,
            durationMillis = 25 * 60_000L,
            completedAt = completedAt,
            completionKey = "phase-instance-1",
        )

        assertTrue(first)
        assertFalse(second)
        assertEquals(1, sessionDao.getAll().size)
        assertEquals(1, taskDao.getById(taskId)!!.completedPomodoros)
    }

    /** 同一阶段实例不可能既记完成又记放弃：唯一索引让后到的那条安静地被挡下。 */
    @Test
    fun recordCancelledThenCompleted_sameCompletionKey_areMutuallyExclusive() = runBlocking {
        val startedAt = 1_700_000_000_000L
        val key = "phase-instance-2"

        val cancelled = writer.recordAbandonedWork(
            taskId = null,
            startedAt = startedAt,
            elapsedMillis = 3 * 60_000L,
            completionKey = key,
        )
        val completed = writer.recordCompletedWork(
            taskId = null,
            startedAt = startedAt,
            durationMillis = 25 * 60_000L,
            completedAt = startedAt + 25 * 60_000L,
            completionKey = key,
        )

        assertTrue(cancelled)
        assertFalse(completed)
        val sessions = sessionDao.getAll()
        assertEquals(1, sessions.size)
        assertEquals(SessionStatus.CANCELLED, sessions.first().status)
    }

    /** 关联任务在计时途中被删：会话仍要落库（外键 SET_NULL 不应把整条记录带走）。 */
    @Test
    fun recordCompletedWork_deletedTask_fallsBackToNullTaskIdWithoutLosingSession() = runBlocking {
        val taskId = taskDao.insert(Task(title = "会被删掉的任务"))
        taskDao.deleteById(taskId)

        val inserted = writer.recordCompletedWork(
            taskId = taskId,
            startedAt = 1_700_000_000_000L,
            durationMillis = 25 * 60_000L,
            completedAt = 1_700_001_500_000L,
            completionKey = "phase-instance-3",
        )

        assertTrue(inserted)
        val sessions = sessionDao.getAll()
        assertEquals(1, sessions.size)
        assertNull(sessions.first().taskId)
        assertEquals(SessionStatus.COMPLETED, sessions.first().status)
    }
}

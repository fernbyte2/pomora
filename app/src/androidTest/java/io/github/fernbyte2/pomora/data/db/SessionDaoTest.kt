package io.github.fernbyte2.pomora.data.db

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.fernbyte2.pomora.data.model.PomoraSession
import io.github.fernbyte2.pomora.data.model.SessionPhase
import io.github.fernbyte2.pomora.data.model.SessionStatus
import io.github.fernbyte2.pomora.data.model.Task
import io.github.fernbyte2.pomora.util.DateTimeUtils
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
class SessionDaoTest {

    private lateinit var db: AppDatabase
    private lateinit var sessionDao: SessionDao
    private lateinit var taskDao: TaskDao

    private val dayMillis = 24 * 60 * 60 * 1000L

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            AppDatabase::class.java
        ).build()
        sessionDao = db.sessionDao()
        taskDao = db.taskDao()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun insertAndGetAll_keepsStatusAndTimestamps() = runBlocking {
        val start = 1_700_000_000_000L
        val id = sessionDao.insert(
            PomoraSession(
                taskId = null,
                startTime = start,
                durationMinutes = 25,
                status = SessionStatus.COMPLETED,
                completedAt = start + 25 * 60_000L
            )
        )

        val sessions = sessionDao.getAll()
        assertEquals(1, sessions.size)
        val session = sessions.first { it.id == id }
        assertEquals(SessionStatus.COMPLETED, session.status)
        assertEquals(25, session.durationMinutes)
        assertEquals(start, session.startTime)
        assertEquals(start + 25 * 60_000L, session.completedAt)
    }

    @Test
    fun getByDateRange_filtersByStartTime() = runBlocking {
        val base = 1_700_000_000_000L
        sessionDao.insert(PomoraSession(startTime = base, status = SessionStatus.COMPLETED))
        sessionDao.insert(PomoraSession(startTime = base + dayMillis, status = SessionStatus.COMPLETED))

        val today = sessionDao.getByDateRange(base, base + dayMillis)

        assertEquals(1, today.size)
        assertEquals(base, today[0].startTime)
    }

    @Test
    fun getTodayCount_countsOnlyCompletedSessionsWithinDay() = runBlocking {
        val now = 1_700_000_000_000L
        val startOfDay = DateTimeUtils.startOfDay(now)
        val endOfDay = DateTimeUtils.endOfDay(now) + 1

        sessionDao.insert(PomoraSession(startTime = startOfDay + 1_000L, status = SessionStatus.COMPLETED))
        sessionDao.insert(PomoraSession(startTime = startOfDay + 2_000L, status = SessionStatus.COMPLETED))
        sessionDao.insert(PomoraSession(startTime = startOfDay + 3_000L, status = SessionStatus.CANCELLED))
        sessionDao.insert(PomoraSession(startTime = startOfDay - dayMillis, status = SessionStatus.COMPLETED))

        val completedToday =
            sessionDao.getTodayCount(SessionStatus.COMPLETED, SessionPhase.WORK, startOfDay, endOfDay)
        val cancelledToday =
            sessionDao.getTodayCount(SessionStatus.CANCELLED, SessionPhase.WORK, startOfDay, endOfDay)

        assertEquals(2, completedToday)
        assertEquals(1, cancelledToday)
    }

    @Test
    fun deletingTask_setsSessionTaskIdToNull() = runBlocking {
        val taskId = taskDao.insert(Task(title = "关联任务"))
        val sessionId = sessionDao.insert(
            PomoraSession(taskId = taskId, status = SessionStatus.COMPLETED)
        )

        taskDao.deleteById(taskId)

        val session = sessionDao.getAll().first { it.id == sessionId }
        assertNull(session.taskId)
    }

    @Test
    fun countInRange_countsOnlyCompletedInRange() = runBlocking {
        val base = 1_700_000_000_000L
        sessionDao.insert(PomoraSession(startTime = base + 1_000L, status = SessionStatus.COMPLETED))
        sessionDao.insert(PomoraSession(startTime = base + 2_000L, status = SessionStatus.COMPLETED))
        sessionDao.insert(PomoraSession(startTime = base + 3_000L, status = SessionStatus.CANCELLED))
        sessionDao.insert(PomoraSession(startTime = base + dayMillis, status = SessionStatus.COMPLETED))
        // 休息阶段也落库，但不应被算进「专注了几个番茄」。
        sessionDao.insert(
            PomoraSession(
                startTime = base + 4_000L,
                status = SessionStatus.COMPLETED,
                phase = SessionPhase.BREAK
            )
        )

        val count = sessionDao.countInRange(SessionStatus.COMPLETED, SessionPhase.WORK, base, base + dayMillis)

        assertEquals(2, count)
    }

    @Test
    fun focusByTaskInRange_aggregatesActiveArchivedDeletedAndUnlinkedAccurately() = runBlocking {
        val base = 1_700_000_000_000L
        val from = base
        val to = base + dayMillis

        val activeTaskId = taskDao.insert(Task(title = "活跃任务", targetPomodoros = 4))
        val archivedTaskId = taskDao.insert(Task(title = "归档任务", isArchived = true))
        val deletedTaskId = taskDao.insert(Task(title = "待删除任务"))

        // 活跃任务：25 + 30 = 55 分钟（2 次）
        sessionDao.insert(PomoraSession(taskId = activeTaskId, startTime = base + 1_000L, durationMinutes = 25, status = SessionStatus.COMPLETED, phase = SessionPhase.WORK))
        sessionDao.insert(PomoraSession(taskId = activeTaskId, startTime = base + 2_000L, durationMinutes = 30, status = SessionStatus.COMPLETED, phase = SessionPhase.WORK))
        // 活跃任务的休息与放弃（必须排除）
        sessionDao.insert(PomoraSession(taskId = activeTaskId, startTime = base + 3_000L, durationMinutes = 5, status = SessionStatus.COMPLETED, phase = SessionPhase.BREAK))
        sessionDao.insert(PomoraSession(taskId = activeTaskId, startTime = base + 4_000L, durationMinutes = 10, status = SessionStatus.CANCELLED, phase = SessionPhase.WORK))
        // 区间之外（必须排除）
        sessionDao.insert(PomoraSession(taskId = activeTaskId, startTime = base - 1_000L, durationMinutes = 99, status = SessionStatus.COMPLETED, phase = SessionPhase.WORK))

        // 归档任务：40 分钟（1 次），必须保留历史且带 isArchived = true
        sessionDao.insert(PomoraSession(taskId = archivedTaskId, startTime = base + 5_000L, durationMinutes = 40, status = SessionStatus.COMPLETED, phase = SessionPhase.WORK))

        // 已删除任务（20 分钟）+ 未关联任务（15 分钟） -> 统一归入 taskId == null（35 分钟，2 次）
        sessionDao.insert(PomoraSession(taskId = deletedTaskId, startTime = base + 6_000L, durationMinutes = 20, status = SessionStatus.COMPLETED, phase = SessionPhase.WORK))
        sessionDao.insert(PomoraSession(taskId = null, startTime = base + 7_000L, durationMinutes = 15, status = SessionStatus.COMPLETED, phase = SessionPhase.WORK))
        taskDao.deleteById(deletedTaskId)

        val byTask = sessionDao.focusByTaskInRange(
            status = SessionStatus.COMPLETED,
            phase = SessionPhase.WORK,
            from = from,
            to = to,
        )
        val rangeTotal = sessionDao.sumMinutes(
            status = SessionStatus.COMPLETED,
            phase = SessionPhase.WORK,
            from = from,
            to = to,
        )

        assertEquals(3, byTask.size)
        // 按时长降序：55 -> 40 -> 35
        assertEquals(activeTaskId, byTask[0].taskId)
        assertEquals("活跃任务", byTask[0].taskTitle)
        assertFalse(byTask[0].isArchived)
        assertEquals(55, byTask[0].totalMinutes)
        assertEquals(2, byTask[0].completedCount)

        assertEquals(archivedTaskId, byTask[1].taskId)
        assertEquals("归档任务", byTask[1].taskTitle)
        assertTrue(byTask[1].isArchived)
        assertEquals(40, byTask[1].totalMinutes)
        assertEquals(1, byTask[1].completedCount)

        assertNull(byTask[2].taskId)
        assertNull(byTask[2].taskTitle)
        assertFalse(byTask[2].isArchived)
        assertEquals(35, byTask[2].totalMinutes)
        assertEquals(2, byTask[2].completedCount)

        // 各任务分项时长之和必须 100% 等于区间总专注时长。
        assertEquals(rangeTotal, byTask.sumOf { it.totalMinutes })

        // 全历史版本包含区间外的 99 分钟。
        val allByTask = sessionDao.focusByTaskAll(SessionStatus.COMPLETED, SessionPhase.WORK)
        assertEquals(154, allByTask.first { it.taskId == activeTaskId }.totalMinutes)
    }

    @Test
    fun deleteAll_clearsHistory() = runBlocking {
        sessionDao.insert(PomoraSession(status = SessionStatus.COMPLETED))
        sessionDao.insert(PomoraSession(status = SessionStatus.CANCELLED))

        sessionDao.deleteAll()

        assertEquals(0, sessionDao.getAll().size)
    }
}

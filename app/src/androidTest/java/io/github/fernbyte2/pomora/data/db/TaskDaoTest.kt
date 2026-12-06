package io.github.fernbyte2.pomora.data.db

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.fernbyte2.pomora.data.model.Task
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TaskDaoTest {

    private lateinit var db: AppDatabase
    private lateinit var dao: TaskDao

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            AppDatabase::class.java
        ).build()
        dao = db.taskDao()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun insertAndGetById_assignsIdAndDefaults() = runBlocking {
        val id = dao.insert(Task(title = "写代码", description = "阶段 2 数据层"))

        val task = dao.getById(id)
        assertNotNull(task)
        assertEquals("写代码", task!!.title)
        assertEquals("阶段 2 数据层", task.description)
        assertEquals(0, task.completedPomodoros)
        assertTrue(task.isActive)
    }

    @Test
    fun getAll_returnsNewestFirst() = runBlocking {
        dao.insert(Task(title = "旧任务", createdAt = 1_000L))
        dao.insert(Task(title = "新任务", createdAt = 2_000L))

        val tasks = dao.getAll()
        assertEquals(2, tasks.size)
        assertEquals("新任务", tasks[0].title)
        assertEquals("旧任务", tasks[1].title)
    }

    @Test
    fun update_changesFieldsAndReturnsAffectedRows() = runBlocking {
        val id = dao.insert(Task(title = "原标题"))
        val original = dao.getById(id)!!

        val rows = dao.update(original.copy(title = "新标题", completedPomodoros = 3))

        assertEquals(1, rows)
        val updated = dao.getById(id)!!
        assertEquals("新标题", updated.title)
        assertEquals(3, updated.completedPomodoros)
    }

    @Test
    fun deleteById_removesRow() = runBlocking {
        val id = dao.insert(Task(title = "待删除"))

        assertEquals(1, dao.deleteById(id))
        assertNull(dao.getById(id))
        assertEquals(0, dao.getAll().size)
    }

    @Test
    fun deleteEntity_removesRow() = runBlocking {
        val id = dao.insert(Task(title = "待删除"))
        val task = dao.getById(id)!!

        assertEquals(1, dao.delete(task))
        assertNull(dao.getById(id))
    }

    @Test
    fun incrementCompletedPomodoros_addsOnePerCall() = runBlocking {
        val id = dao.insert(Task(title = "累计"))

        dao.incrementCompletedPomodoros(id)
        dao.incrementCompletedPomodoros(id)

        assertEquals(2, dao.getById(id)!!.completedPomodoros)
    }

    @Test
    fun setActive_togglesFlag() = runBlocking {
        val id = dao.insert(Task(title = "归档"))

        dao.setActive(id, false)

        val task = dao.getById(id)!!
        assertFalse(task.isActive)
    }

    @Test
    fun observeAll_emitsOnInsert() = runBlocking {
        dao.insert(Task(title = "观察者"))

        val tasks = dao.observeAll().first()
        assertEquals(1, tasks.size)
        assertEquals("观察者", tasks[0].title)
    }
}

package io.github.fernbyte2.pomora.data.db

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.fernbyte2.pomora.data.repository.TimerPlanRepository
import io.github.fernbyte2.pomora.util.TimerConfig
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TimerPlanDaoTest {

    private lateinit var db: AppDatabase
    private lateinit var repository: TimerPlanRepository

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            AppDatabase::class.java,
        ).build()
        repository = TimerPlanRepository(db.timerPlanDao())
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun ensureDefaultPlan_createsOnceFromExistingConfig() = runBlocking {
        val config = TimerConfig(
            workMillis = 35 * 60_000L,
            shortBreakMillis = 7 * 60_000L,
            longBreakMillis = 20 * 60_000L,
            longBreakInterval = 3,
        )

        val first = repository.ensureDefaultPlan("标准番茄", config)
        val second = repository.ensureDefaultPlan("不会重复建", TimerConfig())

        assertEquals(1, first.size)
        assertEquals(1, second.size)
        assertEquals("标准番茄", second.first().name)
        assertEquals(35, second.first().workMinutes)
        assertEquals(7, second.first().shortBreakMinutes)
        assertEquals(20, second.first().longBreakMinutes)
        assertEquals(3, second.first().longBreakInterval)
    }

    @Test
    fun crudAndDeleteIfNotLast_keepsAtLeastOnePlan() = runBlocking {
        val p1 = repository.create("标准番茄", 25, 5, 15, 4)
        val p2 = repository.create("深度工作", 50, 10, 25, 3)

        repository.update(p2.copy(name = "超深度工作", workMinutes = 60))
        val updated = repository.getById(p2.id)
        assertEquals("超深度工作", updated?.name)
        assertEquals(60, updated?.workMinutes)

        // 删除第二套成功，但尝试删掉最后一套必须被拒绝。
        assertTrue(repository.deleteIfNotLast(p2.id))
        assertEquals(1, repository.count())
        assertFalse(repository.deleteIfNotLast(p1.id))
        assertEquals(1, repository.count())
    }
}

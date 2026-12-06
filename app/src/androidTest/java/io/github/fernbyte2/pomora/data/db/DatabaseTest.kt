package io.github.fernbyte2.pomora.data.db

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.fernbyte2.pomora.data.model.Task
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 验证真实文件数据库（非 in-memory）也能创建、读写：
 * 覆盖 AppDatabase.get() 单例 + Room 代码生成是否正常。
 */
@RunWith(AndroidJUnit4::class)
class DatabaseTest {

    @After
    fun tearDown() = runBlocking {
        AppDatabase.get(ApplicationProvider.getApplicationContext()).clearAllTables()
    }

    @Test
    fun fileDatabase_opensAndPersistsRows() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = AppDatabase.get(context)

        db.taskDao().insert(Task(title = "真实数据库"))
        val tasks = db.taskDao().getAll()

        assertTrue(tasks.any { it.title == "真实数据库" })
    }
}

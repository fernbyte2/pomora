package io.github.fernbyte2.pomora.data.db

import android.database.sqlite.SQLiteConstraintException
import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Room 迁移测试。
 *
 * `app/schemas/…` 已通过 `sourceSets.androidTest.assets` 打进测试 APK，
 * `MigrationTestHelper` 靠它把「历史版本的真实建表语句」还原出来 ——
 * 手写 CREATE TABLE 去比对，测的只是我自己的想象。
 *
 * 最关键的一条：`runMigrationsAndValidate` 会拿迁移后的实际 schema 与
 * `3.json` 逐字段（含索引名、唯一性）比对，任何一处不一致都会当场失败。
 */
@RunWith(AndroidJUnit4::class)
class MigrationTest {

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        AppDatabase::class.java,
    )

    @Test
    fun migrate1To2_backfillsPhaseAsWork() {
        helper.createDatabase(TEST_DB, 1).use { db ->
            db.execSQL(
                "INSERT INTO tasks (id, title, description, created_at, completed_pomodoros, is_active) " +
                    "VALUES (1, '写文档', 'v1.0.2', 1700000000000, 2, 1)"
            )
            db.execSQL(
                "INSERT INTO sessions (id, task_id, start_time, duration_minutes, status, completed_at) " +
                    "VALUES (10, 1, 1700000000000, 25, 'COMPLETED', 1700001500000)"
            )
        }

        val migrated = helper.runMigrationsAndValidate(
            TEST_DB,
            2,
            true,
            Migrations.MIGRATION_1_2,
        )

        migrated.query("SELECT phase FROM sessions WHERE id = 10").use { cursor ->
            assertTrue(cursor.moveToFirst())
            // 老数据只记过专注，补默认值不能凭空多出休息时长。
            assertEquals("WORK", cursor.getString(0))
        }
    }

    @Test
    fun migrate2To3_addsNullableCompletionKeyAndIndexes() {
        helper.createDatabase(TEST_DB, 2).use { db ->
            for (id in 1..2) {
                db.execSQL(
                    "INSERT INTO sessions (id, task_id, start_time, duration_minutes, status, completed_at, phase) " +
                        "VALUES ($id, NULL, 17000000000$id, 25, 'COMPLETED', 17000015000$id, 'WORK')"
                )
            }
        }

        val migrated = helper.runMigrationsAndValidate(
            TEST_DB,
            3,
            true,
            Migrations.MIGRATION_2_3,
        )

        // 历史记录全部为 NULL，且多条 NULL 能共存（SQLite 的唯一索引不约束 NULL）。
        migrated.query("SELECT COUNT(*) FROM sessions WHERE completion_key IS NULL").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals(2, cursor.getInt(0))
        }

        // Room 的 schema 校验不检查索引是否存在，这里单独确认索引真的建出来了。
        migrated.query(
            "SELECT name FROM sqlite_master WHERE type = 'index' AND name IN " +
                "('index_sessions_completion_key', 'index_sessions_status_start_time')"
        ).use { cursor ->
            val names = buildSet {
                while (cursor.moveToNext()) add(cursor.getString(0))
            }
            assertEquals(
                setOf("index_sessions_completion_key", "index_sessions_status_start_time"),
                names,
            )
        }

        // 非空幂等键唯一：同一个阶段实例不可能落两条。
        migrated.execSQL("UPDATE sessions SET completion_key = 'instance-a' WHERE id = 1")
        val rejected = runCatching {
            migrated.execSQL(
                "INSERT INTO sessions (id, task_id, start_time, duration_minutes, status, " +
                    "completed_at, phase, completion_key) " +
                    "VALUES (99, NULL, 1700000009999, 25, 'COMPLETED', 1700001509999, 'WORK', 'instance-a')"
            )
        }.exceptionOrNull()
        assertTrue(
            "重复 completion_key 必须被唯一索引拒绝，实际：$rejected",
            rejected is SQLiteConstraintException,
        )
    }

    @Test
    fun migrate1To3_fullChain_keepsOldDataIntact() {
        helper.createDatabase(TEST_DB, 1).use { db ->
            db.execSQL(
                "INSERT INTO tasks (id, title, description, created_at, completed_pomodoros, is_active) " +
                    "VALUES (1, '写文档', 'v1.0.2', 1700000000000, 2, 1)"
            )
            db.execSQL(
                "INSERT INTO sessions (id, task_id, start_time, duration_minutes, status, completed_at) " +
                    "VALUES (10, 1, 1700000000000, 25, 'COMPLETED', 1700001500000)"
            )
            db.execSQL(
                "INSERT INTO sessions (id, task_id, start_time, duration_minutes, status, completed_at) " +
                    "VALUES (11, NULL, 1700002000000, 5, 'CANCELLED', NULL)"
            )
        }

        val migrated = helper.runMigrationsAndValidate(
            TEST_DB,
            3,
            true,
            Migrations.MIGRATION_1_2,
            Migrations.MIGRATION_2_3,
        )

        migrated.query(
            "SELECT id, task_id, duration_minutes, status, phase, completion_key " +
                "FROM sessions ORDER BY id"
        ).use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals(10L, cursor.getLong(0))
            assertEquals(1L, cursor.getLong(1))
            assertEquals(25, cursor.getInt(2))
            assertEquals("COMPLETED", cursor.getString(3))
            assertEquals("WORK", cursor.getString(4))
            assertTrue(cursor.isNull(5))

            assertTrue(cursor.moveToNext())
            assertEquals(11L, cursor.getLong(0))
            assertTrue(cursor.isNull(1))
            assertEquals("CANCELLED", cursor.getString(3))
            assertTrue(cursor.isNull(5))
            assertEquals(2, cursor.count)
        }

        migrated.query("SELECT title, completed_pomodoros FROM tasks WHERE id = 1").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("写文档", cursor.getString(0))
            assertEquals(2, cursor.getInt(1))
        }
    }

    @Test
    fun migrate3To4_addsTargetPomodorosAndIsArchivedWithDefaults() {
        helper.createDatabase(TEST_DB, 3).use { db ->
            db.execSQL(
                "INSERT INTO tasks (id, title, description, created_at, completed_pomodoros, is_active) " +
                    "VALUES (1, '旧任务', 'v1.3.0', 1700000000000, 3, 1)"
            )
        }

        val migrated = helper.runMigrationsAndValidate(
            TEST_DB,
            4,
            true,
            Migrations.MIGRATION_3_4,
        )

        migrated.query(
            "SELECT title, completed_pomodoros, target_pomodoros, is_archived FROM tasks WHERE id = 1"
        ).use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("旧任务", cursor.getString(0))
            assertEquals(3, cursor.getInt(1))
            assertEquals(0, cursor.getInt(2))
            assertEquals(0, cursor.getInt(3))
        }
    }

    @Test
    fun migrate1To4_fullChain_keepsOldDataIntact() {
        helper.createDatabase(TEST_DB, 1).use { db ->
            db.execSQL(
                "INSERT INTO tasks (id, title, description, created_at, completed_pomodoros, is_active) " +
                    "VALUES (1, '全链路任务', 'v1.0.2', 1700000000000, 5, 1)"
            )
            db.execSQL(
                "INSERT INTO sessions (id, task_id, start_time, duration_minutes, status, completed_at) " +
                    "VALUES (10, 1, 1700000000000, 25, 'COMPLETED', 1700001500000)"
            )
        }

        val migrated = helper.runMigrationsAndValidate(
            TEST_DB,
            4,
            true,
            Migrations.MIGRATION_1_2,
            Migrations.MIGRATION_2_3,
            Migrations.MIGRATION_3_4,
        )

        migrated.query(
            "SELECT title, completed_pomodoros, target_pomodoros, is_archived FROM tasks WHERE id = 1"
        ).use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("全链路任务", cursor.getString(0))
            assertEquals(5, cursor.getInt(1))
            assertEquals(0, cursor.getInt(2))
            assertEquals(0, cursor.getInt(3))
        }

        migrated.query(
            "SELECT id, task_id, duration_minutes, status, phase, completion_key FROM sessions WHERE id = 10"
        ).use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals(10L, cursor.getLong(0))
            assertEquals(1L, cursor.getLong(1))
            assertEquals(25, cursor.getInt(2))
            assertEquals("COMPLETED", cursor.getString(3))
            assertEquals("WORK", cursor.getString(4))
            assertTrue(cursor.isNull(5))
        }
    }

    @Test
    fun migrate4To5_createsTimerPlansTable() {
        helper.createDatabase(TEST_DB, 4).use { db ->
            db.execSQL(
                "INSERT INTO tasks (id, title, description, created_at, completed_pomodoros, is_active, target_pomodoros, is_archived) " +
                    "VALUES (1, '已有任务', 'v1.4.0', 1700000000000, 3, 1, 5, 0)"
            )
        }

        val migrated = helper.runMigrationsAndValidate(
            TEST_DB,
            5,
            true,
            Migrations.MIGRATION_4_5,
        )

        migrated.execSQL(
            "INSERT INTO timer_plans (id, name, work_minutes, short_break_minutes, long_break_minutes, long_break_interval, created_at) " +
                "VALUES (1, '标准番茄', 25, 5, 15, 4, 1700000000000)"
        )
        migrated.query("SELECT name, work_minutes, long_break_interval FROM timer_plans WHERE id = 1").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("标准番茄", cursor.getString(0))
            assertEquals(25, cursor.getInt(1))
            assertEquals(4, cursor.getInt(2))
        }
    }

    @Test
    fun migrate1To5_fullChain_keepsOldDataIntact() {
        helper.createDatabase(TEST_DB, 1).use { db ->
            db.execSQL(
                "INSERT INTO tasks (id, title, description, created_at, completed_pomodoros, is_active) " +
                    "VALUES (1, '五代全链任务', 'v1.0.2', 1700000000000, 4, 1)"
            )
            db.execSQL(
                "INSERT INTO sessions (id, task_id, start_time, duration_minutes, status, completed_at) " +
                    "VALUES (10, 1, 1700000000000, 25, 'COMPLETED', 1700001500000)"
            )
        }

        val migrated = helper.runMigrationsAndValidate(
            TEST_DB,
            5,
            true,
            Migrations.MIGRATION_1_2,
            Migrations.MIGRATION_2_3,
            Migrations.MIGRATION_3_4,
            Migrations.MIGRATION_4_5,
        )

        migrated.query(
            "SELECT title, completed_pomodoros, target_pomodoros, is_archived FROM tasks WHERE id = 1"
        ).use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("五代全链任务", cursor.getString(0))
            assertEquals(4, cursor.getInt(1))
            assertEquals(0, cursor.getInt(2))
            assertEquals(0, cursor.getInt(3))
        }

        migrated.query("SELECT COUNT(*) FROM timer_plans").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals(0, cursor.getInt(0))
        }
    }

    private companion object {
        const val TEST_DB = "pomora-migration-test.db"
    }
}

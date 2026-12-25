package io.github.fernbyte2.pomora.data.db

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * 数据库迁移。
 *
 * 1 → 2：会话表补一列 `phase`（WORK / BREAK）。
 * 老数据全部当成 WORK —— 阶段 11 之前只记专注，这样补默认值不会凭空多出休息时长。
 *
 * 2 → 3：会话表补一列 `completion_key`（幂等键）与两条索引。
 * 索引名必须与 Room 自动生成的完全一致（见 `schemas/…/3.json`），否则迁移完成后
 * 的 `validateMigration` 会判定 schema 不匹配而直接崩溃。
 *
 * 3 → 4：任务表补两列 `target_pomodoros`（默认 0）与 `is_archived`（默认 0）。
 *
 * 4 → 5：新增 `timer_plans` 表用于多套计时方案预设，老用户首次启动时按既有 DataStore
 * 时长配置自动生成默认方案，保持原有行为完全一致。
 */
object Migrations {

    val MIGRATION_1_2 = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "ALTER TABLE sessions ADD COLUMN phase TEXT NOT NULL DEFAULT 'WORK'"
            )
        }
    }

    val MIGRATION_2_3 = object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
            // 允许 NULL：历史记录与 v1 备份都没有这个键，唯一索引对 NULL 不做互斥。
            db.execSQL("ALTER TABLE sessions ADD COLUMN completion_key TEXT")
            db.execSQL(
                "CREATE UNIQUE INDEX IF NOT EXISTS `index_sessions_completion_key` " +
                    "ON `sessions` (`completion_key`)"
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_sessions_status_start_time` " +
                    "ON `sessions` (`status`, `start_time`)"
            )
        }
    }

    val MIGRATION_3_4 = object : Migration(3, 4) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "ALTER TABLE tasks ADD COLUMN target_pomodoros INTEGER NOT NULL DEFAULT 0"
            )
            db.execSQL(
                "ALTER TABLE tasks ADD COLUMN is_archived INTEGER NOT NULL DEFAULT 0"
            )
        }
    }

    val MIGRATION_4_5 = object : Migration(4, 5) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `timer_plans` (" +
                    "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`name` TEXT NOT NULL, " +
                    "`work_minutes` INTEGER NOT NULL, " +
                    "`short_break_minutes` INTEGER NOT NULL, " +
                    "`long_break_minutes` INTEGER NOT NULL, " +
                    "`long_break_interval` INTEGER NOT NULL, " +
                    "`created_at` INTEGER NOT NULL)"
            )
        }
    }
}

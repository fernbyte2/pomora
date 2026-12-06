package io.github.fernbyte2.pomora.data.db

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * 数据库迁移。
 *
 * 1 → 2：会话表补一列 `phase`（WORK / BREAK）。
 * 老数据全部当成 WORK —— 阶段 11 之前只记专注，这样补默认值不会凭空多出休息时长。
 */
object Migrations {

    val MIGRATION_1_2 = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "ALTER TABLE sessions ADD COLUMN phase TEXT NOT NULL DEFAULT 'WORK'"
            )
        }
    }
}

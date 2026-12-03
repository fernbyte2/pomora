package com.david.pomodoro.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import com.david.pomodoro.data.model.PomodoroSession
import com.david.pomodoro.data.model.Task

@Database(
    entities = [Task::class, PomodoroSession::class],
    version = 2,
    exportSchema = true
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {

    abstract fun taskDao(): TaskDao

    abstract fun sessionDao(): SessionDao

    companion object {
        private const val DB_NAME = "pomodoro.db"

        @Volatile
        private var instance: AppDatabase? = null

        fun get(context: Context): AppDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    DB_NAME
                )
                    .addMigrations(Migrations.MIGRATION_1_2)
                    .build()
                    .also { instance = it }
            }
    }
}

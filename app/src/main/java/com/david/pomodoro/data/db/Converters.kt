package com.david.pomodoro.data.db

import androidx.room.TypeConverter
import com.david.pomodoro.data.model.SessionPhase
import com.david.pomodoro.data.model.SessionStatus

/** Room 类型转换器。 */
class Converters {

    @TypeConverter
    fun fromSessionStatus(status: SessionStatus): String = status.name

    @TypeConverter
    fun toSessionStatus(value: String): SessionStatus = SessionStatus.valueOf(value)

    @TypeConverter
    fun fromSessionPhase(phase: SessionPhase): String = phase.name

    @TypeConverter
    fun toSessionPhase(value: String): SessionPhase =
        runCatching { SessionPhase.valueOf(value) }.getOrDefault(SessionPhase.WORK)
}

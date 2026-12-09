package io.github.fernbyte2.pomora.timer

import io.github.fernbyte2.pomora.util.TimerPhase
import io.github.fernbyte2.pomora.util.TimerStatus
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 快照的序列化契约。
 *
 * 这一层最容易在升级时悄悄炸掉：某个字段忘了默认值、或者老版本写进去的快照缺字段，
 * 恢复就会从「续跑」退化成「从零开始」甚至冷启动崩溃。所以这里既验证全字段无损往返，
 * 也把「缺字段」「多未知字段」这两种真实会遇到的情况单独钉住。
 */
class ActiveTimerSnapshotSerializationTest {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private fun fullSnapshot() = ActiveTimerSnapshot(
        phase = TimerPhase.LONG_BREAK,
        status = TimerStatus.PAUSED,
        remainingMillis = 42_000L,
        workMillis = 25 * 60_000L,
        shortBreakMillis = 5 * 60_000L,
        longBreakMillis = 15 * 60_000L,
        longBreakInterval = 4,
        completedWorkSessions = 3,
        taskId = 7L,
        taskTitle = "写任务书",
        phaseStartedAtWall = 1_700_000_000_000L,
        phaseInstanceId = "0f0e6d2a-1f5e-4f7f-9c1e-3e8b2f1d4a55",
        elapsedDeadline = 123_456L,
        wallDeadline = 1_700_000_042_000L,
        bootCount = 11,
        alarmRinging = true,
        completedPhase = TimerPhase.WORK,
        savedAtWall = 1_700_000_010_000L,
    )

    @Test
    fun encodeAndDecode_roundTripsEveryField() {
        val original = fullSnapshot()
        val text = json.encodeToString(ActiveTimerSnapshot.serializer(), original)
        val decoded = json.decodeFromString(ActiveTimerSnapshot.serializer(), text)

        assertEquals(original, decoded)
    }

    @Test
    fun decode_withoutOptionalFields_usesDefaults() {
        // 模拟更早版本写下的快照：只有必填字段，没有任何 v1 后期加入的可选字段。
        val minimal = """
            {
              "phase": "WORK",
              "status": "RUNNING",
              "remainingMillis": 60000,
              "workMillis": 1500000,
              "shortBreakMillis": 300000,
              "longBreakMillis": 900000,
              "longBreakInterval": 4,
              "completedWorkSessions": 0,
              "phaseStartedAtWall": 1700000000000,
              "phaseInstanceId": "abc",
              "savedAtWall": 1700000000000
            }
        """.trimIndent()

        val decoded = json.decodeFromString(ActiveTimerSnapshot.serializer(), minimal)

        assertEquals(ActiveTimerSnapshot.CURRENT_SCHEMA_VERSION, decoded.schemaVersion)
        assertNull(decoded.taskId)
        assertNull(decoded.taskTitle)
        assertNull(decoded.elapsedDeadline)
        assertNull(decoded.wallDeadline)
        assertEquals(-1, decoded.bootCount)
        assertEquals(false, decoded.alarmRinging)
        assertNull(decoded.completedPhase)
    }

    @Test
    fun decode_withUnknownFutureFields_isForwardCompatible() {
        val payload = """
            {
              "schemaVersion": 1,
              "phase": "SHORT_BREAK",
              "status": "IDLE",
              "remainingMillis": 300000,
              "workMillis": 1500000,
              "shortBreakMillis": 300000,
              "longBreakMillis": 900000,
              "longBreakInterval": 4,
              "completedWorkSessions": 2,
              "phaseStartedAtWall": 1700000000000,
              "phaseInstanceId": "abc",
              "savedAtWall": 1700000000000,
              "futureExperimentFlag": true,
              "nested": { "a": 1 }
            }
        """.trimIndent()

        val decoded = json.decodeFromString(ActiveTimerSnapshot.serializer(), payload)

        assertEquals(TimerPhase.SHORT_BREAK, decoded.phase)
        assertEquals(2, decoded.completedWorkSessions)
    }

    @Test
    fun toTimerConfig_clampsCorruptedValues() {
        // 脏快照里出现 0 毫秒或 99 轮间隔时，不能让它直接把计时器搞成「0 秒一轮」。
        val corrupted = fullSnapshot().copy(
            workMillis = 0L,
            shortBreakMillis = -5L,
            longBreakMillis = 0L,
            longBreakInterval = 99,
        )
        val config = corrupted.toTimerConfig()

        assertTrue(config.workMillis >= 1_000L)
        assertTrue(config.shortBreakMillis >= 1_000L)
        assertTrue(config.longBreakMillis >= 1_000L)
        assertEquals(12, config.longBreakInterval)
    }
}

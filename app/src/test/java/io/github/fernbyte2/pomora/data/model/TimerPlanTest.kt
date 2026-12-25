package io.github.fernbyte2.pomora.data.model

import io.github.fernbyte2.pomora.settings.AppSettings
import io.github.fernbyte2.pomora.util.TimerConfig
import io.github.fernbyte2.pomora.util.TimerPhase
import io.github.fernbyte2.pomora.util.TimerStateMachine
import io.github.fernbyte2.pomora.util.TimerStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TimerPlanTest {

    @Test
    fun toTimerConfig_andSanitized_clampOutOfRangeValues() {
        val raw = TimerPlan(
            id = 5L,
            name = "   ",
            workMinutes = 999,
            shortBreakMinutes = 0,
            longBreakMinutes = -10,
            longBreakInterval = 99,
        )

        val clean = raw.sanitized(fallbackName = "Plan 5")
        assertEquals("Plan 5", clean.name)
        assertEquals(AppSettings.MAX_WORK_MINUTES, clean.workMinutes)
        assertEquals(AppSettings.MIN_SHORT_BREAK_MINUTES, clean.shortBreakMinutes)
        assertEquals(AppSettings.MIN_LONG_BREAK_MINUTES, clean.longBreakMinutes)
        assertEquals(AppSettings.MAX_LONG_BREAK_INTERVAL, clean.longBreakInterval)

        val config = raw.toTimerConfig()
        assertEquals(AppSettings.MAX_WORK_MINUTES * 60_000L, config.workMillis)
        assertEquals(AppSettings.MIN_SHORT_BREAK_MINUTES * 60_000L, config.shortBreakMillis)
        assertEquals(AppSettings.MIN_LONG_BREAK_MINUTES * 60_000L, config.longBreakMillis)
        assertEquals(AppSettings.MAX_LONG_BREAK_INTERVAL, config.longBreakInterval)
    }

    @Test
    fun switchingPlanWhileIdle_takesEffectImmediately() {
        val standard = TimerPlan(name = "Standard", workMinutes = 25, shortBreakMinutes = 5, longBreakMinutes = 15, longBreakInterval = 4)
        val deepWork = TimerPlan(name = "Deep Work", workMinutes = 50, shortBreakMinutes = 10, longBreakMinutes = 25, longBreakInterval = 3)

        val machine = TimerStateMachine(standard.toTimerConfig())
        assertEquals(25 * 60_000L, machine.remainingMillis)

        machine.applyConfig(deepWork.toTimerConfig())

        assertFalse(machine.hasPendingConfig)
        assertEquals(50 * 60_000L, machine.totalMillis)
        assertEquals(50 * 60_000L, machine.remainingMillis)
    }

    @Test
    fun switchingPlanWhileRunning_doesNotMutateCurrentPhase_appliesOnNextPhase() {
        val standard = TimerConfig(
            workMillis = 25 * 60_000L,
            shortBreakMillis = 5 * 60_000L,
            longBreakMillis = 15 * 60_000L,
            longBreakInterval = 4,
        )
        val deepWork = TimerConfig(
            workMillis = 50 * 60_000L,
            shortBreakMillis = 10 * 60_000L,
            longBreakMillis = 25 * 60_000L,
            longBreakInterval = 3,
        )

        val machine = TimerStateMachine(standard)
        machine.start(now = 1_000L)
        machine.tick(now = 61_000L) // 已过 1 分钟，剩余 24 分钟

        // 运行中切换至深度工作方案：当前倒计时必须纹丝不动。
        machine.applyConfig(deepWork)
        assertTrue(machine.hasPendingConfig)
        assertEquals(TimerStatus.RUNNING, machine.status)
        assertEquals(TimerPhase.WORK, machine.phase)
        assertEquals(25 * 60_000L, machine.totalMillis)
        assertEquals(24 * 60_000L, machine.remainingMillis)

        // 当前阶段结束后推进至下一阶段：新方案自动生效（短休变为 10 分钟）。
        machine.tick(now = 1_000L + 25 * 60_000L)
        machine.advance(now = 1_000L + 25 * 60_000L, autoStart = false)

        assertFalse(machine.hasPendingConfig)
        assertEquals(TimerPhase.SHORT_BREAK, machine.phase)
        assertEquals(10 * 60_000L, machine.totalMillis)
        assertEquals(10 * 60_000L, machine.remainingMillis)
        assertEquals(deepWork, machine.config)
    }

    @Test
    fun switchingPlanWhilePaused_appliesOnResetOrSkip() {
        val standard = TimerConfig(workMillis = 25 * 60_000L, shortBreakMillis = 5 * 60_000L)
        val light = TimerConfig(workMillis = 15 * 60_000L, shortBreakMillis = 3 * 60_000L)

        val machine = TimerStateMachine(standard)
        machine.start(now = 0L)
        machine.pause(now = 5 * 60_000L) // 剩余 20 分钟
        machine.applyConfig(light)

        assertEquals(20 * 60_000L, machine.remainingMillis)
        assertTrue(machine.hasPendingConfig)

        // 重置回到起点时，新方案立即生效（15 分钟）。
        machine.reset()
        assertFalse(machine.hasPendingConfig)
        assertEquals(TimerStatus.IDLE, machine.status)
        assertEquals(15 * 60_000L, machine.remainingMillis)

        // 再次运行并切换回标准方案后跳过：下一阶段（短休）直接采用 5 分钟。
        machine.start(now = 10_000L)
        machine.applyConfig(standard)
        machine.skip(now = 20_000L)

        assertFalse(machine.hasPendingConfig)
        assertEquals(TimerPhase.SHORT_BREAK, machine.phase)
        assertEquals(5 * 60_000L, machine.totalMillis)
        assertEquals(5 * 60_000L, machine.remainingMillis)
    }
}

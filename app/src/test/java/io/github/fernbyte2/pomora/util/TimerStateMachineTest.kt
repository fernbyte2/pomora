package io.github.fernbyte2.pomora.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TimerStateMachineTest {

    private fun config() = TimerConfig(
        workMillis = 10_000L,
        shortBreakMillis = 5_000L,
        longBreakMillis = 8_000L,
        longBreakInterval = 4
    )

    @Test
    fun initialState_isIdleWorkWithFullDuration() {
        val machine = TimerStateMachine(config())

        assertEquals(TimerPhase.WORK, machine.phase)
        assertEquals(TimerStatus.IDLE, machine.status)
        assertEquals(10_000L, machine.remainingMillis)
        assertEquals(10_000L, machine.totalMillis)
        assertEquals(0f, machine.progress, 0.0001f)
        assertEquals(0, machine.completedWorkSessions)
    }

    @Test
    fun start_thenTick_countsDownAndTracksProgress() {
        val machine = TimerStateMachine(config())

        machine.start(1_000L)
        assertEquals(TimerStatus.RUNNING, machine.status)

        assertNull(machine.tick(3_500L))
        assertEquals(7_500L, machine.remainingMillis)
        assertEquals(0.25f, machine.progress, 0.0001f)
    }

    @Test
    fun pause_freezesRemainingAndIgnoresTicks() {
        val machine = TimerStateMachine(config())

        machine.start(0L)
        machine.tick(4_000L)
        machine.pause(4_000L)

        assertEquals(TimerStatus.PAUSED, machine.status)
        assertEquals(6_000L, machine.remainingMillis)
        assertNull(machine.tick(9_000L))
        assertEquals(6_000L, machine.remainingMillis)
    }

    @Test
    fun resume_continuesFromPausedRemaining() {
        val machine = TimerStateMachine(config())

        machine.start(0L)
        machine.tick(4_000L)
        machine.pause(4_000L)
        machine.resume(10_000L)

        assertEquals(TimerStatus.RUNNING, machine.status)
        machine.tick(12_000L)
        assertEquals(4_000L, machine.remainingMillis)
    }

    @Test
    fun reachingZero_completesPhaseAndIncrementsWorkCount() {
        val machine = TimerStateMachine(config())

        machine.start(0L)
        val event = machine.tick(10_000L)

        assertTrue(event is TimerEvent.PhaseCompleted)
        event as TimerEvent.PhaseCompleted
        assertEquals(TimerPhase.WORK, event.phase)
        assertEquals(1, event.completedWorkSessions)
        assertEquals(1, machine.completedWorkSessions)
        assertEquals(0L, machine.remainingMillis)
        assertEquals(TimerStatus.COMPLETED, machine.status)
        assertEquals(1f, machine.progress, 0.0001f)
    }

    @Test
    fun advance_afterCompletion_autoStartsShortBreak() {
        val machine = TimerStateMachine(config())

        machine.start(0L)
        machine.tick(10_000L)
        // 阶段 14 起 advance() 默认不自动开跑（闹钟等用户按停），
        // 要自动开始必须显式传 autoStart = true。
        machine.advance(10_000L, autoStart = true)

        assertEquals(TimerPhase.SHORT_BREAK, machine.phase)
        assertEquals(TimerStatus.RUNNING, machine.status)
        assertEquals(5_000L, machine.remainingMillis)
    }

    @Test
    fun advance_withoutAutoStart_staysIdle() {
        val machine = TimerStateMachine(config())

        machine.start(0L)
        machine.tick(10_000L)
        machine.advance(10_000L)

        assertEquals(TimerPhase.SHORT_BREAK, machine.phase)
        assertEquals(TimerStatus.IDLE, machine.status)
        assertEquals(5_000L, machine.remainingMillis)
    }

    @Test
    fun fourthWorkSession_leadsToLongBreak() {
        val machine = TimerStateMachine(config())
        var now = 0L
        machine.start(now)

        repeat(4) { index ->
            now += machine.remainingMillis
            assertTrue(machine.tick(now) is TimerEvent.PhaseCompleted)
            // 每段结束都要显式 autoStart 才继续往下跑。
            machine.advance(now, autoStart = true)

            if (index < 3) {
                assertEquals(TimerPhase.SHORT_BREAK, machine.phase)
                now += machine.remainingMillis
                assertTrue(machine.tick(now) is TimerEvent.PhaseCompleted)
                machine.advance(now, autoStart = true)
                assertEquals(TimerPhase.WORK, machine.phase)
            }
        }

        assertEquals(TimerPhase.LONG_BREAK, machine.phase)
        assertEquals(4, machine.completedWorkSessions)
        assertEquals(8_000L, machine.remainingMillis)
    }

    @Test
    fun skip_advancesWithoutCountingAndKeepsRunning() {
        val machine = TimerStateMachine(config())
        machine.start(0L)

        val event = machine.skip(1_000L)

        assertTrue(event is TimerEvent.PhaseSkipped)
        event as TimerEvent.PhaseSkipped
        assertEquals(TimerPhase.WORK, event.phase)
        assertEquals(TimerPhase.SHORT_BREAK, machine.phase)
        assertEquals(0, machine.completedWorkSessions)
        assertEquals(TimerStatus.RUNNING, machine.status)
    }

    @Test
    fun reset_returnsToFullPhaseDurationAndIdle() {
        val machine = TimerStateMachine(config())
        machine.start(0L)
        machine.tick(4_000L)

        machine.reset()

        assertEquals(TimerStatus.IDLE, machine.status)
        assertEquals(10_000L, machine.remainingMillis)
        assertEquals(0f, machine.progress, 0.0001f)
    }

    @Test
    fun applyConfig_onlyTakesEffectWhileIdle() {
        val machine = TimerStateMachine(config())
        val fast = TimerConfig.DebugFast

        machine.applyConfig(fast)
        assertEquals(5_000L, machine.remainingMillis)
        assertEquals(fast, machine.config)

        machine.start(0L)
        machine.applyConfig(config())
        assertEquals(fast, machine.config)
    }
}

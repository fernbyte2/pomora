package io.github.fernbyte2.pomora.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [TimerStateMachine.restoreSnapshot] 的恢复语义。
 *
 * 与 [TimerStateMachineTest] 里那个只服务于「撤销重置」的 `restore()` 不同，
 * 冷启动恢复必须把配置、轮次、关联任务状态一起带回来，否则用户当前这一轮专注
 * 会被设置页里的新时长偷偷改掉。
 */
class TimerStateMachineSnapshotTest {

    private val custom = TimerConfig(
        workMillis = 40 * 60_000L,
        shortBreakMillis = 8 * 60_000L,
        longBreakMillis = 20 * 60_000L,
        longBreakInterval = 3,
    )

    @Test
    fun restoreSnapshot_restoresCustomConfigPhaseStatusAndRemaining() {
        val machine = TimerStateMachine() // 默认 25/5/15
        machine.restoreSnapshot(
            config = custom,
            phase = TimerPhase.SHORT_BREAK,
            status = TimerStatus.PAUSED,
            remainingMillis = 3 * 60_000L,
            completedWorkSessions = 5,
            now = 1_000L,
        )

        assertEquals(custom, machine.config)
        assertEquals(TimerPhase.SHORT_BREAK, machine.phase)
        assertEquals(TimerStatus.PAUSED, machine.status)
        assertEquals(3 * 60_000L, machine.remainingMillis)
        assertEquals(5, machine.completedWorkSessions)
        assertEquals(8 * 60_000L, machine.totalMillis)
        // 暂停态没有截止时刻：闹钟不该被排到任何地方。
        assertNull(machine.currentDeadlineElapsed)
    }

    @Test
    fun restoreSnapshot_running_exposesDeadlineAnchoredAtNow() {
        val machine = TimerStateMachine()
        val now = 50_000L

        machine.restoreSnapshot(
            config = custom,
            phase = TimerPhase.WORK,
            status = TimerStatus.RUNNING,
            remainingMillis = 10 * 60_000L,
            completedWorkSessions = 1,
            now = now,
        )

        assertEquals(now + 10 * 60_000L, machine.currentDeadlineElapsed)
        // 恢复后继续 tick，按恢复出的剩余时间推进。
        assertNull(machine.tick(now + 60_000L))
        assertEquals(9 * 60_000L, machine.remainingMillis)
    }

    @Test
    fun restoreSnapshot_clampsRemainingToPhaseDuration() {
        val machine = TimerStateMachine()

        machine.restoreSnapshot(
            config = custom,
            phase = TimerPhase.WORK,
            status = TimerStatus.RUNNING,
            remainingMillis = 99 * 60_000L,
            completedWorkSessions = 0,
            now = 0L,
        )

        assertEquals(custom.workMillis, machine.remainingMillis)
    }

    @Test
    fun restoreSnapshot_completedStatusFallsBackToIdle() {
        val machine = TimerStateMachine()

        machine.restoreSnapshot(
            config = custom,
            phase = TimerPhase.WORK,
            status = TimerStatus.COMPLETED,
            remainingMillis = 0L,
            completedWorkSessions = 2,
            now = 0L,
        )

        assertEquals(TimerStatus.IDLE, machine.status)
        assertNull(machine.currentDeadlineElapsed)
    }

    @Test
    fun restoreSnapshot_negativeCompletedCount_isCoercedToZero() {
        val machine = TimerStateMachine()

        machine.restoreSnapshot(
            config = custom,
            phase = TimerPhase.WORK,
            status = TimerStatus.IDLE,
            remainingMillis = 1_000L,
            completedWorkSessions = -4,
            now = 0L,
        )

        assertEquals(0, machine.completedWorkSessions)
    }

    @Test
    fun restoreSnapshot_thenTick_toCompletion_triggersLongBreakAfterInterval() {
        val machine = TimerStateMachine()
        var now = 0L

        // 已完成了 interval-1 个专注，再走完这一个就该进长休。
        machine.restoreSnapshot(
            config = custom,
            phase = TimerPhase.WORK,
            status = TimerStatus.RUNNING,
            remainingMillis = 2 * 60_000L,
            completedWorkSessions = custom.longBreakInterval - 1,
            now = now,
        )

        now += 2 * 60_000L
        val event = machine.tick(now)
        assertTrue(event is TimerEvent.PhaseCompleted)
        assertEquals(custom.longBreakInterval, (event as TimerEvent.PhaseCompleted).completedWorkSessions)

        machine.advance(now)
        assertEquals(TimerPhase.LONG_BREAK, machine.phase)
        assertEquals(custom.longBreakMillis, machine.remainingMillis)
    }

    @Test
    fun restoredSnapshot_configSurvivesLaterApplyConfigWhileRunning() {
        val machine = TimerStateMachine()
        machine.restoreSnapshot(
            config = custom,
            phase = TimerPhase.WORK,
            status = TimerStatus.RUNNING,
            remainingMillis = 60_000L,
            completedWorkSessions = 0,
            now = 0L,
        )

        // 用户在设置页改时长时，运行中的阶段不能被改掉。
        machine.applyConfig(TimerConfig())
        assertEquals(custom, machine.config)
        assertEquals(60_000L, machine.remainingMillis)
    }
}

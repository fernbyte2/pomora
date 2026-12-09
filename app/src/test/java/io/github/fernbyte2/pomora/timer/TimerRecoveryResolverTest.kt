package io.github.fernbyte2.pomora.timer

import io.github.fernbyte2.pomora.util.TimerClock
import io.github.fernbyte2.pomora.util.TimerPhase
import io.github.fernbyte2.pomora.util.TimerStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 恢复判定器的边界用例表。
 *
 * 这里每一条对应任务书里的一行场景：同一次开机 / 跨重启 / 改系统时间 / 超期十分钟 /
 * 暂停 / 响铃中 / 非干净空闲。判定器是纯函数，所以能在 JVM 上把这些场景全跑一遍，
 * 不用上真机。
 */
class TimerRecoveryResolverTest {

    private class FakeClock(
        var elapsed: Long = 0L,
        var wall: Long = 0L,
        var boot: Int = 7,
    ) : TimerClock {
        override fun elapsedRealtime(): Long = elapsed
        override fun wallTimeMillis(): Long = wall
        override fun bootCount(): Int = boot
    }

    private val workMillis = 5 * 60_000L // 5 分钟，方便算
    private val wallStart = 1_700_000_000_000L

    private fun snapshot(
        phase: TimerPhase = TimerPhase.WORK,
        status: TimerStatus = TimerStatus.RUNNING,
        remainingMillis: Long = workMillis,
        completedWorkSessions: Int = 0,
        taskId: Long? = null,
        elapsedDeadline: Long? = null,
        wallDeadline: Long? = null,
        bootCount: Int = 7,
        alarmRinging: Boolean = false,
        completedPhase: TimerPhase? = null,
        savedAtWall: Long = wallStart,
        phaseStartedAtWall: Long = wallStart,
    ) = ActiveTimerSnapshot(
        phase = phase,
        status = status,
        remainingMillis = remainingMillis,
        workMillis = workMillis,
        shortBreakMillis = 60_000L,
        longBreakMillis = 2 * 60_000L,
        longBreakInterval = 4,
        completedWorkSessions = completedWorkSessions,
        taskId = taskId,
        phaseStartedAtWall = phaseStartedAtWall,
        phaseInstanceId = "instance-1",
        elapsedDeadline = elapsedDeadline,
        wallDeadline = wallDeadline,
        bootCount = bootCount,
        alarmRinging = alarmRinging,
        completedPhase = completedPhase,
        savedAtWall = savedAtWall,
    )

    @Test
    fun nullSnapshot_hasNothingToRestore() {
        assertSame(RecoveryDecision.NothingToRestore, TimerRecoveryResolver.resolve(null, FakeClock()))
    }

    @Test
    fun cleanIdleSnapshot_hasNothingToRestore() {
        val idle = snapshot(status = TimerStatus.IDLE, elapsedDeadline = null, wallDeadline = null)

        assertSame(
            RecoveryDecision.NothingToRestore,
            TimerRecoveryResolver.resolve(idle, FakeClock())
        )
    }

    @Test
    fun unsupportedSchemaVersion_isIgnoredSafely() {
        val tooNew = snapshot(status = TimerStatus.PAUSED).copy(schemaVersion = 99)
        val tooOld = snapshot(status = TimerStatus.PAUSED).copy(schemaVersion = 0)

        assertSame(
            RecoveryDecision.NothingToRestore,
            TimerRecoveryResolver.resolve(tooNew, FakeClock())
        )
        assertSame(
            RecoveryDecision.NothingToRestore,
            TimerRecoveryResolver.resolve(tooOld, FakeClock())
        )
    }

    @Test
    fun runningSameBoot_usesMonotonicDeadline_evenWhenWallClockJumps() {
        val clock = FakeClock(elapsed = 100_000L, wall = wallStart + 60_000L, boot = 7)
        val running = snapshot(
            elapsedDeadline = 100_000L + 120_000L,
            wallDeadline = wallStart + workMillis,
        )

        // 用户把系统时间往前拨两小时，墙钟完全不可信；单调时钟仍应给出精确剩余 2 分钟。
        clock.wall = wallStart + 2 * 3_600_000L
        val decision = TimerRecoveryResolver.resolve(running, clock)

        assertEquals(RecoveryDecision.RestoreRunning(120_000L), decision)
    }

    @Test
    fun runningSameBoot_wallClockMovedBackwards_doesNotProlongTimer() {
        val clock = FakeClock(elapsed = 100_000L, wall = wallStart - 3_600_000L, boot = 7)
        val running = snapshot(
            elapsedDeadline = 100_000L + 90_000L,
            wallDeadline = wallStart + workMillis,
        )

        assertEquals(RecoveryDecision.RestoreRunning(90_000L), TimerRecoveryResolver.resolve(running, clock))
    }

    @Test
    fun runningAcrossReboot_usesWallDeadline() {
        val clock = FakeClock(elapsed = 3_000L, wall = wallStart + 60_000L, boot = 8)
        val running = snapshot(
            elapsedDeadline = 9_999_999L,
            wallDeadline = wallStart + workMillis,
        )

        assertEquals(
            RecoveryDecision.RestoreRunning(workMillis - 60_000L),
            TimerRecoveryResolver.resolve(running, clock)
        )
    }

    @Test
    fun runningAcrossReboot_wallClockFarInPast_clampsToPhaseDuration() {
        val clock = FakeClock(elapsed = 1_000L, wall = wallStart - 5 * 3_600_000L, boot = 8)
        val running = snapshot(wallDeadline = wallStart + workMillis)

        // 时间被往回拨：绝不能算出几百小时的倒计时，上限就是阶段总时长。
        assertEquals(
            RecoveryDecision.RestoreRunning(workMillis),
            TimerRecoveryResolver.resolve(running, clock)
        )
    }

    @Test
    fun runningAcrossReboot_withoutDeadlines_fallsBackToSavedRemaining() {
        val clock = FakeClock(elapsed = 1_000L, wall = wallStart + 10_000L, boot = 8)
        val running = snapshot(remainingMillis = 45_000L)

        assertEquals(
            RecoveryDecision.RestoreRunning(45_000L),
            TimerRecoveryResolver.resolve(running, clock)
        )
    }

    @Test
    fun missingBootCount_isTreatedAsRestart() {
        val clock = FakeClock(elapsed = 0L, wall = wallStart + 30_000L, boot = -1)
        val running = snapshot(bootCount = -1, wallDeadline = wallStart + workMillis)

        // 读不到 BOOT_COUNT 时不能假设「没重启」，否则重启后单调时钟会给出荒谬的长剩余。
        assertEquals(
            RecoveryDecision.RestoreRunning(workMillis - 30_000L),
            TimerRecoveryResolver.resolve(running, clock)
        )
    }

    @Test
    fun runningExpiredWithinTenMinutes_settlesAudiblyAtScheduledDeadline() {
        val clock = FakeClock(elapsed = 0L, wall = wallStart + workMillis + 5_000L, boot = 8)
        val running = snapshot(wallDeadline = wallStart + workMillis)

        val decision = TimerRecoveryResolver.resolve(running, clock)

        val settle = decision as RecoveryDecision.SettleAndRing
        assertTrue(settle.audible)
        assertEquals(wallStart + workMillis, settle.completedAtWall)
    }

    @Test
    fun runningExpiredSameBoot_settlesAudibly() {
        val clock = FakeClock(elapsed = 400_000L, wall = wallStart + 400_000L, boot = 7)
        val running = snapshot(
            elapsedDeadline = 300_000L,
            wallDeadline = wallStart + 300_000L,
        )

        val settle = TimerRecoveryResolver.resolve(running, clock) as RecoveryDecision.SettleAndRing
        assertTrue(settle.audible)
        assertEquals(wallStart + 300_000L, settle.completedAtWall)
    }

    @Test
    fun runningExpiredSameBoot_wallClockJumpedForwardTwoHours_stillSettlesAudibly() {
        // 同一次开机周期内仅超期 5 秒，即便用户手动把墙钟拨快了 2 小时，
        // 单调时钟依然精确知道它刚刚走完，绝不能误判成「隔夜过期」而把闹钟静音。
        val clock = FakeClock(
            elapsed = 305_000L,
            wall = wallStart + 2 * 3_600_000L,
            boot = 7,
        )
        val running = snapshot(
            elapsedDeadline = 300_000L,
            wallDeadline = wallStart + workMillis,
        )

        val settle = TimerRecoveryResolver.resolve(running, clock) as RecoveryDecision.SettleAndRing
        assertTrue(settle.audible)
        assertEquals(wallStart + workMillis, settle.completedAtWall)
    }

    @Test
    fun runningExpiredSameBoot_overTenMinutesByMonotonicClock_settlesSilently() {
        val clock = FakeClock(
            elapsed = 300_000L + TimerRecoveryResolver.STALE_ALARM_MS + 1_000L,
            wall = wallStart + workMillis + TimerRecoveryResolver.STALE_ALARM_MS + 1_000L,
            boot = 7,
        )
        val running = snapshot(
            elapsedDeadline = 300_000L,
            wallDeadline = wallStart + workMillis,
        )

        val settle = TimerRecoveryResolver.resolve(running, clock) as RecoveryDecision.SettleAndRing
        assertFalse(settle.audible)
        assertEquals(wallStart + workMillis, settle.completedAtWall)
    }

    @Test
    fun runningExpiredOverNight_settlesSilently() {
        val clock = FakeClock(elapsed = 0L, wall = wallStart + 10 * 3_600_000L, boot = 8)
        val running = snapshot(wallDeadline = wallStart + workMillis)

        val settle = TimerRecoveryResolver.resolve(running, clock) as RecoveryDecision.SettleAndRing
        assertFalse(settle.audible)
        // 结算仍记在原定截止时刻，统计才归到真正专注的那个时段。
        assertEquals(wallStart + workMillis, settle.completedAtWall)
    }

    @Test
    fun settle_clampsCompletionToPhaseStartWhenClockRolledBack() {
        val clock = FakeClock(elapsed = 0L, wall = wallStart + 60_000L, boot = 8)
        // 截止时刻早于阶段开始时刻（时钟异常），结算时间必须钳到「开始 + 时长」，
        // 否则统计里会出现一条「结束早于开始」的记录。
        val running = snapshot(wallDeadline = wallStart - 10 * 60_000L)

        val settle = TimerRecoveryResolver.resolve(running, clock) as RecoveryDecision.SettleAndRing
        assertEquals(wallStart + workMillis, settle.completedAtWall)
    }

    @Test
    fun paused_restoresFrozenRemaining() {
        val clock = FakeClock(elapsed = 12_345L, wall = wallStart + 12_345L)
        val paused = snapshot(status = TimerStatus.PAUSED, remainingMillis = 77_000L)

        assertEquals(
            RecoveryDecision.RestorePaused(77_000L),
            TimerRecoveryResolver.resolve(paused, clock)
        )
    }

    @Test
    fun paused_remainingBeyondPhaseDuration_isClamped() {
        val clock = FakeClock()
        val paused = snapshot(status = TimerStatus.PAUSED, remainingMillis = 99 * 60_000L)

        assertEquals(
            RecoveryDecision.RestorePaused(workMillis),
            TimerRecoveryResolver.resolve(paused, clock)
        )
    }

    @Test
    fun alarmRinging_recent_isAudible() {
        val clock = FakeClock(wall = wallStart + 60_000L)
        val ringing = snapshot(
            status = TimerStatus.IDLE,
            alarmRinging = true,
            completedPhase = TimerPhase.WORK,
            savedAtWall = wallStart,
        )

        assertEquals(
            RecoveryDecision.RestoreAlarmRinging(audible = true),
            TimerRecoveryResolver.resolve(ringing, clock)
        )
    }

    @Test
    fun alarmRinging_stale_isSilent() {
        val clock = FakeClock(wall = wallStart + 3 * 3_600_000L)
        val ringing = snapshot(
            status = TimerStatus.IDLE,
            alarmRinging = true,
            completedPhase = TimerPhase.WORK,
            savedAtWall = wallStart,
        )

        assertEquals(
            RecoveryDecision.RestoreAlarmRinging(audible = false),
            TimerRecoveryResolver.resolve(ringing, clock)
        )
    }

    @Test
    fun nonCleanIdle_restoresIdleButKeepsRoundProgress() {
        val clock = FakeClock()

        val onBreak = snapshot(phase = TimerPhase.SHORT_BREAK, status = TimerStatus.IDLE)
        val withRounds = snapshot(status = TimerStatus.IDLE, completedWorkSessions = 3)
        val withTask = snapshot(status = TimerStatus.IDLE, taskId = 42L)

        assertSame(RecoveryDecision.RestoreIdle, TimerRecoveryResolver.resolve(onBreak, clock))
        assertSame(RecoveryDecision.RestoreIdle, TimerRecoveryResolver.resolve(withRounds, clock))
        assertSame(RecoveryDecision.RestoreIdle, TimerRecoveryResolver.resolve(withTask, clock))
    }
}

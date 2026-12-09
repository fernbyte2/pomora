package io.github.fernbyte2.pomora.timer

import io.github.fernbyte2.pomora.util.TimerClock
import io.github.fernbyte2.pomora.util.TimerPhase
import io.github.fernbyte2.pomora.util.TimerStatus

/**
 * 冷启动 / 进程被回收 / 设备重启后的恢复判定结果。
 *
 * 为什么不直接在 `TimerController` 里写 if/else：这套判定有 8 个分支（运行中到期、
 * 超期十分钟、跨重启、改系统时间、暂停、响铃中……），塞进控制器的协程里就只能靠
 * 真机手测覆盖。抽成纯函数后，[TimerRecoveryResolverTest] 可以在 JVM 上把这些场景
 * 一条条构造出来。
 */
sealed interface RecoveryDecision {

    /** 没有快照，或快照就是干净的空闲态：什么都不用做。 */
    data object NothingToRestore : RecoveryDecision

    /** 继续跑：按 [remainingMillis] 续上倒计时，并重排闹钟。 */
    data class RestoreRunning(val remainingMillis: Long) : RecoveryDecision

    /** 恢复成暂停态，等用户自己按继续。 */
    data class RestorePaused(val remainingMillis: Long) : RecoveryDecision

    /** 恢复成「阶段已走完、等待按停」态。 */
    data class RestoreAlarmRinging(val audible: Boolean) : RecoveryDecision

    /** 保留阶段与轮次，但回落到空闲（最新设置可以生效）。 */
    data object RestoreIdle : RecoveryDecision

    /**
     * 阶段在进程缺席期间已经走完：先幂等补记一条完成记录，再进入响铃待按停态。
     *
     * @param audible 这次提醒是否还值得出声。隔夜才打开 App 时不响，避免半夜或会议上突然爆响。
     * @param completedAtWall 记录的完成时刻 —— 取**原定截止时刻**而不是「现在打开 App 的时刻」，
     *   否则统计会把这个番茄归到第二天早上的时段里。
     */
    data class SettleAndRing(val audible: Boolean, val completedAtWall: Long) : RecoveryDecision
}

/**
 * 纯 Kotlin 恢复判定器：输入快照 + 时钟，输出该做什么。
 *
 * 核心原则（也是整个 v1.1.0 可靠性的地基）：
 * - **同一次开机信单调时钟**：`elapsedRealtime` 完全免疫用户改系统时间、跨时区旅行；
 * - **跨重启信墙钟并裁剪**：重启后单调时钟归零，只能退回墙钟，但必须把剩余时间钳到
 *   `[1, phaseDuration]`，否则时间被往回拨就会算出几百小时的倒计时；
 * - **超期结算用原定截止时刻**：见 [RecoveryDecision.SettleAndRing.completedAtWall]。
 */
object TimerRecoveryResolver {

    /**
     * 提醒过期阈值：超过 10 分钟就不再出声。
     *
     * 十分钟足够覆盖「闹钟响了但人不在手机旁」的正常场景，又能挡住「手机关机过夜、
     * 早上才想起打开 App」这种一开屏就爆响的糟糕体验。
     */
    const val STALE_ALARM_MS = 10 * 60_000L

    fun resolve(snapshot: ActiveTimerSnapshot?, clock: TimerClock): RecoveryDecision {
        if (snapshot == null) return RecoveryDecision.NothingToRestore
        if (snapshot.schemaVersion > ActiveTimerSnapshot.CURRENT_SCHEMA_VERSION ||
            snapshot.schemaVersion < 1
        ) {
            return RecoveryDecision.NothingToRestore
        }

        val phaseDuration = snapshot.phaseDurationMillis()
        val wallNow = clock.wallTimeMillis()

        // 响铃待按停是最「有话说」的状态，优先于其它判定：此时即便快照里 status 是 IDLE，
        // 也必须把响铃 UI 恢复出来，否则用户会以为这次专注没结束。
        if (snapshot.alarmRinging) {
            val audible = wallNow - snapshot.savedAtWall <= STALE_ALARM_MS
            return RecoveryDecision.RestoreAlarmRinging(audible = audible)
        }

        return when (snapshot.status) {
            TimerStatus.RUNNING -> resolveRunning(snapshot, clock, phaseDuration, wallNow)
            TimerStatus.PAUSED -> RecoveryDecision.RestorePaused(
                remainingMillis = snapshot.remainingMillis.coerceIn(0L, phaseDuration)
            )
            TimerStatus.IDLE, TimerStatus.COMPLETED -> {
                if (snapshot.isCleanIdle()) {
                    RecoveryDecision.NothingToRestore
                } else {
                    RecoveryDecision.RestoreIdle
                }
            }
        }
    }

    private fun resolveRunning(
        snapshot: ActiveTimerSnapshot,
        clock: TimerClock,
        phaseDuration: Long,
        wallNow: Long,
    ): RecoveryDecision {
        // 是否经历过重启。bootCount 读不到（-1）时不能假设「没重启」——
        // 重启后 elapsedRealtime 会从一个很小的值重新开始，按单调时钟算会得到一个荒谬的超长剩余。
        val restarted = isRestarted(snapshot, clock)

        val elapsedDeadline = snapshot.elapsedDeadline
        val wallDeadline = snapshot.wallDeadline

        if (!restarted && elapsedDeadline != null) {
            val remaining = elapsedDeadline - clock.elapsedRealtime()
            if (remaining > 0L) {
                return RecoveryDecision.RestoreRunning(remaining.coerceAtMost(phaseDuration))
            }
            // 同一次开机周期内单调时钟完全可信：超期时长只看单调时钟，
            // 绝不混入 wallNow - completedAtWall，否则用户把系统时间往前拨 1 小时后
            // 刚刚正常走完的番茄会被误判为「隔夜超期」而静音。
            return settle(
                snapshot = snapshot,
                phaseDuration = phaseDuration,
                wallNow = wallNow,
                overdueMillis = -remaining,
                useWallOverdue = false,
            )
        }

        if (wallDeadline != null) {
            val remaining = wallDeadline - wallNow
            if (remaining > 0L) {
                // 上限裁剪：时间被往回调或时区异常时，绝不出现超长倒计时。
                return RecoveryDecision.RestoreRunning(
                    remaining.coerceIn(1L, phaseDuration)
                )
            }
            return settle(
                snapshot = snapshot,
                phaseDuration = phaseDuration,
                wallNow = wallNow,
                overdueMillis = -remaining,
                useWallOverdue = true,
            )
        }

        // 两个截止时刻都缺失（极老的脏快照）：只能相信写入瞬间的 remainingMillis。
        val remaining = snapshot.remainingMillis
        if (remaining > 0L) {
            return RecoveryDecision.RestoreRunning(remaining.coerceIn(1L, phaseDuration))
        }
        return settle(
            snapshot = snapshot,
            phaseDuration = phaseDuration,
            wallNow = wallNow,
            overdueMillis = 0L,
            useWallOverdue = true,
        )
    }

    private fun settle(
        snapshot: ActiveTimerSnapshot,
        phaseDuration: Long,
        wallNow: Long,
        overdueMillis: Long,
        useWallOverdue: Boolean,
    ): RecoveryDecision {
        val scheduledCompletionWall = snapshot.wallDeadline
            ?: (snapshot.phaseStartedAtWall + phaseDuration)
        // 时钟被往回拨到开始时间之前时，截止时刻会早于真实发生时段，钳到阶段终点。
        val completedAtWall = maxOf(scheduledCompletionWall, snapshot.phaseStartedAtWall + phaseDuration)
        val overdue = if (useWallOverdue) {
            maxOf(overdueMillis, wallNow - completedAtWall, 0L)
        } else {
            overdueMillis.coerceAtLeast(0L)
        }
        return RecoveryDecision.SettleAndRing(
            audible = overdue <= STALE_ALARM_MS,
            completedAtWall = completedAtWall,
        )
    }

    /**
     * 本次运行是否与写快照那次不是同一个开机周期。
     *
     * 两边都拿得到 `BOOT_COUNT` 时比较即可；任一为 -1 时保守地当作「可能重启过」，
     * 走墙钟路径（墙钟有裁剪保护，比错误的单调时钟推算安全得多）。
     */
    private fun isRestarted(snapshot: ActiveTimerSnapshot, clock: TimerClock): Boolean {
        val savedBootCount = snapshot.bootCount
        if (savedBootCount < 0) return true
        val currentBootCount = clock.bootCount()
        if (currentBootCount < 0) return true
        return savedBootCount != currentBootCount
    }

    private fun ActiveTimerSnapshot.isCleanIdle(): Boolean =
        phase == TimerPhase.WORK &&
            status == TimerStatus.IDLE &&
            completedWorkSessions == 0 &&
            !alarmRinging &&
            taskId == null
}

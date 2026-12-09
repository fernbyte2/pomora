package io.github.fernbyte2.pomora.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.fernbyte2.pomora.PomoraApplication
import io.github.fernbyte2.pomora.R
import io.github.fernbyte2.pomora.logger.Logger
import io.github.fernbyte2.pomora.timer.ActiveTimerSnapshot
import io.github.fernbyte2.pomora.timer.RecoveryDecision
import io.github.fernbyte2.pomora.timer.TimerRecoveryResolver
import io.github.fernbyte2.pomora.util.AndroidTimerClock
import io.github.fernbyte2.pomora.util.TimerClock
import io.github.fernbyte2.pomora.util.TimerPhase
import io.github.fernbyte2.pomora.util.TimerStatus
import io.github.fernbyte2.pomora.util.appLocalizedContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.UUID

/**
 * 开机后的计时状态兜底。
 *
 * 这个接收器最要紧的一条规矩：**绝不准调用 `startForegroundService()`**。
 * `targetSdk 35+` 起，从 `BOOT_COMPLETED` 拉起 `specialUse` 前台服务会被系统直接判为
 * 不允许（`ForegroundServiceStartNotAllowedException`），而这里正是用户开机后马上会
 * 经过的一屏 —— 崩在这个点上，代价是整个应用在用户心里「不成熟」。
 *
 * 所以它只做三件事：
 * 1. 重排 `AlarmManager`：阶段还没走完的，按新开机周期重排一次到点唤醒；
 * 2. 幂等补记：阶段在关机期间已经走完的，把完成记录补上（`completionKey` 去重，
 *    协程 tick / 广播 / 这里三条路径最多落一条）；
 * 3. 恢复勿扰：上次专注期间进程被强杀、系统还停在「仅优先」的，切回正常。
 *
 * 「继续计时」本身留给用户打开 App 时 [io.github.fernbyte2.pomora.timer.TimerController]
 * 的冷启动恢复 —— 那里有主线程与 UI，可以安全地起前台服务。
 */
class BootCompletedReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) {
            return
        }
        val app = context.applicationContext as? PomoraApplication ?: return
        if (app.isTimerControllerInitialized) {
            // 某些 ROM 上 BOOT_COMPLETED 广播会延后几十秒送达，此时用户可能已手动打开 App，
            // 计时控制器已在活跃运行并完成冷启动恢复，这里绝不能再覆盖其状态或勿扰。
            Logger.i("Boot", "开机广播到达时 TimerController 已活跃，跳过")
            return
        }
        val pendingResult = goAsync()
        Logger.i("Boot", "开机广播：检查计时快照")

        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                // 故意不用 app.timerController：构造它会立刻起恢复协程并拉起前台服务，
                // 正是这里被禁止的动作。所以这里只碰存储与仓库。
                val snapshot = runCatching { app.activeTimerStore.load() }.getOrNull()
                val tookDnd = runCatching { app.activeTimerStore.isDndTakenOver() }.getOrDefault(false)
                if (snapshot == null) {
                    if (tookDnd) DndController.restoreAfterRecovery(app)
                    return@launch
                }
                val clock = AndroidTimerClock(app)
                val decision = TimerRecoveryResolver.resolve(snapshot, clock)
                Logger.i("Boot", "开机恢复判定：$decision")
                when (decision) {
                    RecoveryDecision.NothingToRestore -> {
                        runCatching { app.activeTimerStore.clear() }
                        if (tookDnd) DndController.restoreAfterRecovery(app)
                    }

                    is RecoveryDecision.RestoreRunning ->
                        // 休息阶段不该拦消息：上次留下的勿扰要还回去，否则会一直挂到用户下次打开 App。
                        rescheduleOnly(app, snapshot, decision, clock, releaseDnd = tookDnd && snapshot.phase != TimerPhase.WORK)

                    RecoveryDecision.RestoreIdle, is RecoveryDecision.RestorePaused -> {
                        // 暂停 / 空闲没有闹钟要排：把上一次开机留下的闹钟清掉即可。
                        AndroidPhaseAlarmScheduler(app).cancel()
                        if (tookDnd) DndController.restoreAfterRecovery(app)
                    }

                    is RecoveryDecision.RestoreAlarmRinging -> {
                        postStandaloneRing(app, snapshot, snapshot.completedPhase ?: snapshot.phase)
                        if (tookDnd) DndController.restoreAfterRecovery(app)
                    }

                    is RecoveryDecision.SettleAndRing ->
                        settleAndNotify(app, snapshot, decision, clock)
                }
            } catch (t: Throwable) {
                Logger.w("Boot", "开机恢复处理失败：${t.message}")
            } finally {
                pendingResult.finish()
            }
        }
    }

    /** 阶段还没走完：按新开机周期重排闹钟，并把快照里的 deadline / bootCount 一并更新。 */
    private suspend fun rescheduleOnly(
        app: PomoraApplication,
        snapshot: ActiveTimerSnapshot,
        decision: RecoveryDecision.RestoreRunning,
        clock: TimerClock,
        releaseDnd: Boolean = false,
    ) {
        val now = clock.elapsedRealtime()
        val wallNow = clock.wallTimeMillis()
        val triggerAt = now + decision.remainingMillis
        AndroidPhaseAlarmScheduler(app).schedule(triggerAt, snapshot.phaseInstanceId)
        runCatching {
            app.activeTimerStore.save(
                snapshot.copy(
                    remainingMillis = decision.remainingMillis,
                    elapsedDeadline = triggerAt,
                    wallDeadline = wallNow + decision.remainingMillis,
                    bootCount = clock.bootCount(),
                    savedAtWall = wallNow,
                )
            )
        }.onFailure { Logger.w("Boot", "重排后写快照失败：${it.message}") }
        if (releaseDnd) {
            // 跨重启后勿扰标记还在，但这一刻没有专注在跑（或正处于休息），
            // 系统不该继续被我们按在「仅优先」。
            DndController.restoreAfterRecovery(app)
        }
        Logger.i("Boot", "已重排闹钟，剩余 ${decision.remainingMillis}ms")
    }

    /**
     * 阶段在关机期间已经走完：幂等补记 + 停在响铃待按停态 + 发一条普通通知。
     *
     * 快照必须更新成「下一阶段起点 + `alarmRinging = true`」，这样用户下次打开 App 时
     * 控制器的恢复判定走 `RestoreAlarmRinging`，看到的是「上一段已完成、等你按停」，
     * 而不是一个莫名其妙的、时间已经走完的倒计时。
     */
    private suspend fun settleAndNotify(
        app: PomoraApplication,
        snapshot: ActiveTimerSnapshot,
        decision: RecoveryDecision.SettleAndRing,
        clock: TimerClock,
    ) {
        val duration = snapshot.phaseDurationMillis()
        val settled = when (snapshot.phase) {
            TimerPhase.WORK -> app.timerSessionWriter.recordCompletedWork(
                taskId = snapshot.taskId,
                startedAt = snapshot.phaseStartedAtWall,
                durationMillis = duration,
                completedAt = decision.completedAtWall,
                completionKey = snapshot.phaseInstanceId,
            )

            TimerPhase.SHORT_BREAK, TimerPhase.LONG_BREAK -> app.timerSessionWriter.recordCompletedBreak(
                startedAt = snapshot.phaseStartedAtWall,
                durationMillis = duration,
                completedAt = decision.completedAtWall,
                completionKey = snapshot.phaseInstanceId,
            )
        }

        val config = snapshot.toTimerConfig()
        val completedWorkSessions =
            snapshot.completedWorkSessions + if (snapshot.phase == TimerPhase.WORK) 1 else 0
        val nextPhase = nextPhaseAfter(snapshot.phase, completedWorkSessions, config.longBreakInterval)
        val wallNow = clock.wallTimeMillis()
        runCatching {
            app.activeTimerStore.save(
                ActiveTimerSnapshot(
                    phase = nextPhase,
                    status = TimerStatus.IDLE,
                    remainingMillis = config.durationOf(nextPhase),
                    workMillis = config.workMillis,
                    shortBreakMillis = config.shortBreakMillis,
                    longBreakMillis = config.longBreakMillis,
                    longBreakInterval = config.longBreakInterval,
                    completedWorkSessions = completedWorkSessions,
                    taskId = snapshot.taskId,
                    taskTitle = snapshot.taskTitle,
                    phaseStartedAtWall = wallNow,
                    // 下一阶段是全新实例，必须生成新的 phaseInstanceId，避免复用刚刚落库的幂等键。
                    phaseInstanceId = UUID.randomUUID().toString(),
                    elapsedDeadline = null,
                    wallDeadline = null,
                    bootCount = clock.bootCount(),
                    alarmRinging = true,
                    completedPhase = snapshot.phase,
                    savedAtWall = wallNow,
                )
            )
        }.onFailure { Logger.w("Boot", "补记后写快照失败：${it.message}") }

        postStandaloneRing(app, snapshot, snapshot.phase)
        if (runCatching { app.activeTimerStore.isDndTakenOver() }.getOrDefault(false)) {
            DndController.restoreAfterRecovery(app)
        }
        Logger.i("Boot", "补记完成记录：${snapshot.phase.label}（新写入=$settled）")
    }

    /** 只发一条普通通知（带「停止 / 打开」入口），绝不启动前台服务。 */
    private fun postStandaloneRing(
        app: PomoraApplication,
        snapshot: ActiveTimerSnapshot,
        completedPhase: TimerPhase,
    ) {
        if (!DndController.canPostNotifications(app)) return
        val res = app.appLocalizedContext().resources
        val completedLabel = res.getString(
            when (completedPhase) {
                TimerPhase.WORK -> R.string.phase_work
                TimerPhase.SHORT_BREAK -> R.string.phase_short_break
                TimerPhase.LONG_BREAK -> R.string.phase_long_break
            }
        )
        TimerService.postFallbackNotification(
            app,
            TimerNotificationState(
                title = res.getString(R.string.notification_phase_completed, completedLabel),
                text = snapshot.taskTitle ?: res.getString(R.string.timer_no_task),
                progressPercent = 100,
                alarmRinging = true,
            )
        )
    }

    /**
     * 下一阶段是谁 —— 与 `TimerStateMachine.nextPhase()` 同一套规则。
     *
     * 这里不能复用状态机（构造它会触发服务与 ticker），所以规则重复了一份；
     * 判定口径只有一个：数到 `longBreakInterval` 的倍数就进长休。
     */
    private fun nextPhaseAfter(
        phase: TimerPhase,
        completedWorkSessions: Int,
        longBreakInterval: Int,
    ): TimerPhase = when (phase) {
        TimerPhase.WORK ->
            if (completedWorkSessions > 0 &&
                completedWorkSessions % longBreakInterval.coerceAtLeast(1) == 0
            ) {
                TimerPhase.LONG_BREAK
            } else {
                TimerPhase.SHORT_BREAK
            }

        TimerPhase.SHORT_BREAK, TimerPhase.LONG_BREAK -> TimerPhase.WORK
    }
}

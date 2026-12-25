package io.github.fernbyte2.pomora.timer

import io.github.fernbyte2.pomora.PomoraApplication
import io.github.fernbyte2.pomora.R
import io.github.fernbyte2.pomora.data.model.Task
import io.github.fernbyte2.pomora.data.repository.TimerSessionWriter
import io.github.fernbyte2.pomora.logger.Logger
import io.github.fernbyte2.pomora.service.AndroidPhaseAlarmScheduler
import io.github.fernbyte2.pomora.service.DndController
import io.github.fernbyte2.pomora.service.PhaseAlarmScheduler
import io.github.fernbyte2.pomora.service.PhaseAlerter
import io.github.fernbyte2.pomora.service.PomoraTileService
import io.github.fernbyte2.pomora.service.TimerNotificationState
import io.github.fernbyte2.pomora.service.TimerService
import io.github.fernbyte2.pomora.widget.PomoraWidgetProvider
import io.github.fernbyte2.pomora.util.AndroidTimerClock
import io.github.fernbyte2.pomora.util.TimerClock
import io.github.fernbyte2.pomora.util.TimerEvent
import io.github.fernbyte2.pomora.util.TimerPhase
import io.github.fernbyte2.pomora.util.TimerStateMachine
import io.github.fernbyte2.pomora.util.TimerStatus
import io.github.fernbyte2.pomora.util.appLocalizedContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

/**
 * 应用级计时控制器：状态机 + 协程 ticker + 前台服务通知 + 入库 + 持久化恢复。
 *
 * 状态机和本地可变状态全部在主线程（`Dispatchers.Main.immediate`）串行读写，
 * 避免 UI 操作与后台 ticker 并发竞争无锁的 [TimerStateMachine]；
 * 数据库写入单独切到 `Dispatchers.IO` 异步执行。
 *
 * v1.1.0 起多了三件事，都是为了「进程被回收 / 设备重启后不丢计时」：
 * - 状态跃迁时把 [ActiveTimerSnapshot] 落盘（**绝不在 200ms tick 里写盘**，
 *   运行中只存 deadline），写盘走 `Dispatchers.IO.limitedParallelism(1)` 串行队列，
 *   连续快速点击时不会出现旧快照覆盖新快照；
 * - 进入 RUNNING 时同步排 `AlarmManager` 到点唤醒，其余状态一律取消；
 * - 冷启动先做一次恢复判定（[TimerRecoveryResolver]），恢复完成前挡住到点广播与
 *   用户操作（见 [awaitRecovered] / [onDeadlineAlarmFired]）。
 *
 * 到点结算的幂等靠 [phaseInstanceId]：它随阶段实例生成，作为 `sessions.completion_key`
 * 传给 [TimerSessionWriter]。协程 tick、闹钟广播、重启恢复三条路径最终都汇到
 * [onPhaseCompleted] 或恢复结算，同一实例最多落一条记录，任务番茄数绝不双倍累加。
 *
 * 阶段结束语义：时间到了先响铃 + 振动，同时把状态机推进到下一阶段的起点并停住，
 * 并在 [completedPhase] 中保留刚结束的阶段供通知栏准确展示；用户按停闹钟之后，
 * 再按「自动开始下一阶段」的开关决定要不要接着计时。
 */
class TimerController(
    private val app: PomoraApplication,
    private val clock: TimerClock = AndroidTimerClock(app),
    private val store: ActiveTimerStorage = app.activeTimerStore,
    private val alarmScheduler: PhaseAlarmScheduler = AndroidPhaseAlarmScheduler(app),
) {

    /** 状态机串行调度域（主线程）；数据库写入显式切到 Dispatchers.IO。 */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /**
     * 快照写盘的串行队列。
     *
     * `limitedParallelism(1)` 是必须的：暂停 → 重置这种连点会并发发起两次写盘，
     * 没有串行约束时后发起的写入可能先完成，磁盘上留下的是更旧的状态。
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    private val persistScope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))

    private val machine = TimerStateMachine(app.timerConfig.value)

    // 懒加载写入器：计时页首帧构造 TimerController 时不触发主线程 Room 数据库初始化。
    private val writer: TimerSessionWriter by lazy { app.timerSessionWriter }

    private val _state = MutableStateFlow(machine.toUiState(null))
    val state: StateFlow<TimerUiState> = _state.asStateFlow()

    private val _currentTaskId = MutableStateFlow<Long?>(null)

    /** 当前关联的任务 id；未关联为 null。 */
    val currentTaskId: StateFlow<Long?> = _currentTaskId.asStateFlow()

    private var tickerJob: Job? = null
    private var serviceRunning = false
    private var phaseStartedAt: Long = clock.wallTimeMillis()
    private var lastServiceSync = 0L
    private var taskTitle: String? = null
    private var selectedTaskId: Long? = null

    /**
     * 当前阶段实例的全局唯一 ID。
     *
     * 兼作 Room `sessions.completion_key`：同一实例的完成 / 放弃记录靠它做数据库级互斥。
     * 每次进入一个新阶段（开始、跳过、推进、重置、恢复加载）都换一个，
     * 暂停 / 继续则保持不变 —— 它们是同一个阶段实例。
     */
    private var phaseInstanceId: String = newInstanceId()

    /**
     * 闹钟是否正在响。
     *
     * 这个标记不放进状态机：它不是计时状态，而是「有一个提醒在等用户处理」的 UI 事实。
     * 放在这里是因为它和铃声生命周期必须严格对齐 —— 铃声停了标记就得清掉，
     * 否则用户会看到一个永远按不掉的横幅。
     */
    private var alarmRinging = false

    /** 刚自然结束的阶段，响铃期间保留以供通知栏显示「XX 已完成」，按停或切换操作后清空。 */
    private var completedPhase: TimerPhase? = null

    /** 上一次「重置」前的快照（含待提交放弃记录），供 Snackbar 撤销用。 */
    private val resetUndoBuffer = ResetUndoBuffer()

    /** 冷启动恢复是否已经落定；到点广播与后续操作都要等它。 */
    private val recoveryDone = CompletableDeferred<Unit>()

    /** 用户是否已经抢先操作过（恢复不再回滚用户点击）。 */
    private var userActed = false

    /** 通知栏「停止闹钟」是否在冷启动恢复完成前到达（到达则恢复时不补响铃）。 */
    private var pendingNotificationDismiss = false

    /** 最近一次快照写盘任务，供后台广播在 `goAsync().finish()` 前等待落盘完成。 */
    @Volatile
    private var lastPersistJob: Job? = null

    init {
        scope.launch {
            app.timerConfig.collect { config ->
                // 响铃期间状态机虽可能是 IDLE，也不该把「下一阶段时长」悄悄换掉：
                // 用户还在看刚结束那一段的提醒，下一阶段的时长等按停后再生效。
                if (!alarmRinging) machine.applyConfig(config)
                publish()
            }
        }
        scope.launch { restoreIfNeeded() }
    }

    /** 等待冷启动恢复落定（开机预热与到点广播都会 await 它）。 */
    suspend fun awaitRecovered() {
        recoveryDone.await()
    }

    /** 开始 / 暂停 / 继续。 */
    fun toggle() {
        markUserAction()
        // 闹钟还响着时按开始，等价于「我听见了，停掉它并开始下一阶段」。
        if (alarmRinging) {
            dismissAlarm(startNext = true)
            return
        }
        commitResetAbandon()
        completedPhase = null
        when (machine.status) {
            TimerStatus.IDLE -> {
                phaseInstanceId = newInstanceId()
                phaseStartedAt = clock.wallTimeMillis()
                machine.start(now())
                Logger.i("Timer", "开始计时：${machine.phase.label} ${machine.totalMillis / 1000}s")
            }

            TimerStatus.PAUSED -> {
                machine.resume(now())
                Logger.i("Timer", "继续计时")
            }

            TimerStatus.RUNNING -> {
                machine.pause(now())
                Logger.i("Timer", "暂停计时")
            }

            TimerStatus.COMPLETED -> Unit
        }
        afterStateChange()
    }

    /**
     * 按停闹钟。
     *
     * @param startNext 是否强制开始下一阶段；默认跟随「自动开始下一阶段」设置。
     *   传 true 时是「用户主动按了开始」的语义，与开关无关 —— 按了开始就该开始。
     */
    fun dismissAlarm(startNext: Boolean = app.autoStartNext.value) {
        if (!alarmRinging) return
        markUserAction()
        commitResetAbandon()
        PhaseAlerter.stopAll(app)
        alarmRinging = false
        completedPhase = null
        // 响铃期间收到的时长修改被暂缓应用；按停后立即让最新设置生效到下一阶段。
        machine.applyConfig(app.timerConfig.value)
        if (startNext && machine.status == TimerStatus.IDLE) {
            phaseInstanceId = newInstanceId()
            phaseStartedAt = clock.wallTimeMillis()
            machine.start(now())
            Logger.i("Timer", "按停闹钟并开始下一阶段：${machine.phase.label}")
        } else {
            Logger.i("Timer", "按停闹钟，停在 ${machine.phase.label} 起点")
        }
        afterStateChange()
    }

    /**
     * 通知栏「暂停 / 继续」按钮的异步入口。
     *
     * 先等冷启动恢复落定再调用 [toggle]，并在快照落盘后回调 [onDone]。
     */
    fun toggleFromNotification(onDone: () -> Unit = {}) {
        scope.launch {
            try {
                awaitRecovered()
                if (machine.status == TimerStatus.RUNNING ||
                    machine.status == TimerStatus.PAUSED ||
                    alarmRinging
                ) {
                    toggle()
                } else {
                    TimerService.cancelNotification(app)
                }
                flushPersistence()
            } finally {
                onDone()
            }
        }
    }

    /**
     * 通知栏「跳过」按钮的异步入口。
     *
     * 先等冷启动恢复落定再调用 [skip]，并在快照落盘后回调 [onDone]。
     */
    fun skipFromNotification(onDone: () -> Unit = {}) {
        scope.launch {
            try {
                awaitRecovered()
                if (machine.status == TimerStatus.RUNNING ||
                    machine.status == TimerStatus.PAUSED
                ) {
                    skip()
                } else {
                    TimerService.cancelNotification(app)
                }
                flushPersistence()
            } finally {
                onDone()
            }
        }
    }

    /**
     * 通知栏「停止闹钟」按钮的异步入口。
     *
     * 当进程在重启后或系统回收后被通知按钮冷启动时，必须先等恢复与设置加载落定
     * 再调用 [dismissAlarm]（同时抑制恢复期瞬时响铃），并在快照落盘后回调 [onDone]
     * 让服务安全 `stopSelf()`。
     */
    fun dismissAlarmFromNotification(onDone: () -> Unit = {}) {
        scope.launch {
            pendingNotificationDismiss = true
            try {
                awaitRecovered()
                if (alarmRinging) {
                    dismissAlarm()
                } else {
                    // 兜底清除可能残留的降级通知。
                    TimerService.cancelNotification(app)
                }
                flushPersistence()
            } finally {
                pendingNotificationDismiss = false
                onDone()
            }
        }
    }

    /**
     * 重置当前阶段。
     *
     * 重置前不立刻把放弃记录写入数据库，而是暂存进撤销缓冲：
     * - 用户点了「撤销」就直接丢弃，不会残留幽灵 `CANCELLED` 记录；
     * - 撤销提示消失或用户执行下一次操作时，再由 [commitResetAbandon] 正式落库。
     */
    fun reset(): Boolean {
        // 已经空闲时重置是空操作，别弹提示。
        if (machine.status == TimerStatus.IDLE && machine.remainingMillis == machine.totalMillis) {
            return false
        }
        markUserAction()
        val pendingAbandon = buildPendingAbandonOrNull()
        val flushed = resetUndoBuffer.capture(
            ResetSnapshot(
                phase = machine.phase,
                status = machine.status,
                remainingMillis = machine.remainingMillis,
                pendingAbandon = pendingAbandon,
            )
        )
        if (flushed != null) {
            persistAbandonedWork(flushed)
        }
        completedPhase = null
        machine.reset()
        // 重置后这一段会成为「新的一次尝试」：换幂等键，避免暂存的放弃记录
        // 与随后那次完成的 completion_key 撞车，把完成记录吃掉。
        phaseInstanceId = newInstanceId()
        Logger.i("Timer", "重置当前阶段")
        afterStateChange()
        return true
    }

    /** 撤销上一次重置；没有快照时返回 false。 */
    fun undoReset(): Boolean {
        val snapshot = resetUndoBuffer.undo() ?: return false
        markUserAction()
        machine.restore(
            phase = snapshot.phase,
            status = snapshot.status,
            remainingMillis = snapshot.remainingMillis,
            now = now()
        )
        if (snapshot.status == TimerStatus.RUNNING) {
            // 撤销回运行态时，把起点往回调已走过的那一段，否则入库的开始时间会偏。
            phaseStartedAt = clock.wallTimeMillis() - machine.elapsedMillis
        }
        Logger.i("Timer", "撤销重置：${machine.phase.label} ${machine.remainingMillis / 1000}s")
        afterStateChange()
        return true
    }

    /** 撤销窗口结束（或被新操作覆盖）时，将暂存的放弃记录真正落库。 */
    fun commitResetAbandon() {
        val pending = resetUndoBuffer.commit() ?: return
        persistAbandonedWork(pending)
    }

    /** 跳过当前阶段，直接进入下一阶段并继续计时。 */
    fun skip() {
        markUserAction()
        commitResetAbandon()
        // 跳过不该在闹钟响着的时候被用：用户按跳过是想「这一阶段不要了」，
        // 那先把闹钟停掉再跳，否则会一边跳阶段一边继续响。
        if (alarmRinging) {
            PhaseAlerter.stopAll(app)
            alarmRinging = false
        }
        completedPhase = null
        buildPendingAbandonOrNull()?.let { persistAbandonedWork(it) }
        machine.skip(now())
        phaseInstanceId = newInstanceId()
        phaseStartedAt = clock.wallTimeMillis()
        Logger.i("Timer", "跳过，进入 ${machine.phase.label}")
        afterStateChange()
    }

    /** 关联 / 取消关联当前计时任务。 */
    fun attachTask(taskId: Long?, title: String?) {
        markUserAction()
        selectedTaskId = taskId
        _currentTaskId.value = taskId
        taskTitle = title
        Logger.i("Timer", "关联任务：${title ?: "无"}")
        _state.update { it.copy(taskTitle = title) }
        // 关联任务也要落盘：进程被回收后恢复出来的计时必须还挂着同一个任务。
        persistSnapshot()
        if (serviceRunning) {
            syncService(force = true)
        }
    }

    /**
     * 备份恢复覆盖全部任务后，同步或解绑当前计时关联任务，
     * 避免残留已失效的 taskId 导致外键错误或任务标题错位。
     */
    fun syncBoundTaskAfterRestore(restoredTasks: List<Task>) {
        scope.launch {
            val currentId = selectedTaskId ?: return@launch
            val matched = restoredTasks.firstOrNull { it.id == currentId }
            if (matched == null || matched.isArchived) {
                attachTask(null, null)
            } else if (matched.title != taskTitle) {
                attachTask(matched.id, matched.title)
            }
        }
    }

    /** 设置页切换 DND 开关时立即同步系统勿扰状态。 */
    fun syncDnd() {
        scope.launch {
            applyDnd()
        }
    }

    /** 前台服务被系统销毁时复位本地运行标记。 */
    fun onServiceDestroyed() {
        scope.launch {
            serviceRunning = false
        }
    }

    /**
     * 到点广播的统一入口。
     *
     * 三条到点路径（协程 tick、[io.github.fernbyte2.pomora.service.TimerAlarmReceiver]、
     * 冷启动恢复结算）里，只有这里被广播专用入口调用；幂等与判定仍然收在
     * [onPhaseCompleted] 一处，因此协程 tick 抢先完成时这里什么都不会发生。
     *
     * @param expectedInstanceId 广播里携带的阶段实例 ID；为 null（极老的闹钟）时不做校验。
     */
    suspend fun onDeadlineAlarmFired(expectedInstanceId: String?) {
        awaitRecovered()
        var dbWriteJob: Job? = null
        withContext(Dispatchers.Main.immediate) {
            if (machine.status != TimerStatus.RUNNING) {
                Logger.i("Timer", "到点广播到来但当前不是运行态（${machine.status}），忽略")
                return@withContext
            }
            if (expectedInstanceId != null && expectedInstanceId != phaseInstanceId) {
                Logger.i(
                    "Timer",
                    "到点广播属于上一轮阶段（$expectedInstanceId ≠ $phaseInstanceId），忽略"
                )
                return@withContext
            }
            var event = machine.tick(now())
            publish()
            if (event !is TimerEvent.PhaseCompleted &&
                machine.remainingMillis in 1L..EARLY_WAKE_TOLERANCE_MS
            ) {
                // 系统提前几百毫秒把进程唤醒：在 goAsync() 10 秒窗口内原地等待到点直接结算，
                // 避免重排 setAndAllowWhileIdle 撞上 Android Doze 9 分钟节流导致提醒大延误。
                val currentInstance = phaseInstanceId
                val waitMs = machine.remainingMillis + EARLY_WAKE_PAD_MS
                Logger.d("Timer", "提前唤醒，剩余 ${machine.remainingMillis}ms，等待 ${waitMs}ms 后结算")
                delay(waitMs)
                if (machine.status != TimerStatus.RUNNING || phaseInstanceId != currentInstance) {
                    return@withContext
                }
                event = machine.tick(now())
                publish()
            }
            if (event is TimerEvent.PhaseCompleted) {
                dbWriteJob = onPhaseCompleted(event)
                return@withContext
            }
            // 若因系统极异常提前过久唤醒，重新排定至原定截止时刻。
            syncAlarm()
            syncService(force = true)
        }
        // 在广播释放 goAsync() 锁前确保数据库记录与快照均已落盘，防止 Doze 立即冻结进程丢写。
        dbWriteJob?.join()
        flushPersistence()
    }

    /** 语言切换时刷新运行中的前台通知文案。 */
    fun refreshNotificationLanguage() {
        scope.launch {
            if (serviceRunning) {
                syncService(force = true)
            }
        }
    }

    // ---------------------------------------------------------------- 恢复

    /**
     * 冷启动 / 进程被回收后的第一次恢复。
     *
     * 任何一个分支都要把 [recoveryDone] 完成掉 —— 否则到点广播会一直等在这里。
     */
    private suspend fun restoreIfNeeded() {
        try {
            // 先等用户设置加载完成，确保恢复期响铃/振动/耳机模式/勿扰开关/语言全部使用真实配置，
            // 不会因为冷启动竞态读到默认初值（例如把用户已开启的勿扰误关、或无视静音/耳机模式设置）。
            app.awaitSettingsLoaded()
            val snapshot = runCatching { store.load() }.getOrElse {
                Logger.w("Timer", "读取计时快照失败：${it.message}")
                null
            }
            if (userActed) {
                // 用户已经点过开始/暂停：以用户最新操作为准，不回滚。
                Logger.i("Timer", "用户已先操作，跳过冷启动恢复")
                return
            }
            if (snapshot == null) {
                restoreDndIfLeftOver()
                return
            }
            val decision = TimerRecoveryResolver.resolve(snapshot, clock)
            Logger.i("Timer", "冷启动恢复判定：$decision")
            // 上一个进程可能把系统勿扰留在了「仅优先」。新进程的内存标记是空的，
            // 不在这里认领回来，接下来 applyDnd() 会因为「系统已处于勿扰 → 不接管」
            // 而放弃所有权，等这一轮专注结束就再也关不掉了。
            if (runCatching { store.isDndTakenOver() }.getOrDefault(false)) {
                DndController.adoptOwnership(app)
            }
            applyRecovery(snapshot, decision)
        } catch (t: Throwable) {
            Logger.w("Timer", "恢复计时状态失败：${t.message}")
        } finally {
            if (!recoveryDone.isCompleted) recoveryDone.complete(Unit)
        }
    }

    private suspend fun applyRecovery(
        snapshot: ActiveTimerSnapshot,
        decision: RecoveryDecision,
    ) {
        if (decision == RecoveryDecision.NothingToRestore) {
            runCatching { store.clear() }
            restoreDndIfLeftOver()
            return
        }

        // 关联任务在所有有效恢复分支里都要带回来，否则通知栏与入库会丢任务。
        selectedTaskId = snapshot.taskId
        taskTitle = snapshot.taskTitle
        _currentTaskId.value = snapshot.taskId

        when (decision) {
            RecoveryDecision.NothingToRestore -> Unit

            is RecoveryDecision.RestoreRunning -> {
                phaseInstanceId = snapshot.phaseInstanceId
                phaseStartedAt = snapshot.phaseStartedAtWall
                machine.restoreSnapshot(
                    config = snapshot.toTimerConfig(),
                    phase = snapshot.phase,
                    status = TimerStatus.RUNNING,
                    remainingMillis = decision.remainingMillis,
                    completedWorkSessions = snapshot.completedWorkSessions,
                    now = now(),
                )
                publish()
                // 恢复后立刻重排闹钟并刷新快照里的 deadline / bootCount：
                // 重启后单调时钟已归零，旧快照的 elapsedDeadline 不再有效。
                syncAlarm()
                persistSnapshot()
                startTicker()
                ensureService()
                syncService(force = true)
                applyDnd()
            }

            is RecoveryDecision.RestorePaused -> {
                phaseInstanceId = snapshot.phaseInstanceId
                phaseStartedAt = snapshot.phaseStartedAtWall
                machine.restoreSnapshot(
                    config = snapshot.toTimerConfig(),
                    phase = snapshot.phase,
                    status = TimerStatus.PAUSED,
                    remainingMillis = decision.remainingMillis,
                    completedWorkSessions = snapshot.completedWorkSessions,
                    now = now(),
                )
                publish()
                syncAlarm()
                persistSnapshot()
                ensureService()
                syncService(force = true)
                applyDnd()
            }

            is RecoveryDecision.RestoreAlarmRinging -> {
                phaseInstanceId = snapshot.phaseInstanceId
                phaseStartedAt = snapshot.phaseStartedAtWall
                // 响铃期间状态机已经推进到下一阶段的起点（IDLE），这里原样还原，
                // 只把 alarmRinging / completedPhase 两个 UI 事实补回来。
                machine.restoreSnapshot(
                    config = snapshot.toTimerConfig(),
                    phase = snapshot.phase,
                    status = TimerStatus.IDLE,
                    remainingMillis = snapshot.remainingMillis
                        .coerceIn(0L, snapshot.phaseDurationMillis()),
                    completedWorkSessions = snapshot.completedWorkSessions,
                    now = now(),
                )
                alarmRinging = true
                completedPhase = snapshot.completedPhase
                publish()
                if (decision.audible && !pendingNotificationDismiss) {
                    // 十分钟内还值得出声：用户可能正等着这一下。
                    alert()
                }
                syncAlarm()
                persistSnapshot()
                ensureService()
                syncService(force = true)
                applyDnd()
            }

            is RecoveryDecision.SettleAndRing -> {
                // 阶段在进程缺席期间已经走完：先幂等补记完成记录，再进入响铃待按停态。
                val duration = snapshot.phaseDurationMillis()
                val startedAt = snapshot.phaseStartedAtWall
                val completedAt = decision.completedAtWall
                when (snapshot.phase) {
                    TimerPhase.WORK -> writer.recordCompletedWork(
                        taskId = snapshot.taskId,
                        startedAt = startedAt,
                        durationMillis = duration,
                        completedAt = completedAt,
                        completionKey = snapshot.phaseInstanceId,
                    )

                    TimerPhase.SHORT_BREAK, TimerPhase.LONG_BREAK ->
                        writer.recordCompletedBreak(
                            startedAt = startedAt,
                            durationMillis = duration,
                            completedAt = completedAt,
                            completionKey = snapshot.phaseInstanceId,
                        )
                }
                // 把「刚走完这一段」挪到状态机的 COMPLETED 瞬间态，再按正常流程推进 ——
                // 下一阶段该是短休还是长休的判定只有 nextPhase() 一处，不能在这里重写一份。
                machine.restoreSnapshot(
                    config = snapshot.toTimerConfig(),
                    phase = snapshot.phase,
                    status = TimerStatus.COMPLETED,
                    remainingMillis = 0L,
                    completedWorkSessions = snapshot.completedWorkSessions +
                        if (snapshot.phase == TimerPhase.WORK) 1 else 0,
                    now = now(),
                )
                completedPhase = snapshot.phase
                machine.advance(now(), autoStart = false)
                phaseInstanceId = newInstanceId()
                phaseStartedAt = clock.wallTimeMillis()
                alarmRinging = true
                publish()
                if (decision.audible && !pendingNotificationDismiss) {
                    alert()
                }
                Logger.i("Timer", "补记完成记录并进入响铃待按停：${snapshot.phase.label}")
                syncAlarm()
                persistSnapshot()
                ensureService()
                syncService(force = true)
                applyDnd()
            }

            RecoveryDecision.RestoreIdle -> {
                // 保留阶段与轮次，但回落到空闲：可以应用最新设置。
                val config = snapshot.toTimerConfig()
                machine.restoreSnapshot(
                    config = config,
                    phase = snapshot.phase,
                    status = TimerStatus.IDLE,
                    remainingMillis = config.durationOf(snapshot.phase),
                    completedWorkSessions = snapshot.completedWorkSessions,
                    now = now(),
                )
                machine.applyConfig(app.timerConfig.value)
                phaseInstanceId = snapshot.phaseInstanceId
                phaseStartedAt = snapshot.phaseStartedAtWall
                publish()
                syncAlarm()
                persistSnapshot()
                applyDnd()
            }
        }
        notifyExternalSurfaces()
    }

    /**
     * 上次进程退出时系统勿扰还被我们占着，但现在已没有任何计时：把勿扰还给用户。
     *
     * 不处理就会出现「进程被强杀 → 手机永久停在仅优先」这种最糟糕的副作用。
     */
    private suspend fun restoreDndIfLeftOver() {
        val tookOver = runCatching { store.isDndTakenOver() }.getOrDefault(false)
        if (tookOver) {
            Logger.i("Timer", "发现遗留的勿扰接管标记，恢复系统勿扰")
            DndController.restoreAfterRecovery(app)
        }
    }

    // -------------------------------------------------------- 状态跃迁副作用

    private fun afterStateChange() {
        publish()
        applyDnd()
        syncAlarm()
        persistSnapshot()
        notifyExternalSurfaces()
        when (machine.status) {
            TimerStatus.RUNNING -> {
                startTicker()
                ensureService()
                syncService(force = true)
            }

            TimerStatus.PAUSED -> {
                stopTicker()
                ensureService()
                syncService(force = true)
            }

            TimerStatus.IDLE, TimerStatus.COMPLETED -> {
                stopTicker()
                if (alarmRinging) {
                    // 闹钟还响着：服务必须留着，否则通知栏上那个「停止闹钟」按钮就没了，
                    // 用户锁屏时就彻底按不到了。
                    ensureService()
                    syncService(force = true)
                } else {
                    stopService()
                }
            }
        }
    }

    private fun startTicker() {
        if (tickerJob?.isActive == true) return
        tickerJob = scope.launch {
            while (isActive && machine.status == TimerStatus.RUNNING) {
                delay(TICK_INTERVAL_MS)
                // 这里只更新内存状态，不写盘：200ms 一次的写盘会把闪存和电量一起烧掉。
                val event = machine.tick(now())
                publish()
                if (event is TimerEvent.PhaseCompleted) {
                    onPhaseCompleted(event)
                } else {
                    syncService()
                }
            }
        }
    }

    private fun stopTicker() {
        tickerJob?.cancel()
        tickerJob = null
    }

    /**
     * 阶段自然走完。
     *
     * 顺序很重要：先把这一段落库（此时 [machine] 还停在这一段的末尾，
     * 拿得到正确的阶段与时长），记下 [completedPhase]，再推进到下一阶段并**停在起点**，
     * 最后响铃并把服务同步成「闹钟中」的样子。
     *
     * 落库带 [phaseInstanceId]：闹钟广播与协程 tick 可能几乎同时到，
     * 唯一索引会让第二条变成空操作，任务番茄数只加一次。
     */
    private fun onPhaseCompleted(event: TimerEvent.PhaseCompleted): Job {
        val wallNow = clock.wallTimeMillis()
        val startedAt = phaseStartedAt
        val dbWriteJob = if (event.phase == TimerPhase.WORK) {
            val duration = machine.config.workMillis
            val taskId = selectedTaskId
            val key = phaseInstanceId
            Logger.i("Timer", "完成一个专注（第 ${event.completedWorkSessions} 个），写入记录")
            ioScope.launch {
                writer.recordCompletedWork(
                    taskId = taskId,
                    startedAt = startedAt,
                    durationMillis = duration,
                    completedAt = wallNow,
                    completionKey = key,
                )
            }
        } else {
            // 休息也落库，统计页才算得出「专注 vs 休息」的比例。
            val duration = machine.config.durationOf(event.phase)
            val key = phaseInstanceId
            Logger.d("Timer", "完成 ${event.phase.label}，写入记录")
            ioScope.launch {
                writer.recordCompletedBreak(
                    startedAt = startedAt,
                    durationMillis = duration,
                    completedAt = wallNow,
                    completionKey = key,
                )
            }
        }
        commitResetAbandon()

        completedPhase = event.phase
        // 推进到下一阶段，但不开跑 —— 等用户按停闹钟。
        machine.advance(now(), autoStart = false)
        // 下一阶段是全新实例：新的幂等键，否则它的完成记录会被这一段的 key 顶掉。
        phaseInstanceId = newInstanceId()
        phaseStartedAt = wallNow
        alarmRinging = true
        alert()
        publish()
        applyDnd()
        syncAlarm()
        persistSnapshot()
        stopTicker()
        ensureService()
        syncService(force = true)
        notifyExternalSurfaces()
        return dbWriteJob
    }

    /** 仅在状态跃迁时通知系统快捷磁贴与桌面小组件刷新（绝不在 200ms tick 中调用）。 */
    private fun notifyExternalSurfaces() {
        PomoraTileService.requestUpdate(app)
        PomoraWidgetProvider.requestUpdate(app)
    }

    private fun buildPendingAbandonOrNull(): PendingAbandon? {
        if (machine.phase != TimerPhase.WORK) return null
        if (machine.status != TimerStatus.RUNNING && machine.status != TimerStatus.PAUSED) return null
        val elapsed = machine.elapsedMillis
        if (elapsed < TimerSessionWriter.MIN_ABANDON_MILLIS) return null
        return PendingAbandon(
            taskId = selectedTaskId,
            startedAt = phaseStartedAt,
            elapsedMillis = elapsed,
            completionKey = phaseInstanceId,
        )
    }

    private fun persistAbandonedWork(abandon: PendingAbandon) {
        ioScope.launch {
            writer.recordAbandonedWork(
                taskId = abandon.taskId,
                startedAt = abandon.startedAt,
                elapsedMillis = abandon.elapsedMillis,
                completionKey = abandon.completionKey,
            )
        }
    }

    // ------------------------------------------------------- 快照与闹钟排布

    /**
     * 把当前状态异步写进 `active_timer_snapshot`。
     *
     * 只在状态跃迁（开始 / 暂停 / 继续 / 重置 / 撤销 / 跳过 / 阶段完成 / 按停 / 关联任务）
     * 与冷启动恢复后调用；ticker 每 200ms 跑一次，绝不能走到这里。
     */
    private fun persistSnapshot(): Job {
        val snapshot = buildSnapshot()
        val job = persistScope.launch {
            runCatching {
                if (snapshot == null) store.clear() else store.save(snapshot)
            }.onFailure { Logger.w("Timer", "写入计时快照失败：${it.message}") }
        }
        lastPersistJob = job
        return job
    }

    /** 等待最近一次已提交的快照写盘完成（供广播/通知回调退出前调用）。 */
    private suspend fun flushPersistence() {
        lastPersistJob?.join()
    }

    /** 当前的持久化快照；已经完全回到干净空闲态时返回 null（此时应清空快照）。 */
    private fun buildSnapshot(): ActiveTimerSnapshot? {
        val cleanIdle = machine.phase == TimerPhase.WORK &&
            machine.status == TimerStatus.IDLE &&
            machine.completedWorkSessions == 0 &&
            !alarmRinging &&
            selectedTaskId == null &&
            taskTitle == null
        if (cleanIdle) return null

        val config = machine.config
        val wallNow = clock.wallTimeMillis()
        val elapsedNow = clock.elapsedRealtime()
        val deadlineElapsed = machine.currentDeadlineElapsed
        // RUNNING 态下 machine.remainingMillis 只在 tick 时更新，这里按 deadline 现算一次，
        // 快照里留一个「写入瞬间」的准确剩余值，供两个 deadline 都缺失的极老快照兜底。
        val remaining = if (deadlineElapsed != null) {
            (deadlineElapsed - elapsedNow).coerceIn(0L, config.durationOf(machine.phase))
        } else {
            machine.remainingMillis
        }
        return ActiveTimerSnapshot(
            phase = machine.phase,
            status = machine.status,
            remainingMillis = remaining,
            workMillis = config.workMillis,
            shortBreakMillis = config.shortBreakMillis,
            longBreakMillis = config.longBreakMillis,
            longBreakInterval = config.longBreakInterval,
            completedWorkSessions = machine.completedWorkSessions,
            taskId = selectedTaskId,
            taskTitle = taskTitle,
            phaseStartedAtWall = phaseStartedAt,
            phaseInstanceId = phaseInstanceId,
            elapsedDeadline = deadlineElapsed,
            wallDeadline = deadlineElapsed?.let { wallNow + (it - elapsedNow) },
            bootCount = clock.bootCount(),
            alarmRinging = alarmRinging,
            completedPhase = completedPhase,
            savedAtWall = wallNow,
        )
    }

    /**
     * 让闹钟排布与当前状态一致：运行中排一次到点唤醒，其余状态一律取消。
     *
     * 用状态机暴露的 [TimerStateMachine.currentDeadlineElapsed] 而不是自己算
     * `now + remaining`，两处各算一遍会差出微秒级，闹钟与 tick 的到点判定就对不齐。
     */
    private fun syncAlarm() {
        val deadline = machine.currentDeadlineElapsed
        if (machine.status == TimerStatus.RUNNING && deadline != null) {
            alarmScheduler.schedule(deadline, phaseInstanceId)
        } else {
            alarmScheduler.cancel()
        }
    }

    // ------------------------------------------------------------ 前台服务

    private fun ensureService() {
        if (serviceRunning && TimerService.isForegroundRunning) return
        if (TimerService.start(app, notificationState())) {
            serviceRunning = true
            lastServiceSync = now()
        } else if (machine.status == TimerStatus.RUNNING || alarmRinging) {
            // 极端后台场景（targetSdk 35+ 对 FGS 的启动限制）下前台服务起不来：
            // 降级成一条普通通知，至少用户还看得见这一次提醒、点得进 App。
            TimerService.postFallbackNotification(app, notificationState())
        }
    }

    private fun syncService(force: Boolean = false) {
        if (!serviceRunning || !TimerService.isForegroundRunning) {
            if (machine.status == TimerStatus.RUNNING || alarmRinging) ensureService()
            return
        }
        val current = now()
        if (!force && current - lastServiceSync < SERVICE_SYNC_INTERVAL_MS) return
        lastServiceSync = current
        TimerService.update(app, notificationState())
    }

    private fun stopService() {
        // 即使前台服务未运行（例如 BootCompletedReceiver 或 FGS 受限发的降级通知），
        // 也必须把同 ID 的通知清掉，否则用户按停闹钟后通知会一直残留。
        TimerService.cancelNotification(app)
        if (!serviceRunning && !TimerService.isForegroundRunning) return
        TimerService.stop(app)
        serviceRunning = false
    }

    private fun notificationState(): TimerNotificationState {
        val res = app.appLocalizedContext().resources
        val snapshot = _state.value
        val phaseLabel = res.getString(snapshot.phase.labelRes)
        val completedLabel = res.getString(resolveNotificationCompletedPhase(snapshot).labelRes)
        val title = when {
            snapshot.alarmRinging -> res.getString(R.string.notification_phase_completed, completedLabel)
            snapshot.status == TimerStatus.PAUSED ->
                res.getString(R.string.notification_paused, phaseLabel, snapshot.timeText)
            else -> res.getString(R.string.notification_running, phaseLabel, snapshot.timeText)
        }
        val progressPercent = if (app.simplifiedProgress.value) {
            (snapshot.progress * 100).toInt()
        } else {
            (snapshot.roundProgress * 100).toInt()
        }
        return TimerNotificationState(
            title = title,
            text = snapshot.taskTitle ?: res.getString(R.string.timer_no_task),
            progressPercent = progressPercent,
            alarmRinging = snapshot.alarmRinging,
            isPaused = snapshot.status == TimerStatus.PAUSED,
        )
    }

    private fun publish() {
        _state.value = machine.toUiState(taskTitle).copy(
            alarmRinging = alarmRinging,
            completedPhase = completedPhase,
        )
    }

    private fun now(): Long = clock.elapsedRealtime()

    private fun markUserAction() {
        userActed = true
    }

    /**
     * 按当前状态同步系统勿扰。
     *
     * 只在「专注计时真的在跑」时开勿扰：休息时不该拦消息，
     * 暂停时也不该拦 —— 用户暂停往往正是为了处理别的事。
     */
    private fun applyDnd() {
        if (!app.dndEnabled.value) {
            DndController.restoreIfApplied(app)
            return
        }
        val shouldBlock = machine.status == TimerStatus.RUNNING && machine.phase == TimerPhase.WORK
        if (shouldBlock) {
            DndController.setEnabled(app, true)
        } else {
            DndController.restoreIfApplied(app)
        }
    }

    private fun alert() {
        PhaseAlerter.alert(
            context = app,
            ringEnabled = app.ringEnabled.value,
            vibrateEnabled = app.vibrateEnabled.value,
            ringtoneUri = app.ringtoneUri.value,
            volume = app.ringVolume.value,
            headphoneMode = app.headphoneMode.value,
            vibrationOnMillis = app.vibrationOnMillis.value,
            vibrationOffMillis = app.vibrationOffMillis.value,
            vibrationAmplitude = app.vibrationAmplitude.value
        )
    }

    private fun TimerStateMachine.toUiState(title: String?) = TimerUiState(
        phase = phase,
        status = status,
        remainingMillis = remainingMillis,
        totalMillis = totalMillis,
        completedWorkSessions = completedWorkSessions,
        longBreakInterval = config.longBreakInterval,
        taskTitle = title,
        upcomingPhase = upcomingPhase(),
        upcomingMillis = config.durationOf(upcomingPhase()),
        roundPhases = roundTimeline(),
        currentPhaseIndex = roundIndex(),
        roundElapsedMillis = roundProgress().first,
        roundTotalMillis = roundProgress().second,
        alarmRinging = alarmRinging,
        completedPhase = completedPhase,
    )

    companion object {
        private const val TICK_INTERVAL_MS = 200L
        private const val SERVICE_SYNC_INTERVAL_MS = 1_000L

        /** 系统提前唤醒的宽容窗口：剩余时间落在这个范围内就补排一次短闹钟。 */
        private const val EARLY_WAKE_TOLERANCE_MS = 2_000L

        /** 补排短闹钟时多留的一点余量，确保不会再次提前触发。 */
        private const val EARLY_WAKE_PAD_MS = 50L

        /** 闹钟响铃时用于通知标题的「刚完成阶段」解析，供单测直接验证。 */
        internal fun resolveNotificationCompletedPhase(state: TimerUiState): TimerPhase =
            state.completedPhase ?: state.phase

        private fun newInstanceId(): String = UUID.randomUUID().toString()
    }
}

/** 待落库的放弃会话信息（在重置撤销窗口关闭前暂存，撤销后直接丢弃）。 */
internal data class PendingAbandon(
    val taskId: Long?,
    val startedAt: Long,
    val elapsedMillis: Long,
    /** 这次放弃所属的阶段实例；作为 `sessions.completion_key` 与完成记录互斥。 */
    val completionKey: String? = null,
)

/** 重置前的状态快照。 */
internal data class ResetSnapshot(
    val phase: TimerPhase,
    val status: TimerStatus,
    val remainingMillis: Long,
    val pendingAbandon: PendingAbandon?,
)

/** 纯 Kotlin 撤销缓冲区：将「重置暂存 / 撤销取消落库 / 窗口结束落库」隔离以便 JVM 单元测试。 */
internal class ResetUndoBuffer {
    private var snapshot: ResetSnapshot? = null

    /**
     * 存入新的重置快照；若上一次仍有未提交的放弃记录，将其返回给调用方落库。
     */
    fun capture(next: ResetSnapshot): PendingAbandon? {
        val previous = snapshot?.pendingAbandon
        snapshot = next
        return previous
    }

    /** 撤销本次重置，返回原快照并丢弃暂存的放弃记录。 */
    fun undo(): ResetSnapshot? {
        val current = snapshot ?: return null
        snapshot = null
        return current
    }

    /** 撤销窗口结束或被新动作覆盖时提交暂存的放弃记录。 */
    fun commit(): PendingAbandon? {
        val pending = snapshot?.pendingAbandon
        snapshot = null
        return pending
    }
}

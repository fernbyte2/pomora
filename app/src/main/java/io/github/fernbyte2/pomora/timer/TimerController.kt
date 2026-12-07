package io.github.fernbyte2.pomora.timer

import android.os.SystemClock
import io.github.fernbyte2.pomora.PomoraApplication
import io.github.fernbyte2.pomora.R
import io.github.fernbyte2.pomora.data.model.Task
import io.github.fernbyte2.pomora.data.repository.TimerSessionWriter
import io.github.fernbyte2.pomora.logger.Logger
import io.github.fernbyte2.pomora.service.DndController
import io.github.fernbyte2.pomora.service.PhaseAlerter
import io.github.fernbyte2.pomora.service.TimerNotificationState
import io.github.fernbyte2.pomora.service.TimerService
import io.github.fernbyte2.pomora.util.TimerEvent
import io.github.fernbyte2.pomora.util.TimerPhase
import io.github.fernbyte2.pomora.util.TimerStateMachine
import io.github.fernbyte2.pomora.util.TimerStatus
import io.github.fernbyte2.pomora.util.appLocalizedContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * 应用级计时控制器：状态机 + 协程 ticker + 前台服务通知 + 入库。
 *
 * 状态机和本地可变状态全部在主线程（`Dispatchers.Main.immediate`）串行读写，
 * 避免 UI 操作与后台 ticker 并发竞争无锁的 [TimerStateMachine]；
 * 数据库写入单独切到 `Dispatchers.IO` 异步执行。
 *
 * 阶段结束语义：时间到了先响铃 + 振动，同时把状态机推进到下一阶段的起点并停住，
 * 并在 [completedPhase] 中保留刚结束的阶段供通知栏准确展示；用户按停闹钟之后，
 * 再按「自动开始下一阶段」的开关决定要不要接着计时。
 */
class TimerController(private val app: PomoraApplication) {

    /** 状态机串行调度域（主线程）；数据库写入显式切到 Dispatchers.IO。 */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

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
    private var phaseStartedAt: Long = System.currentTimeMillis()
    private var lastServiceSync = 0L
    private var taskTitle: String? = null
    private var selectedTaskId: Long? = null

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

    init {
        scope.launch {
            app.timerConfig.collect { config ->
                machine.applyConfig(config)
                publish()
            }
        }
    }

    /** 开始 / 暂停 / 继续。 */
    fun toggle() {
        // 闹钟还响着时按开始，等价于「我听见了，停掉它并开始下一阶段」。
        if (alarmRinging) {
            dismissAlarm(startNext = true)
            return
        }
        commitResetAbandon()
        completedPhase = null
        when (machine.status) {
            TimerStatus.IDLE -> {
                phaseStartedAt = System.currentTimeMillis()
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
        commitResetAbandon()
        PhaseAlerter.stopAll(app)
        alarmRinging = false
        completedPhase = null
        if (startNext && machine.status == TimerStatus.IDLE) {
            phaseStartedAt = System.currentTimeMillis()
            machine.start(now())
            Logger.i("Timer", "按停闹钟并开始下一阶段：${machine.phase.label}")
        } else {
            Logger.i("Timer", "按停闹钟，停在 ${machine.phase.label} 起点")
        }
        afterStateChange()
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
        Logger.i("Timer", "重置当前阶段")
        afterStateChange()
        return true
    }

    /** 撤销上一次重置；没有快照时返回 false。 */
    fun undoReset(): Boolean {
        val snapshot = resetUndoBuffer.undo() ?: return false
        machine.restore(
            phase = snapshot.phase,
            status = snapshot.status,
            remainingMillis = snapshot.remainingMillis,
            now = now()
        )
        if (snapshot.status == TimerStatus.RUNNING) {
            // 撤销回运行态时，把起点往回调已走过的那一段，否则入库的开始时间会偏。
            phaseStartedAt = System.currentTimeMillis() - machine.elapsedMillis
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
        phaseStartedAt = System.currentTimeMillis()
        Logger.i("Timer", "跳过，进入 ${machine.phase.label}")
        afterStateChange()
    }

    /** 关联 / 取消关联当前计时任务。 */
    fun attachTask(taskId: Long?, title: String?) {
        selectedTaskId = taskId
        _currentTaskId.value = taskId
        taskTitle = title
        Logger.i("Timer", "关联任务：${title ?: "无"}")
        _state.update { it.copy(taskTitle = title) }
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
            if (matched == null) {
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

    private fun afterStateChange() {
        publish()
        applyDnd()
        when (machine.status) {
            TimerStatus.RUNNING -> {
                startTicker()
                ensureService()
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
     */
    private fun onPhaseCompleted(event: TimerEvent.PhaseCompleted) {
        val wallNow = System.currentTimeMillis()
        val startedAt = phaseStartedAt
        if (event.phase == TimerPhase.WORK) {
            val duration = machine.config.workMillis
            val taskId = selectedTaskId
            ioScope.launch {
                writer.recordCompletedWork(
                    taskId = taskId,
                    startedAt = startedAt,
                    durationMillis = duration,
                    completedAt = wallNow
                )
            }
            Logger.i("Timer", "完成一个专注（第 ${event.completedWorkSessions} 个），写入记录")
        } else {
            // 休息也落库，统计页才算得出「专注 vs 休息」的比例。
            val duration = machine.config.durationOf(event.phase)
            ioScope.launch {
                writer.recordCompletedBreak(
                    startedAt = startedAt,
                    durationMillis = duration,
                    completedAt = wallNow
                )
            }
            Logger.d("Timer", "完成 ${event.phase.label}，写入记录")
        }
        commitResetAbandon()

        completedPhase = event.phase
        // 推进到下一阶段，但不开跑 —— 等用户按停闹钟。
        machine.advance(now(), autoStart = false)
        alarmRinging = true
        alert()
        publish()
        applyDnd()
        stopTicker()
        ensureService()
        syncService(force = true)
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
        )
    }

    private fun persistAbandonedWork(abandon: PendingAbandon) {
        ioScope.launch {
            writer.recordAbandonedWork(
                taskId = abandon.taskId,
                startedAt = abandon.startedAt,
                elapsedMillis = abandon.elapsedMillis,
            )
        }
    }

    private fun ensureService() {
        if (serviceRunning && TimerService.isForegroundRunning) return
        if (TimerService.start(app, notificationState())) {
            serviceRunning = true
            lastServiceSync = now()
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
        if (!serviceRunning && !TimerService.isForegroundRunning) return
        TimerService.stop(app)
        serviceRunning = false
    }

    /** 语言切换时刷新运行中的前台通知文案。 */
    fun refreshNotificationLanguage() {
        scope.launch {
            if (serviceRunning) {
                syncService(force = true)
            }
        }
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
            alarmRinging = snapshot.alarmRinging
        )
    }

    private fun publish() {
        _state.value = machine.toUiState(taskTitle).copy(
            alarmRinging = alarmRinging,
            completedPhase = completedPhase,
        )
    }

    private fun now(): Long = SystemClock.elapsedRealtime()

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

        /** 闹钟响铃时用于通知标题的「刚完成阶段」解析，供单测直接验证。 */
        internal fun resolveNotificationCompletedPhase(state: TimerUiState): TimerPhase =
            state.completedPhase ?: state.phase
    }
}

/** 待落库的放弃会话信息（在重置撤销窗口关闭前暂存，撤销后直接丢弃）。 */
internal data class PendingAbandon(
    val taskId: Long?,
    val startedAt: Long,
    val elapsedMillis: Long,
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

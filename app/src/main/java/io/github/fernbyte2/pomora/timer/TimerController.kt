package io.github.fernbyte2.pomora.timer

import android.os.SystemClock
import io.github.fernbyte2.pomora.PomoraApplication
import io.github.fernbyte2.pomora.R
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
 * 放在 Application 作用域（不是 ViewModel 里），这样页面销毁/旋转不会丢计时；
 * 计时期间由前台服务保活，通知每秒刷新。
 *
 * 阶段 14 改变了「阶段走完」的语义（对齐 Tomato）：
 * 时间到了不再自己往下跑，而是响铃 + 振动，同时把状态机推进到**下一阶段的起点并停住**。
 * 用户按停闹钟之后，才按「自动开始下一阶段」的开关决定要不要接着计时。
 * 这样「响铃」才真的是一个需要被处理的提醒，而不是一个被忽略的背景音。
 */
class TimerController(private val app: PomoraApplication) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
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

    /**
     * 上一次「重置」前的快照，供撤销用。
     *
     * 只保留最近一次：连续重置两次，第一次的快照已被覆盖，
     * 撤销回去也只是回到第二次重置前的状态 —— 这与用户的直觉一致。
     */
    private var undoSnapshot: ResetSnapshot? = null

    /** 重置前的状态快照。 */
    private data class ResetSnapshot(
        val phase: TimerPhase,
        val status: TimerStatus,
        val remainingMillis: Long
    )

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
        PhaseAlerter.stopAll(app)
        alarmRinging = false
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
     * 重置是不可逆的用户预期里最容易被误触的一个动作，所以这里留一份快照，
     * 计时页可以弹一条带「撤销」的提示。返回是否真的产生了可撤销的快照。
     */
    fun reset(): Boolean {
        // 已经空闲时重置是空操作，别弹提示。
        if (machine.status == TimerStatus.IDLE && machine.remainingMillis == machine.totalMillis) {
            return false
        }
        undoSnapshot = ResetSnapshot(
            phase = machine.phase,
            status = machine.status,
            remainingMillis = machine.remainingMillis
        )
        recordAbandonedIfNeeded()
        machine.reset()
        Logger.i("Timer", "重置当前阶段")
        afterStateChange()
        return true
    }

    /** 撤销上一次重置；没有快照时返回 false。 */
    fun undoReset(): Boolean {
        val snapshot = undoSnapshot ?: return false
        undoSnapshot = null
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

    /** 跳过当前阶段，直接进入下一阶段并继续计时。 */
    fun skip() {
        // 跳过不该在闹钟响着的时候被用：用户按跳过是想「这一阶段不要了」，
        // 那先把闹钟停掉再跳，否则会一边跳阶段一边继续响。
        if (alarmRinging) {
            PhaseAlerter.stopAll(app)
            alarmRinging = false
        }
        undoSnapshot = null
        recordAbandonedIfNeeded()
        machine.skip(now())
        phaseStartedAt = System.currentTimeMillis()
        Logger.i("Timer", "跳过 ${machine.phase.label}")
        afterStateChange()
    }

    /** 关联 / 取消关联当前计时任务。 */
    fun attachTask(taskId: Long?, title: String?) {
        selectedTaskId = taskId
        _currentTaskId.value = taskId
        taskTitle = title
        Logger.i("Timer", "关联任务：${title ?: "无"}")
        _state.update { it.copy(taskTitle = title) }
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
     * 拿得到正确的阶段与时长），再推进到下一阶段并**停在起点**，
     * 最后响铃并把服务同步成「闹钟中」的样子。
     */
    private fun onPhaseCompleted(event: TimerEvent.PhaseCompleted) {
        val wallNow = System.currentTimeMillis()
        val startedAt = phaseStartedAt
        if (event.phase == TimerPhase.WORK) {
            val duration = machine.config.workMillis
            val taskId = selectedTaskId
            scope.launch {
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
            scope.launch {
                writer.recordCompletedBreak(
                    startedAt = startedAt,
                    durationMillis = duration,
                    completedAt = wallNow
                )
            }
            Logger.d("Timer", "完成 ${event.phase.label}，写入记录")
        }
        undoSnapshot = null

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

    private fun recordAbandonedIfNeeded() {
        if (machine.phase != TimerPhase.WORK) return
        if (machine.status != TimerStatus.RUNNING && machine.status != TimerStatus.PAUSED) return
        val elapsed = machine.elapsedMillis
        if (elapsed < TimerSessionWriter.MIN_ABANDON_MILLIS) return
        val startedAt = phaseStartedAt
        val taskId = selectedTaskId
        scope.launch {
            writer.recordAbandonedWork(taskId = taskId, startedAt = startedAt, elapsedMillis = elapsed)
        }
    }

    private fun ensureService() {
        if (serviceRunning) return
        TimerService.start(app, notificationState())
        serviceRunning = true
        lastServiceSync = now()
    }

    private fun syncService(force: Boolean = false) {
        if (!serviceRunning) {
            if (machine.status == TimerStatus.RUNNING || alarmRinging) ensureService()
            return
        }
        val current = now()
        if (!force && current - lastServiceSync < SERVICE_SYNC_INTERVAL_MS) return
        lastServiceSync = current
        TimerService.update(app, notificationState())
    }

    private fun stopService() {
        if (!serviceRunning) return
        TimerService.stop(app)
        serviceRunning = false
    }

    /**
     * 通知栏内容。
     *
     * 阶段 14 起两处改动：
     * - 进度默认显示**整轮**（[TimerUiState.roundProgress]），只有开了「简化进度」才退回单阶段。
     *   这是用户明确要求的默认值：单阶段进度在休息时总是从 0 重新开始，看不出「今天还剩几轮」。
     * - 闹钟响着时标题换成「XX 已完成」，并让服务挂上「停止闹钟」按钮。
     */
    /** 语言切换时刷新运行中的前台通知文案。 */
    fun refreshNotificationLanguage() {
        if (serviceRunning) {
            syncService(force = true)
        }
    }

    private fun notificationState(): TimerNotificationState {
        val res = app.appLocalizedContext().resources
        val snapshot = _state.value
        val phaseLabel = res.getString(snapshot.phase.labelRes)
        val title = when {
            snapshot.alarmRinging -> res.getString(R.string.notification_phase_completed, phaseLabel)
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
        _state.value = machine.toUiState(taskTitle).copy(alarmRinging = alarmRinging)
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

    /**
     * 阶段结束提醒。
     *
     * 开关与铃声都读 [PomoraApplication] 的 StateFlow：设置页改完立刻生效，
     * 不需要把配置再传一遍进来。
     */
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
        alarmRinging = alarmRinging
    )

    companion object {
        private const val TICK_INTERVAL_MS = 200L
        private const val SERVICE_SYNC_INTERVAL_MS = 1_000L
    }
}

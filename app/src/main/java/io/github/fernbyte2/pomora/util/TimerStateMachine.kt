package io.github.fernbyte2.pomora.util

/** 状态机向外抛出的业务事件。 */
sealed interface TimerEvent {
    /** 当前阶段自然结束。 */
    data class PhaseCompleted(
        val phase: TimerPhase,
        val completedWorkSessions: Int
    ) : TimerEvent

    /** 用户跳过当前阶段。 */
    data class PhaseSkipped(val phase: TimerPhase) : TimerEvent
}

/**
 * 纯 Kotlin 计时状态机：不依赖 Android / 协程，时间由调用方传入（`SystemClock.elapsedRealtime()`），
 * 因此可以在 JVM 单元测试里用虚拟时钟驱动。
 *
 * 状态流转：IDLE --start--> RUNNING --pause--> PAUSED --resume--> RUNNING --tick 到 0--> COMPLETED
 * 阶段流转：WORK --> SHORT_BREAK / LONG_BREAK（每完成 [TimerConfig.longBreakInterval] 个专注）--> WORK
 */
class TimerStateMachine(initialConfig: TimerConfig = TimerConfig()) {

    var config: TimerConfig = initialConfig
        private set

    /** 运行中或暂停时切换方案暂存的新配置，进入下一阶段或重置时自动生效，不打断当前倒计时。 */
    private var pendingConfig: TimerConfig? = null

    val hasPendingConfig: Boolean
        get() = pendingConfig != null

    var phase: TimerPhase = TimerPhase.WORK
        private set

    var status: TimerStatus = TimerStatus.IDLE
        private set

    var remainingMillis: Long = config.durationOf(phase)
        private set

    var completedWorkSessions: Int = 0
        private set

    /** 运行中阶段的截止时刻（elapsedRealtime 基准）。 */
    private var deadline: Long = 0L

    /**
     * 运行中阶段的截止时刻（elapsedRealtime 基准）；非 RUNNING 时为 null。
     *
     * 对外暴露它，是为了让「写快照」与「排 AlarmManager」用同一个数 —— 各自拿
     * `now + remaining` 再算一遍会差出几百微秒到 1 毫秒，闹钟与状态机的到点判定就对不齐了。
     */
    val currentDeadlineElapsed: Long?
        get() = if (status == TimerStatus.RUNNING) deadline else null

    val totalMillis: Long
        get() = config.durationOf(phase)

    val elapsedMillis: Long
        get() = (totalMillis - remainingMillis).coerceAtLeast(0L)

    val progress: Float
        get() = if (totalMillis <= 0L) {
            0f
        } else {
            (elapsedMillis.toFloat() / totalMillis.toFloat()).coerceIn(0f, 1f)
        }

    /**
     * 应用新计时配置：
     * - 空闲态立即生效并刷新剩余时长；
     * - 运行中 / 暂停 / 刚结束态仅暂存至 [pendingConfig]，进入下一阶段或重置后生效，绝不突跳当前倒计时。
     */
    fun applyConfig(newConfig: TimerConfig) {
        if (status == TimerStatus.IDLE) {
            config = newConfig
            pendingConfig = null
            remainingMillis = config.durationOf(phase)
        } else {
            pendingConfig = newConfig
        }
    }

    fun start(now: Long) {
        if (status == TimerStatus.RUNNING || status == TimerStatus.COMPLETED) return
        deadline = now + remainingMillis
        status = TimerStatus.RUNNING
    }

    fun pause(now: Long) {
        if (status != TimerStatus.RUNNING) return
        remainingMillis = (deadline - now).coerceAtLeast(0L)
        status = TimerStatus.PAUSED
    }

    fun resume(now: Long) = start(now)

    /** 重置当前阶段（回到该阶段的完整时长，状态回到 IDLE；若有待生效方案则同步应用）。 */
    fun reset() {
        status = TimerStatus.IDLE
        pendingConfig?.let {
            config = it
            pendingConfig = null
        }
        remainingMillis = totalMillis
    }

    /** 重置整个番茄周期。 */
    fun resetAll() {
        phase = TimerPhase.WORK
        completedWorkSessions = 0
        status = TimerStatus.IDLE
        pendingConfig?.let {
            config = it
            pendingConfig = null
        }
        remainingMillis = config.workMillis
    }

    /**
     * 把状态机恢复到某个快照（「重置」后的撤销用）。
     *
     * 只恢复阶段、状态与剩余时间，不动 [completedWorkSessions]：
     * 重置本来就不改轮次，撤销自然也不该改。
     */
    fun restore(phase: TimerPhase, status: TimerStatus, remainingMillis: Long, now: Long) {
        this.phase = phase
        // COMPLETED 只是「刚走完、还没 advance」的瞬间态，恢复成它没有意义，按 IDLE 处理。
        this.status = if (status == TimerStatus.COMPLETED) TimerStatus.IDLE else status
        this.remainingMillis = remainingMillis.coerceIn(0L, config.durationOf(phase))
        if (this.status == TimerStatus.RUNNING) {
            deadline = now + this.remainingMillis
        }
    }

    /**
     * 从持久化快照完整还原状态机（含当前阶段绑定的 [TimerConfig] 与轮次计数）。
     *
     * 与 [restore] 的区别：那个只服务于「撤销重置」，不动配置与轮次；
     * 冷启动恢复必须把配置也一起还原 —— 否则用户后来在设置页改了时长，
     * 会把一个正在跑的 25 分钟专注悄悄改成 50 分钟。
     */
    fun restoreSnapshot(
        config: TimerConfig,
        phase: TimerPhase,
        status: TimerStatus,
        remainingMillis: Long,
        completedWorkSessions: Int,
        now: Long,
    ) {
        this.config = config
        this.phase = phase
        this.completedWorkSessions = completedWorkSessions.coerceAtLeast(0)
        // COMPLETED 只是「刚走完、还没 advance」的瞬间态，恢复成它没有意义，按 IDLE 处理。
        this.status = if (status == TimerStatus.COMPLETED) TimerStatus.IDLE else status
        this.remainingMillis = remainingMillis.coerceIn(0L, config.durationOf(phase))
        this.deadline = if (this.status == TimerStatus.RUNNING) {
            now + this.remainingMillis
        } else {
            0L
        }
    }

    /** 推进时间；返回事件表示阶段刚好结束。 */
    fun tick(now: Long): TimerEvent? {
        if (status != TimerStatus.RUNNING) return null

        val left = deadline - now
        remainingMillis = left.coerceAtLeast(0L)
        if (left > 0L) return null

        status = TimerStatus.COMPLETED
        val finished = phase
        if (finished == TimerPhase.WORK) {
            completedWorkSessions += 1
        }
        return TimerEvent.PhaseCompleted(finished, completedWorkSessions)
    }

    /** 跳过当前阶段（不计入完成数），直接进入下一阶段并自动开始计时。 */
    fun skip(now: Long): TimerEvent {
        val skipped = phase
        advance(now, autoStart = true)
        return TimerEvent.PhaseSkipped(skipped)
    }

    /**
     * 从 COMPLETED 进入下一阶段。[autoStart] 为 true 时自动开始。
     *
     * 阶段 14 起默认不再自动开跑：闹钟会一直响到用户按停，
     * 按停之后才按「自动开始下一阶段」的设置决定要不要继续。
     * 这条规则也顺带修掉了一个老问题 —— 原来到点即 advance，
     * 用户看到的就是「计时自己往下走」，闹钟形同虚设。
     */
    fun advance(now: Long, autoStart: Boolean = false) {
        val next = nextPhase()
        pendingConfig?.let {
            config = it
            pendingConfig = null
        }
        phase = next
        remainingMillis = totalMillis
        if (autoStart) {
            deadline = now + remainingMillis
            status = TimerStatus.RUNNING
        } else {
            status = TimerStatus.IDLE
        }
    }

    /**
     * 下一个阶段是什么（不改变状态）。
     *
     * 计时页拿它做「即将开始」预告：用户不用记住长休间隔，也能知道这次休息是长是短。
     */
    fun upcomingPhase(): TimerPhase = nextPhase()

    /**
     * 当前阶段在本轮时间线里的下标（0 起）。
     *
     * 时间线是 `[专注, 休息, 专注, 休息, …]`，所以专注的下标是偶数、休息是奇数。
     * 关键在于「已完成数」的口径：专注完成时 [completedWorkSessions] 已经 +1，
     * 而休息阶段本身不计数 —— 两处都要按各自的基准往回折算一格，
     * 否则休息段的下标会整体偏大 2，本轮时间线会把还没到的格子标成「已完成」。
     */
    fun roundIndex(): Int {
        val interval = config.longBreakInterval.coerceAtLeast(1)
        return when (phase) {
            TimerPhase.WORK -> {
                // COMPLETED 是「这个专注刚走完、还没 advance」的瞬间态，完成数里已经包含它。
                val done = if (status == TimerStatus.COMPLETED) {
                    (completedWorkSessions - 1).coerceAtLeast(0)
                } else {
                    completedWorkSessions
                }
                (done % interval) * 2
            }

            TimerPhase.SHORT_BREAK, TimerPhase.LONG_BREAK ->
                ((completedWorkSessions - 1).coerceAtLeast(0) % interval) * 2 + 1
        }
    }

    /**
     * 本轮已走时长 / 本轮总时长（毫秒）。
     *
     * 通知栏默认要显示「整个工作时段」的进度（而不是单个阶段），
     * 所以要能把已经走完的阶段与当前阶段已走的部分累加起来。
     */
    fun roundProgress(): Pair<Long, Long> {
        val timeline = roundTimeline()
        if (timeline.isEmpty()) return 0L to 0L
        val index = roundIndex().coerceIn(0, timeline.lastIndex)
        val total = timeline.sumOf { config.durationOf(it) }
        val before = timeline.take(index).sumOf { config.durationOf(it) }
        val elapsed = if (status == TimerStatus.COMPLETED) {
            config.durationOf(phase)
        } else {
            elapsedMillis
        }
        return (before + elapsed).coerceIn(0L, total) to total
    }

    /**
     * 把本轮的整条时间线算出来：每个番茄后面跟一个休息，最后一个番茄跟长休。
     *
     * 借鉴 Tomato 的「即将开始」面板 —— 一次列完，用户能看到自己还要熬几个番茄。
     * 返回长度固定为 [TimerConfig.longBreakInterval] * 2 的序列，交替 WORK / BREAK。
     */
    fun roundTimeline(): List<TimerPhase> {
        val interval = config.longBreakInterval.coerceAtLeast(1)
        return buildList(interval * 2) {
            repeat(interval) { index ->
                add(TimerPhase.WORK)
                add(
                    if (index == interval - 1) TimerPhase.LONG_BREAK else TimerPhase.SHORT_BREAK
                )
            }
        }
    }

    private fun nextPhase(): TimerPhase = when (phase) {
        TimerPhase.WORK -> {
            val interval = config.longBreakInterval
            if (completedWorkSessions > 0 && completedWorkSessions % interval == 0) {
                TimerPhase.LONG_BREAK
            } else {
                TimerPhase.SHORT_BREAK
            }
        }

        TimerPhase.SHORT_BREAK, TimerPhase.LONG_BREAK -> TimerPhase.WORK
    }
}

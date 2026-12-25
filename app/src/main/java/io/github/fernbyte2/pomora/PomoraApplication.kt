package io.github.fernbyte2.pomora

import android.app.Application
import androidx.room.InvalidationTracker
import androidx.room.withTransaction
import io.github.fernbyte2.pomora.data.backup.BackupSettingsSnapshot
import io.github.fernbyte2.pomora.data.db.AppDatabase
import io.github.fernbyte2.pomora.data.model.Task
import io.github.fernbyte2.pomora.data.model.TimerPlan
import io.github.fernbyte2.pomora.data.repository.SessionRepository
import io.github.fernbyte2.pomora.data.repository.StatsOverview
import io.github.fernbyte2.pomora.data.repository.TaskRepository
import io.github.fernbyte2.pomora.data.repository.TimerPlanRepository
import io.github.fernbyte2.pomora.data.repository.TimerSessionWriter
import io.github.fernbyte2.pomora.logger.FileLogger
import io.github.fernbyte2.pomora.settings.AppLanguage
import io.github.fernbyte2.pomora.settings.AppSettings
import io.github.fernbyte2.pomora.theme.ThemeMode
import io.github.fernbyte2.pomora.timer.ActiveTimerStorage
import io.github.fernbyte2.pomora.timer.DataStoreActiveTimerStorage
import io.github.fernbyte2.pomora.timer.TimerController
import io.github.fernbyte2.pomora.util.TimerConfig
import io.github.fernbyte2.pomora.util.TimerStatus
import io.github.fernbyte2.pomora.util.appLocalizedContext
import io.github.fernbyte2.pomora.widget.PomoraWidgetProvider
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * 轻量手动依赖注入：数据库与仓库都是进程级单例，按需懒加载。
 */
class PomoraApplication : Application() {

    val database: AppDatabase by lazy { AppDatabase.get(this) }

    val taskRepository: TaskRepository by lazy { TaskRepository(database.taskDao()) }

    val sessionRepository: SessionRepository by lazy { SessionRepository(database.sessionDao()) }

    val timerPlanRepository: TimerPlanRepository by lazy {
        TimerPlanRepository(database.timerPlanDao())
    }

    val timerSessionWriter: TimerSessionWriter by lazy {
        TimerSessionWriter(
            taskRepository = taskRepository,
            sessionRepository = sessionRepository,
            runInTransaction = { block -> database.withTransaction { block() } },
        )
    }

    @Volatile
    private var timerControllerInitialized = false

    /** 计时控制器是否已在本进程构造（供 BootCompletedReceiver 避免覆盖已活跃的控制器）。 */
    internal val isTimerControllerInitialized: Boolean
        get() = timerControllerInitialized

    /** 进行中计时的持久化层（独立 DataStore，不混进用户设置，也不进备份文件）。 */
    val activeTimerStore: ActiveTimerStorage by lazy { DataStoreActiveTimerStorage(this) }

    /** 应用级计时控制器（页面销毁不丢计时）。 */
    val timerController: TimerController by lazy {
        timerControllerInitialized = true
        TimerController(this)
    }

    /** 供非协程持有者的轻量异步投递（勿扰标记、接收器里的临时工作）。 */
    internal fun appScopeLaunch(block: suspend () -> Unit) {
        appScope.launch { block() }
    }

    internal fun onTimerServiceDestroyed() {
        if (timerControllerInitialized) {
            timerController.onServiceDestroyed()
        }
    }

    internal fun syncTimerTaskAfterRestore(restoredTasks: List<Task>) {
        if (timerControllerInitialized) {
            timerController.syncBoundTaskAfterRestore(restoredTasks)
        }
    }

    /**
     * 当前是否正在计时、暂停或响铃。
     *
     * 若计时控制器尚未初始化，则视为非活跃状态（不阻止备份恢复）。
     */
    internal fun isTimerBusyForRestore(): Boolean {
        if (!timerControllerInitialized) return false
        val state = timerController.state.value
        return state.status == TimerStatus.RUNNING ||
            state.status == TimerStatus.PAUSED ||
            state.alarmRinging
    }

    /**
     * 备份恢复专用：在单次 DataStore 事务中批量写入用户偏好，并立刻同步内存态 StateFlow。
     *
     * 不触碰 `developerMode`、`loggingEnabled` 与调试用 `_fastTimerEnabled`。
     */
    internal suspend fun applyRestoredSettings(backup: BackupSettingsSnapshot) {
        val applied = settings.applyBackupSnapshot(backup)
        _themeMode.value = AppSettings.parseThemeMode(applied.themeMode)
        val restoredConfig = TimerConfig(
            workMillis = applied.workMinutes * 60_000L,
            shortBreakMillis = applied.shortBreakMinutes * 60_000L,
            longBreakMillis = applied.longBreakMinutes * 60_000L,
            longBreakInterval = applied.longBreakInterval,
        )
        persistedTimerConfig = restoredConfig
        if (!_fastTimerEnabled.value) {
            _timerConfig.value = restoredConfig
        }
        _dailyGoalMinutes.value = applied.dailyGoalMinutes
        _ringEnabled.value = applied.ringEnabled
        _vibrateEnabled.value = applied.vibrateEnabled
        _ringtoneUri.value = applied.ringtoneUri
        _ringVolume.value = applied.ringVolume
        _language.value = AppSettings.parseLanguage(applied.languageTag)
        _autoStartNext.value = applied.autoStartNext
        _headphoneMode.value = applied.headphoneMode
        _dndEnabled.value = applied.dndEnabled
        _simplifiedProgress.value = applied.simplifiedProgress
        _vibrationOnMillis.value = applied.vibrationOnMillis
        _vibrationOffMillis.value = applied.vibrationOffMillis
        _vibrationAmplitude.value = applied.vibrationAmplitude
        _keepScreenOn.value = applied.keepScreenOn
        _blurEffectsEnabled.value = applied.blurEffectsEnabled
        _activePlanId.value = applied.activePlanId
        if (timerControllerInitialized) {
            timerController.refreshNotificationLanguage()
            timerController.syncDnd()
        }
    }

    /**
     * 备份恢复后重新同步多套计时方案与当前激活方案（兼容 v1 / v2 / v3 恢复路径）。
     */
    internal suspend fun syncTimerPlansAfterRestore(preferredActivePlanId: Long?) {
        val defaultName = appLocalizedContext().getString(R.string.timer_plan_default_name)
        val plans = timerPlanRepository.ensureDefaultPlan(
            defaultName = defaultName,
            initialConfig = persistedTimerConfig,
        )
        val resolved = plans.firstOrNull { it.id == preferredActivePlanId } ?: plans.first()
        _timerPlans.value = plans
        _activePlanId.value = resolved.id
        _activeTimerPlan.value = resolved
        settings.setActivePlanId(resolved.id)
        val resolvedConfig = resolved.toTimerConfig()
        persistedTimerConfig = resolvedConfig
        settings.setTimerConfig(resolvedConfig)
        if (!_fastTimerEnabled.value) {
            _timerConfig.value = resolvedConfig
        }
    }

    private val _timerConfig = MutableStateFlow(TimerConfig())

    /** 当前计时配置；阶段 6 会从 DataStore 恢复，这里先用默认值 + 调试开关。 */
    val timerConfig: StateFlow<TimerConfig> = _timerConfig.asStateFlow()

    /**
     * 快速计时开关。
     *
     * 单独用一个标记，而不是拿 `_timerConfig == DebugFast` 判断：
     * DataStore 的 `timerConfig` Flow 每次任何设置写入都会重发一遍（值从
     * preferences 里读出来是 25/5/15），如果直接 `collect { _timerConfig.value = it }`，
     * 用户在设置页动一下别的开关就会把 DebugFast 覆盖回去 —— 调试开关看起来"没生效"。
     */
    private val _fastTimerEnabled = MutableStateFlow(false)
    val isFastTimerEnabled: StateFlow<Boolean> = _fastTimerEnabled.asStateFlow()

    /** DataStore 里持久化的那份配置，关闭快速计时时回退到它。 */
    private var persistedTimerConfig = TimerConfig()

    /** 调试用：把 25/5/15 分钟换成 5/3/5 秒，便于验证通知与入库。 */
    fun setFastTimerEnabled(enabled: Boolean) {
        _fastTimerEnabled.value = enabled
        _timerConfig.value = if (enabled) TimerConfig.DebugFast else persistedTimerConfig
    }

    private val _debugGlassPattern = MutableStateFlow(false)

    /** 调试用：背景画棋盘格，便于肉眼/像素检查模糊是否生效。 */
    val debugGlassPattern: StateFlow<Boolean> = _debugGlassPattern.asStateFlow()

    fun setDebugGlassPattern(enabled: Boolean) {
        _debugGlassPattern.value = enabled
    }

    /** 应用设置（DataStore 持久化）。 */
    val settings: AppSettings by lazy { AppSettings(this) }

    private val _themeMode = MutableStateFlow(ThemeMode.System)
    val themeMode: StateFlow<ThemeMode> = _themeMode.asStateFlow()

    private val _developerMode = MutableStateFlow(false)
    val developerMode: StateFlow<Boolean> = _developerMode.asStateFlow()

    private val _loggingEnabled = MutableStateFlow(true)
    val loggingEnabled: StateFlow<Boolean> = _loggingEnabled.asStateFlow()

    private val _dailyGoalMinutes = MutableStateFlow(AppSettings.DEFAULT_DAILY_GOAL_MINUTES)

    /** 每日专注目标（分钟），0 表示不设目标。 */
    val dailyGoalMinutes: StateFlow<Int> = _dailyGoalMinutes.asStateFlow()

    private val _ringEnabled = MutableStateFlow(true)

    /** 阶段结束是否响铃。 */
    val ringEnabled: StateFlow<Boolean> = _ringEnabled.asStateFlow()

    private val _vibrateEnabled = MutableStateFlow(true)

    /** 阶段结束是否振动。 */
    val vibrateEnabled: StateFlow<Boolean> = _vibrateEnabled.asStateFlow()

    private val _ringtoneUri = MutableStateFlow<String?>(null)

    /** 自定义铃声 URI；null = 系统默认闹钟铃声。 */
    val ringtoneUri: StateFlow<String?> = _ringtoneUri.asStateFlow()

    private val _ringVolume = MutableStateFlow(AppSettings.DEFAULT_RING_VOLUME)

    val ringVolume: StateFlow<Int> = _ringVolume.asStateFlow()

    private val _language = MutableStateFlow(AppLanguage.System)

    /** 界面语言（默认跟随系统，可选简体中文 / 英语）。 */
    val language: StateFlow<AppLanguage> = _language.asStateFlow()

    private val _autoStartNext = MutableStateFlow(false)

    /** 闹钟按停后是否自动开始下一阶段（默认关）。 */
    val autoStartNext: StateFlow<Boolean> = _autoStartNext.asStateFlow()

    private val _headphoneMode = MutableStateFlow(false)

    /** 耳机模式：铃声走 USAGE_MEDIA，跟着耳机/蓝牙走而不是强制外放。 */
    val headphoneMode: StateFlow<Boolean> = _headphoneMode.asStateFlow()

    private val _dndEnabled = MutableStateFlow(false)

    /** 专注计时期间是否自动开系统勿扰。 */
    val dndEnabled: StateFlow<Boolean> = _dndEnabled.asStateFlow()

    private val _simplifiedProgress = MutableStateFlow(false)

    /** 通知栏是否只显示当前阶段进度（false = 显示整轮）。 */
    val simplifiedProgress: StateFlow<Boolean> = _simplifiedProgress.asStateFlow()

    private val _vibrationOnMillis = MutableStateFlow(AppSettings.DEFAULT_VIBRATION_ON_MILLIS)

    /** 振动「响」的时长（毫秒）。 */
    val vibrationOnMillis: StateFlow<Long> = _vibrationOnMillis.asStateFlow()

    private val _vibrationOffMillis = MutableStateFlow(AppSettings.DEFAULT_VIBRATION_OFF_MILLIS)

    /** 振动「停」的间隔（毫秒）。 */
    val vibrationOffMillis: StateFlow<Long> = _vibrationOffMillis.asStateFlow()

    private val _vibrationAmplitude = MutableStateFlow(AppSettings.VIBRATION_AMPLITUDE_SYSTEM)

    /** 振动强度；-1 表示交给系统。 */
    val vibrationAmplitude: StateFlow<Int> = _vibrationAmplitude.asStateFlow()

    private val _keepScreenOn = MutableStateFlow(false)

    /** 计时期间是否保持屏幕常亮（默认关）。 */
    val keepScreenOn: StateFlow<Boolean> = _keepScreenOn.asStateFlow()

    private val _blurEffectsEnabled = MutableStateFlow(true)

    /** 是否启用毛玻璃与动态背景效果（默认开）。 */
    val blurEffectsEnabled: StateFlow<Boolean> = _blurEffectsEnabled.asStateFlow()

    private val _timerPlans = MutableStateFlow<List<TimerPlan>>(emptyList())

    /** 全部计时方案列表。 */
    val timerPlans: StateFlow<List<TimerPlan>> = _timerPlans.asStateFlow()

    private val _activePlanId = MutableStateFlow<Long?>(null)

    /** 当前激活的计时方案 ID。 */
    val activePlanId: StateFlow<Long?> = _activePlanId.asStateFlow()

    private val _activeTimerPlan = MutableStateFlow<TimerPlan?>(null)

    /** 当前激活的计时方案详情。 */
    val activeTimerPlan: StateFlow<TimerPlan?> = _activeTimerPlan.asStateFlow()

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _sessionsRevision = MutableStateFlow(0L)

    /**
     * `sessions` 表数据版本号：每次写库（计时完成、放弃、删除、备份恢复）由 Room
     * `InvalidationTracker` 自动递增。统计页据此判断是否需要重新查库，避免无变更时重复查询。
     */
    val sessionsRevision: StateFlow<Long> = _sessionsRevision.asStateFlow()

    private val firstSettingsLoaded = CompletableDeferred<Unit>()
    private val initialStatsPreload = CompletableDeferred<Pair<Long, StatsOverview>?>()

    @Volatile
    private var preloadedStats: Pair<Long, StatsOverview>? = null

    /** 若启动期统计预热已完成，立即返回缓存结果供 `StatsViewModel` 首帧直接消费。 */
    fun peekPreloadedStats(): Pair<Long, StatsOverview>? = preloadedStats

    /** 等待启动期同一次统计预热完成，避免 `StatsViewModel` 启动时再发一轮重复 SQL。 */
    suspend fun awaitInitialStats(): Pair<Long, StatsOverview>? = initialStatsPreload.await()

    /**
     * 等待 DataStore 首份设置加载完成（带短超时兜底，防止异常存储导致挂死）。
     *
     * 供 [TimerController] 冷启动恢复与后台到点广播使用：确保响铃、振动、耳机模式、
     * 勿扰开关与语言等读取到的是用户持久化配置，而不是默认初值。
     */
    suspend fun awaitSettingsLoaded() {
        withTimeoutOrNull(SETTINGS_LOAD_WAIT_MS) {
            firstSettingsLoaded.await()
        }
    }

    /** 等待 DataStore 首份快照与统计预热完成（调用方配合短超时使用，不阻塞异常冷启动）。 */
    suspend fun awaitInitialWarmup() {
        firstSettingsLoaded.await()
        initialStatsPreload.await()
    }

    fun setThemeMode(mode: ThemeMode) {
        _themeMode.value = mode
        appScope.launch { settings.setThemeMode(mode) }
    }

    fun setTimerConfig(config: TimerConfig) {
        persistedTimerConfig = config
        // 用户主动改时长，就等于放弃快速计时：否则改了滑块却看不到任何变化。
        _fastTimerEnabled.value = false
        _timerConfig.value = config
        val currentPlan = _activeTimerPlan.value
        val updatedPlan = currentPlan?.copy(
            workMinutes = AppSettings.clampWorkMinutes((config.workMillis / 60_000L).toInt()),
            shortBreakMinutes = AppSettings.clampShortBreakMinutes((config.shortBreakMillis / 60_000L).toInt()),
            longBreakMinutes = AppSettings.clampLongBreakMinutes((config.longBreakMillis / 60_000L).toInt()),
            longBreakInterval = AppSettings.clampLongBreakInterval(config.longBreakInterval),
        )
        if (updatedPlan != null) {
            _activeTimerPlan.value = updatedPlan
        }
        appScope.launch {
            settings.setTimerConfig(config)
            if (updatedPlan != null) {
                timerPlanRepository.update(updatedPlan)
            }
        }
    }

    /** 切换当前激活的计时方案；若正在计时/暂停/响铃，由 [TimerController] 在下一阶段平滑生效。 */
    fun selectTimerPlan(plan: TimerPlan) {
        val config = plan.toTimerConfig()
        _activePlanId.value = plan.id
        _activeTimerPlan.value = plan
        persistedTimerConfig = config
        _fastTimerEnabled.value = false
        _timerConfig.value = config
        appScope.launch {
            settings.setActivePlanId(plan.id)
            settings.setTimerConfig(config)
        }
    }

    /** 新建自定义或模板计时方案，可选创建后立即激活。 */
    fun createTimerPlan(
        name: String,
        workMinutes: Int,
        shortBreakMinutes: Int,
        longBreakMinutes: Int,
        longBreakInterval: Int,
        selectAfterCreate: Boolean = false,
    ) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        appScope.launch {
            val created = timerPlanRepository.create(
                name = trimmed,
                workMinutes = workMinutes,
                shortBreakMinutes = shortBreakMinutes,
                longBreakMinutes = longBreakMinutes,
                longBreakInterval = longBreakInterval,
            )
            if (selectAfterCreate) {
                selectTimerPlan(created)
            }
        }
    }

    /** 更新计时方案名称与时长；若正在编辑当前激活方案，立即同步配置流与 DataStore。 */
    fun updateTimerPlan(plan: TimerPlan) {
        val clean = plan.sanitized()
        if (clean.name.isEmpty()) return
        val isActive = _activePlanId.value == clean.id
        if (isActive) {
            val config = clean.toTimerConfig()
            _activeTimerPlan.value = clean
            persistedTimerConfig = config
            _fastTimerEnabled.value = false
            _timerConfig.value = config
        }
        appScope.launch {
            timerPlanRepository.update(clean)
            if (isActive) {
                settings.setTimerConfig(clean.toTimerConfig())
            }
        }
    }

    /**
     * 删除计时方案（至少保留 1 套）。
     *
     * 若删掉的是当前激活方案，自动切回剩余列表的第一套方案。
     */
    fun deleteTimerPlan(planId: Long) {
        appScope.launch {
            val deleted = timerPlanRepository.deleteIfNotLast(planId)
            if (deleted && _activePlanId.value == planId) {
                val remaining = timerPlanRepository.getAll()
                remaining.firstOrNull()?.let { selectTimerPlan(it) }
            }
        }
    }

    fun setDeveloperMode(enabled: Boolean) {
        _developerMode.value = enabled
        appScope.launch { settings.setDeveloperMode(enabled) }
    }

    fun setLoggingEnabled(enabled: Boolean) {
        _loggingEnabled.value = enabled
        // 同步更新 FileLogger 全局开关，立即生效。
        FileLogger.enabled = enabled
        appScope.launch { settings.setLoggingEnabled(enabled) }
    }

    fun setDailyGoalMinutes(minutes: Int) {
        _dailyGoalMinutes.value = minutes
        appScope.launch { settings.setDailyGoalMinutes(minutes) }
        PomoraWidgetProvider.requestUpdate(this)
    }

    fun setRingEnabled(enabled: Boolean) {
        _ringEnabled.value = enabled
        appScope.launch { settings.setRingEnabled(enabled) }
    }

    fun setVibrateEnabled(enabled: Boolean) {
        _vibrateEnabled.value = enabled
        appScope.launch { settings.setVibrateEnabled(enabled) }
    }

    fun setRingtoneUri(uri: String?) {
        _ringtoneUri.value = uri
        appScope.launch { settings.setRingtoneUri(uri) }
    }

    fun setRingVolume(volume: Int) {
        _ringVolume.value = volume
        appScope.launch { settings.setRingVolume(volume) }
    }

    fun setLanguage(language: AppLanguage) {
        _language.value = language
        appScope.launch { settings.setLanguage(language) }
        // 若计时通知正在显示，立即按新语言刷新通知文案。
        if (timerControllerInitialized) {
            timerController.refreshNotificationLanguage()
        }
    }

    fun setAutoStartNext(enabled: Boolean) {
        _autoStartNext.value = enabled
        appScope.launch { settings.setAutoStartNext(enabled) }
    }

    fun setHeadphoneMode(enabled: Boolean) {
        _headphoneMode.value = enabled
        appScope.launch { settings.setHeadphoneMode(enabled) }
    }

    fun setDndEnabled(enabled: Boolean) {
        _dndEnabled.value = enabled
        appScope.launch { settings.setDndEnabled(enabled) }
        if (timerControllerInitialized) {
            timerController.syncDnd()
        }
    }

    fun setSimplifiedProgress(enabled: Boolean) {
        _simplifiedProgress.value = enabled
        appScope.launch { settings.setSimplifiedProgress(enabled) }
    }

    fun setVibrationOnMillis(millis: Long) {
        _vibrationOnMillis.value = millis
        appScope.launch { settings.setVibrationOnMillis(millis) }
    }

    fun setVibrationOffMillis(millis: Long) {
        _vibrationOffMillis.value = millis
        appScope.launch { settings.setVibrationOffMillis(millis) }
    }

    fun setVibrationAmplitude(amplitude: Int) {
        _vibrationAmplitude.value = amplitude
        appScope.launch { settings.setVibrationAmplitude(amplitude) }
    }

    fun setKeepScreenOn(enabled: Boolean) {
        _keepScreenOn.value = enabled
        appScope.launch { settings.setKeepScreenOn(enabled) }
    }

    fun setBlurEffectsEnabled(enabled: Boolean) {
        _blurEffectsEnabled.value = enabled
        appScope.launch { settings.setBlurEffectsEnabled(enabled) }
    }

    override fun onCreate() {
        super.onCreate()
        FileLogger.init(this)
        // 只开一条协程读设置。
        //
        // 早先是近 20 条 `settings.xxx.collect {}` 各自订阅 —— 每条都从
        // `settingsDataStore.data` 重新装配一次上游，冷启动期这二十条协程
        // 全挤在首帧附近抢 Dispatchers.IO，是「刚进应用卡一下」的主要来源之一。
        // 换成一条 snapshot 流后，DataStore 只被读一遍，字段分发在同一次回调里做完。
        appScope.launch {
            try {
                settings.snapshot.collect { s ->
                    _themeMode.value = s.themeMode
                    persistedTimerConfig = s.timerConfig
                    // 快速计时开着时不覆盖内存里的 DebugFast，否则调试开关会被这里的重发冲掉。
                    if (!_fastTimerEnabled.value) _timerConfig.value = s.timerConfig
                    _developerMode.value = s.developerMode
                    _loggingEnabled.value = s.loggingEnabled
                    FileLogger.enabled = s.loggingEnabled
                    _dailyGoalMinutes.value = s.dailyGoalMinutes
                    _ringEnabled.value = s.ringEnabled
                    _vibrateEnabled.value = s.vibrateEnabled
                    _ringtoneUri.value = s.ringtoneUri
                    _ringVolume.value = s.ringVolume
                    _language.value = s.language
                    _autoStartNext.value = s.autoStartNext
                    _headphoneMode.value = s.headphoneMode
                    _dndEnabled.value = s.dndEnabled
                    _simplifiedProgress.value = s.simplifiedProgress
                    _vibrationOnMillis.value = s.vibrationOnMillis
                    _vibrationOffMillis.value = s.vibrationOffMillis
                    _vibrationAmplitude.value = s.vibrationAmplitude
                    _keepScreenOn.value = s.keepScreenOn
                    _blurEffectsEnabled.value = s.blurEffectsEnabled
                    if (s.activePlanId != null) {
                        _activePlanId.value = s.activePlanId
                    }
                    if (!firstSettingsLoaded.isCompleted) {
                        firstSettingsLoaded.complete(Unit)
                    }
                }
            } finally {
                if (!firstSettingsLoaded.isCompleted) {
                    firstSettingsLoaded.complete(Unit)
                }
            }
        }
        // 并行预热 Room 数据库、注册 sessions 变更监听并一次性预加载统计首页快照：
        // 全部在 Dispatchers.IO 完成，避免首帧主线程碰 Room 构造，也让用户刚进应用立刻切统计时数据已就绪。
        appScope.launch {
            runCatching {
                database.invalidationTracker.addObserver(
                    object : InvalidationTracker.Observer(arrayOf("sessions", "tasks")) {
                        override fun onInvalidated(tables: Set<String>) {
                            _sessionsRevision.update { it + 1L }
                            if ("sessions" in tables) {
                                PomoraWidgetProvider.requestUpdate(this@PomoraApplication)
                            }
                        }
                    }
                )
                val rev = _sessionsRevision.value
                val overview = sessionRepository.loadStatsOverview()
                val result = rev to overview
                preloadedStats = result
                initialStatsPreload.complete(result)
            }.onFailure {
                if (!initialStatsPreload.isCompleted) {
                    initialStatsPreload.complete(null)
                }
            }
        }
        // 初始化并持续订阅多套计时方案：老用户首次升级时若 timer_plans 为空，
        // 自动把 DataStore 现有自定义时长迁移为默认方案（ID=1），保证原有配置一秒不差。
        appScope.launch {
            runCatching {
                firstSettingsLoaded.await()
                val defaultName = appLocalizedContext().getString(R.string.timer_plan_default_name)
                timerPlanRepository.ensureDefaultPlan(
                    defaultName = defaultName,
                    initialConfig = persistedTimerConfig,
                )
                timerPlanRepository.observeAll().collect { plans ->
                    _timerPlans.value = plans
                    val active = plans.firstOrNull { it.id == _activePlanId.value } ?: plans.firstOrNull()
                    if (active != null) {
                        val idChanged = _activePlanId.value != active.id
                        _activePlanId.value = active.id
                        _activeTimerPlan.value = active
                        if (idChanged) {
                            settings.setActivePlanId(active.id)
                        }
                        val activeConfig = active.toTimerConfig()
                        persistedTimerConfig = activeConfig
                        if (!_fastTimerEnabled.value) {
                            _timerConfig.value = activeConfig
                        }
                    }
                }
            }
        }
    }

    private companion object {
        const val SETTINGS_LOAD_WAIT_MS = 2_000L
    }
}

package com.david.pomodoro

import android.app.Application
import com.david.pomodoro.data.db.AppDatabase
import com.david.pomodoro.data.repository.SessionRepository
import com.david.pomodoro.data.repository.TaskRepository
import com.david.pomodoro.data.repository.TimerSessionWriter
import com.david.pomodoro.logger.FileLogger
import com.david.pomodoro.settings.AppLanguage
import com.david.pomodoro.settings.AppSettings
import com.david.pomodoro.theme.ThemeMode
import com.david.pomodoro.timer.TimerController
import com.david.pomodoro.util.TimerConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * 轻量手动依赖注入：数据库与仓库都是进程级单例，按需懒加载。
 */
class PomodoroApplication : Application() {

    val database: AppDatabase by lazy { AppDatabase.get(this) }

    val taskRepository: TaskRepository by lazy { TaskRepository(database.taskDao()) }

    val sessionRepository: SessionRepository by lazy { SessionRepository(database.sessionDao()) }

    val timerSessionWriter: TimerSessionWriter by lazy {
        TimerSessionWriter(taskRepository, sessionRepository)
    }

    /** 应用级计时控制器（页面销毁不丢计时）。 */
    val timerController: TimerController by lazy { TimerController(this) }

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

    private val _notificationsEnabled = MutableStateFlow(true)
    val notificationsEnabled: StateFlow<Boolean> = _notificationsEnabled.asStateFlow()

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

    private val _language = MutableStateFlow(AppLanguage.SimplifiedChinese)

    /** 界面语言（目前只有简体中文）。 */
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

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun setThemeMode(mode: ThemeMode) {
        _themeMode.value = mode
        appScope.launch { settings.setThemeMode(mode) }
    }

    fun setTimerConfig(config: TimerConfig) {
        persistedTimerConfig = config
        // 用户主动改时长，就等于放弃快速计时：否则改了滑块却看不到任何变化。
        _fastTimerEnabled.value = false
        _timerConfig.value = config
        appScope.launch { settings.setTimerConfig(config) }
    }

    fun setNotificationsEnabled(enabled: Boolean) {
        _notificationsEnabled.value = enabled
        appScope.launch { settings.setNotificationsEnabled(enabled) }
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
            settings.snapshot.collect { s ->
                _themeMode.value = s.themeMode
                persistedTimerConfig = s.timerConfig
                // 快速计时开着时不覆盖内存里的 DebugFast，否则调试开关会被这里的重发冲掉。
                if (!_fastTimerEnabled.value) _timerConfig.value = s.timerConfig
                _notificationsEnabled.value = s.notificationsEnabled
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
            }
        }
    }
}

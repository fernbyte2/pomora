package com.david.pomodoro.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.david.pomodoro.theme.ThemeMode
import com.david.pomodoro.util.TimerConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

/** 应用设置持久化：主题模式 + 计时配置 + 通知开关 + 每日目标 + 开发者选项。 */
class AppSettings(private val context: Context) {

    private val themeModeKey = stringPreferencesKey("theme_mode")
    private val workMinutesKey = intPreferencesKey("work_minutes")
    private val shortBreakMinutesKey = intPreferencesKey("short_break_minutes")
    private val longBreakMinutesKey = intPreferencesKey("long_break_minutes")
    private val longBreakIntervalKey = intPreferencesKey("long_break_interval")
    private val notificationsEnabledKey = booleanPreferencesKey("notifications_enabled")
    private val developerModeKey = booleanPreferencesKey("developer_mode")
    private val loggingEnabledKey = booleanPreferencesKey("logging_enabled")
    private val dailyGoalMinutesKey = intPreferencesKey("daily_goal_minutes")
    private val ringEnabledKey = booleanPreferencesKey("ring_enabled")
    private val vibrateEnabledKey = booleanPreferencesKey("vibrate_enabled")
    private val ringtoneUriKey = stringPreferencesKey("ringtone_uri")
    private val ringVolumeKey = intPreferencesKey("ring_volume")
    private val languageKey = stringPreferencesKey("language")

    // —— 阶段 14 新增 ——
    private val autoStartNextKey = booleanPreferencesKey("auto_start_next")
    private val headphoneModeKey = booleanPreferencesKey("headphone_mode")
    private val dndEnabledKey = booleanPreferencesKey("dnd_enabled")
    private val simplifiedProgressKey = booleanPreferencesKey("simplified_progress")
    private val vibrationOnMillisKey = longPreferencesKey("vibration_on_millis")
    private val vibrationOffMillisKey = longPreferencesKey("vibration_off_millis")
    private val vibrationAmplitudeKey = intPreferencesKey("vibration_amplitude")

    val themeMode: Flow<ThemeMode> = context.settingsDataStore.data.map { prefs ->
        parseThemeMode(prefs[themeModeKey])
    }

    /**
     * 全部设置的一次性快照。
     *
     * 为什么要有它：[themeMode] 之类一共近 20 条独立 Flow，每条都在
     * `settingsDataStore.data` 上挂一次 `.map {}`。谁各自 `collect` 就是在
     * `PomodoroApplication.onCreate` 里开近 20 条协程，冷启动时每条都要走一遍
     * 上游装配 + 一次 map —— 实测这是启动期最没必要的开销。
     * 这里把「一次读出全部字段」做成单条 Flow，应用层只 collect 这一条，
     * 协程数从近 20 条降到 1 条。
     *
     * 下面那些单字段 Flow 仍然保留（调用方按需取用，冷流不 collect 就没有开销），
     * 两边共用同一套 [parse] 辅助函数，取值口径不会漂。
     */
    val snapshot: Flow<AppSettingsSnapshot> = context.settingsDataStore.data.map { prefs ->
        AppSettingsSnapshot(
            themeMode = parseThemeMode(prefs[themeModeKey]),
            timerConfig = parseTimerConfig(prefs),
            notificationsEnabled = prefs[notificationsEnabledKey] ?: true,
            developerMode = prefs[developerModeKey] ?: false,
            loggingEnabled = prefs[loggingEnabledKey] ?: true,
            dailyGoalMinutes = parseDailyGoal(prefs[dailyGoalMinutesKey]),
            ringEnabled = prefs[ringEnabledKey] ?: true,
            vibrateEnabled = prefs[vibrateEnabledKey] ?: true,
            ringtoneUri = prefs[ringtoneUriKey],
            ringVolume = (prefs[ringVolumeKey] ?: DEFAULT_RING_VOLUME).coerceIn(0, MAX_RING_VOLUME),
            language = parseLanguage(prefs[languageKey]),
            autoStartNext = prefs[autoStartNextKey] ?: false,
            headphoneMode = prefs[headphoneModeKey] ?: false,
            dndEnabled = prefs[dndEnabledKey] ?: false,
            simplifiedProgress = prefs[simplifiedProgressKey] ?: false,
            vibrationOnMillis = parseVibrationMillis(
                prefs[vibrationOnMillisKey],
                DEFAULT_VIBRATION_ON_MILLIS
            ),
            vibrationOffMillis = parseVibrationMillis(
                prefs[vibrationOffMillisKey],
                DEFAULT_VIBRATION_OFF_MILLIS
            ),
            vibrationAmplitude = parseVibrationAmplitude(prefs[vibrationAmplitudeKey]),
        )
    }

    val timerConfig: Flow<TimerConfig> = context.settingsDataStore.data.map { prefs ->
        parseTimerConfig(prefs)
    }

    private fun parseTimerConfig(prefs: Preferences): TimerConfig = TimerConfig(
        workMillis = (prefs[workMinutesKey] ?: 25).coerceIn(1, 180) * 60_000L,
        shortBreakMillis = (prefs[shortBreakMinutesKey] ?: 5).coerceIn(1, 60) * 60_000L,
        longBreakMillis = (prefs[longBreakMinutesKey] ?: 15).coerceIn(1, 90) * 60_000L,
        longBreakInterval = (prefs[longBreakIntervalKey] ?: 4).coerceIn(2, 12)
    )

    private fun parseDailyGoal(raw: Int?): Int =
        (raw ?: DEFAULT_DAILY_GOAL_MINUTES).coerceIn(0, MAX_DAILY_GOAL_MINUTES)

    private fun parseVibrationMillis(raw: Long?, fallback: Long): Long =
        (raw ?: fallback).coerceIn(MIN_VIBRATION_MILLIS, MAX_VIBRATION_MILLIS)

    private fun parseVibrationAmplitude(raw: Int?): Int {
        val value = raw ?: VIBRATION_AMPLITUDE_SYSTEM
        return if (value == VIBRATION_AMPLITUDE_SYSTEM) value else value.coerceIn(2, 255)
    }

    val notificationsEnabled: Flow<Boolean> = context.settingsDataStore.data.map { prefs ->
        prefs[notificationsEnabledKey] ?: true
    }

    /** 开发者模式开关。 */
    val developerMode: Flow<Boolean> = context.settingsDataStore.data.map { prefs ->
        prefs[developerModeKey] ?: false
    }

    /** 日志记录开关（默认开）。 */
    val loggingEnabled: Flow<Boolean> = context.settingsDataStore.data.map { prefs ->
        prefs[loggingEnabledKey] ?: true
    }

    /**
     * 每日专注目标（分钟），0 表示不设目标。
     *
     * 借鉴 Tomato 的 focusGoal：统计页要有一个「离目标还差多少」的参照，
     * 否则一堆数字看不出今天算不算过得去。
     */
    val dailyGoalMinutes: Flow<Int> = context.settingsDataStore.data.map { prefs ->
        (prefs[dailyGoalMinutesKey] ?: DEFAULT_DAILY_GOAL_MINUTES).coerceIn(0, MAX_DAILY_GOAL_MINUTES)
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.settingsDataStore.edit { it[themeModeKey] = mode.name }
    }

    suspend fun setTimerConfig(config: TimerConfig) {
        context.settingsDataStore.edit {
            it[workMinutesKey] = (config.workMillis / 60_000L).toInt()
            it[shortBreakMinutesKey] = (config.shortBreakMillis / 60_000L).toInt()
            it[longBreakMinutesKey] = (config.longBreakMillis / 60_000L).toInt()
            it[longBreakIntervalKey] = config.longBreakInterval
        }
    }

    suspend fun setNotificationsEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[notificationsEnabledKey] = enabled }
    }

    suspend fun setDeveloperMode(enabled: Boolean) {
        context.settingsDataStore.edit { it[developerModeKey] = enabled }
    }

    suspend fun setLoggingEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[loggingEnabledKey] = enabled }
    }

    suspend fun setDailyGoalMinutes(minutes: Int) {
        context.settingsDataStore.edit {
            it[dailyGoalMinutesKey] = minutes.coerceIn(0, MAX_DAILY_GOAL_MINUTES)
        }
    }

    // —— 响铃与振动 ——

    /** 阶段结束是否响铃（默认开）。 */
    val ringEnabled: Flow<Boolean> = context.settingsDataStore.data.map { prefs ->
        prefs[ringEnabledKey] ?: true
    }

    /** 阶段结束是否振动（默认开）。 */
    val vibrateEnabled: Flow<Boolean> = context.settingsDataStore.data.map { prefs ->
        prefs[vibrateEnabledKey] ?: true
    }

    /** 铃声 URI；null 表示用系统默认闹钟铃声（而不是静音）。 */
    val ringtoneUri: Flow<String?> = context.settingsDataStore.data.map { prefs ->
        prefs[ringtoneUriKey]
    }

    /** 铃声音量 0..100，独立于通知渠道，用 AudioManager 的 STREAM_ALARM 播。 */
    val ringVolume: Flow<Int> = context.settingsDataStore.data.map { prefs ->
        (prefs[ringVolumeKey] ?: DEFAULT_RING_VOLUME).coerceIn(0, MAX_RING_VOLUME)
    }

    suspend fun setRingEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[ringEnabledKey] = enabled }
    }

    suspend fun setVibrateEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[vibrateEnabledKey] = enabled }
    }

    suspend fun setRingtoneUri(uri: String?) {
        context.settingsDataStore.edit {
            if (uri == null) it.remove(ringtoneUriKey) else it[ringtoneUriKey] = uri
        }
    }

    suspend fun setRingVolume(volume: Int) {
        context.settingsDataStore.edit {
            it[ringVolumeKey] = volume.coerceIn(0, MAX_RING_VOLUME)
        }
    }

    // —— 阶段 14：计时行为 ——

    /**
     * 闹钟按停后是否自动开始下一阶段。
     *
     * 对应 Tomato 的 `autostartNextSession`，默认关：默认行为是「按停后停在下一阶段起点，
     * 等用户自己按开始」，这也是用户这次要求的默认语义。
     */
    val autoStartNext: Flow<Boolean> = context.settingsDataStore.data.map { prefs ->
        prefs[autoStartNextKey] ?: false
    }

    suspend fun setAutoStartNext(enabled: Boolean) {
        context.settingsDataStore.edit { it[autoStartNextKey] = enabled }
    }

    // —— 阶段 14：响铃与振动的进阶项 ——

    /**
     * 耳机模式：用 `USAGE_MEDIA` 而不是 `USAGE_ALARM` 播铃声。
     *
     * Android 的音频策略里 `USAGE_ALARM` 永远走扬声器（哪怕插着耳机），
     * `USAGE_MEDIA` 才会跟着耳机/蓝牙走。所以在图书馆里必须能切过去。
     * 对应 Tomato 的 `media_volume_for_alarm`。
     */
    val headphoneMode: Flow<Boolean> = context.settingsDataStore.data.map { prefs ->
        prefs[headphoneModeKey] ?: false
    }

    suspend fun setHeadphoneMode(enabled: Boolean) {
        context.settingsDataStore.edit { it[headphoneModeKey] = enabled }
    }

    /** 振动单次持续时长（毫秒）。 */
    val vibrationOnMillis: Flow<Long> = context.settingsDataStore.data.map { prefs ->
        (prefs[vibrationOnMillisKey] ?: DEFAULT_VIBRATION_ON_MILLIS)
            .coerceIn(MIN_VIBRATION_MILLIS, MAX_VIBRATION_MILLIS)
    }

    /** 振动两次之间的间隔（毫秒）。 */
    val vibrationOffMillis: Flow<Long> = context.settingsDataStore.data.map { prefs ->
        (prefs[vibrationOffMillisKey] ?: DEFAULT_VIBRATION_OFF_MILLIS)
            .coerceIn(MIN_VIBRATION_MILLIS, MAX_VIBRATION_MILLIS)
    }

    /**
     * 振动强度 2..255；[VIBRATION_AMPLITUDE_SYSTEM]（-1）表示交给系统默认。
     *
     * 只有 `Vibrator.hasAmplitudeControl()` 为 true 的设备才真的能调，
     * 设置页据此决定要不要显示这根滑块。
     */
    val vibrationAmplitude: Flow<Int> = context.settingsDataStore.data.map { prefs ->
        val raw = prefs[vibrationAmplitudeKey] ?: VIBRATION_AMPLITUDE_SYSTEM
        if (raw == VIBRATION_AMPLITUDE_SYSTEM) raw else raw.coerceIn(2, 255)
    }

    suspend fun setVibrationOnMillis(millis: Long) {
        context.settingsDataStore.edit {
            it[vibrationOnMillisKey] = millis.coerceIn(MIN_VIBRATION_MILLIS, MAX_VIBRATION_MILLIS)
        }
    }

    suspend fun setVibrationOffMillis(millis: Long) {
        context.settingsDataStore.edit {
            it[vibrationOffMillisKey] = millis.coerceIn(MIN_VIBRATION_MILLIS, MAX_VIBRATION_MILLIS)
        }
    }

    suspend fun setVibrationAmplitude(amplitude: Int) {
        context.settingsDataStore.edit {
            it[vibrationAmplitudeKey] = if (amplitude == VIBRATION_AMPLITUDE_SYSTEM) {
                amplitude
            } else {
                amplitude.coerceIn(2, 255)
            }
        }
    }

    // —— 阶段 14：勿扰 ——

    /** 专注计时期间自动打开系统勿扰（需要用户授予「勿扰访问权限」）。 */
    val dndEnabled: Flow<Boolean> = context.settingsDataStore.data.map { prefs ->
        prefs[dndEnabledKey] ?: false
    }

    suspend fun setDndEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[dndEnabledKey] = enabled }
    }

    // —— 阶段 14：通知 ——

    /**
     * 简化进度显示：只显示当前阶段的进度，而不是整轮。
     *
     * 默认 false —— 也就是默认显示「整个工作时段」的进度，这是用户这次要求的默认值。
     * 对应 Tomato 的 `single_progress_bar`。
     */
    val simplifiedProgress: Flow<Boolean> = context.settingsDataStore.data.map { prefs ->
        prefs[simplifiedProgressKey] ?: false
    }

    suspend fun setSimplifiedProgress(enabled: Boolean) {
        context.settingsDataStore.edit { it[simplifiedProgressKey] = enabled }
    }

    // —— 语言 ——

    /**
     * 界面语言。
     *
     * 目前只有简体中文一种可选，但这一层留着：Tomato 的语言项就是普通下拉，
     * 以后加语言只要往 [AppLanguage] 里补枚举，界面不用改。
     */
    val language: Flow<AppLanguage> = context.settingsDataStore.data.map { prefs ->
        parseLanguage(prefs[languageKey])
    }

    suspend fun setLanguage(language: AppLanguage) {
        context.settingsDataStore.edit { it[languageKey] = language.tag }
    }

    private fun parseLanguage(value: String?): AppLanguage =
        AppLanguage.entries.firstOrNull { it.tag == value } ?: AppLanguage.SimplifiedChinese

    private fun parseThemeMode(value: String?): ThemeMode =
        runCatching { value?.let { ThemeMode.valueOf(it) } }.getOrNull() ?: ThemeMode.System

    companion object {
        /** 每日目标默认 8 个番茄 × 25 分钟。 */
        const val DEFAULT_DAILY_GOAL_MINUTES = 200

        /** 每日目标上限 12 小时，够任何人用了。 */
        const val MAX_DAILY_GOAL_MINUTES = 720

        /** 铃声音量默认 70%：够听见，又不至于把戴着耳机的人吓一跳。 */
        const val DEFAULT_RING_VOLUME = 70

        const val MAX_RING_VOLUME = 100

        /** 振动「响」的默认时长，与 Tomato 一致。 */
        const val DEFAULT_VIBRATION_ON_MILLIS = 1_000L

        /** 振动「停」的默认间隔，与 Tomato 一致。 */
        const val DEFAULT_VIBRATION_OFF_MILLIS = 1_000L

        const val MIN_VIBRATION_MILLIS = 10L

        const val MAX_VIBRATION_MILLIS = 5_000L

        /** 交给系统决定振动强度（Android 的 `DEFAULT_AMPLITUDE` 哨兵值）。 */
        const val VIBRATION_AMPLITUDE_SYSTEM = -1
    }
}

/**
 * 界面语言。
 *
 * [tag] 用 BCP 47 语言标签，与 Android 的 `Locale` 一致，将来接
 * `AppCompatDelegate.setApplicationLocales` 时可以原样传进去。
 */
enum class AppLanguage(val tag: String, val label: String) {
    SimplifiedChinese("zh-CN", "简体中文")
}

/**
 * 全部设置的一次性快照，由 [AppSettings.snapshot] 产出。
 *
 * 存在的意义只是「一次 collect 拿到所有字段」，供 `PomodoroApplication`
 * 把近 20 条协程收敛成 1 条；字段名与单条 Flow 一一对应，语义不变。
 */
data class AppSettingsSnapshot(
    val themeMode: ThemeMode,
    val timerConfig: TimerConfig,
    val notificationsEnabled: Boolean,
    val developerMode: Boolean,
    val loggingEnabled: Boolean,
    val dailyGoalMinutes: Int,
    val ringEnabled: Boolean,
    val vibrateEnabled: Boolean,
    val ringtoneUri: String?,
    val ringVolume: Int,
    val language: AppLanguage,
    val autoStartNext: Boolean,
    val headphoneMode: Boolean,
    val dndEnabled: Boolean,
    val simplifiedProgress: Boolean,
    val vibrationOnMillis: Long,
    val vibrationOffMillis: Long,
    val vibrationAmplitude: Int,
)

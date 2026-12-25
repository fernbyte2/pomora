package io.github.fernbyte2.pomora.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import io.github.fernbyte2.pomora.data.backup.BackupSettingsSnapshot
import io.github.fernbyte2.pomora.theme.ThemeMode
import io.github.fernbyte2.pomora.util.TimerConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

/** 应用设置持久化：主题模式 + 计时配置 + 每日目标 + 响铃与勿扰 + 开发者选项。 */
class AppSettings(private val context: Context) {

    private val themeModeKey = stringPreferencesKey("theme_mode")
    private val workMinutesKey = intPreferencesKey("work_minutes")
    private val shortBreakMinutesKey = intPreferencesKey("short_break_minutes")
    private val longBreakMinutesKey = intPreferencesKey("long_break_minutes")
    private val longBreakIntervalKey = intPreferencesKey("long_break_interval")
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

    // —— v1.3.0 新增 ——
    private val keepScreenOnKey = booleanPreferencesKey("keep_screen_on")
    private val blurEffectsEnabledKey = booleanPreferencesKey("blur_effects_enabled")

    // —— v1.5.0 新增 ——
    private val activePlanIdKey = longPreferencesKey("active_plan_id")

    val themeMode: Flow<ThemeMode> = context.settingsDataStore.data.map { prefs ->
        parseThemeMode(prefs[themeModeKey])
    }

    /**
     * 全部设置的一次性快照。
     *
     * 为什么要有它：[themeMode] 之类一共近 20 条独立 Flow，每条都在
     * `settingsDataStore.data` 上挂一次 `.map {}`。谁各自 `collect` 就是在
     * `PomoraApplication.onCreate` 里开近 20 条协程，冷启动时每条都要走一遍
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
            keepScreenOn = prefs[keepScreenOnKey] ?: false,
            blurEffectsEnabled = prefs[blurEffectsEnabledKey] ?: true,
            activePlanId = prefs[activePlanIdKey]?.takeIf { it > 0L },
        )
    }

    val timerConfig: Flow<TimerConfig> = context.settingsDataStore.data.map { prefs ->
        parseTimerConfig(prefs)
    }

    private fun parseTimerConfig(prefs: Preferences): TimerConfig = TimerConfig(
        workMillis = clampWorkMinutes(prefs[workMinutesKey] ?: DEFAULT_WORK_MINUTES) * 60_000L,
        shortBreakMillis = clampShortBreakMinutes(
            prefs[shortBreakMinutesKey] ?: DEFAULT_SHORT_BREAK_MINUTES
        ) * 60_000L,
        longBreakMillis = clampLongBreakMinutes(
            prefs[longBreakMinutesKey] ?: DEFAULT_LONG_BREAK_MINUTES
        ) * 60_000L,
        longBreakInterval = clampLongBreakInterval(
            prefs[longBreakIntervalKey] ?: DEFAULT_LONG_BREAK_INTERVAL
        ),
    )

    private fun parseDailyGoal(raw: Int?): Int =
        clampDailyGoalMinutes(raw ?: DEFAULT_DAILY_GOAL_MINUTES)

    private fun parseVibrationMillis(raw: Long?, fallback: Long): Long =
        clampVibrationMillis(raw ?: fallback)

    private fun parseVibrationAmplitude(raw: Int?): Int =
        clampVibrationAmplitude(raw ?: VIBRATION_AMPLITUDE_SYSTEM)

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

    /** 计时期间是否保持屏幕常亮（默认关；仅在计时页可见且运行中生效）。 */
    val keepScreenOn: Flow<Boolean> = context.settingsDataStore.data.map { prefs ->
        prefs[keepScreenOnKey] ?: false
    }

    suspend fun setKeepScreenOn(enabled: Boolean) {
        context.settingsDataStore.edit { it[keepScreenOnKey] = enabled }
    }

    /** 是否启用毛玻璃与动态背景效果（默认开；仅 Android 13+ 生效）。 */
    val blurEffectsEnabled: Flow<Boolean> = context.settingsDataStore.data.map { prefs ->
        prefs[blurEffectsEnabledKey] ?: true
    }

    suspend fun setBlurEffectsEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[blurEffectsEnabledKey] = enabled }
    }

    /** 当前激活的计时方案 ID；null 表示尚未绑定（首次升级自动绑定默认方案）。 */
    val activePlanId: Flow<Long?> = context.settingsDataStore.data.map { prefs ->
        prefs[activePlanIdKey]?.takeIf { it > 0L }
    }

    suspend fun setActivePlanId(planId: Long?) {
        context.settingsDataStore.edit {
            if (planId == null || planId <= 0L) {
                it.remove(activePlanIdKey)
            } else {
                it[activePlanIdKey] = planId
            }
        }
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
     * 界面语言：默认跟随系统，也可手动指定简体中文或英语。
     */
    val language: Flow<AppLanguage> = context.settingsDataStore.data.map { prefs ->
        parseLanguage(prefs[languageKey])
    }

    suspend fun setLanguage(language: AppLanguage) {
        context.settingsDataStore.edit { it[languageKey] = language.tag }
    }

    /**
     * 在单次 DataStore 事务中批量恢复用户偏好设置（保证 DataStore 内部原子性）。
     *
     * 所有数值与枚举字段均经过 [sanitizeBackupSnapshot] 钳位/回退；
     * 本机调试项（`developerMode`、`loggingEnabled`）保持不变。
     */
    internal suspend fun applyBackupSnapshot(
        backup: BackupSettingsSnapshot,
    ): BackupSettingsSnapshot {
        val sanitized = sanitizeBackupSnapshot(backup)
        context.settingsDataStore.edit { prefs ->
            prefs[themeModeKey] = sanitized.themeMode
            prefs[workMinutesKey] = sanitized.workMinutes
            prefs[shortBreakMinutesKey] = sanitized.shortBreakMinutes
            prefs[longBreakMinutesKey] = sanitized.longBreakMinutes
            prefs[longBreakIntervalKey] = sanitized.longBreakInterval
            prefs[dailyGoalMinutesKey] = sanitized.dailyGoalMinutes
            prefs[ringEnabledKey] = sanitized.ringEnabled
            prefs[vibrateEnabledKey] = sanitized.vibrateEnabled
            if (sanitized.ringtoneUri == null) {
                prefs.remove(ringtoneUriKey)
            } else {
                prefs[ringtoneUriKey] = sanitized.ringtoneUri
            }
            prefs[ringVolumeKey] = sanitized.ringVolume
            prefs[languageKey] = sanitized.languageTag
            prefs[autoStartNextKey] = sanitized.autoStartNext
            prefs[headphoneModeKey] = sanitized.headphoneMode
            prefs[dndEnabledKey] = sanitized.dndEnabled
            prefs[simplifiedProgressKey] = sanitized.simplifiedProgress
            prefs[vibrationOnMillisKey] = sanitized.vibrationOnMillis
            prefs[vibrationOffMillisKey] = sanitized.vibrationOffMillis
            prefs[vibrationAmplitudeKey] = sanitized.vibrationAmplitude
            prefs[keepScreenOnKey] = sanitized.keepScreenOn
            prefs[blurEffectsEnabledKey] = sanitized.blurEffectsEnabled
            if (sanitized.activePlanId == null) {
                prefs.remove(activePlanIdKey)
            } else {
                prefs[activePlanIdKey] = sanitized.activePlanId
            }
        }
        return sanitized
    }

    companion object {
        const val DEFAULT_WORK_MINUTES = 25
        const val MIN_WORK_MINUTES = 1
        const val MAX_WORK_MINUTES = 180

        const val DEFAULT_SHORT_BREAK_MINUTES = 5
        const val MIN_SHORT_BREAK_MINUTES = 1
        const val MAX_SHORT_BREAK_MINUTES = 60

        const val DEFAULT_LONG_BREAK_MINUTES = 15
        const val MIN_LONG_BREAK_MINUTES = 1
        const val MAX_LONG_BREAK_MINUTES = 90

        const val DEFAULT_LONG_BREAK_INTERVAL = 4
        const val MIN_LONG_BREAK_INTERVAL = 2
        const val MAX_LONG_BREAK_INTERVAL = 12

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

        const val MIN_VIBRATION_AMPLITUDE = 2
        const val MAX_VIBRATION_AMPLITUDE = 255

        internal fun parseLanguage(value: String?): AppLanguage =
            AppLanguage.entries.firstOrNull { it.tag == value } ?: AppLanguage.System

        internal fun parseThemeMode(value: String?): ThemeMode =
            runCatching { value?.let { ThemeMode.valueOf(it) } }.getOrNull() ?: ThemeMode.System

        internal fun clampWorkMinutes(minutes: Int): Int =
            minutes.coerceIn(MIN_WORK_MINUTES, MAX_WORK_MINUTES)

        internal fun clampShortBreakMinutes(minutes: Int): Int =
            minutes.coerceIn(MIN_SHORT_BREAK_MINUTES, MAX_SHORT_BREAK_MINUTES)

        internal fun clampLongBreakMinutes(minutes: Int): Int =
            minutes.coerceIn(MIN_LONG_BREAK_MINUTES, MAX_LONG_BREAK_MINUTES)

        internal fun clampLongBreakInterval(interval: Int): Int =
            interval.coerceIn(MIN_LONG_BREAK_INTERVAL, MAX_LONG_BREAK_INTERVAL)

        internal fun clampDailyGoalMinutes(minutes: Int): Int =
            minutes.coerceIn(0, MAX_DAILY_GOAL_MINUTES)

        internal fun clampRingVolume(volume: Int): Int =
            volume.coerceIn(0, MAX_RING_VOLUME)

        internal fun clampVibrationMillis(millis: Long): Long =
            millis.coerceIn(MIN_VIBRATION_MILLIS, MAX_VIBRATION_MILLIS)

        internal fun clampVibrationAmplitude(amplitude: Int): Int =
            if (amplitude == VIBRATION_AMPLITUDE_SYSTEM) {
                amplitude
            } else {
                amplitude.coerceIn(MIN_VIBRATION_AMPLITUDE, MAX_VIBRATION_AMPLITUDE)
            }

        /** 把当前 [AppSettingsSnapshot] 映射为可导出的 [BackupSettingsSnapshot]。 */
        internal fun exportBackupSnapshot(snapshot: AppSettingsSnapshot): BackupSettingsSnapshot =
            BackupSettingsSnapshot(
                themeMode = snapshot.themeMode.name,
                workMinutes = clampWorkMinutes((snapshot.timerConfig.workMillis / 60_000L).toInt()),
                shortBreakMinutes = clampShortBreakMinutes(
                    (snapshot.timerConfig.shortBreakMillis / 60_000L).toInt()
                ),
                longBreakMinutes = clampLongBreakMinutes(
                    (snapshot.timerConfig.longBreakMillis / 60_000L).toInt()
                ),
                longBreakInterval = clampLongBreakInterval(snapshot.timerConfig.longBreakInterval),
                dailyGoalMinutes = clampDailyGoalMinutes(snapshot.dailyGoalMinutes),
                ringEnabled = snapshot.ringEnabled,
                vibrateEnabled = snapshot.vibrateEnabled,
                ringtoneUri = snapshot.ringtoneUri?.takeIf(String::isNotBlank),
                ringVolume = clampRingVolume(snapshot.ringVolume),
                languageTag = snapshot.language.tag,
                autoStartNext = snapshot.autoStartNext,
                headphoneMode = snapshot.headphoneMode,
                dndEnabled = snapshot.dndEnabled,
                simplifiedProgress = snapshot.simplifiedProgress,
                vibrationOnMillis = clampVibrationMillis(snapshot.vibrationOnMillis),
                vibrationOffMillis = clampVibrationMillis(snapshot.vibrationOffMillis),
                vibrationAmplitude = clampVibrationAmplitude(snapshot.vibrationAmplitude),
                keepScreenOn = snapshot.keepScreenOn,
                blurEffectsEnabled = snapshot.blurEffectsEnabled,
                activePlanId = snapshot.activePlanId?.takeIf { it > 0L },
            )

        /**
         * 对备份里读出的设置做全量合法性钳位与枚举回退。
         *
         * 既用于反序列化阶段也用于写入 DataStore 前，保证任何手改过的 JSON 都不会注入非法设置值。
         */
        internal fun sanitizeBackupSnapshot(raw: BackupSettingsSnapshot): BackupSettingsSnapshot =
            BackupSettingsSnapshot(
                themeMode = parseThemeMode(raw.themeMode).name,
                workMinutes = clampWorkMinutes(raw.workMinutes),
                shortBreakMinutes = clampShortBreakMinutes(raw.shortBreakMinutes),
                longBreakMinutes = clampLongBreakMinutes(raw.longBreakMinutes),
                longBreakInterval = clampLongBreakInterval(raw.longBreakInterval),
                dailyGoalMinutes = clampDailyGoalMinutes(raw.dailyGoalMinutes),
                ringEnabled = raw.ringEnabled,
                vibrateEnabled = raw.vibrateEnabled,
                ringtoneUri = raw.ringtoneUri?.trim()?.takeIf(String::isNotEmpty),
                ringVolume = clampRingVolume(raw.ringVolume),
                languageTag = parseLanguage(raw.languageTag).tag,
                autoStartNext = raw.autoStartNext,
                headphoneMode = raw.headphoneMode,
                dndEnabled = raw.dndEnabled,
                simplifiedProgress = raw.simplifiedProgress,
                vibrationOnMillis = clampVibrationMillis(raw.vibrationOnMillis),
                vibrationOffMillis = clampVibrationMillis(raw.vibrationOffMillis),
                vibrationAmplitude = clampVibrationAmplitude(raw.vibrationAmplitude),
                keepScreenOn = raw.keepScreenOn,
                blurEffectsEnabled = raw.blurEffectsEnabled,
                activePlanId = raw.activePlanId?.takeIf { it > 0L },
            )
    }
}

/**
 * 界面语言。
 *
 * [tag] 持久化到 DataStore；具体语言使用 BCP 47 语言标签，[System] 表示跟随设备语言。
 */
enum class AppLanguage(val tag: String, val nativeLabel: String?) {
    System("system", null),
    SimplifiedChinese("zh-CN", "简体中文"),
    English("en", "English"),
}

/**
 * 全部设置的一次性快照，由 [AppSettings.snapshot] 产出。
 *
 * 存在的意义只是「一次 collect 拿到所有字段」，供 `PomoraApplication`
 * 把近 20 条协程收敛成 1 条；字段名与单条 Flow 一一对应，语义不变。
 */
data class AppSettingsSnapshot(
    val themeMode: ThemeMode,
    val timerConfig: TimerConfig,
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
    val keepScreenOn: Boolean = false,
    val blurEffectsEnabled: Boolean = true,
    val activePlanId: Long? = null,
)

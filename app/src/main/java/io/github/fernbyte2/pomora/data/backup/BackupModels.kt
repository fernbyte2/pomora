package io.github.fernbyte2.pomora.data.backup

import io.github.fernbyte2.pomora.data.model.PomoraSession
import io.github.fernbyte2.pomora.data.model.Task
import io.github.fernbyte2.pomora.data.model.TimerPlan
import io.github.fernbyte2.pomora.settings.AppLanguage
import io.github.fernbyte2.pomora.settings.AppSettings
import io.github.fernbyte2.pomora.theme.ThemeMode
import kotlinx.serialization.Serializable

/**
 * 备份 JSON 顶层结构（兼容 schema v1、v2 与 v3）。
 *
 * - `schemaVersion == 1`：仅包含 `tasks` 与 `sessions`，[appVersion]、[settings] 与 [timerPlans] 为 `null`；
 * - `schemaVersion == 2`：新增 [appVersion] 与 [settings] 用户偏好快照；
 * - `schemaVersion == 3`：新增 [timerPlans] 多套计时方案与 [BackupSettingsSnapshot.activePlanId]；
 * - 未来新增顶层字段依靠反序列化 `ignoreUnknownKeys = true` 保持扩展性。
 */
@Serializable
internal data class BackupPayload(
    val schemaVersion: Int,
    val appVersion: String? = null,
    val createdAt: Long,
    val tasks: List<Task>,
    val sessions: List<PomoraSession>,
    /** schemaVersion >= 2 携带用户偏好快照；schemaVersion == 1 为 null。 */
    val settings: BackupSettingsSnapshot? = null,
    /** schemaVersion >= 3 携带全部计时方案；schemaVersion <= 2 为 null。 */
    val timerPlans: List<TimerPlan>? = null,
)

/**
 * 可迁移的用户偏好快照（不含 `developerMode`、`loggingEnabled` 等本机调试开关，也不含运行中计时态）。
 *
 * 枚举类项（主题模式、界面语言）统一用字符串存盘而非枚举类型：
 * 未来即便新增或重命名枚举项，反序列化也不会整份文件崩掉，而是逐字段平滑回退默认值。
 */
@Serializable
internal data class BackupSettingsSnapshot(
    val themeMode: String = ThemeMode.System.name,
    val workMinutes: Int = AppSettings.DEFAULT_WORK_MINUTES,
    val shortBreakMinutes: Int = AppSettings.DEFAULT_SHORT_BREAK_MINUTES,
    val longBreakMinutes: Int = AppSettings.DEFAULT_LONG_BREAK_MINUTES,
    val longBreakInterval: Int = AppSettings.DEFAULT_LONG_BREAK_INTERVAL,
    val dailyGoalMinutes: Int = AppSettings.DEFAULT_DAILY_GOAL_MINUTES,
    val ringEnabled: Boolean = true,
    val vibrateEnabled: Boolean = true,
    val ringtoneUri: String? = null,
    val ringVolume: Int = AppSettings.DEFAULT_RING_VOLUME,
    val languageTag: String = AppLanguage.System.tag,
    val autoStartNext: Boolean = false,
    val headphoneMode: Boolean = false,
    val dndEnabled: Boolean = false,
    val simplifiedProgress: Boolean = false,
    val vibrationOnMillis: Long = AppSettings.DEFAULT_VIBRATION_ON_MILLIS,
    val vibrationOffMillis: Long = AppSettings.DEFAULT_VIBRATION_OFF_MILLIS,
    val vibrationAmplitude: Int = AppSettings.VIBRATION_AMPLITUDE_SYSTEM,
    /** v1.3.0 新增可选字段，旧 v2 备份缺省自动回退默认值，不升 schemaVersion。 */
    val keepScreenOn: Boolean = false,
    val blurEffectsEnabled: Boolean = true,
    /** v1.5.0（schema v3）新增：当前激活的计时方案 ID；旧备份为 null。 */
    val activePlanId: Long? = null,
)

/**
 * 导入前预检产出的备份摘要，用于确认弹窗展示。
 *
 * 仅来自 JSON 解析与校验结果，不触碰数据库与设置。
 */
data class BackupPreview(
    val schemaVersion: Int,
    val appVersion: String?,
    val createdAt: Long,
    val taskCount: Int,
    val sessionCount: Int,
    val includesSettings: Boolean,
    val timerPlanCount: Int = 0,
)

/**
 * 恢复完成后的详细结果。
 *
 * Room 事务与 DataStore 设置分步落盘：若 Room 已提交但设置写入罕见失败，
 * [settingsFailed] 为 `true` 以显式告知用户，绝不静默吞错。
 */
data class RestoreSummary(
    val taskCount: Int,
    val sessionCount: Int,
    val createdAt: Long,
    val settingsRestored: Boolean,
    val settingsFailed: Boolean,
    val ringtoneFallbackUsed: Boolean,
    val dndPermissionNeeded: Boolean,
) {
    /** 是否存在需要向用户明确说明的降级或部分失败情况。 */
    val hasNotices: Boolean
        get() = settingsFailed || ringtoneFallbackUsed || dndPermissionNeeded
}

/** 校验失败的细分错误码，与 Android Resources 解耦，便于 JVM 单元测试覆盖。 */
internal enum class BackupValidationError {
    INVALID_FORMAT,
    NEWER_VERSION,
    FILE_TOO_LARGE,
    INVALID_TASK_ID,
    DUPLICATE_TASK_ID,
    INVALID_SESSION_ID,
    DUPLICATE_SESSION_ID,
    MISSING_TASK_REF,

    /**
     * 备份里出现重复的非空 `completionKey`。
     *
     * v1.1.0 起该字段进了唯一索引，手改过的 JSON 若出现重复，导入时会撞唯一约束整笔回滚。
     * 与其报一个莫名其妙的 SQLite 错误，不如在这里明确拦下并告诉用户文件有问题。
     */
    DUPLICATE_COMPLETION_KEY,
    EMPTY_TIMER_PLANS,
    INVALID_TIMER_PLAN_ID,
    DUPLICATE_TIMER_PLAN_ID,
    INVALID_ACTIVE_PLAN_REF,
}

internal class BackupException(message: String, cause: Throwable? = null) :
    Exception(message, cause)

internal class BackupValidationException(
    val error: BackupValidationError,
    cause: Throwable? = null,
) : Exception(error.name, cause)

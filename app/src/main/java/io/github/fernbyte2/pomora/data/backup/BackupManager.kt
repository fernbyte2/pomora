package io.github.fernbyte2.pomora.data.backup

import android.content.ContentResolver
import android.content.Context
import android.content.res.Resources
import android.media.RingtoneManager
import android.net.Uri
import androidx.core.net.toUri
import androidx.room.withTransaction
import io.github.fernbyte2.pomora.BuildConfig
import io.github.fernbyte2.pomora.PomoraApplication
import io.github.fernbyte2.pomora.R
import io.github.fernbyte2.pomora.data.db.AppDatabase
import io.github.fernbyte2.pomora.data.repository.TimerPlanRepository
import io.github.fernbyte2.pomora.logger.Logger
import io.github.fernbyte2.pomora.service.DndController
import io.github.fernbyte2.pomora.settings.AppSettings
import io.github.fernbyte2.pomora.util.appLocalizedContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.IOException

/**
 * 备份与恢复：把任务、专注记录与应用设置导出成一个 JSON 文件（schema v2），
 * 并支持两阶段导入（先预检预览，确认后再整体替换），向下兼容 schema v1 旧备份。
 *
 * 为什么是 JSON，而不是直接拷贝 `pomora.db`：
 * - **可校验**：反序列化成功才算「读得懂」。数据库文件是二进制，schema 一变就成了砖；
 * - **不需要重启应用**：JSON 在一个 Room 事务里写完后，InvalidationTracker 会自动刷新列表与统计；
 * - **可读可排查**：文件是纯文本，出问题时用户能直接打开核对。
 *
 * 跨存储边界说明：
 * - Room 端（`tasks` + `sessions`）严格在单事务内整体替换，任何异常自动回滚；
 * - DataStore 设置端在 Room 事务提交后单次批量写入；若罕见失败，返回
 *   [RestoreSummary.settingsFailed] = `true` 显式告知用户，不静默吞错。
 */
object BackupManager {

    /** 备份文件的 MIME 类型；同时用于 SAF 建文档与打开文档的类型过滤。 */
    const val MIME_TYPE = "application/json"

    /** 默认文件名；调用方会再加时间戳后缀，避免同名文件互相覆盖。 */
    const val DEFAULT_FILE_NAME = "pomora-backup.json"

    /** 当前备份格式版本（schema v2 含用户设置快照）。 */
    const val SCHEMA_VERSION = BackupCodec.SCHEMA_VERSION

    private const val TAG = "Backup"

    /** 导出的结果摘要，用来拼一句「已导出 12 个任务、340 条记录」。 */
    data class Summary(val taskCount: Int, val sessionCount: Int, val createdAt: Long)

    /** 把任务、会话与用户设置整体导出成 JSON 写入 [uri]。失败返回 failure，message 已按当前应用语言本地化。 */
    suspend fun export(context: Context, uri: Uri): Result<Summary> {
        val res = context.appLocalizedContext().resources
        val result = runCatching {
            withContext(Dispatchers.IO) { writeBackup(context, res, uri) }
        }
        return result.fold(
            onSuccess = { Result.success(it) },
            onFailure = { e ->
                // 取消不是失败：吞掉 CancellationException 会让结构化并发失效，
                // 页面已经离开组合时也没必要再弹一个 Toast。
                if (e is CancellationException) throw e
                Logger.e(TAG, "导出失败 uri=$uri", e)
                Result.failure(
                    BackupException(
                        res.getString(R.string.backup_export_failed_reason, e.readableMessage()),
                        e,
                    )
                )
            },
        )
    }

    /**
     * 导入第一阶段（预检）：仅读取（受 20 MB 限制）并校验 JSON，**不写库、不改设置**。
     *
     * 格式错、损坏、版本过高或超体积都在确认弹窗出现前即刻拦截。
     */
    suspend fun inspect(context: Context, uri: Uri): Result<BackupPreview> {
        val res = context.appLocalizedContext().resources
        val result = runCatching {
            withContext(Dispatchers.IO) {
                val payload = readAndDecodePayload(context, res, uri)
                BackupCodec.toPreview(payload)
            }
        }
        return result.fold(
            onSuccess = { Result.success(it) },
            onFailure = { e ->
                if (e is CancellationException) throw e
                val message = if (e is BackupException) {
                    e.readableMessage()
                } else {
                    res.getString(R.string.backup_restore_failed_reason, e.readableMessage())
                }
                Logger.w(TAG, "预检失败 uri=$uri: $message")
                Result.failure(BackupException(message, e))
            },
        )
    }

    /**
     * 导入第二阶段（落盘）：从 [uri] 读取 JSON 并**整体替换**现有任务、记录与设置（若为 v2）。
     *
     * - 计时进行中/暂停/响铃时直接拒绝，避免运行态与新库数据撕裂；
     * - 文件读取/校验/Room 写入任一步失败时，原数据库与设置均保持原样。
     */
    suspend fun import(context: Context, uri: Uri): Result<RestoreSummary> =
        importInternal(context = context, uri = uri)

    internal suspend fun importInternal(
        context: Context,
        uri: Uri,
        isTimerBusy: () -> Boolean = {
            (context.applicationContext as? PomoraApplication)?.isTimerBusyForRestore() == true
        },
        isRingtoneAvailable: (Context, String) -> Boolean = ::isRingtoneUriAvailable,
        hasDndAccess: (Context) -> Boolean = DndController::hasAccess,
        applySettings: suspend (Context, BackupSettingsSnapshot) -> Unit = ::defaultApplySettings,
    ): Result<RestoreSummary> {
        val res = context.appLocalizedContext().resources
        val result = runCatching {
            withContext(Dispatchers.IO) {
                if (isTimerBusy()) {
                    throw BackupException(res.getString(R.string.backup_error_timer_active))
                }
                readAndRestoreBackup(
                    context = context,
                    res = res,
                    uri = uri,
                    isRingtoneAvailable = isRingtoneAvailable,
                    hasDndAccess = hasDndAccess,
                    applySettings = applySettings,
                )
            }
        }
        return result.fold(
            onSuccess = { Result.success(it) },
            onFailure = { e ->
                if (e is CancellationException) throw e
                val message = if (e is BackupException) {
                    e.readableMessage()
                } else {
                    res.getString(R.string.backup_restore_failed_reason, e.readableMessage())
                }
                Logger.e(TAG, "恢复失败 uri=$uri", e)
                Result.failure(BackupException(message, e))
            },
        )
    }

    // region 导出

    private suspend fun writeBackup(context: Context, res: Resources, uri: Uri): Summary {
        val database = AppDatabase.get(context)
        val settings = (context.applicationContext as? PomoraApplication)?.settings
            ?: AppSettings(context)
        val rawSnapshot = settings.snapshot.first()
        val planRepo = TimerPlanRepository(database.timerPlanDao())
        val plans = planRepo.ensureDefaultPlan(
            defaultName = res.getString(R.string.timer_plan_default_name),
            initialConfig = rawSnapshot.timerConfig,
        )
        val (tasks, sessions) = database.withTransaction {
            database.taskDao().getAll() to database.sessionDao().getAll()
        }
        val exportedSettings = AppSettings.exportBackupSnapshot(rawSnapshot).let { s ->
            val resolvedActiveId = s.activePlanId?.takeIf { id -> plans.any { it.id == id } }
                ?: plans.first().id
            s.copy(activePlanId = resolvedActiveId)
        }

        val createdAt = System.currentTimeMillis()
        val payload = BackupPayload(
            schemaVersion = SCHEMA_VERSION,
            appVersion = BuildConfig.VERSION_NAME,
            createdAt = createdAt,
            tasks = tasks,
            sessions = sessions,
            settings = exportedSettings,
            timerPlans = plans,
        )
        val text = BackupCodec.encodePayload(payload)

        val stream = context.contentResolver.openOutputStream(uri)
            ?: throw IOException(res.getString(R.string.backup_error_open_output))
        stream.use { out -> out.write(text.toByteArray(Charsets.UTF_8)) }

        Logger.i(
            TAG,
            "导出完成 schema=$SCHEMA_VERSION tasks=${tasks.size} sessions=${sessions.size} plans=${plans.size} settings=true",
        )
        return Summary(tasks.size, sessions.size, createdAt)
    }

    // endregion

    // region 恢复

    private fun readAndDecodePayload(
        context: Context,
        res: Resources,
        uri: Uri,
    ): BackupPayload {
        val text = readText(context, res, uri)
        return BackupCodec.decodeAndValidate(text).getOrElse { e ->
            val validationError = (e as? BackupValidationException)?.error
                ?: BackupValidationError.INVALID_FORMAT
            throw BackupException(validationError.toMessage(res), e)
        }
    }

    private suspend fun readAndRestoreBackup(
        context: Context,
        res: Resources,
        uri: Uri,
        isRingtoneAvailable: (Context, String) -> Boolean,
        hasDndAccess: (Context) -> Boolean,
        applySettings: suspend (Context, BackupSettingsSnapshot) -> Unit,
    ): RestoreSummary {
        val payload = readAndDecodePayload(context, res, uri)

        applyDatabasePayload(context, payload)
        val app = context.applicationContext as? PomoraApplication
        // 恢复覆盖了全部任务，同步清理或刷新当前计时控制器关联的任务，避免悬空 ID。
        app?.syncTimerTaskAfterRestore(payload.tasks)

        val rawSettings = payload.settings
        if (payload.schemaVersion < 2 || rawSettings == null) {
            // v1 旧备份不含 timerPlans 与 settings：按当前设置重建默认方案保持自洽。
            app?.syncTimerPlansAfterRestore(null)
            Logger.i(
                TAG,
                "恢复完成 schema=${payload.schemaVersion} tasks=${payload.tasks.size} sessions=${payload.sessions.size} settings=false",
            )
            return RestoreSummary(
                taskCount = payload.tasks.size,
                sessionCount = payload.sessions.size,
                createdAt = payload.createdAt,
                settingsRestored = false,
                settingsFailed = false,
                ringtoneFallbackUsed = false,
                dndPermissionNeeded = false,
            )
        }

        var effectiveSettings = AppSettings.sanitizeBackupSnapshot(rawSettings)
        var ringtoneFallbackUsed = false
        val customRingtone = effectiveSettings.ringtoneUri
        if (customRingtone != null && !isRingtoneAvailable(context, customRingtone)) {
            Logger.w(TAG, "恢复时自定义铃声在本设备不可用，已回退系统默认闹钟：$customRingtone")
            effectiveSettings = effectiveSettings.copy(ringtoneUri = null)
            ringtoneFallbackUsed = true
        }
        val dndPermissionNeeded = effectiveSettings.dndEnabled && !hasDndAccess(context)

        val settingsFailed = runCatching {
            applySettings(context, effectiveSettings)
        }.fold(
            onSuccess = { false },
            onFailure = { e ->
                if (e is CancellationException) throw e
                Logger.e(TAG, "任务与记录已恢复，但写入应用设置失败", e)
                true
            },
        )
        // v2 重建默认方案（沿用刚恢复的时长设置），v3 绑定恢复后的 activePlanId。
        runCatching {
            app?.syncTimerPlansAfterRestore(
                if (payload.schemaVersion >= 3) effectiveSettings.activePlanId else null
            )
        }.onFailure { Logger.w(TAG, "恢复后同步计时方案失败：${it.message}") }

        Logger.i(
            TAG,
            "恢复完成 schema=${payload.schemaVersion} tasks=${payload.tasks.size} " +
                "sessions=${payload.sessions.size} settingsRestored=${!settingsFailed} " +
                "ringtoneFallback=$ringtoneFallbackUsed dndPermissionNeeded=$dndPermissionNeeded",
        )
        return RestoreSummary(
            taskCount = payload.tasks.size,
            sessionCount = payload.sessions.size,
            createdAt = payload.createdAt,
            settingsRestored = !settingsFailed,
            settingsFailed = settingsFailed,
            ringtoneFallbackUsed = if (settingsFailed) false else ringtoneFallbackUsed,
            dndPermissionNeeded = if (settingsFailed) false else dndPermissionNeeded,
        )
    }

    private fun readText(context: Context, res: Resources, uri: Uri): String = try {
        context.contentResolver.openInputStream(uri)
            ?.use { BackupCodec.readBoundedText(it) }
            ?: throw IOException(res.getString(R.string.backup_error_open_input))
    } catch (e: BackupValidationException) {
        throw BackupException(e.error.toMessage(res), e)
    } catch (e: Exception) {
        throw BackupException(res.getString(R.string.backup_error_open_input), e)
    }

    private suspend fun applyDatabasePayload(context: Context, payload: BackupPayload) {
        val database = AppDatabase.get(context)
        val taskDao = database.taskDao()
        val sessionDao = database.sessionDao()
        val timerPlanDao = database.timerPlanDao()

        database.withTransaction {
            // 先删会话再删任务：sessions.task_id 指向 tasks.id，反过来删会被外键挡住。
            sessionDao.deleteAll()
            taskDao.getAll().forEach { taskDao.delete(it) }
            timerPlanDao.deleteAll()

            payload.tasks.forEach { taskDao.insert(it) }
            // 将空白 completionKey 归一化为 null，与 validatePayload 的判定口径一致，
            // 避免多条空串 "" 撞上 SQLite 唯一索引（SQLite 仅对 NULL 允许重复）。
            payload.sessions.forEach { session ->
                sessionDao.insert(
                    session.copy(completionKey = session.completionKey?.takeIf(String::isNotBlank))
                )
            }
            if (payload.schemaVersion >= 3) {
                payload.timerPlans?.forEach { plan -> timerPlanDao.insert(plan) }
            }
        }
    }

    private suspend fun defaultApplySettings(
        context: Context,
        settingsSnapshot: BackupSettingsSnapshot,
    ) {
        val app = context.applicationContext as? PomoraApplication
        if (app != null) {
            app.applyRestoredSettings(settingsSnapshot)
        } else {
            AppSettings(context).applyBackupSnapshot(settingsSnapshot)
        }
    }

    /**
     * 校验自定义铃声 URI 在当前设备上是否真实可用。
     *
     * 仅调用 `RingtoneManager.getRingtone` 不足以排除跨设备失效 URI（AOSP 对无效 content URI
     * 常返回非空 Ringtone 且标题回退为 "Unknown ringtone"），因此非系统默认哨兵 URI 还需确认
     * ContentResolver 可实际打开只读描述符。
     */
    internal fun isRingtoneUriAvailable(context: Context, uriString: String): Boolean {
        val uri = runCatching { uriString.toUri() }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase() ?: return false
        if (scheme != ContentResolver.SCHEME_CONTENT &&
            scheme != ContentResolver.SCHEME_ANDROID_RESOURCE &&
            scheme != ContentResolver.SCHEME_FILE
        ) {
            return false
        }
        val ringtone = runCatching { RingtoneManager.getRingtone(context, uri) }.getOrNull()
            ?: return false
        val title = runCatching { ringtone.getTitle(context) }.getOrNull()
        if (title.isNullOrBlank()) return false

        if (RingtoneManager.isDefault(uri)) return true

        return runCatching {
            context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { true } ?: false
        }.getOrDefault(false)
    }

    // endregion

    private fun BackupValidationError.toMessage(res: Resources): String = when (this) {
        BackupValidationError.INVALID_FORMAT -> res.getString(R.string.backup_error_invalid_format)
        BackupValidationError.NEWER_VERSION -> res.getString(R.string.backup_error_newer_version)
        BackupValidationError.FILE_TOO_LARGE -> res.getString(R.string.backup_error_file_too_large)
        BackupValidationError.INVALID_TASK_ID -> res.getString(R.string.backup_error_invalid_task_id)
        BackupValidationError.DUPLICATE_TASK_ID -> res.getString(R.string.backup_error_duplicate_task_id)
        BackupValidationError.INVALID_SESSION_ID -> res.getString(R.string.backup_error_invalid_session_id)
        BackupValidationError.DUPLICATE_SESSION_ID -> res.getString(R.string.backup_error_duplicate_session_id)
        BackupValidationError.MISSING_TASK_REF -> res.getString(R.string.backup_error_missing_task_ref)
        BackupValidationError.DUPLICATE_COMPLETION_KEY ->
            res.getString(R.string.backup_error_duplicate_completion_key)
        BackupValidationError.EMPTY_TIMER_PLANS ->
            res.getString(R.string.backup_error_empty_timer_plans)
        BackupValidationError.INVALID_TIMER_PLAN_ID ->
            res.getString(R.string.backup_error_invalid_timer_plan_id)
        BackupValidationError.DUPLICATE_TIMER_PLAN_ID ->
            res.getString(R.string.backup_error_duplicate_timer_plan_id)
        BackupValidationError.INVALID_ACTIVE_PLAN_REF ->
            res.getString(R.string.backup_error_invalid_active_plan_ref)
    }

    private fun Throwable.readableMessage(): String =
        message?.takeIf { it.isNotBlank() } ?: javaClass.simpleName
}

package io.github.fernbyte2.pomora.data.backup

import android.content.Context
import android.content.res.Resources
import android.net.Uri
import androidx.room.withTransaction
import io.github.fernbyte2.pomora.PomoraApplication
import io.github.fernbyte2.pomora.R
import io.github.fernbyte2.pomora.data.db.AppDatabase
import io.github.fernbyte2.pomora.data.model.PomoraSession
import io.github.fernbyte2.pomora.data.model.Task
import io.github.fernbyte2.pomora.logger.Logger
import io.github.fernbyte2.pomora.util.appLocalizedContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream

/**
 * 备份与恢复：把任务与专注记录导出成一个 JSON 文件，也能反过来整体恢复。
 *
 * 为什么是 JSON，而不是直接拷贝 `pomora.db`：
 * - **可校验**：反序列化成功才算「读得懂」。数据库文件是二进制，schema 一变就成了砖；
 * - **不需要重启应用**：JSON 在一个 Room 事务里写完后，InvalidationTracker 会自动刷新列表与统计；
 * - **可读可排查**：文件是纯文本，出问题时用户能直接打开核对。
 */
object BackupManager {

    /** 备份文件的 MIME 类型；同时用于 SAF 建文档与打开文档的类型过滤。 */
    const val MIME_TYPE = "application/json"

    /** 默认文件名；调用方会再加时间戳后缀，避免同名文件互相覆盖。 */
    const val DEFAULT_FILE_NAME = "pomora-backup.json"

    /** 当前备份格式版本。读到更大的版本说明文件来自更新的应用，直接拒绝而不是猜。 */
    const val SCHEMA_VERSION = 1

    /** 单个备份文件最大体积上限（20 MB），防止误选超大文件导致 OOM。 */
    internal const val MAX_BACKUP_BYTES = 20 * 1024 * 1024

    private const val TAG = "Backup"

    /** 备份 / 恢复的结果摘要，用来拼一句「已导出 12 个任务、340 条记录」。 */
    data class Summary(val taskCount: Int, val sessionCount: Int, val createdAt: Long)

    /** 校验失败的细分错误码，与 Android Resources 解耦，便于 JVM 单元测试覆盖。 */
    internal enum class ValidationError {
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
    }

    /** 统一序列化配置。 */
    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    /** 把任务与会话整体导出成 JSON 写入 [uri]。失败返回 failure，message 已按当前应用语言本地化。 */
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

    /** 从 [uri] 读取 JSON 并**整体替换**现有数据。失败返回 failure（此时数据库保持原样）。 */
    suspend fun import(context: Context, uri: Uri): Result<Summary> {
        val res = context.appLocalizedContext().resources
        val result = runCatching {
            withContext(Dispatchers.IO) { readBackup(context, res, uri) }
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

    // region 纯 Kotlin 编解码与校验（供 JVM 单测直接调用）

    internal fun encodePayload(payload: BackupPayload): String =
        json.encodeToString(BackupPayload.serializer(), payload)

    internal fun decodeAndValidate(text: String): Result<BackupPayload> {
        val payload = try {
            json.decodeFromString(BackupPayload.serializer(), text)
        } catch (e: IllegalArgumentException) {
            return Result.failure(BackupValidationException(ValidationError.INVALID_FORMAT, e))
        }

        val error = validatePayload(payload)
        if (error != null) {
            return Result.failure(BackupValidationException(error))
        }
        return Result.success(payload)
    }

    internal fun validatePayload(payload: BackupPayload): ValidationError? {
        if (payload.schemaVersion > SCHEMA_VERSION) return ValidationError.NEWER_VERSION
        if (payload.schemaVersion < 1) return ValidationError.INVALID_FORMAT

        val taskIds = payload.tasks.map { it.id }
        if (taskIds.any { it <= 0 }) return ValidationError.INVALID_TASK_ID
        val taskIdSet = taskIds.toSet()
        if (taskIdSet.size != taskIds.size) return ValidationError.DUPLICATE_TASK_ID

        val sessionIds = payload.sessions.map { it.id }
        if (sessionIds.any { it <= 0 }) return ValidationError.INVALID_SESSION_ID
        if (sessionIds.toSet().size != sessionIds.size) return ValidationError.DUPLICATE_SESSION_ID

        if (payload.sessions.any { session -> session.taskId?.let { it !in taskIdSet } == true }) {
            return ValidationError.MISSING_TASK_REF
        }

        // 空 completionKey 是合法的（v1.0.x 的旧记录全是 null），只拦重复的非空值。
        val completionKeys = payload.sessions.mapNotNull { it.completionKey?.takeIf(String::isNotBlank) }
        if (completionKeys.toSet().size != completionKeys.size) {
            return ValidationError.DUPLICATE_COMPLETION_KEY
        }
        return null
    }

    /** 限制单文件体积的流式读取；超出 [maxBytes] 时中止并抛 [BackupValidationException]。 */
    internal fun readBoundedText(input: InputStream, maxBytes: Int = MAX_BACKUP_BYTES): String {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        var total = 0
        while (true) {
            val count = input.read(buffer)
            if (count <= 0) break
            total += count
            if (total > maxBytes) {
                throw BackupValidationException(ValidationError.FILE_TOO_LARGE)
            }
            out.write(buffer, 0, count)
        }
        return out.toString(Charsets.UTF_8.name())
    }

    // endregion

    // region 导出

    private suspend fun writeBackup(context: Context, res: Resources, uri: Uri): Summary {
        val database = AppDatabase.get(context)
        val (tasks, sessions) = database.withTransaction {
            database.taskDao().getAll() to database.sessionDao().getAll()
        }

        val createdAt = System.currentTimeMillis()
        val payload = BackupPayload(
            schemaVersion = SCHEMA_VERSION,
            createdAt = createdAt,
            tasks = tasks,
            sessions = sessions,
        )
        val text = encodePayload(payload)

        val stream = context.contentResolver.openOutputStream(uri)
            ?: throw IOException(res.getString(R.string.backup_error_open_output))
        stream.use { out -> out.write(text.toByteArray(Charsets.UTF_8)) }

        Logger.i(TAG, "导出完成 tasks=${tasks.size} sessions=${sessions.size}")
        return Summary(tasks.size, sessions.size, createdAt)
    }

    // endregion

    // region 恢复

    private suspend fun readBackup(context: Context, res: Resources, uri: Uri): Summary {
        val text = readText(context, res, uri)
        val payload = decodeAndValidate(text).getOrElse { e ->
            val validationError = (e as? BackupValidationException)?.error
                ?: ValidationError.INVALID_FORMAT
            throw BackupException(validationError.toMessage(res), e)
        }

        applyPayload(context, payload)
        // 恢复覆盖了全部任务，同步清理或刷新当前计时控制器关联的任务，避免悬空 ID。
        (context.applicationContext as? PomoraApplication)?.syncTimerTaskAfterRestore(payload.tasks)

        Logger.i(TAG, "恢复完成 tasks=${payload.tasks.size} sessions=${payload.sessions.size}")
        return Summary(payload.tasks.size, payload.sessions.size, payload.createdAt)
    }

    private fun readText(context: Context, res: Resources, uri: Uri): String = try {
        context.contentResolver.openInputStream(uri)
            ?.use { readBoundedText(it) }
            ?: throw IOException(res.getString(R.string.backup_error_open_input))
    } catch (e: BackupValidationException) {
        throw BackupException(e.error.toMessage(res), e)
    } catch (e: Exception) {
        throw BackupException(res.getString(R.string.backup_error_open_input), e)
    }

    private suspend fun applyPayload(context: Context, payload: BackupPayload) {
        val database = AppDatabase.get(context)
        val taskDao = database.taskDao()
        val sessionDao = database.sessionDao()

        database.withTransaction {
            // 先删会话再删任务：sessions.task_id 指向 tasks.id，反过来删会被外键挡住。
            sessionDao.deleteAll()
            taskDao.getAll().forEach { taskDao.delete(it) }

            payload.tasks.forEach { taskDao.insert(it) }
            // 将空白 completionKey 归一化为 null，与 validatePayload 的判定口径一致，
            // 避免多条空串 "" 撞上 SQLite 唯一索引（SQLite 仅对 NULL 允许重复）。
            payload.sessions.forEach { session ->
                sessionDao.insert(
                    session.copy(completionKey = session.completionKey?.takeIf(String::isNotBlank))
                )
            }
        }
    }

    // endregion

    private fun ValidationError.toMessage(res: Resources): String = when (this) {
        ValidationError.INVALID_FORMAT -> res.getString(R.string.backup_error_invalid_format)
        ValidationError.NEWER_VERSION -> res.getString(R.string.backup_error_newer_version)
        ValidationError.FILE_TOO_LARGE -> res.getString(R.string.backup_error_file_too_large)
        ValidationError.INVALID_TASK_ID -> res.getString(R.string.backup_error_invalid_task_id)
        ValidationError.DUPLICATE_TASK_ID -> res.getString(R.string.backup_error_duplicate_task_id)
        ValidationError.INVALID_SESSION_ID -> res.getString(R.string.backup_error_invalid_session_id)
        ValidationError.DUPLICATE_SESSION_ID -> res.getString(R.string.backup_error_duplicate_session_id)
        ValidationError.MISSING_TASK_REF -> res.getString(R.string.backup_error_missing_task_ref)
        ValidationError.DUPLICATE_COMPLETION_KEY ->
            res.getString(R.string.backup_error_duplicate_completion_key)
    }

    private fun Throwable.readableMessage(): String =
        message?.takeIf { it.isNotBlank() } ?: javaClass.simpleName
}

@Serializable
internal data class BackupPayload(
    val schemaVersion: Int,
    val createdAt: Long,
    val tasks: List<Task>,
    val sessions: List<PomoraSession>,
)

internal class BackupException(message: String, cause: Throwable? = null) :
    Exception(message, cause)

internal class BackupValidationException(
    val error: BackupManager.ValidationError,
    cause: Throwable? = null,
) : Exception(error.name, cause)

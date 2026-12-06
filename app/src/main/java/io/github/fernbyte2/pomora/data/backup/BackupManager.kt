package io.github.fernbyte2.pomora.data.backup

import android.content.Context
import android.content.res.Resources
import android.net.Uri
import androidx.room.withTransaction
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
import java.io.IOException

/**
 * 备份与恢复：把任务与专注记录导出成一个 JSON 文件，也能反过来整体恢复。
 *
 * 为什么是 JSON，而不是直接拷贝 `pomora.db`：
 * - **可校验**：反序列化成功才算「读得懂」。数据库文件是二进制，schema 一变就成了砖，
 *   用户拿着一个旧库文件恢复，只能靠 Room 的 migration 去猜，猜错就是崩溃或脏数据；
 * - **不需要重启应用**：Room 打开后就一直持有连接池和 WAL，覆盖 .db 必须杀进程才生效，
 *   而 JSON 是一条条 INSERT 进去的，写完 Room 的 InvalidationTracker 会自动刷新列表 —— 
 *   用户恢复完立刻就能看到新数据；
 * - **能合并导入**：每条记录都是独立对象，将来要做「只导入某些任务」「两台设备合并」时
 *   不用改文件格式，也不用碰 SQLite 内部结构；
 * - **可读可排查**：文件是纯文本，出问题时用户能直接打开看一眼，日志里也能贴出来。
 *
 * 代价是体积比 .db 大一点、导入要逐条插入，但一次几千条记录的开销可以忽略。
 */
object BackupManager {

    /** 备份文件的 MIME 类型；同时用于 SAF 建文档与打开文档的类型过滤。 */
    const val MIME_TYPE = "application/json"

    /** 默认文件名；调用方会再加时间戳后缀，避免同名文件互相覆盖。 */
    const val DEFAULT_FILE_NAME = "pomora-backup.json"

    /** 当前备份格式版本。读到更大的版本说明文件来自更新的应用，直接拒绝而不是猜。 */
    const val SCHEMA_VERSION = 1

    private const val TAG = "Backup"

    /** 备份 / 恢复的结果摘要，用来拼一句「已导出 12 个任务、340 条记录」。 */
    data class Summary(val taskCount: Int, val sessionCount: Int, val createdAt: Long)

    /**
     * 统一的序列化配置。
     *
     * - `prettyPrint`：文件是给人看的，缩进多占几 KB 无所谓；
     * - `ignoreUnknownKeys`：老版本读新版本文件时，多出来的字段不该让整个导入失败；
     * - `encodeDefaults`：把 `isActive = false`、`taskId = null` 这类默认值也写出来，
     *   文件才是自解释的，不用回头翻代码才能知道「没写这个字段等于什么」。
     */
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
                // 已经带了本地化说明的（格式错、版本过新）原样抛出，其余按通用失败兜底。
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

    /**
     * 读出全部任务与记录并写成 JSON。
     *
     * 两个查询放进同一个事务，是为了拿一份**一致的快照**：
     * 导出的一瞬间计时器可能刚好写入一条记录，分开读会出现「任务 12 个、记录 340 条」里
     * 那条记录指向一个这次没导出的任务。
     */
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
        val text = json.encodeToString(BackupPayload.serializer(), payload)

        // SAF / 文档 URI 直接交给 contentResolver 就行：它本身就是流式接口，
        // 先换算成文件路径既拿不到（不是所有 Uri 都有文件路径），也会把权限绕过去。
        val stream = context.contentResolver.openOutputStream(uri)
            ?: throw IOException(res.getString(R.string.backup_error_open_output))
        stream.use { out -> out.write(text.toByteArray(Charsets.UTF_8)) }

        Logger.i(TAG, "导出完成 tasks=${tasks.size} sessions=${sessions.size}")
        return Summary(tasks.size, sessions.size, createdAt)
    }

    // endregion

    // region 恢复

    /** 读取 JSON → 校验 → 在一个事务里整体替换。任何一步失败都让数据库保持原样。 */
    private suspend fun readBackup(context: Context, res: Resources, uri: Uri): Summary {
        val text = readText(context, res, uri)

        val payload = try {
            json.decodeFromString(BackupPayload.serializer(), text)
        } catch (e: IllegalArgumentException) {
            // SerializationException 也是 IllegalArgumentException 的子类：
            // 文件是空、被截断、根本不是 JSON，全都落在这里。
            throw BackupException(res.getString(R.string.backup_error_invalid_format), e)
        }

        when {
            payload.schemaVersion > SCHEMA_VERSION ->
                throw BackupException(res.getString(R.string.backup_error_newer_version))

            payload.schemaVersion < 1 ->
                throw BackupException(res.getString(R.string.backup_error_invalid_format))
        }
        payload.validate(res)

        applyPayload(context, payload)

        Logger.i(TAG, "恢复完成 tasks=${payload.tasks.size} sessions=${payload.sessions.size}")
        return Summary(payload.tasks.size, payload.sessions.size, payload.createdAt)
    }

    /** 打开并读完输入流。读失败统一翻译成用户能理解的说法。 */
    private fun readText(context: Context, res: Resources, uri: Uri): String = try {
        context.contentResolver.openInputStream(uri)
            ?.use { it.readBytes().toString(Charsets.UTF_8) }
            ?: throw IOException(res.getString(R.string.backup_error_open_input))
    } catch (e: Exception) {
        // SecurityException 也在这里：URI 授权过期时应该提示原因，而不是崩掉。
        throw BackupException(res.getString(R.string.backup_error_open_input), e)
    }

    /**
     * 在一个事务里「先清空、再按原 id 写回」。
     *
     * 为什么必须是一个事务：删完正要插入时来电/被杀，用户就得到一个空库。
     * 事务保证要么全新，要么还是旧数据，不存在中间态。
     */
    private suspend fun applyPayload(context: Context, payload: BackupPayload) {
        val database = AppDatabase.get(context)
        val taskDao = database.taskDao()
        val sessionDao = database.sessionDao()

        database.withTransaction {
            // 先删会话再删任务：sessions.task_id 指向 tasks.id，反过来删会被外键挡住。
            sessionDao.deleteAll()
            // TaskDao 没有 deleteAll（只有按 id 删），逐条删即可，任务数量是几十条量级。
            taskDao.getAll().forEach { taskDao.delete(it) }

            // 必须保留原始 id：任务编辑、会话归属都靠它。
            // TaskDao.insert 生成的是 `INSERT ... VALUES (nullif(?, 0), ...)`，非 0 的 id 会原样写入。
            payload.tasks.forEach { taskDao.insert(it) }
            // 任务插完再插会话，满足外键 sessions.task_id → tasks.id。
            payload.sessions.forEach { sessionDao.insert(it) }
        }
    }

    // endregion

    private fun Throwable.readableMessage(): String =
        message?.takeIf { it.isNotBlank() } ?: javaClass.simpleName
}

/**
 * 备份文件结构。
 *
 * 独立于数据库实体：`Task` / `PomoraSession` 将来加字段（或换表结构）时，
 * 这里能按版本单独演进，旧文件也还能读。
 * [SessionStatus] / [SessionPhase] 是枚举，默认按名字序列化成 "COMPLETED" / "WORK"。
 */
@Serializable
internal data class BackupPayload(
    val schemaVersion: Int,
    val createdAt: Long,
    val tasks: List<Task>,
    val sessions: List<PomoraSession>,
)

/**
 * 带可直接展示给用户的中文说明的备份异常。
 *
 * 用异常而不是返回错误码，是因为恢复流程里有好几层（读流 / 反序列化 / 事务），
 * 层层返回错误码会把主干逻辑写成一堆 when；异常在这里正好用来「立即中止 + 带回原因」。
 */
internal class BackupException(message: String, cause: Throwable? = null) :
    Exception(message, cause)

/**
 * 落库前先自检，把「结构合法但内容自相矛盾」的文件挡在事务外面。
 *
 * 三种情况会真的把库写坏，所以必须先拦住：
 * - **主键重复**：`INSERT OR ABORT` 直接抛，回滚是回滚了，但错误信息对用户毫无意义；
 * - **会话指向不存在的任务**：外键约束会拦，同上；
 * - **id ≤ 0**：Room 对自增主键用的是 `nullif(id, 0)`，0 会被当成「请你自动分配」，
 *   于是会话就挂到了别的任务上 —— 这种静默错位比报错更糟。
 */
private fun BackupPayload.validate(res: Resources) {
    val taskIds = tasks.map { it.id }
    if (taskIds.any { it <= 0 }) {
        throw BackupException(res.getString(R.string.backup_error_invalid_task_id))
    }
    val taskIdSet = taskIds.toSet()
    if (taskIdSet.size != taskIds.size) {
        throw BackupException(res.getString(R.string.backup_error_duplicate_task_id))
    }

    val sessionIds = sessions.map { it.id }
    if (sessionIds.any { it <= 0 }) {
        throw BackupException(res.getString(R.string.backup_error_invalid_session_id))
    }
    if (sessionIds.toSet().size != sessionIds.size) {
        throw BackupException(res.getString(R.string.backup_error_duplicate_session_id))
    }

    if (sessions.any { session -> session.taskId?.let { it !in taskIdSet } == true }) {
        throw BackupException(res.getString(R.string.backup_error_missing_task_ref))
    }
}
